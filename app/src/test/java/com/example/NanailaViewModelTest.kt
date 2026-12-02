package com.example

import com.example.data.ai.ExtractedMemoryCandidate
import com.example.data.ai.FirebaseNanailaAiEngine
import com.example.data.ai.NanailaAiEngine
import com.example.data.model.ChatConversation
import com.example.data.model.ChatMessage
import com.example.data.model.LanguageUtils
import com.example.data.model.PersonalMemory
import com.example.data.model.PreferredLanguage
import com.example.data.model.UserProfile
import com.example.data.repository.NanailaDataRepository
import com.example.ui.viewmodel.DataUiState
import com.example.ui.viewmodel.NanailaViewModel
import com.example.ui.viewmodel.StreamState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NanailaViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `detectLanguageHint detects Bengali English and mixed inputs`() {
        assertEquals("bn", LanguageUtils.detectLanguageHint("কেমন আছো নানাইলা?"))
        assertEquals("en", LanguageUtils.detectLanguageHint("Hello NANAILA"))
        assertEquals("mixed", LanguageUtils.detectLanguageHint("Hello নানাইলা"))
    }

    @Test
    fun `sanitizeChatHistory enforces strict user-model alternation and strips errors`() {
        val raw = listOf(
            ChatMessage(id = "0", role = "model", text = "Orphan leading model", status = "completed"),
            ChatMessage(id = "1", role = "user", text = "নমস্কার নানাইলা", status = "completed"),
            ChatMessage(id = "2", role = "model", text = "Failed reply", status = "error", errorMessage = "503"),
            ChatMessage(id = "3", role = "user", text = "তুমি কি শুনতে পাচ্ছো?", status = "completed"),
            ChatMessage(id = "4", role = "model", text = "হ্যাঁ, আমি শুনতে পাচ্ছি!", status = "completed"),
            ChatMessage(id = "5", role = "user", text = "Trailing unsent user turn", status = "completed")
        )

        val sanitized = FirebaseNanailaAiEngine.sanitizeChatHistory(raw, maxTurns = 24)
        assertEquals(2, sanitized.size)
        assertEquals("user", sanitized[0].role)
        assertEquals("নমস্কার নানাইলা\n\nতুমি কি শুনতে পাচ্ছো?", sanitized[0].text)
        assertEquals("model", sanitized[1].role)
        assertEquals("হ্যাঁ, আমি শুনতে পাচ্ছি!", sanitized[1].text)
    }

    @Test
    fun `buildSystemInstructionText prioritizes Bengali and gates memory strictly`() {
        val memory = PersonalMemory(id = "m1", content = "User name is Rafi", category = "fact")

        val bnInstruction = FirebaseNanailaAiEngine.buildSystemInstructionText(
            userMessage = "আজকের আবহাওয়া কেমন?",
            preferredLanguage = PreferredLanguage.AUTO,
            memories = listOf(memory),
            memoryEnabled = true
        )
        assertTrue(bnInstruction.contains("Prioritize natural, idiomatic, polite Bengali"))
        assertTrue(bnInstruction.contains("User name is Rafi"))

        val enNoMemoryInstruction = FirebaseNanailaAiEngine.buildSystemInstructionText(
            userMessage = "Summarize clean architecture",
            preferredLanguage = PreferredLanguage.ENGLISH,
            memories = listOf(memory),
            memoryEnabled = false
        )
        assertTrue(enNoMemoryInstruction.contains("Always respond in clear, warm, natural English"))
        assertFalse(enNoMemoryInstruction.contains("User name is Rafi"))
    }

    @Test
    fun `isTransientAiFailure distinguishes failover errors from fatal 400 and 403 errors`() {
        assertTrue(FirebaseNanailaAiEngine.isTransientServerMessage("HTTP 503 service unavailable"))
        assertTrue(FirebaseNanailaAiEngine.isTransientServerMessage("HTTP 429 too many requests"))
        assertTrue(FirebaseNanailaAiEngine.isTransientServerMessage("Model overloaded due to high demand"))
        assertTrue(FirebaseNanailaAiEngine.isTransientServerMessage("DEADLINE_EXCEEDED"))

        assertFalse(FirebaseNanailaAiEngine.isTransientServerMessage("HTTP 400 invalid argument"))
        assertFalse(FirebaseNanailaAiEngine.isTransientServerMessage("HTTP 403 App Check token invalid"))
        assertFalse(FirebaseNanailaAiEngine.isTransientServerMessage("HTTP 401 unauthorized"))
        assertFalse(FirebaseNanailaAiEngine.isTransientAiFailure(IllegalStateException("Local failure")))
    }

    @Test
    fun `multi-turn Bengali and English conversation maintains history speaks aloud and supports chat switching`() = runTest(testDispatcher) {
        val repo = FakeNanailaRepository()
        val ai = ScriptedBilingualAiEngine()
        val vm = NanailaViewModel(repo, ai, "uid_1", "Rafi")

        val spokenReplies = mutableListOf<Pair<String, String>>()
        vm.registerAutoSpeakHandler { id, text -> spokenReplies.add(id to text) }
        vm.setAutoSpeak(true)
        advanceUntilIdle()

        // Turn 1: Bengali
        vm.sendMessage("কেমন আছো নানাইলা?")
        advanceUntilIdle()
        val conv1Id = vm.activeConversationId.value!!
        assertEquals(2, repo.messagesMap[conv1Id]!!.value.size)
        assertTrue(repo.messagesMap[conv1Id]!!.value[1].text.contains("নমস্কার"))
        assertEquals(1, spokenReplies.size)

        // Turn 2: English in the same conversation — verifies bilingual history passed to AI
        vm.sendMessage("Can you summarize our chat in English?")
        advanceUntilIdle()
        assertEquals(2, ai.recordedHistories.last().size)
        assertEquals("user", ai.recordedHistories.last()[0].role)
        assertEquals("model", ai.recordedHistories.last()[1].role)
        assertEquals(4, repo.messagesMap[conv1Id]!!.value.size)
        assertTrue(repo.messagesMap[conv1Id]!!.value[3].text.contains("English summary"))
        assertEquals(2, spokenReplies.size)

        // Start a brand-new conversation and switch back cleanly
        vm.startNewChat()
        assertNull(vm.activeConversationId.value)
        vm.sendMessage("Second thread in English")
        advanceUntilIdle()
        val conv2Id = vm.activeConversationId.value!!
        assertTrue(conv1Id != conv2Id)
        assertEquals(0, ai.recordedHistories.last().size)

        vm.selectConversation(conv1Id)
        advanceUntilIdle()
        assertEquals(conv1Id, vm.activeConversationId.value)
        val loaded = (vm.activeMessagesState.value as DataUiState.Success).data
        assertEquals(4, loaded.size)
    }

    @Test
    fun `stopGeneration preserves partial reply as stopped and retry regenerates it`() = runTest(testDispatcher) {
        val repo = FakeNanailaRepository()
        val ai = FakeNanailaAiEngine(
            chunks = listOf("প্রথম অংশ ", "দ্বিতীয় অংশ ", "শেষ অংশ"),
            delayPerChunkMs = 50L
        )
        val vm = NanailaViewModel(repo, ai, "uid_1", "Rafi")
        advanceUntilIdle()

        vm.sendMessage("একটি গল্প বলো")
        advanceTimeBy(75L) // First chunk emitted, second chunk still streaming

        assertTrue(vm.streamState.value is StreamState.Streaming)
        vm.stopGeneration()
        advanceUntilIdle()

        val convId = vm.activeConversationId.value!!
        val stoppedMsg = repo.messagesMap[convId]!!.value.last()
        assertEquals("stopped", stoppedMsg.status)
        assertEquals("প্রথম অংশ", stoppedMsg.text)

        vm.retryMessage(stoppedMsg)
        advanceUntilIdle()

        val retriedMsg = repo.messagesMap[convId]!!.value.last()
        assertEquals("completed", retriedMsg.status)
        assertEquals("প্রথম অংশ দ্বিতীয় অংশ শেষ অংশ", retriedMsg.text)
    }

    @Test
    fun `sendMessage streams reply saves history and respects memory permission`() = runTest(testDispatcher) {
        val repo = FakeNanailaRepository()
        val ai = FakeNanailaAiEngine(
            chunks = listOf("নমস্কার! ", "আমি ভালো আছি।"),
            memoryCandidate = ExtractedMemoryCandidate("User speaks Bengali", "preference")
        )
        val vm = NanailaViewModel(repo, ai, "uid_1", "Rafi")

        val collectJob = backgroundScope.launch {
            vm.activeMessagesState.collect {}
        }
        advanceUntilIdle()

        // Initially memory is disabled -> should NOT auto-save memory
        vm.sendMessage("কেমন আছো নানাইলা?")
        advanceUntilIdle()

        val convs = repo.conversations.value
        assertEquals(1, convs.size)
        assertEquals("bn", convs.first().languageHint)
        val msgs = repo.messagesMap[convs.first().id]?.value.orEmpty()
        assertEquals(2, msgs.size)
        assertEquals("নমস্কার! আমি ভালো আছি।", msgs[1].text)
        assertEquals(0, repo.memories.value.size)

        // Enable memory permission and send another message
        vm.setMemoryPermission(true)
        advanceUntilIdle()
        assertTrue(repo.profile.value?.memoryEnabled == true)

        vm.sendMessage("আমার প্রিয় ভাষা বাংলা।")
        advanceUntilIdle()
        assertEquals(1, repo.memories.value.size)
        assertEquals("User speaks Bengali", repo.memories.value.first().content)
        collectJob.cancel()
    }

    @Test
    fun `failed response can be retried and new chat resets conversation`() = runTest(testDispatcher) {
        val repo = FakeNanailaRepository()
        val ai = FakeNanailaAiEngine(
            chunks = listOf("Recovered response"),
            shouldFailFirst = true
        )
        val vm = NanailaViewModel(repo, ai, "uid_1", "Rafi")
        val collectJob = backgroundScope.launch {
            vm.activeMessagesState.collect {}
        }
        advanceUntilIdle()

        vm.sendMessage("Tell me a quote")
        advanceUntilIdle()

        val convId = vm.activeConversationId.value!!
        val failedMsg = repo.messagesMap[convId]!!.value.last()
        assertEquals("error", failedMsg.status)

        vm.retryMessage(failedMsg)
        advanceUntilIdle()

        val updatedMsg = repo.messagesMap[convId]!!.value.last()
        assertEquals("completed", updatedMsg.status)
        assertEquals("Recovered response", updatedMsg.text)

        vm.startNewChat()
        assertNull(vm.activeConversationId.value)
        assertEquals(StreamState.Idle, vm.streamState.value)
        collectJob.cancel()
    }

    @Test
    fun `deleteAllUserData clears conversations memories and resets active chat`() = runTest(testDispatcher) {
        val repo = FakeNanailaRepository()
        val ai = FakeNanailaAiEngine(chunks = listOf("Hello!"))
        val vm = NanailaViewModel(repo, ai, "uid_1", "Rafi")
        advanceUntilIdle()

        vm.addManualMemory("Loves dark futuristic UI", "preference")
        vm.sendMessage("Hello")
        advanceUntilIdle()

        assertFalse(repo.conversations.value.isEmpty())
        assertFalse(repo.memories.value.isEmpty())

        var callbackRan = false
        vm.deleteAllUserData { callbackRan = true }
        advanceUntilIdle()

        assertTrue(callbackRan)
        assertTrue(repo.conversations.value.isEmpty())
        assertTrue(repo.memories.value.isEmpty())
        assertNull(vm.activeConversationId.value)
    }
}

private class ScriptedBilingualAiEngine : NanailaAiEngine {
    val recordedHistories = mutableListOf<List<ChatMessage>>()

    override fun streamReply(
        history: List<ChatMessage>,
        userMessage: String,
        preferredLanguage: PreferredLanguage,
        memories: List<PersonalMemory>,
        memoryEnabled: Boolean
    ): Flow<String> = flow {
        recordedHistories.add(history)
        delay(5)
        if (LanguageUtils.containsBengali(userMessage)) {
            emit("নমস্কার! ")
            delay(5)
            emit("আমি খুব ভালো আছি, আপনাকে কীভাবে সাহায্য করতে পারি?")
        } else {
            emit("Here is your ")
            delay(5)
            emit("English summary ready for review.")
        }
    }

    override suspend fun extractMemoryCandidate(
        userMessage: String,
        existingMemories: List<PersonalMemory>
    ): ExtractedMemoryCandidate? = null
}

private class FakeNanailaAiEngine(
    private val chunks: List<String>,
    private val memoryCandidate: ExtractedMemoryCandidate? = null,
    private var shouldFailFirst: Boolean = false,
    private val delayPerChunkMs: Long = 10L
) : NanailaAiEngine {
    override fun streamReply(
        history: List<ChatMessage>,
        userMessage: String,
        preferredLanguage: PreferredLanguage,
        memories: List<PersonalMemory>,
        memoryEnabled: Boolean
    ): Flow<String> = flow {
        if (shouldFailFirst) {
            shouldFailFirst = false
            throw RuntimeException("Transient network error")
        }
        for (chunk in chunks) {
            delay(delayPerChunkMs)
            emit(chunk)
        }
    }

    override suspend fun extractMemoryCandidate(
        userMessage: String,
        existingMemories: List<PersonalMemory>
    ): ExtractedMemoryCandidate? = memoryCandidate
}

private class FakeNanailaRepository : NanailaDataRepository {
    val profile = MutableStateFlow<UserProfile?>(null)
    val memories = MutableStateFlow<List<PersonalMemory>>(emptyList())
    val conversations = MutableStateFlow<List<ChatConversation>>(emptyList())
    val messagesMap = mutableMapOf<String, MutableStateFlow<List<ChatMessage>>>()
    private var seq = 1

    override fun observeUserProfile(userId: String): Flow<UserProfile?> = profile
    override fun observeMemories(userId: String): Flow<List<PersonalMemory>> = memories
    override fun observeConversations(userId: String): Flow<List<ChatConversation>> = conversations
    override fun observeMessages(userId: String, conversationId: String): Flow<List<ChatMessage>> =
        messagesMap.getOrPut(conversationId) { MutableStateFlow(emptyList()) }

    override suspend fun ensureUserProfile(userId: String, displayName: String): Result<Unit> {
        if (profile.value == null) {
            profile.value = UserProfile(id = userId, userId = userId, displayName = displayName)
        }
        return Result.success(Unit)
    }

    override suspend fun updateMemoryPermission(userId: String, enabled: Boolean): Result<Unit> {
        profile.value = profile.value?.copy(memoryEnabled = enabled)
        return Result.success(Unit)
    }

    override suspend fun updateAutoSpeak(userId: String, enabled: Boolean): Result<Unit> {
        profile.value = profile.value?.copy(autoSpeakResponses = enabled)
        return Result.success(Unit)
    }

    override suspend fun updatePreferredLanguage(userId: String, language: String): Result<Unit> {
        profile.value = profile.value?.copy(preferredLanguage = language)
        return Result.success(Unit)
    }

    override suspend fun addMemory(
        userId: String,
        content: String,
        category: String,
        source: String
    ): Result<String> {
        val id = "mem_${seq++}"
        memories.value = listOf(PersonalMemory(id, userId, content, category, source)) + memories.value
        return Result.success(id)
    }

    override suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        memories.value = memories.value.filterNot { it.id == memoryId }
        return Result.success(Unit)
    }

    override suspend fun createConversation(
        userId: String,
        title: String,
        languageHint: String
    ): Result<String> {
        val id = "conv_${seq++}"
        conversations.value = listOf(ChatConversation(id, userId, title, "", languageHint, 0)) + conversations.value
        messagesMap[id] = MutableStateFlow(emptyList())
        return Result.success(id)
    }

    override suspend fun updateConversationMeta(
        userId: String,
        conversationId: String,
        title: String?,
        lastMessagePreview: String,
        languageHint: String,
        messageCount: Long
    ): Result<Unit> {
        conversations.value = conversations.value.map {
            if (it.id == conversationId) {
                it.copy(
                    title = title ?: it.title,
                    lastMessagePreview = lastMessagePreview,
                    languageHint = languageHint,
                    messageCount = messageCount
                )
            } else it
        }
        return Result.success(Unit)
    }

    override suspend fun deleteConversation(userId: String, conversationId: String): Result<Unit> {
        conversations.value = conversations.value.filterNot { it.id == conversationId }
        messagesMap.remove(conversationId)
        return Result.success(Unit)
    }

    override suspend fun saveMessage(
        userId: String,
        conversationId: String,
        role: String,
        text: String,
        status: String,
        errorMessage: String?
    ): Result<String> {
        val id = "msg_${seq++}"
        val flow = messagesMap.getOrPut(conversationId) { MutableStateFlow(emptyList()) }
        flow.value = flow.value + ChatMessage(id, userId, conversationId, role, text, status, errorMessage)
        return Result.success(id)
    }

    override suspend fun updateMessage(
        userId: String,
        conversationId: String,
        messageId: String,
        text: String,
        status: String,
        errorMessage: String?
    ): Result<Unit> {
        val flow = messagesMap[conversationId] ?: return Result.success(Unit)
        flow.value = flow.value.map {
            if (it.id == messageId) it.copy(text = text, status = status, errorMessage = errorMessage) else it
        }
        return Result.success(Unit)
    }

    override suspend fun deleteAllUserData(userId: String): Result<Unit> {
        memories.value = emptyList()
        conversations.value = emptyList()
        messagesMap.clear()
        profile.value = null
        return Result.success(Unit)
    }
}
