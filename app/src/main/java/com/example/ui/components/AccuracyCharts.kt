package com.example.ui.components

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.AccuracyGrade
import com.example.data.local.GpsLogPoint
import com.example.ui.theme.LocalTelemetryPalette
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.TelemetryNumericSmall
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class TimelineOverlay {
    NONE,
    SATELLITES,
    CN0,
    HDOP,
    VERTICAL_ACCURACY,
    L5_SATELLITES,
    RAW_FUSED_DIFF,
    MULTIPATH,
    ADR_VALID,
    FIX_AGE
}

internal fun computeTimelineYAxisMaxMeters(
    visiblePoints: List<GpsLogPoint>,
    targetThresholdMeters: Float,
    overlay: TimelineOverlay,
    safeZoom: Float,
    hasDualSeries: Boolean,
    showRawGpsLine: Boolean,
    showFusedLine: Boolean
): Float {
    val rawMax = visiblePoints.maxOfOrNull { p ->
        val primaryVal = if (hasDualSeries) {
            val rawV = if (showRawGpsLine) p.rawGpsAccuracyMeters else null
            val fusedV = if (showFusedLine) p.fusedAccuracyMeters else null
            when {
                rawV != null && fusedV != null -> max(rawV, fusedV)
                rawV != null -> rawV
                fusedV != null -> fusedV
                !showRawGpsLine && !showFusedLine -> p.accuracyMeters
                else -> 0f
            }
        } else {
            p.accuracyMeters
        }
        val secondary = when (overlay) {
            TimelineOverlay.VERTICAL_ACCURACY -> p.verticalAccuracyMeters ?: 0f
            TimelineOverlay.RAW_FUSED_DIFF -> (p.rawFusedDiffTimeAlignedMeters ?: p.rawFusedDiffMeters) ?: 0f
            else -> 0f
        }
        max(primaryVal, secondary)
    } ?: 20f

    val effectiveMax = if (rawMax <= 0f) max(targetThresholdMeters * 1.25f, 10f) else rawMax
    return if (safeZoom > 1.05f) {
        max(effectiveMax * 1.18f, 4f)
    } else {
        max(max(effectiveMax * 1.18f, targetThresholdMeters * 1.25f), 10f)
    }
}

@Composable
fun AccuracySeriesToggleBar(
    hasDualSeries: Boolean,
    hasRawData: Boolean,
    hasFusedData: Boolean,
    showRawGpsLine: Boolean,
    showFusedLine: Boolean,
    onToggleRaw: () -> Unit,
    onToggleFused: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val rawColor = MaterialTheme.colorScheme.primary
    val fusedColor = palette.fair

    if (!hasDualSeries) {
        Row(
            modifier = modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(14.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(rawColor)
            )
            Text(
                text = stringResource(R.string.graph_series_legacy_single),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = showRawGpsLine,
            onClick = onToggleRaw,
            leadingIcon = {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(
                            if (hasRawData) rawColor else MaterialTheme.colorScheme.outline
                        )
                )
            },
            label = {
                Text(
                    text = if (hasRawData) {
                        stringResource(R.string.graph_series_raw_gps)
                    } else {
                        stringResource(R.string.graph_series_raw_gps_empty)
                    },
                    maxLines = 1
                )
            },
            modifier = Modifier.testTag("toggle_raw_accuracy_series")
        )
        FilterChip(
            selected = showFusedLine,
            onClick = onToggleFused,
            leadingIcon = {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(
                            if (hasFusedData) fusedColor else MaterialTheme.colorScheme.outline
                        )
                )
            },
            label = {
                Text(
                    text = if (hasFusedData) {
                        stringResource(R.string.graph_series_fused)
                    } else {
                        stringResource(R.string.graph_series_fused_empty)
                    },
                    maxLines = 1
                )
            },
            modifier = Modifier.testTag("toggle_fused_accuracy_series")
        )
    }
}

@Composable
fun CompactDualAccuracyLegend(
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val rawColor = MaterialTheme.colorScheme.primary
    val fusedColor = palette.fair
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(rawColor)
            )
            Text(
                text = stringResource(R.string.graph_series_raw_gps),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(fusedColor)
            )
            Text(
                text = stringResource(R.string.graph_series_fused),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun AccuracyTimelineChart(
    points: List<GpsLogPoint>,
    targetThresholdMeters: Float,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    overlay: TimelineOverlay = TimelineOverlay.NONE,
    showRawGpsLine: Boolean = true,
    showFusedLine: Boolean = true,
    zoomScale: Float = 1f,
    panFraction: Float = 0f,
    onZoomPanChange: (Float, Float) -> Unit = { _, _ -> },
    selectedIndex: Int? = null,
    onSelectIndex: (Int?) -> Unit = {}
) {
    val palette = LocalTelemetryPalette.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val fusedColor = palette.fair
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceColor = MaterialTheme.colorScheme.surface
    val textMeasurer = rememberTextMeasurer()
    val chartCd = stringResource(R.string.cd_accuracy_chart)

    val safeZoom = zoomScale.coerceIn(1f, 8f)
    val visibleSpan = (1f / safeZoom).coerceIn(0.125f, 1f)
    val maxPan = (1f - visibleSpan).coerceAtLeast(0f)
    val safePan = panFraction.coerceIn(0f, maxPan)
    val windowStart = safePan
    val windowEnd = (safePan + visibleSpan).coerceAtMost(1f)

    val latestZoom by rememberUpdatedState(safeZoom)
    val latestPan by rememberUpdatedState(safePan)
    val latestPoints by rememberUpdatedState(points)
    val latestOnZoomPan by rememberUpdatedState(onZoomPanChange)
    val latestOnSelect by rememberUpdatedState(onSelectIndex)

    val axisStyle = remember(labelColor) {
        TextStyle(
            fontFamily = MonoFontFamily,
            fontSize = 10.sp,
            color = labelColor
        )
    }

    val hasDualSeries = remember(points) {
        points.any { it.rawGpsAccuracyMeters != null || it.fusedAccuracyMeters != null }
    }

    // Auto-scale Y-axis cleanly to visible zoomed window so small accuracy shifts pop out when zoomed in
    val visiblePoints = remember(points, windowStart, windowEnd) {
        if (points.size <= 2) {
            points
        } else {
            val sIdx = (windowStart * (points.size - 1)).toInt().coerceIn(0, points.lastIndex)
            val eIdx = (windowEnd * (points.size - 1)).roundToInt().coerceIn(sIdx, points.lastIndex)
            points.subList(sIdx, (eIdx + 1).coerceAtMost(points.size))
        }
    }

    val maxAcc = remember(
        visiblePoints,
        targetThresholdMeters,
        overlay,
        safeZoom,
        hasDualSeries,
        showRawGpsLine,
        showFusedLine
    ) {
        computeTimelineYAxisMaxMeters(
            visiblePoints = visiblePoints,
            targetThresholdMeters = targetThresholdMeters,
            overlay = overlay,
            safeZoom = safeZoom,
            hasDualSeries = hasDualSeries,
            showRawGpsLine = showRawGpsLine,
            showFusedLine = showFusedLine
        )
    }

    val maxSat = remember(points) {
        max(points.maxOfOrNull { it.satellitesUsed } ?: 12, 12).toFloat()
    }

    val maxHdop = remember(visiblePoints) {
        val raw = visiblePoints.mapNotNull { it.hdop }.maxOrNull() ?: 5f
        max(raw * 1.2f, 4f)
    }

    val maxL5 = remember(points) {
        max(points.mapNotNull { it.l5Used }.maxOrNull() ?: 6, 6).toFloat()
    }

    val maxMultipath = remember(visiblePoints) {
        max(visiblePoints.mapNotNull { it.multipathDetectedCount }.maxOrNull() ?: 4, 4).toFloat()
    }

    val maxAdr = remember(points) {
        max(points.mapNotNull { it.adrValidCount }.maxOrNull() ?: 10, 10).toFloat()
    }

    val maxFixAgeMs = remember(visiblePoints) {
        val raw = visiblePoints.mapNotNull { it.rawFixAgeMs ?: it.fusedFixAgeMs }.maxOrNull() ?: 2000L
        max(raw * 1.2f, 2000f)
    }

    val overlayScaleLabel = when (overlay) {
        TimelineOverlay.NONE -> null
        TimelineOverlay.SATELLITES -> stringResource(R.string.chart_overlay_scale_satellites, maxSat.roundToInt())
        TimelineOverlay.CN0 -> stringResource(R.string.chart_overlay_scale_cn0)
        TimelineOverlay.HDOP -> stringResource(R.string.chart_overlay_scale_hdop, maxHdop)
        TimelineOverlay.VERTICAL_ACCURACY -> stringResource(R.string.chart_overlay_scale_vertical)
        TimelineOverlay.L5_SATELLITES -> stringResource(R.string.chart_overlay_scale_l5, maxL5.roundToInt())
        TimelineOverlay.RAW_FUSED_DIFF -> stringResource(R.string.chart_overlay_scale_diff)
        TimelineOverlay.MULTIPATH -> stringResource(R.string.chart_overlay_scale_multipath, maxMultipath.roundToInt())
        TimelineOverlay.ADR_VALID -> stringResource(R.string.chart_overlay_scale_adr, maxAdr.roundToInt())
        TimelineOverlay.FIX_AGE -> stringResource(R.string.chart_overlay_scale_fix_age, maxFixAgeMs.roundToInt())
    }

    // Unified pinch-to-zoom, horizontal pan (when zoomed), scrub (when 1x), and tap-to-inspect gesture handler
    val pointerModifier = if (interactive) {
        Modifier.pointerInput(Unit) {
            awaitEachGesture {
                val firstDown = awaitFirstDown(requireUnconsumed = false)
                val pts = latestPoints
                if (pts.isEmpty()) return@awaitEachGesture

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
                                // Pan zoomed viewport horizontally
                                val span = 1f / currentZoom
                                val newPan = (currentPan - (dx / plotW) * span)
                                    .coerceIn(0f, (1f - span).coerceAtLeast(0f))
                                currentPan = newPan
                                latestOnZoomPan(currentZoom, newPan)
                                change.consume()
                            } else {
                                // Scrub sample points at 1x zoom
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
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .semantics { contentDescription = chartCd }
            .testTag("accuracy_timeline_chart")
            .then(pointerModifier)
    ) {
        val leftPad = 42.dp.toPx()
        val rightPad = 14.dp.toPx()
        val topPad = 12.dp.toPx()
        val bottomPad = if (safeZoom > 1.02f) 32.dp.toPx() else 24.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        fun yForMeters(meters: Float): Float {
            val normalized = (meters / maxAcc).coerceIn(0f, 1f)
            return topPad + plotH * (1f - normalized)
        }

        fun xForIndex(i: Int): Float {
            if (points.size <= 1) return leftPad + plotW * 0.5f
            val dataFrac = i.toFloat() / (points.size - 1).toFloat()
            val screenFrac = (dataFrac - windowStart) / visibleSpan
            return leftPad + plotW * screenFrac
        }

        // Horizontal grid lines + Y-axis labels
        val gridSteps = 4
        for (step in 0..gridSteps) {
            val frac = step.toFloat() / gridSteps
            val value = maxAcc * (1f - frac)
            val y = topPad + plotH * frac
            drawLine(
                color = palette.chartGrid,
                start = Offset(leftPad, y),
                end = Offset(leftPad + plotW, y),
                strokeWidth = 1.dp.toPx()
            )
            val label = if (value >= 10f) "${value.roundToInt()}m" else String.format(Locale.US, "%.1fm", value)
            val measured = textMeasurer.measure(label, axisStyle)
            drawText(
                textLayoutResult = measured,
                topLeft = Offset(
                    x = (leftPad - measured.size.width - 6.dp.toPx()).coerceAtLeast(0f),
                    y = y - measured.size.height / 2f
                )
            )
        }

        // Clipped plot region so zoomed curves never overflow past axis borders
        clipRect(
            left = leftPad,
            top = topPad - 6.dp.toPx(),
            right = leftPad + plotW,
            bottom = topPad + plotH + 6.dp.toPx()
        ) {
            // Target accuracy threshold dashed line (only if within current Y range)
            if (targetThresholdMeters <= maxAcc) {
                val thresholdY = yForMeters(targetThresholdMeters)
                drawLine(
                    color = palette.excellent.copy(alpha = 0.75f),
                    start = Offset(leftPad, thresholdY),
                    end = Offset(leftPad + plotW, thresholdY),
                    strokeWidth = 1.4.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
                )
            }

            if (points.isNotEmpty()) {
                // Optional overlay lines
                if (overlay == TimelineOverlay.SATELLITES && points.size >= 2) {
                    val satPath = Path()
                    points.forEachIndexed { idx, p ->
                        val x = xForIndex(idx)
                        val y = topPad + plotH * (1f - (p.satellitesUsed / maxSat).coerceIn(0f, 1f))
                        if (idx == 0) satPath.moveTo(x, y) else satPath.lineTo(x, y)
                    }
                    drawPath(
                        path = satPath,
                        color = palette.satelliteOverlay.copy(alpha = 0.85f),
                        style = Stroke(
                            width = 1.8.dp.toPx(),
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                        )
                    )
                } else if (overlay == TimelineOverlay.CN0 && points.size >= 2) {
                    val cn0Path = Path()
                    var started = false
                    points.forEachIndexed { idx, p ->
                        val cn0 = p.avgSnrDbHz
                        if (cn0 != null && cn0 > 0f) {
                            val x = xForIndex(idx)
                            val y = topPad + plotH * (1f - (cn0 / 55f).coerceIn(0f, 1f))
                            if (!started) {
                                cn0Path.moveTo(x, y)
                                started = true
                            } else {
                                cn0Path.lineTo(x, y)
                            }
                        }
                    }
                    if (started) {
                        drawPath(
                            path = cn0Path,
                            color = palette.excellent.copy(alpha = 0.9f),
                            style = Stroke(
                                width = 1.8.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 5f), 0f)
                            )
                        )
                    }
                } else if (overlay == TimelineOverlay.HDOP && points.size >= 2) {
                    val hdopPath = Path()
                    var started = false
                    points.forEachIndexed { idx, p ->
                        val hdop = p.hdop
                        if (hdop != null && hdop > 0f) {
                            val x = xForIndex(idx)
                            val y = topPad + plotH * (1f - (hdop / maxHdop).coerceIn(0f, 1f))
                            if (!started) {
                                hdopPath.moveTo(x, y)
                                started = true
                            } else {
                                hdopPath.lineTo(x, y)
                            }
                        }
                    }
                    if (started) {
                        drawPath(
                            path = hdopPath,
                            color = palette.poor.copy(alpha = 0.9f),
                            style = Stroke(
                                width = 1.8.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                            )
                        )
                    }
                } else if (overlay == TimelineOverlay.VERTICAL_ACCURACY && points.size >= 2) {
                    val vPath = Path()
                    var started = false
                    points.forEachIndexed { idx, p ->
                        val vAcc = p.verticalAccuracyMeters
                        if (vAcc != null && vAcc > 0f) {
                            val x = xForIndex(idx)
                            val y = yForMeters(vAcc)
                            if (!started) {
                                vPath.moveTo(x, y)
                                started = true
                            } else {
                                vPath.lineTo(x, y)
                            }
                        }
                    }
                    if (started) {
                        drawPath(
                            path = vPath,
                            color = palette.fair.copy(alpha = 0.85f),
                            style = Stroke(
                                width = 1.8.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                            )
                        )
                    }
                } else if (overlay == TimelineOverlay.L5_SATELLITES && points.size >= 2) {
                    val l5Path = Path()
                    var started = false
                    points.forEachIndexed { idx, p ->
                        val l5 = p.l5Used
                        if (l5 != null) {
                            val x = xForIndex(idx)
                            val y = topPad + plotH * (1f - (l5 / maxL5).coerceIn(0f, 1f))
                            if (!started) {
                                l5Path.moveTo(x, y)
                                started = true
                            } else {
                                l5Path.lineTo(x, y)
                            }
                        }
                    }
                    if (started) {
                        drawPath(
                            path = l5Path,
                            color = palette.excellent.copy(alpha = 0.9f),
                            style = Stroke(
                                width = 1.8.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 5f), 0f)
                            )
                        )
                    }
                } else if (overlay == TimelineOverlay.RAW_FUSED_DIFF && points.size >= 2) {
                    val diffPath = Path()
                    var started = false
                    points.forEachIndexed { idx, p ->
                        val diff = p.rawFusedDiffTimeAlignedMeters ?: p.rawFusedDiffMeters
                        if (diff != null && diff >= 0f) {
                            val x = xForIndex(idx)
                            val y = yForMeters(diff)
                            if (!started) {
                                diffPath.moveTo(x, y)
                                started = true
                            } else {
                                diffPath.lineTo(x, y)
                            }
                        }
                    }
                    if (started) {
                        drawPath(
                            path = diffPath,
                            color = palette.poor.copy(alpha = 0.92f),
                            style = Stroke(
                                width = 2.0.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 5f), 0f)
                            )
                        )
                    }
                } else if (overlay == TimelineOverlay.MULTIPATH && points.size >= 2) {
                    val mpPath = Path()
                    var started = false
                    points.forEachIndexed { idx, p ->
                        val mp = p.multipathDetectedCount
                        if (mp != null) {
                            val x = xForIndex(idx)
                            val y = topPad + plotH * (1f - (mp / maxMultipath).coerceIn(0f, 1f))
                            if (!started) {
                                mpPath.moveTo(x, y)
                                started = true
                            } else {
                                mpPath.lineTo(x, y)
                            }
                        }
                    }
                    if (started) {
                        drawPath(
                            path = mpPath,
                            color = palette.poor.copy(alpha = 0.9f),
                            style = Stroke(
                                width = 1.9.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 5f), 0f)
                            )
                        )
                    }
                } else if (overlay == TimelineOverlay.ADR_VALID && points.size >= 2) {
                    val adrPath = Path()
                    var started = false
                    points.forEachIndexed { idx, p ->
                        val adr = p.adrValidCount
                        if (adr != null) {
                            val x = xForIndex(idx)
                            val y = topPad + plotH * (1f - (adr / maxAdr).coerceIn(0f, 1f))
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
                            color = palette.excellent.copy(alpha = 0.88f),
                            style = Stroke(
                                width = 1.8.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 5f), 0f)
                            )
                        )
                    }
                } else if (overlay == TimelineOverlay.FIX_AGE && points.size >= 2) {
                    val agePath = Path()
                    var started = false
                    points.forEachIndexed { idx, p ->
                        val age = p.rawFixAgeMs ?: p.fusedFixAgeMs
                        if (age != null && age >= 0L) {
                            val x = xForIndex(idx)
                            val y = topPad + plotH * (1f - (age / maxFixAgeMs).coerceIn(0f, 1f))
                            if (!started) {
                                agePath.moveTo(x, y)
                                started = true
                            } else {
                                agePath.lineTo(x, y)
                            }
                        }
                    }
                    if (started) {
                        drawPath(
                            path = agePath,
                            color = palette.fair.copy(alpha = 0.9f),
                            style = Stroke(
                                width = 1.8.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                            )
                        )
                    }
                }

                fun drawGapAwareAccuracySeries(
                    strokeColor: Color,
                    strokeWidthPx: Float,
                    fillBrush: Brush?,
                    valueSelector: (GpsLogPoint) -> Float?
                ) {
                    var idx = 0
                    while (idx < points.size) {
                        if (valueSelector(points[idx]) == null) {
                            idx++
                            continue
                        }
                        val segStart = idx
                        while (idx < points.size && valueSelector(points[idx]) != null) {
                            idx++
                        }
                        val segEnd = idx - 1
                        if (segEnd > segStart) {
                            val segLine = Path()
                            val segFill = if (fillBrush != null) Path() else null
                            for (k in segStart..segEnd) {
                                val v = valueSelector(points[k]) ?: continue
                                val x = xForIndex(k)
                                val y = yForMeters(v)
                                if (k == segStart) {
                                    segLine.moveTo(x, y)
                                    segFill?.moveTo(x, topPad + plotH)
                                    segFill?.lineTo(x, y)
                                } else {
                                    segLine.lineTo(x, y)
                                    segFill?.lineTo(x, y)
                                }
                            }
                            if (segFill != null && fillBrush != null) {
                                segFill.lineTo(xForIndex(segEnd), topPad + plotH)
                                segFill.close()
                                drawPath(path = segFill, brush = fillBrush)
                            }
                            drawPath(
                                path = segLine,
                                color = strokeColor,
                                style = Stroke(
                                    width = strokeWidthPx,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round
                                )
                            )
                        } else {
                            val v = valueSelector(points[segStart])
                            if (v != null) {
                                drawCircle(
                                    color = strokeColor,
                                    radius = 4.2.dp.toPx(),
                                    center = Offset(xForIndex(segStart), yForMeters(v))
                                )
                            }
                        }
                    }

                    if (visiblePoints.size in 2..45) {
                        points.forEachIndexed { i, p ->
                            val v = valueSelector(p) ?: return@forEachIndexed
                            val cx = xForIndex(i)
                            if (cx in (leftPad - 8f)..(leftPad + plotW + 8f)) {
                                drawCircle(
                                    color = strokeColor,
                                    radius = 2.6.dp.toPx(),
                                    center = Offset(cx, yForMeters(v))
                                )
                            }
                        }
                    }
                }

                if (hasDualSeries) {
                    // Draw Fused (corrected) accuracy curve first, then Raw GPS accuracy on top
                    if (showFusedLine) {
                        val fusedFill = if (!showRawGpsLine) {
                            Brush.verticalGradient(
                                colors = listOf(fusedColor.copy(alpha = 0.24f), fusedColor.copy(alpha = 0f)),
                                startY = topPad,
                                endY = topPad + plotH
                            )
                        } else {
                            null
                        }
                        drawGapAwareAccuracySeries(
                            strokeColor = fusedColor,
                            strokeWidthPx = 2.2.dp.toPx(),
                            fillBrush = fusedFill,
                            valueSelector = { it.fusedAccuracyMeters }
                        )
                    }
                    if (showRawGpsLine) {
                        val rawFill = Brush.verticalGradient(
                            colors = listOf(palette.chartFillStart, palette.chartFillEnd),
                            startY = topPad,
                            endY = topPad + plotH
                        )
                        drawGapAwareAccuracySeries(
                            strokeColor = primaryColor,
                            strokeWidthPx = 2.4.dp.toPx(),
                            fillBrush = rawFill,
                            valueSelector = { it.rawGpsAccuracyMeters }
                        )
                    }
                } else {
                    // Legacy single-series fallback (for sessions recorded before v1.2)
                    val linePath = Path()
                    val fillPath = Path()
                    points.forEachIndexed { idx, p ->
                        val x = xForIndex(idx)
                        val y = yForMeters(p.accuracyMeters)
                        if (idx == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, topPad + plotH)
                            fillPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }

                    if (points.size >= 2) {
                        fillPath.lineTo(xForIndex(points.lastIndex), topPad + plotH)
                        fillPath.close()
                        drawPath(
                            path = fillPath,
                            brush = Brush.verticalGradient(
                                colors = listOf(palette.chartFillStart, palette.chartFillEnd),
                                startY = topPad,
                                endY = topPad + plotH
                            )
                        )
                        drawPath(
                            path = linePath,
                            color = primaryColor,
                            style = Stroke(
                                width = 2.4.dp.toPx(),
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    } else {
                        val p = points.first()
                        drawCircle(color = primaryColor, radius = 5.dp.toPx(), center = Offset(xForIndex(0), yForMeters(p.accuracyMeters)))
                    }

                    if (visiblePoints.size in 2..45) {
                        points.forEachIndexed { idx, p ->
                            val cx = xForIndex(idx)
                            if (cx in (leftPad - 8f)..(leftPad + plotW + 8f)) {
                                val gradeColor = gradeColor(AccuracyGrade.fromMeters(p.accuracyMeters), palette)
                                drawCircle(
                                    color = gradeColor,
                                    radius = 3.dp.toPx(),
                                    center = Offset(cx, yForMeters(p.accuracyMeters))
                                )
                            }
                        }
                    }
                }

                // Selected crosshair scrubber (highlights both Raw GPS & Fused markers when enabled)
                val sel = selectedIndex?.takeIf { it in points.indices }
                if (sel != null) {
                    val pt = points[sel]
                    val sx = xForIndex(sel)
                    if (sx in leftPad..(leftPad + plotW)) {
                        drawLine(
                            color = primaryColor.copy(alpha = 0.6f),
                            start = Offset(sx, topPad),
                            end = Offset(sx, topPad + plotH),
                            strokeWidth = 1.2.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                        )
                        if (hasDualSeries) {
                            if (showFusedLine && pt.fusedAccuracyMeters != null) {
                                val fy = yForMeters(pt.fusedAccuracyMeters)
                                drawCircle(color = fusedColor.copy(alpha = 0.25f), radius = 10.dp.toPx(), center = Offset(sx, fy))
                                drawCircle(color = surfaceColor, radius = 5.5.dp.toPx(), center = Offset(sx, fy))
                                drawCircle(color = fusedColor, radius = 3.8.dp.toPx(), center = Offset(sx, fy))
                            }
                            if (showRawGpsLine && pt.rawGpsAccuracyMeters != null) {
                                val ry = yForMeters(pt.rawGpsAccuracyMeters)
                                drawCircle(color = primaryColor.copy(alpha = 0.25f), radius = 10.dp.toPx(), center = Offset(sx, ry))
                                drawCircle(color = surfaceColor, radius = 5.5.dp.toPx(), center = Offset(sx, ry))
                                drawCircle(color = primaryColor, radius = 3.8.dp.toPx(), center = Offset(sx, ry))
                            }
                        } else {
                            val sy = yForMeters(pt.accuracyMeters)
                            val gradeCol = gradeColor(AccuracyGrade.fromMeters(pt.accuracyMeters), palette)
                            drawCircle(color = gradeCol.copy(alpha = 0.25f), radius = 11.dp.toPx(), center = Offset(sx, sy))
                            drawCircle(color = surfaceColor, radius = 6.dp.toPx(), center = Offset(sx, sy))
                            drawCircle(color = gradeCol, radius = 4.2.dp.toPx(), center = Offset(sx, sy))
                        }
                    }
                }
            }
        }

        if (points.isEmpty()) return@Canvas

        // Compact top-right scale badge for active overlay
        if (overlayScaleLabel != null) {
            val measuredOverlay = textMeasurer.measure(overlayScaleLabel, axisStyle)
            drawText(
                textLayoutResult = measuredOverlay,
                topLeft = Offset(
                    x = (leftPad + plotW - measuredOverlay.size.width - 4.dp.toPx()).coerceAtLeast(leftPad),
                    y = 1.dp.toPx()
                )
            )
        }

        // X-axis time ticks computed for the currently visible zoomed window
        val startIdx = (windowStart * (points.size - 1)).roundToInt().coerceIn(0, points.lastIndex)
        val endIdx = (windowEnd * (points.size - 1)).roundToInt().coerceIn(startIdx, points.lastIndex)
        val midIdx = (startIdx + endIdx) / 2
        val xTicks = listOf(
            0f to formatShortDuration(points[startIdx].elapsedMs),
            0.5f to formatShortDuration(points[midIdx].elapsedMs),
            1f to formatShortDuration(points[endIdx].elapsedMs)
        )
        xTicks.forEach { (frac, label) ->
            val measured = textMeasurer.measure(label, axisStyle)
            val rawX = leftPad + plotW * frac - measured.size.width * frac
            drawText(
                textLayoutResult = measured,
                topLeft = Offset(
                    x = rawX.coerceIn(leftPad, leftPad + plotW - measured.size.width),
                    y = topPad + plotH + 5.dp.toPx()
                )
            )
        }

        // Zoom viewport indicator scrollbar when zoomed in
        if (safeZoom > 1.02f) {
            val barY = size.height - 5.dp.toPx()
            val barH = 3.5.dp.toPx()
            drawRoundRect(
                color = palette.chartGrid,
                topLeft = Offset(leftPad, barY),
                size = Size(plotW, barH),
                cornerRadius = CornerRadius(barH / 2f, barH / 2f)
            )
            drawRoundRect(
                color = primaryColor.copy(alpha = 0.85f),
                topLeft = Offset(leftPad + plotW * windowStart, barY),
                size = Size((plotW * visibleSpan).coerceAtLeast(16.dp.toPx()), barH),
                cornerRadius = CornerRadius(barH / 2f, barH / 2f)
            )
        }
    }
}

private data class AccuracyBucket(
    val label: String,
    val count: Int,
    val fraction: Float,
    val grade: AccuracyGrade
)

@Composable
fun AccuracyDistributionChart(
    points: List<GpsLogPoint>,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val textColor = MaterialTheme.colorScheme.onSurface
    val textMeasurer = rememberTextMeasurer()
    val chartCd = stringResource(R.string.cd_distribution_chart)

    val buckets = remember(points) {
        val total = points.size.coerceAtLeast(1)
        val c1 = points.count { it.accuracyMeters < 3f }
        val c2 = points.count { it.accuracyMeters in 3f..<5f }
        val c3 = points.count { it.accuracyMeters in 5f..<10f }
        val c4 = points.count { it.accuracyMeters in 10f..<20f }
        val c5 = points.count { it.accuracyMeters in 20f..<50f }
        val c6 = points.count { it.accuracyMeters >= 50f }
        listOf(
            AccuracyBucket("<3m", c1, c1.toFloat() / total, AccuracyGrade.EXCELLENT),
            AccuracyBucket("3-5m", c2, c2.toFloat() / total, AccuracyGrade.EXCELLENT),
            AccuracyBucket("5-10m", c3, c3.toFloat() / total, AccuracyGrade.GOOD),
            AccuracyBucket("10-20m", c4, c4.toFloat() / total, AccuracyGrade.FAIR),
            AccuracyBucket("20-50m", c5, c5.toFloat() / total, AccuracyGrade.FAIR),
            AccuracyBucket("50m+", c6, c6.toFloat() / total, AccuracyGrade.POOR)
        )
    }

    val maxFraction = remember(buckets) {
        max(buckets.maxOfOrNull { it.fraction } ?: 0.5f, 0.25f)
    }

    val axisStyle = remember(labelColor) {
        TextStyle(fontFamily = MonoFontFamily, fontSize = 10.sp, color = labelColor)
    }
    val valueStyle = remember(textColor) {
        TextStyle(fontFamily = MonoFontFamily, fontSize = 10.sp, color = textColor)
    }

    Canvas(
        modifier = modifier
            .semantics { contentDescription = chartCd }
            .testTag("accuracy_distribution_chart")
    ) {
        val leftPad = 14.dp.toPx()
        val rightPad = 14.dp.toPx()
        val topPad = 24.dp.toPx()
        val bottomPad = 26.dp.toPx()
        val plotW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val plotH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        drawLine(
            color = palette.chartGrid,
            start = Offset(leftPad, topPad + plotH),
            end = Offset(leftPad + plotW, topPad + plotH),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = palette.chartGrid.copy(alpha = 0.6f),
            start = Offset(leftPad, topPad + plotH * 0.5f),
            end = Offset(leftPad + plotW, topPad + plotH * 0.5f),
            strokeWidth = 1.dp.toPx()
        )

        val slotW = plotW / buckets.size
        val barW = slotW * 0.58f

        buckets.forEachIndexed { idx, bucket ->
            val centerX = leftPad + slotW * idx + slotW / 2f
            val barH = if (points.isEmpty()) 0f else (bucket.fraction / maxFraction) * plotH
            val barColor = gradeColor(bucket.grade, palette)

            if (barH > 0f) {
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(barColor, barColor.copy(alpha = 0.45f)),
                        startY = topPad + plotH - barH,
                        endY = topPad + plotH
                    ),
                    topLeft = Offset(centerX - barW / 2f, topPad + plotH - barH),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                )
            }

            val pctText = "${(bucket.fraction * 100f).roundToInt()}%"
            val pctLayout = textMeasurer.measure(pctText, valueStyle)
            drawText(
                textLayoutResult = pctLayout,
                topLeft = Offset(
                    x = centerX - pctLayout.size.width / 2f,
                    y = (topPad + plotH - barH - pctLayout.size.height - 4.dp.toPx()).coerceAtLeast(2f)
                )
            )

            val labelLayout = textMeasurer.measure(bucket.label, axisStyle)
            drawText(
                textLayoutResult = labelLayout,
                topLeft = Offset(
                    x = centerX - labelLayout.size.width / 2f,
                    y = topPad + plotH + 6.dp.toPx()
                )
            )
        }
    }
}

@Composable
fun DriftScatterPlot(
    points: List<GpsLogPoint>,
    zoomScale: Float = 1f,
    onZoomChange: (Float) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val primaryColor = MaterialTheme.colorScheme.primary
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val textMeasurer = rememberTextMeasurer()
    val chartCd = stringResource(R.string.cd_drift_chart)

    val safeZoom = zoomScale.coerceIn(1f, 8f)
    val latestZoom by rememberUpdatedState(safeZoom)
    val latestOnZoom by rememberUpdatedState(onZoomChange)

    val driftData = remember(points) {
        if (points.isEmpty()) {
            Triple(emptyList<Pair<Float, Float>>(), 0f, 0f)
        } else {
            val meanLat = points.map { it.latitude }.average()
            val meanLon = points.map { it.longitude }.average()
            val metersPerDegLat = 111_320.0
            val metersPerDegLon = 111_320.0 * cos(Math.toRadians(meanLat)).coerceAtLeast(0.01)

            val offsets = points.map { p ->
                val dx = ((p.longitude - meanLon) * metersPerDegLon).toFloat()
                val dy = ((p.latitude - meanLat) * metersPerDegLat).toFloat()
                dx to dy
            }
            val distances = offsets.map { (dx, dy) -> hypot(dx, dy) }.sorted()
            val cep50 = distances[(distances.size * 0.50).toInt().coerceIn(0, distances.lastIndex)]
            val r95 = distances[(distances.size * 0.95).toInt().coerceIn(0, distances.lastIndex)]
            Triple(offsets, cep50, r95)
        }
    }

    val (offsets, driftCep50, driftR95) = driftData
    val baseMaxRadiusMeters = remember(offsets) {
        val rawMax = offsets.maxOfOrNull { (dx, dy) -> hypot(dx, dy) } ?: 5f
        max(rawMax * 1.25f, 3f)
    }
    val displayedRadiusMeters = (baseMaxRadiusMeters / safeZoom).coerceAtLeast(0.3f)

    val axisStyle = remember(labelColor) {
        TextStyle(fontFamily = MonoFontFamily, fontSize = 10.sp, color = labelColor)
    }

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = chartCd }
                    .testTag("drift_scatter_chart")
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var curZoom = latestZoom
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount == 0) break
                                if (pressedCount >= 2) {
                                    val zoomChange = event.calculateZoom()
                                    if (abs(zoomChange - 1f) > 0.002f) {
                                        curZoom = (curZoom * zoomChange).coerceIn(1f, 8f)
                                        latestOnZoom(curZoom)
                                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                                    }
                                }
                            }
                        }
                    }
            ) {
                val radius = min(size.width, size.height) * 0.41f
                val center = Offset(size.width / 2f, size.height / 2f)

                listOf(1f, 0.66f, 0.33f).forEach { ringFrac ->
                    drawCircle(
                        color = palette.chartGrid,
                        radius = radius * ringFrac,
                        center = center,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }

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

                drawAxisText(textMeasurer, "N", axisStyle, Offset(center.x, center.y - radius - 10.dp.toPx()))
                drawAxisText(textMeasurer, "S", axisStyle, Offset(center.x, center.y + radius + 10.dp.toPx()))
                drawAxisText(textMeasurer, "E", axisStyle, Offset(center.x + radius + 11.dp.toPx(), center.y))
                drawAxisText(textMeasurer, "W", axisStyle, Offset(center.x - radius - 11.dp.toPx(), center.y))

                val scaleLabel = if (displayedRadiusMeters < 10f) {
                    String.format(Locale.US, "±%.2fm", displayedRadiusMeters)
                } else {
                    String.format(Locale.US, "±%.1fm", displayedRadiusMeters)
                }
                val scaleLayout = textMeasurer.measure(scaleLabel, axisStyle)
                drawText(
                    textLayoutResult = scaleLayout,
                    topLeft = Offset(center.x + radius * 0.52f, center.y - radius * 0.88f)
                )

                if (offsets.isNotEmpty()) {
                    val clipCircle = Path().apply {
                        addOval(
                            androidx.compose.ui.geometry.Rect(
                                left = center.x - radius,
                                top = center.y - radius,
                                right = center.x + radius,
                                bottom = center.y + radius
                            )
                        )
                    }

                    clipPath(clipCircle) {
                        val r95Px = (driftR95 / displayedRadiusMeters) * radius
                        if (r95Px > 2f) {
                            drawCircle(
                                color = palette.fair.copy(alpha = 0.7f),
                                radius = r95Px,
                                center = center,
                                style = Stroke(
                                    width = 1.5.dp.toPx(),
                                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                                )
                            )
                        }
                        val cep50Px = (driftCep50 / displayedRadiusMeters) * radius
                        if (cep50Px > 2f) {
                            drawCircle(
                                color = palette.excellent.copy(alpha = 0.8f),
                                radius = cep50Px,
                                center = center,
                                style = Stroke(width = 1.6.dp.toPx())
                            )
                        }

                        val total = offsets.size.coerceAtLeast(1)
                        offsets.forEachIndexed { idx, (dx, dy) ->
                            val px = center.x + (dx / displayedRadiusMeters) * radius
                            val py = center.y - (dy / displayedRadiusMeters) * radius
                            val recency = (idx + 1).toFloat() / total.toFloat()
                            val isLatest = idx == offsets.lastIndex
                            drawCircle(
                                color = if (isLatest) palette.excellent else primaryColor.copy(alpha = 0.25f + 0.7f * recency),
                                radius = if (isLatest) 4.8.dp.toPx() else 2.8.dp.toPx(),
                                center = Offset(px, py)
                            )
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Text(
                text = stringResource(R.string.drift_measured_cep50, driftCep50),
                style = TelemetryNumericSmall,
                color = palette.excellent
            )
            Text(
                text = stringResource(R.string.drift_measured_r95, driftR95),
                style = TelemetryNumericSmall,
                color = palette.fair
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAxisText(
    measurer: TextMeasurer,
    text: String,
    style: TextStyle,
    center: Offset
) {
    val layout = measurer.measure(text, style)
    drawText(
        textLayoutResult = layout,
        topLeft = Offset(center.x - layout.size.width / 2f, center.y - layout.size.height / 2f)
    )
}
