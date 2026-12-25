package dev.weliquid.feature;

import android.graphics.*;
import android.view.View;
import dev.weliquid.WexStore;

/** Component isolation, live refresh and real shader input contracts. */
public final class GlassMaterialSettingsChecks {
    static int checks;
    static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    static void put(String key,int value){BubbleSettings.values.put(key,value);}
    static void follow(String component,boolean value){WexStore.INSTANCE.flags.put(GlassMaterialSettings.prefix(component)+"follow_global",value);GlassMaterialSettings.refresh();}

    public static void main(String[] args) {
        put(NavigationBarFeature.KEY_EFFECT,2);put(NavigationBarFeature.KEY_BLUR,11);
        put(NavigationBarFeature.KEY_OPACITY,30);put(LiquidGlassSettings.REFRACTION,80);
        LiquidGlassSettings.refresh();GlassMaterialSettings.refresh();
        for(String component:GlassMaterialSettings.COMPONENTS){
            String prefix=GlassMaterialSettings.prefix(component);
            put(prefix+"blur",29);put(prefix+"opacity",75);put(prefix+"refraction",170);
            check(GlassMaterialSettings.override(component)==null,"default follows global: "+component);
            check(ChatGlassSurface.blurRadiusDp(component,2)==11 && ChatGlassSurface.opacity(component)==30,"local values dormant while following");
            follow(component,false);
            check(ChatGlassSurface.blurRadiusDp(component,2)==29 && ChatGlassSurface.opacity(component)==75,"independent blur and opacity");
            check(GlassMaterialSettings.optics(component).refraction==1.7f,"independent optics");
            for(String other:GlassMaterialSettings.COMPONENTS) if(!other.equals(component))
                check(GlassMaterialSettings.optics(other).refraction==.8f,"no cross-component leak");
            follow(component,true);
            check(GlassMaterialSettings.optics(component).refraction==.8f,"restore global immediately");
            follow(component,false);
            check(GlassMaterialSettings.optics(component).refraction==1.7f,"local value survives follow roundtrip");
            follow(component,true);
        }
        String prefix=GlassMaterialSettings.prefix("chat_footer");
        put(prefix+"blur",0);put(prefix+"refraction",150);put(prefix+"dispersion",50);
        put(prefix+"edge_width",12);put(prefix+"saturation",70);put(prefix+"highlight",0);
        follow("chat_footer",false);
        View source=new View(),owner=new View();owner.windowToken=source.windowToken;
        ChatGlassSurface surface=new ChatGlassSurface(owner).material("chat_footer");
        surface.configure(0xFFF7F7F7,24,1,false,2,0);
        int invalidations=owner.invalidations;
        surface.configure(0xFFF7F7F7,24,1,false,2,0);
        check(owner.invalidations==invalidations,"unchanged config does not continuously invalidate");
        GlassMaterialSettings.refresh();surface.configure(0xFFF7F7F7,24,1,false,2,0);
        check(owner.invalidations==invalidations+1,"optics-only refresh repaints a stationary surface once");
        ViewBackdropSampler sampler=new ViewBackdropSampler(source,owner);sampler.start();
        LiquidGlassLayer layer=new LiquidGlassLayer();RectF bounds=new RectF(100,100,400,200);
        LiquidGlassSettings local=GlassMaterialSettings.optics("chat_footer");
        check(layer.drawBase(new Canvas(),sampler,bounds,24,0,true,false,1,true,75,local),"local surface renders");
        RenderNode node=RenderNode.instances.stream().filter(n->n.name.equals("WeLiquid-liquid-background")).reduce((a,b)->b).orElseThrow();
        check(uniform(node.renderEffect,"refractionAmount")==-36 && uniform(node.renderEffect,"refractionHeight")==12,"local refraction reaches renderer without blur");
        check(uniform(node.renderEffect,"chromaticAberration")==.5f && uniform(node.renderEffect,"in_saturation")==.7f,"local dispersion and saturation reach renderer");
        Canvas canvas=new Canvas();new LiquidGlassDecoration().highlight(canvas,bounds,24,1,1,0,-1,-45,local);
        check(canvas.shaders.isEmpty(),"local highlighter can turn off independent of global");
        put(LiquidGlassSettings.REFRACTION,20);LiquidGlassSettings.refresh();GlassMaterialSettings.refresh();
        check(GlassMaterialSettings.optics("chat_footer").refraction==1.5f && GlassMaterialSettings.optics("home_top").refraction==.2f,"global edits only change following components");
        check(LiquidGlassLayer.indicatorSamplePadding(1,1,local)==31.5f,"indicator sample reach uses local optics");
        follow("chat_footer",true);
        layer.drawBase(new Canvas(),sampler,bounds,24,0,true,false,1,true,30,GlassMaterialSettings.optics("chat_footer"));
        check(Math.abs(uniform(node.renderEffect,"refractionAmount")+4.8f)<.001f,"restore follows new global shader values");
        put("bubble_glass_blur_dp",22);put("bubble_glass_tint",55);put("bubble_mode",3);
        LiquidGlassSettings.refreshBubble();
        check(GlassMaterialSettings.bubbleBlurDp()==11 && GlassMaterialSettings.bubbleTintAlpha()==77,"bubble follows global blur and opacity");
        WexStore.INSTANCE.bubbleFollowsGlobal=false;LiquidGlassSettings.refreshBubble();
        check(GlassMaterialSettings.bubbleBlurDp()==22 && GlassMaterialSettings.bubbleTintAlpha()==55,"bubble keeps saved independent values");
        WexStore.INSTANCE.bubbleFollowsGlobal=true;LiquidGlassSettings.refreshBubble();
        layer.release();sampler.stop();
        System.out.println("GREEN component glass: "+checks+" assertions");
    }

    static float uniform(RenderEffect effect,String key){
        if(effect==null)return Float.NaN;
        if(effect.shader!=null&&effect.shader.uniforms.containsKey(key))return effect.shader.uniforms.get(key)[0];
        float value=uniform(effect.first,key);return Float.isNaN(value)?uniform(effect.second,key):value;
    }
}
