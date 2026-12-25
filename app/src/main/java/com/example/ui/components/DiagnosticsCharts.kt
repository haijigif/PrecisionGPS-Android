package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.GpsLogPoint
import com.example.ui.theme.ConstellationBeidou
import com.example.ui.theme.ConstellationGalileo
import com.example.ui.theme.ConstellationGlonass
import com.example.ui.theme.ConstellationGps
import com.example.ui.theme.ConstellationQzss
import com.example.ui.theme.LocalTelemetryPalette
import com.example.ui.theme.MonoFontFamily
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

enum class DiagnosticChartType {
    BAND_AND_CONSTELLATION,
    RAW_FUSED_DIFF,
    RAW_OBSERVATION,
    NMEA_QUALITY,
    FIX_AGE
}

/**
 * Returns sample indices where hardware clock discontinuity count incremented relative to the prior valid sample.
 */
fun detectClockDiscontinuityIndices(points: List<GpsLogPoint>): Set<Int> {
    val result = mutableSetOf<Int>()
    var previous: Int? = null
    points.forEachIndexed { idx, p ->
        val current = p.hwClockDiscontinuityCount
        if (current != null) {
            if (previous != null && current > previous!!) {
                result.add(idx)
            }
            previous = current
        }
    }
    return result
}

@Composable
private fun rememberDiagnosticGestureModifier(
    points: List<GpsLogPoint>,
    safeZoom: Float,
    safePan: Float,
    onZoomPanChange: (Float, Float) -> Unit,
    onSelectIndex: (Int?) -> Unit
): Modifier {
    val latestZoom by rememberUpdatedState(safeZoom)
    val latestPan by rememberUpdatedState(safePan)
    val latestPoints by rememberUpdatedState(points)
    val latestOnZoomPan by rememberUpdatedState(onZoomPanChange)
    val latestOnSelect by rememberUpdatedState(onSelectIndex)

    return Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val firstDown = awaitFirstDown(requireUnconsumed = false)
            if (latestPoints.isEmpty()) return@awaitEachGesture

            val leftPad = 42.dp.toPx()
            val rightPad = 14.dp.toPx()
            val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val touchSlop = viewConfiguration.touchSlop

            var totalDragX = 0f
            var totalDragY = 0f
            var movedBeyondSlop = false
            var usedMultiTouch = false
            var currentZoom = latestZoom
            var currentPan = latestPan

            fun selectPointAtX(xPx: Float) {
                val curPts = latestPoints
                if (curPts.isEmpty()) return
                val screenFrac = ((xPx - leftPad) / plotW).coerceIn(0f, 1f)
                val span = 1f / currentZoom
                val dataFrac = (currentPan + screenFrac * span).coerceIn(0f, 1f)
                val idx = if (curPts.size == 1) 0 else (dataFrac * (curPts.size - 1)).roundToInt()
                latestOnSelect(idx.coerceIn(0, curPts.lastIndex))
            }

            while (true) {
                val event = awaitPointerEvent()
                val pressedCount = event.changes.count { it.pressed }
                if (pressedCount == 0) break

                if (pressedCount >= 2) {
                    usedMultiTouch = true
                    val zoomChange = event.calculateZoom()
                    val panChange = event.calculatePan()
                    val centroid = event.calculateCentroid(useCurrent = true)
                    if (abs(zoomChange - 1f) > 0.002f || abs(panChange.x) > 0.5f) {
                        val oldZoom = currentZoom
                        val newZoom = (oldZoom * zoomChange).coerceIn(1f, 8f)
                        val oldSpan = 1f / oldZoom
                        val newSpan = 1f / newZoom
                        val anchorScreenFrac = ((centroid.x - leftPad) / plotW).coerceIn(0f, 1f)
                        val anchorDataFrac = currentPan + anchorScreenFrac * oldSpan
                        val panDeltaData = -(panChange.x / plotW) * newSpan
                        val newPan = (anchorDataFrac - anchorScreenFrac * newSpan + panDeltaData)
                            .coerceIn(0f, (1f - newSpan).coerceAtLeast(0f))
                        currentZoom = newZoom
                        currentPan = newPan
                        latestOnZoomPan(newZoom, newPan)
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    }
                } else if (!usedMultiTouch) {
                    val change = event.changes.first()
                    val dx = change.position.x - change.previousPosition.x
                    val dy = change.position.y - change.previousPosition.y
                    totalDragX += dx
                    totalDragY += dy
                    if (!movedBeyondSlop && hypot(totalDragX, totalDragY) > touchSlop) {
                        movedBeyondSlop = true
                    }
                    if (movedBeyondSlop && abs(totalDragX) >= abs(totalDragY) * 0.7f) {
                        if (currentZoom > 1.02f) {
                            val span = 1f / currentZoom
                            val newPan = (currentPan - (dx / plotW) * span)
                                .coerceIn(0f, (1f - span).coerceAtLeast(0f))
                            currentPan = newPan
                            latestOnZoomPan(currentZoom, newPan)
                            change.consume()
                        } else {
                            selectPointAtX(change.position.x)
                            change.consume()
                        }
                    }
                }
            }

            if (!movedBeyondSlop && !usedMultiTouch) {
                selectPointAtX(firstDown.position.x)
            }
        }
    }
}

@Composable
fun DiagnosticChartCard(
    title: String,
    glossaryTerm: GlossaryTerm,
    onShowGlossary: (GlossaryTerm) -> Unit,
    onExpandFullscreen: (() -> Unit)?,
    testTagName: String,
    modifier: Modifier = Modifier,
    headerExtra: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val palette = LocalTelemetryPalette.current
    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag(testTagName),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, palette.cardBorder),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .weight(1f)
                        .clip(MaterialTheme.shapes.extraSmall)
                        .glossaryLongPress(glossaryTerm, onShowGlossary)
                        .padding(vertical = 2.dp)
                )
                if (onExpandFullscreen != null) {
                    IconButton(
                        onClick = onExpandFullscreen,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("${testTagName}_fullscreen")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.OpenInFull,
                            contentDescription = stringResource(R.string.graph_fullscreen),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            headerExtra?.invoke()
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LegendRow(
    items: List<Pair<String, Color>>,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEach { (label, color) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(color)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun EmptyMetricNotice(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(92.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = stringResource(R.string.diag_graph_empty_metric),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun BandAndConstellationChart(
    points: List<GpsLogPoint>,
    zoomScale: Float,
    panFraction: Float,
    onZoomPanChange: (Float, Float) -> Unit,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    var showConstellations by remember { mutableStateOf(false) }

    val hasBandData = remember(points) { points.any { it.l1Used != null || it.l5Used != null } }
    val hasConstellationData = remember(points) {
        points.any { it.gpsUsed > 0 || it.qzssUsed > 0 || it.glonassUsed > 0 || it.galileoUsed > 0 || it.beidouUsed > 0 }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = !showConstellations,
                onClick = { showConstellations = false },
                label = { Text(stringResource(R.string.diag_chip_band_mode)) },
                modifier = Modifier.testTag("diag_band_mode_freq")
            )
            FilterChip(
                selected = showConstellations,
                onClick = { showConstellations = true },
                label = { Text(stringResource(R.string.diag_chip_constellation_mode)) },
                modifier = Modifier.testTag("diag_band_mode_constellation")
            )
        }

        if (!showConstellations) {
            LegendRow(
                items = listOf(
                    stringResource(R.string.diag_legend_l1_used) to palette.good,
                    stringResource(R.string.diag_legend_l5_used) to palette.excellent,
                    stringResource(R.string.diag_legend_l5_cn0_dashed) to palette.fair
                )
            )
            if (!hasBandData) {
                EmptyMetricNotice()
            } else {
                val maxY = remember(points) {
                    val m = points.maxOfOrNull { max(it.l1Used ?: 0, it.l5Used ?: 0) } ?: 10
                    max(m + 2, 10).toFloat()
                }
                MultiSeriesLineCanvas(
                    points = points,
                    maxY = maxY,
                    yFormatter = { "${it.roundToInt()}" },
                    zoomScale = zoomScale,
                    panFraction = panFraction,
                    onZoomPanChange = onZoomPanChange,
                    selectedIndex = selectedIndex,
                    onSelectIndex = onSelectIndex,
                    series = listOf(
                        ChartSeries(
                            color = palette.good,
                            fillArea = false,
                            valueOf = { it.l1Used?.toFloat() }
                        ),
                        ChartSeries(
                            color = palette.excellent,
                            fillArea = true,
                            valueOf = { it.l5Used?.toFloat() }
                        ),
                        ChartSeries(
                            color = palette.fair,
                            dashed = true,
                            valueOf = { p -> p.l5AvgCn0DbHz?.let { (it / 55f).coerceIn(0f, 1f) * maxY } }
                        )
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                )
            }
        } else {
            LegendRow(
                items = listOf(
                    "GPS" to ConstellationGps,
                    stringResource(R.string.diag_legend_qzss) to ConstellationQzss,
                    "GLONASS" to ConstellationGlonass,
                    "Galileo" to ConstellationGalileo,
                    "BeiDou" to ConstellationBeidou
                )
            )
            if (!hasConstellationData) {
                EmptyMetricNotice()
            } else {
                val maxY = remember(points) {
                    val m = points.maxOfOrNull {
                        maxOf(it.gpsUsed, it.qzssUsed, it.glonassUsed, it.galileoUsed, it.beidouUsed)
                    } ?: 8
                    max(m + 2, 8).toFloat()
                }
                MultiSeriesLineCanvas(
                    points = points,
                    maxY = maxY,
                    yFormatter = { "${it.roundToInt()}" },
                    zoomScale = zoomScale,
                    panFraction = panFraction,
                    onZoomPanChange = onZoomPanChange,
                    selectedIndex = selectedIndex,
                    onSelectIndex = onSelectIndex,
                    series = listOf(
                        ChartSeries(ConstellationGps, valueOf = { it.gpsUsed.toFloat() }),
                        ChartSeries(ConstellationQzss, strokeWidthDp = 2.4f, valueOf = { it.qzssUsed.toFloat() }),
                        ChartSeries(ConstellationGlonass, valueOf = { it.glonassUsed.toFloat() }),
                        ChartSeries(ConstellationGalileo, valueOf = { it.galileoUsed.toFloat() }),
                        ChartSeries(ConstellationBeidou, valueOf = { it.beidouUsed.toFloat() })
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                )
            }
        }
    }
}

@Composable
fun RawFusedDiffChart(
    points: List<GpsLogPoint>,
    zoomScale: Float,
    panFraction: Float,
    onZoomPanChange: (Float, Float) -> Unit,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val hasDiff = remember(points) { points.any { it.rawFusedDiffMeters != null } }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LegendRow(
            items = listOf(
                stringResource(R.string.diag_legend_raw_fused_diff) to palette.poor,
                stringResource(R.string.diag_legend_horiz_acc_ref) to palette.good,
                stringResource(R.string.diag_legend_warning_15m) to palette.fair
            )
        )
        if (!hasDiff) {
            EmptyMetricNotice()
        } else {
            val maxY = remember(points) {
                val m = points.maxOfOrNull { max(it.rawFusedDiffMeters ?: 0f, it.accuracyMeters) } ?: 20f
                max(m * 1.18f, 18f)
            }
            MultiSeriesLineCanvas(
                points = points,
                maxY = maxY,
                yFormatter = { if (it >= 10f) "${it.roundToInt()}m" else String.format(Locale.US, "%.1fm", it) },
                warningThresholdValue = 15f,
                warningThresholdColor = palette.fair,
                zoomScale = zoomScale,
                panFraction = panFraction,
                onZoomPanChange = onZoomPanChange,
                selectedIndex = selectedIndex,
                onSelectIndex = onSelectIndex,
                series = listOf(
                    ChartSeries(
                        color = palette.good.copy(alpha = 0.7f),
                        dashed = true,
                        strokeWidthDp = 1.6f,
                        valueOf = { it.accuracyMeters }
                    ),
                    ChartSeries(
                        color = palette.poor,
                        fillArea = true,
                        strokeWidthDp = 2.3f,
                        valueOf = { it.rawFusedDiffMeters }
                    )
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
            )
        }
    }
}

@Composable
fun RawObservationAnomalyChart(
    points: List<GpsLogPoint>,
    zoomScale: Float,
    panFraction: Float,
    onZoomPanChange: (Float, Float) -> Unit,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val hasData = remember(points) {
        points.any {
            it.multipathDetectedCount != null ||
                it.adrValidCount != null ||
                it.hwClockDiscontinuityCount != null
        }
    }
    val clockEventIndices = remember(points) { detectClockDiscontinuityIndices(points) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LegendRow(
            items = listOf(
                stringResource(R.string.diag_legend_adr_line) to palette.excellent,
                stringResource(R.string.diag_legend_multipath_bar) to palette.poor,
                stringResource(R.string.diag_legend_clock_disc, clockEventIndices.size) to palette.fair
            )
        )
        if (!hasData) {
            EmptyMetricNotice()
        } else {
            val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
            val primaryColor = MaterialTheme.colorScheme.primary
            val textMeasurer = rememberTextMeasurer()
            val chartCd = stringResource(R.string.cd_diagnostics_chart)

            val safeZoom = zoomScale.coerceIn(1f, 8f)
            val visibleSpan = (1f / safeZoom).coerceIn(0.125f, 1f)
            val safePan = panFraction.coerceIn(0f, (1f - visibleSpan).coerceAtLeast(0f))
            val windowStart = safePan
            val windowEnd = (safePan + visibleSpan).coerceAtMost(1f)

            val maxY = remember(points) {
                val m = points.maxOfOrNull { max(it.adrValidCount ?: 0, it.multipathDetectedCount ?: 0) } ?: 10
                max(m + 2, 8).toFloat()
            }
            val axisStyle = remember(labelColor) {
                TextStyle(fontFamily = MonoFontFamily, fontSize = 10.sp, color = labelColor)
            }
            val gestureMod = rememberDiagnosticGestureModifier(
                points = points,
                safeZoom = safeZoom,
                safePan = safePan,
                onZoomPanChange = onZoomPanChange,
                onSelectIndex = onSelectIndex
            )

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .semantics { contentDescription = chartCd }
                    .then(gestureMod)
            ) {
                val leftPad = 42.dp.toPx()
                val rightPad = 14.dp.toPx()
                val topPad = 14.dp.toPx()
                val bottomPad = 24.dp.toPx()
                val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                fun xForIndex(i: Int): Float {
                    if (points.size <= 1) return leftPad + plotW * 0.5f
                    val dataFrac = i.toFloat() / (points.size - 1).toFloat()
                    return leftPad + plotW * ((dataFrac - windowStart) / visibleSpan)
                }

                fun yForVal(v: Float): Float = topPad + plotH * (1f - (v / maxY).coerceIn(0f, 1f))

                // Grid & Y labels
                for (step in 0..4) {
                    val frac = step / 4f
                    val y = topPad + plotH * frac
                    val v = maxY * (1f - frac)
                    drawLine(palette.chartGrid, Offset(leftPad, y), Offset(leftPad + plotW, y), 1.dp.toPx())
                    val layout = textMeasurer.measure("${v.roundToInt()}", axisStyle)
                    drawText(
                        layout,
                        topLeft = Offset((leftPad - layout.size.width - 6.dp.toPx()).coerceAtLeast(0f), y - layout.size.height / 2f)
                    )
                }

                clipRect(leftPad, topPad - 6.dp.toPx(), leftPad + plotW, topPad + plotH + 4.dp.toPx()) {
                    // Clock discontinuity vertical event markers
                    clockEventIndices.forEach { idx ->
                        val x = xForIndex(idx)
                        if (x in leftPad..(leftPad + plotW)) {
                            drawLine(
                                color = palette.fair.copy(alpha = 0.8f),
                                start = Offset(x, topPad),
                                end = Offset(x, topPad + plotH),
                                strokeWidth = 1.4.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 4f), 0f)
                            )
                            drawCircle(
                                color = palette.fair,
                                radius = 3.5.dp.toPx(),
                                center = Offset(x, topPad + 3.dp.toPx())
                            )
                        }
                    }

                    // Multipath coral vertical bars
                    val barW = (plotW / max(points.size.toFloat() * visibleSpan, 8f)).coerceIn(3.dp.toPx(), 12.dp.toPx())
                    points.forEachIndexed { idx, p ->
                        val mp = p.multipathDetectedCount ?: 0
                        if (mp > 0) {
                            val x = xForIndex(idx)
                            val yTop = yForVal(mp.toFloat())
                            val barH = (topPad + plotH - yTop).coerceAtLeast(2.dp.toPx())
                            drawRoundRect(
                                color = palette.poor.copy(alpha = 0.65f),
                                topLeft = Offset(x - barW / 2f, yTop),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                            )
                        }
                    }

                    // ADR Valid emerald line
                    val adrPath = Path()
                    var started = false
                    points.forEachIndexed { idx, p ->
                        val adr = p.adrValidCount
                        if (adr != null) {
                            val x = xForIndex(idx)
                            val y = yForVal(adr.toFloat())
                            if (!started) {
                                adrPath.moveTo(x, y)
                                started = true
                            } else {
                                adrPath.lineTo(x, y)
                            }
                        }
                    }
                    if (started) {
                        drawPath(
                            path = adrPath,
                            color = palette.excellent,
                            style = Stroke(
                                width = 2.2.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }

                    // Synchronized crosshair
                    drawSyncCrosshair(selectedIndex, points.size, ::xForIndex, leftPad, plotW, topPad, plotH, primaryColor)
                }

                drawSyncXAxis(points, windowStart, windowEnd, leftPad, plotW, topPad + plotH, textMeasurer, axisStyle)
            }
        }
    }
}

@Composable
fun NmeaQualityTimelineChart(
    points: List<GpsLogPoint>,
    zoomScale: Float,
    panFraction: Float,
    onZoomPanChange: (Float, Float) -> Unit,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val hasNmea = remember(points) { points.any { it.nmeaFixMode != null || it.nmeaFixQuality != null } }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LegendRow(
            items = listOf(
                stringResource(R.string.diag_legend_nmea_3d_sbas) to palette.excellent,
                stringResource(R.string.diag_legend_nmea_standalone) to palette.good,
                stringResource(R.string.diag_legend_nmea_2d) to palette.fair,
                stringResource(R.string.diag_legend_nmea_invalid) to palette.poor
            )
        )
        if (!hasNmea) {
            EmptyMetricNotice()
        } else {
            val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
            val primaryColor = MaterialTheme.colorScheme.primary
            val textMeasurer = rememberTextMeasurer()
            val chartCd = stringResource(R.string.cd_diagnostics_chart)

            val safeZoom = zoomScale.coerceIn(1f, 8f)
            val visibleSpan = (1f / safeZoom).coerceIn(0.125f, 1f)
            val safePan = panFraction.coerceIn(0f, (1f - visibleSpan).coerceAtLeast(0f))
            val windowStart = safePan
            val windowEnd = (safePan + visibleSpan).coerceAtMost(1f)

            val axisStyle = remember(labelColor) {
                TextStyle(fontFamily = MonoFontFamily, fontSize = 10.sp, color = labelColor)
            }
            val gestureMod = rememberDiagnosticGestureModifier(
                points = points,
                safeZoom = safeZoom,
                safePan = safePan,
                onZoomPanChange = onZoomPanChange,
                onSelectIndex = onSelectIndex
            )

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .semantics { contentDescription = chartCd }
                    .then(gestureMod)
            ) {
                val leftPad = 50.dp.toPx()
                val rightPad = 14.dp.toPx()
                val topPad = 10.dp.toPx()
                val bottomPad = 24.dp.toPx()
                val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
                val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

                val laneH = (plotH - 12.dp.toPx()) / 2f
                val modeTop = topPad
                val qualityTop = topPad + laneH + 12.dp.toPx()

                fun xForIndex(i: Int): Float {
                    if (points.size <= 1) return leftPad + plotW * 0.5f
                    val dataFrac = i.toFloat() / (points.size - 1).toFloat()
                    return leftPad + plotW * ((dataFrac - windowStart) / visibleSpan)
                }

                // Lane labels
                val modeLabel = textMeasurer.measure("Mode", axisStyle)
                drawText(modeLabel, topLeft = Offset(4.dp.toPx(), modeTop + (laneH - modeLabel.size.height) / 2f))
                val qualLabel = textMeasurer.measure("Quality", axisStyle)
                drawText(qualLabel, topLeft = Offset(4.dp.toPx(), qualityTop + (laneH - qualLabel.size.height) / 2f))

                // Lane backgrounds
                drawRoundRect(
                    color = palette.chartGrid.copy(alpha = 0.4f),
                    topLeft = Offset(leftPad, modeTop),
                    size = Size(plotW, laneH),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
                drawRoundRect(
                    color = palette.chartGrid.copy(alpha = 0.4f),
                    topLeft = Offset(leftPad, qualityTop),
                    size = Size(plotW, laneH),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )

                clipRect(leftPad, topPad, leftPad + plotW, topPad + plotH) {
                    val slotW = if (points.size <= 1) plotW else (plotW / (max(points.size - 1, 1) * visibleSpan)).coerceAtLeast(2.dp.toPx())
                    points.forEachIndexed { idx, p ->
                        val cx = xForIndex(idx)
                        val left = (cx - slotW / 2f).coerceAtLeast(leftPad)
                        val width = (slotW + 1f).coerceAtLeast(2.dp.toPx())

                        val modeColor = when (p.nmeaFixMode) {
                            3 -> palette.excellent
                            2 -> palette.fair
                            1 -> palette.poor
                            else -> null
                        }
                        if (modeColor != null) {
                            drawRect(
                                color = modeColor.copy(alpha = 0.85f),
                                topLeft = Offset(left, modeTop + 2.dp.toPx()),
                                size = Size(width, laneH - 4.dp.toPx())
                            )
                        }

                        val qualColor = when (p.nmeaFixQuality) {
                            2, 4, 5 -> palette.excellent
                            1 -> palette.good
                            0 -> palette.poor
                            null -> null
                            else -> palette.fair
                        }
                        if (qualColor != null) {
                            drawRect(
                                color = qualColor.copy(alpha = 0.85f),
                                topLeft = Offset(left, qualityTop + 2.dp.toPx()),
                                size = Size(width, laneH - 4.dp.toPx())
                            )
                        }
                    }

                    drawSyncCrosshair(selectedIndex, points.size, ::xForIndex, leftPad, plotW, topPad, plotH, primaryColor)
                }

                drawSyncXAxis(points, windowStart, windowEnd, leftPad, plotW, topPad + plotH, textMeasurer, axisStyle)
            }
        }
    }
}

@Composable
fun FixAgeChart(
    points: List<GpsLogPoint>,
    zoomScale: Float,
    panFraction: Float,
    onZoomPanChange: (Float, Float) -> Unit,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val hasAge = remember(points) { points.any { it.rawFixAgeMs != null || it.fusedFixAgeMs != null } }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LegendRow(
            items = listOf(
                stringResource(R.string.diag_legend_raw_age) to palette.good,
                stringResource(R.string.diag_legend_fused_age) to ConstellationQzss,
                stringResource(R.string.diag_legend_stale_3000) to palette.poor
            )
        )
        if (!hasAge) {
            EmptyMetricNotice()
        } else {
            val maxY = remember(points) {
                val m = points.maxOfOrNull { max(it.rawFixAgeMs ?: 0L, it.fusedFixAgeMs ?: 0L) } ?: 3000L
                max(m * 1.18f, 3500f)
            }
            MultiSeriesLineCanvas(
                points = points,
                maxY = maxY,
                yFormatter = { v ->
                    if (v >= 1000f) String.format(Locale.US, "%.1fs", v / 1000f) else "${v.roundToInt()}ms"
                },
                warningThresholdValue = 3000f,
                warningThresholdColor = palette.poor,
                zoomScale = zoomScale,
                panFraction = panFraction,
                onZoomPanChange = onZoomPanChange,
                selectedIndex = selectedIndex,
                onSelectIndex = onSelectIndex,
                series = listOf(
                    ChartSeries(
                        color = palette.good,
                        fillArea = false,
                        strokeWidthDp = 2.1f,
                        valueOf = { it.rawFixAgeMs?.toFloat() }
                    ),
                    ChartSeries(
                        color = ConstellationQzss,
                        fillArea = false,
                        strokeWidthDp = 2.0f,
                        valueOf = { it.fusedFixAgeMs?.toFloat() }
                    )
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
            )
        }
    }
}

private data class ChartSeries(
    val color: Color,
    val fillArea: Boolean = false,
    val dashed: Boolean = false,
    val strokeWidthDp: Float = 2.0f,
    val valueOf: (GpsLogPoint) -> Float?
)

@Composable
private fun MultiSeriesLineCanvas(
    points: List<GpsLogPoint>,
    maxY: Float,
    yFormatter: (Float) -> String,
    zoomScale: Float,
    panFraction: Float,
    onZoomPanChange: (Float, Float) -> Unit,
    selectedIndex: Int?,
    onSelectIndex: (Int?) -> Unit,
    series: List<ChartSeries>,
    modifier: Modifier = Modifier,
    warningThresholdValue: Float? = null,
    warningThresholdColor: Color? = null
) {
    val palette = LocalTelemetryPalette.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val textMeasurer = rememberTextMeasurer()
    val chartCd = stringResource(R.string.cd_diagnostics_chart)

    val safeZoom = zoomScale.coerceIn(1f, 8f)
    val visibleSpan = (1f / safeZoom).coerceIn(0.125f, 1f)
    val safePan = panFraction.coerceIn(0f, (1f - visibleSpan).coerceAtLeast(0f))
    val windowStart = safePan
    val windowEnd = (safePan + visibleSpan).coerceAtMost(1f)

    val axisStyle = remember(labelColor) {
        TextStyle(fontFamily = MonoFontFamily, fontSize = 10.sp, color = labelColor)
    }

    val gestureMod = rememberDiagnosticGestureModifier(
        points = points,
        safeZoom = safeZoom,
        safePan = safePan,
        onZoomPanChange = onZoomPanChange,
        onSelectIndex = onSelectIndex
    )

    Canvas(
        modifier = modifier
            .semantics { contentDescription = chartCd }
            .then(gestureMod)
    ) {
        val leftPad = 42.dp.toPx()
        val rightPad = 14.dp.toPx()
        val topPad = 12.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        fun xForIndex(i: Int): Float {
            if (points.size <= 1) return leftPad + plotW * 0.5f
            val dataFrac = i.toFloat() / (points.size - 1).toFloat()
            return leftPad + plotW * ((dataFrac - windowStart) / visibleSpan)
        }

        fun yForVal(v: Float): Float = topPad + plotH * (1f - (v / maxY).coerceIn(0f, 1f))

        for (step in 0..4) {
            val frac = step / 4f
            val y = topPad + plotH * frac
            val v = maxY * (1f - frac)
            drawLine(palette.chartGrid, Offset(leftPad, y), Offset(leftPad + plotW, y), 1.dp.toPx())
            val layout = textMeasurer.measure(yFormatter(v), axisStyle)
            drawText(
                layout,
                topLeft = Offset((leftPad - layout.size.width - 6.dp.toPx()).coerceAtLeast(0f), y - layout.size.height / 2f)
            )
        }

        clipRect(leftPad, topPad - 6.dp.toPx(), leftPad + plotW, topPad + plotH + 6.dp.toPx()) {
            if (warningThresholdValue != null && warningThresholdColor != null && warningThresholdValue <= maxY) {
                val ty = yForVal(warningThresholdValue)
                drawLine(
                    color = warningThresholdColor.copy(alpha = 0.75f),
                    start = Offset(leftPad, ty),
                    end = Offset(leftPad + plotW, ty),
                    strokeWidth = 1.3.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)
                )
            }

            series.forEach { s ->
                val linePath = Path()
                val fillPath = Path()
                var started = false
                var lastValidX = leftPad
                var validCount = 0
                var singlePoint: Offset? = null

                points.forEachIndexed { idx, p ->
                    val v = s.valueOf(p)
                    if (v != null && v.isFinite()) {
                        val x = xForIndex(idx)
                        val y = yForVal(v)
                        validCount++
                        singlePoint = Offset(x, y)
                        lastValidX = x
                        if (!started) {
                            linePath.moveTo(x, y)
                            if (s.fillArea) {
                                fillPath.moveTo(x, topPad + plotH)
                                fillPath.lineTo(x, y)
                            }
                            started = true
                        } else {
                            linePath.lineTo(x, y)
                            if (s.fillArea) fillPath.lineTo(x, y)
                        }
                    }
                }

                if (validCount >= 2) {
                    if (s.fillArea) {
                        fillPath.lineTo(lastValidX, topPad + plotH)
                        fillPath.close()
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(s.color.copy(alpha = 0.28f), s.color.copy(alpha = 0.0f)),
                                startY = topPad,
                                endY = topPad + plotH
                            )
                        )
                    }
                    drawPath(
                        path = linePath,
                        color = s.color,
                        style = Stroke(
                            width = s.strokeWidthDp.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = if (s.dashed) PathEffect.dashPathEffect(floatArrayOf(9f, 6f), 0f) else null
                        )
                    )
                } else if (validCount == 1 && singlePoint != null) {
                    drawCircle(color = s.color, radius = 4.dp.toPx(), center = singlePoint!!)
                }
            }

            drawSyncCrosshair(selectedIndex, points.size, ::xForIndex, leftPad, plotW, topPad, plotH, primaryColor)
        }

        drawSyncXAxis(points, windowStart, windowEnd, leftPad, plotW, topPad + plotH, textMeasurer, axisStyle)
    }
}

private fun DrawScope.drawSyncCrosshair(
    selectedIndex: Int?,
    pointCount: Int,
    xForIndex: (Int) -> Float,
    leftPad: Float,
    plotW: Float,
    topPad: Float,
    plotH: Float,
    color: Color
) {
    val sel = selectedIndex?.takeIf { it in 0 until pointCount } ?: return
    val sx = xForIndex(sel)
    if (sx in leftPad..(leftPad + plotW)) {
        drawLine(
            color = color.copy(alpha = 0.7f),
            start = Offset(sx, topPad),
            end = Offset(sx, topPad + plotH),
            strokeWidth = 1.3.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
        )
    }
}

private fun DrawScope.drawSyncXAxis(
    points: List<GpsLogPoint>,
    windowStart: Float,
    windowEnd: Float,
    leftPad: Float,
    plotW: Float,
    bottomY: Float,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    axisStyle: TextStyle
) {
    if (points.isEmpty()) return
    val startIdx = (windowStart * (points.size - 1)).roundToInt().coerceIn(0, points.lastIndex)
    val endIdx = (windowEnd * (points.size - 1)).roundToInt().coerceIn(startIdx, points.lastIndex)
    val midIdx = (startIdx + endIdx) / 2
    val ticks = listOf(
        0f to formatShortDuration(points[startIdx].elapsedMs),
        0.5f to formatShortDuration(points[midIdx].elapsedMs),
        1f to formatShortDuration(points[endIdx].elapsedMs)
    )
    ticks.forEach { (frac, label) ->
        val measured = textMeasurer.measure(label, axisStyle)
        val rawX = leftPad + plotW * frac - measured.size.width * frac
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(
                x = rawX.coerceIn(leftPad, leftPad + plotW - measured.size.width),
                y = bottomY + 5.dp.toPx()
            )
        )
    }
}
