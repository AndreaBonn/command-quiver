package com.github.commandquiver.android.core

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimestampsTest {

    private val rome = ZoneId.of("Europe/Rome")

    @Test
    fun formatUtc_usesPythonCompatibleOffsetNotZ() {
        val text = Timestamps.formatUtc(Instant.parse("2026-12-08T10:15:30.123456Z"))
        assertEquals("2026-12-08T10:15:30.123456+00:00", text)
    }

    @Test
    fun parse_offsetIsRespected() {
        assertEquals(
            Instant.parse("2026-12-08T09:00:00Z"),
            Timestamps.parse("2026-12-08T10:00:00+01:00", rome),
        )
    }

    @Test
    fun parse_spaceSeparatorWithoutOffsetIsUtc() {
        assertEquals(Instant.parse("2026-12-08T10:00:00Z"), Timestamps.parse("2026-12-08 10:00:00", rome))
    }

    @Test
    fun parse_tSeparatorWithoutOffsetIsLocalTime() {
        assertEquals(Instant.parse("2026-12-08T09:00:00Z"), Timestamps.parse("2026-12-08T10:00:00", rome))
    }

    @Test
    fun parse_dateOnlyIsUtcLikePython() {
        assertEquals(Instant.parse("2026-12-08T00:00:00Z"), Timestamps.parse("2026-12-08", rome))
    }

    @Test
    fun parse_missingOrInvalidIsOlderThanAnyRealDate() {
        val real = Timestamps.parse("2000-01-01 00:00:00", rome)
        assertTrue(Timestamps.parse("", rome) < real)
        assertTrue(Timestamps.parse(null, rome) < real)
        assertTrue(Timestamps.parse("ieri", rome) < real)
    }
}
