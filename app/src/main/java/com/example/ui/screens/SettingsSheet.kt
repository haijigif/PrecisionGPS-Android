package com.example.ui.screens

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.DeveloperMode
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.R
import com.example.data.local.MeasurementPreferences
import com.example.ui.theme.LocalTelemetryPalette
import com.example.ui.theme.TelemetryNumericSmall
import com.example.util.AppLanguage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    preferences: MeasurementPreferences,
    locationAccuracyOn: Int?,
    onSelectRawGpsOnly: (Boolean) -> Unit,
    onToggleKeepScreenOn: (Boolean) -> Unit,
    onSelectIntervalMs: (Long) -> Unit,
    onSelectThresholdMeters: (Float) -> Unit,
    onSelectDarkTheme: (Boolean) -> Unit,
    onSelectAppLanguage: (AppLanguage) -> Unit,
    onOpenLocationAccuracySettings: () -> Unit,
    onOpenDeveloperOptions: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalTelemetryPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Location Source Mode (Raw GPS vs Fused)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_source_mode),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = preferences.rawGpsOnly,
                        onClick = { onSelectRawGpsOnly(true) },
                        label = { Text(stringResource(R.string.source_mode_raw_gps)) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_source_raw_gps")
                    )
                    FilterChip(
                        selected = !preferences.rawGpsOnly,
                        onClick = { onSelectRawGpsOnly(false) },
                        label = { Text(stringResource(R.string.source_mode_fused)) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("settings_source_fused")
                    )
                }
            }

            // Sampling Interval
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_interval),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        500L to stringResource(R.string.interval_seconds_decimal, 0.5f),
                        1000L to stringResource(R.string.interval_seconds_int, 1),
                        2000L to stringResource(R.string.interval_seconds_int, 2),
                        5000L to stringResource(R.string.interval_seconds_int, 5)
                    ).forEach { (ms, label) ->
                        FilterChip(
                            selected = preferences.samplingIntervalMs == ms,
                            onClick = { onSelectIntervalMs(ms) },
                            label = { Text(label) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("interval_chip_$ms")
                        )
                    }
                }
            }

            // Target Threshold Line
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_threshold),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(5f, 10f, 15f, 30f).forEach { threshold ->
                        FilterChip(
                            selected = preferences.targetThresholdMeters == threshold,
                            onClick = { onSelectThresholdMeters(threshold) },
                            label = { Text("${threshold.toInt()}m") },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("threshold_chip_${threshold.toInt()}")
                        )
                    }
                }
            }

            // Theme Mode
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_theme),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = preferences.isDarkTheme,
                        onClick = { onSelectDarkTheme(true) },
                        label = { Text(stringResource(R.string.theme_dark)) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("theme_dark_chip")
                    )
                    FilterChip(
                        selected = !preferences.isDarkTheme,
                        onClick = { onSelectDarkTheme(false) },
                        label = { Text(stringResource(R.string.theme_light)) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("theme_light_chip")
                    )
                }
            }

            // Display Language
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_language),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = preferences.appLanguage == AppLanguage.SYSTEM,
                        onClick = { onSelectAppLanguage(AppLanguage.SYSTEM) },
                        label = { Text(stringResource(R.string.language_system), maxLines = 1) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("language_chip_system")
                    )
                    FilterChip(
                        selected = preferences.appLanguage == AppLanguage.JAPANESE,
                        onClick = { onSelectAppLanguage(AppLanguage.JAPANESE) },
                        label = { Text(stringResource(R.string.language_japanese), maxLines = 1) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("language_chip_ja")
                    )
                    FilterChip(
                        selected = preferences.appLanguage == AppLanguage.ENGLISH,
                        onClick = { onSelectAppLanguage(AppLanguage.ENGLISH) },
                        label = { Text(stringResource(R.string.language_english), maxLines = 1) },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("language_chip_en")
                    )
                }
            }

            // Keep Screen On Switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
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
                Switch(
                    checked = preferences.keepScreenOn,
                    onCheckedChange = onToggleKeepScreenOn,
                    modifier = Modifier.testTag("settings_keep_screen_on_switch")
                )
            }

            HorizontalDivider(color = palette.cardBorder)

            // Android System GNSS & Location Settings Shortcuts (v1.6)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.settings_system_section),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val (statusText, statusColor) = when (locationAccuracyOn) {
                    1 -> stringResource(R.string.location_accuracy_on) to palette.excellent
                    0 -> stringResource(R.string.location_accuracy_off) to palette.fair
                    else -> stringResource(R.string.location_accuracy_unknown) to MaterialTheme.colorScheme.onSurfaceVariant
                }

                SystemShortcutCard(
                    icon = Icons.Filled.MyLocation,
                    iconTint = MaterialTheme.colorScheme.primary,
                    title = stringResource(R.string.settings_location_accuracy_title),
                    description = stringResource(R.string.settings_location_accuracy_desc),
                    badgeText = statusText,
                    badgeColor = statusColor,
                    onClick = onOpenLocationAccuracySettings,
                    modifier = Modifier.testTag("settings_shortcut_location_accuracy")
                )

                SystemShortcutCard(
                    icon = Icons.Filled.DeveloperMode,
                    iconTint = palette.good,
                    title = stringResource(R.string.settings_dev_options_title),
                    description = stringResource(R.string.settings_dev_options_desc),
                    badgeText = null,
                    badgeColor = MaterialTheme.colorScheme.primary,
                    onClick = onOpenDeveloperOptions,
                    modifier = Modifier.testTag("settings_shortcut_dev_options")
                )
            }

            HorizontalDivider(color = palette.cardBorder)

            // App Version Info
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = stringResource(R.string.settings_version_label),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = TelemetryNumericSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                                .testTag("settings_version_badge")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SystemShortcutCard(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    description: String,
    badgeText: String?,
    badgeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalTelemetryPalette.current
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, palette.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = iconTint.copy(alpha = 0.14f),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (badgeText != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = badgeColor.copy(alpha = 0.16f),
                            border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Text(
                    text = description,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
