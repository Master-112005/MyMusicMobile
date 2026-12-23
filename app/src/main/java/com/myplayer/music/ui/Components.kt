package com.myplayer.music.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.shape.GenericShape
import com.myplayer.music.MusicViewModel
import com.myplayer.music.data.PlaylistCovers
import com.myplayer.music.data.Track

@Composable
fun Kicker(text: String, modifier: Modifier = Modifier, color: Color = MusicColors.Muted) {
    Text(
        text = text.uppercase(),
        modifier = modifier,
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.6.sp,
        lineHeight = 14.sp,
    )
}

@Composable
fun MusicIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MusicColors.Ink,
    background: Color = Color.Transparent,
    borderColor: Color? = null,
    size: Dp = 42.dp,
    iconSize: Dp = 22.dp,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background)
            .then(
                if (borderColor != null) Modifier.border(1.dp, borderColor, CircleShape) else Modifier,
            ),
        enabled = enabled,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (enabled) tint else MusicColors.Faint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = true,
    danger: Boolean = false,
) {
    val background = when {
        danger -> MusicColors.DangerSoft
        primary -> MusicColors.Accent
        else -> MusicColors.Glass
    }
    val foreground = when {
        !enabled -> MusicColors.Faint
        danger -> MusicColors.Danger
        primary -> MusicColors.OnAccent
        else -> MusicColors.Ink
    }
    val border = when {
        primary && !danger -> null
        danger -> BorderStroke(1.dp, MusicColors.Danger.copy(alpha = 0.3f))
        else -> BorderStroke(1.dp, MusicColors.Hair)
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (enabled) background else MusicColors.Glass.copy(alpha = 0.05f))
            .then(if (border != null) Modifier.border(border, RoundedCornerShape(50)) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = foreground,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun Artwork(
    bitmap: ImageBitmap?,
    modifier: Modifier = Modifier,
    corner: Dp = 14.dp,
    glyphSize: Dp = 30.dp,
    glyphTint: Color = MusicColors.Muted,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(MusicColors.SurfaceHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(
                        androidx.compose.ui.graphics.Brush.linearGradient(
                            listOf(Color(0xFF2B303A), Color(0xFF191C22), Color(0xFF101216)),
                        ),
                    ),
            )
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = glyphTint,
                modifier = Modifier.size(glyphSize),
            )
        }
    }
}

@Composable
fun PlaylistPoster(
    coverKey: String,
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp,
    iconSize: Dp = 26.dp,
    icon: ImageVector = Icons.Rounded.PlaylistPlay,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .posterCover(coverKey),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.88f),
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    padding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(MusicColors.Surface)
            .border(1.dp, MusicColors.Hair, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

@Composable
fun EmptyState(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 44.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(MusicColors.Glass),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MusicColors.Muted,
                modifier = Modifier.size(30.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = title,
            color = MusicColors.Ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = MusicColors.Muted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            PillButton(text = actionLabel, onClick = onAction)
        }
    }
}

@Composable
fun TrackRow(
    vm: MusicViewModel,
    track: Track,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val isCurrent = vm.currentTrack()?.path == track.path
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isCurrent) MusicColors.Glass else Color.Transparent)
            .clickable(onClick = onPlay)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(
            bitmap = vm.coverFor(track.path),
            modifier = Modifier.size(46.dp),
            corner = 12.dp,
            glyphSize = 20.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.displayTitle,
                color = if (isCurrent) MusicColors.Ink else MusicColors.Ink,
                fontSize = 14.sp,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle ?: listOf(track.displayArtist, track.album)
                    .filter { it.isNotBlank() }
                    .joinToString(" \u00b7 "),
                color = MusicColors.Muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (vm.isQueuedNext(track.path)) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(MusicColors.GlassHigh)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text("UP NEXT", color = MusicColors.Ink, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
            }
            Spacer(Modifier.width(4.dp))
        }
        val liked = vm.isFavorite(track.path)
        MusicIconButton(
            if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            if (liked) "Remove from favorites" else "Add to favorites",
            { vm.toggleFavoriteForTrack(track.path) },
            tint = if (liked) MusicColors.Heart else MusicColors.Muted,
            background = if (liked) MusicColors.HeartSoft else Color.Transparent,
            borderColor = if (liked) MusicColors.HeartBorder else null,
            size = 34.dp,
            iconSize = 19.dp,
        )
        Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
    }
}

@Composable
fun SortPicker(current: String, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val labels = mapOf("manual" to "Manual", "title" to "Title", "date-added" to "Date Added")
    Box {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MusicColors.Glass)
                .clickable { expanded = true }
                .padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "SORT: ${labels[current]?.uppercase() ?: "MANUAL"}",
                color = MusicColors.InkDim,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.9.sp,
            )
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = "Sort songs by",
                tint = MusicColors.Muted,
                modifier = Modifier.size(16.dp),
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MusicColors.SurfaceHigh,
        ) {
            for ((value, label) in labels) {
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label,
                            color = if (value == current) MusicColors.Ink else MusicColors.InkDim,
                            fontWeight = if (value == current) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    },
                )
            }
        }
    }
}

@Composable
fun ToastHost(message: String?, modifier: Modifier = Modifier) {
    if (message == null) return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 26.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Text(
            text = message,
            color = MusicColors.Ink,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xF2222222))
                .border(1.dp, MusicColors.HairStrong, RoundedCornerShape(16.dp))
                .padding(horizontal = 18.dp, vertical = 11.dp),
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = 4.dp, bottom = 4.dp),
        color = MusicColors.Muted,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.4.sp,
    )
}

@Composable
fun coverKeyFor(playlist: com.myplayer.music.data.Playlist): String = PlaylistCovers.key(playlist)

/** Rounded triangle used as the custom play glyph inside circular transport buttons. */
val PlayGlyphShape = GenericShape { size, _ ->
    moveTo(size.width * 0.20f, size.height * 0.10f)
    lineTo(size.width * 0.86f, size.height * 0.5f)
    lineTo(size.width * 0.20f, size.height * 0.90f)
    close()
}

@Composable
fun PlayGlyph(modifier: Modifier = Modifier, color: Color = MusicColors.OnAccent) {
    Box(
        modifier = modifier
            .background(color, PlayGlyphShape),
    )
}

@Composable
fun PauseGlyph(modifier: Modifier = Modifier, color: Color = MusicColors.OnAccent) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .height(18.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(18.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color),
        )
    }
}
