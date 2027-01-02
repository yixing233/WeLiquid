package dev.weliquid.feature;

import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.TextView;

/** Background only. WeChat owns the label, microphone, touch tracking and action. */
final class GlassAction extends Drawable {
    private final View button;
    private final Drawable original;
    private final ColorStateList tint;
    private final WallpaperGlass glass;
    private final LiquidGlassDecoration light = new LiquidGlassDecoration();
    private final RectF rect = new RectF();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density, radius;
    private final boolean dark;
    private boolean wallpaperReady;

    static GlassAction sync(GlassAction old, View button, boolean dark) {
        if (old != null && old.button == button && button.getBackground() == old
                && old.dark == dark && button.isShown()) {
            boolean ready = hasWallpaper(button);
            if (old.wallpaperReady != ready) {
                old.wallpaperReady = ready;
                old.invalidateSelf();
            }
            return old;
        }
        if (old != null) old.restore();
        return button != null && button.isShown() ? new GlassAction(button, dark) : null;
    }

    private static boolean hasWallpaper(View button) {
        var image = WallpaperUnderlay.find(button);
        return image != null && image.getWidth() > 0 && image.getHeight() > 0 && image.getDrawable() != null;
    }

    private GlassAction(View button, boolean dark) {
        this.button = button;
        this.dark = dark;
        wallpaperReady = hasWallpaper(button);
        density = button.getResources().getDisplayMetrics().density;
        radius = (button instanceof TextView ? 14f : 22f) * density;
        glass = new WallpaperGlass(button, "page_cards", radius, dark);
        original = button.getBackground();
        tint = button.getBackgroundTintList();
        if (tint != null) button.setBackgroundTintList(null);
        DiscoverPageCards.setBackgroundKeepingPadding(button, this);
    }

    @Override public boolean isStateful() { return true; }
    @Override protected boolean onStateChange(int[] state) { invalidateSelf(); return true; }

    @Override public void draw(Canvas canvas) {
        rect.set(getBounds());
        boolean pressed = button.isPressed();
        boolean whiteText = !(button instanceof TextView text) || Color.luminance(text.getCurrentTextColor()) > .55f;
        boolean sampled = glass.paint(canvas, rect, null);
        int fill = whiteText ? 0x00874c : 0xf1fff8;
        int alpha = pressed ? 206 : sampled ? 154 : 184;
        paint.setColor(fill | (button.isEnabled() ? alpha : alpha / 2) << 24);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(rect, radius, radius, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(density);
        paint.setColor(0x64ffffff);
        rect.inset(density * .5f, density * .5f);
        canvas.drawRoundRect(rect, radius, radius, paint);
        if (ChatGlassSurface.mode("page_cards") == ChatGlassSurface.LIQUID)
            light.highlight(canvas, rect, radius, density, .85f, pressed ? .5f : 0f, -1f, -45f);
    }

    void restore() {
        if (button.getBackground() == this) DiscoverPageCards.setBackgroundKeepingPadding(button, original);
        if (tint != null && button.getBackgroundTintList() == null) button.setBackgroundTintList(tint);
        glass.release();
        light.release();
    }

    @Override public void setAlpha(int alpha) { }
    @Override public void setColorFilter(ColorFilter filter) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
