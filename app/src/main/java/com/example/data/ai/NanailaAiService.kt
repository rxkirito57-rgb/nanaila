package com.example.data.ai

import android.util.Log
import com.example.data.model.ChatMessage
import com.example.data.model.LanguageUtils
import com.example.data.model.PersonalMemory
import com.example.data.model.PreferredLanguage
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

data class ExtractedMemoryCandidate(
    val content: String,
    val category: String
)

interface NanailaAiEngine {
    fun streamReply(
        history: List<ChatMessage>,
        userMessage: String,
        preferredLanguage: PreferredLanguage,
        memories: List<PersonalMemory>,
        memoryEnabled: Boolean
    ): Flow<String>

    suspend fun extractMemoryCandidate(
        userMessage: String,
        existingMemories: List<PersonalMemory>
    ): ExtractedMemoryCandidate?
}

private const val TAG = "NanailaAiService"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val MAX_HISTORY_TURNS = 24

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
    "deadline_exceeded",
)

internal data class SanitizedHistoryTurn(
    val role: String,
    val text: String
)

class FirebaseNanailaAiEngine : NanailaAiEngine {

    private val memorySchema by lazy {
        Schema.obj(
            properties = mapOf(
                "shouldSave" to Schema.boolean(
                    description = "True only if the user explicitly stated a durable personal fact, preference, name, goal, or recurring context worth remembering."
                ),
                "content" to Schema.string(
                    description = "Concise third-person memory note in 1 sentence (max 200 chars), in the user's language."
                ),
                "category" to Schema.enumeration(
                    values = listOf("preference", "fact", "goal", "context"),
                    description = "Best matching memory category."
                )
            )
        )
    }

    private val primaryMemoryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = memorySchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            }
        )
    }

    private fun buildSystemInstruction(
        userMessage: String,
        preferredLanguage: PreferredLanguage,
        memories: List<PersonalMemory>,
        memoryEnabled: Boolean
    ): Content = content {
        text(
            buildSystemInstructionText(
                userMessage = userMessage,
                preferredLanguage = preferredLanguage,
                memories = memories,
                memoryEnabled = memoryEnabled
            )
        )
    }

    private fun createChatModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstruction: Content
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        systemInstruction = systemInstruction,
        generationConfig = generationConfig {
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        }
    )

    override fun streamReply(
        history: List<ChatMessage>,
        userMessage: String,
        preferredLanguage: PreferredLanguage,
        memories: List<PersonalMemory>,
        memoryEnabled: Boolean
    ): Flow<String> = flow {
        val sysInstruction = buildSystemInstruction(
            userMessage = userMessage,
            preferredLanguage = preferredLanguage,
            memories = memories,
            memoryEnabled = memoryEnabled
        )
        val primaryModel = createChatModel(PRIMARY_MODEL, ThinkingLevel.LOW, sysInstruction)
        val fallbackModel = createChatModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL, sysInstruction)

        val sdkHistory = sanitizeChatHistory(history, MAX_HISTORY_TURNS).map { turn ->
            content(turn.role) { text(turn.text) }
        }

        var emittedAnyFromPrimary = false
        try {
            withTimeout(PRIMARY_TIMEOUT_MS) {
                val chat = primaryModel.startChat(history = sdkHistory)
                chat.sendMessageStream(userMessage).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emittedAnyFromPrimary = true
                        emit(delta)
                    }
                }
            }
            return@flow
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            if (emittedAnyFromPrimary) {
                throw e
            }
            runCatching {
                Log.w(TAG, "Primary model timed out before emitting text; failing over to $FALLBACK_MODEL", e)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (emittedAnyFromPrimary || !isTransientAiFailure(e)) {
                throw e
            }
            runCatching {
                Log.w(TAG, "Primary model hit transient error; failing over to $FALLBACK_MODEL", e)
            }
        }

        withTimeout(FALLBACK_TIMEOUT_MS) {
            val chat = fallbackModel.startChat(history = sdkHistory)
            chat.sendMessageStream(userMessage).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    emit(delta)
                }
            }
        }
    }

    override suspend fun extractMemoryCandidate(
        userMessage: String,
        existingMemories: List<PersonalMemory>
    ): ExtractedMemoryCandidate? {
        if (userMessage.trim().length < 8) return null
        return try {
            val existingText = existingMemories.take(20).joinToString("; ") { it.content }
            val prompt = """
                Analyze the user message below and decide if it states a durable personal fact, name, preference, or long-term goal worth saving to private assistant memory.
                Do NOT save transient questions, greetings, or facts already covered in existing memory: [$existingText].
                User message: "$userMessage"
            """.trimIndent()

            val jsonString = withTimeout(12_000L) {
                val buffer = StringBuilder()
                primaryMemoryModel.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }
            if (jsonString.isBlank()) return null

            val json = JSONObject(jsonString)
            val shouldSave = json.optBoolean("shouldSave", false)
            val content = json.optString("content", "").trim()
            val category = json.optString("category", "context").trim()
            if (!shouldSave || content.isBlank()) return null

            val safeCategory = if (category in setOf("preference", "fact", "goal", "context")) category else "context"
            ExtractedMemoryCandidate(content = content.take(500), category = safeCategory)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching { Log.w(TAG, "Memory extraction skipped: ${e.message}") }
            null
        }
    }

    internal companion object {
        fun buildSystemInstructionText(
            userMessage: String,
            preferredLanguage: PreferredLanguage,
            memories: List<PersonalMemory>,
            memoryEnabled: Boolean
        ): String {
            val userUsedBengali = LanguageUtils.containsBengali(userMessage)
            val languageDirective = when {
                preferredLanguage == PreferredLanguage.BENGALI ->
                    "Always respond in natural, warm, polite Bengali (বাংলা), unless the user specifically asks for an English translation or code."
                preferredLanguage == PreferredLanguage.ENGLISH ->
                    "Always respond in clear, warm, natural English, unless the user specifically asks for Bengali."
                userUsedBengali ->
                    "The user is communicating in Bengali. Prioritize natural, idiomatic, polite Bengali (বাংলা) in your reply. Keep technical terms or code clear and helpful."
                else ->
                    "Respond naturally in the same language the user uses. If they write in Bengali or Banglish, prioritize natural Bengali (বাংলা); if they write in English, reply in fluent English."
            }

            val memoryBlock = if (memoryEnabled && memories.isNotEmpty()) {
                val formatted = memories.take(15).joinToString("\n") { "- [${it.category}] ${it.content}" }
                "\n\nPRIVATE USER MEMORY (use subtly and respectfully only when relevant; never invent facts):\n$formatted"
            } else {
                ""
            }

            return """
                You are NANAILA, an intelligent, friendly, polite, and deeply helpful personal AI assistant.
                Personality: Warm, composed, articulate, encouraging, and respectful. Never robotic or cold.
                Language policy: $languageDirective
                Formatting: Keep responses clean, well-structured, and easy to read on a mobile screen. Avoid unnecessary fluff.$memoryBlock
            """.trimIndent()
        }

        /**
         * Ensures chat history passed to Gemini `startChat()` strictly alternates `user`/`model`,
         * starts with `user`, and ends with `model` before `sendMessageStream(userMessage)`.
         */
        fun sanitizeChatHistory(
            history: List<ChatMessage>,
            maxTurns: Int = MAX_HISTORY_TURNS
        ): List<SanitizedHistoryTurn> {
            val merged = mutableListOf<SanitizedHistoryTurn>()
            for (msg in history) {
                if (msg.text.isBlank() || msg.status == "error") continue
                val role = if (msg.role == "model") "model" else "user"
                val trimmed = msg.text.trim()
                val last = merged.lastOrNull()
                if (last != null && last.role == role) {
                    merged[merged.lastIndex] = last.copy(text = "${last.text}\n\n$trimmed")
                } else {
                    merged.add(SanitizedHistoryTurn(role = role, text = trimmed))
                }
            }
            val bounded = if (merged.size > maxTurns) merged.takeLast(maxTurns).toMutableList() else merged
            while (bounded.isNotEmpty() && bounded.first().role != "user") {
                bounded.removeAt(0)
            }
            while (bounded.isNotEmpty() && bounded.last().role != "model") {
                bounded.removeAt(bounded.lastIndex)
            }
            return bounded
        }

        fun isTransientServerMessage(rawMessage: String?): Boolean {
            val message = rawMessage.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }

        fun isTransientAiFailure(e: Exception): Boolean {
            if (e is RequestTimeoutException || e is QuotaExceededException) {
                return true
            }
            if (e is ServerException) {
                return isTransientServerMessage(e.message)
            }
            return false
        }
    }
}
