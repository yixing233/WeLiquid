package dev.weliquid.feature;

import java.util.regex.Pattern;

/** WeChat's notification summary is not the sender or the message body.
 * Based on ShadeReply WeChatNotifications.enhance @270a570 (GPL-3.0). */
record ReplyPreview(String sender, String body) {
    private static final Pattern COUNT = Pattern.compile("^\\[\\d+条]\\s*");
    private static final Pattern MEMBER = Pattern.compile("^(.{1,80}?)[：:]\\s+(.+)$", Pattern.DOTALL);
    private static final Pattern STICKER = Pattern.compile("^\\[(?:动画表情|表情)](?:[ \\t]+([^\\r\\n]{1,36}))?$");
    private static final Pattern EMOJI = Pattern.compile(
            "(?:[\\x{1F1E6}-\\x{1F1FF}]{2}|[\\x{1F000}-\\x{1FAFF}\\u2600-\\u27BF])"
            + "[\\uFE0E\\uFE0F]?[\\x{1F3FB}-\\x{1F3FF}]?"
            + "(?:\\u200D[\\x{1F000}-\\x{1FAFF}\\u2600-\\u27BF][\\uFE0E\\uFE0F]?[\\x{1F3FB}-\\x{1F3FF}]?)*");

    // Only restore emoji when the rest of the host's displayed name matches exactly.
    // Never use a name to select a reply destination.
    static String restoreName(String displayed, String nativeName) {
        if (!displayed.contains("[表情]") || nativeName == null || nativeName.length() > 96
                || nativeName.equals(displayed)) return displayed;
        return EMOJI.matcher(nativeName).replaceAll("[表情]").equals(displayed) ? nativeName : displayed;
    }

    static String groupSender(String text) {
        if (text == null) return null;
        var member = MEMBER.matcher(COUNT.matcher(text).replaceFirst(""));
        return member.matches() ? member.group(1).strip() : null;
    }

    // Empty means an uncaptioned sticker. Null means keep the original message verbatim.
    static String stickerCaption(CharSequence text) {
        var match = STICKER.matcher(text);
        if (!match.matches()) return null;
        return match.group(1) == null ? "" : match.group(1).strip();
    }

    static ReplyPreview parse(String title, String text, boolean group) {
        var count = COUNT.matcher(text);
        boolean summary = count.find();
        String body = summary ? text.substring(count.end()) : text;
        var member = MEMBER.matcher(body);
        if ((group || summary) && member.matches()) {
            if (group) return new ReplyPreview(member.group(1).strip(), member.group(2));
            if (title.equals(member.group(1)) || privateTitle(title, member.group(2)).equals(member.group(1)))
                body = member.group(2);
        }
        return new ReplyPreview(group ? title : privateTitle(title, body), body.isBlank() ? text : body);
    }

    private static String privateTitle(String title, String body) {
        int tag = title.lastIndexOf('[');
        if (tag <= 0 || !title.endsWith("表情]") || stickerCaption(body) == null) return title;
        String suffix = title.substring(tag);
        if (!suffix.equals("[表情]") && !suffix.equals("[动画表情]")) return title;
        String name = title.substring(0, tag).stripTrailing();
        return name.isBlank() ? title : name;
    }
}
