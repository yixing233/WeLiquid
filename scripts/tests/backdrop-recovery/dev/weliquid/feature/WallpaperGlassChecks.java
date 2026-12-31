package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.widget.ImageView;

/** Shared wallpaper filtering, asynchronous publication and source lifetime. */
public final class WallpaperGlassChecks {
    private static int checks;
    private static final RectF CARD = new RectF(0, 0, 900, 120);

    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    private static Canvas paint(WallpaperGlass glass) {
        Canvas canvas = new Canvas();
        check(glass.paint(canvas, CARD, null), "wallpaper glass paints");
        return canvas;
    }

    public static void main(String[] args) {
        BubbleSettings.values.put(NavigationBarFeature.KEY_EFFECT, 1);
        BubbleSettings.values.put(NavigationBarFeature.KEY_BLUR, 18);
        GlassMaterialSettings.refresh();
        ImageView image = new ImageView();
        image.width = 1080;
        image.height = 2400;
        image.setImageDrawable(new ColorDrawable(0xff123456));
        WallpaperUnderlay.image = image;
        View first = new View(), second = new View();
        first.width = second.width = 900;
        first.height = second.height = 120;
        first.y = 200;
        second.y = 400;
        WallpaperGlass a = new WallpaperGlass(first, "page_cards", 16, false);
        WallpaperGlass b = new WallpaperGlass(second, "page_cards", 16, false);
        paint(a);
        BubbleWallpaperTexture initial = BubbleWallpaperTexture.pending;
        check(initial != null, "first card starts a shared GPU texture");
        int recordings = image.drawCalls;
        paint(b);
        check(initial == BubbleWallpaperTexture.pending && image.drawCalls == recordings,
                "second card reuses the same source and filter");
        check(RenderNode.instances.stream().filter(n -> n.name.equals("WeLiquid-filtered-wallpaper")).count() == 1,
                "one filtered node per wallpaper");

        initial.result = new Shader();
        image.getViewTreeObserver().dispatchOnPreDraw();
        check(first.invalidations == 1 && second.invalidations == 1, "ready texture repaints both visible rows");
        check(paint(a).shaders.contains(initial.result) && paint(b).shaders.contains(initial.result),
                "both rows sample the immutable GPU texture");
        image.getViewTreeObserver().dispatchOnPreDraw();
        check(first.invalidations == 1 && second.invalidations == 1, "stationary rows stop invalidating");
        int layerRecordings = RenderNode.instances.stream().mapToInt(n -> n.beginCalls).sum();
        first.y += 80;
        image.getViewTreeObserver().dispatchOnPreDraw();
        paint(a);
        check(first.invalidations == 2 && second.invalidations == 1, "scroll only repaints the moved row");
        check(image.drawCalls == recordings && RenderNode.instances.stream().mapToInt(n -> n.beginCalls).sum() == layerRecordings,
                "scrolling reuses the source, blur and row recording");
        first.x = image.width;
        image.getViewTreeObserver().dispatchOnPreDraw();
        check(first.invalidations == 2, "offscreen tab gets no redraw");
        first.x = 0;

        image.imageAlpha = 100;
        Canvas changedAlpha = paint(a);
        BubbleWallpaperTexture alphaTexture = BubbleWallpaperTexture.pending;
        check(alphaTexture != initial && !changedAlpha.shaders.contains(initial.result), "opacity change replaces the shared texture");
        alphaTexture.result = new Shader();
        check(paint(b).shaders.contains(alphaTexture.result), "other rows use the updated opacity");

        BubbleSettings.values.put(NavigationBarFeature.KEY_BLUR, 22);
        GlassMaterialSettings.refresh();
        Canvas changedMaterial = paint(a);
        BubbleWallpaperTexture materialTexture = BubbleWallpaperTexture.pending;
        check(materialTexture != alphaTexture && !changedMaterial.shaders.contains(alphaTexture.result),
                "material refresh discards the previous filter");
        alphaTexture.result = new Shader();
        check(!paint(b).shaders.contains(alphaTexture.result), "late completion cannot publish an obsolete filter");
        materialTexture.result = new Shader();
        check(paint(a).shaders.contains(materialTexture.result), "new material texture is sampled");

        image.width = 1000;
        paint(a);
        check(BubbleWallpaperTexture.pending != materialTexture, "window resize rebuilds shared texture");
        image.detach();
        check(image.getViewTreeObserver().listenerCount() == 0, "source detach removes pre-draw observer");
        image.attach();
        paint(a);
        check(image.getViewTreeObserver().listenerCount() == 1, "reattachment restores one observer");

        a.release();
        check(image.attachListenerCount() == 1, "remaining card keeps the shared source alive");
        b.release();
        check(image.attachListenerCount() == 0 && image.getViewTreeObserver().listenerCount() == 0,
                "last release removes source listeners");
        check(RenderNode.instances.stream().noneMatch(RenderNode::hasDisplayList), "last release discards GPU display lists");
        a.release();
        b.release();

        WallpaperGlass software = new WallpaperGlass(first, "page_cards", 16, false);
        Canvas canvas = new Canvas();
        canvas.hardwareAccelerated = false;
        check(!software.paint(canvas, CARD, null) && image.attachListenerCount() == 0, "software canvas keeps the fallback");
        software.release();
        BubbleSettings.values.remove(NavigationBarFeature.KEY_BLUR);
        GlassMaterialSettings.refresh();
        paint(a);
        BubbleWallpaperTexture.pending.result = new Shader();
        paint(a);
        BubbleSettings.values.put(NavigationBarFeature.KEY_EFFECT, ChatGlassSurface.PLAIN);
        GlassMaterialSettings.refresh();
        check(!a.paint(new Canvas(), CARD, null), "plain material uses the native fill");
        int previous = first.invalidations;
        for (int i = 0; i < 4; i++) image.getViewTreeObserver().dispatchOnPreDraw();
        check(first.invalidations == previous && image.getViewTreeObserver().listenerCount() == 0,
                "switching to plain removes the source and stops idle invalidations");
        System.out.println("GREEN shared wallpaper glass: " + checks + " assertions");
    }
}

class WallpaperUnderlay {
    static ImageView image;
    static ImageView find(View view) { return image; }
}

class DiscoverPageCards {
    static boolean localWallpaper(View page, View image) { return false; }
    static class CardRippleDrawable extends ColorDrawable {
        CardRippleDrawable() { super(0); }
    }
}
