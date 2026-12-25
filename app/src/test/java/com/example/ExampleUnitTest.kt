package com.example

import com.example.data.export.CsvExportHelper
import com.example.data.local.GnssConstellation
import com.example.data.local.GnssFrequencyBand
import com.example.data.local.GpsLogPoint
import com.example.data.local.GpsRepository
import com.example.data.local.RawSatelliteMeasurement
import com.example.data.local.SatelliteInfo
import com.example.data.sensor.DeviceEnvironmentMonitor
import com.example.data.sensor.GpsLocationMonitor
import com.example.data.sensor.TimestampedLocation
import com.example.ui.components.TimelineOverlay
import com.example.ui.components.computeTimelineYAxisMaxMeters
import com.example.ui.components.detectClockDiscontinuityIndices
import com.example.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.zip.ZipInputStream

class ExampleUnitTest {

    @Test
    fun version_is_1_7_1() {
        assertEquals("1.7.1", BuildConfig.VERSION_NAME)
    }

    @Test
    fun app_language_tag_and_locale_mapping_works() {
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag(null))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("system"))
        assertEquals(AppLanguage.SYSTEM, AppLanguage.fromTag("unknown"))
        assertEquals(AppLanguage.JAPANESE, AppLanguage.fromTag("ja"))
        assertEquals(AppLanguage.JAPANESE, AppLanguage.fromTag("ja-JP"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en-US"))
        assertEquals(AppLanguage.ENGLISH, AppLanguage.fromTag("en_GB"))

        assertNull(AppLanguage.SYSTEM.toLocaleOrNull())
        assertEquals(Locale.JAPANESE, AppLanguage.JAPANESE.toLocaleOrNull())
        assertEquals(Locale.ENGLISH, AppLanguage.ENGLISH.toLocaleOrNull())
    }

    @Test
    fun repository_computes_accuracy_percentiles_cn0_hdop_and_raw_fused_diff() {
        val points = listOf(4f, 6f, 8f, 10f, 20f).mapIndexed { index, acc ->
            GpsLogPoint(
                sessionId = 1L,
                timestamp = 1_000L + index * 1_000L,
                elapsedMs = index * 1_000L,
                latitude = 35.681236,
                longitude = 139.767125,
                accuracyMeters = acc,
                satellitesUsed = 12,
                satellitesVisible = 18,
                avgSnrDbHz = 32f + index,
                hdop = 1.0f + index * 0.2f,
                rawFusedDiffMeters = 2.5f + index * 3.0f
            )
        }
        val stats = GpsRepository.computeStats(points)
        assertEquals(5, stats.sampleCount)
        assertEquals(4f, stats.minAccuracy!!, 0.001f)
        assertEquals(20f, stats.maxAccuracy!!, 0.001f)
        assertEquals(9.6f, stats.avgAccuracy!!, 0.001f)
        assertEquals(8f, stats.cep50!!, 0.001f)
        assertEquals(20f, stats.r95!!, 0.001f)
        assertEquals(34f, stats.avgCn0DbHz!!, 0.001f)
        assertEquals(1.4f, stats.avgHdop!!, 0.001f)
        assertEquals(14.5f, stats.maxRawFusedDiffMeters!!, 0.001f)
        assertEquals(4_000L, stats.durationMs)
    }

    @Test
    fun nmea_gsa_gga_and_gst_parsing_extracts_all_fields() {
        val gsa = "\$GNGSA,A,3,03,14,17,19,22,28,,,,,,,1.85,1.02,1.54,1*0A"
        val parsedGsa = GpsLocationMonitor.parseNmeaSentence(gsa)
        assertNotNull(parsedGsa)
        assertEquals(3, parsedGsa!!.fixMode)
        assertEquals(1.85f, parsedGsa.pdop!!, 0.001f)
        assertEquals(1.02f, parsedGsa.hdop!!, 0.001f)
        assertEquals(1.54f, parsedGsa.vdop!!, 0.001f)

        val gga = "\$GNGGA,092725.00,3540.874,N,13946.027,E,2,10,0.94,40.2,M,39.0,M,,*5E"
        val parsedGga = GpsLocationMonitor.parseNmeaSentence(gga)
        assertNotNull(parsedGga)
        assertEquals(2, parsedGga!!.fixQuality)
        assertEquals(0.94f, parsedGga.hdop!!, 0.001f)

        val gst = "\$GNGST,092725.00,1.45,2.10,1.30,45.0,1.62,1.18,3.40*6B"
        val parsedGst = GpsLocationMonitor.parseNmeaSentence(gst)
        assertNotNull(parsedGst)
        assertEquals(1.45f, parsedGst!!.gstRms!!, 0.001f)
        assertEquals(1.62f, parsedGst.gstLatErr!!, 0.001f)
        assertEquals(1.18f, parsedGst.gstLonErr!!, 0.001f)
        assertEquals(3.40f, parsedGst.gstAltErr!!, 0.001f)
    }

    @Test
    fun frequency_band_classification_identifies_l1_l5_and_other() {
        assertEquals(GnssFrequencyBand.L1, GpsLocationMonitor.classifyFrequencyBand(1_575_420_000f))
        assertEquals(GnssFrequencyBand.L1, GpsLocationMonitor.classifyFrequencyBand(1_602_000_000f))
        assertEquals(GnssFrequencyBand.L5, GpsLocationMonitor.classifyFrequencyBand(1_176_450_000f))
        assertEquals(GnssFrequencyBand.OTHER, GpsLocationMonitor.classifyFrequencyBand(1_227_600_000f))
    }

    @Test
    fun haversine_distance_calculates_accurate_meter_separation() {
        val dist = GpsLocationMonitor.haversineDistanceMeters(35.681236, 139.767125, 35.682236, 139.767125)
        assertTrue("Expected ~111m, got $dist", dist in 110f..112.5f)
        val zeroDist = GpsLocationMonitor.haversineDistanceMeters(35.681236, 139.767125, 35.681236, 139.767125)
        assertEquals(0f, zeroDist, 0.001f)
    }

    @Test
    fun time_aligned_raw_fused_diff_eliminates_one_second_velocity_skew() {
        // Vehicle moving north at ~11.12 m/s (0.0001 deg/sec)
        val fusedT0 = TimestampedLocation(10_000_000_000L, 35.6800, 139.7670, speedMps = 11.12f, bearingDegrees = 0f)
        val fusedT2 = TimestampedLocation(12_000_000_000L, 35.6802, 139.7670, speedMps = 11.12f, bearingDegrees = 0f)
        // Raw GPS fix at t=11s is at exact true position 35.6801 (11.1m behind fusedT2!)
        val rawT1 = TimestampedLocation(11_000_000_000L, 35.6801, 139.7670, speedMps = 11.12f, bearingDegrees = 0f)

        val alignedInterp = GpsLocationMonitor.computeTimeAlignedDiffMeters(rawT1, listOf(fusedT0, fusedT2))
        assertNotNull(alignedInterp)
        assertTrue("Interpolated diff should be ~0m, got $alignedInterp", alignedInterp!! < 0.2f)

        // Even with only fusedT2 available, dead-reckoning projection removes the 1-second velocity skew
        val alignedProjected = GpsLocationMonitor.computeTimeAlignedDiffMeters(rawT1, listOf(fusedT2))
        assertNotNull(alignedProjected)
        assertTrue("Projected diff should be < 0.5m, got $alignedProjected", alignedProjected!! < 0.5f)
    }

    @Test
    fun anomaly_flag_evaluator_flags_accuracy_alt_jump_and_nmea_invalid() {
        assertEquals("", GpsLocationMonitor.evaluateAnomalyFlag(8.5f, 45.0, 44.2, 1))
        assertEquals("ACCURACY>20m", GpsLocationMonitor.evaluateAnomalyFlag(25.0f, 45.0, 44.2, 1))
        assertEquals("ALT_JUMP", GpsLocationMonitor.evaluateAnomalyFlag(4.2f, -500.0, 42.0, 1))
        assertEquals("NMEA_INVALID", GpsLocationMonitor.evaluateAnomalyFlag(4.2f, 42.0, 42.0, 0))
        assertEquals(
            "ACCURACY>20m;ALT_JUMP;NMEA_INVALID",
            GpsLocationMonitor.evaluateAnomalyFlag(78.4f, -500.0, 35.0, 0)
        )
    }

    @Test
    fun device_environment_accel_std_dev_computes_expected_spread() {
        assertNull(DeviceEnvironmentMonitor.computeStdDev(listOf(9.8f)))
        assertEquals(0f, DeviceEnvironmentMonitor.computeStdDev(listOf(9.8f, 9.8f, 9.8f))!!, 0.0001f)
        // [8, 10, 12] -> mean=10, var=8/3, std=1.63299
        assertEquals(1.633f, DeviceEnvironmentMonitor.computeStdDev(listOf(8f, 10f, 12f))!!, 0.01f)
    }

    @Test
    fun anomaly_satellite_snapshots_join_status_and_raw_measurements_including_unmatched() {
        val satellites = listOf(
            SatelliteInfo(
                svid = 5,
                constellation = GnssConstellation.GPS,
                elevationDegrees = 12.5f,
                azimuthDegrees = 140.0f,
                cn0DbHz = 28.5f,
                usedInFix = true,
                carrierFrequencyHz = 1_575_420_000f
            )
        )
        val rawMeasurements = listOf(
            RawSatelliteMeasurement(
                constellation = GnssConstellation.GPS,
                svid = 5,
                carrierFrequencyHz = 1_575_420_000f,
                cn0DbHz = 28.5f,
                multipathIndicator = 1,
                adrState = 5,
                prRateUncMps = 0.045,
                svTimeUncNs = 12L
            ),
            RawSatelliteMeasurement(
                constellation = GnssConstellation.QZSS,
                svid = 194,
                carrierFrequencyHz = 1_176_450_000f,
                cn0DbHz = 33.0f,
                multipathIndicator = 2,
                adrState = 1,
                prRateUncMps = 0.022,
                svTimeUncNs = 8L
            )
        )

        val rows = GpsLocationMonitor.buildAnomalySnapshots(
            sessionId = 7L,
            mainIndex = 42,
            timestamp = 1_700_000_000_000L,
            satellites = satellites,
            rawMeasurements = rawMeasurements
        )
        assertEquals(2, rows.size)
        val gpsRow = rows[0]
        assertEquals(42, gpsRow.mainIndex)
        assertEquals("GPS", gpsRow.constellation)
        assertEquals(5, gpsRow.svid)
        assertEquals(1575.42f, gpsRow.carrierFreqMhz!!, 0.01f)
        assertEquals(12.5f, gpsRow.elevDeg!!, 0.01f)
        assertEquals(1, gpsRow.usedInFix)
        assertEquals(1, gpsRow.multipathIndicator)
        assertEquals(5, gpsRow.adrState)
        assertEquals(0.045, gpsRow.prRateUncMps!!, 0.0001)
        assertEquals(12L, gpsRow.svTimeUncNs)

        val qzssRow = rows[1]
        assertEquals("QZSS", qzssRow.constellation)
        assertEquals(194, qzssRow.svid)
        assertNull(qzssRow.elevDeg)
        assertNull(qzssRow.usedInFix)
        assertEquals(1176.45f, qzssRow.carrierFreqMhz!!, 0.01f)
    }

    @Test
    fun csv_headers_preserve_legacy_columns_and_append_v1_6_columns() {
        val mainCols = GpsRepository.MAIN_CSV_HEADER.split(',')
        assertEquals("index", mainCols.first())
        assertEquals("fused_fix_age_ms", mainCols[37])
        assertEquals("raw_fused_time_diff_ms", mainCols[38])
        assertEquals("event_tag", mainCols[59])
        assertEquals("google_location_accuracy_on", mainCols.last())
        assertEquals(61, mainCols.size)

        val anomalyCols = GpsRepository.ANOMALY_SATS_CSV_HEADER.split(',')
        assertEquals(
            listOf(
                "main_index", "timestamp_iso", "constellation", "svid",
                "carrier_freq_mhz", "elev_deg", "azim_deg", "cn0_dbhz",
                "used_in_fix", "multipath_indicator", "adr_state",
                "pr_rate_unc_mps", "sv_time_unc_ns"
            ),
            anomalyCols
        )
    }

    @Test
    fun bulk_zip_builder_bundles_main_and_anomaly_csv_intact() {
        val mainCsv = "\uFEFFindex,google_location_accuracy_on\n1,1\n"
        val anomalyCsv = "\uFEFFmain_index,constellation\n1,GPS\n"

        val zipBytes = CsvExportHelper.buildSessionZipBytes(
            mainFileName = "gps_accuracy_20261206_010000.csv",
            mainCsvContent = mainCsv,
            anomalyFileName = "gps_anomaly_sats_20261206_010000.csv",
            anomalyCsvContent = anomalyCsv
        )

        val extracted = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                extracted[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        assertEquals(2, extracted.size)
        assertEquals(mainCsv, extracted["gps_accuracy_20261206_010000.csv"])
        assertEquals(anomalyCsv, extracted["gps_anomaly_sats_20261206_010000.csv"])

        // When no anomaly data exists, ZIP cleanly contains only the main CSV
        val singleZipBytes = CsvExportHelper.buildSessionZipBytes(
            mainFileName = "gps_accuracy_20261206_010000.csv",
            mainCsvContent = mainCsv,
            anomalyFileName = "gps_anomaly_sats_20261206_010000.csv",
            anomalyCsvContent = null
        )
        val singleExtracted = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(singleZipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                singleExtracted[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        assertEquals(1, singleExtracted.size)
        assertEquals(mainCsv, singleExtracted["gps_accuracy_20261206_010000.csv"])
    }

    @Test
    fun geometric_dop_calculation_returns_valid_values() {
        val satellites = listOf(
            SatelliteInfo(1, GnssConstellation.GPS, 75f, 10f, 38f, true),
            SatelliteInfo(2, GnssConstellation.GPS, 30f, 45f, 35f, true),
            SatelliteInfo(3, GnssConstellation.QZSS, 35f, 165f, 36f, true),
            SatelliteInfo(4, GnssConstellation.GALILEO, 28f, 285f, 34f, true),
            SatelliteInfo(5, GnssConstellation.GLONASS, 50f, 210f, 33f, true)
        )
        val dop = GpsLocationMonitor.computeGeometricDop(satellites)
        assertNotNull(dop.hdop)
        assertNotNull(dop.vdop)
        assertNotNull(dop.pdop)
        assertTrue(dop.hdop!! in 0.5f..5.0f)
        assertTrue(dop.pdop!! >= dop.hdop)
    }

    @Test
    fun csv_export_filename_sanitization_normalizes_illegal_chars_and_extension() {
        assertEquals("計測_11_29.csv", CsvExportHelper.sanitizeExportFileName("計測/11:29"))
        assertEquals("log.csv", CsvExportHelper.sanitizeExportFileName("log.csv"))
        assertEquals("gps_log.csv", CsvExportHelper.sanitizeExportFileName("   "))
    }

    @Test
    fun clock_discontinuity_detector_flags_increment_indices() {
        val counts = listOf(10, 10, 11, 11, 12, null, 13)
        val points = counts.mapIndexed { idx, count ->
            GpsLogPoint(
                sessionId = 1L,
                timestamp = idx * 1_000L,
                elapsedMs = idx * 1_000L,
                latitude = 35.0,
                longitude = 139.0,
                accuracyMeters = 5f,
                hwClockDiscontinuityCount = count
            )
        }
        assertEquals(setOf(2, 4, 6), detectClockDiscontinuityIndices(points))
    }

    @Test
    fun timeline_yaxis_scales_for_dual_raw_and_fused_series_and_toggles() {
        val dualPoints = listOf(
            GpsLogPoint(
                sessionId = 1L,
                timestamp = 1_000L,
                elapsedMs = 0L,
                latitude = 35.0,
                longitude = 139.0,
                accuracyMeters = 6f,
                rawGpsAccuracyMeters = 80f,
                fusedAccuracyMeters = 6f
            ),
            GpsLogPoint(
                sessionId = 1L,
                timestamp = 2_000L,
                elapsedMs = 1_000L,
                latitude = 35.0,
                longitude = 139.0,
                accuracyMeters = 5f,
                rawGpsAccuracyMeters = null,
                fusedAccuracyMeters = 5f
            )
        )

        // Both series ON: Y-axis expands to cover the 80m Raw GPS spike (80 * 1.18 = 94.4m)
        val bothMax = computeTimelineYAxisMaxMeters(
            visiblePoints = dualPoints,
            targetThresholdMeters = 5f,
            overlay = TimelineOverlay.NONE,
            safeZoom = 1f,
            hasDualSeries = true,
            showRawGpsLine = true,
            showFusedLine = true
        )
        assertEquals(94.4f, bothMax, 0.1f)

        // Raw GPS toggled OFF, Fused ON: Y-axis rescales down for the 6m Fused curve (min floor 10m at 1x)
        val fusedOnlyMax = computeTimelineYAxisMaxMeters(
            visiblePoints = dualPoints,
            targetThresholdMeters = 5f,
            overlay = TimelineOverlay.NONE,
            safeZoom = 1f,
            hasDualSeries = true,
            showRawGpsLine = false,
            showFusedLine = true
        )
        assertEquals(10f, fusedOnlyMax, 0.1f)

        // Zoomed in with Fused only: scales tightly to 6 * 1.18 = 7.08m
        val fusedZoomedMax = computeTimelineYAxisMaxMeters(
            visiblePoints = dualPoints,
            targetThresholdMeters = 5f,
            overlay = TimelineOverlay.NONE,
            safeZoom = 2f,
            hasDualSeries = true,
            showRawGpsLine = false,
            showFusedLine = true
        )
        assertEquals(7.08f, fusedZoomedMax, 0.1f)
    }
}
