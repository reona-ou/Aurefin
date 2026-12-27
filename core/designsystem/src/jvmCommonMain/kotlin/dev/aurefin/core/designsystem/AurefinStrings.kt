package dev.aurefin.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

enum class AppLanguage(
    val storageValue: String,
    val nativeLabel: String,
    val locale: Locale,
) {
    ZH_CN("zh-CN", "简体中文", Locale.SIMPLIFIED_CHINESE),
    EN("en", "English", Locale.ENGLISH),
    JA("ja", "日本語", Locale.JAPANESE);

    val strings: AurefinStrings
        get() = when (this) {
            ZH_CN -> ZhCnStrings
            EN -> EnStrings
            JA -> JaStrings
        }

    companion object {
        fun fromStorage(raw: String?, fallback: AppLanguage = detectSystemDefault()): AppLanguage {
            if (raw.isNullOrBlank()) return fallback
            return entries.firstOrNull { it.storageValue.equals(raw.trim(), ignoreCase = true) } ?: fallback
        }

        fun detectSystemDefault(locale: Locale = Locale.getDefault()): AppLanguage {
            val lang = locale.language.lowercase(Locale.ROOT)
            return when {
                lang.startsWith("zh") -> ZH_CN
                lang.startsWith("ja") -> JA
                else -> EN
            }
        }
    }
}

@Immutable
data class AurefinStrings(
    // Navigation & shell
    val navHome: String,
    val navFavorites: String,
    val navSettings: String,
    val navSettingsWithUpdate: String,
    val navCollapseRail: String,
    val navExpandRail: String,
    val signOut: String,
    val back: String,
    val close: String,
    val cancel: String,
    val retry: String,
    val refresh: String,

    // Appearance / Touch / Language enums
    val appearanceSystem: String,
    val appearanceDark: String,
    val appearanceLight: String,
    val touchModeSystem: String,
    val touchModeOn: String,
    val touchModeOff: String,

    // Settings header & tabs
    val settingsTitle: String,
    val settingsSubtitle: String,
    val settingsTabGeneral: String,
    val settingsTabPlayback: String,
    val settingsTabServer: String,
    val settingsTabAbout: String,

    // Settings - General
    val settingsAppearanceTitle: String,
    val settingsAppearanceSubtitle: String,
    val settingsLanguageTitle: String,
    val settingsLanguageSubtitle: String,
    val settingsTouchModeTitle: String,
    val settingsTouchModeSubtitle: String,
    val settingsReduceMotionTitle: String,
    val settingsReduceMotionSubtitle: String,
    val settingsRailExpandedTitle: String,
    val settingsRailExpandedSubtitle: String,

    // Settings - Playback
    val settingsPlaybackIntro: String,
    val settingsAutoSkipIntroTitle: String,
    val settingsAutoSkipIntroSubtitle: String,
    val settingsAutoSkipOutroTitle: String,
    val settingsAutoSkipOutroSubtitle: String,
    val settingsAutoPlayNextTitle: String,
    val settingsAutoPlayNextSubtitle: String,

    // Settings - Server
    val settingsServerEmptyHint: String,
    val settingsServerAutoSwitchTitle: String,
    val settingsServerAutoSwitchSubtitle: String,
    val settingsServerProbeBest: String,
    val settingsServerProbing: String,
    val settingsServerAddressListTitle: String,
    val settingsServerAddressListHint: String,
    val settingsServerAddTitle: String,
    val settingsServerAddSubtitle: String,
    val settingsServerLabelField: String,
    val settingsServerLabelPlaceholder: String,
    val settingsServerUrlField: String,
    val settingsServerAddButton: String,
    val settingsServerMoveUp: String,
    val settingsServerMoveDown: String,
    val settingsServerDelete: String,

    // Settings - About & Update
    val settingsAppTagline: String,
    val settingsRuntimeLabel: String,
    val settingsGraphicsLabel: String,
    val settingsHwDecodeLabel: String,
    val settingsHwDecodePending: String,
    val settingsMpvUnloaded: String,
    val settingsOnlineUpdateTitle: String,
    val settingsCheckUpdate: String,
    val settingsCheckingUpdate: String,
    val settingsUpdateIdleHint: String,
    val settingsUpdateNotConfigured: String,
    val settingsUpdateUpToDate: String, // format with version
    val settingsUpdateFailedPrefix: String,
    val settingsUpdateAvailablePrefix: String,
    val settingsUpdateDownloadInstall: String,
    val settingsUpdateDownloading: String, // format with percent
    val settingsUpdateLaunchInstaller: String,
    val settingsUpdateOpenReleasePage: String,

    // Login
    val loginTagline: String,
    val loginServerUrlLabel: String,
    val loginServerUrlPlaceholder: String,
    val loginUsernameLabel: String,
    val loginPasswordLabel: String,
    val loginPasswordPlaceholder: String,
    val loginSubmit: String,
    val loginSubmitting: String,

    // Home
    val homeContinueWatching: String,
    val homeNextUp: String,
    val homeRecentlyAdded: String,
    val homeEmptyTitle: String,
    val homeEmptySubtitle: String,

    // Favorites
    val favoritesTitle: String,
    val favoritesSubtitle: String,
    val favoritesTabMovies: String,
    val favoritesTabSeries: String,
    val favoritesTabEpisodes: String,
    val favoritesEmptyMovies: String,
    val favoritesEmptySeries: String,
    val favoritesEmptyEpisodes: String,
    val favoritesRefresh: String,

    // Library
    val librarySearchPlaceholder: String,
    val libraryEmptyTitle: String,
    val libraryEmptySubtitle: String,

    // Detail
    val detailPlay: String,
    val detailResume: String,
    val detailEpisodes: String,
    val detailOverview: String,
    val detailCast: String,

    // Player & Shortcuts
    val playerShortcutsTitle: String,
    val playerShortcutsEscClose: String,
    val shortcutPlayPause: String,
    val shortcutSeek: String,
    val shortcutVolume: String,
    val shortcutMute: String,
    val shortcutFullscreen: String,
    val shortcutSpeed: String,
    val shortcutTracks: String,
    val shortcutSubtitles: String,
    val shortcutNextPrev: String,
    val shortcutSkipOrNext: String,
    val shortcutStats: String,
    val shortcutHelp: String,
    val shortcutEsc: String,
)

val ZhCnStrings = AurefinStrings(
    navHome = "首页",
    navFavorites = "收藏",
    navSettings = "设置",
    navSettingsWithUpdate = "设置（有可用更新）",
    navCollapseRail = "收起侧边栏",
    navExpandRail = "展开侧边栏",
    signOut = "退出当前账号",
    back = "返回",
    close = "关闭",
    cancel = "取消",
    retry = "重试",
    refresh = "刷新",

    appearanceSystem = "跟随系统",
    appearanceDark = "深色模式",
    appearanceLight = "浅色模式",
    touchModeSystem = "跟随系统",
    touchModeOn = "始终开启",
    touchModeOff = "始终关闭",

    settingsTitle = "设置",
    settingsSubtitle = "个性化外观与播放偏好 · 更改自动保存到本地",
    settingsTabGeneral = "通用",
    settingsTabPlayback = "播放",
    settingsTabServer = "服务器",
    settingsTabAbout = "关于",

    settingsAppearanceTitle = "外观模式",
    settingsAppearanceSubtitle = "默认自动跟随 Windows 系统深浅色主题，也可固定为深色或浅色",
    settingsLanguageTitle = "显示语言",
    settingsLanguageSubtitle = "在简体中文、English 与日本語之间即时切换，更改自动保存到本地",
    settingsTouchModeTitle = "播放器平板模式",
    settingsTouchModeSubtitle = "默认自动跟随 Windows 11 平板形态，仅切换播放器触控手势与 OSD 交互（其余页面统一兼容键鼠与触控）",
    settingsReduceMotionTitle = "减少动态效果",
    settingsReduceMotionSubtitle = "仅保留淡入淡出，关闭缩放、位移和弹性过冲（无障碍友好）",
    settingsRailExpandedTitle = "默认展开左侧导航栏",
    settingsRailExpandedSubtitle = "开启显示完整标签，关闭收起为紧凑图标栏（立即生效并保存）",

    settingsPlaybackIntro = "与播放器「播放设置」面板共用同一份本地配置，对之后启动的播放会话生效。",
    settingsAutoSkipIntroTitle = "自动跳过片头",
    settingsAutoSkipIntroSubtitle = "识别到 Jellyfin MediaSegments 片头标记后自动跳至正片",
    settingsAutoSkipOutroTitle = "自动跳过片尾",
    settingsAutoSkipOutroSubtitle = "识别到片尾标记后自动跳至结尾或直接衔接下一集",
    settingsAutoPlayNextTitle = "剧集自动连播下一集",
    settingsAutoPlayNextSubtitle = "当前剧集播放结束时显示 5 秒倒计时并自动续播下一集",

    settingsServerEmptyHint = "登录 Jellyfin 服务器后，可在此添加局域网、VPN / 组网或公网反代等备用线路，支持自动故障转移、网络变化回切与手动测速择优。",
    settingsServerAutoSwitchTitle = "自动故障转移与网络变化回切",
    settingsServerAutoSwitchSubtitle = "当前地址无法连接时自动切换下一条线路；检测到 Wi-Fi / VPN 等网络变化时自动从 #1 首选线路重新尝试",
    settingsServerProbeBest = "立即测速择优",
    settingsServerProbing = "测速中...",
    settingsServerAddressListTitle = "备用地址列表",
    settingsServerAddressListHint = "按 #1 → #N 顺序优先连接（建议局域网地址放 #1，VPN 或公网地址放备用）· 点击卡片立即切换",
    settingsServerAddTitle = "添加备用服务器地址",
    settingsServerAddSubtitle = "支持局域网、VPN 组网或公网域名（自动补全 http:// 前缀并去除末尾斜杠）",
    settingsServerLabelField = "线路标签",
    settingsServerLabelPlaceholder = "如：VPN / 备用",
    settingsServerUrlField = "服务器地址",
    settingsServerAddButton = "添加线路",
    settingsServerMoveUp = "上移优先级",
    settingsServerMoveDown = "下移优先级",
    settingsServerDelete = "删除线路",

    settingsAppTagline = "Material 3 Expressive 风格的高性能 Jellyfin 桌面客户端",
    settingsRuntimeLabel = "运行时",
    settingsGraphicsLabel = "图形管线",
    settingsHwDecodeLabel = "硬件解码",
    settingsHwDecodePending = "等待探测",
    settingsMpvUnloaded = "未加载（占位模式）",
    settingsOnlineUpdateTitle = "在线更新",
    settingsCheckUpdate = "检查更新",
    settingsCheckingUpdate = "检查中...",
    settingsUpdateIdleHint = "点击「检查更新」获取最新 Windows x64 / ARM64 发布版本。",
    settingsUpdateNotConfigured = "当前构建未配置远端更新源（可通过 -Daurefin.update.url 或发版参数指定 GitHub Releases / latest.json 地址）。",
    settingsUpdateUpToDate = "当前已是最新版本 (v%s)",
    settingsUpdateFailedPrefix = "检查更新失败：",
    settingsUpdateAvailablePrefix = "发现新版本 v",
    settingsUpdateDownloadInstall = "下载并安装",
    settingsUpdateDownloading = "下载中 %d%%",
    settingsUpdateLaunchInstaller = "启动安装程序",
    settingsUpdateOpenReleasePage = "打开发布页",

    loginTagline = "高性能 Material 3 Expressive 桌面 Jellyfin 客户端",
    loginServerUrlLabel = "服务器地址",
    loginServerUrlPlaceholder = "http://192.168.1.10:8096 或 https://jellyfin.example.com",
    loginUsernameLabel = "用户名",
    loginPasswordLabel = "密码",
    loginPasswordPlaceholder = "留空以无密码登录",
    loginSubmit = "连接并登录",
    loginSubmitting = "正在连接...",

    homeContinueWatching = "继续观看",
    homeNextUp = "接下来看",
    homeRecentlyAdded = "最近添加",
    homeEmptyTitle = "暂无媒体内容",
    homeEmptySubtitle = "请检查 Jellyfin 服务器媒体库或点击刷新",
    favoritesTitle = "收藏",
    favoritesSubtitle = "跨媒体库聚合的收藏内容",
    favoritesTabMovies = "电影",
    favoritesTabSeries = "剧集",
    favoritesTabEpisodes = "单集",
    favoritesEmptyMovies = "还没有收藏的电影",
    favoritesEmptySeries = "还没有收藏的剧集",
    favoritesEmptyEpisodes = "还没有收藏的单集",
    favoritesRefresh = "刷新收藏",


    librarySearchPlaceholder = "搜索当前媒体库...",
    libraryEmptyTitle = "没有匹配的媒体",
    libraryEmptySubtitle = "尝试调整搜索关键词或筛选条件",

    detailPlay = "播放",
    detailResume = "继续播放",
    detailEpisodes = "剧集",
    detailOverview = "简介",
    detailCast = "演职人员",

    playerShortcutsTitle = "播放器快捷键",
    playerShortcutsEscClose = "Esc 关闭",
    shortcutPlayPause = "播放 / 暂停",
    shortcutSeek = "快退 / 快进 10 秒 (Ctrl ±5s · Shift ±30s)",
    shortcutVolume = "调节音量 ±5%",
    shortcutMute = "静音 / 取消静音",
    shortcutFullscreen = "进入 / 退出全屏",
    shortcutSpeed = "调整倍速 / 恢复 1.0x",
    shortcutTracks = "打开音轨与字幕面板",
    shortcutSubtitles = "循环切换字幕 / 开关字幕",
    shortcutNextPrev = "下一集 / 上一集",
    shortcutSkipOrNext = "跳过片头片尾 / 立即播放下一集",
    shortcutStats = "实时播放诊断 (Stats for Nerds)",
    shortcutHelp = "显示 / 隐藏快捷键说明",
    shortcutEsc = "关闭面板 → 退出全屏 → 返回",
)

val EnStrings = AurefinStrings(
    navHome = "Home",
    navFavorites = "Favorites",
    navSettings = "Settings",
    navSettingsWithUpdate = "Settings (Update available)",
    navCollapseRail = "Collapse sidebar",
    navExpandRail = "Expand sidebar",
    signOut = "Sign Out",
    back = "Back",
    close = "Close",
    cancel = "Cancel",
    retry = "Retry",
    refresh = "Refresh",

    appearanceSystem = "System",
    appearanceDark = "Dark",
    appearanceLight = "Light",
    touchModeSystem = "System",
    touchModeOn = "Always On",
    touchModeOff = "Always Off",

    settingsTitle = "Settings",
    settingsSubtitle = "Personalize appearance & playback preferences · Saved automatically",
    settingsTabGeneral = "General",
    settingsTabPlayback = "Playback",
    settingsTabServer = "Server",
    settingsTabAbout = "About & Updates",

    settingsAppearanceTitle = "Appearance",
    settingsAppearanceSubtitle = "Follow Windows light/dark theme automatically, or lock to dark or light mode",
    settingsLanguageTitle = "Language",
    settingsLanguageSubtitle = "Switch instantly between 简体中文, English, and 日本語 · Saved locally",
    settingsTouchModeTitle = "Player Tablet Mode",
    settingsTouchModeSubtitle = "Follow Windows 11 tablet posture automatically; toggles player touch gestures and OSD interaction",
    settingsReduceMotionTitle = "Reduce Motion",
    settingsReduceMotionSubtitle = "Keep subtle fades only; disable scale, slide, and spring overshoot (accessibility friendly)",
    settingsRailExpandedTitle = "Expand Sidebar by Default",
    settingsRailExpandedSubtitle = "Show full labels when enabled, or collapse to compact icons (applied immediately)",

    settingsPlaybackIntro = "Playback automation settings are saved locally and take effect immediately.",
    settingsAutoSkipIntroTitle = "Auto-Skip Intro",
    settingsAutoSkipIntroSubtitle = "Automatically skip intro segments reported by Jellyfin MediaSegments",
    settingsAutoSkipOutroTitle = "Auto-Skip Outro",
    settingsAutoSkipOutroSubtitle = "Automatically skip credits or jump directly to the next episode",
    settingsAutoPlayNextTitle = "Auto-Play Next Episode",
    settingsAutoPlayNextSubtitle = "Show a 5-second countdown at episode end and seamlessly play the next episode",

    settingsServerEmptyHint = "Sign in to a Jellyfin server to manage LAN, VPN/mesh, or public reverse-proxy endpoints with automatic failover and latency probing.",
    settingsServerAutoSwitchTitle = "Auto-Failover & Network Recovery",
    settingsServerAutoSwitchSubtitle = "Automatically fall back when the active URL is unreachable, and re-probe from #1 when Wi-Fi/VPN changes",
    settingsServerProbeBest = "Probe & Pick Best",
    settingsServerProbing = "Probing...",
    settingsServerAddressListTitle = "Server Endpoints",
    settingsServerAddressListHint = "Tried in #1 → #N priority order (put LAN at #1, VPN or public URLs as backups) · Click a row to switch",
    settingsServerAddTitle = "Add Backup Server Endpoint",
    settingsServerAddSubtitle = "Supports LAN IPs, VPN/mesh addresses, or public domains (auto-prefixes http://)",
    settingsServerLabelField = "Label",
    settingsServerLabelPlaceholder = "e.g. VPN / Backup",
    settingsServerUrlField = "Server URL",
    settingsServerAddButton = "Add Endpoint",
    settingsServerMoveUp = "Move Priority Up",
    settingsServerMoveDown = "Move Priority Down",
    settingsServerDelete = "Delete Endpoint",

    settingsAppTagline = "High-performance Material 3 Expressive Jellyfin Desktop Client",
    settingsRuntimeLabel = "Runtime",
    settingsGraphicsLabel = "Graphics",
    settingsHwDecodeLabel = "HW Decode",
    settingsHwDecodePending = "Probing...",
    settingsMpvUnloaded = "Not loaded (placeholder mode)",
    settingsOnlineUpdateTitle = "Online Updates",
    settingsCheckUpdate = "Check for Updates",
    settingsCheckingUpdate = "Checking...",
    settingsUpdateIdleHint = "Click \"Check for Updates\" to fetch the latest Windows x64 / ARM64 release.",
    settingsUpdateNotConfigured = "No remote update feed configured (set -Daurefin.update.url or release build parameters).",
    settingsUpdateUpToDate = "You are up to date (v%s)",
    settingsUpdateFailedPrefix = "Update check failed: ",
    settingsUpdateAvailablePrefix = "Update available: v",
    settingsUpdateDownloadInstall = "Download & Install",
    settingsUpdateDownloading = "Downloading %d%%",
    settingsUpdateLaunchInstaller = "Launch Installer",
    settingsUpdateOpenReleasePage = "Open Release Page",

    loginTagline = "High-performance Material 3 Expressive Jellyfin Desktop Client",
    loginServerUrlLabel = "Server URL",
    loginServerUrlPlaceholder = "http://192.168.1.10:8096 or https://jellyfin.example.com",
    loginUsernameLabel = "Username",
    loginPasswordLabel = "Password",
    loginPasswordPlaceholder = "Leave blank if no password",
    loginSubmit = "Connect & Sign In",
    loginSubmitting = "Connecting...",

    homeContinueWatching = "Continue Watching",
    homeNextUp = "Next Up",
    homeRecentlyAdded = "Recently Added",
    homeEmptyTitle = "No media yet",
    homeEmptySubtitle = "Check your Jellyfin libraries or click refresh",
    favoritesTitle = "Favorites",
    favoritesSubtitle = "Everything you starred across all libraries",
    favoritesTabMovies = "Movies",
    favoritesTabSeries = "Series",
    favoritesTabEpisodes = "Episodes",
    favoritesEmptyMovies = "No favorite movies yet",
    favoritesEmptySeries = "No favorite series yet",
    favoritesEmptyEpisodes = "No favorite episodes yet",
    favoritesRefresh = "Refresh favorites",


    librarySearchPlaceholder = "Search this library...",
    libraryEmptyTitle = "No matching items",
    libraryEmptySubtitle = "Try adjusting your search query or filters",

    detailPlay = "Play",
    detailResume = "Resume",
    detailEpisodes = "Episodes",
    detailOverview = "Overview",
    detailCast = "Cast & Crew",

    playerShortcutsTitle = "Player Shortcuts",
    playerShortcutsEscClose = "Esc to close",
    shortcutPlayPause = "Play / Pause",
    shortcutSeek = "Seek ±10s (Ctrl ±5s · Shift ±30s)",
    shortcutVolume = "Volume ±5%",
    shortcutMute = "Mute / Unmute",
    shortcutFullscreen = "Toggle Fullscreen",
    shortcutSpeed = "Playback Speed / Reset 1.0x",
    shortcutTracks = "Open Audio & Subtitle Drawer",
    shortcutSubtitles = "Cycle / Toggle Subtitles",
    shortcutNextPrev = "Next / Previous Episode",
    shortcutSkipOrNext = "Skip Intro/Outro / Play Next Now",
    shortcutStats = "Live Playback Stats (Stats for Nerds)",
    shortcutHelp = "Show / Hide Shortcuts Help",
    shortcutEsc = "Close Panel → Exit Fullscreen → Back",
)

val JaStrings = AurefinStrings(
    navHome = "ホーム",
    navFavorites = "お気に入り",
    navSettings = "設定",
    navSettingsWithUpdate = "設定（アップデートあり）",
    navCollapseRail = "サイドバーを折りたたむ",
    navExpandRail = "サイドバーを展開",
    signOut = "サインアウト",
    back = "戻る",
    close = "閉じる",
    cancel = "キャンセル",
    retry = "再試行",
    refresh = "更新",

    appearanceSystem = "システム準拠",
    appearanceDark = "ダーク",
    appearanceLight = "ライト",
    touchModeSystem = "システム準拠",
    touchModeOn = "常にオン",
    touchModeOff = "常にオフ",

    settingsTitle = "設定",
    settingsSubtitle = "外観と再生設定をカスタマイズ · 変更は自動的に保存されます",
    settingsTabGeneral = "一般",
    settingsTabPlayback = "再生",
    settingsTabServer = "サーバー",
    settingsTabAbout = "情報と更新",

    settingsAppearanceTitle = "外観モード",
    settingsAppearanceSubtitle = "Windows のライト／ダーク設定に自動追従、またはダーク／ライトに固定",
    settingsLanguageTitle = "表示言語",
    settingsLanguageSubtitle = "简体中文・English・日本語を即座に切り替え（ローカルに自動保存）",
    settingsTouchModeTitle = "プレーヤー・タブレットモード",
    settingsTouchModeSubtitle = "Windows 11 のタブレット状態に自動追従し、タッチジェスチャーと OSD 操作を切り替えます",
    settingsReduceMotionTitle = "視差効果を減らす",
    settingsReduceMotionSubtitle = "フェードのみを残し、拡大・移動・スプリングのオーバーシュートを無効化します",
    settingsRailExpandedTitle = "サイドバーをデフォルトで展開",
    settingsRailExpandedSubtitle = "オンでラベルを表示、オフでコンパクトなアイコン表示に切り替え（即時反映）",

    settingsPlaybackIntro = "以下の再生自動化設定はローカルに保存され、現在の再生セッションにも即時反映されます。",
    settingsAutoSkipIntroTitle = "オープニングを自動スキップ",
    settingsAutoSkipIntroSubtitle = "Jellyfin MediaSegments のオープニング区間を検出したら自動で本編へスキップ",
    settingsAutoSkipOutroTitle = "エンディングを自動スキップ",
    settingsAutoSkipOutroSubtitle = "エンディング区間を検出したら自動でスキップまたは次のエピソードへ移動",
    settingsAutoPlayNextTitle = "次のエピソードを自動連続再生",
    settingsAutoPlayNextSubtitle = "再生終了時に 5 秒カウントダウンを表示し、次のエピソードを自動で再生します",

    settingsServerEmptyHint = "Jellyfin サーバーにサインインすると、LAN・VPN／メッシュ・外部公開 URL の予備回線や自動フェイルオーバーを管理できます。",
    settingsServerAutoSwitchTitle = "自動フェイルオーバーと回線復帰",
    settingsServerAutoSwitchSubtitle = "現在の URL に接続できない場合は次の回線へ切替、Wi-Fi／VPN 変更時は #1 から再試行します",
    settingsServerProbeBest = "速度計測して最適化",
    settingsServerProbing = "計測中...",
    settingsServerAddressListTitle = "予備サーバー一覧",
    settingsServerAddressListHint = "#1 → #N の優先順で接続（#1 に LAN、予備に VPN や外部 URL を推奨）· クリックで即時切替",
    settingsServerAddTitle = "予備サーバー URL を追加",
    settingsServerAddSubtitle = "LAN IP・VPN・公開ドメインに対応（http:// を自動補完し末尾のスラッシュを除去）",
    settingsServerLabelField = "ラベル",
    settingsServerLabelPlaceholder = "例：VPN / 予備",
    settingsServerUrlField = "サーバー URL",
    settingsServerAddButton = "回線を追加",
    settingsServerMoveUp = "優先度を上げる",
    settingsServerMoveDown = "優先度を下げる",
    settingsServerDelete = "回線を削除",

    settingsAppTagline = "Material 3 Expressive デザインの高性能 Jellyfin デスクトップクライアント",
    settingsRuntimeLabel = "ランタイム",
    settingsGraphicsLabel = "グラフィックス",
    settingsHwDecodeLabel = "HW デコード",
    settingsHwDecodePending = "検出中...",
    settingsMpvUnloaded = "未読み込み（プレースホルダー）",
    settingsOnlineUpdateTitle = "オンライン更新",
    settingsCheckUpdate = "アップデートを確認",
    settingsCheckingUpdate = "確認中...",
    settingsUpdateIdleHint = "「アップデートを確認」をクリックして最新の Windows x64 / ARM64 版を取得します。",
    settingsUpdateNotConfigured = "更新フィード URL が未設定です（-Daurefin.update.url またはリリース設定で指定できます）。",
    settingsUpdateUpToDate = "最新バージョンです (v%s)",
    settingsUpdateFailedPrefix = "更新確認に失敗しました：",
    settingsUpdateAvailablePrefix = "新しいバージョン v",
    settingsUpdateDownloadInstall = "ダウンロードしてインストール",
    settingsUpdateDownloading = "ダウンロード中 %d%%",
    settingsUpdateLaunchInstaller = "インストーラーを起動",
    settingsUpdateOpenReleasePage = "リリースページを開く",

    loginTagline = "高性能 Material 3 Expressive デスクトップ Jellyfin クライアント",
    loginServerUrlLabel = "サーバー URL",
    loginServerUrlPlaceholder = "http://192.168.1.10:8096 または https://jellyfin.example.com",
    loginUsernameLabel = "ユーザー名",
    loginPasswordLabel = "パスワード",
    loginPasswordPlaceholder = "パスワードなしの場合は空欄",
    loginSubmit = "接続してサインイン",
    loginSubmitting = "接続中...",

    homeContinueWatching = "視聴を再開",
    homeNextUp = "次のエピソード",
    homeRecentlyAdded = "最近追加された項目",
    homeEmptyTitle = "メディアがありません",
    homeEmptySubtitle = "Jellyfin ライブラリを確認するか更新をクリックしてください",
    favoritesTitle = "お気に入り",
    favoritesSubtitle = "すべてのライブラリのお気に入りをまとめて表示",
    favoritesTabMovies = "映画",
    favoritesTabSeries = "シリーズ",
    favoritesTabEpisodes = "エピソード",
    favoritesEmptyMovies = "お気に入りの映画はまだありません",
    favoritesEmptySeries = "お気に入りのシリーズはまだありません",
    favoritesEmptyEpisodes = "お気に入りのエピソードはまだありません",
    favoritesRefresh = "お気に入りを更新",


    librarySearchPlaceholder = "このライブラリを検索...",
    libraryEmptyTitle = "一致する項目がありません",
    libraryEmptySubtitle = "検索キーワードやフィルターを変更してみてください",

    detailPlay = "再生",
    detailResume = "続きから再生",
    detailEpisodes = "エピソード",
    detailOverview = "あらすじ",
    detailCast = "キャスト・スタッフ",

    playerShortcutsTitle = "プレーヤーショートカット",
    playerShortcutsEscClose = "Esc で閉じる",
    shortcutPlayPause = "再生 / 一時停止",
    shortcutSeek = "10 秒戻す / 進める (Ctrl ±5s · Shift ±30s)",
    shortcutVolume = "音量 ±5%",
    shortcutMute = "ミュート / 解除",
    shortcutFullscreen = "フルスクリーン切替",
    shortcutSpeed = "再生速度変更 / 1.0x リセット",
    shortcutTracks = "音声・字幕パネルを開く",
    shortcutSubtitles = "字幕切替 / オン・オフ",
    shortcutNextPrev = "次 / 前のエピソード",
    shortcutSkipOrNext = "OP・ED スキップ / 次のエピソードを再生",
    shortcutStats = "再生診断情報 (Stats for Nerds)",
    shortcutHelp = "ショートカット一覧の表示 / 非表示",
    shortcutEsc = "パネルを閉じる → フルスクリーン解除 → 戻る",
)

val LocalAurefinStrings = staticCompositionLocalOf<AurefinStrings> { ZhCnStrings }

@Composable
@ReadOnlyComposable
fun aurefinStrings(): AurefinStrings = LocalAurefinStrings.current

fun AppearanceMode.localizedLabel(s: AurefinStrings): String = when (this) {
    AppearanceMode.SYSTEM -> s.appearanceSystem
    AppearanceMode.DARK -> s.appearanceDark
    AppearanceMode.LIGHT -> s.appearanceLight
}

fun TouchModePreference.localizedLabel(s: AurefinStrings): String = when (this) {
    TouchModePreference.SYSTEM -> s.touchModeSystem
    TouchModePreference.ON -> s.touchModeOn
    TouchModePreference.OFF -> s.touchModeOff
}
