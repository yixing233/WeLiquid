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
        nativePaymentColors();
        nativePaymentOutline();
        packetArtworkOpacity();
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

    private static android.view.ViewGroup paymentCover(boolean packet) {
        android.view.ViewGroup cover = new android.view.ViewGroup();
        cover.id = 0x7f090f51;
        View icon = packet ? new android.widget.ImageView() : new View();
        icon.id = packet ? 0x7f0905a9 : 0x7f0905cb;
        cover.add(icon);
        View title = new View();
        title.id = packet ? 0x7f0905b6 : 0x7f0905ce;
        cover.add(title);
        return cover;
    }

    private static RenderNode latestPaymentMaterial() {
        return RenderNode.instances.stream().filter(node -> node.name.equals("WeLiquid-payment-background"))
                .reduce((first, last) -> last).orElseThrow();
    }

    private static void nativePaymentColors() {
        BubbleSettings.values.clear();
        LiquidGlassSettings.refresh();
        for (boolean outgoing : new boolean[]{false, true}) {
            for (int nativeColor : new int[]{0xFFFA9D3B, 0xFFF9D4A8, 0xFF905C2A}) {
                android.view.ViewGroup cover = paymentCover(false);
                android.graphics.drawable.ColorDrawable original = new android.graphics.drawable.ColorDrawable(nativeColor);
                cover.setBackground(original);
                BubbleLiveGlass glass = new BubbleLiveGlass(cover, true, 24, 8, 70, false, 1, outgoing);
                cover.setBackground(glass);
                glass.setBounds(0, 0, cover.width, cover.height);
                Canvas frame = new Canvas();
                glass.draw(frame);
                RenderNode material = latestPaymentMaterial();
                String recorded = material.content().toString();
                check(recorded.contains("color:" + Integer.toHexString(nativeColor)), "transfer records its actual native state color");
                check(recorded.contains("wallpaper-only") && frame.renderedNodes.contains(material), "native background and refracted wallpaper reach one material");
                check(material.renderEffect.shader.source.contains("mix(color, wallpaper, transmission)")
                                && material.renderEffect.shader.source.contains("original.a"),
                        "glass is derived from native artwork with its own alpha mask");
                int records = material.beginCalls;
                glass.draw(new Canvas());
                check(material.beginCalls == records, "stationary native payment material is cached");
                glass.setOutgoing(!outgoing);
                glass.draw(new Canvas());
                check(material.beginCalls == records && original.getColor() == nativeColor, "sender tint cannot recolor a transfer");
                Canvas software = new Canvas();
                software.hardwareAccelerated = false;
                glass.draw(software);
                check(software.operations.contains("content:color:" + Integer.toHexString(nativeColor)), "software fallback retains native color");
                cover.setBackground(original);
                glass.dispose();
                check(original.getCallback() == cover && !material.hasDisplayList(), "restoration retains host callback and releases GPU material");
            }
        }

        android.view.ViewGroup cover = paymentCover(false);
        android.graphics.drawable.ColorDrawable original = new android.graphics.drawable.ColorDrawable(0xFFFA9D3B) {
            @Override public boolean isStateful() { return true; }
            @Override protected boolean onStateChange(int[] state) {
                setColor(state.length > 0 ? 0xFFF9D4A8 : 0xFFFA9D3B);
                return true;
            }
            @Override protected boolean onLevelChange(int level) { setColor(0xFF905C2A); return true; }
        };
        cover.setBackground(original);
        BubbleLiveGlass glass = new BubbleLiveGlass(cover, true, 24, 8, 70, false, 1, true);
        cover.setBackground(glass);
        glass.setBounds(0, 0, cover.width, cover.height);
        glass.draw(new Canvas());
        RenderNode material = latestPaymentMaterial();
        int records = material.beginCalls;
        check(glass.isStateful() && glass.setState(new int[]{1}), "host drawable state passes through glass");
        glass.draw(new Canvas());
        check(material.beginCalls == records + 1 && material.content().toString().contains("color:fff9d4a8"), "received state refreshes the cached native color");
        glass.setLevel(2);
        glass.draw(new Canvas());
        check(material.content().toString().contains("color:ff905c2a"), "native drawable level changes update the glass surface");
        BubbleGlass.current.ready = false;
        Canvas unavailable = new Canvas();
        glass.draw(unavailable);
        check(unavailable.operations.contains("content:color:ff905c2a") && unavailable.renderedNodes.isEmpty(), "missing wallpaper uses current native artwork");
        BubbleGlass.current.ready = true;
        BubbleLiveGlass replacement = new BubbleLiveGlass(cover, true, 24, 8, 90, true, 1, false);
        cover.setBackground(replacement);
        glass.dispose();
        replacement.setBounds(0, 0, cover.width, cover.height);
        replacement.draw(new Canvas());
        check(latestPaymentMaterial().content().toString().contains("color:ff905c2a"), "settings refresh unwraps native background instead of nesting glass");
        replacement.dispose();
        check(original.getCallback() == null, "discarded payment wrapper releases its native callback");

        android.view.ViewGroup packet = paymentCover(true);
        android.graphics.drawable.ColorDrawable packetBackground = new android.graphics.drawable.ColorDrawable(0xFFF5584B);
        android.widget.ImageView icon = packet.findViewById(0x7f0905a9);
        android.graphics.drawable.ColorDrawable artwork = new android.graphics.drawable.ColorDrawable(0xFFFFDD77);
        icon.setImageDrawable(artwork);
        packet.setBackground(packetBackground);
        BubbleLiveGlass packetGlass = new BubbleLiveGlass(packet, true, 24, 8, 70, false, 1, false);
        packet.setBackground(packetGlass);
        packetGlass.setBounds(0, 0, packet.width, packet.height);
        packetGlass.draw(new Canvas());
        check(latestPaymentMaterial().content().toString().contains("color:fff5584b"), "red packet retains its own native background color");
        check(icon.getDrawable() != artwork, "red packet icon retains the existing artwork glass effect");
        packet.setBackground(packetBackground);
        packetGlass.dispose();
        check(icon.getDrawable() == artwork && artwork.getCallback() == icon, "red packet artwork and callback restore on disposal");
        check(BubbleGlass.released(), "all native payment materials release their shared backdrops");
    }

    private static void nativePaymentOutline() {
        WexStore.INSTANCE.bubbleFollowsGlobal = true;
        LiquidGlassSettings.refreshBubble();
        for (boolean packet : new boolean[]{false, true}) {
            for (float density : new float[]{1f, 3f}) {
                android.view.ViewGroup cover = paymentCover(packet);
                cover.setBackground(new android.graphics.drawable.ColorDrawable(0xFFF9D4A8));
                BubbleLiveGlass glass = new BubbleLiveGlass(cover, true, 24f * density, 8f * density,
                        70, false, density, true);
                cover.setBackground(glass);
                glass.setBounds(0, 0, cover.width, cover.height);
                for (int group : new int[]{0, 2, 3, 1, 0}) {
                    ChatMessageGrouping.value = group;
                    float radius = Math.min(24f * density, Math.min(cover.width, cover.height) / 2f);
                    float top = ChatMessageGrouping.top(group, radius, density);
                    float bottom = ChatMessageGrouping.bottom(group, radius, density);
                    Canvas frame = new Canvas();
                    glass.draw(frame);
                    check(!frame.clipRadii.isEmpty(), "payment material keeps the existing bubble outline");
                    float[] clip = frame.clipRadii.get(0);
                    check(clip[0] == top && clip[2] == top && clip[4] == bottom && clip[6] == bottom,
                            "native material follows grouped bubble corners");
                    check(frame.operations.indexOf("clip") < frame.operations.indexOf("node:"
                                    + latestPaymentMaterial().id + ":" + latestPaymentMaterial().content()),
                            "native surface is clipped before drawing the payment material");
                    check(!frame.shaders.isEmpty(), "payment material retains the existing border highlight");
                    RuntimeShader rim = (RuntimeShader)frame.shaders.get(0);
                    float[] rimCorners = rim.uniforms.get("cornerRadii");
                    check(rimCorners[0] == top && rimCorners[1] == top
                                    && rimCorners[2] == bottom && rimCorners[3] == bottom,
                            "existing highlight border matches the native material clipping");
                    check(latestPaymentMaterial().content().stream().anyMatch(operation -> operation.startsWith("scale:")),
                            "native corners and tail stay outside the recorded inner surface");
                    Canvas software = new Canvas();
                    software.hardwareAccelerated = false;
                    glass.draw(software);
                    check(software.clipRadii.get(0)[0] == top && software.clipRadii.get(0)[4] == bottom,
                            "software fallback keeps the same grouped outline");
                    check(software.operations.stream().anyMatch(operation -> operation.startsWith("scale:")),
                            "software fallback also excludes native border and tail");
                }
                glass.dispose();
            }
        }
        ChatMessageGrouping.value = 0;
        check(BubbleGlass.released(), "outline handling releases all payment backdrops");
    }

    private static void packetArtworkOpacity() {
        android.view.ViewGroup cover = paymentCover(true);
        cover.setBackground(new android.graphics.drawable.ColorDrawable(0xFFF9D4A8));
        android.widget.ImageView icon = cover.findViewById(0x7f0905a9);
        android.graphics.drawable.Drawable original = new android.graphics.drawable.Drawable() {
            @Override public void draw(Canvas canvas) { canvas.mark("packet-alpha:" + getAlpha()); }
        };
        icon.setImageDrawable(original);
        icon.setImageAlpha(128);
        BubbleLiveGlass glass = new BubbleLiveGlass(cover, true, 24, 8, 70, false, 1, false);
        cover.setBackground(glass);
        glass.setBounds(0, 0, cover.width, cover.height);
        glass.draw(new Canvas());
        android.graphics.drawable.Drawable wrapped = icon.getDrawable();
        for (int alpha : new int[]{128, 64, 0, 192, 255}) {
            icon.setImageAlpha(alpha);
            Canvas frame = new Canvas();
            wrapped.draw(frame);
            RenderNode material = frame.renderedNodes.get(0);
            check(material.content().contains("content:packet-alpha:" + alpha),
                    "image alpha refreshes native packet recording at " + alpha);
            check(frame.operations.stream().noneMatch(operation -> operation.startsWith("alpha:")),
                    "packet image alpha is applied once inside the original artwork");
            check(wrapped.getAlpha() == alpha && original.getAlpha() == alpha,
                    "packet wrapper reports the actual native opacity");
            float[] transmission = vector(material.renderEffect, "transmissionRange");
            check(transmission != null && transmission[0] == .02f && transmission[1] == .02f,
                    "packet keeps low wallpaper transmission to preserve native red and gold");
            check(material.content().stream().noneMatch(operation -> operation.equals("rect:" + (35 << 24 | 0xFFFFFF))),
                    "packet wallpaper source has no white tint veil");
            int records = material.beginCalls;
            wrapped.draw(new Canvas());
            check(material.beginCalls == records, "unchanged packet opacity reuses its recording");
            Canvas software = new Canvas();
            software.hardwareAccelerated = false;
            wrapped.draw(software);
            check(software.operations.contains("content:packet-alpha:" + alpha),
                    "software packet fallback uses the same native opacity");
            BubbleGlass.current.ready = false;
            Canvas unavailable = new Canvas();
            wrapped.draw(unavailable);
            check(unavailable.operations.contains("content:packet-alpha:" + alpha) && unavailable.renderedNodes.isEmpty(),
                    "missing wallpaper preserves packet opacity and artwork");
            BubbleGlass.current.ready = true;
        }
        float[] backgroundTransmission = vector(latestPaymentMaterial().renderEffect, "transmissionRange");
        check(backgroundTransmission != null && backgroundTransmission[0] == .10f && backgroundTransmission[1] == .08f,
                "packet icon tuning preserves the cover native color transmission");
        icon.setImageAlpha(96);
        glass.dispose();
        check(icon.getDrawable() == original && original.getAlpha() == 96 && original.getCallback() == icon,
                "packet disposal restores the artwork with current host image opacity");
        check(BubbleGlass.released(), "packet opacity handling releases all backdrop references");
    }
}
