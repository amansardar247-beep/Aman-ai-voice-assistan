package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MapsUgc
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.AboutAmanSheet
import com.example.ui.components.AmanAvatarImage
import com.example.ui.components.AssistantMessageCard
import com.example.ui.components.UserMessageBubble
import com.example.ui.components.WelcomeHeroSection
import com.example.ui.theme.AmanCardBorder
import com.example.ui.theme.AmanEmerald
import com.example.ui.theme.AmanError
import com.example.ui.theme.AmanMidnight
import com.example.ui.theme.AmanMidnightDeep
import com.example.ui.theme.AmanMint
import com.example.ui.theme.AmanMintBorder
import com.example.ui.theme.AmanMintContainer
import com.example.ui.theme.AmanOnMint
import com.example.ui.theme.AmanSurface
import com.example.ui.theme.AmanSurfaceElevated
import kotlinx.coroutines.launch

@Composable
fun AmanAiScreen(
    viewModel: AmanAiViewModel,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val copiedText = stringResource(R.string.copied_snackbar)
    val shareChooserTitle = stringResource(R.string.share_chooser_title)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            viewModel.attachImage(uri)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { isGranted ->
        if (isGranted) {
            viewModel.startVoiceListening()
        } else {
            viewModel.onMicPermissionDenied()
        }
    }

    val systemSpeechFallbackLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            viewModel.onSystemSpeechResult(spoken)
        }
    }

    LaunchedEffect(uiState.triggerSystemSpeechFallback) {
        if (!uiState.triggerSystemSpeechFallback) return@LaunchedEffect
        viewModel.consumeSystemSpeechFallback()
        try {
            val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD")
                putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.listening_label))
            }
            systemSpeechFallbackLauncher.launch(speechIntent)
        } catch (_: Exception) {
            viewModel.onSystemSpeechUnavailable()
        }
    }

    // Surface voice feedback/permission/speaker notices cleanly in the snackbar.
    LaunchedEffect(uiState.voiceNoticeResId) {
        val noticeRes = uiState.voiceNoticeResId ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarHostState.showSnackbar(context.getString(noticeRes))
        viewModel.consumeVoiceNotice()
    }

    val lastMessageTextLength = uiState.messages.lastOrNull()?.text?.length ?: 0
    val isAtBottom by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            if (totalItems == 0) true
            else {
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= totalItems - 1
            }
        }
    }

    LaunchedEffect(uiState.messages.size) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.lastIndex)
        }
    }

    LaunchedEffect(lastMessageTextLength) {
        if (uiState.messages.isNotEmpty() && isAtBottom) {
            listState.scrollToItem(uiState.messages.lastIndex)
        }
    }

    fun copyToClipboard(text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("AMAN AI", text))
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(copiedText)
        }
    }

    fun shareAnswer(text: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(shareIntent, shareChooserTitle))
    }

    fun handleMicTap() {
        focusManager.clearFocus()
        if (uiState.isListening) {
            viewModel.stopListeningAndSend()
            return
        }
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPermission) {
            viewModel.startVoiceListening()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(AmanMidnight, AmanMidnightDeep),
                )
            ),
    ) {
        // Subtle atmospheric mint aura in top-center
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(340.dp)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            AmanMint.copy(alpha = 0.12f),
                            AmanEmerald.copy(alpha = 0.04f),
                            Color.Transparent,
                        ),
                        radius = 720f,
                    )
                )
        )

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState) { data ->
                    Snackbar(
                        snackbarData = data,
                        containerColor = AmanMintContainer,
                        contentColor = AmanMint,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
            },
            topBar = {
                AmanTopBar(
                    isBusy = uiState.isBusy,
                    isListening = uiState.isListening,
                    isSpeaking = uiState.isSpeaking,
                    isAutoSpeakEnabled = uiState.isAutoSpeakEnabled,
                    hasMessages = uiState.messages.isNotEmpty(),
                    onToggleAutoSpeak = viewModel::toggleAutoSpeak,
                    onNewChat = {
                        focusManager.clearFocus()
                        viewModel.startNewChat()
                    },
                    onShowAbout = {
                        focusManager.clearFocus()
                        viewModel.setAboutSheetVisible(true)
                    },
                )
            },
            bottomBar = {
                AmanComposerBar(
                    uiState = uiState,
                    onInputChanged = viewModel::onInputChanged,
                    onAttachClick = {
                        focusManager.clearFocus()
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onRemoveImage = viewModel::removeAttachedImage,
                    onMicClick = ::handleMicTap,
                    onCancelListening = viewModel::cancelVoiceListening,
                    onSendClick = {
                        viewModel.sendCurrentInput()
                        if (uiState.inputText.isNotBlank() || uiState.attachedImage != null) {
                            focusManager.clearFocus()
                        }
                    },
                    onStopClick = viewModel::stopGeneration,
                )
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter,
            ) {
                if (uiState.messages.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        WelcomeHeroSection(
                            onSuggestionClick = { prompt ->
                                focusManager.clearFocus()
                                viewModel.sendSuggestion(prompt)
                            },
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 720.dp),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = 24.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(
                            items = uiState.messages,
                            key = { it.id },
                        ) { message ->
                            when (message.role) {
                                MessageRole.USER -> UserMessageBubble(
                                    message = message,
                                    modifier = Modifier.testTag("user_message_bubble"),
                                )

                                MessageRole.MODEL -> AssistantMessageCard(
                                    message = message,
                                    isSpeaking = uiState.speakingMessageId == message.id,
                                    onToggleSpeak = viewModel::toggleSpeakMessage,
                                    onCopy = ::copyToClipboard,
                                    onShare = ::shareAnswer,
                                    onRetry = viewModel::retryMessage,
                                    modifier = Modifier.testTag("assistant_message_card"),
                                )
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isAtBottom,
                        enter = fadeIn() + scaleIn(),
                        exit = fadeOut() + scaleOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 12.dp),
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                coroutineScope.launch {
                                    listState.animateScrollToItem(uiState.messages.lastIndex)
                                }
                            },
                            containerColor = AmanSurfaceElevated,
                            contentColor = AmanMint,
                            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
                            shape = CircleShape,
                            modifier = Modifier
                                .border(1.dp, AmanMintBorder, CircleShape)
                                .testTag("scroll_to_bottom_fab"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.scroll_to_bottom),
                            )
                        }
                    }
                }
            }
        }

        if (uiState.showAboutSheet) {
            AboutAmanSheet(
                onDismiss = { viewModel.setAboutSheetVisible(false) },
            )
        }
    }
}

@Composable
private fun AmanTopBar(
    isBusy: Boolean,
    isListening: Boolean,
    isSpeaking: Boolean,
    isAutoSpeakEnabled: Boolean,
    hasMessages: Boolean,
    onToggleAutoSpeak: () -> Unit,
    onNewChat: () -> Unit,
    onShowAbout: () -> Unit,
) {
    val statusResId = when {
        isListening -> R.string.status_listening
        isSpeaking -> R.string.status_speaking
        isBusy -> R.string.status_thinking
        else -> R.string.status_online
    }

    Surface(
        color = AmanMidnight.copy(alpha = 0.9f),
        border = BorderStroke(0.dp, Color.Transparent),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.statusBarsPadding()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .border(1.2.dp, AmanMint, CircleShape)
                                .padding(2.dp),
                        ) {
                            AmanAvatarImage(
                                contentDescription = stringResource(R.string.cd_brand_icon),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.brand_wordmark),
                                style = MaterialTheme.typography.titleLarge,
                                color = AmanMint,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(if (isListening || isSpeaking) AmanMint else AmanEmerald)
                                )
                                Text(
                                    text = stringResource(statusResId),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isListening || isSpeaking) {
                                        AmanMint
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onToggleAutoSpeak,
                            modifier = Modifier.testTag("auto_speak_toggle_button"),
                        ) {
                            Icon(
                                imageVector = if (isAutoSpeakEnabled) {
                                    Icons.AutoMirrored.Rounded.VolumeUp
                                } else {
                                    Icons.AutoMirrored.Rounded.VolumeOff
                                },
                                contentDescription = stringResource(
                                    if (isAutoSpeakEnabled) {
                                        R.string.speaker_auto_on
                                    } else {
                                        R.string.speaker_auto_off
                                    }
                                ),
                                tint = if (isAutoSpeakEnabled) {
                                    AmanMint
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }

                        if (hasMessages) {
                            IconButton(
                                onClick = onNewChat,
                                modifier = Modifier.testTag("new_chat_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MapsUgc,
                                    contentDescription = stringResource(R.string.new_chat),
                                    tint = AmanMint,
                                )
                            }
                        }
                        IconButton(
                            onClick = onShowAbout,
                            modifier = Modifier.testTag("about_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = stringResource(R.string.about_app),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(AmanCardBorder)
            )
        }
    }
}

@Composable
private fun LiveListeningBanner(
    elapsedSeconds: Int,
    rmsLevel: Float,
    onCancelListening: () -> Unit,
    onSendVoiceNow: () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "mic_wave")
    val pulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "wave_pulse",
    )

    val mins = elapsedSeconds / 60
    val secs = elapsedSeconds % 60
    val timerLabel = String.format(java.util.Locale.US, "%d:%02d", mins, secs)

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = AmanMintContainer,
        border = BorderStroke(1.dp, AmanMint.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("listening_banner"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.height(24.dp),
            ) {
                val multipliers = listOf(0.55f, 1.0f, 0.78f, 0.95f)
                multipliers.forEachIndexed { idx, factor ->
                    val dynamicLevel = maxOf(0.28f, rmsLevel.coerceIn(0f, 1f))
                    val targetHeight = (7f + 17f * dynamicLevel * factor * pulse + (idx % 2) * 2f).dp
                    val animatedHeight by animateDpAsState(
                        targetValue = targetHeight,
                        animationSpec = tween(durationMillis = 95),
                        label = "bar_$idx",
                    )
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(animatedHeight)
                            .clip(RoundedCornerShape(2.dp))
                            .background(AmanMint)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = timerLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = AmanMint,
                )
                Text(
                    text = stringResource(R.string.voice_recording_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = onCancelListening,
                modifier = Modifier.testTag("cancel_listening_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.voice_cancel),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            Surface(
                onClick = onSendVoiceNow,
                shape = CircleShape,
                color = AmanEmerald,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("send_voice_now_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = stringResource(R.string.voice_send_now),
                        tint = AmanOnMint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AmanComposerBar(
    uiState: AmanAiUiState,
    onInputChanged: (String) -> Unit,
    onAttachClick: () -> Unit,
    onRemoveImage: () -> Unit,
    onMicClick: () -> Unit,
    onCancelListening: () -> Unit,
    onSendClick: () -> Unit,
    onStopClick: () -> Unit,
) {
    Surface(
        color = AmanMidnightDeep.copy(alpha = 0.96f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(AmanCardBorder)
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Live microphone listening feedback banner
                AnimatedVisibility(
                    visible = uiState.isListening,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                ) {
                    LiveListeningBanner(
                        elapsedSeconds = uiState.recordingElapsedSeconds,
                        rmsLevel = uiState.voiceRmsLevel,
                        onCancelListening = onCancelListening,
                        onSendVoiceNow = onMicClick,
                    )
                }

                // Inline Bengali empty-question / error message
                AnimatedVisibility(
                    visible = uiState.inputErrorResId != null && !uiState.isListening,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                ) {
                    val errorRes = uiState.inputErrorResId
                    if (errorRes != null) {
                        Text(
                            text = stringResource(errorRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = AmanError,
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .testTag("input_error_text"),
                        )
                    }
                }

                // Attached image preview strip
                AnimatedVisibility(visible = uiState.attachedImage != null || uiState.isLoadingImage) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(AmanSurface)
                            .border(1.dp, AmanMintBorder, RoundedCornerShape(14.dp))
                            .padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
                    ) {
                        if (uiState.isLoadingImage) {
                            CircularProgressIndicator(
                                color = AmanMint,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(28.dp),
                            )
                        } else if (uiState.attachedImage != null) {
                            Image(
                                bitmap = uiState.attachedImage.asImageBitmap(),
                                contentDescription = stringResource(R.string.attached_image_label),
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                            )
                        }
                        Text(
                            text = uiState.attachedImageLabel
                                ?: stringResource(R.string.attached_image_label),
                            style = MaterialTheme.typography.bodySmall,
                            color = AmanMint,
                        )
                        IconButton(
                            onClick = onRemoveImage,
                            modifier = Modifier.testTag("remove_image_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.remove_image),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                // Rounded input bar with photo attach, microphone, and send/stop buttons
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = AmanSurfaceElevated,
                    border = BorderStroke(
                        width = 1.dp,
                        color = when {
                            uiState.isListening -> AmanMint
                            uiState.inputErrorResId != null -> AmanError.copy(alpha = 0.65f)
                            else -> AmanCardBorder
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        IconButton(
                            onClick = onAttachClick,
                            enabled = !uiState.isBusy && !uiState.isListening,
                            modifier = Modifier.testTag("attach_image_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AddPhotoAlternate,
                                contentDescription = stringResource(R.string.attach_image),
                                tint = if (!uiState.isBusy && !uiState.isListening) {
                                    AmanMint
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                },
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 12.dp, horizontal = 4.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (uiState.inputText.isEmpty()) {
                                Text(
                                    text = stringResource(
                                        if (uiState.isListening) R.string.listening_label
                                        else R.string.input_placeholder
                                    ),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (uiState.isListening) {
                                        AmanMint
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = uiState.inputText,
                                onValueChange = onInputChanged,
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(AmanMint),
                                maxLines = 4,
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Send,
                                ),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (!uiState.isBusy) onSendClick()
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("question_input"),
                            )
                        }

                        // Dedicated direct Microphone button (48dp touch target)
                        IconButton(
                            onClick = onMicClick,
                            modifier = Modifier.testTag("mic_button"),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (uiState.isListening) AmanError else AmanMintContainer
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = if (uiState.isListening) AmanError else AmanMintBorder,
                                        shape = CircleShape,
                                    ),
                            ) {
                                Icon(
                                    imageVector = if (uiState.isListening) {
                                        Icons.Rounded.Stop
                                    } else {
                                        Icons.Rounded.Mic
                                    },
                                    contentDescription = stringResource(
                                        if (uiState.isListening) R.string.mic_stop else R.string.mic_start
                                    ),
                                    tint = if (uiState.isListening) Color.White else AmanMint,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(4.dp))

                        if (uiState.isBusy) {
                            Surface(
                                onClick = onStopClick,
                                shape = CircleShape,
                                color = AmanMintContainer,
                                border = BorderStroke(1.dp, AmanMintBorder),
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("stop_button"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stop,
                                        contentDescription = stringResource(R.string.stop_button),
                                        tint = AmanMint,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        } else {
                            Surface(
                                onClick = onSendClick,
                                shape = CircleShape,
                                color = AmanEmerald,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("ask_button"),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Send,
                                        contentDescription = stringResource(R.string.ask_button),
                                        tint = AmanOnMint,
                                        modifier = Modifier.size(21.dp),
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
