package dev.weliquid.feature;


import android.app.Activity;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.AbsListView;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

import dev.weliquid.WexStore;

/**
 * Home (LauncherUI) top bar as two floating cards: the left one around the profile (avatar,
 * nickname, status) together with the title ("微信(1)", "通讯录"…; only the title when the
 * profile card is off), the right one around the action buttons only (search and "+").
 *
 * <p>The cards are drawn by a background drawable on the native Toolbar that first paints the
 * Toolbar's own background, so nothing in the host layout moves and touches stay native. Shape,
 * shadow and material are the floating chat header's (卡片材质: plain / frosted / liquid glass).
 * Geometry follows the live views on every pre-draw: tab switches, the profile card, the search
 * bar option hiding the native search button and unread titles all just resize the cards.</p>
 */
final class HomeTopBarCards {
    private static final int HOST_ACTION_ROW = 0x7f090155;
    static final String KEY_ENABLED = "top_floating_cards";
    /** Hide the chats tab title ("微信", "微信(3)") once the cards show the profile. */
    static final String KEY_HIDE_TITLE = "top_cards_hide_title";
    /**
     * Transparent bar with the page content running underneath it, so lists scroll under the
     * floating cards (like the floating chat header). Off keeps the native opaque bar.
     */
    static final String KEY_OVERLAY = "top_cards_overlay";
    /**
     * HyperOS-style progressive blur behind the status bar and the cards, fading to sharp below
     * the bar (needs {@link #KEY_OVERLAY}: the content must run under the bar to be blurred).
     */
    static final String KEY_PROGRESSIVE = "top_cards_progressive_blur";
    private static final long SCAN_MS = 400L;
    private static final int CONTACTS_DISCOVER_TOP_GAP_DP = 12;
    private static final String LAUNCHER = "com.tencent.mm.ui.LauncherUI";
    private static final String TOOLBAR = "androidx.appcompat.widget.Toolbar";
    private static final String ACTION_BAR = "androidx.appcompat.widget.ActionBarContainer";
    private static final String ACTION_MENU = "androidx.appcompat.widget.ActionMenuView";
    /** TopBarFeature's profile tag; note the Cyrillic е / х the smali uses. */
    private static final String PROFILE_TAG = "w\u0435\u0445_top_profile";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<Activity, Session> SESSIONS = new WeakHashMap<>();
    private static final WeakHashMap<Activity, ToolbarAttach> PENDING = new WeakHashMap<>();
    private static final WeakHashMap<View, int[]> LIFTED_TOP = new WeakHashMap<>();
    private static final WeakHashMap<View, int[]> PADDED_TOP = new WeakHashMap<>();
    private static final WeakHashMap<View, Boolean> OWNED_OVERLAYS = new WeakHashMap<>();
    private static final WeakHashMap<View, int[]> HIDDEN_TITLES = new WeakHashMap<>();
    private static final WeakHashMap<View, float[]> HIDDEN_REPLICAS = new WeakHashMap<>();
    private static int selfPaddingDepth, selfOverlayDepth, selfTitleDepth, selfReplicaDepth;
    private static boolean initialized, guardsInstalled;
    /** Read on init and on {@link #refresh()} only: pre-draw never touches the settings store. */
    private static volatile boolean enabled;
    private static volatile boolean hideTitle;
    private static volatile boolean overlayContent;
    private static volatile boolean progressiveBlur;
    /** TopBarFeature's custom replacement for "微信" (top_title); it is the chats title too. */
    private static volatile String customTitle = "";
    private static volatile int glassMode = ChatGlassSurface.PLAIN, glassBlur;
    private static volatile View activeToolbar;

    private HomeTopBarCards() { }

    static synchronized void ensureGuardsInstalled() {
        if (guardsInstalled) return;
        guardsInstalled = true;
        installPaddingGuard();
        installOverlayGuard();
        installTitleGuard();
        installReplicaGuard();
    }

    static void ownPaddingTop(View view, int[] savedTop) {
        if (view == null || savedTop == null) return;
        ensureGuardsInstalled();
        LIFTED_TOP.put(view, savedTop);
    }

    static void releasePaddingTop(View view) {
        if (view != null) LIFTED_TOP.remove(view);
    }

    static View activeRootView() {
        View tb = activeToolbar;
        if (tb != null && tb.isAttachedToWindow()) {
            View root = tb.getRootView();
            if (root != null && root.getWidth() > 0 && root.getHeight() > 0) {
                return root;
            }
        }
        for (Activity act : SESSIONS.keySet()) {
            if (act == null || act.isFinishing() || act.isDestroyed()) {
                continue;
            }
            Window win = act.getWindow();
            View decor = win == null ? null : win.getDecorView();
            if (decor != null && decor.isAttachedToWindow()
                    && decor.getWidth() > 0 && decor.getHeight() > 0) {
                return decor;
            }
        }
        return null;
    }

    static void ownAddedPaddingTop(View view, int[] state) {
        if (view == null || state == null) return;
        ensureGuardsInstalled();
        PADDED_TOP.put(view, state);
    }

    static void releaseAddedPaddingTop(View view) {
        if (view != null) PADDED_TOP.remove(view);
    }

    static void setPaddingTopUnchecked(View view, int top) {
        if (view != null) setPaddingTop(view, top);
    }

    static void ownOverlay(View overlay) {
        if (overlay == null) return;
        ensureGuardsInstalled();
        OWNED_OVERLAYS.put(overlay, Boolean.TRUE);
    }

    static void releaseOverlay(View overlay) {
        if (overlay != null) OWNED_OVERLAYS.remove(overlay);
    }

    static void runUncheckedOverlay(Runnable action) {
        if (action == null) return;
        selfOverlayDepth++;
        try {
            action.run();
        } finally {
            selfOverlayDepth--;
        }
    }

    static synchronized void init() {
        if (initialized) return;
        initialized = true;
        readConfig();
        ensureGuardsInstalled();
        XC_MethodHook resumed = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                try {
                    if (param.hasThrowable() || !(param.thisObject instanceof Activity)) return;
                    Activity activity = (Activity) param.thisObject;
                    // One store read per home resume: a notification cold start may read before storage mounts.
                    if (LAUNCHER.equals(activity.getClass().getName()) && !PENDING.containsKey(activity)) {
                        Session existing = SESSIONS.get(activity);
                        if (existing != null && existing.alive() && enabled) {
                            existing.onHostResume();
                        }
                        ToolbarAttach pending = new ToolbarAttach(activity);
                        PENDING.put(activity, pending);
                        activity.getWindow().getDecorView().getViewTreeObserver().addOnPreDrawListener(pending);
                        MAIN.post(pending);
                    }
                } catch (Throwable error) { log("首页恢复监听失败 " + error.getClass().getSimpleName()); }
            }
        };
        XposedBridge.hookAllMethods(Activity.class, "onResume", resumed);
        try {
            Class<?> launcher = Class.forName(LAUNCHER, false, HostTargetResolver.hostClassLoader());
            Method resume = inherited(launcher, "onResume");
            if (resume.getDeclaringClass() != Activity.class) XposedBridge.hookMethod(resume, resumed);
        } catch (ReflectiveOperationException | LinkageError error) {
            log("首页生命周期监听不可用 " + error.getClass().getSimpleName());
        }
        XposedBridge.hookAllMethods(Activity.class, "onDestroy", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                try {
                    ToolbarAttach pending = PENDING.get(param.thisObject);
                    if (pending != null) pending.cancel();
                    Session session = SESSIONS.remove(param.thisObject);
                    if (session != null) session.dispose();
                } catch (Throwable ignored) { }
            }
        });
    }

    /** Settings or card material changed. */
    static void refresh() {
        MAIN.post(() -> {
            try {
                readConfig();
                for (Session session : new ArrayList<>(SESSIONS.values())) session.sync();
            } catch (Throwable ignored) { }
        });
    }

    static boolean resumeStatusStrip(Activity activity, Window window) {
        if (!enabled || !overlayContent || activity == null || activity.getWindow() != window) return false;
        Session session = SESSIONS.get(activity);
        if (session == null || !session.alive() || session.windowHeader == null
                || !Boolean.FALSE.equals(SystemBarsCoordinator.chatForeground(activity))) return false;
        session.nextScan = 0L;
        session.holdStatusStrip(window);
        return true;
    }

    private static boolean isMainThread() { return Looper.myLooper() == Looper.getMainLooper(); }

    private static void setPaddingTop(View view, int top) {
        selfPaddingDepth++;
        try {
            view.setPadding(view.getPaddingLeft(), top, view.getPaddingRight(), view.getPaddingBottom());
        } finally {
            selfPaddingDepth--;
        }
    }

    private static void installPaddingGuard() {
        XC_MethodHook guard = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (selfPaddingDepth > 0 || (LIFTED_TOP.isEmpty() && PADDED_TOP.isEmpty())
                        || !(param.thisObject instanceof View) || !isMainThread()) return;
                if (param.args == null || param.args.length < 2 || !(param.args[1] instanceof Integer)) return;
                int top = (Integer) param.args[1];
                int[] saved = LIFTED_TOP.get(param.thisObject);
                if (saved != null) {
                    if (top != 0) {
                        saved[0] = top;
                        param.args[1] = 0;
                    }
                    return;
                }
                int[] padded = PADDED_TOP.get(param.thisObject);
                if (padded != null && padded.length >= 5) {
                    int added = padded[4];
                    if (added > 0 && top != padded[1]) {
                        padded[0] = top;
                        int wanted = top + added;
                        padded[1] = wanted;
                        param.args[1] = wanted;
                    }
                }
            }
        };
        try {
            XposedBridge.hookMethod(View.class.getDeclaredMethod("setPadding",
                    int.class, int.class, int.class, int.class), guard);
        } catch (Throwable ignored) { }
        try {
            XposedBridge.hookMethod(View.class.getDeclaredMethod("setPaddingRelative",
                    int.class, int.class, int.class, int.class), guard);
        } catch (Throwable ignored) { }
    }

    private static void installOverlayGuard() {
        // HomeUI can repaint its own toolbar and container after pre-draw during chat exit.
        try {
            Method background = View.class.getDeclaredMethod("setBackgroundDrawable", Drawable.class);
            XposedBridge.hookMethod(background, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    View toolbar = activeToolbar;
                    if (!enabled || !overlayContent || toolbar == null
                            || (toolbar != param.thisObject && toolbar.getParent() != param.thisObject)
                            || !(param.args[0] instanceof android.graphics.drawable.ColorDrawable fill)
                            || !isMainThread()) return;
                    for (Session session : SESSIONS.values()) {
                        if (session.toolbarRef.get() != toolbar || session.cards == null || !session.cards.transparent) continue;
                        if (param.thisObject == toolbar) {
                            session.cards.wrap(fill);
                            param.args[0] = session.cards;
                            return;
                        }
                        session.clearedBar = new WeakReference<>((View) param.thisObject);
                        session.barBackground = fill;
                        param.args[0] = null;
                        return;
                    }
                }
            });
        } catch (Throwable ignored) { }
        try {
            Class<?> overlayType = Class.forName("androidx.appcompat.widget.ActionBarOverlayLayout",
                    false, HostTargetResolver.hostClassLoader());
            Method setOverlay = overlayType.getDeclaredMethod("setOverlayMode", boolean.class);
            setOverlay.setAccessible(true);
            XposedBridge.hookMethod(setOverlay, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (selfOverlayDepth > 0 || OWNED_OVERLAYS.isEmpty()
                            || !(param.thisObject instanceof View) || !isMainThread()) return;
                    if (OWNED_OVERLAYS.containsKey(param.thisObject) && param.args != null
                            && param.args.length == 1 && Boolean.FALSE.equals(param.args[0])) {
                        param.args[0] = Boolean.TRUE;
                    }
                }
            });
        } catch (Throwable ignored) { }
    }

    private static void setTitleVisibility(View view, int visibility) {
        selfTitleDepth++;
        try {
            view.setVisibility(visibility);
        } finally {
            selfTitleDepth--;
        }
    }

    private static void setReplicaAlpha(View view, float alpha) {
        selfReplicaDepth++;
        try {
            view.setAlpha(alpha);
        } finally {
            selfReplicaDepth--;
        }
    }

    private static boolean isCandidateTitle(TextView tv) {
        if (tv.getId() == android.R.id.text1) return true;
        return tv.getParent() instanceof View && is(tv.getParent().getClass(), TOOLBAR);
    }

    private static boolean isActionMenu(View node) {
        return is(node.getClass(), ACTION_MENU);
    }

    private static Session sessionForTitle(TextView tv) {
        if (SESSIONS.isEmpty()) return null;
        View current = tv;
        for (int depth = 0; current != null && depth < 12; depth++) {
            if (PROFILE_TAG.equals(current.getTag()) || isActionMenu(current)) return null;
            for (Session session : SESSIONS.values()) {
                if (session != null && session.toolbarRef.get() == current) return session;
            }
            current = current.getParent() instanceof View ? (View) current.getParent() : null;
        }
        return null;
    }

    private static void installTitleGuard() {
        try {
            Method setVisibility = View.class.getDeclaredMethod("setVisibility", int.class);
            XposedBridge.hookMethod(setVisibility, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (!enabled || !hideTitle || selfTitleDepth > 0 || SESSIONS.isEmpty()
                            || !(param.thisObject instanceof View)) return;
                    if (param.args == null || param.args.length != 1 || !(param.args[0] instanceof Integer)) return;
                    View view = (View) param.thisObject;
                    int vis = (Integer) param.args[0];
                    if (vis != View.VISIBLE) {
                        if (!HIDDEN_TITLES.isEmpty() && isMainThread()) {
                            int[] state = HIDDEN_TITLES.get(view);
                            if (state != null) state[0] = vis;
                        }
                        return;
                    }
                    if (!(view instanceof TextView)) {
                        if (!HIDDEN_TITLES.isEmpty() && isMainThread()) {
                            int[] state = HIDDEN_TITLES.get(view);
                            if (state != null) {
                                state[0] = vis;
                                param.args[0] = View.INVISIBLE;
                            }
                        }
                        return;
                    }
                    if (!isMainThread()) return;
                    int[] state = HIDDEN_TITLES.get(view);
                    if (state != null) {
                        state[0] = vis;
                        param.args[0] = View.INVISIBLE;
                        return;
                    }
                    View tb = activeToolbar;
                    TextView tv = (TextView) view;
                    if (tb != null && (tv.getId() == android.R.id.text1 || tv.getParent() == tb)) {
                        Session owner = sessionForTitle(tv);
                        if (owner != null) {
                            int[] saved = owner.hiddenTitles.get(tv);
                            if (saved == null) {
                                saved = new int[]{View.VISIBLE};
                                owner.hiddenTitles.put(tv, saved);
                            } else {
                                saved[0] = View.VISIBLE;
                            }
                            HIDDEN_TITLES.put(tv, saved);
                            param.args[0] = View.INVISIBLE;
                        }
                    }
                }
            });
        } catch (Throwable ignored) { }
        try {
            Class<?> toolbarType = Class.forName(TOOLBAR, false, HostTargetResolver.hostClassLoader());
            XposedBridge.hookAllMethods(toolbarType, "setTitle", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (!enabled || !hideTitle || selfTitleDepth > 0 || SESSIONS.isEmpty()
                            || !(param.thisObject instanceof View) || !isMainThread()) return;
                    View tb = (View) param.thisObject;
                    for (Session session : SESSIONS.values()) {
                        if (session != null && session.toolbarRef.get() == tb) {
                            session.syncTitle(tb);
                            break;
                        }
                    }
                }
            });
        } catch (Throwable ignored) { }
    }

    private static void installReplicaGuard() {
        try {
            Method setAlpha = View.class.getDeclaredMethod("setAlpha", float.class);
            XposedBridge.hookMethod(setAlpha, new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (selfReplicaDepth > 0 || !enabled || !overlayContent
                            || HIDDEN_REPLICAS.isEmpty() || !(param.thisObject instanceof View) || !isMainThread()) return;
                    if (param.args == null || param.args.length != 1 || !(param.args[0] instanceof Float)) return;
                    float[] state = HIDDEN_REPLICAS.get(param.thisObject);
                    if (state != null) {
                        float requested = (Float) param.args[0];
                        if (requested > 0f) state[0] = requested;
                        if (requested != 0f) param.args[0] = 0f;
                    }
                }
            });
        } catch (Throwable ignored) { }
    }

    private static void readConfig() {
        try { enabled = WexStore.INSTANCE.getBool(KEY_ENABLED, true); }
        catch (RuntimeException error) { enabled = false; }
        try {
            hideTitle = WexStore.INSTANCE.getBool(KEY_HIDE_TITLE, true);
            overlayContent = WexStore.INSTANCE.getBool(KEY_OVERLAY, true);
            progressiveBlur = WexStore.INSTANCE.getBool(KEY_PROGRESSIVE, true);
            String custom = WexStore.INSTANCE.getString("top_title", "");
            customTitle = custom == null ? "" : custom.trim();
        } catch (RuntimeException error) { hideTitle = false; overlayContent = false; progressiveBlur = false; customTitle = ""; }
        glassMode = ChatGlassSurface.mode("home_top");
        glassBlur = ChatGlassSurface.blurRadiusDp("home_top", glassMode);
    }

    private static final class ToolbarAttach implements Runnable, ViewTreeObserver.OnPreDrawListener {
        final WeakReference<Activity> owner;
        int attempts;

        ToolbarAttach(Activity activity) { owner = new WeakReference<>(activity); }

        void cancel() {
            MAIN.removeCallbacks(this);
            Activity activity = owner.get();
            if (activity == null || PENDING.get(activity) != this) return;
            PENDING.remove(activity);
            Window window = activity.getWindow();
            if (window != null) window.getDecorView().getViewTreeObserver().removeOnPreDrawListener(this);
        }

        @Override public void run() { attach(); }

        @Override public boolean onPreDraw() { return !attach(); }

        private boolean attach() {
            Activity activity = owner.get();
            if (activity == null || PENDING.get(activity) != this) return false;
            try {
                if (attempts++ == 0) readConfig();
                if (!enabled || activity.isFinishing() || activity.isDestroyed() || activity.getWindow() == null) {
                    cancel();
                    return false;
                }
                Session session = SESSIONS.get(activity);
                if (session != null && session.alive()) {
                    cancel();
                    session.sync();
                    return false;
                }
                View toolbar = findToolbar(activity.getWindow().getDecorView());
                if (toolbar == null || !toolbar.isAttachedToWindow()) {
                    if (attempts >= 60) cancel();
                    return false;
                }
                cancel();
                if (session != null) session.dispose();
                session = new Session(activity, toolbar);
                SESSIONS.put(activity, session);
                session.sync();
                return true;
            } catch (Throwable error) {
                cancel();
                log("首页接入失败 " + error.getClass().getSimpleName());
                return false;
            }
        }
    }

    private static View findToolbar(View root) {
        ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 512; visited++) {
            View view = queue.removeFirst();
            if (is(view.getClass(), TOOLBAR) && view.getParent() instanceof View
                    && is(view.getParent().getClass(), ACTION_BAR)) return view;
            // The conversation list never contains the action bar; skip its rows.
            if (view instanceof android.widget.AbsListView) continue;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
            }
        }
        return null;
    }

    private static boolean is(Class<?> type, String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass())
            if (name.equals(current.getName())) return true;
        return false;
    }

    private static Method inherited(Class<?> type, String name) throws NoSuchMethodException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try { Method method = current.getDeclaredMethod(name); method.setAccessible(true); return method; }
            catch (NoSuchMethodException ignored) { }
        }
        throw new NoSuchMethodException(name);
    }

    private static void log(String message) {
        try { XposedBridge.log("WEX: 首页顶栏卡片: " + message); } catch (Throwable ignored) { }
    }

    /** One installed toolbar: background wrapper, released clips and a pre-draw listener. */
    private static final class Session implements ViewTreeObserver.OnPreDrawListener {
        final WeakReference<View> toolbarRef;
        final WeakReference<Activity> activityRef;
        Cards cards;
        ViewTreeObserver observer;
        final List<ClipState> clips = new ArrayList<>();
        int geometryLogs;
        /** The title views we made INVISIBLE, and the visibility each had; restored when gone or disabled. */
        final WeakHashMap<TextView, int[]> hiddenTitles = new WeakHashMap<>();
        // ---- content under the bar (top_cards_overlay) ----
        FloatingHeaderStyle.WindowHeaderState windowHeader;
        WeakReference<View> trackedOverlay, trackedBody;
        int[] trackedBodyTop;
        int preDrawSkips;
        /** The ActionBarContainer whose background we removed, and that background. */
        WeakReference<View> clearedBar;
        Drawable barBackground;
        /** Scroll containers given the bar as top padding: {original top, applied top, clipToPadding was on}. */
        final WeakHashMap<View, int[]> pads = new WeakHashMap<>();
        int lastBarBottom = Integer.MIN_VALUE;
        WeakReference<View> pagerRef, underlayPage;
        long nextScan;
        boolean holdingReveal;
        float originalTransitionAlpha;
        float slideOffset;
        /** Frames still scanned unthrottled after the overlay was switched on, while the pages relayout. */
        int eager;
        boolean dumped;
        // ---- status bar strip (top_cards_overlay) ----
        /** Window status bar colour before we made it transparent; only meaningful while {@link #statusOwned}. */
        int statusColor;
        boolean statusOwned;
        /**
         * Full-width views that only paint the status-bar strip above the bar (HomeUI's status
         * mask), with the background each had; cleared so the list shows under the status bar.
         */
        final WeakHashMap<View, Drawable> masks = new WeakHashMap<>();
        /** A chat opened inside LauncherUI owns the status bar while it is shown. */
        WeakReference<View> chatting;
        // ---- glass recovery after the bar moved (pull-down page) ----
        int lastToolbarY = Integer.MIN_VALUE;
        boolean toolbarMoving, toolbarHidden;
        final Runnable glassRetry = () -> {
            if (cards != null) cards.refreshGlass();
        };

        Session(Activity activity, View toolbar) {
            toolbarRef = new WeakReference<>(toolbar);
            activityRef = new WeakReference<>(activity);
        }

        boolean alive() {
            View toolbar = toolbarRef.get();
            return toolbar != null && toolbar.isAttachedToWindow();
        }

        void sync() {
            View toolbar = toolbarRef.get();
            if (toolbar == null || !enabled) { dispose(); return; }
            activeToolbar = toolbar;
            if (cards == null) {
                cards = new Cards(toolbar);
                cards.wrap(toolbar.getBackground());
                toolbar.setBackground(cards);
                // The card shadow reaches past the Toolbar; let it, as the chat header does.
                View current = toolbar;
                for (int level = 0; level < 3 && current.getParent() instanceof ViewGroup; level++) {
                    ViewGroup parent = (ViewGroup) current.getParent();
                    clips.add(new ClipState(parent));
                    parent.setClipChildren(false);
                    current = parent;
                }
                log("已启用");
            }
            cards.material(glassMode, glassBlur);
            cards.progressive(overlayContent && progressiveBlur);
            if (cards.transparent(overlayContent)) toolbar.invalidateOutline();
            nextScan = 0L;
            watch(toolbar);
            syncTitle(toolbar);
            if (cards.layout(toolbar) && geometryLogs++ < 4) log("geometry " + cards.describe());
            if (overlayContent) syncUnderlay(toolbar, toolbar.isShown()); else releaseUnderlay();
            toolbar.invalidate();
        }

        void onHostResume() {
            View toolbar = toolbarRef.get();
            if (toolbar == null || cards == null) return;
            watch(toolbar);
            syncTitle(toolbar);
            if (overlayContent) {
                enforceReplicas();
                recheckUnderlayNow();
            }
        }

        void recheckUnderlayNow() {
            View toolbar = toolbarRef.get();
            Activity activity = activityRef.get();
            if (toolbar == null || cards == null || !overlayContent
                    || (activity != null && activity.getWindow() != null
                    && ChatWindowInsetsCoordinator.isTopOwned(activity.getWindow()))) return;
            nextScan = 0L;
            eager = Math.max(eager, 4);
            syncUnderlay(toolbar, toolbar.isShown());
        }

        private void untrackWindowHeader() {
            View prevOverlay = trackedOverlay == null ? null : trackedOverlay.get();
            if (prevOverlay != null) OWNED_OVERLAYS.remove(prevOverlay);
            trackedOverlay = null;
            View prevBody = trackedBody == null ? null : trackedBody.get();
            if (prevBody != null) LIFTED_TOP.remove(prevBody);
            trackedBody = null;
            trackedBodyTop = null;
        }

        private void trackWindowHeader(FloatingHeaderStyle.WindowHeaderState state) {
            View nextOverlay = state == null ? null : state.overlay.get();
            View prevOverlay = trackedOverlay == null ? null : trackedOverlay.get();
            if (prevOverlay != nextOverlay) {
                if (prevOverlay != null) OWNED_OVERLAYS.remove(prevOverlay);
                trackedOverlay = nextOverlay == null ? null : new WeakReference<>(nextOverlay);
            }
            if (nextOverlay != null) OWNED_OVERLAYS.put(nextOverlay, Boolean.TRUE);

            View nextBody = state == null ? null : state.body.get();
            View prevBody = trackedBody == null ? null : trackedBody.get();
            if (prevBody != nextBody) {
                if (prevBody != null) LIFTED_TOP.remove(prevBody);
                trackedBody = nextBody == null ? null : new WeakReference<>(nextBody);
                trackedBodyTop = nextBody == null ? null : new int[]{state.bodyTop};
            } else if (nextBody != null && trackedBodyTop == null) {
                trackedBodyTop = new int[]{state.bodyTop};
            }
            if (nextBody != null) LIFTED_TOP.put(nextBody, trackedBodyTop);
        }

        private boolean underlayDrifted(View page, View bar) {
            if (windowHeader != null) {
                View body = windowHeader.body.get();
                if (body != null && body.getPaddingTop() != 0) return true;
                View overlay = windowHeader.overlay.get();
                if (overlay != null && Boolean.FALSE.equals(FloatingHeaderStyle.isOverlayMode(overlay))) return true;
            }
            for (View view : frosted.keySet()) {
                if (view.isAttachedToWindow() && view.getPaddingTop() != 0 && isDescendant(view, page)) return true;
            }
            int layoutBarBottom = bar.isShown() && bar.getHeight() > 0
                    ? NavigationBottomSpace.layoutTop(bar) + bar.getHeight() : 0;
            for (Map.Entry<View, int[]> entry : pads.entrySet()) {
                View view = entry.getKey();
                if (!view.isAttachedToWindow() || !isDescendant(view, page)) continue;
                if (view.getPaddingTop() != entry.getValue()[1]) return true;
                if (layoutBarBottom > 0 && NavigationBottomSpace.layoutTop(view) >= layoutBarBottom) return true;
            }
            return false;
        }

        private boolean syncUnderlay(View toolbar, boolean shown) {
            Activity activity = activityRef.get();
            if (activity != null && activity.getWindow() != null
                    && ChatWindowInsetsCoordinator.isTopOwned(activity.getWindow())) return false;
            View content = activity == null ? null : activity.findViewById(android.R.id.content);
            if (content == null || content.getWidth() <= 0) return false;
            View pager = pagerRef == null ? null : pagerRef.get();
            if (pager == null || !pager.isAttachedToWindow() || pager.getRootView() != content.getRootView()) {
                pager = homePager(content);
                if (pager == null) return false;
                pagerRef = new WeakReference<>(pager);
            }
            View bar = toolbar.getParent() instanceof View ? (View) toolbar.getParent() : null;
            if (bar == null) return false;

            clearHomeBar(bar);
            View chat = chatting == null ? null : chatting.get();
            if (shown && activity.getWindow() != null && (chat == null || !chat.isShown()
                    || Boolean.FALSE.equals(SystemBarsCoordinator.chatForeground(activity)))) {
                holdStatusStrip(activity.getWindow());
            }

            View page = alignedPage(pager);
            if (page == null) {
                // Follow Discover in both directions, including a cancelled swipe.
                int width = pager.getWidth() - pager.getPaddingLeft() - pager.getPaddingRight();
                int x = pager.getScrollX();
                if (width > 0 && x > 2 * width && x < 3 * width) {
                    cards.preview.extend();
                    cards.showPreview(toolbar, true);
                    slideToolbar(toolbar, 2 * width - x);
                    finishReveal(toolbar);
                } else {
                    cards.showPreview(toolbar, false);
                    slideToolbar(toolbar, 0);
                }
                return false;
            }
            boolean landed = slideOffset != 0 || holdingReveal;
            slideToolbar(toolbar, 0);
            int slot = (page.getLeft() - pager.getPaddingLeft()) / page.getWidth();
            if (slot == 2 && landed) {
                cards.preview.extend();
                toolbar.removeCallbacks(glassRetry);
                toolbar.postDelayed(glassRetry, 680L);
            }
            cards.showPreview(toolbar, slot == 2 && cards.preview.active()
                    && (cards.preview.hasLeft && cards.left.isEmpty() || cards.rightButtons.size() < 2));
            if (underlayPage == null || underlayPage.get() != page) {
                underlayPage = new WeakReference<>(page);
                nextScan = 0L;
                eager = Math.max(eager, 2);
                cards.refreshGlass();
            }
            // Only the fourth home page owns its header. An empty toolbar elsewhere can be
            // transient, so never use it to remove the incoming page's padding.
            if (slot == 3) {
                holdReveal(toolbar);
                releaseOnScreen();
                return false;
            }
            finishReveal(toolbar);
            if (shown && !cards.empty()) {
                if (underlayDrifted(page, bar)) {
                    nextScan = 0L;
                    eager = Math.max(eager, 2);
                }
                return underlay(activity, content, bar, page, slot);
            }
            nextScan = 0L;
            return false;
        }

        private void slideToolbar(View toolbar, float offset) {
            if (slideOffset == offset) return;
            if (toolbar != null) toolbar.setTranslationX(toolbar.getTranslationX() - slideOffset + offset);
            slideOffset = offset;
        }

        private void holdReveal(View toolbar) {
            if (!holdingReveal) originalTransitionAlpha = toolbar.getTransitionAlpha();
            holdingReveal = true;
            if (toolbar.getTransitionAlpha() != 0f) toolbar.setTransitionAlpha(0f);
        }

        private void finishReveal(View toolbar) {
            if (holdingReveal && toolbar != null) toolbar.setTransitionAlpha(originalTransitionAlpha);
            holdingReveal = false;
        }

        private static View alignedPage(View pager) {
            if (!(pager instanceof ViewGroup)) return null;
            int width = pager.getWidth() - pager.getPaddingLeft() - pager.getPaddingRight();
            int left = pager.getScrollX() + pager.getPaddingLeft();
            ViewGroup group = (ViewGroup) pager;
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (width > 0 && child.getWidth() == width && child.getLeft() == left && child.isShown())
                    return child;
            }
            return null;
        }

        private void watch(View toolbar) {
            ViewTreeObserver next = toolbar.getViewTreeObserver();
            if (observer == next && next.isAlive()) return;
            if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
            observer = next.isAlive() ? next : null;
            if (observer != null) observer.addOnPreDrawListener(this);
        }

        @Override public boolean onPreDraw() {
            try {
                View toolbar = toolbarRef.get();
                if (toolbar == null || cards == null) return true;
                Drawable current = toolbar.getBackground();
                if (current != cards) {
                    // WeChat replaced the toolbar background (theme or tab change): keep it underneath.
                    cards.wrap(current);
                    toolbar.setBackground(cards);
                }
                Activity a = activityRef.get();
                boolean chatOwnsTop = a != null && a.getWindow() != null
                        && ChatWindowInsetsCoordinator.isTopOwned(a.getWindow());
                boolean titleMutated = syncTitle(toolbar);
                if (overlayContent) enforceReplicas();
                if (chatOwnsTop) {
                    // The outgoing chat may still own insets while the home bar slides into view.
                    // Keep home-only surfaces clear without changing the chat's layout.
                    if (overlayContent && windowHeader != null && toolbar.getParent() instanceof View bar) {
                        clearHomeBar(bar);
                        if (toolbar.isShown() && a.getWindow().getStatusBarColor() != Color.TRANSPARENT)
                            resumeStatusStrip(a, a.getWindow());
                    }
                    cards.showPreview(toolbar, false);
                    preDrawSkips = 0;
                    return true;
                }
                if (!toolbar.isShown() || toolbar.getWidth() <= 0) {
                    toolbarHidden = true;
                    preDrawSkips = 0;
                    if (overlayContent) syncUnderlay(toolbar, false);
                    return true;
                }
                boolean previewLanding = cards.preview.visible && slideOffset != 0;
                boolean moved = cards.layout(toolbar);
                boolean layoutMutated = overlayContent && syncUnderlay(toolbar, true);
                if (overlayContent && !moved && !holdingReveal && slideOffset == 0 && !cards.empty())
                    cards.preview.remember(a, toolbar, pagerRef == null ? null : pagerRef.get(), cards.left, cards.rightButtons);
                if (moved) toolbar.invalidate();
                settleGlass(toolbar);
                if ((layoutMutated || titleMutated || previewLanding && slideOffset == 0) && preDrawSkips < 2) {
                    preDrawSkips++;
                    return false;
                }
                preDrawSkips = 0;
                return true;
            } catch (Throwable error) {
                preDrawSkips = 0;
                return true;
            }
        }

        /** True when the view's horizontal centre is on screen: it belongs to the current page. */
        private static boolean centredOnScreen(View view, int[] at, int screenWidth) {
            int centre = at[0] + view.getWidth() / 2;
            return centre >= 0 && centre < screenWidth;
        }

        /** Undoes padding and lifted containers of the page now on screen (a page without the bar). */
        private void releaseOnScreen() {
            if (pads.isEmpty() && frosted.isEmpty()) return;
            Activity activity = activityRef.get();
            View content = activity == null ? null : activity.findViewById(android.R.id.content);
            int width = content == null ? 0 : content.getWidth();
            if (width <= 0) return;
            int[] at = new int[2];
            boolean changed = false;
            for (java.util.Iterator<java.util.Map.Entry<View, int[]>> it = pads.entrySet().iterator(); it.hasNext(); ) {
                java.util.Map.Entry<View, int[]> entry = it.next();
                View view = entry.getKey();
                if (!view.isAttachedToWindow()) continue;
                view.getLocationInWindow(at);
                if (!centredOnScreen(view, at, width)) continue;
                unpad(view, entry.getValue());
                it.remove(); changed = true;
            }
            for (java.util.Iterator<java.util.Map.Entry<View, int[]>> it = frosted.entrySet().iterator(); it.hasNext(); ) {
                java.util.Map.Entry<View, int[]> entry = it.next();
                View view = entry.getKey();
                if (!view.isAttachedToWindow()) continue;
                view.getLocationInWindow(at);
                if (!centredOnScreen(view, at, width)) continue;
                LIFTED_TOP.remove(view);
                if (view.getPaddingTop() == 0)
                    setPaddingTop(view, entry.getValue()[0]);
                it.remove(); changed = true;
            }
            if (changed) {
                // The bar's page is rescanned as soon as the bar shows again.
                lastBarBottom = Integer.MIN_VALUE; nextScan = 0L;
                if (releaseLogs++ < 3) log("无顶栏页面：已还原其顶部内边距");
            }
        }
        int releaseLogs;

        /**
         * Pulling the list down at its top opens WeChat's "最近" page: the host slides and fades
         * the action bar and lays the page over the area the cards sample. The sampler then has
         * no usable backdrop and falls back to the plain fill; once the bar is back at rest it
         * only recovered on the next host content change (a scroll, or waiting for the page to
         * hide). When the bar stops moving or shows again, re-sample now and once more after the
         * page's own delayed hide.
         */
        private void settleGlass(View toolbar) {
            int[] at = new int[2];
            toolbar.getLocationInWindow(at);
            boolean wasHidden = toolbarHidden;
            toolbarHidden = false;
            if (lastToolbarY != Integer.MIN_VALUE && at[1] != lastToolbarY) {
                toolbarMoving = true;
            } else if (toolbarMoving || wasHidden) {
                toolbarMoving = false;
                cards.refreshGlass();
                toolbar.removeCallbacks(glassRetry);
                toolbar.postDelayed(glassRetry, 320L);
            }
            lastToolbarY = at[1];
        }

        // The home container and its masks belong to the list even during a chat slide.
        private void clearHomeBar(View bar) {
            Drawable fill = bar.getBackground();
            if (fill != null) {
                clearedBar = new WeakReference<>(bar);
                barBackground = fill;
                bar.setBackground(null);
            }
            for (java.util.Map.Entry<View, Drawable> entry : masks.entrySet()) {
                View mask = entry.getKey(); Drawable background = mask.getBackground();
                if (background != null) { entry.setValue(background); mask.setBackground(null); }
            }
        }

        private void holdStatusStrip(Window window) {
            int color = window.getStatusBarColor();
            if (color != Color.TRANSPARENT) {
                statusColor = color; statusOwned = true;
                window.setStatusBarColor(Color.TRANSPARENT);
            }
        }

        /**
         * Lets the page content run under the bar: the ActionBarContainer loses its background
         * (the Toolbar's is already skipped by {@link Cards}), the overlay layout goes into
         * overlay mode as the floating chat header does, and every scroll container the bar now
         * covers gets the bar as top padding with clipToPadding off, so its first row starts
         * below the bar but scrolls up underneath the cards. Padding is written only when the
         * wanted value changes (never per frame); the scan runs when the bar moves and at most
         * every {@link #SCAN_MS} otherwise, which also catches lazily created tab pages.
         *
         * <p>The conversation list is never padded: it already spans the whole page and keeps its
         * rows below the bar through its own scroll offset (status bar + action bar), which every
         * native {@code setSelection} adds on top of the list padding. Padding it pushed every
         * host reset (group switch, closing the pull-down page, layout changes) one bar height
         * too low, and the host then slid the action bar down by the same amount.</p>
         */
        private boolean underlay(Activity activity, View content, View bar, View page, int slot) {
            if (!bar.isShown() || bar.getHeight() <= 0) return false;
            int[] at = new int[2];
            bar.getLocationInWindow(at);
            int barTop = at[1];
            int barBottom = at[1] + bar.getHeight();
            long now = SystemClock.uptimeMillis();
            if (barBottom == lastBarBottom && now < nextScan && eager == 0) return false;
            if (eager > 0) eager--;
            lastBarBottom = barBottom; nextScan = now + SCAN_MS;

            boolean first = windowHeader == null;
            View prevOverlay = windowHeader == null ? null : windowHeader.overlay.get();
            View prevBody = windowHeader == null ? null : windowHeader.body.get();
            Boolean wasOverlayMode = prevOverlay != null ? FloatingHeaderStyle.isOverlayMode(prevOverlay) : null;
            int prevBodyTop = prevBody != null ? prevBody.getPaddingTop() : 0;

            boolean mutated = false;
            selfPaddingDepth++;
            selfOverlayDepth++;
            try {
                windowHeader = FloatingHeaderStyle.applyWindowHeader(null, bar, activity, windowHeader);
            } finally {
                selfOverlayDepth--;
                selfPaddingDepth--;
            }
            if (windowHeader != null) {
                View curOverlay = windowHeader.overlay.get();
                View curBody = windowHeader.body.get();
                if (first) {
                    if (curOverlay != null && Boolean.FALSE.equals(windowHeader.overlayMode)
                            && Boolean.TRUE.equals(FloatingHeaderStyle.isOverlayMode(curOverlay))) {
                        mutated = true;
                    }
                    if (curBody != null && windowHeader.bodyTop != 0 && curBody.getPaddingTop() == 0) {
                        mutated = true;
                    }
                } else {
                    if (curOverlay != null && Boolean.FALSE.equals(wasOverlayMode)
                            && Boolean.TRUE.equals(FloatingHeaderStyle.isOverlayMode(curOverlay))) {
                        mutated = true;
                    }
                    if (curBody != null && prevBodyTop != 0 && curBody.getPaddingTop() == 0) {
                        mutated = true;
                    }
                }
                if (trackedBody != null && curBody == trackedBody.get()
                        && trackedBodyTop != null && prevBodyTop != 0) {
                    trackedBodyTop[0] = prevBodyTop;
                }
            }
            trackWindowHeader(windowHeader);
            if (first) eager = 6; // the content moves up only on the next layout
            // Only with the bar at rest: during a pull it slides down and the strip is not its own.
            if (bar.getTranslationY() == 0f) {
                // Some layouts include the status inset inside the bar container.
                View toolbar = toolbarRef.get();
                int strip = barTop == 0 && toolbar != null ? toolbar.getTop() : barTop;
                if (strip > 0) findStatusMasks(content, bar, strip);
            }

            boolean report = !dumped && eager == 0;
            StringBuilder covered = report ? new StringBuilder() : null;
            StringBuilder padded = report ? new StringBuilder() : null;
            int layoutBarBottom = NavigationBottomSpace.layoutTop(bar) + bar.getHeight();
            // Give Contacts and Discover a little space between the cards and their first row.
            int topGap = slot == 1 || slot == 2
                    ? Math.round(CONTACTS_DISCOVER_TOP_GAP_DP * page.getResources().getDisplayMetrics().density) : 0;
            ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(page);
            for (int visited = 0; !queue.isEmpty() && visited < 400; visited++) {
                View view = queue.removeFirst();
                if (!view.isShown() || view.getWidth() <= 0 || view.getHeight() <= 0) continue;
                if (CHATTING.equals(view.getClass().getName())) { chatting = new WeakReference<>(view); continue; }
                // The host translates or stretches the list during a bounce; neither changes its inset.
                int top = NavigationBottomSpace.layoutTop(view);
                if (top >= layoutBarBottom) continue;
                view.getLocationInWindow(at);
                if (!centredOnScreen(view, at, content.getWidth())) continue;
                if (is(view.getClass(), CONVERSATION_LIST)) {
                    // Host-managed offset (see above). Drop padding an older build may have left.
                    int[] state = pads.remove(view);
                    if (state != null) unpad(view, state);
                    dividerGuard.hide(view);
                    hideReplica((ViewGroup) view);
                    if (padded != null) padded.append(" native:").append(view.getClass().getSimpleName()).append('@').append(top);
                    continue;
                }
                if (is(view.getClass(), FROSTED) && !containsList(view)) {
                    // Contacts / Discover: the page sits below the bar inside the frosted container's
                    // top padding (status bar + action bar), so nothing ever ran under the bar or the
                    // status bar. Drop that padding; the list inside then starts at the window top
                    // and gets the bar as its own top padding on the next scan.
                    if (liftFrosted(view)) {
                        mutated = true;
                        if (padded != null) padded.append(" frosted@").append(top);
                    }
                }
                if (scroller(view)) {
                    if (view.getWidth() >= content.getWidth() * 0.6f && top + view.getHeight() > layoutBarBottom) {
                        if (pad((ViewGroup) view, layoutBarBottom - top + topGap)) mutated = true;
                        if (padded != null) padded.append(' ').append(view.getClass().getSimpleName()).append('@').append(top);
                    }
                    continue;
                }
                if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                } else if (covered != null && covered.length() < 400) {
                    // A fixed view the bar now hides (banner, header…): reported once for tuning.
                    covered.append(' ').append(view.getClass().getSimpleName()).append('@').append(top).append('+').append(view.getHeight());
                }
            }
            if (report) {
                dumped = true;
                View overlay = windowHeader == null ? null : windowHeader.overlay.get();
                log("underlay barBottom=" + barBottom + " overlay=" + (overlay == null ? "none" : overlay.getClass().getSimpleName())
                        + " chain=" + chain(bar) + " padded=[" + padded + " ] covered=[" + covered + " ]"
                        + " statusBar=" + Integer.toHexString(statusOwned ? statusColor : activity.getWindow().getStatusBarColor())
                        + " masks=" + masks.size());
            }
            return mutated;
        }

        private static final String CHATTING = "com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout";
        private static final String CONVERSATION_LIST = "com.tencent.mm.ui.conversation.ConversationListView";
        private static final String FROSTED = "com.tencent.mm.ui.FrostedContentView";

        /** The pull-down page header's copy of the action bar, and its alpha before we hid it. */
        final WeakHashMap<View, float[]> replicas = new WeakHashMap<>();
        int replicaLogs;

        /**
         * The conversation list's first header (the pull-down "最近" page) carries its own copy
         * of the action bar: title "微信", search and "+" at exactly the native bar's position
         * (seen in a UI dump: actionbar_up_indicator / text1 / meb / plus_icon inside the list).
         * Behind an opaque bar it was never visible; with the transparent bar it shows through
         * as a second, unhidden title. It is made transparent while the overlay runs.
         */
        private void hideReplica(ViewGroup list) {
            // The list detaches and re-attaches its header while scrolling, so the copy is not
            // always found under the list; each one found stays hidden until the overlay is
            // released (restoring and re-hiding it every scan made it flash).
            View current = findReplica(list);
            if (current == null) return;
            float[] state = replicas.get(current);
            float curAlpha = current.getAlpha();
            if (state == null) {
                state = new float[]{curAlpha};
                replicas.put(current, state);
                if (replicaLogs++ < 2) log("下拉页顶栏副本已隐藏 " + current.getClass().getSimpleName());
            } else if (curAlpha > 0f) {
                state[0] = curAlpha;
            }
            HIDDEN_REPLICAS.put(current, state);
            if (curAlpha != 0f) setReplicaAlpha(current, 0f);
        }

        private void enforceReplicas() {
            for (Map.Entry<View, float[]> entry : replicas.entrySet()) {
                View view = entry.getKey();
                HIDDEN_REPLICAS.put(view, entry.getValue());
                float cur = view.getAlpha();
                if (cur > 0f) entry.getValue()[0] = cur;
                if (cur != 0f) setReplicaAlpha(view, 0f);
            }
        }

        private void restoreReplica() {
            for (Map.Entry<View, float[]> entry : replicas.entrySet()) {
                View view = entry.getKey();
                HIDDEN_REPLICAS.remove(view);
                if (view.getAlpha() == 0f) setReplicaAlpha(view, entry.getValue()[0]);
            }
            replicas.clear();
        }

        private static View findReplica(ViewGroup list) {
            int id = list.getResources().getIdentifier("actionbar_up_indicator", "id", list.getContext().getPackageName());
            if (id == 0) return null;
            View indicator = list.findViewById(id);
            return indicator != null && indicator.getParent() instanceof View ? (View) indicator.getParent() : null;
        }

        private static boolean isDescendant(View view, View root) {
            for (View current = view; current != null;
                 current = current.getParent() instanceof View ? (View) current.getParent() : null)
                if (current == root) return true;
            return false;
        }

        /** Frosted page containers whose top padding we removed: {host padding}. */
        final WeakHashMap<View, int[]> frosted = new WeakHashMap<>();
        final ConversationDividerGuard dividerGuard = new ConversationDividerGuard();

        private boolean liftFrosted(View view) {
            int top = view.getPaddingTop();
            int[] state = frosted.get(view);
            if (state == null) {
                state = new int[]{top};
                frosted.put(view, state);
            } else if (top != 0) {
                // The host may write its padding again (insets, multi-window): keep its latest value.
                state[0] = top;
            }
            LIFTED_TOP.put(view, state);
            if (top != 0) {
                setPaddingTop(view, 0);
                eager = Math.max(eager, 3); // the page moves up on the next layout; pad its list then
                return true;
            }
            return false;
        }

        /** The chats page manages its own offset; never lift a frosted container holding it. */
        private static boolean containsList(View root) {
            ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(root);
            for (int visited = 0; !queue.isEmpty() && visited < 160; visited++) {
                View view = queue.removeFirst();
                if (is(view.getClass(), CONVERSATION_LIST)) return true;
                if (view instanceof AbsListView || CHATTING.equals(view.getClass().getName())) continue;
                if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                }
            }
            return false;
        }

        /**
         * Views that paint only the status-bar strip above the bar: full width, starting at the
         * window top and no taller than the strip (HomeUI's status mask and its pull-down twin).
         * Lists, the bar itself and an open chat are never candidates.
         */
        private void findStatusMasks(View content, View bar, int strip) {
            if (content == null) return;
            int[] at = new int[2];
            ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(content);
            for (int visited = 0; !queue.isEmpty() && visited < 400; visited++) {
                View view = queue.removeFirst();
                if (view == bar || !view.isShown() || view.getWidth() <= 0 || view.getHeight() <= 0) continue;
                String name = view.getClass().getName();
                if (CHATTING.equals(name)) { chatting = new WeakReference<>(view); continue; }
                if (view instanceof AbsListView || scroller(view)) continue;
                view.getLocationInWindow(at);
                if (at[1] >= strip) continue; // starts below the strip: neither it nor its children
                if (view != content && at[1] <= 0 && view.getHeight() <= strip + 2 && view.getHeight() * 2 >= strip
                        && view.getWidth() >= content.getWidth() * 0.9f) {
                    Drawable background = view.getBackground();
                    if (background != null && !masks.containsKey(view)) {
                        masks.put(view, background);
                        view.setBackground(null);
                        log("status mask cleared " + view.getClass().getSimpleName() + " h=" + view.getHeight());
                    }
                    continue;
                }
                if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                }
            }
        }

        /** The home tab pager (same classes the floating bottom bar looks for). */
        private static View homePager(View content) {
            View known = NavigationBarFeature.pager();
            if (known != null && known.isAttachedToWindow() && known.getRootView() == content.getRootView()) return known;
            ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(content);
            for (int visited = 0; !queue.isEmpty() && visited < 400; visited++) {
                View view = queue.removeFirst();
                String name = view.getClass().getName();
                if ("com.tencent.mm.ui.mogic.WxViewPager".equals(name) || "com.tencent.mm.ui.base.CustomViewPager".equals(name)) return view;
                if (CHATTING.equals(name) || view instanceof AbsListView) continue;
                if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                }
            }
            return null;
        }

        private static boolean scroller(View view) {
            if (!(view instanceof ViewGroup)) return false;
            if (view instanceof AbsListView || view instanceof ScrollView) return true;
            // Known list types only: a generic canScrollVertically() match would also take a
            // pull-down wrapper around the real list, whose padding just pushes the list down.
            Class<?> type = view.getClass();
            return is(type, "androidx.recyclerview.widget.RecyclerView") || is(type, "androidx.core.widget.NestedScrollView");
        }

        private boolean pad(ViewGroup view, int inset) {
            int[] state = pads.get(view);
            if (state == null) {
                state = new int[]{view.getPaddingTop(), Integer.MIN_VALUE, view.getClipToPadding() ? 1 : 0};
                pads.put(view, state);
            } else if (view.getPaddingTop() != state[1]) {
                state[0] = view.getPaddingTop(); // the host rewrote its own padding
            }
            int wanted = state[0] + Math.max(0, inset);
            boolean changed = false;
            if (view.getPaddingTop() != wanted) {
                view.setPadding(view.getPaddingLeft(), wanted, view.getPaddingRight(), view.getPaddingBottom());
                changed = true;
            }
            state[1] = wanted;
            if (view.getClipToPadding()) view.setClipToPadding(false);
            return changed;
        }

        /** Gives a padded container back its own top padding and clip, unless the host changed them. */
        private static void unpad(View view, int[] state) {
            if (view.getPaddingTop() == state[1])
                view.setPadding(view.getPaddingLeft(), state[0], view.getPaddingRight(), view.getPaddingBottom());
            if (state[2] == 1 && view instanceof ViewGroup && !((ViewGroup) view).getClipToPadding())
                ((ViewGroup) view).setClipToPadding(true);
        }

        private static String chain(View bar) {
            StringBuilder out = new StringBuilder();
            int[] at = new int[2];
            View current = bar;
            for (int level = 0; level < 5 && current != null; level++) {
                current.getLocationInWindow(at);
                out.append(level == 0 ? "" : " < ").append(current.getClass().getSimpleName())
                        .append('@').append(at[1]).append('+').append(current.getHeight()).append(" pt=").append(current.getPaddingTop());
                current = current.getParent() instanceof View ? (View) current.getParent() : null;
            }
            return out.toString();
        }

        private void releaseUnderlay() {
            for (java.util.Map.Entry<View, int[]> entry : pads.entrySet()) unpad(entry.getKey(), entry.getValue());
            pads.clear();
            for (java.util.Map.Entry<View, int[]> entry : frosted.entrySet()) {
                View view = entry.getKey();
                LIFTED_TOP.remove(view);
                if (view.getPaddingTop() == 0)
                    setPaddingTop(view, entry.getValue()[0]);
            }
            frosted.clear();
            dividerGuard.restore();
            restoreReplica();
            for (java.util.Map.Entry<View, Drawable> entry : masks.entrySet()) {
                View mask = entry.getKey();
                if (mask.getBackground() == null) mask.setBackground(entry.getValue());
            }
            masks.clear();
            Activity activity = activityRef.get();
            if (statusOwned && activity != null && activity.getWindow() != null
                    && activity.getWindow().getStatusBarColor() == Color.TRANSPARENT)
                activity.getWindow().setStatusBarColor(statusColor);
            statusOwned = false; chatting = null;
            View body = trackedBody == null ? null : trackedBody.get();
            int latestBodyTop = trackedBodyTop == null ? 0 : trackedBodyTop[0];
            untrackWindowHeader();
            selfPaddingDepth++;
            selfOverlayDepth++;
            try {
                FloatingHeaderStyle.restoreWindowHeader(windowHeader);
            } finally {
                selfOverlayDepth--;
                selfPaddingDepth--;
            }
            if (body != null && latestBodyTop > 0 && body.getPaddingTop() != latestBodyTop
                    && windowHeader != null && body.getPaddingTop() == windowHeader.bodyTop) {
                setPaddingTop(body, latestBodyTop);
            }
            windowHeader = null;
            View bar = clearedBar == null ? null : clearedBar.get();
            View toolbar = toolbarRef.get();
            if (cards != null && cards.transparent(false) && toolbar != null) toolbar.invalidateOutline();
            if (bar != null && bar.getBackground() == null && barBackground != null) bar.setBackground(barBackground);
            clearedBar = null; barBackground = null;
            lastBarBottom = Integer.MIN_VALUE; nextScan = 0L; eager = 0; preDrawSkips = 0;
            pagerRef = underlayPage = null;
            finishReveal(toolbar);
            slideToolbar(toolbar, 0);
            if (cards != null) {
                cards.showPreview(toolbar, false);
                cards.preview.clear();
            }
            if (toolbar != null) toolbar.removeCallbacks(glassRetry);
        }

        /**
         * The tab title ("微信(3)", "通讯录", "发现") is hidden on every first-level page: the
         * floating cards replace it. It is made INVISIBLE, not GONE: the Toolbar keeps its layout
         * (no relayout per frame), and the left card, which only measures shown views, then
         * wraps the profile alone (or disappears when there is none).
         */
        private boolean syncTitle(View toolbar) {
            if (!hideTitle) {
                restoreTitles();
                return false;
            }
            List<TextView> titles = findTitles(toolbar);
            for (Iterator<Map.Entry<TextView, int[]>> it = hiddenTitles.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<TextView, int[]> entry = it.next();
                TextView prev = entry.getKey();
                if (!titles.contains(prev)) {
                    HIDDEN_TITLES.remove(prev);
                    if (prev.getVisibility() == View.INVISIBLE) setTitleVisibility(prev, entry.getValue()[0]);
                    it.remove();
                }
            }
            boolean mutated = false;
            for (TextView title : titles) {
                if (hideTitleView(title)) mutated = true;
            }
            return mutated;
        }

        private boolean hideTitleView(TextView title) {
            int current = title.getVisibility();
            int[] state = hiddenTitles.get(title);
            if (state == null) {
                state = new int[]{current};
                hiddenTitles.put(title, state);
            } else if (current != View.INVISIBLE) {
                state[0] = current;
            }
            HIDDEN_TITLES.put(title, state);
            if (current == View.VISIBLE) {
                setTitleVisibility(title, View.INVISIBLE);
                return true;
            }
            return false;
        }

        private void restoreTitles() {
            for (Map.Entry<TextView, int[]> entry : hiddenTitles.entrySet()) {
                TextView hidden = entry.getKey();
                HIDDEN_TITLES.remove(hidden);
                if (hidden.getVisibility() == View.INVISIBLE) setTitleVisibility(hidden, entry.getValue()[0]);
            }
            hiddenTitles.clear();
        }

        private List<TextView> findTitles(View toolbar) {
            List<TextView> found = new ArrayList<>();
            View profile = toolbar.findViewWithTag(PROFILE_TAG);
            ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(toolbar);
            for (int visited = 0; !queue.isEmpty() && visited < 160; visited++) {
                View view = queue.removeFirst();
                if (view == profile || isActionMenu(view)) continue;
                // Our own INVISIBLE title must still be found, so isShown() is not checked here.
                if (view instanceof TextView && (view.getId() == android.R.id.text1 || view.getParent() == toolbar)) {
                    found.add((TextView) view);
                    continue;
                }
                if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                }
            }
            return found;
        }

        private static boolean isChatsTitle(CharSequence value) {
            if (value == null) return false;
            String text = value.toString().trim();
            if (text.isEmpty()) return false;
            // "微信", "微信(3)", "微信(连接中)"; English UI "WeChat(3)"; or the user's own title.
            return text.startsWith("微信") || text.startsWith("WeChat")
                    || (!customTitle.isEmpty() && text.equals(customTitle));
        }

        void dispose() {
            if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
            observer = null;
            restoreTitles();
            releaseUnderlay();
            View toolbar = toolbarRef.get();
            if (activeToolbar == toolbar) activeToolbar = null;
            if (cards != null) {
                cards.stop();
                if (toolbar != null && toolbar.getBackground() == cards) toolbar.setBackground(cards.original());
                cards = null;
                log("已还原");
            }
            for (ClipState clip : clips) clip.restore();
            clips.clear();
        }
    }

    private static final class ClipState {
        final ViewGroup view; final boolean clip, padding;
        ClipState(ViewGroup view) {
            this.view = view;
            clip = view.getClipChildren();
            padding = view.getClipToPadding();
        }
        void release() {
            if (view.getClipChildren()) view.setClipChildren(false);
            if (view.getClipToPadding()) view.setClipToPadding(false);
        }
        void restore() {
            if (!view.getClipChildren() && clip) view.setClipChildren(true);
            if (!view.getClipToPadding() && padding) view.setClipToPadding(true);
        }
    }

    /**
     * The Toolbar's background: the native background first, then the two cards. Padding,
     * outline and state come from the native background so the Toolbar's layout never changes.
     */
    static final class Cards extends Drawable implements Drawable.Callback {
        private static final int OUTER_MARGIN_DP = 12;
        private final ChatGlassSurface glass;
        private final LiquidGlassDecoration leftShadow = new LiquidGlassDecoration();
        private final List<LiquidGlassDecoration> rightShadows = new ArrayList<>();
        final FloatingButtonPress.Group press = new FloatingButtonPress.Group();
        final List<RectF> rightButtons = new ArrayList<>();
        private final List<RectF> nextButtons = new ArrayList<>();
        private final List<View> rightActionViews = new ArrayList<>();
        private final List<View> nextActionViews = new ArrayList<>();
        private final Set<View> activeShifts = new HashSet<>(), activeIcons = new HashSet<>(), livePress = new HashSet<>();
        private final ArrayDeque<View> actionQueue = new ArrayDeque<>();
        private final List<ActionSlot> actionSlots = new ArrayList<>();
        private final WeakHashMap<View, IconShift> shiftedIcons = new WeakHashMap<>();
        private final WeakHashMap<View, ViewShift> shiftedViews = new WeakHashMap<>();
        private final WeakHashMap<View, Boolean> knownActions = new WeakHashMap<>();
        final RectF left = new RectF(), right = new RectF();
        private final RectF nextLeft = new RectF(), nextRight = new RectF();
        private final float density;
        private Drawable original;
        private int mode = ChatGlassSurface.PLAIN, blur;
        private String configured;
        /** The page content runs under the bar: skip the native background (and its outline shadow). */
        private boolean transparent;
        /** Progressive blur band behind the status bar and the cards ({@link ProgressiveTopBlur}). */
        private final ProgressiveTopBlur band = new ProgressiveTopBlur();
        private boolean progressive;
        /** Backdrop owner for the band while the cards themselves are plain (no card sampler runs). */
        private ChatGlassSurface bandBackdrop;
        private View wallpaperSource;
        private final int[] hostAt = new int[2], barAt = new int[2];
        private WeakReference<View> hiddenUpIndicator;
        private float hiddenUpIndicatorAlpha = 1f;

        Cards(View toolbar) {
            glass = new ChatGlassSurface(toolbar).material("home_top");
            density = toolbar.getResources().getDisplayMetrics().density;
        }

        Drawable original() { return original; }

        void wrap(Drawable background) {
            if (background == this) return;
            if (original != null) original.setCallback(null);
            original = background;
            if (original != null) { original.setCallback(this); original.setBounds(getBounds()); original.setState(getState()); }
        }

        void material(int mode, int blur) {
            this.mode = mode; this.blur = blur; configured = null;
            if (mode != ChatGlassSurface.PLAIN) releaseBandBackdrop();
        }

        void progressive(boolean value) {
            if (progressive == value) return;
            progressive = value;
            if (!value) { band.release(); releaseBandBackdrop(); }
            invalidateSelf();
        }

        private void releaseBandBackdrop() {
            if (bandBackdrop != null) { bandBackdrop.stop(); bandBackdrop = null; }
        }

        /** True when it changed. */
        boolean transparent(boolean value) {
            if (transparent == value) return false;
            transparent = value; invalidateSelf();
            return true;
        }

        void stop() {
            press.clear(); rightActionViews.clear(); nextActionViews.clear();
            glass.stop(); leftShadow.release(); band.release(); releaseBandBackdrop();
            for (LiquidGlassDecoration shadow : rightShadows) shadow.release();
            restoreShiftedIcons();
            restoreShiftedViews();
            restoreUpIndicator();
            knownActions.clear();
        }

        /** No card content at all: the bar of a page with its own full-height header ("我"). */
        boolean empty() { return left.isEmpty() && right.isEmpty(); }
        final HomeActionPreview preview = new HomeActionPreview();
        private View previewContent;
        private float contentAlpha;

        void showPreview(View toolbar, boolean requested) {
            // WeChat can keep drawing the outgoing GONE row during its animation.
            // Switch the complete row and its snapshot together, including live icons.
            View row = requested && preview.fits(toolbar) ? toolbar.findViewById(HOST_ACTION_ROW) : null;
            if (row != null && row.getParent() != toolbar) row = null;
            if (previewContent != row) {
                if (previewContent != null && previewContent.getTransitionAlpha() == 0f)
                    previewContent.setTransitionAlpha(contentAlpha);
                previewContent = row;
                if (row != null) contentAlpha = row.getTransitionAlpha();
                preview.visible = row != null;
                invalidateSelf();
            }
            if (row != null && row.getTransitionAlpha() != 0f) row.setTransitionAlpha(0f);
        }

        /** Re-sample the backdrop now (the bar came back to rest after the host moved it). */
        void refreshGlass() {
            glass.refresh();
            if (bandBackdrop != null) bandBackdrop.refresh();
            invalidateSelf();
        }

        String describe() {
            return "left=" + Math.round(left.left) + ".." + Math.round(left.right)
                    + " right=" + Math.round(right.left) + ".." + Math.round(right.right)
                    + " height=" + Math.round(Math.max(left.height(), right.height()));
        }

        /** Recomputes both cards from the live views; true when they moved. */
        boolean layout(View toolbar) {
            int width = toolbar.getWidth(), height = toolbar.getHeight();
            nextLeft.setEmpty(); nextRight.setEmpty();
            nextButtons.clear();
            nextActionViews.clear();
            if (width > 0 && height > 0) {
                float top = toolbar.getPaddingTop(), bottom = height - toolbar.getPaddingBottom();
                float available = Math.max(0f, bottom - top);
                float cardHeight = Math.min(available - 8f * density, 52f * density);
                float centerY = (top + bottom) / 2f;
                if (cardHeight >= 28f * density) {
                    float edge = Math.round(OUTER_MARGIN_DP * density);
                    float targetLeft = edge, targetRight = width - edge;
                    View profile = toolbar.findViewWithTag(PROFILE_TAG);
                    View shownProfile = profile != null && profile.isShown() ? profile : null;
                    syncUpIndicator(toolbar, shownProfile != null);
                    View titleView = findVisibleTitle(toolbar, width, profile);
                    // Left card: profile and title in one card. Either may be missing (profile off,
                    // title hidden by the host), then the card wraps whichever is there.
                    RectF content = shownProfile != null ? profileExtent(toolbar, shownProfile) : null;
                    RectF titleRun = titleView == null ? null : extent(toolbar, titleView, true);
                    if (titleRun != null && !titleRun.isEmpty()) {
                        if (content == null) content = titleRun; else content.union(titleRun);
                    }
                    // Both cards share one height (and so one corner radius): the taller of the
                    // default and the left content, never taller than the bar.
                    if (content != null && !content.isEmpty())
                        cardHeight = Math.min(available, Math.max(cardHeight, content.height() + 8f * density));
                    activeShifts.clear();
                    View firstRightAction = actions(toolbar, profile, titleView, width, centerY, cardHeight,
                            targetLeft, targetRight, activeShifts);
                    if (content != null && !content.isEmpty()) {
                        float rawLeft = content.left - 8f * density;
                        float rawRight = content.right + 14f * density;
                        float centerGap = 8f * density, minEdge = 8f * density;
                        float maxRight = nextRight.isEmpty() ? targetRight : nextRight.left - centerGap;
                        float shift = targetLeft - rawLeft;
                        if (rawRight + shift > maxRight) shift = Math.min(shift, maxRight - rawRight);
                        if (rawLeft + shift < minEdge) shift = Math.max(shift, minEdge - rawLeft);
                        if (shownProfile != null) {
                            shiftView(shiftOwner(toolbar, shownProfile, firstRightAction, null),
                                    shift, toolbar, activeShifts);
                        }
                        if (titleView != null) {
                            shiftView(shiftOwner(toolbar, titleView, firstRightAction, null),
                                    shift, toolbar, activeShifts);
                        }
                        nextLeft.set(rawLeft + shift, centerY - cardHeight / 2f,
                                rawRight + shift, centerY + cardHeight / 2f);
                        clampX(nextLeft, minEdge, maxRight);
                        if (nextLeft.width() < nextLeft.height()) nextLeft.setEmpty();
                    }
                    restoreInactiveShifts(activeShifts);
                    activeShifts.clear();
                    activeIcons.clear();
                    livePress.clear();
                    actionSlots.clear();
                    actionQueue.clear();
                } else {
                    restoreShiftedIcons();
                    restoreShiftedViews();
                    restoreUpIndicator();
                    press.clear();
                }
            } else {
                restoreShiftedIcons();
                restoreShiftedViews();
                restoreUpIndicator();
                press.clear();
            }
            rightActionViews.clear();
            rightActionViews.addAll(nextActionViews);
            if (nextLeft.equals(left) && nextRight.equals(right)
                    && nextButtons.equals(rightButtons)) return false;
            left.set(nextLeft); right.set(nextRight);
            rightButtons.clear(); rightButtons.addAll(nextButtons);
            while (rightShadows.size() < rightButtons.size()) rightShadows.add(new LiquidGlassDecoration());
            while (rightShadows.size() > rightButtons.size()) rightShadows.remove(rightShadows.size() - 1).release();
            return true;
        }

        /** Compose draws the avatar and labels itself. Its only native child can be the 18dp status icon. */
        private RectF profileExtent(View toolbar, View profile) {
            if (profile.getWidth() <= 0 || profile.getHeight() <= 0) return null;
            if (profile.findViewWithTag(SidePanelComposeBridge.TAG) == null) {
                RectF content = extent(toolbar, profile, true);
                if (content != null) return content;
            }
            // Trim the wrap-content row's outer padding and keep a centered band around the avatar.
            RectF box = unshiftedBounds(toolbar, profile);
            float half = 18f * density, centerY = box.centerY();
            RectF run = new RectF(box.left + 16f * density, Math.max(box.top, centerY - half),
                    box.right - 10f * density, Math.min(box.bottom, centerY + half));
            return run.width() > 0f && run.height() > 0f ? run : null;
        }

        /** Keep equal-sized circles aligned with {@code targetRight} and translate action owners & icons to match. */
        private View actions(View toolbar, View profile, View titleView, int width, float centerY, float cardHeight,
                             float targetLeft, float targetRight, Set<View> activeShifts) {
            List<ActionSlot> slots = actionSlots;
            slots.clear();
            ArrayDeque<View> queue = actionQueue;
            queue.clear(); queue.add(toolbar);
            for (int visited = 0; !queue.isEmpty() && visited < 160; visited++) {
                View view = queue.removeFirst();
                if (view == profile || view == titleView || !view.isShown()
                        || view.getWidth() <= 0 || view.getHeight() <= 0
                        || effectiveAlpha(toolbar, view) <= 0.01f) continue;
                boolean actionCandidate = view != toolbar
                        && (view.isClickable() || knownActions.containsKey(view))
                        && view.getWidth() <= width * 0.35f;
                if (actionCandidate) {
                    View icon = firstIcon(view);
                    if (view.isClickable() || icon != null) {
                        RectF b = unshiftedBounds(toolbar, view);
                        if (b.centerX() > width * 0.55f) {
                            if (view.isClickable()) knownActions.put(view, Boolean.TRUE);
                            slots.add(new ActionSlot(b, view, icon));
                        }
                        continue; // an action's own children are part of it
                    }
                }
                if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                }
            }
            if (slots.isEmpty()) {
                collectRightIconSlots(toolbar, profile, titleView, width, slots);
            }
            slots.sort((a, b) -> Float.compare(a.anchor.centerX(), b.anchor.centerX()));
            float minCenterGap = 16f * density;
            for (int i = 1; i < slots.size(); ) {
                ActionSlot prev = slots.get(i - 1), curr = slots.get(i);
                if (curr.anchor.centerX() - prev.anchor.centerX() < minCenterGap) {
                    boolean keepCurr = (prev.icon == null && curr.icon != null)
                            || (!prev.action.isClickable() && curr.action.isClickable() && curr.icon != null);
                    if (keepCurr) slots.set(i - 1, curr);
                    slots.remove(i);
                } else {
                    i++;
                }
            }
            if (slots.isEmpty()) { restoreShiftedIcons(); press.clear(); return null; }

            float gap = Math.max(2f, Math.round(density * 2f));
            float span = slots.get(slots.size() - 1).anchor.centerX() - slots.get(0).anchor.centerX();
            float radius = cardHeight / 2f;
            radius = Math.min(radius, (targetRight - targetLeft - span) / 2f);
            for (int i = 1; i < slots.size(); i++) {
                radius = Math.min(radius, (slots.get(i).anchor.centerX() - slots.get(i - 1).anchor.centerX() - gap) / 2f);
            }
            if (radius < 12f * density) { restoreShiftedIcons(); press.clear(); return null; }

            float groupDx = (targetRight - radius) - slots.get(slots.size() - 1).anchor.centerX();
            for (int i = 0; i < slots.size(); i++) {
                shiftView(shiftOwner(toolbar, slots.get(i).action, profile, titleView), groupDx, toolbar, activeShifts);
            }

            activeIcons.clear();
            livePress.clear();
            boolean dark = SettingsTheme.isDark(toolbar.getContext());
            for (int i = 0; i < slots.size(); i++) {
                ActionSlot slot = slots.get(i);
                float x = slot.anchor.centerX() + groupDx;
                RectF circle = new RectF(x - radius, centerY - radius, x + radius, centerY + radius);
                if (nextRight.isEmpty()) nextRight.set(circle); else nextRight.union(circle);
                nextButtons.add(circle);
                nextActionViews.add(slot.action);
                View bound = press.bind(toolbar, slot.action, circle, radius, dark, this::invalidateSelf);
                if (bound != null) livePress.add(bound);
                View icon = slot.icon;
                if (icon != null && icon != slot.action) {
                    activeIcons.add(icon);
                    IconShift shift = shiftedIcons.get(icon);
                    if (shift == null) {
                        shift = new IconShift(icon, toolbar);
                        shiftedIcons.put(icon, shift);
                    }
                    shift.align(toolbar, circle);
                }
            }
            press.prune(livePress);
            for (Iterator<Map.Entry<View, IconShift>> it = shiftedIcons.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<View, IconShift> entry = it.next();
                if (!activeIcons.contains(entry.getKey())) {
                    entry.getValue().restore();
                    it.remove();
                }
            }
            return slots.get(0).action;
        }

        private void collectRightIconSlots(View toolbar, View profile, View titleView,
                                           int width, List<ActionSlot> slots) {
            ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(toolbar);
            for (int visited = 0; !queue.isEmpty() && visited < 160; visited++) {
                View view = queue.removeFirst();
                if (view == profile || view == titleView || !view.isShown()
                        || view.getWidth() <= 0 || view.getHeight() <= 0
                        || effectiveAlpha(toolbar, view) <= 0.01f) continue;
                if (view instanceof ImageView && ((ImageView) view).getDrawable() != null
                        && view.getWidth() <= width * 0.35f) {
                    RectF iconBounds = unshiftedBounds(toolbar, view);
                    if (iconBounds.centerX() > width * 0.55f) {
                        View action = iconOwner(toolbar, view, profile, titleView, width);
                        RectF anchor = action == view ? iconBounds : unshiftedBounds(toolbar, action);
                        slots.add(new ActionSlot(new RectF(anchor), action, view));
                    }
                    continue;
                }
                if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                }
            }
        }

        private static View iconOwner(View toolbar, View icon, View profile, View titleView, int width) {
            View owner = icon;
            for (int depth = 0; depth < 2; depth++) {
                if (!(owner.getParent() instanceof View)) break;
                View parent = (View) owner.getParent();
                if (parent == toolbar || contains(parent, profile) || contains(parent, titleView)
                        || parent.getWidth() > width * 0.35f || countIcons(parent) != 1) break;
                owner = parent;
            }
            return owner;
        }

        private static int countIcons(View root) {
            if (root instanceof ImageView && ((ImageView) root).getDrawable() != null) return 1;
            if (!(root instanceof ViewGroup)) return 0;
            ViewGroup group = (ViewGroup) root;
            int total = 0;
            for (int i = 0; i < group.getChildCount() && total <= 2; i++) total += countIcons(group.getChildAt(i));
            return total;
        }

        private static float effectiveAlpha(View toolbar, View view) {
            float alpha = 1f;
            for (View current = view; current != null && current != toolbar;
                 current = current.getParent() instanceof View ? (View) current.getParent() : null) {
                alpha *= current.getAlpha();
                if (alpha <= 0.01f) return 0f;
            }
            return alpha;
        }

        private void shiftView(View view, float tx, View toolbar, Set<View> activeShifts) {
            if (view == null || view == toolbar || !activeShifts.add(view)) return;
            ViewShift shift = shiftedViews.get(view);
            if (shift == null) {
                shift = new ViewShift(view, toolbar);
                shiftedViews.put(view, shift);
            }
            shift.apply(tx);
        }

        private void restoreInactiveShifts(Set<View> activeShifts) {
            for (Iterator<Map.Entry<View, ViewShift>> it = shiftedViews.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<View, ViewShift> entry = it.next();
                if (!activeShifts.contains(entry.getKey())) {
                    entry.getValue().restore();
                    it.remove();
                }
            }
        }

        private void restoreShiftedViews() {
            for (ViewShift shift : shiftedViews.values()) shift.restore();
            shiftedViews.clear();
        }

        private void syncUpIndicator(View toolbar, boolean hide) {
            if (!hide) {
                restoreUpIndicator();
                return;
            }
            int id = toolbar.getResources().getIdentifier(
                    "actionbar_up_indicator", "id", toolbar.getContext().getPackageName());
            if (id == 0) {
                id = toolbar.getResources().getIdentifier("actionbar_up_indicator", "id", "com.tencent.mm");
            }
            View indicator = id == 0 ? null : toolbar.findViewById(id);
            if (indicator == null) {
                restoreUpIndicator();
                return;
            }
            View previous = hiddenUpIndicator == null ? null : hiddenUpIndicator.get();
            if (previous != indicator) {
                restoreUpIndicator();
                hiddenUpIndicator = new WeakReference<>(indicator);
                hiddenUpIndicatorAlpha = indicator.getAlpha();
            } else if (indicator.getAlpha() > 0f) {
                hiddenUpIndicatorAlpha = indicator.getAlpha();
            }
            if (indicator.getAlpha() != 0f) {
                indicator.setAlpha(0f);
            }
        }

        private void restoreUpIndicator() {
            View previous = hiddenUpIndicator == null ? null : hiddenUpIndicator.get();
            if (previous != null) {
                if (previous.getAlpha() == 0f) {
                    previous.setAlpha(hiddenUpIndicatorAlpha);
                }
                hiddenUpIndicator = null;
            }
        }

        private float ownedShiftX(View toolbar, View view) {
            float total = 0f;
            for (View current = view; current != null && current != toolbar;
                 current = current.getParent() instanceof View ? (View) current.getParent() : null) {
                ViewShift shift = shiftedViews.get(current);
                if (shift != null) total += shift.appliedTx;
            }
            return total;
        }

        private RectF unshiftedBounds(View toolbar, View view) {
            RectF rect = bounds(toolbar, view);
            float shift = ownedShiftX(toolbar, view);
            if (shift != 0f) rect.offset(-shift, 0f);
            return rect;
        }

        private static View shiftOwner(View toolbar, View target, View excludeA, View excludeB) {
            View owner = target;
            for (View parent = target.getParent() instanceof View ? (View) target.getParent() : null;
                 parent != null && parent != toolbar;
                 parent = parent.getParent() instanceof View ? (View) parent.getParent() : null) {
                if (contains(parent, excludeA) || contains(parent, excludeB)) break;
                owner = parent;
            }
            return owner;
        }

        private static boolean contains(View ancestor, View target) {
            if (ancestor == null || target == null) return false;
            for (View current = target; current != null;
                 current = current.getParent() instanceof View ? (View) current.getParent() : null) {
                if (current == ancestor) return true;
            }
            return false;
        }

        private void restoreShiftedIcons() {
            for (IconShift shift : shiftedIcons.values()) shift.restore();
            shiftedIcons.clear();
        }

        private static final class ActionSlot {
            final RectF anchor; final View action, icon;
            ActionSlot(RectF anchor, View action, View icon) {
                this.anchor = anchor; this.action = action; this.icon = icon;
            }
        }

        private static final class ViewShift {
            final View view;
            float originalTx, appliedTx;
            final List<ClipState> clips = new ArrayList<>();
            ViewShift(View view, View toolbar) {
                this.view = view;
                originalTx = appliedTx = view.getTranslationX();
                for (View current = view.getParent() instanceof View ? (View) view.getParent() : null;
                     current != null && current != toolbar;
                     current = current.getParent() instanceof View ? (View) current.getParent() : null) {
                    if (current instanceof ViewGroup) {
                        ClipState state = new ClipState((ViewGroup) current);
                        state.release();
                        clips.add(state);
                    }
                }
            }
            void apply(float tx) {
                for (ClipState state : clips) state.release();
                float cur = view.getTranslationX();
                if (Math.abs(cur - appliedTx) >= 0.1f) originalTx = cur;
                if (Math.abs(tx - cur) > 0.25f) {
                    view.setTranslationX(tx);
                    appliedTx = tx;
                } else {
                    appliedTx = cur;
                }
            }
            void restore() {
                if (Math.abs(view.getTranslationX() - appliedTx) < 0.1f) view.setTranslationX(originalTx);
                for (ClipState state : clips) state.restore();
                clips.clear();
            }
        }

        private static final class IconShift {
            final View icon;
            float originalTx, appliedTx, originalTy, appliedTy;
            final List<ClipState> clips = new ArrayList<>();
            IconShift(View icon, View toolbar) {
                this.icon = icon;
                originalTx = appliedTx = icon.getTranslationX();
                originalTy = appliedTy = icon.getTranslationY();
                for (View current = icon.getParent() instanceof View ? (View) icon.getParent() : null;
                     current != null && current != toolbar;
                     current = current.getParent() instanceof View ? (View) current.getParent() : null) {
                    if (current instanceof ViewGroup) {
                        ClipState state = new ClipState((ViewGroup) current);
                        state.release();
                        clips.add(state);
                    }
                }
            }
            void align(View toolbar, RectF circle) {
                for (ClipState state : clips) state.release();
                RectF ib = bounds(toolbar, icon);
                float visX = ib.left + icon.getPaddingLeft()
                        + (ib.width() - icon.getPaddingLeft() - icon.getPaddingRight()) / 2f;
                float visY = ib.top + icon.getPaddingTop()
                        + (ib.height() - icon.getPaddingTop() - icon.getPaddingBottom()) / 2f;
                float curTx = icon.getTranslationX();
                if (curTx != appliedTx) originalTx = curTx;
                float dx = circle.centerX() - visX;
                if (Math.abs(dx) > 0.25f) {
                    float nextTx = curTx + dx;
                    icon.setTranslationX(nextTx);
                    appliedTx = nextTx;
                } else {
                    appliedTx = curTx;
                }
                float curTy = icon.getTranslationY();
                if (curTy != appliedTy) originalTy = curTy;
                float dy = circle.centerY() - visY;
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
                for (ClipState state : clips) state.restore();
                clips.clear();
            }
        }

        private static View firstIcon(View root) {
            if (root instanceof ImageView && ((ImageView) root).getDrawable() != null) return root;
            if (!(root instanceof ViewGroup)) return null;
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                View icon = firstIcon(group.getChildAt(i));
                if (icon != null) return icon;
            }
            return null;
        }

        /** The native title ("微信(1)", "通讯录"…), when it is compact text; never inside {@code skip}. */
        private View findVisibleTitle(View toolbar, int width, View skip) {
            ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(toolbar);
            for (int visited = 0; !queue.isEmpty() && visited < 160; visited++) {
                View view = queue.removeFirst();
                if (view == skip || !view.isShown()) continue;
                if (view.getId() == android.R.id.text1 && view instanceof TextView) {
                    RectF text = extent(toolbar, view, true);
                    return text != null && text.width() < width * 0.6f ? view : null;
                }
                if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                }
            }
            return null;
        }

        /** Union of the visible images and the actual text runs under {@code root}. */
        private RectF extent(View toolbar, View root, boolean unshifted) {
            RectF union = new RectF();
            ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(root);
            for (int visited = 0; !queue.isEmpty() && visited < 64; visited++) {
                View view = queue.removeFirst();
                if (!view.isShown() || view.getWidth() <= 0 || view.getHeight() <= 0) continue;
                RectF part = null;
                if (view instanceof TextView) part = textRun(toolbar, (TextView) view, unshifted);
                else if (view instanceof ImageView && ((ImageView) view).getDrawable() != null) {
                    part = unshifted ? unshiftedBounds(toolbar, view) : bounds(toolbar, view);
                }
                if (part != null && !part.isEmpty()) { if (union.isEmpty()) union.set(part); else union.union(part); }
                if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                }
            }
            return union.isEmpty() ? null : union;
        }

        /** The laid-out text, not the TextView box (which may be match_parent). */
        private RectF textRun(View toolbar, TextView text, boolean unshifted) {
            CharSequence value = text.getText();
            if (value == null || value.length() == 0) return null;
            RectF box = unshifted ? unshiftedBounds(toolbar, text) : bounds(toolbar, text);
            Layout layout = text.getLayout();
            if (layout == null || layout.getLineCount() == 0) return box;
            float start = Float.MAX_VALUE, end = -Float.MAX_VALUE;
            for (int i = 0; i < layout.getLineCount(); i++) {
                start = Math.min(start, layout.getLineLeft(i));
                end = Math.max(end, layout.getLineRight(i));
            }
            float offset = text.getTotalPaddingLeft() - text.getScrollX();
            return new RectF(box.left + offset + start, box.top, Math.min(box.right, box.left + offset + end), box.bottom);
        }

        private static RectF bounds(View toolbar, View view) {
            float x = 0f, y = 0f;
            View current = view;
            for (int depth = 0; current != null && current != toolbar && depth < 32; depth++) {
                ViewParent parent = current.getParent();
                if (!(parent instanceof View)) break;
                View parentView = (View) parent;
                x += current.getLeft() + current.getTranslationX() - parentView.getScrollX();
                y += current.getTop() + current.getTranslationY() - parentView.getScrollY();
                current = parentView;
            }
            if (current == toolbar) {
                return new RectF(x, y, x + view.getWidth(), y + view.getHeight());
            }
            int[] origin = new int[2], at = new int[2];
            toolbar.getLocationInWindow(origin); view.getLocationInWindow(at);
            FloatingButtonPress.unscale(toolbar, view, at);
            float wx = at[0] - origin[0], wy = at[1] - origin[1];
            return new RectF(wx, wy, wx + view.getWidth(), wy + view.getHeight());
        }

        private static void clampX(RectF rect, float min, float max) {
            if (rect.isEmpty()) return;
            rect.left = Math.max(min, rect.left);
            rect.right = Math.min(max, rect.right);
            if (rect.right <= rect.left) rect.setEmpty();
        }

        @Override public void draw(Canvas canvas) {
            View host = glassHost();
            View wallpaper = host == null || empty() && !preview.visible ? null : FeedCards.wallpaper(host);
            if (wallpaper != wallpaperSource) {
                wallpaperSource = wallpaper;
                glass.backdrop(wallpaper, wallpaper);
            }
            if (wallpaper != null) FeedCards.drawWallpaper(canvas, host, wallpaper, true);
            else if (original != null && !transparent) original.draw(canvas);
            boolean dark = host != null && SettingsTheme.isDark(host.getContext());
            // The "我" page has no cards and its own header image up to the window top: no band.
            if (wallpaper == null && transparent && progressive && host != null && !empty()) drawBand(canvas, host, dark);
            if (preview.visible) {
                preview.draw(canvas);
                return;
            }
            if (empty()) return;
            float radius = Math.max(left.height(), right.height()) / 2f;
            String signature = mode + ":" + blur + ":" + dark + ":" + radius;
            if (!signature.equals(configured)) {
                glass.configure(dark ? 0xFF242424 : 0xFFF7F7F7, radius, density, dark, mode, blur);
                configured = signature;
            }
            card(canvas, leftShadow, left, dark);
            for (int i = 0; i < rightButtons.size(); i++) {
                RectF rect = rightButtons.get(i);
                View action = i < rightActionViews.size() ? rightActionViews.get(i) : null;
                float s = action != null ? press.scaleFor(action) : 1f;
                int save = s != 1f && !rect.isEmpty() ? canvas.save() : Integer.MIN_VALUE;
                if (save != Integer.MIN_VALUE) canvas.scale(s, s, rect.centerX(), rect.centerY());
                card(canvas, rightShadows.get(i), rect, dark);
                if (save != Integer.MIN_VALUE) canvas.restoreToCount(save);
            }
        }

        /**
         * The band spans from the window top (above this Toolbar, over the status bar: the bar's
         * ancestors no longer clip children) to {@link ProgressiveTopBlur#HEIGHT_FACTOR} times the
         * bar's bottom, under the cards. A pull on the list slides the bar down; the band fades
         * with it so the opening "最近" page is not covered by a band left mid-screen.
         */
        private void drawBand(Canvas canvas, View host, boolean dark) {
            View bar = host.getParent() instanceof View ? (View) host.getParent() : host;
            host.getLocationInWindow(hostAt);
            bar.getLocationInWindow(barAt);
            int top = -hostAt[1];
            int barBottom = barAt[1] + bar.getHeight() - hostAt[1];
            if (barBottom <= top) return;
            int bottom = top + Math.round((barBottom - top) * ProgressiveTopBlur.HEIGHT_FACTOR);
            float pulled = Math.abs(bar.getTranslationY()) / Math.max(1f, bar.getHeight());
            float alpha = Math.max(0f, 1f - pulled);
            band.draw(canvas, bandSampler(host), host.getWidth(), top, bottom, density, dark, alpha);
        }

        /** The card glass's own sampler when it runs; a private one while the cards are plain. */
        private ViewBackdropSampler bandSampler(View host) {
            if (mode != ChatGlassSurface.PLAIN) return glass.sharedSampler();
            if (bandBackdrop == null) {
                bandBackdrop = new ChatGlassSurface(host);
                bandBackdrop.configure(0, 0f, density, false, ChatGlassSurface.FROSTED, 0);
            }
            return bandBackdrop.sharedSampler();
        }

        private View glassHost() { return getCallback() instanceof View ? (View) getCallback() : null; }

        private void card(Canvas canvas, LiquidGlassDecoration shadow, RectF rect, boolean dark) {
            if (rect.isEmpty()) return;
            float radius = rect.height() / 2f;
            shadow.dropShadow(canvas, rect, radius, density, dark);
            glass.configure(dark ? 0xFF242424 : 0xFFF7F7F7, radius, density, dark, mode, blur);
            glass.setBounds((int) Math.floor(rect.left), (int) Math.floor(rect.top),
                    (int) Math.ceil(rect.right), (int) Math.ceil(rect.bottom));
            glass.draw(canvas);
        }

        @Override protected void onBoundsChange(Rect bounds) { if (original != null) original.setBounds(bounds); }
        @Override public boolean isStateful() { return original != null && original.isStateful(); }
        @Override protected boolean onStateChange(int[] state) { return original != null && original.setState(state); }
        @Override public boolean getPadding(Rect padding) {
            if (original != null) return original.getPadding(padding);
            padding.set(0, 0, 0, 0); return false;
        }
        @Override public void getOutline(Outline outline) {
            if (transparent) { outline.setEmpty(); return; }
            if (original != null) original.getOutline(outline); else super.getOutline(outline);
        }
        @Override public void setAlpha(int alpha) { if (original != null) original.setAlpha(alpha); }
        @Override public void setColorFilter(ColorFilter filter) { if (original != null) original.setColorFilter(filter); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }

        @Override public void invalidateDrawable(Drawable who) { invalidateSelf(); }
        @Override public void scheduleDrawable(Drawable who, Runnable what, long when) { scheduleSelf(what, when); }
        @Override public void unscheduleDrawable(Drawable who, Runnable what) { unscheduleSelf(what); }
    }
}
