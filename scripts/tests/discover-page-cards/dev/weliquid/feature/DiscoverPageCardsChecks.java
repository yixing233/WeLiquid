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

        // 7. Me page (slot == 3) gives its profile an independent card without moving its controls.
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
        ViewGroup meDetails=new ViewGroup(lightAct);meDetails.setId(0x7f0935df);
        meDetails.setPadding(48,160,0,32);profileHeader.addView(meDetails);
        TextView nickname=new TextView(lightAct);nickname.setId(0x7f094c7b);nickname.layout(208,160,600,220);meDetails.addView(nickname);
        ImageView meAvatar=new ImageView(lightAct);meAvatar.setId(0x7f0906e8);meAvatar.layout(48,160,176,288);profileHeader.addView(meAvatar);
        ImageView profileChrome=new ImageView(lightAct);profileChrome.setId(0x7f0935d1);
        ColorDrawable profileChromeBg=new ColorDrawable(Color.WHITE);profileChrome.setBackground(profileChromeBg);profileHeader.addView(profileChrome);
        ViewGroup statusStrip=new ViewGroup(lightAct);statusStrip.setId(0x7f093cf0);
        Drawable statusStripBg=new ColorDrawable(Color.WHITE);statusStrip.setBackground(statusStripBg);profileHeader.addView(statusStrip);
        View statusButton=new View(lightAct);Drawable statusButtonBg=new ColorDrawable(0xFF888888);
        statusButton.setId(0x7f093c88);statusButton.layout(206,0,324,48);
        statusButton.setBackground(statusButtonBg);statusButton.setClickable(true);statusStrip.addView(statusButton);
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
                        && profileHeader.getBackground() instanceof android.graphics.drawable.LayerDrawable
                        && profileHeader.getPaddingLeft() == 0,
                "Me page gives profile its own inset card while preserving list padding and pull-down layer");
        android.graphics.drawable.LayerDrawable headerLayers=(android.graphics.drawable.LayerDrawable)profileHeader.getBackground();
        InsetDrawable headerCard=(InsetDrawable)headerLayers.layers[1];
        check(headerCard.insetLeft==24 && headerCard.insetRight==24
                        && headerCard.insetTop==128 && ((GradientDrawable)headerCard.drawable).radii[0]==36f,
                "Me profile uses matching 12dp outer margins and 18dp radius");
        check(profileChrome.getBackground() instanceof ColorDrawable && ((ColorDrawable)profileChrome.getBackground()).getColor()==0
                        && meAvatar.getTop()==160,"profile chrome clears without shifting avatar or native child layout");
        DiscoverPageCards.applyToList(meList,mePage,3);
        check(profileHeader.getBackground()==headerLayers,"profile card reuses its drawable on unchanged layout");
        check(meDetails.getPaddingLeft()==56 && meDetails.getPaddingRight()==24
                        && meDetails.getPaddingTop()==160 && meDetails.getPaddingBottom()==32 && statusStrip.getPaddingLeft()==10,
                "profile card aligns content to 16dp inside the card and status buttons to nickname without accumulating padding");
        check(statusStrip.getBackground() instanceof ColorDrawable && ((ColorDrawable)statusStrip.getBackground()).getColor()==0
                        && statusButton.getBackground()==statusButtonBg && statusButton.isClickable(),
                "status strip backplate clears while native status button decoration and interaction remain");

        ViewGroup published = new ViewGroup(lightAct);
        published.setId(0x7f093ca4);
        ViewGroup statusRoot = new ViewGroup(lightAct);
        statusRoot.setId(0x7f0967ac);
        statusRoot.addView(published);
        profileHeader.addView(statusRoot);
        statusStrip.setVisibility(View.GONE);
        Drawable statusBackground = new ColorDrawable(0xFF365980);
        profileChrome.setBackground(statusBackground);
        DiscoverPageCards.styleVisibleRows(meList);
        check(meList.getBackground()==origMeListBg, "publishing releases the Me list canvas on the first draw");
        Drawable statusImage = new Drawable();
        meList.setBackground(statusImage);
        DiscoverPageCards.applyToList(meList, mePage, 3);
        check(profileHeader.getBackground()==origHeaderBg && profileChrome.getBackground()==statusBackground
                        && statusStrip.getBackground()==statusStripBg && meDetails.getPaddingLeft()==48
                        && statusStrip.getPaddingLeft()==0,
                "publishing restores Me header insets and preserves the newly bound status background");
        DiscoverPageCards.applyToList(meList, mePage, 3);
        check(profileChrome.getBackground()==statusBackground && meList.getBackground()==statusImage,
                "rescanning a published status keeps the native color and late image");

        // The pull-down hides profile content while the native status cover remains on screen.
        Drawable serviceCard = meRows[2].getBackground();
        statusRoot.setVisibility(View.INVISIBLE);
        meDetails.setVisibility(View.INVISIBLE);
        profileHeader.layout(0, 950, 1080, 1330);
        DiscoverPageCards.styleVisibleRows(meList);
        check(profileHeader.getBackground()==origHeaderBg && meList.getBackground()==statusImage
                        && profileChrome.getBackground()==statusBackground && meDetails.getPaddingLeft()==48,
                "pulling down a status leaves no empty Me card or opaque list behind the cover");
        DiscoverPageCards.applyToList(meList, mePage, 3);
        check(meRows[2].getBackground()==serviceCard && profileHeader.getBackground()==origHeaderBg
                        && meList.getBackground()==statusImage,
                "periodic scans keep the expanded native cover and the service card");
        DiscoverPageCards.restoreList(meList);
        DiscoverPageCards.applyToList(meList, mePage, 3);
        check(profileHeader.getBackground()==origHeaderBg && meList.getBackground()==statusImage,
                "attaching cards during an expanded status preserves the native cover on the first scan");
        statusStrip.setVisibility(View.VISIBLE);
        DiscoverPageCards.styleVisibleRows(meList);
        check(profileHeader.getBackground()==origHeaderBg && meList.getBackground()==statusImage,
                "rebinding the empty strip before the pull settles cannot paint over an active cover");
        statusStrip.setVisibility(View.GONE);
        profileHeader.layout(0, 0, 1080, 380);
        meDetails.setVisibility(View.VISIBLE);
        statusRoot.setVisibility(View.VISIBLE);
        published.setVisibility(View.GONE);
        DiscoverPageCards.styleVisibleRows(meList);
        check(profileHeader.getBackground()==origHeaderBg && meList.getBackground()==statusImage,
                "the returning header stays native until either status branch is visible");
        published.setVisibility(View.VISIBLE);
        DiscoverPageCards.styleVisibleRows(meList);
        check(profileChrome.getBackground()==statusBackground && meList.getBackground()==statusImage,
                "releasing the pull preserves the native status color and image");
        published.setVisibility(View.GONE);
        statusStrip.setVisibility(View.VISIBLE);
        profileChrome.setBackground(profileChromeBg);
        meList.setBackground(origMeListBg);
        DiscoverPageCards.applyToList(meList, mePage, 3);
        check(profileHeader.getBackground() instanceof android.graphics.drawable.LayerDrawable
                        && meDetails.getPaddingLeft()==56 && statusStrip.getPaddingLeft()==10,
                "ending a status reapplies Me card and alignment");
        profileHeader.layout(0, 12, 1080, 392);
        DiscoverPageCards.styleVisibleRows(meList);
        check(profileHeader.getBackground() instanceof android.graphics.drawable.LayerDrawable,
                "ordinary list overscroll with the empty status strip keeps the Me card");
        profileHeader.layout(0, 0, 1080, 380);
        published.setVisibility(View.VISIBLE);
        ((ColorDrawable)profileChrome.getBackground()).setColor(0xFF365980);
        ((ColorDrawable)meList.getBackground()).setColor(0xFF285376);
        DiscoverPageCards.applyToList(meList, mePage, 3);
        check(((ColorDrawable)profileChrome.getBackground()).getColor()==0xFF365980
                        && ((ColorDrawable)meList.getBackground()).getColor()==0xFF285376,
                "publishing keeps a native color applied in place to the existing drawable");
        published.setVisibility(View.GONE);
        meList.setBackground(origMeListBg);
        profileChrome.setBackground(profileChromeBg);
        DiscoverPageCards.applyToList(meList, mePage, 3);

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
                        && profileHeader.getBackground()==origHeaderBg && profileChrome.getBackground()==profileChromeBg
                        && statusStrip.getBackground()==statusStripBg
                        && meDetails.getPaddingLeft()==48 && meDetails.getPaddingRight()==0 && statusStrip.getPaddingLeft()==0
                        && ((ColorDrawable) meRows[2].getBackground()).getColor() == 0xFFFFFFFF
                        && meRows[2].getPaddingLeft() == 8 && meRows[2].getPaddingRight() == 8
                        && discoverList.getPaddingLeft() == 24,
                "toggling me_cards_enabled OFF restores Me list and row padding independently while Discover stays carded");

        // 8. Contacts page (slot == 1, WxRecyclerView) grouped cards, inline & standalone section headers, and footer
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_CONTACTS_ENABLED, true);
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_ENABLED, true);

        ViewGroup cNewFriends = new ViewGroup(lightAct);
        ViewGroup friendInner = makeEntryRow(lightAct, "新的朋友", false, new ColorDrawable(0xFFFFFFFF));
        friendInner.setId(0x7f093152);
        friendInner.layout(24, 0, 1056, 112);
        cNewFriends.addView(friendInner);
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
        friendInner.setBackground(new ColorDrawable(0xFFFFFFFF));
        DiscoverPageCards.applyToList(contactsList, contactsPage, 1);
        check(((ColorDrawable) friendInner.getBackground()).getColor() == Color.TRANSPARENT,
                "Returning from New Friends clears the rebound selector at unchanged width");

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

        // The host double exposes an underlay on this screen while enabled.
        HomeWallpaperFeature.enabled = true;
        DiscoverPageCards.applyToList(settingsRv, settingsBounce, 4);
        check(((ColorDrawable) settingsRv.getBackground()).getColor() == Color.TRANSPARENT
                        && ((ColorDrawable) settingsBounce.getBackground()).getColor() == Color.TRANSPARENT,
                "Settings exposes an attached global wallpaper through both containers");
        HomeWallpaperFeature.enabled = false;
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

        staticSettingsColumns();
        embeddedSettings();
        settingsVisualBoundaries();
        settingsRecyclerInteractionAndBoundaries();
        aboutPageSections();
        settingsPageChrome();
        contactProfileCards();
        permissionSectionCards();
        System.out.println("GREEN DiscoverPageCardsChecks: " + checks + " assertions passed");
    }

    private static void settingsRecyclerInteractionAndBoundaries() {
        Activity activity=new Activity();activity.getResources().metrics.density=2f;
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED,true);
        RecyclerView list=new RecyclerView(activity);list.layout(0,0,1080,2400);
        ViewGroup searchHeader=new ViewGroup(activity);searchHeader.layout(0,0,1080,224);
        ViewGroup search=new ViewGroup(activity);search.setId(0x7f095d5e);search.setClickable(true);
        search.layout(32,16,1048,96);Drawable searchBg=new ColorDrawable(0xFFEDEDED);search.setBackground(searchBg);
        ViewGroup plugin=makeTextSettingRow(activity,"FunBox",32,false,true,false);plugin.layout(0,112,1080,224);
        searchHeader.addView(search);searchHeader.addView(plugin);list.addView(searchHeader);
        LinearLayout[] wrappers=new LinearLayout[3], rows=new LinearLayout[3];
        ViewGroup[] arrowOwners=new ViewGroup[3];
        for(int i=0;i<3;i++) {
            wrappers[i]=new LinearLayout(activity);wrappers[i].setOrientation(LinearLayout.VERTICAL);
            wrappers[i].layout(0,224+i*180,1080,404+i*180);
            TextView section=new TextView(activity);section.setId(0x7f093633);section.setText("General");
            section.layout(0,0,1080,60);section.setVisibility(i==0?View.VISIBLE:View.GONE);
            rows[i]=new LinearLayout(activity) {
                @Override public void setBackground(Drawable d) {
                    super.setBackground(d);
                    if(d instanceof DiscoverPageCards.CardRippleDrawable) setPadding(24,0,24,0);
                }
            };
            rows[i].setId(0x7f0959b3);rows[i].setClickable(true);rows[i].setOrientation(LinearLayout.HORIZONTAL);
            rows[i].setPadding(0,4,32,6);rows[i].layout(0,i==0?60:0,1080,180);
            TextView title=new TextView(activity);title.setText("Setting "+i);title.layout(32,20,380,80);
            arrowOwners[i]=new ViewGroup(activity) {
                @Override public void setBackground(Drawable d) {
                    super.setBackground(d);
                    if(d instanceof ColorDrawable && ((ColorDrawable)d).getColor()==Color.TRANSPARENT) setPadding(0,0,0,0);
                }
            };
            arrowOwners[i].setBackground(new ColorDrawable(Color.WHITE));arrowOwners[i].setPadding(0,0,32,0);
            // Host may bind children before their first measured width; replacing the background must retain padding.
            ImageView arrow=new ImageView(activity);arrow.setImageDrawable(new ColorDrawable(0xFF999999));
            arrowOwners[i].addView(arrow);rows[i].addView(title);rows[i].addView(arrowOwners[i]);
            wrappers[i].addView(section);wrappers[i].addView(rows[i]);list.addView(wrappers[i]);
        }
        ViewGroup logout=makeTextSettingRow(activity,"退出登录",0,false,true,false);logout.layout(0,800,1080,912);
        ViewGroup footer=new ViewGroup(activity);footer.layout(0,912,1080,1320);
        ViewGroup legal=new ViewGroup(activity);legal.setId(0x7f095d57);legal.layout(0,0,1080,408);
        TextView link=new TextView(activity);link.setText("个人信息收集清单");link.setClickable(true);legal.addView(link);
        footer.addView(legal);list.addView(logout);list.addView(footer);
        DiscoverPageCards.applyToList(list,null,4);
        check(!(searchHeader.getBackground() instanceof DiscoverPageCards.CardRippleDrawable)
                        && search.getBackground() == searchBg
                        && search.getMinimumHeight()==0 && search.isClickable()
                        && plugin.getBackground() instanceof DiscoverPageCards.CardRippleDrawable,
                "settings retains the native search surface and styles the appended entry without wallpaper");
        for(int i=0;i<3;i++) {
            check(rows[i].getBackground() instanceof DiscoverPageCards.CardRippleDrawable
                            && !(wrappers[i].getBackground() instanceof DiscoverPageCards.CardRippleDrawable) && rows[i].isClickable(),
                    "visible and hidden section labels put press feedback on the same native click owner "+i);
            check(rows[i].getPaddingRight()==56 && rows[i].getPaddingTop()==4 && rows[i].getPaddingBottom()==6
                            && arrowOwners[i].getPaddingRight()==32,
                    "background replacement retains row and trailing-arrow content padding "+i);
        }
        assertRadii(rows[0],36f,36f,0f,0f,"first interactive row opens group");
        assertRadii(rows[1],0f,0f,0f,0f,"middle interactive row keeps group geometry");
        assertRadii(rows[2],0f,0f,36f,36f,"last interactive row closes group");
        assertRadii(logout,36f,36f,36f,36f,"logout closes before legal links as a single-row button");
        check(drawnDividers(logout)==0 && !(footer.getBackground() instanceof DiscoverPageCards.CardRippleDrawable)
                        && link.isClickable() && logout.getHeight()==112,
                "legal footer stays outside logout button and link actions remain intact");
        DiscoverPageCards.applyToList(list,null,4);
        check(rows[1].getPaddingRight()==56 && arrowOwners[1].getPaddingRight()==32,"rescanning keeps arrow inset stable");
        DiscoverPageCards.restoreList(list);
        check(rows[1].getPaddingRight()==32 && arrowOwners[1].getPaddingRight()==32
                        && search.getBackground()==searchBg,"disable restores native row geometry and search surface");
    }

    private static void aboutPageSections() {
        Activity activity=new Activity();activity.getResources().metrics.density=2f;
        ListView list=new ListView(activity);list.layout(0,0,1080,2400);list.setPadding(48,176,48,24);
        Object[] preferences={new com.tencent.mm.plugin.setting.ui.setting.SettingsAboutMMHeaderPreference(),
                new PreferenceEntry("Features"),new PreferenceEntry("Complaints")};
        list.setAdapter(new ListAdapter(){
            public int getCount(){return preferences.length;}
            public Object getItem(int i){return preferences[i];}
            public boolean isEnabled(int i){return true;}
        });
        ViewGroup hero=new ViewGroup(activity);hero.layout(48,176,1032,656);hero.setClickable(true);
        hero.setBackground(new ColorDrawable(Color.WHITE));
        TextView name=new TextView(activity);name.setText("微信");hero.addView(name);
        TextView version=new TextView(activity);version.setText("Version 8.0.76");version.setClickable(true);hero.addView(version);
        ViewGroup first=makeTextSettingRow(activity,"Features",0,true,true,false);first.layout(48,656,1032,768);
        ViewGroup last=makeTextSettingRow(activity,"Complaints",0,true,true,false);last.layout(48,768,1032,880);
        list.addView(hero);list.addView(first);list.addView(last);
        DiscoverPageCards.applyToList(list,null,4);
        check(list.getPaddingLeft()==0 && list.getPaddingRight()==0 && list.getPaddingTop()==176
                        && list.getPaddingBottom()==24,"about preference list does not double-inset its cards");
        check(hero.getBackground() instanceof ColorDrawable && ((ColorDrawable)hero.getBackground()).getColor()==Color.TRANSPARENT
                        && version.isClickable(),"about logo/version stays outside the action card and retains click behavior");
        assertRadii(first,36f,36f,0f,0f,"about action card starts below hero");
        assertRadii(last,0f,0f,36f,36f,"about action card closes after last feature");
        DiscoverPageCards.restoreList(list);
        check(list.getPaddingLeft()==48 && list.getPaddingRight()==48,"about original native side padding restores");
    }

    private static void embeddedSettings() {
        try {
            java.lang.reflect.Method install = DiscoverPageCards.class.getDeclaredMethod("hookEmbeddedPages",ClassLoader.class);
            install.setAccessible(true);install.invoke(null, DiscoverPageCardsChecks.class.getClassLoader());
            Activity launcher = new Activity();
            ViewGroup homepage = new ViewGroup(launcher);homepage.layout(0,0,1080,2400);
            ListView homeList = new ListView(launcher);homeList.setId(android.R.id.list);homepage.addView(homeList);
            launcher.setContentView(homepage);
            ViewGroup root = new ViewGroup(launcher);root.layout(0,0,1080,2400);
            ListView list = new ListView(launcher);list.layout(0,0,1080,2400);list.setId(android.R.id.list);root.addView(list);
            ViewGroup row = makeTextSettingRow(launcher,"Utility",12,true,true,false);
            Drawable original = row.getBackground();list.addView(row);
            com.tencent.mm.ui.vas.VASCommonFragment fragment = new com.tencent.mm.ui.vas.VASCommonFragment();
            fragment.activity=launcher;fragment.view=root;
            fragment.page=com.tencent.mm.ui.chatting.AppAttachNewDownloadUI.class;
            dev.weliquid.xposed.XposedBridge.event(fragment,"onViewCreated",false);
            check(NativeTopBarCards.owner==fragment && NativeTopBarCards.root==root && row.getBackground()==original,
                    "file receipt gets scoped chrome without becoming a preference list");
            dev.weliquid.xposed.XposedBridge.event(fragment,"onDestroyView",true);
            check(NativeTopBarCards.owner==null,"file receipt releases scoped chrome");
            fragment.page=com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsUI.class;
            WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED,true);
            dev.weliquid.xposed.XposedBridge.event(fragment,"onViewCreated",false);
            check(NativeTopBarCards.owner==fragment && NativeTopBarCards.root==root,
                    "add friends fragment supplies its own subtree to top bar styling");
            assertRadii(row,36f,36f,36f,36f,"embedded preference uses its own view root");
            check(homeList.getBackground()==null,"embedded utility cannot dress the underlying home list");
            WexStore.INSTANCE.putBool(DiscoverPageCards.PageCard.ADD_FRIEND.key,false);
            DiscoverPageCards.refresh();
            check(row.getBackground()==original && DiscoverPageCards.isSettingsEnabled(),"add friends restores independently");
            boolean previousWallpaper = HomeWallpaperFeature.enabled;
            HomeWallpaperFeature.enabled=true;
            WexStore.INSTANCE.putBool(DiscoverPageCards.PageCard.ADD_FRIEND.key,true);
            DiscoverPageCards.refresh();
            launcher.getWindow().getDecorView().getViewTreeObserver().listeners.get(0).onPreDraw();
            check(root.getBackground().getClass().getSimpleName().equals("ListWallpaper")
                    && !list.getBackground().getClass().getSimpleName().equals("ListWallpaper"),
                    "VAS backdrop stays behind the bouncing list");
            root.setId(0x7f09655d);
            root.layout(430,0,1510,2400);
            check(DiscoverPageCards.localWallpaper(root,homepage),"slide retains the full page-local wallpaper");
            root.layout(0,0,1080,2100);
            check(!DiscoverPageCards.localWallpaper(root,homepage),"partial pages retain window alignment");
            root.layout(0,0,1080,2400);
            HomeWallpaperFeature.enabled=previousWallpaper;
            WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED,false);DiscoverPageCards.refresh();
            check(row.getBackground()==original,"settings toggle restores embedded page");
            WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED,true);DiscoverPageCards.refresh();
            check(row.getBackground()!=original,"settings toggle reapplies embedded page");
            list.setAttached(false);
            check(list.getViewTreeObserver().listeners.isEmpty(), "detached list releases pre-draw");
            list.setAttached(true);
            check(list.getViewTreeObserver().listeners.size()==1, "reattach installs one list observer");
            android.view.ViewTreeObserver.OnPreDrawListener pending = list.getViewTreeObserver().listeners.get(0);
            android.view.ViewTreeObserver.OnPreDrawListener pageDraw =
                    launcher.getWindow().getDecorView().getViewTreeObserver().listeners.get(0);
            root.setVisibility(View.GONE);
            dev.weliquid.xposed.XposedBridge.event(fragment,"onDestroyView",true);
            check(NativeTopBarCards.owner==null,"fragment teardown releases embedded top bar styling");
            check(row.getBackground()==original,"fragment teardown releases owned styles");
            check(list.getViewTreeObserver().listeners.isEmpty(), "fragment teardown releases list observer");
            pending.onPreDraw();
            list.setAttached(false);
            list.setAttached(true);
            list.layout(0,0,1080,2200);
            list.addView(new View(launcher));
            check(row.getBackground()==original && list.getViewTreeObserver().listeners.isEmpty(),
                    "stale callbacks and layout changes cannot revive disposed styles");
            root.setVisibility(View.VISIBLE);
            pageDraw.onPreDraw();
            check(row.getBackground()==original && list.getViewTreeObserver().listeners.isEmpty(),
                    "a queued session draw after fragment teardown cannot rebind the old list");
            ListView direct = new ListView(launcher);
            direct.setId(android.R.id.list);
            direct.layout(0,0,1080,2400);
            homepage.addView(direct);
            Drawable homeBefore = homepage.getBackground();
            fragment.view = direct;
            dev.weliquid.xposed.XposedBridge.event(fragment,"onViewCreated",false);
            check(direct.getBackground()!=null && homepage.getBackground()==homeBefore,
                    "a fragment rooted at its list only paints that list");
            dev.weliquid.xposed.XposedBridge.event(fragment,"onDestroyView",true);
            fragment.page=Activity.class;
            dev.weliquid.xposed.XposedBridge.event(fragment,"onResume",false);
            check(row.getBackground()==original,"unrecognized fragment stays unchanged");
        } catch (Throwable error) { throw new AssertionError(error); }
    }

    private static void contactProfileCards() {
        Activity activity=new Activity();activity.getResources().metrics.density=2f;
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED,true);
        ViewGroup page=new ViewGroup(activity);ListView list=new ListView(activity);
        list.layout(0,0,800,1600);page.addView(list);
        Object[] entries={new com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference(),
                new PreferenceEntry("朋友资料"),new PreferenceSmallCategory(),new PreferenceEntry("朋友圈"),
                new PreferenceSmallCategory(),new PreferenceEntry("发消息"),new PreferenceEntry("音视频通话")};
        list.setAdapter(new ListAdapter(){
            public int getCount(){return entries.length;}
            public Object getItem(int pos){return entries[pos];}
            public boolean isEnabled(int pos){return !(entries[pos] instanceof PreferenceSmallCategory);}
        });
        ViewGroup header=new ViewGroup(activity);header.setId(0x7f0915b1);header.layout(0,0,800,400);
        Drawable original=new ColorDrawable(Color.WHITE);header.setBackground(original);
        ViewGroup details=new ViewGroup(activity);details.setId(0x7f0915ad);details.layout(0,128,800,400);
        details.setPadding(32,0,32,64);header.addView(details);
        ImageView avatar=new ImageView(activity);avatar.setId(0x7f0915a6);avatar.layout(32,0,160,128);details.addView(avatar);
        ImageView chrome=new ImageView(activity);chrome.setId(0x7f0914b5);chrome.setBackground(original);header.addView(chrome);
        View hairline=new View(activity);hairline.setId(0x7f091a0a);hairline.setBackground(original);header.addView(hairline);
        list.addView(header);
        for(int i=1;i<entries.length;i++)list.addView(entries[i] instanceof PreferenceSmallCategory
                ?makeSpacerRow(activity,16):makeEntryRow(activity,((PreferenceEntry)entries[i]).title,false,original));
        DiscoverPageCards.applyToList(list,page,4);
        InsetDrawable fill=(InsetDrawable)((android.graphics.drawable.LayerDrawable)header.getBackground()).layers[1];
        check(fill.insetTop==96 && fill.insetBottom==20 && fill.insetLeft==24 && fill.insetRight==24,
                "contact hero leaves native toolbar clearance outside its card and a 10dp gap to next card");
        check(details.getPaddingLeft()==56 && details.getPaddingRight()==56 && details.getTop()==128
                        && ((ColorDrawable)chrome.getBackground()).getColor()==0 && ((ColorDrawable)hairline.getBackground()).getColor()==0,
                "contact details fit card insets, clear native backplates, and retain reserved toolbar geometry");
        assertRadii(list.getChildAt(1),36f,36f,36f,36f,"friend details are independent of the profile hero");
        assertRadii(list.getChildAt(5),36f,36f,0f,0f,"contact send-message action starts its group");
        assertRadii(list.getChildAt(6),0f,0f,36f,36f,"contact call action closes its group");
        DiscoverPageCards.applyToList(list,page,4);
        check(details.getPaddingLeft()==56 && details.getPaddingRight()==56,"contact insets do not accumulate");
        activity.getResources().configuration.uiMode=0x20;DiscoverPageCards.applyToList(list,page,4);
        android.graphics.drawable.LayerDrawable layers=(android.graphics.drawable.LayerDrawable)header.getBackground();
        check(((ColorDrawable)layers.layers[0]).getColor()==0xFF0F1012,"contact profile follows dark page canvas");
        list.setPadding(0, 64, 0, 0);
        header.layout(0, 64, 800, 464);
        list.setTranslationY(18f);
        DiscoverPageCards.styleVisibleRows(list);
        check(header.getBackground()==layers, "a contact without a status keeps its card on ordinary overscroll");
        list.setTranslationY(0f);
        ViewGroup statusRoot = new ViewGroup(activity);
        statusRoot.setId(0x7f0967ac);
        View status = new View(activity);
        status.setId(0x7f093ca4);
        statusRoot.addView(status);
        header.addView(statusRoot);
        Drawable published = new ColorDrawable(0xFF365980);
        header.setBackground(published);
        Drawable pageImage = new Drawable();
        page.setBackground(pageImage);
        list.setBackground(null);
        DiscoverPageCards.applyToList(list,page,4);
        check(list.getBackground()==null && page.getBackground()==pageImage,
                "contact status exposes the host image through its native clear list");
        check(header.getBackground()==published && chrome.getBackground()==original
                        && hairline.getBackground()==original && details.getPaddingLeft()==32,
                "contact status preserves the host's new header and restores native backplates");
        assertRadii(list.getChildAt(1),36f,36f,36f,36f,"status does not affect the other profile rows");
        Drawable friendCard = list.getChildAt(1).getBackground();
        list.setTranslationY(720f);
        statusRoot.setVisibility(View.INVISIBLE);
        DiscoverPageCards.styleVisibleRows(list);
        check(header.getBackground()==published && list.getBackground()==null && page.getBackground()==pageImage
                        && details.getPaddingLeft()==32 && chrome.getBackground()==original,
                "moving the entire contact list keeps the cover when the inline status disappears");
        statusRoot.setVisibility(View.GONE);
        DiscoverPageCards.applyToList(list,page,4);
        check(header.getBackground()==published && list.getChildAt(1).getBackground()==friendCard
                        && list.getTranslationY()==720f && list.getPaddingTop()==64,
                "rescanning a pulled contact preserves the native offset, toolbar inset and friend card");
        DiscoverPageCards.restoreList(list);
        DiscoverPageCards.applyToList(list,page,4);
        check(header.getBackground()==published && list.getBackground()==null && page.getBackground()==pageImage,
                "binding an already expanded contact keeps the native status image");
        list.setTranslationY(0f);
        header.layout(0, 360, 800, 760);
        DiscoverPageCards.styleVisibleRows(list);
        check(header.getBackground()==published, "a displaced contact header also keeps the native cover");
        header.layout(0, 64, 800, 464);
        details.setAlpha(0f);
        DiscoverPageCards.styleVisibleRows(list);
        check(header.getBackground()==published && list.getBackground()==null,
                "contact rebound waits for the faded profile content to return");
        details.setAlpha(0.5f);
        DiscoverPageCards.styleVisibleRows(list);
        check(header.getBackground()==published && page.getBackground()==pageImage,
                "the contact cover remains visible during the return fade");
        details.setVisibility(View.INVISIBLE);
        details.setAlpha(1f);
        DiscoverPageCards.styleVisibleRows(list);
        check(header.getBackground()==published, "the contact card waits for hidden details to reappear");
        details.setVisibility(View.VISIBLE);
        statusRoot.setVisibility(View.VISIBLE);
        DiscoverPageCards.styleVisibleRows(list);
        check(header.getBackground()==published && page.getBackground()==pageImage,
                "releasing the pull returns to the published contact status");
        statusRoot.setVisibility(View.GONE);
        header.setBackground(original);
        DiscoverPageCards.applyToList(list,page,4);
        check(header.getBackground() instanceof android.graphics.drawable.LayerDrawable && details.getPaddingLeft()==56
                        && ((ColorDrawable)list.getBackground()).getColor()==0xFF0F1012,
                "a hidden status ancestor permits reuse as a normal contact card");
        Drawable inactiveCard = header.getBackground();
        list.setTranslationY(1f);
        DiscoverPageCards.styleVisibleRows(list);
        check(header.getBackground()==inactiveCard && details.getPaddingLeft()==56 && page.getBackground()!=pageImage,
                "a hidden status left behind after expiry cannot reactivate on a one-pixel pull");
        list.setTranslationY(720f);
        DiscoverPageCards.applyToList(list,page,4);
        check(header.getBackground()==inactiveCard, "ordinary overscroll remains inactive even on a large pull");
        list.setTranslationY(0f);
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED,false);DiscoverPageCards.refresh();
        check(header.getBackground()==original && chrome.getBackground()==original && hairline.getBackground()==original
                        && details.getPaddingLeft()==32 && details.getPaddingRight()==32,
                "disable restores contact header backgrounds and content insets");
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED,true);
    }

    private static void permissionSectionCards() {
        Activity activity=new Activity();activity.getResources().metrics.density=2f;
        check(DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.profile.ui.ProfileSettingUI",true)
                        && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.profile.ui.PermissionSettingUI",false)
                        && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.profile.ui.PermissionSettingUI2",false)
                        && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.profile.ui.ContactMoreInfoUI",false)
                        && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.profile.ui.ContactMoreInfoUIWxContact",false),
                "verified friend settings and static permissions pages are eligible");
        android.widget.ScrollView scroll=new android.widget.ScrollView(activity);scroll.layout(0,0,800,1600);
        LinearLayout column=new LinearLayout(activity);column.setOrientation(LinearLayout.VERTICAL);column.layout(0,0,800,700);scroll.addView(column);
        LinearLayout section=new LinearLayout(activity);section.setOrientation(LinearLayout.VERTICAL);section.layout(0,0,800,336);column.addView(section);
        TextView label=new TextView(activity);label.setText("设置朋友权限");label.layout(0,0,800,88);
        Drawable labelBg=new ColorDrawable(0xFFEDEDED);label.setBackground(labelBg);section.addView(label);
        ViewGroup first=makeTextSettingRow(activity,"聊天、朋友圈、微信运动等",0,true,true,false);first.layout(0,88,800,200);section.addView(first);
        ViewGroup last=makeTextSettingRow(activity,"仅聊天",0,true,true,false);last.layout(0,200,800,312);section.addView(last);
        TextView foot=new TextView(activity);foot.setText("说明");foot.layout(0,312,800,336);section.addView(foot);
        ViewGroup following=makeTextSettingRow(activity,"朋友圈和状态",0,false,true,true);following.layout(0,380,800,492);column.addView(following);
        DiscoverPageCards.applyToList(column,scroll,4);
        check(section.getBackground() instanceof InsetDrawable
                        && ((InsetDrawable)section.getBackground()).insetTop==88 && ((InsetDrawable)section.getBackground()).insetBottom==24,
                "static section card covers only action rows, leaving heading and footer on page canvas");
        check(((ColorDrawable)label.getBackground()).getColor()==0 && label.getTop()==0 && label.getBottom()==88,
                "permission heading clears its old canvas without changing layout");
        assertRadii(first,36f,36f,0f,0f,"first permission option rounds top");
        assertRadii(last,0f,0f,36f,36f,"last permission option rounds bottom");
        Drawable background=section.getBackground();DiscoverPageCards.styleVisibleRows(column);
        check(section.getBackground()==background && first.isClickable() && last.isClickable(),"section background is stable and option hit targets survive");
        DiscoverPageCards.restoreList(column);
        check(label.getBackground()==labelBg && section.getBackground()==null,"permission section restores original label and group backgrounds");
    }

    private static void settingsPageChrome() {
        try {
            Activity activity=new Activity(); ViewGroup content=new ViewGroup(activity);
            content.layout(0,0,1080,2400);activity.setContentView(content);
            ((ViewGroup)activity.getWindow().getDecorView()).addView(content);
            ViewGroup body=new ViewGroup(activity);body.layout(0,0,1080,2400);content.addView(body);
            ListView list=new ListView(activity);list.setId(android.R.id.list);list.layout(0,0,1080,2400);body.addView(list);
            Drawable white=new ColorDrawable(Color.WHITE);content.setBackground(white);body.setBackground(white);
            activity.getWindow().getDecorView().setBackground(white);
            Class<?> cls=Class.forName("dev.weliquid.feature.DiscoverPageCards$Session");
            java.lang.reflect.Constructor<?> ctor=cls.getDeclaredConstructor(Activity.class,boolean.class);
            ctor.setAccessible(true);Object session=ctor.newInstance(activity,true);
            java.lang.reflect.Method scan=cls.getDeclaredMethod("forceScan");scan.setAccessible(true);
            java.lang.reflect.Method restore=cls.getDeclaredMethod("restore");restore.setAccessible(true);
            WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED,true);scan.invoke(session);
            check(((ColorDrawable)content.getBackground()).getColor()==0xFFF2F3F5
                    && ((ColorDrawable)body.getBackground()).getColor()==0xFFF2F3F5
                    && ((ColorDrawable)activity.getWindow().getDecorView().getBackground()).getColor()==0xFFF2F3F5
                    && activity.getWindow().getStatusBarColor()==0xFFF2F3F5,
                    "status surface, toolbar backing and page canvas share light background");
            activity.getResources().configuration.uiMode=0x20;scan.invoke(session);
            check(activity.getWindow().getStatusBarColor()==0xFF0F1012
                    && ((ColorDrawable)content.getBackground()).getColor()==0xFF0F1012,
                    "page chrome follows dark canvas");
            activity.multiWindow=true;
            scan.invoke(session);
            check(activity.getWindow().getDecorView().getBackground()==white
                    && ((ColorDrawable)content.getBackground()).getColor()==0xFF0F1012,
                    "entering multi-window returns the window outline to the system");
            activity.multiWindow=false;
            scan.invoke(session);
            check(((ColorDrawable)activity.getWindow().getDecorView().getBackground()).getColor()==0xFF0F1012,
                    "fullscreen reapplies the page canvas");
            restore.invoke(session);
            check(content.getBackground()==white && body.getBackground()==white
                    && activity.getWindow().getDecorView().getBackground()==white
                    && activity.getWindow().getStatusBarColor()==Color.WHITE,
                    "disable restores all native page chrome");
            scan.invoke(session);
            activity.getWindow().setStatusBarColor(0xFF365980);
            scan.invoke(session);
            restore.invoke(session);
            check(activity.getWindow().getStatusBarColor()==0xFF365980,
                    "disabling restores the latest native bar color after a rescan");
            activity.getWindow().setStatusBarColor(Color.TRANSPARENT);scan.invoke(session);
            check(activity.getWindow().getStatusBarColor()==Color.TRANSPARENT,
                    "edge-to-edge status ownership stays transparent");
            restore.invoke(session);

            Object profile = new com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference();
            list.setAdapter(new ListAdapter() {
                public int getCount() { return 1; }
                public Object getItem(int position) { return profile; }
                public boolean isEnabled(int position) { return true; }
            });
            ViewGroup header = new ViewGroup(activity);
            header.setId(0x7f0915b1);
            View status = new View(activity);
            status.setId(0x7f093ca4);
            header.addView(status);
            Drawable cover = new Drawable();
            content.setBackground(cover);
            body.setBackground(null);
            list.addView(header);
            scan.invoke(session);
            check(content.getBackground()==cover && body.getBackground()==null && list.getBackground()==null
                            && activity.getWindow().getDecorView().getBackground()==white,
                    "an already published contact status keeps all layers between the cover and header clear");
            list.setTranslationY(480f);
            status.setVisibility(View.GONE);
            scan.invoke(session);
            check(content.getBackground()==cover && body.getBackground()==null && list.getBackground()==null
                            && activity.getWindow().getDecorView().getBackground()==white,
                    "contact pull-down keeps every ancestor clear during the settings page scan");
            list.setTranslationY(0f);
            DiscoverPageCards.styleVisibleRows(list);
            check(((ColorDrawable)content.getBackground()).getColor()==0xFF0F1012,
                    "ending the contact status restores the dark canvas on the first draw");
            status.setVisibility(View.VISIBLE);
            DiscoverPageCards.styleVisibleRows(list);
            check(content.getBackground()==cover && body.getBackground()==null && list.getBackground()==null,
                    "republishing reveals the original cover through all profile containers on the first draw");
            Drawable updated = new Drawable();
            list.setBackground(updated);
            scan.invoke(session);
            restore.invoke(session);
            check(list.getBackground()==updated && content.getBackground()==cover,
                    "disabling cards after a status update preserves the newest host artwork");
        } catch(Throwable error) {throw new AssertionError(error);}
    }

    private static void settingsVisualBoundaries() {
        Activity activity = new Activity(); activity.getResources().metrics.density = 2f;
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED,true);
        ListView list = new ListView(activity); list.layout(0,0,1080,2400);
        Object[] items = {
                new com.tencent.mm.plugin.subapp.ui.pluginapp.AddFriendSearchPreference(),
                new PreferenceEntry("Scan"), new PreferenceEntry("Contacts"),
                new com.tencent.mm.plugin.subapp.ui.pluginapp.QRCodeFooterPreference()
        };
        list.setAdapter(new ListAdapter() {
            public int getCount(){return items.length;}
            public Object getItem(int pos){return items[pos];}
            public boolean isEnabled(int pos){return true;}
        });
        ViewGroup search = makeTextSettingRow(activity,"Search",12,false,true,false);
        ViewGroup first = makeTextSettingRow(activity,"Scan",12,true,true,false);
        ViewGroup last = makeTextSettingRow(activity,"Contacts",12,true,true,false);
        ViewGroup qr = new ViewGroup(activity); qr.layout(0,336,1080,1000);
        qr.setPadding(0,100,0,80); qr.setBackground(new ColorDrawable(Color.WHITE));
        ViewGroup quietZone = new ViewGroup(activity);quietZone.layout(300,100,780,580);
        Drawable quietWhite=new ColorDrawable(Color.WHITE);quietZone.setBackground(quietWhite);
        ImageView code=new ImageView(activity);code.layout(20,20,460,460);code.setClickable(true);
        quietZone.addView(code);qr.addView(quietZone);
        search.layout(0,0,1080,112);first.layout(0,112,1080,224);last.layout(0,224,1080,336);
        list.addView(search);list.addView(first);list.addView(last);list.addView(qr);
        DiscoverPageCards.applyToList(list,null,4);
        check(!(search.getBackground() instanceof DiscoverPageCards.CardRippleDrawable)
                && !(qr.getBackground() instanceof DiscoverPageCards.CardRippleDrawable),
                "search and QR footer remain outside the action card");
        assertRadii(first,36f,36f,0f,0f,"first action rounds beneath search");
        assertRadii(last,0f,0f,36f,36f,"last action closes above QR footer");
        check(drawnDividers(last)==0,"no divider between action card and QR area");
        check(quietZone.getBackground()==quietWhite && qr.getPaddingTop()==100 && code.isClickable(),
                "QR quiet zone, spacing and interaction remain intact");
        list.removeView(search);list.removeView(qr);list.firstVisiblePosition=1;
        DiscoverPageCards.styleVisibleRows(list);
        assertRadii(first,36f,36f,0f,0f,"offscreen search still breaks group");
        assertRadii(last,0f,0f,36f,36f,"offscreen QR still breaks group");
        DiscoverPageCards.restoreList(list);

        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.layout(0,0,1080,2400);
        LinearLayout column=new LinearLayout(activity);column.setOrientation(LinearLayout.VERTICAL);
        column.layout(0,0,1080,2400);scroll.addView(column);
        LinearLayout group=new LinearLayout(activity);group.setOrientation(LinearLayout.VERTICAL);
        group.layout(64,400,1016,625);column.addView(group);
        ViewGroup.MarginLayoutParams groupLp = new ViewGroup.MarginLayoutParams(-1,-2);
        groupLp.leftMargin=64;groupLp.rightMargin=64;groupLp.topMargin=16;
        groupLp.setMarginStart(64);groupLp.setMarginEnd(64);group.setLayoutParams(groupLp);
        ViewGroup a=makeTextSettingRow(activity,"A",12,true,true,false);
        ViewGroup b=makeTextSettingRow(activity,"B",12,true,true,false);
        a.layout(0,0,952,112);b.layout(0,113,952,225);group.addView(a);
        View divider=new View(activity);divider.layout(32,112,952,113);
        divider.setLayoutParams(new ViewGroup.LayoutParams(-1,1));divider.setBackground(new ColorDrawable(0x33000000));
        group.addView(divider);group.addView(b);
        ViewGroup solo=makeTextSettingRow(activity,"Solo",12,true,true,false);
        solo.layout(32,650,1048,762);column.addView(solo);
        ViewGroup.MarginLayoutParams soloLp=new ViewGroup.MarginLayoutParams(-1,-2);
        soloLp.leftMargin=32;soloLp.rightMargin=32;soloLp.topMargin=16;solo.setLayoutParams(soloLp);
        DiscoverPageCards.applyToList(column,scroll,4);
        check(column.getPaddingLeft()==24 && column.getPaddingRight()==24
                && groupLp.leftMargin==0 && groupLp.rightMargin==0 && groupLp.getMarginStart()==0
                && groupLp.getMarginEnd()==0 && soloLp.leftMargin==0 && soloLp.rightMargin==0,
                "permission overview and detail use shared 12dp card edges");
        check(groupLp.topMargin==20 && soloLp.topMargin==20,"native short group gaps normalize to 10dp");
        check(group.getBackground() instanceof GradientDrawable
                && ((GradientDrawable)group.getBackground()).color==Color.WHITE,
                "continuous group fill covers native divider slots");
        check(((ColorDrawable)divider.getBackground()).getColor()==Color.TRANSPARENT,
                "native full-width separator is transparent over card fill");
        DiscoverPageCards.CardRowDrawable draw=((DiscoverPageCards.CardRippleDrawable)a.getBackground()).card;
        draw.setBounds(0,0,952,112);Canvas canvas=new Canvas();draw.draw(canvas);
        check(canvas.drawnRects.size()==1 && canvas.drawnRects.get(0).left==32f
                && canvas.drawnRects.get(0).right==920f,"one divider uses 16dp inner insets");
        activity.getResources().configuration.uiMode=0x20;DiscoverPageCards.applyToList(column,scroll,4);
        check(((GradientDrawable)group.getBackground()).color==0xFF1D1E22,"group seam fill follows dark material");
        DiscoverPageCards.restoreList(column);
        check(groupLp.leftMargin==64 && groupLp.getMarginStart()==64 && groupLp.topMargin==16
                && soloLp.leftMargin==32 && soloLp.topMargin==16,"disable restores original page margins and gaps");
    }

    private static void staticSettingsColumns() {
        check(DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.setting.ui.setting.permission.SettingCameraPermissionUI", false)
                && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.setting.ui.setting.SettingsAboutCamera", true)
                && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.setting.ui.setting.SettingsTranslateLanguageUI", true),
                "permission detail, camera options and translation language lists are eligible");
        check(DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.account.security.ui.MySafeDeviceListUI", true)
                && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsUI", true)
                && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.topstory.ui.home.TopStorySettingUI", true),
                "verified utility preference lists are eligible outside settings package");
        check(DiscoverPageCards.isSettingsActivityName("com.tencent.mm.ui.SingleChatInfoUI",true)
                        && DiscoverPageCards.isSettingsActivityName("com.tencent.mm.chatroom.ui.ChatroomInfoUI",true)
                        && !DiscoverPageCards.isSettingsActivityName("com.tencent.mm.ui.SingleChatInfoUI",false),
                "single and group chat information use the preference-card path");
        check(DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.profile.ui.ContactInfoUI", true)
                && !DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.wallet.pwd.ui.WalletPasswordSettingUI", true)
                && !DiscoverPageCards.isSettingsActivityName("com.tencent.mm.plugin.subapp.ui.pluginapp.AddMoreFriendsUI", false),
                "utility expansion requires known preference lists and preserves other page scopes");
        Activity activity = new Activity(); activity.getResources().metrics.density = 2f;
        ViewGroup content = new ViewGroup(activity); content.layout(0,0,1080,2400);
        android.widget.ScrollView scroll = new android.widget.ScrollView(activity);
        scroll.layout(0,0,1080,2400); content.addView(scroll);
        LinearLayout column = new LinearLayout(activity); column.setOrientation(LinearLayout.VERTICAL);
        column.layout(0,120,1080,2400); column.setPadding(0,50,0,20);
        Drawable nativeCanvas = new ColorDrawable(Color.WHITE); column.setBackground(nativeCanvas); scroll.addView(column);
        ImageView hero = new ImageView(activity); hero.layout(440,100,640,300); column.addView(hero);
        TextView title = new TextView(activity); title.setText("Permission description");
        title.layout(120,350,960,430); title.setClickable(true); column.addView(title);
        ViewGroup first = makeTextSettingRow(activity,"Location",12,true,true,false);
        ViewGroup second = makeTextSettingRow(activity,"Microphone",12,true,true,true);
        first.layout(48,500,1032,612); second.layout(48,612,1032,724);
        column.addView(first); column.addView(second);
        Drawable originalFirst = first.getBackground();
        LinearLayout group = new LinearLayout(activity); group.setOrientation(LinearLayout.VERTICAL);
        group.layout(48,748,1032,973); group.setBackground(new ColorDrawable(Color.WHITE));
        ViewGroup a = makeTextSettingRow(activity,"Feature A",12,true,true,false);
        ViewGroup b = makeTextSettingRow(activity,"Feature B",12,true,true,false);
        a.layout(0,0,984,112); b.layout(0,113,984,225);
        View divider = new View(activity); divider.layout(0,112,984,113);
        divider.setLayoutParams(new ViewGroup.LayoutParams(-1,1));
        Drawable line = new ColorDrawable(0x22000000); divider.setBackground(line);
        group.addView(a); group.addView(divider); group.addView(b); column.addView(group);
        TextView footer = new TextView(activity); footer.setText("System settings"); footer.setClickable(true);
        footer.layout(200,1000,880,1080); column.addView(footer);
        check(DiscoverPageCards.findSettingsList(content) == column, "finds static settings column in ScrollView");
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED,true);
        DiscoverPageCards.applyToList(column, scroll, 4);
        assertRadii(first,36f,36f,0f,0f,"static first row starts rounded card");
        assertRadii(second,0f,0f,36f,36f,"static second row closes card before native group gap");
        assertRadii(a,36f,36f,0f,0f,"nested permission group starts card");
        assertRadii(b,0f,0f,36f,36f,"nested permission group ends card");
        check(first.getPaddingLeft()==12 && column.getPaddingTop()==50 && column.getTop()==120,
                "existing static row margins and top inset do not gain another inset");
        check(hero.getBackground()==null && title.getBackground()==null && footer.getBackground()==null
                && title.isClickable() && footer.isClickable(), "hero, description and links retain layout and interaction");
        check(first.isClickable() && second.isClickable() && second.getChildAt(2) instanceof CompoundButton,
                "static list row targets and switches survive decoration");
        check(divider.getLayoutParams().height==1 && divider.getHeight()==1,
                "native group hairline does not grow into a spacer");
        Drawable styled = first.getBackground();
        DiscoverPageCards.styleVisibleRows(column); DiscoverPageCards.styleVisibleRows(column);
        check(first.getBackground()==styled && first.getPaddingLeft()==12,
                "repeat static styling reuses background and avoids padding accumulation");
        activity.getResources().configuration.uiMode=0x20;
        DiscoverPageCards.applyToList(column,scroll,4);
        check(((ColorDrawable)column.getBackground()).getColor()==0xFF0F1012,
                "static settings canvas follows dark mode");
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED,false); DiscoverPageCards.refresh();
        check(column.getBackground()==nativeCanvas && first.getBackground()==originalFirst
                && divider.getBackground()==line && first.getPaddingLeft()==12,
                "toggle off restores static rows, grouped rows, hairlines and canvas");
        column.addView(new EditText(activity));
        check(DiscoverPageCards.findSettingsList(content)==null, "editor forms are not restyled as static settings lists");

        androidx.core.widget.NestedScrollView nested = new androidx.core.widget.NestedScrollView(activity);
        nested.layout(0,0,1080,2400); LinearLayout options = new LinearLayout(activity);
        options.setOrientation(LinearLayout.VERTICAL); options.layout(0,0,1080,2400); nested.addView(options);
        ViewGroup one = makeTextSettingRow(activity,"One",0,true,true,false);
        ViewGroup two = makeTextSettingRow(activity,"Two",0,true,true,false);
        one.layout(0,0,1080,112); two.layout(0,112,1080,224); options.addView(one); options.addView(two);
        check(DiscoverPageCards.findSettingsList(nested)==options, "NestedScrollView uses same static list detection");
        WexStore.INSTANCE.putBool(DiscoverPageCards.KEY_SETTINGS_ENABLED,true);
        DiscoverPageCards.applyToList(options,nested,4);
        check(options.getPaddingLeft()==24 && one.getPaddingLeft()==0 && two.getPaddingLeft()==0,
                "column owns outer inset without doubling row padding");
        DiscoverPageCards.restoreList(options);
        ImageView leading = new ImageView(activity); leading.layout(0,20,40,60);
        one.addView(leading);
        DiscoverPageCards.applyToList(options,nested,4);
        check(one.getPaddingLeft()==32, "flush native icon receives 16dp inside the card");
        DiscoverPageCards.styleVisibleRows(options);
        check(one.getPaddingLeft()==32, "content inset stays stable on repeated styling");
        DiscoverPageCards.restoreList(options);
        check(one.getPaddingLeft()==0, "original content padding is restored when decoration is removed");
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
