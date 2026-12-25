package dev.weliquid.feature;
import android.graphics.*;
import android.view.View;
import dev.weliquid.WexStore;

public final class BubbleLiveGlassChecks {
    private static int checks;
    private static void check(boolean ok,String text){checks++;if(!ok)throw new AssertionError(text);}
    private static float uniform(RenderEffect effect,String name){
        if(effect==null)return Float.NaN;
        if(effect.shader!=null && effect.shader.uniforms.containsKey(name))return effect.shader.uniforms.get(name)[0];
        float first=uniform(effect.first,name);return Float.isNaN(first)?uniform(effect.second,name):first;
    }
    public static void main(String[] args){
        recordingRecovery();
        groupedCorners();
        scrollingClip();
        narrowCorners();
        BubbleSettings.values.clear();LiquidGlassSettings.refresh();
        View bubble=new View();bubble.x=120;bubble.y=400;bubble.width=360;bubble.height=160;
        BubbleLiveGlass glass=new BubbleLiveGlass(bubble,true,24f,8f,70,false,1f,false);
        glass.setBounds(0,0,360,160);glass.draw(new Canvas());
        RenderNode node=RenderNode.instances.stream().filter(n->n.name.equals("WeLiquid-liquid-background"))
                .reduce((a,b)->b).orElseThrow();
        check(uniform(node.renderEffect,"refractionAmount")==-24f,"liquid bubble uses shared refraction settings");
        check(node.content().toString().contains("wallpaper-only") && bubble.drawCalls==0,
                "bubble background records wallpaper without drawing message content");
        int effects=node.successfulEffectSets;
        int count=node.beginCalls;glass.draw(new Canvas());
        check(node.beginCalls==count,"stationary bubble reuses GPU background recording");
        bubble.y=520;glass.update();glass.draw(new Canvas());
        check(node.beginCalls==count+1 && node.content().toString().contains("-496.0"),
                "scrolling changes wallpaper sampling coordinates in the same frame");
        check(node.successfulEffectSets==effects,"scroll movement reuses the installed blur and lens effects");
        count=node.beginCalls;BubbleGlass.current.revision++;glass.update();glass.draw(new Canvas());
        check(node.beginCalls==count+1,"wallpaper revision refreshes stationary bubbles");
        BubbleGlass.current.ready=false;Canvas fallback=new Canvas();glass.draw(fallback);
        check(fallback.renderedNodes.isEmpty(),"unavailable wallpaper never draws stale background");
        BubbleGlass.current.ready=true;BubbleGlass.current.revision++;glass.draw(new Canvas());
        check(node.hasDisplayList(),"wallpaper readiness restores live glass");
        Canvas software=new Canvas();software.hardwareAccelerated=false;glass.draw(software);
        check(software.renderedNodes.isEmpty(),"software rendering uses a neutral surface");
        glass.setAlpha(128);Canvas faded=new Canvas();glass.draw(faded);
        check(faded.operations.contains("alpha:128"),"drawable opacity applies to background and highlight together");
        glass.dispose();glass.dispose();
        check(BubbleGlass.released() && !node.hasDisplayList(),"detach releases shared source and GPU resources once");
        BubbleLiveGlass frosted=new BubbleLiveGlass(bubble,false,24f,8f,70,false,1f,true);
        frosted.setBounds(0,0,360,160);frosted.draw(new Canvas());
        RenderNode frostNode=RenderNode.instances.stream().filter(n->n.name.equals("WeLiquid-liquid-background"))
                .reduce((a,b)->b).orElseThrow();
        check(Float.isNaN(uniform(frostNode.renderEffect,"refractionAmount")) && frostNode.renderEffect!=null,
                "frosted mode uses live blur without liquid refraction");
        frosted.dispose();
        senderTint(bubble);
        separateMaterial(bubble);
        componentCardMaterial(bubble);
        System.out.println("GREEN live bubble glass: "+checks+" assertions (GPU command checks)");
    }

    private static void recordingRecovery() {
        View bubble = new View();
        BubbleGlass.LiveBackdrop backdrop = BubbleGlass.acquireLive(bubble);
        RenderNode node = backdrop.node;
        for (int failure = 0; failure < 4; failure++) {
            BubbleGlass.wallpaper = new BubbleGlass.Source();
            if (failure == 0) node.failBegins++;
            if (failure == 1) node.emptyEnds++;
            if (failure == 2) node.failEnds++;
            if (failure == 3) BubbleGlass.wallpaper.drawable.failDraws++;
            backdrop.doFrame(0);
            backdrop.prepare(bubble);
            check(!backdrop.ready && !node.hasDisplayList(), "failed capture discards partial content");
            int calls = node.beginCalls;
            backdrop.prepare(bubble);
            check(node.beginCalls == calls, "all bubbles share the failed frame");
            android.os.SystemClock.advance(100);
            bubble.dispatchDueCallbacks();
            backdrop.doFrame(0);
            backdrop.prepare(bubble);
            check(backdrop.ready && node.beginCalls == calls + 1, "same wallpaper recovers after failure " + failure);
            backdrop.doFrame(0);
            backdrop.prepare(bubble);
            check(node.beginCalls == calls + 1, "successful recording is cached");
        }
        int attempts = node.beginCalls;
        int invalidations = bubble.invalidations;
        node.discardDisplayList();
        node.failBegins = 3;
        for (long delay : new long[]{80L, 240L}) {
            backdrop.doFrame(0);
            backdrop.prepare(bubble);
            check(!backdrop.ready && bubble.pendingCallbacks() == 1, "one wake-up per failed recording");
            android.os.SystemClock.advance(delay - 1);
            backdrop.doFrame(0);
            backdrop.prepare(bubble);
            check(node.beginCalls == ++attempts, "no recording during backoff");
            android.os.SystemClock.advance(1);
            bubble.dispatchDueCallbacks();
            check(bubble.invalidations == ++invalidations, "wake a stationary window to retry");
        }
        backdrop.doFrame(0);
        backdrop.prepare(bubble);
        check(!backdrop.ready && bubble.pendingCallbacks() == 0, "persistent failure stops scheduling frames");
        android.os.SystemClock.advance(1000);
        backdrop.doFrame(0);
        backdrop.prepare(bubble);
        check(backdrop.ready, "a later natural frame can recover even after scheduled retries stop");
        node.discardDisplayList();
        node.emptyEnds++;
        backdrop.doFrame(0);
        backdrop.prepare(bubble);
        check(bubble.pendingCallbacks() == 1, "empty recording requests recovery");
        BubbleGlass.wallpaper = new BubbleGlass.Source();
        backdrop.doFrame(0);
        backdrop.prepare(bubble);
        check(backdrop.ready && bubble.pendingCallbacks() == 0, "changed source bypasses backoff and cancels retry");
        node.discardDisplayList();
        node.failBegins++;
        backdrop.doFrame(0);
        backdrop.prepare(bubble);
        backdrop.release();
        check(bubble.pendingCallbacks() == 0, "last bubble cancels pending wake-up");
    }

    private static void scrollingClip() {
        LiquidGlassLayer layer = new LiquidGlassLayer();
        RenderNode wallpaper = new RenderNode("wallpaper");
        wallpaper.beginRecording(360,800); wallpaper.endRecording();
        RectF bounds = new RectF(0,0,360,220);
        Rect visible = new Rect(0,0,360,190);
        RenderNode background = null;
        int installs = 0;
        for (int frame = 0; frame < 48; frame++) {
            visible.bottom--;
            Canvas canvas = new Canvas();
            layer.drawRecordedBackground(canvas, wallpaper, 1, 0, frame, bounds, visible,
                    24, 8, true, 0xffffff, 1, 70, LiquidGlassSettings.current());
            background = canvas.renderedNodes.get(0);
            if (frame == 0) installs = background.successfulEffectSets;
        }
        check(background.successfulEffectSets == installs, "scrolling bottom clip reuses the lens and blur chain");
        layer.release();
    }

    private static void groupedCorners() {
        BubbleSettings.values.clear();LiquidGlassSettings.refresh();
        View view=new View();view.width=360;view.height=160;
        BubbleLiveGlass glass=new BubbleLiveGlass(view,true,24,8,70,false,1,true);
        glass.setBounds(0,0,360,160);
        for(int group:new int[]{0,2,3,1,0}){
            ChatMessageGrouping.value=group;Canvas frame=new Canvas();glass.draw(frame);
            float top=(group&1)==0?24:4,bottom=(group&2)==0?24:4;
            float[] clip=frame.clipRadii.get(0);
            check(clip[0]==top&&clip[2]==top&&clip[4]==bottom&&clip[6]==bottom,"glass clipping follows group corners "+group);
            RenderNode layer=frame.renderedNodes.get(0);
            float[] lens=vector(layer.renderEffect,"cornerRadii");
            check(lens[0]==top&&lens[1]==top&&lens[2]==bottom&&lens[3]==bottom,"refraction geometry follows group corners "+group);
            check(uniform(layer.renderEffect,"refractionHeight")<=Math.min(top,bottom)
                            && uniform(layer.renderEffect,"refractionAmount")==-Math.min(top,bottom),
                    "grouped lens band and strength stay within the curved edge, before diagonal normal discontinuities");
            RuntimeShader highlight=(RuntimeShader)frame.shaders.get(0);float[] rim=highlight.uniforms.get("cornerRadii");
            check(rim[0]==top&&rim[1]==top&&rim[2]==bottom&&rim[3]==bottom,"highlight follows the same group boundary "+group);
            int records=layer.beginCalls;glass.draw(new Canvas());
            check(records==layer.beginCalls,"unchanged group corners reuse existing recording");
        }
        glass.dispose();ChatMessageGrouping.value=0;
    }

    private static void narrowCorners() {
        BubbleSettings.values.clear();
        for(int dispersion:new int[]{0,35}){
            BubbleSettings.values.put(LiquidGlassSettings.DISPERSION,dispersion);
            BubbleSettings.values.put(LiquidGlassSettings.EDGE_WIDTH,48);
            LiquidGlassSettings.refresh();
            View view=new View();view.width=189;view.height=122;
            BubbleLiveGlass glass=new BubbleLiveGlass(view,true,36,15,70,false,3,true);
            glass.setBounds(0,0,189,122);ChatMessageGrouping.value=3;
            Canvas frame=new Canvas();glass.draw(frame);RenderNode layer=frame.renderedNodes.get(0);
            check(uniform(layer.renderEffect,"refractionHeight")==12f
                    && uniform(layer.renderEffect,"refractionAmount")==-6f,"oversized requested edge scales down with 4dp group corners");
            RuntimeShader lens=shader(layer.renderEffect,"cornerRadii");
            check(lens.source.contains("radiusAt(centeredCoord, cornerRadii)")
                            && !lens.source.contains("radiusAt(coord, cornerRadii)"),
                    "lens selects corner in centered surface coordinates in dispersion mode "+dispersion);
            check(frame.rectColors.get(0)==(70<<24|0x95EC69),"geometry clamp preserves outgoing tint and opacity");
            glass.dispose();
        }
        View square=new View();square.width=120;square.height=80;
        BubbleLiveGlass glass=new BubbleLiveGlass(square,true,0,8,70,false,1,false);
        glass.setBounds(0,0,120,80);Canvas frame=new Canvas();glass.draw(frame);
        check(Float.isNaN(uniform(frame.renderedNodes.get(0).renderEffect,"refractionHeight")),
                "zero-radius bubble keeps blur without undefined corner lens normals");
        glass.dispose();ChatMessageGrouping.value=0;
        BubbleSettings.values.clear();LiquidGlassSettings.refresh();
    }

    private static RuntimeShader shader(RenderEffect effect,String name){
        if(effect==null)return null;
        if(effect.shader!=null&&effect.shader.uniforms.containsKey(name))return effect.shader;
        RuntimeShader first=shader(effect.first,name);return first==null?shader(effect.second,name):first;
    }

    private static float[] vector(RenderEffect effect,String name){
        if(effect==null)return null;
        if(effect.shader!=null&&effect.shader.uniforms.containsKey(name))return effect.shader.uniforms.get(name);
        float[] first=vector(effect.first,name);return first==null?vector(effect.second,name):first;
    }

    private static void separateMaterial(View bubble) {
        BubbleLiveGlass glass = new BubbleLiveGlass(bubble, true, 24f, 8f, 70, false, 1f, false);
        glass.setBounds(0, 0, 360, 160);
        BubbleSettings.values.put(LiquidGlassSettings.REFRACTION, 150);
        LiquidGlassSettings.refresh();
        Canvas shared = new Canvas();
        glass.draw(shared);
        RenderNode layer = shared.renderedNodes.get(0);
        check(uniform(layer.renderEffect, "refractionAmount") == -36f, "default bubbles follow global edits");

        WexStore.INSTANCE.bubbleFollowsGlobal = false;
        BubbleSettings.values.put("bubble_glass_refraction", 50);
        BubbleSettings.values.put("bubble_glass_edge_width", 12);
        BubbleSettings.values.put("bubble_glass_dispersion", 40);
        BubbleSettings.values.put("bubble_glass_saturation", 80);
        BubbleSettings.values.put("bubble_glass_highlight", 0);
        LiquidGlassSettings.refreshBubble();
        Canvas local = new Canvas();
        glass.draw(local);
        check(uniform(layer.renderEffect, "refractionAmount") == -12f
                && uniform(layer.renderEffect, "refractionHeight") == 12f
                && uniform(layer.renderEffect, "chromaticAberration") == .4f
                && uniform(layer.renderEffect, "in_saturation") == .8f, "independent optics reach existing bubbles");
        check(local.shaders.isEmpty() && LiquidGlassSettings.current().highlight == 1f,
                "independent highlight only affects bubbles");
        BubbleSettings.values.put(LiquidGlassSettings.REFRACTION, 200);
        LiquidGlassSettings.refresh();
        int records = layer.beginCalls;
        glass.draw(new Canvas());
        check(layer.beginCalls == records && uniform(layer.renderEffect, "refractionAmount") == -12f,
                "global changes do not rebuild independent bubble optics");
        WexStore.INSTANCE.bubbleFollowsGlobal = true;
        LiquidGlassSettings.refreshBubble();
        glass.draw(new Canvas());
        check(uniform(layer.renderEffect, "refractionAmount") == -48f, "follow restores latest global material");
        WexStore.INSTANCE.bubbleFollowsGlobal = false;
        LiquidGlassSettings.refreshBubble();
        glass.draw(new Canvas());
        check(uniform(layer.renderEffect, "refractionAmount") == -12f, "independent choices survive switching back and forth");
        glass.dispose();
    }

    private static void componentCardMaterial(View bubble) {
        String prefix=GlassMaterialSettings.prefix("message_cards");
        WexStore.INSTANCE.flags.put(prefix+"follow_global",false);
        BubbleSettings.values.put(prefix+"refraction",120);
        GlassMaterialSettings.refresh();
        BubbleLiveGlass card=new BubbleLiveGlass(bubble,true,24f,8f,70,false,1f,true).material("message_cards");
        card.setBounds(0,0,360,160);Canvas canvas=new Canvas();card.draw(canvas);
        RenderNode layer=canvas.renderedNodes.get(0);
        check(Math.abs(uniform(layer.renderEffect,"refractionAmount")+28.8f)<.001f,"message cards use their own optical profile instead of bubble override");
        WexStore.INSTANCE.flags.put(prefix+"follow_global",true);GlassMaterialSettings.refresh();card.draw(new Canvas());
        check(uniform(layer.renderEffect,"refractionAmount")==-48f,"message card follow restores global optics independently of bubble setting");
        card.dispose();
    }

    private static void senderTint(View bubble) {
        for(boolean dark:new boolean[]{false,true}) {
            for(boolean self:new boolean[]{false,true}) {
                for(boolean liquid:new boolean[]{false,true}) {
                    BubbleLiveGlass glass=new BubbleLiveGlass(bubble,liquid,24f,8f,70,dark,1f,self);
                    glass.setBounds(0,0,360,160);Canvas frame=new Canvas();glass.draw(frame);
                    int rgb=liquid && self ? (dark?0x2AA146:0x95EC69) : (dark?0x191919:0xFFFFFF);
                    check(frame.rectColors.get(0)==(70<<24|rgb),
                            "only outgoing liquid glass uses green at the configured tint strength: "+dark+"/"+self+"/"+liquid);
                    RenderNode node=frame.renderedNodes.get(0);
                    check(liquid ? uniform(node.renderEffect,"refractionAmount")==-24f
                                    : Float.isNaN(uniform(node.renderEffect,"refractionAmount")),
                            "sender tint preserves the selected glass optics");
                    BubbleGlass.current.ready=false;Canvas fallback=new Canvas();glass.draw(fallback);
                    check(fallback.rectColors.get(0)==(200<<24|rgb),"fallback retains sender color");
                    BubbleGlass.current.ready=true;glass.dispose();
                }
            }
        }
        BubbleLiveGlass clear=new BubbleLiveGlass(bubble,true,24f,8f,0,false,1f,true);
        clear.setBounds(0,0,360,160);Canvas frame=new Canvas();clear.draw(frame);
        check(frame.rectColors.get(0)>>>24==0,"zero tint setting keeps outgoing glass fully clear");
        clear.dispose();
        BubbleLiveGlass recycled=new BubbleLiveGlass(bubble,true,24f,8f,70,true,1f,true);
        recycled.setBounds(0,0,360,160);Canvas green=new Canvas();recycled.draw(green);
        recycled.setOutgoing(false);Canvas neutral=new Canvas();recycled.draw(neutral);
        check(green.rectColors.get(0)==(70<<24|0x2AA146) && neutral.rectColors.get(0)==(70<<24|0x191919),
                "rebinding the same dark glass drawable removes green on the next draw");
        check(green.renderedNodes.get(0)==neutral.renderedNodes.get(0),"tint change retains the filtered backdrop");
        recycled.dispose();
    }
}
