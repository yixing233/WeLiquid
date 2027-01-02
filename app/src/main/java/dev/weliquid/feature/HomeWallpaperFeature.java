package dev.weliquid.feature;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.WexStore;

/** First-level home wallpaper below the LauncherUI content. */
public final class HomeWallpaperFeature {
    static final String KEY_ENABLED = "tab_bg_enabled";
    static final String OVERLAY_TAG = "wex_tab_bg_overlay";
    private static final String TAG = "WEX: 首页壁纸: ";
    private static final String LAUNCHER = "com.tencent.mm.ui.LauncherUI";
    private static final String CHAT = "com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout";
    private static final String ACTION_BAR_OVERLAY = "androidx.appcompat.widget.ActionBarOverlayLayout";

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<Activity, Boolean> ACTIVITIES = new WeakHashMap<>();
    private static final WeakHashMap<Activity, WeakReference<ImageView>> OVERLAYS = new WeakHashMap<>();
    private static final WeakHashMap<View, ChatWatch> CHATS = new WeakHashMap<>();
    private static final WeakHashMap<Object, WeakReference<Activity>> HOME_OWNERS = new WeakHashMap<>();
    private static final WeakHashMap<Class<?>, Method> FOREGROUND = new WeakHashMap<>();
    private static final Set<ClassLoader> HOOKED_LOADERS = Collections.newSetFromMap(new WeakHashMap<ClassLoader, Boolean>());
    private static final WeakHashMap<Activity, String> LAST_STATES = new WeakHashMap<>();
    private static boolean initialized;

    private HomeWallpaperFeature() { }

    public static synchronized void init() {
        if (initialized) return;
        initialized = true;
        try {
            XposedBridge.hookAllMethods(Activity.class, "onResume", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable() || !(param.thisObject instanceof Activity)) return;
                    Activity activity = (Activity) param.thisObject;
                    if (!isLauncher(activity)) return;
                    ACTIVITIES.put(activity, Boolean.TRUE);
                    if (LAUNCHER.equals(activity.getClass().getName())) hookHostTransitions(activity);
                    apply(activity);
                }
            });
            XposedBridge.hookAllMethods(Activity.class, "onWindowFocusChanged", new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable() || !(param.thisObject instanceof Activity)) return;
                    if (param.args.length == 1 && Boolean.TRUE.equals(param.args[0])) {
                        Activity activity = (Activity) param.thisObject;
                        if (isLauncher(activity)) {
                            ACTIVITIES.put(activity, Boolean.TRUE);
                            apply(activity);
                        }
                    }
                }
            });
            XposedBridge.hookAllMethods(Activity.class, "onDestroy", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof Activity)) return;
                    Activity activity = (Activity) param.thisObject;
                    if (!isLauncher(activity)) return;
                    ACTIVITIES.remove(activity);
                    LAST_STATES.remove(activity);
                    removeChatWatches(activity);
                    removeOverlay(activity);
                }
            });
            log("Activity Hook 已注册");
        } catch (Throwable error) {
            log("注册失败 " + error.getClass().getSimpleName());
        }
    }

    /** Re-evaluates all live LauncherUI instances immediately after settings or image changes. */
    public static void refresh() {
        Runnable task = new Runnable() {
            @Override public void run() {
                try {
                    for (Activity activity : new ArrayList<>(ACTIVITIES.keySet())) {
                        apply(activity);
                    }
                } catch (Throwable error) {
                    log("刷新失败 " + error.getClass().getSimpleName());
                }
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) task.run();
        else MAIN.post(task);
    }

    static void sync(Activity activity) {
        if (!isLauncher(activity)) return;
        ACTIVITIES.put(activity, Boolean.TRUE);
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply(activity);
        } else {
            MAIN.post(() -> apply(activity));
        }
    }

    static boolean isEnabled() {
        try {
            return WexStore.INSTANCE.getBool(KEY_ENABLED, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static void apply(Activity activity) {
        if (!isLauncher(activity) || activity.isFinishing() || activity.isDestroyed()) return;
        Window window = activity.getWindow();
        if (window == null) return;
        View rawDecor = window.getDecorView();
        if (!(rawDecor instanceof ViewGroup)) return;
        ViewGroup decor = (ViewGroup) rawDecor;
        try {
            boolean enabled = isEnabled() && (!isFolded(activity) || WexStore.INSTANCE.getBool("conversation_cards_enabled", false))
                    && (!isDevices(activity) || WexStore.INSTANCE.getBool("device_card_enabled", false));
            String path = enabled ? GlobalWallpaper.homePath() : "";
            int alpha = enabled ? GlobalWallpaper.readAlpha() : 0;
            if (enabled && WexStore.INSTANCE.getBool("tab_bg_original", true)) alpha = 255;
            if (!enabled || path.length() == 0 || alpha <= 0) {
                if (removeOverlay(activity)) {
                    logState(activity, "removed");
                }
                return;
            }
            ViewGroup mountHost = findMountHost(activity, decor);
            boolean scopedHomeHost = mountHost != decor;
            if (!scopedHomeHost && !isHomeForeground(activity, decor)) {
                ImageView existing = findOverlay(decor, activity);
                // The launcher flips its chat flag at the start of the slide. Retain the
                // wallpaper beneath the moving chat until the home list leaves the screen.
                if (existing != null && existing.getVisibility() != View.GONE) {
                    if (existing instanceof WallpaperUnderlay image && image.homeListVisible()) return;
                    existing.setVisibility(View.GONE);
                }
                logState(activity, "hidden-chat");
                return;
            }
            ImageView overlay = findOverlay(decor, activity);
            if (overlay == null) {
                overlay = new WallpaperUnderlay(activity);
                overlay.setTag(OVERLAY_TAG);
                overlay.setScaleType(ImageView.ScaleType.CENTER_CROP);
                overlay.setClickable(false);
                overlay.setFocusable(false);
                overlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                overlay.setLayoutParams(new ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT));
                overlay.setTranslationZ(-1f);
                mountHost.addView(overlay);
                OVERLAYS.put(activity, new WeakReference<>(overlay));
            } else {
                if (overlay.getParent() != mountHost) {
                    if (overlay.getParent() instanceof ViewGroup) {
                        ((ViewGroup) overlay.getParent()).removeView(overlay);
                    }
                    mountHost.addView(overlay);
                }
                OVERLAYS.put(activity, new WeakReference<>(overlay));
            }
            if (!GlobalWallpaper.applyTo(overlay, path)) {
                removeOverlay(activity);
                logState(activity, "decode-failed");
                return;
            }
            overlay.setImageAlpha(alpha);
            if (overlay.getVisibility() != View.VISIBLE) overlay.setVisibility(View.VISIBLE);
            logState(activity, "shown:" + alpha + ":" + path + (scopedHomeHost ? ":scoped" : ""));
        } catch (Throwable error) {
            log("应用失败 " + error.getClass().getSimpleName());
        }
    }

    static boolean isFolded(Activity activity) {
        return activity != null && "com.tencent.mm.ui.conversation.ConvBoxServiceConversationUI".equals(activity.getClass().getName());
    }

    static boolean isDevices(Activity activity) {
        return activity != null && "com.tencent.mm.plugin.webwx.ui.WebWXLogoutUI".equals(activity.getClass().getName());
    }

    private static boolean isLauncher(Activity activity) {
        return activity != null && (LAUNCHER.equals(activity.getClass().getName()) || isFolded(activity) || isDevices(activity));
    }

    private static boolean is(Class<?> type, String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            if (name.equals(current.getName())) return true;
        }
        return false;
    }

    private static ViewGroup findMountHost(Activity activity, ViewGroup decor) {
        ImageView previous = findOverlay(decor, activity);
        if (previous instanceof WallpaperUnderlay image && image.homeListVisible()
                && image.getParent() instanceof ViewGroup host && host.getRootView() == decor) return host;
        View content = activity.findViewById(android.R.id.content);
        for (View current = content; current != null;
             current = current.getParent() instanceof View ? (View) current.getParent() : null) {
            if (is(current.getClass(), ACTION_BAR_OVERLAY)) {
                ViewParent parent = current.getParent();
                if (parent instanceof FrameLayout && parent != decor) {
                    ViewGroup homeRoot = (ViewGroup) parent;
                    if (!containsVisibleChat(activity, homeRoot)) {
                        return homeRoot;
                    }
                }
                break;
            }
            if (current == decor) break;
        }
        return decor;
    }

    private static ImageView findOverlay(ViewGroup decor, Activity activity) {
        WeakReference<ImageView> ref = OVERLAYS.get(activity);
        ImageView cached = ref == null ? null : ref.get();
        if (cached != null && cached.getParent() instanceof ViewGroup && OVERLAY_TAG.equals(cached.getTag())) {
            return cached;
        }
        View tagged = decor.findViewWithTag(OVERLAY_TAG);
        return tagged instanceof ImageView ? (ImageView) tagged : null;
    }

    private static boolean removeOverlay(Activity activity) {
        boolean removed = false;
        WeakReference<ImageView> ref = OVERLAYS.remove(activity);
        ImageView overlay = ref == null ? null : ref.get();
        if (overlay != null && overlay.getParent() instanceof ViewGroup) {
            try {
                ((ViewGroup) overlay.getParent()).removeView(overlay);
                removed = true;
            } catch (Throwable ignored) { }
        }
        Window window = activity.getWindow();
        if (window != null && window.getDecorView() instanceof ViewGroup) {
            ViewGroup decor = (ViewGroup) window.getDecorView();
            for (int i = 0; i < 8; i++) {
                View tagged = decor.findViewWithTag(OVERLAY_TAG);
                if (tagged == null) break;
                if (tagged.getParent() instanceof ViewGroup) {
                    try {
                        ((ViewGroup) tagged.getParent()).removeView(tagged);
                        removed = true;
                    } catch (Throwable ignored) {
                        break;
                    }
                } else {
                    break;
                }
            }
        }
        return removed;
    }

    private static boolean isHomeForeground(Activity activity, ViewGroup decor) {
        Boolean foreground = chatForeground(activity);
        // Returning from photo selection can resume LauncherUI before the chat flag
        // is restored. A visible chat still owns this frame.
        if (Boolean.TRUE.equals(foreground)) return false;
        return !containsVisibleChat(activity, decor);
    }

    private static Boolean chatForeground(Activity activity) {
        Method method = FOREGROUND.get(activity.getClass());
        if (method == null) return null;
        try {
            Object value = method.invoke(activity);
            return value instanceof Boolean ? (Boolean) value : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean containsVisibleChat(Activity activity, View root) {
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        Rect bounds = new Rect();
        for (int visited = 0; !queue.isEmpty() && visited < 192; visited++) {
            View view = queue.removeFirst();
            if (CHAT.equals(view.getClass().getName())) {
                observeChat(activity, view);
                if (chatVisible(view, bounds)) return true;
                continue;
            }
            // ChattingUILayout is a sibling of the home pager. Its list rows can
            // otherwise exhaust the search budget and falsely signal an open chat.
            if (is(view.getClass(), "android.widget.AbsListView")
                    || is(view.getClass(), "androidx.recyclerview.widget.RecyclerView")
                    || is(view.getClass(), "com.tencent.mm.ui.mogic.WxViewPager")) continue;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                if (queue.size() + group.getChildCount() > 192) return true;
                for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
            }
        }
        return !queue.isEmpty();
    }

    private static boolean chatVisible(View view, Rect bounds) {
        if (!view.isAttachedToWindow()) return false;
        View current = view;
        for (int depth = 0; depth < 32; depth++) {
            if (current.getVisibility() != View.VISIBLE || current.getAlpha() <= 0f) return false;
            if (!(current.getParent() instanceof View)) return view.getGlobalVisibleRect(bounds);
            current = (View) current.getParent();
        }
        return true;
    }

    private static void revealCached(Activity activity) {
        WeakReference<ImageView> ref = OVERLAYS.get(activity);
        ImageView cached = ref == null ? null : ref.get();
        if (cached != null && cached.getParent() != null) cached.setVisibility(View.VISIBLE);
    }

    private static void hookHostTransitions(Activity activity) {
        bindHome(activity);
        ClassLoader loader = activity.getClassLoader();
        if (loader == null || !HOOKED_LOADERS.add(loader)) return;
        try {
            Class<?> launcher = Class.forName(LAUNCHER, false, loader);
            Method foreground = launcher.getMethod("e7");
            if (foreground.getReturnType() == boolean.class) FOREGROUND.put(launcher, foreground);
            XC_MethodHook launcherEvent = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.thisObject instanceof Activity) {
                        final Activity target = (Activity) param.thisObject;
                        MAIN.post(() -> apply(target));
                    }
                }
            };
            XposedBridge.hookAllMethods(launcher, "closeChatting", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    if (Looper.myLooper() != Looper.getMainLooper() || !isEnabled()) return;
                    if (param.thisObject instanceof Activity target) revealCached(target);
                }
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.thisObject instanceof Activity target) sync(target);
                }
            });
            XposedBridge.hookAllMethods(launcher, "onSettle", launcherEvent);
            Class<?> home = Class.forName("com.tencent.mm.ui.HomeUI", false, loader);
            XC_MethodHook homeEvent = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    WeakReference<Activity> owner = HOME_OWNERS.get(param.thisObject);
                    final Activity target = owner == null ? null : owner.get();
                    if (target != null) MAIN.post(() -> apply(target));
                }
            };
            XposedBridge.hookAllMethods(home, "w", homeEvent);
            XposedBridge.hookAllMethods(home, "v", homeEvent);
        } catch (Throwable ignored) { }
        try {
            Class<?> chatType = Class.forName(CHAT, false, loader);
            if (!View.class.isAssignableFrom(chatType)) return;
            XposedBridge.hookAllConstructors(chatType, new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof View)) return;
                    View view = (View) param.thisObject;
                    Context context = view.getContext();
                    for (int depth = 0; context instanceof ContextWrapper && !(context instanceof Activity)
                            && depth < 16; depth++) {
                        Context base = ((ContextWrapper) context).getBaseContext();
                        if (base == context) return;
                        context = base;
                    }
                    if (context instanceof Activity) observeChat((Activity) context, view);
                }
            });
        } catch (Throwable ignored) { }
    }

    private static void bindHome(Activity activity) {
        try {
            Object home = activity.getClass().getMethod("getHomeUI").invoke(activity);
            if (home != null && "com.tencent.mm.ui.HomeUI".equals(home.getClass().getName())) {
                HOME_OWNERS.put(home, new WeakReference<>(activity));
            }
        } catch (Throwable ignored) { }
    }

    private static void observeChat(Activity activity, View view) {
        if (Looper.myLooper() != Looper.getMainLooper()) return;
        if (!isLauncher(activity) || !CHAT.equals(view.getClass().getName())
                || activity.isDestroyed() || activity.isFinishing() || CHATS.containsKey(view)) return;
        ChatWatch watch = new ChatWatch(activity, view);
        CHATS.put(view, watch);
        view.addOnAttachStateChangeListener(watch);
        if (view.isAttachedToWindow()) watch.onViewAttachedToWindow(view);
    }

    private static void removeChatWatches(Activity activity) {
        Iterator<Map.Entry<View, ChatWatch>> entries = CHATS.entrySet().iterator();
        while (entries.hasNext()) {
            Map.Entry<View, ChatWatch> entry = entries.next();
            if (entry.getValue().activity.get() == activity) {
                entry.getValue().stop();
                entry.getKey().removeOnAttachStateChangeListener(entry.getValue());
                entries.remove();
            }
        }
    }

    private static final class ChatWatch implements View.OnAttachStateChangeListener,
            ViewTreeObserver.OnGlobalLayoutListener {
        final WeakReference<Activity> activity;
        final WeakReference<View> view;
        final Rect bounds = new Rect();
        ViewTreeObserver tree;
        boolean shown;

        ChatWatch(Activity activity, View view) {
            this.activity = new WeakReference<>(activity);
            this.view = new WeakReference<>(view);
        }

        void stop() {
            if (tree != null && tree.isAlive()) tree.removeOnGlobalLayoutListener(this);
            tree = null;
        }

        @Override public void onViewAttachedToWindow(View current) {
            stop();
            tree = current.getViewTreeObserver();
            if (tree != null) tree.addOnGlobalLayoutListener(this);
            shown = chatVisible(current, bounds);
            changed();
        }

        @Override public void onViewDetachedFromWindow(View current) {
            stop();
            shown = false;
            changed();
        }

        @Override public void onGlobalLayout() {
            View current = view.get();
            if (current == null) { stop(); return; }
            boolean visible = chatVisible(current, bounds);
            if (visible != shown) {
                shown = visible;
                changed();
            }
        }

        void changed() {
            final Activity owner = activity.get();
            if (owner == null || owner.isDestroyed() || owner.isFinishing()) {
                stop();
                return;
            }
            if (!shown && Looper.myLooper() == Looper.getMainLooper()) {
                Window window = owner.getWindow();
                if (window != null && window.getDecorView() instanceof ViewGroup decor
                        && isHomeForeground(owner, decor)) revealCached(owner);
            }
            MAIN.post(() -> apply(owner));
        }
    }

    private static void logState(Activity activity, String state) {
        String prev = LAST_STATES.get(activity);
        if (state.equals(prev)) return;
        LAST_STATES.put(activity, state);
        log(state);
    }

    private static void log(String message) {
        try {
            XposedBridge.log(TAG + message);
        } catch (Throwable ignored) { }
    }
}
