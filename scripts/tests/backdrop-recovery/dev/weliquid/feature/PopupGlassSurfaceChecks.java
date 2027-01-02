package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.RenderNode;
import android.view.View;

public final class PopupGlassSurfaceChecks {
    static int checks;
    static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    public static void main(String[] args) {
        RenderNode.reset();BubbleSettings.values.clear();
        View source=new View();source.x=40;source.y=80;source.width=1200;source.height=2500;
        View owner=new View();owner.x=140;owner.y=380;owner.width=400;owner.height=150;
        PopupGlassSurface surface=new PopupGlassSurface(owner,source);
        surface.configure(false,1f);surface.setBounds(0,0,400,150);
        Canvas first=new Canvas();surface.draw(first);
        RenderNode backdrop=RenderNode.instances.stream().filter(n->n.name.equals("WeLiquid-message-menu-backdrop")).findFirst().orElseThrow();
        RenderNode glass=RenderNode.instances.stream().filter(n->n.name.equals("WeLiquid-liquid-background")).findFirst().orElseThrow();
        check(source.windowToken!=owner.windowToken && source.drawCalls==1 && owner.drawCalls==0,"capture separate chat window, never popup itself");
        check(backdrop.content().contains("translate:-76.0,-276.0"),"screen origin difference applied to expanded backdrop");
        check(glass.content().toString().contains("translate:0.0,0.0"),"expanded source and optical region align");
        int effectCount=glass.successfulEffectSets;surface.draw(new Canvas());
        check(source.drawCalls==1,"unchanged popup frame reuses recording");
        source.content="new-message";surface.invalidateBackdrop();surface.draw(new Canvas());
        check(source.drawCalls==2 && backdrop.content().contains("content:new-message"),"stationary menu updates on host changes");
        check(glass.successfulEffectSets==effectCount,"source update keeps installed effects");
        owner.y+=30;surface.updatePosition();surface.draw(new Canvas());
        check(backdrop.content().contains("translate:-76.0,-306.0"),"popup movement samples new screen area");
        source.failDraws=1;surface.invalidateBackdrop();Canvas failed=new Canvas();surface.draw(failed);
        check(failed.renderedNodes.isEmpty() && failed.rectColors.get(0)==0xFFF7F7F7,"capture failure uses readable opaque fallback without stale pixels");
        surface.invalidateBackdrop();surface.draw(new Canvas());
        check(backdrop.hasDisplayList(),"next host frame recovers from capture failure");
        int captures = source.drawCalls;
        glass.discardDisplayList();
        Canvas restoredLens = new Canvas();
        surface.draw(restoredLens);
        check(glass.hasDisplayList() && !restoredLens.renderedNodes.isEmpty() && source.drawCalls == captures,
                "restoring a dropped lens reuses the same sample");
        backdrop.discardDisplayList();
        Canvas restoredSource = new Canvas();
        surface.draw(restoredSource);
        check(backdrop.hasDisplayList() && !restoredSource.renderedNodes.isEmpty() && source.drawCalls == captures + 1,
                "restoring a dropped backdrop needs no movement or state change");
        Canvas software=new Canvas();software.hardwareAccelerated=false;surface.draw(software);
        check(software.renderedNodes.isEmpty(),"software canvas does not draw hardware nodes");
        source.attached=false;Canvas detached=new Canvas();surface.draw(detached);
        check(detached.renderedNodes.isEmpty(),"detached chat source cannot display stale capture");
        source.attached=true;
        BubbleSettings.values.put(NavigationBarFeature.KEY_EFFECT,ChatGlassSurface.PLAIN);
        surface.configure(true,1f);Canvas plain=new Canvas();surface.draw(plain);
        check(plain.renderedNodes.isEmpty() && plain.rectColors.get(0)==0xFF191919,"plain mode and dark fallback share configured palette");
        surface.dispose();surface.dispose();
        check(!backdrop.hasDisplayList() && !glass.hasDisplayList(),"dispose releases source and filtered display lists");
        View same=new View();PopupGlassSurface recursive=new PopupGlassSurface(same,same);
        recursive.configure(false,1f);recursive.setBounds(0,0,200,80);recursive.draw(new Canvas());
        check(same.drawCalls==0,"same-window root guarded against self capture");recursive.dispose();
        int before=source.drawCalls;
        class Sheet extends PopupGlassSurface {
            boolean available;
            Sheet(View panel,View host){super(panel,host);}
            @Override boolean record(View host,android.graphics.RecordingCanvas c){return available;}
        }
        Sheet sheet=new Sheet(owner,source);
        sheet.configure(false,1f,true);sheet.setBounds(0,0,400,150);
        Canvas waiting=new Canvas();sheet.draw(waiting);
        check(waiting.renderedNodes.isEmpty(),"no transparent or stale frame while awaiting snapshot");
        sheet.available=true;sheet.invalidateBackdrop();Canvas loaded=new Canvas();sheet.draw(loaded);
        check(!loaded.renderedNodes.isEmpty(),"sheet uses glass even when message menu is plain");
        check(source.drawCalls==before,"sheet never replays host view hierarchy");
        sheet.dispose();
        System.out.println("GREEN popup glass: "+checks+" assertions (GPU command checks)");
    }
}
