package dev.aurefin.feature.login

import dev.aurefin.core.designsystem.aurefinStrings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import dev.aurefin.core.designsystem.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aurefin.core.designsystem.AurefinExpressiveChip
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinJellyfishLogo
import dev.aurefin.core.designsystem.AurefinMediaBadge
import dev.aurefin.core.designsystem.AurefinMorphingButton
import dev.aurefin.core.designsystem.AurefinMorphingLoadingIndicator
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.LocalInputMode
import dev.aurefin.core.designsystem.expressiveInteractiveScale
import dev.aurefin.core.designsystem.expressivePointerHand
import dev.aurefin.core.designsystem.rememberMouseOnlyHoverState
import dev.aurefin.core.designsystem.requestTouchKeyboardOnFocus
import dev.aurefin.core.designsystem.smoothDesktopVerticalScroll

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen(
    controller: LoginController,
    onCancel: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val state by controller.state.collectAsState()
    val scrollState = rememberScrollState()

    LaunchedEffect(Unit) {
        // Wait until Frame 0 is presented so Jellyfin SDK / OkHttpClient / UDP socket warmup never
        // competes with first-frame layout and Skia paint.
        withFrameNanos { }
        controller.startLanDiscovery()
    }

    BoxWithConstraints(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .imePadding(),
    ) {
        val isCompactLogin = maxWidth < 480.dp
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .smoothDesktopVerticalScroll(scrollState)
                .verticalScroll(scrollState)
                .padding(
                    horizontal = if (isCompactLogin) 16.dp else 24.dp,
                    vertical = if (isCompactLogin) 24.dp else 32.dp,
                ),
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .widthIn(max = 520.dp)
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = AurefinMotion.spatialSpring()),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.padding(if (isCompactLogin) 20.dp else 32.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        ) {
                            AurefinJellyfishLogo(size = if (isCompactLogin) 46.dp else 54.dp, animatePulse = true)
                            Column {
                                Text(
                                    text = "Aurefin",
                                    style = if (isCompactLogin) {
                                        MaterialTheme.typography.headlineMedium
                                    } else {
                                        MaterialTheme.typography.headlineLarge
                                    },
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            Text(
                                text = when (state.mode) {
                                    LoginMode.SERVER_CONNECT -> aurefinStrings().browse.loginModeServerSubtitle
                                    LoginMode.PASSWORD -> aurefinStrings().browse.loginModePasswordSubtitleFormat.format(state.connectedServer?.name ?: aurefinStrings().settingsTabServer)
                                    LoginMode.QUICK_CONNECT -> aurefinStrings().browse.loginModeQcSubtitle
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    AnimatedVisibility(
                        visible = state.mode != LoginMode.SERVER_CONNECT || onCancel != null,
                        enter = fadeIn(AurefinMotion.slowedTween(180)),
                        exit = fadeOut(AurefinMotion.slowedTween(120)),
                    ) {
                        AurefinExpressiveIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = if (state.mode != LoginMode.SERVER_CONNECT) aurefinStrings().browse.loginSwitchServer else aurefinStrings().back,
                            onClick = {
                                if (state.mode != LoginMode.SERVER_CONNECT) {
                                    controller.switchToServerSelection()
                                } else {
                                    onCancel?.invoke()
                                }
                            },
                        )
                    }
                }

                AnimatedContent(
                    targetState = state.mode,
                    transitionSpec = {
                        val forward = targetState.ordinal >= initialState.ordinal
                        AurefinMotion.horizontalStepTransition(forward = forward)
                    },
                    label = "loginStepTransition",
                ) { currentMode ->
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        when (currentMode) {
                    LoginMode.SERVER_CONNECT -> {
                        OutlinedTextField(
                            value = state.serverUrlInput,
                            onValueChange = controller::onServerUrlChange,
                            label = { Text(aurefinStrings().loginServerUrlLabel) },
                            placeholder = { Text(aurefinStrings().loginServerUrlPlaceholder) },
                            leadingIcon = { Icon(Icons.Rounded.Dns, contentDescription = null) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go,
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = { controller.connectServer() },
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .requestTouchKeyboardOnFocus()
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.Enter) {
                                        controller.connectServer()
                                        true
                                    } else {
                                        false
                                    }
                                },
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            AurefinMorphingButton(
                                text = if (state.isBusy) aurefinStrings().loginSubmitting else aurefinStrings().browse.loginConnectButton,
                                onClick = { controller.connectServer() },
                                enabled = !state.isBusy,
                                modifier = Modifier.weight(1f),
                            )
                            ExpressiveSecondaryButton(
                                text = if (state.isDiscovering) aurefinStrings().browse.loginDiscoverScanning else aurefinStrings().browse.loginDiscoverButton,
                                icon = Icons.Rounded.Radar,
                                enabled = !state.isDiscovering,
                                onClick = controller::startLanDiscovery,
                            )
                        }

                        if (state.discoveredServers.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = aurefinStrings().browse.loginDiscoveredTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    state.discoveredServers.forEach { server ->
                                        AurefinExpressiveChip(
                                            label = "${server.name} (${server.url})",
                                            selected = state.serverUrlInput == server.url,
                                            icon = Icons.Rounded.Dns,
                                            onClick = { controller.selectDiscoveredServer(server) },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    LoginMode.PASSWORD -> {
                        state.connectedServer?.let { server ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                AurefinMediaBadge(text = server.url)
                                server.version?.let { AurefinMediaBadge(text = "v$it", emphasized = true) }
                            }
                        }

                        OutlinedTextField(
                            value = state.usernameInput,
                            onValueChange = controller::onUsernameChange,
                            label = { Text(aurefinStrings().loginUsernameLabel) },
                            leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .requestTouchKeyboardOnFocus(),
                        )

                        OutlinedTextField(
                            value = state.passwordInput,
                            onValueChange = controller::onPasswordChange,
                            label = { Text(aurefinStrings().loginPasswordLabel) },
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .requestTouchKeyboardOnFocus()
                                .onPreviewKeyEvent { event ->
                                    if (event.type == KeyEventType.KeyDown && event.key == Key.Enter) {
                                        controller.submitPasswordLogin()
                                        true
                                    } else {
                                        false
                                    }
                                },
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            AurefinMorphingButton(
                                text = if (state.isBusy) aurefinStrings().browse.loginSigningIn else aurefinStrings().browse.loginSignInButton,
                                onClick = controller::submitPasswordLogin,
                                enabled = !state.isBusy,
                                modifier = Modifier.weight(1f),
                            )
                            if (state.connectedServer?.quickConnectEnabled == true) {
                                ExpressiveSecondaryButton(
                                    text = "Quick Connect",
                                    icon = Icons.Rounded.QrCode2,
                                    enabled = !state.isBusy,
                                    onClick = controller::startQuickConnect,
                                )
                            }
                        }
                    }

                    LoginMode.QUICK_CONNECT -> {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(24.dp),
                            ) {
                                Text(
                                    text = aurefinStrings().browse.loginQcPrompt,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val code = state.quickConnect?.code
                                if (code != null) {
                                    Text(
                                        text = code,
                                        style = MaterialTheme.typography.displaySmall.copy(
                                            letterSpacing = 8.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        AurefinMorphingLoadingIndicator(size = 20.dp)
                                        Text(
                                            text = aurefinStrings().browse.loginQcWaiting,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                } else if (state.isBusy) {
                                    AurefinMorphingLoadingIndicator(size = 32.dp)
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            TextButton(
                                onClick = controller::switchToPasswordMode,
                                modifier = Modifier.expressivePointerHand(),
                            ) {
                                Text(aurefinStrings().browse.loginUsePassword)
                            }
                            TextButton(
                                onClick = controller::startQuickConnect,
                                modifier = Modifier.expressivePointerHand(),
                            ) {
                                Text(aurefinStrings().browse.loginRefreshCode)
                            }
                        }
                    }
                }
                    }
                }

                AnimatedVisibility(
                    visible = state.errorMessage != null,
                    enter = fadeIn(AurefinMotion.slowedTween(180)) + expandVertically(AurefinMotion.spatialSpring()),
                    exit = fadeOut(AurefinMotion.slowedTween(120)) + shrinkVertically(AurefinMotion.effectsSpring()),
                ) {
                    state.errorMessage?.let { err ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.errorContainer)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun ExpressiveSecondaryButton(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val corner by animateDpAsState(
        targetValue = when {
            pressed && enabled -> 10.dp
            hovered && enabled -> 20.dp
            else -> 24.dp
        },
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "secondaryBtnCorner",
    )
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(corner),
        modifier = Modifier
            .then(mouseHoverModifier)
            .expressivePointerHand(enabled)
            .expressiveInteractiveScale(
                hovered = hovered && enabled,
                pressed = pressed && enabled,
                focused = focused && enabled,
                hoverScale = 1.024f,
                pressScale = 0.956f,
            ),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text)
    }
}
