package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The home-bar liquid glass used as a card background, so the floating chat header and the
 * floating chat footer carry the same material as the bottom navigation bar.
 *
 * <p>The material is a background Drawable, not a separate overlay View: the host card keeps
 * its own {@code View.draw} order, its elevation shadow and its outline clip, and only its
 * fill changes. Sampling records the largest sibling content view (the message list) into a
 * {@code RenderNode}; the consumer is never part of that recording, so no draw reentrancy
 * guard is needed and the card never captures itself.</p>
 *
 * <p>Every unusable environment (no sibling content, software canvas, captured surface,
 * window mismatch) falls back to the previous solid card instead of a half transparent shell.</p>
 */
final class ChatGlassSurface extends Drawable {
    /** nav_bar_glass_mode: 0 plain surface, 1 frosted, 2 liquid glass. Shared with the home bar. */
    static final int PLAIN = 0, FROSTED = 1, LIQUID = 2;

    private final View consumer;
    private final View backdropAnchor;
    private final LiquidGlassLayer glass = new LiquidGlassLayer();
    private LiquidGlassLayer rowLayer;
    private LiquidGlassLayer toolbarLayer;
    private final Map<Object, LiquidGlassLayer> regions = new LinkedHashMap<>();
    private final LiquidGlassDecoration decoration = new LiquidGlassDecoration();
    private final RectF rect = new RectF();
    private final Rect bounds = new Rect();
    private final int[] backdropAt = new int[2], consumerAt = new int[2];
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private ViewBackdropSampler sampler;
    private View source, content, excluded;
    private WeakReference<View> backdropSource;
    private WeakReference<View> backdropContent;
    private int mode = LIQUID, color = 0xFFF7F7F7, opacity = LiquidGlassLayer.AUTO_OPACITY;
    private float radius, blur, density = 1f;
    private boolean dark, running;
    private int visibleHeight = -1;
    private ChatGlassSurface pinnedSource;
    private Runnable invalidateCards;
    private String materialComponent;
    private long materialRevision = -1;

    ChatGlassSurface(View consumer) { this(consumer, consumer); }

    /** A nested control can start the backdrop search at the edge of its host card. */
    ChatGlassSurface(View consumer, View backdropAnchor) {
        this.consumer = consumer;
        this.backdropAnchor = backdropAnchor;
    }

    ChatGlassSurface material(String component) { materialComponent = component; return this; }

    void pinnedStack(float minBlur, Runnable invalidate) {
        blur = minBlur;
        cardRedraw(invalidate);
    }

    void cardRedraw(Runnable invalidate) {
        invalidateCards = invalidate;
        if (sampler != null) sampler.cards(invalidate);
    }

    void pinnedSource(ChatGlassSurface owner) { pinnedSource = owner; }

    /** The same switch and blur radius the home bar reads: one material setting for both. */
    static int mode() { return BubbleSettings.readInt(NavigationBarFeature.KEY_EFFECT, LIQUID, PLAIN, LIQUID); }

    static int mode(String component) {
        GlassMaterialSettings local = GlassMaterialSettings.override(component);
        return local == null ? mode() : local.mode;
    }

    static int blurRadiusDp(String component, int mode) {
        GlassMaterialSettings local = GlassMaterialSettings.override(component);
        return local == null ? blurRadiusDp(mode) : local.blur;
    }

    static int opacity(String component) {
        GlassMaterialSettings local = GlassMaterialSettings.override(component);
        return local == null ? opacity() : local.opacity;
    }

    static int blurRadiusDp(int mode) {
        return BubbleSettings.readInt(NavigationBarFeature.KEY_BLUR, mode == FROSTED ? 25 : 8, 0, 40);
    }

    /** Same tint opacity as the home bar; {@link LiquidGlassLayer#AUTO_OPACITY} keeps the material default. */
    static int opacity() {
        return BubbleSettings.readInt(NavigationBarFeature.KEY_OPACITY, LiquidGlassLayer.AUTO_OPACITY,
                LiquidGlassLayer.AUTO_OPACITY, 100);
    }

    void configure(int color, float radius, float density, boolean dark, int mode, int blurDp) {
        this.color = color; this.radius = radius; this.density = density > 0f ? density : 1f;
        this.dark = dark; this.mode = mode; this.blur = blurDp * this.density;
        // Read here rather than threaded through every caller: configure runs on each material refresh.
        this.opacity = opacity(materialComponent);
        long revision = GlassMaterialSettings.revision();
        if (materialRevision != revision) {
            materialRevision = revision;
            consumer.invalidate();
            invalidateSelf();
        }
    }

    /** A detached decoration can own a distant chat layout; source == content captures that layout directly. */
    void backdrop(View source, View content) {
        if (source == null) {
            backdropSource = backdropContent = null;
            return;
        }
        if (backdropSource == null || backdropSource.get() != source) backdropSource = new WeakReference<>(source);
        if (content == source) backdropContent = backdropSource;
        else if (content == null) backdropContent = null;
        else if (backdropContent == null || backdropContent.get() != content) backdropContent = new WeakReference<>(content);
    }

    private int opacityFloor;
    void minimumOpacity(int percent) { opacityFloor = percent; }

    private int insetLeft, insetTop, insetRight, insetBottom;
    void cardInsets(int left, int top, int right, int bottom) {
        if (insetLeft == left && insetTop == top && insetRight == right && insetBottom == bottom) return;
        insetLeft = left; insetTop = top; insetRight = right; insetBottom = bottom;
        invalidateSelf();
    }

    void visibleHeight(int height) { visibleHeight = height; }

    /**
     * Binds and starts this surface's backdrop sampler without drawing, for another layer drawn
     * by the same consumer (the home progressive blur). Null when no backdrop is usable.
     */
    ViewBackdropSampler sharedSampler() { return bind() ? sampler : null; }

    /**
     * The backdrop behind the card changed in a way the sampler cannot see by itself (the host
     * moved the card's parent back after a pull, a page laid over it went away). Counts as a
     * host content revision: it renews the capture budget and redraws, so a plain fallback
     * left by an unusable frame does not wait for the next scroll.
     */
    void refresh() {
        if (sampler != null) sampler.sourceContentChanged();
        else if (consumer != null) consumer.invalidate();
    }

    @Override public void draw(Canvas canvas) {
        draw(canvas, null);
    }

    /** A compound card keeps one effect per logical region while its bounds animate. */
    void drawRegion(Canvas canvas, int regionId) {
        draw(canvas, Integer.valueOf(regionId));
    }

    boolean drawToolbar(Canvas canvas, RectF[] chips, int count) {
        if (!"chat_toolbar".equals(materialComponent) || mode == PLAIN || !canvas.isHardwareAccelerated()
                || blur < 16f || count < 2 || count > LiquidGlassLayer.PillRow.MAX_CHIPS) return false;
        for (int i = 0; i < count; i++) {
            if (chips[i].width() <= 0 || chips[i].height() <= 0
                    || (i > 0 && chips[i].left - chips[i - 1].right < 3)) return false;
        }
        if (!bind()) return false;
        if (toolbarLayer == null) toolbarLayer = new LiquidGlassLayer();
        LiquidGlassLayer.PillRow row = toolbarLayer.toolbar(chips, count, radius);
        LiquidGlassSettings optics = GlassMaterialSettings.optics(materialComponent);
        if (!toolbarLayer.prepareBase(canvas, sampler, row.bounds, 0f, blur, mode == LIQUID, dark, density,
                true, opacity, optics, true)) return false;
        toolbarLayer.drawSnapshot(canvas);
        if (mode == LIQUID) row.highlight(canvas, decoration, density, optics);
        return true;
    }

    /** Only batch disjoint, untransformed pills. A failed capture leaves the canvas
     * untouched so the normal per-card path can still handle partial coverage. */
    boolean drawRow(Canvas canvas, RectF left, float lr, LiquidGlassDecoration ls,
                    RectF middle, float mr, LiquidGlassDecoration ms,
                    RectF right, float rr, LiquidGlassDecoration rs) {
        if (mode == PLAIN || !canvas.isHardwareAccelerated() || blur < 16f
                || left.width() <= 0 || middle.width() <= 0 || right.width() <= 0
                || left.height() <= 0 || middle.height() <= 0 || right.height() <= 0
                || middle.left - left.right < 3 || right.left - middle.right < 3) return false;
        if (!bind()) return false;
        if (rowLayer == null) rowLayer = new LiquidGlassLayer();
        LiquidGlassLayer.PillRow row = rowLayer.row(left, lr, middle, mr, right, rr);
        bounds.set((int) row.bounds.left, (int) row.bounds.top, (int) row.bounds.right, (int) row.bounds.bottom);
        if (!directBackdropCoversCard()) return false;
        LiquidGlassSettings optics = GlassMaterialSettings.optics(materialComponent);
        if (!rowLayer.prepareBase(canvas, sampler, row.bounds, 0f, blur, mode == LIQUID, dark, density,
                true, opacity, optics, true)) return false;
        if (ls != null) ls.dropShadow(canvas, left, lr, density, dark);
        if (ms != null) ms.dropShadow(canvas, middle, mr, density, dark);
        if (rs != null) rs.dropShadow(canvas, right, rr, density, dark);
        rowLayer.drawSnapshot(canvas);
        if (mode == LIQUID) row.highlight(canvas, decoration, density, optics);
        return true;
    }

    private void draw(Canvas canvas, Integer regionId) {
        if (visibleHeight > 0 && getBounds().bottom != visibleHeight)
            setBounds(0, 0, consumer.getWidth(), visibleHeight);
        bounds.set(getBounds());
        bounds.left += insetLeft; bounds.top += insetTop; bounds.right -= insetRight; bounds.bottom -= insetBottom;
        if (bounds.width() <= 0 || bounds.height() <= 0) return;
        rect.set(bounds.left, bounds.top, bounds.right, bounds.bottom);
        if (mode == PLAIN || !canvas.isHardwareAccelerated()) { stopSampling(); plain(canvas); return; }
        if (pinnedSource != null) {
            drawPinned(canvas);
            return;
        }
        if (!directBackdropCoversCard()) {
            // A partial notification backdrop can still feed the header gradient.
            // Discarding its node here also invalidates the band queued earlier in this draw.
            if (!"chat_header".equals(materialComponent)) stopSampling();
            plain(canvas);
            return;
        }
        if (!bind()) { plain(canvas); return; }
        drawLayer(canvas, layer(regionId), sampler, GlassMaterialSettings.optics(materialComponent));
    }

    private void drawLayer(Canvas canvas, LiquidGlassLayer layer, ViewBackdropSampler input, LiquidGlassSettings optics) {
        boolean sampled = layer.prepareBase(canvas, input, rect, radius, blur, mode == LIQUID, dark, density, true,
                opacityFloor > 0 ? Math.max(opacity, opacityFloor) : opacity, optics,
                materialComponent != null && materialComponent.startsWith("chat_"));
        // Video covers may live on a separate surface. Composite the requested translucent
        // control over the live cover while the normal backdrop is unavailable.
        boolean liveCover = !sampled && "native_top".equals(materialComponent) && (color >>> 24) < 255;
        if (liveCover) plain(canvas);
        else layer.drawSnapshot(canvas);
        if (mode == LIQUID && (sampled || liveCover)) {
            decoration.highlight(canvas, rect, radius, density, 0.75f, 0f, -1f, -45f, optics);
        }
    }

    private void drawPinned(Canvas canvas) {
        View anchor = pinnedSource.consumer;
        if (!contains(anchor, consumer) || consumer.getWindowToken() != anchor.getWindowToken()) {
            plain(canvas);
            return;
        }
        ViewBackdropSampler shared = pinnedSource.sharedSampler();
        if (shared == null) { plain(canvas); return; }
        // Each sheet owns its lens, tint and opacity. Its sample uses stack
        // coordinates even during a fold animation or a height change.
        anchor.getLocationInWindow(backdropAt);
        consumer.getLocationInWindow(consumerAt);
        int dx = consumerAt[0] - backdropAt[0], dy = consumerAt[1] - backdropAt[1];
        rect.set(bounds.left + dx, bounds.top + dy, bounds.right + dx, bounds.bottom + dy);
        int save = canvas.save();
        try {
            canvas.translate(-dx, -dy);
            running = true;
            LiquidGlassSettings optics = GlassMaterialSettings.optics(materialComponent);
            // Include the strongest lens on either sheet, even when the frosted rear draws first.
            shared.cardPadding((int) Math.ceil(density * (12f + Math.max(36f,
                    24f * optics.refraction * (1f + optics.dispersion)))));
            drawLayer(canvas, glass, shared, optics);
        } finally { canvas.restoreToCount(save); }
    }

    private boolean directBackdropCoversCard() {
        View fixed = backdropSource == null ? null : backdropSource.get();
        if (fixed == null || backdropContent == null || backdropContent.get() != fixed
                || contains(fixed, consumer)) return true;
        // A notification chat initially starts below the title. Sampling that partial
        // overlap feeds empty pixels into the lens until the chat finishes its layout.
        fixed.getLocationInWindow(backdropAt);
        consumer.getLocationInWindow(consumerAt);
        int x = consumerAt[0] - backdropAt[0], y = consumerAt[1] - backdropAt[1];
        return x + bounds.left >= 0 && y + bounds.top >= 0
                && x + bounds.right <= fixed.getWidth() && y + bounds.bottom <= fixed.getHeight();
    }

    /**
     * Binds the sampler to the card's parent and to the largest sibling content view. The
     * sampler requires both endpoints to be direct children of one source view.
     */
    private boolean bind() {
        View fixedSource = backdropSource == null ? null : backdropSource.get();
        View fixedContent = backdropContent == null ? null : backdropContent.get();
        if (fixedSource != null && fixedContent != null && !contains(fixedContent, consumer)) {
            if (sampler != null && source != fixedSource) stopSampling();
            if (sampler == null) sampler = new ViewBackdropSampler(fixedSource, consumer);
            if (source != fixedSource || content != fixedContent) {
                source = fixedSource; content = fixedContent;
                sampler.source(fixedSource, fixedContent);
            }
            startSampler();
            running = true;
            return true;
        }
        if (backdropAnchor == null || !(backdropAnchor.getParent() instanceof View)) { stop(); return false; }
        View child = backdropAnchor;
        View host = null, backer = null;
        for (int depth = 0; depth < 5 && child.getParent() instanceof View; depth++) {
            host = (View) child.getParent();
            backer = backer(host, child);
            if (backer != null) break;
            child = host;
        }
        if (backer == null) { stop(); return false; }
        if (sampler != null && (source != host || excluded != child)) stopSampling();
        if (sampler == null) sampler = new ViewBackdropSampler(host, consumer, child);
        excluded = child;
        if (source != host || content != backer) {
            source = host; content = backer;
            // The constructor seeds content with the source; a card must record the sibling list
            // only, otherwise the whole host (this card included) is captured and re-enters.
            sampler.source(host, backer);
        }
        startSampler();
        running = true;
        return true;
    }

    private void startSampler() {
        sampler.cards(invalidateCards);
        // A panel may share this consumer but have its own blur setting.
        if (!"chat_panels".equals(materialComponent)) {
            boolean header = "chat_header".equals(materialComponent);
            sampler.chatStrip(blur >= 16f && (header
                    || "chat_footer".equals(materialComponent) || "chat_toolbar".equals(materialComponent)), header);
        }
        sampler.start();
    }

    private static boolean contains(View root, View view) {
        for (View current = view; current != null;
             current = current.getParent() instanceof View ? (View) current.getParent() : null)
            if (current == root) return true;
        return false;
    }

    private LiquidGlassLayer layer(Integer regionId) {
        // A footer changes size as panels open; its effect has one persistent owner.
        if (regionId == null && visibleHeight >= 0) return glass;
        // Geometry is not identity during the native plus/send transition. Evicting by
        // animated bounds can discard nodes already queued earlier in the same frame.
        Object key = regionId != null ? regionId
                : bounds.left + "," + bounds.top + "," + bounds.right + "," + bounds.bottom;
        LiquidGlassLayer value = regions.get(key);
        if (value == null) {
            if (regionId == null && regions.size() >= 8) releaseRegions();
            value = new LiquidGlassLayer();
            regions.put(key, value);
        }
        return value;
    }

    private static View backer(View host, View consumer) {
        if (!(host instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) host;
        View best = null;
        long area = 0L;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child == null || child == consumer || !child.isShown() || child.getAlpha() <= 0f
                    || isConversationWallpaper(host, child)) continue;
            long candidate = (long) child.getWidth() * child.getHeight();
            if (candidate > area) { area = candidate; best = child; }
        }
        return best;
    }

    private static boolean isConversationWallpaper(View host, View child) {
        if (!"com.tencent.mm.ui.conversation.MainUIView".equals(host.getClass().getName())) return false;
        String name = child.getClass().getName();
        return "com.tencent.mm.plugin.multitask.ui.bg.DynamicBgContainer".equals(name)
                || "com.tencent.mm.dynamicbackground.view.GradientColorBackgroundView".equals(name);
    }

    private void plain(Canvas canvas) {
        fill.setColor(color);
        canvas.drawRoundRect(rect, radius, radius, fill);
    }

    /** Idempotent: called on every frame that cannot sample, and when the host is restored. */
    void stop() {
        stopSampling();
        releaseRegions();
        backdropSource = null; backdropContent = null;
    }

    private void stopSampling() {
        if (rowLayer != null) { rowLayer.release(); rowLayer = null; }
        if (toolbarLayer != null) { toolbarLayer.release(); toolbarLayer = null; }
        if (sampler != null) { sampler.stop(); sampler = null; }
        if (running) { glass.release(); decoration.release(); running = false; }
        source = null; content = null; excluded = null;
        releaseRegions();
    }

    private void releaseRegions() {
        for (LiquidGlassLayer layer : regions.values()) layer.release();
        regions.clear();
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

    /** Keeps a host that clips to the drawable outline rounded instead of square. */
    @Override public void getOutline(Outline outline) {
        Rect area = getBounds();
        if (area.isEmpty()) return;
        if (radius > 0f) outline.setRoundRect(area, radius); else outline.setRect(area);
    }
}
