package dev.weliquid.feature;

import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.RectF;
import android.graphics.RenderNode;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import com.tencent.mm.dynamicbackground.view.DynamicBackgroundGLSurfaceView;
import com.tencent.mm.dynamicbackground.view.GradientColorBackgroundView;
import com.tencent.mm.plugin.multitask.ui.bg.DynamicBgContainer;
import com.tencent.mm.ui.conversation.MainUIView;

/**
 * Host-JVM contract for the chat card material: it must reuse the bottom-bar keys, sample the
 * sibling content through the real sampler, and degrade to the previous solid card on every
 * environment it cannot handle.
 */
public final class ChatGlassSurfaceChecks {
    private static int assertions;

    public static void main(String[] args) {
        RenderNode.reset();
        modeKeys();
        liquidDrawsTheRealBackdrop();
        conversationWallpaperCannotReplaceList();
        plainAndSoftwareFallbacks();
        missingContentFallsBack();
        translucentHostFallsBack();
        releaseIsIdempotent();
        nestedConsumerExcludesItsBranch();
        independentPillLayers();
        animatedPillsKeepRecordedBackdrops();
        toolbarPillsShareChatBackdrop();
        explicitConsumerSourceIsExcluded();
        notificationBackdropCoversCard();
        sharedHeaderBackdrop();
        compactHeaderStrip();
        chatSurfaceScan();
        isolatedEmojiFrames();
        combinedRow();
        combinedToolbar();
        pinnedStack();
        System.out.println("GREEN chat glass surface: " + assertions
                + " assertions (shared keys, backdrop wiring, plain/software/structure fallbacks, idempotent release)");
    }

    private static void pinnedStack() {
        Tree tree = new Tree();
        ViewGroup anchor = new ViewGroup();
        anchor.width = 400; anchor.height = 156; anchor.y = 100;
        tree.host.add(anchor);
        View front = new View(), rear = new View();
        anchor.add(front); anchor.add(rear);
        front.x = 12; front.y = 100; rear.x = 24; rear.y = 115;
        ChatGlassSurface group = new ChatGlassSurface(anchor).material("chat_header");
        group.pinnedStack(24, () -> {front.invalidate(); rear.invalidate();});
        ChatGlassSurface a = new ChatGlassSurface(front, anchor).material("chat_header");
        ChatGlassSurface b = new ChatGlassSurface(rear, anchor).material("chat_header");
        a.pinnedSource(group); b.pinnedSource(group);
        a.configure(0xffeeeeee, 30, 3, false, ChatGlassSurface.LIQUID, 8);
        b.configure(0xffeeeeee, 28, 3, false, ChatGlassSurface.FROSTED, 12);
        a.setBounds(0, 0, 376, 120); b.setBounds(0, 0, 352, 120);
        Canvas back = new Canvas(), face = new Canvas();
        b.draw(back); a.draw(face);
        check(tree.content.drawCalls == 1 && back.renderedNodes.size() == 1 && face.renderedNodes.size() == 1,
                "pinned sheets capture once, with their own lenses");
        check(back.operations.contains("translate:-24.0,-15.0") && face.operations.contains("translate:-12.0,0.0"),
                "both child offsets restored");
        int before = front.invalidations;
        for (int i = 0; i < 120; i++) {
            group.sharedSampler().onPreDraw(); a.draw(new Canvas()); b.draw(new Canvas());
        }
        check(tree.content.drawCalls == 1 && before == front.invalidations && before == rear.invalidations,
                "stationary stack neither redraws itself nor resamples");
        group.refresh();
        check(front.invalidations == before + 1 && rear.invalidations == before + 1, "scroll wakes both sheets");
        a.draw(new Canvas()); b.draw(new Canvas());
        check(tree.content.drawCalls == 2, "one refreshed capture for both sheets");
        front.y += 6;
        Canvas motion = new Canvas(); a.draw(motion);
        check(motion.operations.contains("translate:-12.0,-6.0") && tree.content.drawCalls == 2,
                "fold animation moves only the sample window");
        anchor.height = 440;
        rear.y = 420;
        group.refresh();
        a.draw(new Canvas()); b.draw(new Canvas());
        check(tree.content.drawCalls == 3, "expanded stack reserves both ends before the first capture");
        b.stop();
        a.draw(new Canvas());
        check(tree.content.drawCalls == 3, "one sheet can detach without tearing down the other");
        a.stop(); group.stop();
        check(!face.renderedNodes.get(0).hasDisplayList(), "sheet releases its own filter");
    }

    private static void combinedToolbar() {
        Tree tree = new Tree();
        ChatGlassSurface glass = tree.glass.material("chat_toolbar");
        glass.configure(0xFFF7F7F7, 24, 3, false, ChatGlassSurface.LIQUID, 8);
        RectF[] chips = new RectF[8];
        for (int i = 0; i < chips.length; i++) chips[i] = new RectF(i * 80 - 12, 0, i * 80 + 60, 48);
        Canvas frame = new Canvas();
        check(glass.drawToolbar(frame, chips, 5) && frame.renderedNodes.size() == 1, "five chips share one filter");
        RenderNode node = frame.renderedNodes.get(0);
        android.graphics.RuntimeShader lens = node.renderEffect.first.shader;
        check(lens.uniforms.get("pill7")[0] == lens.uniforms.get("pill4")[0]
                && lens.uniforms.get("chipRadius")[0] == 12, "unused lens slots repeat the last chip");
        Canvas capture = new Canvas();
        glass.sharedSampler().draw(capture);
        check(!capture.renderedNodes.get(0).compositing, "single toolbar filter skips intermediate layer");
        glass.refresh();
        check(glass.drawToolbar(new Canvas(), chips, 5) && node.successfulEffectSets == 1, "scroll keeps shader");
        check(glass.drawToolbar(new Canvas(), chips, 4) && node.successfulEffectSets == 2
                && lens.uniforms.get("pill7")[0] == lens.uniforms.get("pill3")[0], "visible chip count updates");
        chips[1].left = 50;
        check(!glass.drawToolbar(new Canvas(), chips, 4), "overlap falls back");
        glass.stop();
        check(!node.hasDisplayList(), "release toolbar filter");
    }

    private static void combinedRow() {
        Tree tree = new Tree();
        ChatGlassSurface glass = tree.glass.material("chat_footer");
        glass.configure(0xFFF7F7F7, 24, 3, false, ChatGlassSurface.LIQUID, 8);
        RectF a = new RectF(0, 0, 60, 60), b = new RectF(70, 0, 330, 60), c = new RectF(340, 0, 400, 60);
        Canvas frame = new Canvas();
        check(glass.drawRow(frame, a, 30, null, b, 20, null, c, 30, null), "batch a stable row");
        check(frame.renderedNodes.size() == 1, "one filter for three buttons");
        RenderNode row = frame.renderedNodes.get(0);
        android.graphics.RuntimeShader lens = row.renderEffect.first.shader;
        check(lens.source.contains("float2 offset = pill.xy") && !lens.source.contains("uniform float2 size;")
                && lens.uniforms.get("pill1")[2] == 130 && lens.uniforms.get("radii")[1] == 10,
                "per-pill coordinates and radius in half-resolution lens");
        for (int i = 0; i < 40; i++) {
            glass.refresh();
            Canvas next = new Canvas();
            check(glass.drawRow(next, a, 30, null, b, 20, null, c, 30, null)
                    && next.renderedNodes.size() == 1 && next.renderedNodes.get(0) == row
                    && row.successfulEffectSets == 1, "scroll reuses one row effect");
        }
        b.left += 4;
        check(glass.drawRow(new Canvas(), a, 30, null, b, 19, null, c, 30, null)
                && row.successfulEffectSets == 2 && lens.uniforms.get("pill1")[2] == 128,
                "changing middle pill alone updates lens");
        b.left = 50;
        Canvas fallback = new Canvas();
        check(!glass.drawRow(fallback, a, 30, null, b, 20, null, c, 30, null)
                && fallback.renderedNodes.isEmpty(), "overlap left for individual draws");
        glass.stop();
        check(!row.hasDisplayList(), "row released");
    }

    private static void isolatedEmojiFrames() {
        ViewGroup chat = new ViewGroup(), row = new ViewGroup();
        View overlay = new View(), message = new View();
        View emoji = new com.tencent.mm.pluginsdk.ui.emoji.ChattingEmojiView();
        chat.add(row); chat.add(overlay); row.add(emoji); row.add(message);
        chat.height = row.height = 1200;
        emoji.y = 800; emoji.height = 100;
        ViewBackdropSampler sampler = new ViewBackdropSampler(chat, overlay);
        sampler.chatStrip(true, true);
        sampler.start();
        Canvas canvas = new Canvas();
        android.graphics.Rect band = new android.graphics.Rect(0,0,300,100);
        check(sampler.prepare(canvas, band), "initial chat strip");
        int initial = overlay.invalidations;
        for (int i = 0; i < 30; i++) {
            chat.dirty = row.dirty = emoji.dirty = true;
            sampler.onPreDraw();
            check(sampler.prepare(canvas, band), "valid source during independent emoji animation");
            chat.dirty = row.dirty = emoji.dirty = false;
            sampler.onPreDraw();
        }
        check(overlay.invalidations <= initial + 1 && chat.drawCalls <= 2,
                "a stationary emoji outside the strip does not recapture the whole chat on every tick");
        for (int i = 0; i < 4; i++) {
            int previous = chat.drawCalls;
            chat.dirty = row.dirty = emoji.dirty = true;
            message.dirty = i == 0;
            row.layoutRequested = i == 1;
            if (i == 2) sampler.sourceContentChanged();
            if (i == 3) emoji.y = 120;
            sampler.onPreDraw();
            check(sampler.prepare(canvas, band) && chat.drawCalls == previous + 1,
                    "other updates, layout, scroll and blur overscan all refresh the strip " + i);
            chat.dirty = row.dirty = emoji.dirty = message.dirty = row.layoutRequested = false;
            sampler.onPreDraw();
        }
        sampler.stop();
    }

    private static void chatSurfaceScan() {
        ViewGroup chat = new ViewGroup();
        View overlay = new View();
        chat.add(overlay);
        int[] queries = {0};
        ViewGroup rows = new ViewGroup();
        chat.add(rows);
        for (int i = 0; i < 200; i++) rows.add(new View() {
            @Override public boolean getGlobalVisibleRect(android.graphics.Rect out) {
                queries[0]++;
                return super.getGlobalVisibleRect(out);
            }
        });
        ViewBackdropSampler sampler = new ViewBackdropSampler(chat, overlay);
        sampler.chatStrip(true, true);
        sampler.start();
        Canvas canvas = new Canvas();
        android.graphics.Rect band = new android.graphics.Rect(0,0,300,100);
        check(sampler.prepare(canvas, band) && queries[0] == 0,
                "ordinary chat rows need no per-child window geometry for the surface check");
        android.view.TextureView video = new android.view.TextureView();
        rows.add(video);
        check(!sampler.prepare(canvas, band) && sampler.reason() == ViewBackdropSampler.Reason.SURFACE,
                "same-frame insertion still blocks a cached strip");
        video.y = 140;
        check(sampler.prepare(canvas, band), "video outside the requested band is safe");
        video.y = 0;
        rows.alpha = 0f;
        check(sampler.prepare(canvas, band), "a transparent branch still excludes its video");
        rows.alpha = 1f;
        rows.children.remove(video);
        while (rows.getChildCount() < 800) rows.add(new View());
        check(!sampler.prepare(canvas, band) && sampler.reason() == ViewBackdropSampler.Reason.TREE_BUDGET,
                "large chat trees keep the original relevant-node budget");
        rows.y = 140;
        check(sampler.prepare(canvas, band), "large clipped branches outside the strip are pruned");
        sampler.stop();
    }

    private static void compactHeaderStrip() {
        Tree tree = new Tree();
        tree.host.height = tree.content.height = 2670;
        tree.host.getResources().getDisplayMetrics().density = 3;
        tree.consumer.y = 0;
        tree.glass.material("chat_header");
        tree.glass.configure(0xFFF7F7F7, 24, 3, false, ChatGlassSurface.LIQUID, 8);
        ViewBackdropSampler band = tree.glass.sharedSampler();
        Canvas frame = new Canvas();
        check(band.prepare(frame, new android.graphics.Rect(0, 0, 400, 342)), "header gradient ready");
        check(band.prepare(frame, new android.graphics.Rect(0, 60, 400, 369)), "lens padding inside gradient reserve");
        band.draw(frame);
        RenderNode input = frame.renderedNodes.get(0);
        check(tree.content.drawCalls == 1 && input.bottom >= 185 && input.bottom <= 256,
                "tall display reserves the gradient and lens once without a quarter-screen strip");
        check(band.prepare(frame, new android.graphics.Rect(0, 60, 400, 600))
                && tree.content.drawCalls == 2, "a larger real request still expands the capture");
        tree.glass.stop();
    }

    private static void sharedHeaderBackdrop() {
        Tree tree = new Tree();
        tree.glass.material("chat_header");
        tree.glass.configure(0xFFF7F7F7, 24f, 3f, false, ChatGlassSurface.LIQUID, 8);
        Canvas frame = new Canvas();
        ViewBackdropSampler band = tree.glass.sharedSampler();
        check(band.prepare(frame, new android.graphics.Rect(0, 0, 400, 80)), "band records chat backdrop");
        tree.glass.draw(frame);
        check(tree.content.drawCalls == 1 && frame.renderedNodes.get(0).content().contains("scale:0.5,0.5"),
                "chat pills reuse the gradient capture with reduced blur input");
        Canvas strip = new Canvas(); band.draw(strip);
        RenderNode input = strip.renderedNodes.get(0);
        check(input.compositing && input.right == 200 && input.bottom < 400 && input.content().contains("scale:0.5,0.5")
                && strip.operations.contains("scale:2.0,2.0"),
                "chat capture flattens the requested strip and restores consumer coordinates");
        tree.glass.configure(0xFFF7F7F7, 24f, 3f, false, ChatGlassSurface.LIQUID, 0);
        Canvas sharp = new Canvas(); tree.glass.draw(sharp);
        check(!sharp.renderedNodes.get(0).content().contains("scale:0.5,0.5"), "sharp glass stays full size");
        Canvas full = new Canvas(); band.draw(full);
        check(full.renderedNodes.get(0).bottom == 800 && !full.operations.contains("scale:2.0,2.0"),
                "switching to sharp glass restores full capture coordinates");
        tree.glass.stop();
    }

    private static void explicitConsumerSourceIsExcluded() {
        Tree tree = new Tree();
        tree.glass.backdrop(tree.host, tree.host);
        tree.glass.draw(new Canvas());
        check(tree.host.drawCalls == 0 && tree.consumer.drawCalls == 0 && tree.content.drawCalls == 1,
                "explicit backdrop containing the consumer resolves to its excluded sibling");
        tree.glass.stop();
    }

    private static void notificationBackdropCoversCard() {
        Tree tree = new Tree();
        tree.consumer.y = 146;
        tree.consumer.height = 144;
        tree.content.y = 278;
        tree.content.height = 522;
        tree.glass.setBounds(0, 0, 400, 144);
        tree.glass.backdrop(tree.content, tree.content);
        Canvas opening = new Canvas();
        tree.glass.draw(opening);
        check(opening.renderedNodes.isEmpty() && tree.content.drawCalls == 0,
                "notification opening must not sample a backdrop covering only the bottom of the pill");
        check(opening.rectColors.get(0) == 0xFFF7F7F7,
                "notification opening paints the complete neutral card while the chat is inset");
        tree.content.y = 144;
        tree.content.height = 656;
        Canvas ready = new Canvas();
        tree.glass.draw(ready);
        check(!ready.renderedNodes.isEmpty() && tree.content.drawCalls == 1,
                "notification glass resumes as soon as the chat covers the pill, without a delay");
        tree.content.y = 278;
        Canvas moved = new Canvas();
        tree.glass.draw(moved);
        check(moved.renderedNodes.isEmpty(), "a partial backdrop never replays the previous glass snapshot");
        tree.content.y = 144;
        Canvas recovered = new Canvas();
        tree.glass.draw(recovered);
        check(!recovered.renderedNodes.isEmpty(), "glass recovers after the backdrop returns");
        tree.glass.stop();
    }

    private static void nestedConsumerExcludesItsBranch() {
        Tree tree = new Tree();
        ViewGroup branch = new ViewGroup();
        branch.windowToken = tree.host.windowToken;
        tree.host.children.remove(tree.consumer);
        tree.host.add(branch);
        branch.add(tree.consumer);
        Canvas canvas = new Canvas();
        tree.glass.draw(canvas);
        check(!canvas.renderedNodes.isEmpty(), "nested card samples from the ancestor's sibling");
        check(tree.host.drawCalls == 0 && branch.drawCalls == 0 && tree.consumer.drawCalls == 0,
                "ancestor sampling excludes the complete consumer branch");
        check(tree.content.drawCalls == 1, "nested card records the actual list");
        tree.glass.stop();
    }

    private static void independentPillLayers() {
        Tree tree = new Tree();
        tree.glass.setBounds(0, 0, 60, 60);
        tree.glass.draw(new Canvas());
        tree.glass.setBounds(80, 0, 240, 60);
        tree.glass.draw(new Canvas());
        tree.glass.setBounds(300, 0, 360, 60);
        tree.glass.draw(new Canvas());
        try {
            java.lang.reflect.Field field = ChatGlassSurface.class.getDeclaredField("regions");
            field.setAccessible(true);
            java.util.Map<?, ?> layers = (java.util.Map<?, ?>) field.get(tree.glass);
            check(layers.size() == 3 && new java.util.HashSet<>(layers.values()).size() == 3,
                    "three pills keep independent effect state");
            tree.glass.stop();
            check(layers.isEmpty(), "release clears all pill layers");
        } catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }

    private static void animatedPillsKeepRecordedBackdrops() {
        Tree tree = new Tree();
        RenderNode[] owners = new RenderNode[4];
        for (int frame = 0; frame < 48; frame++) {
            int shrink = frame % 24;
            if (shrink > 12) shrink = 24 - shrink;
            Canvas canvas = new Canvas();
            drawPill(tree, canvas, 0, 0, 0, 60, 60);
            drawPill(tree, canvas, 1, 80, 0, 280 - shrink, 60);
            drawPill(tree, canvas, 2, 300 - shrink, 0, 400, 60);
            boolean panelOpen = frame >= 24 && frame < 36;
            if (panelOpen) drawPill(tree, canvas, 3, 0, 65, 400, 95);
            check(canvas.renderedNodes.size() == (panelOpen ? 4 : 3),
                    "each animated pill records its sampled backdrop in frame " + frame);
            for (int slot = 0; slot < canvas.renderedNodes.size(); slot++) {
                RenderNode node = canvas.renderedNodes.get(slot);
                check(node.hasDisplayList(), "later pills must not discard an earlier pill's queued backdrop in frame "
                        + frame + ", slot " + slot);
                if (owners[slot] == null) owners[slot] = node;
                check(owners[slot] == node, "resizing a pill keeps its effect owner in slot " + slot);
                check(node.discardCalls == 0, "input transitions do not release active pill effects");
            }
            if (frame == 0) {
                check(new java.util.HashSet<>(canvas.renderedNodes).size() == 3,
                        "animated pills have distinct render nodes");
            }
        }
        check(tree.content.drawCalls == 1, "resizing independent pills shares one unchanged backdrop capture");
        tree.glass.stop();
        for (RenderNode node : owners) {
            check(!node.hasDisplayList(), "stopping the surface releases every logical region");
        }
    }

    private static void drawPill(Tree tree, Canvas canvas, int slot, int left, int top, int right, int bottom) {
        tree.glass.setBounds(left, top, right, bottom);
        tree.glass.drawRegion(canvas, slot);
    }

    private static void toolbarPillsShareChatBackdrop() {
        ViewGroup host = new ViewGroup(), footer = new ViewGroup(), toolbar = new ViewGroup();
        View chat = new View(), input = new View();
        host.background = new Drawable();
        host.width = footer.width = toolbar.width = chat.width = 1200;
        host.height = chat.height = 800;
        footer.y = toolbar.y = 690;
        footer.height = 110; toolbar.height = 38;
        host.add(chat); host.add(footer); footer.add(input); footer.add(toolbar);
        ChatGlassSurface glass = new ChatGlassSurface(toolbar, footer);
        glass.configure(0xFFF7F7F7, 16f, 1f, false, ChatGlassSurface.LIQUID, 8);
        Canvas canvas = new Canvas();
        for (int i = 0; i < 15; i++) {
            glass.setBounds(4 + i * 78, 3, 74 + i * 78, 35);
            glass.drawRegion(canvas, i);
        }
        check(chat.drawCalls == 1 && input.drawCalls == 0 && footer.drawCalls == 0,
                "nested shortcut pills share a single capture of the chat behind the footer");
        check(canvas.renderedNodes.size() == 15 && canvas.renderedNodes.stream().allMatch(RenderNode::hasDisplayList),
                "a wide window retains all fifteen effects through the end of the frame");
        glass.stop();
    }

    private static void modeKeys() {
        BubbleSettings.values.clear();
        check(ChatGlassSurface.mode() == ChatGlassSurface.LIQUID, "absent setting defaults to liquid glass like the home bar");
        check(ChatGlassSurface.blurRadiusDp(ChatGlassSurface.LIQUID) == 8, "liquid glass default blur is 8dp");
        check(ChatGlassSurface.blurRadiusDp(ChatGlassSurface.FROSTED) == 25, "frosted default blur is 25dp");
        BubbleSettings.values.put(NavigationBarFeature.KEY_EFFECT, ChatGlassSurface.FROSTED);
        BubbleSettings.values.put(NavigationBarFeature.KEY_BLUR, 30);
        check(ChatGlassSurface.mode() == ChatGlassSurface.FROSTED, "card follows nav_bar_glass_mode");
        check(ChatGlassSurface.blurRadiusDp(ChatGlassSurface.FROSTED) == 30, "card follows nav_bar_blur_radius");
        BubbleSettings.values.put(NavigationBarFeature.KEY_EFFECT, 9);
        check(ChatGlassSurface.mode() == ChatGlassSurface.LIQUID, "out-of-range mode clamps instead of asking for a fifth material");
        BubbleSettings.values.clear();
        check(ChatGlassSurface.opacity() == LiquidGlassLayer.AUTO_OPACITY, "absent opacity keeps the material default");
        check(LiquidGlassLayer.tintAlpha(LiquidGlassLayer.AUTO_OPACITY, true, 8f) == 102
                && LiquidGlassLayer.tintAlpha(LiquidGlassLayer.AUTO_OPACITY, true, 0f) == 0
                && LiquidGlassLayer.tintAlpha(LiquidGlassLayer.AUTO_OPACITY, false, 25f) == 166,
                "default tint alphas are unchanged");
        BubbleSettings.values.put(NavigationBarFeature.KEY_OPACITY, 80);
        check(ChatGlassSurface.opacity() == 80, "card follows nav_bar_surface_opacity");
        check(LiquidGlassLayer.tintAlpha(80, true, 0f) == 204 && LiquidGlassLayer.tintAlpha(0, false, 25f) == 0
                && LiquidGlassLayer.tintAlpha(100, true, 8f) == 255, "explicit opacity overrides both materials");
        BubbleSettings.values.put(NavigationBarFeature.KEY_OPACITY, 300);
        check(ChatGlassSurface.opacity() == 100, "out-of-range opacity clamps");
        BubbleSettings.values.clear();
    }

    private static void liquidDrawsTheRealBackdrop() {
        Tree tree = new Tree();
        Canvas canvas = new Canvas();
        tree.glass.draw(canvas);
        check(!canvas.renderedNodes.isEmpty(), "liquid draw publishes a sampled backdrop node");
        check(canvas.operations.contains("clip"), "the material is clipped to its round rect, never a hard square");
        check(canvas.rectColors.contains(0xF7F7F7 | (102 << 24)),
                "sampled liquid tint is 40% neutral, never the opaque card");
        check(tree.content.drawCalls == 1, "the sibling list is recorded exactly once for the first frame");
        check(tree.host.drawCalls == 0, "the card's parent is never recorded wholesale, so the card cannot capture itself");
        Outline outline = new Outline();
        tree.glass.getOutline(outline);
        check(outline.kind == Outline.ROUND_RECT && outline.radius == 24f && outline.rect.width() == 400,
                "the material reports the card's rounded outline, never a square shadow");
        Canvas next = new Canvas();
        tree.glass.draw(next);
        check(tree.content.drawCalls == 1, "an unchanged frame reuses the recorded backdrop instead of re-recording");
        check(!next.renderedNodes.isEmpty(), "the reused frame still draws the material");
        tree.glass.stop();
    }

    private static void conversationWallpaperCannotReplaceList() {
        MainUIView host = new MainUIView();
        host.height = 800;
        host.background = new Drawable();
        DynamicBgContainer wallpaper = new DynamicBgContainer();
        wallpaper.height = 800;
        wallpaper.add(new DynamicBackgroundGLSurfaceView());
        host.add(wallpaper);
        GradientColorBackgroundView gradient = new GradientColorBackgroundView();
        gradient.height = 800;
        host.add(gradient);
        View list = new View();
        list.height = 600;
        host.add(list);
        View card = new View();
        card.height = 60;
        host.add(card);
        ChatGlassSurface glass = new ChatGlassSurface(card);
        glass.setBounds(0, 0, 280, 60);
        glass.configure(0xFFF7F7F7, 24f, 1f, false, ChatGlassSurface.LIQUID, 8);
        Canvas canvas = new Canvas();
        glass.draw(canvas);
        check(!canvas.renderedNodes.isEmpty() && list.drawCalls == 1 && wallpaper.drawCalls == 0
                        && gradient.drawCalls == 0,
                "group card samples the list even when GL and gradient pull backgrounds precede it");
        glass.stop();
    }

    private static void plainAndSoftwareFallbacks() {
        Tree plain = new Tree();
        plain.glass.configure(0xFF252825, 24f, 1f, true, ChatGlassSurface.PLAIN, 0);
        Canvas plainCanvas = new Canvas();
        plain.glass.draw(plainCanvas);
        check(plainCanvas.renderedNodes.isEmpty(), "plain mode never samples a backdrop");
        check(plainCanvas.rectColors.get(0) == 0xFF252825 && !plainCanvas.operations.contains("clip"),
                "plain mode paints exactly the previous solid card");
        plain.glass.stop();

        Tree software = new Tree();
        Canvas softwareCanvas = new Canvas();
        softwareCanvas.hardwareAccelerated = false;
        software.glass.draw(softwareCanvas);
        check(softwareCanvas.renderedNodes.isEmpty() && software.content.drawCalls == 0,
                "a software canvas degrades to the solid card without sampling");
        software.glass.stop();
    }

    private static void missingContentFallsBack() {
        ViewGroup host = new ViewGroup();
        host.windowToken = new Object();
        host.width = 400;
        host.height = 800;
        View only = new View();
        only.width = 400;
        only.height = 60;
        only.y = 700;
        host.add(only);
        ChatGlassSurface glass = new ChatGlassSurface(only);
        glass.setBounds(0, 0, 400, 60);
        glass.configure(0xFFF7F7F7, 24f, 1f, false, ChatGlassSurface.LIQUID, 8);
        Canvas canvas = new Canvas();
        glass.draw(canvas);
        check(canvas.renderedNodes.isEmpty() && canvas.rectColors.size() == 1,
                "a card with no sibling content still paints the solid card, never an empty shell");
        glass.stop();
    }

    private static void translucentHostFallsBack() {
        Tree tree = new Tree();
        tree.host.alpha = 0.5f;
        Canvas canvas = new Canvas();
        tree.glass.draw(canvas);
        check(canvas.renderedNodes.isEmpty() && tree.content.drawCalls == 0,
                "a host the sampler refuses degrades to the solid card instead of a half transparent card"
                        + " (nodes=" + canvas.renderedNodes.size() + " contentDraws=" + tree.content.drawCalls
                        + " rects=" + canvas.rectColors.size() + ")");
        check(canvas.rectColors.get(0) == 0xFFF7F7F7, "the degraded card keeps the configured tint");
        tree.glass.stop();
    }

    private static void releaseIsIdempotent() {
        Tree tree = new Tree();
        tree.glass.draw(new Canvas());
        tree.glass.stop();
        tree.glass.stop();
        Canvas canvas = new Canvas();
        tree.glass.draw(canvas);
        check(!canvas.renderedNodes.isEmpty(), "a stopped surface rebinds when the card draws again");
        tree.glass.stop();
        check(true, "double release is a no-op");
    }

    /** Host = the card's parent, content = the largest sibling, exactly the shipping shape. */
    private static final class Tree {
        final ViewGroup host = new ViewGroup();
        final View content = new View();
        final View consumer = new View();
        final ChatGlassSurface glass;

        Tree() {
            host.windowToken = new Object();
            host.width = 400;
            host.height = 800;
            host.background = new Drawable();
            content.width = 400;
            content.height = 800;
            host.add(content);
            consumer.width = 400;
            consumer.height = 60;
            consumer.y = 700;
            host.add(consumer);
            glass = new ChatGlassSurface(consumer);
            glass.setBounds(0, 0, 400, 60);
            glass.configure(0xFFF7F7F7, 24f, 1f, false, ChatGlassSurface.LIQUID, 8);
        }
    }

    private static void check(boolean valid, String message) {
        assertions++;
        if (!valid) throw new AssertionError(message);
    }
}
