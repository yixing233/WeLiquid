package dev.weliquid.feature;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.text.TextUtils;
import android.view.MenuItem;
import android.view.PixelCopy;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.WrapperListAdapter;

import dev.weliquid.WexStore;

public final class PlusMenuCardChecks {
    private static int checks;

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) {
            throw new AssertionError("FAIL: " + message);
        }
    }

    private static ViewGroup makeMenuRow(Context context, String labelText) {
        ViewGroup row = new ViewGroup(context);
        row.setBackground(new ColorDrawable(0xFF4C4C4C));
        row.setLayoutParams(new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 132)); // excessive 66dp -> clamped to 48dp
        ImageView icon = new ImageView(context);
        icon.layout(0, 0, 48, 48);
        ViewGroup textWrapper = new ViewGroup(context);
        textWrapper.setPadding(0, 0, 40, 0);
        TextView title = new TextView(context);
        title.setText(labelText);
        title.setPadding(0, 0, 32, 0);
        ViewGroup.MarginLayoutParams titleLp = new ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.setMargins(0, 0, 36, 0);
        title.setLayoutParams(titleLp);
        title.setTextColor(android.content.res.ColorStateList.valueOf(0xFFFFFFFF));
        textWrapper.addView(title);
        View innerHairline = new View(context);
        innerHairline.layout(0, 95, 360, 97);
        row.addView(icon);
        row.addView(textWrapper);
        row.addView(innerHairline);
        return row;
    }

    private static TextView rowTitle(ViewGroup row) {
        ViewGroup wrapper = (ViewGroup) row.getChildAt(1);
        return (TextView) wrapper.getChildAt(0);
    }

    public static void main(String[] args) throws ReflectiveOperationException {
        WexStore.INSTANCE.putBool(HomeTopBarCards.KEY_ENABLED, true);
        PixelCopy.mockSuccess = true;
        PixelCopy.requestCount = 0;
        PlusMenuCard.init();

        Activity lightActivity = new Activity();
        lightActivity.getResources().metrics.density = 2f;
        lightActivity.getResources().configuration.uiMode = 0x10;
        Context lightCtx = new ContextWrapper(lightActivity);

        // 1. Rejects non-home popups & single-label views
        LinearLayout nonMenu = new LinearLayout(lightCtx);
        nonMenu.setOrientation(LinearLayout.VERTICAL);
        nonMenu.addView(makeMenuRow(lightCtx, "复制"));
        nonMenu.addView(makeMenuRow(lightCtx, "转发"));
        nonMenu.addView(makeMenuRow(lightCtx, "删除"));
        PopupWindow chatActionPopup = new PopupWindow();
        ColorDrawable origNonMenuBg = new ColorDrawable(0xFF222222);
        chatActionPopup.setBackgroundDrawable(origNonMenuBg);
        chatActionPopup.setContentView(nonMenu);
        chatActionPopup.showAsDropDown(new View(lightCtx));
        check(chatActionPopup.getBackground() == origNonMenuBg
                        && !(nonMenu.getBackground() instanceof PlusMenuCard.MenuCardSurface),
                "chat action menu is strictly ignored");

        LinearLayout singleLabel = new LinearLayout(lightCtx);
        singleLabel.setOrientation(LinearLayout.VERTICAL);
        singleLabel.addView(makeMenuRow(lightCtx, "扫一扫"));
        singleLabel.addView(makeMenuRow(lightCtx, "其他无关"));
        check(PlusMenuCard.findMenuTarget(singleLabel) == null,
                "single-label menu is rejected to avoid false positives");

        // 2. Light mode ListView popup with shadowHost + decorView + arrow + lazy pre-draw population
        ViewGroup decorView = new ViewGroup(lightCtx);
        decorView.setBackground(new ColorDrawable(0xFF222222));
        decorView.setPadding(54, 54, 54, 54);
        ViewGroup shell = new ViewGroup(lightCtx);
        shell.setBackground(new ColorDrawable(0xFF333333));
        shell.setPadding(16, 16, 16, 16);
        decorView.addView(shell);
        ImageView arrow = new ImageView(lightCtx);
        arrow.layout(300, 0, 340, 20);
        shell.addView(arrow);

        ListView list = new ListView(lightCtx);
        list.screenX = 620;
        list.screenY = 180;
        list.layout(24, 16, 284, 376);
        list.setSelector(new ColorDrawable(0xFF555555));
        shell.addView(list);

        PopupWindow listPopup = new PopupWindow();
        listPopup.setBackgroundDrawable(new ColorDrawable(0xFF4C4C4C));
        listPopup.setElevation(16f);
        listPopup.setWidth(260);
        listPopup.setHeight(360);
        listPopup.setContentView(shell);
        listPopup.showAsDropDown(new View(lightCtx));
        check(shell.getViewTreeObserver().listeners.size() == 1,
                "lazy popup registers bounded pre-draw listener before Frame 1");

        ViewGroup row1 = makeMenuRow(lightCtx, "发起群聊");
        ViewGroup row2 = makeMenuRow(lightCtx, "添加朋友");
        ViewGroup row3 = makeMenuRow(lightCtx, "扫一扫");
        list.addView(row1);
        list.addView(row2);
        list.addView(row3);
        shell.getViewTreeObserver().dispatchPreDraw();
        Handler.drain();

        check(shell.getViewTreeObserver().listeners.isEmpty()
                        && !shell.getViewTreeObserver().lastPreDrawResult,
                "pre-draw listener removes itself and returns false to skip stale narrow Frame 0 when resized");
        check(((ColorDrawable) listPopup.getBackground()).getColor() == Color.TRANSPARENT
                        && listPopup.getElevation() == 0f,
                "native PopupWindow dark 9-patch background and elevation cleared");
        check(((ColorDrawable) shell.getBackground()).getColor() == Color.TRANSPARENT
                        && ((ColorDrawable) decorView.getBackground()).getColor() == Color.TRANSPARENT
                        && shell.getPaddingLeft() == 24 && shell.getPaddingTop() == 16
                        && shell.getPaddingRight() == 24 && shell.getPaddingBottom() == 28
                        && decorView.getPaddingLeft() == 0 && decorView.getPaddingTop() == 0
                        && decorView.getPaddingRight() == 0 && decorView.getPaddingBottom() == 0
                        && !shell.getClipChildren() && !shell.getClipToPadding()
                        && !decorView.getClipChildren() && !decorView.getClipToPadding(),
                "immediate shadowHost reserves (12,8,12,14)dp shadow margin while outer decorView clears 9-patch padding");
        check(arrow.getVisibility() == View.GONE, "native pointer triangle arrow hidden");
        check(list.getClipToOutline() && list.getElevation() == 20f && list.getPaddingLeft() == 12
                        && list.getScaleX() == 1f && list.getScaleY() == 1f && list.getAlpha() == 1f,
                "card has 18dp clip outline, 10dp elevation (20px), 6dp padding (12px), and zero competing entrance transform");
        Outline out = new Outline();
        list.getOutlineProvider().getOutline(list, out);
        check(!out.empty && Math.abs(out.radius - 36f) < 0.1f, "card outline corner is 18dp (36px at 2x)");
        check(list.getBackground() instanceof PlusMenuCard.MenuCardSurface,
                "ListView receives MenuCardSurface");
        check(((ColorDrawable) list.getSelector()).getColor() == Color.TRANSPARENT
                        && list.getDivider() instanceof PlusMenuCard.InsetDividerDrawable
                        && list.getDividerHeight() == 1 && !list.headerDividers && list.footerDividers
                        && !list.verticalScrollBarEnabled && list.overScrollMode == View.OVER_SCROLL_NEVER,
                "ListView uses InsetDividerDrawable, hides vertical scrollbar, and disables overscroll");
        check(row1.getMinimumHeight() == 96 && row1.getPaddingLeft() == 20
                        && row1.getLayoutParams().height == 96
                        && row1.getBackground() instanceof PlusMenuCard.RowRippleDrawable,
                "menu row gets 48dp minHeight, 10dp horizontal padding, clamped 48dp height, and 12dp pill ripple");
        TextView row1Title = rowTitle(row1);
        ViewGroup row1Wrapper = (ViewGroup) row1.getChildAt(1);
        check(row1Title.singleLine && row1Title.maxLines == 1 && row1Title.ellipsize == TextUtils.TruncateAt.END
                        && row1Title.getPaddingRight() == 0 && row1Wrapper.getPaddingRight() == 0
                        && ((ViewGroup.MarginLayoutParams) row1Title.getLayoutParams()).rightMargin == 0,
                "row title enforces singleLine/ellipsize=END and trims excessive right padding & margin");
        check(listPopup.getWidth() >= 332 + 48,
                "popup width includes shadowHost horizontal margin (24dp) without squeezing rows");

        // 3. Synchronous GPU RenderNode backdrop recording + LiquidGlassLayer alignment (8dp blur + 40% tint)
        PlusMenuCard.MenuCardSurface surface = (PlusMenuCard.MenuCardSurface) list.getBackground();
        View lightDecor = lightActivity.getWindow().getDecorView();
        int copiesBeforeDraw = PixelCopy.requestCount;
        int drawsBefore = lightDecor.drawCount;
        Canvas blurCanvas = new Canvas();
        surface.setBounds(0, 0, 260, 360);
        surface.draw(blurCanvas);
        check(lightDecor.drawCount == drawsBefore + 1
                        && PixelCopy.requestCount == copiesBeforeDraw
                        && surface.hasBackdrop(),
                "1st draw synchronously records LauncherUI decorView into RenderNode without PixelCopy latency");
        check(blurCanvas.drawnNodes.size() == 1
                        && blurCanvas.drawnNodes.get(0).renderEffect != null
                        && Math.abs(blurCanvas.drawnNodes.get(0).renderEffect.radiusX - 16f) < 0.1f
                        && blurCanvas.drawnFills.size() >= 1
                        && ((blurCanvas.drawnFills.get(0).color >>> 24) & 0xFF) == 102
                        && blurCanvas.drawnStrokes.size() == 2
                        && blurCanvas.drawnStrokes.get(0).color == 0x1C000000,
                "LIQUID GPU path uses 8dp blur (16px at 2x), 40% (102/255) tint, Light #1C000000 border, and specular highlight");

        LiquidGlassSettings custom = new LiquidGlassSettings();
        custom.refraction=1.5f;custom.edgeWidth=12;custom.dispersion=.6f;custom.saturation=.7f;custom.highlight=0;
        GlassMaterialSettings.value=custom;ChatGlassSurface.blurDp=0;
        PlusMenuCard.refresh();Handler.drain();
        Canvas localCanvas=new Canvas();surface.draw(localCanvas);
        android.graphics.RuntimeShader lens=(android.graphics.RuntimeShader)field(surface,"dispersionShader");
        android.graphics.RuntimeShader colors=(android.graphics.RuntimeShader)field(surface,"colorShader");
        check(lens.floats.get("refractionAmount")[0]==-72f && lens.floats.get("refractionHeight")[0]==24f,
                "open menu applies independent refraction and width even at zero blur");
        check(lens.floats.get("chromaticAberration")[0]==.6f && colors.floats.get("in_saturation")[0]==.7f,
                "open menu uses independent dispersion and saturation");
        android.graphics.Paint highlight=(android.graphics.Paint)field(surface,"highlightPaint");
        check(((LinearGradient)highlight.getShader()).color0>>>24==0,"independent highlight zero removes bright edge");
        GlassMaterialSettings.value=new LiquidGlassSettings();ChatGlassSurface.blurDp=8;
        PlusMenuCard.refresh();Handler.drain();surface.draw(new Canvas());
        check(((LinearGradient)highlight.getShader()).color0>>>24==0x99,"restoring material refreshes menu highlight immediately");

        // User opacity=30% is honored without artificial 0x78 floor
        ChatGlassSurface.opacity = 30;
        listPopup.dismiss();
        check(!surface.hasBackdrop(), "dismiss clears stale backdrop so next open captures fresh scrolled content");
        int prevUpdateCalls = listPopup.updateCalls;
        listPopup.setWidth(200);
        listPopup.setHeight(200);
        listPopup.showAsDropDown(new View(lightCtx));
        Handler.drain();
        check(listPopup.getWidth() >= 380 && listPopup.updateCalls == prevUpdateCalls,
                "2nd open pre-sizes width/height in beforeHookedMethod with zero popup.update() animation jitter");
        Canvas customOpacityCanvas = new Canvas();
        surface.setBounds(0, 0, 260, 360);
        surface.draw(customOpacityCanvas);
        check(customOpacityCanvas.drawnNodes.size() == 1
                        && ((customOpacityCanvas.drawnFills.get(0).color >>> 24) & 0xFF) == 77,
                "2nd open synchronously re-captures backdrop and respects user opacity=30% (alpha=77)");

        // 4. Fallback chain: direct draw throw -> PixelCopy fallback -> frosted white >= 0xEE on PixelCopy failure
        lightDecor.throwOnDraw = true;
        listPopup.dismiss();
        listPopup.showAsDropDown(new View(lightCtx));
        Handler.drain();
        Canvas triggerFallbackCanvas = new Canvas();
        surface.setBounds(0, 0, 260, 360);
        surface.draw(triggerFallbackCanvas);
        check(triggerFallbackCanvas.drawnNodes.isEmpty(),
                "when synchronous decorView draw throws, frame immediately renders safe frosted fallback and requests PixelCopy");
        Handler.drain();
        Canvas pixelCopyCanvas = new Canvas();
        surface.draw(pixelCopyCanvas);
        check(PixelCopy.requestCount > copiesBeforeDraw && surface.hasBackdrop()
                        && pixelCopyCanvas.drawnNodes.size() == 1,
                "PixelCopy fallback recovers blur on next frame if direct draw throws");

        PixelCopy.mockSuccess = false;
        listPopup.dismiss();
        listPopup.showAsDropDown(new View(lightCtx));
        Handler.drain();
        Canvas fallbackCanvas = new Canvas();
        surface.setBounds(0, 0, 260, 360);
        surface.draw(fallbackCanvas);
        Handler.drain();
        LinearGradient fillGrad = (LinearGradient) fallbackCanvas.drawnFills.get(0).shader;
        check(!surface.hasBackdrop() && fallbackCanvas.drawnNodes.isEmpty()
                        && ((fillGrad.color0 >>> 24) & 0xFF) >= 0xEE
                        && ((fillGrad.color1 >>> 24) & 0xFF) >= 0xEE,
                "when both direct draw and PixelCopy fail, high-opacity frosted fallback (>= 0xEE) holds even at opacity=30");
        lightDecor.throwOnDraw = false;
        PixelCopy.mockSuccess = true;
        ChatGlassSurface.opacity = LiquidGlassLayer.AUTO_OPACITY;

        // 4b. Non-Activity host Context resolves LauncherUI root via anchor and HomeTopBarCards.activeRootView()
        Context plainCtx = new Context();
        ViewGroup plainHost = new ViewGroup(plainCtx);
        plainHost.layout(600, 180, 960, 580);
        plainHost.screenX = 600;
        plainHost.screenY = 180;
        PopupWindow anchorOnlyPopup = new PopupWindow();
        anchorOnlyPopup.setContentView(plainHost);
        View attachedAnchorRoot = new ViewGroup(lightCtx);
        attachedAnchorRoot.layout(0, 0, 1080, 2400);
        View anchorBtn = new View(plainCtx);
        ((ViewGroup) attachedAnchorRoot).addView(anchorBtn);
        PlusMenuCard.Target dummyTarget = new PlusMenuCard.Target(plainHost);
        // Bind via showAsDropDown path with two recognizable rows
        LinearLayout appCtxMenu = new LinearLayout(plainCtx);
        appCtxMenu.setOrientation(LinearLayout.VERTICAL);
        appCtxMenu.screenX = 600;
        appCtxMenu.screenY = 180;
        appCtxMenu.layout(600, 180, 960, 580);
        appCtxMenu.addView(makeMenuRow(plainCtx, "发起群聊"));
        appCtxMenu.addView(makeMenuRow(plainCtx, "添加朋友"));
        PopupWindow appCtxPopup = new PopupWindow();
        appCtxPopup.setContentView(appCtxMenu);
        appCtxPopup.showAsDropDown(anchorBtn);
        Handler.drain();
        PlusMenuCard.MenuCardSurface appCtxSurface = (PlusMenuCard.MenuCardSurface) appCtxMenu.getBackground();
        appCtxSurface.setBounds(0, 0, 360, 400);
        Canvas anchorCanvas = new Canvas();
        appCtxSurface.draw(anchorCanvas);
        check(attachedAnchorRoot.drawCount >= 1 && anchorCanvas.drawnNodes.size() == 1,
                "non-Activity PopupWindow resolves LauncherUI root via anchor view");
        HomeTopBarCards.mockRootView = attachedAnchorRoot;
        int prevAnchorRootDraws = attachedAnchorRoot.drawCount;
        appCtxPopup.dismiss();
        View detachedAnchor = new View(plainCtx);
        appCtxPopup.showAsDropDown(detachedAnchor);
        Handler.drain();
        Canvas activeToolbarCanvas = new Canvas();
        appCtxSurface.draw(activeToolbarCanvas);
        check(attachedAnchorRoot.drawCount > prevAnchorRootDraws && activeToolbarCanvas.drawnNodes.size() == 1,
                "non-Activity PopupWindow falls back to HomeTopBarCards.activeRootView()");
        HomeTopBarCards.mockRootView = null;

        // 5. Dark mode FROSTED (65% = 166 tint alpha) + late MenuGroup 6 rows + PLAIN mode
        PixelCopy.mockSuccess = true;
        ChatGlassSurface.opacity = LiquidGlassLayer.AUTO_OPACITY;
        Activity darkActivity = new Activity();
        darkActivity.getResources().metrics.density = 2f;
        darkActivity.getResources().configuration.uiMode = 0x20;
        Context darkCtx = new ContextWrapper(darkActivity);
        ViewGroup darkDecor = new ViewGroup(darkCtx);
        ViewGroup darkShadow = new ViewGroup(darkCtx);
        darkDecor.addView(darkShadow);
        LinearLayout darkMenu = new LinearLayout(darkCtx);
        darkMenu.setOrientation(LinearLayout.VERTICAL);
        darkShadow.addView(darkMenu);

        String[] names = {"发起群聊", "添加朋友", "扫一扫", "收付款"};
        for (int i = 0; i < names.length; i++) {
            ViewGroup r = makeMenuRow(darkCtx, names[i]);
            r.layout(0, i * 96, 360, (i + 1) * 96);
            darkMenu.addView(r);
        }
        darkMenu.layout(24, 16, 384, 500);
        PopupWindow darkPopup = new PopupWindow();
        darkPopup.setContentView(darkShadow);
        ChatGlassSurface.mode = ChatGlassSurface.FROSTED;
        darkPopup.showAtLocation(new View(darkCtx), 0, 0, 0);
        Handler.drain();

        PlusMenuCard.MenuCardSurface darkSurface = (PlusMenuCard.MenuCardSurface) darkMenu.getBackground();
        Canvas darkCanvas = new Canvas();
        darkSurface.setBounds(0, 0, 360, 400);
        darkSurface.draw(darkCanvas);
        check(darkSurface.hasBackdrop()
                        && darkCanvas.drawnNodes.size() == 1
                        && darkCanvas.drawnNodes.get(0).renderEffect != null
                        && ((darkCanvas.drawnFills.get(0).color >>> 24) & 0xFF) == 166
                        && darkCanvas.drawnStrokes.size() == 1
                        && darkCanvas.drawnStrokes.get(0).color == 0x2EFFFFFF,
                "Dark FROSTED synchronously records backdrop, uses 65% (166/255) tint, and renders delicate stroke");

        int heightBeforeExtra = darkPopup.getHeight();
        LinearLayout extraGroup = new LinearLayout(darkCtx);
        extraGroup.setOrientation(LinearLayout.VERTICAL);
        extraGroup.setTag("wex_plus_menu_extra_group");
        ViewGroup readRow = makeMenuRow(darkCtx, "一键已读");
        readRow.layout(0, 0, 360, 96);
        ViewGroup settingsRow = makeMenuRow(darkCtx, "WeLiquid");
        settingsRow.layout(0, 96, 360, 192);
        extraGroup.addView(readRow);
        extraGroup.addView(settingsRow);
        darkMenu.addView(extraGroup);
        Handler.drain();
        check(extraGroup.getDividerDrawable() instanceof PlusMenuCard.InsetDividerDrawable
                        && extraGroup.getShowDividers() == LinearLayout.SHOW_DIVIDER_MIDDLE
                        && readRow.getBackground() instanceof PlusMenuCard.RowRippleDrawable
                        && settingsRow.getBackground() instanceof PlusMenuCard.RowRippleDrawable
                        && rowTitle(readRow).getTextColors().getDefaultColor() == 0xFFF2F2F2,
                "injected extra rows match native row ripple pills and adaptive dark ink");
        check(darkPopup.getHeight() > heightBeforeExtra && darkPopup.getHeight() >= 6 * 96 + 44,
                "late MenuGroup injection expands PopupWindow height for all 6 rows + shadowHost padding");

        // PLAIN mode skips blur and renders solid #25262A
        ChatGlassSurface.mode = ChatGlassSurface.PLAIN;
        darkPopup.dismiss();
        darkPopup.showAsDropDown(new View(darkCtx));
        Handler.drain();
        Canvas plainCanvas = new Canvas();
        darkSurface.setBounds(0, 0, 360, 400);
        darkSurface.draw(plainCanvas);
        check(!darkSurface.hasBackdrop() && plainCanvas.drawnNodes.isEmpty()
                        && plainCanvas.drawnFills.get(0).color == 0xFF25262A
                        && plainCanvas.drawnStrokes.get(0).color == 0x1FFFFFFF,
                "PLAIN Dark mode skips blur and uses solid #25262A surface + subtle stroke");

        // 6. Empty ListView with MenuItem ListAdapter (WeChat's initial Frame 0) pre-sizes in beforeHookedMethod -> 0 update jitter
        final MenuItem[] menuItems = new MenuItem[]{
                () -> "发起群聊", () -> "添加朋友", () -> "扫一扫", () -> "收付款"
        };
        ListAdapter innerAdapter = new ListAdapter() {
            @Override public int getCount() { return menuItems.length; }
            @Override public Object getItem(int position) { return menuItems[position]; }
        };
        ListView emptyAdapterList = new ListView(lightCtx);
        emptyAdapterList.setAdapter(new WrapperListAdapter() {
            @Override public ListAdapter getWrappedAdapter() { return innerAdapter; }
            @Override public int getCount() { return innerAdapter.getCount(); }
            @Override public Object getItem(int position) { return innerAdapter.getItem(position); }
        });
        PopupWindow adapterPopup = new PopupWindow();
        adapterPopup.setWidth(260); // narrow native width
        adapterPopup.setHeight(320);
        adapterPopup.setContentView(emptyAdapterList); // content == host, parent == null before show
        adapterPopup.showAsDropDown(new View(lightCtx));
        Handler.drain();
        check(adapterPopup.getWidth() >= 340 + 48 && adapterPopup.updateCalls == 0,
                "empty ListView with MenuItem ListAdapter pre-sizes in beforeHookedMethod with ZERO popup.update() jump");
        check(emptyAdapterList.getBackground() instanceof PlusMenuCard.MenuCardSurface,
                "empty ListView receives MenuCardSurface before Frame 0 draws");

        // 6b. ListView + off-screen FooterView MenuGroup fits all 6 rows on open with ZERO mid-scroll expansion
        PlusMenuExtra.mockExpectedExtraRows = 2;
        ListAdapter footerBackedAdapter = new WrapperListAdapter() {
            @Override public ListAdapter getWrappedAdapter() { return innerAdapter; }
            @Override public int getCount() { return innerAdapter.getCount() + 1; } // +1 footer view wrapper
            @Override public Object getItem(int position) {
                return position < menuItems.length ? menuItems[position] : null;
            }
        };
        ListView scrolledFooterList = new ListView(lightCtx);
        scrolledFooterList.setAdapter(footerBackedAdapter);
        scrolledFooterList.setFooterViewsCount(1);
        for (int i = 0; i < 4; i++) {
            ViewGroup row = makeMenuRow(lightCtx, menuItems[i].getTitle().toString());
            row.layout(0, i * 96, 360, (i + 1) * 96);
            scrolledFooterList.addView(row);
        }
        LinearLayout offscreenFooterGroup = new LinearLayout(lightCtx);
        offscreenFooterGroup.setOrientation(LinearLayout.VERTICAL);
        offscreenFooterGroup.setTag("wex_plus_menu_extra_group");
        ViewGroup offscreenRead = makeMenuRow(lightCtx, "一键已读");
        ViewGroup offscreenSettings = makeMenuRow(lightCtx, "WeLiquid");
        offscreenFooterGroup.addView(offscreenRead);
        offscreenFooterGroup.addView(offscreenSettings);
        PlusMenuExtra.mockGroups.put(scrolledFooterList, offscreenFooterGroup);

        PopupWindow scrolledFooterPopup = new PopupWindow();
        scrolledFooterPopup.setWidth(360);
        scrolledFooterPopup.setHeight(390);
        scrolledFooterPopup.setContentView(scrolledFooterList);
        scrolledFooterPopup.showAsDropDown(new View(lightCtx));
        PlusMenuExtra.notifySynced(scrolledFooterList);
        Handler.drain();
        check(scrolledFooterPopup.getHeight() >= 6 * 96 + 44
                        && offscreenFooterGroup.getShowDividers()
                        == (LinearLayout.SHOW_DIVIDER_BEGINNING | LinearLayout.SHOW_DIVIDER_MIDDLE)
                        && offscreenRead.getBackground() instanceof PlusMenuCard.RowRippleDrawable
                        && offscreenSettings.getBackground() instanceof PlusMenuCard.RowRippleDrawable,
                "ListView with off-screen footer MenuGroup fits all 6 rows, adds leading divider, and pre-styles footer rows on open");

        int updatesBeforeScroll = scrolledFooterPopup.updateCalls;
        scrolledFooterList.addView(offscreenFooterGroup);
        Handler.drain();
        check(scrolledFooterPopup.updateCalls == updatesBeforeScroll,
                "scrolling footer MenuGroup into visible viewport causes ZERO mid-scroll height expansion");
        PlusMenuExtra.mockExpectedExtraRows = 0;
        PlusMenuExtra.mockGroups.clear();

        // 6c. Nested tall WeChat row compression, ListView divider self-healing, and tall-row height tracking
        LinearLayout nestedRow = new LinearLayout(lightCtx);
        nestedRow.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout innerBox = new LinearLayout(lightCtx);
        LinearLayout.LayoutParams innerBoxLp = new ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 170);
        ((ViewGroup.MarginLayoutParams) innerBoxLp).setMargins(12, 14, 10, 14);
        innerBox.setLayoutParams(innerBoxLp);
        innerBox.setMinimumHeight(170);
        innerBox.setPadding(18, 16, 6, 16);
        ImageView nestedIcon = new ImageView(lightCtx);
        nestedIcon.setLayoutParams(new ViewGroup.MarginLayoutParams(64, 64));
        nestedIcon.layout(0, 0, 64, 64);
        TextView nestedTitle = new TextView(lightCtx);
        nestedTitle.setText("发起群聊");
        nestedTitle.setMinimumHeight(170);
        nestedTitle.setPadding(8, 14, 24, 14);
        ViewGroup.MarginLayoutParams nestedTitleLp = new ViewGroup.MarginLayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, 170);
        nestedTitleLp.setMargins(0, 12, 0, 12);
        nestedTitle.setLayoutParams(nestedTitleLp);
        innerBox.addView(nestedIcon);
        innerBox.addView(nestedTitle);
        nestedRow.addView(innerBox);

        ViewGroup nestedRow2 = makeMenuRow(lightCtx, "添加朋友");
        nestedRow2.layout(0, 96, 360, 192);
        ListView nestedList = new ListView(lightCtx);
        nestedList.addView(nestedRow);
        nestedList.addView(nestedRow2);
        LinearLayout nestedExtra = new LinearLayout(lightCtx);
        nestedExtra.setOrientation(LinearLayout.VERTICAL);
        nestedExtra.setTag("wex_plus_menu_extra_group");
        ViewGroup nestedRead = makeMenuRow(lightCtx, "一键已读");
        nestedRead.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
        ViewGroup nestedSettings = makeMenuRow(lightCtx, "WeLiquid");
        nestedSettings.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
        nestedExtra.addView(nestedRead);
        nestedExtra.addView(nestedSettings);
        nestedList.addView(nestedExtra);

        ChatGlassSurface.mode = ChatGlassSurface.PLAIN;
        PopupWindow nestedPopup = new PopupWindow();
        nestedPopup.setContentView(nestedList);
        nestedPopup.showAsDropDown(new View(lightCtx));
        Handler.drain();

        check(innerBox.getLayoutParams().height == ViewGroup.LayoutParams.WRAP_CONTENT
                        && innerBox.getMinimumHeight() == 96
                        && innerBox.getPaddingTop() == 0 && innerBox.getPaddingBottom() == 0
                        && innerBox.getPaddingLeft() == 18 && innerBox.getPaddingRight() == 6
                        && ((ViewGroup.MarginLayoutParams) innerBox.getLayoutParams()).topMargin == 0
                        && ((ViewGroup.MarginLayoutParams) innerBox.getLayoutParams()).bottomMargin == 0,
                "nested tall container inside WRAP_CONTENT native row is compressed vertically without disturbing horizontal alignment");
        check(nestedTitle.getLayoutParams().height == ViewGroup.LayoutParams.WRAP_CONTENT
                        && nestedTitle.getMinimumHeight() == 0
                        && nestedTitle.getPaddingTop() == 0 && nestedTitle.getPaddingBottom() == 0
                        && ((ViewGroup.MarginLayoutParams) nestedTitle.getLayoutParams()).topMargin == 0
                        && ((ViewGroup.MarginLayoutParams) nestedTitle.getLayoutParams()).bottomMargin == 0
                        && nestedIcon.getLayoutParams().height == 64,
                "nested TextView vertical bloat is stripped while ImageView dimensions stay intact");
        check(nestedExtra.getShowDividers() == (LinearLayout.SHOW_DIVIDER_BEGINNING | LinearLayout.SHOW_DIVIDER_MIDDLE),
                "ListView host enables leading + middle dividers on extraGroup");

        // Simulate WeChat resetting ListView divider after show() returns; layout pass self-heals it even in PLAIN mode
        nestedList.setDivider(null);
        nestedList.setDividerHeight(0);
        nestedList.layout(24, 16, 384, 520);
        check(nestedList.getDivider() instanceof PlusMenuCard.InsetDividerDrawable
                        && nestedList.getDividerHeight() == 1,
                "ListView divider and height self-heal when host resets them on layout even in PLAIN mode");
        ChatGlassSurface.mode = ChatGlassSurface.LIQUID;

        // Tall native rows (e.g. 65dp = 130px large font) are NOT truncated to 52dp
        ListView tallList = new ListView(lightCtx);
        for (String name : names) {
            ViewGroup r = makeMenuRow(lightCtx, name);
            r.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
            r.layout(0, 0, 360, 130);
            tallList.addView(r);
        }
        LinearLayout tallExtra = new LinearLayout(lightCtx);
        tallExtra.setOrientation(LinearLayout.VERTICAL);
        tallExtra.setTag("wex_plus_menu_extra_group");
        ViewGroup tallRead = makeMenuRow(lightCtx, "一键已读");
        tallRead.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
        ViewGroup tallSettings = makeMenuRow(lightCtx, "WeLiquid");
        tallSettings.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
        tallExtra.addView(tallRead);
        tallExtra.addView(tallSettings);
        tallList.addView(tallExtra);

        PopupWindow tallPopup = new PopupWindow();
        tallPopup.setContentView(tallList);
        tallPopup.showAsDropDown(new View(lightCtx));
        Handler.drain();
        check(tallPopup.getHeight() >= 6 * 130 + 6 + 24 + 44
                        && tallRead.getMinimumHeight() == 130
                        && tallSettings.getMinimumHeight() == 130,
                "tall native rows (65dp) are measured without 52dp truncation and synchronize extra row minHeight");

        // 7. Disabled top_floating_cards leaves popup untouched
        WexStore.INSTANCE.putBool(HomeTopBarCards.KEY_ENABLED, false);
        LinearLayout disabledMenu = new LinearLayout(lightCtx);
        disabledMenu.setOrientation(LinearLayout.VERTICAL);
        disabledMenu.addView(makeMenuRow(lightCtx, "发起群聊"));
        disabledMenu.addView(makeMenuRow(lightCtx, "添加朋友"));
        PopupWindow disabledPopup = new PopupWindow();
        ColorDrawable origDisabledBg = new ColorDrawable(0xFF4C4C4C);
        disabledPopup.setBackgroundDrawable(origDisabledBg);
        disabledPopup.setContentView(disabledMenu);
        disabledPopup.showAsDropDown(new View(lightCtx));
        check(disabledPopup.getBackground() == origDisabledBg && disabledMenu.getBackground() == null,
                "disabling top_floating_cards leaves home + popup completely native");

        System.out.println("GREEN PlusMenuCardChecks: " + checks + " assertions passed");
    }
    private static Object field(Object value,String name) throws ReflectiveOperationException {
        java.lang.reflect.Field field=value.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(value);
    }
}
