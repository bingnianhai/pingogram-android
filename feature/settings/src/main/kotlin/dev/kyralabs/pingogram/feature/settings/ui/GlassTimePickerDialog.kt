package dev.kyralabs.pingogram.feature.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialDatePickerDialog as DatePickerDialog
import dev.kyralabs.pingogram.core.ui.theme.spacing

/**
 * A time picker in the same 28dp glass dialog as the date pickers (the
 * [DatePickerDialog] glass container), instead of Material's opaque
 * `TimePickerDialog`: [title] as the pickers' label, the [TimePicker] for
 * [state] under it, and the caller's confirm/dismiss buttons.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GlassTimePickerDialog(
    title: String,
    state: TimePickerState,
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
) {
    val spacing = MaterialTheme.spacing
    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = title,
                modifier =
                    Modifier
                        .align(Alignment.Start)
                        .padding(
                            start = spacing.extraLarge,
                            end = spacing.extraLarge,
                            top = spacing.extraLarge,
                            bottom = spacing.large,
                        ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
            )
            TimePicker(state = state, modifier = Modifier.padding(horizontal = spacing.extraLarge))
        }
    }
}
