package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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

private val QUICK_AI_COMMANDS = listOf(
    "Is reference jaisa cinematic edit karo",
    "Match this reference style & aspect ratio",
    "Remove silent parts",
    "Cut this video to 30 seconds",
    "Add Hindi subtitles",
    "Make an Instagram Reel",
    "Add zoom effects",
    "Slow motion 0.5x",
    "Convert to 9:16",
    "Add animated captions",
    "Add background music",
    "खामोशी हटाओ"
)

@Composable
fun AiCommandInspector(
    aiTaskState: AiTaskState,
    referenceBitmap: Bitmap?,
    referenceLabel: String?,
    onRunCommand: (String) -> Unit,
    onRemoveSilenceDirect: () -> Unit,
    onAttachReferenceImage: () -> Unit,
    onAttachReferenceVideo: () -> Unit,
    onClearReference: () -> Unit,
    onOpenFullSheet: () -> Unit,
    onDismissStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    var promptText by remember { mutableStateOf("") }
    val isRunning = aiTaskState is AiTaskState.Running

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Attached Reference Preview Chip (when user attached a reference photo/video)
        if (referenceBitmap != null) {
            ReferencePreviewChip(
                bitmap = referenceBitmap,
                label = referenceLabel ?: "Reference",
                onClear = onClearReference
            )
        }

        // AI Command Input Row + Reference Attach + Send
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it },
                placeholder = {
                    Text(
                        text = if (referenceBitmap != null) {
                            "Command for this reference... (Hindi/English)"
                        } else {
                            "AI Command (Hindi/English) + Ref..."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        maxLines = 1
                    )
                },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = AiIndigo,
                        modifier = Modifier.size(18.dp)
                    )
                },
                trailingIcon = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onAttachReferenceImage,
                            enabled = !isRunning,
                            modifier = Modifier
                                .size(36.dp)
                                .testTag("attach_reference_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddPhotoAlternate,
                                contentDescription = "Attach reference photo or frame",
                                tint = if (referenceBitmap != null) ElectricCyan else TextSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = onOpenFullSheet,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.OpenInFull,
                                contentDescription = "Expand AI Command & Reference panel",
                                tint = TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                },
                singleLine = true,
                enabled = !isRunning,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if ((promptText.isNotBlank() || referenceBitmap != null) && !isRunning) {
                            val cmd = promptText
                            promptText = ""
                            onRunCommand(cmd)
                        }
                    }
                ),
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = StudioBorder,
                    focusedContainerColor = StudioSurfaceElevated,
                    unfocusedContainerColor = StudioSurfaceElevated,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("ai_command_input")
            )

            val canSend = (promptText.isNotBlank() || referenceBitmap != null) && !isRunning
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            if (canSend) {
                                listOf(ElectricCyan, AiIndigo)
                            } else {
                                listOf(StudioSurfaceElevated, StudioSurfaceElevated)
                            }
                        )
                    )
                    .clickable(enabled = canSend) {
                        val cmd = promptText
                        promptText = ""
                        onRunCommand(cmd)
                    }
                    .testTag("ai_command_send_button"),
                contentAlignment = Alignment.Center
            ) {
                if (isRunning) {
                    CircularProgressIndicator(
                        color = ElectricCyan,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Execute AI command",
                        tint = if (canSend) ObsidianBg else TextMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Quick Reference + Command Chips
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(end = 8.dp)
        ) {
            item {
                Surface(
                    color = AiIndigo.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, AiIndigo),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(enabled = !isRunning, onClick = onAttachReferenceImage)
                        .testTag("chip_attach_ref_photo")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(14.dp))
                        Text("+ Ref Photo", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                    }
                }
            }

            item {
                Surface(
                    color = AiIndigo.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, AiIndigo),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(enabled = !isRunning, onClick = onAttachReferenceVideo)
                        .testTag("chip_attach_ref_video")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(14.dp))
                        Text("+ Ref Video", style = MaterialTheme.typography.labelMedium, color = TextPrimary)
                    }
                }
            }

            item {
                Surface(
                    color = ElectricCyan.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(enabled = !isRunning, onClick = onRemoveSilenceDirect)
                        .testTag("quick_remove_silence_chip")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Default.GraphicEq, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(14.dp))
                        Text("Auto Cut Silence", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                    }
                }
            }

            items(QUICK_AI_COMMANDS) { suggestion ->
                Surface(
                    color = StudioSurfaceElevated,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, StudioBorder),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(enabled = !isRunning) { onRunCommand(suggestion) }
                ) {
                    Text(
                        text = suggestion,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }

        AiStatusBanner(aiTaskState = aiTaskState, onDismissStatus = onDismissStatus)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiCommandReferenceSheet(
    aiTaskState: AiTaskState,
    referenceBitmap: Bitmap?,
    referenceLabel: String?,
    onRunCommand: (String) -> Unit,
    onAttachReferenceImage: () -> Unit,
    onAttachReferenceVideo: () -> Unit,
    onClearReference: () -> Unit,
    onDismissStatus: () -> Unit,
    onDismiss: () -> Unit
) {
    var promptText by remember { mutableStateOf("") }
    val isRunning = aiTaskState is AiTaskState.Running
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = StudioSurface,
        contentColor = TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("AI Command + Reference Studio", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    Text("Attach a Reference Photo/Video & type Hindi/English edit command", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                }
            }

            // Reference Attachment Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onAttachReferenceImage,
                    enabled = !isRunning,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = ElectricCyan, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reference Photo", color = TextPrimary)
                }
                OutlinedButton(
                    onClick = onAttachReferenceVideo,
                    enabled = !isRunning,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = AiIndigo, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reference Video", color = TextPrimary)
                }
            }

            if (referenceBitmap != null) {
                ReferencePreviewChip(
                    bitmap = referenceBitmap,
                    label = referenceLabel ?: "Attached Reference",
                    onClear = onClearReference
                )
            }

            OutlinedTextField(
                value = promptText,
                onValueChange = { promptText = it },
                label = { Text("Command (Hindi / Hinglish / English)") },
                placeholder = { Text("e.g. Is reference jaisa cinematic reel banao, 30s cut aur Hindi captions") },
                minLines = 2,
                maxLines = 4,
                enabled = !isRunning,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = StudioBorder,
                    focusedContainerColor = StudioSurfaceElevated,
                    unfocusedContainerColor = StudioSurfaceElevated,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(QUICK_AI_COMMANDS) { suggestion ->
                    Surface(
                        color = StudioSurfaceElevated,
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, StudioBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .clickable(enabled = !isRunning) {
                                promptText = suggestion
                            }
                    ) {
                        Text(
                            text = suggestion,
                            style = MaterialTheme.typography.labelMedium,
                            color = TextPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            AiStatusBanner(aiTaskState = aiTaskState, onDismissStatus = onDismissStatus)

            val canRun = (promptText.isNotBlank() || referenceBitmap != null) && !isRunning
            Surface(
                color = if (canRun) ElectricCyan else StudioSurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = canRun) {
                        val cmd = promptText
                        promptText = ""
                        onRunCommand(cmd)
                    }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isRunning) {
                        CircularProgressIndicator(color = ElectricCyan, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Applying AI Edits...", color = TextPrimary)
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = if (canRun) ObsidianBg else TextMuted)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (referenceBitmap != null) "Apply Reference + AI Edit" else "Run AI Command",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (canRun) ObsidianBg else TextMuted
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ReferencePreviewChip(
    bitmap: Bitmap,
    label: String,
    onClear: () -> Unit
) {
    Surface(
        color = AiIndigo.copy(alpha = 0.2f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Attached visual reference",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(6.dp))
            )
            Column(modifier = Modifier.weight(1f)) {
                Text("Reference Attached", style = MaterialTheme.typography.labelMedium, color = ElectricCyan)
                Text(label, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Remove reference", tint = TextSecondary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun AiStatusBanner(
    aiTaskState: AiTaskState,
    onDismissStatus: () -> Unit
) {
    when (aiTaskState) {
        AiTaskState.Idle -> Unit
        is AiTaskState.Running -> {
            Surface(
                color = AiIndigo.copy(alpha = 0.16f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, AiIndigo.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            color = ElectricCyan,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(aiTaskState.status, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    }
                    if (aiTaskState.progress != null) {
                        LinearProgressIndicator(
                            progress = { aiTaskState.progress },
                            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)),
                            color = ElectricCyan,
                            trackColor = ObsidianBg
                        )
                    }
                }
            }
        }
        is AiTaskState.Success -> {
            Surface(
                color = ExportGreen.copy(alpha = 0.13f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ExportGreen.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = ExportGreen, modifier = Modifier.size(16.dp))
                        Column {
                            Text(aiTaskState.message, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                            Text(
                                text = if (aiTaskState.usedCloudAi) "Processed via Gemini AI" else "Processed locally on-device",
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary
                            )
                        }
                    }
                    IconButton(onClick = onDismissStatus, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
        is AiTaskState.Error -> {
            Surface(
                color = CutCoral.copy(alpha = 0.13f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CutCoral.copy(alpha = 0.6f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = CutCoral, modifier = Modifier.size(16.dp))
                        Text(aiTaskState.message, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    }
                    IconButton(onClick = onDismissStatus, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = TextSecondary, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
