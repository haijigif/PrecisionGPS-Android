package com.example.data.sensor

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssMeasurement
import android.location.GnssMeasurementsEvent
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.OnNmeaMessageListener
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.example.data.local.AnomalySatelliteSnapshot
import com.example.data.local.GnssConstellation
import com.example.data.local.GnssFrequencyBand
import com.example.data.local.LiveTelemetry
import com.example.data.local.RawSatelliteMeasurement
import com.example.data.local.SatelliteInfo
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

data class DopValues(
    val pdop: Float? = null,
    val hdop: Float? = null,
    val vdop: Float? = null
)

data class NmeaParsedData(
    val pdop: Float? = null,
    val hdop: Float? = null,
    val vdop: Float? = null,
    val fixQuality: Int? = null,
    val fixMode: Int? = null,
    val gstRms: Float? = null,
    val gstLatErr: Float? = null,
    val gstLonErr: Float? = null,
    val gstAltErr: Float? = null
)

data class TimestampedLocation(
    val elapsedNanos: Long,
    val latitude: Double,
    val longitude: Double,
    val speedMps: Float? = null,
    val bearingDegrees: Float? = null
)

class GpsLocationMonitor(private val context: Context) {

    private val locationManager: LocationManager =
        context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

    private val fusedClient = LocationServices.getFusedLocationProviderClient(context)

    fun isLocationEnabled(): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                locationManager.isLocationEnabled
            } else {
                locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                    locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
            }
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    fun observeTelemetry(intervalMs: Long, rawGpsOnly: Boolean = true): Flow<LiveTelemetry> = callbackFlow {
        val envMonitor = DeviceEnvironmentMonitor(context)
        envMonitor.start()

        var latestSatellites: List<SatelliteInfo> = emptyList()
        var latestSatUsed = 0
        var latestSatVisible = 0
        var gnssStatusReceived = false
        var lastGnssStatusElapsedNanos = 0L
        var latestAvgCn0: Float? = null
        var latestMaxCn0: Float? = null
        var latestLowElevUsedCount: Int? = null

        // Frequency band & constellation breakdown
        var latestL1Used: Int? = null
        var latestL5Used: Int? = null
        var latestL5AvgCn0: Float? = null
        var latestGpsUsed = 0
        var latestQzssUsed = 0
        var latestGlonassUsed = 0
        var latestGalileoUsed = 0
        var latestBeidouUsed = 0

        // Raw GNSS Measurements anomalies & clock quality
        var latestMultipathCount: Int? = null
        var latestMultipathUnknownCount: Int? = null
        var latestMultipathNotDetectedCount: Int? = null
        var latestAdrValidCount: Int? = null
        var latestAdrCycleSlipCount: Int? = null
        var latestAdrResetCount: Int? = null
        var latestHwClockDiscontinuityCount: Int? = null
        var latestClockBiasUncNs: Double? = null
        var latestClockDriftUncNsps: Double? = null
        var latestPrRateUncAvgMps: Double? = null
        var latestSvTimeUncAvgNs: Double? = null
        var latestRawMeasurements: List<RawSatelliteMeasurement> = emptyList()
        var lastMeasurementsReceivedMs = 0L

        // Strictly separated hardware GNSS (GPS_PROVIDER) vs Fused (Wi-Fi/Cell/Sensor) locations
        var latestRawGpsLocation: Location? = null
        var lastRawGpsReceivedMs = 0L
        var latestFusedLocation: Location? = null
        var lastFusedReceivedMs = 0L
        val fusedHistory = ArrayDeque<TimestampedLocation>()

        // Track previous altitude across advancing active fixes for live anomaly preview
        var lastActiveFixNanosForAlt = 0L
        var previousLiveAltitude: Double? = null
        var currentLiveAltitude: Double? = null

        // NMEA DOP, Fix Quality / Mode, and $xxGST error estimates
        var nmeaDop = DopValues()
        var nmeaFixQuality: Int? = null
        var nmeaFixMode: Int? = null
        var nmeaGstRms: Float? = null
        var nmeaGstLatErr: Float? = null
        var nmeaGstLonErr: Float? = null
        var nmeaGstAltErr: Float? = null
        var lastNmeaTimeMs = 0L
        var lastGstTimeMs = 0L
        var computedDop = DopValues()

        val staleLimitMs = max(intervalMs * 4L, 8_000L)

        fun isRawGpsFresh(now: Long): Boolean {
            val rawLoc = latestRawGpsLocation ?: return false
            val ageOk = (now - lastRawGpsReceivedMs) <= staleLimitMs
            val satOk = !gnssStatusReceived || latestSatUsed > 0 || (now - lastRawGpsReceivedMs) <= 2_000L
            return ageOk && satOk && rawLoc.hasAccuracy()
        }

        fun isFusedFresh(now: Long): Boolean {
            val fusedLoc = latestFusedLocation ?: return false
            return (now - lastFusedReceivedMs) <= max(staleLimitMs, 15_000L) && fusedLoc.hasAccuracy()
        }

        fun resolveCurrentDop(now: Long): DopValues {
            val nmeaFresh = (now - lastNmeaTimeMs) <= 6_000L
            return if (nmeaFresh && (nmeaDop.hdop != null || nmeaDop.pdop != null || nmeaDop.vdop != null)) {
                DopValues(
                    pdop = nmeaDop.pdop ?: computedDop.pdop,
                    hdop = nmeaDop.hdop ?: computedDop.hdop,
                    vdop = nmeaDop.vdop ?: computedDop.vdop
                )
            } else {
                computedDop
            }
        }

        fun computeFixAgeMs(location: Location?, nowElapsedNanos: Long): Long? {
            val loc = location ?: return null
            val locNanos = loc.elapsedRealtimeNanos
            if (locNanos <= 0L) return null
            return ((nowElapsedNanos - locNanos) / 1_000_000L).coerceAtLeast(0L)
        }

        fun Location.toTimestamped(): TimestampedLocation = TimestampedLocation(
            elapsedNanos = elapsedRealtimeNanos,
            latitude = latitude,
            longitude = longitude,
            speedMps = takeIf { hasSpeed() }?.speed,
            bearingDegrees = takeIf { hasBearing() }?.bearing
        )

        fun emitCurrent() {
            val now = System.currentTimeMillis()
            val nowElapsedNanos = SystemClock.elapsedRealtimeNanos()
            val rawFresh = isRawGpsFresh(now)
            val fusedFresh = isFusedFresh(now)

            val rawLoc = if (rawFresh) latestRawGpsLocation else null
            val fusedLoc = if (fusedFresh) latestFusedLocation else null

            val rawAcc = rawLoc?.accuracy
            val fusedAcc = fusedLoc?.accuracy

            val activeLocation: Location?
            val activeIsRawGps: Boolean
            val activeProvider: String

            if (rawGpsOnly) {
                if (rawLoc != null) {
                    activeLocation = rawLoc
                    activeIsRawGps = true
                    activeProvider = "gps"
                } else {
                    activeLocation = null
                    activeIsRawGps = false
                    activeProvider = ""
                }
            } else {
                if (rawLoc != null) {
                    activeLocation = rawLoc
                    activeIsRawGps = true
                    activeProvider = "gps"
                } else if (fusedLoc != null) {
                    activeLocation = fusedLoc
                    activeIsRawGps = false
                    activeProvider = "fused"
                } else {
                    activeLocation = null
                    activeIsRawGps = false
                    activeProvider = ""
                }
            }

            val verticalAcc = if (
                activeLocation != null &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                activeLocation.hasVerticalAccuracy()
            ) {
                activeLocation.verticalAccuracyMeters
            } else {
                null
            }

            // WGS-84 distance between latest Raw GPS and latest Fused (legacy column compatibility)
            val rawFusedDiff = if (rawLoc != null && fusedLoc != null) {
                val results = FloatArray(1)
                Location.distanceBetween(
                    rawLoc.latitude,
                    rawLoc.longitude,
                    fusedLoc.latitude,
                    fusedLoc.longitude,
                    results
                )
                results[0].takeIf { it.isFinite() && it >= 0f }
            } else {
                null
            }

            // Signed timestamp difference (Raw - Fused) in ms
            val rawFusedTimeDiffMs = if (
                rawLoc != null && fusedLoc != null &&
                rawLoc.elapsedRealtimeNanos > 0L && fusedLoc.elapsedRealtimeNanos > 0L
            ) {
                (rawLoc.elapsedRealtimeNanos - fusedLoc.elapsedRealtimeNanos) / 1_000_000L
            } else {
                null
            }

            // Time-aligned Raw vs Fused distance using rolling Fused history interpolation / projection
            val rawFusedDiffTimeAligned = if (rawLoc != null && rawLoc.elapsedRealtimeNanos > 0L) {
                val historySnapshot = if (fusedHistory.isNotEmpty()) {
                    fusedHistory.toList()
                } else if (fusedLoc != null && fusedLoc.elapsedRealtimeNanos > 0L) {
                    listOf(fusedLoc.toTimestamped())
                } else {
                    emptyList()
                }
                computeTimeAlignedDiffMeters(rawLoc.toTimestamped(), historySnapshot)
            } else {
                null
            }

            // Monotonic Fix Age (ms) and GnssStatus callback age (ms)
            val rawFixAgeMs = computeFixAgeMs(latestRawGpsLocation, nowElapsedNanos)
            val fusedFixAgeMs = computeFixAgeMs(latestFusedLocation, nowElapsedNanos)
            val gnssStatusAgeMs = if (lastGnssStatusElapsedNanos > 0L) {
                ((nowElapsedNanos - lastGnssStatusElapsedNanos) / 1_000_000L).coerceAtLeast(0L)
            } else {
                null
            }

            val nmeaFresh = (now - lastNmeaTimeMs) <= 6_000L
            val gstFresh = (now - lastGstTimeMs) <= 6_000L
            val measurementsFresh = (now - lastMeasurementsReceivedMs) <= 6_000L
            val dop = resolveCurrentDop(now)

            // Raw altitude directly from Android Location (NO clamping)
            val activeAltitude = activeLocation?.takeIf { it.hasAltitude() }?.altitude
            val activeNanos = activeLocation?.elapsedRealtimeNanos ?: 0L
            if (activeNanos > 0L && activeNanos != lastActiveFixNanosForAlt) {
                previousLiveAltitude = currentLiveAltitude
                currentLiveAltitude = activeAltitude
                lastActiveFixNanosForAlt = activeNanos
            }

            val activeAcc = activeLocation?.takeIf { it.hasAccuracy() }?.accuracy
            val resolvedFixQuality = if (nmeaFresh) nmeaFixQuality else null
            val liveAnomalyFlag = evaluateAnomalyFlag(
                accuracyMeters = activeAcc,
                currentAltitude = activeAltitude,
                previousAltitude = previousLiveAltitude,
                nmeaFixQuality = resolvedFixQuality
            )

            val env = envMonitor.snapshot()

            trySend(
                LiveTelemetry(
                    hasFix = activeLocation != null,
                    isRawGpsFix = activeIsRawGps,
                    timestamp = activeLocation?.time ?: now,
                    activeLocationElapsedNanos = activeNanos,
                    latitude = activeLocation?.latitude,
                    longitude = activeLocation?.longitude,
                    horizontalAccuracyMeters = activeAcc,
                    verticalAccuracyMeters = verticalAcc,
                    rawGpsAccuracyMeters = rawAcc,
                    fusedAccuracyMeters = fusedAcc,
                    altitudeMeters = activeAltitude,
                    speedMps = activeLocation?.takeIf { it.hasSpeed() }?.speed,
                    bearingDegrees = activeLocation?.takeIf { it.hasBearing() }?.bearing,
                    provider = activeProvider,
                    satellites = latestSatellites,
                    rawMeasurements = if (measurementsFresh) latestRawMeasurements else emptyList(),
                    satellitesUsed = latestSatUsed,
                    satellitesVisible = latestSatVisible,
                    avgSnrDbHz = latestAvgCn0,
                    maxCn0DbHz = latestMaxCn0,
                    hdop = dop.hdop,
                    vdop = dop.vdop,
                    pdop = dop.pdop,
                    l1Used = latestL1Used,
                    l5Used = latestL5Used,
                    l5AvgCn0DbHz = latestL5AvgCn0,
                    gpsUsed = latestGpsUsed,
                    qzssUsed = latestQzssUsed,
                    glonassUsed = latestGlonassUsed,
                    galileoUsed = latestGalileoUsed,
                    beidouUsed = latestBeidouUsed,
                    nmeaFixQuality = resolvedFixQuality,
                    nmeaFixMode = if (nmeaFresh) nmeaFixMode else null,
                    multipathDetectedCount = if (measurementsFresh) latestMultipathCount else null,
                    adrValidCount = if (measurementsFresh) latestAdrValidCount else null,
                    hwClockDiscontinuityCount = if (measurementsFresh) latestHwClockDiscontinuityCount else null,
                    fusedLatitude = fusedLoc?.latitude,
                    fusedLongitude = fusedLoc?.longitude,
                    rawFusedDiffMeters = rawFusedDiff,
                    rawFixAgeMs = rawFixAgeMs,
                    fusedFixAgeMs = fusedFixAgeMs,
                    rawFusedTimeDiffMs = rawFusedTimeDiffMs,
                    rawFusedDiffTimeAlignedMeters = rawFusedDiffTimeAligned,
                    gnssStatusAgeMs = gnssStatusAgeMs,
                    multipathUnknownCount = if (measurementsFresh) latestMultipathUnknownCount else null,
                    multipathNotDetectedCount = if (measurementsFresh) latestMultipathNotDetectedCount else null,
                    clockBiasUncNs = if (measurementsFresh) latestClockBiasUncNs else null,
                    clockDriftUncNsps = if (measurementsFresh) latestClockDriftUncNsps else null,
                    adrCycleSlipCount = if (measurementsFresh) latestAdrCycleSlipCount else null,
                    adrResetCount = if (measurementsFresh) latestAdrResetCount else null,
                    prRateUncAvgMps = if (measurementsFresh) latestPrRateUncAvgMps else null,
                    svTimeUncAvgNs = if (measurementsFresh) latestSvTimeUncAvgNs else null,
                    lowElevUsedCount = latestLowElevUsedCount,
                    gstRmsMeters = if (gstFresh) nmeaGstRms else null,
                    gstLatErrMeters = if (gstFresh) nmeaGstLatErr else null,
                    gstLonErrMeters = if (gstFresh) nmeaGstLonErr else null,
                    gstAltErrMeters = if (gstFresh) nmeaGstAltErr else null,
                    isCharging = env.isCharging,
                    batteryTempC = env.batteryTempC,
                    screenOn = env.screenOn,
                    accelStd = env.accelStd,
                    anomalyFlag = liveAnomalyFlag,
                    googleLocationAccuracyOn = env.googleLocationAccuracyOn
                )
            )
        }

        // NMEA listener: PDOP/HDOP/VDOP + $xxGGA Fix Quality + $xxGSA Fix Mode + $xxGST error std devs
        val nmeaListener = OnNmeaMessageListener { message, _ ->
            val parsed = parseNmeaSentence(message) ?: return@OnNmeaMessageListener
            val now = System.currentTimeMillis()
            if (parsed.pdop != null || parsed.hdop != null || parsed.vdop != null) {
                nmeaDop = DopValues(
                    pdop = parsed.pdop ?: nmeaDop.pdop,
                    hdop = parsed.hdop ?: nmeaDop.hdop,
                    vdop = parsed.vdop ?: nmeaDop.vdop
                )
            }
            if (parsed.fixQuality != null) nmeaFixQuality = parsed.fixQuality
            if (parsed.fixMode != null) nmeaFixMode = parsed.fixMode
            if (parsed.pdop != null || parsed.hdop != null || parsed.vdop != null ||
                parsed.fixQuality != null || parsed.fixMode != null
            ) {
                lastNmeaTimeMs = now
            }
            if (parsed.gstRms != null || parsed.gstLatErr != null ||
                parsed.gstLonErr != null || parsed.gstAltErr != null
            ) {
                if (parsed.gstRms != null) nmeaGstRms = parsed.gstRms
                if (parsed.gstLatErr != null) nmeaGstLatErr = parsed.gstLatErr
                if (parsed.gstLonErr != null) nmeaGstLonErr = parsed.gstLonErr
                if (parsed.gstAltErr != null) nmeaGstAltErr = parsed.gstAltErr
                lastGstTimeMs = now
            }
            emitCurrent()
        }

        var nmeaRegistered = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                nmeaRegistered = locationManager.addNmeaListener(
                    ContextCompat.getMainExecutor(context),
                    nmeaListener
                )
            } else {
                @Suppress("DEPRECATION")
                nmeaRegistered = locationManager.addNmeaListener(
                    nmeaListener,
                    Handler(Looper.getMainLooper())
                )
            }
        }

        // GNSS Raw Measurements callback: Multipath breakdown, ADR states, clock & pseudorange uncertainties
        val measurementsCallback = object : GnssMeasurementsEvent.Callback() {
            override fun onGnssMeasurementsReceived(event: GnssMeasurementsEvent) {
                runCatching {
                    var multipathDetected = 0
                    var multipathUnknown = 0
                    var multipathNotDetected = 0
                    var adrValid = 0
                    var adrCycleSlip = 0
                    var adrReset = 0

                    var prRateUncSum = 0.0
                    var prRateUncCount = 0
                    var svTimeUncSum = 0.0
                    var svTimeUncCount = 0

                    val rawList = ArrayList<RawSatelliteMeasurement>(event.measurements.size)

                    for (m in event.measurements) {
                        when (m.multipathIndicator) {
                            GnssMeasurement.MULTIPATH_INDICATOR_DETECTED -> multipathDetected++
                            GnssMeasurement.MULTIPATH_INDICATOR_UNKNOWN -> multipathUnknown++
                            GnssMeasurement.MULTIPATH_INDICATOR_NOT_DETECTED -> multipathNotDetected++
                        }

                        val adrState = m.accumulatedDeltaRangeState
                        if ((adrState and GnssMeasurement.ADR_STATE_VALID) != 0) adrValid++
                        if ((adrState and GnssMeasurement.ADR_STATE_CYCLE_SLIP) != 0) adrCycleSlip++
                        if ((adrState and GnssMeasurement.ADR_STATE_RESET) != 0) adrReset++

                        val prUnc = m.pseudorangeRateUncertaintyMetersPerSecond
                            .takeIf { it.isFinite() && it >= 0.0 }
                        if (prUnc != null) {
                            prRateUncSum += prUnc
                            prRateUncCount++
                        }

                        val svTimeUnc = m.receivedSvTimeUncertaintyNanos.takeIf { it >= 0L }
                        if (svTimeUnc != null) {
                            svTimeUncSum += svTimeUnc.toDouble()
                            svTimeUncCount++
                        }

                        val carrierFreqHz = if (
                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                            m.hasCarrierFrequencyHz()
                        ) {
                            m.carrierFrequencyHz.takeIf { it.isFinite() && it > 0f }
                        } else {
                            null
                        }

                        val cn0 = m.cn0DbHz.toFloat().takeIf { it.isFinite() && it > 0f }

                        rawList.add(
                            RawSatelliteMeasurement(
                                constellation = mapConstellation(m.constellationType),
                                svid = m.svid,
                                carrierFrequencyHz = carrierFreqHz,
                                cn0DbHz = cn0,
                                multipathIndicator = m.multipathIndicator,
                                adrState = adrState,
                                prRateUncMps = prUnc,
                                svTimeUncNs = svTimeUnc
                            )
                        )
                    }

                    val clock = event.clock
                    latestMultipathCount = multipathDetected
                    latestMultipathUnknownCount = multipathUnknown
                    latestMultipathNotDetectedCount = multipathNotDetected
                    latestAdrValidCount = adrValid
                    latestAdrCycleSlipCount = adrCycleSlip
                    latestAdrResetCount = adrReset
                    latestHwClockDiscontinuityCount = clock.hardwareClockDiscontinuityCount
                    latestClockBiasUncNs = if (clock.hasBiasUncertaintyNanos()) {
                        clock.biasUncertaintyNanos.takeIf { it.isFinite() && it >= 0.0 }
                    } else {
                        null
                    }
                    latestClockDriftUncNsps = if (clock.hasDriftUncertaintyNanosPerSecond()) {
                        clock.driftUncertaintyNanosPerSecond.takeIf { it.isFinite() && it >= 0.0 }
                    } else {
                        null
                    }
                    latestPrRateUncAvgMps = if (prRateUncCount > 0) prRateUncSum / prRateUncCount else null
                    latestSvTimeUncAvgNs = if (svTimeUncCount > 0) svTimeUncSum / svTimeUncCount else null
                    latestRawMeasurements = rawList
                    lastMeasurementsReceivedMs = System.currentTimeMillis()
                    emitCurrent()
                }
            }
        }

        var measurementsRegistered = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                measurementsRegistered = locationManager.registerGnssMeasurementsCallback(
                    ContextCompat.getMainExecutor(context),
                    measurementsCallback
                )
            } else {
                @Suppress("DEPRECATION")
                measurementsRegistered = locationManager.registerGnssMeasurementsCallback(
                    measurementsCallback,
                    Handler(Looper.getMainLooper())
                )
            }
        }

        // GNSS satellite status callback (API 24+, carrier frequency API 26+)
        val gnssCallback = object : GnssStatus.Callback() {
            override fun onSatelliteStatusChanged(status: GnssStatus) {
                gnssStatusReceived = true
                lastGnssStatusElapsedNanos = SystemClock.elapsedRealtimeNanos()
                val count = status.satelliteCount
                val list = ArrayList<SatelliteInfo>(count)
                var usedCount = 0
                var usedCn0Sum = 0f
                var usedCn0Count = 0
                var allCn0Sum = 0f
                var allCn0Count = 0
                var maxCn0 = 0f
                var lowElevUsed = 0

                val hasFreqSupport = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                var l1UsedCount = 0
                var l5UsedCount = 0
                var l5Cn0Sum = 0f
                var l5Cn0Samples = 0
                var gpsUsedCount = 0
                var qzssUsedCount = 0
                var glonassUsedCount = 0
                var galileoUsedCount = 0
                var beidouUsedCount = 0

                for (i in 0 until count) {
                    val used = status.usedInFix(i)
                    val cn0 = status.getCn0DbHz(i)
                    val elev = status.getElevationDegrees(i)
                    val constellation = mapConstellation(status.getConstellationType(i))
                    val freqHz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && status.hasCarrierFrequencyHz(i)) {
                        status.getCarrierFrequencyHz(i)
                    } else {
                        null
                    }

                    if (used) {
                        usedCount++
                        if (elev.isFinite() && elev < 15f) {
                            lowElevUsed++
                        }
                        when (constellation) {
                            GnssConstellation.GPS -> gpsUsedCount++
                            GnssConstellation.QZSS -> qzssUsedCount++
                            GnssConstellation.GLONASS -> glonassUsedCount++
                            GnssConstellation.GALILEO -> galileoUsedCount++
                            GnssConstellation.BEIDOU -> beidouUsedCount++
                            GnssConstellation.OTHER -> Unit
                        }
                        if (freqHz != null) {
                            when (classifyFrequencyBand(freqHz)) {
                                GnssFrequencyBand.L1 -> l1UsedCount++
                                GnssFrequencyBand.L5 -> {
                                    l5UsedCount++
                                    if (cn0 > 0f) {
                                        l5Cn0Sum += cn0
                                        l5Cn0Samples++
                                    }
                                }
                                GnssFrequencyBand.OTHER -> Unit
                            }
                        }
                    }

                    if (cn0 > 0f) {
                        allCn0Sum += cn0
                        allCn0Count++
                        if (cn0 > maxCn0) maxCn0 = cn0
                        if (used) {
                            usedCn0Sum += cn0
                            usedCn0Count++
                        }
                    }
                    list.add(
                        SatelliteInfo(
                            svid = status.getSvid(i),
                            constellation = constellation,
                            elevationDegrees = elev,
                            azimuthDegrees = status.getAzimuthDegrees(i),
                            cn0DbHz = cn0,
                            usedInFix = used,
                            carrierFrequencyHz = freqHz
                        )
                    )
                }

                latestSatellites = list
                latestSatUsed = usedCount
                latestSatVisible = count
                latestLowElevUsedCount = lowElevUsed
                latestAvgCn0 = when {
                    usedCn0Count > 0 -> usedCn0Sum / usedCn0Count
                    allCn0Count > 0 -> allCn0Sum / allCn0Count
                    else -> null
                }
                latestMaxCn0 = if (maxCn0 > 0f) maxCn0 else null

                if (hasFreqSupport) {
                    latestL1Used = l1UsedCount
                    latestL5Used = l5UsedCount
                    latestL5AvgCn0 = if (l5Cn0Samples > 0) l5Cn0Sum / l5Cn0Samples else null
                } else {
                    latestL1Used = null
                    latestL5Used = null
                    latestL5AvgCn0 = null
                }
                latestGpsUsed = gpsUsedCount
                latestQzssUsed = qzssUsedCount
                latestGlonassUsed = glonassUsedCount
                latestGalileoUsed = galileoUsedCount
                latestBeidouUsed = beidouUsedCount

                val usedSatellites = list.filter { it.usedInFix }
                computedDop = computeGeometricDop(
                    if (usedSatellites.size >= 4) usedSatellites else emptyList()
                )
                emitCurrent()
            }
        }

        var gnssRegistered = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                gnssRegistered = locationManager.registerGnssStatusCallback(
                    ContextCompat.getMainExecutor(context),
                    gnssCallback
                )
            } else {
                @Suppress("DEPRECATION")
                gnssRegistered = locationManager.registerGnssStatusCallback(
                    gnssCallback,
                    Handler(Looper.getMainLooper())
                )
            }
        }

        // Direct hardware GNSS listener (Raw GPS ONLY — requested at <= 1000ms to prevent 2s stale age)
        val directGpsListener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                latestRawGpsLocation = location
                lastRawGpsReceivedMs = System.currentTimeMillis()
                emitCurrent()
            }

            @Deprecated("Deprecated in Android API")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
            override fun onProviderEnabled(provider: String) = Unit
            override fun onProviderDisabled(provider: String) {
                latestRawGpsLocation = null
                lastRawGpsReceivedMs = 0L
                emitCurrent()
            }
        }

        val hardwareRequestIntervalMs = intervalMs.coerceIn(500L, 1_000L)
        var directRegistered = false
        runCatching {
            if (locationManager.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    hardwareRequestIntervalMs,
                    0f,
                    directGpsListener,
                    Looper.getMainLooper()
                )
                directRegistered = true
            }
        }

        // FusedLocationProviderClient kept strictly separate from raw GPS, with rolling 10s timestamped history
        val fusedCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                latestFusedLocation = loc
                lastFusedReceivedMs = System.currentTimeMillis()
                if (loc.elapsedRealtimeNanos > 0L) {
                    val sample = loc.toTimestamped()
                    if (fusedHistory.isEmpty() || fusedHistory.last().elapsedNanos != sample.elapsedNanos) {
                        fusedHistory.addLast(sample)
                        val cutoffNanos = sample.elapsedNanos - FUSED_HISTORY_WINDOW_NANOS
                        while (fusedHistory.isNotEmpty() && fusedHistory.first().elapsedNanos < cutoffNanos) {
                            fusedHistory.removeFirst()
                        }
                        while (fusedHistory.size > MAX_FUSED_HISTORY) {
                            fusedHistory.removeFirst()
                        }
                    }
                }
                emitCurrent()
            }
        }

        var fusedRegistered = false
        runCatching {
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, hardwareRequestIntervalMs)
                .setMinUpdateIntervalMillis((hardwareRequestIntervalMs / 2L).coerceAtLeast(250L))
                .setMaxUpdateDelayMillis(0L)
                .setGranularity(Granularity.GRANULARITY_FINE)
                .setWaitForAccurateLocation(false)
                .build()

            fusedClient.requestLocationUpdates(
                request,
                fusedCallback,
                Looper.getMainLooper()
            )
            fusedRegistered = true
        }

        emitCurrent()

        awaitClose {
            envMonitor.stop()
            if (nmeaRegistered) {
                runCatching { locationManager.removeNmeaListener(nmeaListener) }
            }
            if (measurementsRegistered) {
                runCatching { locationManager.unregisterGnssMeasurementsCallback(measurementsCallback) }
            }
            if (gnssRegistered) {
                runCatching { locationManager.unregisterGnssStatusCallback(gnssCallback) }
            }
            if (directRegistered) {
                runCatching { locationManager.removeUpdates(directGpsListener) }
            }
            if (fusedRegistered) {
                runCatching { fusedClient.removeLocationUpdates(fusedCallback) }
            }
        }
    }

    private fun mapConstellation(type: Int): GnssConstellation = when (type) {
        GnssStatus.CONSTELLATION_GPS -> GnssConstellation.GPS
        GnssStatus.CONSTELLATION_QZSS -> GnssConstellation.QZSS
        GnssStatus.CONSTELLATION_GLONASS -> GnssConstellation.GLONASS
        GnssStatus.CONSTELLATION_GALILEO -> GnssConstellation.GALILEO
        GnssStatus.CONSTELLATION_BEIDOU -> GnssConstellation.BEIDOU
        else -> GnssConstellation.OTHER
    }

    companion object {
        private const val FUSED_HISTORY_WINDOW_NANOS = 10_000_000_000L
        private const val MAX_FUSED_HISTORY = 30
        private const val TIME_ALIGN_MAX_GAP_NANOS = 5_000_000_000L

        const val ANOMALY_ACCURACY_THRESHOLD_M = 20f
        const val ANOMALY_ALTITUDE_JUMP_M = 30.0

        /**
         * Classifies a GNSS carrier frequency (Hz) into L1 (~1550-1620 MHz), L5 (~1160-1210 MHz), or OTHER.
         */
        fun classifyFrequencyBand(carrierFrequencyHz: Float): GnssFrequencyBand {
            val mhz = carrierFrequencyHz / 1_000_000f
            return when {
                mhz in 1550f..1620f -> GnssFrequencyBand.L1
                mhz in 1160f..1210f -> GnssFrequencyBand.L5
                else -> GnssFrequencyBand.OTHER
            }
        }

        /**
         * Evaluates anomaly reasons for a point:
         * - ACCURACY>20m: horizontal accuracy > 20m
         * - ALT_JUMP: altitude jump >= 30m compared to previous altitude
         * - NMEA_INVALID: NMEA GGA Fix Quality == 0
         */
        fun evaluateAnomalyFlag(
            accuracyMeters: Float?,
            currentAltitude: Double?,
            previousAltitude: Double?,
            nmeaFixQuality: Int?
        ): String {
            val reasons = ArrayList<String>(3)
            if (accuracyMeters != null && accuracyMeters.isFinite() && accuracyMeters > ANOMALY_ACCURACY_THRESHOLD_M) {
                reasons.add("ACCURACY>20m")
            }
            if (
                currentAltitude != null && previousAltitude != null &&
                currentAltitude.isFinite() && previousAltitude.isFinite() &&
                abs(currentAltitude - previousAltitude) >= ANOMALY_ALTITUDE_JUMP_M
            ) {
                reasons.add("ALT_JUMP")
            }
            if (nmeaFixQuality == 0) {
                reasons.add("NMEA_INVALID")
            }
            return reasons.joinToString(";")
        }

        /**
         * Computes time-aligned distance (meters) between a Raw GPS fix and the Fused history.
         * 1. If Fused samples bracket raw.elapsedNanos within 5s, linearly interpolates Fused (lat, lon)
         *    at raw.elapsedNanos.
         * 2. Otherwise takes the nearest Fused sample within 5s and projects along velocity/bearing
         *    when |dt| > 150ms and speed is available, removing "speed × 1s" false divergence.
         */
        fun computeTimeAlignedDiffMeters(
            raw: TimestampedLocation,
            fusedHistory: List<TimestampedLocation>
        ): Float? {
            if (raw.elapsedNanos <= 0L || fusedHistory.isEmpty()) return null
            val valid = fusedHistory
                .filter { it.elapsedNanos > 0L && abs(raw.elapsedNanos - it.elapsedNanos) <= TIME_ALIGN_MAX_GAP_NANOS }
                .sortedBy { it.elapsedNanos }
            if (valid.isEmpty()) return null

            val before = valid.lastOrNull { it.elapsedNanos <= raw.elapsedNanos }
            val after = valid.firstOrNull { it.elapsedNanos >= raw.elapsedNanos }

            if (before != null && after != null && after.elapsedNanos > before.elapsedNanos) {
                val span = after.elapsedNanos - before.elapsedNanos
                if (span <= TIME_ALIGN_MAX_GAP_NANOS) {
                    val ratio = (raw.elapsedNanos - before.elapsedNanos).toDouble() / span.toDouble()
                    val interpLat = before.latitude + (after.latitude - before.latitude) * ratio
                    val interpLon = before.longitude + (after.longitude - before.longitude) * ratio
                    return haversineDistanceMeters(raw.latitude, raw.longitude, interpLat, interpLon)
                        .takeIf { it.isFinite() && it >= 0f }
                }
            }

            val closest = valid.minByOrNull { abs(raw.elapsedNanos - it.elapsedNanos) } ?: return null
            val dtSec = (raw.elapsedNanos - closest.elapsedNanos) / 1_000_000_000.0
            val speed = closest.speedMps?.takeIf { it.isFinite() && it >= 0.5f }
                ?: raw.speedMps?.takeIf { it.isFinite() && it >= 0.5f }
            val bearing = closest.bearingDegrees?.takeIf { it.isFinite() }
                ?: raw.bearingDegrees?.takeIf { it.isFinite() }

            if (abs(dtSec) > 0.15 && speed != null && bearing != null) {
                val distM = speed.toDouble() * dtSec
                val bearingRad = Math.toRadians(bearing.toDouble())
                val dNorth = distM * cos(bearingRad)
                val dEast = distM * sin(bearingRad)
                val latRad = Math.toRadians(closest.latitude)
                val cosLat = cos(latRad).let { if (abs(it) < 0.01) 0.01 else it }
                val projLat = closest.latitude + dNorth / 111_320.0
                val projLon = closest.longitude + dEast / (111_320.0 * cosLat)
                return haversineDistanceMeters(raw.latitude, raw.longitude, projLat, projLon)
                    .takeIf { it.isFinite() && it >= 0f }
            }

            return haversineDistanceMeters(raw.latitude, raw.longitude, closest.latitude, closest.longitude)
                .takeIf { it.isFinite() && it >= 0f }
        }

        /**
         * Joins GnssStatus satellites with latest GnssMeasurements raw entries by (constellation, svid, band)
         * to produce rows for the anomaly-only full satellite snapshot CSV.
         */
        fun buildAnomalySnapshots(
            sessionId: Long,
            mainIndex: Int,
            timestamp: Long,
            satellites: List<SatelliteInfo>,
            rawMeasurements: List<RawSatelliteMeasurement>
        ): List<AnomalySatelliteSnapshot> {
            val matchedRawIndices = HashSet<Int>()
            val result = ArrayList<AnomalySatelliteSnapshot>(satellites.size + rawMeasurements.size)

            for (sat in satellites) {
                val satBand = sat.carrierFrequencyHz?.let { classifyFrequencyBand(it) }
                // Exact match on (constellation, svid, frequency band) first
                var matchIdx = -1
                if (satBand != null) {
                    for (i in rawMeasurements.indices) {
                        if (i in matchedRawIndices) continue
                        val rm = rawMeasurements[i]
                        if (rm.constellation == sat.constellation &&
                            rm.svid == sat.svid &&
                            rm.carrierFrequencyHz?.let { classifyFrequencyBand(it) } == satBand
                        ) {
                            matchIdx = i
                            break
                        }
                    }
                }
                // Fallback match on (constellation, svid)
                if (matchIdx == -1) {
                    for (i in rawMeasurements.indices) {
                        if (i in matchedRawIndices) continue
                        val rm = rawMeasurements[i]
                        if (rm.constellation == sat.constellation && rm.svid == sat.svid) {
                            matchIdx = i
                            break
                        }
                    }
                }

                val rawMatch = if (matchIdx >= 0) {
                    matchedRawIndices.add(matchIdx)
                    rawMeasurements[matchIdx]
                } else {
                    null
                }

                val freqHz = sat.carrierFrequencyHz ?: rawMatch?.carrierFrequencyHz
                result.add(
                    AnomalySatelliteSnapshot(
                        sessionId = sessionId,
                        mainIndex = mainIndex,
                        timestamp = timestamp,
                        constellation = sat.constellation.label,
                        svid = sat.svid,
                        carrierFreqMhz = freqHz?.let { it / 1_000_000f },
                        elevDeg = sat.elevationDegrees.takeIf { it.isFinite() },
                        azimDeg = sat.azimuthDegrees.takeIf { it.isFinite() },
                        cn0DbHz = sat.cn0DbHz.takeIf { it.isFinite() && it > 0f } ?: rawMatch?.cn0DbHz,
                        usedInFix = if (sat.usedInFix) 1 else 0,
                        multipathIndicator = rawMatch?.multipathIndicator,
                        adrState = rawMatch?.adrState,
                        prRateUncMps = rawMatch?.prRateUncMps,
                        svTimeUncNs = rawMatch?.svTimeUncNs
                    )
                )
            }

            // Include any raw measurements not represented in GnssStatus (e.g., during transient 0-sat drops)
            for (i in rawMeasurements.indices) {
                if (i in matchedRawIndices) continue
                val rm = rawMeasurements[i]
                result.add(
                    AnomalySatelliteSnapshot(
                        sessionId = sessionId,
                        mainIndex = mainIndex,
                        timestamp = timestamp,
                        constellation = rm.constellation.label,
                        svid = rm.svid,
                        carrierFreqMhz = rm.carrierFrequencyHz?.let { it / 1_000_000f },
                        elevDeg = null,
                        azimDeg = null,
                        cn0DbHz = rm.cn0DbHz,
                        usedInFix = null,
                        multipathIndicator = rm.multipathIndicator,
                        adrState = rm.adrState,
                        prRateUncMps = rm.prRateUncMps,
                        svTimeUncNs = rm.svTimeUncNs
                    )
                )
            }

            return result
        }

        /**
         * Parses DOP values, GGA Fix Quality, GSA Fix Mode, and GST error estimates from NMEA 0183 sentences.
         */
        fun parseNmeaSentence(sentence: String): NmeaParsedData? {
            val cleaned = sentence.trim().substringBefore('*')
            if (!cleaned.startsWith("$") || cleaned.length < 7) return null
            val parts = cleaned.split(',')
            val header = parts[0].uppercase()

            return when {
                header.endsWith("GSA") && parts.size >= 18 -> {
                    val fixMode = parts.getOrNull(2)?.toIntOrNull()?.takeIf { it in 1..3 }
                    val pdop = parts.getOrNull(15)?.toFloatOrNull()?.takeIf { it in 0.1f..99.9f }
                    val hdop = parts.getOrNull(16)?.toFloatOrNull()?.takeIf { it in 0.1f..99.9f }
                    val vdop = parts.getOrNull(17)?.toFloatOrNull()?.takeIf { it in 0.1f..99.9f }
                    if (fixMode != null || pdop != null || hdop != null || vdop != null) {
                        NmeaParsedData(pdop = pdop, hdop = hdop, vdop = vdop, fixMode = fixMode)
                    } else null
                }

                header.endsWith("GGA") && parts.size >= 9 -> {
                    val fixQuality = parts.getOrNull(6)?.toIntOrNull()?.takeIf { it in 0..9 }
                    val hdop = parts.getOrNull(8)?.toFloatOrNull()?.takeIf { it in 0.1f..99.9f }
                    if (fixQuality != null || hdop != null) {
                        NmeaParsedData(hdop = hdop, fixQuality = fixQuality)
                    } else null
                }

                header.endsWith("GST") && parts.size >= 9 -> {
                    val rms = parts.getOrNull(2)?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }
                    val latErr = parts.getOrNull(6)?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }
                    val lonErr = parts.getOrNull(7)?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }
                    val altErr = parts.getOrNull(8)?.toFloatOrNull()?.takeIf { it.isFinite() && it >= 0f }
                    if (rms != null || latErr != null || lonErr != null || altErr != null) {
                        NmeaParsedData(
                            gstRms = rms,
                            gstLatErr = latErr,
                            gstLonErr = lonErr,
                            gstAltErr = altErr
                        )
                    } else null
                }

                else -> null
            }
        }

        fun parseNmeaDop(sentence: String): DopValues? {
            val parsed = parseNmeaSentence(sentence) ?: return null
            if (parsed.pdop == null && parsed.hdop == null && parsed.vdop == null) return null
            return DopValues(pdop = parsed.pdop, hdop = parsed.hdop, vdop = parsed.vdop)
        }

        /**
         * Pure-JVM Haversine distance (meters) useful for unit tests and time-aligned comparison.
         */
        fun haversineDistanceMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Float {
            val earthRadius = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
            val c = 2 * atan2(sqrt(a), sqrt(1 - a))
            return (earthRadius * c).toFloat()
        }

        fun computeGeometricDop(satellites: List<SatelliteInfo>): DopValues {
            if (satellites.size < 4) return DopValues()

            val hth = Array(4) { DoubleArray(4) }
            for (sat in satellites) {
                val elRad = Math.toRadians(sat.elevationDegrees.coerceIn(0f, 90f).toDouble())
                val azRad = Math.toRadians(sat.azimuthDegrees.toDouble())
                val cosEl = cos(elRad)
                val row = doubleArrayOf(
                    cosEl * sin(azRad),
                    cosEl * cos(azRad),
                    sin(elRad),
                    1.0
                )
                for (r in 0 until 4) {
                    for (c in 0 until 4) {
                        hth[r][c] += row[r] * row[c]
                    }
                }
            }

            val q = invert4x4(hth) ?: return DopValues()
            val q00 = q[0][0]
            val q11 = q[1][1]
            val q22 = q[2][2]
            if (q00 < 0.0 || q11 < 0.0 || q22 < 0.0) return DopValues()

            val hdop = sqrt(q00 + q11).toFloat().takeIf { it.isFinite() && it in 0.1f..99.9f }
            val vdop = sqrt(q22).toFloat().takeIf { it.isFinite() && it in 0.1f..99.9f }
            val pdop = sqrt(q00 + q11 + q22).toFloat().takeIf { it.isFinite() && it in 0.1f..99.9f }
            return DopValues(pdop = pdop, hdop = hdop, vdop = vdop)
        }

        private fun invert4x4(matrix: Array<DoubleArray>): Array<DoubleArray>? {
            val aug = Array(4) { r ->
                DoubleArray(8) { c ->
                    when {
                        c < 4 -> matrix[r][c]
                        c - 4 == r -> 1.0
                        else -> 0.0
                    }
                }
            }

            for (col in 0 until 4) {
                var pivotRow = col
                var maxAbs = abs(aug[col][col])
                for (r in col + 1 until 4) {
                    val candidate = abs(aug[r][col])
                    if (candidate > maxAbs) {
                        maxAbs = candidate
                        pivotRow = r
                    }
                }
                if (maxAbs < 1e-9) return null
                if (pivotRow != col) {
                    val tmp = aug[col]
                    aug[col] = aug[pivotRow]
                    aug[pivotRow] = tmp
                }
                val pivot = aug[col][col]
                for (c in 0 until 8) {
                    aug[col][c] /= pivot
                }
                for (r in 0 until 4) {
                    if (r != col) {
                        val factor = aug[r][col]
                        if (factor != 0.0) {
                            for (c in 0 until 8) {
                                aug[r][c] -= factor * aug[col][c]
                            }
                        }
                    }
                }
            }

            return Array(4) { r -> DoubleArray(4) { c -> aug[r][c + 4] } }
        }
    }
}
