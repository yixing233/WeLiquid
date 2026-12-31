package dev.weliquid.feature;

import android.graphics.*;
import android.view.PixelCopy;
import android.view.View;
import android.view.Window;
import java.util.function.Consumer;

/** Dialog animations must not move the sampled region or replay live activity RenderNodes. */
final class SheetGlassSurface extends PopupGlassSurface {
    private Paint snapshot;
    private final Rect menuBounds = new Rect();
    private int menuHeight = Integer.MAX_VALUE;

    void menuHeight(int height) {
        if (height == menuHeight) return;
        menuHeight = height;
        invalidateBackdrop();
    }

    @Override Rect surfaceBounds() {
        menuBounds.set(getBounds());
        menuBounds.bottom = Math.min(menuBounds.bottom, menuHeight);
        return menuBounds;
    }
    private boolean released;

    SheetGlassSurface(View panel, Window host, String component, boolean dark, float density) {
        super(panel, host.getDecorView());
        material(component);
        configure(dark, density, "message_menu".equals(component));
        if (needsBackdrop()) capture(panel, host, true, paint -> {
            if (released) return;
            snapshot = paint;
            invalidateBackdrop();
        });
    }

    static void capture(View panel, Window host, boolean retry, Consumer<Paint> ready) {
        View source = host.getDecorView();
        int w = source.getWidth(), h = source.getHeight();
        if (w <= 0 || h <= 0 || !source.isAttachedToWindow() || !panel.isAttachedToWindow()) return;
        try {
            Bitmap frame = Bitmap.createBitmap(Math.max(1, w / 4), Math.max(1, h / 4), Bitmap.Config.ARGB_8888);
            PixelCopy.request(host, new Rect(0, 0, w, h), frame, result -> {
                if (!panel.isAttachedToWindow()) return;
                if (result != PixelCopy.SUCCESS) {
                    if (retry) panel.postOnAnimation(() -> capture(panel, host, false, ready));
                    return;
                }
                BitmapShader shader = new BitmapShader(frame, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
                Matrix scale = new Matrix();
                scale.setScale((float) w / frame.getWidth(), (float) h / frame.getHeight());
                shader.setLocalMatrix(scale);
                Paint snapshot = new Paint(Paint.FILTER_BITMAP_FLAG);
                snapshot.setShader(shader);
                ready.accept(snapshot);
            }, panel.getHandler());
        } catch (RuntimeException unavailable) {
            if (retry) panel.postOnAnimation(() -> capture(panel, host, false, ready));
        }
    }

    @Override void locate(View view, int[] out) {
        if (!(view.getParent() instanceof View parent)) { super.locate(view, out); return; }
        parent.getLocationOnScreen(out);
        out[0] += Math.round(view.getX()) - parent.getScrollX();
        out[1] += Math.round(view.getY()) - parent.getScrollY();
    }

    @Override boolean record(View root, RecordingCanvas canvas) {
        if (snapshot == null) return false;
        canvas.drawPaint(snapshot);
        return true;
    }

    @Override void dispose() {
        released = true;
        snapshot = null;
        super.dispose();
    }
}
