package dev.weliquid.feature;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.Outline;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.IdentityHashMap;
import java.util.Map;

/** Adapts the replacement voice editor opened from More to the footer surface. */
final class ChatVoiceInputPanel {
    private static final String VOICE = "com.tencent.mm.pluginsdk.ui.VoiceInputLayoutImpl";
    private final Map<View, Drawable> backgrounds = new IdentityHashMap<>();
    private final Map<View, Drawable> cleared = new IdentityHashMap<>();
    private final Map<View, Integer> hidden = new IdentityHashMap<>();
    private View panel;
    private Drawable originalBackground, surface;
    private ViewOutlineProvider originalOutline;
    private boolean originalClip;
    private float originalElevation;
    private float radius;
    private final ViewOutlineProvider outline = new ViewOutlineProvider() {
        @Override public void getOutline(View view, Outline target) {
            target.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radius);
        }
    };

    static View find(View footer) {
        View voice = ChatFooterOverlay.component(footer, VOICE);
        if (voice == null || !voice.isShown()) return null;
        for (View current = voice; current != footer && current != null;
             current = current.getParent() instanceof View ? (View) current.getParent() : null) {
            if (current.getParent() == footer) return current;
        }
        return null;
    }

    void apply(View footer) {
        View next = find(footer);
        if (panel != next) {
            restore(); panel = next;
            if (panel != null) {
                originalBackground = panel.getBackground(); originalOutline = panel.getOutlineProvider();
                originalClip = panel.getClipToOutline(); originalElevation = panel.getElevation();
            }
        }
        if (panel == null || !(footer instanceof ViewGroup)) return;
        ViewGroup group = (ViewGroup) footer;
        // Native voice input overlays the normal composer without hiding it.
        // Keep its measurement, but remove it from the transparent surface.
        for (int i = 0; i < group.getChildCount(); i++) {
            View sibling = group.getChildAt(i);
            if (sibling != panel && sibling.getVisibility() == View.VISIBLE) {
                hidden.put(sibling, View.VISIBLE);
                sibling.setVisibility(View.INVISIBLE);
            }
        }
        clear(panel, panel.getWidth(), 0, new int[]{0});
    }

    boolean active() { return panel != null; }

    void style(View footer, int cornerDp, int elevationDp, int mode, int blurDp) {
        if (panel == null) return;
        mode = ChatGlassSurface.mode("chat_voice");
        blurDp = ChatGlassSurface.blurRadiusDp("chat_voice", mode);
        float density = footer.getResources().getDisplayMetrics().density;
        boolean dark = SettingsTheme.isDark(footer.getContext());
        int color = dark ? 0xFF252825 : 0xFFF7F7F7;
        float nextRadius = Math.min(cornerDp * density, panel.getHeight() / 2f);
        if (radius != nextRadius) { radius = nextRadius; panel.invalidateOutline(); }
        if (panel.getBackground() != surface) originalBackground = panel.getBackground();
        if (mode == ChatGlassSurface.PLAIN) {
            if (surface instanceof ChatGlassSurface) ((ChatGlassSurface) surface).stop();
            if (!(surface instanceof GradientDrawable)) surface = new GradientDrawable();
            ((GradientDrawable) surface).setColor(color);
            ((GradientDrawable) surface).setCornerRadius(radius);
        } else {
            if (!(surface instanceof ChatGlassSurface)) surface = new ChatGlassSurface(panel, footer).material("chat_voice");
            ((ChatGlassSurface) surface).configure(color, radius, density, dark, mode, blurDp);
        }
        if (panel.getBackground() != surface) panel.setBackground(surface);
        if (panel.getOutlineProvider() != outline) panel.setOutlineProvider(outline);
        if (!panel.getClipToOutline()) panel.setClipToOutline(true);
        float elevation = elevationDp * density;
        if (panel.getElevation() != elevation) panel.setElevation(elevation);
    }

    private void clear(View node, int width, int depth, int[] visited) {
        if (node == null || !node.isShown() || depth > 10 || ++visited[0] > 128) return;
        if (node instanceof ImageView || node instanceof TextView && !(node instanceof EditText)) return;
        if (depth > 0 && (width <= 0 || node.getWidth() < width * 0.6f)) return;
        Drawable background = node.getBackground();
        if (node != panel && background != null && background != cleared.get(node)
                && !(background instanceof ColorDrawable && ((ColorDrawable) background).getColor() == 0)) {
            backgrounds.put(node, background);
            Drawable replacement = new ColorDrawable(0);
            cleared.put(node, replacement);
            node.setBackground(replacement);
        }
        if (node instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) node;
            for (int i = 0; i < group.getChildCount(); i++) clear(group.getChildAt(i), width, depth + 1, visited);
        }
    }

    void restore() {
        if (panel != null) {
            if (panel.getBackground() == surface) panel.setBackground(originalBackground);
            if (panel.getOutlineProvider() == outline) {
                panel.setOutlineProvider(originalOutline); panel.setClipToOutline(originalClip);
                panel.setElevation(originalElevation);
            }
        }
        if (surface instanceof ChatGlassSurface) ((ChatGlassSurface) surface).stop();
        surface = null; originalBackground = null; originalOutline = null;
        for (Map.Entry<View, Drawable> entry : backgrounds.entrySet()) {
            if (entry.getKey().getBackground() == cleared.get(entry.getKey())) entry.getKey().setBackground(entry.getValue());
        }
        for (Map.Entry<View, Integer> entry : hidden.entrySet()) {
            if (entry.getKey().getVisibility() == View.INVISIBLE) entry.getKey().setVisibility(entry.getValue());
        }
        backgrounds.clear(); cleared.clear(); hidden.clear(); panel = null;
    }
}
