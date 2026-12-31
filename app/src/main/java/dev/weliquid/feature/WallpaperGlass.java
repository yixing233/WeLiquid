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
        final LiquidGlassLayer.WallpaperBlur filtered = new LiquidGlassLayer.WallpaperBlur();
        final int[] at = new int[2];
        Drawable picture;
        int alpha, width, height;
        long revision;
        long materialRevision = -1;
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
            filtered.reset();
        }
        @Override public boolean onPreDraw() {
            ImageView view = image.get();
            if (view == null || clients.isEmpty() || !view.isShown()) return true;
            view.getLocationInWindow(at);
            boolean changed = stale(view);
            for (WallpaperGlass glass : clients.keySet()) {
                View row = glass.owner.get();
                if (row == null || !row.isAttachedToWindow() || !row.isShown()) continue;
                glass.locate(row, view, at);
                // Adjacent tabs stay attached. Do not schedule redraws until they
                // intersect the window; leave x/y at their last rendered values.
                int dx = glass.at[0], dy = glass.at[1];
                if (dx >= view.getWidth() || dy >= view.getHeight()
                        || dx + row.getWidth() <= 0 || dy + row.getHeight() <= 0) continue;
                if (changed || glass.drawnRevision != revision || glass.x != -dx || glass.y != -dy
                        || glass.materialRevision != GlassMaterialSettings.revision()
                        || glass.textureReady != glass.hasTexture()) {
                    // Ripple backgrounds have their own display list. A row redraw alone can
                    // replay the sample captured halfway through a VAS slide-in transition.
                    Drawable background = row.getBackground();
                    if (background instanceof DiscoverPageCards.CardRippleDrawable) background.invalidateSelf();
                    else row.invalidate();
                }
            }
            return true;
        }
        boolean stale(ImageView view) {
            return !node.hasDisplayList() || picture != view.getDrawable() || alpha != view.getImageAlpha()
                    || width != view.getWidth() || height != view.getHeight();
        }
        void record(ImageView view) {
            if (materialRevision != GlassMaterialSettings.revision()) {
                materialRevision = GlassMaterialSettings.revision();
                filtered.reset();
                revision++;
            }
            if (!stale(view)) return;
            filtered.reset();
            width = view.getWidth(); height = view.getHeight();
            filtered.size(width, height);
            picture = view.getDrawable(); alpha = view.getImageAlpha();
            node.setPosition(0, 0, width, height);
            Canvas canvas = node.beginRecording(width, height);
            try { view.draw(canvas); } finally { node.endRecording(); }
            revision++;
        }
        void remove(WallpaperGlass glass) {
            clients.remove(glass);
            if (!clients.isEmpty()) return;
            ImageView view = image.get();
            if (view != null) {
                view.removeOnAttachStateChangeListener(this);
                sources.remove(view);
            }
            if (tree != null && tree.isAlive()) tree.removeOnPreDrawListener(this);
            tree = null;
            node.discardDisplayList();
            filtered.reset();
        }
    }

    private final WeakReference<View> owner;
    private WeakReference<View> page;
    private final int[] pageAt = new int[2];
    private final String key;
    private LiquidGlassLayer layer;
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
    private boolean textureReady;

    private boolean hasTexture() {
        return source != null && source.filtered.texture(blur,
                mode == ChatGlassSurface.LIQUID ? GlassMaterialSettings.optics(key).saturation : 1f) != null;
    }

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

    private void locate(View row, ImageView image, int[] imageAt) {
        row.getLocationInWindow(at);
        View root = page == null ? null : page.get();
        if (DiscoverPageCards.localWallpaper(root, image)) {
            root.getLocationInWindow(pageAt);
            imageAt = pageAt;
        }
        at[0] -= imageAt[0];
        at[1] -= imageAt[1];
    }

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
        if (mode == ChatGlassSurface.PLAIN) {
            if (source != null) release();
            return false;
        }
        if (source == null || source.image.get() != image) {
            if (layer != null) layer.release();
            if (source != null) source.remove(this);
            source = sources.computeIfAbsent(image, Source::new);
            source.clients.put(this, true);
            layer = new LiquidGlassLayer(source.filtered);
            page = null;
            for (View v = view; v != null; v = v.getParent() instanceof View parent ? parent : null) {
                if (DiscoverPageCards.localWallpaper(v, image)) {
                    page = new WeakReference<>(v);
                    break;
                }
            }
        }
        source.record(image);
        drawnRevision = source.revision;
        image.getLocationInWindow(source.at);
        locate(view, image, source.at);
        x = -at[0]; y = -at[1];
        rect.roundOut(visible);
        int save = canvas.save();
        try {
            if (clip != null) canvas.clipPath(clip);
            boolean liquid = mode == ChatGlassSurface.LIQUID;
            LiquidGlassSettings optics = GlassMaterialSettings.optics(key);
            textureReady = hasTexture();
            boolean sampled = layer.drawRecordedBackground(canvas, source.node, source.revision, x, y, rect,
                    visible, radius, blur, liquid, dark ? 0xff1d1e22 : 0xffffffff, density, tint, optics);
            // Reuse the immutable GPU sample across rows. Record the image directly
            // so the offscreen renderer never shares the window's live RenderNode.
            if (source.filtered.needsTexture()) source.filtered.warm(image::draw);
            if (sampled && liquid && optics.highlight > 0f) {
                if (light == null) light = new LiquidGlassDecoration();
                light.highlight(canvas, rect, radius, density, .75f + .25f * pressure, pressure, -1f, -45f, optics);
            }
            return true;
        } finally { canvas.restoreToCount(save); }
    }
    void release() {
        if (source != null) source.remove(this);
        source = null;
        page = null;
        textureReady = false;
        if (layer != null) layer.release();
        layer = null;
        if (light != null) light.release();
        light = null;
    }
    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
