package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.GnssConstellation
import com.example.data.local.SatelliteInfo
import com.example.ui.theme.ConstellationBeidou
import com.example.ui.theme.ConstellationGalileo
import com.example.ui.theme.ConstellationGlonass
import com.example.ui.theme.ConstellationGps
import com.example.ui.theme.ConstellationOther
import com.example.ui.theme.ConstellationQzss
import com.example.ui.theme.LocalTelemetryPalette
import com.example.ui.theme.MonoFontFamily
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

fun constellationColor(constellation: GnssConstellation): Color = when (constellation) {
    GnssConstellation.GPS -> ConstellationGps
    GnssConstellation.QZSS -> ConstellationQzss
    GnssConstellation.GLONASS -> ConstellationGlonass
    GnssConstellation.GALILEO -> ConstellationGalileo
    GnssConstellation.BEIDOU -> ConstellationBeidou
    GnssConstellation.OTHER -> ConstellationOther
}

@Composable
fun GnssSkyplot(
    satellites: List<SatelliteInfo>,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val textMeasurer = rememberTextMeasurer()
    val cd = stringResource(R.string.cd_skyplot)

    val infiniteTransition = rememberInfiniteTransition(label = "skyplot_sweep")
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep_angle"
    )

    val cardinalStyle = remember(labelColor) {
        TextStyle(fontFamily = MonoFontFamily, fontSize = 10.sp, color = labelColor)
    }

    Canvas(
        modifier = modifier
            .aspectRatio(1f)
            .semantics { contentDescription = cd }
    ) {
        val radius = min(size.width, size.height) * 0.42f
        val center = Offset(size.width / 2f, size.height / 2f)

        // Subtle radar sweep glow when monitoring
        if (isActive) {
            rotate(degrees = sweepAngle, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to Color.Transparent,
                        0.72f to Color.Transparent,
                        1.0f to primaryColor.copy(alpha = 0.22f)
                    ),
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = true,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = androidx.compose.ui.geometry.Size(radius * 2f, radius * 2f)
                )
            }
        }

        // Elevation rings (0°, 30°, 60°)
        listOf(1f, 0.667f, 0.333f).forEach { frac ->
            drawCircle(
                color = palette.chartGrid,
                radius = radius * frac,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )
        }

        // N-S and E-W axes
        drawLine(
            color = palette.chartGrid,
            start = Offset(center.x - radius, center.y),
            end = Offset(center.x + radius, center.y),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = palette.chartGrid,
            start = Offset(center.x, center.y - radius),
            end = Offset(center.x, center.y + radius),
            strokeWidth = 1.dp.toPx()
        )

        // Cardinal letters
        listOf(
            "N" to Offset(center.x, center.y - radius - 9.dp.toPx()),
            "S" to Offset(center.x, center.y + radius + 9.dp.toPx()),
            "E" to Offset(center.x + radius + 9.dp.toPx(), center.y),
            "W" to Offset(center.x - radius - 9.dp.toPx(), center.y)
        ).forEach { (letter, pos) ->
            val layout = textMeasurer.measure(letter, cardinalStyle)
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(pos.x - layout.size.width / 2f, pos.y - layout.size.height / 2f)
            )
        }

        // Plot each satellite using azimuth (0=N clockwise) and elevation (90=center, 0=edge)
        satellites.forEach { sat ->
            val rFrac = ((90f - sat.elevationDegrees.coerceIn(0f, 90f)) / 90f).coerceIn(0f, 1f)
            val rad = Math.toRadians(sat.azimuthDegrees.toDouble())
            val sx = center.x + (radius * rFrac * sin(rad)).toFloat()
            val sy = center.y - (radius * rFrac * cos(rad)).toFloat()
            val color = constellationColor(sat.constellation)

            if (sat.usedInFix) {
                drawCircle(color = color.copy(alpha = 0.25f), radius = 6.5.dp.toPx(), center = Offset(sx, sy))
                drawCircle(color = color, radius = 3.5.dp.toPx(), center = Offset(sx, sy))
            } else {
                drawCircle(
                    color = color.copy(alpha = 0.7f),
                    radius = 3.dp.toPx(),
                    center = Offset(sx, sy),
                    style = Stroke(width = 1.3.dp.toPx())
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConstellationLegend(
    satellites: List<SatelliteInfo>,
    modifier: Modifier = Modifier
) {
    val counts = remember(satellites) {
        listOf(
            GnssConstellation.GPS,
            GnssConstellation.QZSS,
            GnssConstellation.GLONASS,
            GnssConstellation.GALILEO,
            GnssConstellation.BEIDOU
        ).map { c ->
            val matching = satellites.filter { it.constellation == c }
            Triple(c, matching.count { it.usedInFix }, matching.size)
        }
    }

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        counts.forEach { (constellation, used, total) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(constellationColor(constellation))
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "${constellation.label} $used/$total",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (total > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
