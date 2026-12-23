package com.myplayer.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.myplayer.music.MusicViewModel
import com.myplayer.music.data.UpdateFeed

@Composable
fun UpdateSheet(vm: MusicViewModel) {
    if (!vm.updateSheetOpen) return
    val release = vm.updateRelease ?: return
    val progress = vm.updateProgress
    val installing = vm.installingUpdate
    val notes = UpdateFeed.notesText(release.notes).ifEmpty { "Bug fixes and improvements." }

    Box(modifier = Modifier.fillMaxSize().zIndex(20f)) {
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(MusicColors.SheetScrim)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { if (!installing) vm.closeUpdateSheet() },
        )
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF272727), Color(0xFF1B1B1B))))
                .border(
                    1.dp,
                    MusicColors.Hair,
                    RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                )
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 42.dp, height = 5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(MusicColors.HairStrong),
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Update available",
                    color = MusicColors.Ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                MusicIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "Close update",
                    onClick = { vm.closeUpdateSheet() },
                    enabled = !installing,
                    tint = MusicColors.Muted,
                    size = 36.dp,
                    iconSize = 20.dp,
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MusicColors.GlassHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = null,
                        tint = MusicColors.Ink,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = vm.updateSheetVersionLabel(),
                        color = MusicColors.Ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = vm.updateSheetMeta(),
                        color = MusicColors.Muted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MusicColors.Glass)
                    .verticalScroll(rememberScrollState())
                    .padding(14.dp),
            ) {
                Text(
                    text = notes,
                    color = MusicColors.InkDim,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                )
            }

            if (progress != null) {
                Spacer(Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(MusicColors.GlassHigh),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceIn(0, 100) / 100f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(50))
                            .background(MusicColors.Accent),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = vm.updateProgressText ?: "Downloading\u2026",
                    color = MusicColors.InkDim,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            val note = vm.updateNote
            if (!note.isNullOrBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = note,
                    color = MusicColors.Danger,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MusicColors.DangerSoft)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                )
            }

            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
            ) {
                PillButton(
                    text = "Later",
                    onClick = { vm.closeUpdateSheet() },
                    modifier = Modifier.weight(1f),
                    enabled = !installing,
                    primary = false,
                )
                PillButton(
                    text = if (installing) "Installing\u2026" else "Install update",
                    onClick = { vm.installUpdate() },
                    modifier = Modifier.weight(1f),
                    enabled = !installing && release.apkUrl.isNotEmpty(),
                )
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
