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
    private static final String CALL_TEMPLATE = ACTION + ".callTemplate";
    private static Context app;
    private static ClassLoader host;
    private static NotificationReply instance;
    private static volatile NotificationRetention retention;
    private static volatile boolean enabled;
    private static volatile boolean bubbles;
    private record Incoming(String talker, String member, String name) {
        Incoming(String talker, String member) { this(talker, member, null); }

        static Incoming nested(Incoming previous, String talker, String member) {
            if (previous != null && previous.member != null && previous.talker.equals(talker)
                    && (member == null || previous.member.equals(member))) return previous;
            return new Incoming(talker, member);
        }
    }
    private final ThreadLocal<Incoming> incoming = new ThreadLocal<>();
    private static volatile int gestures;
    private record Post(Notification original, String talker) {}
    private final ThreadLocal<Post> current = new ThreadLocal<>();
    private final Field conversation, notification;
    private Method queue, post;
    private Constructor<?> scene;
    private static final String HISTORY = ACTION + ".history";
    private static final String STICKERS = ACTION + ".stickers", STICKER_TIMES = ACTION + ".stickerTimes";
    private static final String MEMBER = ACTION + ".member", ROOM = ACTION + ".room", ACCOUNT = ACTION + ".account";
    private static final String MEMBER_NAME = ACTION + ".memberName";
    private static final String DISPLAY_ONLY = ACTION + ".displayOnly";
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
            instance.captureGroupPreview();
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
                            if (route != null) resetFailedReply(intent.getIdentifier(), route);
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
                    if (source.name != null) original.extras.putString(MEMBER_NAME, source.name);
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

    private android.graphics.Bitmap notificationAvatar(String member) {
        Method method = avatar;
        if (method == null) return null;
        try {
            if (loader == null) {
                var ctor = method.getDeclaringClass().getDeclaredConstructor(Context.class);
                ctor.setAccessible(true);
                loader = ctor.newInstance(app);
            }
            return (android.graphics.Bitmap) method.invoke(loader, app, member, "");
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            loader = null;
            return null;
        }
    }

    private static boolean usable(android.graphics.Bitmap image) {
        return image != null && !image.isRecycled() && Math.min(image.getWidth(), image.getHeight()) >= 16;
    }

    private android.graphics.drawable.Icon cacheAvatar(String account, String member, android.graphics.Bitmap bitmap) {
        if (!usable(bitmap) || !account.equals(SelfProfile.accountFromPreferences())) return null;
        int side = Math.min(112, Math.min(bitmap.getWidth(), bitmap.getHeight()));
        android.graphics.Bitmap scaled = android.graphics.Bitmap.createScaledBitmap(bitmap, side, side, true);
        // createScaledBitmap can return WeChat's own bitmap. It may be recycled on cache eviction.
        if (scaled == bitmap) scaled = bitmap.copy(android.graphics.Bitmap.Config.ARGB_8888, false);
        if (scaled == null) return null;
        var icon = android.graphics.drawable.Icon.createWithBitmap(scaled);
        synchronized (this) {
            if (!account.equals(avatarAccount)) return null;
            icons.put(member, icon);
            avatarFetched.put(account + ':' + member, android.os.SystemClock.elapsedRealtime());
            if (icons.size() > 64) {
                String oldest = icons.keySet().iterator().next();
                icons.remove(oldest);
                avatarFetched.remove(account + ':' + oldest);
            }
        }
        return icon;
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
            android.graphics.Bitmap image = notificationAvatar(member);
            if (!usable(image) && contactAvatar != null)
                image = (android.graphics.Bitmap)contactAvatar.invoke(null, member);
            return cacheAvatar(account, member, image);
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
                                try {
                                    bitmap = SelfProfile.download(url);
                                    if (usable(bitmap)) break;
                                }
                                catch (Exception unavailable) { /* Try the host's other avatar resolution. */ }
                            }
                            if (bitmap != null) {
                                if (!account.equals(SelfProfile.accountFromPreferences())
                                        || version != HostDatabaseBridge.captureVersion()) return;
                                icon = cacheAvatar(account, member, bitmap);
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
        boolean group = talker.endsWith("@chatroom");
        if (!enabled || (!group && !talker.equals(member)) || !account.equals(SelfProfile.accountFromPreferences())) return;
        try {
            NotificationManager manager = app.getSystemService(NotificationManager.class);
            for (var item : manager.getActiveNotifications()) {
                Notification previous = item.getNotification();
                if (!historyMatches(previous, account, talker)) continue;
                var builder = Notification.Builder.recoverBuilder(app, previous.clone());
                if (!(builder.getStyle() instanceof Notification.MessagingStyle style) || style.isGroupConversation() != group) continue;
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
                if (!group) privateAvatar(builder, style, talker);
                Notification update = present(builder.setOnlyAlertOnce(true));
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
                    if (member == null) member = NotificationMemberIdentity.resolve(talker, null, (String)p.args[4]);
                    incoming.set(Incoming.nested(previous, talker, member));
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

    // In 8.0.76 qm.a0.m outputs the group sender in the second PString and
    // returns the formatted line before smiley.h replaces Unicode emoji.
    // Only observe the current notification. Never hook the global emoji formatter.
    private void captureGroupPreview() {
        try {
            Class<?> string = host.loadClass("com.tencent.mm.pointers.PString");
            Field value = string.getDeclaredField("value");
            value.setAccessible(true);
            Method format = host.loadClass("qm.a0").getDeclaredMethod("m", String.class, int.class,
                    String.class, String.class, int.class, Context.class, string, string,
                    host.loadClass("com.tencent.mm.pointers.PInt"), boolean.class, boolean.class,
                    String.class, int.class, boolean.class);
            XposedBridge.hookMethod(format, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam p) throws IllegalAccessException {
                    Incoming source = incoming.get();
                    if (!enabled || source == null || !(p.args[2] instanceof String room)
                            || !room.endsWith("@chatroom") || !room.equals(source.talker)
                            || !(p.getResult() instanceof String line) || p.args[7] == null) return;
                    String key = NotificationMemberIdentity.resolve(room, (String)value.get(p.args[7]), null);
                    if (key != null && source.member != null && !source.member.equals(key)) return;
                    String member = source.member != null ? source.member : key;
                    if (member == null) return;
                    String name = ReplyPreview.groupSender(line);
                    incoming.set(new Incoming(room, member, name == null ? source.name : name));
                }
            });
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            android.util.Log.i("WeLiquidReply", "using message identity only");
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
                                incoming.set(Incoming.nested(incoming.get(), talker, member));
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
                    || Notification.CATEGORY_CALL.equals(original.category) || original.fullScreenIntent != null
                    || Notification.CallStyle.class.getName().equals(original.extras.getString(Notification.EXTRA_TEMPLATE))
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

    // Keep the original event boundaries in the message extras. Unpack before
    // deduplication so a repost never increments the visible sticker count.
    private static boolean unpackStickers(android.os.Bundle extras, android.app.Person sender,
            java.util.List<Notification.MessagingStyle.Message> messages) {
        if (extras == null) return false;
        String[] texts = extras.getStringArray(STICKERS);
        long[] times = extras.getLongArray(STICKER_TIMES);
        if (texts == null || times == null || texts.length != times.length || texts.length < 2 || texts.length > 7)
            return false;
        for (String text : texts) if (text == null || ReplyPreview.stickerCaption(text) == null) return false;
        for (int i = 0; i < texts.length; ++i)
            messages.add(new Notification.MessagingStyle.Message(texts[i], times[i], sender));
        return true;
    }

    private static String sticker(Notification.MessagingStyle.Message message, String contact) {
        var sender = message.getSenderPerson();
        if (contact == null || sender == null || !contact.equals(sender.getKey())
                || message.getExtras().containsKey(DISPLAY_ONLY)) return null;
        return ReplyPreview.stickerCaption(message.getText());
    }

    // HyperOS hides historic-only entries until the IME opens. Keep the seven
    // latest events and only fold consecutive stickers from one verified sender.
    private static void appendPreview(Notification.MessagingStyle style,
            java.util.List<Notification.MessagingStyle.Message> messages) {
        for (int start = Math.max(0, messages.size() - 7); start < messages.size();) {
            var first = messages.get(start);
            var sender = first.getSenderPerson();
            String contact = sender == null ? null : sender.getKey();
            if (contact == null || start + 1 == messages.size() || sticker(first, contact) == null) {
                style.addMessage(first);
                start++;
                continue;
            }
            int end = start;
            var captions = new java.util.LinkedHashSet<String>();
            while (end < messages.size()) {
                String caption = sticker(messages.get(end), contact);
                if (caption == null) break;
                if (!caption.isEmpty()) captions.add(caption);
                end++;
            }
            if (end - start < 2) {
                style.addMessage(first);
                start++;
                continue;
            }
            int count = end - start;
            String[] texts = new String[count];
            long[] times = new long[count];
            for (int i = 0; i < count; i++) {
                var message = messages.get(start + i);
                texts[i] = message.getText().toString();
                times[i] = message.getTimestamp();
            }
            String label = count + " 个表情" + (captions.isEmpty() ? "" : " · " + String.join("、", captions));
            var summary = new Notification.MessagingStyle.Message(label, times[count - 1],
                    messages.get(end - 1).getSenderPerson());
            summary.getExtras().putStringArray(STICKERS, texts);
            summary.getExtras().putLongArray(STICKER_TIMES, times);
            style.addMessage(summary);
            start = end;
        }
    }

    // Some light-push media events lack a raw username. A visual match is valid only
    // for an adjacent sticker in this notification; never persist it as an identity.
    private static void groupRows(java.util.List<Notification.MessagingStyle.Message> messages) {
        var names = new LinkedHashMap<String, String>();
        for (var message : messages) {
            var person = message.getSenderPerson();
            if (person == null || person.getKey() == null || person.getName() == null) continue;
            String name = person.getName().toString();
            names.put(person.getKey(), ReplyPreview.restoreName(name, names.get(person.getKey())));
        }
        for (int i = 0; i < messages.size(); i++) {
            var message = messages.get(i);
            var person = message.getSenderPerson();
            if (person == null || person.getName() == null) continue;
            String name = person.getName().toString();
            if (person.getKey() != null) {
                String restored = ReplyPreview.restoreName(name, names.get(person.getKey()));
                if (!restored.equals(name)) messages.set(i, new Notification.MessagingStyle.Message(
                        message.getText(), message.getTimestamp(), person.toBuilder().setName(restored).build()));
                continue;
            }
            if (i == 0 || name.isBlank() || name.equals("[表情]")
                    || ReplyPreview.stickerCaption(message.getText()) == null) continue;
            var before = messages.get(i - 1);
            var adjacent = before.getSenderPerson();
            long delay = message.getTimestamp() - before.getTimestamp();
            if (adjacent == null || adjacent.getKey() == null || adjacent.getName() == null
                    || delay < 0 || delay > 90_000 || before.getExtras().containsKey(DISPLAY_ONLY)) continue;
            String shown = adjacent.getName().toString();
            if (!ReplyPreview.restoreName(name, shown).equals(shown)) continue;
            boolean conflict = false;
            for (var entry : names.entrySet()) {
                if (!adjacent.getKey().equals(entry.getKey())
                        && ReplyPreview.restoreName(name, entry.getValue()).equals(entry.getValue())) {
                    conflict = true;
                    break;
                }
            }
            if (conflict) continue;
            var display = new Notification.MessagingStyle.Message(message.getText(), message.getTimestamp(), adjacent);
            display.getExtras().putString(DISPLAY_ONLY, name);
            messages.set(i, display);
        }
    }

    // HyperOS uses Person.icon for the expanded row and can use largeIcon when collapsed.
    private static void privateAvatar(Notification.Builder builder, Notification.MessagingStyle style, String talker) {
        for (var message : style.getMessages()) {
            var sender = message.getSenderPerson();
            if (sender != null && talker.equals(sender.getKey()) && sender.getIcon() != null) {
                builder.setLargeIcon(sender.getIcon());
                return;
            }
        }
    }

    // Retain unread messages for the authenticated account and conversation.
    // Native replacement briefly cancels the old notification before publishing.
    private Notification conversationStyle(Notification copy, Notification original, String account, String talker, String tag, int id) {
        if (original.extras.containsKey(Notification.EXTRA_MESSAGES) || original.contentView != null
                || original.headsUpContentView != null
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
            boolean live = source != null && talker.equals(source.talker);
            boolean stamped = account.equals(original.extras.getString(ACCOUNT))
                    && talker.equals(original.extras.getString(ROOM));
            String member = live ? NotificationMemberIdentity.resolve(talker, source.member, null) : null;
            String name = live ? source.name : null;
            if (stamped) {
                String saved = NotificationMemberIdentity.resolve(talker, original.extras.getString(MEMBER), null);
                if (member == null) member = saved;
                if (name == null && saved != null && saved.equals(member)) name = original.extras.getString(MEMBER_NAME);
            }
            if (member != null) participant.setKey(member).setName(ReplyPreview.restoreName(preview.sender(), name));
        } else {
            participant.setKey(talker);
            var picture = original.getLargeIcon();
            if (picture != null && picture.getType() != android.graphics.drawable.Icon.TYPE_RESOURCE)
                participant.setIcon(picture);
        }
        android.app.Person person = participant.build();
        Notification.MessagingStyle style = new Notification.MessagingStyle(new android.app.Person.Builder()
                .setName("我").build()).setGroupConversation(group);
        if (group) style.setConversationTitle(title);
        long time = original.when > 0 ? original.when : System.currentTimeMillis();
        Notification previous = previousHistory(account, talker, tag, id);
        var messages = new java.util.ArrayList<Notification.MessagingStyle.Message>();
        if (previous != null) {
            android.os.Bundle[] entries = previous.extras.getParcelableArray(Notification.EXTRA_MESSAGES, android.os.Bundle.class);
            if (entries != null) for (android.os.Bundle entry : entries) {
                if (entry == null || entry.getCharSequence("text") == null) continue;
                android.app.Person prior = entry.getParcelable("sender_person", android.app.Person.class);
                if (group && prior != null) {
                    android.os.Bundle extras = entry.getBundle("extras");
                    String key = extras == null ? null : NotificationMemberIdentity.resolve(talker, extras.getString(MEMBER), null);
                    if (extras != null && extras.getString(DISPLAY_ONLY) != null)
                        prior = new android.app.Person.Builder().setName(extras.getString(DISPLAY_ONLY)).build();
                    else if (key != null && !key.equals(prior.getKey())) prior = prior.toBuilder().setKey(key).build();
                } else if (prior != null && talker.equals(prior.getKey()) && person.getIcon() == null && prior.getIcon() != null) {
                    person = person.toBuilder().setIcon(prior.getIcon()).build();
                }
                if (prior != null && prior.getKey() != null && (group || talker.equals(prior.getKey()))
                        && unpackStickers(entry.getBundle("extras"), prior, messages)) continue;
                messages.add(new Notification.MessagingStyle.Message(entry.getCharSequence("text"), entry.getLong("time"), prior));
            }
            int end = messages.size();
            if (end > 0 && messages.get(end-1).getTimestamp() == time
                    && android.text.TextUtils.equals(messages.get(end-1).getText(), body)
                    && messages.get(end-1).getSenderPerson() != null
                    && java.util.Objects.equals(messages.get(end-1).getSenderPerson().getKey(), person.getKey())
                    && (group && person.getKey() != null
                    || android.text.TextUtils.equals(messages.get(end-1).getSenderPerson().getName(), person.getName())))
                messages.remove(end - 1);
        }
        messages.add(new Notification.MessagingStyle.Message(body, time, person));
        if (group) {
            if (messages.size() > 7) messages.subList(0, messages.size() - 7).clear();
            groupRows(messages);
        }
        appendPreview(style, messages);
        // Every retained sender needs a request under the current conversation. A burst
        // of messages must not abandon earlier senders when the notification token changes.
        if (copy.extras.getString(TOKEN) != null) {
            syncMemberIcons(account, style.getMessages());
            java.util.Set<String> members = new java.util.HashSet<>();
            for (var message : style.getMessages()) {
                var sender = message.getSenderPerson();
                if (sender == null || sender.getKey() == null || !members.add(sender.getKey())) continue;
                String member = sender.getKey();
                if (!group && !talker.equals(member)) continue;
                if (sender.getIcon() != null && freshAvatar(account, member)) continue;
                avatarHandler.postDelayed(() -> requestMemberIcon(account, talker, member), 16);
            }
        }
        var builder = Notification.Builder.recoverBuilder(app, copy.clone()).setStyle(style);
        if (!group) {
            builder.setContentTitle(preview.sender());
            privateAvatar(builder, style, talker);
        }
        return present(builder);
    }

    // ShadeReply's compact presentation, with the native RemoteInput action kept in
    // the heads-up template. A separate builder lets expansion retain the full history.
    @SuppressWarnings("deprecation")
    private static Notification present(Notification.Builder builder) {
        if (!(builder.getStyle() instanceof Notification.MessagingStyle style)
                || style.getMessages().isEmpty()) return builder.build();
        Notification result = builder.build();
        // A recovered builder's user extras can be empty even when the posted
        // notification has our marker. Remove only templates we generated.
        if (result.extras.containsKey(CALL_TEMPLATE)) {
            result.contentView = null;
            result.headsUpContentView = null;
            result.extras.remove(CALL_TEMPLATE);
        }
        if (result.contentView != null || result.headsUpContentView != null || result.bigContentView != null) return result;
        try {
            android.media.AudioManager audio = app.getSystemService(android.media.AudioManager.class);
            int mode = audio == null ? 0 : audio.getMode();
            if (mode != android.media.AudioManager.MODE_IN_CALL && mode != android.media.AudioManager.MODE_IN_COMMUNICATION) return result;
            var latest = style.getMessages().get(style.getMessages().size() - 1);
            var single = new Notification.MessagingStyle(style.getUser())
                    .setGroupConversation(style.isGroupConversation())
                    .setConversationTitle(style.getConversationTitle()).addMessage(latest);
            var compact = Notification.Builder.recoverBuilder(app, result.clone()).setStyle(single);
            compact.build();
            var collapsed = compact.createContentView();
            var banner = compact.createHeadsUpContentView();
            if (collapsed != null || banner != null) result.extras.putString(CALL_TEMPLATE, "1");
            if (collapsed != null) result.contentView = collapsed;
            if (banner != null) result.headsUpContentView = banner;
        } catch (RuntimeException unavailable) { /* Use the system's normal message templates. */ }
        return result;
    }

    private Notification withReply(Notification prepared, String account, String talker) {
        Notification.Action[] actions = prepared.actions == null ? new Notification.Action[0] : prepared.actions;
        if (actions.length >= 3) return prepared;
        for (Notification.Action action : actions)
            if (action == null || action.getRemoteInputs() != null || action.getSemanticAction() == Notification.Action.SEMANTIC_ACTION_REPLY) return prepared;
        String token = UUID.randomUUID().toString();
        Notification.Builder builder = Notification.Builder.recoverBuilder(app, prepared.clone()).setColor(0xff118567);
        builder.getExtras().putInt("dev.weliquid.REPLY.gestures", gestures);
        builder.getExtras().putString(TOKEN, token);
        builder.getExtras().putString(HISTORY, ReplyRoute.history(token, account, talker));
        return enabled ? builder.addAction(replyAction(token, account, talker)).build() : prepared;
    }

    private static Notification.Action replyAction(String token, String account, String talker) {
        Intent intent = new Intent(ACTION).setPackage(app.getPackageName()).setIdentifier(token);
        ReplyRoute.bind(intent, account, talker);
        PendingIntent send = PendingIntent.getBroadcast(app, 0, intent,
                PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_ONE_SHOT);
        return new Notification.Action.Builder(
                android.graphics.drawable.Icon.createWithResource(app, android.R.drawable.ic_menu_send), "回复", send)
                .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY).setAuthenticationRequired(true)
                .setAllowGeneratedReplies(false).addRemoteInput(new RemoteInput.Builder(TEXT).setLabel("输入消息").build()).build();
    }

    // RemoteInput consumes its one-shot even when the host rejects the send. Restore
    // the action on that exact live post, without sending again or removing a newer one.
    private static void resetFailedReply(String token, ReplyRoute route) {
        try {
            if (!enabled || !route.current()) return;
            NotificationManager manager = app.getSystemService(NotificationManager.class);
            StatusBarNotification item = active(manager, token);
            if (item == null) return;
            Notification previous = item.getNotification();
            if (!route.matches(token, previous.extras.getString(HISTORY)) || previous.actions == null) return;
            var actions = previous.actions.clone();
            for (int i = 0; i < actions.length; i++) {
                RemoteInput[] inputs = actions[i] == null ? null : actions[i].getRemoteInputs();
                if (inputs == null || inputs.length != 1 || !TEXT.equals(inputs[0].getResultKey())) continue;
                actions[i] = replyAction(token, route.account(), route.talker());
                Notification update = present(Notification.Builder.recoverBuilder(app, previous.clone())
                        .setActions(actions).setOnlyAlertOnce(true));
                var current = active(manager, token);
                if (enabled && route.current() && current != null && item.getId() == current.getId()
                        && java.util.Objects.equals(item.getTag(), current.getTag()))
                    notifyHost(app, manager, item.getTag(), item.getId(), update);
                return;
            }
        } catch (RuntimeException ignored) { /* A dismissed notification stays dismissed. */ }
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
        // An accepted send must not turn into a retry if only UI cleanup fails.
        try { finishReply(app, token); }
        catch (RuntimeException ignored) { android.util.Log.i("WeLiquidReply", "reply cleanup skipped"); }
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
