package dev.aurefin.shared

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.database.SessionPinHasher
import dev.aurefin.core.designsystem.AurefinExpressiveChip
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinMediaBadge
import dev.aurefin.core.designsystem.Text
import kotlinx.collections.immutable.ImmutableList

private val PIN_TIMEOUT_OPTIONS = listOf(
    0 to "每次启动 / 切入",
    5 to "5 分钟",
    15 to "15 分钟",
    30 to "30 分钟",
)

@Composable
internal fun AccountSwitcherDialog(
    sessions: ImmutableList<CachedSession>,
    activeSession: CachedSession,
    onSwitchSession: (CachedSession) -> Unit,
    onConfigurePin: (CachedSession) -> Unit,
    onRemoveSession: (CachedSession) -> Unit,
    onAddAccount: () -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f))
            .clickable(onClick = onDismiss)
            .padding(24.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            shadowElevation = 12.dp,
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .clickable(enabled = false) {},
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp),
                        )
                        Text(
                            text = "账号与服务器",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    AurefinExpressiveIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "关闭",
                        onClick = onDismiss,
                        size = 36.dp,
                    )
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    sessions.forEach { item ->
                        val isCurrent = item.serverId == activeSession.serverId &&
                            item.userId == activeSession.userId
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            border = if (isCurrent) {
                                BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                            } else {
                                null
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    if (!isCurrent) onSwitchSession(item) else onDismiss()
                                },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                ) {
                                    Text(
                                        text = item.username.take(1).uppercase().ifBlank { "?" },
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = item.username,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (isCurrent) {
                                            AurefinMediaBadge(text = "当前")
                                        }
                                        if (item.hasPinLock) {
                                            AurefinMediaBadge(text = "PIN 锁")
                                        }
                                    }
                                    Text(
                                        text = "${item.serverName} · ${item.serverUrl}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                AurefinExpressiveIconButton(
                                    icon = if (item.hasPinLock) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                    contentDescription = "配置 PIN 锁",
                                    onClick = { onConfigurePin(item) },
                                    size = 34.dp,
                                    contentColor = if (item.hasPinLock) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                                AurefinExpressiveIconButton(
                                    icon = Icons.Rounded.DeleteOutline,
                                    contentDescription = "移除账号",
                                    onClick = { onRemoveSession(item) },
                                    size = 34.dp,
                                    contentColor = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(2.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Button(
                        onClick = onAddAccount,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(text = "新增账号 / 服务器")
                    }
                    OutlinedButton(onClick = onDismiss) {
                        Text(text = "完成")
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PinSetupDialog(
    session: CachedSession,
    onSavePin: (pinHash: String?, timeoutMinutes: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var pinInput by remember(session.serverId, session.userId) { mutableStateOf("") }
    var confirmInput by remember(session.serverId, session.userId) { mutableStateOf("") }
    var timeoutMinutes by remember(session.serverId, session.userId) {
        mutableIntStateOf(session.pinLockTimeoutMinutes)
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.6f))
            .clickable(onClick = onDismiss)
            .padding(24.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 12.dp,
            modifier = Modifier
                .widthIn(max = 440.dp)
                .fillMaxWidth()
                .clickable(enabled = false) {},
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                Text(
                    text = if (session.hasPinLock) "修改 PIN 锁 · ${session.username}" else "设置 PIN 锁 · ${session.username}",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "PIN 仅以加盐 SHA-256 哈希保存在本机 SQLite 中，不存明文。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = pinInput,
                    onValueChange = { raw ->
                        if (raw.length <= 6 && raw.all { it.isDigit() }) {
                            pinInput = raw
                            errorText = null
                        }
                    },
                    label = { Text(text = "新 PIN（4–6 位数字）") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = confirmInput,
                    onValueChange = { raw ->
                        if (raw.length <= 6 && raw.all { it.isDigit() }) {
                            confirmInput = raw
                            errorText = null
                        }
                    },
                    label = { Text(text = "确认 PIN") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = "自动锁定时长",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PIN_TIMEOUT_OPTIONS.forEach { (minutes, label) ->
                        AurefinExpressiveChip(
                            label = label,
                            selected = timeoutMinutes == minutes,
                            onClick = { timeoutMinutes = minutes },
                        )
                    }
                }

                errorText?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (session.hasPinLock) {
                        TextButton(
                            onClick = { onSavePin(null, 0) },
                        ) {
                            Text(text = "关闭 PIN 锁", color = MaterialTheme.colorScheme.error)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onDismiss) {
                        Text(text = "取消")
                    }
                    Button(
                        onClick = {
                            if (pinInput.length < 4) {
                                errorText = "请输入至少 4 位数字 PIN"
                                return@Button
                            }
                            if (pinInput != confirmInput) {
                                errorText = "两次输入的 PIN 不一致"
                                return@Button
                            }
                            val hashed = SessionPinHasher.hash(pinInput)
                            pinInput = ""
                            confirmInput = ""
                            onSavePin(hashed, timeoutMinutes)
                        },
                    ) {
                        Text(text = "保存")
                    }
                }
            }
        }
    }
}

@Composable
internal fun PinUnlockOverlay(
    session: CachedSession,
    onUnlocked: () -> Unit,
    onSwitchAccount: () -> Unit,
) {
    var entered by remember(session.serverId, session.userId) { mutableStateOf("") }
    var errorMessage by remember(session.serverId, session.userId) { mutableStateOf<String?>(null) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }

    fun submit() {
        if (entered.isEmpty()) return
        if (SessionPinHasher.verify(entered, session.pinHash)) {
            entered = ""
            errorMessage = null
            onUnlocked()
        } else {
            entered = ""
            errorMessage = "PIN 错误，请重试"
        }
    }

    fun appendDigit(d: String) {
        if (entered.length < 6) {
            entered += d
            errorMessage = null
            if (entered.length >= 4 && SessionPinHasher.verify(entered, session.pinHash)) {
                entered = ""
                onUnlocked()
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .focusRequester(focusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (event.key) {
                    Key.Zero, Key.NumPad0 -> { appendDigit("0"); true }
                    Key.One, Key.NumPad1 -> { appendDigit("1"); true }
                    Key.Two, Key.NumPad2 -> { appendDigit("2"); true }
                    Key.Three, Key.NumPad3 -> { appendDigit("3"); true }
                    Key.Four, Key.NumPad4 -> { appendDigit("4"); true }
                    Key.Five, Key.NumPad5 -> { appendDigit("5"); true }
                    Key.Six, Key.NumPad6 -> { appendDigit("6"); true }
                    Key.Seven, Key.NumPad7 -> { appendDigit("7"); true }
                    Key.Eight, Key.NumPad8 -> { appendDigit("8"); true }
                    Key.Nine, Key.NumPad9 -> { appendDigit("9"); true }
                    Key.Backspace -> {
                        if (entered.isNotEmpty()) entered = entered.dropLast(1)
                        true
                    }
                    Key.Enter, Key.NumPadEnter -> { submit(); true }
                    else -> false
                }
            }
            .padding(24.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = 8.dp,
            modifier = Modifier
                .widthIn(max = 360.dp)
                .fillMaxWidth(),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp),
                )
                Text(
                    text = "输入 PIN 解锁",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${session.username} · ${session.serverName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    repeat(6) { idx ->
                        val filled = idx < entered.length
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(
                                    if (filled) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                ),
                        )
                    }
                }

                errorMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                val rows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9"),
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { digit ->
                                FilledTonalButton(
                                    onClick = { appendDigit(digit) },
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.size(width = 76.dp, height = 52.dp),
                                ) {
                                    Text(
                                        text = digit,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (entered.isNotEmpty()) entered = entered.dropLast(1)
                            },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.size(width = 76.dp, height = 52.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = "退格",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        FilledTonalButton(
                            onClick = { appendDigit("0") },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.size(width = 76.dp, height = 52.dp),
                        ) {
                            Text(
                                text = "0",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Button(
                            onClick = { submit() },
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.size(width = 76.dp, height = 52.dp),
                        ) {
                            Text(text = "确定", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                TextButton(onClick = onSwitchAccount) {
                    Text(text = "切换其他账号")
                }
            }
        }
    }
}
