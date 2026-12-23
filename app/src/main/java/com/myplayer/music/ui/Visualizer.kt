package com.myplayer.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import com.myplayer.music.MusicApplication

/** Mirrored bars as on desktop: bass in the middle, treble at both edges. */
@Composable
fun Visualizer(playing: Boolean, modifier: Modifier = Modifier) {
    val engine = (LocalContext.current.applicationContext as MusicApplication).engine
    val levels = remember { FloatArray(28) }
    val bars = remember { FloatArray(28) }
    var frame by remember { mutableIntStateOf(0) }
    LaunchedEffect(playing) {
        do {
            withFrameNanos { }
            if (playing) engine.spectrum.levels(engine.currentPosition(), levels) else levels.fill(0f)
            for (i in bars.indices) {
                bars[i] += (levels[i] - bars[i]) * if (levels[i] > bars[i]) 0.45f else 0.15f
            }
            frame++
        } while (playing || bars.any { it > 0.01f })
    }
    val color = MusicColors.InkDim
    Canvas(modifier) {
        frame // read so each step redraws
        val step = size.width / (bars.size * 2)
        val width = step * 0.6f
        for (i in bars.indices) {
            val height = maxOf(width, bars[i] * size.height)
            for (x in floatArrayOf(size.width / 2 + i * step, size.width / 2 - (i + 1) * step)) {
                drawRoundRect(color, Offset(x + step * 0.2f, (size.height - height) / 2), Size(width, height), CornerRadius(width / 2))
            }
        }
    }
}
