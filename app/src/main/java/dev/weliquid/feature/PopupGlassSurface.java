package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.view.View;
import java.lang.ref.WeakReference;

/** Samples a separate host window in screen coordinates, before drawing the popup's controls. */
class PopupGlassSurface extends Drawable {
    private final WeakReference<View> owner, source;
    private final RenderNode backdrop = new RenderNode("WeLiquid-message-menu-backdrop");
    private final LiquidGlassLayer glass = new LiquidGlassLayer();
    private final LiquidGlassDecoration decoration = new LiquidGlassDecoration();
    private final RectF rect = new RectF();
    private final Rect visible = new Rect();
    private final int[] at = new int[2], sourceAt = new int[2];
    private int x = Integer.MIN_VALUE, y, width, height, padding, alpha = 255;
    private int mode, opacity, color;
    private float density, radius, blur;
    private long revision;
    private boolean dirty = true, ready, disposed, warned;
    private String component;

    PopupGlassSurface material(String component) { this.component = component; return this; }

    PopupGlassSurface(View owner, View source) {
        this.owner = new WeakReference<>(owner);
        this.source = new WeakReference<>(source);
    }

    void configure(boolean dark, float density) { configure(dark, density, false); }

    boolean needsBackdrop() { return mode != ChatGlassSurface.PLAIN; }

    void configure(boolean dark, float density, boolean menuDefaults) {
        this.density = density;
        radius = 18f * density;
        mode = menuDefaults ? ChatGlassSurface.LIQUID : ChatGlassSurface.mode(component);
        blur = ChatGlassSurface.blurRadiusDp(component, mode) * density;
        opacity = ChatGlassSurface.opacity(component);
        if (menuDefaults) {
            blur = Math.max(blur, 12f * density);
            opacity = opacity < 0 ? 40 : Math.max(24, Math.min(65, opacity));
        }
        color = dark ? 0xFF191919 : 0xFFF7F7F7;
        invalidateBackdrop();
    }

    void minimumOpacity(int percent) { opacity = Math.max(opacity, percent); invalidateSelf(); }

    void shape(int tint, float corner) { color = tint; radius = corner; }

    void invalidateBackdrop() { dirty = true; invalidateSelf(); }

    void locate(View view, int[] out) { view.getLocationOnScreen(out); }

    boolean record(View root, RecordingCanvas canvas) {
        root.draw(canvas);
        return true;
    }

    void updatePosition() {
        View view = owner.get(), root = source.get();
        if (view == null || root == null || disposed) return;
        locate(view, at);
        root.getLocationOnScreen(sourceAt);
        int nextX = at[0] - sourceAt[0], nextY = at[1] - sourceAt[1];
        if (x != nextX || y != nextY || width != view.getWidth() || height != view.getHeight()) {
            x = nextX; y = nextY; width = view.getWidth(); height = view.getHeight();
            invalidateBackdrop();
        }
    }

    Rect surfaceBounds() { return getBounds(); }

    boolean sourceAvailable(View root, View view) {
        return root.isAttachedToWindow() && root.isShown() && root.getRootView() != view.getRootView();
    }

    @Override public void draw(Canvas canvas) {
        if (disposed) return;
        View view = owner.get(), root = source.get();
        if (view == null) return;
        updatePosition();
        Rect b = surfaceBounds();
        rect.set(b.left, b.top, b.right, b.bottom);
        visible.set(b);
        if (b.isEmpty()) return;
        boolean canSample = needsBackdrop() && canvas.isHardwareAccelerated()
                && root != null && sourceAvailable(root, view);
        if (canSample && (dirty || ready && !backdrop.hasDisplayList())) {
            dirty = false; ready = false;
            LiquidGlassSettings settings = GlassMaterialSettings.optics(component);
            float reach = mode == ChatGlassSurface.LIQUID && settings.edgeWidth > 0f
                    ? 24f * density * settings.refraction * (1f + settings.dispersion) : 0f;
            padding = (int) Math.ceil(Math.max(1f, Math.max(blur * 1.5f, reach)));
            try {
                int w = b.width() + padding * 2, h = b.height() + padding * 2;
                backdrop.setPosition(0, 0, w, h);
                RecordingCanvas recording = backdrop.beginRecording(w, h);
                try {
                    recording.translate(padding - x - b.left, padding - y - b.top);
                    ready = record(root, recording);
                } finally { backdrop.endRecording(); }
                if (ready) revision++;
            } catch (Throwable error) {
                ready = false; backdrop.discardDisplayList();
                if (!warned) NavigationBarFeature.log("消息菜单背景取样失败 " + error.getClass().getSimpleName());
                warned = true;
            }
        }
        float corner = Math.min(radius, Math.min(rect.width(), rect.height()) / 2f);
        int save = alpha < 255 ? canvas.saveLayerAlpha(rect, alpha) : canvas.save();
        int tint = mode == ChatGlassSurface.PLAIN || !canSample || !ready ? 255
                : LiquidGlassLayer.tintAlpha(opacity, mode == ChatGlassSurface.LIQUID, blur);
        boolean sampled = glass.drawRecordedBackground(canvas, canSample && ready ? backdrop : null,
                revision, b.left - padding, b.top - padding, rect, visible, corner, blur,
                mode == ChatGlassSurface.LIQUID, color, density, tint, GlassMaterialSettings.optics(component));
        if (sampled && mode == ChatGlassSurface.LIQUID && corner > 0f)
            decoration.highlight(canvas, rect, corner, density, 1f, 0f, -1f, -45f, GlassMaterialSettings.optics(component));
        canvas.restoreToCount(save);
    }

    void dispose() {
        if (disposed) return;
        disposed = true; ready = false;
        backdrop.discardDisplayList(); glass.release(); decoration.release();
    }

    @Override public void getOutline(Outline outline) {
        Rect b = surfaceBounds();
        outline.setRoundRect(b.left, b.top, b.right, b.bottom, radius);
    }
    @Override public void setAlpha(int value) { alpha = Math.max(0, Math.min(255, value)); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
