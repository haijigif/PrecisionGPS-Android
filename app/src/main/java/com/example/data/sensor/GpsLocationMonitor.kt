package com.example.data.sensor

import android.annotation.SuppressLint
import android.content.Context
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.OnNmeaMessageListener
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.example.data.local.GnssConstellation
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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

data class DopValues(
    val pdop: Float? = null,
    val hdop: Float? = null,
    val vdop: Float? = null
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

        // Strictly separated hardware GNSS (GPS_PROVIDER) vs Fused (Wi-Fi/Cell/Sensor) locations
        var latestRawGpsLocation: Location? = null
        var lastRawGpsReceivedMs = 0L
        var latestFusedLocation: Location? = null
        var lastFusedReceivedMs = 0L

        var nmeaDop = DopValues()
        var lastNmeaDopTimeMs = 0L
        var computedDop = DopValues()

        val staleLimitMs = max(intervalMs * 4L, 8_000L)

        fun isRawGpsFresh(now: Long): Boolean {
            val rawLoc = latestRawGpsLocation ?: return false
            val ageOk = (now - lastRawGpsReceivedMs) <= staleLimitMs
            // If GNSS hardware explicitly reports 0 satellites used in fix and no brand-new GPS fix arrived,
            // do not present stale GPS coordinates as an active raw GPS lock.
            val satOk = !gnssStatusReceived || latestSatUsed > 0 || (now - lastRawGpsReceivedMs) <= 2_000L
            return ageOk && satOk && rawLoc.hasAccuracy()
        }

        fun isFusedFresh(now: Long): Boolean {
            val fusedLoc = latestFusedLocation ?: return false
            return (now - lastFusedReceivedMs) <= max(staleLimitMs, 15_000L) && fusedLoc.hasAccuracy()
        }

        fun resolveCurrentDop(now: Long): DopValues {
            val nmeaFresh = (now - lastNmeaDopTimeMs) <= 6_000L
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

        fun emitCurrent() {
            val now = System.currentTimeMillis()
            val rawFresh = isRawGpsFresh(now)
            val fusedFresh = isFusedFresh(now)

            val rawAcc = if (rawFresh) latestRawGpsLocation?.accuracy else null
            val fusedAcc = if (fusedFresh) latestFusedLocation?.accuracy else null

            val activeLocation: Location?
            val activeIsRawGps: Boolean
            val activeProvider: String

            if (rawGpsOnly) {
                if (rawFresh) {
                    activeLocation = latestRawGpsLocation
                    activeIsRawGps = true
                    activeProvider = "gps"
                } else {
                    activeLocation = null
                    activeIsRawGps = false
                    activeProvider = ""
                }
            } else {
                if (rawFresh) {
                    activeLocation = latestRawGpsLocation
                    activeIsRawGps = true
                    activeProvider = "gps"
                } else if (fusedFresh) {
                    activeLocation = latestFusedLocation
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
                    pdop = dop.pdop
                )
            )
        }

        // NMEA listener to capture real receiver PDOP / HDOP / VDOP from $xxGSA and $xxGGA sentences
        val nmeaListener = OnNmeaMessageListener { message, _ ->
            val parsed = parseNmeaDop(message) ?: return@OnNmeaMessageListener
            nmeaDop = DopValues(
                pdop = parsed.pdop ?: nmeaDop.pdop,
                hdop = parsed.hdop ?: nmeaDop.hdop,
                vdop = parsed.vdop ?: nmeaDop.vdop
            )
            lastNmeaDopTimeMs = System.currentTimeMillis()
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

        // GNSS satellite status callback (API 24+)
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

                for (i in 0 until count) {
                    val used = status.usedInFix(i)
                    val cn0 = status.getCn0DbHz(i)
                    if (used) usedCount++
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
                            constellation = mapConstellation(status.getConstellationType(i)),
                            elevationDegrees = status.getElevationDegrees(i),
                            azimuthDegrees = status.getAzimuthDegrees(i),
                            cn0DbHz = cn0,
                            usedInFix = used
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
        fun parseNmeaDop(sentence: String): DopValues? {
            val cleaned = sentence.trim().substringBefore('*')
            if (!cleaned.startsWith("$") || cleaned.length < 7) return null
            val parts = cleaned.split(',')
            val header = parts[0].uppercase()

            return when {
                header.endsWith("GSA") && parts.size >= 18 -> {
                    val pdop = parts.getOrNull(15)?.toFloatOrNull()?.takeIf { it in 0.1f..99.9f }
                    val hdop = parts.getOrNull(16)?.toFloatOrNull()?.takeIf { it in 0.1f..99.9f }
                    val vdop = parts.getOrNull(17)?.toFloatOrNull()?.takeIf { it in 0.1f..99.9f }
                    if (pdop != null || hdop != null || vdop != null) {
                        DopValues(pdop = pdop, hdop = hdop, vdop = vdop)
                    } else null
                }

                header.endsWith("GGA") && parts.size >= 9 -> {
                    val hdop = parts.getOrNull(8)?.toFloatOrNull()?.takeIf { it in 0.1f..99.9f }
                    if (hdop != null) DopValues(hdop = hdop) else null
                }

                else -> null
            }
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
