package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.Animation;
import android.view.animation.AnimationSet;
import android.view.animation.PathInterpolator;
import android.view.animation.ScaleAnimation;
import android.view.animation.Transformation;
import android.view.animation.TranslateAnimation;
import android.widget.ImageView;
import android.view.ViewTreeObserver;

final class MomentsActions {
    static final int MORE = 0x7f090342;
    private static final java.util.WeakHashMap<View, Boolean> tracked = new java.util.WeakHashMap<>();

    static void track(View content) {
        if (tracked.put(content, true) != null) return;
        new MenuMotion(content);
    }

    // WeChat can replace the exit animation again before the first closing frame.
    // Inspect the final animation on the popup itself, not every View in WeChat.
    private static final class MenuMotion implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        private final View content;
        private Reveal previous;

        MenuMotion(View view) {
            content = view;
            content.addOnAttachStateChangeListener(this);
            content.getViewTreeObserver().addOnPreDrawListener(this);
        }

        @Override public boolean onPreDraw() {
            if (content.getAnimation() instanceof TranslateAnimation slide) {
                boolean enter = previous == null;
                previous = new Reveal(slide, enter, enter ? 1f : previous.visible, false);
                content.setAnimation(previous);
            }
            return true;
        }

        @Override public void onViewAttachedToWindow(View v) {}
        @Override public void onViewDetachedFromWindow(View v) {
            tracked.remove(v);
            v.removeOnAttachStateChangeListener(this);
            var observer = v.getViewTreeObserver();
            if (observer.isAlive()) observer.removeOnPreDrawListener(this);
        }
    }

    static final class InlineMotion {
        private Reveal previous;

        void sync(View menu) {
            if (menu == null || !menu.isShown()) {
                previous = null;
                return;
            }
            Animation nativeMotion = menu.getAnimation();
            if (nativeMotion == null || nativeMotion instanceof Reveal || nativeMotion.hasEnded()) return;
            boolean scale = nativeMotion instanceof ScaleAnimation || nativeMotion instanceof AnimationSet;
            if (!scale && !(nativeMotion instanceof TranslateAnimation)) return;
            boolean enter = previous == null || !previous.enter;
            previous = new Reveal(nativeMotion, enter, enter ? 1f : previous.visible, scale);
            menu.setAnimation(previous);
        }
    }

    // Keep WeChat's animation listeners (including popup dismissal), but replace
    // the sliding matrix with an in-bounds transform about the trigger edge.
    private static final class Reveal extends AnimationSet {
        private final float[] values = new float[9];
        private int width, height;

        private final float start;
        private final boolean enter, scale;
        private float visible;

        Reveal(Animation slide, boolean enter, float start, boolean scale) {
            super(false);
            this.enter = enter;
            this.scale = scale;
            this.start = start;
            visible = enter ? 0 : start;
            setFillAfter(!enter);
            slide.setStartOffset(0);
            slide.setDuration(enter ? 225 : Math.round(100 + 90 * start));
            slide.setInterpolator(enter ? new PathInterpolator(.2f, .78f, .22f, 1f)
                    : new PathInterpolator(.33f, .02f, .32f, 1f));
            addAnimation(slide);
        }

        @Override public void initialize(int w, int h, int parentWidth, int parentHeight) {
            super.initialize(w, h, parentWidth, parentHeight);
            width = w;
            height = h;
        }

        @Override public boolean getTransformation(long time, Transformation frame) {
            boolean running = super.getTransformation(time, frame);
            if (width <= 0) return running;
            frame.getMatrix().getValues(values);
            float progress = scale ? values[android.graphics.Matrix.MSCALE_X]
                    : 1f - values[android.graphics.Matrix.MTRANS_X] / width;
            visible = start * Math.max(0f, Math.min(1f, progress));
            frame.getMatrix().setScale(.12f + .88f * visible, .52f + .48f * visible, width, height * .5f);
            frame.setAlpha(visible * (2 - visible));
            return running;
        }
    }

    static final class Button extends Drawable {
        final ImageView view;
        private final MomentsCommentGlass glass;
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int minimumWidth, minimumHeight;
        private Drawable background, icon;

        Button(ImageView view, boolean dark) {
            this.view = view;
            minimumWidth = view.getWidth();
            minimumHeight = view.getHeight();
            glass = MomentsCommentGlass.forButton(view, dark);
            ink.setColor(dark ? 0xffe4ebfa : 0xff566b90);
        }

        void apply() {
            if (view.getDrawable() != null) {
                icon = view.getDrawable();
                view.setImageDrawable(null);
            }
            if (view.getBackground() != this) {
                background = view.getBackground();
                DiscoverPageCards.setBackgroundKeepingPadding(view, this);
            }
        }

        void restore() {
            if (view.getBackground() == this) DiscoverPageCards.setBackgroundKeepingPadding(view, background);
            if (view.getDrawable() == null) view.setImageDrawable(icon);
            glass.release();
        }

        @Override public int getMinimumWidth() { return minimumWidth; }
        @Override public int getMinimumHeight() { return minimumHeight; }

        @Override public void draw(Canvas canvas) {
            rect.set(getBounds());
            if (view.getLayoutParams().width == android.view.ViewGroup.LayoutParams.WRAP_CONTENT) {
                rect.left += view.getPaddingLeft();
                rect.right -= view.getPaddingRight();
                rect.top += view.getPaddingTop();
                rect.bottom -= view.getPaddingBottom();
            }
            if (rect.isEmpty()) return;
            glass.draw(canvas, rect);
            float r = rect.height() * .09f;
            canvas.drawCircle(rect.centerX() - 2 * r, rect.centerY(), r, ink);
            canvas.drawCircle(rect.centerX() + 2 * r, rect.centerY(), r, ink);
        }
        @Override public void setAlpha(int alpha) { ink.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter filter) { ink.setColorFilter(filter); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
