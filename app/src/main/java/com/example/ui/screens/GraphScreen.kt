package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.GpsLogPoint
import com.example.data.local.MeasurementPreferences
import com.example.data.local.MeasurementSession
import com.example.ui.components.AccuracyDistributionChart
import com.example.ui.components.AccuracyTimelineChart
import com.example.ui.components.DriftScatterPlot
import com.example.ui.components.StatMetricCard
import com.example.ui.components.TimelineOverlay
import com.example.ui.components.cn0QualityColor
import com.example.ui.components.dopQualityColor
import com.example.ui.components.formatCn0
import com.example.ui.components.formatDop
import com.example.ui.components.formatMeters
import com.example.ui.components.formatShortDuration
import com.example.ui.theme.LocalTelemetryPalette
import com.example.ui.theme.TelemetryNumericSmall
import com.example.ui.viewmodel.GraphUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class GraphMode {
    TIMELINE,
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
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    var graphMode by remember { mutableStateOf(GraphMode.TIMELINE) }
    var overlay by remember { mutableStateOf(TimelineOverlay.NONE) }
    var selectedPointIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(graphState.selectedSessionId, graphState.points.size) {
        if (selectedPointIndex != null && selectedPointIndex!! >= graphState.points.size) {
            selectedPointIndex = null
        }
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
                            label = { Text("リアルタイム") },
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
                                text = graphState.selectedSession?.title ?: "リアルタイム監視バッファ",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val subtitle = "${graphState.stats.sampleCount}サンプル  •  計測時間 ${formatShortDuration(graphState.stats.durationMs)}"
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

                // Graph Mode Switcher
                item(key = "graph_mode_selector") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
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
                            modifier = Modifier
                                .weight(1f)
                                .testTag("graph_mode_timeline")
                        )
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
                            modifier = Modifier
                                .weight(1f)
                                .testTag("graph_mode_distribution")
                        )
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
                            modifier = Modifier
                                .weight(1f)
                                .testTag("graph_mode_drift")
                        )
                    }
                }

                // Main Interactive Chart Card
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
                                    LazyRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        item {
                                            Text(
                                                text = "重ね合わせ:",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        item {
                                            FilterChip(
                                                selected = overlay == TimelineOverlay.NONE,
                                                onClick = { overlay = TimelineOverlay.NONE },
                                                label = { Text("なし") }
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
                                                label = { Text("衛星数") }
                                            )
                                        }
                                        item {
                                            FilterChip(
                                                selected = overlay == TimelineOverlay.VERTICAL_ACCURACY,
                                                onClick = { overlay = TimelineOverlay.VERTICAL_ACCURACY },
                                                label = { Text("垂直精度") }
                                            )
                                        }
                                    }

                                    AccuracyTimelineChart(
                                        points = graphState.points,
                                        targetThresholdMeters = preferences.targetThresholdMeters,
                                        interactive = true,
                                        overlay = overlay,
                                        selectedIndex = selectedPointIndex,
                                        onSelectIndex = { selectedPointIndex = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(250.dp)
                                    )

                                    val inspected = selectedPointIndex?.let { idx ->
                                        graphState.points.getOrNull(idx)
                                    }
                                    if (inspected != null) {
                                        InspectedPointPanel(point = inspected, index = selectedPointIndex!! + 1)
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
                                        text = "水平精度（誤差半径）の階級別分布",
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
                                    Text(
                                        text = "平均座標を中心とした実測位置のばらつき (m)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    DriftScatterPlot(
                                        points = graphState.points,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(280.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Statistical Summary Grid (2 rows x 3 cols)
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
                                modifier = Modifier.weight(1f)
                            )
                            StatMetricCard(
                                label = stringResource(R.string.metric_avg),
                                value = formatMeters(stats.avgAccuracy),
                                accentColor = palette.good,
                                modifier = Modifier.weight(1f)
                            )
                            StatMetricCard(
                                label = stringResource(R.string.metric_max),
                                value = formatMeters(stats.maxAccuracy),
                                accentColor = palette.poor,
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
                                modifier = Modifier.weight(1f)
                            )
                            StatMetricCard(
                                label = stringResource(R.string.metric_r95),
                                value = formatMeters(stats.r95),
                                accentColor = palette.fair,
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
                                modifier = Modifier.weight(1f)
                            )
                            StatMetricCard(
                                label = "平均 HDOP",
                                value = formatDop(stats.avgHdop),
                                accentColor = if (stats.avgHdop != null) {
                                    dopQualityColor(stats.avgHdop, palette)
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            item(key = "graph_bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun InspectedPointPanel(
    point: GpsLogPoint,
    index: Int
) {
    val palette = LocalTelemetryPalette.current
    val timeText = remember(point.timestamp) {
        SimpleDateFormat("HH:mm:ss", Locale.JAPAN).format(Date(point.timestamp))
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
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "#$index  $timeText (+${formatShortDuration(point.elapsedMs)})",
                    style = TelemetryNumericSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "水平 ±${formatMeters(point.accuracyMeters)}",
                    style = TelemetryNumericSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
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
                Text(
                    text = "衛星 ${point.satellitesUsed}/${point.satellitesVisible}" +
                        (point.verticalAccuracyMeters?.let { "  垂直 ±${String.format(Locale.US, "%.1fm", it)}" } ?: ""),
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
        }
    }
}
