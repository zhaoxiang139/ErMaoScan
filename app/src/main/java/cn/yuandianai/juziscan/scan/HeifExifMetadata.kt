package cn.yuandianai.juziscan.scan

import java.io.ByteArrayOutputStream

/** Builds the EXIF block required by AndroidX HeifWriter.addExifData(). */
internal fun buildHeifExifDpiData(dpi: Int, width: Int, height: Int): ByteArray {
    require(dpi == 300 || dpi == 600) { "导出分辨率仅支持 300 或 600 DPI" }
    require(width > 0 && height > 0) { "HEIF 图片尺寸无效" }

    val output = ByteArrayOutputStream(96)
    output.write(byteArrayOf(0x45, 0x78, 0x69, 0x66, 0x00, 0x00)) // Exif\0\0
    fun short(value: Int) {
        output.write(value and 0xFF)
        output.write((value ushr 8) and 0xFF)
    }
    fun int(value: Long) {
        output.write((value and 0xFF).toInt())
        output.write(((value ushr 8) and 0xFF).toInt())
        output.write(((value ushr 16) and 0xFF).toInt())
        output.write(((value ushr 24) and 0xFF).toInt())
    }
    fun entry(tag: Int, type: Int, count: Long, value: Long) {
        short(tag); short(type); int(count); int(value)
    }

    // Little-endian TIFF header. IFD starts at byte 8 of the TIFF payload.
    output.write(byteArrayOf(0x49, 0x49))
    short(42)
    int(8)
    short(5)
    entry(256, 4, 1, width.toLong())       // ImageWidth
    entry(257, 4, 1, height.toLong())      // ImageLength
    entry(282, 5, 1, 74)                   // XResolution -> first rational
    entry(283, 5, 1, 82)                   // YResolution -> second rational
    entry(296, 3, 1, 2)                    // ResolutionUnit = inch
    int(0)                                 // no next IFD
    int(dpi.toLong()); int(1)
    int(dpi.toLong()); int(1)
    return output.toByteArray()
}
