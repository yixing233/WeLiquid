package dev.weliquid.feature;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.ColorSpace;
import android.graphics.HardwareBufferRenderer;
import android.graphics.Matrix;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.hardware.HardwareBuffer;
import android.hardware.SyncFence;
import android.os.Build;
import java.time.Duration;
import java.util.concurrent.ForkJoinPool;
import java.util.function.Consumer;

/** A single immutable, GPU-only wallpaper sample. Each source revision owns a
 * different result, so a late render can never publish over a newer wallpaper. */
final class BubbleWallpaperTexture {
    private volatile Shader shader;
    Shader shader() { return shader; }

    void start(int width, int height, RenderEffect effect, Consumer<RecordingCanvas> drawWallpaper) {
        if (Build.VERSION.SDK_INT < 34) return;
        try {
            // Do not put a node owned by the window's renderer in a second render tree.
            RenderNode tile = new RenderNode("WeLiquid-wallpaper-tile");
            tile.setPosition(0, 0, width, height);
            RecordingCanvas canvas = tile.beginRecording(width, height);
            try {
                canvas.scale(.5f, .5f);
                drawWallpaper.accept(canvas);
            } finally { tile.endRecording(); }
            if (!tile.hasDisplayList()) return;
            tile.setRenderEffect(effect);
            Api34.submit(this, tile, width, height);
        } catch (RuntimeException | LinkageError ignored) {
            // The window's live RenderNode remains usable on unsupported drivers.
        }
    }

    @androidx.annotation.RequiresApi(34)
    private static final class Api34 {
        static void submit(BubbleWallpaperTexture target, RenderNode tile, int width, int height) {
            HardwareBuffer buffer = HardwareBuffer.create(width, height, HardwareBuffer.RGBA_8888, 1,
                    HardwareBuffer.USAGE_GPU_COLOR_OUTPUT | HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE);
            HardwareBufferRenderer renderer = null;
            boolean submitted = false;
            try {
                renderer = new HardwareBufferRenderer(buffer);
                renderer.setContentRoot(tile);
                HardwareBufferRenderer owner = renderer;
                renderer.obtainRenderRequest().draw(ForkJoinPool.commonPool(), result -> {
                    try (buffer; owner; SyncFence fence = result.getFence()) {
                        if (result.getStatus() != HardwareBufferRenderer.RenderResult.SUCCESS
                                || (fence.isValid() && !fence.await(Duration.ofMillis(500)))) return;
                        // wrapHardwareBuffer takes its own reference. No CPU readback or UI wait.
                        Bitmap bitmap = Bitmap.wrapHardwareBuffer(buffer, ColorSpace.get(ColorSpace.Named.SRGB));
                        if (bitmap == null) return;
                        BitmapShader sample = new BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                        sample.setFilterMode(BitmapShader.FILTER_MODE_LINEAR);
                        Matrix transform = new Matrix();
                        transform.setScale(2f, 2f);
                        sample.setLocalMatrix(transform);
                        target.shader = sample;
                    } catch (RuntimeException | LinkageError ignored) { }
                });
                submitted = true;
            } finally {
                if (!submitted) {
                    try { if (renderer != null) renderer.close(); }
                    finally { buffer.close(); }
                }
            }
        }
    }
}
