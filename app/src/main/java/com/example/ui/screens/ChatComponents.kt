package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ChatConversation
import com.example.data.model.ChatMessage
import com.example.data.model.MessageStatus
import com.example.ui.components.NanailaLogoMark
import com.example.ui.components.NanailaOrb
import com.example.ui.theme.DeepObsidian
import com.example.ui.theme.DeepPurpleContainer
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorContainerDark
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.HairlineGlow
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.RoyalViolet
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.SurfaceGlass
import com.example.ui.theme.SurfaceHighest
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack
import com.example.ui.viewmodel.DataUiState
import com.example.ui.viewmodel.OrbState
import com.example.ui.viewmodel.StreamState
import com.example.voice.VoiceInputState

@Composable
fun NanailaDrawerContent(
    conversationsState: DataUiState<List<ChatConversation>>,
    activeConversationId: String?,
    memoryEnabled: Boolean,
    memoryCount: Int,
    onNewChat: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onOpenMemoryVault: () -> Unit,
    onOpenPrivacySettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(308.dp)
            .background(DeepObsidian)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        NanailaLogoMark(iconSize = 28.dp, showWordmark = true)

        Button(
            onClick = onNewChat,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = RoyalViolet.copy(alpha = 0.30f),
                contentColor = TextPrimary
            ),
            border = BorderStroke(
                1.dp,
                Brush.horizontalGradient(listOf(NeonPurple, ElectricBlue))
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("new_chat_button")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = ElectricBlue)
            Spacer(modifier = Modifier.width(8.dp))
            Text("New Chat", style = MaterialTheme.typography.labelLarge)
        }

        // Memory Vault shortcut
        Surface(
            onClick = onOpenMemoryVault,
            color = SurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(
                1.dp,
                if (memoryEnabled) ElectricBlue.copy(alpha = 0.4f) else HairlineGlow
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("open_memory_vault_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = null,
                    tint = if (memoryEnabled) ElectricBlue else TextMuted
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Personal Memory",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                        color = TextPrimary
                    )
                    Text(
                        text = if (memoryEnabled) "Active • $memoryCount saved" else "Paused • Tap to allow",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (memoryEnabled) ElectricBlue else TextSecondary
                    )
                }
            }
        }

        HorizontalDivider(color = HairlineGlow)

        Text(
            text = "CONVERSATIONS",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            letterSpacing = 1.2.sp
        )

        Box(modifier = Modifier.weight(1f)) {
            when (conversationsState) {
                is DataUiState.Loading -> {
                    Text(
                        text = "Loading history…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        modifier = Modifier.padding(8.dp)
                    )
                }

                is DataUiState.Error -> {
                    Text(
                        text = conversationsState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ErrorCrimson,
                        modifier = Modifier.padding(8.dp)
                    )
                }

                is DataUiState.Success -> {
                    val conversations = conversationsState.data
                    if (conversations.isEmpty()) {
                        Text(
                            text = "Your conversations will appear here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                            modifier = Modifier.padding(8.dp)
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 8.dp)
                        ) {
                            items(conversations, key = { it.id }) { conv ->
                                val isSelected = conv.id == activeConversationId
                                Surface(
                                    onClick = { onSelectConversation(conv.id) },
                                    color = if (isSelected) SurfaceGlass else SurfaceElevated.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) ElectricBlue.copy(alpha = 0.6f) else Color.Transparent
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("conversation_item_${conv.id}")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ChatBubbleOutline,
                                            contentDescription = null,
                                            tint = if (isSelected) ElectricBlue else TextMuted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = conv.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                                color = TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (conv.lastMessagePreview.isNotBlank()) {
                                                Text(
                                                    text = conv.lastMessagePreview,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = TextMuted,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = { onDeleteConversation(conv.id) },
                                            modifier = Modifier.testTag("delete_conv_${conv.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = "Delete conversation",
                                                tint = TextMuted,
                                                modifier = Modifier.size(18.dp)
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

        HorizontalDivider(color = HairlineGlow)

        Surface(
            onClick = onOpenPrivacySettings,
            color = SurfaceElevated,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, HairlineGlow),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("open_privacy_settings_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = null, tint = NeonPurple)
                Text(
                    text = "Privacy, Voice & Account",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
fun WelcomeOrbStage(
    userName: String,
    orbState: OrbState,
    voiceRmsLevel: Float,
    memoryEnabled: Boolean,
    onEnableMemory: () -> Unit,
    onSelectPrompt: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val suggestions = listOf(
        "বাংলায় আমার দিনটা সুন্দরভাবে সাজিয়ে দাও",
        "আমার জন্য একটি ছোট বাংলা কবিতা লেখো",
        "Summarize my top 3 focus habits in English",
        "Help me practice polite Bengali phrases"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        NanailaOrb(
            orbState = orbState,
            size = 152.dp,
            voiceRmsLevel = voiceRmsLevel
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "নমস্কার, ${userName.substringBefore(" ").ifBlank { "Friend" }}",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Speak or type in বাংলা or English — I'm here to help.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                textAlign = TextAlign.Center
            )
        }

        if (!memoryEnabled) {
            Surface(
                color = SurfaceElevated.copy(alpha = 0.9f),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = NeonPurple
                    )
                    Text(
                        text = "Allow private memory so NANAILA remembers your preferences?",
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                        color = TextSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onEnableMemory,
                        modifier = Modifier.testTag("enable_memory_prompt_button")
                    ) {
                        Text("Allow", color = ElectricBlue, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            suggestions.forEachIndexed { index, suggestion ->
                Surface(
                    onClick = { onSelectPrompt(suggestion) },
                    color = SurfaceElevated.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, HairlineGlow),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("starter_prompt_$index")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = ElectricBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = suggestion,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MessageBubbleCard(
    message: ChatMessage,
    isSpeakingThis: Boolean,
    isLastModelMessage: Boolean,
    onCopy: (String) -> Unit,
    onToggleSpeak: (String, String) -> Unit,
    onRetry: (ChatMessage) -> Unit
) {
    val isUser = message.role == "user"
    val status = MessageStatus.fromRaw(message.status)

    if (isUser) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterEnd
        ) {
            Surface(
                color = DeepPurpleContainer.copy(alpha = 0.92f),
                shape = RoundedCornerShape(
                    topStart = 20.dp,
                    topEnd = 6.dp,
                    bottomStart = 20.dp,
                    bottomEnd = 20.dp
                ),
                border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.55f)),
                modifier = Modifier.widthIn(max = 320.dp)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    } else {
        Surface(
            color = if (status == MessageStatus.ERROR) ErrorContainerDark.copy(alpha = 0.65f) else SurfaceElevated.copy(alpha = 0.92f),
            shape = RoundedCornerShape(
                topStart = 6.dp,
                topEnd = 20.dp,
                bottomStart = 20.dp,
                bottomEnd = 20.dp
            ),
            border = BorderStroke(
                1.dp,
                if (status == MessageStatus.ERROR) ErrorCrimson.copy(alpha = 0.55f) else HairlineGlow
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (status == MessageStatus.ERROR) ErrorCrimson else ElectricBlue
                            )
                    )
                    Text(
                        text = "NANAILA",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.1.sp
                        ),
                        color = if (status == MessageStatus.ERROR) ErrorCrimson else ElectricBlue
                    )
                    if (status == MessageStatus.STOPPED) {
                        Text(
                            text = "• Stopped",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                    }
                }

                Text(
                    text = formatMarkdownText(message.text),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )

                if (status == MessageStatus.ERROR && !message.errorMessage.isNullOrBlank()) {
                    Text(
                        text = message.errorMessage,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                        color = ErrorCrimson
                    )
                }

                // Action Row: Copy, Speak/Mute, Retry
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { onCopy(message.text) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("copy_button_${message.id}")
                    ) {
                        Icon(
                            Icons.Rounded.ContentCopy,
                            contentDescription = "Copy response",
                            tint = TextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Copy", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                    }

                    if (status != MessageStatus.ERROR) {
                        TextButton(
                            onClick = { onToggleSpeak(message.id, message.text) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("speak_button_${message.id}")
                        ) {
                            Icon(
                                imageVector = if (isSpeakingThis) Icons.Rounded.StopCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                                contentDescription = if (isSpeakingThis) "Mute voice" else "Speak response",
                                tint = if (isSpeakingThis) ElectricBlue else TextSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isSpeakingThis) "Stop" else "Speak",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSpeakingThis) ElectricBlue else TextSecondary
                            )
                        }
                    }

                    if (status == MessageStatus.ERROR || status == MessageStatus.STOPPED || isLastModelMessage) {
                        TextButton(
                            onClick = { onRetry(message) },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("retry_button_${message.id}")
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Retry response",
                                tint = if (status == MessageStatus.ERROR) ErrorCrimson else NeonPurple,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (status == MessageStatus.ERROR) ErrorCrimson else NeonPurple
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StreamingReplyCard(
    streamState: StreamState,
    onStopGeneration: () -> Unit
) {
    if (streamState == StreamState.Idle) return

    Surface(
        color = SurfaceElevated.copy(alpha = 0.96f),
        shape = RoundedCornerShape(
            topStart = 6.dp,
            topEnd = 20.dp,
            bottomStart = 20.dp,
            bottomEnd = 20.dp
        ),
        border = BorderStroke(
            1.dp,
            Brush.horizontalGradient(listOf(NeonPurple.copy(alpha = 0.7f), ElectricBlue.copy(alpha = 0.7f)))
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NanailaOrb(
                    orbState = if (streamState is StreamState.Thinking) OrbState.THINKING else OrbState.STREAMING,
                    size = 28.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (streamState is StreamState.Thinking) "NANAILA is thinking…" else "NANAILA is responding…",
                    style = MaterialTheme.typography.labelLarge,
                    color = ElectricBlue,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = onStopGeneration,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ErrorCrimson.copy(alpha = 0.55f)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.testTag("stop_generation_button")
                ) {
                    Icon(
                        Icons.Rounded.Stop,
                        contentDescription = "Stop generation",
                        tint = ErrorCrimson,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Stop", style = MaterialTheme.typography.labelSmall, color = ErrorCrimson)
                }
            }

            if (streamState is StreamState.Streaming && streamState.partialText.isNotEmpty()) {
                Text(
                    text = formatMarkdownText(streamState.partialText + " ▌"),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )
            }
        }
    }
}

@Composable
fun VoiceListeningBanner(
    voiceInputState: VoiceInputState,
    onStopListening: () -> Unit
) {
    AnimatedVisibility(
        visible = voiceInputState is VoiceInputState.Listening,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        val listening = voiceInputState as? VoiceInputState.Listening ?: return@AnimatedVisibility
        Surface(
            color = SurfaceGlass,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(
                1.dp,
                Brush.horizontalGradient(listOf(ElectricBlue, NeonPurple))
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp)
                .clickable { onStopListening() }
                .testTag("voice_listening_banner")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                NanailaOrb(
                    orbState = OrbState.LISTENING,
                    size = 42.dp,
                    voiceRmsLevel = listening.rmsLevel
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (listening.localeTag.startsWith("bn")) {
                            "শুনছি (বাংলা)… বলুন"
                        } else {
                            "Listening (English)… speak now"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricBlue
                    )
                    if (listening.partialText.isNotBlank()) {
                        Text(
                            text = listening.partialText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = "Tap to stop listening",
                    tint = NeonPurple
                )
            }
        }
    }
}

@Composable
fun FuturisticComposer(
    inputText: String,
    onInputChange: (String) -> Unit,
    isGenerating: Boolean,
    isListening: Boolean,
    voiceLocaleTag: String,
    onToggleVoiceLocale: () -> Unit,
    onMicClick: () -> Unit,
    onSendClick: () -> Unit,
    onStopClick: () -> Unit
) {
    Surface(
        color = DeepObsidian.copy(alpha = 0.96f),
        tonalElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Voice Language Toggle Pill (বাংলা / EN)
            Surface(
                onClick = onToggleVoiceLocale,
                color = SurfaceElevated,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, HairlineGlow),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("voice_locale_toggle")
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (voiceLocaleTag.startsWith("bn")) "বাং" else "EN",
                        style = MaterialTheme.typography.labelLarge,
                        color = ElectricBlue
                    )
                }
            }

            // Capsule Input Field
            Surface(
                color = SurfaceElevated,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(
                    1.dp,
                    if (isListening) ElectricBlue else HairlineGlow
                ),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    TextField(
                        value = inputText,
                        onValueChange = onInputChange,
                        placeholder = {
                            Text(
                                text = "Ask in বাংলা or English…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted
                            )
                        },
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = ElectricBlue
                        ),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (!isGenerating && inputText.isNotBlank()) onSendClick()
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("chat_input_field")
                    )

                    IconButton(
                        onClick = onMicClick,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                if (isListening) ElectricBlue.copy(alpha = 0.22f) else Color.Transparent
                            )
                            .testTag("voice_input_button")
                    ) {
                        Icon(
                            imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isListening) "Stop voice input" else "Start voice input",
                            tint = if (isListening) ElectricBlue else TextSecondary
                        )
                    }
                }
            }

            // Send / Stop Generation Button
            val actionTag = if (isGenerating) "composer_stop_button" else "send_message_button"
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        if (isGenerating) {
                            Brush.linearGradient(listOf(ErrorCrimson, RoyalViolet))
                        } else if (inputText.isNotBlank()) {
                            Brush.linearGradient(listOf(RoyalViolet, ElectricBlue))
                        } else {
                            Brush.linearGradient(listOf(SurfaceHighest, SurfaceHighest))
                        }
                    )
                    .clickable(enabled = isGenerating || inputText.isNotBlank()) {
                        if (isGenerating) onStopClick() else onSendClick()
                    }
                    .testTag(actionTag),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (isGenerating) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.Send,
                    contentDescription = if (isGenerating) "Stop generation" else "Send message",
                    tint = if (isGenerating || inputText.isNotBlank()) Color.White else TextMuted,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private fun formatMarkdownText(raw: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    val len = raw.length
    while (i < len) {
        when {
            raw.startsWith("**", i) -> {
                val end = raw.indexOf("**", i + 2)
                if (end != -1) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = TextPrimary)) {
                        append(raw.substring(i + 2, end))
                    }
                    i = end + 2
                } else {
                    append("**")
                    i += 2
                }
            }
            raw[i] == '`' -> {
                val end = raw.indexOf('`', i + 1)
                if (end != -1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = MonoFontFamily,
                            color = ElectricBlue,
                            background = VoidBlack.copy(alpha = 0.55f)
                        )
                    ) {
                        append(" ${raw.substring(i + 1, end)} ")
                    }
                    i = end + 1
                } else {
                    append('`')
                    i++
                }
            }
            else -> {
                append(raw[i])
                i++
            }
        }
    }
}
