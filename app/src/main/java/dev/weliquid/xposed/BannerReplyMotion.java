// Adapted from Xinhuaaa/shadereply @270a570, BannerReplyMotion and
// Layer (GPL-3.0). Opening path for HyperOS RemoteInput.
package dev.weliquid.xposed;

import android.animation.ArgbEvaluator;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.TextView;

final class BannerReplyMotion {
    static final long OPEN_DURATION_MS = 300;
    private static final PathInterpolator FIELD_EASING = new PathInterpolator(0.34f, 0f, 0.27f, 1f);
    private static final PathInterpolator SEND_EASING = new PathInterpolator(0.30f, 0.16f, 0.38f, 1.11f);
    private static final int DEFAULT_FIELD_COLOR = ReplyMotion.SURFACE;
    private static final ArgbEvaluator COLORS = new ArgbEvaluator();

    private final View card;
    private final ButtonFrame origin;
    private final Layer field, text, send;
    private final ViewGroup sendParent;
    private final boolean clipChildren, clipPadding;
    private final int[] position = new int[2];
    private final Pill pill = new Pill();
    private final float density;
    private boolean clippingChanged, pillAttached;

    record ButtonFrame(Rect bounds, int color, Label label, float labelOpacity) {
        static ButtonFrame capture(View button, Rect bounds) {
            if (button == null || bounds == null || bounds.isEmpty()) return null;
            int dx = 0, dy = 0;
            if (button.getBackground() instanceof LayerDrawable layers && layers.getNumberOfLayers() > 0
                    && layers.getDrawable(0) instanceof ReplyMotion.Capsule capsule) {
                dx = capsule.dx; dy = capsule.dy;
                bounds.inset(dx, dy);
            }
            Label label = null;
            int fallback = DEFAULT_FIELD_COLOR;
            if (button instanceof TextView text) {
                fallback = (text.getCurrentTextColor() & 0x00ffffff) | 0x2d000000;
                Layout layout = text.getLayout();
                if (layout != null && layout.getLineCount() > 0) {
                    label = new Label(layout, text.getCompoundPaddingLeft() - text.getScrollX() - dx,
                            text.getBaseline() - layout.getLineBaseline(0) - text.getScrollY() - dy);
                }
            }
            return new ButtonFrame(new Rect(bounds), fillColor(button, fallback), label, 1f);
        }
    }

    private record Label(Layout layout, int x, int y) {}

    static ButtonFrame capture(View card, View button) {
        if (button == null || !button.isShown() || button.getWidth() == 0) return null;
        return ButtonFrame.capture(button, relativeBounds(card, button));
    }

    BannerReplyMotion(View card, ButtonFrame origin, View field, View text, View send) {
        this.card = card;
        this.origin = origin;
        this.field = new Layer(field);
        this.text = text == null ? null : new Layer(text);
        this.send = send == null ? null : new Layer(send);
        density = field.getResources().getDisplayMetrics().density;
        sendParent = send != null && send.getParent() instanceof ViewGroup group ? group : null;
        clipChildren = sendParent != null && sendParent.getClipChildren();
        clipPadding = sendParent != null && sendParent.getClipToPadding();
    }

    void render(float progress) {
        resetTransforms();
        float fieldProgress = FIELD_EASING.getInterpolation(phase(progress, 0f, 0.65f));
        float handoff = smooth(phase(progress, 0.63f, 0.80f));
        float departure = phase(progress, 0.55f, 1f);
        float spring = SEND_EASING.getInterpolation(departure);
        float sendOpacity = smooth(phase(departure, 0.02f, 0.49f));
        float sendScale = 0.54f + 0.46f * spring;
        if (field.view.getWidth() > 0 && field.view.getHeight() > 0) {
            Rect target = relativeBounds(card, field.view);
            if (field.view.getBackground() instanceof ReplyMotion.Capsule capsule)
                target.inset(capsule.dx, capsule.dy);
            drawPill(target, progress, fieldProgress, handoff);
            field.apply(handoff, 0f);
        }
        if (text != null) text.apply(smooth(phase(progress, 0.62f, 0.83f)), 0f);
        if (send != null) {
            allowSendTravel();
            // Keep the icon centered as it scales, including on templates with a custom pivot.
            View icon = send.view;
            float pivotX = icon.getPivotX() - icon.getWidth() * 0.5f;
            float pivotY = icon.getPivotY() - icon.getHeight() * 0.5f;
            send.apply(sendOpacity, sendTravel() * (1f - spring) + pivotX * (sendScale - 1f),
                    pivotY * (sendScale - 1f), sendScale, sendScale);
        }
    }

    void resetTransforms() {
        field.reset();
        if (text != null) text.reset();
        if (send != null) send.reset();
    }

    void finish() {
        resetTransforms();
        if (pillAttached) {
            card.getOverlay().remove(pill);
            pillAttached = false;
        }
        if (clippingChanged) {
            sendParent.setClipChildren(clipChildren);
            sendParent.setClipToPadding(clipPadding);
            clippingChanged = false;
        }
    }

    private float sendTravel() {
        field.view.getLocationInWindow(position);
        int fieldLeft = position[0], fieldRight = fieldLeft + field.view.getWidth();
        send.view.getLocationInWindow(position);
        float halfButton = send.view.getWidth() * 0.5f;
        float sendCenter = position[0] + halfButton;
        float inset = halfButton + 15f * density;
        float from = sendCenter >= (fieldLeft + fieldRight) * 0.5f
                ? Math.max(fieldLeft + halfButton, fieldRight - inset)
                : Math.min(fieldRight - halfButton, fieldLeft + inset);
        return from - sendCenter;
    }

    private void drawPill(Rect fieldBounds, float progress, float fieldProgress, float handoff) {
        Rect from = origin.bounds();
        pill.rect.set(
                lerp(from.left, fieldBounds.left, fieldProgress),
                lerp(from.top, fieldBounds.top, fieldProgress),
                lerp(from.right, fieldBounds.right, fieldProgress),
                lerp(from.bottom, fieldBounds.bottom, fieldProgress));
        int tint = fillColor(field.view, DEFAULT_FIELD_COLOR);
        int color = (int) COLORS.evaluate(fieldProgress, origin.color(), tint);
        float labelOpacity = origin.labelOpacity() * (1f - smooth(phase(progress, 0f, 0.42f)));
        pill.radius = ReplyMotion.Capsule.radius(pill.rect.width(), pill.rect.height());
        pill.render(color, origin.label(), labelOpacity, 1f - handoff);
        if (!pillAttached) {
            pill.setBounds(0, 0, card.getWidth(), card.getHeight());
            card.getOverlay().add(pill);
            pillAttached = true;
        }
        if (pillAttached) pill.invalidateSelf();
    }

    private static Rect relativeBounds(View card, View view) {
        int[] position = new int[2];
        card.getLocationInWindow(position);
        int x = position[0], y = position[1];
        view.getLocationInWindow(position);
        int left = position[0] - x, top = position[1] - y;
        return new Rect(left, top, left + view.getWidth(), top + view.getHeight());
    }

    private static int fillColor(View view, int fallback) {
        var tint = view.getBackgroundTintList();
        if (tint != null) return tint.getColorForState(view.getDrawableState(), tint.getDefaultColor());
        Integer color = drawableColor(view.getBackground(), view.getDrawableState());
        return color == null ? fallback : color;
    }

    private static Integer drawableColor(Drawable background, int[] state) {
        if (background instanceof ReplyMotion.Capsule capsule) return capsule.color;
        if (background instanceof GradientDrawable gradient && gradient.getColor() != null)
            return gradient.getColor().getColorForState(state, gradient.getColor().getDefaultColor());
        if (background instanceof ColorDrawable color) return color.getColor();
        if (background instanceof InsetDrawable inset) return drawableColor(inset.getDrawable(), state);
        if (background instanceof LayerDrawable layers) {
            for (int i = layers.getNumberOfLayers() - 1; i >= 0; i--) {
                if (layers.getId(i) == android.R.id.mask) continue;
                Integer color = drawableColor(layers.getDrawable(i), state);
                if (color != null) return color;
            }
        }
        return null;
    }

    private static float lerp(float from, float to, float progress) {
        return from + (to - from) * progress;
    }

    private void allowSendTravel() {
        if (sendParent == null || clippingChanged) return;
        sendParent.setClipChildren(false);
        sendParent.setClipToPadding(false);
        clippingChanged = true;
    }

    private static float phase(float progress, float start, float end) {
        return Math.max(0f, Math.min(1f, (progress - start) / (end - start)));
    }

    private static float smooth(float progress) {
        return progress * progress * (3f - 2f * progress);
    }

    private static class Pill extends Drawable {
        final RectF rect = new RectF();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private Label label;
        int color;
        float labelOpacity;
        float radius;
        private float opacity;

        void render(int color, Label label, float labelOpacity, float opacity) {
            this.color = color;
            this.label = label;
            this.labelOpacity = labelOpacity;
            this.opacity = opacity;
        }

        @Override public void draw(Canvas canvas) {
            paint.setColor(color);
            paint.setAlpha(Math.round(Color.alpha(color) * opacity));
            canvas.drawRoundRect(rect, radius, radius, paint);
            if (label != null && labelOpacity > 0f) {
                int saved = canvas.saveLayerAlpha(rect.left, rect.top, rect.right, rect.bottom,
                        Math.round(labelOpacity * 255f));
                canvas.translate(rect.left + label.x(), rect.top + label.y());
                label.layout().draw(canvas);
                canvas.restoreToCount(saved);
            }
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }

        @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
    private static final class Layer {
        final View view;
        private float originalAlpha, originalX, originalY, originalScaleX, originalScaleY;
        private float appliedAlpha, appliedX, appliedY, appliedScaleX, appliedScaleY;
        private boolean applied;

        Layer(View view) {
            this.view = view;
        }

        void apply(float opacity, float offset) {
            apply(opacity, 0f, offset, 1f, 1f);
        }

        void apply(float opacity, float offsetX, float offsetY, float scaleX, float scaleY) {
            originalAlpha = view.getTransitionAlpha();
            originalX = view.getTranslationX();
            originalY = view.getTranslationY();
            originalScaleX = view.getScaleX();
            originalScaleY = view.getScaleY();
            appliedAlpha = originalAlpha * opacity;
            appliedX = originalX + offsetX;
            appliedY = originalY + offsetY;
            appliedScaleX = originalScaleX * scaleX;
            appliedScaleY = originalScaleY * scaleY;
            view.setTransitionAlpha(appliedAlpha);
            view.setTranslationX(appliedX);
            view.setTranslationY(appliedY);
            view.setScaleX(appliedScaleX);
            view.setScaleY(appliedScaleY);
            applied = true;
        }

        void reset() {
            if (!applied) return;
            if (view.getTransitionAlpha() == appliedAlpha) view.setTransitionAlpha(originalAlpha);
            if (view.getTranslationX() == appliedX) view.setTranslationX(originalX);
            if (view.getTranslationY() == appliedY) view.setTranslationY(originalY);
            if (view.getScaleX() == appliedScaleX) view.setScaleX(originalScaleX);
            if (view.getScaleY() == appliedScaleY) view.setScaleY(originalScaleY);
            applied = false;
        }
    }
}
