package dev.weliquid.feature;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MenuItem;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.WrapperListAdapter;

import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.WexStore;

/**
 * Restyles WeChat's home "+" dropdown popup into an adaptive Light/Dark floating popover card
 * synchronized with WeLiquid's Liquid Glass / Frosted / Plain material settings.
 *
 * <p>Uses {@link PixelCopy} + GPU {@link RenderEffect} inside {@link MenuCardSurface} so real
 * backdrop blur and liquid glass refraction work reliably across OEM ROMs where cross-window
 * {@code BackgroundBlurDrawable} does not blur {@link PopupWindow}s.</p>
 */
public final class PlusMenuCard {
    static final float CARD_CORNER_DP = 18f;
    static final float ROW_CORNER_DP = 12f;
    static final float CARD_ELEVATION_DP = 10f;
    static final int CARD_PADDING_DP = 6;
    static final int ROW_PADDING_H_DP = 10;
    static final int ROW_MIN_HEIGHT_DP = 48;
    static final int SHADOW_H_DP = 12;
    static final int SHADOW_TOP_DP = 8;
    static final int SHADOW_BOTTOM_DP = 14;
    static final int DIVIDER_START_DP = 50;
    static final int DIVIDER_END_DP = 10;
    private static final int MAX_SCAN_NODES = 160;
    private static final int MAX_PRE_DRAW_WAIT = 4;
    private static final String EXTRA_GROUP_TAG = "wex_plus_menu_extra_group";

    private static final String[] MENU_LABELS = {
            "发起群聊", "添加朋友", "扫一扫", "收付款", "帮助与反馈",
            "New Chat", "Add Contacts", "Scan", "Money"
    };

    private static final int STYLE_NONE = 0;
    private static final int STYLE_APPLIED = 1;
    private static final int STYLE_APPLIED_AND_RESIZED = 2;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Set<PopupWindow> OPEN_POPUPS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<PopupWindow, View> SHOWN_HOSTS = new WeakHashMap<>();
    private static final Set<PopupWindow> KNOWN_MENU_POPUPS =
            Collections.newSetFromMap(new WeakHashMap<PopupWindow, Boolean>());
    private static final Map<View, ViewGroup> KNOWN_MENU_HOSTS = new WeakHashMap<>();
    private static final Map<Class<?>, Field[]> ADAPTER_ITEM_FIELDS = new WeakHashMap<>();
    private static final Map<ViewGroup, WeakReference<PopupWindow>> HOST_POPUPS = new WeakHashMap<>();
    private static final Map<PopupWindow, int[]> LAST_POPUP_SIZE = new WeakHashMap<>();
    private static final Set<ViewGroup> WATCHED_HOSTS =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<ViewGroup> WATCHED_GROUPS =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<ViewGroup> LIFECYCLE_WATCHED =
            Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<ViewGroup, String> CAPTURE_KEYS = new WeakHashMap<>();
    private static final Map<PopupWindow, WeakReference<View>> POPUP_ANCHORS = new WeakHashMap<>();
    private static final Map<ViewGroup, WeakReference<View>> HOST_ANCHORS = new WeakHashMap<>();
    private static volatile String knownAdapterClass;
    private static int lastCardW;
    private static int lastTotalH;
    private static int lastTotalRows;
    private static float lastSizeDensity;
    private static boolean initialized;
    private static boolean recordingBackdrop;
    private static boolean loggedNoSource;
    private static boolean loggedDirectDrawError;
    private static boolean loggedShaderFallback;
    private static boolean loggedPixelCopyError;

    private PlusMenuCard() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        PlusMenuExtra.syncListener = PlusMenuCard::onExtraGroupSynced;
        try {
            XC_MethodHook showHook = new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof PopupWindow)
                            || Looper.myLooper() != Looper.getMainLooper()) {
                        return;
                    }
                    PopupWindow popup = (PopupWindow) param.thisObject;
                    View anchor = (param.args != null && param.args.length > 0 && param.args[0] instanceof View)
                            ? (View) param.args[0]
                            : null;
                    if (anchor != null) {
                        POPUP_ANCHORS.put(popup, new WeakReference<>(anchor));
                    }
                    View content = popup.getContentView();
                    if (content == null || !isEnabled()) {
                        return;
                    }
                    Target target = findMenuTargetForPopup(popup, content);
                    if (target != null) {
                        recordKnownMenu(popup, content, target.host);
                        applyCardStyle(popup, content, target.host, true);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable() || !(param.thisObject instanceof PopupWindow)) {
                        return;
                    }
                    final PopupWindow popup = (PopupWindow) param.thisObject;
                    OPEN_POPUPS.add(popup);
                    View anchor = (param.args != null && param.args.length > 0 && param.args[0] instanceof View)
                            ? (View) param.args[0]
                            : null;
                    if (anchor != null) {
                        POPUP_ANCHORS.put(popup, new WeakReference<>(anchor));
                    }
                    final View content = popup.getContentView();
                    if (content == null || !isEnabled()) {
                        return;
                    }
                    if (Looper.myLooper() == Looper.getMainLooper()) {
                        onPopupShown(popup, content);
                    } else {
                        MAIN.post(() -> onPopupShown(popup, content));
                    }
                }
            };
            XposedBridge.hookAllMethods(PopupWindow.class, "showAsDropDown", showHook);
            XposedBridge.hookAllMethods(PopupWindow.class, "showAtLocation", showHook);
            XposedBridge.hookAllMethods(PopupWindow.class, "dismiss", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof PopupWindow)) {
                        return;
                    }
                    PopupWindow popup = (PopupWindow) param.thisObject;
                    OPEN_POPUPS.remove(popup);
                    LAST_POPUP_SIZE.remove(popup);
                    POPUP_ANCHORS.remove(popup);
                    View host = SHOWN_HOSTS.remove(popup);
                    if (host instanceof ViewGroup) {
                        ViewGroup hostGroup = (ViewGroup) host;
                        CAPTURE_KEYS.remove(hostGroup);
                        clearBackdrop(hostGroup);
                    }
                }
            });
        } catch (Throwable error) {
            log("init error=" + error.getClass().getSimpleName());
        }
    }

    public static void dismissContaining(View item) {
        for (PopupWindow popup : new java.util.ArrayList<>(OPEN_POPUPS)) {
            if (!popup.isShowing()) continue;
            View content = popup.getContentView();
            for (View view = item; view != null; view = view.getParent() instanceof View parent ? parent : null) {
                if (view == content) {
                    popup.dismiss();
                    return;
                }
            }
        }
    }

    static boolean isEnabled() {
        try {
            return WexStore.INSTANCE.getBool(HomeTopBarCards.KEY_ENABLED, true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static void onPopupShown(PopupWindow popup, View content) {
        if (!isEnabled()) {
            return;
        }
        if (tryStylePopup(popup, content) != STYLE_NONE) {
            return;
        }
        final ViewTreeObserver observer = content.getViewTreeObserver();
        if (observer == null || !observer.isAlive()) {
            return;
        }
        observer.addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            private int attempts;
            private int skippedDraws;

            @Override
            public boolean onPreDraw() {
                int result = isEnabled() ? tryStylePopup(popup, content) : STYLE_NONE;
                if (++attempts > MAX_PRE_DRAW_WAIT || !isEnabled() || result != STYLE_NONE) {
                    ViewTreeObserver current = content.getViewTreeObserver();
                    if (current != null && current.isAlive()) {
                        current.removeOnPreDrawListener(this);
                    } else if (observer.isAlive()) {
                        observer.removeOnPreDrawListener(this);
                    }
                    if (result == STYLE_APPLIED_AND_RESIZED && skippedDraws < 2) {
                        skippedDraws++;
                        return false;
                    }
                }
                return true;
            }
        });
    }

    static int tryStylePopup(PopupWindow popup, View content) {
        if (popup == null || content == null || !isEnabled()) {
            return STYLE_NONE;
        }
        Target target = findMenuTargetForPopup(popup, content);
        if (target == null) {
            return STYLE_NONE;
        }
        recordKnownMenu(popup, content, target.host);
        SHOWN_HOSTS.put(popup, target.host);
        boolean resized = applyCardStyle(popup, content, target.host, false);
        return resized ? STYLE_APPLIED_AND_RESIZED : STYLE_APPLIED;
    }

    private static Target findMenuTargetForPopup(PopupWindow popup, View content) {
        if (popup != null && content != null && KNOWN_MENU_POPUPS.contains(popup)) {
            ViewGroup cachedHost = KNOWN_MENU_HOSTS.get(content);
            if (cachedHost != null && (cachedHost == content || isDescendant(cachedHost, content))) {
                return new Target(cachedHost);
            }
        }
        return findMenuTarget(content);
    }

    private static void recordKnownMenu(PopupWindow popup, View content, ViewGroup host) {
        if (popup != null) {
            KNOWN_MENU_POPUPS.add(popup);
        }
        if (content != null && host != null) {
            KNOWN_MENU_HOSTS.put(content, host);
        }
        if (host instanceof ListView) {
            ListAdapter unwrapped = unwrapAdapter(((ListView) host).getAdapter());
            if (unwrapped != null) {
                String clsName = unwrapped.getClass().getName();
                if (!clsName.startsWith("android.widget.")) {
                    knownAdapterClass = clsName;
                }
            }
        }
    }

    static Target findMenuTarget(View root) {
        if (root == null) {
            return null;
        }
        Set<String> matched = new HashSet<>();
        TextView sample = null;
        List<ListView> lists = new ArrayList<>();
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < MAX_SCAN_NODES; visited++) {
            View cur = queue.removeFirst();
            if (cur.getVisibility() == View.GONE) {
                continue;
            }
            if (cur instanceof ListView) {
                lists.add((ListView) cur);
            } else if (cur instanceof TextView) {
                CharSequence cs = ((TextView) cur).getText();
                if (cs != null && cs.length() > 0) {
                    String text = cs.toString().trim();
                    for (String label : MENU_LABELS) {
                        if (label.equals(text)) {
                            if (matched.add(label) && sample == null) {
                                sample = (TextView) cur;
                            }
                            break;
                        }
                    }
                }
            }
            if (cur instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) cur;
                int count = group.getChildCount();
                for (int i = 0; i < count; i++) {
                    View child = group.getChildAt(i);
                    if (child != null) {
                        queue.addLast(child);
                    }
                }
            }
        }
        if (matched.size() >= 2 && sample != null) {
            View child = sample;
            for (int depth = 0; depth < 10; depth++) {
                ViewParent parent = child.getParent();
                if (!(parent instanceof ViewGroup)) {
                    return null;
                }
                ViewGroup host = (ViewGroup) parent;
                if (host instanceof ListView) {
                    return new Target(host);
                }
                if (host instanceof LinearLayout
                        && ((LinearLayout) host).getOrientation() == LinearLayout.VERTICAL
                        && countVisibleRows(host) >= 2) {
                    return new Target(host);
                }
                if (host == root) {
                    break;
                }
                child = host;
            }
            return null;
        }

        for (int i = 0; i < lists.size(); i++) {
            ListView lv = lists.get(i);
            if (lv.findViewWithTag(EXTRA_GROUP_TAG) != null) {
                return new Target(lv);
            }
            ListAdapter unwrapped = unwrapAdapter(lv.getAdapter());
            if (unwrapped == null) {
                continue;
            }
            int itemCount = unwrapped.getCount();
            if (itemCount < 2 || itemCount > 14) {
                continue;
            }
            String clsName = unwrapped.getClass().getName();
            if (knownAdapterClass != null && knownAdapterClass.equals(clsName)) {
                return new Target(lv);
            }
            Set<String> adapterMatched = new HashSet<>();
            int limit = Math.min(6, itemCount);
            for (int j = 0; j < limit; j++) {
                try {
                    collectMenuLabelMatches(unwrapped.getItem(j), adapterMatched);
                    if (adapterMatched.size() >= 2) {
                        if (!clsName.startsWith("android.widget.")) {
                            knownAdapterClass = clsName;
                        }
                        return new Target(lv);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static ListAdapter unwrapAdapter(ListAdapter adapter) {
        ListAdapter cur = adapter;
        for (int hop = 0; hop < 4 && cur instanceof WrapperListAdapter; hop++) {
            ListAdapter inner = ((WrapperListAdapter) cur).getWrappedAdapter();
            if (inner == null || inner == cur) {
                break;
            }
            cur = inner;
        }
        return cur;
    }

    private static void collectMenuLabelMatches(Object item, Set<String> matched) {
        if (item == null) {
            return;
        }
        if (item instanceof MenuItem) {
            matchMenuLabelText(((MenuItem) item).getTitle(), matched);
        }
        if (item instanceof CharSequence) {
            matchMenuLabelText((CharSequence) item, matched);
        } else {
            matchMenuLabelText(item.toString(), matched);
        }
        Field[] fields = charSequenceFields(item.getClass());
        for (int i = 0; i < fields.length; i++) {
            try {
                Object val = fields[i].get(item);
                if (val instanceof CharSequence) {
                    matchMenuLabelText((CharSequence) val, matched);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static void matchMenuLabelText(CharSequence cs, Set<String> matched) {
        if (cs == null || cs.length() == 0) {
            return;
        }
        String text = cs.toString().trim();
        for (int i = 0; i < MENU_LABELS.length; i++) {
            if (MENU_LABELS[i].equals(text)) {
                matched.add(MENU_LABELS[i]);
                return;
            }
        }
    }

    private static Field[] charSequenceFields(Class<?> cls) {
        Field[] cached = ADAPTER_ITEM_FIELDS.get(cls);
        if (cached != null) {
            return cached;
        }
        List<Field> found = new ArrayList<>();
        Class<?> cur = cls;
        for (int depth = 0; depth < 3 && cur != null && cur != Object.class; depth++) {
            try {
                Field[] declared = cur.getDeclaredFields();
                for (int i = 0; i < declared.length; i++) {
                    Field f = declared[i];
                    if (CharSequence.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        found.add(f);
                    }
                }
            } catch (Throwable ignored) {
            }
            cur = cur.getSuperclass();
        }
        Field[] result = found.toArray(new Field[0]);
        ADAPTER_ITEM_FIELDS.put(cls, result);
        return result;
    }

    private static int countVisibleRows(ViewGroup host) {
        int rows = 0;
        int count = host.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = host.getChildAt(i);
            if (child instanceof ViewGroup && child.getVisibility() != View.GONE) {
                rows++;
            }
        }
        return rows;
    }

    static void refresh() {
        for (Map.Entry<PopupWindow, View> entry : new java.util.ArrayList<>(SHOWN_HOSTS.entrySet())) {
            PopupWindow popup = entry.getKey();
            View host = entry.getValue();
            if (popup != null && popup.isShowing() && host instanceof ViewGroup) {
                applyCardStyle(popup, popup.getContentView(), (ViewGroup) host, false);
                host.invalidate();
            }
        }
    }

    private static boolean applyCardStyle(PopupWindow popup, View content, ViewGroup host, boolean preShow) {
        Context context = host.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        if (density <= 0f) {
            density = 1f;
        }
        boolean dark = SettingsTheme.isDark(context);
        int mode = ChatGlassSurface.mode("plus_menu");
        int blurDp = ChatGlassSurface.blurRadiusDp("plus_menu", mode);
        int opacity = ChatGlassSurface.opacity("plus_menu");

        HOST_POPUPS.put(host, new WeakReference<>(popup));
        WeakReference<View> anchorRef = POPUP_ANCHORS.get(popup);
        if (anchorRef != null) {
            HOST_ANCHORS.put(host, anchorRef);
        }
        clearPopupShell(popup, content, host, density);
        installCardSurface(host, density, dark, mode, blurDp, opacity);
        styleContainer(host, density, dark);
        boolean resized = syncPopupSize(popup, host, density, preShow);
        watchHostHierarchy(host);
        ensureLifecycleWatcher(host);
        if (!preShow) {
            scheduleSyncPopupSize(host);
        }
        return resized;
    }

    private static void clearPopupShell(PopupWindow popup, View content, ViewGroup host, float density) {
        if (!(popup.getBackground() instanceof ColorDrawable)
                || ((ColorDrawable) popup.getBackground()).getColor() != Color.TRANSPARENT) {
            popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        if (popup.getElevation() != 0f) {
            popup.setElevation(0f);
        }

        ViewGroup shadowHost = host.getParent() instanceof ViewGroup ? (ViewGroup) host.getParent() : null;
        int padH = Math.round(SHADOW_H_DP * density);
        int padT = Math.round(SHADOW_TOP_DP * density);
        int padB = Math.round(SHADOW_BOTTOM_DP * density);

        View cur = host;
        for (int depth = 0; depth < 8 && cur != null; depth++) {
            if (cur != host) {
                clearOpaqueBackground(cur);
                if (cur == shadowHost) {
                    if (cur.getPaddingLeft() != padH || cur.getPaddingTop() != padT
                            || cur.getPaddingRight() != padH || cur.getPaddingBottom() != padB) {
                        cur.setPadding(padH, padT, padH, padB);
                    }
                } else if (cur.getPaddingLeft() != 0 || cur.getPaddingTop() != 0
                        || cur.getPaddingRight() != 0 || cur.getPaddingBottom() != 0) {
                    cur.setPadding(0, 0, 0, 0);
                }
                if (cur instanceof ViewGroup) {
                    ViewGroup g = (ViewGroup) cur;
                    if (g.getClipChildren()) g.setClipChildren(false);
                    if (g.getClipToPadding()) g.setClipToPadding(false);
                }
            }
            ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }

        if (content instanceof ViewGroup) {
            hideArrowViews((ViewGroup) content, host, density);
        }
    }

    private static void clearOpaqueBackground(View view) {
        Drawable bg = view.getBackground();
        if (bg == null) {
            return;
        }
        if (bg instanceof ColorDrawable && ((ColorDrawable) bg).getColor() == Color.TRANSPARENT) {
            return;
        }
        view.setBackground(new ColorDrawable(Color.TRANSPARENT));
    }

    private static void hideArrowViews(ViewGroup node, ViewGroup host, float density) {
        if (node == host) {
            return;
        }
        int maxW = Math.round(32f * density);
        int maxH = Math.round(18f * density);
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = node.getChildAt(i);
            if (child == null || child == host || child.getVisibility() == View.GONE) {
                continue;
            }
            if (child instanceof ImageView && !isDescendant(host, child)) {
                int w = child.getWidth();
                int h = child.getHeight();
                if (w > 0 && h > 0 && w <= maxW && h <= maxH) {
                    child.setVisibility(View.GONE);
                }
            } else if (child instanceof ViewGroup && !isDescendant(child, host)) {
                hideArrowViews((ViewGroup) child, host, density);
            }
        }
    }

    private static boolean isDescendant(View target, View ancestor) {
        if (target == ancestor) {
            return true;
        }
        for (ViewParent p = target.getParent(); p instanceof View; p = ((View) p).getParent()) {
            if (p == ancestor) {
                return true;
            }
        }
        return false;
    }

    private static void installCardSurface(ViewGroup host, float density, boolean dark,
                                           int mode, int blurDp, int opacity) {
        final float cornerPx = CARD_CORNER_DP * density;
        int pad = Math.round(CARD_PADDING_DP * density);
        if (host.getPaddingLeft() != pad || host.getPaddingTop() != pad
                || host.getPaddingRight() != pad || host.getPaddingBottom() != pad) {
            host.setPadding(pad, pad, pad, pad);
        }
        if (host.getClipToPadding()) {
            host.setClipToPadding(false);
        }
        if (!(host.getOutlineProvider() instanceof CardOutlineProvider)
                || ((CardOutlineProvider) host.getOutlineProvider()).radius != cornerPx) {
            host.setOutlineProvider(new CardOutlineProvider(cornerPx));
        }
        if (!host.getClipToOutline()) {
            host.setClipToOutline(true);
        }
        float elevationPx = CARD_ELEVATION_DP * density;
        if (host.getElevation() != elevationPx) {
            host.setElevation(elevationPx);
        }
        host.setOutlineSpotShadowColor(dark ? 0x66000000 : 0x36000000);
        host.setOutlineAmbientShadowColor(dark ? 0x44000000 : 0x1A000000);

        MenuCardSurface surface = host.getBackground() instanceof MenuCardSurface
                ? (MenuCardSurface) host.getBackground()
                : new MenuCardSurface();
        surface.attachHost(host);
        surface.configure(cornerPx, density, dark, mode, blurDp, opacity);
        if (host.getBackground() != surface) {
            host.setBackground(surface);
        }
        if (mode == ChatGlassSurface.PLAIN) {
            CAPTURE_KEYS.remove(host);
            surface.clearBackdrop();
        } else {
            surface.invalidateBackdrop();
        }
        host.invalidate();
    }

    private static void ensureLifecycleWatcher(final ViewGroup host) {
        if (!LIFECYCLE_WATCHED.add(host)) {
            return;
        }
        host.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                if (isEnabled() && host.getBackground() instanceof MenuCardSurface) {
                    ((MenuCardSurface) host.getBackground()).invalidateBackdrop();
                    host.invalidate();
                }
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                CAPTURE_KEYS.remove(host);
                clearBackdrop(host);
            }
        });
        host.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (!isEnabled()) {
                return;
            }
            if (r - l > 0 && b - t > 0) {
                float density = host.getResources().getDisplayMetrics().density;
                if (density <= 0f) {
                    density = 1f;
                }
                ensureContainerChrome(host, density, SettingsTheme.isDark(host.getContext()));
            }
            if (ChatGlassSurface.mode("plus_menu") == ChatGlassSurface.PLAIN) {
                return;
            }
            if (r - l > 0 && b - t > 0 && host.getBackground() instanceof MenuCardSurface) {
                ((MenuCardSurface) host.getBackground()).invalidateBackdrop();
                host.invalidate();
            }
        });
    }

    private static void clearBackdrop(ViewGroup host) {
        if (host != null && host.getBackground() instanceof MenuCardSurface) {
            ((MenuCardSurface) host.getBackground()).clearBackdrop();
        }
    }

    static Activity findActivity(Context context) {
        Context cur = context;
        for (int depth = 0; depth < 8 && cur != null; depth++) {
            if (cur instanceof Activity) {
                return (Activity) cur;
            }
            if (!(cur instanceof ContextWrapper)) {
                break;
            }
            cur = ((ContextWrapper) cur).getBaseContext();
        }
        return null;
    }

    private static View decorIfUsable(Activity activity, View hostRoot) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return null;
        }
        Window window = activity.getWindow();
        View decor = window == null ? null : window.getDecorView();
        if (decor != null && decor != hostRoot && decor.isAttachedToWindow()
                && decor.getWidth() > 0 && decor.getHeight() > 0) {
            return decor;
        }
        return null;
    }

    static View resolveBackdropRoot(ViewGroup host) {
        if (host == null) {
            return null;
        }
        View hostRoot = host.getRootView();
        WeakReference<View> anchorRef = HOST_ANCHORS.get(host);
        View anchor = anchorRef == null ? null : anchorRef.get();
        if (anchor != null) {
            View anchorRoot = anchor.getRootView();
            if (anchorRoot != null && anchorRoot != hostRoot && anchorRoot.isAttachedToWindow()
                    && anchorRoot.getWidth() > 0 && anchorRoot.getHeight() > 0) {
                return anchorRoot;
            }
            View anchorDecor = decorIfUsable(findActivity(anchor.getContext()), hostRoot);
            if (anchorDecor != null) {
                return anchorDecor;
            }
        }
        View hostDecor = decorIfUsable(findActivity(host.getContext()), hostRoot);
        if (hostDecor != null) {
            return hostDecor;
        }
        View activeRoot = HomeTopBarCards.activeRootView();
        if (activeRoot != null && activeRoot != hostRoot
                && activeRoot.getWidth() > 0 && activeRoot.getHeight() > 0) {
            return activeRoot;
        }
        return null;
    }

    static Window resolveBackdropWindow(ViewGroup host, View sourceRoot) {
        Activity activity = sourceRoot == null ? null : findActivity(sourceRoot.getContext());
        if (activity == null && host != null) {
            WeakReference<View> anchorRef = HOST_ANCHORS.get(host);
            View anchor = anchorRef == null ? null : anchorRef.get();
            if (anchor != null) {
                activity = findActivity(anchor.getContext());
            }
        }
        if (activity == null && host != null) {
            activity = findActivity(host.getContext());
        }
        return activity == null ? null : activity.getWindow();
    }

    static void requestBackdropSnapshot(final ViewGroup host) {
        if (host == null || !isEnabled() || !host.isAttachedToWindow()) {
            return;
        }
        if (ChatGlassSurface.mode("plus_menu") == ChatGlassSurface.PLAIN) {
            return;
        }
        int w = host.getWidth();
        int h = host.getHeight();
        if (w <= 0 || h <= 0 || !(host.getBackground() instanceof MenuCardSurface)) {
            return;
        }
        final MenuCardSurface surface = (MenuCardSurface) host.getBackground();
        View sourceRoot = resolveBackdropRoot(host);
        Window window = resolveBackdropWindow(host, sourceRoot);
        if (window == null) {
            return;
        }
        View decor = window.getDecorView();
        if (decor == null || decor.getWidth() <= 0 || decor.getHeight() <= 0) {
            return;
        }

        int[] hostLoc = new int[2];
        int[] winLoc = new int[2];
        host.getLocationOnScreen(hostLoc);
        decor.getLocationOnScreen(winLoc);
        int cardLeft = hostLoc[0] - winLoc[0];
        int cardTop = hostLoc[1] - winLoc[1];
        final String key = cardLeft + "," + cardTop + "," + w + "," + h;
        if (key.equals(CAPTURE_KEYS.get(host)) && surface.hasBackdrop()) {
            return;
        }

        float density = host.getResources().getDisplayMetrics().density;
        if (density <= 0f) {
            density = 1f;
        }
        int pad = Math.round(12f * density);
        int left = Math.max(0, cardLeft - pad);
        int top = Math.max(0, cardTop - pad);
        int right = Math.min(decor.getWidth(), cardLeft + w + pad);
        int bottom = Math.min(decor.getHeight(), cardTop + h + pad);
        if (right <= left || bottom <= top) {
            return;
        }

        final Rect srcRect = new Rect(left, top, right, bottom);
        final int offsetX = cardLeft - left;
        final int offsetY = cardTop - top;
        final int srcW = srcRect.width();
        final int srcH = srcRect.height();
        int bw = Math.max(1, srcW / 2);
        int bh = Math.max(1, srcH / 2);
        final Bitmap dest = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        try {
            PixelCopy.request(window, srcRect, dest, copyResult -> {
                if (copyResult == PixelCopy.SUCCESS
                        && (host.isAttachedToWindow() || SHOWN_HOSTS.containsValue(host))
                        && host.getBackground() == surface) {
                    CAPTURE_KEYS.put(host, key);
                    surface.setBackdrop(dest, offsetX, offsetY, srcW, srcH);
                    host.invalidate();
                } else {
                    if (copyResult != PixelCopy.SUCCESS && !loggedPixelCopyError) {
                        loggedPixelCopyError = true;
                        log("PixelCopy 失败 result=" + copyResult);
                    }
                    dest.recycle();
                }
            }, MAIN);
        } catch (Throwable error) {
            if (!loggedPixelCopyError) {
                loggedPixelCopyError = true;
                log("PixelCopy 异常 " + error.getClass().getSimpleName());
            }
            dest.recycle();
        }
    }

    private static void ensureContainerChrome(ViewGroup host, float density, boolean dark) {
        int divColor = dark ? 0x1AFFFFFF : 0x12000000;
        int divHeight = Math.max(1, Math.round(0.5f * density));
        int divStart = Math.round(DIVIDER_START_DP * density);
        int divEnd = Math.round(DIVIDER_END_DP * density);
        boolean hostIsList = host instanceof ListView;

        if (hostIsList) {
            ListView list = (ListView) host;
            Drawable selector = list.getSelector();
            if (!(selector instanceof ColorDrawable) || ((ColorDrawable) selector).getColor() != Color.TRANSPARENT) {
                list.setSelector(new ColorDrawable(Color.TRANSPARENT));
            }
            Drawable divider = list.getDivider();
            if (!(divider instanceof InsetDividerDrawable)
                    || !((InsetDividerDrawable) divider).matches(divColor, divHeight, divStart, divEnd)) {
                list.setDivider(new InsetDividerDrawable(divColor, divHeight, divStart, divEnd));
            }
            if (list.getDividerHeight() != divHeight) {
                list.setDividerHeight(divHeight);
            }
            list.setHeaderDividersEnabled(false);
            list.setFooterDividersEnabled(true);
            list.setVerticalScrollBarEnabled(false);
            list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        } else if (host instanceof LinearLayout) {
            LinearLayout linear = (LinearLayout) host;
            Drawable divider = linear.getDividerDrawable();
            if (!(divider instanceof InsetDividerDrawable)
                    || !((InsetDividerDrawable) divider).matches(divColor, divHeight, divStart, divEnd)) {
                linear.setDividerDrawable(new InsetDividerDrawable(divColor, divHeight, divStart, divEnd));
            }
            if (linear.getShowDividers() != LinearLayout.SHOW_DIVIDER_MIDDLE) {
                linear.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
            }
            if (linear.getDividerPadding() != 0) {
                linear.setDividerPadding(0);
            }
        }

        ViewGroup extraGroup = PlusMenuExtra.extraGroupFor(host);
        if (extraGroup instanceof LinearLayout) {
            applyExtraGroupDividers((LinearLayout) extraGroup, hostIsList, divColor, divHeight, divStart, divEnd);
        }
    }

    private static void styleContainer(ViewGroup host, float density, boolean dark) {
        ensureContainerChrome(host, density, dark);
        int divColor = dark ? 0x1AFFFFFF : 0x12000000;
        int divHeight = Math.max(1, Math.round(0.5f * density));
        int divStart = Math.round(DIVIDER_START_DP * density);
        int divEnd = Math.round(DIVIDER_END_DP * density);
        boolean hostIsList = host instanceof ListView;

        int count = host.getChildCount();
        for (int i = 0; i < count; i++) {
            styleChild(host.getChildAt(i), hostIsList, density, dark, divColor, divHeight, divStart, divEnd);
        }
        ViewGroup extraGroup = PlusMenuExtra.extraGroupFor(host);
        if (extraGroup != null && extraGroup.getParent() != host) {
            styleChild(extraGroup, hostIsList, density, dark, divColor, divHeight, divStart, divEnd);
        }
    }

    static void onExtraGroupSynced(ViewGroup host) {
        if (host == null || !isEnabled()) {
            return;
        }
        float density = host.getResources().getDisplayMetrics().density;
        if (density <= 0f) {
            density = 1f;
        }
        boolean dark = SettingsTheme.isDark(host.getContext());
        ensureContainerChrome(host, density, dark);
        int divColor = dark ? 0x1AFFFFFF : 0x12000000;
        int divHeight = Math.max(1, Math.round(0.5f * density));
        int divStart = Math.round(DIVIDER_START_DP * density);
        int divEnd = Math.round(DIVIDER_END_DP * density);
        ViewGroup extraGroup = PlusMenuExtra.extraGroupFor(host);
        if (extraGroup instanceof LinearLayout) {
            LinearLayout group = (LinearLayout) extraGroup;
            applyExtraGroupStyle(group, host instanceof ListView, density, dark, divColor, divHeight, divStart, divEnd);
            watchExtraGroup(group);
        }
        WeakReference<PopupWindow> ref = HOST_POPUPS.get(host);
        PopupWindow popup = ref == null ? null : ref.get();
        if (popup != null && popup.isShowing()) {
            syncPopupSize(popup, host, density, false);
        }
        scheduleSyncPopupSize(host);
    }

    private static void styleChild(View child, boolean hostIsList, float density, boolean dark,
                                   int divColor, int divHeight, int divStart, int divEnd) {
        if (child == null || child.getVisibility() == View.GONE) {
            return;
        }
        if (isThinHairline(child, density)) {
            child.setVisibility(View.GONE);
            return;
        }
        if (EXTRA_GROUP_TAG.equals(child.getTag()) && child instanceof LinearLayout) {
            LinearLayout group = (LinearLayout) child;
            applyExtraGroupStyle(group, hostIsList, density, dark, divColor, divHeight, divStart, divEnd);
            watchExtraGroup(group);
            return;
        }
        styleRow(child, density, dark);
    }

    private static int extraGroupShowDividers(boolean hostIsList) {
        return hostIsList
                ? (LinearLayout.SHOW_DIVIDER_BEGINNING | LinearLayout.SHOW_DIVIDER_MIDDLE)
                : LinearLayout.SHOW_DIVIDER_MIDDLE;
    }

    private static void applyExtraGroupDividers(LinearLayout group, boolean hostIsList,
                                                int divColor, int divHeight, int divStart, int divEnd) {
        Drawable divider = group.getDividerDrawable();
        if (!(divider instanceof InsetDividerDrawable)
                || !((InsetDividerDrawable) divider).matches(divColor, divHeight, divStart, divEnd)) {
            group.setDividerDrawable(new InsetDividerDrawable(divColor, divHeight, divStart, divEnd));
        }
        int expectedShow = extraGroupShowDividers(hostIsList);
        if (group.getShowDividers() != expectedShow) {
            group.setShowDividers(expectedShow);
        }
        if (group.getDividerPadding() != 0) {
            group.setDividerPadding(0);
        }
    }

    private static void applyExtraGroupStyle(LinearLayout group, boolean hostIsList, float density, boolean dark,
                                             int divColor, int divHeight, int divStart, int divEnd) {
        applyExtraGroupDividers(group, hostIsList, divColor, divHeight, divStart, divEnd);
        int subCount = group.getChildCount();
        for (int i = 0; i < subCount; i++) {
            styleRow(group.getChildAt(i), density, dark);
        }
    }

    private static boolean extraGroupNeedsStyle(LinearLayout group, boolean hostIsList,
                                                int divColor, int divHeight, int divStart, int divEnd) {
        Drawable divider = group.getDividerDrawable();
        if (!(divider instanceof InsetDividerDrawable)
                || !((InsetDividerDrawable) divider).matches(divColor, divHeight, divStart, divEnd)) {
            return true;
        }
        if (group.getShowDividers() != extraGroupShowDividers(hostIsList)) {
            return true;
        }
        int subCount = group.getChildCount();
        for (int i = 0; i < subCount; i++) {
            View row = group.getChildAt(i);
            if (row != null && row.getVisibility() != View.GONE && !(row.getBackground() instanceof RowRippleDrawable)) {
                return true;
            }
        }
        return false;
    }

    private static void watchExtraGroup(final LinearLayout group) {
        if (!WATCHED_GROUPS.add(group)) {
            return;
        }
        group.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override
            public void onChildViewAdded(View parent, View child) {
                if (!isEnabled() || child == null) {
                    return;
                }
                float density = group.getResources().getDisplayMetrics().density;
                if (density <= 0f) density = 1f;
                styleRow(child, density, SettingsTheme.isDark(group.getContext()));
                if (group.getParent() instanceof ViewGroup) {
                    scheduleSyncPopupSize((ViewGroup) group.getParent());
                }
            }

            @Override
            public void onChildViewRemoved(View parent, View child) {
            }
        });
        group.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (!isEnabled()) {
                return;
            }
            float rawDensity = group.getResources().getDisplayMetrics().density;
            final float density = rawDensity > 0f ? rawDensity : 1f;
            boolean dark = SettingsTheme.isDark(group.getContext());
            int divColor = dark ? 0x1AFFFFFF : 0x12000000;
            int divHeight = Math.max(1, Math.round(0.5f * density));
            int divStart = Math.round(DIVIDER_START_DP * density);
            int divEnd = Math.round(DIVIDER_END_DP * density);
            boolean hostIsList = group.getParent() instanceof ListView;
            if (!extraGroupNeedsStyle(group, hostIsList, divColor, divHeight, divStart, divEnd)) {
                return;
            }
            MAIN.post(() -> {
                if (!isEnabled()) {
                    return;
                }
                boolean nowHostIsList = group.getParent() instanceof ListView;
                if (!extraGroupNeedsStyle(group, nowHostIsList, divColor, divHeight, divStart, divEnd)) {
                    return;
                }
                applyExtraGroupStyle(group, nowHostIsList, density, dark, divColor, divHeight, divStart, divEnd);
                if (group.getParent() instanceof ViewGroup) {
                    scheduleSyncPopupSize((ViewGroup) group.getParent());
                }
            });
        });
    }

    private static boolean isThinHairline(View view, float density) {
        if (view instanceof ViewGroup || view instanceof TextView || view instanceof ImageView) {
            return false;
        }
        int h = view.getHeight();
        if (h <= 0 && view.getLayoutParams() != null) {
            h = view.getLayoutParams().height;
        }
        return h > 0 && h <= Math.max(2, Math.round(2f * density));
    }

    private static void trimInnerVerticalMetrics(View node, int targetH, int maxPadV,
                                               boolean isIcon, boolean isText) {
        if (!isIcon && node.getMinimumHeight() > targetH) {
            node.setMinimumHeight(isText ? 0 : targetH);
        }
        if (!isIcon && (node.getPaddingTop() > maxPadV || node.getPaddingBottom() > maxPadV)) {
            node.setPadding(node.getPaddingLeft(), 0, node.getPaddingRight(), 0);
        }
        ViewGroup.LayoutParams lp = node.getLayoutParams();
        if (lp == null) {
            return;
        }
        boolean dirty = false;
        if (!isIcon && lp.height > targetH) {
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            dirty = true;
        }
        if (lp instanceof ViewGroup.MarginLayoutParams) {
            ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) lp;
            if (mlp.topMargin > maxPadV || mlp.bottomMargin > maxPadV) {
                mlp.topMargin = 0;
                mlp.bottomMargin = 0;
                dirty = true;
            }
        }
        if (dirty) {
            node.setLayoutParams(lp);
        }
    }

    private static void styleRow(View row, float density, boolean dark) {
        if (!(row instanceof ViewGroup) || row.getVisibility() == View.GONE) {
            return;
        }
        ViewGroup group = (ViewGroup) row;
        int targetH = Math.round(ROW_MIN_HEIGHT_DP * density);
        int maxInnerPadV = Math.round(4f * density);
        if (group.getMinimumHeight() != targetH) {
            group.setMinimumHeight(targetH);
        }
        int padH = Math.round(ROW_PADDING_H_DP * density);
        if (group.getPaddingLeft() != padH || group.getPaddingRight() != padH
                || group.getPaddingTop() != 0 || group.getPaddingBottom() != 0) {
            group.setPadding(padH, 0, padH, 0);
        }
        ViewGroup.LayoutParams rowLp = group.getLayoutParams();
        if (rowLp != null && rowLp.height > targetH) {
            rowLp.height = targetH;
            group.setLayoutParams(rowLp);
        }

        int ink = dark ? 0xFFF2F2F2 : 0xFF191919;
        int iconInk = dark ? 0xFFEDEDED : 0xFF1F1F1F;
        float rowRadius = ROW_CORNER_DP * density;
        if (!(group.getBackground() instanceof RowRippleDrawable)) {
            group.setBackground(pillRipple(ink, rowRadius, dark));
        }
        if (group.getForeground() != null) {
            group.setForeground(null);
        }

        TextView title = null;
        ImageView icon = null;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(group);
        for (int visited = 0; !queue.isEmpty() && visited < 48; visited++) {
            View node = queue.removeFirst();
            if (node != group && isThinHairline(node, density)) {
                node.setVisibility(View.GONE);
                continue;
            }
            boolean isText = node instanceof TextView;
            boolean isIcon = node instanceof ImageView;
            if (isText && title == null && ((TextView) node).getText().length() > 0) {
                title = (TextView) node;
            } else if (isIcon && icon == null) {
                icon = (ImageView) node;
            }
            if (node != group && (node instanceof ViewGroup || isText || isIcon)) {
                trimInnerVerticalMetrics(node, targetH, maxInnerPadV, isIcon, isText);
            }
            if (node instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) node;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View c = vg.getChildAt(i);
                    if (c != null) {
                        queue.addLast(c);
                    }
                }
            }
        }

        if (title != null) {
            title.setTextColor(ColorStateList.valueOf(ink));
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            title.setSingleLine(true);
            title.setMaxLines(1);
            title.setEllipsize(TextUtils.TruncateAt.END);
            int maxRightTrim = Math.round(4f * density);
            if (title.getPaddingRight() > maxRightTrim) {
                title.setPadding(title.getPaddingLeft(), title.getPaddingTop(), 0, title.getPaddingBottom());
            }
            ViewGroup.LayoutParams tLp = title.getLayoutParams();
            if (tLp instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams mlp = (ViewGroup.MarginLayoutParams) tLp;
                boolean dirty = false;
                if (mlp.rightMargin > maxRightTrim) {
                    mlp.rightMargin = 0;
                    dirty = true;
                }
                if (mlp.isMarginRelative() && mlp.getMarginEnd() > maxRightTrim) {
                    mlp.setMarginEnd(0);
                    dirty = true;
                }
                if (dirty) {
                    title.setLayoutParams(mlp);
                }
            }
            if (title.getParent() instanceof ViewGroup && title.getParent() != group) {
                ViewGroup wrapper = (ViewGroup) title.getParent();
                if (wrapper.getPaddingRight() > maxRightTrim) {
                    wrapper.setPadding(wrapper.getPaddingLeft(), wrapper.getPaddingTop(), 0, wrapper.getPaddingBottom());
                }
            }
        }
        if (icon != null) {
            icon.setImageTintList(ColorStateList.valueOf(iconInk));
            icon.setColorFilter(iconInk, PorterDuff.Mode.SRC_IN);
        }
    }

    private static Drawable pillRipple(int ink, float radius, boolean dark) {
        int rippleColor = (ink & 0x00FFFFFF) | (dark ? 0x22000000 : 0x14000000);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadius(radius);
        return new RowRippleDrawable(ColorStateList.valueOf(rippleColor), null, mask);
    }

    static final class RowRippleDrawable extends RippleDrawable {
        RowRippleDrawable(ColorStateList color, Drawable content, Drawable mask) {
            super(color, content, mask);
        }
    }

    private static void watchHostHierarchy(final ViewGroup host) {
        if (!WATCHED_HOSTS.add(host)) {
            return;
        }
        host.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
            @Override
            public void onChildViewAdded(View parent, View child) {
                if (!isEnabled() || child == null) {
                    return;
                }
                float density = host.getResources().getDisplayMetrics().density;
                if (density <= 0f) density = 1f;
                boolean dark = SettingsTheme.isDark(host.getContext());
                int divColor = dark ? 0x1AFFFFFF : 0x12000000;
                int divHeight = Math.max(1, Math.round(0.5f * density));
                styleChild(child, host instanceof ListView, density, dark, divColor, divHeight,
                        Math.round(DIVIDER_START_DP * density), Math.round(DIVIDER_END_DP * density));
                scheduleSyncPopupSize(host);
            }

            @Override
            public void onChildViewRemoved(View parent, View child) {
            }
        });
    }

    private static void scheduleSyncPopupSize(final ViewGroup host) {
        if (host == null) {
            return;
        }
        MAIN.post(() -> {
            WeakReference<PopupWindow> ref = HOST_POPUPS.get(host);
            PopupWindow popup = ref == null ? null : ref.get();
            if (popup == null || !isEnabled()) {
                return;
            }
            float density = host.getResources().getDisplayMetrics().density;
            float resolvedDensity = density > 0f ? density : 1f;
            ensureContainerChrome(host, resolvedDensity, SettingsTheme.isDark(host.getContext()));
            syncPopupSize(popup, host, resolvedDensity, false);
        });
    }

    static boolean syncPopupSize(PopupWindow popup, ViewGroup host, float density, boolean preShow) {
        if (popup == null || host == null) {
            return false;
        }
        List<View> nativeRows = new ArrayList<>();
        List<View> extraRows = new ArrayList<>();
        collectVisibleMenuRows(host, density, nativeRows, extraRows);

        int nativeCount = nativeRows.size();
        if (host instanceof ListView) {
            ListView list = (ListView) host;
            ListAdapter adapter = list.getAdapter();
            if (adapter != null) {
                int adapterNonExtra = Math.max(0, adapter.getCount() - list.getFooterViewsCount());
                nativeCount = Math.max(nativeCount, adapterNonExtra);
            }
        }
        int extraCount = extraRows.size();
        if (extraCount == 0) {
            extraCount = Math.max(0, PlusMenuExtra.expectedExtraRowCount());
        }
        int totalRows = nativeCount + extraCount;
        boolean willHaveShadowHost = preShow || host.getParent() instanceof ViewGroup;
        int extraW = willHaveShadowHost ? 2 * Math.round(SHADOW_H_DP * density) : 0;
        int extraH = willHaveShadowHost ? Math.round((SHADOW_TOP_DP + SHADOW_BOTTOM_DP) * density) : 0;
        int divHeight = Math.max(1, Math.round(0.5f * density));
        int divCount = (host instanceof ListView) ? Math.max(0, totalRows) : Math.max(0, totalRows - 1);
        int cardPad = Math.round(CARD_PADDING_DP * density);

        int cardW;
        int bodyH;
        boolean hasMeasuredRows = !nativeRows.isEmpty() || !extraRows.isEmpty();
        if (!preShow && !hasMeasuredRows) {
            return false;
        }
        if (preShow && nativeRows.isEmpty()) {
            if (totalRows < 2) {
                return false;
            }
            if (lastCardW > 0 && lastTotalH > 0
                    && Math.abs(lastSizeDensity - density) < 0.01f
                    && totalRows == lastTotalRows) {
                cardW = lastCardW;
                bodyH = lastTotalH;
            } else {
                cardW = lastCardW > 0 && Math.abs(lastSizeDensity - density) < 0.01f
                        ? lastCardW : Math.round(170f * density);
                bodyH = totalRows * Math.round(48f * density)
                        + divCount * divHeight
                        + 2 * cardPad
                        + Math.round(4f * density);
            }
        } else {
            if (totalRows < 2) {
                return false;
            }
            float maxTextPx = 0f;
            int minRowH = Math.round(ROW_MIN_HEIGHT_DP * density);
            int maxRowH = Math.round(96f * density);
            int fallbackRowH = Math.round(48f * density);
            int totalRowsH = 0;
            int measuredNativeSum = 0;
            int measuredNativeCount = 0;
            for (int i = 0; i < nativeRows.size(); i++) {
                View row = nativeRows.get(i);
                maxTextPx = Math.max(maxTextPx, measureMenuTextWidth(row, density));
                int rowH = measureSingleLineRowHeight(row, minRowH, maxRowH, fallbackRowH);
                totalRowsH += rowH;
                ViewGroup.LayoutParams lp = row.getLayoutParams();
                if (row.getHeight() > 0 || row.getMeasuredHeight() > 0 || (lp != null && lp.height > 0)) {
                    measuredNativeSum += rowH;
                    measuredNativeCount++;
                }
            }
            int measuredNativeRowH = measuredNativeCount > 0
                    ? Math.max(minRowH, Math.min(maxRowH, Math.round((float) measuredNativeSum / measuredNativeCount)))
                    : fallbackRowH;
            if (nativeCount > nativeRows.size()) {
                totalRowsH += (nativeCount - nativeRows.size()) * measuredNativeRowH;
            }
            for (int i = 0; i < extraRows.size(); i++) {
                View row = extraRows.get(i);
                if (measuredNativeCount > 0 && row.getMinimumHeight() != measuredNativeRowH) {
                    row.setMinimumHeight(measuredNativeRowH);
                }
                maxTextPx = Math.max(maxTextPx, measureMenuTextWidth(row, density));
                int extraRowH = Math.max(
                        measureSingleLineRowHeight(row, minRowH, maxRowH, measuredNativeRowH),
                        Math.min(maxRowH, row.getMinimumHeight()));
                totalRowsH += extraRowH;
            }
            if (extraCount > extraRows.size()) {
                totalRowsH += (extraCount - extraRows.size()) * measuredNativeRowH;
            }
            cardW = Math.max(Math.round(166f * density), Math.round(maxTextPx + 84f * density));
            bodyH = totalRowsH
                    + divCount * divHeight
                    + 2 * cardPad
                    + Math.round(4f * density);
            if (hasMeasuredRows && !nativeRows.isEmpty()) {
                lastCardW = cardW;
                lastTotalH = bodyH;
                lastTotalRows = totalRows;
                lastSizeDensity = density;
            }
        }

        int desiredW = cardW + extraW;
        int screenW = host.getResources().getDisplayMetrics().widthPixels;
        if (screenW > 0) {
            desiredW = Math.min(desiredW, Math.max(1, screenW - Math.round(16f * density)));
        }
        int curW = popup.getWidth() > 0 ? popup.getWidth() : host.getWidth();
        int finalW = preShow ? desiredW : Math.max(curW, desiredW);

        int desiredH = bodyH + extraH;
        int screenH = host.getResources().getDisplayMetrics().heightPixels;
        if (screenH > 0) {
            desiredH = Math.min(desiredH, Math.max(1, Math.round(screenH * 0.75f)));
        }
        int curH = popup.getHeight() > 0 ? popup.getHeight() : host.getHeight();

        if (preShow) {
            popup.setWidth(finalW);
            popup.setHeight(desiredH);
            LAST_POPUP_SIZE.put(popup, new int[]{finalW, desiredH});
            return false;
        }

        int threshold = Math.round(4f * density);
        int[] lastSize = LAST_POPUP_SIZE.get(popup);
        if (popup.isShowing()
                && (lastSize == null || lastSize[0] != finalW || lastSize[1] != desiredH)
                && (Math.abs(finalW - curW) >= threshold || Math.abs(desiredH - curH) >= threshold)) {
            LAST_POPUP_SIZE.put(popup, new int[]{finalW, desiredH});
            try {
                popup.update(finalW, desiredH);
                return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    private static void collectVisibleMenuRows(ViewGroup host, float density,
                                               List<View> nativeRows, List<View> extraRows) {
        int count = host.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = host.getChildAt(i);
            if (child == null || child.getVisibility() == View.GONE || isThinHairline(child, density)) {
                continue;
            }
            if (EXTRA_GROUP_TAG.equals(child.getTag()) && child instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) child;
                int subCount = group.getChildCount();
                for (int j = 0; j < subCount; j++) {
                    View sub = group.getChildAt(j);
                    if (sub instanceof ViewGroup && sub.getVisibility() != View.GONE && !isThinHairline(sub, density)) {
                        extraRows.add(sub);
                    }
                }
            } else if (child instanceof ViewGroup) {
                nativeRows.add(child);
            }
        }
        if (extraRows.isEmpty()) {
            ViewGroup extraGroup = PlusMenuExtra.extraGroupFor(host);
            if (extraGroup != null && extraGroup.getVisibility() != View.GONE) {
                int subCount = extraGroup.getChildCount();
                for (int j = 0; j < subCount; j++) {
                    View sub = extraGroup.getChildAt(j);
                    if (sub instanceof ViewGroup && sub.getVisibility() != View.GONE && !isThinHairline(sub, density)) {
                        extraRows.add(sub);
                    }
                }
            }
        }
    }

    private static float measureMenuTextWidth(View row, float density) {
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(row);
        for (int visited = 0; !queue.isEmpty() && visited < 48; visited++) {
            View node = queue.removeFirst();
            if (node instanceof TextView) {
                CharSequence cs = ((TextView) node).getText();
                if (cs != null && cs.length() > 0) {
                    String text = cs.toString();
                    TextPaint paint = ((TextView) node).getPaint();
                    return paint != null ? paint.measureText(text) : text.length() * 16f * density;
                }
            } else if (node instanceof ViewGroup) {
                ViewGroup vg = (ViewGroup) node;
                for (int i = 0; i < vg.getChildCount(); i++) {
                    View c = vg.getChildAt(i);
                    if (c != null) {
                        queue.addLast(c);
                    }
                }
            }
        }
        return 0f;
    }

    private static int measureSingleLineRowHeight(View row, int minRowH, int maxRowH, int fallbackRowH) {
        int h = row.getHeight() > 0 ? row.getHeight() : row.getMeasuredHeight();
        if (h <= 0) {
            ViewGroup.LayoutParams lp = row.getLayoutParams();
            if (lp != null && lp.height > 0) {
                h = lp.height;
            }
        }
        if (h <= 0) {
            return fallbackRowH;
        }
        return Math.max(minRowH, Math.min(maxRowH, h));
    }

    private static void log(String message) {
        try {
            XposedBridge.log("WEX: +菜单卡片: " + message);
        } catch (Throwable ignored) {
        }
    }

    static final class Target {
        final ViewGroup host;

        Target(ViewGroup host) {
            this.host = host;
        }
    }

    private static final class CardOutlineProvider extends ViewOutlineProvider {
        final float radius;

        CardOutlineProvider(float radius) {
            this.radius = radius;
        }

        @Override
        public void getOutline(View view, Outline outline) {
            int w = view.getWidth();
            int h = view.getHeight();
            if (w <= 0 || h <= 0) {
                outline.setEmpty();
                return;
            }
            outline.setRoundRect(0, 0, w, h, radius);
        }
    }

    static final class InsetDividerDrawable extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int color;
        private final int height;
        private final int startInset;
        private final int endInset;

        InsetDividerDrawable(int color, int height, int startInset, int endInset) {
            this.color = color;
            this.paint.setColor(color);
            this.height = height;
            this.startInset = startInset;
            this.endInset = endInset;
        }

        boolean matches(int color, int height, int startInset, int endInset) {
            return this.color == color
                    && this.height == height
                    && this.startInset == startInset
                    && this.endInset == endInset;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) {
                return;
            }
            float left = b.left + startInset;
            float right = Math.max(left, b.right - endInset);
            canvas.drawRect(left, b.top, right, b.bottom, paint);
        }

        @Override
        public int getIntrinsicHeight() {
            return height;
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            paint.setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    static final class MenuCardSurface extends Drawable {
        private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint tintPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint highlightPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final RectF strokeRect = new RectF();
        private final RectF highlightRect = new RectF();
        private final RectF destRect = new RectF();
        private final Path clipPath = new Path();
        private final RenderNode blurNode = new RenderNode("WeLiquid-plus-menu-blur");
        private final int[] hostLoc = new int[2];
        private final int[] rootLoc = new int[2];
        private WeakReference<ViewGroup> hostRef;
        private RuntimeShader colorShader;
        private RuntimeShader unpremultiplyShader;
        private RuntimeShader lensShader;
        private RuntimeShader dispersionShader;
        private LiquidGlassSettings optics = GlassMaterialSettings.optics("plus_menu");
        private Bitmap backdrop;
        private int offsetX;
        private int offsetY;
        private int srcW;
        private int srcH;
        private boolean directBackdropReady;
        private boolean directCaptureFailed;
        private int lastCardLeft = Integer.MIN_VALUE;
        private int lastCardTop = Integer.MIN_VALUE;
        private boolean nodeDirty = true;
        private float radius;
        private float density = 1f;
        private boolean dark;
        private int mode = ChatGlassSurface.LIQUID;
        private int blurDp = 8;
        private int opacity = LiquidGlassLayer.AUTO_OPACITY;
        private int cachedWidth = -1;
        private int cachedHeight = -1;
        private boolean cachedDark;
        private int cachedMode = -1;
        private int cachedBlurDp = -1;
        private int cachedOpacity = -99;

        MenuCardSurface() {
            strokePaint.setStyle(Paint.Style.STROKE);
            highlightPaint.setStyle(Paint.Style.STROKE);
        }

        void attachHost(ViewGroup host) {
            this.hostRef = host == null ? null : new WeakReference<>(host);
        }

        void invalidateBackdrop() {
            this.nodeDirty = true;
            this.directCaptureFailed = false;
            this.lastCardLeft = Integer.MIN_VALUE;
            this.lastCardTop = Integer.MIN_VALUE;
        }

        void configure(float radius, float density, boolean dark, int mode, int blurDp, int opacity) {
            float d = density > 0f ? density : 1f;
            LiquidGlassSettings next = GlassMaterialSettings.optics("plus_menu");
            if (this.radius != radius || this.density != d || this.dark != dark
                    || this.mode != mode || this.blurDp != blurDp || this.opacity != opacity || this.optics != next) {
                this.optics = next;
                this.radius = radius;
                this.density = d;
                this.dark = dark;
                this.mode = mode;
                this.blurDp = blurDp;
                this.opacity = opacity;
                this.cachedMode = -1;
                this.nodeDirty = true;
            }
            invalidateSelf();
        }

        void setBackdrop(Bitmap bmp, int offsetX, int offsetY, int srcW, int srcH) {
            if (backdrop != null && backdrop != bmp && !backdrop.isRecycled()) {
                backdrop.recycle();
            }
            this.backdrop = bmp;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            this.srcW = srcW;
            this.srcH = srcH;
            this.directBackdropReady = false;
            this.nodeDirty = true;
            invalidateSelf();
        }

        void clearBackdrop() {
            if (backdrop != null && !backdrop.isRecycled()) {
                backdrop.recycle();
            }
            backdrop = null;
            directBackdropReady = false;
            directCaptureFailed = false;
            lastCardLeft = Integer.MIN_VALUE;
            lastCardTop = Integer.MIN_VALUE;
            blurNode.discardDisplayList();
            nodeDirty = true;
        }

        boolean hasBackdrop() {
            return directBackdropReady || (backdrop != null && !backdrop.isRecycled());
        }

        @Override
        public void getOutline(Outline outline) {
            Rect b = getBounds();
            if (b.isEmpty()) {
                outline.setEmpty();
                return;
            }
            outline.setRoundRect(b.left, b.top, b.right, b.bottom, radius);
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            int width = b.width();
            int height = b.height();
            if (width <= 0 || height <= 0) {
                return;
            }
            rect.set(b.left, b.top, b.right, b.bottom);
            ensureShaders(width, height);

            boolean drewBlurredBackdrop = false;
            if (mode != ChatGlassSurface.PLAIN && canvas.isHardwareAccelerated()) {
                drewBlurredBackdrop = drawBlurredBackdrop(canvas, width, height);
            }
            if (!drewBlurredBackdrop) {
                canvas.drawRoundRect(rect, radius, radius, fillPaint);
            }

            float inset = strokePaint.getStrokeWidth() * 0.5f;
            strokeRect.set(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset);
            float innerRadius = Math.max(0f, radius - inset);
            canvas.drawRoundRect(strokeRect, innerRadius, innerRadius, strokePaint);

            if (!dark && mode != ChatGlassSurface.PLAIN) {
                float hiInset = strokePaint.getStrokeWidth() + highlightPaint.getStrokeWidth() * 0.5f;
                highlightRect.set(rect.left + hiInset, rect.top + hiInset,
                        rect.right - hiInset, rect.bottom - hiInset);
                float hiRadius = Math.max(0f, radius - hiInset);
                canvas.drawRoundRect(highlightRect, hiRadius, hiRadius, highlightPaint);
            }
        }

        private RenderEffect buildGlassEffect(int width, int height, float blurPx,
                                              float lensHeight, float lensAmount,
                                              int regL, int regT) {
            try {
                RenderEffect effect = null;
                if (mode == ChatGlassSurface.LIQUID) {
                    if (colorShader == null) {
                        colorShader = new RuntimeShader(LiquidGlassShaders.COLOR_CONTROLS);
                    }
                    colorShader.setFloatUniform("in_brightness", 0f);
                    colorShader.setFloatUniform("in_contrast", 1f);
                    colorShader.setFloatUniform("in_saturation", optics.saturation);
                    effect = RenderEffect.createRuntimeShaderEffect(colorShader, "child");
                }
                if (blurPx > 0f) {
                    effect = effect == null
                            ? RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                            : RenderEffect.createBlurEffect(blurPx, blurPx, effect, Shader.TileMode.CLAMP);
                    if (unpremultiplyShader == null) {
                        unpremultiplyShader = new RuntimeShader(LiquidGlassShaders.UNPREMULTIPLY);
                    }
                    effect = RenderEffect.createChainEffect(
                            RenderEffect.createRuntimeShaderEffect(unpremultiplyShader, "child"), effect);
                }
                if (lensHeight > 0f && lensAmount > 0f && width > 0 && height > 0) {
                    RuntimeShader shader;
                    if (optics.dispersion > 0f) {
                        if (dispersionShader == null) dispersionShader = new RuntimeShader(LiquidGlassShaders.LENS_DISPERSION);
                        shader = dispersionShader;
                        shader.setFloatUniform("chromaticAberration", optics.dispersion);
                    } else {
                        if (lensShader == null) lensShader = new RuntimeShader(LiquidGlassShaders.LENS);
                        shader = lensShader;
                    }
                    shader.setFloatUniform("size", (float) width, (float) height);
                    shader.setFloatUniform("offset", (float) regL, (float) regT);
                    shader.setFloatUniform("cornerRadii", radius, radius, radius, radius);
                    shader.setFloatUniform("refractionHeight", lensHeight);
                    shader.setFloatUniform("refractionAmount", -lensAmount);
                    shader.setFloatUniform("depthEffect", 0f);
                    RenderEffect refraction = RenderEffect.createRuntimeShaderEffect(shader, "content");
                    effect = effect == null ? refraction : RenderEffect.createChainEffect(refraction, effect);
                }
                return effect;
            } catch (Throwable error) {
                if (!loggedShaderFallback) {
                    loggedShaderFallback = true;
                    log("着色器降级仅高斯模糊: " + error.getClass().getSimpleName());
                }
                return blurPx > 0f ? RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP) : null;
            }
        }

        private boolean drawBlurredBackdrop(Canvas canvas, int width, int height) {
            float blurPx = Math.max(0f, blurDp) * density;
            float lensHeight = mode == ChatGlassSurface.LIQUID ? optics.edgeWidth * density : 0f;
            float lensAmount = lensHeight > 0f ? 24f * density * optics.refraction : 0f;
            float pad = Math.max(1f, Math.max(Math.min(blurPx * 1.5f, 36f * density), lensAmount * (1f + optics.dispersion)));
            int regL = (int) Math.floor(-pad);
            int regT = (int) Math.floor(-pad);
            int regR = (int) Math.ceil(width + pad);
            int regB = (int) Math.ceil(height + pad);
            int regW = Math.max(1, regR - regL);
            int regH = Math.max(1, regB - regT);

            final ViewGroup host = hostRef == null ? null : hostRef.get();
            View sourceRoot = host == null ? null : resolveBackdropRoot(host);
            if (sourceRoot != null && !directCaptureFailed && !recordingBackdrop) {
                try {
                    host.getLocationOnScreen(hostLoc);
                    sourceRoot.getLocationOnScreen(rootLoc);
                    int cardLeft = hostLoc[0] - rootLoc[0];
                    int cardTop = hostLoc[1] - rootLoc[1];
                    boolean intersects = cardLeft + width > 0 && cardTop + height > 0
                            && cardLeft < sourceRoot.getWidth() && cardTop < sourceRoot.getHeight();
                    if (intersects && (nodeDirty || !directBackdropReady || !blurNode.hasDisplayList()
                            || cardLeft != lastCardLeft || cardTop != lastCardTop)) {
                        blurNode.setPosition(regL, regT, regR, regB);
                        RecordingCanvas rc = blurNode.beginRecording(regW, regH);
                        try {
                            recordingBackdrop = true;
                            rc.drawColor(dark ? 0xFF111111 : 0xFFEDEDED);
                            rc.translate(-(cardLeft + regL), -(cardTop + regT));
                            rc.clipRect(cardLeft + regL, cardTop + regT, cardLeft + regR, cardTop + regB);
                            sourceRoot.draw(rc);
                        } finally {
                            recordingBackdrop = false;
                            blurNode.endRecording();
                        }
                        if (!blurNode.hasDisplayList()) {
                            throw new IllegalStateException("EmptyDisplayList");
                        }
                        blurNode.setRenderEffect(buildGlassEffect(
                                width, height, blurPx, lensHeight, lensAmount, regL, regT));
                        directBackdropReady = true;
                        lastCardLeft = cardLeft;
                        lastCardTop = cardTop;
                        nodeDirty = false;
                    }
                } catch (Throwable error) {
                    blurNode.discardDisplayList();
                    directBackdropReady = false;
                    directCaptureFailed = true;
                    nodeDirty = true;
                    if (!loggedDirectDrawError) {
                        loggedDirectDrawError = true;
                        log("同步录制背景失败，回退PixelCopy: " + error.getClass().getSimpleName());
                    }
                    if (host != null) {
                        host.post(() -> requestBackdropSnapshot(host));
                    }
                }
            } else if (sourceRoot == null && host != null && !loggedNoSource) {
                loggedNoSource = true;
                log("未找到主窗口背景视图，回退磨砂白底");
            }

            if (!directBackdropReady && backdrop != null && !backdrop.isRecycled()) {
                try {
                    if (nodeDirty || !blurNode.hasDisplayList()) {
                        blurNode.setPosition(regL, regT, regR, regB);
                        RecordingCanvas rc = blurNode.beginRecording(regW, regH);
                        try {
                            rc.drawColor(dark ? 0xFF111111 : 0xFFEDEDED);
                            destRect.set(-offsetX - regL, -offsetY - regT,
                                    -offsetX - regL + srcW, -offsetY - regT + srcH);
                            rc.drawBitmap(backdrop, null, destRect, null);
                        } finally {
                            blurNode.endRecording();
                        }
                        blurNode.setRenderEffect(buildGlassEffect(
                                width, height, blurPx, lensHeight, lensAmount, regL, regT));
                        nodeDirty = false;
                    }
                } catch (Throwable error) {
                    blurNode.discardDisplayList();
                    nodeDirty = true;
                    return false;
                }
            }

            if (!hasBackdrop() || !blurNode.hasDisplayList()) {
                return false;
            }

            clipPath.reset();
            clipPath.addRoundRect(rect, radius, radius, Path.Direction.CW);
            int save = canvas.save();
            canvas.clipPath(clipPath);
            canvas.translate(rect.left, rect.top);
            canvas.drawRenderNode(blurNode);
            canvas.translate(-rect.left, -rect.top);
            canvas.drawRect(rect.left, rect.top, rect.right, rect.bottom, tintPaint);
            canvas.restoreToCount(save);
            return true;
        }

        private void ensureShaders(int width, int height) {
            if (cachedWidth == width && cachedHeight == height && cachedDark == dark
                    && cachedMode == mode && cachedBlurDp == blurDp && cachedOpacity == opacity) {
                return;
            }
            cachedWidth = width;
            cachedHeight = height;
            cachedDark = dark;
            cachedMode = mode;
            cachedBlurDp = blurDp;
            cachedOpacity = opacity;
            nodeDirty = true;

            int topColor;
            int bottomColor;
            if (mode == ChatGlassSurface.PLAIN) {
                topColor = bottomColor = dark ? 0xFF25262A : 0xFFFCFCFC;
            } else {
                topColor = dark ? 0xF526282E : 0xF7FFFFFF;
                bottomColor = dark ? 0xF01C1E22 : 0xF2F4F6FA;
                if (opacity != LiquidGlassLayer.AUTO_OPACITY && opacity > 95) {
                    int aTop = Math.min(0xFC, Math.round(opacity * 2.55f));
                    int aBot = Math.max(dark ? 0xEC : 0xEE, aTop - 4);
                    topColor = (topColor & 0x00FFFFFF) | (aTop << 24);
                    bottomColor = (bottomColor & 0x00FFFFFF) | (aBot << 24);
                }
            }
            if (topColor == bottomColor) {
                fillPaint.setShader(null);
                fillPaint.setColor(topColor);
            } else {
                fillPaint.setShader(new LinearGradient(
                        0f, rect.top, 0f, rect.bottom,
                        topColor, bottomColor, Shader.TileMode.CLAMP));
            }

            int tintRgb = dark ? 0x191919 : 0xF7F7F7;
            int tintAlpha;
            if (opacity != LiquidGlassLayer.AUTO_OPACITY) {
                tintAlpha = Math.round(Math.max(0, Math.min(100, opacity)) * 2.55f);
            } else {
                tintAlpha = mode == ChatGlassSurface.LIQUID
                        ? (blurDp > 0 ? 102 : 0)
                        : 166;
            }
            tintPaint.setColor((tintAlpha << 24) | tintRgb);

            if (!dark) {
                strokePaint.setShader(null);
                strokePaint.setStrokeWidth(0.8f * density);
                strokePaint.setColor(0x1C000000);
                if (mode != ChatGlassSurface.PLAIN) {
                    highlightPaint.setStrokeWidth(0.9f * density);
                    highlightPaint.setShader(new LinearGradient(
                            0f, rect.top, 0f, rect.top + Math.min(rect.height() * 0.5f, 56f * density),
                            highlightColor(0x99FFFFFF), highlightColor(0x22FFFFFF), Shader.TileMode.CLAMP));
                }
            } else if (mode == ChatGlassSurface.LIQUID) {
                strokePaint.setStrokeWidth(1.0f * density);
                strokePaint.setShader(new LinearGradient(
                        0f, rect.top, 0f, rect.bottom,
                        highlightColor(0x48FFFFFF), highlightColor(0x16FFFFFF), Shader.TileMode.CLAMP));
            } else if (mode == ChatGlassSurface.FROSTED) {
                strokePaint.setShader(null);
                strokePaint.setStrokeWidth(0.85f * density);
                strokePaint.setColor(0x2EFFFFFF);
            } else {
                strokePaint.setShader(null);
                strokePaint.setStrokeWidth(0.75f * density);
                strokePaint.setColor(0x1FFFFFFF);
            }
        }

        private int highlightColor(int color) {
            return (color & 0xFFFFFF) | (Math.min(255, Math.round((color >>> 24) * optics.highlight)) << 24);
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            tintPaint.setAlpha(alpha);
            strokePaint.setAlpha(alpha);
            highlightPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            tintPaint.setColorFilter(colorFilter);
            strokePaint.setColorFilter(colorFilter);
            highlightPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
