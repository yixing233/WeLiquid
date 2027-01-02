package dev.weliquid.feature;

import android.app.Activity;
import android.content.Context;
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
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowInsetsController;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.WexStore;

/** Standard WeChat action bars. Each native view still owns its action, ripple and menu. */
public final class NativeTopBarCards {
    private static final int PERMISSION_BAR = 0x7f09692e;
    private static final int PERMISSION_BACK = 0x7f09070a;
    private static final int PROFILE_CONTENT = 0x7f0947e0;
    private static final int PROFILE_HEADER = 0x7f0915b1;
    private static final int PROFILE_DETAILS = 0x7f0915ad;
    private static final String READER = "com.tencent.mm.pluginsdk.ui.tools.MiniQBReaderUI";
    private static final String CHAT_MEDIA = "com.tencent.mm.ui.chatting.gallery.ImageGalleryUI";
    private static final String ADD_FRIENDS = "com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsUI";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<Activity, Watcher> WATCHERS = new WeakHashMap<>();
    private static final WeakHashMap<Object, Watcher> EMBEDDED_WATCHERS = new WeakHashMap<>();
    private static boolean initialized;

    private NativeTopBarCards() { }

    static float buttonDiameter(View toolbar, float density) {
        return Math.max(0f, Math.min(48f * density, toolbar.getHeight() - 8f * density));
    }

    static float buttonInset(float density) { return 10f * density; }

    static void init() { init(false); }

    /** MiniQB is hosted in :tools. Do not bootstrap other features in that process. */
    public static void initReader() { init(true); }

    private static synchronized void init(boolean readerOnly) {
        if (initialized) return;
        initialized = true;
        XposedBridge.hookAllMethods(Activity.class, "onPostResume", new XC_MethodHook() {
            @Override protected void afterHookedMethod(MethodHookParam param) {
                try {
                    if (param.hasThrowable() || !(param.thisObject instanceof Activity)) return;
                    Activity activity = (Activity) param.thisObject;
                    if (readerOnly) {
                        if (!READER.equals(activity.getClass().getName())) return;
                        WexStore.INSTANCE.invalidateCache();
                        GlassMaterialSettings.refresh();
                        LiquidGlassSettings.refresh();
                    }
                    if (!eligible(activity)) return;
                    Watcher existing = WATCHERS.get(activity);
                    boolean litePreview = AttachmentPageStyle.isLitePreview(activity);
                    if (existing != null && litePreview != existing.litePreview) {
                        release(activity);
                        existing = null;
                    }
                    if (existing != null && litePreview) {
                        existing.attachment.setEnabled(enabled());
                        return;
                    }
                    if (existing != null && existing.media != null && existing.toolbar == null) {
                        existing.media.setEnabled(enabled());
                        if (existing.media.bound()) return;
                    }
                    if (existing != null && existing.toolbar != null && existing.toolbar.isAttachedToWindow()) {
                        existing.ensureObserver();
                        existing.onPreDraw();
                        existing.refreshGlass();
                        existing.toolbar.invalidate();
                        return;
                    }
                    release(activity);
                    Watcher watcher = new Watcher(activity, null, activity.getClass().getName(), litePreview);
                    WATCHERS.put(activity, watcher);
                    watcher.discover(0);
                } catch (Throwable ignored) { }
            }
        });
        XposedBridge.hookAllMethods(Activity.class, "onStop", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (param.thisObject instanceof Activity) {
                        Watcher watcher = WATCHERS.get((Activity) param.thisObject);
                        if (watcher != null) watcher.pauseBackdrop();
                        for (Watcher embedded : new ArrayList<>(EMBEDDED_WATCHERS.values())) {
                            if (embedded.activity == param.thisObject) embedded.pauseBackdrop();
                        }
                    }
                } catch (Throwable ignored) { }
            }
        });
        XposedBridge.hookAllMethods(Activity.class, "onDestroy", new XC_MethodHook() {
            @Override protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (param.thisObject instanceof Activity) {
                        release((Activity) param.thisObject);
                        for (Iterator<Watcher> it = EMBEDDED_WATCHERS.values().iterator(); it.hasNext();) {
                            Watcher embedded = it.next();
                            if (embedded.activity == param.thisObject) { embedded.dispose(); it.remove(); }
                        }
                    }
                } catch (Throwable ignored) { }
            }
        });
    }

    private static boolean enabled() {
        try { return WexStore.INSTANCE.getBool(HomeTopBarCards.KEY_ENABLED, true); }
        catch (RuntimeException error) { return true; }
    }

    private static boolean overlayEnabled() {
        try { return WexStore.INSTANCE.getBool(HomeTopBarCards.KEY_OVERLAY, true); }
        catch (RuntimeException error) { return true; }
    }

    static boolean previewGradient() { return overlayEnabled() && progressiveEnabled(); }

    private static boolean progressiveEnabled() {
        try { return WexStore.INSTANCE.getBool(HomeTopBarCards.KEY_PROGRESSIVE, true); }
        catch (RuntimeException error) { return true; }
    }

    /** Settings or card material changed. */
    static void refresh() {
        MAIN.post(() -> {
            try {
                boolean on = enabled();
                List<Watcher> watchers = new ArrayList<>(WATCHERS.values());
                watchers.addAll(EMBEDDED_WATCHERS.values());
                for (Watcher watcher : watchers) {
                    if (watcher.attachment != null) watcher.attachment.setEnabled(on);
                    if (watcher.media != null) watcher.media.setEnabled(on);
                    if (!on) watcher.clearDressing();
                    else if (watcher.toolbar != null && watcher.toolbar.isAttachedToWindow()) {
                        watcher.onPreDraw();
                        watcher.refreshGlass();
                        watcher.toolbar.invalidate();
                    }
                }
            } catch (Throwable ignored) { }
        });
    }

    static boolean isFilePreview(String name) {
        return switch (name) {
            case READER, CHAT_MEDIA, "com.tencent.mm.ui.chatting.AppAttachNewDownloadUI",
                    "com.tencent.mm.ui.chatting.TextPreviewUI",
                    "com.tencent.mm.ui.chatting.gallery.ImageGalleryGridUI",
                    "com.tencent.mm.ui.chatting.gallery.MediaHistoryGalleryUI",
                    "com.tencent.mm.ui.chatting.history.MsgHistoryGalleryUI",
                    "com.tencent.mm.ui.media.MediaGalleryContainerUI",
                    "com.tencent.mm.plugin.qqmail.ui.CompressPreviewUI",
                    "com.tencent.mm.plugin.qqmail.ui.AttachDownloadPage",
                    "com.tencent.mm.plugin.qqmail.ui.MailImageDownloadUI",
                    "com.tencent.mm.plugin.choosemsgfile.ui.ChooseMsgFileShowUI",
                    "com.tencent.mm.plugin.record.ui.RecordMsgFileUI",
                    "com.tencent.mm.plugin.component.editor.EditorFileUI",
                    "com.tencent.mm.plugin.fav.ui.detail.FavoriteFileDetailUI",
                    "com.tencent.mm.plugin.fav.ui.FavImgGalleryUI",
                    "com.tencent.mm.plugin.fav.ui.gallery.FavMediaGalleryUI" -> true;
            default -> false;
        };
    }

    private static boolean eligible(Activity activity) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()
                || !"com.tencent.mm".equals(activity.getPackageName())) return false;
        // The picker switches between the grid and full-screen selection during send.
        // Promoting its bar changes the grid inset and exposes the window below it.
        switch (activity.getClass().getName()) {
            case "com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI",
                    "com.tencent.mm.plugin.gallery.ui.ImagePreviewUI" -> { return false; }
        }
        if (isFilePreview(activity.getClass().getName()) || SecondaryWallpaper.isChatHistory(activity.getClass().getName())) return true;
        for (Class<?> type = activity.getClass(); type != null && type != Activity.class; type = type.getSuperclass()) {
            String name = type.getName();
            if (name.equals("com.tencent.mm.ui.LauncherUI") || name.contains(".chatting.")
                    || name.contains("Chatting")
                    || name.contains(".forcenotify.")
                    || name.equals("com.tencent.mm.framework.app.UIPageFragmentActivity")
                    || name.contains(".kinda.")
                    || name.contains(".plugin.offline.")
                    || name.contains(".plugin.collect.")
                    || name.endsWith(".SnsTimeLineUI") || name.endsWith(".ImproveSnsTimelineUI")) return false;
        }
        return true;
    }

    private static void release(Activity activity) {
        Watcher watcher = WATCHERS.remove(activity);
        if (watcher != null) watcher.dispose();
    }

    /** VAS pages share LauncherUI but own a separate toolbar and content subtree. */
    static void syncEmbedded(Object owner, Activity activity, View root) {
        syncEmbedded(owner, activity, root, activity.getClass().getName());
    }

    static void syncEmbedded(Object owner, Activity activity, View root, String page) {
        Watcher watcher = EMBEDDED_WATCHERS.get(owner);
        if (watcher == null || watcher.scopeRoot != root || !watcher.page.equals(page)) {
            releaseEmbedded(owner);
            watcher = new Watcher(activity, root, page, false);
            EMBEDDED_WATCHERS.put(owner, watcher);
        }
        if (watcher.toolbar == null || !watcher.toolbar.isAttachedToWindow()) watcher.discover(0);
        else {
            watcher.ensureObserver(); watcher.onPreDraw(); watcher.refreshGlass();
        }
    }

    static void releaseEmbedded(Object owner) {
        Watcher watcher = EMBEDDED_WATCHERS.remove(owner);
        if (watcher != null) watcher.dispose();
    }

    private static void log(String message) {
        try { XposedBridge.log("WEX: 次级顶栏: " + message); }
        catch (Throwable ignored) { }
    }

    private static boolean isContactProfile(String page) {
        return page.equals("com.tencent.mm.plugin.profile.ui.ContactInfoUI")
                || page.equals("com.tencent.mm.plugin.profile.ui.ContactMoreInfoUI")
                || page.equals("com.tencent.mm.plugin.profile.ui.ContactMoreInfoUIWxContact")
                || page.equals("com.tencent.mm.plugin.profile.ui.ProfileSettingUI")
                || page.equals("com.tencent.mm.plugin.profile.ui.PermissionSettingUI")
                || page.equals("com.tencent.mm.plugin.profile.ui.PermissionSettingUI2");
    }

    private static boolean isChatInfo(String page) {
        return page.equals("com.tencent.mm.ui.SingleChatInfoUI")
                || page.equals("com.tencent.mm.chatroom.ui.ChatroomInfoUI");
    }

    private static final String FACING_GROUP = "com.tencent.mm.plugin.pwdgroup.ui.FacingCreateChatRoomAllInOneUI";

    private static boolean fixedWallpaperBar(String page) {
        return switch (page) {
            case ADD_FRIENDS, FACING_GROUP, "com.tencent.mm.ui.mvvm.MvvmContactListUI",
                    "com.tencent.mm.ui.contact.GroupCardSelectUI",
                    "com.tencent.mm.ui.AlbumUI",
                    "com.tencent.mm.plugin.fts.ui.FTSMainUI",
                    "com.tencent.mm.plugin.setting.ui.setting.SettingsUI",
                    "com.tencent.mm.plugin.setting.ui.setting_new.SettingsNewUI",
                    "com.tencent.mm.plugin.setting.ui.setting_new.SearchSettingsUI",
                    "com.tencent.mm.ui.conversation.ConvBoxServiceConversationUI",
                    "com.tencent.mm.ui.brandservice.BrandServiceTimelineUI",
                    "com.tencent.mm.plugin.sns.ui.SnsCommentDetailUI",
                    "com.tencent.mm.plugin.sns.ui.SnsMsgUIWithRelevance",
                    "com.tencent.mm.plugin.sns.ui.SnsMsgUIWithAll", "com.tencent.mm.plugin.sns.ui.SnsMsgUI",
                    "com.tencent.mm.ui.contact.ChatroomContactUI",
                    "com.tencent.mm.ui.contact.OpenIMAddressUI",
                    "com.tencent.mm.ui.contact.OnlyChatContactMgrUI",
                    "com.tencent.mm.plugin.label.ui.ContactLabelManagerUI",
                    "com.tencent.mm.plugin.brandservice.ui.BrandServiceIndexUI",
                    "com.tencent.mm.plugin.brandservice.ui.EnterpriseBizContactListUI",
                    "com.tencent.mm.plugin.subapp.ui.friend.FMessageConversationUI",
                    "com.tencent.mm.ui.chatting.AppAttachNewDownloadUI",
                    "com.tencent.mm.plugin.mall.ui.MallIndexUIv2", "com.tencent.mm.plugin.mall.ui.MallIndexUI",
                    "com.tencent.mm.plugin.fav.ui.FavoriteIndexUI" -> true;
            default -> isChatInfo(page) || isContactProfile(page) || SecondaryWallpaper.isChatHistory(page);
        };
    }

    private static final class Watcher implements ViewTreeObserver.OnPreDrawListener {
        final Activity activity;
        final View scopeRoot;
        final AttachmentPageStyle attachment;
        final boolean litePreview;
        final boolean watchWindow;
        final String page;
        final MediaPreviewStyle media;
        final IconScan scan = new IconScan();
        View toolbar;
        ViewTreeObserver observer;
        Dressing dressing;
        int preDrawSkips;

        Watcher(Activity activity, View scopeRoot, String page, boolean litePreview) {
            this.activity = activity;
            this.scopeRoot = scopeRoot;
            this.page = page;
            this.litePreview = litePreview;
            watchWindow = isChatInfo(page) || (scopeRoot != null && fixedWallpaperBar(page));
            View root = scopeRoot != null ? scopeRoot : activity.getWindow().getDecorView();
            attachment = litePreview || page.equals("com.tencent.mm.ui.chatting.AppAttachNewDownloadUI")
                    ? new AttachmentPageStyle(root, litePreview) : null;
            media = CHAT_MEDIA.equals(page) || page.equals("com.tencent.mm.ui.media.MediaGalleryContainerUI")
                    ? new MediaPreviewStyle(root) : null;
        }

        void discover(int attempt) {
            if ((WATCHERS.get(activity) != this && !EMBEDDED_WATCHERS.containsValue(this))
                    || activity.isFinishing() || activity.isDestroyed()
                    || activity.getWindow() == null) return;
            View decor = scopeRoot != null ? scopeRoot : activity.getWindow().getDecorView();
            if (watchWindow) {
                // Chat info and VAS can resume before layout. Observe the window so the first
                // measured frame gets the glass bar without waiting for the 150ms retry.
                if (observer == null || !observer.isAlive()) {
                    observer = activity.getWindow().getDecorView().getViewTreeObserver();
                    observer.addOnPreDrawListener(this);
                }
                return;
            }
            if (attachment != null && attempt == 0) attachment.setEnabled(enabled());
            if (litePreview) return; // Flutter owns the actions. There is no Android Toolbar to discover.
            if (media != null && attempt == 0) media.setEnabled(enabled());
            if (media != null && media.bound()) return;
            toolbar = findBar(decor, attempt);
            if ((HomeWallpaperFeature.isFolded(activity) || fixedWallpaperBar(page))
                    && scopeRoot == null && (toolbar == null || !toolbar.isAttachedToWindow())
                    && attempt == 0) {
                // These bars can attach after onPostResume. Don't show native chrome for the 150ms retry interval.
                decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                    @Override public boolean onPreDraw() {
                        decor.getViewTreeObserver().removeOnPreDrawListener(this);
                        if (WATCHERS.get(activity) != Watcher.this) return true;
                        toolbar = findBar(decor, 0);
                        if (toolbar == null || !toolbar.isAttachedToWindow()) { discover(1); return true; }
                        ensureObserver();
                        return Watcher.this.onPreDraw();
                    }
                });
                return;
            }
            if (toolbar == null || !toolbar.isAttachedToWindow()) {
                if (attempt < 10) MAIN.postDelayed(() -> discover(attempt + 1), 150L);
                return;
            }
            ensureObserver();
            onPreDraw();
        }

        void ensureObserver() {
            if (toolbar != null && (observer == null || !observer.isAlive())) {
                observer = toolbar.getViewTreeObserver();
                observer.addOnPreDrawListener(this);
            }
        }

        private View findBar(View root, int attempt) {
            View bar = findTopBar(root);
            if (isFilePreview(page) && (bar == null || iconTargets(bar).isEmpty())) {
                View preview = findPreviewBar(root);
                if (preview != null || attempt < 10) return preview;
            }
            return bar;
        }

        void pauseBackdrop() {
            if (dressing != null) dressing.pauseBackdrop();
        }

        void refreshGlass() {
            if (dressing != null) dressing.refreshGlass();
        }

        @Override public boolean onPreDraw() {
            // Android merges a detached decor's observer into the window on attach.
            if (watchWindow && observer != null && !observer.isAlive())
                observer = activity.getWindow().getDecorView().getViewTreeObserver();
            if (watchWindow && (toolbar == null || !toolbar.isAttachedToWindow())) {
                if (toolbar != null) clearDressing();
                toolbar = findBar(scopeRoot != null ? scopeRoot : activity.getWindow().getDecorView(), 0);
                if (toolbar == null || !toolbar.isAttachedToWindow()) return true;
            }
            if (!toolbar.isAttachedToWindow()) {
                dispose();
                MAIN.post(() -> discover(0));
                return true;
            }
            if (!enabled() || (fixedWallpaperBar(page) && !page.equals("com.tencent.mm.ui.chatting.AppAttachNewDownloadUI")
                    && FeedCards.wallpaper(toolbar) == null)) {
                clearDressing();
                preDrawSkips = 0;
                return true;
            }
            if (!toolbar.isShown() || toolbar.getWidth() <= 0 || toolbar.getHeight() <= 0) {
                preDrawSkips = 0;
                return true;
            }
            try {
                List<View> icons = iconTargets(toolbar, scan);
                // The chat-info back icon may bind a frame later than the white bar.
                if (icons.isEmpty() && !isChatInfo(page)) {
                    clearDressing();
                    preDrawSkips = 0;
                } else {
                    if (dressing == null) dressing = new Dressing(activity, toolbar,
                            scopeRoot != null ? scopeRoot : activity.findViewById(android.R.id.content), scopeRoot, page);
                    boolean layoutMutated = dressing.update(icons);
                    if (layoutMutated && preDrawSkips < 4) {
                        preDrawSkips++;
                        return false;
                    }
                    preDrawSkips = 0;
                }
            } catch (Throwable ignored) {
                if (scopeRoot == null) release(activity);
                else clearDressing();
            } finally {
                scan.clear();
            }
            return true;
        }

        void dispose() {
            if (media != null) media.setEnabled(false);
            if (attachment != null) attachment.setEnabled(false);
            if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
            observer = null;
            preDrawSkips = 0;
            clearDressing();
        }

        void clearDressing() {
            if (dressing != null) { dressing.dispose(); dressing = null; }
        }
    }

    /** Locate standard AppCompat or custom WeChat top bars across subpages. */
    static View findTopBar(View decor) {
        if (decor == null || decor.getWidth() <= 0) return null;
        float density = decor.getResources().getDisplayMetrics().density;
        int minWidth = Math.round(decor.getWidth() * 0.85f);
        int maxHeight = Math.round(120f * density);
        int minStandaloneHeight = Math.round(32f * density);
        int minCustomHeight = Math.round(36f * density);
        int maxTop = Math.round(120f * density);
        int[] origin = new int[2], at = new int[2];
        decor.getLocationInWindow(origin);

        View fallbackToolbar = null;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(decor);
        for (int visited = 0; !queue.isEmpty() && visited < 512; visited++) {
            View view = queue.removeFirst();
            if (!visible(view)) continue;
            if (is(view.getClass(), "androidx.appcompat.widget.Toolbar")) {
                if (findAncestor(view, "com.tencent.kinda.framework.app.KindaPlatformLayout") != null) continue;
                int w = view.getWidth(), h = view.getHeight();
                View p = parent(view);
                if (w >= minWidth && h <= maxHeight) {
                    if (p != null && visible(p) && is(p.getClass(), "androidx.appcompat.widget.ActionBarContainer")) {
                        return view;
                    }
                    view.getLocationInWindow(at);
                    int relTop = at[1] - origin[1];
                    if (fallbackToolbar == null && relTop <= maxTop && h >= minStandaloneHeight) {
                        fallbackToolbar = view;
                    }
                }
                continue;
            }
            if (scroller(view) || isWeb(view.getClass())) continue;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
            }
        }
        if (fallbackToolbar != null) return fallbackToolbar;

        int backId = decor.getResources().getIdentifier("actionbar_up_indicator", "id", "com.tencent.mm");
        View back = backId == 0 ? null : decor.findViewById(backId);
        if (back == null) {
            // Permission detail uses its own title/back frame rather than an ActionBar.
            View permissionBar = decor.findViewById(PERMISSION_BAR);
            View permissionBack = permissionBar == null ? null : permissionBar.findViewById(PERMISSION_BACK);
            if (permissionBack instanceof ImageView && permissionBack.isClickable() && visible(permissionBack)) {
                back = permissionBack;
            }
        }
        if (back == null || !visible(back)
                || findAncestor(back, "com.tencent.kinda.framework.app.KindaPlatformLayout") != null) return null;
        View content = decor.findViewById(android.R.id.content);
        for (View current = parent(back); current != null && current != decor && current != content;
             current = parent(current)) {
            if (!visible(current) || !(current instanceof ViewGroup)) continue;
            int w = current.getWidth(), h = current.getHeight();
            if (w >= minWidth && h >= minCustomHeight && h <= maxHeight) {
                current.getLocationInWindow(at);
                if (at[1] - origin[1] <= maxTop) return current;
            }
        }
        return null;
    }

    // Some file viewers inflate a plain action row after creating the reader. Only consider
    // compact, full-width top rows with clickable images on both edges, outside the document.
    static View findPreviewBar(View root) {
        float d = root.getResources().getDisplayMetrics().density;
        int width = root.getWidth();
        if (width <= 0) return null;
        int[] origin = new int[2], at = new int[2];
        root.getLocationInWindow(origin);
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int i = 0; !queue.isEmpty() && i < 128; i++) {
            View v = queue.removeFirst();
            if (!(v instanceof ViewGroup group) || !visible(v) || scroller(v) || isWeb(v.getClass())
                    || v.getWidth() < width * .85f) continue;
            v.getLocationInWindow(at);
            int y = at[1] - origin[1];
            if (y > 80 * d) continue;
            if (v != root && y >= 0 && v.getHeight() >= 36 * d && v.getHeight() <= 72 * d
                    && iconTargets(v).size() >= 2) return v;
            for (int j = 0; j < group.getChildCount(); j++) queue.addLast(group.getChildAt(j));
        }
        return null;
    }

    /** Prefer the visible image center over the size of its native click target. */
    private static final class IconScan {
        final int[] origin = new int[2], at = new int[2];
        final ArrayDeque<View> queue = new ArrayDeque<>();
        final ArrayList<View> owners = new ArrayList<>();
        final ArrayList<View> icons = new ArrayList<>();
        final Comparator<View> byCenter = Comparator.comparingInt(view -> {
            view.getLocationInWindow(at);
            return at[0] + view.getWidth() / 2;
        });
        int backId;

        void clear() {
            queue.clear();
            owners.clear();
            icons.clear();
        }
    }

    static List<View> iconTargets(View toolbar) {
        return iconTargets(toolbar, new IconScan());
    }

    private static List<View> iconTargets(View toolbar, IconScan scan) {
        if (!visible(toolbar) || !(toolbar instanceof ViewGroup)) return List.of();
        int[] origin = scan.origin, at = scan.at;
        toolbar.getLocationInWindow(origin);
        float w = toolbar.getWidth();

        if (scan.backId == 0) {
            scan.backId = toolbar.getResources().getIdentifier("actionbar_up_indicator", "id", "com.tencent.mm");
        }
        View back = scan.backId == 0 ? null : toolbar.findViewById(scan.backId);
        if (back != null) {
            if (!visible(back)) {
                back = null;
            } else {
                View backOwner = back.isClickable() ? back : actionOwner(back, toolbar);
                back.getLocationInWindow(at);
                float backCenter = at[0] - origin[0] + back.getWidth() / 2f;
                if (backOwner == null || backCenter > w * 0.4f) {
                    back = null;
                } else {
                    back = backOwner;
                }
            }
        }

        View left = null;
        int leftArea = -1;
        if (back != null) {
            if (back instanceof ImageView && ((ImageView) back).getDrawable() != null
                    && back.getWidth() < w * 0.3f) {
                left = back;
            } else {
                ArrayDeque<View> backQueue = scan.queue;
                backQueue.add(back);
                for (int count = 0; !backQueue.isEmpty() && count < 64; count++) {
                    View child = backQueue.removeFirst();
                    if (!visible(child)) continue;
                    if (child instanceof ImageView && ((ImageView) child).getDrawable() != null
                            && child.getWidth() < w * 0.3f) {
                        int area = child.getWidth() * child.getHeight();
                        if (area > leftArea) {
                            leftArea = area;
                            left = child;
                        }
                    }
                    if (child instanceof ViewGroup) {
                        ViewGroup group = (ViewGroup) child;
                        for (int i = 0; i < group.getChildCount(); i++) backQueue.addLast(group.getChildAt(i));
                    }
                }
                backQueue.clear();
            }
        }

        float fallbackLeftX = Float.MAX_VALUE;
        List<View> owners = scan.owners;
        List<View> icons = scan.icons;

        ArrayDeque<View> queue = scan.queue;
        queue.add(toolbar);
        for (int count = 0; !queue.isEmpty() && count < 128; count++) {
            View child = queue.removeFirst();
            if (!visible(child)) continue;
            if (child instanceof EditText) return List.of();
            if (child instanceof ImageView && ((ImageView) child).getDrawable() != null
                    && child.getWidth() < w * 0.3f) {
                if (back == null || !contains(back, child)) {
                    child.getLocationInWindow(at);
                    float x = at[0] - origin[0] + child.getWidth() / 2f;
                    View owner = actionOwner(child, toolbar);
                    if (back == null && x <= w * 0.22f && owner != null && x < fallbackLeftX) {
                        fallbackLeftX = x;
                        left = child;
                    } else if (x >= w * 0.58f && owner != null) {
                        int idx = owners.indexOf(owner);
                        if (idx < 0) {
                            owners.add(owner);
                            icons.add(child);
                        } else {
                            View previous = icons.get(idx);
                            if (child.getWidth() * child.getHeight() > previous.getWidth() * previous.getHeight())
                                icons.set(idx, child);
                        }
                    }
                }
            }
            if (child instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) child;
                for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
            }
        }
        if (left == null) return List.of();
        icons.add(0, left);
        if (icons.size() > 1) icons.sort(scan.byCenter);
        return icons;
    }

    private static boolean is(Class<?> type, String name) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            if (name.equals(current.getName())) return true;
        }
        return false;
    }

    private static boolean isWeb(Class<?> type) {
        for (Class<?> current = type; current != null && current != Object.class; current = current.getSuperclass()) {
            String name = current.getName();
            if ("android.webkit.WebView".equals(name) || name.contains("WebView") || name.contains("XWeb")) {
                return true;
            }
        }
        return false;
    }

    private static boolean scroller(View view) {
        if (!(view instanceof ViewGroup)) return false;
        if (view instanceof AbsListView || view instanceof ScrollView) return true;
        Class<?> type = view.getClass();
        return is(type, "androidx.recyclerview.widget.RecyclerView")
                || is(type, "androidx.core.widget.NestedScrollView")
                || is(type, "android.support.v7.widget.RecyclerView")
                || is(type, "android.support.v4.widget.NestedScrollView");
    }

    private static boolean visible(View view) {
        return view.isShown() && view.getAlpha() > 0f && view.getWidth() > 0 && view.getHeight() > 0;
    }

    private static View actionOwner(View image, View toolbar) {
        for (View view = image; view != null && view != toolbar; view = parent(view)) {
            if (view.getWidth() > toolbar.getWidth() * .32f) return null;
            if (view.isClickable() || view.isLongClickable()) return view;
        }
        return null;
    }

    private static View parent(View view) {
        return view.getParent() instanceof View ? (View) view.getParent() : null;
    }

    private static boolean contains(View root, View view) {
        for (View current = view; current != null; current = parent(current)) if (current == root) return true;
        return false;
    }

    private static View findAncestor(View start, String className) {
        for (View current = start; current != null; current = parent(current)) {
            if (is(current.getClass(), className)) return current;
        }
        return null;
    }

    private static boolean isOpaque(Drawable d) {
        if (d == null) return false;
        if (d instanceof ColorDrawable) return Color.alpha(((ColorDrawable) d).getColor()) >= 128;
        return d.getOpacity() != PixelFormat.TRANSPARENT;
    }

    private static boolean isSaturatedColor(Drawable d) {
        if (!(d instanceof ColorDrawable)) return false;
        int c = ((ColorDrawable) d).getColor();
        if (Color.alpha(c) < 128) return false;
        int r = (c >>> 16) & 0xFF, g = (c >>> 8) & 0xFF, b = c & 0xFF;
        return Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 24;
    }

    private static void setOverlayMode(View overlay, boolean enabled) {
        if (overlay == null) return;
        try {
            overlay.getClass().getMethod("setOverlayMode", boolean.class).invoke(overlay, enabled);
        } catch (Throwable ignored) { }
    }

    private static boolean hasVisibleLeafContent(View root) {
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 64; visited++) {
            View view = queue.removeFirst();
            if (!visible(view)) continue;
            if (view instanceof TextView || view instanceof ImageView) return true;
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
            }
        }
        return false;
    }

    private static int ancestorPaddingTop(View scroller, View content) {
        if (scroller == null || content == null) return 0;
        int sum = 0;
        for (View current = parent(scroller); current != null; current = parent(current)) {
            sum += Math.max(0, current.getPaddingTop());
            if (current == content) break;
        }
        return sum;
    }

    private static boolean hasUnsupportedSurface(View root) {
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 300; visited++) {
            View view = queue.removeFirst();
            if (!visible(view)) continue;
            Class<?> type = view.getClass();
            if (is(type, "android.view.SurfaceView")
                    || is(type, "android.view.TextureView")
                    || isWeb(type)) {
                return true;
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
            }
        }
        return false;
    }

    private static boolean isRecyclerView(View view) {
        if (!(view instanceof ViewGroup)) return false;
        Class<?> type = view.getClass();
        return is(type, "androidx.recyclerview.widget.RecyclerView")
                || is(type, "android.support.v7.widget.RecyclerView");
    }

    private static int scrollerVisualTop(View scroller, View content) {
        int top = NavigationBottomSpace.layoutTop(scroller);
        for (View child = scroller; child != null && child != content; child = parent(child)) {
            View p = parent(child);
            if (p == null) break;
            if (!scroller(p)) {
                int sy = p.getScrollY();
                if (sy > 0 && sy == child.getTop()) top -= sy;
            }
        }
        return top;
    }

    private static boolean centredInContent(View view, View content) {
        if (view == null || content == null) return false;
        int w = content.getWidth();
        if (w <= 0) return true;
        int[] cAt = new int[2], vAt = new int[2];
        content.getLocationInWindow(cAt);
        view.getLocationInWindow(vAt);
        float center = vAt[0] + view.getWidth() / 2f;
        return center >= cAt[0] && center <= cAt[0] + w;
    }

    private static boolean hasVerticalTranslation(View view) {
        for (View current = view; current != null; current = parent(current)) {
            if (Math.abs(current.getTranslationY()) > 0.5f) return true;
        }
        return false;
    }

    private static boolean isEmptyScrollBackdrop(View view) {
        if (!(view instanceof ViewGroup) || view instanceof AbsListView || isRecyclerView(view)) return false;
        ViewGroup group = (ViewGroup) view;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.GONE && child.getHeight() > 0) return false;
        }
        return true;
    }

    private static boolean hasSiblingBranch(View view) {
        View p = parent(view);
        if (!(p instanceof ViewGroup)) return false;
        ViewGroup group = (ViewGroup) p;
        for (int i = 0; i < group.getChildCount(); i++) {
            View sib = group.getChildAt(i);
            if (sib != view && visible(sib) && sib instanceof ViewGroup) return true;
        }
        return false;
    }

    private static int scrollerPriority(View view) {
        if (view instanceof AbsListView || isRecyclerView(view)) return 3;
        if (isEmptyScrollBackdrop(view)) return hasSiblingBranch(view) ? 0 : 1;
        return hasVisibleLeafContent(view) ? 2 : 1;
    }

    private static ViewGroup findPrimaryScroller(View content, View toolbar, float density) {
        int minWidth = Math.round(content.getWidth() * 0.8f);
        int minHeight = Math.round(content.getHeight() * 0.5f);
        int tol = Math.round(4f * density);
        int maxTopGap = Math.round(12f * density);
        int contentTop = NavigationBottomSpace.layoutTop(content);
        int stripBottom = toolbar == null ? 0
                : NavigationBottomSpace.layoutTop(toolbar) + toolbar.getPaddingTop();

        ViewGroup best = null;
        int bestScore = 0;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(content);
        for (int visited = 0; !queue.isEmpty() && visited < 300; visited++) {
            View view = queue.removeFirst();
            if (!visible(view)) continue;
            if (scroller(view)) {
                if (view.getWidth() >= minWidth && view.getHeight() >= minHeight
                        && centredInContent(view, content)) {
                    int scrollerTop = scrollerVisualTop(view, content);
                    int liftable = ancestorPaddingTop(view, content);
                    if (scrollerTop - (contentTop + liftable) <= maxTopGap
                            && !hasSiblingAbove(view, content, scrollerTop, tol, stripBottom)) {
                        int score = scrollerPriority(view);
                        if (score > bestScore) {
                            bestScore = score;
                            best = (ViewGroup) view;
                            if (bestScore >= 3) return best;
                        }
                    }
                }
                continue;
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
            }
        }
        return best;
    }

    private static boolean isStatusBarMaskSibling(View sib, View content, int tol, int stripBottom) {
        if (stripBottom <= 0) return false;
        int top = NavigationBottomSpace.layoutTop(sib);
        return top <= tol && top + sib.getHeight() <= stripBottom + tol
                && sib.getWidth() >= content.getWidth() * 0.9f
                && !hasVisibleLeafContent(sib);
    }

    private static boolean hasSiblingAbove(View scroller, View content, int scrollerTop, int tol, int stripBottom) {
        for (View child = scroller; child != null && child != content; child = parent(child)) {
            View p = parent(child);
            if (!(p instanceof ViewGroup)) return true;
            ViewGroup group = (ViewGroup) p;
            int groupScrollY = group.getScrollY();
            for (int i = 0; i < group.getChildCount(); i++) {
                View sib = group.getChildAt(i);
                if (sib == child || !visible(sib) || sib.getHeight() <= tol) continue;
                if (groupScrollY > 0 && sib.getTop() + sib.getHeight() <= groupScrollY + tol) continue;
                if (!centredInContent(sib, content)) continue;
                if (isStatusBarMaskSibling(sib, content, tol, stripBottom)) continue;
                int sibTop = NavigationBottomSpace.layoutTop(sib);
                if (sibTop < scrollerTop - tol) return true;
                if (sibTop <= scrollerTop + tol && sib.getWidth() >= content.getWidth() / 2
                        && sib.getHeight() < content.getHeight() / 2 && hasVisibleLeafContent(sib)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static final class ClipState {
        final ViewGroup view; final boolean children, padding;
        ClipState(ViewGroup view) {
            this.view = view;
            children = view.getClipChildren();
            padding = view.getClipToPadding();
        }
        void release() {
            if (view.getClipChildren()) view.setClipChildren(false);
            if (view.getClipToPadding()) view.setClipToPadding(false);
        }
        void restore() {
            if (!view.getClipChildren() && children) view.setClipChildren(true);
            if (!view.getClipToPadding() && padding) view.setClipToPadding(true);
        }
    }

    static final class IconShift {
        final View icon;
        MomentsTopBarCards.Icon contrast;
        float originalTx, appliedTx, originalTy, appliedTy;
        final List<ClipState> clips = new ArrayList<>();

        IconShift(View icon, View toolbar) {
            this.icon = icon;
            originalTx = appliedTx = icon.getTranslationX();
            originalTy = appliedTy = icon.getTranslationY();
            for (View current = parent(icon); current != null && current != toolbar; current = parent(current)) {
                if (current instanceof ViewGroup) {
                    ClipState state = new ClipState((ViewGroup) current);
                    state.release();
                    clips.add(state);
                }
            }
        }

        float deltaX() {
            float cur = icon.getTranslationX();
            if (cur != appliedTx) { originalTx = cur; appliedTx = cur; }
            return appliedTx - originalTx;
        }

        float deltaY() {
            float cur = icon.getTranslationY();
            if (cur != appliedTy) { originalTy = cur; appliedTy = cur; }
            return appliedTy - originalTy;
        }

        void align(View toolbar, float targetX, float targetY, int[] origin, int[] at) {
            for (ClipState state : clips) state.release();
            toolbar.getLocationInWindow(origin);
            icon.getLocationInWindow(at);
            FloatingButtonPress.unscale(toolbar, icon, at);
            float visX = at[0] - origin[0] + icon.getPaddingLeft()
                    + (icon.getWidth() - icon.getPaddingLeft() - icon.getPaddingRight()) / 2f;
            float visY = at[1] - origin[1] + icon.getPaddingTop()
                    + (icon.getHeight() - icon.getPaddingTop() - icon.getPaddingBottom()) / 2f;
            float curTx = icon.getTranslationX();
            if (curTx != appliedTx) originalTx = curTx;
            float dx = targetX - visX;
            if (Math.abs(dx) > 0.25f) {
                float nextTx = curTx + dx;
                icon.setTranslationX(nextTx);
                appliedTx = nextTx;
            } else {
                appliedTx = curTx;
            }
            float curTy = icon.getTranslationY();
            if (curTy != appliedTy) originalTy = curTy;
            float dy = targetY - visY;
            if (Math.abs(dy) > 0.25f) {
                float nextTy = curTy + dy;
                icon.setTranslationY(nextTy);
                appliedTy = nextTy;
            } else {
                appliedTy = curTy;
            }
        }

        void restore() {
            if (contrast != null) contrast.restore();
            if (Math.abs(icon.getTranslationX() - appliedTx) < 0.1f) icon.setTranslationX(originalTx);
            if (Math.abs(icon.getTranslationY() - appliedTy) < 0.1f) icon.setTranslationY(originalTy);
            for (ClipState state : clips) state.restore();
            clips.clear();
        }
    }

    static final class Dressing extends Drawable {
        final Activity activity;
        final View toolbar, decorView, scopeRoot;
        final boolean fullscreenGallery, filePreview;
        final boolean fixedBar, personalMoments, chatInfo, facingGroup;
        View container, content, overlayLayout, barBranch;
        ViewGroup sharedParent;
        final ProgressiveTopBlur band = new ProgressiveTopBlur();
        final ChatGlassSurface glass, bandBackdrop;
        final FloatingButtonPress.Group press = new FloatingButtonPress.Group();
        final List<LiquidGlassDecoration> shadows = new ArrayList<>();
        final List<RectF> buttons = new ArrayList<>();
        final List<View> buttonIcons = new ArrayList<>();
        private float[] centers = new float[3];
        private final Set<View> activeIcons = new HashSet<>(), livePress = new HashSet<>();
        final List<ClipState> clips = new ArrayList<>();
        final WeakHashMap<View, IconShift> shifts = new WeakHashMap<>();
        final WeakHashMap<View, int[]> pads = new WeakHashMap<>();
        final WeakHashMap<View, int[]> lifted = new WeakHashMap<>();
        final WeakHashMap<View, Drawable> masks = new WeakHashMap<>();
        final WeakHashMap<View, Drawable> barChrome = new WeakHashMap<>();
        final WeakHashMap<View, Integer> hiddenSpacers = new WeakHashMap<>();
        final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF strokeRect = new RectF();
        final Rect dirty = new Rect();
        final int[] origin = new int[2], at = new int[2];
        Drawable toolbarBackground, containerBackground;
        Boolean savedOverlayMode;
        boolean overlayOwned, overlayApplied, marginPromoted, barZOwned;
        int savedContentTopMargin;
        float savedBarZ;
        View edgeWrapper, barOffsetTarget;
        Object savedStatusStrategy;
        Integer savedStatusBgColor;
        boolean edgeWrapperOwned, statusEdgeOwned, appearanceOwned;
        boolean barOffsetMarginOwned, barOffsetPadOwned;
        int savedSystemUiVis, savedStatusAppearance, savedBarOffset, initialStrip;
        int top, bottom, statusColor;
        boolean active, overlay, promoted, statusOwned, fixedGradient;
        String lastDiagSig;
        int diagCount;
        int profileReservedInset;

        Dressing(Activity activity, View toolbar, View hintContent) {
            this(activity, toolbar, hintContent, null);
        }

        Dressing(Activity activity, View toolbar, View hintContent, View scopeRoot) {
            this(activity, toolbar, hintContent, scopeRoot, activity.getClass().getName());
        }

        Dressing(Activity activity, View toolbar, View hintContent, View scopeRoot, String page) {
            this.activity = activity;
            this.toolbar = toolbar;
            this.scopeRoot = scopeRoot;
            this.decorView = activity.getWindow() != null ? activity.getWindow().getDecorView() : null;
            filePreview = isFilePreview(page);
            fixedBar = fixedWallpaperBar(page);
            facingGroup = FACING_GROUP.equals(page);
            chatInfo = isChatInfo(page);
            personalMoments = page.equals("com.tencent.mm.plugin.sns.ui.SnsUserUI");
            fullscreenGallery = CHAT_MEDIA.equals(page) || page.equals("com.tencent.mm.ui.media.MediaGalleryContainerUI")
                    || page.equals("com.tencent.mm.plugin.fav.ui.FavImgGalleryUI")
                    || page.equals("com.tencent.mm.plugin.fav.ui.gallery.FavMediaGalleryUI")
                    || page.equals("com.tencent.mm.plugin.subapp.ui.gallery.GestureGalleryUI")
                    || page.equals("com.tencent.mm.plugin.sns.ui.SnsGalleryUI");
            resolveHierarchy(hintContent);
            glass = new ChatGlassSurface(toolbar).material("native_top");
            bandBackdrop = new ChatGlassSurface(toolbar);
            float density = density();
            bandBackdrop.configure(0, 0f, density, false, ChatGlassSurface.FROSTED, 0);
            if (this.content != null) {
                glass.backdrop(this.content, this.content);
                bandBackdrop.backdrop(this.content, this.content);
            }
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setStrokeWidth(Math.max(1f, density));
            for (View view = toolbar; view != decorView && view instanceof ViewGroup && clips.size() < 10; view = parent(view)) {
                ClipState state = new ClipState((ViewGroup) view);
                state.release();
                clips.add(state);
                if (view == scopeRoot) break;
            }
        }

        private boolean isBarAncestor(View view) {
            return view != null && view != decorView && view != overlayLayout
                    && view != sharedParent && view.getId() != android.R.id.content;
        }

        private void resolveHierarchy(View hintContent) {
            View resolvedContent = null;
            overlayLayout = null;
            barBranch = null;
            sharedParent = null;

            View ov = findAncestor(toolbar, "androidx.appcompat.widget.ActionBarOverlayLayout");
            if (scopeRoot != null && !contains(scopeRoot, ov)) ov = null;
            if (ov instanceof ViewGroup) {
                ViewGroup ovGroup = (ViewGroup) ov;
                overlayLayout = ovGroup;
                sharedParent = ovGroup;
                View byId = null, best = null, bestAny = null;
                long bestArea = -1L, bestAnyArea = -1L;
                for (int i = 0; i < ovGroup.getChildCount(); i++) {
                    View child = ovGroup.getChildAt(i);
                    if (contains(child, toolbar)) {
                        barBranch = child;
                        continue;
                    }
                    if (child.getVisibility() == View.GONE) continue;
                    long area = (long) Math.max(0, child.getWidth()) * Math.max(0, child.getHeight());
                    if (bestAny == null || child.getId() == android.R.id.content || area > bestAnyArea) {
                        bestAny = child;
                        bestAnyArea = area;
                    }
                    if (!visible(child)) continue;
                    if (child.getId() == android.R.id.content) byId = child;
                    if (area > bestArea) {
                        bestArea = area;
                        best = child;
                    }
                }
                resolvedContent = byId != null ? byId : (best != null ? best : bestAny);
            }
            if (resolvedContent == null) {
                // VAS Activities put both the custom bar and its body inside the outer
                // ActionBarOverlayLayout's content branch. Resolve their nearer siblings.
                overlayLayout = null;
                sharedParent = null;
                barBranch = null;
                View rootContent = hintContent != null ? hintContent : activity.findViewById(android.R.id.content);
                if (rootContent != null && !contains(rootContent, toolbar)) {
                    resolvedContent = rootContent;
                    View branch = toolbar;
                    while (parent(branch) != null && !contains(parent(branch), resolvedContent)) {
                        branch = parent(branch);
                    }
                    barBranch = branch;
                    View p = parent(branch);
                    if (p instanceof ViewGroup && p == parent(resolvedContent)) {
                        sharedParent = (ViewGroup) p;
                    }
                } else {
                    View branch = toolbar;
                    int minWidth = Math.round(toolbar.getWidth() * 0.85f);
                    int minHeight = Math.max(toolbar.getHeight(), 1) * 2;
                    while (parent(branch) instanceof ViewGroup && branch != decorView && branch != scopeRoot) {
                        ViewGroup group = (ViewGroup) parent(branch);
                        View best = null;
                        long bestArea = -1L;
                        for (int i = 0; i < group.getChildCount(); i++) {
                            View sib = group.getChildAt(i);
                            if (sib == branch || !visible(sib)) continue;
                            if (sib.getWidth() >= minWidth && sib.getHeight() >= minHeight) {
                                long area = (long) sib.getWidth() * sib.getHeight();
                                if (area > bestArea) {
                                    bestArea = area;
                                    best = sib;
                                }
                            }
                        }
                        if (best != null) {
                            resolvedContent = best;
                            barBranch = branch;
                            sharedParent = group;
                            break;
                        }
                        branch = group;
                    }
                }
            }
            this.content = resolvedContent != null && !contains(resolvedContent, toolbar) ? resolvedContent : null;
            View rawContainer = parent(toolbar);
            this.container = isBarAncestor(rawContainer) ? rawContainer : null;
        }

        private void collectInnerBarChrome(List<View> out) {
            if (!(toolbar instanceof ViewGroup) || toolbar.getWidth() <= 0 || toolbar.getHeight() <= 0) return;
            int minW = Math.round(toolbar.getWidth() * 0.85f);
            int minH = Math.round(toolbar.getHeight() * 0.80f);
            ArrayDeque<View> queue = new ArrayDeque<>();
            ViewGroup root = (ViewGroup) toolbar;
            for (int i = 0; i < root.getChildCount(); i++) queue.addLast(root.getChildAt(i));
            for (int visited = 0; !queue.isEmpty() && visited < 64; visited++) {
                View view = queue.removeFirst();
                // Collapsing titles can start at alpha=0 while their opaque background fades in later.
                if (!view.isShown() || view.getWidth() <= 0 || view.getHeight() <= 0) continue;
                if ((view instanceof ViewGroup || view instanceof TextView)
                        && !(view instanceof EditText) && !view.isClickable()
                        && view.getWidth() >= minW && view.getHeight() >= minH) {
                    out.add(view);
                    if (view instanceof ViewGroup) {
                        ViewGroup group = (ViewGroup) view;
                        for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                    }
                }
            }
        }

        private void collectChromeTargets(List<View> out) {
            for (View view = container != null ? parent(container) : null; isBarAncestor(view); view = parent(view)) {
                out.add(view);
                if (view == barBranch) break;
            }
            collectInnerBarChrome(out);
        }

        private Drawable effectiveChromeBackground(View view) {
            Drawable current = view.getBackground();
            return current != null ? current : barChrome.get(view);
        }

        private boolean hasOpaqueBarChrome() {
            List<View> chrome = new ArrayList<>();
            collectChromeTargets(chrome);
            for (View view : chrome) {
                if (isOpaque(view.getBackground())) return true;
            }
            return false;
        }

        private boolean isPromotionColorAllowed() {
            if (isSaturatedColor(toolbarBackground) || isSaturatedColor(containerBackground)) return false;
            List<View> chrome = new ArrayList<>();
            collectChromeTargets(chrome);
            for (View view : chrome) {
                if (isSaturatedColor(effectiveChromeBackground(view))) return false;
            }
            return true;
        }

        private boolean overlayIsDark() {
            if (!promoted && !fullscreenGallery) return SettingsTheme.isDark(toolbar.getContext());
            return barIsDark(toolbar.getContext());
        }

        private boolean barIsDark(Context context) {
            Drawable bg = isOpaque(toolbarBackground) ? toolbarBackground
                    : (isOpaque(containerBackground) ? containerBackground : null);
            if (fullscreenGallery) {
                // Previews default to a dark canvas independently of the app's day/night mode.
                bg = content == null ? null : content.getBackground();
                if (!(bg instanceof ColorDrawable) || !isOpaque(bg)) return true;
            } else if (bg == null) {
                List<View> chrome = new ArrayList<>();
                collectChromeTargets(chrome);
                for (View view : chrome) {
                    Drawable candidate = effectiveChromeBackground(view);
                    if (isOpaque(candidate)) {
                        bg = candidate;
                        if (candidate instanceof ColorDrawable) break;
                    }
                }
            }
            if (bg instanceof ColorDrawable) {
                int c = ((ColorDrawable) bg).getColor();
                int r = (c >>> 16) & 0xFF, g = (c >>> 8) & 0xFF, b = c & 0xFF;
                float luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f;
                return luma < 0.45f;
            }
            return SettingsTheme.isDark(context);
        }

        private boolean canPromoteOverlay() {
            if (content == null) return false;
            if (overlayLayout != null || contentBoxCoversToolbar(content, toolbar)) return true;
            if (sharedParent == null || barBranch == null) return false;
            ViewGroup.LayoutParams lp = content.getLayoutParams();
            return lp instanceof ViewGroup.MarginLayoutParams
                    && (lp.height == ViewGroup.LayoutParams.MATCH_PARENT || lp.height == 0);
        }

        private boolean contentBoxCoversToolbar(View content, View toolbar) {
            if (content == null || contains(content, toolbar)) return false;
            if (content.getWidth() < toolbar.getWidth()) return false;
            content.getLocationInWindow(at);
            toolbar.getLocationInWindow(origin);
            return at[1] <= origin[1] && at[1] + content.getHeight() >= origin[1] + toolbar.getHeight();
        }

        private boolean contentCoversToolbar(View content, View toolbar) {
            if (content == null || contains(content, toolbar)) return false;
            if (content.getWidth() < toolbar.getWidth()) return false;
            content.getLocationInWindow(at);
            toolbar.getLocationInWindow(origin);
            int contentTop = at[1] + content.getPaddingTop();
            // A ScrollView can itself be the content root. Our added clearance moves its
            // first child, not its drawing viewport (clipToPadding=false).
            int[] padding = pads.get(content);
            if (padding != null && content instanceof ViewGroup && !((ViewGroup) content).getClipToPadding()
                    && content.getPaddingTop() == padding[1]) {
                contentTop -= padding[1] - padding[0];
            }
            int contentBottom = at[1] + content.getHeight() - content.getPaddingBottom();
            int toolbarTop = origin[1];
            int toolbarBottom = origin[1] + toolbar.getHeight();
            return contentTop <= toolbarTop && contentBottom >= toolbarBottom;
        }

        private ViewGroup resolveScroller(float density) {
            int contentTop = NavigationBottomSpace.layoutTop(content);
            int tol = Math.round(4f * density);
            int maxTopGap = Math.round(12f * density);
            int stripBottom = NavigationBottomSpace.layoutTop(toolbar) + toolbar.getPaddingTop();
            for (View existing : new ArrayList<>(pads.keySet())) {
                if (existing instanceof ViewGroup && existing.isAttachedToWindow() && visible(existing)
                        && contains(content, existing)
                        && existing.getWidth() >= content.getWidth() * 0.8f
                        && existing.getHeight() >= content.getHeight() * 0.5f
                        && centredInContent(existing, content)
                        && scrollerPriority(existing) >= 2) {
                    int scrollerTop = scrollerVisualTop(existing, content);
                    int liftable = ancestorPaddingTop(existing, content);
                    if (scrollerTop - (contentTop + liftable) <= maxTopGap
                            && !hasSiblingAbove(existing, content, scrollerTop, tol, stripBottom)) {
                        return (ViewGroup) existing;
                    }
                }
            }
            return findPrimaryScroller(content, toolbar, density);
        }

        private boolean liftAncestors(View scroller) {
            boolean mutated = false;
            for (View current = parent(scroller); current != null && contains(content, current); current = parent(current)) {
                int topPad = current.getPaddingTop();
                int[] saved = lifted.get(current);
                if (topPad > 0 || saved != null) {
                    if (saved == null) {
                        saved = new int[]{topPad};
                        lifted.put(current, saved);
                    } else if (topPad != 0) {
                        saved[0] = topPad;
                    }
                    HomeTopBarCards.ownPaddingTop(current, saved);
                    if (topPad != 0) {
                        HomeTopBarCards.setPaddingTopUnchecked(current, 0);
                        mutated = true;
                    }
                }
                if (current == content) break;
            }
            return mutated;
        }

        private void restoreLifted() {
            for (Map.Entry<View, int[]> entry : lifted.entrySet()) {
                View view = entry.getKey();
                HomeTopBarCards.releasePaddingTop(view);
                int[] saved = entry.getValue();
                if (view.getPaddingTop() == 0 && saved[0] != 0) {
                    HomeTopBarCards.setPaddingTopUnchecked(view, saved[0]);
                }
            }
            lifted.clear();
        }

        private static final int ANCHOR_BUDGET = 6;

        private boolean pad(ViewGroup view, int inset, float density) {
            for (Iterator<Map.Entry<View, int[]>> it = pads.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<View, int[]> entry = it.next();
                if (entry.getKey() != view) {
                    unpad(entry.getKey(), entry.getValue());
                    it.remove();
                }
            }
            int[] state = pads.get(view);
            int prevTop = view.getPaddingTop();
            int clampedInset = Math.max(0, inset - profileHeaderInset(view, density));
            if (state == null) {
                state = new int[]{prevTop, Integer.MIN_VALUE, view.getClipToPadding() ? 1 : 0, ANCHOR_BUDGET, clampedInset};
                pads.put(view, state);
            } else if (prevTop != state[1]) {
                state[0] = prevTop;
                state[3] = ANCHOR_BUDGET;
            }
            state[4] = clampedInset;
            int wanted = state[0] + clampedInset;
            boolean changed = false;
            if (prevTop != wanted) {
                HomeTopBarCards.setPaddingTopUnchecked(view, wanted);
                changed = true;
                if (wanted > prevTop) state[3] = ANCHOR_BUDGET;
            }
            state[1] = wanted;
            HomeTopBarCards.ownAddedPaddingTop(view, state);
            if (view.getClipToPadding()) view.setClipToPadding(false);
            if (!changed && state[3] > 0 && wanted > state[0]) {
                if (anchorTopIfAtStart(view, wanted, state, density)) changed = true;
            }
            return changed;
        }

        private int profileHeaderInset(ViewGroup scroller, float density) {
            // NormalProfileHeaderPreference already includes its own action-bar clearance.
            // Keep the status strip and the native 16dp content gap; reserve the bar only once.
            if (content == null || content.findViewById(PROFILE_CONTENT) == null) return 0;
            View header = scroller.findViewById(PROFILE_HEADER);
            View details = scroller.findViewById(PROFILE_DETAILS);
            if (header == null || details == null || !contains(header, details)) return profileReservedInset;
            int clearance = 0;
            for (View current=details; current!=null && current!=header; current=parent(current)) clearance+=current.getTop();
            int barHeight = Math.max(0,toolbar.getHeight()-toolbar.getPaddingTop()-toolbar.getPaddingBottom());
            profileReservedInset = Math.min(barHeight,Math.max(0,clearance-Math.round(16f*density)));
            return profileReservedInset;
        }

        private static int recyclerChildPosition(ViewGroup rv, View child) {
            for (String name : new String[]{"getChildAdapterPosition", "getChildLayoutPosition", "u0"}) {
                try {
                    Object pos = rv.getClass().getMethod(name, View.class).invoke(rv, child);
                    if (pos instanceof Integer) return (Integer) pos;
                } catch (Throwable ignored) { }
            }
            return -1;
        }

        private static void scrollRecyclerToTop(ViewGroup rv) {
            try {
                Object lm = rv.getClass().getMethod("getLayoutManager").invoke(rv);
                if (lm != null) {
                    lm.getClass().getMethod("scrollToPositionWithOffset", int.class, int.class).invoke(lm, 0, 0);
                    rv.requestLayout();
                    return;
                }
            } catch (Throwable ignored) { }
            try {
                rv.getClass().getMethod("scrollToPosition", int.class).invoke(rv, 0);
                rv.requestLayout();
            } catch (Throwable ignored) { }
        }

        private static boolean anchorTopIfAtStart(ViewGroup view, int wanted, int[] state, float density) {
            int tol = Math.round(4f * density);
            if (view instanceof android.widget.ListView) {
                android.widget.ListView lv = (android.widget.ListView) view;
                if (lv.getChildCount() <= 0) return false;
                if (lv.getFirstVisiblePosition() > 0) {
                    state[3] = 0;
                    return false;
                }
                int firstTop = lv.getChildAt(0).getTop();
                if (firstTop >= wanted - tol || firstTop < -tol) {
                    state[3] = 0;
                    return false;
                }
                lv.setSelectionFromTop(0, 0);
                state[3]--;
                return true;
            } else if (view instanceof AbsListView) {
                AbsListView av = (AbsListView) view;
                if (av.getChildCount() <= 0) return false;
                if (av.getFirstVisiblePosition() > 0) {
                    state[3] = 0;
                    return false;
                }
                int firstTop = av.getChildAt(0).getTop();
                if (firstTop >= wanted - tol || firstTop < -tol) {
                    state[3] = 0;
                    return false;
                }
                av.setSelection(0);
                state[3]--;
                return true;
            } else if (isRecyclerView(view)) {
                if (view.getChildCount() <= 0) return false;
                View firstChild = view.getChildAt(0);
                int firstPos = recyclerChildPosition(view, firstChild);
                if (firstPos > 0) {
                    state[3] = 0;
                    return false;
                }
                int firstTop = firstChild.getTop();
                if (firstTop >= wanted - tol || firstTop < -tol) {
                    state[3] = 0;
                    return false;
                }
                if (firstPos < 0 && view.canScrollVertically(-1) && firstTop > state[0] + tol) {
                    state[3] = 0;
                    return false;
                }
                view.scrollBy(0, firstTop - wanted);
                int afterTop = view.getChildCount() > 0 ? view.getChildAt(0).getTop() : wanted;
                if (afterTop < wanted - tol) scrollRecyclerToTop(view);
                state[3]--;
                return true;
            } else {
                state[3] = 0;
                return false;
            }
        }

        private static void unpad(View view, int[] state) {
            HomeTopBarCards.releaseAddedPaddingTop(view);
            if (view.getPaddingTop() == state[1]) {
                HomeTopBarCards.setPaddingTopUnchecked(view, state[0]);
            }
            if (state[2] == 1 && view instanceof ViewGroup && !((ViewGroup) view).getClipToPadding()) {
                ((ViewGroup) view).setClipToPadding(true);
            }
        }

        private void findStatusMasks(View root, View skipBranch, int strip) {
            if (root == null || strip <= 0) return;
            int minWidth = Math.round((content != null ? content.getWidth() : root.getWidth()) * 0.9f);
            ArrayDeque<View> queue = new ArrayDeque<>();
            queue.add(root);
            for (int visited = 0; !queue.isEmpty() && visited < 400; visited++) {
                View view = queue.removeFirst();
                if (view == skipBranch || view == toolbar || !visible(view)) continue;
                int id = view.getId();
                if (id == 0x0102002f || id == 0x01020030) continue;
                if (scroller(view)) continue;
                view.getLocationInWindow(at);
                if (at[1] >= strip) continue;
                if (view != root && view != content && view != overlayLayout && view != sharedParent
                        && at[1] <= 0 && view.getHeight() <= strip + 2 && view.getHeight() * 2 >= strip
                        && view.getWidth() >= minWidth && !hasVisibleLeafContent(view)) {
                    Drawable bg = view.getBackground();
                    if (bg != null && !masks.containsKey(view)) {
                        masks.put(view, bg);
                        view.setBackground(null);
                    }
                    continue;
                }
                if (view instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) view;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                }
            }
        }

        private void clearBarChrome() {
            if (container != null && container.getBackground() != null) {
                containerBackground = container.getBackground();
                container.setBackground(null);
            }
            List<View> chromeTargets = new ArrayList<>();
            collectChromeTargets(chromeTargets);
            for (View chrome : chromeTargets) {
                Drawable bg = chrome.getBackground();
                if (bg != null) {
                    barChrome.put(chrome, bg);
                    chrome.setBackground(null);
                }
            }
        }

        private void restoreChrome() {
            for (Map.Entry<View, Drawable> entry : barChrome.entrySet()) {
                View chrome = entry.getKey();
                if (chrome.getBackground() == null) chrome.setBackground(entry.getValue());
            }
            barChrome.clear();
        }

        private void restoreStatus() {
            for (Map.Entry<View, Drawable> entry : masks.entrySet()) {
                View mask = entry.getKey();
                if (mask.getBackground() == null) mask.setBackground(entry.getValue());
            }
            masks.clear();
            for (Map.Entry<View, Integer> entry : hiddenSpacers.entrySet()) {
                View spacer = entry.getKey();
                if (spacer.getVisibility() == View.GONE) spacer.setVisibility(entry.getValue());
            }
            hiddenSpacers.clear();
            if (edgeWrapperOwned && edgeWrapper != null) {
                if (savedStatusStrategy != null) setStatusBarStrategy(edgeWrapper, savedStatusStrategy);
                if (savedStatusBgColor != null) setStatusBarBgColor(edgeWrapper, savedStatusBgColor);
            }
            edgeWrapper = null;
            savedStatusStrategy = null;
            savedStatusBgColor = null;
            edgeWrapperOwned = false;
            if (barOffsetTarget != null) {
                if (barOffsetMarginOwned && barOffsetTarget.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) barOffsetTarget.getLayoutParams();
                    lp.topMargin = savedBarOffset;
                    barOffsetTarget.setLayoutParams(lp);
                } else if (barOffsetPadOwned) {
                    HomeTopBarCards.setPaddingTopUnchecked(barOffsetTarget, savedBarOffset);
                }
            }
            barOffsetTarget = null;
            barOffsetMarginOwned = false;
            barOffsetPadOwned = false;
            savedBarOffset = 0;
            Window window = activity.getWindow();
            if (appearanceOwned && window != null) {
                WindowInsetsController controller = window.getInsetsController();
                if (controller != null) {
                    int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                    controller.setSystemBarsAppearance(savedStatusAppearance, mask);
                }
            }
            appearanceOwned = false;
            if (statusEdgeOwned && decorView != null) {
                @SuppressWarnings("deprecation")
                int topFlags = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
                @SuppressWarnings("deprecation")
                int curVis = decorView.getSystemUiVisibility();
                @SuppressWarnings("deprecation")
                int nextVis = (curVis & ~topFlags) | (savedSystemUiVis & topFlags);
                if (curVis != nextVis) {
                    @SuppressWarnings("deprecation")
                    int ignored = applySystemUiVis(decorView, nextVis);
                    decorView.requestApplyInsets();
                }
            }
            statusEdgeOwned = false;
            initialStrip = 0;
            if (statusOwned && window != null && window.getStatusBarColor() == Color.TRANSPARENT) {
                window.setStatusBarColor(statusColor);
            }
            statusOwned = false;
        }

        private int statusBarInset() {
            if (decorView != null) {
                android.graphics.Insets bars = SystemBarsCoordinator.bars(decorView);
                if (bars != null && bars.top > 0) return bars.top;
            }
            toolbar.getLocationInWindow(origin);
            return Math.max(0, origin[1] + toolbar.getPaddingTop());
        }

        private boolean needsStatusBarExtension(float density) {
            if (content == null) return false;
            if (statusEdgeOwned || edgeWrapperOwned || !hiddenSpacers.isEmpty()) return true;
            content.getLocationInWindow(at);
            if (at[1] <= 0) return false;
            int strip = statusBarInset();
            int tol = Math.round(4f * density);
            for (View anc = parent(content); anc != null && anc != decorView
                    && (scopeRoot == null || contains(scopeRoot, anc)); anc = parent(anc)) {
                if ("com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout".equals(anc.getClass().getName())) return true;
                if (anc.getPaddingTop() > 0 && (strip <= 0 || anc.getPaddingTop() <= strip + Math.round(16f * density))) {
                    return true;
                }
                if (strip > 0 && findSpacerAbove(anc, strip, tol) != null) return true;
            }
            if (decorView != null) {
                @SuppressWarnings("deprecation")
                int vis = decorView.getSystemUiVisibility();
                @SuppressWarnings("deprecation")
                int fullFlag = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN;
                if ((vis & fullFlag) == 0) return true;
            }
            return false;
        }

        private View findSpacerAbove(View anc, int strip, int tol) {
            View p = parent(anc);
            if (scopeRoot != null && !contains(scopeRoot, p)) return null;
            if (!(p instanceof ViewGroup)) return null;
            ViewGroup group = (ViewGroup) p;
            int ancTop = NavigationBottomSpace.layoutTop(anc);
            for (int i = 0; i < group.getChildCount(); i++) {
                View sib = group.getChildAt(i);
                if (sib == anc || !visible(sib)) continue;
                int id = sib.getId();
                if (id == 0x0102002f || id == 0x01020030) continue;
                int sibTop = NavigationBottomSpace.layoutTop(sib);
                int sibH = sib.getHeight();
                if (sibTop <= tol && sibH > tol && sibH <= strip + tol
                        && sib.getWidth() >= anc.getWidth() * 0.9f
                        && sibTop + sibH <= ancTop + tol && !hasVisibleLeafContent(sib)) {
                    return sib;
                }
            }
            return null;
        }

        @SuppressWarnings("deprecation")
        private static int applySystemUiVis(View decor, int vis) {
            decor.setSystemUiVisibility(vis);
            return vis;
        }

        private static Object statusBarStrategy(View wrapper) {
            try { return wrapper.getClass().getMethod("getStatusBarStrategy").invoke(wrapper); }
            catch (Throwable ignored) { return null; }
        }

        private static void setStatusBarStrategy(View wrapper, String name) {
            try {
                java.lang.reflect.Method m = null;
                for (java.lang.reflect.Method candidate : wrapper.getClass().getMethods()) {
                    if ("setStatusBarStrategy".equals(candidate.getName()) && candidate.getParameterTypes().length == 1) {
                        m = candidate;
                        break;
                    }
                }
                if (m == null) return;
                for (Object value : m.getParameterTypes()[0].getEnumConstants()) {
                    if (value instanceof Enum && name.equals(((Enum<?>) value).name())) {
                        m.invoke(wrapper, value);
                        return;
                    }
                }
            } catch (Throwable ignored) { }
        }

        private static void setStatusBarStrategy(View wrapper, Object value) {
            if (value == null) return;
            try { wrapper.getClass().getMethod("setStatusBarStrategy", value.getClass()).invoke(wrapper, value); }
            catch (Throwable ignored) { }
        }

        private static Integer statusBarBgColor(View wrapper) {
            try {
                Object val = wrapper.getClass().getMethod("getStatusBarBackgroundColor").invoke(wrapper);
                return val instanceof Integer ? (Integer) val : null;
            } catch (Throwable ignored) { return null; }
        }

        private static void setStatusBarBgColor(View wrapper, int color) {
            try { wrapper.getClass().getMethod("setStatusBarBackgroundColor", int.class).invoke(wrapper, color); }
            catch (Throwable ignored) { }
        }

        private boolean applyTopWindowEdge(int strip, boolean dark) {
            boolean mutated = false;
            Window window = activity.getWindow();
            if (window == null || content == null) return false;
            content.getLocationInWindow(at);
            if (!statusEdgeOwned && at[1] <= 0) return false;
            if (!statusEdgeOwned) {
                initialStrip = strip;
                if (decorView != null) {
                    @SuppressWarnings("deprecation")
                    int vis = decorView.getSystemUiVisibility();
                    savedSystemUiVis = vis;
                }
                statusEdgeOwned = true;
            }
            int curStatus = window.getStatusBarColor();
            if (curStatus != Color.TRANSPARENT) {
                statusColor = curStatus;
                statusOwned = true;
                window.setStatusBarColor(Color.TRANSPARENT);
            }
            if (decorView != null) {
                @SuppressWarnings("deprecation")
                int topFlags = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_STABLE;
                @SuppressWarnings("deprecation")
                int curVis = decorView.getSystemUiVisibility();
                @SuppressWarnings("deprecation")
                int nextVis = curVis | topFlags;
                if (curVis != nextVis) {
                    applySystemUiVis(decorView, nextVis);
                    decorView.requestApplyInsets();
                    mutated = true;
                }
            }
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS;
                int desired = dark ? 0 : mask;
                int curApp = controller.getSystemBarsAppearance() & mask;
                if (!appearanceOwned) {
                    savedStatusAppearance = curApp;
                    appearanceOwned = true;
                }
                if (curApp != desired) controller.setSystemBarsAppearance(desired, mask);
            }
            return mutated;
        }

        private boolean liftStatusBarAncestors(int strip, float density) {
            if (content == null) return false;
            boolean mutated = false;
            int sharedLiftedTop = 0;
            int tol = Math.round(4f * density);
            int maxPad = strip + Math.round(16f * density);
            View anc = parent(content);
            for (int depth = 0; anc != null && anc != decorView && depth < 10
                    && (scopeRoot == null || contains(scopeRoot, anc)); depth++, anc = parent(anc)) {
                if ("com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout".equals(anc.getClass().getName())) {
                    if (!edgeWrapperOwned) {
                        edgeWrapper = anc;
                        savedStatusStrategy = statusBarStrategy(anc);
                        savedStatusBgColor = statusBarBgColor(anc);
                        edgeWrapperOwned = true;
                    }
                    setStatusBarStrategy(anc, "ALWAYS_HIDE");
                    if (savedStatusBgColor != null) setStatusBarBgColor(anc, 0);
                }
                int topPad = anc.getPaddingTop();
                int[] saved = lifted.get(anc);
                if ((topPad > 0 && (strip <= 0 || topPad <= maxPad)) || saved != null) {
                    if (saved == null) {
                        saved = new int[]{topPad};
                        lifted.put(anc, saved);
                    } else if (topPad != 0) {
                        saved[0] = topPad;
                    }
                    HomeTopBarCards.ownPaddingTop(anc, saved);
                    if (topPad != 0) {
                        HomeTopBarCards.setPaddingTopUnchecked(anc, 0);
                        mutated = true;
                        if (contains(anc, toolbar)) sharedLiftedTop += topPad;
                    }
                }
                if (strip > 0) {
                    View spacer = findSpacerAbove(anc, strip, tol);
                    if (spacer != null) {
                        hiddenSpacers.put(spacer, spacer.getVisibility());
                        int spacerH = spacer.getHeight();
                        spacer.setVisibility(View.GONE);
                        mutated = true;
                        if (contains(anc, toolbar)) sharedLiftedTop += spacerH;
                    }
                }
            }
            if (applyBarTopOffset(sharedLiftedTop, strip, tol, mutated)) mutated = true;
            return mutated;
        }

        private boolean applyBarTopOffset(int sharedLiftedTop, int strip, int tol, boolean alreadyMutated) {
            View target = barBranch != null ? barBranch : (container != null ? container : toolbar);
            if (target == null) return false;
            int add = 0;
            if (sharedLiftedTop > 0 && !barOffsetMarginOwned && !barOffsetPadOwned) {
                add = sharedLiftedTop;
            } else if (!alreadyMutated && statusEdgeOwned && strip > 0) {
                toolbar.getLocationInWindow(origin);
                int toolbarVisTop = origin[1] + toolbar.getPaddingTop();
                if (toolbarVisTop < strip - tol) add = strip - toolbarVisTop;
            }
            if (add <= 0) return false;
            if (barOffsetTarget != null && barOffsetTarget != target) return false;
            if (target.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) target.getLayoutParams();
                if (!barOffsetMarginOwned) {
                    barOffsetTarget = target;
                    savedBarOffset = lp.topMargin;
                    barOffsetMarginOwned = true;
                }
                lp.topMargin += add;
                target.setLayoutParams(lp);
                return true;
            }
            if (!barOffsetPadOwned) {
                barOffsetTarget = target;
                savedBarOffset = target.getPaddingTop();
                barOffsetPadOwned = true;
            }
            HomeTopBarCards.setPaddingTopUnchecked(target, target.getPaddingTop() + add);
            return true;
        }

        private void applyOverlayWindowAndMasks() {
            if (content == null) return;
            content.getLocationInWindow(at);
            if (at[1] <= 0 && activity.getWindow() != null) {
                int curStatus = activity.getWindow().getStatusBarColor();
                if (curStatus != Color.TRANSPARENT && !(chatInfo && scopeRoot != null)) {
                    statusColor = curStatus;
                    statusOwned = true;
                    activity.getWindow().setStatusBarColor(Color.TRANSPARENT);
                }
                for (Map.Entry<View, Drawable> entry : masks.entrySet()) {
                    View mask = entry.getKey();
                    Drawable bg = mask.getBackground();
                    if (bg != null) { entry.setValue(bg); mask.setBackground(null); }
                }
                toolbar.getLocationInWindow(origin);
                View maskRoot = scopeRoot != null ? scopeRoot : decorView != null ? decorView : content;
                View skipBranch = barBranch != null ? barBranch : container;
                findStatusMasks(maskRoot, skipBranch, origin[1] + toolbar.getPaddingTop());
            }
        }

        private void releasePromoted() {
            for (Map.Entry<View, int[]> entry : pads.entrySet()) unpad(entry.getKey(), entry.getValue());
            pads.clear();
            restoreLifted();
            restoreStatus();
            restoreChrome();
            if (overlayOwned && overlayLayout != null) {
                HomeTopBarCards.releaseOverlay(overlayLayout);
                if (savedOverlayMode != null) {
                    final boolean targetMode = savedOverlayMode;
                    HomeTopBarCards.runUncheckedOverlay(() -> setOverlayMode(overlayLayout, targetMode));
                }
                overlayOwned = false;
                overlayApplied = false;
                savedOverlayMode = null;
            }
            if (marginPromoted && content != null && content.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) content.getLayoutParams();
                lp.topMargin = savedContentTopMargin;
                content.setLayoutParams(lp);
                marginPromoted = false;
            }
            if (barZOwned && barBranch != null) {
                barBranch.setTranslationZ(savedBarZ);
                barZOwned = false;
            }
            if (container != null && container.getBackground() == null && containerBackground != null) {
                container.setBackground(containerBackground);
            }
            promoted = false;
        }

        boolean update(List<View> icons) {
            if (this.content == null || !this.content.isAttachedToWindow()) resolveHierarchy(scopeRoot);
            if (toolbar.getBackground() != this) {
                toolbarBackground = toolbar.getBackground();
                if (toolbarBackground != null) toolbarBackground.setBounds(0, 0, toolbar.getWidth(), toolbar.getHeight());
                toolbar.setBackground(this);
            } else if (toolbarBackground != null) {
                toolbarBackground.setBounds(0, 0, toolbar.getWidth(), toolbar.getHeight());
            }
            Drawable currentContainerBg = container == null ? null : container.getBackground();
            if (!active || (!promoted && currentContainerBg != null) || (promoted && isOpaque(currentContainerBg))) {
                containerBackground = currentContainerBg;
            }

            float density = density();
            boolean nativeOverlay = !isOpaque(containerBackground) && !isOpaque(toolbarBackground)
                    && !hasOpaqueBarChrome() && contentCoversToolbar(content, toolbar);
            boolean needStatusEdge = needsStatusBarExtension(density);

            ViewGroup scroller = null;
            boolean wantPromoted = false;
            View fixedWallpaper = fixedBar ? FeedCards.wallpaper(toolbar) : null;
            // The personal timeline already scrolls under the toolbar. Its native fill changes
            // on scroll, which must not move the cover or re-pad the list.
            boolean coverUnderBar = personalMoments && content != null && contentCoversToolbar(content, toolbar);
            if (!coverUnderBar && fixedWallpaper == null && overlayEnabled() && content != null && canPromoteOverlay()
                    && !hasUnsupportedSurface(content) && isPromotionColorAllowed()) {
                scroller = promoted ? resolveScroller(density) : findPrimaryScroller(content, toolbar, density);
                if (scroller != null && (!nativeOverlay
                        || (promoted && (overlayOwned || marginPromoted || !lifted.isEmpty() || !pads.isEmpty()))
                        || ancestorPaddingTop(scroller, content) > 0 || needStatusEdge)) {
                    wantPromoted = true;
                }
            }

            boolean layoutMutated = false;
            boolean nextOverlay;
            int diagStrip = 0, diagBarBottom = 0, diagScrollerTop = 0, diagInset = 0;
            boolean diagCovers = false, diagLiftedMutated = false;
            if (wantPromoted) {
                int strip = statusEdgeOwned && initialStrip > 0 ? initialStrip : statusBarInset();
                diagStrip = strip;
                if (applyTopWindowEdge(strip, barIsDark(toolbar.getContext()))) layoutMutated = true;
                boolean outerLifted = liftStatusBarAncestors(strip, density);
                if (outerLifted) layoutMutated = true;
                if (overlayLayout != null) {
                    if (!overlayOwned) {
                        savedOverlayMode = FloatingHeaderStyle.isOverlayMode(overlayLayout);
                        overlayOwned = true;
                    }
                    HomeTopBarCards.ownOverlay(overlayLayout);
                    Boolean currentOverlayMode = FloatingHeaderStyle.isOverlayMode(overlayLayout);
                    if (Boolean.FALSE.equals(currentOverlayMode) || (currentOverlayMode == null && !overlayApplied)) {
                        HomeTopBarCards.runUncheckedOverlay(() -> setOverlayMode(overlayLayout, true));
                        overlayApplied = true;
                        layoutMutated = true;
                    } else if (Boolean.TRUE.equals(currentOverlayMode)) {
                        overlayApplied = true;
                    }
                } else if (!outerLifted && !contentBoxCoversToolbar(content, toolbar) && sharedParent != null && barBranch != null
                        && content.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) {
                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) content.getLayoutParams();
                    if (lp.height == ViewGroup.LayoutParams.MATCH_PARENT || lp.height == 0) {
                        int shift = Math.max(0, NavigationBottomSpace.layoutTop(content)
                                - NavigationBottomSpace.layoutTop(sharedParent));
                        if (shift == 0) {
                            shift = Math.max(0, NavigationBottomSpace.layoutTop(content)
                                    - Math.min(NavigationBottomSpace.layoutTop(barBranch),
                                    NavigationBottomSpace.layoutTop(toolbar)));
                        }
                        if (!marginPromoted && shift > 0) {
                            savedContentTopMargin = lp.topMargin;
                            lp.topMargin = savedContentTopMargin - shift;
                            content.setLayoutParams(lp);
                            marginPromoted = true;
                            layoutMutated = true;
                        }
                        if (!barZOwned) {
                            savedBarZ = barBranch.getTranslationZ();
                            barZOwned = true;
                        }
                        float wantedZ = Math.max(savedBarZ, 4f * density);
                        if (barBranch.getTranslationZ() < wantedZ) barBranch.setTranslationZ(wantedZ);
                    }
                }
                boolean liftedMutated = liftAncestors(scroller) || outerLifted;
                diagLiftedMutated = liftedMutated;
                if (liftedMutated) layoutMutated = true;
                promoted = true;

                int toolbarBottom = NavigationBottomSpace.layoutTop(toolbar) + toolbar.getHeight();
                View barTopRef = container != null ? container : barBranch;
                int branchBottom = barTopRef != null && barTopRef != toolbar && !contains(barTopRef, content)
                        ? NavigationBottomSpace.layoutTop(barTopRef) + barTopRef.getHeight() : toolbarBottom;
                int layoutBarBottom = Math.max(branchBottom, toolbarBottom);
                if (!hasVerticalTranslation(toolbar)) {
                    toolbar.getLocationInWindow(origin);
                    layoutBarBottom = Math.max(layoutBarBottom, origin[1] + toolbar.getHeight());
                }
                if (barTopRef != null && barTopRef != toolbar && !contains(barTopRef, content)
                        && !hasVerticalTranslation(barTopRef)) {
                    barTopRef.getLocationInWindow(at);
                    layoutBarBottom = Math.max(layoutBarBottom, at[1] + barTopRef.getHeight());
                }
                content.getLocationInWindow(at);
                boolean contentReachesTop = at[1] <= 0;
                if ((statusEdgeOwned || contentReachesTop) && strip > 0) {
                    int effectiveToolbarH = Math.max(0, toolbar.getHeight() - toolbar.getPaddingTop());
                    layoutBarBottom = Math.max(layoutBarBottom, strip + effectiveToolbarH);
                }
                int scrollerTop = scrollerVisualTop(scroller, content);
                if (!hasVerticalTranslation(scroller)) {
                    scroller.getLocationInWindow(at);
                    if (at[1] >= 0 && at[1] < scrollerTop) scrollerTop = at[1];
                }
                diagBarBottom = layoutBarBottom;
                diagScrollerTop = scrollerTop;
                int tol = Math.round(4f * density);
                boolean covers = contentCoversToolbar(content, toolbar) && !liftedMutated
                        && scrollerTop < layoutBarBottom - tol;
                diagCovers = covers;
                if (covers) {
                    int inset = Math.max(0, layoutBarBottom - scrollerTop);
                    diagInset = inset;
                    if (pad(scroller, inset, density)) layoutMutated = true;
                }
                nextOverlay = covers;
            } else {
                if (promoted) releasePromoted();
                nextOverlay = nativeOverlay || coverUnderBar;
            }

            if (!layoutMutated || (diagCount == 0 && (nextOverlay || promoted))) {
                logDiagnostics(nextOverlay, nativeOverlay, wantPromoted, diagCovers, diagLiftedMutated,
                        needStatusEdge, diagStrip, diagBarBottom, diagScrollerTop, diagInset, scroller);
            }

            toolbar.getLocationInWindow(origin);
            int newTop = -origin[1];
            boolean nextFixedGradient = fixedWallpaper == null && filePreview && !nextOverlay && previewGradient();
            if (nextFixedGradient && scopeRoot != null) {
                scopeRoot.getLocationInWindow(at);
                newTop = Math.max(newTop, at[1] - origin[1]);
            }
            if (fixedWallpaper != null) {
                // Native fixed headers already reserve room for the title and selection controls.
                // Sample the wallpaper directly so the back lens works above the list bounds.
                nextOverlay = true;
                clearBarChrome();
                if (chatInfo) applyOverlayWindowAndMasks();
                glass.backdrop(fixedWallpaper, fixedWallpaper);
                bandBackdrop.stop();
                band.release();
            } else if (nextOverlay) {
                clearBarChrome();
                applyOverlayWindowAndMasks();
                if (content != null) {
                    content.getLocationInWindow(at);
                    newTop = Math.max(-origin[1], at[1] - origin[1]);
                    glass.backdrop(content, content);
                    if (showOverlayGradient() && ChatGlassSurface.mode("native_top") == ChatGlassSurface.PLAIN) {
                        bandBackdrop.backdrop(content, content);
                    } else {
                        bandBackdrop.stop();
                    }
                }
                if (!showOverlayGradient()) band.release();
            } else {
                restoreChrome();
                if (!promoted) {
                    restoreStatus();
                    if (container != null && container.getBackground() == null && containerBackground != null) {
                        container.setBackground(containerBackground);
                    }
                }
                bandBackdrop.stop();
                if (!nextFixedGradient || overlay) band.release();
            }

            int newBottom = newTop + Math.round((toolbar.getHeight() - newTop) * ProgressiveTopBlur.HEIGHT_FACTOR);
            boolean changed = !active || overlay != nextOverlay || fixedGradient != nextFixedGradient
                    || newTop != top || newBottom != bottom
                    || buttons.size() != icons.size();
            fixedGradient = nextFixedGradient;
            overlay = nextOverlay;
            top = newTop;
            bottom = newBottom;

            float centerY = toolbar.getPaddingTop()
                    + (toolbar.getHeight() - toolbar.getPaddingTop() - toolbar.getPaddingBottom()) / 2f;
            float diameter = buttonDiameter(toolbar, density);
            float edge = buttonInset(density);
            float gap = 4f * density;
            int n = icons.size();
            if (centers.length < n) centers = new float[n];
            float[] nativeX = centers;
            for (int i = 0; i < n; i++) {
                View icon = icons.get(i);
                icon.getLocationInWindow(at);
                FloatingButtonPress.unscale(toolbar, icon, at);
                IconShift shift = shifts.get(icon);
                float dxApplied = shift == null ? 0f : shift.deltaX();
                nativeX[i] = at[0] - origin[0] + icon.getPaddingLeft()
                        + (icon.getWidth() - icon.getPaddingLeft() - icon.getPaddingRight()) / 2f - dxApplied;
            }
            float r = diameter / 2f;
            if (n > 0) {
                float maxSpan = toolbar.getWidth() - 2f * edge - Math.max(0, n - 1) * gap;
                r = Math.min(r, maxSpan / (2f * n));
            }
            for (int i = 1; i < n; i++) {
                r = Math.min(r, (nativeX[i] - nativeX[i - 1] - gap) / 2f);
            }
            if (r < 12f * density) {
                buttons.clear();
                buttonIcons.clear();
                while (!shadows.isEmpty()) shadows.remove(shadows.size() - 1).release();
                restoreShifts();
                press.clear();
            } else {
                float[] cx = centers;
                for (int i = 0; i < n; i++) {
                    cx[i] = Math.max(edge + r, Math.min(toolbar.getWidth() - edge - r, nativeX[i]));
                }
                for (int i = n - 2; i >= 0; i--) {
                    cx[i] = Math.min(cx[i], cx[i + 1] - 2f * r - gap);
                }
                if (n > 0 && cx[0] < edge + r) {
                    cx[0] = edge + r;
                    for (int i = 1; i < n; i++) {
                        cx[i] = Math.max(cx[i], cx[i - 1] + 2f * r + gap);
                    }
                }
                boolean darkPress = overlayIsDark();
                activeIcons.clear();
                livePress.clear();
                buttonIcons.clear();
                for (int i = 0; i < n; i++) {
                    if (i == buttons.size()) {
                        buttons.add(new RectF());
                        shadows.add(new LiquidGlassDecoration());
                    }
                    RectF bounds = buttons.get(i);
                    float left = cx[i] - r, topEdge = centerY - r, right = cx[i] + r, botEdge = centerY + r;
                    if (bounds.left != left || bounds.top != topEdge
                            || bounds.right != right || bounds.bottom != botEdge) changed = true;
                    bounds.set(left, topEdge, right, botEdge);

                    View icon = icons.get(i);
                    buttonIcons.add(icon);
                    activeIcons.add(icon);
                    IconShift shift = shifts.get(icon);
                    if (shift == null) {
                        shift = new IconShift(icon, toolbar);
                        shifts.put(icon, shift);
                    }
                    shift.align(toolbar, cx[i], centerY, origin, at);
                    if ((personalMoments || facingGroup) && icon instanceof ImageView image) {
                        if (shift.contrast == null) shift.contrast = new MomentsTopBarCards.Icon(image, false);
                        shift.contrast.apply(darkPress ? 0xfffafafa : 0xff202124);
                    }
                    View bound = press.bind(toolbar, icon, bounds, r, darkPress, this::invalidateSelf);
                    if (bound != null) livePress.add(bound);
                }
                while (buttons.size() > n) {
                    buttons.remove(buttons.size() - 1);
                    shadows.remove(shadows.size() - 1).release();
                }
                press.prune(livePress);
                livePress.clear();
                for (Iterator<Map.Entry<View, IconShift>> it = shifts.entrySet().iterator(); it.hasNext(); ) {
                    Map.Entry<View, IconShift> entry = it.next();
                    if (!activeIcons.contains(entry.getKey())) {
                        entry.getValue().restore();
                        it.remove();
                    }
                }
                activeIcons.clear();
            }
            if ((overlay && showOverlayGradient()) || fixedGradient)
                dirty.set(0, top, toolbar.getWidth(), Math.max(toolbar.getHeight(), bottom));
            else dirty.set(0, 0, toolbar.getWidth(), toolbar.getHeight());
            active = true;
            if (changed) invalidateSelf();
            return layoutMutated;
        }

        private boolean showOverlayGradient() {
            return progressiveEnabled() && (personalMoments || FeedCards.wallpaper(toolbar) == null);
        }

        private void pauseBackdrop() {
            bandBackdrop.stop();
            glass.stop();
        }

        private void refreshGlass() {
            glass.refresh();
            bandBackdrop.refresh();
        }

        private void restoreShifts() {
            for (IconShift shift : shifts.values()) shift.restore();
            shifts.clear();
        }

        private void logDiagnostics(boolean nextOverlay, boolean nativeOverlay, boolean wantPromoted,
                boolean covers, boolean liftedMutated, boolean needStatusEdge,
                int strip, int layoutBarBottom, int scrollerTop, int inset, ViewGroup scroller) {
            if (diagCount >= 4) return;
            try {
                toolbar.getLocationInWindow(origin);
                int tbY = origin[1], tbH = toolbar.getHeight(), tbPt = toolbar.getPaddingTop();
                String cntSummary = "null";
                if (content != null) {
                    content.getLocationInWindow(at);
                    cntSummary = content.getClass().getSimpleName() + "@" + at[1] + "+" + content.getHeight()
                            + "(pt=" + content.getPaddingTop() + ")";
                }
                String scSummary = "null";
                int scPt = -1, c0 = Integer.MIN_VALUE;
                if (scroller != null) {
                    scroller.getLocationInWindow(at);
                    scPt = scroller.getPaddingTop();
                    int scN = scroller.getChildCount();
                    c0 = scN > 0 ? scroller.getChildAt(0).getTop() : Integer.MIN_VALUE;
                    scSummary = scroller.getClass().getSimpleName() + "@" + at[1] + "+" + scroller.getHeight()
                            + "(pt=" + scPt + ",clip=" + scroller.getClipToPadding()
                            + ",n=" + scN + ",c0=" + c0 + ",sy=" + scroller.getScrollY() + ")";
                }
                String sig = nextOverlay + ":" + promoted + ":" + wantPromoted + ":" + covers
                        + ":" + inset + ":" + scPt + ":" + c0 + ":"
                        + (scroller == null ? "null" : scroller.getClass().getSimpleName());
                if (sig.equals(lastDiagSig)) return;
                lastDiagSig = sig;
                diagCount++;

                StringBuilder tree = new StringBuilder();
                if (content != null) {
                    ArrayDeque<View> queue = new ArrayDeque<>();
                    queue.add(content);
                    int recorded = 0;
                    for (int visited = 0; !queue.isEmpty() && visited < 120 && recorded < 10; visited++) {
                        View v = queue.removeFirst();
                        if (!visible(v)) continue;
                        if (v != content) {
                            v.getLocationInWindow(at);
                            if (tree.length() > 0) tree.append(' ');
                            tree.append(v.getClass().getSimpleName()).append('@').append(at[1])
                                    .append('+').append(v.getHeight()).append("(pt=").append(v.getPaddingTop()).append(')');
                            recorded++;
                        }
                        if (scroller(v) || !(v instanceof ViewGroup)) continue;
                        ViewGroup g = (ViewGroup) v;
                        for (int i = 0; i < g.getChildCount(); i++) queue.addLast(g.getChildAt(i));
                    }
                }
                log("act=" + activity.getClass().getSimpleName()
                        + " ov=" + nextOverlay + " prom=" + promoted + " nat=" + nativeOverlay
                        + " want=" + wantPromoted + " cov=" + covers + " lmut=" + liftedMutated
                        + " edge=" + needStatusEdge + " ovLay=" + (overlayLayout != null)
                        + " strip=" + strip + " barB=" + layoutBarBottom
                        + " scTop=" + scrollerTop + " inset=" + inset
                        + " lifted=" + lifted.size() + " pads=" + pads.size()
                        + " tb=" + toolbar.getClass().getSimpleName() + "@" + tbY + "+" + tbH + "(pt=" + tbPt + ")"
                        + " cnt=" + cntSummary + " sc=" + scSummary + " tree=[" + tree + "]");
            } catch (Throwable ignored) { }
        }

        private float density() { return toolbar.getResources().getDisplayMetrics().density; }

        @Override public void draw(Canvas canvas) {
            if (!active) return;
            try {
                float density = density();
                if (overlay) {
                    boolean dark = overlayIsDark();
                    int material = facingGroup ? ChatGlassSurface.LIQUID : ChatGlassSurface.mode("native_top");
                    int blur = ChatGlassSurface.blurRadiusDp("native_top", material);
                    if (showOverlayGradient()) {
                        ViewBackdropSampler bandSampler = material != ChatGlassSurface.PLAIN
                                ? glass.sharedSampler() : bandBackdrop.sharedSampler();
                        // When android.R.id.content also contains the toolbar, the sampler finds a
                        // sibling scene instead of recording the toolbar back into its own background.
                        band.draw(canvas, canvas.isHardwareAccelerated() ? bandSampler : null,
                                toolbar.getWidth(), top, bottom, density, dark, 1f);
                    }
                    int fill = dark ? 0xFF282828 : 0xFFF7F7F7;
                    if ((personalMoments || facingGroup) && material != ChatGlassSurface.PLAIN)
                        fill = dark ? 0x86212830 : 0x88ffffff;
                    strokePaint.setColor(dark ? 0x26FFFFFF : 0xB8FFFFFF);
                    float halfStroke = strokePaint.getStrokeWidth() / 2f;
                    for (int i = 0; i < buttons.size(); i++) {
                        RectF button = buttons.get(i);
                        if (button.width() < 24f * density) continue;
                        float radius = button.width() / 2f;
                        float s = i < buttonIcons.size() ? press.scaleFor(buttonIcons.get(i)) : 1f;
                        int save = s != 1f ? canvas.save() : Integer.MIN_VALUE;
                        if (save != Integer.MIN_VALUE) canvas.scale(s, s, button.centerX(), button.centerY());
                        glass.configure(fill, radius, density, dark, material, blur);
                        shadows.get(i).dropShadow(canvas, button, radius, density, dark);
                        glass.setBounds(Math.round(button.left), Math.round(button.top), Math.round(button.right), Math.round(button.bottom));
                        glass.draw(canvas);
                        if (material == ChatGlassSurface.PLAIN) {
                            strokeRect.set(button.left + halfStroke, button.top + halfStroke,
                                    button.right - halfStroke, button.bottom - halfStroke);
                            float strokeRadius = Math.max(0f, radius - halfStroke);
                            canvas.drawRoundRect(strokeRect, strokeRadius, strokeRadius, strokePaint);
                        }
                        if (save != Integer.MIN_VALUE) canvas.restoreToCount(save);
                    }
                } else {
                    if (toolbarBackground != null) toolbarBackground.draw(canvas);
                    boolean darkBar = barIsDark(toolbar.getContext());
                    // Fixed reader surfaces cannot be moved behind the toolbar or sampled reliably.
                    if (fixedGradient) {
                        band.draw(canvas, null, toolbar.getWidth(), top, bottom, density, darkBar, 1f);
                    }
                    int fill = darkBar ? 0xFF282828 : 0xFFF7F7F7;
                    strokePaint.setColor(darkBar ? 0x26FFFFFF : 0xB8FFFFFF);
                    float halfStroke = strokePaint.getStrokeWidth() / 2f;
                    for (int i = 0; i < buttons.size(); i++) {
                        RectF button = buttons.get(i);
                        if (button.width() < 24f * density) continue;
                        float radius = button.width() / 2f;
                        float s = i < buttonIcons.size() ? press.scaleFor(buttonIcons.get(i)) : 1f;
                        int save = s != 1f ? canvas.save() : Integer.MIN_VALUE;
                        if (save != Integer.MIN_VALUE) canvas.scale(s, s, button.centerX(), button.centerY());
                        shadows.get(i).dropShadow(canvas, button, radius, density, darkBar);
                        glass.configure(fill, radius, density, darkBar, ChatGlassSurface.PLAIN, 0);
                        glass.setBounds(Math.round(button.left), Math.round(button.top), Math.round(button.right), Math.round(button.bottom));
                        glass.draw(canvas);
                        strokeRect.set(button.left + halfStroke, button.top + halfStroke,
                                button.right - halfStroke, button.bottom - halfStroke);
                        float strokeRadius = Math.max(0f, radius - halfStroke);
                        canvas.drawRoundRect(strokeRect, strokeRadius, strokeRadius, strokePaint);
                        if (save != Integer.MIN_VALUE) canvas.restoreToCount(save);
                    }
                }
            } catch (Throwable ignored) { }
        }

        void dispose() {
            if (toolbar.getBackground() == this) toolbar.setBackground(toolbarBackground);
            releasePromoted();
            restoreStatus();
            restoreChrome();
            if (active && container != null && container.getBackground() == null && containerBackground != null) {
                container.setBackground(containerBackground);
            }
            restoreShifts();
            press.clear();
            buttonIcons.clear();
            for (ClipState clip : clips) clip.restore();
            clips.clear();
            bandBackdrop.stop();
            glass.stop();
            band.release();
            for (LiquidGlassDecoration shadow : shadows) shadow.release();
            active = false;
            overlay = false;
        }

        @Override protected void onBoundsChange(Rect bounds) {
            if (toolbarBackground != null) toolbarBackground.setBounds(bounds);
        }
        @Override public Rect getDirtyBounds() { return dirty; }
        @Override public void getOutline(Outline outline) {
            if (overlay) { outline.setEmpty(); return; }
            if (toolbarBackground != null) toolbarBackground.getOutline(outline);
            else outline.setEmpty();
        }
        @Override public void setAlpha(int alpha) { }
        @Override public void setColorFilter(ColorFilter filter) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
