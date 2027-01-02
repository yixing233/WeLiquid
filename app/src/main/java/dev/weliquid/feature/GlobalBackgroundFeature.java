package dev.weliquid.feature;

import android.app.Activity;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.WexStore;

/**
 * Activity 级全局背景（移植自 WeKit `ApplyGlobalBackground.kt`，GPL-3.0）。
 *
 * 在 Activity 的内容下方放置全屏壁纸。
 *  - 跳过媒体、拍摄、扫描、相册等页面；
 *  - 图片查看器附着时临时隐藏；
 *  - 不透明度 1–80%，支持透明状态栏与清除图片。
 */
public final class GlobalBackgroundFeature {

    static final String KEY_ENABLED = "global_bg_enabled";
    static final String KEY_PATH = "global_bg_path";
    static final String KEY_OPACITY = "global_bg_opacity";
    static final String KEY_STATUS_BAR = "global_bg_transparent_status_bar";

    static final int MIN_OPACITY = 1;
    static final int MAX_OPACITY = 100;
    static final float DEFAULT_OPACITY = 0.10f;

    private static final String TAG = "WEX: 全局背景: ";
    private static final String OVERLAY_TAG = "mdl_global_bg_overlay";
    private static final int TAG_URI_KEY = 0x7E000221;

    /** 直接搬自 WeKit 的黑名单（包名前缀按 `com.tencent.mm.` 展开）。 */
    static final Set<String> BLACKLISTED_ACTIVITIES = buildBlacklist();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Map<Activity, WeakReference<ImageView>> OVERLAYS =
            Collections.synchronizedMap(new WeakHashMap<Activity, WeakReference<ImageView>>());
    private static final Map<Activity, Boolean> ACTIVITIES =
            Collections.synchronizedMap(new WeakHashMap<Activity, Boolean>());
    private static final Map<Activity, Integer> STATUS_COLORS =
            Collections.synchronizedMap(new WeakHashMap<Activity, Integer>());
    private static final Set<View> ATTACHED_IMAGE_VIEWS =
            Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<View, Boolean>()));
    private static boolean initialized;

    private GlobalBackgroundFeature() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;
        try {
            XposedBridge.hookAllMethods(Activity.class, "onResume", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.thisObject instanceof Activity) {
                        Activity activity = (Activity) param.thisObject;
                        if ("com.tencent.mm".equals(activity.getPackageName())) {
                            ACTIVITIES.put(activity, Boolean.TRUE);
                            apply(activity);
                        }
                    }
                }
            });
            XposedBridge.hookAllMethods(Activity.class, "onWindowFocusChanged", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.args.length == 1 && Boolean.TRUE.equals(param.args[0])
                            && param.thisObject instanceof Activity) {
                        Activity activity = (Activity) param.thisObject;
                        if ("com.tencent.mm".equals(activity.getPackageName())) {
                            ACTIVITIES.put(activity, Boolean.TRUE);
                            apply(activity);
                        }
                    }
                }
            });
            XposedBridge.hookAllMethods(Activity.class, "onDestroy", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.thisObject instanceof Activity) {
                        Activity activity = (Activity) param.thisObject;
                        ACTIVITIES.remove(activity);
                        removeOverlay(activity);
                        restoreStatusBar(activity);
                    }
                }
            });
            log("Activity Hook 已注册");
        } catch (Throwable error) {
            log("注册失败 " + error.getClass().getSimpleName());
        }
    }

    public static void refresh() {
        Runnable task = new Runnable() {
            @Override
            public void run() {
                for (Activity activity : new ArrayList<Activity>(ACTIVITIES.keySet())) {
                    apply(activity);
                }
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            MAIN.post(task);
        }
    }

    static boolean isEnabled() {
        try {
            return WexStore.INSTANCE.getBool(KEY_ENABLED, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static float opacity() {
        try {
            String raw = WexStore.INSTANCE.getString(KEY_OPACITY, "");
            if (raw != null && raw.length() > 0) {
                float value = Float.parseFloat(raw.trim());
                return Math.min(MAX_OPACITY / 100f, Math.max(MIN_OPACITY / 100f, value));
            }
        } catch (Throwable ignored) {
        }
        return DEFAULT_OPACITY;
    }

    static boolean transparentStatusBar() {
        try {
            return WexStore.INSTANCE.getBool(KEY_STATUS_BAR, false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static String imagePath() {
        try {
            return WexStore.INSTANCE.getString(KEY_PATH, "");
        } catch (Throwable ignored) {
            return "";
        }
    }

    private static boolean translucentChat(Activity activity) {
        if (!"com.tencent.mm.ui.chatting.variants.ChattingMainUI".equals(activity.getClass().getName()))
            return false;
        // Both system notifications and the in-app sheet can open ChattingMainUI.
        android.util.TypedValue flag = new android.util.TypedValue();
        return activity.getTheme().resolveAttribute(android.R.attr.windowIsTranslucent, flag, true)
                && flag.data != 0;
    }

    static void apply(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || !"com.tencent.mm".equals(activity.getPackageName())) {
            return;
        }
        ACTIVITIES.put(activity, Boolean.TRUE);
        if (!isEnabled()) {
            removeOverlay(activity);
            restoreStatusBar(activity);
            return;
        }
        String path = imagePath();
        if (path.length() == 0 || BLACKLISTED_ACTIVITIES.contains(activity.getClass().getName())
                || translucentChat(activity)) {
            removeOverlay(activity);
            restoreStatusBar(activity);
            return;
        }
        ViewGroup decor = activity.getWindow() == null
                ? null : (ViewGroup) activity.getWindow().getDecorView();
        if (decor == null) {
            return;
        }
        try {
            ImageView overlay = findOverlay(decor);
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
                // LauncherUI resolves startup views from the original decor child at index zero.
                overlay.setTranslationZ(-2f);
                decor.addView(overlay);
            }
            OVERLAYS.put(activity, new WeakReference<ImageView>(overlay));
            if (!GlobalWallpaper.applyTo(overlay, path)) {
                removeOverlay(activity);
                restoreStatusBar(activity);
                return;
            }
            overlay.setVisibility(ATTACHED_IMAGE_VIEWS.isEmpty() ? View.VISIBLE : View.INVISIBLE);
            overlay.setImageAlpha(Math.round(opacity() * 255f));
            overlay.setTag(TAG_URI_KEY, path);
            if (transparentStatusBar()) {
                applyStatusBar(activity);
            } else {
                restoreStatusBar(activity);
            }
        } catch (Throwable error) {
            log("应用壁纸失败 " + error.getClass().getSimpleName());
        }
    }

    private static void applyStatusBar(Activity activity) {
        Window window = activity.getWindow();
        if (window == null || ChatWindowInsetsCoordinator.isTopOwned(window)) {
            return;
        }
        if (!STATUS_COLORS.containsKey(activity)) {
            STATUS_COLORS.put(activity, window.getStatusBarColor());
        }
        if (window.getStatusBarColor() != Color.TRANSPARENT) {
            window.setStatusBarColor(Color.TRANSPARENT);
        }
    }

    private static void restoreStatusBar(Activity activity) {
        Integer saved = STATUS_COLORS.remove(activity);
        if (saved == null) {
            return;
        }
        Window window = activity.getWindow();
        if (window != null && !ChatWindowInsetsCoordinator.isTopOwned(window)
                && window.getStatusBarColor() == Color.TRANSPARENT) {
            window.setStatusBarColor(saved);
        }
    }

    private static void removeOverlay(Activity activity) {
        WeakReference<ImageView> reference = OVERLAYS.remove(activity);
        ImageView overlay = reference == null ? null : reference.get();
        if (overlay != null && overlay.getParent() instanceof ViewGroup) {
            try {
                ((ViewGroup) overlay.getParent()).removeView(overlay);
            } catch (Throwable ignored) {
            }
        }
    }

    private static ImageView findOverlay(ViewGroup decor) {
        for (int i = 0; i < decor.getChildCount(); i++) {
            View child = decor.getChildAt(i);
            if (child instanceof ImageView && OVERLAY_TAG.equals(child.getTag())) {
                return (ImageView) child;
            }
        }
        return null;
    }

    /** 图片查看器等 MultiTouchImageView 附着时隐藏壁纸，全部离开后恢复。 */
    static void onImageViewAttached(View view, Activity activity) {
        synchronized (ATTACHED_IMAGE_VIEWS) {
            ATTACHED_IMAGE_VIEWS.add(view);
        }
        ImageView overlay = overlayOf(activity);
        if (overlay != null) {
            overlay.setVisibility(View.INVISIBLE);
        }
    }

    static void onImageViewDetached(View view, Activity activity) {
        synchronized (ATTACHED_IMAGE_VIEWS) {
            ATTACHED_IMAGE_VIEWS.remove(view);
        }
        if (ATTACHED_IMAGE_VIEWS.isEmpty()) {
            ImageView overlay = overlayOf(activity);
            if (overlay != null) {
                overlay.setVisibility(View.VISIBLE);
            }
        }
    }

    private static ImageView overlayOf(Activity activity) {
        WeakReference<ImageView> reference = OVERLAYS.get(activity);
        return reference == null ? null : reference.get();
    }

    private static Set<String> buildBlacklist() {
        String host = "com.tencent.mm.";
        Set<String> set = new HashSet<String>();
        // The group @ picker is a transparent sheet over the current chat.
        set.add(host + "ui.halfscreen.HalfScreenTransparentActivity");
        set.add(host + "ui.halfscreen.HalfScreenTransparentActivityForTool");
        set.add(host + "ui.bizchat.BizChatAtSomeoneUI");
        set.add(host + "plugin.sns.ui.SnsOnlineVideoActivity");
        set.add(host + "plugin.recordvideo.activity.MMRecordUI");
        set.add(host + "plugin.fav.ui.detail.FavoriteImgDetailUI");
        set.add(host + "plugin.scanner.ui.BaseScanUI");
        set.add(host + "plugin.finder.ui.FinderHomeAffinityUI");
        set.add(host + "plugin.lite.ui.WxaLiteAppLiteUI");
        set.add(host + "ui.chatting.gallery.ImageGalleryUI");
        set.add(host + "ui.chatting.gallery.ImageGalleryGridUI");
        set.add(host + "plugin.subapp.ui.gallery.GestureGalleryUI");
        set.add(host + "plugin.gallery.picker.view.ImageCropUI");
        set.add(host + "plugin.sns.ui.SnsBrowseUI");
        // This translucent preview must show the timeline underneath, not a new wallpaper.
        set.add(host + "plugin.sns.ui.widget.SnsCommentEmoticonDetailUI");
        set.add(host + "plugin.sns.ui.SnsCommentImageFlowUI");
        set.add(host + "plugin.finder.ui.FinderShareFeedRelUI");
        set.add(host + "plugin.gallery.ui.ImagePreviewUI");
        set.add(host + "plugin.gallery.ui.AlbumPreviewUI");
        // Translucent handoff between the picker and chat while the images are queued.
        set.add(host + "ui.chatting.SendImgProxyUI");
        set.add(host + "plugin.luckymoney.ui.LuckyMoneyBeforeDetailUI");
        set.add(host + "plugin.location_soso.SoSoProxyUI");
        set.add(host + "plugin.finder.feed.ui.FinderProfileTimeLineUI");
        set.add(host + "plugin.sns.ui.SnsGalleryUI");
        set.add(host + "pluginsdk.ui.ProfileHdHeadImg");
        set.add(host + "plugin.brandservice.ui.timeline.preload.ui.TmplWebViewMMUI");
        set.add(host + "plugin.voip.ui.VideoActivity");
        return Collections.unmodifiableSet(set);
    }

    private static void log(String message) {
        try {
            XposedBridge.log(TAG + message);
        } catch (Throwable ignored) {
        }
    }
}
