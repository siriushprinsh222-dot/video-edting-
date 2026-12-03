package com.example.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.MatrixTransformation
import androidx.media3.effect.OverlayEffect
import androidx.media3.common.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.StaticOverlaySettings
import com.example.model.AspectRatioPreset
import com.example.model.CaptionAnimation
import com.example.model.CaptionFontStyle
import com.example.model.FilterPreset
import com.example.model.SubtitleItem
import com.example.model.TransitionType
import com.example.model.VideoClip
import com.example.model.ZoomEffectType
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.sin

@OptIn(UnstableApi::class)
class VolumeAudioProcessor(private val gain: Float) : BaseAudioProcessor() {

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val outputBuffer = replaceOutputBuffer(remaining)
        if (gain == 1.0f) {
            outputBuffer.put(inputBuffer)
        } else {
            while (inputBuffer.remaining() >= 2) {
                val sample = inputBuffer.getShort()
                val scaled = (sample * gain).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                outputBuffer.putShort(scaled.toShort())
            }
            if (inputBuffer.hasRemaining()) {
                outputBuffer.put(inputBuffer.get())
            }
        }
        outputBuffer.flip()
    }
}

@OptIn(UnstableApi::class)
class SubtitleBitmapOverlay(
    private val subtitles: List<SubtitleItem>,
    private val width: Int,
    private val height: Int
) : BitmapOverlay() {

    private var cachedBitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private var lastCacheKey: String = ""
    private val canvas = Canvas(cachedBitmap)
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
        return StaticOverlaySettings.Builder()
            .setOverlayFrameAnchor(0f, 0f)
            .setBackgroundFrameAnchor(0f, 0f)
            .build()
    }

    override fun getBitmap(presentationTimeUs: Long): Bitmap {
        val timeMs = presentationTimeUs / 1000L
        val active = subtitles.filter { timeMs in it.startMs..it.endMs }
        if (active.isEmpty()) {
            if (lastCacheKey != "EMPTY") {
                cachedBitmap.eraseColor(Color.TRANSPARENT)
                lastCacheKey = "EMPTY"
            }
            return cachedBitmap
        }

        val keyBuilder = StringBuilder()
        active.forEach { sub ->
            val progress = ((timeMs - sub.startMs).toFloat() / (sub.endMs - sub.startMs).coerceAtLeast(1L))
                .coerceIn(0f, 1f)
            val quantizedStep = when (sub.animation) {
                CaptionAnimation.TYPEWRITER -> (progress * sub.text.length).toInt()
                CaptionAnimation.POP_UP, CaptionAnimation.SLIDE_UP -> ((timeMs - sub.startMs) / 33L).coerceAtMost(10L)
                CaptionAnimation.GLOW_HIGHLIGHT -> ((timeMs / 100L) % 6L)
                CaptionAnimation.NONE -> 0L
            }
            keyBuilder.append(sub.id).append('_').append(quantizedStep).append('|')
        }
        val cacheKey = keyBuilder.toString()
        if (cacheKey == lastCacheKey) {
            return cachedBitmap
        }
        lastCacheKey = cacheKey
        cachedBitmap.eraseColor(Color.TRANSPARENT)

        active.forEach { sub ->
            drawSubtitle(sub, timeMs)
        }
        return cachedBitmap
    }

    private fun drawSubtitle(sub: SubtitleItem, timeMs: Long) {
        val elapsedMs = (timeMs - sub.startMs).coerceAtLeast(0L)
        val displayText = if (sub.animation == CaptionAnimation.TYPEWRITER) {
            val animWindow = minOf(1200L, (sub.endMs - sub.startMs).coerceAtLeast(300L))
            val frac = (elapsedMs.toFloat() / animWindow).coerceIn(0.05f, 1f)
            val chars = (sub.text.length * frac).toInt().coerceIn(1, sub.text.length)
            sub.text.substring(0, chars)
        } else {
            sub.text
        }

        val scaleFactor = width / 360f
        val textSizePx = sub.fontSizeSp * scaleFactor

        val scaleAnim = when (sub.animation) {
            CaptionAnimation.POP_UP -> {
                val t = (elapsedMs / 220f).coerceIn(0f, 1f)
                0.78f + 0.22f * t
            }
            else -> 1.0f
        }
        val offsetYAnim = when (sub.animation) {
            CaptionAnimation.SLIDE_UP -> {
                val t = (elapsedMs / 240f).coerceIn(0f, 1f)
                (1f - t) * 32f * scaleFactor
            }
            else -> 0f
        }

        val typeface = when (sub.fontStyle) {
            CaptionFontStyle.CLEAN_SANS -> Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            CaptionFontStyle.STUDIO_BOLD -> Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            CaptionFontStyle.MONO_CODE -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = sub.colorHex.toInt()
            textSize = textSizePx
            this.typeface = typeface
            if (sub.animation == CaptionAnimation.GLOW_HIGHLIGHT) {
                setShadowLayer(12f * scaleFactor, 0f, 0f, Color.CYAN)
            } else {
                setShadowLayer(4f * scaleFactor, 0f, 2f * scaleFactor, Color.argb(180, 0, 0, 0))
            }
        }

        val maxWidth = (width * 0.84f).toInt().coerceAtLeast(100)
        val layout = StaticLayout.Builder.obtain(displayText, 0, displayText.length, textPaint, maxWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(4f * scaleFactor, 1f)
            .build()

        var maxLineW = 0f
        for (i in 0 until layout.lineCount) {
            maxLineW = maxOf(maxLineW, layout.getLineWidth(i))
        }

        val padX = 18f * scaleFactor
        val padY = 10f * scaleFactor
        val boxW = maxLineW + padX * 2
        val boxH = layout.height + padY * 2
        val centerX = width / 2f
        val centerY = (height * sub.verticalPosition.coerceIn(0.12f, 0.90f)) + offsetYAnim

        canvas.save()
        canvas.scale(scaleAnim, scaleAnim, centerX, centerY)

        val bgAlpha = Color.alpha(sub.bgColorHex.toInt())
        if (bgAlpha > 0) {
            bgPaint.color = sub.bgColorHex.toInt()
            val rect = RectF(
                centerX - boxW / 2f,
                centerY - boxH / 2f,
                centerX + boxW / 2f,
                centerY + boxH / 2f
            )
            canvas.drawRoundRect(rect, 12f * scaleFactor, 12f * scaleFactor, bgPaint)
            if (sub.animation == CaptionAnimation.GLOW_HIGHLIGHT) {
                glowPaint.color = Color.argb(180, 0, 229, 255)
                glowPaint.strokeWidth = 2f * scaleFactor
                canvas.drawRoundRect(rect, 12f * scaleFactor, 12f * scaleFactor, glowPaint)
            }
        }

        canvas.translate(centerX - maxWidth / 2f, centerY - layout.height / 2f)
        layout.draw(canvas)
        canvas.restore()
    }
}

@OptIn(UnstableApi::class)
object Media3EffectsBuilder {

    fun buildClipVideoEffects(
        clip: VideoClip,
        targetWidth: Int,
        targetHeight: Int
    ): List<Effect> {
        val effects = mutableListOf<Effect>()

        // Brightness & Contrast
        if (clip.brightness != 0.0f) {
            effects.add(Brightness(clip.brightness.coerceIn(-0.8f, 0.8f)))
        }
        if (clip.contrast != 0.0f) {
            effects.add(Contrast(clip.contrast.coerceIn(-0.8f, 0.8f)))
        }

        // Color Filters
        when (clip.filter) {
            FilterPreset.NONE -> Unit
            FilterPreset.CINEMATIC -> {
                effects.add(Contrast(0.14f))
                effects.add(
                    RgbAdjustment.Builder()
                        .setRedScale(1.06f)
                        .setGreenScale(1.01f)
                        .setBlueScale(0.92f)
                        .build()
                )
            }
            FilterPreset.WARM_SUNSET -> {
                effects.add(
                    RgbAdjustment.Builder()
                        .setRedScale(1.18f)
                        .setGreenScale(1.03f)
                        .setBlueScale(0.84f)
                        .build()
                )
            }
            FilterPreset.COOL_CYBER -> {
                effects.add(
                    RgbAdjustment.Builder()
                        .setRedScale(0.84f)
                        .setGreenScale(1.06f)
                        .setBlueScale(1.22f)
                        .build()
                )
            }
            FilterPreset.GRAYSCALE -> {
                effects.add(RgbFilter.createGrayscaleFilter())
            }
            FilterPreset.VINTAGE_FADE -> {
                effects.add(Contrast(-0.12f))
                effects.add(Brightness(0.06f))
                effects.add(
                    RgbAdjustment.Builder()
                        .setRedScale(1.12f)
                        .setGreenScale(1.04f)
                        .setBlueScale(0.86f)
                        .build()
                )
            }
            FilterPreset.VIBRANT -> {
                effects.add(Contrast(0.18f))
                effects.add(
                    RgbAdjustment.Builder()
                        .setRedScale(1.10f)
                        .setGreenScale(1.08f)
                        .setBlueScale(1.10f)
                        .build()
                )
            }
        }

        // Zoom & Transition Matrix Transformations
        val durationUs = (clip.effectiveDurationMs * 1000L).coerceAtLeast(100_000L)
        if (clip.zoomEffect != ZoomEffectType.NONE || clip.transition == TransitionType.ZOOM_IN_TRANSITION) {
            val zoomEffect = clip.zoomEffect
            val transition = clip.transition
            effects.add(
                MatrixTransformation { presentationTimeUs ->
                    val matrix = Matrix()
                    val t = (presentationTimeUs.toFloat() / durationUs).coerceIn(0f, 1f)
                    var scale = when (zoomEffect) {
                        ZoomEffectType.NONE -> 1.0f
                        ZoomEffectType.ZOOM_IN -> 1.0f + 0.28f * t
                        ZoomEffectType.ZOOM_OUT -> 1.28f - 0.28f * t
                        ZoomEffectType.PULSE_BEAT -> {
                            val sec = presentationTimeUs / 1_000_000f
                            1.05f + 0.06f * sin(sec * 2f * PI.toFloat() * 1.8f)
                        }
                    }
                    if (transition == TransitionType.ZOOM_IN_TRANSITION && presentationTimeUs < 360_000L) {
                        val tr = (presentationTimeUs / 360_000f).coerceIn(0f, 1f)
                        scale *= (0.76f + 0.24f * tr)
                    }
                    matrix.postScale(scale, scale)
                    matrix
                }
            )
        }

        if (clip.transition == TransitionType.FADE_IN) {
            effects.add(
                MatrixTransformation { presentationTimeUs ->
                    val matrix = Matrix()
                    if (presentationTimeUs < 420_000L) {
                        val tr = (presentationTimeUs / 420_000f).coerceIn(0f, 1f)
                        val s = 0.92f + 0.08f * tr
                        matrix.postScale(s, s)
                    }
                    matrix
                }
            )
        }

        // Aspect Ratio Framing & Target Resolution
        effects.add(
            Presentation.createForWidthAndHeight(
                targetWidth,
                targetHeight,
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            )
        )

        return effects
    }

    fun buildOverlayEffect(
        subtitles: List<SubtitleItem>,
        targetWidth: Int,
        targetHeight: Int
    ): OverlayEffect? {
        if (subtitles.isEmpty()) return null
        val overlay = SubtitleBitmapOverlay(subtitles, targetWidth, targetHeight)
        return OverlayEffect(listOf(overlay))
    }

    fun targetDimensions(aspectRatio: AspectRatioPreset, is1080p: Boolean): Pair<Int, Int> {
        return if (is1080p) {
            aspectRatio.width1080 to aspectRatio.height1080
        } else {
            aspectRatio.width720 to aspectRatio.height720
        }
    }
}
