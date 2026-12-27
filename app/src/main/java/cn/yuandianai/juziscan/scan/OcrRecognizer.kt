package cn.yuandianai.juziscan.scan

import android.content.Context
import android.graphics.Bitmap
import cn.yuandianai.juziscan.scan.ocr.OcrEngineRegistry
import cn.yuandianai.juziscan.scan.ocr.OcrEngineResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class OcrRecognitionResult(
    val text: String,
    val engineName: String,
    val blockCount: Int,
    val lineCount: Int,
    val paragraphCount: Int
)


/**
 * OCR is performed over the complete source image. Large images are split into
 * overlapping tiles so the recognizer's per-image input bound does not silently
 * downscale away small text. Every source pixel belongs to at least one tile.
 */
suspend fun recognizeChineseText(
    context: Context,
    bitmap: Bitmap
): OcrRecognitionResult {
    require(!bitmap.isRecycled) { "OCR 图片已释放，请重新选择。" }
    val engine = OcrEngineRegistry.defaultEngine()
    val tiles = buildOcrTiles(bitmap.width, bitmap.height)
    val results = ArrayList<OcrEngineResult>(tiles.size)

    for (tile in tiles) {
        val cropped = if (tile.left == 0 && tile.top == 0 &&
            tile.width == bitmap.width && tile.height == bitmap.height) {
            bitmap
        } else {
            withContext(Dispatchers.Default) {
                Bitmap.createBitmap(bitmap, tile.left, tile.top, tile.width, tile.height)
            }
        }
        try {
            results += engine.recognize(context, cropped)
        } finally {
            if (cropped !== bitmap && !cropped.isRecycled) cropped.recycle()
        }
    }

    val mergedText = mergeOcrTileTexts(tiles, results.map { it.text })
    return OcrRecognitionResult(
        text = mergedText,
        engineName = results.map { it.engineName }.distinct().joinToString(" + "),
        blockCount = results.sumOf { it.blockCount },
        lineCount = mergedText.lineSequence().count { it.isNotBlank() },
        paragraphCount = mergedText.split(Regex("\n\\s*\n")).count { it.isNotBlank() }
    )
}

