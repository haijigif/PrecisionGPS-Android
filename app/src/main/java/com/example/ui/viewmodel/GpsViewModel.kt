package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.GpsDatabase
import com.example.data.local.GpsLogPoint
import com.example.data.local.GpsRepository
import com.example.data.local.LiveTelemetry
import com.example.data.local.MeasurementPreferences
import com.example.data.local.MeasurementSession
import com.example.data.local.PreferencesRepository
import com.example.data.local.SessionSummaryStats
import com.example.data.sensor.GpsLocationMonitor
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
    val recordedCount: Int = 0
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
                // Keep empty until user picks or live samples arrive, unless we auto-select first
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
    }

    private fun startTelemetryStream(intervalMs: Long, rawGpsOnly: Boolean) {
        telemetryJob?.cancel()
        monitoringStartTimeMs = System.currentTimeMillis()
        telemetryJob = viewModelScope.launch {
            locationMonitor.observeTelemetry(intervalMs, rawGpsOnly).collect { telemetry ->
                _isGpsEnabled.value = locationMonitor.isLocationEnabled()
                _liveTelemetry.value = telemetry

                val acc = telemetry.horizontalAccuracyMeters
                val lat = telemetry.latitude
                val lon = telemetry.longitude
                if (telemetry.hasFix && acc != null && lat != null && lon != null) {
                    val now = System.currentTimeMillis()
                    // Avoid duplicate writes from GNSS status callbacks firing between location fixes
                    val minSpacing = (intervalMs * 0.65).toLong().coerceAtLeast(350L)
                    if (now - lastSavedTimestampMs >= minSpacing) {
                        lastSavedTimestampMs = now
                        val previewPoint = GpsLogPoint(
                            sessionId = 0L,
                            timestamp = now,
                            elapsedMs = (now - monitoringStartTimeMs).coerceAtLeast(0L),
                            latitude = lat,
                            longitude = lon,
                            accuracyMeters = acc,
                            verticalAccuracyMeters = telemetry.verticalAccuracyMeters,
                            altitudeMeters = telemetry.altitudeMeters,
                            speedMps = telemetry.speedMps,
                            bearingDegrees = telemetry.bearingDegrees,
                            satellitesUsed = telemetry.satellitesUsed,
                            satellitesVisible = telemetry.satellitesVisible,
                            avgSnrDbHz = telemetry.avgSnrDbHz,
                            maxCn0DbHz = telemetry.maxCn0DbHz,
                            hdop = telemetry.hdop,
                            vdop = telemetry.vdop,
                            pdop = telemetry.pdop,
                            rawGpsAccuracyMeters = telemetry.rawGpsAccuracyMeters,
                            fusedAccuracyMeters = telemetry.fusedAccuracyMeters,
                            provider = telemetry.provider.ifBlank { "gps" },
                            l1Used = telemetry.l1Used,
                            l5Used = telemetry.l5Used,
                            l5AvgCn0DbHz = telemetry.l5AvgCn0DbHz,
                            gpsUsed = telemetry.gpsUsed,
                            qzssUsed = telemetry.qzssUsed,
                            glonassUsed = telemetry.glonassUsed,
                            galileoUsed = telemetry.galileoUsed,
                            beidouUsed = telemetry.beidouUsed,
                            nmeaFixQuality = telemetry.nmeaFixQuality,
                            nmeaFixMode = telemetry.nmeaFixMode,
                            multipathDetectedCount = telemetry.multipathDetectedCount,
                            adrValidCount = telemetry.adrValidCount,
                            hwClockDiscontinuityCount = telemetry.hwClockDiscontinuityCount,
                            fusedLatitude = telemetry.fusedLatitude,
                            fusedLongitude = telemetry.fusedLongitude,
                            rawFusedDiffMeters = telemetry.rawFusedDiffMeters,
                            rawFixAgeMs = telemetry.rawFixAgeMs,
                            fusedFixAgeMs = telemetry.fusedFixAgeMs
                        )
                        _livePreviewPoints.update { current ->
                            (current + previewPoint).takeLast(120)
                        }

                        val rec = _recordingState.value
                        if (rec.status == RecordingStatus.RECORDING && rec.activeSessionId != null) {
                            val elapsed = currentRecordingElapsedMs()
                            val point = previewPoint.copy(
                                sessionId = rec.activeSessionId,
                                elapsedMs = elapsed
                            )
                            repository.appendPointAndRefreshSummary(rec.activeSessionId, point)
                            _recordingState.update { state ->
                                state.copy(recordedCount = state.recordedCount + 1)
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
            val formatter = SimpleDateFormat("MM/dd HH:mm", Locale.JAPAN)
            val defaultTitle = "計測ログ ${formatter.format(Date(now))}"
            val interval = preferences.value.samplingIntervalMs
            val sessionId = repository.createSession(defaultTitle, interval)

            recordingAccumulatedMs = 0L
            recordingResumeEpochMs = now
            lastSavedTimestampMs = 0L

            _recordingState.value = RecordingState(
                status = RecordingStatus.RECORDING,
                activeSessionId = sessionId,
                activeSessionTitle = defaultTitle,
                elapsedMs = 0L,
                recordedCount = 0
            )
            _selectedSessionId.value = sessionId
            startElapsedTimer()

            // Immediately record current fix if available
            val t = _liveTelemetry.value
            val acc = t.horizontalAccuracyMeters
            val lat = t.latitude
            val lon = t.longitude
            if (t.hasFix && acc != null && lat != null && lon != null) {
                lastSavedTimestampMs = now
                repository.appendPointAndRefreshSummary(
                    sessionId,
                    GpsLogPoint(
                        sessionId = sessionId,
                        timestamp = now,
                        elapsedMs = 0L,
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
                        fusedFixAgeMs = t.fusedFixAgeMs
                    )
                )
                _recordingState.update { it.copy(recordedCount = 1) }
            }
        }
    }

    fun pauseRecording() {
        if (_recordingState.value.status != RecordingStatus.RECORDING) return
        recordingAccumulatedMs = currentRecordingElapsedMs()
        timerJob?.cancel()
        _recordingState.update {
            it.copy(
                status = RecordingStatus.PAUSED,
                elapsedMs = recordingAccumulatedMs
            )
        }
    }

    fun resumeRecording() {
        if (_recordingState.value.status != RecordingStatus.PAUSED) return
        recordingResumeEpochMs = System.currentTimeMillis()
        _recordingState.update { it.copy(status = RecordingStatus.RECORDING) }
        startElapsedTimer()
    }

    fun stopRecording(onFinished: (Long?) -> Unit = {}) {
        val rec = _recordingState.value
        val sessionId = rec.activeSessionId ?: return
        timerJob?.cancel()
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
            while (isActive) {
                _recordingState.update { state ->
                    if (state.status == RecordingStatus.RECORDING) {
                        state.copy(elapsedMs = currentRecordingElapsedMs())
                    } else {
                        state
                    }
                }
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
            val safeTitle = title.ifBlank { "計測ログ" }
            repository.updateSessionMetadata(sessionId, safeTitle, notes)
        }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            if (_recordingState.value.activeSessionId == sessionId) {
                timerJob?.cancel()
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

    suspend fun prepareCsvExport(sessionId: Long): Pair<String, String>? {
        return repository.buildCsvForSession(sessionId)
    }

    override fun onCleared() {
        super.onCleared()
        stopTelemetryStream()
        timerJob?.cancel()
    }
}
