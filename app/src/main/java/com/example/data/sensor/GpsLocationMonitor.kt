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
import com.example.data.local.GnssConstellation
import com.example.data.local.GnssFrequencyBand
import com.example.data.local.LiveTelemetry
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
    val fixMode: Int? = null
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
        var latestSatellites: List<SatelliteInfo> = emptyList()
        var latestSatUsed = 0
        var latestSatVisible = 0
        var gnssStatusReceived = false
        var latestAvgCn0: Float? = null
        var latestMaxCn0: Float? = null

        // Frequency band & constellation breakdown
        var latestL1Used: Int? = null
        var latestL5Used: Int? = null
        var latestL5AvgCn0: Float? = null
        var latestGpsUsed = 0
        var latestQzssUsed = 0
        var latestGlonassUsed = 0
        var latestGalileoUsed = 0
        var latestBeidouUsed = 0

        // Raw GNSS Measurements anomalies
        var latestMultipathCount: Int? = null
        var latestAdrValidCount: Int? = null
        var latestHwClockDiscontinuityCount: Int? = null
        var lastMeasurementsReceivedMs = 0L

        // Strictly separated hardware GNSS (GPS_PROVIDER) vs Fused (Wi-Fi/Cell/Sensor) locations
        var latestRawGpsLocation: Location? = null
        var lastRawGpsReceivedMs = 0L
        var latestFusedLocation: Location? = null
        var lastFusedReceivedMs = 0L

        // NMEA DOP & Fix Quality / Fix Mode
        var nmeaDop = DopValues()
        var nmeaFixQuality: Int? = null
        var nmeaFixMode: Int? = null
        var lastNmeaTimeMs = 0L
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

            // WGS-84 distance between Raw GPS and Fused location when both are available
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

            // Compute monotonic Fix Age (ms) even for stale cached locations so user can spot stale reuse
            val rawFixAgeMs = computeFixAgeMs(latestRawGpsLocation, nowElapsedNanos)
            val fusedFixAgeMs = computeFixAgeMs(latestFusedLocation, nowElapsedNanos)

            val nmeaFresh = (now - lastNmeaTimeMs) <= 6_000L
            val measurementsFresh = (now - lastMeasurementsReceivedMs) <= 6_000L
            val dop = resolveCurrentDop(now)

            trySend(
                LiveTelemetry(
                    hasFix = activeLocation != null,
                    isRawGpsFix = activeIsRawGps,
                    timestamp = activeLocation?.time ?: now,
                    latitude = activeLocation?.latitude,
                    longitude = activeLocation?.longitude,
                    horizontalAccuracyMeters = activeLocation?.takeIf { it.hasAccuracy() }?.accuracy,
                    verticalAccuracyMeters = verticalAcc,
                    rawGpsAccuracyMeters = rawAcc,
                    fusedAccuracyMeters = fusedAcc,
                    altitudeMeters = activeLocation?.takeIf { it.hasAltitude() }?.altitude,
                    speedMps = activeLocation?.takeIf { it.hasSpeed() }?.speed,
                    bearingDegrees = activeLocation?.takeIf { it.hasBearing() }?.bearing,
                    provider = activeProvider,
                    satellites = latestSatellites,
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
                    nmeaFixQuality = if (nmeaFresh) nmeaFixQuality else null,
                    nmeaFixMode = if (nmeaFresh) nmeaFixMode else null,
                    multipathDetectedCount = if (measurementsFresh) latestMultipathCount else null,
                    adrValidCount = if (measurementsFresh) latestAdrValidCount else null,
                    hwClockDiscontinuityCount = if (measurementsFresh) latestHwClockDiscontinuityCount else null,
                    fusedLatitude = fusedLoc?.latitude,
                    fusedLongitude = fusedLoc?.longitude,
                    rawFusedDiffMeters = rawFusedDiff,
                    rawFixAgeMs = rawFixAgeMs,
                    fusedFixAgeMs = fusedFixAgeMs
                )
            )
        }

        // NMEA listener: PDOP/HDOP/VDOP + $xxGGA Fix Quality + $xxGSA Fix Mode
        val nmeaListener = OnNmeaMessageListener { message, _ ->
            val parsed = parseNmeaSentence(message) ?: return@OnNmeaMessageListener
            nmeaDop = DopValues(
                pdop = parsed.pdop ?: nmeaDop.pdop,
                hdop = parsed.hdop ?: nmeaDop.hdop,
                vdop = parsed.vdop ?: nmeaDop.vdop
            )
            if (parsed.fixQuality != null) nmeaFixQuality = parsed.fixQuality
            if (parsed.fixMode != null) nmeaFixMode = parsed.fixMode
            lastNmeaTimeMs = System.currentTimeMillis()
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

        // GNSS Raw Measurements callback: Multipath / ADR Carrier Phase Lock / Hardware Clock Discontinuity
        val measurementsCallback = object : GnssMeasurementsEvent.Callback() {
            override fun onGnssMeasurementsReceived(event: GnssMeasurementsEvent) {
                var multipathCount = 0
                var adrValidCount = 0
                for (m in event.measurements) {
                    if (m.multipathIndicator == GnssMeasurement.MULTIPATH_INDICATOR_DETECTED) {
                        multipathCount++
                    }
                    if ((m.accumulatedDeltaRangeState and GnssMeasurement.ADR_STATE_VALID) != 0) {
                        adrValidCount++
                    }
                }
                latestMultipathCount = multipathCount
                latestAdrValidCount = adrValidCount
                latestHwClockDiscontinuityCount = event.clock.hardwareClockDiscontinuityCount
                lastMeasurementsReceivedMs = System.currentTimeMillis()
                emitCurrent()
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
                val count = status.satelliteCount
                val list = ArrayList<SatelliteInfo>(count)
                var usedCount = 0
                var usedCn0Sum = 0f
                var usedCn0Count = 0
                var allCn0Sum = 0f
                var allCn0Count = 0
                var maxCn0 = 0f

                var hasFreqSupport = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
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
                    val constellation = mapConstellation(status.getConstellationType(i))
                    val freqHz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && status.hasCarrierFrequencyHz(i)) {
                        status.getCarrierFrequencyHz(i)
                    } else {
                        null
                    }

                    if (used) {
                        usedCount++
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
                            elevationDegrees = status.getElevationDegrees(i),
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

        // Direct hardware GNSS listener (Raw GPS ONLY — never Wi-Fi/Cell)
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

        var directRegistered = false
        runCatching {
            if (locationManager.allProviders.contains(LocationManager.GPS_PROVIDER)) {
                locationManager.requestLocationUpdates(
                    LocationManager.GPS_PROVIDER,
                    intervalMs.coerceAtLeast(500L),
                    0f,
                    directGpsListener,
                    Looper.getMainLooper()
                )
                directRegistered = true
            }
        }

        // FusedLocationProviderClient kept strictly separate from raw GPS
        val fusedCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                latestFusedLocation = loc
                lastFusedReceivedMs = System.currentTimeMillis()
                emitCurrent()
            }
        }

        var fusedRegistered = false
        runCatching {
            val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs.coerceAtLeast(500L))
                .setMinUpdateIntervalMillis((intervalMs / 2L).coerceAtLeast(300L))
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
         * Parses DOP values, GGA Fix Quality, and GSA Fix Mode from NMEA 0183 sentences.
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

                else -> null
            }
        }

        fun parseNmeaDop(sentence: String): DopValues? {
            val parsed = parseNmeaSentence(sentence) ?: return null
            if (parsed.pdop == null && parsed.hdop == null && parsed.vdop == null) return null
            return DopValues(pdop = parsed.pdop, hdop = parsed.hdop, vdop = parsed.vdop)
        }

        /**
         * Pure-JVM Haversine distance (meters) useful for unit tests alongside Location.distanceBetween on device.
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
