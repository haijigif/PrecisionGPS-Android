package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddToDrive
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.export.CsvExportDestination
import com.example.data.export.CsvExportHelper
import com.example.data.local.SessionExportBundle
import com.example.ui.theme.LocalTelemetryPalette
import com.example.ui.theme.TelemetryNumericSmall

private enum class ExportDatasetType {
    MAIN,
    ANOMALY_SATS
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CsvExportBottomSheet(
    bundle: SessionExportBundle,
    isGoogleDriveAvailable: Boolean,
    onSelectDestination: (CsvExportDestination, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val palette = LocalTelemetryPalette.current
    val hasAnomalyCsv = bundle.anomalyCsvContent != null

    var selectedDataset by rememberSaveable(bundle.mainFileName) {
        mutableStateOf(ExportDatasetType.MAIN)
    }

    val effectiveDataset = if (selectedDataset == ExportDatasetType.ANOMALY_SATS && hasAnomalyCsv) {
        ExportDatasetType.ANOMALY_SATS
    } else {
        ExportDatasetType.MAIN
    }

    val activeFileName = CsvExportHelper.sanitizeExportFileName(
        if (effectiveDataset == ExportDatasetType.ANOMALY_SATS) bundle.anomalyFileName else bundle.mainFileName
    )
    val activeCsvContent = if (effectiveDataset == ExportDatasetType.ANOMALY_SATS) {
        bundle.anomalyCsvContent ?: bundle.mainCsvContent
    } else {
        bundle.mainCsvContent
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.csv_export_sheet_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = activeFileName,
                    style = TelemetryNumericSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Dataset selector: Main log CSV vs Anomaly-only full satellite snapshot CSV
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("export_dataset_selector")
                ) {
                    SegmentedButton(
                        selected = effectiveDataset == ExportDatasetType.MAIN,
                        onClick = { selectedDataset = ExportDatasetType.MAIN },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                        modifier = Modifier.testTag("export_dataset_main")
                    ) {
                        Text(
                            text = stringResource(R.string.csv_dataset_main),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    SegmentedButton(
                        selected = effectiveDataset == ExportDatasetType.ANOMALY_SATS,
                        onClick = {
                            if (hasAnomalyCsv) {
                                selectedDataset = ExportDatasetType.ANOMALY_SATS
                            }
                        },
                        enabled = hasAnomalyCsv,
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                        modifier = Modifier.testTag("export_dataset_anomaly")
                    ) {
                        val anomalyLabel = if (bundle.anomalyEventCount > 0) {
                            "${stringResource(R.string.csv_dataset_anomaly_sats)} (${bundle.anomalyEventCount})"
                        } else {
                            stringResource(R.string.csv_dataset_anomaly_sats)
                        }
                        Text(
                            text = anomalyLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (!hasAnomalyCsv) {
                    Text(
                        text = stringResource(R.string.csv_dataset_anomaly_none),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else if (effectiveDataset == ExportDatasetType.ANOMALY_SATS) {
                    Text(
                        text = "異常検知 ${bundle.anomalyEventCount}回 / 全衛星明細 ${bundle.anomalyRowCount}行",
                        style = TelemetryNumericSmall,
                        color = palette.fair
                    )
                }
            }

            ExportDestinationOptionCard(
                icon = Icons.Filled.AddToDrive,
                iconTint = palette.excellent,
                title = stringResource(R.string.csv_export_google_drive_title),
                description = if (isGoogleDriveAvailable) {
                    stringResource(R.string.csv_export_google_drive_desc)
                } else {
                    stringResource(R.string.csv_export_google_drive_fallback_desc)
                },
                highlighted = true,
                onClick = {
                    onSelectDestination(
                        CsvExportDestination.GOOGLE_DRIVE,
                        activeFileName,
                        activeCsvContent
                    )
                },
                modifier = Modifier.testTag("export_dest_google_drive")
            )

            ExportDestinationOptionCard(
                icon = Icons.Filled.FolderOpen,
                iconTint = MaterialTheme.colorScheme.primary,
                title = stringResource(R.string.csv_export_device_title),
                description = stringResource(R.string.csv_export_device_desc),
                highlighted = false,
                onClick = {
                    onSelectDestination(
                        CsvExportDestination.DEVICE_STORAGE_SAF,
                        activeFileName,
                        activeCsvContent
                    )
                },
                modifier = Modifier.testTag("export_dest_saf_picker")
            )

            ExportDestinationOptionCard(
                icon = Icons.Filled.Share,
                iconTint = palette.fair,
                title = stringResource(R.string.csv_export_share_title),
                description = stringResource(R.string.csv_export_share_desc),
                highlighted = false,
                onClick = {
                    onSelectDestination(
                        CsvExportDestination.SHARE_SHEET,
                        activeFileName,
                        activeCsvContent
                    )
                },
                modifier = Modifier.testTag("export_dest_share")
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ExportDestinationOptionCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = if (highlighted) {
            iconTint.copy(alpha = 0.10f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) iconTint.copy(alpha = 0.45f) else palette.cardBorder
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = iconTint.copy(alpha = 0.16f),
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
