package com.myplayer.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.OpenInFull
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myplayer.music.MusicViewModel
import com.myplayer.music.data.Track
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun PlayerScreen(vm: MusicViewModel) {
    val isTablet = LocalConfiguration.current.smallestScreenWidthDp >= 600
    val meta = playerMeta(vm)
    VolumeSync(vm)
    if (isTablet) {
        // Tablet full-player view: artwork on top, controls along the bottom.
        TabletFullPlayerScreen(vm, meta)
    } else {
        PhonePlayerScreen(vm, meta)
    }
}

private data class PlayerMeta(
    val track: Track?,
    val eyebrow: String,
    val countLabel: String,
    val title: String,
    val artist: String,
    val favorite: Boolean,
)

private fun playerMeta(vm: MusicViewModel): PlayerMeta {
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
    return PlayerMeta(track, eyebrow, countLabel, title, artist, favorite)
}

/** Keeps the volume bar in sync with hardware keys and other apps. */
@Composable
private fun VolumeSync(vm: MusicViewModel) {
    LaunchedEffect(vm) {
        while (true) {
            vm.refreshDeviceVolume()
            delay(200)
        }
    }
}

@Composable
private fun PhonePlayerScreen(vm: MusicViewModel, meta: PlayerMeta) {
    val track = meta.track
    val eyebrow = meta.eyebrow
    val countLabel = meta.countLabel
    val title = meta.title
    val artist = meta.artist
    val favorite = meta.favorite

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
        PlayerTopBar(vm)

        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val wide = maxWidth >= 720.dp
            if (wide) {
                // Tablet / landscape: artwork on the left, fixed-height info and
                // controls on the right so nothing jumps or scrolls out of sight.
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val side = minOf(maxWidth * 0.9f, maxHeight * 0.92f).coerceIn(160.dp, 460.dp)
                        ArtworkBlock(
                            vm = vm,
                            track = track,
                            loading = vm.trackLoading,
                            modifier = Modifier.size(side),
                        )
                    }
                    Spacer(Modifier.width(36.dp))
                    Box(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 520.dp)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            PlayerInfoRow(eyebrow, countLabel)
                            TrackTitleRow(
                                title = title,
                                artist = artist,
                                favorite = favorite,
                                onFavorite = { vm.toggleFavorite() },
                                onAddToPlaylist = {
                                    if (track != null) vm.addTrackToPlaylist(track.path)
                                    else vm.showToast("Play a song before adding it to a playlist")
                                },
                            )
                            Spacer(Modifier.height(8.dp))
                            SeekSection(vm, track?.path)
                            Spacer(Modifier.height(10.dp))
                            TransportRow(vm)
                            Spacer(Modifier.height(12.dp))
                            VolumeRow(vm)
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 560.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PlayerInfoRow(eyebrow, countLabel)
                        ArtworkBlock(
                            vm = vm,
                            track = track,
                            loading = vm.trackLoading,
                            modifier = Modifier
                                .widthIn(max = 340.dp)
                                .fillMaxWidth()
                                .aspectRatio(1f),
                        )
                        Spacer(Modifier.height(18.dp))
                        TrackTitleRow(
                            title = title,
                            artist = artist,
                            favorite = favorite,
                            onFavorite = { vm.toggleFavorite() },
                            onAddToPlaylist = {
                                if (track != null) vm.addTrackToPlaylist(track.path)
                                else vm.showToast("Play a song before adding it to a playlist")
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                        SeekSection(vm, track?.path)
                        Spacer(Modifier.height(10.dp))
                        TransportRow(vm)
                        Spacer(Modifier.height(14.dp))
                        VolumeRow(vm)
                        Spacer(Modifier.height(20.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerTopBar(vm: MusicViewModel) {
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
}

/** Tablet full-player view. */
@Composable
private fun TabletFullPlayerScreen(vm: MusicViewModel, meta: PlayerMeta) {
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
        PlayerTopBar(vm)
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            val gap = 28.dp
            if (maxWidth >= maxHeight) {
                // Horizontal full player: artwork left, controls right. The
                // cover sits artPadding inside its disc, so reserve the same
                // inset on the right; the visible cover and controls then have
                // equal gaps to the left and right edges.
                val innerHeight = (maxHeight - gap * 2).coerceAtLeast(0.dp)
                val columnWidth = ((maxWidth - gap * 3) / 2).coerceAtLeast(0.dp)
                val predictedSide = minOf(columnWidth, innerHeight).coerceAtMost(440.dp)
                val artPadding = (predictedSide * 0.15f).coerceIn(20.dp, 48.dp)
                val predictedControls = minOf(columnWidth, 430.dp)
                val trailingInset = (
                    artPadding + (predictedControls - predictedSide) / 2
                ).coerceAtLeast(0.dp)
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(
                            start = gap,
                            top = gap,
                            end = gap + trailingInset,
                            bottom = gap,
                        ),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val side = minOf(maxWidth, maxHeight).coerceAtMost(440.dp)
                        ArtworkBlock(
                            vm = vm,
                            track = meta.track,
                            loading = vm.trackLoading,
                            modifier = Modifier.size(side),
                            artPadding = (side * 0.15f).coerceIn(20.dp, 48.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center,
                    ) {
                        PlayerControls(
                            vm = vm,
                            meta = meta,
                            compact = true,
                            modifier = Modifier
                                .widthIn(max = 430.dp)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                        )
                    }
                }
            } else {
                // Vertical full player: artwork on top with the controls right
                // below it, centred vertically and inset by the same gap on
                // every edge.
                val side = minOf(maxWidth - gap * 2, maxHeight * 0.52f).coerceAtMost(440.dp)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(gap),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ArtworkBlock(
                            vm = vm,
                            track = meta.track,
                            loading = vm.trackLoading,
                            modifier = Modifier.size(side),
                            artPadding = (side * 0.15f).coerceIn(20.dp, 48.dp),
                        )
                        Spacer(Modifier.height(gap))
                        PlayerControls(
                            vm = vm,
                            meta = meta,
                            compact = false,
                            modifier = Modifier
                                .widthIn(max = 500.dp)
                                .fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerControls(
    vm: MusicViewModel,
    meta: PlayerMeta,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PlayerInfoRow(meta.eyebrow, meta.countLabel)
        TrackTitleRow(
            title = meta.title,
            artist = meta.artist,
            favorite = meta.favorite,
            onFavorite = { vm.toggleFavorite() },
            onAddToPlaylist = {
                if (meta.track != null) vm.addTrackToPlaylist(meta.track.path)
                else vm.showToast("Play a song before adding it to a playlist")
            },
            compact = compact,
        )
        Spacer(Modifier.height(if (compact) 6.dp else 8.dp))
        SeekSection(vm, meta.track?.path)
        Spacer(Modifier.height(if (compact) 8.dp else 10.dp))
        TransportRow(vm, compact = compact)
        Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
        VolumeRow(vm)
    }
}

@Composable
private fun OpenFullPlayerButton(
    onClick: () -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    MusicIconButton(
        icon = Icons.Rounded.OpenInFull,
        contentDescription = "Open full player",
        onClick = onClick,
        modifier = modifier,
        tint = MusicColors.Ink,
        background = MusicColors.GlassHigh,
        borderColor = MusicColors.HairStrong,
        size = if (compact) 32.dp else 38.dp,
        iconSize = if (compact) 16.dp else 19.dp,
    )
}

/**
 * Full player embedded in the tablet split layout. Landscape home stacks the
 * artwork above the controls in its rounded vertical card; portrait home puts
 * the artwork on the left and the controls on the right of its rounded
 * horizontal card.
 */
@Composable
internal fun TabletPlayerPanel(
    vm: MusicViewModel,
    stacked: Boolean,
    modifier: Modifier = Modifier,
) {
    val meta = playerMeta(vm)
    VolumeSync(vm)
    BoxWithConstraints(
        modifier = modifier.background(
            Brush.verticalGradient(
                listOf(MusicColors.BackgroundSoft, MusicColors.Background, MusicColors.Background),
            ),
        ),
    ) {
        val compact = maxWidth < 700.dp || maxHeight < 380.dp
        if (stacked) {
            // Horizontal home: artwork on top, smaller controls below.
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        horizontal = if (compact) 16.dp else 24.dp,
                        vertical = if (compact) 10.dp else 16.dp,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    val side = minOf(maxWidth, maxHeight).coerceAtMost(440.dp)
                    val artPadding = (side * 0.15f).coerceIn(18.dp, 48.dp)
                    Box(modifier = Modifier.size(side)) {
                        ArtworkBlock(
                            vm = vm,
                            track = meta.track,
                            loading = vm.trackLoading,
                            modifier = Modifier.fillMaxSize(),
                            artPadding = artPadding,
                        )
                        OpenFullPlayerButton(
                            onClick = { vm.showPlayer() },
                            compact = compact,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(artPadding + (if (compact) 6.dp else 8.dp)),
                        )
                    }
                }
                Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
                PlayerControls(
                    vm = vm,
                    meta = meta,
                    compact = true,
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth(),
                )
            }
        } else {
            // Horizontal card: CD/artwork left and controls right. The bright
            // cover sits artPadding inside its disc, so reserve that inset on
            // the right as well; the visible cover and controls then have the
            // same gap to the left and right card edges.
            val padH = if (compact) 16.dp else 24.dp
            val padV = if (compact) 8.dp else 16.dp
            val itemGap = if (compact) 16.dp else 24.dp
            val availableWidth = (maxWidth - padH * 2).coerceAtLeast(0.dp)
            val availableHeight = (maxHeight - padV * 2).coerceAtLeast(0.dp)
            val controlsMax = if (compact) 340.dp else 400.dp
            val side = minOf(availableHeight, availableWidth * 0.42f).coerceAtMost(440.dp)
            val artPadding = (side * 0.15f).coerceIn(18.dp, 48.dp)
            val controlsWidth = (availableWidth - side - itemGap - artPadding)
                .coerceIn(0.dp, controlsMax)
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        start = padH,
                        top = padV,
                        end = padH + artPadding,
                        bottom = padV,
                    ),
                horizontalArrangement = Arrangement.spacedBy(itemGap, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.size(side)) {
                    ArtworkBlock(
                        vm = vm,
                        track = meta.track,
                        loading = vm.trackLoading,
                        modifier = Modifier.fillMaxSize(),
                        artPadding = artPadding,
                    )
                    OpenFullPlayerButton(
                        onClick = { vm.showPlayer() },
                        compact = compact,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(artPadding + (if (compact) 6.dp else 8.dp)),
                    )
                }
                Box(
                    modifier = Modifier
                        .width(controlsWidth)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    PlayerControls(
                        vm = vm,
                        meta = meta,
                        compact = compact,
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerInfoRow(eyebrow: String, countLabel: String) {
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
}

@Composable
private fun ArtworkBlock(
    vm: MusicViewModel,
    track: Track?,
    loading: Boolean,
    modifier: Modifier = Modifier,
    artPadding: Dp = 48.dp,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        RotatingDisc(
            playing = vm.isPlaying && vm.currentIndex >= 0,
            modifier = Modifier.matchParentSize(),
        )
        TrackArtwork(
            vm = vm,
            track = track,
            modifier = Modifier
                .fillMaxSize()
                .padding(artPadding),
            corner = 28.dp,
            glyphSize = 76.dp,
        )
        if (loading) {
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
}

@Composable
private fun TrackTitleRow(
    title: String,
    artist: String,
    favorite: Boolean,
    onFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit,
    compact: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            // Fixed two-line title + one-line details: the controls below never
            // shift when a long or short song loads.
            Text(
                text = title,
                color = MusicColors.Ink,
                fontSize = if (compact) 18.sp else 22.sp,
                lineHeight = if (compact) 22.sp else 27.sp,
                fontWeight = FontWeight.Bold,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = artist,
                color = MusicColors.InkDim,
                fontSize = if (compact) 12.sp else 13.sp,
                lineHeight = if (compact) 16.sp else 18.sp,
                minLines = 1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        MusicIconButton(
            icon = if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = if (favorite) "Remove from favorites" else "Add to favorites",
            onClick = onFavorite,
            tint = if (favorite) MusicColors.Heart else MusicColors.Ink,
            background = if (favorite) MusicColors.HeartSoft else MusicColors.Glass,
            borderColor = if (favorite) MusicColors.HeartBorder else null,
            size = if (compact) 36.dp else 42.dp,
            iconSize = if (compact) 18.dp else 22.dp,
        )
        Spacer(Modifier.width(8.dp))
        MusicIconButton(
            icon = Icons.Rounded.PlaylistAdd,
            contentDescription = "Add current song to playlists",
            onClick = onAddToPlaylist,
            tint = MusicColors.Ink,
            background = MusicColors.Glass,
            size = if (compact) 36.dp else 42.dp,
            iconSize = if (compact) 18.dp else 22.dp,
        )
    }
}

@Composable
private fun SeekSection(vm: MusicViewModel, trackPath: String?) {
    val total = vm.durationMs().coerceAtLeast(1L)
    var dragging by remember { mutableStateOf(false) }
    var dragValue by remember { mutableStateOf(0f) }
    LaunchedEffect(trackPath, vm.currentIndex) {
        dragging = false
        dragValue = 0f
    }
    val canSeek = vm.currentIndex >= 0 && !vm.trackLoading && !vm.playbackEnded
    val fraction = if (dragging) dragValue else (vm.playbackPositionMs.toFloat() / total.toFloat()).coerceIn(0f, 1f)

    Column(modifier = Modifier.fillMaxWidth()) {
        // Visualizer sits behind the thin seek rail.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp),
            contentAlignment = Alignment.Center,
        ) {
            Visualizer(
                playing = vm.isPlaying,
                modifier = Modifier.matchParentSize(),
            )
            MusicSeekBar(
                fraction = fraction,
                enabled = canSeek,
                onSeekStart = { dragging = true },
                onSeek = {
                    dragging = true
                    dragValue = it
                },
                onSeekFinished = {
                    if (dragging) {
                        dragging = false
                        vm.seekToFraction(dragValue)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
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
    }
}

@Composable
private fun TransportRow(vm: MusicViewModel, compact: Boolean = false) {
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
                size = if (compact) 34.dp else 42.dp,
                iconSize = if (compact) 18.dp else 22.dp,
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
            size = if (compact) 44.dp else 52.dp,
            iconSize = if (compact) 24.dp else 30.dp,
        )
        Box(
            modifier = Modifier
                .size(if (compact) 58.dp else 70.dp)
                .clip(CircleShape)
                .background(MusicColors.Accent)
                .clickable { vm.playPause() },
            contentAlignment = Alignment.Center,
        ) {
            if (vm.trackLoading) {
                CircularProgressIndicator(
                    color = MusicColors.OnAccent,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(if (compact) 22.dp else 26.dp),
                )
            } else {
                Icon(
                    imageVector = if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (vm.isPlaying) "Pause" else "Play",
                    tint = MusicColors.OnAccent,
                    modifier = Modifier.size(if (compact) 28.dp else 38.dp),
                )
            }
        }
        MusicIconButton(
            icon = Icons.Rounded.SkipNext,
            contentDescription = "Next song",
            onClick = { vm.nextTrack() },
            tint = MusicColors.Ink,
            background = MusicColors.Glass,
            size = if (compact) 44.dp else 52.dp,
            iconSize = if (compact) 24.dp else 30.dp,
        )
        MusicIconButton(
            icon = Icons.Rounded.QueueMusic,
            contentDescription = "Show queue",
            onClick = { vm.openQueue() },
            tint = MusicColors.InkDim,
            background = MusicColors.Glass,
            size = if (compact) 34.dp else 42.dp,
            iconSize = if (compact) 18.dp else 22.dp,
        )
    }
}

@Composable
private fun VolumeRow(vm: MusicViewModel) {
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
        MusicSeekBar(
            fraction = if (vm.muted) 0f else (vm.volume / 100f).coerceIn(0f, 1f),
            enabled = true,
            onSeekStart = {},
            onSeek = { vm.setVolume((it * 100f).roundToInt()) },
            onSeekFinished = {},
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
