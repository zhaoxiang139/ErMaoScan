package cn.yuandianai.juziscan.scan

internal data class OcrTile(val left: Int, val top: Int, val width: Int, val height: Int)

/** Tile size is capped at 1600 px with 160 px overlap to protect seam text. */
internal fun buildOcrTiles(width: Int, height: Int): List<OcrTile> {
    require(width > 0 && height > 0) { "OCR 图片尺寸无效。" }
    val maxSide = 1600
    val overlap = 160
    fun starts(length: Int): List<Int> {
        if (length <= maxSide) return listOf(0)
        val stride = maxSide - overlap
        val count = ((length - overlap + stride - 1) / stride).coerceAtLeast(2)
        val lastStart = length - maxSide
        return (0 until count).map { index ->
            (lastStart.toDouble() * index / (count - 1)).toInt()
        }.distinct()
    }
    val tileWidth = minOf(width, maxSide)
    val tileHeight = minOf(height, maxSide)
    return buildList {
        for (top in starts(height)) {
            for (left in starts(width)) {
                add(OcrTile(left, top, tileWidth, tileHeight))
            }
        }
    }
}

/**
 * Merge horizontal overlaps within each tile row first, then merge vertical
 * overlaps between adjacent rows. This avoids losing vertical seam matches in
 * multi-column images where row-major traversal previously skipped the
 * corresponding tile from the preceding row.
 */
internal fun mergeOcrTileTexts(tiles: List<OcrTile>, tileTexts: List<String>): String {
    require(tiles.size == tileTexts.size) { "OCR 分块结果数量不匹配。" }
    if (tiles.isEmpty()) return ""
    val rowTexts = tiles.indices
        .groupBy { tiles[it].top }
        .toSortedMap()
        .values
        .map { rowIndices ->
            val ordered = rowIndices.sortedBy { tiles[it].left }
            mergeOverlappingOcrText(ordered.map { tileTexts[it] })
        }
    return mergeOverlappingOcrText(rowTexts)
}

/**
 * Remove only exact contiguous suffix/prefix overlap between adjacent tiles.
 * Repeated headings or identical lines elsewhere in a document are retained.
 */
internal fun mergeOverlappingOcrText(tileTexts: List<String>): String {
    val output = mutableListOf<String>()
    for (text in tileTexts) {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n')
            .lines().map { it.trim() }.filter { it.isNotEmpty() }
        var overlapCount = 0
        val maxOverlap = minOf(output.size, lines.size)
        for (count in maxOverlap downTo 1) {
            if (output.takeLast(count) == lines.take(count)) {
                overlapCount = count
                break
            }
        }
        output.addAll(lines.drop(overlapCount))
    }
    return output.joinToString("\n")
}
