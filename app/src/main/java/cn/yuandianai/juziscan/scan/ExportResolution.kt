package cn.yuandianai.juziscan.scan

internal data class ExportRasterSize(val width: Int, val height: Int)

/** Pixel dimensions used for A4 raster exports at the selected density. */
internal fun a4RasterSize(dpi: Int, landscape: Boolean): ExportRasterSize {
    require(dpi == 300 || dpi == 600) { "导出分辨率仅支持 300 或 600 DPI" }
    val multiplier = dpi / 300
    val portrait = ExportRasterSize(width = 2480 * multiplier, height = 3508 * multiplier)
    return if (landscape) ExportRasterSize(portrait.height, portrait.width) else portrait
}
