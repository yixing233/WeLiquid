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
    private static volatile boolean enabled;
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

    static void init() {
        refresh();
        XposedBridge.hookAllMethods(Activity.class, "dispatchTouchEvent", gesture);
    }

    static void refresh() { enabled = WexStore.INSTANCE.getBool("chat_swipe_quote", false); }
    static void unbind(View view) {
        if (gesture.row.get() == view) {
            gesture.target.clear();
            gesture.resetVisual();
        }
    }

    private View hit(View v, int px, int py, int depth, View bound) {
        if (depth > 55 || v.getVisibility() != View.VISIBLE || v.getAlpha() == 0
                || v.getId() == 0x7f090f43 || !v.getGlobalVisibleRect(bounds) || !bounds.contains(px, py)) return null;
        if (bound == null && ChatMessageDirection.bound(v)) bound = v;
        if (v instanceof ViewGroup group) {
            for (int i = group.getChildCount()-1; i >= 0; i--) {
                View child = hit(group.getChildAt(i), px, py, depth+1, bound);
                if (child != null) return child;
            }
        }
        if (bound == null || v == bound || !v.isLongClickable() || !v.isEnabled()) return null;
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
            View found = hit(root, (int)x, (int)y, 0, null);
            if (found == null) return;
            slop = ViewConfiguration.get(activity).getScaledTouchSlop();
            target = new WeakReference<>(found);
            return;
        }
        if (e.getDownTime() != down) return;
        View v = target.get();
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
        releaseClips(view, host);
        moving = view;
        baseX = view.getTranslationX();
        View avatar = host == null ? null : host.findViewById(0x7f090f43);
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
        settle.setDuration(155L);
        settle.setInterpolator(new DecelerateInterpolator(1.7f));
        settle.addUpdateListener(a -> updateVisual((float) a.getAnimatedValue()));
        settle.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (settle != animation) return;
                settle = null;
                View host = row.get();
                resetVisual();
                if (quote == null || !enabled || !quote.isShown() || !quote.isAttachedToWindow()
                        || !isInside(quote, host) || !ChatMessageDirection.bound(host)) return;
                opening = true;
                try { quote.performLongClick(); } finally { opening = false; }
            }
        });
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
        content.post(() -> {
            if (!enabled || !popup.isShowing() || popup.getContentView() != content) return;
            View label = quote(body);
            for (View v = label; v != null && v != body; v = v.getParent() instanceof View p ? p : null) {
                if (v.isClickable() && v.isEnabled()) { v.performClick(); return; }
            }
        });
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
