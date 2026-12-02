package dev.mindlink.feature;

import android.graphics.Outline;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.LayerDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.widget.AbsListView;
import android.widget.ImageView;
import android.widget.ListView;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Member;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

import dev.mindlink.xposed.XC_MethodHook;
import dev.mindlink.xposed.XposedBridge;
import dev.mindlink.WexStore;

/**
 * Customizes corner radius for WeChat avatars using hardware ViewOutlineProvider clipping on
 * confirmed avatar ImageViews/Drawables, home ConversationListView rows, and optional DexKit
 * RoundAvatarDrawable ratio sync.
 */
public final class AvatarCornerFeature {
    static final String KEY_ENABLED = "avatar_corner_enabled";
    static final String KEY_PERCENT = "avatar_corner_percent";
    static final int DEFAULT_PERCENT = 50;
    static final int MIN_PERCENT = 0;
    static final int MAX_PERCENT = 50;

    private static final String PREFIX_PLUGIN_UI = "com.tencent.mm.pluginsdk.ui.";
    private static final String PREFIX_AVATAR_FEATURE = "com.tencent.mm.feature.avatar.";
    private static final String CONVERSATION_LIST_CLASS = "com.tencent.mm.ui.conversation.ConversationListView";
    private static final Object NO_RATIO_FIELD = new Object();
    private static final int MAX_ROW_SCAN_NODES = 64;
    private static final int MAX_DRAWABLE_DEPTH = 8;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<Member> HOOKS = new HashSet<>();
    private static final WeakHashMap<ImageView, ViewState> TRACKED_VIEWS = new WeakHashMap<>();
    private static final WeakHashMap<Drawable, Float> TRACKED_DRAWABLES = new WeakHashMap<>();
    private static final WeakHashMap<ListView, ListScrollState> TRACKED_LISTS = new WeakHashMap<>();
    private static final WeakHashMap<View, ImageView> ROW_AVATAR_CACHE = new WeakHashMap<>();
    private static final Map<Class<?>, Boolean> AVATAR_DRAWABLE_CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Boolean> AVATAR_VIEW_CACHE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Object> RATIO_FIELD_CACHE = new ConcurrentHashMap<>();
    private static final Set<Class<?>> RESOLVED_AVATAR_DRAWABLES =
            Collections.newSetFromMap(new ConcurrentHashMap<>());

    private static final ViewOutlineProvider AVATAR_OUTLINE = new ViewOutlineProvider() {
        @Override
        public void getOutline(View view, Outline outline) {
            int width = view.getWidth();
            int height = view.getHeight();
            int padLeft = view.getPaddingLeft();
            int padTop = view.getPaddingTop();
            int padRight = view.getPaddingRight();
            int padBottom = view.getPaddingBottom();
            int contentWidth = width - padLeft - padRight;
            int contentHeight = height - padTop - padBottom;
            if (contentWidth <= 0 || contentHeight <= 0) {
                outline.setEmpty();
                return;
            }
            float radius = Math.min(contentWidth, contentHeight) * (percent / 100f);
            outline.setRoundRect(padLeft, padTop, padLeft + contentWidth, padTop + contentHeight, radius);
        }
    };

    private static volatile boolean enabled;
    private static volatile int percent = DEFAULT_PERCENT;
    private static boolean initialized;

    private AvatarCornerFeature() {
    }

    public static synchronized void init(ClassLoader loader) {
        if (initialized) {
            return;
        }
        initialized = true;
        reloadConfig();
        hookSetImageDrawable();
        hookConversationList(loader);
        resolveHostTargets();
        log("stage=init enabled=" + enabled + " percent=" + percent);
    }

    public static void refresh() {
        MAIN.post(() -> {
            try {
                reloadConfig();
                applyToTracked();
            } catch (Throwable error) {
                log("stage=refresh error=" + error.getClass().getSimpleName());
            }
        });
    }

    static boolean enabled() {
        return enabled;
    }

    static int percent() {
        return percent;
    }

    static float drawableRatio() {
        int current = percent;
        return current <= 0 ? 0.0001f : current / 100f;
    }

    static ViewOutlineProvider avatarOutline() {
        return AVATAR_OUTLINE;
    }

    private static void reloadConfig() {
        boolean nextEnabled = false;
        try {
            nextEnabled = WexStore.INSTANCE.getBool(KEY_ENABLED, false);
        } catch (Throwable ignored) {
        }
        enabled = nextEnabled;
        percent = BubbleSettings.readInt(KEY_PERCENT, DEFAULT_PERCENT, MIN_PERCENT, MAX_PERCENT);
    }

    private static void hookSetImageDrawable() {
        try {
            Method method = ImageView.class.getDeclaredMethod("setImageDrawable", Drawable.class);
            if (!registerHook(method)) {
                return;
            }
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable() || !(param.thisObject instanceof ImageView)) {
                        return;
                    }
                    final ImageView view = (ImageView) param.thisObject;
                    final Drawable drawable = param.args != null && param.args.length > 0 && param.args[0] instanceof Drawable
                            ? (Drawable) param.args[0] : null;
                    postMain(() -> onSetImageDrawable(view, drawable));
                }
            });
        } catch (Throwable error) {
            log("stage=hookSetImageDrawable error=" + error.getClass().getSimpleName());
        }
    }

    private static void hookConversationList(ClassLoader loader) {
        try {
            Class<?> listClass = loadClass(loader, CONVERSATION_LIST_CLASS);
            if (listClass == null) {
                return;
            }
            for (Constructor<?> ctor : listClass.getDeclaredConstructors()) {
                if (!registerHook(ctor)) {
                    continue;
                }
                XposedBridge.hookMethod(ctor, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (!param.hasThrowable() && param.thisObject instanceof ListView) {
                            final ListView list = (ListView) param.thisObject;
                            postMain(() -> registerConversationList(list));
                        }
                    }
                });
            }

            Method onScroll = findHostMethod(listClass, "onScroll",
                    AbsListView.class, int.class, int.class, int.class);
            if (onScroll != null && registerHook(onScroll)) {
                XposedBridge.hookMethod(onScroll, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.hasThrowable() || !(param.thisObject instanceof ListView)) {
                            return;
                        }
                        ListView list = (ListView) param.thisObject;
                        int first = param.args != null && param.args.length > 1 && param.args[1] instanceof Integer
                                ? (Integer) param.args[1] : list.getFirstVisiblePosition();
                        int visible = param.args != null && param.args.length > 2 && param.args[2] instanceof Integer
                                ? (Integer) param.args[2] : list.getChildCount();
                        postMain(() -> {
                            ListScrollState state = ensureListTracked(list);
                            if (state != null && state.lastFirst == first && state.lastVisible == visible) {
                                return;
                            }
                            if (state != null) {
                                state.lastFirst = first;
                                state.lastVisible = visible;
                            }
                            scanConversationList(list);
                        });
                    }
                });
            }

            Method onLayout = findHostMethod(listClass, "onLayout",
                    boolean.class, int.class, int.class, int.class, int.class);
            if (onLayout != null && registerHook(onLayout)) {
                XposedBridge.hookMethod(onLayout, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.hasThrowable() || !(param.thisObject instanceof ListView)) {
                            return;
                        }
                        final ListView list = (ListView) param.thisObject;
                        postMain(() -> {
                            ensureListTracked(list);
                            scanConversationList(list);
                        });
                    }
                });
            }
        } catch (Throwable error) {
            log("stage=hookConversationList error=" + error.getClass().getSimpleName());
        }
    }

    private static Class<?> loadClass(ClassLoader loader, String name) {
        if (loader != null) {
            try {
                return Class.forName(name, false, loader);
            } catch (Throwable ignored) {
            }
        }
        try {
            return Class.forName(name, false, AvatarCornerFeature.class.getClassLoader());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findHostMethod(Class<?> startClass, String name, Class<?>... params) {
        for (Class<?> cur = startClass;
                cur != null && cur.getName().startsWith("com.tencent.mm.");
                cur = cur.getSuperclass()) {
            try {
                return cur.getDeclaredMethod(name, params);
            } catch (NoSuchMethodException ignored) {
            }
        }
        return null;
    }

    private static void resolveHostTargets() {
        try {
            HostTargetResolver.background(() -> {
                resolveLazyBitmapDrawable();
                String[][] attachSignatures = {
                        {"android.widget.ImageView", "java.lang.String"},
                        {"android.widget.ImageView", "java.lang.String", "float"},
                        {"android.widget.ImageView", "java.lang.String", "float", "boolean"},
                };
                for (String[] sig : attachSignatures) {
                    resolveAttachHelpers(new HostTargetResolver.MethodSpec()
                            .packages("com.tencent.mm.pluginsdk.ui")
                            .returnType("void")
                            .parameterTypes(sig)
                            .modifiers(Modifier.STATIC), true);
                    resolveAttachHelpers(new HostTargetResolver.MethodSpec()
                            .packages("com.tencent.mm.feature.avatar")
                            .returnType("void")
                            .parameterTypes(sig), false);
                }
                resolveConversationAdapterGetView();
                MAIN.post(AvatarCornerFeature::rescanTrackedLists);
            });
        } catch (Throwable error) {
            log("stage=dexkit error=" + error.getClass().getSimpleName());
        }
    }

    private static void resolveLazyBitmapDrawable() {
        resolveDrawableByString("MicroMsg.SDK.LazyBitmapDrawable");
        resolveDrawableByString("MicroMsg.SDK.RoundAvatarDrawable");
    }

    private static void resolveDrawableByString(String marker) {
        try {
            HostTargetResolver.MethodSpec spec = new HostTargetResolver.MethodSpec()
                    .packages("com.tencent.mm.pluginsdk.ui", "com.tencent.mm.feature.avatar")
                    .classStrings(marker);
            for (Method method : HostTargetResolver.findMethods(spec)) {
                Class<?> declaring = method.getDeclaringClass();
                if (Drawable.class.isAssignableFrom(declaring)) {
                    registerAvatarDrawableClass(declaring);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void resolveAttachHelpers(HostTargetResolver.MethodSpec spec, boolean topLevelPluginUiOnly) {
        try {
            for (Method method : HostTargetResolver.findMethods(spec)) {
                int mods = method.getModifiers();
                if (Modifier.isAbstract(mods)) {
                    continue;
                }
                String owner = method.getDeclaringClass().getName();
                if (topLevelPluginUiOnly) {
                    if (Modifier.isStatic(mods) && isTopLevelPluginUi(owner)) {
                        applyAttachHook(method);
                    }
                } else if (owner.startsWith(PREFIX_AVATAR_FEATURE)) {
                    applyAttachHook(method);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void resolveConversationAdapterGetView() {
        try {
            HostTargetResolver.MethodSpec spec = new HostTargetResolver.MethodSpec()
                    .packages("com.tencent.mm.ui.conversation")
                    .classStrings("MicroMsg.ConversationAdapter.MvvmConversationAdapter",
                            "Get Item duplicated: positionMaps: %s username [%s, %d] Map: %s datas: %d")
                    .name("getView")
                    .returnType("android.view.View")
                    .parameterTypes("int", "android.view.View", "android.view.ViewGroup");
            for (Method method : HostTargetResolver.findMethods(spec)) {
                if (!registerHook(method)) {
                    continue;
                }
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void afterHookedMethod(MethodHookParam param) {
                        if (param.hasThrowable()) {
                            return;
                        }
                        final View parent = param.args != null && param.args.length >= 3 && param.args[2] instanceof View
                                ? (View) param.args[2] : null;
                        final Object result = param.getResult();
                        final View row = result instanceof View ? (View) result : null;
                        if (row == null && parent == null) {
                            return;
                        }
                        postMain(() -> {
                            if (parent instanceof ListView && isConversationListClass(parent.getClass())) {
                                ensureListTracked((ListView) parent);
                            }
                            if (row != null) {
                                scanConversationRow(row);
                            }
                        });
                    }
                });
            }
        } catch (Throwable ignored) {
        }
    }

    static void registerAvatarDrawableClass(Class<?> cls) {
        if (cls != null && RESOLVED_AVATAR_DRAWABLES.add(cls)) {
            AVATAR_DRAWABLE_CACHE.clear();
        }
    }

    static void applyAttachHook(Method method) {
        if (!registerHook(method)) {
            return;
        }
        XposedBridge.hookMethod(method, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                if (!enabled || param.args == null || param.args.length < 3) {
                    return;
                }
                if (param.args[2] instanceof Float) {
                    param.args[2] = drawableRatio();
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                if (param.hasThrowable() || param.args == null || param.args.length < 1) {
                    return;
                }
                if (param.args[0] instanceof ImageView) {
                    final ImageView view = (ImageView) param.args[0];
                    postMain(() -> onAttachAvatarView(view));
                }
            }
        });
    }

    private static boolean registerHook(Member member) {
        if (member == null) {
            return false;
        }
        synchronized (HOOKS) {
            return HOOKS.add(member);
        }
    }

    private static void postMain(Runnable action) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run();
        } else {
            MAIN.post(action);
        }
    }

    private static void registerConversationList(ListView list) {
        ensureListTracked(list);
        MAIN.post(() -> scanConversationList(list));
    }

    private static ListScrollState ensureListTracked(ListView list) {
        if (list == null) {
            return null;
        }
        ListScrollState state = TRACKED_LISTS.get(list);
        if (state == null) {
            state = new ListScrollState();
            TRACKED_LISTS.put(list, state);
        }
        if (!state.layoutListenerAttached) {
            state.layoutListenerAttached = true;
            list.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> scanConversationList(list));
        }
        return state;
    }

    private static void rescanTrackedLists() {
        for (ListView list : new ArrayList<>(TRACKED_LISTS.keySet())) {
            scanConversationList(list);
        }
        if (enabled) {
            for (Map.Entry<ImageView, ViewState> entry : new ArrayList<>(TRACKED_VIEWS.entrySet())) {
                ImageView view = entry.getKey();
                ViewState state = entry.getValue();
                if (view != null && state != null) {
                    syncDrawableTree(view.getDrawable(), state.dedicated);
                }
            }
        }
    }

    private static void scanConversationList(ListView list) {
        if (list == null) {
            return;
        }
        ListScrollState state = TRACKED_LISTS.get(list);
        int headers = list.getHeaderViewsCount();
        int count = list.getCount();
        int footers = list.getFooterViewsCount();
        int dataEnd = count - footers;
        int first = list.getFirstVisiblePosition();
        int childCount = list.getChildCount();
        if (state != null) {
            state.lastFirst = first;
            state.lastVisible = childCount;
        }
        for (int i = 0; i < childCount; i++) {
            int pos = first + i;
            if (pos < headers || pos >= dataEnd) {
                continue;
            }
            scanConversationRow(list.getChildAt(i));
        }
    }

    private static void scanConversationRow(View row) {
        if (row == null || row.getVisibility() != View.VISIBLE) {
            return;
        }
        ImageView cached = ROW_AVATAR_CACHE.get(row);
        if (cached != null && cached.getVisibility() == View.VISIBLE && isDescendantOf(row, cached)) {
            onConversationAvatarView(cached);
            return;
        }
        if (row.getWidth() <= 0 || row.getHeight() <= 0) {
            return;
        }
        ImageView avatar = findConversationRowAvatar(row);
        if (avatar != null) {
            ROW_AVATAR_CACHE.put(row, avatar);
            onConversationAvatarView(avatar);
        }
    }

    private static ImageView findConversationRowAvatar(View row) {
        float density = 1f;
        try {
            if (row.getResources() != null) {
                DisplayMetrics metrics = row.getResources().getDisplayMetrics();
                if (metrics != null && metrics.density > 0f) {
                    density = metrics.density;
                }
            }
        } catch (Throwable ignored) {
        }
        int minPx = Math.round(32f * density);
        int maxPx = Math.round(76f * density);
        int squareTol = Math.max(4, Math.round(4f * density));
        int maxRelLeft = Math.max(Math.round(48f * density), Math.round(row.getWidth() * 0.25f));

        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(row);
        ImageView best = null;
        boolean bestExplicit = false;
        int bestLeft = Integer.MAX_VALUE;

        for (int visited = 0; !queue.isEmpty() && visited < MAX_ROW_SCAN_NODES; visited++) {
            View cur = queue.removeFirst();
            if (cur.getVisibility() != View.VISIBLE) {
                continue;
            }
            if (cur instanceof ImageView) {
                ImageView iv = (ImageView) cur;
                int w = iv.getWidth();
                int h = iv.getHeight();
                if (w >= minPx && w <= maxPx && h >= minPx && h <= maxPx && Math.abs(w - h) <= squareTol) {
                    int relLeft = relativeLeft(row, iv);
                    if (relLeft >= 0 && relLeft <= maxRelLeft) {
                        Drawable drawable = iv.getDrawable();
                        boolean explicit = isAvatarViewClass(iv.getClass())
                                || isAvatarDrawable(drawable)
                                || hasAvatarIdName(iv);
                        if (explicit || drawable != null) {
                            if (best == null || (explicit && !bestExplicit)
                                    || (explicit == bestExplicit && relLeft < bestLeft)) {
                                best = iv;
                                bestExplicit = explicit;
                                bestLeft = relLeft;
                            }
                        }
                    }
                }
            }
            if (cur instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) cur;
                int childCount = group.getChildCount();
                for (int i = 0; i < childCount; i++) {
                    View child = group.getChildAt(i);
                    if (child != null && child.getVisibility() == View.VISIBLE) {
                        queue.addLast(child);
                    }
                }
            }
        }
        return best;
    }

    private static int relativeLeft(View root, View child) {
        int left = 0;
        View cur = child;
        for (int depth = 0; cur != null && cur != root && depth < 16; depth++) {
            left += cur.getLeft();
            ViewParent parent = cur.getParent();
            if (!(parent instanceof View)) {
                return -1;
            }
            View parentView = (View) parent;
            left -= parentView.getScrollX();
            cur = parentView;
        }
        return cur == root ? left : -1;
    }

    private static boolean isDescendantOf(View root, View child) {
        View cur = child;
        for (int depth = 0; cur != null && cur != root && depth < 16; depth++) {
            ViewParent parent = cur.getParent();
            if (!(parent instanceof View)) {
                return false;
            }
            cur = (View) parent;
        }
        return cur == root;
    }

    private static boolean hasAvatarIdName(View view) {
        try {
            int id = view.getId();
            if (id == View.NO_ID || view.getResources() == null) {
                return false;
            }
            String name = view.getResources().getResourceEntryName(id);
            if (name == null) {
                return false;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            return lower.contains("avatar") || lower.contains("head");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void onConversationAvatarView(ImageView view) {
        if (view == null) {
            return;
        }
        ViewState state = TRACKED_VIEWS.get(view);
        if (state == null) {
            state = new ViewState(view, true);
            TRACKED_VIEWS.put(view, state);
        } else if (!state.dedicated) {
            TRACKED_VIEWS.put(view, new ViewState(state.originalOutline, state.originalClip, true));
        }
        syncDrawableTree(view.getDrawable(), true);
        if (enabled) {
            applyOutline(view, false);
        }
    }

    private static void onSetImageDrawable(ImageView view, Drawable drawable) {
        if (view == null) {
            return;
        }
        ViewState existing = TRACKED_VIEWS.get(view);
        boolean dedicated = (existing != null && existing.dedicated) || isAvatarViewClass(view.getClass());
        boolean avatarDrawable = isAvatarDrawable(drawable);
        if (!dedicated && !avatarDrawable) {
            if (existing != null && (!enabled || view.getOutlineProvider() == AVATAR_OUTLINE)) {
                restoreOutline(view, existing);
                TRACKED_VIEWS.remove(view);
            }
            return;
        }
        if (existing == null) {
            TRACKED_VIEWS.put(view, new ViewState(view, dedicated));
        } else if (dedicated && !existing.dedicated) {
            TRACKED_VIEWS.put(view, new ViewState(existing.originalOutline, existing.originalClip, true));
        }
        syncDrawableTree(drawable, dedicated);
        if (enabled) {
            applyOutline(view, false);
        }
    }

    private static void onAttachAvatarView(ImageView view) {
        if (view == null) {
            return;
        }
        ViewState existing = TRACKED_VIEWS.get(view);
        if (existing == null) {
            TRACKED_VIEWS.put(view, new ViewState(view, true));
        } else if (!existing.dedicated) {
            TRACKED_VIEWS.put(view, new ViewState(existing.originalOutline, existing.originalClip, true));
        }
        syncDrawableTree(view.getDrawable(), true);
        if (enabled) {
            applyOutline(view, false);
        }
    }

    private static void applyToTracked() {
        if (enabled) {
            for (ListView list : new ArrayList<>(TRACKED_LISTS.keySet())) {
                scanConversationList(list);
            }
        }
        for (Map.Entry<Drawable, Float> entry : new ArrayList<>(TRACKED_DRAWABLES.entrySet())) {
            Drawable drawable = entry.getKey();
            if (drawable == null) {
                continue;
            }
            if (enabled) {
                syncDrawableRatio(drawable, true);
            } else {
                restoreDrawableRatio(drawable, entry.getValue());
            }
        }
        for (Map.Entry<ImageView, ViewState> entry : new ArrayList<>(TRACKED_VIEWS.entrySet())) {
            ImageView view = entry.getKey();
            ViewState state = entry.getValue();
            if (view == null || state == null) {
                continue;
            }
            if (enabled) {
                applyOutline(view, true);
            } else {
                restoreOutline(view, state);
            }
        }
    }

    private static void applyOutline(ImageView view, boolean forceInvalidate) {
        boolean changed = false;
        if (view.getOutlineProvider() != AVATAR_OUTLINE) {
            view.setOutlineProvider(AVATAR_OUTLINE);
            changed = true;
        }
        if (!view.getClipToOutline()) {
            view.setClipToOutline(true);
            changed = true;
        }
        if (changed || forceInvalidate) {
            view.invalidateOutline();
            view.invalidate();
        }
    }

    private static void restoreOutline(ImageView view, ViewState state) {
        if (view.getOutlineProvider() == AVATAR_OUTLINE) {
            view.setOutlineProvider(state.originalOutline);
            view.setClipToOutline(state.originalClip);
            view.invalidateOutline();
            view.invalidate();
        }
    }

    private static void syncDrawableTree(Drawable drawable, boolean allowHostDrawable) {
        syncDrawableTree(drawable, allowHostDrawable, 0);
    }

    private static void syncDrawableTree(Drawable drawable, boolean allowHostDrawable, int depth) {
        if (drawable == null || depth >= MAX_DRAWABLE_DEPTH) {
            return;
        }
        if (drawable instanceof DrawableWrapper) {
            syncDrawableTree(((DrawableWrapper) drawable).getDrawable(), allowHostDrawable, depth + 1);
            return;
        }
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            int count = layers.getNumberOfLayers();
            for (int i = 0; i < count; i++) {
                syncDrawableTree(layers.getDrawable(i), allowHostDrawable, depth + 1);
            }
            return;
        }
        if (allowHostDrawable || isAvatarDrawableClass(drawable.getClass())) {
            syncDrawableRatio(drawable, allowHostDrawable);
        }
    }

    private static void syncDrawableRatio(Drawable drawable, boolean allowHostDrawable) {
        if (!enabled && TRACKED_DRAWABLES.containsKey(drawable)) {
            return;
        }
        Field field = ratioField(drawable.getClass(), allowHostDrawable);
        if (field == null) {
            return;
        }
        try {
            Float original = TRACKED_DRAWABLES.get(drawable);
            if (original == null) {
                float current = field.getFloat(drawable);
                if (Float.isNaN(current) || current < 0f || current > 0.55f) {
                    return;
                }
                original = current;
                TRACKED_DRAWABLES.put(drawable, original);
            }
            if (!enabled) {
                return;
            }
            float target = drawableRatio();
            if (Float.compare(field.getFloat(drawable), target) != 0) {
                field.setFloat(drawable, target);
                drawable.invalidateSelf();
            }
        } catch (Throwable ignored) {
        }
    }

    private static void restoreDrawableRatio(Drawable drawable, Float original) {
        if (original == null) {
            return;
        }
        Field field = ratioField(drawable.getClass(), true);
        if (field == null) {
            return;
        }
        try {
            if (Float.compare(field.getFloat(drawable), original) != 0) {
                field.setFloat(drawable, original);
                drawable.invalidateSelf();
            }
        } catch (Throwable ignored) {
        }
    }

    private static Field ratioField(Class<?> cls, boolean allowHostDrawable) {
        Object cached = RATIO_FIELD_CACHE.get(cls);
        if (cached == NO_RATIO_FIELD) {
            return null;
        }
        if (cached instanceof Field) {
            return (Field) cached;
        }
        Field resolved = findRatioField(cls, allowHostDrawable);
        if (resolved != null) {
            RATIO_FIELD_CACHE.put(cls, resolved);
        } else if (allowHostDrawable) {
            RATIO_FIELD_CACHE.put(cls, NO_RATIO_FIELD);
        }
        return resolved;
    }

    private static Field findRatioField(Class<?> cls, boolean allowHostDrawable) {
        if (!Drawable.class.isAssignableFrom(cls)) {
            return null;
        }
        if (!isAvatarDrawableClass(cls) && (!allowHostDrawable || !cls.getName().startsWith("com.tencent.mm."))) {
            return null;
        }
        Field candidate = null;
        int count = 0;
        for (Field field : cls.getDeclaredFields()) {
            int mods = field.getModifiers();
            if (Modifier.isStatic(mods) || Modifier.isFinal(mods)) {
                continue;
            }
            if (field.getType() != float.class) {
                continue;
            }
            if (++count > 1) {
                return null;
            }
            field.setAccessible(true);
            candidate = field;
        }
        return count == 1 ? candidate : null;
    }

    static boolean isAvatarDrawable(Drawable drawable) {
        return isAvatarDrawable(drawable, 0);
    }

    private static boolean isAvatarDrawable(Drawable drawable, int depth) {
        if (drawable == null || depth >= MAX_DRAWABLE_DEPTH) {
            return false;
        }
        if (drawable instanceof DrawableWrapper) {
            return isAvatarDrawable(((DrawableWrapper) drawable).getDrawable(), depth + 1);
        }
        if (drawable instanceof LayerDrawable) {
            LayerDrawable layers = (LayerDrawable) drawable;
            int count = layers.getNumberOfLayers();
            for (int i = 0; i < count; i++) {
                if (isAvatarDrawable(layers.getDrawable(i), depth + 1)) {
                    return true;
                }
            }
            return false;
        }
        return isAvatarDrawableClass(drawable.getClass());
    }

    private static boolean isAvatarDrawableClass(Class<?> cls) {
        if (cls == null) {
            return false;
        }
        if (RESOLVED_AVATAR_DRAWABLES.contains(cls)) {
            return true;
        }
        Boolean cached = AVATAR_DRAWABLE_CACHE.get(cls);
        if (cached != null) {
            return cached;
        }
        boolean match = computeAvatarDrawableClass(cls);
        AVATAR_DRAWABLE_CACHE.put(cls, match);
        return match;
    }

    private static boolean computeAvatarDrawableClass(Class<?> cls) {
        boolean isBitmapDrawable = BitmapDrawable.class.isAssignableFrom(cls);
        for (Class<?> cur = cls;
                cur != null && cur != BitmapDrawable.class && cur != Drawable.class && cur != Object.class;
                cur = cur.getSuperclass()) {
            if (RESOLVED_AVATAR_DRAWABLES.contains(cur)) {
                return true;
            }
            String name = cur.getName();
            String simple = cur.getSimpleName();
            if (isBitmapDrawable) {
                if (isTopLevelPluginUi(name) || name.startsWith(PREFIX_AVATAR_FEATURE)
                        || simple.contains("Avatar") || simple.contains("LazyBitmap")) {
                    return true;
                }
            } else if (name.startsWith(PREFIX_AVATAR_FEATURE)
                    || (name.startsWith("com.tencent.mm.")
                    && (simple.contains("Avatar") || simple.contains("LazyBitmap")))) {
                return true;
            }
        }
        return false;
    }

    private static boolean isTopLevelPluginUi(String className) {
        return className.startsWith(PREFIX_PLUGIN_UI)
                && className.indexOf('.', PREFIX_PLUGIN_UI.length()) < 0;
    }

    private static boolean isConversationListClass(Class<?> cls) {
        for (Class<?> cur = cls; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            if (CONVERSATION_LIST_CLASS.equals(cur.getName())) {
                return true;
            }
        }
        return false;
    }

    static boolean isAvatarViewClass(Class<?> cls) {
        if (cls == null) {
            return false;
        }
        Boolean cached = AVATAR_VIEW_CACHE.get(cls);
        if (cached != null) {
            return cached;
        }
        boolean match = computeAvatarViewClass(cls);
        AVATAR_VIEW_CACHE.put(cls, match);
        return match;
    }

    private static boolean computeAvatarViewClass(Class<?> cls) {
        for (Class<?> cur = cls;
                cur != null && cur != ImageView.class && cur != View.class && cur != Object.class;
                cur = cur.getSuperclass()) {
            String name = cur.getName();
            if ("com.tencent.mm.ui.chatting.view.AvatarImageView".equals(name)
                    || "com.tencent.mm.ui.chatting.view.ChattingAvatarImageView".equals(name)
                    || "com.tencent.mm.pluginsdk.ui.ProfileHdHeadImg".equals(name)) {
                return true;
            }
            if (name.startsWith("com.tencent.mm.")) {
                String simple = cur.getSimpleName();
                if ("AvatarImageView".equals(simple)
                        || "ChattingAvatarImageView".equals(simple)
                        || "AvatarRoundImageView".equals(simple)
                        || "ProfileHdHeadImg".equals(simple)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static final class ListScrollState {
        int lastFirst = -1;
        int lastVisible = -1;
        boolean layoutListenerAttached;
    }

    private static final class ViewState {
        final ViewOutlineProvider originalOutline;
        final boolean originalClip;
        final boolean dedicated;

        ViewState(ImageView view, boolean dedicated) {
            ViewOutlineProvider current = view.getOutlineProvider();
            this.originalOutline = current == AVATAR_OUTLINE ? null : current;
            this.originalClip = view.getClipToOutline();
            this.dedicated = dedicated;
        }

        ViewState(ViewOutlineProvider originalOutline, boolean originalClip, boolean dedicated) {
            this.originalOutline = originalOutline;
            this.originalClip = originalClip;
            this.dedicated = dedicated;
        }
    }

    private static void log(String message) {
        try {
            XposedBridge.log("WEX: 头像圆角: " + message);
        } catch (Throwable ignored) {
        }
    }
}
