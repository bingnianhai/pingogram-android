package dev.kyralabs.pingogram.ui

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dev.kyralabs.pingogram.R
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.GlassRowShape
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlassInteractive
import dev.kyralabs.pingogram.core.ui.theme.isAmoledBlack
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.ui.proxy.AppPickerOverlay
import dev.kyralabs.pingogram.ui.proxy.ProxyEngine
import dev.kyralabs.pingogram.ui.proxy.ProxyLogOverlay
import dev.kyralabs.pingogram.ui.proxy.ProxyMode
import dev.kyralabs.pingogram.ui.proxy.ProxyNode
import dev.kyralabs.pingogram.ui.proxy.ProxyViewModel
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * The Proxy tab (stage 5.2): subscription import, latency-sorted node list,
 * an explicit connect/disconnect button, three modes （仅本应用 / 全局 /
 * 自定义应用）, a custom-app picker and a log viewer with redacted export.
 * Connection work lives in ProxyEngine; this screen only renders state and
 * launches the system VPN consent dialog when the ViewModel hands back an
 * intent.
 *
 * Every component here — connect capsule, mode segments, input, buttons,
 * node rows, badges — is canonicalGlass (the floating bar's material, owner
 * iron rule): no Material cards, switches, checkboxes, borders or fake
 * highlights.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod") // One screen: connect, mode, subscription, nodes.
@Composable
internal fun ProxyScreen(
    modifier: Modifier = Modifier,
    viewModel: ProxyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    var showApps by remember { mutableStateOf(false) }
    var showLog by remember { mutableStateOf(false) }

    val vpnLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        viewModel.onVpnPermissionResult(result.resultCode == Activity.RESULT_OK)
    }
    // Connect / node tap / mode switch may all need VPN consent first; the
    // ViewModel returns the intent to launch, or null when it connected (or
    // refused) directly.
    fun launchVpnConsent(intent: Intent?) {
        intent?.let { vpnLauncher.launch(it) }
    }

    val phase = state.phase
    val engineError = state.engineState?.error?.takeIf {
        phase == ProxyEngine.Phase.FAILED && it.isNotBlank()
    }

    Box(
        modifier.fillMaxSize().then(
            // UI-33: AMOLED black pages are true black.
            // Stage 10.2: no gradient layer; the shell's wallpaper (or plain
            // surface) is the page background. AMOLED stays true black.
            if (isAmoledBlack()) Modifier.background(colors.surface) else Modifier,
        ),
    ) {
        LazyColumn(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding(),
            contentPadding = PaddingValues(
                start = spacing.large, end = spacing.large,
                top = spacing.extraLarge, bottom = 88.dp, // clears the floating bar
            ),
            verticalArrangement = Arrangement.spacedBy(spacing.small),
        ) {
            item {
                Text(
                    text = stringResource(R.string.proxy_title),
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.displaySmallEmphasized,
                    color = colors.onSurface,
                )
                Spacer(Modifier.height(spacing.medium))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ProxyGlassBadge(
                        text = when (phase) {
                            ProxyEngine.Phase.CONNECTED -> stringResource(R.string.proxy_running)
                            ProxyEngine.Phase.CONNECTING -> stringResource(R.string.proxy_connecting_badge)
                            ProxyEngine.Phase.FAILED -> stringResource(R.string.proxy_failed_badge)
                            ProxyEngine.Phase.DISCONNECTED ->
                                if (state.coreAvailable) {
                                    stringResource(R.string.proxy_core_ready)
                                } else {
                                    stringResource(R.string.proxy_core_missing)
                                }
                        },
                        selected = phase == ProxyEngine.Phase.CONNECTED,
                    )
                    state.coreVersion?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Spacer(Modifier.height(spacing.large))

                // The one big explicit connect/disconnect capsule.
                ConnectButton(
                    phase = phase,
                    connectedNodeName = state.engineState?.nodeName,
                    selectedNodeName = state.selectedName,
                    latencyMs = (state.engineState?.nodeKey ?: state.selectedKey)
                        ?.let { state.latencies[it] },
                    modeLabel = stringResource(state.mode.labelRes()),
                    hasSelection = state.selectedNode != null,
                ) {
                    when (phase) {
                        ProxyEngine.Phase.CONNECTED,
                        ProxyEngine.Phase.CONNECTING,
                        -> viewModel.disconnect()
                        ProxyEngine.Phase.DISCONNECTED,
                        ProxyEngine.Phase.FAILED,
                        -> launchVpnConsent(viewModel.connect())
                    }
                }
                (engineError ?: state.error)?.let { message ->
                    Spacer(Modifier.height(spacing.small))
                    Text(
                        message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error,
                    )
                }
                Spacer(Modifier.height(spacing.large))

                // Mode: three glass segments in one glass pill.
                Row(
                    Modifier.fillMaxWidth()
                        .selectableGroup()
                        .canonicalGlass(
                            shape = RoundedCornerShape(50),
                            tint = GlassTint.Surface,
                            sampling = GlassSampling.Half,
                        )
                        .padding(spacing.extraSmall),
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                ) {
                    ProxyMode.entries.forEach { mode ->
                        val selected = mode == state.mode
                        Box(
                            Modifier.weight(1f)
                                .canonicalGlassInteractive(
                                    shape = RoundedCornerShape(50),
                                    tint = if (selected) {
                                        GlassTint.SelectedStrong
                                    } else {
                                        GlassTint.Transparent
                                    },
                                    sampling = GlassSampling.Half,
                                )
                                .selectable(selected = selected, role = Role.RadioButton) {
                                    launchVpnConsent(viewModel.setMode(mode))
                                }
                                .semantics { this.selected = selected }
                                .heightIn(min = 48.dp).padding(vertical = spacing.small),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                stringResource(mode.labelRes()),
                                style = if (selected) {
                                    MaterialTheme.typography.labelLargeEmphasized
                                } else {
                                    MaterialTheme.typography.labelLarge
                                },
                                color = colors.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(spacing.small))
                Text(
                    when (state.mode) {
                        ProxyMode.APP_ONLY -> stringResource(R.string.proxy_mode_app_only_desc)
ProxyMode.GLOBAL -> stringResource(R.string.proxy_mode_global_desc)
ProxyMode.CUSTOM -> stringResource(R.string.proxy_mode_custom_desc)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
                Spacer(Modifier.height(spacing.small))
                // Stage 7.5: auto-restore is an explicit opt-in, default
                // off. Without it the core/VPN never start by themselves
                // and never fight an external proxy app for the VPN slot.
                val autoRestoreState = stringResource(
                    if (state.autoRestore) R.string.proxy_state_on else R.string.proxy_state_off,
                )
                Row(
                    Modifier.fillMaxWidth()
                        .canonicalGlassInteractive(
                            shape = GlassRowShape,
                            tint = GlassTint.Surface,
                            sampling = GlassSampling.Half,
                        )
                        .toggleable(
                            value = state.autoRestore,
                            role = Role.Switch,
                        ) { viewModel.setAutoRestore(it) }
                        .semantics {
stateDescription = autoRestoreState
                        }
                        .padding(horizontal = spacing.large, vertical = spacing.medium),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.proxy_auto_restore),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                        )
                        Text(
                            stringResource(R.string.proxy_auto_restore_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.size(spacing.medium))
                    ProxyGlassBadge(
                        text = stringResource(if (state.autoRestore) R.string.proxy_on else R.string.proxy_off),
                        selected = state.autoRestore,
                    )
                }
                if (state.mode == ProxyMode.CUSTOM) {
                    Spacer(Modifier.height(spacing.small))
                    Row(
                        Modifier.fillMaxWidth()
                            .canonicalGlassInteractive(
                                shape = GlassRowShape,
                                tint = GlassTint.Surface,
                                sampling = GlassSampling.Half,
                            )
                            .clickable { showApps = true }
                            .padding(horizontal = spacing.large, vertical = spacing.medium),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            stringResource(R.string.proxy_selected_apps, state.customApps.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.onSurface,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(R.string.proxy_choose_apps),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.primary,
                            )
                            Icon(
                                painter = painterResource(UiR.drawable.ic_chevron_right),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(MaterialTheme.sizes.inlineIcon),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(spacing.large))
            }
            item {
                // Subscription input: glass field, no Material TextField chrome.
                val subscriptionHint = stringResource(
                    if (state.nodes.isEmpty()) {
                        R.string.proxy_subscription_hint
                    } else {
                        R.string.proxy_subscription_saved_hint
                    },
                )
                Box(
                    Modifier.fillMaxWidth()
                        .canonicalGlass(
                            shape = GlassRowShape,
                            tint = GlassTint.Surface,
                            sampling = GlassSampling.Half,
                        )
                        .padding(horizontal = spacing.large, vertical = spacing.medium),
                ) {
                    if (state.url.isEmpty()) {
                        Text(
                            subscriptionHint,
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = state.url,
                        onValueChange = viewModel::onUrlChange,
                        modifier = Modifier.fillMaxWidth().semantics {
                            contentDescription = subscriptionHint
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                        cursorBrush = SolidColor(colors.primary),
                        singleLine = true,
                    )
                }
                Spacer(Modifier.height(spacing.small))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(spacing.small),
                    verticalArrangement = Arrangement.spacedBy(spacing.small),
                ) {
                    ProxyGlassPillButton(
                        text = stringResource(if (state.importing) R.string.proxy_importing else R.string.proxy_import),
                        selected = true,
                    ) { viewModel.importSubscription() }
                    ProxyGlassPillButton(
                        text = if (state.testing) {
                            stringResource(R.string.proxy_testing, state.testedCount, state.testTotal)
                        } else {
                            stringResource(R.string.proxy_test_latency)
                        },
                        selected = false,
                    ) { viewModel.testLatencies() }
                    if (state.nodes.isNotEmpty()) {
                        ProxyGlassPillButton(text = stringResource(R.string.proxy_clear), selected = false) {
                            viewModel.clearSubscription()
                        }
                    }
                }
                state.status?.let {
                    Spacer(Modifier.height(spacing.small))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.primary)
                }
                Spacer(Modifier.height(spacing.small))
                // Log entry sits above the node list so it stays reachable
                // however many nodes the subscription has.
                Row(
                    Modifier.fillMaxWidth()
                        .canonicalGlassInteractive(
                            shape = GlassRowShape,
                            tint = GlassTint.Surface,
                            sampling = GlassSampling.Half,
                        )
                        .clickable { showLog = true }
                        .padding(horizontal = spacing.large, vertical = spacing.medium),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.proxy_log),
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.proxy_view_export),
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.primary,
                        )
                        Icon(
                            painter = painterResource(UiR.drawable.ic_chevron_right),
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(MaterialTheme.sizes.inlineIcon),
                        )
                    }
                }
                Spacer(Modifier.height(spacing.medium))
            }
                items(state.nodes, key = { it.identityKey }) { node ->
                NodeRow(
                    node = node,
                    selected = node.identityKey == state.selectedKey,
                    connected = phase == ProxyEngine.Phase.CONNECTED &&
                        node.identityKey == state.engineState?.nodeKey,
                    latency = state.latencies[node.identityKey],
                    latencyTested = state.latencies.containsKey(node.identityKey),
                ) { launchVpnConsent(viewModel.selectNode(node)) }
            }
            if (state.nodes.isEmpty()) {
                item {
                    Box(
                        Modifier.fillMaxWidth()
                            .canonicalGlass(
                                shape = GlassRowShape,
                                tint = GlassTint.Surface,
                                sampling = GlassSampling.Half,
                            )
                            .padding(spacing.large),
                    ) {
                        Column {
                            Icon(
                                painter = painterResource(UiR.drawable.ic_public),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(40.dp),
                            )
                            Spacer(Modifier.height(spacing.medium))
                            Text(
                                stringResource(R.string.proxy_empty_title),
                                style = MaterialTheme.typography.titleLargeEmphasized,
                                color = colors.onSurface,
                            )
                            Spacer(Modifier.height(spacing.small))
                            Text(
stringResource(R.string.proxy_empty_body),
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        if (showApps) {
            AppPickerOverlay(
                selected = state.customApps,
                onToggle = viewModel::toggleApp,
                onClose = { showApps = false },
            )
        }
        if (showLog) {
            ProxyLogOverlay(
                viewModel = viewModel,
                onClose = { showLog = false },
            )
        }
    }
}

/**
 * The full-width glass connect capsule. Its label is the connection state:
 * 连接 / 连接中… / 已连接 · 节点 · 延迟（点击断开）/ 连接失败，点击重试.
 */
@Composable
private fun ConnectButton(
    phase: ProxyEngine.Phase,
    connectedNodeName: String?,
    selectedNodeName: String?,
    latencyMs: Int?,
    modeLabel: String,
    hasSelection: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    val tint = when (phase) {
        ProxyEngine.Phase.CONNECTED -> GlassTint.Primary
        ProxyEngine.Phase.CONNECTING -> GlassTint.Selected
        ProxyEngine.Phase.FAILED -> GlassTint.Error
        ProxyEngine.Phase.DISCONNECTED ->
            if (hasSelection) GlassTint.SelectedStrong else GlassTint.Surface
    }
    val mainColor = when (phase) {
        ProxyEngine.Phase.CONNECTED -> colors.onPrimary
        ProxyEngine.Phase.FAILED -> colors.onErrorContainer
        else -> colors.onSurface
    }
    val subColor = when (phase) {
        // No hard-coded alpha: hierarchy is the type scale, not a veil.
        ProxyEngine.Phase.CONNECTED -> colors.onPrimary
        ProxyEngine.Phase.FAILED -> colors.onErrorContainer
        else -> colors.onSurfaceVariant
    }
    val nodeName = connectedNodeName ?: selectedNodeName
    val mainText = when (phase) {
        ProxyEngine.Phase.CONNECTED -> buildString {
            append(stringResource(R.string.proxy_connected))
            nodeName?.let { append(" · $it") }
            latencyMs?.let { append(" · ${it}ms") }
        }
        ProxyEngine.Phase.CONNECTING -> stringResource(R.string.proxy_connecting)
        ProxyEngine.Phase.FAILED -> stringResource(R.string.proxy_connect_failed_retry)
        ProxyEngine.Phase.DISCONNECTED -> stringResource(R.string.proxy_connect)
    }
    val subText = when (phase) {
        ProxyEngine.Phase.CONNECTED -> stringResource(R.string.proxy_tap_disconnect, modeLabel)
        ProxyEngine.Phase.CONNECTING ->
            listOfNotNull(nodeName, stringResource(R.string.proxy_mode_suffix, modeLabel), stringResource(R.string.proxy_tap_cancel)).joinToString(" · ")
        ProxyEngine.Phase.FAILED ->
            listOfNotNull(nodeName, stringResource(R.string.proxy_mode_suffix, modeLabel)).joinToString(" · ")
        ProxyEngine.Phase.DISCONNECTED ->
            if (hasSelection) {
                listOfNotNull(nodeName, stringResource(R.string.proxy_mode_suffix, modeLabel)).joinToString(" · ")
            } else {
                stringResource(R.string.proxy_pick_node_first)
            }
    }
    Box(
        Modifier.fillMaxWidth()
            .canonicalGlassInteractive(
                shape = RoundedCornerShape(50),
                tint = tint,
                sampling = GlassSampling.Half,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.large, vertical = spacing.large),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                mainText,
                style = MaterialTheme.typography.titleLargeEmphasized,
                color = mainColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (subText.isNotBlank()) {
                Spacer(Modifier.height(spacing.extraSmall))
                Text(
                    subText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun NodeRow(
    node: ProxyNode,
    selected: Boolean,
    connected: Boolean,
    latency: Int?,
    latencyTested: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    Row(
        Modifier.fillMaxWidth()
            .canonicalGlassInteractive(
                shape = GlassRowShape,
                tint = if (selected) GlassTint.Selected else GlassTint.Surface,
                sampling = GlassSampling.Half,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = spacing.large, vertical = spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.small),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                node.name,
                style = if (selected) {
                    MaterialTheme.typography.titleMediumEmphasized
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${node.server}:${node.port}",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ProxyGlassBadge(text = protocolBadge(node.protocol), selected = selected)
        ProxyGlassBadge(
            text = when {
                !latencyTested -> stringResource(R.string.proxy_untested)
                latency != null -> "${latency}ms"
                else -> stringResource(R.string.proxy_timeout)
            },
            selected = latency != null,
        )
        if (connected) {
            Box(
                Modifier.size(28.dp)
                    .canonicalGlass(
                        shape = CircleShape,
                        tint = GlassTint.Primary,
                        sampling = GlassSampling.Half,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_check),
                    contentDescription = null,
                    tint = colors.onPrimary,
                    modifier = Modifier.size(MaterialTheme.sizes.inlineIcon),
                )
            }
        }
    }
}

private fun protocolBadge(protocol: String): String = when (protocol.lowercase()) {
    "hysteria2", "hy2" -> "HY2"
    "shadowsocks" -> "SS"
    else -> protocol.uppercase()
}

/** Shared glass pill button for the proxy screens (picker/log overlays too). */
@Composable
internal fun ProxyGlassPillButton(text: String, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    Box(
        Modifier
            .canonicalGlassInteractive(
                shape = RoundedCornerShape(50),
                tint = if (selected) GlassTint.SelectedStrong else GlassTint.Surface,
                sampling = GlassSampling.Half,
            )
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = spacing.large, vertical = spacing.small),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
    }
}

@Composable
internal fun ProxyGlassBadge(text: String, selected: Boolean) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    Box(
        Modifier
            .canonicalGlass(
                shape = RoundedCornerShape(50),
                tint = if (selected) GlassTint.Selected else GlassTint.SurfaceHighest,
                sampling = GlassSampling.Half,
            )
            .padding(horizontal = spacing.medium, vertical = spacing.extraSmall),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = colors.onSurface)
    }
}

/** The mode's display name as a string resource (logs keep their own text). */
private fun ProxyMode.labelRes(): Int = when (this) {
    ProxyMode.APP_ONLY -> R.string.proxy_mode_app_only
    ProxyMode.GLOBAL -> R.string.proxy_mode_global
    ProxyMode.CUSTOM -> R.string.proxy_mode_custom
}
