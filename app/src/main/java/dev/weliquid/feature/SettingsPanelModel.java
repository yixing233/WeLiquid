package dev.weliquid.feature;

import android.app.Activity;
import android.os.Bundle;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import dev.weliquid.WexStore;

/**
 * Data contract between the module and the isolated Material3 settings panel.
 * The Compose side never touches WexStore, feature classes or host objects.
 */
final class SettingsPanelModel {

    private static final String LOG_PATH = "/sdcard/Android/media/com.tencent.mm/Mdl/log.txt";
    /** 首页四页共用壁纸不透明度。 */
    private static final String TAB_ALPHA_PREFIX = "tab_bg_alpha_";
    private static final String TAB_ALPHA_KEY = TAB_ALPHA_PREFIX + "0";
    private static final int TAB_ALPHA_DEFAULT = 255;

    final Bundle values = new Bundle();
    final Map<String, Function<String, String>> writers = new HashMap<>();
    final Map<String, Runnable> actions = new HashMap<>();
    final Map<String, Function<String, String>> readers = new HashMap<>();

    private final Activity activity;

    private SettingsPanelModel(Activity activity) { this.activity = activity; }

    static SettingsPanelModel build(final Activity activity) {
        SettingsPanelModel model = new SettingsPanelModel(activity);
        model.collect();
        return model;
    }

    private void collect() {
        // ---------- 首页 ----------
        flag("top_scan_enabled", false);
        flag("tool_scan", true);
        flag("tool_group", true);
        flag("tool_qrcode", true);
        flag("tool_pay", true);
        flag("tool_friend", true);
        flag("conversation_filter_enabled", false);
        flag("conversation_cards_enabled", false, FeedCards::refresh);
        flag("conversation_open_motion", true, FeedCards::refresh);
        flag("device_card_enabled", false, FeedCards::refresh);
        flag("fold_card_enabled", false, FeedCards::refresh);
        flag("mini_search_enabled", false, FeedCards::refresh);
        flag("forward_sheet_enabled", false, InteractionGlass::refresh);
        flag("sheet_glass_enabled", false, InteractionGlass::refresh);
        flag("sheet_motion_enabled", false, InteractionGlass::refresh);
        flag("delete_card_enabled", false, InteractionGlass::refresh);
        flag("message_keep_recalled", false, MessageRecall::refresh);
        flag(ChatJumpToBottom.KEY, false, ChatJumpToBottom::refresh);
        flag("chat_swipe_quote", false, SwipeQuote::refresh);
        flag("contacts_search_only", false);
        flag("profile_quick_remark", false);
        flag("chat_album_sheet", false);
        flag("moments_direct_album", false);
        flag("moments_like_egg", false);
        flag("moments_like_confetti", false);
        flag("notification_quick_reply", false, NotificationReply::refresh);
        flag("notification_delay", false, NotificationReply::refresh);
        flag("notification_pull", false, NotificationReply::refresh);
        flag("notification_hold", false, NotificationReply::refresh);
        flag("notification_blur", false, NotificationReply::refresh);
        flag("notification_bubbles", false, NotificationReply::refresh);
        flag("notification_bubble_keep", false, NotificationReply::refresh);
        number("conversation_cards_corner_dp", 16, 0, 40, FeedCards::refresh);
        flag("moments_cards_enabled", true, FeedCards::refresh);
        flag("moments_comment_cards_enabled", false, FeedCards::refresh);
        number("moments_cards_corner_dp", 18, 0, 40, FeedCards::refresh);
        number(MomentsHeader.KEY, 0, 0, 3, FeedCards::refresh);
        flag("bottom_bar_enabled", false, () -> NavigationBarFeature.refresh());
        flag("home_side_panel_enabled", false);
        flag("top_profile_enabled", false);
        flag("top_search_bar", true);
        flag(HomeTopBarCards.KEY_ENABLED, true, () -> {
            HomeTopBarCards.refresh();
            NativeTopBarCards.refresh();
        });
        flag(HomeTopBarCards.KEY_HIDE_TITLE, true, HomeTopBarCards::refresh);
        flag(HomeTopBarCards.KEY_OVERLAY, true, () -> {
            HomeTopBarCards.refresh();
            NativeTopBarCards.refresh();
        });
        flag(HomeTopBarCards.KEY_PROGRESSIVE, true, () -> {
            HomeTopBarCards.refresh();
            NativeTopBarCards.refresh();
        });
        flag(MomentsTopBarCards.KEY_ENABLED, true, MomentsTopBarCards::refresh);
        flag(MomentsTopBarCards.KEY_PROGRESSIVE, true, MomentsTopBarCards::refresh);
        flag(DiscoverPageCards.KEY_CONTACTS_ENABLED, true, DiscoverPageCards::refresh);
        flag(DiscoverPageCards.KEY_ENABLED, true, DiscoverPageCards::refresh);
        flag(DiscoverPageCards.KEY_ME_ENABLED, true, DiscoverPageCards::refresh);
        flag(DiscoverPageCards.KEY_SETTINGS_ENABLED, true, DiscoverPageCards::refresh);
        flag(FriendAddedTime.KEY, true);
        for (DiscoverPageCards.PageCard page : DiscoverPageCards.PageCard.values()) {
            SettingsChanges.registerPageCard(page.key);
            flag(page.key, true, DiscoverPageCards::refresh);
        }
        text("top_title", "");
        text("top_search_hint", "");
        // top_nickname / top_status / top_dot_color 已无功能读取，面板不再提供；已保存的值保持原样。
        image("top_avatar_path");
        flag("mark_all_read_enabled", false);
        actions.put("sampleMessage", () -> SampleMessage.schedule(activity));
        actions.put("markAllRead", () -> MarkAllReadFeature.markAllRead(activity));

        // ---------- 首页底栏 ----------
        flag("nav_bar_use_floating", true, NavigationBarFeature::refresh);
        values.putString("nav_bar_glass_mode",
                String.valueOf(readInt("nav_bar_glass_mode", NavigationBarFeature.flag("nav_bar_use_backdrop", true) ? 2 : 0, 0, 2)));
        writers.put("nav_bar_glass_mode", requested -> {
            int mode = clamp(requested, 0, 2);
            SettingsChanges.saveString("nav_bar_glass_mode", String.valueOf(mode));
            SettingsChanges.saveBool("nav_bar_use_backdrop", mode != 0);
            refreshGlassSurfaces();
            return String.valueOf(readInt("nav_bar_glass_mode", mode, 0, 2));
        });
        number("nav_bar_blur_radius", 8, 0, 40, SettingsPanelModel::refreshGlassSurfaces);
        glassNumber(LiquidGlassSettings.REFRACTION, 200);
        glassNumber(LiquidGlassSettings.EDGE_WIDTH, 48);
        glassNumber(LiquidGlassSettings.DISPERSION, 100);
        glassNumber(LiquidGlassSettings.HIGHLIGHT, 200);
        glassNumber(LiquidGlassSettings.SATURATION, 200);
        for (String component : GlassMaterialSettings.COMPONENTS) {
            String prefix = GlassMaterialSettings.prefix(component);
            flag(prefix + "follow_global", true, SettingsPanelModel::refreshGlassSurfaces);
            number(prefix + "mode", 2, 0, 2, SettingsPanelModel::refreshGlassSurfaces);
            glassNumber(prefix + "blur", 40);
            glassNumber(prefix + "opacity", 100);
            glassNumber(prefix + "refraction", 200);
            glassNumber(prefix + "edge_width", 48);
            glassNumber(prefix + "dispersion", 100);
            glassNumber(prefix + "highlight", 200);
            glassNumber(prefix + "saturation", 200);
        }
        // 表面不透明度：留空 = 按材质默认（液态玻璃 40%、毛玻璃 65%），面板据此显示「默认」并可恢复。
        values.putString(NavigationBarFeature.KEY_OPACITY, surfaceOpacity());
        writers.put(NavigationBarFeature.KEY_OPACITY, requested -> {
            String value = requested == null || requested.trim().isEmpty() ? ""
                    : String.valueOf(clamp(requested, 0, 100));
            boolean saved = SettingsChanges.saveString(NavigationBarFeature.KEY_OPACITY, value);
            String actual = surfaceOpacity();
            if (!saved && !actual.equals(value)) SettingsShell.toast(activity, "保存未确认，请重试");
            refreshGlassSurfaces();
            return actual;
        });
        number("nav_bar_scale", 100, 50, 150, NavigationBarFeature::refresh);
        flag("nav_bar_use_wechat_icons", false, NavigationBarFeature::refresh);
        flag("nav_bar_hide_labels", false, NavigationBarFeature::refresh);
        flag("nav_bar_show_finder_badge", true, NavigationBarFeature::refresh);
        flag("nav_bar_animate_page_change", true, NavigationBarFeature::refresh);
        flag("nav_bar_auto_hide_on_scroll", false, NavigationBarFeature::refresh);
        flag("nav_bar_dynamic_gravity_highlight", false, NavigationBarFeature::refresh);

        // ---------- 聊天 ----------
        flag("floating_chat_header_enabled", true, FloatingChatHeaderFeature::refresh);
        choice("floating_chat_header_layout_style", "SEPARATED");
        number("floating_chat_header_side_margin", 12, 0, 32, FloatingChatHeaderFeature::refresh);
        number("floating_chat_header_top_gap", 4, 0, 24, FloatingChatHeaderFeature::refresh);
        number("floating_chat_header_extra_gap", 8, 0, 24, FloatingChatHeaderFeature::refresh);
        number("floating_chat_header_corner_radius", 24, 0, 32, FloatingChatHeaderFeature::refresh);
        number("floating_chat_header_elevation", 4, 0, 16, FloatingChatHeaderFeature::refresh);
        number("floating_chat_header_component_gap", 8, 0, 24, FloatingChatHeaderFeature::refresh);

        flag("chat_toolbar_enabled", false, ChatToolbarFeature::refresh);
        text("chat_toolbar_enabled_items", "");
        flag("floating_chat_footer_enabled", false, FloatingChatFooterFeature::refresh);
        choice("floating_chat_footer_layout_style", "INTEGRATED", FloatingChatFooterFeature::refresh);
        number("floating_chat_footer_bottom_gap", 8, 0, 24, FloatingChatFooterFeature::refresh);
        number("floating_chat_footer_side_margin", 12, 0, 32, FloatingChatFooterFeature::refresh);
        number("floating_chat_footer_component_gap", 8, 0, 24, FloatingChatFooterFeature::refresh);
        number("floating_chat_footer_corner_radius", 24, 0, 32, FloatingChatFooterFeature::refresh);
        number("floating_chat_footer_elevation", 4, 0, 16, FloatingChatFooterFeature::refresh);
        flag("floating_chat_footer_panel_above", true, FloatingChatFooterFeature::refresh);
        number("floating_chat_footer_more_height_dp", 220, 220, 360, FloatingChatFooterFeature::refresh);

        flag(ChatAvatarGrouping.KEY_SEND_MOTION, true, ChatAvatarGrouping::refresh);
        flag(ChatAvatarGrouping.KEY_RECALL_MOTION, true, ChatAvatarGrouping::refresh);
        flag(ChatAvatarGrouping.KEY_GROUPING, true, ChatAvatarGrouping::refresh);
        flag(ChatMessageGrouping.KEY_ENABLED, true, ChatAvatarGrouping::refresh);
        number(ChatMessageGrouping.KEY_GAP, 4, 2, 12, ChatAvatarGrouping::refresh);
        flag(ChatAvatarGrouping.KEY_BOTTOM_ALIGN, true, ChatAvatarGrouping::refresh);
        flag(ChatMessageCards.KEY_IMAGES, true, ChatMessageCards::refresh);
        flag(ChatMessageCards.KEY_CARDS, true, ChatMessageCards::refresh);
        number(ChatMessageCards.KEY_CORNER, 12, 0, 40, ChatMessageCards::refresh);
        flag(ChatMessageCards.KEY_VOICE, true, ChatMessageCards::refresh);
        number(ChatMessageCards.KEY_VOICE_CORNER, 12, 0, 40, ChatMessageCards::refresh);
        flag(ChatMessageCards.KEY_STICKERS, true, ChatMessageCards::refresh);
        number(ChatMessageCards.KEY_STICKER_CORNER, 12, 0, 40, ChatMessageCards::refresh);
        flag(MessageMenuCard.KEY_CHAT_GLASS, true, MessageMenuCard::refresh);
        flag(MessageMenuCard.KEY_HOME_GLASS, true, MessageMenuCard::refresh);
        flag(MessageMenuCard.KEY_HOME_SHADOW, true, MessageMenuCard::refresh);

        // ---------- 气泡 ----------
        flag("bubble_enabled", false, BubbleApply::refresh);
        values.putString("bubble_mode", String.valueOf(BubbleSettings.mode()));
        writers.put("bubble_mode", requested -> {
            int mode = clamp(requested, 0, 3);
            SettingsChanges.saveString("bubble_mode", String.valueOf(mode));
            BubbleApply.refresh();
            return String.valueOf(BubbleSettings.mode());
        });
        values.putString("bubble_glass_blur_dp", String.valueOf(BubbleSettings.blurDp()));
        bubbleNumber("bubble_glass_blur_dp", 0, 40);
        values.putString("bubble_glass_tint", String.valueOf(BubbleSettings.tintAlpha()));
        bubbleNumber("bubble_glass_tint", 0, 255);
        flag(LiquidGlassSettings.BUBBLE_FOLLOWS_GLOBAL, true, SettingsPanelModel::refreshBubbleGlass);
        glassNumber("bubble_glass_refraction", 200, SettingsPanelModel::refreshBubbleGlass);
        glassNumber("bubble_glass_edge_width", 48, SettingsPanelModel::refreshBubbleGlass);
        glassNumber("bubble_glass_dispersion", 100, SettingsPanelModel::refreshBubbleGlass);
        glassNumber("bubble_glass_highlight", 200, SettingsPanelModel::refreshBubbleGlass);
        glassNumber("bubble_glass_saturation", 200, SettingsPanelModel::refreshBubbleGlass);
        values.putString("bubble_corner_radius_dp", String.valueOf(BubbleSettings.cornerDp()));
        bubbleNumber("bubble_corner_radius_dp", 0, 40);
        values.putString("bubble_bg_alpha", String.valueOf(BubbleSettings.imageAlpha()));
        bubbleNumber("bubble_bg_alpha", 0, 255);
        image("bubble_bg_path_peer");
        image("bubble_bg_path_self");

        // ---------- 更多 ----------
        flag("global_bg_enabled", false, GlobalBackgroundFeature::refresh);
        image("global_bg_path");
        values.putString("global_bg_opacity", String.valueOf(Math.round(GlobalBackgroundFeature.opacity() * 100f)));
        writers.put("global_bg_opacity", requested -> {
            int percent = clamp(requested, GlobalBackgroundFeature.MIN_OPACITY, GlobalBackgroundFeature.MAX_OPACITY);
            SettingsChanges.saveString("global_bg_opacity", String.valueOf(percent / 100f));
            GlobalBackgroundFeature.refresh();
            return String.valueOf(Math.round(GlobalBackgroundFeature.opacity() * 100f));
        });
        flag("global_bg_transparent_status_bar", false, GlobalBackgroundFeature::refresh);

        // ---------- 首页四页壁纸 ----------
        flag("tab_bg_enabled", false, HomeWallpaperFeature::refresh);
        flag("tab_bg_original", true, HomeWallpaperFeature::refresh);
        image(GlobalWallpaper.KEY_PATH);
        values.putString("tab_bg_alpha", String.valueOf(tabAlphaPercent()));
        writers.put("tab_bg_alpha", requested -> {
            int percent = clamp(requested, 0, 100);
            String stored = String.valueOf(Math.round(percent * 255f / 100f));
            for (int page = 0; page < 4; page++) {
                if (!SettingsChanges.saveString(TAB_ALPHA_PREFIX + page, stored)) {
                    SettingsShell.toast(activity, "保存未确认，请重试");
                    break;
                }
            }
            HomeWallpaperFeature.refresh();
            return String.valueOf(tabAlphaPercent());
        });

        // ---------- 头像圆角 ----------
        flag(AvatarCornerFeature.KEY_ENABLED, false, AvatarCornerFeature::refresh);
        number(AvatarCornerFeature.KEY_PERCENT, AvatarCornerFeature.DEFAULT_PERCENT,
                AvatarCornerFeature.MIN_PERCENT, AvatarCornerFeature.MAX_PERCENT, AvatarCornerFeature::refresh);

        flag(LocationPrivacy.KEY_ENABLED, false);
        actions.put("updateLocation", () -> SettingsShell.updateLocation(activity));

        // ---------- 关于 ----------
        flag("log_enabled", true);
        actions.put("restart", () -> SettingsShell.performRestart(activity));
        actions.put("copyDiagnostic", this::copyDiagnostic);

        // ---------- 动态列表 ----------
        readers.put("tools", ignored -> String.join(",", ChatToolbarFeature.toolNames()));
        readers.put("pending", ignored -> String.valueOf(SettingsChanges.hasPending()));
        readers.put("version", ignored -> version());
        readers.put("activation", ignored -> FeatureBootstrap.isInitialized()
                ? "已激活 · 当前微信进程已加载" : "未激活 · 请在 LSPosed 中启用并重启微信");
        readers.put("logText", ignored -> {
            try {
                return LogPreview.read(new File(LOG_PATH));
            } catch (Throwable error) {
                return "读取日志失败：" + error.getClass().getSimpleName() + "\n路径：" + LOG_PATH;
            }
        });
        for (String name : ChatToolbarFeature.toolNames()) {
            actions.put("toolUp:" + name, () -> ChatToolbarFeature.moveTool(name, -1));
            actions.put("toolDown:" + name, () -> ChatToolbarFeature.moveTool(name, 1));
        }
    }

    // ---------- helpers ----------

    private static void refreshGlassSurfaces() {
        LiquidGlassSettings.refresh();
        GlassMaterialSettings.refresh();
        NavigationBarFeature.refresh();
        FloatingChatHeaderFeature.refresh();
        FloatingChatFooterFeature.refresh();
        ChatToolbarFeature.refresh();
        // The conversation group tabs card shares this material; a host refresh re-dresses it.
        ConversationGroupingFeature.refreshHostLabels();
        // So do the home top bar cards.
        HomeTopBarCards.refresh();
        MomentsTopBarCards.refresh();
        NativeTopBarCards.refresh();
        MessageMenuCard.refresh();
        PlusMenuCard.refresh();
        ChatMessageCards.refresh();
        FeedCards.refresh();
        DiscoverPageCards.refresh();
        if (BubbleSettings.enabled() && BubbleSettings.isGlass(BubbleSettings.mode()) && LiquidGlassSettings.bubbleFollowsGlobal()) BubbleApply.refresh();
    }

    private static void refreshBubbleGlass() {
        LiquidGlassSettings.refreshBubble();
        BubbleApply.refresh();
    }

    /** Stored opacity percent, or "" when the material default applies. */
    private static String surfaceOpacity() {
        int value = BubbleSettings.readInt(NavigationBarFeature.KEY_OPACITY, -1, -1, 100);
        return value < 0 ? "" : String.valueOf(value);
    }

    private void flag(String key, boolean def) { flag(key, def, null); }

    private void flag(String key, boolean def, Runnable after) {
        values.putString(key, String.valueOf(SettingsChanges.getBool(WexStore.INSTANCE, key, def)));
        writers.put(key, requested -> {
            boolean next = "true".equals(requested);
            boolean saved = SettingsChanges.saveBool(key, next);
            boolean actual = SettingsChanges.getBool(WexStore.INSTANCE, key, def);
            if (!saved && actual != next) SettingsShell.toast(activity, "保存未确认，请重试");
            if (after != null) after.run();
            return String.valueOf(actual);
        });
    }

    private void text(String key, String def) {
        values.putString(key, SettingsChanges.getString(WexStore.INSTANCE, key, def));
        writers.put(key, requested -> {
            String next = requested == null ? "" : requested;
            if (!SettingsChanges.saveString(key, next)) SettingsShell.toast(activity, "保存未确认，请重试");
            return SettingsChanges.getString(WexStore.INSTANCE, key, def);
        });
    }

    private void choice(String key, String def) { choice(key, def, null); }

    private void choice(String key, String def, Runnable after) {
        values.putString(key, SettingsChanges.getString(WexStore.INSTANCE, key, def));
        writers.put(key, requested -> {
            String next = requested == null ? "" : requested;
            if (!SettingsChanges.saveString(key, next)) SettingsShell.toast(activity, "保存未确认，请重试");
            String actual = SettingsChanges.getString(WexStore.INSTANCE, key, def);
            if (after != null) after.run();
            return actual;
        });
    }

    private void image(String key) { actions.put("pick:" + key, () -> new PickCallback(activity).pick(key)); }

    private void number(String key, int def, int min, int max) { number(key, def, min, max, null); }

    /** Blank retains the material default and enables the slider's restore-default action. */
    private void glassNumber(String key, int max) {
        glassNumber(key, max, SettingsPanelModel::refreshGlassSurfaces);
    }

    private void glassNumber(String key, int max, Runnable refresh) {
        values.putString(key, glassValue(key, max));
        writers.put(key, requested -> {
            String value = requested == null || requested.trim().isEmpty() ? ""
                    : String.valueOf(clamp(requested, 0, max));
            boolean saved = SettingsChanges.saveString(key, value);
            String actual = glassValue(key, max);
            if (!saved && !actual.equals(value)) SettingsShell.toast(activity, "保存未确认，请重试");
            refresh.run();
            return actual;
        });
    }

    private static String glassValue(String key, int max) {
        int value = BubbleSettings.readInt(key, -1, -1, max);
        return value < 0 ? "" : String.valueOf(value);
    }

    private void number(String key, int def, int min, int max, Runnable after) {
        int initial = BubbleSettings.readInt(key, def, min, max);
        values.putString(key, String.valueOf(initial));
        writers.put(key, requested -> {
            int value = clamp(requested, min, max);
            boolean saved = SettingsChanges.saveString(key, String.valueOf(value));
            int actual = BubbleSettings.readInt(key, def, min, max);
            if (!saved && actual != value) SettingsShell.toast(activity, "保存未确认，请重试");
            if (after != null) after.run();
            return String.valueOf(actual);
        });
    }

    /** Bubble keys are stored straight through WexStore by their own feature; confirm by re-read. */
    private void bubbleNumber(String key, int min, int max) {
        writers.put(key, requested -> {
            int value = clamp(requested, min, max);
            try {
                WexStore.INSTANCE.putString(key, String.valueOf(value));
            } catch (Throwable error) {
                SettingsShell.toast(activity, "保存未确认，请重试");
            }
            int actual = BubbleSettings.readInt(key, value, min, max);
            try {
                BubbleApply.refresh();
            } catch (Throwable ignored) {
            }
            if (actual != value) SettingsShell.toast(activity, "保存未确认，请重试");
            return String.valueOf(actual);
        });
    }

    private static int clamp(String requested, int min, int max) {
        int value;
        try {
            value = Integer.parseInt(requested == null ? "" : requested.trim());
        } catch (NumberFormatException error) {
            value = min;
        }
        return Math.max(min, Math.min(max, value));
    }

    private static int readInt(String key, int def, int min, int max) {
        return BubbleSettings.readInt(key, def, min, max);
    }

    /** 壁纸不透明度存为 0–255，面板显示 0–100%。 */
    private static int tabAlphaPercent() {
        int alpha = BubbleSettings.readInt(TAB_ALPHA_KEY, TAB_ALPHA_DEFAULT, 0, 255);
        return Math.round(alpha * 100f / 255f);
    }

    private String version() {
        try {
            String name = activity.getPackageManager()
                    .getPackageInfo(activity.getPackageName(), 0).versionName;
            return name == null || name.isEmpty() ? "1.0" : name;
        } catch (Throwable error) {
            return "1.0";
        }
    }

    private void copyDiagnostic() {
        try {
            android.content.ClipboardManager clipboard =
                    (android.content.ClipboardManager) activity.getSystemService(Activity.CLIPBOARD_SERVICE);
            if (clipboard == null) throw new IllegalStateException("clipboard");
            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("WeLiquid diagnostics", FeatureDiagnostics.summary()));
            SettingsShell.toast(activity, "已复制脱敏诊断摘要");
        } catch (Throwable error) {
            SettingsShell.toast(activity, "复制失败，请重试");
        }
    }
}
