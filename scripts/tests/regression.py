"""本地回归检查：python -I scripts/tests/regression.py [--jdk <JDK根目录>]。"""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]


def read(relative):
    return (ROOT / relative).read_text(encoding="utf-8-sig")


def settings_catalog_checks(spec):
    def page(name):
        return spec.split(f"private fun {name}Page(", 1)[1].split("\nprivate fun ", 1)[0]

    overview = spec.split("private fun settingsGroups(", 1)[1].split("internal fun SettingsState.pageOf", 1)[0]
    for name, keys in {
        "messageActions": ("chat_swipe_quote", "chat_jump_to_bottom", "message_keep_recalled",
                           "chat_album_sheet"),
        "contacts": ("contacts_search_only", "profile_quick_remark"),
        "notificationReplies": ("notification_quick_reply", "notification_delay", "notification_bubbles",
                                "notification_bubble_keep", "sampleMessage"),
        "messageAppearance": ("chat_message_grouping_enabled", "chat_avatar_grouping_enabled", "chat_message_voice_enabled"),
        "moments": ("top_moments_cards", "moments_cards_enabled", "moments_direct_album",
                    "moments_like_egg", "moments_like_confetti"),
        "conversationCards": ("conversation_cards_enabled", "device_card_enabled", "fold_card_enabled"),
        "menu": ("delete_card_enabled", "chat_message_menu_glass_enabled", "forward_sheet_enabled", "sheet_glass_enabled"),
    }.items():
        assert overview.count(name + "Page(") == 1, name
        for key in keys:
            assert f'"{key}"' in page(name) and spec.count(f'"{key}"') == 1, key

    card_pages = {
        "contactsCards": ("contacts_cards", "contacts_cards_enabled", "start_group_cards_enabled",
                          "recommend_friend_cards_enabled", "friend_remark_cards_enabled",
                          "friend_requests_cards_enabled", "contact_rooms_cards_enabled",
                          "contact_labels_cards_enabled", "contact_brands_cards_enabled",
                          "contact_enterprise_cards_enabled", "contact_openim_cards_enabled", "only_chat_cards_enabled"),
        "meCards": ("me_cards", "me_cards_enabled", "me_services_cards_enabled"),
        "settingsCards": ("settings_cards", "settings_cards_enabled", "add_friend_cards_enabled",
                          "contact_profile_cards_enabled", "friend_settings_cards_enabled",
                          "friend_permissions_cards_enabled", "chat_info_cards_enabled", "room_info_cards_enabled"),
    }
    resolver = spec.split("internal fun SettingsState.pageOf", 1)[1].split("// ---", 1)[0]
    for name, (target, master, *children) in card_pages.items():
        detail = page(name)
        assert f'Setting.Link("{target}"' in page("discoverCards"), target
        assert f'"{target}" -> return {name}Page()' in resolver, target
        assert f'master = Setting.Flag("{master}"' in detail, master
        for key in (master, *children):
            assert f'"{key}"' in detail and spec.count(f'"{key}"') == 1, key

    catalog = spec.split("private val materialGroups =", 1)[1].split("private val materialTitles", 1)[0]
    listed = re.findall(r'componentMaterialLink\("(\w+)"', catalog)
    host = read("app/src/main/java/dev/weliquid/feature/GlassMaterialSettings.java")
    components = re.findall(r'"(\w+)"', host.split("COMPONENTS = {", 1)[1].split("}", 1)[0])
    assert sorted(listed) == sorted(components), "Missing or duplicate component material"
    print(f"PASS: settings categories, unique controls and {len(listed)} component links")


def static_checks():
    shell = read("app/src/main/java/dev/weliquid/feature/SettingsShell.java")
    model = read("app/src/main/java/dev/weliquid/feature/SettingsPanelModel.java")
    spec = read("app/src/main/java/dev/weliquid/compose/SettingsSpec.kt")
    settings_catalog_checks(spec)
    # 首页新分组：用户分组/悬浮底栏/侧滑面板 开关接线
    for key in ["conversation_filter_enabled", "bottom_bar_enabled", "home_side_panel_enabled"]:
        assert 'flag("%s"' % key in model, key
    # 聊天新分组：顶栏和输入栏均由专用可调卡接线。
    assert 'flag("floating_chat_header_enabled", true, FloatingChatHeaderFeature::refresh)' in model
    assert "floating_chat_header_enabled" in read("app/src/main/java/dev/weliquid/feature/FloatingChatHeaderFeature.java")
    assert 'flag("floating_chat_footer_enabled", false, FloatingChatFooterFeature::refresh)' in model
    assert 'choice("floating_chat_footer_layout_style", "INTEGRATED", FloatingChatFooterFeature::refresh)' in model
    assert 'number("floating_chat_footer_component_gap", 8, 0, 24, FloatingChatFooterFeature::refresh)' in model
    assert '"floating_chat_footer_layout_style"' in spec and '"分体式"' in spec and '"floating_chat_footer_component_gap"' in spec
    footer = read("app/src/main/java/dev/weliquid/feature/FloatingChatFooterFeature.java")
    assert "FloatingFooterSeparatedStyle" in footer
    assert "floating_chat_footer_enabled" in footer
    # 头像圆角：bootstrap 初始化、面板模型读写、M3 设置页、即时生效免重启
    assert "AvatarCornerFeature.init(" in read("app/src/main/java/dev/weliquid/feature/FeatureBootstrap.java")
    assert "AvatarCornerFeature.KEY_ENABLED" in model and "AvatarCornerFeature.KEY_PERCENT" in model
    assert '"avatar_corner"' in spec and '"avatar_corner_enabled"' in spec and '"avatar_corner_percent"' in spec
    assert '!key.startsWith("avatar_corner_")' in read("app/src/main/java/dev/weliquid/feature/SettingsChanges.java")
    # 聊天卡片材质：顶栏和输入栏共用首页底栏那套玻璃，且只作为卡片自身背景填充。
    glass = read("app/src/main/java/dev/weliquid/feature/ChatGlassSurface.java")
    assert "NavigationBarFeature.KEY_EFFECT" in glass and "NavigationBarFeature.KEY_BLUR" in glass
    assert "sampler.source(host, backer)" in glass, "卡片只能采样兄弟列表，不能整父容器采样"
    for name in ["FloatingHeaderStyle", "FloatingChatFooterFeature"]:
        assert "ChatGlassSurface" in read("app/src/main/java/dev/weliquid/feature/" + name + ".java"), name
    # 旧分组已下线：不再接线 imageStyleGroup/calendarStyleGroup/cardOrderGroup/musicGroup
    for legacy in ['"imageStyleGroup"', '"calendarStyleGroup"', '"cardOrderGroup"', '"musicGroup"',
                   "home_image_card", "home_calendar_card", "home_music_card"]:
        assert legacy not in shell, legacy
    for entry in ["conversation_filter_enabled", "updateLocation(activity)"]:
        assert entry in model, entry
    assert 'setNegativeButton("取消", null)' in shell
    # 联网定位的同意文案由 M3 面板的确认对话框承担。
    assert "Nominatim" in spec and "不上传聊天、联系人或资料正文" in spec
    # 旧 View 拼装入口必须已经删干净；开关写入走 model 的 flag()/writer 并回读钳制值。
    for gone in ["addSettingSwitch", "addJavaCard", "fillGroup", "buildLegacy", "PillSwitch"]:
        assert gone not in shell, gone
    assert "boolean saved = SettingsChanges.saveBool(key, next);" in model
    assert "restartWechat" not in model and "hotRestart" not in model
    # 旧设置卡片类与旧 Smali 遗留目录必须全部下线，仅保留 QuickActionCard 供 PlusMenuExtra 读取。
    for gone in ["BubbleStyleCard", "AboutCard", "HomeSidePanelCards", "ChatToolbarSettingCard",
                 "TabBgSettingsCard", "MyPageAlphaCard", "GlobalBackgroundCard", "BottomBarCard",
                 "NavigationBarCard", "FloatingChatFooterCard", "BottomBarSliderCard",
                 "FloatingChatHeaderCard", "HomeSidebarCards", "TabBgAlphaPanel",
                 "ModuleDashboardState", "ComposePayloadLoader"]:
        assert not (ROOT / "app/src/main/java/dev/weliquid/feature" / (gone + ".java")).exists(), gone
    assert (ROOT / "app/src/main/java/dev/weliquid/feature/QuickActionCard.java").exists()
    for legacy_dir in ["smali", "java_src", "ui-compose", "shared-ui", "xposed_compat", "apktool.yml"]:
        assert not (ROOT / legacy_dir).exists(), f"遗留目录/文件未清理: {legacy_dir}"
    consent = read("app/src/main/java/dev/weliquid/feature/LocationPrivacy.java")
    assert 'getBool(KEY_ENABLED, false)' in consent and 'return false;' in consent
    weather_loc = read("app/src/main/java/dev/weliquid/feature/WeatherLocation.java")
    assert "ip-api.com" not in weather_loc and "LocationPrivacy.isEnabled()" in weather_loc
    assert "requireConsent()" in weather_loc
    # 关于页（日志/激活状态）已并入 M3 面板：默认开启、只读日志、不发起外链。
    assert 'flag("log_enabled", true)' in model
    assert "Uri.fromFile" not in model and "startActivity" not in model
    assert "LogPreview.read" in model and "LOG_PATH" in model
    assert 'readers.put("activation", ignored -> FeatureBootstrap.isInitialized()' in model
    notification = read("app/src/main/java/dev/weliquid/feature/NotificationReply.java")
    assert "cancelAsUser" not in notification and "SelfProfile.wxid()" not in notification
    assert "PendingIntent.FLAG_ONE_SHOT" in notification and "ReplyRoute.verify(intent)" in notification
    build = read("scripts/build.ps1")
    for token in [":app:verifyVendoredSources", ":app:assembleRelease", "verify_pure_apk.py",
                  "$env:ANDROID_HOME = $SDK", "$env:ANDROID_SDK_ROOT = $SDK", "-PmdlKeystore=",
                  "CandidateSkipSidePanelLint", "'--offline'"]:
        assert token in build, token
    for gone in ["preserve_desktop_payload.py", "build_scoped_features.py", "merge.py",
                 "full-stable-ids.txt", "MINDLINK_SIDEPANEL_GRADLE"]:
        assert gone not in build, gone
    topbar = read("app/src/main/java/dev/weliquid/feature/TopBarFeature.java")
    top_init = topbar[topbar.index("public synchronized void init("):topbar.index("public static boolean isHomeActivity")]
    assert "top_profile_enabled" not in top_init
    for flag in ["resumeHookRegistered", "titleHookRegistered"]:
        assert flag in top_init, flag
    assert "isHomeActivity" in topbar and "removeOwnedView(" in topbar
    assert "updateSearch(" in topbar and "updateTitle(" in topbar
    assert "insertProfile(" in topbar and "ProfileView.buildBar(" in topbar
    assert "HomeSidebar" not in topbar
    top_hook = read("app/src/main/java/dev/weliquid/feature/TopBarHomeHook.java")
    assert "top_profile_enabled" not in top_hook and "TopBarFeature.INSTANCE.applyTopBar" in top_hook
    assert "refreshTopBar(activity);" in shell
    assert "onViewDetachedFromWindow" in shell
    toolbar = read("app/src/main/java/dev/weliquid/feature/ChatToolbarFeature.java")
    init = toolbar[toolbar.index("public synchronized void init"):toolbar.index("static boolean isEnabled")]
    assert "getBool(KEY_ENABLED" not in init and "HOOKED.contains(ctor)" in init
    assert "observeFooter" in init and "restoreBackgrounds(null);" in toolbar
    assert "param.args[0] = null" not in toolbar
    assert "param.thisObject instanceof ViewGroup" in init
    assert "param.thisObject instanceof FrameLayout" not in init
    assert "observeFooter(final ViewGroup footer)" in toolbar
    assert "attach(ViewGroup footer)" in toolbar
    assert "WeakHashMap<FrameLayout" not in toolbar and "WeakReference<FrameLayout" not in toolbar
    assert "return ChatToolbarViews.findInputContainer(root);" in toolbar
    assert 'flag("chat_toolbar_enabled", false, ChatToolbarFeature::refresh)' in model
    manifest = read("app/src/main/AndroidManifest.xml")
    assert manifest.count("android.intent.category.LAUNCHER") == 1, "保留唯一桌面入口供宿主发现模块资源"
    assert 'android:name="dev.weliquid.MainActivity"' in manifest, "桌面入口应使用现有 MainActivity"
    for legacy in ['android:name="xposedmodule"', 'android:name="xposedscope"', 'android:name="xposedminversion"', 'android:name="xposeddescription"']:
        assert legacy not in manifest, "standard 入口不再声明 legacy 元数据: " + legacy
    assert not (ROOT / "app/src/main/assets/xposed_init").exists(), "legacy assets/xposed_init 应已删除"
    assert read("app/src/main/resources/META-INF/xposed/java_init.list").split() == ["dev.weliquid.xposed.ModuleEntry"]
    assert read("app/src/main/resources/META-INF/xposed/scope.list").split() == ["com.tencent.mm", "com.android.systemui", "com.android.intentresolver"]
    assert "staticScope=true" in read("app/src/main/resources/META-INF/xposed/module.prop").split()
    hook_entry = read("app/src/main/java/dev/weliquid/xposed/HookEntry.java")
    assert "de.robv.android.xposed" not in hook_entry
    assert "implements IXposedHookLoadPackage, IXposedHookZygoteInit" in hook_entry
    dashboard = read("app/src/main/java/dev/weliquid/feature/ComposePayloadBridge.java")
    facade = read("app/src/main/java/dev/weliquid/feature/AboutPageBuilder.java")
    assert "ComposePayloadBridge.build" in facade and "ModuleDashboardPage" not in facade
    assert "Application.getProcessName()" in dashboard and "Compose UI is desktop-process only" in dashboard
    assert "DesktopUi.create(" in dashboard and "ComposePayloadLoader" not in dashboard
    main_act = read("app/src/main/java/dev/weliquid/MainActivity.java")
    assert "AboutPageBuilder.save" in main_act and "AboutPageBuilder.back" in main_act
    assert "WexStore" not in main_act
    bubbles = read("app/src/main/java/dev/weliquid/feature/BubbleApply.java")
    glass = read("app/src/main/java/dev/weliquid/feature/BubbleGlass.java")
    bubble_feat = read("app/src/main/java/dev/weliquid/feature/BubbleFeature.java")
    assert "BubbleApply.onBackground(param.thisObject);" in bubble_feat
    assert "new BubbleLiveGlass(view, mode == 3" in bubbles and "BubbleSettings.isGlass(mode)" in bubbles
    assert "mode == 2" in bubbles and "mode == 1" in bubbles
    assert "APPLYING.remove()" in bubbles and "generation.accepts" in bubbles
    assert "work.cancel(true)" in bubbles and "setBackground(view, original)" in bubbles
    assert "removeOnPreDrawListener" in bubbles and "BubbleApply.refresh();" in model
    assert "setMinimumWidth(0)" not in bubbles and "setElevation(0f)" not in bubbles
    assert "BubbleBlur.blur(" in glass and "drawable.draw(canvas)" in glass
    assert "source.draw(" not in glass and "root.draw(" not in glass and "bubble.draw(" not in glass
    assert "setRenderEffect" not in glass and "FileOutputStream" not in glass
    assert "glass.update()" in bubbles and "((BubbleLiveGlass) applied).dispose()" in bubbles
    assert "glass.setOutgoing(ChatMessageDirection.isOutgoing(view))" in bubbles
    assert "BubbleGlass.capture(" not in bubbles and "BubbleGlass.blur(" not in bubbles
    restore = bubbles[bubbles.index("void stop(boolean restore)"):bubbles.index("public void onViewAttachedToWindow")]
    assert "if (restore && view != null)" in restore
    assert "getMinimumWidth()" not in restore and "getElevation()" not in restore
    assert "getLocalVisibleRect" in glass and "region.extendEdges" in glass
    assert "getGenerationId()" in glass and "getImageMatrix().getValues" in glass
    assert "contains(view, bubble)" not in glass
    assert "ChatTopBarTransparent" not in hook_entry and "ChatFooterTransparent" not in hook_entry
    header = read("app/src/main/java/dev/weliquid/feature/FloatingChatHeaderFeature.java")
    footer = read("app/src/main/java/dev/weliquid/feature/FloatingChatFooterFeature.java")
    assert 'optionalHook(layout, "onLayout"' in header
    assert 'inherited(type, name, parameters)' in header
    assert 'hookAllMethods(layout, "onAttachedToWindow"' not in header
    assert 'findHeader(layout, activity)' in header and 'findActionBar(root)' not in header
    assert "HeaderParent.capture" in header and "originalHeaderParent.restore" in header
    assert "FloatingHeaderStyle.applySeparated" in header and "applyListPadding(layout, header)" in header
    assert "floating_footer_refresh" in footer and "floating_footer_switch" in footer
    assert "PanelState.capture" in footer and "FloatingFooterLayout.siblingsHeight" in footer
    assert "floating_footer_config" in footer and "floating_footer_keyboard" in footer
    assert "setPortHeighPx" in footer and "yFromBottomWithoutPanel" in footer
    assert "floating_footer_fullscreen" in footer and "FULLSCREEN_TRANSLATIONS" in footer
    assert "StripState.capture" in footer and "panel.setVisibility(visibility)" in footer
    assert 'flag("floating_chat_header_enabled", true, FloatingChatHeaderFeature::refresh)' in model
    assert 'flag("floating_chat_footer_enabled", false, FloatingChatFooterFeature::refresh)' in model
    assert 'choice("floating_chat_footer_layout_style", "INTEGRATED", FloatingChatFooterFeature::refresh)' in model
    assert 'number("floating_chat_footer_component_gap", 8, 0, 24, FloatingChatFooterFeature::refresh)' in model
    assert '"floating_chat_footer_layout_style"' in spec and '"分体式"' in spec and '"floating_chat_footer_component_gap"' in spec
    assert "FloatingFooterSeparatedStyle" in footer
    settings_checks(shell)
    filter_checks()
    sidebar_checks()
    menu_checks()
    theme_checks()
    print("PASS: configuration mapping, pure-Gradle layout, consent gates, log default, build wiring and bubble routing")


def settings_checks(shell):
    changes = read("app/src/main/java/dev/weliquid/feature/SettingsChanges.java")
    screen = read("app/src/main/java/dev/weliquid/compose/SettingsScreen.kt")
    # 未生效横幅由 M3 面板渲染，且排在内容列表之上。
    assert "存在未生效改动，需要重启微信" in screen
    assert screen.index("PendingBar {") < screen.index("LazyColumn(")
    assert "SettingsChanges.subscribe(changes)" in shell and "SettingsChanges.unsubscribe(changes)" in shell
    assert "public static void confirmRestart" in shell
    assert "getSettingChecked(key)" in changes and "Setting write not confirmed" in changes
    assert "WeakReference<Listener>" in changes and "MessageDigest.getInstance(\"SHA-256\")" in changes
    helper = read("app/src/main/java/dev/weliquid/xposed/SettingsPanelHelper.java")
    assert "SettingsShell.build" in helper and "WexStore" not in helper
    store = read("app/src/main/java/dev/weliquid/WexStore.java")
    checked = store[store.index("public String getSettingChecked"):store.index("public void putBool")]
    assert "db.rawQuery(" in checked and "readAll(" not in checked and "throw " in checked
    picker = read("app/src/main/java/dev/weliquid/feature/ImagePicker.java")
    handle = picker[picker.index("private String handleResult"):picker.index("public void hotRestartWechat")]
    assert handle.index("imageBefore(") < handle.index("new FileOutputStream(")
    assert "saveImage(" in handle and "hotRestartWechat" not in handle
    for name in ["QuickActionCard", "PickCallback"]:
        text = read("app/src/main/java/dev/weliquid/feature/" + name + ".java")
        assert "一键重启" not in text and "重启微信后生效" not in text
    print("PASS: fixed pending banner, checked settings bridge, no save-triggered restart and preserved error/operation feedback")


def filter_checks():
    feature = read("app/src/main/java/dev/weliquid/feature/ConversationFilterFeature.java")
    assert "ConversationGroupingFeature.INSTANCE.init(" in feature
    assert "ConversationGroupingFeature.INSTANCE.onHomeReady(" in feature
    assert "ConversationGroupingFeature.INSTANCE.releaseList(" in feature
    assert "FilterBarPlacement" not in feature and "FilterBarStyle" not in feature
    grouping = read("app/src/main/java/dev/weliquid/feature/ConversationGroupingFeature.java")
    for entry in ["KEY_ENABLED = \"conversation_filter_enabled\"",
                  "KEY_GROUPS = \"conversation_groups\"",
                  "PRESET_UNREAD", "PRESET_GROUPS", "PRESET_FRIENDS", "PRESET_OFFICIALS",
                  "case MANUAL", "case SQL"]:
        assert entry in grouping, entry
    bridge = read("app/src/main/java/dev/weliquid/feature/ConversationListBridge.java")
    positions = read("app/src/main/java/dev/weliquid/feature/ConversationPositions.java")
    readonly = read("app/src/main/java/dev/weliquid/feature/ReadOnlySql.java")
    assert "ConversationPositions.build" in bridge and "raw(visible)" in bridge
    assert "visibleToRaw" in positions and "rawToVisible" in positions
    assert "static boolean accepts" in readonly
    bar = read("app/src/main/java/dev/weliquid/feature/ConversationGroupBar.java")
    assert "ConversationGroupingFeature.setActive" in bar
    reader = read("app/src/main/java/dev/weliquid/feature/ConversationAdapterSnapshotReader.java")
    assert "AccessPlan" in reader and "findRowField" in reader
    print("PASS: user grouping forwards legacy entries, member presets and adapter snapshot mapping")


def sidebar_checks():
    drawer = read("app/src/main/java/dev/weliquid/feature/HomeSidePanelFeature.java")
    for token in ["LauncherUI 内抽屉浮层", "SESSIONS", "dispatchTouchEvent", "moveTaskToBack",
                  "consumeBack()", "open(true)"]:
        assert token in drawer, token
    assert "showDisplay()" in drawer and "SidePanelComposeBridge.build" in drawer
    assert "SidePanelComposeBridge.update(compose" in drawer and "callbacks());" in drawer
    assert "new FrameLayout(activity)" in drawer and "MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT" in drawer
    assert "saveCompose()" in drawer and "SidePanelComposeBridge.dispose" in drawer
    assert "ROUTE_ADD_CARD" in drawer and "ROUTE_CARD_SETTINGS" in drawer and "editorRoute" in drawer
    assert "editorDraft" in drawer and "add_card:" in drawer and "card_settings:" in drawer
    assert not (ROOT / "app/src/main/java/dev/weliquid/feature/HomeSidePanelCards.java").exists(), \
        "旧 View 侧栏卡片必须已删除"
    assert "SystemBarsCoordinator.padOverlay" not in drawer
    assert "editorScroll" not in drawer
    panel_layout = read("app/src/main/java/dev/weliquid/feature/HomeSidePanelLayout.java")
    panel_data = read("app/src/main/java/dev/weliquid/feature/HomeSidePanelData.java")
    panel_picker = read("app/src/main/java/dev/weliquid/feature/HomeSidePanelImagePicker.java")
    panel_wallet = read("app/src/main/java/dev/weliquid/feature/HomeSidePanelWallet.java")
    actions = read("app/src/main/java/dev/weliquid/feature/HomeSidePanelActions.java")
    assert "new Dialog" not in drawer
    payment = drawer[drawer.index("private void openPaymentCode()"):drawer.index("private void enterEditor(")]
    assert drawer.count("startActivity(") == payment.count("startActivity(") == 1
    assert "WalletOfflineCoinPurseUI" in payment and "MallIndexUIv2" in payment
    assert "close(false);" in payment and "ActivityNotFoundException" in payment
    assert "MotionEvent.ACTION_CANCEL" in drawer and "return dragging;" in drawer
    assert "static boolean saveLayout" in drawer and "Layout write was not confirmed" in drawer
    assert "editorImportedAssets" in drawer and "cleanupOrphanAssets" in drawer
    assert "swap" not in drawer and "LinearLayout editor" not in drawer
    assert "org.json.JSONObject" in panel_layout and "org.json.JSONArray" in panel_layout
    assert "LocationPrivacy.isEnabled()" in panel_data and "weatherapi.market.xiaomi.com" in panel_data
    assert "v1.hitokoto.cn" in panel_data and "ACTIVE.add(key)" in panel_data
    assert "Intent.ACTION_OPEN_DOCUMENT" in panel_picker and 'setType("image/*")' in panel_picker
    assert "50_000_000L" in panel_picker and "HomeSidePanelImages.file" in panel_picker
    assert "USERINFO_NEW_BALANCE_LONG_SYNC" in panel_wallet and '"¥ --"' in panel_wallet
    assert "if (layout == null)" in drawer and "layout == null || layout.isEmpty()" not in drawer
    assert "HomeSidePanelFeature.close(activity)" in actions
    print("PASS: lazy sidebar card routing and safe entry/close/layout wiring")


def menu_checks():
    source = read("app/src/main/java/dev/weliquid/feature/PlusMenuExtra.java")
    hooks = read("app/src/main/java/dev/weliquid/xposed/HookEntry.java")
    assert "PlusMenuExtra.sync(ctx, container, anchor," in hooks
    assert "SettingsPanelHelper.INSTANCE.show(act, null);" in hooks
    assert "findViewWithTag" not in hooks and "addMarkAllRead" not in hooks
    for token in ["offsetDescendantRectToMyCoords", "COMPLEX_UNIT_PX", "getTextColors()", "getTypeface()",
                  "getConstantState()", "result.mutate()", "getSelector()", "addFooterView(group, null, false)",
                  "removeFooterView(existing)", "LinearLayout.VERTICAL", "new WeakHashMap<ViewGroup, WeakReference<MenuGroup>>",
                  "settings.setOnClickListener(settingsClick)", "MarkAllReadFeature.markAllRead((android.app.Activity) context)"]:
        assert token in source, token
    for token in ["performClick(", "performItemClick(", ".dismiss(", "postDelayed(", "0.85f", "COMPLEX_UNIT_SP"]:
        assert token not in source, token
    assert '"w\\u0435\\u0445_plus_item"' in source
    assert '"wex_mark_all_read_item"' in source and '"wex_setting_icon.png"' in source
    print("PASS: shared native menu wiring, preserved click delegates and no delayed reorder")


def theme_checks():
    shell = read("app/src/main/java/dev/weliquid/feature/SettingsShell.java")
    theme = read("app/src/main/java/dev/weliquid/feature/SettingsTheme.java")
    spec = read("app/src/main/java/dev/weliquid/compose/SettingsSpec.kt")
    screen = read("app/src/main/java/dev/weliquid/compose/SettingsScreen.kt")
    # 面板外观改由 Material3 组件承担；Shell 只保留窗口背景色这一处主题耦合。
    assert "SettingsTheme.page(dark)" in shell
    for gone in ["SettingsTheme.applyCard", "SettingsTheme.tab("]:
        assert gone not in shell, gone
    for token in ["setStateListAnimator(null)", "setElevation(0f)", "setTranslationZ(0f)",
                  "setProgressTintList", "setSecondaryProgressTintList", "setProgressBackgroundTintList",
                  "setThumbTintList", "setTickMarkTintList", "setTextCursorDrawable", "setTextSelectHandle",
                  "titleId != 0", "android.R.id.message"]:
        assert token in theme, token
    for token in ["WexStore", "SettingsChanges", "setOnClickListener", "setOnSeekBarChangeListener"]:
        assert token not in theme, token
    # 卡片行由 Material3 组件渲染：开关用 Switch、滑杆用 Slider，不再手绘主题色。
    components = read("app/src/main/java/dev/weliquid/ui/WeLiquidComponents.kt")
    assert "WeLiquidSwitchRow(" in screen and "Switch(checked = checked" in components
    for token in ["Slider(", "Setting.Flag(", "Setting.Range(", "Setting.Photo("]:
        assert token in screen or token in spec, token
    # 全屏壁纸（四页蒙层）的开关/换图/不透明度必须仍在面板里可调。
    for key in ["tab_bg_enabled", "tab_bg_global", "tab_bg_alpha"]:
        assert key in spec, key
    # 硬编码色值只能出现在主题文件里，不得回到 settings 相关 Java。
    for name in ["SettingsShell", "SettingsPanelModel"]:
        text = read("app/src/main/java/dev/weliquid/feature/" + name + ".java")
        for color in ["#1976D2", "#E8F0FE", "#7FB2F0", "#2B3A4D", "#2A2C2B", "#F5F5F5"]:
            assert color not in text, (name, color)
    print("PASS: settings theme routes, explicit slider tint, native/Java state styles and preserved business callbacks")


def run(command):
    subprocess.run([str(value) for value in command], check=True)


def grouping_checks(jdk, cases=None, repeat=1, output=None):
    """Compile real grouping hooks and tab views against small Android/Xposed host doubles."""
    with tempfile.TemporaryDirectory(prefix="weliquid-grouping-") as temp:
        out = Path(temp) / "out" if output is None else output
        out.mkdir(parents=True, exist_ok=True)
        sources = sorted((ROOT / "scripts/tests/grouping-hooks").rglob("*.java"))
        sources += [ROOT / "scripts/tests/android/content/Context.java",
                    ROOT / "scripts/tests/menu/android/os/Looper.java"]
        sources += [ROOT / ("app/src/main/java/dev/weliquid/feature/" + name + ".java") for name in
                    ["ConversationGroupingFeature", "ConversationListBridge",
                     "ConversationGroupTabsHost", "ConversationGroupBar", "ConversationPullWallpaperGuard",
                     "ConversationDividerGuard",
                     "ConversationAdapterSnapshotReader", "ConversationPositions"]]
        sources += [ROOT / "scripts/tests/dev/weliquid/feature/ConversationPositionsChecks.java"]
        subprocess.run([str(jdk / "bin/javac.exe"), "-encoding", "UTF-8", "-d", str(out),
                        *map(str, sources)], check=True, timeout=60)
        subprocess.run([str(jdk / "bin/java.exe"), "-cp", str(out),
                        "dev.weliquid.feature.ConversationPositionsChecks"], check=True, timeout=30)
        selected = cases or ["epoch", "mutations", "click", "guards", "notify-failure",
                             "snapshot-failure", "fields", "transition", "selection", "reentry",
                             "host-lifecycle", "divider-lifecycle", "pull-wallpaper", "tab-updates", "origin-fallback"]
        for iteration in range(repeat):
            for case in selected:
                print(f"GROUPING {iteration + 1}/{repeat}: {case}", flush=True)
                subprocess.run([str(jdk / "bin/java.exe"), "-cp", str(out),
                                "dev.weliquid.feature.ConversationGroupingHookChecks", case],
                               check=True, timeout=45)


def runtime_checks(jdk):
    grouping_checks(jdk)
    with tempfile.TemporaryDirectory(prefix="weliquid-regression-") as temp:
        tmp = Path(temp)
        out = tmp / "out"
        out.mkdir()
        run([jdk / "bin/javac.exe", "-encoding", "UTF-8", "-d", out,
             ROOT / "scripts/tests/dev/weliquid/WexStore.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/LocationPrivacy.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/LogPreview.java",
             ROOT / "scripts/tests/RegressionChecks.java"])
        run([jdk / "bin/java.exe", "-cp", out, "RegressionChecks", tmp])
        routes = tmp / "reply-route"
        routes.mkdir()
        run([jdk / "bin/javac.exe", "-encoding", "UTF-8", "-d", routes,
             ROOT / "app/src/main/java/dev/weliquid/feature/ReplyRoute.java",
             *sorted((ROOT / "scripts/tests/reply-route").rglob("*.java"))])
        run([jdk / "bin/java.exe", "-cp", routes, "dev.weliquid.feature.ReplyRouteChecks"])
        run([sys.executable, "-I", ROOT / "scripts/tests/notification_retention_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/wexstore_checks.py", "--jdk", jdk])
        run([jdk / "bin/javac.exe", "-encoding", "UTF-8", "-d", routes,
             ROOT / "app/src/main/java/dev/weliquid/feature/NotificationMemberIdentity.java",
             ROOT / "scripts/tests/notification-member/NotificationMemberChecks.java"])
        run([jdk / "bin/java.exe", "-cp", routes, "dev.weliquid.feature.NotificationMemberChecks"])
        run([jdk / "bin/javac.exe", "-encoding", "UTF-8", "-d", out,
             ROOT / "scripts/tests/android/content/Context.java",
             ROOT / "scripts/tests/android/content/ContextWrapper.java",
             ROOT / "scripts/tests/android/app/Activity.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/ChatToolbarLifecycle.java",
             ROOT / "scripts/tests/dev/weliquid/feature/ToolbarLifecycleChecks.java"])
        run([jdk / "bin/java.exe", "-cp", out, "dev.weliquid.feature.ToolbarLifecycleChecks"])
        run([jdk / "bin/javac.exe", "-encoding", "UTF-8", "-classpath", out, "-d", out,
             ROOT / "app/src/main/java/dev/weliquid/feature/FilterBarMount.java",
             ROOT / "scripts/tests/dev/weliquid/feature/FilterBarMountChecks.java"])
        run([jdk / "bin/java.exe", "-cp", out, "dev.weliquid.feature.FilterBarMountChecks"])
        run([jdk / "bin/javac.exe", "-encoding", "UTF-8", "-d", out,
             ROOT / "scripts/tests/android/view/View.java",
             ROOT / "scripts/tests/android/view/ViewGroup.java",
             ROOT / "scripts/tests/android/widget/LinearLayout.java",
             ROOT / "scripts/tests/android/widget/EditText.java",
             ROOT / "scripts/tests/android/widget/AbsListView.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/ChatToolbarViews.java",
             ROOT / "scripts/tests/dev/weliquid/feature/ToolbarViewChecks.java"])
        run([jdk / "bin/java.exe", "-cp", out, "dev.weliquid.feature.ToolbarViewChecks"])
        run([jdk / "bin/javac.exe", "-encoding", "UTF-8", "-d", out,
             ROOT / "scripts/tests/dev/weliquid/WexStore.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/BubbleSettings.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/BubbleGeneration.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/BubbleSourceStamp.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/BubbleRegion.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/BubbleBlur.java",
             ROOT / "scripts/tests/dev/weliquid/feature/BubbleSettingsChecks.java",
             ROOT / "scripts/tests/dev/weliquid/feature/BubbleGenerationChecks.java",
             ROOT / "scripts/tests/dev/weliquid/feature/BubbleBackgroundChecks.java",
             ROOT / "scripts/tests/dev/weliquid/feature/BubbleBlurChecks.java"])
        for test in ["BubbleSettingsChecks", "BubbleGenerationChecks", "BubbleBackgroundChecks", "BubbleBlurChecks"]:
            run([jdk / "bin/java.exe", "-cp", out, "dev.weliquid.feature." + test])
        run([sys.executable, "-I", "-B", ROOT / "scripts/tests/bubble_checks.py", "--jdk", jdk,
             "--out", tmp / "bubble-images"])
        run([jdk / "bin/javac.exe", "-encoding", "UTF-8", "-d", out,
             ROOT / "app/src/main/java/dev/weliquid/feature/BackdropCaptureState.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/LiquidGlassMotion.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/NavigationScrollState.java",
             ROOT / "scripts/tests/dev/weliquid/feature/BackdropCaptureStateChecks.java",
             ROOT / "scripts/tests/dev/weliquid/feature/LiquidGlassMotionChecks.java",
             ROOT / "scripts/tests/dev/weliquid/feature/NavigationScrollStateChecks.java"])
        for test in ["BackdropCaptureStateChecks", "LiquidGlassMotionChecks", "NavigationScrollStateChecks"]:
            run([jdk / "bin/java.exe", "-cp", out, "dev.weliquid.feature." + test])
        run([jdk / "bin/javac.exe", "-encoding", "UTF-8", "-d", out,
             ROOT / "app/src/main/java/dev/weliquid/feature/FloatingFooterGeometry.java",
             ROOT / "scripts/tests/dev/weliquid/feature/FloatingFooterLayoutChecks.java"])
        run([jdk / "bin/java.exe", "-cp", out, "dev.weliquid.feature.FloatingFooterLayoutChecks"])
        run([jdk / "bin/javac.exe", "-encoding", "UTF-8", "-d", out,
             ROOT / "scripts/tests/dev/weliquid/WexStore.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/SettingsChangeState.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/SettingsChanges.java",
             ROOT / "scripts/tests/dev/weliquid/feature/SettingsChangesChecks.java"])
        run([jdk / "bin/java.exe", "-cp", out, "dev.weliquid.feature.SettingsChangesChecks", tmp])
        menu_out = tmp / "menu-out"
        menu_out.mkdir()
        menu_sources = sorted((ROOT / "scripts/tests/menu").rglob("*.java"))
        run([jdk / "bin/javac.exe", "-encoding", "UTF-8", "-d", menu_out,
             ROOT / "app/src/main/java/dev/weliquid/feature/PlusMenuExtra.java",
             ROOT / "app/src/main/java/dev/weliquid/ui/WeLiquidColors.java",
             ROOT / "app/src/main/java/dev/weliquid/feature/SettingsTheme.java", *menu_sources])
        run([jdk / "bin/java.exe", "-cp", menu_out, "dev.weliquid.feature.PlusMenuChecks"])
        run([jdk / "bin/java.exe", "-cp", menu_out, "dev.weliquid.feature.SettingsThemeChecks"])
        run([sys.executable, "-I", ROOT / "scripts/tests/desktop_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/xposed_service_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/chat_tail_bridge_checks.py"])
        run([sys.executable, "-I", ROOT / "scripts/tests/navigation_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/chat-footer-checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/chat-header-toolbar-checks.py", "--jdk", jdk])
        run([sys.executable, "-I", "-B", ROOT / "scripts/tests/settings_systembar_checks.py", "--jdk", jdk,
             "--out", tmp / "settings-systembars"])
        run([sys.executable, "-I", "-B", ROOT / "scripts/tests/systembar_checks.py", "--jdk", jdk,
             "--out", tmp / "systembars"])
        run([sys.executable, "-I", "-B", ROOT / "scripts/tests/systembar_checks.py", "--jdk", jdk,
             "--out", tmp / "systembars-missing-getter", "--missing-getter"])
        run([sys.executable, "-I", ROOT / "scripts/tests/backdrop_recovery_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/moments_topbar_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/moments-comments/header_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/database_capture_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/resolver_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/text_status_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/profile_config_checks.py", "--jdk", jdk])
        pinned_apk = ROOT / "build/profile-capture-repair-20261114-01603b9b/host-apk-input-001/WeChat-8.0.76-static.apk"
        if pinned_apk.exists():
            run([sys.executable, "-I", "-B", ROOT / "scripts/tests/profile_integration_checks.py", "--jdk", jdk,
                 "--pinned-apk", pinned_apk])
        run([sys.executable, "-I", ROOT / "scripts/tests/side_panel_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/wechat_restart_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/material3_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/discover_page_cards_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", "-B", ROOT / "scripts/tests/secondary_cards_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/plus_menu_card_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/message_menu_card_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/sheet_glass_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/avatar_corner_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/chat_avatar_grouping_checks.py", "--jdk", jdk])
        run([sys.executable, "-I", ROOT / "scripts/tests/wallpaper_checks.py", "--jdk", jdk])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jdk", type=Path)
    parser.add_argument("--grouping-only", action="store_true")
    parser.add_argument("--grouping-case", action="append", choices=["epoch", "mutations", "click", "pull-wallpaper",
                        "guards", "notify-failure", "snapshot-failure", "fields", "transition", "selection", "reentry",
                        "host-lifecycle", "divider-lifecycle", "tab-updates"])
    parser.add_argument("--grouping-repeat", type=int, default=1)
    parser.add_argument("--grouping-out", type=Path)
    args = parser.parse_args()
    if args.grouping_repeat < 1 or args.grouping_repeat > 20:
        parser.error("--grouping-repeat must be between 1 and 20")
    jdk = args.jdk
    if jdk is None:
        javac = shutil.which("javac")
        jdk = Path(os.environ["JAVA_HOME"]) if "JAVA_HOME" in os.environ else (Path(javac).resolve().parents[1] if javac else None)
    if jdk is None or not (jdk / "bin/javac.exe").exists():
        parser.error("Provide --jdk or JAVA_HOME pointing to a Windows JDK")
    if args.grouping_only:
        grouping_checks(jdk, args.grouping_case, args.grouping_repeat, args.grouping_out)
        return
    if args.grouping_case or args.grouping_repeat != 1 or args.grouping_out:
        parser.error("grouping case/repeat/out options require --grouping-only")
    static_checks()
    runtime_checks(jdk)


if __name__ == "__main__":
    main()
