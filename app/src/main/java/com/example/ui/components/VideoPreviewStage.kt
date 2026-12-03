package com.example.ui.components

import android.util.Log
import android.view.ViewGroup
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.engine.VideoEditorEngine
import com.example.model.CaptionAnimation
import com.example.model.CaptionFontStyle
import com.example.model.SubtitleItem
import com.example.model.VideoProject
import com.example.ui.screens.formatDurationShort
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.PlusJakartaSansFontFamily
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.delay

private const val TAG = "VideoPreviewStage"

@OptIn(UnstableApi::class)
@Composable
fun VideoPreviewStage(
    project: VideoProject,
    compositionVersion: Long,
    playheadMs: Long,
    isPlaying: Boolean,
    isImporting: Boolean,
    videoEngine: VideoEditorEngine,
    onPlayPauseToggle: () -> Unit,
    onSeek: (Long) -> Unit,
    onPlayerPositionUpdate: (Long) -> Unit,
    onSplitAtPlayhead: () -> Unit,
    onImportClipsClick: () -> Unit,
    onImportPhotosClick: () -> Unit,
    onRecordCameraClick: () -> Unit,
    onLoadSampleClipClick: () -> Unit,
    onSelectSubtitle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var playerError by remember { mutableStateOf<String?>(null) }

    val compositionPlayer = remember {
        CompositionPlayer.Builder(context).build()
    }

    DisposableEffect(compositionPlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    onPlayerPositionUpdate(0L)
                    compositionPlayer.pause()
                    compositionPlayer.seekTo(0L)
                    if (isPlaying) onPlayPauseToggle()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                Log.e(TAG, "CompositionPlayer error", error)
                playerError = error.localizedMessage ?: "Preview codec error"
            }
        }
        compositionPlayer.addListener(listener)
        onDispose {
            compositionPlayer.removeListener(listener)
            compositionPlayer.release()
        }
    }

    // Rebuild Composition when structural edits happen
    LaunchedEffect(compositionVersion, project.clips.isEmpty()) {
        playerError = null
        if (project.clips.isEmpty()) {
            compositionPlayer.stop()
            compositionPlayer.clearMediaItems()
            return@LaunchedEffect
        }
        try {
            val comp = videoEngine.buildComposition(project, forExport = false)
            val resumePos = playheadMs.coerceIn(0L, project.totalDurationMs.coerceAtLeast(0L))
            compositionPlayer.setComposition(comp)
            compositionPlayer.prepare()
            compositionPlayer.seekTo(resumePos)
            if (isPlaying) {
                compositionPlayer.play()
            } else {
                compositionPlayer.pause()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to prepare composition preview", e)
            playerError = e.localizedMessage ?: "Unable to preview this clip combination."
        }
    }

    // Sync play/pause state
    LaunchedEffect(isPlaying) {
        if (project.clips.isNotEmpty()) {
            if (isPlaying) {
                if (compositionPlayer.playbackState == Player.STATE_ENDED ||
                    playheadMs >= project.totalDurationMs - 80L
                ) {
                    compositionPlayer.seekTo(0L)
                }
                compositionPlayer.play()
            } else {
                compositionPlayer.pause()
            }
        }
    }

    // Sync external scrub seeks when paused (or jumped significantly)
    LaunchedEffect(playheadMs) {
        if (!isPlaying && project.clips.isNotEmpty()) {
            val diff = kotlin.math.abs(compositionPlayer.currentPosition - playheadMs)
            if (diff > 90L) {
                compositionPlayer.seekTo(playheadMs.coerceIn(0L, project.totalDurationMs))
            }
        }
    }

    // Poll current playback position smoothly while playing
    LaunchedEffect(isPlaying, project.totalDurationMs) {
        while (isPlaying) {
            val pos = compositionPlayer.currentPosition.coerceIn(0L, project.totalDurationMs)
            onPlayerPositionUpdate(pos)
            delay(50L)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(ObsidianBg),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Aspect-Ratio Viewport
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            if (project.clips.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(16.dp))
                        .background(StudioSurface)
                        .border(1.dp, StudioBorder, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(20.dp)
                    ) {
                        if (isImporting) {
                            CircularProgressIndicator(color = ElectricCyan)
                            Text("Importing video...", color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                        } else {
                            Text(
                                text = "Import Video, Photos, Record Camera, or Load 8s Sample Clip",
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = onImportClipsClick,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = ElectricCyan,
                                        contentColor = ObsidianBg
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.testTag("stage_import_video_button")
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Video", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = onImportPhotosClick,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                                ) {
                                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Photos")
                                }
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = onRecordCameraClick,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                                ) {
                                    Icon(Icons.Default.Videocam, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Camera")
                                }
                                OutlinedButton(
                                    onClick = onLoadSampleClipClick,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                                    modifier = Modifier.testTag("load_sample_clip_button")
                                ) {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("8s Sample Clip")
                                }
                            }
                        }
                    }
                }
            } else {
                val targetRatio = project.aspectRatio.ratioFloat
                val boxModifier = Modifier
                    .then(
                        if (maxWidth / maxHeight > targetRatio) {
                            Modifier.fillMaxHeight().aspectRatio(targetRatio)
                        } else {
                            Modifier.fillMaxWidth().aspectRatio(targetRatio)
                        }
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black)
                    .border(1.dp, StudioBorder, RoundedCornerShape(12.dp))

                Box(modifier = boxModifier) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                useController = false
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                player = compositionPlayer
                            }
                        },
                        update = { view ->
                            if (view.player !== compositionPlayer) {
                                view.player = compositionPlayer
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Live Animated Subtitle Overlay Layer
                    LiveSubtitleOverlayLayer(
                        subtitles = project.subtitles,
                        playheadMs = playheadMs,
                        onSelectSubtitle = onSelectSubtitle,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (isImporting) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(ObsidianBg.copy(alpha = 0.65f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = ElectricCyan)
                        }
                    }

                    playerError?.let { err ->
                        Surface(
                            color = ObsidianBg.copy(alpha = 0.86f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = "Preview warning: $err",
                                style = MaterialTheme.typography.labelMedium,
                                color = ElectricCyan,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        // Transport Controls Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatDurationShort(playheadMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan
                )
                Text(
                    text = " / ${formatDurationShort(project.totalDurationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = { onSeek((playheadMs - 1000L).coerceAtLeast(0L)) },
                    enabled = project.clips.isNotEmpty(),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FastRewind,
                        contentDescription = "Rewind 1 second",
                        tint = if (project.clips.isNotEmpty()) TextSecondary else TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(if (project.clips.isNotEmpty()) ElectricCyan else StudioSurfaceElevated)
                        .clickable(enabled = project.clips.isNotEmpty(), onClick = onPlayPauseToggle)
                        .testTag("play_pause_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = if (project.clips.isNotEmpty()) ObsidianBg else TextMuted,
                        modifier = Modifier.size(24.dp)
                    )
                }

                IconButton(
                    onClick = { onSeek((playheadMs + 1000L).coerceAtMost(project.totalDurationMs)) },
                    enabled = project.clips.isNotEmpty(),
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FastForward,
                        contentDescription = "Forward 1 second",
                        tint = if (project.clips.isNotEmpty()) TextSecondary else TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Surface(
                color = StudioSurfaceElevated,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = project.clips.isNotEmpty(), onClick = onSplitAtPlayhead)
                    .testTag("quick_split_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCut,
                        contentDescription = "Split clip at playhead",
                        tint = if (project.clips.isNotEmpty()) ElectricCyan else TextMuted,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Split",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (project.clips.isNotEmpty()) TextPrimary else TextMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveSubtitleOverlayLayer(
    subtitles: List<SubtitleItem>,
    playheadMs: Long,
    onSelectSubtitle: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val activeSubs = subtitles.filter { playheadMs in it.startMs..it.endMs }
    BoxWithConstraints(modifier = modifier) {
        val containerHeight = maxHeight
        activeSubs.forEach { sub ->
            val elapsed = (playheadMs - sub.startMs).coerceAtLeast(0L)
            val displayText = if (sub.animation == CaptionAnimation.TYPEWRITER) {
                val window = minOf(1200L, (sub.endMs - sub.startMs).coerceAtLeast(300L))
                val frac = (elapsed.toFloat() / window).coerceIn(0.05f, 1f)
                val count = (sub.text.length * frac).toInt().coerceIn(1, sub.text.length)
                sub.text.substring(0, count)
            } else {
                sub.text
            }

            val fontFamily = when (sub.fontStyle) {
                CaptionFontStyle.CLEAN_SANS -> PlusJakartaSansFontFamily
                CaptionFontStyle.STUDIO_BOLD -> PlusJakartaSansFontFamily
                CaptionFontStyle.MONO_CODE -> FontFamily.Monospace
            }

            val topOffset = (containerHeight * sub.verticalPosition.coerceIn(0.12f, 0.86f)) - 22.dp

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = topOffset, start = 16.dp, end = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = true,
                    enter = when (sub.animation) {
                        CaptionAnimation.POP_UP -> scaleIn(initialScale = 0.78f, animationSpec = tween(180)) + fadeIn(tween(150))
                        CaptionAnimation.SLIDE_UP -> slideInVertically(initialOffsetY = { it / 2 }, animationSpec = tween(200)) + fadeIn(tween(150))
                        else -> fadeIn(tween(100))
                    },
                    exit = fadeOut(tween(100))
                ) {
                    val glowBorder = if (sub.animation == CaptionAnimation.GLOW_HIGHLIGHT) {
                        Modifier.border(1.dp, ElectricCyan, RoundedCornerShape(10.dp))
                    } else Modifier

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(sub.bgColorHex.toInt()))
                            .then(glowBorder)
                            .clickable { onSelectSubtitle(sub.id) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = displayText,
                            color = Color(sub.colorHex.toInt()),
                            fontSize = (sub.fontSizeSp * 0.72f).sp,
                            fontFamily = fontFamily,
                            fontWeight = if (sub.fontStyle == CaptionFontStyle.CLEAN_SANS) FontWeight.Medium else FontWeight.Bold,
                            textAlign = TextAlign.Center,
                            modifier = if (sub.animation == CaptionAnimation.GLOW_HIGHLIGHT) {
                                Modifier.shadow(8.dp, ambientColor = ElectricCyan, spotColor = ElectricCyan)
                            } else Modifier
                        )
                    }
                }
            }
        }
    }
}
