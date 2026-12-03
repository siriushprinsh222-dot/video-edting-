package com.example.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import com.example.model.VideoClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.log10
import kotlin.math.sqrt

sealed class SilenceRemovalResult {
    data class Success(
        val keptClips: List<VideoClip>,
        val removedSilenceMs: Long,
        val segmentCount: Int
    ) : SilenceRemovalResult()

    data class NoSilenceFound(val message: String) : SilenceRemovalResult()
    data class Error(val message: String) : SilenceRemovalResult()
}

object SilenceDetector {

    /**
     * Decodes audio from [clip] using MediaExtractor + MediaCodec in bounded chunks
     * and splits the clip into non-silent segments based on RMS dBFS energy.
     */
    suspend fun removeSilenceFromClip(
        context: Context,
        clip: VideoClip,
        thresholdDb: Double = -34.0,
        minSilenceMs: Long = 350L,
        paddingMs: Long = 160L,
        onProgress: (Float) -> Unit = {}
    ): SilenceRemovalResult = withContext(Dispatchers.Default) {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            setExtractorDataSource(context, extractor, clip.sourceUri)
            val audioTrackIdx = findTrackIndex(extractor, "audio/")
            if (audioTrackIdx < 0) {
                return@withContext SilenceRemovalResult.Error("Selected clip has no audio track to analyze.")
            }

            extractor.selectTrack(audioTrackIdx)
            val format = extractor.getTrackFormat(audioTrackIdx)
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: return@withContext SilenceRemovalResult.Error("Unknown audio codec format.")
            val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            val channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)

            val trimStartUs = clip.trimStartMs * 1000L
            val trimEndUs = clip.trimEndMs * 1000L
            val spanMs = (clip.trimEndMs - clip.trimStartMs).coerceAtLeast(1L)

            extractor.seekTo(trimStartUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val windowMs = 50L
            val windowSamples = ((sampleRate * channelCount * windowMs) / 1000L).toInt().coerceAtLeast(1)
            val windowEnergyList = mutableListOf<Pair<Long, Double>>() // (relativeMs, db)

            var sumSquares = 0.0
            var sampleCountInWindow = 0
            var currentWindowStartMs = clip.trimStartMs

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone && coroutineContext.isActive) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(5000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val readSize = extractor.readSampleData(inBuf, 0)
                            val sampleTimeUs = extractor.sampleTime
                            if (readSize < 0 || sampleTimeUs > trimEndUs) {
                                codec.queueInputBuffer(
                                    inIdx, 0, 0, 0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, readSize, sampleTimeUs, 0)
                                extractor.advance()
                            }
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 5000L)
                if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && bufferInfo.size > 0 && bufferInfo.presentationTimeUs >= trimStartUs) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        val relMs = (bufferInfo.presentationTimeUs / 1000L).coerceIn(clip.trimStartMs, clip.trimEndMs)
                        if (sampleCountInWindow == 0) {
                            currentWindowStartMs = relMs
                        }

                        while (shortBuf.hasRemaining()) {
                            val s = shortBuf.get().toDouble()
                            sumSquares += s * s
                            sampleCountInWindow++
                            if (sampleCountInWindow >= windowSamples) {
                                val rms = sqrt(sumSquares / sampleCountInWindow)
                                val db = if (rms > 1.0) 20.0 * log10(rms / 32768.0) else -90.0
                                windowEnergyList.add(currentWindowStartMs to db)
                                sumSquares = 0.0
                                sampleCountInWindow = 0
                                currentWindowStartMs = (currentWindowStartMs + windowMs).coerceAtMost(clip.trimEndMs)
                            }
                        }

                        val pct = ((relMs - clip.trimStartMs).toFloat() / spanMs).coerceIn(0f, 1f)
                        onProgress(pct)
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }

            if (sampleCountInWindow > 0) {
                val rms = sqrt(sumSquares / sampleCountInWindow)
                val db = if (rms > 1.0) 20.0 * log10(rms / 32768.0) else -90.0
                windowEnergyList.add(currentWindowStartMs to db)
            }

            if (windowEnergyList.isEmpty()) {
                return@withContext SilenceRemovalResult.Error("Unable to decode audio energy from clip.")
            }

            // Build speech intervals
            val activeRanges = mutableListOf<LongRange>()
            var segStart: Long? = null
            for ((timeMs, db) in windowEnergyList) {
                if (db >= thresholdDb) {
                    if (segStart == null) segStart = timeMs
                } else {
                    if (segStart != null) {
                        activeRanges.add(segStart..(timeMs + windowMs))
                        segStart = null
                    }
                }
            }
            if (segStart != null) {
                activeRanges.add(segStart..clip.trimEndMs)
            }

            if (activeRanges.isEmpty()) {
                return@withContext SilenceRemovalResult.NoSilenceFound(
                    "Entire clip is below the audio threshold (${thresholdDb.toInt()} dB). No speech segments detected."
                )
            }

            // Pad and merge gaps smaller than minSilenceMs
            val padded = activeRanges.map { range ->
                val s = (range.first - paddingMs).coerceAtLeast(clip.trimStartMs)
                val e = (range.last + paddingMs).coerceAtMost(clip.trimEndMs)
                s..e
            }

            val merged = mutableListOf<LongRange>()
            for (r in padded) {
                val last = merged.lastOrNull()
                if (last == null) {
                    merged.add(r)
                } else if (r.first - last.last <= minSilenceMs) {
                    merged[merged.lastIndex] = last.first..maxOf(last.last, r.last)
                } else {
                    merged.add(r)
                }
            }

            val finalSegments = merged.filter { (it.last - it.first) >= 280L }
            if (finalSegments.isEmpty()) {
                return@withContext SilenceRemovalResult.NoSilenceFound("No distinct pauses found to trim.")
            }

            val totalKeptSourceMs = finalSegments.sumOf { it.last - it.first }
            val removedMs = (clip.trimmedSourceDurationMs - totalKeptSourceMs).coerceAtLeast(0L)

            if (removedMs < 300L && finalSegments.size == 1) {
                return@withContext SilenceRemovalResult.NoSilenceFound("Clip already has minimal silence (< 0.3s).")
            }

            val newClips = finalSegments.mapIndexed { idx, range ->
                clip.copy(
                    id = if (idx == 0) clip.id else java.util.UUID.randomUUID().toString(),
                    displayName = if (finalSegments.size > 1) "${clip.displayName} #${idx + 1}" else clip.displayName,
                    trimStartMs = range.first,
                    trimEndMs = range.last
                )
            }

            SilenceRemovalResult.Success(
                keptClips = newClips,
                removedSilenceMs = removedMs,
                segmentCount = newClips.size
            )
        } catch (oom: OutOfMemoryError) {
            SilenceRemovalResult.Error("Insufficient memory while analyzing audio.")
        } catch (e: Exception) {
            SilenceRemovalResult.Error(e.localizedMessage ?: "Audio analysis failed.")
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /**
     * Remuxes just the audio track from the first clip into a compact .m4a file (< 15MB)
     * so Gemini AI can transcribe speech cleanly without uploading huge 4K video bytes.
     */
    suspend fun extractCompactAudioForAi(
        context: Context,
        clip: VideoClip,
        maxDurationMs: Long = 120_000L
    ): File? = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        val outFile = File(context.cacheDir, "ai_audio_${System.currentTimeMillis()}.m4a")
        try {
            setExtractorDataSource(context, extractor, clip.sourceUri)
            val audioTrackIdx = findTrackIndex(extractor, "audio/")
            if (audioTrackIdx < 0) return@withContext null

            extractor.selectTrack(audioTrackIdx)
            val format = extractor.getTrackFormat(audioTrackIdx)
            val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
            // MediaMuxer MP4 container supports AAC/MP4A cleanly
            if (!mime.contains("mp4a") && !mime.contains("aac")) {
                return@withContext null
            }

            val startUs = clip.trimStartMs * 1000L
            val endUs = minOf(clip.trimEndMs, clip.trimStartMs + maxDurationMs) * 1000L
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val outTrack = muxer.addTrack(format)
            muxer.start()

            val buffer = ByteBuffer.allocate(256 * 1024)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val pts = extractor.sampleTime
                if (pts > endUs) break
                if (pts >= startUs) {
                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = (pts - startUs).coerceAtLeast(0L)
                    info.flags = extractor.sampleFlags
                    muxer.writeSampleData(outTrack, buffer, info)
                }
                extractor.advance()
                if (outFile.length() > 15_000_000L) break
            }
            muxer.stop()
            if (outFile.length() > 0L) outFile else null
        } catch (_: Exception) {
            outFile.delete()
            null
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun setExtractorDataSource(context: Context, extractor: MediaExtractor, uriStr: String) {
        val uri = Uri.parse(uriStr)
        if (uri.scheme == "file" && uri.path != null) {
            extractor.setDataSource(uri.path!!)
        } else {
            extractor.setDataSource(context, uri, null)
        }
    }

    private fun findTrackIndex(extractor: MediaExtractor, mimePrefix: String): Int {
        for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith(mimePrefix)) return i
        }
        return -1
    }
}
