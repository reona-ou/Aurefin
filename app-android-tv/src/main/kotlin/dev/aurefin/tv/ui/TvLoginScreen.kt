package dev.aurefin.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aurefin.core.jellyfin.DiscoveredServer
import dev.aurefin.feature.login.LoginController
import dev.aurefin.feature.login.LoginMode

/**
 * 10-foot Android TV login flow powered 100% by [LoginController]:
 * - Starts LAN server discovery immediately.
 * - Defaults to Quick Connect 6-digit authorization code right after server probe succeeds.
 * - Uses [TvEditableField] so text inputs never auto-pop the TV IME on screen entry.
 */
@Composable
fun TvLoginScreen(
    controller: LoginController,
) {
    val state by controller.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    var autoTriggeredServerId by remember { mutableStateOf<String?>(null) }
    val primaryFocusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        controller.startLanDiscovery()
        runCatching { primaryFocusRequester.requestFocus() }
    }

    // Prefer Quick Connect automatically once a server connects on TV.
    LaunchedEffect(state.connectedServer?.id) {
        val server = state.connectedServer
        if (server != null && autoTriggeredServerId != server.id) {
            autoTriggeredServerId = server.id
            if (server.quickConnectEnabled) {
                controller.startQuickConnect()
            } else {
                controller.switchToPasswordMode()
            }
        } else if (server == null) {
            autoTriggeredServerId = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .padding(horizontal = 56.dp, vertical = 40.dp),
    ) {
        when (state.mode) {
            LoginMode.SERVER_CONNECT -> {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(40.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.1f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .focusGroup(),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(
                            text = "Aurefin TV",
                            style = MaterialTheme.typography.displaySmall,
                            color = colors.primary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "连接你的 Jellyfin 媒体服务器",
                            style = MaterialTheme.typography.headlineMedium,
                            color = colors.onBackground,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "连接后将优先使用快速连接 6 位授权码免密登录，也可切换账号密码。",
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(28.dp))

                        TvEditableField(
                            label = "服务器地址（按确认键输入）",
                            value = state.serverUrlInput,
                            placeholder = "http://192.168.1.10:8096",
                            onValueChange = controller::onServerUrlChange,
                            keyboardType = KeyboardType.Uri,
                            nextFocusDown = primaryFocusRequester,
                            onDone = { controller.connectServer() },
                        )

                        Spacer(Modifier.height(20.dp))

                        @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                            TvButton(
                                label = if (state.isBusy) "连接中…" else "连接服务器",
                                icon = Icons.AutoMirrored.Rounded.Login,
                                primary = true,
                                enabled = !state.isBusy,
                                onClick = { controller.connectServer() },
                                modifier = Modifier.focusRequester(primaryFocusRequester),
                            )
                            TvButton(
                                label = if (state.isDiscovering) "扫描局域网中…" else "重新扫描",
                                icon = Icons.Rounded.Refresh,
                                enabled = !state.isDiscovering,
                                onClick = { controller.startLanDiscovery() },
                            )
                        }

                        state.errorMessage?.let { err ->
                            Spacer(Modifier.height(16.dp))
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.error,
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.surfaceContainerLow,
                        border = BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .weight(0.9f)
                            .fillMaxHeight(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(28.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Dns,
                                    contentDescription = null,
                                    tint = colors.primary,
                                )
                                Text(
                                    text = "局域网发现的服务器",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = colors.onSurface,
                                )
                                if (state.isDiscovering) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                    )
                                }
                            }

                            if (state.discoveredServers.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (state.isDiscovering) {
                                            "正在搜索同一局域网下的 Jellyfin 服务器…"
                                        } else {
                                            "暂未发现局域网服务器，请在左侧输入地址连接。"
                                        },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            } else {
                                LazyColumn(
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.focusGroup(),
                                ) {
                                    items(state.discoveredServers, key = { it.id }) { server ->
                                        DiscoveredServerCard(
                                            server = server,
                                            onClick = { controller.selectDiscoveredServer(server) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LoginMode.QUICK_CONNECT -> {
                val quickConnectFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    runCatching { quickConnectFocus.requestFocus() }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .focusGroup(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCode2,
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = state.connectedServer?.name ?: "Jellyfin 服务器",
                        style = MaterialTheme.typography.headlineLarge,
                        color = colors.onBackground,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "在手机或电脑端 Jellyfin 打开「快速连接」并输入下方 6 位授权码",
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(28.dp))

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.surfaceContainerHigh,
                        border = BorderStroke(2.dp, colors.primary.copy(alpha = 0.6f)),
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 48.dp, vertical = 24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            val qc = state.quickConnect
                            when {
                                state.isBusy -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                        Text(
                                            text = "正在获取快速连接授权码…",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = colors.onSurface,
                                        )
                                    }
                                }
                                qc != null -> {
                                    val rawCode = qc.code
                                    val spacedCode = if (rawCode.length == 6) {
                                        "${rawCode.substring(0, 3)}  ${rawCode.substring(3)}"
                                    } else {
                                        rawCode
                                    }
                                    Text(
                                        text = spacedCode,
                                        fontSize = 54.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 6.sp,
                                        color = colors.primary,
                                    )
                                }
                                else -> {
                                    Text(
                                        text = "未获取到授权码",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = colors.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    state.errorMessage?.let { err ->
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.error,
                        )
                    }

                    Spacer(Modifier.height(28.dp))

                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TvButton(
                            label = "刷新授权码",
                            icon = Icons.Rounded.Refresh,
                            primary = true,
                            onClick = { controller.startQuickConnect() },
                            modifier = Modifier.focusRequester(quickConnectFocus),
                        )
                        TvButton(
                            label = "账号密码登录",
                            icon = Icons.Rounded.Password,
                            onClick = { controller.switchToPasswordMode() },
                        )
                        TvButton(
                            label = "更换服务器",
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            onClick = { controller.switchToServerSelection() },
                        )
                    }
                }
            }

            LoginMode.PASSWORD -> {
                val usernameFieldFocus = remember { FocusRequester() }
                val passwordFieldFocus = remember { FocusRequester() }
                val loginButtonFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    runCatching { loginButtonFocus.requestFocus() }
                }

                Column(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .fillMaxWidth()
                        .align(Alignment.Center)
                        .verticalScroll(rememberScrollState())
                        .focusGroup(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = state.connectedServer?.name ?: "账号密码登录",
                        style = MaterialTheme.typography.headlineLarge,
                        color = colors.onBackground,
                    )
                    Text(
                        text = state.connectedServer?.url.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )

                    TvEditableField(
                        label = "用户名（按确认键输入）",
                        value = state.usernameInput,
                        placeholder = "输入 Jellyfin 用户名",
                        focusRequester = usernameFieldFocus,
                        nextFocusDown = passwordFieldFocus,
                        onValueChange = controller::onUsernameChange,
                    )

                    TvEditableField(
                        label = "密码（可留空，按确认键输入）",
                        value = state.passwordInput,
                        placeholder = "输入密码",
                        isPassword = true,
                        keyboardType = KeyboardType.Password,
                        focusRequester = passwordFieldFocus,
                        nextFocusUp = usernameFieldFocus,
                        nextFocusDown = loginButtonFocus,
                        onValueChange = controller::onPasswordChange,
                        onDone = { controller.submitPasswordLogin() },
                    )

                    state.errorMessage?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.error,
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TvButton(
                            label = if (state.isBusy) "登录中…" else "登录",
                            icon = Icons.AutoMirrored.Rounded.Login,
                            primary = true,
                            enabled = !state.isBusy,
                            onClick = { controller.submitPasswordLogin() },
                            modifier = Modifier.focusRequester(loginButtonFocus),
                        )
                        TvButton(
                            label = "快速连接",
                            icon = Icons.Rounded.QrCode2,
                            onClick = { controller.startQuickConnect() },
                        )
                        TvButton(
                            label = "更换服务器",
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            onClick = { controller.switchToServerSelection() },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoveredServerCard(
    server: DiscoveredServer,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(8.dp)

    Surface(
        shape = shape,
        color = if (isFocused) colors.primaryContainer else colors.surfaceContainerHigh,
        border = if (isFocused) {
            BorderStroke(2.5.dp, colors.primary)
        } else {
            BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.25f))
        },
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val scale = if (isFocused) 1.03f else 1f
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = server.name,
                style = MaterialTheme.typography.titleMedium,
                color = if (isFocused) colors.onPrimaryContainer else colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = server.url,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isFocused) colors.onPrimaryContainer.copy(alpha = 0.85f) else colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
