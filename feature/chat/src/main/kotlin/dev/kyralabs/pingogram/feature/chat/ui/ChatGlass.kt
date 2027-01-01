package dev.kyralabs.pingogram.feature.chat.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.component.EmptyState
import dev.kyralabs.pingogram.core.ui.glass.GlassIconButton
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassSettings
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.core.ui.illustration.IllustrationScene
import dev.kyralabs.pingogram.core.ui.theme.spacing

// Liquid glass for the conversation (stage 2): every button and floating surface of the chat page is
// glass, sampling the messages scrolling behind it through the app backdrop (LocalGlassBackdrop).
// Surfaces in a separate window (bottom sheets, dropdown popups) cannot sample that backdrop, so
// they pass GlassSampling.Fallback and get the translucent tint + highlight fallback instead.
//
// Stage 4.2b: tint is a semantic GlassTint role and sampling a GlassSampling tier — no raw colour,
// alpha or refraction scale crosses this wrapper either. Floating chat chrome defaults to the Half
// tier (true half-resolution sampling); only the bottom bar is Full.
//
// Stage 10.2: no gradient layer anywhere in feature/chat. A page root is
// the plain theme surface, or clear over the shell's global wallpaper
// (chatPageBackground); inside a conversation the user's chat wallpaper
// is the scene and the root stays solid surface under it. Every chrome
// surface is canonicalGlass (thin tint, true refraction at its tier,
// zero stroke); list rows and bubbles sample at Half, never Full, and
// repeated rows inside a sheet or panel take Fallback.

/** The chat page's glass surface: clipped to [shape], refracting the backdrop at [sampling]. */
@Composable
internal fun Modifier.chatGlass(
    shape: Shape,
    tint: GlassTint = GlassTint.Surface,
    sampling: GlassSampling = GlassSampling.Half,
): Modifier =
    clip(shape).canonicalGlass(
        shape = shape,
        tint = tint,
        sampling = sampling,
    )

/**
 * A chat sub-page's root (topics, bookmarks, scheduled, export, …):
 * opaque plain surface so the page slides as one layer, or clear where
 * a global wallpaper is set and decoded — the shell already paints and
 * records that wallpaper behind the pages, so the page's glass rows
 * refract the same scene the eye sees, with no second background layer
 * of its own. A wallpaper whose decode failed counts as none (the
 * sheet's rule), never a bare page over a dead image.
 */
@Composable
internal fun Modifier.chatPageBackground(): Modifier {
    val wallpaper = GlassSettings.hasCustomBackgroundBitmap
    return if (wallpaper) this else background(MaterialTheme.colorScheme.surface)
}

/**
 * An empty / error state on the canonical glass card (stage 10.2): the
 * shared [EmptyState] illustration and text, on a Fallback-tier glass
 * panel instead of bare over the page. Fallback, not Half: the panel
 * is most of the screen and there is nothing behind it worth a lens.
 */
@Composable
internal fun ChatGlassEmptyState(
    scene: IllustrationScene,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Box(
        modifier
            .padding(MaterialTheme.spacing.medium)
            .chatGlass(
                shape = RoundedCornerShape(28.dp),
                tint = GlassTint.Surface,
                sampling = GlassSampling.Fallback,
            ),
    ) {
        EmptyState(scene = scene, title = title, body = body, action = action)
    }
}

/**
 * Field colours for a glass text field: Material's defaults with every
 * indicator clear. The glass alias already clears the container, but
 * not the underline — a flat Material rule under a glass pill is the
 * one non-glass stroke left on the field (stage 10.2).
 */
@Composable
internal fun chatGlassFieldColors(): TextFieldColors =
    TextFieldDefaults.colors(
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
        disabledIndicatorColor = Color.Transparent,
        errorIndicatorColor = Color.Transparent,
    )

/** [chatGlassFieldColors] for an outlined field: every border clear, zero stroke. */
@Composable
internal fun chatGlassOutlinedFieldColors(): TextFieldColors =
    OutlinedTextFieldDefaults.colors(
        focusedBorderColor = Color.Transparent,
        unfocusedBorderColor = Color.Transparent,
        disabledBorderColor = Color.Transparent,
        errorBorderColor = Color.Transparent,
    )

/**
 * A round glass icon button of [size] centred in the standard 48 dp touch target, so replacing a
 * Material icon button with glass moves nothing around it. [tint] defaults to the chat glass tint.
 */
@Composable
internal fun ChatGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 40.dp,
    tint: GlassTint = GlassTint.Surface,
    contentColor: Color = Color.Unspecified,
    sampling: GlassSampling = GlassSampling.Half,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.size(48.dp), contentAlignment = Alignment.Center) {
        GlassIconButton(
            onClick = onClick,
            enabled = enabled,
            size = size,
            tint = tint,
            contentColor = contentColor,
            shape = CircleShape,
            sampling = sampling,
            content = content,
        )
    }
}

/**
 * A message bubble on the canonical glass entry (stage 4.2): the bar's
 * own material, only the shape and the bubble's semantic tint role
 * ([GlassTint.BubbleOwn] / [GlassTint.BubbleOther] / selected / channel
 * / a sender hue, stage 4.2b) differ.
 *
 * Stage 4.6 (owner: 聊天消息没有液态玻璃元素 / 消息上的模糊要可以调节):
 * bubbles are real liquid glass now, not the fallback recipe — Half-tier
 * true refraction of the wallpaper behind them (the wallpaper-only
 * backdrop [dev.kyralabs.pingogram.feature.chat.ui.wallpaper.ConversationSheet]
 * provides via LocalGlassBackdrop, never the message recording the
 * bubbles sit in, so no self-sampling), the bar's highlight rim and
 * dispersion from the glass parameters, and the sampled wallpaper
 * blurred by the owner's 消息模糊 slider (GlassParams.messageBlur,
 * applied inside canonicalGlass for bubble tints). Only the visible
 * bubbles sample, at half resolution per axis. Where no wallpaper
 * backdrop is provided (separate-window previews) canonicalGlass
 * falls back to the surface recipe by itself.
 */
@Composable
internal fun Modifier.chatGlassBubble(
    tint: GlassTint,
    shape: Shape,
): Modifier =
    canonicalGlass(
        shape = shape,
        tint = tint,
        sampling = GlassSampling.Half,
    )
