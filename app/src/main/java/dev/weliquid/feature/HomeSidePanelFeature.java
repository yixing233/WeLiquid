package dev.weliquid.feature;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Outline;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.WexStore;

/**
 * LauncherUI 内抽屉浮层，行为参照 WeKit HomeSidePanel（GPL-3.0）。
 *
 * 抽屉不创建 Activity/Dialog：它与首页内容处于同一个 DecorView。拖动期间抽屉平移、
 * 遮罩渐显，首页内容同步缩放/位移并圆角裁剪；返回键优先关闭抽屉。
 */
public final class HomeSidePanelFeature {

    static final String KEY_ENABLED = "home_side_panel_enabled";

    /** Editing routes mirrored into the Compose snapshot; WeKit HomeSidePanelRoute subset. */
    static final String ROUTE_EDIT_HOME = "edit_home";
    static final String ROUTE_ADD_CARD = "add_card";
    static final String ROUTE_CARD_SETTINGS = "card_settings:";

    private static final String TAG = "WEX: 侧栏: ";
    private static final String LAUNCHER = "com.tencent.mm.ui.LauncherUI";
    private static final String CHAT = "com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout";
    private static final String TABS_ADAPTER = "com.tencent.mm.ui.MainTabUI$TabsAdapter";
    private static final String TASKBAR_VIEW = "com.tencent.mm.plugin.taskbar.ui.TaskBarView";
    private static final String MULTITASK_LIST = "com.tencent.mm.plugin.multitask.ui.panel.OverScrollMultiTaskRecyclerView";
    private static final String CONVERSATION_LIST = "com.tencent.mm.ui.conversation.ConversationListView";
    private static final int TREE_SCAN_LIMIT = 1024;
    /**
     * Width of the left-edge strip where a rightward swipe opens the drawer (was 32dp, then 56dp).
     * Vertical list scrolls starting here are still left alone by the 1.25 direction ratio.
     */
    static final int EDGE_DP = 96;
    private static final Object STATE_LOCK = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<Activity, DrawerSession> SESSIONS =
            new WeakHashMap<Activity, DrawerSession>();
    private static final WeakHashMap<Activity, Integer> SELECTED_PAGES =
            new WeakHashMap<Activity, Integer>();
    private static final WeakHashMap<Activity, Bundle> SAVED = new WeakHashMap<>();
    private static final WeakHashMap<Activity, Runnable> RESUMES = new WeakHashMap<>();
    private static final WeakHashMap<Class<?>, Method> LAUNCHER_CHATTING = new WeakHashMap<>();
    private static final WeakHashMap<Class<?>, Method> PAGER_ADAPTER = new WeakHashMap<>();
    private static final WeakHashMap<Class<?>, Method> PAGER_ITEM = new WeakHashMap<>();
    private static List<HomeSidePanelLayout.Card> layout;

    private HomeSidePanelFeature() {
    }

    public static void init() {
        reloadLayout();
        HomeSidePanelImagePicker.init();
        HomeSidePanelWallet.init();
        XC_MethodHook resumeHook = new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (param.thisObject instanceof Activity && !param.hasThrowable()) postResume((Activity) param.thisObject);
            }
        };
        XC_MethodHook pauseHook = new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof Activity)) return;
                Activity activity = (Activity) param.thisObject;
                cancelResume(activity);
                DrawerSession session = SESSIONS.get(activity);
                if (session != null) session.resumed(false);
            }
        };
        XposedBridge.hookAllMethods(Activity.class, "onResume", resumeHook);
        XposedBridge.hookAllMethods(Activity.class, "onPause", pauseHook);
        try {
            Class<?> launcher = Class.forName(LAUNCHER, false, HostTargetResolver.hostClassLoader());
            Method resume = inherited(launcher, "onResume"), pause = inherited(launcher, "onPause");
            if (resume.getDeclaringClass() != Activity.class) XposedBridge.hookMethod(resume, resumeHook);
            if (pause.getDeclaringClass() != Activity.class) XposedBridge.hookMethod(pause, pauseHook);
        } catch (ReflectiveOperationException | LinkageError error) {
            log("首页生命周期监听不可用 " + error.getClass().getSimpleName());
        }
        XposedBridge.hookAllMethods(Activity.class, "onSaveInstanceState", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                DrawerSession session = SESSIONS.get((Activity) param.thisObject);
                if (session != null && param.args.length > 0 && param.args[0] instanceof Bundle)
                    session.save((Bundle) param.args[0]);
            }
        });
        XposedBridge.hookAllMethods(Activity.class, "onCreate", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof Activity) || param.args.length == 0
                        || !(param.args[0] instanceof Bundle)) return;
                Activity activity = (Activity) param.thisObject;
                Bundle state = ((Bundle) param.args[0]).getBundle("mdl_home_side_panel");
                if (state != null && LAUNCHER.equals(activity.getClass().getName())) SAVED.put(activity, state);
            }
        });
        XposedBridge.hookAllMethods(Activity.class, "onDestroy", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                cancelResume((Activity) param.thisObject);
                DrawerSession session = SESSIONS.remove((Activity) param.thisObject);
                SELECTED_PAGES.remove((Activity) param.thisObject);
                SAVED.remove((Activity) param.thisObject);
                if (session != null) {
                    session.detach();
                }
            }
        });
        XposedBridge.hookAllMethods(Activity.class, "dispatchTouchEvent", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!(param.thisObject instanceof Activity) || param.args.length == 0
                        || !(param.args[0] instanceof MotionEvent)) {
                    return;
                }
                DrawerSession session = SESSIONS.get((Activity) param.thisObject);
                if (session != null && session.onTouch((MotionEvent) param.args[0])) {
                    param.setResult(Boolean.TRUE);
                }
            }
        });
        try {
            Class<?> adapter = Class.forName("com.tencent.mm.ui.MainTabUI$TabsAdapter", false,
                    HostTargetResolver.hostClassLoader());
            XposedBridge.hookAllMethods(adapter, "onPageSelected", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args.length == 0 || !(param.args[0] instanceof Integer)) return;
                    Activity activity = launcherActivity(); if (activity == null) return;
                    int page = (Integer) param.args[0]; SELECTED_PAGES.put(activity, page);
                    DrawerSession session = SESSIONS.get(activity);
                    if (page != 0 && session != null) session.close(false);
                }
            });
        } catch (Throwable error) { log("首页页签监听不可用 " + error.getClass().getSimpleName()); }
        XposedBridge.hookAllMethods(Activity.class, "moveTaskToBack", new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                DrawerSession session = SESSIONS.get((Activity) param.thisObject);
                if (session != null && session.consumeBack()) {
                    param.setResult(Boolean.TRUE);
                }
            }
        });
        log("LauncherUI 抽屉 Hook 已注册");
    }

    public static void open(Activity activity) {
        if (activity == null || !isEnabled()) {
            return;
        }
        Window window = activity.getWindow();
        View decor = window == null ? null : window.getDecorView();
        DrawerSession existing = SESSIONS.get(activity);
        if (!isFirstLevelHome(activity, decor, existing == null ? null : existing.overlay)) {
            return;
        }
        attach(activity);
        DrawerSession session = SESSIONS.get(activity);
        if (session != null) {
            session.open(true);
            log("抽屉已由头像点击打开");
        }
    }

    static void close(Activity activity) {
        DrawerSession session = activity == null ? null : SESSIONS.get(activity);
        if (session != null) session.close(false);
    }

    static boolean isEnabled() {
        try {
            return WexStore.INSTANCE.getBool(KEY_ENABLED, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static List<HomeSidePanelLayout.Card> loadLayout() {
        synchronized (STATE_LOCK) {
            if (layout == null) {
                reloadLayout();
            }
            return HomeSidePanelLayout.copy(layout);
        }
    }

    static void reloadLayout() {
        synchronized (STATE_LOCK) {
            try {
                String stored = WexStore.INSTANCE.getString(HomeSidePanelLayout.KEY_LAYOUT, "");
                List<HomeSidePanelLayout.Card> loaded = stored == null || stored.trim().length() == 0
                        ? HomeSidePanelLayout.defaults() : HomeSidePanelLayout.decode(stored);
                migrateLegacyWeather(loaded);
                layout = loaded;
            } catch (Throwable error) {
                log("布局解析失败；保留原配置 " + error.getClass().getSimpleName());
                if (layout == null) layout = HomeSidePanelLayout.defaults();
            }
        }
    }

    /** A weather card that stored a bare location code follows the located position instead. */
    private static void migrateLegacyWeather(List<HomeSidePanelLayout.Card> cards) {
        for (HomeSidePanelLayout.Card card : cards) {
            if (card.type == HomeSidePanelLayout.CardType.WEATHER && WeatherLocation.isLegacyCode(card.weatherCity))
                card.weatherCity = WeatherLocation.CURRENT;
        }
    }

    static boolean saveLayout(List<HomeSidePanelLayout.Card> next) {
        String encoded;
        try {
            HomeSidePanelLayout.validate(next);
            encoded = HomeSidePanelLayout.encode(next);
            WexStore.INSTANCE.putString(HomeSidePanelLayout.KEY_LAYOUT, encoded);
            String confirmed = WexStore.INSTANCE.getString(HomeSidePanelLayout.KEY_LAYOUT, "");
            if (!encoded.equals(confirmed)) throw new IllegalStateException("Layout write was not confirmed");
            List<HomeSidePanelLayout.Card> decoded = HomeSidePanelLayout.decode(confirmed);
            synchronized (STATE_LOCK) { layout = decoded; }
        } catch (Throwable error) {
            log("布局保存失败；草稿未生效 " + error.getClass().getSimpleName());
            return false;
        }
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                for (DrawerSession session : new ArrayList<DrawerSession>(SESSIONS.values())) {
                    session.rebuild();
                }
            }
        });
        return true;
    }

    static void refreshOpenDrawers() {
        MAIN.post(() -> {
            for (DrawerSession session : new ArrayList<DrawerSession>(SESSIONS.values())) {
                if (session.progress > 0f) session.updateSnapshot();
            }
        });
    }

    private static Activity launcherActivity() {
        for (Activity activity : new ArrayList<Activity>(SESSIONS.keySet())) {
            if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) return activity;
        }
        return null;
    }

    static boolean isFirstLevelHome(Activity activity, View decor, View ignoredOverlay) {
        if (activity == null || !LAUNCHER.equals(activity.getClass().getName())
                || activity.isFinishing() || activity.isDestroyed() || !isEnabled()) {
            return false;
        }
        return !hasNonFirstLevelState(activity, decor, ignoredOverlay);
    }

    static boolean hasNonFirstLevelState(Activity activity, View decor, View ignoredOverlay) {
        Integer page = SELECTED_PAGES.get(activity);
        if (page != null && page != 0) return true;
        if (Boolean.TRUE.equals(chatForeground(activity))) return true;
        if (decor == null) return false;
        boolean decorAttached = decor.isAttachedToWindow();
        Rect bounds = new Rect();
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(decor);
        for (int visited = 0; !queue.isEmpty() && visited < TREE_SCAN_LIMIT; visited++) {
            View view = queue.removeFirst();
            if (view == ignoredOverlay) continue;
            if (view.getVisibility() != View.VISIBLE || view.getAlpha() <= 0f) continue;
            String name = view.getClass().getName();
            if (CHAT.equals(name)) {
                if (isViewVisiblyPresented(view, decorAttached, bounds)) return true;
                continue;
            }
            if (TASKBAR_VIEW.equals(name)) {
                if (isExpandedTaskBar(view, decor, decorAttached, bounds)) return true;
                continue;
            }
            if (MULTITASK_LIST.equals(name)) {
                if (HomeSidePanelMultiTask.isExpandedMultiTask(view, decor, decorAttached, bounds)) return true;
                continue;
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                if (name.contains("ViewPager") && isOffFirstTab(group, decorAttached)) {
                    return true;
                }
                if (isType(view.getClass(), "android.widget.AbsListView")) {
                    if (CONVERSATION_LIST.equals(name)) {
                        int count = Math.min(3, group.getChildCount());
                        for (int i = 0; i < count; i++) {
                            View child = group.getChildAt(i);
                            if (child != null && child.getClass().getName().contains("TaskBar")) {
                                queue.addLast(child);
                            }
                        }
                    }
                    continue;
                }
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                }
            }
        }
        return !queue.isEmpty();
    }

    private static boolean isViewVisiblyPresented(View view, boolean decorAttached, Rect bounds) {
        if (decorAttached) {
            return view.isAttachedToWindow() && view.getGlobalVisibleRect(bounds);
        }
        return view.getWidth() > 0 && view.getHeight() > 0;
    }

    private static boolean isExpandedTaskBar(View view, View decor, boolean decorAttached, Rect bounds) {
        if (!isViewVisiblyPresented(view, decorAttached, bounds)) return false;
        int decorHeight = decor.getHeight();
        int visibleHeight = decorAttached ? (bounds.bottom - bounds.top) : view.getHeight();
        return decorHeight > 0 ? visibleHeight >= decorHeight / 3 : visibleHeight > 0;
    }

    private static Boolean chatForeground(Activity activity) {
        Method method = cachedMethod(LAUNCHER_CHATTING, activity.getClass(), "e7", boolean.class);
        if (method == null) return null;
        try {
            Object value = method.invoke(activity);
            return value instanceof Boolean ? (Boolean) value : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean isOffFirstTab(ViewGroup pager, boolean decorAttached) {
        Method adapterMethod = cachedMethod(PAGER_ADAPTER, pager.getClass(), "getAdapter", null);
        if (adapterMethod == null) return false;
        try {
            Object adapter = adapterMethod.invoke(pager);
            if (adapter == null || !TABS_ADAPTER.equals(adapter.getClass().getName())) {
                return false;
            }
            if (decorAttached && !pager.isShown()) return true;
            Method itemMethod = cachedMethod(PAGER_ITEM, pager.getClass(), "getCurrentItem", int.class);
            if (itemMethod == null) return false;
            Object current = itemMethod.invoke(pager);
            return current instanceof Integer && (Integer) current != 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Method cachedMethod(WeakHashMap<Class<?>, Method> cache, Class<?> type,
                                      String name, Class<?> requiredReturnType) {
        synchronized (cache) {
            if (cache.containsKey(type)) return cache.get(type);
        }
        Method resolved = null;
        try {
            Method candidate = type.getMethod(name);
            if (requiredReturnType == null || candidate.getReturnType() == requiredReturnType) {
                resolved = candidate;
            }
        } catch (Throwable ignored) { }
        synchronized (cache) {
            cache.put(type, resolved);
        }
        return resolved;
    }

    private static boolean isType(Class<?> type, String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            if (name.equals(current.getName())) return true;
        }
        return false;
    }

    private static Method inherited(Class<?> type, String name) throws NoSuchMethodException {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try { Method method=current.getDeclaredMethod(name);method.setAccessible(true);return method; }
            catch (NoSuchMethodException ignored) { }
        }
        throw new NoSuchMethodException(name);
    }

    private static void postResume(Activity activity) {
        if (activity == null || !LAUNCHER.equals(activity.getClass().getName())) return;
        cancelResume(activity);
        WeakReference<Activity> owner = new WeakReference<>(activity);
        Runnable resume = new Runnable() {
            @Override public void run() {
                Activity target = owner.get();
                if (target == null || RESUMES.get(target) != this) return;
                RESUMES.remove(target);
                if (target.isFinishing() || target.isDestroyed()) return;
                // Base Activity's after-hook may still be inside the host's super.onResume().
                attach(target);
                DrawerSession session = SESSIONS.get(target);
                if (session != null) session.resumed(true);
            }
        };
        RESUMES.put(activity, resume);
        MAIN.post(resume);
    }

    private static void cancelResume(Activity activity) {
        Runnable resume = RESUMES.remove(activity);
        if (resume != null) MAIN.removeCallbacks(resume);
    }

    private static void attach(Activity activity) {
        if (activity == null || !LAUNCHER.equals(activity.getClass().getName())
                || activity.isFinishing() || activity.isDestroyed() || !isEnabled()) {
            return;
        }
        DrawerSession current = SESSIONS.get(activity);
        if (current != null && current.attached()) {
            return;
        }
        try {
            Window window = activity.getWindow();
            if (window == null || !(window.getDecorView() instanceof FrameLayout)) {
                log("LauncherUI DecorView 不是 FrameLayout");
                return;
            }
            FrameLayout decor = (FrameLayout) window.getDecorView();
            View content = findContent(decor);
            if (content == null) {
                log("LauncherUI 未找到可变换内容");
                return;
            }
            DrawerSession session = new DrawerSession(activity, decor, content);
            session.attach();
            SESSIONS.put(activity, session);
            log("抽屉已挂载到 LauncherUI DecorView");
        } catch (Throwable error) {
            log("抽屉挂载失败 " + error.getClass().getSimpleName() + ": " + error.getMessage());
        }
    }

    private static View findContent(FrameLayout decor) {
        for (int i = 0; i < decor.getChildCount(); i++) {
            View child = decor.getChildAt(i);
            if (child.getId() == android.R.id.content || child instanceof ViewGroup) {
                return child;
            }
        }
        return null;
    }

    private static final class DrawerSession {
        final Activity activity;
        final FrameLayout decor;
        final View content;
        final FrameLayout overlay;
        final View dim;
        final FrameLayout drawer;
        final ProgressOutline outline = new ProgressOutline();
        final Set<String> editorImportedAssets = new java.util.HashSet<>();
        final Map<String, Boolean> walletMasks = new LinkedHashMap<>();
        final Runnable dataChanged = this::updateSnapshot;
        final Runnable awaitIdentity = new Runnable() {
            @Override public void run() {
                if (!subscribed || detached || progress <= 0f || ++identityAttempts > 12) return;
                SelfProfile.refresh(false);
                TextStatusBridge.refresh(false);
                if (!SelfProfile.hasAny()) MAIN.postDelayed(this, 500);
            }
        };
        final HomeSidePanelSnapshot.Images images;
        final WeatherPlaceController weatherPlaces;
        View compose;
        Bundle composeState;
        List<HomeSidePanelLayout.Card> displayCards = new ArrayList<>();
        List<HomeSidePanelLayout.Card> editorDraft;
        HomeSidePanelMultiTask.State multiTask = HomeSidePanelMultiTask.State.EMPTY;
        /** Editing UI route driven by Java snapshots: edit_home / add_card / card_settings:<id>. */
        String editorRoute = ROUTE_EDIT_HOME;
        Set<String> originalAssets;
        boolean activityResumed = true;
        boolean subscribed;
        boolean detached;
        boolean updating;
        boolean bridgeResumed;
        boolean bridgeFailed;
        boolean closing;
        int identityAttempts;
        ValueAnimator animator;
        float progress;
        float downX;
        float downY;
        float downProgress;
        boolean tracking;
        boolean dragging;
        boolean composeGesture;
        float lastTouchX;
        float velocityX;
        long lastTouchTime;
        int drawerWidth;
        /** Finger velocity for the release decision/settle speed (replaces the two-sample estimate). */
        VelocityTracker velocity;
        /** The settle animation the finger caught on ACTION_DOWN, resumed if no drag follows. */
        boolean caught;
        float caughtTarget;
        float animatingTo;
        /** close() had already started when this drag began; reopening must restore subscriptions. */
        boolean dragWasClosing;
        /** True while the synthetic ACTION_CANCEL is being sent to the views. DecorView routes it
         *  back through Activity.dispatchTouchEvent (our own hook); without this guard the hook
         *  treated it as the finger lifting and ended the drag after a single frame. */
        boolean injectingCancel;
        /** The current gesture became a drawer drag, so its release must not count as a dim tap. */
        boolean gestureDragged;
        /** Finger position at ACTION_DOWN; fling distance is measured from here, not the re-anchor. */
        float gestureStartX;
        /** "Draft kept" notice shown once per editing session. */
        boolean draftKeptNotified;

        DrawerSession(Activity activity, FrameLayout decor, View content) {
            this.activity = activity;
            this.weatherPlaces = new WeatherPlaceController(activity, this::updateSnapshot, (id, config) -> {
                HomeSidePanelLayout.Card latest = card(id);
                if (latest != null && latest.type == HomeSidePanelLayout.CardType.WEATHER && editorDraft != null && !detached) {
                    latest.weatherCity = config;
                    refreshEditingSnapshot();
                }
            });
            this.decor = decor;
            this.content = content;
            overlay = new FrameLayout(activity);
            overlay.setClipChildren(false);
            overlay.setClipToPadding(false);
            overlay.setVisibility(View.GONE);

            dim = new View(activity);
            dim.setBackgroundColor(0xFF000000);
            dim.setAlpha(0f);
            dim.setClickable(true);
            dim.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    // A swipe across the dim area is a drag, not a tap: it is settled by the drag itself.
                    if (gestureDragged) return;
                    close(true);
                }
            });
            overlay.addView(dim, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

            images = new HomeSidePanelSnapshot.Images(activity, dataChanged);
            composeState = SAVED.remove(activity);

            // Compose's original LazyColumn owns display scrolling and all editor pages.
            drawer = new FrameLayout(activity);
            drawer.setClickable(true);
            GradientDrawable background = new GradientDrawable();
            background.setColor(SettingsTheme.page(LucideIcons.isDark()));
            background.setCornerRadii(new float[]{0, 0, dp(activity, 24), dp(activity, 24),
                    dp(activity, 24), dp(activity, 24), 0, 0});
            drawer.setBackground(background);
            drawer.setElevation(dp(activity, 12));
            drawerWidth = Math.min(dp(activity, 400),
                    Math.max(dp(activity, 280), activity.getResources().getDisplayMetrics().widthPixels
                            - dp(activity, 48)));
            overlay.addView(drawer, new FrameLayout.LayoutParams(
                    drawerWidth, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));
        }

        void attach() {
            content.setOutlineProvider(outline);
            content.setClipToOutline(true);
            decor.setClipChildren(false);
            decor.setClipToPadding(false);
            decor.addView(overlay, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            applyProgress(0f);
            displayCards = HomeSidePanelFeature.loadLayout();
        }

        boolean attached() {
            return overlay.getParent() == decor;
        }

        void detach() {
            if (detached) return;
            if (animator != null) animator.cancel();
            discardEditor();
            applyProgress(0f);
            detached = true;
            unsubscribe();
            if (compose != null) {
                saveCompose();
                try { SidePanelComposeBridge.dispose(compose); }
                catch (RuntimeException | LinkageError error) { bridgeError("释放", error); }
                compose = null;
            }
            images.close();
            content.setClipToOutline(false);
            if (overlay.getParent() == decor) decor.removeView(overlay);
        }

        /** A layout/data refresh updates the original Compose state, never its view/scroll owner. */
        void rebuild() {
            displayCards = HomeSidePanelFeature.loadLayout();
            walletMasks.keySet().retainAll(cardIds(displayCards));
            if (editorDraft != null || progress <= 0f) return;
            showDisplay();
        }

        void updateSnapshot() {
            if (Looper.myLooper() != Looper.getMainLooper()) { MAIN.post(dataChanged); return; }
            if (detached || updating || compose == null
                    || activity.isFinishing() || activity.isDestroyed()) return;
            updating = true;
            try {
                if (!closing && activityResumed && progress > 0f) {
                    weatherPlaces.ensureCurrent(editorDraft == null ? displayCards : editorDraft, false);
                    multiTask = editorDraft == null
                            ? HomeSidePanelMultiTask.capture(activity)
                            : HomeSidePanelMultiTask.State.EMPTY;
                } else {
                    multiTask = HomeSidePanelMultiTask.State.EMPTY;
                }
                if (editorDraft != null) {
                    // Editing state: the draft (not the saved layout) feeds the Compose editor pages.
                    SidePanelComposeBridge.update(compose, weatherPlaces.decorate(HomeSidePanelSnapshot.build(true, true, editorRoute,
                            editorDraft, walletMasks, images.snapshot(editorDraft),
                            activityResumed && progress > 0f, HomeSidePanelMultiTask.State.EMPTY)), callbacks());
                } else {
                    SidePanelComposeBridge.update(compose, weatherPlaces.decorate(HomeSidePanelSnapshot.build(true, false, "",
                            displayCards, walletMasks, images.snapshot(displayCards),
                            activityResumed && progress > 0f, multiTask)), callbacks());
                }
            } catch (RuntimeException | LinkageError error) { bridgeError("更新", error); }
            finally { updating = false; }
        }

        private void showDisplay() {
            if (detached || activity.isFinishing() || activity.isDestroyed()) return;
            if (compose == null && !bridgeFailed) {
                updating = true;
                try {
                    multiTask = (!closing && activityResumed && progress > 0f && editorDraft == null)
                            ? HomeSidePanelMultiTask.capture(activity)
                            : HomeSidePanelMultiTask.State.EMPTY;
                    compose = SidePanelComposeBridge.build(activity, composeState,
                            weatherPlaces.decorate(HomeSidePanelSnapshot.build(true, false, "", displayCards, walletMasks,
                                    images.snapshot(displayCards), activityResumed && progress > 0f, multiTask)), callbacks());
                    drawer.removeAllViews();
                    drawer.addView(compose, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    composeState = null;
                } catch (RuntimeException | LinkageError error) {
                    bridgeFailed = true;
                    bridgeError("创建", error);
                    TextView unavailable = editorButton("侧栏组件不可用，请重启微信");
                    drawer.removeAllViews();
                    drawer.addView(unavailable, new FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                } finally { updating = false; }
            } else if (compose != null) {
                if (compose.getParent() != drawer) drawer.addView(compose, new FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                compose.setVisibility(View.VISIBLE);
                updateSnapshot();
            }
            syncLifecycle();
        }

        private SidePanelComposeBridge.Callbacks callbacks() {
            Map<String, Runnable> actions = new LinkedHashMap<>();
            actions.put("open_profile", () -> { close(false); ProfileView.openPersonalProfile(activity); });
            actions.put("open_status", () -> TextStatusBridge.open(activity));
            actions.put("refresh_status", () -> TextStatusBridge.refresh(true));
            actions.put("open_settings", () -> { close(false); ProfileView.openSettings(activity); });
            actions.put("open_panel", () -> open(true));
            actions.put("close_panel", () -> close(true));
            actions.put("enter_edit", () -> enterEditor(null));
            actions.put("gesture_start", () -> { composeGesture = true; tracking = false; });
            actions.put("gesture_end", () -> composeGesture = false);
            actions.put("save_edit", this::saveEditor);
            actions.put("discard_edit", () -> { discardEditor(); rebuild(); });
            actions.put("add_card", () -> enterEditor(ROUTE_ADD_CARD));
            actions.put("scan", () -> HomeSidePanelActions.run(activity, HomeSidePanelLayout.ActionKind.SCAN));
            actions.put("payment_code", this::openPaymentCode);
            actions.put("open_floating_windows", () -> { close(false); HomeSidePanelMultiTask.openPanel(activity); });
            final HomeSidePanelMultiTask.State capturedMultiTask = editorDraft == null
                    ? multiTask : HomeSidePanelMultiTask.State.EMPTY;
            for (HomeSidePanelMultiTask.Item item : capturedMultiTask.items) {
                final int itemIndex = item.index;
                actions.put("open_floating_window:" + itemIndex,
                        () -> { close(false); HomeSidePanelMultiTask.openItem(activity, capturedMultiTask, itemIndex); });
            }
            List<HomeSidePanelLayout.Card> cards = editorDraft == null ? displayCards : editorDraft;
            if (editorDraft != null) {
                // Add-card page: one callback per card type carrying the serial name.
                for (HomeSidePanelLayout.CardType type : HomeSidePanelLayout.CardType.values()) {
                    if (!canAddEditorCard(type)) continue;
                    final String serialName = type.serialName;
                    actions.put("add_card:" + serialName, () -> addEditorCard(serialName));
                }
            }
            for (HomeSidePanelLayout.Card card : cards) {
                final String id = card.id;
                actions.put("delete:" + id, () -> deleteEditorCard(id));
                actions.put("card_settings:" + id, () -> enterEditor(ROUTE_CARD_SETTINGS + id));
                if (editorDraft != null) {
                    for (int index = 0; index < cards.size(); index++) {
                        final int destination = index;
                        actions.put("move_card:" + id + ":" + index, () -> moveEditorCard(id, destination));
                    }
                }
                switch (card.type) {
                    case DATE_TIME:
                        actions.put("update_lunar:" + id, () -> {
                            HomeSidePanelLayout.Card latest = card(id);
                            if (latest != null && editorDraft != null) {
                                latest.showLunarCalendar = !latest.showLunarCalendar;
                                refreshEditingSnapshot();
                            }
                        });
                        break;
                    case WALLET:
                        actions.put("update_wallet_mask:" + id, () -> {
                            HomeSidePanelLayout.Card latest = card(id);
                            if (latest != null && editorDraft != null) {
                                latest.hideWalletBalance = !latest.hideWalletBalance;
                                refreshEditingSnapshot();
                            }
                        });
                        actions.put("toggle_wallet:" + id, () -> toggleWallet(id));
                        break;
                    case WEATHER:
                        actions.put("locate_weather:" + id, () -> {
                            if (weatherEditorOpen(id)) weatherPlaces.locate(id);
                        });
                        actions.put("search_weather_city:" + id, SidePanelComposeBridge.input(input -> {
                            if (weatherEditorOpen(id)) weatherPlaces.search(id, input.getString("query", ""));
                        }));
                        actions.put("select_weather_city:" + id, SidePanelComposeBridge.input(input -> {
                            if (weatherEditorOpen(id)) weatherPlaces.choose(id, input.getString("token", ""), input.getInt("index", -1));
                        }));
                        actions.put("refresh_weather:" + id, () -> {
                            HomeSidePanelLayout.Card latest = card(id);
                            if (latest != null) {
                                if (WeatherLocation.usesCurrent(latest.weatherCity) && WeatherLocation.needsFix()) {
                                    weatherPlaces.ensureCurrent(java.util.Collections.singletonList(latest), true);
                                    updateSnapshot();
                                } else HomeSidePanelData.refreshWeather(latest);
                            }
                        });
                        break;
                    case HITOKOTO:
                        actions.put("update_hitokoto_settings:" + id, HitokotoInput.pending(activity, settings -> {
                            HomeSidePanelLayout.Card latest = card(id);
                            if (latest != null && editorDraft != null) {
                                latest.hitokotoCategories = settings.categories;
                                latest.hitokotoMinLength = settings.minLength;
                                latest.hitokotoMaxLength = settings.maxLength;
                                latest.showHitokotoSource = settings.showSource;
                                latest.showHitokotoAuthor = settings.showAuthor;
                                refreshEditingSnapshot();
                            }
                        }));
                        actions.put("refresh_hitokoto:" + id, () -> {
                            HomeSidePanelLayout.Card latest = card(id);
                            if (latest != null) HomeSidePanelData.refreshHitokoto(latest);
                        });
                        break;
                    case IMAGE:
                        // Image picking belongs to editing (WeKit image_enter_edit semantics);
                        // display mode shows the "enter edit mode to select" hint instead.
                        if (editorDraft != null) {
                            actions.put("select_image:" + id, () -> selectImage(id));
                            // image_height:<id>:<dp> and image_scale:<id>:<mode> were documented in the
                            // bridge contract but never registered; the card badge/resize handle and the
                            // image settings page depend on them.
                            for (int h = HomeSidePanelLayout.IMAGE_MIN_HEIGHT_DP; h <= HomeSidePanelLayout.IMAGE_MAX_HEIGHT_DP;
                                 h += HomeSidePanelLayout.IMAGE_HEIGHT_STEP_DP) {
                                final int height = h;
                                actions.put("image_height:" + id + ":" + height, () -> updateEditorImage(id, height, null));
                            }
                            for (final String mode : HomeSidePanelLayout.IMAGE_SCALE_MODES) {
                                actions.put("image_scale:" + id + ":" + mode, () -> updateEditorImage(id, null, mode));
                            }
                        }
                        break;
                    case HORIZONTAL_ACTIONS:
                    case VERTICAL_ACTIONS:
                        for (HomeSidePanelLayout.Action action : card.actions) {
                            final String actionId = action.id;
                            actions.put("run:" + id + ":" + actionId, () -> runAction(id, actionId));
                        }
                        if (editorDraft != null) {
                            // The edit-home "+" tile opens this card's settings page (add / order / delete).
                            actions.put("add_action:" + id, () -> enterEditor(ROUTE_CARD_SETTINGS + id));
                            for (final HomeSidePanelLayout.ActionKind kind : HomeSidePanelLayout.ActionKind.values()) {
                                actions.put("add_action:" + id + ":" + kind.name(), () -> addEditorAction(id, kind));
                            }
                            final int count = card.actions.size();
                            for (HomeSidePanelLayout.Action action : card.actions) {
                                final String actionId = action.id;
                                actions.put("delete_action:" + id + ":" + actionId, () -> deleteEditorAction(id, actionId));
                                for (int index = 0; index < count; index++) {
                                    final int destination = index;
                                    actions.put("move_action:" + id + ":" + actionId + ":" + index,
                                            () -> moveEditorAction(id, actionId, destination));
                                }
                            }
                        }
                        break;
                    default:
                        break;
                }
            }
            return new SidePanelComposeBridge.Callbacks(actions);
        }

        /** Re-emit the editing snapshot after a draft mutation, without leaving edit mode. */
        private void refreshEditingSnapshot() {
            if (editorDraft == null) return;
            updateSnapshot();
        }

        private HomeSidePanelLayout.Card card(String id) {
            for (HomeSidePanelLayout.Card card : editorDraft == null ? displayCards : editorDraft)
                if (card.id.equals(id)) return card;
            return null;
        }

        private void runAction(String id, String actionId) {
            HomeSidePanelLayout.Card card = card(id);
            if (card == null || editorDraft != null) return;
            for (HomeSidePanelLayout.Action action : card.actions) {
                if (action.id.equals(actionId)) { HomeSidePanelActions.run(activity, action.kind); return; }
            }
        }

        private void toggleWallet(String id) {
            HomeSidePanelLayout.Card card = card(id);
            if (card == null || editorDraft != null || !card.hideWalletBalance) return;
            Boolean current = walletMasks.get(id);
            walletMasks.put(id, current != null && !current);
            updateSnapshot();
        }

        private void openPaymentCode() {
            close(false);
            // Only native navigation, following WeKit's existing payment-code page/fallback.
            for (String page : new String[]{"com.tencent.mm.plugin.offline.ui.WalletOfflineCoinPurseUI",
                    "com.tencent.mm.plugin.mall.ui.MallIndexUIv2"}) {
                try { activity.startActivity(new Intent().setClassName(activity.getPackageName(), page)); return; }
                catch (ActivityNotFoundException ignored) { }
                catch (RuntimeException error) { break; }
            }
            ImagePicker.INSTANCE.toast(activity, "收付款页面不可用");
        }

        /** Enter (or re-enter) editing at a route: null → edit_home; add_card; card_settings:<id>.
         *  The Compose root stays visible and re-renders the editor pages from snapshots. */
        private void enterEditor(String route) {
            if (editorDraft == null) showEditor(HomeSidePanelFeature.loadLayout());
            if (editorDraft == null) return;
            String next = route == null ? ROUTE_EDIT_HOME : route;
            if (!next.equals(editorRoute) && editorRoute.startsWith(ROUTE_CARD_SETTINGS))
                weatherPlaces.cancelCard(editorRoute.substring(ROUTE_CARD_SETTINGS.length()));
            editorRoute = next;
            updateSnapshot();
        }

        private boolean weatherEditorOpen(String id) {
            return !closing && !detached && activityResumed && editorDraft != null && card(id) != null
                    && (ROUTE_CARD_SETTINGS + id).equals(editorRoute);
        }

        /** add_card:<serialName> appends a default card of that type to the draft. */
        private void addEditorCard(String serialName) {
            if (editorDraft == null) showEditor(HomeSidePanelFeature.loadLayout());
            if (editorDraft == null) return;
            HomeSidePanelLayout.CardType type;
            try {
                type = HomeSidePanelLayout.CardType.from(serialName);
            } catch (IllegalArgumentException error) { return; }
            if (!canAddEditorCard(type)) return;
            HomeSidePanelLayout.Card added = HomeSidePanelLayout.card(type, false);
            if (type == HomeSidePanelLayout.CardType.WEATHER && added.weatherCity == null) added.weatherCity = WeatherLocation.CURRENT;
            editorDraft.add(added);
            editorRoute = ROUTE_EDIT_HOME;
            updateSnapshot();
        }

        private boolean canAddEditorCard(HomeSidePanelLayout.CardType type) {
            if (editorDraft == null) return false;
            for (HomeSidePanelLayout.Card card : editorDraft) if (card.type == type) return false;
            return true;
        }

        private void deleteEditorCard(String id) {
            if (editorDraft == null) return;
            HomeSidePanelLayout.Card target = card(id);
            if (target != null) {
                weatherPlaces.cancelCard(id);
                editorDraft.remove(target);
                if (ROUTE_CARD_SETTINGS.equals(editorRoute) || editorRoute.startsWith(ROUTE_CARD_SETTINGS)) editorRoute = ROUTE_EDIT_HOME;
                updateSnapshot();
            }
        }

        private void updateEditorImage(String id, Integer heightDp, String scaleMode) {
            if (editorDraft == null) return;
            HomeSidePanelLayout.Card target = card(id);
            if (target == null || target.type != HomeSidePanelLayout.CardType.IMAGE) return;
            if (heightDp != null) target.imageHeightDp = heightDp;
            if (scaleMode != null) target.imageScaleMode = scaleMode;
            refreshEditingSnapshot();
        }

        private boolean isActionCard(HomeSidePanelLayout.Card card) {
            return card != null && (card.type == HomeSidePanelLayout.CardType.HORIZONTAL_ACTIONS
                    || card.type == HomeSidePanelLayout.CardType.VERTICAL_ACTIONS);
        }

        private int actionIndex(HomeSidePanelLayout.Card card, String actionId) {
            for (int i = 0; i < card.actions.size(); i++) if (card.actions.get(i).id.equals(actionId)) return i;
            return -1;
        }

        private void addEditorAction(String id, HomeSidePanelLayout.ActionKind kind) {
            if (editorDraft == null) return;
            HomeSidePanelLayout.Card target = card(id);
            if (!isActionCard(target)) return;
            target.actions.add(HomeSidePanelLayout.action(kind));
            refreshEditingSnapshot();
        }

        private void deleteEditorAction(String id, String actionId) {
            if (editorDraft == null) return;
            HomeSidePanelLayout.Card target = card(id);
            if (!isActionCard(target)) return;
            int index = actionIndex(target, actionId);
            if (index < 0) return;
            target.actions.remove(index);
            refreshEditingSnapshot();
        }

        private void moveEditorAction(String id, String actionId, int destination) {
            if (editorDraft == null) return;
            HomeSidePanelLayout.Card target = card(id);
            if (!isActionCard(target) || destination < 0 || destination >= target.actions.size()) return;
            int source = actionIndex(target, actionId);
            if (source < 0 || source == destination) return;
            target.actions.add(destination, target.actions.remove(source));
            refreshEditingSnapshot();
        }

        private void moveEditorCard(String id, int destination) {
            if (editorDraft == null || destination < 0 || destination >= editorDraft.size()) return;
            HomeSidePanelLayout.Card target = card(id);
            int source = editorDraft.indexOf(target);
            if (source < 0 || source == destination) return;
            editorDraft.remove(source);
            editorDraft.add(destination, target);
            refreshEditingSnapshot();
        }

        private void selectImage(String id) {
            if (editorDraft == null) return;
            HomeSidePanelLayout.Card target = card(id);
            if (target == null || target.type != HomeSidePanelLayout.CardType.IMAGE) return;
            final List<HomeSidePanelLayout.Card> draft = editorDraft;
            HomeSidePanelImagePicker.pick(activity, value -> {
                if (value instanceof String) {
                    String asset = (String) value;
                    if (!detached && editorDraft == draft && draft.contains(target)) {
                        editorImportedAssets.add(asset);
                        target.imageAssetId = asset;
                        updateSnapshot();
                    } else removeDraftAsset(asset);
                } else ImagePicker.INSTANCE.toast(activity, "图片无效或超出限制");
                return null;
            });
        }

        private void saveEditor() {
            if (editorDraft == null) return;
            if (!HomeSidePanelFeature.saveLayout(editorDraft)) {
                Toast.makeText(activity, "侧栏布局保存失败，原布局未改变", Toast.LENGTH_SHORT).show();
                return;
            }
            // Do not delete previously saved user images. Only newly imported, unused draft assets are ours.
            cleanupOrphanAssets(originalAssets, imageAssets(editorDraft));
            editorDraft = null; originalAssets = null;
            weatherPlaces.cancel();
            walletMasks.clear();
            rebuild();
        }

        /** The draft differs from the saved layout (order, ids, settings or an imported image). */
        private boolean editorDirty() {
            return editorDraft != null
                    && !HomeSidePanelLayout.sameLayout(editorDraft, HomeSidePanelFeature.loadLayout());
        }

        private void notifyDraftKept() {
            if (draftKeptNotified) return;
            draftKeptNotified = true;
            Toast.makeText(activity, "侧栏编辑未保存，已保留，再次打开可继续", Toast.LENGTH_SHORT).show();
        }

        private void discardEditor() {
            composeGesture = false;
            weatherPlaces.cancel();
            if (editorDraft == null) return;
            cleanupDraftAssets(editorDraft, originalAssets);
            editorDraft = null; originalAssets = null;
        }

        private Set<String> cardIds(List<HomeSidePanelLayout.Card> cards) {
            Set<String> result = new java.util.HashSet<>();
            for (HomeSidePanelLayout.Card card : cards) result.add(card.id);
            return result;
        }

        private void subscribe() {
            if (subscribed || detached) return;
            subscribed = true;
            identityAttempts = 0;
            SelfProfile.subscribe(dataChanged);
            TextStatusBridge.subscribe(dataChanged);
            MAIN.post(awaitIdentity);
        }

        private void unsubscribe() {
            weatherPlaces.cancel();
            MAIN.removeCallbacks(awaitIdentity);
            MAIN.removeCallbacks(dataChanged);
            SelfProfile.unsubscribe(dataChanged);
            TextStatusBridge.unsubscribe(dataChanged);
            subscribed = false;
            // TextStatusBridge.subscribe enqueues registration even on MAIN. Remove a pending registration
            // after it runs too, unless this owner has already opened/subscribed again in that queue turn.
            MAIN.post(() -> { if (!subscribed || detached) TextStatusBridge.unsubscribe(dataChanged); });
        }

        void resumed(boolean value) {
            if (!value) { composeGesture = false; tracking = false; dragging = false; caught = false; releaseVelocity(); }
            activityResumed = value;
            if (value && !detached && progress > 0f && hasNonFirstLevelState(activity, decor, overlay)) {
                close(false);
                return;
            }
            if (value && progress > 0f) subscribe(); else unsubscribe();
            syncLifecycle();
            if (value && progress > 0f) updateSnapshot();
        }

        void save(Bundle out) {
            saveCompose();
            if (composeState != null) out.putBundle("mdl_home_side_panel", composeState);
        }

        private void saveCompose() {
            if (compose == null) return;
            Bundle saved = new Bundle();
            try { SidePanelComposeBridge.save(compose, saved); composeState = saved; }
            catch (RuntimeException | LinkageError error) { bridgeError("保存状态", error); }
        }

        private void syncLifecycle() {
            // Editor pages share this visible Compose root and need its frame clock
            // and callbacks just as the display page does.
            boolean resumed = !detached && !closing && activityResumed && progress > 0f;
            if (compose == null || bridgeResumed == resumed) return;
            try { SidePanelComposeBridge.lifecycle(compose, resumed); bridgeResumed = resumed; }
            catch (RuntimeException | LinkageError error) { bridgeError("生命周期", error); }
        }

        private void bridgeError(String operation, Throwable error) {
            // The exception message is the only way to tell a resource/visibility failure
            // from a payload/CreateView failure when the drawer shows its error text.
            log("组件" + operation + "失败 " + error.getClass().getSimpleName() + ": " + error.getMessage());
        }

        /** Begin an editing session: capture the draft, keep the Compose root rendering.
         *  All editor UI lives in Compose pages (edit_home / add_card / card_settings). */
        private void showEditor(final List<HomeSidePanelLayout.Card> draft) {
            editorImportedAssets.clear();
            draftKeptNotified = false;
            editorDraft = draft;
            originalAssets = imageAssets(draft);
            editorRoute = ROUTE_EDIT_HOME;
            if (compose == null) showDisplay();
            if (compose != null) compose.setVisibility(View.VISIBLE);
            syncLifecycle();
            updateSnapshot();
        }

        /** Draft-only re-emit after a per-field mutation; never re-captures the draft. */
        private void showEditor(final List<HomeSidePanelLayout.Card> draft, final java.util.Set<String> originalAssets) {
            if (editorDraft != draft) return;
            updateSnapshot();
        }

        private java.util.Set<String> imageAssets(List<HomeSidePanelLayout.Card> cards) {
            java.util.Set<String> ids=new java.util.HashSet<>();for(HomeSidePanelLayout.Card card:cards)if(card.type==HomeSidePanelLayout.CardType.IMAGE&&card.imageAssetId!=null)ids.add(card.imageAssetId);return ids;
        }
        private void cleanupDraftAssets(List<HomeSidePanelLayout.Card> draft,Set<String> original) {
            for(String id:new java.util.HashSet<>(editorImportedAssets)) removeDraftAsset(id);
            editorImportedAssets.clear();
        }
        private void cleanupOrphanAssets(Set<String> original,Set<String> current) {
            Set<String> unused=new java.util.HashSet<>(editorImportedAssets);
            unused.removeAll(current);
            for(String id:unused) removeDraftAsset(id);
            editorImportedAssets.clear();
        }
        private void removeDraftAsset(String id) {
            // Another drawer may have saved this imported asset while the picker callback was pending.
            if (!imageAssets(HomeSidePanelFeature.loadLayout()).contains(id)) HomeSidePanelImages.remove(activity,id);
        }

        private TextView editorButton(String text) {
            TextView view=new TextView(activity);view.setText(text);view.setTextSize(14f);view.setTextColor(SettingsTheme.sub(activity));
            view.setGravity(Gravity.CENTER);view.setPadding(dp(activity,10),dp(activity,8),dp(activity,10),dp(activity,8));return view;
        }

        boolean onTouch(MotionEvent event) {
            if (!LAUNCHER.equals(activity.getClass().getName())) {
                return false;
            }
            // Our own synthetic cancel coming back through the hook: let it reach the views untouched.
            if (injectingCancel) return false;
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                composeGesture = false;
                gestureDragged = false;
                downX = event.getRawX();
                downY = event.getRawY();
                gestureStartX = downX;
                // Catch a running open/close animation under the finger, like the edge drag does.
                caught = animator != null && animator.isRunning() && progress > 0f && progress < 1f;
                if (caught) {
                    caughtTarget = animatingTo;
                    animator.cancel();
                }
                downProgress = progress;
                boolean canOpen = downProgress <= 0f
                        && !detached && activityResumed
                        && downX <= dp(activity, EDGE_DP)
                        && isFirstLevelHome(activity, decor, overlay);
                tracking = downProgress > 0f || canOpen;
                dragging = false;
                releaseVelocity();
                if (tracking) velocity = VelocityTracker.obtain();
                trackVelocity(event);
                return false;
            }
            if (!tracking) {
                return false;
            }
            switch (action) {
                case MotionEvent.ACTION_MOVE: {
                    if (composeGesture) {
                        abandonTracking();
                        return false;
                    }
                    trackVelocity(event);
                    float dx = event.getRawX() - downX;
                    float dy = event.getRawY() - downY;
                    if (!dragging) {
                        if (Math.max(Math.abs(dx), Math.abs(dy)) <= touchSlop()) {
                            return false;
                        }
                        // Closing (leftward on an open drawer) accepts up to 45°; opening keeps the
                        // stricter ratio so vertical list scrolls near the edge are not stolen.
                        float ratio = downProgress > 0f && dx < 0f ? 1f : 1.25f;
                        if (Math.abs(dx) < Math.abs(dy) * ratio || downProgress == 0f && dx <= 0f) {
                            abandonTracking();
                            return false;
                        }
                        dragging = true;
                        gestureDragged = true;
                        caught = false;
                        if (animator != null) animator.cancel();
                        dragWasClosing = closing;
                        closing = false;
                        overlay.setVisibility(View.VISIBLE);
                        if (downProgress > 0f) {
                            // Re-anchor by the slop so the drawer does not jump by the slop distance
                            // when the drag is recognised; the rest of this move is applied at once.
                            downX += Math.signum(dx) * touchSlop();
                            downProgress = progress;
                            dx = event.getRawX() - downX;
                        }
                        MotionEvent cancel = MotionEvent.obtain(event.getDownTime(), event.getEventTime(),
                                MotionEvent.ACTION_CANCEL, event.getX(), event.getY(), event.getMetaState());
                        injectingCancel = true;
                        try {
                            decor.dispatchTouchEvent(cancel);
                        } finally {
                            injectingCancel = false;
                            cancel.recycle();
                        }
                    }
                    applyProgress(downProgress + dx / drawerWidth);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL: {
                    boolean consumed = dragging;
                    tracking = false;
                    dragging = false;
                    float vx = 0f;
                    if (velocity != null) {
                        trackVelocity(event);
                        velocity.computeCurrentVelocity(1000);
                        vx = velocity.getXVelocity();
                    }
                    releaseVelocity();
                    if (consumed) {
                        boolean open;
                        if (action == MotionEvent.ACTION_CANCEL) {
                            open = downProgress >= 0.5f;
                        } else {
                            boolean fling = Math.abs(vx) >= dp(activity, 400)
                                    && Math.abs(event.getRawX() - gestureStartX) >= touchSlop();
                            open = fling ? vx > 0f
                                    : downProgress >= 0.5f ? progress > 0.75f : progress >= 0.25f;
                        }
                        settle(open, open == (vx > 0f) ? vx : 0f);
                    } else if (caught) {
                        caught = false;
                        animateTo(caughtTarget);
                    }
                    return consumed;
                }
                default:
                    return dragging;
            }
        }

        private int touchSlop() {
            return ViewConfiguration.get(activity).getScaledTouchSlop();
        }

        private void trackVelocity(MotionEvent event) {
            if (velocity == null) return;
            // Raw coordinates: the drawer itself moves under the finger while dragging.
            MotionEvent copy = MotionEvent.obtain(event);
            try {
                copy.setLocation(event.getRawX(), event.getRawY());
                velocity.addMovement(copy);
            } finally {
                copy.recycle();
            }
        }

        private void releaseVelocity() {
            if (velocity != null) {
                velocity.recycle();
                velocity = null;
            }
        }

        /** Hand the gesture back to the page; a caught animation continues to where it was going. */
        private void abandonTracking() {
            tracking = false;
            releaseVelocity();
            if (caught) {
                caught = false;
                animateTo(caughtTarget);
            }
        }

        private void settle(boolean open, float velocityPx) {
            if (open && dragWasClosing) {
                // close() already unsubscribed and paused Compose; reopening restores both.
                if (activityResumed) subscribe();
                syncLifecycle();
                updateSnapshot();
            }
            dragWasClosing = false;
            animateTo(open ? 1f : 0f, velocityPx);
        }

        boolean consumeBack() {
            if (progress <= 0f && !tracking) {
                return false;
            }
            close(true);
            return true;
        }

        void open(boolean animated) {
            if (detached || activity.isFinishing() || activity.isDestroyed()) return;
            closing = false;
            // A single failed construction used to latch for the whole process, so the drawer
            // stayed dead until WeChat restarted; retry on every open instead.
            bridgeFailed = false;
            displayCards = HomeSidePanelFeature.loadLayout();
            if (editorDraft == null || compose == null) showDisplay();
            overlay.setVisibility(View.VISIBLE);
            if (activityResumed) subscribe();
            updateSnapshot();
            if (animated) {
                animateTo(1f);
            } else {
                applyProgress(1f);
            }
        }

        void close(boolean animated) {
            closing = true;
            saveCompose();
            // Closing never throws away edits: an unchanged draft is dropped as before, a changed one
            // is kept and the drawer reopens in the editor. Only Discard (or detach) removes it.
            if (!editorDirty()) discardEditor();
            walletMasks.clear();
            unsubscribe();
            syncLifecycle();
            if (animated) {
                animateTo(0f);
            } else {
                applyProgress(0f);
            }
        }

        private void animateTo(final float target) {
            animateTo(target, 0f);
        }

        /** Settle toward target; a release velocity continues at finger speed (Decelerate starts at 2x mean). */
        private void animateTo(final float target, float velocityPx) {
            if (target > 0f) closing = false;
            if (animator != null) {
                animator.cancel();
            }
            float distancePx = Math.abs(target - progress) * Math.max(1, drawerWidth);
            long duration;
            if (Math.abs(velocityPx) >= dp(activity, 400)) {
                duration = Math.round(2f * distancePx / Math.abs(velocityPx) * 1000f);
                duration = Math.max(90L, Math.min(260L, duration));
            } else {
                duration = Math.max(140L, Math.min(240L, Math.round(110f + 150f * distancePx / Math.max(1, drawerWidth))));
            }
            animatingTo = target;
            animator = ValueAnimator.ofFloat(progress, target);
            animator.setDuration(duration);
            animator.setInterpolator(new DecelerateInterpolator());
            animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                @Override
                public void onAnimationUpdate(ValueAnimator animation) {
                    applyProgress((Float) animation.getAnimatedValue());
                    if (target == 0f && progress <= 0.001f) {
                        overlay.setVisibility(View.GONE);
                    }
                }
            });
            animator.start();
        }

        private void applyProgress(float value) {
            float previous = progress;
            progress = Math.max(0f, Math.min(1f, value));
            if (progress > 0f) {
                overlay.setVisibility(View.VISIBLE);
                if (previous <= 0f) {
                    if (editorDraft == null || compose == null) showDisplay();
                    if (activityResumed) subscribe();
                    updateSnapshot();
                }
            } else {
                overlay.setVisibility(View.GONE);
                if (previous > 0f) {
                    saveCompose();
                    if (editorDirty()) notifyDraftKept(); else discardEditor();
                    walletMasks.clear();
                    unsubscribe();
                }
            }
            syncLifecycle();
            drawer.setTranslationX(-drawerWidth * (1f - progress));
            dim.setAlpha(0.32f * progress);
            dim.setVisibility(progress > 0f ? View.VISIBLE : View.GONE);

            // WeKit 的内容变换：轻微缩小、右移/下移、圆角随进度出现。
            float scale = 1f - 0.05f * progress;
            content.setPivotX(0f);
            content.setPivotY(content.getHeight() / 2f);
            content.setScaleX(scale);
            content.setScaleY(scale);
            content.setTranslationX(dp(activity, 7) * progress);
            content.setTranslationY(dp(activity, 8) * progress);
            outline.progress = progress;
            content.invalidateOutline();
        }
    }

    private static final class ProgressOutline extends ViewOutlineProvider {
        float progress;

        @Override
        public void getOutline(View view, Outline outline) {
            float radius = dp(view.getContext(), 28) * progress;
            outline.setRoundRect(0, 0, Math.max(1, view.getWidth()),
                    Math.max(1, view.getHeight()), radius);
        }
    }

    static int dp(Context context, float value) {
        return Math.max(1, Math.round(context.getResources().getDisplayMetrics().density * value));
    }

    private static void log(String message) {
        try {
            XposedBridge.log(TAG + message);
        } catch (Throwable ignored) {
        }
    }

    /** One-slot pending carrier for hitokoto settings committed from the Compose page. */
    static final class HitokotoInput {
        interface Consumer { void accept(Settings settings); }
        private static volatile Consumer pending;

        private HitokotoInput() { }

        static Runnable pending(android.app.Activity activity, Consumer consumer) {
            pending = consumer;
            return () -> {
                Consumer current = pending;
                pending = null;
                if (current != null) current.accept(Settings.capture());
            };
        }
    }

    /** Plain settings struct written by the Compose settings page before invoking the callback. */
    public static final class Settings {
        public volatile String categories = "";
        public volatile Integer minLength, maxLength;
        public volatile boolean showSource = true, showAuthor = true;

        static Settings capture() { return PENDING_SETTINGS; }
        private static final Settings PENDING_SETTINGS = new Settings();
        private Settings() { }
    }
}
