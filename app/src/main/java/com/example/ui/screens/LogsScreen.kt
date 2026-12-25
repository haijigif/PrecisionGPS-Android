package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MeasurementSession
import com.example.ui.components.formatCn0
import com.example.ui.components.formatDop
import com.example.ui.components.formatMeters
import com.example.ui.components.formatShortDuration
import com.example.ui.theme.LocalTelemetryPalette
import com.example.ui.theme.TelemetryNumericSmall
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LogsScreen(
    sessions: List<MeasurementSession>,
    activeRecordingSessionId: Long?,
    onOpenInGraph: (Long) -> Unit,
    onExportCsv: (Long) -> Unit,
    onRenameSession: (Long, String, String) -> Unit,
    onDeleteSession: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    var editingSession by remember { mutableStateOf<MeasurementSession?>(null) }
    var deletingSession by remember { mutableStateOf<MeasurementSession?>(null) }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        if (sessions.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .padding(32.dp)
                    .align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(48.dp)
                )
                Text(
                    text = stringResource(R.string.logs_empty_title),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = stringResource(R.string.logs_empty_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(sessions, key = { it.id }) { session ->
                    SessionLogCard(
                        session = session,
                        isRecording = session.id == activeRecordingSessionId,
                        onOpenInGraph = { onOpenInGraph(session.id) },
                        onExportCsv = { onExportCsv(session.id) },
                        onEdit = { editingSession = session },
                        onDelete = { deletingSession = session }
                    )
                }
                item(key = "logs_bottom_spacer") {
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    editingSession?.let { target ->
        var titleInput by remember(target.id) { mutableStateOf(target.title) }
        var notesInput by remember(target.id) { mutableStateOf(target.notes) }
        AlertDialog(
            onDismissRequest = { editingSession = null },
            title = { Text(stringResource(R.string.dialog_rename_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text(stringResource(R.string.field_session_title)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rename_title_input")
                    )
                    OutlinedTextField(
                        value = notesInput,
                        onValueChange = { notesInput = it },
                        label = { Text(stringResource(R.string.field_session_notes)) },
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("rename_notes_input")
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameSession(target.id, titleInput, notesInput)
                        editingSession = null
                    },
                    modifier = Modifier.testTag("confirm_rename_button")
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { editingSession = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    deletingSession?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingSession = null },
            title = { Text(stringResource(R.string.dialog_delete_title)) },
            text = { Text(stringResource(R.string.dialog_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteSession(target.id)
                        deletingSession = null
                    },
                    modifier = Modifier.testTag("confirm_delete_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_delete),
                        color = palette.poor
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingSession = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun SessionLogCard(
    session: MeasurementSession,
    isRecording: Boolean,
    onOpenInGraph: () -> Unit,
    onExportCsv: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val palette = LocalTelemetryPalette.current
    val dateLabel = remember(session.startedAt) {
        SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.US).format(Date(session.startedAt))
    }
    val durationMs = ((session.endedAt ?: System.currentTimeMillis()) - session.startedAt).coerceAtLeast(0L)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenInGraph)
            .testTag("session_card_${session.id}"),
        shape = MaterialTheme.shapes.large,
        border = BorderStroke(
            width = 1.dp,
            color = if (isRecording) palette.recordingPulse else palette.cardBorder
        ),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = session.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isRecording) {
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = MaterialTheme.shapes.extraSmall,
                                color = palette.recordingPulse.copy(alpha = 0.2f)
                            ) {
                                Text(
                                    text = stringResource(R.string.status_recording),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.recordingPulse,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Text(
                        text = stringResource(
                            R.string.logs_card_meta,
                            dateLabel,
                            session.sampleCount,
                            formatShortDuration(durationMs)
                        ),
                        style = TelemetryNumericSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = onEdit, modifier = Modifier.testTag("edit_session_${session.id}")) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.action_rename),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.testTag("delete_session_${session.id}")) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (session.notes.isNotBlank()) {
                Text(
                    text = session.notes,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MiniStatChip(stringResource(R.string.metric_min), formatMeters(session.minAccuracyMeters), palette.excellent, Modifier.weight(1f))
                MiniStatChip(stringResource(R.string.metric_avg), formatMeters(session.avgAccuracyMeters), palette.good, Modifier.weight(1f))
                MiniStatChip("R95", formatMeters(session.r95Meters), palette.fair, Modifier.weight(1f))
                MiniStatChip(stringResource(R.string.metric_max), formatMeters(session.maxAccuracyMeters), palette.poor, Modifier.weight(1f))
            }

            if (session.avgCn0DbHz != null || session.avgHdop != null) {
                Text(
                    text = stringResource(
                        R.string.logs_card_signal_summary,
                        formatCn0(session.avgCn0DbHz),
                        formatDop(session.avgHdop)
                    ),
                    style = TelemetryNumericSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = onOpenInGraph,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("open_graph_${session.id}")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ShowChart,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = stringResource(R.string.action_view_graph))
                }
                FilledTonalButton(
                    onClick = onExportCsv,
                    modifier = Modifier.testTag("export_csv_${session.id}")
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
}

@Composable
private fun MiniStatChip(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = TelemetryNumericSmall,
                color = accent,
                maxLines = 1
            )
        }
    }
}
