package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;
import java.lang.ref.WeakReference;

/** A bubble background follows window geometry every frame; message text stays in the host View. */
final class BubbleLiveGlass extends Drawable {
    private static final int PACKET_ICON = 0x7f0905a9;
    private final WeakReference<View> owner;
    private final BubbleGlass.LiveBackdrop backdrop;
    private final LiquidGlassLayer layer;
    private final LiquidGlassDecoration decoration = new LiquidGlassDecoration();
    private final Rect visible = new Rect(), previousVisible = new Rect();
    private final RectF rect = new RectF();
    private final int[] position = new int[2];
    private final float corner, blur, density;
    private final int tint, neutralColor, outgoingColor;
    private int tintColor;
    private final boolean liquid;
    private final boolean highlight;
    private long revision = Long.MIN_VALUE;
    private int x = Integer.MIN_VALUE, y, width, height, alpha = 255;
    private boolean disposed;
    private int groupPosition=-1;
    private String materialComponent;
    private final boolean packet;
    private PacketDrawable packetDrawable;

    BubbleLiveGlass material(String component) { materialComponent=component;return this; }

    BubbleLiveGlass(View view, boolean liquid, float corner, float blur, int tint, boolean dark, float density, boolean self) {
        this(view, liquid, corner, blur, tint, dark, density, self, true);
    }

    private BubbleLiveGlass(View view, boolean liquid, float corner, float blur, int tint, boolean dark,
                            float density, boolean self, boolean allowPacket) {
        owner = new WeakReference<>(view);
        backdrop = BubbleGlass.acquireLive(view);
        layer = new LiquidGlassLayer(backdrop.filtered);
        boolean payment = allowPacket && liquid && BubbleApply.isPaymentCover(view);
        highlight = allowPacket;
        packet = payment && view.findViewById(PACKET_ICON) instanceof ImageView;
        this.liquid = liquid; this.corner = corner; this.blur = blur; this.tint = payment ? Math.max(150, tint) : tint;
        this.density = density;
        neutralColor = dark ? 0x191919 : 0xFFFFFF;
        outgoingColor = dark ? 0x2AA146 : 0x95EC69;
        tintColor = payment ? 0xA14B12 : liquid && self ? outgoingColor : neutralColor;
    }

    void setOutgoing(boolean outgoing) {
        int color = liquid && outgoing ? outgoingColor : neutralColor;
        if (tintColor == color) return;
        tintColor = color;
        invalidateSelf();
    }

    void update() {
        sync(true);
    }

    private boolean sync(boolean notify) {
        View view = owner.get();
        if (disposed || view == null || !view.isAttachedToWindow() || !view.getLocalVisibleRect(visible)) return false;
        if (packet && view.getBackground() == this) updatePacket(view);
        int nextGroup=ChatMessageGrouping.position(view);
        backdrop.prepare(view);
        view.getLocationInWindow(position);
        boolean moved = x != position[0] || y != position[1] || previousVisible.left != visible.left
                || previousVisible.top != visible.top || previousVisible.right != visible.right
                || previousVisible.bottom != visible.bottom;
        boolean changed = groupPosition != nextGroup || width != view.getWidth() || height != view.getHeight()
                || revision != backdrop.revision || ready != backdrop.ready;
        groupPosition = nextGroup;
        x = position[0]; y = position[1]; width = view.getWidth(); height = view.getHeight();
        previousVisible.set(visible); revision = backdrop.revision; ready = backdrop.ready;
        // A flat fallback travels with its row. Drawing already consumes the current sample.
        if (notify && (changed || ready && moved)) invalidateSelf();
        return true;
    }

    private boolean ready;

    private void updatePacket(View cover) {
        ImageView icon = cover.findViewById(PACKET_ICON);
        if (packetDrawable != null && (packetDrawable.icon.get() != icon || icon == null
                || icon.getDrawable() != packetDrawable)) releasePacket();
        if (icon == null || !icon.isShown() || icon.getDrawable() == null) return;
        if (packetDrawable == null) {
            packetDrawable = new PacketDrawable(icon, icon.getDrawable(), blur, density);
            icon.setImageDrawable(packetDrawable);
            // ImageView detaches the previous drawable during replacement.
            packetDrawable.artwork.setCallback(packetDrawable);
        }
        packetDrawable.glass.update();
    }

    private void releasePacket() {
        PacketDrawable old = packetDrawable;
        packetDrawable = null;
        ImageView icon = old.icon.get();
        if (icon != null && icon.getDrawable() == old) icon.setImageDrawable(old.artwork);
        else if (old.artwork.getCallback() == old) old.artwork.setCallback(null);
        old.glass.dispose();
        old.material.discardDisplayList();
    }

    /** Record the original artwork and wallpaper together so the shader can refract every detail. */
    private static final class PacketDrawable extends Drawable implements Drawable.Callback {
        private static final String MATERIAL = """
                uniform shader content;
                uniform float2 size;
                uniform float wallpaperY;
                uniform float density;
                uniform float2 transmissionRange;

                half4 artworkAt(float2 p) {
                    if (p.x < 0.0 || p.y < 0.0 || p.x >= size.x || p.y >= size.y) {
                        return half4(0.0);
                    }
                    return content.eval(p);
                }

                float reliefAt(float2 p) {
                    half4 pixel = artworkAt(p);
                    float3 color = float3(pixel.rgb) / max(float(pixel.a), 0.001);
                    float brightness = dot(color, float3(0.2126, 0.7152, 0.0722));
                    float gold = smoothstep(0.04, 0.18, color.g - color.b)
                            * smoothstep(0.05, 0.20, color.r - color.b);
                    return float(pixel.a) * (0.35 + 0.45 * brightness + 0.30 * gold);
                }

                half4 main(float2 p) {
                    half4 original = artworkAt(p);
                    if (original.a < 0.001) return half4(0.0);
                    float3 color = float3(original.rgb) / float(original.a);
                    float brightness = dot(color, float3(0.2126, 0.7152, 0.0722));
                    float sampleStep = max(1.0, density * 0.75);
                    float2 gradient = float2(
                            reliefAt(p + float2(sampleStep, 0.0)) - reliefAt(p - float2(sampleStep, 0.0)),
                            reliefAt(p + float2(0.0, sampleStep)) - reliefAt(p - float2(0.0, sampleStep)));
                    float2 refracted = clamp(p - gradient * density * 7.0,
                            float2(0.5), size - float2(0.5));
                    half4 sample = content.eval(refracted + float2(0.0, wallpaperY));
                    float3 wallpaper = float3(sample.rgb) / max(float(sample.a), 0.001);
                    float transmission = transmissionRange.x
                            + transmissionRange.y * smoothstep(0.18, 0.82, brightness);
                    float3 surface = mix(color, wallpaper, transmission);
                    float lighting = clamp(dot(gradient, float2(-0.55, -0.83)), -0.4, 0.4);
                    surface = clamp(surface + color * lighting * 0.08, 0.0, 1.0);
                    return half4(half3(surface) * original.a, original.a);
                }
                """;
        final WeakReference<ImageView> icon;
        final Drawable artwork;
        final BubbleLiveGlass glass;
        final android.graphics.RenderNode material = new android.graphics.RenderNode("WeLiquid-packet-artwork");
        private final float density;
        private android.graphics.RuntimeShader shader;
        private boolean dirty = true, failed;
        private long recordedRevision = Long.MIN_VALUE;
        private int recordedX, recordedY;
        private LiquidGlassSettings recordedSettings;
        private int alpha = 255;

        PacketDrawable(ImageView icon, Drawable artwork, float blur, float density) {
            this.icon = new WeakReference<>(icon);
            this.artwork = artwork;
            this.density = density;
            glass = new BubbleLiveGlass(icon, true, 3f * density, Math.min(blur, 3f * density), 0, false, density, false, false);
            glass.setCallback(this);
            artwork.setCallback(this);
        }

        @Override protected void onBoundsChange(Rect bounds) {
            artwork.setBounds(bounds);
            glass.setBounds(bounds);
            dirty = true;
        }

        @Override public void draw(Canvas canvas) {
            Rect bounds = getBounds();
            if (bounds.isEmpty()) return;
            if (!canvas.isHardwareAccelerated() || failed) {
                artwork.draw(canvas);
                return;
            }
            try {
                glass.update();
                LiquidGlassSettings settings = LiquidGlassSettings.bubble();
                if (dirty || recordedRevision != glass.backdrop.revision || recordedX != glass.x
                        || recordedY != glass.y || !settings.sameOptics(recordedSettings)) {
                    record(bounds);
                    recordedRevision = glass.backdrop.revision;
                    recordedX = glass.x;
                    recordedY = glass.y;
                    recordedSettings = settings;
                    dirty = false;
                }
                int save = canvas.save();
                try {
                    canvas.translate(bounds.left, bounds.top);
                    canvas.clipRect(0, 0, bounds.width(), bounds.height());
                    canvas.drawRenderNode(material);
                } finally {
                    canvas.restoreToCount(save);
                }
            } catch (RuntimeException error) {
                failed = true;
                material.discardDisplayList();
                dev.weliquid.xposed.XposedBridge.log("WEX: 红包图案玻璃绘制失败 " + error);
                artwork.draw(canvas);
            }
        }

        private void record(Rect bounds) {
            int width = bounds.width(), height = bounds.height();
            int wallpaperY = height + Math.max(1, Math.round(4 * density));
            if (shader == null) {
                shader = new android.graphics.RuntimeShader(MATERIAL);
            }
            shader.setFloatUniform("size", width, height);
            shader.setFloatUniform("wallpaperY", wallpaperY);
            shader.setFloatUniform("density", density);
            shader.setFloatUniform("transmissionRange", .02f, .02f);
            // Reinstall the effect after changing uniforms so HWUI sees the updated values.
            material.setRenderEffect(android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content"));
            material.setPosition(0, 0, width, wallpaperY + height);
            android.graphics.RecordingCanvas recording = material.beginRecording(width, wallpaperY + height);
            try {
                recording.translate(-bounds.left, -bounds.top);
                artwork.draw(recording);
                recording.translate(0, wallpaperY);
                glass.draw(recording);
            } finally {
                material.endRecording();
            }
        }

        @Override public int getIntrinsicWidth() { return artwork.getIntrinsicWidth(); }
        @Override public int getIntrinsicHeight() { return artwork.getIntrinsicHeight(); }
        @Override public boolean isStateful() { return artwork.isStateful(); }
        @Override protected boolean onStateChange(int[] state) { return artwork.setState(state); }
        @Override protected boolean onLevelChange(int level) { return artwork.setLevel(level); }
        @Override public void setAlpha(int alpha) {
            artwork.setAlpha(alpha);
            dirty = true;
            invalidateSelf();
        }
        @Override public int getAlpha() { return artwork.getAlpha(); }
        @Override public void setColorFilter(ColorFilter filter) { artwork.setColorFilter(filter); dirty = true; invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        @Override public void invalidateDrawable(Drawable who) { dirty = true; invalidateSelf(); }
        @Override public void scheduleDrawable(Drawable who, Runnable task, long when) { scheduleSelf(task, when); }
        @Override public void unscheduleDrawable(Drawable who, Runnable task) { unscheduleSelf(task); }
    }

    @Override public void draw(Canvas canvas) {
        if (!sync(false)) return;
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
        if (sampled && liquid && highlight) decoration.highlight(canvas, rect, top, bottom, density, .75f, 0f, -1f, -45f, material);
        canvas.restoreToCount(save);
    }

    void dispose() {
        if (disposed) return;
        if (packetDrawable != null) releasePacket();
        disposed = true; layer.release(); decoration.release(); backdrop.release();
    }

    @Override public void setAlpha(int value) { alpha = Math.max(0, Math.min(255, value)); invalidateSelf(); }
    @Override public void setColorFilter(ColorFilter value) { }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
