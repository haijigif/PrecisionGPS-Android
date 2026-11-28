package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "measurement_sessions")
data class MeasurementSession(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val startedAt: Long,
    val endedAt: Long? = null,
    val samplingIntervalMs: Long = 1000L,
    val sampleCount: Int = 0,
    val minAccuracyMeters: Float? = null,
    val maxAccuracyMeters: Float? = null,
    val avgAccuracyMeters: Float? = null,
    val cep50Meters: Float? = null,
    val r95Meters: Float? = null,
    val avgCn0DbHz: Float? = null,
    val avgHdop: Float? = null,
    val notes: String = ""
)

@Entity(
    tableName = "gps_log_points",
    foreignKeys = [
        ForeignKey(
            entity = MeasurementSession::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["sessionId"]), Index(value = ["timestamp"])]
)
data class GpsLogPoint(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sessionId: Long,
    val timestamp: Long,
    val elapsedMs: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val verticalAccuracyMeters: Float? = null,
    val altitudeMeters: Double? = null,
    val speedMps: Float? = null,
    val bearingDegrees: Float? = null,
    val satellitesUsed: Int = 0,
    val satellitesVisible: Int = 0,
    val avgSnrDbHz: Float? = null,
    val maxCn0DbHz: Float? = null,
    val hdop: Float? = null,
    val vdop: Float? = null,
    val pdop: Float? = null,
    val rawGpsAccuracyMeters: Float? = null,
    val fusedAccuracyMeters: Float? = null,
    val provider: String = "gps",
    // v1.3 Advanced GNSS Diagnostics
    val l1Used: Int? = null,
    val l5Used: Int? = null,
    val l5AvgCn0DbHz: Float? = null,
    val gpsUsed: Int = 0,
    val qzssUsed: Int = 0,
    val glonassUsed: Int = 0,
    val galileoUsed: Int = 0,
    val beidouUsed: Int = 0,
    val nmeaFixQuality: Int? = null,
    val nmeaFixMode: Int? = null,
    val multipathDetectedCount: Int? = null,
    val adrValidCount: Int? = null,
    val hwClockDiscontinuityCount: Int? = null,
    val fusedLatitude: Double? = null,
    val fusedLongitude: Double? = null,
    val rawFusedDiffMeters: Float? = null,
    val rawFixAgeMs: Long? = null,
    val fusedFixAgeMs: Long? = null
)

enum class AccuracyGrade {
    EXCELLENT,  // <= 5m
    GOOD,       // <= 15m
    FAIR,       // <= 30m
    POOR,       // > 30m
    UNKNOWN;

    companion object {
        fun fromMeters(accuracyMeters: Float?): AccuracyGrade {
            if (accuracyMeters == null || accuracyMeters <= 0f || accuracyMeters.isNaN()) {
                return UNKNOWN
            }
            return when {
                accuracyMeters <= 5f -> EXCELLENT
                accuracyMeters <= 15f -> GOOD
                accuracyMeters <= 30f -> FAIR
                else -> POOR
            }
        }
    }
}

enum class GnssConstellation(val label: String) {
    GPS("GPS"),
    QZSS("QZSS"),
    GLONASS("GLONASS"),
    GALILEO("Galileo"),
    BEIDOU("BeiDou"),
    OTHER("Other")
}

enum class GnssFrequencyBand {
    L1,
    L5,
    OTHER
}

data class SatelliteInfo(
    val svid: Int,
    val constellation: GnssConstellation,
    val elevationDegrees: Float,
    val azimuthDegrees: Float,
    val cn0DbHz: Float,
    val usedInFix: Boolean,
    val carrierFrequencyHz: Float? = null
)

data class LiveTelemetry(
    val hasFix: Boolean = false,
    val isRawGpsFix: Boolean = false,
    val timestamp: Long = 0L,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val horizontalAccuracyMeters: Float? = null,
    val verticalAccuracyMeters: Float? = null,
    val rawGpsAccuracyMeters: Float? = null,
    val fusedAccuracyMeters: Float? = null,
    val altitudeMeters: Double? = null,
    val speedMps: Float? = null,
    val bearingDegrees: Float? = null,
    val provider: String = "",
    val satellites: List<SatelliteInfo> = emptyList(),
    val satellitesUsed: Int = 0,
    val satellitesVisible: Int = 0,
    val avgSnrDbHz: Float? = null,
    val maxCn0DbHz: Float? = null,
    val hdop: Float? = null,
    val vdop: Float? = null,
    val pdop: Float? = null,
    // v1.3 Advanced GNSS Diagnostics
    val l1Used: Int? = null,
    val l5Used: Int? = null,
    val l5AvgCn0DbHz: Float? = null,
    val gpsUsed: Int = 0,
    val qzssUsed: Int = 0,
    val glonassUsed: Int = 0,
    val galileoUsed: Int = 0,
    val beidouUsed: Int = 0,
    val nmeaFixQuality: Int? = null,
    val nmeaFixMode: Int? = null,
    val multipathDetectedCount: Int? = null,
    val adrValidCount: Int? = null,
    val hwClockDiscontinuityCount: Int? = null,
    val fusedLatitude: Double? = null,
    val fusedLongitude: Double? = null,
    val rawFusedDiffMeters: Float? = null,
    val rawFixAgeMs: Long? = null,
    val fusedFixAgeMs: Long? = null
) {
    val grade: AccuracyGrade
        get() = AccuracyGrade.fromMeters(horizontalAccuracyMeters)
}

data class SessionSummaryStats(
    val sampleCount: Int = 0,
    val minAccuracy: Float? = null,
    val maxAccuracy: Float? = null,
    val avgAccuracy: Float? = null,
    val cep50: Float? = null,
    val r95: Float? = null,
    val avgSatellitesUsed: Float? = null,
    val avgCn0DbHz: Float? = null,
    val avgHdop: Float? = null,
    val maxRawFusedDiffMeters: Float? = null,
    val durationMs: Long = 0L
)
