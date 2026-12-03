package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.view.Surface
import com.example.model.AudioTrackItem
import com.example.model.VideoClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import kotlin.math.PI
import kotlin.math.sin

enum class BuiltInMusicPreset(val title: String, val bpm: Int, val baseFreqHz: Double) {
    LOFI_CHILL("Lo-Fi Chill Beat", 82, 220.0),
    UPBEAT_REEL("Upbeat Reel Pulse", 118, 293.66),
    AMBIENT_CINEMA("Cinematic Pad", 70, 174.61)
}

object BuiltInMediaGenerator {

    /**
     * Generates a real 8-second 720x1280 H.264 + AAC MP4 clip with animated graphics
     * and an intentional 1.6s silent pause in the middle so silence-removal & AI tools
     * work immediately out of the box even on an empty emulator.
     */
    suspend fun createSampleVideoClip(
        context: Context,
        projectId: String
    ): Result<VideoClip> = withContext(Dispatchers.Default) {
        val width = 720
        val height = 1280
        val fps = 24
        val durationSec = 8
        val totalFrames = fps * durationSec
        val clipId = UUID.randomUUID().toString()
        val projectDir = File(context.filesDir, "projects/$projectId").apply { mkdirs() }
        val outFile = File(projectDir, "sample_$clipId.mp4")
        val thumbFile = File(projectDir, "thumb_$clipId.jpg")

        encodeFramesAndAudioToMp4(
            outFile = outFile,
            thumbFile = thumbFile,
            width = width,
            height = height,
            fps = fps,
            totalFrames = totalFrames,
            includeAudioWithPause = true
        ) { canvas, frameIdx ->
            val progress = frameIdx.toFloat() / totalFrames
            val sec = frameIdx / fps.toFloat()

            val grad = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(
                    Color.rgb(12, 16, 32),
                    Color.rgb(20, (35 + 45 * progress).toInt(), 75),
                    Color.rgb(9, 11, 18)
                ),
                null,
                Shader.TileMode.CLAMP
            )
            val bgPaint = Paint().apply { shader = grad }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

            // Animated glowing orb
            val orbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(120, 0, 229, 255)
            }
            val cx = width * (0.25f + 0.5f * ((sin(sec * 1.4f) + 1f) / 2f))
            val cy = height * (0.38f + 0.14f * sin(sec * 0.9f))
            canvas.drawCircle(cx, cy, 140f, orbPaint)

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 52f
                textAlign = Paint.Align.CENTER
                isFakeBoldText = true
            }
            val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(0, 229, 255)
                textSize = 32f
                textAlign = Paint.Align.CENTER
            }

            val phaseLabel = when {
                sec < 3.0f -> "Part 1: Intro Beat"
                sec < 4.6f -> "(Silent Pause — Try Auto Cut!)"
                else -> "Part 2: Reel Finale"
            }

            canvas.drawText("GOUTAM AI STUDIO", width / 2f, height * 0.44f, titlePaint)
            canvas.drawText(phaseLabel, width / 2f, height * 0.51f, subPaint)
            canvas.drawText("%.1fs / %ds".format(sec, durationSec), width / 2f, height * 0.58f, titlePaint.apply { textSize = 36f })
        }.map {
            VideoClip(
                id = clipId,
                sourceUri = Uri.fromFile(outFile).toString(),
                displayName = "Sample Studio Clip (8s)",
                originalDurationMs = (durationSec * 1000L),
                trimStartMs = 0L,
                trimEndMs = (durationSec * 1000L),
                thumbnailPath = thumbFile.absolutePath
            )
        }
    }

    /**
     * Converts a user-picked image into a real 5-second MP4 clip so photos can be edited,
     * trimmed, zoomed, filtered, and exported like regular video clips.
     */
    suspend fun convertImageToVideoClip(
        context: Context,
        projectId: String,
        imageUri: Uri,
        durationSeconds: Int = 5
    ): Result<VideoClip> = withContext(Dispatchers.Default) {
        val rawBitmap = context.contentResolver.openInputStream(imageUri)?.use { input ->
            BitmapFactory.decodeStream(input)
        } ?: return@withContext Result.failure(IllegalStateException("Could not decode selected image."))

        try {
            val targetW = 720
            val targetH = 1280
            val fps = 24
            val totalFrames = fps * durationSeconds
            val clipId = UUID.randomUUID().toString()
            val projectDir = File(context.filesDir, "projects/$projectId").apply { mkdirs() }
            val outFile = File(projectDir, "photo_$clipId.mp4")
            val thumbFile = File(projectDir, "thumb_$clipId.jpg")

            val srcRatio = rawBitmap.width.toFloat() / rawBitmap.height.coerceAtLeast(1)
            val dstRatio = targetW.toFloat() / targetH
            val drawW: Int
            val drawH: Int
            if (srcRatio > dstRatio) {
                drawW = targetW
                drawH = (targetW / srcRatio).toInt().coerceAtLeast(1)
            } else {
                drawH = targetH
                drawW = (targetH * srcRatio).toInt().coerceAtLeast(1)
            }
            val scaled = Bitmap.createScaledBitmap(rawBitmap, drawW, drawH, true)
            val left = (targetW - drawW) / 2f
            val top = (targetH - drawH) / 2f

            val res = encodeFramesAndAudioToMp4(
                outFile = outFile,
                thumbFile = thumbFile,
                width = targetW,
                height = targetH,
                fps = fps,
                totalFrames = totalFrames,
                includeAudioWithPause = false
            ) { canvas, _ ->
                canvas.drawColor(Color.BLACK)
                canvas.drawBitmap(scaled, left, top, null)
            }
            scaled.recycle()

            res.map {
                VideoClip(
                    id = clipId,
                    sourceUri = Uri.fromFile(outFile).toString(),
                    displayName = "Photo Clip (${durationSeconds}s)",
                    originalDurationMs = durationSeconds * 1000L,
                    trimStartMs = 0L,
                    trimEndMs = durationSeconds * 1000L,
                    thumbnailPath = thumbFile.absolutePath
                )
            }
        } finally {
            rawBitmap.recycle()
        }
    }

    /**
     * Synthesizes a clean royalty-free musical WAV loop in project storage so users can
     * mix background music immediately even without local MP3 files.
     */
    suspend fun createBuiltInMusicTrack(
        context: Context,
        projectId: String,
        preset: BuiltInMusicPreset
    ): Result<AudioTrackItem> = withContext(Dispatchers.IO) {
        runCatching {
            val sampleRate = 44100
            val durationSec = 12
            val totalSamples = sampleRate * durationSec
            val projectDir = File(context.filesDir, "projects/$projectId").apply { mkdirs() }
            val trackId = UUID.randomUUID().toString()
            val outFile = File(projectDir, "music_$trackId.wav")

            val dataSize = totalSamples * 2
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray())
            header.putInt(36 + dataSize)
            header.put("WAVE".toByteArray())
            header.put("fmt ".toByteArray())
            header.putInt(16)
            header.putShort(1)
            header.putShort(1)
            header.putInt(sampleRate)
            header.putInt(sampleRate * 2)
            header.putShort(2)
            header.putShort(16)
            header.put("data".toByteArray())
            header.putInt(dataSize)

            val beatSamples = (sampleRate * 60.0 / preset.bpm).toInt().coerceAtLeast(1)
            val chordMultipliers = doubleArrayOf(1.0, 1.25, 1.5, 1.875)

            FileOutputStream(outFile).use { out ->
                out.write(header.array())
                val chunk = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until totalSamples) {
                    val t = i.toDouble() / sampleRate
                    val barStep = (i / (beatSamples * 2)) % chordMultipliers.size
                    val freq = preset.baseFreqHz * chordMultipliers[barStep]
                    val beatPos = (i % beatSamples).toDouble() / beatSamples
                    val kickEnv = if (beatPos < 0.14) (1.0 - beatPos / 0.14) else 0.0
                    val kick = sin(2.0 * PI * (110.0 - 60.0 * beatPos) * t) * kickEnv * 0.45
                    val pad = (sin(2.0 * PI * freq * t) + 0.5 * sin(2.0 * PI * freq * 1.5 * t)) * 0.25
                    val sample = ((kick + pad) * 14000.0).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    chunk.putShort(sample.toShort())
                    if (!chunk.hasRemaining()) {
                        out.write(chunk.array())
                        chunk.clear()
                    }
                }
                if (chunk.position() > 0) {
                    out.write(chunk.array(), 0, chunk.position())
                }
            }

            AudioTrackItem(
                id = trackId,
                uri = Uri.fromFile(outFile).toString(),
                title = preset.title,
                isVoiceover = false,
                originalDurationMs = durationSec * 1000L,
                trimStartMs = 0L,
                trimEndMs = durationSec * 1000L,
                timelineOffsetMs = 0L,
                volume = 0.55f
            )
        }
    }

    private fun encodeFramesAndAudioToMp4(
        outFile: File,
        thumbFile: File,
        width: Int,
        height: Int,
        fps: Int,
        totalFrames: Int,
        includeAudioWithPause: Boolean,
        drawFrame: (Canvas, Int) -> Unit
    ): Result<Unit> {
        var videoCodec: MediaCodec? = null
        var audioCodec: MediaCodec? = null
        var inputSurface: Surface? = null
        var muxer: MediaMuxer? = null

        return try {
            val videoFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, 2_500_000)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            videoCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                configure(videoFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            inputSurface = videoCodec.createInputSurface()
            videoCodec.start()

            val sampleRate = 44100
            val audioFormat = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            audioCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(audioFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val videoBuffers = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()
            var outputVideoFormat: MediaFormat? = null
            val vInfo = MediaCodec.BufferInfo()

            // Encode all video frames first into buffer list
            for (frame in 0 until totalFrames) {
                val canvas = inputSurface.lockCanvas(null)
                try {
                    drawFrame(canvas, frame)
                } finally {
                    inputSurface.unlockCanvasAndPost(canvas)
                }
                drainEncoder(videoCodec, vInfo, videoBuffers) { fmt -> outputVideoFormat = fmt }
            }
            videoCodec.signalEndOfInputStream()
            drainEncoder(videoCodec, vInfo, videoBuffers, waitForEos = true) { fmt -> outputVideoFormat = fmt }

            // Encode audio samples
            val audioBuffers = mutableListOf<Pair<ByteArray, MediaCodec.BufferInfo>>()
            var outputAudioFormat: MediaFormat? = null
            val aInfo = MediaCodec.BufferInfo()

            val totalAudioSamples = (totalFrames * sampleRate) / fps
            var sampleCursor = 0
            val chunkSamples = 1024
            var audioEosSent = false

            while (!audioEosSent || outputAudioFormat == null || audioBuffers.isEmpty()) {
                if (!audioEosSent) {
                    val inIdx = audioCodec.dequeueInputBuffer(5000L)
                    if (inIdx >= 0) {
                        val inBuf = audioCodec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            inBuf.clear()
                            if (sampleCursor >= totalAudioSamples) {
                                audioCodec.queueInputBuffer(
                                    inIdx, 0, 0,
                                    (sampleCursor * 1_000_000L) / sampleRate,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                audioEosSent = true
                            } else {
                                val count = minOf(chunkSamples, totalAudioSamples - sampleCursor)
                                val shortBuf = inBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                                for (k in 0 until count) {
                                    val idx = sampleCursor + k
                                    val sec = idx.toDouble() / sampleRate
                                    val sampleVal: Short = if (includeAudioWithPause) {
                                        if (sec in 3.0..4.6) {
                                            0
                                        } else {
                                            val tone = sin(2.0 * PI * 330.0 * sec) * 0.4 + sin(2.0 * PI * 440.0 * sec) * 0.25
                                            (tone * 12000.0).toInt().toShort()
                                        }
                                    } else {
                                        0
                                    }
                                    shortBuf.put(sampleVal)
                                }
                                val ptsUs = (sampleCursor * 1_000_000L) / sampleRate
                                audioCodec.queueInputBuffer(inIdx, 0, count * 2, ptsUs, 0)
                                sampleCursor += count
                            }
                        }
                    }
                }
                val eosReached = drainEncoder(audioCodec, aInfo, audioBuffers) { fmt -> outputAudioFormat = fmt }
                if (audioEosSent && eosReached) break
            }

            val vFmt = outputVideoFormat ?: return Result.failure(IllegalStateException("Video encoder format missing."))
            val aFmt = outputAudioFormat ?: return Result.failure(IllegalStateException("Audio encoder format missing."))
            val vTrack = muxer.addTrack(vFmt)
            val aTrack = muxer.addTrack(aFmt)
            muxer.start()

            for ((bytes, info) in videoBuffers) {
                muxer.writeSampleData(vTrack, ByteBuffer.wrap(bytes), info)
            }
            for ((bytes, info) in audioBuffers) {
                muxer.writeSampleData(aTrack, ByteBuffer.wrap(bytes), info)
            }
            muxer.stop()

            // Save first frame thumbnail cleanly
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(outFile.absolutePath)
                retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { bmp ->
                    val scaled = Bitmap.createScaledBitmap(bmp, 360, (360 * height) / width, true)
                    FileOutputStream(thumbFile).use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    }
                    if (scaled !== bmp) scaled.recycle()
                    bmp.recycle()
                }
            } finally {
                runCatching { retriever.release() }
            }

            Result.success(Unit)
        } catch (e: Exception) {
            outFile.delete()
            Result.failure(e)
        } finally {
            runCatching { inputSurface?.release() }
            runCatching { videoCodec?.stop(); videoCodec?.release() }
            runCatching { audioCodec?.stop(); audioCodec?.release() }
            runCatching { muxer?.release() }
        }
    }

    private fun drainEncoder(
        codec: MediaCodec,
        info: MediaCodec.BufferInfo,
        sink: MutableList<Pair<ByteArray, MediaCodec.BufferInfo>>,
        waitForEos: Boolean = false,
        onFormatChanged: (MediaFormat) -> Unit
    ): Boolean {
        while (true) {
            val idx = codec.dequeueOutputBuffer(info, if (waitForEos) 10_000L else 0L)
            when {
                idx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                    if (!waitForEos) return false
                }
                idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    onFormatChanged(codec.outputFormat)
                }
                idx >= 0 -> {
                    val buf = codec.getOutputBuffer(idx)
                    if (buf != null && info.size > 0 && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        val bytes = ByteArray(info.size)
                        buf.get(bytes)
                        val copyInfo = MediaCodec.BufferInfo().apply {
                            set(0, info.size, info.presentationTimeUs, info.flags)
                        }
                        sink.add(bytes to copyInfo)
                    }
                    codec.releaseOutputBuffer(idx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        return true
                    }
                }
            }
        }
    }
}
