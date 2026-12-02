package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.PreferredLanguage
import com.example.ui.components.NanailaLogoMark
import com.example.ui.components.NanailaOrb
import com.example.ui.theme.DeepObsidian
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ErrorCrimson
import com.example.ui.theme.HairlineGlow
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack
import com.example.ui.viewmodel.DataUiState
import com.example.ui.viewmodel.NanailaViewModel
import com.example.ui.viewmodel.OrbState
import com.example.ui.viewmodel.StreamState
import com.example.voice.VoiceController
import com.example.voice.VoiceInputState
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    viewModel: NanailaViewModel,
    userDisplayName: String,
    userEmail: String?,
    userPhotoUrl: String?,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val snackbarHostState = remember { SnackbarHostState() }

    val voiceController = remember(context) { VoiceController(context) }
    DisposableEffect(voiceController) {
        viewModel.registerAutoSpeakHandler { messageId, text ->
            voiceController.speak(messageId, text)
        }
        onDispose {
            voiceController.release()
        }
    }

    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val conversationsState by viewModel.conversationsState.collectAsStateWithLifecycle()
    val activeConversationId by viewModel.activeConversationId.collectAsStateWithLifecycle()
    val activeMessagesState by viewModel.activeMessagesState.collectAsStateWithLifecycle()
    val memoriesState by viewModel.memoriesState.collectAsStateWithLifecycle()
    val streamState by viewModel.streamState.collectAsStateWithLifecycle()
    val voiceLocaleTag by viewModel.voiceInputLocale.collectAsStateWithLifecycle()
    val uiEvent by viewModel.uiEvent.collectAsStateWithLifecycle()
    val isDeletingAllData by viewModel.isDeletingAllData.collectAsStateWithLifecycle()

    val voiceInputState by voiceController.inputState.collectAsStateWithLifecycle()
    val voiceOutputState by voiceController.outputState.collectAsStateWithLifecycle()

    var inputText by rememberSaveable { mutableStateOf("") }
    var showMemoryVault by rememberSaveable { mutableStateOf(false) }
    var showPrivacySheet by rememberSaveable { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceController.startListening(voiceLocaleTag) { transcript ->
                inputText = if (inputText.isBlank()) transcript else "$inputText $transcript"
            }
        } else {
            viewModel.showEvent(
                "Microphone permission is needed for voice input.",
                isError = true
            )
        }
    }

    fun triggerVoiceInput() {
        if (voiceInputState is VoiceInputState.Listening) {
            voiceController.stopListening()
            return
        }
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            voiceController.startListening(voiceLocaleTag) { transcript ->
                inputText = if (inputText.isBlank()) transcript else "$inputText $transcript"
            }
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(uiEvent) {
        uiEvent?.let { event ->
            snackbarHostState.showSnackbar(event.message)
            viewModel.dismissEvent()
        }
    }

    LaunchedEffect(voiceInputState) {
        val err = voiceInputState as? VoiceInputState.Error ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(err.message)
        voiceController.clearInputError()
    }

    LaunchedEffect(voiceOutputState.lastNotice) {
        val notice = voiceOutputState.lastNotice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(notice)
        voiceController.dismissNotice()
    }

    val orbState = when {
        voiceInputState is VoiceInputState.Listening -> OrbState.LISTENING
        streamState is StreamState.Thinking -> OrbState.THINKING
        streamState is StreamState.Streaming -> OrbState.STREAMING
        voiceOutputState.isSpeaking -> OrbState.SPEAKING
        activeMessagesState is DataUiState.Error || voiceInputState is VoiceInputState.Error -> OrbState.ERROR
        else -> OrbState.IDLE
    }

    val voiceRms = (voiceInputState as? VoiceInputState.Listening)?.rmsLevel ?: 0f
    val memoryEnabled = userProfile?.memoryEnabled == true
    val memoryCount = (memoriesState as? DataUiState.Success)?.data?.size ?: 0

    if (showMemoryVault) {
        MemoryVaultScreen(
            memoryEnabled = memoryEnabled,
            memoriesState = memoriesState,
            onToggleMemoryPermission = viewModel::setMemoryPermission,
            onAddMemory = viewModel::addManualMemory,
            onDeleteMemory = viewModel::deleteMemory,
            onBack = { showMemoryVault = false },
            modifier = modifier
        )
        return
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isExpandedScreen = maxWidth >= 840.dp

        val mainChatArea: @Composable () -> Unit = {
            val listState = rememberLazyListState()
            val messages = (activeMessagesState as? DataUiState.Success)?.data.orEmpty()

            LaunchedEffect(messages.size, streamState) {
                val totalItems = messages.size + if (streamState != StreamState.Idle) 1 else 0
                if (totalItems > 0) {
                    listState.animateScrollToItem(totalItems - 1)
                }
            }

            Scaffold(
                containerColor = VoidBlack,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                topBar = {
                    Surface(
                        color = DeepObsidian.copy(alpha = 0.92f),
                        tonalElevation = 2.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .statusBarsPadding()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (!isExpandedScreen) {
                                IconButton(
                                    onClick = { scope.launch { drawerState.open() } },
                                    modifier = Modifier.testTag("drawer_menu_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Menu,
                                        contentDescription = "Open chat history and settings",
                                        tint = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }

                            NanailaOrb(
                                orbState = orbState,
                                size = 32.dp,
                                voiceRmsLevel = voiceRms
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                NanailaLogoMark(iconSize = 20.dp, showWordmark = true)
                                Text(
                                    text = when (orbState) {
                                        OrbState.LISTENING -> "Listening…"
                                        OrbState.THINKING -> "Thinking…"
                                        OrbState.STREAMING -> "Responding…"
                                        OrbState.SPEAKING -> "Speaking aloud"
                                        OrbState.ERROR -> "Attention needed"
                                        OrbState.IDLE -> PreferredLanguage.fromCode(
                                            userProfile?.preferredLanguage ?: "auto"
                                        ).label
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricBlue
                                )
                            }

                            IconButton(
                                onClick = { showMemoryVault = true },
                                modifier = Modifier.testTag("topbar_memory_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Psychology,
                                    contentDescription = "Personal Memory Vault",
                                    tint = if (memoryEnabled) NeonPurple else TextSecondary
                                )
                            }

                            IconButton(
                                onClick = {
                                    voiceController.cancelListening()
                                    voiceController.stopSpeaking()
                                    viewModel.startNewChat()
                                },
                                modifier = Modifier.testTag("topbar_new_chat_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Start new chat",
                                    tint = ElectricBlue
                                )
                            }
                        }
                    }
                },
                bottomBar = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        VoiceListeningBanner(
                            voiceInputState = voiceInputState,
                            onStopListening = { voiceController.stopListening() }
                        )
                        FuturisticComposer(
                            inputText = inputText,
                            onInputChange = { inputText = it },
                            isGenerating = streamState != StreamState.Idle,
                            isListening = voiceInputState is VoiceInputState.Listening,
                            voiceLocaleTag = voiceLocaleTag,
                            onToggleVoiceLocale = { viewModel.toggleVoiceInputLocale() },
                            onMicClick = { triggerVoiceInput() },
                            onSendClick = {
                                val textToSend = inputText
                                inputText = ""
                                viewModel.sendMessage(textToSend)
                            },
                            onStopClick = { viewModel.stopGeneration() }
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(listOf(VoidBlack, DeepObsidian, VoidBlack))
                        )
                        .padding(innerPadding),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 760.dp)
                            .fillMaxSize()
                    ) {
                        when (val msgState = activeMessagesState) {
                            is DataUiState.Loading -> {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = ElectricBlue)
                                }
                            }

                            is DataUiState.Error -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        color = SurfaceElevated,
                                        shape = RoundedCornerShape(18.dp),
                                        border = BorderStroke(1.dp, ErrorCrimson.copy(alpha = 0.5f))
                                    ) {
                                        Text(
                                            text = msgState.message,
                                            color = ErrorCrimson,
                                            style = MaterialTheme.typography.bodyLarge,
                                            modifier = Modifier.padding(16.dp)
                                        )
                                    }
                                }
                            }

                            is DataUiState.Success -> {
                                val list = msgState.data
                                if (list.isEmpty() && streamState == StreamState.Idle) {
                                    LazyColumn(
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(vertical = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        item {
                                            WelcomeOrbStage(
                                                userName = userProfile?.displayName ?: userDisplayName,
                                                orbState = orbState,
                                                voiceRmsLevel = voiceRms,
                                                memoryEnabled = memoryEnabled,
                                                onEnableMemory = { viewModel.setMemoryPermission(true) },
                                                onSelectPrompt = { prompt -> viewModel.sendMessage(prompt) }
                                            )
                                        }
                                    }
                                } else {
                                    val lastModelMsgId = list.lastOrNull { it.role == "model" }?.id
                                    LazyColumn(
                                        state = listState,
                                        modifier = Modifier.fillMaxSize(),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        itemsIndexed(
                                            items = list,
                                            key = { _, item -> item.id }
                                        ) { _, message ->
                                            val isSpeakingThis = voiceOutputState.isSpeaking &&
                                                voiceOutputState.speakingMessageId == message.id
                                            MessageBubbleCard(
                                                message = message,
                                                isSpeakingThis = isSpeakingThis,
                                                isLastModelMessage = message.id == lastModelMsgId,
                                                onCopy = { text ->
                                                    clipboardManager.setText(AnnotatedString(text))
                                                    viewModel.showEvent("Copied to clipboard")
                                                },
                                                onToggleSpeak = { msgId, text ->
                                                    if (isSpeakingThis) {
                                                        voiceController.stopSpeaking()
                                                    } else {
                                                        voiceController.speak(msgId, text)
                                                    }
                                                },
                                                onRetry = { failed -> viewModel.retryMessage(failed) }
                                            )
                                        }

                                        if (streamState != StreamState.Idle) {
                                            item(key = "streaming_reply_card") {
                                                StreamingReplyCard(
                                                    streamState = streamState,
                                                    onStopGeneration = { viewModel.stopGeneration() }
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
        }

        if (isExpandedScreen) {
            Row(modifier = Modifier.fillMaxSize()) {
                NanailaDrawerContent(
                    conversationsState = conversationsState,
                    activeConversationId = activeConversationId,
                    memoryEnabled = memoryEnabled,
                    memoryCount = memoryCount,
                    onNewChat = {
                        voiceController.cancelListening()
                        voiceController.stopSpeaking()
                        viewModel.startNewChat()
                    },
                    onSelectConversation = { id -> viewModel.selectConversation(id) },
                    onDeleteConversation = { id -> viewModel.deleteConversation(id) },
                    onOpenMemoryVault = { showMemoryVault = true },
                    onOpenPrivacySettings = { showPrivacySheet = true }
                )
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(1.dp)
                        .background(HairlineGlow)
                )
                Box(modifier = Modifier.weight(1f)) {
                    mainChatArea()
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                scrimColor = Color.Black.copy(alpha = 0.72f),
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = DeepObsidian,
                        drawerContentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        NanailaDrawerContent(
                            conversationsState = conversationsState,
                            activeConversationId = activeConversationId,
                            memoryEnabled = memoryEnabled,
                            memoryCount = memoryCount,
                            onNewChat = {
                                voiceController.cancelListening()
                                voiceController.stopSpeaking()
                                viewModel.startNewChat()
                                scope.launch { drawerState.close() }
                            },
                            onSelectConversation = { id ->
                                viewModel.selectConversation(id)
                                scope.launch { drawerState.close() }
                            },
                            onDeleteConversation = { id -> viewModel.deleteConversation(id) },
                            onOpenMemoryVault = {
                                scope.launch { drawerState.close() }
                                showMemoryVault = true
                            },
                            onOpenPrivacySettings = {
                                scope.launch { drawerState.close() }
                                showPrivacySheet = true
                            }
                        )
                    }
                }
            ) {
                mainChatArea()
            }
        }
    }

    if (showPrivacySheet) {
        PrivacySettingsSheet(
            userDisplayName = userProfile?.displayName ?: userDisplayName,
            userEmail = userEmail,
            userPhotoUrl = userPhotoUrl,
            profile = userProfile,
            isDeletingAllData = isDeletingAllData,
            onDismiss = { showPrivacySheet = false },
            onLanguageSelected = { lang -> viewModel.setPreferredLanguage(lang) },
            onToggleAutoSpeak = { enabled -> viewModel.setAutoSpeak(enabled) },
            onToggleMemory = { enabled -> viewModel.setMemoryPermission(enabled) },
            onOpenMemoryVault = { showMemoryVault = true },
            onDeleteAllData = {
                voiceController.cancelListening()
                voiceController.stopSpeaking()
                viewModel.deleteAllUserData {
                    showPrivacySheet = false
                }
            },
            onSignOut = {
                showPrivacySheet = false
                voiceController.cancelListening()
                voiceController.stopSpeaking()
                onSignOut()
            }
        )
    }
}
