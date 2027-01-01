package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.ui.graphics.Color
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemShapes
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialLoadingIndicator as LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.core.ui.component.CategoryIconBadge
import dev.kyralabs.pingogram.core.ui.component.ConfirmationDialog
import dev.kyralabs.pingogram.core.ui.theme.CategoryColors
import dev.kyralabs.pingogram.feature.settings.R
import dev.kyralabs.pingogram.core.ui.R as UiR

// "Log out" at the end of Settings and its confirmation (REQUIREMENTS.md FR-A8); "Leave demo" in its place while the
// demo shows (docs/adr/0034-demo-mode-for-store-review.md).

/** Destructive, so in the error role; disabled with progress while logging out. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LogOutItem(
    isLoggingOut: Boolean,
    shapes: ListItemShapes,
    onClick: () -> Unit,
    isDemo: Boolean = false,
) {
    val loggingOut = stringResource(R.string.settings_logging_out)
    SettingsRow(
        title = stringResource(if (isDemo) R.string.settings_leave_demo else R.string.settings_log_out),
        shapes = shapes,
        supportingContent = {
            Text(
                stringResource(if (isDemo) R.string.settings_leave_demo_summary else R.string.settings_log_out_summary),
            )
        },
        trailingContent =
            if (isLoggingOut) {
                { LoadingIndicator(Modifier.semantics { contentDescription = loggingOut }) }
            } else {
                null
            },
        onClick = onClick,
        enabled = !isLoggingOut,
        colors = destructiveItemColors(),
        glassTint = GlassTint.Error,
        leading = { LogOutBadge(enabled = !isLoggingOut) },
    )
}

/** Log out's icon in Settings home's circle, on `errorContainer` (`docs/DESIGN_SYSTEM.md` §13.9). */
@Composable
private fun LogOutBadge(enabled: Boolean) {
    val colors = MaterialTheme.colorScheme
    CategoryIconBadge(
        icon = painterResource(UiR.drawable.ic_logout),
        colors = CategoryColors(colors.errorContainer, colors.onErrorContainer),
        enabled = enabled,
    )
}

/**
 * The colors of a destructive row in a [SettingsGroup]: its text in the error role, on its container; its icon, if
 * any, takes [SettingsIconTone.Error]. The container takes a tint of the error role too (`docs/DESIGN_SYSTEM.md`
 * §13.10), so the row reads as a warning before its text is read.
 */
@Composable
internal fun destructiveItemColors(): ListItemColors {
    val error = MaterialTheme.colorScheme.error
    // Stage 10.2: the row body is canonicalGlass GlassTint.Error (passed by
    // callers); no alpha-composited flat container.
    return settingsRowColors(
        contentColor = error,
        leadingContentColor = error,
        containerColor = Color.Transparent,
    )
}

/** The destructive confirmation ([ConfirmationDialog]). */
@Composable
internal fun LogOutDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isDemo: Boolean = false,
) {
    ConfirmationDialog(
        icon = UiR.drawable.ic_logout,
        title =
            stringResource(
                if (isDemo) R.string.settings_leave_demo_dialog_title else R.string.settings_log_out_dialog_title,
            ),
        text =
            stringResource(
                if (isDemo) R.string.settings_leave_demo_dialog_text else R.string.settings_log_out_dialog_text,
            ),
        confirm =
            stringResource(
                if (isDemo) R.string.settings_leave_demo_dialog_confirm else R.string.settings_log_out_dialog_confirm,
            ),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
