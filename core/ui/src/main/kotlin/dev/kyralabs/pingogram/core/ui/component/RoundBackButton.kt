package dev.kyralabs.pingogram.core.ui.component

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialFilledTonalIconButton as FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import dev.kyralabs.pingogram.core.ui.glass.GlassMaterialPlainTooltip as PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import dev.kyralabs.pingogram.core.ui.R

/**
 * Back in a page's top bar as a tonal circle (`docs/DESIGN_SYSTEM.md` §13.10, "Top bar"; owner decision 2026-11-19):
 * a [FilledTonalIconButton] with the same 42 dp disc and 48 dp touch target as every other glass icon button
 * (UI-37/UI-38; it used to force Material's 40 dp container, shrinking both), the back arrow (mirrored right to
 * left) named [label], with [label] as its tooltip. The bar places the touch target on the window margin.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RoundBackButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(label) } },
        state = rememberTooltipState(),
        modifier = modifier,
    ) {
        FilledTonalIconButton(
            onClick = onClick,
            shapes = IconButtonDefaults.shapes(),
        ) {
            Icon(painter = painterResource(R.drawable.ic_arrow_back), contentDescription = label)
        }
    }
}
