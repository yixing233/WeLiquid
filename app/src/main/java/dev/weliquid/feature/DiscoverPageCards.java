package dev.weliquid.feature;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.widget.AbsListView;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.WeakHashMap;

import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.WexStore;

/**
 * Restyles WeChat's Contacts ("通讯录"), Discover ("发现"), Me ("我"), and Settings ("设置")
 * lists into inset grouped rounded cards adapting to Light/Dark mode and home wallpaper.
 */
public final class DiscoverPageCards {
    private static final int ENTERPRISE_TITLE_ID = 0x7f0908ed;
    private static final int ENTERPRISE_ENTRIES_ID = 0x7f0915da;
    private static final int ENTERPRISE_ITEM_ID = 0x7f091d6d;
    static final String KEY_CONTACTS_ENABLED = "contacts_cards_enabled";
    static final String KEY_ENABLED = "discover_cards_enabled";
    static final String KEY_ME_ENABLED = "me_cards_enabled";
    static final String KEY_SETTINGS_ENABLED = "settings_cards_enabled";

    enum PageCard {
        SEARCH("search_cards_enabled"),
        CHAT_SEARCH("chat_search_cards_enabled"),
        START_GROUP("start_group_cards_enabled"),
        RECOMMEND("recommend_friend_cards_enabled"),
        REMARK("friend_remark_cards_enabled"),
        REQUESTS("friend_requests_cards_enabled"),
        ROOMS("contact_rooms_cards_enabled"),
        LABELS("contact_labels_cards_enabled"),
        BRANDS("contact_brands_cards_enabled"),
        ENTERPRISE("contact_enterprise_cards_enabled"),
        OPEN_IM("contact_openim_cards_enabled"),
        ONLY_CHAT("only_chat_cards_enabled"),
        SERVICES("me_services_cards_enabled"),
        FAVORITES("me_favorites_cards_enabled"),
        ALBUM("me_album_cards_enabled"),
        PERSONAL_MOMENTS("moments_personal_cards_enabled"),
        SETTINGS_SEARCH("settings_search_glass_enabled"),
        INTERACTIONS("moments_interaction_cards_enabled"),
        ADD_FRIEND("add_friend_cards_enabled"),
        PROFILE("contact_profile_cards_enabled"),
        FRIEND_SETTINGS("friend_settings_cards_enabled"),
        PERMISSIONS("friend_permissions_cards_enabled"),
        CHAT_INFO("chat_info_cards_enabled"),
        ROOM_INFO("room_info_cards_enabled");

        final String key;

        PageCard(String key) { this.key = key; }

        boolean enabled() { return WexStore.INSTANCE.getBool(key, true); }
    }

    private static PageCard preferenceCard(String page) {
        return switch (page) {
            case "com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsUI",
                 "com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsByOtherWayUI" -> PageCard.ADD_FRIEND;
            case "com.tencent.mm.plugin.profile.ui.ContactInfoUI",
                 "com.tencent.mm.plugin.profile.ui.ContactMoreInfoUIWxContact",
                 "com.tencent.mm.plugin.profile.ui.ContactMoreInfoUI" -> PageCard.PROFILE;
            case "com.tencent.mm.plugin.profile.ui.ProfileSettingUI" -> PageCard.FRIEND_SETTINGS;
            case "com.tencent.mm.plugin.profile.ui.PermissionSettingUI",
                 "com.tencent.mm.plugin.profile.ui.PermissionSettingUI2" -> PageCard.PERMISSIONS;
            case "com.tencent.mm.ui.SingleChatInfoUI" -> PageCard.CHAT_INFO;
            case "com.tencent.mm.chatroom.ui.ChatroomInfoUI" -> PageCard.ROOM_INFO;
            default -> null;
        };
    }
    static final int CARD_MARGIN_H_DP = 12;
    static final float CARD_RADIUS_DP = 18f;
    static final int CARD_GROUP_GAP_DP = 10;
    static final int ROW_MIN_HEIGHT_DP = 54;
    static final int DIVIDER_START_DP = 54;
    static final int CONTACTS_DIVIDER_START_DP = 64;
    static final int SETTINGS_DIVIDER_START_DP = 16;
    static final int DIVIDER_END_DP = 16;

    static final int POS_SOLO = 0;
    static final int POS_TOP = 1;
    static final int POS_MIDDLE = 2;
    static final int POS_BOTTOM = 3;

    private static final int KIND_UNKNOWN = 0;
    private static final int KIND_ITEM = 1;
    private static final int KIND_SPACER = 2;
    private static final int KIND_EMPTY = 3;
    private static final int KIND_HEADER = 4;
    private static final int KIND_SECTION_HEADER = 5;
    private static final int KIND_FOOTER = 6;
    private static final int KIND_INLINE_HEADER_ITEM = 7;
    private static final int KIND_MULTI_ROW_GROUP = 8;
    private static final int KIND_SEARCH = 9;
    private static final int KIND_MEDIA_FOOTER = 10;
    private static final int KIND_HERO = 11;
    private static final int KIND_PROFILE = 12;

    private static final int CONTACTS_SLOT = 1;
    private static final int DISCOVER_SLOT = 2;
    private static final int ME_SLOT = 3;
    private static final int SETTINGS_SLOT = 4;
    private static final int CONTACTS_LIST_ID = 0x7f090267;
    private static final int CONTACT_SEARCH_ID = 0x7f095b5b;
    private static final int FRIEND_SHORTCUT_ID = 0x7f093152;
    private static final int FRIEND_SHORTCUT_FILL_ID = 0x7f093160;
    private static final int SWIPE_PAGE_ID = 0x7f09655d;
    // Verified host settings layouts: search header, legal links, section label and click owner.
    private static final int SETTINGS_SEARCH_ID = 0x7f095d5e;
    private static final int SETTINGS_LEGAL_LINKS_ID = 0x7f095d57;
    private static final int SETTINGS_SECTION_ID = 0x7f093633;
    private static final int SETTINGS_ROW_ID = 0x7f0959b3;
    // WeChat's Me and contact headers share the status layout.
    private static final int CONTACT_PROFILE_HEADER_ID = 0x7f0915b1;
    private static final int CONTACT_PROFILE_DETAILS_ID = 0x7f0915ad;
    private static final int PROFILE_STATUS_CONTENT_ID = 0x7f093ca4;
    private static final int PROFILE_STATUS_STRIP_ID = 0x7f093cf0;
    private static final int PROFILE_STATUS_BUTTON_ID = 0x7f093c88;
    private static final int ME_NICKNAME_ID = 0x7f094c7b;
    private static final int[] CONTACT_BACKPLATES = {0x7f0914b5, 0x7f091a0a, PROFILE_STATUS_STRIP_ID};
    private static final int[] ME_BACKPLATES = {0x7f0935d1, 0x7f0935d3, PROFILE_STATUS_STRIP_ID};
    private static final long SCAN_MS = 350L;
    private static final String LAUNCHER = "com.tencent.mm.ui.LauncherUI";
    private static final String CHATTING = "com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout";
    private static final String CONVERSATION_LIST = "com.tencent.mm.ui.conversation.ConversationListView";
    private static final String WX_PAGER = "com.tencent.mm.ui.mogic.WxViewPager";
    private static final String CUSTOM_PAGER = "com.tencent.mm.ui.base.CustomViewPager";
    private static final String ANDROIDX_RECYCLER = "androidx.recyclerview.widget.RecyclerView";
    private static final String WX_RECYCLER = "com.tencent.mm.view.recyclerview.WxRecyclerView";
    private static final String BOUNCE_VIEW = "com.tencent.mm.ui.widget.pulldown.MMWeUIBounceView";
    private static final String MYPAGE_BG_TAG = "wex_mypage_bg_tag";
    private static final String[] UTILITY_PREFERENCES = {
            "com.tencent.mm.plugin.account.security.ui.MySafeDeviceListUI",
            "com.tencent.mm.plugin.account.security.ui.MySafeDeviceDetailUI",
            "com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsUI",
            "com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsByOtherWayUI",
            "com.tencent.mm.plugin.subapp.ui.pluginapp.InviteFriendsBy3rdUI",
            "com.tencent.mm.plugin.subapp.ui.openapi.AddAppUI",
            "com.tencent.mm.plugin.subapp.ui.openapi.ServiceAppUI",
            "com.tencent.mm.plugin.topstory.ui.home.TopStorySettingUI",
            "com.tencent.mm.plugin.topstory.ui.home.TopStoryTabSettingAffinityUI",
            "com.tencent.mm.plugin.topstory.ui.home.TopStorySettingVisibilityDetailUI",
            "com.tencent.mm.plugin.sns.ui.SnsPermissionUI",
            "com.tencent.mm.plugin.sns.ui.SnsMsgInteractionMgr",
            "com.tencent.mm.plugin.sns.ui.SnsAdLBSAuthManagerUI",
            "com.tencent.mm.plugin.brandservice.ui.ReceiveTemplateMsgMgrUI",
            "com.tencent.mm.plugin.brandservice.ui.timeline.BizTimeLineSettingUI",
            "com.tencent.mm.ui.SingleChatInfoUI",
            "com.tencent.mm.chatroom.ui.ChatroomInfoUI",
            "com.tencent.mm.plugin.profile.ui.ContactInfoUI",
            "com.tencent.mm.plugin.profile.ui.ProfileSettingUI"
    };
    private static final String[] SETTINGS_EXCLUDED_TOKENS = {
            "QRCode", "Preview", "HeadImg", "Avatar", "Camera", "Scan",
            "Font", "TextSize", "SelectBg", "ChattingBackground",
            "Modify", "Edit", "Alias", "SwitchAccount", "Search",
            "WebView", "Dialog", "Transparent", "Ringtone", "Video",
            "Photo", "Crop", "Gallery", "Picker", "Splash", "Login",
            "Bind", "Verify", "Unfamiliar", "Signature", "Intro",
            "Emoji", "Translate"
    };

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final WeakHashMap<Activity, Session> SESSIONS = new WeakHashMap<>();
    private static final WeakHashMap<Object, Session> EMBEDDED = new WeakHashMap<>();
    private static boolean embeddedHookAttempted;
    private static final WeakHashMap<ViewGroup, SavedListState> SAVED_LISTS = new WeakHashMap<>();
    private static final WeakHashMap<ViewGroup, Integer> LIST_SLOTS = new WeakHashMap<>();
    private static final WeakHashMap<ViewGroup, ListMeta> LIST_META = new WeakHashMap<>();
    private static final WeakHashMap<ViewGroup, WeakReference<View>> LIST_PAGES = new WeakHashMap<>();
    private static final WeakHashMap<View, SavedRowState> SAVED_ROWS = new WeakHashMap<>();
    private static final WeakHashMap<View, SavedSpacerState> SAVED_SPACERS = new WeakHashMap<>();
    private static final WeakHashMap<View, SavedContainerState> SAVED_CONTAINERS = new WeakHashMap<>();
    private static final WeakHashMap<View, StaticRowLayout> STATIC_LAYOUTS = new WeakHashMap<>();
    private static final WeakHashMap<View, ProfileHeaderState> PROFILE_HEADERS = new WeakHashMap<>();
    private static boolean initialized;

    private DiscoverPageCards() {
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
                    if (param.hasThrowable() || !(param.thisObject instanceof Activity)) {
                        return;
                    }
                    Activity activity = (Activity) param.thisObject;
                    SecondaryWallpaper.attach(activity);
                    hookEmbeddedPages(activity.getClass().getClassLoader());
                    if (isLauncher(activity) || isSettingsActivity(activity)) {
                        syncActivity(activity, true);
                    }
                }
            });
            XposedBridge.hookAllMethods(Activity.class, "onWindowFocusChanged", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable() || !(param.thisObject instanceof Activity)) {
                        return;
                    }
                    if (param.args != null && param.args.length == 1 && Boolean.TRUE.equals(param.args[0])) {
                        Activity activity = (Activity) param.thisObject;
                        if (isLauncher(activity) || isSettingsActivity(activity)) {
                            syncActivity(activity, false);
                        }
                    }
                }
            });
            XposedBridge.hookAllMethods(Activity.class, "onDestroy", new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!(param.thisObject instanceof Activity)) {
                        return;
                    }
                    Activity activity = (Activity) param.thisObject;
                    if (!isLauncher(activity) && !isSettingsActivity(activity)) {
                        return;
                    }
                    Session session = SESSIONS.remove(activity);
                    if (session != null) {
                        session.dispose();
                    }
                }
            });
        } catch (Throwable error) {
            log("init error=" + error.getClass().getSimpleName());
        }
    }

    public static void refresh() {
        Runnable task = () -> {
            boolean contactsEnabled = isContactsEnabled();
            boolean discoverEnabled = isEnabled();
            boolean meEnabled = isMeEnabled();
            List<Session> sessions = new ArrayList<>(SESSIONS.values());
            sessions.addAll(EMBEDDED.values());
            for (Session session : sessions) {
                if (session.settingsActivity) {
                    if (session.settingsEnabled()) {
                        session.forceScan();
                    } else {
                        session.restore();
                    }
                } else if (contactsEnabled || discoverEnabled || meEnabled) {
                    session.forceScan();
                } else {
                    session.restore();
                }
            }
            for (ViewGroup list : new ArrayList<>(SAVED_LISTS.keySet())) {
                if (list == null) {
                    continue;
                }
                Integer slotVal = LIST_SLOTS.get(list);
                int slot = slotVal == null ? DISCOVER_SLOT : slotVal;
                if (isSlotEnabled(slot)) {
                    WeakReference<View> pageRef = LIST_PAGES.get(list);
                    applyToList(list, pageRef == null ? null : pageRef.get(), slot);
                } else {
                    restoreList(list);
                }
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run();
        } else {
            MAIN.post(task);
        }
    }

    static boolean isContactsEnabled() {
        try {
            return WexStore.INSTANCE.getBool(KEY_CONTACTS_ENABLED, true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    static boolean isEnabled() {
        try {
            return WexStore.INSTANCE.getBool(KEY_ENABLED, true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    static boolean isMeEnabled() {
        try {
            return WexStore.INSTANCE.getBool(KEY_ME_ENABLED, true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    static boolean isSettingsEnabled() {
        try {
            return WexStore.INSTANCE.getBool(KEY_SETTINGS_ENABLED, true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static boolean isSlotEnabled(int slot) {
        if (slot == CONTACTS_SLOT) {
            return isContactsEnabled();
        }
        if (slot == ME_SLOT) {
            return isMeEnabled();
        }
        if (slot == SETTINGS_SLOT) {
            return isSettingsEnabled();
        }
        return isEnabled();
    }

    private static boolean isAnyEnabled() {
        return isContactsEnabled() || isEnabled() || isMeEnabled() || isSettingsEnabled();
    }

    private static boolean isLauncher(Activity activity) {
        return activity != null && LAUNCHER.equals(activity.getClass().getName());
    }

    static boolean isSettingsActivity(Activity activity) {
        if (activity == null || !"com.tencent.mm".equals(activity.getPackageName())) {
            return false;
        }
        return isSettingsActivityName(activity.getClass().getName(), isPreferenceType(activity.getClass()));
    }

    private static boolean isPreferenceType(Class<?> type) {
        for (Class<?> cur = type; cur != null && cur != Activity.class; cur = cur.getSuperclass()) {
            String superName = cur.getName();
            if (superName.endsWith(".MMPreference") || superName.contains("MMPreference")) {
                return true;
            }
        }
        return false;
    }

    /** WeChat can host these same preference pages as VAS fragments inside LauncherUI. */
    private static void hookEmbeddedPages(ClassLoader loader) {
        if (embeddedHookAttempted) return;
        embeddedHookAttempted = true;
        try {
            Class<?> fragment = Class.forName("com.tencent.mm.ui.vas.VASCommonFragment", false, loader);
            XC_MethodHook shown = new XC_MethodHook() {
                @Override protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    try { syncEmbeddedPage(param.thisObject); }
                    catch (Throwable error) { log("embedded-page error=" + error.getClass().getSimpleName()); }
                }
            };
            XposedBridge.hookAllMethods(fragment, "onViewCreated", shown);
            XposedBridge.hookAllMethods(fragment, "onResume", shown);
            XposedBridge.hookAllMethods(fragment, "onDestroyView", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam param) {
                    NativeTopBarCards.releaseEmbedded(param.thisObject);
                    Session session = EMBEDDED.remove(param.thisObject);
                    if (session != null) session.dispose();
                }
            });
        } catch (ClassNotFoundException ignored) {
            // Older hosts expose these pages as Activities.
        } catch (Throwable error) { log("embedded-hook error=" + error.getClass().getSimpleName()); }
    }

    private static void syncEmbeddedPage(Object fragment) throws ReflectiveOperationException {
        Class<?> type = fragment.getClass();
        Object arguments = type.getMethod("getArguments").invoke(fragment);
        if (arguments == null) return;
        Object page = arguments.getClass().getMethod("getSerializable", String.class).invoke(arguments, "VAS_CLASS");
        if (!(page instanceof Class<?>)) return;
        Class<?> pageType = (Class<?>) page;
        boolean preview = NativeTopBarCards.isFilePreview(pageType.getName());
        if (!preview && !isSettingsActivityName(pageType.getName(), isPreferenceType(pageType))) return;
        Object rawView = type.getMethod("getView").invoke(fragment);
        Object rawActivity = type.getMethod("getActivity").invoke(fragment);
        if (!(rawView instanceof View) || !(rawActivity instanceof Activity)) return;
        View view = (View) rawView;
        if (preview) {
            NativeTopBarCards.syncEmbedded(fragment, (Activity) rawActivity, view, pageType.getName());
            return;
        }
        PageCard card = preferenceCard(pageType.getName());
        if (card == PageCard.ADD_FRIEND || card == PageCard.PROFILE || card == PageCard.FRIEND_SETTINGS
                || card == PageCard.PERMISSIONS || card == PageCard.CHAT_INFO || card == PageCard.ROOM_INFO) {
            if (card == PageCard.ADD_FRIEND || card == PageCard.PERMISSIONS) SecondaryWallpaper.attachEmbedded(view, card);
            NativeTopBarCards.syncEmbedded(fragment, (Activity) rawActivity, view, pageType.getName());
        }
        Session session = EMBEDDED.get(fragment);
        if (session == null || session.content() != view) {
            if (session != null) session.dispose();
            session = new Session((Activity) rawActivity, true, view, pageType.getName());
            EMBEDDED.put(fragment, session);
        }
        session.watch(); session.forceScan();
    }

    static boolean isSettingsActivityName(String className, boolean isMMPreference) {
        if (className == null || className.isEmpty()) {
            return false;
        }
        if (isMMPreference && Arrays.asList(UTILITY_PREFERENCES).contains(className)) return true;
        if (preferenceCard(className) == PageCard.PERMISSIONS
                || "com.tencent.mm.plugin.profile.ui.ContactMoreInfoUI".equals(className)
                || "com.tencent.mm.plugin.profile.ui.ContactMoreInfoUIWxContact".equals(className)) return true;
        if (className.startsWith("com.tencent.mm.plugin.setting.ui.setting.permission.Setting")
                && className.endsWith("PermissionUI")) return true;
        if ("com.tencent.mm.plugin.setting.ui.setting.SettingsAboutCamera".equals(className)
                || "com.tencent.mm.plugin.setting.ui.setting.SettingsTranslateLanguageUI".equals(className)) {
            return isMMPreference;
        }
        boolean newSettingPkg = className.startsWith("com.tencent.mm.plugin.setting.ui.setting_new.");
        boolean legacySettingPkg = className.startsWith("com.tencent.mm.plugin.setting.ui.setting.");
        if (!newSettingPkg && !legacySettingPkg
                && !(isMMPreference && className.startsWith("com.tencent.mm.plugin.setting."))) {
            return false;
        }
        int dot = className.lastIndexOf('.');
        String simple = dot >= 0 ? className.substring(dot + 1) : className;
        for (String token : SETTINGS_EXCLUDED_TOKENS) {
            if (simple.contains(token)) {
                return false;
            }
        }
        return newSettingPkg || isMMPreference || (legacySettingPkg && simple.startsWith("Settings"));
    }

    private static void syncActivity(Activity activity, boolean force) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        boolean settings = isSettingsActivity(activity);
        boolean active = settings ? isSettingsEnabled()
                : (isContactsEnabled() || isEnabled() || isMeEnabled());
        Session session = SESSIONS.get(activity);
        if (!active) {
            if (session != null) {
                session.restore();
            }
            return;
        }
        if (session == null) {
            session = new Session(activity, settings);
            SESSIONS.put(activity, session);
        }
        session.watch();
        if (force) {
            session.forceScan();
        }
    }

    static ViewGroup findContactsList(View content) {
        return findSlotList(content, CONTACTS_SLOT, true);
    }

    static ListView findDiscoverList(View content) {
        ViewGroup found = findSlotList(content, DISCOVER_SLOT, false);
        return found instanceof ListView ? (ListView) found : null;
    }

    static ListView findMeList(View content) {
        ViewGroup found = findSlotList(content, ME_SLOT, false);
        return found instanceof ListView ? (ListView) found : null;
    }

    private static ViewGroup findSlotList(View content, int targetSlot, boolean allowRecycler) {
        if (content == null || content.getWidth() <= 0) {
            return null;
        }
        View pager = NavigationBarFeature.pager();
        if (pager == null || !pager.isAttachedToWindow() || pager.getRootView() != content.getRootView()) {
            pager = findHomePager(content);
        }
        View page = pageAtSlot(pager, targetSlot);
        if (page == null) {
            return null;
        }
        return findListInPage(page, allowRecycler);
    }

    private static View findHomePager(View content) {
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(content);
        for (int visited = 0; !queue.isEmpty() && visited < 400; visited++) {
            View view = queue.removeFirst();
            String name = view.getClass().getName();
            if (WX_PAGER.equals(name) || CUSTOM_PAGER.equals(name)) {
                return view;
            }
            if (CHATTING.equals(name) || view instanceof AbsListView) {
                continue;
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                int count = group.getChildCount();
                for (int i = 0; i < count; i++) {
                    View child = group.getChildAt(i);
                    if (child != null) {
                        queue.addLast(child);
                    }
                }
            }
        }
        return null;
    }

    static View discoverPage(View pager) {
        return pageAtSlot(pager, DISCOVER_SLOT);
    }

    static View mePage(View pager) {
        return pageAtSlot(pager, ME_SLOT);
    }

    static View pageAtSlot(View pager, int targetSlot) {
        if (!(pager instanceof ViewGroup)) {
            return null;
        }
        int pageWidth = pager.getWidth() - pager.getPaddingLeft() - pager.getPaddingRight();
        if (pageWidth <= 0) {
            return null;
        }
        ViewGroup group = (ViewGroup) pager;
        int padL = pager.getPaddingLeft();
        int count = group.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = group.getChildAt(i);
            if (child == null || child.getVisibility() == View.GONE || child.getWidth() != pageWidth) {
                continue;
            }
            int slot = (child.getLeft() - padL) / pageWidth;
            if (slot == targetSlot) {
                return child;
            }
        }
        return null;
    }

    private static boolean isRecyclerView(Class<?> type) {
        for (Class<?> cur = type; cur != null && cur != Object.class; cur = cur.getSuperclass()) {
            String name = cur.getName();
            if (ANDROIDX_RECYCLER.equals(name) || WX_RECYCLER.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static ViewGroup findListInPage(View page, boolean allowRecycler) {
        if (page instanceof ListView || (allowRecycler && isRecyclerView(page.getClass()))) {
            return (ViewGroup) page;
        }
        ViewGroup best = null;
        int bestWidth = 0;
        int minWidth = Math.max(1, Math.round(page.getWidth() * 0.5f));
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(page);
        for (int visited = 0; !queue.isEmpty() && visited < 256; visited++) {
            View view = queue.removeFirst();
            if (view.getVisibility() == View.GONE) {
                continue;
            }
            String name = view.getClass().getName();
            if (CHATTING.equals(name) || CONVERSATION_LIST.equals(name)) {
                continue;
            }
            boolean isLv = view instanceof ListView;
            boolean isRv = !isLv && allowRecycler && isRecyclerView(view.getClass());
            if (isLv || isRv) {
                ViewGroup candidate = (ViewGroup) view;
                int id = candidate.getId();
                if ((allowRecycler && id == CONTACTS_LIST_ID) || id == android.R.id.list) {
                    return candidate;
                }
                int w = candidate.getWidth() > 0 ? candidate.getWidth() : minWidth;
                if (w >= minWidth && w >= bestWidth) {
                    best = candidate;
                    bestWidth = w;
                }
                continue;
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                int count = group.getChildCount();
                for (int i = 0; i < count; i++) {
                    View child = group.getChildAt(i);
                    if (child != null) {
                        queue.addLast(child);
                    }
                }
            }
        }
        return best;
    }

    private static boolean isSettingsColumn(View view) {
        if (!(view instanceof LinearLayout) || ((LinearLayout) view).getOrientation() != LinearLayout.VERTICAL
                || !(view.getParent() instanceof View)) return false;
        for (Class<?> type = view.getParent().getClass(); type != null; type = type.getSuperclass()) {
            if ("android.widget.ScrollView".equals(type.getName())
                    || "androidx.core.widget.NestedScrollView".equals(type.getName())) return true;
        }
        return false;
    }

    private static boolean hasSettingsEntries(ViewGroup column) {
        if (containsEditText(column)) return false;
        // Selecting Chats Only hides the second permission group.
        if (column.findViewById(0x7f09664a) != null && column.findViewById(0x7f094cf7) != null) return true;
        float density = column.getResources().getDisplayMetrics().density;
        int entries = 0;
        for (int i = 0; i < column.getChildCount(); i++) {
            View child = column.getChildAt(i);
            if (settingsColumnEntry(child, density) && ++entries >= 2) return true;
        }
        return false;
    }

    /** Excludes standalone descriptions/links, hero images and titles from static settings lists. */
    private static boolean settingsColumnEntry(View child, float density) {
        return child instanceof ViewGroup && child.getId() != 0x7f0948c4 && child.getVisibility() == View.VISIBLE
                && viewHeight(child) >= Math.round(36f * density)
                && !containsEditText(child) && inspectRowContent(child)[0]
                && (hasClickableTarget(child) || hasInteractiveControl(child));
    }

    static ViewGroup findSettingsList(View content) {
        if (content == null || content.getWidth() <= 0) {
            return null;
        }
        int minWidth = Math.max(1, Math.round(content.getWidth() * 0.5f));
        ViewGroup best = null;
        ViewGroup column = null;
        int bestWidth = 0;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(content);
        for (int visited = 0; !queue.isEmpty() && visited < 320; visited++) {
            View view = queue.removeFirst();
            if (view == null || view.getVisibility() == View.GONE) {
                continue;
            }
            String name = view.getClass().getName();
            if (CHATTING.equals(name) || CONVERSATION_LIST.equals(name)
                    || "androidx.appcompat.widget.Toolbar".equals(name)
                    || "androidx.appcompat.widget.ActionBarContainer".equals(name)) {
                continue;
            }
            boolean isLv = view instanceof ListView;
            boolean isRv = !isLv && isRecyclerView(view.getClass());
            if (isLv || isRv) {
                ViewGroup candidate = (ViewGroup) view;
                if (isLv && candidate.getId() == android.R.id.list) {
                    return containsEditText(candidate) ? null : candidate;
                }
                int w = candidate.getWidth() > 0 ? candidate.getWidth() : minWidth;
                if (w >= minWidth && w >= bestWidth) {
                    best = candidate;
                    bestWidth = w;
                }
                continue;
            }
            if (isSettingsColumn(view) && view.getWidth() >= minWidth && hasSettingsEntries((ViewGroup) view)) {
                column = (ViewGroup) view;
                continue;
            }
            if (view instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) view;
                int count = group.getChildCount();
                for (int i = 0; i < count; i++) {
                    View child = group.getChildAt(i);
                    if (child != null) {
                        queue.addLast(child);
                    }
                }
            }
        }
        if (best != null && containsEditText(best)) {
            return null;
        }
        return best != null ? best : column;
    }

    static View findSettingsPageRoot(ViewGroup list, View content) {
        if (list == null || list == content) {
            return null;
        }
        View directParent = list.getParent() instanceof View && list.getParent() != content
                ? (View) list.getParent() : null;
        ViewParent cur = list.getParent();
        for (int depth = 0; cur instanceof View && cur != content && depth < 4; depth++) {
            View v = (View) cur;
            if (BOUNCE_VIEW.equals(v.getClass().getName())) {
                return v;
            }
            cur = v.getParent();
        }
        return directParent;
    }

    static void applyToList(ViewGroup list, View pageRoot) {
        applyToList(list, pageRoot, DISCOVER_SLOT);
    }

    static void applyToList(ViewGroup list, View pageRoot, int slot) {
        applyToList(list, pageRoot, slot, null);
    }

    private static void applyToList(ViewGroup list, View pageRoot, int slot, Session session) {
        if (list == null) {
            return;
        }
        LIST_SLOTS.put(list, slot);
        boolean isContacts = slot == CONTACTS_SLOT;
        boolean isMe = slot == ME_SLOT;
        boolean isSettings = slot == SETTINGS_SLOT;
        if (!isSlotEnabled(slot)) {
            restoreList(list);
            return;
        }
        if (pageRoot != null) LIST_PAGES.put(list, new WeakReference<>(pageRoot));
        else LIST_PAGES.remove(list);

        View ownedPageRoot = isMe && WallpaperUnderlay.find(list) == null ? null : pageRoot;
        SavedListState saved = SAVED_LISTS.get(list);
        if (saved == null) {
            saved = new SavedListState(list, ownedPageRoot);
            SAVED_LISTS.put(list, saved);
        } else {
            saved.bindPage(ownedPageRoot);
        }
        if (session != null && (saved.owner == null || saved.owner.get() != session)) {
            saved.owner = new WeakReference<>(session);
        }

        float density = list.getResources().getDisplayMetrics().density;
        if (density <= 0f) {
            density = 1f;
        }
        boolean dark = SettingsTheme.isDark(list.getContext());
        boolean wallpaper = WallpaperUnderlay.find(list) != null;
        saved.canvasColor = wallpaper ? Color.TRANSPARENT : (dark ? 0xFF0F1012 : 0xFFF2F3F5);

        if (!isMe && !isContacts && !isSettings) {
            int insetH = Math.round(CARD_MARGIN_H_DP * density);
            if (list.getPaddingLeft() != insetH || list.getPaddingRight() != insetH) {
                // Preserve paddingTop (HomeTopBarCards) and paddingBottom (bottom navigation bar).
                list.setPadding(insetH, list.getPaddingTop(), insetH, list.getPaddingBottom());
            }
            if (list.getClipToPadding()) {
                list.setClipToPadding(false);
            }
        }
        if (list instanceof ListView) {
            ListView lv = (ListView) list;
            if (isSettings && (list.getPaddingLeft() != 0 || list.getPaddingRight() != 0)) {
                // Preference pages such as About already inset the list. Cards own that inset once.
                list.setPadding(0, list.getPaddingTop(), 0, list.getPaddingBottom());
            }
            if (lv.getDivider() != null) {
                lv.setDivider(null);
            }
            if (lv.getDividerHeight() != 0) {
                lv.setDividerHeight(0);
            }
            if (!(lv.getSelector() instanceof ColorDrawable)
                    || ((ColorDrawable) lv.getSelector()).getColor() != Color.TRANSPARENT) {
                lv.setSelector(new ColorDrawable(Color.TRANSPARENT));
            }
        }
        if (list.isVerticalScrollBarEnabled()) {
            list.setVerticalScrollBarEnabled(false);
        }

        // Inspect the bound header before painting over any host-provided status art.
        boolean previousStatus = saved.profileStatus;
        styleVisibleRows(list);
        if (previousStatus == saved.profileStatus) saved.applyCanvas(list);
    }

    static void styleVisibleRows(ViewGroup list) {
        if (list == null) {
            return;
        }
        Integer slotVal = LIST_SLOTS.get(list);
        int slot = slotVal == null ? DISCOVER_SLOT : slotVal;
        boolean isContacts = slot == CONTACTS_SLOT;
        boolean isMe = slot == ME_SLOT;
        boolean isSettings = slot == SETTINGS_SLOT;
        if (!isSlotEnabled(slot)) {
            return;
        }
        int childCount = list.getChildCount();
        if (childCount <= 0) {
            return;
        }

        float density = list.getResources().getDisplayMetrics().density;
        if (density <= 0f) {
            density = 1f;
        }
        boolean dark = SettingsTheme.isDark(list.getContext());
        boolean wallpaper = WallpaperUnderlay.find(list) != null;

        if (isSettings) {
            int rowInsetH = Math.round(CARD_MARGIN_H_DP * density);
            if (isSettingsColumn(list)) {
                styleSettingsColumn(list, density, dark, wallpaper, rowInsetH);
            } else if (list instanceof ListView) {
                styleSettingsListView((ListView) list, density, dark, wallpaper, rowInsetH);
            } else {
                styleSettingsRecyclerChildren(list, density, dark, wallpaper, rowInsetH);
            }
            return;
        }

        if (isContacts || !(list instanceof ListView)) {
            int rowInsetH = Math.round(CARD_MARGIN_H_DP * density);
            styleContactsChildren(list, density, dark, wallpaper, rowInsetH);
            return;
        }

        ListView lv = (ListView) list;
        int rowInsetH = isMe ? Math.round(CARD_MARGIN_H_DP * density) : 0;
        ListAdapter adapter = lv.getAdapter();
        int firstPos = Math.max(0, lv.getFirstVisiblePosition());

        ListMeta meta = LIST_META.get(lv);
        int adapterCount = adapter == null ? 0 : Math.max(0, adapter.getCount());
        if (meta == null) {
            meta = new ListMeta(adapterCount);
            LIST_META.put(lv, meta);
        } else if (meta.kind.length != adapterCount) {
            meta.reset(adapterCount);
        }

        int[] visibleKinds = meta.visibleKinds(childCount);
        for (int i = 0; i < childCount; i++) {
            View child = lv.getChildAt(i);
            int pos = firstPos + i;
            int kind = classifyVisibleChild(child, adapter, pos, density, isMe);
            visibleKinds[i] = kind;
            if (pos >= 0 && pos < meta.kind.length) {
                meta.kind[pos] = (byte) kind;
            }
        }

        for (int i = 0; i < childCount; i++) {
            View child = lv.getChildAt(i);
            if (child == null) {
                continue;
            }
            int kind = visibleKinds[i];
            if (kind == KIND_EMPTY) {
                continue;
            }
            if (kind == KIND_HEADER) {
                if (isMe) styleProfileHeader(lv, child, density, dark, wallpaper);
                else restoreChildBindings(child);
                continue;
            }
            if (kind == KIND_SPACER) {
                styleSpacer(child, density);
                continue;
            }
            int pos = firstPos + i;
            boolean hasPrev = hasNeighborItem(meta, adapter, visibleKinds, firstPos, pos, -1, isMe);
            boolean hasNext = hasNeighborItem(meta, adapter, visibleKinds, firstPos, pos, 1, isMe);
            int posType;
            if (!hasPrev && !hasNext) {
                posType = POS_SOLO;
            } else if (!hasPrev) {
                posType = POS_TOP;
            } else if (hasNext) {
                posType = POS_MIDDLE;
            } else {
                posType = POS_BOTTOM;
            }
            styleItemRow(child, posType, density, dark, wallpaper, rowInsetH, DIVIDER_START_DP);
        }
    }

    private static void styleSettingsListView(ListView lv, float density, boolean dark, boolean wallpaper, int rowInsetH) {
        int childCount = lv.getChildCount();
        ListAdapter adapter = lv.getAdapter();
        int firstPos = Math.max(0, lv.getFirstVisiblePosition());

        ListMeta meta = LIST_META.get(lv);
        int adapterCount = adapter == null ? 0 : Math.max(0, adapter.getCount());
        if (meta == null) {
            meta = new ListMeta(adapterCount);
            LIST_META.put(lv, meta);
        } else if (meta.kind.length != adapterCount) {
            meta.reset(adapterCount);
        }

        int[] visibleKinds = meta.visibleKinds(childCount);
        for (int i = 0; i < childCount; i++) {
            View child = lv.getChildAt(i);
            int pos = firstPos + i;
            int kind = classifySettingsListChild(child, adapter, pos, density, dark);
            visibleKinds[i] = kind;
            if (pos >= 0 && pos < meta.kind.length) {
                meta.kind[pos] = (byte) kind;
            }
        }

        for (int i = 0; i < childCount; i++) {
            View child = lv.getChildAt(i);
            if (child == null) {
                continue;
            }
            int kind = visibleKinds[i];
            if (kind == KIND_EMPTY) {
                continue;
            }
            if (kind == KIND_HEADER) {
                restoreChildBindings(child);
                continue;
            }
            if (kind == KIND_SPACER) {
                styleSpacer(child, density);
                continue;
            }
            if (kind == KIND_SECTION_HEADER) {
                styleSectionHeader(child, density, rowInsetH);
                continue;
            }
            if (kind == KIND_FOOTER) {
                styleFooterContainer(child);
                continue;
            }
            if (kind == KIND_SEARCH && !wallpaper && child.findViewById(SETTINGS_SEARCH_ID) == null) {
                restoreChildBindings(child);
                continue;
            }
            if (kind == KIND_SEARCH && child.findViewById(SETTINGS_SEARCH_ID) != null) {
                styleSettingsSearchHeader(child, density, dark, wallpaper, rowInsetH);
                continue;
            }
            if (kind == KIND_SEARCH || kind == KIND_MEDIA_FOOTER || kind == KIND_HERO) {
                SavedContainerState container = ensureSavedContainer(child);
                clearBackgroundToTransparent(child);
                if (kind == KIND_SEARCH) {
                    View search = child.findViewById(CONTACT_SEARCH_ID);
                    if (search != null && search != child) {
                        container.addSubView(search);
                        styleItemRow(search, POS_SOLO, density, dark, wallpaper, 0, SETTINGS_DIVIDER_START_DP);
                    }
                }
                continue;
            }
            if (kind == KIND_PROFILE) {
                styleProfileHeader(lv, child, density, dark, wallpaper);
                continue;
            }
            int pos = firstPos + i;
            boolean hasPrev = hasSettingsNeighborItem(meta, adapter, visibleKinds, firstPos, pos, -1);
            boolean hasNext = hasSettingsNeighborItem(meta, adapter, visibleKinds, firstPos, pos, 1);
            int posType = resolvePosType(hasPrev, hasNext);
            int divStartDp = settingsRowDividerStartDp(child, density);
            styleItemRow(child, posType, density, dark, wallpaper, rowInsetH, divStartDp);
        }
    }

    private static void styleSettingsColumn(ViewGroup list, float density, boolean dark, boolean wallpaper, int inset) {
        // Both parent-padding and row-margin layouts use the same outer card edges.
        if (list.getPaddingLeft() != inset || list.getPaddingRight() != inset) {
            list.setPadding(inset, list.getPaddingTop(), inset, list.getPaddingBottom());
        }
        int count = list.getChildCount(), gap = Math.round(4f * density);
        for (int i = 0; i < count; i++) {
            View child = list.getChildAt(i);
            if (!settingsColumnEntry(child, density)) {
                if (child.getVisibility() == View.VISIBLE && viewHeight(child) <= Math.round(2f * density)
                        && !inspectRowContent(child)[0]) styleFooterContainer(child);
                continue;
            }
            // Static permission pages use 16dp or 32dp margins; align their card edges with
            // the shared 12dp layout while keeping title/description geometry untouched.
            boolean placed = normalizeStaticRow(child, list, inset, density);
            int ownInset = placed ? 0 : Math.max(0, inset - list.getPaddingLeft()
                    - Math.min(child.getLeft(), list.getWidth() - child.getLeft() - child.getWidth()));
            if (isMultiRowSettingsGroup(child, density)) {
                styleSettingsColumnGroup((ViewGroup) child, density, dark, wallpaper, ownInset);
                continue;
            }
            View previous = settingsColumnNeighbor(list, i, -1, density);
            View next = settingsColumnNeighbor(list, i, 1, density);
            boolean before = previous != null && !isMultiRowSettingsGroup(previous, density)
                    && child.getTop() - previous.getBottom() < gap;
            boolean after = next != null && !isMultiRowSettingsGroup(next, density)
                    && next.getTop() - child.getBottom() < gap;
            styleItemRow(child, resolvePosType(before, after), density, dark, wallpaper,
                    ownInset, settingsRowDividerStartDp(child, density), true);
        }
    }

    private static void styleSettingsColumnGroup(ViewGroup group, float density, boolean dark, boolean wallpaper, int inset) {
        SavedContainerState saved = ensureSavedContainer(group);
        // Native separator Views keep their physical height. A continuous group fill prevents
        // those slots showing the page canvas as full-width seams between our inset dividers.
        int fillColor = wallpaper ? Color.TRANSPARENT : dark ? 0xFF1D1E22 : Color.WHITE;
        float fillRadius = CARD_RADIUS_DP * density;
        if (saved.groupFill == null) saved.groupFill = new GradientDrawable();
        if (saved.groupColor != fillColor || saved.groupRadius != fillRadius) {
            saved.groupFill.setColor(fillColor); saved.groupFill.setCornerRadius(fillRadius);
            saved.groupColor = fillColor; saved.groupRadius = fillRadius;
        }
        List<View> rows = new ArrayList<>();
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            saved.addSubView(child);
            if (settingsColumnEntry(child, density)) rows.add(child);
            else if (viewHeight(child) <= Math.round(2f * density) && !inspectRowContent(child)[0]) {
                // Native hairlines retain their height; expanding one would separate the card's rows.
                styleFooterContainer(child);
            } else if (child instanceof TextView) {
                styleFooterContainer(child);
            }
        }
        int fillTop = rows.isEmpty() ? 0 : rows.get(0).getTop();
        int fillBottom = rows.isEmpty() ? 0 : Math.max(0, group.getHeight()-rows.get(rows.size()-1).getBottom());
        if (saved.groupBackdrop == null || saved.groupTop != fillTop || saved.groupBottom != fillBottom) {
            saved.groupBackdrop = fillTop == 0 && fillBottom == 0 ? saved.groupFill
                    : new InsetDrawable(saved.groupFill,0,fillTop,0,fillBottom);
            saved.groupTop=fillTop;saved.groupBottom=fillBottom;
        }
        if (group.getBackground() != saved.groupBackdrop) setBackgroundKeepingPadding(group,saved.groupBackdrop);
        for (int i = 0; i < rows.size(); i++) {
            View row = rows.get(i);
            styleItemRow(row, resolvePosType(i > 0, i + 1 < rows.size()), density, dark, wallpaper,
                    inset, settingsRowDividerStartDp(row, density), true);
        }
    }

    private static View settingsColumnNeighbor(ViewGroup list, int index, int direction, float density) {
        for (int i = index + direction; i >= 0 && i < list.getChildCount(); i += direction) {
            View child = list.getChildAt(i);
            if (child.getVisibility() == View.GONE) continue;
            if (settingsColumnEntry(child, density)) return child;
            // Thin native separators are part of the same group; headings and footers end it.
            if (viewHeight(child) > Math.round(2f * density)) return null;
        }
        return null;
    }

    private static boolean normalizeStaticRow(View row, ViewGroup list, int inset, float density) {
        if (!(row.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return false;
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) row.getLayoutParams();
        if (params.width != ViewGroup.LayoutParams.MATCH_PARENT) return false;
        StaticRowLayout saved = STATIC_LAYOUTS.get(row);
        if (saved == null) { saved = new StaticRowLayout(params); STATIC_LAYOUTS.put(row, saved); }
        int side = Math.max(0, inset - list.getPaddingLeft());
        int right = Math.max(0, inset - list.getPaddingRight());
        int top = saved.top > 0 && saved.top <= Math.round(32f * density)
                ? Math.round(CARD_GROUP_GAP_DP * density) : saved.top;
        boolean changed = params.leftMargin != side || params.rightMargin != right || params.topMargin != top;
        params.leftMargin = side; params.rightMargin = right; params.topMargin = top;
        if (saved.relative) {
            changed |= params.getMarginStart() != side || params.getMarginEnd() != right;
            params.setMarginStart(side); params.setMarginEnd(right);
        }
        if (changed) row.setLayoutParams(params);
        return true;
    }

    private static final class StaticRowLayout {
        final int left, right, top, start, end;
        final boolean relative;
        StaticRowLayout(ViewGroup.MarginLayoutParams params) {
            left = params.leftMargin; right = params.rightMargin; top = params.topMargin;
            relative = params.isMarginRelative(); start = params.getMarginStart(); end = params.getMarginEnd();
        }
        void restore(View view) {
            if (!(view.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) return;
            ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
            params.leftMargin = left; params.rightMargin = right; params.topMargin = top;
            if (relative) { params.setMarginStart(start); params.setMarginEnd(end); }
            view.setLayoutParams(params);
        }
    }

    private static int resolvePosType(boolean hasPrev, boolean hasNext) {
        if (!hasPrev && !hasNext) {
            return POS_SOLO;
        }
        if (!hasPrev) {
            return POS_TOP;
        }
        return hasNext ? POS_MIDDLE : POS_BOTTOM;
    }

    private static boolean hasSettingsNeighborItem(ListMeta meta, ListAdapter adapter,
                                                   int[] visibleKinds, int firstPos,
                                                   int startPos, int dir) {
        for (int step = 1; step <= 8; step++) {
            int probe = startPos + dir * step;
            int kind = classifySettingsPosition(meta, adapter, visibleKinds, firstPos, probe);
            if (kind == KIND_EMPTY) {
                continue;
            }
            return kind == KIND_ITEM;
        }
        return false;
    }

    private static int classifySettingsPosition(ListMeta meta, ListAdapter adapter,
                                                int[] visibleKinds, int firstPos, int pos) {
        int visIdx = pos - firstPos;
        if (visIdx >= 0 && visIdx < visibleKinds.length) {
            return visibleKinds[visIdx];
        }
        if (adapter == null || pos < 0 || pos >= adapter.getCount()) {
            return KIND_SPACER;
        }
        int special = settingsPreferenceKind(adapter, pos);
        if (special != KIND_UNKNOWN) return special;
        if (meta != null && pos < meta.kind.length && meta.kind[pos] != KIND_UNKNOWN) {
            return meta.kind[pos];
        }
        if (isCategoryAdapterItem(adapter, pos)) {
            return KIND_SPACER;
        }
        try {
            Object item = adapter.getItem(pos);
            if (item != null) {
                String cls = item.getClass().getName();
                if (cls.contains("CheckBox") || cls.contains("Switch")) {
                    return KIND_ITEM;
                }
            }
            if (!adapter.isEnabled(pos)) {
                return KIND_SPACER;
            }
        } catch (Throwable ignored) {
        }
        return KIND_ITEM;
    }

    private static int classifySettingsListChild(View child, ListAdapter adapter, int pos,
                                                 float density, boolean dark) {
        if (child == null || child.getVisibility() == View.GONE) {
            return KIND_EMPTY;
        }
        if (isContactHeader(child)) return KIND_PROFILE;
        if (child.findViewById(SETTINGS_SEARCH_ID) != null) return KIND_SEARCH;
        int special = settingsPreferenceKind(adapter, pos);
        if (special != KIND_UNKNOWN) return special;
        if (containsEditText(child)) {
            return KIND_HEADER;
        }
        boolean[] flags = inspectRowContent(child);
        boolean hasText = flags[0];
        boolean hasIcon = flags[1];
        boolean hasControl = hasInteractiveControl(child);
        int h = viewHeight(child);
        ViewGroup.LayoutParams lp = child.getLayoutParams();
        int lpH = lp == null ? ViewGroup.LayoutParams.WRAP_CONTENT : lp.height;
        int twoDp = Math.max(2, Math.round(2f * density));
        if (!hasText && !hasIcon && !hasControl) {
            return (h <= twoDp || (lpH >= 0 && lpH <= twoDp)) ? KIND_EMPTY : KIND_SPACER;
        }
        boolean clickable = hasClickableTarget(child);
        if (pos == 0 && h >= Math.round(120f * density) && !hasControl) {
            String firstText = firstVisibleText(child);
            boolean enabled = true;
            if (adapter != null) {
                try {
                    enabled = adapter.isEnabled(pos);
                } catch (Throwable ignored) {
                }
            }
            if (firstText.contains("Version") || firstText.contains("版本") || (!enabled && !clickable)) {
                return KIND_HEADER;
            }
        }
        if (!hasControl && isSettingsFooterText(child)) {
            return KIND_FOOTER;
        }
        if (adapter != null && isCategoryAdapterItem(adapter, pos)) {
            return hasText ? KIND_SECTION_HEADER : KIND_SPACER;
        }
        if (adapter != null) {
            boolean enabled = true;
            try {
                enabled = adapter.isEnabled(pos);
            } catch (Throwable ignored) {
            }
            if (!enabled && !hasControl && !hasIcon && !clickable) {
                if (!hasText) {
                    return KIND_SPACER;
                }
                if (visibleTextCount(child) <= 1
                        && (h <= Math.round(44f * density) || !hasCardSurfaceBackground(child, dark))) {
                    return KIND_SECTION_HEADER;
                }
            }
        }
        return KIND_ITEM;
    }

    private static int settingsPreferenceKind(ListAdapter adapter, int position) {
        if (adapter == null || position < 0 || position >= adapter.getCount()) return KIND_UNKNOWN;
        try {
            Object item = adapter.getItem(position);
            for (Class<?> type = item == null ? null : item.getClass(); type != null; type = type.getSuperclass()) {
                String name = type.getName();
                if ("com.tencent.mm.plugin.subapp.ui.pluginapp.AddFriendSearchPreference".equals(name)) return KIND_SEARCH;
                if ("com.tencent.mm.plugin.subapp.ui.pluginapp.QRCodeFooterPreference".equals(name)) return KIND_MEDIA_FOOTER;
                if ("com.tencent.mm.plugin.setting.ui.setting.SettingsAboutMMHeaderPreference".equals(name)) return KIND_HERO;
                if ("com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference".equals(name)) return KIND_PROFILE;
            }
        } catch (Throwable ignored) { }
        return KIND_UNKNOWN;
    }

    private static void styleSettingsRecyclerChildren(ViewGroup list, float density, boolean dark, boolean wallpaper, int rowInsetH) {
        int rawCount = list.getChildCount();
        List<View> sorted = new ArrayList<>(rawCount);
        for (int i = 0; i < rawCount; i++) {
            View child = list.getChildAt(i);
            if (child != null && child.getVisibility() != View.GONE) {
                sorted.add(child);
            }
        }
        int n = sorted.size();
        if (n == 0) {
            return;
        }
        View[] children = sorted.toArray(new View[0]);
        Arrays.sort(children, (a, b) -> Integer.compare(a.getTop(), b.getTop()));

        int[] kinds = new int[n];
        boolean[] startsGroup = new boolean[n];
        View[] inlineHeaders = new View[n];
        View[] inlineRows = new View[n];

        for (int i = 0; i < n; i++) {
            View child = children[i];
            if (child.findViewById(SETTINGS_SEARCH_ID) != null) {
                kinds[i] = KIND_SEARCH;
                continue;
            }
            if (child.findViewById(SETTINGS_LEGAL_LINKS_ID) != null) {
                kinds[i] = KIND_FOOTER;
                continue;
            }
            if (containsEditText(child)) {
                kinds[i] = KIND_HEADER;
                continue;
            }
            View[] inlinePair = splitInlineSettingsHeaderItem(child, density);
            if (inlinePair != null) {
                kinds[i] = KIND_INLINE_HEADER_ITEM;
                startsGroup[i] = inlinePair[0].getVisibility() == View.VISIBLE;
                inlineHeaders[i] = inlinePair[0];
                inlineRows[i] = inlinePair[1];
                continue;
            }
            if (isMultiRowSettingsGroup(child, density)) {
                kinds[i] = KIND_MULTI_ROW_GROUP;
                startsGroup[i] = true;
                continue;
            }
            kinds[i] = classifySettingsRecyclerChild(child, density, dark);
        }

        int scrollSlop = Math.round(4f * density);
        int gapThreshold = Math.round(4f * density);
        for (int i = 0; i < n; i++) {
            View child = children[i];
            int kind = kinds[i];
            if (kind == KIND_EMPTY) {
                continue;
            }
            if (kind == KIND_HEADER) {
                restoreChildBindings(child);
                continue;
            }
            if (kind == KIND_SPACER) {
                styleSpacer(child, density);
                continue;
            }
            if (kind == KIND_SECTION_HEADER) {
                styleSectionHeader(child, density, rowInsetH);
                continue;
            }
            if (kind == KIND_FOOTER) {
                styleFooterContainer(child);
                continue;
            }
            if (kind == KIND_SEARCH) {
                styleSettingsSearchHeader(child, density, dark, wallpaper, rowInsetH);
                continue;
            }
            if (kind == KIND_MULTI_ROW_GROUP) {
                styleMultiRowGroup(child, density, dark, wallpaper, rowInsetH, true);
                continue;
            }

            boolean hasPrev = hasVisibleSettingsPrev(children, kinds, startsGroup, i, list, scrollSlop, gapThreshold);
            boolean hasNext = hasVisibleSettingsNext(children, kinds, startsGroup, i, list, scrollSlop, gapThreshold);
            int posType = resolvePosType(hasPrev, hasNext);

            if (kind == KIND_INLINE_HEADER_ITEM) {
                int divStartDp = settingsRowDividerStartDp(inlineRows[i], density);
                styleInlineHeaderItem(child, inlineHeaders[i], inlineRows[i],
                        posType, density, dark, wallpaper, rowInsetH, divStartDp);
            } else {
                int divStartDp = settingsRowDividerStartDp(child, density);
                styleItemRow(child, posType, density, dark, wallpaper, rowInsetH, divStartDp);
            }
        }
    }

    private static boolean hasVisibleSettingsPrev(View[] children, int[] kinds, boolean[] startsGroup,
                                                  int index, ViewGroup list, int slop, int gapThreshold) {
        if (startsGroup[index]) {
            return false;
        }
        View cur = children[index];
        for (int p = index - 1; p >= 0; p--) {
            if (kinds[p] == KIND_EMPTY) {
                continue;
            }
            if (kinds[p] != KIND_ITEM && kinds[p] != KIND_INLINE_HEADER_ITEM) {
                return false;
            }
            View prev = children[p];
            if (prev.getBottom() > 0 && cur.getTop() - prev.getBottom() >= gapThreshold) {
                return false;
            }
            return true;
        }
        return cur.getTop() < list.getPaddingTop() - slop;
    }

    private static boolean hasVisibleSettingsNext(View[] children, int[] kinds, boolean[] startsGroup,
                                                  int index, ViewGroup list, int slop, int gapThreshold) {
        View cur = children[index];
        for (int q = index + 1; q < children.length; q++) {
            if (kinds[q] == KIND_EMPTY) {
                continue;
            }
            if (startsGroup[q] || (kinds[q] != KIND_ITEM && kinds[q] != KIND_INLINE_HEADER_ITEM)) {
                return false;
            }
            View next = children[q];
            if (cur.getBottom() > 0 && next.getTop() - cur.getBottom() >= gapThreshold) {
                return false;
            }
            return true;
        }
        return cur.getBottom() > list.getHeight() - list.getPaddingBottom() + slop;
    }

    private static View[] splitInlineSettingsHeaderItem(View child, float density) {
        if (!(child instanceof ViewGroup)) {
            return null;
        }
        if (child instanceof LinearLayout && ((LinearLayout) child).getOrientation() == LinearLayout.HORIZONTAL) {
            return null;
        }
        ViewGroup group = (ViewGroup) child;
        View section = group.findViewById(SETTINGS_SECTION_ID);
        View clickRow = group.findViewById(SETTINGS_ROW_ID);
        if (section instanceof TextView && section.getParent() == group
                && clickRow instanceof ViewGroup && clickRow.getParent() == group && clickRow.isClickable()) {
            // The same host layout is recycled with a visible or GONE section label.
            // In both cases the inner row, not the RecyclerView wrapper, receives touch state.
            return new View[]{section, clickRow};
        }
        int count = group.getChildCount();
        List<View> visible = new ArrayList<>(4);
        for (int i = 0; i < count; i++) {
            View c = group.getChildAt(i);
            if (c != null && c.getVisibility() != View.GONE) {
                visible.add(c);
            }
        }
        if (visible.size() < 2) {
            return null;
        }
        View first = visible.get(0);
        if (first instanceof ImageView || hasClickableTarget(first) || hasInteractiveControl(first)) {
            return null;
        }
        int maxHeaderH = Math.round(42f * density);
        int headerH = viewHeight(first);
        if (headerH <= 0 || headerH > maxHeaderH) {
            return null;
        }
        boolean[] headerFlags = inspectNodeTextAndIcon(first, true);
        if (!headerFlags[0] || headerFlags[1]) {
            return null;
        }

        int minContentH = Math.round(38f * density);
        for (int i = 1; i < visible.size(); i++) {
            View candidate = visible.get(i);
            if (!(candidate instanceof ViewGroup)) {
                continue;
            }
            int contentH = viewHeight(candidate);
            if (contentH > 0 && contentH < minContentH) {
                continue;
            }
            boolean[] contentFlags = inspectRowContent(candidate);
            if (contentFlags[0] || hasInteractiveControl(candidate)) {
                return new View[]{first, candidate};
            }
        }
        return null;
    }

    private static boolean isMultiRowSettingsGroup(View child, float density) {
        if (!(child instanceof LinearLayout)) {
            return false;
        }
        LinearLayout ll = (LinearLayout) child;
        if (ll.getOrientation() != LinearLayout.VERTICAL) {
            return false;
        }
        int minRowH = Math.round(36f * density);
        int entryRows = 0;
        int count = ll.getChildCount();
        for (int i = 0; i < count; i++) {
            View sub = ll.getChildAt(i);
            if (sub == null || sub.getVisibility() == View.GONE || !(sub instanceof ViewGroup)) {
                continue;
            }
            int h = viewHeight(sub);
            if (h > 0 && h < minRowH) {
                continue;
            }
            boolean[] flags = inspectRowContent(sub);
            if (flags[0] || hasInteractiveControl(sub)) {
                entryRows++;
            }
        }
        return entryRows >= 2;
    }

    private static int classifySettingsRecyclerChild(View child, float density, boolean dark) {
        boolean[] flags = inspectNodeTextAndIcon(child, false);
        boolean hasText = flags[0];
        boolean hasIcon = flags[1];
        boolean hasControl = hasInteractiveControl(child);
        int h = viewHeight(child);
        ViewGroup.LayoutParams lp = child.getLayoutParams();
        int lpH = lp == null ? ViewGroup.LayoutParams.WRAP_CONTENT : lp.height;
        int twoDp = Math.max(2, Math.round(2f * density));
        if (!hasText && !hasIcon && !hasControl) {
            return (h <= twoDp || (lpH >= 0 && lpH <= twoDp)) ? KIND_EMPTY : KIND_SPACER;
        }
        boolean clickable = hasClickableTarget(child);
        if (!hasControl && !clickable && isSettingsFooterText(child)) {
            return KIND_FOOTER;
        }
        if (!hasControl && !hasIcon && !clickable && hasText && visibleTextCount(child) <= 1) {
            if ((h > 0 && h <= Math.round(44f * density)) || !hasCardSurfaceBackground(child, dark)) {
                return KIND_SECTION_HEADER;
            }
        }
        return KIND_ITEM;
    }

    private static int settingsRowDividerStartDp(View row, float density) {
        return hasLeadingIcon(row, density) ? DIVIDER_START_DP : SETTINGS_DIVIDER_START_DP;
    }

    private static boolean containsEditText(View root) {
        if (root == null) {
            return false;
        }
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 64; visited++) {
            View node = queue.removeFirst();
            if (node == null || node.getVisibility() == View.GONE) {
                continue;
            }
            if (node instanceof EditText || node.getClass().getName().contains("EditText")) {
                return true;
            }
            if (node instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) node;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                }
            }
        }
        return false;
    }

    private static boolean isInteractiveControlNode(View node) {
        if (node == null) {
            return false;
        }
        if (node instanceof CompoundButton) {
            return true;
        }
        String name = node.getClass().getSimpleName();
        return name.contains("Switch")
                || name.contains("CheckBox")
                || name.contains("Radio")
                || name.contains("MMSwitchBtn");
    }

    private static boolean hasInteractiveControl(View root) {
        if (root == null) {
            return false;
        }
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 48; visited++) {
            View node = queue.removeFirst();
            if (node == null || node.getVisibility() == View.GONE) {
                continue;
            }
            if (isInteractiveControlNode(node)) {
                return true;
            }
            if (node instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) node;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                }
            }
        }
        return false;
    }

    private static boolean hasClickableTarget(View root) {
        if (root == null) {
            return false;
        }
        if (root.isClickable()) {
            return true;
        }
        int rootW = root.getWidth();
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 32; visited++) {
            View node = queue.removeFirst();
            if (node == null || node.getVisibility() == View.GONE) {
                continue;
            }
            if (node != root && node.isClickable()) {
                int w = node.getWidth();
                if (rootW <= 0 || w <= 0 || w >= rootW * 0.5f) {
                    return true;
                }
            }
            if (node instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) node;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                }
            }
        }
        return false;
    }

    private static int visibleTextCount(View root) {
        if (root == null) {
            return 0;
        }
        int count = 0;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 48; visited++) {
            View node = queue.removeFirst();
            if (node == null || node.getVisibility() == View.GONE) {
                continue;
            }
            if (node instanceof TextView && node.getVisibility() == View.VISIBLE) {
                CharSequence cs = ((TextView) node).getText();
                if (cs != null && cs.toString().trim().length() > 0) {
                    count++;
                }
            } else if (node instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) node;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                }
            }
        }
        return count;
    }

    private static boolean hasLeadingIcon(View row, float density) {
        if (row == null) {
            return false;
        }
        int rowW = row.getWidth();
        int minIcon = Math.round(14f * density);
        int maxIcon = Math.round(64f * density);
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(row);
        for (int visited = 0; !queue.isEmpty() && visited < 48; visited++) {
            View node = queue.removeFirst();
            if (node == null || node.getVisibility() == View.GONE) {
                continue;
            }
            if (node != row && node instanceof ImageView && node.getVisibility() == View.VISIBLE) {
                ImageView iv = (ImageView) node;
                int w = iv.getWidth();
                int h = iv.getHeight();
                if (w <= 0 && iv.getLayoutParams() != null && iv.getLayoutParams().width > 0) {
                    w = iv.getLayoutParams().width;
                }
                if (h <= 0 && iv.getLayoutParams() != null && iv.getLayoutParams().height > 0) {
                    h = iv.getLayoutParams().height;
                }
                boolean hasContent = iv.getDrawable() != null || (w > 0 && h > 0);
                boolean sized = w > 0 && h > 0 ? (w >= minIcon && w <= maxIcon && h >= minIcon && h <= maxIcon) : false;
                if (hasContent && sized) {
                    int relLeft = relativeLeftToAncestor(iv, row);
                    if (rowW <= 0 || relLeft < rowW * 0.35f) {
                        return true;
                    }
                }
            } else if (node instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) node;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                }
            }
        }
        return false;
    }

    private static int relativeLeftToAncestor(View node, View ancestor) {
        int left = 0;
        View cur = node;
        for (int depth = 0; cur != null && cur != ancestor && depth < 12; depth++) {
            left += cur.getLeft();
            ViewParent p = cur.getParent();
            cur = p instanceof View ? (View) p : null;
        }
        return left;
    }

    private static boolean hasCardSurfaceBackground(View view, boolean dark) {
        if (view == null) {
            return false;
        }
        Drawable bg = view.getBackground();
        if (isCardSurfaceDrawable(bg, dark)) {
            return true;
        }
        if ((bg == null || isTransparentColorDrawable(bg)) && view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            int rowW = view.getWidth();
            for (int i = 0; i < group.getChildCount(); i++) {
                View child = group.getChildAt(i);
                if (child instanceof ViewGroup && child.getVisibility() != View.GONE) {
                    int w = child.getWidth();
                    if (rowW <= 0 || w <= 0 || w >= rowW * 0.65f) {
                        if (isCardSurfaceDrawable(child.getBackground(), dark)) {
                            return true;
                        }
                        break;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isTransparentColorDrawable(Drawable bg) {
        return bg instanceof ColorDrawable && ((((ColorDrawable) bg).getColor() >>> 24) & 0xFF) < 16;
    }

    private static boolean isCardSurfaceDrawable(Drawable bg, boolean dark) {
        if (bg == null) {
            return false;
        }
        if (bg instanceof ColorDrawable) {
            int c = ((ColorDrawable) bg).getColor();
            int a = (c >>> 24) & 0xFF;
            if (a < 128) {
                return false;
            }
            int r = (c >>> 16) & 0xFF;
            int g = (c >>> 8) & 0xFF;
            int b = c & 0xFF;
            return dark
                    ? (r >= 24 && r <= 52 && g >= 24 && g <= 52 && b >= 24 && b <= 56)
                    : (r >= 248 && g >= 248 && b >= 248);
        }
        return true;
    }

    private static boolean isSettingsFooterText(View root) {
        if (root == null) {
            return false;
        }
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 32; visited++) {
            View node = queue.removeFirst();
            if (node == null || node.getVisibility() == View.GONE) {
                continue;
            }
            if (node instanceof TextView && node.getVisibility() == View.VISIBLE) {
                CharSequence cs = ((TextView) node).getText();
                if (cs != null) {
                    String s = cs.toString();
                    if (s.contains("版权所有") || s.contains("Copyright")
                            || s.contains("许可及服务协议") || s.contains("隐私保护指引")) {
                        return true;
                    }
                }
            } else if (node instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) node;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                }
            }
        }
        return false;
    }

    private static void restoreChildBindings(View child) {
        ProfileHeaderState profile = PROFILE_HEADERS.remove(child);
        if (profile != null) profile.restore(child);
        StaticRowLayout layout = STATIC_LAYOUTS.remove(child);
        if (layout != null) layout.restore(child);
        SavedRowState prevRow = SAVED_ROWS.remove(child);
        if (prevRow != null) {
            prevRow.restore(child);
        }
        SavedSpacerState prevSpacer = SAVED_SPACERS.remove(child);
        if (prevSpacer != null) {
            prevSpacer.restore(child);
        }
        SavedContainerState prevContainer = SAVED_CONTAINERS.remove(child);
        if (prevContainer != null) {
            prevContainer.restore(child);
            for (int j = 0; j < prevContainer.subViews.size(); j++) {
                View sub = prevContainer.subViews.get(j);
                if (sub != null) {
                    restoreChildBindings(sub);
                }
            }
        }
    }

    private static void styleContactsChildren(ViewGroup list, float density, boolean dark,
                                              boolean wallpaper, int rowInsetH) {
        int rawCount = list.getChildCount();
        List<View> sorted = new ArrayList<>(rawCount);
        for (int i = 0; i < rawCount; i++) {
            View child = list.getChildAt(i);
            if (child != null && child.getVisibility() != View.GONE) {
                sorted.add(child);
            }
        }
        int n = sorted.size();
        if (n == 0) {
            return;
        }
        View[] children = sorted.toArray(new View[0]);
        Arrays.sort(children, (a, b) -> Integer.compare(a.getTop(), b.getTop()));

        int[] kinds = new int[n];
        boolean[] startsGroup = new boolean[n];
        View[] inlineHeaders = new View[n];
        View[] inlineRows = new View[n];

        for (int i = 0; i < n; i++) {
            View child = children[i];
            if (isMultiRowContactGroup(child, density)) {
                kinds[i] = KIND_MULTI_ROW_GROUP;
                startsGroup[i] = true;
                continue;
            }
            View[] inlinePair = splitInlineHeaderItem(child, density);
            if (inlinePair != null) {
                kinds[i] = KIND_INLINE_HEADER_ITEM;
                startsGroup[i] = true;
                inlineHeaders[i] = inlinePair[0];
                inlineRows[i] = inlinePair[1];
                continue;
            }
            kinds[i] = classifyContactsChild(child, density);
        }

        int scrollSlop = Math.round(4f * density);
        for (int i = 0; i < n; i++) {
            View child = children[i];
            int kind = kinds[i];
            if (kind == KIND_EMPTY) {
                continue;
            }
            if (kind == KIND_SPACER) {
                styleSpacer(child, density);
                continue;
            }
            if (kind == KIND_SECTION_HEADER) {
                styleSectionHeader(child, density, rowInsetH);
                continue;
            }
            if (kind == KIND_FOOTER) {
                styleFooterContainer(child);
                continue;
            }
            if (kind == KIND_MULTI_ROW_GROUP) {
                styleMultiRowGroup(child, density, dark, wallpaper, rowInsetH, false);
                continue;
            }

            boolean hasPrev = hasVisibleContactPrev(children, kinds, startsGroup, i, list, scrollSlop);
            boolean hasNext = hasVisibleContactNext(children, kinds, startsGroup, i, list, scrollSlop);
            int posType = resolvePosType(hasPrev, hasNext);

            if (kind == KIND_INLINE_HEADER_ITEM) {
                styleInlineHeaderItem(child, inlineHeaders[i], inlineRows[i],
                        posType, density, dark, wallpaper, rowInsetH, CONTACTS_DIVIDER_START_DP);
            } else {
                styleItemRow(child, posType, density, dark, wallpaper, rowInsetH, CONTACTS_DIVIDER_START_DP);
            }
        }
    }

    private static boolean hasVisibleContactPrev(View[] children, int[] kinds, boolean[] startsGroup,
                                                 int index, ViewGroup list, int slop) {
        if (startsGroup[index]) {
            return false;
        }
        for (int p = index - 1; p >= 0; p--) {
            if (kinds[p] == KIND_EMPTY) {
                continue;
            }
            return kinds[p] == KIND_ITEM || kinds[p] == KIND_INLINE_HEADER_ITEM;
        }
        return children[index].getTop() < list.getPaddingTop() - slop;
    }

    private static boolean hasVisibleContactNext(View[] children, int[] kinds, boolean[] startsGroup,
                                                 int index, ViewGroup list, int slop) {
        for (int q = index + 1; q < children.length; q++) {
            if (kinds[q] == KIND_EMPTY) {
                continue;
            }
            if (startsGroup[q]) {
                return false;
            }
            return kinds[q] == KIND_ITEM || kinds[q] == KIND_INLINE_HEADER_ITEM;
        }
        return children[index].getBottom() > list.getHeight() - list.getPaddingBottom() + slop;
    }

    private static View[] splitInlineHeaderItem(View child, float density) {
        if (!(child instanceof ViewGroup)) {
            return null;
        }
        if (child instanceof LinearLayout && ((LinearLayout) child).getOrientation() == LinearLayout.HORIZONTAL) {
            return null;
        }
        ViewGroup group = (ViewGroup) child;
        int count = group.getChildCount();
        List<View> visible = new ArrayList<>(4);
        for (int i = 0; i < count; i++) {
            View c = group.getChildAt(i);
            if (c != null && c.getVisibility() != View.GONE) {
                visible.add(c);
            }
        }
        if (visible.size() < 2) {
            return null;
        }
        View first = visible.get(0);
        if (first instanceof ImageView) {
            return null;
        }
        int maxHeaderH = Math.round(42f * density);
        int headerH = viewHeight(first);
        if (headerH <= 0 || headerH > maxHeaderH) {
            return null;
        }
        boolean[] headerFlags = inspectNodeTextAndIcon(first, true);
        if (!headerFlags[0] || headerFlags[1]) {
            return null;
        }

        int minContentH = Math.round(38f * density);
        for (int i = 1; i < visible.size(); i++) {
            View candidate = visible.get(i);
            if (!(candidate instanceof ViewGroup)) {
                continue;
            }
            int contentH = viewHeight(candidate);
            if (contentH > 0 && contentH < minContentH) {
                continue;
            }
            boolean[] contentFlags = inspectRowContent(candidate);
            if (contentFlags[0] || contentFlags[1]) {
                return new View[]{first, candidate};
            }
        }
        return null;
    }

    private static boolean isMultiRowContactGroup(View child, float density) {
        if (!(child instanceof ViewGroup ll)) return false;
        if (child instanceof LinearLayout linear && linear.getOrientation() != LinearLayout.VERTICAL) return false;
        int minRowH = Math.round(36f * density);
        int entryRows = 0;
        int lastBottom = -1;
        int count = ll.getChildCount();
        for (int i = 0; i < count; i++) {
            View sub = ll.getChildAt(i);
            if (sub == null || sub.getVisibility() == View.GONE) {
                continue;
            }
            int h = viewHeight(sub);
            if (h > 0 && h < minRowH) {
                continue;
            }
            boolean[] flags = inspectRowContent(sub);
            if (flags[0] && flags[1] && sub instanceof ViewGroup) {
                if (!(child instanceof LinearLayout) && sub.getTop() < lastBottom) return false;
                lastBottom = sub.getTop() + h;
                entryRows++;
            }
        }
        return entryRows >= 2;
    }

    private static int classifyContactsChild(View child, float density) {
        boolean[] flags = inspectNodeTextAndIcon(child, false);
        boolean hasText = flags[0];
        boolean hasIcon = flags[1];
        int h = child.getHeight() > 0 ? child.getHeight() : child.getMeasuredHeight();
        ViewGroup.LayoutParams lp = child.getLayoutParams();
        int lpH = lp == null ? ViewGroup.LayoutParams.WRAP_CONTENT : lp.height;
        int twoDp = Math.max(2, Math.round(2f * density));
        if (!hasText && !hasIcon) {
            if (h <= twoDp || (lpH >= 0 && lpH <= twoDp)) {
                return KIND_EMPTY;
            }
            return KIND_SPACER;
        }
        if (!hasIcon && hasText) {
            String text = firstVisibleText(child);
            if (isContactFooterText(text)) {
                return KIND_FOOTER;
            }
            int maxHeaderH = Math.round(44f * density);
            if ((h > 0 && h <= maxHeaderH) || text.length() <= 12) {
                return KIND_SECTION_HEADER;
            }
        }
        return KIND_ITEM;
    }

    private static boolean isContactFooterText(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        return text.contains("位联系人")
                || text.contains("个朋友")
                || text.contains("个联系人")
                || text.contains("位朋友")
                || text.equalsIgnoreCase("Contacts")
                || text.toLowerCase().endsWith(" contacts")
                || text.toLowerCase().endsWith(" friends");
    }

    private static String firstVisibleText(View root) {
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 24; visited++) {
            View node = queue.removeFirst();
            if (node == null || node.getVisibility() == View.GONE) {
                continue;
            }
            if (node instanceof TextView && node.getVisibility() == View.VISIBLE) {
                CharSequence cs = ((TextView) node).getText();
                if (cs != null && cs.toString().trim().length() > 0) {
                    return cs.toString().trim();
                }
            }
            if (node instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) node;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                }
            }
        }
        return "";
    }

    private static int viewHeight(View v) {
        int h = v.getHeight() > 0 ? v.getHeight() : v.getMeasuredHeight();
        if (h <= 0 && v.getLayoutParams() != null && v.getLayoutParams().height > 0) {
            h = v.getLayoutParams().height;
        }
        return h;
    }

    private static SavedContainerState ensureSavedContainer(View view) {
        SavedRowState prevRow = SAVED_ROWS.remove(view);
        if (prevRow != null) {
            prevRow.restore(view);
        }
        SavedSpacerState prevSpacer = SAVED_SPACERS.remove(view);
        if (prevSpacer != null) {
            prevSpacer.restore(view);
        }
        SavedContainerState saved = SAVED_CONTAINERS.get(view);
        if (saved == null) {
            saved = new SavedContainerState(view);
            SAVED_CONTAINERS.put(view, saved);
        }
        return saved;
    }

    private static void styleSectionHeader(View header, float density, int rowInsetH) {
        SavedContainerState saved = ensureSavedContainer(header);
        clearBackgroundToTransparent(header);
        clearDirectOpaqueChildren(header, saved);
        int extraPad = rowInsetH + Math.round(8f * density);
        int wantedL = saved.padL < extraPad ? extraPad : saved.padL;
        int wantedR = saved.padR < extraPad ? extraPad : saved.padR;
        if (header.getPaddingLeft() != wantedL || header.getPaddingRight() != wantedR) {
            header.setPadding(wantedL, saved.padT, wantedR, saved.padB);
        }
    }

    private static void styleFooterContainer(View footer) {
        SavedContainerState saved = ensureSavedContainer(footer);
        clearBackgroundToTransparent(footer);
        clearDirectOpaqueChildren(footer, saved);
    }

    private static void styleSettingsSearchHeader(View header, float density, boolean dark, boolean wallpaper, int inset) {
        View search = header.findViewById(SETTINGS_SEARCH_ID);
        if (!wallpaper && search != null && SAVED_ROWS.containsKey(search)) restoreChildBindings(header);
        if (header == search) {
            if (wallpaper) styleItemRow(search, POS_SOLO, density, dark, true, 0, SETTINGS_DIVIDER_START_DP);
            return;
        }
        SavedContainerState saved = ensureSavedContainer(header);
        if (wallpaper) clearBackgroundToTransparent(header);
        if (!(header instanceof ViewGroup)) return;
        if (wallpaper && search != null) {
            saved.addSubView(search);
            styleItemRow(search, POS_SOLO, density, dark, wallpaper, 0, SETTINGS_DIVIDER_START_DP);
        }
        ViewGroup group = (ViewGroup) header;
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE || child == search
                    || child.findViewById(SETTINGS_SEARCH_ID) != null) continue;
            if (child instanceof ViewGroup && hasClickableTarget(child)) {
                saved.addSubView(child);
                // Other modules may append a settings entry to the search header container.
                styleItemRow(child, POS_SOLO, density, dark, wallpaper, inset, SETTINGS_DIVIDER_START_DP);
            }
        }
    }

    private static void styleInlineHeaderItem(View outer, View headerChild, View rowChild,
                                              int posType, float density, boolean dark,
                                              boolean wallpaper, int rowInsetH, int divStartDp) {
        SavedContainerState outerSaved = ensureSavedContainer(outer);
        clearBackgroundToTransparent(outer);
        outerSaved.addSubView(headerChild);
        outerSaved.addSubView(rowChild);

        if (headerChild.getVisibility() == View.VISIBLE) styleSectionHeader(headerChild, density, rowInsetH);
        if (divStartDp == CONTACTS_DIVIDER_START_DP && isMultiRowContactGroup(rowChild, density)) {
            styleMultiRowGroup(rowChild, density, dark, wallpaper, rowInsetH, false);
        } else styleItemRow(rowChild, posType, density, dark, wallpaper, rowInsetH, divStartDp);
    }

    // The enterprise header is itself a child of the shortcuts column on 8.0.76.
    // Its title and entries share a wrapper, with one native selector per entry.
    private static boolean styleEnterpriseSection(View section, float density, boolean dark,
                                                  boolean wallpaper, int inset) {
        View title = section.findViewById(ENTERPRISE_TITLE_ID);
        if (title == null || !(title.getParent() instanceof ViewGroup wrapper)) return false;
        View entries = wrapper.findViewById(ENTERPRISE_ENTRIES_ID);
        if (!(entries instanceof ViewGroup rows) || rows.getParent() != wrapper
                || rows.findViewById(ENTERPRISE_ITEM_ID) == null) return false;
        if (wrapper != section) {
            ensureSavedContainer(section).addSubView(wrapper);
            clearBackgroundToTransparent(section);
        }
        SavedContainerState state = ensureSavedContainer(wrapper);
        state.addSubView(title);
        state.addSubView(rows);
        clearBackgroundToTransparent(wrapper);
        styleSectionHeader(title, density, inset);
        styleMultiRowGroup(rows, density, dark, wallpaper, inset, false);
        return true;
    }

    private static void styleMultiRowGroup(View container, float density, boolean dark,
                                           boolean wallpaper, int rowInsetH, boolean settingsMode) {
        if (!(container instanceof ViewGroup)) {
            return;
        }
        SavedContainerState outerSaved = ensureSavedContainer(container);
        clearBackgroundToTransparent(container);
        ViewGroup group = (ViewGroup) container;
        int minRowH = Math.round(36f * density);
        int count = group.getChildCount();
        List<View> itemChildren = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            View sub = group.getChildAt(i);
            if (sub == null || sub.getVisibility() == View.GONE) {
                continue;
            }
            outerSaved.addSubView(sub);
            if (!settingsMode && styleEnterpriseSection(sub, density, dark, wallpaper, rowInsetH)) continue;
            int h = viewHeight(sub);
            boolean[] flags = inspectRowContent(sub);
            boolean isItem = settingsMode
                    ? ((flags[0] || hasInteractiveControl(sub)) && sub instanceof ViewGroup)
                    : (sub instanceof ViewGroup && ((flags[0] && flags[1])
                            || (container.getId() == ENTERPRISE_ENTRIES_ID && sub.findViewById(ENTERPRISE_ITEM_ID) != null)));
            if ((h <= 0 || h >= minRowH) && isItem) {
                itemChildren.add(sub);
            } else if (!settingsMode && flags[0] && !flags[1]) {
                styleSectionHeader(sub, density, rowInsetH);
            } else {
                styleSpacer(sub, density);
            }
        }
        int itemCount = itemChildren.size();
        for (int i = 0; i < itemCount; i++) {
            int posType;
            if (itemCount == 1) {
                posType = POS_SOLO;
            } else if (i == 0) {
                posType = POS_TOP;
            } else if (i == itemCount - 1) {
                posType = POS_BOTTOM;
            } else {
                posType = POS_MIDDLE;
            }
            View item = itemChildren.get(i);
            int divStartDp = settingsMode ? settingsRowDividerStartDp(item, density) : CONTACTS_DIVIDER_START_DP;
            styleItemRow(item, posType, density, dark, wallpaper, rowInsetH, divStartDp);
        }
    }

    private static void clearBackgroundToTransparent(View view) {
        Drawable bg = view.getBackground();
        if (!(bg instanceof ColorDrawable) || ((ColorDrawable) bg).getColor() != Color.TRANSPARENT) {
            setBackgroundKeepingPadding(view, new ColorDrawable(Color.TRANSPARENT));
        }
    }

    static void setBackgroundKeepingPadding(View view, Drawable background) {
        int left = view.getPaddingLeft(), top = view.getPaddingTop();
        int right = view.getPaddingRight(), bottom = view.getPaddingBottom();
        view.setBackground(background);
        if (view.getPaddingLeft() != left || view.getPaddingTop() != top
                || view.getPaddingRight() != right || view.getPaddingBottom() != bottom) {
            view.setPadding(left, top, right, bottom);
        }
    }

    private static void clearDirectOpaqueChildren(View root, SavedContainerState saved) {
        if (!(root instanceof ViewGroup)) {
            return;
        }
        ViewGroup group = (ViewGroup) root;
        for (int i = 0; i < group.getChildCount(); i++) {
            View c = group.getChildAt(i);
            if (c instanceof ViewGroup) {
                Drawable bg = c.getBackground();
                if (bg != null && (!(bg instanceof ColorDrawable) || ((ColorDrawable) bg).getColor() != Color.TRANSPARENT)) {
                    if (!saved.hasClearedBg(c)) {
                        saved.clearedBackgrounds.add(new SavedViewBg(c, bg));
                    }
                    setBackgroundKeepingPadding(c, new ColorDrawable(Color.TRANSPARENT));
                }
            }
        }
    }

    private static boolean hasNeighborItem(ListMeta meta, ListAdapter adapter,
                                           int[] visibleKinds, int firstPos,
                                           int startPos, int dir, boolean isMe) {
        for (int step = 1; step <= 8; step++) {
            int probe = startPos + dir * step;
            int kind = classifyPosition(meta, adapter, visibleKinds, firstPos, probe, isMe);
            if (kind == KIND_EMPTY) {
                continue;
            }
            return kind == KIND_ITEM;
        }
        return false;
    }

    private static int classifyPosition(ListMeta meta, ListAdapter adapter,
                                        int[] visibleKinds, int firstPos, int pos, boolean isMe) {
        int visIdx = pos - firstPos;
        if (visIdx >= 0 && visIdx < visibleKinds.length) {
            return visibleKinds[visIdx];
        }
        if (adapter == null || pos < 0 || pos >= adapter.getCount()) {
            return KIND_SPACER;
        }
        if (meta != null && pos < meta.kind.length && meta.kind[pos] != KIND_UNKNOWN) {
            return meta.kind[pos];
        }
        if (isMe && pos == 0 && isProfileHeaderAdapterItem(adapter, 0)) {
            return KIND_HEADER;
        }
        if (isCategoryAdapterItem(adapter, pos)) {
            return KIND_SPACER;
        }
        try {
            if (!adapter.isEnabled(pos)) {
                return KIND_SPACER;
            }
        } catch (Throwable ignored) {
        }
        return KIND_ITEM;
    }

    private static int classifyVisibleChild(View child, ListAdapter adapter, int pos, float density, boolean isMe) {
        if (child == null || child.getVisibility() == View.GONE) {
            return KIND_EMPTY;
        }
        if (isMe && isProfileHeader(child, adapter, pos, density)) {
            return KIND_HEADER;
        }
        if (adapter != null && isCategoryAdapterItem(adapter, pos)) {
            return KIND_SPACER;
        }
        boolean[] flags = inspectRowContent(child);
        boolean hasText = flags[0];
        boolean hasIcon = flags[1];
        int h = child.getHeight() > 0 ? child.getHeight() : child.getMeasuredHeight();
        ViewGroup.LayoutParams lp = child.getLayoutParams();
        int lpH = lp == null ? ViewGroup.LayoutParams.WRAP_CONTENT : lp.height;
        int twoDp = Math.max(2, Math.round(2f * density));
        int maxSpacerH = Math.round(24f * density);
        if (!hasText && !hasIcon && (h <= twoDp || (lpH >= 0 && lpH <= twoDp))) {
            return KIND_EMPTY;
        }
        if (!hasText && (!hasIcon || (h > 0 && h <= maxSpacerH))) {
            return KIND_SPACER;
        }
        return KIND_ITEM;
    }

    private static boolean visibleInHeader(View header, View content) {
        // A recycled header can keep a branch inflated under a hidden parent.
        while (content != null && content != header) {
            if (content.getVisibility() != View.VISIBLE) return false;
            content = content.getParent() instanceof View ? (View) content.getParent() : null;
        }
        return content == header;
    }

    private static boolean hasProfileStatus(ListView list, View header, boolean wasPublished) {
        View status = header.findViewById(PROFILE_STATUS_CONTENT_ID);
        if (visibleInHeader(header, status)) return true;

        // PullDownListView can translate the whole list without moving the header within it.
        float offset = list.getTranslationY();
        if (list.getChildAt(0) == header) offset = Math.max(offset, header.getTop() - list.getPaddingTop());
        boolean pulledDown = offset > 0f;
        if (pulledDown && wasPublished) return true;
        if (!pulledDown && !wasPublished) return false;

        // Me has an explicit empty strip. Contacts can hide the entire status layout when
        // there is no status, so only retain their cover during the pull and the return fade.
        boolean isMe = Integer.valueOf(ME_SLOT).equals(LIST_SLOTS.get(list));
        if (!isMe) {
            View details = header.findViewById(CONTACT_PROFILE_DETAILS_ID);
            boolean fading = details != null && (details.getVisibility() == View.INVISIBLE || details.getAlpha() < 1f);
            if (wasPublished) return fading;
            // A recycled, hidden status is also present on ordinary contacts. Only infer an
            // already expanded cover on first binding, before an inactive card was observed.
            if (status == null || PROFILE_HEADERS.containsKey(header)) return false;
            if (!fading && (header.getHeight() <= 0 || offset < header.getHeight())) return false;
        }
        return !visibleInHeader(header, header.findViewById(PROFILE_STATUS_STRIP_ID));
    }

    private static boolean isContactHeader(View row) {
        return row.getId() == CONTACT_PROFILE_HEADER_ID || (row.findViewById(CONTACT_PROFILE_DETAILS_ID) != null
                && row.findViewById(0x7f0915a6) != null);
    }

    private static void styleProfileHeader(ListView list, View header, float density, boolean dark, boolean wallpaper) {
        SavedListState state = SAVED_LISTS.get(list);
        boolean published = hasProfileStatus(list, header, state != null && state.profileStatus);
        if (state != null && state.profileStatus != published) {
            // The list can rebind between the session's periodic scans.
            state.profileStatus = published;
            state.applyCanvas(list);
        }
        if (published) {
            ProfileHeaderState previous = PROFILE_HEADERS.remove(header);
            if (previous != null) previous.restore(header);
            return;
        }
        ProfileHeaderState saved = PROFILE_HEADERS.get(header);
        if (saved == null) {
            saved = new ProfileHeaderState();
            PROFILE_HEADERS.put(header, saved);
        }
        if (header.getBackground() != saved.written) saved.original = header.getBackground();
        boolean contact = isContactHeader(header);
        View avatar = header.findViewById(contact ? 0x7f0915a6 : 0x7f0906e8);
        int top = 0;
        if (avatar != null && avatar.getHeight() > 0) {
            for (View current = avatar; current != header && current != null;
                 current = current.getParent() instanceof View ? (View)current.getParent() : null) top += current.getTop();
            top = Math.max(0, top - Math.round(16f * density));
        }
        int inset = Math.round(CARD_MARGIN_H_DP * density);
        int bottom = contact ? Math.round(CARD_GROUP_GAP_DP * density) : 0;
        int color = dark ? (wallpaper ? 0xD91D1E22 : 0xFF1D1E22) : (wallpaper ? 0xE6FFFFFF : Color.WHITE);
        int canvas = wallpaper ? Color.TRANSPARENT : (dark ? 0xFF0F1012 : 0xFFF2F3F5);
        if (saved.written == null || saved.top != top || saved.bottom != bottom || saved.inset != inset || saved.color != color || saved.canvas != canvas) {
            GradientDrawable fill = new GradientDrawable();fill.setColor(color);fill.setCornerRadius(CARD_RADIUS_DP * density);
            if (saved.glass != null) saved.glass.release();
            saved.glass = wallpaper && WallpaperGlass.available(header)
                    ? new WallpaperGlass(header, "page_cards", CARD_RADIUS_DP * density, dark) : null;
            Drawable panel = saved.glass != null ? saved.glass : fill;
            saved.written = new LayerDrawable(new Drawable[]{new ColorDrawable(canvas),new InsetDrawable(panel,inset,top,inset,bottom)});
            saved.top=top;saved.bottom=bottom;saved.inset=inset;saved.color=color;saved.canvas=canvas;
        }
        if (header.getBackground()!=saved.written) setBackgroundKeepingPadding(header,saved.written);
        View details = header.findViewById(contact ? CONTACT_PROFILE_DETAILS_ID : 0x7f0935df);
        if (details != null) {
            ProfilePadding padding = saved.padding(details);
            int left = inset + Math.round(16f*density);
            if (!contact) {
                View strip = header.findViewById(PROFILE_STATUS_STRIP_ID);
                View button = header.findViewById(PROFILE_STATUS_BUTTON_ID);
                View nickname = header.findViewById(ME_NICKNAME_ID);
                if (strip != null && button != null && nickname != null && button.getWidth()>0 && nickname.getWidth()>0) {
                    ProfilePadding stripPadding = saved.padding(strip);
                    if (stripPadding.alignedLeft == Integer.MIN_VALUE) {
                        int nameLeft = relativeLeftToAncestor(nickname,header) + left - details.getPaddingLeft();
                        stripPadding.alignedLeft = Math.max(0,strip.getPaddingLeft()+nameLeft-relativeLeftToAncestor(button,header));
                    }
                    stripPadding.apply(strip,stripPadding.alignedLeft,stripPadding.right);
                }
            }
            padding.apply(details,left,padding.right+inset);
        }
        // Native profile backplates and the status strip; keep the status buttons' own drawables.
        int[] backplates = contact ? CONTACT_BACKPLATES : ME_BACKPLATES;
        for (int id : backplates) {
            View background = header.findViewById(id);
            if (background == null) continue;
            Drawable current = background.getBackground();
            if (current == null || current instanceof ColorDrawable && ((ColorDrawable) current).getColor() == Color.TRANSPARENT) continue;
            PageChrome chrome = saved.backplates.get(background);
            if (chrome == null) {
                chrome = new PageChrome();
                saved.backplates.put(background, chrome);
            }
            chrome.apply(background, Color.TRANSPARENT);
        }
    }

    private static final class ProfileHeaderState {
        WallpaperGlass glass;
        final WeakHashMap<View,PageChrome> backplates = new WeakHashMap<>();
        final WeakHashMap<View,ProfilePadding> paddings = new WeakHashMap<>();
        Drawable original, written;
        int top,bottom,inset,color,canvas;
        ProfilePadding padding(View view) {
            ProfilePadding value=paddings.get(view);
            if(value==null){value=new ProfilePadding(view);paddings.put(view,value);}
            return value;
        }
        void restore(View view) {
            if (glass != null) glass.release();
            if (view.getBackground() == written) setBackgroundKeepingPadding(view, original);
            for (java.util.Map.Entry<View,PageChrome> entry : backplates.entrySet()) entry.getValue().restore(entry.getKey());
            for(java.util.Map.Entry<View,ProfilePadding> entry:paddings.entrySet()) entry.getValue().restore(entry.getKey());
        }
    }

    private static final class ProfilePadding {
        final int left,right;
        int appliedLeft, appliedRight;
        int alignedLeft = Integer.MIN_VALUE;
        ProfilePadding(View view){left=view.getPaddingLeft();right=view.getPaddingRight();}
        void apply(View view,int wantedLeft,int wantedRight){
            appliedLeft = wantedLeft;
            appliedRight = wantedRight;
            if(view.getPaddingLeft()!=wantedLeft || view.getPaddingRight()!=wantedRight)
                view.setPadding(wantedLeft,view.getPaddingTop(),wantedRight,view.getPaddingBottom());
        }
        void restore(View view){
            if (view.getPaddingLeft() == appliedLeft && view.getPaddingRight() == appliedRight) apply(view,left,right);
        }
    }

    private static boolean isProfileHeaderAdapterItem(ListAdapter adapter, int pos) {
        if (adapter == null || pos < 0 || pos > 1 || pos >= adapter.getCount()) {
            return false;
        }
        try {
            Object item = adapter.getItem(pos);
            if (item == null) {
                return false;
            }
            String clsName = item.getClass().getName();
            return clsName.contains("AccountInfo");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean isProfileHeader(View child, ListAdapter adapter, int pos, float density) {
        if (pos <= 1 && isProfileHeaderAdapterItem(adapter, pos)) {
            return true;
        }
        if (MYPAGE_BG_TAG.equals(child.getTag()) || child.findViewWithTag(MYPAGE_BG_TAG) != null) {
            return true;
        }
        if (pos == 0) {
            int h = child.getHeight() > 0 ? child.getHeight() : child.getMeasuredHeight();
            ViewGroup.LayoutParams lp = child.getLayoutParams();
            int lpH = lp == null ? 0 : lp.height;
            int headerThreshold = Math.round(108f * density);
            if (h >= headerThreshold || lpH >= headerThreshold || containsProfileHint(child)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsProfileHint(View root) {
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 48; visited++) {
            View node = queue.removeFirst();
            if (node == null || node.getVisibility() == View.GONE) {
                continue;
            }
            if (node instanceof TextView) {
                CharSequence cs = ((TextView) node).getText();
                if (cs != null && cs.length() > 0) {
                    String text = cs.toString();
                    if (text.contains("微信号") || text.contains("WeChat ID") || text.contains("状态")) {
                        return true;
                    }
                }
            } else if (node instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) node;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                }
            }
        }
        return false;
    }

    private static boolean isCategoryAdapterItem(ListAdapter adapter, int pos) {
        if (adapter == null || pos < 0 || pos >= adapter.getCount()) {
            return false;
        }
        try {
            Object item = adapter.getItem(pos);
            if (item == null) {
                return false;
            }
            String clsName = item.getClass().getName();
            return clsName.contains("Category")
                    || clsName.contains("Spacer")
                    || clsName.contains("Divider");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean[] inspectRowContent(View root) {
        return inspectNodeTextAndIcon(root, false);
    }

    private static boolean[] inspectNodeTextAndIcon(View root, boolean includeSelf) {
        boolean hasText = false;
        boolean hasIcon = false;
        ArrayDeque<View> queue = new ArrayDeque<>();
        queue.add(root);
        for (int visited = 0; !queue.isEmpty() && visited < 48; visited++) {
            View node = queue.removeFirst();
            if (node == null || node.getVisibility() == View.GONE) {
                continue;
            }
            if ((includeSelf || node != root) && node instanceof TextView && node.getVisibility() == View.VISIBLE) {
                CharSequence cs = ((TextView) node).getText();
                if (cs != null && cs.toString().trim().length() > 0) {
                    hasText = true;
                }
            } else if ((includeSelf || node != root) && node instanceof ImageView && node.getVisibility() == View.VISIBLE) {
                ImageView iv = (ImageView) node;
                if (iv.getDrawable() != null || (iv.getWidth() > 0 && iv.getHeight() > 0)) {
                    hasIcon = true;
                }
            }
            if (hasText && hasIcon) {
                break;
            }
            if (node instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) node;
                int count = group.getChildCount();
                for (int i = 0; i < count; i++) {
                    queue.addLast(group.getChildAt(i));
                }
            }
        }
        return new boolean[]{hasText, hasIcon};
    }

    private static void styleSpacer(View spacer, float density) {
        SavedRowState prevRow = SAVED_ROWS.remove(spacer);
        if (prevRow != null) {
            prevRow.restore(spacer);
        }
        SavedContainerState prevContainer = SAVED_CONTAINERS.remove(spacer);
        if (prevContainer != null) {
            prevContainer.restore(spacer);
        }
        SavedSpacerState saved = SAVED_SPACERS.get(spacer);
        if (saved == null) {
            saved = new SavedSpacerState(spacer);
            SAVED_SPACERS.put(spacer, saved);
        }
        Drawable bg = spacer.getBackground();
        if (!(bg instanceof ColorDrawable) || ((ColorDrawable) bg).getColor() != Color.TRANSPARENT) {
            spacer.setBackground(new ColorDrawable(Color.TRANSPARENT));
        }
        clearSpacerChildren(spacer, saved);

        int maxFixedSpacer = Math.round(24f * density);
        int targetGap = Math.round(CARD_GROUP_GAP_DP * density);
        ViewGroup.LayoutParams lp = spacer.getLayoutParams();
        if (lp != null && lp.height > 0 && lp.height <= maxFixedSpacer && lp.height != targetGap) {
            lp.height = targetGap;
            spacer.setLayoutParams(lp);
        }
        if (spacer.getMinimumHeight() > targetGap) {
            spacer.setMinimumHeight(targetGap);
        }
    }

    private static void clearSpacerChildren(View root, SavedSpacerState saved) {
        if (!(root instanceof ViewGroup)) {
            return;
        }
        ArrayDeque<View> queue = new ArrayDeque<>();
        ViewGroup rootGroup = (ViewGroup) root;
        for (int i = 0; i < rootGroup.getChildCount(); i++) {
            queue.addLast(rootGroup.getChildAt(i));
        }
        for (int visited = 0; !queue.isEmpty() && visited < 24; visited++) {
            View node = queue.removeFirst();
            if (node == null) {
                continue;
            }
            Drawable bg = node.getBackground();
            if (bg != null && (!(bg instanceof ColorDrawable) || ((ColorDrawable) bg).getColor() != Color.TRANSPARENT)) {
                if (!saved.hasChildBg(node)) {
                    saved.childBackgrounds.add(new SavedViewBg(node, bg));
                }
                node.setBackground(new ColorDrawable(Color.TRANSPARENT));
            }
            if (node instanceof ViewGroup) {
                ViewGroup group = (ViewGroup) node;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                }
            }
        }
    }

    private static void styleItemRow(View row, int posType, float density, boolean dark,
                                     boolean wallpaper, int insetH, int divStartDp) {
        styleItemRow(row, posType, density, dark, wallpaper, insetH, divStartDp, false);
    }

    private static void styleItemRow(View row, int posType, float density, boolean dark,
                                     boolean wallpaper, int insetH, int divStartDp, boolean staticList) {
        SavedSpacerState prevSpacer = SAVED_SPACERS.remove(row);
        if (prevSpacer != null) {
            prevSpacer.restore(row);
        }
        SavedContainerState prevContainer = SAVED_CONTAINERS.remove(row);
        if (prevContainer != null) {
            prevContainer.restore(row);
        }
        SavedRowState saved = SAVED_ROWS.get(row);
        if (saved == null) {
            saved = new SavedRowState(row);
            SAVED_ROWS.put(row, saved);
        }

        int minH = Math.round(ROW_MIN_HEIGHT_DP * density);
        if (row.getId() != CONTACT_SEARCH_ID && row.getId() != SETTINGS_SEARCH_ID && row.getMinimumHeight() < minH) {
            row.setMinimumHeight(minH);
        }

        if (staticList && saved.staticContentInset < 0) {
            int leading = Math.round(16f * density);
            ArrayDeque<View> queue = new ArrayDeque<>(); queue.add(row);
            for (int visited = 0; !queue.isEmpty() && visited < 48; visited++) {
                View child = queue.removeFirst();
                if (child.getVisibility() != View.VISIBLE) continue;
                if (child instanceof TextView || child instanceof ImageView) {
                    if (child.getWidth() > 0) leading = Math.min(leading, relativeLeftToAncestor(child, row));
                } else if (child instanceof ViewGroup) {
                    ViewGroup group = (ViewGroup) child;
                    for (int i = 0; i < group.getChildCount(); i++) queue.addLast(group.getChildAt(i));
                }
            }
            saved.staticContentInset = Math.max(0, Math.round(16f * density) - leading);
        }
        int contentInset = staticList ? saved.staticContentInset : 0;
        if (insetH + contentInset > 0) {
            int wantedL = saved.padL + insetH + contentInset;
            int wantedR = saved.padR + insetH + contentInset;
            if (row.getPaddingLeft() != wantedL || row.getPaddingRight() != wantedR
                    || row.getPaddingTop() != saved.padT || row.getPaddingBottom() != saved.padB) {
                row.setPadding(wantedL, saved.padT, wantedR, saved.padB);
            }
        } else if (row.getPaddingLeft() != saved.padL || row.getPaddingRight() != saved.padR
                || row.getPaddingTop() != saved.padT || row.getPaddingBottom() != saved.padB) {
            row.setPadding(saved.padL, saved.padT, saved.padR, saved.padB);
        }

        int rowW = row.getWidth();
        // WeChat rebinds the inner friend-request selector on return without resizing the row.
        boolean rebound = false;
        if (divStartDp == CONTACTS_DIVIDER_START_DP && row instanceof ViewGroup group
                && group.getChildCount() > 0 && group.getChildAt(0).getId() == FRIEND_SHORTCUT_ID) {
            View shortcut = group.getChildAt(0);
            View inner = shortcut.findViewById(FRIEND_SHORTCUT_FILL_ID);
            rebound = hasRowFill(shortcut) || (inner != null && hasRowFill(inner));
        }
        if (rebound || saved.cleanedWidth != rowW || rowW <= 0 || (wallpaper && divStartDp == CONTACTS_DIVIDER_START_DP
                && !(row.getBackground() instanceof CardRippleDrawable))) {
            cleanRowInternals(row, saved, density);
            if (rowW > 0) {
                saved.cleanedWidth = rowW;
            }
        }

        float radius = CARD_RADIUS_DP * density;
        Drawable bg = row.getBackground();
        CardRowDrawable card = null;
        if (bg instanceof CardRippleDrawable) {
            card = ((CardRippleDrawable) bg).card;
        } else if (bg instanceof CardRowDrawable) {
            card = (CardRowDrawable) bg;
        }

        if (card == null) {
            card = new CardRowDrawable();
            card.configure(posType, radius, density, dark, wallpaper, insetH, divStartDp);
            setBackgroundKeepingPadding(row, wrapRipple(card, posType, radius, dark, insetH));
        } else {
            boolean posChanged = card.posType != posType || Math.abs(card.radius - radius) > 0.5f
                    || card.dark != dark || card.wallpaper != wallpaper
                    || card.insetH != insetH || card.divStartDp != divStartDp;
            card.configure(posType, radius, density, dark, wallpaper, insetH, divStartDp);
            if (posChanged || !(bg instanceof CardRippleDrawable)) {
                setBackgroundKeepingPadding(row, wrapRipple(card, posType, radius, dark, insetH));
            }
        }

        card.bindGlass(row);
        updateRowOutline(row, posType, radius, insetH);
    }

    private static Drawable wrapRipple(CardRowDrawable card, int posType, float radius, boolean dark, int insetH) {
        int rippleColor = dark ? 0x22FFFFFF : 0x12000000;
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(Color.WHITE);
        mask.setCornerRadii(radiiFor(posType, radius));
        Drawable effectiveMask = insetH > 0 ? new InsetDrawable(mask, insetH, 0, insetH, 0) : mask;
        return new CardRippleDrawable(ColorStateList.valueOf(rippleColor), card, effectiveMask);
    }

    private static void updateRowOutline(View row, int posType, float radius, int insetH) {
        if (posType == POS_SOLO) {
            ViewOutlineProvider current = row.getOutlineProvider();
            if (!(current instanceof CardOutlineProvider)
                    || ((CardOutlineProvider) current).radius != radius
                    || ((CardOutlineProvider) current).insetH != insetH) {
                row.setOutlineProvider(new CardOutlineProvider(radius, insetH));
            }
            if (!row.getClipToOutline()) {
                row.setClipToOutline(true);
            }
        } else if (row.getClipToOutline()) {
            row.setClipToOutline(false);
        }
    }

    private static boolean hasRowFill(View view) {
        Drawable bg = view.getBackground();
        return bg != null && (!(bg instanceof ColorDrawable color) || color.getColor() != Color.TRANSPARENT);
    }

    private static void cleanRowInternals(View row, SavedRowState saved, float density) {
        if (!(row instanceof ViewGroup)) {
            return;
        }
        int rowW = row.getWidth();
        ArrayDeque<View> queue = new ArrayDeque<>();
        ViewGroup root = (ViewGroup) row;
        for (int i = 0; i < root.getChildCount(); i++) {
            queue.addLast(root.getChildAt(i));
        }
        for (int visited = 0; !queue.isEmpty() && visited < 64; visited++) {
            View node = queue.removeFirst();
            if (node == null || node.getVisibility() == View.GONE) {
                continue;
            }
            if (isInteractiveControlNode(node)) {
                continue;
            }
            String simpleName = node.getClass().getSimpleName();
            if (node instanceof ViewGroup) {
                if (!simpleName.contains("Badge") && !simpleName.contains("Button")) {
                    int w = node.getWidth();
                    if (w <= 0 || rowW <= 0 || w >= rowW * 0.65f) {
                        Drawable bg = node.getBackground();
                        if (bg != null && (!(bg instanceof ColorDrawable) || ((ColorDrawable) bg).getColor() != Color.TRANSPARENT)) {
                            if (!saved.hasClearedBg(node)) {
                                saved.clearedBackgrounds.add(new SavedViewBg(node, bg));
                            }
                            setBackgroundKeepingPadding(node, new ColorDrawable(Color.TRANSPARENT));
                        }
                    }
                }
                ViewGroup group = (ViewGroup) node;
                for (int i = 0; i < group.getChildCount(); i++) {
                    queue.addLast(group.getChildAt(i));
                }
            } else if (isThinHairline(node, density, rowW)) {
                int w = node.getWidth();
                if (w <= 0 || rowW <= 0 || w >= rowW * 0.5f) {
                    if (!saved.hasHiddenDivider(node)) {
                        saved.hiddenDividers.add(new SavedViewVis(node, node.getVisibility()));
                    }
                    node.setVisibility(View.GONE);
                }
            }
        }
    }

    private static boolean isThinHairline(View view, float density, int rowW) {
        if (view instanceof ViewGroup || view instanceof TextView) {
            return false;
        }
        int h = view.getHeight();
        if (h <= 0 && view.getLayoutParams() != null) {
            h = view.getLayoutParams().height;
        }
        int maxThick = Math.max(2, Math.round(2f * density));
        if (h <= 0 || h > maxThick) {
            return false;
        }
        if (view instanceof ImageView) {
            int w = view.getWidth();
            return w > 0 && rowW > 0 && w >= rowW * 0.5f;
        }
        return true;
    }

    static float[] radiiFor(int posType, float r) {
        switch (posType) {
            case POS_SOLO:
                return new float[]{r, r, r, r, r, r, r, r};
            case POS_TOP:
                return new float[]{r, r, r, r, 0f, 0f, 0f, 0f};
            case POS_BOTTOM:
                return new float[]{0f, 0f, 0f, 0f, r, r, r, r};
            default:
                return new float[]{0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f};
        }
    }

    static void restoreList(ViewGroup list) {
        if (list == null) {
            return;
        }
        SavedListState saved = SAVED_LISTS.remove(list);
        LIST_SLOTS.remove(list);
        LIST_PAGES.remove(list);
        LIST_META.remove(list);
        if (saved != null) {
            saved.restore(list);
        }
        int count = list.getChildCount();
        for (int i = 0; i < count; i++) {
            View child = list.getChildAt(i);
            if (child != null) {
                restoreChildBindings(child);
            }
        }
    }

    private static void log(String message) {
        try {
            XposedBridge.log("WEX: 发现页卡片: " + message);
        } catch (Throwable ignored) {
        }
    }

    private static final class Session implements ViewTreeObserver.OnPreDrawListener,
            ViewTreeObserver.OnGlobalLayoutListener {
        private final WeakReference<Activity> activityRef;
        private final boolean settingsActivity;
        private final PageCard pageCard;
        private final WeakReference<View> embeddedContent;
        private final PageChrome embeddedBackdrop = new PageChrome();
        private ViewTreeObserver observer;
        private long nextScan;
        private int profileRetries;
        private final WeakHashMap<View, PageChrome> pageChrome = new WeakHashMap<>();
        private Integer originalStatusColor, writtenStatusColor;

        private void stylePageChrome(ViewGroup list) {
            View root = content();
            if (root == null || (embeddedContent != null && list == root)) return;
            if (embeddedContent != null) {
                // The host can move the list to another page between scans.
                ViewParent ancestor = list.getParent();
                while (ancestor instanceof View && ancestor != root) ancestor = ((View) ancestor).getParent();
                if (ancestor != root) return;
            }
            int color = WallpaperUnderlay.find(list) != null ? Color.TRANSPARENT
                    : SettingsTheme.isDark(list.getContext()) ? 0xFF0F1012 : 0xFFF2F3F5;
            Activity activity = activityRef.get();
            Window window = embeddedContent == null && activity != null ? activity.getWindow() : null;
            View decor = window == null ? null : window.getDecorView();
            View listPage = findSettingsPageRoot(list, root);
            for (View view = list.getParent() instanceof View ? (View) list.getParent() : null;
                 view != null && view != decor; view = view.getParent() instanceof View ? (View) view.getParent() : null) {
                if (view == root && embeddedContent != null) break;
                if (view != listPage) {
                    PageChrome chrome = pageChrome.get(view);
                    if (chrome == null) { chrome = new PageChrome(); pageChrome.put(view, chrome); }
                    chrome.apply(view, color);
                }
            }
            if (decor != null) {
                if (activity.isInMultiWindowMode() || decor.getClipToOutline()) {
                    PageChrome chrome = pageChrome.remove(decor);
                    if (chrome != null) chrome.restore(decor);
                } else {
                    PageChrome chrome = pageChrome.get(decor);
                    if (chrome == null) { chrome = new PageChrome(); pageChrome.put(decor, chrome); }
                    chrome.apply(decor, color);
                }
                // Transparent status bars sample the page canvas; opaque native bars use the same color.
                int current = window.getStatusBarColor();
                if (current == Color.TRANSPARENT) {
                    originalStatusColor = writtenStatusColor = null;
                } else {
                    if (writtenStatusColor == null || current != writtenStatusColor) originalStatusColor = current;
                    if (current != color) window.setStatusBarColor(color);
                    writtenStatusColor = color;
                }
            }
        }

        private void restorePageChrome() {
            for (java.util.Map.Entry<View, PageChrome> entry : pageChrome.entrySet()) entry.getValue().restore(entry.getKey());
            pageChrome.clear();
            Activity activity = activityRef.get();
            if (originalStatusColor != null && writtenStatusColor != null && activity != null
                    && activity.getWindow() != null && activity.getWindow().getStatusBarColor() == writtenStatusColor) {
                activity.getWindow().setStatusBarColor(originalStatusColor);
            }
            originalStatusColor = writtenStatusColor = null;
        }

        Session(Activity activity, boolean settingsActivity) {
            this(activity, settingsActivity, null);
        }

        Session(Activity activity, boolean settingsActivity, View content) {
            this(activity, settingsActivity, content, activity.getClass().getName());
        }

        Session(Activity activity, boolean settingsActivity, View content, String page) {
            this.activityRef = new WeakReference<>(activity);
            this.settingsActivity = settingsActivity;
            this.pageCard = preferenceCard(page);
            this.embeddedContent = content == null ? null : new WeakReference<>(content);
        }

        private boolean settingsEnabled() {
            return isSettingsEnabled() && (pageCard == null || pageCard.enabled());
        }

        private View content() {
            Activity activity = activityRef.get();
            return embeddedContent != null ? embeddedContent.get()
                    : activity == null ? null : activity.findViewById(android.R.id.content);
        }

        void watch() {
            Activity activity = activityRef.get();
            if (activity == null) {
                return;
            }
            Window window = activity.getWindow();
            View decor = window == null ? null : window.getDecorView();
            if (decor == null) {
                return;
            }
            ViewTreeObserver next = decor.getViewTreeObserver();
            if (next == observer && next != null && next.isAlive()) {
                return;
            }
            if (observer != null && observer.isAlive()) {
                observer.removeOnPreDrawListener(this);
                observer.removeOnGlobalLayoutListener(this);
            }
            observer = next != null && next.isAlive() ? next : null;
            if (observer != null) {
                observer.addOnPreDrawListener(this);
                if (!settingsActivity) observer.addOnGlobalLayoutListener(this);
            }
        }

        @Override public void onGlobalLayout() {
            // Lazy tabs must be styled before their first draw, including a replacement list.
            nextScan = 0L;
        }

        void forceScan() {
            nextScan = 0L;
            profileRetries = 3;
            scanNow();
        }

        void restore() {
            restorePageChrome();
            // Hidden and detached lists may no longer be discoverable from the current root.
            for (ViewGroup list : new ArrayList<>(SAVED_LISTS.keySet())) {
                SavedListState saved = SAVED_LISTS.get(list);
                if (saved != null && saved.owner != null && saved.owner.get() == this) restoreList(list);
            }
        }

        void dispose() {
            if (observer != null && observer.isAlive()) {
                observer.removeOnPreDrawListener(this);
                observer.removeOnGlobalLayoutListener(this);
            }
            observer = null;
            restore();
            View fragment = embeddedContent == null ? null : embeddedContent.get();
            if (fragment != null) embeddedBackdrop.restore(fragment);
        }

        private void scanNow() {
            Activity activity = activityRef.get();
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) {
                return;
            }
            View content = content();
            if (content == null || content.getWidth() <= 0) {
                return;
            }
            if (settingsActivity) {
                ViewGroup settingsList = findSettingsList(content);
                // A profile can attach its preference list after the first layout.
                // Retry on the next draw instead of leaving a native canvas for SCAN_MS.
                if (settingsList == null && profileRetries > 0
                        && activity.getClass().getName().equals("com.tencent.mm.plugin.profile.ui.ContactInfoUI")) {
                    profileRetries--;
                    nextScan = 0L;
                }
                if (settingsList != null) {
                    if (settingsEnabled()) {
                        applyToList(settingsList, findSettingsPageRoot(settingsList, content), SETTINGS_SLOT, this);
                    } else {
                        restoreList(settingsList);
                    }
                }
                return;
            }
            boolean contactsEnabled = isContactsEnabled();
            boolean discoverEnabled = isEnabled();
            boolean meEnabled = isMeEnabled();
            if (!contactsEnabled && !discoverEnabled && !meEnabled) {
                return;
            }
            View pager = NavigationBarFeature.pager();
            if (pager == null || !pager.isAttachedToWindow() || pager.getRootView() != content.getRootView()) {
                pager = findHomePager(content);
            }
            View contactsPg = pageAtSlot(pager, CONTACTS_SLOT);
            ViewGroup contactsLv = contactsPg == null ? null : findListInPage(contactsPg, true);
            if (contactsLv != null) {
                if (contactsEnabled) {
                    applyToList(contactsLv, contactsPg, CONTACTS_SLOT, this);
                } else {
                    restoreList(contactsLv);
                }
            }
            View discoverPg = pageAtSlot(pager, DISCOVER_SLOT);
            ViewGroup discoverLv = discoverPg == null ? null : findListInPage(discoverPg, false);
            if (discoverLv != null) {
                if (discoverEnabled) {
                    applyToList(discoverLv, discoverPg, DISCOVER_SLOT, this);
                } else {
                    restoreList(discoverLv);
                }
            }
            View mePg = pageAtSlot(pager, ME_SLOT);
            ViewGroup meLv = mePg == null ? null : findListInPage(mePg, false);
            if (meLv != null) {
                if (meEnabled) {
                    applyToList(meLv, mePg, ME_SLOT, this);
                } else {
                    restoreList(meLv);
                }
            }
        }

        @Override
        public boolean onPreDraw() {
            if (observer == null) return true;
            boolean enabled = settingsActivity
                    ? settingsEnabled()
                    : (isContactsEnabled() || isEnabled() || isMeEnabled());
            if (embeddedContent != null) {
                View fragment = embeddedContent.get();
                if (fragment != null) {
                    // The entire list and its bounce container translate on overscroll.
                    // Paint once on the stationary fragment, even before the adapter is ready.
                    if (WallpaperUnderlay.find(fragment) != null && (enabled || pageCard == PageCard.ADD_FRIEND)) {
                        embeddedBackdrop.apply(fragment, Color.TRANSPARENT, true);
                    } else embeddedBackdrop.restore(fragment);
                }
            }
            if (!enabled) {
                return true;
            }
            long now = SystemClock.uptimeMillis();
            if (now >= nextScan) {
                nextScan = now + SCAN_MS;
                scanNow();
            }
            return true;
        }
    }

    // A full-screen VAS page can slide on the render thread after its background was
    // recorded. Keep the whole image in page coordinates, including its glass samples.
    static boolean localWallpaper(View page, View image) {
        return page != null && page.getId() == SWIPE_PAGE_ID && page.getBackground() instanceof ListWallpaper
                && page.getWidth() == image.getWidth() && page.getHeight() == image.getHeight();
    }

    // Redraw the aligned image above native page fills (notably the Me status panel).
    private static final class ListWallpaper extends ColorDrawable {
        ListWallpaper() { super(Color.TRANSPARENT); }

        @Override public void draw(Canvas canvas) {
            if (getCallback() instanceof View list) {
                View image = WallpaperUnderlay.find(list);
                if (image == null) return;
                if (localWallpaper(list, image)) image.draw(canvas);
                else FeedCards.drawWallpaper(canvas, list, image, false);
            }
        }

        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static final class PageChrome {
        Drawable original;
        ColorDrawable fill;
        int appliedColor;

        private boolean ownsBackground(View view) {
            // View.setBackgroundColor can update a ColorDrawable in place.
            return fill != null && view.getBackground() == fill && fill.getColor() == appliedColor;
        }

        void apply(View view, int color) { apply(view, color, false); }

        void apply(View view, int color, boolean wallpaper) {
            boolean owned = ownsBackground(view);
            if (!owned || wallpaper != (fill instanceof ListWallpaper)) {
                if (!owned) original = view.getBackground();
                fill = wallpaper ? new ListWallpaper() : new ColorDrawable(color);
                setBackgroundKeepingPadding(view, fill);
            } else if (appliedColor != color) {
                fill.setColor(color);
            }
            appliedColor = color;
        }

        void restore(View view) {
            if (ownsBackground(view)) setBackgroundKeepingPadding(view, original);
            fill = null;
            original = null;
        }
    }

    private static final class ListMeta {
        byte[] kind;
        private int[] visible;

        int[] visibleKinds(int count) {
            // Neighbour lookups use the array length. Refill every entry on each pass.
            if (visible == null || visible.length != count) visible = new int[count];
            return visible;
        }

        ListMeta(int count) {
            this.kind = new byte[count];
        }

        void reset(int count) {
            this.kind = new byte[count];
        }
    }

    private static final class SavedListState implements View.OnAttachStateChangeListener,
            ViewTreeObserver.OnPreDrawListener, View.OnLayoutChangeListener {
        final Rect viewport = new Rect();
        final WeakReference<ViewGroup> listRef;
        WeakReference<ViewTreeObserver> tree;
        final boolean isListView;
        final int padL;
        final int padR;
        final Drawable divider;
        final int dividerHeight;
        final Drawable selector;
        final PageChrome listCanvas = new PageChrome();
        final PageChrome pageCanvas = new PageChrome();
        final boolean clipToPadding;
        final boolean scrollBarEnabled;
        WeakReference<View> pageRootRef;
        WeakReference<Session> owner;
        int canvasColor;
        boolean profileStatus;

        SavedListState(ViewGroup list, View pageRoot) {
            listRef = new WeakReference<>(list);
            this.isListView = list instanceof ListView;
            this.padL = list.getPaddingLeft();
            this.padR = list.getPaddingRight();
            if (this.isListView) {
                ListView lv = (ListView) list;
                this.divider = lv.getDivider();
                this.dividerHeight = lv.getDividerHeight();
                this.selector = lv.getSelector();
            } else {
                this.divider = null;
                this.dividerHeight = 0;
                this.selector = null;
            }
            this.clipToPadding = list.getClipToPadding();
            this.scrollBarEnabled = list.isVerticalScrollBarEnabled();
            bindPage(pageRoot);
            list.addOnAttachStateChangeListener(this);
            list.addOnLayoutChangeListener(this);
            if (list.isAttachedToWindow()) onViewAttachedToWindow(list);
        }

        @Override public void onViewAttachedToWindow(View view) {
            ViewTreeObserver next = view.getViewTreeObserver();
            if (tree != null && tree.get() == next) return;
            stopDrawing();
            next.addOnPreDrawListener(this);
            tree = new WeakReference<>(next);
        }

        private void stopDrawing() {
            ViewTreeObserver observer = tree == null ? null : tree.get();
            if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
            tree = null;
        }

        @Override public void onViewDetachedFromWindow(View view) {
            stopDrawing();
        }

        @Override public boolean onPreDraw() {
            ViewGroup list = listRef.get();
            if (list != null && tree != null && SAVED_LISTS.get(list) == this
                    && list.getVisibility() == View.VISIBLE && list.getGlobalVisibleRect(viewport)) {
                styleVisibleRows(list);
                Integer slot = LIST_SLOTS.get(list);
                if (Integer.valueOf(ME_SLOT).equals(slot) || Integer.valueOf(DISCOVER_SLOT).equals(slot)
                        || Integer.valueOf(SETTINGS_SLOT).equals(slot)) {
                    boolean wallpaper = WallpaperUnderlay.find(list) != null;
                    canvasColor = wallpaper ? Color.TRANSPARENT
                            : SettingsTheme.isDark(list.getContext()) ? 0xFF0F1012 : 0xFFF2F3F5;
                    applyCanvas(list);
                }
            }
            return true;
        }

        @Override public void onLayoutChange(View view, int left, int top, int right, int bottom,
                                             int oldLeft, int oldTop, int oldRight, int oldBottom) {
            if (tree != null && right > left && bottom > top && SAVED_LISTS.get(view) == this) {
                styleVisibleRows((ViewGroup) view);
            }
        }

        void bindPage(View pageRoot) {
            View previous = pageRootRef == null ? null : pageRootRef.get();
            if (previous == pageRoot) return;
            if (previous != null) pageCanvas.restore(previous);
            pageRootRef = pageRoot == null ? null : new WeakReference<>(pageRoot);
        }

        void applyCanvas(ViewGroup list) {
            // Both profile screens can show the status behind a transparent header and list.
            Session session = owner == null ? null : owner.get();
            if (session != null && !session.settingsActivity) session = null;
            if (profileStatus && canvasColor != Color.TRANSPARENT) {
                restoreCanvas(list);
                if (session != null) session.restorePageChrome();
                return;
            }
            listCanvas.apply(list, canvasColor, canvasColor == Color.TRANSPARENT
                    && Integer.valueOf(ME_SLOT).equals(LIST_SLOTS.get(list)));
            View pageRoot = pageRootRef == null ? null : pageRootRef.get();
            if (pageRoot != null && pageRoot != list) {
                if (canvasColor != Color.TRANSPARENT && Integer.valueOf(ME_SLOT).equals(LIST_SLOTS.get(list))) {
                    pageCanvas.restore(pageRoot);
                } else pageCanvas.apply(pageRoot, canvasColor);
            }
            if (session != null) session.stylePageChrome(list);
        }

        void restoreCanvas(ViewGroup list) {
            listCanvas.restore(list);
            View pageRoot = pageRootRef == null ? null : pageRootRef.get();
            if (pageRoot != null && pageRoot != list) pageCanvas.restore(pageRoot);
        }

        void restore(ViewGroup list) {
            list.removeOnAttachStateChangeListener(this);
            list.removeOnLayoutChangeListener(this);
            stopDrawing();
            list.setPadding(padL, list.getPaddingTop(), padR, list.getPaddingBottom());
            if (isListView && list instanceof ListView) {
                ListView lv = (ListView) list;
                lv.setDivider(divider);
                lv.setDividerHeight(dividerHeight);
                lv.setSelector(selector);
            }
            restoreCanvas(list);
            list.setClipToPadding(clipToPadding);
            list.setVerticalScrollBarEnabled(scrollBarEnabled);
        }
    }

    private static final class SavedContainerState {
        final Drawable bg;
        final int padL;
        final int padT;
        final int padR;
        final int padB;
        final List<SavedViewBg> clearedBackgrounds = new ArrayList<>();
        final List<View> subViews = new ArrayList<>();
        GradientDrawable groupFill;
        Drawable groupBackdrop;
        int groupTop,groupBottom;
        int groupColor;
        float groupRadius = -1f;

        SavedContainerState(View view) {
            this.bg = view.getBackground();
            this.padL = view.getPaddingLeft();
            this.padT = view.getPaddingTop();
            this.padR = view.getPaddingRight();
            this.padB = view.getPaddingBottom();
        }

        boolean hasClearedBg(View node) {
            for (int i = 0; i < clearedBackgrounds.size(); i++) {
                if (clearedBackgrounds.get(i).view == node) {
                    return true;
                }
            }
            return false;
        }

        void addSubView(View v) {
            if (v != null && !subViews.contains(v)) {
                subViews.add(v);
            }
        }

        void restore(View view) {
            view.setBackground(bg);
            view.setPadding(padL, padT, padR, padB);
            for (int i = 0; i < clearedBackgrounds.size(); i++) {
                SavedViewBg entry = clearedBackgrounds.get(i);
                entry.view.setBackground(entry.bg);
            }
        }
    }

    private static final class SavedViewBg {
        final View view;
        final Drawable bg;

        SavedViewBg(View view, Drawable bg) {
            this.view = view;
            this.bg = bg;
        }
    }

    private static final class SavedViewVis {
        final View view;
        final int visibility;

        SavedViewVis(View view, int visibility) {
            this.view = view;
            this.visibility = visibility;
        }
    }

    private static final class SavedRowState implements View.OnAttachStateChangeListener {
        final Drawable bg;
        final int minHeight;
        final int padL;
        final int padT;
        final int padR;
        final int padB;
        final boolean clipToOutline;
        int cleanedWidth = -1;
        int staticContentInset = -1;
        final List<SavedViewBg> clearedBackgrounds = new ArrayList<>();
        final List<SavedViewVis> hiddenDividers = new ArrayList<>();

        SavedRowState(View row) {
            row.addOnAttachStateChangeListener(this);
            this.bg = row.getBackground();
            this.minHeight = row.getMinimumHeight();
            this.padL = row.getPaddingLeft();
            this.padT = row.getPaddingTop();
            this.padR = row.getPaddingRight();
            this.padB = row.getPaddingBottom();
            this.clipToOutline = row.getClipToOutline();
        }

        // Recheck recycled rows without taking over the host's single hierarchy listener.
        @Override public void onViewAttachedToWindow(View view) { cleanedWidth = -1; }
        @Override public void onViewDetachedFromWindow(View view) { }

        boolean hasClearedBg(View node) {
            for (int i = 0; i < clearedBackgrounds.size(); i++) {
                if (clearedBackgrounds.get(i).view == node) {
                    return true;
                }
            }
            return false;
        }

        boolean hasHiddenDivider(View node) {
            for (int i = 0; i < hiddenDividers.size(); i++) {
                if (hiddenDividers.get(i).view == node) {
                    return true;
                }
            }
            return false;
        }

        void restore(View row) {
            row.removeOnAttachStateChangeListener(this);
            row.setBackground(bg);
            row.setMinimumHeight(minHeight);
            row.setPadding(padL, padT, padR, padB);
            row.setClipToOutline(clipToOutline);
            for (int i = 0; i < clearedBackgrounds.size(); i++) {
                SavedViewBg entry = clearedBackgrounds.get(i);
                entry.view.setBackground(entry.bg);
            }
            for (int i = 0; i < hiddenDividers.size(); i++) {
                SavedViewVis entry = hiddenDividers.get(i);
                entry.view.setVisibility(entry.visibility);
            }
        }
    }

    private static final class SavedSpacerState {
        final Drawable bg;
        final int lpHeight;
        final int minHeight;
        final List<SavedViewBg> childBackgrounds = new ArrayList<>();

        SavedSpacerState(View spacer) {
            this.bg = spacer.getBackground();
            ViewGroup.LayoutParams lp = spacer.getLayoutParams();
            this.lpHeight = lp == null ? ViewGroup.LayoutParams.WRAP_CONTENT : lp.height;
            this.minHeight = spacer.getMinimumHeight();
        }

        boolean hasChildBg(View node) {
            for (int i = 0; i < childBackgrounds.size(); i++) {
                if (childBackgrounds.get(i).view == node) {
                    return true;
                }
            }
            return false;
        }

        void restore(View spacer) {
            spacer.setBackground(bg);
            spacer.setMinimumHeight(minHeight);
            ViewGroup.LayoutParams lp = spacer.getLayoutParams();
            if (lp != null && lp.height != lpHeight) {
                lp.height = lpHeight;
                spacer.setLayoutParams(lp);
            }
            for (int i = 0; i < childBackgrounds.size(); i++) {
                SavedViewBg entry = childBackgrounds.get(i);
                entry.view.setBackground(entry.bg);
            }
        }
    }

    private static final class CardOutlineProvider extends ViewOutlineProvider {
        final float radius;
        final int insetH;

        CardOutlineProvider(float radius, int insetH) {
            this.radius = radius;
            this.insetH = insetH;
        }

        @Override
        public void getOutline(View view, Outline outline) {
            int w = view.getWidth();
            int h = view.getHeight();
            int left = insetH;
            int right = Math.max(left, w - insetH);
            if (right <= left || h <= 0) {
                outline.setEmpty();
                return;
            }
            outline.setRoundRect(left, 0, right, h, radius);
        }
    }

    static final class CardRippleDrawable extends RippleDrawable {
        final CardRowDrawable card;

        CardRippleDrawable(ColorStateList color, CardRowDrawable card, Drawable mask) {
            super(color, card, mask);
            this.card = card;
        }
    }

    static final class CardRowDrawable extends Drawable {
        final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint dividerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF fillRect = new RectF();
        private final RectF strokeRect = new RectF();
        private final Path fillPath = new Path();
        private final Path strokePath = new Path();
        private float[] fillRadii = new float[8];
        private float[] strokeRadii = new float[8];
        int posType = POS_SOLO;
        float radius;
        float density = 1f;
        boolean dark;
        boolean wallpaper;
        int insetH;
        int divStartDp = DIVIDER_START_DP;
        int divStartPx;
        int divEndPx;
        int divHeightPx = 1;

        private WallpaperGlass glass;
        void releaseGlass() {
            if (glass != null) glass.release();
            glass = null;
        }
        private float glassRadius;
        private boolean glassDark;

        void bindGlass(View row) {
            float corner = radius;
            if (glass != null && (!wallpaper || glassRadius != corner || glassDark != dark)) {
                glass.release();
                glass = null;
            }
            if (wallpaper && glass == null) {
                glassRadius = corner;
                glassDark = dark;
                glass = new WallpaperGlass(row, "page_cards", corner, dark);
            }
        }

        CardRowDrawable() {
            fillPaint.setStyle(Paint.Style.FILL);
            strokePaint.setStyle(Paint.Style.STROKE);
            dividerPaint.setStyle(Paint.Style.FILL);
        }

        void configure(int posType, float radius, float density, boolean dark, boolean wallpaper) {
            configure(posType, radius, density, dark, wallpaper, 0, DIVIDER_START_DP);
        }

        void configure(int posType, float radius, float density, boolean dark, boolean wallpaper, int insetH) {
            configure(posType, radius, density, dark, wallpaper, insetH, DIVIDER_START_DP);
        }

        void configure(int posType, float radius, float density, boolean dark, boolean wallpaper,
                       int insetH, int divStartDp) {
            float d = density > 0f ? density : 1f;
            int clampedInset = Math.max(0, insetH);
            if (this.posType == posType && this.radius == radius && this.density == d
                    && this.dark == dark && this.wallpaper == wallpaper
                    && this.insetH == clampedInset && this.divStartDp == divStartDp) {
                return;
            }
            this.posType = posType;
            this.radius = radius;
            this.density = d;
            this.dark = dark;
            this.wallpaper = wallpaper;
            this.insetH = clampedInset;
            this.divStartDp = divStartDp;

            int fillColor;
            if (dark) {
                fillColor = wallpaper ? 0xD91D1E22 : 0xFF1D1E22;
            } else {
                fillColor = wallpaper ? 0xE6FFFFFF : 0xFFFFFFFF;
            }
            fillPaint.setColor(fillColor);
            strokePaint.setStrokeWidth(0.6f * d);
            fillRadii = radiiFor(posType, radius);
            strokeRadii = radiiFor(posType, Math.max(0f, radius - strokePaint.getStrokeWidth() * 0.5f));
            strokePaint.setColor(dark ? 0x16FFFFFF : 0x0F000000);
            dividerPaint.setColor(dark ? 0x66000000 : 0x33000000);
            divStartPx = Math.round(divStartDp * d);
            divEndPx = Math.round(DIVIDER_END_DP * d);
            divHeightPx = Math.max(1, Math.round(0.5f * d));
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) {
                return;
            }
            int left = b.left + insetH;
            int right = b.right - insetH;
            if (right <= left) {
                return;
            }
            int save = canvas.save();
            canvas.clipRect(left, b.top, right, b.bottom);

            fillRect.set(left, b.top, right, b.bottom);
            fillPath.reset();
            fillPath.addRoundRect(fillRect, fillRadii, Path.Direction.CW);
            // Keep the optical edge beyond the clipped join between adjacent rows.
            if (glass != null) {
                float bleed = Math.max(radius, 24f * density);
                if (posType == POS_MIDDLE || posType == POS_BOTTOM) fillRect.top -= bleed;
                if (posType == POS_MIDDLE || posType == POS_TOP) fillRect.bottom += bleed;
            }
            if (glass == null || !glass.paint(canvas, fillRect, fillPath)) canvas.drawPath(fillPath, fillPaint);

            float sw = strokePaint.getStrokeWidth();
            float inset = sw * 0.5f;
            float seamPad = sw * 2f;
            float stTop = (posType == POS_MIDDLE || posType == POS_BOTTOM)
                    ? b.top - seamPad : b.top + inset;
            float stBottom = (posType == POS_TOP || posType == POS_MIDDLE)
                    ? b.bottom + seamPad : b.bottom - inset;
            strokeRect.set(left + inset, stTop, right - inset, stBottom);
            strokePath.reset();
            strokePath.addRoundRect(strokeRect, strokeRadii, Path.Direction.CW);
            canvas.drawPath(strokePath, strokePaint);
            canvas.restoreToCount(save);

            if (posType == POS_TOP || posType == POS_MIDDLE) {
                float divLeft = left + divStartPx;
                float divRight = Math.max(divLeft, right - divEndPx);
                canvas.drawRect(divLeft, b.bottom - divHeightPx, divRight, b.bottom, dividerPaint);
            }
        }

        @Override
        public void setAlpha(int alpha) {
            fillPaint.setAlpha(alpha);
            strokePaint.setAlpha(alpha);
            dividerPaint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
            fillPaint.setColorFilter(colorFilter);
            strokePaint.setColorFilter(colorFilter);
            dividerPaint.setColorFilter(colorFilter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }
}
