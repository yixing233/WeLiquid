package dev.weliquid.feature;

import dev.weliquid.WexStore;

/** Material snapshots read outside the drawing path. */
final class LiquidGlassSettings {
    static final String REFRACTION = "nav_bar_glass_refraction";
    static final String EDGE_WIDTH = "nav_bar_glass_edge_width";
    static final String DISPERSION = "nav_bar_glass_dispersion";
    static final String HIGHLIGHT = "nav_bar_glass_highlight";
    static final String SATURATION = "nav_bar_glass_saturation";

    static final String BUBBLE_FOLLOWS_GLOBAL = "bubble_glass_follow_global";
    static final String BUBBLE_PREFIX = "bubble_glass_";

    private static volatile LiquidGlassSettings current = new LiquidGlassSettings("nav_bar_glass_");
    private static volatile LiquidGlassSettings bubbleOverride = readBubbleOverride();
    final float refraction, edgeWidth, dispersion, highlight, saturation;

    LiquidGlassSettings(String prefix) {
        refraction = BubbleSettings.readInt(prefix + "refraction", 100, 0, 200) / 100f;
        edgeWidth = BubbleSettings.readInt(prefix + "edge_width", 24, 0, 48);
        dispersion = BubbleSettings.readInt(prefix + "dispersion", 0, 0, 100) / 100f;
        highlight = BubbleSettings.readInt(prefix + "highlight", 100, 0, 200) / 100f;
        saturation = BubbleSettings.readInt(prefix + "saturation", 150, 0, 200) / 100f;
    }

    static LiquidGlassSettings current() { return current; }
    static void refresh() { current = new LiquidGlassSettings("nav_bar_glass_"); }
    static void refreshBubble() { bubbleOverride = readBubbleOverride(); }
    static boolean bubbleFollowsGlobal() { return bubbleOverride == null; }
    static LiquidGlassSettings bubble() {
        LiquidGlassSettings local = bubbleOverride;
        return local == null ? current : local;
    }

    private static LiquidGlassSettings readBubbleOverride() {
        try {
            if (!WexStore.INSTANCE.getBool(BUBBLE_FOLLOWS_GLOBAL, true)) return new LiquidGlassSettings(BUBBLE_PREFIX);
        } catch (Throwable ignored) { }
        return null;
    }

    boolean sameOptics(LiquidGlassSettings other) {
        return other != null && refraction == other.refraction && edgeWidth == other.edgeWidth
                && dispersion == other.dispersion && saturation == other.saturation;
    }
}
