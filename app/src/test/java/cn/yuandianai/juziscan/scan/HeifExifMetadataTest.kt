package cn.yuandianai.juziscan.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HeifExifMetadataTest {
    @Test fun exifBlockContainsDimensionsAndBothDpiRationals() {
        for (dpi in listOf(300, 600)) {
            val bytes = buildHeifExifDpiData(dpi, 1920, 1080)
            assertTrue(bytes.copyOfRange(0, 6).contentEquals(byteArrayOf(0x45, 0x78, 0x69, 0x66, 0, 0)))
            assertTrue(bytes.copyOfRange(6, 8).contentEquals(byteArrayOf(0x49, 0x49)))
            assertEquals(42, readU16(bytes, 8))
            assertEquals(5, readU16(bytes, 14))
            assertEquals(1920, readU32(bytes, 24))
            assertEquals(1080, readU32(bytes, 36))
            assertEquals(74, readU32(bytes, 48))
            assertEquals(82, readU32(bytes, 60))
            assertEquals(2, readU16(bytes, 72)) // ResolutionUnit = inch
            assertEquals(dpi, readU32(bytes, 80))
            assertEquals(1, readU32(bytes, 84))
            assertEquals(dpi, readU32(bytes, 88))
            assertEquals(1, readU32(bytes, 92))
        }
    }

    private fun readU16(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun readU32(bytes: ByteArray, offset: Int): Int =
        readU16(bytes, offset) or (readU16(bytes, offset + 2) shl 16)
}
