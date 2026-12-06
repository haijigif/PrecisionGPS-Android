package com.example.data.local

import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

data class SessionExportBundle(
    val zipFileName: String,
    val mainFileName: String,
    val mainCsvContent: String,
    val anomalyFileName: String,
    val anomalyCsvContent: String?,
    val anomalyEventCount: Int,
    val anomalyRowCount: Int
)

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

    suspend fun appendPointAndRefreshSummary(sessionId: Long, point: GpsLogPoint): Int {
        dao.insertPoint(point)
        val session = dao.getSessionById(sessionId) ?: return 0
        val points = dao.getPointsForSession(sessionId)
        val stats = computeStats(points)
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
        return stats.sampleCount
    }

    suspend fun appendAnomalySatelliteSnapshots(snapshots: List<AnomalySatelliteSnapshot>) {
        if (snapshots.isNotEmpty()) {
            dao.insertAnomalySatelliteSnapshots(snapshots)
        }
    }

    suspend fun finishSession(sessionId: Long) {
        val session = dao.getSessionById(sessionId) ?: return
        val points = dao.getPointsForSession(sessionId)
        if (points.isEmpty()) {
            dao.deleteSessionById(sessionId)
            return
        }
        val stats = computeStats(points)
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
        dao.updateSessionMetadata(sessionId, title, notes)
    }

    suspend fun deleteSession(sessionId: Long) {
        dao.deleteSessionById(sessionId)
    }

    suspend fun buildCsvForSession(sessionId: Long): Pair<String, String>? {
        val bundle = buildExportBundleForSession(sessionId) ?: return null
        return bundle.mainFileName to bundle.mainCsvContent
    }

    suspend fun buildExportBundleForSession(sessionId: Long): SessionExportBundle? {
        val session = dao.getSessionById(sessionId) ?: return null
        val points = dao.getPointsForSession(sessionId)
        val anomalySnapshots = dao.getAnomalySatelliteSnapshots(sessionId)
        val anomalyEventCount = dao.getAnomalySnapshotEventCount(sessionId)

        val fileTimestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(session.startedAt))
        val zipFileName = "gps_logs_${fileTimestamp}.zip"
        val mainFileName = "gps_accuracy_${fileTimestamp}.csv"
        val anomalyFileName = "gps_anomaly_sats_${fileTimestamp}.csv"
        val isoFormatter = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US)

        val mainCsv = buildMainCsvContent(session, points, isoFormatter)
        val anomalyCsv = if (anomalySnapshots.isNotEmpty()) {
            buildAnomalySatellitesCsvContent(anomalySnapshots, isoFormatter)
        } else {
            null
        }

        return SessionExportBundle(
            zipFileName = zipFileName,
            mainFileName = mainFileName,
            mainCsvContent = mainCsv,
            anomalyFileName = anomalyFileName,
            anomalyCsvContent = anomalyCsv,
            anomalyEventCount = anomalyEventCount,
            anomalyRowCount = anomalySnapshots.size
        )
    }

    private fun buildMainCsvContent(
        session: MeasurementSession,
        points: List<GpsLogPoint>,
        isoFormatter: SimpleDateFormat
    ): String {
        val sb = StringBuilder()
        // UTF-8 BOM for seamless Japanese opening in Excel / Sheets
        sb.append('\uFEFF')
        sb.appendLine("# Session,${escapeCsv(session.title)}")
        sb.appendLine("# Notes,${escapeCsv(session.notes)}")
        sb.appendLine(MAIN_CSV_HEADER)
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
            sb.append(p.fusedFixAgeMs?.toString() ?: "").append(',')
            // v1.5 appended columns (preserving strict backward compatibility)
            sb.append(p.rawFusedTimeDiffMs?.toString() ?: "").append(',')
            sb.append(p.rawFusedDiffTimeAlignedMeters?.let { String.format(Locale.US, "%.2f", it) } ?: "").append(',')
            sb.append(p.gnssStatusAgeMs?.toString() ?: "").append(',')
            sb.append(p.multipathUnknownCount?.toString() ?: "").append(',')
            sb.append(p.multipathNotDetectedCount?.toString() ?: "").append(',')
            sb.append(p.clockBiasUncNs?.let { String.format(Locale.US, "%.2f", it) } ?: "").append(',')
            sb.append(p.clockDriftUncNsps?.let { String.format(Locale.US, "%.3f", it) } ?: "").append(',')
            sb.append(p.adrCycleSlipCount?.toString() ?: "").append(',')
            sb.append(p.adrResetCount?.toString() ?: "").append(',')
            sb.append(p.prRateUncAvgMps?.let { String.format(Locale.US, "%.4f", it) } ?: "").append(',')
            sb.append(p.svTimeUncAvgNs?.let { String.format(Locale.US, "%.2f", it) } ?: "").append(',')
            sb.append(p.lowElevUsedCount?.toString() ?: "").append(',')
            sb.append(p.gstRmsMeters?.let { String.format(Locale.US, "%.3f", it) } ?: "").append(',')
            sb.append(p.gstLatErrMeters?.let { String.format(Locale.US, "%.3f", it) } ?: "").append(',')
            sb.append(p.gstLonErrMeters?.let { String.format(Locale.US, "%.3f", it) } ?: "").append(',')
            sb.append(p.gstAltErrMeters?.let { String.format(Locale.US, "%.3f", it) } ?: "").append(',')
            sb.append(p.isCharging?.toString() ?: "").append(',')
            sb.append(p.batteryTempC?.let { String.format(Locale.US, "%.1f", it) } ?: "").append(',')
            sb.append(p.screenOn?.toString() ?: "").append(',')
            sb.append(p.accelStd?.let { String.format(Locale.US, "%.4f", it) } ?: "").append(',')
            sb.append(escapeCsv(p.anomalyFlag)).append(',')
            sb.append(escapeCsv(p.eventTag)).append(',')
            sb.appendLine(p.googleLocationAccuracyOn?.toString() ?: "")
        }
        return sb.toString()
    }

    private fun buildAnomalySatellitesCsvContent(
        snapshots: List<AnomalySatelliteSnapshot>,
        isoFormatter: SimpleDateFormat
    ): String {
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.appendLine(ANOMALY_SATS_CSV_HEADER)
        snapshots.forEach { s ->
            sb.append(s.mainIndex).append(',')
            sb.append(isoFormatter.format(Date(s.timestamp))).append(',')
            sb.append(escapeCsv(s.constellation)).append(',')
            sb.append(s.svid).append(',')
            sb.append(s.carrierFreqMhz?.let { String.format(Locale.US, "%.3f", it) } ?: "").append(',')
            sb.append(s.elevDeg?.let { String.format(Locale.US, "%.1f", it) } ?: "").append(',')
            sb.append(s.azimDeg?.let { String.format(Locale.US, "%.1f", it) } ?: "").append(',')
            sb.append(s.cn0DbHz?.let { String.format(Locale.US, "%.1f", it) } ?: "").append(',')
            sb.append(s.usedInFix?.toString() ?: "").append(',')
            sb.append(s.multipathIndicator?.toString() ?: "").append(',')
            sb.append(s.adrState?.toString() ?: "").append(',')
            sb.append(s.prRateUncMps?.let { String.format(Locale.US, "%.4f", it) } ?: "").append(',')
            sb.appendLine(s.svTimeUncNs?.toString() ?: "")
        }
        return sb.toString()
    }

    private fun escapeCsv(value: String): String {
        return if (value.contains(',') || value.contains('"') || value.contains('\n')) {
            "\"${value.replace("\"", "\"\"")}\""
        } else {
            value
        }
    }

    companion object {
        const val MAIN_CSV_HEADER =
            "index,timestamp_iso,elapsed_sec,horizontal_accuracy_m,raw_gps_accuracy_m,fused_accuracy_m," +
                "vertical_accuracy_m,latitude,longitude,altitude_m,speed_mps,bearing_deg,satellites_used,satellites_visible," +
                "avg_cn0_dbhz,max_cn0_dbhz,hdop,vdop,pdop,provider," +
                "l1_used,l5_used,l5_avg_cn0_dbhz,gps_used,qzss_used,glonass_used,galileo_used,beidou_used," +
                "nmea_fix_quality,nmea_fix_mode,multipath_detected_count,adr_valid_count,hw_clock_discontinuity_count," +
                "fused_latitude,fused_longitude,raw_fused_diff_m,raw_fix_age_ms,fused_fix_age_ms," +
                "raw_fused_time_diff_ms,raw_fused_diff_time_aligned_m,gnss_status_age_ms," +
                "multipath_unknown_count,multipath_not_detected_count," +
                "clock_bias_unc_ns,clock_drift_unc_nsps,adr_cycle_slip_count,adr_reset_count," +
                "pr_rate_unc_avg_mps,sv_time_unc_avg_ns,low_elev_used_count," +
                "gst_rms_m,gst_lat_err_m,gst_lon_err_m,gst_alt_err_m," +
                "is_charging,battery_temp_c,screen_on,accel_std,anomaly_flag,event_tag," +
                "google_location_accuracy_on"

        const val ANOMALY_SATS_CSV_HEADER =
            "main_index,timestamp_iso,constellation,svid,carrier_freq_mhz,elev_deg,azim_deg," +
                "cn0_dbhz,used_in_fix,multipath_indicator,adr_state,pr_rate_unc_mps,sv_time_unc_ns"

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
            val diffValues = points.mapNotNull { it.rawFusedDiffTimeAlignedMeters ?: it.rawFusedDiffMeters }
            val maxDiff = diffValues.maxOrNull()
            val duration = (points.last().elapsedMs - points.first().elapsedMs).coerceAtLeast(0L)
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
                durationMs = duration
            )
        }

        private fun percentile(sorted: List<Float>, p: Double): Float {
            if (sorted.isEmpty()) return 0f
            val idx = (ceil(p * sorted.size).toInt() - 1).coerceIn(0, sorted.lastIndex)
            return sorted[idx]
        }
    }
}
