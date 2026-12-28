package cn.yuandianai.juziscan.scan

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.heifwriter.HeifWriter
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.util.Log
import androidx.core.content.FileProvider
import cn.yuandianai.juziscan.scanner.SimpleDocumentScanner
import java.io.File
import java.io.FileInputStream
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.lang.StringBuilder
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

private const val A4_WIDTH_PX = 2480
private const val A4_HEIGHT_PX = 3508
private const val A4_WIDTH_MM = 210f
private const val A4_HEIGHT_MM = 297f
private const val DEFAULT_ID_CARD_GAP_MM = 12f
private const val MIN_ID_CARD_MARGIN_MM = 10f

fun executeShare(
    context: Context,
    pages: List<ScannedPage>,
    fileName: String,
    fileType: ExportFileType,
    fileSize: ExportFileSize,
    watermarkSettings: ExportWatermarkSettings = ExportWatermarkSettings(),
    dpi: Int = pages.firstOrNull()?.exportDpi ?: 300
) {
 ||   require(dpi == 300 || dpi == 600) { "导出分辨率仅支持 300 或 600 DPI" }
    require(pages.isNotEmpty()) { "没有可分享的文档" }
    val safeFileName = sanitizeExportFileName(fileName)

    when (fileType) {
        ExportFileType.PDF -> {
            val pdfFile = File(context.cacheDir, "$safeFileName.pdf")
            pdfFile.outputStream().use { out ->
                writeExportToStream(
                    output = out,
                    pages = pages,
                    fileType = fileType,
                    fileSize = fileSize,
                    watermarkSettings = watermarkSettings,
                    dpi = dpi
                )
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pdfFile
            )

            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                clipData = ClipData.newUri(context.contentResolver, fileName, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "共享 PDF 文档"))
        }

        ExportFileType.DOCX -> {
            val docxFile = File(context.cacheDir, "$safeFileName.docx")
            docxFile.outputStream().use { out ->
                writeDocxToStream(out, pages, fileSize, watermarkSettings, context.cacheDir, dpi)
            }
            shareSingleFile(
                context = context,
                file = docxFile,
                mimeType = fileType.toMimeType(),
                chooserTitle = "共享 Word 文档",
                subject = fileName
            )
        }

        ExportFileType.JPG, ExportFileType.PNG, ExportFileType.TIF, ExportFileType.HEIF -> {
            val mimeType = fileType.toMimeType()
            val extension = fileType.extension

            if (pages.size == 1) {
                val imageFile = File(context.cacheDir, "$safeFileName.$extension")
                imageFile.outputStream().use { out ->
                    writeSingleImageToStream(
                        output = out,
                        page = pages[0],
                        fileType = fileType,
                        fileSize = fileSize,
                        watermarkSettings = watermarkSettings,
                        temporaryDirectory = context.cacheDir,
                        dpi = dpi
                    )
                }

                val uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    imageFile
                )

                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = mimeType
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newUri(context.contentResolver, fileName, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "共享扫描图片"))
            } else {
                val uris = ArrayList<Uri>()
                for (i in pages.indices) {
                    val imageFile = File(context.cacheDir, "${safeFileName}_${i + 1}.$extension")
                    imageFile.outputStream().use { out ->
                        writeSingleImageToStream(
                            output = out,
                            page = pages[i],
                            fileType = fileType,
                            fileSize = fileSize,
                            watermarkSettings = watermarkSettings,
                            temporaryDirectory = context.cacheDir,
                            dpi = dpi
                        )
                    }

                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        imageFile
                    )
                    uris.add(uri)
                }

                val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                    type = mimeType
                    putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    if (uris.isNotEmpty()) {
                        clipData = ClipData.newUri(context.contentResolver, fileName, uris.first())
                        uris.drop(1).forEach { clipData?.addItem(ClipData.Item(it)) }
                    }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "共享扫描图片"))
            }
        }
    }
}

fun executePrint(
    context: Context,
    pages: List<ScannedPage>,
    fileName: String,
    fileSize: ExportFileSize,
    dpi: Int = pages.firstOrNull()?.exportDpi ?: 300
) {
 ||   require(dpi == 300 || dpi == 600) { "导出分辨率仅支持 300 或 600 DPI" }
    if (pages.isEmpty()) {
        throw IllegalArgumentException("没有可打印的文档")
    }

    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        ?: throw IllegalStateException("当前设备不支持系统打印")

    val pdfFile = File(context.cacheDir, "${sanitizeExportFileName(fileName)}-print.pdf")
    pdfFile.outputStream().use { out ->
        writePdfToStream(out, pages, fileSize, dpi = dpi)
    }

    printManager.print(
        fileName,
        PdfFilePrintAdapter(context, pdfFile, fileName),
        PrintAttributes.Builder()
            .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
            .build()
    )
}

fun executeSharePlainText(
    context: Context,
    fileName: String,
    text: String
) {
    val normalizedText = text.trim()
    require(normalizedText.isNotBlank()) { "没有可导出的文字内容" }

    val textFile = File(context.cacheDir, "${sanitizeExportFileName(fileName)}.txt")
    textFile.writeText(normalizedText, Charsets.UTF_8)
    shareSingleFile(
        context = context,
        file = textFile,
        mimeType = "text/plain",
        chooserTitle = "导出 TXT 文本",
        subject = fileName
    )
}

fun executeShareWordDocument(
    context: Context,
    fileName: String,
    text: String
) {
    val normalizedText = text.trim()
    require(normalizedText.isNotBlank()) { "没有可导出的文字内容" }

    val docFile = File(context.cacheDir, "${sanitizeExportFileName(fileName)}.docx")
    docFile.outputStream().use { output -> writeTextDocxToStream(output, normalizedText) }
    shareSingleFile(
        context = context,
        file = docFile,
        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        chooserTitle = "导出 Word 文档",
        subject = fileName
    )
}

fun writeExportToStream(
    output: OutputStream,
    pages: List<ScannedPage>,
    fileType: ExportFileType,
    fileSize: ExportFileSize,
    watermarkSettings: ExportWatermarkSettings = ExportWatermarkSettings(),
    temporaryDirectory: File? = null,
    dpi: Int = pages.firstOrNull()?.exportDpi ?: 300
) {
 ||   require(dpi == 300 || dpi == 600) { "导出分辨率仅支持 300 或 600 DPI" }
    when (fileType) {
        ExportFileType.PDF -> writePdfToStream(output, pages, fileSize, watermarkSettings, dpi)
        ExportFileType.DOCX -> writeDocxToStream(output, pages, fileSize, watermarkSettings, temporaryDirectory, dpi)
        ExportFileType.JPG, ExportFileType.PNG, ExportFileType.TIF, ExportFileType.HEIF -> {
            require(pages.size == 1) { "Only single-page image exports can be written to one file." }
            writeSingleImageToStream(
                output = output,
                page = pages.first(),
                fileType = fileType,
                fileSize = fileSize,
                watermarkSettings = watermarkSettings,
                temporaryDirectory = temporaryDirectory,
                dpi = dpi
            )
        }
    }
}

/** Writes a standards-compliant Office Open XML document containing one image per scan page. */
fun writeDocxToStream(
    output: OutputStream,
    pages: List<ScannedPage>,
    fileSize: ExportFileSize,
    watermarkSettings: ExportWatermarkSettings = ExportWatermarkSettings(),
    temporaryDirectory: File? = null,
    dpi: Int = pages.firstOrNull()?.exportDpi ?: 300
) {
 ||   require(dpi == 300 || dpi == 600) { "导出分辨率仅支持 300 或 600 DPI" }
    require(pages.isNotEmpty()) { "没有可导出的扫描页" }
    val tempDir = temporaryDirectory ?: File(System.getProperty("java.io.tmpdir") ?: ".")
    if (!tempDir.exists()) check(tempDir.mkdirs()) { "无法创建 DOCX 临时目录" }
    val imageFiles = ArrayList<File>(pages.size)
    val imageExtents = ArrayList<Pair<Long, Long>>(pages.size)
    val footerHeightPx = if (watermarkSettings.hasBottomWatermark) {
        BottomWatermarkLayout.footerHeightPx(
            dpi, watermarkSettings.bottomFontSizePt,
            watermarkSettings.bottomVerticalPaddingMm, watermarkSettings.bottomPaddingMm
        )
    } else 0
    val footerHeightTwips = BottomWatermarkLayout.footerHeightTwips(dpi, footerHeightPx)
    try {
        pages.forEachIndexed { index, page ->
            try {
                withPageExportBitmap(page) { original ->
                    val scaled = scaleBitmapForExport(original, fileSize.scale)
                    try {
                        val marked = applyExportWatermarksToBitmap(scaled, watermarkSettings, dpi)
                        try {
                            val imageFile = File.createTempFile("jz-docx-${index + 1}-", ".png", tempDir)
                            try {
                                imageFile.outputStream().use { imageOutput ->
                                    writePngWithDpi(marked, dpi, imageOutput)
                                }
                                imageFiles += imageFile
                                imageExtents.add(DocxLayout.imageExtent(marked.width, marked.height, footerHeightTwips))
                            } catch (error: Throwable) {
                                imageFile.delete()
                                throw error
                            }
                        } finally {
                            if (marked !== scaled) marked.recycle()
                        }
                    } finally {
                        if (scaled !== original) scaled.recycle()
                    }
                }
            } catch (memoryError: OutOfMemoryError) {
                throw IllegalStateException(
                    "设备内存不足，无法生成 ${dpi} DPI Word 页面；请减少页数或切换高清（300 DPI）。",
                    memoryError
                )
            }
        }

        val document = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" ")
            append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" ")
            append("xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\" ")
            append("xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" ")
            append("xmlns:pic=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><w:body>")
            imageFiles.indices.forEach { index ->
                val (cx, cy) = imageExtents[index]
                val rid = index + 1
                append("<w:p><w:pPr><w:jc w:val=\"center\"/></w:pPr><w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\">")
                append("<wp:extent cx=\"$cx\" cy=\"$cy\"/><wp:docPr id=\"$rid\" name=\"Scan page $rid\"/><wp:cNvGraphicFramePr><a:graphicFrameLocks noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>")
                append("<a:graphic><a:graphicData uri=\"http://schemas.openxmlformats.org/drawingml/2006/picture\"><pic:pic><pic:nvPicPr><pic:cNvPr id=\"$rid\" name=\"image$rid.png\"/><pic:cNvPicPr/></pic:nvPicPr>")
                append("<pic:blipFill><a:blip r:embed=\"rId$rid\"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill><pic:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"$cx\" cy=\"$cy\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>")
                if (index < imageFiles.lastIndex) append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
            }
            append("<w:sectPr><w:pgSz w:w=\"${DocxLayout.PAGE_WIDTH_TWIPS}\" w:h=\"${DocxLayout.PAGE_HEIGHT_TWIPS + footerHeightTwips}\"/><w:pgMar w:top=\"${DocxLayout.MARGIN_TWIPS}\" w:right=\"${DocxLayout.MARGIN_TWIPS}\" w:bottom=\"${DocxLayout.MARGIN_TWIPS}\" w:left=\"${DocxLayout.MARGIN_TWIPS}\" w:header=\"360\" w:footer=\"360\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>")
        }
        val relationships = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
            append("<Relationship Id=\"rIdStyles\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
            imageFiles.indices.forEach { index ->
                val id = index + 1
                append("<Relationship Id=\"rId$id\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"media/image$id.png\"/>")
            }
            append("</Relationships>")
        }
        writeDocxPackage(output, document, relationships, imageFiles)
    } finally {
        imageFiles.forEach { it.delete() }
    }
}

/** Creates a real DOCX text document for OCR output, rather than HTML renamed to .doc. */
fun writeTextDocxToStream(output: OutputStream, text: String) {
    val paragraphs = text.lines().joinToString("") { line ->
        "<w:p><w:r><w:t xml:space=\"preserve\">${escapeXml(line)}</w:t></w:r></w:p>"
    }.ifBlank { "<w:p/>" }
    val document = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$paragraphs<w:sectPr><w:pgSz w:w="11906" w:h="16838"/><w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/></w:sectPr></w:body></w:document>"""
    writeDocxPackage(output, document, "", emptyList())
}

private fun writeDocxPackage(
    output: OutputStream,
    documentXml: String,
    documentRelationshipsXml: String,
    images: List<File>
) {
    ZipOutputStream(output).use { zip ->
        fun entry(name: String, content: String) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(content.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        entry("[Content_Types].xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Default Extension="png" ContentType="image/png"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/></Types>""")
        entry("_rels/.rels", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>""")
        entry("word/document.xml", documentXml)
        if (documentRelationshipsXml.isNotBlank()) entry("word/_rels/document.xml.rels", documentRelationshipsXml)
        entry("word/styles.xml", """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii="Arial" w:eastAsia="等线" w:hAnsi="Arial"/></w:rPr></w:rPrDefault></w:docDefaults></w:styles>""")
        images.forEachIndexed { index, imageFile ->
            zip.putNextEntry(ZipEntry("word/media/image${index + 1}.png"))
            imageFile.inputStream().use { it.copyTo(zip) }
            zip.closeEntry()
        }
        zip.finish()
    }
}

private fun escapeXml(value: String): String = buildString(value.length) {
    value.forEach { ch -> append(when (ch) {
        '&' -> "&amp;"; '<' -> "&lt;"; '>' -> "&gt;"; '"' -> "&quot;"; '\'' -> "&apos;"
        else -> if (ch == '\u0000' || (ch.code in 1..8) || ch.code in 11..12 || ch.code in 14..31) "" else ch.toString()
    }) }
}

fun writePdfToStream(
    output: OutputStream,
    pages: List<ScannedPage>,
    fileSize: ExportFileSize,
    watermarkSettings: ExportWatermarkSettings = ExportWatermarkSettings(),
    dpi: Int = pages.firstOrNull()?.exportDpi ?: 300
) {
 ||   require(dpi == 300 || dpi == 600) { "导出分辨率仅支持 300 或 600 DPI" }
    val pdfDocument = android.graphics.pdf.PdfDocument()
    try {
        for (i in pages.indices) {
            try {
                withPageExportBitmap(pages[i]) { originalBitmap ->
                val workingBmp = try {
                    scaleBitmapForExport(originalBitmap, fileSize.scale)
                } catch (memoryError: OutOfMemoryError) {
                    throw IllegalStateException(
                        "设备内存不足，无法准备 ${dpi} DPI PDF 页面；请切换高清（300 DPI）或减少导出页数。",
                        memoryError
                    )
                }
                try {
                    // PDF pages use physical A4 proportions (points), independent of the
                    // input photo resolution. Landscape scans become landscape A4 pages.
                    val landscape = workingBmp.width > workingBmp.height
                    val pageWidth = if (landscape) 842 else 595
                    val pageHeight = if (landscape) 595 else 842
                    // A non-empty footer adds a separate physical strip below the A4 page.
                    // With an empty footer this remains byte-for-byte the original A4 geometry.
                    val rasterSize = a4RasterSize(dpi, landscape)
                    val baseRasterWidth = rasterSize.width
                    val baseRasterHeight = rasterSize.height
                    val footerHeightPx = if (watermarkSettings.hasBottomWatermark) {
                        BottomWatermarkLayout.footerHeightPx(
                            dpi, watermarkSettings.bottomFontSizePt,
                            watermarkSettings.bottomVerticalPaddingMm, watermarkSettings.bottomPaddingMm
                        )
                    } else 0
                    val rasterWidth = baseRasterWidth
                    val rasterHeight = baseRasterHeight + footerHeightPx
                    val finalPageHeight = if (footerHeightPx == 0) pageHeight else
                        kotlin.math.round(rasterHeight * 72f / dpi).toInt().coerceAtLeast(pageHeight)
                    val pageInfo = android.graphics.pdf.PdfDocument.PageInfo.Builder(
                        pageWidth, finalPageHeight, i + 1
                    ).create()
                    val page = pdfDocument.startPage(pageInfo)
                    var pageBitmap: Bitmap? = null
                    try {
                        // Rasterize A4 at the selected density, then append footer pixels
                        // without shrinking or cropping the original scanned content.
                        val rasterBitmap = Bitmap.createBitmap(
                            rasterWidth, rasterHeight, Bitmap.Config.RGB_565
                        )
                        pageBitmap = rasterBitmap
                        val rasterCanvas = Canvas(rasterBitmap)
                        rasterCanvas.drawColor(Color.WHITE)
                        val marginPx = 18f * dpi / 72f
                        val availableWidth = rasterWidth - marginPx * 2f
                        val availableHeight = rasterHeight - marginPx * 2f
                        val scale = min(availableWidth / workingBmp.width, availableHeight / workingBmp.height)
                        val drawWidth = workingBmp.width * scale
                        val drawHeight = workingBmp.height * scale
                        val left = (rasterWidth - drawWidth) / 2f
                        val top = (rasterHeight - drawHeight) / 2f
                        val destination = RectF(left, top, left + drawWidth, top + drawHeight)
                        rasterCanvas.drawBitmap(
                            workingBmp, null, destination,
                            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                        )
                        drawWatermark(
                            canvas = rasterCanvas,
                            width = rasterWidth.toFloat(),
                            height = baseRasterHeight.toFloat(),
                            settings = watermarkSettings
                        )
                        if (footerHeightPx > 0) {
                            drawBottomWatermark(
                                canvas = rasterCanvas,
                                left = 0f,
                                top = baseRasterHeight.toFloat(),
                                width = rasterWidth.toFloat(),
                                height = footerHeightPx.toFloat(),
                                dpi = dpi,
                                settings = watermarkSettings
                            )
                        }
                        page.canvas.drawBitmap(
                            rasterBitmap, null,
                            RectF(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat()),
                            Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                        )
                    } catch (memoryError: OutOfMemoryError) {
                        throw IllegalStateException(
                            "设备内存不足，无法完成 ${dpi} DPI PDF 页面；请切换高清（300 DPI）或减少导出页数。",
                            memoryError
                        )
                    } finally {
                        pageBitmap?.recycle()
                        pdfDocument.finishPage(page)
                    }
                } finally {
                    if (workingBmp !== originalBitmap) {
                        workingBmp.recycle()
                    }
                }
                }
            } catch (memoryError: OutOfMemoryError) {
                throw IllegalStateException(
                    "设备内存不足，无法准备 ${dpi} DPI PDF 页面；请切换高清（300 DPI）或减少导出页数。",
                    memoryError
                )
            }
        }
        pdfDocument.writeTo(output)
    } finally {
        pdfDocument.close()
    }
}

private class PdfFilePrintAdapter(
    private val context: Context,
    private val pdfFile: File,
    private val documentName: String
) : PrintDocumentAdapter() {

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal.isCanceled) {
            callback.onLayoutCancelled()
            return
        }

        val info = PrintDocumentInfo.Builder("$documentName.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal,
        callback: WriteResultCallback
    ) {
        try {
            if (cancellationSignal.isCanceled) {
                callback.onWriteCancelled()
                return
            }

            FileInputStream(pdfFile).use { input ->
                FileOutputStream(destination.fileDescriptor).use { output ->
                    input.copyTo(output)
                    output.flush()
                }
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            Log.e("JuZiScan", "Print write failed", e)
            callback.onWriteFailed(e.message ?: context.getString(android.R.string.untitled))
        }
    }
}

private fun writeSingleImageToStream(
    output: OutputStream,
    page: ScannedPage,
    fileType: ExportFileType,
    fileSize: ExportFileSize,
    watermarkSettings: ExportWatermarkSettings = ExportWatermarkSettings(),
    temporaryDirectory: File? = null,
    dpi: Int = page.exportDpi
) {
 ||   require(dpi == 300 || dpi == 600) { "导出分辨率仅支持 300 或 600 DPI" }
    try {
        withPageExportBitmap(page) { originalBitmap ->
            val workingBmp = scaleBitmapForExport(originalBitmap, fileSize.scale)
        try {
            val exportBitmap = applyExportWatermarksToBitmap(workingBmp, watermarkSettings, dpi)
            try {
                when (fileType) {
                    ExportFileType.JPG -> writeJpegWithDpi(exportBitmap, fileSize.quality, dpi, output)
                    ExportFileType.PNG -> writePngWithDpi(exportBitmap, dpi, output)
                    ExportFileType.TIF -> writeTiffToStream(exportBitmap, output, dpi)
                    ExportFileType.HEIF -> writeHeifToStream(
                        exportBitmap,
                        output,
                        temporaryDirectory ?: File(System.getProperty("java.io.tmpdir") ?: "."),
                        dpi
                    )
                    else -> throw IllegalArgumentException("不支持的单页图片格式：${fileType.label}")
                }
            } finally {
                if (exportBitmap !== workingBmp && !exportBitmap.isRecycled) exportBitmap.recycle()
            }
        } finally {
            if (workingBmp !== originalBitmap) {
                workingBmp.recycle()
            }
        }
    }
    } catch (memoryError: OutOfMemoryError) {
        throw IllegalStateException(
            "设备内存不足，无法导出 ${dpi} DPI 图片；请减少页数或切换高清（300 DPI）。",
            memoryError
        )
    }
}

private fun writeJpegWithDpi(bitmap: Bitmap, quality: Int, dpi: Int, output: OutputStream) {
    val encoded = ByteArrayOutputStream()
    check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, encoded)) { "JPG 图像编码失败" }
    output.write(addJpegDpiMetadata(encoded.toByteArray(), dpi))
}

private fun writePngWithDpi(bitmap: Bitmap, dpi: Int, output: OutputStream) {
    val encoded = ByteArrayOutputStream()
    check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, encoded)) { "PNG 图像编码失败" }
    output.write(addPngDpiChunk(encoded.toByteArray(), dpi))
}

private fun writeTiffToStream(bitmap: Bitmap, output: OutputStream, dpi: Int) {
    val width = bitmap.width
    val height = bitmap.height
    val byteCount = width.toLong() * height.toLong() * 3L
    require(byteCount <= 0x7fffffffL) { "TIFF 图片尺寸过大，无法生成单条图像数据" }

    fun writeShort(value: Int) {
        output.write(value and 0xff)
        output.write((value ushr 8) and 0xff)
    }
    fun writeInt(value: Long) {
        output.write((value and 0xff).toInt())
        output.write(((value ushr 8) and 0xff).toInt())
        output.write(((value ushr 16) and 0xff).toInt())
        output.write(((value ushr 24) and 0xff).toInt())
    }
    fun entry(tag: Int, type: Int, count: Long, value: Long, shortValue: Boolean = false) {
        writeShort(tag); writeShort(type); writeInt(count)
        if (shortValue) {
            writeShort(value.toInt()); writeShort(0)
        } else writeInt(value)
    }

    // Classic little-endian TIFF, RGB, uncompressed, one strip.
    output.write('I'.code); output.write('I'.code); writeShort(42); writeInt(8)
    writeShort(13)
    entry(256, 4, 1, width.toLong())
    entry(257, 4, 1, height.toLong())
    entry(258, 3, 3, 170, shortValue = false)
    entry(259, 3, 1, 1, shortValue = true)
    entry(262, 3, 1, 2, shortValue = true)
    entry(273, 4, 1, 192)
    entry(277, 3, 1, 3, shortValue = true)
    entry(278, 4, 1, height.toLong())
    entry(279, 4, 1, byteCount)
    entry(282, 5, 1, 176)
    entry(283, 5, 1, 184)
    entry(284, 3, 1, 1, shortValue = true)
    entry(296, 3, 1, 2, shortValue = true)
    writeInt(0) // next IFD
    writeShort(8); writeShort(8); writeShort(8) // BitsPerSample
    writeInt(dpi.toLong()); writeInt(1) // XResolution
    writeInt(dpi.toLong()); writeInt(1) // YResolution

    val row = IntArray(width)
    val rgb = ByteArray(width * 3)
    for (y in 0 until height) {
        bitmap.getPixels(row, 0, width, 0, y, width, 1)
        var offset = 0
        for (pixel in row) {
            rgb[offset++] = android.graphics.Color.red(pixel).toByte()
            rgb[offset++] = android.graphics.Color.green(pixel).toByte()
            rgb[offset++] = android.graphics.Color.blue(pixel).toByte()
        }
        output.write(rgb)
    }
}

private fun writeHeifToStream(bitmap: Bitmap, output: OutputStream, temporaryDirectory: File, dpi: Int) {
    require(Build.VERSION.SDK_INT >= 28) { "HEIF 导出需要 Android 9 或更高版本；请改用 JPG、PNG 或 PDF。" }
    if (!temporaryDirectory.exists()) {
        check(temporaryDirectory.mkdirs()) { "无法创建 HEIF 临时目录" }
    }
    val tempFile = File.createTempFile("juziscan-export-", ".heif", temporaryDirectory)
    var writer: HeifWriter? = null
    try {
        writer = HeifWriter.Builder(
            tempFile.absolutePath,
            bitmap.width,
            bitmap.height,
            HeifWriter.INPUT_MODE_BITMAP
        ).setQuality(90).setMaxImages(1).build()
        val exifData = buildHeifExifDpiData(dpi, bitmap.width, bitmap.height)
        writer.start()
        writer.addBitmap(bitmap)
        writer.addExifData(0, exifData, 0, exifData.size)
        writer.stop(10_000)
        tempFile.inputStream().use { it.copyTo(output) }
    } finally {
        runCatching { writer?.close() }
        tempFile.delete()
    }
}

fun writeSingleImageToFile(
    file: File,
    page: ScannedPage,
    fileType: ExportFileType,
    fileSize: ExportFileSize,
    watermarkSettings: ExportWatermarkSettings = ExportWatermarkSettings(),
    dpi: Int = page.exportDpi
) {
    try {
        file.outputStream().use { out ->
            writeSingleImageToStream(
                output = out,
                page = page,
                fileType = fileType,
                fileSize = fileSize,
                watermarkSettings = watermarkSettings,
                temporaryDirectory = file.parentFile,
                dpi = dpi
            )
        }
    } catch (error: Throwable) {
        file.delete()
        throw error
    }
}

private fun shareSingleFile(
    context: Context,
    file: File,
    mimeType: String,
    chooserTitle: String,
    subject: String? = null
) {
    val uri = FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        file
    )

    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        subject?.let { putExtra(Intent.EXTRA_SUBJECT, it) }
        clipData = ClipData.newUri(context.contentResolver, subject ?: file.nameWithoutExtension, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, chooserTitle))
}

private fun applyExportWatermarksToBitmap(
    bitmap: Bitmap,
    settings: ExportWatermarkSettings,
    dpi: Int
): Bitmap {
    val hasCenterOrTiled = settings.enabled || settings.brandMarkEnabled
    if (!settings.hasBottomWatermark) {
        return if (hasCenterOrTiled) applyWatermarkToBitmap(bitmap, settings) else bitmap
    }

    val footerHeight = BottomWatermarkLayout.footerHeightPx(
        dpi, settings.bottomFontSizePt,
        settings.bottomVerticalPaddingMm, settings.bottomPaddingMm
    )
    val extended = try {
        Bitmap.createBitmap(bitmap.width, bitmap.height + footerHeight, Bitmap.Config.ARGB_8888)
    } catch (error: OutOfMemoryError) {
        throw IllegalStateException("设备内存不足，无法添加底部文字水印；请减少页数或使用高清（300 DPI）。", error)
    }
    try {
        val canvas = Canvas(extended)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(bitmap, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        if (hasCenterOrTiled) {
            // Preserve the original center/tiled watermark drawing area and appearance.
            drawWatermark(canvas, bitmap.width.toFloat(), bitmap.height.toFloat(), settings)
        }
        drawBottomWatermark(
            canvas, 0f, bitmap.height.toFloat(), bitmap.width.toFloat(),
            footerHeight.toFloat(), dpi, settings
        )
    } catch (error: Throwable) {
        extended.recycle()
        throw error
    }
    return extended
}

private fun drawBottomWatermark(
    canvas: Canvas,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    dpi: Int,
    settings: ExportWatermarkSettings
) {
    val text = settings.resolvedBottomText
    if (text.isBlank() || width <= 0f || height <= 0f) return
    val textSize = settings.bottomFontSizePt.coerceIn(4f, 72f) * dpi / 72f
    val horizontalPadding = 3f * dpi / 25.4f
    val verticalPadding = settings.bottomVerticalPaddingMm.coerceIn(0f, 30f) * dpi / 25.4f
    val bottomPadding = settings.bottomPaddingMm.coerceIn(0f, 50f) * dpi / 25.4f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = settings.bottomTextColor
        this.textSize = textSize
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
    }
    val metrics = paint.fontMetrics
    val baseline = top + height - bottomPadding - verticalPadding - metrics.descent
    val textWidth = paint.measureText(text)
    if (settings.bottomBackgroundEnabled) {
        val rect = RectF(
            left + (width - textWidth) / 2f - horizontalPadding,
            baseline + metrics.ascent - verticalPadding,
            left + (width + textWidth) / 2f + horizontalPadding,
            baseline + metrics.descent + verticalPadding
        )
        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = settings.bottomBackgroundColor }
        val radius = min(horizontalPadding, verticalPadding.coerceAtLeast(1f))
        canvas.drawRoundRect(rect, radius, radius, background)
    }
    canvas.drawText(text, left + width / 2f, baseline, paint)
}

fun applyWatermarkToBitmap(
    bitmap: Bitmap,
    settings: ExportWatermarkSettings
): Bitmap {
    val mutableBitmap = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(mutableBitmap)
    canvas.drawBitmap(bitmap, 0f, 0f, null)
    drawWatermark(canvas, bitmap.width.toFloat(), bitmap.height.toFloat(), settings)
    return mutableBitmap
}

fun drawWatermark(
    canvas: Canvas,
    width: Float,
    height: Float,
    settings: ExportWatermarkSettings
) {
    if (settings.enabled) {
        drawCustomWatermark(canvas, width, height, settings)
    }
    if (settings.brandMarkEnabled) {
        drawBrandMark(canvas, width, height)
    }
}

private fun drawCustomWatermark(
    canvas: Canvas,
    width: Float,
    height: Float,
    settings: ExportWatermarkSettings
) {

    val text = settings.resolvedText
    if (text.isBlank()) return

    val textSize = min(width, height) * if (settings.style == WatermarkStyleOption.Center) 0.055f else 0.042f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(settings.strength.alpha, 120, 128, 150)
        this.textSize = textSize
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    when (settings.style) {
        WatermarkStyleOption.Center -> {
            canvas.save()
            canvas.rotate(-24f, width / 2f, height / 2f)
            val baseline = height / 2f - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(text, width / 2f, baseline, paint)
            canvas.restore()
        }

        WatermarkStyleOption.DiagonalRepeat -> {
            val diagonal = hypot(width.toDouble(), height.toDouble()).toFloat()
            val horizontalStep = paint.measureText(text) + width * 0.16f
            val verticalStep = textSize * 3.2f
            canvas.save()
            canvas.rotate(-24f, width / 2f, height / 2f)
            var y = -diagonal
            var rowIndex = 0
            while (y <= diagonal) {
                var x = -diagonal + if (rowIndex % 2 == 0) 0f else horizontalStep / 2f
                while (x <= diagonal) {
                    canvas.drawText(text, x, y, paint)
                    x += horizontalStep
                }
                y += verticalStep
                rowIndex++
            }
            canvas.restore()
        }
    }
}

private fun drawBrandMark(
    canvas: Canvas,
    width: Float,
    height: Float
) {
    val text = "🍊 桔子扫描"
    val shortEdge = min(width, height)
    val textSize = shortEdge * 0.044f
    val horizontalPadding = textSize * 0.55f
    val verticalPadding = textSize * 0.36f
    val edgeMargin = shortEdge * 0.025f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(125, 104, 109, 122)
        this.textSize = textSize
        textAlign = Paint.Align.RIGHT
        isFakeBoldText = true
    }
    val textWidth = paint.measureText(text)
    val textHeight = paint.descent() - paint.ascent()
    val right = width - edgeMargin
    val bottom = height - edgeMargin
    val background = RectF(
        right - textWidth - horizontalPadding * 2f,
        bottom - textHeight - verticalPadding * 2f,
        right,
        bottom
    )
    val backgroundPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(150, 255, 255, 255)
    }
    canvas.drawRoundRect(background, textSize * 0.28f, textSize * 0.28f, backgroundPaint)
    val baseline = background.centerY() - (paint.ascent() + paint.descent()) / 2f
    canvas.drawText(text, background.right - horizontalPadding, baseline, paint)
}

private fun scaleBitmapForExport(bitmap: Bitmap, scale: Float): Bitmap {
    if (scale == 1.0f) return bitmap
    val newWidth = (bitmap.width * scale).toInt().coerceAtLeast(1)
    val newHeight = (bitmap.height * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true)
}

private inline fun <T> withPageExportBitmap(
    page: ScannedPage,
    block: (Bitmap) -> T
): T {
    val originalBitmap = requireNotNull(page.processedBitmap)
    val exportBitmap = if (page.rotationDegrees % 360f == 0f) {
        originalBitmap
    } else {
        SimpleDocumentScanner.rotate(originalBitmap, page.rotationDegrees)
    }
    return try {
        block(exportBitmap)
    } finally {
        if (exportBitmap !== originalBitmap) {
            exportBitmap.recycle()
        }
    }
}

fun ExportFileType.toMimeType(): String = when (this) {
    ExportFileType.PDF -> "application/pdf"
    ExportFileType.DOCX -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    ExportFileType.PNG -> "image/png"
    ExportFileType.JPG -> "image/jpeg"
    ExportFileType.TIF -> "image/tiff"
    ExportFileType.HEIF -> "image/heif"
}

fun buildPrintJobName(): String = "JuZiScan_${System.currentTimeMillis()}"

fun buildIdCardCompositePage(
    pages: List<ScannedPage>,
    documentType: IdCardDocumentType,
    layout: IdCardLayoutOption,
    dpi: Int = 300
): ScannedPage {
    val composite = buildIdCardCompositeBitmap(pages, documentType, layout, dpi)
    return ScannedPage(
        sourceBitmap = composite,
        exportDpi = dpi,
        processedBitmap = composite,
        previewBitmap = preparePreviewBitmap(composite)
    )
}

fun buildIdCardCompositeBitmap(
    pages: List<ScannedPage>,
    documentType: IdCardDocumentType,
    layout: IdCardLayoutOption,
    dpi: Int = 300
): Bitmap {
    require(dpi == 300 || dpi == 600) { "不支持的扫描分辨率" }
    val widthPx = if (dpi == 600) A4_WIDTH_PX * 2 else A4_WIDTH_PX
    val heightPx = if (dpi == 600) A4_HEIGHT_PX * 2 else A4_HEIGHT_PX
    val canvasBitmap = try {
        Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    } catch (memoryError: OutOfMemoryError) {
        throw IllegalStateException(
            "设备内存不足，无法生成 ${dpi} DPI 证件 A4 页面；请切换高清（300 DPI）后重试。",
            memoryError
        )
    }
    val canvas = Canvas(canvasBitmap)
    canvas.drawColor(Color.WHITE)

    val pixelsPerMillimeter = min(
        widthPx / A4_WIDTH_MM,
        heightPx / A4_HEIGHT_MM
    )
    val gapPx = DEFAULT_ID_CARD_GAP_MM * pixelsPerMillimeter
    val minMarginPx = MIN_ID_CARD_MARGIN_MM * pixelsPerMillimeter
    val itemWidthPx = documentType.widthMm * pixelsPerMillimeter
    val itemHeightPx = documentType.heightMm * pixelsPerMillimeter
    val totalWidthPx = itemWidthPx * layout.columns + gapPx * (layout.columns - 1)
    val totalHeightPx = itemHeightPx * layout.rows + gapPx * (layout.rows - 1)
    val availableWidthPx = widthPx - minMarginPx * 2f
    val availableHeightPx = heightPx - minMarginPx * 2f
    val scale = min(
        1f,
        min(
            availableWidthPx / totalWidthPx,
            availableHeightPx / totalHeightPx
        )
    )
    val scaledItemWidthPx = itemWidthPx * scale
    val scaledItemHeightPx = itemHeightPx * scale
    val scaledGapPx = gapPx * scale
    val layoutWidthPx = scaledItemWidthPx * layout.columns + scaledGapPx * (layout.columns - 1)
    val layoutHeightPx = scaledItemHeightPx * layout.rows + scaledGapPx * (layout.rows - 1)
    val startLeft = (widthPx - layoutWidthPx) / 2f
    val startTop = (heightPx - layoutHeightPx) / 2f

    repeat(layout.captureCount) { index ->
        val row = index / layout.columns
        val column = index % layout.columns
        val left = startLeft + column * (scaledItemWidthPx + scaledGapPx)
        val top = startTop + row * (scaledItemHeightPx + scaledGapPx)
        val cellRect = RectF(left, top, left + scaledItemWidthPx, top + scaledItemHeightPx)
        drawIdCardSlot(
            canvas = canvas,
            cellRect = cellRect,
            page = pages.getOrNull(index),
            documentType = documentType
        )
    }

    return canvasBitmap
}

private fun drawIdCardSlot(
    canvas: Canvas,
    cellRect: RectF,
    page: ScannedPage?,
    documentType: IdCardDocumentType
) {
    val bitmap = page?.processedBitmap ?: return
    val targetAspect = documentType.widthMm / documentType.heightMm
    val drawRect = fitRectWithAspect(cellRect, targetAspect)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    if (documentType.key == "identity_card") {
        // ISO/IEC 7810 ID-1 cards use an approximately 3.18 mm corner radius.
        // Clip only the ID card output; do not round certificates or other documents.
        val pixelsPerMm = min(
            drawRect.width() / documentType.widthMm.coerceAtLeast(1f),
            drawRect.height() / documentType.heightMm.coerceAtLeast(1f)
        )
        val radiusPx = (3.18f * pixelsPerMm).coerceAtLeast(0f)
        val roundedPath = android.graphics.Path().apply {
            addRoundRect(drawRect, radiusPx, radiusPx, android.graphics.Path.Direction.CW)
        }
        val saveCount = canvas.save()
        canvas.clipPath(roundedPath)
        canvas.drawBitmap(bitmap, null, drawRect, paint)
        canvas.restoreToCount(saveCount)
    } else {
        canvas.drawBitmap(bitmap, null, drawRect, paint)
    }
}

private fun fitRectWithAspect(
    bounds: RectF,
    aspect: Float
): RectF {
    val safeAspect = aspect.coerceAtLeast(0.1f)
    val boundsAspect = bounds.width() / bounds.height()
    return if (boundsAspect > safeAspect) {
        val targetWidth = bounds.height() * safeAspect
        val horizontalInset = (bounds.width() - targetWidth) / 2f
        RectF(
            bounds.left + horizontalInset,
            bounds.top,
            bounds.right - horizontalInset,
            bounds.bottom
        )
    } else {
        val targetHeight = bounds.width() / safeAspect
        val verticalInset = (bounds.height() - targetHeight) / 2f
        RectF(
            bounds.left,
            bounds.top + verticalInset,
            bounds.right,
            bounds.bottom - verticalInset
        )
    }
}
