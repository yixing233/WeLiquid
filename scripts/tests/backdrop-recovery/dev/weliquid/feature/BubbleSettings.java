package dev.weliquid.feature;
import java.util.HashMap;
import java.util.Map;
/** Controllable setting store: the card material must read the bottom-bar keys. */
public final class BubbleSettings {
    public static final Map<String, Integer> values = new HashMap<>();
    public static int mode() { return readInt("bubble_mode",0,0,3); }
    public static int blurDp() { return readInt("bubble_glass_blur_dp",16,0,40); }
    public static int tintAlpha() { return readInt("bubble_glass_tint",70,0,255); }
    public static int readInt(String key, int fallback, int min, int max) {
        Integer value = values.get(key);
        return value == null ? fallback : Math.max(min, Math.min(max, value));
    }
}
