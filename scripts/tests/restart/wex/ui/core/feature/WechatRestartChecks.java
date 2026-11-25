package wex.ui.core.feature;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.os.Binder;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Parcel;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import dev.mindlink.xposed.XposedBridge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Verifies real WechatRestartBridge + AboutPageBuilder + SettingsShell restart handshakes. */
public final class WechatRestartChecks {
    private static int assertions;

    private static void check(boolean condition, String label) {
        assertions++;
        if (!condition) throw new AssertionError(label);
    }

    private static Activity newActivity(String pkg) {
        return new Activity() {
            @Override
            public String getPackageName() {
                return pkg;
            }
        };
    }

    private static void resetState() {
        WechatRestartBridge.selfStopperForTest = null;
        Binder.callingUid = 10123;
        ImagePicker.toasts.clear();
        ImagePicker.forceStopCalls = 0;
        ImagePicker.lastForceStop = null;
        XposedBridge.logs.clear();
        Handler.clearForTest();
        Application.process = "com.tencent.mm";
        dalvik.system.InMemoryDexClassLoader.attempts = 0;
    }

    public static void main(String[] args) throws Throwable {
        android.content.res.AssetManager.root = Path.of(args[0]);
        Files.createDirectories(Path.of(args[0]).resolve("empty-payload"));

        happyPathHandshake();
        wrongUidRejected();
        alreadyDeadHostStillLaunches();
        startFailureAndTimeoutFallback();
        normalLaunchStillUsesCompose();
        disposeCancelsTimersAndUnlinksDeath();

        System.out.println("PASS: " + assertions + " WeChat cold restart handshake and guard assertions");
    }

    private static void happyPathHandshake() {
        resetState();
        final Activity[] stopped = new Activity[1];
        WechatRestartBridge.selfStopperForTest = a -> stopped[0] = a;

        Activity host = newActivity("com.tencent.mm");
        ApplicationInfo moduleApp = new ApplicationInfo();
        moduleApp.uid = 10123;
        host.getPackageManager().apps.put("dev.mindlink", moduleApp);

        SettingsShell.performRestart(host);
        check(host.launches.size() == 1, "performRestart starts module trampoline once");
        check(stopped[0] == null, "host does not stop before trampoline confirms receipt");
        Intent trampoline = host.launches.get(0);
        check(WechatRestartBridge.ACTION_RESTART_WECHAT.equals(trampoline.getAction()),
                "trampoline uses restart action");
        check("dev.mindlink".equals(trampoline.pkg) && "wex.ui.core.MainActivity".equals(trampoline.cls),
                "trampoline targets dev.mindlink MainActivity");
        int expectedFlags = Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
                | Intent.FLAG_ACTIVITY_NO_ANIMATION;
        check((trampoline.flags & expectedFlags) == expectedFlags,
                "trampoline sets NEW_TASK|MULTIPLE_TASK|EXCLUDE_FROM_RECENTS|NO_ANIMATION");
        Bundle handoff = trampoline.getBundleExtra(WechatRestartBridge.EXTRA_HANDOFF_BUNDLE);
        IBinder token = handoff == null ? null : handoff.getBinder(WechatRestartBridge.EXTRA_HOST_BINDER);
        check(token instanceof Binder, "handoff bundle carries host IBinder");
        Binder hostToken = (Binder) token;

        List<Handler.Scheduled> scheduled = Handler.timedForTest();
        check(scheduled.size() == 1 && scheduled.get(0).delayMs == WechatRestartBridge.HANDOFF_TIMEOUT_MS,
                "host schedules 3000ms handoff fallback timeout");

        // Switch to module process MainActivity
        Application.process = "dev.mindlink";
        Activity trampolineAct = newActivity("dev.mindlink");
        trampolineAct.setIntent(trampoline);
        trampolineAct.getResources().getConfiguration().uiMode = 0x20;
        trampolineAct.getPackageManager().packages.put("com.tencent.mm", new PackageInfo("8.0.76", 1));

        View view = AboutPageBuilder.build(trampolineAct, null);
        check(view instanceof ViewGroup, "AboutPageBuilder returns restart trampoline view");
        check(view.getTag() == null && dalvik.system.InMemoryDexClassLoader.attempts == 0,
                "restart trampoline never loads Compose payload");
        View label = ((ViewGroup) view).getChildAt(0);
        check(label instanceof TextView && ((TextView) label).getText().toString().contains("正在重启微信"),
                "restart view renders status message");
        check(AboutPageBuilder.back(trampolineAct), "back press is intercepted while restart session is active");

        AboutPageBuilder.lifecycle(trampolineAct, true);
        AboutPageBuilder.lifecycle(trampolineAct, true); // idempotent on second resume
        check(hostToken.deathRecipients.size() == 1, "module links DeathRecipient to host IBinder once");
        Handler.drainForTest();
        check(stopped[0] == host, "confirmed CODE_CONFIRM_KILL stops host WeChat");
        check(Handler.timedForTest().stream().noneMatch(s -> s.delayMs == WechatRestartBridge.HANDOFF_TIMEOUT_MS),
                "confirm cancels host handoff timeout");
        check(Handler.timedForTest().stream().anyMatch(s -> s.delayMs == WechatRestartBridge.DEATH_WAIT_TIMEOUT_MS),
                "module schedules 2500ms death wait fallback");

        hostToken.simulateDeathForTest();
        Handler.drainForTest();
        check(Handler.timedForTest().stream().noneMatch(s -> s.delayMs == WechatRestartBridge.DEATH_WAIT_TIMEOUT_MS),
                "binderDied cancels death wait timeout");
        Handler.Scheduled launchItem = Handler.timedForTest().stream()
                .filter(s -> s.delayMs == WechatRestartBridge.LAUNCH_DELAY_AFTER_DEATH_MS)
                .findFirst().orElse(null);
        check(launchItem != null && trampolineAct.launches.isEmpty(),
                "module waits 250ms after death before launching WeChat");

        launchItem.task.run();
        check(trampolineAct.launches.size() == 1, "delayed launch starts WeChat once");
        Intent relaunch = trampolineAct.launches.get(0);
        int relaunchFlags = Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_CLEAR_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED;
        check((relaunch.flags & relaunchFlags) == relaunchFlags,
                "relaunch sets NEW_TASK|CLEAR_TASK|RESET_TASK_IF_NEEDED");
        check(hostToken.deathRecipients.isEmpty(), "relaunch unlinks DeathRecipient");

        Handler.Scheduled finishItem = Handler.timedForTest().stream()
                .filter(s -> s.delayMs == WechatRestartBridge.FINISH_DELAY_MS)
                .findFirst().orElse(null);
        check(finishItem != null && trampolineAct.finishedTasks == 0,
                "module schedules finishAndRemoveTask after 200ms");
        finishItem.task.run();
        check(trampolineAct.finishedTasks == 1, "trampoline finishes and removes its ephemeral task");

        AboutPageBuilder.dispose(trampolineAct);
        check(!AboutPageBuilder.back(trampolineAct), "dispose clears restart session");

        // Verify SettingsShell.confirmRestart message + positive button triggers WechatRestartBridge.
        resetState();
        WechatRestartBridge.selfStopperForTest = a -> {};
        Activity confirmHost = newActivity("com.tencent.mm");
        ApplicationInfo modInfo = new ApplicationInfo();
        modInfo.uid = 10123;
        confirmHost.getPackageManager().apps.put("dev.mindlink", modInfo);
        AlertDialog.lastShown = null;
        AlertDialog.Builder.lastMessage = null;
        SettingsShell.confirmRestart(confirmHost);
        check(AlertDialog.lastShown != null && AlertDialog.lastShown.shown, "confirmRestart shows dialog");
        check(AlertDialog.Builder.lastMessage != null
                        && AlertDialog.Builder.lastMessage.contains("自动重新启动"),
                "confirmRestart dialog describes auto restart");
        check(confirmHost.launches.isEmpty(), "confirmRestart waits for user confirmation");
        AlertDialog.lastShown.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        check(confirmHost.launches.size() == 1
                        && WechatRestartBridge.ACTION_RESTART_WECHAT.equals(confirmHost.launches.get(0).getAction()),
                "clicking confirmRestart positive button launches restart trampoline");
        Handler.timedForTest().get(0).task.run();
    }

    private static void wrongUidRejected() throws Throwable {
        resetState();
        final Activity[] stopped = new Activity[1];
        WechatRestartBridge.selfStopperForTest = a -> stopped[0] = a;

        Activity host = newActivity("com.tencent.mm");
        ApplicationInfo moduleApp = new ApplicationInfo();
        moduleApp.uid = 10123;
        host.getPackageManager().apps.put("dev.mindlink", moduleApp);

        WechatRestartBridge.requestRestart(host);
        Intent trampoline = host.launches.get(0);
        IBinder token = trampoline.getBundleExtra(WechatRestartBridge.EXTRA_HANDOFF_BUNDLE)
                .getBinder(WechatRestartBridge.EXTRA_HOST_BINDER);

        Binder.callingUid = 99999;
        Parcel parcel = Parcel.obtain();
        parcel.writeInterfaceToken(WechatRestartBridge.DESCRIPTOR);
        boolean accepted = token.transact(WechatRestartBridge.CODE_CONFIRM_KILL, parcel, null, IBinder.FLAG_ONEWAY);
        parcel.recycle();
        Handler.drainForTest();
        check(!accepted && stopped[0] == null, "wrong calling UID is rejected and does not stop WeChat");

        // Trigger timeout cleanly to clear IN_FLIGHT for subsequent tests.
        Handler.timedForTest().get(0).task.run();
        check(stopped[0] == host, "host timeout fallback clears pending state after rejected confirm");
    }

    private static void alreadyDeadHostStillLaunches() {
        resetState();
        Application.process = "dev.mindlink";
        Binder deadHost = new Binder();
        deadHost.deadOnLink = true;

        Intent trampoline = new Intent(WechatRestartBridge.ACTION_RESTART_WECHAT);
        Bundle handoff = new Bundle();
        handoff.putBinder(WechatRestartBridge.EXTRA_HOST_BINDER, deadHost);
        trampoline.putExtra(WechatRestartBridge.EXTRA_HANDOFF_BUNDLE, handoff);

        Activity act = newActivity("dev.mindlink");
        act.setIntent(trampoline);
        // Leave com.tencent.mm absent from pm.packages to also cover LauncherUI fallback intent.
        View view = AboutPageBuilder.build(act, null);
        check(view != null, "trampoline builds with valid dead host binder");
        AboutPageBuilder.lifecycle(act, true);

        Handler.Scheduled launchItem = Handler.timedForTest().stream()
                .filter(s -> s.delayMs == WechatRestartBridge.LAUNCH_DELAY_AFTER_DEATH_MS)
                .findFirst().orElse(null);
        check(launchItem != null, "DeadObjectException on linkToDeath still schedules delayed launch");
        launchItem.task.run();
        check(act.launches.size() == 1, "fallback LauncherUI launch starts when pm.getLaunchIntentForPackage returns null");
        Intent launch = act.launches.get(0);
        check(Intent.ACTION_MAIN.equals(launch.getAction())
                        && WechatRestartBridge.WECHAT_PACKAGE.equals(launch.pkg)
                        && WechatRestartBridge.WECHAT_LAUNCHER.equals(launch.cls),
                "fallback launch targets com.tencent.mm LauncherUI");
    }

    private static void startFailureAndTimeoutFallback() {
        resetState();
        final Activity[] stopped = new Activity[1];
        WechatRestartBridge.selfStopperForTest = a -> stopped[0] = a;

        Activity host = newActivity("com.tencent.mm");
        host.throwOnStart = true;
        WechatRestartBridge.requestRestart(host);
        check(stopped[0] == host, "startActivity failure falls back immediately to stopHostSelf");
        check(ImagePicker.toasts.size() == 1 && ImagePicker.toasts.get(0).contains("未能拉起自动重启组件"),
                "startActivity failure shows manual restart toast");

        // Now test 3000ms handoff timeout without startActivity throwing
        resetState();
        stopped[0] = null;
        WechatRestartBridge.selfStopperForTest = a -> stopped[0] = a;
        Activity host2 = newActivity("com.tencent.mm");
        WechatRestartBridge.requestRestart(host2);
        check(stopped[0] == null && Handler.timedForTest().size() == 1,
                "host waits for trampoline confirmation before stopping");
        Handler.timedForTest().get(0).task.run();
        check(stopped[0] == host2, "3000ms timeout executes stopHostSelf fallback");
        check(ImagePicker.toasts.size() == 1 && ImagePicker.toasts.get(0).contains("未能拉起自动重启组件"),
                "3000ms timeout shows manual restart toast");
    }

    private static void normalLaunchStillUsesCompose() {
        resetState();
        Application.process = "dev.mindlink";

        // 1. Null intent
        Activity normal = newActivity("dev.mindlink");
        check(WechatRestartBridge.tryBuild(normal, null) == null, "null intent uses normal MainActivity");

        // 2. Non-null savedInstanceState even with restart action
        Activity savedAct = newActivity("dev.mindlink");
        Intent restartIntent = new Intent(WechatRestartBridge.ACTION_RESTART_WECHAT);
        Bundle b = new Bundle();
        b.putBinder(WechatRestartBridge.EXTRA_HOST_BINDER, new Binder());
        restartIntent.putExtra(WechatRestartBridge.EXTRA_HANDOFF_BUNDLE, b);
        savedAct.setIntent(restartIntent);
        check(WechatRestartBridge.tryBuild(savedAct, new Bundle()) == null,
                "savedInstanceState != null falls through to normal MainActivity");

        // 3. Normal ACTION_MAIN fails closed into ComposePayloadBridge instead of intercepting
        normal.setIntent(new Intent(Intent.ACTION_MAIN));
        try {
            AboutPageBuilder.build(normal, null);
            throw new AssertionError("expected ComposePayloadBridge path");
        } catch (IllegalStateException expected) {
            check(expected.getMessage().contains("Material3/Compose desktop failed"),
                    "normal launch delegates to ComposePayloadBridge");
        }
        check(!AboutPageBuilder.back(normal), "normal MainActivity back falls through");
    }

    private static void disposeCancelsTimersAndUnlinksDeath() {
        resetState();
        Application.process = "dev.mindlink";
        Binder hostBinder = new Binder();

        Intent trampoline = new Intent(WechatRestartBridge.ACTION_RESTART_WECHAT);
        Bundle handoff = new Bundle();
        handoff.putBinder(WechatRestartBridge.EXTRA_HOST_BINDER, hostBinder);
        trampoline.putExtra(WechatRestartBridge.EXTRA_HANDOFF_BUNDLE, handoff);

        Activity act = newActivity("dev.mindlink");
        act.setIntent(trampoline);
        act.getPackageManager().packages.put("com.tencent.mm", new PackageInfo("8.0.76", 1));
        AboutPageBuilder.build(act, null);
        AboutPageBuilder.lifecycle(act, true);
        check(hostBinder.deathRecipients.size() == 1 && !Handler.timedForTest().isEmpty(),
                "active restart session holds death link and wait timer");

        AboutPageBuilder.dispose(act);
        check(hostBinder.deathRecipients.isEmpty() && Handler.timedForTest().isEmpty(),
                "dispose unlinks DeathRecipient and removes all scheduled callbacks");

        hostBinder.simulateDeathForTest();
        Handler.drainForTest();
        check(act.launches.isEmpty() && Handler.timedForTest().isEmpty(),
                "disposed session does not launch WeChat on late death callback");
    }
}
