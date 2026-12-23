package com.myplayer.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.myplayer.music.MusicViewModel
import kotlin.math.roundToInt

@Composable
fun PlayerScreen(vm: MusicViewModel) {
    val track = vm.currentTrack()
    val source = vm.playbackSource
    val playlist = if (source?.type == "playlist") vm.playlists.firstOrNull { it.id == source.id } else null
    val sourceName = when (source?.type) {
        "favorites" -> "Favorites"
        "recommendations" -> "Made for You"
        "playlist" -> playlist?.name
        else -> null
    }
    val eyebrow = if (source != null) "NOW PLAYING${sourceName?.let { " $it" } ?: ""}" else "LIBRARY"
    val trackCount = when (source?.type) {
        "favorites" -> vm.tracks.count { vm.favorites.contains(it.path) }
        "playlist" -> playlist?.tracks?.size ?: 0
        "recommendations" -> vm.playbackPaths?.size ?: vm.recommendedTracks(10).size
        else -> vm.tracks.size
    }
    val countLabel = "$trackCount TRACK${if (trackCount == 1) "" else "S"}"

    val title = when {
        vm.trackLoading -> "Loading from HomeTunes\u2026"
        track != null -> track.displayTitle
        else -> vm.playerNoticeTitle
    }
    val artist = when {
        vm.trackLoading -> "Loading from HomeTunes\u2026"
        track != null -> listOf(track.displayArtist, track.album)
            .filter { it.isNotBlank() }
            .joinToString(" \u00b7 ")
        else -> vm.playerNoticeArtist
    }
    val favorite = track != null && vm.isFavorite(track.path)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(MusicColors.BackgroundSoft, MusicColors.Background, MusicColors.Background),
                ),
            )
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MusicIconButton(Icons.Rounded.ArrowBack, "Back", { vm.returnToPlayerEntry() })
            Spacer(Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Kicker("MYMUSIC")
                Text("Now Playing", color = MusicColors.Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
            MusicIconButton(Icons.Rounded.Refresh, "Refresh library", { vm.rescan() })
            MusicIconButton(Icons.Rounded.Search, "Search library", { vm.openSearch() })
            MusicIconButton(Icons.Rounded.Home, "Home", { vm.showHome() })
        }

        Column(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = eyebrow.uppercase(),
                    color = MusicColors.Muted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = countLabel,
                    color = MusicColors.Muted,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.4.sp,
                )
            }

            // Artwork
            Box(
                modifier = Modifier
                    .widthIn(max = 340.dp)
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .discBehind()
                    .padding(48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Artwork(
                    bitmap = track?.let { vm.coverFor(it.path) },
                    modifier = Modifier.fillMaxSize(),
                    corner = 28.dp,
                    glyphSize = 76.dp,
                )
                if (vm.trackLoading) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xB3161616))
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                color = MusicColors.Ink,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Loading\u2026", color = MusicColors.Ink, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // Title / artist / actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = MusicColors.Ink,
                        fontSize = 22.sp,
                        lineHeight = 27.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Start,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = artist,
                        color = MusicColors.InkDim,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(10.dp))
                MusicIconButton(
                    icon = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (favorite) "Remove from favorites" else "Add to favorites",
                    onClick = { vm.toggleFavorite() },
                    tint = if (favorite) MusicColors.Heart else MusicColors.Ink,
                    background = if (favorite) MusicColors.HeartSoft else MusicColors.Glass,
                    borderColor = if (favorite) MusicColors.HeartBorder else null,
                )
                Spacer(Modifier.width(8.dp))
                MusicIconButton(
                    icon = Icons.Rounded.PlaylistAdd,
                    contentDescription = "Add current song to playlists",
                    onClick = {
                        if (track != null) vm.addTrackToPlaylist(track.path)
                        else vm.showToast("Play a song before adding it to a playlist")
                    },
                    tint = MusicColors.Ink,
                    background = MusicColors.Glass,
                )
            }

            Spacer(Modifier.height(14.dp))

            Visualizer(vm.isPlaying, Modifier.fillMaxWidth().height(56.dp))

            // Seek bar
            val total = vm.durationMs().coerceAtLeast(1L)
            var dragging by remember { mutableStateOf(false) }
            var dragValue by remember { mutableStateOf(0f) }
            LaunchedEffect(track?.path, vm.currentIndex) {
                dragging = false
                dragValue = 0f
            }
            val canSeek = vm.currentIndex >= 0 && !vm.trackLoading && !vm.playbackEnded
            val fraction = if (dragging) dragValue else (vm.playbackPositionMs.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            Slider(
                value = fraction.coerceIn(0f, 1f),
                onValueChange = {
                    dragging = true
                    dragValue = it
                },
                onValueChangeFinished = {
                    if (dragging) {
                        dragging = false
                        vm.seekToFraction(dragValue)
                    }
                },
                enabled = canSeek,
                colors = SliderDefaults.colors(
                    thumbColor = MusicColors.Ink,
                    activeTrackColor = MusicColors.Ink,
                    inactiveTrackColor = MusicColors.GlassHigh,
                    disabledThumbColor = MusicColors.Faint,
                    disabledActiveTrackColor = MusicColors.Faint,
                    disabledInactiveTrackColor = MusicColors.Hair,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val shownPosition = if (dragging) (dragValue * total).toLong() else vm.playbackPositionMs
                Text(
                    text = vm.formatTime(shownPosition),
                    color = MusicColors.Muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = vm.formatTime(vm.durationMs()),
                    color = MusicColors.Muted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Spacer(Modifier.height(10.dp))

            // Transport
            var optionsOpen by remember { mutableStateOf(false) }
            val optionsActive = vm.shuffle || vm.repeatMode != "off"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box {
                    MusicIconButton(
                        icon = Icons.Rounded.MoreVert,
                        contentDescription = "Playback options",
                        onClick = { optionsOpen = true },
                        tint = if (optionsActive) MusicColors.Ink else MusicColors.InkDim,
                        background = if (optionsActive) MusicColors.GlassHigh else MusicColors.Glass,
                    )
                    DropdownMenu(
                        expanded = optionsOpen,
                        onDismissRequest = { optionsOpen = false },
                        containerColor = MusicColors.SurfaceHigh,
                    ) {
                        PlaybackOptionItem("Shuffle", vm.shuffle) {
                            optionsOpen = false
                            vm.toggleShuffle()
                        }
                        PlaybackOptionItem("Repeat all", vm.repeatMode == "all") {
                            optionsOpen = false
                            vm.selectRepeat("all")
                        }
                        PlaybackOptionItem("Repeat one", vm.repeatMode == "one") {
                            optionsOpen = false
                            vm.selectRepeat("one")
                        }
                    }
                }
                MusicIconButton(
                    icon = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous song",
                    onClick = { vm.previousTrack() },
                    tint = MusicColors.Ink,
                    background = MusicColors.Glass,
                    size = 52.dp,
                    iconSize = 30.dp,
                )
                Box(
                    modifier = Modifier
                        .size(70.dp)
                        .clip(CircleShape)
                        .background(MusicColors.Accent)
                        .clickable { vm.playPause() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (vm.trackLoading) {
                        CircularProgressIndicator(
                            color = MusicColors.OnAccent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(26.dp),
                        )
                    } else {
                        Icon(
                            imageVector = if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (vm.isPlaying) "Pause" else "Play",
                            tint = MusicColors.OnAccent,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                }
                MusicIconButton(
                    icon = Icons.Rounded.SkipNext,
                    contentDescription = "Next song",
                    onClick = { vm.nextTrack() },
                    tint = MusicColors.Ink,
                    background = MusicColors.Glass,
                    size = 52.dp,
                    iconSize = 30.dp,
                )
                MusicIconButton(
                    icon = Icons.Rounded.QueueMusic,
                    contentDescription = "Show queue",
                    onClick = { vm.openQueue() },
                    tint = MusicColors.InkDim,
                    background = MusicColors.Glass,
                )
            }

            Spacer(Modifier.height(14.dp))

            // Volume
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MusicIconButton(
                    icon = if (vm.muted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                    contentDescription = if (vm.muted) "Unmute" else "Mute",
                    onClick = { vm.toggleMute() },
                    tint = MusicColors.Ink,
                    background = MusicColors.Glass,
                    size = 40.dp,
                    iconSize = 20.dp,
                )
                Spacer(Modifier.width(6.dp))
                Slider(
                    value = if (vm.muted) 0f else (vm.volume / 100f).coerceIn(0f, 1f),
                    onValueChange = { vm.setVolume((it * 100f).roundToInt()) },
                    valueRange = 0f..1f,
                    colors = SliderDefaults.colors(
                        thumbColor = MusicColors.Ink,
                        activeTrackColor = MusicColors.InkDim,
                        inactiveTrackColor = MusicColors.GlassHigh,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "${if (vm.muted) 0 else vm.volume}",
                    color = MusicColors.Muted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(32.dp),
                )
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun PlaybackOptionItem(label: String, checked: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                color = if (checked) MusicColors.Ink else MusicColors.InkDim,
                fontSize = 13.sp,
                fontWeight = if (checked) FontWeight.Bold else FontWeight.Normal,
            )
        },
        trailingIcon = {
            if (checked) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "On",
                    tint = MusicColors.Success,
                    modifier = Modifier.size(16.dp),
                )
            }
        },
        onClick = onClick,
    )
}
