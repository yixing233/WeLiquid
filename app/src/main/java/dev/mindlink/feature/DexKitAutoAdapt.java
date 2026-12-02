package dev.mindlink.feature;

import android.app.Application;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.view.View;

import org.luckypray.dexkit.DexKitBridge;
import org.luckypray.dexkit.query.FindClass;
import org.luckypray.dexkit.query.matchers.ClassMatcher;
import org.luckypray.dexkit.result.ClassData;
import org.luckypray.dexkit.result.ClassDataList;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import dev.mindlink.xposed.callbacks.XC_LoadPackage;
import dev.mindlink.WexStore;
import dev.mindlink.xposed.HookEntry;

/** DexKit 自动适配引擎与原生库按需提取加载器。 */
public final class DexKitAutoAdapt {
    public static final DexKitAutoAdapt INSTANCE = new DexKitAutoAdapt();

    private static final String KEY_FP = "dexkit_fp";
    private static final String KEY_CLASS = "dexkit_menu_class";
    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static volatile boolean adapting;
    private static volatile boolean nativeLoaded;

    private DexKitAutoAdapt() {
    }

    public String fingerprint() {
        String ver = "?";
        try {
            Application app = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (app != null) {
                PackageInfo info = app.getPackageManager().getPackageInfo("com.tencent.mm", 0);
                if (info != null && info.versionName != null) {
                    ver = info.versionName;
                }
            }
        } catch (Exception ignored) {
        }
        return "wx:" + ver + "|mod:1.2.27";
    }

    public void init(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null) {
            return;
        }
        String fp = fingerprint();
        String last = WexStore.INSTANCE.getString(KEY_FP, "");
        if (fp.equals(last)) {
            String cached = WexStore.INSTANCE.getString(KEY_CLASS, "");
            AdaptProgressCard.INSTANCE.logLine("指纹一致，加载缓存: " + (!cached.isEmpty() ? "有" : "无"));
            return;
        }
        startAdapt(lpparam, fp, last);
    }

    public synchronized boolean loadNative() {
        if (nativeLoaded) {
            return true;
        }
        try {
            String apkPath = HookEntry.getModulePath();
            if (apkPath == null || apkPath.isEmpty()) {
                return false;
            }
            File apkFile = new File(apkPath);
            if (!apkFile.isFile()) {
                return false;
            }
            Application app = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (app == null || app.getCacheDir() == null) {
                return false;
            }
            File nativeDir = new File(app.getCacheDir(), "wex_native");
            if (!nativeDir.exists() && !nativeDir.mkdirs()) {
                return false;
            }
            File soFile = new File(nativeDir, "libdexkit.so");
            File stampFile = new File(nativeDir, "libdexkit.stamp");

            try (ZipFile zip = new ZipFile(apkFile)) {
                ZipEntry entry = null;
                String selectedAbi = null;
                for (String abi : Build.SUPPORTED_ABIS) {
                    ZipEntry candidate = zip.getEntry("lib/" + abi + "/libdexkit.so");
                    if (candidate != null) {
                        entry = candidate;
                        selectedAbi = abi;
                        break;
                    }
                }
                if (entry == null) {
                    return false;
                }
                String expectedStamp = apkFile.length() + ":" + apkFile.lastModified()
                        + ":" + selectedAbi + ":" + entry.getCrc();
                boolean cacheHit = soFile.isFile() && soFile.length() > 0
                        && expectedStamp.equals(readStamp(stampFile));
                if (!cacheHit) {
                    File tmpFile = new File(nativeDir, "libdexkit.so.tmp");
                    try (InputStream in = zip.getInputStream(entry);
                         FileOutputStream out = new FileOutputStream(tmpFile)) {
                        byte[] buf = new byte[8192];
                        int n;
                        while ((n = in.read(buf)) != -1) {
                            out.write(buf, 0, n);
                        }
                    }
                    if (!tmpFile.isFile() || tmpFile.length() == 0) {
                        tmpFile.delete();
                        return false;
                    }
                    if (soFile.exists()) {
                        soFile.delete();
                    }
                    if (!tmpFile.renameTo(soFile)) {
                        return false;
                    }
                    Files.write(stampFile.toPath(), expectedStamp.getBytes(StandardCharsets.UTF_8));
                }
            }
            System.load(soFile.getAbsolutePath());
            nativeLoaded = true;
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String readStamp(File file) {
        try {
            if (!file.isFile()) {
                return "";
            }
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).trim();
        } catch (Throwable ignored) {
            return "";
        }
    }

    private void startAdapt(final XC_LoadPackage.LoadPackageParam lpparam, final String fp, String last) {
        if (adapting) {
            return;
        }
        adapting = true;
        AdaptProgressCard.INSTANCE.show(lpparam,
                "检测到版本变更: " + (last.isEmpty() ? "新用户" : last) + " → " + fp);
        executor.submit(() -> {
            try {
                AdaptProgressCard.INSTANCE.logLine("步骤1/4 初始化DexKit引擎…");
                if (!loadNative()) {
                    AdaptProgressCard.INSTANCE.logLine("步骤1/4 原生库加载失败，放弃适配");
                    AdaptProgressCard.INSTANCE.finish(false, "适配失败，功能未启用");
                    return;
                }
                Class<?> menuCls;
                try (DexKitBridge bridge = DexKitBridge.create(lpparam.classLoader, true)) {
                    AdaptProgressCard.INSTANCE.logLine("步骤2/4 扫描加号菜单特征…");
                    menuCls = findPlusMenuClass(bridge, lpparam.classLoader);
                }
                AdaptProgressCard.INSTANCE.logLine("步骤3/4 校验结构…");
                if (menuCls != null && View.class.isAssignableFrom(menuCls)) {
                    WexStore.INSTANCE.putString(KEY_CLASS, menuCls.getName());
                    WexStore.INSTANCE.putString(KEY_FP, fp);
                    AdaptProgressCard.INSTANCE.logLine("步骤4/4 缓存菜单类完成");
                    AdaptProgressCard.INSTANCE.finish(true, "适配完成");
                } else {
                    WexStore.INSTANCE.putString(KEY_FP, fp);
                    AdaptProgressCard.INSTANCE.logLine("步骤4/4 未发现可缓存菜单类（文案在资源中），注入走文字定位模式");
                    AdaptProgressCard.INSTANCE.finish(true, "适配完成（文字定位模式）");
                }
            } catch (Throwable t) {
                AdaptProgressCard.INSTANCE.logLine("适配异常: " + t.getMessage());
                AdaptProgressCard.INSTANCE.finish(false, "适配失败，功能未启用");
            } finally {
                adapting = false;
            }
        });
    }

    private Class<?> findPlusMenuClass(DexKitBridge bridge, ClassLoader classLoader) {
        try {
            FindClass query1 = FindClass.create().matcher(ClassMatcher.create().usingStrings("添加朋友"));
            ClassDataList list1 = bridge.findClass(query1);
            ClassData first = list1.firstOrNull();
            if (first != null) {
                Class<?> c = first.getInstance(classLoader);
                if (View.class.isAssignableFrom(c)) {
                    return c;
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            FindClass query2 = FindClass.create().matcher(ClassMatcher.create().usingStrings("扫一扫"));
            ClassDataList list2 = bridge.findClass(query2);
            for (ClassData data : list2) {
                try {
                    Class<?> c = data.getInstance(classLoader);
                    if (View.class.isAssignableFrom(c)) {
                        return c;
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
