package dev.weliquid.feature;

/** Raw message identity takes precedence over a display nickname in notification text. */
final class NotificationMemberIdentity {
    private static final java.util.regex.Pattern PREFIX = java.util.regex.Pattern.compile(
            "^([a-zA-Z0-9_@.-]{1,100}):\r?\n");

    static String resolve(String room, String rawMember, String formatted) {
        if (room == null || !room.endsWith("@chatroom")) return null;
        if (rawMember != null && !rawMember.isBlank() && !room.equals(rawMember)) return rawMember;
        if (formatted == null) return null;
        var match = PREFIX.matcher(formatted);
        return match.find() && !room.equals(match.group(1)) ? match.group(1) : null;
    }
}
