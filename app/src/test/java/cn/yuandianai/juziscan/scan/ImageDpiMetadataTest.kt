package cn.yuandianai.juziscan.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.zip.CRC32
import kotlin.math.roundToInt

class ImageDpiMetadataTest {
    @Test fun jpegGetsJfifDpiWhenMissing() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
        val result = addJpegDpiMetadata(jpeg, 600)
        assertEquals(0xFF, result[0].toInt() and 0xFF)
        assertEquals(0xE0, result[3].toInt() and 0xFF)
        assertEquals(1, result[13].toInt())
        assertEquals(600, ((result[14].toInt() and 0xFF) shl 8) or (result[15].toInt() and 0xFF))
        assertEquals(600, ((result[16].toInt() and 0xFF) shl 8) or (result[17].toInt() and 0xFF))
    }

    @Test fun jpegExistingJfifDensityIsUpdated() {
        val jpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 16,
            0x4A, 0x46, 0x49, 0x46, 0, 1, 1, 1, 0, 72, 0, 72, 0, 0,
            0xFF.toByte(), 0xD9.toByte()
        )
        val result = addJpegDpiMetadata(jpeg, 300)
        assertEquals(1, result[13].toInt())
        assertEquals(300, ((result[14].toInt() and 0xFF) shl 8) or (result[15].toInt() and 0xFF))
        assertEquals(300, ((result[16].toInt() and 0xFF) shl 8) or (result[17].toInt() and 0xFF))
    }

    @Test fun pngGetsValidPhysChunkFor300And600Dpi() {
        val png = minimalPng()
        for (dpi in listOf(300, 600)) {
            val result = addPngDpiChunk(png, dpi)
            val physOffset = 33
            assertTrue(result.copyOfRange(physOffset + 4, physOffset + 8).contentEquals(byteArrayOf(0x70, 0x48, 0x59, 0x73)))
            val ppm = ((result[physOffset + 8].toInt() and 0xFF) shl 24) or
                ((result[physOffset + 9].toInt() and 0xFF) shl 16) or
                ((result[physOffset + 10].toInt() and 0xFF) shl 8) or
                (result[physOffset + 11].toInt() and 0xFF)
            assertEquals((dpi / 0.0254).toInt(), ppm)
            val expectedCrc = CRC32().apply { update(result, physOffset + 4, 13) }.value.toInt()
            val actualCrc = ((result[physOffset + 17].toInt() and 0xFF) shl 24) or
                ((result[physOffset + 18].toInt() and 0xFF) shl 16) or
                ((result[physOffset + 19].toInt() and 0xFF) shl 8) or
                (result[physOffset + 20].toInt() and 0xFF)
            assertEquals(expectedCrc, actualCrc)
        }
    }

    @Test fun pngExistingPhysChunkIsUpdatedWithoutDuplicatingIt() {
        val original = addPngDpiChunk(minimalPng(), 300)
        val updated = addPngDpiChunk(original, 600)
        var offset = 8
        var physCount = 0
        var storedDpi = 0
        while (offset + 12 <= updated.size) {
            val length = ((updated[offset].toInt() and 0xFF) shl 24) or
                ((updated[offset + 1].toInt() and 0xFF) shl 16) or
                ((updated[offset + 2].toInt() and 0xFF) shl 8) or
                (updated[offset + 3].toInt() and 0xFF)
            val type = updated.copyOfRange(offset + 4, offset + 8)
            if (type.contentEquals(byteArrayOf(0x70, 0x48, 0x59, 0x73))) {
                physCount++
                val ppm = ((updated[offset + 8].toInt() and 0xFF) shl 24) or
                    ((updated[offset + 9].toInt() and 0xFF) shl 16) or
                    ((updated[offset + 10].toInt() and 0xFF) shl 8) or
                    (updated[offset + 11].toInt() and 0xFF)
                storedDpi = (ppm * 0.0254).roundToInt()
            }
            offset += 12 + length
            if (type.contentEquals(byteArrayOf(0x49, 0x45, 0x4E, 0x44))) break
        }
        assertEquals(1, physCount)
        assertEquals(600, storedDpi)
    }

    private fun minimalPng(): ByteArray {
        val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val ihdrPayload = byteArrayOf(0, 0, 0, 1, 0, 0, 0, 1, 8, 2, 0, 0, 0)
        val ihdr = java.io.ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52))
            write(ihdrPayload)
            val crc = CRC32().apply { update(byteArrayOf(0x49, 0x48, 0x44, 0x52)); update(ihdrPayload) }.value.toInt()
            write(byteArrayOf((crc ushr 24).toByte(), (crc ushr 16).toByte(), (crc ushr 8).toByte(), crc.toByte()))
        }.toByteArray()
        val iend = byteArrayOf(0, 0, 0, 0, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte())
        return signature + ihdr + iend
    }
}
