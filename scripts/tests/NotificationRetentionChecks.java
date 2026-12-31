package dev.weliquid.feature;

import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.PowerManager;

import dev.weliquid.xposed.XC_MethodHook.MethodHookParam;
import dev.weliquid.xposed.XposedBridge;

public final class NotificationRetentionChecks {
    private static final Context app = new Context();
    private static final NotificationManager manager = app.manager;
    private static final NotificationRetention policy =
            NotificationRetention.install(app, NotificationRetentionChecks.class.getClassLoader());
    private static int checks;

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }

    private static Notification post(int id, String token, boolean bubble) {
        Notification n = new Notification();
        if (bubble) {
            n.shortcut = "wl.test";
            n.metadata = new Notification.BubbleMetadata(n.shortcut);
            n.flags = Notification.FLAG_BUBBLE;
        }
        MethodHookParam p = new MethodHookParam();
        p.args = new Object[]{null, id, n};
        policy.posting(p);
        policy.prepare(p, n, "one", token, bubble);
        manager.active.put(id, n);
        policy.posted(p);
        return n;
    }

    private static void refreshAvatar(int id) {
        Notification before = manager.active.get(id);
        Notification copy = new Notification();
        copy.flags = before.flags;
        copy.shortcut = before.shortcut;
        copy.metadata = before.metadata;
        copy.extras.putAll(before.extras);
        MethodHookParam p = new MethodHookParam();
        p.args = new Object[]{null, id, copy};
        policy.posting(p);
        manager.active.put(id, copy);
        policy.posted(p);
    }

    private static boolean queue(int id) throws Throwable {
        MethodHookParam p = new MethodHookParam();
        p.args = new Object[]{new z2.n1(), id};
        policy.beforeHookedMethod(p);
        try {
            return XposedBridge.blocked(manager, null, id);
        } finally {
            policy.afterHookedMethod(p);
        }
    }

    public static void main(String[] args) throws Throwable {
        post(1, "off", true);
        check(!queue(1), "opt-in only");
        policy.configure(true, false);
        post(1, "first", false);
        refreshAvatar(1);
        check(!XposedBridge.blocked(manager, null, 1), "direct cancellation stays native");
        check(!queue(2), "unrelated slot");
        Handler.advance(2100);
        check(queue(1), "early background cancellation");
        refreshAvatar(1);
        Handler.advance(2500);
        check(queue(1) && Handler.tasks.size() == 1, "repeat does not cancel early or extend");
        Handler.advance(1899);
        check(manager.active.containsKey(1), "held until posted + 6500");
        Handler.advance(1);
        check(!manager.active.containsKey(1) && manager.cancels == 1, "bounded delay");
        post(1, "late", false);
        Handler.advance(3201);
        check(!queue(1), "late first cancellation passes through");
        post(1, "foreground", false);
        ActivityManager.importance = 100;
        check(!queue(1), "reading in foreground");
        ActivityManager.importance = 400;
        post(1, "locked", false);
        KeyguardManager.locked = true;
        check(!queue(1), "locked");
        KeyguardManager.locked = false;
        post(1, "asleep", false);
        PowerManager.screen = false;
        check(!queue(1), "screen off");
        PowerManager.screen = true;
        post(1, "dismiss", false);
        check(queue(1), "pending user dismissal");
        manager.active.remove(1);
        Handler.advance(6500);
        check(manager.cancels == 1 && manager.active.isEmpty(), "never repost a dismissed notification");
        post(1, "old", false);
        check(queue(1), "old slot held");
        Runnable stale = Handler.tasks.keySet().iterator().next();
        Notification next = post(1, "next", false);
        stale.run();
        check(manager.active.get(1) == next && Handler.tasks.isEmpty(), "reused slot survives stale callback");
        check(queue(1), "new message has independent deadline");
        manager.active.put(1, new Notification());
        Handler.advance(6500);
        check(manager.active.containsKey(1) && manager.cancels == 1, "unobserved replacement survives");
        post(1, "retained", false);
        check(queue(1), "hold before failed replacement");
        MethodHookParam failed = new MethodHookParam();
        failed.args = new Object[]{null, 1, new Notification()};
        policy.posting(failed);
        Handler.advance(6500);
        check(manager.active.containsKey(1), "no expiry in the middle of a replacement");
        failed.setThrowable(new RuntimeException());
        policy.posted(failed);
        check(!manager.active.containsKey(1), "failed post completes original deferred cleanup");
        post(1, "answered", false);
        check(queue(1), "reply pending");
        policy.replied("answered");
        check(!queue(1) && Handler.tasks.isEmpty(), "reply completion owns dismissal");
        post(1, "summary", false).flags = Notification.FLAG_GROUP_SUMMARY;
        check(!queue(1), "group summary");
        post(1, "other", false).channel = "other";
        check(!queue(1), "other channel");
        post(1, "rejected", false);
        Handler.reject = true;
        check(!queue(1), "fail open when scheduling fails");
        Handler.reject = false;
        policy.configure(false, true);
        post(2, "ordinary", false);
        check(!queue(2), "bubble-only setting does not affect regular posts");
        post(2, null, true).flags = 0;
        check(!queue(2), "metadata without active system bubble");
        post(2, null, true).shortcut = "wl.other";
        check(!queue(2), "mismatched shortcut");
        post(2, null, true);
        Handler.advance(20000);
        check(queue(2), "active system bubble works without quick reply");
        Handler.advance(299999);
        check(queue(2) && Handler.tasks.size() == 1, "bubble deadline cannot slide");
        Handler.advance(1);
        check(!manager.active.containsKey(2), "bubble expires after five minutes");
        policy.configure(true, true);
        post(1, "quick", false);
        post(2, "both", true);
        check(queue(1) && queue(2), "independent settings");
        policy.configure(false, true);
        check(!manager.active.containsKey(1) && manager.active.containsKey(2), "disabling delay keeps bubble");
        app.receiver.onReceive(app, new Intent(Intent.ACTION_SCREEN_OFF));
        check(manager.active.isEmpty() && Handler.tasks.isEmpty(), "screen off completes pending dismissals");
        post(2, null, true);
        check(queue(2), "bubble pending before account switch");
        app.prefs.change.onSharedPreferenceChanged(app.prefs, "login_weixin_username");
        check(manager.active.isEmpty() && Handler.tasks.isEmpty(), "account switch releases pending posts");
        post(2, null, true);
        SelfProfile.login = "two";
        check(!queue(2), "reject stale account even before callback");
        SelfProfile.login = "one";
        post(2, null, true);
        check(queue(2), "held before disabling");
        policy.configure(false, false);
        check(manager.active.isEmpty() && Handler.tasks.isEmpty(), "disable releases only held notifications");
        policy.configure(true, true);
        post(1, "normal", false);
        post(2, "keep", true);
        check(queue(2), "bubble before independent switch");
        Handler.advance(120000);
        refreshAvatar(2);
        Handler.advance(179999);
        check(manager.active.containsKey(2), "avatar refresh preserves an existing bubble");
        Handler.advance(1);
        check(!manager.active.containsKey(2), "avatar refresh does not reset or lose the bubble deadline");
        post(2, "keep-again", true);
        check(queue(2), "new bubble gets an independent deadline");
        policy.configure(true, false);
        check(manager.active.containsKey(1) && !manager.active.containsKey(2), "disabling bubble keeps normal posts");
        policy.configure(false, true);
        for (int i = 0; i < 64; i++) {
            post(i, null, true);
            check(queue(i), "bounded table can hold multiple independent conversations");
        }
        post(100, null, true);
        check(!queue(100) && Handler.tasks.size() == 64, "at capacity do not evict live deadlines");
        policy.configure(false, false);
        check(Handler.tasks.isEmpty() && manager.active.size() == 1 && manager.active.containsKey(100),
                "bulk release cancels held items only");
        System.out.println("PASS notification retention: " + checks + " checks");
    }
}
