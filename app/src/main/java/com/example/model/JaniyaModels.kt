package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class LanguageMode(val label: String, val shortLabel: String, val localeTag: String) {
    AUTO("Auto-Detect", "Auto", "en-US"),
    ENGLISH("English", "EN", "en-US"),
    SINHALA("Sinhala (සිංහල)", "සිංහල", "si-LK"),
    SINGLISH("Singlish", "Singlish", "en-LK");

    companion object {
        fun fromRaw(raw: String?): LanguageMode =
            entries.firstOrNull { it.name == raw } ?: AUTO
    }
}

enum class ThemeMode(val label: String) {
    DARK("Dark Cyber"),
    LIGHT("Ice Light"),
    SYSTEM("System Default");

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: DARK
    }
}

enum class MessageRole {
    USER, ASSISTANT, SYSTEM;

    companion object {
        fun fromRaw(raw: String?): MessageRole =
            entries.firstOrNull { it.name == raw } ?: ASSISTANT
    }
}

enum class MemoryCategory(val label: String) {
    FACT("Fact"),
    PREFERENCE("Preference"),
    NOTE("Note");

    companion object {
        fun fromRaw(raw: String?): MemoryCategory =
            entries.firstOrNull { it.name == raw } ?: NOTE
    }
}

enum class ProposedActionStatus {
    PENDING, APPROVED, CANCELLED, EXECUTED;

    companion object {
        fun fromRaw(raw: String?): ProposedActionStatus? =
            entries.firstOrNull { it.name == raw }
    }
}

enum class ActivityStatus {
    EXECUTED, CANCELLED, DENIED, FAILED;

    companion object {
        fun fromRaw(raw: String?): ActivityStatus =
            entries.firstOrNull { it.name == raw } ?: EXECUTED
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Commander",
    val preferredLanguage: String = LanguageMode.AUTO.name,
    val themeMode: String = ThemeMode.DARK.name,
    val voiceOutputEnabled: Boolean = true,
    val continuousListening: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val speechRate: Double = 1.0,
    val customInstruction: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = MessageRole.USER.name,
    val text: String = "",
    val languageTag: String = LanguageMode.AUTO.name,
    val hasAttachment: Boolean = false,
    val attachmentLabel: String? = null,
    val proposedActionType: String? = null,
    val proposedActionPayload: String? = null,
    val proposedActionLabel: String? = null,
    val proposedActionStatus: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class MemoryItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val content: String = "",
    val category: String = MemoryCategory.NOTE.name,
    val pinned: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ActivityLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val actionType: String = "",
    val summary: String = "",
    val status: String = ActivityStatus.EXECUTED.name,
    val detail: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

data class DeviceTelemetry(
    val batteryPercent: Int = 0,
    val charging: Boolean = false,
    val batteryTempC: Float = 0f,
    val ramUsedMb: Long = 0L,
    val ramTotalMb: Long = 0L,
    val storageFreeGb: Float = 0f,
    val storageTotalGb: Float = 0f,
    val networkStatus: String = "Checking…",
    val deviceLabel: String = "",
)

data class MemorySuggestion(
    val title: String,
    val content: String,
    val category: MemoryCategory,
)

data class ActionProposal(
    val actionType: String,
    val payload: String,
    val label: String,
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface AssistantResponseState {
    data object Idle : AssistantResponseState
    data object Thinking : AssistantResponseState
    data class Streaming(val partialText: String) : AssistantResponseState
    data class Error(val message: String) : AssistantResponseState
}

enum class OrbPhase {
    IDLE, LISTENING, THINKING, SPEAKING
}
