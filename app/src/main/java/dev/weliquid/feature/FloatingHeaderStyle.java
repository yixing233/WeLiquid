package dev.weliquid.feature;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsetsController;
import android.widget.FrameLayout;
import android.widget.RelativeLayout;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/** Restorable integrated and separated header visuals, following WeKit's geometry. */
final class FloatingHeaderStyle {
    private static final String TAG_SHADOW_LAYER = "wex.floating_header.shadow_layer";
    private static final java.util.WeakHashMap<RelativeLayout, WeakReference<View>> DECORATIONS =
            new java.util.WeakHashMap<>();
    private FloatingHeaderStyle() { }

    static void invalidateSeparated(RelativeLayout root) {
        if (root == null) return;
        WeakReference<View> ref = DECORATIONS.get(root);
        View deco = ref == null ? null : ref.get();
        if (deco != null) deco.invalidate();
    }

    static final class CardState {
        final View view; final Drawable background; final ViewOutlineProvider outline;
        final boolean clip; final float elevation, translation; final android.animation.StateListAnimator animator;
        final ViewOutlineProvider owned;
        /** Card height limit in px read by {@link #owned}; -1 = the whole view. */
        final int[] heightLimit;
        CardState(View view, ViewOutlineProvider owned, int[] heightLimit) {
            this.view=view; background=view.getBackground(); outline=view.getOutlineProvider(); clip=view.getClipToOutline();
            elevation=view.getElevation(); translation=view.getTranslationZ(); animator=view.getStateListAnimator(); this.owned=owned;
            this.heightLimit=heightLimit;
        }
    }

    static CardState applyCard(View view, CardState state, int cornerDp, int elevationDp) {
        return applyCard(view, state, cornerDp, elevationDp, ChatGlassSurface.PLAIN, 0);
    }

    /** Same card fit, optionally carrying the home-bar liquid glass instead of a solid fill. */
    static CardState applyCard(View view, CardState state, int cornerDp, int elevationDp,
                               int glassMode, int glassBlurDp) {
        return applyCard(view, state, cornerDp, elevationDp, glassMode, glassBlurDp, "chat_header");
    }

    static CardState applyCard(View view, CardState state, int cornerDp, int elevationDp,
                               int glassMode, int glassBlurDp, String component) {
        final float density = view.getResources().getDisplayMetrics().density;
        final float radius = cornerDp * density;
        if (state == null || state.view != view) {
            // Never snapshot our own material as the host's background: a stale glass
            // surface must not come back on restore.
            if (view.getBackground() instanceof ChatGlassSurface) {
                ((ChatGlassSurface) view.getBackground()).stop();
                view.setBackground(null);
            }
            final int[] limit = {-1};
            ViewOutlineProvider owned = new ViewOutlineProvider() {
                @Override public void getOutline(View target, Outline outline) {
                    int height = limit[0] > 0 ? Math.min(limit[0], target.getHeight()) : target.getHeight();
                    outline.setRoundRect(0, 0, target.getWidth(), Math.max(1, height), radius);
                }
            };
            state = new CardState(view, owned, limit);
        }
        int color = sampleColor(view);
        Drawable current = view.getBackground();
        if (glassMode != ChatGlassSurface.PLAIN) {
            // The header keeps its own outline clip and elevation; only the fill changes.
            if (current instanceof ChatGlassSurface) {
                ((ChatGlassSurface) current).material(component).configure(color, radius, density,
                        SettingsTheme.isDark(view.getContext()), glassMode, glassBlurDp);
            } else {
                ChatGlassSurface surface = new ChatGlassSurface(view).material(component);
                surface.configure(color, radius, density, SettingsTheme.isDark(view.getContext()),
                        glassMode, glassBlurDp);
                view.setBackground(surface);
            }
        } else if (!(current instanceof GradientDrawable) || current == state.background) {
            if (current instanceof ChatGlassSurface) ((ChatGlassSurface) current).stop();
            GradientDrawable surface = new GradientDrawable(); surface.setColor(color);
            surface.setCornerRadius(radius); view.setBackground(surface);
        }
        if (view.getOutlineProvider() != state.owned) view.setOutlineProvider(state.owned);
        if (!view.getClipToOutline()) view.setClipToOutline(true);
        if (view.getStateListAnimator() != null) view.setStateListAnimator(null);
        float elevation = elevationDp * density;
        if (view.getElevation() != elevation) view.setElevation(elevation);
        return state;
    }

    static void restore(CardState state) {
        if (state == null || state.view == null) return;
        View view = state.view;
        state.heightLimit[0] = -1;
        if (view.getOutlineProvider() == state.owned) {
            if (view.getBackground() instanceof ChatGlassSurface) ((ChatGlassSurface) view.getBackground()).stop();
            view.setBackground(state.background); view.setOutlineProvider(state.outline); view.setClipToOutline(state.clip);
            view.setElevation(state.elevation); view.setTranslationZ(state.translation); view.setStateListAnimator(state.animator);
        }
    }

    /**
     * Limits the card to its top {@code height} px: the outline (clip and shadow) and the glass
     * stop there while the host view itself may stay taller. {@code height <= 0} or a height not
     * below the view's own releases the limit.
     */
    static void clampCard(CardState state, int height) {
        if (state == null || state.view == null) return;
        View view = state.view;
        int limit = height > 0 && height < view.getHeight() ? height : -1;
        if (state.heightLimit[0] != limit) { state.heightLimit[0] = limit; view.invalidateOutline(); }
        if (view.getBackground() instanceof ChatGlassSurface) {
            ((ChatGlassSurface) view.getBackground()).visibleHeight(limit > 0 ? limit : view.getHeight());
        }
    }

    static final class Visual {
        final View view; final Drawable background; final ViewOutlineProvider outline;
        final boolean clip; final float elevation, translation; final android.animation.StateListAnimator animator;
        Visual(View view){this.view=view;background=view.getBackground();outline=view.getOutlineProvider();clip=view.getClipToOutline();elevation=view.getElevation();translation=view.getTranslationZ();animator=view.getStateListAnimator();}
        void restore(){view.setBackground(background);view.setOutlineProvider(outline);view.setClipToOutline(clip);view.setElevation(elevation);view.setTranslationZ(translation);view.setStateListAnimator(animator);}
    }

    static final class SeparatedState {
        final View header; final RelativeLayout root; final FrameLayout layer; final SeparatedDecoration decoration;
        final List<Visual> visuals;
        final List<Visual> ancestors = new ArrayList<>();
        final List<ClipState> clips = new ArrayList<>();
        final TitleState title;
        final EdgePosition back, menu;
        BackBadgeState backBadge;
        final java.util.Map<View, MenuIconShift> menuIcons = new java.util.WeakHashMap<>();
        final java.util.Map<ViewGroup, ClipState> menuClips = new java.util.IdentityHashMap<>();
        final int[] iconRootOrigin = new int[2], iconAt = new int[2];
        final android.graphics.RectF badgeIconRect = new android.graphics.RectF();
        int geometryLogs;
        final android.graphics.RectF layerBounds = new android.graphics.RectF();
        private WeakReference<View> firstRow = new WeakReference<>(null);
        private int rowCount;
        private float firstY;

        // RecyclerView offsets its children without changing the chat layout's scrollY.
        void trackScroll(View list) {
            int count = list instanceof ViewGroup ? ((ViewGroup) list).getChildCount() : 0;
            View first = count == 0 ? null : ((ViewGroup) list).getChildAt(0);
            float y = first == null ? 0 : first.getTop() + first.getTranslationY();
            if (firstRow.get() == first && rowCount == count && firstY == y) return;
            if (firstRow.get() != first) firstRow = new WeakReference<>(first);
            rowCount = count;
            firstY = y;
            (decoration.bandBackdrop == null ? decoration.glass : decoration.bandBackdrop).refresh();
        }
        SeparatedState(View h, RelativeLayout r, FrameLayout l, SeparatedDecoration d, List<Visual> v){
            header=h;root=r;layer=l;decoration=d;visuals=v;
            DECORATIONS.put(r, new WeakReference<>(d));
            title = new TitleState(d.titleHost);
            back = new EdgePosition(d.backHost, false);
            menu = new EdgePosition(d.menuHost, true);
            // A host card wrapper above the pills paints its own rectangular elevation
            // shadow even after the header itself is neutralized. Strip only nearby
            // wrappers (never the message surface) and restore them on exit.
            View windowRoot = h.getRootView();
            View current = h.getParent() instanceof View ? (View) h.getParent() : null;
            for (int level = 0; current != null && current != windowRoot && level < 4 && current != r; level++) {
                boolean card = current.getElevation() > 0f || opaque(current.getBackground());
                if (card && current.getHeight() <= Math.max(1, h.getHeight()) * 3) {
                    ancestors.add(new Visual(current));
                    current.setBackground(new ColorDrawable(Color.TRANSPARENT));
                    current.setOutlineProvider(null);
                    current.setClipToOutline(false);
                    current.setElevation(0f);
                    current.setTranslationZ(0f);
                    current.setStateListAnimator(null);
                }
                current = current.getParent() instanceof View ? (View) current.getParent() : null;
            }
        }

        /** Align and refine the back-button unread count badge so it sits inside the left capsule pill. */
        void alignBackBadge() {
            android.widget.TextView badge = backBadge(decoration.backHost);
            // A visible count can be empty between two native setText calls.
            // Keep its styling and capsule through a short rebind, never recreate the arrow.
            if (badge == null && backBadge != null && backBadge.badge.isShown()
                    && backBadge.badge.getParent() != null && System.nanoTime() < decoration.badgeUntil) {
                decoration.holdBadge = true;
                return;
            }
            decoration.holdBadge = false;
            if (badge == null) {
                if (backBadge != null) {
                    backBadge.restore();
                    backBadge = null;
                }
                return;
            }
            if (backBadge == null || backBadge.badge != badge) {
                if (backBadge != null) backBadge.restore();
                backBadge = new BackBadgeState(badge, root);
            }
            decoration.backIcon(decoration.backHost, badgeIconRect);
            float density = root.getResources().getDisplayMetrics().density;
            if (density <= 0f) density = 1f;
            boolean dark = SettingsTheme.isDark(root.getContext());
            backBadge.align(root, badgeIconRect, density, dark);
            decoration.badgeUntil = System.nanoTime() + 120_000_000L;
        }

        /** Center each visible right-action icon inside its circular pill card. */
        void alignMenuIcons() {
            int count = Math.min(decoration.rightActions.size(), decoration.rightButtons.size());
            java.util.Set<View> active = new java.util.HashSet<>();
            for (int i = 0; i < count; i++) {
                View action = decoration.rightActions.get(i);
                View icon = menuActionIcon(action);
                if (icon != null && icon != action) {
                    MenuIconShift shift = menuIcons.get(icon);
                    if (shift == null) {
                        shift = new MenuIconShift(icon);
                        menuIcons.put(icon, shift);
                    }
                    // Sibling icons share the menu host. Capture its original clip only once.
                    for (View child = icon; child.getParent() instanceof ViewGroup && child.getParent() != root; ) {
                        ViewGroup group = (ViewGroup) child.getParent();
                        if (!active.add(group)) break;
                        menuClips.computeIfAbsent(group, ClipState::new).apply(null);
                        child = group;
                    }
                    shift.align(root, decoration.rightButtons.get(i), iconRootOrigin, iconAt);
                    active.add(icon);
                }
            }
            for (java.util.Iterator<java.util.Map.Entry<View, MenuIconShift>> it = menuIcons.entrySet().iterator();
                 it.hasNext(); ) {
                java.util.Map.Entry<View, MenuIconShift> entry = it.next();
                if (!active.contains(entry.getKey())) {
                    entry.getValue().restore();
                    it.remove();
                }
            }
            menuClips.entrySet().removeIf(entry -> {
                if (active.contains(entry.getKey())) return false;
                entry.getValue().restore();
                return true;
            });
        }

        /** The host re-parents the header between frames (notification entry, panel
         *  switch, style switch), so the clipping ancestor chain must be re-walked
         *  instead of captured once. A newly inserted ancestor that keeps clipping
         *  would cut the shadow into a straight-edged rectangle; stop at {@code stopAt}
         *  when an inset half-screen sheet owns rounded outer clipping. */
        void syncClips(View stopAt) {
            if (stopAt != null) {
                for (java.util.Iterator<ClipState> it = clips.iterator(); it.hasNext(); ) {
                    ClipState clip = it.next();
                    if (clip.view == stopAt || isAncestor(stopAt, clip.view)) {
                        clip.restore();
                        it.remove();
                    }
                }
            }
            // The window owns its outline, including when it changes into freeform mode.
            View windowRoot = root.getRootView();
            for (View current = root; current != null && current != windowRoot && current != stopAt && clips.size() < 64;
                    current = current.getParent() instanceof View ? (View) current.getParent() : null) {
                // The full chat pane owns the expanding card mask. Clearing it on pre-draw
                // would expose the wallpaper and input bar outside the moving card.
                if ("com.tencent.mm.ui.tools.TestTimeForChatting".equals(current.getClass().getName())) break;
                if (!(current instanceof ViewGroup)) continue;
                ViewGroup group = (ViewGroup) current;
                boolean known = false;
                for (ClipState clip : clips) if (clip.view == group) { known = true; break; }
                if (!known) clips.add(new ClipState(group));
            }
        }
    }

    private static boolean isAncestor(View child, View maybeAncestor) {
        if (child == null || maybeAncestor == null) return false;
        View current = child.getParent() instanceof View ? (View) child.getParent() : null;
        for (int depth = 0; current != null && depth < 64; depth++) {
            if (current == maybeAncestor) return true;
            current = current.getParent() instanceof View ? (View) current.getParent() : null;
        }
        return false;
    }

    private static final class MenuSlot {
        final View action;
        final float centerX;
        MenuSlot(View action, float centerX) { this.action = action; this.centerX = centerX; }
    }

    private static final class MenuIconShift {
        final View icon;
        float originalTx, appliedTx, originalTy, appliedTy;
        MenuIconShift(View icon) {
            this.icon = icon;
            originalTx = appliedTx = icon.getTranslationX();
            originalTy = appliedTy = icon.getTranslationY();
        }
        void align(View root, android.graphics.RectF card, int[] rootOrigin, int[] at) {
            root.getLocationInWindow(rootOrigin);
            icon.getLocationInWindow(at);
            FloatingButtonPress.unscale(root, icon, at);
            int contentW = Math.max(0, icon.getWidth() - icon.getPaddingLeft() - icon.getPaddingRight());
            int contentH = Math.max(0, icon.getHeight() - icon.getPaddingTop() - icon.getPaddingBottom());
            float visX = at[0] - rootOrigin[0] + icon.getPaddingLeft() + contentW / 2f;
            float visY = at[1] - rootOrigin[1] + icon.getPaddingTop() + contentH / 2f;
            float curTx = icon.getTranslationX();
            if (Math.abs(curTx - appliedTx) >= 0.1f) originalTx = curTx;
            float dx = card.centerX() - visX;
            if (Math.abs(dx) > 0.25f) {
                float nextTx = curTx + dx;
                icon.setTranslationX(nextTx);
                appliedTx = nextTx;
            } else {
                appliedTx = curTx;
            }
            float curTy = icon.getTranslationY();
            if (Math.abs(curTy - appliedTy) >= 0.1f) originalTy = curTy;
            float dy = card.centerY() - visY;
            if (Math.abs(dy) > 0.25f) {
                float nextTy = curTy + dy;
                icon.setTranslationY(nextTy);
                appliedTy = nextTy;
            } else {
                appliedTy = curTy;
            }
        }
        void restore() {
            if (Math.abs(icon.getTranslationX() - appliedTx) < 0.1f) icon.setTranslationX(originalTx);
            if (Math.abs(icon.getTranslationY() - appliedTy) < 0.1f) icon.setTranslationY(originalTy);
        }
    }

    static View menuActionIcon(View action) {
        if (action == null || !action.isShown() || action.getWidth() <= 0 || action.getHeight() <= 0) return null;
        View best = null;
        long bestScore = -1L;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(action);
        for (int visited = 0; !queue.isEmpty() && visited < 64; visited++) {
            View child = queue.removeFirst();
            if (!child.isShown() || child.getWidth() <= 0 || child.getHeight() <= 0) continue;
            if (child instanceof android.widget.ImageView) {
                android.widget.ImageView iv = (android.widget.ImageView) child;
                int cw = Math.max(0, iv.getWidth() - iv.getPaddingLeft() - iv.getPaddingRight());
                int ch = Math.max(0, iv.getHeight() - iv.getPaddingTop() - iv.getPaddingBottom());
                if (cw > 0 && ch > 0) {
                    long score = (long) cw * ch + (iv.getDrawable() != null ? 1_000_000L : 0L);
                    if (score > bestScore) {
                        bestScore = score;
                        best = iv;
                    }
                }
            }
            if (child instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) child;
                for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
            }
        }
        return best;
    }

    private static boolean opaque(Drawable background) {
        return background instanceof ColorDrawable
                && Color.alpha(((ColorDrawable) background).getColor()) >= 128;
    }

    private static final class ClipState {
        final ViewGroup view; final boolean children, padding, outline; final android.graphics.Rect bounds;
        ClipState(ViewGroup view) {
            this.view=view;children=view.getClipChildren();padding=view.getClipToPadding();outline=view.getClipToOutline();
            android.graphics.Rect current=view.getClipBounds();
            bounds=current==null?null:new android.graphics.Rect(current);
        }
        /** The drawing layer always outdents by its shadow padding, so every ancestor
         *  rectangle would cut the blur into straight edges. Release unconditionally. */
        void apply(android.graphics.RectF shadow) {
            if (view.getClipToOutline()) view.setClipToOutline(false);
            if(view.getClipChildren())view.setClipChildren(false);
            if(view.getClipToPadding())view.setClipToPadding(false);
            if(view.getClipBounds()!=null)view.setClipBounds(null);
        }
        void restore() {
            view.setClipChildren(children);view.setClipToPadding(padding);view.setClipToOutline(outline);
            view.setClipBounds(bounds);
        }
    }

    /** Keep the painted outer edges on the header margin, moving the native hit hosts with them. */
    private static final class EdgePosition {
        final View view; final boolean right; float original, applied;
        final android.graphics.RectF iconRect = new android.graphics.RectF();
        EdgePosition(View view, boolean right) {
            this.view=view;this.right=right;original=applied=view.getTranslationX();
        }
        void apply(SeparatedDecoration decoration) {
            float current=view.getTranslationX();
            if(current!=applied)original=current;
            float delta;
            if(right){
                decoration.right.setEmpty();
                decoration.menuActions(view,decoration.root.getHeight());
                if(decoration.right.isEmpty()){restore();applied=view.getTranslationX();return;}
                delta=decoration.root.getWidth()-decoration.right.right;
            }else{
                decoration.backIcon(view, iconRect);
                float center=iconRect.isEmpty()?decoration.bounds(view).centerX():iconRect.centerX();
                float h=decoration.root.getHeight();
                // Keep the arrow anchored while WeChat clears/rebinds the unread label.
                // Window coordinates are integer pixels; never feed fractional error back.
                delta = h / 2f - center;
            }
            float next=current+(Math.abs(delta) <= .5f ? 0 : Math.round(delta));
            if(current!=next)view.setTranslationX(next);
            applied=next;
        }
        void restore() { if(view.getTranslationX()==applied)view.setTranslationX(original); }
    }

    private static final class BackBadgeState {
        final android.widget.TextView badge;
        Drawable originalBackground;
        int originalTextColor;
        float originalTx, appliedTx, originalTy, appliedTy;
        boolean styled;
        GradientDrawable pillBg;
        int bgColor;
        float bgRadius = -1f;
        int textColor;
        final List<ClipState> clips = new ArrayList<>();
        final int[] rootOrigin = new int[2], badgeAt = new int[2];

        BackBadgeState(android.widget.TextView badge, View root) {
            this.badge = badge;
            this.originalBackground = badge.getBackground();
            this.originalTextColor = badge.getCurrentTextColor();
            this.originalTx = this.appliedTx = badge.getTranslationX();
            this.originalTy = this.appliedTy = badge.getTranslationY();
            for (View current = badge.getParent() instanceof View ? (View) badge.getParent() : null;
                 current != null && current != root;
                 current = current.getParent() instanceof View ? (View) current.getParent() : null) {
                if (current instanceof ViewGroup) {
                    ClipState state = new ClipState((ViewGroup) current);
                    state.apply(null);
                    clips.add(state);
                }
            }
        }

        void align(RelativeLayout root, android.graphics.RectF iconRect, float density, boolean dark) {
            for (ClipState state : clips) state.apply(null);
            root.getLocationInWindow(rootOrigin);
            badge.getLocationInWindow(badgeAt);
            FloatingButtonPress.unscale(root, badge, badgeAt);
            float curLeft = badgeAt[0] - rootOrigin[0];
            float curCy = badgeAt[1] - rootOrigin[1] + badge.getHeight() / 2f;

            float curTx = badge.getTranslationX();
            if (Math.abs(curTx - appliedTx) >= 0.1f) originalTx = curTx;
            float nextTx = originalTx;
            if (!iconRect.isEmpty()) {
                float desiredLeft = iconRect.centerX()
                        + Math.max(9.5f * density, Math.min(iconRect.width() / 2f, 11f * density));
                float nativeLeft = curLeft - curTx + originalTx;
                if (nativeLeft > desiredLeft) {
                    nextTx = Math.abs(desiredLeft - curLeft) <= .5f ? curTx : curTx + Math.round(desiredLeft - curLeft);
                }
            }
            if (Math.abs(nextTx - curTx) > 0.25f) {
                badge.setTranslationX(nextTx);
                appliedTx = nextTx;
            } else {
                appliedTx = curTx;
            }

            float curTy = badge.getTranslationY();
            if (Math.abs(curTy - appliedTy) >= 0.1f) originalTy = curTy;
            float dy = root.getHeight() / 2f - curCy;
            float nextTy = curTy + dy;
            if (Math.abs(dy) > 0.5f) {
                badge.setTranslationY(nextTy);
                appliedTy = nextTy;
            } else {
                appliedTy = curTy;
            }

            if (isUnreadBadgeText(badge.getText())) {
                int targetBg = dark ? 0x29FFFFFF : 0x18000000;
                int targetText = dark ? 0xF2FFFFFF : 0xE6000000;
                float targetRadius = Math.max(badge.getHeight(), Math.round(20f * density)) / 2f;
                if (pillBg == null) pillBg = new GradientDrawable();
                if (bgColor != targetBg || bgRadius < 0f) {
                    pillBg.setColor(targetBg);
                    bgColor = targetBg;
                }
                if (Math.abs(bgRadius - targetRadius) > 0.25f) {
                    pillBg.setCornerRadius(targetRadius);
                    bgRadius = targetRadius;
                }
                Drawable currentBg = badge.getBackground();
                if (currentBg != pillBg) {
                    if (styled) originalBackground = currentBg;
                    badge.setBackground(pillBg);
                }
                if (!styled || textColor != targetText || badge.getCurrentTextColor() != targetText) {
                    if (styled && badge.getCurrentTextColor() != textColor) {
                        originalTextColor = badge.getCurrentTextColor();
                    }
                    badge.setTextColor(targetText);
                    textColor = targetText;
                }
                styled = true;
            } else if (styled) {
                if (badge.getBackground() == pillBg) badge.setBackground(originalBackground);
                if (badge.getCurrentTextColor() == textColor) badge.setTextColor(originalTextColor);
                styled = false;
            }
        }

        void restore() {
            if (Math.abs(badge.getTranslationX() - appliedTx) < 0.1f) badge.setTranslationX(originalTx);
            if (Math.abs(badge.getTranslationY() - appliedTy) < 0.1f) badge.setTranslationY(originalTy);
            if (styled) {
                if (badge.getBackground() == pillBg) badge.setBackground(originalBackground);
                if (badge.getCurrentTextColor() == textColor) badge.setTextColor(originalTextColor);
                styled = false;
            }
            for (ClipState state : clips) state.restore();
            clips.clear();
        }
    }

    static android.widget.TextView backBadge(View host) {
        if (host == null) return null;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(host);
        for (int visited = 0; !queue.isEmpty() && visited < 64; visited++) {
            View child = queue.removeFirst();
            if (!child.isShown() || child.getWidth() <= 0 || child.getHeight() <= 0) continue;
            if (child instanceof android.widget.TextView) {
                android.widget.TextView tv = (android.widget.TextView) child;
                CharSequence text = tv.getText();
                if (text != null && text.toString().trim().length() > 0) return tv;
            }
            if (child instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) child;
                for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
            }
        }
        return null;
    }

    static boolean isUnreadBadgeText(CharSequence text) {
        if (text == null) return false;
        String s = text.toString().trim();
        int len = s.length();
        if (len < 1 || len > 5) return false;
        boolean hasDigit = false;
        int dots = 0;
        for (int i = 0; i < len; i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                hasDigit = true;
            } else if (c == '.' || c == '\u00B7') {
                dots++;
            } else if (c != '+') {
                return false;
            }
        }
        return hasDigit || dots == len;
    }

    /** Compute left back pill or capsule bounds in {@code root} coordinates; returns true when capsule. */
    static boolean backPill(RelativeLayout root, View backHost, android.graphics.RectF out) {
        out.setEmpty();
        if (root == null || backHost == null) return false;
        float h = root.getHeight();
        if (h <= 0f) return false;
        float d = root.getResources().getDisplayMetrics().density;
        if (d <= 0f) d = 1f;
        int[] rootOrigin = new int[2], at = new int[2];
        root.getLocationInWindow(rootOrigin);

        android.graphics.RectF iconRect = new android.graphics.RectF();
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(backHost);
        for (int count = 0; !queue.isEmpty() && count < 64; count++) {
            View child = queue.removeFirst();
            if (!child.isShown()) continue;
            if (child instanceof android.widget.ImageView) {
                child.getLocationInWindow(at);
                FloatingButtonPress.unscale(root, child, at);
                float l = at[0] - rootOrigin[0] + child.getPaddingLeft();
                float r = at[0] - rootOrigin[0] + child.getWidth() - child.getPaddingRight();
                float t = at[1] - rootOrigin[1];
                float b = t + child.getHeight();
                if (r > l) {
                    iconRect.set(l, t, r, b);
                    break;
                }
            }
            if (child instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) child;
                for (int i = 0; i < group.getChildCount(); i++) queue.add(group.getChildAt(i));
            }
        }

        float leftCenter;
        if (!iconRect.isEmpty()) {
            leftCenter = iconRect.centerX();
        } else {
            backHost.getLocationInWindow(at);
            FloatingButtonPress.unscale(root, backHost, at);
            leftCenter = at[0] - rootOrigin[0] + backHost.getWidth() / 2f;
        }

        android.widget.TextView badge = backBadge(backHost);
        if (badge == null) {
            out.set(leftCenter - h / 2f, 0f, leftCenter + h / 2f, h);
            return false;
        }
        badge.getLocationInWindow(at);
        FloatingButtonPress.unscale(root, badge, at);
        float badgeRight = at[0] - rootOrigin[0] + badge.getWidth();
        float rightPad = Math.round(11f * d);
        float minRight = h;
        float maxRight = root.getWidth() > 0 ? Math.max(h, root.getWidth() * 0.42f) : Math.max(h, badgeRight + rightPad);
        float rightEdge = Math.min(maxRight, Math.max(minRight, badgeRight + rightPad));
        out.set(0f, 0f, rightEdge, h);
        return true;
    }

    /**
     * Title text widths under the centred title host.
     *
     * <p>WeChat's chat title is not a platform TextView: it is {@code NoMeasuredTextView}
     * (extends X2CView). Its {@code setText} bakes the ellipsis into the stored text using
     * {@code min(maxWidth, measuredWidth)} at that moment, and WeChat gives it a maxWidth from the
     * native header geometry. Inside a floating card that limit can be narrower than the space the
     * view really has, so even "对方正在输入…" came out truncated next to visible free room. Its
     * measured width always equals the width its parent offers, so pinning maxWidth to the view's
     * own laid-out width removes the stale limit without ever letting text overflow.</p>
     *
     * <p>The host adds and swaps title views (typing status, subtitles), so the tree is rescanned
     * on every apply; each view keeps the first original it was seen with.</p>
     */
    static final class TitleState {
        final View view;
        ViewGroup.LayoutParams params;
        int originalWidth, appliedWidth=-1;
        /** Horizontal shift that centres the host in a pill wider on one side; 0 for the centred pill. */
        float originalShift, appliedShift; boolean shifted;
        final java.util.Map<View, TextFit> texts=new java.util.WeakHashMap<>();
        /** Fixed widths inside the title host that capped the text below the pill: {host value}. */
        final java.util.Map<View, int[]> fixed=new java.util.WeakHashMap<>();
        /** Host horizontal padding before we cleared it, and the values we wrote (left, right). */
        int padLeft, padRight; boolean padOwned;
        int diagnoseLogs; String diagnosed;
        TitleState(View view) { this.view=view; scan(); }
        private void scan() {
            ArrayDeque<View> queue=new ArrayDeque<>();queue.add(view);
            for(int count=0;!queue.isEmpty()&&count<64;count++){
                View child=queue.removeFirst();
                if(!texts.containsKey(child)){
                    if(child instanceof android.widget.TextView)texts.put(child,new TextWidth((android.widget.TextView)child));
                    else if(NoMeasuredWidth.matches(child))texts.put(child,new NoMeasuredWidth(child));
                }
                if(child instanceof ViewGroup){ViewGroup group=(ViewGroup)child;for(int i=0;i<group.getChildCount();i++)queue.add(group.getChildAt(i));}
            }
        }
        void apply(int width) { apply(width, 0f); }
        void apply(int width, float shift) {
            ViewGroup.LayoutParams current=view.getLayoutParams();
            if(current==null||width<=0)return;
            if(params!=current){params=current;originalWidth=current.width;appliedWidth=-1;}
            // The host keeps its own side padding (it re-applies it on every layout, so clearing
            // it only raced it): the host is made wider by that padding instead, so the content
            // area between the paddings is exactly the pill, whichever of the two wins a frame.
            int padL=view.getPaddingLeft(), padR=view.getPaddingRight();
            int outer=width+padL+padR;
            if(current.width!=outer){current.width=outer;view.setLayoutParams(current);}
            appliedWidth=outer;
            float now=view.getTranslationX();
            if(!shifted){originalShift=now;shifted=true;}
            else if(now!=appliedShift)originalShift=now; // the host moved it since
            // Unequal paddings move the content off the host centre; keep the content on the pill.
            float next=originalShift+shift-(padL-padR)/2f;
            if(now!=next)view.setTranslationX(next);
            appliedShift=next;
            restorePadding();
            int inner=Math.max(1,width);
            liftFixed(inner);
            lift(inner,true);
            diagnose(width);
        }
        /**
         * WeChat pads the centred title host on both sides by the width of the native side
         * buttons (168 px each on this device) and writes that padding again during layout. The
         * previous build cleared it before each draw; the host restored it in the next measure,
         * so most opens settled at 342 px content (pill 678 - 2 x 168) and only some at 678.
         * Padding cleared by that build is given back so the host's own value is used again.
         */
        private void restorePadding() {
            if(!padOwned)return;
            padOwned=false;
            if(view.getPaddingLeft()==0&&view.getPaddingRight()==0)
                view.setPadding(padLeft,view.getPaddingTop(),padRight,view.getPaddingBottom());
        }
        /**
         * WeChat sizes parts of the title (wrapper layouts, the name view) to px computed from the
         * native header. Inside the wider floating pill those fixed widths became the real limit:
         * past it the name was cut although the pill had room. Containers and text views with a
         * fixed width below the pill wrap their content instead; icons keep their size.
         */
        private void liftFixed(int width) {
            ArrayDeque<View> queue=new ArrayDeque<>();queue.add(view);
            for(int count=0;!queue.isEmpty()&&count<64;count++){
                View child=queue.removeFirst();
                if(child!=view&&(child instanceof ViewGroup||texts.containsKey(child))){
                    ViewGroup.LayoutParams p=child.getLayoutParams();
                    if(p!=null&&p.width>0&&p.width<width){
                        if(!fixed.containsKey(child))fixed.put(child,new int[]{p.width});
                        else fixed.get(child)[0]=p.width; // the host wrote a new fixed width
                        p.width=ViewGroup.LayoutParams.WRAP_CONTENT;child.setLayoutParams(p);
                    }
                }
                if(child instanceof ViewGroup){ViewGroup group=(ViewGroup)child;for(int i=0;i<group.getChildCount();i++)queue.add(group.getChildAt(i));}
            }
        }
        /** One line per distinct title layout (max 8): widths and limits down the title tree. */
        private void diagnose(int width) {
            if(diagnoseLogs>=8)return;
            StringBuilder out=new StringBuilder("pill=").append(width);
            ArrayDeque<View> queue=new ArrayDeque<>();queue.add(view);ArrayDeque<Integer> depths=new ArrayDeque<>();depths.add(0);
            for(int count=0;!queue.isEmpty()&&count<16;count++){
                View child=queue.removeFirst();int depth=depths.removeFirst();
                if(!child.isShown())continue;
                ViewGroup.LayoutParams p=child.getLayoutParams();
                out.append(" |").append(depth).append(':').append(child.getClass().getSimpleName())
                        .append(" w=").append(child.getWidth()).append(" lp=").append(p==null?"none":String.valueOf(p.width))
                        .append(" pad=").append(child.getPaddingLeft()).append(',').append(child.getPaddingRight());
                TextFit fit=texts.get(child);
                if(fit!=null)out.append(' ').append(fit.describe());
                if(child instanceof ViewGroup){ViewGroup group=(ViewGroup)child;for(int i=0;i<group.getChildCount();i++){queue.add(group.getChildAt(i));depths.add(depth+1);}}
            }
            String line=out.toString();
            if(line.equals(diagnosed))return;
            diagnosed=line;diagnoseLogs++;
            TitleSource.log("title tree "+line);
        }
        /**
         * True when a shown title text would be cut in a host {@code hostWidth} wide: its whole
         * text (for WeChat's title the uncut source plus its kept suffix such as "(211)") and what
         * its siblings in the host take now. Measured against the centred width, never against
         * the current one, so widening the pill cannot flip the decision back next frame.
         */
        boolean overflows(int hostWidth) {
            if(hostWidth<=0)return false;
            scan();
            int host=view.getWidth();
            for(java.util.Map.Entry<View,TextFit> entry:texts.entrySet()){
                View text=entry.getKey();
                if(!text.isShown()||text.getWidth()<=0)continue;
                float needed=entry.getValue().needed();
                if(needed<=0f)continue;
                int others=text==view||host<=0?0:Math.max(0,host-text.getWidth());
                if(needed+others>hostWidth+0.5f)return true;
            }
            return false;
        }
        /**
         * Lifts text limits without resizing the host. {@code textViews} false leaves platform
         * TextViews to WeChat (integrated card, where the host keeps its native width).
         */
        void lift(int width, boolean textViews) {
            scan();
            for(TextFit text:texts.values()){
                if(text instanceof NoMeasuredWidth)text.apply(0);
                else if(textViews)text.apply(width);
            }
        }
        void restore() {
            if(params!=null&&view.getLayoutParams()==params&&params.width==appliedWidth){
                params.width=originalWidth;view.setLayoutParams(params);
            }
            if(shifted&&view.getTranslationX()==appliedShift)view.setTranslationX(originalShift);
            shifted=false;
            if(padOwned&&view.getPaddingLeft()==0&&view.getPaddingRight()==0)
                view.setPadding(padLeft,view.getPaddingTop(),padRight,view.getPaddingBottom());
            padOwned=false;
            for(java.util.Map.Entry<View,int[]> entry:fixed.entrySet()){
                ViewGroup.LayoutParams p=entry.getKey().getLayoutParams();
                if(p!=null&&p.width==ViewGroup.LayoutParams.WRAP_CONTENT){p.width=entry.getValue()[0];entry.getKey().setLayoutParams(p);}
            }
            fixed.clear();
            for(TextFit text:texts.values())text.restore();
            texts.clear();
        }
    }

    interface TextFit {
        void apply(int width); void restore();
        /** Width the whole text needs including the view's own horizontal padding; 0 when unknown. */
        float needed();
        /** Short diagnostic: limit and shown/source text lengths, no text content. */
        String describe();
    }

    private static final class TextWidth implements TextFit {
        final android.widget.TextView view; final int original; int applied=-1;
        TextWidth(android.widget.TextView view){this.view=view;original=view.getMaxWidth();}
        @Override public void apply(int width){if(view.getMaxWidth()!=width)view.setMaxWidth(width);applied=width;}
        @Override public void restore(){if(view.getMaxWidth()==applied)view.setMaxWidth(original);}
        @Override public String describe(){CharSequence t=view.getText();return "max="+view.getMaxWidth()+" len="+(t==null?0:t.length())+" need="+Math.round(needed());}
        @Override public float needed(){
            CharSequence text=view.getText();
            if(text==null||text.length()==0)return 0f;
            android.text.TextPaint paint=view.getPaint();
            if(paint==null)return 0f;
            return paint.measureText(text,0,text.length())+view.getPaddingLeft()+view.getPaddingRight();
        }
    }

    /** WeChat's {@code com.tencent.mm.ui.base.NoMeasuredTextView}: public {@code setMaxWidth(int)}, limit in public fields v / w. */
    private static final class NoMeasuredWidth implements TextFit {
        private static final String NAME="com.tencent.mm.ui.base.NoMeasuredTextView";
        private static final java.util.Map<Class<?>, Boolean> TYPES=new java.util.HashMap<>();
        final View view; final java.lang.reflect.Method setter, setText; final java.lang.reflect.Field max, enabled;
        final int originalMax; final boolean originalEnabled; int applied=-1;
        int waits;
        static boolean matches(View view){
            Class<?> type=view.getClass(); Boolean known=TYPES.get(type);
            if(known==null){
                boolean found=false;
                for(Class<?> current=type;current!=null&&!found;current=current.getSuperclass())found=NAME.equals(current.getName());
                TYPES.put(type,known=found);
            }
            return known;
        }
        NoMeasuredWidth(View view){
            this.view=view;
            java.lang.reflect.Method method=null,text=null;java.lang.reflect.Field m=null,e=null;int om=Integer.MAX_VALUE;boolean oe=false;
            try{method=view.getClass().getMethod("setMaxWidth",int.class);}catch(ReflectiveOperationException ignored){}
            try{text=view.getClass().getMethod("setText",CharSequence.class);}catch(ReflectiveOperationException ignored){}
            try{
                // Fields are optional (obfuscated names may move); they only make restore exact.
                java.lang.reflect.Field fm=view.getClass().getField("v"),fe=view.getClass().getField("w");
                if(fm.getType()==int.class&&fe.getType()==boolean.class){m=fm;e=fe;om=fm.getInt(view);oe=fe.getBoolean(view);}
            }catch(ReflectiveOperationException|RuntimeException ignored){}
            setter=method;setText=text;max=m;enabled=e;originalMax=om;originalEnabled=oe;
            TitleSource.install(view.getClass());
        }
        private int current(){
            try{return max!=null&&enabled!=null&&enabled.getBoolean(view)?max.getInt(view):-1;}
            catch(ReflectiveOperationException ignored){return applied;}
        }
        /**
         * The view's own laid-out width: its parent's offer, never more. Raising the limit is
         * not enough on its own: the view stores only the text already cut at set time (often
         * while the floating card was still being laid out, which gave "🏓…(211)"). So once the
         * laid-out width differs from the one the text was cut for, the host's original text
         * (and suffix, e.g. the member count) is set again and cut for the real width.
         */
        @Override public void apply(int ignored){
            int width=view.getWidth();
            if(setter==null||width<=0||!view.isShown())return;
            int now=max==null?applied:current();
            if(now!=width){
                try{setter.invoke(view,width);applied=width;}
                catch(ReflectiveOperationException ignoredError){return;}
            }
            TitleSource source=TitleSource.of(view);
            if(source==null||setText==null)return;
            // Re-cut when the stored text was cut for another width, or when it was cut well short
            // of the room it has now (cut while the card was still laying out, or by the host's
            // own suffix callback with native widths). Bounded per text and width.
            boolean stale=source.width!=width||source.underfilled(view,width);
            if(!stale){waits=0;return;}
            // A title relaid out every frame must not starve the re-cut forever.
            if(view.isLayoutRequested()&&++waits<=2)return;
            waits=0;
            source.reapply(view,setText,width);
        }
        @Override public String describe(){
            TitleSource source=TitleSource.of(view);
            CharSequence shown=shown(view);
            return "max="+(max==null?applied:current())+" len="+(shown==null?0:shown.length())
                    +" src="+(source==null||source.text==null?"none":String.valueOf(source.text.length()))
                    +" sfx="+(source==null||source.suffix==null?0:source.suffix.length())
                    +" cutW="+(source==null?-2:source.width)+" need="+Math.round(needed());
        }
        /** The uncut title plus its kept suffix when the source is known, else the shown text. */
        @Override public float needed(){
            android.text.TextPaint paint=TitleSource.paint(view);
            if(paint==null)return 0f;
            TitleSource source=TitleSource.of(view);
            CharSequence text=null;
            if(source!=null&&source.text!=null&&source.text.length()>0)
                text=source.suffix==null?source.text:android.text.TextUtils.concat(source.text,source.suffix);
            if(text==null){
                try{Object value=view.getClass().getMethod("getText").invoke(view);if(value instanceof CharSequence)text=(CharSequence)value;}
                catch(ReflectiveOperationException|RuntimeException ignored){}
            }
            if(text==null||text.length()==0)return 0f;
            return paint.measureText(text,0,text.length())+TitleSource.horizontalPadding(view);
        }
        @Override public void restore(){
            if(applied<0||max==null||enabled==null)return;
            try{
                if(current()!=applied)return; // WeChat set its own limit since; keep it.
                max.setInt(view,originalMax);enabled.setBoolean(view,originalEnabled);
                view.requestLayout();view.invalidate();
            }catch(ReflectiveOperationException ignored){}
        }
    }

    private static CharSequence shown(View view){
        try{Object value=view.getClass().getMethod("getText").invoke(view);return value instanceof CharSequence?(CharSequence)value:null;}
        catch(ReflectiveOperationException|RuntimeException ignored){return null;}
    }

    /**
     * The uncut title WeChat last gave a header {@code NoMeasuredTextView}: its text plus the
     * keep-at-end suffix set through {@code g(String,int,int)} (public fields L / M / N, used once
     * by the next set). Recorded by a hook on the view's internal text setter; calls made by the
     * view itself from {@code onLayout} (its deferred re-cut of the stored text) are not sources.
     * The hook is installed at header-feature init, before the first chat title is set. Only
     * views inside an action bar (or not attached yet, as during inflation) are recorded, so the
     * conversation list's many NoMeasuredTextViews pay one short parent walk and nothing else.
     */
    static final class TitleSource {
        private static final java.util.Map<View, TitleSource> SOURCES=new java.util.WeakHashMap<>();
        private static final java.util.Set<Class<?>> HOOKED=new java.util.HashSet<>();
        private static final java.util.Map<View, Boolean> LAYOUT=new java.util.WeakHashMap<>();
        private static int logs;
        CharSequence text; String suffix;
        /** Laid-out width when the text was last cut; -1 = unknown. */
        int width=-1;
        /** Re-cuts spent on this source text at {@link #recutWidth}; a host that keeps cutting it wins after 3. */
        int recuts, recutWidth=-1;
        private boolean reapplying;

        static TitleSource of(View view){return SOURCES.get(view);}

        private static boolean header(View view){
            if(!view.isAttachedToWindow())return true;
            Object parent=view.getParent();
            for(int depth=0;parent instanceof View&&depth<16;depth++,parent=((View)parent).getParent()){
                String name=parent.getClass().getName();
                if("androidx.appcompat.widget.ActionBarContainer".equals(name)||"androidx.appcompat.widget.Toolbar".equals(name))return true;
            }
            return false;
        }

        static void install(Class<?> type){
            Class<?> owner=null;
            for(Class<?> current=type;current!=null;current=current.getSuperclass())if(NAME_OF(current))owner=current;
            if(owner==null||!HOOKED.add(owner))return;
            java.lang.reflect.Method setter=null;
            for(java.lang.reflect.Method method:owner.getDeclaredMethods()){
                Class<?>[] p=method.getParameterTypes();
                // h(CharSequence, BufferType-like enum): every public setText funnels into it.
                if(p.length==2&&p[0]==CharSequence.class&&p[1].isEnum()&&method.getReturnType()==void.class){setter=method;break;}
            }
            try{
                if(setter==null)setter=owner.getDeclaredMethod("setText",CharSequence.class);
                dev.weliquid.xposed.XposedBridge.hookMethod(setter,new dev.weliquid.xposed.XC_MethodHook(){
                    @Override protected void beforeHookedMethod(MethodHookParam param){record((View)param.thisObject,param.args[0]);}
                    @Override protected void afterHookedMethod(MethodHookParam param){cut((View)param.thisObject);}
                });
                java.lang.reflect.Method layout=owner.getDeclaredMethod("onLayout",boolean.class,int.class,int.class,int.class,int.class);
                dev.weliquid.xposed.XposedBridge.hookMethod(layout,new dev.weliquid.xposed.XC_MethodHook(){
                    @Override protected void beforeHookedMethod(MethodHookParam param){if(SOURCES.get(param.thisObject)!=null)LAYOUT.put((View)param.thisObject,Boolean.TRUE);}
                    @Override protected void afterHookedMethod(MethodHookParam param){LAYOUT.remove(param.thisObject);}
                });
            }catch(ReflectiveOperationException|RuntimeException|LinkageError error){
                log("title source hook unavailable "+error.getClass().getSimpleName());
            }
        }

        private static boolean NAME_OF(Class<?> type){return "com.tencent.mm.ui.base.NoMeasuredTextView".equals(type.getName());}

        private static void record(View view,Object value){
            if(LAYOUT.containsKey(view))return;
            TitleSource source=SOURCES.get(view);
            if(source!=null&&source.reapplying)return;
            if(source==null&&!header(view))return;
            if(source==null){source=new TitleSource();SOURCES.put(view,source);}
            source.text=value instanceof CharSequence?(CharSequence)value:""; // spans (emoji) kept as given
            source.suffix=stringField(view,"L");
            source.width=-1;
            source.recuts=0;
        }

        /**
         * After WeChat's set: note the width the stored text was cut for. A text that came out
         * shorter than its source was cut, possibly by WeChat's own narrower limit or callback
         * widths rather than the view's width; mark it unknown so the next apply re-cuts it once.
         */
        private static void cut(View view){
            TitleSource source=SOURCES.get(view);
            if(source==null||source.reapplying)return;
            int full=(source.text==null?0:source.text.length())+(source.suffix==null?0:source.suffix.length());
            CharSequence shown=null;
            try{Object value=view.getClass().getMethod("getText").invoke(view);if(value instanceof CharSequence)shown=(CharSequence)value;}
            catch(ReflectiveOperationException|RuntimeException ignored){}
            boolean truncated=shown==null||shown.length()<full;
            source.width=!truncated&&view.getMeasuredWidth()>0?view.getWidth():-1;
        }

        /**
         * Cuts the title for {@code target} ourselves rather than through the host's layout
         * callback, whose width inputs (M / N) come from the native header geometry: the name is
         * ellipsized to what is left after the suffix, and the suffix ("(211)") always stays whole.
         * Without a suffix the view's own cut is used; its limit is already {@code target}.
         */
        /**
         * The stored text is a cut of the source although the whole source fits in
         * {@code width}, or the cut stops more than two characters short of the room.
         */
        boolean underfilled(View view,int width){
            if(text==null||text.length()==0||reapplying)return false;
            if(recutWidth==width&&recuts>=3)return false;
            CharSequence shownText=shown(view);
            if(shownText==null)return false;
            CharSequence full=suffix==null?text:android.text.TextUtils.concat(text,suffix);
            if(shownText.toString().equals(full.toString()))return false;
            android.text.TextPaint paint=paint(view);
            if(paint==null)return false;
            float avail=width-horizontalPadding(view);
            if(paint.measureText(full,0,full.length())<=avail)return true;
            return paint.measureText(shownText,0,shownText.length())<avail-2f*paint.getTextSize();
        }

        void reapply(View view,java.lang.reflect.Method setText,int target){
            if(text==null||text.length()==0)return;
            if(recutWidth!=target){recutWidth=target;recuts=0;}
            if(recuts>=3){width=target;return;}
            recuts++;
            reapplying=true;
            try{
                CharSequence value=text;
                android.text.TextPaint paint=paint(view);
                if(suffix!=null&&paint!=null){
                    float avail=target-horizontalPadding(view);
                    CharSequence full=android.text.TextUtils.concat(text,suffix);
                    if(paint.measureText(full,0,full.length())<=avail)value=full;
                    else{
                        float room=Math.max(0f,avail-paint.measureText(suffix));
                        value=android.text.TextUtils.concat(android.text.TextUtils.ellipsize(text,paint,room,android.text.TextUtils.TruncateAt.END),suffix);
                    }
                }
                // No pending suffix: the host callback must not cut the prepared text again.
                setField(view,"L",null);
                setText.invoke(view,value);
                width=target;
                if(logs<4){logs++;log("title re-cut width="+target+" text="+text.length()+" suffix="+(suffix==null?"none":suffix.length())+" shown="+value.length());}
            }catch(ReflectiveOperationException|RuntimeException error){
                width=target; // do not retry every frame
                log("title re-cut failed "+error.getClass().getSimpleName());
            }finally{reapplying=false;}
        }

        private static android.text.TextPaint paint(View view){
            try{Object p=view.getClass().getMethod("getPaint").invoke(view);return p instanceof android.text.TextPaint?(android.text.TextPaint)p:null;}
            catch(ReflectiveOperationException|RuntimeException ignored){return null;}
        }
        private static int horizontalPadding(View view){
            try{
                Object l=view.getClass().getMethod("getCompoundPaddingLeft").invoke(view),r=view.getClass().getMethod("getCompoundPaddingRight").invoke(view);
                if(l instanceof Integer&&r instanceof Integer)return (Integer)l+(Integer)r;
            }catch(ReflectiveOperationException|RuntimeException ignored){}
            return view.getPaddingLeft()+view.getPaddingRight();
        }

        private static String stringField(View view,String name){
            try{java.lang.reflect.Field f=view.getClass().getField(name);Object v=f.get(view);return v instanceof String&&!((String)v).isEmpty()?(String)v:null;}
            catch(ReflectiveOperationException|RuntimeException ignored){return null;}
        }
        private static void setField(View view,String name,Object value){
            try{view.getClass().getField(name).set(view,value);}catch(ReflectiveOperationException|RuntimeException ignored){}
        }
        private static void log(String message){
            try{dev.weliquid.xposed.XposedBridge.log("WEX: 聊天顶栏: "+message);}catch(Throwable ignored){}
        }
    }

    static SeparatedState applySeparated(View header, SeparatedState state, int corner, int gap, int elevation) {
        return applySeparated(header, state, corner, gap, elevation, chatLayout(header));
    }

    static SeparatedState applySeparated(View header, SeparatedState state, int corner, int gap, int elevation, View backdrop) {
        View cachedToolbar = state == null || state.visuals.size() < 2 ? null : state.visuals.get(1).view;
        ViewGroup headerParent = header.getParent() instanceof ViewGroup ? (ViewGroup) header.getParent() : null;
        if (state != null && state.header == header && headerParent != null
                && state.layer.getParent() == headerParent
                && headerParent.indexOfChild(state.layer) + 1 == headerParent.indexOfChild(header)
                && state.layer.getChildCount() == 1 && state.layer.getChildAt(0) == state.decoration
                && cachedToolbar == findUnique(header, "androidx.appcompat.widget.Toolbar", 128)
                && cachedToolbar != null && cachedToolbar.getParent() == header
                && state.root.getParent() == cachedToolbar
                && state.decoration.backHost.getParent() == state.root
                && state.decoration.titleHost.getParent() == state.root
                && state.decoration.menuHost.getParent() == state.root) {
            removeShadowLayers(headerParent, header, state.layer);
            if (backdrop != null && state.decoration.backdropRef.get() != backdrop) {
                state.decoration.backdropRef = new WeakReference<>(backdrop);
                state.decoration.glass.backdrop(backdrop, backdrop);
                if (state.decoration.bandBackdrop != null) state.decoration.bandBackdrop.backdrop(backdrop, backdrop);
                state.decoration.invalidate();
            }
            // WeKit re-neutralizes the host card visuals every frame (applyCard may have
            // re-fit a full-width white card onto the header between frames); without this
            // the stale card paints behind the three pills as a white bar.
            neutralize(state);
            refresh(state, corner, gap, elevation);
            return state;
        }
        restoreSeparated(state);
        if (headerParent == null || headerParent instanceof android.widget.LinearLayout) return null;
        View toolbar = findUnique(header, "androidx.appcompat.widget.Toolbar", 128);
        if (!(toolbar instanceof ViewGroup)) return null;
        RelativeLayout root = null;
        ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(toolbar);
        for (int visited=0;!queue.isEmpty()&&visited<128;visited++) {
            View view=queue.removeFirst();
            if(view instanceof RelativeLayout && parts((RelativeLayout)view)!=null){if(root!=null)return null;root=(RelativeLayout)view;}
            if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++)queue.addLast(g.getChildAt(i));}
        }
        if (root == null) return null;
        List<Visual> visuals = new ArrayList<>();
        for (View view : new View[]{header, toolbar, root}) visuals.add(new Visual(view));
        // Classify the three header parts before mounting the decoration. Keep the
        // drawing layer next to the header, not inside it: an offscreen header layer
        // still clips every child bitmap to the header rectangle even when clipChildren
        // is false. The sibling layer follows the header when the feature reparents it.
        View[] classified = parts(root);
        if (classified == null) return null;
        FrameLayout layer = new FrameLayout(header.getContext());
        layer.setTag(TAG_SHADOW_LAYER);
        layer.setClipChildren(false);
        layer.setClipToPadding(false);
        layer.setClickable(false);
        layer.setFocusable(false);
        layer.setFocusableInTouchMode(false);
        layer.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        layer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        SeparatedDecoration decoration = new SeparatedDecoration(header.getContext(), root, classified);
        decoration.backdropRef = new WeakReference<>(backdrop);
        if (backdrop != null) {
            decoration.glass.backdrop(backdrop, backdrop);
        }
        layer.addView(decoration, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        SeparatedState next = new SeparatedState(header, root, layer, decoration, visuals);
        removeShadowLayers(headerParent, header, layer);
        int headerIndex = Math.max(0, headerParent.indexOfChild(header));
        try {
            headerParent.addView(layer, headerIndex, layerParams(headerParent,
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            neutralize(next);
            refresh(next, corner, gap, elevation);
            return next;
        } catch (Throwable ignored) {
            restoreSeparated(next);
            return null;
        }
    }

    private static View chatLayout(View header) {
        if (!(header.getParent() instanceof ViewGroup)) return null;
        ViewGroup parent = (ViewGroup) header.getParent();
        for (int i = 0; i < parent.getChildCount(); i++) {
            View child = parent.getChildAt(i);
            if ("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout".equals(child.getClass().getName())) return child;
        }
        return null;
    }

    private static ViewGroup.MarginLayoutParams layerParams(ViewGroup parent, int width, int height) {
        if (parent instanceof RelativeLayout) return new RelativeLayout.LayoutParams(width, height);
        if (parent instanceof FrameLayout) return new FrameLayout.LayoutParams(width, height);
        return new ViewGroup.MarginLayoutParams(width, height);
    }

    private static void removeShadowLayers(ViewGroup parent, View header, View keep) {
        for (int i = parent.getChildCount() - 1; i >= 0; i--) {
            View child = parent.getChildAt(i);
            if (child != header && child != keep && TAG_SHADOW_LAYER.equals(child.getTag())) parent.removeView(child);
        }
        if (header instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) header;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                View child = group.getChildAt(i);
                if (TAG_SHADOW_LAYER.equals(child.getTag())) group.removeView(child);
            }
        }
    }

    /** Strip host card visuals from the header chain; idempotent per frame, WeKit-neutralize semantics. */
    private static void neutralize(SeparatedState state) {
        for (Visual visual : state.visuals) {
            View view = visual.view;
            if (!(view.getBackground() instanceof ColorDrawable)
                    || ((ColorDrawable) view.getBackground()).getColor() != Color.TRANSPARENT) {
                view.setBackground(new ColorDrawable(Color.TRANSPARENT));
            }
            if (view.getOutlineProvider() != null) view.setOutlineProvider(null);
            if (view.getClipToOutline()) view.setClipToOutline(false);
            if (view.getElevation() != 0f) view.setElevation(0f);
            if (view.getTranslationZ() != 0f) view.setTranslationZ(0f);
            if (view.getStateListAnimator() != null) view.setStateListAnimator(null);
        }
    }

    /** Hardware-layer bounds include every pill plus the glass shadow's RenderNode padding. */
    private static void refresh(SeparatedState state, int corner, int gap, int elevation) {
        float density = state.root.getResources().getDisplayMetrics().density;
        int shadowPadding = Math.max(2, Math.round(30f * density));
        state.decoration.update(corner, gap, elevation, shadowPadding);
        if (state.root.getWidth() <= 0 || state.root.getHeight() <= 0) return;
        state.back.apply(state.decoration);
        state.alignBackBadge();
        state.menu.apply(state.decoration);
        state.decoration.geometry();
        // Long titles take the room the centred pill leaves unused on the narrower side; short
        // ones stay centred. Decided against the centred width (see TitleState.overflows).
        float inset = gap * density;
        android.graphics.RectF centred = state.decoration.centred;
        boolean wide = !centred.isEmpty()
                && state.title.overflows(Math.max(0, Math.round(centred.width() - 2 * inset)));
        if (wide != state.decoration.wide) {
            state.decoration.wide = wide;
            state.decoration.geometry();
            state.decoration.invalidate();
        }
        android.graphics.RectF painted = new android.graphics.RectF(0,0,state.root.getWidth(),state.root.getHeight());
        painted.union(state.decoration.left);
        if(!state.decoration.title.isEmpty())painted.union(state.decoration.title);
        if(!state.decoration.right.isEmpty())painted.union(state.decoration.right);
        int[] rootOrigin = new int[2];
        state.root.getLocationInWindow(rootOrigin);
        ViewGroup parent = state.layer.getParent() instanceof ViewGroup ? (ViewGroup) state.layer.getParent() : null;
        int[] parentOrigin = new int[2];
        if (parent != null) parent.getLocationInWindow(parentOrigin);
        View backdrop = state.decoration.backdropRef.get();
        int sheetTop = sheetTopInWindow(parent, backdrop, state.root);
        boolean insetSheet = isInsetSheet(parent, sheetTop);
        int topReach = insetSheet ? Math.max(0, rootOrigin[1] - sheetTop) : rootOrigin[1];
        int bandTop = -Math.max(0, Math.min(topReach, Math.round(128f * density)));
        int bandBottom = bandTop + Math.round((state.root.getHeight() - bandTop) * ProgressiveTopBlur.HEIGHT_FACTOR);
        int bandLeft = 0, bandRight = state.root.getWidth();
        if (parent != null && parent.getWidth() > 0) {
            int parentLeft = parentOrigin[0] - rootOrigin[0];
            bandLeft = Math.min(0, parentLeft);
            bandRight = Math.max(state.root.getWidth(), parentLeft + parent.getWidth());
        }
        painted.union(bandLeft, bandTop, bandRight, bandBottom);
        int left=(int)Math.floor(painted.left)-shadowPadding, top=(int)Math.floor(painted.top)-shadowPadding;
        int right=(int)Math.ceil(painted.right)+shadowPadding, bottom=(int)Math.ceil(painted.bottom)+shadowPadding;
        state.decoration.offsetX=-left;state.decoration.offsetY=-top;
        if (state.geometryLogs < 6 && (state.layerBounds.left != left || state.layerBounds.top != top
                || state.layerBounds.right != right || state.layerBounds.bottom != bottom)) {
            state.geometryLogs++;
            state.layerBounds.set(left, top, right, bottom);
            dev.weliquid.xposed.XposedBridge.log("WEX: 悬浮顶栏: stage=split-geometry"
                    + " root=" + state.root.getWidth() + "x" + state.root.getHeight()
                    + " canvas=" + left + "," + top + "," + right + "," + bottom
                    + " shadow=" + shadowPadding
                    + " left=" + Math.round(state.decoration.left.left) + ".." + Math.round(state.decoration.left.right)
                    + " title=" + Math.round(state.decoration.title.left) + ".." + Math.round(state.decoration.title.right)
                    + " right=" + Math.round(state.decoration.right.left) + ".." + Math.round(state.decoration.right.right)
                    + " backDx=" + Math.round(state.back.applied));
        }
        ViewGroup.LayoutParams params = state.layer.getLayoutParams();
        if (params == null) return;
        int width = right-left;
        int height = bottom-top;
        if (width <= 0 || height <= 0) return;
        if (parent == null) return;
        int layerLeft=left+rootOrigin[0]-parentOrigin[0]-parent.getPaddingLeft();
        int layerTop=top+rootOrigin[1]-parentOrigin[1]-parent.getPaddingTop();
        boolean marginsDiffer = !(params instanceof ViewGroup.MarginLayoutParams)
                || ((ViewGroup.MarginLayoutParams) params).leftMargin != layerLeft
                || ((ViewGroup.MarginLayoutParams) params).topMargin != layerTop;
        if (params.width != width || params.height != height || marginsDiffer) {
            params.width = width;
            params.height = height;
            if (params instanceof ViewGroup.MarginLayoutParams) {
                ((ViewGroup.MarginLayoutParams) params).leftMargin = layerLeft;
                ((ViewGroup.MarginLayoutParams) params).topMargin = layerTop;
            }
            state.layer.setLayoutParams(params);
        }
        // ActionBarOverlayLayout measures only its native content and action bar. A
        // sibling decoration otherwise stays 0x0 on notification entry even with valid
        // LayoutParams. Size our own layer before drawing, using the live title origin.
        int x = layerLeft + parent.getPaddingLeft(), y = layerTop + parent.getPaddingTop();
        if (state.layer.isLayoutRequested() || state.layer.getMeasuredWidth() != width
                || state.layer.getMeasuredHeight() != height || state.layer.getWidth() != width
                || state.layer.getHeight() != height || state.layer.getLeft() != x || state.layer.getTop() != y) {
            state.layer.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            state.layer.layout(x, y, x + width, y + height);
        }
        android.graphics.RectF shadow=new android.graphics.RectF(rootOrigin[0]+left,rootOrigin[1]+top,rootOrigin[0]+right,rootOrigin[1]+bottom);
        View clipStop = insetSheet && parent != null && parent.getHeight() > Math.max(1, state.header.getHeight()) * 2 ? parent : null;
        state.syncClips(clipStop);
        for(ClipState clip:state.clips)clip.apply(shadow);
        state.decoration.geometry();
        state.decoration.checkGeometry(rootOrigin, bandLeft, bandRight, bandTop, bandBottom, insetSheet);
        state.alignMenuIcons();
        android.graphics.RectF pill = state.decoration.title;
        float shift = pill.isEmpty() ? 0f : pill.centerX() - state.root.getWidth() / 2f;
        state.title.apply(Math.max(0, Math.round(pill.width() - 2 * inset)), shift);
        state.decoration.stroke(density, SettingsTheme.isDark(state.root.getContext()));
    }

    static void restoreSeparated(SeparatedState state) {
        restoreSeparated(state, false);
    }

    static void restoreSeparated(SeparatedState state, boolean deferRemove) {
        if (state == null) return;
        DECORATIONS.remove(state.root);
        try {
            state.decoration.glass.stop();
            if (state.decoration.bandBackdrop != null) state.decoration.bandBackdrop.stop();
            state.decoration.band.release();
            state.decoration.leftShadow.release();
            state.decoration.titleShadow.release();
            for (LiquidGlassDecoration shadow : state.decoration.rightShadows) shadow.release();
            final FrameLayout layer = state.layer;
            if (layer.getParent() instanceof ViewGroup) {
                if (deferRemove) {
                    layer.setVisibility(View.GONE);
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
                        try {
                            if (layer.getParent() instanceof ViewGroup) ((ViewGroup) layer.getParent()).removeView(layer);
                        } catch (Throwable ignored) { }
                    });
                } else {
                    ((ViewGroup) layer.getParent()).removeView(layer);
                }
            }
            for (MenuIconShift shift : state.menuIcons.values()) shift.restore();
            state.menuIcons.clear();
            for (ClipState clip : state.menuClips.values()) clip.restore();
            state.menuClips.clear();
            if (state.backBadge != null) {
                state.backBadge.restore();
                state.backBadge = null;
            }
            state.title.restore();
            state.back.restore();
            state.menu.restore();
            for (Visual visual : state.visuals) visual.restore();
            for (Visual visual : state.ancestors) visual.restore();
            for (ClipState clip : state.clips) clip.restore();
        } catch (Throwable ignored) { }
    }

    /**
     * The header's native RelativeLayout holding back / centred title / menu, or null when the
     * toolbar is missing or ambiguous. Same discovery as {@link #applySeparated}.
     */
    static RelativeLayout headerRoot(View header) {
        View toolbar = findUnique(header, "androidx.appcompat.widget.Toolbar", 128);
        if (!(toolbar instanceof ViewGroup)) return null;
        RelativeLayout root = null;
        ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(toolbar);
        for (int visited=0;!queue.isEmpty()&&visited<128;visited++) {
            View view=queue.removeFirst();
            if(view instanceof RelativeLayout && parts((RelativeLayout)view)!=null){if(root!=null)return null;root=(RelativeLayout)view;}
            if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++)queue.addLast(g.getChildAt(i));}
        }
        return root;
    }

    /** {back, title, menu} children of a native header root, or null. */
    static View[] parts(RelativeLayout root) {
        View title=null,right=null,left=null;
        for(int i=0;i<root.getChildCount();i++){
            View child=root.getChildAt(i); if(!(child.getLayoutParams() instanceof RelativeLayout.LayoutParams))continue;
            RelativeLayout.LayoutParams p=(RelativeLayout.LayoutParams)child.getLayoutParams();
            if(p.getRule(RelativeLayout.CENTER_IN_PARENT)!=0)title=child;
            else if(p.getRule(RelativeLayout.ALIGN_PARENT_RIGHT)!=0||p.getRule(RelativeLayout.ALIGN_PARENT_END)!=0)right=child;
        }
        for(int i=0;i<root.getChildCount();i++){View child=root.getChildAt(i);if(child!=title&&child!=right){left=child;break;}}
        return left==null||title==null||right==null?null:new View[]{left,title,right};
    }

    private static final class SeparatedDecoration extends View {
        final RelativeLayout root; final android.graphics.Paint stroke=new android.graphics.Paint(1);
        final ChatGlassSurface glass=new ChatGlassSurface(this).material("chat_header");
        ChatGlassSurface bandBackdrop;
        final ProgressiveTopBlur band=new ProgressiveTopBlur();
        final LiquidGlassDecoration leftShadow=new LiquidGlassDecoration(), titleShadow=new LiquidGlassDecoration();
        final List<LiquidGlassDecoration> rightShadows = new ArrayList<>();
        final List<android.graphics.RectF> rightButtons = new ArrayList<>();
        final List<View> rightActions = new ArrayList<>();
        final List<MenuSlot> rightSlots = new ArrayList<>();
        final android.graphics.RectF left=new android.graphics.RectF(),title=new android.graphics.RectF(),right=new android.graphics.RectF();
        /** The symmetric title pill; {@link #title} equals it unless {@link #wide}. */
        final android.graphics.RectF centred=new android.graphics.RectF();
        /** The title does not fit the centred pill: span everything between the circles. */
        boolean wide;
        final View backHost,titleHost,menuHost;
        long badgeUntil;
        boolean holdBadge;
        float badgeWidth;
        WeakReference<View> backdropRef = new WeakReference<>(null);
        int corner,gap,elevation,shadowPadding,offsetX,offsetY,windowY,bandTopReach,bandLeft,bandWidth;
        float strokeWidth; int strokeColor;
        final android.graphics.Path sheetClip = new android.graphics.Path();
        final android.graphics.RectF sheetClipRect = new android.graphics.RectF();
        final float[] sheetClipRadii = new float[8];
        final Outline sheetOutline = new Outline();
        final int[] rootAt = new int[2], selfAt = new int[2], hostAt = new int[2];
        boolean insetSheet;
        SeparatedDecoration(android.content.Context context, RelativeLayout root, View[] parts) {
            super(context);
            // The gradient and lenses already own filtered RenderNodes. Let HWUI
            // composite them directly instead of flattening the full header again.
            this.root = root;
            setClickable(false);
            backHost = parts[0]; titleHost = parts[1]; menuHost = parts[2];
            stroke.setStyle(android.graphics.Paint.Style.STROKE);
        }
        private long materialRevision = -1;
        private final android.graphics.RectF lastLeft = new android.graphics.RectF(), lastTitle = new android.graphics.RectF();
        private final List<android.graphics.RectF> lastButtons = new ArrayList<>();
        private final android.graphics.RectF lastBand = new android.graphics.RectF();
        private int lastX, lastY, lastOffsetX, lastOffsetY;
        private boolean lastSheet;
        void update(int c,int g,int e,int padding){
            long revision = GlassMaterialSettings.revision();
            if (corner == c && gap == g && elevation == e && shadowPadding == padding && materialRevision == revision) return;
            corner=c;gap=g;elevation=e;shadowPadding=padding;materialRevision=revision;invalidate();
        }
        private static boolean changed(android.graphics.RectF old, android.graphics.RectF next) {
            if (old.left == next.left && old.top == next.top && old.right == next.right && old.bottom == next.bottom) return false;
            old.set(next);
            return true;
        }
        void checkGeometry(int[] origin, int l, int r, int t, int b, boolean sheet) {
            // Store root-relative bounds. onDraw offsets the live rects into layer coordinates.
            boolean dirty = lastX != origin[0] || lastY != origin[1] || lastOffsetX != offsetX || lastOffsetY != offsetY
                    || lastBand.left != l || lastBand.right != r || lastBand.top != t || lastBand.bottom != b
                    || lastSheet != sheet || lastButtons.size() != rightButtons.size();
            lastX = origin[0]; lastY = origin[1]; lastOffsetX = offsetX; lastOffsetY = offsetY;
            lastBand.set(l, t, r, b); lastSheet = sheet;
            dirty |= changed(lastLeft, left);
            dirty |= changed(lastTitle, title);
            while (lastButtons.size() > rightButtons.size()) lastButtons.remove(lastButtons.size() - 1);
            for (int i = 0; i < rightButtons.size(); i++) {
                if (i == lastButtons.size()) lastButtons.add(new android.graphics.RectF());
                dirty |= changed(lastButtons.get(i), rightButtons.get(i));
            }
            if (dirty) invalidate();
        }
        private ChatGlassSurface bandSource(int material) {
            if (material != ChatGlassSurface.PLAIN) {
                if (bandBackdrop != null) { bandBackdrop.stop(); bandBackdrop = null; }
                return glass;
            }
            // Plain pills stop their sampler, but the gradient still needs a live backdrop.
            if (bandBackdrop == null) {
                bandBackdrop = new ChatGlassSurface(this);
                View backdrop = backdropRef.get();
                if (backdrop != null) bandBackdrop.backdrop(backdrop, backdrop);
            }
            return bandBackdrop;
        }
        /** WeKit strokes pills 1dp 0x24FFFFFF in dark mode only; light mode keeps shadow-only definition. */
        void stroke(float density,boolean dark){float width=dark?Math.max(1f,density):0f;int color=0x24FFFFFF;if(strokeWidth!=width||strokeColor!=color){strokeWidth=width;strokeColor=color;invalidate();}}
        /** Live window-space offsets; a sibling layer awaiting layout must not draw a stale frame. */
        private boolean syncOffsets(){
            if(root==null||!root.isShown()||!root.isAttachedToWindow()||getWindowToken()!=root.getWindowToken()
                    ||root.getWidth()<=0||root.getHeight()<=0||getWidth()<=0||getHeight()<=0) return false;
            root.getLocationInWindow(rootAt); getLocationInWindow(selfAt);
            int x=rootAt[0]-selfAt[0],y=rootAt[1]-selfAt[1];
            if(x+root.getWidth()<=0||y+root.getHeight()<=0||x>=getWidth()||y>=getHeight()) return false;
            offsetX=x;offsetY=y;windowY=rootAt[1];
            View host = getParent() instanceof View && ((View) getParent()).getParent() instanceof View
                    ? (View) ((View) getParent()).getParent() : null;
            View backdrop = backdropRef.get();
            insetSheet = false;
            bandLeft = x;
            bandWidth = root.getWidth();
            bandTopReach = rootAt[1];
            if (host == null || host.getWidth() <= 0) return true;

            host.getLocationInWindow(hostAt);
            int hostLeft = hostAt[0] - selfAt[0];
            View surface = sheetSurface(host, backdrop, rootAt[1], hostAt);
            int sheetTop = hostAt[1];
            insetSheet = isInsetSheet(host, sheetTop);
            if (insetSheet) {
                bandTopReach = Math.max(0, rootAt[1] - sheetTop);
                bandLeft = hostAt[0] - selfAt[0];
                bandWidth = surface.getWidth();
                updateSheetClip(surface, sheetTop - selfAt[1]);
            } else {
                bandLeft = Math.min(x, hostLeft);
                bandWidth = Math.max(x + root.getWidth(), hostLeft + host.getWidth()) - bandLeft;
            }
            return true;
        }

        private void updateSheetClip(View surface, int top) {
            float radius = 0f;
            ViewOutlineProvider provider = surface.getOutlineProvider();
            if (provider != null) {
                try {
                    sheetOutline.setEmpty();
                    provider.getOutline(surface, sheetOutline);
                    radius = sheetOutline.getRadius();
                } catch (RuntimeException ignored) { }
            }
            // A path outline or a background-only sheet may expose no uniform radius.
            if (!(radius > 0f)) radius = 16f * getResources().getDisplayMetrics().density;
            int right = bandLeft + bandWidth, bottom = getHeight();
            if (sheetClipRect.left == bandLeft && sheetClipRect.top == top
                    && sheetClipRect.right == right && sheetClipRect.bottom == bottom
                    && sheetClipRadii[0] == radius) return;
            sheetClipRect.set(bandLeft, top, right, bottom);
            // Keep the lower corners square at the fade-out edge.
            sheetClipRadii[0] = sheetClipRadii[1] = sheetClipRadii[2] = sheetClipRadii[3] = radius;
            sheetClip.reset();
            sheetClip.addRoundRect(sheetClipRect, sheetClipRadii, android.graphics.Path.Direction.CW);
        }

        @Override protected void onDraw(android.graphics.Canvas canvas){
            try {
                if(backHost.getParent()!=root||titleHost.getParent()!=root||menuHost.getParent()!=root)return;
                if(!syncOffsets())return;
                geometry();
                float d=getResources().getDisplayMetrics().density;
                if(root.getHeight()<=0)return;
                // Geometry is relative to the native root; the drawing layer starts outside it.
                left.offset(offsetX,offsetY);
                if(!title.isEmpty())title.offset(offsetX,offsetY);
                for (android.graphics.RectF button : rightButtons) button.offset(offsetX,offsetY);
                int color=sampleColor(root);boolean dark=SettingsTheme.isDark(root.getContext());
                int material = ChatGlassSurface.mode("chat_header"), blur = ChatGlassSurface.blurRadiusDp("chat_header", material);
                // Select the capture resolution before the band and pills share the first frame.
                glass.configure(color, left.height() / 2f, d, dark, material, blur);
                int top = -Math.max(0, Math.min(bandTopReach, Math.round(128f * d)));
                int bottom = top + Math.round((root.getHeight() - top) * ProgressiveTopBlur.HEIGHT_FACTOR);
                int bandSave = insetSheet ? canvas.save() : -1;
                try {
                    if (insetSheet) canvas.clipPath(sheetClip);
                    band.draw(canvas, bandSource(material).sharedSampler(), bandLeft, bandWidth,
                            offsetY + top, offsetY + bottom, d, dark, 1f);
                } finally {
                    if (bandSave >= 0) canvas.restoreToCount(bandSave);
                }
                if (strokeWidth > 0f) { stroke.setStrokeWidth(strokeWidth); stroke.setColor(strokeColor); }
                float leftScale = FloatingButtonPress.scaleOf(backHost);
                if (leftScale == 1f && rightButtons.size() == 1
                        && FloatingButtonPress.scaleOf(rightActions.isEmpty() ? null : rightActions.get(0)) == 1f) {
                    android.graphics.RectF button = rightButtons.get(0);
                    float lr = left.height() / 2f, rr = button.height() / 2f;
                    if (glass.drawRow(canvas, left, lr, leftShadow, title, corner * d, titleShadow,
                            button, rr, rightShadows.get(0))) {
                        if (strokeWidth > 0f) {
                            canvas.drawRoundRect(left, lr, lr, stroke);
                            canvas.drawRoundRect(title, corner * d, corner * d, stroke);
                            canvas.drawRoundRect(button, rr, rr, stroke);
                        }
                        return;
                    }
                }
                int leftSave = leftScale != 1f && !left.isEmpty() ? canvas.save() : Integer.MIN_VALUE;
                if (leftSave != Integer.MIN_VALUE) canvas.scale(leftScale, leftScale, left.centerX(), left.centerY());
                pill(canvas, leftShadow, left, left.height() / 2f, d, dark, color, material, blur);
                if (strokeWidth > 0f && !left.isEmpty()) {
                    canvas.drawRoundRect(left, left.height() / 2f, left.height() / 2f, stroke);
                }
                if (leftSave != Integer.MIN_VALUE) canvas.restoreToCount(leftSave);

                pill(canvas, titleShadow, title, corner * d, d, dark, color, material, blur);
                if (strokeWidth > 0f && !title.isEmpty()) {
                    canvas.drawRoundRect(title, corner * d, corner * d, stroke);
                }

                for (int i = 0; i < rightButtons.size(); i++) {
                    android.graphics.RectF button = rightButtons.get(i);
                    View action = i < rightActions.size() ? rightActions.get(i) : null;
                    float s = FloatingButtonPress.scaleOf(action);
                    int save = s != 1f && !button.isEmpty() ? canvas.save() : Integer.MIN_VALUE;
                    if (save != Integer.MIN_VALUE) canvas.scale(s, s, button.centerX(), button.centerY());
                    pill(canvas, rightShadows.get(i), button, button.height() / 2f, d, dark, color, material, blur);
                    if (strokeWidth > 0f && !button.isEmpty()) {
                        canvas.drawRoundRect(button, button.height() / 2f, button.height() / 2f, stroke);
                    }
                    if (save != Integer.MIN_VALUE) canvas.restoreToCount(save);
                }
            } catch (Throwable ignored) { }
        }
        void geometry(){
            float d=getResources().getDisplayMetrics().density,h=root.getHeight();if(h<=0)return;
            float diameter=h,space=gap*d;
            // Left pill/capsule follows WeKit: anchored on the visible back icon, expanding
            // smoothly to enclose the unread count badge when present.
            if (backPill(root, backHost, left)) badgeWidth = left.width();
            else if (holdBadge && badgeWidth > h) left.set(0, 0, badgeWidth, h);
            // Right circles follow WeKit: only visible menu actions reserve title width; empty
            // action slots (kept across style switches by the host) must not squeeze the title.
            right.setEmpty();menuActions(menuHost,diameter);
            float leftReserve=left.right+space;
            float rightReserve=right.isEmpty()?leftReserve:root.getWidth()-right.left+space;
            float reserve=Math.max(leftReserve,rightReserve);
            centred.set(reserve,0,root.getWidth()-reserve,h);
            if(centred.right<=centred.left)centred.setEmpty();
            // Wide: from the left circle to the right one (or to the edge inset without actions).
            if(wide)title.set(leftReserve,0,root.getWidth()-(right.isEmpty()?space:rightReserve),h);
            else title.set(centred);
            if(title.right<=title.left)title.setEmpty();
        }
        /** Bounds of a view in this decoration's coordinate space. */
        android.graphics.RectF bounds(View v){int[] r=new int[2],x=new int[2];root.getLocationInWindow(r);v.getLocationInWindow(x);FloatingButtonPress.unscale(root,v,x);return new android.graphics.RectF(x[0]-r[0],x[1]-r[1],x[0]-r[0]+v.getWidth(),x[1]-r[1]+v.getHeight());}
        void backIcon(View host,android.graphics.RectF out){
            ArrayDeque<View> queue=new ArrayDeque<>();queue.add(host);
            for(int count=0;!queue.isEmpty()&&count<64;count++){
                View child=queue.removeFirst();
                if(!child.isShown())continue;
                if(child instanceof android.widget.ImageView){
                    android.graphics.RectF b=bounds(child);
                    if(b.width()>child.getPaddingLeft()+child.getPaddingRight()){
                        out.set(b.left+child.getPaddingLeft(),b.top,b.right-child.getPaddingRight(),b.bottom);
                        return;
                    }
                }
                if(child instanceof ViewGroup){ViewGroup group=(ViewGroup)child;for(int i=0;i<group.getChildCount();i++)queue.add(group.getChildAt(i));}
            }
            out.setEmpty();
        }
        /** Paint visible actions separately and reserve the whole group when sizing the title. */
        void menuActions(View host,float diameter){
            rightButtons.clear();
            rightActions.clear();
            rightSlots.clear();
            right.setEmpty();
            if(!(host instanceof ViewGroup))return;
            ViewGroup group=(ViewGroup)host,menu=group;
            for(int i=0;i<group.getChildCount();i++){
                View child=group.getChildAt(i);
                if(child instanceof ViewGroup){menu=(ViewGroup)child;break;}
            }
            for(int i=0;i<menu.getChildCount();i++){
                View action=menu.getChildAt(i);
                if(!visibleMenuAction(action))continue;
                android.graphics.RectF b = bounds(action);
                float centerX = action instanceof android.widget.ImageView
                        ? b.left + action.getPaddingLeft()
                                + Math.max(0f, b.width() - action.getPaddingLeft() - action.getPaddingRight()) / 2f
                        : b.centerX();
                rightSlots.add(new MenuSlot(action, centerX));
            }
            if (rightSlots.isEmpty()) return;
            rightSlots.sort((a, b) -> Float.compare(a.centerX, b.centerX));
            float spacing = 4f * getResources().getDisplayMetrics().density;
            float size = diameter;
            for (int i = 1; i < rightSlots.size(); i++) {
                size = Math.min(size, rightSlots.get(i).centerX - rightSlots.get(i - 1).centerX - spacing);
            }
            if (size <= 0f) return;
            for (int i = 0; i < rightSlots.size(); i++) {
                MenuSlot slot = rightSlots.get(i);
                float center = slot.centerX;
                android.graphics.RectF card = new android.graphics.RectF(center - size / 2f, (diameter - size) / 2f,
                        center + size / 2f, (diameter + size) / 2f);
                rightButtons.add(card);
                if (rightShadows.size() == i) rightShadows.add(new LiquidGlassDecoration());
                rightActions.add(slot.action);
                if(right.isEmpty())right.set(card);else right.union(card);
            }
        }
        boolean visibleMenuAction(View action) {
            if(!action.isShown()||action.getWidth()<=0||action.getHeight()<=0)return false;
            if(!"com.tencent.mm.ui.widget.WXActionMenuView".equals(action.getClass().getName()))return true;
            ArrayDeque<View> queue=new ArrayDeque<>();queue.add(action);
            for(int visited=0;!queue.isEmpty()&&visited<64;visited++){
                View content=queue.removeFirst();
                if(!content.isShown())continue;
                if(content instanceof android.widget.ImageView
                        &&((android.widget.ImageView)content).getDrawable()!=null)return true;
                if(content instanceof android.widget.TextView){
                    CharSequence text=((android.widget.TextView)content).getText();
                    if(text!=null&&text.length()>0)return true;
                }
                if(content instanceof ViewGroup){ViewGroup group=(ViewGroup)content;for(int i=0;i<group.getChildCount();i++)queue.add(group.getChildAt(i));}
            }
            return false;
        }
        void draw(android.graphics.Canvas c,android.graphics.Paint p){float r=corner*getResources().getDisplayMetrics().density;if(!left.isEmpty())c.drawRoundRect(left,left.height()/2,left.height()/2,p);if(!title.isEmpty())c.drawRoundRect(title,r,r,p);for(android.graphics.RectF button:rightButtons)c.drawRoundRect(button,button.height()/2,button.height()/2,p);}
        private void pill(android.graphics.Canvas canvas, LiquidGlassDecoration shadow, android.graphics.RectF rect,
                          float radius, float density, boolean dark, int color, int material, int blur) {
            if (rect.isEmpty()) return;
            glass.configure(color, radius, density, dark, material, blur);
            shadow.dropShadow(canvas, rect, radius, density, dark);
            glass.setBounds((int)Math.floor(rect.left),(int)Math.floor(rect.top),
                    (int)Math.ceil(rect.right),(int)Math.ceil(rect.bottom));
            glass.draw(canvas);
        }
    }

    static final class WindowHeaderState {
        final WeakReference<Activity> activity;
        final WeakReference<View> overlay, body; final Boolean overlayMode; final int bodyTop;
        WindowHeaderState(Activity activity, View overlay, Boolean mode, View body){this.activity=new WeakReference<>(activity);this.overlay=new WeakReference<>(overlay);this.overlayMode=mode;this.body=new WeakReference<>(body);this.bodyTop=body==null?0:body.getPaddingTop();}
    }

    // Resolve the same sheet edge for layout and drawing, including windows
    // where only the chat content is inset below a full-window action bar host.
    private static View sheetSurface(View host, View backdrop, int headerY, int[] at) {
        if (backdrop != null && backdrop.isAttachedToWindow() && backdrop.getWidth() > 0) {
            int hostX = at[0], hostY = at[1];
            backdrop.getLocationInWindow(at);
            if (at[1] > hostY && at[1] <= headerY) return backdrop;
            at[0] = hostX;
            at[1] = hostY;
        }
        return host;
    }

    static int sheetTopInWindow(View host, View backdrop, View header) {
        int[] at = new int[2];
        if (header != null && header.isAttachedToWindow()) header.getLocationInWindow(at);
        int headerY = header == null ? Integer.MAX_VALUE : at[1];
        if (host != null && host.isAttachedToWindow()) host.getLocationInWindow(at);
        else at[1] = 0;
        sheetSurface(host, backdrop, headerY, at);
        return Math.max(0, at[1]);
    }

    static boolean isInsetSheet(View host, View backdrop, View header) {
        View ref = host != null ? host : (backdrop != null ? backdrop : header);
        return isInsetSheet(ref, sheetTopInWindow(host, backdrop, header));
    }

    private static boolean isInsetSheet(View ref, int sheetTop) {
        if (ref == null || sheetTop <= 0) return false;
        float density = ref.getResources().getDisplayMetrics().density;
        if (density <= 0f) density = 1f;
        int statusBar = SystemBarsCoordinator.bars(ref).top;
        int threshold = Math.max(statusBar + Math.round(24f * density), Math.round(72f * density));
        return sheetTop > threshold;
    }

    static WindowHeaderState applyWindowHeader(View layout, View header, Activity activity, WindowHeaderState state) {
        if (header == null || header.getParent() == layout) return state;
        // ConvBox hosts its chat in a sibling pane. The Activity overlay and content
        // padding belong to the conversation list, even while that pane is hidden.
        if (HomeWallpaperFeature.isFolded(activity)) return state;
        View overlay=findAncestor(header,"androidx.appcompat.widget.ActionBarOverlayLayout");
        View body=activity.findViewById(android.R.id.content);
        if(state==null||state.overlay.get()!=overlay||state.body.get()!=body){restoreWindowHeader(state);Boolean mode=readOverlayMode(overlay);state=new WindowHeaderState(activity,overlay,mode,body);}
        if (overlay != null && !Boolean.TRUE.equals(readOverlayMode(overlay))) invokeOverlayMode(overlay, true);
        View headerParent = header.getParent() instanceof View ? (View) header.getParent() : null;
        if(!isInsetSheet(headerParent, layout, header) && body!=null && body.getPaddingTop()!=0) {
            body.setPadding(body.getPaddingLeft(),0,body.getPaddingRight(),body.getPaddingBottom());
        }
        return state;
    }

    static void restoreWindowHeader(WindowHeaderState state){restoreWindowHeader(state,false);}
    static void restoreWindowHeader(WindowHeaderState state,boolean detaching){if(state==null)return;Activity owner=state.activity.get();if(detaching&&owner!=null&&(owner.isFinishing()||owner.isDestroyed()))return;View overlay=state.overlay.get(),body=state.body.get();if(overlay!=null&&state.overlayMode!=null)invokeOverlayMode(overlay,state.overlayMode);if(body!=null&&body.getPaddingTop()==0)body.setPadding(body.getPaddingLeft(),state.bodyTop,body.getPaddingRight(),body.getPaddingBottom());}
    static Boolean isOverlayMode(View overlay) { return readOverlayMode(overlay); }
    private static Boolean readOverlayMode(View overlay){if(overlay==null)return null;try{java.lang.reflect.Method m=overlay.getClass().getMethod("isInOverlayMode");Object value=m.invoke(overlay);return value instanceof Boolean?(Boolean)value:null;}catch(Throwable ignored){return null;}}
    private static void invokeOverlayMode(View overlay,boolean enabled){if(overlay==null)return;try{java.lang.reflect.Method m=overlay.getClass().getMethod("setOverlayMode",boolean.class);m.invoke(overlay,enabled);}catch(Throwable ignored){}}

    static final class TopEdgeState {
        final FeedCards.GestureStrip gestureGap = new FeedCards.GestureStrip();
        final WeakReference<Activity> activity;
        final WeakReference<View> layout, wrapper; final int layoutTop, wrapperTop; final Window window; final Object wrapperStrategy;
        final java.util.Map<View, Integer> ancestorPaddingTops = new java.util.WeakHashMap<>();
        ViewGroup.MarginLayoutParams layoutMarginParams; int layoutTopMargin; boolean layoutTopMarginOwned;
        TopEdgeState(Activity activity, View layout, View wrapper, Window window) {
            this.activity=new WeakReference<>(activity);this.layout=new WeakReference<>(layout);this.wrapper=new WeakReference<>(wrapper);this.window=window;
            layoutTop=layout.getPaddingTop();wrapperTop=wrapper==null?0:wrapper.getPaddingTop();wrapperStrategy=wrapper==null?null:statusStrategy(wrapper);
        }
    }

    static TopEdgeState applyTopEdgeToEdge(View layout, Activity activity, TopEdgeState state) {
        Window window = activity.getWindow(); if (window == null) return state;
        View wrapper=findAncestor(layout,"com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout");
        if(state==null||state.layout.get()!=layout||state.window!=window){
            if (state != null) state.gestureGap.clear();
            ChatWindowInsetsCoordinator.acquire(activity,ChatWindowInsetsCoordinator.TOP);
            state=new TopEdgeState(activity,layout,wrapper,window);
        }
        state.gestureGap.updateChatGap(layout);
        if (window.getStatusBarColor() != Color.TRANSPARENT) window.setStatusBarColor(Color.TRANSPARENT);
        WindowInsetsController controller=window.getInsetsController();
        if (controller != null) {
            int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
            int value = SettingsTheme.isDark(activity) ? 0 : mask;
            if ((controller.getSystemBarsAppearance() & mask) != value) controller.setSystemBarsAppearance(value, mask);
        }
        if(layout.getPaddingTop()!=0)layout.setPadding(layout.getPaddingLeft(),0,layout.getPaddingRight(),layout.getPaddingBottom());
        if (wrapper != null) {
            Object strategy = statusStrategy(wrapper);
            if (!(strategy instanceof Enum<?>) || !"ALWAYS_HIDE".equals(((Enum<?>)strategy).name()))
                setStatusStrategy(wrapper, "ALWAYS_HIDE");
            if (wrapper.getPaddingTop() != 0)
                wrapper.setPadding(wrapper.getPaddingLeft(), 0, wrapper.getPaddingRight(), wrapper.getPaddingBottom());
        }
        View decor = window.getDecorView();
        View current = layout.getParent() instanceof View ? (View) layout.getParent() : null;
        for (int level = 0; current != null && level < 6; level++, current = current.getParent() instanceof View ? (View) current.getParent() : null) {
            String name = current.getClass().getName();
            if (current == decor || current.getId() == android.R.id.content
                    || "androidx.appcompat.widget.ActionBarOverlayLayout".equals(name)
                    || "com.tencent.mm.ui.tools.TestTimeForChatting".equals(name)) break;
            if (current == wrapper) continue;
            int paddingTop = current.getPaddingTop();
            if (paddingTop > 0) {
                state.ancestorPaddingTops.put(current, paddingTop);
                current.setPadding(current.getPaddingLeft(), 0, current.getPaddingRight(), current.getPaddingBottom());
            }
        }
        if (layout.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) layout.getLayoutParams();
            if (params != state.layoutMarginParams) {
                state.layoutMarginParams = params;
                state.layoutTopMargin = params.topMargin;
                state.layoutTopMarginOwned = false;
            }
            if (params.topMargin > 0) {
                if (!state.layoutTopMarginOwned || params.topMargin != 0) state.layoutTopMargin = params.topMargin;
                state.layoutTopMarginOwned = true;
                params.topMargin = 0;
                layout.setLayoutParams(params);
            }
        }
        return state;
    }

    static void restoreTopEdge(TopEdgeState state) {
        restoreTopEdge(state, false);
    }

    static void restoreTopEdge(TopEdgeState state, boolean detaching) {
        if(state==null)return;
        state.gestureGap.clear();
        Activity owner=state.activity.get();
        boolean tearingDown=owner!=null&&(owner.isFinishing()||owner.isDestroyed());
        if(detaching&&tearingDown){
            state.ancestorPaddingTops.clear();
            ChatWindowInsetsCoordinator.release(state.window,ChatWindowInsetsCoordinator.TOP,true);
            return;
        }
        View layout=state.layout.get(),wrapper=state.wrapper.get();
        if(layout!=null&&state.layoutTopMarginOwned&&layout.getLayoutParams()==state.layoutMarginParams&&state.layoutMarginParams.topMargin==0){
            state.layoutMarginParams.topMargin=state.layoutTopMargin;
            layout.setLayoutParams(state.layoutMarginParams);
        }
        for(java.util.Map.Entry<View,Integer> entry:state.ancestorPaddingTops.entrySet()){
            View ancestor=entry.getKey();
            if(ancestor!=null&&ancestor.getPaddingTop()==0){
                ancestor.setPadding(ancestor.getPaddingLeft(),entry.getValue(),ancestor.getPaddingRight(),ancestor.getPaddingBottom());
            }
        }
        state.ancestorPaddingTops.clear();
        if(layout!=null&&layout.getPaddingTop()==0)layout.setPadding(layout.getPaddingLeft(),state.layoutTop,layout.getPaddingRight(),layout.getPaddingBottom());
        if(wrapper!=null){if(state.wrapperStrategy!=null)setStatusStrategy(wrapper,state.wrapperStrategy);if(wrapper.getPaddingTop()==0)wrapper.setPadding(wrapper.getPaddingLeft(),state.wrapperTop,wrapper.getPaddingRight(),wrapper.getPaddingBottom());}
        ChatWindowInsetsCoordinator.release(state.window,ChatWindowInsetsCoordinator.TOP,detaching);
    }

    private static Object statusStrategy(View wrapper){try{return wrapper.getClass().getMethod("getStatusBarStrategy").invoke(wrapper);}catch(Throwable ignored){return null;}}
    private static void setStatusStrategy(View wrapper,String name){try{java.lang.reflect.Method method=null;for(java.lang.reflect.Method candidate:wrapper.getClass().getMethods())if("setStatusBarStrategy".equals(candidate.getName())&&candidate.getParameterTypes().length==1){method=candidate;break;}if(method==null)return;for(Object value:method.getParameterTypes()[0].getEnumConstants())if(value instanceof Enum&&name.equals(((Enum<?>)value).name())){method.invoke(wrapper,value);return;}}catch(Throwable ignored){}}
    private static void setStatusStrategy(View wrapper,Object value){if(value==null)return;try{wrapper.getClass().getMethod("setStatusBarStrategy",value.getClass()).invoke(wrapper,value);}catch(Throwable ignored){}}
    private static int sampleColor(View view) {
        Drawable background=view.getBackground();
        if(background instanceof ColorDrawable&&Color.alpha(((ColorDrawable)background).getColor())>=128)return ((ColorDrawable)background).getColor();
        return SettingsTheme.isDark(view.getContext())?0xFF242424:0xFFF7F7F7;
    }
    private static View findAncestor(View view,String name){for(View current=view;current!=null;current=current.getParent() instanceof View?(View)current.getParent():null)if(name.equals(current.getClass().getName()))return current;return null;}
    private static View findUnique(View root,String name,int limit){View found=null;ArrayDeque<View> q=new ArrayDeque<>();q.add(root);for(int n=0;!q.isEmpty()&&n<limit;n++){View v=q.removeFirst();if(name.equals(v.getClass().getName())){if(found!=null&&found!=v)return null;found=v;}if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)q.addLast(g.getChildAt(i));}}return found;}
}
