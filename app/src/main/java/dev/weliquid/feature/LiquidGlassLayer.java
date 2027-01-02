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
    private RuntimeShader lens, dispersion;
    private final BackgroundFilter filter = new BackgroundFilter();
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
    private final WallpaperBlur wallpaper;
    private RuntimeShader directLens;
    private Shader directInput;
    private boolean directDispersion, directFailed;
    private float directWidth, directHeight, directTop, directBottom, directEdge, directAmount, directAberration;
    private boolean halfSize, prefiltered;
    private float cornerTop=-1f,cornerBottom=-1f;
    private final float[] verticalRadii=new float[8];
    private PillRow row;

    // A row owns a dedicated layer. Keep each lens in its own local coordinates
    // while filtering the source once and clipping the result at device resolution.
    static final class PillRow {
        final RectF bounds = new RectF();
        static final int MAX_CHIPS = 8;
        private final RectF[] cards;
        private final float[] radii;
        private final boolean toolbar;
        private int count;
        private final Path mask = new Path();
        private boolean changed;

        PillRow(boolean toolbar) {
            this.toolbar = toolbar;
            cards = new RectF[toolbar ? MAX_CHIPS : 3];
            radii = new float[cards.length];
            for (int i = 0; i < cards.length; i++) cards[i] = new RectF();
        }

        private void card(int i, RectF r, float radius) {
            RectF old = cards[i];
            float l = (float) Math.floor(r.left), t = (float) Math.floor(r.top);
            float b = (float) Math.ceil(r.bottom), end = (float) Math.ceil(r.right);
            if (l != old.left || t != old.top || b != old.bottom || end != old.right || radius != radii[i]) {
                changed = true;
                old.set(l, t, end, b);
                radii[i] = radius;
            }
        }

        void highlight(Canvas canvas, LiquidGlassDecoration decoration, float density, LiquidGlassSettings settings) {
            for (int i = 0; i < count; i++)
                decoration.highlight(canvas, cards[i], radii[i], density, .75f, 0f, -1f, -45f, settings);
        }

        private void uniforms(RuntimeShader shader, Rect region, float scale) {
            // Duplicate the last visible chip in unused slots. Changing the visible
            // count while scrolling horizontally never needs a new shader program.
            for (int i = 0; i < cards.length; i++) {
                RectF r = cards[Math.min(i, count - 1)];
                shader.setFloatUniform("pill" + i, (region.left - r.left) * scale, (region.top - r.top) * scale,
                        r.width() * scale, r.height() * scale);
            }
            if (toolbar) shader.setFloatUniform("chipRadius", radii[0] * scale);
            else shader.setFloatUniform("radii", radii[0] * scale, radii[1] * scale, radii[2] * scale);
        }

        String lensSource(String lens) {
            if (!toolbar) return shader(lens);
            StringBuilder declarations = new StringBuilder("uniform float chipRadius;\n");
            StringBuilder select = new StringBuilder("half4 main(float2 coord) {\n    float4 pill = pill0;\n");
            for (int i = 0; i < MAX_CHIPS; i++) {
                declarations.append("uniform float4 pill").append(i).append(";\n");
                if (i == 0) continue;
                // Select at the midpoint of the gap, outside both antialiased edges.
                select.append("    if (coord.x > (pill").append(i - 1).append(".z - pill")
                        .append(i - 1).append(".x - pill").append(i).append(".x) * 0.5) pill = pill")
                        .append(i).append(";\n");
            }
            select.append("    float2 offset = pill.xy; float2 size = pill.zw;\n")
                    .append("    float4 cornerRadii = float4(chipRadius);\n");
            return lens.replace("uniform float2 size;", declarations.toString())
                    .replace("uniform float2 offset;", "").replace("uniform float4 cornerRadii;", "")
                    .replace("half4 main(float2 coord) {", select.toString());
        }

        // Share the original lens math, including all seven dispersion samples.
        static String shader(String lens) {
            return lens.replace("uniform float2 size;", "uniform float4 pill0; uniform float4 pill1; uniform float4 pill2;")
                    .replace("uniform float2 offset;", "uniform float3 radii;")
                    .replace("uniform float4 cornerRadii;", "")
                    .replace("half4 main(float2 coord) {", "half4 main(float2 coord) {\n"
                            + "    bool leftPill = coord.x < (pill0.z - pill0.x - pill1.x) * 0.5;\n"
                            + "    bool rightPill = coord.x > (pill1.z - pill1.x - pill2.x) * 0.5;\n"
                            + "    float4 pill = leftPill ? pill0 : (rightPill ? pill2 : pill1);\n"
                            + "    float2 offset = pill.xy; float2 size = pill.zw;\n"
                            + "    float4 cornerRadii = float4(leftPill ? radii.x : (rightPill ? radii.z : radii.y));");
        }
    }

    PillRow row(RectF a, float ra, RectF b, float rb, RectF c, float rc) {
        if (row == null) row = new PillRow(false);
        row.card(0, a, ra); row.card(1, b, rb); row.card(2, c, rc);
        return finishRow(3);
    }

    PillRow toolbar(RectF[] chips, int count, float radius) {
        if (row == null) row = new PillRow(true);
        for (int i = 0; i < count; i++) row.card(i, chips[i], radius);
        return finishRow(count);
    }

    private PillRow finishRow(int count) {
        if (row.changed || row.count != count) {
            row.count = count;
            row.changed = false;
            effectValid = false;
            row.mask.reset();
            row.bounds.set(row.cards[0]);
            for (int i = 0; i < count; i++) {
                row.mask.addRoundRect(row.cards[i], row.radii[i], row.radii[i], Path.Direction.CW);
                row.bounds.top = Math.min(row.bounds.top, row.cards[i].top);
                row.bounds.bottom = Math.max(row.bounds.bottom, row.cards[i].bottom);
                row.bounds.right = row.cards[i].right;
            }
        }
        return row;
    }

    LiquidGlassLayer() { this(null); }
    LiquidGlassLayer(WallpaperBlur wallpaper) { this.wallpaper = wallpaper; }

    /** One filtered wallpaper per window. Never repurpose a node already referenced
     * by another bubble with different optics in the same frame. */
    static final class WallpaperBlur {
        private final BackgroundFilter filter = new BackgroundFilter();
        private RenderNode image;
        private RenderEffect blurEffect;
        private BubbleWallpaperTexture texture;
        private int width, height;
        private float radius, saturation;
        private boolean failed;

        void size(int w, int h) {
            width = (w + 1) / 2;
            height = (h + 1) / 2;
        }

        void reset() {
            if (image != null) image.discardDisplayList();
            image = null;
            blurEffect = null;
            texture = null;
            failed = false;
        }

        boolean needsTexture() { return image != null && texture == null && !failed; }

        void warm(java.util.function.Consumer<RecordingCanvas> recorder) {
            texture = new BubbleWallpaperTexture();
            try {
                texture.start(width, height, blurEffect, recorder);
            } catch (RuntimeException ignored) { }
        }

        Shader texture(float blur, float vibrancy) {
            return texture != null && radius == blur && saturation == vibrancy ? texture.shader() : null;
        }

        RenderNode prepare(RenderNode source, float blur, float vibrancy) {
            // Bound the extra window texture to 6 MiB at RGBA_8888.
            if (failed || width <= 0 || height <= 0 || (long) width * height > 1536 * 1024) return null;
            if (image != null) {
                if (radius != blur || saturation != vibrancy) return null;
                if (image.hasDisplayList()) return image;
            }
            try {
                if (image == null) image = new RenderNode("WeLiquid-filtered-wallpaper");
                image.setPosition(0, 0, width, height);
                RecordingCanvas canvas = image.beginRecording(width, height);
                try {
                    canvas.scale(.5f, .5f);
                    canvas.drawRenderNode(source);
                } finally { image.endRecording(); }
                if (!image.hasDisplayList()) throw new IllegalStateException("EmptyDisplayList");
                blurEffect = filter.build(blur * .5f, vibrancy);
                image.setRenderEffect(blurEffect);
                radius = blur;
                saturation = vibrancy;
                return image;
            } catch (RuntimeException error) {
                reset();
                failed = true;
                return null;
            }
        }
    }

    private static boolean reduceBackdrop(float blur) {
        // Keep small-radius and sharp glass at native resolution.
        return blur >= 16f;
    }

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
        boolean sampled = source != null && source.hasDisplayList() && canvas.isHardwareAccelerated();
        boolean reduce = wallpaper != null && reduceBackdrop(blur);
        float vibrancy = liquid ? settings.saturation : 1f;
        // CLAMP outside a short or moving source would stretch its last row across the bubble.
        Shader texture = sampled && reduce && !directFailed && visible.left >= x && visible.top >= y
                && visible.right - x <= wallpaper.width * 2 && visible.bottom - y <= wallpaper.height * 2
                ? wallpaper.texture(blur, vibrancy) : null;
        if (texture != null && drawTexture(canvas, texture, rect, radius, x, y, height, amount,
                settings.dispersion, tintColor, tintAlpha)) return true;
        directInput = null;
        directLens = null;
        RenderNode shared = sampled && reduce ? wallpaper.prepare(source, blur, vibrancy) : null;
        float padding = Math.max(1f, Math.max(shared == null ? blur * 1.5f : 0f, amount * (1f + settings.dispersion)));
        // Keep the sample origin stable while a bubble crosses the viewport edge.
        // Round outwards, retaining only a bounded extra strip for very tall messages.
        int step = Math.max(1, Math.round(32f * density));
        region.set((int)Math.floor(Math.max(rect.left, Math.floorDiv(visible.left, step) * step) - padding),
                (int)Math.floor(Math.max(rect.top, Math.floorDiv(visible.top, step) * step) - padding),
                (int)Math.ceil(Math.min(rect.right, -Math.floorDiv(-visible.right, step) * step) + padding),
                (int)Math.ceil(Math.min(rect.bottom, -Math.floorDiv(-visible.bottom, step) * step) + padding));
        boolean originChanged = recordedRegion.left != region.left || recordedRegion.top != region.top;
        boolean opticsChanged = prefiltered != (shared != null) || !effectRect.equals(rect) || (height > 0f && amount > 0f && originChanged)
                || effectRadius != radius || effectBlur != blur || effectLiquid != liquid || effectDensity != density
                || (liquid && !settings.sameOptics(effectSettings));
        boolean changed = revision != sourceRevision || offsetX != x || offsetY != y || opticsChanged
                || effectValid && !node.hasDisplayList()
                || originChanged || recordedRegion.right != region.right || recordedRegion.bottom != region.bottom;
        if (sampled && (changed || !effectValid)) {
            // A failed unchanged input uses a neutral surface until its source or geometry changes.
            if (changed || !rebuildFailed) {
                revision = sourceRevision; offsetX = x; offsetY = y; effectRect.set(rect); recordedRegion.set(region);
                effectRadius = radius; effectBlur = blur; effectLiquid = liquid; effectDensity = density; effectSettings = settings;
                try {
                    prefiltered = shared != null;
                    record(null, prefiltered ? shared : source, x, y, reduce);
                    if (opticsChanged || !effectValid) {
                        node.setRenderEffect(effect(rect, radius, prefiltered ? 0f : blur, height, amount, false,
                                liquid ? settings.dispersion : 0f, liquid && !prefiltered, settings.saturation));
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

    /** Position the canvas in wallpaper coordinates. Only the lens origin changes while scrolling. */
    private boolean drawTexture(Canvas canvas, Shader texture, RectF rect, float radius, int x, int y,
                                float height, float amount, float aberration, int color, int alpha) {
        int save = canvas.save();
        try {
            Shader shader = texture;
            if (height > 0f && amount > 0f) {
                boolean chromatic = aberration > 0f;
                boolean first = directLens == null || directDispersion != chromatic || directInput != texture;
                if (first) {
                    directLens = new RuntimeShader(chromatic ? LiquidGlassShaders.LENS_DISPERSION : LiquidGlassShaders.LENS);
                    directLens.setInputShader("content", texture);
                    directLens.setFloatUniform("depthEffect", 0f);
                    directInput = texture;
                    directDispersion = chromatic;
                }
                if (chromatic && (first || directAberration != aberration))
                    directLens.setFloatUniform("chromaticAberration", directAberration = aberration);
                if (first || directWidth != rect.width() || directHeight != rect.height())
                    directLens.setFloatUniform("size", directWidth = rect.width(), directHeight = rect.height());
                directLens.setFloatUniform("offset", x - rect.left, y - rect.top);
                float top = cornerTop >= 0f ? cornerTop : radius, bottom = cornerBottom >= 0f ? cornerBottom : radius;
                if (first || directTop != top || directBottom != bottom) {
                    directTop = top; directBottom = bottom;
                    directLens.setFloatUniform("cornerRadii", top, top, bottom, bottom);
                }
                if (first || directEdge != height) directLens.setFloatUniform("refractionHeight", directEdge = height);
                if (first || directAmount != -amount) directLens.setFloatUniform("refractionAmount", directAmount = -amount);
                shader = directLens;
            }
            lastRect.set(rect); lastRadius = radius;
            clipSnapshot(canvas);
            canvas.translate(x, y);
            tint.setColor(Color.WHITE);
            tint.setShader(shader);
            canvas.drawRect(rect.left - x, rect.top - y, rect.right - x, rect.bottom - y, tint);
            tint.setShader(null);
            canvas.translate(-x, -y);
            tint.setColor((color & 0xFFFFFF) | alpha << 24);
            canvas.drawRect(rect, tint);
            return true;
        } catch (RuntimeException error) {
            directFailed = true;
            return false;
        } finally {
            tint.setShader(null);
            canvas.restoreToCount(save);
        }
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
        return drawBase(canvas, sampler, rect, radius, blur, liquid, dark, density, useBackdrop, opacity, settings, false);
    }

    boolean drawBase(Canvas canvas, ViewBackdropSampler sampler, RectF rect, float radius, float blur,
                     boolean liquid, boolean dark, float density, boolean useBackdrop, int opacity,
                     LiquidGlassSettings settings, boolean chat) {
        boolean sampled = prepareBase(canvas, sampler, rect, radius, blur, liquid, dark, density,
                useBackdrop, opacity, settings, chat);
        drawSnapshot(canvas);
        return sampled;
    }

    boolean prepareBase(Canvas canvas, ViewBackdropSampler sampler, RectF rect, float radius, float blur,
                        boolean liquid, boolean dark, float density, boolean useBackdrop, int opacity,
                        LiquidGlassSettings settings, boolean chat) {
        boolean reduce = chat && reduceBackdrop(blur);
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
            boolean changed = !effectValid || halfSize != reduce || !effectRect.equals(rect) || effectBlur != blur
                    || effectRadius != radius || effectLiquid != liquid || effectDensity != density
                    || (liquid && !settings.sameOptics(effectSettings));
            if (changed || !drawn || revision != sampler.revision() || offsetX != sampler.offsetX()
                    || offsetY != sampler.offsetY() || !node.hasDisplayList()) {
                if (retryFailures >= 3 || retryAt > SystemClock.uptimeMillis()) {
                    sampled = false; rebuildFailed = true;
                } else try {
                    record(sampler, null, 0, 0, reduce);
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
        return sampled;
    }

    static int tintAlpha(int opacity, boolean liquid, float blur) {
        if (opacity == AUTO_OPACITY) return liquid ? (blur > 0f ? 102 : 0) : 166;
        return Math.round(Math.max(0, Math.min(100, opacity)) * 2.55f);
    }

    private void clipSnapshot(Canvas canvas) {
        if (row != null) { canvas.clipPath(row.mask); return; }
        clip.reset();
        if(cornerTop>=0f&&cornerBottom>=0f){
            verticalRadii[0]=verticalRadii[1]=verticalRadii[2]=verticalRadii[3]=cornerTop;
            verticalRadii[4]=verticalRadii[5]=verticalRadii[6]=verticalRadii[7]=cornerBottom;
            clip.addRoundRect(lastRect,verticalRadii,Path.Direction.CW);
        } else clip.addRoundRect(lastRect, lastRadius, lastRadius, Path.Direction.CW);
        canvas.clipPath(clip);
    }

    void drawSnapshot(Canvas canvas) {
        int save = canvas.save();
        clipSnapshot(canvas);
        if (drawn && node.hasDisplayList()) {
            if (halfSize) {
                int scale = canvas.save();
                canvas.scale(2f, 2f, region.left, region.top);
                canvas.drawRenderNode(node);
                canvas.restoreToCount(scale);
            } else canvas.drawRenderNode(node);
        }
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
            record(null, combined, 0, 0, false);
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

    // Only the blurred backdrop is reduced. Clip, tint, highlights and host contents
    // stay in device pixels. Anchor the scale at the crop origin, including negative offsets.
    private void record(ViewBackdropSampler sampler, RenderNode source, int x, int y, boolean reduce) {
        halfSize = reduce;
        int width = reduce ? (region.width() + 1) / 2 : region.width();
        int height = reduce ? (region.height() + 1) / 2 : region.height();
        node.setPosition(region.left, region.top, region.left + width, region.top + height);
        RecordingCanvas recording = node.beginRecording(width, height);
        try {
            if (reduce) recording.scale(.5f, .5f);
            recording.translate(x - region.left, y - region.top);
            if (prefiltered) recording.scale(2f, 2f);
            if (sampler != null) sampler.draw(recording); else recording.drawRenderNode(source);
        } finally { node.endRecording(); }
    }

    private RenderEffect effect(RectF rect, float radius, float blur, float height, float amount,
                                boolean depth, float aberration, boolean vibrancy, float saturation) {
        float scale = halfSize ? .5f : 1f;
        RenderEffect effect = filter.build(blur * scale, vibrancy ? saturation : 1f);
        if (height > 0f && amount > 0f) {
            RuntimeShader shader;
            if (aberration > 0f) {
                if (dispersion == null) dispersion = new RuntimeShader(row == null ? LiquidGlassShaders.LENS_DISPERSION
                        : row.lensSource(LiquidGlassShaders.LENS_DISPERSION));
                shader = dispersion; shader.setFloatUniform("chromaticAberration", aberration);
            } else {
                if (lens == null) lens = new RuntimeShader(row == null ? LiquidGlassShaders.LENS
                        : row.lensSource(LiquidGlassShaders.LENS));
                shader = lens;
            }
            if (row != null) row.uniforms(shader, region, scale);
            else {
                shader.setFloatUniform("size", rect.width() * scale, rect.height() * scale);
                shader.setFloatUniform("offset", (region.left - rect.left) * scale, (region.top - rect.top) * scale);
                float top = (cornerTop >= 0f ? cornerTop : radius) * scale;
                float bottom = (cornerBottom >= 0f ? cornerBottom : radius) * scale;
                shader.setFloatUniform("cornerRadii", top, top, bottom, bottom);
            }
            shader.setFloatUniform("refractionHeight", height * scale); shader.setFloatUniform("refractionAmount", -amount * scale);
            shader.setFloatUniform("depthEffect", depth ? 1f : 0f);
            RenderEffect refraction = RenderEffect.createRuntimeShaderEffect(shader, "content");
            effect = effect == null ? refraction : RenderEffect.createChainEffect(refraction, effect);
        }
        return effect;
    }

    private static final class BackgroundFilter {
        private RuntimeShader colors, unpremultiply;

        RenderEffect build(float blur, float saturation) {
            RenderEffect effect = null;
            if (saturation != 1f) {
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
            return effect;
        }
    }

    private void failed(Throwable error) {
        node.discardDisplayList(); drawn = false; effectValid = false; revision = Long.MIN_VALUE;
        if (!warned) { warned = true; NavigationBarFeature.log("玻璃渲染失败，未使用伪玻璃 " + error.getClass().getSimpleName()); }
    }

    void release() {
        directInput = null;
        directLens = null;
        node.discardDisplayList(); revision = Long.MIN_VALUE; drawn = false; effectValid = false;
        retryFailures = 0; retryAt = 0L; retrySampler = null; rebuildFailed = false; retryBudget++;
    }
}
