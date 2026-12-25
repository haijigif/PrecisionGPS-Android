package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.local.GpsDatabase
import com.example.data.local.GpsLogPoint
import com.example.data.local.GpsRepository
import com.example.data.local.LiveTelemetry
import com.example.data.local.MeasurementPreferences
import com.example.data.local.MeasurementSession
import com.example.data.local.PreferencesRepository
import com.example.data.local.SessionExportBundle
import com.example.data.local.SessionSummaryStats
import com.example.data.sensor.DeviceEnvironmentMonitor
import com.example.data.sensor.GpsLocationMonitor
import com.example.service.GpsRecordingService
import com.example.util.AppLanguage
import com.example.util.AppLocaleHelper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

enum class RecordingStatus {
    IDLE,
    RECORDING,
    PAUSED
}

data class RecordingState(
    val status: RecordingStatus = RecordingStatus.IDLE,
    val activeSessionId: Long? = null,
    val activeSessionTitle: String = "",
    val elapsedMs: Long = 0L,
    val recordedCount: Int = 0,
    val anomalyCount: Int = 0
)

data class GraphUiState(
    val selectedSessionId: Long? = null,
    val selectedSession: MeasurementSession? = null,
    val points: List<GpsLogPoint> = emptyList(),
    val stats: SessionSummaryStats = SessionSummaryStats(),
    val isShowingLivePreview: Boolean = false
)

@OptIn(ExperimentalCoroutinesApi::class)
class GpsViewModel(application: Application) : AndroidViewModel(application) {

    private val database = GpsDatabase.getInstance(application)
    private val repository = GpsRepository(database.gpsDao())
    private val preferencesRepository = PreferencesRepository(application)
    private val locationMonitor = GpsLocationMonitor(application)

    private val _hasLocationPermission = MutableStateFlow(false)
    val hasLocationPermission: StateFlow<Boolean> = _hasLocationPermission.asStateFlow()

    private val _isGpsEnabled = MutableStateFlow(locationMonitor.isLocationEnabled())
    val isGpsEnabled: StateFlow<Boolean> = _isGpsEnabled.asStateFlow()

    private val _locationAccuracyOn = MutableStateFlow<Int?>(null)
    val locationAccuracyOn: StateFlow<Int?> = _locationAccuracyOn.asStateFlow()

    val preferences: StateFlow<MeasurementPreferences> = preferencesRepository.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = MeasurementPreferences()
        )

    private val _liveTelemetry = MutableStateFlow(LiveTelemetry())
    val liveTelemetry: StateFlow<LiveTelemetry> = _liveTelemetry.asStateFlow()

    // Rolling real-time preview points (up to 120 samples) so user immediately sees live accuracy waveform
    private val _livePreviewPoints = MutableStateFlow<List<GpsLogPoint>>(emptyList())
    val livePreviewPoints: StateFlow<List<GpsLogPoint>> = _livePreviewPoints.asStateFlow()

    private val _recordingState = MutableStateFlow(RecordingState())
    val recordingState: StateFlow<RecordingState> = _recordingState.asStateFlow()

    val sessions: StateFlow<List<MeasurementSession>> = repository.allSessions
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    private val _selectedSessionId = MutableStateFlow<Long?>(null)
    val selectedSessionId: StateFlow<Long?> = _selectedSessionId.asStateFlow()

    private val selectedSessionFlow = _selectedSessionId.flatMapLatest { id ->
        if (id == null) flowOf(null) else repository.observeSession(id)
    }

    private val selectedPointsFlow = _selectedSessionId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else repository.observePoints(id)
    }

    val graphUiState: StateFlow<GraphUiState> = combine(
        _selectedSessionId,
        selectedSessionFlow,
        selectedPointsFlow,
        _livePreviewPoints,
        sessions
    ) { explicitId, session, sessionPoints, previewPoints, allSessions ->
        when {
            explicitId != null && session != null -> {
                GraphUiState(
                    selectedSessionId = explicitId,
                    selectedSession = session,
                    points = sessionPoints,
                    stats = GpsRepository.computeStats(sessionPoints),
                    isShowingLivePreview = false
                )
            }
            previewPoints.isNotEmpty() -> {
                GraphUiState(
                    selectedSessionId = null,
                    selectedSession = null,
                    points = previewPoints,
                    stats = GpsRepository.computeStats(previewPoints),
                    isShowingLivePreview = true
                )
            }
            allSessions.isNotEmpty() -> {
                GraphUiState(
                    selectedSessionId = null,
                    selectedSession = null,
                    points = emptyList(),
                    stats = SessionSummaryStats(),
                    isShowingLivePreview = false
                )
            }
            else -> GraphUiState()
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = GraphUiState()
    )

    private var telemetryJob: Job? = null
    private var timerJob: Job? = null
    private var monitoringStartTimeMs: Long = System.currentTimeMillis()
    private var recordingAccumulatedMs: Long = 0L
    private var recordingResumeEpochMs: Long = 0L
    private var lastSavedTimestampMs: Long = 0L
    private var lastSavedLocationElapsedNanos: Long = 0L
    private var lastPreviewAltitude: Double? = null
    private var lastRecordedAltitude: Double? = null
    private var lastAnomalySnapshotSavedMs: Long = 0L

    init {
        viewModelScope.launch {
            combine(_hasLocationPermission, preferences) { granted, prefs ->
                Triple(granted, prefs.samplingIntervalMs, prefs.rawGpsOnly)
            }.collect { (granted, intervalMs, rawGpsOnly) ->
                if (granted) {
                    startTelemetryStream(intervalMs, rawGpsOnly)
                } else {
                    stopTelemetryStream()
                }
            }
        }
    }

    fun onPermissionStatusChanged(granted: Boolean) {
        _hasLocationPermission.value = granted
        refreshGpsEnabledState()
    }

    fun refreshGpsEnabledState() {
        _isGpsEnabled.value = locationMonitor.isLocationEnabled()
        DeviceEnvironmentMonitor.queryGoogleLocationAccuracyAsync(getApplication()) { detected ->
            _locationAccuracyOn.value = detected
        }
    }

    private fun buildLogPoint(
        sessionId: Long,
        timestamp: Long,
        elapsedMs: Long,
        lat: Double,
        lon: Double,
        acc: Float,
        t: LiveTelemetry,
        anomalyFlag: String
    ): GpsLogPoint = GpsLogPoint(
        sessionId = sessionId,
        timestamp = timestamp,
        elapsedMs = elapsedMs,
        latitude = lat,
        longitude = lon,
        accuracyMeters = acc,
        verticalAccuracyMeters = t.verticalAccuracyMeters,
        altitudeMeters = t.altitudeMeters,
        speedMps = t.speedMps,
        bearingDegrees = t.bearingDegrees,
        satellitesUsed = t.satellitesUsed,
        satellitesVisible = t.satellitesVisible,
        avgSnrDbHz = t.avgSnrDbHz,
        maxCn0DbHz = t.maxCn0DbHz,
        hdop = t.hdop,
        vdop = t.vdop,
        pdop = t.pdop,
        rawGpsAccuracyMeters = t.rawGpsAccuracyMeters,
        fusedAccuracyMeters = t.fusedAccuracyMeters,
        provider = t.provider.ifBlank { "gps" },
        l1Used = t.l1Used,
        l5Used = t.l5Used,
        l5AvgCn0DbHz = t.l5AvgCn0DbHz,
        gpsUsed = t.gpsUsed,
        qzssUsed = t.qzssUsed,
        glonassUsed = t.glonassUsed,
        galileoUsed = t.galileoUsed,
        beidouUsed = t.beidouUsed,
        nmeaFixQuality = t.nmeaFixQuality,
        nmeaFixMode = t.nmeaFixMode,
        multipathDetectedCount = t.multipathDetectedCount,
        adrValidCount = t.adrValidCount,
        hwClockDiscontinuityCount = t.hwClockDiscontinuityCount,
        fusedLatitude = t.fusedLatitude,
        fusedLongitude = t.fusedLongitude,
        rawFusedDiffMeters = t.rawFusedDiffMeters,
        rawFixAgeMs = t.rawFixAgeMs,
        fusedFixAgeMs = t.fusedFixAgeMs,
        rawFusedTimeDiffMs = t.rawFusedTimeDiffMs,
        rawFusedDiffTimeAlignedMeters = t.rawFusedDiffTimeAlignedMeters,
        gnssStatusAgeMs = t.gnssStatusAgeMs,
        multipathUnknownCount = t.multipathUnknownCount,
        multipathNotDetectedCount = t.multipathNotDetectedCount,
        clockBiasUncNs = t.clockBiasUncNs,
        clockDriftUncNsps = t.clockDriftUncNsps,
        adrCycleSlipCount = t.adrCycleSlipCount,
        adrResetCount = t.adrResetCount,
        prRateUncAvgMps = t.prRateUncAvgMps,
        svTimeUncAvgNs = t.svTimeUncAvgNs,
        lowElevUsedCount = t.lowElevUsedCount,
        gstRmsMeters = t.gstRmsMeters,
        gstLatErrMeters = t.gstLatErrMeters,
        gstLonErrMeters = t.gstLonErrMeters,
        gstAltErrMeters = t.gstAltErrMeters,
        isCharging = t.isCharging,
        batteryTempC = t.batteryTempC,
        screenOn = t.screenOn,
        accelStd = t.accelStd,
        anomalyFlag = anomalyFlag,
        eventTag = "",
        googleLocationAccuracyOn = t.googleLocationAccuracyOn
    )

    private fun startTelemetryStream(intervalMs: Long, rawGpsOnly: Boolean) {
        telemetryJob?.cancel()
        monitoringStartTimeMs = System.currentTimeMillis()
        telemetryJob = viewModelScope.launch {
            locationMonitor.observeTelemetry(intervalMs, rawGpsOnly).collect { telemetry ->
                _isGpsEnabled.value = locationMonitor.isLocationEnabled()
                if (telemetry.googleLocationAccuracyOn != null) {
                    _locationAccuracyOn.value = telemetry.googleLocationAccuracyOn
                }
                _liveTelemetry.value = telemetry

                val acc = telemetry.horizontalAccuracyMeters
                val lat = telemetry.latitude
                val lon = telemetry.longitude
                if (telemetry.hasFix && acc != null && lat != null && lon != null) {
                    val now = System.currentTimeMillis()
                    val locNanos = telemetry.activeLocationElapsedNanos
                    val isFreshFix = locNanos > 0L && locNanos != lastSavedLocationElapsedNanos
                    val minSpacing = (intervalMs * 0.65).toLong().coerceAtLeast(350L)
                    val fallbackSpacing = max(intervalMs * 2L, 2_500L)

                    val shouldRecord = if (isFreshFix) {
                        (now - lastSavedTimestampMs) >= minSpacing
                    } else {
                        (now - lastSavedTimestampMs) >= fallbackSpacing
                    }

                    if (shouldRecord) {
                        lastSavedTimestampMs = now
                        if (locNanos > 0L) {
                            lastSavedLocationElapsedNanos = locNanos
                        }

                        val previewAnomaly = GpsLocationMonitor.evaluateAnomalyFlag(
                            accuracyMeters = acc,
                            currentAltitude = telemetry.altitudeMeters,
                            previousAltitude = lastPreviewAltitude,
                            nmeaFixQuality = telemetry.nmeaFixQuality
                        )
                        if (telemetry.altitudeMeters != null) {
                            lastPreviewAltitude = telemetry.altitudeMeters
                        }

                        val previewPoint = buildLogPoint(
                            sessionId = 0L,
                            timestamp = now,
                            elapsedMs = (now - monitoringStartTimeMs).coerceAtLeast(0L),
                            lat = lat,
                            lon = lon,
                            acc = acc,
                            t = telemetry,
                            anomalyFlag = previewAnomaly
                        )
                        _livePreviewPoints.update { current ->
                            (current + previewPoint).takeLast(120)
                        }

                        val rec = _recordingState.value
                        if (rec.status == RecordingStatus.RECORDING && rec.activeSessionId != null) {
                            val elapsed = currentRecordingElapsedMs()
                            val recAnomaly = GpsLocationMonitor.evaluateAnomalyFlag(
                                accuracyMeters = acc,
                                currentAltitude = telemetry.altitudeMeters,
                                previousAltitude = lastRecordedAltitude,
                                nmeaFixQuality = telemetry.nmeaFixQuality
                            )
                            if (telemetry.altitudeMeters != null) {
                                lastRecordedAltitude = telemetry.altitudeMeters
                            }

                            val point = previewPoint.copy(
                                sessionId = rec.activeSessionId,
                                elapsedMs = elapsed,
                                anomalyFlag = recAnomaly
                            )
                            val mainIndex = repository.appendPointAndRefreshSummary(rec.activeSessionId, point)
                            val isAnomaly = recAnomaly.isNotEmpty()
                            _recordingState.update { state ->
                                state.copy(
                                    recordedCount = state.recordedCount + 1,
                                    anomalyCount = if (isAnomaly) state.anomalyCount + 1 else state.anomalyCount
                                )
                            }

                            if (isAnomaly && (now - lastAnomalySnapshotSavedMs) >= ANOMALY_SNAPSHOT_MIN_INTERVAL_MS) {
                                val snapshots = GpsLocationMonitor.buildAnomalySnapshots(
                                    sessionId = rec.activeSessionId,
                                    mainIndex = mainIndex,
                                    timestamp = now,
                                    satellites = telemetry.satellites,
                                    rawMeasurements = telemetry.rawMeasurements
                                )
                                if (snapshots.isNotEmpty()) {
                                    repository.appendAnomalySatelliteSnapshots(snapshots)
                                    lastAnomalySnapshotSavedMs = now
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun stopTelemetryStream() {
        telemetryJob?.cancel()
        telemetryJob = null
    }

    fun startRecording() {
        if (_recordingState.value.status != RecordingStatus.IDLE) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val formatter = SimpleDateFormat("MM/dd HH:mm", Locale.US)
            val titlePrefix = AppLocaleHelper.wrapContext(getApplication()).getString(R.string.default_session_title_prefix)
            val defaultTitle = "$titlePrefix ${formatter.format(Date(now))}"
            val interval = preferences.value.samplingIntervalMs
            val sessionId = repository.createSession(defaultTitle, interval)

            recordingAccumulatedMs = 0L
            recordingResumeEpochMs = now
            lastSavedTimestampMs = 0L
            lastSavedLocationElapsedNanos = 0L
            lastRecordedAltitude = null
            lastAnomalySnapshotSavedMs = 0L

            _recordingState.value = RecordingState(
                status = RecordingStatus.RECORDING,
                activeSessionId = sessionId,
                activeSessionTitle = defaultTitle,
                elapsedMs = 0L,
                recordedCount = 0,
                anomalyCount = 0
            )
            _selectedSessionId.value = sessionId
            GpsRecordingService.start(getApplication(), defaultTitle)
            startElapsedTimer()

            // Immediately record current fix if available
            val t = _liveTelemetry.value
            val acc = t.horizontalAccuracyMeters
            val lat = t.latitude
            val lon = t.longitude
            if (t.hasFix && acc != null && lat != null && lon != null) {
                lastSavedTimestampMs = now
                if (t.activeLocationElapsedNanos > 0L) {
                    lastSavedLocationElapsedNanos = t.activeLocationElapsedNanos
                }
                val initialAnomaly = GpsLocationMonitor.evaluateAnomalyFlag(
                    accuracyMeters = acc,
                    currentAltitude = t.altitudeMeters,
                    previousAltitude = null,
                    nmeaFixQuality = t.nmeaFixQuality
                )
                if (t.altitudeMeters != null) {
                    lastRecordedAltitude = t.altitudeMeters
                }

                val point = buildLogPoint(
                    sessionId = sessionId,
                    timestamp = now,
                    elapsedMs = 0L,
                    lat = lat,
                    lon = lon,
                    acc = acc,
                    t = t,
                    anomalyFlag = initialAnomaly
                )
                val mainIndex = repository.appendPointAndRefreshSummary(sessionId, point)
                val isAnomaly = initialAnomaly.isNotEmpty()
                _recordingState.update {
                    it.copy(
                        recordedCount = 1,
                        anomalyCount = if (isAnomaly) 1 else 0
                    )
                }
                if (isAnomaly) {
                    val snapshots = GpsLocationMonitor.buildAnomalySnapshots(
                        sessionId = sessionId,
                        mainIndex = mainIndex,
                        timestamp = now,
                        satellites = t.satellites,
                        rawMeasurements = t.rawMeasurements
                    )
                    if (snapshots.isNotEmpty()) {
                        repository.appendAnomalySatelliteSnapshots(snapshots)
                        lastAnomalySnapshotSavedMs = now
                    }
                }
            }
        }
    }

    fun pauseRecording() {
        val current = _recordingState.value
        if (current.status != RecordingStatus.RECORDING) return
        recordingAccumulatedMs = currentRecordingElapsedMs()
        timerJob?.cancel()
        _recordingState.update {
            it.copy(
                status = RecordingStatus.PAUSED,
                elapsedMs = recordingAccumulatedMs
            )
        }
        GpsRecordingService.update(
            context = getApplication(),
            title = current.activeSessionTitle,
            elapsedMs = recordingAccumulatedMs,
            sampleCount = current.recordedCount,
            anomalyCount = current.anomalyCount,
            paused = true
        )
    }

    fun resumeRecording() {
        val current = _recordingState.value
        if (current.status != RecordingStatus.PAUSED) return
        recordingResumeEpochMs = System.currentTimeMillis()
        _recordingState.update { it.copy(status = RecordingStatus.RECORDING) }
        GpsRecordingService.update(
            context = getApplication(),
            title = current.activeSessionTitle,
            elapsedMs = current.elapsedMs,
            sampleCount = current.recordedCount,
            anomalyCount = current.anomalyCount,
            paused = false
        )
        startElapsedTimer()
    }

    fun stopRecording(onFinished: (Long?) -> Unit = {}) {
        val rec = _recordingState.value
        val sessionId = rec.activeSessionId ?: return
        timerJob?.cancel()
        GpsRecordingService.stop(getApplication())
        viewModelScope.launch {
            val hadSamples = rec.recordedCount > 0
            repository.finishSession(sessionId)
            _recordingState.value = RecordingState()
            if (hadSamples) {
                _selectedSessionId.value = sessionId
                onFinished(sessionId)
            } else {
                if (_selectedSessionId.value == sessionId) {
                    _selectedSessionId.value = null
                }
                onFinished(null)
            }
        }
    }

    private fun startElapsedTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            var tick = 0
            while (isActive) {
                val elapsed = currentRecordingElapsedMs()
                _recordingState.update { state ->
                    if (state.status == RecordingStatus.RECORDING) {
                        state.copy(elapsedMs = elapsed)
                    } else {
                        state
                    }
                }
                if (tick % 4 == 0) {
                    val s = _recordingState.value
                    if (s.status == RecordingStatus.RECORDING) {
                        GpsRecordingService.update(
                            context = getApplication(),
                            title = s.activeSessionTitle,
                            elapsedMs = elapsed,
                            sampleCount = s.recordedCount,
                            anomalyCount = s.anomalyCount,
                            paused = false
                        )
                    }
                }
                tick++
                delay(250L)
            }
        }
    }

    private fun currentRecordingElapsedMs(): Long {
        return recordingAccumulatedMs + (System.currentTimeMillis() - recordingResumeEpochMs).coerceAtLeast(0L)
    }

    fun selectSessionForGraph(sessionId: Long?) {
        _selectedSessionId.value = sessionId
    }

    fun updateSessionMetadata(sessionId: Long, title: String, notes: String) {
        viewModelScope.launch {
            val fallbackTitle = AppLocaleHelper.wrapContext(getApplication()).getString(R.string.default_session_title_prefix)
            val safeTitle = title.ifBlank { fallbackTitle }
            repository.updateSessionMetadata(sessionId, safeTitle, notes)
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            if (_recordingState.value.activeSessionId == sessionId) {
                timerJob?.cancel()
                GpsRecordingService.stop(getApplication())
                _recordingState.value = RecordingState()
            }
            if (_selectedSessionId.value == sessionId) {
                _selectedSessionId.value = null
            }
            repository.deleteSession(sessionId)
        }
    }

    fun setSamplingIntervalMs(intervalMs: Long) {
        viewModelScope.launch {
            preferencesRepository.setSamplingIntervalMs(intervalMs)
        }
    }

    fun setTargetThresholdMeters(thresholdMeters: Float) {
        viewModelScope.launch {
            preferencesRepository.setTargetThresholdMeters(thresholdMeters)
        }
    }

    fun toggleTheme() {
        viewModelScope.launch {
            preferencesRepository.setDarkTheme(!preferences.value.isDarkTheme)
        }
    }

    fun setDarkTheme(isDark: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setDarkTheme(isDark)
        }
    }

    fun setRawGpsOnly(rawGpsOnly: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setRawGpsOnly(rawGpsOnly)
        }
    }

    fun setKeepScreenOn(keepScreenOn: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setKeepScreenOn(keepScreenOn)
        }
    }

    fun setAppLanguage(language: AppLanguage) {
        viewModelScope.launch {
            preferencesRepository.setAppLanguage(language)
        }
    }

    fun syncAppLanguageFromSystem(language: AppLanguage) {
        val appContext = getApplication<Application>()
        if (AppLocaleHelper.getSavedLanguage(appContext) != language) {
            AppLocaleHelper.saveLanguageSync(appContext, language)
        }
        if (preferences.value.appLanguage != language) {
            viewModelScope.launch {
                preferencesRepository.setAppLanguage(language)
            }
        }
    }

    suspend fun prepareCsvExport(sessionId: Long): Pair<String, String>? {
        return repository.buildCsvForSession(sessionId)
    }

    suspend fun prepareExportBundle(sessionId: Long): SessionExportBundle? {
        return repository.buildExportBundleForSession(sessionId)
    }

    override fun onCleared() {
        super.onCleared()
        stopTelemetryStream()
        timerJob?.cancel()
        if (_recordingState.value.status != RecordingStatus.IDLE) {
            GpsRecordingService.stop(getApplication())
        }
    }

    companion object {
        private const val ANOMALY_SNAPSHOT_MIN_INTERVAL_MS = 2_000L
    }
}
