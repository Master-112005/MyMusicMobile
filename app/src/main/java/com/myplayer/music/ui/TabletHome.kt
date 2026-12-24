package com.myplayer.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.myplayer.music.MusicViewModel

/**
 * Tablet-only split home. Landscape keeps the library or playlist on the left
 * and the full player on the right; portrait puts the library or playlist on
 * top and the full player along the bottom. Phones keep the original layout.
 */
@Composable
fun TabletHome(vm: MusicViewModel) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MusicColors.Background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        if (maxWidth >= maxHeight) {
            // Landscape: home / playlist view left, full player right.
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(0.82f)
                        .fillMaxHeight(),
                ) {
                    MainHome(vm, embedded = true)
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MusicColors.Hair),
                )
                TabletPlayerPanel(
                    vm = vm,
                    stacked = true,
                    modifier = Modifier
                        .weight(1.18f)
                        .fillMaxHeight(),
                )
            }
        } else {
            // Portrait: playlist cards / playlist view on top, full player below.
            val panelHeight = (maxHeight * 0.42f).coerceIn(320.dp, 440.dp)
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    MainHome(vm, embedded = true)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MusicColors.Hair),
                )
                TabletPlayerPanel(
                    vm = vm,
                    stacked = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(panelHeight),
                )
            }
        }
    }
}
