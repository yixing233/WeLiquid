package dev.weliquid.feature;

import java.util.regex.Pattern;

/** WeChat's notification summary is not the sender or the message body.
 * Based on ShadeReply WeChatNotifications.enhance @270a570 (GPL-3.0). */
record ReplyPreview(String sender, String body) {
    private static final Pattern COUNT = Pattern.compile("^\\[\\d+条]\\s*");
    private static final Pattern MEMBER = Pattern.compile("^(.{1,80}?)[：:]\\s+(.+)$", Pattern.DOTALL);

    static ReplyPreview parse(String title, String text, boolean group) {
        var count = COUNT.matcher(text);
        boolean summary = count.find();
        String body = summary ? text.substring(count.end()) : text;
        var member = MEMBER.matcher(body);
        if ((group || summary) && member.matches() && (group || title.equals(member.group(1)))) {
            return new ReplyPreview(member.group(1), member.group(2));
        }
        return new ReplyPreview(title, body.isBlank() ? text : body);
    }
}
