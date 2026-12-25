package dev.weliquid;

public final class WexStore {
    public static final WexStore INSTANCE = new WexStore();
    public boolean bubbleFollowsGlobal = true;
    public final java.util.Map<String,Boolean> flags = new java.util.HashMap<>();

    public boolean getBool(String key, boolean fallback) {
        return "bubble_glass_follow_global".equals(key) ? bubbleFollowsGlobal : flags.getOrDefault(key, fallback);
    }
}
