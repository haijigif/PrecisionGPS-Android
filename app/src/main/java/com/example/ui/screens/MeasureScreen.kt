package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SatelliteAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.GpsLogPoint
import com.example.data.local.LiveTelemetry
import com.example.data.local.MeasurementPreferences
import com.example.ui.components.AccuracyHeroGauge
import com.example.ui.components.AccuracyTimelineChart
import com.example.ui.components.AdvancedDiagnosticsCard
import com.example.ui.components.CompactDualAccuracyLegend
import com.example.ui.components.ConstellationLegend
import com.example.ui.components.GlossaryTerm
import com.example.ui.components.GnssSkyplot
import com.example.ui.components.GpsDisabledBanner
import com.example.ui.components.PermissionRequiredCard
import com.example.ui.components.SignalQualityDopCard
import com.example.ui.components.formatMeters
import com.example.ui.components.formatShortDuration
import com.example.ui.components.glossaryLongPress
import com.example.ui.components.gradeColor
import com.example.ui.components.gradeLabel
import com.example.ui.theme.LocalTelemetryPalette
import com.example.ui.theme.TelemetryNumericMedium
import com.example.ui.theme.TelemetryNumericSmall
import com.example.ui.viewmodel.RecordingState
import com.example.ui.viewmodel.RecordingStatus
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun MeasureScreen(
    hasPermission: Boolean,
    isGpsEnabled: Boolean,
    telemetry: LiveTelemetry,
    recordingState: RecordingState,
    chartPoints: List<GpsLogPoint>,
    preferences: MeasurementPreferences,
    onRequestPermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onSelectRawGpsOnly: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onShowGlossary: (GlossaryTerm) -> Unit,
    onStartRecording: () -> Unit,
    onPauseRecording: () -> Unit,
    onResumeRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onOpenGraphTab: () -> Unit,
    onOpenDiagnosticsGraph: () -> Unit = onOpenGraphTab,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val showStickyAccuracyBar by remember(hasPermission) {
        derivedStateOf {
            if (!hasPermission) return@derivedStateOf false
            val visibleItems = listState.layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) return@derivedStateOf false
            val heroItem = visibleItems.find { it.key == "hero_gauge" }
            when {
                heroItem == null -> listState.firstVisibleItemIndex > 0
                else -> heroItem.offset + (heroItem.size * 0.42f) < 0f
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!hasPermission) {
                item(key = "permission_card") {
                    PermissionRequiredCard(
                        onRequestPermission = onRequestPermission,
                        onOpenSettings = onOpenAppSettings
                    )
                }
            } else {
                if (!isGpsEnabled) {
                    item(key = "gps_disabled_banner") {
                        GpsDisabledBanner(onOpenLocationSettings = onOpenLocationSettings)
                    }
                }

                // Quick Raw GPS vs Fused Mode Switcher
                item(key = "source_mode_row") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = preferences.rawGpsOnly,
                            onClick = { onSelectRawGpsOnly(true) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.SatelliteAlt,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(stringResource(R.string.source_mode_raw_gps)) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("measure_mode_raw_gps")
                        )
                        FilterChip(
                            selected = !preferences.rawGpsOnly,
                            onClick = { onSelectRawGpsOnly(false) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.WifiTethering,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(stringResource(R.string.source_mode_fused)) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("measure_mode_fused")
                        )
                    }
                }

                // Hero Precision Gauge
                item(key = "hero_gauge") {
                    AccuracyHeroGauge(
                        telemetry = telemetry,
                        recordingState = recordingState,
                        rawGpsOnly = preferences.rawGpsOnly,
                        onShowGlossary = onShowGlossary
                    )
                }

                // C/N₀ & DOP Signal Quality Card
                item(key = "cn0_dop_quality") {
                    SignalQualityDopCard(
                        telemetry = telemetry,
                        onShowGlossary = onShowGlossary
                    )
                }

                // Collapsible Advanced GNSS Diagnostics Card (L1/L5, NMEA, Multipath/ADR, Raw-Fused Diff, Fix Age)
                item(key = "advanced_diagnostics") {
                    AdvancedDiagnosticsCard(
                        telemetry = telemetry,
                        onShowGlossary = onShowGlossary,
                        onOpenDiagnosticsGraph = onOpenDiagnosticsGraph
                    )
                }

                // Recording Action Controls + Keep Screen On Toggle
                item(key = "recording_controls") {
                    RecordingControlsCard(
                        recordingState = recordingState,
                        samplingIntervalMs = preferences.samplingIntervalMs,
                        keepScreenOn = preferences.keepScreenOn,
                        onToggleKeepScreenOn = onToggleKeepScreenOn,
                        onStartRecording = onStartRecording,
                        onPauseRecording = onPauseRecording,
                        onResumeRecording = onResumeRecording,
                        onStopRecording = onStopRecording
                    )
                }

                // Live Accuracy Waveform Card
                item(key = "live_waveform") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, palette.cardBorder),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = stringResource(R.string.measure_live_chart_title),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val subtitle = if (chartPoints.isEmpty()) {
                                        stringResource(R.string.measure_waiting_fix)
                                    } else {
                                        val minVal = chartPoints.minOf { it.accuracyMeters }
                                        val avgVal = chartPoints.map { it.accuracyMeters }.average().toFloat()
                                        stringResource(
                                            R.string.measure_live_chart_summary,
                                            chartPoints.size,
                                            formatMeters(minVal),
                                            formatMeters(avgVal)
                                        )
                                    }
                                    Text(
                                        text = subtitle,
                                        style = TelemetryNumericSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(
                                    onClick = onOpenGraphTab,
                                    modifier = Modifier.testTag("measure_open_graph_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ShowChart,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(text = stringResource(R.string.action_view_graph))
                                }
                            }

                            if (chartPoints.any { it.rawGpsAccuracyMeters != null || it.fusedAccuracyMeters != null }) {
                                Spacer(modifier = Modifier.height(6.dp))
                                CompactDualAccuracyLegend()
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            AccuracyTimelineChart(
                                points = chartPoints,
                                targetThresholdMeters = preferences.targetThresholdMeters,
                                interactive = false,
                                showRawGpsLine = true,
                                showFusedLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(168.dp)
                            )
                        }
                    }
                }

                // GNSS Satellite Skyplot + Coordinates Card
                item(key = "gnss_details") {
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
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .clip(MaterialTheme.shapes.extraSmall)
                                    .glossaryLongPress(GlossaryTerm.SATELLITES, onShowGlossary)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.SatelliteAlt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.measure_gnss_coords_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                GnssSkyplot(
                                    satellites = telemetry.satellites,
                                    isActive = isGpsEnabled,
                                    modifier = Modifier.size(142.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CoordinateRow(
                                        label = stringResource(R.string.metric_latitude),
                                        value = telemetry.latitude?.let {
                                            String.format(Locale.US, "%.6f°", it)
                                        } ?: "--"
                                    )
                                    CoordinateRow(
                                        label = stringResource(R.string.metric_longitude),
                                        value = telemetry.longitude?.let {
                                            String.format(Locale.US, "%.6f°", it)
                                        } ?: "--"
                                    )
                                    CoordinateRow(
                                        label = stringResource(R.string.metric_altitude),
                                        value = telemetry.altitudeMeters?.let {
                                            String.format(Locale.US, "%.1f m", it)
                                        } ?: "--"
                                    )
                                    CoordinateRow(
                                        label = stringResource(R.string.metric_speed),
                                        value = telemetry.speedMps?.let {
                                            String.format(Locale.US, "%.1f km/h", it * 3.6f)
                                        } ?: "--"
                                    )
                                    CoordinateRow(
                                        label = stringResource(R.string.metric_provider),
                                        value = when (telemetry.provider.lowercase(Locale.US)) {
                                            "gps" -> stringResource(R.string.provider_raw_gps_full)
                                            "fused" -> stringResource(R.string.provider_fused_full)
                                            "" -> "--"
                                            else -> telemetry.provider.uppercase(Locale.US)
                                        }
                                    )
                                }
                            }

                            HorizontalDivider(color = palette.cardBorder)
                            ConstellationLegend(satellites = telemetry.satellites)
                        }
                    }
                }
            }

            item(key = "bottom_spacer") {
                Spacer(modifier = Modifier.height(12.dp))
            }
        }

        // Pinned compact accuracy bar when scrolled past the main Hero Gauge
        AnimatedVisibility(
            visible = showStickyAccuracyBar,
            enter = slideInVertically(
                animationSpec = spring(stiffness = 420f),
                initialOffsetY = { -it }
            ) + fadeIn(),
            exit = slideOutVertically(
                animationSpec = spring(stiffness = 420f),
                targetOffsetY = { -it }
            ) + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .widthIn(max = 720.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            StickyAccuracyBar(
                telemetry = telemetry,
                recordingState = recordingState,
                rawGpsOnly = preferences.rawGpsOnly,
                onTapReturnToTop = {
                    scope.launch {
                        listState.animateScrollToItem(0)
                    }
                }
            )
        }
    }
}

@Composable
private fun StickyAccuracyBar(
    telemetry: LiveTelemetry,
    recordingState: RecordingState,
    rawGpsOnly: Boolean,
    onTapReturnToTop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    val grade = telemetry.grade
    val targetAccent = if (telemetry.hasFix) gradeColor(grade, palette) else MaterialTheme.colorScheme.outline
    val animatedAccent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = spring(),
        label = "sticky_accuracy_accent"
    )

    val accuracyText = if (telemetry.hasFix && telemetry.horizontalAccuracyMeters != null) {
        "±${formatMeters(telemetry.horizontalAccuracyMeters)}"
    } else {
        "--"
    }

    val sourceLabel = when {
        telemetry.hasFix && telemetry.isRawGpsFix -> stringResource(R.string.provider_raw_gps_short)
        telemetry.hasFix && !telemetry.isRawGpsFix -> "Fused"
        rawGpsOnly -> stringResource(R.string.sticky_raw_waiting)
        else -> stringResource(R.string.sticky_acquiring)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onTapReturnToTop)
            .testTag("sticky_accuracy_bar"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, animatedAccent.copy(alpha = 0.55f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Grade color status dot
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(animatedAccent)
            )

            // Primary accuracy value + grade badge
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = accuracyText,
                    style = TelemetryNumericMedium.copy(fontWeight = FontWeight.Bold),
                    color = animatedAccent,
                    maxLines = 1,
                    modifier = Modifier.testTag("sticky_accuracy_value")
                )

                Surface(
                    shape = RoundedCornerShape(50),
                    color = animatedAccent.copy(alpha = 0.16f)
                ) {
                    Text(
                        text = gradeLabel(grade),
                        style = MaterialTheme.typography.labelSmall,
                        color = animatedAccent,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }

                if (telemetry.anomalyFlag.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = palette.poor.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, palette.poor.copy(alpha = 0.5f))
                    ) {
                        Text(
                            text = stringResource(R.string.sticky_anomaly_badge),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = palette.poor,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            // Secondary compact telemetry (source, satellites, recording time)
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.sticky_source_sats,
                        sourceLabel,
                        telemetry.satellitesUsed,
                        telemetry.satellitesVisible
                    ),
                    style = TelemetryNumericSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (recordingState.status != RecordingStatus.IDLE) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (recordingState.status == RecordingStatus.RECORDING) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        palette.fair
                                    }
                                )
                        )
                        Text(
                            text = "${formatShortDuration(recordingState.elapsedMs)} (${recordingState.recordedCount})",
                            style = TelemetryNumericSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.Filled.KeyboardArrowUp,
                contentDescription = stringResource(R.string.cd_scroll_to_top),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun RecordingControlsCard(
    recordingState: RecordingState,
    samplingIntervalMs: Long,
    keepScreenOn: Boolean,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onStartRecording: () -> Unit,
    onPauseRecording: () -> Unit,
    onResumeRecording: () -> Unit,
    onStopRecording: () -> Unit
) {
    val palette = LocalTelemetryPalette.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, palette.cardBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (recordingState.status == RecordingStatus.IDLE) {
                        stringResource(R.string.recording_interval_label, formatInterval(samplingIntervalMs))
                    } else {
                        recordingState.activeSessionTitle
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (recordingState.status != RecordingStatus.IDLE) {
                    Text(
                        text = stringResource(R.string.recording_count_label, recordingState.recordedCount),
                        style = TelemetryNumericSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            when (recordingState.status) {
                RecordingStatus.IDLE -> {
                    Button(
                        onClick = onStartRecording,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("start_recording_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FiberManualRecord,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_start_log),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }

                RecordingStatus.RECORDING -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onPauseRecording,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("pause_recording_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_pause))
                        }
                        Button(
                            onClick = onStopRecording,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier
                                .weight(1.2f)
                                .height(52.dp)
                                .testTag("stop_recording_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_stop_log))
                        }
                    }
                }

                RecordingStatus.PAUSED -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onResumeRecording,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("resume_recording_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_resume))
                        }
                        FilledTonalButton(
                            onClick = onStopRecording,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                                .testTag("stop_recording_button"),
                            shape = MaterialTheme.shapes.medium
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Stop,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = stringResource(R.string.action_stop_log))
                        }
                    }
                }
            }

            HorizontalDivider(color = palette.cardBorder)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.BrightnessHigh,
                        contentDescription = null,
                        tint = if (keepScreenOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = stringResource(R.string.keep_screen_on_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.keep_screen_on_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = keepScreenOn,
                    onCheckedChange = onToggleKeepScreenOn,
                    modifier = Modifier.testTag("measure_keep_screen_on_switch")
                )
            }
        }
    }
}

@Composable
private fun CoordinateRow(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = TelemetryNumericSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun formatInterval(ms: Long): String = when {
    ms < 1000L -> "${ms}ms"
    ms % 1000L == 0L -> stringResource(R.string.interval_seconds_int, (ms / 1000L).toInt())
    else -> stringResource(R.string.interval_seconds_decimal, ms / 1000f)
}
