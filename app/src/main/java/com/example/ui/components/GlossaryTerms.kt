package com.example.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R

enum class GlossaryTerm(
    @StringRes val titleRes: Int,
    val subtitle: String,
    @StringRes val descriptionRes: Int,
    @StringRes val benchmarkRes: Int
) {
    HORIZONTAL_ACCURACY(
        titleRes = R.string.glossary_horizontal_accuracy_title,
        subtitle = "Horizontal Accuracy",
        descriptionRes = R.string.glossary_horizontal_accuracy_desc,
        benchmarkRes = R.string.glossary_horizontal_accuracy_bench
    ),
    VERTICAL_ACCURACY(
        titleRes = R.string.glossary_vertical_accuracy_title,
        subtitle = "Vertical Accuracy",
        descriptionRes = R.string.glossary_vertical_accuracy_desc,
        benchmarkRes = R.string.glossary_vertical_accuracy_bench
    ),
    CN0(
        titleRes = R.string.glossary_cn0_title,
        subtitle = "Carrier-to-Noise Density Ratio (dB-Hz)",
        descriptionRes = R.string.glossary_cn0_desc,
        benchmarkRes = R.string.glossary_cn0_bench
    ),
    DOP(
        titleRes = R.string.glossary_dop_title,
        subtitle = "Dilution of Precision",
        descriptionRes = R.string.glossary_dop_desc,
        benchmarkRes = R.string.glossary_dop_bench
    ),
    HDOP(
        titleRes = R.string.glossary_hdop_title,
        subtitle = "Horizontal DOP",
        descriptionRes = R.string.glossary_hdop_desc,
        benchmarkRes = R.string.glossary_hdop_bench
    ),
    VDOP(
        titleRes = R.string.glossary_vdop_title,
        subtitle = "Vertical DOP",
        descriptionRes = R.string.glossary_vdop_desc,
        benchmarkRes = R.string.glossary_vdop_bench
    ),
    PDOP(
        titleRes = R.string.glossary_pdop_title,
        subtitle = "Position DOP",
        descriptionRes = R.string.glossary_pdop_desc,
        benchmarkRes = R.string.glossary_pdop_bench
    ),
    SATELLITES(
        titleRes = R.string.glossary_satellites_title,
        subtitle = "Satellites Used / In View",
        descriptionRes = R.string.glossary_satellites_desc,
        benchmarkRes = R.string.glossary_satellites_bench
    ),
    RAW_GPS_VS_FUSED(
        titleRes = R.string.glossary_raw_vs_fused_title,
        subtitle = "Raw GNSS vs Fused Location Provider",
        descriptionRes = R.string.glossary_raw_vs_fused_desc,
        benchmarkRes = R.string.glossary_raw_vs_fused_bench
    ),
    CEP50(
        titleRes = R.string.glossary_cep50_title,
        subtitle = "Circular Error Probable (50%)",
        descriptionRes = R.string.glossary_cep50_desc,
        benchmarkRes = R.string.glossary_cep50_bench
    ),
    R95(
        titleRes = R.string.glossary_r95_title,
        subtitle = "95th Percentile Accuracy",
        descriptionRes = R.string.glossary_r95_desc,
        benchmarkRes = R.string.glossary_r95_bench
    ),
    FREQUENCY_BAND_L1_L5(
        titleRes = R.string.glossary_band_l1_l5_title,
        subtitle = "Dual-Frequency GNSS & Constellations",
        descriptionRes = R.string.glossary_band_l1_l5_desc,
        benchmarkRes = R.string.glossary_band_l1_l5_bench
    ),
    NMEA_FIX_QUALITY(
        titleRes = R.string.glossary_nmea_title,
        subtitle = "GGA Fix Quality & GSA Fix Mode",
        descriptionRes = R.string.glossary_nmea_desc,
        benchmarkRes = R.string.glossary_nmea_bench
    ),
    MULTIPATH(
        titleRes = R.string.glossary_multipath_title,
        subtitle = "Multipath Indicator Detected",
        descriptionRes = R.string.glossary_multipath_desc,
        benchmarkRes = R.string.glossary_multipath_bench
    ),
    ADR_CARRIER_PHASE(
        titleRes = R.string.glossary_adr_title,
        subtitle = "Accumulated Delta Range State Valid",
        descriptionRes = R.string.glossary_adr_desc,
        benchmarkRes = R.string.glossary_adr_bench
    ),
    HW_CLOCK_DISCONTINUITY(
        titleRes = R.string.glossary_hw_clock_title,
        subtitle = "Hardware Clock Discontinuity Count",
        descriptionRes = R.string.glossary_hw_clock_desc,
        benchmarkRes = R.string.glossary_hw_clock_bench
    ),
    RAW_FUSED_DIFF(
        titleRes = R.string.glossary_raw_fused_diff_title,
        subtitle = "Time-Aligned Raw GNSS to Fused Divergence",
        descriptionRes = R.string.glossary_raw_fused_diff_desc,
        benchmarkRes = R.string.glossary_raw_fused_diff_bench
    ),
    FIX_AGE(
        titleRes = R.string.glossary_fix_age_title,
        subtitle = "Location & GnssStatus Freshness (ms)",
        descriptionRes = R.string.glossary_fix_age_desc,
        benchmarkRes = R.string.glossary_fix_age_bench
    ),
    CLOCK_RAW_QUALITY(
        titleRes = R.string.glossary_clock_raw_title,
        subtitle = "Clock Bias/Drift Unc, ADR Cycle Slip/Reset, Low-Elev SVs",
        descriptionRes = R.string.glossary_clock_raw_desc,
        benchmarkRes = R.string.glossary_clock_raw_bench
    ),
    NMEA_GST(
        titleRes = R.string.glossary_nmea_gst_title,
        subtitle = "GNSS Pseudorange Error Statistics",
        descriptionRes = R.string.glossary_nmea_gst_desc,
        benchmarkRes = R.string.glossary_nmea_gst_bench
    ),
    DEVICE_ENV_ANOMALY(
        titleRes = R.string.glossary_device_env_title,
        subtitle = "Charging, Battery Temp, Vibration & Anomaly Flag",
        descriptionRes = R.string.glossary_device_env_desc,
        benchmarkRes = R.string.glossary_device_env_bench
    )
}

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.glossaryLongPress(
    term: GlossaryTerm,
    onShowGlossary: (GlossaryTerm) -> Unit
): Modifier = composed {
    val haptic = LocalHapticFeedback.current
    this.combinedClickable(
        onClick = {},
        onLongClick = {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            onShowGlossary(term)
        }
    )
}

@Composable
fun GlossaryExplanationDialog(
    term: GlossaryTerm,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Outlined.HelpOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(term.titleRes),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = term.subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(term.descriptionRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = stringResource(term.benchmarkRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("glossary_dialog_close")
            ) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
fun LongPressHintRow(
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = Icons.Outlined.HelpOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = stringResource(R.string.glossary_long_press_hint),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
