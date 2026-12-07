package com.example.ui.viewmodel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.JaniyaAiEngine
import com.example.data.JaniyaRepository
import com.example.model.ActivityLog
import com.example.model.ActivityStatus
import com.example.model.AssistantResponseState
import com.example.model.ChatMessage
import com.example.model.DeviceTelemetry
import com.example.model.LanguageMode
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.MemorySuggestion
import com.example.model.MessageRole
import com.example.model.OrbPhase
import com.example.model.ProposedActionStatus
import com.example.model.ThemeMode
import com.example.model.UiState
import com.example.model.UserProfile
import com.example.tools.AndroidToolsController
import com.example.voice.VoiceManager
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "JaniyaViewModel"

class JaniyaViewModel(
    private val repository: JaniyaRepository,
    private val aiEngine: JaniyaAiEngine,
    private val voiceManager: VoiceManager,
    private val appContext: Context,
    private val currentUserId: String,
    private val currentUserDisplayName: String,
) : ViewModel() {

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFlowError("profile", error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val messagesState: StateFlow<UiState<List<ChatMessage>>> = repository.observeMessages(currentUserId)
        .map<List<ChatMessage>, UiState<List<ChatMessage>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFlowError("messages", error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val memoriesState: StateFlow<UiState<List<MemoryItem>>> = repository.observeMemories(currentUserId)
        .map<List<MemoryItem>, UiState<List<MemoryItem>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFlowError("memories", error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val activityLogsState: StateFlow<UiState<List<ActivityLog>>> = repository.observeActivityLogs(currentUserId)
        .map<List<ActivityLog>, UiState<List<ActivityLog>>> { UiState.Success(it) }
        .catch { error -> emit(unwrapFlowError("activity_logs", error)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val isListening: StateFlow<Boolean> = voiceManager.isListening
    val isSpeaking: StateFlow<Boolean> = voiceManager.isSpeaking
    val partialTranscript: StateFlow<String> = voiceManager.partialTranscript
    val rmsDb: StateFlow<Float> = voiceManager.rmsDb
    val voiceError: StateFlow<String?> = voiceManager.voiceError
    val isSpeechAvailable: Boolean get() = voiceManager.isSpeechRecognitionAvailable

    private val _responseState = MutableStateFlow<AssistantResponseState>(AssistantResponseState.Idle)
    val responseState: StateFlow<AssistantResponseState> = _responseState.asStateFlow()

    private val _telemetry = MutableStateFlow(AndroidToolsController.readTelemetry(appContext))
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val _attachedImageUri = MutableStateFlow<Uri?>(null)
    val attachedImageUri: StateFlow<Uri?> = _attachedImageUri.asStateFlow()

    private val _attachedBitmap = MutableStateFlow<Bitmap?>(null)
    val attachedBitmap: StateFlow<Bitmap?> = _attachedBitmap.asStateFlow()

    private val _pendingMemorySuggestion = MutableStateFlow<MemorySuggestion?>(null)
    val pendingMemorySuggestion: StateFlow<MemorySuggestion?> = _pendingMemorySuggestion.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _wakeWordStatus = MutableStateFlow<String?>(null)
    val wakeWordStatus: StateFlow<String?> = _wakeWordStatus.asStateFlow()

    val orbPhase: StateFlow<OrbPhase> = combine(
        isListening,
        isSpeaking,
        _responseState
    ) { listening, speaking, resp ->
        when {
            listening -> OrbPhase.LISTENING
            resp is AssistantResponseState.Thinking || resp is AssistantResponseState.Streaming -> OrbPhase.THINKING
            speaking -> OrbPhase.SPEAKING
            else -> OrbPhase.IDLE
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), OrbPhase.IDLE)

    private var activeGenerationJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureProfileExists(currentUserId, currentUserDisplayName)
        }
        viewModelScope.launch {
            while (true) {
                _telemetry.value = AndroidToolsController.readTelemetry(appContext)
                delay(10_000L)
            }
        }
    }

    private fun currentProfile(): UserProfile? =
        (profileState.value as? UiState.Success)?.data

    private fun currentLanguage(): LanguageMode =
        LanguageMode.fromRaw(currentProfile()?.preferredLanguage)

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun clearVoiceError() {
        voiceManager.clearError()
    }

    fun refreshTelemetry() {
        _telemetry.value = AndroidToolsController.readTelemetry(appContext)
    }

    fun attachImage(uri: Uri?) {
        if (uri == null) {
            _attachedImageUri.value = null
            _attachedBitmap.value = null
            return
        }
        _attachedImageUri.value = uri
        viewModelScope.launch {
            val decoded = withContext(Dispatchers.IO) {
                decodeScaledBitmap(uri)
            }
            if (decoded == null) {
                _statusBanner.value = "Could not load selected image."
                _attachedImageUri.value = null
            } else {
                _attachedBitmap.value = decoded
            }
        }
    }

    private fun decodeScaledBitmap(uri: Uri): Bitmap? {
        return try {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                val raw = BitmapFactory.decodeStream(stream) ?: return null
                val maxDim = 1280
                if (raw.width <= maxDim && raw.height <= maxDim) {
                    raw
                } else {
                    val ratio = minOf(maxDim.toFloat() / raw.width, maxDim.toFloat() / raw.height)
                    Bitmap.createScaledBitmap(
                        raw,
                        (raw.width * ratio).toInt().coerceAtLeast(1),
                        (raw.height * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode bitmap", e)
            null
        }
    }

    fun startVoiceInput() {
        _wakeWordStatus.value = null
        val profile = currentProfile()
        val lang = currentLanguage()
        voiceManager.startListening(lang) { transcript ->
            handleVoiceTranscript(transcript, profile)
        }
    }

    fun stopVoiceInput() {
        _wakeWordStatus.value = null
        voiceManager.stopListening()
    }

    fun interruptSpeechOrTask() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        voiceManager.stopSpeaking()
        voiceManager.stopListening()
        _wakeWordStatus.value = null
        if (_responseState.value is AssistantResponseState.Thinking ||
            _responseState.value is AssistantResponseState.Streaming
        ) {
            _responseState.value = AssistantResponseState.Idle
            viewModelScope.launch {
                repository.logActivity(
                    userId = currentUserId,
                    actionType = "TASK_CANCELLED",
                    summary = "Active assistant task cancelled by user",
                    status = ActivityStatus.CANCELLED,
                )
            }
        }
    }

    private fun handleVoiceTranscript(transcript: String, profile: UserProfile?) {
        val wakeEnabled = profile?.wakeWordEnabled == true
        val continuous = profile?.continuousListening == true

        if (wakeEnabled && continuous) {
            val lower = transcript.lowercase()
            val wakeIndex = lower.indexOf("hey janiya").takeIf { it >= 0 }
                ?: lower.indexOf("janiya").takeIf { it >= 0 }
            if (wakeIndex == null) {
                _wakeWordStatus.value = "Heard \"$transcript\" — say \"Hey Janiya\" to activate"
                viewModelScope.launch {
                    delay(450L)
                    if (currentProfile()?.continuousListening == true) {
                        startVoiceInput()
                    }
                }
                return
            }
            val cleaned = transcript
                .replace(Regex("(?i).*?\\b(hey\\s+)?janiya\\b[,:\\s]*"), "")
                .trim()
            if (cleaned.isEmpty()) {
                _wakeWordStatus.value = "Wake word detected — listening for your command"
                sendPrompt("Hey Janiya, I am ready. What can I help you with?", isWakeGreeting = true)
                return
            }
            sendPrompt(cleaned)
        } else {
            sendPrompt(transcript)
        }
    }

    fun sendPrompt(rawText: String, isWakeGreeting: Boolean = false) {
        val bitmap = _attachedBitmap.value
        val promptText = rawText.trim()
        if (promptText.isEmpty() && bitmap == null) return

        val effectivePrompt = promptText.ifEmpty { "Analyze this screenshot or image in detail." }
        _attachedImageUri.value = null
        _attachedBitmap.value = null
        _wakeWordStatus.value = null

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            val profile = currentProfile()
            val language = currentLanguage()
            val memories = (memoriesState.value as? UiState.Success)?.data.orEmpty()
            val history = (messagesState.value as? UiState.Success)?.data.orEmpty()
            val liveTelemetry = AndroidToolsController.readTelemetry(appContext)
            _telemetry.value = liveTelemetry

            if (!isWakeGreeting) {
                val saveUserMsg = repository.addMessage(
                    userId = currentUserId,
                    role = MessageRole.USER,
                    text = effectivePrompt,
                    languageTag = language,
                    hasAttachment = bitmap != null,
                    attachmentLabel = if (bitmap != null) "Attached image for vision analysis" else null,
                )
                if (saveUserMsg.isFailure) {
                    _statusBanner.value = "Could not sync message to cloud memory."
                }
            }

            _responseState.value = AssistantResponseState.Thinking

            try {
                val insights = if (!isWakeGreeting && bitmap == null) {
                    aiEngine.extractActionAndMemory(effectivePrompt)
                } else {
                    com.example.ai.StructuredAssistantInsights()
                }

                val fullReply = aiEngine.generateReplyStream(
                    userPrompt = effectivePrompt,
                    bitmap = bitmap,
                    historyMessages = history,
                    memories = memories,
                    telemetry = liveTelemetry,
                    languageMode = language,
                    customInstruction = profile?.customInstruction,
                ) { partial ->
                    _responseState.value = AssistantResponseState.Streaming(partial)
                }

                if (fullReply.isBlank()) {
                    _responseState.value = AssistantResponseState.Error("Janiya received an empty response. Please try again.")
                    return@launch
                }

                val proposal = insights.actionProposal
                if (insights.memorySuggestion != null) {
                    _pendingMemorySuggestion.value = insights.memorySuggestion
                }

                repository.addMessage(
                    userId = currentUserId,
                    role = MessageRole.ASSISTANT,
                    text = fullReply,
                    languageTag = language,
                    hasAttachment = false,
                    proposedActionType = proposal?.actionType,
                    proposedActionPayload = proposal?.payload,
                    proposedActionLabel = proposal?.label,
                    proposedActionStatus = if (proposal != null) ProposedActionStatus.PENDING else null,
                )

                _responseState.value = AssistantResponseState.Idle

                if (profile?.voiceOutputEnabled != false) {
                    val rate = (profile?.speechRate ?: 1.0).toFloat()
                    voiceManager.speak(fullReply, rate)
                }

                if (profile?.continuousListening == true) {
                    // Wait until TTS finishes or brief pause before re-arming mic
                    launch {
                        while (voiceManager.isSpeaking.value) {
                            delay(250L)
                        }
                        delay(400L)
                        if (currentProfile()?.continuousListening == true && !voiceManager.isListening.value) {
                            startVoiceInput()
                        }
                    }
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI generation timed out", e)
                _responseState.value = AssistantResponseState.Error("Request timed out. Check connection and try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI generation failed", e)
                val rawMessage = e.localizedMessage.orEmpty()
                val friendlyMessage = if (rawMessage.contains("app check", ignoreCase = true)) {
                    "Firebase App Check token is invalid on this device. Open Settings -> App Check Debug Token, copy it, and register it in Firebase Console -> App Check -> Apps -> Janiya AI -> Manage debug tokens."
                } else {
                    rawMessage.ifBlank { "Janiya AI encountered an error." }
                }
                _responseState.value = AssistantResponseState.Error(friendlyMessage)
            }
        }
    }

    fun approveAction(message: ChatMessage) {
        val actionType = message.proposedActionType ?: return
        val payload = message.proposedActionPayload.orEmpty()
        val label = message.proposedActionLabel ?: actionType

        viewModelScope.launch {
            val result = AndroidToolsController.executeApprovedAction(appContext, actionType, payload)
            if (result.isSuccess) {
                val summary = result.getOrNull() ?: label
                repository.updateMessageActionStatus(currentUserId, message.id, ProposedActionStatus.EXECUTED)
                repository.logActivity(
                    userId = currentUserId,
                    actionType = actionType,
                    summary = summary,
                    status = ActivityStatus.EXECUTED,
                    detail = payload.take(300),
                )
                _statusBanner.value = summary
            } else {
                val err = result.exceptionOrNull()?.localizedMessage ?: "Action unavailable on this device"
                repository.updateMessageActionStatus(currentUserId, message.id, ProposedActionStatus.CANCELLED)
                repository.logActivity(
                    userId = currentUserId,
                    actionType = actionType,
                    summary = "Failed: $label",
                    status = ActivityStatus.FAILED,
                    detail = err.take(300),
                )
                _statusBanner.value = err
            }
        }
    }

    fun cancelAction(message: ChatMessage) {
        val actionType = message.proposedActionType ?: return
        val label = message.proposedActionLabel ?: actionType
        viewModelScope.launch {
            repository.updateMessageActionStatus(currentUserId, message.id, ProposedActionStatus.CANCELLED)
            repository.logActivity(
                userId = currentUserId,
                actionType = actionType,
                summary = "Cancelled: $label",
                status = ActivityStatus.CANCELLED,
            )
        }
    }

    fun approveMemorySuggestion(suggestion: MemorySuggestion) {
        _pendingMemorySuggestion.value = null
        viewModelScope.launch {
            val result = repository.addMemory(
                userId = currentUserId,
                title = suggestion.title,
                content = suggestion.content,
                category = suggestion.category,
                pinned = false,
            )
            if (result.isSuccess) {
                repository.logActivity(
                    userId = currentUserId,
                    actionType = "SAVE_MEMORY",
                    summary = "Saved memory: ${suggestion.title}",
                    status = ActivityStatus.EXECUTED,
                )
                _statusBanner.value = "Saved to Janiya Memory"
            } else {
                _statusBanner.value = "Failed to save memory."
            }
        }
    }

    fun dismissMemorySuggestion() {
        _pendingMemorySuggestion.value = null
    }

    fun addManualMemory(title: String, content: String, category: MemoryCategory, pinned: Boolean) {
        viewModelScope.launch {
            val result = repository.addMemory(currentUserId, title, content, category, pinned)
            if (result.isSuccess) {
                repository.logActivity(
                    userId = currentUserId,
                    actionType = "ADD_MEMORY",
                    summary = "Added ${category.label.lowercase()}: ${title.take(80)}",
                    status = ActivityStatus.EXECUTED,
                )
                _statusBanner.value = "Memory saved."
            } else {
                _statusBanner.value = result.exceptionOrNull()?.localizedMessage ?: "Failed to save memory."
            }
        }
    }

    fun toggleMemoryPin(memory: MemoryItem) {
        viewModelScope.launch {
            repository.toggleMemoryPin(currentUserId, memory.id, !memory.pinned)
        }
    }

    fun deleteMemory(memory: MemoryItem) {
        viewModelScope.launch {
            val res = repository.deleteMemory(currentUserId, memory.id)
            if (res.isSuccess) {
                _statusBanner.value = "Memory deleted."
            }
        }
    }

    fun updateLanguage(languageMode: LanguageMode) {
        viewModelScope.launch {
            repository.updateProfilePreferences(currentUserId, preferredLanguage = languageMode)
        }
    }

    fun updateTheme(themeMode: ThemeMode) {
        viewModelScope.launch {
            repository.updateProfilePreferences(currentUserId, themeMode = themeMode)
        }
    }

    fun updateVoiceOutput(enabled: Boolean) {
        if (!enabled) voiceManager.stopSpeaking()
        viewModelScope.launch {
            repository.updateProfilePreferences(currentUserId, voiceOutputEnabled = enabled)
        }
    }

    fun updateContinuousListening(enabled: Boolean) {
        if (!enabled) voiceManager.stopListening()
        viewModelScope.launch {
            repository.updateProfilePreferences(currentUserId, continuousListening = enabled)
        }
    }

    fun updateWakeWord(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateProfilePreferences(currentUserId, wakeWordEnabled = enabled)
        }
    }

    fun updateSpeechRate(rate: Double) {
        viewModelScope.launch {
            repository.updateProfilePreferences(currentUserId, speechRate = rate)
        }
    }

    fun updateCustomInstruction(instruction: String) {
        viewModelScope.launch {
            val res = repository.updateProfilePreferences(currentUserId, customInstruction = instruction)
            if (res.isSuccess) {
                _statusBanner.value = "Persona instruction saved."
            }
        }
    }

    fun clearConversation() {
        viewModelScope.launch {
            val res = repository.clearMessages(currentUserId)
            if (res.isSuccess) {
                repository.logActivity(
                    userId = currentUserId,
                    actionType = "CLEAR_CHAT",
                    summary = "Cleared conversation history",
                    status = ActivityStatus.EXECUTED,
                )
                _statusBanner.value = "Conversation cleared."
            }
        }
    }

    fun clearActivityLogs() {
        viewModelScope.launch {
            repository.clearActivityLogs(currentUserId)
        }
    }

    private fun <T> unwrapFlowError(label: String, error: Throwable): UiState<T> {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, "Error observing $label", rootError)
        return UiState.Error(rootError.message ?: "Failed to load $label")
    }

    override fun onCleared() {
        super.onCleared()
        activeGenerationJob?.cancel()
        voiceManager.release()
    }
}
