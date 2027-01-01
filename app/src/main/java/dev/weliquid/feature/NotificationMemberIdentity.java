package dev.weliquid.feature;

/** Raw message identity takes precedence over a display nickname in notification text. */
final class NotificationMemberIdentity {
    private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("[a-zA-Z0-9_@.-]{1,128}");

    private static boolean valid(String member) {
        return member != null && !member.endsWith("@chatroom") && !member.equals("0")
                && !member.equals("null") && ID.matcher(member).matches();
    }

    static String resolve(String room, String rawMember, String formatted) {
        if (room == null || !room.endsWith("@chatroom")) return null;
        if (valid(rawMember)) return rawMember;
        if (formatted == null) return null;
        int end = formatted.indexOf(':');
        if (end <= 0 || end > 128 || !(formatted.startsWith(":\n", end)
                || formatted.startsWith(":\r\n", end))) return null;
        String member = formatted.substring(0, end);
        return valid(member) ? member : null;
    }
}
