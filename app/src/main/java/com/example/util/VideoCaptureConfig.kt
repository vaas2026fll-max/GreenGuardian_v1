package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.camera.video.FallbackStrategy
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import com.example.ai.FrameAnalysisResult
import com.example.ai.RecordedTelemetrySample
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class VideoQualityPreset(
    val shortLabel: String,
    val badgeLabel: String
) {
    FHD_1080P(shortLabel = "1080p", badgeLabel = "1080p FHD"),
    HD_720P(shortLabel = "720p", badgeLabel = "720p HD");

    fun toQualitySelector(): QualitySelector = when (this) {
        FHD_1080P -> QualitySelector.fromOrderedList(
            listOf(Quality.FHD, Quality.HD, Quality.SD),
            FallbackStrategy.higherQualityOrLowerThan(Quality.FHD)
        )
        HD_720P -> QualitySelector.fromOrderedList(
            listOf(Quality.HD, Quality.FHD, Quality.SD),
            FallbackStrategy.higherQualityOrLowerThan(Quality.HD)
        )
    }
}

data class VideoScanRecord(
    val scannedAtEpochMs: Long,
    val invasiveCount: Int,
    val frames: List<FrameAnalysisResult>
)

data class SavedFieldVideo(
    val file: File,
    val uri: Uri,
    val createdAtEpochMs: Long,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val qualityLabel: String,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val thumbnailFile: File? = null,
    val scanRecord: VideoScanRecord? = null,
    val telemetrySamples: List<RecordedTelemetrySample> = emptyList()
) {
    val isScanned: Boolean
        get() = scanRecord != null
}

object VideoCaptureConfig {
    /** Max clip duration: 3 minutes (180 seconds). */
    const val MAX_CLIP_DURATION_SECONDS: Int = 180
    const val MAX_CLIP_DURATION_MS: Long = MAX_CLIP_DURATION_SECONDS * 1000L
    const val VIDEO_FILE_PREFIX: String = "field_video_"
    const val VIDEO_FILE_EXTENSION: String = ".mp4"
    private const val META_SUFFIX: String = ".meta.json"
    private const val THUMB_SUFFIX: String = ".thumb.jpg"
    private const val SCAN_SUFFIX: String = ".scan.json"
    private const val MAX_RETAINED_VIDEOS = 20

    fun clampElapsedMs(elapsedMs: Long, maxMs: Long = MAX_CLIP_DURATION_MS): Long {
        return elapsedMs.coerceIn(0L, maxMs)
    }

    fun computeClipProgress(elapsedMs: Long, maxMs: Long = MAX_CLIP_DURATION_MS): Float {
        if (maxMs <= 0L) return 0f
        return (clampElapsedMs(elapsedMs, maxMs).toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
    }

    fun remainingSeconds(elapsedMs: Long, maxMs: Long = MAX_CLIP_DURATION_MS): Int {
        val remainingMs = (maxMs - clampElapsedMs(elapsedMs, maxMs)).coerceAtLeast(0L)
        return ((remainingMs + 999L) / 1000L).toInt()
    }

    fun shouldAutoStopClip(elapsedMs: Long, maxMs: Long = MAX_CLIP_DURATION_MS): Boolean {
        return elapsedMs >= maxMs
    }

    fun formatTimer(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val mins = safe / 60
        val secs = safe % 60
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    fun formatClipCounter(elapsedSeconds: Int, maxSeconds: Int = MAX_CLIP_DURATION_SECONDS): String {
        val clamped = elapsedSeconds.coerceIn(0, maxSeconds)
        return "${formatTimer(clamped)} / ${formatTimer(maxSeconds)}"
    }

    fun formatFileSize(bytes: Long): String {
        val mb = bytes.coerceAtLeast(0L) / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            val kb = (bytes.coerceAtLeast(0L) / 1024.0).coerceAtLeast(1.0)
            String.format(Locale.US, "%.0f KB", kb)
        }
    }

    /** Formats coordinates in the requested `longitude:latitude` order. */
    fun formatVideoLocation(longitude: Double?, latitude: Double?): String {
        if (longitude == null || latitude == null) return "GPS unavailable"
        return String.format(Locale.US, "%.5f:%.5f", longitude, latitude)
    }

    /** Formats recording date/time in `dd/MM/yyyy-time:HH:mm` format. */
    fun formatVideoTimestamp(
        epochMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val formatter = SimpleDateFormat("dd/MM/yyyy-'time:'HH:mm", Locale.US)
        formatter.timeZone = timeZone
        return formatter.format(Date(epochMs))
    }

    fun recordingsDir(context: Context): File =
        File(context.filesDir, "recordings").apply { mkdirs() }

    fun createNewVideoFile(context: Context, quality: VideoQualityPreset): File {
        val dir = recordingsDir(context)
        val stamp = System.currentTimeMillis()
        val tag = if (quality == VideoQualityPreset.FHD_1080P) "1080p" else "720p"
        return File(dir, "${VIDEO_FILE_PREFIX}${tag}_${stamp}${VIDEO_FILE_EXTENSION}")
    }

    fun createDeviceVideoFileAndUri(context: Context): Pair<File, Uri> {
        val file = createNewVideoFile(context, VideoQualityPreset.FHD_1080P)
        val uri = PlantReportExporter.getFileProviderUri(context, file)
        return file to uri
    }

    fun resolveVideoFileFromUri(context: Context, videoUri: Uri): File? {
        if (videoUri.scheme == "file") {
            val path = videoUri.path ?: return null
            return File(path).takeIf { it.exists() }
        }
        val lastSegment = videoUri.lastPathSegment ?: return null
        val candidate = File(recordingsDir(context), lastSegment)
        return candidate.takeIf { it.exists() }
    }

    fun metadataFileFor(videoFile: File): File =
        File(videoFile.parentFile, "${videoFile.name}$META_SUFFIX")

    fun thumbnailFileFor(videoFile: File): File =
        File(videoFile.parentFile, "${videoFile.name}$THUMB_SUFFIX")

    fun scanResultFileFor(videoFile: File): File =
        File(videoFile.parentFile, "${videoFile.name}$SCAN_SUFFIX")

    fun saveVideoMetadata(
        videoFile: File,
        recordedAtEpochMs: Long,
        latitude: Double?,
        longitude: Double?,
        qualityLabel: String,
        telemetrySamples: List<RecordedTelemetrySample> = emptyList()
    ) {
        runCatching {
            val json = JSONObject().apply {
                put("recordedAtEpochMs", recordedAtEpochMs)
                if (latitude != null) put("latitude", latitude)
                if (longitude != null) put("longitude", longitude)
                put("qualityLabel", qualityLabel)
                if (telemetrySamples.isNotEmpty()) {
                    val arr = JSONArray()
                    telemetrySamples.forEach { sample ->
                        arr.put(
                            JSONObject().apply {
                                put("elapsedMs", sample.elapsedMs)
                                put("latitude", sample.latitude)
                                put("longitude", sample.longitude)
                            }
                        )
                    }
                    put("telemetrySamples", arr)
                }
            }
            metadataFileFor(videoFile).writeText(json.toString())
        }
    }

    fun saveVideoScanRecord(videoFile: File, record: VideoScanRecord) {
        runCatching {
            val framesArr = JSONArray()
            record.frames.forEach { f ->
                framesArr.put(
                    JSONObject().apply {
                        put("frameIndex", f.frameIndex)
                        put("timestampMs", f.timestampMs)
                        put("capturedAtEpochMs", f.capturedAtEpochMs)
                        put("localThumbnailPath", f.localThumbnailPath)
                        put("hasInvasivePlant", f.hasInvasivePlant)
                        put("speciesName", f.speciesName)
                        put("confidencePercent", f.confidencePercent)
                        put("severity", f.severity)
                        put("cornerCoordsFound", f.cornerCoordsFound)
                        put("rawCornerCoordsText", f.rawCornerCoordsText)
                        if (f.latitude != null) put("latitude", f.latitude)
                        if (f.longitude != null) put("longitude", f.longitude)
                        put("visualNotes", f.visualNotes)
                        put("eradicationAdvice", f.eradicationAdvice)
                    }
                )
            }
            val root = JSONObject().apply {
                put("scannedAtEpochMs", record.scannedAtEpochMs)
                put("invasiveCount", record.invasiveCount)
                put("frames", framesArr)
            }
            scanResultFileFor(videoFile).writeText(root.toString())
        }
    }

    fun loadVideoScanRecord(videoFile: File): VideoScanRecord? {
        val scanFile = scanResultFileFor(videoFile)
        if (!scanFile.exists()) return null
        return runCatching {
            val root = JSONObject(scanFile.readText())
            val scannedAt = root.optLong("scannedAtEpochMs", scanFile.lastModified())
            val invasiveCount = root.optInt("invasiveCount", 0)
            val framesJson = root.optJSONArray("frames") ?: JSONArray()
            val frames = buildList {
                for (i in 0 until framesJson.length()) {
                    val obj = framesJson.optJSONObject(i) ?: continue
                    add(
                        FrameAnalysisResult(
                            frameIndex = obj.optInt("frameIndex", i),
                            timestampMs = obj.optLong("timestampMs", 0L),
                            capturedAtEpochMs = obj.optLong("capturedAtEpochMs", scannedAt),
                            localThumbnailPath = obj.optString("localThumbnailPath", ""),
                            hasInvasivePlant = obj.optBoolean("hasInvasivePlant", false),
                            speciesName = obj.optString("speciesName", "None"),
                            confidencePercent = obj.optInt("confidencePercent", 0),
                            severity = obj.optString("severity", "Low"),
                            cornerCoordsFound = obj.optBoolean("cornerCoordsFound", false),
                            rawCornerCoordsText = obj.optString("rawCornerCoordsText", ""),
                            latitude = if (obj.has("latitude")) obj.optDouble("latitude") else null,
                            longitude = if (obj.has("longitude")) obj.optDouble("longitude") else null,
                            visualNotes = obj.optString("visualNotes", ""),
                            eradicationAdvice = obj.optString("eradicationAdvice", "")
                        )
                    )
                }
            }
            VideoScanRecord(
                scannedAtEpochMs = scannedAt,
                invasiveCount = invasiveCount,
                frames = frames
            )
        }.getOrNull()
    }

    fun deleteSavedVideo(videoFile: File) {
        val existingScan = loadVideoScanRecord(videoFile)
        existingScan?.frames?.forEach { frame ->
            if (frame.localThumbnailPath.isNotBlank()) {
                runCatching { File(frame.localThumbnailPath).delete() }
            }
        }
        runCatching { videoFile.delete() }
        runCatching { metadataFileFor(videoFile).delete() }
        runCatching { thumbnailFileFor(videoFile).delete() }
        runCatching { scanResultFileFor(videoFile).delete() }
    }

    fun listSavedFieldVideos(context: Context): List<SavedFieldVideo> {
        val dir = recordingsDir(context)
        val files = dir.listFiles { f ->
            f.isFile &&
                f.name.startsWith(VIDEO_FILE_PREFIX) &&
                f.name.endsWith(VIDEO_FILE_EXTENSION) &&
                f.length() > 0L
        }?.sortedByDescending { it.lastModified() }.orEmpty()

        // Trim older clips so on-device storage stays tidy
        files.drop(MAX_RETAINED_VIDEOS).forEach { deleteSavedVideo(it) }

        return files.take(MAX_RETAINED_VIDEOS).map { file ->
            val durationMs = readVideoDurationMs(file)
            val meta = readVideoMetadata(file)
            val scanRecord = loadVideoScanRecord(file)
            val defaultQuality = when {
                file.name.contains("1080p") -> "1080p FHD"
                file.name.contains("720p") -> "720p HD"
                else -> "HD"
            }
            val thumb = ensureVideoThumbnail(file)
            SavedFieldVideo(
                file = file,
                uri = Uri.fromFile(file),
                createdAtEpochMs = meta?.recordedAtEpochMs ?: file.lastModified(),
                durationMs = durationMs,
                fileSizeBytes = file.length(),
                qualityLabel = meta?.qualityLabel?.ifBlank { defaultQuality } ?: defaultQuality,
                latitude = meta?.latitude,
                longitude = meta?.longitude,
                thumbnailFile = thumb,
                scanRecord = scanRecord,
                telemetrySamples = meta?.telemetrySamples.orEmpty()
            )
        }
    }

    private data class StoredVideoMeta(
        val recordedAtEpochMs: Long?,
        val latitude: Double?,
        val longitude: Double?,
        val qualityLabel: String?,
        val telemetrySamples: List<RecordedTelemetrySample>
    )

    private fun readVideoMetadata(videoFile: File): StoredVideoMeta? {
        val metaFile = metadataFileFor(videoFile)
        if (!metaFile.exists()) return null
        return runCatching {
            val json = JSONObject(metaFile.readText())
            val telemetryArr = json.optJSONArray("telemetrySamples")
            val telemetry = buildList {
                if (telemetryArr != null) {
                    for (i in 0 until telemetryArr.length()) {
                        val obj = telemetryArr.optJSONObject(i) ?: continue
                        if (obj.has("latitude") && obj.has("longitude")) {
                            add(
                                RecordedTelemetrySample(
                                    elapsedMs = obj.optLong("elapsedMs", 0L),
                                    latitude = obj.getDouble("latitude"),
                                    longitude = obj.getDouble("longitude")
                                )
                            )
                        }
                    }
                }
            }
            StoredVideoMeta(
                recordedAtEpochMs = if (json.has("recordedAtEpochMs")) json.getLong("recordedAtEpochMs") else null,
                latitude = if (json.has("latitude")) json.getDouble("latitude") else null,
                longitude = if (json.has("longitude")) json.getDouble("longitude") else null,
                qualityLabel = json.optString("qualityLabel").takeIf { it.isNotBlank() },
                telemetrySamples = telemetry
            )
        }.getOrNull()
    }

    private fun ensureVideoThumbnail(videoFile: File): File? {
        val thumbFile = thumbnailFileFor(videoFile)
        if (thumbFile.exists() && thumbFile.length() > 0L) return thumbFile
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(videoFile.absolutePath)
            val raw = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: return null
            val maxW = 640
            val bitmap = if (raw.width > maxW && raw.width > 0) {
                val scaledH = (raw.height * maxW) / raw.width
                Bitmap.createScaledBitmap(raw, maxW, scaledH.coerceAtLeast(1), true).also {
                    if (it != raw) raw.recycle()
                }
            } else {
                raw
            }
            FileOutputStream(thumbFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 80, out)
            }
            bitmap.recycle()
            if (thumbFile.exists() && thumbFile.length() > 0L) thumbFile else null
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun readVideoDurationMs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.coerceAtLeast(0L) ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }
}
