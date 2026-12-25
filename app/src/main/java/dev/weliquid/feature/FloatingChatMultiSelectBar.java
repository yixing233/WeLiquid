package dev.weliquid.feature;

import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

/**
 * Renders WeChat's chat message multi-select bottom action bar as separated
 * floating circular/capsule glass buttons with zero-slot message underlay.
 */
final class FloatingChatMultiSelectBar {
    private static final String MORE_BAR = "com.tencent.mm.ui.chatting.ChattingFooterMoreBtnBar";
    private static final String FOOTER = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter";
    private static final String PANEL = "com.tencent.mm.pluginsdk.ui.chat.ChatFooterBottom";
    private static final String FOOTER_CUSTOM = "com.tencent.mm.pluginsdk.ui.chat.ChatFooterCustom";
    private static final String FOOTER_CUSTOM_UI = "com.tencent.mm.ui.chatting.ChatFooterCustom";
    private static final String LAYOUT = "com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout";
    private static final String SCROLL = "com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout";
    private static final String LIST_HOST = "com.tencent.mm.ui.chatting.view.MMChattingListView";
    private static final String LIST_A = "com.tencent.mm.pluginsdk.ui.tools.ScrollControlRecyclerView";
    private static final String LIST_B = "com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<View, WeakReference<State>> STATES = new WeakHashMap<>();
    private static final Set<Method> HOOKS = new HashSet<>();
    private static Config config = new Config();
    private static boolean initialized;

    private FloatingChatMultiSelectBar() { }

    static synchronized void init(ClassLoader loader) {
        if (initialized) return;
        initialized = true;
        config = new Config();
        if (loader == null) return;
        try {
            Class<?> type = Class.forName(MORE_BAR, false, loader);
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
            try {
                XposedBridge.hookAllConstructors(type, hook);
            } catch (Throwable error) {
                log("ctor unavailable=" + error.getClass().getSimpleName());
            }
            optionalHookDeclaredBelow(type, "onAttachedToWindow", hook);
            optionalHookDeclaredBelow(type, "setVisibility", hook, int.class);
        } catch (Throwable error) {
            log("class unavailable=" + error.getClass().getSimpleName() + "; structural fallback");
        }
    }

    static void onAttached(View view) {
        try {
            if (view != null && isType(view, MORE_BAR)) observe(view);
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

    private static void observe(View bar) {
        if (bar == null) return;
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
        View structural = null;
        int visited = 0;
        while (!queue.isEmpty() && visited < 64) {
            View view = queue.removeFirst();
            int depth = depths.removeFirst();
            visited++;
            if (view == null || view == footer) continue;
            String name = view.getClass().getName();
            if (PANEL.equals(name) || LIST_HOST.equals(name) || LIST_A.equals(name) || LIST_B.equals(name)
                    || "androidx.appcompat.widget.ActionBarContainer".equals(name)
                    || "androidx.appcompat.widget.Toolbar".equals(name)) continue;
            if (!view.isShown() || view.getWidth() <= 0 || view.getHeight() <= 0) continue;
            if (isType(view, MORE_BAR)) return view;
            boolean rootHost = view == root;
            if (!rootHost && isExcludedStructural(view, name)) continue;
            if (structural == null && !rootHost && view instanceof ViewGroup
                    && looksLikeActionBar((ViewGroup) view, root)) {
                structural = view;
            }
            if (depth < 4 && view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                    depths.addLast(depth + 1);
                }
            }
        }
        return structural;
    }

    private static boolean isExcludedStructural(View view, String name) {
        if (isType(view, FOOTER) || isType(view, FOOTER_CUSTOM) || isType(view, FOOTER_CUSTOM_UI) || isType(view, PANEL)
                || isType(view, LAYOUT) || isType(view, SCROLL)) return true;
        return name.contains("TipsBar") || name.contains("ActionBar") || name.contains("Toolbar");
    }

    private static boolean looksLikeActionBar(ViewGroup view, View host) {
        float density = view.getResources().getDisplayMetrics().density;
        if (density <= 0f) density = 1f;
        int h = view.getHeight(), w = view.getWidth(), hostW = host.getWidth();
        if (h < Math.round(36f * density) || h > Math.round(112f * density)) return false;
        if (hostW > 0 && w < Math.round(hostW * 0.6f)) return false;
        int[] hostAt = new int[2], barAt = new int[2];
        location(host, hostAt);
        location(view, barAt);
        int hostBottom = hostAt[1] + host.getHeight();
        int barBottom = barAt[1] + h;
        if (hostBottom - barBottom > Math.round(120f * density)) return false;
        if (containsEditText(view, 0, new int[]{0})) return false;
        ViewGroup row = resolveRow(view, null);
        List<View> items = new ArrayList<>();
        collectActionItems(row, items, density);
        if (items.size() < 3 || items.size() > 6) return false;
        return isHorizontalRow(items);
    }

    private static boolean containsEditText(View view, int depth, int[] budget) {
        if (view == null || depth > 8 || ++budget[0] > 96) return false;
        if (view instanceof EditText) return true;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (containsEditText(group.getChildAt(i), depth + 1, budget)) return true;
            }
        }
        return false;
    }

    private static boolean isHorizontalRow(List<View> items) {
        if (items.size() < 2) return false;
        int[] pos = new int[2];
        int minTop = Integer.MAX_VALUE, maxBottom = Integer.MIN_VALUE;
        int prevCenter = Integer.MIN_VALUE;
        List<Integer> centers = new ArrayList<>(items.size());
        for (View item : items) {
            location(item, pos);
            minTop = Math.min(minTop, pos[1]);
            maxBottom = Math.max(maxBottom, pos[1] + item.getHeight());
            centers.add(pos[0] + item.getWidth() / 2);
        }
        Collections.sort(centers);
        int spread = 0;
        for (int cx : centers) {
            if (prevCenter != Integer.MIN_VALUE) spread += cx - prevCenter;
            prevCenter = cx;
        }
        return spread > 0 && maxBottom - minTop <= 160;
    }

    private static ViewGroup resolveRow(ViewGroup bar, List<View> dividers) {
        float density = bar.getResources().getDisplayMetrics().density;
        if (density <= 0f) density = 1f;
        ViewGroup nestedRow = null;
        int actionCount = 0;
        for (int i = 0; i < bar.getChildCount(); i++) {
            View child = bar.getChildAt(i);
            if (!child.isShown() || child.getWidth() <= 0 || child.getHeight() <= 0) continue;
            if (isHairlineDivider(child, bar, density)) {
                if (dividers != null) dividers.add(child);
                continue;
            }
            if (child instanceof ViewGroup) {
                List<View> sub = new ArrayList<>();
                collectActionItems((ViewGroup) child, sub, density);
                if (sub.size() >= 2 && isHorizontalRow(sub)) {
                    if (nestedRow == null) {
                        nestedRow = (ViewGroup) child;
                    } else {
                        nestedRow = null;
                        break;
                    }
                }
            }
            if (isActionItem(child, bar, density)) actionCount++;
        }
        if (nestedRow != null && actionCount <= 1) return nestedRow;
        if (dividers != null) {
            for (int i = 0; i < bar.getChildCount(); i++) {
                View child = bar.getChildAt(i);
                if (child.isShown() && isHairlineDivider(child, bar, density) && !dividers.contains(child)) {
                    dividers.add(child);
                }
            }
        }
        return bar;
    }

    private static boolean isHairlineDivider(View child, ViewGroup parent, float density) {
        int maxH = Math.max(2, (int) Math.ceil(2f * density));
        return child.getHeight() > 0 && child.getHeight() <= maxH
                && parent.getWidth() > 0 && child.getWidth() >= parent.getWidth() * 0.5f;
    }

    private static void collectActionItems(ViewGroup row, List<View> out, float density) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (isActionItem(child, row, density)) out.add(child);
        }
    }

    private static boolean isActionItem(View child, ViewGroup row, float density) {
        if (child == null || !child.isShown() || child.getWidth() <= 0 || child.getHeight() <= 0) return false;
        if (isHairlineDivider(child, row, density)) return false;
        if (child.isClickable() || child instanceof ImageView) return true;
        if (child instanceof TextView) {
            CharSequence text = ((TextView) child).getText();
            return text != null && text.length() > 0;
        }
        if (child instanceof ViewGroup) return hasVisibleContent(child, 0);
        return false;
    }

    private static boolean hasVisibleContent(View view, int depth) {
        if (view == null || depth > 5 || !view.isShown()) return false;
        if (view instanceof ImageView && ((ImageView) view).getDrawable() != null) return true;
        if (view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            if (text != null && text.length() > 0) return true;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                if (hasVisibleContent(group.getChildAt(i), depth + 1)) return true;
            }
        }
        return false;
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

    private static void location(View view, int[] out) {
        view.getLocationInWindow(out);
        if (out[0] == 0 && out[1] == 0) view.getLocationOnScreen(out);
    }

    private static final class Config {
        final boolean enabled = FloatingChatFooterFeature.enabled();
        final int side = FloatingChatFooterFeature.sideMarginDp();
        final int gap = FloatingChatFooterFeature.bottomGapDp();
        final int elevation = FloatingChatFooterFeature.elevationDp();
        final int glass = ChatGlassSurface.mode("chat_multiselect");
        final int glassBlur = ChatGlassSurface.blurRadiusDp("chat_multiselect", glass);
    }

    private static final class State implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        final WeakReference<View> barRef;
        ViewTreeObserver observer;
        ButtonsDrawable drawable;
        final FloatingButtonPress.Group press = new FloatingButtonPress.Group();
        final List<View> buttonViews = new ArrayList<>();
        Drawable originalBackground;
        ViewOutlineProvider originalOutline;
        boolean originalClipToOutline, originalClipChildren, originalClipToPadding;
        float originalElevation;
        boolean captured, marginsApplied, applying;
        ViewGroup.MarginLayoutParams barParams;
        int baseLeft, baseRight, baseTop, baseBottom;
        int appliedLeft, appliedRight, appliedTop, appliedBottom;
        ChatTailSpacer tail;
        Window ownedEdgeWindow;
        final List<ClipState> clips = new ArrayList<>();
        final Map<View, Integer> hiddenDividers = new IdentityHashMap<>();
        final Map<View, Drawable> clearedBackgrounds = new IdentityHashMap<>();
        final Map<View, Drawable> clearedReplacements = new IdentityHashMap<>();
        final Map<View, Float[]> liftedOverlays = new IdentityHashMap<>();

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

        void apply() {
            View bar = barRef.get();
            if (bar == null || applying) return;
            if (!config.enabled || !bar.isAttachedToWindow() || !bar.isShown()) {
                release(false, false);
                return;
            }
            if (!(bar instanceof ViewGroup)) return;
            applying = true;
            try {
                ViewGroup barGroup = (ViewGroup) bar;
                float density = bar.getResources().getDisplayMetrics().density;
                if (density <= 0f) density = 1f;

                acquireBottomEdge(bar);

                List<View> dividers = new ArrayList<>();
                ViewGroup row = resolveRow(barGroup, dividers);
                List<View> items = new ArrayList<>();
                collectActionItems(row, items, density);
                if (items.size() < 2) {
                    press.clear();
                    buttonViews.clear();
                    if (drawable != null) {
                        drawable.clearButtons();
                    }
                    return;
                }

                for (View divider : dividers) {
                    if (!hiddenDividers.containsKey(divider)) {
                        hiddenDividers.put(divider, divider.getVisibility());
                    }
                    if (divider.getVisibility() != View.GONE) divider.setVisibility(View.GONE);
                }

                captureBar(barGroup);
                applyMargins(barGroup, density);
                unclipAncestors(barGroup, row);

                if (row != barGroup) clearOpaqueBackground(row);
                for (View item : items) clearOpaqueBackground(item);

                if (bar.getWidth() > 0 && bar.getHeight() > 0) {
                    List<RectF> buttons = new ArrayList<>(items.size());
                    buttonViews.clear();
                    computeButtons(barGroup, row, items, buttons, buttonViews, density);
                    if (!buttons.isEmpty()) {
                        boolean dark = SettingsTheme.isDark(bar.getContext());
                        if (drawable == null) drawable = new ButtonsDrawable(barGroup);
                        Set<View> livePress = new HashSet<>();
                        for (int i = 0; i < buttons.size(); i++) {
                            RectF r = buttons.get(i);
                            View bound = press.bind(barGroup, buttonViews.get(i), r, r.height() / 2f, dark, drawable::invalidateSelf);
                            if (bound != null) livePress.add(bound);
                        }
                        press.prune(livePress);
                        boolean updated = drawable.update(buttons, buttonViews, press, density, dark, config.glass,
                                config.glassBlur, config.elevation);
                        if (bar.getBackground() != drawable) bar.setBackground(drawable);
                        if (bar.getOutlineProvider() != null) bar.setOutlineProvider(null);
                        if (bar.getClipToOutline()) bar.setClipToOutline(false);
                        if (bar.getElevation() != 0f) bar.setElevation(0f);
                        if (barGroup.getClipChildren()) barGroup.setClipChildren(false);
                        if (barGroup.getClipToPadding()) barGroup.setClipToPadding(false);
                        if (updated) bar.invalidate();
                    } else {
                        press.clear();
                    }
                    updateTail(barGroup);
                    liftCoveredOverlays(barGroup, density);
                }
            } catch (Throwable error) {
                log("apply error=" + error.getClass().getSimpleName());
                release(false, false);
            } finally {
                applying = false;
            }
        }

        private void acquireBottomEdge(View bar) {
            Activity activity = ChatToolbarLifecycle.findActivity(bar.getContext());
            Window window = activity == null ? null : activity.getWindow();
            if (window == null) return;
            if (!ChatWindowInsetsCoordinator.isBottomOwned(window)) {
                ownedEdgeWindow = ChatWindowInsetsCoordinator.acquire(activity, ChatWindowInsetsCoordinator.BOTTOM);
            } else if (ownedEdgeWindow == window && ChatWindowInsetsCoordinator.needsBottomReassert(activity)) {
                ChatWindowInsetsCoordinator.reassertBottom(activity);
            }
        }

        private void captureBar(ViewGroup bar) {
            if (captured) return;
            captured = true;
            originalBackground = bar.getBackground();
            originalOutline = bar.getOutlineProvider();
            originalClipToOutline = bar.getClipToOutline();
            originalElevation = bar.getElevation();
            originalClipChildren = bar.getClipChildren();
            originalClipToPadding = bar.getClipToPadding();
        }

        private void clearOpaqueBackground(View view) {
            Drawable bg = view.getBackground();
            if (bg == null || bg == drawable || bg == clearedReplacements.get(view)) return;
            if (bg instanceof ColorDrawable && Color.alpha(((ColorDrawable) bg).getColor()) > 0) {
                clearedBackgrounds.put(view, bg);
                Drawable clear = new ColorDrawable(Color.TRANSPARENT);
                clearedReplacements.put(view, clear);
                view.setBackground(clear);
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
                if (barHeight <= 0) return;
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

        private void unclipAncestors(ViewGroup bar, ViewGroup row) {
            if (row != bar && row != null) ensureUnclipped(row);
            View current = bar.getParent() instanceof View ? (View) bar.getParent() : null;
            for (int depth = 0; depth < 3 && current instanceof ViewGroup; depth++) {
                ViewGroup group = (ViewGroup) current;
                ensureUnclipped(group);
                String name = current.getClass().getName();
                if (LAYOUT.equals(name)) break;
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

        private void updateTail(ViewGroup bar) {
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

        private void liftCoveredOverlays(ViewGroup bar, float density) {
            View scroll = ancestor(bar, SCROLL);
            View layout = ancestor(bar, LAYOUT);
            View root = layout != null ? layout : (scroll != null ? scroll
                    : (bar.getParent() instanceof View ? (View) bar.getParent() : null));
            if (!(root instanceof ViewGroup) || root.getWidth() <= 0 || root.getHeight() <= 0) {
                restoreLiftedOverlays();
                return;
            }
            int[] barAt = new int[2], targetAt = new int[2];
            location(bar, barAt);
            int barTopScreen = barAt[1];
            int desiredBottom = barTopScreen - Math.round(12f * density);
            int hostW = root.getWidth(), hostH = root.getHeight();
            int minH = Math.round(24f * density), maxH = Math.round(68f * density);
            int maxW = Math.round(hostW * 0.65f);
            int overlapTol = Math.round(8f * density);
            View barParent = bar.getParent() instanceof View ? (View) bar.getParent() : null;

            Set<View> candidates = Collections.newSetFromMap(new IdentityHashMap<>());
            ArrayDeque<View> queue = new ArrayDeque<>();
            ArrayDeque<Integer> depths = new ArrayDeque<>();
            queue.add(root);
            depths.add(0);
            int visited = 0;
            while (!queue.isEmpty() && visited < 160) {
                View view = queue.removeFirst();
                int depth = depths.removeFirst();
                visited++;
                if (view == null || view == bar || !view.isShown() || view.getAlpha() <= 0f
                        || view.getWidth() <= 0 || view.getHeight() <= 0) continue;
                String name = view.getClass().getName();
                if (FOOTER.equals(name) || PANEL.equals(name)
                        || "androidx.appcompat.widget.ActionBarContainer".equals(name)
                        || "androidx.appcompat.widget.Toolbar".equals(name)
                        || "com.tencent.mm.ui.tipsbar.ChatTipsBarGroup".equals(name)) continue;
                if (isType(view, "androidx.recyclerview.widget.RecyclerView")
                        || LIST_A.equals(name) || LIST_B.equals(name)) continue;

                if (view instanceof TextView && isSelectToHereText((TextView) view)) {
                    View pill = resolveOverlayContainer(view, root, barParent, density, hostH);
                    if (pill != null && pill != bar) candidates.add(pill);
                } else if (view != root && view != barParent
                        && !LAYOUT.equals(name) && !SCROLL.equals(name) && !LIST_HOST.equals(name)
                        && view.getHeight() >= minH && view.getHeight() <= maxH
                        && view.getWidth() <= maxW
                        && (view.isClickable() || hasVisibleTextChild(view))) {
                    Float[] existing = liftedOverlays.get(view);
                    float curTy = view.getTranslationY();
                    float origTy = existing == null || Math.abs(curTy - existing[1]) > 0.5f ? curTy : existing[0];
                    location(view, targetAt);
                    float nativeBottom = targetAt[1] - curTy + origTy + view.getHeight();
                    if (nativeBottom > barTopScreen - overlapTol) {
                        candidates.add(view);
                    }
                }

                if (depth < 8 && view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) {
                        queue.addLast(group.getChildAt(i));
                        depths.addLast(depth + 1);
                    }
                }
            }

            // Keep outer container if both container and a descendant matched.
            Set<View> matched = Collections.newSetFromMap(new IdentityHashMap<>());
            for (View c : candidates) {
                boolean hasMatchedAncestor = false;
                for (View p = c.getParent() instanceof View ? (View) c.getParent() : null;
                     p != null && p != root;
                     p = p.getParent() instanceof View ? (View) p.getParent() : null) {
                    if (candidates.contains(p)) { hasMatchedAncestor = true; break; }
                }
                if (!hasMatchedAncestor) matched.add(c);
            }

            for (Iterator<Map.Entry<View, Float[]>> it = liftedOverlays.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<View, Float[]> entry = it.next();
                View target = entry.getKey();
                if (!matched.contains(target)) {
                    Float[] st = entry.getValue();
                    if (target != null && Math.abs(target.getTranslationY() - st[1]) <= 0.5f) {
                        target.setTranslationY(st[0]);
                    }
                    it.remove();
                }
            }

            for (View target : matched) {
                float curTy = target.getTranslationY();
                Float[] st = liftedOverlays.get(target);
                if (st == null) {
                    st = new Float[]{curTy, curTy};
                    liftedOverlays.put(target, st);
                } else if (Math.abs(curTy - st[1]) > 0.5f) {
                    st[0] = curTy;
                }
                location(target, targetAt);
                float nativeBottom = targetAt[1] - curTy + st[0] + target.getHeight();
                if (nativeBottom > desiredBottom) {
                    float wantedTy = st[0] + (desiredBottom - nativeBottom);
                    if (Math.abs(curTy - wantedTy) > 0.5f) target.setTranslationY(wantedTy);
                    st[1] = wantedTy;
                    View p = target.getParent() instanceof View ? (View) target.getParent() : null;
                    for (int lvl = 0; lvl < 3 && p instanceof ViewGroup; lvl++) {
                        ensureUnclipped((ViewGroup) p);
                        if (p == root) break;
                        p = p.getParent() instanceof View ? (View) p.getParent() : null;
                    }
                } else if (Math.abs(curTy - st[0]) > 0.5f && Math.abs(curTy - st[1]) <= 0.5f) {
                    target.setTranslationY(st[0]);
                    st[1] = st[0];
                }
            }
        }

        private void restoreLiftedOverlays() {
            for (Map.Entry<View, Float[]> entry : liftedOverlays.entrySet()) {
                View target = entry.getKey();
                Float[] st = entry.getValue();
                if (target != null && st != null && Math.abs(target.getTranslationY() - st[1]) <= 0.5f) {
                    target.setTranslationY(st[0]);
                }
            }
            liftedOverlays.clear();
        }

        private static boolean isSelectToHereText(TextView tv) {
            CharSequence cs = tv.getText();
            if (cs == null) return false;
            String s = cs.toString().trim();
            if (s.isEmpty() || s.length() > 32) return false;
            if (s.contains("选到这里") || s.contains("選到這裡")) return true;
            String lower = s.toLowerCase(Locale.ROOT);
            return lower.contains("select to here") || lower.contains("select up to here");
        }

        private static View resolveOverlayContainer(View label, View root, View barParent, float density, int hostH) {
            int maxHeight = hostH > 0 ? Math.max(Math.round(64f * density), Math.round(hostH * 0.25f))
                    : Math.round(84f * density);
            View best = label;
            for (View cur = label.getParent() instanceof View ? (View) label.getParent() : null;
                 cur != null && cur != root && cur != barParent;
                 cur = cur.getParent() instanceof View ? (View) cur.getParent() : null) {
                String name = cur.getClass().getName();
                if (LAYOUT.equals(name) || SCROLL.equals(name) || LIST_HOST.equals(name)) break;
                if (cur.getHeight() <= 0 || cur.getHeight() >= maxHeight) break;
                best = cur;
                if (cur.isClickable()) break;
            }
            return best;
        }

        private static boolean hasVisibleTextChild(View view) {
            if (!(view instanceof ViewGroup)) return view instanceof TextView;
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child instanceof TextView && child.isShown()) {
                    CharSequence text = ((TextView) child).getText();
                    if (text != null && text.length() > 0) return true;
                }
            }
            return false;
        }

        private static View ancestor(View view, String className) {
            for (View cur = view; cur != null; cur = cur.getParent() instanceof View ? (View) cur.getParent() : null) {
                if (className.equals(cur.getClass().getName())) return cur;
            }
            return null;
        }

        void release(boolean detaching, boolean handoffToFooter) {
            press.clear();
            buttonViews.clear();
            if (drawable != null) drawable.stop();
            View bar = barRef.get();
            if (tail != null) {
                if (!handoffToFooter) tail.release();
                tail = null;
            }
            if (captured && bar != null) {
                if (drawable != null && bar.getBackground() == drawable) bar.setBackground(originalBackground);
                if (bar.getOutlineProvider() == null) {
                    bar.setOutlineProvider(originalOutline);
                    bar.setClipToOutline(originalClipToOutline);
                    bar.setElevation(originalElevation);
                }
                if (bar instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) bar;
                    group.setClipChildren(originalClipChildren);
                    group.setClipToPadding(originalClipToPadding);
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
            restoreLiftedOverlays();

            if (ownedEdgeWindow != null) {
                ChatWindowInsetsCoordinator.release(ownedEdgeWindow, ChatWindowInsetsCoordinator.BOTTOM, detaching);
                ownedEdgeWindow = null;
            }

            drawable = null;
            originalBackground = null;
            originalOutline = null;
            barParams = null;
            captured = false;
            marginsApplied = false;
        }
    }

    private static void computeButtons(ViewGroup bar, ViewGroup row, List<View> items,
                                       List<RectF> out, List<View> outViews, float density) {
        int[] barOrigin = new int[2], itemAt = new int[2];
        location(bar, barOrigin);
        List<ItemBox> boxes = new ArrayList<>(items.size());
        float cySum = 0f;
        for (View item : items) {
            location(item, itemAt);
            FloatingButtonPress.unscale(bar, item, itemAt);
            float left = itemAt[0] - barOrigin[0];
            float top = itemAt[1] - barOrigin[1];
            float right = left + item.getWidth();
            float bottom = top + item.getHeight();
            TextView label = findVisibleLabel(item, 0);
            ImageView icon = label == null ? findVisibleIcon(item, 0) : null;
            float cx = (left + right) / 2f;
            float cy = (top + bottom) / 2f;
            if (icon != null && icon.getWidth() > 0 && icon.getHeight() > 0) {
                int[] iconAt = new int[2];
                location(icon, iconAt);
                FloatingButtonPress.unscale(bar, icon, iconAt);
                float il = iconAt[0] - barOrigin[0] + icon.getPaddingLeft();
                float ir = iconAt[0] - barOrigin[0] + icon.getWidth() - icon.getPaddingRight();
                float it = iconAt[1] - barOrigin[1] + icon.getPaddingTop();
                float ib = iconAt[1] - barOrigin[1] + icon.getHeight() - icon.getPaddingBottom();
                if (ir > il) cx = (il + ir) / 2f;
                if (ib > it) cy = (it + ib) / 2f;
            }
            float contentW = label == null ? 0f : labelWidth(label);
            if (label != null && icon != null && icon.getWidth() > 0) {
                contentW = Math.max(contentW, item.getWidth() - item.getPaddingLeft() - item.getPaddingRight());
            }
            boxes.add(new ItemBox(item, cx, cy, label != null, contentW));
            cySum += cy;
        }
        boxes.sort(Comparator.comparingDouble(b -> b.cx));

        float rowCy = boxes.isEmpty() ? bar.getHeight() / 2f : cySum / boxes.size();
        int rowHeight = Math.max(1, bar.getHeight() - bar.getPaddingTop() - bar.getPaddingBottom());
        int targetH = Math.min(rowHeight, Math.round(48f * density));
        if (rowHeight >= Math.round(36f * density)) {
            targetH = Math.max(targetH, Math.min(rowHeight, Math.round(40f * density)));
        }
        float minGap = 8f * density;
        float barW = bar.getWidth(), barH = bar.getHeight();

        for (int i = 0; i < boxes.size(); i++) {
            ItemBox box = boxes.get(i);
            float maxLeftHalf = box.cx;
            float maxRightHalf = barW - box.cx;
            if (i > 0) maxLeftHalf = Math.min(maxLeftHalf, (box.cx - boxes.get(i - 1).cx - minGap) / 2f);
            if (i + 1 < boxes.size()) maxRightHalf = Math.min(maxRightHalf, (boxes.get(i + 1).cx - box.cx - minGap) / 2f);
            float maxHalf = Math.max(0f, Math.min(maxLeftHalf, maxRightHalf));
            float maxW = maxHalf * 2f;
            if (maxW <= 1f) continue;

            float h = Math.min(targetH, barH);
            float w;
            if (box.hasLabel) {
                float desired = Math.max(h, box.contentWidth + 20f * density);
                w = Math.min(maxW, desired);
            } else {
                w = Math.min(h, maxW);
                h = w;
            }
            if (w <= 1f || h <= 1f) continue;
            float top = Math.max(0f, Math.min(barH - h, rowCy - h / 2f));
            float left = Math.max(0f, Math.min(barW - w, box.cx - w / 2f));
            out.add(new RectF(left, top, left + w, top + h));
            outViews.add(box.view);
        }
    }

    private static ImageView findVisibleIcon(View view, int depth) {
        if (view == null || depth > 5 || !view.isShown()) return null;
        if (view instanceof ImageView && ((ImageView) view).getDrawable() != null) return (ImageView) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                ImageView found = findVisibleIcon(group.getChildAt(i), depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static TextView findVisibleLabel(View view, int depth) {
        if (view == null || depth > 5 || !view.isShown()) return null;
        if (view instanceof TextView) {
            CharSequence text = ((TextView) view).getText();
            if (text != null && text.length() > 0) return (TextView) view;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findVisibleLabel(group.getChildAt(i), depth + 1);
                if (found != null) return found;
            }
        }
        return null;
    }

    private static float labelWidth(TextView text) {
        CharSequence value = text.getText();
        if (value == null || value.length() == 0) return 0f;
        Layout layout = text.getLayout();
        if (layout != null && layout.getLineCount() > 0) {
            float width = 0f;
            for (int i = 0; i < layout.getLineCount(); i++) {
                width = Math.max(width, layout.getLineRight(i) - layout.getLineLeft(i));
            }
            return width + text.getPaddingLeft() + text.getPaddingRight();
        }
        Paint paint = text.getPaint();
        if (paint != null) {
            return paint.measureText(value, 0, value.length())
                    + text.getPaddingLeft() + text.getPaddingRight();
        }
        return text.getWidth();
    }

    private static final class ItemBox {
        final View view;
        final float cx, cy, contentWidth;
        final boolean hasLabel;
        ItemBox(View view, float cx, float cy, boolean hasLabel, float contentWidth) {
            this.view = view;
            this.cx = cx;
            this.cy = cy;
            this.hasLabel = hasLabel;
            this.contentWidth = contentWidth;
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

    static final class ButtonsDrawable extends Drawable {
        private final ChatGlassSurface glass;
        private final List<LiquidGlassDecoration> shadows = new ArrayList<>();
        private final List<RectF> buttons = new ArrayList<>();
        private final List<View> views = new ArrayList<>();
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private FloatingButtonPress.Group press;
        private float density = 1f;
        private boolean dark;
        private int mode = ChatGlassSurface.PLAIN, blur, elevation;
        private long materialRevision = -1;

        ButtonsDrawable(View consumer) {
            this.glass = new ChatGlassSurface(consumer).material("chat_multiselect");
            this.stroke.setStyle(Paint.Style.STROKE);
        }

        boolean update(List<RectF> nextButtons, List<View> nextViews, FloatingButtonPress.Group pressGroup,
                       float density, boolean dark, int mode, int blur, int elevation) {
            this.press = pressGroup;
            this.views.clear();
            if (nextViews != null) this.views.addAll(nextViews);
            boolean same = this.density == density && this.dark == dark && this.mode == mode
                    && this.blur == blur && this.elevation == elevation
                    && buttonsEqual(this.buttons, nextButtons) && materialRevision == GlassMaterialSettings.revision();
            if (same) return false;
            materialRevision = GlassMaterialSettings.revision();
            this.density = density;
            this.dark = dark;
            this.mode = mode;
            this.blur = blur;
            this.elevation = elevation;
            this.buttons.clear();
            this.buttons.addAll(nextButtons);
            invalidateSelf();
            return true;
        }

        void clearButtons() {
            views.clear();
            if (buttons.isEmpty()) return;
            buttons.clear();
            invalidateSelf();
        }

        private static boolean buttonsEqual(List<RectF> a, List<RectF> b) {
            if (a.size() != b.size()) return false;
            for (int i = 0; i < a.size(); i++) {
                RectF ra = a.get(i), rb = b.get(i);
                if (Math.abs(ra.left - rb.left) > 0.5f || Math.abs(ra.top - rb.top) > 0.5f
                        || Math.abs(ra.right - rb.right) > 0.5f || Math.abs(ra.bottom - rb.bottom) > 0.5f) {
                    return false;
                }
            }
            return true;
        }

        @Override public void draw(Canvas canvas) {
            try {
                if (buttons.isEmpty()) return;
                int color = dark ? 0xFF242424 : 0xFFF7F7F7;
                for (int i = 0; i < buttons.size(); i++) {
                    if (shadows.size() == i) shadows.add(new LiquidGlassDecoration());
                    RectF rect = buttons.get(i);
                    float radius = rect.height() / 2f;
                    View view = i < views.size() ? views.get(i) : null;
                    float s = press != null && view != null ? press.scaleFor(view) : 1f;
                    int save = s != 1f ? canvas.save() : Integer.MIN_VALUE;
                    if (save != Integer.MIN_VALUE) canvas.scale(s, s, rect.centerX(), rect.centerY());
                    if (elevation > 0) shadows.get(i).dropShadow(canvas, rect, radius, density, dark);
                    glass.configure(color, radius, density, dark, mode, blur);
                    glass.setBounds((int) Math.floor(rect.left), (int) Math.floor(rect.top),
                            (int) Math.ceil(rect.right), (int) Math.ceil(rect.bottom));
                    glass.draw(canvas);
                    if (dark) {
                        stroke.setStrokeWidth(Math.max(1f, density));
                        stroke.setColor(0x24FFFFFF);
                        canvas.drawRoundRect(rect, radius, radius, stroke);
                    }
                    if (save != Integer.MIN_VALUE) canvas.restoreToCount(save);
                }
            } catch (Throwable error) {
                log("draw error=" + error.getClass().getSimpleName());
            }
        }

        void stop() {
            glass.stop();
            for (LiquidGlassDecoration shadow : shadows) shadow.release();
            shadows.clear();
            buttons.clear();
        }

        @Override public void getOutline(Outline outline) { outline.setEmpty(); }
        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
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
        try { XposedBridge.log("WEX: 多选操作栏: " + message); } catch (Throwable ignored) { }
    }
}
