package dev.weliquid.feature;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.service.notification.StatusBarNotification;
import android.widget.Toast;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.UUID;

import dev.weliquid.WexStore;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/** Native RemoteInput adaptation of Xinhuaaa/shadereply @270a570 (WeChatMethods,
 * WeChatNotifications; compatibility signatures from SymonChu/WeKite, GPL-3.0).
 * Only WeChat 8.0.76. Conversation context lives only in active notifications. */
final class NotificationReply extends XC_MethodHook {
    private static final String ACTION = "dev.weliquid.REPLY", TEXT = ACTION + ".text", TOKEN = ACTION + ".token";
    private static Context app;
    private static ClassLoader host;
    private static NotificationReply instance;
    private static volatile boolean enabled;
    private static volatile boolean bubbles;
    private final ThreadLocal<String> incoming = new ThreadLocal<>();
    private static volatile int gestures;
    private record Post(Notification original, String talker) {}
    private final ThreadLocal<Post> current = new ThreadLocal<>();
    private final Field conversation, notification;
    private Method queue, post;
    private Constructor<?> scene;
    private final ThreadLocal<Boolean> closingReply = new ThreadLocal<>();
    private record Route(String account, String talker) {}
    private final LinkedHashMap<String, Route> routes = new LinkedHashMap<>();

    static synchronized void init(ClassLoader loader, Context context) {
        if (context == null || loader == null) return;
        app = context.getApplicationContext();
        if (app == null) app = context;
        host = loader;
        refresh();
    }

    static int gestureFlags() { return gestures; }

    static synchronized void refresh() {
        enabled = WexStore.INSTANCE.getBool("notification_quick_reply", false);
        bubbles = WexStore.INSTANCE.getBool("notification_bubbles", false);
        gestures = (WexStore.INSTANCE.getBool("notification_pull", false) ? 1 : 0)
                | (WexStore.INSTANCE.getBool("notification_hold", false) ? 2 : 0)
                | (WexStore.INSTANCE.getBool("notification_blur", false) ? 4 : 0);
        if (!enabled && instance != null) {
            synchronized (instance.routes) { instance.routes.clear(); }
        }
        if ((!enabled && !bubbles) || instance != null || host == null) return;
        try {
            if (!"8.0.76".equals(app.getPackageManager().getPackageInfo("com.tencent.mm", 0).versionName))
                throw new IllegalStateException();
            instance = new NotificationReply();
            instance.captureIncoming();
            instance.keepActiveBubble();
        } catch (Throwable error) {
            enabled = false;
            bubbles = false;
            XposedBridge.log("WeLiquid: 通知快捷回复不可用 " + error.getClass().getSimpleName());
            app.getMainExecutor().execute(() -> Toast.makeText(app, "当前微信版本未能启用通知快捷回复", Toast.LENGTH_SHORT).show());
        }
    }

    private NotificationReply() throws ReflectiveOperationException {
        Class<?> item = host.loadClass("com.tencent.mm.booter.notification.NotificationItem");
        conversation = item.getDeclaredField("h");
        notification = item.getDeclaredField("f");
        conversation.setAccessible(true);
        notification.setAccessible(true);
        if (conversation.getType() != String.class || notification.getType() != Notification.class)
            throw new NoSuchFieldException();
        try { resolveSender(); }
        catch (ReflectiveOperationException | RuntimeException failure) {
            scene = null;
            android.util.Log.w("WeLiquidReply", "sender unavailable");
        }
        Method publish = item.getDeclaredMethod("a", Context.class);
        BroadcastReceiver receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (!enabled || !ACTION.equals(intent.getAction())) return;
                try { if (reply(intent)) return; } catch (ReflectiveOperationException | RuntimeException ignored) { }
                Toast.makeText(app, "快捷回复未完成，请打开微信确认", Toast.LENGTH_SHORT).show();
            }
        };
        Method notify = NotificationManager.class.getDeclaredMethod("notify", String.class, int.class, Notification.class);
        app.registerReceiver(receiver, new IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED);
        Unhook itemHook = null;
        try {
            itemHook = XposedBridge.hookMethod(publish, this);
            XposedBridge.hookMethod(notify, new PublishHook());
            android.util.Log.i("WeLiquidReply", "ready");
        } catch (RuntimeException | Error e) {
            if (itemHook != null) itemHook.unhook();
            app.unregisterReceiver(receiver);
            throw e;
        }
    }

    private void resolveSender() throws ReflectiveOperationException {
        queue = host.loadClass("hm0.j1").getDeclaredMethod("d");
        Class<?> base = host.loadClass("com.tencent.mm.modelbase.m1");
        post = host.loadClass("com.tencent.mm.modelbase.r1").getDeclaredMethod("g", base);
        scene = host.loadClass("y11.r0").getDeclaredConstructor(String.class, String.class, int.class, int.class, Object.class);
        if (!base.isAssignableFrom(scene.getDeclaringClass()) || queue.getReturnType() != post.getDeclaringClass()
                || post.getReturnType() != boolean.class) throw new NoSuchMethodException();
        queue.setAccessible(true);
        scene.setAccessible(true);
        post.setAccessible(true);
    }

    // Like ShadeReply, let SystemUI own dismissal once a shortcut became a bubble.
    // Never intercept normal notifications, cancelAll, or an explicit inline reply.
    private void keepActiveBubble() {
        try {
            Method cancel = NotificationManager.class.getDeclaredMethod("cancelAsUser", String.class,
                    int.class, android.os.UserHandle.class);
            XposedBridge.hookMethod(cancel, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    if (!bubbles || Boolean.TRUE.equals(closingReply.get())
                            || !android.os.Process.myUserHandle().equals(p.args[2])) return;
                    NotificationManager nm = (NotificationManager) p.thisObject;
                    for (StatusBarNotification item : nm.getActiveNotifications()) {
                        if (item.getId() != (Integer) p.args[1] || !java.util.Objects.equals(item.getTag(), p.args[0])) continue;
                        if (app.getPackageName().equals(item.getPackageName()) && ConversationBubble.active(item.getNotification()))
                            p.setResult(null);
                        return;
                    }
                }
            });
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            android.util.Log.i("WeLiquidReply", "native bubble dismissal");
        }
    }

    // Keep the host item intact. Bind the recipient only within this synchronous post.
    @Override protected void beforeHookedMethod(MethodHookParam p) throws IllegalAccessException {
        p.setObjectExtra(TOKEN, current.get());
        current.remove();
        if (!enabled && !bubbles) return;
        current.set(new Post((Notification) notification.get(p.thisObject), (String) conversation.get(p.thisObject)));
    }

    @Override protected void afterHookedMethod(MethodHookParam p) {
        if (p.getObjectExtra(TOKEN) instanceof Post previous) current.set(previous);
        else current.remove();
    }

    // ShadeReply's normal delivery path; light push may only have NotificationItem.
    private void captureIncoming() {
        HostTargetResolver.resolveMethod("wechat.notification.dealNotify", new HostTargetResolver.MethodSpec()
                .packages("com.tencent.mm.booter.notification").parameterCount(6)
                .usingExactStrings("jacks dealNotify, talker:%s, msgtype:%d, tipsFlag:%d, isRevokeMesasge:%B content:%s"),
                new HostTargetResolver.MethodCallback() {
                    public void onFailure(Throwable error) { android.util.Log.i("WeLiquidReply", "item only"); }
                    public void onResolved(Method method) {
                        if (method.getParameterTypes()[1] != String.class) return;
                        XposedBridge.hookMethod(method, new XC_MethodHook() {
                            @Override protected void beforeHookedMethod(MethodHookParam p) {
                                p.setObjectExtra(TOKEN, incoming.get());
                                incoming.set((String) p.args[1]);
                            }
                            @Override protected void afterHookedMethod(MethodHookParam p) {
                                if (p.getObjectExtra(TOKEN) instanceof String old) incoming.set(old);
                                else incoming.remove();
                            }
                        });
                    }
                });
    }

    private final class PublishHook extends XC_MethodHook {
        @Override protected void beforeHookedMethod(MethodHookParam p) {
            if ((!enabled && !bubbles) || !(p.args[2] instanceof Notification original)
                    || !"message_channel_new_id".equals(original.getChannelId())
                    || (original.flags & Notification.FLAG_GROUP_SUMMARY) != 0
                    || original.extras.containsKey("wekite.notification.CHAT_INTENT")
                    || original.extras.containsKey(TOKEN)) return;
            Post post = current.get();
            String talker = incoming.get();
            if (post != null) {
                if (post.original != original || (talker != null && !talker.equals(post.talker))) return;
                talker = post.talker;
            }
            if (talker == null || talker.isBlank() || talker.startsWith("gh_")
                    || talker.equals("notifymessage") || talker.equals("brandsessionholder")) return;
            String account = SelfProfile.wxid();
            if (account.isEmpty()) { android.util.Log.i("WeLiquidReply", "native: no account"); return; }
            try {
                Notification copy = enabled && scene != null ? withReply(original, account, talker) : original;
                if (bubbles) copy = ConversationBubble.prepare(app, copy, account, talker);
                if (copy != original && copy.extras.containsKey(TOKEN)) {
                    try {
                        copy = conversationStyle(copy, original, new Route(account, talker),
                                (String)p.args[0], (Integer)p.args[1]);
                    } catch (RuntimeException ignored) { /* Keep the working native reply action. */ }
                }
                if (copy == original) return;
                p.setObjectExtra(TOKEN, original);
                p.args[2] = copy;
            } catch (RuntimeException error) {
                android.util.Log.w("WeLiquidReply", "native: " + error.getClass().getSimpleName());
            }
        }

        @Override protected void afterHookedMethod(MethodHookParam p) {
            if (!(p.getObjectExtra(TOKEN) instanceof Notification original)) return;
            if (!p.hasThrowable()) {
                android.util.Log.i("WeLiquidReply", ((Notification) p.args[2]).extras.containsKey(TOKEN)
                        ? "posted with reply" : "posted with bubble");
                return;
            }
            // Retry once without decoration, keeping the same notification tag and ID.
            Post previous = current.get();
            String previousIncoming = incoming.get();
            incoming.remove();
            current.remove();
            try {
                ((NotificationManager) p.thisObject).notify((String) p.args[0], (Integer) p.args[1], original);
                p.setResult(null);
                android.util.Log.w("WeLiquidReply", "restored native post");
            } finally {
                if (previous != null) current.set(previous);
                if (previousIncoming != null) incoming.set(previousIncoming);
            }
        }
    }

    // Adapted from ShadeReply WeChatNotifications: never combine different
    // accounts, talkers or notification slots. Dismissal ends the context.
    private Notification conversationStyle(Notification copy, Notification original, Route route, String tag, int id) {
        if (original.extras.containsKey(Notification.EXTRA_MESSAGES) || original.bigContentView != null
                || original.extras.containsKey(Notification.EXTRA_TEXT_LINES)) return copy;
        CharSequence title = original.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence body = original.extras.getCharSequence(Notification.EXTRA_TEXT);
        if (title == null || title.toString().isBlank() || java.util.Set.of("微信", "WeChat", "Weixin").contains(title.toString())) return copy;
        CharSequence full = original.extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (full != null && !full.toString().isBlank()) body = full;
        if (body == null || body.toString().isBlank()) return copy;
        boolean group = route.talker.endsWith("@chatroom");
        ReplyPreview preview = ReplyPreview.parse(title.toString(), body.toString(), group);
        body = preview.body();
        android.app.Person person = new android.app.Person.Builder().setName(preview.sender()).build();
        if (!group && original.getLargeIcon() != null) person = person.toBuilder().setIcon(original.getLargeIcon()).build();
        Notification.MessagingStyle style = new Notification.MessagingStyle(new android.app.Person.Builder()
                .setName("我").build()).setGroupConversation(group);
        if (group) style.setConversationTitle(title);
        long time = original.when > 0 ? original.when : System.currentTimeMillis();
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        for (StatusBarNotification item : manager.getActiveNotifications()) {
            if (item.getId() != id || !java.util.Objects.equals(tag, item.getTag())) continue;
            Notification previous = item.getNotification();
            synchronized (routes) {
                if (!route.equals(routes.get(previous.extras.getString(TOKEN)))) break;
            }
            android.os.Bundle[] entries = previous.extras.getParcelableArray(Notification.EXTRA_MESSAGES, android.os.Bundle.class);
            if (entries == null) break;
            var messages = new java.util.ArrayList<Notification.MessagingStyle.Message>();
            for (android.os.Bundle entry : entries) {
                if (entry == null || entry.getCharSequence("text") == null) continue;
                messages.add(new Notification.MessagingStyle.Message(entry.getCharSequence("text"),
                        entry.getLong("time"), entry.getParcelable("sender_person", android.app.Person.class)));
            }
            int end = messages.size();
            if (end > 0 && messages.get(end-1).getTimestamp() == time
                    && android.text.TextUtils.equals(messages.get(end-1).getText(), body)
                    && messages.get(end-1).getSenderPerson() != null
                    && android.text.TextUtils.equals(messages.get(end-1).getSenderPerson().getName(), preview.sender())) end--;
            // HyperOS hides historic-only entries until the IME opens. Keep
            // unread entries in the expanded template even before focus.
            for (int i = Math.max(0, end - 6); i < end; ++i) style.addMessage(messages.get(i));
            break;
        }
        style.addMessage(body, time, person);
        return Notification.Builder.recoverBuilder(app, copy.clone()).setStyle(style).build();
    }

    private Notification withReply(Notification prepared, String account, String talker) {
        Notification.Action[] actions = prepared.actions == null ? new Notification.Action[0] : prepared.actions;
        if (actions.length >= 3) return prepared;
        for (Notification.Action action : actions)
            if (action == null || action.getRemoteInputs() != null || action.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_REPLY) return prepared;
        String token = UUID.randomUUID().toString();
        Intent intent = new Intent(ACTION).setPackage(app.getPackageName()).setIdentifier(token);
        PendingIntent send = PendingIntent.getBroadcast(app, 0, intent,
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_ONE_SHOT);
        Notification.Builder builder = Notification.Builder.recoverBuilder(app, prepared.clone());
        builder.getExtras().putInt("dev.weliquid.REPLY.gestures", gestures);
        builder.getExtras().putString(TOKEN, token);
        Notification.Action reply = new Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(app, android.R.drawable.ic_menu_send), "回复", send)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY).setAuthenticationRequired(true)
                .setAllowGeneratedReplies(false).addRemoteInput(new RemoteInput.Builder(TEXT).setLabel("输入消息").build()).build();
        Notification copy = builder.addAction(reply).build();
        synchronized (routes) {
            if (!enabled) return prepared;
            routes.put(token, new Route(account, talker));
            if (routes.size() > 64) routes.remove(routes.keySet().iterator().next());
        }
        return copy;
    }

    private static StatusBarNotification active(NotificationManager manager, String token) {
        for (StatusBarNotification n : manager.getActiveNotifications())
            if (token.equals(n.getNotification().extras.getString(TOKEN))) return n;
        return null;
    }

    private boolean reply(Intent intent) throws ReflectiveOperationException {
        String token = intent.getIdentifier();
        Route route;
        synchronized (routes) { route = routes.remove(token); }
        if (route == null || !route.account.equals(SelfProfile.wxid())) return false;
        android.os.Bundle input = RemoteInput.getResultsFromIntent(intent);
        CharSequence text = input == null ? null : input.getCharSequence(TEXT);
        if (text == null || text.toString().isBlank()) return false;
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        if (active(manager, token) == null) return false;
        Object target = queue.invoke(null);
        if (target == null || !enabled || !route.account.equals(SelfProfile.wxid())) return false;
        Object message = scene.newInstance(route.talker, text.toString(), 1, 0, null);
        if (!Boolean.TRUE.equals(post.invoke(target, message))) return false;
        finishReply(app, token);
        return true;
    }

    // As in ShadeReply, end RemoteInput before cancelling: an immediate cancel
    // can leave a SystemUI history entry even after the app notification is gone.
    static void finishReply(Context context, String token) {
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            try {
                var options = android.app.BroadcastOptions.makeBasic().setShareIdentityEnabled(true);
                context.sendBroadcast(new Intent(ACTION + ".finished").setPackage("com.android.systemui")
                        .putExtra(TOKEN, token), null, options.toBundle());
            } catch (RuntimeException ignored) { }
        }
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            try {
                NotificationManager manager = context.getSystemService(NotificationManager.class);
                StatusBarNotification current = active(manager, token);
                if (current == null) return; // Already dismissed or replaced by a newer message.
                if (instance != null) instance.closingReply.set(true);
                try { manager.cancel(current.getTag(), current.getId()); }
                finally { if (instance != null) instance.closingReply.remove(); }
            } catch (RuntimeException ignored) { android.util.Log.w("WeLiquidReply", "dismiss failed"); }
        }, 2200);
    }
}
