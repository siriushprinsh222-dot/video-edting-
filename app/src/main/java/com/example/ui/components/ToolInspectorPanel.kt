package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.engine.BuiltInMusicPreset
import com.example.model.AspectRatioPreset
import com.example.model.AudioTrackItem
import com.example.model.CaptionAnimation
import com.example.model.CaptionFontStyle
import com.example.model.FilterPreset
import com.example.model.SubtitleItem
import com.example.model.SubtitleLanguage
import com.example.model.TransitionType
import com.example.model.VideoClip
import com.example.model.VideoProject
import com.example.model.ZoomEffectType
import com.example.ui.screens.formatDurationShort
import com.example.ui.theme.AiIndigo
import com.example.ui.theme.CutCoral
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ExportGreen
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioBorder
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.AiTaskState
import com.example.viewmodel.EditorToolTab

@Composable
fun ToolInspectorPanel(
    activeTool: EditorToolTab,
    project: VideoProject,
    selectedClip: VideoClip?,
    selectedSubtitle: SubtitleItem?,
    selectedAudio: AudioTrackItem?,
    aiTaskState: AiTaskState,
    aiReferenceBitmap: Bitmap?,
    aiReferenceLabel: String?,
    isRecordingVoiceover: Boolean,
    voiceAmplitude: Float,
    voiceElapsedMs: Long,
    onRunAiCommand: (String) -> Unit,
    onRemoveSilence: () -> Unit,
    onAttachReferenceImage: () -> Unit,
    onAttachReferenceVideo: () -> Unit,
    onClearReference: () -> Unit,
    onOpenFullAiSheet: () -> Unit,
    onDismissAiStatus: () -> Unit,
    onSplitClip: () -> Unit,
    onDuplicateClip: (String) -> Unit,
    onDeleteClip: (String) -> Unit,
    onTrimClip: (String, Long, Long) -> Unit,
    onSpeedClip: (String, Float) -> Unit,
    onZoomClip: (String, ZoomEffectType) -> Unit,
    onTransitionClip: (String, TransitionType) -> Unit,
    onToneClip: (String, Float, Float) -> Unit,
    onFilterClip: (String, FilterPreset) -> Unit,
    onVideoVolumeClip: (String, Float) -> Unit,
    onAddManualSubtitle: (String, SubtitleLanguage) -> Unit,
    onGenerateAiSubtitles: (SubtitleLanguage) -> Unit,
    onUpdateSubtitle: (SubtitleItem) -> Unit,
    onDeleteSubtitle: (String) -> Unit,
    onImportMusicClick: () -> Unit,
    onAddBuiltInMusic: (BuiltInMusicPreset) -> Unit,
    onUpdateAudioVolume: (String, Float) -> Unit,
    onTrimAudio: (String, Long, Long) -> Unit,
    onDeleteAudio: (String) -> Unit,
    onStartVoiceover: () -> Unit,
    onStopVoiceover: () -> Unit,
    onSelectAspectRatio: (AspectRatioPreset) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = StudioSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(186.dp)
                .verticalScroll(rememberScrollState())
        ) {
            when (activeTool) {
                EditorToolTab.AI_COMMAND -> {
                    AiCommandInspector(
                        aiTaskState = aiTaskState,
                        referenceBitmap = aiReferenceBitmap,
                        referenceLabel = aiReferenceLabel,
                        onRunCommand = onRunAiCommand,
                        onRemoveSilenceDirect = onRemoveSilence,
                        onAttachReferenceImage = onAttachReferenceImage,
                        onAttachReferenceVideo = onAttachReferenceVideo,
                        onClearReference = onClearReference,
                        onOpenFullSheet = onOpenFullAiSheet,
                        onDismissStatus = onDismissAiStatus
                    )
                }

                EditorToolTab.EDIT_TRIM -> {
                    EditClipInspector(
                        clip = selectedClip,
                        onSplitClip = onSplitClip,
                        onDuplicateClip = onDuplicateClip,
                        onDeleteClip = onDeleteClip,
                        onTrimClip = onTrimClip
                    )
                }

                EditorToolTab.TEXT_SUBTITLES -> {
                    SubtitlesInspector(
                        project = project,
                        selectedSubtitle = selectedSubtitle,
                        onAddManualSubtitle = onAddManualSubtitle,
                        onGenerateAiSubtitles = onGenerateAiSubtitles,
                        onUpdateSubtitle = onUpdateSubtitle,
                        onDeleteSubtitle = onDeleteSubtitle
                    )
                }

                EditorToolTab.EFFECTS -> {
                    EffectsInspector(
                        clip = selectedClip,
                        onSpeedClip = onSpeedClip,
                        onZoomClip = onZoomClip,
                        onTransitionClip = onTransitionClip,
                        onToneClip = onToneClip
                    )
                }

                EditorToolTab.FILTERS -> {
                    FiltersInspector(
                        clip = selectedClip,
                        onFilterClip = onFilterClip
                    )
                }

                EditorToolTab.AUDIO -> {
                    AudioInspector(
                        selectedClip = selectedClip,
                        selectedAudio = selectedAudio,
                        onVideoVolumeClip = onVideoVolumeClip,
                        onImportMusicClick = onImportMusicClick,
                        onAddBuiltInMusic = onAddBuiltInMusic,
                        onUpdateAudioVolume = onUpdateAudioVolume,
                        onTrimAudio = onTrimAudio,
                        onDeleteAudio = onDeleteAudio
                    )
                }

                EditorToolTab.VOICEOVER -> {
                    VoiceoverInspector(
                        isRecording = isRecordingVoiceover,
                        amplitude = voiceAmplitude,
                        elapsedMs = voiceElapsedMs,
                        onStart = onStartVoiceover,
                        onStop = onStopVoiceover
                    )
                }

                EditorToolTab.CANVAS -> {
                    CanvasRatioInspector(
                        currentRatio = project.aspectRatio,
                        onSelectRatio = onSelectAspectRatio
                    )
                }
            }
        }
    }
}

@Composable
fun BottomToolDock(
    activeTool: EditorToolTab,
    onSelectTool: (EditorToolTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        color = ObsidianBg,
        border = BorderStroke(1.dp, StudioBorder)
    ) {
        LazyRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(EditorToolTab.entries) { tab ->
                val selected = tab == activeTool
                val icon: ImageVector = when (tab) {
                    EditorToolTab.AI_COMMAND -> Icons.Default.AutoAwesome
                    EditorToolTab.EDIT_TRIM -> Icons.Default.ContentCut
                    EditorToolTab.TEXT_SUBTITLES -> Icons.Default.Subtitles
                    EditorToolTab.EFFECTS -> Icons.Default.AutoFixHigh
                    EditorToolTab.FILTERS -> Icons.Default.FilterVintage
                    EditorToolTab.AUDIO -> Icons.Default.MusicNote
                    EditorToolTab.VOICEOVER -> Icons.Default.Mic
                    EditorToolTab.CANVAS -> Icons.Default.AspectRatio
                }
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) ElectricCyan.copy(alpha = 0.15f) else Color.Transparent)
                        .clickable { onSelectTool(tab) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("tool_tab_${tab.name}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = tab.label,
                        tint = if (selected) ElectricCyan else TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) ElectricCyan else TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun EditClipInspector(
    clip: VideoClip?,
    onSplitClip: () -> Unit,
    onDuplicateClip: (String) -> Unit,
    onDeleteClip: (String) -> Unit,
    onTrimClip: (String, Long, Long) -> Unit
) {
    if (clip == null) {
        EmptyToolNotice("Tap a clip on the timeline (or add a clip) to trim, split, or delete.")
        return
    }

    var sliderStart by remember(clip.id, clip.trimStartMs) { mutableStateOf(clip.trimStartMs.toFloat()) }
    var sliderEnd by remember(clip.id, clip.trimEndMs) { mutableStateOf(clip.trimEndMs.toFloat()) }

    Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SmallActionChip("Split", Icons.Default.ContentCut, ElectricCyan) { onSplitClip() }
            SmallActionChip("Duplicate", Icons.Default.ContentCopy, TextPrimary) { onDuplicateClip(clip.id) }
            SmallActionChip("Delete", Icons.Default.DeleteOutline, CutCoral) { onDeleteClip(clip.id) }
        }

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Trim Clip Range", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                Text(
                    text = "${formatDurationShort(sliderStart.toLong())} – ${formatDurationShort(sliderEnd.toLong())}",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan
                )
            }
            RangeSlider(
                value = sliderStart..sliderEnd,
                onValueChange = { range ->
                    sliderStart = range.start
                    sliderEnd = maxOf(range.start + 250f, range.endInclusive)
                },
                onValueChangeFinished = {
                    onTrimClip(clip.id, sliderStart.toLong(), sliderEnd.toLong())
                },
                valueRange = 0f..clip.originalDurationMs.toFloat().coerceAtLeast(300f),
                colors = SliderDefaults.colors(
                    thumbColor = ElectricCyan,
                    activeTrackColor = ElectricCyan,
                    inactiveTrackColor = StudioBorder
                )
            )
        }
    }
}

@Composable
private fun SubtitlesInspector(
    project: VideoProject,
    selectedSubtitle: SubtitleItem?,
    onAddManualSubtitle: (String, SubtitleLanguage) -> Unit,
    onGenerateAiSubtitles: (SubtitleLanguage) -> Unit,
    onUpdateSubtitle: (SubtitleItem) -> Unit,
    onDeleteSubtitle: (String) -> Unit
) {
    val colorOptions = listOf(0xFFFFFFFF, 0xFFFFD600, 0xFF00E5FF, 0xFFFF4081, 0xFF69F0AE)

    Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                SmallActionChip("+ Caption", Icons.Default.Add, ElectricCyan) {
                    onAddManualSubtitle("", SubtitleLanguage.ENGLISH)
                }
            }
            item {
                SmallActionChip("AI Hindi", Icons.Default.AutoAwesome, AiIndigo) {
                    onGenerateAiSubtitles(SubtitleLanguage.HINDI)
                }
            }
            item {
                SmallActionChip("AI English", Icons.Default.AutoAwesome, AiIndigo) {
                    onGenerateAiSubtitles(SubtitleLanguage.ENGLISH)
                }
            }
            item {
                SmallActionChip("AI Hinglish", Icons.Default.AutoAwesome, AiIndigo) {
                    onGenerateAiSubtitles(SubtitleLanguage.HINGLISH)
                }
            }
        }

        if (selectedSubtitle == null) {
            Text(
                text = "Tap '+ Caption' to type Hindi/English text, or use AI Auto Subtitles.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        } else {
            var editText by remember(selectedSubtitle.id, selectedSubtitle.text) {
                mutableStateOf(selectedSubtitle.text)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = editText,
                    onValueChange = {
                        editText = it
                        onUpdateSubtitle(selectedSubtitle.copy(text = it))
                    },
                    label = { Text("Caption Text (Hindi / English)") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricCyan,
                        unfocusedBorderColor = StudioBorder,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { onDeleteSubtitle(selectedSubtitle.id) },
                    modifier = Modifier.size(48.dp)
                ) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete caption", tint = CutCoral)
                }
            }

            // Animation & Font Style Chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(CaptionAnimation.entries) { anim ->
                    val active = anim == selectedSubtitle.animation
                    SelectableChip(anim.label, active) {
                        onUpdateSubtitle(selectedSubtitle.copy(animation = anim))
                    }
                }
                items(CaptionFontStyle.entries) { style ->
                    val active = style == selectedSubtitle.fontStyle
                    SelectableChip(style.label, active) {
                        onUpdateSubtitle(selectedSubtitle.copy(fontStyle = style))
                    }
                }
            }

            // Color swatches & Size slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                colorOptions.forEach { hex ->
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(hex.toInt()))
                            .border(
                                width = if (selectedSubtitle.colorHex == hex) 2.5.dp else 1.dp,
                                color = if (selectedSubtitle.colorHex == hex) ElectricCyan else StudioBorder,
                                shape = CircleShape
                            )
                            .clickable { onUpdateSubtitle(selectedSubtitle.copy(colorHex = hex)) }
                    )
                }
                Slider(
                    value = selectedSubtitle.fontSizeSp,
                    onValueChange = { onUpdateSubtitle(selectedSubtitle.copy(fontSizeSp = it)) },
                    valueRange = 14f..38f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = ElectricCyan, activeTrackColor = ElectricCyan)
                )
            }

            // Timing Range
            val maxDur = project.totalDurationMs.coerceAtLeast(3000L).toFloat()
            RangeSlider(
                value = selectedSubtitle.startMs.toFloat().coerceIn(0f, maxDur)..selectedSubtitle.endMs.toFloat().coerceIn(200f, maxDur),
                onValueChange = { range ->
                    onUpdateSubtitle(
                        selectedSubtitle.copy(
                            startMs = range.start.toLong(),
                            endMs = maxOf(range.start + 300f, range.endInclusive).toLong()
                        )
                    )
                },
                valueRange = 0f..maxDur,
                colors = SliderDefaults.colors(thumbColor = AiIndigo, activeTrackColor = AiIndigo)
            )
        }
    }
}

@Composable
private fun EffectsInspector(
    clip: VideoClip?,
    onSpeedClip: (String, Float) -> Unit,
    onZoomClip: (String, ZoomEffectType) -> Unit,
    onTransitionClip: (String, TransitionType) -> Unit,
    onToneClip: (String, Float, Float) -> Unit
) {
    if (clip == null) {
        EmptyToolNotice("Select a clip on the timeline to apply speed, zoom, transitions, or color adjustments.")
        return
    }

    Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Speed (${"%.2f".format(clip.speed)}x)", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf(0.25f to "0.25x", 0.5f to "0.5x Slow-Mo", 1.0f to "1.0x Normal", 1.5f to "1.5x", 2.0f to "2.0x Fast")) { (sp, label) ->
                SelectableChip(label, kotlin.math.abs(clip.speed - sp) < 0.05f) {
                    onSpeedClip(clip.id, sp)
                }
            }
        }

        Text("Zoom Motion", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(ZoomEffectType.entries) { z ->
                SelectableChip(z.label, clip.zoomEffect == z) { onZoomClip(clip.id, z) }
            }
        }

        Text("Intro Transition", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(TransitionType.entries) { tr ->
                SelectableChip(tr.label, clip.transition == tr) { onTransitionClip(clip.id, tr) }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Tune, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Brightness", style = MaterialTheme.typography.labelMedium, color = TextSecondary, modifier = Modifier.width(74.dp))
            Slider(
                value = clip.brightness,
                onValueChange = { onToneClip(clip.id, it, clip.contrast) },
                valueRange = -0.45f..0.45f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = ElectricCyan, activeTrackColor = ElectricCyan)
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Tune, contentDescription = null, tint = AiIndigo, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("Contrast", style = MaterialTheme.typography.labelMedium, color = TextSecondary, modifier = Modifier.width(74.dp))
            Slider(
                value = clip.contrast,
                onValueChange = { onToneClip(clip.id, clip.brightness, it) },
                valueRange = -0.45f..0.45f,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(thumbColor = AiIndigo, activeTrackColor = AiIndigo)
            )
        }
    }
}

@Composable
private fun FiltersInspector(
    clip: VideoClip?,
    onFilterClip: (String, FilterPreset) -> Unit
) {
    if (clip == null) {
        EmptyToolNotice("Select a clip on the timeline to apply color grading filters.")
        return
    }
    Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Color Grade Filters", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(FilterPreset.entries) { filter ->
                val selected = clip.filter == filter
                Surface(
                    color = if (selected) ElectricCyan.copy(alpha = 0.16f) else StudioSurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (selected) ElectricCyan else StudioBorder),
                    modifier = Modifier
                        .width(92.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onFilterClip(clip.id, filter) }
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(
                                    when (filter) {
                                        FilterPreset.NONE -> StudioBorder
                                        FilterPreset.CINEMATIC -> AiIndigo
                                        FilterPreset.WARM_SUNSET -> Color(0xFFFF8A65)
                                        FilterPreset.COOL_CYBER -> ElectricCyan
                                        FilterPreset.GRAYSCALE -> Color.Gray
                                        FilterPreset.VINTAGE_FADE -> Color(0xFFD4A373)
                                        FilterPreset.VIBRANT -> Color(0xFFEC4899)
                                    }
                                )
                        )
                        Text(
                            text = filter.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) ElectricCyan else TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioInspector(
    selectedClip: VideoClip?,
    selectedAudio: AudioTrackItem?,
    onVideoVolumeClip: (String, Float) -> Unit,
    onImportMusicClick: () -> Unit,
    onAddBuiltInMusic: (BuiltInMusicPreset) -> Unit,
    onUpdateAudioVolume: (String, Float) -> Unit,
    onTrimAudio: (String, Long, Long) -> Unit,
    onDeleteAudio: (String) -> Unit
) {
    Column(
        modifier = Modifier.padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onImportMusicClick,
                colors = ButtonDefaults.buttonColors(containerColor = ExportGreen, contentColor = ObsidianBg),
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                modifier = Modifier.testTag("import_music_button")
            ) {
                Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Import Music File", fontWeight = FontWeight.Bold)
            }
        }

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(BuiltInMusicPreset.entries) { preset ->
                SmallActionChip(preset.title, Icons.Default.MusicNote, ExportGreen) {
                    onAddBuiltInMusic(preset)
                }
            }
        }

        if (selectedClip != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Clip Vol ${(selectedClip.volume * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = TextPrimary, modifier = Modifier.width(96.dp))
                Slider(
                    value = selectedClip.volume,
                    onValueChange = { onVideoVolumeClip(selectedClip.id, it) },
                    valueRange = 0f..1.5f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(thumbColor = ElectricCyan, activeTrackColor = ElectricCyan)
                )
            }
        }

        if (selectedAudio != null) {
            Surface(
                color = StudioSurfaceElevated,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, StudioBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(selectedAudio.title, style = MaterialTheme.typography.labelLarge, color = TextPrimary)
                        IconButton(onClick = { onDeleteAudio(selectedAudio.id) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Remove audio", tint = CutCoral, modifier = Modifier.size(18.dp))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Track Vol ${(selectedAudio.volume * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = TextSecondary, modifier = Modifier.width(96.dp))
                        Slider(
                            value = selectedAudio.volume,
                            onValueChange = { onUpdateAudioVolume(selectedAudio.id, it) },
                            valueRange = 0f..1.5f,
                            modifier = Modifier.weight(1f),
                            colors = SliderDefaults.colors(thumbColor = ExportGreen, activeTrackColor = ExportGreen)
                        )
                    }
                    val maxDur = selectedAudio.originalDurationMs.toFloat().coerceAtLeast(500f)
                    RangeSlider(
                        value = selectedAudio.trimStartMs.toFloat().coerceIn(0f, maxDur)..selectedAudio.trimEndMs.toFloat().coerceIn(300f, maxDur),
                        onValueChange = { range ->
                            onTrimAudio(selectedAudio.id, range.start.toLong(), maxOf(range.start + 300f, range.endInclusive).toLong())
                        },
                        valueRange = 0f..maxDur,
                        colors = SliderDefaults.colors(thumbColor = ExportGreen, activeTrackColor = ExportGreen)
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceoverInspector(
    isRecording: Boolean,
    amplitude: Float,
    elapsedMs: Long,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = if (isRecording) "Recording Voiceover • ${formatDurationShort(elapsedMs)}" else "Record Voiceover at Playhead",
            style = MaterialTheme.typography.titleMedium,
            color = if (isRecording) CutCoral else TextPrimary
        )

        LinearProgressIndicator(
            progress = { if (isRecording) amplitude.coerceIn(0.05f, 1f) else 0f },
            modifier = Modifier
                .fillMaxWidth(0.8f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = CutCoral,
            trackColor = StudioSurfaceElevated
        )

        Button(
            onClick = { if (isRecording) onStop() else onStart() },
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isRecording) CutCoral else ElectricCyan,
                contentColor = if (isRecording) TextPrimary else ObsidianBg
            ),
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .height(48.dp)
                .testTag("voiceover_record_button")
        ) {
            Icon(
                imageVector = if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                contentDescription = null
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (isRecording) "Stop & Add to Timeline" else "Start Recording",
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun CanvasRatioInspector(
    currentRatio: AspectRatioPreset,
    onSelectRatio: (AspectRatioPreset) -> Unit
) {
    Column(
        modifier = Modifier.padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Canvas Aspect Ratio", style = MaterialTheme.typography.labelLarge, color = TextPrimary)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AspectRatioPreset.entries.forEach { preset ->
                val selected = preset == currentRatio
                Surface(
                    color = if (selected) ElectricCyan.copy(alpha = 0.16f) else StudioSurfaceElevated,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, if (selected) ElectricCyan else StudioBorder),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelectRatio(preset) }
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(preset.label, style = MaterialTheme.typography.titleMedium, color = if (selected) ElectricCyan else TextPrimary)
                        Text(
                            text = when (preset) {
                                AspectRatioPreset.PORTRAIT_9_16 -> "Reels / Shorts"
                                AspectRatioPreset.LANDSCAPE_16_9 -> "YouTube"
                                AspectRatioPreset.SQUARE_1_1 -> "Instagram Post"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmallActionChip(
    label: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        color = StudioSurfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, color = TextPrimary)
        }
    }
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) ElectricCyan.copy(alpha = 0.18f) else StudioSurfaceElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) ElectricCyan else StudioBorder),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) ElectricCyan else TextPrimary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun EmptyToolNotice(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = message, style = MaterialTheme.typography.bodyMedium, color = TextMuted)
    }
}
