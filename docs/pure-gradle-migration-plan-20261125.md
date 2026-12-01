# WeLiquid（MindLink）彻底去反编译化、纯源码 Gradle 工程改造方案

> **文档状态**：架构方案与实施蓝图（暂不改动代码与现有工作区，作为后续正式改造的完整指导基准）  
> **基准检查点**：Git commit `e0f07b9`（`chore: checkpoint working tree before pure-source Gradle migration`）  
> **目标模块**：WeLiquid（`applicationId = "dev.mindlink"`），面向微信（`com.tencent.mm`）的 LSPosed 模块

---

## 一、背景与现状诊断

### 1.1 历史混合构建链路的痛点

当前仓库（`e0f07b9` 基线）采用的是**“反编译宿主底包 + 部分源码增量合并”**的混合工程形态：

1. **反编译产物占据工程主干**：根目录堆叠了 `apktool.yml`、`smali/`、`java_stub/`、`kotlin/`、`lib/`、`unknown/`，以及根目录下的 `res/`、`assets/`、`AndroidManifest.xml`。
2. **割裂的多段式构建（`scripts/merge.py`）**：
   - Compose UI 与侧栏功能拆分在 `ui-compose/app` 与 `ui-compose/sidepanel` 两个独立子工程；
   - 宿主逻辑、桥接层和部分特性分散在 `java_src/`、`xposed_compat/`、`shared-ui/` 与 `smali/` 中；
   - `scripts/merge.py` 需要通过 `javac`、`d8`、`apktool` 将增量代码、Compose 编译生成的 `assets/*-compose-payload/*.bin` 载荷、以及 `smali/` 反编译壳重新拼接回 APK。
3. **脆弱的运行时加载与资源 ID 绑定**：
   - 运行时不得不依赖 `ComposePayloadLoader` 和 `InMemoryDexClassLoader` 动态加载 `assets/*-compose-payload/*.bin`；
   - 为保证反编译 `smali/` 中的硬编码资源引用不失效，根目录 `res/values/public.xml` 强制锁定了 371 个资源 ID，维护成本高、极易与 Android 资源编译链冲突，也无法直接使用现代 Android Gradle Plugin（AGP）的编译、混淆与增量构建能力。

### 1.2 为什么现在可以彻底“去反编译化”

经过对仓库代码与依赖的完整盘点，发现已经具备彻底迁移为标准纯源码 Gradle 工程的条件：

1. **核心业务逻辑已高度源码化**：
   - `java_src/` 中已有 **104 个活跃功能类**，外加 `xposed_compat/`、`shared-ui/`、`ui-compose/sidepanel/` 均为完整源码；
   - 真正留在 `smali/wex/` 中且仍在活跃调用链上的类仅 **16 个**，其余大多数 `smali/wex/` 类（如 `wex/ui/core/ui/*`、`Calendar*`、`Music*`、`FloatLyricFeature`、`HomeCardManager` 等）属于早年旧版 Wex 的失效/废弃代码。
2. **第三方依赖均可正规纳入 Gradle**：
   - Compose、Material 3、AndroidX 等依赖全部可通过 Gradle 版本管理解析；
   - Native 字节码探测库可直接通过 `implementation("org.luckypray:dexkit:2.0.7")` 正式引入（内置 `libdexkit.so` 会随 `:app` 正常打入 APK）；
   - `libxposed-api` 接口存根可独立为本地只读编译模块 `:libxposed-api` 并以 `compileOnly` 引入，无需 `java_stub/` 反编译残留。

---

## 二、核心改造目标与四项架构决策

本次改造围绕**“删净反编译遗产、合并为单 APK、对齐标准 Gradle 多模块结构、保持功能与签名零退化”**四个核心目标推进，确立以下四项关键架构决策：

### 2.1 单 APK 合并（决策 A1）

- **取消双层 payload 拆分**：废弃 `ui-compose/app` 与 `ui-compose/sidepanel` 的工程拆分，废弃 `InMemoryDexClassLoader`、`ComposePayloadLoader`、`assets/*-compose-payload/*.bin`、`scripts/merge.py`、`apktool.yml` 以及 `res/values/public.xml` 的 371-ID 锁定机制。
- **统一编译进 `:app`**：LSPosed 框架原生会为每个 Xposed 模块分配隔离的 `ClassLoader`，模块自身的所有 Kotlin Compose 代码、Java Hook 代码、第三方依赖（含 `dexkit`）全部由 `:app` 统一编译并打包为单一 APK。
- **保留微信进程内资源上下文注入（关键）**：即使代码合并为单 APK，运行在宿主微信进程内的 Compose UI 仍处于微信的 `Context` 环境中，因此 `SidePanelComposeBridge` 与 `SettingsComposeBridge` **必须保留** `activity.createPackageContext("dev.mindlink", Context.CONTEXT_IGNORE_SECURITY)` 作为 `moduleResources` 传入 Compose 侧。

### 2.2 标准多模块 Gradle 工程布局（决策 A2）

采用 **Gradle `9.6.1` + AGP `9.3.2` + Kotlin `2.3.21` + Compose 编译器插件 `2.3.21`** 的双模块工程：

- **`:libxposed-api`**：承载 `io.github.libxposed.api.*` 接口存根（仅用于编译期通过，使用 `compileOnly(project(":libxposed-api"))` 引入 `:app`，**绝对不允许打进最终 APK 的 DEX 中**）。
- **`:app`**：主模块，`namespace = "dev.mindlink.sidepanel"`、`applicationId = "dev.mindlink"`、`compileSdk = 37`、`minSdk = 33`、`targetSdk = 35`，源码与资源遵循标准布局 `app/src/main/{java,res,assets,resources/META-INF/xposed}` 及 `app/thirdparty/`。
- **全局 `init.d` 兼容策略**：由于本地构建环境存在全局初始化脚本 `C:\Users\Administrator\.gradle\init.d\tongpin-mirrors.gradle`（会向 `allprojects` 注入仓库），`settings.gradle.kts` **必须配置** `repositoriesMode.set(RepositoriesMode.PREFER_SETTINGS)`，避免触发 `FAIL_ON_PROJECT_REPOS` 构建阻断。

### 2.3 最小活跃迁移范围与不可违背约束（决策 A3）

- **只迁移活跃代码**：从 `smali/wex/` 中精准识别出 **16 个活跃类** 并以纯 Java 完整重写；同步清除已废弃的旧 Wex 特性与 **18 个失效 `java_src` 类**，避免将历史垃圾带入新工程。
- **强约束清单**：
  1. **构建系统**：面向 Windows 环境编写验证与构建主脚本（同时维护等价 `build.sh`）；
  2. **图标规范**：UI 图标严格保持 **FontAwesome** 体系，禁止在 Compose UI 中用 Lucide/Material 图标替换现有 FontAwesome 图标；
  3. **第三方溯源校验保护**：**严禁修改** `vendor/wekit/*.kt` 等受 SHA-256 校验保护的文件，保持 `:app:verifyVendoredSources` 任务原样通过；
  4. **模块入口元数据**：确保 `META-INF/xposed/*` 完整打包进入最终 APK。

### 2.4 安全基线与签名一致（决策 A4）

- **代码安全检查点**：所有改造建立在 Git 提交 `e0f07b9`（`chore: checkpoint working tree before pure-source Gradle migration`）之上，随时可回溯或逐块比对。
- **发布签名延续**：继续使用仓库既有密钥库 `build/mindlink.jks`（alias 与 password 均为 `mindlink`），产出的 Release APK 证书 SHA-256 指纹必须严格保持一致：
  ```text
  c7a67d45660e019746675f99c14156191550f08fc4398b5cef552c9808c9bbda
  ```

---

## 三、目录与文件去留总览

### 3.1 目标纯源码 Gradle 目录树

```text
mindlink/
├── settings.gradle.kts                 # PREFER_SETTINGS + include(":libxposed-api", ":app")
├── build.gradle.kts                    # 根工程：AGP 9.3.2 / Kotlin 2.3.21 / Compose 2.3.21 (apply false)
├── gradle.properties
├── gradlew / gradlew.bat
├── gradle/wrapper/                     # Gradle 9.6.1 Wrapper
├── libxposed-api/
│   ├── build.gradle.kts                # 自动定位最高版本的 platforms/android-*/android.jar
│   └── src/main/java/io/github/libxposed/api/*.java
├── app/
│   ├── build.gradle.kts                # namespace=dev.mindlink.sidepanel, applicationId=dev.mindlink
│   ├── proguard-rules.pro              # 保留 Xposed 入口、FeatureBootstrap、DexKit 等反射/入口符号
│   ├── thirdparty/                     # 从 ui-compose/sidepanel/thirdparty 迁入，供 verifyVendoredSources 校验
│   └── src/main/
│       ├── AndroidManifest.xml         # 标准模块清单
│       ├── java/                       # 合并后的统一 Java + Kotlin 源码
│       │   ├── dev/mindlink/...        # 原 shared-ui 与 ui-compose/sidepanel Compose/工具源码
│       │   ├── io/... / de/...         # xposed_compat 源码
│       │   └── wex/ui/core/...         # 104 个活跃 java_src 类 + 16 个纯 Java 重写类
│       ├── res/                        # mipmap-*、xml/*、raw/keep.xml、values*/wekit_sidepanel.xml、strings/styles
│       ├── assets/mindlink/            # mindlink 资源 + licenses/LUCIDE-ISC.txt（无 compose-payload *.bin）
│       └── resources/META-INF/xposed/  # 从 unknown/META-INF/xposed 迁入的 Xposed 模块元数据
├── build/mindlink.jks                  # 发布签名密钥库
├── docs/                               # 文档目录
└── scripts/                            # 重构后的 build.ps1 / build.sh / import_lucide_icons.py / tests/*
```

### 3.2 待删除的反编译与旧结构目录/文件（共 13 项）

确认迁移与校验无误后，彻底删除以下反编译目录、历史混合目录与根目录杂项：

1. `smali/`
2. `apktool.yml`
3. `java_stub/`
4. `kotlin/`
5. `lib/`
6. `unknown/`
7. 根目录 `res/`
8. 根目录 `assets/`
9. 根目录 `AndroidManifest.xml`
10. `java_src/`
11. `xposed_compat/`
12. `shared-ui/`
13. `ui-compose/`

### 3.3 明确排除的 18 个失效 `java_src` 类

以下类在现行架构中已被新的侧栏、顶栏、底栏或统一 Compose 方案替代，**不迁入 `app/src/main/java/`**：

| 序号 | 类名（`wex.ui.core.feature.*`） | 排除原因 |
|---|---|---|
| 1 | `BottomBarDrawSlider` | 旧版底栏绘制滑块，已废弃 |
| 2 | `BottomBarPagerBridge` | 旧版底栏 Pager 桥接，已废弃 |
| 3 | `ComposePayloadLoader` | 动态加载 `.bin` 载荷器，单 APK 合并后不再需要 |
| 4 | `FloatingTabBar` | 旧版悬浮 Tab 栏，已废弃 |
| 5 | `HomeSidebar` | 旧版 Java 首页侧栏实现（已被 `SidePanelUi` 等替代） |
| 6 | `HomeSidebarCards` | 旧版首页侧栏卡片 |
| 7 | `HomeSidebarSlot` | 旧版首页侧栏插槽 |
| 8 | `HomeSidebarState` | 旧版首页侧栏状态 |
| 9 | `LiquidSlider` | 旧版液态滑块 |
| 10 | `ModuleAboutBackdrop` | 旧版模块关于页背板 |
| 11 | `ModuleAboutPage` | 旧版模块关于页 |
| 12 | `ModuleDashboardPage` | 旧版模块仪表盘页 |
| 13 | `ModuleDashboardState` | 旧版模块仪表盘状态 |
| 14 | `ModulePageState` | 旧版模块页面状态 |
| 15 | `ModulePreferenceViews` | 旧版模块设置视图 |
| 16 | `MyPageBackground` | 旧版“我”页面背景 |
| 17 | `SidebarActions` | 旧版侧栏动作 |
| 18 | `TabBgAlphaPanel` | 旧版 Tab 背景透明度调节面板 |

> 注：除上述 18 个类外，`java_src/wex/ui/core/feature/` 中其余 **104 个活跃 Java 类** 全部迁入 `app/src/main/java/wex/ui/core/feature/`。

### 3.4 明确丢弃的旧 `smali/wex` 死代码类

以下旧版 Wex 模块在 `HookEntry` 中已不再调用或属于已移除特性，**不再翻译迁移**：

- `wex/ui/core/ui/*`（旧版独立 Compose 设置界面，已被 `DesktopUi` / `SettingsUi` 替代）
- `wex/ui/core/FeatureSettingsActivity`
- `wex/ui/core/feature/HomeCardManager`
- `wex/ui/core/feature/CalendarCardFeature`、`CalendarData`、`CalendarStyleHuangli`、`CalendarStyleMinimal`、`CalendarStyleProgress`、`CalendarStyleThreeDay`
- `wex/ui/core/feature/ImageCardFeature`
- `wex/ui/core/feature/MediaSessionFeature`、`MusicCardFeature$MusicItem`、`MusicPanels`、`FloatLyricFeature`
- `wex/ui/core/feature/LocationHelper`
- `wex/ui/core/feature/BottomBarComposeFeature`
- `wex/ui/core/feature/ChatTopBarTransparent`、`ChatFooterTransparent`、`ChatFooterBgGuard`
- `wex/ui/core/feature/FrostGlassSuppressor`、`MyPageProfileFeature`、`PlusCardFeature`
- `wex/ui/core/feature/TabBgAlphaAction`、`TabBgAlphaBtn`

### 3.5 待删除的旧构建脚本（8 个）与过时测试（9 个）

- **待删除旧构建/反编译脚本（8 个）**：
  - `scripts/merge.py`
  - `scripts/prepare_compose_resources.py`
  - `scripts/check_compose_resources.py`
  - `scripts/build_scoped_features.py`
  - `scripts/build_chat_candidate.py`
  - `scripts/build_effects_candidate.py`
  - `scripts/rebase_checked_candidate.py`
  - `scripts/recompress_checked_candidate.py`
- **待删除旧 `smali`/合并/候选包测试（9 个）**：
  - `scripts/tests/apk_checks.py`
  - `scripts/tests/complete_candidate_checks.py`
  - `scripts/tests/compose_merge_checks.py`
  - `scripts/tests/compose_resource_checks.py`
  - `scripts/tests/compose_union_checks.py`
  - `scripts/tests/effects_candidate_checks.py`
  - `scripts/tests/effects_tool_checks.py`
  - `scripts/tests/recompression_checks.py`
  - `scripts/tests/scoped_build_checks.py`

---

## 四、16 个活跃类（`smali/` -> 纯 Java）逐类迁移设计

在 `smali/wex/` 中筛选出真正承载模块启动、配置持久化、微信 Hook 路由与活跃 UI 特性的 **16 个核心类**，统一使用标准纯 Java 重写进 `app/src/main/java/`。

### 4.1 迁移总表（前 10 个已完成初稿，后 6 个待补齐）

| 序号 | 完整类名 | 职责说明 | 关键公开契约 / 设计要点 | 工作区初稿状态 |
|---|---|---|---|---|
| 1 | `wex.ui.core.WexCallback` | 通用回调接口 | 提供异步选图等回调契约（供 `ImagePicker`、`HomeSidePanelImagePicker`、`PickCallback` 使用） | **已写初稿**（未编译验证） |
| 2 | `wex.ui.core.MainActivity` | 模块桌面入口 Activity | 托管 `ComposePayloadBridge` 对接 `DesktopUi`，负责桌面端配置与关于页渲染 | **已写初稿**（未编译验证） |
| 3 | `wex.ui.core.WexStore` | 模块配置与日志存储 | `INSTANCE` 单例；`getBool`/`getString`/`getSettingChecked`（不可用时抛 `IllegalStateException("Settings storage unavailable")`）/`putBool`/`putString`/`appendLog`/`appendLogForce`/`logStatus`/`clearLog`/`readLogTail` | **已写初稿**（未编译验证） |
| 4 | `wex.ui.core.core.ViewFinder` | 宿主 View 查找工具 | 按类名/Tag/层次遍历查找目标控件 | **已写初稿**（未编译验证） |
| 5 | `wex.ui.core.xposed.SettingsPanelHelper` | 微信内设置弹窗辅助 | `INSTANCE.show(Activity act, Runnable onClose)` 委托 `SettingsShell.build(act, dialog)` 并处理窗口背景与系统栏外观 | **已写初稿**（未编译验证） |
| 6 | `wex.ui.core.feature.ImagePicker` | 媒体选图与微信重启助手 | `INSTANCE`：`init(LoadPackageParam)`、`pick(Activity, String, WexCallback)`、`hotRestartWechat(Activity)`、`toast`、`forceStopSelf(Context)`（处理 `onActivityResult` `0x7e01`） | **已写初稿**（未编译验证） |
| 7 | `wex.ui.core.feature.BubbleFeature` | 气泡特性入口 | 连接微信气泡样式逻辑与 `BubbleApply` | **已写初稿**（未编译验证） |
| 8 | `wex.ui.core.feature.ConversationFilterFeature` | 会话分组/过滤特性 | `INSTANCE`：`init(LoadPackageParam)`、`onHomeReady(Activity)`、`releaseList(ListView)` | **已写初稿**（未编译验证） |
| 9 | `wex.ui.core.feature.TabBgDrawHook` | 首页 Tab 背景绘制 Hook | 调用 `TabBackgroundFeature.INSTANCE.pageIndexOf(view)` 与 `bgDrawable(idx, view)` | **已写初稿**（未编译验证） |
| 10 | `wex.ui.core.feature.TopBarHomeHook` | 首页顶栏 Hook 代理 | 拦截标题文本与布局完成事件，调用 `TopBarFeature.onTitleText(param)` 与 `TopBarFeature.INSTANCE.applyTopBar(activity)` | **已写初稿**（未编译验证） |
| 11 | `wex.ui.core.xposed.HookEntry` | Xposed 模块主入口 | 宿主包加载、生命周期拦截、版本映射与特性调度（见 4.2） | **待编写** |
| 12 | `wex.ui.core.feature.TabBackgroundFeature` | 首页 Tab 背景控制器 | 容器扫描、页签索引识别与动态背景隐藏（见 4.2） | **待编写** |
| 13 | `wex.ui.core.feature.TopBarScanFeature` | 扫一扫/顶栏工具栏扩展 | 横向滚动工具条、内置工具项与卡片插入（见 4.2） | **待编写** |
| 14 | `wex.ui.core.feature.TopBarFeature` | 首页顶栏重构核心 | 西里尔 Tag、`LucideIcons` 渲染与顶栏定制（见 4.2） | **待编写** |
| 15 | `wex.ui.core.feature.AdaptProgressCard` | DexKit 适配进度弹窗 | 日志输出、复制日志与强制重启按钮（见 4.2） | **待编写** |
| 16 | `wex.ui.core.feature.DexKitAutoAdapt` | DexKit 自动适配引擎 | Native 库带版本戳解压加载、指纹比对与类搜索（见 4.2） | **待编写** |

### 4.2 剩余 6 个待编写类详细设计要点

1. **`wex.ui.core.xposed.HookEntry`**
   - 保留 `public static volatile String modulePath` 及 `public static String getModulePath()`，供内部特征和 `DexKitAutoAdapt` 提取模块 APK 路径（用于读取内置 `libdexkit.so`）。
   - `verifyModule()` 在去混淆/去加密校验后直接返回 `true`。
   - 核心 Hook 点（对应原 `smali` 及 `x4/x0`、`z4/*` 逻辑）：
     - `Application.attach`（初始化 `WexStore`、全局上下文与宿主版本映射，覆盖微信 `8.0.67` ~ `8.0.76`）；
     - `Activity.onResume`（维护 `lastActivity`、触发 `SelfProfile.captureFrom`、`TopBarFeature`、`TabBackgroundFeature`、`TopBarScanFeature`、`AdaptProgressCard` 等）；
     - `WindowManagerGlobal.addView` 与 `PopupWindow.{showAsDropDown, showAtLocation, show}` 拦截及 `injectPlusMenuItem`（首页右上角 `+` 菜单入口注入模块设置）。
   - **初始化收口（关键）**：`doInit()` 仅初始化活跃特性与 `FeatureBootstrap`（`ImagePicker`、`TopBarFeature`、`BubbleFeature`、`ChatToolbarFeature`、`TopBarScanFeature`、`TabBackgroundFeature`、`ConversationFilterFeature`、`DexKitAutoAdapt` 等），**严禁再调用已删除的旧 Wex 特性**（`FrostGlassSuppressor`、`HomeCardManager`、`MyPageProfileFeature`、`PlusCardFeature` 等）。

2. **`wex.ui.core.feature.TabBackgroundFeature`**
   - 替代原 `TabBackgroundFeature.smali` 逻辑，向 `TabBgDrawHook` 暴露 `pageIndexOf(View)` 与 `bgDrawable(int idx, View)`。
   - 负责 `init(LoadPackageParam)`、`hideDynamicBg(...)` 与 `scanContainers(...)`，协调首页底部各 Tab 页面背景图层。

3. **`wex.ui.core.feature.TopBarScanFeature`**
   - 将原匿名内部/辅助类 `x4/g1`、`x4/h1`、`x4/a0` 收敛为静态内部类与方法：
     - 内部类 `ToolItem` 替代 `x4/g1`；
     - `HorizScrollView` 触摸拦截逻辑迁自 `x4/h1`；
     - `TOOLS` 工具集定义、`launchGroupChat(...)`、`insertToolsCard(...)` 与 `init(...)`。

4. **`wex.ui.core.feature.TopBarFeature`**
   - **View Tag 硬约束**：必须**原样保留**带有西里尔字母的视图标签：
     - `"w\u0435\u0445_top_profile"`（其中 `е` 为 U+0435，`х` 为 U+0445）
     - `"w\u0435\u0445_top_search"`
     原因：`HomeTopBarCards.java` 与 `ProfileView.java` 会按完全匹配的字节/字符序列查找这两个 Tag，误改为 ASCII 字母 `e`/`x` 将直接导致顶栏头像与搜索按钮失联。
   - **图标加载简化**：原 `TopBarFeature.smali` 中已直接通过 `LucideIcons.bitmap("topbar_search.png", LucideIcons.toPx(18f), LucideIcons.colorOf("topbar_search.png"))` 短路返回，因此无需沿用旧 `AssetManager.addAssetPath` 读图分支。
   - 保持 `onTitleText(...)`、`applyTopBar(Activity)`、`init(LoadPackageParam)` 对外契约一致。

5. **`wex.ui.core.feature.AdaptProgressCard`**
   - 将原 `AdaptProgressCard.smali` 及 `x4/d`、`x4/a`、`x4/b`、`x4/c`、`x4/e` 等回调整合为纯 Java 类。
   - 提供 `show`、`logLine`、`finish`、`showPanel`、`copyLogs`、`forceRestartWechat`，在 `LauncherUI` 恢复或触发适配时展示实时适配状态与操作卡片。

6. **`wex.ui.core.feature.DexKitAutoAdapt`**
   - 提供 `public synchronized boolean loadNative()`，从 `HookEntry.getModulePath()` 打开模块 APK，按当前进程 ABI 提取 `lib/<abi>/libdexkit.so` 至宿主缓存目录 `appContext.getCacheDir()/wex_native/libdexkit.so` 并执行 `System.load(...)`。
   - **防陈旧 `.so` 缓存版本戳（关键改进）**：不能仅检查 `dest.exists() && dest.length() > 0`，必须同步写入并校验 **`libdexkit.stamp`**（记录模块 APK 的 `size` 与 `lastModified`）。当模块升级覆盖安装后，若版本戳不一致则重新覆盖解压 `.so`，避免版本升级后误加载旧版 Native 库导致符号崩溃。
   - 实现 `fingerprint()`、`startAdapt()`、`findPlusMenuClass()` 等方法，内部直接调用正式依赖库 `org.luckypray.dexkit.DexKitBridge.create(classLoader, true)`，并与 `HostTargetResolver` 协同完成宿主类动态定位。

---

## 五、单 APK 桥接重构与内部反射清理清单

合并进 `:app` 后，所有组件运行在同一模块 ClassLoader 下，需对以下 **11 处代码/配置** 进行精简与去反射化改造：

| 序号 | 目标文件 | 改造前（旧实现） | 改造后（目标实现） |
|---|---|---|---|
| 1 | `ComposePayloadBridge.java` | 调用 `ComposePayloadLoader.entry(activity, "sidepanel-compose-payload", "dev.mindlink.compose.DesktopUi")` | 移除 `ComposePayloadLoader`，直接调用 `DesktopUi` 对应方法（`create`, `save`, `lifecycle`, `back`, `dispose`） |
| 2 | `SidePanelComposeBridge.java` | 通过 `ComposePayloadLoader` 反射进入 `SidePanelUi` | 移除 `ComposePayloadLoader` 反射并直接调用 `dev.mindlink.compose.SidePanelUi`；**必须保留** `activity.createPackageContext("dev.mindlink", Context.CONTEXT_IGNORE_SECURITY)` 作为 `moduleResources` |
| 3 | `SettingsComposeBridge.java` | 通过 `ComposePayloadLoader` 反射进入 `SettingsUi` | 移除 `ComposePayloadLoader` 反射并直接调用 `dev.mindlink.compose.SettingsUi`；**必须保留** `activity.createPackageContext("dev.mindlink", Context.CONTEXT_IGNORE_SECURITY)` 作为 `moduleResources` |
| 4 | `SidePanelUi.kt`（第 69 行） | 输出标记 `runtime=isolated` | 更新为 `runtime=unified`（与单 APK 运行态及更新后的测试断言保持一致） |
| 5 | `SettingsUi.kt`（第 79 行） | 输出标记 `runtime=isolated` | 更新为 `runtime=unified` |
| 6 | `SettingsShell.java`（88-96, 172-177 行） | 使用 `loadModuleClass` 反射调用 `TopBarFeature` 与 `ImagePicker` | 直接调用 `TopBarFeature.INSTANCE.applyTopBar(activity)` 与 `ImagePicker.forceStopSelf(activity)`，清理无用反射辅助方法 |
| 7 | `ProfileView.java`（280-305 行） | 通过反射查找并调用 `SettingsPanelHelper` | 直接调用 `SettingsPanelHelper.INSTANCE.show(activity, null)` |
| 8 | `PickCallback.java` | 使用动态 `Proxy` + `InvocationHandler` 转发选图结果到 `ImagePicker` | 去掉动态代理，直接传入 `WexCallback` 调用 `ImagePicker.INSTANCE.pick(activity, key, ...)` |
| 9 | `FilterBarPlacement.java`（34-36, 84-98 及 `releaseMethod` 相关调用） | `Class.forName("wex.ui.core.feature.ConversationFilterFeature")` 反射调用 | 直接调用 `ConversationFilterFeature.onHomeReady(...)` 与 `ConversationFilterFeature.releaseList(...)` |
| 10 | `ChatToolbarFeature.java`（694, 1322-1370, 1660-1690 行） | 含有失效的 `ChatFooterTransparent` 反射（`keepFooterMainAreaTransparent`/`Res`）及未使用的 `openModuleAsset`（反射 `HookEntry.e`） | 删除这两组死代码及其调用点；另 `DesktopUi.kt:840` 读取自身资产使用的是 `activity.assets.open("mindlink/$file")`，与模块宿主互不冲突 |
| 11 | `HostTargetResolver.java`（385-393 行） | 通过 `moduleClass("wex.ui.core.feature.DexKitAutoAdapt")` 反射触发 `loadNative()` | 直接调用 `DexKitAutoAdapt.INSTANCE.loadNative()`；同步核查 `198-383` 行的 DexKit 查询逻辑是否与 `dexkit:2.0.7` 及 `profile_config_checks.py` / `resolver_checks.py` 兼容 |

---

## 六、Gradle 构建、ProGuard、脚本与测试改造计划

### 6.1 Gradle 配置与依赖策略

1. **`:app`（`app/build.gradle.kts`）**：
   - `compileOnly(project(":libxposed-api"))`：仅编译期可见，不打包进入最终 DEX；
   - `implementation("org.luckypray:dexkit:2.0.7")`：正式引入 DexKit（需在解析后用 `javap` 核对 `HostTargetResolver` 与 `DexKitAutoAdapt` 所调用的 API 签名）；
   - 不引入 `io.github.kyant0:backdrop` / `shapes`：已核实原 `ui-compose/sidepanel` 中并未使用它们（`LiquidTopScaffold.kt` 使用的是 Compose 内置 `rememberGraphicsLayer()`）；
   - 保留 `verifyVendoredSources` 任务：指向 `app/thirdparty/sourceprovenance/wekit-sidepanel.json`，保护所有 FontAwesome 及第三方溯源校验；
   - 发布签名从 `build/mindlink.jks` 读取，支持通过 Gradle property 传入 `mdlVersionCode` / `mdlVersionName` 与离线/在线开关。
2. **`app/proguard-rules.pro`**：
   - Keep 范围覆盖 `dev.mindlink.xposed.**`、`wex.ui.core.{MainActivity, WexStore, WexCallback}`、`wex.ui.core.xposed.**`、`wex.ui.core.feature.**`、`org.luckypray.dexkit.**`、`SidePanelUi` / `SettingsUi` / `DesktopUi` 及相关枚举；
   - 添加 `-dontwarn io.github.libxposed.api.**`，避免 R8 因 `compileOnly` 接口产生编译告警。

### 6.2 构建与辅助脚本重构

- **`scripts/build.ps1`（Windows 主构建脚本）与 `scripts/build.sh`**：
  - 支持 `-Online` 参数与**默认离线构建**（默认 `--offline` 验证本地缓存可复现构建）；
  - 构建前清理 `app/build/outputs/apk/release/` 中的陈旧 APK，避免误拿旧产物；
  - 执行 `.\gradlew.bat :app:verifyVendoredSources :app:assembleRelease --console=plain`；
  - 使用 Android Build Tools 执行 `zipalign -c -p 4` 校验 4 字节对齐，并用 `apksigner verify --print-certs` 验证签名 SHA-256 严格等于 `c7a67d45660e019746675f99c14156191550f08fc4398b5cef552c9808c9bbda`；
  - 调用 `scripts/tests/verify_pure_apk.py` 做成品 APK 结构审计。
- **`scripts/import_lucide_icons.py`、`.gitignore`、`README.md`**：
  - 资源写入路径从原混合目录更新至 `app/src/main/assets/mindlink/`；
  - `.gitignore` 增加标准 Gradle 构建缓存与产物忽略规则（`.gradle/`、`**/build/`、`.kotlin/`、`local.properties` 等，保留 `build/mindlink.jks`）；
  - 更新 `README.md` 中的工程结构说明与纯 Gradle 构建指引。

### 6.3 测试体系更新与新增纯净 APK 校验

1. **新增 `scripts/tests/verify_pure_apk.py`**：
   - 检查最终 Release APK 中**完整包含** `META-INF/xposed/` 元数据文件；
   - 检查所有 `.dex` 文件中**零包含** `io/github/libxposed/api/`（确保 `compileOnly` 生效）且**零残留** `ComposePayloadLoader` / `*-compose-payload/*.bin`；
   - 检查包含合法的 `lib/*/libdexkit.so` 与 `assets/mindlink/` 资源。
2. **更新保留的 20 个 `scripts/tests/*.py` 测试脚本**：
   - 将源码扫描路径统一从 `java_src/`、`xposed_compat/`、`shared-ui/`、`ui-compose/` 迁至 `app/src/main/java/`（及 `app/src/main/assets/`）；
   - 将原断言 `runtime=isolated` / `ComposePayloadLoader` 的检查更新为单 APK 后的 `runtime=unified` 与直调模式（涉及 `desktop_checks.py`、`material3_checks.py`、`database_capture_checks.py`、`regression.py` 等）；
   - `profile_config_checks.py`（如涉及 `dexkit` 类结构检查）改用 `javap` 检查 Gradle 缓存中实际解析出的 `dexkit-2.0.7` `.jar` 类签名，而不再扫描已删除的 `smali/`。

---

## 七、实施分阶段路线图（日后执行步骤）

未来正式启动改造时，严格按以下 6 个阶段依次推进：

- **Phase 1：搭建 Gradle 多模块骨架与资源搬迁**
  - 完成根 `settings.gradle.kts`、`build.gradle.kts`、`gradle.properties`、Gradle `9.6.1` Wrapper 与 `:libxposed-api` 编译校验；
  - 搬迁清单、`res/`、`assets/mindlink/`、`META-INF/xposed/`、`thirdparty/` 与 104 个活跃 `java_src` 类及 `xposed_compat` / `shared-ui` / `ui-compose/sidepanel` 源码至 `app/`。
- **Phase 2：完成 16 个活跃 `smali/` 类的纯 Java 重写**
  - 复核已写初稿的 10 个类（`WexCallback`、`MainActivity`、`WexStore`、`ViewFinder`、`SettingsPanelHelper`、`ImagePicker`、`BubbleFeature`、`ConversationFilterFeature`、`TabBgDrawHook`、`TopBarHomeHook`）；
  - 编写剩余 6 个核心类（`HookEntry`、`TabBackgroundFeature`、`TopBarScanFeature`、`TopBarFeature`、`AdaptProgressCard`、`DexKitAutoAdapt`）。
- **Phase 3：单 APK 桥接精简与内部反射清理**
  - 按第五章清单完成全部 11 处编辑，特别核验 `SidePanelComposeBridge` / `SettingsComposeBridge` 中 `createPackageContext` 保留情况及 `TopBarFeature` 西里尔字母 Tag。
- **Phase 4：首次联编 `:app` 试跑并修复编译/签名/API 适配**
  - 执行 `.\gradlew.bat :app:compileReleaseKotlin :app:compileReleaseJavaWithJavac -PmdlOnline`（或联编 `:app:assembleRelease`）先验证全部 Kotlin/Java 编译通过，再用 `javap` 核对 `dexkit:2.0.7` 接口兼容性并解决所有编译期或 R8 报错。
- **Phase 5：移除反编译遗产与重构脚本/测试**
  - 试编通过后，删除第三章列出的 13 个反编译/旧目录、8 个旧构建脚本与 9 个旧测试脚本；
  - 重写 `scripts/build.ps1`、`scripts/build.sh`、更新 `.gitignore`、`README.md`、`scripts/import_lucide_icons.py` 与 20 个 `scripts/tests/*.py`，编写 `scripts/tests/verify_pure_apk.py`。
- **Phase 6：全链路打包与多轮回归验收**
  - 按第九章验收标准完成在线/离线双模式打包、签名对齐校验、产物审计与全量 Python 回归测试。

---

## 八、已踩坑点与避坑备忘录

前序调研与脚手架试跑中已实际发现以下易踩坑点，日后实施时务必规避：

1. **全局 Gradle `init.d` 脚本冲突**：本机 `C:\Users\Administrator\.gradle\init.d\tongpin-mirrors.gradle` 会在 `allprojects` 块内添加镜像仓库。若使用 `RepositoriesMode.FAIL_ON_PROJECT_REPOS` 会直接导致 Gradle 配置阶段失败；必须保持 `settings.gradle.kts` 中的 `RepositoriesMode.PREFER_SETTINGS`。
2. **Windows PowerShell 5.1 语法差异**：PowerShell 5.1 不支持 `&&` 链式符（需使用 `;` 并配合 `$LASTEXITCODE` 判断退出码）；传给 `python -c "..."` 的复杂多行文本或带嵌套引号表达式容易被 PowerShell 转义破坏，复杂脚本务必落盘为 `.py` 文件执行。
3. **`TopBarFeature` 西里尔字母 Tag 不可误改**：`"w\u0435\u0445_top_profile"` 与 `"w\u0435\u0445_top_search"` 中的 `е`(U+0435) 和 `х`(U+0445) 是有意为之（与 `HomeTopBarCards.java`、`ProfileView.java` 一致），绝对不能改成普通拉丁字母 `e`/`x`。
4. **`DexKitAutoAdapt` `.so` 缓存陈旧问题**：仅仅判断 `libdexkit.so` 文件存在且大小大于 0，在模块覆盖升级后仍可能加载上一版本的残留 `.so`；必须附带比对模块 APK 大小与修改时间的 `libdexkit.stamp` 校验。
5. **微信宿主进程内的 Compose 资源查找**：单 APK 后虽然不再加载 `.bin` 载荷，但 `SidePanelComposeBridge` 与 `SettingsComposeBridge` 依然执行在微信宿主进程中，必须保留 `activity.createPackageContext("dev.mindlink", Context.CONTEXT_IGNORE_SECURITY)` 作为 `moduleResources`。
6. **`SelfProfile.captureFrom(View)` 无旧特征耦合**：经核实 `app/src/main/java/wex/ui/core/feature/SelfProfile.java` 中的 `captureFrom(View)` 内部仅执行 `refresh(false)`，不依赖被移除的 `MyPageProfileFeature`，可放心删除旧 `MyPageProfileFeature`。

---

## 九、验收标准与当前工作区状态快照

### 9.1 正式改造完成后的验收标准

1. **纯 Gradle 构建（联网 + 离线均可复现）**：
   - 执行 `powershell -ExecutionPolicy Bypass -File scripts/build.ps1 -Online` 通过；
   - 执行默认离线模式 `powershell -ExecutionPolicy Bypass -File scripts/build.ps1` 同样完整通过。
2. **溯源校验与签名对齐校验**：
   - `:app:verifyVendoredSources` 通过；
   - `zipalign -c -p 4` 校验通过；
   - `apksigner verify --print-certs` 验证证书 SHA-256 为 `c7a67d45660e019746675f99c14156191550f08fc4398b5cef552c9808c9bbda`。
3. **纯净 APK 内部结构与全量测试通过**：
   - `scripts/tests/verify_pure_apk.py` 通过（确认含 `META-INF/xposed/*`、无 `io/github/libxposed/api/**`、无 `ComposePayloadLoader` / `*.bin`）；
   - 使用 `javap` 复核已解析的 `dexkit-2.0.7` `.jar` 类签名与源码调用一致；
   - 全部 20 个更新后的 `scripts/tests/*.py`（含 `regression.py`）全部通过。
4. **源码仓库纯净度**：
   - `git status --short` 中不再存在任何反编译目录（`smali/`、`apktool.yml`、`java_stub/`、`kotlin/`、`lib/`、`unknown/`、根目录 `res/`、`assets/`、`AndroidManifest.xml`）及旧结构目录（`java_src/`、`xposed_compat/`、`shared-ui/`、`ui-compose/`）。

### 9.2 当前工作区现状快照（撰文时点实况）

根据本次暂停修改的要求，当前仓库处于如下状态，方便日后决定**“继续改造”**或**“恢复完全干净”**：

- **原仓库已跟踪文件（Commit `e0f07b9`）**：**完全未改动、未删除任何原有文件**（`smali/`、`java_src/`、`ui-compose/`、`scripts/` 等全部保持检查点原样）。
- **工作区中保留的未跟踪脚手架文件（共 8 个路径，来自上一轮已创建的半成品）**：
  - `settings.gradle.kts`、`build.gradle.kts`、`gradle.properties`、`gradlew`、`gradlew.bat`、`gradle/`
  - `libxposed-api/`（此前已完成 `:libxposed-api:compileJava` 编译验证）
  - `app/`（已迁入 `AndroidManifest.xml`、部分 `res/`/`assets/`/`thirdparty/`、全部 `xposed_compat` / `shared-ui` / `ui-compose/sidepanel` 源码、104 个活跃 `java_src` 类，以及 16 个活跃 `smali` 类中的前 10 个纯 Java 初稿——**当前 `:app` 尚未整包编译，另 6 个类与 11 处桥接清理尚未实施**）
- **日后操作建议**：
  - **若要继续改造**：可直接在本工作区基础上，从第七章的 **Phase 2（剩余 6 个 Java 类）** 继续往下推进；
  - **若暂不需要保留未跟踪草稿、希望彻底还原到干净的 `e0f07b9`**：可在确认无需留存上述 8 个未跟踪脚手架路径后执行清理（当前按要求未对工作区执行删除或回滚操作）。
