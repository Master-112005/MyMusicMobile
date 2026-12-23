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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import com.myplayer.music.MusicViewModel
import com.myplayer.music.data.PlaylistCovers

@Composable
private fun dialogFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = MusicColors.Ink,
    unfocusedTextColor = MusicColors.Ink,
    focusedContainerColor = MusicColors.Glass,
    unfocusedContainerColor = MusicColors.Glass,
    cursorColor = MusicColors.Ink,
    focusedBorderColor = MusicColors.HairStrong,
    unfocusedBorderColor = MusicColors.Hair,
    focusedPlaceholderColor = MusicColors.Faint,
    unfocusedPlaceholderColor = MusicColors.Muted,
)

@Composable
private fun DialogCard(
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF272727), Color(0xFF1D1D1D))))
                    .border(1.dp, MusicColors.Hair, RoundedCornerShape(22.dp))
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
            ) {
                content()
            }
        }
    }
}

@Composable
fun MusicDialogs(vm: MusicViewModel) {
    if (vm.createPlaylistOpen) CreatePlaylistDialog(vm)
    if (vm.addPlaylistDialog.visible) AddToPlaylistDialog(vm)
    if (vm.confirmDialog.visible) ConfirmDialog(vm)
    if (vm.playlistMenu.visible) PlaylistMenuDialog(vm)
}

@Composable
private fun CreatePlaylistDialog(vm: MusicViewModel) {
    val name = vm.createPlaylistName
    DialogCard(onDismiss = vm::closeCreatePlaylist) {
        Kicker("NEW PLAYLIST")
        Spacer(Modifier.height(8.dp))
        Text("Create Playlist", color = MusicColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = name,
            onValueChange = vm::setCreatePlaylistName,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Playlist name") },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) vm.createPlaylist() }),
            shape = RoundedCornerShape(14.dp),
            colors = dialogFieldColors(),
        )
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PillButton("Cancel", vm::closeCreatePlaylist, Modifier.weight(1f), primary = false)
            PillButton("Create", vm::createPlaylist, Modifier.weight(1f), enabled = name.isNotBlank())
        }
    }
}

@Composable
private fun AddToPlaylistDialog(vm: MusicViewModel) {
    val state = vm.addPlaylistDialog
    DialogCard(onDismiss = vm::closeAddPlaylistDialog) {
        Kicker("SONG PLAYLISTS")
        Spacer(Modifier.height(8.dp))
        Text("Manage Playlists", color = MusicColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Choose which playlists include this song.",
            color = MusicColors.Muted,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(12.dp))
        for (playlist in vm.playlists) {
            val checked = state.selected.contains(playlist.id)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (checked) MusicColors.GlassHigh else MusicColors.Glass)
                    .clickable { vm.togglePlaylistChoice(playlist.id) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PlaylistPoster(
                    coverKey = PlaylistCovers.key(playlist),
                    modifier = Modifier.size(38.dp),
                    corner = 10.dp,
                    iconSize = 18.dp,
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        playlist.name,
                        color = MusicColors.Ink,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${playlist.tracks.size} ${if (playlist.tracks.size == 1) "song" else "songs"}",
                        color = MusicColors.Muted,
                        fontSize = 11.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(if (checked) MusicColors.Accent else Color.Transparent)
                        .border(1.5.dp, if (checked) MusicColors.Accent else MusicColors.HairStrong, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (checked) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = MusicColors.OnAccent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PillButton("Cancel", vm::closeAddPlaylistDialog, Modifier.weight(1f), primary = false)
            PillButton("Save Changes", vm::confirmAddToPlaylist, Modifier.weight(1f))
        }
    }
}

@Composable
private fun ConfirmDialog(vm: MusicViewModel) {
    val state = vm.confirmDialog
    DialogCard(onDismiss = vm::cancelConfirm) {
        Kicker("CONFIRM ACTION")
        Spacer(Modifier.height(8.dp))
        Text(state.title, color = MusicColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(state.message, color = MusicColors.InkDim, fontSize = 13.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PillButton("Cancel", vm::cancelConfirm, Modifier.weight(1f), primary = false)
            PillButton(state.confirmLabel, vm::confirmDialogAction, Modifier.weight(1f), danger = true)
        }
    }
}

@Composable
private fun PlaylistMenuDialog(vm: MusicViewModel) {
    val state = vm.playlistMenu
    DialogCard(onDismiss = vm::closePlaylistMenu) {
        Kicker("PLAYLIST")
        Spacer(Modifier.height(10.dp))
        Text(
            "Playlist options",
            color = MusicColors.Ink,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
        )
        Spacer(Modifier.height(12.dp))
        Text("Cover", color = MusicColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        for (row in PlaylistCovers.keys.chunked(4)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (key in row) {
                    val selected = state.cover == key
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { vm.setPlaylistCover(key) },
                    ) {
                        PlaylistPoster(
                            coverKey = key,
                            modifier = Modifier.matchParentSize(),
                            corner = 10.dp,
                            iconSize = 20.dp,
                        )
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .border(2.dp, Color.White, RoundedCornerShape(10.dp)),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(5.dp)
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x66000000)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Selected",
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
            Spacer(Modifier.height(10.dp))
        }
        Spacer(Modifier.height(10.dp))
        Text("Name", color = MusicColors.Muted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = state.name,
            onValueChange = vm::setPlaylistMenuName,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Playlist name") },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { vm.renameCurrentPlaylist() }),
            shape = RoundedCornerShape(14.dp),
            colors = dialogFieldColors(),
        )
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PillButton("Save name", vm::renameCurrentPlaylist, Modifier.weight(1f))
            PillButton("Delete playlist", vm::requestDeleteCurrentPlaylist, Modifier.weight(1f), danger = true)
        }
        Spacer(Modifier.height(8.dp))
        PillButton("Close", vm::closePlaylistMenu, Modifier.fillMaxWidth(), primary = false)
    }
}
