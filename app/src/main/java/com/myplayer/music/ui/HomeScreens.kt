package com.myplayer.music.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.rounded.RemoveCircleOutline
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
fun MainHome(vm: MusicViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MusicColors.Background)
            .statusBarsPadding(),
    ) {
        HomeTopBar(vm)
        Box(modifier = Modifier.weight(1f)) {
            when (vm.homeView) {
                "all" -> LibraryList(vm, emptyTitle = "No songs yet", emptySubtitle = "Add music in HomeTunes on your PC, then refresh", showRefresh = true)
                "favorites" -> LibraryList(vm, emptyTitle = "Your favorite songs will appear here", emptySubtitle = "Tap the heart on a song to save it here.", showRefresh = false)
                "recommendations" -> RecommendationsScreen(vm)
                "playlist" -> PlaylistScreen(vm)
                "search" -> SearchScreen(vm)
                "queue" -> QueueScreen(vm)
                "settings" -> SettingsScreen(vm)
                else -> HomeOverview(vm)
            }
        }
        MiniPlayerBar(vm)
    }
}

@Composable
private fun HomeTopBar(vm: MusicViewModel) {
    val onHome = vm.homeView == "home"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!onHome) {
            MusicIconButton(Icons.Rounded.ArrowBack, "Back", { vm.homeBack() })
        } else {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MusicColors.Glass),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = MusicColors.Ink, modifier = Modifier.size(20.dp))
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Kicker(
                when (vm.homeView) {
                    "home" -> "YOUR MUSIC"
                    "all" -> "LIBRARY"
                    "playlist" -> "PLAYLIST"
                    "favorites" -> "COLLECTION"
                    "recommendations" -> "FOR YOU"
                    "queue" -> "UP NEXT"
                    "search" -> "FIND MUSIC"
                    "settings" -> "APP"
                    else -> "MYMUSIC"
                },
            )
            Text(
                text = if (onHome) "MyMusic" else vm.viewTitle(),
                color = MusicColors.Ink,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        when (vm.homeView) {
            "home" -> {
                MusicIconButton(Icons.Rounded.Refresh, "Refresh library", { vm.rescan() })
                MusicIconButton(Icons.Rounded.Search, "Search library", { vm.openSearch() })
                MusicIconButton(Icons.Rounded.Settings, "Settings", { vm.showHome("settings") })
            }
            "all", "favorites", "recommendations" -> {
                MusicIconButton(Icons.Rounded.Refresh, "Refresh library", { vm.rescan() })
                MusicIconButton(Icons.Rounded.Search, "Search library", { vm.openSearch() })
                MusicIconButton(Icons.Rounded.Home, "Home", { vm.showHome() })
            }
            "playlist" -> {
                if (vm.canManagePlaylist()) {
                    MusicIconButton(Icons.Rounded.MoreVert, "Playlist options", { vm.openPlaylistMenu() })
                }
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
                    listOf(Color(0xFF1E2A3A), Color(0xFF1A1F2A)),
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
private fun HomeOverview(vm: MusicViewModel) {
    val tracks = vm.tracks
    val favoriteCount = tracks.count { vm.favorites.contains(it.path) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        UpdateBar(vm)

        // Recommendations shelf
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
                                Artwork(
                                    bitmap = vm.coverFor(track.path),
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

        // Shortcut cards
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

        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel("PLAYLISTS", modifier = Modifier.weight(1f))
            PillButton(text = "New playlist", onClick = { vm.openCreatePlaylist() }, primary = false)
        }
        Spacer(Modifier.height(8.dp))
        if (vm.playlists.isEmpty()) {
            GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(16.dp)) {
                Column {
                    Text("No playlists yet", color = MusicColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Create a playlist to group songs from your HomeTunes library.",
                        color = MusicColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    PillButton(text = "Create playlist", onClick = { vm.openCreatePlaylist() }, primary = false)
                }
            }
        } else {
            for (row in vm.playlists.chunked(2)) {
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
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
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
private fun ShortcutCard(
    modifier: Modifier,
    coverKey: String,
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MusicColors.Surface)
            .border(1.dp, MusicColors.Hair, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(
                    when (coverKey) {
                        "all" -> Brush.linearGradient(listOf(Color(0xFF3A4A6B), Color(0xFF1C2436), Color(0xFF101420)))
                        else -> Brush.linearGradient(listOf(Color(0xFF5A2B45), Color(0xFF3A1B31), Color(0xFF1A0E18)))
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text(title, color = MusicColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = MusicColors.Muted, fontSize = 12.sp)
    }
}

@Composable
private fun PlaylistCard(playlist: Playlist, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(MusicColors.Surface)
            .border(1.dp, MusicColors.Hair, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
    ) {
        PlaylistPoster(
            coverKey = PlaylistCovers.key(playlist),
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp),
            corner = 13.dp,
            iconSize = 32.dp,
        )
        Spacer(Modifier.height(10.dp))
        Text(playlist.name, color = MusicColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            "${playlist.tracks.size} ${if (playlist.tracks.size == 1) "song" else "songs"}",
            color = MusicColors.Muted,
            fontSize = 12.sp,
        )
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
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlaylistPoster(
                coverKey = PlaylistCovers.key(playlist),
                modifier = Modifier.size(64.dp),
                corner = 16.dp,
                iconSize = 26.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(playlist.name, color = MusicColors.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${playlist.tracks.size} ${if (playlist.tracks.size == 1) "song" else "songs"}",
                    color = MusicColors.Muted,
                    fontSize = 12.sp,
                )
            }
            if (list.isNotEmpty()) {
                PillButton(text = "Play", onClick = { vm.playFromRow(list.first()) })
            }
            Spacer(Modifier.width(6.dp))
            MusicIconButton(Icons.Rounded.MoreVert, "Playlist options", { vm.openPlaylistMenu() })
        }
        SortBar(vm)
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
            shape = RoundedCornerShape(16.dp),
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
                    TrackRow(vm = vm, track = track, onPlay = { vm.playFromRow(track) }) {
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
                    subtitle = "Nothing in the queue. Swipe right on a song to play it next.",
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
                    ) {
                        var expanded by remember { mutableStateOf(false) }
                        if (!isCurrent && vm.canRemoveTrack(track)) {
                            MusicIconButton(
                                icon = Icons.Rounded.RemoveCircleOutline,
                                contentDescription = "Remove from queue",
                                onClick = { vm.removeFromQueue(track.path) },
                                tint = MusicColors.Muted,
                                size = 34.dp,
                                iconSize = 19.dp,
                            )
                        }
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
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MusicColors.Glass),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MusicColors.InkDim, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = MusicColors.Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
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
        GlassCard(modifier = Modifier.fillMaxWidth(), padding = PaddingValues(0.dp)) {
            Column { content() }
        }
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
            HorizontalDivider(color = MusicColors.Hair, modifier = Modifier.padding(horizontal = 14.dp))
            SettingsRow(
                icon = Icons.Rounded.Refresh,
                title = "Refresh library",
                subtitle = vm.settingsLibraryStatus(),
            ) {
                PillButton("Refresh", { vm.rescan() }, primary = false)
            }
            HorizontalDivider(color = MusicColors.Hair, modifier = Modifier.padding(horizontal = 14.dp))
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
            HorizontalDivider(color = MusicColors.Hair, modifier = Modifier.padding(horizontal = 14.dp))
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
            HorizontalDivider(color = MusicColors.Hair, modifier = Modifier.padding(horizontal = 14.dp))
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
            HorizontalDivider(color = MusicColors.Hair, modifier = Modifier.padding(horizontal = 14.dp))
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MusicColors.Surface)
            .border(1.dp, MusicColors.Hair, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .navigationBarsPadding()
            .padding(start = 10.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { vm.showPlayer() }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Artwork(
                    bitmap = track?.let { vm.coverFor(it.path) },
                    modifier = Modifier.size(42.dp),
                    corner = 11.dp,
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
