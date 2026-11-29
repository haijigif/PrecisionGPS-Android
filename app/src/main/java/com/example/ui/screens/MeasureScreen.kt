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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.BrightnessHigh
import androidx.compose.material.icons.filled.FiberManualRecord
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.GpsLogPoint
import com.example.data.local.LiveTelemetry
import com.example.data.local.MeasurementPreferences
import com.example.ui.components.AccuracyHeroGauge
import com.example.ui.components.AccuracyTimelineChart
import com.example.ui.components.AdvancedDiagnosticsCard
import com.example.ui.components.ConstellationLegend
import com.example.ui.components.GlossaryTerm
import com.example.ui.components.GnssSkyplot
import com.example.ui.components.GpsDisabledBanner
import com.example.ui.components.PermissionRequiredCard
import com.example.ui.components.SignalQualityDopCard
import com.example.ui.components.formatMeters
import com.example.ui.components.glossaryLongPress
import com.example.ui.theme.LocalTelemetryPalette
import com.example.ui.theme.TelemetryNumericSmall
import com.example.ui.viewmodel.RecordingState
import com.example.ui.viewmodel.RecordingStatus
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
                                        text = "リアルタイム精度グラフ",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val subtitle = if (chartPoints.isEmpty()) {
                                        "測位データを待機中…"
                                    } else {
                                        val minVal = chartPoints.minOf { it.accuracyMeters }
                                        val avgVal = chartPoints.map { it.accuracyMeters }.average().toFloat()
                                        "直近${chartPoints.size}点  最小 ${formatMeters(minVal)} / 平均 ${formatMeters(avgVal)}"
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

                            Spacer(modifier = Modifier.height(10.dp))

                            AccuracyTimelineChart(
                                points = chartPoints,
                                targetThresholdMeters = preferences.targetThresholdMeters,
                                interactive = false,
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
                                    text = "GNSS衛星 & 測位座標",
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
                                            "gps" -> "生GPS (GNSS)"
                                            "fused" -> "複合 (FUSED)"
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
                        "サンプリング間隔: ${formatInterval(samplingIntervalMs)}"
                    } else {
                        recordingState.activeSessionTitle
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (recordingState.status != RecordingStatus.IDLE) {
                    Text(
                        text = "${recordingState.recordedCount} 点記録",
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

fun formatInterval(ms: Long): String = when {
    ms < 1000L -> "${ms}ms"
    ms % 1000L == 0L -> "${ms / 1000L}秒"
    else -> String.format(Locale.US, "%.1f秒", ms / 1000.0)
}
