package dev.weliquid.feature;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import dev.weliquid.WexStore;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/** WeChat 8.0.76: only the inbound single-message revoke command, never generic writes. */
final class MessageRecall {
    private static ClassLoader host;
    private static Context app;
    private static volatile boolean enabled;
    private static boolean installed;

    static synchronized void init(ClassLoader loader, Context context) {
        if (loader == null || context == null) return;
        host = loader;
        app = context.getApplicationContext();
        if (app == null) app = context;
        refresh();
    }

    static synchronized void refresh() {
        enabled = WexStore.INSTANCE.getBool("message_keep_recalled", false);
        RecallBadge.configure(app, enabled);
        if (!enabled || installed || host == null) return;
        try {
            if (!"8.0.76".equals(app.getPackageManager().getPackageInfo("com.tencent.mm", 0).versionName))
                throw new IllegalStateException("unsupported host");
            Class<?> command = type("e01.u");
            Method receive = command.getDeclaredMethod("f", String.class, long.class,
                    type("com.tencent.mm.modelbase.p0"), String.class, String.class, String.class);
            if (receive.getReturnType() != void.class) throw new NoSuchMethodException();
            XposedBridge.hookMethod(receive, new Inbound());
            installed = true;
        } catch (Throwable error) {
            enabled = false;
            XposedBridge.log("WeLiquid: 消息防撤回未适配 " + error.getClass().getSimpleName());
            notice("当前微信版本未能启用消息防撤回");
        }
    }

    private static void notice(String text) {
        new Handler(Looper.getMainLooper()).post(() -> {
            try { Toast.makeText(app, text, Toast.LENGTH_SHORT).show(); }
            catch (RuntimeException ignored) { }
        });
    }

    private static Class<?> type(String name) throws ClassNotFoundException {
        return Class.forName(name, false, host);
    }

    private static final class Inbound extends XC_MethodHook {
        private final Class<?> service = type("sh3.c4");
        private final Method resolve = type("hm0.j1").getDeclaredMethod("s", Class.class);
        private final Method storage = type("com.tencent.mm.plugin.messenger.foundation.h2").getDeclaredMethod("wj");
        private final Method lookup = type("com.tencent.mm.storage.f9").getDeclaredMethod("T2", String.class, long.class);
        private final Field localId = field("field_msgId"), remoteId = field("field_msgSvrId"),
                direction = field("field_isSend"), talker = field("field_talker"), kind = field("field_type");

        Inbound() throws ReflectiveOperationException {
            resolve.setAccessible(true);
            storage.setAccessible(true);
            lookup.setAccessible(true);
        }

        private static Field field(String name) throws ReflectiveOperationException {
            Field field = type("dm.c8").getDeclaredField(name);
            field.setAccessible(true);
            return field;
        }

        @Override protected void beforeHookedMethod(MethodHookParam param) {
            if (!enabled || !(param.args[0] instanceof String session) || session.isEmpty()
                    || !(param.args[1] instanceof Long id) || id == 0L) return;
            try {
                // Resolve the current account on every revoke. Never retain a message or database.
                Object store = storage.invoke(resolve.invoke(null, service));
                Object msg = lookup.invoke(store, session, id);
                if (msg == null || localId.getLong(msg) <= 0 || remoteId.getLong(msg) != id
                        || !session.equals(talker.get(msg)) || direction.getInt(msg) != 0) return;
                int messageType = kind.getInt(msg);
                if (messageType == 922746929) return; // Group announcement
                switch (messageType & 0xffff) {
                    case 1, 3, 34, 43, 47, 48, 49, 62 -> {
                        param.setResult(null);
                        RecallBadge.mark(session, localId.getLong(msg));
                        notice("已保留一条对方撤回的消息");
                    }
                    default -> { } // System notices and unknown formats stay native.
                }
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // No verified incoming message: let WeChat handle the command.
            }
        }
    }
}
