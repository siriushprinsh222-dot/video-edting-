package com.example.data

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.AudioTrackItem
import com.example.model.VideoClip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

sealed class ImportResult<out T> {
    data class Success<T>(val value: T) : ImportResult<T>()
    data class Failure(val message: String) : ImportResult<Nothing>()
}

object MediaImportHelper {
    private val supportedVideoExtensions = setOf("mp4", "mov", "webm", "m4v", "mkv", "3gp")
    private val supportedAudioExtensions = setOf("mp3", "m4a", "aac", "wav", "ogg", "flac")

    suspend fun importVideoClip(
        context: Context,
        projectId: String,
        sourceUri: Uri
    ): ImportResult<VideoClip> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val displayName = queryDisplayName(context, sourceUri) ?: "clip_${System.currentTimeMillis()}.mp4"
            val mime = resolver.getType(sourceUri)?.lowercase().orEmpty()
            val ext = displayName.substringAfterLast('.', "").lowercase()

            if (mime.isNotEmpty() && !mime.startsWith("video/") && ext !in supportedVideoExtensions) {
                return@withContext ImportResult.Failure("Unsupported file type. Please choose MP4, MOV, or WebM video.")
            }

            val fileExt = when {
                ext in supportedVideoExtensions -> ext
                mime.contains("webm") -> "webm"
                mime.contains("quicktime") -> "mov"
                else -> "mp4"
            }

            val projectDir = File(context.filesDir, "projects/$projectId").apply { mkdirs() }
            val clipId = UUID.randomUUID().toString()
            val destFile = File(projectDir, "video_$clipId.$fileExt")

            val fileSize = queryFileSize(context, sourceUri)
            val usableSpace = projectDir.usableSpace
            val finalUriString: String

            if (fileSize > 0L && usableSpace < fileSize + 100L * 1024L * 1024L) {
                // Low internal storage: attempt persistable URI permission instead of copying
                runCatching {
                    resolver.takePersistableUriPermission(
                        sourceUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                finalUriString = sourceUri.toString()
            } else {
                resolver.openInputStream(sourceUri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                    }
                } ?: return@withContext ImportResult.Failure("Unable to read selected video file.")
                finalUriString = Uri.fromFile(destFile).toString()
            }

            val retriever = MediaMetadataRetriever()
            var durationMs = 0L
            var thumbPath: String? = null
            try {
                if (finalUriString.startsWith("file://")) {
                    retriever.setDataSource(destFile.absolutePath)
                } else {
                    retriever.setDataSource(context, sourceUri)
                }
                val durationStr = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                durationMs = durationStr?.toLongOrNull() ?: 0L

                val bitmap = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (bitmap != null) {
                    val thumbFile = File(projectDir, "thumb_$clipId.jpg")
                    val scaled = scaleBitmapDown(bitmap, 480)
                    FileOutputStream(thumbFile).use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                    }
                    if (scaled !== bitmap) scaled.recycle()
                    bitmap.recycle()
                    thumbPath = thumbFile.absolutePath
                }
            } finally {
                runCatching { retriever.release() }
            }

            if (durationMs <= 0L) {
                destFile.delete()
                return@withContext ImportResult.Failure("Could not read video duration. File may be corrupted or unsupported.")
            }

            ImportResult.Success(
                VideoClip(
                    id = clipId,
                    sourceUri = finalUriString,
                    displayName = displayName,
                    originalDurationMs = durationMs,
                    trimStartMs = 0L,
                    trimEndMs = durationMs,
                    thumbnailPath = thumbPath
                )
            )
        } catch (oom: OutOfMemoryError) {
            ImportResult.Failure("Video is too large for available memory. Try a shorter or compressed clip.")
        } catch (e: Exception) {
            ImportResult.Failure(e.localizedMessage ?: "Failed to import video.")
        }
    }

    suspend fun importAudioTrack(
        context: Context,
        projectId: String,
        sourceUri: Uri,
        timelineOffsetMs: Long
    ): ImportResult<AudioTrackItem> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val displayName = queryDisplayName(context, sourceUri) ?: "audio_${System.currentTimeMillis()}.mp3"
            val mime = resolver.getType(sourceUri)?.lowercase().orEmpty()
            val ext = displayName.substringAfterLast('.', "").lowercase()

            if (mime.isNotEmpty() && !mime.startsWith("audio/") && ext !in supportedAudioExtensions) {
                return@withContext ImportResult.Failure("Unsupported audio file. Please pick MP3, M4A, WAV, or AAC.")
            }

            val fileExt = if (ext in supportedAudioExtensions) ext else "m4a"
            val projectDir = File(context.filesDir, "projects/$projectId").apply { mkdirs() }
            val trackId = UUID.randomUUID().toString()
            val destFile = File(projectDir, "audio_$trackId.$fileExt")

            resolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                    }
                }
            } ?: return@withContext ImportResult.Failure("Unable to read selected audio file.")

            val retriever = MediaMetadataRetriever()
            var durationMs = 0L
            try {
                retriever.setDataSource(destFile.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
            } finally {
                runCatching { retriever.release() }
            }

            if (durationMs <= 0L) {
                destFile.delete()
                return@withContext ImportResult.Failure("Could not decode audio track duration.")
            }

            ImportResult.Success(
                AudioTrackItem(
                    id = trackId,
                    uri = Uri.fromFile(destFile).toString(),
                    title = displayName,
                    isVoiceover = false,
                    originalDurationMs = durationMs,
                    trimStartMs = 0L,
                    trimEndMs = durationMs,
                    timelineOffsetMs = timelineOffsetMs,
                    volume = 0.7f
                )
            )
        } catch (e: Exception) {
            ImportResult.Failure(e.localizedMessage ?: "Failed to import audio.")
        }
    }

    fun deleteProjectMediaFiles(context: Context, projectId: String) {
        runCatching {
            File(context.filesDir, "projects/$projectId").deleteRecursively()
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) cursor.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }

    private fun queryFileSize(context: Context, uri: Uri): Long {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (idx >= 0) cursor.getLong(idx) else -1L
                    } else -1L
                } ?: -1L
        }.getOrNull() ?: -1L
    }

    private fun scaleBitmapDown(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / maxOf(w, h)
        return Bitmap.createScaledBitmap(bitmap, (w * ratio).toInt().coerceAtLeast(1), (h * ratio).toInt().coerceAtLeast(1), true)
    }
}
