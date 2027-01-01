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
        expect("wxid_valid", "1@chatroom", "0", "wxid_valid:\n[sticker]");
        expect("wxid_valid", "1@chatroom", "2@chatroom", "wxid_valid:\n[picture]");
        expect(null, "1@chatroom", "Alice Smith", "Alice Smith: hello");
        expect(null, "1@chatroom", "null", "a: hello");
        expect(null, "1@chatroom", null, "2@chatroom:\nhello");
        System.out.println("PASS notification member identity: raw, media, room and nickname isolation");
    }
}
