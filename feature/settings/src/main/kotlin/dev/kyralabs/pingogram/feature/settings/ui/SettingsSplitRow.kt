package dev.kyralabs.pingogram.feature.settings.ui

import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.ListItemShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.core.ui.component.CheckSwitch
import dev.kyralabs.pingogram.core.ui.component.performToggle
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreview
import dev.kyralabs.pingogram.core.ui.preview.PingogramPreviews
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R

/**
 * A setting that is on or off and has a page of its own (`docs/DESIGN_SYSTEM.md` §13.10 "Split row", owner decision
 * 2026-11-19): its [icon] where it has one and [title] over [summary] at the start, then a 1 dp divider in
 * `outlineVariant` and a [CheckSwitch]. Two touch targets: the text opens the page ([onOpen]; screen readers hear
 * "open [title]"), the switch toggles the setting in place with a `ToggleOn` or `ToggleOff` haptic, read as a switch
 * named [switchLabel].
 */
@Composable
internal fun SettingsSplitRow(
    title: String,
    checked: Boolean,
    shapes: ListItemShapes,
    onOpen: () -> Unit,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    @DrawableRes icon: Int? = null,
    switchLabel: String = title,
) {
    val haptics = LocalHapticFeedback.current
    val spacing = MaterialTheme.spacing
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
                .canonicalGlass(shape = shapes.shape, tint = GlassTint.ChatRow, sampling = GlassSampling.Half),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .clickable(
                    onClickLabel = stringResource(R.string.settings_split_row_open, title),
                    role = Role.Button,
                    onClick = onOpen,
                ).semantics { contentDescription = listOfNotNull(title, summary).joinToString(", ") },
        ) {
            // The text area reads as one button, named by the title and summary.
            SettingsListItem(
                modifier = Modifier.clearAndSetSemantics {},
                shapes = shapes,
                leadingContent = icon?.let { { SettingsItemIcon(it) } },
                supportingContent = summary?.let { { Text(it) } },
                colors = nestedItemColors(),
            ) { Text(title) }
        }
        GlassVerticalDivider(modifier = Modifier.padding(vertical = spacing.large))
        Box(
            modifier =
                Modifier
                    .fillMaxHeight()
                    .toggleable(value = checked, role = Role.Switch) { on ->
                        haptics.performToggle(on)
                        onCheckedChange(on)
                    }.semantics { contentDescription = switchLabel }
                    .minimumInteractiveComponentSize()
                    .padding(horizontal = spacing.large),
            contentAlignment = Alignment.Center,
        ) {
            CheckSwitch(checked = checked)
        }
    }
}

/**
 * A split row's end for a row that draws its own switch (a Focus profile's): the 1 dp divider in `outlineVariant`,
 * then [switch].
 */
@Composable
internal fun SplitEnd(switch: @Composable () -> Unit) {
    val spacing = MaterialTheme.spacing
    Row(
        modifier = Modifier.height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(spacing.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassVerticalDivider()
        switch()
    }
}

@PingogramPreviews
@Composable
private fun SettingsSplitRowPreview() {
    PingogramPreview {
        var on by remember { mutableStateOf(true) }
        SettingsSplitRow(
            title = "Raise to listen",
            summary = "Hold the phone to your ear to hear voice messages through the earpiece",
            checked = on,
            shapes = ListItemDefaults.shapes(),
            onOpen = {},
            onCheckedChange = { on = it },
            modifier = Modifier.padding(MaterialTheme.spacing.large),
        )
    }
}

/** The split row's divider: a 1 dp canonicalGlass pill, zero border. */
@Composable
private fun GlassVerticalDivider(modifier: Modifier = Modifier) {
    Box(
        modifier
            .width(1.dp)
            .fillMaxHeight()
            .canonicalGlass(shape = RoundedCornerShape(50), tint = GlassTint.SurfaceHighest, sampling = GlassSampling.Half),
    )
}
