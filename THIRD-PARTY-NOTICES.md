> 本文件按 GPL-3.0 第 5 条与各第三方许可的署名要求，列出 WeLiquid 使用或改编的第三方作品。
> 「使用范围」一项如实说明该作品在本项目中的具体位置，便于审计与追溯。

## 一、上游项目（GPL-3.0）

本项目最初基于 [Wex](https://github.com/Ql1121/Wex) 的反编译修改工程演化而来，后已全面重构为纯源码 Android Gradle 多模块工程，并移植、改编了
[WeKit](https://github.com/Ujhhgtg/WeKit) 的部分功能实现。两者均为 GPL-3.0 项目，
本项目同样以 GPL-3.0 发布，完整许可文本见 [LICENSE](LICENSE)。

### 1. Wex

- 项目：https://github.com/Ql1121/Wex
- 作者：Ql1121
- 许可：GNU General Public License v3.0
- 使用范围：本项目历史基础工程的原始来源。以下核心模块的设计与演进源自 Wex（现已重构为 `app/src/main/java/dev/weliquid/` 下的纯 Java 源码，历史卡片页已统一迁入 Material 3 设置与侧栏）：
  `TopBarFeature`、`TopBarScanFeature`、`TabBackgroundFeature`、`ImagePicker`、
  `WexStore`、`HookEntry`、`SettingsPanelHelper`、`DexKitNativeLoader` 及 `MainActivity`。

### 2. WeKit

- 项目：https://github.com/Ujhhgtg/WeKit
- 作者：Ujhhgtg（WeKit Fork 维护者）及其上游贡献者
  （WeKit 自身声明其上游为 https://github.com/cwuom/WeKit）
- 许可：GNU General Public License v3.0
- 使用范围：以下功能为参照 WeKit 的实现思路改写为 Java 并适配本项目（位于 `app/src/main/java/dev/weliquid/feature/`）：

  | 本项目文件 | WeKit 参考实现 | 说明 |
  |---|---|---|
  | `ChatToolbarFeature`、`ChatToolbarViews`、`ChatToolbarLifecycle` | `features/items/chat/ChatToolbar.kt` | 工具名表、系统拍摄、面板尺寸喂入算法、工具排序与逐项启用 |
  | `BubbleApply`、`BubbleFeature`、`BubbleSettings` | `features/items/beautify/CustomMessageBubbles.kt` | 九宫格图片与消息气泡挂载思路 |
  | `ConversationGroupingFeature`、`ConversationGroupTabsHost`、`ConversationAdapterSnapshotReader` | `features/items/chat/ConversationGrouping.kt`、`ConversationGroupTabsHost.kt` | 可编辑用户分组、标签栏与会话列表位置映射 |
  | `MarkAllReadFeature`、`QuickActionCard`、`PlusMenuExtra` | `features/items/home_screen_menu/MarkAllAsRead.kt` | 「+」菜单注入入口与批量已读流程 |
  | `TabBgDrawHook`、`GlobalWallpaper`、`TabBackgroundFeature`、`HomeWallpaperFeature` | `features/items/beautify/ApplyGlobalBackground.kt` | DecorView 全屏 `ImageView` 蒙层、`bringToFront` + `elevation`、扫一扫/拍摄/图片查看页排除 |
  | `HomeSidePanelFeature`、`HomeSidePanelData`、`HomeSidePanelLayout` | `features/items/beautify/home_screen_panel/HomeSidePanel*.kt` | 侧滑抽屉入口、按需构建卡片、布局持久化与编辑边界 |
  | `NavigationBarFeature`、`NavigationBarViews`、`ViewBackdropSampler`、`LiquidGlassMotion` | `features/items/beautify/ReplaceNavigationBar.kt`、`ui/content/FloatingBottomBar.kt`、`ui/content/ViewBackdrop.kt` | 四个原生页面及点击语义、真实宿主内容采样、滚动显隐、弹性选中胶囊与底栏布局 |
  | `FloatingChatHeaderFeature`、`FloatingHeaderStyle` | `features/items/chat/FloatingChatHeader.kt` | 聊天顶栏悬浮胶囊、透明档位与头像/昵称同步 |
  | `FloatingChatFooterFeature`、`ChatFooterOverlay`、`FloatingChatCustomFooter` | `features/items/chat/FloatingChatFooter.kt`、`DisableChatBackgroundDimming.kt` | 悬浮输入栏卡片、输入栏背景清理与持续透明守卫 |
  | `AvatarCornerFeature`、`PlusMenuCard`、`DiscoverPageCards` | 对应 WeKit 视觉增强实现思路 | 头像圆角、加号弹窗卡片化及发现页/我/设置分组卡片美化 |

  以上 Java 文件为参照设计并改写适配的实现，功能设计与部分配置键名沿用 WeKit，特此声明。

- **直接复制并修改的侧栏 Compose 源码（2026-11-14）**：
  `app/src/main/java/dev/weliquid/sidepanel/vendor/wekit/` 中的
  `HomeSidePanelHome.kt`（Home LazyColumn、58dp 资料头、32dp 顶栏资料）、
  `HomeSidePanelContent.kt`（右侧 28dp 圆角 Surface）、`HomeSidePanelCardFrame.kt`、
  `HomeSidePanelDataCards.kt`（日期/农历、天气、钱包、一言）、`HomeSidePanelActionCards.kt`、
  `HomeSidePanelImageCard.kt`、`HomeSidePanelLunarDate.kt` 与对应 card/content/weather/wallet/hitokoto
  数据模型直接源自本地 WeKit 同名源码，不是重新仿制的标题/文本行。
  改动限于包名和资源前缀、平台 `Bitmap` 图片输入、Java 快照/`Runnable` callbacks、
  宿主编辑器边界以及移除不移植的完整 drag/editor/hook/network/service 外壳；
  原卡片布局尺寸、字体、图标、loading/error/cached 展示与原默认绿色主题保留。
  不复制 `HomeSidePanel.kt` 的宿主 hook/抽屉动画，不新增天气/支付服务。
- WeKit 图片卡使用的 `ExpressiveOptionDropdown` 同样直接复制并修改，来源
  `ui/content/m3/DropDownMenuWidget.kt`，保留其原有
  `Copyright (C) 2023-2026 iamr0s, InstallerX Revived contributors` 与 `GPL-3.0-only` 声明。
- 侧栏资源只复制所用的 WeKit strings/arrays（含简体中文），位于
  `app/src/main/res/values/` 与 `app/src/main/res/values-zh-rCN/wekit_sidepanel.xml`，遵循项目 GPL-3.0；
  使用 `wekit_sp_` 前缀，不搬运品牌 logo、作者头像、banner、用户图片或天气城市数据库 assets。
- 每个复制源文件的 SHA-256、修改后 SHA-256、资源逐项来源与 unified diff 见
  `app/thirdparty/sourceprovenance/wekit-sidepanel.json` 与相邻 `.patch`，构建时由 `:app:verifyVendoredSources` 校验。完整 GPL 许可见本项目 `LICENSE`。

## 二、桌面与渐进模糊设计参考

- HyperChanger（https://github.com/ColdP/HyperChanger，Copyright 2026 btm_m，Apache-2.0）：
  `app/src/main/java/dev/weliquid/compose/` 的 Kotlin 设置与桌面关于页沿用其分组与页面结构；
  `LiquidTopScaffold.kt` 的渐进顶栏模糊与微信内顶栏使用的 `ProgressiveTopBlur.java`
  （渐进 Backdrop 模糊，`ProgressiveBlurLayer`）由其实现移植、适配。保留来源与许可，
  不复制其 logo、字标、作者头像或 MIUI 私有混色接口。
  上游 NOTICE 保留的历史署名为「HyperChanger，Copyright 2026 btm_m」；
  上游曾以 MIT 分发，当前使用版本按 Apache-2.0 分发。此处保留其历史许可说明。
  本项目桌面不使用该 NOTICE 另列的 HyperMusicCover 锁屏实现。
- 桌面入口、微信内设置与侧栏共用 `:app` 模块内的 Material3（Theme、Surface、
  TopAppBar、Card、ListItem、IconButton/Text）与 Compose LazyColumn 运行时；
  页面图标由本地 `LucideIcons.kt` 的 `ImageVector` 提供，不引入整套图标包。

## 三、第三方库

### Material Symbols Rounded

- 项目：https://github.com/google/material-design-icons
- 作者：Google LLC；许可：Apache-2.0，完整文本随 APK 分发于 `assets/weliquid/APACHE-2.0.txt`。
- 使用范围：聊天工具栏的 14 个实心图标（`FILL=1`、`wght=400`、24px），来源于 `symbols/web/<name>/materialsymbolsrounded/<name>_fill1_24px.svg`。
- `ChatToolbarIcons.java` 保留 SVG 路径，以 Android Canvas 填充绘制；路径映射的源名称见代码注释。图标仅适配尺寸与主题颜色。

### 3. Lucide

- 项目：https://lucide.dev （https://github.com/lucide-icons/lucide）
- 许可：ISC License；其中源自 Feather 的图标另附 MIT 许可（Copyright (c) 2013-present Cole Bemis），
  两段许可原文均随 APK 分发于 `assets/weliquid/licenses/LUCIDE-ISC.txt`
- Copyright (c) 2026 Lucide Icons and Contributors
- 版本：lucide-static 1.77.0 的 `icon-nodes.json`
- 使用范围：全模块唯一的线性矢量图标来源。由 `scripts/import_lucide_icons.py`
  把 SVG 元素（path/circle/rect/line/polyline 等，含弧线）统一转换为绝对坐标的 M/L/C/Z，生成：
  - `app/src/main/java/dev/weliquid/feature/LucideIcons.java`：View 侧图标键（「+」菜单、顶栏、侧栏），运行期用 `Path` + `Canvas.drawPath` 描边渲染。
  - `app/src/main/java/dev/weliquid/feature/NavigationIcons.java`：首页底栏 4 个页签（house、book-user、compass、user）。
  - `app/src/main/java/dev/weliquid/ui/LucideIcons.kt`：桌面入口、致谢页、微信内设置与侧滑面板 Compose 界面的 `ImageVector`。
  生成时逐图与原 SVG 光栅化比对，像素一致（仅抗锯齿边缘差异）。
- 完整许可文本：https://github.com/lucide-icons/lucide/blob/main/LICENSE

### 4. Backdrop (AndroidLiquidGlass) 设计参考

- 项目：https://github.com/Kyant0/AndroidLiquidGlass
- 作者：Kyant (Kyant0)
- 许可：Apache License 2.0
- 使用范围：本项目历史反编译基底曾分发其组件，现已移除反编译库并将液态玻璃采样与渲染边界整合为纯 Java 实现（见 `ViewBackdropSampler.java`、`LiquidGlassLayer.java`）。
- 完整许可文本：https://www.apache.org/licenses/LICENSE-2.0.txt

### 5. compose-miuix-ui / miuix-blur

- 项目：https://github.com/compose-miuix-ui/miuix
- 许可：Apache License 2.0
- 使用范围：`LiquidGlassShaders.java` 中的颜色控制与双光源 Bloom 高光 AGSL，来源版本为 WeKit 使用的 `miuix-blur-android 0.9.4-rc01`；`LiquidGlassDecoration.java` 按相同参数使用这些公式。
- 完整许可文本：https://www.apache.org/licenses/LICENSE-2.0.txt

### 6. AndroidLiquidGlass / InstallerX-Revived 液态玻璃组件

- 项目：https://github.com/Kyant0/AndroidLiquidGlass 、https://github.com/InstallerX-Revived/InstallerX-Revived
- 许可：Apache License 2.0
- 使用范围：`LiquidGlassShaders.java` 的圆角矩形折射与七点色散 AGSL、`LiquidGlassDecoration.java` 的交互高光和内阴影。源码经 WeKit `ui/content/liquid/` 搬入，生成脚本记录每段着色器 SHA-256。
- 完整许可文本：https://www.apache.org/licenses/LICENSE-2.0.txt

### 7. 图标来源变更记录

- Tabler Icons（MIT）、Google Material Symbols（Apache-2.0）及其 Compose 包装 composeicons 2.2.1（MIT）
  此前分别用于 View 侧、首页底栏与侧栏，于 2026-11-22 替换为 Lucide，并移除了对应 JAR。
- 当前聊天快捷工具栏使用 Material Symbols Rounded 的 SVG 填充路径，使用范围与 Apache-2.0 许可见本节开头的独立条目。

### 8. DexKit

- 项目：https://github.com/LuckyPray/DexKit
- 许可：Apache License 2.0
- 使用范围：通过 Gradle 依赖 `org.luckypray:dexkit:2.0.7` 集成其 Java API 与 `libdexkit.so`，由 `DexKitNativeLoader` 按需加载原生库，供 `HostTargetResolver` 动态定位宿主类。
- 完整许可文本：https://www.apache.org/licenses/LICENSE-2.0.txt

### 9. AndroidX / Jetpack Compose / Kotlin 标准库

- 项目：https://github.com/androidx/androidx、https://github.com/JetBrains/kotlin
- 许可：Apache License 2.0
- 使用范围：由 `:app` 模块 `app/build.gradle.kts` 声明并通过 Gradle 编译打包的官方依赖，包括 Jetpack Compose（1.13.0-alpha01）、Material 3（1.5.0-alpha28）、Activity Compose、AndroidX Core KTX、Lifecycle 与 Kotlin 运行时，不包含额外第三方图片加载或网络/支付客户端。
- 完整许可文本：https://www.apache.org/licenses/LICENSE-2.0.txt

### 10. libxposed API

- 项目：https://github.com/libxposed/api （兼容框架：https://github.com/LSPosed/LSPosed ）
- 许可：Apache License 2.0
- 使用范围：由本地 `:libxposed-api` 编译期模块与 `app/src/main/java/dev/weliquid/xposed/` 兼容层提供 libxposed API 101 模块入口、Hook 桥接与桌面激活状态查询服务（编译期接口本身不打入最终 `classes.dex`）。
- 完整许可文本：https://www.apache.org/licenses/LICENSE-2.0.txt

## 四、免责与合规说明

- 本项目不含任何来自微信（腾讯）的源代码；所有针对宿主的行为均通过 Xposed hook 在运行时完成。
- 本项目不包含上述第三方项目的商标。Lucide 的矢量路径按其 ISC 许可随源码分发。
- 若您是上述作品的权利人，认为本项目的署名方式不准确，请通过
  https://github.com/yixing233/WeLiquid/issues 联系，我们会在核实后更正。
