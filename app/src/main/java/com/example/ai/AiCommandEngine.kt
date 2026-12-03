package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.AspectRatioPreset
import com.example.model.FilterPreset
import com.example.model.SubtitleLanguage
import com.example.model.TransitionType
import com.example.model.VideoProject
import com.example.model.ZoomEffectType
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File

private const val TAG = "AiCommandEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

sealed class AiSubtitleResult {
    data class Success(val captions: List<GeneratedCaptionDto>) : AiSubtitleResult()
    data class Error(val message: String) : AiSubtitleResult()
}

sealed class AiPlanResult {
    data class Success(val plan: AiCommandPlan) : AiPlanResult()
    data class Error(val message: String) : AiPlanResult()
}

class AiCommandEngine {

    private val commandSchema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(description = "Short 1-sentence confirmation of planned edits in the user's language"),
            "operations" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.enumeration(
                            values = listOf(
                                "remove_silence",
                                "trim_duration",
                                "set_aspect_ratio",
                                "set_zoom",
                                "set_speed",
                                "set_filter",
                                "adjust_tone",
                                "set_transition",
                                "generate_subtitles",
                                "open_music_picker",
                                "open_voiceover",
                                "set_volume",
                                "unsupported"
                            ),
                            description = "Operation identifier"
                        ),
                        "numberValue" to Schema.double(
                            description = "Numeric parameter: seconds for trim_duration, multiplier for set_speed (0.25-4.0), brightness (-0.5..0.5) for adjust_tone, or videoVolume (0..2) for set_volume",
                            nullable = true
                        ),
                        "secondaryNumber" to Schema.double(
                            description = "Optional secondary number: contrast (-0.5..0.5) for adjust_tone or musicVolume (0..2) for set_volume",
                            nullable = true
                        ),
                        "stringValue" to Schema.string(
                            description = "String parameter: 9:16|16:9|1:1 for aspect ratio; zoom_in|zoom_out|pulse|none for zoom; cinematic|warm|cyber|grayscale|vintage|vibrant|none for filter; fade_in|zoom_pop|none for transition; hindi|english|hinglish for subtitles; or refusal reason if unsupported",
                            nullable = true
                        ),
                        "boolValue" to Schema.boolean(
                            description = "True if captions should be animated",
                            nullable = true
                        )
                    ),
                    optionalProperties = listOf("numberValue", "secondaryNumber", "stringValue", "boolValue")
                ),
                description = "Ordered list of video editing operations to execute"
            )
        )
    )

    private val subtitleSchema = Schema.obj(
        properties = mapOf(
            "captions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "text" to Schema.string(description = "Short punchy subtitle phrase (3-7 words)"),
                        "startMs" to Schema.integer(description = "Start timestamp in milliseconds"),
                        "endMs" to Schema.integer(description = "End timestamp in milliseconds")
                    )
                ),
                description = "Timed subtitle segments covering the audio speech"
            )
        )
    )

    private fun commandModelConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = commandSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun subtitleModelConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = subtitleSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryCommandModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = commandModelConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackCommandModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = commandModelConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primarySubtitleModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = subtitleModelConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackSubtitleModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = subtitleModelConfig(ThinkingLevel.MINIMAL)
        )
    }

    /**
     * Modular command router:
     * 1) If a visual reference (image or video keyframe) is attached, sends multimodal input to Gemini
     *    so it matches color grade, tone, framing, and pacing from the reference.
     * 2) Otherwise runs deterministic local parser first so basic commands work offline without paid AI,
     *    and uses Gemini for multi-intent or complex Hindi/English prompts.
     */
    suspend fun planCommand(
        rawInput: String,
        project: VideoProject,
        referenceBitmap: Bitmap? = null,
        referenceLabel: String? = null
    ): AiPlanResult {
        val text = rawInput.trim()
        if (text.isEmpty() && referenceBitmap == null) {
            return AiPlanResult.Error("Enter an editing command in Hindi or English, or attach a reference.")
        }

        val effectiveText = text.ifEmpty { "Match the visual style, color grade, aspect ratio, and mood of this reference." }

        val offlineOps = if (referenceBitmap == null) parseOfflineCommands(effectiveText) else emptyList()
        val looksComplex = effectiveText.length > 52 &&
            (effectiveText.contains("and", ignoreCase = true) || effectiveText.contains("और") || effectiveText.contains(","))
        if (referenceBitmap == null && offlineOps.isNotEmpty() && !looksComplex) {
            return AiPlanResult.Success(
                AiCommandPlan(
                    summary = summarizeOfflineOps(offlineOps),
                    operations = offlineOps,
                    usedCloudAi = false
                )
            )
        }

        // Invoke Gemini AI (with optional multimodal reference image/frame)
        return try {
            val promptText = buildCommandPrompt(effectiveText, project, referenceLabel)
            val jsonStr = runWithFallback(primaryCommandModel, fallbackCommandModel) { model ->
                val sb = StringBuilder()
                if (referenceBitmap != null) {
                    val scaledRef = scaleBitmapForAi(referenceBitmap, 768)
                    val multimodalContent = content {
                        image(scaledRef)
                        text(promptText)
                    }
                    model.generateContentStream(multimodalContent).collect { chunk ->
                        sb.append(chunk.text.orEmpty())
                    }
                } else {
                    model.generateContentStream(promptText).collect { chunk ->
                        sb.append(chunk.text.orEmpty())
                    }
                }
                sb.toString()
            }
            if (jsonStr.isBlank()) {
                return if (offlineOps.isNotEmpty()) {
                    AiPlanResult.Success(AiCommandPlan(summarizeOfflineOps(offlineOps), offlineOps, false))
                } else {
                    AiPlanResult.Error("AI returned an empty response. Try a simpler command.")
                }
            }

            val root = JSONObject(jsonStr)
            val summary = root.optString("summary", "Applied AI edits")
            val arr = root.optJSONArray("operations")
            val parsedOps = mutableListOf<AiEditOperation>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    mapJsonToOp(obj)?.let { parsedOps.add(it) }
                }
            }
            if (parsedOps.isEmpty()) {
                if (offlineOps.isNotEmpty()) {
                    return AiPlanResult.Success(AiCommandPlan(summarizeOfflineOps(offlineOps), offlineOps, false))
                }
                return AiPlanResult.Error("No executable editing operations matched \"$text\".")
            }
            AiPlanResult.Success(AiCommandPlan(summary, parsedOps, usedCloudAi = true))
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI command planning timed out", e)
            if (offlineOps.isNotEmpty()) {
                AiPlanResult.Success(AiCommandPlan(summarizeOfflineOps(offlineOps), offlineOps, false))
            } else {
                AiPlanResult.Error("AI request timed out. Basic commands like trim, zoom, 9:16, and silence removal still work offline.")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI command planning failed", e)
            if (offlineOps.isNotEmpty()) {
                AiPlanResult.Success(AiCommandPlan(summarizeOfflineOps(offlineOps), offlineOps, false))
            } else {
                AiPlanResult.Error(e.localizedMessage ?: "AI command failed.")
            }
        }
    }

    suspend fun generateSubtitlesFromAudio(
        audioFile: File?,
        language: SubtitleLanguage,
        totalDurationMs: Long
    ): AiSubtitleResult {
        if (audioFile == null || !audioFile.exists() || audioFile.length() == 0L) {
            return AiSubtitleResult.Error(
                "No AAC audio track was extracted from this clip. Add or type captions manually in the Text tool."
            )
        }
        if (audioFile.length() > 18_000_000L) {
            return AiSubtitleResult.Error(
                "Audio segment exceeds 18MB limit for AI transcription. Trim clip shorter first."
            )
        }

        return try {
            val audioBytes = audioFile.readBytes()
            val langInstruction = when (language) {
                SubtitleLanguage.HINDI -> "Transcribe and format all spoken dialogue into natural Hindi using Devanagari script (हिन्दी)."
                SubtitleLanguage.HINGLISH -> "Transcribe and format spoken dialogue into crisp Romanized Hinglish (e.g., 'Aaj hum banayenge...')."
                SubtitleLanguage.ENGLISH -> "Transcribe and format all spoken dialogue into crisp, punchy English captions."
            }

            val promptContent = content {
                inlineData(audioBytes, "audio/mp4")
                text(
                    """
                    Listen carefully to this audio clip (total duration: ${totalDurationMs}ms).
                    $langInstruction
                    Break the speech into short, readable social-video caption chunks (3 to 7 words each) with accurate startMs and endMs timestamps within 0..$totalDurationMs.
                    Do NOT invent dialogue if the audio has no speech — return an empty captions array if there is no intelligible speech.
                    """.trimIndent()
                )
            }

            val jsonStr = runWithFallback(primarySubtitleModel, fallbackSubtitleModel) { model ->
                val sb = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    sb.append(chunk.text.orEmpty())
                }
                sb.toString()
            }

            if (jsonStr.isBlank()) {
                return AiSubtitleResult.Error("AI returned an empty subtitle response.")
            }

            val root = JSONObject(jsonStr)
            val arr = root.optJSONArray("captions")
            val list = mutableListOf<GeneratedCaptionDto>()
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val capText = obj.optString("text").trim()
                    val s = obj.optLong("startMs", 0L).coerceIn(0L, totalDurationMs)
                    val e = obj.optLong("endMs", (s + 2000L)).coerceIn(s + 300L, maxOf(s + 300L, totalDurationMs))
                    if (capText.isNotEmpty()) {
                        list.add(GeneratedCaptionDto(capText, s, e))
                    }
                }
            }
            if (list.isEmpty()) {
                AiSubtitleResult.Error("No clear spoken dialogue detected in audio. You can add manual captions in the Text tool.")
            } else {
                AiSubtitleResult.Success(list)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Subtitle generation timed out", e)
            AiSubtitleResult.Error("AI subtitle generation timed out. Please try again.")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Subtitle generation failed", e)
            AiSubtitleResult.Error(e.localizedMessage ?: "Failed to generate AI subtitles.")
        }
    }

    /**
     * Local deterministic rule parser supporting English, Hindi (Devanagari), and Hinglish.
     */
    fun parseOfflineCommands(input: String): List<AiEditOperation> {
        val lower = input.lowercase()
        val ops = mutableListOf<AiEditOperation>()

        // 1. Remove silence / pauses
        if (lower.contains("silent") || lower.contains("silence") || lower.contains("pause") ||
            lower.contains("pauses") || lower.contains("chuppi") || lower.contains("खामोशी") ||
            lower.contains("मौन") || lower.contains("रुकावट")
        ) {
            ops.add(AiEditOperation.RemoveSilence)
        }

        // 2. Cut / trim to N seconds
        val secRegex = Regex("(\\d+(?:\\.\\d+)?)\\s*(?:sec|secs|second|seconds|s|सेकंड|सेकण्ड)\\b")
        val secMatch = secRegex.find(lower)
        if (secMatch != null && (lower.contains("cut") || lower.contains("trim") || lower.contains("make") ||
                lower.contains("karo") || lower.contains("काटो") || lower.contains("करो") || lower.contains("to"))
        ) {
            secMatch.groupValues[1].toFloatOrNull()?.let { sec ->
                if (sec >= 0.5f) {
                    ops.add(AiEditOperation.TrimTotalDuration(sec))
                }
            }
        }

        // 3. Aspect ratios & Reel
        when {
            lower.contains("9:16") || lower.contains("reel") || lower.contains("reels") ||
                lower.contains("shorts") || lower.contains("portrait") || lower.contains("vertical") ||
                lower.contains("रील") -> {
                ops.add(AiEditOperation.SetAspectRatio(AspectRatioPreset.PORTRAIT_9_16))
                if (lower.contains("instagram reel") || lower.contains("make a reel") || lower.contains("रील बनाओ")) {
                    ops.add(AiEditOperation.SetZoomEffect(ZoomEffectType.ZOOM_IN))
                    ops.add(AiEditOperation.SetFilter(FilterPreset.VIBRANT))
                }
            }
            lower.contains("16:9") || lower.contains("youtube") || lower.contains("landscape") -> {
                ops.add(AiEditOperation.SetAspectRatio(AspectRatioPreset.LANDSCAPE_16_9))
            }
            lower.contains("1:1") || lower.contains("square") -> {
                ops.add(AiEditOperation.SetAspectRatio(AspectRatioPreset.SQUARE_1_1))
            }
        }

        // 4. Zoom effects
        when {
            lower.contains("zoom out") || lower.contains("ज़ूम आउट") -> {
                ops.add(AiEditOperation.SetZoomEffect(ZoomEffectType.ZOOM_OUT))
            }
            lower.contains("pulse") || lower.contains("beat zoom") -> {
                ops.add(AiEditOperation.SetZoomEffect(ZoomEffectType.PULSE_BEAT))
            }
            lower.contains("zoom") || lower.contains("ज़ूम") -> {
                ops.add(AiEditOperation.SetZoomEffect(ZoomEffectType.ZOOM_IN))
            }
        }

        // 5. Speed / Slow motion
        val speedRegex = Regex("(\\d+(?:\\.\\d+)?)\\s*x\\b")
        val speedMatch = speedRegex.find(lower)
        when {
            speedMatch != null -> {
                speedMatch.groupValues[1].toFloatOrNull()?.let { sp ->
                    ops.add(AiEditOperation.SetSpeed(sp.coerceIn(0.25f, 4.0f)))
                }
            }
            lower.contains("slow motion") || lower.contains("slow mo") || lower.contains("slow-mo") ||
                lower.contains("स्लो मोशन") || lower.contains("धीमा") -> {
                ops.add(AiEditOperation.SetSpeed(0.5f))
            }
            lower.contains("fast") || lower.contains("speed up") || lower.contains("तेज") -> {
                ops.add(AiEditOperation.SetSpeed(1.5f))
            }
        }

        // 6. Filters
        when {
            lower.contains("cinematic") || lower.contains("सिनेमैटिक") ->
                ops.add(AiEditOperation.SetFilter(FilterPreset.CINEMATIC))
            lower.contains("black and white") || lower.contains("grayscale") || lower.contains("b&w") ->
                ops.add(AiEditOperation.SetFilter(FilterPreset.GRAYSCALE))
            lower.contains("warm") || lower.contains("sunset") ->
                ops.add(AiEditOperation.SetFilter(FilterPreset.WARM_SUNSET))
            lower.contains("cyber") || lower.contains("cool") ->
                ops.add(AiEditOperation.SetFilter(FilterPreset.COOL_CYBER))
            lower.contains("vintage") ->
                ops.add(AiEditOperation.SetFilter(FilterPreset.VINTAGE_FADE))
        }

        // 7. Subtitles / Captions
        if (lower.contains("subtitle") || lower.contains("subtitles") || lower.contains("caption") ||
            lower.contains("captions") || lower.contains("सबटाइटल") || lower.contains("कैप्शन")
        ) {
            val lang = when {
                lower.contains("hindi") || lower.contains("हिन्दी") || lower.contains("हिंदी") -> SubtitleLanguage.HINDI
                lower.contains("hinglish") -> SubtitleLanguage.HINGLISH
                else -> SubtitleLanguage.ENGLISH
            }
            val animated = lower.contains("animated") || lower.contains("pop") || lower.contains("एनिमेटेड") ||
                !lower.contains("static")
            ops.add(AiEditOperation.GenerateSubtitles(lang, animated))
        }

        // 8. Background Music & Voiceover
        if (lower.contains("music") || lower.contains("song") || lower.contains("म्यूजिक") || lower.contains("गाना")) {
            ops.add(AiEditOperation.OpenMusicPicker)
        }
        if (lower.contains("voiceover") || lower.contains("voice over") || lower.contains("mic") || lower.contains("आवाज़")) {
            ops.add(AiEditOperation.OpenVoiceoverRecorder)
        }

        return ops.distinct()
    }

    private fun mapJsonToOp(obj: JSONObject): AiEditOperation? {
        val type = obj.optString("type")
        val num = if (obj.has("numberValue") && !obj.isNull("numberValue")) obj.optDouble("numberValue").toFloat() else null
        val secNum = if (obj.has("secondaryNumber") && !obj.isNull("secondaryNumber")) obj.optDouble("secondaryNumber").toFloat() else null
        val str = if (obj.has("stringValue") && !obj.isNull("stringValue")) obj.optString("stringValue").lowercase() else ""
        val bool = if (obj.has("boolValue") && !obj.isNull("boolValue")) obj.optBoolean("boolValue", true) else true

        return when (type) {
            "remove_silence" -> AiEditOperation.RemoveSilence
            "trim_duration" -> num?.let { AiEditOperation.TrimTotalDuration(it.coerceAtLeast(0.5f)) }
            "set_aspect_ratio" -> {
                val ratio = when {
                    str.contains("16:9") || str.contains("landscape") -> AspectRatioPreset.LANDSCAPE_16_9
                    str.contains("1:1") || str.contains("square") -> AspectRatioPreset.SQUARE_1_1
                    else -> AspectRatioPreset.PORTRAIT_9_16
                }
                AiEditOperation.SetAspectRatio(ratio)
            }
            "set_zoom" -> {
                val zoom = when {
                    str.contains("out") -> ZoomEffectType.ZOOM_OUT
                    str.contains("pulse") -> ZoomEffectType.PULSE_BEAT
                    str.contains("none") -> ZoomEffectType.NONE
                    else -> ZoomEffectType.ZOOM_IN
                }
                AiEditOperation.SetZoomEffect(zoom)
            }
            "set_speed" -> AiEditOperation.SetSpeed((num ?: 0.5f).coerceIn(0.25f, 4.0f))
            "set_filter" -> {
                val f = when {
                    str.contains("cinematic") -> FilterPreset.CINEMATIC
                    str.contains("warm") -> FilterPreset.WARM_SUNSET
                    str.contains("cyber") -> FilterPreset.COOL_CYBER
                    str.contains("gray") || str.contains("bw") -> FilterPreset.GRAYSCALE
                    str.contains("vintage") -> FilterPreset.VINTAGE_FADE
                    str.contains("vibrant") -> FilterPreset.VIBRANT
                    else -> FilterPreset.NONE
                }
                AiEditOperation.SetFilter(f)
            }
            "adjust_tone" -> AiEditOperation.AdjustTone(num?.coerceIn(-0.5f, 0.5f), secNum?.coerceIn(-0.5f, 0.5f))
            "set_transition" -> {
                val t = when {
                    str.contains("fade") -> TransitionType.FADE_IN
                    str.contains("zoom") -> TransitionType.ZOOM_IN_TRANSITION
                    else -> TransitionType.NONE
                }
                AiEditOperation.SetTransition(t)
            }
            "generate_subtitles" -> {
                val lang = when {
                    str.contains("hindi") -> SubtitleLanguage.HINDI
                    str.contains("hinglish") -> SubtitleLanguage.HINGLISH
                    else -> SubtitleLanguage.ENGLISH
                }
                AiEditOperation.GenerateSubtitles(lang, bool)
            }
            "open_music_picker" -> AiEditOperation.OpenMusicPicker
            "open_voiceover" -> AiEditOperation.OpenVoiceoverRecorder
            "set_volume" -> AiEditOperation.SetAudioVolume(num, secNum)
            "unsupported" -> AiEditOperation.Unsupported(str.ifBlank { "Requested operation is not supported on this timeline." })
            else -> null
        }
    }

    private fun buildCommandPrompt(
        userCommand: String,
        project: VideoProject,
        referenceLabel: String?
    ): String {
        val refSection = if (referenceLabel != null) {
            """
            A visual reference ("$referenceLabel") is attached as an image above.
            Inspect its color grading (cinematic, warm, cool/cyber, grayscale, vintage, vibrant), brightness/contrast tone, framing aspect ratio (9:16 portrait, 16:9 landscape, 1:1 square), and energy, and map those into concrete editing operations alongside the user's instruction.
            """.trimIndent()
        } else {
            ""
        }
        return """
        You are the command planner for Goutam AI Editor, a real mobile video editor.
        Current project state:
        - Clips: ${project.clips.size}, totalDurationMs: ${project.totalDurationMs}
        - Aspect ratio: ${project.aspectRatio.label}
        - Subtitles count: ${project.subtitles.size}
        - Audio tracks count: ${project.audioTracks.size}
        $refSection

        Convert the user's Hindi, Hinglish, or English instruction into executable operations.
        If the user requests something impossible (like 3D CGI object replacement or green screen background removal which are unavailable), return type="unsupported" with an honest reason.
        If the user asks to add background music, emit type="open_music_picker" so the app launches the device audio picker.

        User command: "$userCommand"
        """.trimIndent()
    }

    private fun scaleBitmapForAi(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxOf(w, h)
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun summarizeOfflineOps(ops: List<AiEditOperation>): String {
        return ops.joinToString(" • ") { op ->
            when (op) {
                AiEditOperation.RemoveSilence -> "Analyzing & removing silent pauses"
                is AiEditOperation.TrimTotalDuration -> "Trimming timeline to ${op.targetSeconds}s"
                is AiEditOperation.SetAspectRatio -> "Canvas set to ${op.ratio.label}"
                is AiEditOperation.SetZoomEffect -> "Applied ${op.zoom.label}"
                is AiEditOperation.SetSpeed -> "Speed set to ${op.speed}x"
                is AiEditOperation.SetFilter -> "Filter: ${op.filter.label}"
                is AiEditOperation.AdjustTone -> "Updated brightness/contrast"
                is AiEditOperation.SetTransition -> "Transition: ${op.transition.label}"
                is AiEditOperation.GenerateSubtitles -> "Generating ${op.language.label} captions via AI"
                AiEditOperation.OpenMusicPicker -> "Select a background music file to add"
                AiEditOperation.OpenVoiceoverRecorder -> "Opened voiceover recorder"
                is AiEditOperation.SetAudioVolume -> "Updated audio levels"
                is AiEditOperation.Unsupported -> op.reason
            }
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; falling back to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }
}
