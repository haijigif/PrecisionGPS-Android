package com.example

import com.example.data.local.GnssConstellation
import com.example.data.local.GpsLogPoint
import com.example.data.local.GpsRepository
import com.example.data.local.SatelliteInfo
import com.example.data.sensor.GpsLocationMonitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun version_starts_at_1_0() {
        assertEquals("1.0", BuildConfig.VERSION_NAME)
    }

    @Test
    fun repository_computes_accuracy_percentiles_cn0_and_hdop() {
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
                hdop = 1.0f + index * 0.2f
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
        assertEquals(4_000L, stats.durationMs)
    }

    @Test
    fun nmea_gsa_and_gga_dop_parsing_extracts_pdop_hdop_vdop() {
        val gsa = "\$GNGSA,A,3,03,14,17,19,22,28,,,,,,,1.85,1.02,1.54,1*0A"
        val parsedGsa = GpsLocationMonitor.parseNmeaDop(gsa)
        assertNotNull(parsedGsa)
        assertEquals(1.85f, parsedGsa!!.pdop!!, 0.001f)
        assertEquals(1.02f, parsedGsa.hdop!!, 0.001f)
        assertEquals(1.54f, parsedGsa.vdop!!, 0.001f)

        val gga = "\$GNGGA,092725.00,3540.874,N,13946.027,E,1,10,0.94,40.2,M,39.0,M,,*5E"
        val parsedGga = GpsLocationMonitor.parseNmeaDop(gga)
        assertNotNull(parsedGga)
        assertEquals(0.94f, parsedGga!!.hdop!!, 0.001f)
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
}
