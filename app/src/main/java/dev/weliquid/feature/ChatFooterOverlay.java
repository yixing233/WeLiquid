package dev.weliquid.feature;

import android.animation.ValueAnimator;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.LinearInterpolator;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.IdentityHashMap;
import java.util.Map;

/** Native integration of the device-verified footer geometry (2026-11-19). */
final class ChatFooterOverlay {
    private static final int QUOTE_TEXT = 0x7f094939;
    private static final int QUOTE_ROW = 0x7f09493c;
    private static final int QUOTE_ACTION = 0x7f09493b;
    private static final String PANEL = "com.tencent.mm.pluginsdk.ui.chat.ChatFooterBottom";
    private static final String APP = "com.tencent.mm.pluginsdk.ui.chat.AppPanel";
    final View footer;
    Geometry candidate, applied;
    int stable;
    boolean changed;
    View morePanel, moreApp;
    ViewGroup.LayoutParams moreParams;
    int originalHeight, originalPort, ownedHeight, ownedPort;
    float originalTranslation;
    boolean translationOwned;
    View translationParent, translationRoot;
    ViewGroup clipParent;
    boolean clipChildren, clipPadding;
    private final Map<View, Drawable> backgrounds = new IdentityHashMap<>();
    private final Map<View, Drawable> cleared = new IdentityHashMap<>();
    private ChatTailSpacer tail;
    private ValueAnimator expansion;
    private View animationParent, animationRoot;
    private float startTop, animationFrom, animationFraction, animationShift;
    private boolean animateNext;
    private boolean holding;
    private float heldTranslation, hostTranslation;
    private final int[] screenLocation = new int[2];
    private int settlingFrames;
    private float nativeShift;
    private int tailFooterTop = Integer.MIN_VALUE, tailViewport = -1;
    private boolean returningToIme;
    private View clippedPanel;
    private Rect originalPanelClip, ownedPanelClip;

    ChatFooterOverlay(View footer) { this.footer = footer; }

    static final class Geometry {
        int height, card, visible, gap, side, mode, panelHeight, quoteHeight;
        boolean open;
        boolean same(Geometry other) {
            return other != null && height == other.height && card == other.card
                    && visible == other.visible && gap == other.gap && side == other.side
                    && mode == other.mode && panelHeight == other.panelHeight && open == other.open
                    && quoteHeight == other.quoteHeight;
        }
    }

    static View component(View root, String name) {
        return component(root, name, new int[]{0}, 0);
    }

    private static View component(View view, String name, int[] budget, int depth) {
        if (view == null || depth > 12 || ++budget[0] > 512) return null;
        if (name.equals(view.getClass().getName())) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = component(group.getChildAt(i), name, budget, depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    static View input(View root) {
        if (root == null || !root.isShown()) return null;
        View shown = input(root, new int[]{0}, 0, true);
        return shown != null ? shown : input(root, new int[]{0}, 0, false);
    }

    private static View input(View view, int[] budget, int depth, boolean requireShown) {
        int limit = requireShown ? 256 : 512;
        if (view == null || depth > 14 || ++budget[0] > limit) return null;
        if (requireShown && !view.isShown()) return null;
        if (view instanceof EditText && (!requireShown || view.getWidth() > 0)) return view;
        if (PANEL.equals(view.getClass().getName()) || APP.equals(view.getClass().getName())) return null;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View found = input(group.getChildAt(i), budget, depth + 1, requireShown);
                if (found != null) return found;
            }
        }
        return null;
    }

    static View quote(View footer) {
        if (footer == null) return null;
        // WeChat 8.0.76: the native quote row is a sibling immediately below the editor row.
        View row = footer.findViewById(QUOTE_ROW);
        if (!(row instanceof android.widget.LinearLayout) || !row.isShown() || row.getHeight() == 0
                || !(row.findViewById(QUOTE_TEXT) instanceof TextView)
                || row.findViewById(QUOTE_ACTION) == null) return null;
        return row;
    }

    // Shared by fit and overlay only within one apply pass. Never retain native views across draws.
    static final class Input {
        final View panel, editor, voice, quote;
        private int height = -1;

        Input(View panel, View editor, View voice, View quote) {
            this.panel = panel;
            this.editor = editor;
            this.voice = voice;
            this.quote = quote;
        }

        int height(View footer) {
            if (height < 0) height = inputHeight(footer, panel, editor, voice, quote);
            return height;
        }
    }

    int inputHeight(View panel) {
        return inputHeight(footer, panel, input(footer), ChatVoiceInputPanel.find(footer), quote(footer));
    }

    private static int inputHeight(View footer, View panel, View anchor, View voice, View quote) {
        // Voice input is a direct child with its own native slide animation.
        // Its translation must not move the footer's reserved geometry too.
        if (voice != null) return Math.min(footer.getHeight(), voice.getTop() + voice.getHeight());
        int footerHeight = footer.getHeight();
        if (!(footer instanceof ViewGroup) || anchor == null || footerHeight <= 0) return 0;
        boolean panelShown = panel != null && panel.isShown() && panel.getHeight() > 0;
        boolean panelCollapsed = panel == null || (!panel.isShown() && panel.getHeight() <= 0);
        int panelTop = panelShown ? bounds(footer, panel).top : 0;
        int card = 0, pad = Math.round(10f * footer.getResources().getDisplayMetrics().density);
        View shownHost = null;
        for (View row = anchor; row != null && row != footer;
             row = row.getParent() instanceof View ? (View) row.getParent() : null) {
            if (!row.isShown()) continue;
            if (shownHost == null) shownHost = row;
            if (contains(row, panel)) continue;
            card = Math.max(card, bandBottom(footer, row, footerHeight, panelTop, panelCollapsed, pad));
        }
        if (quote != null) card = Math.max(card, bandBottom(footer, quote, footerHeight, panelTop, panelCollapsed, pad));
        if (card == 0) {
            View host = shownHost != null ? shownHost : footer;
            if (host instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) host;
                for (int i = 0; i < group.getChildCount(); i++) {
                    View child = group.getChildAt(i);
                    if (!child.isShown() || contains(child, panel)
                            || PANEL.equals(child.getClass().getName())
                            || APP.equals(child.getClass().getName())) continue;
                    card = Math.max(card, bandBottom(footer, child, footerHeight, panelTop, panelCollapsed, pad));
                }
            }
        }
        return card;
    }

    private static boolean contains(View ancestor, View descendant) {
        for (View current = descendant; current != null;
             current = current.getParent() instanceof View ? (View) current.getParent() : null) {
            if (current == ancestor) return true;
        }
        return false;
    }

    private static int bandBottom(View footer, View view, int footerHeight, int panelTop, boolean panelCollapsed, int pad) {
        Rect rect = bounds(footer, view);
        if (rect.bottom <= 0 || (panelTop > 0 && rect.bottom > panelTop)) return 0;
        if (rect.bottom < footerHeight) return Math.min(footerHeight, rect.bottom + pad);
        return panelCollapsed && rect.bottom == footerHeight ? footerHeight : 0;
    }

    private static Rect bounds(View footer, View child) {
        Rect result = new Rect();
        child.getDrawingRect(result);
        ((ViewGroup) footer).offsetDescendantRectToMyCoords(child, result);
        return result;
    }

    void beforeContentResize() {
        // Capture the end anchor before the native quote adds height or moves the IME.
        if (tail != null) tail.transition();
    }

    void transition(int mode) {
        if (tail != null) tail.transition();
        boolean opening = mode == 2 || mode == 3;
        boolean witnessed = applied != null && (mode != applied.mode || expansion != null);
        startTop = screenTop();
        cancelExpansion();
        returningToIme = mode == 1 && applied != null && applied.open;
        nativeShift = 0f;
        animateNext = (opening || returningToIme) && witnessed && footer.isLaidOut() && ValueAnimator.areAnimatorsEnabled();
        if (animateNext) {
            animationParent = footer.getParent() instanceof View ? (View) footer.getParent() : null;
            animationRoot = footer.getRootView();
        }
        settlingFrames = 0;
        restoreMore();
        if (mode != 2 && mode != 3) translationOwned = false;
        candidate = null; stable = 0;
    }

    boolean nativeImeScroll(int lift) {
        if (!returningToIme || (!animateNext && expansion == null)) return false;
        nativeShift = -Math.max(0, lift);
        return true;
    }

    void afterNativeScroll() {
        // The native scroller writes translation during draw, after preDraw.
        // Keep the active interpolation authoritative for that very first frame.
        if (animateNext) holdPosition();
        else if (expansion != null) positionExpansion();
    }

    void nativePortChanged(View app, int height) {
        if (app == moreApp && height > 0) {
            originalPort = height;
            originalHeight = height;
        }
    }

    int moreHeight(int limit) {
        int dp = BubbleSettings.readInt("floating_chat_footer_more_height_dp", 220, 220, 360);
        return Math.min(limit, Math.round(dp * density()));
    }

    boolean apply(int mode, int depth, int natural, int gapDp, int sideDp, boolean preDraw) {
        return apply(mode, depth, natural, gapDp, sideDp, preDraw, null);
    }

    boolean apply(int mode, int depth, int natural, int gapDp, int sideDp, boolean preDraw, Input measured) {
        changed = false;
        if (!preDraw || depth > 0 || footer.getHeight() <= 0) return false;
        if (animateNext) holdPosition();
        if (expansion != null) positionExpansion();
        if (applied != null && !animateNext && !footer.isLayoutRequested()) updateTail();
        View panel = measured != null ? measured.panel : component(footer, PANEL);
        View voice = measured != null ? measured.voice : ChatVoiceInputPanel.find(footer);
        // A native closed panel can remain VISIBLE behind negative margins.
        // Only a witnessed switch identifies an open panel.
        boolean open = voice == null && (mode == 2 || mode == 3);
        if (open && panel != null && panel.isShown()) clearPanelBackdrops(panel);
        if (open && (panel == null || !panel.isShown() || panel.getHeight() <= 0
                || panel.isLayoutRequested())) return awaitGeometry();
        View editor = measured != null ? measured.editor : input(footer);
        View quote = measured != null ? measured.quote : quote(footer);
        int card = measured != null ? measured.height(footer) : inputHeight(footer, panel, editor, voice, quote);
        if (card <= 0) return awaitGeometry();
        Geometry next = new Geometry();
        next.height = footer.getHeight(); next.card = card; next.mode = mode; next.open = open;
        next.quoteHeight = quote == null ? 0 : quote.getHeight();
        next.visible = open ? Math.max(card, bounds(footer, panel).bottom) : card;
        next.panelHeight = open ? panel.getHeight() : 0;
        next.gap = Math.round(gapDp * density()); next.side = Math.round(sideDp * density());
        View host = footer.getParent() instanceof View ? (View) footer.getParent() : footer;
        next.gap += Math.max(FloatingFooterLayout.remainingBottom(host), FloatingFooterLayout.pillClearance(host))
                - FloatingFooterLayout.bottomCorrection(host);
        if (open && !animateNext) clearNativeLift();
        if (footer.isLayoutRequested()) { stable = 0; return awaitGeometry(); }
        // A measured quote resize moves the entire stack by exactly the new
        // space. Commit before drawing the editor against the old, shorter clip.
        if (applied != null && next.quoteHeight != applied.quoteHeight && !animateNext && expansion == null
                && next.mode == applied.mode && next.panelHeight == applied.panelHeight && next.open == applied.open
                && next.card != applied.card && next.visible - applied.visible == next.card - applied.card
                && next.height - applied.height == next.card - applied.card) {
            candidate = next;
            stable = 2;
        }
        if (!next.same(candidate)) { candidate = next; stable = 0; return awaitGeometry(); }
        if (++stable < 2) return awaitGeometry();
        if (open && resizePanel(panel, natural, mode, panelLimit(card, next.gap))) {
            candidate = null; stable = 0; changed = true; return true;
        }
        if (!(footer.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) {
            if (animateNext) { animateNext = false; cancelExpansion(); }
            return false;
        }
        if (animateNext) {
            releasePosition();
            if (open) clearNativeLift();
        }
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) footer.getLayoutParams();
        int top = -(next.visible + next.gap), bottom = -next.height - top;
        boolean firstCommit = applied == null;
        boolean retarget = expansion != null && !next.same(applied);
        float from = retarget ? screenTop() : startTop;
        changed = params.topMargin != top || params.bottomMargin != bottom
                || params.leftMargin != next.side || params.rightMargin != next.side;
        applied = next;
        if (changed) {
            params.topMargin = top; params.bottomMargin = bottom;
            params.leftMargin = next.side; params.rightMargin = next.side;
            footer.setLayoutParams(params);
        }
        if (firstCommit) seedTail(next.visible + next.gap);
        if (animateNext || retarget) {
            animateNext = false;
            startExpansion(from);
        }
        clearBackdrops(footer, editor, voice, 0, 0);
        if (open && panel != null && panel.isShown()) clearPanelBackdrops(panel);
        updatePanelClip(panel, open);
        return changed;
    }

    private boolean awaitGeometry() {
        // Hide only the bounded native re-layout before the first animated frame.
        // A panel that never becomes measurable must not hold the window's drawing.
        if (animateNext && settlingFrames++ < 12) changed = true;
        else if (animateNext) {
            animateNext = false;
            cancelExpansion();
        }
        retry();
        return changed;
    }

    private float screenTop() {
        footer.getLocationOnScreen(screenLocation);
        return screenLocation[1];
    }

    private void clearNativeLift() {
        if (footer.getTranslationY() == animationShift) return;
        originalTranslation = footer.getTranslationY(); translationOwned = true;
        translationParent = footer.getParent() instanceof View ? (View) footer.getParent() : null;
        translationRoot = footer.getRootView();
        footer.setTranslationY(animationShift);
    }

    // The host can resize the window and scroll the footer several times before
    // panel geometry settles. Correct only the rendered position, never its layout.
    private void holdPosition() {
        if (footer.getParent() != animationParent || footer.getRootView() != animationRoot) {
            animateNext = false;
            cancelExpansion();
            return;
        }
        float current = footer.getTranslationY();
        if (!holding || current != heldTranslation) hostTranslation = current;
        heldTranslation = current + (startTop - screenTop());
        holding = heldTranslation != hostTranslation;
        if (heldTranslation != current) footer.setTranslationY(heldTranslation);
    }

    private void releasePosition() {
        if (!holding) return;
        holding = false;
        if (footer.getTranslationY() == heldTranslation) {
            boolean sameHost = footer.getParent() == animationParent && footer.getRootView() == animationRoot;
            footer.setTranslationY(sameHost ? hostTranslation : 0f);
        }
    }

    private void startExpansion(float from) {
        cancelExpansion();
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        animationParent = footer.getParent() instanceof View ? (View) footer.getParent() : null;
        animationRoot = footer.getRootView();
        animationFrom = from;
        expansion = ValueAnimator.ofFloat(0f, 1f);
        expansion.setDuration(220L);
        expansion.setInterpolator(new LinearInterpolator());
        expansion.addUpdateListener(animation -> {
            if (animation != expansion) return;
            if (!footer.isAttachedToWindow() || footer.getParent() != animationParent
                    || footer.getRootView() != animationRoot) { cancelExpansion(); return; }
            animationFraction = (Float) animation.getAnimatedValue();
            positionExpansion();
            // Reserve the next scroll range before traversal, so pre-draw can
            // follow the end after layout in the same frame as the moving card.
            if (!footer.isLayoutRequested()) updateTail();
            if (animation.getAnimatedFraction() >= 1f) {
                expansion = null;
                animationParent = animationRoot = null;
                restorePanelClip();
            }
            footer.invalidateOutline();
            retry();
        });
        expansion.start();
    }

    private void positionExpansion() {
        // IME resize and ancestor translations can change the final screen position
        // after the panel switch. Rebase each pre-draw without moving the origin.
        float target = screenTop() - Math.round(footer.getTranslationY()) + nativeShift;
        animationShift = (animationFrom - target) * (1f - animationFraction);
        footer.setTranslationY(nativeShift + animationShift);
        updatePanelClip(component(footer, PANEL), applied != null && applied.open);
    }

    private void cancelExpansion() {
        releasePosition();
        ValueAnimator previous = expansion;
        expansion = null;
        if (previous != null) previous.cancel();
        if (animationShift != 0f && footer.getTranslationY() == nativeShift + animationShift) footer.setTranslationY(nativeShift);
        animationShift = 0f;
        animationParent = animationRoot = null;
        restorePanelClip();
    }

    int visibleHeight() {
        if (applied == null) return 0;
        return expansion == null ? applied.visible
                : Math.max(applied.card, Math.round(applied.visible - animationShift));
    }

    private void updatePanelClip(View panel, boolean open) {
        if (!open || expansion == null || panel == null) { restorePanelClip(); return; }
        if (clippedPanel != panel) {
            restorePanelClip(); clippedPanel = panel; originalPanelClip = panel.getClipBounds();
        }
        Rect next = new Rect();
        next.right = panel.getWidth(); next.bottom = Math.max(0, visibleHeight() - bounds(footer, panel).top);
        if (!sameClip(ownedPanelClip, next)) {
            ownedPanelClip = next; panel.setClipBounds(next);
        }
    }

    private void restorePanelClip() {
        if (clippedPanel != null && ownedPanelClip != null && sameClip(ownedPanelClip, clippedPanel.getClipBounds()))
            clippedPanel.setClipBounds(originalPanelClip);
        clippedPanel = null; originalPanelClip = ownedPanelClip = null;
    }

    private static boolean sameClip(Rect a, Rect b) {
        return a != null && b != null && a.left == b.left && a.top == b.top && a.right == b.right && a.bottom == b.bottom;
    }

    private int panelLimit(int card, int gap) {
        View parent = footer.getParent() instanceof View ? (View) footer.getParent() : null;
        Rect visible = new Rect();
        if (parent == null || !FloatingFooterLayout.contentBounds(parent, visible)) return 0;
        return Math.max(0, visible.height() - card - gap);
    }

    private boolean resizePanel(View panel, int natural, int mode, int limit) {
        View app = component(panel, APP);
        if (panel == null || panel.getLayoutParams() == null) return false;
        try {
            int measured = panel.getHeight();
            int nativeHeight = Math.max(natural, morePanel == panel ? originalHeight : measured);
            int target = Math.min(limit, mode == 3 ? moreHeight(nativeHeight) : nativeHeight);
            int inner = app == null ? 0 : Math.max(0, target - app.getPaddingTop() - app.getPaddingBottom());
            int port = app == null ? 0 : field(app.getClass(), "p0").getInt(app);
            ViewGroup.LayoutParams params = panel.getLayoutParams();
            if (target <= 0 || params.height == target && measured == target
                    && (app == null || port == inner && (mode != 3 || app.getHeight() == target))) return false;
            if (morePanel != panel || moreParams != params) {
                restoreMore();
                morePanel = panel; moreApp = app; moreParams = params;
                originalHeight = Math.max(measured, natural); originalPort = port;
            }
            if (app != null) FloatingChatFooterFeature.setAppPanelHeight(app, inner, true);
            ownedPort = inner; ownedHeight = target;
            params.height = target; panel.setLayoutParams(params);
            return true;
        } catch (ReflectiveOperationException error) {
            report("more-panel", error); return false;
        }
    }

    private void restoreMore() {
        if (morePanel == null) return;
        try {
            if (morePanel.getLayoutParams() == moreParams && moreParams.height == ownedHeight) {
                moreParams.height = originalHeight; morePanel.setLayoutParams(moreParams);
            }
            if (moreApp != null && field(moreApp.getClass(), "p0").getInt(moreApp) == ownedPort)
                FloatingChatFooterFeature.setAppPanelHeight(moreApp, originalPort, true);
        } catch (ReflectiveOperationException error) { report("more-restore", error); }
        morePanel = moreApp = null; moreParams = null;
    }

    private void clearBackdrops(View view, View editor, View voice, int depth, int offset) {
        if (editor == null || depth > 3 || !(view instanceof ViewGroup) || applied == null) return;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            // Only editor ancestors own the card fill. Sibling controls own their press feedback.
            if (!(child instanceof ViewGroup) || child == voice || !child.isShown()
                    || !contains(child, editor)) continue;
            int top = offset + child.getTop();
            Drawable background = child.getBackground();
            boolean inCard = top < applied.card && top + child.getHeight() <= applied.card + 12;
            if (inCard && !child.isClickable() && background instanceof ColorDrawable && !background.isStateful()) {
                clearDrawableBackdrop(child);
            }
            clearBackdrops(child, editor, null, depth + 1, top);
            return;
        }
    }

    /**
     * Clears opaque backdrops throughout AppPanel / SmileyPanelImpl containers so the
     * expanded emoji and more panels share the exact glass/surface material of the input card,
     * while preserving small icon tile cards, tab pills, handles and backspace buttons.
     */
    private void clearPanelBackdrops(View panel) {
        if (panel == null || !panel.isShown()) return;
        int panelWidth = panel.getWidth() > 0 ? panel.getWidth() : footer.getWidth();
        clearPanelSubtree(panel, panelWidth, 0, new int[]{0});
    }

    private void clearPanelSubtree(View node, int panelWidth, int depth, int[] visited) {
        if (node == null || depth > 10 || visited[0] >= 256 || !node.isShown()) return;
        visited[0]++;
        if (node instanceof ImageView || node instanceof TextView) return;
        int width = node.getWidth();
        if (depth > 0 && panelWidth > 0 && width < panelWidth * 0.6f) return;
        if (depth == 0 || node instanceof ViewGroup || node.getHeight() >= Math.round(12 * density())) {
            clearDrawableBackdrop(node);
        }
        if (node instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) node;
            for (int i = 0; i < group.getChildCount() && visited[0] < 256; i++) {
                clearPanelSubtree(group.getChildAt(i), panelWidth, depth + 1, visited);
            }
        }
    }

    private void clearDrawableBackdrop(View node) {
        Drawable background = node.getBackground();
        if (background != null && !(background instanceof ChatGlassSurface)
                && !(background instanceof ColorDrawable && ((ColorDrawable) background).getColor() == 0)
                && background != cleared.get(node)) {
            backgrounds.put(node, background);
            Drawable replacement = new ColorDrawable(0);
            cleared.put(node, replacement);
            node.setBackground(replacement);
        }
    }

    private View ensureTailList() {
        if (!(footer.getParent() instanceof ViewGroup)) return null;
        ViewGroup parent = (ViewGroup) footer.getParent();
        if (clipParent != parent) {
            if (tail != null) { tail.release(); tail = null; }
            restoreClips();
            clipParent = parent; clipChildren = parent.getClipChildren(); clipPadding = parent.getClipToPadding();
        }
        parent.setClipChildren(false); parent.setClipToPadding(false);
        View list = null;
        for (int i = 0; i < parent.getChildCount() && list == null; i++)
            if (parent.getChildAt(i) != footer) list = ChatTailSpacer.recycler(parent.getChildAt(i));
        if (list == null) {
            if (tail != null) { tail.release(); tail = null; }
            return null;
        }
        if (tail == null || tail.view() != list) {
            if (tail != null) tail.release();
            tail = ChatTailSpacer.obtain(list);
        }
        return tail == null ? null : list;
    }

    private void seedTail(int expectedObstruction) {
        if (expectedObstruction <= 0) return;
        View list = ensureTailList();
        if (list == null || tail == null) return;
        tail.seed(Math.min(list.getHeight(), expectedObstruction));
    }

    private void updateTail() {
        View list = ensureTailList();
        if (list == null || tail == null) return;
        ViewGroup parent = (ViewGroup) footer.getParent();
        int[] footerAt = new int[2], listAt = new int[2];
        footer.getLocationOnScreen(footerAt); list.getLocationOnScreen(listAt);
        // Screen coordinates already include IME translation and viewport resize.
        // Reserving the lift again would leave an extra keyboard-sized blank tail.
        // A bottom pull-bounce is excluded: the host scrolls its pull view or translates its content,
        // and following it made the bounce settle behind the card before the tail returned.
        int obstruction = Math.max(0, Math.min(list.getHeight(),
                listAt[1] + ChatTailSpacer.pullOffset(list, parent) + list.getHeight() - footerAt[1]));
        boolean moving = tailFooterTop != Integer.MIN_VALUE && (tailFooterTop != footerAt[1] || tailViewport != list.getHeight());
        tailFooterTop = footerAt[1];
        tailViewport = list.getHeight();
        if (!tail.update(obstruction, expansion != null || moving)) retry();

        // The frame about to draw still shows the stale gap above a new message; skip it,
        // the decoration relayout redraws on the next frame.
        if (tail.takeRelayout()) changed = true;
    }

    void restore() {
        animateNext = false;
        cancelExpansion();
        restoreMore();
        if (tail != null) tail.release();
        tail = null;
        restoreClips();
        for (Map.Entry<View, Drawable> entry : backgrounds.entrySet())
            if (entry.getKey().getBackground() == cleared.get(entry.getKey()))
                entry.getKey().setBackground(entry.getValue());
        backgrounds.clear(); cleared.clear();
        if (translationOwned && footer.getTranslationY() == 0f && footer.getParent() == translationParent
                && footer.getRootView() == translationRoot) footer.setTranslationY(originalTranslation);
        translationOwned = false;
        translationParent = translationRoot = null;
        candidate = applied = null; stable = 0;
    }

    private void restoreClips() {
        if (clipParent != null) {
            if (!clipParent.getClipChildren()) clipParent.setClipChildren(clipChildren);
            if (!clipParent.getClipToPadding()) clipParent.setClipToPadding(clipPadding);
        }
        clipParent = null;
    }

    private void retry() { footer.postInvalidateOnAnimation(); }
    private float density() { return footer.getResources().getDisplayMetrics().density; }
    static Field field(Class<?> type, String name) throws NoSuchFieldException {
        for (Class<?> owner = type; owner != null; owner = owner.getSuperclass())
            try { Field field = owner.getDeclaredField(name); field.setAccessible(true); return field; }
            catch (NoSuchFieldException ignored) { }
        throw new NoSuchFieldException(name);
    }
    static Method method(Class<?> type, String name, Class<?>... parameters) throws NoSuchMethodException {
        for (Class<?> owner = type; owner != null; owner = owner.getSuperclass())
            try { Method method = owner.getDeclaredMethod(name, parameters); method.setAccessible(true); return method; }
            catch (NoSuchMethodException ignored) { }
        throw new NoSuchMethodException(name);
    }
    private static void report(String stage, Throwable error) {
        dev.weliquid.xposed.XposedBridge.log("WEX: footer-overlay " + stage + " " + error.getClass().getSimpleName());
    }
}
