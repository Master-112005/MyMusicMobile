package com.myplayer.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.myplayer.music.MusicViewModel

private val TabletHomeGap = 16.dp
private val TabletPlayerShape = RoundedCornerShape(24.dp)

/**
 * Tablet-only split home. Landscape puts the library or playlist on the left
 * (70%) and the full player in a rounded vertical card on the right (30%);
 * portrait puts the library or playlist on top (70%) and the full player in a
 * rounded horizontal card along the bottom (30%). Phones keep the original
 * layout.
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
            // Landscape: 65% home / 35% rounded vertical player card.
            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(0.65f)
                        .fillMaxHeight(),
                ) {
                    MainHome(vm, embedded = true)
                }
                Box(
                    modifier = Modifier
                        .weight(0.35f)
                        .fillMaxHeight()
                        .padding(TabletHomeGap)
                        .clip(TabletPlayerShape)
                        .border(1.dp, MusicColors.Hair, TabletPlayerShape),
                ) {
                    TabletPlayerPanel(
                        vm = vm,
                        stacked = true,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        } else {
            // Portrait: 70% home / 30% rounded horizontal player card.
            Column(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(0.7f)
                        .fillMaxWidth(),
                ) {
                    MainHome(vm, embedded = true)
                }
                Box(
                    modifier = Modifier
                        .weight(0.3f)
                        .fillMaxWidth()
                        .padding(TabletHomeGap)
                        .clip(TabletPlayerShape)
                        .border(1.dp, MusicColors.Hair, TabletPlayerShape),
                ) {
                    TabletPlayerPanel(
                        vm = vm,
                        stacked = false,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
