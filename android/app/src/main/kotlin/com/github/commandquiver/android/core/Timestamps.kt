package com.github.commandquiver.android.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * Timestamp compatibili con `command_quiver/core/timestamps.py`.
 *
 * Nel vault convivono tre formati: SQLite (UTC, con spazio), Python naive (ora locale, con "T")
 * e ISO UTC con offset. Le scritture del telefono usano l'ultimo, con "+00:00" e non "Z":
 * `datetime.fromisoformat` accetta "Z" solo da Python 3.11, il desktop supporta la 3.10.
 */
object Timestamps {

    private val UTC_FORMAT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSSSSxxx").withZone(ZoneOffset.UTC)

    // Più vecchio di qualsiasi data reale: un timestamp mancante perde ogni confronto
    private val OLDEST: Instant = Instant.MIN

    fun formatUtc(instant: Instant): String = UTC_FORMAT.format(instant)

    fun nowUtc(): String = formatUtc(Instant.now())

    /** Istante confrontabile; senza offset lo spazio vuol dire UTC e la "T" ora locale. */
    fun parse(value: String?, localZone: ZoneId = ZoneId.systemDefault()): Instant {
        if (value.isNullOrBlank()) return OLDEST
        val iso = value.trim().replace(' ', 'T')
        return try {
            OffsetDateTime.parse(iso).toInstant()
        } catch (_: DateTimeParseException) {
            // Come parse_timestamp: solo la "T" indica l'ora locale, spazio o sola data sono UTC
            parseWithoutOffset(iso = iso, zone = if ('T' in value) localZone else ZoneOffset.UTC)
        }
    }

    private fun parseWithoutOffset(iso: String, zone: ZoneId): Instant = try {
        LocalDateTime.parse(iso).atZone(zone).toInstant()
    } catch (_: DateTimeParseException) {
        try {
            LocalDate.parse(iso).atStartOfDay(zone).toInstant()
        } catch (_: DateTimeParseException) {
            OLDEST
        }
    }
}
