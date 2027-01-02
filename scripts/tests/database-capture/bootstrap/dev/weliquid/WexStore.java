package dev.weliquid;

public final class WexStore {
    public static final WexStore INSTANCE = new WexStore();
    public boolean getBool(String key, boolean fallback) { return fallback; }
}
