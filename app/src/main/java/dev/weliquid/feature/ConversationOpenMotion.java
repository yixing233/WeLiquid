package dev.weliquid.feature;

import android.animation.ValueAnimator;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Outline;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderNode;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.PathInterpolator;
import android.view.animation.Transformation;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/** Begin with the tapped row, then hand the same frame to the embedded chat when it is ready. */
final class ConversationOpenMotion implements ViewTreeObserver.OnPreDrawListener, Runnable {
    private static final String PANE = "com.tencent.mm.ui.tools.TestTimeForChatting";
    private static final int HOME_CONTAINER = 0x7f093c61, HOME_PREVIEW = 0x7f095262;
    static final PathInterpolator EASE_IN_OUT = new PathInterpolator(.42f, 0f, .58f, 1f);
    static final int CLOSE_MS = 295;
    static final int OPEN_MS = 360;
    private static WeakReference<ConversationOpenMotion> pending = new WeakReference<>(null);

    private final View root;
    private final Rect from;
    private final int chatId;
    private final float radius;
    private final ViewTreeObserver tree;
    private ConversationReturnMotion origin;
    private int side, gap;
    private View chat;
    private Card card;
    private Runnable pendingBack;
    private WeakReference<View> previewRow;
    private String rowIdentity;
    private long previewFrameTime;
    private float previewTime;
    private final Rect previewFrame = new Rect();
    private final Runnable previewTick = this::advancePreview;

    static void init(ClassLoader loader) {
        try {
            Class<?> pane = Class.forName(PANE, false, loader);
            // LauncherUI clears this callback immediately after starting the fragment slide.
            // Replace it in the same call stack, before the first frame can move sideways.
            XposedBridge.hookAllMethods(pane, "setOndispatchDraw", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    ConversationOpenMotion next = pending.get();
                    if (next != null && !param.hasThrowable() && param.args.length == 1 && param.args[0] == null
                            && param.thisObject instanceof ViewGroup group) next.onSlideReady(group);
                }
            });
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // The pre-draw path also handles hosts without this callback.
        }
    }

    private void onSlideReady(ViewGroup pane) {
        if (previewRow != null || pane.getRootView() != root || !root.hasWindowFocus() || !pane.isShown()
                || pane.getWidth() < root.getWidth() * .9f || pane.getHeight() < root.getHeight() * .75f) return;
        for (int i = 0; i < pane.getChildCount(); i++) {
            View child = pane.getChildAt(i);
            if (child.getAnimation() != null && child.isShown() && replace(child, pane)) {
                run();
                return;
            }
        }
    }

    static void cancelPending() {
        ConversationOpenMotion previous = pending.get();
        if (previous != null) previous.run();
    }

    record ActivityLaunch(String identity, Rect bounds, float radius, float time,
                          WeakReference<View> row, int side, int gap, Card preview) {
        void releasePreview(View window) {
            if (preview == null) return;
            if (window != null) window.getOverlay().remove(preview);
            preview.release();
        }

        Card captureRow() {
            View source = row.get();
            return source != null && source.isAttachedToWindow() && identity.equals(ConversationListBridge.rowIdentity(source))
                    ? Card.capture(source, side, gap) : null;
        }

        Card material() {
            View source = row.get();
            if (source == null) return null;
            Card card = new Card(source);
            card.recordFill(source, side, gap);
            return card;
        }
    }

    static ActivityLaunch takeActivityLaunch(View window) {
        ConversationOpenMotion next = pending.get();
        if (next == null || next.root != window || next.rowIdentity == null || next.rowIdentity.isEmpty()) return null;
        // Just like replace(), continue the press from its original row and clock.
        // Restarting at zero with the already expanded rectangle changes the zoom.
        Rect bounds = new Rect(next.from);
        var end = ConversationReturnMotion.notification(window, next.rowIdentity).destination(window, window);
        if (end.row() != null) {
            int height = end.row().getHeight() - 2 * end.gap();
            int top = Math.round(bounds.exactCenterY() - height * .5f);
            bounds.set(end.row().getLeft() + end.side(), top, end.row().getRight() - end.side(), top + height);
        }
        ActivityLaunch launch = new ActivityLaunch(next.rowIdentity, bounds, next.radius,
                next.previewTime, new WeakReference<>(end.row()), next.side, next.gap, next.card);
        next.root.removeCallbacks(next.previewTick);
        next.card = null;
        next.run();
        return launch;
    }

    static boolean interruptPending(View window, Runnable close) {
        ConversationOpenMotion next = pending.get();
        if (next == null || next.previewRow != null || next.root != window || !window.hasWindowFocus()) return false;
        View layout = window.findViewById(next.chatId);
        if (layout == null || !layout.isShown()) return false;
        // The fragment is visible to LauncherUI but still parked offscreen.
        next.pendingBack = close;
        return true;
    }

    static void prepare(View row, int chatId, int sideDp, int gapDp, int radiusDp, ConversationReturnMotion origin) {
        ConversationOpenMotion next = pending.get();
        if (next != null && next.previewRow != null && next.previewRow.get() == row
                && next.root == row.getRootView() && next.rowIdentity != null
                && next.rowIdentity.equals(ConversationListBridge.rowIdentity(row))) {
            next.previewRow = null;
            next.origin = origin;
            next.root.removeCallbacks(next);
            next.root.postDelayed(next, 3500);
            if (next.previewFrameTime != 0) {
                next.root.removeCallbacks(next.previewTick);
                next.root.postOnAnimation(next.previewTick);
            }
            return;
        }
        begin(row, chatId, sideDp, gapDp, radiusDp, origin, false);
    }

    static void preview(View row, int chatId, int sideDp, int gapDp, int radiusDp) {
        if (pending.get() != null) return;
        begin(row, chatId, sideDp, gapDp, radiusDp, null, true);
    }

    private static void begin(View row, int chatId, int sideDp, int gapDp, int radiusDp,
                              ConversationReturnMotion origin, boolean preview) {
        cancelPending();
        if (!ValueAnimator.areAnimatorsEnabled() || !row.isHardwareAccelerated()
                || !row.isShown() || !row.hasWindowFocus()) return;
        View root = row.getRootView();
        Rect bounds = new Rect();
        if (!row.getGlobalVisibleRect(bounds)) return;
        float density = row.getResources().getDisplayMetrics().density;
        int side = Math.round(sideDp * density), gap = Math.round(gapDp * density);
        bounds.inset(Math.round(side * row.getScaleX()), Math.round(gap * row.getScaleY()));
        if (bounds.isEmpty() || bounds.width() < root.getWidth() * .75f) return;
        ConversationOpenMotion next = new ConversationOpenMotion(root, chatId, bounds, radiusDp * density);
        next.origin = origin;
        next.side = side;
        next.gap = gap;
        next.rowIdentity = ConversationListBridge.rowIdentity(row);
        next.card = Card.capture(row, side, gap);
        if (preview) {
            if (next.card == null) return;
            next.previewRow = new WeakReference<>(row);
        }
        pending = new WeakReference<>(next);
        next.tree.addOnPreDrawListener(next);
        // First inflation can occupy the UI thread beyond WeChat's own 1500 ms watchdog.
        // A new click or lost focus cancels this immediately.
        root.postDelayed(next, preview ? 180 : 3500);
        if (next.card != null && root.isHardwareAccelerated()) {
            next.card.setBounds(0, 0, root.getWidth(), root.getHeight());
            next.advancePreview();
            root.getOverlay().add(next.card);
        }
    }

    private void advancePreview() {
        // Never reveal an empty chat while the fragment is inflating. Before click
        // verification limit feedback to a small lift of the pressed row.
        if (card == null || pendingBack != null) return;
        long now = SystemClock.uptimeMillis();
        float limit = previewRow != null ? .13f : .278f;
        // Advance from the frame actually shown. A slow click handler or fragment
        // inflation must not make the next frame jump across the entire preview.
        long elapsed = Math.min(24L, Math.max(0L, now - previewFrameTime));
        if (previewFrameTime == 0) previewTime = .06f;
        else {
            float response = Math.max(1f, (previewRow != null ? 40f : 98f) * ValueAnimator.getDurationScale());
            previewTime += (limit - previewTime) * elapsed / (response + elapsed);
        }
        previewFrameTime = now;
        float progress = EASE_IN_OUT.getInterpolation(previewTime);
        int w = root.getWidth(), h = root.getHeight();
        frameAt(previewFrame, from, w, h, progress);
        card.previewCorner = cornerAt(radius, w, progress);
        card.update(previewFrame, previewFrame.left, previewFrame.width(), progress);
        // The drawable invalidates its overlay. Avoid invalidating the whole decor.
        if (limit - previewTime > .002f) root.postOnAnimation(previewTick);
    }

    private void detachPreview() {
        if (previewFrameTime == 0 || card == null) return;
        root.removeCallbacks(previewTick);
        root.getOverlay().remove(card);
        card.previewCorner = 0f;
        previewFrameTime = 0;
    }

    static void frameAt(Rect frame, Rect from, int w, int h, float progress) {
        float remaining = 1f - progress;
        frame.set(Math.round(from.left * remaining), Math.round(from.top * remaining),
                w - Math.round((w - from.right) * remaining), h - Math.round((h - from.bottom) * remaining));
    }

    static float cornerAt(float radius, int width, float progress) {
        return (radius + width * .18f * progress) * (1f - progress);
    }

    static float pageScale(Rect frame, int w, int h, float time, boolean hasCard) {
        float zoom = hasCard ? Math.max(0f, 1f - time / .60f) : 0f;
        return Math.max(frame.height() / (float) h,
                frame.width() / (float) w * (1f - .48f * zoom * zoom));
    }

    static void transformPage(Matrix matrix, Rect frame, int width, int height, float time, Card card) {
        float scale = pageScale(frame, width, height, time, card != null);
        float left = width * (1f - scale) * .5f;
        matrix.setScale(scale, scale);
        matrix.postTranslate(left, frame.top);
        if (card != null) card.update(frame, left, width * scale, time);
    }

    private ConversationOpenMotion(View root, int chatId, Rect bounds, float radius) {
        this.root = root;
        this.chatId = chatId;
        from = bounds;
        this.radius = radius;
        tree = root.getViewTreeObserver();
    }

    @Override public void run() {
        if (tree.isAlive()) tree.removeOnPreDrawListener(this);
        root.removeCallbacks(this);
        detachPreview();
        if (card != null) card.release();
        card = null;
        if (pending.get() == this) pending.clear();
    }

    @Override public boolean onPreDraw() {
        if (!root.hasWindowFocus()) {
            run();
            return true;
        }
        if (previewRow != null) return true;
        if (chat == null || !chat.isAttachedToWindow()) chat = root.findViewById(chatId);
        if (chat == null || !chat.isShown() || !chat.getClass().getName().endsWith(".ChattingUILayout")) return true;
        // WeChat parks the whole pane offscreen until its fragment (usually SwipeBackLayout)
        // starts the enter animation. The exit animation runs on the pane itself.
        View target = null;
        for (View v = chat; v != null; v = v.getParent() instanceof View parent ? parent : null) {
            if (PANE.equals(v.getClass().getName())) {
                if (target != null && v.getTranslationX() >= root.getWidth() * .8f && replace(target, v)) run();
                break;
            }
            if (v.getAnimation() != null && v.getWidth() >= root.getWidth() * .9f
                    && v.getHeight() >= root.getHeight() * .75f) target = v;
        }
        return true;
    }

    private boolean replace(View target, View pane) {
        Animation slide = target.getAnimation();
        if (slide == null || slide instanceof Transition || slide.getStartTime() != Animation.START_ON_FIRST_FRAME
                || slide.computeDurationHint() <= 0) return false;
        if (target.getParent() != pane || target.getLeft() != 0 || target.getTop() != 0
                || target.getWidth() != pane.getWidth() || target.getHeight() != pane.getHeight()) return false;
        int[] xy = new int[2];
        pane.getLocationInWindow(xy);
        Rect bounds = new Rect(from);
        bounds.offsetTo((pane.getWidth() - bounds.width()) / 2, from.top - xy[1]);
        if (!bounds.intersect(0, 0, target.getWidth(), target.getHeight())) return false;
        Transition expand = new Transition(target, pane, slide, bounds, radius, false);
        try {
            if (card != null) {
                detachPreview();
                expand.initialTime = expand.lastTime = previewTime;
                expand.showCard(card);
                card = null;
            }
            target.startAnimation(expand);
            if (origin != null) origin.bind(target, side, gap, radius);
            if (pendingBack != null) expand.reverse(pendingBack);
            // The pane was parked one screen to the right while the fragment loaded.
            // Reveal it only after installing the card mask and replacing the native slide.
            pane.setTranslationX(0f);
            return true;
        } catch (RuntimeException unsupported) {
            expand.restore();
            if (target.getAnimation() == expand) target.startAnimation(slide);
            return false;
        }
    }

    static Transition collapse(View content, View pane, Animation slide, Rect bounds, float radius,
                               View row, int side, int gap) {
        Matrix prior = content.getAnimationMatrix();
        if (prior != null && !prior.isIdentity()) return null;
        Transition motion = new Transition(content, pane, slide, bounds, radius, true);
        try {
            Card source = row == null ? null : Card.capture(row, side, gap);
            if (source != null) motion.showCard(source);
            if (slide != null) pane.startAnimation(motion);
            return motion;
        } catch (RuntimeException ignored) {
            motion.restore();
            if (pane.getAnimation() == motion) pane.startAnimation(slide);
            return null;
        }
    }

    /** Keep the pressed row intact while the area below it opens. The adapter can
     * recycle or reorder the source as soon as WeChat marks the conversation read. */
    static final class Card extends Drawable {
        private final RenderNode row = new RenderNode("WeLiquid-conversation");
        private final RenderNode fill = new RenderNode("WeLiquid-conversation-fill");
        private final int surface;
        private final Rect frame = new Rect();
        private Path previewClip;
        private float previewCorner;
        private float opacity = 1f, zoom = 1f, pageLeft, pageRight;

        // The stopped LauncherUI may have discarded its glass display lists.
        // Use the actual pixels of the pressed row, including its wallpaper tint.
        static Card fromLauncher(Bitmap home, Rect bounds, int width, int height, View window, Card material) {
            Rect pixels = new Rect(Math.round(bounds.left * home.getWidth() / (float) width),
                    Math.round(bounds.top * home.getHeight() / (float) height),
                    Math.round(bounds.right * home.getWidth() / (float) width),
                    Math.round(bounds.bottom * home.getHeight() / (float) height));
            if (!pixels.intersect(0, 0, home.getWidth(), home.getHeight())) return null;
            Card card = material != null ? material : new Card(window);
            card.row.setPosition(0, 0, bounds.width(), bounds.height());
            RecordingCanvas canvas = card.row.beginRecording();
            try { canvas.drawBitmap(home, pixels, new Rect(0, 0, bounds.width(), bounds.height()), null); }
            finally { card.row.endRecording(); }
            return card;
        }

        private Card(View source) {
            int night = source.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
            surface = night == Configuration.UI_MODE_NIGHT_YES ? 0x232426 : 0xffffff;
        }

        private Card(View source, int side, int gap) {
            this(source);
            int width = source.getWidth() - 2 * side, height = source.getHeight() - 2 * gap;
            row.setPosition(0, 0, width, height);
            RecordingCanvas canvas = row.beginRecording(width, height);
            try {
                canvas.translate(-side, -gap);
                source.draw(canvas);
            } finally { row.endRecording(); }
            recordFill(source, side, gap);
        }

        private void recordFill(View source, int side, int gap) {
            int width = source.getWidth() - 2 * side, height = source.getHeight() - 2 * gap;
            // Extend the material without stretching the avatar, unread badge or pinned marker.
            Drawable background = source.getBackground();
            if (background != null && width > 0 && height > 0) {
                int band = Math.max(1, height / 3);
                fill.setPosition(0, 0, width, band);
                RecordingCanvas canvas = fill.beginRecording(width, band);
                try {
                    canvas.translate(-side, -gap - (height - band) * .5f);
                    background.draw(canvas);
                } finally { fill.endRecording(); }
            }
        }

        static Card capture(View source, int side, int gap) {
            if (source.getWidth() <= 2 * side || source.getHeight() <= 2 * gap) return null;
            try { return new Card(source, side, gap); }
            catch (RuntimeException unsupported) { return null; }
        }

        void update(Rect bounds, float left, float width, float time) {
            frame.set(bounds);
            pageLeft = left;
            pageRight = left + width;
            // Keep the row centered and the leading avatar inside the rounded edge.
            zoom = 1f + .10f * Math.min(1f, time / .36f);
            float reveal = Math.max(0f, Math.min(1f, (time - .20f) / .16f));
            opacity = 1f - reveal * reveal * (3f - 2f * reveal);
            fill.setAlpha(opacity);
            float exit = Math.max(0f, Math.min(1f, (time - .17f) / .12f));
            row.setAlpha(1f - exit * exit * (3f - 2f * exit));
            invalidateSelf();
        }

        @Override public void draw(Canvas canvas) {
            if (!canvas.isHardwareAccelerated() || !row.hasDisplayList()) return;
            // Keep a solid surface on both sides until the live page fills the card.
            int save = canvas.save();
            canvas.clipRect(frame);
            if (previewCorner > 0f) {
                if (previewClip == null) previewClip = new Path();
                previewClip.rewind();
                previewClip.addRoundRect(frame.left, frame.top, frame.right, frame.bottom,
                        previewCorner, previewCorner, Path.Direction.CW);
                canvas.clipPath(previewClip);
            }
            if (pageLeft > frame.left || pageRight < frame.right) {
                int sides = canvas.save();
                canvas.clipOutRect(pageLeft, frame.top, pageRight, frame.bottom);
                canvas.drawColor(surface == 0xffffff ? 0xffededed : 0xff111111);
                canvas.restoreToCount(sides);
            }
            if (opacity > 0f) {
                canvas.drawColor(surface | (Math.round(255 * opacity * opacity) << 24));
                if (fill.hasDisplayList()) {
                    int background = canvas.save();
                    canvas.translate(frame.exactCenterX(), frame.top);
                    canvas.scale(frame.width() * zoom / fill.getWidth(), frame.height() / (float) fill.getHeight());
                    canvas.translate(-fill.getWidth() * .5f, 0);
                    canvas.drawRenderNode(fill);
                    canvas.restoreToCount(background);
                }
                float scale = frame.width() * zoom / row.getWidth();
                float lift = Math.max(0f, (frame.height() - row.getHeight() * scale) * .5f);
                canvas.translate(frame.exactCenterX() - row.getWidth() * scale * .5f, frame.top + lift);
                canvas.scale(scale, scale);
                canvas.drawRenderNode(row);
            }
            canvas.restoreToCount(save);
        }

        void release() {
            row.discardDisplayList();
            fill.discardDisplayList();
        }
        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    /** Let the original animation deliver its start/end callbacks (gesture and list locks).
     * Only its output transform is replaced. No layout, bitmap or row reference per frame. */
    static final class Transition extends AnimationSet implements View.OnAttachStateChangeListener,
            ViewTreeObserver.OnPreDrawListener {
        private final View target, pane;
        private final View home, preview;
        private final boolean returning, interactive;
        private final NotificationReturnMotion window;
        private final Transformation windowFrame;
        private final Matrix pageMatrix = new Matrix();
        private boolean restored;
        private int lastOffset = -1;
        private float folderAlpha = -1f;
        private final ViewOutlineProvider saved;
        private final boolean clipped;
        private final Rect savedBounds;
        private final Rect from;
        private final float radius;
        private final long duration, nativeDuration;
        private final ViewTreeObserver tree;
        private long first = -1, entryDelay;
        private long lastFrame = -1, reverseStart = -1, reverseDuration;
        private float initialTime, lastTime, reverseFrom;
        private Runnable closeAfterReverse;
        private boolean closePosted;
        private Runnable restoreShadow;
        private final Rect frame;
        private float corner;
        private Card card;
        private final ViewOutlineProvider mask = new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(frame, corner);
            }
        };

        Transition(View target, View pane, Animation slide, Rect from, float radius, boolean returning) {
            this(target, pane, slide, from, radius, returning, null);
        }

        Transition(View target, View pane, Animation slide, Rect from, float radius, boolean returning,
                   NotificationReturnMotion window) {
            super(false);
            if (slide != null) addAnimation(slide);
            this.window = window;
            windowFrame = window == null ? null : new Transformation();
            this.returning = returning;
            interactive = slide == null && window == null;
            this.target = target;
            this.pane = pane;
            this.from = from;
            this.radius = radius;
            nativeDuration = slide == null ? 0 : slide.computeDurationHint();
            duration = Math.max(1L, Math.round((returning ? CLOSE_MS : OPEN_MS) * ValueAnimator.getDurationScale()));
            // LauncherUI can translate either the home page or its cached image.
            // Scope the compensation to these two siblings of the embedded chat.
            View list = null, snapshot = null;
            if (pane.getParent() instanceof ViewGroup parent) {
                for (int i = 0; i < parent.getChildCount(); i++) {
                    View sibling = parent.getChildAt(i);
                    if (sibling.getId() == HOME_CONTAINER) list = sibling;
                    if (sibling.getId() == HOME_PREVIEW) snapshot = sibling;
                }
            }
            home = list;
            preview = snapshot;
            frame = returning ? new Rect(0, 0, pane.getWidth(), pane.getHeight()) : new Rect(from);
            corner = returning ? 0 : radius;
            saved = pane.getOutlineProvider();
            clipped = pane.getClipToOutline();
            savedBounds = pane.getClipBounds();
            tree = target.getViewTreeObserver();
            tree.addOnPreDrawListener(this);
            target.addOnAttachStateChangeListener(this);
            if (window != null) return;
            pane.setOutlineProvider(mask);
            pane.setClipToOutline(true);
            pane.setClipBounds(frame);
            pinBackground(home);
            pinBackground(preview);
            if (interactive) hideSwipeShadow();
        }

        // SwipeBackLayout draws its edge after the child, using the untransformed drag
        // position. Preserve the drawable's width because the host uses it for settling.
        private void hideSwipeShadow() {
            Object host = target.getParent();
            if (host == null || !host.getClass().getName().equals("com.tencent.mm.ui.widget.SwipeBackLayout")) return;
            try {
                Field field = host.getClass().getDeclaredField("o");
                if (field.getType() != Drawable.class) return;
                field.setAccessible(true);
                Drawable shadow = (Drawable) field.get(host);
                if (shadow == null) return;
                Drawable hiddenShadow = new ColorDrawable(0) {
                    @Override public int getIntrinsicWidth() { return shadow.getIntrinsicWidth(); }
                };
                field.set(host, hiddenShadow);
                restoreShadow = () -> {
                    try {
                        if (field.get(host) == hiddenShadow) field.set(host, shadow);
                    } catch (ReflectiveOperationException | RuntimeException ignored) { }
                };
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }

        void startWindow(Card source, float startTime) {
            initialTime = lastTime = startTime;
            if (source != null) showCard(source);
            onPreDraw();
        }

        void showCard(Card source) {
            setCard(source);
            if (!returning) render(EASE_IN_OUT.getInterpolation(initialTime), pageMatrix);
        }

        private void setCard(Card source) {
            removeCard();
            card = source;
            card.setBounds(0, 0, target.getWidth(), target.getHeight());
        }

        private void removeCard() {
            if (card == null) return;
            if (card.getCallback() != null) pane.getOverlay().remove(card);
            card.release();
            card = null;
        }

        boolean reverse(Runnable close) {
            if (returning || restored || (window == null && target.getAnimation() != this) || !pane.isShown()) return false;
            if (closeAfterReverse != null) return true;
            if (window != null) {
                Card destination = window.returnCard();
                if (destination != null) setCard(destination);
            }
            // Use the last drawn frame, even if input arrived during a long UI-thread stall.
            reverseFrom = EASE_IN_OUT.getInterpolation(lastTime);
            reverseDuration = Math.max(1L, Math.round(duration * .5f * lastTime));
            closeAfterReverse = close;
            target.invalidate();
            return true;
        }

        private boolean drawReverse(long now, Transformation out) {
            if (closePosted) {
                out.clear();
                out.setAlpha(0f);
                return true;
            }
            // Count the first refresh after Back instead of repeating the last open frame.
            if (reverseStart < 0) reverseStart = lastFrame < 0 ? now : Math.max(lastFrame, now - 16L);
            float fraction = Math.min(1f, Math.max(0f, (now - reverseStart) / (float) reverseDuration));
            // Finish WeChat's entry callbacks in order so the home list and gestures unlock.
            // The visual transform travels backwards independently of this native clock.
            float nativeTime = (lastTime - initialTime + (1f - lastTime) * fraction) / (1f - initialTime);
            if (window == null) super.getTransformation(first + (fraction >= 1f ? nativeDuration : (long) (nativeTime * nativeDuration)), out);
            out.clear();
            float remaining = 1f - fraction;
            render(reverseFrom * remaining * remaining, out.getMatrix());
            if (fraction < 1f) return true;
            if (window != null) return false;
            // Keep the last frame clipped until the host has hidden the embedded fragment.
            // Never run fragment transactions inside dispatchDraw.
            closePosted = true;
            pane.post(() -> {
                if (restored) return;
                try {
                    if (target.getParent() == pane && pane.isShown() && target.getAnimation() == this) {
                        closeAfterReverse.run();
                    }
                } finally {
                    if (target.getAnimation() == this) target.clearAnimation();
                    restore();
                }
            });
            return true;
        }

        @Override public boolean getTransformation(long now, Transformation out) {
            if (first < 0) first = now;
            if (!restored && closeAfterReverse != null) return drawReverse(now, out);
            long elapsed = Math.max(0L, now - first);
            // Loading can stall more than one frame. Smooth isolated stalls without
            // slowing normal refresh intervals or extending the gesture lock indefinitely.
            if (!returning && lastFrame >= 0 && now - lastFrame > 32L && elapsed < duration) {
                entryDelay = Math.min(120L, entryDelay + now - lastFrame - 24L);
            }
            float time = initialTime + (elapsed - entryDelay) / (float) duration;
            // Keep WeChat's listener callbacks in sync without modifying its cached slide.
            float nativeTime = (time - initialTime) / (1f - initialTime);
            boolean more = window != null ? time < 1f : super.getTransformation(first + (time >= 1f ? nativeDuration
                    : (long) (nativeTime * nativeDuration)), out);
            out.clear();
            if (!more || time >= 1f) {
                // The native end callback hides the pane. Never expose a full-size final frame.
                if (returning) out.setAlpha(0f);
                restore();
                return more;
            }
            if (!restored) {
                // One symmetric clock for the mask, page, corners and card contents.
                float progress = EASE_IN_OUT.getInterpolation(time);
                lastTime = time;
                lastFrame = now;
                if (returning) shrink(progress, 0);
                else render(progress, out.getMatrix());
            }
            return true;
        }

        void fadeFolderOnSwipe() {
            folderAlpha = pane.getAlpha();
        }

        boolean followSwipe() {
            if (restored) return false;
            int offset = target.getLeft();
            pinBackground(home);
            pinBackground(preview);
            if (offset <= 0 || !target.isShown() || !pane.isShown() || target.getWidth() <= 0) {
                restore();
                return false;
            }
            if (offset != lastOffset) {
                lastOffset = offset;
                float progress = EASE_IN_OUT.getInterpolation(Math.min(1f, offset / (float) target.getWidth()));
                shrink(progress, offset);
                if (folderAlpha >= 0) pane.setAlpha(folderAlpha * NotificationReturnMotion.folderOpacity(1f - progress));
            }
            return true;
        }

        private void pinBackground(View view) {
            if (view != null && view.getParent() == pane.getParent() && view.getTranslationX() < 0f) {
                view.setTranslationX(0f);
            }
        }

        private void shrink(float progress, int offset) {
            // Keep the host's drag distance and velocity intact. Cancel only the drawn X offset.
            render(1f - progress, pageMatrix);
            pageMatrix.postTranslate(-offset, 0f);
            target.setAnimationMatrix(pageMatrix);
        }

        private void render(float time, Matrix matrix) {
            // The content can still have the IME's reduced height on the first frame after resume.
            int w = pane.getWidth(), h = pane.getHeight();
            frameAt(frame, from, w, h, time);
            corner = cornerAt(radius, w, time);
            // Constrain the entire pane, including the live page behind its overlay.
            if (window == null) {
                pane.setClipBounds(frame);
                pane.invalidateOutline();
            }
            // Scale the real conversation inside the expanding card. Once they meet,
            // the same transform carries both all the way to the window edges.
            transformPage(matrix, frame, w, h, time, time < .60f ? card : null);
            if (window != null) window.clipWindow(frame, corner);
            if (card != null) {
                if (window != null) card.previewCorner = corner;
                // The fully covered row is still needed for interrupting Back, but
                // does not need to participate in the rest of the page's draws.
                if (time >= .60f) {
                    if (card.getCallback() != null) pane.getOverlay().remove(card);
                } else {
                    if (card.getCallback() == null) pane.getOverlay().add(card);
                }
            }
        }

        void restore() {
            if (restored) return;
            restored = true;
            if (folderAlpha >= 0) pane.setAlpha(folderAlpha);
            if (returning || window != null) target.setAnimationMatrix(null);
            if (restoreShadow != null) restoreShadow.run();
            removeCard();
            if (tree.isAlive()) tree.removeOnPreDrawListener(this);
            target.removeOnAttachStateChangeListener(this);
            if (pane.getOutlineProvider() == mask) {
                pane.setClipBounds(savedBounds);
                pane.setOutlineProvider(saved);
                pane.setClipToOutline(clipped);
            }
        }

        @Override public boolean onPreDraw() {
            // View.clearAnimation() and replacement can detach without calling cancel().
            if (window != null) {
                long now = android.view.animation.AnimationUtils.currentAnimationTimeMillis();
                if (restored || !target.isShown() || !getTransformation(now, windowFrame)) {
                    window.run();
                } else {
                    if (!returning) target.setAnimationMatrix(windowFrame.getMatrix());
                    pane.postInvalidateOnAnimation();
                }
            } else if (interactive) followSwipe();
            else if ((returning ? pane : target).getAnimation() != this || !target.isShown()) restore();
            else {
                pinBackground(home);
                pinBackground(preview);
            }
            return true;
        }

        @Override public void cancel() { restore(); super.cancel(); }
        @Override public void onViewDetachedFromWindow(View view) { restore(); }
        @Override public void onViewAttachedToWindow(View view) { }
    }
}
