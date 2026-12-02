package dev.weliquid.feature;

import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import com.tencent.mm.pluginsdk.ui.chat.AppPanel;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooter;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooterBottom;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.h3;

/** Deterministic replay of the phone's stable overlay/More/scroll-space contract. */
public final class ChatFooterOverlayChecks {
    private static int assertions;
    public static void main(String[] args) throws Throwable {
        geometryAndRestoration();
        decorationLifecycle();
        listReplacementReleasesSpace();
        pullBounceKeepsTail();
        nestedBounceKeepsMessagesAboveCard();
        nativeVisibilityAndSmallWindow();
        movedFooterDoesNotRestoreOldLift();
        deepInputAndGestureBand();
        sourceEntry();
        nativePanelOrderStillOverlays();
        messagesFollowVisibleArea();
        resizedImeDoesNotReserveTwice();
        linearPanelExpansion();
        resizedWindowKeepsAnimationOrigin();
        voiceInputKeepsUnderlay();
        panelBackdropsUnifiedWithInputCard();
        multiSelectFloatingButtons();
        customOfficialAccountFooter();
        horizontalSlidePreservesOverlayAndTail();
        initialCommitPreSeedsTailWithoutDrop();
        System.out.println("GREEN phone footer integration: " + assertions + " assertions");
    }

    private static void linearPanelExpansion() {
        Tree tree = new Tree(); RecyclerView list = messageList(tree);
        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);
        settleMessages(tree, list, overlay, 0, 874, 356);
        android.animation.ValueAnimator.enabled = true;
        settleMessages(tree, list, overlay, 2, 518, 356);
        android.animation.ValueAnimator animation = android.animation.ValueAnimator.last;
        check(animation != null && animation.running, "opening a panel starts an animation");
        check(animation.duration == 220 && animation.interpolator instanceof android.view.animation.LinearInterpolator,
                "panel expansion uses a 220ms linear interpolator");
        check(tree.footer.getTranslationY() == 356, "first frame retains the input card's previous screen position");
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) tree.footer.getLayoutParams();
        for (float fraction : new float[]{0.25f, 0.5f, 0.75f}) {
            animation.frame(fraction);
            list.layoutItems(); overlay.apply(2, 0, 356, 10, 12, true);
            check(tree.footer.getTranslationY() == 356 * (1 - fraction), "input card advances linearly at " + fraction);
            check(list.contentHeight - list.scrollOffset == Math.round(874 - 356 * fraction),
                    "last message follows intermediate animation frame " + fraction);
            check(tree.footer.getHeight() + lp.topMargin + lp.bottomMargin == 0,
                    "animation never consumes the full-height message viewport");
        }
        animation.frame(0.5f);
        // A new panel starts at the currently rendered position, even halfway through expansion.
        settleMessages(tree, list, overlay, 3, 654, 220);
        android.animation.ValueAnimator next = android.animation.ValueAnimator.last;
        check(next != animation && !animation.running && tree.footer.getTranslationY() == 42,
                "interruption retargets from the current screen position without a jump");
        next.frame(1);
        for (int i = 0; i < 6; i++) { list.layoutItems(); overlay.apply(3, 0, 356, 10, 12, true); }
        check(tree.footer.getTranslationY() == 0 && list.contentHeight - list.scrollOffset == 654,
                "completed animation restores exact target geometry and message visibility");
        settleMessages(tree, list, overlay, 2, 518, 356);
        android.animation.ValueAnimator cancelled = android.animation.ValueAnimator.last;
        overlay.restore();
        check(!cancelled.running && tree.footer.getTranslationY() == 0, "release cancels animation and removes its translation");
        cancelled.frame(1);
        check(tree.footer.getTranslationY() == 0, "released animation cannot mutate the footer later");
        android.animation.ValueAnimator.enabled = false;
    }

    private static RecyclerView messageList(Tree tree) {
        RecyclerView list = new RecyclerView(tree.footer.getContext());
        tree.root.addView(list, 0, new ViewGroup.LayoutParams(400, 1000));
        list.layout(0, 0, 400, 1000);
        list.contentHeight = 2000; list.scrollOffset = 1000;
        return list;
    }

    private static void resizedWindowKeepsAnimationOrigin() {
        Tree tree = new Tree(); RecyclerView list = messageList(tree);
        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);
        tree.root.layout(0, 0, 400, 700);
        settleMessages(tree, list, overlay, 1, 574, 356);
        android.animation.ValueAnimator.enabled = true;
        overlay.transition(2);
        // Closing the IME grows the host between the switch callback and layout.
        tree.root.layout(0, 0, 400, 1000);
        tree.panel.setVisibility(View.VISIBLE);
        tree.footer.layout(0, 518, 400, 990);
        tree.row.layout(0, 0, 400, 106);
        tree.row.getChildAt(0).layout(0, 40, 400, 100);
        tree.panel.layout(0, 116, 400, 472);
        tree.app.layout(0, 0, 400, 356);
        for (int i = 0; i < 8; i++) {
            list.layoutItems(); overlay.apply(2, 0, 356, 10, 12, true);
        }
        android.animation.ValueAnimator animation = android.animation.ValueAnimator.last;
        int[] location = new int[2]; tree.footer.getLocationOnScreen(location);
        check(location[1] == 574, "IME resize preserves the input card's screen position on the first frame");
        animation.frame(0.5f); tree.footer.getLocationOnScreen(location);
        check(location[1] == 546, "IME-to-panel movement interpolates between screen positions");
        tree.root.setTranslationY(-40);
        list.layoutItems(); overlay.apply(2, 0, 356, 10, 12, true);
        tree.footer.getLocationOnScreen(location);
        check(location[1] == 526, "ancestor movement updates the screen-space target before drawing");
        overlay.transition(1);
        check(!animation.running && tree.footer.getTranslationY() == 0,
                "returning to IME cancels the module animation");
        overlay.restore(); android.animation.ValueAnimator.enabled = false;
    }

    private static void settleMessages(Tree tree, RecyclerView list, ChatFooterOverlay overlay,
            int mode, int footerTop, int panelHeight) {
        overlay.transition(mode);
        tree.panel.setVisibility(mode == 2 || mode == 3 ? View.VISIBLE : View.GONE);
        tree.footer.layout(0, footerTop, 400, footerTop + 116 + panelHeight);
        tree.row.layout(0, 0, 400, 106);
        tree.row.getChildAt(0).layout(0, 40, 400, 100);
        tree.panel.layout(0, 116, 400, 116 + panelHeight);
        tree.app.layout(0, 0, 400, panelHeight);
        for (int i = 0; i < 12; i++) {
            list.layoutItems();
            overlay.apply(mode, 0, 356, 10, 12, true);
        }
    }

    private static void messagesFollowVisibleArea() {
        Tree tree = new Tree(); RecyclerView list = messageList(tree);
        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);
        settleMessages(tree, list, overlay, 0, 874, 356);
        check(list.contentHeight - list.scrollOffset == 874,
                "default state keeps the last message above the floating input card");
        tree.footer.setTranslationY(-300);
        settleMessages(tree, list, overlay, 1, 874, 356);
        check(list.contentHeight - list.scrollOffset == 574,
                "IME lift keeps the last message in the visible message area");
        settleMessages(tree, list, overlay, 2, 518, 356);
        check(list.contentHeight - list.scrollOffset == 518,
                "emoji panel follows the end without a second keyboard lift");
        settleMessages(tree, list, overlay, 3, 654, 220);
        check(list.contentHeight - list.scrollOffset == 654,
                "More panel releases the unused emoji height");
        settleMessages(tree, list, overlay, 0, 874, 356);
        check(list.contentHeight - list.scrollOffset == 874,
                "closing panels restores the default message position");
        list.scrollBy(0, -500);
        overlay.apply(0, 0, 356, 10, 12, true);
        int history = list.scrollOffset;
        settleMessages(tree, list, overlay, 2, 518, 356);
        check(list.scrollOffset == history, "opening a panel preserves the history reading position");
        check(list.getHeight() == 1000 && list.getPaddingBottom() == 0,
                "message viewport still extends behind the floating footer");
        overlay.restore();
    }

    private static void resizedImeDoesNotReserveTwice() {
        Tree tree = new Tree(); RecyclerView list = messageList(tree);
        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);
        settleMessages(tree, list, overlay, 0, 874, 356);
        // The host shortens the list and lifts its sibling footer by the same IME height.
        list.layout(0, 0, 400, 700);
        tree.footer.setTranslationY(-300);
        settleMessages(tree, list, overlay, 1, 874, 356);
        check(list.tailHeight == 126, "a resized list reserves only its actual overlap with the card");
        check(list.contentHeight - list.scrollOffset == 574,
                "a viewport resize retains the previously anchored last message");
        overlay.restore();
    }

    private static void movedFooterDoesNotRestoreOldLift() {
        Tree tree = new Tree();
        tree.panel.setVisibility(View.VISIBLE);
        tree.footer.setTranslationY(-300);
        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);
        for (int i = 0; i < 3; i++) overlay.apply(2, 0, 356, 10, 12, true);
        tree.root.removeView(tree.footer);
        ViewGroup parent = new ViewGroup(tree.footer.getContext());
        parent.addView(tree.footer); parent.attach();
        overlay.restore();
        check(tree.footer.getTranslationY() == 0,
                "a reparented footer never receives the previous window's native lift");
    }

    /** WeChat's MMPullDownView bounces by scrolling itself; the tail must ignore that transient. */
    private static void pullBounceKeepsTail() {
        Tree tree = new Tree();
        com.tencent.mm.ui.base.MMPullDownView pull = new com.tencent.mm.ui.base.MMPullDownView(tree.footer.getContext());
        tree.root.addView(pull, 0, new ViewGroup.LayoutParams(400, 1000));
        pull.layout(0, 0, 400, 1000);
        RecyclerView list = new RecyclerView(tree.footer.getContext());
        pull.addView(list, new ViewGroup.LayoutParams(400, 1000));
        // A 40px top load view sits above the content; at rest the pull view scrolls past it.
        list.layout(0, 40, 400, 1040); pull.scrollY = 40;
        tree.footer.layout(0, 874, 400, 1346);
        tree.row.layout(0, 0, 400, 106); tree.row.getChildAt(0).layout(0, 40, 400, 100);
        tree.panel.layout(0, 116, 400, 472); tree.app.layout(0, 0, 400, 356);
        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);
        for (int i = 0; i < 8; i++) overlay.apply(0, 0, 356, 10, 12, true);
        h3 state = new h3(); state.count = 1;
        Rect offsets = new Rect();
        list.decorations.get(0).getItemOffsets(offsets, new View(tree.footer.getContext()), list, state);
        check(offsets.bottom == 126, "a list at rest inside the pull view reserves its overlap with the card");
        pull.scrollY = 300;
        for (int i = 0; i < 8; i++) overlay.apply(0, 0, 356, 10, 12, true);
        list.decorations.get(0).getItemOffsets(offsets, new View(tree.footer.getContext()), list, state);
        check(offsets.bottom == 126, "a held bottom pull does not shrink the tail");
        pull.scrollY = 40;
        for (int i = 0; i < 8; i++) overlay.apply(0, 0, 356, 10, 12, true);
        list.decorations.get(0).getItemOffsets(offsets, new View(tree.footer.getContext()), list, state);
        check(offsets.bottom == 126, "the scroll-based bounce settles with the same tail");
        overlay.restore();
    }

    /** Device tree: the outer bounce translates a FrameLayout containing the old pull view. */
    private static void nestedBounceKeepsMessagesAboveCard() {
        Tree tree = new Tree();
        ViewGroup bounce = new com.tencent.mm.ui.widget.pulldown.MMWeUIBounceView(tree.footer.getContext());
        ViewGroup content = new ViewGroup(tree.footer.getContext());
        ViewGroup pull = new com.tencent.mm.ui.base.MMPullDownView(tree.footer.getContext());
        RecyclerView list = new RecyclerView(tree.footer.getContext());
        tree.root.addView(bounce, 0, new ViewGroup.LayoutParams(400, 1000));
        bounce.addView(content, new ViewGroup.LayoutParams(400, 1000));
        content.addView(pull, new ViewGroup.LayoutParams(400, 1000));
        pull.addView(list, new ViewGroup.LayoutParams(400, 1000));
        bounce.layout(0, 0, 400, 1000); content.layout(0, 0, 400, 1000);
        pull.layout(0, 0, 400, 1000); list.layout(0, 40, 400, 1040); pull.scrollY = 40;
        list.contentHeight = 2000; list.scrollOffset = 1000;
        View lastMessage = new View(tree.footer.getContext());
        list.addView(lastMessage, new ViewGroup.LayoutParams(400, 100));
        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);
        settleMessages(tree, list, overlay, 0, 874, 356);
        int scroll = list.scrollOffset, invalidations = list.invalidations;
        int[] lastAt = new int[2], footerAt = new int[2];
        for (float shift : new float[]{0, -30.5f, -100, -260, -260, -180, -75.5f, -1, 0}) {
            content.setTranslationY(shift);
            // Both bounce mechanisms can coexist; neither changes the footer obstruction.
            pull.scrollY = shift < -100 ? 60 : 40;
            for (int frame = 0; frame < 4; frame++) {
                list.layoutItems(); overlay.apply(0, 0, 356, 10, 12, true);
                int bottom = list.contentHeight - list.scrollOffset;
                lastMessage.layout(0, bottom - 100, 400, bottom);
                lastMessage.getLocationOnScreen(lastAt); tree.footer.getLocationOnScreen(footerAt);
                check(list.tailHeight == 126, "translated bounce retains tail on every frame, shift=" + shift);
                check(lastAt[1] + lastMessage.getHeight() <= footerAt[1],
                        "last message stays above card during pull and return, shift=" + shift);
            }
        }
        check(list.scrollOffset == scroll && list.invalidations == invalidations,
                "bounce never relayouts the tail or corrects the message scroll anchor");
        check(list.getHeight() == 1000 && list.getPaddingBottom() == 0,
                "bounce keeps full-height underlay and native message viewport");
        // A real keyboard lift on the list branch and footer remains in screen geometry.
        bounce.setTranslationY(-300); tree.footer.setTranslationY(-300);
        content.setTranslationY(-80);
        settleMessages(tree, list, overlay, 1, 874, 356);
        check(list.tailHeight == 126, "keyboard lift shared by list and card is not double reserved");
        bounce.setTranslationY(0); // footer-only IME lift must still enlarge the obstruction.
        settleMessages(tree, list, overlay, 1, 874, 356);
        check(list.tailHeight == 426, "footer-only IME lift remains part of the obstruction while bouncing");
        tree.footer.setTranslationY(0); content.setTranslationY(0);
        settleMessages(tree, list, overlay, 0, 874, 356);
        list.scrollBy(0, -400); int history = list.scrollOffset;
        for (float shift : new float[]{90, 180, 30, 0}) {
            content.setTranslationY(shift);
            for (int frame = 0; frame < 4; frame++) {
                list.layoutItems(); overlay.apply(0, 0, 356, 10, 12, true);
            }
            check(list.tailHeight == 126 && list.scrollOffset == history,
                    "top pull preserves tail and history reading position");
        }
        content.setTranslationY(-50);
        check(ChatTailSpacer.pullOffset(list, bounce) == 0,
                "a bounce at the shared footer ancestor is outside the correction scope");
        overlay.restore(); list.layoutItems();
        check(list.tailHeight == 0 && content.getTranslationY() == -50,
                "release clears owned spacing without changing the native bounce translation");
    }

    private static void listReplacementReleasesSpace() {
        Tree tree = new Tree();
        RecyclerView list = new RecyclerView(tree.footer.getContext());
        tree.root.addView(list, 0, new ViewGroup.LayoutParams(400, 1000));
        list.layout(0, 0, 400, 1000);
        tree.footer.layout(0, 874, 400, 1346);
        tree.row.layout(0, 0, 400, 106); tree.row.getChildAt(0).layout(0, 40, 400, 100);
        tree.panel.layout(0, 116, 400, 472); tree.app.layout(0, 0, 400, 356);
        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);
        for (int i = 0; i < 8; i++) overlay.apply(0, 0, 356, 10, 12, true);
        h3 state = new h3(); state.count = 1;
        Rect offsets = new Rect();
        check(list.decorations.size() == 1, "overlay resolves and decorates the actual chat list");
        list.decorations.get(0).getItemOffsets(offsets, new View(tree.footer.getContext()), list, state);
        check(offsets.bottom == 126 && list.getPaddingBottom() == 0, "actual obstruction becomes tail space, not padding");
        tree.root.removeView(list);
        overlay.apply(0, 0, 356, 10, 12, true);
        list.decorations.get(0).getItemOffsets(offsets, new View(tree.footer.getContext()), list, state);
        check(offsets.bottom == 0, "losing the list releases its old decoration immediately");
        overlay.restore();
    }

    private static void geometryAndRestoration() {
        Tree tree = new Tree();
        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);
        check(!overlay.apply(0, 0, 356, 10, 12, true), "first geometry is only a candidate");
        check(!overlay.apply(0, 0, 356, 10, 12, true), "second matching pass is still settling");
        check(overlay.apply(0, 0, 356, 10, 12, true), "third pass commits geometry");
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) tree.footer.getLayoutParams();
        check(lp.topMargin == -126 && lp.bottomMargin == -346, "closed margins use the input band");
        check(472 + lp.topMargin + lp.bottomMargin == 0, "closed footer occupies no list layout slot");
        check(overlay.applied.visible == 116, "toolbar and input row are included");
        check(tree.row.getBackground() instanceof ColorDrawable
                && ((ColorDrawable) tree.row.getBackground()).getColor() == 0, "owned input background becomes clear");
        tree.footer.setTranslationY(-300);
        overlay.apply(0, 0, 356, 10, 12, true);
        check(tree.footer.getTranslationY() == -300, "closed keyboard lift stays native");
        overlay.transition(3);
        tree.panel.setVisibility(View.VISIBLE);
        overlay.apply(3, 1, 356, 10, 12, true);
        check(tree.footer.getTranslationY() == -300, "unfinished native transition defers geometry");
        for (int i = 0; i < 3; i++) overlay.apply(3, 0, 356, 10, 12, true);
        check(tree.footer.getTranslationY() == 0, "open panel has no second vertical lift");
        check(tree.panel.getLayoutParams().height == 220, "More is compacted to 220dp");
        check(tree.app.p0 == 200 && tree.app.layoutCalls > 0, "More inner height excludes padding and is applied");
        tree.footer.layout(0, 0, 400, 336);
        tree.row.layout(0, 0, 400, 106);
        tree.row.getChildAt(0).layout(0, 40, 400, 100);
        tree.panel.layout(0, 116, 400, 336);
        tree.app.layout(0, 0, 400, 220);
        for (int i = 0; i < 3; i++) overlay.apply(3, 0, 356, 10, 12, true);
        check(overlay.applied.visible == 336, "glass spans the whole visible open panel");
        check(336 + lp.topMargin + lp.bottomMargin == 0, "open footer also occupies zero space");
        overlay.transition(2);
        check(tree.panel.getLayoutParams().height == 356 && tree.app.p0 == 356,
                "leaving More restores native outer and port heights");
        tree.panel.layoutRequested = true;
        int top = lp.topMargin;
        check(!overlay.apply(2, 0, 356, 10, 12, true) && lp.topMargin == top,
                "pending panel layout never commits stale geometry");
        overlay.restore();
        check(tree.row.getBackground() == tree.original, "disabling restores the original background reference");
        check(tree.root.getClipChildren() && tree.root.getClipToPadding(), "parent clipping restores");
    }

    private static void nativeVisibilityAndSmallWindow() {
        Tree tree = new Tree();
        tree.panel.setVisibility(View.VISIBLE);
        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);
        for (int i = 0; i < 3; i++) overlay.apply(-1, 0, 356, 10, 12, true);
        check(overlay.applied != null && !overlay.applied.open && overlay.applied.visible == 116,
                "VISIBLE alone never turns an unknown closed panel into an open one");
        tree.root.layout(0, 0, 400, 250);
        tree.footer.layout(0, 0, 400, 472);
        tree.row.layout(0, 0, 400, 106); tree.row.getChildAt(0).layout(0, 40, 400, 100);
        tree.panel.layout(0, 116, 400, 472); tree.app.layout(0, 0, 400, 356);
        overlay.transition(2);
        for (int i = 0; i < 3; i++) overlay.apply(2, 0, 356, 10, 12, true);
        check(tree.panel.getLayoutParams().height == 124, "emoji height is limited by the small window");
        overlay.restore();

        tree = new Tree(); overlay = new ChatFooterOverlay(tree.footer);
        tree.panel.setVisibility(View.VISIBLE);
        for (int i = 0; i < 3; i++) overlay.apply(3, 0, 356, 10, 12, true);
        overlay.nativePortChanged(tree.app, 400);
        tree.app.p0 = 400;
        BubbleSettings.values.put("floating_chat_footer_more_height_dp", 300);
        for (int i = 0; i < 3; i++) overlay.apply(3, 0, 400, 10, 12, true);
        check(tree.panel.getLayoutParams().height == 300, "More can grow after the preference changes");
        overlay.transition(2);
        check(tree.panel.getLayoutParams().height == 400 && tree.app.p0 == 400,
                "native port update during compact mode replaces the restoration snapshot");
        BubbleSettings.values.clear(); overlay.restore();
    }

    private static void decorationLifecycle() throws Exception {
        android.content.Context context = new android.content.Context();
        RecyclerView recycler = new RecyclerView(context); recycler.attach();
        ChatTailSpacer spacer = ChatTailSpacer.obtain(recycler);
        check(spacer != null && recycler.decorations.size() == 1, "host-loader bridge registers once");
        check(!spacer.update(126) && !spacer.update(126) && !spacer.update(126) && spacer.update(126),
                "tail height settles before applying its end anchor on the next layout");
        h3 state = new h3(); state.count = 4;
        Rect offsets = new Rect(); View child = new View(context);
        recycler.position = 3;
        recycler.decorations.get(0).getItemOffsets(offsets, child, recycler, state);
        check(offsets.bottom == 126, "only the last item gets scroll space");
        recycler.position = 2;
        recycler.decorations.get(0).getItemOffsets(offsets, child, recycler, state);
        check(offsets.bottom == 0, "ordinary items remain unchanged");
        recycler.manager.h = true; recycler.position = 0;
        recycler.decorations.get(0).getItemOffsets(offsets, child, recycler, state);
        check(offsets.bottom == 126, "reverse layout uses adapter position zero");
        recycler.manager.h = false; recycler.position = 3;
        recycler.decorations.get(0).getItemOffsets(offsets, child, recycler, state);
        int before = recycler.invalidations;
        check(spacer.update(126) && recycler.invalidations == before, "the first item count settles without a relayout");
        // The settled tail stays attached at its old position while a new message is bound below it.
        recycler.addView(child); recycler.positions.put(child, 3);
        View fresh = new View(context); recycler.positions.put(fresh, 4); recycler.addView(fresh);
        state.count = 5;
        recycler.decorations.get(0).getItemOffsets(offsets, fresh, recycler, state);
        check(offsets.bottom == 126, "the new message takes the tail space");
        check(!spacer.update(126) && recycler.invalidations == before + 1 && spacer.takeRelayout() && !spacer.takeRelayout(),
                "a new message re-dirties every tail inset once, so the former last message drops its blank");
        check(spacer.update(126) && recycler.invalidations == before + 1, "a settled item count never relayouts again");
        // History pages prepended while scrolling up change the count but keep the same last item:
        // no full relayout (that dropped a frame per page and showed as a periodic scroll hitch).
        recycler.positions.put(child, 5); recycler.positions.put(fresh, 6); state.count = 7;
        View history = new View(context); recycler.positions.put(history, 0);
        recycler.decorations.get(0).getItemOffsets(offsets, history, recycler, state);
        check(offsets.bottom == 0 && spacer.update(126) && recycler.invalidations == before + 1 && !spacer.takeRelayout(),
                "a history page above the visible tail does not relayout the list");
        // Deep in history the tail is detached; the verdict waits until it is attached again.
        recycler.removeView(fresh); state.count = 9;
        View older = new View(context); recycler.positions.put(older, 0);
        recycler.decorations.get(0).getItemOffsets(offsets, older, recycler, state);
        check(spacer.update(126) && recycler.invalidations == before + 1, "an off-screen tail defers the decision");
        recycler.positions.put(fresh, 8); recycler.addView(fresh);
        check(spacer.update(126) && recycler.invalidations == before + 1 && !spacer.takeRelayout(),
                "the re-attached tail is still last, so scrolling back down needs no relayout either");
        // A tail view recycled into a history row stops counting as the tail.
        recycler.positions.put(fresh, 1); state.count = 10;
        recycler.decorations.get(0).getItemOffsets(offsets, fresh, recycler, state);
        check(offsets.bottom == 0 && spacer.update(126) && recycler.invalidations == before + 1,
                "a recycled tail view rebound to another row carries no stale inset");
        spacer.release();
        recycler.decorations.get(0).getItemOffsets(offsets, child, recycler, state);
        check(offsets.bottom == 0, "release removes the obstruction without altering viewport padding");
        check(ChatTailSpacer.obtain(recycler) == spacer && recycler.decorations.size() == 1,
                "reattachment reuses a zero-height decoration");
    }

    private static void sourceEntry() throws Throwable {
        dev.weliquid.xposed.XposedBridge.hooks.clear();
        HostTargetResolver.fail = false;
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", true);
        FloatingChatFooterFeature.init(ChatFooterOverlayChecks.class.getClassLoader());
        android.os.Handler.drain();
        Tree tree = new Tree();
        dev.weliquid.xposed.XposedBridge.constructed(tree.footer);
        for (int i = 0; i < 5; i++) tree.footer.getViewTreeObserver().draw();
        java.lang.reflect.Method existing = FloatingChatFooterFeature.class.getDeclaredMethod("existing", View.class);
        existing.setAccessible(true); Object state = existing.invoke(null, tree.footer);
        java.lang.reflect.Field field = state.getClass().getDeclaredField("overlay"); field.setAccessible(true);
        check(field.get(state) instanceof ChatFooterOverlay, "real State selects the integrated native overlay");
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) tree.footer.getLayoutParams();
        check(tree.footer.getHeight() + lp.topMargin + lp.bottomMargin == 0,
                "real preDraw owns the zero-slot margins");
        ((ChatFooterOverlay) field.get(state)).changed = true;
        tree.footer.setVisibility(View.GONE);
        java.lang.reflect.Method preDraw = state.getClass().getDeclaredMethod("onPreDraw");
        preDraw.setAccessible(true);
        check(preDraw.invoke(state).equals(true), "a hidden footer never cancels the whole window's drawing");
        tree.footer.setVisibility(View.VISIBLE);
        dev.weliquid.xposed.XposedBridge.invoke(tree.footer, "switchHost",
                new Class<?>[]{int.class, boolean.class, int.class}, 3, true, 7);
        check(tree.root.lastY == 0, "real completed native switch cancels the open-panel lift");
        check(!tree.root.lastAnimate, "native scroller settles before the module animates the panel");
        for (int i = 0; i < 4; i++) tree.footer.getViewTreeObserver().draw();
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", false);
        FloatingChatFooterFeature.refresh(); android.os.Handler.drain();
        check(field.get(state) == null, "real disable releases the overlay");
        check(tree.root.lastY == 360 && tree.root.lastAnimate,
                "disable replays the witnessed native panel position and animation flags");
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", true);
        FloatingChatFooterFeature.refresh(); android.os.Handler.drain();
        dev.weliquid.xposed.XposedBridge.invoke(tree.footer, "switchHost",
                new Class<?>[]{int.class, boolean.class, int.class}, 0, false, 0);
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", false);
        FloatingChatFooterFeature.refresh(); android.os.Handler.drain();
        check(tree.root.lastY == 0, "disabling after close does not replay an obsolete open-panel request");
    }

    private static void deepInputAndGestureBand() {
        Tree tree = new Tree();
        View edit = tree.row.getChildAt(0);
        tree.row.removeView(edit);
        ViewGroup parent = tree.row;
        for (int i = 0; i < 10; i++) {
            ViewGroup wrapper = new ViewGroup(edit.getContext());
            parent.addView(wrapper, new ViewGroup.LayoutParams(400, 106));
            wrapper.layout(0, 0, 400, 106);
            parent = wrapper;
        }
        parent.addView(edit, new ViewGroup.LayoutParams(400, 60)); edit.layout(0, 40, 400, 100);
        check(ChatFooterOverlay.input(tree.footer) == edit, "captured deep input path remains discoverable");
        tree.root.insets = new android.view.WindowInsets(); tree.root.insets.nav = 24;
        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);
        for (int i = 0; i < 4; i++) overlay.apply(0, 0, 356, 10, 12, true);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) tree.footer.getLayoutParams();
        check(overlay.applied != null && overlay.applied.visible == 116 && overlay.applied.gap == 34,
                "only the input card clears the gesture band and configured gap");
        check(lp.topMargin == -150 && tree.footer.getHeight() + lp.topMargin + lp.bottomMargin == 0,
                "gesture clearance does not consume message viewport height");
        overlay.restore();
    }

    private static void nativePanelOrderStillOverlays() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_panel_above", false);
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", true);
        FloatingChatFooterFeature.refresh(); android.os.Handler.drain();
        Tree tree = new Tree();
        dev.weliquid.xposed.XposedBridge.constructed(tree.footer);
        for (int i = 0; i < 5; i++) tree.footer.getViewTreeObserver().draw();
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) tree.footer.getLayoutParams();
        check(tree.footer.getHeight() + lp.topMargin + lp.bottomMargin == 0,
                "native panel order still leaves the message viewport full height");
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", false);
        FloatingChatFooterFeature.refresh(); android.os.Handler.drain();
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_panel_above", true);
    }

    private static void voiceInputKeepsUnderlay() throws Throwable {
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", true);
        FloatingChatFooterFeature.refresh(); android.os.Handler.drain();

        // 1. Toggle text -> voice -> text with shared row container (EditText hidden, voice button shown).
        Tree tree = new Tree();
        RecyclerView list = messageList(tree);
        View voiceButton = new View(tree.footer.getContext());
        tree.row.addView(voiceButton, new ViewGroup.LayoutParams(400, 60));
        voiceButton.layout(0, 40, 400, 100);
        voiceButton.setVisibility(View.GONE);
        dev.weliquid.xposed.XposedBridge.constructed(tree.footer);
        for (int i = 0; i < 5; i++) tree.footer.getViewTreeObserver().draw();
        tree.footer.layout(0, 876, 400, 1348);
        tree.row.layout(0, 0, 400, 106);
        tree.row.getChildAt(0).layout(0, 40, 400, 100);
        for (int i = 0; i < 6; i++) { list.layoutItems(); tree.footer.getViewTreeObserver().draw(); }
        java.lang.reflect.Method existing = FloatingChatFooterFeature.class.getDeclaredMethod("existing", View.class);
        existing.setAccessible(true); Object state = existing.invoke(null, tree.footer);
        java.lang.reflect.Field overlayField = state.getClass().getDeclaredField("overlay"); overlayField.setAccessible(true);
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) tree.footer.getLayoutParams();
        check(overlayField.get(state) instanceof ChatFooterOverlay, "text mode activates overlay");
        check(tree.footer.getHeight() + lp.topMargin + lp.bottomMargin == 0, "text mode keeps zero layout slot");

        // Switch to voice input mode: hide EditText, show sibling hold-to-talk button.
        tree.row.getChildAt(0).setVisibility(View.GONE);
        voiceButton.setVisibility(View.VISIBLE);
        for (int i = 0; i < 6; i++) { list.layoutItems(); tree.footer.getViewTreeObserver().draw(); }
        check(overlayField.get(state) instanceof ChatFooterOverlay, "switching to voice input retains overlay");
        check(lp.topMargin == -124 && tree.footer.getHeight() + lp.topMargin + lp.bottomMargin == 0,
                "voice input keeps negative top margin and zero layout slot");
        check(list.getHeight() == 1000 && list.getPaddingBottom() == 0 && list.tailHeight == 124,
                "voice input preserves full-height message underlay and tail obstruction");

        // Opening and closing panels while in voice mode preserves the zero-slot overlay.
        dev.weliquid.xposed.XposedBridge.invoke(tree.footer, "switchHost",
                new Class<?>[]{int.class, boolean.class, int.class}, 2, false, 0);
        tree.panel.layout(0, 116, 400, 472); tree.app.layout(0, 0, 400, 356);
        for (int i = 0; i < 8; i++) tree.footer.getViewTreeObserver().draw();
        check(overlayField.get(state) instanceof ChatFooterOverlay
                && tree.footer.getHeight() + lp.topMargin + lp.bottomMargin == 0,
                "opening panel in voice mode preserves zero layout slot");
        dev.weliquid.xposed.XposedBridge.invoke(tree.footer, "switchHost",
                new Class<?>[]{int.class, boolean.class, int.class}, 0, false, 0);
        tree.panel.setVisibility(View.GONE);
        for (int i = 0; i < 8; i++) tree.footer.getViewTreeObserver().draw();
        check(overlayField.get(state) instanceof ChatFooterOverlay && lp.topMargin == -124
                && tree.footer.getHeight() + lp.topMargin + lp.bottomMargin == 0,
                "closing panel in voice mode keeps zero layout slot");

        // Toggle back to text input.
        voiceButton.setVisibility(View.GONE);
        tree.row.getChildAt(0).setVisibility(View.VISIBLE);
        for (int i = 0; i < 4; i++) tree.footer.getViewTreeObserver().draw();
        check(overlayField.get(state) instanceof ChatFooterOverlay && lp.topMargin == -124,
                "toggling back to text input keeps overlay and margins");

        // 2. Sibling textRow (GONE) and voiceRow (VISIBLE) under a shared container that also holds panel.
        android.content.Context context = new android.content.Context();
        com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout sibRoot = new com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout(context);
        ChatFooter sibFooter = new ChatFooter(context);
        ViewGroup sharedContainer = new ViewGroup(context);
        ViewGroup textRow = new ViewGroup(context);
        ViewGroup voiceRow = new ViewGroup(context);
        ChatFooterBottom sibPanel = new ChatFooterBottom(context);
        sibRoot.addView(sibFooter, new ViewGroup.MarginLayoutParams(400, 472));
        sibFooter.addView(sharedContainer, new ViewGroup.LayoutParams(400, 472));
        sharedContainer.addView(textRow, new ViewGroup.LayoutParams(400, 106));
        textRow.addView(new EditText(context), new ViewGroup.LayoutParams(400, 60));
        sharedContainer.addView(voiceRow, new ViewGroup.LayoutParams(400, 106));
        voiceRow.addView(new View(context), new ViewGroup.LayoutParams(400, 60));
        sharedContainer.addView(sibPanel, new ViewGroup.LayoutParams(400, 356));
        textRow.setVisibility(View.GONE);
        sibPanel.setVisibility(View.GONE);
        sibRoot.layout(0, 0, 400, 1000); sibFooter.layout(0, 0, 400, 472);
        sharedContainer.layout(0, 0, 400, 472);
        voiceRow.layout(0, 0, 400, 106); voiceRow.getChildAt(0).layout(0, 40, 400, 100);
        sibPanel.layout(0, 116, 400, 472);
        sibRoot.attach();
        check(ChatFooterOverlay.input(sibFooter) != null, "sibling GONE textRow still resolves EditText");
        ChatFooterOverlay sibOverlay = new ChatFooterOverlay(sibFooter);
        check(sibOverlay.inputHeight(sibPanel) == 116, "sibling voiceRow measures visible input band height");
        for (int i = 0; i < 4; i++) sibOverlay.apply(0, 0, 356, 10, 12, true);
        ViewGroup.MarginLayoutParams sibLp = (ViewGroup.MarginLayoutParams) sibFooter.getLayoutParams();
        check(sibLp.topMargin == -126 && sibFooter.getHeight() + sibLp.topMargin + sibLp.bottomMargin == 0,
                "sibling voiceRow commits zero-slot margins");
        sibOverlay.restore();

        // 3. Cold start directly in voice mode (EditText GONE 0x0, panel collapsed 0x0, footer height == row height).
        com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout coldRoot = new com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout(context);
        ChatFooter coldFooter = new ChatFooter(context);
        ViewGroup coldRow = new ViewGroup(context);
        EditText coldEdit = new EditText(context);
        View coldVoice = new View(context);
        ChatFooterBottom coldPanel = new ChatFooterBottom(context);
        coldRoot.addView(coldFooter, new ViewGroup.MarginLayoutParams(400, 106));
        coldFooter.addView(coldRow, new ViewGroup.LayoutParams(400, 106));
        coldRow.addView(coldEdit, new ViewGroup.LayoutParams(400, 60));
        coldRow.addView(coldVoice, new ViewGroup.LayoutParams(400, 60));
        coldFooter.addView(coldPanel, new ViewGroup.LayoutParams(400, 0));
        coldEdit.setVisibility(View.GONE);
        coldPanel.setVisibility(View.GONE);
        coldRoot.layout(0, 0, 400, 1000); coldFooter.layout(0, 0, 400, 106);
        coldRow.layout(0, 0, 400, 106);
        coldEdit.layout(0, 0, 0, 0);
        coldVoice.layout(0, 40, 400, 100);
        coldPanel.layout(0, 106, 400, 106);
        coldRoot.attach();
        dev.weliquid.xposed.XposedBridge.constructed(coldFooter);
        for (int i = 0; i < 5; i++) coldFooter.getViewTreeObserver().draw();
        Object coldState = existing.invoke(null, coldFooter);
        ViewGroup.MarginLayoutParams coldLp = (ViewGroup.MarginLayoutParams) coldFooter.getLayoutParams();
        check(overlayField.get(coldState) instanceof ChatFooterOverlay, "cold start in voice mode activates overlay");
        check(coldLp.topMargin == -114 && coldFooter.getHeight() + coldLp.topMargin + coldLp.bottomMargin == 0,
                "cold start with collapsed panel keeps collapsed card height and zero layout slot");

        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", false);
        FloatingChatFooterFeature.refresh(); android.os.Handler.drain();
        dev.weliquid.WexStore.INSTANCE.flags.clear();
        HostTargetResolver.fail = true;
    }

    private static void multiSelectFloatingButtons() throws Throwable {
        HostTargetResolver.fail = false;
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", true);
        ChatGlassSurface.forced = ChatGlassSurface.LIQUID;
        FloatingChatFooterFeature.init(ChatFooterOverlayChecks.class.getClassLoader());
        FloatingChatFooterFeature.refresh(); android.os.Handler.drain();

        // 1. Direct ChattingFooterMoreBtnBar hook inside ChattingScrollLayout with sibling RecyclerView & hidden ChatFooter.
        android.content.Context context = new android.content.Context();
        com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout root = new com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout(context);
        root.insets = new android.view.WindowInsets();
        root.insets.nav = 24;
        RecyclerView list = new RecyclerView(context);
        root.addView(list, new ViewGroup.LayoutParams(400, 1000));

        ChatFooter footer = new ChatFooter(context);
        root.addView(footer, new ViewGroup.MarginLayoutParams(400, 106));
        footer.setVisibility(View.GONE);

        com.tencent.mm.ui.chatting.ChattingFooterMoreBtnBar bar = new com.tencent.mm.ui.chatting.ChattingFooterMoreBtnBar(context);
        ColorDrawable originalBg = new ColorDrawable(0xFFF7F7F7);
        bar.setBackground(originalBg);
        ColorDrawable itemBg = new ColorDrawable(0xFFFFFFFF);
        View divider = new View(context);
        ViewGroup row = new android.widget.LinearLayout(context);
        ((android.widget.LinearLayout) row).setOrientation(android.widget.LinearLayout.HORIZONTAL);
        ViewGroup.LayoutParams rowLp = new ViewGroup.LayoutParams(376, 54);
        bar.addView(divider, new ViewGroup.LayoutParams(376, 1));
        bar.addView(row, rowLp);
        ViewGroup.MarginLayoutParams barLp = new ViewGroup.MarginLayoutParams(376, 56);
        root.addView(bar, barLp);

        android.widget.ImageView[] icons = new android.widget.ImageView[4];
        for (int i = 0; i < 4; i++) {
            android.widget.ImageView btn = new android.widget.ImageView(context);
            btn.clickable = true;
            btn.setImageDrawable(new ColorDrawable(0xFF111111));
            btn.setBackground(itemBg);
            row.addView(btn, new ViewGroup.LayoutParams(94, 54));
            icons[i] = btn;
        }

        root.layout(0, 0, 400, 1000);
        list.layout(0, 0, 400, 1000);
        list.contentHeight = 2000; list.scrollOffset = 1000;
        bar.layout(12, 912, 388, 968);
        divider.layout(0, 0, 376, 1);
        row.layout(0, 1, 376, 55);
        for (int i = 0; i < 4; i++) {
            icons[i].layout(i * 94, 0, (i + 1) * 94, 54);
        }
        root.attach();
        dev.weliquid.xposed.XposedBridge.constructed(bar);
        for (int i = 0; i < 5; i++) { list.layoutItems(); bar.getViewTreeObserver().draw(); }

        check(bar.getBackground() instanceof FloatingChatMultiSelectBar.ButtonsDrawable,
                "multi-select bar receives separated ButtonsDrawable background");
        check(divider.getVisibility() == View.GONE, "hairline divider is hidden inside multi-select bar");
        check(((ColorDrawable) icons[0].getBackground()).getColor() == 0,
                "opaque button item background becomes transparent");
        check(barLp.leftMargin == 12 && barLp.rightMargin == 12,
                "multi-select bar applies side margins");
        check(barLp.bottomMargin == 32 && barLp.topMargin == -(56 + 32)
                && bar.getHeight() + barLp.topMargin + barLp.bottomMargin == 0,
                "multi-select bar clears gesture band with zero vertical layout slot");
        check(list.getHeight() == 1000 && list.getPaddingBottom() == 0 && list.tailHeight == 88,
                "multi-select bar preserves full-height message underlay and tail obstruction");

        // Verify separated circular glass drawing across LIQUID, FROSTED, and PLAIN modes.
        for (int glassMode : new int[]{ChatGlassSurface.LIQUID, ChatGlassSurface.FROSTED, ChatGlassSurface.PLAIN}) {
            ChatGlassSurface.forced = glassMode;
            FloatingChatFooterFeature.refresh(); android.os.Handler.drain();
            ChatGlassSurface.draws = 0;
            ChatGlassSurface.drawnBounds.clear();
            ChatGlassSurface.drawnRadii.clear();
            ChatGlassSurface.drawnModes.clear();
            LiquidGlassDecoration.shadowsDrawn = 0;
            android.graphics.Canvas canvas = new android.graphics.Canvas();
            bar.getBackground().draw(canvas);
            check(ChatGlassSurface.draws == 4 && LiquidGlassDecoration.shadowsDrawn == 4,
                    "multi-select bar draws 4 separated glass buttons and drop shadows for mode=" + glassMode);
            for (int i = 0; i < 4; i++) {
                Rect r = ChatGlassSurface.drawnBounds.get(i);
                check(r.width() == r.height() && r.width() >= 40,
                        "icon multi-select button renders as a circle");
                check(Math.abs(ChatGlassSurface.drawnRadii.get(i) - r.height() / 2f) < 1f,
                        "circle corner radius matches half height");
                check(ChatGlassSurface.drawnModes.get(i) == glassMode,
                        "drawn button carries configured glass mode=" + glassMode);
                if (i > 0) {
                    Rect prev = ChatGlassSurface.drawnBounds.get(i - 1);
                    check(r.left - prev.right >= 8, "adjacent separated buttons keep >=8dp gap");
                }
            }
        }
        // Unified press effect on multi-select circular button: installs HeaderButtonRipple,
        // suppresses native RippleDrawable, scales to 0.90f when pressed, releases back to 1f.
        android.graphics.drawable.RippleDrawable nativeMultiRipple =
                new android.graphics.drawable.RippleDrawable();
        icons[1].setBackground(nativeMultiRipple);
        bar.getViewTreeObserver().draw();
        check(icons[1].getForeground() instanceof HeaderButtonRipple && icons[1].getBackground() == null,
                "multi-select circular button binds unified HeaderButtonRipple and clears native RippleDrawable");
        icons[1].getForeground().setState(new int[]{android.R.attr.state_pressed});
        check(Math.abs(icons[1].getScaleX() - HeaderButtonRipple.PRESSED_SCALE) < 0.005f
                        && Math.abs(icons[1].getScaleY() - HeaderButtonRipple.PRESSED_SCALE) < 0.005f,
                "pressing multi-select button scales cleanly to " + HeaderButtonRipple.PRESSED_SCALE);
        icons[1].getForeground().setState(new int[0]);
        check(Math.abs(icons[1].getScaleX() - 1f) < 0.005f,
                "releasing multi-select button restores scale=1f");

        // 2. Buttons with visible TextView labels become non-overlapping capsule pills.
        com.tencent.mm.ui.chatting.ChattingFooterMoreBtnBar textBar = new com.tencent.mm.ui.chatting.ChattingFooterMoreBtnBar(context);
        ViewGroup.MarginLayoutParams textLp = new ViewGroup.MarginLayoutParams(376, 56);
        root.addView(textBar, textLp);
        android.widget.TextView[] labels = new android.widget.TextView[3];
        for (int i = 0; i < 3; i++) {
            android.widget.TextView tv = new android.widget.TextView(context);
            tv.clickable = true;
            tv.setText("Action");
            textBar.addView(tv, new ViewGroup.LayoutParams(125, 56));
            labels[i] = tv;
        }
        textBar.layout(12, 912, 388, 968);
        for (int i = 0; i < 3; i++) labels[i].layout(i * 125, 0, (i + 1) * 125, 56);
        dev.weliquid.xposed.XposedBridge.constructed(textBar);
        textBar.getViewTreeObserver().draw();
        ChatGlassSurface.draws = 0;
        ChatGlassSurface.drawnBounds.clear();
        ChatGlassSurface.drawnRadii.clear();
        textBar.getBackground().draw(new android.graphics.Canvas());
        check(ChatGlassSurface.draws == 3, "labeled multi-select bar draws 3 capsule buttons");
        for (int i = 0; i < 3; i++) {
            Rect r = ChatGlassSurface.drawnBounds.get(i);
            check(r.width() >= r.height(), "labeled button forms capsule with width >= height");
            if (i > 0) {
                check(r.left >= ChatGlassSurface.drawnBounds.get(i - 1).right + 8,
                        "capsule buttons remain separated without overlap");
            }
        }
        root.removeView(textBar);

        // 3. RelativeLayout parent applies side margins and bottom gap without negative topMargin.
        android.widget.RelativeLayout relRoot = new android.widget.RelativeLayout(context);
        com.tencent.mm.ui.chatting.ChattingFooterMoreBtnBar relBar = new com.tencent.mm.ui.chatting.ChattingFooterMoreBtnBar(context);
        ViewGroup.MarginLayoutParams relLp = new android.widget.RelativeLayout.LayoutParams(376, 56);
        relRoot.addView(relBar, relLp);
        for (int i = 0; i < 3; i++) {
            android.widget.ImageView btn = new android.widget.ImageView(context);
            btn.clickable = true;
            btn.setImageDrawable(new ColorDrawable(0xFF222222));
            relBar.addView(btn, new ViewGroup.LayoutParams(125, 56));
        }
        relRoot.layout(0, 0, 400, 1000);
        relBar.layout(12, 936, 388, 992);
        for (int i = 0; i < 3; i++) relBar.getChildAt(i).layout(i * 125, 0, (i + 1) * 125, 56);
        relRoot.attach();
        dev.weliquid.xposed.XposedBridge.constructed(relBar);
        relBar.getViewTreeObserver().draw();
        check(relLp.leftMargin == 12 && relLp.rightMargin == 12 && relLp.bottomMargin == 8 && relLp.topMargin == 0,
                "RelativeLayout multi-select bar avoids negative topMargin");

        // 4. Structural fallback discovery when ChatFooter is GONE (ignoring EditText/ChatFooterCustom rows).
        com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout fbRoot = new com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout(context);
        ChatFooter fbFooter = new ChatFooter(context);
        ViewGroup fbRow = new ViewGroup(context);
        fbFooter.addView(fbRow, new ViewGroup.LayoutParams(400, 106));
        fbRow.addView(new EditText(context), new ViewGroup.LayoutParams(400, 60));
        fbFooter.addView(new ChatFooterBottom(context), new ViewGroup.LayoutParams(400, 0));
        fbRoot.addView(fbFooter, new ViewGroup.MarginLayoutParams(400, 106));
        fbRoot.layout(0, 0, 400, 1000);
        fbFooter.layout(0, 894, 400, 1000);
        fbRow.layout(0, 0, 400, 106);
        fbRow.getChildAt(0).layout(0, 20, 400, 80);
        fbRoot.attach();
        dev.weliquid.xposed.XposedBridge.constructed(fbFooter);
        fbFooter.getViewTreeObserver().draw();
        // Enter hidden footer + add an EditText-containing bar (must ignore) + horizontal fallback bar (must adopt).
        fbFooter.setVisibility(View.GONE);
        android.widget.LinearLayout editBar = new android.widget.LinearLayout(context);
        editBar.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        editBar.addView(new EditText(context), new ViewGroup.LayoutParams(100, 56));
        for (int i = 0; i < 3; i++) {
            android.widget.ImageView btn = new android.widget.ImageView(context);
            btn.clickable = true;
            editBar.addView(btn, new ViewGroup.LayoutParams(90, 56));
        }
        fbRoot.addView(editBar, new ViewGroup.MarginLayoutParams(400, 56));
        editBar.layout(0, 944, 400, 1000);
        for (int i = 0; i < 4; i++) editBar.getChildAt(i).layout(i * 95, 0, i * 95 + 90, 56);

        android.widget.LinearLayout fallbackBar = new android.widget.LinearLayout(context);
        fallbackBar.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        for (int i = 0; i < 4; i++) {
            android.widget.ImageView btn = new android.widget.ImageView(context);
            btn.clickable = true;
            btn.setImageDrawable(new ColorDrawable(0xFF333333));
            fallbackBar.addView(btn, new ViewGroup.LayoutParams(100, 56));
        }
        fbRoot.addView(fallbackBar, new ViewGroup.MarginLayoutParams(400, 56));
        fallbackBar.layout(0, 944, 400, 1000);
        for (int i = 0; i < 4; i++) fallbackBar.getChildAt(i).layout(i * 100, 0, (i + 1) * 100, 56);
        fbFooter.getViewTreeObserver().draw();
        check(!(editBar.getBackground() instanceof FloatingChatMultiSelectBar.ButtonsDrawable),
                "structural fallback ignores EditText container");
        check(fallbackBar.getBackground() instanceof FloatingChatMultiSelectBar.ButtonsDrawable,
                "structural fallback discovers and styles visible multi-select bar when footer is GONE");

        // 5. Handoff back to ChatFooter keeps tail active and releases cleanly on disable.
        bar.setVisibility(View.GONE);
        footer.setVisibility(View.VISIBLE);
        bar.getViewTreeObserver().draw();
        footer.getViewTreeObserver().draw();
        check(bar.getBackground() == originalBg, "hiding multi-select bar restores its original background");
        check(divider.getVisibility() == View.VISIBLE, "hiding multi-select bar restores divider visibility");

        bar.setVisibility(View.VISIBLE);
        footer.setVisibility(View.GONE);
        for (int i = 0; i < 5; i++) { list.layoutItems(); bar.getViewTreeObserver().draw(); }
        check(list.tailHeight == 88, "re-entering multi-select restores tail obstruction");

        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", false);
        FloatingChatFooterFeature.refresh(); android.os.Handler.drain();
        list.layoutItems();
        check(bar.getBackground() == originalBg && divider.getVisibility() == View.VISIBLE
                && icons[0].getBackground() == itemBg
                && icons[1].getBackground() == nativeMultiRipple && icons[1].getForeground() == null
                && barLp.leftMargin == 0 && barLp.topMargin == 0
                && barLp.bottomMargin == 0 && root.getClipChildren() && root.getClipToPadding()
                && list.tailHeight == 0,
                "disabling floating footer fully restores multi-select bar, clips, and tail spacing");

        // 6. "选到这里" floating overlay pill overlapping the multi-select bar is lifted above barTop - 12dp
        // cleanly without shifting RecyclerView message rows, stays stable across frames, and restores on exit.
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", true);
        FloatingChatFooterFeature.refresh(); android.os.Handler.drain();
        com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout selRoot = new com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout(context);
        com.tencent.mm.ui.chatting.view.MMChattingListView msgHost = new com.tencent.mm.ui.chatting.view.MMChattingListView(context);
        RecyclerView msgList = new RecyclerView(context);
        android.widget.TextView msgRowWithLabel = new android.widget.TextView(context);
        msgRowWithLabel.setText("选到这里");
        msgList.addView(msgRowWithLabel, new ViewGroup.LayoutParams(240, 44));
        msgHost.addView(msgList, new ViewGroup.LayoutParams(400, 1000));

        android.widget.LinearLayout selectToHerePill = new android.widget.LinearLayout(context);
        selectToHerePill.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        selectToHerePill.clickable = true;
        android.widget.TextView pillLabel = new android.widget.TextView(context);
        pillLabel.setText("选到这里");
        selectToHerePill.addView(pillLabel, new ViewGroup.LayoutParams(120, 40));
        msgHost.addView(selectToHerePill, new ViewGroup.LayoutParams(140, 44));
        selRoot.addView(msgHost, new ViewGroup.LayoutParams(400, 1000));

        ChatFooter selFooter = new ChatFooter(context);
        selRoot.addView(selFooter, new ViewGroup.MarginLayoutParams(400, 106));
        selFooter.setVisibility(View.GONE);

        com.tencent.mm.ui.chatting.ChattingFooterMoreBtnBar selBar = new com.tencent.mm.ui.chatting.ChattingFooterMoreBtnBar(context);
        for (int i = 0; i < 4; i++) {
            android.widget.ImageView btn = new android.widget.ImageView(context);
            btn.clickable = true;
            btn.setImageDrawable(new ColorDrawable(0xFF111111));
            selBar.addView(btn, new ViewGroup.LayoutParams(94, 56));
        }
        selRoot.addView(selBar, new ViewGroup.MarginLayoutParams(376, 56));

        selRoot.layout(0, 0, 400, 1000);
        msgHost.layout(0, 0, 400, 1000);
        msgList.layout(0, 0, 400, 1000);
        msgRowWithLabel.layout(20, 910, 260, 954);
        selectToHerePill.layout(130, 916, 270, 960);
        pillLabel.layout(10, 2, 130, 42);
        selBar.layout(12, 912, 388, 968);
        for (int i = 0; i < 4; i++) selBar.getChildAt(i).layout(i * 94, 0, (i + 1) * 94, 56);
        selRoot.attach();
        dev.weliquid.xposed.XposedBridge.constructed(selBar);

        for (int f = 0; f < 4; f++) {
            selBar.getViewTreeObserver().draw();
        }
        int[] pillLoc = new int[2], barLoc = new int[2];
        selectToHerePill.getLocationOnScreen(pillLoc);
        selBar.getLocationOnScreen(barLoc);
        check(Math.round(selectToHerePill.getTranslationY()) == -60
                && pillLoc[1] + selectToHerePill.getHeight() <= barLoc[1] - 12,
                "select-to-here pill is lifted >=12dp above floating multi-select bar (ty="
                        + selectToHerePill.getTranslationY() + ")");
        check(msgRowWithLabel.getTranslationY() == 0f,
                "message TextView inside RecyclerView is never shifted by overlay lift");
        float settledTy = selectToHerePill.getTranslationY();
        for (int f = 0; f < 3; f++) {
            selBar.getViewTreeObserver().draw();
            check(Math.abs(selectToHerePill.getTranslationY() - settledTy) < 0.5f,
                    "lifted select-to-here pill does not drift on repeated preDraw passes");
        }
        selBar.setVisibility(View.GONE);
        selBar.getViewTreeObserver().draw();
        check(selectToHerePill.getTranslationY() == 0f,
                "hiding multi-select bar restores select-to-here pill translationY");

        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", false);
        FloatingChatFooterFeature.refresh(); android.os.Handler.drain();

        ChatGlassSurface.forced = ChatGlassSurface.PLAIN;
        dev.weliquid.WexStore.INSTANCE.flags.clear();
        HostTargetResolver.fail = true;
    }

    private static void customOfficialAccountFooter() throws Throwable {
        HostTargetResolver.fail = false;
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", true);
        ChatGlassSurface.forced = ChatGlassSurface.LIQUID;
        FloatingChatFooterFeature.init(ChatFooterOverlayChecks.class.getClassLoader());
        FloatingChatFooterFeature.refresh();
        android.os.Handler.drain();

        android.app.Activity activity = new android.app.Activity();
        com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout uiLayout =
                new com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout(activity);
        uiLayout.setPadding(0, 0, 0, 24);
        uiLayout.paint.setAlpha(255);
        com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout root =
                new com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout(activity);
        root.insets = new android.view.WindowInsets();
        root.insets.nav = 24;
        RecyclerView list = new RecyclerView(activity);
        root.addView(list, new ViewGroup.LayoutParams(400, 1000));

        ChatFooter footer = new ChatFooter(activity);
        ViewGroup footerRow = new ViewGroup(activity);
        footerRow.addView(new EditText(activity), new ViewGroup.LayoutParams(400, 56));
        footer.addView(footerRow, new ViewGroup.LayoutParams(400, 56));
        ColorDrawable footerBg = new ColorDrawable(0xFFFFFFFF);
        footer.setBackground(footerBg);
        ViewGroup.MarginLayoutParams footerLp = new ViewGroup.MarginLayoutParams(400, 56);
        root.addView(footer, footerLp);
        footer.setVisibility(View.GONE);

        com.tencent.mm.ui.chatting.ChatFooterCustom custom =
                new com.tencent.mm.ui.chatting.ChatFooterCustom(activity);
        ColorDrawable customOrigBg = new ColorDrawable(0xFFF7F7F7);
        custom.setBackground(customOrigBg);
        View hairline = new View(activity);
        hairline.setBackground(new ColorDrawable(0xFFE0E0E0));
        android.widget.LinearLayout switchBox = new android.widget.LinearLayout(activity);
        ColorDrawable switchBg = new ColorDrawable(0xFFFFFFFF);
        switchBox.setBackground(switchBg);
        android.widget.ImageView switchIcon = new android.widget.ImageView(activity);
        switchIcon.clickable = true;
        switchBox.addView(switchIcon, new ViewGroup.LayoutParams(32, 32));

        android.widget.LinearLayout menuRow = new android.widget.LinearLayout(activity);
        menuRow.setOrientation(android.widget.LinearLayout.HORIZONTAL);
        ColorDrawable menuRowBg = new ColorDrawable(0xFFF0F0F0);
        menuRow.setBackground(menuRowBg);

        android.widget.FrameLayout[] tabs = new android.widget.FrameLayout[3];
        android.widget.ImageView[] vDividers = new android.widget.ImageView[3];
        ColorDrawable opaqueTabBg = new ColorDrawable(0xFFFAFAFA);
        android.graphics.drawable.Drawable transparentRipple = new android.graphics.drawable.Drawable();
        for (int i = 0; i < 3; i++) {
            android.widget.FrameLayout tab = new android.widget.FrameLayout(activity);
            tab.clickable = true;
            tab.setBackground(i == 0 ? opaqueTabBg : transparentRipple);
            android.widget.ImageView vDiv = new android.widget.ImageView(activity);
            vDiv.setImageDrawable(new ColorDrawable(0xFFDCDCDC));
            android.widget.TextView label = new android.widget.TextView(activity);
            label.setText("Menu" + i);
            tab.addView(vDiv, new ViewGroup.LayoutParams(2, 32));
            tab.addView(label, new ViewGroup.LayoutParams(100, 56));
            menuRow.addView(tab, new ViewGroup.LayoutParams(116, 56));
            tabs[i] = tab;
            vDividers[i] = vDiv;
        }
        custom.addView(hairline, new ViewGroup.LayoutParams(400, 1));
        custom.addView(switchBox, new ViewGroup.LayoutParams(48, 56));
        custom.addView(menuRow, new ViewGroup.LayoutParams(352, 56));
        ViewGroup.MarginLayoutParams customLp = new ViewGroup.MarginLayoutParams(400, 56);
        root.addView(custom, customLp);
        uiLayout.addView(root, new ViewGroup.LayoutParams(400, 1000));
        activity.getWindow().getDecorView().insets = root.insets;
        if (activity.getWindow().getDecorView() instanceof ViewGroup) {
            ((ViewGroup) activity.getWindow().getDecorView()).addView(uiLayout, new ViewGroup.LayoutParams(400, 1000));
        }

        activity.getWindow().getDecorView().layout(0, 0, 400, 1000);
        uiLayout.layout(0, 0, 400, 1000);
        root.layout(0, 0, 400, 1000);
        list.layout(0, 0, 400, 1000);
        list.contentHeight = 2000;
        list.scrollOffset = 1000;
        footer.layout(0, 944, 400, 1000);
        footerRow.layout(0, 0, 400, 56);
        custom.layout(0, 944, 400, 1000);
        hairline.layout(0, 0, 400, 1);
        switchBox.layout(0, 0, 48, 56);
        switchIcon.layout(8, 12, 40, 44);
        menuRow.layout(48, 0, 400, 56);
        for (int i = 0; i < 3; i++) {
            tabs[i].layout(i * 116, 0, (i + 1) * 116, 56);
            vDividers[i].layout(0, 12, 2, 44);
        }
        ((ViewGroup) activity.getWindow().getDecorView()).attach();
        dev.weliquid.xposed.XposedBridge.constructed(footer);
        dev.weliquid.xposed.XposedBridge.constructed(custom);
        custom.getViewTreeObserver().draw();
        // Simulate LinearLayout re-layout applying top=-(56+32), bottom=32, left=12, right=12.
        custom.layout(12, 912, 388, 968);
        for (int i = 0; i < 5; i++) {
            list.layoutItems();
            custom.getViewTreeObserver().draw();
        }

        check(custom.getBackground() instanceof ChatGlassSurface,
                "Official Account ChatFooterCustom receives ChatGlassSurface background");
        check(custom.getClipToOutline() && custom.getOutlineProvider() != null && custom.getElevation() == 4f,
                "Official Account ChatFooterCustom enables rounded outline clip and elevation");
        android.graphics.Outline outRect = new android.graphics.Outline();
        custom.getOutlineProvider().getOutline(custom, outRect);
        check(outRect.right == 376 && outRect.bottom == 56 && outRect.radius == 24f,
                "Official Account ChatFooterCustom outline uses clamped corner radius (radius=" + outRect.radius + ")");
        check(customLp.leftMargin == 12 && customLp.rightMargin == 12
                        && customLp.bottomMargin == 32 && customLp.topMargin == -(56 + 32)
                        && custom.getHeight() + customLp.topMargin + customLp.bottomMargin == 0,
                "Official Account ChatFooterCustom clears gesture band with zero vertical layout slot");
        check(list.getHeight() == 1000 && list.getPaddingBottom() == 0 && list.tailHeight == 88,
                "Official Account ChatFooterCustom reserves RecyclerView tail obstruction without shrinking list");
        check(ChatWindowInsetsCoordinator.isBottomOwned(activity.getWindow())
                        && uiLayout.getPaddingBottom() == 0 && uiLayout.paint.getAlpha() == 0,
                "Official Account ChatFooterCustom acquires bottom edge-to-edge and suppresses opaque strip");
        check(hairline.getVisibility() == View.GONE,
                "Official Account ChatFooterCustom hides top horizontal hairline divider");
        check(((ColorDrawable) switchBox.getBackground()).getColor() == 0
                        && ((ColorDrawable) menuRow.getBackground()).getColor() == 0
                        && ((ColorDrawable) tabs[0].getBackground()).getColor() == 0,
                "Official Account inner container and opaque resting tab backgrounds become transparent");
        check(tabs[1].getBackground() == transparentRipple && vDividers[0].getVisibility() == View.VISIBLE,
                "Official Account transparent touch ripple and 2px vertical tab dividers stay intact");
        check(!(custom.getBackground() instanceof FloatingChatMultiSelectBar.ButtonsDrawable),
                "Multi-select structural fallback never steals ChatFooterCustom when ChatFooter is GONE");

        // Verify FROSTED and PLAIN material switching on ChatFooterCustom.
        ChatGlassSurface.forced = ChatGlassSurface.PLAIN;
        FloatingChatFooterFeature.refresh();
        android.os.Handler.drain();
        check(custom.getBackground() instanceof android.graphics.drawable.GradientDrawable,
                "PLAIN mode switches ChatFooterCustom to GradientDrawable");
        ChatGlassSurface.forced = ChatGlassSurface.FROSTED;
        FloatingChatFooterFeature.refresh();
        android.os.Handler.drain();
        check(custom.getBackground() instanceof ChatGlassSurface,
                "FROSTED mode restores ChatGlassSurface on ChatFooterCustom");

        // Verify seamless toggle: ChatFooterCustom -> ChatFooter (keyboard input) -> ChatFooterCustom.
        custom.setVisibility(View.GONE);
        footer.setVisibility(View.VISIBLE);
        footer.getViewTreeObserver().draw();
        custom.getViewTreeObserver().draw();
        check(custom.getBackground() == customOrigBg && !custom.getClipToOutline()
                        && customLp.leftMargin == 0 && customLp.topMargin == 0 && customLp.bottomMargin == 0
                        && hairline.getVisibility() == View.VISIBLE && menuRow.getBackground() == menuRowBg,
                "Switching to keyboard ChatFooter cleanly restores ChatFooterCustom appearance and inner chrome"
                        + " (bg=" + (custom.getBackground() == customOrigBg)
                        + " clip=" + custom.getClipToOutline()
                        + " margins=" + customLp.leftMargin + "," + customLp.topMargin + "," + customLp.bottomMargin
                        + " hairline=" + hairline.getVisibility()
                        + " rowBg=" + (menuRow.getBackground() == menuRowBg) + ")");
        check(ChatWindowInsetsCoordinator.isBottomOwned(activity.getWindow())
                        && uiLayout.getPaddingBottom() == 0 && uiLayout.paint.getAlpha() == 0,
                "Handoff to ChatFooter preserves bottom edge-to-edge ownership without flicker");

        footer.setVisibility(View.GONE);
        custom.setVisibility(View.VISIBLE);
        custom.getViewTreeObserver().draw();
        custom.layout(12, 912, 388, 968);
        for (int i = 0; i < 4; i++) {
            list.layoutItems();
            footer.getViewTreeObserver().draw();
            custom.getViewTreeObserver().draw();
        }
        check(custom.getBackground() instanceof ChatGlassSurface
                        && customLp.bottomMargin == 32 && customLp.topMargin == -(56 + 32)
                        && list.tailHeight == 88,
                "Switching back from ChatFooter re-applies floating card style to ChatFooterCustom");

        // RelativeLayout parent keeps side margins + bottom gap without negative topMargin.
        android.widget.RelativeLayout relRoot = new android.widget.RelativeLayout(activity);
        com.tencent.mm.ui.chatting.ChatFooterCustom relCustom =
                new com.tencent.mm.ui.chatting.ChatFooterCustom(activity);
        ViewGroup.MarginLayoutParams relLp = new android.widget.RelativeLayout.LayoutParams(400, 56);
        relRoot.addView(relCustom, relLp);
        relRoot.layout(0, 0, 400, 1000);
        relCustom.layout(0, 944, 400, 1000);
        relRoot.attach();
        dev.weliquid.xposed.XposedBridge.constructed(relCustom);
        relCustom.getViewTreeObserver().draw();
        check(relLp.leftMargin == 12 && relLp.rightMargin == 12
                        && relLp.bottomMargin == 8 && relLp.topMargin == 0,
                "RelativeLayout ChatFooterCustom applies side margins and bottom gap without negative topMargin");

        // Disabling floating footer restores everything including ChattingUILayout strip & tail spacer.
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", false);
        FloatingChatFooterFeature.refresh();
        android.os.Handler.drain();
        list.layoutItems();
        check(custom.getBackground() == customOrigBg && !custom.getClipToOutline()
                        && hairline.getVisibility() == View.VISIBLE
                        && switchBox.getBackground() == switchBg && menuRow.getBackground() == menuRowBg
                        && tabs[0].getBackground() == opaqueTabBg
                        && uiLayout.getPaddingBottom() == 24 && uiLayout.paint.getAlpha() == 255
                        && list.tailHeight == 0,
                "Disabling floating footer fully restores Official Account menu bar, layout padding, paint alpha, and tail");

        ChatGlassSurface.forced = ChatGlassSurface.PLAIN;
        dev.weliquid.WexStore.INSTANCE.flags.clear();
        HostTargetResolver.fail = true;
    }

    private static void panelBackdropsUnifiedWithInputCard() {
        Tree tree = new Tree();
        android.content.Context ctx = tree.footer.getContext();
        RecyclerView list = messageList(tree);
        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);

        ColorDrawable panelBg = new ColorDrawable(0xFFF7F7F7);
        ColorDrawable appBg = new ColorDrawable(0xFFF7F7F7);
        ColorDrawable flipperBg = new ColorDrawable(0xFFFFFFFF);
        ColorDrawable gridBg = new ColorDrawable(0xFFF7F7F7);
        ColorDrawable tileBg = new ColorDrawable(0xFFFFFFFF);
        ColorDrawable smileyWrapBg = new ColorDrawable(0xFFEDEDED);
        ColorDrawable stripBackdropBg = new ColorDrawable(0xFFFFFFFF);
        ColorDrawable tabPillBg = new ColorDrawable(0xFFFFFFFF);
        ColorDrawable emojiBodyBg = new ColorDrawable(0xFFF2F2F2);
        ColorDrawable backspaceBg = new ColorDrawable(0xFFFFFFFF);
        ColorDrawable dividerBg = new ColorDrawable(0xFFE0E0E0);

        tree.panel.setBackground(panelBg);

        // Deep More (AppPanel) subtree down to depth 8
        tree.app.setBackground(appBg);
        android.widget.LinearLayout outerBox = new android.widget.LinearLayout(ctx);
        android.widget.LinearLayout innerBox = new android.widget.LinearLayout(ctx);
        ViewGroup flipper = new ViewGroup(ctx);
        flipper.setBackground(flipperBg);
        ViewGroup appGrid = new ViewGroup(ctx);
        appGrid.setBackground(gridBg);
        android.widget.LinearLayout tile = new android.widget.LinearLayout(ctx);
        tile.setBackground(tileBg);
        android.widget.ImageView tileIcon = new android.widget.ImageView(ctx);
        ColorDrawable iconDrawable = new ColorDrawable(0xFF191919);
        tileIcon.setImageDrawable(iconDrawable);
        tile.addView(tileIcon, new ViewGroup.LayoutParams(48, 48));
        appGrid.addView(tile, new ViewGroup.LayoutParams(72, 72));
        flipper.addView(appGrid, new ViewGroup.LayoutParams(400, 220));
        innerBox.addView(flipper, new ViewGroup.LayoutParams(400, 220));
        outerBox.addView(innerBox, new ViewGroup.LayoutParams(400, 220));
        tree.app.addView(outerBox, new ViewGroup.LayoutParams(400, 220));

        // Deep SmileyPanelImpl-like subtree: full-width tab strip View backdrop + small pill + body + backspace
        ViewGroup smileyRoot = new ViewGroup(ctx);
        smileyRoot.setBackground(smileyWrapBg);
        ViewGroup tabBar = new ViewGroup(ctx);
        View stripBackdrop = new View(ctx);
        stripBackdrop.setBackground(stripBackdropBg);
        View hairline = new View(ctx);
        hairline.setBackground(dividerBg);
        RecyclerView tabRecycler = new RecyclerView(ctx);
        ViewGroup tabPill = new ViewGroup(ctx);
        tabPill.setBackground(tabPillBg);
        tabRecycler.addView(tabPill, new ViewGroup.LayoutParams(56, 44));
        tabBar.addView(stripBackdrop, new ViewGroup.LayoutParams(400, 56));
        tabBar.addView(hairline, new ViewGroup.LayoutParams(400, 1));
        tabBar.addView(tabRecycler, new ViewGroup.LayoutParams(400, 56));
        ViewGroup emojiBody = new ViewGroup(ctx);
        emojiBody.setBackground(emojiBodyBg);
        ViewGroup backspace = new ViewGroup(ctx);
        backspace.setBackground(backspaceBg);
        emojiBody.addView(backspace, new ViewGroup.LayoutParams(64, 48));
        smileyRoot.addView(tabBar, new ViewGroup.LayoutParams(400, 56));
        smileyRoot.addView(emojiBody, new ViewGroup.LayoutParams(400, 300));
        tree.panel.addView(smileyRoot, new ViewGroup.LayoutParams(400, 356));

        // Open More panel (mode = 3)
        overlay.transition(3);
        tree.panel.setVisibility(View.VISIBLE);
        tree.footer.layout(0, 518, 400, 990);
        tree.row.layout(0, 0, 400, 106);
        tree.row.getChildAt(0).layout(0, 40, 400, 100);
        tree.panel.layout(0, 116, 400, 336);
        tree.app.layout(0, 0, 400, 220);
        outerBox.layout(0, 0, 400, 220);
        innerBox.layout(0, 0, 400, 220);
        flipper.layout(0, 0, 400, 220);
        appGrid.layout(0, 0, 400, 220);
        tile.layout(20, 20, 92, 92);
        tileIcon.layout(12, 12, 60, 60);
        smileyRoot.layout(0, 0, 400, 220);
        tabBar.layout(0, 0, 400, 56);
        stripBackdrop.layout(0, 0, 400, 56);
        hairline.layout(0, 55, 400, 56);
        tabRecycler.layout(0, 0, 400, 56);
        tabPill.layout(80, 6, 136, 50);
        emojiBody.layout(0, 56, 400, 220);
        backspace.layout(320, 100, 384, 148);
        for (int i = 0; i < 6; i++) {
            list.layoutItems();
            overlay.apply(3, 0, 356, 10, 12, true);
        }

        check(tree.panel.getBackground() != panelBg && tree.app.getBackground() != appBg
                        && flipper.getBackground() != flipperBg && appGrid.getBackground() != gridBg,
                "deep More/AppPanel full-width containers are cleared to unify material with input card");
        check(smileyRoot.getBackground() != smileyWrapBg && stripBackdrop.getBackground() != stripBackdropBg
                        && emojiBody.getBackground() != emojiBodyBg,
                "deep Emoji/SmileyPanel containers and full-width tab strip backdrop are cleared to unify material");
        check(tile.getBackground() == tileBg && tabPill.getBackground() == tabPillBg
                        && backspace.getBackground() == backspaceBg && hairline.getBackground() == dividerBg
                        && tileIcon.getDrawable() == iconDrawable,
                "small icon tiles, selected emoji tab pill, backspace button, thin divider, and icons stay intact");

        overlay.restore();
        check(tree.panel.getBackground() == panelBg && tree.app.getBackground() == appBg
                        && flipper.getBackground() == flipperBg && appGrid.getBackground() == gridBg
                        && smileyRoot.getBackground() == smileyWrapBg && stripBackdrop.getBackground() == stripBackdropBg
                        && emojiBody.getBackground() == emojiBodyBg,
                "restore recovers every cleared deep More and Emoji panel background");
    }

    /** Sliding a chat horizontally across window edges must never classify as TOO_SMALL, shrink
     *  visibleFooterBounds horizontally, inflate rightMargin, or tear down overlay/tail spacing. */
    private static void horizontalSlidePreservesOverlayAndTail() throws Throwable {
        HostTargetResolver.fail = false;
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", true);
        BubbleSettings.values.put("floating_chat_footer_side_margin", 12);
        BubbleSettings.values.put("floating_chat_footer_bottom_gap", 10);
        FloatingChatFooterFeature.init(ChatFooterOverlayChecks.class.getClassLoader());
        FloatingChatFooterFeature.refresh();
        android.os.Handler.drain();

        android.content.Context context = new android.content.Context();
        ViewGroup windowRoot = new ViewGroup(context);
        windowRoot.layout(0, 0, 400, 1000);
        windowRoot.attach();

        Tree tree = new Tree();
        tree.root.detach();
        windowRoot.addView(tree.root, new ViewGroup.LayoutParams(400, 1000));
        RecyclerView list = messageList(tree);
        tree.footer.layout(12, 874, 388, 1346);
        tree.row.layout(0, 0, 376, 106);
        tree.row.getChildAt(0).layout(0, 40, 376, 100);
        tree.panel.layout(0, 116, 376, 472);
        dev.weliquid.xposed.XposedBridge.constructed(tree.footer);
        for (int i = 0; i < 6; i++) {
            list.layoutItems();
            tree.footer.getViewTreeObserver().draw();
        }
        java.lang.reflect.Method existing = FloatingChatFooterFeature.class.getDeclaredMethod("existing", View.class);
        existing.setAccessible(true);
        Object state = existing.invoke(null, tree.footer);
        java.lang.reflect.Field overlayField = state.getClass().getDeclaredField("overlay");
        overlayField.setAccessible(true);
        check(overlayField.get(state) instanceof ChatFooterOverlay, "settled chat installs overlay before slide");
        check(list.tailHeight == 126, "settled chat establishes 126px tail before slide");

        Rect bounds = new Rect();
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) tree.footer.getLayoutParams();
        for (float tx : new float[]{400f, 280f, 180f, 60f}) {
            tree.root.setTranslationX(tx);
            check(FloatingFooterLayout.isHorizontallySliding(tree.root),
                    "host is recognized as horizontally sliding at tx=" + tx);
            check(FloatingFooterLayout.contentBounds(tree.root, bounds) && bounds.width() == 400,
                    "contentBounds retains full 400px window width during slide tx=" + tx);
            check(FloatingFooterLayout.visibleFooterBounds(tree.footer).width() == tree.footer.getWidth(),
                    "visibleFooterBounds avoids horizontal outline clipping during slide tx=" + tx);
            for (int f = 0; f < 3; f++) {
                list.layoutItems();
                tree.footer.getViewTreeObserver().draw();
            }
            check(overlayField.get(state) instanceof ChatFooterOverlay,
                    "horizontal slide never tears down overlay at tx=" + tx);
            check(list.tailHeight == 126, "horizontal slide preserves tailHeight=126 at tx=" + tx);
            check(lp.rightMargin == 12 && lp.leftMargin == 12,
                    "horizontal slide keeps symmetric 12px side margins at tx=" + tx);
        }

        tree.root.setTranslationX(0f);
        check(!FloatingFooterLayout.isHorizontallySliding(tree.root),
                "resting at tx=0 exits horizontal sliding state");
        dev.weliquid.WexStore.INSTANCE.flags.put("floating_chat_footer_enabled", false);
        FloatingChatFooterFeature.refresh();
        android.os.Handler.drain();
        BubbleSettings.values.clear();
    }

    /** First margin commit must synchronously seed ChatTailSpacer before the RecyclerView grows
     *  behind the footer, so messages never drop down and snap back up across 3 settling frames. */
    private static void initialCommitPreSeedsTailWithoutDrop() {
        Tree tree = new Tree();
        RecyclerView list = new RecyclerView(tree.footer.getContext());
        tree.root.addView(list, 0, new ViewGroup.LayoutParams(400, 874));
        list.layout(0, 0, 400, 874);
        list.contentHeight = 2000;
        list.scrollOffset = 2000 - 874;

        ChatFooterOverlay overlay = new ChatFooterOverlay(tree.footer);
        check(!overlay.apply(0, 0, 356, 10, 12, true), "pass 1 remains candidate");
        check(!overlay.apply(0, 0, 356, 10, 12, true), "pass 2 settles candidate");
        check(overlay.apply(0, 0, 356, 10, 12, true), "pass 3 commits negative footer margins");

        check(list.decorations.size() == 1, "initial commit attaches ChatTailSpacer immediately");
        h3 state = new h3(); state.count = 1;
        Rect offsets = new Rect();
        list.decorations.get(0).getItemOffsets(offsets, new View(tree.footer.getContext()), list, state);
        check(offsets.bottom == 126, "initial commit pre-seeds 126px tail offset before list expansion");

        // Now the LinearLayout expands RecyclerView to full 1000px height on the very next layout pass.
        list.layout(0, 0, 400, 1000);
        list.layoutItems();
        check(list.tailHeight == 126, "expanded list immediately receives 126px tail on frame 1");
        check(list.contentHeight - list.scrollOffset == 874,
                "last message stays anchored at y=874 with zero downward drop on initial commit");
        overlay.restore();
    }

    private static final class Tree {
        final com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout root;
        final ChatFooter footer;
        final ViewGroup row;
        final ChatFooterBottom panel;
        final AppPanel app;
        final ColorDrawable original = new ColorDrawable(0xFFFFFFFF);
        Tree() {
            android.content.Context context = new android.content.Context();
            root = new com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout(context);
            footer = new ChatFooter(context); row = new ViewGroup(context);
            panel = new ChatFooterBottom(context); app = new AppPanel(context);
            root.addView(footer, new ViewGroup.MarginLayoutParams(400, 472));
            footer.addView(row, new ViewGroup.LayoutParams(400, 106));
            row.addView(new EditText(context), new ViewGroup.LayoutParams(400, 60));
            footer.addView(panel, new ViewGroup.LayoutParams(400, 356));
            panel.addView(app, new ViewGroup.LayoutParams(400, 356));
            root.layout(0, 0, 400, 1000); footer.layout(0, 0, 400, 472);
            row.layout(0, 0, 400, 106); row.getChildAt(0).layout(0, 40, 400, 100);
            panel.layout(0, 116, 400, 472); app.layout(0, 0, 400, 356);
            app.setPadding(0, 10, 0, 10); app.p0 = 356;
            row.setBackground(original); panel.setVisibility(View.GONE);
            root.attach();
        }
    }

    private static void check(boolean value, String message) {
        assertions++; if (!value) throw new AssertionError(message);
    }
}
