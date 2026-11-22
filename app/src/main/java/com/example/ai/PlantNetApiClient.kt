package com.example.ai

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.Response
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
    val matches: List<PlantNetMatch> = listOfNotNull(topMatch),
    val remainingRequests: Int? = null
)

/**
 * OkHttp Interceptor that authenticates every Pl@ntNet API v2 request using the
 * API key from secrets (`BuildConfig.PLANTNET_API_KEY`), attaching both the
 * `Authorization: Bearer <key>` header and the `api-key` query parameter along
 * with `Accept: application/json` and `User-Agent` headers.
 */
class PlantNetAuthInterceptor(
    private val apiKeyProvider: () -> String = { BuildConfig.PLANTNET_API_KEY }
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        val apiKey = PlantNetApiClient.sanitizeApiKey(apiKeyProvider())
        if (apiKey.isEmpty() || apiKey == PlantNetApiClient.DEFAULT_PLACEHOLDER_KEY) {
            throw IOException(
                "Pl@ntNet API key is not configured. Add PLANTNET_API_KEY in AI Studio's Secrets panel (or GitHub Actions Secrets) and rebuild."
            )
        }

        val authenticatedUrl = original.url.newBuilder()
            .setQueryParameter("api-key", apiKey)
            .build()

        val authenticatedRequest = original.newBuilder()
            .url(authenticatedUrl)
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
            .header("User-Agent", USER_AGENT)
            .build()

        return chain.proceed(authenticatedRequest)
    }

    companion object {
        const val USER_AGENT = "GreenGuardian-Android/1.0"
    }
}

class PlantNetApiClient(
    private val apiKeyProvider: () -> String = { BuildConfig.PLANTNET_API_KEY },
    private val project: String = DEFAULT_PROJECT,
    httpClientOverride: OkHttpClient? = null
) {
    private val httpClient: OkHttpClient = httpClientOverride ?: OkHttpClient.Builder()
        .addInterceptor(PlantNetAuthInterceptor(apiKeyProvider))
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    suspend fun identifyImage(
        imageFile: File,
        organ: String = "auto"
    ): PlantNetIdentifyResponse? = identifyImages(listOf(imageFile to organ))

    /**
     * Submits 1 to 5 images of the same plant individual to Pl@ntNet API v2 (`/v2/identify/{project}`)
     * using the latest KT model (`type=kt`) and requesting top-5 taxonomic candidates for high accuracy.
     */
    suspend fun identifyImages(
        imagesWithOrgans: List<Pair<File, String>>
    ): PlantNetIdentifyResponse? = withContext(Dispatchers.IO) {
        val apiKey = sanitizeApiKey(apiKeyProvider())
        if (apiKey.isEmpty() || apiKey == DEFAULT_PLACEHOLDER_KEY) {
            throw IllegalStateException(
                "Pl@ntNet API key is not configured. Add PLANTNET_API_KEY in AI Studio's Secrets panel (or GitHub Actions Secrets) and rebuild."
            )
        }

        val validItems = imagesWithOrgans.take(MAX_IMAGES_PER_REQUEST).filter { (file, _) ->
            file.exists() && file.length() > 0L
        }
        if (validItems.isEmpty()) {
            throw IllegalStateException("Could not read extracted frame image from disk.")
        }

        val url = "$BASE_URL/$project".toHttpUrl().newBuilder()
            .addQueryParameter("include-related-images", "false")
            .addQueryParameter("no-reject", "false")
            .addQueryParameter("nb-results", TOP_RESULTS_LIMIT.toString())
            .addQueryParameter("type", MODEL_TYPE_KT)
            .addQueryParameter("lang", "en")
            .build()

        val multipartBuilder = MultipartBody.Builder().setType(MultipartBody.FORM)
        validItems.forEach { (file, organ) ->
            multipartBuilder.addFormDataPart(
                "images",
                file.name,
                file.asRequestBody("image/jpeg".toMediaType())
            )
            multipartBuilder.addFormDataPart("organs", organ.ifBlank { "auto" })
        }

        val request = Request.Builder()
            .url(url)
            .post(multipartBuilder.build())
            .build()

        var lastError: IOException? = null
        for (attempt in 0..MAX_TRANSIENT_RETRIES) {
            try {
                httpClient.newCall(request).execute().use { response ->
                    val bodyText = response.body?.string().orEmpty()
                    return@withContext when (response.code) {
                        200 -> parsePlantNetResponse(bodyText)
                        // Pl@ntNet returns 404 when no recognizable plant appears in the frame
                        404 -> null
                        401, 403 -> {
                            val detail = extractErrorMessage(bodyText)
                            throw IOException(
                                "Pl@ntNet rejected the API key (HTTP ${response.code}: $detail). " +
                                    "Verify PLANTNET_API_KEY and ensure no IP/domain restriction blocks mobile requests on https://my.plantnet.org/."
                            )
                        }
                        429 -> throw IOException(
                            "Pl@ntNet daily identification quota reached (HTTP 429). Try again tomorrow or upgrade your Pl@ntNet plan."
                        )
                        in 500..599 -> {
                            lastError = IOException(
                                "Pl@ntNet server busy (HTTP ${response.code}): ${extractErrorMessage(bodyText)}"
                            )
                            null
                        }
                        else -> throw IOException(
                            "Pl@ntNet request failed (HTTP ${response.code}): ${extractErrorMessage(bodyText)}"
                        )
                    }
                }
            } catch (e: IOException) {
                val isAuthOrQuota = e.message?.contains("HTTP 401") == true ||
                    e.message?.contains("HTTP 403") == true ||
                    e.message?.contains("HTTP 429") == true ||
                    e.message?.contains("HTTP 400") == true ||
                    e.message?.contains("not configured") == true
                if (isAuthOrQuota || attempt == MAX_TRANSIENT_RETRIES) {
                    throw e
                }
                lastError = e
            }
            if (attempt < MAX_TRANSIENT_RETRIES) {
                delay(650L * (attempt + 1))
            }
        }
        throw lastError ?: IOException("Pl@ntNet request failed after retries.")
    }

    companion object {
        const val BASE_URL = "https://my-api.plantnet.org/v2/identify"
        const val DEFAULT_PROJECT = "all"
        const val MODEL_TYPE_KT = "kt"
        const val TOP_RESULTS_LIMIT = 5
        const val MAX_IMAGES_PER_REQUEST = 5
        private const val MAX_TRANSIENT_RETRIES = 2
        const val DEFAULT_PLACEHOLDER_KEY = "PLANTNET_API_KEY_DEFAULT_VALUE"

        /**
         * High-precision confidence thresholds:
         * - Primary (#1) invasive match requires >= 25% confidence to prevent false positives on noisy frames.
         * - Runner-up (#2-#3) invasive consensus requires >= 20% individual score AND >= 30% combined invasive
         *   probability across top-5 candidates (helpful when closely related subspecies split probability).
         */
        const val MIN_PRIMARY_INVASIVE_CONFIDENCE_PERCENT = 25
        const val MIN_CONSENSUS_CANDIDATE_PERCENT = 20
        const val MIN_COMBINED_INVASIVE_CONFIDENCE_PERCENT = 30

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
            val matches = mutableListOf<PlantNetMatch>()
            if (resultsArray != null) {
                val limit = resultsArray.length().coerceAtMost(TOP_RESULTS_LIMIT)
                for (idx in 0 until limit) {
                    val item = resultsArray.optJSONObject(idx) ?: continue
                    val score = item.optDouble("score", 0.0)
                    val speciesObj = item.optJSONObject("species")
                    val sciWithoutAuthor = speciesObj?.optString("scientificNameWithoutAuthor", "").orEmpty().trim()
                    val sciFull = speciesObj?.optString("scientificName", "").orEmpty().trim()
                    val scientificName = sciWithoutAuthor.ifBlank { sciFull.ifBlank { if (idx == 0) bestMatch else "" } }
                    if (scientificName.isBlank()) continue
                    val familyName = speciesObj?.optJSONObject("family")?.optString("scientificName", "").orEmpty().trim()

                    val commonNames = mutableListOf<String>()
                    val commonArray = speciesObj?.optJSONArray("commonNames")
                    if (commonArray != null) {
                        for (i in 0 until commonArray.length()) {
                            val name = commonArray.optString(i, "").trim()
                            if (name.isNotBlank()) commonNames.add(name)
                        }
                    }
                    val gbifId = item.optJSONObject("gbif")?.optString("id", "")?.takeIf { it.isNotBlank() }

                    matches.add(
                        PlantNetMatch(
                            scientificName = scientificName,
                            commonNames = commonNames,
                            familyName = familyName,
                            score = score.coerceIn(0.0, 1.0),
                            gbifId = gbifId
                        )
                    )
                }
            }

            return PlantNetIdentifyResponse(
                bestMatch = bestMatch,
                topMatch = matches.firstOrNull(),
                matches = matches,
                remainingRequests = remaining
            )
        }

        fun toFrameAnalysisResult(
            frame: ExtractedFrame,
            response: PlantNetIdentifyResponse?
        ): FrameAnalysisResult {
            val candidates = response?.matches.orEmpty().ifEmpty { listOfNotNull(response?.topMatch) }
            val top = candidates.firstOrNull()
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

            val quotaSuffix = response?.remainingRequests?.let { " • Quota left: $it" }.orEmpty()
            val runnerUpSummary = candidates.drop(1).take(2).joinToString(", ") {
                "${it.displayName} (${it.confidencePercent}%)"
            }.let { if (it.isNotBlank()) " • Also considered: $it" else "" }

            // Evaluate invasive matches across top-5 taxonomic candidates
            val matchedInvasives = candidates.mapNotNull { candidate ->
                val info = InvasiveSpeciesCatalog.match(candidate.scientificName, candidate.commonNames)
                if (info != null) candidate to info else null
            }
            val combinedInvasivePercent = (matchedInvasives.sumOf { it.first.score } * 100.0)
                .roundToInt()
                .coerceIn(0, 100)

            val topInvasive = InvasiveSpeciesCatalog.match(top.scientificName, top.commonNames)
            val consensusInvasive = matchedInvasives.firstOrNull { (cand, _) ->
                cand.confidencePercent >= MIN_CONSENSUS_CANDIDATE_PERCENT &&
                    combinedInvasivePercent >= MIN_COMBINED_INVASIVE_CONFIDENCE_PERCENT
            }

            val selectedInvasive: Pair<PlantNetMatch, InvasiveSpeciesInfo>? = when {
                topInvasive != null && top.confidencePercent >= MIN_PRIMARY_INVASIVE_CONFIDENCE_PERCENT ->
                    top to topInvasive
                consensusInvasive != null ->
                    consensusInvasive
                else -> null
            }

            if (selectedInvasive != null) {
                val (match, invasiveInfo) = selectedInvasive
                val confidence = maxOf(match.confidencePercent, combinedInvasivePercent)
                val familySuffix = if (match.familyName.isNotBlank()) " • Family: ${match.familyName}" else ""
                return FrameAnalysisResult(
                    frameIndex = frame.frameIndex,
                    timestampMs = frame.timestampMs,
                    capturedAtEpochMs = frame.capturedAtEpochMs,
                    localThumbnailPath = frame.localThumbnailPath,
                    hasInvasivePlant = true,
                    speciesName = "${invasiveInfo.commonName} (${match.scientificName})",
                    confidencePercent = confidence,
                    severity = invasiveInfo.severity,
                    cornerCoordsFound = false,
                    rawCornerCoordsText = "",
                    latitude = null,
                    longitude = null,
                    visualNotes = "Pl@ntNet ID: ${match.scientificName}$familySuffix ($confidence% confidence)$runnerUpSummary$quotaSuffix",
                    eradicationAdvice = invasiveInfo.removalAdvice
                )
            }

            val label = if (top.displayName.equals(top.scientificName, ignoreCase = true)) {
                top.scientificName
            } else {
                "${top.displayName} (${top.scientificName})"
            }
            val familySuffix = if (top.familyName.isNotBlank()) " • Family: ${top.familyName}" else ""
            val lowConfidenceNote = if (topInvasive != null && top.confidencePercent < MIN_PRIMARY_INVASIVE_CONFIDENCE_PERCENT) {
                " — below ${MIN_PRIMARY_INVASIVE_CONFIDENCE_PERCENT}% confidence threshold (capture a closer, sharper frame to confirm)."
            } else {
                " — not on invasive watch list."
            }

            return FrameAnalysisResult(
                frameIndex = frame.frameIndex,
                timestampMs = frame.timestampMs,
                capturedAtEpochMs = frame.capturedAtEpochMs,
                localThumbnailPath = frame.localThumbnailPath,
                hasInvasivePlant = false,
                speciesName = label,
                confidencePercent = top.confidencePercent,
                severity = "Low",
                cornerCoordsFound = false,
                rawCornerCoordsText = "",
                latitude = null,
                longitude = null,
                visualNotes = "Pl@ntNet ID: $label (${top.confidencePercent}% match)$familySuffix$lowConfidenceNote$runnerUpSummary$quotaSuffix",
                eradicationAdvice = ""
            )
        }

        private fun extractErrorMessage(bodyText: String): String {
            return runCatching {
                JSONObject(bodyText).optString("message", "").trim()
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: bodyText.take(140).ifBlank { "Unknown error" }
        }
    }
}
