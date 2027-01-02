package dev.weliquid.feature;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ListView;
import com.tencent.mm.plugin.fav.ui.FavoriteIndexUI;
import com.tencent.mm.plugin.sns.ui.SnsMsgUIWithRelevance;
import com.tencent.mm.plugin.fts.ui.FTSMainUI;
import com.tencent.mm.ui.contact.ChatroomContactUI;
import dev.weliquid.WexStore;

public final class SecondaryCardsChecks {
    private static int checks;

    private static void check(boolean value, String message) {
        checks++;
        if (!value) throw new AssertionError(message);
    }

    private static ViewGroup panel(ViewGroup parent, int id, int height) {
        ViewGroup view = new ViewGroup(parent.getContext());
        view.setId(id);
        view.layout(0, 0, 1080, height);
        view.setBackground(new ColorDrawable(0xffeeeeee));
        parent.addView(view);
        return view;
    }

    private static View decoration(ViewGroup parent, int id, int height) {
        View view = new View(parent.getContext());
        view.setId(id);
        view.layout(0, 0, 1080, height);
        view.setBackground(new ColorDrawable(0xffffffff));
        parent.addView(view);
        return view;
    }

    private static DiscoverPageCards.CardRowDrawable card(View view) {
        return (DiscoverPageCards.CardRowDrawable) ((InsetDrawable) view.getBackground()).drawable;
    }

    private static void groupPickers() {
        var activity = new com.tencent.mm.ui.contact.GroupCardSelectUI();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup container = panel(root, 1, 1800);
        ListView list = new ListView(activity);
        list.setId(0x7f093516);
        container.addView(list);
        Drawable divider = new ColorDrawable(-1);
        list.setDivider(divider);
        list.setDividerHeight(2);
        ViewGroup row = panel(list, 2, 160);
        View avatar = decoration(row, 0x7f093512, 104);
        ViewGroup column = panel(row, 3, 160);
        decoration(column, 0x7f093515, 100);
        View count = decoration(column, 0x7f093513, 80);
        Drawable nativeRow = row.getBackground(), icon = avatar.getBackground(), label = count.getBackground();
        HomeWallpaperFeature.enabled = true;
        SecondaryWallpaper.attach(activity);
        var page = root.getViewTreeObserver().listeners.get(0);
        page.onPreDraw();
        check(card(row).wallpaper && ((ColorDrawable)container.getBackground()).getColor() == 0,
                "existing groups expose the wallpaper through the list container");
        check(list.getDivider() != divider && list.getDividerHeight() == 2
                && ((ColorDrawable)column.getBackground()).getColor() == 0, "clear both native group separators");
        check(avatar.getBackground() == icon && count.getBackground() == label, "preserve avatar and group count");
        WexStore.INSTANCE.putBool("start_group_cards_enabled", false);
        page.onPreDraw();
        check(row.getBackground() == nativeRow && list.getDivider() == divider, "start group toggle restores list");
        WexStore.INSTANCE.putBool("start_group_cards_enabled", true);
        root.setAttached(false);

        ViewGroup sheet = new ViewGroup(activity);
        sheet.setId(0x7f09358e);
        ViewGroup body = panel(sheet, 1, 1600);
        ViewGroup rows = panel(body, 0x7f095c1c, 1400);
        check(!SecondaryWallpaper.isGroupPickerPanel(sheet), "unrelated or partially mounted sheets are ignored");
        ViewGroup input = panel(panel(body, 0x7f095c17, 136), 0x7f091592, 110);
        ViewGroup wrappedHeader = panel(rows, 5, 136);
        ViewGroup header = panel(wrappedHeader, 0x7f0959ac, 136);
        View field = decoration(input, 0x7f094a8b, 88);
        ViewGroup results = panel(body, 0x7f095b2d, 1400);
        ViewGroup actions = panel(body, 0x7f095c73, 128);
        View confirm = decoration(actions, 0x7f095c72, 94);
        Drawable button = confirm.getBackground();
        results.setVisibility(View.GONE);
        ViewGroup contact = panel(panel(rows, 2, 170), 0x7f095c58, 160);
        View box = decoration(contact, 0x7f095c04, 60);
        View line = decoration(contact, 0x7f091a0a, 1);
        View match = panel(panel(results, 3, 170), 0x7f095c58, 160);
        Drawable selection = box.getBackground(), original = contact.getBackground(), nativeField = field.getBackground();
        check(SecondaryWallpaper.isGroupPickerPanel(sheet), "recognize mounted half-screen contact picker");
        ColorDrawable crop = new ColorDrawable(0xff88ccee);
        SecondaryWallpaper.attachPicker(sheet, true, v -> v == rows ? crop : new ColorDrawable(0));
        var draw = sheet.getViewTreeObserver().listeners.get(0);
        draw.onPreDraw();
        View bounce = decoration(body, 0x77, 1400);
        rows.setBackground(new ColorDrawable(0xffffffff));
        draw.onPreDraw();
        check(rows.getBackground() == crop && ((ColorDrawable) bounce.getBackground()).getColor() == 0,
                "a full-height bounce fill and rebound rows must not cover the picker wallpaper");
        check(!card(contact).wallpaper && (card(field).fillPaint.getColor() >>> 24) < 255,
                "search and rows share the sheet backdrop");
        ((ColorDrawable)header.getBackground()).setColor(0xffffffff);
        draw.onPreDraw();
        check(((ColorDrawable)header.getBackground()).getColor() == 0
                && ((ColorDrawable)wrappedHeader.getBackground()).getColor() == 0, "clear recycled group search header");
        check(box.getBackground() == selection && line.getAlpha() == 0, "keep enterprise selection and hide its divider");
        check(((ColorDrawable)actions.getBackground()).getColor() == 0 && confirm.getBackground() == button,
                "clear the selection bar backing without changing the action button");
        rows.setVisibility(View.GONE);
        results.setVisibility(View.VISIBLE);
        draw.onPreDraw();
        check(match.getBackground() instanceof InsetDrawable && field.getBackground() instanceof InsetDrawable
                && contact.getBackground() == original && line.getAlpha() == 1, "swap results and release hidden rows");
        sheet.setAttached(false);
        check(field.getBackground() == nativeField && sheet.getViewTreeObserver().listeners.isEmpty(),
                "dismiss restores the picker and releases the observer");
    }

    private static void enterprisePicker() {
        ViewGroup sheet = new ViewGroup(new ChatroomContactUI());
        sheet.setId(0x7f09358e);
        sheet.layout(0, 0, 1080, 1840);
        ViewGroup page = panel(sheet, 1, 1840);
        View title = decoration(page, 2, 80);
        ViewGroup form = panel(page, 3, 1760);
        ListView list = new ListView(sheet.getContext());
        list.setId(0x7f095c18);
        form.addView(list);
        ViewGroup standalone = panel(form, 0x7f091592, 120);
        check(!SecondaryWallpaper.isGroupPickerPanel(sheet), "wait for the standalone enterprise input");
        View input = decoration(standalone, 0x7f094a8b, 90);
        check(SecondaryWallpaper.isGroupPickerPanel(sheet), "recognize the OpenIM contact picker without a RecyclerView");
        ViewGroup header = panel(list, 0x7f09361c, 120);
        ViewGroup spacer = panel(header, 0x7f0935e2, 120);
        Drawable nativeSpacer = spacer.getBackground();
        ViewGroup row = panel(list, 4, 164);
        ViewGroup item = panel(row, 0x7f095c58, 164);
        View box = decoration(item, 0x7f095c04, 64);
        ViewGroup column = panel(item, 0x7f091a20, 164);
        View company = decoration(column, 0x7f0968cd, 52);
        Drawable nativeColumn = column.getBackground();
        Drawable marker = company.getBackground(), checkbox = box.getBackground();
        SecondaryWallpaper.attachPicker(sheet, true);
        var draw = sheet.getViewTreeObserver().listeners.get(0);
        draw.onPreDraw();
        check(input.getBackground() instanceof InsetDrawable && item.getBackground() instanceof InsetDrawable,
                "standalone search and enterprise contact use cards");
        check(((ColorDrawable)column.getBackground()).getColor() == 0 && ((ColorDrawable)title.getBackground()).getColor() == 0,
                "remove the OpenIM divider and opaque sheet header");
        check(company.getBackground() == marker && box.getBackground() == checkbox, "keep enterprise badge and checkbox");
        check(((ColorDrawable)spacer.getBackground()).getColor() == 0, "clear scrolling search placeholder");
        list.removeView(header);
        draw.onPreDraw();
        check(spacer.getBackground() == nativeSpacer, "release detached header");
        list.addView(header);
        spacer.setBackground(new ColorDrawable(0xffffffff));
        ColorDrawable rebound = new ColorDrawable(0xffffffff);
        title.setBackground(rebound);
        ((ColorDrawable) standalone.getBackground()).setColor(0xffffffff);
        item.setBackground(new ColorDrawable(0xffffffff));
        draw.onPreDraw();
        check(((ColorDrawable)title.getBackground()).getColor() == 0
                && ((ColorDrawable)spacer.getBackground()).getColor() == 0
                && ((ColorDrawable)header.getBackground()).getColor() == 0
                && ((ColorDrawable)standalone.getBackground()).getColor() == 0
                && item.getBackground() instanceof InsetDrawable, "reapply picker glass after scroll rebind");
        sheet.setAttached(false);
        check(title.getBackground() == rebound && column.getBackground() == nativeColumn, "restore rebound enterprise chrome on dismiss");
    }

    private static void galleryGestures() {
        ViewGroup root = new ViewGroup(new ChatroomContactUI());
        root.layout(0, 0, 1080, 2400);
        ViewGroup list = panel(root, 1, 2180);
        ViewGroup overlay = panel(root, 2, 2400);
        decoration(overlay, 3, 120).setClickable(true);
        android.graphics.Rect area = new android.graphics.Rect();
        check(!ChatMediaOverlay.covers(list, 450, 800, area), "a toolbar in an empty container allows chat gestures");
        ViewGroup gallery = panel(overlay, 0x7f09176c, 2400);
        View controls = decoration(gallery, 0x7f09177b, 2400);
        controls.setVisibility(View.GONE);
        check(ChatMediaOverlay.covers(list, 450, 800, area), "gallery still owns the swipe with controls hidden");
        gallery.setVisibility(View.GONE);
        check(!ChatMediaOverlay.covers(list, 450, 800, area), "returning to the chat restores swipe to quote");
        View pager = decoration(overlay, 0x7f0932ed, 2400);
        check(ChatMediaOverlay.covers(list, 450, 800, area), "front pager blocks swipes before controls inflate");
        pager.setAlpha(0);
        check(!ChatMediaOverlay.covers(list, 450, 800, area), "hidden pager no longer intercepts the list");
    }

    private static void roomToggles() {
        ChatroomContactUI activity = new ChatroomContactUI();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup list = panel(root, 0x7f090266, 2000);
        ViewGroup row = panel(list, 0x7f0937b0, 200);
        ViewGroup wrapper = panel(row, 1, 200);
        View item = decoration(wrapper, 0x7f0915d3, 200);
        Drawable nativeList = list.getBackground(), nativeRow = row.getBackground();
        Drawable nativeWrapper = wrapper.getBackground(), nativeItem = item.getBackground();
        HomeWallpaperFeature.enabled = true;
        SecondaryWallpaper.attach(activity);
        SecondaryWallpaper.attach(activity);
        check(root.getViewTreeObserver().listeners.size() == 1, "repeated room attachment reuses the observer");
        ViewTreeObserver.OnPreDrawListener listener = root.getViewTreeObserver().listeners.get(0);
        listener.onPreDraw();
        check(card(wrapper).wallpaper, "room cards use wallpaper");
        String rooms = "contact_rooms_cards_enabled";
        for (String key : new String[] {rooms, "contacts_cards_enabled"}) {
            WexStore.INSTANCE.putBool(key, false);
            listener.onPreDraw();
            check(wrapper.getBackground() == nativeWrapper && row.getBackground() == nativeRow
                            && item.getBackground() == nativeItem,
                    key + " restores the entire room row with wallpaper on");
            check(list.getBackground() instanceof ColorDrawable color && color.getColor() == 0,
                    key + " keeps the wallpaper visible through the list");
            listener.onPreDraw();
            check(wrapper.getBackground() == nativeWrapper, key + " keeps room cards off on the next draw");
            WexStore.INSTANCE.putBool(key, true);
            listener.onPreDraw();
            check(card(wrapper).wallpaper, key + " re-enables room cards");
        }
        WexStore.INSTANCE.putBool(rooms, false);
        listener.onPreDraw();
        HomeWallpaperFeature.enabled = false;
        listener.onPreDraw();
        check(list.getBackground() == nativeList && wrapper.getBackground() == nativeWrapper,
                "turning off wallpaper with cards disabled restores the native list and row");
        root.setAttached(false);
        WexStore.INSTANCE.putBool(rooms, true);
    }

    private static void interactionMessages() {
        SnsMsgUIWithRelevance activity = new SnsMsgUIWithRelevance();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup list = panel(root, 0x7f0961b9, 2000);
        ViewGroup message = panel(list, 1, 260);
        View avatar = decoration(message, 0x7f0961b4, 120);
        ViewGroup body = panel(message, 2, 260);
        View name = decoration(panel(body, 3, 120), 0x7f0961bc, 60);
        View thumbnail = decoration(body, 0x7f0961b8, 144);
        View footer = decoration(list, 4, 80);
        Drawable original = message.getBackground(), fill = body.getBackground();
        Drawable image = thumbnail.getBackground(), icon = avatar.getBackground(), link = footer.getBackground();
        HomeWallpaperFeature.enabled = true;
        SecondaryWallpaper.attach(activity);
        var listener = root.getViewTreeObserver().listeners.get(0);
        listener.onPreDraw();
        check(card(message).wallpaper && ((ColorDrawable) body.getBackground()).getColor() == 0,
                "interaction message samples wallpaper under the native content panel");
        check(thumbnail.getBackground() == image && avatar.getBackground() == icon && footer.getBackground() == link,
                "interaction cards leave the avatar, preview and all-messages link intact");
        name.setId(5);
        listener.onPreDraw();
        check(message.getBackground() == original && body.getBackground() == fill,
                "recycled non-message row restores both native backgrounds");
        root.setAttached(false);
    }

    private static void favorites() {
        FavoriteIndexUI activity = new FavoriteIndexUI();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        View search = decoration(panel(root, 0x7f093cd7, 120), 0x7f095978, 100);
        ListView list = new ListView(activity);
        list.setId(0x7f09204c);
        root.addView(list);
        Drawable divider = new ColorDrawable(-1);
        list.setDivider(divider);
        list.setDividerHeight(8);
        ViewGroup row = panel(list, 0x7f091fd5, 300);
        View checkBox = decoration(row, 0x7f091fa3, 80);
        ViewGroup body = panel(row, 2, 300);
        Drawable original = body.getBackground(), selection = checkBox.getBackground(), input = search.getBackground();
        HomeWallpaperFeature.enabled = true;
        WexStore.INSTANCE.putBool("me_cards_enabled", true);
        SecondaryWallpaper.attach(activity);
        var listener = root.getViewTreeObserver().listeners.get(0);
        listener.onPreDraw();
        Drawable applied = body.getBackground();
        listener.onPreDraw();
        check(card(body).wallpaper && card(search).wallpaper && body.getBackground() == applied,
                "favorites search and content retain glass on redraw");
        check(list.getDivider() != divider && list.getDividerHeight() == 8 && checkBox.getBackground() == selection,
                "favorites preserve spacing and selection controls");
        WexStore.INSTANCE.putBool("me_favorites_cards_enabled", false);
        listener.onPreDraw();
        check(body.getBackground() == original && list.getDivider() == divider && search.getBackground() == input,
                "turning off favorites restores selectors and divider");
        WexStore.INSTANCE.putBool("me_favorites_cards_enabled", true);
        root.setAttached(false);
    }

    private static void newPageSurfaces() {
        var activity = new com.tencent.mm.plugin.setting.ui.setting_new.SearchSettingsUI();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup search = panel(root, 0x7f095b1c, 120);
        View input = decoration(search, 0x7f091bf2, 100);
        Drawable nativeSearch = search.getBackground(), editor = input.getBackground();
        HomeWallpaperFeature.enabled = true;
        WexStore.INSTANCE.putBool("settings_cards_enabled", true);
        SecondaryWallpaper.attach(activity);
        var listener = root.getViewTreeObserver().listeners.get(0);
        listener.onPreDraw();
        Drawable material = search.getBackground();
        listener.onPreDraw();
        check(card(search).wallpaper && material == search.getBackground(), "settings search keeps its glass between frames");
        check(input.getBackground() == editor, "settings search preserves input controls");
        WexStore.INSTANCE.putBool("settings_search_glass_enabled", false);
        listener.onPreDraw();
        check(search.getBackground() == nativeSearch, "settings search switch restores native field");
        WexStore.INSTANCE.putBool("settings_search_glass_enabled", true);
        root.setAttached(false);

        var album = new com.tencent.mm.ui.AlbumUI();
        root = (ViewGroup) album.getWindow().getDecorView();
        ViewGroup tabs = panel(root, 0x7f09035d, 130);
        View label = decoration(panel(tabs, 1, 120), 2, 100);
        android.widget.ImageView indicator = new android.widget.ImageView(album);
        Drawable green = new ColorDrawable(0xff07c160);
        indicator.setBackground(green); tabs.addView(indicator);
        Drawable nativeTabs = tabs.getBackground(), nativeLabel = label.getBackground();
        WexStore.INSTANCE.putBool("me_cards_enabled", true);
        SecondaryWallpaper.attach(album);
        listener = root.getViewTreeObserver().listeners.get(0);
        listener.onPreDraw();
        check(card(tabs).wallpaper && indicator.getAlpha() == 0f, "album glass hides the selection line");
        check(((ColorDrawable)label.getBackground()).getColor() == 0, "tab labels expose shared glass");
        HomeWallpaperFeature.enabled = false;
        listener.onPreDraw();
        check(tabs.getBackground() == nativeTabs && label.getBackground() == nativeLabel && indicator.getAlpha() == 0f,
                "removing wallpaper restores full-width native album backing without the underline");
        WexStore.INSTANCE.putBool("me_album_cards_enabled", false);
        listener.onPreDraw();
        check(tabs.getBackground() == nativeTabs && label.getBackground() == nativeLabel && indicator.getAlpha() == 1f,
                "album switch restores tab backgrounds and underline");
        WexStore.INSTANCE.putBool("me_album_cards_enabled", true);
        root.setAttached(false);
        HomeWallpaperFeature.enabled = false;
    }

    private static void chatHistory() {
        var activity = new com.tencent.mm.ui.chatting.search.multi.FTSChattingConvMultiTabUI();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        View input = panel(panel(root, 0x7f0900d5, 155), 0x7f095b2f, 100);
        ViewGroup page = panel(root, 55, 2400);
        ViewGroup categories = panel(page, 0x7f093298, 800);
        View cell = decoration(panel(categories, 0x7f09329e, 700), 101, 115);
        Drawable original = cell.getBackground();
        ViewGroup results = panel(page, 0x7f093299, 2100);
        View tabs = panel(results, 0x7f09329a, 110);
        ViewGroup pager = panel(results, 0x7f09329b, 1900);
        View item = panel(panel(pager, 0x7f09329d, 1900), 120, 180);
        View second = panel(panel(pager, 0x7f09329d, 1900), 121, 180);
        results.setVisibility(View.GONE);
        HomeWallpaperFeature.enabled = true;
        SecondaryWallpaper.attach(activity);
        var listener = root.getViewTreeObserver().listeners.get(0);
        listener.onPreDraw();
        check(card(input).wallpaper && card(cell).wallpaper, "search and category cells on first draw");
        categories.setVisibility(View.GONE);
        results.setVisibility(View.VISIBLE);
        listener.onPreDraw();
        check(cell.getBackground() == original && card(tabs).wallpaper && card(item).wallpaper && card(second).wallpaper,
                "tab switch releases categories and styles duplicate list IDs");
        WexStore.INSTANCE.putBool("chat_search_cards_enabled", false);
        listener.onPreDraw();
        check(!(item.getBackground() instanceof InsetDrawable), "chat history setting releases result cards");
        WexStore.INSTANCE.putBool("chat_search_cards_enabled", true);
        root.setAttached(false);
        var files = new com.tencent.mm.ui.chatting.gallery.MediaHistoryListUI();
        root = (ViewGroup) files.getWindow().getDecorView();
        ViewGroup content = panel(root, 0x7f09160c, 2200);
        View search = panel(content, 0x7f0939eb, 120);
        ViewGroup file = panel(panel(content, 0x7f09368c, 1800), 102, 240);
        View inner = panel(file, 300, 238);
        inner.setBackground(new android.graphics.drawable.GradientDrawable());
        View divider = decoration(file, 0x7f093290, 1);
        ViewGroup tags = panel(content, 0x7f0939ed, 70);
        ViewGroup chip = panel(tags, 105, 65);
        chip.layout(0,0,200,65);
        var icon = new android.widget.ImageView(files);
        var label = new android.widget.TextView(files);
        label.setId(0x7f093a15);
        chip.addView(icon);
        chip.addView(label);
        var nativeColor = label.getTextColors();
        Drawable chipBackground = chip.getBackground();
        SecondaryWallpaper.attach(files);
        listener = root.getViewTreeObserver().listeners.get(0);
        listener.onPreDraw();
        check(card(file).wallpaper && card(search).wallpaper, "file list without action bar");
        check(dev.weliquid.xposed.XposedBridge.skipDivider((View)file.getParent())
                && !dev.weliquid.xposed.XposedBridge.skipDivider(tags), "skip only the history list's painted divider");
        check(((ColorDrawable)inner.getBackground()).getColor() == 0 && ((ColorDrawable)divider.getBackground()).getColor() == 0,
                "file selector and separator leave transparent gutters");
        check(card(chip).wallpaper && label.getTextColors().getDefaultColor() == 0xff263749
                && icon.getImageTintList().getDefaultColor() == 0xff263749, "short media tag has matching ink and glass");
        label.setTextColor(nativeColor);
        listener.onPreDraw();
        check(label.getTextColors().getDefaultColor() == 0xff263749, "host rebind restores readable media ink");
        tags.setVisibility(View.GONE);
        listener.onPreDraw();
        check(label.getTextColors() == nativeColor && icon.getImageTintList() == null && chip.getBackground() == chipBackground,
                "hidden chip restores host colors and drawable");
        WexStore.INSTANCE.putBool("chat_search_cards_enabled", false);
        listener.onPreDraw();
        check(!dev.weliquid.xposed.XposedBridge.skipDivider((View)file.getParent()), "native divider returns with cards off");
        WexStore.INSTANCE.putBool("chat_search_cards_enabled", true);
        root.setAttached(false);
        var finder = new com.tencent.mm.ui.chatting.gallery.FinderFeedHistoryListUI();
        root = (ViewGroup) finder.getWindow().getDecorView();
        ViewGroup bar = panel(root, 0x7f0900d5, 145);
        ViewGroup host = panel(panel(root, 0x7f09160c, 2200), 0x7f092456, 2100);
        ViewGroup fragment = panel(host, 55, 2100);
        Drawable gradient = new android.graphics.drawable.GradientDrawable();
        fragment.setBackground(gradient);
        ViewGroup videos = panel(panel(fragment, 0x7f09596d, 2000), 0x7f0956c7, 2000);
        ViewGroup video = panel(videos, 212, 720);
        video.layout(10,0,520,720);
        ViewGroup caption = panel(video, 213, 710);
        caption.layout(0,0,510,710);
        caption.setBackground(new android.graphics.drawable.GradientDrawable());
        var thumb = new android.widget.ImageView(finder);
        thumb.setBackground(new ColorDrawable(0xffffffff));
        Drawable originalThumb = thumb.getBackground();
        caption.addView(thumb);
        SecondaryWallpaper.attach(finder);
        listener = root.getViewTreeObserver().listeners.get(0);
        listener.onPreDraw();
        ViewGroup searchBar = panel(bar, 0x7f090151, 140);
        View lateInput = panel(searchBar, 0x7f095b5b, 110);
        View cancel = decoration(searchBar, 0x7f090c9b, 100);
        Drawable cancelBg = cancel.getBackground();
        listener.onPreDraw();
        check(card(lateInput).wallpaper && ((ColorDrawable)searchBar.getBackground()).getColor() == 0
                && cancelBg == cancel.getBackground(), "delayed result search entry leaves cancel accessible");
        check(((ColorDrawable)fragment.getBackground()).getColor() == 0 && card(video).wallpaper
                && ((ColorDrawable)caption.getBackground()).getColor() == 0 && thumb.getBackground() == originalThumb,
                "finder gradient and tile backplates clear without replacing media");
        root.setAttached(false);
        check(fragment.getBackground() == gradient, "detached Finder page restores its gradient");
        var date = new com.tencent.mm.chatroom.ui.SelectDateUI();
        root = (ViewGroup) date.getWindow().getDecorView();
        ViewGroup calendar = panel(root, 150, 2100);
        View month = panel(calendar, 0x7f096a44, 145);
        View days = panel(calendar, 0x7f095089, 1800);
        SecondaryWallpaper.attach(date);
        root.getViewTreeObserver().listeners.get(0).onPreDraw();
        check(card(month).wallpaper && card(days).wallpaper, "date picker controls");
        ViewGroup sheet = panel(root, 234, 1200);
        ViewGroup title = panel(sheet, 0x7f094e26, 155);
        ViewGroup years = panel(sheet, 0x7f094e24, 550);
        ViewGroup months = panel(sheet, 0x7f094e27, 550);
        View yearWheel = decoration(years, 0x7f094e33, 550);
        View monthWheel = decoration(months, 0x7f094e33, 550);
        View buttons = panel(sheet, 0x7f094e2a, 150);
        check(SecondaryWallpaper.chatDatePanel(root) == null, "unrelated two-column picker excluded");
        var dateLabel = new android.widget.TextView(date);
        dateLabel.setId(0x7f09182e);
        title.addView(dateLabel);
        check(SecondaryWallpaper.chatDatePanel(root) == sheet, "chat date picker matches both columns and header");
        SecondaryWallpaper.chatDateBackgrounds(sheet, view -> view.setBackground(null));
        check(yearWheel.getBackground() == null && monthWheel.getBackground() == null,
                "both date wheels expose the glass even with duplicate wheel ids");
        check(title.getBackground() != null && buttons.getBackground() != null,
                "wheel styling stays inside the year and month columns");
        WexStore.INSTANCE.putBool("chat_search_cards_enabled", false);
        check(SecondaryWallpaper.chatDatePanel(root) == null, "chat date picker respects history cards toggle");
        WexStore.INSTANCE.putBool("chat_search_cards_enabled", true);
        root.setAttached(false);
    }

    private static void personalMoments() {
        var activity = new com.tencent.mm.plugin.sns.ui.SnsUserUI();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup page = panel(root, 0x7f0959ac, 2400);
        ListView posts = new ListView(activity);
        posts.setId(0x7f0961d9); posts.layout(0,0,1080,2400); page.addView(posts);
        posts.headers = 1; posts.footers = 1;
        posts.setAdapter(new android.widget.ListAdapter() {
            public int getCount() { return 4; }
            public Object getItem(int i) { return i; }
            public boolean isEnabled(int i) { return true; }
        });
        ViewGroup wrapper = panel(posts, 20, 700);
        ViewGroup header = panel(wrapper, 0x7f09617b, 700);
        ViewGroup coverPanel = panel(header, 0x7f09617c, 700);
        View cover = decoration(coverPanel, 0x7f096111, 600);
        View spacer = panel(coverPanel, -1, 700);
        ViewGroup post = panel(posts, 2, 300);
        ViewGroup body = panel(post, 3, 300);
        View image = decoration(body, 4, 200);
        ViewGroup year = panel(posts, 21, 950);
        ViewGroup privacy = panel(year, 22, 180);
        android.widget.TextView tip = new android.widget.TextView(activity);
        tip.setText("仅对朋友展示最近三天的内容");
        panel(privacy, 105, 160).addView(tip);
        ViewGroup sticky = panel(page, 0x7f09624e, 110);
        sticky.layout(0, 230, 1080, 340);
        View selector = panel(sticky, 0x7f09624d, 110);
        var priorClip = new android.graphics.Rect(0, 20, 1080, 2380);
        posts.setClipBounds(priorClip);
        ViewGroup link = panel(year, 23, 250);
        link.layout(180, 550, 1020, 800);
        ViewGroup linkBody = panel(link, 24, 215);
        linkBody.layout(0, 0, 830, 215);
        ViewGroup footer = panel(posts, 5, 120);
        decoration(footer, 0x7f094154, 100);
        Drawable coverImage = cover.getBackground(), photo = image.getBackground();
        Drawable nativePost = post.getBackground(), nativeBody = body.getBackground(), nativeSpacer = spacer.getBackground();
        HomeWallpaperFeature.enabled = true;
        SecondaryWallpaper.attach(activity);
        var listener = root.getViewTreeObserver().listeners.get(0);
        listener.onPreDraw();
        check(card(post).wallpaper && !(header.getBackground() instanceof InsetDrawable), "personal feed cards exclude native cover header");
        check(card(sticky).wallpaper && ((ColorDrawable)selector.getBackground()).getColor() == 0,
                "year picker glass replaces the opaque strip");
        check(posts.getClipBounds().top == 340 && posts.getClipBounds().bottom == 2380, "scrolled feed stays below year and toolbar");
        sticky.setVisibility(View.GONE);
        listener.onPreDraw();
        check(posts.getClipBounds() == priorClip, "cover restores native clip");
        sticky.setVisibility(View.VISIBLE);
        listener.onPreDraw();
        check(((ColorDrawable)header.getBackground()).getColor() == 0, "wrapped cover clears the inner canvas");
        check(!(year.getBackground() instanceof InsetDrawable) && !(privacy.getBackground() instanceof InsetDrawable),
                "year and privacy notice never become a combined glass panel");
        check(card(link).wallpaper && ((ColorDrawable)linkBody.getBackground()).getColor() == 0,
                "link inside a year gets its own glass without the white panel");
        check(cover.getBackground() == coverImage && image.getBackground() == photo, "personal feed preserves cover and photos");
        check(((ColorDrawable)spacer.getBackground()).getColor() == 0 && ((ColorDrawable)body.getBackground()).getColor() == 0,
                "personal feed removes white cover spacer and post canvas");
        check(!(footer.getBackground() instanceof InsetDrawable), "personal feed keeps loading footer outside cards");
        WexStore.INSTANCE.putBool("moments_personal_cards_enabled", false);
        HomeWallpaperFeature.enabled = false;
        listener.onPreDraw();
        check(post.getBackground() == nativePost && body.getBackground() == nativeBody && spacer.getBackground() == nativeSpacer,
                "personal feed restores header and post backgrounds when disabled");
        check(posts.getClipBounds() == priorClip, "disabling cards restores native clip");
        WexStore.INSTANCE.putBool("moments_personal_cards_enabled", true);
        root.setAttached(false);
    }

    private static void remarkPage() {
        var activity = new com.tencent.mm.plugin.profile.ui.mod.ContactAssembleModRemarkUI();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup previous = panel(root, 0x7f0959b3, 2400);
        View previousText = decoration(previous, 10, 100);
        ViewGroup page = panel(root, 0x7f09655d, 2400);
        ViewGroup scroll = panel(page, 0x7f095aff, 2200);
        ViewGroup column = panel(scroll, 11, 2200);
        decoration(column, 0x7f09691f, 200);
        ViewGroup form = panel(column, 0x7f091d17, 1800);
        decoration(column, 0x7f090a71, 100);
        ViewGroup row = panel(form, 0x7f0939be, 200);
        ViewGroup fields = panel(panel(row, 0x7f0959b1, 200), 0x7f095755, 180);
        android.widget.EditText input = new android.widget.EditText(activity);
        input.layout(0,0,1080,120); input.setBackground(new ColorDrawable(-1)); fields.addView(input);
        Drawable prior = previous.getBackground(), label = previousText.getBackground();
        Drawable nativePage = page.getBackground(), nativeInput = input.getBackground();
        HomeWallpaperFeature.enabled = true;
        SecondaryWallpaper.attach(activity);
        var listener = root.getViewTreeObserver().listeners.get(0);
        listener.onPreDraw();
        check(page.getBackground() != nativePage && ((ColorDrawable)column.getBackground()).getColor() == 0,
                "remark editor owns wallpaper above transparent content");
        check(previous.getBackground() == prior && previousText.getBackground() == label, "remark wallpaper stays within own VAS page");
        check(card(row).wallpaper && ((ColorDrawable)input.getBackground()).getColor() == 0, "remark field glass removes white input fills");
        root.setAttached(false);
        check(page.getBackground() == nativePage && input.getBackground() == nativeInput, "remark detach restores page and editor backgrounds");
        HomeWallpaperFeature.enabled = false;
    }

    private static void contactSearch() {
        var activity = new com.tencent.mm.plugin.fts.ui.FTSDetailUI();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup bar = panel(root, 0x7f0900d5, 100);
        ViewGroup field = panel(bar, 0x7f095b2f, 72);
        var editor = new android.widget.EditText(activity);
        editor.setText("");
        field.addView(editor);
        ViewGroup frame = panel(root, 123, 1800);
        View empty = decoration(frame, 0x7f094cc1, 1800);
        ViewGroup results = panel(frame, 0x7f095b72, 1800);
        ViewGroup row = panel(results, 1, 196);
        panel(row, 0x7f095b55, 196);
        Drawable nativeBar = bar.getBackground(), nativeField = field.getBackground(), nativeEmpty = empty.getBackground();
        results.setVisibility(View.GONE);
        HomeWallpaperFeature.enabled = true;
        SecondaryWallpaper.attach(activity);
        var draw = root.getViewTreeObserver().listeners.get(0);
        draw.onPreDraw();
        check(card(field).wallpaper && empty.getAlpha() == 0, "blank query has glass editor and no empty error");
        editor.setText("nonmatching");
        draw.onPreDraw();
        check(empty.getAlpha() == 1 && empty.getBackground() != nativeEmpty, "real empty result shows over wallpaper");
        empty.setVisibility(View.GONE);
        results.setVisibility(View.VISIBLE);
        draw.onPreDraw();
        check(card(row).wallpaper && card(field).wallpaper, "contact results and field have glass");
        HomeWallpaperFeature.enabled = false;
        draw.onPreDraw();
        check(field.getBackground() == nativeField && bar.getBackground() == nativeBar && !card(row).wallpaper,
                "contact search preserves native header without wallpaper");
    }

    public static void main(String[] args) {
        contactSearch();
        newPageSurfaces();
        chatHistory();
        personalMoments();
        remarkPage();
        interactionMessages();
        favorites();
        groupPickers();
        enterprisePicker();
        galleryGestures();
        roomToggles();
        FTSMainUI activity = new FTSMainUI();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup header = panel(root, 0x7f093c1c, 206);
        Drawable nativeHeader = header.getBackground();
        View input = decoration(header, 0x7f095b3b, 120);
        Drawable nativeInput = input.getBackground();
        ViewGroup results = panel(root, 0x7f095b72, 2000);
        ViewGroup row = panel(results, 1, 238);
        Drawable nativeRow = row.getBackground();
        ViewGroup content = panel(row, 0x7f095b55, 238);
        Drawable nativeContent = content.getBackground();
        View divider = decoration(row, 0x7f091a0a, 1);
        ViewGroup more = panel(results, 2, 119);
        panel(more, 0x7f095b55, 119);
        ViewGroup account = panel(results, 3, 197);
        ViewGroup accountContent = panel(account, 0x7f095b2c, 197);
        panel(accountContent, 0x7f095b2b, 24);
        ViewGroup web = panel(results, 4, 600);
        ViewGroup items = panel(web, 0x7f09573e, 500);
        ViewGroup suggestion = panel(items, 5, 131);
        panel(suggestion, 0x7f09573f, 130);
        View suggestionDivider = decoration(suggestion, 0x7f09573c, 1);
        ViewGroup footer = panel(root, 0x7f093284, 562);
        View fade = decoration(footer, 0x7f0969e8, 238);
        Drawable nativeFade = fade.getBackground();
        View nav = decoration(root, android.R.id.navigationBarBackground, 56);
        SecondaryWallpaper.attach(activity);
        ViewTreeObserver.OnPreDrawListener listener = root.getViewTreeObserver().listeners.get(0);

        listener.onPreDraw();
        check(input.getBackground() == nativeInput, "native search field without wallpaper");
        check(!card(row).wallpaper, "search results get cards without wallpaper");
        check(header.getBackground() == nativeHeader, "preserve native search header without wallpaper");
        check(results.getBackground() instanceof ColorDrawable
                        && ((ColorDrawable) results.getBackground()).getColor() == 0xfff2f3f5,
                "search results continue the same opaque canvas");
        check(more.getBackground() instanceof InsetDrawable, "more results is a card");
        check(account.getBackground() instanceof InsetDrawable, "account lookup is a card");
        check(suggestion.getBackground() instanceof InsetDrawable, "web suggestion is a card");
        check(divider.getAlpha() == 0 && suggestionDivider.getAlpha() == 0, "native separators are hidden");
        check(nav.getAlpha() == 1 && fade.getBackground() == nativeFade, "native wallpaper surfaces stay intact when disabled");
        Drawable firstCard = row.getBackground();
        listener.onPreDraw();
        check(row.getBackground() == firstCard, "stable rows reuse their material");
        activity.getResources().getConfiguration().uiMode = 0x20;
        listener.onPreDraw();
        check(card(row).dark && header.getBackground() == nativeHeader,
                "dark mode updates cards while WeChat owns the header");
        activity.getResources().getConfiguration().uiMode = 0x10;
        listener.onPreDraw();

        HomeWallpaperFeature.enabled = true;
        listener.onPreDraw();
        check(card(input).wallpaper && card(row).wallpaper, "enabling wallpaper updates input and existing cards");
        check(nav.getAlpha() == 0, "gesture navigation exposes enabled wallpaper");
        check(fade.getBackground() != nativeFade, "enabled wallpaper clears the native fade");
        root.testInsets.ime = true;
        listener.onPreDraw();
        check(nav.getAlpha() == 1, "keyboard restores the system navigation backing");
        root.testInsets.ime = false;
        root.testInsets.buttons = 80;
        listener.onPreDraw();
        check(nav.getAlpha() == 1, "three-button navigation retains its backing");

        HomeWallpaperFeature.enabled = false;
        listener.onPreDraw();
        check(!card(row).wallpaper && nav.getAlpha() == 1 && fade.getBackground() == nativeFade
                        && input.getBackground() == nativeInput && header.getBackground() == nativeHeader,
                "disabling wallpaper retains cards and restores wallpaper surfaces");
        WexStore.INSTANCE.putBool("search_cards_enabled", false);
        listener.onPreDraw();
        check(input.getBackground() == nativeInput && row.getBackground() == nativeRow,
                "disabling cards restores native input and results");
        check(content.getBackground() == nativeContent && divider.getAlpha() == 1,
                "disabling cards restores nested fills and separators");
        WexStore.INSTANCE.putBool("search_cards_enabled", true);
        listener.onPreDraw();
        Drawable rebound = new ColorDrawable(0xffcccccc);
        row.setBackground(rebound);
        listener.onPreDraw();
        check(row.getBackground() != rebound, "rebound adapter row gets a card");
        root.setAttached(false);
        check(row.getBackground() == rebound && input.getBackground() == nativeInput,
                "detach restores the newest adapter background");
        check(root.getViewTreeObserver().listeners.isEmpty(), "detach removes the observer");
        System.out.println("PASS secondary cards and search results (" + checks + " assertions)");
    }
}
