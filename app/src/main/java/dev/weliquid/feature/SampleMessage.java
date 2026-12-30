package dev.weliquid.feature;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import java.util.UUID;
import dev.weliquid.WexStore;

/** Local test only: never constructs a WeChat conversation or send request. */
final class SampleMessage {
    private static final String CHANNEL = "weliquid_message_preview";
    private static final String ACTION = "dev.weliquid.SAMPLE_REPLY";
    private static final String KEY = "dev.weliquid.REPLY.text";
    private static final int ID = 0x574c30;
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static String current;
    private static boolean registered;
    private static final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!ACTION.equals(intent.getAction()) || current == null || !current.equals(intent.getIdentifier())) return;
            Bundle results = RemoteInput.getResultsFromIntent(intent);
            if (results == null || results.getCharSequence(KEY) == null) return;
            current = null;
            NotificationReply.finishReply(context.getApplicationContext(), intent.getIdentifier());
            toast(context, "模拟回复成功，未发送给任何人");
        }
    };

    static void schedule(Activity activity) {
        Context app = activity.getApplicationContext();
        NotificationManager nm = app.getSystemService(NotificationManager.class);
        try {
            if (!nm.areNotificationsEnabled()) { toast(app, "请先允许微信发送通知"); return; }
            NotificationChannel channel = new NotificationChannel(CHANNEL, "WeLiquid 模拟消息", NotificationManager.IMPORTANCE_HIGH);
            channel.setShowBadge(false);
            nm.createNotificationChannel(channel);
            channel = nm.getNotificationChannel(CHANNEL);
            if (channel == null || channel.getImportance() == NotificationManager.IMPORTANCE_NONE) {
                toast(app, "请在微信通知设置中允许 WeLiquid 模拟消息"); return;
            }
            if (!registered) {
                app.registerReceiver(receiver, new IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED);
                registered = true;
            }
            String token = UUID.randomUUID().toString();
            current = token;
            nm.cancel(CHANNEL, ID);
            toast(app, channel.getImportance() < NotificationManager.IMPORTANCE_HIGH
                    ? "3 秒后发送，请为模拟消息开启悬浮通知" : "3 秒后显示模拟消息，可切到桌面测试");
            main.postDelayed(() -> {
                if (!token.equals(current)) return;
                try { publish(app, nm, token); }
                catch (RuntimeException e) { toast(app, "模拟消息发布失败，请检查微信通知权限"); }
            }, 3000);
        } catch (RuntimeException e) { toast(app, "无法创建模拟消息，请检查微信通知设置"); }
    }

    private static void publish(Context app, NotificationManager nm, String token) {
        boolean reply = WexStore.INSTANCE.getBool("notification_quick_reply", false);
        Notification.Builder b = new Notification.Builder(app, CHANNEL)
                .setSmallIcon(app.getApplicationInfo().icon).setCategory(Notification.CATEGORY_MESSAGE)
                .setContentTitle("WeLiquid · 模拟消息")
                .setContentText(reply ? "我已经到门口了，你到哪儿了？" : "悬浮通知测试。开启通知快捷回复后可测试回复。")
                .setTimeoutAfter(90000).setAutoCancel(true);
        if (reply) {
            long now = System.currentTimeMillis();
            Person sender = new Person.Builder().setName("WeLiquid · 模拟消息").build();
            b.setStyle(new Notification.MessagingStyle(new Person.Builder().setName("我").build())
                    .setGroupConversation(false)
                    .addMessage("今晚六点半一起吃饭吗？", now - 2000, sender)
                    .addMessage("我订了上次那家店，靠窗的位置。", now - 1000, sender)
                    .addMessage("我已经到门口了，你到哪儿了？", now, sender));
            Intent intent = new Intent(ACTION).setPackage(app.getPackageName()).setIdentifier(token);
            PendingIntent result = PendingIntent.getBroadcast(app, ID, intent,
                    PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_ONE_SHOT);
            Bundle extras = new Bundle();
            extras.putString("dev.weliquid.REPLY.token", token);
            extras.putInt("dev.weliquid.REPLY.gestures", NotificationReply.gestureFlags());
            b.addExtras(extras).addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null, "模拟回复", result)
                    .setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY).setAuthenticationRequired(true)
                    .setAllowGeneratedReplies(false).addRemoteInput(new RemoteInput.Builder(KEY).setLabel("输入消息（仅本机测试）").build()).build());
        }
        if (!NotificationReply.notifyHost(app, nm, CHANNEL, ID, b.build())) {
            toast(app, "请先允许微信发送通知");
        }
    }

    private static void toast(Context c, String text) { Toast.makeText(c, text, Toast.LENGTH_SHORT).show(); }
}
