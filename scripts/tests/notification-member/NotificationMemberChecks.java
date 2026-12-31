package dev.weliquid.feature;

public final class NotificationMemberChecks {
    private static void expect(String expected, String room, String raw, String text) {
        String actual = NotificationMemberIdentity.resolve(room, raw, text);
        if (!java.util.Objects.equals(expected, actual)) throw new AssertionError(expected + " != " + actual);
    }
    public static void main(String[] args) {
        expect("wxid_stranger", "1@chatroom", "wxid_stranger", "Alice:\nhello");
        expect("wxid_stranger", "1@chatroom", "wxid_stranger", "[picture]");
        expect("wxid_stranger", "1@chatroom", null, "wxid_stranger:\nhello");
        expect("wxid_stranger", "1@chatroom", null, "wxid_stranger:\r\nhello");
        expect(null, "1@chatroom", "1@chatroom", "1@chatroom:\nhello");
        expect(null, "1@chatroom", null, "Alice: hello");
        expect(null, "friend", "wxid_stranger", "Alice:\nhello");
        expect(null, null, null, null);
        System.out.println("PASS notification member identity: 8 cases including nickname collision and nonfriend/media messages");
    }
}
