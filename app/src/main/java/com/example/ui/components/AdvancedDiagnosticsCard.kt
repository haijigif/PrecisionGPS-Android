package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.LiveTelemetry
import com.example.ui.theme.ConstellationBeidou
import com.example.ui.theme.ConstellationGalileo
import com.example.ui.theme.ConstellationGlonass
import com.example.ui.theme.ConstellationGps
import com.example.ui.theme.ConstellationQzss
import com.example.ui.theme.LocalTelemetryPalette
import com.example.ui.theme.TelemetryNumericSmall
import com.example.ui.theme.TelemetryPalette
import java.util.Locale

@Composable
fun nmeaFixQualityLabel(quality: Int?): String = when (quality) {
    null -> "--"
    0 -> stringResource(R.string.nmea_qual_0)
    1 -> stringResource(R.string.nmea_qual_1)
    2 -> stringResource(R.string.nmea_qual_2)
    3 -> stringResource(R.string.nmea_qual_3)
    4 -> stringResource(R.string.nmea_qual_4)
    5 -> stringResource(R.string.nmea_qual_5)
    6 -> stringResource(R.string.nmea_qual_6)
    else -> stringResource(R.string.nmea_qual_other, quality)
}

@Composable
fun nmeaFixQualityShort(quality: Int?): String = when (quality) {
    null -> "--"
    0 -> stringResource(R.string.nmea_qual_short_0)
    1 -> stringResource(R.string.nmea_qual_short_1)
    2 -> "SBAS"
    4 -> "RTK"
    5 -> "Float"
    else -> "Q$quality"
}

@Composable
fun nmeaFixModeLabel(mode: Int?): String = when (mode) {
    null -> "--"
    1 -> stringResource(R.string.nmea_mode_1)
    2 -> stringResource(R.string.nmea_mode_2)
    3 -> stringResource(R.string.nmea_mode_3)
    else -> "$mode"
}

@Composable
fun nmeaFixModeShort(mode: Int?): String = when (mode) {
    null -> "--"
    1 -> stringResource(R.string.nmea_mode_short_1)
    2 -> "2D"
    3 -> "3D"
    else -> "M$mode"
}

fun formatFixAgeMs(ageMs: Long?): String {
    if (ageMs == null) return "--"
    return when {
        ageMs < 10_000L -> "${ageMs} ms"
        else -> String.format(Locale.US, "%.1f s", ageMs / 1000.0)
    }
}

fun rawFusedDiffColor(diffMeters: Float?, palette: TelemetryPalette): Color {
    if (diffMeters == null || diffMeters.isNaN()) return palette.chartGrid
    return when {
        diffMeters <= 5f -> palette.excellent
        diffMeters <= 15f -> palette.good
        diffMeters <= 30f -> palette.fair
        else -> palette.poor
    }
}

fun fixAgeColor(ageMs: Long?, palette: TelemetryPalette): Color {
    if (ageMs == null) return palette.chartGrid
    return when {
        ageMs < 1500L -> palette.excellent
        ageMs < 3000L -> palette.good
        ageMs < 6000L -> palette.fair
        else -> palette.poor
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvancedDiagnosticsCard(
    telemetry: LiveTelemetry,
    onShowGlossary: (GlossaryTerm) -> Unit,
    onOpenDiagnosticsGraph: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "diag_chevron_rotation"
    )

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("advanced_diagnostics_card"),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(1.dp, palette.cardBorder),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Tappable header row (min 48dp touch height)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .heightIn(min = 56.dp)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .testTag("toggle_diagnostics_expand"),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Troubleshoot,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = stringResource(R.string.diag_card_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = if (expanded) {
                                stringResource(R.string.diag_collapse)
                            } else {
                                stringResource(R.string.diag_expand)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = Icons.Filled.ExpandMore,
                            contentDescription = if (expanded) {
                                stringResource(R.string.diag_collapse)
                            } else {
                                stringResource(R.string.diag_expand)
                            },
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(22.dp)
                                .rotate(chevronRotation)
                        )
                    }
                }

                // Compact summary pill badges (always visible, ideal when collapsed)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val l5Color = when {
                        telemetry.l5Used == null -> MaterialTheme.colorScheme.onSurfaceVariant
                        telemetry.l5Used > 0 -> palette.excellent
                        else -> palette.fair
                    }
                    SummaryPill(
                        text = stringResource(
                            R.string.diag_pill_l5,
                            telemetry.l5Used?.let { stringResource(R.string.diag_count_satellites, it) } ?: "--"
                        ),
                        accent = l5Color
                    )

                    val alignedOrRawDiff = telemetry.rawFusedDiffTimeAlignedMeters ?: telemetry.rawFusedDiffMeters
                    val diffAccent = if (alignedOrRawDiff != null) {
                        rawFusedDiffColor(alignedOrRawDiff, palette)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    SummaryPill(
                        text = stringResource(
                            R.string.diag_pill_diff,
                            alignedOrRawDiff?.let { formatMeters(it) } ?: "--"
                        ),
                        accent = diffAccent
                    )

                    val nmeaText = if (telemetry.nmeaFixMode != null || telemetry.nmeaFixQuality != null) {
                        "NMEA: ${nmeaFixModeShort(telemetry.nmeaFixMode)}/${nmeaFixQualityShort(telemetry.nmeaFixQuality)}"
                    } else {
                        "NMEA: --"
                    }
                    val nmeaAccent = when {
                        telemetry.nmeaFixQuality == 0 -> palette.poor
                        telemetry.nmeaFixMode == 3 -> palette.good
                        telemetry.nmeaFixMode == 2 -> palette.fair
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    SummaryPill(text = nmeaText, accent = nmeaAccent)

                    val mpCount = telemetry.multipathDetectedCount
                    if (mpCount != null && mpCount > 0) {
                        SummaryPill(
                            text = stringResource(R.string.diag_pill_multipath, mpCount),
                            accent = palette.poor
                        )
                    }

                    if (telemetry.anomalyFlag.isNotEmpty()) {
                        SummaryPill(
                            text = stringResource(R.string.diag_pill_anomaly, telemetry.anomalyFlag),
                            accent = palette.poor
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    HorizontalDivider(color = palette.cardBorder)

                    // 1. Frequency Band (L1 / L5) & Constellations
                    DiagnosticSectionHeader(
                        title = stringResource(R.string.diag_section_band),
                        term = GlossaryTerm.FREQUENCY_BAND_L1_L5,
                        onShowGlossary = onShowGlossary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_l1_used),
                            value = telemetry.l1Used?.let { stringResource(R.string.diag_count_satellites_spaced, it) } ?: "--",
                            accentColor = if ((telemetry.l1Used ?: 0) > 0) palette.good else MaterialTheme.colorScheme.onSurfaceVariant,
                            term = GlossaryTerm.FREQUENCY_BAND_L1_L5,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_l1_used")
                        )
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_l5_used),
                            value = telemetry.l5Used?.let { stringResource(R.string.diag_count_satellites_spaced, it) } ?: "--",
                            accentColor = when {
                                telemetry.l5Used == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                telemetry.l5Used > 0 -> palette.excellent
                                else -> palette.fair
                            },
                            term = GlossaryTerm.FREQUENCY_BAND_L1_L5,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_l5_used")
                        )
                        DiagnosticTile(
                            label = "L5 C/N₀",
                            value = telemetry.l5AvgCn0DbHz?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                            accentColor = if (telemetry.l5AvgCn0DbHz != null) {
                                cn0QualityColor(telemetry.l5AvgCn0DbHz, palette)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            term = GlossaryTerm.FREQUENCY_BAND_L1_L5,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_l5_cn0")
                        )
                    }
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .glossaryLongPress(GlossaryTerm.FREQUENCY_BAND_L1_L5, onShowGlossary),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ConstellationCountChip("GPS", telemetry.gpsUsed, ConstellationGps)
                        ConstellationCountChip("QZSS", telemetry.qzssUsed, ConstellationQzss)
                        ConstellationCountChip("GLO", telemetry.glonassUsed, ConstellationGlonass)
                        ConstellationCountChip("GAL", telemetry.galileoUsed, ConstellationGalileo)
                        ConstellationCountChip("BDS", telemetry.beidouUsed, ConstellationBeidou)
                    }

                    HorizontalDivider(color = palette.cardBorder)

                    // 2. NMEA Fix Quality & Fix Mode
                    DiagnosticSectionHeader(
                        title = stringResource(R.string.diag_section_nmea),
                        term = GlossaryTerm.NMEA_FIX_QUALITY,
                        onShowGlossary = onShowGlossary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DiagnosticTile(
                            label = "Fix Quality (GGA)",
                            value = nmeaFixQualityLabel(telemetry.nmeaFixQuality),
                            accentColor = when (telemetry.nmeaFixQuality) {
                                null -> MaterialTheme.colorScheme.onSurfaceVariant
                                0 -> palette.poor
                                1 -> palette.good
                                2, 4, 5 -> palette.excellent
                                else -> palette.fair
                            },
                            term = GlossaryTerm.NMEA_FIX_QUALITY,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_nmea_quality")
                        )
                        DiagnosticTile(
                            label = "Fix Mode (GSA)",
                            value = nmeaFixModeLabel(telemetry.nmeaFixMode),
                            accentColor = when (telemetry.nmeaFixMode) {
                                null -> MaterialTheme.colorScheme.onSurfaceVariant
                                3 -> palette.excellent
                                2 -> palette.fair
                                else -> palette.poor
                            },
                            term = GlossaryTerm.NMEA_FIX_QUALITY,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_nmea_mode")
                        )
                    }

                    HorizontalDivider(color = palette.cardBorder)

                    // 3. Raw GNSS Measurements Anomalies
                    DiagnosticSectionHeader(
                        title = stringResource(R.string.diag_section_raw_obs),
                        term = GlossaryTerm.MULTIPATH,
                        onShowGlossary = onShowGlossary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val mp = telemetry.multipathDetectedCount
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_multipath),
                            value = mp?.let { stringResource(R.string.diag_count_satellites_spaced, it) } ?: "--",
                            accentColor = when {
                                mp == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                mp == 0 -> palette.excellent
                                mp <= 2 -> palette.fair
                                else -> palette.poor
                            },
                            term = GlossaryTerm.MULTIPATH,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_multipath")
                        )
                        val adr = telemetry.adrValidCount
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_adr_valid),
                            value = adr?.let { stringResource(R.string.diag_count_satellites_spaced, it) } ?: "--",
                            accentColor = when {
                                adr == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                adr >= 4 -> palette.excellent
                                adr > 0 -> palette.good
                                else -> palette.fair
                            },
                            term = GlossaryTerm.ADR_CARRIER_PHASE,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_adr_valid")
                        )
                        val clk = telemetry.hwClockDiscontinuityCount
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_hw_clock),
                            value = clk?.let { stringResource(R.string.diag_count_times, it) } ?: "--",
                            accentColor = if (clk != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            term = GlossaryTerm.HW_CLOCK_DISCONTINUITY,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_hw_clock")
                        )
                    }

                    HorizontalDivider(color = palette.cardBorder)

                    // 4. Raw GPS vs Fused Divergence
                    DiagnosticSectionHeader(
                        title = stringResource(R.string.diag_section_fused_diff),
                        term = GlossaryTerm.RAW_FUSED_DIFF,
                        onShowGlossary = onShowGlossary
                    )
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.medium)
                            .glossaryLongPress(GlossaryTerm.RAW_FUSED_DIFF, onShowGlossary)
                            .testTag("diag_raw_fused_diff"),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.diag_label_aligned_diff),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = formatMeters(telemetry.rawFusedDiffTimeAlignedMeters),
                                    style = TelemetryNumericSmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (telemetry.rawFusedDiffTimeAlignedMeters != null) {
                                        rawFusedDiffColor(telemetry.rawFusedDiffTimeAlignedMeters, palette)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.diag_label_raw_diff_time),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val timeDiffText = telemetry.rawFusedTimeDiffMs?.let {
                                    if (it >= 0L) "+${it}ms" else "${it}ms"
                                } ?: "--"
                                Text(
                                    text = "${formatMeters(telemetry.rawFusedDiffMeters)} / $timeDiffText",
                                    style = TelemetryNumericSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.diag_label_fused_coords),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val fusedCoord = if (telemetry.fusedLatitude != null && telemetry.fusedLongitude != null) {
                                    String.format(Locale.US, "%.6f, %.6f", telemetry.fusedLatitude, telemetry.fusedLongitude)
                                } else {
                                    "--"
                                }
                                Text(
                                    text = fusedCoord,
                                    style = TelemetryNumericSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = palette.cardBorder)

                    // 5. Fix Age (Freshness) & GnssStatus Age
                    DiagnosticSectionHeader(
                        title = stringResource(R.string.diag_section_fix_age),
                        term = GlossaryTerm.FIX_AGE,
                        onShowGlossary = onShowGlossary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_raw_age),
                            value = formatFixAgeMs(telemetry.rawFixAgeMs),
                            accentColor = if (telemetry.rawFixAgeMs != null) {
                                fixAgeColor(telemetry.rawFixAgeMs, palette)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            term = GlossaryTerm.FIX_AGE,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_raw_fix_age")
                        )
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_fused_age),
                            value = formatFixAgeMs(telemetry.fusedFixAgeMs),
                            accentColor = if (telemetry.fusedFixAgeMs != null) {
                                fixAgeColor(telemetry.fusedFixAgeMs, palette)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            term = GlossaryTerm.FIX_AGE,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_fused_fix_age")
                        )
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_status_age),
                            value = formatFixAgeMs(telemetry.gnssStatusAgeMs),
                            accentColor = if (telemetry.gnssStatusAgeMs != null) {
                                fixAgeColor(telemetry.gnssStatusAgeMs, palette)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            term = GlossaryTerm.FIX_AGE,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_gnss_status_age")
                        )
                    }

                    HorizontalDivider(color = palette.cardBorder)

                    // 6. Clock Quality, Low-Elevation, GST & Device Environment (v1.5)
                    DiagnosticSectionHeader(
                        title = stringResource(R.string.diag_section_clock_env),
                        term = GlossaryTerm.CLOCK_RAW_QUALITY,
                        onShowGlossary = onShowGlossary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_low_elev),
                            value = telemetry.lowElevUsedCount?.let { stringResource(R.string.diag_count_satellites_spaced, it) } ?: "--",
                            accentColor = when {
                                telemetry.lowElevUsedCount == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                telemetry.lowElevUsedCount == 0 -> palette.excellent
                                telemetry.lowElevUsedCount <= 3 -> palette.fair
                                else -> palette.poor
                            },
                            term = GlossaryTerm.CLOCK_RAW_QUALITY,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_low_elev")
                        )
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_clock_unc),
                            value = telemetry.clockBiasUncNs?.let {
                                if (it >= 1000.0) String.format(Locale.US, "%.0f", it)
                                else String.format(Locale.US, "%.1f", it)
                            } ?: "--",
                            accentColor = if (telemetry.clockBiasUncNs != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            term = GlossaryTerm.CLOCK_RAW_QUALITY,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_clock_bias_unc")
                        )
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_adr_anom),
                            value = if (telemetry.adrCycleSlipCount != null || telemetry.adrResetCount != null) {
                                "${telemetry.adrCycleSlipCount ?: 0}/${telemetry.adrResetCount ?: 0}"
                            } else {
                                "--"
                            },
                            accentColor = when {
                                telemetry.adrCycleSlipCount == null && telemetry.adrResetCount == null -> MaterialTheme.colorScheme.onSurfaceVariant
                                (telemetry.adrCycleSlipCount ?: 0) + (telemetry.adrResetCount ?: 0) == 0 -> palette.excellent
                                else -> palette.fair
                            },
                            term = GlossaryTerm.CLOCK_RAW_QUALITY,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_adr_anomalies")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DiagnosticTile(
                            label = "GST RMS",
                            value = telemetry.gstRmsMeters?.let { String.format(Locale.US, "%.2fm", it) } ?: "--",
                            accentColor = if (telemetry.gstRmsMeters != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            term = GlossaryTerm.NMEA_GST,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_gst_rms")
                        )
                        val powerLabel = when (telemetry.isCharging) {
                            1 -> stringResource(R.string.diag_power_charging)
                            0 -> stringResource(R.string.diag_power_discharging)
                            else -> "--"
                        }
                        val chargeTempText = buildString {
                            append(powerLabel)
                            telemetry.batteryTempC?.let {
                                append(String.format(Locale.US, " %.1f°C", it))
                            }
                        }
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_power_temp),
                            value = chargeTempText,
                            accentColor = if ((telemetry.batteryTempC ?: 0f) >= 42f) palette.poor else MaterialTheme.colorScheme.onSurface,
                            term = GlossaryTerm.DEVICE_ENV_ANOMALY,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_power_temp")
                        )
                        DiagnosticTile(
                            label = stringResource(R.string.diag_tile_accel_std),
                            value = telemetry.accelStd?.let { String.format(Locale.US, "%.2f", it) } ?: "--",
                            accentColor = if (telemetry.accelStd != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            term = GlossaryTerm.DEVICE_ENV_ANOMALY,
                            onShowGlossary = onShowGlossary,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("diag_accel_std")
                        )
                    }

                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LongPressHintRow(modifier = Modifier.weight(1f))
                        if (onOpenDiagnosticsGraph != null) {
                            TextButton(
                                onClick = onOpenDiagnosticsGraph,
                                modifier = Modifier.testTag("diag_open_graph_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ShowChart,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(R.string.diag_open_graph),
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(start = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryPill(
    text: String,
    accent: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))
    ) {
        Text(
            text = text,
            style = TelemetryNumericSmall,
            color = accent,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

@Composable
private fun DiagnosticSectionHeader(
    title: String,
    term: GlossaryTerm,
    onShowGlossary: (GlossaryTerm) -> Unit
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .clip(MaterialTheme.shapes.extraSmall)
            .glossaryLongPress(term, onShowGlossary)
            .padding(vertical = 2.dp)
    )
}

@Composable
private fun DiagnosticTile(
    label: String,
    value: String,
    accentColor: Color,
    term: GlossaryTerm,
    onShowGlossary: (GlossaryTerm) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .glossaryLongPress(term, onShowGlossary),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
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
                style = TelemetryNumericSmall.copy(fontWeight = FontWeight.Bold),
                color = accentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ConstellationCountChip(
    name: String,
    count: Int,
    dotColor: Color
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(if (count > 0) dotColor else dotColor.copy(alpha = 0.3f))
            )
            Text(
                text = "$name $count",
                style = TelemetryNumericSmall,
                color = if (count > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
