package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.ExportState
import com.example.ui.components.AiCommandReferenceSheet
import com.example.ui.components.BottomToolDock
import com.example.ui.components.ExportSheet
import com.example.ui.components.MultiTrackTimeline
import com.example.ui.components.ToolInspectorPanel
import com.example.ui.components.VideoPreviewStage
import com.example.ui.theme.AiIndigo
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.StudioSurface
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.EditorToolTab
import com.example.viewmodel.EditorUiEvent
import com.example.viewmodel.EditorViewModel
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBackToHome: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val project by viewModel.project.collectAsStateWithLifecycle()
    val selectedClipId by viewModel.selectedClipId.collectAsStateWithLifecycle()
    val selectedSubtitleId by viewModel.selectedSubtitleId.collectAsStateWithLifecycle()
    val selectedAudioId by viewModel.selectedAudioId.collectAsStateWithLifecycle()
    val activeTool by viewModel.activeTool.collectAsStateWithLifecycle()
    val playheadMs by viewModel.playheadMs.collectAsStateWithLifecycle()
    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val isImporting by viewModel.isImporting.collectAsStateWithLifecycle()
    val aiTaskState by viewModel.aiTaskState.collectAsStateWithLifecycle()
    val aiReferenceBitmap by viewModel.aiReferenceBitmap.collectAsStateWithLifecycle()
    val aiReferenceLabel by viewModel.aiReferenceLabel.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val isRecordingVoiceover by viewModel.isRecordingVoiceover.collectAsStateWithLifecycle()
    val voiceAmplitude by viewModel.voiceAmplitude.collectAsStateWithLifecycle()
    val voiceElapsedMs by viewModel.voiceElapsedMs.collectAsStateWithLifecycle()
    val compositionVersion by viewModel.compositionVersion.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val canRedo by viewModel.canRedo.collectAsStateWithLifecycle()

    var showExportSheet by remember { mutableStateOf(false) }
    var showAiSheet by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showImportChoiceDialog by remember { mutableStateOf(false) }
    var pendingCaptureFile by remember { mutableStateOf<File?>(null) }

    val galleryVideoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importVideoUris(uris)
        }
    }

    val photoToVideoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importPhotoUris(uris)
        }
    }

    val filesVideoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importVideoUris(uris)
        }
    }

    val cameraCaptureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CaptureVideo()
    ) { success ->
        val file = pendingCaptureFile
        pendingCaptureFile = null
        if (success && file != null) {
            viewModel.importCapturedVideoFile(file)
        }
    }

    val musicPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importBackgroundMusic(uri)
        }
    }

    val referenceImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachReferenceImage(uri)
        }
    }

    val referenceVideoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.attachReferenceVideo(uri)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startVoiceoverRecording()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Microphone permission is needed to record voiceovers.")
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { ev ->
            when (ev) {
                EditorUiEvent.RequestMusicPicker -> {
                    musicPicker.launch(arrayOf("audio/*"))
                }
                EditorUiEvent.OpenVoiceoverTab -> {
                    viewModel.setActiveTool(EditorToolTab.VOICEOVER)
                }
                is EditorUiEvent.ShowMessage -> {
                    snackbarHostState.showSnackbar(ev.message)
                }
            }
        }
    }

    BackHandler {
        if (showAiSheet) {
            showAiSheet = false
        } else if (showExportSheet && exportState !is ExportState.Exporting) {
            showExportSheet = false
            viewModel.resetExportState()
        } else {
            viewModel.closeCurrentProject()
            onBackToHome()
        }
    }

    val currentProject = project
    if (currentProject == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBg),
            contentAlignment = Alignment.Center
        ) {
            Text("Loading project...", color = TextSecondary)
        }
        return
    }

    val selectedClip = currentProject.clips.firstOrNull { it.id == selectedClipId }
        ?: currentProject.clips.firstOrNull()
    val selectedSubtitle = currentProject.subtitles.firstOrNull { it.id == selectedSubtitleId }
        ?: currentProject.subtitles.firstOrNull()
    val selectedAudio = currentProject.audioTracks.firstOrNull { it.id == selectedAudioId }
        ?: currentProject.audioTracks.firstOrNull()

    Scaffold(
        containerColor = ObsidianBg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StudioSurface)
                    .statusBarsPadding()
                    .height(54.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = {
                            viewModel.closeCurrentProject()
                            onBackToHome()
                        },
                        modifier = Modifier.size(48.dp).testTag("editor_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to projects",
                            tint = TextPrimary
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showRenameDialog = true }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = currentProject.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Rename project",
                            tint = TextMuted,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        onClick = {
                            viewModel.setActiveTool(EditorToolTab.AI_COMMAND)
                            showAiSheet = true
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        border = BorderStroke(
                            1.dp,
                            if (aiReferenceBitmap != null) ElectricCyan else AiIndigo.copy(alpha = 0.7f)
                        ),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = AiIndigo.copy(alpha = 0.25f),
                            contentColor = TextPrimary
                        ),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("top_ai_command_button")
                    ) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = "Open AI Command and Reference",
                            tint = if (aiReferenceBitmap != null) ElectricCyan else AiIndigo,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (aiReferenceBitmap != null) "AI•Ref" else "AI",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                        )
                    }

                    IconButton(
                        onClick = { viewModel.undo() },
                        enabled = canUndo,
                        modifier = Modifier.size(40.dp).testTag("undo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Undo,
                            contentDescription = "Undo",
                            tint = if (canUndo) TextPrimary else TextMuted,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    IconButton(
                        onClick = { viewModel.redo() },
                        enabled = canRedo,
                        modifier = Modifier.size(40.dp).testTag("redo_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Redo,
                            contentDescription = "Redo",
                            tint = if (canRedo) TextPrimary else TextMuted,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    Spacer(Modifier.width(4.dp))

                    Button(
                        onClick = {
                            viewModel.setPlaying(false)
                            viewModel.resetExportState()
                            showExportSheet = true
                        },
                        enabled = currentProject.clips.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ElectricCyan,
                            contentColor = ObsidianBg
                        ),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("open_export_button")
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Export", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            VideoPreviewStage(
                project = currentProject,
                compositionVersion = compositionVersion,
                playheadMs = playheadMs,
                isPlaying = isPlaying,
                isImporting = isImporting,
                videoEngine = viewModel.videoEngine,
                onPlayPauseToggle = { viewModel.setPlaying(!isPlaying) },
                onSeek = { viewModel.updatePlayhead(it) },
                onPlayerPositionUpdate = { viewModel.updatePlayhead(it) },
                onSplitAtPlayhead = { viewModel.splitSelectedClipAtPlayhead() },
                onImportClipsClick = { showImportChoiceDialog = true },
                onImportPhotosClick = {
                    photoToVideoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onRecordCameraClick = {
                    val (uri, file) = viewModel.createCameraCaptureUri()
                    pendingCaptureFile = file
                    runCatching { cameraCaptureLauncher.launch(uri) }
                        .onFailure {
                            pendingCaptureFile = null
                            scope.launch {
                                snackbarHostState.showSnackbar("Camera app unavailable on this device.")
                            }
                        }
                },
                onLoadSampleClipClick = { viewModel.addSampleStudioClip() },
                onSelectSubtitle = { subId ->
                    viewModel.selectSubtitle(subId)
                    viewModel.setActiveTool(EditorToolTab.TEXT_SUBTITLES)
                },
                modifier = Modifier.weight(1f)
            )

            MultiTrackTimeline(
                project = currentProject,
                playheadMs = playheadMs,
                selectedClipId = selectedClip?.id,
                selectedSubtitleId = selectedSubtitle?.id,
                selectedAudioId = selectedAudio?.id,
                onSeek = {
                    viewModel.setPlaying(false)
                    viewModel.updatePlayhead(it)
                },
                onSelectClip = { viewModel.selectClip(it) },
                onMoveClip = { from, to -> viewModel.moveClip(from, to) },
                onSelectSubtitle = { subId ->
                    viewModel.selectSubtitle(subId)
                    viewModel.setActiveTool(EditorToolTab.TEXT_SUBTITLES)
                },
                onSelectAudio = { audId ->
                    viewModel.selectAudio(audId)
                    viewModel.setActiveTool(EditorToolTab.AUDIO)
                },
                onAddClipClick = { showImportChoiceDialog = true }
            )

            ToolInspectorPanel(
                activeTool = activeTool,
                project = currentProject,
                selectedClip = selectedClip,
                selectedSubtitle = selectedSubtitle,
                selectedAudio = selectedAudio,
                aiTaskState = aiTaskState,
                aiReferenceBitmap = aiReferenceBitmap,
                aiReferenceLabel = aiReferenceLabel,
                isRecordingVoiceover = isRecordingVoiceover,
                voiceAmplitude = voiceAmplitude,
                voiceElapsedMs = voiceElapsedMs,
                onRunAiCommand = { viewModel.executeAiCommand(it) },
                onRemoveSilence = { viewModel.removeSilenceFromSelectedClip() },
                onAttachReferenceImage = {
                    referenceImagePicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onAttachReferenceVideo = {
                    referenceVideoPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                    )
                },
                onClearReference = { viewModel.clearReference() },
                onOpenFullAiSheet = { showAiSheet = true },
                onDismissAiStatus = { viewModel.dismissAiStatus() },
                onSplitClip = { viewModel.splitSelectedClipAtPlayhead() },
                onDuplicateClip = { viewModel.duplicateClip(it) },
                onDeleteClip = { viewModel.deleteClip(it) },
                onTrimClip = { id, s, e -> viewModel.updateClipTrim(id, s, e) },
                onSpeedClip = { id, sp -> viewModel.updateClipSpeed(id, sp) },
                onZoomClip = { id, z -> viewModel.updateClipZoom(id, z) },
                onTransitionClip = { id, tr -> viewModel.updateClipTransition(id, tr) },
                onToneClip = { id, b, c -> viewModel.updateClipBrightnessContrast(id, b, c) },
                onFilterClip = { id, f -> viewModel.updateClipFilter(id, f) },
                onVideoVolumeClip = { id, v -> viewModel.updateClipVolume(id, v) },
                onAddManualSubtitle = { t, l -> viewModel.addManualSubtitle(t, l) },
                onGenerateAiSubtitles = { lang -> viewModel.generateAiSubtitles(lang) },
                onUpdateSubtitle = { viewModel.updateSubtitle(it) },
                onDeleteSubtitle = { viewModel.deleteSubtitle(it) },
                onImportMusicClick = { musicPicker.launch(arrayOf("audio/*")) },
                onAddBuiltInMusic = { preset -> viewModel.addBuiltInMusic(preset) },
                onUpdateAudioVolume = { id, v -> viewModel.updateAudioVolume(id, v) },
                onTrimAudio = { id, s, e -> viewModel.updateAudioTrim(id, s, e) },
                onDeleteAudio = { viewModel.deleteAudioTrack(it) },
                onStartVoiceover = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        viewModel.startVoiceoverRecording()
                    } else {
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    }
                },
                onStopVoiceover = { viewModel.stopVoiceoverRecording() },
                onSelectAspectRatio = { viewModel.setAspectRatio(it) }
            )

            BottomToolDock(
                activeTool = activeTool,
                onSelectTool = { viewModel.setActiveTool(it) }
            )
        }
    }

    if (showExportSheet) {
        ExportSheet(
            project = currentProject,
            exportState = exportState,
            onSelectAspectRatio = { viewModel.setAspectRatio(it) },
            onStartExport = { res -> viewModel.startExport(res) },
            onCancelExport = { viewModel.cancelExport() },
            onDismiss = {
                showExportSheet = false
                viewModel.resetExportState()
            }
        )
    }

    if (showAiSheet) {
        AiCommandReferenceSheet(
            aiTaskState = aiTaskState,
            referenceBitmap = aiReferenceBitmap,
            referenceLabel = aiReferenceLabel,
            onRunCommand = { viewModel.executeAiCommand(it) },
            onAttachReferenceImage = {
                referenceImagePicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onAttachReferenceVideo = {
                referenceVideoPicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
            },
            onClearReference = { viewModel.clearReference() },
            onDismissStatus = { viewModel.dismissAiStatus() },
            onDismiss = { showAiSheet = false }
        )
    }

    if (showRenameDialog) {
        var titleDraft by remember(currentProject.title) { mutableStateOf(currentProject.title) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            containerColor = StudioSurfaceElevated,
            titleContentColor = TextPrimary,
            title = { Text("Rename Project") },
            text = {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    singleLine = true,
                    label = { Text("Project Name") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.renameProject(titleDraft.ifBlank { "Untitled Edit" })
                        showRenameDialog = false
                    }
                ) {
                    Text("Save", color = ElectricCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            }
        )
    }

    if (showImportChoiceDialog) {
        AlertDialog(
            onDismissRequest = { showImportChoiceDialog = false },
            containerColor = StudioSurfaceElevated,
            titleContentColor = TextPrimary,
            textContentColor = TextSecondary,
            title = { Text("Add Media to Timeline") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Import MP4/MOV/WebM videos, turn photos into clips, or load the 8s sample clip.")
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = {
                        showImportChoiceDialog = false
                        galleryVideoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                        )
                    }) {
                        Text("Android Gallery (Video)", color = ElectricCyan)
                    }
                    TextButton(onClick = {
                        showImportChoiceDialog = false
                        filesVideoPicker.launch(arrayOf("video/mp4", "video/quicktime", "video/webm", "video/*"))
                    }) {
                        Text("Browse Files (MP4 / MOV / WebM)", color = TextPrimary)
                    }
                    TextButton(onClick = {
                        showImportChoiceDialog = false
                        photoToVideoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }) {
                        Text("Import Photos as 5s Video Clips", color = TextPrimary)
                    }
                    TextButton(onClick = {
                        showImportChoiceDialog = false
                        viewModel.addSampleStudioClip()
                    }) {
                        Text("Load 8s Sample Studio Clip", color = ElectricCyan)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showImportChoiceDialog = false }) {
                    Text("Close", color = TextSecondary)
                }
            }
        )
    }
}
