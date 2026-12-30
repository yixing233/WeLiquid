package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;

/** Chat image/video previews can use a full-screen operation layer instead of a Toolbar. */
final class MediaPreviewStyle implements ViewTreeObserver.OnGlobalLayoutListener {
    // WeChat 8.0.76 layouts bk6 and ei_. The back button can be outside the operation layer.
    private static final int BACK = 0x7f091766, TOP = 0x7f091779, LAYER = 0x7f09177b;
    private final View root;
    private ViewTreeObserver observer;
    private View button, shade;
    private Drawable oldButton, oldShade;
    private final GradientDrawable circle = new GradientDrawable();
    private final Fade fade = new Fade();
    private boolean gradient;

    boolean bound() { return button != null && button.isAttachedToWindow() && shade.isAttachedToWindow(); }

    MediaPreviewStyle(View root) {
        this.root = root;
        float density = root.getResources().getDisplayMetrics().density;
        circle.setColor(0x75202020);
        circle.setCornerRadius(24f * density);
        circle.setStroke(Math.max(1, Math.round(.5f * density)), 0x38ffffff);
    }

    void setEnabled(boolean enabled) {
        if (!enabled) {
            if (observer != null && observer.isAlive()) observer.removeOnGlobalLayoutListener(this);
            observer = null;
            restore();
            return;
        }
        if (observer == null || !observer.isAlive()) {
            observer = root.getViewTreeObserver();
            observer.addOnGlobalLayoutListener(this);
        }
        gradient = NativeTopBarCards.previewGradient();
        onGlobalLayout();
    }

    @Override public void onGlobalLayout() {
        if (observer == null || !root.isAttachedToWindow()) return;
        if (button != null && (!button.isAttachedToWindow() || !shade.isAttachedToWindow())) restore();
        if (button == null) {
            View layer = root.findViewById(LAYER);
            if (!(layer instanceof ViewGroup)) return;
            View top = layer.findViewById(TOP);
            View back = root.findViewById(BACK);
            if (top == null || top.getParent() != layer || top instanceof ViewGroup
                    || !(back instanceof ViewGroup parent) || parent.getChildCount() != 1
                    || !(parent.getChildAt(0) instanceof ViewGroup frame) || frame.getChildCount() != 1
                    || !(frame.getChildAt(0) instanceof ImageView)) return;
            button = frame;
            shade = top;
            oldButton = button.getBackground();
            oldShade = shade.getBackground();
            button.setBackground(circle);
        }
        if (gradient && shade.getBackground() == oldShade) shade.setBackground(fade);
        if (!gradient && shade.getBackground() == fade) shade.setBackground(oldShade);
    }

    private void restore() {
        if (button != null && button.getBackground() == circle) button.setBackground(oldButton);
        if (shade != null && shade.getBackground() == fade) shade.setBackground(oldShade);
        button = shade = null;
        oldButton = oldShade = null;
        fade.band.release();
    }

    // Follow the native layer's visibility and alpha. Never sample the playing video.
    private final class Fade extends Drawable {
        final ProgressiveTopBlur band = new ProgressiveTopBlur();
        private int alpha = 255;

        @Override public void draw(Canvas canvas) {
            band.draw(canvas, null, getBounds().width(), 0, getBounds().height(),
                    root.getResources().getDisplayMetrics().density, true, .78f * alpha / 255f);
        }
        @Override public void setAlpha(int value) {
            if (alpha != value) { alpha = value; invalidateSelf(); }
        }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
