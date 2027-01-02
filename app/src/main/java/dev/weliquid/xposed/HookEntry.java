package dev.weliquid.xposed;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.PopupWindow;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import dev.weliquid.xposed.IXposedHookLoadPackage;
import dev.weliquid.xposed.IXposedHookZygoteInit;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.xposed.XposedHelpers;
import dev.weliquid.xposed.callbacks.XC_LoadPackage;
import dev.weliquid.WexStore;
import dev.weliquid.feature.BubbleFeature;
import dev.weliquid.feature.ChatToolbarFeature;
import dev.weliquid.feature.ConversationFilterFeature;
import dev.weliquid.feature.FeatureBootstrap;
import dev.weliquid.feature.ImagePicker;
import dev.weliquid.feature.NativeTopBarCards;
import dev.weliquid.feature.PlusMenuExtra;
import dev.weliquid.feature.TabBackgroundFeature;
import dev.weliquid.feature.TopBarFeature;
import dev.weliquid.feature.TopBarScanFeature;

/** WeLiquid Xposed 模块主入口。 */
public final class HookEntry implements IXposedHookLoadPackage, IXposedHookZygoteInit {
    public static final String TAG = "W\u0415\u0425";
    public static final String TARGET_PACKAGE = "com.tencent.mm";

    private static final Map<String, String> MENU_MAP;
    private static final String[] TEXT_MARKERS = { "发起群聊", "添加朋友", "扫一扫", "收付款" };

    public static volatile Activity d;
    public static volatile String e;

    private static final AtomicBoolean INITIALIZED = new AtomicBoolean(false);

    static {
        HashMap<String, String> map = new HashMap<>();
        map.put("8.0.67", "c35.c5");
        map.put("8.0.68", "q35.c5");
        map.put("8.0.69", "q35.c5");
        map.put("8.0.70", "u65.c5");
        map.put("8.0.71", "h85.c5");
        map.put("8.0.72", "o95.c5");
        map.put("8.0.74", "db5.c5");
        map.put("8.0.76", "kc5.c5");
        MENU_MAP = Collections.unmodifiableMap(map);
    }

    private volatile String cachedWechatVersion;
    private volatile String cachedMenuClass;

    public HookEntry() {
    }

    public static String getModulePath() {
        return e;
    }

    public static void log(String msg) {
        XposedBridge.log(TAG + ": " + msg);
        try {
            String ts = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(new Date());
            WexStore.INSTANCE.appendLog("[" + ts + "] " + msg);
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void initZygote(IXposedHookZygoteInit.StartupParam startupParam) {
        if (startupParam != null) {
            e = startupParam.modulePath;
        }
    }

    @Override
    public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null || !TARGET_PACKAGE.equals(lpparam.packageName)) {
            return;
        }
        try {
            XposedHelpers.findAndHookMethod(
                    Application.class,
                    "attach",
                    Context.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            Context attached = (!param.hasThrowable() && param.thisObject instanceof Context)
                                    ? (Context) param.thisObject : null;
                            boolean toolsProcess = (TARGET_PACKAGE + ":tools").equals(lpparam.processName);
                            if (attached != null && (toolsProcess || TARGET_PACKAGE.equals(lpparam.processName))) {
                                try { dev.weliquid.feature.MiniSearchPage.init(toolsProcess); }
                                catch (Throwable error) { XposedBridge.log(error); }
                            }
                            if (lpparam.processName != null && !TARGET_PACKAGE.equals(lpparam.processName)) {
                                if (attached != null && toolsProcess) {
                                    try { NativeTopBarCards.initReader(); }
                                    catch (Throwable error) { XposedBridge.log(error); }
                                }
                                return;
                            }
                            if (attached != null) {
                                try {
                                    FeatureBootstrap.init(lpparam, attached);
                                } catch (Throwable ignored) {
                                }
                            }
                            if (INITIALIZED.compareAndSet(false, true)) {
                                doInit(lpparam);
                            }
                        }
                    });
        } catch (Throwable t) {
            XposedBridge.log(t);
        }
    }

    private void doInit(final XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam.processName != null && !TARGET_PACKAGE.equals(lpparam.processName)) {
            return;
        }
        log("微信进程已加载");
        try {
            FeatureBootstrap.init(lpparam, null);
        } catch (Throwable t) {
            XposedBridge.log(t);
        }

        try {
            XposedHelpers.findAndHookMethod(Activity.class, "onResume", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.thisObject instanceof Activity act
                            && "com.tencent.mm.ui.LauncherUI".equals(act.getClass().getName())) {
                        d = act;
                    }
                }
            });
        } catch (Throwable ignored) {
        }

        try {
            Class<?> wmg = XposedHelpers.findClass("android.view.WindowManagerGlobal", lpparam.classLoader);
            XposedBridge.hookAllMethods(wmg, "addView", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args == null || param.args.length < 2
                            || !(param.args[0] instanceof View view)
                            || !(param.args[1] instanceof ViewGroup.LayoutParams lp)) {
                        return;
                    }
                    if (lp.width == ViewGroup.LayoutParams.MATCH_PARENT
                            && lp.height == ViewGroup.LayoutParams.MATCH_PARENT) {
                        return;
                    }
                    new Handler(Looper.getMainLooper()).postDelayed(() -> injectPlusMenuItem(view), 100L);
                }
            });
        } catch (Throwable t) {
            log("窗口监听Hook失败: " + t.getMessage());
        }

        try {
            XC_MethodHook popupHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof PopupWindow pw)) {
                        return;
                    }
                    View contentView = pw.getContentView();
                    if (contentView != null) {
                        new Handler(Looper.getMainLooper()).postDelayed(
                                () -> injectPlusMenuItem(contentView), 100L);
                    }
                }
            };
            XposedBridge.hookAllMethods(PopupWindow.class, "showAsDropDown", popupHook);
            XposedBridge.hookAllMethods(PopupWindow.class, "showAtLocation", popupHook);
            XposedBridge.hookAllMethods(PopupWindow.class, "show", popupHook);
        } catch (Throwable ignored) {
        }

        initFeature("ImagePicker", () -> ImagePicker.INSTANCE.init(lpparam));
        initFeature("TopBarFeature", () -> TopBarFeature.INSTANCE.init(lpparam, e));
        initFeature("TopBarScanFeature", () -> TopBarScanFeature.INSTANCE.init(lpparam));
        initFeature("BubbleFeature", () -> BubbleFeature.INSTANCE.init(lpparam));
        initFeature("ChatToolbarFeature", () -> ChatToolbarFeature.INSTANCE.init(lpparam));
        initFeature("FriendAddedTime", () -> dev.weliquid.feature.FriendAddedTime.init(lpparam.classLoader));
        initFeature("ConversationFilterFeature", () -> ConversationFilterFeature.INSTANCE.init(lpparam));
        initFeature("TabBackgroundFeature", () -> TabBackgroundFeature.INSTANCE.init(lpparam));
    }

    private interface FeatureInit {
        void run() throws Throwable;
    }

    private static void initFeature(String name, FeatureInit init) {
        try {
            init.run();
        } catch (Throwable t) {
            log(name + " 初始化失败: " + t.getMessage());
        }
    }

    private String getWechatVersion() {
        String ver = cachedWechatVersion;
        if (ver != null) {
            return ver;
        }
        try {
            Application app = (Application) Class.forName("android.app.ActivityThread")
                    .getMethod("currentApplication").invoke(null);
            if (app != null) {
                PackageInfo info = app.getPackageManager().getPackageInfo(TARGET_PACKAGE, 0);
                if (info != null && info.versionName != null) {
                    cachedWechatVersion = info.versionName;
                    return info.versionName;
                }
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private void injectPlusMenuItem(View root) {
        if (root == null) {
            return;
        }
        Context ctx = root.getContext();
        String ver = getWechatVersion();
        if (ver != null && ver.startsWith("8.0.")) {
            try {
                int minor = Integer.parseInt(ver.substring(4));
                if (minor < 77) {
                    injectMapped(root, ctx, ver);
                    return;
                }
            } catch (NumberFormatException ignored) {
            }
        }
        injectByText(root, ctx);
    }

    private void injectMapped(View root, Context ctx, String ver) {
        String mapped = MENU_MAP.get(ver);
        if (mapped == null) {
            injectByText(root, ctx);
            return;
        }
        if (!root.getClass().getName().contains(mapped)) {
            return;
        }
        int itemId = ctx.getResources().getIdentifier("m7g", "id", TARGET_PACKAGE);
        if (itemId == 0) {
            injectByText(root, ctx);
            return;
        }
        View target = findViewByIdRecursive(root, itemId);
        if (!(target instanceof ViewGroup anchor)) {
            return;
        }
        ViewParent parent = anchor.getParent();
        if (!(parent instanceof ViewGroup container)) {
            return;
        }
        log("加号注入: 映射模式命中");
        syncPlusMenu(ctx, container, anchor);
    }

    private void injectByText(View root, Context ctx) {
        String cached = cachedMenuClass;
        if (cached == null) {
            cached = WexStore.INSTANCE.getString("menu_class_cache", "");
            cachedMenuClass = cached;
        }
        String rootName = root.getClass().getName();
        if (!cached.isEmpty() && !rootName.equals(cached)) {
            return;
        }
        ViewGroup anchor = null;
        for (String marker : TEXT_MARKERS) {
            TextView tv = findTextRecursive(root, marker);
            if (tv != null && tv.getParent() instanceof ViewGroup vg) {
                anchor = vg;
                break;
            }
        }
        if (anchor == null) {
            if (!cached.isEmpty()) {
                cachedMenuClass = "";
                WexStore.INSTANCE.putString("menu_class_cache", "");
                log("加号注入: 缓存失效已清除");
            }
            log("加号注入: 未命中菜单文案，跳过");
            return;
        }
        if (cached.isEmpty()) {
            cachedMenuClass = rootName;
            WexStore.INSTANCE.putString("menu_class_cache", rootName);
        }
        if (!(anchor.getParent() instanceof ViewGroup container)) {
            return;
        }
        String containerType = container instanceof android.widget.ListView ? "列表容器"
                : (container instanceof android.widget.LinearLayout ? "线性容器" : "通用容器");
        log("加号注入: " + containerType + " 子项数=" + container.getChildCount());
        syncPlusMenu(ctx, container, anchor);
    }

    private static View findViewByIdRecursive(View view, int id) {
        if (view == null) {
            return null;
        }
        if (view.getId() == id) {
            return view;
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = findViewByIdRecursive(group.getChildAt(i), id);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static TextView findTextRecursive(View view, String exact) {
        if (view instanceof TextView tv) {
            CharSequence cs = tv.getText();
            if (cs != null && exact.equals(cs.toString())) {
                return tv;
            }
        }
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findTextRecursive(group.getChildAt(i), exact);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void syncPlusMenu(final Context ctx, ViewGroup container, ViewGroup anchor) {
        try {
            PlusMenuExtra.sync(ctx, container, anchor, v -> {
                dev.weliquid.feature.PlusMenuCard.dismissContaining(v);
                Activity act = (ctx instanceof Activity) ? (Activity) ctx : HookEntry.d;
                if (act == null) {
                    return;
                }
                new Handler(Looper.getMainLooper()).post(() -> {
                    try {
                        SettingsPanelHelper.INSTANCE.show(act, null);
                    } catch (Exception e) {
                        HookEntry.log("设置面板异常: " + e.getMessage());
                    }
                });
            });
        } catch (Throwable t) {
            XposedBridge.log("PlusMenuExtra.sync failed: " + t.getMessage());
        }
    }
}
