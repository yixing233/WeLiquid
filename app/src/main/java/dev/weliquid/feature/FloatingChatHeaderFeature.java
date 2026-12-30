package dev.weliquid.feature;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Insets;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.animation.ValueAnimator;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.graphics.drawable.GradientDrawable;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.xposed.XposedHelpers;
import dev.weliquid.WexStore;

/** Floating chat title owned by its ChattingUILayout; ported from WeKit (GPL-3.0-only). */
public final class FloatingChatHeaderFeature {
    private static final int TIPS_PANEL = 0x7f093d1f;
    private static final int TIPS_ROWS = 0x7f095a10;
    private static final int TIPS_REAR = 0x7f096d78;
    private static final int TIPS_BUTTON = 0x7f090bea;
    static final String KEY_ENABLED = "floating_chat_header_enabled";
    static final String KEY_CORNER = "floating_chat_header_corner_radius";
    static final String KEY_SIDE = "floating_chat_header_side_margin";
    static final String KEY_TOP_GAP = "floating_chat_header_top_gap";
    static final String KEY_EXTRA_GAP = "floating_chat_header_extra_gap";
    static final String KEY_ELEVATION = "floating_chat_header_elevation";
    static final String KEY_COMPONENT_GAP = "floating_chat_header_component_gap";
    static final String KEY_STYLE = "floating_chat_header_layout_style";

    private static final String LAYOUT = "com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout";
    private static final String FOOTER = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter";
    private static final String HEADER = "androidx.appcompat.widget.ActionBarContainer";
    private static final String CHAT_ACTIVITY = "com.tencent.mm.ui.chatting.ChattingUI";
    private static final String SCROLL = "com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout";
    private static final String LIST_HOST = "com.tencent.mm.ui.chatting.view.MMChattingListView";
    private static final String LIST_A = "com.tencent.mm.pluginsdk.ui.tools.ScrollControlRecyclerView";
    private static final String LIST_B = "com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView";
    /** Group-chat pinned message / announcement stack, inflated by a ViewStub in the chat content. */
    private static final String TIPS = "com.tencent.mm.ui.tipsbar.ChatTipsBarGroup";
    private static final WeakHashMap<View, WeakReference<State>> STATES = new WeakHashMap<>();
    private static Config config = new Config();
    private static boolean initialized;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final java.util.Set<java.lang.reflect.Method> HOOKS = new java.util.HashSet<>();
    private static final String LAUNCHER_ACTIVITY = "com.tencent.mm.ui.LauncherUI";
    private static WeakReference<Activity> resumed = new WeakReference<>(null);
    private static Discovery discovery;

    private FloatingChatHeaderFeature() { }

    public static synchronized void init(ClassLoader loader) throws Exception {
        if (initialized) return;
        config = new Config();
        Class<?> layout = XposedHelpers.findClass(LAYOUT, loader);
        initialized = true;
        try {
            XposedBridge.hookAllConstructors(layout, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (param.thisObject instanceof View) observe((View) param.thisObject);
                    } catch (Throwable error) { unavailable("ctor", error); }
                }
            });
        } catch (Throwable error) { unavailable("constructor", error); }
        XC_MethodHook changed = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                try {
                    if (!param.hasThrowable() && param.thisObject instanceof View) observeHostDeferred((View) param.thisObject);
                } catch (Throwable error) { unavailable("host-change", error); }
            }
        };
        optionalHook(layout, "onLayout", changed, boolean.class, int.class, int.class, int.class, int.class);
        optionalHook(layout, "onAttachedToWindow", changed);
        // The chat title is set before the floating header first applies; record its uncut
        // text from the start so the title can be re-cut for the floating card's real width.
        try { FloatingHeaderStyle.TitleSource.install(XposedHelpers.findClass("com.tencent.mm.ui.base.NoMeasuredTextView", loader)); }
        catch (Throwable error) { unavailable("title-source", error); }
        hookTipsPadding(loader);
        hookHistoryAnchor(loader);
        hookActivity(Activity.class);
        for (String name : new String[]{LAUNCHER_ACTIVITY, CHAT_ACTIVITY}) {
            try { hookActivity(XposedHelpers.findClass(name, loader)); }
            catch (Throwable error) { unavailable("activity-class", error); }
        }
        try {
            Class<?> footer = XposedHelpers.findClass(FOOTER, loader);
            optionalHook(footer, "onAttachedToWindow", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    try {
                        if (!(param.thisObject instanceof View) || !FOOTER.equals(param.thisObject.getClass().getName())) return;
                        View current = (View) param.thisObject;
                        for (int depth = 0; depth < 24 && current.getParent() instanceof View; depth++) {
                            current = (View) current.getParent();
                            if (LAYOUT.equals(current.getClass().getName())) { observeDeferred(current); return; }
                        }
                    } catch (Throwable error) { unavailable("footer-attach", error); }
                }
            });
        } catch (Throwable error) { unavailable("footer-attach", error); }
        // Optional across host versions; never blocks baseline/lifecycle registration.
        optionalHook(layout, "fitSystemWindows", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable() || !(param.thisObject instanceof View)) return;
                try {
                    View view = (View) param.thisObject;
                    State current = state(view);
                    // WeChat can reapply the status-bar inset as the entry transition ends.
                    // Clear it here while the floating header owns the top edge, before the
                    // layout pass can place the message list at the transient padded position.
                    if (config.enabled && current != null && current.topEdge != null
                            && view.isAttachedToWindow() && view.isShown() && view.getPaddingTop() != 0) {
                        view.setPadding(view.getPaddingLeft(), 0, view.getPaddingRight(), view.getPaddingBottom());
                    }
                    observeHostDeferred(view);
                } catch (Throwable error) { unavailable("host-fit", error); }
            }
        }, Rect.class);
        log("stage=baseline registered enabled=" + config.enabled);
        probeEnable();
    }

    private static void hookTipsPadding(ClassLoader loader) {
        try {
            Class<?> tips = XposedHelpers.findClass(TIPS, loader);
            optionalHook(tips, "setListViewPaddingTop", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    State state = ancestorState(param.thisObject);
                    if (state != null) state.releaseListInset();
                }
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    State state = ancestorState(param.thisObject);
                    if (state != null) {
                        // A native write is new ownership even when its number equals our last write.
                        state.listWrittenTop = Integer.MIN_VALUE;
                        state.listExtra = 0;
                        View layout = state.layoutRef.get();
                        Activity activity = layout == null ? null : ChatToolbarLifecycle.findActivity(layout.getContext());
                        if (config.enabled && layout != null && layout.isAttachedToWindow() && layout.isShown()
                                && state.header != null && state.header.isAttachedToWindow()
                                && activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
                            state.applyListPadding(layout, state.header);
                        }
                    }
                }
            }, int.class);
        } catch (Throwable error) { unavailable("tips-padding", error); }
    }

    private static void hookHistoryAnchor(ClassLoader loader) {
        try {
            Class<?> host = XposedHelpers.findClass(LIST_HOST, loader);
            java.lang.reflect.Method listView = inherited(host, "getListView");
            optionalHook(host, "getPreloadFirstVisitViewTop", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (!config.enabled || param.hasThrowable() || !(param.getResult() instanceof Integer)) return;
                    int top = (Integer) param.getResult();
                    if (top == Integer.MIN_VALUE) return;
                    try {
                        State state = ancestorState(param.thisObject);
                        if (state == null || state.recycler == null || state.listExtra <= 0
                                || !state.recycler.isAttachedToWindow() || !state.recycler.isShown()
                                || state.recycler.getPaddingTop() != state.listWrittenTop
                                || listView.invoke(param.thisObject) != state.recycler) return;
                        // History preload saves child.getTop(), then passes it directly to
                        // scrollToPositionWithOffset(), which adds the list's padding again.
                        // Remove only our inset from this saved anchor; entry and explicit
                        // message navigation use their own offsets and never read this getter.
                        param.setResult(top - state.listExtra);
                    } catch (Throwable error) { unavailable("history-anchor", error); }
                }
            });
        } catch (Throwable error) { unavailable("history-anchor", error); }
    }

    private static State ancestorState(Object group) {
        if (!(group instanceof View) || Looper.myLooper() != Looper.getMainLooper()) return null;
        View view = (View) group;
        for (View current = view; current != null;
                current = current.getParent() instanceof View ? (View) current.getParent() : null) {
            State state = state(current);
            if (state != null && isDescendant(view, current)) return state;
        }
        return null;
    }

    private static void optionalHook(Class<?> type, String name, XC_MethodHook callback, Class<?>... parameters) {
        try {
            java.lang.reflect.Method method = inherited(type, name, parameters);
            if (!HOOKS.contains(method)) { XposedBridge.hookMethod(method, callback); HOOKS.add(method); }
        } catch (Throwable error) { unavailable(name, error); }
    }

    private static void hookActivity(Class<?> type) {
        XC_MethodHook entered = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof Activity) || param.hasThrowable() || !chatActivity((Activity) param.thisObject)) return;
                resumed = new WeakReference<>((Activity) param.thisObject);
                logEntry(param);
                refresh();
            }
        };
        optionalHook(type, "onResume", entered);
        // A notification tap reuses the running task: the chat page can be reached by
        // onNewIntent or onStart alone, with no further onResume for that Activity.
        optionalHook(type, "onNewIntent", entered, Intent.class);
        optionalHook(type, "onStart", entered);
        XC_MethodHook stop = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (resumed.get() == param.thisObject) { resumed.clear(); cancelDiscovery(); }
            }
        };
        optionalHook(type, "onPause", stop); optionalHook(type, "onDestroy", stop);
    }

    private static int entryLogs;

    private static void logEntry(XC_MethodHook.MethodHookParam param) {
        if (entryLogs >= 8) return;
        entryLogs++;
        log("stage=entry trigger=" + param.method.getName() + " host=" + param.thisObject.getClass().getName());
    }

    private static boolean isStandaloneChatActivity(Activity activity) {
        if (activity == null) return false;
        String exact = activity.getClass().getName();
        if (LAUNCHER_ACTIVITY.equals(exact)) return false;
        for (Class<?> type = activity.getClass(); type != null && type != Activity.class; type = type.getSuperclass()) {
            String name = type.getName();
            if (CHAT_ACTIVITY.equals(name) || name.endsWith(".ChattingMainUI")) return true;
        }
        return false;
    }

    private static boolean chatActivity(Activity activity) {
        return activity != null && !activity.isFinishing() && !activity.isDestroyed()
                && (LAUNCHER_ACTIVITY.equals(activity.getClass().getName()) || isStandaloneChatActivity(activity));
    }

    private static void unavailable(String stage, Throwable error) { log("stage=" + stage + " unavailable=" + error.getClass().getSimpleName()); }

    static boolean enabled() { return WexStore.INSTANCE.getBool(KEY_ENABLED, true); }
    static int cornerRadiusDp() { return BubbleSettings.readInt(KEY_CORNER, 24, 0, 32); }
    static int sideMarginDp() { return BubbleSettings.readInt(KEY_SIDE, 12, 0, 32); }
    static int topGapDp() { return BubbleSettings.readInt(KEY_TOP_GAP, 4, 0, 24); }
    static int extraGapDp() { return BubbleSettings.readInt(KEY_EXTRA_GAP, 8, 0, 24); }
    static int elevationDp() { return BubbleSettings.readInt(KEY_ELEVATION, 4, 0, 16); }
    static int componentGapDp() { return BubbleSettings.readInt(KEY_COMPONENT_GAP, 8, 0, 24); }
    static boolean separatedStyle() { return "SEPARATED".equalsIgnoreCase(WexStore.INSTANCE.getString(KEY_STYLE, "SEPARATED")); }

    public static void refresh() {
        MAIN.post(() -> {
            try {
                config = new Config();
                for (WeakReference<State> reference : new ArrayList<>(STATES.values())) {
                    State state = reference.get(); if (state != null) { state.watch(); state.apply(); }
                }
                Activity activity = resumed.get();
                if (!config.enabled || !chatActivity(activity)) { cancelDiscovery(); return; }
                if (discovery == null) { discovery = new Discovery(activity); MAIN.post(discovery); }
            } catch (Throwable error) { unavailable("refresh", error); }
        });
    }

    private static void cancelDiscovery() { if (discovery != null) discovery.cancel(); }

    /** The config store lives on external media, and a notification cold start can read
     *  it before that storage is mounted. Without a bounded re-read the whole chat
     *  decoration stayed off until the user left the page and came back. */
    private static final long[] PROBE_DELAYS = {300L, 700L, 1500L, 3000L, 6000L, 9000L};
    private static boolean probing;

    static void probeEnable() {
        if (probing) return;
        probing = true;
        probe(0);
    }

    private static void probe(final int attempt) {
        if (attempt >= PROBE_DELAYS.length) { probing = false; return; }
        MAIN.postDelayed(new Runnable() {
            @Override public void run() {
                refresh();
                if (enabled()) { probing = false; return; }
                probe(attempt + 1);
            }
        }, PROBE_DELAYS[attempt]);
    }

    private static final class Discovery implements Runnable, View.OnAttachStateChangeListener {
        final WeakReference<Activity> activityRef;
        final WeakReference<View> rootRef;
        int attempts;
        boolean cancelled;
        Discovery(Activity activity) {
            activityRef = new WeakReference<>(activity);
            View root = activity.getWindow() == null ? null : activity.getWindow().getDecorView();
            rootRef = new WeakReference<>(root);
            if (root != null) root.addOnAttachStateChangeListener(this);
        }
        void cancel() {
            cancelled = true; MAIN.removeCallbacks(this);
            View root = rootRef.get(); if (root != null) root.removeOnAttachStateChangeListener(this);
            if (discovery == this) discovery = null;
        }
        @Override public void run() {
            try {
                Activity activity = activityRef.get(); View root = rootRef.get();
                // Never require this Activity to still be the resumed one: a notification
                // launch can move resume to LauncherUI while the chat decor keeps its tree.
                // The decor identity is the real stop condition.
                if (cancelled || !config.enabled || root == null || activity == null
                        || activity.isFinishing() || activity.isDestroyed()
                        || activity.getWindow() == null || activity.getWindow().getDecorView() != root) { cancel(); return; }
                View layout = root.isAttachedToWindow() ? findActiveLayout(root, activity) : null;
                if (layout != null) { observe(layout); log("stage=discover found attempts=" + (attempts + 1)); cancel(); return; }
                // The chat tree can arrive long after the notification transition, so the
                // discoverer only slows down; it must not retire while the decor is alive.
                attempts++;
                MAIN.postDelayed(this, attempts < 8 ? 120L : 500L);
            } catch (Throwable error) { unavailable("discover", error); cancel(); }
        }
        @Override public void onViewAttachedToWindow(View view) {
            if (cancelled) return;
            attempts = 0; MAIN.removeCallbacks(this); MAIN.post(this);
        }
        @Override public void onViewDetachedFromWindow(View view) { cancel(); }
    }

    private static View findActiveLayout(View root, Activity activity) {
        View found = null; ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(root); int admitted = 1;
        while (!queue.isEmpty()) {
            View view = queue.removeFirst();
            if (view.getVisibility() != View.VISIBLE || view.getAlpha() <= 0f) continue;
            String name = view.getClass().getName();
            if (LAYOUT.equals(name)) {
                if (view.isAttachedToWindow() && view.isShown() && ChatToolbarLifecycle.findActivity(view.getContext()) == activity) {
                    if (found != null) return null; found = view;
                }
                continue;
            }
            if (FOOTER.equals(name) || LIST_HOST.equals(name) || LIST_A.equals(name) || LIST_B.equals(name)) continue;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                if (group.getChildCount() > 768 - admitted) return null;
                for (int i = 0; i < group.getChildCount(); i++) { queue.addLast(group.getChildAt(i)); admitted++; }
            }
        }
        return found;
    }

    private static void observeHost(View view) {
        if (LAYOUT.equals(view.getClass().getName())) { observe(view); return; }
        if (!FOOTER.equals(view.getClass().getName())) return;
        for (int depth = 0; depth < 24 && view.getParent() instanceof View; depth++) {
            view = (View) view.getParent();
            if (LAYOUT.equals(view.getClass().getName())) { observe(view); return; }
        }
    }

    private static void observeHostDeferred(View view) {
        if (LAYOUT.equals(view.getClass().getName())) { observeDeferred(view); return; }
        if (!FOOTER.equals(view.getClass().getName())) return;
        for (int depth = 0; depth < 24 && view.getParent() instanceof View; depth++) {
            view = (View) view.getParent();
            if (LAYOUT.equals(view.getClass().getName())) { observeDeferred(view); return; }
        }
    }

    static void observeDeferred(View layout) {
        if (layout == null || !LAYOUT.equals(layout.getClass().getName())) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            WeakReference<View> ref = new WeakReference<>(layout); MAIN.post(() -> observeDeferred(ref.get())); return;
        }
        State state = state(layout);
        if (state == null) {
            state = new State(layout); STATES.put(layout, new WeakReference<>(state));
            layout.addOnAttachStateChangeListener(state);
            log("stage=observe registered attached=" + layout.isAttachedToWindow());
        }
        state.watch(); state.scheduleApply();
    }

    static void observe(View layout) {
        if (layout == null || !LAYOUT.equals(layout.getClass().getName())) return;
        if (Looper.myLooper() != Looper.getMainLooper()) {
            WeakReference<View> ref = new WeakReference<>(layout); MAIN.post(() -> observe(ref.get())); return;
        }
        State state = state(layout);
        if (state == null) {
            state = new State(layout); STATES.put(layout, new WeakReference<>(state));
            layout.addOnAttachStateChangeListener(state);
            log("stage=observe registered attached=" + layout.isAttachedToWindow());
        }
        state.watch(); state.apply();
    }

    private static State state(View layout) {
        WeakReference<State> reference = STATES.get(layout);
        return reference == null ? null : reference.get();
    }

    private static final class Config {
        final boolean enabled = enabled(), separated = separatedStyle();
        final int corner = cornerRadiusDp(), side = sideMarginDp(), top = topGapDp();
        final int extra = extraGapDp(), elevation = elevationDp(), component = componentGapDp();
        final int glass = ChatGlassSurface.mode("chat_header"), glassBlur = ChatGlassSurface.blurRadiusDp("chat_header", glass);
    }

    // MMPullDownView lays out the loading rows above and below the recycler
    // with clipChildren=false. A parked indeterminate ProgressBar otherwise
    // posts another animation invalidation even when no pixel is visible.
    static final class LoadingIndicators {
        private final ArrayList<ProgressBar> paused = new ArrayList<>(2);

        void sync(View list) {
            if (!(list.getParent() instanceof ViewGroup host) || !LIST_HOST.equals(host.getClass().getName())
                    || host.getHeight() <= 0) {
                restore();
                return;
            }
            for (int i = paused.size() - 1; i >= 0; i--) {
                ProgressBar bar = paused.get(i);
                if (!(bar.getParent() instanceof LinearLayout row) || row.getParent() != host
                        || !bar.isShown() || !bar.isIndeterminate() || !outside(host, row, bar)) {
                    paused.remove(i);
                    if (bar.isShown()) bar.onVisibilityAggregated(true);
                }
            }
            // Inspect direct siblings only. Never touch a message's transfer indicator.
            for (int i = 0; i < host.getChildCount(); i++) {
                View sibling = host.getChildAt(i);
                if (sibling == list || !(sibling instanceof LinearLayout row)) continue;
                for (int j = 0; j < row.getChildCount(); j++) {
                    View child = row.getChildAt(j);
                    if (child.getClass() != ProgressBar.class) continue;
                    ProgressBar bar = (ProgressBar) child;
                    if (!bar.isIndeterminate() || !outside(host, row, bar) || !bar.isShown()) continue;
                    boolean held = paused.contains(bar);
                    // Window visibility changes can restart a still parked spinner.
                    if (held && (bar.getIndeterminateDrawable() == null || !bar.getIndeterminateDrawable().isVisible())) continue;
                    if (!held) paused.add(bar);
                    bar.onVisibilityAggregated(false);
                }
            }
        }

        private static boolean outside(ViewGroup host, LinearLayout row, ProgressBar bar) {
            if (bar.getHeight() <= 0 || row.getHeight() <= 0) return false;
            float top = row.getTop() - host.getScrollY() + row.getTranslationY()
                    + bar.getTop() - row.getScrollY() + bar.getTranslationY();
            return top + bar.getHeight() <= 0 || top >= host.getHeight();
        }

        void restore() {
            for (int i = 0; i < paused.size(); i++) {
                ProgressBar bar = paused.get(i);
                if (bar.isShown()) bar.onVisibilityAggregated(true);
            }
            paused.clear();
        }
    }

    private static final class State implements View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        final WeakReference<View> layoutRef;
        ViewTreeObserver observer;
        View header, recycler, contentHost;
        FloatingHeaderStyle.WindowHeaderState windowHeader;
        FloatingHeaderStyle.CardState headerStyle;
        /** Side-button ripples and the integrated title's text limit (FloatingHeaderParts). */
        FloatingHeaderParts.State headerParts;
        FloatingHeaderStyle.SeparatedState separated;
        FloatingHeaderStyle.TopEdgeState topEdge;
        final WeakHashMap<View, FloatingHeaderStyle.CardState> extraStyles = new WeakHashMap<>();
        final WeakHashMap<View, Margin> extraMargins = new WeakHashMap<>();
        final WeakHashMap<View, Chrome> tipsChrome = new WeakHashMap<>();
        final PinnedDeck deck = new PinnedDeck();
        final LoadingIndicators indicators = new LoadingIndicators();
        View tipsFace;
        /** Expand scrims hidden while the feature runs, restored with the panel chrome. */
        final WeakHashMap<View, Scrim> tipsScrims = new WeakHashMap<>();
        boolean tipsRelayout, tipsSkipped;
        View tipsBody;
        int tipsBodyLogs;
        FloatingHeaderStyle.CardState tipsStyle;
        Margin tipsMargin;
        View tips;
        int tipsTick;
        /** The page's ChatFooter, handed to the footer feature as a backstop (see adoptFooter). */
        View footer;
        int footerTick;
        int listExtra;
        int listWrittenTop = Integer.MIN_VALUE;
        String tipsStage;
        int tipsLogs;
        HeaderParent originalHeaderParent;
        Padding originalPadding;
        Margin originalHeaderMargin;
        boolean posted, applyScheduled, stripCaptured, stripChanged, applying, warned;
        Runnable reparentTask;
        final Runnable applyTask = new Runnable() {
            @Override public void run() {
                applyScheduled = false;
                apply();
            }
        };
        String stage;
        Paint strip;
        int stripAlpha;

        State(View layout) { layoutRef = new WeakReference<>(layout); }

        void scheduleApply() {
            if (applyScheduled) return;
            applyScheduled = true;
            MAIN.post(applyTask);
        }

        void cancelApply() {
            applyScheduled = false;
            MAIN.removeCallbacks(applyTask);
        }

        void watch() {
            View layout = layoutRef.get();
            if (!config.enabled || layout == null || !layout.isAttachedToWindow()) { unwatch(); return; }
            ViewTreeObserver next = layout.getViewTreeObserver();
            if (observer == next && next.isAlive()) return;
            unwatch(); if (next.isAlive()) { observer = next; observer.addOnPreDrawListener(this); }
        }

        @Override public boolean onPreDraw() {
            try { apply(); } catch (Throwable error) { unavailable("preDraw", error); }
            // Hiding the expand scrim changes this frame's layout; skip one draw so the full-height
            // group never flashes. Never two in a row, so a host that relights it cannot stall drawing.
            boolean skip = tipsRelayout && !tipsSkipped;
            tipsRelayout = false; tipsSkipped = skip;
            return !skip;
        }

        void apply() {
            View layout = layoutRef.get();
            if (layout == null || applying) return;
            if (!config.enabled) { restore(); return; }
            if (!layout.isAttachedToWindow()) { restore(true); return; }
            if (!layout.isShown()) { restore(false); return; }
            Activity activity = ChatToolbarLifecycle.findActivity(layout.getContext());
            // A ChattingUILayout in the tree already proves the chat context; the host
            // Activity class is not enumerated here because a notification launch may
            // host the same layout in a wrapper we do not know by name.
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            applying = true;
            try {
                View current = header != null && header.isAttachedToWindow() && header.isShown()
                        && originalHeaderParent != null && originalHeaderParent.moved ? header : findHeader(layout, activity);
                if (current == null || current.getWidth() <= 0 || current.getHeight() <= 0) {
                    diagnose("waiting-header"); return;
                }
                if (header != current) { restoreHeader(); header = current; originalHeaderMargin = Margin.of(current); originalHeaderParent = HeaderParent.capture(current); }
                View headerParent = header.getParent() instanceof View ? (View) header.getParent() : null;
                boolean insetSheet = FloatingHeaderStyle.isInsetSheet(headerParent, layout, header);
                // Establish an exact chat title before touching any window/background ownership.
                if (insetSheet) {
                    if (topEdge != null) {
                        FloatingHeaderStyle.restoreTopEdge(topEdge);
                        topEdge = null;
                    }
                } else {
                    topEdge = FloatingHeaderStyle.applyTopEdgeToEdge(layout, activity, topEdge);
                }
                suppressBottomStrip(layout);
                windowHeader = FloatingHeaderStyle.applyWindowHeader(layout, header, activity, windowHeader);
                if (header.getParent() == layout) {
                    scheduleReparent(layout, header);
                    FloatingHeaderStyle.restoreSeparated(separated, true); separated = null;
                    headerStyle = FloatingHeaderStyle.applyCard(header, headerStyle,
                            config.corner, config.elevation, config.glass, config.glassBlur);
                } else if (config.separated) {
                    // WeKit style routing: the integrated card fit owns the header visuals in
                    // INTEGRATED mode only. In SEPARATED mode the decoration owns drawing; a
                    // card fit here would re-fit a full-width white card every frame (white bar).
                    separated = FloatingHeaderStyle.applySeparated(header, separated,
                            config.corner, config.component, config.elevation, layout);
                    if (separated == null) headerStyle = FloatingHeaderStyle.applyCard(header, headerStyle,
                            config.corner, config.elevation, config.glass, config.glassBlur);
                } else {
                    FloatingHeaderStyle.restoreSeparated(separated); separated = null;
                    headerStyle = FloatingHeaderStyle.applyCard(header, headerStyle,
                            config.corner, config.elevation, config.glass, config.glassBlur);
                }
                applyMargins(layout, header);
                // After the style pass: the separated pills and the back translation are final here.
                headerParts = FloatingHeaderParts.apply(header, headerParts, config.separated);
                applyExtras(layout, header);
                applyTips(layout, header);
                applyListPadding(layout, header);
                if (separated != null) separated.trackScroll(recycler);
                if (tips != null && tips.isShown()) deck.trackScroll(recycler, tipsFace);
                adoptFooter(layout);
                diagnose("applied");
            } catch (Throwable error) {
                if (!warned) { warned = true; unavailable("apply", error); }
                restore(true);
            } finally { applying = false; }
        }

        private void diagnose(String next) {
            if (!next.equals(stage)) { stage = next; log("stage=" + next); }
        }

        private void scheduleReparent(View layout, View header) {
            if (posted) return;
            posted = true;
            reparentTask = () -> {
                posted = false; reparentTask = null;
                if (!config.enabled || !layout.isAttachedToWindow() || !layout.isShown() || this.header != header
                        || header.getParent() != layout || !(layout.getParent() instanceof RelativeLayout)) return;
                try {
                    ViewGroup parent = (ViewGroup) header.getParent();
                    RelativeLayout root = (RelativeLayout) layout.getParent();
                    int height = header.getLayoutParams() == null ? ViewGroup.LayoutParams.WRAP_CONTENT : header.getLayoutParams().height;
                    if (originalHeaderParent == null) return;
                    parent.removeView(header); originalHeaderParent.markMoved(root);
                    RelativeLayout.LayoutParams params = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height);
                    params.addRule(RelativeLayout.ALIGN_PARENT_TOP);
                    root.addView(header, params);
                    apply();
                } catch (Throwable error) { unavailable("reparent", error); restore(); }
            };
            MAIN.post(reparentTask);
        }

        private static int headerTopInWindow(View layout, View header, float density) {
            View headerParent = header != null && header.getParent() instanceof View ? (View) header.getParent() : null;
            if (FloatingHeaderStyle.isInsetSheet(headerParent, layout, header)) {
                return FloatingHeaderStyle.sheetTopInWindow(headerParent, layout, header)
                        + Math.round(Math.max(config.top, 8) * density);
            }
            return SystemBarsCoordinator.bars(layout).top + Math.round(config.top * density);
        }

        private void applyMargins(View layout, View header) {
            if (!(header.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
            float density = header.getResources().getDisplayMetrics().density;
            View headerParent = header.getParent() instanceof View ? (View) header.getParent() : null;
            int top = FloatingHeaderStyle.isInsetSheet(headerParent, layout, header)
                    ? Math.round(Math.max(config.top, 8) * density)
                    : SystemBarsCoordinator.bars(layout).top + Math.round(config.top * density);
            int side = Math.round(config.side * density);
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) header.getLayoutParams();
            if (params.leftMargin != side || params.rightMargin != side || params.topMargin != top) {
                params.leftMargin = side; params.rightMargin = side; params.topMargin = top; header.setLayoutParams(params);
            }
        }

        private void applyExtras(View layout, View header) {
            if (!(layout instanceof ViewGroup) || header.getParent() == layout) return;
            View host = contentHost(layout);
            if (host == null) return;
            ViewGroup group = (ViewGroup) layout;
            float density = layout.getResources().getDisplayMetrics().density;
            int gap = Math.round(config.extra * density);
            int side = Math.round(config.side * density);
            int top = Math.max(0, headerTopInWindow(layout, header, density) + header.getHeight() + gap
                    - layoutTopOffset(layout));
            boolean first = true;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child == host || TIPS.equals(child.getClass().getName()) || child.getVisibility() == View.GONE
                        || child.getClass().getName().equals("android.view.ViewStub")) continue;
                FloatingHeaderStyle.CardState previous = extraStyles.get(child);
                FloatingHeaderStyle.CardState styled = FloatingHeaderStyle.applyCard(child, previous, config.corner, config.elevation);
                extraStyles.put(child, styled);
                if (!extraMargins.containsKey(child) && child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    extraMargins.put(child, Margin.of(child));
                }
                if (child.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) child.getLayoutParams();
                    int desiredTop = first ? top : gap;
                    first = false;
                    // setLayoutParams requests another traversal even with the same object.
                    if (params.leftMargin != side || params.rightMargin != side || params.topMargin != desiredTop) {
                        params.leftMargin = side;
                        params.rightMargin = side;
                        params.topMargin = desiredTop;
                        child.setLayoutParams(params);
                    }
                }
            }
        }

        /**
         * Hands this chat's input bar to the floating footer feature, which cannot always find it
         * after a notification entry (its discovery is bounded and tied to the resumed Activity).
         * Same role as the old phone patch's {@code GlassPatch.onFrame}, which ran from this pre-draw.
         * The lookup is cached and redone at most every 8th frame; the hand-off is idempotent.
         */
        private void adoptFooter(View layout) {
            if (footer == null || !footer.isAttachedToWindow() || !isDescendant(footer, layout)) {
                footer = null;
                if (footerTick++ % 8 != 0) return;
                footer = findChatChrome(layout, FOOTER, 256);
                if (footer == null) return;
            }
            FloatingChatFooterFeature.adopt(footer);
        }

        /**
         * Group-chat pinned message / announcement stack ({@code ChatTipsBarGroup}).
         *
         * <p>The host inflates it beside the chat content or inside a wrapping container. Its
         * card therefore starts inside the status bar strip, above the floating title, and would be
         * covered by the glass card. Give it the same side margin, park it directly below the
         * floating title and dress it as a second, independent material card; the host keeps
         * owning its visibility, its data and its fold/expand height.</p>
         *
         * <p>The panel itself paints a background ({@code background_tipsbar}) plus a scrim and a
         * hairline, all of which would hide the material. Their backgrounds are detached while the
         * feature runs and restored on {@link #restoreTips()}.</p>
         */
        private void applyTips(View layout, View header) {
            View host = contentHost(layout);
            if (host == null) { diagnoseTips("NO_CONTENT", layout, null); return; }
            if (tips == null || !tips.isAttachedToWindow() || !isDescendant(tips, layout)) {
                // The stub is inflated lazily by the host, and a re-entered chat inflates a new one.
                if (tips != null) restoreTips();
                if (tipsTick++ % 8 != 0) return;
                tips = findChatChrome(layout, TIPS, 128);
                if (tips == null) { diagnoseTips("MISSING", layout, host); return; }
                tipsMargin = Margin.of(tips);
            }
            float density = layout.getResources().getDisplayMetrics().density;
            int side = Math.round(config.side * density);
            int[] parentOrigin = new int[2];
            int windowTop = windowTopOnScreen(layout);
            View parent = tips.getParent() instanceof View ? (View) tips.getParent() : null;
            if (parent != null) parent.getLocationOnScreen(parentOrigin);
            int top = Math.max(0, windowTop - parentOrigin[1] - (parent == null ? 0 : parent.getPaddingTop())
                    + headerTopInWindow(layout, header, density)
                    + header.getHeight() + Math.round(config.extra * density));
            if (tips.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) tips.getLayoutParams();
                if (params.leftMargin != side || params.rightMargin != side || params.topMargin != top) {
                    params.leftMargin = side; params.rightMargin = side; params.topMargin = top;
                    tips.setLayoutParams(params);
                }
            }
            if (tips.getVisibility() != View.VISIBLE || !tips.isShown()) {
                deck.clear();
                diagnoseTips("HIDDEN", layout, tips); return;
            }
            // Before the card: with the scrim gone the group measures to its real content height.
            suppressTipsScrim();
            detachTipsPanel();
            if (deck.update(tips, density, config.corner, config.glass, config.glassBlur)) {
                if (tipsStyle != null) FloatingHeaderStyle.restore(tipsStyle);
                tipsStyle = null; tipsFace = null;
                diagnoseTips("APPLIED", layout, tips);
                return;
            }
            View face = tips;
            if (tipsFace != face) {
                FloatingHeaderStyle.restore(tipsStyle);
                tipsStyle = null;
                tipsFace = face;
            }
            // Leave the host's expand button above the entry list.
            tipsStyle = FloatingHeaderStyle.applyCard(face, tipsStyle, config.corner,
                    face == tips ? config.elevation : 0, config.glass, config.glassBlur);
            FloatingHeaderStyle.clampCard(tipsStyle, face == tips ? tipsCardHeight() : 0);
            diagnoseTips("APPLIED", layout, tips);
        }

        /**
         * Expanding several pinned messages makes the host show a full-size scrim inside the group
         * (a plain {@code View}, match_parent × match_parent, #80000000; tapping it folds the list).
         * In a wrap_content group that View measures to all the space it is offered, so the group,
         * and the glass card on it, reached the bottom of the screen. A floating card cannot dim
         * the whole chat, so the scrim goes, as in WeKit: GONE (no layout, no hit target), alpha 0
         * and no fill, in case the host relights it mid-animation. Matched by structure only; the
         * obfuscated id differs between WeChat builds.
         */
        private void suppressTipsScrim() {
            if (!(tips instanceof ViewGroup)) return;
            ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(tips); int admitted = 1;
            while (!queue.isEmpty()) {
                View child = queue.removeFirst();
                if (child != tips && isScrim(child)) {
                    if (!tipsScrims.containsKey(child)) tipsScrims.put(child, new Scrim(child));
                    if (child.getVisibility() != View.GONE) { child.setVisibility(View.GONE); tipsRelayout = true; }
                    if (child.getAlpha() != 0f) child.setAlpha(0f);
                    if (child.getBackground() != null) child.setBackground(null);
                    continue;
                }
                if (!(child instanceof ViewGroup)) continue;
                ViewGroup group = (ViewGroup) child;
                if (group.getChildCount() > 64 - admitted) continue;
                for (int i = 0; i < group.getChildCount(); i++) { queue.addLast(group.getChildAt(i)); admitted++; }
            }
        }

        private static boolean isScrim(View view) {
            if (view.getClass() != View.class) return false;
            ViewGroup.LayoutParams params = view.getLayoutParams();
            return params != null && params.width == ViewGroup.LayoutParams.MATCH_PARENT
                    && params.height == ViewGroup.LayoutParams.MATCH_PARENT;
        }

        /**
         * Height of the visible card: the bottom of the card body (the group's only
         * {@code RelativeLayout}, WeKit's "hyi") inside the group. Everything below it — the
         * collapse placeholder, a scrim the host has just relit — is not card. 0 when the body is
         * missing or not laid out yet, which leaves the card at the group's own height.
         */
        private int tipsCardHeight() {
            if (tipsBody == null || !isDescendant(tipsBody, tips)) {
                tipsBody = null;
                ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(tips); int admitted = 1;
                while (!queue.isEmpty() && tipsBody == null) {
                    View child = queue.removeFirst();
                    if (child != tips && child instanceof RelativeLayout) { tipsBody = child; break; }
                    if (!(child instanceof ViewGroup)) continue;
                    ViewGroup group = (ViewGroup) child;
                    if (group.getChildCount() > 64 - admitted) continue;
                    for (int i = 0; i < group.getChildCount(); i++) { queue.addLast(group.getChildAt(i)); admitted++; }
                }
                if (tipsBody == null && tipsBodyLogs++ < 2) log("stage=tips reason=NO_CARD_BODY");
            }
            if (tipsBody == null || tipsBody.getHeight() <= 0) return 0;
            int bottom = tipsBody.getHeight();
            for (View current = tipsBody; current != null && current != tips;
                    current = current.getParent() instanceof View ? (View) current.getParent() : null) {
                bottom += current.getTop();
            }
            return bottom;
        }

        /**
         * The card, the scrim and the hairline inside the tip group are host chrome; the material
         * replaces them. The host repaints the panel background on every fold/expand, so this runs
         * per frame. The first background seen for each child is kept for restore.
         *
         * <p>Each pinned entry ({@code ChatTipsBar}) also carries WeChat's own rounded white card,
         * which sat inside the glass as a second, opaque card. The old phone patch
         * ({@code GlassPatch.onCardApplied}) cleared those; here every container within
         * {@link #TIPS_CARD_DEPTH} levels loses its fill too, recorded for restore like the panel
         * chrome. Leaf views keep theirs: an icon or close button may draw itself as a
         * background. Our own glass is never touched.</p>
         */
        private void detachTipsPanel() {
            if (!(tips instanceof ViewGroup)) return;
            ArrayDeque<View> queue = new ArrayDeque<>(); ArrayDeque<Integer> depths = new ArrayDeque<>();
            queue.add(tips); depths.add(0); int admitted = 1;
            while (!queue.isEmpty()) {
                View child = queue.removeFirst(); int depth = depths.removeFirst();
                int id = child.getId();
                // WeChat 8.0.76 chrome lives inside a wrapping FrameLayout, not on the group.
                boolean chrome = id == TIPS_PANEL || id == 0x7f096d83 || id == 0x7f096d7c;
                boolean card = depth > 0 && child != tipsFace && child instanceof ViewGroup && !(child.getBackground() instanceof ChatGlassSurface);
                if ((chrome || card || id == TIPS_REAR) && child.getBackground() != null
                        && !(child.getBackground() instanceof ChatGlassSurface)) {
                    if (!tipsChrome.containsKey(child)) tipsChrome.put(child, new Chrome(child));
                    child.setBackground(null);
                }
                if (!(child instanceof ViewGroup) || depth >= TIPS_CARD_DEPTH) continue;
                ViewGroup group = (ViewGroup) child;
                if (group.getChildCount() > 64 - admitted) continue;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i)); depths.addLast(depth + 1); admitted++;
                }
            }
        }

        /** Group → wrapper → panel → entry list → entry card: the same reach as the old patch. */
        private static final int TIPS_CARD_DEPTH = 4;

        private void diagnoseTips(String reason, View layout, View view) {
            String next = reason + " parent=" + (view != null && view.getParent() instanceof View
                    ? view.getParent().getClass().getName() : "none");
            if (next.equals(tipsStage) || tipsLogs >= 12) return;
            tipsStage = next; tipsLogs++;
            int[] origin = new int[2]; if (view != null) view.getLocationOnScreen(origin);
            int margin = view != null && view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams
                    ? ((ViewGroup.MarginLayoutParams) view.getLayoutParams()).topMargin : 0;
            log("stage=tips reason=" + next + " xy=" + origin[0] + "," + origin[1]
                    + " height=" + (view == null ? 0 : view.getHeight()) + " topMargin=" + margin);
            if ("MISSING".equals(reason) || "NO_CONTENT".equals(reason)) {
                for (View root : new View[]{layout, view}) {
                    if (!(root instanceof ViewGroup)) continue;
                    ViewGroup group = (ViewGroup) root;
                    for (int i = 0; i < Math.min(6, group.getChildCount()); i++) {
                        View child = group.getChildAt(i);
                        log("stage=tips-child class=" + child.getClass().getName() + " id=" + child.getId()
                                + " visibility=" + child.getVisibility() + " size=" + child.getWidth() + "x" + child.getHeight());
                    }
                }
            }
        }

        /**
         * Keeps the host's own list padding and only adds our own inset on top of it.
         *
         * <p>{@code ChatTipsBarGroup} manages the message list padding through
         * {@code setListViewPaddingTop()} with a baseline stored in {@code View.setTag(0)}, so any
         * whole-value write here fights the host. Strip our previous inset only while the current
         * value still matches our last write; a different value belongs to the host.
         * The scoped native tips writer hook releases our inset before it reads its baseline.</p>
         */
        private void applyListPadding(View layout, View header) {
            View current = findRecycler(layout);
            if (current == null) { indicators.restore(); return; }
            if (recycler != current || originalPadding == null) {
                restoreRecycler();
                recycler = current; originalPadding = Padding.of(current); listExtra = 0;
                listWrittenTop = Integer.MIN_VALUE;
            }
            indicators.sync(current);
            float density = layout.getResources().getDisplayMetrics().density;
            // While the tip card is up it sits one gap below the title card, so the list must clear
            // that gap too; with no tip card the title is the last row and the gap would be slack.
            boolean card = tips != null && tips.getVisibility() == View.VISIBLE && tips.isShown();
            int inset = Math.max(0, headerTopInWindow(layout, header, density) + header.getHeight()
                    + (card ? Math.round(config.extra * density) : 0) - layoutTopOffset(layout));
            int host = current.getPaddingTop();
            if (host == listWrittenTop) host -= listExtra;
            int top = host + inset;
            listExtra = inset;
            listWrittenTop = top;
            if (current.getPaddingTop() != top) {
                current.setPadding(current.getPaddingLeft(), top, current.getPaddingRight(), current.getPaddingBottom());
                if (current instanceof ViewGroup) ((ViewGroup) current).setClipToPadding(false);
            }
        }

        private View contentHost(View layout) {
            if (contentHost != null && contentHost.isAttachedToWindow()) return contentHost;
            if (!(layout instanceof ViewGroup)) return null;
            ViewGroup group = (ViewGroup) layout;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (containsClass(child, SCROLL, 384)) { contentHost = child; return child; }
            }
            return null;
        }

        private void suppressBottomStrip(View layout) {
            if (!stripCaptured) {
                for (Field field : layout.getClass().getDeclaredFields()) {
                    if (!Modifier.isStatic(field.getModifiers()) && field.getType() == Paint.class) {
                        try { field.setAccessible(true); strip = (Paint) field.get(layout); }
                        catch (IllegalAccessException ignored) { }
                        break;
                    }
                }
                stripCaptured = true;
                if (strip != null) stripAlpha = strip.getAlpha();
            }
            if (strip != null && strip.getAlpha() != 0) { strip.setAlpha(0); stripChanged = true; layout.invalidate(); }
        }

        void restore() { restore(false); }
        void restore(boolean detaching) {
            cancelApply();
            if (reparentTask != null) MAIN.removeCallbacks(reparentTask);
            reparentTask = null; posted = false;
            try {
                if (detaching) { restoreHeader(true); restoreTips(); restoreRecycler(); }
                else { restoreHeader(); restoreTips(); restoreRecycler(); }
                for (FloatingHeaderStyle.CardState state : extraStyles.values()) FloatingHeaderStyle.restore(state);
                for (Map.Entry<View, Margin> entry : extraMargins.entrySet()) entry.getValue().restore(entry.getKey());
                extraStyles.clear(); extraMargins.clear();
                FloatingHeaderStyle.restoreTopEdge(topEdge, detaching); topEdge = null;
                View layout = layoutRef.get(); if (layout != null && stripChanged && strip != null && strip.getAlpha() == 0) { strip.setAlpha(stripAlpha); layout.invalidate(); }
            } catch (Throwable error) { unavailable("restore", error); }
        }
        void restoreHeader() { restoreHeader(false); }
        void restoreHeader(boolean detaching) {
            FloatingHeaderParts.restore(headerParts); headerParts = null;
            FloatingHeaderStyle.restoreSeparated(separated, detaching); separated = null;
            FloatingHeaderStyle.restoreWindowHeader(windowHeader, detaching); windowHeader = null;
            FloatingHeaderStyle.restore(headerStyle); headerStyle = null;
            if (header != null && originalHeaderMargin != null) originalHeaderMargin.restore(header);
            if (header != null && originalHeaderParent != null) {
                if (detaching && originalHeaderParent.moved) {
                    final View detachedHeader = header;
                    final HeaderParent parentRestore = originalHeaderParent;
                    MAIN.post(() -> {
                        try {
                            if (State.this.header != detachedHeader) parentRestore.restore(detachedHeader);
                        } catch (Throwable ignored) { }
                    });
                } else {
                    originalHeaderParent.restore(header);
                }
            }
            header = null; originalHeaderMargin = null; originalHeaderParent = null;
        }
        void restoreRecycler() {
            indicators.restore();
            if (recycler != null && originalPadding != null) {
                releaseListInset();
                if (recycler instanceof ViewGroup) ((ViewGroup) recycler).setClipToPadding(originalPadding.clip);
            }
            recycler = null; originalPadding = null; listExtra = 0; listWrittenTop = Integer.MIN_VALUE;
        }
        void releaseListInset() {
            if (recycler != null && recycler.getPaddingTop() == listWrittenTop) {
                recycler.setPadding(recycler.getPaddingLeft(), recycler.getPaddingTop() - listExtra,
                        recycler.getPaddingRight(), recycler.getPaddingBottom());
            }
            listExtra = 0; listWrittenTop = Integer.MIN_VALUE;
        }
        void restoreTips() {
            deck.clear();
            FloatingHeaderStyle.clampCard(tipsStyle, 0);
            FloatingHeaderStyle.restore(tipsStyle); tipsStyle = null; tipsFace = null;
            for (Chrome chrome : tipsChrome.values()) chrome.restore();
            tipsChrome.clear();
            for (Scrim scrim : tipsScrims.values()) scrim.restore();
            tipsScrims.clear(); tipsBody = null; tipsRelayout = false;
            if (tips != null && tipsMargin != null) tipsMargin.restore(tips);
            tips = null; tipsMargin = null; tipsTick = 0;
        }
        void unwatch() { if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this); observer = null; }
        @Override public void onViewAttachedToWindow(View view) {
            try { watch(); scheduleApply(); } catch (Throwable error) { unavailable("attach", error); }
        }
        @Override public void onViewDetachedFromWindow(View view) {
            try {
                cancelApply();
                unwatch(); restore(true); contentHost = null;
                if (discovery != null && discovery.activityRef.get() == ChatToolbarLifecycle.findActivity(view.getContext())) cancelDiscovery();
            } catch (Throwable error) {
                unavailable("detach", error);
            }
            // The view still owns this listener; retain the weak entry for idempotent reattach.
        }
    }

    private static View findHeader(View layout, Activity activity) {
        // Notification-entry chats reach the header from outside the feature's own island.
        return ChatEntrySupport.headerFallback(layout, activity, findHeaderOriginal(layout, activity));
    }

    private static View findHeaderOriginal(View layout, Activity activity) {
        HeaderSearch local = titleSearch(layout, activity, 512);
        if (!local.complete || local.titles > 1) return null;
        if (local.title != null) return local.title;
        if (isStandalone(activity, layout)) {
            HeaderSearch all = titleSearch(activity.getWindow().getDecorView(), activity, 768);
            return all.complete && all.titles == 1 && all.layouts == 1 ? all.title : null;
        }
        // Embedded Launcher chat: only its immediate RelativeLayout island. Never
        // climb to decor/content and accidentally take the home ActionBarContainer.
        if (LAUNCHER_ACTIVITY.equals(activity.getClass().getName()) && layout.getParent() instanceof RelativeLayout) {
            View root = (View) layout.getParent();
            if (root == activity.getWindow().getDecorView() || root == activity.findViewById(android.R.id.content)) return null;
            HeaderSearch siblings = titleSearch(root, activity, 384);
            return siblings.complete && siblings.titles == 1 && siblings.layouts == 1 ? siblings.title : null;
        }
        return null;
    }

    private static final class HeaderSearch {
        View title; int titles, layouts; boolean complete = true;
    }

    private static HeaderSearch titleSearch(View root, Activity activity, int limit) {
        HeaderSearch result = new HeaderSearch();
        ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(root); int admitted = 1;
        while (!queue.isEmpty()) {
            View view = queue.removeFirst();
            if (view.getVisibility() != View.VISIBLE || view.getAlpha() <= 0f) continue;
            String name = view.getClass().getName();
            if (LAYOUT.equals(name)) result.layouts++;
            if (HEADER.equals(name)) {
                if (ChatToolbarLifecycle.findActivity(view.getContext()) != activity) { result.complete = false; return result; }
                result.titles++; result.title = view; continue;
            }
            if (FOOTER.equals(name) || LIST_HOST.equals(name) || LIST_A.equals(name) || LIST_B.equals(name)) continue;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                if (group.getChildCount() > limit - admitted) { result.complete = false; return result; }
                for (int i = 0; i < group.getChildCount(); i++) { queue.addLast(group.getChildAt(i)); admitted++; }
            }
        }
        return result;
    }

    private static boolean isStandalone(Activity activity, View layout) {
        if (!isStandaloneChatActivity(activity)) return false;
        View content = activity.findViewById(android.R.id.content);
        return content != null && isDescendant(layout, content);
    }

    private static View findRecycler(View root) {
        View host = findUnique(root, LIST_HOST, 768);
        if (host == null) return null;
        View a = findUnique(host, LIST_A, 512), b = findUnique(host, LIST_B, 512);
        if (a != null && b != null && a != b) return null;
        if (a != null) return a;
        if (b != null) return b;
        try {
            Class<?> recycler = Class.forName("androidx.recyclerview.widget.RecyclerView", false, host.getClass().getClassLoader());
            return findUniqueInstance(host, recycler, 512);
        } catch (ClassNotFoundException ignored) { return null; }
    }

    private static View findUnique(View root, String className, int limit) {
        View found = null; ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < limit; visited++) {
            View view = queue.removeFirst();
            String name = view.getClass().getName();
            if (className.equals(name)) { if (found != null && found != view) return null; found = view; }
            // The list and scroll hosts are outside message rows. Still check sibling lists.
            if (LIST_A.equals(name) || LIST_B.equals(name)) continue;
            if (view instanceof ViewGroup) { ViewGroup group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i)); }
        }
        return found;
    }

    private static View findUniqueInstance(View root, Class<?> type, int limit) {
        View found = null; ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < limit; visited++) {
            View view = queue.removeFirst();
            if (type.isInstance(view)) { if (found != null && found != view) return null; found = view; continue; }
            if (view instanceof ViewGroup) { ViewGroup group = (ViewGroup) view; for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i)); }
        }
        return found;
    }

    private static boolean containsClass(View root, String name, int limit) { return findUnique(root, name, limit) != null; }
    private static View findChatChrome(View root, String className, int limit) {
        View found = null; ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(root); int admitted = 1;
        while (!queue.isEmpty()) {
            View view = queue.removeFirst(); String name = view.getClass().getName();
            if (className.equals(name)) { if (found != null && found != view) return null; found = view; continue; }
            if (FOOTER.equals(name) || HEADER.equals(name) || LIST_HOST.equals(name)
                    || LIST_A.equals(name) || LIST_B.equals(name)) continue;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                if (group.getChildCount() > limit - admitted) continue;
                for (int i = 0; i < group.getChildCount(); i++) { queue.addLast(group.getChildAt(i)); admitted++; }
            }
        }
        return found;
    }
    private static int windowTopOnScreen(View view) {
        View root = view.getRootView();
        int[] at = new int[2];
        if (root != null) root.getLocationOnScreen(at);
        return at[1];
    }
    private static int layoutTopOffset(View layout) {
        int[] origin = new int[2];
        layout.getLocationOnScreen(origin);
        return Math.max(0, origin[1] - windowTopOnScreen(layout));
    }
    private static boolean isDescendant(View child, View ancestor) { for (View current = child; current != null; current = current.getParent() instanceof View ? (View) current.getParent() : null) if (current == ancestor) return true; return false; }
    private static java.lang.reflect.Method inherited(Class<?> type, String name, Class<?>... parameters) throws NoSuchMethodException { for (Class<?> current = type; current != null; current = current.getSuperclass()) try { java.lang.reflect.Method method = current.getDeclaredMethod(name, parameters); method.setAccessible(true); return method; } catch (NoSuchMethodException ignored) { } throw new NoSuchMethodException(name); }

    private static final class HeaderParent {
        final WeakReference<ViewGroup> parent; final int index; final ViewGroup.LayoutParams params;
        WeakReference<ViewGroup> movedTo;
        boolean moved;
        HeaderParent(ViewGroup parent, int index, ViewGroup.LayoutParams params) { this.parent=new WeakReference<>(parent);this.index=index;this.params=params; }
        static HeaderParent capture(View view) { if (!(view.getParent() instanceof ViewGroup)) return null; ViewGroup parent=(ViewGroup)view.getParent(); return new HeaderParent(parent,parent.indexOfChild(view),copyParams(view.getLayoutParams())); }
        void markMoved(ViewGroup destination) { moved = true; movedTo = new WeakReference<>(destination); }
        void restore(View view) {
            if (!moved || view == null) return;
            ViewGroup target = parent.get();
            ViewGroup current = movedTo == null ? null : movedTo.get();
            moved = false; movedTo = null;
            if (target == null || view.getParent() == target) return;
            if (current != null && view.getParent() != current) return;
            if (target.indexOfChild(view) >= 0) return;
            try {
                if (view.getParent() instanceof ViewGroup) ((ViewGroup) view.getParent()).removeView(view);
                target.addView(view, Math.min(Math.max(0, index), target.getChildCount()), params);
            } catch (Throwable ignored) { }
        }
    }
    private static ViewGroup.LayoutParams copyParams(ViewGroup.LayoutParams source){if(source==null)return null;if(source instanceof RelativeLayout.LayoutParams)return new RelativeLayout.LayoutParams((RelativeLayout.LayoutParams)source);if(source instanceof ViewGroup.MarginLayoutParams)return new ViewGroup.MarginLayoutParams((ViewGroup.MarginLayoutParams)source);return new ViewGroup.LayoutParams(source);}
    private static final class Padding { final int left, top, right, bottom; final boolean clip; Padding(int l, int t, int r, int b, boolean clip) { left=l;top=t;right=r;bottom=b;this.clip=clip; } static Padding of(View v){return new Padding(v.getPaddingLeft(),v.getPaddingTop(),v.getPaddingRight(),v.getPaddingBottom(),!(v instanceof ViewGroup)||((ViewGroup)v).getClipToPadding());} void restore(View v){v.setPadding(left,top,right,bottom);if(v instanceof ViewGroup)((ViewGroup)v).setClipToPadding(clip);} }
    private static final class Margin { final int left, top, right, bottom; Margin(int l,int t,int r,int b){left=l;top=t;right=r;bottom=b;} static Margin of(View v){if(!(v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams))return null;ViewGroup.MarginLayoutParams p=(ViewGroup.MarginLayoutParams)v.getLayoutParams();return new Margin(p.leftMargin,p.topMargin,p.rightMargin,p.bottomMargin);} void restore(View v){if(v.getLayoutParams() instanceof ViewGroup.MarginLayoutParams){ViewGroup.MarginLayoutParams p=(ViewGroup.MarginLayoutParams)v.getLayoutParams();p.setMargins(left,top,right,bottom);v.setLayoutParams(p);}} }
    /** Host chrome we detach while the tip card carries the material; only the fill is kept. */
    /** Native rows retain ordering, hit testing and scrolling. Insets affect only the glass. */
    private static final class PinnedDeck {
        final ArrayList<Sheet> sheets = new ArrayList<>();
        private ChatGlassSurface source;
        private final Runnable invalidateCards = this::redraw;
        private WeakReference<View> firstRow = new WeakReference<>(null);
        private int rowCount;
        private float firstY;

        private void redraw() {
            for (int i = 0; i < sheets.size(); i++) {
                View v = sheets.get(i).view;
                if (v.isShown()) v.invalidate();
            }
        }

        // A RecyclerView moves rows without changing its own scrollY. Watch
        // the leading row rather than traversing the message tree in draw().
        void trackScroll(View recycler, View single) {
            int count = recycler instanceof ViewGroup ? ((ViewGroup) recycler).getChildCount() : 0;
            View first = count > 0 ? ((ViewGroup) recycler).getChildAt(0) : null;
            float y = first == null ? 0 : first.getTop() + first.getTranslationY();
            if (firstRow.get() == first && count == rowCount && firstY == y) return;
            if (firstRow.get() != first) firstRow = new WeakReference<>(first);
            firstY = y;
            rowCount = count;
            if (source != null) source.refresh();
            else if (single != null && single.getBackground() instanceof ChatGlassSurface)
                ((ChatGlassSurface) single.getBackground()).refresh();
        }
        ViewGroup list;
        ValueAnimator motion;
        boolean expanded;
        int generation;
        FrameLayout foldButton;
        TextView foldLabel;
        int originalWidth, originalHeight;
        boolean labelDark;

        boolean update(View tips, float density, int corner, int mode, int blur) {
            View panel = tips.findViewById(TIPS_PANEL);
            View rows = tips.findViewById(TIPS_ROWS);
            View rear = tips.findViewById(TIPS_REAR);
            if (!(panel instanceof RelativeLayout) || !(rows instanceof ViewGroup)
                    || rows.getParent() != panel || rear == null || rear.getParent() != panel) {
                clear(); return false;
            }
            ViewGroup entries = (ViewGroup) rows;
            int count = entries.getChildCount();
            boolean open = count > 1;
            if (count == 0 || entries.getHeight() <= 0 || (!open && (!rear.isShown()
                    || rear.getHeight() <= 0 || panel.getHeight() <= entries.getBottom()))) {
                clear(); return false;
            }
            boolean animate = list == entries && expanded != open;
            if (list != entries) clear();
            list = entries; expanded = open; generation++;
            if (source == null) source = new ChatGlassSurface(tips).material("chat_header");
            source.pinnedStack(Math.max(6, blur) * density, invalidateCards);
            if (open) {
                View button = panel.findViewById(TIPS_BUTTON);
                if (button instanceof FrameLayout && button.getParent() == panel) styleFold((FrameLayout)button, density);
            } else {
                restoreFold();
                Sheet back = sheet(panel, tips);
                back.index = -1;
                int inset = Math.max(Math.round(12f * density), rear.getLeft());
                int reveal = Math.min(Math.round(8f * density), panel.getHeight() - entries.getBottom());
                back.configure(density, corner, ChatGlassSurface.FROSTED, Math.max(12, blur));
                back.glass.cardInsets(inset, entries.getTop() + Math.round(6f * density), inset,
                        panel.getHeight() - entries.getBottom() - reveal);
            }
            int halfGap = open ? Math.round(3f * density) : 0;
            for (int i = 0; i < count; i++) {
                Sheet card = sheet(entries.getChildAt(i), tips);
                card.index = i;
                card.configure(density, corner, Math.max(ChatGlassSurface.FROSTED, mode), Math.max(6, blur));
                card.glass.minimumOpacity(open ? 62 : 0);
                card.glass.cardInsets(0, i == 0 ? 0 : halfGap, 0, i == count - 1 ? 0 : halfGap);
            }
            for (int i = sheets.size()-1; i >= 0; i--)
                if (sheets.get(i).seen != generation) sheets.remove(i).restore();
            if (animate) startMotion(density);
            return true;
        }

        private void styleFold(FrameLayout button, float density) {
            ViewGroup.LayoutParams params = button.getLayoutParams();
            if (params == null) return;
            boolean dark = SettingsTheme.isDark(button.getContext());
            if (button != foldButton) {
                restoreFold();
                foldButton = button;
                originalWidth = params.width;
                originalHeight = params.height;
                foldLabel = new TextView(button.getContext());
                foldLabel.setText("收起置顶");
                foldLabel.setGravity(android.view.Gravity.CENTER);
                foldLabel.setSingleLine(true);
                foldLabel.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
                button.addView(foldLabel, new FrameLayout.LayoutParams(-1,-1));
                labelDark = !dark;
            }
            int width = Math.round(100 * density), height = Math.round(44 * density);
            if (params.width != width || params.height != height) {
                params.width = width; params.height = height;
                button.setLayoutParams(params);
            }
            if (labelDark != dark) {
                GradientDrawable pill = new GradientDrawable();
                pill.setCornerRadius(22 * density);
                pill.setColor(dark ? 0xff454b55 : 0xffdce2e9);
                foldLabel.setBackground(pill);
                foldLabel.setTextColor(dark ? 0xfff4f6fa : 0xff263241);
                labelDark = dark;
            }
        }

        private void restoreFold() {
            if (foldButton == null) return;
            foldButton.removeView(foldLabel);
            ViewGroup.LayoutParams params = foldButton.getLayoutParams();
            if (params != null) {
                params.width = originalWidth; params.height = originalHeight;
                foldButton.setLayoutParams(params);
            }
            foldButton = null; foldLabel = null;
        }

        private Sheet sheet(View view, View anchor) {
            for (Sheet s : sheets) if (s.view == view) { s.seen = generation; return s; }
            Sheet s = new Sheet(view, anchor);
            s.glass.pinnedSource(source);
            s.seen = generation; sheets.add(s); return s;
        }

        private void startMotion(float density) {
            if (motion != null) motion.cancel();
            if (!ValueAnimator.areAnimatorsEnabled()) { position(1f, density); return; }
            motion = ValueAnimator.ofFloat(0f, 1f);
            motion.setDuration(expanded ? 240L : 180L);
            motion.setInterpolator(t -> t);
            motion.addUpdateListener(a -> position((Float)a.getAnimatedValue(), density));
            motion.start();
        }

        private void position(float t, float density) {
            for (Sheet s : sheets) {
                if (s.index < 0) continue;
                float delay = expanded ? Math.min(.32f, s.index * .09f) : 0f;
                float remaining = 1f - Math.max(0f, (t - delay) / (1f - delay));
                float distance = expanded ? -Math.min(24f, 6f + s.index * 8f) : 5f;
                s.move(distance * density * remaining * remaining * remaining);
            }
        }

        void clear() {
            restoreFold();
            if (motion != null) { motion.cancel(); motion = null; }
            for (Sheet s : sheets) s.restore();
            sheets.clear(); list = null;
            if (source != null) { source.stop(); source = null; }
        }

        private static final class Sheet {
            final View view;
            final ChatGlassSurface glass;
            Drawable original;
            int seen, index;
            float offset;
            Sheet(View v, View anchor) {
                view = v; glass = new ChatGlassSurface(v, anchor).material("chat_header");
            }
            void configure(float density, int corner, int mode, int blur) {
                boolean dark = SettingsTheme.isDark(view.getContext());
                glass.configure(dark ? 0xff292c31 : 0xfff3f5f8, Math.max(8, corner) * density,
                        density, dark, mode, blur);
                if (view.getBackground() != glass) { original = view.getBackground(); view.setBackground(glass); }
            }
            void move(float next) {
                if (next == offset) return;
                view.setTranslationY(view.getTranslationY() - offset + next);
                offset = next;
                view.invalidate();
            }
            void releaseBackground() {
                if (view.getBackground() == glass) view.setBackground(original);
                glass.stop();
            }
            void restore() {
                if (offset != 0f) move(0f);
                releaseBackground();
            }
        }
    }

    private static final class Chrome { final View view; final Drawable background; Chrome(View view){this.view=view;this.background=view.getBackground();} void restore(){if(view.getBackground()==null)view.setBackground(background);} }
    private static final class Scrim {
        final View view; final Drawable background; final float alpha;
        Scrim(View view) { this.view = view; background = view.getBackground(); alpha = view.getAlpha(); }
        /**
         * Visibility stays GONE: the host may have folded the list meanwhile, and a scrim forced
         * back to VISIBLE would then dim the chat. The host sets it visible itself on the next expand.
         */
        void restore() {
            if (view.getBackground() == null) view.setBackground(background);
            view.setAlpha(alpha);
        }
    }
    private static void log(String message) { XposedBridge.log("WEX: 悬浮顶栏: " + message); }
}
