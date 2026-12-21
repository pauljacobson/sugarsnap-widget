package com.sugarsnap.widget.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.IOException

class GlucoseReadingTest {

    @Test
    fun parseCurrentEntry_parsesSampleNightscoutPayload() {
        val payload = """
            [
              {
                "sgv": 118,
                "direction": "Flat",
                "date": 1734770000000
              }
            ]
        """.trimIndent()

        val reading = NightscoutApi.parseCurrentEntry(payload)

        assertNotNull(reading)
        assertEquals(118, reading?.sgv)
        assertEquals("Flat", reading?.direction)
        assertEquals(1734770000000L, reading?.timestampMillis)
    }

    @Test
    fun parseCurrentEntry_returnsNullForEmptyArray() {
        assertNull(NightscoutApi.parseCurrentEntry("[]"))
    }

    @Test
    fun parseCurrentEntry_defaultsMissingDirectionToNone() {
        val reading = NightscoutApi.parseCurrentEntry("""[{"sgv": 95, "date": 1734770000000}]""")
        assertEquals("NONE", reading?.direction)
    }

    @Test
    fun normalizeBaseUrl_addsHttpsAndStripsApiSuffixes() {
        assertEquals(
            "https://my-cgm.example.com",
            NightscoutApi.normalizeBaseUrl("  my-cgm.example.com/  ")
        )
        assertEquals(
            "https://my-cgm.example.com",
            NightscoutApi.normalizeBaseUrl("https://my-cgm.example.com/api/v1/entries/current.json")
        )
        assertEquals(
            "http://192.168.1.50:1337",
            NightscoutApi.normalizeBaseUrl("http://192.168.1.50:1337/")
        )
    }

    @Test
    fun validateBaseUrl_enforcesHttpsAndRejectsUnsafeUrls() {
        assertNull(NightscoutApi.validateBaseUrl("my-cgm.example.com"))
        assertNull(NightscoutApi.validateBaseUrl("https://my-cgm.example.com/api/v1"))
        assertNull(NightscoutApi.validateBaseUrl("", allowBlank = true))

        assertNotNull(NightscoutApi.validateBaseUrl("", allowBlank = false))
        assertNotNull(NightscoutApi.validateBaseUrl("http://my-cgm.example.com"))
        assertNotNull(NightscoutApi.validateBaseUrl("ftp://my-cgm.example.com"))
        assertNotNull(NightscoutApi.validateBaseUrl("https://user:pass@my-cgm.example.com"))
        assertNotNull(NightscoutApi.validateBaseUrl("https://my-cgm.example.com?token=abc"))
        assertNotNull(NightscoutApi.validateBaseUrl("https://my-cgm.example.com#frag"))
        assertNotNull(NightscoutApi.validateBaseUrl("https://"))
    }

    @Test
    fun buildCurrentEntryUrl_appendsEncodedTokenWhenPresent() {
        assertEquals(
            "https://my-cgm.example.com/api/v1/entries/current.json",
            NightscoutApi.buildCurrentEntryUrl("my-cgm.example.com")
        )
        assertEquals(
            "https://my-cgm.example.com/api/v1/entries/current.json?token=widget-abc123",
            NightscoutApi.buildCurrentEntryUrl("https://my-cgm.example.com/", "widget-abc123")
        )
    }

    @Test
    fun sanitizeErrorMessage_redactsTokensAndUrlQueries() {
        val raw = "https://my-cgm.example.com/api/v1/entries/current.json?token=super-secret-123"
        val sanitized = NightscoutApi.sanitizeErrorMessage(raw)
        assertFalse(sanitized.contains("super-secret-123"))
        assertTrue(sanitized.contains("[REDACTED]"))
    }

    @Test
    fun readBoundedUtf8_acceptsValidPayloadAndRejectsOversizedPayload() {
        val small = "hello nightscout"
        assertEquals(
            small,
            NightscoutClient.readBoundedUtf8(ByteArrayInputStream(small.toByteArray()), 64)
        )

        val oversized = ByteArray(100) { 'a'.code.toByte() }
        try {
            NightscoutClient.readBoundedUtf8(ByteArrayInputStream(oversized), 64)
            fail("Expected IOException for oversized payload")
        } catch (expected: IOException) {
            assertTrue(expected.message.orEmpty().contains("exceeded"))
        }
    }

    @Test
    fun normalizeApiSecretHeader_hashesPlaintextAndPreservesSha1() {
        val sha1OfTest = "a94a8fe5ccb19ba61c4c0873d391e987982fbbd3"
        assertEquals(sha1OfTest, NightscoutApi.normalizeApiSecretHeader("test"))
        assertEquals(sha1OfTest, NightscoutApi.normalizeApiSecretHeader(sha1OfTest.uppercase()))
        assertEquals("", NightscoutApi.normalizeApiSecretHeader("   "))
    }

    @Test
    fun classifyReading_respectsThresholdsAndStaleGuardrail() {
        assertEquals(GlucoseRange.STALE, GlucoseFormatter.classifyReading(118, true, 70, 180, 250))
        assertEquals(GlucoseRange.STALE, GlucoseFormatter.classifyReading(0, false, 70, 180, 250))
        assertEquals(GlucoseRange.LOW, GlucoseFormatter.classifyReading(69, false, 70, 180, 250))
        assertEquals(GlucoseRange.IN_RANGE, GlucoseFormatter.classifyReading(70, false, 70, 180, 250))
        assertEquals(GlucoseRange.IN_RANGE, GlucoseFormatter.classifyReading(180, false, 70, 180, 250))
        assertEquals(GlucoseRange.HIGH, GlucoseFormatter.classifyReading(181, false, 70, 180, 250))
        assertEquals(GlucoseRange.HIGH, GlucoseFormatter.classifyReading(250, false, 70, 180, 250))
        assertEquals(GlucoseRange.URGENT_HIGH, GlucoseFormatter.classifyReading(251, false, 70, 180, 250))
    }

    @Test
    fun formatAge_and_isStale_handleBoundariesAndClockSkew() {
        val now = 1_700_000_000_000L
        assertEquals("Tap to load", GlucoseFormatter.formatAge(0L, now))
        assertTrue(GlucoseFormatter.isStale(0L, now))

        // Slight future timestamp due to clock skew clamps to <1m ago
        assertEquals("<1m ago", GlucoseFormatter.formatAge(now + 15_000L, now))
        assertFalse(GlucoseFormatter.isStale(now + 15_000L, now))

        // Exactly 15 minutes is still fresh; 16 minutes is stale
        assertEquals("15m ago", GlucoseFormatter.formatAge(now - 15 * 60_000L, now))
        assertFalse(GlucoseFormatter.isStale(now - 15 * 60_000L, now))
        assertTrue(GlucoseFormatter.isStale(now - 16 * 60_000L, now))

        // Hour formatting
        assertEquals("2h ago", GlucoseFormatter.formatAge(now - 120 * 60_000L, now))
        assertEquals("1h 25m ago", GlucoseFormatter.formatAge(now - 85 * 60_000L, now))
    }

    @Test
    fun directionToArrow_mapsAllNightscoutDirections() {
        assertEquals("↑↑", GlucoseFormatter.directionToArrow("DoubleUp"))
        assertEquals("↑", GlucoseFormatter.directionToArrow("SingleUp"))
        assertEquals("↗", GlucoseFormatter.directionToArrow("FortyFiveUp"))
        assertEquals("→", GlucoseFormatter.directionToArrow("Flat"))
        assertEquals("↘", GlucoseFormatter.directionToArrow("FortyFiveDown"))
        assertEquals("↓", GlucoseFormatter.directionToArrow("SingleDown"))
        assertEquals("↓↓", GlucoseFormatter.directionToArrow("DoubleDown"))
        assertEquals("•", GlucoseFormatter.directionToArrow("NOT COMPUTABLE"))
        assertEquals("steady", GlucoseFormatter.directionLabel("Flat"))
        assertEquals("rising rapidly", GlucoseFormatter.directionLabel("DoubleUp"))
        assertEquals("no trend", GlucoseFormatter.directionLabel("UNKNOWN"))
    }

    @Test
    fun validateThresholds_checksOrdering() {
        assertNull(GlucoseSettings(lowThreshold = 70, highThreshold = 180, urgentHighThreshold = 250).validateThresholds())
        assertNotNull(GlucoseSettings(lowThreshold = 0, highThreshold = 180, urgentHighThreshold = 250).validateThresholds())
        assertNotNull(GlucoseSettings(lowThreshold = 180, highThreshold = 180, urgentHighThreshold = 250).validateThresholds())
        assertNotNull(GlucoseSettings(lowThreshold = 70, highThreshold = 260, urgentHighThreshold = 250).validateThresholds())
    }
}
