package dev.kyralabs.pingogram.ui.proxy

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.R
import dev.kyralabs.pingogram.core.ui.component.RoundBackButton
import dev.kyralabs.pingogram.core.ui.glass.GlassRowShape
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlassInteractive
import dev.kyralabs.pingogram.core.ui.glass.glassAuroraBackground
import dev.kyralabs.pingogram.core.ui.theme.isAmoledBlack
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.ui.ProxyGlassPillButton
import dev.kyralabs.pingogram.core.ui.R as UiR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class PickableApp(
    val packageName: String,
    val label: String,
    val isSelf: Boolean,
)

/**
 * Stage 5.2 custom-mode app picker: a full-screen glass overlay listing the
 * launchable installed apps (icon + name + package), searchable, multi-select
 * with glass check circles — no Material checkbox/switch chrome anywhere.
 *
 * Ordering choice: this app is pinned first (labelled 本应用（Telegram 流量）),
 * then the apps that were already selected when the picker opened, then the
 * rest alphabetically. The sort key uses that opening snapshot, so ticking an
 * app never makes rows jump under the user's finger.
 *
 * Visibility comes from the manifest <queries> launcher declaration, or Android
 * 11+ package visibility hides most of the list.
 */
@Suppress("LongMethod") // Header, search and the app list in one overlay.
@Composable
internal fun AppPickerOverlay(
    selected: Set<String>,
    onToggle: (String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    var apps by remember { mutableStateOf<List<PickableApp>?>(null) }
    var query by remember { mutableStateOf("") }
    // Snapshot for the stable sort described above; toggles update `selected`.
    val initiallySelected = remember { selected }
    val iconCache = remember { mutableMapOf<String, ImageBitmap?>() }

    BackHandler(onBack = onClose)

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            loadPickableApps(context.applicationContext, initiallySelected)
        }
    }

    val selfKeyword = stringResource(R.string.proxy_self_keyword)
    val visible = remember(apps, query, selfKeyword) {
        val all = apps ?: emptyList()
        val needle = query.trim()
        if (needle.isEmpty()) {
            all
        } else {
            all.filter {
                it.label.contains(needle, ignoreCase = true) ||
                    it.packageName.contains(needle, ignoreCase = true) ||
                    (it.isSelf && selfKeyword.contains(needle, ignoreCase = true))
            }
        }
    }

    Box(
        modifier.fillMaxSize().then(
            if (isAmoledBlack()) Modifier.background(colors.surface) else Modifier.glassAuroraBackground(),
        ),
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = spacing.large),
        ) {
            Spacer(Modifier.height(spacing.extraLarge))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.small),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundBackButton(label = stringResource(R.string.proxy_back), onClick = onClose)
                Column(Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.proxy_choose_apps),
                        modifier = Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleLargeEmphasized,
                        color = colors.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.proxy_picker_selected, selected.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                ProxyGlassPillButton(text = stringResource(R.string.proxy_done), selected = true, onClick = onClose)
            }
            Spacer(Modifier.height(spacing.medium))
            // Search field: glass, no Material TextField chrome.
            val searchHint = stringResource(R.string.proxy_search_apps)
            Box(
                Modifier.fillMaxWidth()
                    .canonicalGlass(
                        shape = RoundedCornerShape(50),
                        tint = GlassTint.Surface,
                        sampling = GlassSampling.Half,
                    )
                    .padding(horizontal = spacing.large, vertical = spacing.medium),
            ) {
                if (query.isEmpty()) {
                    Text(
                        searchHint,
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = searchHint },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    singleLine = true,
                )
            }
            Spacer(Modifier.height(spacing.small))
            when {
                apps == null -> GlassNotice(stringResource(R.string.proxy_loading_apps))
                visible.isEmpty() -> GlassNotice(stringResource(R.string.proxy_no_matching_apps))
                else -> LazyColumn(
                    Modifier.fillMaxWidth().weight(1f),
                    contentPadding = PaddingValues(bottom = spacing.large),
                    verticalArrangement = Arrangement.spacedBy(spacing.small),
                ) {
                    items(visible, key = { it.packageName }) { app ->
                        AppRow(
                            app = app,
                            checked = app.packageName in selected,
                            iconCache = iconCache,
                        ) { onToggle(app.packageName) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassNotice(text: String) {
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    Box(
        Modifier.fillMaxWidth()
            .canonicalGlass(
                shape = GlassRowShape,
                tint = GlassTint.Surface,
                sampling = GlassSampling.Half,
            )
            .padding(spacing.large),
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun AppRow(
    app: PickableApp,
    checked: Boolean,
    iconCache: MutableMap<String, ImageBitmap?>,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val spacing = MaterialTheme.spacing
    // Icons load off the composition thread (package-manager IPC + bitmap
    // decode per row used to jank scrolling) and cache with a hard cap.
    val iconState by produceState<ImageBitmap?>(
        initialValue = iconCache[app.packageName],
        app.packageName,
    ) {
        if (!iconCache.containsKey(app.packageName)) {
            val loaded = withContext(Dispatchers.IO) {
                loadAppIcon(context.applicationContext, app.packageName)
            }
            if (iconCache.size >= 128) iconCache.remove(iconCache.keys.firstOrNull())
            iconCache[app.packageName] = loaded
            value = loaded
        }
    }
    val icon = iconState
    val checkedDescription = stringResource(
        if (checked) R.string.proxy_checked else R.string.proxy_unchecked,
    )
    Row(
        Modifier.fillMaxWidth()
            .canonicalGlassInteractive(
                shape = GlassRowShape,
                tint = if (checked) GlassTint.Selected else GlassTint.Surface,
                sampling = GlassSampling.Half,
            )
            .toggleable(value = checked, role = Role.Checkbox) { onClick() }
            .semantics { stateDescription = checkedDescription }
            .padding(horizontal = spacing.large, vertical = spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.medium),
    ) {
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)),
            )
        } else {
            Box(
                Modifier.size(48.dp)
                    .canonicalGlass(
                        shape = RoundedCornerShape(12.dp),
                        tint = GlassTint.SurfaceHighest,
                        sampling = GlassSampling.Fallback,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    app.label.take(1),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                if (app.isSelf) stringResource(R.string.proxy_self_app) else app.label,
                style = if (checked) {
                    MaterialTheme.typography.titleMediumEmphasized
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                if (app.isSelf) "${app.label} · ${app.packageName}" else app.packageName,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Glass check circle instead of a Material checkbox: filled primary
        // with a tick when selected, an empty glass disc when not. No border.
        Box(
            Modifier.size(28.dp)
                .canonicalGlass(
                    shape = CircleShape,
                    tint = if (checked) GlassTint.Primary else GlassTint.SurfaceHighest,
                    sampling = GlassSampling.Fallback,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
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

/**
 * Launchable, enabled apps only: system components without a launcher entry
 * would be noise in a per-app proxy list. This app is always included (it has
 * a launcher entry anyway) and pinned first.
 */
private fun loadPickableApps(
    context: Context,
    initiallySelected: Set<String>,
): List<PickableApp> {
    val packageManager = context.packageManager
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val launchable = runCatching {
        packageManager.queryIntentActivities(launcherIntent, 0)
            .map { it.activityInfo.packageName }
            .toSet()
    }.getOrDefault(emptySet())
    val installed = runCatching {
        packageManager.getInstalledApplications(0)
    }.getOrDefault(emptyList<ApplicationInfo>())
    return installed
        .filter { it.enabled && (it.packageName in launchable || it.packageName == context.packageName) }
        .map { info ->
            PickableApp(
                packageName = info.packageName,
                label = runCatching {
                    packageManager.getApplicationLabel(info).toString()
                }.getOrDefault(info.packageName),
                isSelf = info.packageName == context.packageName,
            )
        }
        .distinctBy { it.packageName }
        .sortedWith(
            compareBy(
                { app: PickableApp -> if (app.isSelf) 0 else 1 },
                { app: PickableApp -> if (app.packageName in initiallySelected) 0 else 1 },
                { app: PickableApp -> app.label.lowercase() },
            ),
        )
}

/** Renders the app icon (adaptive icons included) into a 48dp-ish bitmap. */
private fun loadAppIcon(context: Context, packageName: String): ImageBitmap? {
    val drawable: Drawable = runCatching {
        context.packageManager.getApplicationIcon(packageName)
    }.getOrNull() ?: return null
    return runCatching {
        val sizePx = (48 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        bitmap.asImageBitmap()
    }.getOrNull()
}
