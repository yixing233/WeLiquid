package dev.mindlink.feature;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.List;

import dev.mindlink.xposed.XC_MethodHook;
import dev.mindlink.xposed.XposedBridge;
import dev.mindlink.xposed.XposedHelpers;
import dev.mindlink.xposed.callbacks.XC_LoadPackage;
import dev.mindlink.WexCallback;
import dev.mindlink.WexStore;

/** 图片选择器与模块进程/宿主重启辅助工具。 */
public final class ImagePicker {
    public static final ImagePicker INSTANCE = new ImagePicker();

    private static final int REQ_CODE = 0x7e01;
    private static final String IMG_DIR = "/sdcard/Android/media/com.tencent.mm/Mdl/\u56fe\u7247";

    private static boolean inited;
    private static String pendingKey;
    private static WexCallback pendingCallback;

    private ImagePicker() {
    }

    public void init(XC_LoadPackage.LoadPackageParam lpparam) {
        if (lpparam == null) {
            throw new NullPointerException("lpparam");
        }
        if (inited) {
            return;
        }
        inited = true;
        try {
            XposedHelpers.findAndHookMethod(
                    Activity.class,
                    "onActivityResult",
                    int.class,
                    int.class,
                    Intent.class,
                    new XC_MethodHook() {
                        @Override
                        protected void afterHookedMethod(MethodHookParam param) {
                            int req = (Integer) param.args[0];
                            if (req != REQ_CODE) {
                                return;
                            }
                            int resultCode = (Integer) param.args[1];
                            Intent data = param.args[2] instanceof Intent ? (Intent) param.args[2] : null;
                            Activity activity = param.thisObject instanceof Activity
                                    ? (Activity) param.thisObject : null;
                            if (activity == null) {
                                return;
                            }
                            String key = pendingKey;
                            if (key == null) {
                                return;
                            }
                            WexCallback callback = pendingCallback;
                            pendingKey = null;
                            pendingCallback = null;
                            if (resultCode == Activity.RESULT_OK && data != null) {
                                String saved = handleResult(activity, data.getData(), key);
                                if (saved != null && callback != null) {
                                    new Handler(Looper.getMainLooper()).post(() -> callback.invoke(saved));
                                }
                            }
                        }
                    });
        } catch (Throwable t) {
            log("\u9009\u56fe Hook \u6ce8\u518c\u5931\u8d25: " + t.getMessage());
        }
    }

    public void pick(Activity act, String key, WexCallback onDone) {
        if (act == null || key == null || onDone == null) {
            return;
        }
        try {
            pendingKey = key;
            pendingCallback = onDone;
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.setType("*/*");
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            act.startActivityForResult(intent, REQ_CODE);
        } catch (Exception e) {
            pendingKey = null;
            pendingCallback = null;
            log("\u6253\u5f00\u76f8\u518c\u5931\u8d25: " + e.getMessage());
            toast(act, "\u65e0\u6cd5\u6253\u5f00\u76f8\u518c");
        }
    }

    private String handleResult(Activity act, Uri uri, String configKey) {
        if (uri == null) {
            return null;
        }
        try {
            InputStream input = act.getContentResolver().openInputStream(uri);
            if (input == null) {
                toast(act, "\u65e0\u6cd5\u8bfb\u53d6\u56fe\u7247");
                return null;
            }
            File dir = new File(IMG_DIR);
            if (!dir.exists()) {
                dir.mkdirs();
            }
            File target = new File(dir, configKey + ".png");
            String previous = SettingsChanges.imageBefore(configKey);
            try (InputStream in = input; FileOutputStream out = new FileOutputStream(target)) {
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
            }
            String path = target.getAbsolutePath();
            if (!SettingsChanges.saveImage(configKey, path, previous)) {
                toast(act, "\u56fe\u7247\u5df2\u5199\u5165\uff0c\u4f46\u8bbe\u7f6e\u4fdd\u5b58\u672a\u786e\u8ba4\uff0c\u8bf7\u91cd\u8bd5");
                return null;
            }
            log("\u80cc\u666f\u5df2\u4fdd\u5b58: " + path);
            return path;
        } catch (Exception e) {
            log("\u4fdd\u5b58\u56fe\u7247\u5931\u8d25: " + e.getMessage());
            toast(act, "\u56fe\u7247\u5904\u7406\u5931\u8d25");
            return null;
        }
    }

    public void hotRestartWechat(Activity act) {
        if (act == null) {
            return;
        }
        try {
            String pkg = act.getPackageName();
            ActivityManager am = (ActivityManager) act.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                try {
                    List<ActivityManager.AppTask> tasks = am.getAppTasks();
                    if (tasks != null) {
                        for (ActivityManager.AppTask task : tasks) {
                            ActivityManager.RecentTaskInfo info = task.getTaskInfo();
                            String basePkg = info != null && info.baseIntent != null
                                    && info.baseIntent.getComponent() != null
                                    ? info.baseIntent.getComponent().getPackageName()
                                    : null;
                            if (pkg.equals(basePkg)) {
                                task.finishAndRemoveTask();
                            }
                        }
                    }
                } catch (Exception ignored) {
                }
            }
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                try {
                    Intent launch = new Intent();
                    launch.setComponent(new ComponentName(pkg, "com.tencent.mm.ui.LauncherUI"));
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    act.startActivity(launch);
                } catch (Exception e) {
                    forceStopSelf(act);
                }
            }, 300L);
        } catch (Exception e) {
            forceStopSelf(act);
        }
    }

    public static void forceStopSelf(Context ctx) {
        if (ctx != null) {
            try {
                ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
                if (am != null) {
                    List<ActivityManager.AppTask> tasks = am.getAppTasks();
                    if (tasks != null) {
                        for (ActivityManager.AppTask task : tasks) {
                            task.finishAndRemoveTask();
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        try {
            Process.killProcess(Process.myPid());
        } catch (Throwable ignored) {
        }
    }

    public void toast(Activity act, String msg) {
        toast((Context) act, msg);
    }

    public void toast(Context context, String msg) {
        if (context == null || msg == null) {
            return;
        }
        try {
            new Handler(Looper.getMainLooper()).post(
                    () -> Toast.makeText(context, msg, Toast.LENGTH_SHORT).show());
        } catch (Exception ignored) {
        }
    }

    private void log(String msg) {
        XposedBridge.log("W\u0415\u0425: " + msg);
        try {
            WexStore.INSTANCE.appendLog(msg);
        } catch (Exception ignored) {
        }
    }
}
