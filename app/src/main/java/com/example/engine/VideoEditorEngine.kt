package com.example.engine

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.example.model.AudioTrackItem
import com.example.model.ExportResolution
import com.example.model.VideoProject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

sealed class ExportState {
    data object Idle : ExportState()
    data class Exporting(val progressPercent: Int, val stageLabel: String) : ExportState()
    data class Completed(
        val internalFilePath: String,
        val galleryUri: Uri?,
        val fileSizeBytes: Long
    ) : ExportState()
    data class Failed(val errorMessage: String) : ExportState()
}

@OptIn(UnstableApi::class)
class VideoEditorEngine(private val context: Context) {

    private var activeTransformer: Transformer? = null
    private var progressJob: Job? = null

    fun buildComposition(
        project: VideoProject,
        forExport: Boolean,
        resolutionOverride: ExportResolution? = null
    ): Composition {
        val is1080 = (resolutionOverride ?: project.exportResolution) == ExportResolution.RES_1080P
        val (width, height) = if (forExport) {
            Media3EffectsBuilder.targetDimensions(project.aspectRatio, is1080)
        } else {
            // Smooth 540p-equivalent preview dimensions to prevent OOM on multi-clip timelines
            when (project.aspectRatio) {
                com.example.model.AspectRatioPreset.PORTRAIT_9_16 -> 540 to 960
                com.example.model.AspectRatioPreset.LANDSCAPE_16_9 -> 960 to 540
                com.example.model.AspectRatioPreset.SQUARE_1_1 -> 640 to 640
            }
        }

        val editedVideoClips = project.clips.map { clip ->
            val mediaItem = MediaItem.Builder()
                .setUri(Uri.parse(clip.sourceUri))
                .setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(clip.trimStartMs.coerceAtLeast(0L))
                        .setEndPositionMs(clip.trimEndMs.coerceAtLeast(clip.trimStartMs + 100L))
                        .build()
                )
                .build()

            val audioProcessors = mutableListOf<AudioProcessor>()
            if (clip.volume != 1.0f) {
                audioProcessors.add(VolumeAudioProcessor(clip.volume))
            }

            val videoEffects = Media3EffectsBuilder.buildClipVideoEffects(clip, width, height).toMutableList()

            val speed = clip.speed.coerceIn(0.25f, 4.0f)
            if (speed != 1.0f) {
                val sonic = SonicAudioProcessor().apply { setSpeed(speed) }
                audioProcessors.add(sonic)
                videoEffects.add(0, SpeedChangeEffect(speed))
            }

            EditedMediaItem.Builder(mediaItem)
                .setDurationUs(clip.originalDurationMs * 1000L)
                .setRemoveAudio(clip.volume <= 0.01f)
                .setEffects(Effects(audioProcessors, videoEffects))
                .build()
        }

        val videoSequence = EditedMediaItemSequence.withAudioAndVideoFrom(editedVideoClips)
        val sequences = mutableListOf(videoSequence)

        // Add optional audio sequences (background music / voiceovers)
        project.audioTracks.forEachIndexed { idx, track ->
            val audioSeq = buildAudioSequence(track, project.totalDurationMs, idx)
            if (audioSeq != null) {
                sequences.add(audioSeq)
            }
        }

        val compositionBuilder = Composition.Builder(sequences)

        if (forExport && project.subtitles.isNotEmpty()) {
            val overlayEffect = Media3EffectsBuilder.buildOverlayEffect(project.subtitles, width, height)
            if (overlayEffect != null) {
                compositionBuilder.setEffects(Effects(emptyList(), listOf<Effect>(overlayEffect)))
            }
        }

        return compositionBuilder.build()
    }

    private fun buildAudioSequence(
        track: AudioTrackItem,
        projectDurationMs: Long,
        index: Int
    ): EditedMediaItemSequence? {
        if (track.volume <= 0.01f || projectDurationMs <= 0L) return null

        val items = mutableListOf<EditedMediaItem>()
        if (track.timelineOffsetMs > 200L) {
            val silenceFile = createSilenceWav(track.timelineOffsetMs, "silence_${track.id}_$index.wav")
            if (silenceFile != null) {
                val silenceMedia = MediaItem.fromUri(Uri.fromFile(silenceFile))
                items.add(
                    EditedMediaItem.Builder(silenceMedia)
                        .setDurationUs(track.timelineOffsetMs * 1000L)
                        .build()
                )
            }
        }

        val audioMedia = MediaItem.Builder()
            .setUri(Uri.parse(track.uri))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(track.trimStartMs.coerceAtLeast(0L))
                    .setEndPositionMs(track.trimEndMs.coerceAtLeast(track.trimStartMs + 200L))
                    .build()
            )
            .build()

        val processors = if (track.volume != 1.0f) {
            listOf<AudioProcessor>(VolumeAudioProcessor(track.volume))
        } else {
            emptyList()
        }

        items.add(
            EditedMediaItem.Builder(audioMedia)
                .setDurationUs(track.originalDurationMs * 1000L)
                .setEffects(Effects(processors, emptyList()))
                .build()
        )

        return EditedMediaItemSequence.withAudioFrom(items)
            .buildUpon()
            .setIsLooping(!track.isVoiceover)
            .build()
    }

    fun startExport(
        project: VideoProject,
        resolution: ExportResolution,
        scope: CoroutineScope,
        onStateChanged: (ExportState) -> Unit
    ) {
        if (project.clips.isEmpty()) {
            onStateChanged(ExportState.Failed("Add at least one video clip before exporting."))
            return
        }

        cancelExport()
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val safeName = project.title.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "goutam_edit" }
        val outFile = File(exportDir, "${safeName}_${System.currentTimeMillis()}.mp4")
        if (outFile.exists()) outFile.delete()

        val mainHandler = Handler(Looper.getMainLooper())
        mainHandler.post {
            try {
                onStateChanged(ExportState.Exporting(0, "Preparing timeline & effects..."))
                val composition = buildComposition(
                    project = project,
                    forExport = true,
                    resolutionOverride = resolution
                )

                val transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            progressJob?.cancel()
                            activeTransformer = null
                            scope.launch(Dispatchers.IO) {
                                val galleryUri = saveMp4ToMediaStore(outFile, "${safeName}_${System.currentTimeMillis()}.mp4")
                                withContext(Dispatchers.Main) {
                                    onStateChanged(
                                        ExportState.Completed(
                                            internalFilePath = outFile.absolutePath,
                                            galleryUri = galleryUri,
                                            fileSizeBytes = outFile.length()
                                        )
                                    )
                                }
                            }
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            progressJob?.cancel()
                            activeTransformer = null
                            outFile.delete()
                            val msg = buildFriendlyExportError(exportException)
                            onStateChanged(ExportState.Failed(msg))
                        }
                    })
                    .build()

                activeTransformer = transformer
                transformer.start(composition, outFile.absolutePath)

                val progressHolder = ProgressHolder()
                progressJob = scope.launch(Dispatchers.Main) {
                    while (isActive && activeTransformer === transformer) {
                        val state = transformer.getProgress(progressHolder)
                        if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val pct = progressHolder.progress.coerceIn(0, 99)
                            val label = when {
                                pct < 25 -> "Decoding & trimming clips..."
                                pct < 75 -> "Rendering effects & subtitles..."
                                else -> "Muxing clean MP4 audio & video..."
                            }
                            onStateChanged(ExportState.Exporting(pct, label))
                        }
                        delay(250L)
                    }
                }
            } catch (oom: OutOfMemoryError) {
                activeTransformer = null
                outFile.delete()
                onStateChanged(ExportState.Failed("Out of memory during export. Try 720p HD or shorter clips."))
            } catch (e: Exception) {
                activeTransformer = null
                outFile.delete()
                onStateChanged(ExportState.Failed(e.localizedMessage ?: "Export failed to start."))
            }
        }
    }

    fun cancelExport() {
        progressJob?.cancel()
        progressJob = null
        val t = activeTransformer
        activeTransformer = null
        if (t != null) {
            Handler(Looper.getMainLooper()).post {
                runCatching { t.cancel() }
            }
        }
    }

    private fun buildFriendlyExportError(ex: ExportException): String {
        val raw = ex.localizedMessage ?: "Video export failed."
        return when {
            raw.contains("memory", ignoreCase = true) || ex.cause is OutOfMemoryError ->
                "Insufficient memory for 1080p export. Try exporting at 720p HD."
            raw.contains("codec", ignoreCase = true) || raw.contains("encoder", ignoreCase = true) ->
                "Hardware encoder limit reached. Try 720p HD or remove overlapping audio tracks."
            else -> "Export error: $raw"
        }
    }

    private fun saveMp4ToMediaStore(sourceFile: File, fileName: String): Uri? {
        return runCatching {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/GoutamAIEditor")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            }
            val uri = resolver.insert(collection, values) ?: return null
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                    }
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            uri
        }.getOrNull()
    }

    private fun createSilenceWav(durationMs: Long, fileName: String): File? {
        return runCatching {
            val file = File(context.cacheDir, fileName)
            val sampleRate = 44100
            val channels = 1
            val bitsPerSample = 16
            val totalSamples = ((sampleRate * durationMs) / 1000L).toInt().coerceAtLeast(1)
            val dataSize = totalSamples * channels * (bitsPerSample / 8)
            val totalSize = 36 + dataSize

            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
            header.put("RIFF".toByteArray())
            header.putInt(totalSize)
            header.put("WAVE".toByteArray())
            header.put("fmt ".toByteArray())
            header.putInt(16)
            header.putShort(1)
            header.putShort(channels.toShort())
            header.putInt(sampleRate)
            header.putInt(sampleRate * channels * bitsPerSample / 8)
            header.putShort((channels * bitsPerSample / 8).toShort())
            header.putShort(bitsPerSample.toShort())
            header.put("data".toByteArray())
            header.putInt(dataSize)

            FileOutputStream(file).use { out ->
                out.write(header.array())
                val zeroBuf = ByteArray(16 * 1024)
                var remaining = dataSize
                while (remaining > 0) {
                    val toWrite = minOf(remaining, zeroBuf.size)
                    out.write(zeroBuf, 0, toWrite)
                    remaining -= toWrite
                }
            }
            file
        }.getOrNull()
    }
}
