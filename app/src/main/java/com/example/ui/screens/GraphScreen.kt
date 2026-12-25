package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.data.local.GpsLogPoint
import com.example.data.local.MeasurementPreferences
import com.example.data.local.MeasurementSession
import com.example.ui.components.AccuracyDistributionChart
import com.example.ui.components.AccuracySeriesToggleBar
import com.example.ui.components.AccuracyTimelineChart
import com.example.ui.components.BandAndConstellationChart
import com.example.ui.components.DiagnosticChartCard
import com.example.ui.components.DiagnosticChartType
import com.example.ui.components.DriftScatterPlot
import com.example.ui.components.FixAgeChart
import com.example.ui.components.GlossaryTerm
import com.example.ui.components.LongPressHintRow
import com.example.ui.components.NmeaQualityTimelineChart
import com.example.ui.components.RawFusedDiffChart
import com.example.ui.components.RawObservationAnomalyChart
import com.example.ui.components.StatMetricCard
import com.example.ui.components.TimelineOverlay
import com.example.ui.components.cn0QualityColor
import com.example.ui.components.dopQualityColor
import com.example.ui.components.formatCn0
import com.example.ui.components.formatDop
import com.example.ui.components.formatFixAgeMs
import com.example.ui.components.formatMeters
import com.example.ui.components.formatShortDuration
import com.example.ui.components.nmeaFixModeShort
import com.example.ui.components.nmeaFixQualityShort
import com.example.ui.components.rawFusedDiffColor
import com.example.ui.theme.LocalTelemetryPalette
import com.example.ui.theme.TelemetryNumericSmall
import com.example.ui.viewmodel.GraphUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class GraphMode {
    TIMELINE,
    DIAGNOSTICS,
    DISTRIBUTION,
    DRIFT
}

@Composable
fun GraphScreen(
    graphState: GraphUiState,
    sessions: List<MeasurementSession>,
    preferences: MeasurementPreferences,
    onSelectSession: (Long?) -> Unit,
    onExportCsv: (Long) -> Unit,
    onShowGlossary: (GlossaryTerm) -> Unit,
    requestedMode: GraphMode? = null,
    onConsumeRequestedMode: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    var graphMode by remember { mutableStateOf(GraphMode.TIMELINE) }
    var overlay by remember { mutableStateOf(TimelineOverlay.NONE) }
    var showRawGpsAccuracy by remember { mutableStateOf(true) }
    var showFusedAccuracy by remember { mutableStateOf(true) }
    var selectedPointIndex by remember { mutableStateOf<Int?>(null) }
    var timelineZoom by remember { mutableFloatStateOf(1f) }
    var timelinePan by remember { mutableFloatStateOf(0f) }
    var driftZoom by remember { mutableFloatStateOf(1f) }
    var showFullscreenChart by remember { mutableStateOf(false) }
    var fullscreenDiagnosticChart by remember { mutableStateOf<DiagnosticChartType?>(null) }

    val hasRawAccuracyData = remember(graphState.points) {
        graphState.points.any { it.rawGpsAccuracyMeters != null }
    }
    val hasFusedAccuracyData = remember(graphState.points) {
        graphState.points.any { it.fusedAccuracyMeters != null }
    }
    val hasDualAccuracyData = hasRawAccuracyData || hasFusedAccuracyData

    LaunchedEffect(requestedMode) {
        if (requestedMode != null) {
            graphMode = requestedMode
            onConsumeRequestedMode()
        }
    }

    // Reset zoom/selection when switching sessions
    LaunchedEffect(graphState.selectedSessionId) {
        timelineZoom = 1f
        timelinePan = 0f
        driftZoom = 1f
        selectedPointIndex = null
    }

    LaunchedEffect(graphState.points.size) {
        if (selectedPointIndex != null && selectedPointIndex!! >= graphState.points.size) {
            selectedPointIndex = null
        }
    }

    fun updateTimelineZoomCentered(targetZoom: Float) {
        val clampedZoom = targetZoom.coerceIn(1f, 8f)
        val oldSpan = 1f / timelineZoom
        val newSpan = 1f / clampedZoom
        val center = (timelinePan + oldSpan * 0.5f).coerceIn(0f, 1f)
        timelineZoom = clampedZoom
        timelinePan = (center - newSpan * 0.5f).coerceIn(0f, (1f - newSpan).coerceAtLeast(0f))
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Session Picker Strip
            item(key = "session_picker") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item(key = "live_preview_chip") {
                        FilterChip(
                            selected = graphState.selectedSessionId == null,
                            onClick = { onSelectSession(null) },
                            label = { Text(stringResource(R.string.graph_chip_live)) },
                            modifier = Modifier.testTag("graph_chip_live")
                        )
                    }
                    items(sessions, key = { it.id }) { session ->
                        FilterChip(
                            selected = graphState.selectedSessionId == session.id,
                            onClick = { onSelectSession(session.id) },
                            label = { Text(session.title, maxLines = 1) },
                            modifier = Modifier.testTag("graph_chip_session_${session.id}")
                        )
                    }
                }
            }

            if (graphState.points.isEmpty()) {
                item(key = "graph_empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, palette.cardBorder),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ShowChart,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = stringResource(R.string.graph_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(R.string.graph_empty_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                // Header info + CSV export
                item(key = "graph_header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = graphState.selectedSession?.title ?: stringResource(R.string.graph_live_buffer_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val subtitle = stringResource(
                                R.string.graph_header_subtitle,
                                graphState.stats.sampleCount,
                                formatShortDuration(graphState.stats.durationMs)
                            )
                            Text(
                                text = subtitle,
                                style = TelemetryNumericSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val sessionId = graphState.selectedSessionId
                        if (sessionId != null) {
                            FilledTonalButton(
                                onClick = { onExportCsv(sessionId) },
                                modifier = Modifier.testTag("graph_export_csv_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = stringResource(R.string.action_export_csv))
                            }
                        }
                    }
                }

                // Graph Mode Switcher (4 modes: Timeline, Diagnostics, Distribution, Drift)
                item(key = "graph_mode_selector") {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            FilterChip(
                                selected = graphMode == GraphMode.TIMELINE,
                                onClick = { graphMode = GraphMode.TIMELINE },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ShowChart,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(stringResource(R.string.graph_mode_timeline)) },
                                modifier = Modifier.testTag("graph_mode_timeline")
                            )
                        }
                        item {
                            FilterChip(
                                selected = graphMode == GraphMode.DIAGNOSTICS,
                                onClick = { graphMode = GraphMode.DIAGNOSTICS },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.Troubleshoot,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(stringResource(R.string.graph_mode_diagnostics)) },
                                modifier = Modifier.testTag("graph_mode_diagnostics")
                            )
                        }
                        item {
                            FilterChip(
                                selected = graphMode == GraphMode.DISTRIBUTION,
                                onClick = { graphMode = GraphMode.DISTRIBUTION },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.BarChart,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(stringResource(R.string.graph_mode_distribution)) },
                                modifier = Modifier.testTag("graph_mode_distribution")
                            )
                        }
                        item {
                            FilterChip(
                                selected = graphMode == GraphMode.DRIFT,
                                onClick = { graphMode = GraphMode.DRIFT },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Filled.MyLocation,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                label = { Text(stringResource(R.string.graph_mode_drift)) },
                                modifier = Modifier.testTag("graph_mode_drift")
                            )
                        }
                    }
                }

                // Main Interactive Chart Card (or Synchronized 5-Panel GNSS Diagnostics Suite)
                if (graphMode == GraphMode.DIAGNOSTICS) {
                    item(key = "diag_controls_header") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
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
                                ChartZoomControlBar(
                                    zoomScale = timelineZoom,
                                    onZoomOut = { updateTimelineZoomCentered(timelineZoom / 1.5f) },
                                    onZoomIn = { updateTimelineZoomCentered(timelineZoom * 1.5f) },
                                    onReset = {
                                        timelineZoom = 1f
                                        timelinePan = 0f
                                    },
                                    onFullscreen = null
                                )
                                val inspectedIdx = selectedPointIndex
                                val inspected = inspectedIdx?.let { graphState.points.getOrNull(it) }
                                if (inspected != null && inspectedIdx != null) {
                                    InspectedPointPanel(
                                        point = inspected,
                                        index = inspectedIdx + 1,
                                        totalCount = graphState.points.size,
                                        onPrev = {
                                            if (inspectedIdx > 0) selectedPointIndex = inspectedIdx - 1
                                        },
                                        onNext = {
                                            if (inspectedIdx < graphState.points.lastIndex) selectedPointIndex = inspectedIdx + 1
                                        }
                                    )
                                } else {
                                    Text(
                                        text = stringResource(R.string.graph_diag_sync_hint),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }

                    item(key = "diag_chart_band") {
                        DiagnosticChartCard(
                            title = stringResource(R.string.diag_chart_band_title),
                            glossaryTerm = GlossaryTerm.FREQUENCY_BAND_L1_L5,
                            onShowGlossary = onShowGlossary,
                            onExpandFullscreen = { fullscreenDiagnosticChart = DiagnosticChartType.BAND_AND_CONSTELLATION },
                            testTagName = "diag_chart_band_card"
                        ) {
                            BandAndConstellationChart(
                                points = graphState.points,
                                zoomScale = timelineZoom,
                                panFraction = timelinePan,
                                onZoomPanChange = { z, p ->
                                    timelineZoom = z
                                    timelinePan = p
                                },
                                selectedIndex = selectedPointIndex,
                                onSelectIndex = { selectedPointIndex = it }
                            )
                        }
                    }

                    item(key = "diag_chart_diff") {
                        DiagnosticChartCard(
                            title = stringResource(R.string.diag_chart_diff_title),
                            glossaryTerm = GlossaryTerm.RAW_FUSED_DIFF,
                            onShowGlossary = onShowGlossary,
                            onExpandFullscreen = { fullscreenDiagnosticChart = DiagnosticChartType.RAW_FUSED_DIFF },
                            testTagName = "diag_chart_diff_card"
                        ) {
                            RawFusedDiffChart(
                                points = graphState.points,
                                zoomScale = timelineZoom,
                                panFraction = timelinePan,
                                onZoomPanChange = { z, p ->
                                    timelineZoom = z
                                    timelinePan = p
                                },
                                selectedIndex = selectedPointIndex,
                                onSelectIndex = { selectedPointIndex = it }
                            )
                        }
                    }

                    item(key = "diag_chart_raw_obs") {
                        DiagnosticChartCard(
                            title = stringResource(R.string.diag_chart_raw_obs_title),
                            glossaryTerm = GlossaryTerm.MULTIPATH,
                            onShowGlossary = onShowGlossary,
                            onExpandFullscreen = { fullscreenDiagnosticChart = DiagnosticChartType.RAW_OBSERVATION },
                            testTagName = "diag_chart_raw_obs_card"
                        ) {
                            RawObservationAnomalyChart(
                                points = graphState.points,
                                zoomScale = timelineZoom,
                                panFraction = timelinePan,
                                onZoomPanChange = { z, p ->
                                    timelineZoom = z
                                    timelinePan = p
                                },
                                selectedIndex = selectedPointIndex,
                                onSelectIndex = { selectedPointIndex = it }
                            )
                        }
                    }

                    item(key = "diag_chart_nmea") {
                        DiagnosticChartCard(
                            title = stringResource(R.string.diag_chart_nmea_title),
                            glossaryTerm = GlossaryTerm.NMEA_FIX_QUALITY,
                            onShowGlossary = onShowGlossary,
                            onExpandFullscreen = { fullscreenDiagnosticChart = DiagnosticChartType.NMEA_QUALITY },
                            testTagName = "diag_chart_nmea_card"
                        ) {
                            NmeaQualityTimelineChart(
                                points = graphState.points,
                                zoomScale = timelineZoom,
                                panFraction = timelinePan,
                                onZoomPanChange = { z, p ->
                                    timelineZoom = z
                                    timelinePan = p
                                },
                                selectedIndex = selectedPointIndex,
                                onSelectIndex = { selectedPointIndex = it }
                            )
                        }
                    }

                    item(key = "diag_chart_fix_age") {
                        DiagnosticChartCard(
                            title = stringResource(R.string.diag_chart_fix_age_title),
                            glossaryTerm = GlossaryTerm.FIX_AGE,
                            onShowGlossary = onShowGlossary,
                            onExpandFullscreen = { fullscreenDiagnosticChart = DiagnosticChartType.FIX_AGE },
                            testTagName = "diag_chart_fix_age_card"
                        ) {
                            FixAgeChart(
                                points = graphState.points,
                                zoomScale = timelineZoom,
                                panFraction = timelinePan,
                                onZoomPanChange = { z, p ->
                                    timelineZoom = z
                                    timelinePan = p
                                },
                                selectedIndex = selectedPointIndex,
                                onSelectIndex = { selectedPointIndex = it }
                            )
                        }
                    }
                } else {
                    item(key = "main_chart_card") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.large,
                            border = BorderStroke(1.dp, palette.cardBorder),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                when (graphMode) {
                                    GraphMode.TIMELINE -> {
                                    // Zoom Toolbar + Fullscreen expand button
                                    ChartZoomControlBar(
                                        zoomScale = timelineZoom,
                                        onZoomOut = { updateTimelineZoomCentered(timelineZoom / 1.5f) },
                                        onZoomIn = { updateTimelineZoomCentered(timelineZoom * 1.5f) },
                                        onReset = {
                                            timelineZoom = 1f
                                            timelinePan = 0f
                                        },
                                        onFullscreen = { showFullscreenChart = true }
                                    )

                                    LazyRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        item {
                                            Text(
                                                text = stringResource(R.string.graph_overlay_label),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        item {
                                            FilterChip(
                                                selected = overlay == TimelineOverlay.NONE,
                                                onClick = { overlay = TimelineOverlay.NONE },
                                                label = { Text(stringResource(R.string.graph_overlay_none)) }
                                            )
                                        }
                                        item {
                                            FilterChip(
                                                selected = overlay == TimelineOverlay.CN0,
                                                onClick = { overlay = TimelineOverlay.CN0 },
                                                label = { Text("C/N₀") },
                                                modifier = Modifier.testTag("overlay_cn0_chip")
                                            )
                                        }
                                        item {
                                            FilterChip(
                                                selected = overlay == TimelineOverlay.HDOP,
                                                onClick = { overlay = TimelineOverlay.HDOP },
                                                label = { Text("HDOP") },
                                                modifier = Modifier.testTag("overlay_hdop_chip")
                                            )
                                        }
                                        item {
                                            FilterChip(
                                                selected = overlay == TimelineOverlay.SATELLITES,
                                                onClick = { overlay = TimelineOverlay.SATELLITES },
                                                label = { Text(stringResource(R.string.graph_overlay_satellites)) }
                                            )
                                        }
                                        item {
                                            FilterChip(
                                                selected = overlay == TimelineOverlay.VERTICAL_ACCURACY,
                                                onClick = { overlay = TimelineOverlay.VERTICAL_ACCURACY },
                                                label = { Text(stringResource(R.string.graph_overlay_vertical)) }
                                            )
                                        }
                                        item {
                                            FilterChip(
                                                selected = overlay == TimelineOverlay.L5_SATELLITES,
                                                onClick = { overlay = TimelineOverlay.L5_SATELLITES },
                                                label = { Text(stringResource(R.string.graph_overlay_l5)) },
                                                modifier = Modifier.testTag("overlay_l5_chip")
                                            )
                                        }
                                        item {
                                            FilterChip(
                                                selected = overlay == TimelineOverlay.RAW_FUSED_DIFF,
                                                onClick = { overlay = TimelineOverlay.RAW_FUSED_DIFF },
                                                label = { Text(stringResource(R.string.graph_overlay_raw_fused_diff)) },
                                                modifier = Modifier.testTag("overlay_raw_fused_diff_chip")
                                            )
                                        }
                                        item {
                                            FilterChip(
                                                selected = overlay == TimelineOverlay.MULTIPATH,
                                                onClick = { overlay = TimelineOverlay.MULTIPATH },
                                                label = { Text(stringResource(R.string.graph_overlay_multipath)) },
                                                modifier = Modifier.testTag("overlay_multipath_chip")
                                            )
                                        }
                                        item {
                                            FilterChip(
                                                selected = overlay == TimelineOverlay.ADR_VALID,
                                                onClick = { overlay = TimelineOverlay.ADR_VALID },
                                                label = { Text(stringResource(R.string.graph_overlay_adr)) },
                                                modifier = Modifier.testTag("overlay_adr_chip")
                                            )
                                        }
                                        item {
                                            FilterChip(
                                                selected = overlay == TimelineOverlay.FIX_AGE,
                                                onClick = { overlay = TimelineOverlay.FIX_AGE },
                                                label = { Text("Fix Age") },
                                                modifier = Modifier.testTag("overlay_fix_age_chip")
                                            )
                                        }
                                    }

                                    AccuracySeriesToggleBar(
                                        hasDualSeries = hasDualAccuracyData,
                                        hasRawData = hasRawAccuracyData,
                                        hasFusedData = hasFusedAccuracyData,
                                        showRawGpsLine = showRawGpsAccuracy,
                                        showFusedLine = showFusedAccuracy,
                                        onToggleRaw = {
                                            if (!showRawGpsAccuracy || showFusedAccuracy) {
                                                showRawGpsAccuracy = !showRawGpsAccuracy
                                            }
                                        },
                                        onToggleFused = {
                                            if (!showFusedAccuracy || showRawGpsAccuracy) {
                                                showFusedAccuracy = !showFusedAccuracy
                                            }
                                        }
                                    )

                                    AccuracyTimelineChart(
                                        points = graphState.points,
                                        targetThresholdMeters = preferences.targetThresholdMeters,
                                        interactive = true,
                                        overlay = overlay,
                                        showRawGpsLine = showRawGpsAccuracy,
                                        showFusedLine = showFusedAccuracy,
                                        zoomScale = timelineZoom,
                                        panFraction = timelinePan,
                                        onZoomPanChange = { z, p ->
                                            timelineZoom = z
                                            timelinePan = p
                                        },
                                        selectedIndex = selectedPointIndex,
                                        onSelectIndex = { selectedPointIndex = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(260.dp)
                                    )

                                    val inspectedIdx = selectedPointIndex
                                    val inspected = inspectedIdx?.let { graphState.points.getOrNull(it) }
                                    if (inspected != null && inspectedIdx != null) {
                                        InspectedPointPanel(
                                            point = inspected,
                                            index = inspectedIdx + 1,
                                            totalCount = graphState.points.size,
                                            onPrev = {
                                                if (inspectedIdx > 0) selectedPointIndex = inspectedIdx - 1
                                            },
                                            onNext = {
                                                if (inspectedIdx < graphState.points.lastIndex) selectedPointIndex = inspectedIdx + 1
                                            }
                                        )
                                    } else {
                                        Text(
                                            text = stringResource(R.string.graph_scrub_hint),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                GraphMode.DISTRIBUTION -> {
                                    Text(
                                        text = stringResource(R.string.graph_distribution_subtitle),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    AccuracyDistributionChart(
                                        points = graphState.points,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(250.dp)
                                    )
                                }

                                    GraphMode.DRIFT -> {
                                        ChartZoomControlBar(
                                            zoomScale = driftZoom,
                                            onZoomOut = { driftZoom = (driftZoom / 1.5f).coerceIn(1f, 8f) },
                                            onZoomIn = { driftZoom = (driftZoom * 1.5f).coerceIn(1f, 8f) },
                                            onReset = { driftZoom = 1f },
                                            onFullscreen = { showFullscreenChart = true }
                                        )
                                        Text(
                                            text = stringResource(R.string.graph_drift_subtitle),
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        DriftScatterPlot(
                                            points = graphState.points,
                                            zoomScale = driftZoom,
                                            onZoomChange = { driftZoom = it },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(280.dp)
                                        )
                                    }

                                    GraphMode.DIAGNOSTICS -> Unit
                                }
                            }
                        }
                    }
                }

                // Statistical Summary Grid (long-press technical metrics for glossary explanation)
                item(key = "stats_grid") {
                    val stats = graphState.stats
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StatMetricCard(
                                label = stringResource(R.string.metric_min),
                                value = formatMeters(stats.minAccuracy),
                                accentColor = palette.excellent,
                                glossaryTerm = GlossaryTerm.HORIZONTAL_ACCURACY,
                                onShowGlossary = onShowGlossary,
                                modifier = Modifier.weight(1f)
                            )
                            StatMetricCard(
                                label = stringResource(R.string.metric_avg),
                                value = formatMeters(stats.avgAccuracy),
                                accentColor = palette.good,
                                glossaryTerm = GlossaryTerm.HORIZONTAL_ACCURACY,
                                onShowGlossary = onShowGlossary,
                                modifier = Modifier.weight(1f)
                            )
                            StatMetricCard(
                                label = stringResource(R.string.metric_max),
                                value = formatMeters(stats.maxAccuracy),
                                accentColor = palette.poor,
                                glossaryTerm = GlossaryTerm.HORIZONTAL_ACCURACY,
                                onShowGlossary = onShowGlossary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StatMetricCard(
                                label = stringResource(R.string.metric_cep50),
                                value = formatMeters(stats.cep50),
                                accentColor = palette.excellent,
                                glossaryTerm = GlossaryTerm.CEP50,
                                onShowGlossary = onShowGlossary,
                                modifier = Modifier.weight(1f)
                            )
                            StatMetricCard(
                                label = stringResource(R.string.metric_r95),
                                value = formatMeters(stats.r95),
                                accentColor = palette.fair,
                                glossaryTerm = GlossaryTerm.R95,
                                onShowGlossary = onShowGlossary,
                                modifier = Modifier.weight(1f)
                            )
                            StatMetricCard(
                                label = stringResource(R.string.metric_samples),
                                value = "${stats.sampleCount}",
                                accentColor = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            StatMetricCard(
                                label = stringResource(R.string.metric_avg_snr),
                                value = formatCn0(stats.avgCn0DbHz),
                                accentColor = if (stats.avgCn0DbHz != null) {
                                    cn0QualityColor(stats.avgCn0DbHz, palette)
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                glossaryTerm = GlossaryTerm.CN0,
                                onShowGlossary = onShowGlossary,
                                modifier = Modifier.weight(1f)
                            )
                            StatMetricCard(
                                label = stringResource(R.string.metric_avg_hdop),
                                value = formatDop(stats.avgHdop),
                                accentColor = if (stats.avgHdop != null) {
                                    dopQualityColor(stats.avgHdop, palette)
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                glossaryTerm = GlossaryTerm.HDOP,
                                onShowGlossary = onShowGlossary,
                                modifier = Modifier.weight(1f)
                            )
                            StatMetricCard(
                                label = stringResource(R.string.metric_max_raw_fused_diff),
                                value = formatMeters(stats.maxRawFusedDiffMeters),
                                accentColor = if (stats.maxRawFusedDiffMeters != null) {
                                    rawFusedDiffColor(stats.maxRawFusedDiffMeters, palette)
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                glossaryTerm = GlossaryTerm.RAW_FUSED_DIFF,
                                onShowGlossary = onShowGlossary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        LongPressHintRow()
                    }
                }
            }

            item(key = "graph_bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }

    // Expanded Full-Screen Chart Dialog for detailed zoom inspection
    if (showFullscreenChart && graphState.points.isNotEmpty()) {
        Dialog(
            onDismissRequest = { showFullscreenChart = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.96f)
                    .fillMaxHeight(0.86f),
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, palette.cardBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (graphMode == GraphMode.DRIFT) {
                                stringResource(R.string.graph_fullscreen_drift_title)
                            } else {
                                stringResource(R.string.graph_fullscreen_timeline_title)
                            },
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        IconButton(
                            onClick = { showFullscreenChart = false },
                            modifier = Modifier.testTag("close_fullscreen_chart")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.action_close)
                            )
                        }
                    }

                    if (graphMode == GraphMode.DRIFT) {
                        ChartZoomControlBar(
                            zoomScale = driftZoom,
                            onZoomOut = { driftZoom = (driftZoom / 1.5f).coerceIn(1f, 8f) },
                            onZoomIn = { driftZoom = (driftZoom * 1.5f).coerceIn(1f, 8f) },
                            onReset = { driftZoom = 1f },
                            onFullscreen = null
                        )
                        DriftScatterPlot(
                            points = graphState.points,
                            zoomScale = driftZoom,
                            onZoomChange = { driftZoom = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    } else {
                        ChartZoomControlBar(
                            zoomScale = timelineZoom,
                            onZoomOut = { updateTimelineZoomCentered(timelineZoom / 1.5f) },
                            onZoomIn = { updateTimelineZoomCentered(timelineZoom * 1.5f) },
                            onReset = {
                                timelineZoom = 1f
                                timelinePan = 0f
                            },
                            onFullscreen = null
                        )
                        AccuracySeriesToggleBar(
                            hasDualSeries = hasDualAccuracyData,
                            hasRawData = hasRawAccuracyData,
                            hasFusedData = hasFusedAccuracyData,
                            showRawGpsLine = showRawGpsAccuracy,
                            showFusedLine = showFusedAccuracy,
                            onToggleRaw = {
                                if (!showRawGpsAccuracy || showFusedAccuracy) {
                                    showRawGpsAccuracy = !showRawGpsAccuracy
                                }
                            },
                            onToggleFused = {
                                if (!showFusedAccuracy || showRawGpsAccuracy) {
                                    showFusedAccuracy = !showFusedAccuracy
                                }
                            }
                        )
                        AccuracyTimelineChart(
                            points = graphState.points,
                            targetThresholdMeters = preferences.targetThresholdMeters,
                            interactive = true,
                            overlay = overlay,
                            showRawGpsLine = showRawGpsAccuracy,
                            showFusedLine = showFusedAccuracy,
                            zoomScale = timelineZoom,
                            panFraction = timelinePan,
                            onZoomPanChange = { z, p ->
                                timelineZoom = z
                                timelinePan = p
                            },
                            selectedIndex = selectedPointIndex,
                            onSelectIndex = { selectedPointIndex = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                        val inspectedIdx = selectedPointIndex
                        val inspected = inspectedIdx?.let { graphState.points.getOrNull(it) }
                        if (inspected != null && inspectedIdx != null) {
                            InspectedPointPanel(
                                point = inspected,
                                index = inspectedIdx + 1,
                                totalCount = graphState.points.size,
                                onPrev = {
                                    if (inspectedIdx > 0) selectedPointIndex = inspectedIdx - 1
                                },
                                onNext = {
                                    if (inspectedIdx < graphState.points.lastIndex) selectedPointIndex = inspectedIdx + 1
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    // Expanded Full-Screen Diagnostic Chart Dialog
    fullscreenDiagnosticChart?.let { chartType ->
        if (graphState.points.isNotEmpty()) {
            Dialog(
                onDismissRequest = { fullscreenDiagnosticChart = null },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.96f)
                        .fillMaxHeight(0.84f),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, palette.cardBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        val titleRes = when (chartType) {
                            DiagnosticChartType.BAND_AND_CONSTELLATION -> R.string.diag_chart_band_title
                            DiagnosticChartType.RAW_FUSED_DIFF -> R.string.diag_chart_diff_title
                            DiagnosticChartType.RAW_OBSERVATION -> R.string.diag_chart_raw_obs_title
                            DiagnosticChartType.NMEA_QUALITY -> R.string.diag_chart_nmea_title
                            DiagnosticChartType.FIX_AGE -> R.string.diag_chart_fix_age_title
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(titleRes),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { fullscreenDiagnosticChart = null },
                                modifier = Modifier.testTag("close_fullscreen_diag_chart")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.action_close)
                                )
                            }
                        }

                        ChartZoomControlBar(
                            zoomScale = timelineZoom,
                            onZoomOut = { updateTimelineZoomCentered(timelineZoom / 1.5f) },
                            onZoomIn = { updateTimelineZoomCentered(timelineZoom * 1.5f) },
                            onReset = {
                                timelineZoom = 1f
                                timelinePan = 0f
                            },
                            onFullscreen = null
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            when (chartType) {
                                DiagnosticChartType.BAND_AND_CONSTELLATION -> BandAndConstellationChart(
                                    points = graphState.points,
                                    zoomScale = timelineZoom,
                                    panFraction = timelinePan,
                                    onZoomPanChange = { z, p ->
                                        timelineZoom = z
                                        timelinePan = p
                                    },
                                    selectedIndex = selectedPointIndex,
                                    onSelectIndex = { selectedPointIndex = it },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                DiagnosticChartType.RAW_FUSED_DIFF -> RawFusedDiffChart(
                                    points = graphState.points,
                                    zoomScale = timelineZoom,
                                    panFraction = timelinePan,
                                    onZoomPanChange = { z, p ->
                                        timelineZoom = z
                                        timelinePan = p
                                    },
                                    selectedIndex = selectedPointIndex,
                                    onSelectIndex = { selectedPointIndex = it },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                DiagnosticChartType.RAW_OBSERVATION -> RawObservationAnomalyChart(
                                    points = graphState.points,
                                    zoomScale = timelineZoom,
                                    panFraction = timelinePan,
                                    onZoomPanChange = { z, p ->
                                        timelineZoom = z
                                        timelinePan = p
                                    },
                                    selectedIndex = selectedPointIndex,
                                    onSelectIndex = { selectedPointIndex = it },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                DiagnosticChartType.NMEA_QUALITY -> NmeaQualityTimelineChart(
                                    points = graphState.points,
                                    zoomScale = timelineZoom,
                                    panFraction = timelinePan,
                                    onZoomPanChange = { z, p ->
                                        timelineZoom = z
                                        timelinePan = p
                                    },
                                    selectedIndex = selectedPointIndex,
                                    onSelectIndex = { selectedPointIndex = it },
                                    modifier = Modifier.fillMaxWidth()
                                )

                                DiagnosticChartType.FIX_AGE -> FixAgeChart(
                                    points = graphState.points,
                                    zoomScale = timelineZoom,
                                    panFraction = timelinePan,
                                    onZoomPanChange = { z, p ->
                                        timelineZoom = z
                                        timelinePan = p
                                    },
                                    selectedIndex = selectedPointIndex,
                                    onSelectIndex = { selectedPointIndex = it },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        val inspectedIdx = selectedPointIndex
                        val inspected = inspectedIdx?.let { graphState.points.getOrNull(it) }
                        if (inspected != null && inspectedIdx != null) {
                            InspectedPointPanel(
                                point = inspected,
                                index = inspectedIdx + 1,
                                totalCount = graphState.points.size,
                                onPrev = {
                                    if (inspectedIdx > 0) selectedPointIndex = inspectedIdx - 1
                                },
                                onNext = {
                                    if (inspectedIdx < graphState.points.lastIndex) selectedPointIndex = inspectedIdx + 1
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChartZoomControlBar(
    zoomScale: Float,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onReset: () -> Unit,
    onFullscreen: (() -> Unit)?
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilledTonalIconButton(
                onClick = onZoomOut,
                enabled = zoomScale > 1.01f,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("chart_zoom_out_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.ZoomOut,
                    contentDescription = stringResource(R.string.graph_zoom_out),
                    modifier = Modifier.size(18.dp)
                )
            }
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(
                    text = String.format(Locale.US, "%.1fx", zoomScale),
                    style = TelemetryNumericSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("chart_zoom_level_label")
                )
            }
            FilledTonalIconButton(
                onClick = onZoomIn,
                enabled = zoomScale < 7.99f,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("chart_zoom_in_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.ZoomIn,
                    contentDescription = stringResource(R.string.graph_zoom_in),
                    modifier = Modifier.size(18.dp)
                )
            }
            if (zoomScale > 1.01f) {
                TextButton(
                    onClick = onReset,
                    modifier = Modifier.testTag("chart_zoom_reset_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(stringResource(R.string.graph_zoom_reset))
                }
            }
        }

        if (onFullscreen != null) {
            FilledTonalIconButton(
                onClick = onFullscreen,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("chart_fullscreen_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.OpenInFull,
                    contentDescription = stringResource(R.string.graph_fullscreen),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun InspectedPointPanel(
    point: GpsLogPoint,
    index: Int,
    totalCount: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    val palette = LocalTelemetryPalette.current
    val timeText = remember(point.timestamp) {
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(point.timestamp))
    }
    val providerTag = when (point.provider.lowercase(Locale.US)) {
        "gps" -> stringResource(R.string.provider_raw_gps_short)
        "fused" -> stringResource(R.string.provider_fused_short)
        else -> point.provider.uppercase(Locale.US)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, palette.cardBorder)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onPrev,
                        enabled = index > 1,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.graph_prev_sample),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Text(
                        text = "#$index/$totalCount  $timeText (+${formatShortDuration(point.elapsedMs)})",
                        style = TelemetryNumericSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(
                        onClick = onNext,
                        enabled = index < totalCount,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = stringResource(R.string.graph_next_sample),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Text(
                    text = "±${formatMeters(point.accuracyMeters)} [$providerTag]",
                    style = TelemetryNumericSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            if (point.rawGpsAccuracyMeters != null || point.fusedAccuracyMeters != null) {
                val rawValueStr = point.rawGpsAccuracyMeters?.let { "±${formatMeters(it)}" }
                    ?: stringResource(R.string.label_no_fix)
                val fusedValueStr = point.fusedAccuracyMeters?.let { "±${formatMeters(it)}" } ?: "--"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.graph_inspect_raw_gps, rawValueStr),
                        style = TelemetryNumericSmall,
                        color = if (point.rawGpsAccuracyMeters != null) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Text(
                        text = stringResource(R.string.graph_inspect_fused, fusedValueStr),
                        style = TelemetryNumericSmall,
                        color = if (point.fusedAccuracyMeters != null) {
                            palette.fair
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = String.format(Locale.US, "%.6f, %.6f", point.latitude, point.longitude),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val satsText = stringResource(R.string.graph_inspect_sats, point.satellitesUsed, point.satellitesVisible)
                val vertSuffix = point.verticalAccuracyMeters?.let {
                    "  " + stringResource(
                        R.string.graph_inspect_vert_suffix,
                        String.format(Locale.US, "%.1fm", it)
                    ).trimStart()
                } ?: ""
                Text(
                    text = satsText + vertSuffix,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "C/N₀ ${formatCn0(point.avgSnrDbHz)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "HDOP ${formatDop(point.hdop)} / VDOP ${formatDop(point.vdop)} / PDOP ${formatDop(point.pdop)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "L1:${point.l1Used ?: "--"} L5:${point.l5Used ?: "--"}  QZSS:${point.qzssUsed}  NMEA:${nmeaFixModeShort(point.nmeaFixMode)}/${nmeaFixQualityShort(point.nmeaFixQuality)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "MP:${point.multipathDetectedCount ?: "--"} ADR:${point.adrValidCount ?: "--"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if ((point.multipathDetectedCount ?: 0) > 0) palette.poor else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val effectiveDiff = point.rawFusedDiffTimeAlignedMeters ?: point.rawFusedDiffMeters
            val diffLabel = if (point.rawFusedDiffTimeAlignedMeters != null) {
                stringResource(R.string.graph_inspect_aligned_diff, formatMeters(effectiveDiff))
            } else {
                stringResource(R.string.graph_inspect_raw_diff, formatMeters(effectiveDiff))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = diffLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (effectiveDiff != null) {
                        rawFusedDiffColor(effectiveDiff, palette)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Text(
                    text = stringResource(
                        R.string.graph_inspect_fix_age,
                        formatFixAgeMs(point.rawFixAgeMs),
                        formatFixAgeMs(point.fusedFixAgeMs)
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
