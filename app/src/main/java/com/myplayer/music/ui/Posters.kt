package com.myplayer.music.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max

/**
 * Desktop MyMusic .cover-* posters: a base gradient, soft radial colour spots
 * and a faint diagonal sheen. Built-in "all" and "favorites" cards get their
 * own special artwork, including the big gradient heart on the favourites card.
 */
fun Modifier.posterCover(key: String): Modifier = drawBehind {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return@drawBehind

    when (key) {
        "all" -> {
            // conic-gradient(from 210deg at 55% 45%, #f97316, #ec4899, #8b5cf6, #06b6d4, #facc15, #f97316)
            drawRect(
                Brush.sweepGradient(
                    listOf(
                        Color(0xFFF97316), Color(0xFFEC4899), Color(0xFF8B5CF6),
                        Color(0xFF06B6D4), Color(0xFFFACC15), Color(0xFFF97316),
                    ),
                    center = Offset(w * 0.55f, h * 0.45f),
                ),
            )
            drawCoverSpots(
                listOf(
                    Triple(0.18f, 0.20f, Color(0xFFFBBF24)),
                    Triple(0.82f, 0.16f, Color(0xFFF472B6)),
                    Triple(0.72f, 0.82f, Color(0xFF22D3EE)),
                    Triple(0.24f, 0.78f, Color(0xFFA78BFA)),
                ),
            )
            drawSheen(0x1FFFFFFF)
        }
        "favorites" -> {
            drawRect(
                Brush.linearGradient(
                    listOf(Color(0xFFF8EEDB), Color(0xFFF0DFC0), Color(0xFFE6CDA4)),
                    start = Offset(0f, 0f),
                    end = Offset(w, h),
                ),
            )
            drawRect(
                Brush.radialGradient(
                    listOf(Color(0x8CFFFFFF), Color(0x00FFFFFF)),
                    center = Offset(w * 0.12f, h * 0.16f),
                    radius = w * 0.45f,
                ),
            )
            // subtle warm paper stripes
            var x = -h
            while (x < w) {
                drawLine(Color(0x1292683A), Offset(x, 0f), Offset(x + h * 0.32f, h), strokeWidth = 1.dp.toPx())
                x += w / 9f
            }
            // Heart poster path from the desktop SVG (viewBox 0 0 50 100),
            // right-aligned across the lower-right of the card.
            fun px(v: Float) = w * (0.36f + 0.64f * v / 50f)
            fun py(v: Float) = h * (0.03f + 0.94f * v / 100f)
            val heart = Path().apply {
                moveTo(px(50f), py(22f))
                cubicTo(px(42f), py(6f), px(22f), py(0f), px(10f), py(12f))
                cubicTo(px(-2f), py(24f), px(2f), py(44f), px(14f), py(58f))
                cubicTo(px(24f), py(70f), px(38f), py(82f), px(50f), py(94f))
                close()
            }
            translate(top = 5.dp.toPx()) {
                drawPath(heart, Color(0x40BE123C))
            }
            drawPath(
                heart,
                Brush.verticalGradient(
                    listOf(Color(0xFFFF97BA), Color(0xFFFB4D8A), Color(0xFFD61F2C)),
                    startY = 0f,
                    endY = h,
                ),
            )
        }
        else -> {
            val style = playlistStyle(key)
            drawRect(
                Brush.linearGradient(
                    style.first,
                    start = Offset(0f, 0f),
                    end = Offset(w, h),
                ),
            )
            drawCoverSpots(style.second)
            drawSheen(0x12FFFFFF)
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCoverSpots(
    spots: List<Triple<Float, Float, Color>>,
) {
    val reach = max(size.width, size.height) * 0.65f
    for ((fx, fy, color) in spots) {
        if (color.alpha <= 0f) continue
        drawRect(
            Brush.radialGradient(
                listOf(color, color.copy(alpha = 0f)),
                center = Offset(size.width * fx, size.height * fy),
                radius = reach,
            ),
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSheen(argb: Int) {
    val tint = Color(argb)
    var x = -size.height
    while (x < size.width) {
        drawLine(
            tint,
            Offset(x, 0f),
            Offset(x + size.height * 0.30f, size.height),
            strokeWidth = 1.dp.toPx(),
        )
        x += size.width / 10f
    }
}

/** Base gradient + #RRGGBB spots for each of the eight desktop playlist covers. */
private fun playlistStyle(key: String): Pair<List<Color>, List<Triple<Float, Float, Color>>> = when (key) {
    "aurora" -> listOf(Color(0xFF0F2A3A), Color(0xFF1D1B4B)) to listOf(
        Triple(0.16f, 0.20f, Color(0xFF5EEAD4)),
        Triple(0.84f, 0.26f, Color(0xFFA78BFA)),
        Triple(0.62f, 0.90f, Color(0xFFF472B6)),
    )
    "ember" -> listOf(Color(0xFF2A0A06), Color(0xFF7C2D12)) to listOf(
        Triple(0.82f, 0.18f, Color(0xFFF43F5E)),
        Triple(0.22f, 0.78f, Color(0xFFFB923C)),
        Triple(0.55f, 0.85f, Color(0x00FB923C)),
    )
    "tide" -> listOf(Color(0xFF031324), Color(0xFF0E4A63)) to listOf(
        Triple(0.78f, 0.22f, Color(0xFF67E8F9)),
        Triple(0.20f, 0.80f, Color(0xFF2563EB)),
        Triple(0.55f, 0.85f, Color(0x0067E8F9)),
    )
    "grove" -> listOf(Color(0xFF0D2114), Color(0xFF14532D)) to listOf(
        Triple(0.24f, 0.24f, Color(0xFFBEF264)),
        Triple(0.80f, 0.70f, Color(0xFF059669)),
        Triple(0.55f, 0.85f, Color(0xFF10B981)),
    )
    "violet" -> listOf(Color(0xFF180A2E), Color(0xFF4C1D95)) to listOf(
        Triple(0.76f, 0.24f, Color(0xFFF0ABFC)),
        Triple(0.22f, 0.76f, Color(0xFF7C3AED)),
        Triple(0.55f, 0.85f, Color(0xFF8B5CF6)),
    )
    "sunset" -> listOf(Color(0xFF3B0A2A), Color(0xFF9D174D)) to listOf(
        Triple(0.70f, 0.22f, Color(0xFFFDE68A)),
        Triple(0.26f, 0.60f, Color(0xFFFB7185)),
        Triple(0.55f, 0.85f, Color(0xFFF472B6)),
    )
    "gold" -> listOf(Color(0xFF2A1C05), Color(0xFF78350F)) to listOf(
        Triple(0.72f, 0.24f, Color(0xFFFDE68A)),
        Triple(0.24f, 0.78f, Color(0xFFB45309)),
        Triple(0.55f, 0.85f, Color(0xFFF59E0B)),
    )
    "mono" -> listOf(Color(0xFF111214), Color(0xFF2B2D31)) to listOf(
        Triple(0.74f, 0.22f, Color(0xFFE5E7EB)),
        Triple(0.24f, 0.78f, Color(0xFF6B7280)),
        Triple(0.55f, 0.85f, Color(0xFF9CA3AF)),
    )
    else -> listOf(Color(0xFF111214), Color(0xFF2B2D31)) to listOf(
        Triple(0.74f, 0.22f, Color(0xFFE5E7EB)),
        Triple(0.24f, 0.78f, Color(0xFF374151)),
        Triple(0.55f, 0.85f, Color(0xFF6B7280)),
    )
}

/** Square full-bleed card with the title over a dark fade, as on desktop. */
@Composable
fun PosterCard(key: String, title: String, subtitle: String, icon: ImageVector?, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(17.dp))
            .posterCover(key)
            .border(1.dp, MusicColors.HairStrong, RoundedCornerShape(17.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Transparent,
                        0.30f to Color.Transparent,
                        0.55f to Color(0x66000000),
                        1f to Color(0xD9000000),
                    ),
                ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(12.dp)) {
            if (icon != null) {
                val isFavorites = key == "favorites"
                val isAll = key == "all"
                Box(
                    Modifier
                        .size(if (isAll) 52.dp else 44.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isFavorites -> Brush.linearGradient(
                                    listOf(Color(0xFFFF97BA), Color(0xFFFB4D8A), Color(0xFFD61F2C)),
                                )
                                isAll -> Brush.linearGradient(
                                    listOf(Color(0x22FFFFFF), Color(0x11FFFFFF)),
                                )
                                else -> Brush.linearGradient(
                                    listOf(Color(0x40FFFFFF), Color(0x1FFFFFFF)),
                                )
                            },
                        )
                        .then(
                            if (isFavorites) Modifier.border(1.dp, Color(0x73FFFFFF), CircleShape)
                            else if (isAll) Modifier
                            else Modifier.border(1.dp, Color(0x4DFFFFFF), CircleShape),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(if (isAll) 30.dp else 23.dp),
                    )
                }
                Spacer(Modifier.height(5.dp))
            }
            Text(
                title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(subtitle, color = Color(0xCCFFFFFF), fontSize = 11.sp, maxLines = 1)
        }
    }
}

/**
 * Spinning CD behind the player artwork, matching the desktop `.artwork-disc`:
 * dark grooves, a conic light sheen and a rim highlight. It only turns while
 * music is playing and resumes from the same angle after a pause.
 */
@Composable
fun RotatingDisc(playing: Boolean, modifier: Modifier = Modifier) {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = 0L
        while (true) {
            val now = withFrameNanos { it }
            if (last != 0L) {
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.1f)
                // One full turn every 14 seconds, like the desktop animation.
                angle = (angle + dt * (360f / 14f)) % 360f
            }
            last = now
        }
    }
    Canvas(modifier.graphicsLayer { rotationZ = angle }) {
        val radius = size.minDimension / 2f
        val centre = Offset(size.width / 2f, size.height / 2f)
        // Disc body with a soft light source at the top-left.
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFF2E2E2E), Color(0xFF0A0A0A), Color(0xFF000000)),
                center = Offset(size.width * 0.36f, size.height * 0.28f),
                radius = size.maxDimension * 0.95f,
            ),
            radius = radius,
            center = centre,
        )
        // Grooves
        for (i in 8..19) {
            drawCircle(
                color = Color(0x2EFFFFFF),
                radius = radius * i / 20f,
                center = centre,
                style = Stroke(width = 1.dp.toPx()),
            )
        }
        // Rotating conic sheen (desktop: conic-gradient from 210deg).
        drawCircle(
            brush = Brush.sweepGradient(
                0.00f to Color(0x38FFFFFF),
                0.18f to Color.Transparent,
                0.52f to Color.Transparent,
                0.68f to Color(0x1AFFFFFF),
                0.82f to Color.Transparent,
                1.00f to Color(0x38FFFFFF),
                center = centre,
            ),
            radius = radius,
            center = centre,
        )
        // Hub rings (mostly hidden behind the cover, visible on the rim).
        drawCircle(color = Color(0xFF050505), radius = radius * 0.18f, center = centre)
        drawCircle(color = Color(0xFF1C1C1C), radius = radius * 0.085f, center = centre)
        drawCircle(
            color = Color(0x33FFFFFF),
            radius = radius,
            center = centre,
            style = Stroke(width = 1.dp.toPx()),
        )
    }
}
