package dev.weliquid.feature;

import java.util.HashMap;
import java.util.Map;
import dev.weliquid.WexStore;

/** Resolved component materials. Preference reads happen when configuring or refreshing surfaces. */
final class GlassMaterialSettings {
    static final String[] COMPONENTS = {
            "navigation", "home_top", "moments_top", "native_top", "conversation_tabs", "plus_menu",
            "chat_header", "chat_footer", "chat_panels", "chat_voice", "chat_multiselect", "chat_toolbar",
            "message_menu", "message_delete", "conversation_menu", "message_cards", "message_voice",
            "conversation_cards", "moments_cards", "page_cards"
    };
    private static final Map<String, GlassMaterialSettings> OVERRIDES = new HashMap<>();
    private static long revision;
    final int mode, blur, opacity;
    final LiquidGlassSettings optics;

    private GlassMaterialSettings(String prefix) {
        mode = BubbleSettings.readInt(prefix + "mode", 2, 0, 2);
        blur = BubbleSettings.readInt(prefix + "blur", mode == 1 ? 25 : 8, 0, 40);
        opacity = BubbleSettings.readInt(prefix + "opacity", -1, -1, 100);
        optics = new LiquidGlassSettings(prefix);
    }

    static String prefix(String component) { return "glass_component_" + component + "_"; }

    static synchronized GlassMaterialSettings override(String component) {
        if (component == null) return null;
        if (!OVERRIDES.containsKey(component)) {
            String prefix = prefix(component);
            boolean follow = WexStore.INSTANCE.getBool(prefix + "follow_global", true);
            OVERRIDES.put(component, follow ? null : new GlassMaterialSettings(prefix));
        }
        return OVERRIDES.get(component);
    }

    static synchronized void refresh() { OVERRIDES.clear(); revision++; }
    static long revision() { return revision; }
    static LiquidGlassSettings optics(String component) {
        GlassMaterialSettings local = override(component);
        return local == null ? LiquidGlassSettings.current() : local.optics;
    }

    static int bubbleBlurDp() {
        return LiquidGlassSettings.bubbleFollowsGlobal()
                ? ChatGlassSurface.blurRadiusDp(ChatGlassSurface.mode()) : BubbleSettings.blurDp();
    }

    static int bubbleTintAlpha() {
        return LiquidGlassSettings.bubbleFollowsGlobal()
                ? LiquidGlassLayer.tintAlpha(ChatGlassSurface.opacity(), BubbleSettings.mode() == 3, bubbleBlurDp())
                : BubbleSettings.tintAlpha();
    }
}
