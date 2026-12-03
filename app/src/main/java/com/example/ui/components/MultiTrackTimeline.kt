package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.model.AudioTrackItem
import com.example.model.FilterPreset
import com.example.model.SubtitleItem
import com.example.model.VideoClip
import com.example.model.VideoProject
import com.example.model.ZoomEffectType
import com.example.ui.theme.AiIndigo
import com.example.ui.theme.AiViolet
import com.example.ui.theme.CutCoral
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ExportGreen
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.StudioSurfaceHighlight
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.io.File
import kotlin.math.roundToInt

@Composable
fun MultiTrackTimeline(
    project: VideoProject,
    playheadMs: Long,
    selectedClipId: String?,
    selectedSubtitleId: String?,
    selectedAudioId: String?,
    onSeek: (Long) -> Unit,
    onSelectClip: (String) -> Unit,
    onMoveClip: (Int, Int) -> Unit,
    onSelectSubtitle: (String) -> Unit,
    onSelectAudio: (String) -> Unit,
    onAddClipClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pxPerSecond = 38.dp
    val density = LocalDensity.current
    val pxPerMs = with(density) { pxPerSecond.toPx() / 1000f }
    val totalMs = project.totalDurationMs.coerceAtLeast(3000L)
    val trackWidthDp = ((totalMs / 1000f) * 38f).coerceAtLeast(280f).dp
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioSurface)
            .border(width = 1.dp, color = StudioBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(scrollState)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(trackWidthDp + 96.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // 1. Time Ruler (tap or drag to scrub)
                    Box(
                        modifier = Modifier
                            .width(trackWidthDp)
                            .height(22.dp)
                            .pointerInput(totalMs, pxPerMs) {
                                detectTapGestures { offset ->
                                    val ms = (offset.x / pxPerMs).toLong().coerceIn(0L, project.totalDurationMs)
                                    onSeek(ms)
                                }
                            }
                            .pointerInput(totalMs, pxPerMs) {
                                detectDragGestures { change, _ ->
                                    change.consume()
                                    val ms = (change.position.x / pxPerMs).toLong().coerceIn(0L, project.totalDurationMs)
                                    onSeek(ms)
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val totalSeconds = (totalMs / 1000L).toInt() + 1
                            for (sec in 0..totalSeconds) {
                                val x = sec * 1000f * pxPerMs
                                if (x <= size.width) {
                                    val isMajor = sec % 2 == 0
                                    drawLine(
                                        color = if (isMajor) Color(0xFF8B97B8) else Color(0xFF3E4764),
                                        start = Offset(x, size.height - (if (isMajor) 10f else 5f)),
                                        end = Offset(x, size.height),
                                        strokeWidth = 2f
                                    )
                                }
                            }
                        }
                        val totalSeconds = (totalMs / 1000L).toInt()
                        for (sec in 0..totalSeconds step 2) {
                            Text(
                                text = "${sec}s",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = TextMuted,
                                modifier = Modifier.offset(x = (sec * 38f).dp, y = 0.dp)
                            )
                        }
                    }

                    // 2. Main Video Clips Track (with Drag-Reorder & Quick Reorder)
                    Row(
                        modifier = Modifier.height(54.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        project.clips.forEachIndexed { index, clip ->
                            val clipWidthDp = ((clip.effectiveDurationMs / 1000f) * 38f)
                                .coerceAtLeast(52f).dp
                            TimelineClipBlock(
                                clip = clip,
                                index = index,
                                totalClips = project.clips.size,
                                widthDp = clipWidthDp,
                                isSelected = clip.id == selectedClipId,
                                onSelect = { onSelectClip(clip.id) },
                                onMoveLeft = { if (index > 0) onMoveClip(index, index - 1) },
                                onMoveRight = { if (index < project.clips.lastIndex) onMoveClip(index, index + 1) },
                                onDragReorder = { deltaX ->
                                    if (deltaX > 65f && index < project.clips.lastIndex) {
                                        onMoveClip(index, index + 1)
                                    } else if (deltaX < -65f && index > 0) {
                                        onMoveClip(index, index - 1)
                                    }
                                }
                            )
                        }

                        // Add Clip (+) Button
                        Box(
                            modifier = Modifier
                                .size(width = 48.dp, height = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(StudioSurfaceElevated)
                                .border(1.dp, ElectricCyan.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                .clickable(onClick = onAddClipClick)
                                .testTag("timeline_add_clip_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add video clip",
                                tint = ElectricCyan,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    // 3. Subtitles Track
                    Box(
                        modifier = Modifier
                            .width(trackWidthDp)
                            .height(28.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(ObsidianBg.copy(alpha = 0.55f))
                    ) {
                        if (project.subtitles.isEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.Subtitles, contentDescription = null, tint = TextMuted, modifier = Modifier.size(13.dp))
                                Text("Subtitles / Captions track", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                            }
                        } else {
                            project.subtitles.forEach { sub ->
                                val startDp = ((sub.startMs / 1000f) * 38f).dp
                                val wDp = (((sub.endMs - sub.startMs) / 1000f) * 38f).coerceAtLeast(38f).dp
                                SubtitleTrackPill(
                                    subtitle = sub,
                                    isSelected = sub.id == selectedSubtitleId,
                                    onClick = { onSelectSubtitle(sub.id) },
                                    modifier = Modifier
                                        .offset(x = startDp)
                                        .width(wDp)
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }

                    // 4. Audio & Voiceover Track
                    Box(
                        modifier = Modifier
                            .width(trackWidthDp)
                            .height(30.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(ObsidianBg.copy(alpha = 0.55f))
                    ) {
                        if (project.audioTracks.isEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Default.MusicNote, contentDescription = null, tint = TextMuted, modifier = Modifier.size(13.dp))
                                Text("Background music & voiceover track", style = MaterialTheme.typography.labelMedium, color = TextMuted)
                            }
                        } else {
                            project.audioTracks.forEach { track ->
                                val startDp = ((track.timelineOffsetMs / 1000f) * 38f).dp
                                val wDp = ((track.effectiveDurationMs / 1000f) * 38f).coerceAtLeast(56f).dp
                                AudioTrackPill(
                                    track = track,
                                    isSelected = track.id == selectedAudioId,
                                    onClick = { onSelectAudio(track.id) },
                                    modifier = Modifier
                                        .offset(x = startDp)
                                        .width(wDp.coerceAtMost(trackWidthDp))
                                        .fillMaxHeight()
                                )
                            }
                        }
                    }
                }

                // Vertical Cyan Playhead Line
                val playheadOffsetPx = (playheadMs * pxPerMs).roundToInt()
                Box(
                    modifier = Modifier
                        .offset { IntOffset(playheadOffsetPx - 5, 0) }
                        .width(10.dp)
                        .height(152.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(ElectricCyan)
                    )
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .fillMaxHeight()
                            .background(ElectricCyan)
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineClipBlock(
    clip: VideoClip,
    index: Int,
    totalClips: Int,
    widthDp: androidx.compose.ui.unit.Dp,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    onDragReorder: (Float) -> Unit
) {
    var dragAccumulated by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = Modifier
            .width(widthDp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(8.dp))
            .background(StudioSurfaceHighlight)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) ElectricCyan else StudioBorder,
                shape = RoundedCornerShape(8.dp)
            )
            .pointerInput(clip.id, index) {
                detectDragGestures(
                    onDragStart = { dragAccumulated = 0f },
                    onDragEnd = {
                        onDragReorder(dragAccumulated)
                        dragAccumulated = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        dragAccumulated += dragAmount.x
                    }
                )
            }
            .clickable(onClick = onSelect)
            .testTag("timeline_clip_${clip.id}")
    ) {
        val thumb = clip.thumbnailPath?.let { File(it) }
        if (thumb != null && thumb.exists()) {
            AsyncImage(
                model = thumb,
                contentDescription = clip.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Scrim & info
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBg.copy(alpha = 0.45f))
                .padding(4.dp)
        ) {
            Text(
                text = "%.1fs".format(clip.effectiveDurationMs / 1000f),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                color = TextPrimary,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .clip(RoundedCornerShape(4.dp))
                    .background(ObsidianBg.copy(alpha = 0.72f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )

            if (clip.speed != 1.0f || clip.zoomEffect != ZoomEffectType.NONE || clip.filter != FilterPreset.NONE) {
                val badge = buildString {
                    if (clip.speed != 1.0f) append("${clip.speed}x ")
                    if (clip.zoomEffect != ZoomEffectType.NONE) append("Z ")
                    if (clip.filter != FilterPreset.NONE) append("FX")
                }.trim()
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                    color = ElectricCyan,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .clip(RoundedCornerShape(4.dp))
                        .background(ObsidianBg.copy(alpha = 0.78f))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }

            if (isSelected && totalClips > 1) {
                Row(
                    modifier = Modifier.align(Alignment.BottomEnd),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (index > 0) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(ObsidianBg.copy(alpha = 0.85f))
                                .clickable(onClick = onMoveLeft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                contentDescription = "Move clip left",
                                tint = ElectricCyan,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    if (index < totalClips - 1) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(ObsidianBg.copy(alpha = 0.85f))
                                .clickable(onClick = onMoveRight),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = "Move clip right",
                                tint = ElectricCyan,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SubtitleTrackPill(
    subtitle: SubtitleItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .padding(vertical = 2.dp, horizontal = 1.dp)
            .clip(RoundedCornerShape(5.dp))
            .clickable(onClick = onClick),
        color = if (isSelected) AiIndigo else AiViolet.copy(alpha = 0.45f),
        shape = RoundedCornerShape(5.dp),
        border = if (isSelected) androidx.compose.foundation.BorderStroke(1.dp, ElectricCyan) else null
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 6.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = subtitle.text,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun AudioTrackPill(
    track: AudioTrackItem,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (track.isVoiceover) CutCoral.copy(alpha = 0.35f) else ExportGreen.copy(alpha = 0.28f)
    val borderCol = if (isSelected) ElectricCyan else if (track.isVoiceover) CutCoral else ExportGreen

    Surface(
        modifier = modifier
            .padding(vertical = 2.dp, horizontal = 1.dp)
            .clip(RoundedCornerShape(5.dp))
            .clickable(onClick = onClick),
        color = bg,
        shape = RoundedCornerShape(5.dp),
        border = androidx.compose.foundation.BorderStroke(if (isSelected) 1.5.dp else 1.dp, borderCol)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (track.isVoiceover) Icons.Default.Mic else Icons.Default.GraphicEq,
                contentDescription = null,
                tint = TextPrimary,
                modifier = Modifier.size(12.dp)
            )
            Text(
                text = track.title,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
