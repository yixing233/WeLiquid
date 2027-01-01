package dev.weliquid.feature;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.animation.LinearInterpolator;

import java.util.ArrayList;

/** A short-lived copy in window space, outside the recycler's clipping and gesture transforms. */
final class ChatSendMorph extends Drawable implements View.OnAttachStateChangeListener {
    private static final ArrayList<ChatSendMorph> ACTIVE = new ArrayList<>();
    private final View row, bubble, root;
    private final long id;
    private final int width, height;
    private final int[] at = new int[2];
    private final RectF source = new RectF(), frame = new RectF();
    private final Path mask = new Path();
    private final float[] corners = new float[8];
    private final Paint shell = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RenderNode content = new RenderNode("WeLiquid-send");
    private RenderNode ink;
    private final ValueAnimator clock = ValueAnimator.ofFloat(0f, 1f);
    private final float startRadius, topRadius, bottomRadius;
    private boolean running;
    private float progress;

    private ChatSendMorph(View row, long id, View bubble) {
        this.row = row;
        this.id = id;
        this.bubble = bubble;
        root = row.getRootView();
        width = bubble.getWidth();
        height = bubble.getHeight();
        startRadius = FloatingChatFooterFeature.sendOrigin(root, source, at);
        float density = bubble.getResources().getDisplayMetrics().density;
        float radius = Math.min(Math.min(width, height) * .5f, BubbleSettings.cornerDp() * density);
        int group = ChatMessageGrouping.position(bubble);
        topRadius = ChatMessageGrouping.top(group, radius, density);
        bottomRadius = ChatMessageGrouping.bottom(group, radius, density);
        shell.setColor(SettingsTheme.isDark(bubble.getContext()) ? 0xff353638 : 0xfff8f8fa);
    }

    static ChatSendMorph start(View row, long id, View bubble) {
        ChatSendMorph motion = null;
        try {
            if (!bubble.isAttachedToWindow() || !bubble.isHardwareAccelerated()
                    || bubble.getAnimation() != null || bubble.getAlpha() != 1f
                    || bubble.getTransitionAlpha() != 1f) return null;
            motion = new ChatSendMorph(row, id, bubble);
            if (!motion.begin()) return null;
            return motion;
        } catch (Throwable ignored) {
            if (motion != null) motion.finish();
            return null;
        }
    }

    private boolean begin() {
        if (startRadius < 0 || width > root.getWidth() || height > root.getHeight()) return false;
        root.getLocationInWindow(at);
        source.offset(-at[0], -at[1]);
        if (source.bottom <= 0 || source.top >= root.getHeight()) return false;

        // Record once before hiding the destination. Never read the draft or resample it per frame.
        content.setPosition(0, 0, width, height);
        RecordingCanvas canvas = content.beginRecording(width, height);
        try {
            bubble.draw(canvas);
        } finally {
            content.endRecording();
        }
        ink = recordText();
        clock.setDuration(320);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            if (!running) return;
            if (!bubble.isShown() || bubble.getWidth() != width || bubble.getHeight() != height
                    || bubble.getRootView() != root || bubble.getTransitionAlpha() != 0f) {
                clock.cancel();
                return;
            }
            update(a.getAnimatedFraction());
        });
        clock.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) { finish(); }
        });
        update(0f);
        running = true;
        ACTIVE.add(this);
        bubble.addOnAttachStateChangeListener(this);
        root.getOverlay().add(this);
        bubble.setTransitionAlpha(0f);
        clock.start();
        return true;
    }

    // During the wide part of the flight show just the host's shaped text. Drawing the
    // complete, narrow bubble here would put a second rounded card inside the pill.
    private RenderNode recordText() {
        if (!bubble.getClass().getName().equals("com.tencent.mm.ui.widget.MMNeat7extView")) return null;
        try {
            var draw = View.class.getDeclaredMethod("onDraw", Canvas.class);
            draw.setAccessible(true);
            RenderNode text = new RenderNode("WeLiquid-send-text");
            text.setPosition(0, 0, width, height);
            RecordingCanvas canvas = text.beginRecording(width, height);
            try {
                draw.invoke(bubble, canvas);
            } finally {
                text.endRecording();
            }
            return text;
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return null;
        }
    }

    private static float mix(float a, float b, float t) { return a + (b - a) * t; }

    private void update(float t) {
        // Read the end point again while tail spacing or the keyboard is still settling.
        root.getLocationInWindow(at);
        int x = at[0], y = at[1];
        bubble.getLocationInWindow(at);
        x = at[0] - x;
        y = at[1] - y;
        float rest = 1f - t;
        float rise = 1f - rest * rest * rest;
        progress = rise * (.68f + .32f * rise);
        frame.set(mix(source.left, x, progress), mix(source.top, y, rise),
                mix(source.right, x + width, progress), mix(source.bottom, y + height, rise));
        ChatMessageGrouping.radii(corners, mix(startRadius, topRadius, progress),
                mix(startRadius, bottomRadius, progress));
        mask.reset();
        mask.addRoundRect(frame, corners, Path.Direction.CW);
        setBounds((int)frame.left - 1, (int)frame.top - 1, (int)frame.right + 1, (int)frame.bottom + 1);
        invalidateSelf();
    }

    @Override public void draw(Canvas canvas) {
        if (!running || !canvas.isHardwareAccelerated()) return;
        int save = canvas.save();
        try {
            // End with the exact native outline (including any tail). Never stretch glyphs.
            float reveal = ink == null ? Math.min(1f, .48f + progress * .75f)
                    : Math.min(1f, Math.max(0f, (progress - .70f) / .28f));
            if (progress < .985f) {
                shell.setAlpha(Math.round(216f * (1f - (ink == null ? progress : reveal))));
                canvas.drawPath(mask, shell);
                canvas.clipPath(mask);
            }
            float scale = .96f + .04f * progress;
            canvas.translate(frame.left, frame.top + Math.max(0f, frame.height() - height * scale) * .5f);
            canvas.scale(scale, scale);
            if (ink != null && reveal < 1f) {
                ink.setAlpha(1f - reveal);
                canvas.drawRenderNode(ink);
            }
            if (reveal > 0f) {
                content.setAlpha(reveal);
                canvas.drawRenderNode(content);
            }
        } finally {
            canvas.restoreToCount(save);
        }
    }

    boolean active() { return running; }

    static void clearIfReused(View row, long id) {
        for (int i = ACTIVE.size() - 1; i >= 0; i--) {
            ChatSendMorph motion = ACTIVE.get(i);
            if (motion.row == row && motion.id != id) motion.clock.cancel();
        }
    }

    private void finish() {
        if (!running) return;
        running = false;
        ACTIVE.remove(this);
        bubble.removeOnAttachStateChangeListener(this);
        if (bubble.getTransitionAlpha() == 0f) bubble.setTransitionAlpha(1f);
        root.getOverlay().remove(this);
        content.discardDisplayList();
        if (ink != null) ink.discardDisplayList();
    }

    @Override public void onViewDetachedFromWindow(View view) { clock.cancel(); }
    @Override public void onViewAttachedToWindow(View view) {}
    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
