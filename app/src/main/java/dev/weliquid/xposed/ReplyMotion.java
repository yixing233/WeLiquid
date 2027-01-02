package dev.weliquid.xposed;

import android.animation.ValueAnimator;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;

/** Native RemoteInput adaptation of Xinhuaaa/shadereply BannerReplyMotion and
 * ReplyReveal @270a570, GPL-3.0. Keep the original IME, action and hit targets. */
final class ReplyMotion implements View.OnAttachStateChangeListener {
    private final java.util.Map<View, Drawable> covers = new java.util.IdentityHashMap<>();
    private final java.util.Map<View, Float> actions = new java.util.IdentityHashMap<>();
    // Resolve the SystemUI expand/collapse pill in the row's current configuration.
    static final int SURFACE = 0x14000000;
    private static int pillColorId;
    static int surface(View card) {
        var resources = card.getResources();
        if (pillColorId == 0) pillColorId = resources.getIdentifier(
                "notification_expand_button_pill_color", "color", "com.android.systemui");
        if (pillColorId != 0) {
            try { return resources.getColor(pillColorId, card.getContext().getTheme()); }
            catch (android.content.res.Resources.NotFoundException ignored) { }
        }
        return (resources.getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES ? 0x14ffffff : SURFACE;
    }
    private final int surface;
    private final Drawable pill;
    private final float originalY;
    private float appliedY;

    // Inset only the paint, not the native touch area or multi-line text layout.
    static final class Capsule extends Drawable {
        final int color;
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int alpha = 255;
        static float radius(float width, float height) {
            return Math.max(0f, Math.min(width, height) * .5f);
        }
        static Capsule button(float density, int color, float textWidth, int lineHeight) {
            int width = Math.max(Math.round(60 * density), Math.round(textWidth + 28 * density));
            int height = Math.max(Math.round(28 * density), lineHeight + Math.round(9 * density));
            return new Capsule(density, 0, 0, color, width, height);
        }
        int dx, dy;
        private final int maxX, maxY, minWidth, minHeight;
        Capsule(float density, int horizontal, int vertical, int color) {
            this(density, horizontal, vertical, color, 0, 0);
        }
        private Capsule(float density, int horizontal, int vertical, int color, int width, int height) {
            maxX = width > 0 ? Integer.MAX_VALUE : Math.round(horizontal * density);
            maxY = height > 0 ? Integer.MAX_VALUE : Math.round(vertical * density);
            minWidth = width;
            minHeight = height;
            this.color = color;
            fill.setColor(color);
        }
        @Override protected void onBoundsChange(Rect bounds) {
            // Compact templates can shrink after binding. Keep the animation origin in sync.
            dx = Math.min(maxX, Math.max(0, (bounds.width() - minWidth) / 2));
            dy = Math.min(maxY, Math.max(0, (bounds.height() - minHeight) / 2));
        }
        private float corner(Rect bounds) {
            return radius(bounds.width() - 2 * dx, bounds.height() - 2 * dy);
        }
        @Override public void draw(Canvas canvas) {
            Rect b = getBounds();
            float r = corner(b);
            canvas.drawRoundRect(b.left + dx, b.top + dy, b.right - dx, b.bottom - dy, r, r, fill);
        }
        @Override public void getOutline(Outline outline) {
            Rect b = getBounds();
            outline.setRoundRect(b.left + dx, b.top + dy, b.right - dx, b.bottom - dy, corner(b));
            outline.setAlpha(fill.getAlpha() / 255f);
        }
        @Override public int getAlpha() { return alpha; }
        @Override public void setAlpha(int value) {
            if (alpha == value) return;
            alpha = value;
            fill.setAlpha((Color.alpha(color) * value + 127) / 255);
            invalidateSelf();
        }
        @Override public void setColorFilter(ColorFilter filter) {
            fill.setColorFilter(filter);
            invalidateSelf();
        }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
    private View owner;
    private boolean awaitingLayout;
    private BannerReplyMotion reveal;
    private final android.view.ViewTreeObserver.OnPreDrawListener clean = () -> {
        if (!this.restored) {
            if (!validOwner() || lostEditor()) { restore(); return true; }
            clearFrames();
            startWhenReady();
            if (this.reveal != null && this.motion.isRunning()) this.reveal.render(this.progress);
        }
        return true;
    };
    private android.view.ViewTreeObserver observer;
    private final View host, panel;
    private final EditText text;
    private final ImageButton send;
    private final Drawable original;
    private final android.content.res.ColorStateList originalHint, replyHint;
    private final float density;
    private final int left, top, right, bottom;
    private final ValueAnimator motion = ValueAnimator.ofFloat(0f, 1f);
    private final Plane plane;
    private boolean restored, blur;
    private float progress;

    ReplyMotion(View host, View panel, EditText text, ImageButton send, int surface, Integer messageColor) {
        this.host = host; this.panel = panel; this.text = text; this.send = send;
        original = send.getDrawable();
        originalHint = text.getHintTextColors();
        replyHint = messageColor == null ? null : android.content.res.ColorStateList.valueOf(messageColor);
        density = host.getResources().getDisplayMetrics().density;
        this.surface = surface;
        plane = new Plane(density, surface, text.getCurrentTextColor());
        originalY = appliedY = host.getTranslationY();
        pill = new Capsule(density, 0, 7, surface);
        left = text.getPaddingLeft(); top = text.getPaddingTop();
        right = text.getPaddingRight(); bottom = text.getPaddingBottom();
    }

    // HyperOS can reapply the native focus frame during layout. Only remove
    // backgrounds on the RemoteInput path; never touch the notification surface.
    private void hideActions(View view) {
        if (view == host || view.getVisibility() != View.VISIBLE) return;
        if (ShadeGestures.isReply(view)) {
            actions.put(view, view.getAlpha());
            view.setAlpha(0f);
        } else if (view instanceof android.view.ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) hideActions(group.getChildAt(i));
        }
    }

    private boolean lostEditor() {
        // HyperOS can hide an old heads-up template without detaching it.
        // Release its action alpha before the next template is drawn.
        return !awaitingLayout && (!host.isShown() || !panel.isShown() || !text.hasFocus());
    }

    private void startWhenReady() {
        if (!awaitingLayout || !panel.isShown() || !text.hasFocus() || panel.getWidth() <= 0
                || panel.getHeight() <= 0 || panel.isLayoutRequested()) return;
        awaitingLayout = false;
        hideActions(owner);
        if (ValueAnimator.areAnimatorsEnabled()) motion.start();
    }

    private boolean validOwner() {
        return host.isAttachedToWindow() && !host.isTemporarilyDetached() && inside(host, owner)
                && inside(text, panel) && inside(panel, host) && inside(send, host);
    }

    private void clearFrames() {
        if (!inside(text, host) || !inside(panel, host)) return;
        for (View v = text; v != null; v = v.getParent() instanceof View parent ? parent : null) {
            // RemoteInputView already owns the capsule. Applying the same drawable to
            // RemoteEditText created a second visible capsule around the field.
            Drawable desired = v == panel ? pill : null;
            if (v.getBackground() != desired) {
                if (!covers.containsKey(v)) covers.put(v, v.getBackground());
                v.setBackground(desired);
            }
            if (v == host) break;
        }
        if (send.getBackground() != null) {
            covers.putIfAbsent(send, send.getBackground());
            send.setBackground(null);
        }
    }

    void start(View card, BannerReplyMotion.ButtonFrame origin, boolean banner, boolean blurEnabled) {
        owner = card;
        if (!validOwner()) return;
        host.addOnAttachStateChangeListener(this);
        if (replyHint != null && !banner) text.setHintTextColor(replyHint);
        // The shade template clips the last ~11dp of the 48dp RemoteInput
        // row. Keep both 34dp field and 36dp send circle inside its viewport.
        if (!banner) {
            appliedY = originalY - Math.round(6*density);
            host.setTranslationY(appliedY);
        }
        clearFrames();
        awaitingLayout = true;
        observer = host.getViewTreeObserver();
        observer.addOnPreDrawListener(clean);
        int inset = Math.round(10*density);
        text.setPadding(inset, top, inset, bottom);
        send.setImageDrawable(plane);
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        blur = blurEnabled && text.isHardwareAccelerated();
        motion.setDuration(BannerReplyMotion.OPEN_DURATION_MS);
        motion.setInterpolator(null);
        motion.addUpdateListener(a -> {
            float fraction = progress = (float)a.getAnimatedValue();
            if (reveal == null && panel.getWidth() > 0 && panel.getHeight() > 0) {
                BannerReplyMotion.ButtonFrame from = origin;
                if (from == null) {
                    int[] pos = new int[2], base = new int[2];
                    panel.getLocationInWindow(pos); card.getLocationInWindow(base);
                    int x = pos[0]-base[0], y = pos[1]-base[1];
                    int h = Math.min(panel.getHeight(), Math.round(30*density));
                    from = new BannerReplyMotion.ButtonFrame(new Rect(x, y, x+Math.round(64*density), y+h),
                            surface, null, 0f);
                }
                reveal = new BannerReplyMotion(card, from, panel, text, send);
            }
            if (reveal != null) {
                if (fraction >= 1) reveal.finish(); else host.invalidate();
            }
            if (blur) {
                float r = Math.max(0, 1-fraction)*3*density;
                text.setRenderEffect(r < .5f ? null : RenderEffect.createBlurEffect(r,r,Shader.TileMode.CLAMP));
            }
        });
    }

    private static boolean inside(View v, View parent) {
        while (v != null && v != parent) v = v.getParent() instanceof View p ? p : null;
        return v == parent;
    }

    void restore() {
        if (restored) return;
        restored = true;
        host.removeOnAttachStateChangeListener(this);
        motion.cancel();
        if (blur) text.setRenderEffect(null);
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(clean);
        if (reveal != null) reveal.finish();
        covers.forEach((v, bg) -> {
            if (v.getBackground() == null || v.getBackground() == pill) v.setBackground(bg);
        });
        covers.clear();
        actions.forEach((view, alpha) -> { if (view.getAlpha() == 0f) view.setAlpha(alpha); });
        actions.clear();
        if (host.getTranslationY() == appliedY) host.setTranslationY(originalY);
        text.setPadding(left,top,right,bottom);
        if (replyHint != null && text.getHintTextColors() == replyHint) text.setHintTextColor(originalHint);
        if (send.getDrawable() == plane) send.setImageDrawable(original);
    }
    @Override public void onViewAttachedToWindow(View v) { }
    @Override public void onViewDetachedFromWindow(View v) { restore(); }

    private static final class Plane extends Drawable {
        final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Path path = new Path();
        final int size;
        int opacity = 255;
        final int background, foreground;
        Plane(float density, int background, int foreground) {
            this.background = background;
            this.foreground = foreground;
            size = Math.round(36*density);
            path.moveTo(9,16); path.lineTo(26,9); path.lineTo(20,27);
            path.lineTo(16,20); path.lineTo(22,13); path.lineTo(14,19); path.close();
        }
        @Override public int getIntrinsicWidth() { return size; }
        @Override public int getIntrinsicHeight() { return size; }
        @Override public boolean isStateful() { return true; }
        @Override protected boolean onStateChange(int[] state) { invalidateSelf(); return true; }
        @Override public void draw(Canvas c) {
            boolean enabled = false;
            for (int s : getState()) if (s == android.R.attr.state_enabled) enabled = true;
            float scale = Math.min(getBounds().width(), getBounds().height())/36f;
            int save = c.save();
            c.translate(getBounds().exactCenterX(),getBounds().exactCenterY());
            c.scale(scale,scale); c.translate(-18,-18);
            paint.setColor(background);
            paint.setAlpha(Math.round(opacity * Color.alpha(paint.getColor()) / 255f));
            c.drawCircle(18,18,18,paint);
            paint.setColor(enabled ? 0xff3689f5 : foreground);
            paint.setAlpha(Math.round(opacity*(enabled ? 1 : .48f)));
            c.drawPath(path,paint); c.restoreToCount(save);
        }
        @Override public void setAlpha(int alpha) { opacity = alpha; invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
