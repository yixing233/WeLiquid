package dev.weliquid.feature;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/**
 * Renders WeChat Official Account's bottom custom menu bar ({@code ChatFooterCustom})
 * with the same floating glass card geometry, edge-to-edge bottom clearance, and
 * zero-slot message underlay as {@link FloatingChatFooterFeature}.
 */
final class FloatingChatCustomFooter {
    private static final String CUSTOM_A = "com.tencent.mm.ui.chatting.ChatFooterCustom";
    private static final String CUSTOM_B = "com.tencent.mm.pluginsdk.ui.chat.ChatFooterCustom";
    private static final String FOOTER = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter";
    private static final String PANEL = "com.tencent.mm.pluginsdk.ui.chat.ChatFooterBottom";
    private static final String MORE_BAR = "com.tencent.mm.ui.chatting.ChattingFooterMoreBtnBar";
    private static final String LAYOUT = "com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout";
    private static final String SCROLL = "com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout";
    private static final String LIST_HOST = "com.tencent.mm.ui.chatting.view.MMChattingListView";
    private static final String LIST_A = "com.tencent.mm.pluginsdk.ui.tools.ScrollControlRecyclerView";
    private static final String LIST_B = "com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView";
    private static final int DISCOVERY_LIMIT = 768;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<View, WeakReference<State>> STATES = new WeakHashMap<>();
    private static final Set<Method> HOOKS = new HashSet<>();
    private static Config config = new Config();
    private static boolean initialized;

    private FloatingChatCustomFooter() { }

    static synchronized void init(ClassLoader loader) {
        if (initialized) return;
        initialized = true;
        config = new Config();
        if (loader == null) return;
        XC_MethodHook hook = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                try {
                    if (!param.hasThrowable() && param.thisObject instanceof View) {
                        observe((View) param.thisObject);
                    }
                } catch (Throwable error) {
                    log("hook error=" + error.getClass().getSimpleName());
                }
            }
        };
        for (String className : new String[]{CUSTOM_A, CUSTOM_B}) {
            try {
                Class<?> type = Class.forName(className, false, loader);
                try {
                    XposedBridge.hookAllConstructors(type, hook);
                } catch (Throwable error) {
                    log("ctor unavailable=" + className + " " + error.getClass().getSimpleName());
                }
                optionalHookDeclaredBelow(type, "onAttachedToWindow", hook);
                optionalHookDeclaredBelow(type, "setVisibility", hook, int.class);
            } catch (ClassNotFoundException ignored) {
            } catch (Throwable error) {
                log("class unavailable=" + className + " " + error.getClass().getSimpleName());
            }
        }
    }

    static boolean isCustomFooter(View view) {
        return view != null && (isType(view, CUSTOM_A) || isType(view, CUSTOM_B));
    }

    static void onAttached(View view) {
        try {
            if (isCustomFooter(view)) observe(view);
        } catch (Throwable error) {
            log("attach error=" + error.getClass().getSimpleName());
        }
    }

    static void refresh() {
        try {
            config = new Config();
            for (WeakReference<State> ref : new ArrayList<>(STATES.values())) {
                State state = ref.get();
                if (state != null) {
                    state.watch();
                    state.apply();
                }
            }
        } catch (Throwable error) {
            log("refresh error=" + error.getClass().getSimpleName());
        }
    }

    static void discoverFromHiddenFooter(View footer, View scroll, View layout) {
        try {
            if (!config.enabled || footer == null || !footer.isAttachedToWindow() || footer.isShown()) return;
            for (WeakReference<State> ref : new ArrayList<>(STATES.values())) {
                State state = ref.get();
                if (state == null) continue;
                View bar = state.barRef.get();
                if (bar != null && bar.isAttachedToWindow() && bar.isShown()
                        && (sameHost(bar, scroll) || sameHost(bar, layout))) {
                    state.watch();
                    state.apply();
                    return;
                }
            }
            View found = findCandidate(footer, scroll);
            if (found == null && layout != null && layout != scroll) {
                found = findCandidate(footer, layout);
            }
            if (found != null) observe(found);
        } catch (Throwable error) {
            log("discover error=" + error.getClass().getSimpleName());
        }
    }

    static View findActive(View root, Activity activity) {
        if (root == null) return null;
        View found = null;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        int admitted = 1;
        while (!queue.isEmpty()) {
            View view = queue.removeFirst();
            if (view.getVisibility() != View.VISIBLE || view.getAlpha() <= 0f) continue;
            if (isCustomFooter(view)) {
                if (view.isAttachedToWindow() && view.isShown()
                        && ChatToolbarLifecycle.findActivity(view.getContext()) == activity) {
                    if (found != null) return null;
                    found = view;
                }
                continue;
            }
            String name = view.getClass().getName();
            if (FOOTER.equals(name) || PANEL.equals(name)
                    || LIST_HOST.equals(name) || LIST_A.equals(name) || LIST_B.equals(name)) continue;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                if (group.getChildCount() > DISCOVERY_LIMIT - admitted) return null;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                    admitted++;
                }
            }
        }
        return found;
    }

    static void onFooterShown(View footer, View scroll, View layout) {
        try {
            if (footer == null || !footer.isShown()) return;
            for (WeakReference<State> ref : new ArrayList<>(STATES.values())) {
                State state = ref.get();
                if (state == null) continue;
                View bar = state.barRef.get();
                if (bar != null && !bar.isShown() && (sameHost(bar, scroll) || sameHost(bar, layout))) {
                    state.release(false, true);
                }
            }
        } catch (Throwable error) {
            log("footer-shown error=" + error.getClass().getSimpleName());
        }
    }

    static void beforeFitSystemWindows(View layout, int bottom) {
        if (!config.enabled || layout == null) return;
        for (WeakReference<State> ref : new ArrayList<>(STATES.values())) {
            State state = ref.get();
            if (state != null && state.stripLayout == layout && state.stripState != null) {
                state.stripState.beforeFit(layout, bottom);
            }
        }
    }

    static void afterFitSystemWindows(View layout, boolean succeeded) {
        if (!config.enabled || layout == null) return;
        for (WeakReference<State> ref : new ArrayList<>(STATES.values())) {
            State state = ref.get();
            if (state != null && state.stripLayout == layout && state.stripState != null) {
                state.stripState.afterFit(layout, succeeded);
            }
        }
    }

    static void observe(View bar) {
        if (bar == null || !isCustomFooter(bar)) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            WeakReference<View> ref = new WeakReference<>(bar);
            MAIN.post(() -> observe(ref.get()));
            return;
        }
        State state = stateOf(bar);
        if (state == null) {
            state = new State(bar);
            STATES.put(bar, new WeakReference<>(state));
            bar.addOnAttachStateChangeListener(state);
        }
        state.watch();
        state.apply();
    }

    private static State stateOf(View bar) {
        WeakReference<State> ref = STATES.get(bar);
        return ref == null ? null : ref.get();
    }

    private static View findCandidate(View footer, View root) {
        if (!(root instanceof ViewGroup) || !root.isAttachedToWindow()) return null;
        ArrayDeque<View> queue = new ArrayDeque<>();
        ArrayDeque<Integer> depths = new ArrayDeque<>();
        queue.add(root);
        depths.add(0);
        int visited = 0;
        while (!queue.isEmpty() && visited < 64) {
            View view = queue.removeFirst();
            int depth = depths.removeFirst();
            visited++;
            if (view == null || view == footer) continue;
            String name = view.getClass().getName();
            if (FOOTER.equals(name) || PANEL.equals(name) || MORE_BAR.equals(name)
                    || LIST_HOST.equals(name) || LIST_A.equals(name) || LIST_B.equals(name)
                    || "androidx.appcompat.widget.ActionBarContainer".equals(name)
                    || "androidx.appcompat.widget.Toolbar".equals(name)) continue;
            if (!view.isShown() || view.getWidth() <= 0 || view.getHeight() <= 0) continue;
            if (isCustomFooter(view)) return view;
            if (depth < 4 && view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                    depths.addLast(depth + 1);
                }
            }
        }
        return null;
    }

    private static boolean sameHost(View bar, View host) {
        if (bar == null || host == null) return false;
        for (View current = bar; current != null;
             current = current.getParent() instanceof View ? (View) current.getParent() : null) {
            if (current == host) return true;
        }
        return false;
    }

    private static boolean isType(View view, String className) {
        for (Class<?> c = view.getClass(); c != null; c = c.getSuperclass()) {
            if (className.equals(c.getName())) return true;
        }
        return false;
    }

    private static final class Config {
        final boolean enabled = FloatingChatFooterFeature.enabled();
        final int corner = FloatingChatFooterFeature.cornerRadiusDp();
        final int side = FloatingChatFooterFeature.sideMarginDp();
        final int gap = FloatingChatFooterFeature.bottomGapDp();
        final int elevation = FloatingChatFooterFeature.elevationDp();
        final int glass = ChatGlassSurface.mode("chat_footer");
        final int glassBlur = ChatGlassSurface.blurRadiusDp("chat_footer", glass);
    }

    private static final class State implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        final WeakReference<View> barRef;
        ViewTreeObserver observer;
        Drawable originalBackground, surface, owned;
        ViewOutlineProvider originalOutline;
        boolean originalClipToOutline, captured, styled, marginsApplied, applying;
        float originalElevation;
        int surfaceColor, surfaceCorner = -1;
        int outlineWidth = -1, outlineHeight = -1, outlineCorner = -1;
        ViewGroup.MarginLayoutParams barParams;
        int baseLeft, baseRight, baseTop, baseBottom;
        int appliedLeft, appliedRight, appliedTop, appliedBottom;
        ChatTailSpacer tail;
        Window ownedEdgeWindow;
        View stripLayout;
        FloatingChatFooterFeature.StripState stripState;
        final List<ClipState> clips = new ArrayList<>();
        final Map<View, Integer> hiddenDividers = new IdentityHashMap<>();
        final Map<View, Drawable> clearedBackgrounds = new IdentityHashMap<>();
        final Map<View, Drawable> clearedReplacements = new IdentityHashMap<>();
        final ViewOutlineProvider outline = new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline target) {
                int w = view.getWidth(), h = view.getHeight();
                if (w > 0 && h > 0) {
                    float density = view.getResources().getDisplayMetrics().density;
                    if (density <= 0f) density = 1f;
                    float radius = Math.min(config.corner * density, Math.min(w, h) / 2f);
                    target.setRoundRect(0, 0, w, h, radius);
                } else {
                    target.setEmpty();
                }
            }
        };

        State(View bar) { this.barRef = new WeakReference<>(bar); }

        void watch() {
            View bar = barRef.get();
            if (!config.enabled || bar == null || !bar.isAttachedToWindow()) { unwatch(); return; }
            ViewTreeObserver next = bar.getViewTreeObserver();
            if (observer == next && next.isAlive()) return;
            unwatch();
            if (next.isAlive()) {
                observer = next;
                observer.addOnPreDrawListener(this);
            }
        }

        private void unwatch() {
            if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
            observer = null;
        }

        @Override public boolean onPreDraw() {
            try { apply(); } catch (Throwable error) { log("preDraw error=" + error.getClass().getSimpleName()); }
            return true;
        }

        @Override public void onViewAttachedToWindow(View v) {
            try {
                watch();
                apply();
            } catch (Throwable error) {
                log("attach error=" + error.getClass().getSimpleName());
            }
        }

        @Override public void onViewDetachedFromWindow(View v) {
            try {
                unwatch();
                release(true, false);
            } catch (Throwable error) {
                log("detach error=" + error.getClass().getSimpleName());
            }
        }

        final LayoutSafeUpdate layoutUpdate = new LayoutSafeUpdate(this::apply);

        void apply() {
            View bar = barRef.get();
            if (bar == null || applying) return;
            if (layoutUpdate.defer(bar)) return;
            if (!config.enabled) { release(false, false); return; }
            if (!bar.isAttachedToWindow()) { release(true, false); return; }
            if (!bar.isShown()) {
                release(false, isSiblingBottomBarShown(bar));
                return;
            }
            applying = true;
            try {
                float density = bar.getResources().getDisplayMetrics().density;
                if (density <= 0f) density = 1f;
                bindBottomEdge(bar);
                capture(bar);
                applyMargins(bar, density);
                unclipAncestors(bar);
                cleanInnerChrome(bar, density);
                style(bar, density);
                if (bar.getWidth() > 0 && bar.getHeight() > 0) {
                    updateTail(bar);
                }
            } catch (Throwable error) {
                log("apply error=" + error.getClass().getSimpleName());
                release(false, false);
            } finally {
                applying = false;
            }
        }

        private boolean isSiblingBottomBarShown(View bar) {
            if (!(bar.getParent() instanceof ViewGroup)) return false;
            ViewGroup parent = (ViewGroup) bar.getParent();
            for (int i = 0; i < parent.getChildCount(); i++) {
                View sibling = parent.getChildAt(i);
                if (sibling == null || sibling == bar || !sibling.isShown()) continue;
                String name = sibling.getClass().getName();
                if (FOOTER.equals(name) || MORE_BAR.equals(name)) return true;
            }
            return false;
        }

        private void bindBottomEdge(View bar) {
            View nextLayout = ancestor(bar, LAYOUT);
            Activity activity = ChatToolbarLifecycle.findActivity(bar.getContext());
            Window window = activity == null ? null : activity.getWindow();
            if (stripLayout != nextLayout) {
                if (stripState != null) stripState.restore(stripLayout);
                stripState = null;
                stripLayout = nextLayout;
            }
            if (window == null) return;
            if (!ChatWindowInsetsCoordinator.isBottomOwned(window)) {
                ownedEdgeWindow = ChatWindowInsetsCoordinator.acquire(activity, ChatWindowInsetsCoordinator.BOTTOM);
            } else if (ownedEdgeWindow == window && ChatWindowInsetsCoordinator.needsBottomReassert(activity)) {
                ChatWindowInsetsCoordinator.reassertBottom(activity);
            }
            if (nextLayout != null && stripState == null && !FloatingChatFooterFeature.hasStripState(nextLayout)) {
                stripState = FloatingChatFooterFeature.StripState.capture(nextLayout);
                stripState.apply(nextLayout);
            } else if (stripState != null && nextLayout != null) {
                stripState.apply(nextLayout);
            }
        }

        private void capture(View bar) {
            if (!captured) {
                captured = true;
                originalBackground = bar.getBackground();
                originalOutline = bar.getOutlineProvider();
                originalClipToOutline = bar.getClipToOutline();
                originalElevation = bar.getElevation();
            }
            if (bar.getLayoutParams() instanceof ViewGroup.MarginLayoutParams && bar.getLayoutParams() != barParams) {
                barParams = (ViewGroup.MarginLayoutParams) bar.getLayoutParams();
                baseLeft = barParams.leftMargin;
                baseRight = barParams.rightMargin;
                baseTop = barParams.topMargin;
                baseBottom = barParams.bottomMargin;
                marginsApplied = false;
            }
        }

        private void applyMargins(View bar, float density) {
            if (!(bar.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) bar.getLayoutParams();
            if (!marginsApplied || params != barParams) {
                barParams = params;
                baseLeft = params.leftMargin;
                baseRight = params.rightMargin;
                baseTop = params.topMargin;
                baseBottom = params.bottomMargin;
            } else {
                if (params.leftMargin != appliedLeft) baseLeft = params.leftMargin;
                if (params.rightMargin != appliedRight) baseRight = params.rightMargin;
                if (params.topMargin != appliedTop) baseTop = params.topMargin;
                if (params.bottomMargin != appliedBottom) baseBottom = params.bottomMargin;
            }

            View host = bar.getParent() instanceof View ? (View) bar.getParent() : bar;
            int side = Math.round(config.side * density);
            int gap = Math.round(config.gap * density);

            int remaining = 0;
            try {
                remaining = Math.max(FloatingFooterLayout.remainingBottom(host),
                        FloatingFooterLayout.pillClearance(host));
                remaining = Math.max(0, remaining - FloatingFooterLayout.bottomCorrection(host));
            } catch (Throwable ignored) { }

            int availableWidth = host.getWidth() - host.getPaddingLeft() - host.getPaddingRight();
            int floorWidth = Math.round(140f * density);
            int extraLeft = side, extraRight = side;
            if (availableWidth > 0 && availableWidth - baseLeft - baseRight - extraLeft - extraRight < floorWidth) {
                extraLeft = 0;
                extraRight = 0;
            }

            int totalGap = gap + remaining;
            int left = baseLeft + extraLeft;
            int right = baseRight + extraRight;
            int top = baseTop;
            int bottom = baseBottom + totalGap;

            boolean isVerticalLinear = host instanceof LinearLayout
                    && ((LinearLayout) host).getOrientation() == LinearLayout.VERTICAL;
            if (isVerticalLinear) {
                int barHeight = bar.getHeight();
                if (barHeight <= 0) {
                    if (params.leftMargin != left || params.rightMargin != right) {
                        appliedLeft = left;
                        appliedRight = right;
                        appliedTop = params.topMargin;
                        appliedBottom = params.bottomMargin;
                        marginsApplied = true;
                        params.leftMargin = left;
                        params.rightMargin = right;
                        bar.setLayoutParams(params);
                    }
                    bar.postInvalidateOnAnimation();
                    return;
                }
                bottom = totalGap;
                top = -(barHeight + bottom);
            }

            appliedLeft = left;
            appliedRight = right;
            appliedTop = top;
            appliedBottom = bottom;
            marginsApplied = true;
            if (params.leftMargin != left || params.rightMargin != right
                    || params.topMargin != top || params.bottomMargin != bottom) {
                params.leftMargin = left;
                params.rightMargin = right;
                params.topMargin = top;
                params.bottomMargin = bottom;
                bar.setLayoutParams(params);
            }
        }

        private void unclipAncestors(View bar) {
            View current = bar.getParent() instanceof View ? (View) bar.getParent() : null;
            for (int depth = 0; depth < 3 && current instanceof ViewGroup; depth++) {
                ViewGroup group = (ViewGroup) current;
                ensureUnclipped(group);
                if (LAYOUT.equals(current.getClass().getName())) break;
                current = current.getParent() instanceof View ? (View) current.getParent() : null;
            }
        }

        private void ensureUnclipped(ViewGroup group) {
            for (ClipState state : clips) {
                if (state.group == group) {
                    state.release();
                    return;
                }
            }
            ClipState next = new ClipState(group);
            next.release();
            clips.add(next);
        }

        private void cleanInnerChrome(View root, float density) {
            if (!(root instanceof ViewGroup)) return;
            cleanSubtree((ViewGroup) root, root, density, 0, new int[]{0});
        }

        private void cleanSubtree(ViewGroup parent, View bar, float density, int depth, int[] budget) {
            if (depth > 3 || budget[0] >= 64) return;
            int maxHorizH = Math.max(2, (int) Math.ceil(2f * density));
            int maxVertW = Math.max(3, (int) Math.ceil(3f * density));
            int barW = bar.getWidth();
            for (int i = 0; i < parent.getChildCount() && budget[0] < 64; i++) {
                View child = parent.getChildAt(i);
                budget[0]++;
                if (child == null || !child.isShown()) continue;
                int w = child.getWidth(), h = child.getHeight();
                if (h > 0 && h <= maxHorizH && barW > 0 && w >= barW * 0.5f && !(child instanceof TextView)) {
                    if (!hiddenDividers.containsKey(child)) {
                        hiddenDividers.put(child, child.getVisibility());
                    }
                    if (child.getVisibility() != View.GONE) child.setVisibility(View.GONE);
                    continue;
                }
                if (child instanceof TextView) continue;
                if (child instanceof ImageView) {
                    if (w > 0 && w <= maxVertW) continue;
                    Drawable bg = child.getBackground();
                    if (bg instanceof ColorDrawable && Color.alpha(((ColorDrawable) bg).getColor()) > 0
                            && bg != clearedReplacements.get(child)) {
                        clearViewBackground(child, bg);
                    }
                    continue;
                }
                if (child instanceof ViewGroup) {
                    Drawable bg = child.getBackground();
                    if (bg != null && bg != surface && bg != clearedReplacements.get(child)) {
                        if (!child.isClickable() || isOpaqueRestingDrawable(child, bg)) {
                            clearViewBackground(child, bg);
                        }
                    }
                    cleanSubtree((ViewGroup) child, bar, density, depth + 1, budget);
                }
            }
        }

        private void clearViewBackground(View child, Drawable original) {
            clearedBackgrounds.put(child, original);
            Drawable replacement = new ColorDrawable(Color.TRANSPARENT);
            clearedReplacements.put(child, replacement);
            child.setBackground(replacement);
        }

        private static boolean isOpaqueRestingDrawable(View view, Drawable bg) {
            if (bg instanceof ColorDrawable) return Color.alpha(((ColorDrawable) bg).getColor()) > 0;
            if (view.isPressed()) return false;
            Drawable current = bg.getCurrent();
            if (current instanceof ColorDrawable) return Color.alpha(((ColorDrawable) current).getColor()) > 0;
            return current != null && current.getOpacity() == PixelFormat.OPAQUE;
        }

        private void style(View bar, float density) {
            boolean dark = SettingsTheme.isDark(bar.getContext());
            int color = dark ? 0xFF252825 : 0xFFF7F7F7;
            int w = bar.getWidth(), h = bar.getHeight();
            float maxRadius = (w > 0 && h > 0) ? Math.min(w, h) / 2f : config.corner * density;
            float cornerPx = Math.min(config.corner * density, maxRadius);
            int radius = Math.round(cornerPx);
            boolean glass = config.glass != ChatGlassSurface.PLAIN;
            Drawable current = bar.getBackground();
            if (glass) {
                if (current instanceof ChatGlassSurface) {
                    surface = current;
                } else {
                    if (styled && current != owned) originalBackground = current;
                    surface = new ChatGlassSurface(bar).material("chat_footer");
                    surfaceColor = 0;
                    surfaceCorner = -1;
                }
                ((ChatGlassSurface) surface).configure(color, radius, density, dark, config.glass, config.glassBlur);
            } else {
                if (surface instanceof ChatGlassSurface) {
                    ((ChatGlassSurface) surface).stop();
                    surface = null;
                    surfaceCorner = -1;
                }
                if (!(surface instanceof GradientDrawable)) {
                    surface = new GradientDrawable();
                    surfaceCorner = -1;
                }
                GradientDrawable gd = (GradientDrawable) surface;
                if (surfaceColor != color || surfaceCorner < 0) {
                    gd.setColor(color);
                    surfaceColor = color;
                }
                if (surfaceCorner != radius) {
                    gd.setCornerRadius(radius);
                    surfaceCorner = radius;
                }
            }
            if (bar.getBackground() != surface) {
                if (styled && current != owned) originalBackground = current;
                bar.setBackground(surface);
                owned = surface;
            }
            float targetElevation = config.elevation * density;
            if (bar.getElevation() != targetElevation) bar.setElevation(targetElevation);

            boolean validOutline = w > 0 && h > 0;
            if (validOutline) {
                if (bar.getOutlineProvider() != outline) {
                    if (styled) {
                        originalOutline = bar.getOutlineProvider();
                        originalClipToOutline = bar.getClipToOutline();
                        originalElevation = bar.getElevation();
                    }
                    bar.setOutlineProvider(outline);
                }
                if (!bar.getClipToOutline()) bar.setClipToOutline(true);
                if (outlineWidth != w || outlineHeight != h || outlineCorner != radius) {
                    outlineWidth = w;
                    outlineHeight = h;
                    outlineCorner = radius;
                    bar.invalidateOutline();
                }
            } else if (bar.getOutlineProvider() == outline) {
                bar.setOutlineProvider(originalOutline);
                bar.setClipToOutline(originalClipToOutline);
                bar.invalidateOutline();
            }
            styled = true;
        }

        private void updateTail(View bar) {
            if (!(bar.getParent() instanceof ViewGroup)) return;
            ViewGroup parent = (ViewGroup) bar.getParent();
            View list = findList(parent, bar);
            if (list == null) {
                if (tail != null) { tail.release(); tail = null; }
                return;
            }
            if (tail == null || tail.view() != list) {
                if (tail != null) tail.release();
                tail = ChatTailSpacer.obtain(list);
            }
            if (tail == null) return;
            View common = commonParent(bar, list);
            int[] barAt = new int[2], listAt = new int[2];
            bar.getLocationOnScreen(barAt);
            list.getLocationOnScreen(listAt);
            int pullOffset = common instanceof ViewGroup ? ChatTailSpacer.pullOffset(list, (ViewGroup) common) : 0;
            int obstruction = Math.max(0, Math.min(list.getHeight(),
                    listAt[1] + pullOffset + list.getHeight() - barAt[1]));
            if (!tail.update(obstruction, false)) bar.postInvalidateOnAnimation();
        }

        private static View findList(ViewGroup parent, View bar) {
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child == bar) continue;
                View found = ChatTailSpacer.recycler(child);
                if (found != null) return found;
            }
            for (View current = parent.getParent() instanceof View ? (View) parent.getParent() : null;
                 current instanceof ViewGroup;
                 current = current.getParent() instanceof View ? (View) current.getParent() : null) {
                ViewGroup ancestor = (ViewGroup) current;
                for (int i = 0; i < ancestor.getChildCount(); i++) {
                    View child = ancestor.getChildAt(i);
                    if (sameHost(bar, child)) continue;
                    View found = ChatTailSpacer.recycler(child);
                    if (found != null) return found;
                }
                if (LAYOUT.equals(current.getClass().getName())) break;
            }
            return null;
        }

        private static View commonParent(View a, View b) {
            for (View pa = a.getParent() instanceof View ? (View) a.getParent() : null;
                 pa != null;
                 pa = pa.getParent() instanceof View ? (View) pa.getParent() : null) {
                if (sameHost(b, pa)) return pa;
            }
            return a.getParent() instanceof View ? (View) a.getParent() : null;
        }

        private static View ancestor(View view, String className) {
            for (View cur = view; cur != null; cur = cur.getParent() instanceof View ? (View) cur.getParent() : null) {
                if (className.equals(cur.getClass().getName())) return cur;
            }
            return null;
        }

        void release(boolean detaching, boolean handoffToFooter) {
            if (surface instanceof ChatGlassSurface) ((ChatGlassSurface) surface).stop();
            View bar = barRef.get();
            if (tail != null) {
                if (!handoffToFooter) tail.release();
                tail = null;
            }
            if (captured && bar != null) {
                if (surface != null && bar.getBackground() == surface) bar.setBackground(originalBackground);
                if (bar.getOutlineProvider() == outline) {
                    bar.setOutlineProvider(originalOutline);
                    bar.setClipToOutline(originalClipToOutline);
                    bar.setElevation(originalElevation);
                }
                if (marginsApplied && bar.getLayoutParams() == barParams && barParams != null) {
                    if (barParams.leftMargin == appliedLeft) barParams.leftMargin = baseLeft;
                    if (barParams.rightMargin == appliedRight) barParams.rightMargin = baseRight;
                    if (barParams.topMargin == appliedTop) barParams.topMargin = baseTop;
                    if (barParams.bottomMargin == appliedBottom) barParams.bottomMargin = baseBottom;
                    bar.setLayoutParams(barParams);
                }
            }
            for (Map.Entry<View, Integer> entry : hiddenDividers.entrySet()) {
                View divider = entry.getKey();
                if (divider != null && divider.getVisibility() == View.GONE) {
                    divider.setVisibility(entry.getValue());
                }
            }
            hiddenDividers.clear();
            for (Map.Entry<View, Drawable> entry : clearedBackgrounds.entrySet()) {
                View child = entry.getKey();
                if (child != null && child.getBackground() == clearedReplacements.get(child)) {
                    child.setBackground(entry.getValue());
                }
            }
            clearedBackgrounds.clear();
            clearedReplacements.clear();
            for (int i = clips.size() - 1; i >= 0; i--) clips.get(i).restore();
            clips.clear();
            if (stripState != null) {
                stripState.restore(stripLayout);
                stripState = null;
                stripLayout = null;
            }
            if (ownedEdgeWindow != null) {
                if (!handoffToFooter) {
                    ChatWindowInsetsCoordinator.release(ownedEdgeWindow, ChatWindowInsetsCoordinator.BOTTOM, detaching);
                }
                ownedEdgeWindow = null;
            }

            surface = null;
            owned = null;
            originalBackground = null;
            originalOutline = null;
            barParams = null;
            captured = false;
            styled = false;
            marginsApplied = false;
            surfaceColor = 0;
            surfaceCorner = -1;
            outlineWidth = -1;
            outlineHeight = -1;
            outlineCorner = -1;
        }
    }

    private static final class ClipState {
        final ViewGroup group;
        final boolean children, padding;
        ClipState(ViewGroup group) {
            this.group = group;
            this.children = group.getClipChildren();
            this.padding = group.getClipToPadding();
        }
        void release() {
            if (group.getClipChildren()) group.setClipChildren(false);
            if (group.getClipToPadding()) group.setClipToPadding(false);
        }
        void restore() {
            group.setClipChildren(children);
            group.setClipToPadding(padding);
        }
    }

    private static void optionalHookDeclaredBelow(Class<?> type, String name, XC_MethodHook callback, Class<?>... params) {
        try {
            Method m = inherited(type, name, params);
            Class<?> owner = m.getDeclaringClass();
            if (owner == View.class || owner == ViewGroup.class || owner == LinearLayout.class) return;
            hook(m, callback);
        } catch (Throwable error) {
            log("hook unavailable=" + name);
        }
    }

    private static Method inherited(Class<?> type, String name, Class<?>... params) throws NoSuchMethodException {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                Method m = c.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) { }
        }
        throw new NoSuchMethodException(name);
    }

    private static synchronized void hook(Method method, XC_MethodHook callback) {
        if (!HOOKS.contains(method)) {
            XposedBridge.hookMethod(method, callback);
            HOOKS.add(method);
        }
    }

    private static void log(String message) {
        try { XposedBridge.log("WEX: 公众号菜单栏: " + message); } catch (Throwable ignored) { }
    }
}
