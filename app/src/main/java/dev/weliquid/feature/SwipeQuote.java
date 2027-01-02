package dev.weliquid.feature;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.Rect;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.animation.DecelerateInterpolator;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.PopupWindow;
import android.widget.TextView;
import java.lang.ref.WeakReference;
import dev.weliquid.WexStore;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/** Invoke the host's own quote action, never synthesize a sent message. */
final class SwipeQuote extends XC_MethodHook {
    private static final int AVATAR_SLOT = 0x7f090f43;
    private static final int QUOTE_CONTENT = 0x7f09551b;
    private static volatile boolean enabled;
    private static volatile boolean suppressMessageLayout;
    private static final SwipeQuote gesture = new SwipeQuote();
    private WeakReference<View> target = new WeakReference<>(null);
    private WeakReference<View> row = new WeakReference<>(null);
    private final Rect bounds = new Rect();
    private float x, y, density;
    private int slop;
    private boolean dragging, opening;
    private long down;
    private static final float TRIGGER_DP = 48f;
    private View moving, movingAvatar, indicatorHost;
    private float baseX, avatarBaseX, offset;
    private Arrow indicator;
    private ValueAnimator settle;
    private boolean armed, ticked;
    private View quoteRoot;
    private final Rect launch = new Rect();
    private static int sequence;
    private static Transfer transfer;

    static void init() {
        refresh();
        XposedBridge.hookAllMethods(Activity.class, "dispatchTouchEvent", gesture);
    }

    static void refresh() { enabled = WexStore.INSTANCE.getBool("chat_swipe_quote", false); }
    /** Freeze row decoration while the quote gesture/transfer is painting its own overlay. */
    static boolean suppressMessageLayout() { return suppressMessageLayout; }
    static void unbind(View view) {
        if (gesture.row.get() == view) {
            gesture.target.clear();
            gesture.resetVisual();
        }
    }

    private View hit(View v, int px, int py, int depth, View bound) {
        if (depth > 55 || v.getVisibility() != View.VISIBLE || v.getAlpha() == 0
                || v.getId() == AVATAR_SLOT || !v.getGlobalVisibleRect(bounds) || !bounds.contains(px, py)) return null;
        if (v instanceof ViewGroup group) {
            for (int i = group.getChildCount()-1; i >= 0; i--) {
                View child = hit(group.getChildAt(i), px, py, depth+1, bound);
                if (child != null) return child;
            }
        }
        if (v == bound || !v.isLongClickable() || !v.isEnabled()) return null;
        row = new WeakReference<>(bound);
        return v;
    }

    private static boolean isInside(View child, View ancestor) {
        for (View v = child; v != null; v = v.getParent() instanceof View p ? p : null)
            if (v == ancestor) return true;
        return false;
    }

    @Override protected void beforeHookedMethod(MethodHookParam p) {
        if (!(p.args[0] instanceof MotionEvent e)) return;
        if (!enabled) {
            if (moving != null) resetVisual();
            if (dragging && e.getActionMasked() != MotionEvent.ACTION_DOWN) p.setResult(true);
            else dragging = false;
            target.clear();
            return;
        }
        Activity activity = (Activity)p.thisObject;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            resetVisual();
            dragging = false;
            target.clear(); row.clear();
            View root = activity.getWindow().peekDecorView();
            if (root == null || !root.hasWindowFocus()) return;
            density = root.getResources().getDisplayMetrics().density;
            x = e.getX(); y = e.getY(); down = e.getDownTime();
            if (x < 22*density || x > root.getWidth()-22*density) return;
            ViewGroup list = ChatAvatarGrouping.listAt(root, (int)x, (int)y, bounds);
            if (list == null || ChatMediaOverlay.covers(list, (int)x, (int)y, bounds)) return;
            View found = null;
            for (int i = list.getChildCount() - 1; i >= 0; i--) {
                View child = list.getChildAt(i);
                if (!ChatMessageDirection.bound(child)) continue;
                found = hit(child, (int)x, (int)y, 0, child);
                if (found != null) break;
            }
            if (found == null) return;
            sequence++;
            if (transfer != null) transfer.animation.cancel();
            slop = ViewConfiguration.get(activity).getScaledTouchSlop();
            target = new WeakReference<>(found);
            return;
        }
        if (e.getDownTime() != down) return;
        View v = target.get();
        if (v != null && (v.getRootView() != activity.getWindow().peekDecorView() || !v.hasWindowFocus()
                || (!dragging && action == MotionEvent.ACTION_UP))) {
            target.clear();
            dragging = false;
            resetVisual();
            return;
        }
        if (dragging) p.setResult(true);
        if (action == MotionEvent.ACTION_CANCEL || e.getPointerCount() != 1 || v == null
                || !v.isShown() || !v.isAttachedToWindow() || !isInside(v, row.get())) {
            if (dragging) finishVisual(null);
            if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) dragging = false;
            target.clear(); return;
        }
        float dx = x-e.getX(), dy = Math.abs(y-e.getY());
        if (!dragging) {
            if (dy > slop || dx < -slop || e.getEventTime()-down >= ViewConfiguration.getLongPressTimeout()) {
                target.clear(); return;
            }
            if (action != MotionEvent.ACTION_MOVE || dx <= slop || dx < 2*dy) return;
            View host = row.get();
            if (host == null || !(host.getParent() instanceof View list) || ChatMediaOverlay.covers(list, (int)x, (int)y, bounds)) {
                target.clear();
                return;
            }
            dragging = true;
            p.setResult(true);
            MotionEvent cancel = MotionEvent.obtain(e);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            try { activity.getWindow().superDispatchTouchEvent(cancel); } finally { cancel.recycle(); }
            if (target.get() == v) startVisual(v, row.get());
        }
        if (action == MotionEvent.ACTION_MOVE && moving != null) {
            armed = dx >= TRIGGER_DP*density && dx >= 2*dy;
            if (armed && !ticked) {
                ticked = true;
                v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            }
            float travel = Math.max(0f, dx - slop * .45f);
            float limit = TRIGGER_DP * density;
            float excess = Math.max(0f, travel - limit);
            updateVisual(Math.min(travel, limit) + 32f*density * excess / (excess + 70f*density));
        } else if (action == MotionEvent.ACTION_UP) {
            dragging = false;
            target.clear();
            boolean quote = dx >= TRIGGER_DP*density && dx >= 2*dy && moving == v;
            finishVisual(quote ? v : null);
        }
    }

    private record Clip(ViewGroup parent, boolean children, boolean padding, boolean outline) {}
    private final java.util.ArrayList<Clip> clips = new java.util.ArrayList<>();

    // Only relax wrappers inside this message. Keep the list viewport and bubble shape intact.
    private void releaseClips(View child, View host) {
        if (host == null || !isInside(child, host)) return;
        while (child != host && child.getParent() instanceof ViewGroup parent) {
            boolean children = parent.getClipChildren(), padding = parent.getClipToPadding();
            boolean outline = parent.getClipToOutline();
            if (children || padding || outline) {
                clips.add(new Clip(parent, children, padding, outline));
                if (children) parent.setClipChildren(false);
                if (padding) parent.setClipToPadding(false);
                if (outline) parent.setClipToOutline(false);
            }
            child = parent;
        }
    }

    private void startVisual(View view, View host) {
        suppressMessageLayout = true;
        releaseClips(view, host);
        moving = view;
        baseX = view.getTranslationX();
        View avatar = host == null ? null : host.findViewById(AVATAR_SLOT);
        if (avatar != null && avatar.isShown() && !isInside(avatar, view) && !isInside(view, avatar)) {
            releaseClips(avatar, host);
            movingAvatar = avatar;
            avatarBaseX = avatar.getTranslationX();
        }
        indicatorHost = host;
        if (host == null || host.getWidth() == 0) return;
        int[] location = new int[2];
        view.getLocationInWindow(location);
        float right = location[0] + view.getWidth();
        float center = location[1] + view.getHeight() / 2f;
        host.getLocationInWindow(location);
        indicator = new Arrow(density, SettingsTheme.isDark(host.getContext()));
        float cx = Math.max(16f*density, Math.min(host.getWidth() - 16f*density, right - location[0] - 18f*density));
        float cy = Math.max(14f*density, Math.min(host.getHeight() - 14f*density, center - location[1]));
        indicator.setBounds(Math.round(cx - 14f*density), Math.round(cy - 14f*density),
                Math.round(cx + 14f*density), Math.round(cy + 14f*density));
        host.getOverlay().add(indicator);
    }

    private void updateVisual(float distance) {
        if (moving == null) return;
        offset = distance;
        moving.setTranslationX(baseX - distance);
        if (movingAvatar != null) movingAvatar.setTranslationX(avatarBaseX - distance);
        if (indicator != null) {
            indicator.accent = armed;
            indicator.setAlpha(Math.round(255f * Math.max(0f, Math.min(1f, (distance / density - 20f) / 26f))));
        }
    }

    private void finishVisual(View quote) {
        if (moving == null || settle != null) return;
        settle = ValueAnimator.ofFloat(offset, 0f);
        settle.setDuration(quote == null ? 155L : 185L);
        settle.setInterpolator(new DecelerateInterpolator(1.45f));
        View host = row.get();
        if (quote != null) quote.getGlobalVisibleRect(launch);
        settle.addUpdateListener(a -> updateVisual((float) a.getAnimatedValue()));
        settle.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (settle == animation) { settle = null; resetVisual(); }
            }
        });
        // Overlap native quote creation with the rebound; a recycled row must
        // never dispatch its successor's action.
        ValueAnimator rebound = settle;
        if (quote != null) {
            Runnable invoke = () -> {
                if (settle != rebound || !enabled || !quote.isShown() || !quote.isAttachedToWindow()
                        || !quote.hasWindowFocus() || !isInside(quote, host) || !ChatMessageDirection.bound(host)
                        || !(host.getParent() instanceof View list) || ChatMediaOverlay.covers(list, (int)x, (int)y, bounds)) return;
                quoteRoot = quote.getRootView();
                opening = true;
                try { quote.performLongClick(); } finally { opening = false; quoteRoot = null; }
            };
            if (ValueAnimator.areAnimatorsEnabled()) {
                rebound.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    private boolean invoked;
                    @Override public void onAnimationUpdate(ValueAnimator animator) {
                        if (invoked || animator.getAnimatedFraction() < .52f) return;
                        invoked = true;
                        invoke.run();
                    }
                });
            } else invoke.run();
        }
        if (settle != rebound) return;
        settle.start();
    }

    private void resetVisual() {
        ValueAnimator old = settle;
        settle = null;
        if (old != null) old.cancel();
        if (moving != null) moving.setTranslationX(baseX);
        if (indicator != null) indicatorHost.getOverlay().remove(indicator);
        moving = null;
        if (movingAvatar != null) movingAvatar.setTranslationX(avatarBaseX);
        movingAvatar = null;
        for (Clip clip : clips) {
            if (clip.children) clip.parent.setClipChildren(true);
            if (clip.padding) clip.parent.setClipToPadding(true);
            if (clip.outline) clip.parent.setClipToOutline(true);
        }
        clips.clear();
        indicator = null;
        indicatorHost = null;
        offset = 0f;
        armed = ticked = false;
        suppressMessageLayout = false;
    }

    private static final class Arrow extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final float density;
        private final boolean dark;
        private int alpha;
        boolean accent;

        Arrow(float density, boolean dark) {
            this.density = density;
            this.dark = dark;
            path.moveTo(-2, -5);
            path.lineTo(-7, 0);
            path.lineTo(-2, 5);
            path.moveTo(-7, 0);
            path.lineTo(1, 0);
            path.quadTo(7, 0, 7, 6);
        }

        @Override public void draw(Canvas canvas) {
            int save = canvas.save();
            canvas.translate(getBounds().exactCenterX(), getBounds().exactCenterY());
            canvas.scale(density, density);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(accent ? 0xff07a861 : dark ? 0xff343836 : 0xfff2f5f3);
            paint.setAlpha(alpha * 9 / 10);
            canvas.drawCircle(0, 0, 13, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.8f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(accent || dark ? 0xffffffff : 0xff35413b);
            paint.setAlpha(alpha);
            canvas.drawPath(path, paint);
            canvas.restoreToCount(save);
        }

        @Override public void setAlpha(int value) { alpha = value; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    // Only accept the popup created synchronously by our own long click.
    static void onMenu(PopupWindow popup) {
        if (!gesture.opening || !popup.isShowing()) return;
        View content = popup.getContentView();
        View body = MessageMenuCard.findBody(content);
        if (body == null) return;
        gesture.opening = false;
        View root = gesture.quoteRoot;
        Rect from = new Rect(gesture.launch);
        int request = sequence;
        View action = quote(body);
        while (action != null && action != body && (!action.isClickable() || !action.isEnabled())) {
            action = action.getParent() instanceof View parent ? parent : null;
        }
        if (action == null || action == body) return;
        View button = action;
        // Only mask the popup created by this swipe once its native action exists.
        View window = content.getRootView();
        if (window == root) return;
        float alpha = window.getAlpha();
        window.setAlpha(0f);
        class Restore implements View.OnAttachStateChangeListener, Runnable {
            @Override public void onViewAttachedToWindow(View v) {}
            @Override public void onViewDetachedFromWindow(View v) { run(); }
            @Override public void run() {
                window.removeOnAttachStateChangeListener(this);
                window.removeCallbacks(this);
                if (window.getAlpha() == 0f) window.setAlpha(alpha);
            }
        }
        Restore restore = new Restore();
        window.addOnAttachStateChangeListener(restore);
        window.postDelayed(restore, 450);
        content.post(() -> {
            if (!enabled || sequence != request || root == null || !root.isAttachedToWindow() || ChatMediaOverlay.visible(root)
                    || !popup.isShowing() || popup.getContentView() != content
                    || !isInside(button, content) || !button.isEnabled()) {
                restore.run();
                return;
            }
            boolean animate = !from.isEmpty() && ValueAnimator.areAnimatorsEnabled();
            FloatingChatFooterFeature.beforeQuote(root);
            if (button.performClick()) {
                if (animate) awaitQuote(root, from, request);
            } else {
                restore.run();
            }
        });
    }

    private static void awaitQuote(View root, Rect from, int request) {
        // Measure the native row before its first draw, not on the following frame.
        var observer = root.getViewTreeObserver();
        if (!observer.isAlive()) return;
        class Await implements android.view.ViewTreeObserver.OnPreDrawListener, Runnable {
            @Override public void run() {
                stopWatching();
            }
            private void stopWatching() {
                if (observer.isAlive()) observer.removeOnPreDrawListener(this);
                root.removeCallbacks(this);
            }
            @Override public boolean onPreDraw() {
                if (!enabled || request != sequence || !root.isAttachedToWindow() || ChatMediaOverlay.visible(root)) { run(); return true; }
                View row = ChatFooterOverlay.quote(root);
                View content = row == null ? null : row.findViewById(QUOTE_CONTENT);
                if (content == null || content.getWidth() <= 0 || content.getHeight() <= 0 || !content.isShown()) return true;
                if (content.getAnimation() != null || row.getAnimation() != null) return true;
                if (transfer != null) transfer.animation.cancel();
                stopWatching();
                transfer = new Transfer(root, content, from);
                transfer.start();
                return true;
            }
        }
        Await await = new Await();
        observer.addOnPreDrawListener(await);
        root.postDelayed(await, 450);
        root.invalidate();
    }

    // Draw the complete native quote, including media thumbnails, so the footer cannot
    // clip its travel. Recompute the landing point while the IME moves the footer.
    private static final class Transfer extends Drawable {
        final ValueAnimator animation = ValueAnimator.ofFloat(0f, 1f);
        final View root;
        final View content;
        final Rect from;
        final int[] pos = new int[2];
        // Hide the native quote content during flight. Layout, hit testing and
        // accessibility remain native. Clearing this animation restores it in one frame.
        final android.view.animation.AlphaAnimation textMask = new android.view.animation.AlphaAnimation(0f, 0f);
        float progress;
        Transfer(View root, View content, Rect from) {
            this.root = root;
            this.content = content;
            this.from = from;
        }
        void start() {
            setBounds(0, 0, root.getWidth(), root.getHeight());
            textMask.setDuration(320L);
            textMask.setFillAfter(true);
            content.startAnimation(textMask);
            root.getOverlay().add(this);
            animation.setDuration(320);
            animation.setInterpolator(new android.view.animation.PathInterpolator(.32f, .04f, .25f, 1f));
            animation.addUpdateListener(a -> {
                if (content.getAnimation() != textMask || !content.isShown() || content.getRootView() != root || !root.isAttachedToWindow()) {
                    a.cancel(); return;
                }
                progress = (float)a.getAnimatedValue();
                invalidateSelf();
            });
            animation.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator a) {
                    if (content.getAnimation() == textMask) content.clearAnimation();
                    root.getOverlay().remove(Transfer.this);
                    if (transfer == Transfer.this) transfer = null;
                }
            });
            animation.start();
        }
        @Override public void draw(Canvas c) {
            if (content.getWidth() <= 0 || content.getHeight() <= 0) return;
            root.getLocationInWindow(pos);
            int rx = pos[0], ry = pos[1];
            content.getLocationInWindow(pos);
            float x = pos[0] - rx, y = pos[1] - ry;
            float t = Math.max(0f, 1f - progress / .96f);
            float width = content.getWidth(), height = content.getHeight();
            float startX = Math.max(0f, Math.min(root.getWidth() - width, from.exactCenterX() - width / 2));
            float startY = from.exactCenterY() - height / 2f;
            int save = c.save();
            c.translate(x + (startX - x) * t, y + (startY - y) * t);
            c.scale(1f - .18f*t, 1f - .18f*t, width / 2, height / 2f);
            c.saveLayerAlpha(0, 0, width, height, Math.round(255 * (1f - .65f * t)));
            content.draw(c);
            c.restoreToCount(save);
        }
        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    private static View quote(View v) {
        if (v.getVisibility() != View.VISIBLE) return null;
        if (v instanceof TextView t) {
            String text = t.getText().toString().trim();
            if (text.equals("引用") || text.equalsIgnoreCase("Quote") || text.equalsIgnoreCase("Reply")) return v;
        }
        if (v instanceof ViewGroup group) for (int i = 0; i < group.getChildCount(); i++) {
            View found = quote(group.getChildAt(i));
            if (found != null) return found;
        }
        return null;
    }
}
