package dev.weliquid.feature;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.tencent.mm.ui.widget.pulldown.MMWeUIBounceView;
import com.tencent.mm.view.recyclerview.WxRecyclerView;

import dev.weliquid.WexStore;

public final class DiscoverPageCardsChecks {
    private static int checks;

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAIL: " + message);
        }
    }

    private static final class PreferenceSmallCategory {}

    private static final class PreferenceTitleCategory {}

    private static final class CheckBoxPreference {}

    private static final class AccountInfoPreference {}

    private static final class MoreTabAlbumPreference {}

    private static final class FinderProfilePreference {}

    private static final class PreferenceEntry {
        final String title;
        PreferenceEntry(String title) { this.title = title; }
    }

    private static ViewGroup makeEntryRow(Context ctx, String title, boolean withBadge, Drawable nativeBg) {
        ViewGroup row = new ViewGroup(ctx);
        row.setBackground(nativeBg);
        row.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 112));
        row.layout(0, 0, 1032, 112);

        ViewGroup innerWrapper = new ViewGroup(ctx);
        innerWrapper.setBackground(new ColorDrawable(0xFFFFFFFF));
        innerWrapper.layout(0, 0, 960, 112);

        ImageView icon = new ImageView(ctx);
        icon.setImageDrawable(new ColorDrawable(0xFF07C160));
        icon.layout(32, 32, 80, 80);

        TextView label = new TextView(ctx);
        label.setText(title);
        label.layout(112, 30, 400, 82);
        innerWrapper.addView(icon);
        innerWrapper.addView(label);

        if (withBadge) {
            TextView badge = new TextView(ctx);
            badge.setText("2");
            badge.setBackground(new ColorDrawable(0xFFFA5151));
            badge.layout(410, 36, 446, 72);
            innerWrapper.addView(badge);
        }

        View nativeHairline = new View(ctx);
        nativeHairline.layout(0, 110, 960, 112);

        row.addView(innerWrapper);
        row.addView(nativeHairline);
        return row;
    }

    private static ViewGroup makeSpacerRow(Context ctx, int heightPx) {
        ViewGroup spacer = new ViewGroup(ctx);
        spacer.setBackground(new ColorDrawable(0xFFEDEDED));
        spacer.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, heightPx));
        spacer.layout(0, 0, 1032, heightPx);
        return spacer;
    }

    private static void assertRadii(View row, float tl, float tr, float br, float bl, String msg) {
        DiscoverPageCards.CardRippleDrawable ripple = (DiscoverPageCards.CardRippleDrawable) row.getBackground();
        Drawable mask = ripple.mask instanceof InsetDrawable ? ((InsetDrawable) ripple.mask).drawable : ripple.mask;
        float[] r = ((GradientDrawable) mask).radii;
        check(Math.abs(r[0] - tl) < 0.1f && Math.abs(r[2] - tr) < 0.1f
                        && Math.abs(r[4] - br) < 0.1f && Math.abs(r[6] - bl) < 0.1f,
                msg);
    }

    private static int drawnDividers(View row) {
        DiscoverPageCards.CardRowDrawable card = ((DiscoverPageCards.CardRippleDrawable) row.getBackground()).card;
        card.setBounds(0, 0, 1032, 112);
        Canvas c = new Canvas();
        card.draw(c);
        return c.drawnRects.size();
    }

    private static int cardFillColor(View row) {
        DiscoverPageCards.CardRowDrawable card = ((DiscoverPageCards.CardRippleDrawable) row.getBackground()).card;
        return card.fillPaint.getColor();
    }

    public static void main(String[] args) {
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_ENABLED, true);
        Activity lightAct = new Activity();
        lightAct.getResources().metrics.density = 2f;
        lightAct.getResources().configuration.uiMode = 0x10;

        // Build mock home pager with 4 slots (0=Chats, 1=Contacts, 2=Discover, 3=Me)
        ViewGroup content = new ViewGroup(lightAct);
        content.layout(0, 0, 1080, 2400);
        lightAct.setContentView(content);
        ViewGroup pager = new ViewGroup(lightAct);
        pager.layout(0, 0, 1080, 2400);
        content.addView(pager);
        NavigationBarFeature.mockPager = pager;

        ViewGroup chatsPage = new ViewGroup(lightAct);
        chatsPage.layout(0, 0, 1080, 2400);
        ListView chatsList = new ListView(lightAct);
        chatsList.layout(0, 0, 1080, 2400);
        chatsPage.addView(chatsList);

        ViewGroup contactsPage = new ViewGroup(lightAct);
        contactsPage.setBackground(new ColorDrawable(0xFFEDEDED));
        contactsPage.layout(1080, 0, 2160, 2400);
        WxRecyclerView contactsList = new WxRecyclerView(lightAct);
        contactsList.setId(0x7f090267);
        contactsList.setBackground(new ColorDrawable(0xFFEDEDED));
        contactsList.setPadding(0, 160, 0, 140);
        contactsList.layout(0, 0, 1080, 2400);
        contactsPage.addView(contactsList);

        ViewGroup discoverPage = new ViewGroup(lightAct);
        discoverPage.setBackground(new ColorDrawable(0xFFEDEDED));
        discoverPage.layout(2160, 0, 3240, 2400);
        ListView discoverList = new ListView(lightAct);
        discoverList.setId(android.R.id.list);
        discoverList.setBackground(new ColorDrawable(0xFFEDEDED));
        ColorDrawable origDivider = new ColorDrawable(0x22000000);
        discoverList.setDivider(origDivider);
        discoverList.setDividerHeight(1);
        ColorDrawable origSelector = new ColorDrawable(0x11000000);
        discoverList.setSelector(origSelector);
        discoverList.setPadding(0, 160, 0, 140);
        discoverList.layout(0, 0, 1080, 2400);
        discoverPage.addView(discoverList);

        ViewGroup mePage = new ViewGroup(lightAct);
        mePage.layout(3240, 0, 4320, 2400);
        ListView meList = new ListView(lightAct);
        meList.layout(0, 0, 1080, 2400);
        mePage.addView(meList);

        pager.addView(chatsPage);
        pager.addView(contactsPage);
        pager.addView(discoverPage);
        pager.addView(mePage);

        // 1. Slot target lookup isolates Contacts (1), Discover (2), Me (3) cleanly
        ListView found = DiscoverPageCards.findDiscoverList(content);
        check(found == discoverList
                        && DiscoverPageCards.findContactsList(content) == contactsList
                        && chatsList.getPaddingLeft() == 0
                        && contactsList.getPaddingLeft() == 0 && meList.getPaddingLeft() == 0,
                "slot lookups target strictly slot 1/2/3 and leave other tabs untouched");

        // 2. Grouped multi-section adapter
        final Object[] items = new Object[]{
                new PreferenceSmallCategory(),
                new PreferenceEntry("朋友圈"),
                new PreferenceSmallCategory(),
                new PreferenceEntry("视频号"),
                new PreferenceEntry("直播"),
                new PreferenceSmallCategory(),
                new PreferenceEntry("扫一扫"),
                new PreferenceEntry("听一听"),
                new PreferenceEntry("摇一摇"),
                new PreferenceSmallCategory(),
                new PreferenceEntry("小程序")
        };
        discoverList.setAdapter(new ListAdapter() {
            @Override public int getCount() { return items.length; }
            @Override public Object getItem(int position) { return items[position]; }
            @Override public boolean isEnabled(int position) { return !(items[position] instanceof PreferenceSmallCategory); }
        });

        ViewGroup[] rows = new ViewGroup[items.length];
        for (int i = 0; i < items.length; i++) {
            if (items[i] instanceof PreferenceSmallCategory) {
                rows[i] = makeSpacerRow(lightAct, 16);
            } else {
                rows[i] = makeEntryRow(lightAct, ((PreferenceEntry) items[i]).title, i == 1, new ColorDrawable(0xFFFFFFFF));
            }
            discoverList.addView(rows[i]);
        }

        DiscoverPageCards.applyToList(discoverList, discoverPage);

        // Preserve paddingTop/paddingBottom while applying 12dp (24px) horizontal inset
        check(discoverList.getPaddingLeft() == 24 && discoverList.getPaddingRight() == 24
                        && discoverList.getPaddingTop() == 160 && discoverList.getPaddingBottom() == 140
                        && !discoverList.getClipToPadding()
                        && discoverList.getDivider() == null && discoverList.getDividerHeight() == 0
                        && !discoverList.isVerticalScrollBarEnabled(),
                "ListView gets 12dp horizontal inset, transparent divider/selector, hidden scrollbar, while keeping top/bottom padding");
        check(((ColorDrawable) discoverList.getBackground()).getColor() == 0xFFF2F3F5
                        && ((ColorDrawable) discoverPage.getBackground()).getColor() == 0xFFF2F3F5,
                "Light mode canvas uses #F2F3F5 behind cards");

        // Spacer normalized to 10dp (20px) and cleared
        check(((ColorDrawable) rows[0].getBackground()).getColor() == Color.TRANSPARENT
                        && rows[0].getLayoutParams().height == 20,
                "category spacer cleared to transparent and normalized to 10dp gap");

        // Verify SOLO / TOP / MIDDLE / BOTTOM radii (18dp * 2 = 36px) and inset dividers
        assertRadii(rows[1], 36f, 36f, 36f, 36f, "solo card (朋友圈) has all 4 rounded corners");
        assertRadii(rows[3], 36f, 36f, 0f, 0f, "top card (视频号) has top rounded corners only");
        assertRadii(rows[4], 0f, 0f, 36f, 36f, "bottom card (直播) has bottom rounded corners only");
        assertRadii(rows[6], 36f, 36f, 0f, 0f, "top card (扫一扫) has top rounded corners only");
        assertRadii(rows[7], 0f, 0f, 0f, 0f, "middle card (听一听) has sharp corners");
        assertRadii(rows[8], 0f, 0f, 36f, 36f, "bottom card (摇一摇) has bottom rounded corners only");
        assertRadii(rows[10], 36f, 36f, 36f, 36f, "solo card (小程序) has all 4 rounded corners");

        check(drawnDividers(rows[1]) == 0 && drawnDividers(rows[3]) == 1 && drawnDividers(rows[4]) == 0
                        && drawnDividers(rows[6]) == 1 && drawnDividers(rows[7]) == 1 && drawnDividers(rows[8]) == 0,
                "inset divider drawn only on TOP and MIDDLE rows");

        // Red-dot badge background & icon preserved while wrapper background cleared & native hairline hidden
        ViewGroup momentsInner = (ViewGroup) rows[1].getChildAt(0);
        TextView momentsBadge = (TextView) momentsInner.getChildAt(2);
        View momentsHairline = rows[1].getChildAt(1);
        check(((ColorDrawable) momentsInner.getBackground()).getColor() == Color.TRANSPARENT
                        && ((ColorDrawable) momentsBadge.getBackground()).getColor() == 0xFFFA5151
                        && momentsHairline.getVisibility() == View.GONE
                        && rows[1].getMinimumHeight() >= 108,
                "full-width wrapper bg cleared and hairline hidden, while TextView red-dot badge remains intact");

        // 3. Hidden entry (GONE) skips neighbor so 视频号 turns SOLO
        rows[4].setVisibility(View.GONE);
        DiscoverPageCards.styleVisibleRows(discoverList);
        assertRadii(rows[3], 36f, 36f, 36f, 36f, "when neighbor row is GONE, remaining row becomes SOLO");
        rows[4].setVisibility(View.VISIBLE);
        DiscoverPageCards.styleVisibleRows(discoverList);

        // 4. Scrolled viewport (firstVisiblePosition = 4, 直播 at top of viewport) retains POS_BOTTOM using adapter metadata
        for (int i = 0; i < 4; i++) {
            discoverList.removeView(rows[i]);
        }
        discoverList.firstVisiblePosition = 4;
        DiscoverPageCards.styleVisibleRows(discoverList);
        assertRadii(rows[4], 0f, 0f, 36f, 36f, "scrolled top-of-viewport 直播 retains POS_BOTTOM using offscreen adapter pos 3");

        // 5. Dark mode + Wallpaper mode
        lightAct.getResources().configuration.uiMode = 0x20;
        DiscoverPageCards.applyToList(discoverList, discoverPage);
        check(((ColorDrawable) discoverList.getBackground()).getColor() == 0xFF0F1012
                        && cardFillColor(rows[4]) == 0xFF1D1E22,
                "Dark mode uses #0F1012 canvas and #1D1E22 card fill");

        HomeWallpaperFeature.enabled = true;
        DiscoverPageCards.applyToList(discoverList, discoverPage);
        check(((ColorDrawable) discoverList.getBackground()).getColor() == Color.TRANSPARENT
                        && ((ColorDrawable) discoverPage.getBackground()).getColor() == Color.TRANSPARENT
                        && cardFillColor(rows[4]) == 0xD91D1E22,
                "Wallpaper mode makes list/page canvas transparent with translucent dark card 0xD91D1E22");

        lightAct.getResources().configuration.uiMode = 0x10;
        DiscoverPageCards.applyToList(discoverList, discoverPage);
        check(cardFillColor(rows[4]) == 0xE6FFFFFF,
                "Wallpaper mode uses translucent white card 0xE6FFFFFF in light theme");
        HomeWallpaperFeature.enabled = false;

        // 6. Disabling restores native list & row states cleanly
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_ENABLED, false);
        DiscoverPageCards.refresh();
        check(discoverList.getPaddingLeft() == 0 && discoverList.getPaddingRight() == 0
                        && discoverList.getDivider() == origDivider && discoverList.getDividerHeight() == 1
                        && discoverList.getSelector() == origSelector
                        && ((ColorDrawable) discoverList.getBackground()).getColor() == 0xFFEDEDED
                        && ((ColorDrawable) discoverPage.getBackground()).getColor() == 0xFFEDEDED
                        && ((ColorDrawable) rows[4].getBackground()).getColor() == 0xFFFFFFFF
                        && rows[4].getChildAt(1).getVisibility() == View.VISIBLE,
                "toggling discover_cards_enabled OFF restores original ListView and native row states cleanly");

        // 7. Me page (slot == 3) preserves AccountInfoPreference header and page background, insets menu rows cleanly
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_ENABLED, true);
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_ME_ENABLED, true);
        ColorDrawable origMePageBg = new ColorDrawable(0xFFFFFFFF);
        mePage.setBackground(origMePageBg);
        meList.setId(android.R.id.list);
        ColorDrawable origMeListBg = new ColorDrawable(0xFFEDEDED);
        meList.setBackground(origMeListBg);
        meList.setPadding(0, 0, 0, 140);

        check(DiscoverPageCards.findMeList(content) == meList,
                "findMeList targets strictly slot==3");

        final Object[] meItems = new Object[]{
                new AccountInfoPreference(),
                new PreferenceSmallCategory(),
                new PreferenceEntry("服务"),
                new PreferenceSmallCategory(),
                new PreferenceEntry("收藏"),
                new MoreTabAlbumPreference(),
                new FinderProfilePreference(),
                new PreferenceEntry("小店与卡包"),
                new PreferenceEntry("表情"),
                new PreferenceSmallCategory(),
                new PreferenceEntry("设置")
        };
        meList.setAdapter(new ListAdapter() {
            @Override public int getCount() { return meItems.length; }
            @Override public Object getItem(int position) { return meItems[position]; }
            @Override public boolean isEnabled(int position) { return !(meItems[position] instanceof PreferenceSmallCategory); }
        });

        ViewGroup[] meRows = new ViewGroup[meItems.length];
        ColorDrawable origHeaderBg = new ColorDrawable(0xFFFFFFFF);
        ViewGroup profileHeader = new ViewGroup(lightAct);
        profileHeader.setBackground(origHeaderBg);
        profileHeader.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 380));
        profileHeader.layout(0, 0, 1080, 380);
        TextView wxId = new TextView(lightAct);
        wxId.setText("微信号: wxid_test");
        profileHeader.addView(wxId);
        meRows[0] = profileHeader;
        meList.addView(meRows[0]);

        for (int i = 1; i < meItems.length; i++) {
            if (meItems[i] instanceof PreferenceSmallCategory) {
                meRows[i] = makeSpacerRow(lightAct, 16);
            } else {
                String title;
                if (meItems[i] instanceof MoreTabAlbumPreference) title = "朋友圈";
                else if (meItems[i] instanceof FinderProfilePreference) title = "作品";
                else title = ((PreferenceEntry) meItems[i]).title;
                meRows[i] = makeEntryRow(lightAct, title, false, new ColorDrawable(0xFFFFFFFF));
                meRows[i].setPadding(8, 0, 8, 0);
            }
            meList.addView(meRows[i]);
        }

        DiscoverPageCards.applyToList(discoverList, discoverPage, 2);
        DiscoverPageCards.applyToList(meList, mePage, 3);

        check(meList.getPaddingLeft() == 0 && meList.getPaddingRight() == 0 && meList.getPaddingBottom() == 140
                        && mePage.getBackground() == origMePageBg
                        && profileHeader.getBackground() == origHeaderBg
                        && profileHeader.getPaddingLeft() == 0,
                "Me page preserves list horizontal padding, pageRoot pull-down layer, and full-bleed AccountInfoPreference header");

        DiscoverPageCards.CardRippleDrawable serviceRipple = (DiscoverPageCards.CardRippleDrawable) meRows[2].getBackground();
        check(serviceRipple.card.insetH == 24
                        && serviceRipple.mask instanceof InsetDrawable
                        && ((InsetDrawable) serviceRipple.mask).insetLeft == 24
                        && ((InsetDrawable) serviceRipple.mask).insetRight == 24
                        && meRows[2].getPaddingLeft() == 32 && meRows[2].getPaddingRight() == 32,
                "Me page entry rows inset background card/ripple and horizontal padding by 12dp (24px) while keeping header full-width");

        assertRadii(meRows[2], 36f, 36f, 36f, 36f, "Me page solo card (服务) has 4 rounded corners");
        assertRadii(meRows[4], 36f, 36f, 0f, 0f, "Me page top card (收藏) has top rounded corners");
        assertRadii(meRows[5], 0f, 0f, 0f, 0f, "Me page middle card (朋友圈 MoreTabAlbumPreference) is styled as MIDDLE card");
        assertRadii(meRows[6], 0f, 0f, 0f, 0f, "Me page middle card (作品 FinderProfilePreference) is styled as MIDDLE card");
        assertRadii(meRows[7], 0f, 0f, 0f, 0f, "Me page middle card (小店与卡包) has sharp corners");
        assertRadii(meRows[8], 0f, 0f, 36f, 36f, "Me page bottom card (表情) has bottom rounded corners");
        assertRadii(meRows[10], 36f, 36f, 36f, 36f, "Me page solo card (设置) has 4 rounded corners");
        check(drawnDividers(meRows[2]) == 0 && drawnDividers(meRows[4]) == 1
                        && drawnDividers(meRows[5]) == 1 && drawnDividers(meRows[6]) == 1
                        && drawnDividers(meRows[7]) == 1 && drawnDividers(meRows[8]) == 0
                        && drawnDividers(meRows[10]) == 0,
                "Me page inset dividers appear only on TOP and MIDDLE rows");

        // Independent toggle: disabling me_cards_enabled restores Me list/rows while keeping Discover cards active
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_ME_ENABLED, false);
        DiscoverPageCards.refresh();
        check(meList.getBackground() == origMeListBg
                        && ((ColorDrawable) meRows[2].getBackground()).getColor() == 0xFFFFFFFF
                        && meRows[2].getPaddingLeft() == 8 && meRows[2].getPaddingRight() == 8
                        && discoverList.getPaddingLeft() == 24,
                "toggling me_cards_enabled OFF restores Me list and row padding independently while Discover stays carded");

        // 8. Contacts page (slot == 1, WxRecyclerView) grouped cards, inline & standalone section headers, and footer
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_CONTACTS_ENABLED, true);
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_ENABLED, true);

        ViewGroup cNewFriends = makeEntryRow(lightAct, "新的朋友", false, new ColorDrawable(0xFFFFFFFF));
        cNewFriends.setPadding(12, 0, 12, 0);
        cNewFriends.layout(0, 160, 1080, 272);
        ViewGroup cGroupChat = makeEntryRow(lightAct, "群聊", false, new ColorDrawable(0xFFFFFFFF));
        cGroupChat.layout(0, 272, 1080, 384);
        ViewGroup cTag = makeEntryRow(lightAct, "标签", false, new ColorDrawable(0xFFFFFFFF));
        cTag.layout(0, 384, 1080, 496);

        // Inline-header item: vertical LinearLayout containing top header "A" + contact row "Alice"
        LinearLayout cInlineA = new LinearLayout(lightAct);
        cInlineA.setOrientation(LinearLayout.VERTICAL);
        cInlineA.setBackground(new ColorDrawable(0xFFEDEDED));
        cInlineA.layout(0, 496, 1080, 668);
        ViewGroup cInlineHeaderA = new ViewGroup(lightAct);
        cInlineHeaderA.setBackground(new ColorDrawable(0xFFEDEDED));
        cInlineHeaderA.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 60));
        cInlineHeaderA.layout(0, 0, 1080, 60);
        TextView letterA = new TextView(lightAct);
        letterA.setText("A");
        cInlineHeaderA.addView(letterA);
        ViewGroup cAliceRow = makeEntryRow(lightAct, "Alice", false, new ColorDrawable(0xFFFFFFFF));
        cAliceRow.layout(0, 60, 1080, 172);
        cInlineA.addView(cInlineHeaderA);
        cInlineA.addView(cAliceRow);

        ViewGroup cAndy = makeEntryRow(lightAct, "Andy", false, new ColorDrawable(0xFFFFFFFF));
        cAndy.layout(0, 668, 1080, 780);

        // Standalone section header "B" + "Bob"
        ViewGroup cHeaderB = new ViewGroup(lightAct);
        cHeaderB.setBackground(new ColorDrawable(0xFFEDEDED));
        cHeaderB.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 60));
        cHeaderB.layout(0, 780, 1080, 840);
        TextView letterB = new TextView(lightAct);
        letterB.setText("B");
        cHeaderB.addView(letterB);

        ViewGroup cBob = makeEntryRow(lightAct, "Bob", false, new ColorDrawable(0xFFFFFFFF));
        cBob.layout(0, 840, 1080, 952);

        // Contact count footer
        ViewGroup cFooter = new ViewGroup(lightAct);
        cFooter.setBackground(new ColorDrawable(0xFFEDEDED));
        cFooter.layout(0, 952, 1080, 1040);
        TextView footerTv = new TextView(lightAct);
        footerTv.setText("328个朋友");
        cFooter.addView(footerTv);

        contactsList.addView(cNewFriends);
        contactsList.addView(cGroupChat);
        contactsList.addView(cTag);
        contactsList.addView(cInlineA);
        contactsList.addView(cAndy);
        contactsList.addView(cHeaderB);
        contactsList.addView(cBob);
        contactsList.addView(cFooter);

        DiscoverPageCards.applyToList(contactsList, contactsPage, 1);

        check(contactsList.getPaddingLeft() == 0 && contactsList.getPaddingRight() == 0
                        && contactsList.getPaddingTop() == 160 && contactsList.getPaddingBottom() == 140
                        && ((ColorDrawable) contactsList.getBackground()).getColor() == 0xFFF2F3F5
                        && ((ColorDrawable) contactsPage.getBackground()).getColor() == 0xFFF2F3F5,
                "Contacts WxRecyclerView preserves viewport padding and applies #F2F3F5 canvas");

        DiscoverPageCards.CardRippleDrawable nfRipple = (DiscoverPageCards.CardRippleDrawable) cNewFriends.getBackground();
        check(nfRipple.card.insetH == 24 && nfRipple.card.divStartPx == 128
                        && cNewFriends.getPaddingLeft() == 36,
                "Contacts rows use 12dp (24px) inset and 64dp (128px) avatar-aligned divider inset");

        assertRadii(cNewFriends, 36f, 36f, 0f, 0f, "Contacts functional TOP (新的朋友) has top rounded corners");
        assertRadii(cGroupChat, 0f, 0f, 0f, 0f, "Contacts functional MIDDLE (群聊) has sharp corners");
        assertRadii(cTag, 0f, 0f, 36f, 36f, "Contacts functional BOTTOM (标签) closes cleanly before inline header A");

        check(((ColorDrawable) cInlineA.getBackground()).getColor() == Color.TRANSPARENT
                        && ((ColorDrawable) cInlineHeaderA.getBackground()).getColor() == Color.TRANSPARENT
                        && cInlineHeaderA.getPaddingLeft() == 40,
                "Contacts inline header wrapper & header A become transparent with 20dp (40px) left padding");
        assertRadii(cAliceRow, 36f, 36f, 0f, 0f, "Contacts inline-header row (Alice) starts new TOP card");
        assertRadii(cAndy, 0f, 0f, 36f, 36f, "Contacts row (Andy) ends group with BOTTOM corners before header B");

        check(((ColorDrawable) cHeaderB.getBackground()).getColor() == Color.TRANSPARENT
                        && cHeaderB.getPaddingLeft() == 40
                        && ((ColorDrawable) cFooter.getBackground()).getColor() == Color.TRANSPARENT,
                "Standalone section header B and contact count footer stay transparent without card chrome");
        assertRadii(cBob, 36f, 36f, 36f, 36f, "Contacts single item (Bob) between header B and footer gets SOLO corners");

        check(drawnDividers(cNewFriends) == 1 && drawnDividers(cTag) == 0
                        && drawnDividers(cAliceRow) == 1 && drawnDividers(cAndy) == 0
                        && drawnDividers(cBob) == 0,
                "Contacts card dividers appear only on TOP/MIDDLE rows");

        // Independent toggle off for Contacts restores WxRecyclerView, inline headers, and rows cleanly
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_CONTACTS_ENABLED, false);
        DiscoverPageCards.refresh();
        check(((ColorDrawable) contactsList.getBackground()).getColor() == 0xFFEDEDED
                        && ((ColorDrawable) contactsPage.getBackground()).getColor() == 0xFFEDEDED
                        && ((ColorDrawable) cInlineA.getBackground()).getColor() == 0xFFEDEDED
                        && ((ColorDrawable) cAliceRow.getBackground()).getColor() == 0xFFFFFFFF
                        && cNewFriends.getPaddingLeft() == 12
                        && discoverList.getPaddingLeft() == 24,
                "toggling contacts_cards_enabled OFF restores Contacts WxRecyclerView and inline rows independently");

        // 9. Settings pages: eligibility filter, WeChat 8.0.76 MainSettingsUI RecyclerView & legacy MMPreference ListView
        check(DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.setting.ui.setting_new.MainSettingsUI", false)
                        && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.setting.ui.setting_new.CommonSettingsUI", false)
                        && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.setting.ui.setting.SettingsUI", true)
                        && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.setting.ui.setting.SettingsNotificationUI", false)
                        && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.setting.ui.setting.SettingsPersonalInfoUI", true),
                "settings eligibility accepts MainSettingsUI, CommonSettingsUI, and standard Settings/MMPreference screens");
        check(!DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.setting.ui.setting.SelfQRCodeUI", false)
                        && !DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.setting.ui.setting.SettingsModifyNameUI", false)
                        && !DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.setting.ui.setting.SettingsFontUI", false)
                        && !DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.setting.ui.setting.SettingsSwitchAccountUI", false)
                        && !DiscoverPageCards.isSettingsActivityName("com.tencent.mm.ui.LauncherUI", false),
                "settings eligibility excludes QRCode/Edit/Font/SwitchAccount/LauncherUI pages");

        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED, true);
        MMWeUIBounceView settingsBounce = new MMWeUIBounceView(lightAct);
        settingsBounce.setBackground(new ColorDrawable(0xFFEDEDED));
        settingsBounce.layout(0, 0, 1080, 2400);
        ViewGroup settingsFrame = new ViewGroup(lightAct);
        settingsFrame.layout(0, 0, 1080, 2400);
        settingsBounce.addView(settingsFrame);
        RecyclerView settingsRv = new RecyclerView(lightAct);
        settingsRv.setBackground(new ColorDrawable(0xFFEDEDED));
        settingsRv.setPadding(0, 278, 0, 64);
        settingsRv.layout(0, 0, 1080, 2400);
        settingsFrame.addView(settingsRv);

        // Text-only group 1 ("账号与安全"), separated by ItemDecoration gap (>= 4dp = 8px) from group 2
        ViewGroup sAccount = makeTextSettingRow(lightAct, "账号与安全", 14, true, false, false);
        sAccount.layout(0, 278, 1080, 390);
        ViewGroup sSecurity = makeTextSettingRow(lightAct, "未成年人模式", 14, false, false, false);
        sSecurity.layout(0, 390, 1080, 502);

        // Group 2 starts after 20px decoration gap: Leading-icon row + Toggle switch row
        ViewGroup sMsg = makeEntryRow(lightAct, "新消息通知", false, new ColorDrawable(0xFFFFFFFF));
        sMsg.layout(0, 522, 1080, 634);
        ViewGroup sSwitchRow = makeTextSettingRow(lightAct, "横屏模式", 0, false, false, true);
        sSwitchRow.layout(0, 634, 1080, 746);

        // Transparent section header "隐私"
        ViewGroup sSectionHdr = new ViewGroup(lightAct);
        sSectionHdr.setBackground(new ColorDrawable(0xFFEDEDED));
        sSectionHdr.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 68));
        sSectionHdr.layout(0, 746, 1080, 814);
        TextView sHdrTv = new TextView(lightAct);
        sHdrTv.setText("隐私");
        sSectionHdr.addView(sHdrTv);

        // Center-aligned text-only action buttons (clickable, separated by spacer)
        ViewGroup sSwitchAcct = makeTextSettingRow(lightAct, "切换账号", 0, false, true, false);
        sSwitchAcct.layout(0, 814, 1080, 926);
        ViewGroup sGap = makeSpacerRow(lightAct, 16);
        sGap.layout(0, 926, 1080, 942);
        ViewGroup sLogout = makeTextSettingRow(lightAct, "退出", 0, false, true, false);
        sLogout.layout(0, 942, 1080, 1054);

        ViewGroup sCopyright = new ViewGroup(lightAct);
        sCopyright.setBackground(new ColorDrawable(0xFFEDEDED));
        sCopyright.layout(0, 1054, 1080, 1140);
        TextView sCpTv = new TextView(lightAct);
        sCpTv.setText("版权所有 © 腾讯公司");
        sCopyright.addView(sCpTv);

        settingsRv.addView(sAccount);
        settingsRv.addView(sSecurity);
        settingsRv.addView(sMsg);
        settingsRv.addView(sSwitchRow);
        settingsRv.addView(sSectionHdr);
        settingsRv.addView(sSwitchAcct);
        settingsRv.addView(sGap);
        settingsRv.addView(sLogout);
        settingsRv.addView(sCopyright);

        ViewGroup settingsRoot = new ViewGroup(lightAct);
        settingsRoot.layout(0, 0, 1080, 2400);
        settingsRoot.addView(settingsBounce);
        check(DiscoverPageCards.findSettingsList(settingsRoot) == settingsRv
                        && DiscoverPageCards.findSettingsPageRoot(settingsRv, settingsRoot) == settingsBounce,
                "findSettingsList locates RecyclerView and findSettingsPageRoot resolves MMWeUIBounceView");

        // Keep home wallpaper enabled to verify secondary Settings pages NEVER turn canvas transparent
        HomeWallpaperFeature.enabled = true;
        DiscoverPageCards.applyToList(settingsRv, settingsBounce, 4);
        check(settingsRv.getPaddingTop() == 278 && settingsRv.getPaddingBottom() == 64
                        && settingsRv.getPaddingLeft() == 0 && settingsRv.getPaddingRight() == 0
                        && ((ColorDrawable) settingsRv.getBackground()).getColor() == 0xFFF2F3F5
                        && ((ColorDrawable) settingsBounce.getBackground()).getColor() == 0xFFF2F3F5,
                "Settings RecyclerView preserves NativeTopBarCards top padding and keeps opaque #F2F3F5 canvas");

        DiscoverPageCards.CardRippleDrawable acctRipple = (DiscoverPageCards.CardRippleDrawable) sAccount.getBackground();
        DiscoverPageCards.CardRippleDrawable msgRipple = (DiscoverPageCards.CardRippleDrawable) sMsg.getBackground();
        check(acctRipple.card.insetH == 24 && acctRipple.card.divStartDp == 16
                        && msgRipple.card.divStartDp == 54
                        && cardFillColor(sAccount) == 0xFFFFFFFF,
                "Settings text-only/trailing-chevron row uses 16dp divider inset while leading-icon row uses 54dp");

        assertRadii(sAccount, 36f, 36f, 0f, 0f, "Settings group 1 TOP (账号与安全)");
        assertRadii(sSecurity, 0f, 0f, 36f, 36f, "Settings group 1 BOTTOM breaks cleanly across ItemDecoration gap");
        assertRadii(sMsg, 36f, 36f, 0f, 0f, "Settings group 2 TOP (新消息通知) starts after ItemDecoration gap");
        assertRadii(sSwitchRow, 0f, 0f, 36f, 36f, "Settings toggle row stays card item with intact CompoundButton");
        check(((ColorDrawable) sSectionHdr.getBackground()).getColor() == Color.TRANSPARENT
                        && sSectionHdr.getPaddingLeft() == 40
                        && ((ColorDrawable) sCopyright.getBackground()).getColor() == Color.TRANSPARENT,
                "Settings section header and copyright footer stay transparent without card chrome");
        assertRadii(sSwitchAcct, 36f, 36f, 36f, 36f, "Clickable short row (切换账号) gets SOLO card instead of header treatment");
        check(((ColorDrawable) sGap.getBackground()).getColor() == Color.TRANSPARENT
                        && sGap.getLayoutParams().height == 20,
                "Settings spacer normalized to 10dp transparent gap");
        assertRadii(sLogout, 36f, 36f, 36f, 36f, "Clickable short row (退出) gets SOLO card");
        HomeWallpaperFeature.enabled = false;

        // Legacy MMPreference ListView Settings screen + EditText exclusion guard
        ListView settingsLv = new ListView(lightAct);
        settingsLv.setId(android.R.id.list);
        ColorDrawable origSetLvBg = new ColorDrawable(0xFFEDEDED);
        settingsLv.setBackground(origSetLvBg);
        settingsLv.setPadding(0, 200, 0, 48);
        settingsLv.layout(0, 0, 1080, 2400);
        final Object[] prefItems = new Object[]{
                new PreferenceTitleCategory(),
                new PreferenceEntry("通用"),
                new CheckBoxPreference(),
                new PreferenceSmallCategory(),
                new PreferenceEntry("退出登录")
        };
        settingsLv.setAdapter(new ListAdapter() {
            @Override public int getCount() { return prefItems.length; }
            @Override public Object getItem(int position) { return prefItems[position]; }
            @Override public boolean isEnabled(int position) {
                return !(prefItems[position] instanceof PreferenceSmallCategory)
                        && !(prefItems[position] instanceof PreferenceTitleCategory)
                        && !(prefItems[position] instanceof CheckBoxPreference);
            }
        });
        ViewGroup pHdr = new ViewGroup(lightAct);
        pHdr.setBackground(new ColorDrawable(0xFFEDEDED));
        pHdr.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 64));
        TextView pHdrTv = new TextView(lightAct);
        pHdrTv.setText("高级");
        pHdr.addView(pHdrTv);
        ViewGroup pGeneral = makeTextSettingRow(lightAct, "通用", 10, false, false, false);
        ViewGroup pCheck = makeTextSettingRow(lightAct, "自动下载", 10, false, false, true);
        ViewGroup pSpacer = makeSpacerRow(lightAct, 16);
        ViewGroup pQuit = makeTextSettingRow(lightAct, "退出登录", 10, false, true, false);
        settingsLv.addView(pHdr);
        settingsLv.addView(pGeneral);
        settingsLv.addView(pCheck);
        settingsLv.addView(pSpacer);
        settingsLv.addView(pQuit);

        DiscoverPageCards.applyToList(settingsLv, null, 4);
        check(((ColorDrawable) pHdr.getBackground()).getColor() == Color.TRANSPARENT && pHdr.getPaddingLeft() == 40,
                "MMPreference PreferenceTitleCategory becomes transparent section header");
        assertRadii(pGeneral, 36f, 36f, 0f, 0f, "MMPreference row TOP (通用)");
        assertRadii(pCheck, 0f, 0f, 36f, 36f, "MMPreference disabled-adapter CheckBoxPreference stays BOTTOM card");
        assertRadii(pQuit, 36f, 36f, 36f, 36f, "MMPreference trailing action (退出登录) gets SOLO card");

        ViewGroup editForm = new ViewGroup(lightAct);
        editForm.layout(0, 0, 1080, 2400);
        ListView editList = new ListView(lightAct);
        editList.setId(android.R.id.list);
        editList.layout(0, 0, 1080, 2400);
        EditText ed = new EditText(lightAct);
        ed.setText("昵称");
        editList.addView(ed);
        editForm.addView(editList);
        check(DiscoverPageCards.findSettingsList(editForm) == null,
                "findSettingsList refuses lists containing EditText inputs");

        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED, false);
        DiscoverPageCards.refresh();
        check(((ColorDrawable) settingsRv.getBackground()).getColor() == 0xFFEDEDED
                        && ((ColorDrawable) settingsBounce.getBackground()).getColor() == 0xFFEDEDED
                        && ((ColorDrawable) sAccount.getBackground()).getColor() == 0xFFFFFFFF
                        && settingsLv.getBackground() == origSetLvBg
                        && ((ColorDrawable) pGeneral.getBackground()).getColor() == 0xFFFFFFFF
                        && discoverList.getPaddingLeft() == 24,
                "toggling settings_cards_enabled OFF restores Settings RecyclerView/ListView/BounceView independently");

        System.out.println("GREEN DiscoverPageCardsChecks: " + checks + " assertions passed");
    }

    private static ViewGroup makeTextSettingRow(Context ctx, String title, int padLeft,
                                                boolean withTrailingChevron, boolean clickable, boolean withSwitch) {
        ViewGroup row = new ViewGroup(ctx);
        row.setBackground(new ColorDrawable(0xFFFFFFFF));
        row.setPadding(padLeft, 0, 14, 0);
        row.setClickable(clickable);
        row.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 112));
        row.layout(0, 0, 1080, 112);

        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.layout(32, 30, 420, 82);
        row.addView(tv);

        if (withTrailingChevron) {
            ImageView arrow = new ImageView(ctx);
            arrow.setImageDrawable(new ColorDrawable(0xFF999999));
            arrow.layout(1010, 36, 1050, 76);
            row.addView(arrow);
        }
        if (withSwitch) {
            CompoundButton sw = new CompoundButton(ctx);
            sw.setText("");
            sw.layout(920, 28, 1030, 84);
            row.addView(sw);
        }
        return row;
    }
}
