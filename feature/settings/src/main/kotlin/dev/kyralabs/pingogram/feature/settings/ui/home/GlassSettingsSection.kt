package dev.kyralabs.pingogram.feature.settings.ui.home

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.scale
import dev.kyralabs.pingogram.core.ui.glass.GlassSprings
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.glass.GlassButton
import dev.kyralabs.pingogram.core.ui.glass.GlassChip
import dev.kyralabs.pingogram.core.ui.glass.GlassProgressBar
import dev.kyralabs.pingogram.core.ui.glass.LocalGlassBackdrop
import dev.kyralabs.pingogram.core.ui.glass.glassAuroraBackground
import dev.kyralabs.pingogram.core.ui.glass.glassBackdropSource
import dev.kyralabs.pingogram.core.ui.glass.rememberGlassBackdrop
import dev.kyralabs.pingogram.core.ui.glass.GlassRowShape
import dev.kyralabs.pingogram.core.ui.glass.GlassPanel
import dev.kyralabs.pingogram.core.ui.glass.GlassParams
import dev.kyralabs.pingogram.core.ui.glass.GlassSettings
import dev.kyralabs.pingogram.core.ui.glass.GlassSlider
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R
import java.util.Locale

/**
 * The liquid-glass parameters on the Appearance page (stage 1 on Settings home, moved
 * stage 2): the same 8 sliders as AiYuPlayer — refraction height/amount, chromatic
 * aberration, highlight, tint, sheen, blur, message blur (stage 4.6:
 * 消息模糊, the wallpaper blur behind message bubbles), saturation —
 * plus "Q弹强度" (bounce,
 * stage 2), writing [GlassSettings.params] live (every glass surface and spring in
 * the app follows at once) and persisting through [GlassSettings.save] when a drag
 * ends. Defaults are the player's tuned thin-surface values and the natural bounce;
 * "恢复默认" puts them all back, bounce included.
 */
@Composable
internal fun GlassSettingsSection(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val spacing = MaterialTheme.spacing
    // Stage 5.6: always copy from the CURRENT params, never the
    // composition snapshot — a stale snapshot rolled sibling sliders
    // back while dragging (背景模糊/消息模糊/极光强度串扰).
    fun update(transform: (GlassParams) -> GlassParams) {
        GlassSettings.params = transform(GlassSettings.params)
    }
    fun save() = GlassSettings.save(context)
    // AiYuPlayer custom background: SAF OpenDocument, persistable grant,
    // original image app-wide; restore returns to the aurora.
    val pickBackground = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? -> if (uri != null) GlassSettings.setBackground(context, uri) }

    GlassPanel(
        modifier = modifier.fillMaxWidth(),
        shape = GlassRowShape,
    ) {
        Column(
            Modifier.padding(spacing.large),
            verticalArrangement = Arrangement.spacedBy(spacing.extraSmall),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.settings_glass_title),
                    modifier = Modifier.weight(1f).semantics { heading() },
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                GlassButton(
                    onClick = {
                        update { GlassParams() }
                        save()
                    },
                    contentPadding = PaddingValues(horizontal = spacing.medium, vertical = spacing.small),
                ) {
                    Text(stringResource(R.string.settings_glass_reset), maxLines = 1, style = MaterialTheme.typography.labelLarge)
                }
            }
            GlassPreviewCard()
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_refraction_height),
                select = { it.refractionHeight },
                range = 0f..48f,
                format = { "%.0f".format(Locale.US, it) },
                onChange = { v -> update { it.copy(refractionHeight = v) } },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_refraction_amount),
                select = { it.refractionAmount },
                range = 0f..56f,
                format = { "%.0f".format(Locale.US, it) },
                onChange = { v -> update { it.copy(refractionAmount = v) } },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_chromatic_aberration),
                select = { it.chromaticAberration },
                range = 0f..1.5f,
                format = { "%.2f".format(Locale.US, it) },
                onChange = { v -> update { it.copy(chromaticAberration = v) } },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_highlight),
                select = { it.highlight },
                range = 0f..2f,
                format = { "%.2f".format(Locale.US, it) },
                onChange = { v -> update { it.copy(highlight = v) } },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_rim),
                select = { it.rimIntensity.coerceIn(0f, 2f) },
                range = 0f..2f,
                format = { "%.2f".format(Locale.US, it) },
                onChange = { v -> update { it.copy(rimIntensity = v) } },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_tint),
                select = { it.tintScale },
                range = 0f..3f,
                format = { "%.2f".format(Locale.US, it) },
                onChange = { v -> update { it.copy(tintScale = v) } },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_sheen),
                select = { it.sheen },
                range = 0f..0.4f,
                format = { "%.2f".format(Locale.US, it) },
                onChange = { v -> update { it.copy(sheen = v) } },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_background_blur),
                select = { it.blur },
                range = 0f..12f,
                format = { "%.1f".format(Locale.US, it) },
                onChange = { v -> update { it.copy(blur = v) } },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_message_blur),
                select = { it.messageBlur.coerceIn(0f, 24f) },
                range = 0f..24f,
                format = { "%.0f".format(Locale.US, it) },
                onChange = { v -> update { it.copy(messageBlur = v) } },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_pinned_bar),
                select = { it.pinnedBarOpacity.coerceIn(0f, 0.85f) },
                range = 0f..0.85f,
                format = { "%.0f%%".format(Locale.US, it * 100f) },
                onChange = { v -> update { it.copy(pinnedBarOpacity = v) } },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_saturation),
                select = { it.saturation },
                range = 0.5f..2.5f,
                format = { "%.2f".format(Locale.US, it) },
                onChange = { v -> update { it.copy(saturation = v) } },
                onFinished = ::save,
            )
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_aurora_strength),
                select = { it.backgroundStrength },
                range = 0f..1.5f,
                format = { "%.0f%%".format(Locale.US, it * 100f) },
                onChange = { v -> update { it.copy(backgroundStrength = v) } },
                onFinished = ::save,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.settings_glass_global_wallpaper),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                GlassButton(
                    onClick = { pickBackground.launch(arrayOf("image/*")) },
                    contentPadding = PaddingValues(horizontal = spacing.medium, vertical = spacing.small),
                ) { Text(stringResource(R.string.settings_glass_pick_image), maxLines = 1, style = MaterialTheme.typography.labelLarge) }
                if (GlassSettings.backgroundUri != null) {
                    GlassButton(
                        onClick = { GlassSettings.setBackground(context, null) },
                        modifier = Modifier.padding(start = spacing.small),
                        contentPadding = PaddingValues(horizontal = spacing.medium, vertical = spacing.small),
                    ) { Text(stringResource(R.string.settings_glass_clear_wallpaper), maxLines = 1, style = MaterialTheme.typography.labelLarge) }
                }
            }
            if (GlassSettings.backgroundUri != null && GlassSettings.customBackgroundFailed) {
                Text(
                    text = stringResource(R.string.settings_glass_wallpaper_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_wallpaper_blur),
                select = { it.backgroundBlur.coerceIn(0f, 20f) },
                range = 0f..20f,
                format = { "%.0f".format(Locale.US, it) },
                onChange = { v -> update { it.copy(backgroundBlur = v) } },
                onFinished = ::save,
            )
            // Stage 5.7: Q弹 had no visible feedback where it is tuned;
            // this pill pops with the live spring on tap (and re-pops
            // when the slider settles) so the strength is seen at once.
            var bouncePops by remember { mutableIntStateOf(0) }
            val bounceScale = remember { Animatable(1f) }
            LaunchedEffect(bouncePops) {
                if (bouncePops > 0) {
                    bounceScale.snapTo(0.82f)
                    bounceScale.animateTo(1f, GlassSprings.pop)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(R.string.settings_glass_bounce_preview),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                )
                GlassButton(
                    onClick = { bouncePops++ },
                    modifier = Modifier.scale(bounceScale.value),
                    contentPadding = PaddingValues(horizontal = spacing.large, vertical = spacing.small),
                ) { Text(stringResource(R.string.settings_glass_bounce_try), maxLines = 1, style = MaterialTheme.typography.labelLarge) }
            }
            GlassParamSlider(
                label = stringResource(R.string.settings_glass_bounce),
                select = { it.bounce },
                range = 0f..1f,
                format = { "%.0f%%".format(Locale.US, it * 100f) },
                onChange = { v -> update { it.copy(bounce = v) } },
                onFinished = { save(); bouncePops++ },
            )
        }
    }
}

/** One parameter: its label and value on a line, the glass slider under them. */
@Composable
private fun GlassParamSlider(
    label: String,
    select: (GlassParams) -> Float,
    range: ClosedFloatingPointRange<Float>,
    format: (Float) -> String,
    onChange: (Float) -> Unit,
    onFinished: () -> Unit,
) {
    // Stage 9.5 (owner: 界面乱跳的比较多，就是整体界面): each row
    // reads GlassSettings.params itself, so dragging one slider
    // recomposes that row (and redraws the glass surfaces, which read
    // params in the draw phase) instead of the whole section — the
    // parent used to read params and rebuilt every slider, the
    // preview card and its backdrop on every drag frame. The label
    // row keeps a minimum height and the value a minimum width, so a
    // value changing digit count (9 -> 10, 99% -> 100%) cannot shift
    // the label or the rows under it, while large fonts still grow
    // the row instead of being clipped (R29).
    val value = select(GlassSettings.params)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(
            text = format(value),
            modifier = Modifier.widthIn(min = 56.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
    GlassSlider(
        value = value,
        valueRange = range,
        onValueChange = onChange,
        onValueChangeFinished = onFinished,
        modifier = Modifier.fillMaxWidth(),
        // R17: TalkBack hears the parameter name and its formatted
        // value, not a bare percentage.
        contentDescription = label,
        stateDescription = format(value),
    )
}

/**
 * Stage 9.4 (owner: 外观那边加一个液态玻璃预览，这样调节玻璃参数
 * 可视化比较好): a live sample at the top of the glass section — a
 * glass card, pill button, chips, a slider and a progress bar over the
 * real wallpaper/aurora, recorded into its own backdrop so every
 * sample refracts the scene behind it. Every parameter slider below
 * writes [GlassSettings.params] live, and canonical glass reads it on
 * each draw, so the preview follows the finger with no extra wiring:
 * refraction, dispersion, highlight, rim, tint, sheen, blur and
 * saturation all show at once. The sample slider is local-only.
 */
@Composable
private fun GlassPreviewCard() {
    val backdrop = rememberGlassBackdrop()
    var sample by remember { mutableFloatStateOf(0.6f) }
    val spacing = MaterialTheme.spacing
    Box(Modifier.fillMaxWidth().heightIn(min = 168.dp)) {
        // The recorded scene is a sibling under the samples, never their
        // parent: a sample inside the recording would refract itself.
        Box(Modifier.matchParentSize().glassBackdropSource(backdrop).glassAuroraBackground())
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
            Column(
                Modifier.fillMaxWidth().padding(spacing.medium).clearAndSetSemantics {},
                verticalArrangement = Arrangement.spacedBy(spacing.small),
            ) {
                GlassPanel(Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.settings_glass_preview_title),
                        modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.small),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.small),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GlassButton(onClick = {}) {
                        Text(stringResource(R.string.settings_glass_preview_button), maxLines = 1, style = MaterialTheme.typography.labelLarge)
                    }
                    GlassChip(selected = true, onClick = {}, label = stringResource(R.string.settings_glass_preview_selected))
                    GlassChip(selected = false, onClick = {}, label = stringResource(R.string.settings_glass_preview_unselected))
                }
                GlassSlider(
                    value = sample,
                    valueRange = 0f..1f,
                    onValueChange = { sample = it },
                    onValueChangeFinished = {},
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassProgressBar(progress = { sample }, buffered = { 0.85f }, showKnob = true)
            }
        }
    }
}
