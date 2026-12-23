package com.myplayer.music.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object MusicColors {
    val Background = Color(0xFF161616)
    val BackgroundSoft = Color(0xFF2A2A2A)
    val Surface = Color(0xFF222222)
    val SurfaceHigh = Color(0xFF2A2A2A)
    val SurfaceRaised = Color(0xFF333333)
    val Ink = Color(0xFFF3F5F7)
    val InkDim = Color(0xB8F3F5F7)
    val Muted = Color(0x85F3F5F7)
    val Faint = Color(0x57F3F5F7)
    val Hair = Color(0x1CFFFFFF)
    val HairStrong = Color(0x38FFFFFF)
    val Glass = Color(0x1AFFFFFF)
    val GlassHigh = Color(0x26FFFFFF)
    val Accent = Color(0xFFE8EDF5)
    val OnAccent = Color(0xFF0A0B0D)
    val Danger = Color(0xFFFF6B6B)
    val DangerSoft = Color(0x22FF6B6B)
    val Success = Color(0xFF7BE3A3)
    val Warning = Color(0xFFFFC36B)
    val Scrim = Color(0xCC000000)
    val SheetScrim = Color(0xA6000000)
    // Desktop MyMusic favourite heart: --ui-text-22 on the dark theme.
    val Heart = Color(0xFFFF375F)
    val HeartSoft = Color(0x1FFF375F)
    val HeartBorder = Color(0x47FF375F)
}

private val MusicScheme = darkColorScheme(
    primary = MusicColors.Accent,
    onPrimary = MusicColors.OnAccent,
    secondary = MusicColors.Ink,
    onSecondary = MusicColors.Background,
    background = MusicColors.Background,
    onBackground = MusicColors.Ink,
    surface = MusicColors.Surface,
    onSurface = MusicColors.Ink,
    surfaceVariant = MusicColors.SurfaceHigh,
    onSurfaceVariant = MusicColors.InkDim,
    error = MusicColors.Danger,
    onError = Color.Black,
    outline = MusicColors.HairStrong,
)

private val MusicTypography = Typography(
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, color = MusicColors.Ink),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 19.sp, color = MusicColors.InkDim),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, color = MusicColors.Muted),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, color = MusicColors.Ink),
    titleSmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = MusicColors.Ink),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, color = MusicColors.Ink),
)

@Composable
fun MusicTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MusicScheme,
        typography = MusicTypography,
        content = content,
    )
}

/** The eight playlist cover swatches shared with the playlist picker. */
fun playlistCoverBrush(key: String): Brush = when (key) {
    "aurora" -> Brush.linearGradient(listOf(Color(0xFF2E6BFF), Color(0xFF57E2C2), Color(0xFFB86BFF)))
    "ember" -> Brush.linearGradient(listOf(Color(0xFFFF8A4C), Color(0xFFC72C41), Color(0xFF3A0D18)))
    "tide" -> Brush.linearGradient(listOf(Color(0xFF1D8CF8), Color(0xFF0B4F8A), Color(0xFF062B4E)))
    "grove" -> Brush.linearGradient(listOf(Color(0xFF4ADE80), Color(0xFF166534), Color(0xFF052E16)))
    "violet" -> Brush.linearGradient(listOf(Color(0xFFA855F7), Color(0xFF5B21B6), Color(0xFF2E1065)))
    "sunset" -> Brush.linearGradient(listOf(Color(0xFFFF8A5B), Color(0xFFFF4D8D), Color(0xFF7928CA)))
    "gold" -> Brush.linearGradient(listOf(Color(0xFFFBBF24), Color(0xFFB45309), Color(0xFF451A03)))
    "mono" -> Brush.linearGradient(listOf(Color(0xFFE5E7EB), Color(0xFF6B7280), Color(0xFF111827)))
    else -> Brush.linearGradient(listOf(Color(0xFF3B4252), Color(0xFF1F2430), Color(0xFF0E1116)))
}
