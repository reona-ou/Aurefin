# Aurefin 跨平台内存占用优化方案（Windows & 低内存 Android）

> **适用范围**：Aurefin Kotlin Multiplatform（Windows x64 / ARM64 桌面端、Android 平板、低内存 / 32-bit Android TV）  
> **核心约束**：在不牺牲 60/120fps 列表滚动流畅度、`vo=gpu-next` 画质与页面切换响应速度的前提下，将整体内存占用降低 **25%–40%**，并为 2–3 GB RAM 低内存 Android 设备建立长期可控的内存防线。  
> **文档日期**：2026-12-28

---

## 1. 现状诊断：为什么当前 Windows 占用偏高、低内存 Android 存在隐患

在 Windows 任务管理器中，进程“内存（活动专用工作集）”同时包含 **JVM 堆 + Metaspace + JIT CodeCache + 全部堆外原生内存（Skia / Direct3D 12 / libmpv）**。当前代码库存在以下五处叠加来源：

| 模块 / 文件 | 当前配置与现象 | 对内存的实际影响 |
| :--- | :--- | :--- |
| `app-desktop/build.gradle.kts` (`aurefinPackagedJvmArgs`, `run-aurefin.bat`) | `-Xms128m -Xmx512m -XX:+UseZGC -XX:SoftMaxHeapSize=320m -XX:ZUncommitDelay=15` | ZGC 面向服务端低延迟，倾向逼近 `320m` 高水位才积极回收，且会**延迟触发 Skia `Bitmap` 的 `Cleaner` 堆外像素释放**。 |
| `app-desktop/.../Main.kt` & `build.gradle.kts` | `-Dskiko.renderApi=DIRECT3D`（Direct3D 12） | D3D12 驱动上下文、Skia Ganesh 纹理/字形缓存与高 DPI SwapChain 缓冲常驻约 **100–250 MB** 原生内存及共享显存映射。 |
| `core/image/.../AurefinImageLoaderFactory.kt` & `feature/*` | 桌面强缓存 `96 MB`、默认开启 `WeakMemoryCache`；首页预加载 16 海报 + 16 背景，媒体库预加载 24 海报，悬停预取 1280px 大图（单张 RGBA 解码 ~3.7 MB） | 淘汰位图在 GC 前仍被弱缓存保活，且 CPU 原生像素与 GPU 纹理短暂双份并存，实际占用远超 96 MB 标称上限。 |
| `core/player-mpv/.../LibMpvPlayerController.kt` & `app-desktop/.../AppContainer.kt` | 启动 2.85s 后主动预热 `libmpv-2.dll`；播放时 `demuxer-max-bytes=96MiB` + `demuxer-max-back-bytes=24MiB`（120 MiB）+ `vo=gpu-next` + `d3d11` | 播放期间与 UI 图片缓存同时叠加推高峰值；退出后 Windows CRT 堆与 D3D11 驱动不会立即将空闲页全量归还系统。 |
| `app-shared/.../AurefinApp.kt`、`app-android/...`、`core/player-android/.../Media3PlayerController.kt` | `MAX_WARM_LIBRARIES = 3`、`DetailPrefetchCache`（24 条）、`TrickplayTileCache`（8 张）全局硬编码；Android 侧未配置自定义 Media3 `LoadControl`，且未覆写 `Application.onTrimMemory()` | 2–3 GB RAM 或 32-bit `armeabi-v7a` Android TV 盒子播放高码率片源或后台切换时，存在 OOM / LMK 杀进程风险。 |

---

## 2. 总体架构：统一内存分级模型（`AurefinMemoryProfile`）

不再在各业务模块中散落平台特判，而是在共享层引入统一的 **`AurefinMemoryTier`** 与 **`AurefinMemoryProfile`**，由平台容器（`AppContainer` / `AndroidAppContainer`）在启动时计算并注入。

### 2.1 分级判定规则

- **`LOW`**（低内存 / 32-bit 紧凑档）：
  - Android：`!Process.is64Bit()`（32-bit `armeabi-v7a`）或 `ActivityManager.isLowRamDevice` 或 `memoryClass <= 192` 或系统总内存 ≤ 3 GB。
  - Windows：系统总物理内存 ≤ 8 GB（可选保底判定）。
- **`STANDARD`**（主流移动 / 平板档）：
  - Android：64-bit 平板 / 电视（> 3 GB RAM）。
- **`DESKTOP`**（Windows 桌面标准档）：
  - Windows x64 / ARM64（> 8 GB RAM）。

### 2.2 分级预算矩阵

| 预算维度 | `LOW`（低内存 Android） | `STANDARD`（64-bit 平板） | `DESKTOP`（Windows） | 零性能损耗保障 |
| :--- | :--- | :--- | :--- | :--- |
| Coil 强内存缓存 | **32 MB** | **56 MB** | **64 MB** | 512 MB 磁盘缓存保持不变，本地 SSD/UFS 命中毫秒级 |
| Coil `weakMemoryCache` | **关闭** | **关闭** | **关闭** | 热图全部由强 LRU 覆盖，关闭弱缓存消除堆外滞留 |
| 图片解码格式 / Backdrop 最大宽 | `RGB_565` / `≤ 960px` | 默认 / `≤ 1280px` | 默认 / `≤ 1280px` | 无透明通道海报/背景图肉眼无差，解码内存直接减半 |
| 首页预加载（海报 / 背景） | `8` / `4` | `16` / `8` | `16` / `8` | 覆盖首屏及下一屏视口，滚动不闪白 |
| 媒体库预加载（海报） | `12` | `20` | `24` | 保持视口前方缓冲，不拉爆 LRU |
| `MAX_WARM_LIBRARIES` | **1** | **2** | **3** | 避免后台媒体库列表长期占内存 |
| `DetailPrefetchCache` 上限 | **8 条**（禁用悬停大图预取） | **16 条** | **24 条** | 保留近期返回零网络请求体验 |
| `TrickplayTileCache` 上限 | **4 张** | **6 张** | **8 张** | 拖动进度条前后邻近雪碧图仍命中 |
| 播放器缓冲上限 | Media3 **32 MB** | Media3 **64 MB** | libmpv **48 + 12 MiB** | 局域网 60 Mbps 4K Remux 仍有 ~6–8 秒前置缓冲 |

---

## 3. 跨平台共享层优化（`:core:image` & `:app-shared`）

### 3.1 Coil 3 管线改造（`core/image`）
- **文件**：`core/image/src/jvmCommonMain/kotlin/dev/aurefin/core/image/AurefinImageLoaderFactory.kt`
  - 新增 `enableWeakMemoryCache: Boolean = false` 参数，默认关闭 `weakMemoryCacheEnabled(false)`，避免 Skia/Android 淘汰位图等待 GC 才释放原生内存。
  - 桌面端默认 `MEMORY_CACHE_MAX_BYTES` 从 `96 MB` 下调至 `64 MB`（`AurefinImageLoaderFactory.desktop.kt` 与 `AurefinMemoryProfile` 对齐）。
- **文件**：`core/image/src/commonMain/kotlin/dev/aurefin/core/image/JellyfinImageUrlBuilder.kt` & `AurefinAsyncImage.kt`
  - 为 `computeFillWidth` / `backdropUrl` / `AurefinBackdropImage` 支持传入 `maxBackdropWidthPx`（`LOW` 档传 `960`，其余 `1280`）。
  - Android 侧在 `LOW` 档对不透明海报与背景图启用 `allowRgb565(true)`（需确保仅用于无 Alpha 通道图片，Logo 等透明图保持 `ARGB_8888`）。

### 3.2 播放态“让路”机制（削峰核心，零体感影响）
- **文件**：`app-shared/src/jvmCommonMain/kotlin/dev/aurefin/shared/AurefinApp.kt`
  - 进入全屏 `PlayerScreen` 时：
    1. 立即调用 `SingletonImageLoader.get(platformContext).memoryCache?.clear()`，将 UI 图片内存让给视频硬解帧与解复用缓冲。
    2. 清理过期或非当前媒体的 `TrickplayTileCache`。
  - 退出播放返回详情页/首页时，封面与背景图直接命中 512 MB 本地磁盘缓存，视觉上无感知延迟。

### 3.3 统一内存压力响应通道（`MemoryTrimLevel`）
- 在 `AurefinAppContainer`（`app-shared/src/jvmCommonMain/kotlin/dev/aurefin/shared/AurefinAppContainer.kt`）定义：
  - `val memoryProfile: AurefinMemoryProfile`
  - 统一触发器 `onMemoryTrim(level: MemoryTrimLevel)`（`MODERATE` / `BACKGROUND` / `CRITICAL`）：
    - **`MODERATE`**：裁剪 `DetailPrefetchCache` 至一半并淘汰非当前 `LibraryController`。
    - **`BACKGROUND` / `CRITICAL`**：清空 Coil 内存缓存、清空 `TrickplayTileCache`、保留当前活动库之外的全部 `LibraryController` 取消任务并移除。

---

## 4. Windows 桌面端专项优化（`:app-desktop` & `:core:player-mpv`）

### 4.1 JVM GC 从 ZGC 切换为调优 G1GC + 紧凑对象头
- **文件**：`app-desktop/build.gradle.kts`（同时更新 `aurefinPackagedJvmArgs`、`run-aurefin.bat` 与 `build-aot-cache.bat`）
- **目标参数**：
  ```text
  -Xms64m
  -Xmx384m
  -XX:+UseG1GC
  -XX:MaxGCPauseMillis=20
  -XX:G1PeriodicGCInterval=30000
  -XX:MinHeapFreeRatio=15
  -XX:MaxHeapFreeRatio=30
  -XX:+UseCompactObjectHeaders
  ```
- **收益与性能说明**：
  - 消除 ZGC 在小堆桌面应用上的元数据放大和高水位滞留，预计单此项节省 **80–180 MB**。
  - `MaxGCPauseMillis=20` 将前台停顿控制在单帧级别，不破坏 60/120fps 列表滚动与 OSD 动画。
  - `G1PeriodicGCInterval=30000` 仅在空闲周期触发回收并归还堆内存给 Windows，同时更快唤醒 Skia 堆外位图回收。
  - `-XX:+UseCompactObjectHeaders`（JDK 25 正式特性）可压缩 Kotlin/Compose 大量小对象的对象头占用（需确认 AOT 缓存训练脚本使用完全一致的参数，避免 AOT Cache 失效）。

### 4.2 窗口最小化后台静默瘦身
- **文件**：`app-desktop/src/main/kotlin/dev/aurefin/desktop/Main.kt`
  - 为 AWT `window` 注册 `WindowStateListener`：当窗口进入 `Frame.ICONIFIED`（最小化）且当前未处于视频播放状态时，启动 10 秒防抖协程；若 10 秒后仍最小化，则触发 `onMemoryTrim(BACKGROUND)`，让后台挂机内存自然回落。

### 4.3 `libmpv` 缓冲与预热策略调优
- **文件**：`core/player-mpv/src/main/kotlin/dev/aurefin/core/player/LibMpvPlayerController.kt`
  - `demuxer-max-bytes`：`96MiB` → **`48MiB`**（或由 `AurefinMemoryProfile` 传入）。
  - `demuxer-max-back-bytes`：`24MiB` → **`12MiB`**。
  - 局域网 Jellyfin 播放峰值稳定硬省 **50–60 MB**，且不影响 4K Remux 拖动流畅度。
- **文件**：`app-desktop/src/main/kotlin/dev/aurefin/desktop/AppContainer.kt`
  - `warmUpAsync()` 中延迟 2.85s 预加载 `playerController`（`libmpv-2.dll`）改为按内存条件开启（例如仅在 `DESKTOP` 档位且总内存 ≥ 16 GB 时预热；低内存机器改为首次进入播放页时按需加载，避免纯浏览场景多占 20–40 MB 原生模块内存）。

---

## 5. 低内存 Android 专项优化（`:app-android` & `:core:player-android`）

### 5.1 为 `Media3PlayerController` 补齐显式 `DefaultLoadControl`
- **文件**：`core/player-android/src/main/kotlin/dev/aurefin/core/player/android/Media3PlayerController.kt`
  - 当前未配置自定义 `LoadControl`，ExoPlayer 默认缓冲在 2–3 GB RAM 设备播放高码率 MKV/4K 时容易触发系统 OOM/LMK。
  - 根据 `AurefinMemoryProfile` 显式构造 `DefaultLoadControl`：
    - **`LOW` 档**：`targetBufferBytes = 32 * 1024 * 1024`、`minBufferMs = 15_000`、`maxBufferMs = 30_000`、`bufferForPlaybackMs = 2_000`、`bufferForPlaybackAfterRebufferMs = 4_000`、`prioritizeTimeOverSizeThresholds = false`。
    - **`STANDARD` 档**：`targetBufferBytes = 64 * 1024 * 1024`、`minBufferMs = 20_000`、`maxBufferMs = 45_000`、`prioritizeTimeOverSizeThresholds = false`。

### 5.2 接入 `Application.onTrimMemory(level)`
- **文件**：`app-android/src/main/kotlin/dev/aurefin/android/AurefinAndroidApplication.kt`
  - 覆写 `onTrimMemory(level: Int)` 与 `onLowMemory()`：
    - `TRIM_MEMORY_RUNNING_MODERATE` / `TRIM_MEMORY_RUNNING_LOW` → `MODERATE`
    - `TRIM_MEMORY_UI_HIDDEN` / `TRIM_MEMORY_BACKGROUND` → `BACKGROUND`
    - `TRIM_MEMORY_RUNNING_CRITICAL` / `TRIM_MEMORY_COMPLETE` → `CRITICAL`
  - 将回收信号同步分发给 Coil `MemoryCache` 与当前活跃的 `AurefinApp` 共享状态控制器。

### 5.3 未来 `mpv-android` 引擎的 32-bit 预算预留
- 后续集成 `mpv-android` `.so` 时，直接复用 `AurefinMemoryProfile`：
  - `LOW` 档强制下发 `demuxer-max-bytes=24MiB`、`demuxer-max-back-bytes=8MiB`、`vd-lavc-threads=2`。

---

## 6. 分阶段实施路线图

### Phase 1：基础预算与止血（低风险、收益最高）
- [x] 在 `:core:image`（`commonMain`）新增 `AurefinMemoryTier`、`AurefinMemoryProfile`、`MemoryTrimLevel`（含单元测试 `AurefinMemoryProfileTest`）。
- [x] 更新 `app-desktop/build.gradle.kts`（`aurefinPackagedJvmArgs`、`run-aurefin.bat`、`build-aot-cache.bat`）切换为调优 G1GC + `-XX:+UseCompactObjectHeaders`。
- [x] 更新 `AurefinImageLoaderFactory.kt`：默认关闭 `weakReferencesEnabled(false)`，桌面端默认强缓存调整为 `64 MB`。
- [x] 更新 `LibMpvPlayerController.kt`：`demuxer-max-bytes=48MiB`、`demuxer-max-back-bytes=12MiB`（由 `AppContainer.memoryProfile` 注入）。
- [x] 更新 `Media3PlayerController.kt` & `AndroidAppContainer.kt`：注入按 `AurefinMemoryProfile` 分级的 `DefaultLoadControl`。

### Phase 2：生命周期联动与按档位裁剪
- [x] 在 `AurefinApp.kt` 中将 `MAX_WARM_LIBRARIES`、`DetailPrefetchCache`、`TrickplayTileCache`、`HomeScreen`/`LibraryScreen` 预加载上限全部接入 `AurefinMemoryProfile`（含 `LocalAurefinMemoryProfile`）。
- [x] 实现“进入全屏 `PlayerScreen` 自动清理 Coil 内存缓存”机制。
- [x] 在 `Main.kt` 接入窗口最小化 10 秒防抖回收钩子；在 `AppContainer.kt` 按物理内存（≥16 GiB）条件控制 `libmpv` 预热。
- [x] 在 `AurefinAndroidApplication.kt` 覆写 `onTrimMemory()` / `onLowMemory()` 并接通共享层 `memoryTrimEvents` 回收。
- [x] 在 Android `LOW` 档启用不透明图片 `RGB_565`（`PlatformImageMemoryProfile.android.kt`）与 `960px` Backdrop 上限。

### Phase 3：实测验收与回归基准
- [x] 运行全量单元测试与构建：`./gradlew test allTests :app-android:assembleDebug`（78 个套件 / 222 个测试全通过，Android Debug APK 与 Windows 0.2.0 MSI 均成功产出）。
- [ ] Windows 端开启 `-XX:NativeMemoryTracking=summary` 与 `-Daurefin.debug.perf=true`，采集对比数据。
- [ ] Android 端（模拟器或目标平板/TV）使用 `adb shell dumpsys meminfo` 采集峰值与回落数据。

---

## 7. 预期收益与验收标准

### 7.1 Windows 预期改善（估算范围）

| 观测节点 | 优化前典型值 | 优化后目标值 | 验收红线 |
| :--- | :--- | :--- | :--- |
| 浏览片库（活跃） | 500–700 MB | **320–450 MB** | EDT Stall Watchdog 无新增 >24ms 掉帧 |
| 浏览后静置 1 分钟 | 450–650 MB | **260–360 MB** | 定期 GC 后工作集可见回落 |
| 4K/1080p 播放峰值 | 800 MB–1.1 GB | **550–750 MB** | 连续拖动进度条无卡顿、无缓冲断流 |
| 退出播放静置 1 分钟 | 500–800 MB | **300–420 MB** | 多次进出播放页无持续阶梯式上涨 |

### 7.2 基准采集命令参考

**Windows（JVM + 原生内存分布）**：
```powershell
# 1. 临时附加 -XX:NativeMemoryTracking=summary 启动后查看分项占用
jcmd <PID> VM.native_memory summary

# 2. 查看系统工作集与私有内存（MB）
Get-Process -Name Aurefin,java,javaw -ErrorAction SilentlyContinue |
  Select-Object ProcessName, Id,
    @{N='WorkingSetMB';E={[math]::Round($_.WorkingSet64/1MB,1)}},
    @{N='PrivateMB';E={[math]::Round($_.PrivateMemorySize64/1MB,1)}}
```

**Android（Java / Native / Graphics 分项）**：
```bash
adb shell dumpsys meminfo <aurefin_package_name>
```
