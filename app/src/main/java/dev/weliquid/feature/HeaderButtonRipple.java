package dev.weliquid.feature;

import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.animation.LinearInterpolator;

/**
 * Unified tactile press feedback for floating circular/capsule glass buttons:
 * combines an inward scale + damped spring rebound ({@link #PRESSED_SCALE}) with
 * a clipped radial specular wave and soft border rim highlight.
 */
final class HeaderButtonRipple extends Drawable {
    interface Listener {
        void onMotion(float scale, float strength);
    }

    static final float PRESSED_SCALE = 0.90f;
    private static final long PRESS_SCALE_MS = 110L, EXPAND_MS = 280L, RELEASE_MS = 260L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private float cornerTop=-1f,cornerBottom=-1f;
    private final float[] corners=new float[8];

    void verticalCorners(float top,float bottom){
        if(cornerTop==top&&cornerBottom==bottom)return;
        cornerTop=top;cornerBottom=bottom;invalidateSelf();
    }

    private void shape(Path path,RectF bounds,float inset){
        path.reset();
        if(cornerTop<0f||cornerBottom<0f){path.addRoundRect(bounds,Math.max(0,radius-inset),Math.max(0,radius-inset),Path.Direction.CW);return;}
        corners[0]=corners[1]=corners[2]=corners[3]=Math.max(0,cornerTop-inset);
        corners[4]=corners[5]=corners[6]=corners[7]=Math.max(0,cornerBottom-inset);
        path.addRoundRect(bounds,corners,Path.Direction.CW);
    }
    private final RectF pill = new RectF();
    private final RectF rimRect = new RectF();
    private float cx, cy, radius, density, hotX = Float.NaN, hotY = Float.NaN, startX, startY;
    private int tintColor, waveColor, rimColor;
    private boolean pressed;
    private float spread, strength, scale = 1f, scaleFrom = 1f, strengthFrom;
    private ValueAnimator animator;
    private Listener listener;
    private final float pressedScale;
    private final boolean drawFeedback;

    HeaderButtonRipple() {
        this(PRESSED_SCALE);
    }

    HeaderButtonRipple(float pressedScale) {
        this(pressedScale, true);
    }

    HeaderButtonRipple(float pressedScale, boolean drawFeedback) {
        this.pressedScale = pressedScale;
        this.drawFeedback = drawFeedback;
        rim.setStyle(Paint.Style.STROKE);
    }

    void setListener(Listener listener) {
        this.listener = listener;
    }

    float scale() { return scale; }

    float strength() { return strength; }

    /** Circle in view coordinates. Cheap when unchanged; called on every header frame. */
    void circle(float x, float y, float r, boolean dark) {
        pill(x - r, y - r, x + r, y + r, r, dark, 0f);
    }

    /** Rounded capsule or circle in view coordinates. Cheap when unchanged; called on every header frame. */
    void pill(float left, float top, float right, float bottom, float r, boolean dark) {
        pill(left, top, right, bottom, r, dark, 0f);
    }

    /** Rounded capsule or circle with explicit display density for crisp rim stroke. */
    void pill(float left, float top, float right, float bottom, float r, boolean dark, float densityDp) {
        int nextTint = dark ? 0x24FFFFFF : 0x16000000;
        int nextWave = dark ? 0x38FFFFFF : 0x24000000;
        int nextRim = dark ? 0x38FFFFFF : 0x55FFFFFF;
        float resolvedDensity = densityDp > 0f ? densityDp : Math.max(1f, Math.min(4f, r / 24f));
        if (left == pill.left && top == pill.top && right == pill.right && bottom == pill.bottom
                && r == radius && nextTint == tintColor && resolvedDensity == density) return;
        pill.set(left, top, right, bottom);
        cx = pill.centerX();
        cy = pill.centerY();
        radius = r;
        density = resolvedDensity;
        tintColor = nextTint;
        waveColor = nextWave;
        rimColor = nextRim;
        invalidateSelf();
    }

    @Override public boolean isStateful() { return true; }

    @Override protected boolean onStateChange(int[] state) {
        boolean now = false;
        for (int value : state) if (value == android.R.attr.state_pressed) { now = true; break; }
        if (now == pressed) return false;
        pressed = now;
        if (now) press(); else release();
        return true;
    }

    @Override public void setHotspot(float x, float y) { hotX = x; hotY = y; }

    private void press() {
        scaleFrom = scale;
        strengthFrom = strength;
        cancel();
        startX = Float.isNaN(hotX) ? cx : hotX;
        startY = Float.isNaN(hotY) ? cy : hotY;
        if (!ValueAnimator.areAnimatorsEnabled()) {
            scale = pressedScale;
            spread = 1f;
            strength = 1f;
            notifyMotion();
            invalidateSelf();
            return;
        }
        animator = ValueAnimator.ofFloat(0f, 1f).setDuration(EXPAND_MS);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            float scaleFrac = Math.min(1f, f * EXPAND_MS / (float) PRESS_SCALE_MS);
            float scaleEase = 1f - (1f - scaleFrac) * (1f - scaleFrac);
            scale = scaleFrom + (pressedScale - scaleFrom) * scaleEase;
            spread = 1f - (1f - f) * (1f - f);
            strength = strengthFrom + (1f - strengthFrom) * Math.min(1f, f * 2.4f);
            notifyMotion();
            invalidateSelf();
        });
        animator.start();
    }

    /** Completes the wave cleanly while springing back smoothly via damped harmonic rebound. */
    private void release() {
        final float fromSpread = spread;
        scaleFrom = scale;
        strengthFrom = strength;
        cancel();
        if (!ValueAnimator.areAnimatorsEnabled()) {
            scale = 1f;
            spread = 0f;
            strength = 0f;
            notifyMotion();
            invalidateSelf();
            return;
        }
        animator = ValueAnimator.ofFloat(0f, 1f).setDuration(RELEASE_MS);
        animator.setInterpolator(new LinearInterpolator());
        animator.addUpdateListener(a -> {
            float f = (Float) a.getAnimatedValue();
            float rebound = f >= 1f ? 1f : (float) (1.0 - Math.exp(-7.0 * f) * Math.cos(5.2 * f));
            scale = scaleFrom + (1f - scaleFrom) * rebound;
            spread = fromSpread + (1f - fromSpread) * Math.min(1f, f * 2.2f);
            float fade = Math.min(1f, f * 1.25f);
            strength = strengthFrom * (1f - fade * fade);
            if (f >= 1f) {
                scale = 1f;
                strength = 0f;
            }
            notifyMotion();
            invalidateSelf();
        });
        animator.start();
    }

    private void notifyMotion() {
        if (listener != null) listener.onMotion(scale, strength);
    }

    private void cancel() {
        if (animator != null) { animator.cancel(); animator = null; }
    }

    /** Stops any running animation; the drawable is being detached. */
    void stop() {
        cancel();
        strength = 0f;
        spread = 0f;
        scale = 1f;
        pressed = false;
        notifyMotion();
    }

    @Override public void draw(Canvas canvas) {
        if (drawFeedback) drawFeedback(canvas);
    }

    void drawFeedback(Canvas canvas) {
        if (strength <= 0f || radius <= 0f || pill.isEmpty()) return;
        int save = canvas.save();
        shape(clip,pill,0f);
        canvas.clipPath(clip);

        paint.setColor(tintColor);
        paint.setAlpha(Math.round(Color.alpha(tintColor) * strength));
        if(cornerTop<0f)canvas.drawRoundRect(pill,radius,radius,paint);else canvas.drawPath(clip,paint);

        float d1 = (float) Math.hypot(startX - pill.left, startY - pill.top);
        float d2 = (float) Math.hypot(startX - pill.right, startY - pill.top);
        float d3 = (float) Math.hypot(startX - pill.left, startY - pill.bottom);
        float d4 = (float) Math.hypot(startX - pill.right, startY - pill.bottom);
        float reach = Math.max(Math.max(d1, d2), Math.max(d3, d4));
        paint.setColor(waveColor);
        paint.setAlpha(Math.round(Color.alpha(waveColor) * strength));
        canvas.drawCircle(startX, startY, reach * spread, paint);

        float strokeW = Math.max(1f, density > 0f ? density : 1f);
        float inset = strokeW / 2f;
        if (pill.width() > strokeW * 2f && pill.height() > strokeW * 2f) {
            rimRect.set(pill.left + inset, pill.top + inset, pill.right - inset, pill.bottom - inset);
            float rimR = Math.max(0f, radius - inset);
            rim.setStrokeWidth(strokeW);
            rim.setColor(rimColor);
            rim.setAlpha(Math.round(Color.alpha(rimColor) * strength));
            if(cornerTop<0f)canvas.drawRoundRect(rimRect,rimR,rimR,rim);
            else {shape(clip,rimRect,inset);canvas.drawPath(clip,rim);}
        }

        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
