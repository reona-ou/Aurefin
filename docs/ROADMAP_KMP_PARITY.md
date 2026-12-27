# Aurefin 多端扩展与核心功能补齐实施方案（KMP + P0/P1）

> 本文档记录 **Aurefin** 面向 **Windows x64/ARM64 + Android 平板 + Android TV** 的多端架构迁移计划，以及对标 Fladder 的 **P0 / P1 核心功能补齐路线**。所有设计均遵循 `docs/ARCHITECTURE.md` 与 `AGENTS.md` 中的性能红线。

---

## 1. 当前基线与能力差距总览

Aurefin 在桌面端已具备以下核心优势：
- 原生 `libmpv` 零拷贝硬解直出（`vo=gpu-next` + `gpu-api=d3d11` + `hwdec=d3d11va`）与 0fps 隐藏开销透明 OSD
- SQLDelight（SQLite + Kotlin Flow）Stale-While-Revalidate 0ms 本地优先首屏渲染
- 多端点服务器地址自动故障转移（LAN / VPN / Public）与延迟探测
- Windows 原生 SMTC 集成、MediaSegments 片头/片尾跳过、自动连播、120Hz Material 3 Expressive 动效与 HCT 动态取色

面向日常主力替代与 Android 平板 / TV 扩展，需要补齐的核心差距如下：

| 维度 | Aurefin 当前现状 | 目标核心能力（P0 / P1 + 多端） | 优先级 |
| :--- | :--- | :--- | :--- |
| 内容发现与导航 | 仅库内搜索；首页含 Hero / 继续观看 / 最新；演职员不可点 | 全局跨库搜索、Next Up、收藏页、演职员作品页、合集与播放列表 | **P0** |
| 媒体库筛选与播放 | 3 种排序（名称/年份/评分）+ 仅未看开关 | 多维筛选（类型/标签/年份/收藏）、按添加/播放时间排序、跨库 Shuffle | **P0** |
| 进度条缩略图预览 | 章节圆点 + 文字气泡 | Trickplay 雪碧图实时缩略图预览 | **P0** |
| 播放器进阶微调与队列 | 音轨、外挂/内嵌字幕切换、倍速、响度、硬解；仅上/下一集切集 | 字幕延迟与样式微调、本地加载字幕、画面缩放/宽高比切换、播放器内章节列表与待播队列抽屉 | **P1** |
| 账号与服务器管理 | 单会话登录/登出；全接口只读（仅上报进度/已看/收藏） | 多服务器/多用户快切与 PIN 锁、刷新/编辑元数据、扫描媒体库 | **P1** |
| 离线同步 | 仅缓存元数据与缩略图 | 单集/整季/整剧离线下载与联网进度双向同步（Sync） | **P1** |
| 跨平台（Android） | 全模块为 `kotlin.jvm`，仅 Windows 桌面端 | 迁至 KMP，拆出共享外壳/设置模块，新增 `app-android`（`minSdk 33` 含 32-bit ABI，`targetSdk 36`，适配平板与 TV） | **前置底座** |

---

## 2. 目标多模块拓扑

```text
Aurefin/
├── app-desktop/              # Windows x64/ARM64 纯壳层（Main、Window、SMTC、更新器、jlink/MSI）
├── app-android/              # [新增] Android 平板 + Android TV 统一 APK（minSdk 33 / targetSdk 36 / armeabi-v7a + arm64-v8a）
├── app-shared/               # [新增 KMP] 共享顶层壳层（从 app-desktop 迁出的 AurefinApp、AppRoute 导航栈、overlayStack 与主题装配）
├── core/
│   ├── designsystem/         # [迁 KMP] M3E 主题、动效、InputMode(新增 DPAD)、通用组件
│   ├── jellyfin/             # [迁 KMP] Jellyfin SDK 封装、多端点 failover、平台/引擎区分的 DeviceProfile、搜索/NextUp/Trickplay/管理接口
│   ├── database/             # [迁 KMP] SQLDelight Schema（desktop: sqlite-driver / android: android-driver）
│   ├── image/                # [迁 KMP] Coil 3 统一配置、WebP URL 构建器、HCT 取色（expect/actual 像素解码）
│   ├── player-api/           # [新增 KMP] 平台无关纯接口：AurefinPlayerController、去 Mpv 前缀的轨道/字幕样式/画面比例/诊断状态模型
│   ├── player-mpv/           # [保留 JVM] Windows libmpv-2.dll、HWND 绑定、D3D11 探测、SMTC
│   └── player-android/       # [新增 Android] Media3(ExoPlayer) 主引擎 + mpv-android(ASS/全格式，含 armeabi-v7a/arm64-v8a) 可选后端
└── feature/
    ├── login/                # [迁 KMP] 登录 + 多账号/服务器切换 + PIN 锁
    ├── home/                 # [迁 KMP] Hero、继续观看、Next Up、最新入库、收藏快捷入口
    ├── library/              # [迁 KMP] 媒体库、高级筛选/排序、合集(Collections)、播放列表(Playlists)、Shuffle
    ├── search/               # [新增 KMP] 全局跨库聚合搜索（电影/剧集/单集/演职员/合集）
    ├── detail/               # [迁 KMP] 详情页、演职员可点跳转、元数据刷新/编辑、离线下载入口
    ├── person/               # [新增 KMP] 演职员详情页（简介 + 库内关联作品）
    ├── downloads/            # [新增 KMP] 离线下载队列管理、已下载库、进度双向同步状态
    ├── settings/             # [新增 KMP] 从 app-desktop 迁出的 AurefinSettingsScreen，通过回调注入桌面更新器/平台专属设置项
    └── player/               # [迁 KMP] 共享 OSD/手势/SeekBar(Trickplay)/抽屉 + 平台 VideoSurfaceHost/OSD 宿主
```

---

## 3. 阶段一：KMP 多端底座迁移（先解耦，再加功能）

### 3.1 Gradle、Android SDK/ABI 与 SourceSet 策略
- **Android 目标基线（`app-android` 与各 KMP 模块 `androidLibrary`）**：
  - `minSdk = 33`（Android 13），`compileSdk = 37.1`（Compose Multiplatform `1.13.0` Android 目标要求，采用新 DSL `compileSdk { version = release(37) { minorApiLevel = 1 } }`），`targetSdk = 36`（Android 16）。
  - **ABI 支持**：默认构建覆盖 **`armeabi-v7a`（32-bit Android 13 电视盒子）** 与 **`arm64-v8a`（64-bit 平板/TV）**；原生 `.so`（含 `mpv-android`）需满足 Android 15/16 **16KB ELF 页对齐**要求，发布时可按需配置 `splits.abi` 减小单包体积。
  - **Android 13–16 系统规范**：适配 Edge-to-Edge 与大屏自由缩放（Compose 统一处理 `WindowInsets`，不锁定屏幕方向）、声明 `POST_NOTIFICATIONS` 运行时权限及前台服务类型（`mediaPlayback` / `dataSync`）。
- **版本目录（`gradle/libs.versions.toml`）新增**：
  - 插件：`android-application`（AGP `9.5.3`）、`android-library`、`android-kotlin-multiplatform-library`（`com.android.kotlin.multiplatform.library`，AGP 9.x 下 KMP 库模块必须使用该插件，不可再与旧 `com.android.library` 混用）、`kotlin-multiplatform`（Kotlin `2.4.21` / Compose `1.13.0` / **Gradle `9.6.1`**；AGP 9.5.3 最低要求 Gradle `9.6.0`）
  - 依赖：`androidx-activity-compose`（`1.13.1`）、`sqldelight-android-driver`、`androidx-media3-exoplayer`、`androidx-media3-session`、`androidx-work-runtime-ktx`
  - **已落地（第 1 步构建底座）**：Gradle wrapper `9.1.0 → 9.6.1`；`libs.versions.toml` 增加 `agp = "9.5.3"`、`androidx-activity = "1.13.1"`、上述插件别名与 `sqldelight-android-driver` / `androidx-activity-compose`；根 `build.gradle.kts` 声明全部新插件 `apply false`；弃用的 `compose.desktop.currentOs`（`app-desktop`、`core:designsystem` 测试、`feature:home` 测试）与 `compose.desktop.common`（`feature:player`）已替换为显式 `libs.compose.ui`（`app-desktop` 另加 `foundation`/`material3`），Skiko 原生运行时经 `ui-skiko-desktop → skiko-awt-runtime-all` 传递；`app-desktop` 中 `tasks.registering` 委托改为 `tasks.register`（消除 Gradle 9.6 弃用告警）。本机 SDK：`Sdk/platforms/android-37.1`、`Sdk/build-tools/37.0.0` 已安装，`local.properties` 已写入 `sdk.dir`（已 gitignore）。
- **SourceSet 分层（关键，避免大规模 `java.*` 编译报错）**：
  - 将 `:core:{designsystem,jellyfin,database,image,player-api}`、`:feature:{login,home,library,detail,settings,player}` 与 `:app-shared` 从 `org.jetbrains.kotlin.jvm` 迁移为 `kotlin-multiplatform`，配置 `jvm("desktop")` 与 `androidLibrary { ... }`。
  - 由于目标端均为 JVM 字节码生态，且现有代码广泛使用 `org.jellyfin.sdk:jellyfin-core`、`okhttp3`、`java.util.UUID`、`java.net.*`、`java.io.File`、`java.util.Locale`、`ConcurrentHashMap`、`Atomic*` 等 JVM/Android 共有 API，**引入共享中间源集 `jvmCommonMain`（同时被 `desktopMain` 与 `androidMain` 继承）**承接这些代码；纯平台无关模型、接口与 Compose UI 放 `commonMain`。
  - 现有依赖 `compose.desktop.currentOs`、`org.jetbrains.skia.*`、`javax.imageio.ImageIO` 的渲染与截图单元测试（如 `AurefinFontsTest`、`FirstRowHoverBleedTest`、`LibraryShortcutCardRenderTest`）明确归入 `desktopTest`，不强迁 `commonTest`。
  - **已落地（第 2 步 Core 层 KMP 迁移）**：根 `build.gradle.kts` 新增 `plugins.withId("org.jetbrains.kotlin.multiplatform")` 配置（`-Xjsr305=strict`、`KotlinJvmTarget` 统一 `JVM_21` + `moduleName`、`tasks.withType<Test>()` 统一 `useJUnitPlatform()`）；`:core:{player-api,database,jellyfin,image,designsystem}` 全部改为 `kotlin-multiplatform` + `com.android.kotlin.multiplatform.library`（`androidLibrary { namespace; compileSdk { version = release(37) { minorApiLevel = 1 } }; minSdk = 33 }`，无旧 `android {}` 块），源码按 `commonMain` / `jvmCommonMain` / `desktopMain` / `androidMain` / `desktopTest` 重排。KMP 测试任务为 `desktopTest`（聚合任务 `allTests`）；旧 `test` 不再覆盖 Core 模块，`.github/workflows/release.yml` 与 `scripts/package-release.ps1` 已改为 `test allTests`。其余 JVM 模块（`:app-desktop` 等）通过 jvm 变体消费 KMP 模块（`desktopMain` 的扩展函数需显式 import，如 `import dev.aurefin.core.image.create`）。
  - **已落地（第 4 步 `:app-android` 最小壳层）**：`settings.gradle.kts` 注册 `:app-android`；`app-android/build.gradle.kts` 仅挂 `libs.plugins.android.application` + `libs.plugins.compose.compiler`（AGP 9 内置 Kotlin，无 `kotlin.android`），`namespace`/`applicationId = "dev.aurefin.android"`、`compileSdk { version = release(37) { minorApiLevel = 1 } }`、`minSdk = 33`、`targetSdk = 36`、`versionName = "0.1.0"`、`ndk.abiFilters = ["armeabi-v7a", "arm64-v8a"]`、`compileOptions = Java 21`、`buildFeatures.compose = true`；依赖 `:app-shared` + 全部 `:core:*` / `:feature:*` + `androidx-activity-compose:1.13.1` + `compose.ui/foundation/material3`。`AndroidManifest.xml`：`INTERNET` / `ACCESS_NETWORK_STATE`、`usesCleartextTraffic="true"`（内网 `http://192.168.x.x:8096` 必需）、`touchscreen`/`leanback` 均 `required="false"`、`MainActivity` 同时挂 `LAUNCHER` + `LEANBACK_LAUNCHER`、`configChanges="orientation|screenSize|screenLayout|smallestScreenSize|keyboardHidden|uiMode"`、`resizeableActivity="true"`、`android:name=".AurefinAndroidApplication"`；主题 `res/values/themes.xml`（`Theme.Material.NoActionBar` + 透明系统栏 + 深色窗口背景）。`AndroidAppContainer : AurefinAppContainer`：`AurefinDatabaseFactory.createManaged(appContext)`（`AndroidSqliteDriver`）、`StubPlayerController("Android 播放引擎将在阶段四接入 Media3 / mpv-android")`、`NoOpSystemMediaControls`、`NoOpAndroidUpdateController`（`checkForUpdates` 返回 `NotConfigured`）、保守 `ClientHardwareDecodeCapabilities`（仅 H.264 8-bit 1080p，待阶段四 MediaCodec 探测）；Coil 内存预算 `imageMemoryCacheBudgetBytes()`：32-bit `!Process.is64Bit()` → 40MB、低内存/`memoryClass <= 192` → 48MB、64-bit 平板 → 64MB（桌面 96MB），在 `AurefinAndroidApplication.onCreate` 通过 `SingletonImageLoader.setSafe { AurefinImageLoaderFactory.create(context = it, diskCacheDir = File(cacheDir, "aurefin-images").absolutePath.toPath(), memoryCacheMaxBytes = ...) }` 初始化。`AndroidAurefinPlatformHost : AurefinPlatformHost`：`isTelevisionUiMode()` 用 `UiModeManager.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION`（无服务时回退 `resources.configuration.uiMode`），`isSystemTabletMode = MutableStateFlow(!isTv)`，`appVersion` 取 `PackageManager`，`platformArch = "android-<abi>"`，`runtimeLabel = "Android <release> (API <sdk>)"`，`applyDarkTitleBar` → `WindowCompat.getInsetsController(...).isAppearanceLightStatusBars/NavigationBars = !darkTheme`，`PlayerHost` → `PlayerPlaceholderScreen(uiState.launch.title, onBack)`，`OsdHost` no-op。`MainActivity`：`enableEdgeToEdge(SystemBarStyle.auto(TRANSPARENT, TRANSPARENT))`、`BackHandler` 先交给 `AurefinApp` 的 `onRegisterBackHandler` 再 `finish()`、`onDestroy` 且 `isFinishing` 时 `container.close()`。**AGP/KGP 弃用清理**：AGP 9.5.3 弃用 `kotlin { androidLibrary { } }` → 全部 KMP 模块统一改为 `kotlin { android { } }`；Gradle 9.6 弃用 `val x by getting / by creating` 委托 → 改为 `getByName("x") / create("x")`；`gradle.properties` 增加 `kotlin.mpp.applyDefaultHierarchyTemplate=false`（手动 `jvmCommonMain` 层级）。`--warning-mode all` 下无弃用告警。

### 3.2 六处精准平台解耦点
1. **播放控制器与视频/OSD 宿主分离**：
   - 从 `:core:player-mpv` 抽离 `AurefinPlayerController`、`PlayerModels.kt`、`SystemMediaControls.kt` 到 `:core:player-api`。
   - **去平台化重构**：将 `attachWindow(hwnd: Long)` / `detachWindow()` 从公共接口剥离到桌面专属子接口（如 `DesktopHwndPlayerController`）或宿主层；将公共状态模型中的 `MpvPlayerState`、`MpvMediaLoadOptions`、`MpvHardwareDecodeMode` 重命名为平台中性模型，避免 `:core:player-android` 耦合 Windows/mpv 概念。
   - `:feature:player` 移除公共源集对 `compose.desktop.common` 的依赖，定义 `expect @Composable fun VideoSurfaceHost(...)` 与平台 OSD 宿主：
     - `desktopMain`：隔离 `MpvVideoSurface.kt`、`TransparentOsdOverlayWindow.kt`，以及 `PlayerScreen.kt` 中依赖 `java.awt.Window` 与 `WindowsHwndHelper` 的 `PersistentPlayerOsdHost`；
     - `androidMain`：使用 `AndroidView(SurfaceView)` 直接承载视频，上层直接叠加 Compose OSD（无需桌面端透明悬浮窗）。
   - **已落地（第 3 步）**：`feature/player` 已迁 KMP；`MpvVideoSurface.kt`、`TransparentOsdOverlayWindow.kt`、`PlayerScreen.kt` 整体移入 `desktopMain`，`PlayerOsdHostState` 移至 `PlayerState.kt`（`jvmCommonMain`，供 `:app-shared` 的 `AurefinPlatformHost.PlayerHost/OsdHost` 解析）；`core:player-mpv` 仅声明在 `desktopMain.dependencies`（已用 `androidRuntimeClasspath` 核实无 `player-mpv` / JNA，桌面 `desktopRuntimeClasspath` 正常包含）；`ExpressiveSeekBar` / `PlayerOsdContent` 中的 `Modifier.onPointerEvent` 抽为 `expect/actual Modifier.aurefinDesktopPointerEvents(onMove, onScroll)`（桌面用 `onPointerEvent(Move/Scroll)`，Android 为 no-op）。Android 端 `VideoSurfaceHost`（`AndroidView(SurfaceView)`）待第 4/6 步随 `:app-android` / `:core:player-android` 落地，注入点即 `AurefinPlatformHost.PlayerHost`。
2. **共享应用外壳与设置页抽离（解耦 `app-desktop`）**：
   - 将原位于 `app-desktop/` 的 `AurefinApp.kt`（顶层路由 `AppRoute`、`overlayStack`、侧边/底部导航协同）迁入 `:app-shared`，将 `AurefinSettingsScreen.kt` 迁入 `:feature:settings`。
   - 桌面专属能力（`WindowsTabletModeObserver`、`WindowsTouchSupport`、`WindowsHwndHelper`、桌面更新检查器 `AurefinUpdateChecker`）抽象为平台注入接口，由 `app-desktop` 与 `app-android` 分别提供实现。
3. **HCT 像素解码抽象（`core/image/HctSeedColorExtractor.kt`）**：
   - 将当前直接调用的 `org.jetbrains.skia.Image` / `Bitmap` 抽为 `expect fun decodeImageRgbaPixels(bytes: ByteArray): IntArray?`。
   - `desktopMain` 保留 Skia 解码，`androidMain` 使用 `BitmapFactory.decodeByteArray`；`OkHttpClient` 请求、并发去重、`QuantizerCelebi` / `Score` 与内存 LRU 缓存放在 `jvmCommonMain` 共享。
   - 已落地（第 2 步）：`core/image/src/commonMain/.../ImagePixelDecoding.kt` 提供 `expect fun decodeImageArgbPixels(encodedBytes, maxWidth, maxHeight): IntArray?`；`desktopMain` 为 `SkiaEncodedImagePixelDecoder` + actual Skia 解码；`androidMain/AndroidImagePixelDecoding.kt` 用 `BitmapFactory`（`inJustDecodeBounds` + `inSampleSize` + `createScaledBitmap`）实现 actual。`HctSeedColorExtractor` 移入 `jvmCommonMain`，默认 `EncodedImagePixelDecoder(::decodeImageArgbPixels)`（构造注入保留，供单测替换）。`AurefinImageLoaderFactory` 共享 `create(context, diskCacheDir: okio.Path, memoryCacheMaxBytes = 96MB, diskCacheMaxBytes = 512MB)`（无 `PlatformContext.INSTANCE` 默认值）；`desktopMain` 以扩展函数提供 `create(context = PlatformContext.INSTANCE, diskCacheDir: Path = defaultCacheDir())` / `warmUp()` / `defaultCacheDir()`；`AurefinAsyncImage` 的预取函数拆为 `commonMain` 显式 `context: PlatformContext` 版本 + `desktopMain` 无 context 便捷重载。
4. **SQLDelight 驱动与方言兼容（`core/database`）**：
   - `AurefinDatabaseFactory` 改为 `expect/actual`（Desktop 使用 `JdbcSqliteDriver`，Android 使用 `AndroidSqliteDriver`）。
   - 将 `core/database/build.gradle.kts` 中的方言从 `sqlite-3-38-dialect` 调整为 **`sqlite-3-30-dialect`**（SQLDelight 2.4.1 未发布 `sqlite-3-32-dialect`；3.30 是低于且最接近 Android 13 内置 SQLite 3.32 的可用方言），并验证现有 `ON CONFLICT ... DO UPDATE`（3.24+）与行值 `WHERE (item_id, image_tag) NOT IN`（3.15+）在 Android 13 实机/模拟器上正常执行。
5. **输入模式与滚动适配（`core/designsystem`）**：
   - `AurefinInputMode.kt` 的 `InputMode` 枚举新增 `DPAD`（并提供 `val isTv: Boolean get() = this == DPAD`）。
   - `DesktopScroll.kt` 中的鼠标滚轮平滑滚动抽为 `expect/actual`（Android 端走原生惯性滚动）。
6. **图片与字体上下文**：
   - `AurefinImageLoaderFactory` 通过 `expect` 传入 `PlatformContext`（`coil3-network-okhttp` 保留在 `jvmCommonMain` 共享）。
   - `AurefinFonts` 在 Android 端改为加载共享字体资源或 `res/font`，不再依赖本地文件路径缓存。

### 3.3 阶段一验收清单
- [ ] `:core:player-api` 抽离完成，无 `hwnd` / `Mpv` 平台耦合；`:feature:player` 公共层不再依赖 `compose.desktop.common`、`com.sun.jna` 或 `java.awt`
- [x] `:app-shared` 与 `:feature:settings` 从 `app-desktop` 抽离完成，平台能力通过接口注入
  - `:app-shared`：`AurefinApp` / `AppRoute` / 导航壳层与动效编排（已无 `java.awt`、`Windows*`、Skiko、`libmpv` 引用）；依赖注入 `AurefinAppContainer`（对象图）与 `AurefinPlatformHost`（平板模式信号、软键盘、深色标题栏、版本/运行时标签、更新源、`PlayerHost` / `OsdHost` 插槽）。
  - `:feature:settings`：`AurefinSettingsScreen`；更新能力抽为 `AppUpdateController` + `DownloadedUpdateArtifact` + `UpdateCheckResult` 等中性模型（`UpdateReleaseAsset` / `UpdateReleaseInfo`），运行时信息通过 `SettingsRuntimeInfo` 注入；桌面实现 `AurefinUpdateChecker : AppUpdateController` 留在 `app-desktop`，桌面宿主实现 `DesktopAurefinPlatformHost : AurefinPlatformHost`。
  - `:core:image`：`HctSeedColorExtractor` 通过 `EncodedImagePixelDecoder` 注入像素解码，桌面默认 `SkiaEncodedImagePixelDecoder`。
- [x] 核心与功能模块完成 KMP（`commonMain` + `jvmCommonMain`）迁移，`./gradlew :app-desktop:run` 与既有单测（含 `desktopTest`）全绿
  - 进度：`:core:{player-api,database,jellyfin,image,designsystem}`（第 2 步）与 `:feature:{login,home,library,detail,settings,player}`、`:app-shared`（第 3 步）均已迁完；各模块 `compileKotlinDesktop` + `compileAndroidMain` 通过，`./gradlew test allTests` 83 测试 0 失败。`:app-desktop:run` 图形界面未在自动化会话内启动（已通过 `:app-desktop:compileKotlin` + `:app-desktop:test` 17 项渲染/逻辑测试覆盖）；`:core:player-mpv` 与 `:app-desktop` 按设计保留纯 JVM。
  - 第 3 步落地要点：6 个 feature 与 `app-shared` 的共享代码全部在 `jvmCommonMain`（`commonMain` 仅 `feature/player` 的 `AurefinPointerEvents.kt` 一个 `expect`；各模块 `kotlin { android { namespace = "dev.aurefin.feature.<name>" / "dev.aurefin.shared"; compileSdk 37.1; minSdk 33 } }`（AGP 9.5.3 起 `androidLibrary {}` 已弃用，统一用 `android {}`））；图片预取调用改为显式传 `PlatformContext`：`DetailScreen`/`HomeScreen`/`LibraryScreen` 用 `LocalPlatformContext.current`（composable 内取值，勿在 `remember {}` 的 lambda 内调用），`DetailPrefetchCache` 新增构造参数 `platformContext`（由 `AurefinApp` 从 `LocalPlatformContext.current` 注入）；`feature/home`、`feature/player` 测试在 `desktopTest`（`OsdWindowLifecycleTest` 等 16 项、home 2 项）。
  - 各 Core 模块落地要点：`database` 的 `ManagedDatabase` 在 `jvmCommonMain`，`desktopMain` 保留 `AurefinDatabaseFactory.createManaged/create/defaultDatabasePath`（`JdbcSqliteDriver`），`androidMain` 同名工厂用 `AndroidSqliteDriver` 并在 `onConfigure` 开启 `foreign_keys` + `enableWriteAheadLogging`；`.sq` 移至 `commonMain/sqldelight`（SQLDelight 自动生成到 commonMain）；`jellyfin` 全部共享代码在 `jvmCommonMain`（`jellyfin-core` 1.9.4 含 `androidJvm` 变体）；`designsystem` 的共享代码集中在 `jvmCommonMain`（`commonMain` 仅放 `expect fun TextStyle.withAurefinCrispRaster()`），`AurefinFonts` 状态机在 `jvmCommonMain`、字体抽取/`FontRasterizationSettings` 在 `desktopMain`（`AurefinCrispPlatformStyle` 必须 `by lazy`，否则类初始化早于 Skiko 文本实现注册会抛 `No Compose UI text implementation is registered`）、`androidMain` 暂返回原 `TextStyle` + `null` 字体集（`FontFamily.SansSerif`）；`smoothDesktopVerticalScroll/HorizontalScroll` 为 `expect/actual`（桌面 `onPointerEvent` 滚轮平滑 + Android no-op 走原生惯性滚动），滚动条/触摸滚动/`hoverBleed`/`AurefinHorizontalShelf` 保留在 `jvmCommonMain`；字体资源移至 `designsystem/src/desktopMain/resources/fonts`。
- [ ] `:app-android` 最小壳层（`minSdk 33` / `targetSdk 36`，含 `armeabi-v7a` 与 `arm64-v8a`）可在 Android 13 32-bit TV 与 Android 16 平板模拟器上登录并浏览首页与详情页
  - 进度（第 4 步）：壳层已建成，`./gradlew :app-android:assembleDebug` 产出 `app-android/build/outputs/apk/debug/app-android-debug.apk`（约 74MB debug）；`aapt2 dump badging` 核对：`package=dev.aurefin.android`、`minSdkVersion=33`、`targetSdkVersion=36`、`compileSdk=37`、`native-code='arm64-v8a' 'armeabi-v7a'`、`launchable-activity` 与 `leanback-launchable-activity` 同为 `.MainActivity`、`usesCleartextTraffic=true`、`touchscreen`/`leanback` 均 not-required。
  - 待办：本机尚未安装 `emulator` / TV 与平板系统镜像（`android.exe sdk install emulator` + `system-images;android-33;...` / Android 16 平板镜像），因此**尚未在模拟器实机跑通登录、首页、媒体库、详情页**；应用启动图标/`android:banner`（TV）与 release 签名/混淆尚未配置。

---

## 4. 阶段二：P0 核心功能补齐（落在 `commonMain` / `jvmCommonMain`）

### 4.1 Next Up（下一集待看）与收藏聚合页
- **协议与缓存**：
  - `AurefinJellyfinClient` 新增 `fetchNextUp(limit = 20)`（`/Shows/NextUp`）与 `fetchFavoriteItems(itemTypes, startIndex, limit)`。
  - `HomeSectionKey` 新增 `NEXT_UP`，复用 `home_section_item` 表实现 0ms SWR 缓存。
- **界面与导航**：
  - `HomeScreen` 在「继续观看」下方新增「下一集待看」横向轨道。
  - `AurefinNavigationRail` 与底部导航栏新增「收藏」顶层入口，支持按电影 / 剧集 / 单集分栏查看。
- **已落地（Batch 1）**：
  - 协议：`AurefinJellyfinClient.fetchNextUp(limit = 20)`（`api.showApi.getNextUp`，仅 slim fields/imageTypes）；`fetchFavoriteItems(itemTypes: List<JellyfinFavoriteItemType>, startIndex = 0, limit = 60): Result<JellyfinPageResult>`（`api.libraryApi.getItems(isFavorite = true, recursive = true, includeItemTypes = MOVIE/SERIES/EPISODE, sortBy = SORT_NAME)`）；新增 `JellyfinFavoriteItemType { MOVIE, SERIES, EPISODE }`（feature 层不直接依赖 SDK 枚举）。
  - 缓存：`HomeSectionKey.NEXT_UP("next_up")` 复用 `home_section_item` 主键 diff SWR（`HomeController` 5 路 `combine` + `fetchNextUp` 并发刷新 + `syncHomeSection`）；`AurefinLocalStoreTest` 新增 next_up 独立分区往返/裁剪用例。
  - 首页：`HomeUiState.nextUp` + `HomeScreen` 在「继续观看」下方渲染 `strings.homeNextUp` 横向轨道（`AurefinBackdropCard` 300dp，副标题复用 `buildContinueSubtitle` 生成 `SxxEyy · 单集名`，prefetch 12 张 300dp backdrop）。
  - 收藏页：新增 KMP 模块 `:feature:favorites`（`FavoritesScreen` / `FavoritesController` / `FavoritesState`：`FavoritesTab { MOVIES, SERIES, EPISODES }`、每页 60 懒加载、`hasMore = hasLoaded && items.size < totalCount`、首屏加载/错误重试/空态、`favoriteCardText` 剧集卡显示「剧名 + SxxEyy · 单集名」）；`AurefinApp` 新增 `AppRoute.Favorites`（tabKey `favorites`、`resolveTabDirection` 顺序 home → favorites → 媒体库 → settings、返回键回 Home、内容层 `parked` + `applyTabCrossfade`、`favoritesVisited` 首次访问才创建/加载）；`ShellNavigationRail` 与 `ShellBottomNavigationBar` 增加「收藏」入口（底部栏 libraries 上限 3 → 2 以保持 ≤5 项）；三语字符串新增 `navFavorites` 及 `favorites*` 9 项。
  - 测试：`FavoritesStateTest`（映射/`updateTab`/`hasMore`/`favoriteCardText` 4 项）、`FavoritesScreenRenderTest`（ImageComposeScene 无头渲染冒烟 1 项）、`NavigationTransitionTest` 增补 favorites 路由与方向断言；`./gradlew test allTests :app-android:assembleDebug` 全绿，89 测试 0 失败，`--warning-mode all` 零弃用告警。

### 4.2 全局跨库搜索（`:feature:search`）
- **协议**：`AurefinJellyfinClient` 新增 `searchGlobal(query, includeItemTypes, limit)`，并发查询媒体条目与演职员（`Persons`）。
- **界面**：
  - 顶层导航增加「搜索」入口（Desktop 支持 `Ctrl+K` / `/` 快捷键直达；TV 端支持顶部焦点快捷搜索与系统语音/软键盘）。
  - 输入防抖 250ms，结果按 **电影 / 剧集 / 单集 / 演职员 / 合集** 分组呈现。
- **落地记录**：
  - `core:jellyfin`：新增 `JellyfinSearchModels.kt`（`JellyfinPersonSearchResult`、`JellyfinGlobalSearchResult.groupItems(...)` 分桶并按服务端顺序输出、`JellyfinPersonDetail`）；`searchGlobal(query, limit = 20)` 在 `executeWithFailover` 内用 `coroutineScope { async { libraryApi.getItems(includeItemTypes = [MOVIE, SERIES, EPISODE, BOX_SET], recursive = true, searchTerm, fields = LIST_FIELDS, enableImageTypes = LIST_IMAGE_TYPES) } + async { runCatching { personApi.getPersons(userId, searchTerm, limit, enableImageTypes = [PRIMARY]) } } }` 并发拉取（演职员检索失败降级为空列表不拖垮媒体结果）。
  - 新模块 `:feature:search`（KMP）：`SearchUiState`（`query`/`isSearching`/`hasSearched`/5 组结果/`hasAnyResult`/`isEmptyResult`）+ `SearchPersonItem` + `searchCardText`（单集显示 `剧名 + SxxEyy · 单集名`）；`SearchController(session, jellyfinClient, scope, debounceMillis = 250L, searchAction)`：`onQueryChange` 立即取消旧 `Job` 并重排 250ms 防抖，响应按 `query.trim()` 身份丢弃过期结果，空查询清空状态，`retry()/clear()/cancelJobs()`；`SearchScreen`：标题 + `OutlinedTextField`（`focusRequester` + `requestTouchKeyboardOnFocus`，`focusRequestToken` 触发 `withFrameNanos` 后聚焦）+ 空/加载/错误/无结果态 + 5 个 `AurefinHorizontalShelf` 分组（媒体 `AurefinPosterCard` 152dp；演职员圆形头像卡片点击跳 Person）+ 海报预取。
  - 导航：`AppRoute.Search`（`baseTabKey = "search"`；`resolveTabDirection` 顺序 home(0) → search(1) → favorites(2) → libs(idx+3) → settings）；`searchVisited` 懒创建 `SearchController`；返回键 Search → Home；`ShellNavigationRail` 增加「搜索」入口（`Icons.Rounded.Search`）；`ShellBottomNavigationBar` 调整为 home / search / favorites / 媒体库 `take(1)` / settings（保持 ≤5 项）。
  - 快捷键：桌面 `Main.kt` 的 `Ctrl+K` 与非输入焦点时的 `/` 通过新增的 `AurefinApp(onRegisterGlobalSearchShortcut)` 回调切换到 `AppRoute.Search` 并聚焦搜索框；`core:designsystem` 新增 `AurefinTextInputFocus`（原子计数，`requestTouchKeyboardOnFocus` 统一上报所有文本框焦点，含登录/媒体库/设置/搜索）避免输入时误触 `/`；播放器激活时回调忽略。

### 4.3 演职员详情页（`:feature:person`）
- **协议**：`AurefinJellyfinClient` 新增 `fetchPersonDetail(personId)` 与 `fetchItemsByPerson(personId)`。
- **界面**：`DetailScreen.kt` 中的 `detail.people` 卡片支持点击跳转 `AppRoute.Person(personId)`，展示头像、简介、身份标签及库内参演/执导作品网格。
- **落地记录**：
  - `core:jellyfin`：`fetchPersonDetail(personId)` 经 `libraryApi.getItem(itemId, userId)` 取人员条目（`overview`、`premiereDate`/`endDate` 映射 `birthDate`/`deathDate`、`productionLocations.firstOrNull()` 映射 `birthPlace`、`imageTags[PRIMARY]`）——注意 SDK 的 `personApi.getPerson` 仅接受 `name` 参数而非 id；`fetchItemsByPerson(personId, limit = 60)` 用 `libraryApi.getItems(personIds = [UUID], recursive = true, includeItemTypes = [MOVIE, SERIES], fields = LIST_FIELDS, enableImageTypes = LIST_IMAGE_TYPES)`。
  - 新模块 `:feature:person`（KMP）：`PersonUiState`（`initialName`/`initialImageTag`/`initialRole` 首帧即绘制，`detail`/`works`/`isLoading`/`errorMessage`/`hasFatalError`）+ `buildPersonMetaEntries`（出生/逝世/出生地有序元数据）+ `personWorkCardText`；`PersonController` 并行加载 profile 与作品（加载失败可降级保留另一侧结果，全部失败才置 `hasFatalError`，响应 `activeServerUrl` failover）；`PersonScreen`：`LazyVerticalGrid` 全宽 header（返回按钮、112dp 圆形头像/首字回退、姓名、角色 `AurefinMediaBadge`、出生信息、简介、参与作品标题）+ 作品海报网格 + 加载/错误重试/空态 + 海报预取与竖向滚动条。
  - 多级返回栈：`app-shared` 新增 `OverlayRoute : AppRoute`（`Detail` 与 `Person` 均实现 `val navId`）；`computeRenderedOverlayStack(overlayStack, closingOverlay)` 取代原先仅筛 `Detail` 的渲染列表（`computeRenderedDetailStack` 保留为 Detail 投影），`closingOverlay`、`overlayProgressMap`、`settledOverlayIds`、`pruneStaleOverlayMaps` 统一泛化；`DetailScreen` 新增 `onOpenPerson`，`PersonChipCard` 可点击；`AurefinApp` 的 `openPersonAction`（Detail 来源）与 `openPersonFromSearchAction` 也在当前 `overlayStack` 顶追加 `AppRoute.Person(previous = currentTop, navId)`，Person 作品网格点击走现有 `openSimilarAction` 追加 `Detail`，支持 `Detail → Person → Detail` 逐级返回与关闭动画。
  - 三语字符串：`AurefinStrings` 新增 `navSearch`、13 个 `search*` 字段与 7 个 `person*` 字段（ZH/EN/JA）。
  - 测试：`JellyfinSearchModelsTest`（2）、`AurefinTextInputFocusTest`（1）、`SearchControllerTest`（4：250ms 防抖/取消/清空/失败重试/卡片文案）、`SearchScreenRenderTest`（无头渲染 1）、`PersonControllerTest`（4）、`PersonScreenRenderTest`（1）、`NavigationTransitionTest`（search 路由与 Person 覆盖栈 2 项新增）。

### 4.4 媒体库高级筛选、排序、合集/播放列表与 Shuffle
- **排序扩展**：`LibrarySortOrder` 扩展为名称（升/降）、年份（降/升）、评分、**添加日期（最新）**、**最近播放**、**随机（Random）**。
- **多维筛选**：新增 `LibraryFilterState`（`unplayedOnly`、`favoritesOnly`、`selectedGenres`、`selectedYears`、`selectedTags`、`officialRatings`），新增 `fetchLibraryFilters(parentId)` 拉取可用筛选项。
- **合集与播放列表**：支持浏览 `BoxSet`（合集）与 `Playlist`（播放列表），在详情页支持「添加到播放列表 / 从播放列表移除」。
- **Shuffle 随机播放**：媒体库工具栏与剧集详情页新增「随机播放」按钮，调用 `SortBy=Random` 生成队列直接启动播放。
- **落地记录**：
  - `core:database`：`LibrarySortOrder` 新增 `NAME_DESC / YEAR_ASC / DATE_ADDED_DESC / RECENTLY_PLAYED_DESC / RANDOM`；`Aurefin.sq` 新增 `selectMediaItemsByParentNameDesc`、`selectMediaItemsByParentYearAsc`；`observeLibraryItems` 为远端排序提供 name 顺序防御性回退。
  - `core:jellyfin`：`JellyfinSortMode` 扩展为 8 种（`NAME_ASC/NAME_DESC/DATE_ADDED_DESC/DATE_PLAYED_DESC/PREMIERE_YEAR_DESC/PREMIERE_YEAR_ASC/COMMUNITY_RATING_DESC/RANDOM`），`fetchLibraryItems` 增加 `favoritesOnly`、`genres`、`years`、`tags`、`officialRatings` 参数并映射到 `getItems`（`includeItemTypes` 增加 `BOX_SET`、`PLAYLIST`、`VIDEO`，`ALLOWED_LIBRARY_TYPES` 增加 `playlists`）；新增 `JellyfinLibraryModels.kt`（`JellyfinLibraryFilters`、`JellyfinPlaylistSummary`）与 `fetchLibraryFilters(parentId)`（`filterApi.getQueryFiltersLegacy` → genres / years / tags / officialRatings 排序去重）；`JellyfinMediaSummary.playlistItemId` 记录播放列表条目 id；`searchGlobal` 媒体查询纳入 `PLAYLIST` 并归入「合集」分组。
  - 播放列表/合集协议：`fetchBoxSetItems(boxSetId)`（`parentId` 直接子项，`recursive = false`）、`fetchPlaylistItems(playlistId)`（`playlistApi.getPlaylistItems`，带 `playlistItemId`）、`fetchShuffleItems(parentId, limit = 50)`（`includeItemTypes = [MOVIE, EPISODE, VIDEO]`、`recursive = true`、`SortBy = Random`）、`fetchUserPlaylists()`、`createPlaylist(name, itemIds)`、`addItemToPlaylist(playlistId, itemIds)`、`removeItemFromPlaylist(playlistId, entryIds)`（entry id 取 `playlistItemId`）。
  - `:feature:library` 双通道：`LibraryFilterState`（`isActive` / `activeCount` / `toggle*`）+ `shouldUseRemoteChannel(query, filters, sortOrder)`；默认无筛选 + 基础排序走本地 SQLite 0ms SWR（后台同步仍写入 `media_item`），任一查询 / 筛选 / 远端排序走远端分页且**不写入本地缓存表**（`isLocalCacheable = !remote`，并在回写 state 前校验 library/query/filters/sort 快照防过期）；`loadNextPage()` 同时支持本地与远端通道；`LibraryScreen` 工具栏改为「排序：xxx」`DropdownMenu`（8 项）+ 「筛选 · N」弹窗（`LibraryFilterPanel`：观看状态/内容分级/类型/年份/标签 `FlowRow` 芯片）+ 仅看未播/仅看收藏/清空筛选 + 「随机播放」芯片；`LibraryController` 打开库时并发拉取筛选项 `fetchLibraryFilters`。
  - `:feature:detail`：`DetailUiState` 增加 `childItems` / `isLoadingChildren` / `isBoxSet` / `isPlaylist` / `isContainer` / `canShuffle`；`DetailController.start()` 对 BoxSet / Playlist 并发加载子项（`fetchBoxSetItems` / `fetchPlaylistItems`），`buildPlaybackRequest()` 为合集/播放列表生成按序队列，`buildShuffleRequest()` 剧集/合集走 `fetchShuffleItems(series/boxSetId)`、播放列表走 `fetchPlaylistItems` 后本地 `shuffled()`；新增 `PlaybackQueueBuilder.kt`（`buildQueueLaunchRequest` / `buildShuffleLaunchRequest` / `buildContainerLaunchRequest` / `queueEntryTitle`，复用 `PlaybackLaunchRequest.episodeQueue + queueIndex`，无需改动 `PlayerLaunchInput`）；`DetailScreen` 顶部工具栏新增「添加到播放列表」图标按钮，`PlaylistActionPanel` 弹窗（新建并添加 / 逐项添加或移除 / 错误重试，`PlaylistActionController` 注入 5 个可测试网络 lambda，并发解析各播放列表成员 `membershipEntryIds`），hero 区为合集/播放列表显示「播放全部」并在 `canShuffle` 时显示「随机播放」，新增合集/播放列表子项横向轨道（点击 `onOpenSimilar` 进入子项详情）。
  - `:app-shared`：`LibraryScreen(onShuffle)` 由 `AurefinApp.shuffleLibraryCallback` 实现：`scope.launch { withContext(Dispatchers.IO) { jellyfinClient.fetchShuffleItems(lib.id, 50) } }` → `buildShuffleLaunchRequest` → `openPlayAction(request)`。
  - 测试：`AurefinLocalStoreTest` 增 NAME_DESC / YEAR_ASC / RANDOM 回退用例（database 7）；`JellyfinSearchModelsTest` 覆盖 Playlist 归入合集（jellyfin 12）；`LibraryFilterStateTest`（4：切换计数/双通道路由矩阵/状态派生/本地排序与标签）、`LibraryScreenRenderTest`（2：筛选面板 + 媒体库页面无头渲染，library 6）；`PlaybackQueueBuilderTest`（5：电影+单集队列、shuffle 集合、空结果、合集子项队列、标题格式）、`PlaylistActionControllerTest`（2：成员解析/添加/移除/新建 + 各类失败）、`DetailDialogsRenderTest`（1：播放列表面板无头渲染，detail 8）。

### 4.5 Trickplay 进度条缩略图预览
- **协议**：解析 `BaseItemDto.trickplay`（`width`、`height`、`tileWidth`、`tileHeight`、`interval`），构建带多版本标识的雪碧图 URL `/Videos/{itemId}/Trickplay/{width}/{tileIndex}.jpg?mediaSourceId={mediaSourceId}`，并复用带鉴权头的 Coil `OkHttpClient` 拉取。
- **渲染与内存控制**：
  - 新增 `TrickplayTileCache`（有界 LRU，最多缓存 6–8 张雪碧图，退出播放页立即清理）。
  - 在 `ExpressiveSeekBar.kt` 悬停、触控拖动或 TV 方向键快进时，按 `positionMs / interval` 计算对应雪碧图与 `(row, col)` 裁剪框并渲染在时间气泡上方。
- **实施状态（Batch 4 已完成）**：
  - `:core:jellyfin`：新增 `JellyfinTrickplayModels.kt`（`JellyfinTrickplayInfo`、`JellyfinTrickplayFrame`、`JellyfinTrickplayResolver`），按当前 `mediaSourceId` 匹配并优先选择最接近 `320px` 的宽度档位，挂载到 `JellyfinPlaybackPlan.trickplay` 并附 `trickplayTileUrl(tileIndex)`；`AurefinJellyfinClient.resolvePlaybackPlan` 内 `runCatching` 解析 `BaseItemDto.trickplay`（旧服务器无元数据不影响播放）。
  - `:core:image`：新增 `expect/actual` `decodeEncodedImageBitmap(ByteArray): ImageBitmap?`（`desktopMain` Skia `toComposeImageBitmap()`，`androidMain` `BitmapFactory.decodeByteArray(...).asImageBitmap()`）与 `TrickplayTileCache`（有界 LRU 上限 8 张、`inFlight` 并发去重、`generation` 防脏回写与 `clear()` 立即取消在途请求；复用共享 `AurefinImageLoaderFactory.sharedHttpClient`）。
  - `:feature:player`：`PlayerSessionController` 持有 `trickplayCache`，切集（`switchToQueueIndex`）、切换媒体源及退出（`stop`）时调用 `clear()`；`ExpressiveSeekBar` 在悬停/拖动气泡上方使用 `Canvas.drawImage(image, srcOffset, srcSize, dstOffset, dstSize)` 直接按 `(srcX, srcY)` 零拷贝裁剪绘制（无 `createBitmap`），无 Trickplay 元数据时平滑退化回纯文字气泡。
  - 测试：`JellyfinTrickplayModelsTest`（5：多版本/宽度匹配、缺失回退、跨瓦片坐标与边界钳制、非法元数据、URL 编码）、`TrickplayTileCacheTest`（3：LRU 淘汰、并发去重、`clear()` 清理与在途丢弃）；`core:jellyfin` 17、`core:image` 13、`./gradlew test allTests :app-android:assembleDebug` 全绿（共 126 项独立测试、0 失败）。

### 4.6 阶段二验收清单
- [x] 首页展示 Next Up，导航栏具备独立的「收藏」与「全局搜索」页面
  - 进度：Next Up 轨道与「收藏」聚合页（电影/剧集/单集分栏）Batch 1（§4.1），「全局搜索」页面 Batch 2（§4.2，Desktop `Ctrl+K` / `/`）均已完成；`./gradlew test allTests :app-android:assembleDebug` 103 测试 0 失败、APK 构建通过（真实服务器与模拟器交互未在自动化会话内实跑）。
- [x] 详情页演职员可点击进入作品页，支持多级返回栈
  - 进度：Batch 2（§4.3）完成：`Detail → Person → Detail` 覆盖层栈逐级返回与动画，ZH/EN/JA 文案齐全。
- [x] 媒体库支持全部新增排序、多维筛选、合集/播放列表浏览与 Shuffle 随机播放
  - 进度：Batch 3（§4.4）已完成（提交 `4e4fc78`）：8 种排序、6 类筛选、BoxSet/Playlist 详情子项与播放列表弹窗、媒体库与详情 Shuffle 队列；`./gradlew test allTests :app-android:assembleDebug` 118 测试 0 失败、APK 构建通过（真实服务器联调未在自动化会话内实跑）。
- [x] 播放器进度条支持 Trickplay 实时缩略图预览且无内存泄漏
  - 进度：Batch 4（§4.5）已完成：`JellyfinTrickplayInfo` 解析与纯函数定位、`TrickplayTileCache`（LRU 上限 8 + 并发去重 + `clear()` 世代保护）、`ExpressiveSeekBar` `Canvas.drawImage` 零 GC 裁剪渲染；`./gradlew test allTests :app-android:assembleDebug` 全绿（`core:jellyfin` 17 / `core:image` 13，126 项独立测试 0 失败，真实服务器联调未在自动化会话内实跑）。

---

## 5. 阶段三：P1 进阶功能（播放器微调与队列、多账号、库管理、离线同步）

### 5.1 播放器进阶控制与队列抽屉
- **控制器接口扩展（`:core:player-api`）**：
  - `setSubtitleDelay(seconds: Double)`（mpv: `sub-delay`）
  - `setSubtitleStyle(scale: Float, verticalPosition: Int, backgroundAlpha: Float)`（mpv: `sub-scale` / `sub-pos` / `sub-back-color`）
  - `setAspectRatioMode(mode: VideoAspectMode)`（`FIT` / `FILL` / `STRETCH` / `RATIO_16_9` / `RATIO_4_3` / `RATIO_21_9`）
- **UI 扩展（`PlayerTrackDrawer.kt`）**：
  - 新增「**章节**」与「**待播队列**」Tab，支持直接点击跳转章节或切集。
  - 字幕区块新增延迟微调（`±0.1s`）、样式预设和「**加载本地字幕**」入口（Desktop 调系统文件选择器，Android 调 SAF `OpenDocument`，接入 `addExternalSubtitle`）。
  - 偏好设置持久化至 `PlayerPreferences`。
- **实施状态（阶段三 Batch 1 已完成）**：
  - `:core:player-api`：新增 `VideoAspectMode`（6 种比例 + `mpvKeepAspect` / `mpvAspectOverride` / `mpvPanscan`）、`SubtitleStyle`（`normalized()` / `toMpvBackColor()` / `STANDARD` / `LARGE` / `BOXED`），扩展 `PlayerEngineState` 与 `AurefinPlayerController`（含默认 no-op 与 `StubPlayerController` 实现）。
  - `:core:player-mpv`：`LibMpvPlayerController` 接入 `sub-delay` / `sub-scale` / `sub-pos` / `sub-back-color` / `keepaspect` / `video-aspect-override` / `panscan`，并在 `initializeContextLocked` 启动时恢复已保存偏好。
  - `:core:database`：`PlayerPreferences` 与 `AurefinLocalStore` 新增并持久化 `subtitleDelaySeconds`、`subtitleScale`、`subtitleVerticalPosition`、`subtitleBackgroundAlpha`、`aspectRatioModeCode`。
  - `:feature:player`：`PlayerDrawerTab` 新增 `CHAPTERS` / `QUEUE`；新增 `expect/actual` `pickLocalSubtitleFile()`（Desktop Swing `FileDialog`，Android 占位返回 `null` 待阶段四接 SAF `OpenDocument`）；`PlayerTrackDrawer` 增加「章节」「队列」Tab、字幕延迟 `±0.1s`/重置、3 套样式预设、「加载本地字幕」与「画面比例」芯片组；`PlayerSessionController` 接线并在启动时回放偏好。
  - 测试：`PlayerAdvancedControlsTest`（3：比例映射、字幕样式归一化与 hex、`StubPlayerController` 状态更新），`AurefinLocalStoreTest` 扩展新偏好读写断言；`./gradlew test allTests :app-android:assembleDebug` 全绿（累计 129 项独立测试、0 失败）。

### 5.2 多账号 / 多服务器切换与 PIN 锁
- **数据层（含 Schema 迁移）**：
  - 现有 `Aurefin.sq` 中的 `server_session` 表当前主键仅为 `server_id`，无法保存同一服务器下的多个用户。需新增 SQLDelight 迁移脚本，将主键升级为复合主键 `PRIMARY KEY (server_id, user_id)`（或独立 `session_id`），并同步增加可选的 `pin_hash`（本地哈希存储，不存明文）与超时锁定配置。
  - 在 `AurefinLocalStore` 中补齐 `observeAllSessions()`、`switchActiveSession(serverId, userId)`、按 `(serverId, userId)` 删除会话的 `removeSession(...)`。
- **界面**：导航栏底部账号区支持快速切换服务器/用户或新增账号；启用 PIN 锁的账号在冷启动或后台超时返回时弹出解锁键盘（同时兼容键鼠、触控和 TV 方向键）。
- **实施状态（阶段三 Batch 2 已完成）**：
  - `:core:database`：新增 SQLDelight 迁移脚本 `1.sqm` 将 `server_session` 升级为复合主键 `PRIMARY KEY (server_id, user_id)` 并增 `pin_hash`、`pin_lock_timeout_minutes`（同步更新 `Aurefin.sq`）；Desktop `AurefinDatabaseFactory` 补齐 `PRAGMA user_version` 与 `sqlite_master` 检查，支持全新库 `Schema.create` 与老库（`user_version = 0` 且已有 `server_session`）`Schema.migrate(..., 1, Schema.version)`；新增 `SessionPinHasher`（`SecureRandom` 16-byte 盐 + SHA-256，`saltHex:hashHex`，恒定时间比对）；`AurefinLocalStore` 补齐 `observeAllSessions()`、`getAllSessions()`、`switchActiveSession(serverId, userId)`、`removeSession(serverId, userId)`、`updateSessionPin(...)`。
  - `:feature:login`：`LoginScreen` 新增可选 `onCancel` 参数支持「新增账号 / 服务器」模式随时返回不覆盖既有会话。
  - `:app-shared`：新增 `SessionAccountDialogs.kt`（`AccountSwitcherDialog`、`PinSetupDialog`、`PinUnlockOverlay` — 支持物理键盘数字/退格/回车、触控数字键与 D-Pad 焦点）；导航栏底部新增账号切换按钮并接线至 `AurefinApp`（含冷启动/切换账号 PIN 门控、`baseTab`/`settingsVisited` 等状态按 `(serverId, userId)` 隔离）。
  - 测试：`SessionPinHasherTest`（2：随机盐/格式/正确与错误校验/非法串拒绝）、`ServerSessionMigrationTest`（1：手工建老版单主键 `user_version=0` 库并插入数据 → 工厂打开验证迁移成功、老数据完整保留、同服双用户共存、PIN 锁/切换/移除与 `user_version` 升级）；`core:database` 10/10 全绿，全仓 `./gradlew test allTests :app-android:assembleDebug` **132 项独立测试、0 失败**。

### 5.3 媒体库管理与元数据刷新/编辑
- **权限门控**：基于 Jellyfin 用户 `Policy.isAdministrator`，仅对管理员展示管理入口。
- **协议与界面**：
  - `refreshItemMetadata(itemId, mode)`（扫描缺失 / 全部替换 / 含图片）
  - `triggerLibraryScan()`（全库扫描）
  - `updateItemMetadata(itemId, patch)`（编辑标题、原名、简介、年份、分级、标签）
  - `deleteItem(itemId)`（二次确认弹窗防误删）
- **实施状态（阶段三 Batch 3 已完成）**：
  - `:core:jellyfin`：新增 `JellyfinAdminModels.kt`（`JellyfinMetadataRefreshMode` 3 档、`JellyfinMetadataPatch`、`JellyfinMetadataSnapshot`、`mergeMetadataPatch`、`JellyfinAdminGateCache`）；`AurefinJellyfinClient` 新增 `fetchCurrentUserIsAdministrator()`（按 `(serverUrl, userId)` 缓存并在切换/登出时清理）、`refreshItemMetadata`（`api.libraryApi.refreshItem`）、`triggerLibraryScan`（`api.libraryApi.refreshLibrary`）、`updateItemMetadata`（先拉取完整 `BaseItemDto` 再通过 `copy(...)` 只覆盖非空修改字段后提交 `api.itemUpdateApi.updateItem`）、`deleteItem`（`api.libraryApi.deleteItem`）。
  - `:feature:detail`：新增 `DetailAdminDialogs.kt`（`RefreshMetadataDialog` / `EditMetadataDialog` / `DeleteItemConfirmDialog`），`DetailScreen` 仅管理员可见「管理」菜单（刷新元数据 3 档、编辑元数据仅提交变更字段、删除强制二次确认弹窗并在成功后退出详情页）。
  - `:feature:settings`：`AurefinSettingsScreen` 服务器页仅管理员可见「媒体库管理（管理员）」卡片与「扫描全部媒体库」按钮及反馈状态。
  - `:app-shared`：`AurefinApp` 在会话激活/切换时查询 `fetchCurrentUserIsAdministrator()` 并接线到 `AurefinSettingsScreen` 与 `DetailScreen`。
  - 测试：`JellyfinAdminModelsTest`（3：局部合并保留未修改字段及非编辑字段、空 patch 无变更、`JellyfinAdminGateCache` 按会话隔离与清理）；`core:jellyfin` 20/20，全仓 `./gradlew test allTests :app-android:assembleDebug` **135 项独立测试、0 失败**。

### 5.4 离线下载与进度双向同步（`:feature:downloads`）
- **数据库新增表（`Aurefin.sq`）**：
  - `offline_downloads`：`item_id`、`server_id`、`user_id`、`series_id`、`season_id`、`status`、`progress`、`file_size_bytes`、`local_media_path`、`local_subtitle_paths_json`、`media_source_json`、`chapters_json`、`segments_json`、`created_at`
  - `pending_playback_sync`：缓存离线观看产生的播放进度、已看状态与收藏变更队列（按 `server_id` + `user_id` 隔离）
- **平台下载执行器（`expect/actual`）**：
  - **Desktop**：协程断点续传（`Range` header）写入自定义本地缓存目录，下载原画流（`/Items/{id}/Download`）及外挂字幕。
  - **Android 平板**：`WorkManager` + 前台通知服务后台下载（声明 `foregroundServiceType="dataSync"` 与 `FOREGROUND_SERVICE_DATA_SYNC` 权限以符合 `targetSdk 36`），支持仅 Wi-Fi 开关与基于 `file_size_bytes` 的存储空间上限控制。
- **离线播放与重连回放**：断网或进入离线库时直接加载本地媒体与元数据；`ServerAddressManager` 探测到服务器恢复可达后自动按时间戳回放 `pending_playback_sync`。
- **实施状态（阶段三 Batch 4 已完成）**：
  - `:core:database`：新增 `2.sqm`（v2 → v3 迁移，保留既有 `server_session`），同步更新 `Aurefin.sq`、`DatabaseModels.kt`、`AurefinLocalStore.kt`（`offline_downloads` CRUD / `totalOfflineStorageBytes`、`pending_playback_sync` 入队 / 按 `recorded_at ASC` 读取 / 删除）。
  - `:feature:downloads`：新建 KMP 模块（已注册 `settings.gradle.kts` 与 `app-shared/build.gradle.kts`），包含 `OfflineDownloadManager`（单条/整季入队、存储上限校验、暂停/移除清理 `.part`）、`ResumableDownloadEngine`（HTTP `Range: bytes=<offset>-` 断点续传与 `206` 拼接 / 原子重命名）、`OfflineSyncReplayer`（按 `recorded_at ASC` 回放，仅成功项出队）、`DownloadsScreen`（队列/已下载/存储统计/手动同步）及 Android `WorkManager` `AndroidOfflineDownloadWorker`（`NetworkType.UNMETERED` 仅 Wi-Fi 约束）。
  - `app-android/src/main/AndroidManifest.xml`：声明 `POST_NOTIFICATIONS`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_DATA_SYNC` 及 `SystemForegroundService` `android:foregroundServiceType="dataSync"`。
  - `:app-shared` & `:feature:detail`：接入 `AppRoute.Downloads` 导航入口、`DetailScreen` 电影/单集「离线下载」按钮与 `DownloadsScreen` 手动同步回放（说明：`PlayerController` 本地离线直读与整季批量按钮待真实离线联调阶段继续细化）。
  - 测试：`OfflineSchemaMigrationTest`（1：v2 → v3 迁移保留会话与新表 CRUD）、`OfflineDownloadsTest`（3：存储预算与 URL、回放顺序与失败保留、`HttpServer` `206` `Range` 断点续传）；`core:database` 11/11、`feature:downloads` 3/3，全仓 `./gradlew test allTests :app-android:assembleDebug` **139 项独立测试、0 失败**。

### 5.5 阶段三验收清单
- [x] 播放器支持字幕延迟/样式、本地字幕加载、画面宽高比切换、章节与待播队列抽屉
  - 进度：阶段三 Batch 1（§5.1）已完成（Desktop 系统 `FileDialog` 选字幕已接线；Android SAF `OpenDocument` 待阶段四接入）；`./gradlew test allTests :app-android:assembleDebug` 全绿（129 项独立测试、0 失败）。
- [x] `server_session` 主键迁移完成且兼容老数据，支持多服务器/同服多账号无缝切换与可选 PIN 锁
  - 进度：阶段三 Batch 2（§5.2）已完成：`1.sqm` 迁移 + Desktop `AurefinDatabaseFactory` 版本迁移 + `SessionPinHasher` + 账号切换/PIN 设置/解锁键盘 UI；`core:database` 10/10，`./gradlew test allTests :app-android:assembleDebug` 132 项独立测试、0 失败。
- [x] 管理员可在详情页与服务器设置页刷新/编辑元数据及触发扫库
  - 进度：阶段三 Batch 3（§5.3）已完成：管理员门控 + 全量 DTO 合并防字段覆盖 + 详情页管理菜单/3 档刷新/编辑/二次确认删除 + 设置页全库扫描；`core:jellyfin` 20/20，`./gradlew test allTests :app-android:assembleDebug` 135 项独立测试、0 失败。
- [x] 支持单集/整季下载、离线播放与联网后观看进度自动同步
  - 进度：阶段三 Batch 4（§5.4）已完成：Schema v3（`2.sqm`）、`:feature:downloads` 模块（断点续传 + `WorkManager` `dataSync` 清单合规 + `OfflineSyncReplayer` + `DownloadsScreen`）、`DetailScreen` 下载入口；`core:database` 11/11、`feature:downloads` 3/3，全仓 `./gradlew test allTests :app-android:assembleDebug` **139 项独立测试、0 失败**（真实服务器/Android 模拟器联调及 `PlayerController` 纯离线直读待阶段四续接）。

---

## 6. 阶段四：Android 平板与 Android TV 专项适配

### 6.1 Android 双播放引擎与 `DeviceProfile` 策略（`:core:player-android` + `:core:jellyfin`）
在「设置 -> 播放」中提供引擎选择，并支持「检测到 ASS/SSA 字幕时自动切换 MPV」；同时在 `:core:jellyfin` 中按平台与当前引擎区分 `DeviceProfile` 协商，避免 Android 复用桌面 `libmpv` 全格式直出配置导致播放异常或误转码：
- **Media3 (ExoPlayer)（TV 默认首选）**：基于设备 `MediaCodecList` 与音频直通能力动态生成 `DeviceProfile`；原生支持 **HDR10 / Dolby Vision**、HDMI 音频直通（AC3 / EAC3 / DTS / TrueHD）、`Surface.setFrameRate` 自动帧率匹配，遥控器响应稳定。
- **`mpv-android`（番剧 / ASS 兜底与可选主力）**：提供完整 `libass` 特效字幕与全格式硬解（`hwdec=mediacodec-copy` / `gpu-next`），同步打包 **`armeabi-v7a` + `arm64-v8a`** 原生库并满足 16KB 页对齐；使用接近桌面端的直出 `DeviceProfile`，行为和参数与 `LibMpvPlayerController` 高度一致。

### 6.2 Android TV 10-foot UI 与 D-Pad 焦点系统
- **焦点视觉**：在 `InputMode.DPAD` 下移除鼠标悬停依赖，所有卡片与按钮提供 M3E 高对比度焦点描边（`3.dp` `primary`）+ `graphicsLayer` 轻量弹簧缩放（`1.04f`）。
- **防焦点丢失**：横向 `LazyRow` 与媒体库网格统一配置 `focusRestorer()`，确保从详情页返回时焦点精准恢复到原卡片；左侧 `NavigationRail` 默认折叠，左键展开、右键平滑回到内容区。
- **遥控器按键映射**：
  - `DPAD_CENTER` / `ENTER`：确认 / 播放暂停
  - `DPAD_LEFT` / `DPAD_RIGHT`：OSD 隐藏时直接快退/快进并唤起 Trickplay 预览
  - `MEDIA_PLAY_PAUSE` / `MEDIA_FAST_FORWARD` / `MEDIA_REWIND` / `MEDIA_NEXT` / `MEDIA_PREVIOUS`：透传至 `PlayerController`
  - `BACK`：关闭抽屉 → 隐藏 OSD → 退出播放
- **TV Manifest 配置**：声明 `LEANBACK_LAUNCHER`、`android:banner`，并将 `android.hardware.touchscreen` 与 `android.software.leanback` 均设为 `required="false"`，实现单一 APK 兼容平板与 TV。

### 6.3 Android 平板专属体验
- **手势控制**：扩展现有 `PlayerTouchGestureEngine`，接入左滑屏幕亮度（`WindowManager.LayoutParams.screenBrightness`）、右滑系统音量（`AudioManager`）、长按 2x 倍速、双指捏合切换铺满/原始比例。
- **系统集成**：支持 Android 画中画（PiP，附带播放/暂停与下一集 `RemoteAction`）、`Media3 MediaSession`（声明 `foregroundServiceType="mediaPlayback"`）通知栏与蓝牙耳机控制，以及基于 `WindowInsetsControllerCompat` 的 Edge-to-Edge 沉浸式全屏。

### 6.4 Android 低配 / 32-bit 设备性能红线
- 针对 **Android 13 32-bit（`armeabi-v7a`）** 及 2–3GB 内存的 Android TV 盒子，动态收紧内存预算：Coil 3 内存缓存上限降为 **32–48MB**（桌面 96MB），严格保持 `fillWidth` + `format=webp` 裁剪；`mpv-android` 在 32-bit 进程下收紧 `demuxer-max-bytes` / `demuxer-max-back-bytes`，防止虚拟地址空间耗尽触发 OOM。
- 全端禁止实时模糊与重阴影，坚持 M3E Tonal Surface 层级，确保低配 TV 盒子焦点滚动稳定 60fps。

### 6.5 阶段四验收清单
- [x] **代码与单测就绪**（待真机/模拟器冒烟）：Android TV 启动即进入 `InputMode.DPAD`、`Modifier.aurefinTvFocusable`（`3.dp` `primary` 描边 + `1.04f` 缩放）、`AurefinHorizontalShelf.focusGroup()`、遥控器按键分级处理、`tv_banner.xml` 矢量横幅（提交 `d337784`）
- [x] **代码与单测就绪**（待真机/模拟器冒烟）：`:core:player-android` Media3 `ExoPlayer` + `SurfaceView` + `Surface.setFrameRate` + `AndroidMediaCodecProbe` + `DeviceProfile` 按引擎协商 + 32-bit `mpv-android` 内存预算与优雅回退（提交 `287375a`）
- [x] **代码与单测就绪**（待真机/模拟器冒烟）：Android 平板沉浸式系统栏（`WindowInsetsControllerCompat`）、画中画 PiP（`[100/239, 239/100]` 防崩钳制 + `RemoteAction`）、`MediaSession` + `FOREGROUND_SERVICE_MEDIA_PLAYBACK`、SAF `OpenDocument` 本地字幕桥接、离线本地文件直读起播（`resolveOfflineMediaPath`）；`./gradlew test allTests :app-android:assembleDebug` **149 项独立测试、0 失败**（本机无 Android 模拟器与真实 Jellyfin 服务器，实机渲染/HDR/直通/手势仍需后续冒烟确认）
