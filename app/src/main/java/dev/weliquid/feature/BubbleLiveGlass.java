package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import java.lang.ref.WeakReference;

/** A bubble background follows window geometry every frame; message text stays in the host View. */
final class BubbleLiveGlass extends Drawable {
    private final WeakReference<View> owner;
    private final BubbleGlass.LiveBackdrop backdrop;
    private final LiquidGlassLayer layer = new LiquidGlassLayer();
    private final LiquidGlassDecoration decoration = new LiquidGlassDecoration();
    private final Rect visible = new Rect(), previousVisible = new Rect();
    private final RectF rect = new RectF();
    private final int[] position = new int[2];
    private final float corner, blur, density;
    private final int tint, neutralColor, outgoingColor;
    private int tintColor;
    private final boolean liquid;
    private final boolean payment;
    private long revision = Long.MIN_VALUE;
    private int x = Integer.MIN_VALUE, y, width, height, alpha = 255;
    private boolean disposed;
    private int groupPosition=-1;
    private String materialComponent;

    BubbleLiveGlass material(String component) { materialComponent=component;return this; }

    BubbleLiveGlass(View view, boolean liquid, float corner, float blur, int tint, boolean dark, float density, boolean self) {
        owner = new WeakReference<>(view);
        backdrop = BubbleGlass.acquireLive(view);
        payment = liquid && BubbleApply.isPaymentCover(view);
        // Payment messages use their own native red/brown/claimed artwork. Their glass
        // surface must never add a module tint over that artwork.
        this.liquid = liquid; this.corner = corner; this.blur = blur; this.tint = payment ? 0 : tint;
        this.density = density;
        neutralColor = dark ? 0x191919 : 0xFFFFFF;
        outgoingColor = dark ? 0x2AA146 : 0x95EC69;
        tintColor = payment ? 0 : liquid && self ? outgoingColor : neutralColor;
    }

    void setOutgoing(boolean outgoing) {
        if (payment) return;
        int color = liquid && outgoing ? outgoingColor : neutralColor;
        if (tintColor == color) return;
        tintColor = color;
        invalidateSelf();
    }

    void update() {
        View view = owner.get();
        if (disposed || view == null || !view.isAttachedToWindow() || !view.getLocalVisibleRect(visible)) return;
        int nextGroup=ChatMessageGrouping.position(view);
        if(groupPosition!=nextGroup){groupPosition=nextGroup;invalidateSelf();}
        backdrop.prepare(view);
        view.getLocationInWindow(position);
        if (x != position[0] || y != position[1] || width != view.getWidth() || height != view.getHeight()
                || revision != backdrop.revision || previousVisible.left != visible.left || previousVisible.top != visible.top
                || previousVisible.right != visible.right || previousVisible.bottom != visible.bottom) {
            x = position[0]; y = position[1]; width = view.getWidth(); height = view.getHeight();
            previousVisible.set(visible); revision = backdrop.revision;
            invalidateSelf();
        }
    }

    @Override public void draw(Canvas canvas) {
        View view = owner.get();
        if (disposed || view == null || !view.getLocalVisibleRect(visible)) return;
        update();
        rect.set(getBounds().left, getBounds().top, getBounds().right, getBounds().bottom);
        if (rect.width() <= 0 || rect.height() <= 0) return;
        float radius = Math.min(corner, Math.min(rect.width(), rect.height()) / 2f);
        float top=ChatMessageGrouping.top(groupPosition,radius,density);
        float bottom=ChatMessageGrouping.bottom(groupPosition,radius,density);
        layer.setVerticalCorners(top,bottom);
        LiquidGlassSettings material = materialComponent == null ? LiquidGlassSettings.bubble() : GlassMaterialSettings.optics(materialComponent);
        int save = alpha < 255 ? canvas.saveLayerAlpha(rect, alpha) : canvas.save();
        boolean sampled = layer.drawRecordedBackground(canvas, backdrop.ready ? backdrop.node : null,
                backdrop.revision, backdrop.x - x, backdrop.y - y, rect, visible, radius, blur, liquid, tintColor, density, tint, material);
        if (sampled && liquid) decoration.highlight(canvas, rect, top, bottom, density, .75f, 0f, -1f, -45f, material);
        canvas.restoreToCount(save);
    }

    void dispose() {
        if (disposed) return;
        disposed = true; layer.release(); decoration.release(); backdrop.release();
    }

    @Override public void setAlpha(int value) { alpha = Math.max(0, Math.min(255, value)); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter value) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
