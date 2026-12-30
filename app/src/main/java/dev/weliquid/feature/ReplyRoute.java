package dev.weliquid.feature;

import android.content.Intent;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** One-shot reply destination, checked against the active login and the host's account storage. */
record ReplyRoute(String account, String talker, long version) {
    private static final String ACCOUNT = "dev.weliquid.REPLY.account";
    private static final String TALKER = "dev.weliquid.REPLY.talker";

    static void bind(Intent intent, String account, String talker) {
        // The system holds the base intent until use. No disk log or process-local route eviction.
        intent.putExtra(ACCOUNT, account).putExtra(TALKER, talker);
    }

    // Only this opaque, per-post correlation value is copied to notification extras.
    static String history(String token, String account, String talker) {
        return UUID.nameUUIDFromBytes((token + "\n" + account + "\n" + talker)
                .getBytes(StandardCharsets.UTF_8)).toString();
    }

    boolean matches(String token, String value) {
        return history(token, account, talker).equals(value);
    }

    // Worker thread only. A cached profile alone cannot prove which account would send.
    static ReplyRoute verify(Intent intent) {
        String account = intent.getStringExtra(ACCOUNT), talker = intent.getStringExtra(TALKER);
        if (intent.getIdentifier() == null || account == null || account.isBlank()
                || talker == null || talker.isBlank() || !account.equals(SelfProfile.accountFromPreferences())) return null;
        try {
            long version = HostDatabaseBridge.captureVersion();
            if (HostProfileBridge.observed()) {
                if (!account.equals(HostProfileBridge.readIdentity().account)) return null;
            } else {
                if (!HostDatabaseBridge.isReady()) return null;
                var rows = HostDatabaseBridge.query("SELECT value AS wxid FROM userinfo WHERE id=2 LIMIT 1", null);
                if (rows.isEmpty() || !account.equals(rows.get(0).get("wxid"))) return null;
            }
            ReplyRoute route = new ReplyRoute(account, talker, version);
            return route.current() ? route : null;
        } catch (Exception unavailable) { return null; }
    }

    boolean current() {
        return account.equals(SelfProfile.accountFromPreferences()) && HostDatabaseBridge.currentCapture()
                && version == HostDatabaseBridge.captureVersion();
    }
}
