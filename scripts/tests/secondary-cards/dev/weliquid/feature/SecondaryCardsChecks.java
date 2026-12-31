package dev.weliquid.feature;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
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

    public static void main(String[] args) {
        roomToggles();
        FTSMainUI activity = new FTSMainUI();
        ViewGroup root = (ViewGroup) activity.getWindow().getDecorView();
        ViewGroup header = panel(root, 0x7f093c1c, 206);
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
        check(!card(input).wallpaper, "search input gets an opaque card without wallpaper");
        check(!card(row).wallpaper, "search results get cards without wallpaper");
        check(header.getBackground() instanceof ColorDrawable
                        && ((ColorDrawable) header.getBackground()).getColor() == 0xfff2f3f5,
                "search header has an opaque page canvas without wallpaper");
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
        check(card(row).dark && ((ColorDrawable) header.getBackground()).getColor() == 0xff101114,
                "dark mode updates the card and canvas together without wallpaper");
        activity.getResources().getConfiguration().uiMode = 0x10;
        listener.onPreDraw();

        HomeWallpaperFeature.enabled = true;
        listener.onPreDraw();
        check(card(row).wallpaper, "enabling wallpaper updates existing cards");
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
        check(!card(row).wallpaper && nav.getAlpha() == 1 && fade.getBackground() == nativeFade,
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
