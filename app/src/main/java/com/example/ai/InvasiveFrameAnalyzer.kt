package com.example.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import com.example.data.model.CoordSource
import com.example.data.model.FieldRoute
import com.example.data.model.InvasiveDetection
import com.example.util.GeoUtils
import com.example.util.TimeUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs

data class RecordedTelemetrySample(
    val elapsedMs: Long,
    val latitude: Double,
    val longitude: Double
)

data class ExtractedFrame(
    val frameIndex: Int,
    val timestampMs: Long,
    val capturedAtEpochMs: Long,
    val localThumbnailPath: String
)

data class FrameAnalysisResult(
    val frameIndex: Int,
    val timestampMs: Long,
    val capturedAtEpochMs: Long,
    val localThumbnailPath: String,
    val hasInvasivePlant: Boolean,
    val speciesName: String,
    val confidencePercent: Int,
    val severity: String,
    val cornerCoordsFound: Boolean,
    val rawCornerCoordsText: String,
    val latitude: Double?,
    val longitude: Double?,
    val visualNotes: String,
    val eradicationAdvice: String
) {
    fun toDetection(
        route: FieldRoute?,
        totalDurationMs: Long,
        scanSessionId: String,
        fallbackLat: Double,
        fallbackLng: Double,
        recordedTelemetry: List<RecordedTelemetrySample> = emptyList()
    ): InvasiveDetection {
        val validCorner = cornerCoordsFound &&
            latitude != null && longitude != null &&
            latitude in -90.0..90.0 && longitude in -180.0..180.0 &&
            !(latitude == 0.0 && longitude == 0.0)

        val liveSample = if (!validCorner && recordedTelemetry.isNotEmpty()) {
            recordedTelemetry.minByOrNull { abs(it.elapsedMs - timestampMs) }
        } else {
            null
        }

        val resolvedPoint = if (validCorner || liveSample != null) {
            null
        } else if (route != null && route.waypoints.isNotEmpty()) {
            val fraction = if (totalDurationMs > 0L) {
                timestampMs.toDouble() / totalDurationMs.toDouble()
            } else {
                0.5
            }
            GeoUtils.interpolateAlongRoute(route.waypoints, fraction)
        } else {
            null
        }

        val finalLat = when {
            validCorner -> latitude!!
            liveSample != null -> liveSample.latitude
            resolvedPoint != null -> resolvedPoint.lat
            else -> fallbackLat
        }
        val finalLng = when {
            validCorner -> longitude!!
            liveSample != null -> liveSample.longitude
            resolvedPoint != null -> resolvedPoint.lng
            else -> fallbackLng
        }
        val source = when {
            validCorner -> CoordSource.CORNER_OCR
            liveSample != null || resolvedPoint != null -> CoordSource.ROUTE_INTERPOLATED
            else -> CoordSource.MANUAL_PIN
        }
        val stampNote = when {
            rawCornerCoordsText.isNotBlank() -> rawCornerCoordsText
            liveSample != null -> "In-App GPS (${TimeUtils.formatCstClock(capturedAtEpochMs)})"
            else -> "Pl@ntNet (${TimeUtils.formatCstClock(capturedAtEpochMs)})"
        }

        return InvasiveDetection(
            routeId = route?.id.orEmpty(),
            routeName = route?.name.orEmpty(),
            scanSessionId = scanSessionId,
            frameIndex = frameIndex.toLong(),
            frameTimestampMs = timestampMs,
            speciesName = speciesName.ifBlank { "Invasive Weed" },
            confidencePercent = confidencePercent.toLong(),
            severity = severity,
            latitude = finalLat,
            longitude = finalLng,
            coordSource = source,
            rawCornerCoordsText = stampNote.take(120),
            visualNotes = visualNotes,
            eradicationAdvice = eradicationAdvice,
            localThumbnailPath = localThumbnailPath
        )
    }

    fun withResolvedCoordinates(
        route: FieldRoute?,
        totalDurationMs: Long,
        fallbackLat: Double?,
        fallbackLng: Double?,
        recordedTelemetry: List<RecordedTelemetrySample> = emptyList()
    ): FrameAnalysisResult {
        val hasValidOwnCoords = latitude != null &&
            longitude != null &&
            latitude in -90.0..90.0 &&
            longitude in -180.0..180.0 &&
            !(latitude == 0.0 && longitude == 0.0)
        if (hasValidOwnCoords) return this

        val telemetryPoint = resolveTelemetryAtTimestamp(recordedTelemetry, timestampMs)
        if (telemetryPoint != null) {
            return copy(
                latitude = telemetryPoint.first,
                longitude = telemetryPoint.second
            )
        }

        if (route != null && route.waypoints.isNotEmpty()) {
            val fraction = if (totalDurationMs > 0L) {
                timestampMs.toDouble() / totalDurationMs.toDouble()
            } else {
                0.5
            }
            val interpolated = GeoUtils.interpolateAlongRoute(route.waypoints, fraction)
            if (interpolated != null) {
                return copy(
                    latitude = interpolated.lat,
                    longitude = interpolated.lng
                )
            }
        }

        if (fallbackLat != null && fallbackLng != null) {
            return copy(
                latitude = fallbackLat,
                longitude = fallbackLng
            )
        }
        return this
    }

    private companion object {
        fun resolveTelemetryAtTimestamp(
            samples: List<RecordedTelemetrySample>,
            timestampMs: Long
        ): Pair<Double, Double>? {
            if (samples.isEmpty()) return null
            if (samples.size == 1) return samples.first().latitude to samples.first().longitude

            val sorted = samples.sortedBy { it.elapsedMs }
            if (timestampMs <= sorted.first().elapsedMs) {
                return sorted.first().latitude to sorted.first().longitude
            }
            if (timestampMs >= sorted.last().elapsedMs) {
                return sorted.last().latitude to sorted.last().longitude
            }

            for (i in 0 until sorted.lastIndex) {
                val a = sorted[i]
                val b = sorted[i + 1]
                if (timestampMs in a.elapsedMs..b.elapsedMs) {
                    val span = (b.elapsedMs - a.elapsedMs).coerceAtLeast(1L)
                    val fraction = (timestampMs - a.elapsedMs).toDouble() / span.toDouble()
                    val lat = a.latitude + (b.latitude - a.latitude) * fraction
                    val lng = a.longitude + (b.longitude - a.longitude) * fraction
                    return lat to lng
                }
            }
            val nearest = sorted.minByOrNull { abs(it.elapsedMs - timestampMs) } ?: return null
            return nearest.latitude to nearest.longitude
        }
    }
}

class InvasiveFrameAnalyzer(
    private val plantNetClient: PlantNetApiClient = PlantNetApiClient()
) {

    suspend fun extractFramesFromVideo(
        context: Context,
        videoUri: Uri,
        maxFrames: Int = 8,
        captureStartEpochMs: Long = System.currentTimeMillis()
    ): Pair<Long, List<ExtractedFrame>> = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, videoUri)
            val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val durationMs = durationStr?.toLongOrNull()?.coerceAtLeast(1000L) ?: 10_000L

            val count = maxFrames.coerceIn(1, MAX_EXTRACTED_FRAMES)
            val stepMs = if (count > 1) durationMs / count else durationMs / 2
            val thumbDir = File(context.filesDir, "thumbnails").apply { mkdirs() }
            val sessionTag = UUID.randomUUID().toString().take(8)
            val frames = mutableListOf<ExtractedFrame>()

            for (i in 0 until count) {
                val centerMs = ((i * stepMs) + (stepMs / 2)).coerceIn(0L, (durationMs - 50L).coerceAtLeast(0L))
                val (bestTsMs, bestBitmap) = extractSharpestFrameNear(
                    retriever = retriever,
                    centerMs = centerMs,
                    durationMs = durationMs
                ) ?: continue

                val scaled = scaleDownBitmap(bestBitmap, TARGET_IMAGE_MAX_DIM)
                if (scaled !== bestBitmap) bestBitmap.recycle()
                val thumbFile = File(thumbDir, "frame_${sessionTag}_$i.jpg")
                FileOutputStream(thumbFile).use { out ->
                    scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
                }
                scaled.recycle()
                frames.add(
                    ExtractedFrame(
                        frameIndex = i,
                        timestampMs = bestTsMs,
                        capturedAtEpochMs = captureStartEpochMs + bestTsMs,
                        localThumbnailPath = thumbFile.absolutePath
                    )
                )
            }
            durationMs to frames
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Probes up to 3 nearby timestamps around [centerMs] and keeps the frame with the highest
     * Laplacian sharpness score to minimize motion blur on moving rover/handheld footage.
     */
    private fun extractSharpestFrameNear(
        retriever: MediaMetadataRetriever,
        centerMs: Long,
        durationMs: Long
    ): Pair<Long, Bitmap>? {
        val maxTs = (durationMs - 50L).coerceAtLeast(0L)
        val probeTimestamps = if (durationMs >= 1500L) {
            listOf(
                (centerMs - BLUR_PROBE_OFFSET_MS).coerceIn(0L, maxTs),
                centerMs.coerceIn(0L, maxTs),
                (centerMs + BLUR_PROBE_OFFSET_MS).coerceIn(0L, maxTs)
            ).distinct()
        } else {
            listOf(centerMs.coerceIn(0L, maxTs))
        }

        var bestTs = centerMs
        var bestBitmap: Bitmap? = null
        var bestScore = -1.0

        for (tsMs in probeTimestamps) {
            val candidate = decodeFrameAt(retriever, tsMs) ?: continue
            val score = if (probeTimestamps.size > 1) computeSharpnessScore(candidate) else 1.0
            if (bestBitmap == null || score > bestScore) {
                bestBitmap?.recycle()
                bestBitmap = candidate
                bestTs = tsMs
                bestScore = score
            } else {
                candidate.recycle()
            }
        }

        return bestBitmap?.let { bestTs to it }
    }

    private fun decodeFrameAt(retriever: MediaMetadataRetriever, timestampMs: Long): Bitmap? {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
            retriever.getScaledFrameAtTime(
                timestampMs * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST,
                TARGET_IMAGE_MAX_DIM,
                TARGET_IMAGE_MAX_DIM
            ) ?: retriever.getScaledFrameAtTime(
                timestampMs * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                TARGET_IMAGE_MAX_DIM,
                TARGET_IMAGE_MAX_DIM
            ) ?: retriever.getFrameAtTime(
                timestampMs * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            )
        } else {
            retriever.getFrameAtTime(
                timestampMs * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            )
        } ?: retriever.getFrameAtTime(timestampMs * 1000L)
    }

    suspend fun loadFrameFromImageUri(
        context: Context,
        imageUri: Uri,
        index: Int,
        captureStartEpochMs: Long = System.currentTimeMillis()
    ): ExtractedFrame? = withContext(Dispatchers.IO) {
        val thumbDir = File(context.filesDir, "thumbnails").apply { mkdirs() }
        val sessionTag = UUID.randomUUID().toString().take(8)
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(imageUri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val sampleSize = calculateInSampleSize(
            boundsOpts.outWidth,
            boundsOpts.outHeight,
            TARGET_IMAGE_MAX_DIM,
            TARGET_IMAGE_MAX_DIM
        )
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        context.contentResolver.openInputStream(imageUri)?.use { stream ->
            val raw = BitmapFactory.decodeStream(stream, null, decodeOpts) ?: return@use null
            val scaled = scaleDownBitmap(raw, TARGET_IMAGE_MAX_DIM)
            if (scaled !== raw) raw.recycle()
            val thumbFile = File(thumbDir, "img_${sessionTag}_$index.jpg")
            FileOutputStream(thumbFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
            scaled.recycle()
            ExtractedFrame(
                frameIndex = index,
                timestampMs = index * 1000L,
                capturedAtEpochMs = captureStartEpochMs + index * 1000L,
                localThumbnailPath = thumbFile.absolutePath
            )
        }
    }

    suspend fun analyzeFrame(frame: ExtractedFrame): FrameAnalysisResult {
        val imageFile = File(frame.localThumbnailPath)
        return try {
            val response = withTimeout(60_000L) {
                plantNetClient.identifyImage(imageFile)
            }
            PlantNetApiClient.toFrameAnalysisResult(frame, response)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Frame ${frame.frameIndex} Pl@ntNet analysis failed", e)
            throw e
        }
    }

    private fun scaleDownBitmap(bitmap: Bitmap, maxDim: Int): Bitmap {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= maxDim && height <= maxDim) return bitmap
        val ratio = width.toFloat() / height.toFloat()
        val targetW: Int
        val targetH: Int
        if (width >= height) {
            targetW = maxDim
            targetH = (maxDim / ratio).toInt().coerceAtLeast(1)
        } else {
            targetH = maxDim
            targetW = (maxDim * ratio).toInt().coerceAtLeast(1)
        }
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private fun calculateInSampleSize(
        width: Int,
        height: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    companion object {
        private const val TAG = "InvasiveFrameAnalyzer"
        /** Pl@ntNet recommends >= 800px (and downsizes at 1280px) with ~90% JPEG quality for best accuracy. */
        const val TARGET_IMAGE_MAX_DIM = 1280
        const val JPEG_QUALITY = 92
        const val MAX_EXTRACTED_FRAMES = 30
        private const val BLUR_PROBE_OFFSET_MS = 200L

        /**
         * Fast Laplacian variance sharpness estimator over a small downsampled grayscale grid.
         * Higher values indicate crisper leaf/stem edges and less motion blur.
         */
        fun computeSharpnessScore(bitmap: Bitmap): Double {
            val sampleW = bitmap.width.coerceAtMost(96)
            val sampleH = bitmap.height.coerceAtMost(96)
            if (sampleW < 3 || sampleH < 3) return 0.0
            val small = if (bitmap.width != sampleW || bitmap.height != sampleH) {
                Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, false)
            } else {
                bitmap
            }
            val pixels = IntArray(sampleW * sampleH)
            small.getPixels(pixels, 0, sampleW, 0, 0, sampleW, sampleH)
            if (small !== bitmap) small.recycle()

            val luma = DoubleArray(pixels.size) { i ->
                val p = pixels[i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                0.299 * r + 0.587 * g + 0.114 * b
            }

            var sum = 0.0
            var sumSq = 0.0
            var count = 0
            for (y in 1 until sampleH - 1) {
                val row = y * sampleW
                for (x in 1 until sampleW - 1) {
                    val idx = row + x
                    val lap = (4.0 * luma[idx]) -
                        luma[idx - 1] -
                        luma[idx + 1] -
                        luma[idx - sampleW] -
                        luma[idx + sampleW]
                    sum += lap
                    sumSq += lap * lap
                    count++
                }
            }
            if (count == 0) return 0.0
            val mean = sum / count
            return (sumSq / count) - (mean * mean)
        }
    }
}
