package dev.weliquid.feature;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import java.util.IdentityHashMap;

import static dev.weliquid.feature.DiscoverPageCards.*;

/** Cards on non-preference screens, with optional full-screen wallpaper. */
final class SecondaryWallpaper implements ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
    private static final int TAG = 0x7e0004c3;
    private static final int REMARK = 0x7f091d17, PERMISSIONS = 0x7f094cf7, PICKER = 0x7f095c1c;
    private static final int SEARCH_HEADER = 0x7f093c1c;
    private static final int ACTION_BAR = 0x7f0900d5;
    private static final int REMARK_ROW = 0x7f0939be, ROOM_ROW = 0x7f0937b0;
    private static final int PICKER_CARD_ROW = 0x7f0959b9, PICKER_HEADER = 0x7f0959ac;
    private static final int LABEL_SEARCH_ROW = 0x7f093c0c, SERVICE_CELL = 0x7f094558;
    private final View root;
    private final PageCard page;
    private final int directory;
    private View search, toolbar, searchFooter;
    private long profileEntryUntil;
    private android.view.Window profileWindow;
    private final float dp;
    private final IdentityHashMap<View, Surface> surfaces = new IdentityHashMap<>();
    private ViewGroup list, searchResults;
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

    static void attach(Activity activity) {
        String name = activity.getClass().getName();
        PageCard page = switch (name) {
            case "com.tencent.mm.plugin.fts.ui.FTSMainUI" -> PageCard.SEARCH;
            case "com.tencent.mm.ui.chatting.search.multi.FTSChattingConvMultiTabUI" -> PageCard.CHAT_SEARCH;
            case "com.tencent.mm.plugin.label.ui.ContactLabelManagerUI" -> PageCard.LABELS;
            case "com.tencent.mm.plugin.mall.ui.MallIndexUIv2", "com.tencent.mm.plugin.mall.ui.MallIndexUI" -> PageCard.SERVICES;
            case "com.tencent.mm.ui.contact.ChatroomContactUI" -> PageCard.ROOMS;
            case "com.tencent.mm.ui.vas.VASCommonActivity" -> PageCard.REMARK;
            case "com.tencent.mm.plugin.profile.ui.PermissionSettingUI" -> PageCard.PERMISSIONS;
            case "com.tencent.mm.ui.mvvm.MvvmContactListUI" -> isGroupPicker(activity) ? PageCard.START_GROUP : PageCard.RECOMMEND;
            case "com.tencent.mm.plugin.subapp.ui.friend.FMessageConversationUI" -> PageCard.REQUESTS;
            case "com.tencent.mm.plugin.brandservice.ui.BrandServiceIndexUI" -> PageCard.BRANDS;
            case "com.tencent.mm.plugin.brandservice.ui.EnterpriseBizContactListUI" -> PageCard.ENTERPRISE;
            case "com.tencent.mm.ui.contact.OpenIMAddressUI" -> PageCard.OPEN_IM;
            case "com.tencent.mm.ui.contact.OnlyChatContactMgrUI" -> PageCard.ONLY_CHAT;
            default -> null;
        };
        if (activity.getWindow() == null || !"com.tencent.mm".equals(activity.getPackageName())) return;
        View root = activity.getWindow().getDecorView();
        if (page == null && findHostView(root, 0x7f09309d) == null && findHostView(root, 0x7f09655d) == null) return;
        SecondaryWallpaper controller = attachOnce(root, TAG, page);
        if (controller != null && name.equals("com.tencent.mm.plugin.profile.ui.ContactInfoUI")) {
            controller.profileEntryUntil = android.os.SystemClock.uptimeMillis() + 600;
            controller.profileWindow = activity.getWindow();
        }
    }

    static void attachEmbedded(View root) {
        attachOnce(root, TAG, PageCard.ADD_FRIEND);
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
        directory = page == null ? 0 : switch (page) {
            case SEARCH -> SEARCH_HEADER;
            case CHAT_SEARCH -> ACTION_BAR;
            case LABELS -> 0x7f093bf5;
            case SERVICES -> 0x7f09455a;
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
        status(false);
        surfaces.forEach((v, s) -> s.restore(v));
        surfaces.clear();
    }

    @Override public boolean onPreDraw() {
        View image = WallpaperUnderlay.find(root);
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
            if (!(form instanceof ViewGroup group) || !form.isShown()
                    || findHostView(form, 0x7f095755) == null || findHostView(form, 0x7f0959b1) == null
                    || findHostView(form, 0x7f091b84) == null) {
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
            View found = findHostView(root, directory);
            list = found instanceof ViewGroup group ? group : null;
            if (list != null) {
                toolbar = findHostView(root, ACTION_BAR);
                if (directory == 0x7f09467e) {
                    search = findHostView(root, 0x7f095b59);
                    normalBar = findHostView(root, 0x7f094720);
                }
            }
        }
        pass = !pass;
        if (wallpaper && page == PageCard.SEARCH) searchBottom();
        boolean cards = page.enabled() && switch (page) {
            case SERVICES -> isMeEnabled();
            case PERMISSIONS -> isSettingsEnabled();
            case SEARCH, CHAT_SEARCH -> true;
            default -> isContactsEnabled();
        };
        if (list != null && list.isShown() && (cards || wallpaper)) {
            if (page == PageCard.SEARCH || page == PageCard.CHAT_SEARCH) searchPage(cards);
            else if (directory == REMARK) remarkForm(cards);
            else if (directory == PERMISSIONS) {
                // The switch's inner wrapper paints over the existing grouped card.
                View toggle = findHostView(list, 0x7f094cf9);
                if (toggle != null && toggle.getParent() instanceof View box && box.getId() == View.NO_ID) clear(box);
                clear(findHostView(list, 0x7f094cfa));
            } else if (directory == PICKER) picker(cards);
            else if (page == PageCard.ROOMS) roomRows(cards);
            else if (page == PageCard.LABELS) labelRows(cards);
            else if (page == PageCard.SERVICES) serviceRows(cards);
            else directoryRows(cards);
        }
        releaseUnused();
        return true;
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

    private void searchPage(boolean cards) {
        // Chat history puts its input inside the action bar, next to the native Cancel button.
        View input = findHostView(list, page == PageCard.CHAT_SEARCH ? 0x7f095b2f : 0x7f095b3b);
        if (input == null) return;
        for (View v = input.getParent() instanceof View parent ? parent : null;
             v != null && v != list; v = v.getParent() instanceof View parent ? parent : null) clear(v);
        pageBackground(list);
        if (!cards) return;
        style(input, POS_SOLO, 0, 0, 0);
        if (page == PageCard.CHAT_SEARCH) return;
        searchResultRows();
        if (search == null || !search.isAttachedToWindow()) search = findHostView(root, 0x7f0932b3);
        if (!(search instanceof ViewGroup history) || !history.isShown()) return;
        for (int i = 0; i < history.getChildCount(); i++) {
            View row = history.getChildAt(i);
            if (findHostView(row, 0x7f093684) != null) style(row, POS_SOLO, Math.round(8 * dp), 0, 0);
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
            if (result == null && account == null) continue;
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

    private void remarkForm(boolean cards) {
        if (wallpaper) {
            clear(findHostView(root, 0x7f096d9a));
            clear(findHostView(root, 0x7f096d87));
            clear(findHostView(root, 0x7f093c87));
            clear(findHostView(root, 0x7f0900da));
        }
        if (!cards) return;
        pageBackground(list);
        int gap = Math.round(2 * dp);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
            if (row.getId() != REMARK_ROW) continue;
            clear(findHostView(row, 0x7f0959b1));
            clear(findHostView(row, 0x7f095755));
            style(row, POS_SOLO, 0, gap, gap);
        }
    }

    private void picker(boolean cards) {
        if (wallpaper && toolbar != null) {
            clear(toolbar);
            clear(findHostView(toolbar, 0x7f0900d1));
            clear(findHostView(toolbar, 0x7f0900da));
        }
        if (!cards) return;
        int inset = Math.round(9 * dp), gap = Math.round(2 * dp);
        if (search == null || !search.isAttachedToWindow()) search = findHostView(root, 0x7f095c17);
        if (search != null) {
            clear(search);
            clear(findHostView(search, 0x7f091592));
            clear(findHostView(search, 0x7f0959ac));
            style(findHostView(search, 0x7f094a8b), POS_SOLO, 0, 0, 0);
        }
        pageBackground(list);
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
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
            } else if (row.getId() == PICKER_HEADER) {
                clear(row);
                clear(findHostView(row, 0x7f093638));
                clear(findHostView(row, 0x7f09161a));
            } else {
                View item = findHostView(row, 0x7f095c58);
                if (item == null || item == row) continue;
                clear(row);
                clear(findHostView(item, REMARK_ROW));
                hideSpacer(findHostView(item, 0x7f091a0a));
                style(item, POS_SOLO, inset, gap, gap);
            }
        }
    }

    private void directoryRows(boolean cards) {
        for (View v = wallpaper ? list : null; v != null && v != edge && v != root; ) {
            clear(v);
            if (v.getId() == android.R.id.content) break;
            v = v.getParent() instanceof View parent ? parent : null;
        }
        pageBackground(list);
        if (wallpaper && toolbar != null) {
            clear(toolbar);
            clear(findHostView(toolbar, 0x7f0900d1));
            clear(findHostView(toolbar, 0x7f0900da));
        }
        if (!cards) return;
        int inset = Math.round(9 * dp), gap = Math.round(2 * dp);
        if (search != null) {
            clear(findHostView(search, 0x7f095c60));
            style(search, POS_SOLO, 0, 0, 0);
        }
        if (normalBar instanceof ViewGroup bar) {
            for (int j = 0; j < bar.getChildCount(); j++) clear(bar.getChildAt(j));
            style(bar, POS_SOLO, inset, gap, gap);
        }
        for (int i = 0; i < list.getChildCount(); i++) {
            View row = list.getChildAt(i);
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
        if (bar instanceof ViewGroup group && bar.isShown()) {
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
        if (wallpaper) clear(view);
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
        if (s == null || s.applied != v.getBackground() || s.pos != pos || s.top != top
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
            if (pos < 0) {
                card = null;
                applied = pos == -2 ? v.getBackground()
                        : new ColorDrawable(pos == -3 ? (dark ? 0xff101114 : 0xfff2f3f5) : 0);
            } else {
                card = new CardRowDrawable();
                card.configure(pos, 16 * dp, dp, dark, wallpaper, inset, 16);
                card.bindGlass(v);
                applied = new InsetDrawable(card, 0, top, 0, bottom);
            }
            if (pos != -2) setBackgroundKeepingPadding(v, applied);
        }

        void restore(View v) {
            if (pos == -2) {
                if (v.getAlpha() == 0) v.setAlpha(alpha);
            } else if (v.getBackground() == applied) setBackgroundKeepingPadding(v, original);
            if (card != null) card.releaseGlass();
        }
    }
}
