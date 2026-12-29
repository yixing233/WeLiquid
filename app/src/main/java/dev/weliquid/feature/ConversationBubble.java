package dev.weliquid.feature;

import android.app.Notification;
import android.app.Person;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.content.pm.ShortcutManager;
import android.graphics.drawable.Icon;
import android.net.Uri;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Adapted from Xinhuaaa/shadereply WeChatNotifications @270a570, GPL-3.0. */
final class ConversationBubble {
    private static final String MARK = "dev.weliquid.bubble";

    static boolean active(Notification n) {
        return (n.flags & Notification.FLAG_BUBBLE) != 0 && n.getBubbleMetadata() != null
                && n.getShortcutId() != null && n.getShortcutId().startsWith("wl.")
                && n.getShortcutId().equals(n.extras.getString(MARK));
    }

    static Notification prepare(Context app, Notification original, String account, String talker) {
        try {
            android.app.NotificationManager nm = app.getSystemService(android.app.NotificationManager.class);
            if (nm == null || !nm.areBubblesEnabled() || nm.getBubblePreference() == android.app.NotificationManager.BUBBLE_PREFERENCE_NONE)
                return original;
            if (original.getBubbleMetadata() != null || original.getShortcutId() != null
                    || Notification.MessagingStyle.class.getName().equals(original.extras.getString(Notification.EXTRA_TEMPLATE))) return original;
            CharSequence title = original.extras.getCharSequence(Notification.EXTRA_TITLE);
            CharSequence text = original.extras.getCharSequence(Notification.EXTRA_TEXT);
            if (title == null || title.length() == 0 || text == null || text.length() == 0) return original;
            String label = title.subSequence(0, Math.min(80, title.length())).toString();
            String id = "wl." + UUID.nameUUIDFromBytes((account + ":" + talker).getBytes(StandardCharsets.UTF_8));
            Icon icon = original.getLargeIcon();
            if (icon == null || (icon.getType() != Icon.TYPE_BITMAP && icon.getType() != Icon.TYPE_ADAPTIVE_BITMAP))
                icon = Icon.createWithResource(app, app.getApplicationInfo().icon);
            Person peer = new Person.Builder().setKey(id).setName(label).setIcon(icon).build();
            ShortcutManager shortcuts = app.getSystemService(ShortcutManager.class);
            ShortcutInfo existing = null;
            for (ShortcutInfo item : shortcuts.getShortcuts(ShortcutManager.FLAG_MATCH_DYNAMIC | ShortcutManager.FLAG_MATCH_CACHED)) {
                if (id.equals(item.getId())) {
                    existing = item;
                    break;
                }
            }
            boolean known = existing != null && existing.isEnabled() && label.contentEquals(existing.getShortLabel());
            if (!known) {
                Intent chat = new Intent(Intent.ACTION_VIEW).setClassName(app, "com.tencent.mm.ui.chatting.ChattingUI")
                        .setData(Uri.parse("weliquid://conversation/" + id)).putExtra("Chat_User", talker);
                ShortcutInfo shortcut = new ShortcutInfo.Builder(app, id)
                        .setActivity(new ComponentName(app, "com.tencent.mm.ui.LauncherUI"))
                        .setShortLabel(label).setIcon(icon).setPerson(peer).setLongLived(true).setIntent(chat).build();
                if (existing != null && existing.isEnabled()) {
                    if (!shortcuts.updateShortcuts(java.util.Collections.singletonList(shortcut))) return original;
                } else shortcuts.pushDynamicShortcut(shortcut);
            }
            // A rejected or throttled shortcut must not turn an ordinary post into an invalid bubble.
            if (!known && shortcuts.getShortcuts(ShortcutManager.FLAG_MATCH_DYNAMIC | ShortcutManager.FLAG_MATCH_CACHED)
                    .stream().noneMatch(item -> id.equals(item.getId()) && item.isEnabled())) return original;
            boolean group = talker.endsWith("@chatroom");
            Notification.MessagingStyle style = new Notification.MessagingStyle(new Person.Builder().setName("我").build())
                    .setGroupConversation(group).addMessage(text, original.when, peer);
            if (group) style.setConversationTitle(label);
            Notification.Builder builder = Notification.Builder.recoverBuilder(app, original.clone());
            builder.getExtras().putString(MARK, id);
            return builder.setStyle(style)
                    .setCategory(Notification.CATEGORY_MESSAGE).setShortcutId(id)
                    .setBubbleMetadata(new Notification.BubbleMetadata.Builder(id).setDesiredHeight(560)
                            .setAutoExpandBubble(false).setSuppressNotification(false).build()).build();
        } catch (RuntimeException ignored) { return original; }
    }
}
