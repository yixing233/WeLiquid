package dev.weliquid.feature;

import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

/** Executes production material settings and effect graphs; GPU output is checked on device. */
public final class LiquidGlassSettingsChecks {
    private static int checks;
    private static final RectF RECT = new RectF(100,100,400,200);

    public static void main(String[] args) {
        BubbleSettings.values.clear(); LiquidGlassSettings.refresh();
        LiquidGlassSettings defaults = LiquidGlassSettings.current();
        check(defaults.refraction == 1f && defaults.edgeWidth == 24f && defaults.dispersion == 0f
                && defaults.highlight == 1f && defaults.saturation == 1.5f, "material defaults");
        check(defaults == LiquidGlassSettings.current(), "draws share one immutable snapshot");
        View source = new View(), consumer = new View(); consumer.windowToken = source.windowToken;
        ViewBackdropSampler sampler = new ViewBackdropSampler(source, consumer); sampler.start();
        LiquidGlassLayer layer = new LiquidGlassLayer();
        check(draw(layer, sampler, true, 8f), "default material samples successfully");
        RenderNode node = RenderNode.instances.stream().filter(n -> n.name.equals("WeLiquid-liquid-background"))
                .reduce((a,b) -> b).orElseThrow();
        check(uniform(node.renderEffect, "refractionAmount") == -24f, "default refraction reaches shader");
        int records = node.beginCalls;
        draw(layer, sampler, true, 8f);
        check(node.beginCalls == records, "unchanged frame reuses glass node");

        set(LiquidGlassSettings.REFRACTION, 150); set(LiquidGlassSettings.EDGE_WIDTH, 12);
        set(LiquidGlassSettings.DISPERSION, 60); set(LiquidGlassSettings.SATURATION, 70);
        LiquidGlassSettings.refresh(); draw(layer, sampler, true, 8f);
        check(node.beginCalls == records + 1, "settings alone invalidate cached effect on static backdrop");
        check(uniform(node.renderEffect, "refractionAmount") == -36f
                && uniform(node.renderEffect, "refractionHeight") == 12f, "strength and width vary independently");
        check(uniform(node.renderEffect, "chromaticAberration") == .6f
                && uniform(node.renderEffect, "in_saturation") == .7f, "dispersion and saturation reach shader");
        check(node.left <= 42 && node.right >= 458, "sample region covers dispersion beyond lens displacement");
        records = node.beginCalls;
        LiquidGlassSettings.refresh(); draw(layer, sampler, true, 8f);
        check(node.beginCalls == records, "equal values in refreshed snapshot keep cached effect");
        set(LiquidGlassSettings.HIGHLIGHT, 0); LiquidGlassSettings.refresh(); draw(layer, sampler, true, 8f);
        check(node.beginCalls == records, "highlight-only edit keeps refraction effect");
        LiquidGlassDecoration decoration = new LiquidGlassDecoration(); Canvas canvas = new Canvas();
        decoration.highlight(canvas, RECT, 24f, 1f, .75f, 0f, -1f, -45f);
        check(canvas.shaders.isEmpty(), "zero highlight removes edge light and stroke");
        set(LiquidGlassSettings.HIGHLIGHT, 50); LiquidGlassSettings.refresh();
        decoration.highlight(canvas, RECT, 24f, 1f, .75f, 0f, -1f, -45f);
        RuntimeShader highlight = (RuntimeShader) canvas.shaders.get(0);
        check(highlight.uniforms.get("highlightAlpha")[0] == .375f
                && highlight.uniforms.get("strokeAlphaMul")[0] == .06f, "highlight scales both light and rim");

        set(LiquidGlassSettings.REFRACTION, 0); LiquidGlassSettings.refresh(); draw(layer, sampler, true, 8f);
        check(Float.isNaN(uniform(node.renderEffect, "refractionHeight")), "zero refraction removes lens and dispersion");
        set(LiquidGlassSettings.REFRACTION, 100); set(LiquidGlassSettings.EDGE_WIDTH, 0);
        LiquidGlassSettings.refresh(); draw(layer, sampler, true, 8f);
        check(Float.isNaN(uniform(node.renderEffect, "refractionHeight")), "zero edge width removes lens");
        set(LiquidGlassSettings.EDGE_WIDTH, 24); set(LiquidGlassSettings.DISPERSION, 0);
        LiquidGlassSettings.refresh(); draw(layer, sampler, true, 0f);
        check(uniform(node.renderEffect, "refractionAmount") == -24f
                && Float.isNaN(uniform(node.renderEffect, "chromaticAberration")), "clear glass refracts without dispersion");
        draw(layer, sampler, false, 8f);
        check(Float.isNaN(uniform(node.renderEffect, "refractionHeight"))
                && Float.isNaN(uniform(node.renderEffect, "in_saturation")), "frosted mode retains plain blur");

        RenderNode combined = new RenderNode("combined"); combined.beginRecording(500,300); combined.endRecording();
        LiquidGlassLayer indicator = new LiquidGlassLayer();
        set(LiquidGlassSettings.REFRACTION, 200); set(LiquidGlassSettings.EDGE_WIDTH, 48);
        set(LiquidGlassSettings.DISPERSION, 100); LiquidGlassSettings.refresh();
        check(indicator.drawIndicator(new Canvas(), combined, RECT, 24f, 1f, false, 1f, true, false, 0),
                "indicator uses shared material");
        RenderNode indicatorNode = RenderNode.instances.get(RenderNode.instances.size()-1);
        check(uniform(indicatorNode.renderEffect, "refractionAmount") == -28f
                && uniform(indicatorNode.renderEffect, "refractionHeight") == 20f
                && uniform(indicatorNode.renderEffect, "chromaticAberration") == 1f, "indicator scales with shared controls");
        check(LiquidGlassLayer.indicatorSamplePadding(1f,1f)==56f,
                "indicator page capture includes refraction and dispersion reach");
        Canvas clearIndicator=new Canvas();
        check(indicator.drawIndicator(clearIndicator,combined,RECT,24f,1f,false,1f,true,true,0)
                        && uniform(indicatorNode.renderEffect,"refractionAmount")==-28f && clearIndicator.rectColors.isEmpty(),
                "zero-blur indicator retains refraction while leaving the clear material untinted");

        SystemClock.setUptimeMillis(2000); node.failEffects = 3;
        check(!draw(layer, sampler, true, 8f), "first failure");
        SystemClock.setUptimeMillis(2080); check(!draw(layer, sampler, true, 8f), "second failure");
        SystemClock.setUptimeMillis(2320); check(!draw(layer, sampler, true, 8f), "exhausted rebuild budget");
        SystemClock.setUptimeMillis(2600); check(!draw(layer, sampler, true, 8f), "unchanged input respects exhausted budget");
        set(LiquidGlassSettings.SATURATION, 120); LiquidGlassSettings.refresh();
        check(draw(layer, sampler, true, 8f), "material edit replenishes exhausted effect budget");

        set(LiquidGlassSettings.REFRACTION, -10); set(LiquidGlassSettings.EDGE_WIDTH, 99);
        set(LiquidGlassSettings.DISPERSION, 999); set(LiquidGlassSettings.HIGHLIGHT, 999);
        set(LiquidGlassSettings.SATURATION, -1); LiquidGlassSettings.refresh();
        LiquidGlassSettings bounded = LiquidGlassSettings.current();
        check(bounded.refraction == 0f && bounded.edgeWidth == 48f && bounded.dispersion == 1f
                && bounded.highlight == 2f && bounded.saturation == 0f, "persisted extremes stay bounded");
        BubbleSettings.values.clear(); LiquidGlassSettings.refresh();
        check(LiquidGlassSettings.current().sameOptics(defaults), "restore defaults restores optics");
        sampler.stop(); decoration.release(); layer.release(); indicator.release();
        System.out.println("GREEN glass material controls: " + checks + " assertions");
    }

    private static void set(String key, int value) { BubbleSettings.values.put(key, value); }
    private static boolean draw(LiquidGlassLayer layer, ViewBackdropSampler sampler, boolean liquid, float blur) {
        return layer.drawBase(new Canvas(), sampler, RECT, 24f, blur, liquid, false, 1f, true);
    }
    private static float uniform(RenderEffect effect, String name) {
        if (effect == null) return Float.NaN;
        if (effect.shader != null && effect.shader.uniforms.containsKey(name)) return effect.shader.uniforms.get(name)[0];
        float value = uniform(effect.first, name);
        return Float.isNaN(value) ? uniform(effect.second, name) : value;
    }
    private static void check(boolean value, String label) { checks++; if (!value) throw new AssertionError(label); }
}
