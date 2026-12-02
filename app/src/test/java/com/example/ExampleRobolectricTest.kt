package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ChatMessage
import com.example.data.model.PersonalMemory
import com.example.data.model.PreferredLanguage
import com.example.data.model.UserProfile
import com.example.ui.screens.FuturisticComposer
import com.example.ui.screens.MemoryVaultScreen
import com.example.ui.screens.MessageBubbleCard
import com.example.ui.screens.PrivacySettingsSheet
import com.example.ui.screens.StreamingReplyCard
import com.example.ui.screens.WelcomeOrbStage
import com.example.ui.theme.NanailaTheme
import com.example.ui.viewmodel.DataUiState
import com.example.ui.viewmodel.OrbState
import com.example.ui.viewmodel.StreamState
import com.example.voice.VoiceController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `app resources and database config are properly set for NANAILA`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals("NANAILA", context.getString(R.string.app_name))
        assertTrue(context.getString(R.string.firestore_database_id).isNotBlank())
    }

    @Test
    fun `voice speech sanitizer and chunker handle Bengali and Markdown cleanly`() {
        val raw = "**নমস্কার!** এখানে [একটি লিংক](https://example.com) এবং `code()` আছে।\n```kotlin\nval x = 1\n```"
        val cleaned = VoiceController.sanitizeForSpeech(raw)
        assertEquals("নমস্কার! এখানে একটি লিংক এবং code() আছে। code block omitted", cleaned)

        val longBengali = "আমি বাংলায় কথা বলছি। ".repeat(20)
        val chunks = VoiceController.chunkSpeechText(longBengali, maxChars = 120)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 120 })
    }

    @Test
    fun `welcome orb stage triggers bilingual starter prompts and memory permission`() {
        var selectedPrompt: String? = null
        var memoryAllowed = false

        composeTestRule.setContent {
            NanailaTheme {
                WelcomeOrbStage(
                    userName = "Rafi",
                    orbState = OrbState.IDLE,
                    voiceRmsLevel = 0f,
                    memoryEnabled = false,
                    onEnableMemory = { memoryAllowed = true },
                    onSelectPrompt = { selectedPrompt = it }
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("নমস্কার, Rafi").assertIsDisplayed()
        composeTestRule.onNodeWithTag("enable_memory_prompt_button").performClick()
        assertTrue(memoryAllowed)

        composeTestRule.onNodeWithTag("starter_prompt_0").performClick()
        assertEquals("বাংলায় আমার দিনটা সুন্দরভাবে সাজিয়ে দাও", selectedPrompt)
    }

    @Test
    fun `privacy settings sheet switches language toggles voice and confirms delete all`() {
        var selectedLang: PreferredLanguage? = null
        var autoSpeakVal: Boolean? = null
        var deleteAllConfirmed = false

        composeTestRule.setContent {
            NanailaTheme {
                PrivacySettingsSheet(
                    userDisplayName = "Rafi",
                    userEmail = "rafi@example.com",
                    userPhotoUrl = null,
                    profile = UserProfile(
                        id = "u1",
                        userId = "u1",
                        displayName = "Rafi",
                        preferredLanguage = "auto",
                        autoSpeakResponses = false,
                        memoryEnabled = false
                    ),
                    isDeletingAllData = false,
                    onDismiss = {},
                    onLanguageSelected = { selectedLang = it },
                    onToggleAutoSpeak = { autoSpeakVal = it },
                    onToggleMemory = {},
                    onOpenMemoryVault = {},
                    onDeleteAllData = { deleteAllConfirmed = true },
                    onSignOut = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lang_chip_bn").performClick()
        assertEquals(PreferredLanguage.BENGALI, selectedLang)

        composeTestRule.onNodeWithTag("auto_speak_switch").performClick()
        assertEquals(true, autoSpeakVal)

        composeTestRule.onNodeWithTag("delete_all_data_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("confirm_delete_all_button").performClick()
        assertTrue(deleteAllConfirmed)
    }

    @Test
    fun `memory vault displays toggle and allows adding personal memory`() {
        var toggledTo: Boolean? = null
        var addedContent: String? = null
        var addedCategory: String? = null

        composeTestRule.setContent {
            NanailaTheme {
                MemoryVaultScreen(
                    memoryEnabled = false,
                    memoriesState = DataUiState.Success(
                        listOf(
                            PersonalMemory(
                                id = "mem1",
                                userId = "uid1",
                                content = "Prefers Bengali explanations",
                                category = "preference",
                                source = "manual"
                            )
                        )
                    ),
                    onToggleMemoryPermission = { toggledTo = it },
                    onAddMemory = { c, cat ->
                        addedContent = c
                        addedCategory = cat
                    },
                    onDeleteMemory = {},
                    onBack = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("memory_permission_switch").performClick()
        assertEquals(true, toggledTo)

        composeTestRule.onNodeWithTag("manual_memory_input").performScrollTo().performTextInput("Call me Rafi")
        composeTestRule.onNodeWithTag("add_memory_button").performScrollTo().performClick()
        assertEquals("Call me Rafi", addedContent)
        assertEquals("preference", addedCategory)

        composeTestRule.onNodeWithTag("memory_vault_list")
            .performScrollToNode(hasText("Prefers Bengali explanations"))
        composeTestRule.onNodeWithText("Prefers Bengali explanations").assertIsDisplayed()
    }

    @Test
    fun `message bubble actions copy speak and retry work`() {
        var copiedText: String? = null
        var spokenId: String? = null
        var retriedMsg: ChatMessage? = null

        val completedMsg = ChatMessage(
            id = "msg_ok",
            userId = "uid1",
            conversationId = "conv1",
            role = "model",
            text = "নমস্কার! আমি নানাইলা।",
            status = "completed"
        )

        val failedMessage = ChatMessage(
            id = "msg_err",
            userId = "uid1",
            conversationId = "conv1",
            role = "model",
            text = "আমি উত্তর দিতে পারিনি।",
            status = "error",
            errorMessage = "Network timeout"
        )

        composeTestRule.setContent {
            NanailaTheme {
                Column {
                    MessageBubbleCard(
                        message = completedMsg,
                        isSpeakingThis = false,
                        isLastModelMessage = false,
                        onCopy = { copiedText = it },
                        onToggleSpeak = { id, _ -> spokenId = id },
                        onRetry = { retriedMsg = it }
                    )
                    MessageBubbleCard(
                        message = failedMessage,
                        isSpeakingThis = false,
                        isLastModelMessage = true,
                        onCopy = { copiedText = it },
                        onToggleSpeak = { id, _ -> spokenId = id },
                        onRetry = { retriedMsg = it }
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("speak_button_msg_ok").performClick()
        assertEquals("msg_ok", spokenId)

        composeTestRule.onNodeWithTag("copy_button_msg_err").performClick()
        assertEquals("আমি উত্তর দিতে পারিনি।", copiedText)

        composeTestRule.onNodeWithTag("retry_button_msg_err").performClick()
        assertEquals("msg_err", retriedMsg?.id)
    }

    @Test
    fun `streaming card and composer stop button trigger stop generation`() {
        var stopCount = 0
        var toggledLocale = false

        composeTestRule.setContent {
            NanailaTheme {
                Column {
                    StreamingReplyCard(
                        streamState = StreamState.Streaming("c1", "Hi", "নমস্কার! আমি নানাইলা।"),
                        onStopGeneration = { stopCount++ }
                    )
                    FuturisticComposer(
                        inputText = "",
                        onInputChange = {},
                        isGenerating = true,
                        isListening = false,
                        voiceLocaleTag = "bn-BD",
                        onToggleVoiceLocale = { toggledLocale = true },
                        onMicClick = {},
                        onSendClick = {},
                        onStopClick = { stopCount++ }
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("stop_generation_button").performClick()
        composeTestRule.onNodeWithTag("composer_stop_button").performClick()
        composeTestRule.onNodeWithTag("voice_locale_toggle").performClick()

        assertEquals(2, stopCount)
        assertTrue(toggledLocale)
    }
}
