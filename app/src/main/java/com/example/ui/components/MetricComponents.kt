package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AccuracyGrade
import com.example.data.local.LiveTelemetry
import com.example.ui.theme.LocalTelemetryPalette
import com.example.ui.theme.TelemetryNumericLarge
import com.example.ui.theme.TelemetryNumericMedium
import com.example.ui.theme.TelemetryNumericSmall
import com.example.ui.theme.TelemetryPalette
import com.example.ui.viewmodel.RecordingState
import com.example.ui.viewmodel.RecordingStatus
import java.util.Locale

fun gradeColor(grade: AccuracyGrade, palette: TelemetryPalette): Color = when (grade) {
    AccuracyGrade.EXCELLENT -> palette.excellent
    AccuracyGrade.GOOD -> palette.good
    AccuracyGrade.FAIR -> palette.fair
    AccuracyGrade.POOR -> palette.poor
    AccuracyGrade.UNKNOWN -> palette.chartGrid
}

@Composable
fun gradeLabel(grade: AccuracyGrade): String = when (grade) {
    AccuracyGrade.EXCELLENT -> stringResource(R.string.grade_excellent)
    AccuracyGrade.GOOD -> stringResource(R.string.grade_good)
    AccuracyGrade.FAIR -> stringResource(R.string.grade_fair)
    AccuracyGrade.POOR -> stringResource(R.string.grade_poor)
    AccuracyGrade.UNKNOWN -> stringResource(R.string.grade_unknown)
}

fun formatMeters(meters: Float?): String {
    if (meters == null || meters.isNaN()) return "--"
    return when {
        meters < 10f -> String.format(Locale.US, "%.2f m", meters)
        meters < 100f -> String.format(Locale.US, "%.1f m", meters)
        else -> String.format(Locale.US, "%.0f m", meters)
    }
}

fun formatCn0(cn0DbHz: Float?): String {
    if (cn0DbHz == null || cn0DbHz.isNaN()) return "--"
    return String.format(Locale.US, "%.1f dB-Hz", cn0DbHz)
}

fun formatDop(dop: Float?): String {
    if (dop == null || dop.isNaN()) return "--"
    return String.format(Locale.US, "%.2f", dop)
}

fun cn0QualityColor(cn0DbHz: Float?, palette: TelemetryPalette): Color {
    if (cn0DbHz == null || cn0DbHz.isNaN()) return palette.chartGrid
    return when {
        cn0DbHz >= 35f -> palette.excellent
        cn0DbHz >= 28f -> palette.good
        cn0DbHz >= 20f -> palette.fair
        else -> palette.poor
    }
}

fun dopQualityColor(dop: Float?, palette: TelemetryPalette): Color {
    if (dop == null || dop.isNaN()) return palette.chartGrid
    return when {
        dop <= 1.5f -> palette.excellent
        dop <= 2.5f -> palette.good
        dop <= 5.0f -> palette.fair
        else -> palette.poor
    }
}

@Composable
fun dopQualityLabel(dop: Float?): String {
    if (dop == null || dop.isNaN()) return stringResource(R.string.dop_unknown)
    return when {
        dop <= 1.0f -> stringResource(R.string.dop_ideal)
        dop <= 2.0f -> stringResource(R.string.dop_excellent)
        dop <= 5.0f -> stringResource(R.string.dop_good)
        dop <= 10.0f -> stringResource(R.string.dop_fair)
        else -> stringResource(R.string.dop_poor)
    }
}

fun formatShortDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

@Composable
fun AccuracyHeroGauge(
    telemetry: LiveTelemetry,
    recordingState: RecordingState,
    rawGpsOnly: Boolean,
    onShowGlossary: (GlossaryTerm) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val grade = telemetry.grade
    val targetColor = if (telemetry.hasFix) gradeColor(grade, palette) else MaterialTheme.colorScheme.outline
    val animatedAccent by animateColorAsState(
        targetValue = targetColor,
        animationSpec = spring(),
        label = "accuracy_accent"
    )

    val rawQuality = telemetry.horizontalAccuracyMeters?.let { acc ->
        (1f - ((acc - 2f) / 48f)).coerceIn(0.08f, 1f)
    } ?: 0f
    val animatedSweep by animateFloatAsState(
        targetValue = rawQuality,
        animationSpec = spring(stiffness = 220f),
        label = "gauge_sweep"
    )

    val pulseTransition = rememberInfiniteTransition(label = "rec_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(750),
            repeatMode = RepeatMode.Reverse
        ),
        label = "rec_alpha"
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, palette.cardBorder),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(palette.heroBackgroundTop, palette.heroBackgroundBottom)
                    )
                )
                .padding(horizontal = 20.dp, vertical = 18.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Status bar row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusBadge(
                        recordingState = recordingState,
                        hasFix = telemetry.hasFix,
                        pulseAlpha = pulseAlpha
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = animatedAccent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, animatedAccent.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = gradeLabel(grade),
                            style = MaterialTheme.typography.labelLarge,
                            color = animatedAccent,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Active location source badge (Raw GPS vs Fused/Wi-Fi) — long-press for explanation
                val (sourceIcon, sourceText, sourceColor) = when {
                    telemetry.hasFix && telemetry.isRawGpsFix -> Triple(
                        Icons.Filled.SatelliteAlt,
                        stringResource(R.string.source_badge_raw_gps),
                        palette.excellent
                    )
                    telemetry.hasFix && !telemetry.isRawGpsFix -> Triple(
                        Icons.Filled.WifiTethering,
                        stringResource(R.string.source_badge_fused),
                        palette.fair
                    )
                    else -> Triple(
                        Icons.Filled.SatelliteAlt,
                        if (rawGpsOnly) stringResource(R.string.source_badge_no_raw_gps) else stringResource(R.string.grade_unknown),
                        MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = RoundedCornerShape(50),
                    color = sourceColor.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, sourceColor.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .glossaryLongPress(GlossaryTerm.RAW_GPS_VS_FUSED, onShowGlossary)
                        .testTag("hero_source_badge")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = sourceIcon,
                            contentDescription = null,
                            tint = sourceColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = sourceText,
                            style = MaterialTheme.typography.labelMedium,
                            color = sourceColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Precision Semicircle Arc Gauge + Hero Numeric Readout (long-press for Horizontal Accuracy explanation)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(162.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .glossaryLongPress(GlossaryTerm.HORIZONTAL_ACCURACY, onShowGlossary),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(width = 250.dp, height = 152.dp)) {
                        val strokePx = 11.dp.toPx()
                        val arcDiameter = size.width - strokePx
                        val topLeft = Offset(strokePx / 2f, strokePx / 2f + 6.dp.toPx())
                        val arcSize = Size(arcDiameter, arcDiameter)

                        drawArc(
                            color = palette.chartGrid,
                            startAngle = 155f,
                            sweepAngle = 230f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )

                        if (animatedSweep > 0.01f) {
                            drawArc(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        animatedAccent.copy(alpha = 0.65f),
                                        animatedAccent
                                    )
                                ),
                                startAngle = 155f,
                                sweepAngle = 230f * animatedSweep,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round)
                            )
                        }
                    }

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(top = 24.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.metric_horizontal_accuracy),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val valueText = telemetry.horizontalAccuracyMeters?.let {
                            if (it < 10f) String.format(Locale.US, "±%.2f", it)
                            else String.format(Locale.US, "±%.1f", it)
                        } ?: "--"
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = valueText,
                                style = TelemetryNumericLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("hero_accuracy_value")
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "m",
                                style = MaterialTheme.typography.titleLarge,
                                color = animatedAccent,
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }
                    }
                }

                // Separate Raw GPS vs Fused reference readout strip
                if (rawGpsOnly && !telemetry.isRawGpsFix && telemetry.fusedAccuracyMeters != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .clip(MaterialTheme.shapes.small)
                            .glossaryLongPress(GlossaryTerm.RAW_GPS_VS_FUSED, onShowGlossary),
                        shape = MaterialTheme.shapes.small,
                        color = palette.fair.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, palette.fair.copy(alpha = 0.35f))
                    ) {
                        Text(
                            text = stringResource(
                                R.string.hero_ref_fused_excluded,
                                formatMeters(telemetry.fusedAccuracyMeters)
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.fair,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                } else if (telemetry.rawGpsAccuracyMeters != null || telemetry.fusedAccuracyMeters != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .clip(MaterialTheme.shapes.small)
                            .glossaryLongPress(GlossaryTerm.RAW_GPS_VS_FUSED, onShowGlossary),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        val rawValueStr = telemetry.rawGpsAccuracyMeters?.let { "±${formatMeters(it)}" }
                            ?: stringResource(R.string.label_no_fix)
                        val fusedValueStr = telemetry.fusedAccuracyMeters?.let { "±${formatMeters(it)}" } ?: "--"
                        Text(
                            text = stringResource(R.string.hero_raw_gps_value, rawValueStr),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (telemetry.rawGpsAccuracyMeters != null) palette.excellent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(R.string.hero_fused_value, fusedValueStr),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Bottom quick telemetry strip inside hero card (each item long-pressable)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    HeroMiniMetric(
                        label = stringResource(R.string.metric_vertical_accuracy),
                        value = telemetry.verticalAccuracyMeters?.let {
                            String.format(Locale.US, "±%.1fm", it)
                        } ?: "--",
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .glossaryLongPress(GlossaryTerm.VERTICAL_ACCURACY, onShowGlossary)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                    HeroMiniMetric(
                        label = stringResource(R.string.metric_satellites),
                        value = "${telemetry.satellitesUsed}/${telemetry.satellitesVisible}",
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .glossaryLongPress(GlossaryTerm.SATELLITES, onShowGlossary)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                    HeroMiniMetric(
                        label = stringResource(R.string.metric_cn0),
                        value = telemetry.avgSnrDbHz?.let {
                            String.format(Locale.US, "%.1f", it)
                        } ?: "--",
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .glossaryLongPress(GlossaryTerm.CN0, onShowGlossary)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                    HeroMiniMetric(
                        label = stringResource(R.string.metric_hdop),
                        value = formatDop(telemetry.hdop),
                        modifier = Modifier
                            .clip(MaterialTheme.shapes.small)
                            .glossaryLongPress(GlossaryTerm.HDOP, onShowGlossary)
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun SignalQualityDopCard(
    telemetry: LiveTelemetry,
    onShowGlossary: (GlossaryTerm) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val cn0Color = cn0QualityColor(telemetry.avgSnrDbHz, palette)
    val hdopColor = dopQualityColor(telemetry.hdop, palette)
    val vdopColor = dopQualityColor(telemetry.vdop, palette)
    val pdopColor = dopQualityColor(telemetry.pdop, palette)

    val cn0Progress = telemetry.avgSnrDbHz?.let { ((it - 10f) / 40f).coerceIn(0.05f, 1f) } ?: 0f
    val animatedCn0Progress by animateFloatAsState(
        targetValue = cn0Progress,
        animationSpec = spring(stiffness = 240f),
        label = "cn0_bar_progress"
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("cn0_dop_card"),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, palette.cardBorder),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.metric_dop_section),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .clip(MaterialTheme.shapes.extraSmall)
                        .glossaryLongPress(GlossaryTerm.DOP, onShowGlossary)
                        .padding(vertical = 2.dp)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = hdopColor.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, hdopColor.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .glossaryLongPress(GlossaryTerm.DOP, onShowGlossary)
                ) {
                    Text(
                        text = "DOP ${dopQualityLabel(telemetry.hdop)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (telemetry.hdop != null) hdopColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }

            // C/N₀ primary readout with signal strength bar (long-press for C/N₀ explanation)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .glossaryLongPress(GlossaryTerm.CN0, onShowGlossary),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Column {
                            Text(
                                text = stringResource(R.string.metric_avg_snr),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatCn0(telemetry.avgSnrDbHz),
                                style = TelemetryNumericMedium,
                                color = if (telemetry.avgSnrDbHz != null) cn0Color else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("top_cn0_value")
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = stringResource(R.string.metric_cn0_max),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatCn0(telemetry.maxCn0DbHz),
                                style = TelemetryNumericSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(palette.chartGrid)
                    ) {
                        if (animatedCn0Progress > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedCn0Progress)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(
                                        Brush.horizontalGradient(
                                            colors = listOf(cn0Color.copy(alpha = 0.65f), cn0Color)
                                        )
                                    )
                            )
                        }
                    }
                }
            }

            // HDOP / VDOP / PDOP triad (each tile long-pressable)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DopMetricTile(
                    label = stringResource(R.string.metric_hdop),
                    subtitle = stringResource(R.string.dop_sub_horizontal),
                    value = formatDop(telemetry.hdop),
                    accentColor = if (telemetry.hdop != null) hdopColor else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .glossaryLongPress(GlossaryTerm.HDOP, onShowGlossary)
                        .testTag("top_hdop_value")
                )
                DopMetricTile(
                    label = stringResource(R.string.metric_vdop),
                    subtitle = stringResource(R.string.dop_sub_vertical),
                    value = formatDop(telemetry.vdop),
                    accentColor = if (telemetry.vdop != null) vdopColor else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .glossaryLongPress(GlossaryTerm.VDOP, onShowGlossary)
                        .testTag("top_vdop_value")
                )
                DopMetricTile(
                    label = stringResource(R.string.metric_pdop),
                    subtitle = stringResource(R.string.dop_sub_3d),
                    value = formatDop(telemetry.pdop),
                    accentColor = if (telemetry.pdop != null) pdopColor else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.medium)
                        .glossaryLongPress(GlossaryTerm.PDOP, onShowGlossary)
                        .testTag("top_pdop_value")
                )
            }

            LongPressHintRow()
        }
    }
}

@Composable
private fun DopMetricTile(
    label: String,
    subtitle: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "$label ($subtitle)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = TelemetryNumericMedium,
                color = accentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun StatusBadge(
    recordingState: RecordingState,
    hasFix: Boolean,
    pulseAlpha: Float
) {
    val palette = LocalTelemetryPalette.current
    val (dotColor, labelText) = when (recordingState.status) {
        RecordingStatus.RECORDING -> palette.recordingPulse.copy(alpha = pulseAlpha) to
            "${stringResource(R.string.status_recording)}  ${formatShortDuration(recordingState.elapsedMs)}"
        RecordingStatus.PAUSED -> palette.fair to
            "${stringResource(R.string.status_paused)}  ${formatShortDuration(recordingState.elapsedMs)}"
        RecordingStatus.IDLE -> if (hasFix) {
            palette.excellent to stringResource(R.string.status_monitoring)
        } else {
            palette.fair.copy(alpha = pulseAlpha) to stringResource(R.string.status_acquiring)
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = labelText,
            style = TelemetryNumericSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun HeroMiniMetric(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = TelemetryNumericSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun StatMetricCard(
    label: String,
    value: String,
    accentColor: Color = MaterialTheme.colorScheme.primary,
    glossaryTerm: GlossaryTerm? = null,
    onShowGlossary: ((GlossaryTerm) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val interactiveModifier = if (glossaryTerm != null && onShowGlossary != null) {
        Modifier
            .clip(MaterialTheme.shapes.medium)
            .glossaryLongPress(glossaryTerm, onShowGlossary)
    } else {
        Modifier
    }
    Surface(
        modifier = modifier.then(interactiveModifier),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, palette.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = value,
                style = TelemetryNumericMedium,
                color = accentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
fun PermissionRequiredCard(
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, palette.cardBorder),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(64.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Text(
                text = stringResource(R.string.permission_title),
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.permission_description),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onRequestPermission,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("grant_location_permission_button")
            ) {
                Text(text = stringResource(R.string.permission_grant_button))
            }
            FilledTonalButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("open_app_settings_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.permission_settings_button))
            }
        }
    }
}

@Composable
fun GpsDisabledBanner(
    onOpenLocationSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Filled.GpsOff,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.gps_disabled_banner),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            FilledTonalButton(
                onClick = onOpenLocationSettings,
                modifier = Modifier.testTag("open_gps_settings_button")
            ) {
                Text(text = stringResource(R.string.gps_open_settings))
            }
        }
    }
}
