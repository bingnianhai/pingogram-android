package dev.kyralabs.pingogram.feature.media.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import dev.kyralabs.pingogram.core.ui.theme.pingogramColors
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.kyralabs.pingogram.core.ui.glass.GlassSampling
import dev.kyralabs.pingogram.core.ui.glass.GlassTint
import dev.kyralabs.pingogram.core.ui.glass.canonicalGlass
import dev.kyralabs.pingogram.feature.media.R
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import dev.kyralabs.pingogram.core.ui.R as UiR

/**
 * Stage 8.0 抖音沉浸手势状态（媒体抖音版与刷视频流共用一份）：
 * 双指捏合放大/收拢清屏、长按两侧空白上下拖调倍速、滑入中央圆圈松手锁定。
 * 清屏跨视频页保持，翻到图片自动退出（图片捏合仍是缩放，不抢）；锁定倍速
 * 跨页保持（播放层本就如此），未锁定松手恢复原锁定倍速、无锁定恢复 1.0。
 */
internal class DouyinImmersiveState {
    var clearScreen by mutableStateOf(false)
    var lockedSpeed by mutableStateOf<Float?>(null)
    var adjustingSpeed by mutableStateOf<Float?>(null)
    var adjustOnRight by mutableStateOf(true)
    var crossedLine by mutableStateOf(false)
    var fingerInLock by mutableStateOf(false)
    var notice by mutableStateOf<String?>(null)
    var noticeKey by mutableIntStateOf(0)

    /** R02: clear-screen speed menu, hoisted so layered back closes it before clear-screen. */
    var clearSpeedsOpen by mutableStateOf(false)

    /** Speed to restore if an adjust gesture is cancelled/destroyed mid-way (not snapshot state). */
    var adjustRestoreSpeed: Float? = null

    /** When clear-screen was last exited by tap; page taps are suppressed briefly after (double-tap guard). */
    var clearExitedAtMillis: Long = 0L

    fun showNotice(text: String) {
        notice = text
        noticeKey++
    }
}

@Composable
internal fun rememberDouyinImmersiveState(): DouyinImmersiveState =
    // R08: clear-screen and the locked speed survive configuration changes; a lost lock
    // left the player at speed with no capsule to unlock from.
    rememberSaveable(saver = DouyinImmersiveStateSaver) { DouyinImmersiveState() }

private val DouyinImmersiveStateSaver: Saver<DouyinImmersiveState, List<Any?>> =
    Saver(
        save = { listOf(it.clearScreen, it.lockedSpeed) },
        restore = { saved ->
            DouyinImmersiveState().apply {
                clearScreen = saved.getOrNull(0) as? Boolean ?: false
                lockedSpeed = saved.getOrNull(1) as? Float
            }
        },
    )

/**
 * 手势 modifier：必须挂在包裹 pager+chrome 的祖先 Box 上（全屏 sibling 命中会饿死
 * 下层全部触摸）。祖先 Initial pass 只观察，普通点按/双击/竖滑/横滑/进度拖动/
 * 按钮一律不消费；仅清屏捏合触发、两侧长按调速认领、清屏点按退出时消费后续事件。
 */
@Composable
internal fun rememberDouyinImmersiveGestures(
    enabled: Boolean,
    currentSpeed: Float,
    onEvent: (MediaViewerEvent) -> Unit,
    state: DouyinImmersiveState,
): Modifier {
    val haptics = LocalHapticFeedback.current
    val currentEnabled by rememberUpdatedState(enabled)
    val currentSpeedState by rememberUpdatedState(currentSpeed)
    val currentOnEvent by rememberUpdatedState(onEvent)
    // Destroyed mid-adjust (navigation, style switch): restore the pre-adjust speed
    // instead of leaving the temporary speed running with no gesture to finish it.
    DisposableEffect(state) {
        onDispose {
            val restore = state.adjustRestoreSpeed
            if (state.adjustingSpeed != null && restore != null) {
                currentOnEvent(MediaViewerEvent.SetSpeed(restore))
            }
            state.adjustingSpeed = null
            state.crossedLine = false
            state.fingerInLock = false
            state.adjustRestoreSpeed = null
        }
    }
    return Modifier.pointerInput(Unit) {
        detectDouyinImmersive(state, { currentEnabled }, { currentSpeedState }, { currentOnEvent(it) }, haptics)
    }
}

/**
 * 绘制覆盖层（根节点不带 pointerInput，只保留钮 clickable 命中）：
 * 清屏时只保留底部暂停与倍速两个玻璃钮；调速时中央玻璃圆圈 + 提示胶囊。
 */
@Composable
internal fun DouyinImmersiveOverlay(
    content: MediaViewerUiState.Content,
    onEvent: (MediaViewerEvent) -> Unit,
    state: DouyinImmersiveState,
    modifier: Modifier = Modifier,
) {
    val isClip = content.current.media is ViewerMedia.Clip
    LaunchedEffect(isClip) {
        if (!isClip) {
            state.clearScreen = false
            state.clearSpeedsOpen = false
            // Flipping to a photo mid-adjust cancels the adjust: restore, do not lock.
            val restore = state.adjustRestoreSpeed
            if (state.adjustingSpeed != null && restore != null) {
                onEvent(MediaViewerEvent.SetSpeed(restore))
            }
            state.adjustingSpeed = null
            state.crossedLine = false
            state.fingerInLock = false
            state.adjustRestoreSpeed = null
        }
    }
    LaunchedEffect(state.clearScreen) {
        if (!state.clearScreen) state.clearSpeedsOpen = false
    }
    // Stage 9.2: 原同步 effect 在调速结束瞬间会把临时倍速误写进锁定值（或把锁定
    // 清掉），是锁定无效的来源之一；菜单选速改走 onSpeedChosen 直写锁定，删 effect。
    LaunchedEffect(state.noticeKey) {
        if (state.noticeKey > 0) {
            delay(1900)
            state.notice = null
        }
    }
    Box(modifier.fillMaxSize()) {
        val adjusting = state.adjustingSpeed
        AnimatedVisibility(
            visible = adjusting != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                SpeedJudgmentLine(
                    onRight = state.adjustOnRight,
                    current = adjusting ?: 1f,
                    crossed = state.crossedLine,
                )
                // Stage 9.5: fixed 128dp, swelling by layer scale —
                // the 118 -> 128dp layout size change made the whole
                // overlay jump the moment the finger entered the lock.
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(128.dp)
                        .graphicsLayer {
                            val scale = if (state.fingerInLock) 1f else 118f / 128f
                            scaleX = scale
                            scaleY = scale
                        }
                        .canonicalGlass(
                            shape = CircleShape,
                            tint = GlassTint.TopBar,
                            sampling = GlassSampling.Half,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = formatSpeed(adjusting ?: 1f) + "×",
                            color = MaterialTheme.pingogramColors.onMediaOverlay,
                            style = douyinTextStyle(30.sp, FontWeight.Bold),
                        )
                        Text(
                            text = if (state.fingerInLock) "松手锁定" else "倍速",
                            color = MaterialTheme.pingogramColors.onMediaOverlay.copy(alpha = 0.9f),
                            style = douyinTextStyle(13.sp, FontWeight.Bold),
                        )
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .offset(y = 86.dp)
                        .canonicalGlass(
                            shape = RoundedCornerShape(50),
                            tint = GlassTint.TopBar,
                            sampling = GlassSampling.Half,
                        )
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = when {
                            state.fingerInLock -> "松手锁定 " + formatSpeed(adjusting ?: 1f) + " 倍速"
                            state.crossedLine -> "已越过判定线 · 斜滑进圆圈锁定"
                            else -> "上下滑动选倍速 · 越过判定线斜滑进圆圈"
                        },
                        color = MaterialTheme.pingogramColors.onMediaOverlay,
                        style = douyinTextStyle(13.sp, FontWeight.Bold),
                    )
                }
            }
        }
        AnimatedVisibility(
            visible = state.notice != null && adjusting == null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars)
                // R06: the notice stacks above the locked capsule instead of replacing it.
                .padding(bottom = if (state.lockedSpeed != null && !state.clearScreen) 164.dp else 104.dp),
        ) {
            Box(
                Modifier
                    .canonicalGlass(
                        shape = RoundedCornerShape(50),
                        tint = GlassTint.TopBar,
                        sampling = GlassSampling.Half,
                    )
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Text(
                    text = state.notice.orEmpty(),
                    color = MaterialTheme.pingogramColors.onMediaOverlay,
                    style = douyinTextStyle(14.sp, FontWeight.Bold),
                )
            }
        }
        // Stage 9.2: 锁定常驻胶囊，显示与实际倍速一致（actions.speed 为播放层真值），
        // 点按解锁回 1.0；清屏时由保留钮胶囊承担同一职责。
        val locked = state.lockedSpeed
        if (locked != null && adjusting == null && !state.clearScreen && isClip) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(bottom = 104.dp)
                    .canonicalGlass(
                        shape = RoundedCornerShape(50),
                        tint = GlassTint.TopBar,
                        sampling = GlassSampling.Half,
                    )
                    .heightIn(min = 48.dp)
                    .semantics { stateDescription = "已锁定 " + formatSpeed(locked) + " 倍速" }
                    .clickable(role = Role.Button, onClickLabel = "解锁倍速") {
                        state.lockedSpeed = null
                        onEvent(MediaViewerEvent.SetSpeed(1f))
                        state.showNotice("已解锁，恢复 1.0 倍速")
                    }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                Text(
                    // R04: the capsule promises the locked value itself, not whatever
                    // the player happens to be at after another entry changed it.
                    text = "已锁定 " + formatSpeed(locked) + "× · 点按解锁",
                    color = MaterialTheme.pingogramColors.onMediaOverlay,
                    style = douyinTextStyle(14.sp, FontWeight.Bold),
                )
            }
        }
        // R07 (partial): clear-screen controls fade out instead of vanishing.
        AnimatedVisibility(
            visible = state.clearScreen && isClip,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            ClearScreenControls(content, onEvent, state)
        }
    }
}


/**
 * Stage 8.3 判定线：按压侧竖直玻璃线 + 沿线分布的倍速档位标记（上低下载高，
 * 现有八档）。手指纵向位置对应档位，横向越过判定线后档位冻结，斜滑进
 * 中央圆圈松手锁定——不用先竖滑再横滑划大直角。
 */
@Composable
private fun SpeedJudgmentLine(onRight: Boolean, current: Float, crossed: Boolean) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val top = maxHeight * LABEL_TOP_FRACTION
        val span = maxHeight * (LABEL_BOTTOM_FRACTION - LABEL_TOP_FRACTION)
        val lineX = if (onRight) maxWidth - LINE_INSET_DP.dp else LINE_INSET_DP.dp
        Box(
            Modifier
                .offset(x = lineX - 1.dp, y = top)
                .width(2.dp)
                .height(span)
                .canonicalGlass(
                    shape = RoundedCornerShape(50),
                    tint = if (crossed) GlassTint.Selected else GlassTint.TopBar,
                    sampling = GlassSampling.Half,
                )
                // No white overlay: the thin canonical-glass tint alone carries the
                // crossed/uncrossed state (Selected vs TopBar), refraction unburied.
        )
        DouyinSpeedSteps.forEachIndexed { index, speed ->
            val isCurrent = speed == current
            val labelY = top + span * (index.toFloat() / DouyinSpeedSteps.lastIndex) - 14.dp
            val labelX = if (onRight) lineX + 10.dp else lineX - 62.dp
            Box(
                Modifier
                    .offset(x = labelX, y = labelY)
                    .width(52.dp)
                    .canonicalGlass(
                        shape = RoundedCornerShape(50),
                        tint = if (isCurrent) GlassTint.Selected else GlassTint.TopBar,
                        sampling = GlassSampling.Half,
                    )
                    .padding(vertical = 3.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = formatSpeed(speed),
                    color = MaterialTheme.pingogramColors.onMediaOverlay.copy(alpha = if (isCurrent) 1f else 0.75f),
                    style = douyinTextStyle(
                        if (isCurrent) 16.sp else 13.sp,
                        FontWeight.Bold,
                    ),
                )
            }
        }
    }
}

/** 清屏保留钮：暂停/继续圆钮 + 倍速胶囊（点开档位菜单，选定即锁定）。 */
@Composable
private fun ClearScreenControls(
    content: MediaViewerUiState.Content,
    onEvent: (MediaViewerEvent) -> Unit,
    state: DouyinImmersiveState,
    modifier: Modifier = Modifier,
) {
    val playing = content.playback?.isPlaying == true
    Row(
        modifier
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(bottom = 30.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(52.dp)
                .canonicalGlass(shape = CircleShape, tint = GlassTint.TopBar, sampling = GlassSampling.Half)
                .clickable(
                    role = Role.Button,
                    onClickLabel = stringResource(
                        if (playing) R.string.media_pause else R.string.media_play,
                    ),
                ) { onEvent(MediaViewerEvent.PlayPause) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(
                    if (playing) UiR.drawable.ic_pause_filled else UiR.drawable.ic_play_arrow_filled,
                ),
                contentDescription = stringResource(
                    if (playing) R.string.media_pause else R.string.media_play,
                ),
                tint = MaterialTheme.pingogramColors.onMediaOverlay,
                modifier = Modifier.size(26.dp),
            )
        }
        Box {
            Row(
                Modifier
                    .size(width = 92.dp, height = 52.dp)
                    .canonicalGlass(
                        shape = RoundedCornerShape(50),
                        tint = GlassTint.TopBar,
                        sampling = GlassSampling.Half,
                    )
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.media_speed)) {
                        // Stage 9.2: 已锁定时点胶囊直接解锁回 1.0，未锁定才开档位菜单。
                        if (state.lockedSpeed != null) {
                            state.lockedSpeed = null
                            onEvent(MediaViewerEvent.SetSpeed(1f))
                            state.showNotice("已解锁，恢复 1.0 倍速")
                        } else {
                            state.clearSpeedsOpen = true
                        }
                    },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(UiR.drawable.ic_tune),
                    contentDescription = null,
                    tint = MaterialTheme.pingogramColors.onMediaOverlay,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = formatSpeed(content.actions.speed) + "×",
                    color = MaterialTheme.pingogramColors.onMediaOverlay,
                    style = douyinTextStyle(16.sp, FontWeight.Bold),
                    modifier = Modifier.padding(start = 5.dp),
                )
            }
            DropdownMenuPopup(expanded = state.clearSpeedsOpen, onDismissRequest = { state.clearSpeedsOpen = false }) {
                DropdownMenuGroup(
                    shapes = MenuDefaults.groupShape(index = 0, count = 1),
                    modifier = Modifier.canonicalGlass(
                        shape = MenuDefaults.groupShape(index = 0, count = 1).shape,
                        tint = GlassTint.Menu,
                        sampling = GlassSampling.Fallback,
                    ),
                    containerColor = Color.Transparent,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                ) {
                    SpeedItems(current = content.actions.speed, first = 0, count = PlaybackSpeeds.size) { speed ->
                        state.clearSpeedsOpen = false
                        state.lockedSpeed = speed.takeIf { it != 1f }
                        onEvent(MediaViewerEvent.SetSpeed(speed))
                        state.showNotice(
                            if (speed == 1f) {
                                "已恢复 1.0 倍速"
                            } else {
                                "已锁定 " + formatSpeed(speed) + " 倍速，长按边缘可恢复 1 倍速"
                            },
                        )
                    }
                }
            }
        }
    }
}

/** 倍速档位：抖音同款 0.5–3.0。 */
internal val DouyinSpeedSteps = PlaybackSpeeds

internal fun formatSpeed(speed: Float): String {
    val text = String.format(Locale.US, "%.2f", speed)
    return text.trimEnd('0').let { if (it.endsWith('.')) it + "0" else it }
}

private suspend fun PointerInputScope.detectDouyinImmersive(
    state: DouyinImmersiveState,
    enabled: () -> Boolean,
    currentSpeed: () -> Float,
    onEvent: (MediaViewerEvent) -> Unit,
    haptics: HapticFeedback,
) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (down.isConsumed || !enabled()) return@awaitEachGesture
        val start = down.position
        val clearAtStart = state.clearScreen
        val side = isSideBlank(start)
        var moved = false
        var pinchSeen = false
        var pinchTriggered = false
        var pinchDistance: Float? = null
        var pinchIds: Set<PointerId> = emptySet()
        var adjusting = false
        var lastPosition = start
        var adjustSpeed = nearestStep(currentSpeed())
        val onRight = start.x >= size.width / 2f
        val restoreSpeed = state.lockedSpeed ?: currentSpeed()
        var pending: PointerEvent? = null

        if (side) {
            // 270ms 先于页面长按菜单（系统长按约 400ms）认领两侧调速；
            // 期间移动/抬起/第二指落下都交回正常手势（翻页、点按、捏合清屏）。
            val early = withTimeoutOrNull(LONG_PRESS_MILLIS) {
                var result: String? = null
                while (result == null) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    result = when {
                        event.changes.count { it.pressed } > 1 -> "pinch"
                        change == null || !change.pressed -> "up"
                        (change.position - start).getDistance() > viewConfiguration.touchSlop -> "moved"
                        else -> null
                    }
                    if (result != null) pending = event
                }
                result
            }
            if (early == null) {
                adjusting = true
                state.adjustRestoreSpeed = restoreSpeed
                state.adjustingSpeed = adjustSpeed
                state.adjustOnRight = onRight
                state.crossedLine = false
                state.fingerInLock = false
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            } else if (early == "up") {
                finishTap(pending, down, start, clearAtStart, state)
                return@awaitEachGesture
            } else if (early == "moved") {
                moved = true
            }
        }

        while (true) {
            val event = pending ?: awaitPointerEvent(PointerEventPass.Initial)
            pending = null
            val pressed = event.changes.filter { it.pressed }
            val change = event.changes.firstOrNull { it.id == down.id }

            if (adjusting) {
                event.changes.forEach { it.consume() }
                if (change != null) lastPosition = change.position
                // R05: context changed mid-gesture (page flipped to a photo, a menu or
                // the drawer opened, style switched): cancel, restore, never lock
                // onto the new context.
                if (!enabled()) {
                    finishAdjust(state, adjustSpeed, restoreSpeed, lastPosition, false, onEvent, haptics)
                    while (event.changes.any { it.pressed }) {
                        val rest = awaitPointerEvent(PointerEventPass.Initial)
                        rest.changes.forEach { it.consume() }
                        if (rest.changes.none { it.pressed }) break
                    }
                    break
                }
                if (pressed.isEmpty() || change == null || !change.pressed) {
                    // Stage 9.2: 松手即按锁定判定，不再用 changedToUp 猜取消——
                    // 本层 Initial pass 已消费抬起事件，该判定会把正常松手误判取消、
                    // 锁定被丢弃恢复原速（加速锁定无效）。
                    finishAdjust(state, adjustSpeed, restoreSpeed, lastPosition, true, onEvent, haptics)
                    // 第二指还按着时消费到全部抬起，不让 pager 接管剩余手指。
                    while (event.changes.any { it.pressed }) {
                        val rest = awaitPointerEvent(PointerEventPass.Initial)
                        rest.changes.forEach { it.consume() }
                        if (rest.changes.none { it.pressed }) break
                    }
                    break
                }
                // 判定线机制：手指纵向位置对应沿线档位，横向越过判定线后
                // 档位冻结，斜线直达圆圈；滑回线外可重新选档。认领后先
                // 移动一小段才按绝对位置选档，避免长按落点档位瞬间跳变。
                val lineX = if (onRight) size.width - LINE_INSET_DP.dp.toPx() else LINE_INSET_DP.dp.toPx()
                val crossed = if (onRight) lastPosition.x < lineX else lastPosition.x > lineX
                if (crossed != state.crossedLine) {
                    state.crossedLine = crossed
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                }
                val movedEnough = (lastPosition - start).getDistance() > SELECT_SLOP_DP.dp.toPx()
                val speed = if (!crossed && movedEnough) {
                    val fraction = (lastPosition.y / size.height - LABEL_TOP_FRACTION) /
                        (LABEL_BOTTOM_FRACTION - LABEL_TOP_FRACTION)
                    val index = (fraction * DouyinSpeedSteps.lastIndex).roundToInt()
                        .coerceIn(0, DouyinSpeedSteps.lastIndex)
                    DouyinSpeedSteps[index]
                } else {
                    adjustSpeed
                }
                val inCircle = inLockCircle(lastPosition)
                if (inCircle != state.fingerInLock) {
                    state.fingerInLock = inCircle
                    haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                }
                if (speed != adjustSpeed) {
                    adjustSpeed = speed
                    state.adjustingSpeed = speed
                    onEvent(MediaViewerEvent.SetSpeed(speed))
                    haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
                continue
            }

            if (pressed.size >= 2) {
                pinchSeen = true
                val ids = setOf(pressed[0].id, pressed[1].id)
                val distance = (pressed[0].position - pressed[1].position).getDistance()
                if (ids != pinchIds) {
                    // 指组合变化（第三指加入/一指抬起再落）重置基准，防距离跳变误触发。
                    pinchIds = ids
                    pinchDistance = distance
                }
                val initial = pinchDistance
                if (initial != null && !pinchTriggered && initial > 0f) {
                    val ratio = distance / initial
                    if (ratio >= PINCH_RATIO || ratio <= 1f / PINCH_RATIO) {
                        pinchTriggered = true
                        state.clearScreen = !state.clearScreen
                        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    }
                }
                if (pinchTriggered) event.changes.forEach { it.consume() }
                continue
            }
            if (pinchSeen) {
                if (pinchTriggered) event.changes.forEach { it.consume() }
                if (pressed.isEmpty()) break
                continue
            }
            if (change == null || !change.pressed) {
                if (!moved) finishTap(event, down, start, clearAtStart, state)
                break
            }
            if ((change.position - start).getDistance() > viewConfiguration.touchSlop) moved = true
        }
    }
}

/** 清屏点按空白退出；保留钮区域与非清屏点按不消费，交给原有暂停/双击。 */
private fun PointerInputScope.finishTap(
    event: PointerEvent?,
    down: PointerInputChange,
    start: Offset,
    clearAtStart: Boolean,
    state: DouyinImmersiveState,
) {
    if (!clearAtStart || event == null) return
    val change = event.changes.firstOrNull { it.id == down.id } ?: return
    val duration = change.uptimeMillis - down.uptimeMillis
    val inControls = start.y > size.height - 128.dp.toPx() &&
        abs(start.x - size.width / 2f) < 124.dp.toPx()
    if (duration <= TAP_MILLIS && !inControls) {
        event.changes.forEach { it.consume() }
        state.clearScreen = false
        state.clearSpeedsOpen = false
        state.clearExitedAtMillis = System.currentTimeMillis()
    }
}

private fun PointerInputScope.finishAdjust(
    state: DouyinImmersiveState,
    adjustSpeed: Float,
    restoreSpeed: Float,
    lastPosition: Offset,
    allowLock: Boolean,
    onEvent: (MediaViewerEvent) -> Unit,
    haptics: HapticFeedback,
) {
    // Stage 9.2: 以调速中实时算出的 fingerInLock 为准（圆圈已亮「松手锁定」就必锁），
    // 松手坐标只作兜底；先写锁定+下发倍速再清调速态，中间态不被同步逻辑误读。
    val lock = allowLock && (state.fingerInLock || inLockCircle(lastPosition))
    if (lock) {
        state.lockedSpeed = adjustSpeed.takeIf { it != 1f }
        onEvent(MediaViewerEvent.SetSpeed(adjustSpeed))
        state.adjustingSpeed = null
        state.crossedLine = false
        state.fingerInLock = false
        state.adjustRestoreSpeed = null
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        state.showNotice(
            if (adjustSpeed == 1f) {
                "已恢复 1.0 倍速"
            } else {
                "已锁定 " + formatSpeed(adjustSpeed) + " 倍速，长按边缘可恢复 1 倍速"
            },
        )
    } else {
        state.adjustingSpeed = null
        state.crossedLine = false
        state.fingerInLock = false
        state.adjustRestoreSpeed = null
        onEvent(MediaViewerEvent.SetSpeed(restoreSpeed))
        if (adjustSpeed != restoreSpeed) {
            state.showNotice("未锁定，恢复 " + formatSpeed(restoreSpeed) + " 倍速")
        }
    }
}

private fun nearestStep(speed: Float): Float =
    DouyinSpeedSteps.minByOrNull { abs(it - speed) } ?: 1f

private fun PointerInputScope.inLockCircle(position: Offset): Boolean {
    val center = Offset(size.width / 2f, size.height / 2f)
    return (position - center).getDistance() <= LOCK_RADIUS_DP.dp.toPx()
}

/**
 * 两侧调速区：避开顶栏/返回钮（上 96dp）。右侧含点赞/评论/收藏/转发
 * 按钮列（大拇指自然位置，短按仍是原功能，长按认领后消费后续事件不
 * 误触按钮），下限避开底部进度条；左侧避开左下作者文案。
 */
private fun PointerInputScope.isSideBlank(position: Offset): Boolean {
    val sideWidth = minOf(size.width * 0.24f, 96.dp.toPx())
    val left = position.x <= sideWidth
    val right = position.x >= size.width - sideWidth
    if (!left && !right) return false
    val top = 96.dp.toPx()
    val bottom = if (right) size.height - 140.dp.toPx() else size.height - 260.dp.toPx()
    if (position.y !in top..bottom) return false
    // The right rail (avatar/heart/comment/star/forward/PiP/more, ~92dp wide and
    // ~620dp tall from the bottom) keeps its own long-press (the page menu); the
    // adjust zone on the right is the blank strip above it.
    if (right && position.x >= size.width - 92.dp.toPx() && position.y > size.height - 620.dp.toPx()) {
        return false
    }
    return true
}

private const val LONG_PRESS_MILLIS = 270L
private const val TAP_MILLIS = 450L
private const val PINCH_RATIO = 1.18f
private const val LOCK_RADIUS_DP = 62
private const val LINE_INSET_DP = 88
private const val SELECT_SLOP_DP = 10
private const val LABEL_TOP_FRACTION = 0.30f
private const val LABEL_BOTTOM_FRACTION = 0.70f
