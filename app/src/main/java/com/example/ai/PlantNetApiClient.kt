package com.example.ai

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class PlantNetMatch(
    val scientificName: String,
    val commonNames: List<String>,
    val familyName: String,
    val score: Double,
    val gbifId: String? = null
) {
    val confidencePercent: Int
        get() = (score * 100.0).roundToInt().coerceIn(0, 100)

    val displayName: String
        get() = commonNames.firstOrNull()?.takeIf { it.isNotBlank() } ?: scientificName
}

data class PlantNetIdentifyResponse(
    val bestMatch: String,
    val topMatch: PlantNetMatch?,
    val remainingRequests: Int?
)

class PlantNetApiClient(
    private val apiKeyProvider: () -> String = { BuildConfig.PLANTNET_API_KEY },
    private val project: String = DEFAULT_PROJECT
) {
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun identifyImage(imageFile: File): PlantNetIdentifyResponse? = withContext(Dispatchers.IO) {
        val apiKey = sanitizeApiKey(apiKeyProvider())
        if (apiKey.isEmpty() || apiKey == DEFAULT_PLACEHOLDER_KEY) {
            throw IllegalStateException(
                "Pl@ntNet API key is not configured. Add PLANTNET_API_KEY in AI Studio's Secrets panel (or GitHub Actions Secrets) and rebuild."
            )
        }
        if (!imageFile.exists() || imageFile.length() == 0L) {
            throw IllegalStateException("Could not read extracted frame image from disk.")
        }

        val url = "$BASE_URL/$project".toHttpUrl().newBuilder()
            .addQueryParameter("api-key", apiKey)
            .addQueryParameter("include-related-images", "false")
            .addQueryParameter("no-reject", "false")
            .addQueryParameter("lang", "en")
            .build()

        val multipartBody = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "images",
                imageFile.name,
                imageFile.asRequestBody("image/jpeg".toMediaType())
            )
            .addFormDataPart("organs", "auto")
            .build()

        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "GreenGuardian-Android/1.0")
            .post(multipartBody)
            .build()

        httpClient.newCall(request).execute().use { response ->
            val bodyText = response.body?.string().orEmpty()
            when (response.code) {
                200 -> parsePlantNetResponse(bodyText)
                // Pl@ntNet returns 404 when no recognizable plant appears in the frame
                404 -> null
                401, 403 -> {
                    val detail = extractErrorMessage(bodyText)
                    throw IOException(
                        "Pl@ntNet rejected the API key (HTTP ${response.code}: $detail). " +
                            "Check PLANTNET_API_KEY and ensure no IP/domain restriction blocks mobile requests on https://my.plantnet.org/."
                    )
                }
                429 -> throw IOException(
                    "Pl@ntNet daily identification quota reached (HTTP 429). Try again tomorrow or upgrade your Pl@ntNet plan."
                )
                else -> throw IOException(
                    "Pl@ntNet request failed (HTTP ${response.code}): ${extractErrorMessage(bodyText)}"
                )
            }
        }
    }

    companion object {
        const val BASE_URL = "https://my-api.plantnet.org/v2/identify"
        const val DEFAULT_PROJECT = "all"
        const val DEFAULT_PLACEHOLDER_KEY = "PLANTNET_API_KEY_DEFAULT_VALUE"
        const val MIN_INVASIVE_CONFIDENCE_PERCENT = 15

        fun sanitizeApiKey(raw: String): String =
            raw.trim().trim('"', '\'').trim()

        fun isKeyConfigured(): Boolean {
            val cleaned = sanitizeApiKey(BuildConfig.PLANTNET_API_KEY)
            return cleaned.isNotEmpty() && cleaned != DEFAULT_PLACEHOLDER_KEY
        }

        fun parsePlantNetResponse(jsonText: String): PlantNetIdentifyResponse {
            val root = JSONObject(jsonText)
            val bestMatch = root.optString("bestMatch", "").trim()
            val remaining = if (root.has("remainingIdentificationRequests") && !root.isNull("remainingIdentificationRequests")) {
                root.optInt("remainingIdentificationRequests")
            } else {
                null
            }

            val resultsArray = root.optJSONArray("results")
            val topMatch = if (resultsArray != null && resultsArray.length() > 0) {
                val first = resultsArray.getJSONObject(0)
                val score = first.optDouble("score", 0.0)
                val speciesObj = first.optJSONObject("species")
                val sciWithoutAuthor = speciesObj?.optString("scientificNameWithoutAuthor", "").orEmpty().trim()
                val sciFull = speciesObj?.optString("scientificName", "").orEmpty().trim()
                val scientificName = sciWithoutAuthor.ifBlank { sciFull.ifBlank { bestMatch } }
                val familyName = speciesObj?.optJSONObject("family")?.optString("scientificName", "").orEmpty().trim()

                val commonNames = mutableListOf<String>()
                val commonArray = speciesObj?.optJSONArray("commonNames")
                if (commonArray != null) {
                    for (i in 0 until commonArray.length()) {
                        val name = commonArray.optString(i, "").trim()
                        if (name.isNotBlank()) commonNames.add(name)
                    }
                }
                val gbifId = first.optJSONObject("gbif")?.optString("id", "")?.takeIf { it.isNotBlank() }

                PlantNetMatch(
                    scientificName = scientificName,
                    commonNames = commonNames,
                    familyName = familyName,
                    score = score.coerceIn(0.0, 1.0),
                    gbifId = gbifId
                )
            } else {
                null
            }

            return PlantNetIdentifyResponse(
                bestMatch = bestMatch,
                topMatch = topMatch,
                remainingRequests = remaining
            )
        }

        fun toFrameAnalysisResult(
            frame: ExtractedFrame,
            response: PlantNetIdentifyResponse?
        ): FrameAnalysisResult {
            val top = response?.topMatch
            if (top == null || top.scientificName.isBlank()) {
                return FrameAnalysisResult(
                    frameIndex = frame.frameIndex,
                    timestampMs = frame.timestampMs,
                    capturedAtEpochMs = frame.capturedAtEpochMs,
                    localThumbnailPath = frame.localThumbnailPath,
                    hasInvasivePlant = false,
                    speciesName = "None",
                    confidencePercent = 0,
                    severity = "Low",
                    cornerCoordsFound = false,
                    rawCornerCoordsText = "",
                    latitude = null,
                    longitude = null,
                    visualNotes = "Pl@ntNet: No plant species detected in this frame.",
                    eradicationAdvice = ""
                )
            }

            val invasiveMatch = InvasiveSpeciesCatalog.match(top.scientificName, top.commonNames)
            val confidence = top.confidencePercent
            val familySuffix = if (top.familyName.isNotBlank()) " • Family: ${top.familyName}" else ""
            val quotaSuffix = response.remainingRequests?.let { " • Quota left: $it" }.orEmpty()

            return if (invasiveMatch != null && confidence >= MIN_INVASIVE_CONFIDENCE_PERCENT) {
                FrameAnalysisResult(
                    frameIndex = frame.frameIndex,
                    timestampMs = frame.timestampMs,
                    capturedAtEpochMs = frame.capturedAtEpochMs,
                    localThumbnailPath = frame.localThumbnailPath,
                    hasInvasivePlant = true,
                    speciesName = "${invasiveMatch.commonName} (${top.scientificName})",
                    confidencePercent = confidence,
                    severity = invasiveMatch.severity,
                    cornerCoordsFound = false,
                    rawCornerCoordsText = "",
                    latitude = null,
                    longitude = null,
                    visualNotes = "Pl@ntNet ID: ${top.scientificName}$familySuffix ($confidence% match)$quotaSuffix",
                    eradicationAdvice = invasiveMatch.removalAdvice
                )
            } else {
                val label = if (top.displayName.equals(top.scientificName, ignoreCase = true)) {
                    top.scientificName
                } else {
                    "${top.displayName} (${top.scientificName})"
                }
                FrameAnalysisResult(
                    frameIndex = frame.frameIndex,
                    timestampMs = frame.timestampMs,
                    capturedAtEpochMs = frame.capturedAtEpochMs,
                    localThumbnailPath = frame.localThumbnailPath,
                    hasInvasivePlant = false,
                    speciesName = label,
                    confidencePercent = confidence,
                    severity = "Low",
                    cornerCoordsFound = false,
                    rawCornerCoordsText = "",
                    latitude = null,
                    longitude = null,
                    visualNotes = "Pl@ntNet ID: $label ($confidence% match)$familySuffix — not on invasive watch list.$quotaSuffix",
                    eradicationAdvice = ""
                )
            }
        }

        private fun extractErrorMessage(bodyText: String): String {
            return runCatching {
                JSONObject(bodyText).optString("message", "").trim()
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: bodyText.take(140).ifBlank { "Unknown error" }
        }
    }
}
