package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.model.AssistantResponseState
import com.example.model.ChatMessage
import com.example.model.DeviceTelemetry
import com.example.model.LanguageMode
import com.example.model.MemorySuggestion
import com.example.model.MessageRole
import com.example.model.OrbPhase
import com.example.model.ProposedActionStatus
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.ui.components.JaniyaOrbVisualizer
import com.example.ui.viewmodel.JaniyaViewModel

@Composable
fun AssistantScreen(
    viewModel: JaniyaViewModel,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val profileState by viewModel.profileState.collectAsStateWithLifecycle()
    val messagesState by viewModel.messagesState.collectAsStateWithLifecycle()
    val isListening by viewModel.isListening.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val partialTranscript by viewModel.partialTranscript.collectAsStateWithLifecycle()
    val rmsDb by viewModel.rmsDb.collectAsStateWithLifecycle()
    val voiceError by viewModel.voiceError.collectAsStateWithLifecycle()
    val responseState by viewModel.responseState.collectAsStateWithLifecycle()
    val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
    val attachedUri by viewModel.attachedImageUri.collectAsStateWithLifecycle()
    val pendingMemory by viewModel.pendingMemorySuggestion.collectAsStateWithLifecycle()
    val orbPhase by viewModel.orbPhase.collectAsStateWithLifecycle()
    val wakeWordStatus by viewModel.wakeWordStatus.collectAsStateWithLifecycle()

    val profile = (profileState as? UiState.Success)?.data
    val selectedLanguage = LanguageMode.fromRaw(profile?.preferredLanguage)

    var inputText by rememberSaveable { mutableStateOf("") }
    var micPermissionDenied by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                micPermissionDenied = false
                viewModel.startVoiceInput()
            } else {
                micPermissionDenied = true
            }
        }
    )

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> viewModel.attachImage(uri) }
    )

    fun handleMicTrigger() {
        when {
            isSpeaking || responseState is AssistantResponseState.Thinking || responseState is AssistantResponseState.Streaming -> {
                viewModel.interruptSpeechOrTask()
            }
            isListening -> {
                viewModel.stopVoiceInput()
            }
            else -> {
                val hasMic = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    micPermissionDenied = false
                    viewModel.startVoiceInput()
                } else {
                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    val statusText = when {
        wakeWordStatus != null -> wakeWordStatus!!
        orbPhase == OrbPhase.LISTENING && partialTranscript.isNotBlank() -> "\"$partialTranscript\""
        orbPhase == OrbPhase.LISTENING -> "Listening (${selectedLanguage.shortLabel})…"
        orbPhase == OrbPhase.THINKING -> "Janiya is thinking…"
        orbPhase == OrbPhase.SPEAKING -> "Speaking — tap to interrupt"
        profile?.continuousListening == true && profile.wakeWordEnabled -> "Ready • \"Hey Janiya\" active"
        else -> "Tap orb to speak"
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 840.dp

        if (isWide) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Left Control Deck Pane
                Column(
                    modifier = Modifier
                        .width(320.dp)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        TelemetryStrip(telemetry = telemetry, onRefresh = viewModel::refreshTelemetry)
                        Spacer(modifier = Modifier.height(16.dp))
                        JaniyaOrbVisualizer(
                            phase = orbPhase,
                            rmsLevel = rmsDb,
                            statusText = statusText,
                            orbSize = 180.dp,
                            onOrbClick = ::handleMicTrigger,
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        LanguageQuickRow(
                            selected = selectedLanguage,
                            onSelect = viewModel::updateLanguage,
                        )
                    }

                    QuickPromptsColumn(
                        onPromptClick = { viewModel.sendPrompt(it) },
                        onPickImage = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                    )
                }

                // Right Conversation Pane
                ConversationPane(
                    messagesState = messagesState,
                    responseState = responseState,
                    isSpeaking = isSpeaking,
                    voiceError = voiceError,
                    micPermissionDenied = micPermissionDenied,
                    pendingMemory = pendingMemory,
                    attachedUri = attachedUri,
                    inputText = inputText,
                    onInputChange = { inputText = it },
                    onSend = {
                        val toSend = inputText
                        inputText = ""
                        viewModel.sendPrompt(toSend)
                    },
                    onPickImage = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onClearAttachment = { viewModel.attachImage(null) },
                    onMicClick = ::handleMicTrigger,
                    onInterrupt = viewModel::interruptSpeechOrTask,
                    onDismissVoiceError = viewModel::clearVoiceError,
                    onRequestMicPermission = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    onApproveAction = viewModel::approveAction,
                    onCancelAction = viewModel::cancelAction,
                    onSaveMemory = viewModel::approveMemorySuggestion,
                    onDismissMemory = viewModel::dismissMemorySuggestion,
                    onQuickPrompt = { viewModel.sendPrompt(it) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(modifier = Modifier.height(6.dp))
                TelemetryStrip(telemetry = telemetry, onRefresh = viewModel::refreshTelemetry)
                Spacer(modifier = Modifier.height(6.dp))
                JaniyaOrbVisualizer(
                    phase = orbPhase,
                    rmsLevel = rmsDb,
                    statusText = statusText,
                    orbSize = 124.dp,
                    onOrbClick = ::handleMicTrigger,
                )
                Spacer(modifier = Modifier.height(6.dp))
                LanguageQuickRow(
                    selected = selectedLanguage,
                    onSelect = viewModel::updateLanguage,
                )
                Spacer(modifier = Modifier.height(6.dp))

                ConversationPane(
                    messagesState = messagesState,
                    responseState = responseState,
                    isSpeaking = isSpeaking,
                    voiceError = voiceError,
                    micPermissionDenied = micPermissionDenied,
                    pendingMemory = pendingMemory,
                    attachedUri = attachedUri,
                    inputText = inputText,
                    onInputChange = { inputText = it },
                    onSend = {
                        val toSend = inputText
                        inputText = ""
                        viewModel.sendPrompt(toSend)
                    },
                    onPickImage = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onClearAttachment = { viewModel.attachImage(null) },
                    onMicClick = ::handleMicTrigger,
                    onInterrupt = viewModel::interruptSpeechOrTask,
                    onDismissVoiceError = viewModel::clearVoiceError,
                    onRequestMicPermission = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                    onApproveAction = viewModel::approveAction,
                    onCancelAction = viewModel::cancelAction,
                    onSaveMemory = viewModel::approveMemorySuggestion,
                    onDismissMemory = viewModel::dismissMemorySuggestion,
                    onQuickPrompt = { viewModel.sendPrompt(it) },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun TelemetryStrip(
    telemetry: DeviceTelemetry,
    onRefresh: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .clickable(onClick = onRefresh)
            .testTag("telemetry_strip"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        TelemetryChip(
            icon = if (telemetry.charging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
            text = "${telemetry.batteryPercent}%",
        )
        TelemetryChip(
            icon = Icons.Filled.Memory,
            text = "RAM ${telemetry.ramUsedMb}/${telemetry.ramTotalMb}MB",
        )
        TelemetryChip(
            icon = Icons.Filled.Storage,
            text = "${"%.1f".format(telemetry.storageFreeGb)}GB free",
        )
        TelemetryChip(
            icon = Icons.Filled.Wifi,
            text = telemetry.networkStatus,
        )
    }
}

@Composable
private fun TelemetryChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LanguageQuickRow(
    selected: LanguageMode,
    onSelect: (LanguageMode) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        LanguageMode.entries.forEach { mode ->
            FilterChip(
                selected = selected == mode,
                onClick = { onSelect(mode) },
                label = {
                    Text(
                        text = mode.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.testTag("lang_chip_${mode.name.lowercase()}"),
            )
        }
    }
}

@Composable
private fun QuickPromptsColumn(
    onPromptClick: (String) -> Unit,
    onPickImage: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.8f)
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "QUICK COMMANDS",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            TextButton(onClick = { onPromptClick("Check my device battery, RAM, and storage status.") }) {
                Text("Check device diagnostics", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = { onPromptClick("Set a 5 minute timer for me.") }) {
                Text("Set 5-minute timer", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onPickImage) {
                Text("Analyze a screenshot", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = { onPromptClick("Kohomada Janiya? Mata ada productivity plan ekak hadanna udaw karanna.") }) {
                Text("Try Singlish command", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ConversationPane(
    messagesState: UiState<List<ChatMessage>>,
    responseState: AssistantResponseState,
    isSpeaking: Boolean,
    voiceError: String?,
    micPermissionDenied: Boolean,
    pendingMemory: MemorySuggestion?,
    attachedUri: Uri?,
    inputText: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onPickImage: () -> Unit,
    onClearAttachment: () -> Unit,
    onMicClick: () -> Unit,
    onInterrupt: () -> Unit,
    onDismissVoiceError: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onApproveAction: (ChatMessage) -> Unit,
    onCancelAction: (ChatMessage) -> Unit,
    onSaveMemory: (MemorySuggestion) -> Unit,
    onDismissMemory: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val messages = (messagesState as? UiState.Success)?.data.orEmpty()

    LaunchedEffect(messages.size, responseState) {
        val total = messages.size + if (responseState !is AssistantResponseState.Idle) 1 else 0
        if (total > 0) {
            listState.animateScrollToItem(total - 1)
        }
    }

    Column(modifier = modifier) {
        if (micPermissionDenied) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.mic_permission_needed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRequestMicPermission) {
                        Text("Allow")
                    }
                }
            }
        }

        if (voiceError != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = voiceError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismissVoiceError) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss voice notice")
                    }
                }
            }
        }

        // Messages list
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (messagesState) {
                UiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                is UiState.Error -> {
                    Text(
                        text = messagesState.message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(16.dp),
                    )
                }
                is UiState.Success -> {
                    if (messages.isEmpty() && responseState is AssistantResponseState.Idle) {
                        EmptyAssistantPrompt(
                            onQuickPrompt = onQuickPrompt,
                            onPickImage = onPickImage,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(messages, key = { it.id }) { msg ->
                                MessageBubble(
                                    message = msg,
                                    onApproveAction = { onApproveAction(msg) },
                                    onCancelAction = { onCancelAction(msg) },
                                )
                            }

                            when (responseState) {
                                AssistantResponseState.Thinking -> {
                                    item(key = "thinking_indicator") {
                                        ThinkingBubble(onCancel = onInterrupt)
                                    }
                                }
                                is AssistantResponseState.Streaming -> {
                                    item(key = "streaming_bubble") {
                                        StreamingAssistantBubble(
                                            text = responseState.partialText,
                                            onCancel = onInterrupt,
                                        )
                                    }
                                }
                                is AssistantResponseState.Error -> {
                                    item(key = "ai_error_bubble") {
                                        Card(
                                            colors = CardDefaults.cardColors(
                                                containerColor = MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                                            ),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                                        ) {
                                            Text(
                                                text = responseState.message,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.padding(12.dp),
                                            )
                                        }
                                    }
                                }
                                AssistantResponseState.Idle -> Unit
                            }
                        }
                    }
                }
            }
        }

        // Memory Approval Banner
        AnimatedVisibility(visible = pendingMemory != null) {
            pendingMemory?.let { suggestion ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    ),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.BookmarkAdd,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Save to Janiya Memory?",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${suggestion.title}: ${suggestion.content}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onSaveMemory(suggestion) },
                                modifier = Modifier.testTag("approve_memory_button"),
                            ) {
                                Text("Save")
                            }
                            OutlinedButton(
                                onClick = onDismissMemory,
                                modifier = Modifier.testTag("dismiss_memory_button"),
                            ) {
                                Text("Dismiss")
                            }
                        }
                    }
                }
            }
        }

        // Attached Screenshot Preview
        AnimatedVisibility(visible = attachedUri != null) {
            attachedUri?.let { uri ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AsyncImage(
                            model = uri,
                            contentDescription = "Attached screenshot preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Image attached for Gemini Vision analysis",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(onClick = onClearAttachment) {
                            Icon(Icons.Filled.Close, contentDescription = "Remove attached image")
                        }
                    }
                }
            }
        }

        // Composer Row
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp, bottom = 8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onPickImage,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("attach_image_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AddPhotoAlternate,
                        contentDescription = stringResource(R.string.attach_screenshot),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = onInputChange,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.input_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = false,
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                        unfocusedBorderColor = androidx.compose.ui.graphics.Color.Transparent,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_input_field"),
                )

                val showStop = isSpeaking ||
                    responseState is AssistantResponseState.Thinking ||
                    responseState is AssistantResponseState.Streaming

                IconButton(
                    onClick = onMicClick,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(
                            if (showStop) MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                        )
                        .testTag("mic_action_button"),
                ) {
                    Icon(
                        imageVector = if (showStop) Icons.Filled.Stop else Icons.Filled.Mic,
                        contentDescription = if (showStop) stringResource(R.string.voice_interrupt)
                        else stringResource(R.string.voice_listen),
                        tint = if (showStop) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(
                    onClick = onSend,
                    enabled = inputText.isNotBlank() || attachedUri != null,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(CircleShape)
                        .background(
                            if (inputText.isNotBlank() || attachedUri != null) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                        .testTag("send_message_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = stringResource(R.string.send_message),
                        tint = if (inputText.isNotBlank() || attachedUri != null) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyAssistantPrompt(
    onQuickPrompt: (String) -> Unit,
    onPickImage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .widthIn(max = 420.dp)
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Janiya AI Online",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = "Speak or type in English, Sinhala (සිංහල), or Singlish. Attach a screenshot to analyze UI elements, or ask Janiya to run safe device actions.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState()),
        ) {
            OutlinedButton(onClick = { onQuickPrompt("Check my device battery, RAM, and storage status.") }) {
                Text("Device Status")
            }
            OutlinedButton(onClick = onPickImage) {
                Text("Analyze Screenshot")
            }
            OutlinedButton(onClick = { onQuickPrompt("Mata ada dawasata quick plan ekak hadanna.") }) {
                Text("Singlish Chat")
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    onApproveAction: () -> Unit,
    onCancelAction: () -> Unit,
) {
    val isUser = message.role == MessageRole.USER.name
    val align = if (isUser) Alignment.End else Alignment.Start
    val containerColor = if (isUser) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val borderColor = if (isUser) {
        MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = align,
    ) {
        Card(
            colors = CardDefaults.cardColors(containerColor = containerColor),
            border = BorderStroke(1.dp, borderColor),
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp,
            ),
            modifier = Modifier.widthIn(max = 560.dp),
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = if (isUser) "YOU" else "JANIYA AI",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUser) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    )
                    if (message.hasAttachment) {
                        Text(
                            text = "• Vision",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                val actionType = message.proposedActionType
                val actionLabel = message.proposedActionLabel
                val actionStatus = ProposedActionStatus.fromRaw(message.proposedActionStatus)
                if (!actionType.isNullOrBlank() && !actionLabel.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = "ACTION CONFIRMATION • $actionType",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = actionLabel,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            if (!message.proposedActionPayload.isNullOrBlank()) {
                                Text(
                                    text = message.proposedActionPayload,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            when (actionStatus) {
                                ProposedActionStatus.PENDING, null -> {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = onApproveAction,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                            ),
                                            modifier = Modifier.testTag("approve_action_button"),
                                        ) {
                                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Execute")
                                        }
                                        OutlinedButton(
                                            onClick = onCancelAction,
                                            modifier = Modifier.testTag("cancel_action_button"),
                                        ) {
                                            Text("Cancel")
                                        }
                                    }
                                }
                                ProposedActionStatus.EXECUTED, ProposedActionStatus.APPROVED -> {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.tertiary,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "Executed",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.tertiary,
                                        )
                                    }
                                }
                                ProposedActionStatus.CANCELLED -> {
                                    Text(
                                        text = "Cancelled",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThinkingBubble(onCancel: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = "Janiya is processing…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TextButton(onClick = onCancel) {
                Text("Cancel")
            }
        }
    }
}

@Composable
private fun StreamingAssistantBubble(
    text: String,
    onCancel: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
        modifier = Modifier.widthIn(max = 560.dp),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "JANIYA AI • STREAMING",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = onCancel) {
                    Text("Stop")
                }
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
