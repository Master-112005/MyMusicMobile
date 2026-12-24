package com.myplayer.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myplayer.music.MusicViewModel
import com.myplayer.music.data.Playlist
import com.myplayer.music.data.PlaylistCovers
import com.myplayer.music.data.Track

@Composable
fun MainHome(vm: MusicViewModel, embedded: Boolean = false) {
    // Recommendations start hidden; the top-bar button shows or hides them.
    var recommendationsOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MusicColors.Background)
            .then(if (embedded) Modifier else Modifier.statusBarsPadding()),
    ) {
        HomeTopBar(
            vm = vm,
            recommendationsOpen = recommendationsOpen,
            onToggleRecommendations = { recommendationsOpen = !recommendationsOpen },
        )
        Box(modifier = Modifier.weight(1f).align(Alignment.CenterHorizontally).widthIn(max = 840.dp).fillMaxWidth()) {
            when (vm.homeView) {
                "all" -> LibraryList(vm, emptyTitle = "No songs yet", emptySubtitle = "Add music in HomeTunes on your PC, then refresh", showRefresh = true)
                "favorites" -> LibraryList(vm, emptyTitle = "Your favorite songs will appear here", emptySubtitle = "Tap the heart on a song to save it here.", showRefresh = false)
                "recommendations" -> RecommendationsScreen(vm)
                "playlist" -> PlaylistScreen(vm)
                "search" -> SearchScreen(vm)
                "queue" -> QueueScreen(vm)
                "settings" -> SettingsScreen(vm)
                else -> HomeOverview(vm, showRecommendations = recommendationsOpen, tabletLayout = embedded)
            }
        }
        if (!embedded) MiniPlayerBar(vm)
    }
}

@Composable
private fun HomeTopBar(
    vm: MusicViewModel,
    recommendationsOpen: Boolean,
    onToggleRecommendations: () -> Unit,
) {
    val onHome = vm.homeView == "home"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!onHome) {
            MusicIconButton(Icons.Rounded.ArrowBack, "Back", { vm.homeBack() })
            if (vm.homeView == "playlist") {
                Spacer(Modifier.weight(1f))
            } else {
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Kicker(
                        when (vm.homeView) {
                            "all" -> "LIBRARY"
                            "favorites" -> "COLLECTION"
                            "recommendations" -> "FOR YOU"
                            "queue" -> "UP NEXT"
                            "search" -> "FIND MUSIC"
                            "settings" -> "APP"
                            else -> "MYMUSIC"
                        },
                    )
                    Text(
                        text = vm.viewTitle(),
                        color = MusicColors.Ink,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        } else {
            Spacer(Modifier.width(10.dp))
            Text(
                text = "MyMusic",
                color = MusicColors.Ink,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when (vm.homeView) {
            "home" -> {
                MusicIconButton(Icons.Rounded.Refresh, "Refresh library", { vm.rescan() })
                MusicIconButton(
                    icon = Icons.Rounded.AutoAwesome,
                    contentDescription = if (recommendationsOpen) "Hide recommendations" else "Show recommendations",
                    onClick = onToggleRecommendations,
                    tint = if (recommendationsOpen) MusicColors.Ink else MusicColors.InkDim,
                    background = if (recommendationsOpen) MusicColors.GlassHigh else Color.Transparent,
                )
                MusicIconButton(Icons.Rounded.Search, "Search library", { vm.openSearch() })
                MusicIconButton(Icons.Rounded.Add, "New playlist", { vm.openCreatePlaylist() })
                MusicIconButton(Icons.Rounded.Settings, "Settings", { vm.showHome("settings") })
            }
            "all", "favorites", "recommendations" -> {
                MusicIconButton(Icons.Rounded.Refresh, "Refresh library", { vm.rescan() })
                MusicIconButton(Icons.Rounded.Search, "Search library", { vm.openSearch() })
                MusicIconButton(Icons.Rounded.Home, "Home", { vm.showHome() })
            }
            "playlist" -> {
                MusicIconButton(Icons.Rounded.Refresh, "Refresh library", { vm.rescan() })
                MusicIconButton(Icons.Rounded.Search, "Search library", { vm.openSearch() })
                MusicIconButton(Icons.Rounded.Home, "Home", { vm.showHome() })
            }
            "settings", "queue" -> {
                MusicIconButton(Icons.Rounded.Home, "Home", { vm.showHome() })
            }
        }
    }
}

@Composable
private fun UpdateBar(vm: MusicViewModel) {
    if (!vm.updateBarVisible()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.horizontalGradient(
                    listOf(MusicColors.GlassHigh, MusicColors.Glass),
                ),
            )
            .border(1.dp, MusicColors.Hair, RoundedCornerShape(16.dp))
            .clickable { vm.openUpdateSheet() }
            .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.Download, contentDescription = null, tint = MusicColors.Ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("Update available", color = MusicColors.Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Text(vm.updateBarNote(), color = MusicColors.Muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PillButton(text = "Update", onClick = { vm.openUpdateSheet() }, primary = false)
        MusicIconButton(Icons.Rounded.Close, "Dismiss update", { vm.dismissUpdate() }, size = 34.dp, iconSize = 18.dp, tint = MusicColors.Muted)
    }
}

@Composable
private fun HomeOverview(vm: MusicViewModel, showRecommendations: Boolean, tabletLayout: Boolean = false) {
    val tracks = vm.tracks
    val favoriteCount = tracks.count { vm.favorites.contains(it.path) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        UpdateBar(vm)

        // Recommendations shelf: only shown while toggled on from the top bar.
        if (showRecommendations) {
        GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { vm.showHome("recommendations") }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MusicColors.GlassHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MusicColors.Ink, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Recommendations", color = MusicColors.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text("Based on your listening", color = MusicColors.Muted, fontSize = 12.sp)
                    }
                    Text("See all", color = MusicColors.InkDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = MusicColors.InkDim, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.height(12.dp))
                val preview = vm.recommendedTracks(6)
                if (preview.isEmpty()) {
                    Text(
                        text = if (tracks.isEmpty()) "Connect HomeTunes to load your library" else "Play and favorite songs to personalize your recommendations.",
                        color = MusicColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                } else {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        for (track in preview.take(4)) {
                            Column(
                                modifier = Modifier
                                    .width(122.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { vm.playRecommendedTrack(track.path) }
                                    .padding(bottom = 4.dp),
                            ) {
                                TrackArtwork(
                                    vm = vm,
                                    track = track,
                                    modifier = Modifier.size(122.dp),
                                    corner = 14.dp,
                                    glyphSize = 32.dp,
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = track.displayTitle,
                                    color = MusicColors.Ink,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = track.displayArtist,
                                    color = MusicColors.Muted,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

            Spacer(Modifier.height(14.dp))
        }

        // One PLAYLISTS section: default collections on top, created playlists below.
        Spacer(Modifier.height(4.dp))
        SectionLabel("PLAYLISTS")
        Spacer(Modifier.height(8.dp))
        if (tabletLayout) {
            // Tablet: shortcuts and playlists share one grid so every card has
            // the same size and shape.
            TabletPlaylistGrid(vm, tracks.size, favoriteCount)
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ShortcutCard(
                    modifier = Modifier.weight(1f),
                    coverKey = "all",
                    icon = Icons.Rounded.LibraryMusic,
                    title = "All Songs",
                    subtitle = "${tracks.size} ${if (tracks.size == 1) "song" else "songs"}",
                    onClick = { vm.showHome("all") },
                )
                ShortcutCard(
                    modifier = Modifier.weight(1f),
                    coverKey = "favorites",
                    icon = Icons.Rounded.Favorite,
                    title = "Favorites",
                    subtitle = "$favoriteCount ${if (favoriteCount == 1) "song" else "songs"}",
                    onClick = { vm.showHome("favorites") },
                )
            }
            Spacer(Modifier.height(12.dp))
            if (vm.playlists.isEmpty()) {
                GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
                    Column {
                        Text("No playlists yet", color = MusicColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Tap + in the top bar to create a playlist and group songs from your HomeTunes library.",
                            color = MusicColors.Muted,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            } else {
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val columns = when {
                        maxWidth >= 860.dp -> 4
                        maxWidth >= 540.dp -> 3
                        else -> 2
                    }
                    Column {
                        for (row in vm.playlists.chunked(columns)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                for (playlist in row) {
                                    PlaylistCard(
                                        playlist = playlist,
                                        modifier = Modifier.weight(1f),
                                        onClick = { vm.showHome("playlist", playlist.id) },
                                    )
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        if (!vm.connected) {
            GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
                Column {
                    Text(
                        text = if (vm.connection == null) "Connect to HomeTunes" else "HomeTunes is not connected",
                        color = MusicColors.Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (vm.connection == null) {
                            "Pair with the HomeTunes server on your PC to load its music library."
                        } else {
                            "This phone is paired. Make sure HomeTunes is running and the PC is reachable, then try again."
                        },
                        color = MusicColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    PillButton(
                        text = if (vm.connection == null) "Pair" else "Connect",
                        onClick = { vm.settingsConnectionAction() },
                        primary = false,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ShortcutCard(modifier: Modifier, coverKey: String, icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) =
    PosterCard(coverKey, title, subtitle, icon, modifier, onClick)

@Composable
private fun PlaylistCard(playlist: Playlist, modifier: Modifier = Modifier, onClick: () -> Unit) =
    PosterCard(
        key = PlaylistCovers.key(playlist),
        title = playlist.name,
        subtitle = "${playlist.tracks.size} ${if (playlist.tracks.size == 1) "song" else "songs"}",
        icon = null,
        modifier = modifier,
        onClick = onClick,
    )

private data class PosterGridItem(
    val key: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector?,
    val onClick: () -> Unit,
)

/** Tablet grid: shortcuts and playlists are equal-sized square cards. */
@Composable
private fun TabletPlaylistGrid(vm: MusicViewModel, songCount: Int, favoriteCount: Int) {
    val items = buildList {
        add(
            PosterGridItem(
                key = "all",
                title = "All Songs",
                subtitle = "$songCount ${if (songCount == 1) "song" else "songs"}",
                icon = Icons.Rounded.LibraryMusic,
                onClick = { vm.showHome("all") },
            ),
        )
        add(
            PosterGridItem(
                key = "favorites",
                title = "Favorites",
                subtitle = "$favoriteCount ${if (favoriteCount == 1) "song" else "songs"}",
                icon = Icons.Rounded.Favorite,
                onClick = { vm.showHome("favorites") },
            ),
        )
        for (playlist in vm.playlists) {
            add(
                PosterGridItem(
                    key = PlaylistCovers.key(playlist),
                    title = playlist.name,
                    subtitle = "${playlist.tracks.size} ${if (playlist.tracks.size == 1) "song" else "songs"}",
                    icon = null,
                    onClick = { vm.showHome("playlist", playlist.id) },
                ),
            )
        }
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= 860.dp -> 4
            maxWidth >= 540.dp -> 3
            else -> 2
        }
        Column {
            for (row in items.chunked(columns)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (item in row) {
                        PosterCard(
                            key = item.key,
                            title = item.title,
                            subtitle = item.subtitle,
                            icon = item.icon,
                            modifier = Modifier.weight(1f),
                            onClick = item.onClick,
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun SortBar(vm: MusicViewModel) {
    if (!vm.showSortToolbar()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Kicker("SORT BY", modifier = Modifier.weight(1f))
        SortPicker(current = vm.sortMode, onSelect = vm::setSortMode)
    }
}

@Composable
private fun LibraryList(vm: MusicViewModel, emptyTitle: String, emptySubtitle: String, showRefresh: Boolean) {
    val list = vm.queueTracks()
    Column(modifier = Modifier.fillMaxSize()) {
        SortBar(vm)
        if (list.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                EmptyState(
                    title = if (vm.tracks.isEmpty() && !showRefresh) emptyTitle else if (vm.tracks.isEmpty()) emptyTitle else emptyTitle,
                    subtitle = if (vm.tracks.isEmpty()) emptySubtitle else null,
                    actionLabel = if (showRefresh && vm.connected) "Refresh" else null,
                    onAction = if (showRefresh && vm.connected) ({ vm.rescan() }) else null,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 24.dp),
            ) {
                items(list, key = { it.path }) { track ->
                    TrackRow(
                        vm = vm,
                        track = track,
                        onPlay = { vm.playFromRow(track) },
                        onSwipeLeft = { vm.queuePlayNext(track) },
                        onSwipeRight = if (vm.canRemoveFromQueue(track)) ({ vm.removeFromQueue(track.path) }) else null,
                    ) {
                        LibraryTrackMenu(vm, track, inPlaylist = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryTrackMenu(vm: MusicViewModel, track: Track, inPlaylist: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        MusicIconButton(
            icon = Icons.Rounded.MoreVert,
            contentDescription = "Song options",
            onClick = { expanded = true },
            tint = MusicColors.Muted,
            size = 34.dp,
            iconSize = 19.dp,
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MusicColors.SurfaceHigh,
        ) {
            MenuItem("Play next") { vm.queuePlayNext(track) }
            MenuItem("Add to playlist") { vm.addTrackToPlaylist(track.path, promoteAdded = inPlaylist) }
            if (inPlaylist) {
                MenuItem("Remove from playlist") { vm.removeTrackFromPlaylist(track.path) }
            }
            if (vm.canReorderTrack(track)) {
                HorizontalDivider(color = MusicColors.Hair)
                MenuItem("Move up") { vm.reorderTrackUp(track) }
                MenuItem("Move down") { vm.reorderTrackDown(track) }
            }
        }
    }
}

@Composable
private fun MenuItem(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                color = if (enabled) MusicColors.Ink else MusicColors.Faint,
                fontSize = 13.sp,
            )
        },
        enabled = enabled,
        onClick = onClick,
    )
}

@Composable
private fun PlaylistScreen(vm: MusicViewModel) {
    val playlist = vm.playlists.firstOrNull { it.id == vm.selectedPlaylistId }
    if (playlist == null) {
        EmptyState(
            title = "Playlist unavailable",
            subtitle = "This playlist was removed.",
            actionLabel = "Back to Home",
            onAction = { vm.showHome() },
        )
        return
    }
    val list = vm.queueTracks()
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = playlist.name,
                color = MusicColors.Ink,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            SortPicker(current = vm.sortMode, onSelect = vm::setSortMode)
            MusicIconButton(
                icon = Icons.Rounded.MoreVert,
                contentDescription = "Playlist options",
                onClick = { vm.openPlaylistMenu() },
                tint = MusicColors.Muted,
                size = 34.dp,
                iconSize = 19.dp,
            )
        }
        if (list.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                EmptyState(
                    title = if (vm.tracks.isEmpty()) "No songs yet" else "This playlist is empty",
                    subtitle = if (vm.tracks.isEmpty()) "Add music in HomeTunes on your PC, then refresh" else "Add songs from All Songs.",
                    actionLabel = if (vm.tracks.isEmpty()) "Add songs" else null,
                    onAction = if (vm.tracks.isEmpty()) ({ vm.showHome("all") }) else null,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 24.dp),
            ) {
                items(list, key = { it.path }) { track ->
                    TrackRow(
                        vm = vm,
                        track = track,
                        onPlay = { vm.playFromRow(track) },
                        onRemoveFromPlaylist = { vm.removeTrackFromPlaylist(track.path) },
                        onSwipeLeft = { vm.queuePlayNext(track) },
                        onSwipeRight = if (vm.canRemoveFromQueue(track)) ({ vm.removeFromQueue(track.path) }) else null,
                    ) {
                        LibraryTrackMenu(vm, track, inPlaylist = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecommendationsScreen(vm: MusicViewModel) {
    val list = vm.recommendedTracks(50)
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Made for You", color = MusicColors.Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(vm.recommendationCountLabel(), color = MusicColors.Muted, fontSize = 12.sp)
            }
        }
        if (list.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                EmptyState(
                    title = if (vm.tracks.isEmpty()) "No songs yet" else "Recommendations are getting ready",
                    subtitle = if (vm.tracks.isEmpty()) "Connect HomeTunes to load your library." else "Play and favorite songs to personalize your recommendations.",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 24.dp, top = 4.dp),
            ) {
                items(list, key = { it.path }) { track ->
                    TrackRow(
                        vm = vm,
                        track = track,
                        onPlay = { vm.playRecommendedTrack(track.path) },
                        onSwipeLeft = { vm.queuePlayNext(track) },
                        onSwipeRight = if (vm.canRemoveFromQueue(track)) ({ vm.removeFromQueue(track.path) }) else null,
                    ) {
                        var expanded by remember { mutableStateOf(false) }
                        Box {
                            MusicIconButton(
                                icon = Icons.Rounded.MoreVert,
                                contentDescription = "Song options",
                                onClick = { expanded = true },
                                tint = MusicColors.Muted,
                                size = 34.dp,
                                iconSize = 19.dp,
                            )
                            DropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false },
                                containerColor = MusicColors.SurfaceHigh,
                            ) {
                                MenuItem("Play next") { vm.queuePlayNext(track) }
                                MenuItem("Add to playlist") { vm.addTrackToPlaylist(track.path) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchScreen(vm: MusicViewModel) {
    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = vm.searchQuery,
            onValueChange = vm::setSearchQuery,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            singleLine = true,
            placeholder = { Text("Search songs, artists, or albums") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = MusicColors.Muted) },
            trailingIcon = {
                if (vm.searchQuery.isNotEmpty()) {
                    MusicIconButton(Icons.Rounded.Close, "Clear search", { vm.setSearchQuery("") }, size = 36.dp, iconSize = 18.dp, tint = MusicColors.Muted)
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            shape = RoundedCornerShape(50),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = MusicColors.Ink,
                unfocusedTextColor = MusicColors.Ink,
                focusedContainerColor = MusicColors.Glass,
                unfocusedContainerColor = MusicColors.Glass,
                cursorColor = MusicColors.Ink,
                focusedBorderColor = MusicColors.HairStrong,
                unfocusedBorderColor = MusicColors.Hair,
                focusedPlaceholderColor = MusicColors.Faint,
                unfocusedPlaceholderColor = MusicColors.Muted,
            ),
        )
        val results = vm.searchResults
        if (results.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                EmptyState(
                    title = vm.queueEmptyMessage(),
                    subtitle = if (vm.searchQuery.isBlank()) "Use title, artist, album, genre, year, or fields like artist:name -live." else null,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 24.dp),
            ) {
                items(results, key = { it.path }) { track ->
                    TrackRow(
                        vm = vm,
                        track = track,
                        onPlay = { vm.playFromRow(track) },
                        onSwipeLeft = { vm.queuePlayNext(track) },
                        onSwipeRight = if (vm.canRemoveFromQueue(track)) ({ vm.removeFromQueue(track.path) }) else null,
                    ) {
                        LibraryTrackMenu(vm, track, inPlaylist = false)
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueScreen(vm: MusicViewModel) {
    val list = vm.queueTracks()
    val currentPath = vm.currentTrack()?.path
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${vm.upcomingCount()} up next",
                color = MusicColors.Muted,
                fontSize = 12.sp,
                modifier = Modifier.weight(1f),
            )
            if (vm.queueReturnToPlayer) {
                PillButton(text = "Back to player", onClick = { vm.showPlayer() }, primary = false)
            }
        }
        if (list.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
            ) {
                EmptyState(
                    title = "Queue is empty",
                    subtitle = "Nothing in the queue. Swipe left on a song to add it, swipe right in the queue to remove it.",
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 24.dp),
            ) {
                items(list, key = { it.path }) { track ->
                    val isCurrent = track.path == currentPath
                    TrackRow(
                        vm = vm,
                        track = track,
                        onPlay = { vm.playFromRow(track) },
                        subtitle = if (isCurrent) "Now playing" else null,
                        showFavorite = false,
                        onSwipeLeft = if (!isCurrent) ({ vm.queuePlayNext(track) }) else null,
                        onSwipeRight = if (vm.canRemoveFromQueue(track)) ({ vm.removeFromQueue(track.path) }) else null,
                    ) {
                        var expanded by remember { mutableStateOf(false) }
                        Box {
                            MusicIconButton(
                                icon = Icons.Rounded.MoreVert,
                                contentDescription = "Queue options",
                                onClick = { expanded = true },
                                tint = MusicColors.Muted,
                                size = 34.dp,
                                iconSize = 19.dp,
                            )
                            DropdownMenu(
                                expanded = expanded,
                                onDismissRequest = { expanded = false },
                                containerColor = MusicColors.SurfaceHigh,
                            ) {
                                if (!isCurrent) {
                                    MenuItem("Play next") { vm.queuePlayNext(track) }
                                    MenuItem("Remove from queue") { vm.removeFromQueue(track.path) }
                                }
                                if (vm.canReorderTrack(track)) {
                                    MenuItem("Move up") { vm.reorderTrackUp(track) }
                                    MenuItem("Move down") { vm.reorderTrackDown(track) }
                                }
                                MenuItem("Add to playlist") { vm.addTrackToPlaylist(track.path) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 70.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(MusicColors.GlassHigh, MusicColors.Glass)))
            .border(1.dp, MusicColors.Hair, RoundedCornerShape(16.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(MusicColors.Glass)
                .border(1.dp, MusicColors.HairStrong, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MusicColors.InkDim, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MusicColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(subtitle, color = MusicColors.Muted, fontSize = 12.sp, lineHeight = 17.sp)
        }
        Spacer(Modifier.width(10.dp))
        trailing()
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.padding(bottom = 16.dp)) {
        SectionLabel(title, modifier = Modifier.padding(start = 6.dp, bottom = 8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

@Composable
private fun SettingsScreen(vm: MusicViewModel) {
    var aboutOpen by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(6.dp))
        SettingsGroup("CONNECTION") {
            SettingsRow(
                icon = Icons.Rounded.Cloud,
                title = "HomeTunes server",
                subtitle = vm.settingsServerStatus(),
            ) {
                PillButton(vm.settingsFolderAction(), { vm.settingsConnectionAction() }, primary = false)
            }
            SettingsRow(
                icon = Icons.Rounded.Refresh,
                title = "Refresh library",
                subtitle = vm.settingsLibraryStatus(),
            ) {
                PillButton("Refresh", { vm.rescan() }, primary = false)
            }
            SettingsRow(
                icon = Icons.Rounded.Lock,
                title = "Pairing",
                subtitle = vm.settingsPairingStatus(),
            ) {
                PillButton(vm.settingsPairActionLabel(), { vm.settingsPairAction() }, primary = false)
            }
        }

        SettingsGroup("REMOTE ACCESS") {
            SettingsRow(
                icon = Icons.Rounded.Public,
                title = "Built-in Tailscale",
                subtitle = vm.tailscaleStatusText(),
            ) {
                PillButton(
                    text = vm.settingsTailscaleToggleLabel(),
                    onClick = { vm.toggleTailscale() },
                    enabled = !vm.tailscaleToggleDisabled,
                    primary = false,
                )
            }
            SettingsRow(
                icon = Icons.Rounded.AccountCircle,
                title = "Tailscale account",
                subtitle = vm.tailscaleAuthText(),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PillButton(
                        text = vm.settingsTailscaleSignInLabel(),
                        onClick = { vm.signInTailscale() },
                        enabled = !vm.tailscaleSignInDisabled(),
                        primary = false,
                    )
                    PillButton(
                        text = vm.settingsTailscaleSignOutLabel(),
                        onClick = { vm.requestTailscaleSignOut() },
                        enabled = !vm.tailscaleSignOutDisabled(),
                        primary = false,
                        danger = true,
                    )
                }
            }
        }

        SettingsGroup("APP") {
            SettingsRow(
                icon = Icons.Rounded.Download,
                title = "App updates",
                subtitle = vm.updateStatusText(),
            ) {
                PillButton(
                    text = vm.settingsUpdateActionLabel(),
                    onClick = { vm.settingsUpdateAction() },
                    enabled = vm.settingsUpdateActionEnabled(),
                    primary = false,
                )
            }
            SettingsRow(
                icon = Icons.Rounded.SystemUpdateAlt,
                title = "Check on launch",
                subtitle = "Looks for a new version when the app opens. No personal data is sent.",
            ) {
                Switch(
                    checked = vm.autoUpdateEnabled,
                    onCheckedChange = vm::setAutoUpdate,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MusicColors.OnAccent,
                        checkedTrackColor = MusicColors.Accent,
                        uncheckedThumbColor = MusicColors.InkDim,
                        uncheckedTrackColor = MusicColors.GlassHigh,
                        uncheckedBorderColor = MusicColors.HairStrong,
                    ),
                )
            }
            SettingsRow(
                icon = Icons.Rounded.Info,
                title = "About",
                subtitle = "Version and updates",
                modifier = Modifier.clickable { aboutOpen = !aboutOpen },
            ) {
                Icon(
                    imageVector = if (aboutOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = "Toggle about",
                    tint = MusicColors.Muted,
                    modifier = Modifier.size(20.dp),
                )
            }
            if (aboutOpen) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MusicColors.Glass)
                        .padding(14.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("MyMusic Mobile", color = MusicColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(vm.aboutVersion(), color = MusicColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Your HomeTunes library, streamed to your phone. Your music stays on your PC.",
                        color = MusicColors.InkDim,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Android \u00b7 HomeTunes client", color = MusicColors.Muted, fontSize = 11.sp)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun MiniPlayerBar(vm: MusicViewModel) {
    val track = vm.currentTrack()
    val loading = vm.trackLoading
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 10.dp, end = 10.dp, top = 6.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(19.dp))
                .background(Brush.linearGradient(listOf(MusicColors.GlassHigh, MusicColors.Glass)))
                .border(1.dp, MusicColors.HairStrong, RoundedCornerShape(19.dp))
                .padding(start = 9.dp, end = 7.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { vm.showPlayer() },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TrackArtwork(
                    vm = vm,
                    track = track,
                    modifier = Modifier.size(42.dp),
                    corner = 10.dp,
                    glyphSize = 18.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            loading -> "Loading from HomeTunes\u2026"
                            track != null -> track.displayTitle
                            else -> "Not Playing"
                        },
                        color = MusicColors.Ink,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = when {
                            loading -> "Loading from HomeTunes\u2026"
                            track != null -> track.displayArtist
                            else -> "Choose a song"
                        },
                        color = MusicColors.Muted,
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (track != null) {
                val liked = vm.isFavorite(track.path)
                MusicIconButton(
                    if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    if (liked) "Remove from favorites" else "Add to favorites",
                    { vm.toggleFavorite() },
                    tint = if (liked) MusicColors.Heart else MusicColors.InkDim,
                    background = if (liked) MusicColors.HeartSoft else Color.Transparent,
                    borderColor = if (liked) MusicColors.HeartBorder else null,
                    size = 38.dp,
                    iconSize = 20.dp,
                )
                MusicIconButton(Icons.Rounded.QueueMusic, "Show queue", { vm.openQueue() }, tint = MusicColors.InkDim, size = 38.dp, iconSize = 20.dp)
            }
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(MusicColors.Accent)
                    .clickable { vm.playPause() },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (vm.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (vm.isPlaying) "Pause" else "Play",
                    tint = MusicColors.OnAccent,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}
