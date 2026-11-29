package com.example

import com.example.data.export.CsvExportHelper
import com.example.data.local.GnssConstellation
import com.example.data.local.GnssFrequencyBand
import com.example.data.local.GpsLogPoint
import com.example.data.local.GpsRepository
import com.example.data.local.SatelliteInfo
import com.example.data.sensor.GpsLocationMonitor
import com.example.ui.components.detectClockDiscontinuityIndices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun version_is_1_4_1() {
        assertEquals("1.4.1", BuildConfig.VERSION_NAME)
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
    fun nmea_gsa_and_gga_parsing_extracts_dop_fix_quality_and_fix_mode() {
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
        // ~111.19 meters per 0.001 deg latitude
        val dist = GpsLocationMonitor.haversineDistanceMeters(35.681236, 139.767125, 35.682236, 139.767125)
        assertTrue("Expected ~111m, got $dist", dist in 110f..112.5f)
        val zeroDist = GpsLocationMonitor.haversineDistanceMeters(35.681236, 139.767125, 35.681236, 139.767125)
        assertEquals(0f, zeroDist, 0.001f)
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
}
