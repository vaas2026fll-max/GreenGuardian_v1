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
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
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
            else -> "Captured ${TimeUtils.formatCstClock(capturedAtEpochMs)}"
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
}

class InvasiveFrameAnalyzer {

    private val frameSchema = Schema.obj(
        properties = mapOf(
            "hasInvasivePlant" to Schema.boolean(
                description = "True if an invasive or noxious weed/plant is visible in the frame."
            ),
            "speciesName" to Schema.string(
                description = "Common name of the invasive plant species (or 'None' if no invasive plant)."
            ),
            "confidencePercent" to Schema.integer(
                description = "Detection confidence percentage from 0 to 100."
            ),
            "severity" to Schema.enumeration(
                values = listOf("Low", "Medium", "High"),
                description = "Infestation severity in this frame."
            ),
            "cornerCoordsFound" to Schema.boolean(
                description = "True if numeric GPS latitude/longitude coordinates are visibly stamped in any corner of the frame."
            ),
            "rawCornerCoordsText" to Schema.string(
                description = "Exact text of the coordinate stamp read from the corner of the frame, or empty string."
            ),
            "latitude" to Schema.double(
                description = "Parsed decimal latitude from the corner overlay, or null if not found.",
                nullable = true
            ),
            "longitude" to Schema.double(
                description = "Parsed decimal longitude from the corner overlay, or null if not found.",
                nullable = true
            ),
            "visualNotes" to Schema.string(
                description = "Brief visual description of where the plant appears in the frame."
            ),
            "eradicationAdvice" to Schema.string(
                description = "Concise, safe physical or agricultural removal guidance for the farmer."
            )
        ),
        optionalProperties = listOf("latitude", "longitude", "rawCornerCoordsText")
    )

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash",
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = frameSchema
            }
        )
    }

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

            val count = maxFrames.coerceIn(1, 16)
            val stepMs = if (count > 1) durationMs / count else durationMs / 2
            val thumbDir = File(context.filesDir, "thumbnails").apply { mkdirs() }
            val sessionTag = UUID.randomUUID().toString().take(8)
            val frames = mutableListOf<ExtractedFrame>()

            for (i in 0 until count) {
                val timestampMs = ((i * stepMs) + (stepMs / 2)).coerceIn(0L, durationMs - 50L)
                val rawBitmap = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        timestampMs * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        768,
                        768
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

                if (rawBitmap != null) {
                    val scaled = scaleDownBitmap(rawBitmap, 768)
                    if (scaled !== rawBitmap) rawBitmap.recycle()
                    val thumbFile = File(thumbDir, "frame_${sessionTag}_$i.jpg")
                    FileOutputStream(thumbFile).use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    }
                    scaled.recycle()
                    frames.add(
                        ExtractedFrame(
                            frameIndex = i,
                            timestampMs = timestampMs,
                            capturedAtEpochMs = captureStartEpochMs + timestampMs,
                            localThumbnailPath = thumbFile.absolutePath
                        )
                    )
                }
            }
            durationMs to frames
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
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
        val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, 1024, 1024)
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        context.contentResolver.openInputStream(imageUri)?.use { stream ->
            val raw = BitmapFactory.decodeStream(stream, null, decodeOpts) ?: return@use null
            val scaled = scaleDownBitmap(raw, 768)
            if (scaled !== raw) raw.recycle()
            val thumbFile = File(thumbDir, "img_${sessionTag}_$index.jpg")
            FileOutputStream(thumbFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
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
        val promptText = """
            You are an agricultural robotics vision system analyzing a single video frame captured by an autonomous field rover.
            Perform two tasks carefully:
            1. Invasive Plant Detection: Inspect the ground and foliage for invasive or noxious agricultural weeds (e.g., Canada Thistle, Kudzu, Giant Hogweed, Purple Loosestrife, Japanese Knotweed, Himalayan Blackberry, Garlic Mustard, Ragweed, Johnsongrass, Palmer Amaranth, or clearly invasive weeds). Set hasInvasivePlant=true only if an invasive weed is reasonably visible.
            2. Corner GPS Telemetry OCR: Check all four corners (top-left, top-right, bottom-left, bottom-right) for any real-time stamped GPS coordinates (decimal degrees like "37.42205, -122.08402" or DMS/lat-lon labels). If present, set cornerCoordsFound=true, copy the exact text to rawCornerCoordsText, and convert to decimal latitude and longitude. If no coordinates appear in the corners, set cornerCoordsFound=false and latitude/longitude=null.
        """.trimIndent()

        val bitmap = withContext(Dispatchers.IO) {
            BitmapFactory.decodeFile(frame.localThumbnailPath)
        } ?: throw IllegalStateException("Could not read extracted frame image from disk.")

        return try {
            val response = withTimeout(60_000L) {
                model.generateContent(
                    content {
                        image(bitmap)
                        text(promptText)
                    }
                )
            }
            val jsonText = response.text ?: throw IllegalStateException("AI model returned an empty response.")
            val json = JSONObject(jsonText)
            val lat = if (json.isNull("latitude")) null else json.optDouble("latitude")
            val lng = if (json.isNull("longitude")) null else json.optDouble("longitude")

            FrameAnalysisResult(
                frameIndex = frame.frameIndex,
                timestampMs = frame.timestampMs,
                capturedAtEpochMs = frame.capturedAtEpochMs,
                localThumbnailPath = frame.localThumbnailPath,
                hasInvasivePlant = json.optBoolean("hasInvasivePlant", false),
                speciesName = json.optString("speciesName", "None"),
                confidencePercent = json.optInt("confidencePercent", 0).coerceIn(0, 100),
                severity = json.optString("severity", "Medium"),
                cornerCoordsFound = json.optBoolean("cornerCoordsFound", false),
                rawCornerCoordsText = json.optString("rawCornerCoordsText", ""),
                latitude = if (lat != null && !lat.isNaN()) lat else null,
                longitude = if (lng != null && !lng.isNaN()) lng else null,
                visualNotes = json.optString("visualNotes", ""),
                eradicationAdvice = json.optString("eradicationAdvice", "")
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Frame ${frame.frameIndex} AI analysis failed", e)
            throw e
        } finally {
            bitmap.recycle()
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

    private companion object {
        const val TAG = "InvasiveFrameAnalyzer"
    }
}
