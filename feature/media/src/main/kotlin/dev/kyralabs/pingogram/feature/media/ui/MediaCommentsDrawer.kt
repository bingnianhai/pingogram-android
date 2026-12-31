package dev.kyralabs.pingogram.feature.media.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.kyralabs.pingogram.core.ui.R as UiR
import dev.kyralabs.pingogram.core.ui.component.DelayedLoadingIndicator
import dev.kyralabs.pingogram.core.ui.theme.sizes
import dev.kyralabs.pingogram.core.ui.theme.spacing
import dev.kyralabs.pingogram.core.ui.theme.isDarkTheme
import dev.kyralabs.pingogram.core.ui.transition.isReducedMotion
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Stage 7.0 评论抽屉（参考图 media-ref-douyin-comments）：下半屏**白底圆角、不用液态玻璃**
 * （特皮规格明示；与 2026-12-31 UI 审计 UI-01 的玻璃化建议冲突，保留白底待特皮拍板，
 * 本轮只修暗色适配与硬编码色），标题「评论 N」+ 关闭 X，列表头像/名字/文本/图片缩略/时间，底部输入框
 * 「发条评论，说说你的感受」+ 发送。打开时视频继续播、不缩画面（本层只是盖在 pager 上的
 * overlay，不发暂停事件）；下拉标题区或点抽屉外关闭，且手势被本层吞掉、不误触竖滑翻页。
 *
 * 状态来自 [MediaViewerUiState.Content.comments]，三态严格分开（Stage 7.3）：
 * [MediaCommentsState.Unavailable]（真无评论功能）显示「作者未开启评论」且不可发；
 * [MediaCommentsState.Empty]（已开启、0 条）显示「抢个首评」可发；
 * [MediaCommentsState.Failed]（加载失败）显示错误+重试，不冒充未开启、不另弹吐司；
 * [MediaCommentsState.Loading] 小圈。关闭发 [MediaViewerEvent.CloseComments]，
 * 重试发 [MediaViewerEvent.RetryComments]，发送发 [MediaViewerEvent.SendComment]。
 */
@Composable
internal fun MediaCommentsDrawer(
    content: MediaViewerUiState.Content,
    onEvent: (MediaViewerEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = content.comments
    if (state is MediaCommentsState.Closed) return
    val close = { onEvent(MediaViewerEvent.CloseComments) }
    val palette = drawerPalette()
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var reboundJob by remember { mutableStateOf<Job?>(null) }
    // Stage 9.5: the drawer used to appear at full height in one
    // frame — the whole lower screen jumped. It now slides in by
    // layer translation only (no layout change, video untouched).
    // R28: reduced motion lands at once; semantics stay hidden until it arrives.
    val reducedMotion = isReducedMotion()
    val enterOffset = remember { Animatable(if (reducedMotion) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (!reducedMotion) {
            enterOffset.animateTo(0f, tween(280, easing = FastOutSlowInEasing))
        }
    }
    val entered by remember { derivedStateOf { enterOffset.value < 0.01f } }
    // R07: predictive back drags the drawer down with the gesture; cancelling
    // springs it back, completing closes (the layered BackHandler behind this
    // never sees the gesture while the drawer is composed).
    val predictiveOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    PredictiveBackHandler {
        try {
            it.collect { event -> predictiveOffset.snapTo(event.progress) }
            close()
        } finally {
            scope.launch { predictiveOffset.animateTo(0f, tween(220, easing = FastOutSlowInEasing)) }
        }
    }
    val closeThresholdPx = with(LocalDensity.current) { 120.dp.toPx() }
    Box(modifier.fillMaxSize()) {
        // 抽屉外区域：点按关闭；竖拖被吞，不落到 pager 翻页。
        Box(
            Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClickLabel = "关闭评论",
                ) { close() }
                // Swallow drags on both axes, not just vertical: a horizontal
                // swipe outside the drawer must not turn the page either.
                .pointerInput(Unit) {
                    detectDragGestures { change, _ -> change.consume() }
                },
        )
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.62f)
                .imePadding()
                .graphicsLayer {
                    translationY = dragOffset.coerceAtLeast(0f) +
                        (enterOffset.value + predictiveOffset.value) * size.height
                }
                .then(if (entered) Modifier else Modifier.clearAndSetSemantics { })
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(palette.background)
                // 抽屉本体吞掉点按，避免穿透到上面的关闭层。
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { },
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = MaterialTheme.spacing.small)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(RoundedCornerShape(50))
                    .background(palette.fill),
            )
            // 标题行可下拉关闭（抖音同款）；列表区滚动不与关闭手势抢。
            Row(
                Modifier
                    .fillMaxWidth()
                    .draggable(
                        state = rememberDraggableState { delta ->
                            dragOffset = (dragOffset + delta).coerceAtLeast(0f)
                        },
                        orientation = Orientation.Vertical,
                        // Re-grabbing cancels the rebound instead of fighting it.
                        onDragStarted = { reboundJob?.cancel() },
                        onDragStopped = { velocity ->
                            if (dragOffset > closeThresholdPx || velocity > 1200f) {
                                close()
                            } else {
                                reboundJob = scope.launch {
                                    animate(dragOffset, 0f) { value, _ ->
                                        dragOffset = value
                                    }
                                }
                            }
                        },
                    )
                    .padding(start = MaterialTheme.spacing.large, end = MaterialTheme.spacing.small, top = 14.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val count = content.current.replyCount
                    ?: (state as? MediaCommentsState.Loaded)?.comments?.size
                Text(
                    text = if (count != null) "评论 ${formatDouyinCount(count)}" else "评论",
                    color = palette.text,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    modifier = Modifier.weight(1f),
                )
                // 36dp disc, 48dp touch target (UI-39).
                Box(
                    Modifier
                        .minimumInteractiveComponentSize()
                        .clickable(role = Role.Button, onClickLabel = "关闭评论") { close() },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(palette.fill),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(UiR.drawable.ic_close),
                            contentDescription = "关闭评论",
                            tint = palette.text,
                            modifier = Modifier.size(MaterialTheme.sizes.inlineIcon),
                        )
                    }
                }
            }
            HorizontalDivider(color = palette.divider)
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (state) {
                    MediaCommentsState.Loading -> DelayedLoadingIndicator(
                        modifier = Modifier.align(Alignment.Center),
                    )

                    MediaCommentsState.Unavailable -> DrawerHint("作者未开启评论")

                    is MediaCommentsState.Failed -> DrawerError(
                        onRetry = { onEvent(MediaViewerEvent.RetryComments) },
                    )

                    is MediaCommentsState.Empty -> DrawerHint("抢个首评")
                    is MediaCommentsState.Loaded -> {
                        if (state.comments.isEmpty()) {
                            DrawerHint("抢个首评")
                        } else {
                            LazyColumn(Modifier.fillMaxSize()) {
                                items(state.comments, key = { it.id }) { comment ->
                                    CommentRow(comment)
                                }
                            }
                        }
                    }

                    MediaCommentsState.Closed -> Unit
                }
            }
            // Stage 7.3: the input only where sending can actually land — an
            // open thread with its comments (or none yet). Unavailable, Failed
            // and Loading have no thread to send into; showing it there ate
            // the typed text silently.
            if (state is MediaCommentsState.Empty || state is MediaCommentsState.Loaded) {
                val draft =
                    if (state is MediaCommentsState.Empty) {
                        state.failedDraft to state.draftKey
                    } else {
                        val loaded = state as MediaCommentsState.Loaded
                        loaded.failedDraft to loaded.draftKey
                    }
                CommentInput(
                    restoredDraft = draft.first,
                    draftKey = draft.second,
                    onSend = { text -> onEvent(MediaViewerEvent.SendComment(text)) },
                )
            }
        }
    }
}

/** 加载失败态（Stage 7.3）：错误文案+重试钮，区别于「作者未开启评论」。 */
@Composable
private fun DrawerError(onRetry: () -> Unit) {
    val palette = drawerPalette()
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = "评论加载失败", color = palette.secondary, style = MaterialTheme.typography.bodyLarge)
        Box(
            Modifier
                .padding(top = MaterialTheme.spacing.medium)
                .clip(RoundedCornerShape(50))
                .background(DrawerAccent)
                .clickable(role = Role.Button, onClickLabel = "重试加载评论") { onRetry() }
                .heightIn(min = 44.dp)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "重试", color = Color.White, style = MaterialTheme.typography.labelLargeEmphasized)
        }
    }
}

@Composable
private fun DrawerHint(text: String) {
    val palette = drawerPalette()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text = text, color = palette.secondary, style = MaterialTheme.typography.bodyLarge)
    }
}

/** 一条评论：头像 + 名字（灰）/文本（黑）/图片缩略/时间（灰），照参考图。 */
@Composable
private fun CommentRow(comment: MediaCommentItem) {
    val palette = drawerPalette()
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = MaterialTheme.spacing.large, vertical = 10.dp),
    ) {
        // 白底上占位圆需深色字：无头像时首字母用抽屉文字色画在灰底上
        // （MediaAvatar 占位是白字半透明圆，在白底上看不清，UI-29）。
        Box(
            Modifier
                .size(MaterialTheme.sizes.avatarSmall)
                .clip(CircleShape)
                .background(palette.avatarFill),
            contentAlignment = Alignment.Center,
        ) {
            if (comment.avatarFileId != null) {
                MediaAvatar(
                    fileId = comment.avatarFileId,
                    name = comment.sender,
                    size = MaterialTheme.sizes.avatarSmall,
                    contentDescription = comment.sender,
                )
            } else {
                Text(
                    text = comment.sender.trim().firstOrNull()?.toString() ?: "?",
                    color = palette.text,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(text = comment.sender, color = palette.secondary, style = MaterialTheme.typography.labelMedium)
            if (comment.text.isNotEmpty()) {
                Text(
                    text = comment.text,
                    color = palette.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (comment.imageFileId != null) {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .size(160.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.fill),
                ) {
                    ViewerImage(comment.imageFileId, COMMENT_IMAGE_DECODE_PX, COMMENT_IMAGE_DECODE_PX, Modifier.fillMaxSize())
                }
            }
            Text(
                text = comment.date,
                color = palette.faint,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(top = MaterialTheme.spacing.extraSmall),
            )
        }
    }
}

/** 底部输入：灰圆角框「发条评论，说说你的感受」+ 发送钮（有字才亮）。 */
@Composable
private fun CommentInput(
    restoredDraft: String?,
    draftKey: Int,
    onSend: (String) -> Unit,
) {
    val palette = drawerPalette()
    var text by remember { mutableStateOf("") }
    // A failed send hands its text back instead of eating it.
    LaunchedEffect(draftKey) {
        if (draftKey > 0 && restoredDraft != null) text = restoredDraft
    }
    val canSend = text.isNotBlank()
    val send = {
        if (canSend) {
            onSend(text.trim())
            text = ""
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(palette.background)
            .navigationBarsPadding()
            .padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .weight(1f)
                .clip(RoundedCornerShape(50))
                .background(palette.fill)
                .padding(horizontal = MaterialTheme.spacing.large, vertical = 11.dp),
        ) {
            if (text.isEmpty()) {
                Text(text = "发条评论，说说你的感受", color = palette.secondary, style = MaterialTheme.typography.bodyLarge)
            }
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.text),
                cursorBrush = SolidColor(DrawerAccent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send() }),
                maxLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "发条评论，说说你的感受" },
            )
        }
        Spacer(Modifier.width(MaterialTheme.spacing.small))
        // 40dp disc, 48dp touch target (UI-39).
        Box(
            Modifier
                .minimumInteractiveComponentSize()
                .clickable(role = Role.Button, onClickLabel = "发送评论", enabled = canSend) { send() },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (canSend) DrawerAccent else palette.fill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_send_filled),
                    contentDescription = "发送评论",
                    tint = if (canSend) Color.White else palette.faint,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

/**
 * The drawer's own palette: the owner's white sheet in light mode, a dark sheet
 * in dark mode (the drawer used to stay white-on-black-text at night). The
 * Douyin red accent is kept in both. Not liquid glass — see the file doc; that
 * conflict with the UI audit is the owner's to settle.
 */
private class DrawerPalette(
    val background: Color,
    val text: Color,
    val secondary: Color,
    val faint: Color,
    val fill: Color,
    val divider: Color,
    val avatarFill: Color,
)

@Composable
private fun drawerPalette(): DrawerPalette =
    if (isDarkTheme()) {
        DrawerPalette(
            background = Color(0xFF1C1C1E),
            text = Color(0xFFF5F5F7),
            secondary = Color(0xFFA7A7AD),
            faint = Color(0xFF8E8E93),
            fill = Color(0xFF2C2C2E),
            divider = Color(0xFF2C2C2E),
            avatarFill = Color(0xFF3A3A3C),
        )
    } else {
        DrawerPalette(
            background = Color.White,
            text = Color(0xFF161823),
            secondary = Color(0xFF8A8B91),
            faint = Color(0xFFB0B1B7),
            fill = Color(0xFFF1F1F2),
            divider = Color(0xFFF1F1F2),
            avatarFill = Color(0xFFE8E8EA),
        )
    }

private val DrawerAccent = Color(0xFFFE2C55)

private const val COMMENT_IMAGE_DECODE_PX = 480
