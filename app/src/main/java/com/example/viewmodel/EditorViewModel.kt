package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AiCommandEngine
import com.example.ai.AiEditOperation
import com.example.ai.AiPlanResult
import com.example.ai.AiSubtitleResult
import com.example.data.ImportResult
import com.example.data.MediaImportHelper
import com.example.data.ProjectDatabase
import com.example.data.ProjectRepository
import com.example.data.ProjectSummary
import com.example.engine.BuiltInMediaGenerator
import com.example.engine.BuiltInMusicPreset
import com.example.engine.ExportState
import com.example.engine.SilenceDetector
import com.example.engine.SilenceRemovalResult
import com.example.engine.VideoEditorEngine
import com.example.engine.VoiceRecorderManager
import com.example.model.AspectRatioPreset
import com.example.model.AudioTrackItem
import com.example.model.CaptionAnimation
import com.example.model.CaptionFontStyle
import com.example.model.ExportResolution
import com.example.model.FilterPreset
import com.example.model.SubtitleItem
import com.example.model.SubtitleLanguage
import com.example.model.TransitionType
import com.example.model.VideoClip
import com.example.model.VideoProject
import com.example.model.ZoomEffectType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

private const val TAG = "EditorViewModel"

enum class EditorToolTab(val label: String) {
    AI_COMMAND("AI Magic"),
    EDIT_TRIM("Edit"),
    TEXT_SUBTITLES("Text"),
    EFFECTS("Effects"),
    FILTERS("Filters"),
    AUDIO("Audio"),
    VOICEOVER("Voiceover"),
    CANVAS("Ratio")
}

sealed interface AiTaskState {
    data object Idle : AiTaskState
    data class Running(val status: String, val progress: Float? = null) : AiTaskState
    data class Success(val message: String, val usedCloudAi: Boolean = false) : AiTaskState
    data class Error(val message: String) : AiTaskState
}

sealed interface EditorUiEvent {
    data object RequestMusicPicker : EditorUiEvent
    data object OpenVoiceoverTab : EditorUiEvent
    data class ShowMessage(val message: String) : EditorUiEvent
}

class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = ProjectRepository(
        ProjectDatabase.getInstance(application).projectDao()
    )
    private val aiEngine = AiCommandEngine()
    val videoEngine = VideoEditorEngine(application)
    private val voiceRecorder = VoiceRecorderManager(application)

    val savedProjects: StateFlow<List<ProjectSummary>> = repository.allProjects
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _project = MutableStateFlow<VideoProject?>(null)
    val project: StateFlow<VideoProject?> = _project.asStateFlow()

    private val _selectedClipId = MutableStateFlow<String?>(null)
    val selectedClipId: StateFlow<String?> = _selectedClipId.asStateFlow()

    private val _selectedSubtitleId = MutableStateFlow<String?>(null)
    val selectedSubtitleId: StateFlow<String?> = _selectedSubtitleId.asStateFlow()

    private val _selectedAudioId = MutableStateFlow<String?>(null)
    val selectedAudioId: StateFlow<String?> = _selectedAudioId.asStateFlow()

    private val _activeTool = MutableStateFlow(EditorToolTab.AI_COMMAND)
    val activeTool: StateFlow<EditorToolTab> = _activeTool.asStateFlow()

    private val _playheadMs = MutableStateFlow(0L)
    val playheadMs: StateFlow<Long> = _playheadMs.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _aiTaskState = MutableStateFlow<AiTaskState>(AiTaskState.Idle)
    val aiTaskState: StateFlow<AiTaskState> = _aiTaskState.asStateFlow()

    private val _exportState = MutableStateFlow<ExportState>(ExportState.Idle)
    val exportState: StateFlow<ExportState> = _exportState.asStateFlow()

    private val _isRecordingVoiceover = MutableStateFlow(false)
    val isRecordingVoiceover: StateFlow<Boolean> = _isRecordingVoiceover.asStateFlow()

    private val _voiceAmplitude = MutableStateFlow(0f)
    val voiceAmplitude: StateFlow<Float> = _voiceAmplitude.asStateFlow()

    private val _voiceElapsedMs = MutableStateFlow(0L)
    val voiceElapsedMs: StateFlow<Long> = _voiceElapsedMs.asStateFlow()

    private val _events = MutableSharedFlow<EditorUiEvent>()
    val events = _events.asSharedFlow()

    private val _compositionVersion = MutableStateFlow(0L)
    val compositionVersion: StateFlow<Long> = _compositionVersion.asStateFlow()

    private val undoStack = ArrayDeque<VideoProject>()
    private val redoStack = ArrayDeque<VideoProject>()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val _exportedFiles = MutableStateFlow<List<File>>(emptyList())
    val exportedFiles: StateFlow<List<File>> = _exportedFiles.asStateFlow()

    private val _aiReferenceBitmap = MutableStateFlow<Bitmap?>(null)
    val aiReferenceBitmap: StateFlow<Bitmap?> = _aiReferenceBitmap.asStateFlow()

    private val _aiReferenceLabel = MutableStateFlow<String?>(null)
    val aiReferenceLabel: StateFlow<String?> = _aiReferenceLabel.asStateFlow()

    private var autosaveJob: Job? = null
    private var voiceMeterJob: Job? = null

    init {
        refreshExportedFiles()
    }

    fun refreshExportedFiles() {
        val dir = File(getApplication<Application>().cacheDir, "exports")
        val files = dir.listFiles { f -> f.isFile && f.extension.equals("mp4", ignoreCase = true) && f.length() > 0L }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
        _exportedFiles.value = files
    }

    fun createNewProject(aspectRatio: AspectRatioPreset = AspectRatioPreset.PORTRAIT_9_16, title: String = "New Edit"): String {
        val newProj = VideoProject(
            id = UUID.randomUUID().toString(),
            title = title,
            aspectRatio = aspectRatio
        )
        undoStack.clear()
        redoStack.clear()
        updateUndoFlags()
        _project.value = newProj
        _selectedClipId.value = null
        _selectedSubtitleId.value = null
        _selectedAudioId.value = null
        _playheadMs.value = 0L
        _isPlaying.value = false
        _aiTaskState.value = AiTaskState.Idle
        _exportState.value = ExportState.Idle
        _compositionVersion.value++
        scheduleAutosave(newProj)
        return newProj.id
    }

    fun openProject(projectId: String, onLoaded: (Boolean) -> Unit) {
        viewModelScope.launch {
            val loaded = repository.loadProject(projectId)
            if (loaded != null) {
                undoStack.clear()
                redoStack.clear()
                updateUndoFlags()
                _project.value = loaded
                _selectedClipId.value = loaded.clips.firstOrNull()?.id
                _selectedSubtitleId.value = loaded.subtitles.firstOrNull()?.id
                _selectedAudioId.value = loaded.audioTracks.firstOrNull()?.id
                _playheadMs.value = 0L
                _isPlaying.value = false
                _aiTaskState.value = AiTaskState.Idle
                _exportState.value = ExportState.Idle
                _compositionVersion.value++
                onLoaded(true)
            } else {
                _events.emit(EditorUiEvent.ShowMessage("Could not load project from storage."))
                onLoaded(false)
            }
        }
    }

    fun deleteSavedProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
            MediaImportHelper.deleteProjectMediaFiles(getApplication(), projectId)
        }
    }

    fun closeCurrentProject() {
        val current = _project.value
        if (current != null) {
            viewModelScope.launch {
                repository.saveProject(current)
            }
        }
        _isPlaying.value = false
    }

    fun setActiveTool(tab: EditorToolTab) {
        _activeTool.value = tab
    }

    fun selectClip(clipId: String?) {
        _selectedClipId.value = clipId
    }

    fun selectSubtitle(subId: String?) {
        _selectedSubtitleId.value = subId
    }

    fun selectAudio(audioId: String?) {
        _selectedAudioId.value = audioId
    }

    fun updatePlayhead(ms: Long) {
        val maxDur = _project.value?.totalDurationMs ?: 0L
        _playheadMs.value = ms.coerceIn(0L, maxDur)
    }

    fun setPlaying(playing: Boolean) {
        _isPlaying.value = playing
    }

    fun renameProject(newTitle: String) {
        val trimmed = newTitle.take(40)
        mutateProject(recordUndo = false, rebuildComposition = false) {
            it.copy(title = trimmed)
        }
    }

    fun importVideoUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val proj = _project.value ?: return
        viewModelScope.launch {
            _isImporting.value = true
            val imported = mutableListOf<VideoClip>()
            val errors = mutableListOf<String>()
            for (uri in uris) {
                when (val res = MediaImportHelper.importVideoClip(getApplication(), proj.id, uri)) {
                    is ImportResult.Success -> imported.add(res.value)
                    is ImportResult.Failure -> errors.add(res.message)
                }
            }
            _isImporting.value = false
            if (imported.isNotEmpty()) {
                mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
                    cur.copy(clips = cur.clips + imported)
                }
                if (_selectedClipId.value == null) {
                    _selectedClipId.value = imported.first().id
                }
            }
            if (errors.isNotEmpty()) {
                _events.emit(EditorUiEvent.ShowMessage(errors.first()))
            }
        }
    }

    fun importPhotoUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val proj = _project.value ?: return
        viewModelScope.launch {
            _isImporting.value = true
            val imported = mutableListOf<VideoClip>()
            val errors = mutableListOf<String>()
            for (uri in uris) {
                val res = BuiltInMediaGenerator.convertImageToVideoClip(getApplication(), proj.id, uri, durationSeconds = 5)
                res.onSuccess { imported.add(it) }
                    .onFailure { errors.add(it.localizedMessage ?: "Failed to convert photo to video.") }
            }
            _isImporting.value = false
            if (imported.isNotEmpty()) {
                mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
                    cur.copy(clips = cur.clips + imported)
                }
                if (_selectedClipId.value == null) {
                    _selectedClipId.value = imported.first().id
                }
                _events.emit(EditorUiEvent.ShowMessage("Converted ${imported.size} photo(s) into 5s video clips."))
            }
            if (errors.isNotEmpty()) {
                _events.emit(EditorUiEvent.ShowMessage(errors.first()))
            }
        }
    }

    fun addSampleStudioClip() {
        val proj = _project.value ?: return
        viewModelScope.launch {
            _isImporting.value = true
            val res = BuiltInMediaGenerator.createSampleVideoClip(getApplication(), proj.id)
            _isImporting.value = false
            res.onSuccess { clip ->
                mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
                    cur.copy(clips = cur.clips + clip)
                }
                if (_selectedClipId.value == null) {
                    _selectedClipId.value = clip.id
                }
                _events.emit(EditorUiEvent.ShowMessage("Loaded 8s sample studio clip (includes a silent pause to test Auto Cut!)."))
            }.onFailure { err ->
                _events.emit(EditorUiEvent.ShowMessage(err.localizedMessage ?: "Failed to create sample clip."))
            }
        }
    }

    fun createCameraCaptureUri(): Pair<Uri, File> {
        val app = getApplication<Application>()
        val dir = File(app.cacheDir, "captures").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.mp4")
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
        return uri to file
    }

    fun importCapturedVideoFile(file: File) {
        if (!file.exists() || file.length() == 0L) return
        importVideoUris(listOf(Uri.fromFile(file)))
    }

    fun addBuiltInMusic(preset: BuiltInMusicPreset) {
        val proj = _project.value ?: return
        viewModelScope.launch {
            _isImporting.value = true
            val res = BuiltInMediaGenerator.createBuiltInMusicTrack(getApplication(), proj.id, preset)
            _isImporting.value = false
            res.onSuccess { track ->
                mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
                    cur.copy(audioTracks = cur.audioTracks + track)
                }
                _selectedAudioId.value = track.id
                _events.emit(EditorUiEvent.ShowMessage("Added ${track.title} to timeline"))
            }.onFailure { err ->
                _events.emit(EditorUiEvent.ShowMessage(err.localizedMessage ?: "Failed to add music preset."))
            }
        }
    }

    fun importBackgroundMusic(uri: Uri) {
        val proj = _project.value ?: return
        viewModelScope.launch {
            _isImporting.value = true
            when (val res = MediaImportHelper.importAudioTrack(getApplication(), proj.id, uri, 0L)) {
                is ImportResult.Success -> {
                    mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
                        cur.copy(audioTracks = cur.audioTracks + res.value)
                    }
                    _selectedAudioId.value = res.value.id
                    _events.emit(EditorUiEvent.ShowMessage("Added music: ${res.value.title}"))
                }
                is ImportResult.Failure -> {
                    _events.emit(EditorUiEvent.ShowMessage(res.message))
                }
            }
            _isImporting.value = false
        }
    }

    fun splitSelectedClipAtPlayhead() {
        val proj = _project.value ?: return
        val playhead = _playheadMs.value
        var cursor = 0L
        var targetIndex = -1
        var offsetInClipMs = 0L

        for ((idx, clip) in proj.clips.withIndex()) {
            val end = cursor + clip.effectiveDurationMs
            if (playhead > cursor + 150L && playhead < end - 150L) {
                targetIndex = idx
                offsetInClipMs = playhead - cursor
                break
            }
            cursor = end
        }

        if (targetIndex < 0) {
            viewModelScope.launch {
                _events.emit(EditorUiEvent.ShowMessage("Move playhead inside a clip (at least 0.2s from edges) to split."))
            }
            return
        }

        val clip = proj.clips[targetIndex]
        val sourceSplitMs = clip.trimStartMs + (offsetInClipMs * clip.speed).toLong()
        if (sourceSplitMs <= clip.trimStartMs + 100L || sourceSplitMs >= clip.trimEndMs - 100L) return

        val left = clip.copy(trimEndMs = sourceSplitMs)
        val right = clip.copy(
            id = UUID.randomUUID().toString(),
            displayName = "${clip.displayName} (B)",
            trimStartMs = sourceSplitMs
        )

        mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
            val updated = cur.clips.toMutableList()
            updated.removeAt(targetIndex)
            updated.add(targetIndex, right)
            updated.add(targetIndex, left)
            cur.copy(clips = updated)
        }
        _selectedClipId.value = right.id
    }

    fun deleteClip(clipId: String) {
        mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
            val remaining = cur.clips.filterNot { it.id == clipId }
            cur.copy(clips = remaining)
        }
        if (_selectedClipId.value == clipId) {
            _selectedClipId.value = _project.value?.clips?.firstOrNull()?.id
        }
    }

    fun duplicateClip(clipId: String) {
        val proj = _project.value ?: return
        val idx = proj.clips.indexOfFirst { it.id == clipId }
        if (idx < 0) return
        val copy = proj.clips[idx].copy(
            id = UUID.randomUUID().toString(),
            displayName = "${proj.clips[idx].displayName} Copy"
        )
        mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
            val list = cur.clips.toMutableList()
            list.add(idx + 1, copy)
            cur.copy(clips = list)
        }
        _selectedClipId.value = copy.id
    }

    fun moveClip(fromIndex: Int, toIndex: Int) {
        val proj = _project.value ?: return
        if (fromIndex !in proj.clips.indices || toIndex !in proj.clips.indices || fromIndex == toIndex) return
        mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
            val list = cur.clips.toMutableList()
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            cur.copy(clips = list)
        }
    }

    fun updateClipTrim(clipId: String, trimStartMs: Long, trimEndMs: Long) {
        mutateClip(clipId, recordUndo = true, rebuildComposition = true) { clip ->
            val s = trimStartMs.coerceIn(0L, clip.originalDurationMs - 200L)
            val e = trimEndMs.coerceIn(s + 200L, clip.originalDurationMs)
            clip.copy(trimStartMs = s, trimEndMs = e)
        }
    }

    fun updateClipSpeed(clipId: String, speed: Float) {
        mutateClip(clipId, recordUndo = true, rebuildComposition = true) {
            it.copy(speed = speed.coerceIn(0.25f, 4.0f))
        }
    }

    fun updateClipVolume(clipId: String, volume: Float) {
        mutateClip(clipId, recordUndo = true, rebuildComposition = true) {
            it.copy(volume = volume.coerceIn(0f, 2.0f))
        }
    }

    fun updateClipBrightnessContrast(clipId: String, brightness: Float, contrast: Float) {
        mutateClip(clipId, recordUndo = true, rebuildComposition = true) {
            it.copy(
                brightness = brightness.coerceIn(-0.5f, 0.5f),
                contrast = contrast.coerceIn(-0.5f, 0.5f)
            )
        }
    }

    fun updateClipFilter(clipId: String, filter: FilterPreset) {
        mutateClip(clipId, recordUndo = true, rebuildComposition = true) {
            it.copy(filter = filter)
        }
    }

    fun updateClipZoom(clipId: String, zoom: ZoomEffectType) {
        mutateClip(clipId, recordUndo = true, rebuildComposition = true) {
            it.copy(zoomEffect = zoom)
        }
    }

    fun updateClipTransition(clipId: String, transition: TransitionType) {
        mutateClip(clipId, recordUndo = true, rebuildComposition = true) {
            it.copy(transition = transition)
        }
    }

    fun setAspectRatio(ratio: AspectRatioPreset) {
        mutateProject(recordUndo = true, rebuildComposition = true) {
            it.copy(aspectRatio = ratio)
        }
    }

    fun setExportResolution(resolution: ExportResolution) {
        mutateProject(recordUndo = false, rebuildComposition = false) {
            it.copy(exportResolution = resolution)
        }
    }

    // ---- Subtitles ----

    fun addManualSubtitle(text: String, language: SubtitleLanguage) {
        val proj = _project.value ?: return
        val total = proj.totalDurationMs.coerceAtLeast(3000L)
        val start = _playheadMs.value.coerceIn(0L, (total - 500L).coerceAtLeast(0L))
        val end = (start + 2500L).coerceAtMost(total)
        val item = SubtitleItem(
            text = text.ifBlank { if (language == SubtitleLanguage.HINDI) "यहाँ टेक्स्ट लिखें" else "Tap to edit caption" },
            language = language,
            startMs = start,
            endMs = end
        )
        mutateProject(recordUndo = true, rebuildComposition = false) { cur ->
            cur.copy(subtitles = (cur.subtitles + item).sortedBy { it.startMs })
        }
        _selectedSubtitleId.value = item.id
    }

    fun updateSubtitle(updated: SubtitleItem) {
        mutateProject(recordUndo = true, rebuildComposition = false) { cur ->
            cur.copy(
                subtitles = cur.subtitles.map { if (it.id == updated.id) updated else it }
                    .sortedBy { it.startMs }
            )
        }
    }

    fun deleteSubtitle(subId: String) {
        mutateProject(recordUndo = true, rebuildComposition = false) { cur ->
            cur.copy(subtitles = cur.subtitles.filterNot { it.id == subId })
        }
        if (_selectedSubtitleId.value == subId) {
            _selectedSubtitleId.value = _project.value?.subtitles?.firstOrNull()?.id
        }
    }

    fun generateAiSubtitles(language: SubtitleLanguage, animated: Boolean = true) {
        val proj = _project.value ?: return
        val targetClip = proj.clips.firstOrNull { it.id == _selectedClipId.value } ?: proj.clips.firstOrNull()
        if (targetClip == null) {
            _aiTaskState.value = AiTaskState.Error("Import a video clip first to generate subtitles.")
            return
        }

        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Running("Extracting clip audio for AI transcription...")
            val audioFile = SilenceDetector.extractCompactAudioForAi(getApplication(), targetClip)
            _aiTaskState.value = AiTaskState.Running("Generating ${language.label} subtitles with Gemini AI...")
            try {
                when (val res = aiEngine.generateSubtitlesFromAudio(audioFile, language, targetClip.effectiveDurationMs)) {
                    is AiSubtitleResult.Success -> {
                        val clipOffset = computeClipStartOffsetMs(proj, targetClip.id)
                        val newSubs = res.captions.map { cap ->
                            SubtitleItem(
                                text = cap.text,
                                language = language,
                                startMs = clipOffset + cap.startMs,
                                endMs = clipOffset + cap.endMs,
                                animation = if (animated) CaptionAnimation.POP_UP else CaptionAnimation.NONE,
                                fontStyle = CaptionFontStyle.STUDIO_BOLD,
                                colorHex = if (language == SubtitleLanguage.HINDI) 0xFFFFD600 else 0xFFFFFFFF
                            )
                        }
                        mutateProject(recordUndo = true, rebuildComposition = false) { cur ->
                            cur.copy(subtitles = (cur.subtitles + newSubs).sortedBy { it.startMs })
                        }
                        _selectedSubtitleId.value = newSubs.firstOrNull()?.id
                        _activeTool.value = EditorToolTab.TEXT_SUBTITLES
                        _aiTaskState.value = AiTaskState.Success(
                            "Generated ${newSubs.size} ${language.label} subtitles from audio.",
                            usedCloudAi = true
                        )
                    }
                    is AiSubtitleResult.Error -> {
                        _aiTaskState.value = AiTaskState.Error(res.message)
                    }
                }
            } finally {
                audioFile?.delete()
            }
        }
    }

    // ---- Audio & Voiceover ----

    fun updateAudioVolume(audioId: String, volume: Float) {
        mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
            cur.copy(
                audioTracks = cur.audioTracks.map {
                    if (it.id == audioId) it.copy(volume = volume.coerceIn(0f, 2.0f)) else it
                }
            )
        }
    }

    fun updateAudioTrim(audioId: String, trimStartMs: Long, trimEndMs: Long) {
        mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
            cur.copy(
                audioTracks = cur.audioTracks.map { track ->
                    if (track.id == audioId) {
                        val s = trimStartMs.coerceIn(0L, track.originalDurationMs - 300L)
                        val e = trimEndMs.coerceIn(s + 300L, track.originalDurationMs)
                        track.copy(trimStartMs = s, trimEndMs = e)
                    } else track
                }
            )
        }
    }

    fun deleteAudioTrack(audioId: String) {
        mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
            cur.copy(audioTracks = cur.audioTracks.filterNot { it.id == audioId })
        }
        if (_selectedAudioId.value == audioId) {
            _selectedAudioId.value = _project.value?.audioTracks?.firstOrNull()?.id
        }
    }

    fun startVoiceoverRecording() {
        val proj = _project.value ?: return
        val res = voiceRecorder.startRecording(proj.id)
        if (res.isFailure) {
            viewModelScope.launch {
                _events.emit(EditorUiEvent.ShowMessage("Microphone error: ${res.exceptionOrNull()?.localizedMessage}"))
            }
            return
        }
        _isRecordingVoiceover.value = true
        voiceMeterJob?.cancel()
        voiceMeterJob = viewModelScope.launch {
            while (_isRecordingVoiceover.value) {
                _voiceAmplitude.value = voiceRecorder.maxAmplitudeNormalized()
                _voiceElapsedMs.value = voiceRecorder.elapsedMs()
                delay(80L)
            }
        }
    }

    fun stopVoiceoverRecording() {
        voiceMeterJob?.cancel()
        _isRecordingVoiceover.value = false
        val proj = _project.value ?: return
        val voCount = proj.audioTracks.count { it.isVoiceover } + 1
        val result = voiceRecorder.stopRecording(_playheadMs.value, voCount)
        result.onSuccess { track ->
            mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
                cur.copy(audioTracks = cur.audioTracks + track)
            }
            _selectedAudioId.value = track.id
            viewModelScope.launch {
                _events.emit(EditorUiEvent.ShowMessage("Voiceover saved (${track.effectiveDurationMs / 1000f}s)"))
            }
        }.onFailure { err ->
            viewModelScope.launch {
                _events.emit(EditorUiEvent.ShowMessage(err.localizedMessage ?: "Failed to save voiceover."))
            }
        }
        _voiceAmplitude.value = 0f
        _voiceElapsedMs.value = 0L
    }

    // ---- Silence Removal ----

    fun removeSilenceFromSelectedClip() {
        val proj = _project.value ?: return
        val clip = proj.clips.firstOrNull { it.id == _selectedClipId.value } ?: proj.clips.firstOrNull()
        if (clip == null) {
            _aiTaskState.value = AiTaskState.Error("Import a video clip before removing silence.")
            return
        }

        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Running("Analyzing audio waveform for silent pauses...", 0f)
            when (val res = SilenceDetector.removeSilenceFromClip(
                context = getApplication(),
                clip = clip,
                onProgress = { pct ->
                    _aiTaskState.value = AiTaskState.Running("Scanning audio energy (${(pct * 100).toInt()}%)...", pct)
                }
            )) {
                is SilenceRemovalResult.Success -> {
                    mutateProject(recordUndo = true, rebuildComposition = true) { cur ->
                        val idx = cur.clips.indexOfFirst { it.id == clip.id }
                        if (idx < 0) cur else {
                            val list = cur.clips.toMutableList()
                            list.removeAt(idx)
                            list.addAll(idx, res.keptClips)
                            cur.copy(clips = list)
                        }
                    }
                    _selectedClipId.value = res.keptClips.firstOrNull()?.id
                    val secSaved = "%.1f".format(res.removedSilenceMs / 1000f)
                    _aiTaskState.value = AiTaskState.Success(
                        "Removed ${secSaved}s of silence across ${res.segmentCount} active speech segments.",
                        usedCloudAi = false
                    )
                }
                is SilenceRemovalResult.NoSilenceFound -> {
                    _aiTaskState.value = AiTaskState.Error(res.message)
                }
                is SilenceRemovalResult.Error -> {
                    _aiTaskState.value = AiTaskState.Error(res.message)
                }
            }
        }
    }

    // ---- AI Command & Reference Execution ----

    fun attachReferenceImage(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bmp = app.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                        ?: error("Could not decode reference image.")
                    val name = queryUriName(uri) ?: "Reference Image"
                    bmp to name
                }
            }
            result.onSuccess { (bmp, name) ->
                _aiReferenceBitmap.value = bmp
                _aiReferenceLabel.value = name
            }.onFailure { err ->
                _aiTaskState.value = AiTaskState.Error(err.localizedMessage ?: "Unable to load reference image.")
            }
        }
    }

    fun attachReferenceVideo(uri: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(app, uri)
                        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                        val sampleTimeUs = if (durationMs > 1000L) (durationMs * 500L) else 0L
                        val bmp = retriever.getFrameAtTime(sampleTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                            ?: retriever.getFrameAtTime(0L)
                            ?: error("Could not extract keyframe from reference video.")
                        val name = queryUriName(uri) ?: "Reference Video Frame"
                        bmp to name
                    } finally {
                        runCatching { retriever.release() }
                    }
                }
            }
            result.onSuccess { (bmp, name) ->
                _aiReferenceBitmap.value = bmp
                _aiReferenceLabel.value = name
            }.onFailure { err ->
                _aiTaskState.value = AiTaskState.Error(err.localizedMessage ?: "Unable to read reference video.")
            }
        }
    }

    fun clearReference() {
        _aiReferenceBitmap.value = null
        _aiReferenceLabel.value = null
    }

    private fun queryUriName(uri: Uri): String? {
        return runCatching {
            getApplication<Application>().contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) c.getString(idx) else null
                    } else null
                }
        }.getOrNull()
    }

    fun executeAiCommand(commandText: String) {
        val proj = _project.value ?: return
        val refBmp = _aiReferenceBitmap.value
        val refLabel = _aiReferenceLabel.value
        if (proj.clips.isEmpty() && !commandText.contains("9:16") && !commandText.contains("16:9") && !commandText.contains("1:1")) {
            _aiTaskState.value = AiTaskState.Error("Import a video clip first so edits can be applied to your timeline.")
            return
        }

        viewModelScope.launch {
            _aiTaskState.value = AiTaskState.Running(
                if (refBmp != null) "Analyzing reference + command..." else "Interpreting command..."
            )
            when (val planRes = aiEngine.planCommand(commandText, proj, refBmp, refLabel)) {
                is AiPlanResult.Error -> {
                    _aiTaskState.value = AiTaskState.Error(planRes.message)
                }
                is AiPlanResult.Success -> {
                    applyPlannedOperations(planRes.plan.summary, planRes.plan.operations, planRes.plan.usedCloudAi)
                }
            }
        }
    }

    private suspend fun applyPlannedOperations(
        summary: String,
        operations: List<AiEditOperation>,
        usedCloudAi: Boolean
    ) {
        val messages = mutableListOf<String>()
        var hadFailure = false

        for (op in operations) {
            val curProj = _project.value ?: break
            val targetClip = curProj.clips.firstOrNull { it.id == _selectedClipId.value } ?: curProj.clips.firstOrNull()

            when (op) {
                AiEditOperation.RemoveSilence -> {
                    if (targetClip == null) {
                        messages.add("No clip selected for silence removal.")
                        hadFailure = true
                    } else {
                        _aiTaskState.value = AiTaskState.Running("Analyzing audio & removing pauses...", 0f)
                        when (val res = SilenceDetector.removeSilenceFromClip(getApplication(), targetClip) { p ->
                            _aiTaskState.value = AiTaskState.Running("Scanning silence ${(p * 100).toInt()}%...", p)
                        }) {
                            is SilenceRemovalResult.Success -> {
                                mutateProject(recordUndo = true, rebuildComposition = true) { c ->
                                    val idx = c.clips.indexOfFirst { it.id == targetClip.id }
                                    if (idx < 0) c else {
                                        val list = c.clips.toMutableList()
                                        list.removeAt(idx)
                                        list.addAll(idx, res.keptClips)
                                        c.copy(clips = list)
                                    }
                                }
                                messages.add("Removed ${"%.1f".format(res.removedSilenceMs / 1000f)}s silence")
                            }
                            is SilenceRemovalResult.NoSilenceFound -> {
                                messages.add(res.message)
                            }
                            is SilenceRemovalResult.Error -> {
                                messages.add(res.message)
                                hadFailure = true
                            }
                        }
                    }
                }
                is AiEditOperation.TrimTotalDuration -> {
                    val targetMs = (op.targetSeconds * 1000L).toLong().coerceAtLeast(500L)
                    if (curProj.clips.isEmpty()) {
                        hadFailure = true
                        messages.add("No clips to trim.")
                    } else if (curProj.totalDurationMs <= targetMs) {
                        messages.add("Video is already ${"%.1f".format(curProj.totalDurationMs / 1000f)}s (shorter than ${op.targetSeconds}s).")
                    } else {
                        var remaining = targetMs
                        val trimmedList = mutableListOf<VideoClip>()
                        for (c in curProj.clips) {
                            if (remaining <= 0L) break
                            val eff = c.effectiveDurationMs
                            if (eff <= remaining) {
                                trimmedList.add(c)
                                remaining -= eff
                            } else {
                                val srcSpan = (remaining * c.speed).toLong().coerceAtLeast(100L)
                                trimmedList.add(c.copy(trimEndMs = (c.trimStartMs + srcSpan).coerceAtMost(c.originalDurationMs)))
                                remaining = 0L
                            }
                        }
                        mutateProject(recordUndo = true, rebuildComposition = true) { it.copy(clips = trimmedList) }
                        messages.add("Cut timeline to ${op.targetSeconds}s")
                    }
                }
                is AiEditOperation.SetAspectRatio -> {
                    setAspectRatio(op.ratio)
                    messages.add("Canvas ${op.ratio.label}")
                }
                is AiEditOperation.SetZoomEffect -> {
                    if (targetClip != null) {
                        updateClipZoom(targetClip.id, op.zoom)
                        messages.add("Zoom: ${op.zoom.label}")
                    }
                }
                is AiEditOperation.SetSpeed -> {
                    if (targetClip != null) {
                        updateClipSpeed(targetClip.id, op.speed)
                        messages.add("Speed ${op.speed}x")
                    }
                }
                is AiEditOperation.SetFilter -> {
                    if (targetClip != null) {
                        updateClipFilter(targetClip.id, op.filter)
                        messages.add("Filter: ${op.filter.label}")
                    }
                }
                is AiEditOperation.AdjustTone -> {
                    if (targetClip != null) {
                        updateClipBrightnessContrast(
                            targetClip.id,
                            op.brightness ?: targetClip.brightness,
                            op.contrast ?: targetClip.contrast
                        )
                        messages.add("Adjusted brightness/contrast")
                    }
                }
                is AiEditOperation.SetTransition -> {
                    if (targetClip != null) {
                        updateClipTransition(targetClip.id, op.transition)
                        messages.add("Transition: ${op.transition.label}")
                    }
                }
                is AiEditOperation.GenerateSubtitles -> {
                    if (targetClip == null) {
                        hadFailure = true
                        messages.add("No clip to transcribe.")
                    } else {
                        _aiTaskState.value = AiTaskState.Running("Transcribing audio for ${op.language.label} subtitles...")
                        val audioFile = SilenceDetector.extractCompactAudioForAi(getApplication(), targetClip)
                        try {
                            when (val subRes = aiEngine.generateSubtitlesFromAudio(audioFile, op.language, targetClip.effectiveDurationMs)) {
                                is AiSubtitleResult.Success -> {
                                    val offset = computeClipStartOffsetMs(curProj, targetClip.id)
                                    val subs = subRes.captions.map { cap ->
                                        SubtitleItem(
                                            text = cap.text,
                                            language = op.language,
                                            startMs = offset + cap.startMs,
                                            endMs = offset + cap.endMs,
                                            animation = if (op.animated) CaptionAnimation.POP_UP else CaptionAnimation.NONE,
                                            colorHex = if (op.language == SubtitleLanguage.HINDI) 0xFFFFD600 else 0xFFFFFFFF
                                        )
                                    }
                                    mutateProject(recordUndo = true, rebuildComposition = false) { c ->
                                        c.copy(subtitles = (c.subtitles + subs).sortedBy { it.startMs })
                                    }
                                    messages.add("Added ${subs.size} ${op.language.label} captions")
                                }
                                is AiSubtitleResult.Error -> {
                                    hadFailure = true
                                    messages.add(subRes.message)
                                }
                            }
                        } finally {
                            audioFile?.delete()
                        }
                    }
                }
                AiEditOperation.OpenMusicPicker -> {
                    _events.emit(EditorUiEvent.RequestMusicPicker)
                    messages.add("Opened audio picker to import background music")
                }
                AiEditOperation.OpenVoiceoverRecorder -> {
                    _activeTool.value = EditorToolTab.VOICEOVER
                    _events.emit(EditorUiEvent.OpenVoiceoverTab)
                    messages.add("Opened Voiceover recorder")
                }
                is AiEditOperation.SetAudioVolume -> {
                    if (op.videoVolume != null && targetClip != null) {
                        updateClipVolume(targetClip.id, op.videoVolume)
                    }
                    if (op.musicVolume != null) {
                        curProj.audioTracks.firstOrNull()?.let { track ->
                            updateAudioVolume(track.id, op.musicVolume)
                        }
                    }
                    messages.add("Updated audio volume")
                }
                is AiEditOperation.Unsupported -> {
                    hadFailure = true
                    messages.add(op.reason)
                }
            }
        }

        val finalText = if (messages.isNotEmpty()) messages.joinToString(" • ") else summary
        _aiTaskState.value = if (hadFailure && messages.size == 1) {
            AiTaskState.Error(finalText)
        } else {
            AiTaskState.Success(finalText, usedCloudAi = usedCloudAi)
        }
    }

    fun dismissAiStatus() {
        _aiTaskState.value = AiTaskState.Idle
    }

    // ---- Export ----

    fun startExport(resolution: ExportResolution) {
        val proj = _project.value ?: return
        setExportResolution(resolution)
        videoEngine.startExport(proj, resolution, viewModelScope) { state ->
            _exportState.value = state
            if (state is ExportState.Completed) {
                refreshExportedFiles()
            }
        }
    }

    fun cancelExport() {
        videoEngine.cancelExport()
        _exportState.value = ExportState.Idle
    }

    fun resetExportState() {
        _exportState.value = ExportState.Idle
    }

    // ---- Undo / Redo ----

    fun undo() {
        val current = _project.value ?: return
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(current)
        _project.value = prev
        _compositionVersion.value++
        updateUndoFlags()
        scheduleAutosave(prev)
    }

    fun redo() {
        val current = _project.value ?: return
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(current)
        _project.value = next
        _compositionVersion.value++
        updateUndoFlags()
        scheduleAutosave(next)
    }

    private fun mutateClip(
        clipId: String,
        recordUndo: Boolean,
        rebuildComposition: Boolean,
        transform: (VideoClip) -> VideoClip
    ) {
        mutateProject(recordUndo, rebuildComposition) { cur ->
            cur.copy(clips = cur.clips.map { if (it.id == clipId) transform(it) else it })
        }
    }

    private fun mutateProject(
        recordUndo: Boolean,
        rebuildComposition: Boolean,
        transform: (VideoProject) -> VideoProject
    ) {
        val cur = _project.value ?: return
        val next = transform(cur)
        if (next == cur) return

        if (recordUndo) {
            if (undoStack.size >= 25) undoStack.removeFirst()
            undoStack.addLast(cur)
            redoStack.clear()
            updateUndoFlags()
        }
        _project.value = next
        if (rebuildComposition) {
            _compositionVersion.value++
        }
        scheduleAutosave(next)
    }

    private fun updateUndoFlags() {
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
    }

    private fun scheduleAutosave(proj: VideoProject) {
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(450L)
            runCatching { repository.saveProject(proj) }
                .onFailure { Log.e(TAG, "Autosave failed", it) }
        }
    }

    private fun computeClipStartOffsetMs(project: VideoProject, clipId: String): Long {
        var acc = 0L
        for (c in project.clips) {
            if (c.id == clipId) return acc
            acc += c.effectiveDurationMs
        }
        return 0L
    }

    override fun onCleared() {
        super.onCleared()
        videoEngine.cancelExport()
        voiceRecorder.cancelRecording()
    }
}
