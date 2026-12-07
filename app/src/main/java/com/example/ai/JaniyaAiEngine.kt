package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.model.ActionProposal
import com.example.model.ChatMessage
import com.example.model.DeviceTelemetry
import com.example.model.LanguageMode
import com.example.model.MemoryCategory
import com.example.model.MemoryItem
import com.example.model.MemorySuggestion
import com.example.model.MessageRole
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "JaniyaAiEngine"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class StructuredAssistantInsights(
    val actionProposal: ActionProposal? = null,
    val memorySuggestion: MemorySuggestion? = null,
)

class JaniyaAiEngine {

    private fun buildSystemPrompt(
        memories: List<MemoryItem>,
        telemetry: DeviceTelemetry,
        languageMode: LanguageMode,
        customInstruction: String?,
    ): String {
        val memoryBlock = if (memories.isEmpty()) {
            "No saved personal memories yet."
        } else {
            memories
                .sortedByDescending { it.pinned }
                .take(15)
                .joinToString("\n") { "- [${it.category}] ${it.title}: ${it.content}" }
        }

        val languageDirective = when (languageMode) {
            LanguageMode.AUTO ->
                "Detect the user's language automatically (English, Sinhala Unicode, or Singlish romanized Sinhala) and reply naturally in the exact same language and style."
            LanguageMode.ENGLISH ->
                "Reply in clear, natural English."
            LanguageMode.SINHALA ->
                "Reply naturally in Sinhala (සිංහල) script unless technical code requires English identifiers."
            LanguageMode.SINGLISH ->
                "Reply naturally in Singlish (Sri Lankan conversational Romanized Sinhala mixed with English tech terms), friendly and clear."
        }

        val customBlock = customInstruction?.takeIf { it.isNotBlank() }?.let {
            "\nUser custom preference: $it"
        }.orEmpty()

        return """
You are JANIYA AI, an intelligent, calm, and resourceful personal AI companion inspired by JARVIS.
Personality:
- Helpful, crisp, warm, and genuinely capable—never robotic or generic.
- Explain technical and coding topics clearly with practical steps.
- When analyzing screenshots or photos, identify visible UI elements, buttons, text, or errors accurately and guide the user step by step.
- Never fabricate device actions you cannot perform; when proposing an Android device action (opening a URL, launching a tool like Settings/Clock/Calculator/Camera/Calendar/Maps, setting a timer, controlling media playback, or saving a note), tell the user clearly that a confirmation card is ready for their approval.
- Never ask for or store passwords, API keys, or sensitive credentials in memory.

Language rule:
$languageDirective

Live Android Telemetry:
- Device: ${telemetry.deviceLabel}
- Battery: ${telemetry.batteryPercent}% (${if (telemetry.charging) "Charging" else "Discharging"}, ${"%.1f".format(telemetry.batteryTempC)}°C)
- RAM: ${telemetry.ramUsedMb} MB / ${telemetry.ramTotalMb} MB used
- Storage: ${"%.1f".format(telemetry.storageFreeGb)} GB free / ${"%.1f".format(telemetry.storageTotalGb)} GB total
- Network: ${telemetry.networkStatus}

Approved Personal Memory Context:
$memoryBlock$customBlock
        """.trimIndent()
    }

    private fun createChatModel(
        modelName: String,
        level: ThinkingLevel,
        systemPrompt: String,
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(systemPrompt) },
    )

    private val plannerSchema = Schema.obj(
        properties = mapOf(
            "hasAction" to Schema.boolean(description = "True only if the user clearly asked to perform a supported Android action."),
            "actionType" to Schema.enumeration(
                values = listOf("NONE", "OPEN_URL", "OPEN_TOOL", "SET_TIMER", "MEDIA_CONTROL", "SHARE_TEXT"),
                description = "Type of Android action to propose."
            ),
            "actionPayload" to Schema.string(description = "For OPEN_URL: full https URL. For OPEN_TOOL: one of SETTINGS, WIFI_SETTINGS, BLUETOOTH_SETTINGS, CLOCK, CALCULATOR, CAMERA, DIALER, CALENDAR. For SET_TIMER: seconds as integer string e.g. 300. For MEDIA_CONTROL: PLAY_PAUSE, NEXT, or PREVIOUS. For SHARE_TEXT: text to share."),
            "actionLabel" to Schema.string(description = "Short human-readable button/card title e.g. 'Open YouTube' or 'Set 5-minute timer'."),
            "hasMemorySuggestion" to Schema.boolean(description = "True only if the user shared a non-sensitive durable preference, fact, or note worth remembering (never passwords/keys/secrets)."),
            "memoryTitle" to Schema.string(description = "Short title for the memory (max 60 chars)."),
            "memoryContent" to Schema.string(description = "Concise fact or preference to save."),
            "memoryCategory" to Schema.enumeration(
                values = listOf("FACT", "PREFERENCE", "NOTE"),
                description = "Category of memory."
            ),
        )
    )

    private fun plannerConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = plannerSchema
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryPlannerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = plannerConfig(ThinkingLevel.LOW),
            systemInstruction = content {
                text("Inspect the user request and extract at most one safe Android action proposal and/or one non-sensitive personal memory suggestion. Never propose storing passwords, tokens, API keys, or private secrets.")
            }
        )
    }

    private val fallbackPlannerModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = plannerConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text("Inspect the user request and extract at most one safe Android action proposal and/or one non-sensitive personal memory suggestion. Never propose storing passwords, tokens, API keys, or private secrets.")
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T,
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; failing over", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun generateReplyStream(
        userPrompt: String,
        bitmap: Bitmap?,
        historyMessages: List<ChatMessage>,
        memories: List<MemoryItem>,
        telemetry: DeviceTelemetry,
        languageMode: LanguageMode,
        customInstruction: String?,
        onChunk: (String) -> Unit,
    ): String {
        val systemPrompt = buildSystemPrompt(memories, telemetry, languageMode, customInstruction)
        val primary = createChatModel(PRIMARY_MODEL, ThinkingLevel.LOW, systemPrompt)
        val fallback = createChatModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, systemPrompt)

        val historyContent: List<Content> = historyMessages
            .filter { it.text.isNotBlank() && it.role != MessageRole.SYSTEM.name }
            .takeLast(14)
            .map { msg ->
                val geminiRole = if (msg.role == MessageRole.USER.name) "user" else "model"
                content(geminiRole) { text(msg.text) }
            }

        return runWithFallback(primary, fallback) { model ->
            val accumulated = StringBuilder()
            if (bitmap != null) {
                val promptContent = content("user") {
                    image(bitmap)
                    text(userPrompt.ifBlank { "Analyze this screenshot or image and explain what is shown." })
                }
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onChunk(accumulated.toString())
                    }
                }
            } else {
                val chat = model.startChat(history = historyContent)
                chat.sendMessageStream(userPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onChunk(accumulated.toString())
                    }
                }
            }
            accumulated.toString()
        }
    }

    suspend fun extractActionAndMemory(userPrompt: String): StructuredAssistantInsights {
        if (userPrompt.isBlank()) return StructuredAssistantInsights()
        return try {
            val jsonString = runWithFallback(primaryPlannerModel, fallbackPlannerModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream("User message: $userPrompt").collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }
            if (jsonString.isBlank()) return StructuredAssistantInsights()
            val json = JSONObject(jsonString)

            val hasAction = json.optBoolean("hasAction", false)
            val actionType = json.optString("actionType", "NONE")
            val actionPayload = json.optString("actionPayload", "").trim()
            val actionLabel = json.optString("actionLabel", "").trim()

            val actionProposal = if (hasAction && actionType != "NONE" && actionLabel.isNotEmpty()) {
                ActionProposal(
                    actionType = actionType,
                    payload = actionPayload,
                    label = actionLabel,
                )
            } else {
                null
            }

            val hasMemory = json.optBoolean("hasMemorySuggestion", false)
            val memTitle = json.optString("memoryTitle", "").trim()
            val memContent = json.optString("memoryContent", "").trim()
            val memCategory = MemoryCategory.fromRaw(json.optString("memoryCategory", "NOTE"))

            val memorySuggestion = if (hasMemory && memTitle.isNotEmpty() && memContent.isNotEmpty()) {
                MemorySuggestion(
                    title = memTitle.take(120),
                    content = memContent.take(500),
                    category = memCategory,
                )
            } else {
                null
            }

            StructuredAssistantInsights(
                actionProposal = actionProposal,
                memorySuggestion = memorySuggestion,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Structured action/memory extraction skipped due to error", e)
            StructuredAssistantInsights()
        }
    }
}
