package com.example.ai

import com.example.model.AspectRatioPreset
import com.example.model.FilterPreset
import com.example.model.SubtitleLanguage
import com.example.model.TransitionType
import com.example.model.ZoomEffectType

data class GeneratedCaptionDto(
    val text: String,
    val startMs: Long,
    val endMs: Long
)

sealed interface AiEditOperation {
    data object RemoveSilence : AiEditOperation
    data class TrimTotalDuration(val targetSeconds: Float) : AiEditOperation
    data class SetAspectRatio(val ratio: AspectRatioPreset) : AiEditOperation
    data class SetZoomEffect(val zoom: ZoomEffectType) : AiEditOperation
    data class SetSpeed(val speed: Float) : AiEditOperation
    data class SetFilter(val filter: FilterPreset) : AiEditOperation
    data class AdjustTone(val brightness: Float?, val contrast: Float?) : AiEditOperation
    data class SetTransition(val transition: TransitionType) : AiEditOperation
    data class GenerateSubtitles(
        val language: SubtitleLanguage,
        val animated: Boolean
    ) : AiEditOperation
    data object OpenMusicPicker : AiEditOperation
    data object OpenVoiceoverRecorder : AiEditOperation
    data class SetAudioVolume(val videoVolume: Float?, val musicVolume: Float?) : AiEditOperation
    data class Unsupported(val reason: String) : AiEditOperation
}

data class AiCommandPlan(
    val summary: String,
    val operations: List<AiEditOperation>,
    val usedCloudAi: Boolean
)
