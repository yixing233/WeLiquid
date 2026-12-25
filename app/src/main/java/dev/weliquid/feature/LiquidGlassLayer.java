package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.SystemClock;

/** The background is blurred before foreground recording; the indicator refracts the composed page and bar. */
final class LiquidGlassLayer {
    /** Opacity value meaning "use the material's own default" (liquid 40%, frosted 65%). */
    static final int AUTO_OPACITY = -1;

    private final RenderNode node = new RenderNode("WeLiquid-liquid-background");
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final Rect region = new Rect();
    private final RectF lastRect = new RectF(), effectRect = new RectF();
    private RuntimeShader lens, dispersion, colors, unpremultiply;
    private long revision = Long.MIN_VALUE;
    private int offsetX, offsetY, surfaceColor;
    private float lastRadius = -1f, effectBlur = -1f, effectRadius = -1f, effectDensity = -1f;
    private boolean effectLiquid, effectValid, drawn, warned, rebuildFailed;
    private final RectF retryRect = new RectF();
    private ViewBackdropSampler retrySampler;
    private long retryRevision, retryAt, retryBudget;
    private int retryFailures, retryOffsetX, retryOffsetY;
    private float retryRadius, retryBlur, retryDensity;
    private boolean retryLiquid;
    private LiquidGlassSettings effectSettings, retrySettings;
    private final Rect recordedRegion = new Rect();
    private float cornerTop=-1f,cornerBottom=-1f;
    private final float[] verticalRadii=new float[8];

    void setVerticalCorners(float top,float bottom) {
        if(cornerTop==top&&cornerBottom==bottom)return;
        cornerTop=top;cornerBottom=bottom;effectValid=false;rebuildFailed=false;
    }

    /** Draw a recorded background at the surface's current location. */
    boolean drawRecordedBackground(Canvas canvas, RenderNode source, long sourceRevision, int x, int y,
                                   RectF rect, Rect visible, float radius, float blur, boolean liquid,
                                   int tintColor, float density, int tintAlpha, LiquidGlassSettings settings) {
        float height = liquid ? settings.edgeWidth * density : 0f;
        float amount = height > 0f ? 24f * density * settings.refraction : 0f;
        if (height > 0f && cornerTop >= 0f && cornerBottom >= 0f) {
            // Beyond the smallest corner radius the nearest-edge normal changes abruptly
            // across diagonals. Keep the bubble lens in the curved edge band, with matching strength.
            float curvedEdge = Math.max(0f, Math.min(Math.min(cornerTop, cornerBottom),
                    Math.min(rect.width(), rect.height()) / 2f));
            float boundedHeight = Math.min(height, curvedEdge);
            amount *= boundedHeight / height;
            height = boundedHeight;
        }
        float padding = Math.max(1f, Math.max(blur * 1.5f, amount * (1f + settings.dispersion)));
        // Keep the sample origin stable while a bubble crosses the viewport edge.
        // Round outwards, retaining only a bounded extra strip for very tall messages.
        int step = Math.max(1, Math.round(32f * density));
        region.set((int)Math.floor(Math.max(rect.left, Math.floorDiv(visible.left, step) * step) - padding),
                (int)Math.floor(Math.max(rect.top, Math.floorDiv(visible.top, step) * step) - padding),
                (int)Math.ceil(Math.min(rect.right, -Math.floorDiv(-visible.right, step) * step) + padding),
                (int)Math.ceil(Math.min(rect.bottom, -Math.floorDiv(-visible.bottom, step) * step) + padding));
        boolean sampled = source != null && source.hasDisplayList() && canvas.isHardwareAccelerated();
        boolean originChanged = recordedRegion.left != region.left || recordedRegion.top != region.top;
        boolean opticsChanged = !effectRect.equals(rect) || (height > 0f && amount > 0f && originChanged)
                || effectRadius != radius || effectBlur != blur || effectLiquid != liquid || effectDensity != density
                || (liquid && !settings.sameOptics(effectSettings));
        boolean changed = revision != sourceRevision || offsetX != x || offsetY != y || opticsChanged
                || originChanged || recordedRegion.right != region.right || recordedRegion.bottom != region.bottom;
        if (sampled && (changed || !effectValid)) {
            // A failed unchanged input uses a neutral surface until its source or geometry changes.
            if (changed || !rebuildFailed) {
                revision = sourceRevision; offsetX = x; offsetY = y; effectRect.set(rect); recordedRegion.set(region);
                effectRadius = radius; effectBlur = blur; effectLiquid = liquid; effectDensity = density; effectSettings = settings;
                try {
                    node.setPosition(region.left, region.top, region.right, region.bottom);
                    RecordingCanvas recording = node.beginRecording(region.width(), region.height());
                    try { recording.translate(x - region.left, y - region.top); recording.drawRenderNode(source); }
                    finally { node.endRecording(); }
                    if (opticsChanged || !effectValid) {
                        node.setRenderEffect(effect(rect, radius, blur, height, amount, false,
                                liquid ? settings.dispersion : 0f, liquid, settings.saturation));
                    }
                    effectValid = true; rebuildFailed = false;
                } catch (Throwable error) { failed(error); rebuildFailed = true; revision = sourceRevision; }
            }
        }
        drawn = sampled && effectValid && node.hasDisplayList();
        lastRect.set(rect); lastRadius = radius;
        surfaceColor = (tintColor & 0xFFFFFF) | (drawn ? tintAlpha : Math.max(200, tintAlpha)) << 24;
        drawSnapshot(canvas);
        return drawn;
    }

    /** Distinguishes layer rebuild failure/backoff from a sampler-not-ready fallback. */
    boolean rebuildFailed() { return rebuildFailed; }
    long retryBudget() { return retryBudget; }
    long retryDelay() {
        return retryFailures == 0 || retryFailures >= 3 ? -1L
                : Math.max(0L, retryAt - SystemClock.uptimeMillis());
    }

    boolean drawBase(Canvas canvas, ViewBackdropSampler sampler, RectF rect, float radius,
                     float blur, boolean liquid, boolean dark, float density, boolean useBackdrop) {
        return drawBase(canvas, sampler, rect, radius, blur, liquid, dark, density, useBackdrop, AUTO_OPACITY);
    }

    /** @param opacity tint over the sampled backdrop, 0-100 %, or {@link #AUTO_OPACITY}. */
    boolean drawBase(Canvas canvas, ViewBackdropSampler sampler, RectF rect, float radius, float blur,
                     boolean liquid, boolean dark, float density, boolean useBackdrop, int opacity) {
        return drawBase(canvas, sampler, rect, radius, blur, liquid, dark, density, useBackdrop, opacity, LiquidGlassSettings.current());
    }

    boolean drawBase(Canvas canvas, ViewBackdropSampler sampler, RectF rect, float radius, float blur,
                     boolean liquid, boolean dark, float density, boolean useBackdrop, int opacity, LiquidGlassSettings settings) {
        float lensHeight = liquid ? settings.edgeWidth * density : 0f;
        float lensAmount = liquid && lensHeight > 0f ? 24f * density * settings.refraction : 0f;
        float blurPadding = Math.min(blur * 1.5f, 36f * density);
        float padding = Math.max(1f, Math.max(blurPadding, lensAmount * (1f + settings.dispersion)));
        bounds(rect, padding);
        boolean sampled = useBackdrop && canvas.isHardwareAccelerated() && sampler.prepare(canvas, region);
        rebuildFailed = false;
        if (sampled) {
            boolean newInput = retrySampler != sampler || retryRevision != sampler.revision()
                    || retryOffsetX != sampler.offsetX() || retryOffsetY != sampler.offsetY()
                    || !retryRect.equals(rect) || retryRadius != radius || retryBlur != blur
                    || retryLiquid != liquid || retryDensity != density
                    || (liquid && !settings.sameOptics(retrySettings));
            if (newInput) {
                // A successful source/parameter revision can replenish exhausted rebuilds,
                // but repeated input changes cannot bypass an outstanding backoff.
                if (retryFailures >= 3) { retryFailures = 0; retryBudget++; }
                retrySampler = sampler; retryRevision = sampler.revision();
                retryOffsetX = sampler.offsetX(); retryOffsetY = sampler.offsetY();
                retryRect.set(rect); retryRadius = radius; retryBlur = blur;
                retryLiquid = liquid; retryDensity = density;
                retrySettings = settings;
            }
            boolean changed = !effectValid || !effectRect.equals(rect) || effectBlur != blur
                    || effectRadius != radius || effectLiquid != liquid || effectDensity != density
                    || (liquid && !settings.sameOptics(effectSettings));
            if (changed || !drawn || revision != sampler.revision() || offsetX != sampler.offsetX()
                    || offsetY != sampler.offsetY() || !node.hasDisplayList()) {
                if (retryFailures >= 3 || retryAt > SystemClock.uptimeMillis()) {
                    sampled = false; rebuildFailed = true;
                } else try {
                    record(sampler, null);
                    if (!node.hasDisplayList()) throw new IllegalStateException("EmptyDisplayList");
                    if (changed || !drawn) {
                        node.setRenderEffect(effect(rect, radius, blur, lensHeight, lensAmount, false,
                                liquid ? settings.dispersion : 0f, liquid, settings.saturation));
                        effectRect.set(rect); effectBlur = blur; effectRadius = radius;
                        effectLiquid = liquid; effectDensity = density; effectValid = true;
                        effectSettings = settings;
                    }
                    revision = sampler.revision(); offsetX = sampler.offsetX(); offsetY = sampler.offsetY();
                    if (retryFailures != 0 || retryAt != 0L) retryBudget++;
                    retryFailures = 0; retryAt = 0L;
                } catch (Throwable error) {
                    sampled = false; rebuildFailed = true;
                    retryFailures++; retryBudget++;
                    retryAt = SystemClock.uptimeMillis() + (retryFailures == 1 ? 80L : 240L);
                    failed(error);
                }
            }
        }
        drawn = sampled;
        lastRect.set(rect); lastRadius = radius;
        // Unsampled frames keep the opaque neutral surface: a see-through card without blur is never shown.
        int alpha = sampled ? tintAlpha(opacity, liquid, blur) : 255;
        surfaceColor = ((dark ? 0x191919 : 0xF7F7F7) & 0xFFFFFF) | alpha << 24;
        drawSnapshot(canvas);
        return sampled;
    }

    static int tintAlpha(int opacity, boolean liquid, float blur) {
        if (opacity == AUTO_OPACITY) return liquid ? (blur > 0f ? 102 : 0) : 166;
        return Math.round(Math.max(0, Math.min(100, opacity)) * 2.55f);
    }

    void drawSnapshot(Canvas canvas) {
        clip.reset();
        if(cornerTop>=0f&&cornerBottom>=0f){
            verticalRadii[0]=verticalRadii[1]=verticalRadii[2]=verticalRadii[3]=cornerTop;
            verticalRadii[4]=verticalRadii[5]=verticalRadii[6]=verticalRadii[7]=cornerBottom;
            clip.addRoundRect(lastRect,verticalRadii,Path.Direction.CW);
        } else clip.addRoundRect(lastRect, lastRadius, lastRadius, Path.Direction.CW);
        int save = canvas.save(); canvas.clipPath(clip);
        if (drawn && node.hasDisplayList()) canvas.drawRenderNode(node);
        tint.setColor(surfaceColor); canvas.drawRect(lastRect, tint);
        canvas.restoreToCount(save);
    }

    boolean drawIndicator(Canvas canvas, RenderNode combined, RectF rect, float radius, float progress,
                          boolean dark, float density, boolean liquid, boolean transparent, int accent) {
        return drawIndicator(canvas, combined, rect, radius, progress, dark, density, liquid, transparent, accent, LiquidGlassSettings.current());
    }

    boolean drawIndicator(Canvas canvas, RenderNode combined, RectF rect, float radius, float progress,
                          boolean dark, float density, boolean liquid, boolean transparent, int accent, LiquidGlassSettings settings) {
        if (!liquid || combined == null || !combined.hasDisplayList() || !canvas.isHardwareAccelerated()) {
            tint.setColor((accent & 0xFFFFFF) | 0x26000000);
            canvas.drawRoundRect(rect, radius, radius, tint);
            return false;
        }
        float height = 10f * density * progress * settings.edgeWidth / 24f;
        float amount = height <= 0f ? 0f : 14f * density * progress * settings.refraction;
        bounds(rect, indicatorSamplePadding(progress, density, settings));
        try {
            record(null, combined);
            node.setRenderEffect(effect(rect, radius, 0f, height, amount, true, settings.dispersion, false, 1f));
            clip.reset(); clip.addRoundRect(rect, radius, radius, Path.Direction.CW);
            int save = canvas.save(); canvas.clipPath(clip);
            canvas.drawRenderNode(node);
            if (!transparent) {
                tint.setColor((dark ? 0xFFFFFF : 0) | Math.round(255f * 0.1f * (1f - progress)) << 24);
                canvas.drawRect(rect, tint);
                tint.setColor(Math.round(255f * 0.03f * progress) << 24); canvas.drawRect(rect, tint);
            }
            canvas.restoreToCount(save);
            return true;
        } catch (Throwable error) { failed(error); return false; }
    }

    static float indicatorSamplePadding(float progress, float density) {
        return indicatorSamplePadding(progress, density, LiquidGlassSettings.current());
    }

    static float indicatorSamplePadding(float progress, float density, LiquidGlassSettings settings) {
        float amount = settings.edgeWidth > 0f ? 14f * density * progress * settings.refraction : 0f;
        return Math.max(1f, amount * (1f + settings.dispersion));
    }

    private void bounds(RectF rect, float padding) {
        region.set((int) Math.floor(rect.left - padding), (int) Math.floor(rect.top - padding),
                (int) Math.ceil(rect.right + padding), (int) Math.ceil(rect.bottom + padding));
    }

    private void record(ViewBackdropSampler sampler, RenderNode combined) {
        node.setPosition(region.left, region.top, region.right, region.bottom);
        RecordingCanvas recording = node.beginRecording(region.width(), region.height());
        try {
            recording.translate(-region.left, -region.top);
            if (sampler != null) sampler.draw(recording); else recording.drawRenderNode(combined);
        } finally { node.endRecording(); }
    }

    private RenderEffect effect(RectF rect, float radius, float blur, float height, float amount,
                                boolean depth, float aberration, boolean vibrancy, float saturation) {
        RenderEffect effect = null;
        if (vibrancy && saturation != 1f) {
            if (colors == null) colors = new RuntimeShader(LiquidGlassShaders.COLOR_CONTROLS);
            colors.setFloatUniform("in_brightness", 0f); colors.setFloatUniform("in_contrast", 1f);
            colors.setFloatUniform("in_saturation", saturation);
            effect = RenderEffect.createRuntimeShaderEffect(colors, "child");
        }
        if (blur > 0f) {
            effect = effect == null ? RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
                    : RenderEffect.createBlurEffect(blur, blur, effect, Shader.TileMode.CLAMP);
            if (unpremultiply == null) unpremultiply = new RuntimeShader(LiquidGlassShaders.UNPREMULTIPLY);
            effect = RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(unpremultiply, "child"), effect);
        }
        if (height > 0f && amount > 0f) {
            RuntimeShader shader;
            if (aberration > 0f) {
                if (dispersion == null) dispersion = new RuntimeShader(LiquidGlassShaders.LENS_DISPERSION);
                shader = dispersion; shader.setFloatUniform("chromaticAberration", aberration);
            } else {
                if (lens == null) lens = new RuntimeShader(LiquidGlassShaders.LENS);
                shader = lens;
            }
            shader.setFloatUniform("size", rect.width(), rect.height());
            shader.setFloatUniform("offset", region.left - rect.left, region.top - rect.top);
            float top=cornerTop>=0f?cornerTop:radius,bottom=cornerBottom>=0f?cornerBottom:radius;
            shader.setFloatUniform("cornerRadii", top, top, bottom, bottom);
            shader.setFloatUniform("refractionHeight", height); shader.setFloatUniform("refractionAmount", -amount);
            shader.setFloatUniform("depthEffect", depth ? 1f : 0f);
            RenderEffect refraction = RenderEffect.createRuntimeShaderEffect(shader, "content");
            effect = effect == null ? refraction : RenderEffect.createChainEffect(refraction, effect);
        }
        return effect;
    }

    private void failed(Throwable error) {
        node.discardDisplayList(); drawn = false; effectValid = false; revision = Long.MIN_VALUE;
        if (!warned) { warned = true; NavigationBarFeature.log("玻璃渲染失败，未使用伪玻璃 " + error.getClass().getSimpleName()); }
    }

    void release() {
        node.discardDisplayList(); revision = Long.MIN_VALUE; drawn = false; effectValid = false;
        retryFailures = 0; retryAt = 0L; retrySampler = null; rebuildFailed = false; retryBudget++;
    }
}
