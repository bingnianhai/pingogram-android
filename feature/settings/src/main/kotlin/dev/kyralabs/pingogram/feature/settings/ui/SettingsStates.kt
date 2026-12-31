package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.component.ListNotice
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialFilledTonalButton as FilledTonalButton
import dev.kyralabs.pingogram.core.ui.illustration.Illustrations
import dev.kyralabs.pingogram.core.ui.text.errorText
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.feature.settings.R

// What settings pages show while something loads and after it failed.

/**
 * Something loading: a [DelayedLoadingIndicator], which shows only if loading takes a moment (`docs/DESIGN_SYSTEM.md`
 * §5), and that screen readers announce as [description].
 */
@Composable
internal fun SettingsLoading(
    description: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(MaterialTheme.spacing.extraLarge),
        contentAlignment = Alignment.Center,
    ) {
        DelayedLoadingIndicator(Modifier.semantics { contentDescription = description })
    }
}

/**
 * Why something could not be loaded, as a [ListNotice] like every other list's failure (the error scene, a
 * `titleMediumEmphasized` title, the reason as its body announced politely), and a button to try again.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsError(
    error: DomainError,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListNotice(
        scene = Illustrations.s06,
        title = stringResource(R.string.settings_error_title),
        body = errorText(error),
        modifier = modifier,
        announce = LiveRegionMode.Polite,
    ) {
        FilledTonalButton(onClick = onRetry, shapes = ButtonDefaults.shapes()) {
            Text(stringResource(R.string.settings_retry))
        }
    }
}
