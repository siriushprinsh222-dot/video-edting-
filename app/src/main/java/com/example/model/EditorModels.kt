package com.example.model

import com.squareup.moshi.JsonClass
import java.util.UUID

enum class AspectRatioPreset(
    val label: String,
    val ratioFloat: Float,
    val width720: Int,
    val height720: Int,
    val width1080: Int,
    val height1080: Int
) {
    PORTRAIT_9_16("9:16", 9f / 16f, 720, 1280, 1080, 1920),
    LANDSCAPE_16_9("16:9", 16f / 9f, 1280, 720, 1920, 1080),
    SQUARE_1_1("1:1", 1f, 720, 720, 1080, 1080)
}

enum class ExportResolution(val label: String) {
    RES_720P("720p HD"),
    RES_1080P("1080p Full HD")
}

enum class FilterPreset(val label: String) {
    NONE("Original"),
    CINEMATIC("Cinematic"),
    WARM_SUNSET("Warm"),
    COOL_CYBER("Cyber"),
    GRAYSCALE("B&W"),
    VINTAGE_FADE("Vintage"),
    VIBRANT("Vibrant")
}

enum class ZoomEffectType(val label: String) {
    NONE("None"),
    ZOOM_IN("Zoom In"),
    ZOOM_OUT("Zoom Out"),
    PULSE_BEAT("Beat Pulse")
}

enum class TransitionType(val label: String) {
    NONE("Cut"),
    FADE_IN("Fade In"),
    ZOOM_IN_TRANSITION("Zoom Pop")
}

enum class CaptionAnimation(val label: String) {
    NONE("Static"),
    POP_UP("Pop"),
    TYPEWRITER("Typewriter"),
    SLIDE_UP("Slide Up"),
    GLOW_HIGHLIGHT("Neon Glow")
}

enum class SubtitleLanguage(val label: String) {
    ENGLISH("English"),
    HINDI("हिन्दी (Hindi)"),
    HINGLISH("Hinglish")
}

enum class CaptionFontStyle(val label: String) {
    CLEAN_SANS("Clean Sans"),
    STUDIO_BOLD("Studio Bold"),
    MONO_CODE("Mono Tag")
}

@JsonClass(generateAdapter = true)
data class VideoClip(
    val id: String = UUID.randomUUID().toString(),
    val sourceUri: String,
    val displayName: String,
    val originalDurationMs: Long,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = originalDurationMs,
    val speed: Float = 1.0f,
    val volume: Float = 1.0f,
    val brightness: Float = 0.0f,
    val contrast: Float = 0.0f,
    val filter: FilterPreset = FilterPreset.NONE,
    val zoomEffect: ZoomEffectType = ZoomEffectType.NONE,
    val transition: TransitionType = TransitionType.NONE,
    val thumbnailPath: String? = null
) {
    val trimmedSourceDurationMs: Long
        get() = (trimEndMs - trimStartMs).coerceAtLeast(100L)

    val effectiveDurationMs: Long
        get() = (trimmedSourceDurationMs / speed.coerceIn(0.25f, 4.0f)).toLong().coerceAtLeast(100L)
}

@JsonClass(generateAdapter = true)
data class SubtitleItem(
    val id: String = UUID.randomUUID().toString(),
    val text: String,
    val language: SubtitleLanguage = SubtitleLanguage.ENGLISH,
    val startMs: Long,
    val endMs: Long,
    val colorHex: Long = 0xFFFFFFFF,
    val bgColorHex: Long = 0xB3090B10,
    val fontSizeSp: Float = 22f,
    val fontStyle: CaptionFontStyle = CaptionFontStyle.STUDIO_BOLD,
    val animation: CaptionAnimation = CaptionAnimation.POP_UP,
    val verticalPosition: Float = 0.78f
)

@JsonClass(generateAdapter = true)
data class AudioTrackItem(
    val id: String = UUID.randomUUID().toString(),
    val uri: String,
    val title: String,
    val isVoiceover: Boolean = false,
    val originalDurationMs: Long,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = originalDurationMs,
    val timelineOffsetMs: Long = 0L,
    val volume: Float = 0.8f
) {
    val effectiveDurationMs: Long
        get() = (trimEndMs - trimStartMs).coerceAtLeast(200L)
}

@JsonClass(generateAdapter = true)
data class VideoProject(
    val id: String = UUID.randomUUID().toString(),
    val title: String = "Untitled Edit",
    val aspectRatio: AspectRatioPreset = AspectRatioPreset.PORTRAIT_9_16,
    val exportResolution: ExportResolution = ExportResolution.RES_1080P,
    val clips: List<VideoClip> = emptyList(),
    val subtitles: List<SubtitleItem> = emptyList(),
    val audioTracks: List<AudioTrackItem> = emptyList(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val thumbnailPath: String? = null
) {
    val totalDurationMs: Long
        get() = clips.sumOf { it.effectiveDurationMs }
}
