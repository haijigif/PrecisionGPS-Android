package com.example.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.GpsNotFixed
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.data.export.CsvExportDestination
import com.example.data.export.CsvExportHelper
import com.example.data.local.SessionExportBundle
import com.example.ui.components.CsvExportBottomSheet
import com.example.ui.components.ExportDatasetMode
import com.example.ui.components.GlossaryExplanationDialog
import com.example.ui.components.GlossaryTerm
import com.example.ui.screens.GraphMode
import com.example.ui.screens.GraphScreen
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.MeasureScreen
import com.example.ui.screens.SettingsBottomSheet
import com.example.ui.theme.GpsPrecisionTheme
import com.example.ui.theme.TelemetryNumericSmall
import com.example.ui.viewmodel.GpsViewModel
import com.example.ui.viewmodel.RecordingStatus
import com.example.util.AppLocaleHelper
import com.example.util.SettingsLaunchResult
import com.example.util.SystemSettingsNavigator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AppDestination(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
) {
    MEASURE(R.string.nav_measure, Icons.Filled.GpsFixed, Icons.Outlined.GpsNotFixed, "nav_measure"),
    GRAPH(R.string.nav_graph, Icons.AutoMirrored.Filled.ShowChart, Icons.AutoMirrored.Outlined.ShowChart, "nav_graph"),
    LOGS(R.string.nav_logs, Icons.Filled.History, Icons.Outlined.History, "nav_logs")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GpsPrecisionApp(
    viewModel: GpsViewModel
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val hasPermission by viewModel.hasLocationPermission.collectAsStateWithLifecycle()
    val isGpsEnabled by viewModel.isGpsEnabled.collectAsStateWithLifecycle()
    val locationAccuracyOn by viewModel.locationAccuracyOn.collectAsStateWithLifecycle()
    val liveTelemetry by viewModel.liveTelemetry.collectAsStateWithLifecycle()
    val livePreviewPoints by viewModel.livePreviewPoints.collectAsStateWithLifecycle()
    val recordingState by viewModel.recordingState.collectAsStateWithLifecycle()
    val sessions by viewModel.sessions.collectAsStateWithLifecycle()
    val graphState by viewModel.graphUiState.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(AppDestination.MEASURE) }
    var requestedGraphMode by remember { mutableStateOf<GraphMode?>(null) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var activeGlossaryTerm by remember { mutableStateOf<GlossaryTerm?>(null) }
    var pendingSafBytes by remember { mutableStateOf<ByteArray?>(null) }
    var exportSheetBundle by remember { mutableStateOf<SessionExportBundle?>(null) }

    val csvExportSuccessMsg = stringResource(R.string.export_file_saved)
    val csvExportFailedMsg = stringResource(R.string.csv_export_failed)
    val csvDriveLaunchedMsg = stringResource(R.string.csv_export_drive_launched)
    val csvDriveUnavailableMsg = stringResource(R.string.csv_export_drive_unavailable)
    val csvShareLaunchedMsg = stringResource(R.string.csv_export_share_launched)
    val csvShareTitle = stringResource(R.string.csv_export_share_title)
    val locationAccuracyFallbackMsg = stringResource(R.string.settings_location_accuracy_fallback_msg)
    val devOptionsFallbackMsg = stringResource(R.string.settings_dev_options_fallback_msg)
    val settingsLaunchFailedMsg = stringResource(R.string.settings_launch_failed_msg)
    val logSavedMsg = stringResource(R.string.snackbar_log_saved)
    val logSaveCancelledMsg = stringResource(R.string.snackbar_log_save_cancelled)

    LaunchedEffect(preferences.isDarkTheme) {
        val activity = context as? androidx.activity.ComponentActivity ?: return@LaunchedEffect
        val style = if (preferences.isDarkTheme) {
            androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            androidx.activity.SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        }
        activity.enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    // Keep screen awake ONLY while viewing the main MeasureScreen and toggle is ON
    val shouldKeepScreenOn = preferences.keepScreenOn && currentTab == AppDestination.MEASURE
    DisposableEffect(shouldKeepScreenOn) {
        val window = (context as? androidx.activity.ComponentActivity)?.window
        if (shouldKeepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    fun checkLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = (results[Manifest.permission.ACCESS_FINE_LOCATION] == true) ||
            (results[Manifest.permission.ACCESS_COARSE_LOCATION] == true)
        viewModel.onPermissionStatusChanged(granted)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Foreground recording continues regardless; notification displays when granted
    }

    fun writePendingSafUri(uri: Uri?) {
        val bytes = pendingSafBytes
        pendingSafBytes = null
        if (uri != null && bytes != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(bytes)
                        }
                    }.isSuccess
                }
                snackbarHostState.showSnackbar(if (ok) csvExportSuccessMsg else csvExportFailedMsg)
            }
        }
    }

    val createCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(CsvExportHelper.MIME_CSV)
    ) { uri -> writePendingSafUri(uri) }

    val createZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(CsvExportHelper.MIME_ZIP)
    ) { uri -> writePendingSafUri(uri) }

    // Check permission and sync per-app language on initial launch and whenever returning from system settings
    LaunchedEffect(Unit) {
        viewModel.onPermissionStatusChanged(checkLocationPermission())
        viewModel.syncAppLanguageFromSystem(AppLocaleHelper.getEffectiveLanguage(context))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.onPermissionStatusChanged(checkLocationPermission())
                viewModel.syncAppLanguageFromSystem(AppLocaleHelper.getEffectiveLanguage(context))
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Back press on secondary tabs returns to Measure tab
    BackHandler(enabled = currentTab != AppDestination.MEASURE) {
        currentTab = AppDestination.MEASURE
    }

    fun triggerCsvExport(sessionId: Long) {
        scope.launch {
            val bundle = viewModel.prepareExportBundle(sessionId)
            if (bundle != null) {
                exportSheetBundle = bundle
            } else {
                snackbarHostState.showSnackbar(csvExportFailedMsg)
            }
        }
    }

    fun executeSessionExport(
        destination: CsvExportDestination,
        mode: ExportDatasetMode,
        bundle: SessionExportBundle
    ) {
        scope.launch {
            val payloadResult = withContext(Dispatchers.IO) {
                runCatching {
                    when (mode) {
                        ExportDatasetMode.BULK_ZIP -> {
                            val safeName = CsvExportHelper.sanitizeZipFileName(bundle.zipFileName)
                            val zipBytes = CsvExportHelper.buildSessionZipBytes(
                                mainFileName = bundle.mainFileName,
                                mainCsvContent = bundle.mainCsvContent,
                                anomalyFileName = bundle.anomalyFileName,
                                anomalyCsvContent = bundle.anomalyCsvContent
                            )
                            Triple(safeName, CsvExportHelper.MIME_ZIP, zipBytes)
                        }

                        ExportDatasetMode.MAIN_CSV -> {
                            val safeName = CsvExportHelper.sanitizeExportFileName(bundle.mainFileName)
                            Triple(safeName, CsvExportHelper.MIME_CSV, bundle.mainCsvContent.toByteArray(Charsets.UTF_8))
                        }

                        ExportDatasetMode.ANOMALY_CSV -> {
                            val content = bundle.anomalyCsvContent ?: bundle.mainCsvContent
                            val rawName = if (bundle.anomalyCsvContent != null) bundle.anomalyFileName else bundle.mainFileName
                            val safeName = CsvExportHelper.sanitizeExportFileName(rawName)
                            Triple(safeName, CsvExportHelper.MIME_CSV, content.toByteArray(Charsets.UTF_8))
                        }
                    }
                }
            }

            val payload = payloadResult.onFailure {
                Log.e("CsvExport", "Failed to build export payload", it)
            }.getOrNull()
            if (payload == null) {
                snackbarHostState.showSnackbar(csvExportFailedMsg)
                return@launch
            }
            val (safeName, mimeType, bytes) = payload

            when (destination) {
                CsvExportDestination.DEVICE_STORAGE_SAF -> {
                    pendingSafBytes = bytes
                    if (mimeType == CsvExportHelper.MIME_ZIP) {
                        createZipLauncher.launch(safeName)
                    } else {
                        createCsvLauncher.launch(safeName)
                    }
                }

                CsvExportDestination.GOOGLE_DRIVE -> {
                    val uri = withContext(Dispatchers.IO) {
                        runCatching {
                            CsvExportHelper.writeBytesToShareableUri(context, safeName, bytes)
                        }
                    }.onFailure {
                        Log.e("CsvExport", "Failed to write temporary file for Google Drive", it)
                    }.getOrNull()
                    if (uri == null) {
                        snackbarHostState.showSnackbar(csvExportFailedMsg)
                        return@launch
                    }
                    val driveAvailable = CsvExportHelper.isGoogleDriveAppInstalled(context)
                    if (driveAvailable) {
                        val launchResult = runCatching {
                            context.startActivity(
                                CsvExportHelper.createGoogleDriveUploadIntent(context, uri, safeName, mimeType)
                            )
                        }
                        if (launchResult.isSuccess) {
                            snackbarHostState.showSnackbar(csvDriveLaunchedMsg)
                            return@launch
                        } else {
                            Log.w("CsvExport", "Direct Google Drive launch failed, falling back to chooser", launchResult.exceptionOrNull())
                        }
                    }
                    val fallbackResult = runCatching {
                        context.startActivity(
                            CsvExportHelper.createSystemShareIntent(context, uri, safeName, csvShareTitle, mimeType)
                        )
                    }.onFailure {
                        Log.e("CsvExport", "Share fallback launch failed", it)
                    }
                    snackbarHostState.showSnackbar(
                        if (fallbackResult.isSuccess) csvDriveUnavailableMsg else csvExportFailedMsg
                    )
                }

                CsvExportDestination.SHARE_SHEET -> {
                    val uri = withContext(Dispatchers.IO) {
                        runCatching {
                            CsvExportHelper.writeBytesToShareableUri(context, safeName, bytes)
                        }
                    }.onFailure {
                        Log.e("CsvExport", "Failed to write temporary file for Share", it)
                    }.getOrNull()
                    if (uri == null) {
                        snackbarHostState.showSnackbar(csvExportFailedMsg)
                        return@launch
                    }
                    val launchResult = runCatching {
                        context.startActivity(
                            CsvExportHelper.createSystemShareIntent(context, uri, safeName, csvShareTitle, mimeType)
                        )
                    }.onFailure {
                        Log.e("CsvExport", "System share sheet launch failed", it)
                    }
                    snackbarHostState.showSnackbar(
                        if (launchResult.isSuccess) csvShareLaunchedMsg else csvExportFailedMsg
                    )
                }
            }
        }
    }

    GpsPrecisionTheme(darkTheme = preferences.isDarkTheme) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = stringResource(R.string.app_name),
                                    style = MaterialTheme.typography.titleLarge
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Surface(
                                    shape = MaterialTheme.shapes.extraSmall,
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "v${BuildConfig.VERSION_NAME}",
                                        style = TelemetryNumericSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                            .testTag("topbar_version_badge")
                                    )
                                }
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { viewModel.toggleTheme() },
                                modifier = Modifier.testTag("toggle_theme_button")
                            ) {
                                Icon(
                                    imageVector = if (preferences.isDarkTheme) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                                    contentDescription = stringResource(R.string.cd_toggle_theme)
                                )
                            }
                            IconButton(
                                onClick = { showSettingsSheet = true },
                                modifier = Modifier.testTag("open_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Tune,
                                    contentDescription = stringResource(R.string.cd_open_settings)
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )
                },
                bottomBar = {
                    if (!useNavRail) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            AppDestination.entries.forEach { dest ->
                                val selected = currentTab == dest
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = dest },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag(dest.tag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavRail) {
                        NavigationRail(
                            modifier = Modifier.fillMaxHeight(),
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            AppDestination.entries.forEach { dest ->
                                val selected = currentTab == dest
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = dest },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                            contentDescription = stringResource(dest.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(dest.labelRes)) },
                                    modifier = Modifier.testTag(dest.tag)
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        val measureChartPoints = if (
                            recordingState.status != RecordingStatus.IDLE &&
                            graphState.selectedSessionId == recordingState.activeSessionId &&
                            graphState.points.isNotEmpty()
                        ) {
                            graphState.points
                        } else {
                            livePreviewPoints
                        }

                        when (currentTab) {
                            AppDestination.MEASURE -> MeasureScreen(
                                hasPermission = hasPermission,
                                isGpsEnabled = isGpsEnabled,
                                telemetry = liveTelemetry,
                                recordingState = recordingState,
                                chartPoints = measureChartPoints,
                                preferences = preferences,
                                onRequestPermission = {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                },
                                onOpenAppSettings = {
                                    val intent = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    )
                                    context.startActivity(intent)
                                },
                                onOpenLocationSettings = {
                                    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                },
                                onSelectRawGpsOnly = { viewModel.setRawGpsOnly(it) },
                                onToggleKeepScreenOn = { viewModel.setKeepScreenOn(it) },
                                onShowGlossary = { activeGlossaryTerm = it },
                                onStartRecording = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        val notifGranted = ContextCompat.checkSelfPermission(
                                            context,
                                            Manifest.permission.POST_NOTIFICATIONS
                                        ) == PackageManager.PERMISSION_GRANTED
                                        if (!notifGranted) {
                                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    }
                                    viewModel.startRecording()
                                },
                                onPauseRecording = { viewModel.pauseRecording() },
                                onResumeRecording = { viewModel.resumeRecording() },
                                onStopRecording = {
                                    viewModel.stopRecording { savedId ->
                                        scope.launch {
                                            if (savedId != null) {
                                                snackbarHostState.showSnackbar(logSavedMsg)
                                            } else {
                                                snackbarHostState.showSnackbar(logSaveCancelledMsg)
                                            }
                                        }
                                    }
                                },
                                onOpenGraphTab = { currentTab = AppDestination.GRAPH },
                                onOpenDiagnosticsGraph = {
                                    requestedGraphMode = GraphMode.DIAGNOSTICS
                                    currentTab = AppDestination.GRAPH
                                }
                            )

                            AppDestination.GRAPH -> GraphScreen(
                                graphState = graphState,
                                sessions = sessions,
                                preferences = preferences,
                                onSelectSession = { viewModel.selectSessionForGraph(it) },
                                onExportCsv = { triggerCsvExport(it) },
                                onShowGlossary = { activeGlossaryTerm = it },
                                requestedMode = requestedGraphMode,
                                onConsumeRequestedMode = { requestedGraphMode = null }
                            )

                            AppDestination.LOGS -> LogsScreen(
                                sessions = sessions,
                                activeRecordingSessionId = recordingState.activeSessionId,
                                onOpenInGraph = { sessionId ->
                                    viewModel.selectSessionForGraph(sessionId)
                                    currentTab = AppDestination.GRAPH
                                },
                                onExportCsv = { triggerCsvExport(it) },
                                onRenameSession = { id, title, notes ->
                                    viewModel.updateSessionMetadata(id, title, notes)
                                },
                                onDeleteSession = { id ->
                                    viewModel.deleteSession(id)
                                }
                            )
                        }
                    }
                }
            }

            if (showSettingsSheet) {
                SettingsBottomSheet(
                    preferences = preferences,
                    locationAccuracyOn = locationAccuracyOn,
                    onSelectRawGpsOnly = { viewModel.setRawGpsOnly(it) },
                    onToggleKeepScreenOn = { viewModel.setKeepScreenOn(it) },
                    onSelectIntervalMs = { viewModel.setSamplingIntervalMs(it) },
                    onSelectThresholdMeters = { viewModel.setTargetThresholdMeters(it) },
                    onSelectDarkTheme = { viewModel.setDarkTheme(it) },
                    onSelectAppLanguage = { lang ->
                        showSettingsSheet = false
                        viewModel.setAppLanguage(lang)
                        AppLocaleHelper.applyLanguage(context, lang)
                    },
                    onOpenLocationAccuracySettings = {
                        showSettingsSheet = false
                        when (SystemSettingsNavigator.openGoogleLocationAccuracySettings(context)) {
                            SettingsLaunchResult.OPENED_DIRECT -> Unit
                            SettingsLaunchResult.OPENED_FALLBACK -> scope.launch {
                                snackbarHostState.showSnackbar(locationAccuracyFallbackMsg)
                            }
                            SettingsLaunchResult.FAILED -> scope.launch {
                                snackbarHostState.showSnackbar(settingsLaunchFailedMsg)
                            }
                        }
                    },
                    onOpenDeveloperOptions = {
                        showSettingsSheet = false
                        when (SystemSettingsNavigator.openDeveloperOptions(context)) {
                            SettingsLaunchResult.OPENED_DIRECT -> Unit
                            SettingsLaunchResult.OPENED_FALLBACK -> scope.launch {
                                snackbarHostState.showSnackbar(devOptionsFallbackMsg)
                            }
                            SettingsLaunchResult.FAILED -> scope.launch {
                                snackbarHostState.showSnackbar(settingsLaunchFailedMsg)
                            }
                        }
                    },
                    onDismiss = { showSettingsSheet = false }
                )
            }

            exportSheetBundle?.let { bundle ->
                val isDriveAvailable = remember(bundle.mainFileName) {
                    CsvExportHelper.isGoogleDriveAppInstalled(context)
                }
                CsvExportBottomSheet(
                    bundle = bundle,
                    isGoogleDriveAvailable = isDriveAvailable,
                    onSelectDestination = { destination, mode ->
                        exportSheetBundle = null
                        executeSessionExport(destination, mode, bundle)
                    },
                    onDismiss = { exportSheetBundle = null }
                )
            }

            activeGlossaryTerm?.let { term ->
                GlossaryExplanationDialog(
                    term = term,
                    onDismiss = { activeGlossaryTerm = null }
                )
            }
        }
    }
}
