package com.example

import com.example.ai.AiCommandEngine
import com.example.ai.AiEditOperation
import com.example.model.AspectRatioPreset
import com.example.model.FilterPreset
import com.example.model.SubtitleLanguage
import com.example.model.VideoClip
import com.example.model.VideoProject
import com.example.model.ZoomEffectType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AiCommandEngineTest {

    private val engine = AiCommandEngine()

    @Test
    fun `offline parser handles silence removal in English and Hindi`() {
        val enOps = engine.parseOfflineCommands("Remove silent parts")
        assertTrue(enOps.contains(AiEditOperation.RemoveSilence))

        val hiOps = engine.parseOfflineCommands("खामोशी हटाओ")
        assertTrue(hiOps.contains(AiEditOperation.RemoveSilence))
    }

    @Test
    fun `offline parser handles duration trim and aspect ratio`() {
        val trimOps = engine.parseOfflineCommands("Cut this video to 30 seconds")
        assertTrue(trimOps.any { it is AiEditOperation.TrimTotalDuration && it.targetSeconds == 30f })

        val reelOps = engine.parseOfflineCommands("Make an Instagram Reel")
        assertTrue(reelOps.contains(AiEditOperation.SetAspectRatio(AspectRatioPreset.PORTRAIT_9_16)))
        assertTrue(reelOps.contains(AiEditOperation.SetZoomEffect(ZoomEffectType.ZOOM_IN)))
        assertTrue(reelOps.contains(AiEditOperation.SetFilter(FilterPreset.VIBRANT)))
    }

    @Test
    fun `offline parser handles speed, zoom, subtitles, and music`() {
        val slowOps = engine.parseOfflineCommands("Slow motion 0.5x")
        assertTrue(slowOps.any { it is AiEditOperation.SetSpeed && it.speed == 0.5f })

        val subOps = engine.parseOfflineCommands("Add Hindi subtitles with animated captions")
        assertTrue(
            subOps.contains(
                AiEditOperation.GenerateSubtitles(
                    language = SubtitleLanguage.HINDI,
                    animated = true
                )
            )
        )

        val musicOps = engine.parseOfflineCommands("Add background music")
        assertTrue(musicOps.contains(AiEditOperation.OpenMusicPicker))
    }

    @Test
    fun `video clip effective duration accounts for trim and speed`() {
        val clip = VideoClip(
            sourceUri = "file:///sample.mp4",
            displayName = "sample.mp4",
            originalDurationMs = 10_000L,
            trimStartMs = 2_000L,
            trimEndMs = 8_000L,
            speed = 2.0f
        )
        assertEquals(6_000L, clip.trimmedSourceDurationMs)
        assertEquals(3_000L, clip.effectiveDurationMs)

        val project = VideoProject(clips = listOf(clip, clip))
        assertEquals(6_000L, project.totalDurationMs)
    }
}
