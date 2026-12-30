package dev.weliquid.feature;

import android.content.Intent;
import java.util.List;
import java.util.Map;

final class SelfProfile {
    static String login = "one";
    static String accountFromPreferences() { return login; }
}

final class HostProfileBridge {
    static boolean available = true;
    static String account = "one";
    static boolean observed() { return available; }
    static HostProfileBridge readIdentity() { return new HostProfileBridge(); }
}

final class HostDatabaseBridge {
    static long epoch = 1;
    static boolean ready = true, switchDuringRead;
    static long captureVersion() { return epoch; }
    static boolean currentCapture() { return ready; }
    static boolean isReady() { return ready; }
    static List<Map<String, Object>> query(String sql, String[] args) {
        if (switchDuringRead) epoch++;
        return List.of(Map.of("wxid", "one"));
    }
}

public final class ReplyRouteChecks {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    public static void main(String[] args) {
        Intent first = new Intent("first");
        ReplyRoute.bind(first, "one", "alice");
        String stamp = ReplyRoute.history("first", "one", "alice");
        for (int i = 0; i < 100; i++) ReplyRoute.bind(new Intent("new" + i), "one", "bob");
        ReplyRoute route = ReplyRoute.verify(first);
        check(route != null && route.matches("first", stamp), "old active destination survives later posts");
        check(!route.matches("other", stamp), "replacement must not reuse the same post");
        check(!route.matches("first", ReplyRoute.history("first", "one", "bob")), "different chat");
        check(!route.matches("first", ReplyRoute.history("first", "two", "alice")), "different login");
        check(ReplyRoute.verify(new Intent("first")) == null, "missing destination");
        SelfProfile.login = "";
        check(!route.current() && ReplyRoute.verify(first) == null, "signed out");
        SelfProfile.login = "two";
        check(!route.current() && ReplyRoute.verify(first) == null, "login switched");
        SelfProfile.login = "one";
        HostProfileBridge.account = "two";
        check(ReplyRoute.verify(first) == null, "live profile disagrees with preferences");
        HostProfileBridge.available = false;
        check(ReplyRoute.verify(first) != null, "verified database fallback");
        HostDatabaseBridge.ready = false;
        check(!route.current() && ReplyRoute.verify(first) == null, "lost storage");
        HostDatabaseBridge.ready = true;
        HostDatabaseBridge.switchDuringRead = true;
        check(ReplyRoute.verify(first) == null && !route.current(), "changed during or after validation");
        System.out.println("PASS: reply destination, account changes, storage and history isolation");
    }
}
