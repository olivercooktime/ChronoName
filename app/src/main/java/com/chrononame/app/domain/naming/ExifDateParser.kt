package com.chrononame.app.domain.naming

import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException

/**
 * Pure parser for embedded original capture timestamps (EXIF & XMP).
 * Intentionally never parses or accepts file modification timestamps.
 */
object ExifDateParser {

    private val EXIF_DATE_TIME_REGEX =
        Regex("""^(\d{4})[:\-](\d{2})[:\-](\d{2})[ T](\d{2}):(\d{2}):(\d{2})$""")

    private val XMP_ORIGINAL_TAGS: List<Regex> = listOf(
        // Attribute form: exif:DateTimeOriginal="2026-05-01T18:30:12+08:00"
        Regex("""exif:DateTimeOriginal\s*=\s*["']([^"']+)["']"""),
        // Element form: <exif:DateTimeOriginal>2026-05-01T18:30:12</exif:DateTimeOriginal>
        Regex("""<exif:DateTimeOriginal[^>]*>\s*([^<]+?)\s*</exif:DateTimeOriginal>"""),
        // Photoshop DateCreated (original capture date preserved by Lightroom/Camera Raw)
        Regex("""photoshop:DateCreated\s*=\s*["']([^"']+)["']"""),
        Regex("""<photoshop:DateCreated[^>]*>\s*([^<]+?)\s*</photoshop:DateCreated>"""),
    )

    private val ISO_LOCAL_FALLBACKS = listOf(
        DateTimeFormatter.ISO_LOCAL_DATE_TIME,
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss"),
        DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS"),
    )

    /**
     * Parses EXIF DateTimeOriginal / DateTimeDigitized ("YYYY:MM:DD HH:mm:ss") with optional SubSec.
     * Keeps wall-clock LocalDateTime recorded by the camera to avoid timezone shift bugs.
     */
    fun parseExifDateTime(rawDateTime: String?, rawSubSec: String? = null): LocalDateTime? {
        val trimmed = rawDateTime?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val match = EXIF_DATE_TIME_REGEX.matchEntire(trimmed) ?: return null

        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: return null
        val minute = match.groupValues[5].toIntOrNull() ?: return null
        val second = match.groupValues[6].toIntOrNull() ?: return null

        if (year !in 1970..2100) return null

        val nanos = parseSubSecToNanos(rawSubSec)
        return try {
            LocalDateTime.of(year, month, day, hour, minute, second, nanos)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Extracts original capture timestamp from raw XMP XML text.
     * Deliberately ignores xmp:ModifyDate and xmp:MetadataDate.
     */
    fun parseXmpOriginalDateTime(xmpXml: String?): LocalDateTime? {
        if (xmpXml.isNullOrBlank()) return null
        for (regex in XMP_ORIGINAL_TAGS) {
            val rawValue = regex.find(xmpXml)?.groupValues?.getOrNull(1)?.trim() ?: continue
            val parsed = parseIsoOrExifLocalDateTime(rawValue)
            if (parsed != null && parsed.year in 1970..2100) {
                return parsed
            }
        }
        return null
    }

    private fun parseIsoOrExifLocalDateTime(raw: String): LocalDateTime? {
        // First handle OffsetDateTime (e.g., 2026-05-01T18:30:12+08:00 -> keep camera's local wall-clock time)
        try {
            return OffsetDateTime.parse(raw).toLocalDateTime()
        } catch (_: DateTimeParseException) {
            // Fall through to local date-time parsers
        }

        // Handle EXIF-like format
        parseExifDateTime(raw)?.let { return it }

        for (formatter in ISO_LOCAL_FALLBACKS) {
            try {
                return LocalDateTime.parse(raw, formatter)
            } catch (_: DateTimeParseException) {
                // Try next
            }
        }
        return null
    }

    private fun parseSubSecToNanos(rawSubSec: String?): Int {
        if (rawSubSec.isNullOrBlank()) return 0
        val digitsOnly = rawSubSec.trim().filter { it.isDigit() }
        if (digitsOnly.isEmpty()) return 0
        val normalized = digitsOnly.take(9).padEnd(9, '0')
        return normalized.toIntOrNull() ?: 0
    }
}
