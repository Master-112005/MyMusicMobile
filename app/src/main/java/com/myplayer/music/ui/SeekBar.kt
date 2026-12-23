package com.myplayer.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spotify/Apple Music style seek bar: a thin rounded rail with a small white
 * dot thumb. The touch area is taller than the rail, and horizontal drags are
 * claimed only after touch slop so vertical scrolling still works.
 */
@Composable
fun MusicSeekBar(
    fraction: Float,
    enabled: Boolean,
    onSeekStart: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 38.dp,
) {
    val value = fraction.coerceIn(0f, 1f)
    val currentOnStart by rememberUpdatedState(onSeekStart)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val currentOnFinished by rememberUpdatedState(onSeekFinished)
    val currentEnabled by rememberUpdatedState(enabled)
    var dragging by remember { mutableStateOf(false) }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                if (enabled) {
                    setProgress { target ->
                        currentOnStart()
                        currentOnSeek(target.coerceIn(0f, 1f))
                        currentOnFinished()
                        true
                    }
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (!currentEnabled) return@awaitEachGesture
                    val padding = 8.dp.toPx()
                    val span = (size.width - padding * 2f).coerceAtLeast(1f)
                    fun fractionAt(x: Float): Float = ((x - padding) / span).coerceIn(0f, 1f)

                    val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ ->
                        change.consume()
                    }
                    if (slop != null) {
                        dragging = true
                        currentOnStart()
                        currentOnSeek(fractionAt(slop.position.x))
                        horizontalDrag(slop.id) { change ->
                            change.consume()
                            currentOnSeek(fractionAt(change.position.x))
                        }
                        dragging = false
                        currentOnFinished()
                    } else {
                        val up = waitForUpOrCancellation()
                        if (up != null) {
                            currentOnStart()
                            currentOnSeek(fractionAt(up.position.x))
                            currentOnFinished()
                        }
                    }
                }
            },
    ) {
        val centerY = size.height / 2f
        val padding = 8.dp.toPx()
        val trackStart = padding
        val trackWidth = (size.width - padding * 2f).coerceAtLeast(0f)
        val railHeight = 4.dp.toPx()
        val corner = CornerRadius(railHeight / 2f)
        val activeWidth = value * trackWidth

        // Rail
        drawRoundRect(
            color = if (enabled) Color(0x3DFFFFFF) else Color(0x1FFFFFFF),
            topLeft = Offset(trackStart, centerY - railHeight / 2f),
            size = Size(trackWidth, railHeight),
            cornerRadius = corner,
        )
        // Progress fill
        if (activeWidth > 0f) {
            drawRoundRect(
                color = if (enabled) Color(0xF2F3F5F7) else Color(0x66F3F5F7),
                topLeft = Offset(trackStart, centerY - railHeight / 2f),
                size = Size(activeWidth, railHeight),
                cornerRadius = corner,
            )
        }
        // Small dot thumb with a soft shadow; grows slightly while dragging.
        val dotCenter = Offset(trackStart + activeWidth, centerY)
        val dotRadius = if (dragging) 7.dp.toPx() else 5.dp.toPx()
        drawCircle(Color(0x66000000), radius = dotRadius + 2.5.dp.toPx(), center = dotCenter)
        drawCircle(
            color = if (enabled) Color.White else Color(0x66F3F5F7),
            radius = dotRadius,
            center = dotCenter,
        )
    }
}
