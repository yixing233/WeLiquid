package dev.weliquid.feature;

import android.graphics.*;
import java.util.function.Consumer;

/** Simulates asynchronous publication without requiring an Android GPU. */
final class BubbleWallpaperTexture {
    static BubbleWallpaperTexture pending;
    Shader result;
    Shader shader() { return result; }
    void start(int width, int height, RenderEffect effect, Consumer<RecordingCanvas> drawWallpaper) {
        drawWallpaper.accept(new RecordingCanvas());
        pending = this;
    }
}
