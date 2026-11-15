package com.example.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.model.CoordSource
import com.example.data.model.DetectionStatus
import com.example.data.model.InvasiveDetection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class ExportFormat(
    val label: String,
    val extension: String,
    val mimeType: String
) {
    CSV("CSV (.csv)", "csv", "text/csv"),
    PDF("PDF (.pdf)", "pdf", "application/pdf")
}

object PlantReportExporter {

    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f

    fun getFileProviderUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun createCameraCaptureUri(context: Context, isVideo: Boolean): Uri {
        val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
        val ext = if (isVideo) "mp4" else "jpg"
        val prefix = if (isVideo) "device_vid" else "device_img"
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}.$ext")
        return getFileProviderUri(context, file)
    }

    fun generateCsvContent(
        detections: List<InvasiveDetection>,
        nowEpochMs: Long = System.currentTimeMillis()
    ): String {
        val sb = StringBuilder()
        sb.appendLine(
            "Index,Species,Status,Confidence (%),Severity,Latitude,Longitude,Coordinate Source,Detected (CST),Rover Route,Google Maps Link,Removal Advice"
        )
        detections.forEachIndexed { index, det ->
            val coords = GeoUtils.formatCoords(det.latitude, det.longitude).split(",")
            val latStr = coords.getOrNull(0)?.trim() ?: det.latitude.toString()
            val lngStr = coords.getOrNull(1)?.trim() ?: det.longitude.toString()
            val fields = listOf(
                (index + 1).toString(),
                det.speciesName,
                statusLabel(det.status),
                det.confidencePercent.toString(),
                det.severity,
                latStr,
                lngStr,
                coordSourceLabel(det.coordSource),
                TimeUtils.formatCstTimestamp(det.createdAt),
                det.routeName.ifBlank { "Unassigned" },
                "https://maps.google.com/?q=${det.latitude},${det.longitude}",
                det.eradicationAdvice
            )
            sb.appendLine(fields.joinToString(",") { csvEscape(it) })
        }
        return sb.toString().trimEnd()
    }

    suspend fun exportToFile(
        context: Context,
        detections: List<InvasiveDetection>,
        format: ExportFormat
    ): File = withContext(Dispatchers.IO) {
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        // Clean old temporary export files so cache stays tidy
        exportDir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(5)?.forEach {
            runCatching { it.delete() }
        }
        val stamp = System.currentTimeMillis()
        when (format) {
            ExportFormat.CSV -> {
                val outFile = File(exportDir, "greenguardian_invasive_plants_$stamp.csv")
                outFile.writeText(generateCsvContent(detections, stamp), Charsets.UTF_8)
                outFile
            }

            ExportFormat.PDF -> {
                val outFile = File(exportDir, "greenguardian_invasive_plants_$stamp.pdf")
                writePdfDocument(outFile, detections, stamp)
                outFile
            }
        }
    }

    fun triggerEmailShareIntent(
        context: Context,
        file: File,
        format: ExportFormat,
        recipient: String,
        detectionsCount: Int,
        summaryBody: String
    ) {
        val contentUri = getFileProviderUri(context, file)
        val subject = "GreenGuardian Invasive Plants Report (${format.extension.uppercase()}) — ${
            TimeUtils.formatCstDateTime(System.currentTimeMillis())
        }"

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = format.mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            if (recipient.isNotBlank()) {
                putExtra(Intent.EXTRA_EMAIL, arrayOf(recipient))
            }
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(
                Intent.EXTRA_TEXT,
                "Attached is the ${format.extension.uppercase()} coordinate report for $detectionsCount detected invasive plant(s).\n\n$summaryBody"
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = ClipData.newUri(context.contentResolver, file.name, contentUri)
        }

        try {
            context.startActivity(
                Intent.createChooser(
                    shareIntent,
                    "Send ${format.extension.uppercase()} Report via Email / Gmail"
                )
            )
        } catch (_: Exception) {
            Toast.makeText(
                context,
                "No email or sharing app available on this device.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun writePdfDocument(
        outFile: File,
        detections: List<InvasiveDetection>,
        generatedEpochMs: Long
    ) {
        try {
            writeNativePdfDocument(outFile, detections, generatedEpochMs)
        } catch (_: Throwable) {
            writeFallbackPdf14(outFile, detections, generatedEpochMs)
        }
    }

    private fun writeNativePdfDocument(
        outFile: File,
        detections: List<InvasiveDetection>,
        generatedEpochMs: Long
    ) {
        val document = PdfDocument()
        try {
            val headerBgPaint = Paint().apply { color = Color.rgb(20, 83, 45) }
            val cardBgPaint = Paint().apply { color = Color.rgb(244, 249, 245) }
            val cardBorderPaint = Paint().apply {
                color = Color.rgb(187, 224, 200)
                style = Paint.Style.STROKE
                strokeWidth = 1f
            }
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 16f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(220, 252, 231)
                textSize = 10f
            }
            val speciesPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(15, 23, 42)
                textSize = 12f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
            val coordsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(21, 128, 61)
                textSize = 10.5f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(51, 65, 85)
                textSize = 9.5f
            }
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(100, 116, 139)
                textSize = 8.5f
            }

            val contentWidth = PAGE_WIDTH - (MARGIN * 2) - 20f
            var pageNum = 1
            var page = document.startPage(PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create())
            var canvas = page.canvas

            fun drawPageHeader(isContinuation: Boolean) {
                canvas.drawRoundRect(
                    RectF(MARGIN, MARGIN, PAGE_WIDTH - MARGIN, MARGIN + 58f),
                    10f,
                    10f,
                    headerBgPaint
                )
                canvas.drawText(
                    if (isContinuation) {
                        "GreenGuardian — Invasive Plants Report (Page $pageNum)"
                    } else {
                        "GreenGuardian — Invasive Plants & GPS Report"
                    },
                    MARGIN + 14f,
                    MARGIN + 24f,
                    titlePaint
                )
                canvas.drawText(
                    "Generated: ${TimeUtils.formatCstDateTime(generatedEpochMs)}  •  Total Listed: ${detections.size}",
                    MARGIN + 14f,
                    MARGIN + 43f,
                    subHeaderPaint
                )
            }

            drawPageHeader(isContinuation = false)
            var cursorY = MARGIN + 74f

            detections.forEachIndexed { idx, det ->
                val adviceLines = if (det.eradicationAdvice.isNotBlank()) {
                    wrapText("Removal: ${det.eradicationAdvice}", bodyPaint, contentWidth)
                } else {
                    emptyList()
                }
                val cardHeight = 76f + (adviceLines.size * 12f)

                if (cursorY + cardHeight > PAGE_HEIGHT - MARGIN - 20f) {
                    canvas.drawText(
                        "Page $pageNum",
                        PAGE_WIDTH - MARGIN - 36f,
                        PAGE_HEIGHT - 16f,
                        footerPaint
                    )
                    document.finishPage(page)
                    pageNum++
                    page = document.startPage(
                        PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
                    )
                    canvas = page.canvas
                    drawPageHeader(isContinuation = true)
                    cursorY = MARGIN + 74f
                }

                val cardRect = RectF(MARGIN, cursorY, PAGE_WIDTH - MARGIN, cursorY + cardHeight)
                canvas.drawRoundRect(cardRect, 8f, 8f, cardBgPaint)
                canvas.drawRoundRect(cardRect, 8f, 8f, cardBorderPaint)

                var lineY = cursorY + 18f
                canvas.drawText(
                    "${idx + 1}. ${det.speciesName}  [${statusLabel(det.status)}]  •  ${det.confidencePercent}% (${det.severity})",
                    MARGIN + 10f,
                    lineY,
                    speciesPaint
                )
                lineY += 15f

                val coords = GeoUtils.formatCoords(det.latitude, det.longitude)
                canvas.drawText(
                    "GPS: $coords  (${coordSourceLabel(det.coordSource)})",
                    MARGIN + 10f,
                    lineY,
                    coordsPaint
                )
                lineY += 14f

                val routePart = if (det.routeName.isNotBlank()) "  •  Route: ${det.routeName}" else ""
                canvas.drawText(
                    "Detected: ${TimeUtils.formatCstTimestamp(det.createdAt)}$routePart",
                    MARGIN + 10f,
                    lineY,
                    bodyPaint
                )
                lineY += 13f

                canvas.drawText(
                    "Maps: https://maps.google.com/?q=${det.latitude},${det.longitude}",
                    MARGIN + 10f,
                    lineY,
                    bodyPaint
                )
                lineY += 13f

                for (adviceLine in adviceLines) {
                    canvas.drawText(adviceLine, MARGIN + 10f, lineY, bodyPaint)
                    lineY += 12f
                }

                cursorY += cardHeight + 10f
            }

            canvas.drawText(
                "Page $pageNum",
                PAGE_WIDTH - MARGIN - 36f,
                PAGE_HEIGHT - 16f,
                footerPaint
            )
            document.finishPage(page)

            FileOutputStream(outFile).use { fos ->
                document.writeTo(fos)
            }
        } finally {
            runCatching { document.close() }
        }
    }

    private fun writeFallbackPdf14(
        outFile: File,
        detections: List<InvasiveDetection>,
        generatedEpochMs: Long
    ) {
        val lines = mutableListOf<String>()
        lines.add("GreenGuardian - Invasive Plants & GPS Report")
        lines.add("Generated: ${TimeUtils.formatCstDateTime(generatedEpochMs)} | Targets: ${detections.size}")
        lines.add("------------------------------------------------------------")
        detections.forEachIndexed { idx, det ->
            val coords = GeoUtils.formatCoords(det.latitude, det.longitude)
            lines.add("${idx + 1}. ${det.speciesName} [${statusLabel(det.status)}] (${det.confidencePercent}%, ${det.severity})")
            lines.add("   GPS: $coords (${coordSourceLabel(det.coordSource)})")
            lines.add("   Detected: ${TimeUtils.formatCstTimestamp(det.createdAt)}")
            lines.add("   Maps: https://maps.google.com/?q=${det.latitude},${det.longitude}")
            if (det.eradicationAdvice.isNotBlank()) {
                lines.add("   Removal: ${det.eradicationAdvice.take(90)}")
            }
            lines.add("")
        }

        val linesPerPage = 48
        val pageChunks = lines.chunked(linesPerPage).ifEmpty { listOf(listOf("No detections")) }

        val objects = mutableListOf<String>()
        // 1: Catalog, 2: Pages, 3: Font, then pairs of (Page, Content)
        val pageObjIds = mutableListOf<Int>()
        var nextObjId = 4
        val pageEntries = mutableListOf<Pair<Int, String>>()

        for (chunk in pageChunks) {
            val pageId = nextObjId++
            val contentId = nextObjId++
            pageObjIds.add(pageId)
            val stream = buildString {
                appendLine("BT")
                appendLine("/F1 10 Tf")
                appendLine("36 800 Td")
                appendLine("15 TL")
                chunk.forEachIndexed { lineIdx, raw ->
                    val safe = raw
                        .replace("\\", "\\\\")
                        .replace("(", "\\(")
                        .replace(")", "\\)")
                        .filter { it.code in 32..126 }
                    if (lineIdx == 0) {
                        appendLine("($safe) Tj")
                    } else {
                        appendLine("T* ($safe) Tj")
                    }
                }
                appendLine("ET")
            }
            pageEntries.add(
                pageId to "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /Font << /F1 3 0 R >> >> /Contents $contentId 0 R >>"
            )
            pageEntries.add(
                contentId to "<< /Length ${stream.toByteArray(Charsets.US_ASCII).size} >>\nstream\n$stream\nendstream"
            )
        }

        objects.add("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
        objects.add("2 0 obj\n<< /Type /Pages /Kids [${pageObjIds.joinToString(" ") { "$it 0 R" }}] /Count ${pageObjIds.size} >>\nendobj\n")
        objects.add("3 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n")
        for ((objId, body) in pageEntries) {
            objects.add("$objId 0 obj\n$body\nendobj\n")
        }

        val pdfBytes = buildString {
            append("%PDF-1.4\n")
            val offsets = mutableListOf(0)
            for (obj in objects) {
                offsets.add(length)
                append(obj)
            }
            val xrefStart = length
            append("xref\n")
            append("0 ${objects.size + 1}\n")
            append("0000000000 65535 f \n")
            for (i in 1..objects.size) {
                append(String.format(java.util.Locale.US, "%010d 00000 n \n", offsets[i]))
            }
            append("trailer\n")
            append("<< /Size ${objects.size + 1} /Root 1 0 R >>\n")
            append("startxref\n")
            append("$xrefStart\n")
            append("%%EOF\n")
        }

        outFile.writeBytes(pdfBytes.toByteArray(Charsets.US_ASCII))
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return emptyList()
        val words = text.trim().split(Regex("\\s+"))
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth) {
                current.clear()
                current.append(candidate)
            } else {
                if (current.isNotEmpty()) {
                    lines.add(current.toString())
                    current.clear()
                }
                current.append(word)
            }
        }
        if (current.isNotEmpty()) {
            lines.add(current.toString())
        }
        return lines
    }

    private fun csvEscape(value: String): String {
        val clean = value.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ')
        return if (clean.contains(',') || clean.contains('"')) {
            "\"${clean.replace("\"", "\"\"")}\""
        } else {
            clean
        }
    }

    private fun statusLabel(status: String): String = when (status) {
        DetectionStatus.CONFIRMED_INVASIVE -> "Confirmed Invasive"
        DetectionStatus.ERADICATED -> "Eradicated"
        DetectionStatus.FALSE_POSITIVE -> "Not Invasive"
        else -> "Needs Field Review"
    }

    private fun coordSourceLabel(source: String): String = when (source) {
        CoordSource.CORNER_OCR -> "Corner OCR"
        CoordSource.ROUTE_INTERPOLATED -> "GPS Telemetry"
        else -> "Manual Pin"
    }
}
