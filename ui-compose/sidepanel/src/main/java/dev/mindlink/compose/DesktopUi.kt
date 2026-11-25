package dev.mindlink.compose

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.mindlink.ui.FontAwesomeIcons
import dev.mindlink.ui.LiquidTopBarButton
import dev.mindlink.ui.MindLinkCard
import dev.mindlink.ui.MindLinkColors
import dev.mindlink.ui.MindLinkListRow
import dev.mindlink.ui.MindLinkPage
import dev.mindlink.ui.MindLinkSectionHeader
import dev.mindlink.ui.MindLinkTheme
import dev.mindlink.ui.MindLinkTopBar
import java.util.WeakHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Launcher entry in the same payload as the drawer/settings; no host settings or objects cross it. */
object DesktopUi {
    private class DocMeta(
        val title: String,
        val icon: ImageVector,
    )

    private class Navigation(saved: Bundle?) {
        var document by mutableStateOf(saved?.getString(DOCUMENT_KEY)?.takeIf { it in documents.keys })
        var forward by mutableStateOf(true)
        var refreshTick by mutableStateOf(0)

        fun open(file: String) {
            forward = true
            document = file
        }

        fun close(): Boolean {
            if (document == null) return false
            forward = false
            document = null
            return true
        }
    }

    private val navigation = WeakHashMap<View, Navigation>()
    private const val DOCUMENT_KEY = "mdl_desktop_document"
    private const val WECHAT = "com.tencent.mm"
    private const val MODULE_PKG = "dev.mindlink"
    private const val LSPOSED_MANAGER = "org.lsposed.manager"
    private const val XPOSED_AUTHORITY = "dev.mindlink.XposedService"
    private const val XPOSED_PROP = "META-INF/xposed/module.prop"
    private val documents = linkedMapOf(
        "README.md" to DocMeta("项目说明", FontAwesomeIcons.BookOpen),
        "THIRD-PARTY-NOTICES.md" to DocMeta("致谢与第三方声明", FontAwesomeIcons.CodeBranch),
        "LICENSE.txt" to DocMeta("GPL-3.0 许可", FontAwesomeIcons.ScaleBalanced),
    )

    @JvmStatic
    fun create(activity: Activity, saved: Bundle?): View {
        mainThread()
        check(activity.packageName == MODULE_PKG && Application.getProcessName() == MODULE_PKG) {
            "Desktop UI is module-process only"
        }
        val state = Navigation(saved)
        val dark = activity.resources.configuration.uiMode and 0x30 == 0x20
        val glyphs = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        // MainActivity builds this view before setContentView, so the window has no decor yet.
        val applyBars = {
            runCatching {
                activity.window.insetsController?.setSystemBarsAppearance(if (dark) 0 else glyphs, glyphs)
            }
        }
        applyBars()
        val view = SettingsUi.createContent(
            activity, activity, saved, Bundle(), emptyMap(), emptyMap(), emptyMap(), dark,
        ) {
            MindLinkTheme(dark = dark || isSystemInDarkTheme()) {
                DesktopScreen(activity, state)
            }
        }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                applyBars()
                v.removeOnAttachStateChangeListener(this)
            }

            override fun onViewDetachedFromWindow(v: View) = Unit
        })
        navigation[view] = state
        return view
    }

    @JvmStatic
    fun save(view: View, output: Bundle) {
        mainThread()
        SettingsUi.save(view, output)
        output.putString(DOCUMENT_KEY, navigation[view]?.document)
    }

    @JvmStatic
    fun lifecycle(view: View, resumed: Boolean) {
        if (resumed) navigation[view]?.let { it.refreshTick++ }
        SettingsUi.lifecycle(view, resumed)
    }

    @JvmStatic
    fun back(view: View): Boolean {
        mainThread()
        return navigation[view]?.close() ?: false
    }

    @JvmStatic
    fun dispose(view: View) {
        mainThread()
        navigation.remove(view)
        SettingsUi.dispose(view)
    }

    @Composable
    private fun DesktopScreen(activity: Activity, state: Navigation) {
        val document = state.document
        val homeListState = rememberLazyListState()
        val docListState = rememberLazyListState()
        val scope = rememberCoroutineScope()
        val wechat = remember { packageVersion(activity.packageManager, WECHAT) }
        val moduleSpec = remember { readModuleApiSpec(activity) }
        val manager = remember { packageVersion(activity.packageManager, LSPOSED_MANAGER) }
        var xposed by remember { mutableStateOf(XposedStatus.PENDING) }

        // The framework pushes its binder into this app's own provider; every change bumps refreshTick.
        DisposableEffect(activity) {
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    state.refreshTick++
                }
            }
            runCatching {
                activity.contentResolver.registerContentObserver(
                    Uri.parse("content://$XPOSED_AUTHORITY/status"), false, observer,
                )
            }
            onDispose { runCatching { activity.contentResolver.unregisterContentObserver(observer) } }
        }
        LaunchedEffect(state.refreshTick) {
            xposed = withContext(Dispatchers.IO) { queryXposedStatus(activity) }
        }

        LaunchedEffect(document) {
            if (document != null) docListState.scrollToItem(0)
        }

        val showScrollTop by remember(document) {
            derivedStateOf {
                document != null &&
                    (docListState.firstVisibleItemIndex > 0 || docListState.firstVisibleItemScrollOffset > 120)
            }
        }

        MindLinkPage(header = {
            MindLinkTopBar(
                title = document?.let { documents[it]?.title }.orEmpty(),
                navigation = {
                    if (document != null) {
                        LiquidTopBarButton(FontAwesomeIcons.ArrowLeft, "返回", onClick = { state.close() })
                    }
                },
                actions = {
                    if (document != null) {
                        AnimatedVisibility(
                            visible = showScrollTop,
                            enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.85f),
                            exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.85f),
                        ) {
                            LiquidTopBarButton(
                                FontAwesomeIcons.ArrowUp,
                                "回到顶部",
                                onClick = { scope.launch { docListState.animateScrollToItem(0) } },
                            )
                        }
                    }
                },
            )
        }) { top ->
            AnimatedContent(
                targetState = document,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    val direction = if (state.forward) 1 else -1
                    (slideInHorizontally(tween(260)) { width -> direction * width / 5 } + fadeIn(tween(240))) togetherWith
                        (slideOutHorizontally(tween(200)) { width -> -direction * width / 5 } + fadeOut(tween(160)))
                },
                label = "desktop-route",
            ) { target ->
                if (target != null) {
                    DocumentReader(activity, target, docListState, top)
                } else {
                    Home(
                        activity = activity,
                        wechat = wechat,
                        xposed = xposed,
                        moduleSpec = moduleSpec,
                        manager = manager,
                        onRefreshXposed = { state.refreshTick++ },
                        listState = homeListState,
                        top = top,
                        onOpenDocument = { state.open(it) },
                    )
                }
            }
        }
    }

    @Composable
    private fun Home(
        activity: Activity,
        wechat: String?,
        xposed: XposedStatus,
        moduleSpec: ModuleApiSpec,
        manager: String?,
        onRefreshXposed: () -> Unit,
        listState: LazyListState,
        top: Dp,
        onOpenDocument: (String) -> Unit,
    ) {
        val pm = activity.packageManager
        val version = remember { packageVersion(pm, MODULE_PKG).orEmpty() }
        val icon = remember {
            runCatching {
                val drawable = pm.getApplicationIcon(MODULE_PKG)
                val bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
                drawable.setBounds(0, 0, 256, 256)
                drawable.draw(Canvas(bitmap))
                bitmap.asImageBitmap()
            }.getOrNull()
        }

        var error by remember { mutableStateOf<String?>(null) }
        var confirmRestart by remember { mutableStateOf(false) }
        var restarting by remember { mutableStateOf(false) }
        var restartSuccess by remember { mutableStateOf(false) }
        var restartError by remember { mutableStateOf<String?>(null) }

        val padding = MindLinkColors.CONTENT_PADDING_DP.dp
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = padding, top = padding, end = padding, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "hero-top-pad") {
                if (top > 0.dp) Spacer(Modifier.height((top - padding).coerceAtLeast(0.dp)))
            }
            item(key = "hero-actions") {
                HeroActionCard(
                    icon = icon,
                    version = version,
                    wechat = wechat,
                    xposed = xposed,
                    restarting = restarting,
                    restartSuccess = restartSuccess,
                    error = error,
                    restartError = restartError,
                    onWechatBadgeClick = { if (wechat != null) openAppSettings(activity, WECHAT) },
                    onOpenWechat = { error = openWechat(activity) },
                    onRestartClick = {
                        restartSuccess = false
                        restartError = null
                        confirmRestart = true
                    },
                    onDismissSuccess = { restartSuccess = false },
                    onDismissError = {
                        error = null
                        restartError = null
                    },
                    onOpenWechatAppInfo = { openAppSettings(activity, WECHAT) },
                )
            }
            item(key = "xposed-status") {
                XposedStatusCard(xposed, moduleSpec, manager, onRefreshXposed)
            }
            item(key = "entry") {
                MindLinkCard(modifier = Modifier.fillMaxWidth()) {
                    MindLinkListRow(
                        title = "微信内设置",
                        summary = "首页右上角「+」→「Mdl 设置」或右滑侧栏",
                        modifier = Modifier.clickable(enabled = wechat != null) {
                            error = openWechat(activity)
                        },
                        leading = {
                            TonalIconTile(
                                icon = FontAwesomeIcons.Sliders,
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        },
                        trailing = {
                            Icon(
                                FontAwesomeIcons.ArrowUpRightFromSquare,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp),
                            )
                        },
                    )
                }
            }
            item(key = "about") {
                Column(Modifier.fillMaxWidth()) {
                    MindLinkSectionHeader("关于")
                    MindLinkCard(modifier = Modifier.fillMaxWidth()) {
                        documents.entries.forEachIndexed { index, (file, meta) ->
                            if (index > 0) RowDivider()
                            MindLinkListRow(
                                title = meta.title,
                                modifier = Modifier.clickable { onOpenDocument(file) },
                                leading = {
                                    TonalIconTile(
                                        icon = meta.icon,
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                },
                                trailing = {
                                    Icon(
                                        FontAwesomeIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp),
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }

        if (confirmRestart) {
            AlertDialog(
                onDismissRequest = { confirmRestart = false },
                icon = { Icon(FontAwesomeIcons.RotateRight, contentDescription = null) },
                title = { Text("重启微信") },
                text = {
                    Text("微信会被结束并重新打开，正在编辑的内容可能丢失。\n\n需要 root 授权；首次使用时 root 管理器会弹窗询问。")
                },
                confirmButton = {
                    Button(onClick = {
                        confirmRestart = false
                        restarting = true
                        restartSuccess = false
                        restartError = null
                        restartWechat(activity) { failure ->
                            restarting = false
                            if (failure == null) restartSuccess = true else restartError = failure
                        }
                    }) { Text("立即重启") }
                },
                dismissButton = { TextButton(onClick = { confirmRestart = false }) { Text("取消") } },
            )
        }
    }

    @Composable
    private fun HeroActionCard(
        icon: ImageBitmap?,
        version: String,
        wechat: String?,
        xposed: XposedStatus,
        restarting: Boolean,
        restartSuccess: Boolean,
        error: String?,
        restartError: String?,
        onWechatBadgeClick: () -> Unit,
        onOpenWechat: () -> Unit,
        onRestartClick: () -> Unit,
        onDismissSuccess: () -> Unit,
        onDismissError: () -> Unit,
        onOpenWechatAppInfo: () -> Unit,
    ) {
        val colors = MaterialTheme.colorScheme
        val gradient = Brush.linearGradient(
            listOf(colors.primaryContainer.copy(alpha = 0.45f), colors.surfaceContainerLow),
        )
        MindLinkCard(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, colors.outlineVariant.copy(alpha = 0.5f), MaterialTheme.shapes.extraLarge),
            colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(gradient)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Surface(
                        modifier = Modifier.size(60.dp),
                        shape = RoundedCornerShape(18.dp),
                        shadowElevation = 3.dp,
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.55f)),
                        color = colors.surfaceContainerLowest,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            if (icon != null) {
                                Image(icon, contentDescription = null, modifier = Modifier.fillMaxSize())
                            } else {
                                Icon(
                                    FontAwesomeIcons.Sliders,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                "WeLiquid",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (version.isNotBlank()) {
                                Surface(
                                    color = colors.primaryContainer,
                                    contentColor = colors.onPrimaryContainer,
                                    shape = CircleShape,
                                    modifier = Modifier.weight(1f, fill = false),
                                ) {
                                    Text(
                                        "v$version",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val level = xposed.level()
                            val tone = level.tone(colors)
                            StatusPill(
                                icon = level.icon,
                                text = level.badge,
                                container = tone.first,
                                content = tone.second,
                            )
                            StatusPill(
                                icon = if (wechat != null) FontAwesomeIcons.CircleCheck else FontAwesomeIcons.TriangleExclamation,
                                text = wechat?.let { "微信 $it" } ?: "未安装微信",
                                container = if (wechat != null) colors.secondaryContainer else colors.errorContainer,
                                content = if (wechat != null) colors.onSecondaryContainer else colors.onErrorContainer,
                                modifier = Modifier.weight(1f, fill = false),
                                onClick = if (wechat != null) onWechatBadgeClick else null,
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        enabled = wechat != null,
                        onClick = onOpenWechat,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Icon(
                            FontAwesomeIcons.ArrowUpRightFromSquare,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("打开微信", maxLines = 1)
                    }
                    FilledTonalButton(
                        enabled = wechat != null && !restarting,
                        onClick = onRestartClick,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        if (restarting) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                FontAwesomeIcons.RotateRight,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(if (restarting) "正在重启…" else "重启微信", maxLines = 1)
                    }
                }
                AnimatedVisibility(
                    visible = restartSuccess,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Surface(
                        color = colors.primaryContainer,
                        contentColor = colors.onPrimaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, top = 6.dp, end = 4.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(FontAwesomeIcons.CircleCheck, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text(
                                "已发送重启指令，正在重新打开微信",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = onDismissSuccess, modifier = Modifier.size(30.dp)) {
                                Icon(FontAwesomeIcons.Xmark, contentDescription = "关闭", modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                }
                val combinedError = restartError ?: error
                AnimatedVisibility(
                    visible = combinedError != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Surface(
                        color = colors.errorContainer,
                        contentColor = colors.onErrorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(start = 12.dp, top = 8.dp, end = 6.dp, bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    FontAwesomeIcons.TriangleExclamation,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    combinedError.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = onDismissError, modifier = Modifier.size(30.dp)) {
                                    Icon(FontAwesomeIcons.Xmark, contentDescription = "关闭", modifier = Modifier.size(13.dp))
                                }
                            }
                            if (restartError != null) {
                                TextButton(
                                    onClick = onOpenWechatAppInfo,
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                ) {
                                    Text("打开微信应用信息，手动强行停止", color = colors.onErrorContainer)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun StatusPill(
        icon: ImageVector,
        text: String,
        container: Color,
        content: Color,
        modifier: Modifier = Modifier,
        onClick: (() -> Unit)? = null,
    ) {
        Surface(
            color = container,
            contentColor = content,
            shape = CircleShape,
            modifier = modifier
                .clip(CircleShape)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(12.dp))
                Text(
                    text,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    @Composable
    private fun XposedStatusCard(
        xposed: XposedStatus,
        spec: ModuleApiSpec,
        manager: String?,
        onRefresh: () -> Unit,
    ) {
        val colors = MaterialTheme.colorScheme
        val level = xposed.level()
        val tone = level.tone(colors)
        val framework = listOf(xposed.frameworkName, xposed.frameworkVersion)
            .filter { it.isNotBlank() }
            .joinToString(" ")
            .ifBlank { "Xposed 框架" }
        val title = when (level) {
            ActivationLevel.PENDING -> "正在检测模块状态"
            ActivationLevel.ACTIVE -> "模块已激活"
            ActivationLevel.NO_SCOPE -> "模块已激活（未勾选微信）"
            ActivationLevel.INACTIVE -> "模块未激活"
        }
        val summary = when (level) {
            ActivationLevel.PENDING -> "正在向 LSPosed 查询"
            ActivationLevel.ACTIVE ->
                if (xposed.hasScope) "$framework 已连接 · 作用域已就绪" else "$framework 已连接"
            ActivationLevel.NO_SCOPE -> "$framework 已连接 · 请在管理器中勾选微信"
            ActivationLevel.INACTIVE -> "请在 LSPosed 管理器中启用模块并勾选微信"
        }
        MindLinkCard(modifier = Modifier.fillMaxWidth()) {
            MindLinkListRow(
                title = title,
                summary = summary,
                leading = {
                    TonalIconTile(icon = level.icon, containerColor = tone.first, contentColor = tone.second)
                },
                trailing = {
                    IconButton(onClick = onRefresh, modifier = Modifier.size(36.dp)) {
                        Icon(
                            FontAwesomeIcons.RotateRight,
                            contentDescription = "重新检测",
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                },
            )
            RowDivider()
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                InfoRow(
                    "框架版本",
                    when {
                        xposed.active -> frameworkLabel(xposed)
                        manager != null -> "未连接（检测到管理器${manager.takeIf { it.isNotBlank() }?.let { " v$it" }.orEmpty()}）"
                        else -> "未检测到活跃框架"
                    },
                )
                InfoRow(
                    "LSPosed API",
                    if (xposed.active && xposed.apiVersion > 0) "libxposed API ${xposed.apiVersion}" else "未获取",
                )
                InfoRow("模块声明 API", declaredApi(spec))
                if (xposed.active) {
                    capabilities(xposed)?.let { InfoRow("框架能力", it) }
                    if (xposed.hasScope) InfoRow("生效作用域", scopeText(xposed))
                }
            }
        }
    }

    @Composable
    private fun InfoRow(label: String, value: String) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(96.dp),
            )
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
    }

    @Composable
    private fun RowDivider() {
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }

    @Composable
    private fun TonalIconTile(icon: ImageVector, containerColor: Color, contentColor: Color) {
        Surface(
            color = containerColor,
            contentColor = contentColor,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }

    // ---------------------------------------------------------------- 文档阅读器

    private sealed interface DocBlock {
        data class SubHeading(val text: String) : DocBlock
        data class Quote(val text: String) : DocBlock
        data class Paragraph(val text: String) : DocBlock
        data class Bullet(val marker: String, val text: String) : DocBlock
        data class TableRow(val columns: List<String>) : DocBlock
    }

    private class DocSection(val title: String?, val blocks: List<DocBlock>)

    @Composable
    private fun DocumentReader(activity: Activity, file: String, listState: LazyListState, top: Dp) {
        val text = remember(file) {
            runCatching { activity.assets.open("mindlink/$file").bufferedReader().use { it.readText() } }
                .getOrElse { "文档不可用" }
        }
        val padding = MindLinkColors.CONTENT_PADDING_DP.dp
        if (file == "LICENSE.txt") {
            val paragraphs = remember(text) { text.replace("\r\n", "\n").split("\n\n").filter { it.isNotBlank() } }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = padding, top = top + 8.dp, end = padding, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "license") {
                    MindLinkCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            paragraphs.forEach { para ->
                                Text(
                                    para.trim(),
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
            return
        }

        val sections = remember(text) { parseMarkdownSections(text) }
        val colors = MaterialTheme.colorScheme
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = padding, top = top + 8.dp, end = padding, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(sections) { section ->
                Column(Modifier.fillMaxWidth()) {
                    if (section.title != null) {
                        MindLinkSectionHeader(section.title)
                    }
                    MindLinkCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            section.blocks.forEach { block ->
                                DocBlockView(block, colors.surfaceContainerHighest, colors.onSurface)
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun DocBlockView(block: DocBlock, codeBg: Color, codeFg: Color) {
        val colors = MaterialTheme.colorScheme
        when (block) {
            is DocBlock.SubHeading -> {
                Text(
                    buildInlineMarkdown(block.text, codeBg, codeFg),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            is DocBlock.Quote -> {
                Surface(
                    color = colors.surfaceContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        buildInlineMarkdown(block.text, codeBg, codeFg),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            is DocBlock.Paragraph -> {
                Text(
                    buildInlineMarkdown(block.text, codeBg, codeFg),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurface,
                )
            }
            is DocBlock.Bullet -> {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        block.marker,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.primary,
                    )
                    Text(
                        buildInlineMarkdown(block.text, codeBg, codeFg),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            is DocBlock.TableRow -> {
                Surface(
                    color = colors.surfaceContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        block.columns.forEachIndexed { index, col ->
                            Text(
                                buildInlineMarkdown(col, codeBg, codeFg),
                                style = if (index == 0) MaterialTheme.typography.labelLarge
                                else MaterialTheme.typography.bodySmall,
                                fontWeight = if (index == 0) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (index == 0) colors.onSurface else colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    private fun parseMarkdownSections(raw: String): List<DocSection> {
        val lines = raw.replace("\r\n", "\n").lines()
        val sections = mutableListOf<DocSection>()
        var currentTitle: String? = null
        var currentBlocks = mutableListOf<DocBlock>()

        fun flushSection() {
            if (currentTitle != null || currentBlocks.isNotEmpty()) {
                sections += DocSection(currentTitle, currentBlocks)
                currentBlocks = mutableListOf()
            }
        }

        fun isBlockStart(line: String): Boolean =
            line.isEmpty() || line.startsWith("#") || line.startsWith("- ") ||
                line.startsWith("* ") || line.startsWith("> ") ||
                (line.startsWith("|") && line.endsWith("|")) ||
                orderedPrefixLength(line) > 0

        var i = 0
        fun consumeContinuation(first: String): String {
            val buf = StringBuilder(first)
            i++
            while (i < lines.size) {
                val nextTrim = lines[i].trim()
                if (isBlockStart(nextTrim)) break
                buf.append(' ').append(nextTrim)
                i++
            }
            return buf.toString()
        }

        while (i < lines.size) {
            val trimmed = lines[i].trim()
            if (trimmed.isEmpty()) {
                i++
                continue
            }
            when {
                trimmed.startsWith("## ") -> {
                    flushSection()
                    currentTitle = trimmed.removePrefix("## ").trim()
                    i++
                }
                trimmed.startsWith("# ") -> {
                    flushSection()
                    currentTitle = trimmed.removePrefix("# ").trim()
                    i++
                }
                trimmed.startsWith("### ") -> {
                    currentBlocks += DocBlock.SubHeading(trimmed.removePrefix("### ").trim())
                    i++
                }
                trimmed.startsWith("> ") -> {
                    val buf = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith("> ")) {
                        buf += lines[i].trim().removePrefix("> ").trim()
                        i++
                    }
                    currentBlocks += DocBlock.Quote(buf.joinToString("\n"))
                }
                trimmed.startsWith("|") && trimmed.endsWith("|") -> {
                    val tableLines = mutableListOf<String>()
                    while (i < lines.size) {
                        val t = lines[i].trim()
                        if (t.startsWith("|") && t.endsWith("|")) {
                            tableLines += t
                            i++
                        } else {
                            break
                        }
                    }
                    val hasHeaderSep = tableLines.size >= 2 && isMarkdownTableSeparator(tableLines[1])
                    val startRow = if (hasHeaderSep) 2 else 0
                    for (r in startRow until tableLines.size) {
                        if (isMarkdownTableSeparator(tableLines[r])) continue
                        val cols = tableLines[r].trim('|').split('|').map { it.trim() }.filter { it.isNotEmpty() }
                        if (cols.isNotEmpty()) currentBlocks += DocBlock.TableRow(cols)
                    }
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    currentBlocks += DocBlock.Bullet("•", consumeContinuation(trimmed.substring(2).trim()))
                }
                orderedPrefixLength(trimmed) > 0 -> {
                    val prefixLen = orderedPrefixLength(trimmed)
                    val marker = trimmed.substring(0, prefixLen).trim()
                    currentBlocks += DocBlock.Bullet(marker, consumeContinuation(trimmed.substring(prefixLen).trim()))
                }
                else -> {
                    currentBlocks += DocBlock.Paragraph(consumeContinuation(trimmed))
                }
            }
        }
        flushSection()
        return sections
    }

    private fun isMarkdownTableSeparator(line: String): Boolean =
        line.all { c -> c == '|' || c == '-' || c == ':' || c.isWhitespace() } && line.contains('-')

    private fun orderedPrefixLength(line: String): Int {
        var idx = 0
        while (idx < line.length && line[idx].isDigit()) idx++
        if (idx > 0 && idx + 1 < line.length && line[idx] == '.' && line[idx + 1] == ' ') {
            return idx + 2
        }
        return 0
    }

    private fun buildInlineMarkdown(input: String, codeBg: Color, codeFg: Color): AnnotatedString = buildAnnotatedString {
        var i = 0
        while (i < input.length) {
            when {
                input.startsWith("**", i) -> {
                    val end = input.indexOf("**", i + 2)
                    if (end > i + 2) {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                            append(input.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append("**")
                        i += 2
                    }
                }
                input[i] == '`' -> {
                    val end = input.indexOf('`', i + 1)
                    if (end > i + 1) {
                        withStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = codeBg,
                                color = codeFg,
                            ),
                        ) {
                            append(input.substring(i + 1, end))
                        }
                        i = end + 1
                    } else {
                        append('`')
                        i++
                    }
                }
                input[i] == '[' -> {
                    val closeBracket = input.indexOf(']', i + 1)
                    if (closeBracket > i + 1 && closeBracket + 1 < input.length && input[closeBracket + 1] == '(') {
                        val closeParen = input.indexOf(')', closeBracket + 2)
                        if (closeParen > closeBracket + 2) {
                            withStyle(SpanStyle(fontWeight = FontWeight.Medium)) {
                                append(input.substring(i + 1, closeBracket))
                            }
                            i = closeParen + 1
                            continue
                        }
                    }
                    append('[')
                    i++
                }
                else -> {
                    append(input[i])
                    i++
                }
            }
        }
    }

    // ---------------------------------------------------------------- 工具方法

    private fun packageVersion(pm: PackageManager, name: String): String? = try {
        pm.getPackageInfo(name, 0).versionName ?: ""
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    // ---------------------------------------------------------------- 激活状态

    /** `minApiVersion` / `targetApiVersion` / `staticScope` declared in this APK's META-INF/xposed/module.prop. */
    private class ModuleApiSpec(val minApi: String?, val targetApi: String?, val staticScope: Boolean?)

    /** Snapshot answered by this app's own XposedProvider; `loaded` is false until the first query returns. */
    private class XposedStatus(
        val loaded: Boolean,
        val active: Boolean,
        val apiVersion: Int,
        val frameworkName: String,
        val frameworkVersion: String,
        val frameworkVersionCode: Long,
        val hasProperties: Boolean,
        val frameworkProperties: Long,
        val frameworkPrivilege: Int,
        val hasScope: Boolean,
        val scopeCount: Int,
        val wechatInScope: Boolean,
    ) {
        companion object {
            val PENDING = XposedStatus(false, false, -1, "", "", -1L, false, 0L, -1, false, 0, false)
            val INACTIVE = XposedStatus(true, false, -1, "", "", -1L, false, 0L, -1, false, 0, false)
        }
    }

    private enum class ActivationLevel(val badge: String, val icon: ImageVector) {
        PENDING("检测中", FontAwesomeIcons.RotateRight),
        ACTIVE("已激活", FontAwesomeIcons.CircleCheck),
        NO_SCOPE("未勾选微信", FontAwesomeIcons.TriangleExclamation),
        INACTIVE("未激活", FontAwesomeIcons.TriangleExclamation),
        ;

        fun tone(colors: androidx.compose.material3.ColorScheme): Pair<Color, Color> = when (this) {
            PENDING -> colors.secondaryContainer to colors.onSecondaryContainer
            ACTIVE -> colors.primaryContainer to colors.onPrimaryContainer
            NO_SCOPE -> colors.tertiaryContainer to colors.onTertiaryContainer
            INACTIVE -> colors.errorContainer to colors.onErrorContainer
        }
    }

    private fun XposedStatus.level(): ActivationLevel = when {
        !loaded -> ActivationLevel.PENDING
        !active -> ActivationLevel.INACTIVE
        hasScope && !wechatInScope -> ActivationLevel.NO_SCOPE
        else -> ActivationLevel.ACTIVE
    }

    private fun readModuleApiSpec(activity: Activity): ModuleApiSpec {
        val none = ModuleApiSpec(null, null, null)
        return runCatching {
            java.util.zip.ZipFile(activity.applicationInfo.sourceDir).use { zip ->
                val entry = zip.getEntry(XPOSED_PROP) ?: return@use none
                val props = java.util.Properties()
                zip.getInputStream(entry).use { props.load(it) }
                fun value(key: String) = props.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
                ModuleApiSpec(value("minApiVersion"), value("targetApiVersion"), value("staticScope")?.toBooleanStrictOrNull())
            }
        }.getOrDefault(none)
    }

    /** Blocking provider call; run off the main thread. Any failure reads as "not activated". */
    private fun queryXposedStatus(activity: Activity): XposedStatus = runCatching {
        val bundle = activity.contentResolver.call(Uri.parse("content://$XPOSED_AUTHORITY"), "GetStatus", null, null)
            ?: return@runCatching XposedStatus.INACTIVE
        if (!bundle.getBoolean("active", false)) return@runCatching XposedStatus.INACTIVE
        val scope = bundle.getStringArrayList("scope")
        XposedStatus(
            loaded = true,
            active = true,
            apiVersion = bundle.getInt("apiVersion", -1),
            frameworkName = bundle.getString("frameworkName").orEmpty(),
            frameworkVersion = bundle.getString("frameworkVersion").orEmpty(),
            frameworkVersionCode = bundle.getLong("frameworkVersionCode", -1L),
            hasProperties = bundle.getBoolean("hasFrameworkProperties", false),
            frameworkProperties = bundle.getLong("frameworkProperties", 0L),
            frameworkPrivilege = bundle.getInt("frameworkPrivilege", -1),
            hasScope = bundle.getBoolean("hasScope", false) && scope != null,
            scopeCount = scope?.size ?: 0,
            wechatInScope = scope?.contains(WECHAT) == true,
        )
    }.getOrDefault(XposedStatus.INACTIVE)

    private fun frameworkLabel(x: XposedStatus): String {
        val base = listOf(x.frameworkName, x.frameworkVersion).filter { it.isNotBlank() }.joinToString(" ")
        val label = base.ifBlank { "Xposed 框架" }
        return if (x.frameworkVersionCode > 0) "$label (${x.frameworkVersionCode})" else label
    }

    private fun declaredApi(spec: ModuleApiSpec): String {
        val min = spec.minApi
        val target = spec.targetApi
        val range = when {
            min != null && target != null && min != target -> "API $min – $target"
            min != null || target != null -> "API ${target ?: min}"
            else -> "未声明"
        }
        return if (spec.staticScope == true) "$range（静态作用域）" else range
    }

    private fun capabilities(x: XposedStatus): String? = when {
        x.hasProperties -> buildList {
            if ((x.frameworkProperties and 1L) != 0L) add("系统 Hook")
            if ((x.frameworkProperties and 2L) != 0L) add("远程配置")
            if ((x.frameworkProperties and 4L) != 0L) add("API 保护")
        }.ifEmpty { listOf("基础能力") }.joinToString(" · ")
        x.frameworkPrivilege >= 0 -> when (x.frameworkPrivilege) {
            0 -> "Root"
            1 -> "容器"
            2 -> "应用"
            3 -> "内嵌"
            else -> "未知（${x.frameworkPrivilege}）"
        }
        else -> null
    }

    private fun scopeText(x: XposedStatus): String = when {
        x.wechatInScope && x.scopeCount > 1 -> "已包含微信（共 ${x.scopeCount} 个应用）"
        x.wechatInScope -> "已包含微信"
        else -> "未包含微信（共 ${x.scopeCount} 个应用）"
    }

    private fun openWechat(activity: Activity): String? = runCatching {
        val intent = checkNotNull(activity.packageManager.getLaunchIntentForPackage(WECHAT))
        activity.startActivity(intent)
        null
    }.getOrElse { "无法打开微信" }

    private fun openAppSettings(activity: Activity, packageName: String): Boolean = runCatching {
        activity.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
        )
        true
    }.getOrDefault(false)

    /**
     * This app is not WeChat, so it cannot end WeChat's process without privilege; an LSPosed
     * device has root. Force-stop through {@code su}, then launch WeChat again from here so the
     * hooks register on a cold start. Runs off the main thread: the root manager may hold
     * {@code su} open for its grant dialog. {@code done} gets null on success or a message.
     */
    private fun restartWechat(activity: Activity, done: (String?) -> Unit) {
        val component = activity.packageManager.getLaunchIntentForPackage(WECHAT)
            ?.component
            ?.flattenToShortString()
            ?.takeIf { name ->
                name.isNotEmpty() && name.all { c ->
                    c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '.' || c == '_' || c == '/' || c == '$'
                }
            }
            ?: "$WECHAT/.ui.LauncherUI"
        Thread({
            var needFallbackLaunch = false
            val failure: String? = try {
                val script = "am force-stop $WECHAT; rc=${'$'}?; if [ ${'$'}rc -ne 0 ]; then exit ${'$'}rc; fi; " +
                    "sleep 0.3; am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER " +
                    "-n '$component' -f 0x10208000 >/dev/null 2>&1 || exit 42"
                val process = ProcessBuilder("su", "-c", script).redirectErrorStream(true).start()
                process.outputStream.close()
                if (!process.waitFor(30, TimeUnit.SECONDS)) {
                    process.destroy(); "root 授权超时，未结束微信"
                } else {
                    val code = process.exitValue()
                    when (code) {
                        0 -> null
                        42 -> {
                            needFallbackLaunch = true
                            null
                        }
                        else -> "root 授权被拒绝或失败（退出码 $code），未结束微信"
                    }
                }
            } catch (_: java.io.IOException) {
                "未找到 su，设备没有 root，无法从这里结束微信"
            } catch (error: Throwable) {
                "结束微信失败：${error.javaClass.simpleName}"
            }
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                if (failure != null) {
                    done(failure)
                } else if (!needFallbackLaunch) {
                    done(null)
                } else {
                    done(runCatching {
                        val intent = activity.packageManager.getLaunchIntentForPackage(WECHAT)
                            ?: Intent(Intent.ACTION_MAIN)
                                .addCategory(Intent.CATEGORY_LAUNCHER)
                                .setClassName(WECHAT, "$WECHAT.ui.LauncherUI")
                        intent.addFlags(
                            Intent.FLAG_ACTIVITY_NEW_TASK or
                                Intent.FLAG_ACTIVITY_CLEAR_TASK or
                                Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
                        )
                        activity.startActivity(intent)
                        null
                    }.getOrElse { "微信已结束，但无法自动打开，请手动打开" })
                }
            }
        }, "mindlink-restart-wechat").start()
    }

    private fun mainThread() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "Desktop UI requires the main thread" }
    }
}
