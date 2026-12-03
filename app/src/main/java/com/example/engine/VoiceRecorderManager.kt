package com.example.engine

import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import com.example.model.AudioTrackItem
import java.io.File
import java.util.UUID

class VoiceRecorderManager(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var startTimeMs: Long = 0L

    var isRecording: Boolean = false
        private set

    fun startRecording(projectId: String): Result<Unit> {
        return try {
            stopInternal()
            val dir = File(context.filesDir, "projects/$projectId").apply { mkdirs() }
            val file = File(dir, "voiceover_${UUID.randomUUID()}.m4a")
            currentFile = file

            val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            rec.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(44100)
                setAudioEncodingBitRate(128000)
                setOutputFile(file.absolutePath)
                prepare()
                start()
            }
            recorder = rec
            startTimeMs = System.currentTimeMillis()
            isRecording = true
            Result.success(Unit)
        } catch (e: Exception) {
            currentFile?.delete()
            currentFile = null
            isRecording = false
            Result.failure(e)
        }
    }

    fun maxAmplitudeNormalized(): Float {
        return runCatching {
            val amp = recorder?.maxAmplitude ?: 0
            (amp / 32767f).coerceIn(0f, 1f)
        }.getOrDefault(0f)
    }

    fun elapsedMs(): Long {
        return if (isRecording) (System.currentTimeMillis() - startTimeMs).coerceAtLeast(0L) else 0L
    }

    fun stopRecording(timelineOffsetMs: Long, index: Int): Result<AudioTrackItem> {
        val file = currentFile
        isRecording = false
        return try {
            recorder?.apply {
                stop()
                release()
            }
            recorder = null
            if (file == null || !file.exists() || file.length() == 0L) {
                return Result.failure(IllegalStateException("Recorded voiceover file is empty."))
            }

            val retriever = MediaMetadataRetriever()
            val durationMs = try {
                retriever.setDataSource(file.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: elapsedMs().coerceAtLeast(500L)
            } finally {
                runCatching { retriever.release() }
            }

            Result.success(
                AudioTrackItem(
                    uri = Uri.fromFile(file).toString(),
                    title = "Voiceover #$index",
                    isVoiceover = true,
                    originalDurationMs = durationMs,
                    trimStartMs = 0L,
                    trimEndMs = durationMs,
                    timelineOffsetMs = timelineOffsetMs,
                    volume = 1.0f
                )
            )
        } catch (e: Exception) {
            file?.delete()
            Result.failure(e)
        } finally {
            currentFile = null
        }
    }

    fun cancelRecording() {
        stopInternal()
        currentFile?.delete()
        currentFile = null
    }

    private fun stopInternal() {
        isRecording = false
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
    }
}
