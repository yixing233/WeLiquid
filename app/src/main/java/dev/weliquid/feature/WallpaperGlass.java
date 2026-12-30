package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

import java.lang.ref.WeakReference;
import java.util.WeakHashMap;

/** A single recorded image per wallpaper. Scrolling changes only the row's sample offset. */
final class WallpaperGlass extends Drawable {
    private static final WeakHashMap<ImageView, Source> sources = new WeakHashMap<>();
    private static final class Source implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        final WeakReference<ImageView> image;
        final WeakHashMap<WallpaperGlass, Boolean> clients = new WeakHashMap<>();
        final RenderNode node = new RenderNode("WeLiquid-list-wallpaper");
        final int[] at = new int[2];
        Drawable picture;
        int alpha, width, height;
        long revision;
        ViewTreeObserver tree;

        Source(ImageView view) {
            image = new WeakReference<>(view);
            view.addOnAttachStateChangeListener(this);
            onViewAttachedToWindow(view);
        }
        @Override public void onViewAttachedToWindow(View view) {
            ViewTreeObserver next = view.getViewTreeObserver();
            if (tree == next && next.isAlive()) return;
            if (tree != null && tree.isAlive()) tree.removeOnPreDrawListener(this);
            tree = next;
            if (tree.isAlive()) tree.addOnPreDrawListener(this);
        }
        @Override public void onViewDetachedFromWindow(View view) {
            if (tree != null && tree.isAlive()) tree.removeOnPreDrawListener(this);
            tree = null;
            node.discardDisplayList();
        }
        @Override public boolean onPreDraw() {
            ImageView view = image.get();
            if (view == null || clients.isEmpty() || !view.isShown()) return true;
            view.getLocationInWindow(at);
            boolean changed = stale(view);
            for (WallpaperGlass glass : clients.keySet()) {
                View row = glass.owner.get();
                if (row == null || !row.isAttachedToWindow() || !row.isShown()) continue;
                row.getLocationInWindow(glass.at);
                // Adjacent tabs stay attached. Do not schedule redraws until they
                // intersect the window; leave x/y at their last rendered values.
                int dx = glass.at[0] - at[0], dy = glass.at[1] - at[1];
                if (dx >= view.getWidth() || dy >= view.getHeight()
                        || dx + row.getWidth() <= 0 || dy + row.getHeight() <= 0) continue;
                if (changed || glass.drawnRevision != revision || glass.x != -dx || glass.y != -dy
                        || glass.materialRevision != GlassMaterialSettings.revision()) row.invalidate();
            }
            return true;
        }
        boolean stale(ImageView view) {
            return !node.hasDisplayList() || picture != view.getDrawable() || alpha != view.getImageAlpha()
                    || width != view.getWidth() || height != view.getHeight();
        }
        void record(ImageView view) {
            if (!stale(view)) return;
            width = view.getWidth(); height = view.getHeight();
            picture = view.getDrawable(); alpha = view.getImageAlpha();
            node.setPosition(0, 0, width, height);
            Canvas canvas = node.beginRecording(width, height);
            try { view.draw(canvas); } finally { node.endRecording(); }
            revision++;
        }
    }

    private final WeakReference<View> owner;
    private final String key;
    private final LiquidGlassLayer layer = new LiquidGlassLayer();
    private LiquidGlassDecoration light;
    private final int[] at = new int[2];
    private final Rect visible = new Rect();
    private final RectF bounds = new RectF();
    private final float density;
    private final boolean dark;
    private final float radius;
    private Source source;
    private long materialRevision = -1;
    private long drawnRevision = -1;
    private int x, y, mode, tint;
    private float blur;

    static boolean available(View view) {
        return WallpaperUnderlay.find(view) != null && ChatGlassSurface.mode("page_cards") != ChatGlassSurface.PLAIN;
    }

    WallpaperGlass(View view, String key, float radius, boolean dark) {
        owner = new WeakReference<>(view);
        this.key = key;
        this.radius = radius;
        this.dark = dark;
        density = view.getResources().getDisplayMetrics().density;
    }
    private boolean forceLiquid;
    WallpaperGlass liquid() {
        forceLiquid = true;
        materialRevision = -1;
        return this;
    }
    private float pressure;
    void press(float value) {
        pressure = Math.max(0f, value);
        invalidateSelf();
    }
    @Override public void draw(Canvas canvas) {
        bounds.set(getBounds());
        paint(canvas, bounds, null);
    }
    boolean paint(Canvas canvas, RectF rect, Path clip) {
        View view = owner.get();
        if (view == null || !canvas.isHardwareAccelerated() || rect.isEmpty()) return false;
        ImageView image = WallpaperUnderlay.find(view);
        if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) return false;
        if (materialRevision != GlassMaterialSettings.revision()) {
            materialRevision = GlassMaterialSettings.revision();
            mode = forceLiquid ? ChatGlassSurface.LIQUID : ChatGlassSurface.mode(key);
            blur = ChatGlassSurface.blurRadiusDp(key, mode) * density;
            tint = LiquidGlassLayer.tintAlpha(ChatGlassSurface.opacity(key), mode == ChatGlassSurface.LIQUID, blur);
        }
        if (mode == ChatGlassSurface.PLAIN) return false;
        if (source == null || source.image.get() != image) {
            if (source != null) source.clients.remove(this);
            source = sources.computeIfAbsent(image, Source::new);
            source.clients.put(this, true);
        }
        source.record(image);
        drawnRevision = source.revision;
        image.getLocationInWindow(source.at);
        view.getLocationInWindow(at);
        x = source.at[0] - at[0]; y = source.at[1] - at[1];
        rect.roundOut(visible);
        int save = canvas.save();
        try {
            if (clip != null) canvas.clipPath(clip);
            boolean liquid = mode == ChatGlassSurface.LIQUID;
            LiquidGlassSettings optics = GlassMaterialSettings.optics(key);
            boolean sampled = layer.drawRecordedBackground(canvas, source.node, source.revision, x, y, rect,
                    visible, radius, blur, liquid, dark ? 0xff1d1e22 : 0xffffffff, density, tint, optics);
            if (sampled && liquid && optics.highlight > 0f) {
                if (light == null) light = new LiquidGlassDecoration();
                light.highlight(canvas, rect, radius, density, .75f + .25f * pressure, pressure, -1f, -45f, optics);
            }
            return true;
        } finally { canvas.restoreToCount(save); }
    }
    void release() {
        if (source != null) source.clients.remove(this);
        source = null;
        layer.release();
        if (light != null) light.release();
    }
    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
