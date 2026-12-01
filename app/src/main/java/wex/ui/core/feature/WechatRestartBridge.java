package wex.ui.core.feature;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.os.Process;
import android.os.RemoteException;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.List;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import dev.mindlink.xposed.XposedBridge;

/**
 * Coordinates a root-free cold restart of WeChat from inside the hooked host process.
 *
 * <p>On Android 10+ background activity launch restrictions prevent a dying process or alarm from
 * reliably starting WeChat in the background. While WeChat is still in the foreground, it launches
 * the module's own {@code dev.mindlink/wex.ui.core.MainActivity} as an ephemeral foreground
 * trampoline carrying a host {@link IBinder} token. Once the trampoline confirms receipt via
 * {@link #CODE_CONFIRM_KILL} (verified by module UID), WeChat terminates itself; {@code binderDied}
 * then fires in the still-foreground module process, which cold-starts WeChat and finishes itself.
 */
final class WechatRestartBridge {

    static final String ACTION_RESTART_WECHAT = "dev.mindlink.action.RESTART_WECHAT";
    static final String EXTRA_HANDOFF_BUNDLE = "mdl_restart_handoff";
    static final String EXTRA_HOST_BINDER = "mdl_host_binder";

    static final String MODULE_PACKAGE = "dev.mindlink";
    static final String MODULE_ACTIVITY = "wex.ui.core.MainActivity";
    static final String WECHAT_PACKAGE = "com.tencent.mm";
    static final String WECHAT_LAUNCHER = "com.tencent.mm.ui.LauncherUI";

    static final String DESCRIPTOR = "dev.mindlink.IWechatRestartHandoff";
    static final int CODE_CONFIRM_KILL = IBinder.FIRST_CALL_TRANSACTION;

    static final long HANDOFF_TIMEOUT_MS = 3000L;
    static final long DEATH_WAIT_TIMEOUT_MS = 2500L;
    static final long LAUNCH_DELAY_AFTER_DEATH_MS = 250L;
    static final long FINISH_DELAY_MS = 200L;

    private static final String TAG = "WEX: 重启桥接: ";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final AtomicBoolean IN_FLIGHT = new AtomicBoolean(false);
    private static final WeakHashMap<Activity, RestartSession> SESSIONS = new WeakHashMap<>();

    static volatile Consumer<Activity> selfStopperForTest;

    private WechatRestartBridge() {
    }

    /** Host-side entry point (executed in {@code com.tencent.mm}). */
    static void requestRestart(final Activity activity) {
        if (activity == null) return;
        if (!IN_FLIGHT.compareAndSet(false, true)) return;

        final int moduleUid;
        try {
            ApplicationInfo info = activity.getPackageManager().getApplicationInfo(MODULE_PACKAGE, 0);
            moduleUid = info.uid;
        } catch (Throwable error) {
            IN_FLIGHT.set(false);
            log("查询模块 UID 失败 " + error.getClass().getSimpleName());
            safeToast(activity, "未能拉起自动重启组件，已结束微信，请手动重新打开");
            stopHostSelf(activity);
            return;
        }

        final AtomicBoolean killed = new AtomicBoolean(false);
        final WeakReference<Activity> activityRef = new WeakReference<>(activity);
        final Runnable[] fallbackHolder = new Runnable[1];
        fallbackHolder[0] = () -> {
            if (!killed.compareAndSet(false, true)) return;
            IN_FLIGHT.set(false);
            Activity current = activityRef.get();
            log("等待模块接管超时，执行兜底结束");
            safeToast(current, "未能拉起自动重启组件，已结束微信，请手动重新打开");
            stopHostSelf(current != null ? current : activity);
        };
        MAIN.postDelayed(fallbackHolder[0], HANDOFF_TIMEOUT_MS);

        final Binder hostToken = new Binder() {
            @Override
            protected boolean onTransact(int code, Parcel data, Parcel reply, int flags)
                    throws RemoteException {
                if (code == CODE_CONFIRM_KILL) {
                    data.enforceInterface(DESCRIPTOR);
                    int callingUid = Binder.getCallingUid();
                    if (callingUid != moduleUid) {
                        log("拒绝非模块 UID 的重启确认 uid=" + callingUid);
                        return false;
                    }
                    if (killed.compareAndSet(false, true)) {
                        MAIN.removeCallbacks(fallbackHolder[0]);
                        IN_FLIGHT.set(false);
                        MAIN.post(() -> stopHostSelf(activityRef.get()));
                    }
                    return true;
                }
                return super.onTransact(code, data, reply, flags);
            }
        };

        try {
            Intent intent = new Intent(ACTION_RESTART_WECHAT);
            intent.setClassName(MODULE_PACKAGE, MODULE_ACTIVITY);
            // MainActivity is standard launchMode without onNewIntent; create a clean ephemeral task.
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                    | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                    | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            Bundle handoff = new Bundle();
            handoff.putBinder(EXTRA_HOST_BINDER, hostToken);
            intent.putExtra(EXTRA_HANDOFF_BUNDLE, handoff);
            activity.startActivity(intent);
            try {
                activity.overridePendingTransition(0, 0);
            } catch (Throwable ignored) {
            }
        } catch (Throwable error) {
            MAIN.removeCallbacks(fallbackHolder[0]);
            IN_FLIGHT.set(false);
            log("拉起模块中转页失败 " + error.getClass().getSimpleName());
            safeToast(activity, "未能拉起自动重启组件，已结束微信，请手动重新打开");
            if (killed.compareAndSet(false, true)) {
                stopHostSelf(activity);
            }
        }
    }

    /** Module-side build entry called by {@link AboutPageBuilder#build(Activity, Bundle)}. */
    static View tryBuild(Activity activity, Bundle saved) {
        if (activity == null || saved != null || !isModuleProcess(activity)) return null;
        Intent intent = activity.getIntent();
        if (intent == null || !ACTION_RESTART_WECHAT.equals(intent.getAction())) return null;
        Bundle handoff = intent.getBundleExtra(EXTRA_HANDOFF_BUNDLE);
        IBinder hostToken = handoff == null ? null : handoff.getBinder(EXTRA_HOST_BINDER);
        if (hostToken == null) return null;

        boolean dark = (activity.getResources().getConfiguration().uiMode & 0x30) == 0x20;
        FrameLayout root = new FrameLayout(activity);
        root.setBackgroundColor(dark ? 0xFF141414 : 0xFFF7F7F7);

        TextView label = new TextView(activity);
        label.setText("正在重启微信…");
        label.setTextSize(15f);
        label.setTextColor(dark ? 0xFFEAEAEA : 0xFF1A1A1A);
        label.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.CENTER;
        root.addView(label, params);

        RestartSession session = new RestartSession(activity, hostToken, label);
        SESSIONS.put(activity, session);
        return root;
    }

    static boolean lifecycle(Activity activity, boolean resumed) {
        RestartSession session = SESSIONS.get(activity);
        if (session == null) return false;
        if (resumed) session.startOnce();
        return true;
    }

    static boolean back(Activity activity) {
        return activity != null && SESSIONS.containsKey(activity);
    }

    static boolean dispose(Activity activity) {
        RestartSession session = SESSIONS.remove(activity);
        if (session == null) return false;
        session.dispose();
        return true;
    }

    private static boolean isModuleProcess(Activity activity) {
        return MODULE_PACKAGE.equals(activity.getPackageName())
                && MODULE_PACKAGE.equals(Application.getProcessName());
    }

    private static void stopHostSelf(Activity activity) {
        Consumer<Activity> override = selfStopperForTest;
        if (override != null) {
            override.accept(activity);
            return;
        }
        try {
            Class<?> picker = loadModuleClass(activity, "wex.ui.core.feature.ImagePicker");
            if (picker != null) {
                Method m = picker.getDeclaredMethod("forceStopSelf", Context.class);
                m.setAccessible(true);
                m.invoke(null, activity);
                return;
            }
        } catch (Throwable error) {
            log("forceStopSelf 调用失败 " + error.getClass().getSimpleName());
        }
        if (activity != null) {
            try {
                activity.finishAffinity();
            } catch (Throwable ignored) {
            }
            try {
                Object svc = activity.getSystemService(Context.ACTIVITY_SERVICE);
                if (svc instanceof ActivityManager) {
                    List<ActivityManager.AppTask> tasks = ((ActivityManager) svc).getAppTasks();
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
        try {
            System.exit(0);
        } catch (Throwable ignored) {
        }
    }

    private static Class<?> loadModuleClass(Activity activity, String name) {
        ClassLoader[] candidates = new ClassLoader[]{
                WechatRestartBridge.class.getClassLoader(),
                WechatRestartBridge.class.getClassLoader() == null ? null
                        : WechatRestartBridge.class.getClassLoader().getParent(),
                activity == null ? null : activity.getClassLoader(),
                Thread.currentThread().getContextClassLoader(),
                ClassLoader.getSystemClassLoader()
        };
        for (ClassLoader cl : candidates) {
            if (cl == null) continue;
            try {
                return cl.loadClass(name);
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static void safeToast(Activity activity, String message) {
        if (activity == null) return;
        try {
            ImagePicker.INSTANCE.toast(activity, message);
        } catch (Throwable ignored) {
        }
    }

    private static void log(String message) {
        try {
            XposedBridge.log(TAG + message);
        } catch (Throwable ignored) {
        }
    }

    private static final class RestartSession {
        private final WeakReference<Activity> activityRef;
        private final IBinder hostToken;
        private final TextView statusView;
        private final IBinder.DeathRecipient deathRecipient;
        private final Runnable timeoutTask;
        private final Runnable launchTask;
        private final Runnable finishTask;

        private boolean started;
        private boolean deathLinked;
        private boolean launchScheduled;
        private boolean launched;
        private boolean disposed;

        RestartSession(Activity activity, IBinder hostToken, TextView statusView) {
            this.activityRef = new WeakReference<>(activity);
            this.hostToken = hostToken;
            this.statusView = statusView;
            this.launchTask = this::performLaunch;
            this.finishTask = this::performFinish;
            this.timeoutTask = () -> {
                if (disposed) return;
                scheduleLaunch(0L);
            };
            this.deathRecipient = () -> MAIN.post(() -> {
                if (disposed) return;
                MAIN.removeCallbacks(timeoutTask);
                scheduleLaunch(LAUNCH_DELAY_AFTER_DEATH_MS);
            });
        }

        void startOnce() {
            if (started || disposed) return;
            started = true;
            try {
                hostToken.linkToDeath(deathRecipient, 0);
                deathLinked = true;
            } catch (RemoteException dead) {
                scheduleLaunch(LAUNCH_DELAY_AFTER_DEATH_MS);
                return;
            }

            boolean sent = false;
            Parcel data = Parcel.obtain();
            try {
                data.writeInterfaceToken(DESCRIPTOR);
                sent = hostToken.transact(CODE_CONFIRM_KILL, data, null, IBinder.FLAG_ONEWAY);
            } catch (RemoteException error) {
                sent = false;
            } finally {
                data.recycle();
            }
            if (!sent) {
                scheduleLaunch(LAUNCH_DELAY_AFTER_DEATH_MS);
                return;
            }
            MAIN.postDelayed(timeoutTask, DEATH_WAIT_TIMEOUT_MS);
        }

        private void scheduleLaunch(long delayMs) {
            if (disposed || launched || launchScheduled) return;
            launchScheduled = true;
            if (delayMs <= 0L) {
                MAIN.post(launchTask);
            } else {
                MAIN.postDelayed(launchTask, delayMs);
            }
        }

        private void performLaunch() {
            if (disposed || launched) return;
            Activity activity = activityRef.get();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            launched = true;
            MAIN.removeCallbacks(timeoutTask);
            unlinkDeath();

            Intent launch = null;
            try {
                launch = activity.getPackageManager().getLaunchIntentForPackage(WECHAT_PACKAGE);
            } catch (Throwable ignored) {
            }
            if (launch == null) {
                launch = new Intent(Intent.ACTION_MAIN);
                launch.addCategory(Intent.CATEGORY_LAUNCHER);
                launch.setClassName(WECHAT_PACKAGE, WECHAT_LAUNCHER);
            }
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                    | Intent.FLAG_ACTIVITY_CLEAR_TASK
                    | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            try {
                activity.startActivity(launch);
                try {
                    activity.overridePendingTransition(0, 0);
                } catch (Throwable ignored) {
                }
                MAIN.postDelayed(finishTask, FINISH_DELAY_MS);
            } catch (Throwable error) {
                try {
                    statusView.setText("微信已结束，但无法自动启动，请手动打开微信");
                } catch (Throwable ignored) {
                }
            }
        }

        private void performFinish() {
            Activity activity = activityRef.get();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            try {
                activity.finishAndRemoveTask();
            } catch (Throwable error) {
                try {
                    activity.finish();
                } catch (Throwable ignored) {
                }
            }
            try {
                activity.overridePendingTransition(0, 0);
            } catch (Throwable ignored) {
            }
        }

        private void unlinkDeath() {
            if (!deathLinked) return;
            deathLinked = false;
            try {
                hostToken.unlinkToDeath(deathRecipient, 0);
            } catch (Throwable ignored) {
            }
        }

        void dispose() {
            disposed = true;
            MAIN.removeCallbacks(timeoutTask);
            MAIN.removeCallbacks(launchTask);
            MAIN.removeCallbacks(finishTask);
            unlinkDeath();
        }
    }
}
