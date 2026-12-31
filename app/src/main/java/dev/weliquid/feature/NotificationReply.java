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
 * Only WeChat 8.0.76. History follows active notifications and native replacement. */
final class NotificationReply extends XC_MethodHook {
    private static final String ACTION = "dev.weliquid.REPLY", TEXT = ACTION + ".text", TOKEN = ACTION + ".token";
    private static Context app;
    private static ClassLoader host;
    private static NotificationReply instance;
    private static volatile NotificationRetention retention;
    private static volatile boolean enabled;
    private static volatile boolean bubbles;
    private record Incoming(String talker, String member) {}
    private final ThreadLocal<Incoming> incoming = new ThreadLocal<>();
    private static volatile int gestures;
    private record Post(Notification original, String talker) {}
    private final ThreadLocal<Post> current = new ThreadLocal<>();
    private final Field conversation, notification;
    private Method queue, post;
    private Constructor<?> scene;
    private static final String HISTORY = ACTION + ".history";
    private static final String MEMBER = ACTION + ".member", ROOM = ACTION + ".room", ACCOUNT = ACTION + ".account";
    private record Cancelled(Notification notification, long time) {}
    private final java.util.ArrayDeque<Cancelled> cancelled = new java.util.ArrayDeque<>();
    private final ThreadLocal<String> replacingTalker = new ThreadLocal<>();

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
        if (host == null) return;
        if (instance != null) {
            refreshRetention();
            return;
        }
        if (!enabled && !bubbles) return;
        try {
            if (!"8.0.76".equals(app.getPackageManager().getPackageInfo("com.tencent.mm", 0).versionName))
                throw new IllegalStateException();
            instance = new NotificationReply();
            instance.captureIncoming();
            instance.captureMessage();
            instance.resolveAvatar();
            refreshRetention();
        } catch (Throwable error) {
            enabled = false;
            bubbles = false;
            XposedBridge.log("WeLiquid: 通知快捷回复不可用 " + error.getClass().getSimpleName());
            app.getMainExecutor().execute(() -> Toast.makeText(app, "当前微信版本未能启用通知快捷回复", Toast.LENGTH_SHORT).show());
        }
    }

    private static void refreshRetention() {
        boolean delay = enabled && WexStore.INSTANCE.getBool("notification_delay", false);
        boolean keep = bubbles && WexStore.INSTANCE.getBool("notification_bubble_keep", false);
        if (retention == null && (delay || keep)) retention = NotificationRetention.install(app, host);
        if (retention != null) retention.configure(delay, keep);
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
                PendingResult pending = goAsync();
                java.util.concurrent.CompletableFuture.supplyAsync(() -> ReplyRoute.verify(intent))
                        .completeOnTimeout(null, 5, java.util.concurrent.TimeUnit.SECONDS)
                        .whenCompleteAsync((route, error) -> {
                            try {
                                if (route != null && reply(intent, route)) return;
                            } catch (ReflectiveOperationException | RuntimeException ignored) {
                                // The host may have switched accounts or closed the chat.
                            } finally { pending.finish(); }
                            Toast.makeText(app, "快捷回复未完成，请打开微信确认", Toast.LENGTH_SHORT).show();
                        }, app.getMainExecutor());
            }
        };
        Method notify = NotificationManager.class.getDeclaredMethod("notify", String.class, int.class, Notification.class);
        Method cancel = NotificationManager.class.getDeclaredMethod("cancel", String.class, int.class);
        Method replace = host.loadClass("com.tencent.mm.booter.notification.a")
                .getDeclaredMethod("a", item, host.loadClass("qm.z"));
        var installed = new java.util.ArrayList<Unhook>();
        app.registerReceiver(receiver, new IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED);
        try {
            installed.add(XposedBridge.hookMethod(publish, this));
            installed.add(XposedBridge.hookMethod(notify, new PublishHook()));
            XC_MethodHook identify = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) throws IllegalAccessException {
                    Incoming source = incoming.get();
                    if (source == null || source.member == null
                            || !source.talker.equals(conversation.get(p.thisObject))
                            || !(notification.get(p.thisObject) instanceof Notification original)) return;
                    original.extras.putString(MEMBER, source.member);
                    original.extras.putString(ROOM, source.talker);
                    original.extras.putString(ACCOUNT, SelfProfile.accountFromPreferences());
                }
            };
            for (var constructor : item.getDeclaredConstructors())
                installed.add(XposedBridge.hookMethod(constructor, identify));
            installed.add(XposedBridge.hookMethod(replace, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) throws IllegalAccessException {
                    p.setObjectExtra(TOKEN, replacingTalker.get());
                    replacingTalker.set(p.args[0] == null ? null : (String)conversation.get(p.args[0]));
                }
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (p.getObjectExtra(TOKEN) instanceof String previous) replacingTalker.set(previous);
                    else replacingTalker.remove();
                }
            }));
            installed.add(XposedBridge.hookMethod(cancel, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    String talker = replacingTalker.get();
                    if (talker == null || (!enabled && !bubbles)) return;
                    try {
                        String account = SelfProfile.accountFromPreferences();
                        for (var active : ((NotificationManager)p.thisObject).getActiveNotifications()) {
                            if (active.getId() != (Integer)p.args[1] || !java.util.Objects.equals(active.getTag(), p.args[0])
                                    || !historyMatches(active.getNotification(), account, talker)) continue;
                            synchronized (cancelled) {
                                long now = android.os.SystemClock.elapsedRealtime();
                                cancelled.removeIf(entry -> now - entry.time > 1500);
                                if (cancelled.size() >= 8) cancelled.removeFirst();
                                cancelled.addLast(new Cancelled(active.getNotification().clone(), now));
                            }
                        }
                    } catch (RuntimeException ignored) { /* Native cancellation still proceeds. */ }
                }
            }));
            android.util.Log.i("WeLiquidReply", "ready");
        } catch (RuntimeException | Error e) {
            for (int i = installed.size() - 1; i >= 0; i--) {
                try { installed.get(i).unhook(); }
                catch (RuntimeException | LinkageError cleanup) { e.addSuppressed(cleanup); }
            }
            try { app.unregisterReceiver(receiver); }
            catch (RuntimeException cleanup) { e.addSuppressed(cleanup); }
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

    // ShadeReply WeChatMethods.avatar / WeChatNotifications.loadAvatar @270a570.
    private volatile Method avatar;
    private Method contactAvatar;
    private Object loader;
    private String avatarAccount;
    private final LinkedHashMap<String, android.graphics.drawable.Icon> icons = new LinkedHashMap<>();
    private final java.util.Set<String> avatarPending = new java.util.HashSet<>();
    private final LinkedHashMap<String, Long> avatarFetched = new LinkedHashMap<>();
    private final android.os.Handler avatarHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService avatarIo = new java.util.concurrent.ThreadPoolExecutor(
            1, 1, 30, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.ArrayBlockingQueue<>(16),
            task -> new Thread(task, "WeLiquid-member-avatar"), new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());

    private void resolveAvatar() {
        try {
            Method reader = host.loadClass("com.tencent.mm.modelavatar.g").getDeclaredMethod("a", String.class);
            if (java.lang.reflect.Modifier.isStatic(reader.getModifiers())
                    && reader.getReturnType() == android.graphics.Bitmap.class) {
                reader.setAccessible(true);
                contactAvatar = reader;
            }
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            android.util.Log.i("WeLiquidReply", "contact avatar reader unavailable");
        }
        HostTargetResolver.resolveMethod("wechat.notification.memberAvatar", new HostTargetResolver.MethodSpec()
                .parameterTypes("android.content.Context", "java.lang.String", "java.lang.String")
                .returnType("android.graphics.Bitmap").usingExactStrings("MicroMsg.NotificationAvatar", "wcf://avatar/"),
                new HostTargetResolver.MethodCallback() {
                    public void onFailure(Throwable error) { resolveAvatarFallback(); }
                    public void onResolved(Method method) { method.setAccessible(true); avatar = method; }
                });
    }

    // The host's avatar reader keeps the same signature when its diagnostic
    // strings are folded or translated. Resolve by the stable URI marker too.
    private void resolveAvatarFallback() {
        HostTargetResolver.resolveMethod("wechat.notification.memberAvatarFallback", new HostTargetResolver.MethodSpec()
                .parameterTypes("android.content.Context", "java.lang.String", "java.lang.String")
                .returnType("android.graphics.Bitmap").usingStrings("wcf://avatar/"),
                new HostTargetResolver.MethodCallback() {
                    public void onFailure(Throwable error) {
                        android.util.Log.i("WeLiquidReply", "avatar unavailable");
                    }
                    public void onResolved(Method method) {
                        method.setAccessible(true);
                        avatar = method;
                    }
                });
    }

    private synchronized boolean freshAvatar(String account, String member) {
        Long fetched = avatarFetched.get(account + ':' + member);
        return fetched != null && android.os.SystemClock.elapsedRealtime() - fetched <= 300_000;
    }

    private android.graphics.drawable.Icon memberIcon(String account, String member) {
        synchronized (this) {
            if (!account.equals(avatarAccount)) {
                icons.clear();
                avatarFetched.clear();
                loader = null;
                avatarAccount = account;
            }
            if (icons.containsKey(member) && freshAvatar(account, member)) return icons.get(member);
        }
        try {
            android.graphics.Bitmap image = null;
            if (contactAvatar != null) {
                try { image = (android.graphics.Bitmap)contactAvatar.invoke(null, member); }
                catch (ReflectiveOperationException | RuntimeException unavailable) {
                    android.util.Log.i("WeLiquidReply", "contact avatar deferred");
                }
            }
            Method method = avatar;
            if (image == null && method != null && loader == null) {
                var ctor = method.getDeclaringClass().getDeclaredConstructor(Context.class);
                ctor.setAccessible(true);
                loader = ctor.newInstance(app);
            }
            if (image == null && method != null) image = (android.graphics.Bitmap)method.invoke(loader, app, member, "");
            if (image != null && !image.isRecycled()) {
                android.graphics.Bitmap bitmap = image;
                int side = Math.min(96, Math.min(bitmap.getWidth(), bitmap.getHeight()));
                var icon = android.graphics.drawable.Icon.createWithBitmap(android.graphics.Bitmap.createScaledBitmap(bitmap, side, side, true));
                synchronized (this) {
                    icons.put(member, icon);
                    avatarFetched.put(account + ':' + member, android.os.SystemClock.elapsedRealtime());
                    if (avatarFetched.size() > 48) avatarFetched.remove(avatarFetched.keySet().iterator().next());
                    if (icons.size() > 48) icons.remove(icons.keySet().iterator().next());
                }
                return icon;
            }
        } catch (ReflectiveOperationException | RuntimeException error) {
            android.util.Log.i("WeLiquidReply", "native member avatar deferred: " + error.getClass().getSimpleName());
        }
        return null;
    }

    // Never fetch avatars or query storage on the synchronous notification delivery path.
    private void requestMemberIcon(String account, String talker, String member) {
        requestMemberIcon(account, talker, member, 0);
    }

    private void requestMemberIcon(String account, String talker, String member, int attempt) {
        String key = account + ':' + talker + ':' + member;
        synchronized (avatarPending) {
            if (avatarPending.size() >= 16 || !avatarPending.add(key)) return;
        }
        try { avatarIo.execute(() -> {
            boolean resolvedAvatar = false;
            try {
                if (!account.equals(SelfProfile.accountFromPreferences())) return;
                android.graphics.drawable.Icon icon = memberIcon(account, member);
                if (icon == null && HostDatabaseBridge.isReady()) {
                    long version = HostDatabaseBridge.captureVersion();
                    try {
                        var rows = HostDatabaseBridge.query(
                                "SELECT reserved2 AS avatarUrl, reserved1 AS bigAvatarUrl FROM img_flag WHERE username=? LIMIT 1", new String[]{member});
                        if (!rows.isEmpty() && HostDatabaseBridge.readCaptureCurrent() && version == HostDatabaseBridge.captureVersion()) {
                            android.graphics.Bitmap bitmap = null;
                            for (String column : new String[]{"avatarUrl", "bigAvatarUrl"}) {
                                if (!(rows.get(0).get(column) instanceof String url) || url.isBlank()) continue;
                                try { bitmap = SelfProfile.download(url); break; }
                                catch (Exception unavailable) { /* Try the host's other avatar resolution. */ }
                            }
                            if (bitmap != null) {
                                if (!account.equals(SelfProfile.accountFromPreferences())
                                        || version != HostDatabaseBridge.captureVersion()) return;
                                int side = Math.min(96, Math.min(bitmap.getWidth(), bitmap.getHeight()));
                                icon = android.graphics.drawable.Icon.createWithBitmap(android.graphics.Bitmap.createScaledBitmap(bitmap, side, side, true));
                                synchronized (this) {
                                    if (!account.equals(avatarAccount)) { icons.clear(); avatarAccount = account; loader = null; }
                                    icons.put(member, icon);
                                    if (icons.size() > 48) icons.remove(icons.keySet().iterator().next());
                                    avatarFetched.put(account + ':' + member, android.os.SystemClock.elapsedRealtime());
                                    if (avatarFetched.size() > 48) avatarFetched.remove(avatarFetched.keySet().iterator().next());
                                }
                            }
                        }
                    } catch (Exception unavailable) {
                        android.util.Log.i("WeLiquidReply", "avatar storage deferred: " + unavailable.getClass().getSimpleName());
                    }
                }
                if (icon != null) {
                    resolvedAvatar = true;
                    avatarHandler.post(() -> refreshMemberIcons(account, talker, member, 0));
                }
            } catch (Exception error) {
                android.util.Log.i("WeLiquidReply", "member avatar deferred: " + error.getClass().getSimpleName());
            } finally {
                synchronized (avatarPending) { avatarPending.remove(key); }
                if (!resolvedAvatar && attempt < 2) avatarHandler.postDelayed(() -> {
                    if (account.equals(SelfProfile.accountFromPreferences()))
                        requestMemberIcon(account, talker, member, attempt + 1);
                }, attempt == 0 ? 1000 : 3000);
            }
        }); } catch (java.util.concurrent.RejectedExecutionException error) {
            synchronized (avatarPending) { avatarPending.remove(key); }
        }
    }

    // Use one avatar per raw member across the entire notification. Another member's
    // lookup may finish before Android exposes the preceding notify() on the same slot.
    private boolean syncMemberIcons(String account, java.util.List<Notification.MessagingStyle.Message> messages) {
        var available = new LinkedHashMap<String, android.graphics.drawable.Icon>();
        for (var message : messages) {
            var sender = message.getSenderPerson();
            if (sender == null || sender.getKey() == null) continue;
            if (sender.getIcon() != null) available.put(sender.getKey(), sender.getIcon());
        }
        synchronized (this) {
            if (account.equals(avatarAccount)) available.putAll(icons);
        }
        boolean changed = false;
        var iterator = messages.listIterator();
        while (iterator.hasNext()) {
            var message = iterator.next();
            var sender = message.getSenderPerson();
            if (sender == null || sender.getKey() == null) continue;
            var icon = available.get(sender.getKey());
            if (icon != null && sender.getIcon() != icon) {
                var copy = new Notification.MessagingStyle.Message(message.getText(), message.getTimestamp(),
                        sender.toBuilder().setIcon(icon).build());
                if (message.getDataMimeType() != null) copy.setData(message.getDataMimeType(), message.getDataUri());
                copy.getExtras().putAll(message.getExtras());
                iterator.set(copy);
                message = copy;
                changed = true;
            }
            // Carry the identity through notification history and SystemUI view reuse.
            message.getExtras().putString(MEMBER, sender.getKey());
        }
        return changed;
    }

    private void refreshMemberIcons(String account, String talker, String member, int attempt) {
        if (!account.equals(SelfProfile.accountFromPreferences())) return;
        try {
            NotificationManager manager = app.getSystemService(NotificationManager.class);
            for (var item : manager.getActiveNotifications()) {
                Notification previous = item.getNotification();
                if (!historyMatches(previous, account, talker)) continue;
                var builder = Notification.Builder.recoverBuilder(app, previous.clone());
                if (!(builder.getStyle() instanceof Notification.MessagingStyle style) || !style.isGroupConversation()) continue;
                // Android can still expose the preceding notification, or a later
                // update built before another member's avatar arrived. Reconcile
                // missing rows only; unparcelled Icon instances differ by reference.
                boolean missing = false;
                for (var message : style.getMessages()) {
                    var person = message.getSenderPerson();
                    if (person != null && member.equals(person.getKey()) && person.getIcon() == null) {
                        missing = true;
                        break;
                    }
                }
                if (!missing && attempt > 0) continue;
                boolean changed = syncMemberIcons(account, style.getMessages());
                changed |= syncMemberIcons(account, style.getHistoricMessages());
                if (!changed) continue;
                Notification update = builder.setOnlyAlertOnce(true).build();
                var currentItem = active(manager, previous.extras.getString(TOKEN));
                if (currentItem != null && item.getId() == currentItem.getId()
                        && java.util.Objects.equals(item.getTag(), currentItem.getTag())) {
                    notifyHost(app, manager, item.getTag(), item.getId(), update);
                }
            }
        } catch (RuntimeException error) { android.util.Log.i("WeLiquidReply", "avatar refresh skipped"); }
        if (attempt < 2) avatarHandler.postDelayed(
                () -> refreshMemberIcons(account, talker, member, attempt + 1), attempt == 0 ? 450 : 1500);
    }

    // dealNotify may pass formatted text for pictures/files. Resolve its message
    // field once, as in ShadeReply.hookNotificationEntry, not on every delivery.
    private record GroupSource(Field message, Field room, Field direction, Field from, Field content) {
        private static Field field(Class<?> type, String name) throws NoSuchFieldException {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f;
                } catch (NoSuchFieldException ignored) { }
            }
            throw new NoSuchFieldException(name);
        }
        static GroupSource resolve(Class<?> wrapper) {
            for (Field m : wrapper.getDeclaredFields()) {
                Class<?> type = m.getType();
                if (!type.getName().startsWith("com.tencent.mm.storage.") || java.lang.reflect.Modifier.isStatic(m.getModifiers())) continue;
                try {
                    m.setAccessible(true);
                    Field from = null;
                    try { from = field(type, "field_fromUsername"); }
                    catch (NoSuchFieldException absent) { /* Content still carries the raw group member ID. */ }
                    return new GroupSource(m, field(type, "field_talker"), field(type, "field_isSend"),
                            from, field(type, "field_content"));
                } catch (ReflectiveOperationException | RuntimeException ignored) { }
            }
            return null;
        }
        String member(Object wrapper, String talker) {
            try {
                Object value = message == null ? wrapper : message.get(wrapper);
                if (value == null || talker == null || !talker.equals(room.get(value)) || direction.getInt(value) != 0) return null;
                return NotificationMemberIdentity.resolve(talker,
                        from == null ? null : (String) from.get(value), (String) content.get(value));
            } catch (ReflectiveOperationException | RuntimeException ignored) { return null; }
        }
    }

    private void captureMessage() {
        try {
            Class<?> message = host.loadClass("com.tencent.mm.storage.e9");
            Field from = null;
            try { from = GroupSource.field(message, "field_fromUsername"); }
            catch (NoSuchFieldException absent) { /* Media messages may only carry a content prefix. */ }
            GroupSource source = new GroupSource(null, GroupSource.field(message, "field_talker"),
                    GroupSource.field(message, "field_isSend"), from,
                    GroupSource.field(message, "field_content"));
            Method dispatch = host.loadClass("com.tencent.mm.booter.notification.m0").getDeclaredMethod("a",
                    message, long.class, boolean.class, boolean.class, String.class, int.class,
                    String.class, String.class, Intent.class, boolean.class);
            XposedBridge.hookMethod(dispatch, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    Incoming previous = incoming.get();
                    p.setObjectExtra(TOKEN, previous);
                    String talker = (String)p.args[6];
                    String member = source.member(p.args[0], talker);
                    if (member == null && previous != null && java.util.Objects.equals(talker, previous.talker)) member = previous.member;
                    if (member == null) member = NotificationMemberIdentity.resolve(talker, null, (String)p.args[4]);
                    incoming.set(new Incoming(talker, member));
                }
                @Override protected void afterHookedMethod(MethodHookParam p) {
                    if (p.getObjectExtra(TOKEN) instanceof Incoming previous) incoming.set(previous);
                    else incoming.remove();
                }
            });
        } catch (ReflectiveOperationException | RuntimeException error) {
            android.util.Log.i("WeLiquidReply", "message identity capture unavailable");
        }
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
                        GroupSource groupSource = GroupSource.resolve(method.getParameterTypes()[0]);
                        XposedBridge.hookMethod(method, new XC_MethodHook() {
                            @Override protected void beforeHookedMethod(MethodHookParam p) {
                                p.setObjectExtra(TOKEN, incoming.get());
                                String talker = (String)p.args[1];
                                String member = null;
                                if (talker != null && talker.endsWith("@chatroom")) {
                                    if (groupSource != null) member = groupSource.member(p.args[0], talker);
                                    member = NotificationMemberIdentity.resolve(talker, member,
                                            p.args[2] instanceof String body ? body : null);
                                }
                                Incoming outer = incoming.get();
                                if (member == null && outer != null && java.util.Objects.equals(talker, outer.talker))
                                    member = outer.member;
                                incoming.set(new Incoming(talker, member));
                            }
                            @Override protected void afterHookedMethod(MethodHookParam p) {
                                if (p.getObjectExtra(TOKEN) instanceof Incoming old) incoming.set(old);
                                else incoming.remove();
                            }
                        });
                    }
                });
    }

    private final class PublishHook extends XC_MethodHook {
        @Override protected void beforeHookedMethod(MethodHookParam p) {
            NotificationRetention policy = retention;
            if (policy != null && p.args[0] == null) policy.posting(p);
            if ((!enabled && !bubbles) || !(p.args[2] instanceof Notification original)
                    || !"message_channel_new_id".equals(original.getChannelId())
                    || Notification.CATEGORY_CALL.equals(original.category)
                    || (original.flags & Notification.FLAG_GROUP_SUMMARY) != 0
                    || original.extras.containsKey("wekite.notification.CHAT_INTENT")
                    || original.extras.containsKey(TOKEN)) return;
            Post post = current.get();
            Incoming source = incoming.get();
            String talker = source == null ? null : source.talker;
            if (post != null) {
                if (post.original != original || (talker != null && !talker.equals(post.talker))) return;
                talker = post.talker;
            }
            if (talker == null || talker.isBlank() || talker.startsWith("gh_")
                    || talker.equals("notifymessage") || talker.equals("brandsessionholder")) return;
            String account = SelfProfile.accountFromPreferences();
            if (account.isEmpty()) { android.util.Log.i("WeLiquidReply", "native: no account"); return; }
            try {
                Notification copy = enabled && scene != null ? withReply(original, account, talker) : original;
                if (bubbles) copy = ConversationBubble.prepare(app, copy, account, talker);
                if (copy != original && copy.extras.containsKey(TOKEN)) {
                    try {
                        copy = conversationStyle(copy, original, account, talker,
                                (String)p.args[0], (Integer)p.args[1]);
                    } catch (RuntimeException ignored) { /* Keep the working native reply action. */ }
                }
                if (copy == original) return;
                if (policy != null && p.args[0] == null) {
                    policy.prepare(p, copy, account, copy.extras.getString(TOKEN),
                            original.getBubbleMetadata() == null && copy.getBubbleMetadata() != null);
                }
                p.setObjectExtra(TOKEN, original);
                p.args[2] = copy;
            } catch (RuntimeException error) {
                android.util.Log.w("WeLiquidReply", "native: " + error.getClass().getSimpleName());
            }
        }

        @Override protected void afterHookedMethod(MethodHookParam p) {
            NotificationRetention policy = retention;
            if (policy != null && p.args[0] == null) policy.posted(p);
            if (!(p.getObjectExtra(TOKEN) instanceof Notification original)) return;
            if (!p.hasThrowable()) {
                android.util.Log.i("WeLiquidReply", ((Notification) p.args[2]).extras.containsKey(TOKEN)
                        ? "posted with reply" : "posted with bubble");
                return;
            }
            // Retry once without decoration, keeping the same notification tag and ID.
            Post previous = current.get();
            Incoming previousIncoming = incoming.get();
            incoming.remove();
            current.remove();
            try {
                if (!notifyHost(app, (NotificationManager) p.thisObject, (String) p.args[0], (Integer) p.args[1], original)) return;
                p.setResult(null);
                android.util.Log.w("WeLiquidReply", "restored native post");
            } finally {
                if (previous != null) current.set(previous);
                if (previousIncoming != null) incoming.set(previousIncoming);
            }
        }
    }

    // These calls run under WeChat's UID. The module APK does not post notifications.
    @android.annotation.SuppressLint("NotificationPermission")
    static boolean notifyHost(Context context, NotificationManager manager, String tag, int id, Notification item) {
        if (!"com.tencent.mm".equals(context.getPackageName())
                || context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        manager.notify(tag, id, item);
        return true;
    }

    private static boolean historyMatches(Notification notification, String account, String talker) {
        String token = notification.extras.getString(TOKEN);
        return token != null && ReplyRoute.history(token, account, talker).equals(notification.extras.getString(HISTORY));
    }

    private Notification previousHistory(String account, String talker, String tag, int id) {
        Notification previous = null;
        long posted = Long.MIN_VALUE;
        for (var active : app.getSystemService(NotificationManager.class).getActiveNotifications()) {
            if (!historyMatches(active.getNotification(), account, talker)) continue;
            if (active.getId() == id && java.util.Objects.equals(active.getTag(), tag)) {
                previous = active.getNotification();
                break;
            }
            if (active.getPostTime() > posted) {
                previous = active.getNotification();
                posted = active.getPostTime();
            }
        }
        synchronized (cancelled) {
            long now = android.os.SystemClock.elapsedRealtime();
            var iterator = cancelled.descendingIterator();
            while (iterator.hasNext()) {
                Cancelled entry = iterator.next();
                if (now - entry.time > 1500) { iterator.remove(); continue; }
                if (!historyMatches(entry.notification, account, talker)) continue;
                if (previous == null) previous = entry.notification;
                iterator.remove();
            }
        }
        return previous;
    }

    // Retain unread messages for the authenticated account and conversation.
    // Native replacement briefly cancels the old notification before publishing.
    private Notification conversationStyle(Notification copy, Notification original, String account, String talker, String tag, int id) {
        if (original.extras.containsKey(Notification.EXTRA_MESSAGES) || original.contentView != null
                || original.bigContentView != null
                || original.extras.containsKey(Notification.EXTRA_TEXT_LINES)) return copy;
        // Audio mode is device-wide. Ordinary messages still need their history during a call.
        CharSequence title = original.extras.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence body = original.extras.getCharSequence(Notification.EXTRA_TEXT);
        if (title == null || title.toString().isBlank() || java.util.Set.of("微信", "WeChat", "Weixin").contains(title.toString())) return copy;
        CharSequence full = original.extras.getCharSequence(Notification.EXTRA_BIG_TEXT);
        if (full != null && !full.toString().isBlank()) body = full;
        if (body == null || body.toString().isBlank()) return copy;
        boolean group = talker.endsWith("@chatroom");
        ReplyPreview preview = ReplyPreview.parse(title.toString(), body.toString(), group);
        body = preview.body();
        var participant = new android.app.Person.Builder().setName(preview.sender());
        Incoming source = incoming.get();
        if (group) {
            String member = source != null && talker.equals(source.talker) ? source.member : null;
            if (member == null && account.equals(original.extras.getString(ACCOUNT))
                    && talker.equals(original.extras.getString(ROOM))) member = original.extras.getString(MEMBER);
            member = NotificationMemberIdentity.resolve(talker, member, null);
            if (member != null) participant.setKey(member);
        } else {
            participant.setKey(talker);
            if (original.getLargeIcon() != null) participant.setIcon(original.getLargeIcon());
        }
        android.app.Person person = participant.build();
        Notification.MessagingStyle style = new Notification.MessagingStyle(new android.app.Person.Builder()
                .setName("我").build()).setGroupConversation(group);
        if (group) style.setConversationTitle(title);
        long time = original.when > 0 ? original.when : System.currentTimeMillis();
        Notification previous = previousHistory(account, talker, tag, id);
        if (previous != null) {
            android.os.Bundle[] entries = previous.extras.getParcelableArray(Notification.EXTRA_MESSAGES, android.os.Bundle.class);
            var messages = new java.util.ArrayList<Notification.MessagingStyle.Message>();
            if (entries != null) for (android.os.Bundle entry : entries) {
                if (entry == null || entry.getCharSequence("text") == null) continue;
                android.app.Person prior = entry.getParcelable("sender_person", android.app.Person.class);
                if (group && prior != null) {
                    android.os.Bundle extras = entry.getBundle("extras");
                    String key = extras == null ? null : NotificationMemberIdentity.resolve(talker, extras.getString(MEMBER), null);
                    if (key != null && !key.equals(prior.getKey())) prior = prior.toBuilder().setKey(key).build();
                } else if (prior != null && talker.equals(prior.getKey()) && person.getIcon() == null && prior.getIcon() != null) {
                    person = person.toBuilder().setIcon(prior.getIcon()).build();
                }
                messages.add(new Notification.MessagingStyle.Message(entry.getCharSequence("text"), entry.getLong("time"), prior));
            }
            int end = messages.size();
            if (end > 0 && messages.get(end-1).getTimestamp() == time
                    && android.text.TextUtils.equals(messages.get(end-1).getText(), body)
                    && messages.get(end-1).getSenderPerson() != null
                    && java.util.Objects.equals(messages.get(end-1).getSenderPerson().getKey(), person.getKey())
                    && android.text.TextUtils.equals(messages.get(end-1).getSenderPerson().getName(), preview.sender())) end--;
            // HyperOS hides historic-only entries until the IME opens. Keep
            // unread entries in the expanded template even before focus.
            for (int i = Math.max(0, end - 6); i < end; ++i) {
                var message = messages.get(i);
                var sender = message.getSenderPerson();
                if (sender != null && person.getKey() != null && person.getKey().equals(sender.getKey()) && person.getIcon() != null) {
                    sender = sender.toBuilder().setIcon(person.getIcon()).build();
                    message = new Notification.MessagingStyle.Message(message.getText(), message.getTimestamp(), sender);
                }
                style.addMessage(message);
            }
        }
        style.addMessage(body, time, person);
        // Every retained sender needs a request under the current conversation. A burst
        // of messages must not abandon earlier senders when the notification token changes.
        if (group && copy.extras.getString(TOKEN) != null) {
            syncMemberIcons(account, style.getMessages());
            java.util.Set<String> members = new java.util.HashSet<>();
            for (var message : style.getMessages()) {
                var sender = message.getSenderPerson();
                if (sender == null || sender.getKey() == null || !members.add(sender.getKey())) continue;
                String member = sender.getKey();
                if (sender.getIcon() != null && freshAvatar(account, member)) continue;
                avatarHandler.postDelayed(() -> requestMemberIcon(account, talker, member), 100);
            }
        }
        return Notification.Builder.recoverBuilder(app, copy.clone()).setStyle(style).build();
    }

    private Notification withReply(Notification prepared, String account, String talker) {
        Notification.Action[] actions = prepared.actions == null ? new Notification.Action[0] : prepared.actions;
        if (actions.length >= 3) return prepared;
        for (Notification.Action action : actions)
            if (action == null || action.getRemoteInputs() != null || action.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_REPLY) return prepared;
        String token = UUID.randomUUID().toString();
        Intent intent = new Intent(ACTION).setPackage(app.getPackageName()).setIdentifier(token);
        ReplyRoute.bind(intent, account, talker);
        PendingIntent send = PendingIntent.getBroadcast(app, 0, intent,
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_ONE_SHOT);
        Notification.Builder builder = Notification.Builder.recoverBuilder(app, prepared.clone());
        builder.getExtras().putInt("dev.weliquid.REPLY.gestures", gestures);
        builder.getExtras().putString(TOKEN, token);
        builder.getExtras().putString(HISTORY, ReplyRoute.history(token, account, talker));
        Notification.Action reply = new Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(app, android.R.drawable.ic_menu_send), "回复", send)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY).setAuthenticationRequired(true)
                .setAllowGeneratedReplies(false).addRemoteInput(new RemoteInput.Builder(TEXT).setLabel("输入消息").build()).build();
        return enabled ? builder.addAction(reply).build() : prepared;
    }

    private static StatusBarNotification active(NotificationManager manager, String token) {
        for (StatusBarNotification n : manager.getActiveNotifications())
            if (token.equals(n.getNotification().extras.getString(TOKEN))) return n;
        return null;
    }

    private boolean reply(Intent intent, ReplyRoute route) throws ReflectiveOperationException {
        String token = intent.getIdentifier();
        if (!enabled || scene == null || !route.current()) return false;
        android.os.Bundle input = RemoteInput.getResultsFromIntent(intent);
        CharSequence text = input == null ? null : input.getCharSequence(TEXT);
        if (text == null || text.toString().isBlank()) return false;
        NotificationManager manager = app.getSystemService(NotificationManager.class);
        StatusBarNotification item = active(manager, token);
        if (item == null || !route.matches(token, item.getNotification().extras.getString(HISTORY))) return false;
        Object target = queue.invoke(null);
        if (target == null || !enabled || !route.current()) return false;
        Object message = scene.newInstance(route.talker(), text.toString(), 1, 0, null);
        if (!enabled || !route.current()) return false;
        if (!Boolean.TRUE.equals(post.invoke(target, message))) return false;
        finishReply(app, token);
        return true;
    }

    // As in ShadeReply, end RemoteInput before cancelling: an immediate cancel
    // can leave a SystemUI history entry even after the app notification is gone.
    static void finishReply(Context context, String token) {
        NotificationRetention policy = retention;
        if (policy != null) policy.replied(token);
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
                manager.cancel(current.getTag(), current.getId());
            } catch (RuntimeException ignored) { android.util.Log.w("WeLiquidReply", "dismiss failed"); }
        }, 2200);
    }
}
