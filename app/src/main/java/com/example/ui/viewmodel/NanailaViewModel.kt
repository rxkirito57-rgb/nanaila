package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ai.NanailaAiEngine
import com.example.data.model.ChatConversation
import com.example.data.model.ChatMessage
import com.example.data.model.LanguageUtils
import com.example.data.model.MessageStatus
import com.example.data.model.PersonalMemory
import com.example.data.model.PreferredLanguage
import com.example.data.model.UserProfile
import com.example.data.repository.NanailaDataRepository
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class OrbState {
    IDLE,
    LISTENING,
    THINKING,
    STREAMING,
    SPEAKING,
    ERROR
}

sealed interface StreamState {
    data object Idle : StreamState
    data class Thinking(val conversationId: String, val userPrompt: String) : StreamState
    data class Streaming(
        val conversationId: String,
        val userPrompt: String,
        val partialText: String
    ) : StreamState
}

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

data class NanailaUiEvent(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val isError: Boolean = false
)

class NanailaViewModel(
    private val repository: NanailaDataRepository,
    private val aiEngine: NanailaAiEngine,
    private val currentUserId: String,
    private val userDisplayName: String
) : ViewModel() {

    private val _activeConversationId = MutableStateFlow<String?>(null)
    val activeConversationId: StateFlow<String?> = _activeConversationId.asStateFlow()

    private val _streamState = MutableStateFlow<StreamState>(StreamState.Idle)
    val streamState: StateFlow<StreamState> = _streamState.asStateFlow()

    private val _voiceInputLocale = MutableStateFlow("bn-BD")
    val voiceInputLocale: StateFlow<String> = _voiceInputLocale.asStateFlow()

    private val _uiEvent = MutableStateFlow<NanailaUiEvent?>(null)
    val uiEvent: StateFlow<NanailaUiEvent?> = _uiEvent.asStateFlow()

    private val _isDeletingAllData = MutableStateFlow(false)
    val isDeletingAllData: StateFlow<Boolean> = _isDeletingAllData.asStateFlow()

    private var generationJob: Job? = null
    private var speakCallback: ((messageId: String, text: String) -> Unit)? = null

    val userProfile: StateFlow<UserProfile?> = repository.observeUserProfile(currentUserId)
        .catch { error ->
            unwrapFirestoreCancellation(error, "observeUserProfile")
            emit(null)
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = null
        )

    val conversationsState: StateFlow<DataUiState<List<ChatConversation>>> =
        repository.observeConversations(currentUserId)
            .map<List<ChatConversation>, DataUiState<List<ChatConversation>>> { DataUiState.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreCancellation(error, "observeConversations")
                emit(DataUiState.Error(root.message ?: "Unable to load chat history."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = DataUiState.Loading
            )

    val memoriesState: StateFlow<DataUiState<List<PersonalMemory>>> =
        repository.observeMemories(currentUserId)
            .map<List<PersonalMemory>, DataUiState<List<PersonalMemory>>> { DataUiState.Success(it) }
            .catch { error ->
                val root = unwrapFirestoreCancellation(error, "observeMemories")
                emit(DataUiState.Error(root.message ?: "Unable to load memories."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.Eagerly,
                initialValue = DataUiState.Loading
            )

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val activeMessagesState: StateFlow<DataUiState<List<ChatMessage>>> =
        _activeConversationId.flatMapLatest { convId ->
            if (convId.isNullOrBlank()) {
                flowOf(DataUiState.Success(emptyList()))
            } else {
                repository.observeMessages(currentUserId, convId)
                    .map<List<ChatMessage>, DataUiState<List<ChatMessage>>> { DataUiState.Success(it) }
                    .onStart { emit(DataUiState.Loading) }
                    .catch { error ->
                        val root = unwrapFirestoreCancellation(error, "observeMessages")
                        emit(DataUiState.Error(root.message ?: "Unable to load messages."))
                    }
            }
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = DataUiState.Success(emptyList())
        )

    init {
        viewModelScope.launch {
            val result = repository.ensureUserProfile(currentUserId, userDisplayName)
            result.onFailure { e ->
                runCatching { Log.w(TAG, "Failed to ensure user profile: ${e.message}") }
            }
        }
    }

    fun registerAutoSpeakHandler(handler: (messageId: String, text: String) -> Unit) {
        speakCallback = handler
    }

    fun startNewChat() {
        stopGeneration()
        _activeConversationId.value = null
    }

    fun selectConversation(conversationId: String) {
        if (_activeConversationId.value == conversationId) return
        stopGeneration()
        _activeConversationId.value = conversationId
    }

    fun toggleVoiceInputLocale() {
        _voiceInputLocale.value = if (_voiceInputLocale.value == "bn-BD") "en-US" else "bn-BD"
    }

    fun setVoiceInputLocale(localeTag: String) {
        _voiceInputLocale.value = localeTag
    }

    fun sendMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return
        if (_streamState.value != StreamState.Idle) return

        generationJob = viewModelScope.launch {
            try {
                var conversationId = _activeConversationId.value
                if (conversationId != null && activeMessagesState.value is DataUiState.Loading) {
                    withTimeoutOrNull(3_000L) {
                        activeMessagesState.first { it !is DataUiState.Loading }
                    }
                }
                val currentMessages = if (conversationId != null) {
                    (activeMessagesState.value as? DataUiState.Success)
                        ?.data
                        ?.filter { it.conversationId == conversationId }
                        .orEmpty()
                } else {
                    emptyList()
                }
                val detectedLang = LanguageUtils.detectLanguageHint(prompt)

                if (conversationId == null) {
                    val title = buildConversationTitle(prompt)
                    val createResult = repository.createConversation(
                        userId = currentUserId,
                        title = title,
                        languageHint = detectedLang
                    )
                    conversationId = createResult.getOrElse { error ->
                        emitEvent(error.localizedMessage ?: "Failed to create conversation.", isError = true)
                        _streamState.value = StreamState.Idle
                        return@launch
                    }
                    _activeConversationId.value = conversationId
                }

                val saveUserResult = repository.saveMessage(
                    userId = currentUserId,
                    conversationId = conversationId,
                    role = "user",
                    text = prompt,
                    status = MessageStatus.COMPLETED.value
                )
                if (saveUserResult.isFailure) {
                    emitEvent("Failed to save message.", isError = true)
                    return@launch
                }

                val newCount = (currentMessages.size + 1).toLong()
                repository.updateConversationMeta(
                    userId = currentUserId,
                    conversationId = conversationId,
                    title = if (currentMessages.isEmpty()) buildConversationTitle(prompt) else null,
                    lastMessagePreview = prompt,
                    languageHint = detectedLang,
                    messageCount = newCount
                )

                // Extract memory asynchronously only if user explicitly enabled memory permission
                val profile = userProfile.value
                val memoryEnabled = profile?.memoryEnabled == true
                val existingMemories = (memoriesState.value as? DataUiState.Success)?.data.orEmpty()
                if (memoryEnabled) {
                    launch {
                        val candidate = aiEngine.extractMemoryCandidate(prompt, existingMemories)
                        if (candidate != null) {
                            val added = repository.addMemory(
                                userId = currentUserId,
                                content = candidate.content,
                                category = candidate.category,
                                source = "auto"
                            )
                            if (added.isSuccess) {
                                emitEvent("Saved to private memory: ${candidate.content}")
                            }
                        }
                    }
                }

                streamAiResponse(
                    conversationId = conversationId,
                    prompt = prompt,
                    history = currentMessages,
                    existingMessageIdToUpdate = null,
                    baseMessageCount = newCount
                )
            } finally {
                if (_streamState.value == StreamState.Idle) {
                    generationJob = null
                }
            }
        }
    }

    fun retryMessage(failedOrStoppedMessage: ChatMessage) {
        if (_streamState.value != StreamState.Idle) return
        val convId = _activeConversationId.value ?: failedOrStoppedMessage.conversationId
        if (convId.isBlank()) return

        val messages = (activeMessagesState.value as? DataUiState.Success)
            ?.data
            ?.filter { it.conversationId == convId }
            .orEmpty()
        val index = messages.indexOfFirst { it.id == failedOrStoppedMessage.id }
        val precedingMessages = if (index >= 0) messages.take(index) else messages
        val userPromptIndex = precedingMessages.indexOfLast { it.role == "user" }
        val userPromptMessage = if (userPromptIndex >= 0) precedingMessages[userPromptIndex] else null
        if (userPromptMessage == null) {
            emitEvent("Could not find original prompt to retry.", isError = true)
            return
        }
        val historyBeforePrompt = precedingMessages.take(userPromptIndex)

        generationJob = viewModelScope.launch {
            streamAiResponse(
                conversationId = convId,
                prompt = userPromptMessage.text,
                history = historyBeforePrompt,
                existingMessageIdToUpdate = failedOrStoppedMessage.id,
                baseMessageCount = messages.size.toLong()
            )
        }
    }

    private suspend fun streamAiResponse(
        conversationId: String,
        prompt: String,
        history: List<ChatMessage>,
        existingMessageIdToUpdate: String?,
        baseMessageCount: Long
    ) {
        val profile = userProfile.value
        val preferredLanguage = PreferredLanguage.fromCode(profile?.preferredLanguage ?: "auto")
        val memoryEnabled = profile?.memoryEnabled == true
        val memories = (memoriesState.value as? DataUiState.Success)?.data.orEmpty()

        _streamState.value = StreamState.Thinking(conversationId, prompt)
        val buffer = StringBuilder()

        try {
            aiEngine.streamReply(
                history = history,
                userMessage = prompt,
                preferredLanguage = preferredLanguage,
                memories = memories,
                memoryEnabled = memoryEnabled
            ).collect { chunk ->
                buffer.append(chunk)
                _streamState.value = StreamState.Streaming(
                    conversationId = conversationId,
                    userPrompt = prompt,
                    partialText = buffer.toString()
                )
            }

            val finalReply = buffer.toString().trim()
            if (finalReply.isEmpty()) {
                persistFailedReply(
                    conversationId = conversationId,
                    existingMessageId = existingMessageIdToUpdate,
                    errorMsg = "NANAILA returned an empty response. Tap Retry.",
                    baseMessageCount = baseMessageCount
                )
            } else {
                val savedId = persistCompletedReply(
                    conversationId = conversationId,
                    existingMessageId = existingMessageIdToUpdate,
                    replyText = finalReply,
                    status = MessageStatus.COMPLETED,
                    baseMessageCount = baseMessageCount
                )
                if (profile?.autoSpeakResponses == true && savedId != null) {
                    speakCallback?.invoke(savedId, finalReply)
                }
            }
        } catch (e: TimeoutCancellationException) {
            runCatching { Log.e(TAG, "AI generation timed out", e) }
            val partial = buffer.toString().trim()
            if (partial.isNotEmpty()) {
                persistCompletedReply(
                    conversationId = conversationId,
                    existingMessageId = existingMessageIdToUpdate,
                    replyText = partial,
                    status = MessageStatus.STOPPED,
                    baseMessageCount = baseMessageCount
                )
                emitEvent("Response timed out partially. Tap Retry to regenerate.", isError = true)
            } else {
                persistFailedReply(
                    conversationId = conversationId,
                    existingMessageId = existingMessageIdToUpdate,
                    errorMsg = "Request timed out. Please check your connection and tap Retry.",
                    baseMessageCount = baseMessageCount
                )
            }
        } catch (e: CancellationException) {
            val partial = buffer.toString().trim()
            if (partial.isNotEmpty()) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                    persistCompletedReply(
                        conversationId = conversationId,
                        existingMessageId = existingMessageIdToUpdate,
                        replyText = partial,
                        status = MessageStatus.STOPPED,
                        baseMessageCount = baseMessageCount
                    )
                }
            }
            throw e
        } catch (e: Exception) {
            runCatching { Log.e(TAG, "AI generation failed", e) }
            val userError = when (e) {
                is RequestTimeoutException ->
                    "Gemini request timed out. Please check your connection and tap Retry."
                is QuotaExceededException ->
                    "AI rate limit reached right now. Please wait a moment and tap Retry."
                else -> e.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: "Unable to reach Gemini right now. Please tap Retry."
            }
            persistFailedReply(
                conversationId = conversationId,
                existingMessageId = existingMessageIdToUpdate,
                errorMsg = userError,
                baseMessageCount = baseMessageCount
            )
        } finally {
            _streamState.value = StreamState.Idle
            generationJob = null
        }
    }

    private suspend fun persistCompletedReply(
        conversationId: String,
        existingMessageId: String?,
        replyText: String,
        status: MessageStatus,
        baseMessageCount: Long
    ): String? {
        val messageId: String?
        val updatedCount: Long
        if (existingMessageId != null) {
            repository.updateMessage(
                userId = currentUserId,
                conversationId = conversationId,
                messageId = existingMessageId,
                text = replyText,
                status = status.value,
                errorMessage = null
            )
            messageId = existingMessageId
            updatedCount = baseMessageCount
        } else {
            messageId = repository.saveMessage(
                userId = currentUserId,
                conversationId = conversationId,
                role = "model",
                text = replyText,
                status = status.value
            ).getOrNull()
            updatedCount = baseMessageCount + 1
        }

        repository.updateConversationMeta(
            userId = currentUserId,
            conversationId = conversationId,
            title = null,
            lastMessagePreview = replyText,
            languageHint = LanguageUtils.detectLanguageHint(replyText),
            messageCount = updatedCount
        )
        return messageId
    }

    private suspend fun persistFailedReply(
        conversationId: String,
        existingMessageId: String?,
        errorMsg: String,
        baseMessageCount: Long
    ) {
        val fallbackDisplayText = "I couldn't complete that response."
        if (existingMessageId != null) {
            repository.updateMessage(
                userId = currentUserId,
                conversationId = conversationId,
                messageId = existingMessageId,
                text = fallbackDisplayText,
                status = MessageStatus.ERROR.value,
                errorMessage = errorMsg
            )
        } else {
            repository.saveMessage(
                userId = currentUserId,
                conversationId = conversationId,
                role = "model",
                text = fallbackDisplayText,
                status = MessageStatus.ERROR.value,
                errorMessage = errorMsg
            )
            repository.updateConversationMeta(
                userId = currentUserId,
                conversationId = conversationId,
                title = null,
                lastMessagePreview = errorMsg,
                languageHint = "en",
                messageCount = baseMessageCount + 1
            )
        }
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
        _streamState.value = StreamState.Idle
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            if (_activeConversationId.value == conversationId) {
                stopGeneration()
                _activeConversationId.value = null
            }
            repository.deleteConversation(currentUserId, conversationId)
                .onFailure { emitEvent("Could not delete conversation.", isError = true) }
        }
    }

    fun setMemoryPermission(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateMemoryPermission(currentUserId, enabled)
                .onSuccess {
                    emitEvent(
                        if (enabled) "Personal memory enabled. NANAILA will remember helpful context."
                        else "Personal memory paused. Existing memories remain private."
                    )
                }
                .onFailure { emitEvent("Failed to update memory preference.", isError = true) }
        }
    }

    fun setAutoSpeak(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateAutoSpeak(currentUserId, enabled)
                .onFailure { emitEvent("Failed to update voice preference.", isError = true) }
        }
    }

    fun setPreferredLanguage(language: PreferredLanguage) {
        viewModelScope.launch {
            repository.updatePreferredLanguage(currentUserId, language.code)
                .onSuccess {
                    when (language) {
                        PreferredLanguage.BENGALI -> _voiceInputLocale.value = "bn-BD"
                        PreferredLanguage.ENGLISH -> _voiceInputLocale.value = "en-US"
                        PreferredLanguage.AUTO -> Unit
                    }
                }
                .onFailure { emitEvent("Failed to update language preference.", isError = true) }
        }
    }

    fun addManualMemory(content: String, category: String) {
        viewModelScope.launch {
            repository.addMemory(
                userId = currentUserId,
                content = content,
                category = category,
                source = "manual"
            ).onSuccess {
                emitEvent("Memory saved privately.")
            }.onFailure {
                emitEvent("Could not save memory.", isError = true)
            }
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            repository.deleteMemory(currentUserId, memoryId)
                .onFailure { emitEvent("Could not remove memory.", isError = true) }
        }
    }

    fun deleteAllUserData(onComplete: () -> Unit = {}) {
        viewModelScope.launch {
            stopGeneration()
            _isDeletingAllData.value = true
            repository.deleteAllUserData(currentUserId)
                .onSuccess {
                    _activeConversationId.value = null
                    repository.ensureUserProfile(currentUserId, userDisplayName)
                    emitEvent("All conversations and personal memories deleted.")
                    onComplete()
                }
                .onFailure {
                    emitEvent("Failed to delete all data. Please try again.", isError = true)
                }
            _isDeletingAllData.value = false
        }
    }

    fun showEvent(message: String, isError: Boolean = false) {
        emitEvent(message, isError)
    }

    fun dismissEvent() {
        _uiEvent.value = null
    }

    private fun emitEvent(message: String, isError: Boolean = false) {
        _uiEvent.value = NanailaUiEvent(
            id = System.nanoTime(),
            message = message,
            isError = isError
        )
    }

    private fun buildConversationTitle(prompt: String): String {
        val clean = prompt.replace("\n", " ").trim()
        return if (clean.length <= 42) clean else clean.take(39) + "…"
    }

    private fun unwrapFirestoreCancellation(error: Throwable, opName: String): Throwable {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        runCatching { Log.w(TAG, "Error in $opName", rootError) }
        return rootError
    }

    companion object {
        private const val TAG = "NanailaVM"
        private const val STOP_TIMEOUT_MS = 5000L
    }
}
