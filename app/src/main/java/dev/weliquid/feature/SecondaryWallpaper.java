package dev.weliquid.feature;

import android.app.Activity;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;
import java.util.IdentityHashMap;
import dev.weliquid.xposed.XC_MethodHook;
import dev.weliquid.xposed.XposedBridge;

import static dev.weliquid.feature.DiscoverPageCards.*;

/** Cards on non-preference screens, with optional full-screen wallpaper. */
final class SecondaryWallpaper implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    private static final int TAG = 0x7e0004c3;
    private static final int REMARK = 0x7f091d17, PERMISSIONS = 0x7f094cf7, PICKER = 0x7f095c1c;
    private static final int GROUP_LIST = 0x7f093516, PICKER_RESULTS = 0x7f095b2d;
    private static final int PICKER_SEARCH = 0x7f095c17, PICKER_INPUT = 0x7f091592;
    private static final int OPEN_IM_LIST = 0x7f095c18;
    static final int HALF_SCREEN_PANEL = 0x7f09358e;
    private static final int SEARCH_HEADER = 0x7f093c1c;
    private static final String CONTACT_SEARCH = "com.tencent.mm.plugin.fts.ui.FTSDetailUI";
    private static final int ACTION_BAR = 0x7f0900d5;
    private static final int HISTORY_SEARCH = 0x7f095b5b, FTS_SEARCH = 0x7f095b2f;
    private static final int MEDIA_TAGS = 0x7f0939ed, MEDIA_LABEL = 0x7f093a15;
    private static final int FINDER_HOST = 0x7f092456, FINDER_REFRESH = 0x7f09596d;
    private static final int MEDIA_TINT = -4;
    static final String SELECT_DATE = "com.tencent.mm.chatroom.ui.SelectDateUI";
    private static final String MEDIA_LIST = "com.tencent.mm.ui.chatting.gallery.MediaHistoryListUI";
    private static boolean historyDividerInstalled;
    private boolean historyCards;
    private boolean contactSearch;
    private static final int REMARK_ROW = 0x7f0939be, ROOM_ROW = 0x7f0937b0;
    private static final int PICKER_CARD_ROW = 0x7f0959b9, PICKER_HEADER = 0x7f0959ac;
    private static final int PICKER_SEARCH_SPACER = 0x7f0935e2;
    private static final int LABEL_SEARCH_ROW = 0x7f093c0c, SERVICE_CELL = 0x7f094558;
    private final View root;
    private final PageCard page;
    private final boolean pickerSheet;
    private boolean sheetBackdrop;
    private java.util.function.Function<View, Drawable> pickerFill;
    private static final int PICKER_FILL = -5;
    private final int directory;
    private View search, toolbar, searchFooter;
    private GlassAction voiceAction;
    private View editorPage;
    private final PageChrome editorBackdrop = new PageChrome();
    private long profileEntryUntil;
    private android.view.Window profileWindow;
    private final float dp;
    private final IdentityHashMap<View, Surface> surfaces = new IdentityHashMap<>();
    private ViewGroup list, searchResults;
    private ListView dividerOwner;
    private ListView clippedPosts;
    private Rect nativeClip, appliedClip;
    private final int[] location = new int[2];
    private Drawable nativeDivider, transparentDivider;
    private View edge;
    private java.lang.reflect.Field statusBack, statusFront;
    private int savedBack, savedFront;
    private boolean statusOwned;
    private boolean pass, dark, wallpaper;
    private View normalBar, editBar;
    private ViewTreeObserver observer;

    // WeChat's resource IDs belong to the host APK, outside this module's R.id.
    private static View findHostView(View parent, int hostId) {
        return parent.findViewById(hostId);
    }

    static boolean isChatHistory(String name) {
        return switch (name) {
            case "com.tencent.mm.ui.chatting.search.multi.FTSChattingConvMultiTabUI",
                    SELECT_DATE,
                    "com.tencent.mm.ui.chatting.gallery.AppBrandHistoryListUI",
                    MEDIA_LIST,
                    "com.tencent.mm.ui.chatting.gallery.MediaHistoryGalleryUI",
                    "com.tencent.mm.ui.chatting.gallery.EmojiHistoryListUI",
                    "com.tencent.mm.ui.chatting.gallery.FinderFeedHistoryListUI",
                    "com.tencent.mm.ui.chatting.history.MsgHistoryGalleryUI",
                    "com.tencent.mm.ui.chatting.history.person.MsgHistoryGalleryPersonRecommendUI" -> true;
            default -> false;
        };
    }

    static void attach(Activity activity) {
        String name = activity.getClass().getName();
        PageCard page = switch (name) {
            case "com.tencent.mm.plugin.fts.ui.FTSMainUI" -> PageCard.SEARCH;
            case CONTACT_SEARCH -> activity.getIntent() != null && activity.getIntent().getIntExtra("detail_type", 0) == -4
                    ? PageCard.SEARCH : null;
            case "com.tencent.mm.plugin.label.ui.ContactLabelManagerUI" -> PageCard.LABELS;
            case "com.tencent.mm.plugin.mall.ui.MallIndexUIv2", "com.tencent.mm.plugin.mall.ui.MallIndexUI" -> PageCard.SERVICES;
            case "com.tencent.mm.plugin.fav.ui.FavoriteIndexUI" -> PageCard.FAVORITES;
            case "com.tencent.mm.plugin.setting.ui.setting_new.SearchSettingsUI" -> PageCard.SETTINGS_SEARCH;
            case "com.tencent.mm.ui.AlbumUI" -> PageCard.ALBUM;
            case "com.tencent.mm.plugin.sns.ui.SnsUserUI" -> PageCard.PERSONAL_MOMENTS;
            case "com.tencent.mm.plugin.sns.ui.SnsMsgUIWithRelevance", "com.tencent.mm.plugin.sns.ui.SnsMsgUIWithAll",
                 "com.tencent.mm.plugin.sns.ui.SnsMsgUI" -> PageCard.INTERACTIONS;
            case "com.tencent.mm.ui.contact.ChatroomContactUI" -> PageCard.ROOMS;
            case "com.tencent.mm.ui.vas.VASCommonActivity",
                 "com.tencent.mm.plugin.profile.ui.mod.ContactAssembleModRemarkUI" -> PageCard.REMARK;
            case "com.tencent.mm.plugin.profile.ui.PermissionSettingUI",
                 "com.tencent.mm.plugin.profile.ui.PermissionSettingUI2" -> PageCard.PERMISSIONS;
            case "com.tencent.mm.ui.mvvm.MvvmContactListUI" -> isGroupPicker(activity) ? PageCard.START_GROUP : PageCard.RECOMMEND;
            case "com.tencent.mm.ui.contact.GroupCardSelectUI" -> PageCard.START_GROUP;
            case "com.tencent.mm.plugin.subapp.ui.friend.FMessageConversationUI" -> PageCard.REQUESTS;
            case "com.tencent.mm.plugin.brandservice.ui.BrandServiceIndexUI" -> PageCard.BRANDS;
            case "com.tencent.mm.plugin.brandservice.ui.EnterpriseBizContactListUI" -> PageCard.ENTERPRISE;
            case "com.tencent.mm.ui.contact.OpenIMAddressUI" -> PageCard.OPEN_IM;
            case "com.tencent.mm.ui.contact.OnlyChatContactMgrUI" -> PageCard.ONLY_CHAT;
            default -> isChatHistory(name) ? PageCard.CHAT_SEARCH : null;
        };
        if (activity.getWindow() == null || !"com.tencent.mm".equals(activity.getPackageName())) return;
        View root = activity.getWindow().getDecorView();
        if (page == null && findHostView(root, 0x7f09309d) == null && findHostView(root, 0x7f09655d) == null) return;
        SecondaryWallpaper controller = attachOnce(root, TAG, page);
        if (controller != null) controller.contactSearch = page == PageCard.SEARCH && CONTACT_SEARCH.equals(name);
        if (MEDIA_LIST.equals(name)) installHistoryDivider(activity.getClass().getClassLoader());
        if (controller != null && name.equals("com.tencent.mm.plugin.profile.ui.ContactInfoUI")) {
            controller.profileEntryUntil = android.os.SystemClock.uptimeMillis() + 600;
            controller.profileWindow = activity.getWindow();
        }
    }

    // 8.0.76 draws a 4dp rectangle after each result in an ItemDecoration,
    // independently of the backgrounds of the RecyclerView and its rows.
    private static void installHistoryDivider(ClassLoader loader) {
        if (historyDividerInstalled) return;
        try {
            Class<?> divider = Class.forName("com.tencent.mm.ui.chatting.presenter.p", false, loader);
            XposedBridge.hookAllMethods(divider, "onDraw", new XC_MethodHook() {
                @Override protected void beforeHookedMethod(MethodHookParam p) {
                    if (p.args.length == 3 && p.args[1] instanceof View results && results.getId() == 0x7f09368c
                            && results.getRootView().getTag(TAG) instanceof SecondaryWallpaper owner && owner.historyCards)
                        p.setResult(null);
                }
            });
            historyDividerInstalled = true;
        } catch (ClassNotFoundException | LinkageError | RuntimeException unavailable) {
            // Other versions may render dividers as ordinary child views.
        }
    }

    static void attachEmbedded(View root, PageCard page) {
        attachOnce(root, TAG, page);
    }

    static void attachPicker(View panel, boolean hasWallpaper) {
        attachPicker(panel, hasWallpaper, null);
    }

    static void attachPicker(View panel, boolean hasWallpaper, java.util.function.Function<View, Drawable> fill) {
        SecondaryWallpaper controller = attachOnce(panel, TAG, PageCard.START_GROUP);
        if (controller != null) {
            controller.sheetBackdrop = hasWallpaper;
            controller.pickerFill = fill;
        }
    }

    static boolean isGroupPickerPanel(View panel) {
        if (panel.getId() != HALF_SCREEN_PANEL) return false;
        if (findHostView(panel, GROUP_LIST) instanceof ListView) return true;
        // OpenIMSelectContactUI uses MMBaseSelectContactUI's ListView and a standalone input.
        if (findHostView(panel, OPEN_IM_LIST) instanceof ListView) {
            View input = findHostView(panel, PICKER_INPUT);
            return input != null && findHostView(input, 0x7f094a8b) != null;
        }
        View search = findHostView(panel, PICKER_SEARCH);
        return search != null && findHostView(search, PICKER_INPUT) != null
                && findHostView(panel, PICKER) instanceof ViewGroup;
    }

    private static SecondaryWallpaper attachOnce(View root, int tagId, PageCard page) {
        Object existing = root.getTag(tagId);
        if (existing != null) return existing instanceof SecondaryWallpaper controller ? controller : null;
        SecondaryWallpaper controller = new SecondaryWallpaper(root, page);
        root.setTag(tagId, controller);
        return controller;
    }

    private static boolean isGroupPicker(Activity activity) {
        android.content.Intent intent = activity.getIntent();
        return intent != null && (intent.getIntExtra("scene", -1) == 7
                || intent.getBooleanExtra("KShowSelectExistChatroom", false));
    }

    private SecondaryWallpaper(View root, PageCard page) {
        this.page = page;
        pickerSheet = page == PageCard.START_GROUP && root.getId() == HALF_SCREEN_PANEL;
        directory = page == null ? 0 : switch (page) {
            case SEARCH -> SEARCH_HEADER;
            case CHAT_SEARCH -> ACTION_BAR;
            case LABELS -> 0x7f093bf5;
            case SERVICES -> 0x7f09455a;
            case FAVORITES -> 0x7f09204c;
            case SETTINGS_SEARCH -> 0x7f095b1c;
            case ALBUM -> 0x7f09035d;
            case PERSONAL_MOMENTS -> 0x7f0961d9;
            case INTERACTIONS -> 0x7f0961b9;
            case REMARK -> REMARK;
            case PERMISSIONS -> PERMISSIONS;
            case START_GROUP, RECOMMEND -> PICKER;
            case REQUESTS -> 0x7f093163;
            case BRANDS, ENTERPRISE -> 0x7f093e52;
            case OPEN_IM, ROOMS -> 0x7f090266;
            case ONLY_CHAT -> 0x7f09467e;
            default -> 0;
        };
        this.root = root;
        dp = root.getResources().getDisplayMetrics().density;
        root.addOnAttachStateChangeListener(this);
        if (root.isAttachedToWindow()) onViewAttachedToWindow(root);
    }

    @Override public void onViewAttachedToWindow(View v) {
        observer = root.getViewTreeObserver();
        observer.addOnPreDrawListener(this);
        edge = findHostView(root, 0x7f09309d);
        if (edge == null) {
            View swipe = findHostView(root, 0x7f09655d);
            if (swipe instanceof ViewGroup group && group.getChildCount() > 0) edge = group.getChildAt(0);
        }
        if (edge != null) {
            // 8.0.76 draws one of these two colors before/after its children.
            // Keep the native inset, strategy and system icon appearance intact.
            Class<?> type = edge.getClass();
            if (!type.getName().equals("com.tencent.mm.ui.statusbar.DrawStatusBarFrameLayout")) type = type.getSuperclass();
            if (type == null || !type.getName().equals("com.tencent.mm.ui.statusbar.DrawStatusBarFrameLayout")) return;
            try {
                var back = type.getDeclaredField("i");
                var front = type.getDeclaredField("m");
                if (back.getType() != int.class || front.getType() != int.class
                        || type.getDeclaredField("g").getType() != android.graphics.Paint.class
                        || type.getDeclaredField("n").getType() != boolean.class) return;
                back.setAccessible(true);
                front.setAccessible(true);
                statusBack = back;
                statusFront = front;
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
    }

    @Override public void onViewDetachedFromWindow(View v) {
        if (observer != null && observer.isAlive()) observer.removeOnPreDrawListener(this);
        observer = null;
        restore();
        edge = null;
        statusBack = statusFront = null;
        searchFooter = null;
        searchResults = null;
        list = null;
    }

    private void status(boolean active) {
        if (edge == null || statusBack == null || (!active && !statusOwned)) return;
        try {
            int back = statusBack.getInt(edge), front = statusFront.getInt(edge);
            if (active) {
                if (statusOwned && back == 0 && front == 0) return;
                if (!statusOwned || back != 0) savedBack = back;
                if (!statusOwned || front != 0) savedFront = front;
            }
            if (active || back == 0) statusBack.setInt(edge, active ? 0 : savedBack);
            if (active || front == 0) statusFront.setInt(edge, active ? 0 : savedFront);
            statusOwned = active;
            edge.invalidate();
        } catch (IllegalAccessException | RuntimeException ignored) { statusBack = null; }
    }

    private void restore() {
        historyCards = false;
        restorePostClip();
        if (voiceAction != null) voiceAction.restore();
        voiceAction = null;
        status(false);
        setEditorPage(null);
        listDivider(null);
        surfaces.forEach((v, s) -> s.restore(v));
        surfaces.clear();
    }

    @Override public boolean onPreDraw() {
        View image = pickerSheet ? null : WallpaperUnderlay.find(root);
        wallpaper = image != null && !HomeWallpaperFeature.OVERLAY_TAG.equals(image.getTag());
        status(wallpaper && GlobalBackgroundFeature.transparentStatusBar());
        dark = SettingsTheme.isDark(root.getContext());
        if (page == PageCard.ADD_FRIEND) {
            pass = !pass;
            if (wallpaper) {
                clear(findHostView(root, 0x7f096d9a));
                clear(findHostView(root, 0x7f096d87));
                clear(findHostView(root, 0x7f093c87));
                clear(findHostView(root, 0x7f0900da));
            }
            releaseUnused();
            return true;
        }
        // VAS hosts many unrelated pages. Match the contact remark form before styling its controls.
        if (directory == REMARK && (list == null || !list.isAttachedToWindow() || !list.isShown())) {
            View form = findHostView(root, REMARK);
            if (!(form instanceof ViewGroup group) || !form.isShown() || !(form.getParent() instanceof View column)
                    || findHostView(column, 0x7f09691f) == null || findHostView(column, 0x7f090a71) == null) {
                setEditorPage(null);
                if (!surfaces.isEmpty()) {
                    surfaces.forEach((view, surface) -> surface.restore(view));
                    surfaces.clear();
                }
                list = null;
                return true;
            }
            list = group;
        }
        // ContactInfoUI can reset the edge wrapper after the first insets dispatch.
        // Reuse the coordinator's saved colors and respect three-button navigation.
        if (wallpaper && profileEntryUntil != 0) {
            if (android.os.SystemClock.uptimeMillis() > profileEntryUntil) {
                profileEntryUntil = 0;
                profileWindow = null;
            } else SystemBarsCoordinator.recheckProfileBottom(profileWindow, edge);
        }
        if (directory == 0) return true;
        if (list == null || !list.isAttachedToWindow()) {
            View found = findHostView(root, contactSearch ? 0x7f095b72 : directory);
            if (found == null && pickerSheet) found = findHostView(root, OPEN_IM_LIST);
            if (found == null && page == PageCard.START_GROUP) found = findHostView(root, GROUP_LIST);
            list = found instanceof ViewGroup group ? group : null;
            if (list != null) {
                toolbar = findHostView(root, ACTION_BAR);
                if (directory == PICKER) {
                    View results = findHostView(root, PICKER_RESULTS);
                    searchResults = results instanceof ViewGroup rows ? rows : null;
                }
                if (directory == 0x7f09467e) {
                    search = findHostView(root, 0x7f095b59);
                    normalBar = findHostView(root, 0x7f094720);
                }
            }
        }
        pass = !pass;
        if (page == PageCard.SEARCH) searchBottom();
        boolean cards = page.enabled() && switch (page) {
            case SERVICES, FAVORITES, ALBUM -> isMeEnabled();
            case PERMISSIONS, SETTINGS_SEARCH -> isSettingsEnabled();
            case SEARCH, CHAT_SEARCH, INTERACTIONS, PERSONAL_MOMENTS -> true;
            default -> isContactsEnabled();
        };
        if (contactSearch || page == PageCard.FAVORITES || page == PageCard.START_GROUP) {
            listDivider(cards && list instanceof ListView lv && lv.isShown() ? lv : null);
        }
        if (clippedPosts != null && (!cards || clippedPosts != list || !clippedPosts.isShown())) restorePostClip();
        historyCards = page == PageCard.CHAT_SEARCH && cards;
        if (contactSearch) {
            contactSearchPage(cards);
        } else if (page == PageCard.CHAT_SEARCH && (cards || wallpaper)) {
            if (wallpaper) historySearch(cards);
            historyPage(cards);
        } else if (page == PageCard.PERMISSIONS && cards) {
            // The first group stays visible when Chats Only hides the switch group.
            clearPermissionRow(root, 0x7f0961d7, 0x7f0961d1);
            if (list != null && list.isShown()) clearPermissionRow(list, 0x7f094cfa, 0x7f094cf9);
        } else if (directory == PICKER && list != null && (cards || wallpaper || sheetBackdrop)) {
            picker(cards);
        } else if (list != null && list.isShown() && (cards || wallpaper)) {
            if (page == PageCard.SEARCH) searchPage(cards);
            else if (directory == REMARK) remarkForm(cards);
            else if (page == PageCard.SETTINGS_SEARCH) {
                if (wallpaper && cards && findHostView(list, 0x7f091bf2) != null) style(list, POS_SOLO, 0, 0, 0);
            }
            else if (page == PageCard.ALBUM) albumTabs(cards);
            else if (page == PageCard.PERSONAL_MOMENTS) personalMoments(cards);
            else if (page == PageCard.FAVORITES) favoriteRows(cards);
            else if (page == PageCard.INTERACTIONS) interactionRows(cards);
            else if (page == PageCard.ROOMS) roomRows(cards);
            else if (page == PageCard.LABELS) labelRows(cards);
            else if (page == PageCard.SERVICES) serviceRows(cards);
            else if (page != PageCard.PERMISSIONS) directoryRows(cards);
        }
        if (editorPage != null && !wallpaper) setEditorPage(null);
        releaseUnused();
        return true;
    }

    private void albumTabs(boolean cards) {
        if (!cards) return;
        // DoubleTabView animates the indicator by translation. Keep its layout slot.
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            if (child instanceof android.widget.ImageView && child.getHeight() <= 5 * dp) {
                style(child, -2, 0, 0, 0);
                if (child.getAlpha() != 0f) child.setAlpha(0f);
            } else if (wallpaper && child instanceof ViewGroup labels) {
                clear(labels);
                for (int j = 0; j < labels.getChildCount(); j++) clear(labels.getChildAt(j));
            }
        }
        if (wallpaper) style(list, POS_SOLO, Math.round(8 * dp), 0, 0);
    }

    private void personalMoments(boolean cards) {
        if (!(list instanceof ListView posts)) return;
        if (cards && wallpaper) momentYear(posts);
        else restorePostClip();
        pageBackground(list);
        if (wallpaper) {
            for (View v = list; v.getParent() instanceof View parent && parent != root; v = parent) {
                clear(parent);
                if (parent.getId() == android.R.id.content) break;
            }
        }
        int firstPost = posts.getHeaderViewsCount();
        int end = posts.getAdapter() == null ? 0 : posts.getAdapter().getCount() - posts.getFooterViewsCount();
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            int position = posts.getFirstVisiblePosition() + i;
            if (position < firstPost || position >= end) {
                if (wallpaper) {
                    clear(row);
                    View header = findHostView(row, 0x7f09617c);
                    if (header instanceof ViewGroup group) {
                        // ListView wraps the native SnsHeader in an extra full-width frame.
                        for (View current = group; current != row && current.getParent() instanceof View parent;
                             current = parent) clear(current);
                        for (int j = 0; j < group.getChildCount(); j++) {
                            View child = group.getChildAt(j);
                            if (child instanceof ViewGroup && (child.getId() == View.NO_ID
                                    || child.getId() == 0x7f0961c8 || child.getId() == 0x7f096169
                                    || child.getId() == 0x7f096212)) clear(child);
                        }
                    }
                    View loader = findHostView(row, 0x7f094154);
                    if (loader != null && loader.getParent() instanceof View holder) clear(holder);
                }
                continue;
            }
            if (row instanceof ViewGroup group) momentPanels(group, cards, 0);
        }
    }

    private void restorePostClip() {
        if (clippedPosts == null) return;
        clippedPosts.setClipBounds(nativeClip);
        clippedPosts = null;
        appliedClip = nativeClip = null;
    }

    private void momentYear(ListView posts) {
        View year = findHostView(root, 0x7f09624e);
        if (year == null || !year.isShown() || year.getAlpha() == 0 || year.getHeight() <= 0) {
            restorePostClip();
            return;
        }
        clear(findHostView(year, 0x7f09624d));
        style(year, POS_SOLO, Math.round(8 * dp), 0, 0);
        // The floating year follows the toolbar. Clip painted posts without changing
        // ListView padding, which would move the scroll anchor during the transition.
        year.getLocationInWindow(location);
        int bottom = location[1] + year.getHeight();
        posts.getLocationInWindow(location);
        int top = bottom - location[1];
        if (top <= 0 || top >= posts.getHeight()) {
            restorePostClip();
            return;
        }
        if (clippedPosts == null) {
            clippedPosts = posts;
            nativeClip = posts.getClipBounds();
        }
        int left = nativeClip == null ? 0 : nativeClip.left;
        int right = nativeClip == null ? posts.getWidth() : nativeClip.right;
        int end = nativeClip == null ? posts.getHeight() : nativeClip.bottom;
        if (nativeClip != null) top = Math.min(end, Math.max(nativeClip.top, top));
        if (appliedClip != null && appliedClip.top == top && appliedClip.right == right && appliedClip.bottom == end) return;
        appliedClip = new Rect(left, top, right, end);
        posts.setClipBounds(appliedClip);
    }

    // One adapter item can contain the privacy notice, year and several posts. Descend
    // through those wrappers and put glass on the compact post containers only.
    private void momentPanels(ViewGroup row, boolean cards, int depth) {
        boolean fullWidth = row.getWidth() >= list.getWidth() * .98f;
        boolean compact = row.getHeight() <= 164 * dp;
        boolean heading = cards && compact && momentHeading(row, 0);
        boolean post = cards && compact && !heading && row.getHeight() >= 48 * dp && row.getChildCount() != 0;
        if (post) {
            int top = Math.round(3 * dp), bottom = top;
            for (int i = 0; i < row.getChildCount(); i++) {
                View content = row.getChildAt(i);
                if (content.getVisibility() != View.VISIBLE) continue;
                top = Math.min(top, Math.max(0, content.getTop()));
                bottom = Math.min(bottom, Math.max(0, row.getHeight() - content.getBottom()));
            }
            style(row, POS_SOLO, fullWidth ? Math.round(8 * dp) : 0, top, bottom);
        } else if (depth == 0 || row.getWidth() >= list.getWidth() * .6f || neutralPanel(row)) clear(row);
        if (depth >= 6) return;
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE || child.getWidth() < list.getWidth() * .42f) continue;
            if (child instanceof ViewGroup panel) {
                momentPanels(panel, cards && !post && !heading, depth + 1);
            } else if (child instanceof android.widget.TextView && neutralPanel(child)) clear(child);
        }
    }

    private boolean momentHeading(ViewGroup group, int depth) {
        for (int i = 0; i < group.getChildCount(); i++) {
            View child = group.getChildAt(i);
            if (child.getVisibility() != View.VISIBLE) continue;
            if (child instanceof ViewGroup nested && depth < 4 && momentHeading(nested, depth + 1)) return true;
            if (!(child instanceof android.widget.TextView label)) continue;
            CharSequence text = label.getText();
            if (text == null || text.length() > 32) continue;
            if (text.length() == 5 && text.charAt(4) == '年' && Character.isDigit(text.charAt(0))
                    || text.toString().startsWith("仅对朋友展示") || "前往设置".contentEquals(text)) {
                return true;
            }
        }
        return false;
    }

    private static boolean neutralPanel(View view) {
        Drawable background = view.getBackground();
        if (!(background instanceof ColorDrawable color)) return false;
        int c = color.getColor();
        return ((c >>> 16) & 255) == (c & 255) && ((c >>> 8) & 255) == (c & 255);
    }

    private void clearPermissionRow(View parent, int labelId, int controlId) {
        View control = findHostView(parent, controlId);
        if (control != null && control.getParent() instanceof View box && box.getId() == View.NO_ID) clear(box);
        clear(findHostView(parent, labelId));
    }

    private void listDivider(ListView target) {
        if (dividerOwner == target && (target == null || target.getDivider() == transparentDivider)) return;
        if (dividerOwner != null && dividerOwner.getDivider() == transparentDivider) {
            int height = dividerOwner.getDividerHeight();
            dividerOwner.setDivider(nativeDivider);
            dividerOwner.setDividerHeight(height);
        }
        dividerOwner = target;
        nativeDivider = target == null ? null : target.getDivider();
        if (nativeDivider != null) {
            int height = target.getDividerHeight();
            transparentDivider = new ColorDrawable(0);
            target.setDivider(transparentDivider);
            target.setDividerHeight(height);
        }
    }

    private void favoriteRows(boolean cards) {
        pageBackground(list);
        if (!cards) return;
        if (search == null || !search.isAttachedToWindow()) search = findHostView(root, 0x7f093cd7);
        if (wallpaper && search != null && search.isShown()) {
            clear(search);
            style(findHostView(search, 0x7f095978), POS_SOLO, 0, 0, 0);
            style(findHostView(search, 0x7f0940a8), POS_SOLO, 0, 0, 0);
        }
        int gap = Math.round(3 * dp);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            // Text, media, files and links share a selection checkbox and a sibling content panel.
            View check = findHostView(row, 0x7f091fa3);
            if (check != null && check.getParent() instanceof ViewGroup shell && shell.getChildCount() == 2
                    && shell.getChildAt(0) == check && shell.getChildAt(1) instanceof ViewGroup body) {
                clear(row);
                if (shell != row) clear(shell);
                style(body, POS_SOLO, 0, gap, gap);
            } else {
                View categories = findHostView(row, 0x7f0969d8);
                if (categories == null) continue;
                if (row != categories) clear(row);
                style(categories, POS_SOLO, 0, 0, 0);
            }
        }
    }

    private void interactionRows(boolean cards) {
        pageBackground(list);
        if (!cards) return;
        int inset = Math.round(8 * dp), gap = Math.round(3 * dp);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            View avatar = findHostView(row, 0x7f0961b4);
            if (avatar == null || !(avatar.getParent() instanceof ViewGroup message)) continue;
            View name = findHostView(message, 0x7f0961bc);
            if (name == null) continue;
            View body = name;
            while (body.getParent() instanceof View parent && parent != message) body = parent;
            if (body != name) clear(body);
            if (message != row) clear(message);
            style(row, POS_SOLO, inset, gap, gap);
        }
    }

    private void releaseUnused() {
        var it = surfaces.entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            if (e.getValue().seen == pass) continue;
            e.getValue().restore(e.getKey());
            it.remove();
        }
    }

    private void searchBottom() {
        // The fade and its solid continuation are siblings of the voice button.
        if (searchFooter == null || !searchFooter.isAttachedToWindow()) {
            searchFooter = findHostView(root, 0x7f093284);
        }
        View voice = searchFooter != null && page.enabled() ? findHostView(searchFooter, 0x7f096332) : null;
        voiceAction = GlassAction.sync(voiceAction, voice, dark);
        if (!wallpaper) return;
        if (searchFooter != null && searchFooter.isShown()) {
            clear(findHostView(searchFooter, 0x7f0969e8));
            clear(findHostView(searchFooter, 0x7f09072e));
        }
        // HyperOS draws this decor child over the full-height wallpaper.
        WindowInsets insets = root.getRootWindowInsets();
        if (insets != null && !insets.isVisible(WindowInsets.Type.ime())
                && insets.getInsets(WindowInsets.Type.tappableElement()).bottom == 0) {
            hideSpacer(root.findViewById(android.R.id.navigationBarBackground));
        }
    }

    private void contactSearchPage(boolean cards) {
        // FTSDetailUI mounts the editor in the action bar. The empty label and
        // results ListView are full-screen siblings, only one of which is shown.
        if (search == null || !search.isAttachedToWindow()) search = findHostView(root, FTS_SEARCH);
        if (wallpaper && search != null) {
            for (View v = search; v.getParent() instanceof View parent && parent != root; v = parent) {
                if (parent.getHeight() > 120 * dp) break;
                clear(parent);
            }
            if (cards) style(search, POS_SOLO, 0, 0, 0);
        }
        if (list == null) return;
        if (wallpaper && list.getParent() instanceof View frame) clear(frame);
        if (list.isShown()) {
            if (cards) {
                searchResults = list;
                searchResultRows();
            } else if (wallpaper) clear(list);
            return;
        }
        View empty = findHostView(root, 0x7f094cc1);
        if (empty == null || !empty.isShown()) return;
        android.widget.EditText editor = searchEditor(search);
        if (editor != null && editor.getText().length() == 0) {
            style(empty, -2, 0, 0, 0);
            if (empty.getAlpha() != 0) empty.setAlpha(0);
        } else if (wallpaper) clear(empty);
    }

    private static android.widget.EditText searchEditor(View view) {
        if (view instanceof android.widget.EditText field) return field;
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                var field = searchEditor(group.getChildAt(i));
                if (field != null) return field;
            }
        }
        return null;
    }

    private void searchPage(boolean cards) {
        View input = findHostView(list, 0x7f095b3b);
        if (input == null) return;
        if (wallpaper) {
            for (View v = input; v != list && v.getParent() instanceof View parent; v = parent) clear(parent);
            if (cards) style(input, POS_SOLO, 0, 0, 0);
        }
        if (!cards) return;
        searchResultRows();
        if (search == null || !search.isAttachedToWindow()) search = findHostView(root, 0x7f0932b3);
        if (!(search instanceof ViewGroup history) || !history.isShown()) return;
        for (int i = 0; i < history.getChildCount(); i++) {
            View row = history.getChildAt(i);
            if (findHostView(row, 0x7f093684) != null) style(row, POS_SOLO, Math.round(8 * dp), 0, 0);
        }
    }

    private static final int DATE_YEAR = 0x7f094e24, DATE_MONTH = 0x7f094e27;

    // SelectDateUI inserts its own title into a generic two-column option picker.
    // Identify that header as well as both wheels before styling the dialog.
    static ViewGroup chatDatePanel(View decor) {
        View header = findHostView(decor, 0x7f094e26);
        if (header == null || !(header.getParent() instanceof ViewGroup panel)
                || !(findHostView(header, 0x7f09182e) instanceof TextView)) return null;
        View year = findHostView(panel, DATE_YEAR);
        View month = findHostView(panel, DATE_MONTH);
        if (year == null || month == null || year.getVisibility() != View.VISIBLE || month.getVisibility() != View.VISIBLE
                || findHostView(panel, 0x7f094e2a) == null || !PageCard.CHAT_SEARCH.enabled()) return null;
        return panel;
    }

    // CustomOptionPickNew gives each WheelView its own solid fill. The wheel
    // draws the selected row dividers and fading digits separately in onDraw.
    static void chatDateBackgrounds(ViewGroup panel, java.util.function.Consumer<View> clear) {
        visitWheel(findHostView(panel, DATE_YEAR), clear);
        visitWheel(findHostView(panel, DATE_MONTH), clear);
    }

    private static void visitWheel(View view, java.util.function.Consumer<View> clear) {
        if (view == null) return;
        if (neutralPanel(view)) clear.accept(view);
        if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) visitWheel(group.getChildAt(i), clear);
        }
    }

    private void historySearch(boolean cards) {
        // Category results mount ActionBarSearchView after the options menu opens.
        // The initial history page uses FTSSearchView instead.
        View bar = list;
        View input = bar == null ? null : findHostView(bar, HISTORY_SEARCH);
        if (bar != null && (input == null || !input.isShown())) input = findHostView(bar, FTS_SEARCH);
        if (input == null || !input.isShown()) {
            bar = findHostView(root, 0x7f090151);
            if (bar == null || !bar.isShown()) return;
            input = findHostView(bar, HISTORY_SEARCH);
        }
        if (input == null || !input.isShown()) return;
        for (View v = input; v != bar && v.getParent() instanceof View parent; v = parent) {
            if (parent.getBackground() instanceof NativeTopBarCards.Dressing) break;
            clear(parent);
        }
        if (wallpaper && bar.getParent() instanceof View parent && neutralPanel(parent)) clear(parent);
        if (cards) style(input, POS_SOLO, 0, 0, 0);
    }

    private void historyPage(boolean cards) {
        View categories = findHostView(root, 0x7f093298);
        if (categories != null && categories.getParent() instanceof View container) {
            pageBackground(container);
            if (categories.isShown()) {
                clear(categories);
                View grid = findHostView(categories, 0x7f09329e);
                if (grid instanceof ViewGroup cells) historyRows(cells, cards, true);
            }
            View results = findHostView(container, 0x7f093299);
            if (results != null && results.isShown()) historyResults(results, cards, 0);
            return;
        }
        View month = findHostView(root, 0x7f096a44);
        if (month != null && month.getParent() instanceof ViewGroup calendar) {
            pageBackground(calendar);
            for (int i = 0; i < calendar.getChildCount(); i++) {
                View child = calendar.getChildAt(i);
                if (!child.isShown()) continue;
                if (child == month || child.getId() == 0x7f095089) {
                    if (cards) style(child, POS_SOLO, 0, 0, 0);
                    else clear(child);
                } else if (child instanceof ViewGroup) clear(child);
            }
            return;
        }
        View content = findHostView(root, 0x7f09160c);
        if (content == null) content = findHostView(root, 0x7f097309);
        if (content != null) historyResults(content, cards, 0);
    }

    // Each attached tab owns a separate result list, often with the same resource ID.
    // Stop at lists and Compose hosts so thumbnails and selection overlays stay native.
    private void historyResults(View panel, boolean cards, int depth) {
        if (!panel.isShown() || depth > 8) return;
        switch (panel.getId()) {
            case MEDIA_TAGS -> {
                if (wallpaper && cards && panel instanceof ViewGroup tags) {
                    clear(tags);
                    for (int i = 0; i < tags.getChildCount(); i++) {
                        View tag = tags.getChildAt(i);
                        if (!tag.isShown()) continue;
                        View label = findHostView(tag, MEDIA_LABEL);
                        if (label instanceof TextView && label.getParent() instanceof ViewGroup chip)
                            mediaSearchControl(chip, label);
                    }
                }
                return;
            }
            case 0x7f0939eb -> {
                if (wallpaper && cards) mediaSearchControl(panel, findHostView(panel, 0x7f0939ec));
                return;
            }
            case 0x7f09329a, 0x7f09489d, 0x7f093276 -> {
                if (cards) style(panel, POS_SOLO, 0, 0, 0);
                return;
            }
            case 0x7f09329d, 0x7f09368c, 0x7f0956c7 -> {
                if (panel instanceof ViewGroup rows) historyRows(rows, cards, false);
                return;
            }
        }
        if (!(panel instanceof ViewGroup group)) return;
        if (depth == 0) pageBackground(group);
        // FinderConvSearchFeedFragment paints a gradient drawable on the frame
        // around FinderRefreshLayout, underneath both columns and their gutters.
        else if (group.getId() == FINDER_HOST || group.getId() == FINDER_REFRESH
                || group.getParent() instanceof View parent && parent.getId() == FINDER_HOST
                || neutralPanel(group)) clear(group);
        for (int i = 0; i < group.getChildCount(); i++) historyResults(group.getChildAt(i), cards, depth + 1);
    }

    private void mediaSearchControl(View control, View label) {
        style(control, POS_SOLO, 0, 0, 0);
        if (!(label instanceof TextView) || !(label.getParent() instanceof ViewGroup line)) return;
        style(label, MEDIA_TINT, 0, 0, 0);
        if (line.getChildAt(0) instanceof ImageView icon) style(icon, MEDIA_TINT, 0, 0, 0);
    }

    private void historyRows(ViewGroup rows, boolean cards, boolean categories) {
        clear(rows);
        int gap = Math.round(2 * dp);
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            if (!row.isShown() || row instanceof ImageView) continue;
            if (row.getHeight() < 32 * dp) {
                if (neutralPanel(row)) clear(row);
                continue;
            }
            boolean tile = categories || row.getWidth() < rows.getWidth() * .7f;
            if (!categories && !(row instanceof ViewGroup)) continue;
            // A photo fills its entire grid cell. Only the list canvas behind it needs clearing.
            if (tile && rows.getId() == 0x7f09368c) continue;
            if (!categories && row instanceof ViewGroup body) clearHistoryPanels(body, 0);
            if (cards) style(row, POS_SOLO, tile ? gap : Math.round(8 * dp), gap, gap);
            else if (neutralPanel(row)) clear(row);
        }
    }

    private void clearHistoryPanels(ViewGroup body, int depth) {
        for (int i = 0; i < body.getChildCount(); i++) {
            View child = body.getChildAt(i);
            if (!child.isShown()) continue;
            if (child.getId() == 0x7f093290 || child.getId() == 0x7f093295) {
                clear(child);
                continue;
            }
            if (!(child instanceof ViewGroup panel) || child.getWidth() < body.getWidth() * .6f) continue;
            // Wide inner row backgrounds include state lists and rounded shapes.
            // Leave image views, icon frames and thumbnail overlays alone.
            if (neutralPanel(child) || child.getWidth() >= body.getWidth() * .9f
                    && (depth == 0 || child.getHeight() >= body.getHeight() * .9f)) clear(child);
            if (depth < 3) clearHistoryPanels(panel, depth + 1);
        }
    }

    private void searchResultRows() {
        if (searchResults == null || !searchResults.isAttachedToWindow()) {
            View found = findHostView(root, 0x7f095b72);
            searchResults = found instanceof ViewGroup group ? group : null;
        }
        if (searchResults == null || !searchResults.isShown()) return;
        pageBackground(searchResults);
        int inset = Math.round(9 * dp), gap = Math.round(2 * dp);
        for (int i = 0; i < searchResults.getChildCount(); i++) {
            View row = searchResults.getChildAt(i);
            if (!row.isShown()) continue;
            View suggestions = findHostView(row, 0x7f09573e);
            if (suggestions instanceof ViewGroup items) {
                clearResultPanels(row, 0);
                for (int j = 0; j < items.getChildCount(); j++) {
                    View item = items.getChildAt(j);
                    if (item.isShown() && findHostView(item, 0x7f09573f) != null)
                        style(item, POS_SOLO, inset, gap, gap);
                }
                continue;
            }
            View result = findHostView(row, 0x7f095b55);
            View account = findHostView(row, 0x7f095b2c);
            if (result == null && account == null && !(contactSearch && row instanceof ViewGroup
                    && row.getHeight() >= 48 * dp)) continue;
            clearResultPanels(row, 0);
            // A section heading has the same content ID as a result row.
            if (findHostView(row, 0x7f093633) != null) continue;
            View separator = findHostView(row, 0x7f095b2b);
            int top = separator != null && separator.isShown() ? separator.getHeight() : 0;
            style(row, POS_SOLO, inset, top + gap, gap);
        }
    }

    private void clearResultPanels(View view, int depth) {
        if (view instanceof ViewGroup group) {
            Surface surface = surfaces.get(view);
            if (surface == null || surface.card == null) clear(view);
            if (depth < 4) {
                for (int i = 0; i < group.getChildCount(); i++)
                    clearResultPanels(group.getChildAt(i), depth + 1);
            }
        } else if (view.getClass() == View.class && view.getHeight() <= 9 * dp) {
            hideSpacer(view);
        }
    }

    private void setEditorPage(View pageRoot) {
        if (editorPage != null && pageRoot != editorPage) editorBackdrop.restore(editorPage);
        editorPage = pageRoot;
        if (editorPage != null) editorBackdrop.apply(editorPage, 0, true);
    }

    private void remarkForm(boolean cards) {
        if (wallpaper) {
            // VAS keeps the previous fragment visible during a slide. Paint on the
            // editor's own swipe page, and resolve its toolbar inside that page.
            View pageRoot = list;
            while (pageRoot.getId() != 0x7f09655d && pageRoot.getParent() instanceof View parent && parent != root) {
                if (parent.findViewById(0x7f0959b3) != null) break;
                pageRoot = parent;
            }
            setEditorPage(pageRoot == list ? null : pageRoot);
            if (editorPage != null) {
                for (View v = list; v.getParent() instanceof View parent && parent != editorPage; v = parent) clear(parent);
                clear(findHostView(editorPage, 0x7f096d9a));
                clear(findHostView(editorPage, 0x7f096d87));
                clear(findHostView(editorPage, 0x7f093c87));
                clear(findHostView(editorPage, 0x7f0900da));
                clear(findHostView(editorPage, ACTION_BAR));
            }
        }
        if (!cards) return;
        pageBackground(list);
        int gap = Math.round(2 * dp);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (row.getId() != REMARK_ROW) continue;
            clear(findHostView(row, 0x7f0959b1));
            View fields = findHostView(row, 0x7f095755);
            if (fields instanceof ViewGroup group) clearEditorFields(group, 3);
            style(row, POS_SOLO, 0, gap, gap);
        }
    }

    private void clearEditorFields(ViewGroup fields, int depth) {
        clear(fields);
        if (depth == 0) return;
        for (int i = 0; i < fields.getChildCount(); i++) {
            View child = fields.getChildAt(i);
            if (child instanceof ViewGroup group && (child.getWidth() >= list.getWidth() / 2
                    || findHostView(group, 0x7f091555) != null)) clearEditorFields(group, depth - 1);
            else if (child instanceof android.widget.EditText && child.getWidth() >= list.getWidth() / 2) clear(child);
        }
    }

    private void picker(boolean cards) {
        if (wallpaper || sheetBackdrop) clearDirectoryChrome();
        if (list.getId() == GROUP_LIST) {
            pickerBackground(list);
            if (cards) existingGroupRows();
            return;
        }
        if (!cards && !sheetBackdrop) return;
        if (sheetBackdrop && list.getParent() instanceof ViewGroup container) {
            // Only remove the backing of the selection bar, footer and empty state.
            for (int i = 0; i < container.getChildCount(); i++) {
                View child = container.getChildAt(i);
                switch (child.getId()) {
                    case 0x7f095c73, 0x7f0931d1, 0x7f094cc1 -> clear(child);
                }
            }
        }
        if (search == null || !search.isAttachedToWindow()) {
            search = findHostView(root, list.getId() == OPEN_IM_LIST ? PICKER_INPUT : PICKER_SEARCH);
        }
        if ((wallpaper || sheetBackdrop) && search != null) {
            clear(search);
            View field = findHostView(search, 0x7f094a8b);
            if (field != null) {
                for (View v = field; v.getParent() instanceof View parent && parent != search; v = parent) clear(parent);
                style(field, POS_SOLO, 0, 0, 0);
            }
        }
        if (pickerSheet && (searchResults == null || !searchResults.isAttachedToWindow()) && list.getId() == PICKER) {
            View results = findHostView(root, PICKER_RESULTS);
            if (results instanceof ViewGroup rows) searchResults = rows;
        }
        if (list.isShown()) pickerRows(list);
        if (searchResults != null && searchResults.isShown()) pickerRows(searchResults);
    }

    private void existingGroupRows() {
        int inset = Math.round(9 * dp), gap = Math.round(2 * dp);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            View name = findHostView(row, 0x7f093515);
            if (name == null || findHostView(row, 0x7f093512) == null) continue;
            // The divider is on the name/count column, next to the avatar and checkbox.
            for (View v = name; v.getParent() instanceof View parent && parent != row; v = parent) clear(parent);
            style(row, POS_SOLO, inset, gap, gap);
        }
    }

    private void pickerBackground(ViewGroup rows) {
        if (sheetBackdrop && pickerFill != null) style(rows, PICKER_FILL, 0, 0, 0);
        else pageBackground(rows);
    }

    private void pickerRows(ViewGroup rows) {
        int inset = Math.round(9 * dp), gap = Math.round(2 * dp);
        pickerBackground(rows);
        for (int i = 0; i < rows.getChildCount(); i++) {
            View row = rows.getChildAt(i);
            // The floating search field has a separate scrolling placeholder. ListView
            // detaches this header offscreen and WeChat repaints it when it returns.
            View spacer = findHostView(row, PICKER_SEARCH_SPACER);
            if (spacer != null) {
                if (wallpaper || sheetBackdrop) {
                    clear(spacer);
                    for (View v = spacer; v != row && v.getParent() instanceof View parent; v = parent) clear(parent);
                }
                continue;
            }
            clear(findHostView(row, 0x7f095fb2));
            clear(findHostView(row, 0x7f093634));
            clear(findHostView(row, 0x7f093633));
            View heading = findHostView(row, 0x7f091738);
            View shortcut = findHostView(row, 0x7f09162f);
            if (heading != null && shortcut != null) {
                clear(heading);
                clear(shortcut);
                int top = heading.getVisibility() == View.VISIBLE ? heading.getHeight() : 0;
                style(row, POS_SOLO, inset, top + gap, Math.max(0, row.getHeight() - shortcut.getBottom()) + gap);
            } else if (row.getId() == PICKER_CARD_ROW) {
                style(row, POS_SOLO, inset, gap, gap);
            } else if (findHostView(row, PICKER_HEADER) != null) {
                if (wallpaper || sheetBackdrop) {
                    clear(row);
                    clear(findHostView(row, PICKER_HEADER));
                    clear(findHostView(row, 0x7f093638));
                    clear(findHostView(row, 0x7f09161a));
                }
            } else {
                View item = findHostView(row, 0x7f095c58);
                if (item == null) {
                    if (sheetBackdrop && neutralPanel(row) && row.getWidth() >= rows.getWidth() * .85f) clear(row);
                    continue;
                }
                if (item != row) clear(row);
                clear(findHostView(item, REMARK_ROW));
                if (rows.getId() == OPEN_IM_LIST && item != row) {
                    clear(findHostView(item, 0x7f091a20));
                    for (View v = item; v.getParent() instanceof View parent && parent != row; v = parent) clear(parent);
                }
                hideSpacer(findHostView(item, 0x7f091a0a));
                style(item, POS_SOLO, inset, gap, gap);
            }
        }
    }

    private void clearPickerHeader(View view, int depth) {
        if (depth > 4 || !view.isShown() || view.getWidth() < root.getWidth() * .85f
                || view == list || view == searchResults || view.getId() == PICKER_RESULTS || view.getId() == PICKER_SEARCH
                || view.getId() == PICKER_INPUT || view.getId() == 0x7f095c73) return;
        // The bounce container can replace its sibling fill with a full-height white view.
        if (view.getHeight() > 112 * dp) {
            if (sheetBackdrop && neutralPanel(view)) clear(view);
            return;
        }
        if (view instanceof ViewGroup group) {
            clear(group);
            for (int i = 0; i < group.getChildCount(); i++) clearPickerHeader(group.getChildAt(i), depth + 1);
        } else if (neutralPanel(view)) clear(view);
    }

    private void clearDirectoryChrome() {
        for (View v = list; v.getParent() instanceof View parent; v = parent) {
            if (!pickerSheet && (parent == root || parent == edge)) break;
            if (parent != root) clear(parent);
            if (pickerSheet && parent instanceof ViewGroup group) {
                // The half-screen title is a sibling of the form, outside its action bar.
                for (int i = 0; i < group.getChildCount(); i++) {
                    View sibling = group.getChildAt(i);
                    if (sibling != v) clearPickerHeader(sibling, 0);
                }
            }
            if (parent == root || (!pickerSheet && parent.getId() == android.R.id.content)) break;
        }
        if (pickerSheet && toolbar != null && !toolbar.isAttachedToWindow()) toolbar = findHostView(root, ACTION_BAR);
        if (toolbar != null) {
            clear(toolbar);
            clear(findHostView(toolbar, 0x7f0900d1));
            clear(findHostView(toolbar, 0x7f0900da));
            if (pickerSheet) {
                for (View v = toolbar; v.getParent() instanceof View parent && parent != root; v = parent) clear(parent);
            }
        }
    }

    private void directoryRows(boolean cards) {
        if (wallpaper) clearDirectoryChrome();
        pageBackground(list);
        if (!cards) return;
        int inset = Math.round(9 * dp), gap = Math.round(2 * dp);
        if (wallpaper && search != null) {
            clear(findHostView(search, 0x7f095c60));
            style(search, POS_SOLO, 0, 0, 0);
        }
        if (wallpaper && normalBar instanceof ViewGroup bar) {
            for (int j = 0; j < bar.getChildCount(); j++) clear(bar.getChildAt(j));
            style(bar, POS_SOLO, inset, gap, gap);
        }
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (!wallpaper && directory == 0x7f093163 && findHostView(row, 0x7f095b7b) != null) continue;
            clear(row);
            View target;
            switch (directory) {
                case 0x7f093163:
                    View box = findHostView(row, 0x7f095b7b);
                    if (box != null) {
                        style(box, POS_SOLO, 0, 0, 0);
                        if (row instanceof ViewGroup header)
                            for (int j = 0; j < header.getChildCount(); j++)
                                if (header.getChildAt(j).getHeight() <= dp) hideSpacer(header.getChildAt(j));
                        continue;
                    }
                    clear(findHostView(row, 0x7f093155));
                    clear(findHostView(row, 0x7f093159));
                    target = findHostView(row, 0x7f09315a);
                    if (target == null) target = findHostView(row, 0x7f09021a);
                    break;
                case 0x7f093e52:
                    clear(findHostView(row, 0x7f090e00));
                    clear(findHostView(row, 0x7f095ca7));
                    target = findHostView(row, 0x7f0915f7);
                    break;
                case 0x7f090266:
                    clear(findHostView(row, 0x7f0915cf));
                    View entry = findHostView(row, 0x7f0915d8);
                    if (entry == null || !(entry.getParent() instanceof View wrapper) || wrapper == row) continue;
                    clear(entry);
                    target = wrapper;
                    break;
                default:
                    clear(findHostView(row, 0x7f0914b7));
                    clear(findHostView(row, 0x7f0914b6));
                    clear(findHostView(row, 0x7f091a20));
                    target = findHostView(row, 0x7f095c58);
            }
            if (target != null && target != row) style(target, POS_SOLO, inset, gap, gap);
        }
    }

    private void roomRows(boolean cards) {
        pageBackground(list);
        if (!cards) return;
        int inset = Math.round(9 * dp), gap = Math.round(2 * dp);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (row.getId() != ROOM_ROW) {
                clear(findHostView(row, 0x7f0914b7));
                clear(findHostView(row, 0x7f0914b6));
                continue;
            }
            View item = findHostView(row, 0x7f0915d3);
            if (item == null || !(item.getParent() instanceof View wrapper)
                    || wrapper.getParent() != row) continue;
            clear(row);
            clear(findHostView(row, 0x7f0915d0));
            clear(item);
            style(wrapper, POS_SOLO, inset, gap, gap);
        }
    }

    private void labelRows(boolean cards) {
        pageBackground(list);
        if (!cards) return;
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (row.getId() == LABEL_SEARCH_ROW) {
                if (!wallpaper) continue;
                clear(row);
                style(findHostView(row, 0x7f095b5b), POS_SOLO, 0, 0, 0);
                continue;
            }
            View item = findHostView(row, 0x7f093d5d);
            if (item == null) continue;
            if (row != item) {
                clear(row);
                if (row instanceof ViewGroup group)
                    for (int j = 0; j < group.getChildCount(); j++) {
                        View child = group.getChildAt(j);
                        if (child != item && child.getHeight() < 14 * dp) clear(child);
                    }
            }
            clear(findHostView(item, 0x7f093bef));
            hideSpacer(findHostView(item, 0x7f093bf1));
            style(item, POS_SOLO, Math.round(9 * dp), Math.round(2 * dp), Math.round(3 * dp));
        }
        if (normalBar == null || !normalBar.isAttachedToWindow()) {
            normalBar = findHostView(root, 0x7f094720);
            editBar = findHostView(root, 0x7f091b47);
        }
        View bar = normalBar != null && normalBar.isShown() ? normalBar : editBar;
        if (wallpaper && bar instanceof ViewGroup group && bar.isShown()) {
            for (int i = 0; i < group.getChildCount(); i++) clear(group.getChildAt(i));
            style(bar, POS_SOLO, Math.round(9 * dp), Math.round(2 * dp), Math.round(2 * dp));
        }
    }

    private void serviceRows(boolean cards) {
        pageBackground(list);
        if (!cards) return;
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            View grid = findHostView(row, 0x7f09454f);
            if (grid == null) continue;
            View gap = findHostView(row, 0x7f093e0a);
            View end = findHostView(row, 0x7f094cdc);
            boolean first = gap != null && gap.getVisibility() == View.VISIBLE;
            boolean last = end == null || end.getHeight() > 8 * dp;
            hideSpacer(gap);
            hideSpacer(end);
            clear(findHostView(row, 0x7f09454e));
            clear(grid);
            if (grid instanceof ViewGroup cells) {
                for (int j = 0; j < cells.getChildCount(); j++) {
                    View cell = cells.getChildAt(j);
                    if (cell.getId() != SERVICE_CELL) continue;
                    clear(cell);
                    clear(findHostView(cell, 0x7f094559));
                    clear(findHostView(cell, 0x7f094557));
                }
            }
            int position = first ? (last ? POS_SOLO : POS_TOP) : (last ? POS_BOTTOM : POS_MIDDLE);
            style(row, position, 0, first ? gap.getHeight() : 0, 0);
        }
    }

    private void pageBackground(View view) {
        if (wallpaper || sheetBackdrop) clear(view);
        else style(view, -3, 0, 0, 0);
    }

    private void hideSpacer(View v) {
        if (v == null || v.getClass() != View.class) return;
        style(v, -2, 0, 0, 0);
        if (v.getAlpha() != 0) v.setAlpha(0);
    }

    private void clear(View v) {
        if (v == null || v.getBackground() == null) return;
        if (v.getBackground() instanceof NativeTopBarCards.Dressing) return;
        if (v.getBackground() instanceof ColorDrawable color) {
            if (color.getColor() == 0 && !surfaces.containsKey(v)) return;
            if (color.getColor() != 0 && surfaces.containsKey(v) && surfaces.get(v).applied == color)
                color.setColor(0);
        }
        style(v, -1, 0, 0, 0);
    }

    private void style(View v, int pos, int inset, int top, int bottom) {
        if (v == null) return;
        Surface s = surfaces.get(v);
        if (s == null || s.applied != v.getBackground() || s.pos != pos || s.top != top || s.mediaColorChanged(v)
                || s.bottom != bottom || s.inset != inset || s.dark != dark || s.wallpaper != wallpaper) {
            if (s != null) s.restore(v);
            s = new Surface(v, pos, inset, top, bottom);
            surfaces.put(v, s);
        }
        s.seen = pass;
    }

    private final class Surface {
        final Drawable original, applied;
        final CardRowDrawable card;
        final MessageMenuCard.Saved mediaTint;
        final int pos, inset, top, bottom;
        final float alpha;
        final boolean dark = SecondaryWallpaper.this.dark;
        final boolean wallpaper = SecondaryWallpaper.this.wallpaper;
        boolean seen;

        Surface(View v, int pos, int inset, int top, int bottom) {
            this.pos = pos;
            this.inset = inset;
            this.top = top;
            this.bottom = bottom;
            alpha = v.getAlpha();
            original = WallpaperUnderlay.originalBackground(v);
            mediaTint = pos == MEDIA_TINT ? new MessageMenuCard.Saved(v) : null;
            if (pos == PICKER_FILL) {
                card = null;
                applied = pickerFill.apply(v);
                setBackgroundKeepingPadding(v, applied);
                return;
            }
            if (mediaTint != null) {
                applied = v.getBackground();
                card = null;
                mediaTint.tint(dark ? 0xfff2f6fc : 0xff263749);
                return;
            }
            if (pos < 0) {
                card = null;
                applied = pos == -2 ? v.getBackground()
                        : new ColorDrawable(pos == -3 ? (dark ? 0xff101114 : 0xfff2f3f5) : 0);
            } else {
                card = new CardRowDrawable();
                card.configure(pos, 16 * dp, dp, dark, wallpaper, inset, 16);
                // The sheet already samples the activity once for all visible rows.
                if (sheetBackdrop) card.fillPaint.setColor(dark ? 0x70232830 : 0x66ffffff);
                else card.bindGlass(v);
                applied = new InsetDrawable(card, 0, top, 0, bottom);
            }
            if (pos != -2) setBackgroundKeepingPadding(v, applied);
        }

        boolean mediaColorChanged(View view) {
            if (mediaTint == null) return false;
            if (view instanceof TextView text) return mediaTint.writtenText != null && text.getTextColors() != mediaTint.writtenText;
            return view instanceof ImageView icon && mediaTint.writtenTint != null && icon.getImageTintList() != mediaTint.writtenTint;
        }

        void restore(View v) {
            if (mediaTint != null) mediaTint.restore();
            else if (pos == -2) {
                if (v.getAlpha() == 0) v.setAlpha(alpha);
            } else if (v.getBackground() == applied) setBackgroundKeepingPadding(v, original);
            if (card != null) card.releaseGlass();
        }
    }
}
