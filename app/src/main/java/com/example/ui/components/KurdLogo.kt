package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.localization.LocalBrowserStrings
import com.example.ui.theme.KurdEmerald
import com.example.ui.theme.KurdGold
import com.example.ui.theme.LocalReducedMotion
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun KurdLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 76.dp,
    isPrivate: Boolean = false,
    animateRing: Boolean = false
) {
    val reducedMotion = LocalReducedMotion.current
    val primary = if (isPrivate) MaterialTheme.colorScheme.primary else KurdEmerald
    val secondary = if (isPrivate) Color(0xFFE9D5FF) else KurdGold

    val rotation = if (animateRing && !reducedMotion) {
        val transition = rememberInfiniteTransition(label = "kurd_logo_orbit")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "orbit_angle"
        )
        angle
    } else {
        -24f
    }

    Canvas(modifier = modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val r = this.size.minDimension / 2f

        // Outer meridian ring
        drawCircle(
            brush = Brush.sweepGradient(listOf(primary, secondary, primary)),
            radius = r * 0.88f,
            center = Offset(cx, cy),
            style = Stroke(width = r * 0.11f, cap = StrokeCap.Round)
        )

        // Tilted orbital arc
        rotate(degrees = rotation, pivot = Offset(cx, cy)) {
            drawOval(
                color = primary.copy(alpha = 0.85f),
                topLeft = Offset(cx - r * 0.94f, cy - r * 0.34f),
                size = androidx.compose.ui.geometry.Size(r * 1.88f, r * 0.68f),
                style = Stroke(width = r * 0.08f)
            )
        }

        // Stylized 12-ray sun burst
        val rays = 12
        val sunPath = Path()
        for (i in 0 until rays * 2) {
            val angle = (i * PI / rays) - PI / 2.0
            val rayRadius = if (i % 2 == 0) r * 0.64f else r * 0.36f
            val px = cx + (rayRadius * cos(angle)).toFloat()
            val py = cy + (rayRadius * sin(angle)).toFloat()
            if (i == 0) sunPath.moveTo(px, py) else sunPath.lineTo(px, py)
        }
        sunPath.close()
        drawPath(
            path = sunPath,
            brush = Brush.radialGradient(
                colors = listOf(secondary, secondary.copy(alpha = 0.88f)),
                center = Offset(cx, cy),
                radius = r * 0.65f
            )
        )

        // Central compass needle
        val needle = Path().apply {
            moveTo(cx, cy - r * 0.44f)
            lineTo(cx + r * 0.13f, cy)
            lineTo(cx, cy + r * 0.44f)
            lineTo(cx - r * 0.13f, cy)
            close()
        }
        drawPath(path = needle, color = primary)
        drawCircle(color = Color(0xFF12192B), radius = r * 0.075f, center = Offset(cx, cy))
    }
}

@Composable
fun KurdBrandHeader(
    isPrivate: Boolean,
    modifier: Modifier = Modifier
) {
    val strings = LocalBrowserStrings.current
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        KurdLogoMark(size = 82.dp, isPrivate = isPrivate, animateRing = true)
        Spacer(modifier = Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = strings.appName,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = if (isPrivate) strings.privateTabs else strings.tagline,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
