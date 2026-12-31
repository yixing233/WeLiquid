package dev.weliquid.feature;

import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.service.notification.StatusBarNotification;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.UUID;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/** Bounded, process-local deferral of WeChat 8.0.76 message queue cleanup. Never repost. */
final class NotificationRetention extends XC_MethodHook {
    private static final String MARK = "dev.weliquid.retention";
    private static final long EARLY_MS = 3200, NOTICE_MS = 6500, BUBBLE_MS = 300_000;
    private static final int LIMIT = 64;
    private final NotificationManager manager;
    private final PowerManager power;
    private final KeyguardManager keyguard;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ThreadLocal<Integer> removing = new ThreadLocal<>();
    private final LinkedHashMap<Integer, Ticket> posts = new LinkedHashMap<>();
    private volatile boolean delay, keep;
    private final SharedPreferences.OnSharedPreferenceChangeListener login = (prefs, key) -> {
        if (key == null || "login_weixin_username".equals(key)) releaseAll();
    };

    private NotificationRetention(Context app) {
        manager = app.getSystemService(NotificationManager.class);
        power = app.getSystemService(PowerManager.class);
        keyguard = app.getSystemService(KeyguardManager.class);
    }

    static NotificationRetention install(Context app, ClassLoader loader) {
        Unhook queue = null, cancel = null;
        try {
            Method remove = loader.loadClass("pm.g").getDeclaredMethod("d", loader.loadClass("z2.n1"), int.class);
            if (remove.getReturnType() != void.class) return null;
            NotificationRetention policy = new NotificationRetention(app);
            queue = XposedBridge.hookMethod(remove, policy);
            cancel = XposedBridge.hookMethod(NotificationManager.class.getDeclaredMethod(
                    "cancel", String.class, int.class), policy.new Cancel());
            app.getSharedPreferences("com.tencent.mm_preferences", Context.MODE_PRIVATE)
                    .registerOnSharedPreferenceChangeListener(policy.login);
            app.registerReceiver(new BroadcastReceiver() {
                @Override public void onReceive(Context context, Intent intent) {
                    if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) policy.releaseAll();
                }
            }, new IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED);
            return policy;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            if (cancel != null) cancel.unhook();
            if (queue != null) queue.unhook();
            XposedBridge.log("WeLiquid: notification retention unavailable");
            return null;
        }
    }

    // pm.g.d calls cancel(null, id) followed by queue bookkeeping. Leave that bookkeeping,
    // explicit cancellations elsewhere, user gestures and cancelAll entirely native.
    @Override protected void beforeHookedMethod(MethodHookParam p) {
        if (!delay && !keep) return;
        p.setObjectExtra(MARK, removing.get());
        removing.set((Integer) p.args[1]);
    }

    @Override protected void afterHookedMethod(MethodHookParam p) {
        if (p.getObjectExtra(MARK) instanceof Integer previous) removing.set(previous);
        else removing.remove();
    }

    private final class Cancel extends XC_MethodHook {
        @Override protected void beforeHookedMethod(MethodHookParam p) {
            if ((!delay && !keep) || p.args[0] != null) return;
            Integer id = removing.get();
            if (id == null || !id.equals(p.args[1])) return;
            removing.remove();
            try {
                if (defer((NotificationManager) p.thisObject, id)) p.setResult(null);
            } catch (RuntimeException ignored) { /* Preserve native cancellation. */ }
        }
    }

    // Keep no notification objects, recipient names, or message text in the table.
    private final class Ticket implements Runnable {
        final int id;
        final String stamp, owner, shortcut;
        final boolean reply;
        long created, deadline;
        boolean bubble;

        Ticket(int id, String account, String token, String shortcut) {
            this.id = id;
            reply = token != null;
            stamp = reply ? token : UUID.randomUUID().toString();
            owner = ReplyRoute.history(stamp, account, "");
            this.shortcut = shortcut;
        }

        @Override public void run() { expire(this); }

        Notification active(StatusBarNotification[] snapshot) {
            for (StatusBarNotification item : snapshot) {
                if (item.getId() != id || item.getTag() != null
                        || !"com.tencent.mm".equals(item.getPackageName())) continue;
                Notification n = item.getNotification();
                if (!stamp.equals(n.extras.getString(MARK)) || !"message_channel_new_id".equals(n.getChannelId())
                        || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
                return item.isClearable() || (n.flags & Notification.FLAG_BUBBLE) != 0 ? n : null;
            }
            return null;
        }
    }

    void prepare(MethodHookParam p, Notification copy, String account, String token, boolean ownBubble) {
        if ((!delay || token == null) && (!keep || !ownBubble)) return;
        Ticket ticket = new Ticket((int) p.args[1], account, token, ownBubble ? copy.getShortcutId() : null);
        copy.extras.putString(MARK, ticket.stamp);
        p.setObjectExtra(MARK, ticket);
    }

    // Serialize replacement with the expiry check *before* Android sees the new post.
    // If publishing fails the old, already deferred cancellation must still complete.
    synchronized void posting(MethodHookParam p) {
        Ticket old = posts.get((Integer) p.args[1]);
        // A rebuilt notification with the same stamp only updates its presentation
        // (e.g. a late member avatar). Preserve both the creation time and deadline.
        if (old != null && p.args[2] instanceof Notification update
                && old.stamp.equals(update.extras.getString(MARK))) {
            p.setObjectExtra(MARK + ".refresh", old);
            return;
        }
        if (old != null && old.deadline != 0) {
            forget(old);
            p.setObjectExtra(MARK + ".previous", old);
        }
    }

    synchronized void posted(MethodHookParam p) {
        if (p.getObjectExtra(MARK + ".refresh") != null) return;
        int id = (Integer) p.args[1];
        if (p.hasThrowable()) {
            if (p.getObjectExtra(MARK + ".previous") instanceof Ticket old && !posts.containsKey(id)) {
                dismiss(old, null);
            }
            return;
        }
        Ticket old = posts.get(id);
        if (old != null) forget(old);
        if (!(p.getObjectExtra(MARK) instanceof Ticket ticket) || (!keep && !delay)) return;
        if (posts.size() >= LIMIT) {
            var it = posts.values().iterator();
            while (it.hasNext()) {
                if (it.next().deadline == 0) { it.remove(); break; }
            }
            if (posts.size() >= LIMIT) return;
        }
        ticket.created = SystemClock.elapsedRealtime();
        posts.put(ticket.id, ticket);
    }

    synchronized void replied(String token) {
        for (Ticket ticket : posts.values()) {
            if (ticket.stamp.equals(token)) {
                forget(ticket);
                return;
            }
        }
    }

    private synchronized boolean defer(NotificationManager manager, int id) {
        Ticket ticket = posts.get(id);
        if (ticket == null) return false;
        long now = SystemClock.elapsedRealtime();
        Notification n = ticket.active(manager.getActiveNotifications());
        if (n != null && ticket.owner.equals(ReplyRoute.history(ticket.stamp, SelfProfile.accountFromPreferences(), ""))
                && power.isInteractive() && !keyguard.isKeyguardLocked()) {
            boolean bubble = (n.flags & Notification.FLAG_BUBBLE) != 0;
            boolean eligible = bubble
                    ? keep && ticket.shortcut != null && ticket.shortcut.equals(n.getShortcutId())
                        && n.getBubbleMetadata() != null && ticket.shortcut.equals(n.getBubbleMetadata().getShortcutId())
                    : delay && ticket.reply && (ticket.deadline != 0 || now - ticket.created <= EARLY_MS)
                        && background();
            if (eligible) {
                if (ticket.deadline == 0) {
                    ticket.bubble = bubble;
                    ticket.deadline = bubble ? now + BUBBLE_MS : ticket.created + NOTICE_MS;
                    if (main.postDelayed(ticket, ticket.deadline - now)) return true;
                } else if (ticket.bubble == bubble && now < ticket.deadline) {
                    return true;
                }
            }
        }
        forget(ticket);
        return false;
    }

    private static boolean background() {
        var state = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(state);
        return state.importance > ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND;
    }

    private void forget(Ticket ticket) {
        posts.remove(ticket.id);
        if (ticket.deadline != 0) main.removeCallbacks(ticket);
    }

    private synchronized void expire(Ticket ticket) {
        if (posts.get(ticket.id) != ticket) return;
        forget(ticket);
        dismiss(ticket, null);
    }

    private void dismiss(Ticket ticket, StatusBarNotification[] snapshot) {
        try {
            if (ticket.active(snapshot != null ? snapshot : manager.getActiveNotifications()) != null)
                manager.cancel(null, ticket.id);
        } catch (RuntimeException ignored) { /* Never retry against a reused ID. */ }
    }

    synchronized void configure(boolean delay, boolean keep) {
        if (this.delay == delay && this.keep == keep) return;
        this.delay = delay;
        this.keep = keep;
        releaseDisabled(delay, keep);
    }

    private synchronized void releaseAll() {
        releaseDisabled(false, false);
    }

    private void releaseDisabled(boolean allowDelay, boolean allowKeep) {
        if (posts.isEmpty()) return;
        StatusBarNotification[] snapshot = null;
        for (Ticket ticket : posts.values().toArray(new Ticket[0])) {
            if (ticket.deadline == 0) {
                if (!(allowDelay && ticket.reply || allowKeep && ticket.shortcut != null)) forget(ticket);
                continue;
            }
            if (ticket.bubble ? allowKeep : allowDelay) continue;
            if (snapshot == null) {
                try { snapshot = manager.getActiveNotifications(); }
                catch (RuntimeException unavailable) { return; } // Keep the original timeout.
            }
            forget(ticket);
            dismiss(ticket, snapshot);
        }
    }
}
