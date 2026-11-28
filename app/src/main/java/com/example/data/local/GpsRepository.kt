package com.example.data.local

import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

class GpsRepository(private val dao: GpsDao) {

    val allSessions: Flow<List<MeasurementSession>> = dao.observeAllSessions()

    fun observeSession(sessionId: Long): Flow<MeasurementSession?> = dao.observeSession(sessionId)

    fun observePoints(sessionId: Long): Flow<List<GpsLogPoint>> = dao.observePointsForSession(sessionId)

    suspend fun createSession(title: String, samplingIntervalMs: Long): Long {
        val session = MeasurementSession(
            title = title,
            startedAt = System.currentTimeMillis(),
            samplingIntervalMs = samplingIntervalMs
        )
        return dao.insertSession(session)
    }

    suspend fun appendPointAndRefreshSummary(sessionId: Long, point: GpsLogPoint) {
        dao.insertPoint(point)
        val session = dao.getSessionById(sessionId) ?: return
        val allPoints = dao.getPointsForSession(sessionId)
        val stats = computeStats(allPoints)
        dao.updateSession(
            session.copy(
                sampleCount = stats.sampleCount,
                minAccuracyMeters = stats.minAccuracy,
                maxAccuracyMeters = stats.maxAccuracy,
                avgAccuracyMeters = stats.avgAccuracy,
                cep50Meters = stats.cep50,
                r95Meters = stats.r95,
                avgCn0DbHz = stats.avgCn0DbHz,
                avgHdop = stats.avgHdop
            )
        )
    }

    suspend fun finishSession(sessionId: Long) {
        val session = dao.getSessionById(sessionId) ?: return
        val allPoints = dao.getPointsForSession(sessionId)
        if (allPoints.isEmpty()) {
            dao.deleteSessionById(sessionId)
            return
        }
        val stats = computeStats(allPoints)
        dao.updateSession(
            session.copy(
                endedAt = System.currentTimeMillis(),
                sampleCount = stats.sampleCount,
                minAccuracyMeters = stats.minAccuracy,
                maxAccuracyMeters = stats.maxAccuracy,
                avgAccuracyMeters = stats.avgAccuracy,
                cep50Meters = stats.cep50,
                r95Meters = stats.r95,
                avgCn0DbHz = stats.avgCn0DbHz,
                avgHdop = stats.avgHdop
            )
        )
    }

    suspend fun updateSessionMetadata(sessionId: Long, title: String, notes: String) {
        dao.updateSessionMetadata(sessionId, title.trim(), notes.trim())
    }

    suspend fun deleteSession(sessionId: Long) {
        dao.deleteSessionById(sessionId)
    }

    suspend fun buildCsvForSession(sessionId: Long): Pair<String, String>? {
        val session = dao.getSessionById(sessionId) ?: return null
        val points = dao.getPointsForSession(sessionId)
        val fileTimestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(session.startedAt))
        val fileName = "gps_accuracy_${fileTimestamp}.csv"
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US)

        val sb = StringBuilder()
        // UTF-8 BOM for seamless Japanese opening in Excel / Sheets
        sb.append('\uFEFF')
        sb.appendLine("# Session,${escapeCsv(session.title)}")
        sb.appendLine("# Notes,${escapeCsv(session.notes)}")
        sb.appendLine(
            "index,timestamp_iso,elapsed_sec,horizontal_accuracy_m,raw_gps_accuracy_m,fused_accuracy_m," +
                "vertical_accuracy_m,latitude,longitude,altitude_m,speed_mps,bearing_deg,satellites_used,satellites_visible," +
                "avg_cn0_dbhz,max_cn0_dbhz,hdop,vdop,pdop,provider," +
                "l1_used,l5_used,l5_avg_cn0_dbhz,gps_used,qzss_used,glonass_used,galileo_used,beidou_used," +
                "nmea_fix_quality,nmea_fix_mode,multipath_detected_count,adr_valid_count,hw_clock_discontinuity_count," +
                "fused_latitude,fused_longitude,raw_fused_diff_m,raw_fix_age_ms,fused_fix_age_ms"
        )
        points.forEachIndexed { index, p ->
            sb.append(index + 1).append(',')
            sb.append(isoFormatter.format(Date(p.timestamp))).append(',')
            sb.append(String.format(Locale.US, "%.2f", p.elapsedMs / 1000.0)).append(',')
            sb.append(String.format(Locale.US, "%.3f", p.accuracyMeters)).append(',')
            sb.append(p.rawGpsAccuracyMeters?.let { String.format(Locale.US, "%.3f", it) } ?: "").append(',')
            sb.append(p.fusedAccuracyMeters?.let { String.format(Locale.US, "%.3f", it) } ?: "").append(',')
            sb.append(p.verticalAccuracyMeters?.let { String.format(Locale.US, "%.3f", it) } ?: "").append(',')
            sb.append(String.format(Locale.US, "%.7f", p.latitude)).append(',')
            sb.append(String.format(Locale.US, "%.7f", p.longitude)).append(',')
            sb.append(p.altitudeMeters?.let { String.format(Locale.US, "%.2f", it) } ?: "").append(',')
            sb.append(p.speedMps?.let { String.format(Locale.US, "%.2f", it) } ?: "").append(',')
            sb.append(p.bearingDegrees?.let { String.format(Locale.US, "%.1f", it) } ?: "").append(',')
            sb.append(p.satellitesUsed).append(',')
            sb.append(p.satellitesVisible).append(',')
            sb.append(p.avgSnrDbHz?.let { String.format(Locale.US, "%.1f", it) } ?: "").append(',')
            sb.append(p.maxCn0DbHz?.let { String.format(Locale.US, "%.1f", it) } ?: "").append(',')
            sb.append(p.hdop?.let { String.format(Locale.US, "%.2f", it) } ?: "").append(',')
            sb.append(p.vdop?.let { String.format(Locale.US, "%.2f", it) } ?: "").append(',')
            sb.append(p.pdop?.let { String.format(Locale.US, "%.2f", it) } ?: "").append(',')
            sb.append(escapeCsv(p.provider)).append(',')
            sb.append(p.l1Used?.toString() ?: "").append(',')
            sb.append(p.l5Used?.toString() ?: "").append(',')
            sb.append(p.l5AvgCn0DbHz?.let { String.format(Locale.US, "%.1f", it) } ?: "").append(',')
            sb.append(p.gpsUsed).append(',')
            sb.append(p.qzssUsed).append(',')
            sb.append(p.glonassUsed).append(',')
            sb.append(p.galileoUsed).append(',')
            sb.append(p.beidouUsed).append(',')
            sb.append(p.nmeaFixQuality?.toString() ?: "").append(',')
            sb.append(p.nmeaFixMode?.toString() ?: "").append(',')
            sb.append(p.multipathDetectedCount?.toString() ?: "").append(',')
            sb.append(p.adrValidCount?.toString() ?: "").append(',')
            sb.append(p.hwClockDiscontinuityCount?.toString() ?: "").append(',')
            sb.append(p.fusedLatitude?.let { String.format(Locale.US, "%.7f", it) } ?: "").append(',')
            sb.append(p.fusedLongitude?.let { String.format(Locale.US, "%.7f", it) } ?: "").append(',')
            sb.append(p.rawFusedDiffMeters?.let { String.format(Locale.US, "%.2f", it) } ?: "").append(',')
            sb.append(p.rawFixAgeMs?.toString() ?: "").append(',')
            sb.appendLine(p.fusedFixAgeMs?.toString() ?: "")
        }
        return fileName to sb.toString()
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(',') || value.contains('"') || value.contains('\n')) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    companion object {
        fun computeStats(points: List<GpsLogPoint>): SessionSummaryStats {
            if (points.isEmpty()) return SessionSummaryStats()
            val sorted = points.map { it.accuracyMeters }.sorted()
            val min = sorted.first()
            val max = sorted.last()
            val avg = sorted.sum() / sorted.size
            val cep50 = percentile(sorted, 0.50)
            val r95 = percentile(sorted, 0.95)
            val avgSats = points.map { it.satellitesUsed }.average().toFloat()
            val cn0Values = points.mapNotNull { it.avgSnrDbHz }
            val avgCn0 = if (cn0Values.isNotEmpty()) cn0Values.average().toFloat() else null
            val hdopValues = points.mapNotNull { it.hdop }
            val avgHdop = if (hdopValues.isNotEmpty()) hdopValues.average().toFloat() else null
            val maxDiff = points.mapNotNull { it.rawFusedDiffMeters }.maxOrNull()
            val durationMs = (points.last().elapsedMs - points.first().elapsedMs).coerceAtLeast(0L)
            return SessionSummaryStats(
                sampleCount = points.size,
                minAccuracy = min,
                maxAccuracy = max,
                avgAccuracy = avg,
                cep50 = cep50,
                r95 = r95,
                avgSatellitesUsed = avgSats,
                avgCn0DbHz = avgCn0,
                avgHdop = avgHdop,
                maxRawFusedDiffMeters = maxDiff,
                durationMs = durationMs
            )
        }

        private fun percentile(sortedValues: List<Float>, fraction: Double): Float {
            if (sortedValues.isEmpty()) return 0f
            if (sortedValues.size == 1) return sortedValues.first()
            val rank = ceil(fraction * sortedValues.size).toInt().coerceIn(1, sortedValues.size)
            return sortedValues[rank - 1]
        }
    }
}
