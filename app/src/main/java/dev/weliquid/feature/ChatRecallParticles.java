package dev.weliquid.feature;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.RecordingCanvas;
import android.graphics.Rect;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.ImageView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Random;

/** Breaks one visible bubble into pieces without touching the replacement notice or its layout. */
final class ChatRecallParticles extends Drawable implements View.OnAttachStateChangeListener {
    private static final ArrayList<ChatRecallParticles> ACTIVE = new ArrayList<>();
    private static final int MAX_PIECES = 480;
    private static final int STRIDE = 5; // start, lifetime, drift, lift, bend
    private static final float HOLD = .10f;
    private static final float SWEEP = .45f;
    private static final float LIFT = .22f; // fraction of a grain's lifetime spent breaking apart in place
    // Soften each fragment in source coordinates. All draws share one filtered layer.
    private static final String DUST = """
            uniform shader content;
            uniform shader timing;
            uniform float2 cell;
            uniform float elapsed;
            uniform float maxRadius;
            uniform float ink;
            half4 main(float2 xy) {
                float2 grid = xy / cell;
                float3 data = float3(timing.eval(floor(grid) + 0.5).rgb);
                float p = clamp((elapsed - data.r) / max(data.g, 0.001), 0.0, 1.0);
                // Seed from the stored size, never from elapsed time, so the edge cannot flicker.
                float2 offset = (fract(data.bb * float2(17.0, 43.0)) - 0.5) * 0.36;
                float2 d = (fract(grid) - 0.5 - offset) * cell;
                float radius = min(maxRadius, min(cell.x, cell.y) * mix(0.29, 0.46, data.b));
                float grain = 1.0 - smoothstep(radius * 0.63, radius * 1.05, length(d));
                float split = smoothstep(0.0, 0.26, p);
                float coverage = mix(1.0, grain, split);
                half4 pixel = content.eval(xy);
                // Keep transparent corners empty. Give the glass itself contrast as it fragments.
                if (ink >= 0.0) pixel.rgb = mix(pixel.rgb, half3(ink * pixel.a), half(0.22 * split));
                return pixel * half(coverage * (1.0 - smoothstep(0.56, 1.0, p)));
            }
            """;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    // The attached list owns the listener. Neither the lookup nor the timeout owns a View.
    private static WeakReference<ChatRecallParticles> pending = new WeakReference<>(null);
    private static final Runnable EXPIRE = () -> {
        ChatRecallParticles effect = pending.get();
        if (effect != null) effect.releasePending(true);
    };
    private String pendingRoom;
    private final View list;
    private final long messageId;
    private final boolean media;
    private final RenderNode image = new RenderNode("WeLiquid-recall");
    private final ValueAnimator clock = ValueAnimator.ofFloat(0f, 1f);
    private final int x, y, columns, rows;
    private final float cellWidth, cellHeight, density;
    private final float[] flights;
    private RuntimeShader dust;
    private float firstSplit = 1f, firstLift = 1f;
    private boolean running;
    private float time;

    // One short-lived, in-memory recording. No animation or changes to the real
    // bubble until the matching notice arrives. A rejected request simply expires.
    static void prepare(View list, View bubble, String room, long id) {
        ChatRecallParticles previous = pending.get();
        if (previous != null) previous.releasePending(true);
        else MAIN.removeCallbacks(EXPIRE);
        ChatRecallParticles effect = capture(list, bubble, id);
        if (effect == null) return;
        effect.pendingRoom = room;
        pending = new WeakReference<>(effect);
        list.addOnAttachStateChangeListener(effect);
        if (!MAIN.postDelayed(EXPIRE, 2500)) effect.releasePending(true);
    }

    private void releasePending(boolean discard) {
        if (pending.get() != this) return;
        pending.clear();
        pendingRoom = null;
        MAIN.removeCallbacks(EXPIRE);
        list.removeOnAttachStateChangeListener(this);
        if (discard) image.discardDisplayList();
    }

    static boolean playPrepared(String room, long id) {
        ChatRecallParticles effect = pending.get();
        if (effect == null || effect.messageId != id || !effect.pendingRoom.equals(room)) return false;
        boolean usable = effect.list.isAttachedToWindow() && effect.list.isShown()
                && ValueAnimator.areAnimatorsEnabled() && effect.image.hasDisplayList();
        effect.releasePending(!usable);
        return usable && effect.startSafely();
    }

    static void play(View list, View bubble, long id) {
        ChatRecallParticles effect = capture(list, bubble, id);
        if (effect != null) effect.startSafely();
    }

    private static ChatRecallParticles capture(View list, View bubble, long id) {
        for (int i = 0; i < ACTIVE.size(); i++) {
            ChatRecallParticles current = ACTIVE.get(i);
            if (current.list == list && current.messageId == id) return null;
        }
        try {
            if (!ValueAnimator.areAnimatorsEnabled() || !bubble.isAttachedToWindow()
                    || !bubble.isHardwareAccelerated() || !bubble.isShown() || bubble.getAlpha() <= 0f
                    || bubble.getTransitionAlpha() <= 0f || list.getWidth() <= 0 || list.getHeight() <= 0
                    || bubble.getRootView() != list.getRootView()) return null;
            Rect visible = new Rect();
            if (!bubble.getLocalVisibleRect(visible) || visible.isEmpty()
                    || visible.width() > list.getWidth() || visible.height() > list.getHeight()) return null;
            return new ChatRecallParticles(list, bubble, visible, id);
        } catch (RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    private boolean startSafely() {
        try {
            start();
            return true;
        } catch (RuntimeException | LinkageError ignored) {
            finish();
            return false;
        }
    }

    private ChatRecallParticles(View list, View bubble, Rect visible, long id) {
        this.list = list;
        messageId = id;
        media = bubble instanceof ImageView;
        density = bubble.getResources().getDisplayMetrics().density;
        int[] at = new int[2];
        list.getLocationInWindow(at);
        int left = at[0], top = at[1];
        bubble.getLocationInWindow(at);
        x = at[0] - left + visible.left;
        y = at[1] - top + visible.top;
        int width = visible.width(), height = visible.height();
        int margin = Math.round(88f * density);
        setBounds(x - margin, y - margin, x + width + margin, y + height + margin);

        // Draw the current frame once. All particles share it, without bitmap
        // readback, decoding the original attachment or retaining its view.
        image.setPosition(0, 0, width, height);
        image.setUseCompositingLayer(true, null);
        if (media && bubble.getParent() instanceof View shell && shell.getClipToOutline()
                && shell.getOutlineProvider() != null) {
            // Drawing a leaf directly bypasses the shell's rounded/grouped corners.
            // Translate the original outline, including when only part is visible.
            Outline outline = new Outline();
            shell.getOutlineProvider().getOutline(shell, outline);
            if (!outline.isEmpty() && outline.canClip()) {
                shell.getLocationInWindow(at);
                outline.offset(at[0] - left - x, at[1] - top - y);
                image.setOutline(outline);
                image.setClipToOutline(true);
            }
        }
        RecordingCanvas recording = image.beginRecording(width, height);
        try {
            recording.translate(-visible.left, -visible.top);
            bubble.draw(recording);
        } finally {
            image.endRecording();
        }

        float size = Math.max(3f * density, (float)Math.sqrt(width * (float)height / MAX_PIECES));
        columns = Math.min(MAX_PIECES, Math.max(1, Math.round(width / size)));
        rows = Math.min(MAX_PIECES / columns, Math.max(1, Math.round(height / size)));
        cellWidth = width / (float)columns;
        cellHeight = height / (float)rows;
        flights = new float[columns * rows * STRIDE];
    }

    private void planMotion() {
        Random random = new Random(messageId);
        boolean right = x + columns * cellWidth * .5f > list.getWidth() * .5f;
        float phase = random.nextFloat() * 6.283185f;
        int[] timing = new int[columns * rows];
        for (int r = 0, i = 0; r < rows; r++) {
            for (int c = 0; c < columns; c++) {
                float across = (c + .5f) / columns;
                float u = right ? across : 1f - across;
                float gust = (float)Math.sin(phase + 4f * u + 3f * (r + .5f) / rows);
                // Use identical timing on the CPU and GPU so the moving edges stay in sync.
                int start = Math.round(255f * (HOLD + SWEEP * u + .015f * (gust + 1f) + .02f * random.nextFloat()));
                int life = Math.round(255f * (.35f + .05f * random.nextFloat()));
                firstSplit = Math.min(firstSplit, start / 255f);
                firstLift = Math.min(firstLift, (start + life * LIFT) / 255f);
                timing[r * columns + c] = 0xff000000 | start << 16 | life << 8 | random.nextInt(256);
                flights[i++] = start / 255f;
                flights[i++] = life / 255f;
                flights[i++] = density * ((right ? -14f : 14f) + (across - .5f) * 24f
                        + 10f * gust + (random.nextFloat() - .5f) * 42f);
                flights[i++] = density * (29f + 47f * random.nextFloat() + 6f * gust);
                flights[i++] = density * (8f * gust + (random.nextFloat() - .5f) * 10f);
            }
        }
        // Keep oversized attachments on the transform-only path.
        if (cellWidth * columns * cellHeight * rows > 1_000_000f) return;
        try {
            Bitmap map = Bitmap.createBitmap(timing, columns, rows, Bitmap.Config.ARGB_8888);
            BitmapShader lookup = new BitmapShader(map, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            lookup.setFilterMode(BitmapShader.FILTER_MODE_NEAREST);
            RuntimeShader shader = new RuntimeShader(DUST);
            shader.setInputBuffer("timing", lookup);
            shader.setFloatUniform("cell", cellWidth, cellHeight);
            shader.setFloatUniform("maxRadius", (media ? 4.5f : 3f) * density);
            shader.setFloatUniform("ink", media ? -1f : SettingsTheme.isDark(list.getContext()) ? 1f : 0f);
            dust = shader;
        } catch (RuntimeException | LinkageError ignored) {
            dust = null;
        }
    }

    private void updateDust() {
        if (dust != null) {
            try {
                dust.setFloatUniform("elapsed", time);
                image.setRenderEffect(RenderEffect.createRuntimeShaderEffect(dust, "content"));
                return;
            } catch (RuntimeException | LinkageError ignored) {
                dust = null;
                image.setRenderEffect(null);
            }
        }
        image.setAlpha(Math.min(1f, (1f - time) * 3.2f));
    }

    private void start() {
        planMotion();
        clock.setDuration(1440);
        clock.setInterpolator(new LinearInterpolator());
        clock.addUpdateListener(a -> {
            time = a.getAnimatedFraction();
            // The overlay already drew the original on attach. Leave it untouched during the hold.
            if (time <= firstSplit) return;
            updateDust();
            invalidateSelf();
        });
        clock.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) { finish(); }
        });
        if (ACTIVE.size() >= 2) ACTIVE.get(0).clock.cancel();
        running = true;
        ACTIVE.add(this);
        list.addOnAttachStateChangeListener(this);
        list.getOverlay().add(this);
        clock.start();
    }

    @Override public void draw(Canvas canvas) {
        if (!running || !canvas.isHardwareAccelerated()) return;
        int outer = canvas.save();
        try {
            canvas.translate(x, y);
            if (time <= firstLift) {
                canvas.drawRenderNode(image);
                return;
            }
            for (int r = 0, i = 0; r < rows; r++) {
                for (int c = 0; c < columns; c++, i += STRIDE) {
                    // Keep the intact area and the dissolving edge anchored to the same pixels.
                    if (time <= flights[i] + LIFT * flights[i + 1]) {
                        int first = c;
                        while (c + 1 < columns && time <= flights[i + STRIDE] + LIFT * flights[i + STRIDE + 1]) {
                            c++;
                            i += STRIDE;
                        }
                        int save = canvas.save();
                        canvas.clipRect(first * cellWidth, r * cellHeight, (c + 1) * cellWidth, (r + 1) * cellHeight);
                        canvas.drawRenderNode(image);
                        canvas.restoreToCount(save);
                        continue;
                    }
                    float p = (time - flights[i]) / flights[i + 1];
                    if (p >= 1f) continue;
                    p = (p - LIFT) / (1f - LIFT);
                    float cx = (c + .5f) * cellWidth, cy = (r + .5f) * cellHeight;
                    float travel = p * p * (3f - 2f * p);
                    float bend = 4f * travel * (1f - travel);
                    float dx = flights[i + 2] * travel + flights[i + 4] * bend;
                    float dy = -flights[i + 3] * travel;
                    float scale = 1f - (dust == null ? 1f : .48f) * p * p;
                    int save = canvas.save();
                    canvas.translate(dx + cx * (1f - scale), dy + cy * (1f - scale));
                    canvas.scale(scale, scale);
                    canvas.clipRect(c * cellWidth, r * cellHeight, (c + 1) * cellWidth, (r + 1) * cellHeight);
                    canvas.drawRenderNode(image);
                    canvas.restoreToCount(save);
                }
            }
        } finally {
            canvas.restoreToCount(outer);
        }
    }

    private void finish() {
        if (!running) return;
        running = false;
        ACTIVE.remove(this);
        list.removeOnAttachStateChangeListener(this);
        list.getOverlay().remove(this);
        dust = null;
        image.discardDisplayList();
    }

    static void cancelAll() { cancelFor(null); }

    static void cancelFor(View list) {
        ChatRecallParticles prepared = pending.get();
        if (prepared != null && (list == null || prepared.list == list)) prepared.releasePending(true);
        for (int i = ACTIVE.size() - 1; i >= 0; i--) {
            ChatRecallParticles effect = ACTIVE.get(i);
            if (list == null || effect.list == list) effect.clock.cancel();
        }
    }

    @Override public void onViewDetachedFromWindow(View view) {
        if (pending.get() == this) releasePending(true);
        else clock.cancel();
    }
    @Override public void onViewAttachedToWindow(View view) {}
    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter filter) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
