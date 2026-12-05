package com.chrononame.app.domain.naming

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class ExifDateParserTest {

    @Test
    fun parseExifDateTime_parsesStandardExifAndSubSec() {
        val result = ExifDateParser.parseExifDateTime(
            rawDateTime = "2026:11:28 18:42:05",
            rawSubSec = "345",
        )
        assertEquals(LocalDateTime.of(2026, 11, 28, 18, 42, 5, 345_000_000), result)
    }

    @Test
    fun parseExifDateTime_rejectsZeroSentinelAndInvalidDates() {
        assertNull(ExifDateParser.parseExifDateTime("0000:00:00 00:00:00"))
        assertNull(ExifDateParser.parseExifDateTime("2026:13:40 25:00:00"))
        assertNull(ExifDateParser.parseExifDateTime("   "))
        assertNull(ExifDateParser.parseExifDateTime(null))
    }

    @Test
    fun parseXmpOriginalDateTime_extractsOriginalAndPreservesWallClockTime() {
        val xmp = """
            <x:xmpmeta>
              <rdf:Description
                xmp:ModifyDate="2026-12-04T09:00:00+08:00"
                exif:DateTimeOriginal="2026-11-28T18:42:05+08:00" />
            </x:xmpmeta>
        """.trimIndent()

        val result = ExifDateParser.parseXmpOriginalDateTime(xmp)
        assertEquals(LocalDateTime.of(2026, 11, 28, 18, 42, 5), result)
    }

    @Test
    fun parseXmpOriginalDateTime_ignoresModifyDateWhenOriginalMissing() {
        val xmpOnlyModify = """
            <x:xmpmeta>
              <rdf:Description
                xmp:ModifyDate="2026-12-04T09:00:00+08:00"
                xmp:MetadataDate="2026-12-04T09:01:00+08:00" />
            </x:xmpmeta>
        """.trimIndent()

        assertNull(ExifDateParser.parseXmpOriginalDateTime(xmpOnlyModify))
    }
}
