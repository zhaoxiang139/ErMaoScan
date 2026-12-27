package cn.yuandianai.juziscan.scan

import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import kotlin.math.roundToInt

/** Adds or updates standard JFIF density fields without re-encoding JPEG pixels. */
internal fun addJpegDpiMetadata(source: ByteArray, dpi: Int): ByteArray {
    require(dpi == 300 || dpi == 600) { "DPI must be 300 or 600" }
    if (source.size < 4 || source[0] != 0xFF.toByte() || source[1] != 0xD8.toByte()) return source

    val bytes = source.copyOf()
    var offset = 2
    while (offset + 4 < bytes.size && bytes[offset] == 0xFF.toByte()) {
        val marker = bytes[offset + 1].toInt() and 0xFF
        if (marker == 0xDA || marker == 0xD9) break
        val segmentLength = ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)
        if (segmentLength < 2 || offset + 2 + segmentLength > bytes.size) break
        if (marker == 0xE0 && segmentLength >= 16 &&
            bytes.copyOfRange(offset + 4, offset + 9).contentEquals(byteArrayOf(0x4A, 0x46, 0x49, 0x46, 0))) {
            bytes[offset + 11] = 1 // dots per inch
            bytes[offset + 12] = (dpi ushr 8).toByte()
            bytes[offset + 13] = dpi.toByte()
            bytes[offset + 14] = (dpi ushr 8).toByte()
            bytes[offset + 15] = dpi.toByte()
            return bytes
        }
        offset += 2 + segmentLength
    }

    val jfif = byteArrayOf(
        0xFF.toByte(), 0xE0.toByte(), 0x00, 0x10,
        0x4A, 0x46, 0x49, 0x46, 0x00, 0x01, 0x01, 0x01,
        (dpi ushr 8).toByte(), dpi.toByte(), (dpi ushr 8).toByte(), dpi.toByte(), 0x00, 0x00
    )
    return ByteArrayOutputStream(source.size + jfif.size).apply {
        write(source, 0, 2)
        write(jfif)
        write(source, 2, source.size - 2)
    }.toByteArray()
}

/** Inserts the PNG pHYs chunk immediately after IHDR; units are pixels per metre. */
internal fun addPngDpiChunk(source: ByteArray, dpi: Int): ByteArray {
    require(dpi == 300 || dpi == 600) { "DPI must be 300 or 600" }
    val signature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    require(source.size >= 33 && source.copyOfRange(0, 8).contentEquals(signature)) { "Invalid PNG signature" }
    require(source.copyOfRange(12, 16).contentEquals(byteArrayOf(0x49, 0x48, 0x44, 0x52))) { "PNG IHDR chunk missing" }

    // Avoid adding a second pHYs chunk if the encoder already supplied one.
    var offset = 8
    while (offset + 12 <= source.size) {
        val length = readBigEndianInt(source, offset).toLong() and 0xFFFFFFFFL
        if (length > Int.MAX_VALUE || offset + 12L + length > source.size) break
        val type = source.copyOfRange(offset + 4, offset + 8)
        if (type.contentEquals(byteArrayOf(0x70, 0x48, 0x59, 0x73))) {
            val replacement = createPhysChunk(dpi)
            return ByteArrayOutputStream(source.size + replacement.size).apply {
                write(source, 0, offset)
                write(replacement)
                write(source, offset + 12 + length.toInt(), source.size - offset - 12 - length.toInt())
            }.toByteArray()
        }
        offset += 12 + length.toInt()
        if (type.contentEquals(byteArrayOf(0x49, 0x45, 0x4E, 0x44))) break
    }

    val chunk = createPhysChunk(dpi)
    return ByteArrayOutputStream(source.size + chunk.size).apply {
        write(source, 0, 33) // signature + complete 13-byte IHDR chunk
        write(chunk)
        write(source, 33, source.size - 33)
    }.toByteArray()
}

private fun createPhysChunk(dpi: Int): ByteArray {
    val pixelsPerMetre = (dpi / 0.0254).roundToInt()
    val typeAndData = ByteArrayOutputStream(13).apply {
        write(byteArrayOf(0x70, 0x48, 0x59, 0x73))
        writeBigEndianInt(pixelsPerMetre)
        writeBigEndianInt(pixelsPerMetre)
        write(1) // metre
    }.toByteArray()
    val crc = CRC32().apply { update(typeAndData) }.value.toInt()
    return ByteArrayOutputStream(21).apply {
        writeBigEndianInt(9)
        write(typeAndData)
        writeBigEndianInt(crc)
    }.toByteArray()
}

private fun ByteArrayOutputStream.writeBigEndianInt(value: Int) {
    write((value ushr 24) and 0xFF)
    write((value ushr 16) and 0xFF)
    write((value ushr 8) and 0xFF)
    write(value and 0xFF)
}

private fun readBigEndianInt(bytes: ByteArray, offset: Int): Int =
    ((bytes[offset].toInt() and 0xFF) shl 24) or
        ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
        ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
        (bytes[offset + 3].toInt() and 0xFF)
