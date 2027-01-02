package dev.weliquid.feature;

import android.app.Activity;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;

import androidx.appcompat.widget.ActionBarOverlayLayout;

import com.tencent.mm.plugin.scanner.ui.BaseScanUI;
import com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout;
import com.tencent.mm.ui.LauncherUI;
import com.tencent.mm.ui.MainSettingsUI;
import com.tencent.mm.ui.tools.TestTimeForChatting;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import dev.weliquid.xposed.XposedBridge;
import dev.weliquid.WexStore;

public final class WallpaperChecks {
    private static int assertions;

    private static void check(boolean ok, String msg) {
        assertions++;
        if (!ok) throw new AssertionError(msg);
    }

    static final class ConversationListView extends android.widget.ListView {
        ConversationListView(android.content.Context context) { super(context); }
    }

    private static ViewGroup loginBody(Activity owner) {
        ViewGroup body = new ViewGroup(owner);
        body.setId(0x7f0907e3);
        View label = new android.widget.TextView(owner);
        label.setId(0x7f0907ee);
        View icon = new ImageView(owner);
        icon.setId(0x7f0907e7);
        body.addView(label);
        body.addView(icon);
        return body;
    }

    private static void loginBanner(Activity owner, ViewGroup list, ViewGroup header, WallpaperUnderlay wallpaper) {
        ViewGroup other = new ViewGroup(owner);
        other.setId(0x7f0907eb);
        header.addView(other);
        ViewGroup panel = new ViewGroup(owner);
        panel.setId(other.getId());
        ViewGroup body = loginBody(owner);
        panel.addView(body);
        header.addView(panel);
        panel.height = body.height = 140;
        header.height = 460;
        check(DeviceLoginBanner.findContent(list, 1) == body, "tall combined header skips the unrelated tip with the same ID");
        check(DeviceLoginBanner.findContent(list, 0) == null, "scrolled-out headers do not scan conversation rows");
        panel.setVisibility(View.GONE);
        check(DeviceLoginBanner.findContent(list, 1) == null, "hidden device panel releases the card");
        panel.setVisibility(View.VISIBLE);

        Drawable outer = new ColorDrawable(0xffededed), inner = new ColorDrawable(0xffffffff);
        panel.setBackground(outer);
        body.setBackground(inner);
        wallpaper.onPreDraw();
        check(panel.getBackground() != outer && body.getBackground() != inner, "wallpaper can claim both fills first");
        Drawable surface = new Drawable();
        DeviceLoginBanner card = new DeviceLoginBanner(panel, surface);
        card.sync(body);
        wallpaper.onPreDraw();
        int writes = panel.backgroundWrites + body.backgroundWrites;
        for (int i = 0; i < 120; i++) card.sync(body);
        check(panel.getBackground() == surface && ((ColorDrawable) body.getBackground()).getColor() == 0
                && writes == panel.backgroundWrites + body.backgroundWrites, "stable card needs no background writes");
        card.restore();
        check(panel.getBackground() == outer && body.getBackground() == inner, "restore original host fills after wallpaper handoff");

        card.sync(body);
        Drawable rebound = new Drawable();
        panel.setBackground(rebound);
        ColorDrawable recolored = (ColorDrawable) body.getBackground();
        recolored.setColor(0xff334455);
        card.sync(body);
        check(panel.getBackground() == surface && ((ColorDrawable) body.getBackground()).getColor() == 0,
                "reuse the same card after simultaneous outer replacement and inner recoloring");
        body.setVisibility(View.GONE);
        ViewGroup replacement = loginBody(owner);
        panel.addView(replacement);
        check(DeviceLoginBanner.findContent(list, 1) == replacement, "hidden old content does not mask a rebound device");
        card.sync(replacement);
        check(body.getBackground() == recolored && replacement.getBackground() != null, "restore old body and style the new one");
        Drawable newest = new Drawable();
        replacement.setBackground(newest);
        card.restore();
        check(panel.getBackground() == rebound && replacement.getBackground() == newest, "teardown preserves later native changes");
        header.removeView(panel);
        header.removeView(other);
        check(DeviceLoginBanner.findContent(list, 1) == null, "logout removes the target");
    }

    public static void main(String[] args) throws Throwable {
        Path tempDir = Files.createTempDirectory("weliquid-wallpaper-img-");
        Path homeImg = tempDir.resolve("tab_bg_global.png");
        Path legacyImg = tempDir.resolve("tab_bg_0.png");
        Path globalImg = tempDir.resolve("global_bg_path.png");
        Files.write(homeImg, "home-v1".getBytes(StandardCharsets.UTF_8));
        Files.write(legacyImg, "legacy-v1".getBytes(StandardCharsets.UTF_8));
        Files.write(globalImg, "global-v1".getBytes(StandardCharsets.UTF_8));

        // 1. Register both features while disabled at cold start: hooks must still install unconditionally.
        WexStore store = WexStore.INSTANCE;
        store.bools.clear();
        store.strings.clear();
        HomeWallpaperFeature.init();
        GlobalBackgroundFeature.init();
        check(XposedBridge.hookCount(Activity.class, "onResume") >= 2,
                "both HomeWallpaperFeature and GlobalBackgroundFeature register onResume unconditionally when disabled at cold start");

        LauncherUI launcher = new LauncherUI();
        launcher.useGate = true;
        launcher.chatOpen = false;
        ViewGroup launcherDecor = (ViewGroup) launcher.getWindow().getDecorView();
        ViewGroup homePager = new ConversationListView(launcher);
        var pageFill = new android.graphics.drawable.ColorDrawable(0xffededed);
        homePager.setBackground(pageFill);
        View icon = new View(launcher);
        icon.setBackground(pageFill);
        ViewGroup header = new ViewGroup(launcher);
        header.setBackground(pageFill);
        homePager.addView(header);
        ViewGroup row = new ViewGroup(launcher);
        ViewGroup panel = new ViewGroup(launcher);
        panel.setBackground(pageFill);
        panel.addView(icon);
        row.addView(panel);
        homePager.addView(row);
        launcherDecor.addView(homePager);

        MainSettingsUI settingsAct = new MainSettingsUI();
        BaseScanUI scanAct = new BaseScanUI();

        XposedBridge.dispatchAfter(Activity.class, "onResume", launcher);
        XposedBridge.dispatchAfter(Activity.class, "onResume", settingsAct);
        XposedBridge.dispatchAfter(Activity.class, "onResume", scanAct);
        check(launcherDecor.findViewWithTag(HomeWallpaperFeature.OVERLAY_TAG) == null
                        && launcherDecor.findViewWithTag("mdl_global_bg_overlay") == null,
                "disabled wallpapers mount no overlays at startup");

        // 2. Enable home wallpaper live after startup via refresh(): mounts on LauncherUI ONLY.
        store.putBool(HomeWallpaperFeature.KEY_ENABLED, true);
        store.putString(GlobalWallpaper.KEY_PATH, homeImg.toString());
        GlobalWallpaper.writeAlpha(70);
        store.putBool("tab_bg_original", false);
        HomeWallpaperFeature.refresh();
        Handler.drain();

        ImageView homeOverlay = (ImageView) launcherDecor.findViewWithTag(HomeWallpaperFeature.OVERLAY_TAG);
        check(homeOverlay != null && homeOverlay.getVisibility() == View.VISIBLE
                        && homeOverlay.getScaleType() == ImageView.ScaleType.CENTER_CROP
                        && launcherDecor.getChildAt(0) == homePager && homeOverlay.translationZ < 0f
                        && !homeOverlay.clickable && !homeOverlay.focusable,
                "HomeWallpaperFeature live refresh mounts non-interactive full-screen ImageView on LauncherUI");
        check(homePager.getBackground() != pageFill && icon.getBackground() == pageFill,
                "wallpaper clears the list surface and preserves icons");
        check(header.getBackground() == pageFill && panel.getBackground() != pageFill,
                "keep pull header opaque while clearing nested conversation panels");
        loginBanner(launcher, homePager, header, (WallpaperUnderlay) homeOverlay);
        ViewGroup emptyFooter = new ViewGroup(launcher);
        emptyFooter.setId(2131300414);
        Drawable footerFill = new ColorDrawable(0xffffffff);
        emptyFooter.setBackground(footerFill);
        homePager.addView(emptyFooter);
        for (int height : new int[]{120, 900, 1800}) {
            emptyFooter.height = height;
            ((WallpaperUnderlay) homeOverlay).onPreDraw();
            check(((ColorDrawable) emptyFooter.getBackground()).getColor() == 0,
                    "short and empty filtered lists keep the stretched footer transparent");
        }
        emptyFooter.setVisibility(View.GONE);
        ((WallpaperUnderlay) homeOverlay).onPreDraw();
        check(emptyFooter.getBackground() == footerFill, "hidden footer restores native fill");
        panel.setBackground(pageFill);
        ((WallpaperUnderlay) homeOverlay).onPreDraw();
        check(panel.getBackground() != pageFill && icon.getBackground() == pageFill,
                "rebinding a conversation without layout clears restored panel backgrounds");
        int beforeSlide = homePager.invalidations;
        homePager.x = -480;
        ((WallpaperUnderlay) homeOverlay).onPreDraw();
        homePager.x = 0;
        ((WallpaperUnderlay) homeOverlay).onPreDraw();
        ((WallpaperUnderlay) homeOverlay).onPreDraw();
        check(homePager.invalidations == beforeSlide + 2, "refresh both slide and final position, then stop");
        check(homeOverlay.getImageAlpha() == 70,
                "HomeWallpaperFeature sets alpha=70/255");
        check(settingsAct.getWindow().getDecorView().findViewWithTag(HomeWallpaperFeature.OVERLAY_TAG) == null
                        && scanAct.getWindow().getDecorView().findViewWithTag(HomeWallpaperFeature.OVERLAY_TAG) == null,
                "HomeWallpaperFeature never mounts on secondary or blacklisted pages");

        // Ensure no per-frame spam and repeated refresh with same bitmap skips redundant setImageDrawable writes.
        int writesBefore = homeOverlay.drawableWrites;
        XposedBridge.dispatchAfter(Activity.class, "onWindowFocusChanged", launcher, Boolean.TRUE);
        check(homeOverlay.drawableWrites == writesBefore,
                "identical home wallpaper bitmap is not redundantly reassigned on focus change");

        // 3. Repeated opacity adjustments must ALL take effect (regression for old OVERLAYS.clear() bug).
        store.putBool("tab_bg_original", true);
        HomeWallpaperFeature.refresh();
        Handler.drain();
        check(homeOverlay.getImageAlpha() == 255, "original mode bypasses saved wallpaper attenuation");
        store.putBool("tab_bg_original", false);
        GlobalWallpaper.writeAlpha(128);
        HomeWallpaperFeature.refresh();
        Handler.drain();
        check(homeOverlay.getImageAlpha() == 128,
                "first HomeWallpaperFeature opacity update applies");
        GlobalWallpaper.writeAlpha(200);
        HomeWallpaperFeature.refresh();
        Handler.drain();
        check(homeOverlay.getImageAlpha() == 200,
                "second HomeWallpaperFeature opacity update also applies without losing tracked overlay");

        // 4. Same-path photo replacement reloads fresh BitmapDrawable immediately on refresh().
        Files.write(homeImg, "home-v2-different-bytes".getBytes(StandardCharsets.UTF_8));
        HomeWallpaperFeature.refresh();
        Handler.drain();
        BitmapDrawable replacedHomeDrawable = (BitmapDrawable) homeOverlay.getDrawable();
        check(replacedHomeDrawable != null && "home-v2-different-bytes".equals(replacedHomeDrawable.getBitmap().signature),
                "same-path replacement reloads fresh home wallpaper bitmap live");

        // 5. Chat foreground hides overlay (GONE); leaving chat restores overlay (VISIBLE).
        launcher.chatOpen = true;
        XposedBridge.dispatchAfter(LauncherUI.class, "onSettle", launcher, Boolean.TRUE);
        Handler.drain();
        check(homeOverlay.getVisibility() == View.GONE,
                "entering chat inside LauncherUI hides home wallpaper overlay");

        XposedBridge.dispatchBefore(LauncherUI.class, "closeChatting", launcher);
        check(homeOverlay.getVisibility() == View.VISIBLE, "first slide frame has wallpaper before chat flag flips");
        launcher.chatOpen = false;
        XposedBridge.dispatchAfter(LauncherUI.class, "closeChatting", launcher);
        check(homeOverlay.getVisibility() == View.VISIBLE, "home wallpaper returns before queued callbacks");
        Handler.drain();
        check(homeOverlay.getVisibility() == View.VISIBLE,
                "closing chat restores home wallpaper overlay");

        // The launcher can resume with the home flag set before the chat is restored.
        ChattingUILayout chatView = new ChattingUILayout(launcher);
        launcherDecor.addView(chatView);
        XposedBridge.dispatchCtor(chatView);
        XposedBridge.dispatchAfter(Activity.class, "onResume", launcher);
        Handler.drain();
        check(homeOverlay.getVisibility() == View.GONE, "picker return cannot reveal home behind a visible chat");
        launcher.useGate = false;
        HomeWallpaperFeature.apply(launcher);
        Handler.drain();
        homeOverlay = (ImageView) launcherDecor.findViewWithTag(HomeWallpaperFeature.OVERLAY_TAG);
        check(homeOverlay != null && homeOverlay.getVisibility() == View.GONE,
                "structural fallback hides home wallpaper when visible ChattingUILayout is attached");
        chatView.setVisibility(View.GONE);
        chatView.getViewTreeObserver().dispatchGlobalLayout();
        Handler.drain();
        check(homeOverlay.getVisibility() == View.VISIBLE,
                "structural fallback restores home wallpaper when ChattingUILayout hides");
        launcherDecor.removeView(chatView);
        launcher.useGate = true;

        // 5b. Secondary Activity navigation hides LauncherUI decor (!isShown): home wallpaper stays visible (no flash).
        launcherDecor.setVisibility(View.INVISIBLE);
        HomeWallpaperFeature.refresh();
        Handler.drain();
        check(homeOverlay.getVisibility() == View.VISIBLE,
                "fallback home wallpaper stays VISIBLE when LauncherUI decor hides behind secondary Activity");
        launcherDecor.setVisibility(View.VISIBLE);

        // 5c. Real WeChat 8.0.76 scoped hierarchy: homeRoot(huh) sibling below TestTimeForChatting.
        LauncherUI scopedLauncher = new LauncherUI();
        scopedLauncher.useGate = true;
        scopedLauncher.chatOpen = false;
        ViewGroup scopedDecor = (ViewGroup) scopedLauncher.getWindow().getDecorView();
        FrameLayout ucp = new FrameLayout(scopedLauncher);
        FrameLayout huh = new FrameLayout(scopedLauncher);
        ActionBarOverlayLayout abOverlay = new ActionBarOverlayLayout(scopedLauncher);
        FrameLayout content = new FrameLayout(scopedLauncher);
        content.setId(android.R.id.content);
        FrameLayout homeTabContent = new FrameLayout(scopedLauncher);
        content.addView(homeTabContent);
        abOverlay.addView(content);
        huh.addView(abOverlay);
        TestTimeForChatting chatHost = new TestTimeForChatting(scopedLauncher);
        ChattingUILayout scopedChat = new ChattingUILayout(scopedLauncher);
        chatHost.addView(scopedChat);
        ucp.addView(huh);
        ucp.addView(chatHost);
        scopedDecor.addView(ucp);

        XposedBridge.dispatchAfter(Activity.class, "onResume", scopedLauncher);
        ImageView scopedOverlay = (ImageView) scopedDecor.findViewWithTag(HomeWallpaperFeature.OVERLAY_TAG);
        check(scopedOverlay != null && scopedOverlay.getParent() == huh
                        && huh.getChildAt(0) == abOverlay && scopedOverlay.translationZ < 0f
                        && ucp.getChildAt(ucp.getChildCount() - 1) == chatHost,
                "scoped LauncherUI mounts home wallpaper at top of huh home container, strictly below TestTimeForChatting");
        FrameLayout vas = new FrameLayout(scopedLauncher);
        ucp.addView(vas);
        check(WallpaperUnderlay.find(vas) == null, "VAS cannot inherit the sliding home branch");
        store.putBool(GlobalBackgroundFeature.KEY_ENABLED, true);
        store.putString(GlobalBackgroundFeature.KEY_PATH, globalImg.toString());
        GlobalBackgroundFeature.apply(scopedLauncher);
        check(WallpaperUnderlay.find(homeTabContent) == scopedOverlay, "home list prefers home wallpaper");
        check(WallpaperUnderlay.find(vas) != null && WallpaperUnderlay.find(vas).getParent() == scopedDecor,
                "VAS list and lenses sample the stationary window wallpaper");
        store.putBool(GlobalBackgroundFeature.KEY_ENABLED, false);
        GlobalBackgroundFeature.apply(scopedLauncher);
        // Opening embedded chat keeps wallpaper VISIBLE inside huh so it never flashes off while sliding away.
        scopedLauncher.chatOpen = true;
        XposedBridge.dispatchAfter(LauncherUI.class, "onSettle", scopedLauncher, Boolean.TRUE);
        Handler.drain();
        check(scopedOverlay.getVisibility() == View.VISIBLE && scopedOverlay.getParent() == huh,
                "opening embedded chat keeps scoped home wallpaper VISIBLE while TestTimeForChatting slides above it");
        // Secondary Activity hiding LauncherUI decor keeps scoped wallpaper VISIBLE as well.
        scopedDecor.setVisibility(View.INVISIBLE);
        HomeWallpaperFeature.refresh();
        Handler.drain();
        check(scopedOverlay.getVisibility() == View.VISIBLE,
                "secondary Activity transition keeps scoped home wallpaper VISIBLE without flash");
        scopedDecor.setVisibility(View.VISIBLE);
        scopedLauncher.chatOpen = false;
        XposedBridge.dispatchBefore(Activity.class, "onDestroy", scopedLauncher);
        check(scopedDecor.findViewWithTag(HomeWallpaperFeature.OVERLAY_TAG) == null,
                "onDestroy removes scoped home wallpaper cleanly from huh");

        // 6. Legacy tab_bg_0 fallback when tab_bg_global is cleared; alpha=0 or disabling removes overlay.
        store.putString(GlobalWallpaper.KEY_PATH, "");
        store.putString("tab_bg_0", legacyImg.toString());
        HomeWallpaperFeature.refresh();
        Handler.drain();
        homeOverlay = (ImageView) launcherDecor.findViewWithTag(HomeWallpaperFeature.OVERLAY_TAG);
        check(homeOverlay != null && "legacy-v1".equals(((BitmapDrawable) homeOverlay.getDrawable()).getBitmap().signature),
                "HomeWallpaperFeature falls back to legacy tab_bg_0 when tab_bg_global is empty");

        GlobalWallpaper.writeAlpha(0);
        HomeWallpaperFeature.refresh();
        Handler.drain();
        check(launcherDecor.findViewWithTag(HomeWallpaperFeature.OVERLAY_TAG) == null,
                "alpha=0 removes home wallpaper overlay cleanly");
        check(panel.getBackground() == pageFill, "restore nested conversation panels");
        check(homePager.getBackground() == pageFill, "removing wallpaper restores the list surface");

        GlobalWallpaper.writeAlpha(160);
        store.putString(GlobalWallpaper.KEY_PATH, homeImg.toString());
        HomeWallpaperFeature.refresh();
        Handler.drain();
        check(launcherDecor.findViewWithTag(HomeWallpaperFeature.OVERLAY_TAG) != null,
                "re-enabling alpha>0 remounts home wallpaper overlay");

        store.putBool(HomeWallpaperFeature.KEY_ENABLED, false);
        HomeWallpaperFeature.refresh();
        Handler.drain();
        check(launcherDecor.findViewWithTag(HomeWallpaperFeature.OVERLAY_TAG) == null,
                "disabling tab_bg_enabled removes home wallpaper overlay immediately");

        // 7. GlobalBackgroundFeature: applies to home & settings, skips blacklisted scan, supports live toggle/opacity/status bar.
        store.putBool(GlobalBackgroundFeature.KEY_ENABLED, true);
        store.putString(GlobalBackgroundFeature.KEY_PATH, globalImg.toString());
        store.putString(GlobalBackgroundFeature.KEY_OPACITY, "0.35");
        store.putBool(GlobalBackgroundFeature.KEY_STATUS_BAR, true);
        GlobalBackgroundFeature.refresh();
        Handler.drain();

        ImageView globalHome = (ImageView) launcherDecor.findViewWithTag("mdl_global_bg_overlay");
        ImageView globalSet = (ImageView) settingsAct.getWindow().getDecorView().findViewWithTag("mdl_global_bg_overlay");
        check(launcherDecor.getChildAt(0) == homePager && globalHome.translationZ < 0,
                "global wallpaper preserves native startup child indices");
        check(globalHome != null && globalSet != null,
                "GlobalBackgroundFeature mounts overlay on LauncherUI and secondary MainSettingsUI");
        check(scanAct.getWindow().getDecorView().findViewWithTag("mdl_global_bg_overlay") == null,
                "GlobalBackgroundFeature skips blacklisted BaseScanUI");
        var sheet = new com.tencent.mm.ui.halfscreen.HalfScreenTransparentActivity();
        GlobalBackgroundFeature.apply(sheet);
        check(sheet.getWindow().getDecorView().findViewWithTag("mdl_global_bg_overlay") == null,
                "group mention sheet leaves the underlying chat visible");
        var imageSend = new com.tencent.mm.ui.chatting.SendImgProxyUI();
        GlobalBackgroundFeature.apply(imageSend);
        check(imageSend.getWindow().getDecorView().findViewWithTag("mdl_global_bg_overlay") == null,
                "sending images through the translucent proxy never mounts the global wallpaper");
        var notificationChat = new com.tencent.mm.ui.chatting.variants.ChattingMainUI();
        GlobalBackgroundFeature.apply(notificationChat);
        check(notificationChat.getWindow().getDecorView().findViewWithTag("mdl_global_bg_overlay") != null,
                "opaque chat opened from the notification shade keeps its wallpaper");
        notificationChat.getTheme().translucent = true;
        GlobalBackgroundFeature.apply(notificationChat);
        check(notificationChat.getWindow().getDecorView().findViewWithTag("mdl_global_bg_overlay") == null,
                "in-app notification chat preserves the activity behind the sheet");
        check(Math.abs(globalSet.getImageAlpha() / 255f - 0.35f) < 0.01f
                        && settingsAct.getWindow().getStatusBarColor() == 0,
                "GlobalBackgroundFeature sets configured opacity and transparent status bar");

        // Disabling transparent status bar restores original status color, while keeping overlay.
        store.putBool(GlobalBackgroundFeature.KEY_STATUS_BAR, false);
        GlobalBackgroundFeature.refresh();
        Handler.drain();
        check(settingsAct.getWindow().getStatusBarColor() == 0xFFEDEDED
                        && settingsAct.getWindow().getDecorView().findViewWithTag("mdl_global_bg_overlay") != null,
                "disabling global_bg_transparent_status_bar restores original status bar color");

        // Both home wallpaper and global background enabled simultaneously do NOT thrash cache.
        store.putBool(HomeWallpaperFeature.KEY_ENABLED, true);
        GlobalWallpaper.writeAlpha(90);
        HomeWallpaperFeature.refresh();
        GlobalBackgroundFeature.refresh();
        Handler.drain();
        int decodesBeforeBoth = BitmapFactory.decodeCalls;
        HomeWallpaperFeature.refresh();
        GlobalBackgroundFeature.refresh();
        Handler.drain();
        check(BitmapFactory.decodeCalls == decodesBeforeBoth,
                "concurrent home + global wallpapers hit multi-entry cache with zero extra decodes");

        // Disabling global_bg_enabled removes overlay immediately (regression for old stuck-overlay bug).
        store.putBool(GlobalBackgroundFeature.KEY_ENABLED, false);
        GlobalBackgroundFeature.refresh();
        Handler.drain();
        check(launcherDecor.findViewWithTag("mdl_global_bg_overlay") == null
                        && settingsAct.getWindow().getDecorView().findViewWithTag("mdl_global_bg_overlay") == null,
                "disabling global_bg_enabled removes global background overlays live");

        // Activity destroy cleans up everything.
        store.putBool(GlobalBackgroundFeature.KEY_ENABLED, true);
        store.putBool(GlobalBackgroundFeature.KEY_STATUS_BAR, true);
        GlobalBackgroundFeature.refresh();
        HomeWallpaperFeature.refresh();
        Handler.drain();
        XposedBridge.dispatchBefore(Activity.class, "onDestroy", settingsAct);
        check(settingsAct.getWindow().getStatusBarColor() == 0xFFEDEDED
                        && settingsAct.getWindow().getDecorView().findViewWithTag("mdl_global_bg_overlay") == null,
                "onDestroy removes GlobalBackgroundFeature overlay and restores status bar color");

        XposedBridge.dispatchBefore(Activity.class, "onDestroy", launcher);
        check(launcherDecor.findViewWithTag(HomeWallpaperFeature.OVERLAY_TAG) == null
                        && launcherDecor.findViewWithTag("mdl_global_bg_overlay") == null,
                "onDestroy removes both overlays from LauncherUI");

        System.out.println("PASS: custom wallpaper and global background (" + assertions + " assertions; host doubles)");
    }
}
