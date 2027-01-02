package dev.weliquid.compose

import android.os.Bundle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.function.Function

/** Live view of the module's settings, expressed only through the bridge maps. */
internal class SettingsState(
    values: Bundle,
    private val writers: Map<String, Function<String, String>>,
    private val actions: Map<String, Runnable>,
    private val readers: Map<String, Function<String, String>>,
    val dark: Boolean,
) {
    var data by mutableStateOf(readBundle(values))
        private set
    var pending by mutableStateOf(read("pending") == "true")
        private set
    var actionRevision by mutableStateOf(0)
        private set

    /** Detail pages opened from the overview; empty means the overview is showing. */
    var stack by mutableStateOf(emptyList<String>())
        private set
    /** Direction of the last navigation, used only for the transition. */
    var forward by mutableStateOf(true)
        private set
    private var disposed = false

    val currentPage: String? get() = stack.lastOrNull()

    // Share one catalog between the header, animated pages and their links.
    val groups by derivedStateOf { settingsGroups(this) }

    fun value(key: String): String = data[key].orEmpty()

    fun flag(key: String): Boolean = value(key) == "true"

    fun number(key: String, fallback: Int): Int = value(key).toIntOrNull() ?: fallback

    fun write(key: String, requested: String) {
        if (disposed) return
        val effective = try {
            writers[key]?.apply(requested) ?: requested
        } catch (error: Throwable) {
            value(key)
        }
        data = data + (key to effective)
        pending = read("pending") == "true"
    }

    fun toggle(key: String, checked: Boolean) = write(key, if (checked) "true" else "false")

    /** Opens a detail page. Re-opening the page already on top is ignored (double taps). */
    fun open(id: String) {
        if (disposed || currentPage == id || pageOf(id) == null) return
        val previous = stack.indexOf(id)
        forward = previous < 0
        stack = if (forward) stack + id else stack.take(previous + 1)
    }

    /** Pops one detail page. Returns false at the overview so the host can close the panel. */
    fun back(): Boolean {
        if (disposed || stack.isEmpty()) return false
        forward = false
        stack = stack.dropLast(1)
        return true
    }

    fun action(id: String) {
        if (!disposed) {
            actions[id]?.run()
            actionRevision++
            pending = read("pending") == "true"
        }
    }

    fun pick(key: String) {
        if (!disposed) actions["pick:$key"]?.run()
    }

    fun read(id: String): String = try {
        readers[id]?.apply("") ?: ""
    } catch (error: Throwable) {
        ""
    }

    fun dispose() {
        disposed = true
    }

    private fun readBundle(bundle: Bundle): Map<String, String> = buildMap {
        for (key in bundle.keySet()) {
            runCatching { bundle.getString(key) }.getOrNull()?.let { put(key, it) }
        }
    }
}

internal sealed interface Setting {
    val key: String?

    data class Flag(override val key: String, val title: String, val summary: String? = null, val confirm: String? = null) : Setting
    /**
     * [fallback] marks a setting whose blank value means "follow a default that depends on other
     * settings"; the row then shows that default and offers to restore it.
     */
    data class Range(
        override val key: String, val title: String, val min: Int, val max: Int,
        val format: (Int) -> String,
        val fallback: ((SettingsState) -> Int)? = null,
    ) : Setting
    data class Pick(override val key: String, val title: String, val options: List<Pair<String, String>>) : Setting
    data class Text(override val key: String, val title: String, val placeholder: String) : Setting
    data class Photo(override val key: String, val title: String) : Setting
    data class Button(val id: String, val title: String, val summary: String? = null, val primary: Boolean = false) : Setting {
        override val key: String? get() = null
    }
    data class Note(val text: String) : Setting {
        override val key: String? get() = null
    }
    data class Tools(override val key: String) : Setting
    /** Opens another detail page, e.g. the shared card material from each floating component. */
    data class Link(val target: String, val title: String) : Setting {
        override val key: String? get() = null
    }
}

/**
 * One card inside a detail page. A section [master] gates only this card's rows, for pages that
 * bundle independent features (top bar profile vs. quick entries, global background vs. wallpaper).
 */
internal data class Section(
    val title: String?,
    val summary: String? = null,
    val rows: List<Setting>,
    val master: Setting.Flag? = null,
)

/**
 * One overview entry. [master] is the feature switch shown both on the overview row and at the top
 * of the detail page; it gates every section. A page without [sections] is a plain overview switch.
 */
internal data class SettingsPage(
    val id: String,
    val title: String,
    val summary: String,
    val master: Setting.Flag? = null,
    val sections: List<Section> = emptyList(),
    val status: ((SettingsState) -> String)? = null,
) {
    val navigable: Boolean get() = sections.isNotEmpty()
}

internal data class PageGroup(val title: String, val pages: List<SettingsPage>)

private fun dp() = { v: Int -> "$v dp" }
private fun percent() = { v: Int -> "$v%" }
private fun onOff(state: SettingsState, key: String) = if (state.flag(key)) "开" else "关"

private val glassModes = listOf("0" to "普通表面", "1" to "毛玻璃", "2" to "液态玻璃")
private fun componentMaterialLink(component: String, title: String = "玻璃材质参数") =
    Setting.Link("glass_component_$component", title)

private val materialGroups = linkedMapOf(
    "首页与会话" to listOf(
        componentMaterialLink("home_top", "首页顶栏"),
        componentMaterialLink("navigation", "首页底栏与指示器"),
        componentMaterialLink("conversation_tabs", "会话分组"),
        componentMaterialLink("conversation_cards", "独立会话卡片"),
    ),
    "聊天与输入" to listOf(
        componentMaterialLink("chat_header", "聊天顶栏"),
        componentMaterialLink("chat_footer", "聊天输入栏"),
        componentMaterialLink("chat_toolbar", "输入区快捷工具"),
        componentMaterialLink("chat_panels", "表情与更多面板"),
        componentMaterialLink("chat_voice", "语音输入与按住说话"),
        componentMaterialLink("chat_multiselect", "消息多选操作栏"),
    ),
    "消息内容" to listOf(
        Setting.Link("bubble", "消息气泡"),
        componentMaterialLink("message_cards", "链接与文件卡片"),
        componentMaterialLink("message_voice", "语音消息"),
    ),
    "菜单与弹窗" to listOf(
        componentMaterialLink("plus_menu", "首页加号菜单"),
        componentMaterialLink("conversation_menu", "会话长按菜单"),
        componentMaterialLink("message_menu", "消息长按菜单"),
        componentMaterialLink("message_delete", "消息删除确认框"),
    ),
    "朋友圈与其他页面" to listOf(
        componentMaterialLink("moments_top", "朋友圈顶栏"),
        componentMaterialLink("moments_cards", "朋友圈动态卡片"),
        componentMaterialLink("native_top", "通用页面顶栏"),
        componentMaterialLink("page_cards", "通讯录、发现与我的卡片"),
    ),
)
private val materialTitles = materialGroups.values.flatten().associate { it.target to it.title }

internal const val MATERIAL_PAGE = "material"

private fun settingsGroups(state: SettingsState): List<PageGroup> = listOf(
    PageGroup("消息与通知", listOf(messageActionsPage(), notificationRepliesPage())),
    PageGroup("聊天界面", listOf(
        chatHeaderPage(state), chatFooterPage(state), chatToolbarPage(), bubblePage(state), messageAppearancePage(),
    )),
    PageGroup("首页与导航", listOf(topBarPage(), bottomBarPage(), sidePanelPage())),
    PageGroup("会话列表", listOf(groupingPage(), conversationCardsPage(), conversationMenuPage(), markReadPage())),
    PageGroup("页面与外观", listOf(momentsPage(), contactsPage(), discoverCardsPage(), backgroundPage(state), avatarCornerPage())),
    PageGroup("材质与弹窗", listOf(materialPage(state), componentMaterialsPage(), menuPage())),
    PageGroup("隐私与诊断", listOf(networkPage(), diagnosticsPage())),
)

internal fun SettingsState.pageOf(id: String): SettingsPage? {
    when (id) {
        "contacts_cards" -> return contactsCardsPage()
        "me_cards" -> return meCardsPage()
        "settings_cards" -> return settingsCardsPage()
    }
    if (id.startsWith("glass_component_")) {
        return materialTitles[id]?.let { componentMaterialPage(this, id.removePrefix("glass_component_"), it) }
    }
    return groups.firstNotNullOfOrNull { group -> group.pages.firstOrNull { it.id == id } }
}

// ---------------------------------------------------------------- 首页

private fun conversationMenuPage() = SettingsPage(
    id = "home_conversation_menu",
    title = "会话长按菜单",
    summary = "玻璃卡片与阴影",
    master = Setting.Flag("home_conversation_menu_glass_enabled", "会话菜单玻璃卡片"),
    sections = listOf(Section(null, null, listOf(
        Setting.Flag("home_conversation_menu_shadow_enabled", "玻璃卡片阴影"),
        componentMaterialLink("conversation_menu"),
    ))),
)

private fun topBarPage() = SettingsPage(
    id = "top_bar",
    title = "首页顶栏",
    summary = "悬浮卡片、资料卡、搜索与快捷入口",
    status = {
        "卡片 ${onOff(it, "top_floating_cards")} · 资料卡 ${onOff(it, "top_profile_enabled")} · 快捷入口 ${onOff(it, "top_scan_enabled")}"
    },
    sections = listOf(
        Section(
            "悬浮卡片",
            "左边是资料卡和标题（关闭资料卡时只有标题），右边只放搜索和「+」",
            listOf(
                Setting.Flag(
                    "top_cards_hide_title", "隐藏页面标题",
                    "隐藏微信（含未读数）、通讯录、发现页顶栏的标题",
                ),
                Setting.Flag(
                    "top_cards_overlay", "内容延伸到顶栏下方",
                    "顶栏变透明，列表从卡片下方滚过；关闭则保留原来的不透明顶栏",
                ),
                Setting.Flag(
                    "top_cards_progressive_blur", "顶部渐进模糊",
                    "状态栏和卡片后方的内容越靠上越模糊，向下渐变清晰（需开启「内容延伸到顶栏下方」，Android 13+）",
                ),
                componentMaterialLink("home_top"),
                componentMaterialLink("native_top", "通用页面顶栏材质"),
                componentMaterialLink("plus_menu", "加号菜单材质"),
            ),
            master = Setting.Flag("top_floating_cards", "启用悬浮卡片"),
        ),
        Section(
            "资料卡",
            "在顶栏显示微信本人的头像与昵称",
            listOf(
                Setting.Text("top_title", "标题文字", "留空则保持微信原样"),
                Setting.Photo("top_avatar_path", "顶栏头像"),
                Setting.Flag("top_search_bar", "显示搜索框"),
                Setting.Text("top_search_hint", "搜索框提示", "留空则显示“搜索”"),
            ),
            master = Setting.Flag("top_profile_enabled", "启用资料卡"),
        ),
        Section(
            "快捷入口",
            "顶栏右侧的扫码、收付款等入口，可逐项选择",
            listOf(
                Setting.Flag("tool_scan", "扫一扫"),
                Setting.Flag("tool_group", "发起群聊"),
                Setting.Flag("tool_qrcode", "二维码名片"),
                Setting.Flag("tool_pay", "收付款"),
                Setting.Flag("tool_friend", "添加朋友"),
            ),
            master = Setting.Flag("top_scan_enabled", "启用快捷入口"),
        ),
        Section("下拉小程序", rows = listOf(
            Setting.Flag("mini_search_enabled", "小程序搜索框液态玻璃", "适用于首页下拉入口和小程序搜索页，开启全局背景后列表可透出壁纸。"),
        )),
    ),
)

private fun bottomBarPage() = SettingsPage(
    id = "bottom_bar",
    title = "首页底栏",
    summary = "导航的尺寸、图标与滚动行为",
    master = Setting.Flag("bottom_bar_enabled", "启用首页底栏"),
    sections = listOf(
        Section(
            "外观",
            null,
            listOf(
                Setting.Flag("nav_bar_use_floating", "悬浮胶囊", "胶囊浮在列表上方，不再占据布局空间"),
                Setting.Range("nav_bar_scale", "底栏缩放", 50, 150, percent()),
                Setting.Flag("nav_bar_use_wechat_icons", "使用微信原生图标"),
                Setting.Flag("nav_bar_hide_labels", "隐藏标签文字"),
                Setting.Flag("nav_bar_show_finder_badge", "显示发现角标"),
                componentMaterialLink("navigation"),
            ),
        ),
        Section(
            "行为",
            null,
            listOf(
                Setting.Flag("nav_bar_animate_page_change", "点击切页动画"),
                Setting.Flag("nav_bar_auto_hide_on_scroll", "会话滚动时自动收起"),
                Setting.Flag("nav_bar_dynamic_gravity_highlight", "随设备倾斜移动高光"),
            ),
        ),
    ),
)

private fun groupingPage() = SettingsPage(
    id = "conversation_filter",
    title = "会话分组",
    summary = "在会话列表上方显示可编辑的分组",
    master = Setting.Flag("conversation_filter_enabled", "会话分组"),
    sections = listOf(Section(null, rows = listOf(componentMaterialLink("conversation_tabs")))),
)

private fun conversationCardsPage() = SettingsPage(
    id = "conversation_cards",
    title = "会话卡片",
    summary = "独立卡片、已登录设备与折叠置顶聊天",
    sections = listOf(
        Section("会话列表", rows = listOf(
            Setting.Range("conversation_cards_corner_dp", "会话卡片圆角", 0, 40, dp()),
            componentMaterialLink("conversation_cards", "会话卡片材质"),
        ), master = Setting.Flag("conversation_cards_enabled", "独立会话卡片")),
        Section("会话转场", rows = listOf(
            Setting.Flag("conversation_open_motion", "卡片展开与收起", "从首页卡片展开聊天、公众号、服务号或折叠的聊天，返回时收回对应卡片。"),
        )),
        Section("列表顶部", rows = listOf(
            Setting.Flag("device_card_enabled", "已登录设备卡片"),
            Setting.Flag("fold_card_enabled", "折叠置顶聊天玻璃"),
        )),
    ),
)

private fun contactsPage() = SettingsPage(
    id = "contacts_actions",
    title = "通讯录与朋友资料",
    summary = "联系人独立搜索、合并入口与快速备注",
    sections = listOf(
        Section("通讯录", rows = listOf(
            Setting.Flag("contacts_search_only", "通讯录独立搜索", "合并群聊、标签、公众号和服务号入口，点通讯录右上角的放大镜只查找联系人。"),
        )),
        Section("朋友资料", rows = listOf(
            Setting.Flag("profile_quick_remark", "个人主页快速备注", "点朋友资料右上角的「备注」编辑备注和标签。"),
        )),
    ),
)

private fun momentsPage() = SettingsPage(
    id = "moments",
    title = "朋友圈",
    summary = "发布、点赞彩蛋、悬浮按钮与动态卡片",
    sections = listOf(
        Section("发布", rows = listOf(
            Setting.Flag("moments_direct_album", "发朋友圈直接进相册", "轻点右上角相机直接选照片或视频，也可以在相册里拍摄。"),
        )),
        Section("点赞动效", rows = listOf(
            Setting.Flag("moments_like_confetti", "点赞彩蛋撒花", "播放彩蛋时同时飘出彩纸，全年可用。"),
        ), master = Setting.Flag("moments_like_egg", "朋友圈点赞彩蛋", "点赞、自己的动态收到赞或打开个人相册时播放爱心动效。")),
        Section("顶栏", rows = listOf(
            Setting.Flag("top_moments_progressive_blur", "顶部渐进模糊", "从状态栏到按钮下方逐渐变清晰"),
            componentMaterialLink("moments_top", "朋友圈顶栏材质"),
        ), master = Setting.Flag("top_moments_cards", "悬浮返回与相机按钮")),
        Section("动态列表", rows = listOf(
            Setting.Flag("moments_comment_cards_enabled", "评论卡片布局", "昵称与正文分行、作者标记、回复缩进与虚线分隔"),
            Setting.Range("moments_cards_corner_dp", "动态卡片圆角", 0, 40, dp()),
            componentMaterialLink("moments_cards", "动态卡片材质"),
        ), master = Setting.Flag("moments_cards_enabled", "朋友圈动态卡片")),
        Section("互动消息", rows = listOf(
            Setting.Flag("moments_interaction_cards_enabled", "朋友的互动消息卡片", "同时应用于全部互动消息"),
        )),
        Section("个人主页", rows = listOf(
            Setting.Flag("moments_personal_cards_enabled", "我的朋友圈卡片"),
        )),
    ),
)

private fun discoverCardsPage() = SettingsPage(
    id = "discover_cards",
    title = "页面卡片",
    summary = "搜索、通讯录、发现、我与设置页的列表样式",
    sections = listOf(
        Section(
            "首页与搜索",
            null,
            listOf(
                Setting.Link("contacts_cards", "通讯录卡片"),
                Setting.Flag("discover_cards_enabled", "发现页卡片"),
                Setting.Link("me_cards", "「我」页卡片"),
                Setting.Link("settings_cards", "设置与功能列表卡片"),
                Setting.Flag("search_cards_enabled", "搜索", "搜索框、最近搜索与关键词结果卡片"),
                Setting.Flag("chat_search_cards_enabled", "查找聊天记录", "搜索框、图片标签、搜索结果卡片和聊天日期选择器"),
                componentMaterialLink("page_cards", "页面卡片材质"),
            ),
        ),
    ),
)

private fun contactsCardsPage() = SettingsPage(
    id = "contacts_cards",
    title = "通讯录卡片",
    summary = "通讯录、联系人列表与联系人选择页面的卡片样式",
    master = Setting.Flag("contacts_cards_enabled", "启用通讯录卡片"),
    sections = listOf(
        Section("通讯录与联系人选择", rows = listOf(
                Setting.Flag("start_group_cards_enabled", "发起群聊"),
                Setting.Flag("recommend_friend_cards_enabled", "推荐给朋友"),
                Setting.Flag("friend_remark_cards_enabled", "设置朋友资料"),
                Setting.Flag("friend_requests_cards_enabled", "新的朋友"),
                Setting.Flag("contact_rooms_cards_enabled", "群聊列表"),
                Setting.Flag("contact_labels_cards_enabled", "标签"),
                Setting.Flag("contact_brands_cards_enabled", "公众号"),
                Setting.Flag("contact_enterprise_cards_enabled", "企业联系人"),
                Setting.Flag("contact_openim_cards_enabled", "企业微信联系人"),
                Setting.Flag("only_chat_cards_enabled", "仅聊天的朋友"),
        )),
    ),
)

private fun meCardsPage() = SettingsPage(
    id = "me_cards",
    title = "「我」页卡片",
    summary = "「我」、服务、收藏与相册页面的卡片样式",
    master = Setting.Flag("me_cards_enabled", "启用「我」页卡片"),
    sections = listOf(Section(null, rows = listOf(
        Setting.Flag("me_services_cards_enabled", "服务"),
        Setting.Flag("me_favorites_cards_enabled", "收藏"),
        Setting.Flag("me_album_cards_enabled", "相册顶部标签栏"),
    ))),
)

private fun settingsCardsPage() = SettingsPage(
    id = "settings_cards",
    title = "设置与功能列表卡片",
    summary = "设置、联系人详情与聊天信息页面的卡片样式",
    master = Setting.Flag("settings_cards_enabled", "启用设置与功能列表卡片"),
    sections = listOf(Section(null, rows = listOf(
                Setting.Flag("add_friend_cards_enabled", "添加朋友"),
                Setting.Flag("settings_search_glass_enabled", "设置搜索页输入框"),
                Setting.Flag("contact_profile_cards_enabled", "联系人详情与朋友资料"),
                Setting.Flag("contact_added_time", "显示添加时间", "在朋友信息卡片末行显示添加日期，微信有记录时可见。"),
                Setting.Flag("friend_settings_cards_enabled", "朋友设置"),
                Setting.Flag("friend_permissions_cards_enabled", "朋友权限"),
                Setting.Flag("chat_info_cards_enabled", "聊天信息"),
                Setting.Flag("room_info_cards_enabled", "群聊信息"),
    ))),
)

private fun sidePanelPage() = SettingsPage(
    id = "home_side_panel",
    title = "侧滑面板",
    summary = "右滑打开、左滑收起；长按侧栏进入编辑",
    master = Setting.Flag("home_side_panel_enabled", "侧滑面板"),
)

private fun markReadPage() = SettingsPage(
    id = "mark_all_read",
    title = "一键已读",
    summary = "在首页「+」菜单显示一键已读入口",
    master = Setting.Flag("mark_all_read_enabled", "启用一键已读"),
    sections = listOf(
        Section(null, null, listOf(Setting.Button("markAllRead", "立即全部标为已读", primary = true))),
    ),
)

// ---------------------------------------------------------------- 聊天

private fun messageActionsPage() = SettingsPage(
    id = "message_actions",
    title = "消息操作",
    summary = "半屏相册、左滑引用与防撤回",
    sections = listOf(
        Section("相册与复制", rows = listOf(
            Setting.Flag("chat_album_sheet", "聊天窗半屏相册", "从聊天窗口打开相册时，选择器从底部展开。"),
        )),
        Section("聊天手势与快捷按钮", rows = listOf(
            Setting.Flag("chat_swipe_quote", "左滑引用消息", "向左滑动聊天气泡，松手后引用这条消息。"),
            Setting.Flag("chat_jump_to_bottom", "回到最新消息", "上翻聊天记录后，向下浏览时在右下角显示快捷按钮。"),
        )),
        Section("消息保留", rows = listOf(
            Setting.Flag("message_keep_recalled", "消息防撤回", "在本机保留对方撤回的已接收消息，不影响自己撤回。无法恢复开启前已撤回的消息。"),
        )),
    ),
)

private fun notificationRepliesPage() = SettingsPage(
    id = "notification_replies",
    title = "通知快捷回复",
    summary = "通知横幅、桌面聊天气泡与模拟消息",
    sections = listOf(
        Section("通知横幅", rows = listOf(
            Setting.Flag("notification_delay", "延迟消失", "微信在后台过早收起通知时，保留到消息通知发出后 6.5 秒。可以随时划掉。"),
            Setting.Flag("notification_pull", "下拉回复", "下拉展开回复，上滑收起，再上滑关闭横幅。"),
            Setting.Flag("notification_hold", "长按回复", "长按横幅或通知中心的微信卡片展开回复。"),
            Setting.Flag("notification_blur", "回复模糊过渡", "回复框展开时从模糊过渡到清晰。"),
        ), master = Setting.Flag("notification_quick_reply", "悬浮通知快捷回复",
            "直接回复新消息。使用下拉或长按手势，需在 LSPosed 勾选系统界面，更新模块后重启手机。")),
        Section("桌面气泡", rows = listOf(
            Setting.Flag("notification_bubble_keep", "保留聊天气泡", "微信收起通知时，已显示的气泡最多再保留 5 分钟。手动关闭或息屏后结束。"),
        ),
            master = Setting.Flag("notification_bubbles", "原生聊天气泡快捷回复",
                "点击悬浮头像打开聊天小窗。请先在系统通知设置中允许微信气泡。")),
        Section("本机测试", rows = listOf(
            Setting.Button("sampleMessage", "模拟消息", "3 秒后显示通知，可切到桌面测试。模拟回复不会发给联系人。"),
        )),
    ),
)

private fun messageAppearancePage() = SettingsPage(
    id = "chat_message_appearance",
    title = "消息样式",
    summary = "发送动效、连续消息、头像与消息卡片",
    sections = listOf(
        Section("动效", null, listOf(
            Setting.Flag("chat_send_motion", "发送动效", "发送文字时，输入框平滑收成消息气泡，其他消息轻轻浮入。"),
            Setting.Flag("chat_recall_motion", "撤回动效", "撤回消息时，屏幕上的气泡会碎成粒子，轻轻飘散。"),
        )),
        Section("连续消息", null, listOf(
            Setting.Flag("chat_message_grouping_enabled", "连续消息分组样式", "首尾包裹，组内圆角与间距收紧"),
            Setting.Range("chat_message_group_gap_dp", "组内消息间距", 2, 12, dp()),
        )),
        Section("头像", null, listOf(
            Setting.Flag("chat_avatar_grouping_enabled", "连续消息合并头像", "同一发送者仅最后一条显示头像"),
            Setting.Flag("chat_avatar_bottom_align_enabled", "头像与气泡底边对齐"),
        )),
        Section("图片与文件", null, listOf(
            Setting.Flag("chat_message_images_rounded", "图片消息圆角", "统一图片边缘，保留原图清晰度"),
            Setting.Flag("chat_message_cards_enabled", "链接与文件卡片", "统一圆角、背景和按下反馈"),
            Setting.Range("chat_message_cards_corner_dp", "消息卡片圆角", 0, 40, dp()),
            componentMaterialLink("message_cards", "链接与文件卡片材质"),
        )),
        Section("语音消息", null, listOf(
            Setting.Flag("chat_message_voice_enabled", "语音消息样式", "统一圆角、玻璃背景与按下反馈"),
            Setting.Range("chat_message_voice_corner_dp", "语音消息圆角", 0, 40, dp()),
            componentMaterialLink("message_voice", "语音消息材质"),
        )),
        Section("表情包消息", null, listOf(
            Setting.Flag("chat_message_stickers_enabled", "表情包样式", "保留透明背景，统一圆角与按压反馈"),
            Setting.Range("chat_message_stickers_corner_dp", "表情包圆角", 0, 40, dp()),
        )),
    ),
)

private fun chatHeaderPage(state: SettingsState): SettingsPage {
    val separated = state.value("floating_chat_header_layout_style") == "SEPARATED"
    return SettingsPage(
        id = "chat_header",
        title = "聊天顶栏",
        summary = "悬浮标题、分体布局、圆角与间距",
        master = Setting.Flag("floating_chat_header_enabled", "启用悬浮顶栏"),
        sections = listOf(
            Section(
                "样式",
                null,
                listOf(
                    Setting.Pick(
                        "floating_chat_header_layout_style",
                        "布局",
                        listOf("INTEGRATED" to "整体式", "SEPARATED" to "分体式"),
                    ),
                    componentMaterialLink("chat_header"),
                ),
            ),
            Section(
                "间距",
                null,
                buildList {
                    add(Setting.Range("floating_chat_header_side_margin", "左右间距", 0, 32, dp()))
                    add(Setting.Range("floating_chat_header_top_gap", "顶部间距", 0, 24, dp()))
                    add(Setting.Range("floating_chat_header_extra_gap", "卡片间距", 0, 24, dp()))
                    if (separated) add(Setting.Range("floating_chat_header_component_gap", "分体组件间距", 0, 24, dp()))
                },
            ),
            Section(
                "外形",
                null,
                listOf(
                    Setting.Range("floating_chat_header_corner_radius", "圆角", 0, 32, dp()),
                    Setting.Range("floating_chat_header_elevation", "阴影高度", 0, 16, dp()),
                ),
            ),
        ),
    )
}

private fun chatToolbarPage() = SettingsPage(
    id = "chat_toolbar",
    title = "聊天工具栏",
    summary = "输入框上方的快捷工具条，可逐项启用并调整顺序",
    master = Setting.Flag("chat_toolbar_enabled", "启用聊天工具栏"),
    sections = listOf(
        Section(null, rows = listOf(componentMaterialLink("chat_toolbar"))),
        Section("工具", "长按工具栏图标也可拖动换位", listOf(Setting.Tools("chat_toolbar_enabled_items"))),
    ),
)

private fun chatFooterPage(state: SettingsState): SettingsPage {
    val separated = state.value("floating_chat_footer_layout_style") == "SEPARATED"
    return SettingsPage(
        id = "chat_footer",
        title = "输入栏与面板",
        summary = "悬浮输入栏、表情、语音与更多面板",
        master = Setting.Flag("floating_chat_footer_enabled", "启用悬浮输入栏"),
        sections = listOf(
            Section(
                "样式",
                null,
                listOf(
                    Setting.Pick(
                        "floating_chat_footer_layout_style",
                        "布局",
                        listOf("INTEGRATED" to "整体式", "SEPARATED" to "分体式"),
                    ),
                    componentMaterialLink("chat_footer"),
                    componentMaterialLink("chat_multiselect", "消息多选操作栏材质"),
                ),
            ),
            Section(
                "间距",
                null,
                buildList {
                    add(Setting.Range("floating_chat_footer_bottom_gap", "底部间距", 0, 24, dp()))
                    add(Setting.Range("floating_chat_footer_side_margin", "左右间距", 0, 32, dp()))
                    if (separated) add(Setting.Range("floating_chat_footer_component_gap", "分体组件间距", 0, 24, dp()))
                },
            ),
            Section(
                "外形",
                null,
                listOf(
                    Setting.Range("floating_chat_footer_corner_radius", "圆角", 0, 32, dp()),
                    Setting.Range("floating_chat_footer_elevation", "阴影高度", 0, 16, dp()),
                ),
            ),
            Section(
                "面板",
                "表情、更多等面板的位置与高度",
                listOf(
                    Setting.Flag("floating_chat_footer_panel_above", "面板显示在输入栏上方"),
                    Setting.Range("floating_chat_footer_more_height_dp", "更多面板高度", 220, 360, dp()),
                    componentMaterialLink("chat_panels", "表情与更多面板材质"),
                    componentMaterialLink("chat_voice", "语音输入与按住说话材质"),
                ),
            ),
        ),
    )
}

private fun bubblePage(state: SettingsState): SettingsPage {
    val mode = state.number("bubble_mode", 0)
    return SettingsPage(
        id = "bubble",
        title = "消息气泡",
        summary = "液态玻璃、毛玻璃、自定义图片与透明气泡",
        master = Setting.Flag("bubble_enabled", "启用自定义气泡"),
        sections = buildList {
            add(Section("材质", null, listOf(Setting.Pick("bubble_mode", "气泡材质", listOf("3" to "液态玻璃", "0" to "毛玻璃", "1" to "自定义图片", "2" to "透明气泡")))))
            if (mode == 0 || mode == 3) {
                add(
                    Section(
                        if (mode == 3) "液态玻璃" else "毛玻璃",
                        if (mode == 3) "实时折射聊天背景，随气泡位置更新。"
                        else "实时模糊聊天背景，随气泡位置更新；纯色背景效果较轻。",
                        buildList {
                            add(Setting.Flag("bubble_glass_follow_global", "跟随全局玻璃参数"))
                            if (state.value("bubble_glass_follow_global") != "false") {
                                add(Setting.Link(MATERIAL_PAGE, "全局玻璃参数"))
                            } else {
                                add(Setting.Range("bubble_glass_blur_dp", "背景模糊", 0, 40, dp()))
                                add(Setting.Range("bubble_glass_tint", "表面不透明度", 0, 255, format = { v -> "${Math.round(v * 100f / 255f)}%" }))
                                if (mode == 3) addAll(glassOptics("bubble_glass_"))
                            }
                        },
                    ),
                )
            }
            if (mode == 1) {
                add(
                    Section(
                        "图片",
                        ".9 图的圆角由原图控制",
                        listOf(
                            Setting.Photo("bubble_bg_path_peer", "对方气泡图片"),
                            Setting.Photo("bubble_bg_path_self", "我方气泡图片"),
                            Setting.Range("bubble_bg_alpha", "图片不透明度", 0, 255, format = { v -> "${Math.round(v * 100f / 255f)}%" }),
                        ),
                    ),
                )
            }
            add(Section("外形", null, listOf(Setting.Range("bubble_corner_radius_dp", "圆角半径", 0, 40, dp()))))
        },
    )
}

// ---------------------------------------------------------------- 外观

private fun menuPage() = SettingsPage(
    id = "menus",
    title = "菜单与弹窗",
    summary = "消息长按、删除确认、转发面板与菜单动画",
    sections = listOf(
        Section("聊天消息", rows = listOf(
            Setting.Flag("chat_message_menu_glass_enabled", "长按菜单玻璃", "聊天消息、输入框及朋友圈文字、评论、图片和链接"),
            componentMaterialLink("message_menu", "长按菜单材质"),
            Setting.Flag("delete_card_enabled", "单条消息删除确认卡片"),
            componentMaterialLink("message_delete", "删除确认框材质"),
            Setting.Flag("forward_sheet_enabled", "转发面板玻璃", "包括图片和视频长按分享面板"),
        )),
        Section("其他菜单", rows = listOf(
            Setting.Flag("sheet_motion_enabled", "从入口展开和收回"),
        ), master = Setting.Flag("sheet_glass_enabled", "独立菜单玻璃", "更多打开方式、服务管理、朋友圈详情菜单和接收文件安全提示")),
    ),
)

private fun componentMaterialsPage() = SettingsPage(
    id = "component_materials",
    title = "组件材质",
    summary = "按页面选择组件，单独调整材质或跟随全局设置",
    sections = materialGroups.map { (title, links) -> Section(title, rows = links) },
)

private fun componentMaterialPage(state: SettingsState, component: String, title: String): SettingsPage {
    val prefix = "glass_component_${component}_"
    val followsGlobal = state.value(prefix + "follow_global") != "false"
    val mode = state.number(prefix + "mode", 2)
    return SettingsPage(
        id = "glass_component_$component",
        title = title,
        summary = if (followsGlobal) "使用全局材质参数" else "仅调整此组件的材质",
        sections = buildList {
            add(Section(null, rows = listOf(Setting.Flag(prefix + "follow_global", "跟随全局材质"))))
            if (followsGlobal) {
                add(Section(null, rows = listOf(Setting.Link(MATERIAL_PAGE, "全局玻璃参数"))))
            } else {
                add(Section(null, rows = listOf(Setting.Pick(prefix + "mode", "表面效果", glassModes))))
                if (mode != 0) {
                    add(Section("玻璃", rows = listOf(
                        Setting.Range(prefix + "blur", "背景模糊", 0, 40, dp(), fallback = { if (mode == 1) 25 else 8 }),
                        Setting.Range(prefix + "opacity", "表面不透明度", 0, 100, percent(), fallback = {
                            if (mode == 1) 65 else if (it.number(prefix + "blur", 8) > 0) 40 else 0
                        }),
                    )))
                }
                if (mode == 2) add(Section("玻璃特性", rows = glassOptics(prefix)))
            }
        },
    )
}

private fun glassOptics(prefix: String) = listOf(
    Setting.Range(prefix + "refraction", "折射强度", 0, 200, percent(), fallback = { 100 }),
    Setting.Range(prefix + "edge_width", "折射边缘宽度", 0, 48, dp(), fallback = { 24 }),
    Setting.Range(prefix + "dispersion", "色散强度", 0, 100, percent(), fallback = { 0 }),
    Setting.Range(prefix + "highlight", "边缘高光", 0, 200, percent(), fallback = { 100 }),
    Setting.Range(prefix + "saturation", "背景饱和度", 0, 200, percent(), fallback = { 150 }),
)

/** Matches LiquidGlassLayer.tintAlpha's defaults: liquid 40% (0% without blur), frosted 65%. */
internal fun defaultSurfaceOpacity(state: SettingsState): Int = when (state.value("nav_bar_glass_mode")) {
    "1" -> 65
    "2" -> if (state.number("nav_bar_blur_radius", 8) > 0) 40 else 0
    else -> 100
}

private fun surfaceOpacity(state: SettingsState): Int =
    state.value("nav_bar_surface_opacity").toIntOrNull() ?: defaultSurfaceOpacity(state)

private fun materialPage(state: SettingsState): SettingsPage {
    val glass = state.value("nav_bar_glass_mode") != "0"
    return SettingsPage(
        id = MATERIAL_PAGE,
        title = "全局材质",
        summary = "跟随全局的组件共用此处参数",
        status = { s ->
            val mode = glassModes.firstOrNull { it.first == s.value("nav_bar_glass_mode") }?.second ?: "普通表面"
            if (s.value("nav_bar_glass_mode") == "0") mode
            else "$mode · 模糊 ${s.number("nav_bar_blur_radius", 0)} dp · 不透明度 ${surfaceOpacity(s)}%"
        },
        sections = buildList {
            add(Section(null, null, listOf(Setting.Pick("nav_bar_glass_mode", "表面效果", glassModes))))
            if (glass) {
                add(
                    Section(
                        "玻璃",
                        "不透明度是盖在模糊背景上的底色浓度；调低更通透，调高更接近实色。背景无法采样时仍显示实色。",
                        listOf(
                            Setting.Range("nav_bar_blur_radius", "背景模糊", 0, 40, dp()),
                            Setting.Range(
                                "nav_bar_surface_opacity", "表面不透明度", 0, 100, percent(),
                                fallback = ::defaultSurfaceOpacity,
                            ),
                        ),
                    ),
                )
            } else {
                add(Section(null, null, listOf(Setting.Note("普通表面为实色卡片，不使用模糊与不透明度。"))))
            }
            if (state.value("nav_bar_glass_mode") == "2" ||
                (state.value("bubble_mode") == "3" && state.value("bubble_glass_follow_global") != "false")) {
                add(
                    Section(
                        "折射与色散",
                        "折射让边缘背景产生弯曲；边缘越宽，弯曲范围越大。色散为边缘增加彩色分光，设为 0 可关闭。",
                        listOf(
                            Setting.Range("nav_bar_glass_refraction", "折射强度", 0, 200, percent(), fallback = { 100 }),
                            Setting.Range("nav_bar_glass_edge_width", "折射边缘宽度", 0, 48, dp(), fallback = { 24 }),
                            Setting.Range("nav_bar_glass_dispersion", "色散强度", 0, 100, percent(), fallback = { 0 }),
                        ),
                    ),
                )
                add(
                    Section(
                        "光泽与色彩",
                        "高光控制玻璃边缘的亮度。饱和度 100% 为原色，低于 100% 更素净，高于 100% 更鲜艳。",
                        listOf(
                            Setting.Range("nav_bar_glass_highlight", "边缘高光", 0, 200, percent(), fallback = { 100 }),
                            Setting.Range("nav_bar_glass_saturation", "背景饱和度", 0, 200, percent(), fallback = { 150 }),
                        ),
                    ),
                )
            }
            add(Section("单独调整", rows = listOf(Setting.Link("component_materials", "组件材质"))))
        },
    )
}

private fun backgroundPage(state: SettingsState) = SettingsPage(
    id = "background",
    title = "背景与壁纸",
    summary = "为微信设置通用背景，也可以单独设置首页壁纸",
    status = { "全局背景 ${onOff(it, "global_bg_enabled")} · 首页壁纸 ${onOff(it, "tab_bg_enabled")}" },
    sections = listOf(
        Section(
            "全局背景",
            "图片铺在首页、聊天和其他适配页面的内容下方。选图、图片预览、扫一扫和通话等页面使用微信原生背景。",
            listOf(
                Setting.Photo("global_bg_path", "背景图"),
                Setting.Range("global_bg_opacity", "不透明度", 1, 100, percent()),
                Setting.Flag("global_bg_transparent_status_bar", "透明状态栏", "背景图延伸到状态栏区域"),
            ) + if (state.flag("global_bg_enabled")) listOf(
                Setting.Pick("moments_profile_layout", "朋友圈头像与昵称布局", listOf(
                    "1" to "居中对称", "2" to "靠左", "0" to "靠右", "3" to "隐藏头像和昵称",
                )),
            ) else emptyList(),
            master = Setting.Flag("global_bg_enabled", "启用全局背景"),
        ),
        Section(
            "首页壁纸",
            "微信、通讯录、发现和我优先使用这张壁纸。开启对应卡片后，折叠的聊天和已登录设备页也会使用它。聊天页使用各自的背景设置。",
            buildList {
                add(Setting.Photo("tab_bg_global", "壁纸"))
                add(Setting.Flag("tab_bg_original", "原图显示", "保留壁纸亮度和清晰度"))
                if (!state.flag("tab_bg_original"))
                    add(Setting.Range("tab_bg_alpha", "壁纸不透明度", 0, 100, percent()))
            },
            master = Setting.Flag("tab_bg_enabled", "启用首页壁纸"),
        ),
    ),
)

private fun avatarCornerPage() = SettingsPage(
    id = "avatar_corner",
    title = "头像圆角",
    summary = "自定义聊天、会话列表、通讯录与朋友圈的头像圆角",
    master = Setting.Flag("avatar_corner_enabled", "启用自定义头像圆角"),
    status = {
        if (!it.flag("avatar_corner_enabled")) {
            "已关闭"
        } else {
            when (val pct = it.number("avatar_corner_percent", 50)) {
                0 -> "已开启 · 直角 (0%)"
                50 -> "已开启 · 圆形 (50%)"
                else -> "已开启 · 圆角 $pct%"
            }
        }
    },
    sections = listOf(
        Section(
            "圆角大小",
            "0% 为直角方形，10% 接近微信默认，50% 为正圆形；按头像尺寸等比例缩放",
            listOf(
                Setting.Range("avatar_corner_percent", "圆角比例", 0, 50, percent()),
                Setting.Note("开关与比例修改后立即生效，无需重启微信；旧列表头像在刷新或滚动后更新。"),
            ),
        ),
    ),
)

// ---------------------------------------------------------------- 隐私与诊断

private fun networkPage() = SettingsPage(
    id = "network",
    title = "联网数据",
    summary = "天气、位置查询与一言；默认关闭",
    master = Setting.Flag(
        "location_network_enabled",
        "启用联网数据",
        "不上传聊天、联系人或资料正文",
        confirm = "侧栏跟随当前位置时，会在打开侧栏后获取设备位置，由系统地名服务识别区县。" +
            "手动搜索时，输入的地名会发送给 Nominatim。日历和侧栏天气会向小米发送经纬度或已保存的城市代码。\n" +
            "一言会向 v1.hitokoto.cn 发送分类与长度条件。\n不会上传聊天、联系人、昵称、头像或状态正文。",
    ),
    sections = listOf(
        Section(
            "定位",
            "需要先在系统设置中授予微信精确定位权限",
            listOf(Setting.Button("updateLocation", "更新定位")),
        ),
        Section(
            "会发送的数据",
            null,
            listOf(
                Setting.Note("定位：经纬度交给系统地名服务识别区县；手动搜索的地名发送给 Nominatim。"),
                Setting.Note("天气：小米天气接收保存的经纬度或所选城市代码。"),
                Setting.Note("一言：向 v1.hitokoto.cn 发送分类与长度条件。"),
            ),
        ),
    ),
)

private fun diagnosticsPage() = SettingsPage(
    id = "diagnostics",
    title = "日志与诊断",
    summary = "功能异常时开启调试日志，便于排查",
    status = { "调试日志 ${onOff(it, "log_enabled")}" },
    sections = listOf(
        Section(
            null,
            null,
            listOf(
                Setting.Flag("log_enabled", "调试日志", "功能异常时开启，便于排查"),
                Setting.Button("log", "查看日志"),
                Setting.Button("copyDiagnostic", "复制脱敏诊断"),
            ),
        ),
    ),
)
