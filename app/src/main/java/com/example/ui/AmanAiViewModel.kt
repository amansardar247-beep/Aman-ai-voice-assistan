package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.ai.AmanAiRepository
import com.example.ai.FirebaseAmanAiRepository
import com.example.voice.VoiceController
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import kotlin.math.max

private const val TAG = "AmanAiViewModel"
private const val MAX_IMAGE_DIMENSION_PX = 1280

class AmanAiViewModel(
    application: Application,
) : AndroidViewModel(application) {

    private val repository: AmanAiRepository = FirebaseAmanAiRepository()
    private val conversationHistory = mutableListOf<Content>()
    private var activeGenerationJob: Job? = null

    private val _uiState = MutableStateFlow(AmanAiUiState())
    val uiState: StateFlow<AmanAiUiState> = _uiState.asStateFlow()

    private val voiceController = VoiceController(
        context = application,
        onAudioCaptured = { audioBytes, durationMs ->
            handleCapturedVoiceAudio(audioBytes, durationMs)
        },
        onRecordingStartFailed = {
            _uiState.update {
                it.copy(
                    voiceNoticeResId = R.string.voice_record_failed,
                    triggerSystemSpeechFallback = true,
                )
            }
        },
        onVoiceNotice = { noticeResId ->
            _uiState.update { it.copy(voiceNoticeResId = noticeResId) }
        },
    )

    init {
        viewModelScope.launch {
            voiceController.isListening.collect { listening ->
                _uiState.update { it.copy(isListening = listening) }
            }
        }
        viewModelScope.launch {
            voiceController.elapsedSeconds.collect { seconds ->
                _uiState.update { it.copy(recordingElapsedSeconds = seconds) }
            }
        }
        viewModelScope.launch {
            voiceController.rmsLevel.collect { rms ->
                _uiState.update { it.copy(voiceRmsLevel = rms) }
            }
        }
        viewModelScope.launch {
            voiceController.speakingMessageId.collect { msgId ->
                _uiState.update { it.copy(speakingMessageId = msgId) }
            }
        }
        viewModelScope.launch {
            voiceController.isAutoSpeakEnabled.collect { enabled ->
                _uiState.update { it.copy(isAutoSpeakEnabled = enabled) }
            }
        }
    }

    override fun onCleared() {
        voiceController.release()
        super.onCleared()
    }

    fun onInputChanged(value: String) {
        _uiState.update { current ->
            current.copy(
                inputText = value,
                inputErrorResId = if (value.isNotBlank()) null else current.inputErrorResId
            )
        }
    }

    fun consumeVoiceNotice() {
        _uiState.update { it.copy(voiceNoticeResId = null) }
    }

    fun consumeSystemSpeechFallback() {
        _uiState.update { it.copy(triggerSystemSpeechFallback = false) }
    }

    fun onSystemSpeechResult(spokenText: String?) {
        val trimmed = spokenText?.trim().orEmpty()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(voiceNoticeResId = R.string.voice_no_match) }
            return
        }
        val image = _uiState.value.attachedImage
        _uiState.update {
            it.copy(
                inputText = "",
                attachedImage = null,
                attachedImageLabel = null,
                inputErrorResId = null,
            )
        }
        sendPrompt(prompt = trimmed, attachedImage = image)
    }

    fun onSystemSpeechUnavailable() {
        _uiState.update { it.copy(voiceNoticeResId = R.string.voice_not_available) }
    }

    fun onMicPermissionDenied() {
        _uiState.update { it.copy(voiceNoticeResId = R.string.mic_permission_denied) }
    }

    fun startVoiceListening() {
        if (_uiState.value.isBusy) {
            stopGeneration()
        }
        _uiState.update { it.copy(inputErrorResId = null) }
        voiceController.startListening()
    }

    fun stopListeningAndSend() {
        voiceController.stopListeningAndSend()
    }

    fun cancelVoiceListening() {
        voiceController.cancelListening()
    }

    fun toggleAutoSpeak() {
        val enabled = voiceController.toggleAutoSpeak()
        _uiState.update {
            it.copy(
                voiceNoticeResId = if (enabled) {
                    R.string.speaker_enabled_snackbar
                } else {
                    R.string.speaker_muted_snackbar
                }
            )
        }
    }

    fun toggleSpeakMessage(messageId: String, text: String) {
        voiceController.toggleSpeakMessage(messageId, text)
    }

    private fun handleCapturedVoiceAudio(audioBytes: ByteArray, durationMs: Long) {
        val appContext = getApplication<Application>()
        val durationSeconds = ((durationMs + 500L) / 1000L).coerceAtLeast(1L)
        val mins = durationSeconds / 60L
        val secs = durationSeconds % 60L
        val durationText = String.format(Locale.US, "%d:%02d", mins, secs)

        val attachedImage = _uiState.value.attachedImage
        val prompt = if (attachedImage != null) {
            appContext.getString(R.string.voice_audio_prompt_with_image)
        } else {
            appContext.getString(R.string.voice_audio_prompt)
        }
        val displayLabel = appContext.getString(R.string.voice_message_label)

        _uiState.update {
            it.copy(
                inputText = "",
                attachedImage = null,
                attachedImageLabel = null,
                inputErrorResId = null,
            )
        }

        executeStream(
            prompt = prompt,
            attachedImage = attachedImage,
            audioBytes = audioBytes,
            displayUserText = displayLabel,
            voiceDurationText = durationText,
            appendUserBubble = true,
        )
    }

    fun setAboutSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showAboutSheet = visible) }
    }

    fun attachImage(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingImage = true, inputErrorResId = null) }
            val decoded = runCatching {
                withContext(Dispatchers.IO) { decodeScaledBitmap(uri) }
            }.getOrElse { error ->
                Log.e(TAG, "Failed to decode attached image", error)
                null
            }

            if (decoded != null) {
                _uiState.update {
                    it.copy(
                        attachedImage = decoded,
                        attachedImageLabel = getApplication<Application>().getString(R.string.attached_image_label),
                        isLoadingImage = false,
                        inputErrorResId = null,
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        isLoadingImage = false,
                        inputErrorResId = R.string.error_image_load,
                    )
                }
            }
        }
    }

    fun removeAttachedImage() {
        _uiState.update { it.copy(attachedImage = null, attachedImageLabel = null) }
    }

    fun sendCurrentInput() {
        val state = _uiState.value
        if (state.isListening) {
            stopListeningAndSend()
            return
        }
        if (state.isBusy) return

        voiceController.stopSpeaking()

        val trimmed = state.inputText.trim()
        val image = state.attachedImage

        if (trimmed.isEmpty() && image == null) {
            _uiState.update { it.copy(inputErrorResId = R.string.empty_question_error) }
            return
        }

        val promptToSend = if (trimmed.isEmpty() && image != null) {
            getApplication<Application>().getString(R.string.default_image_prompt)
        } else {
            trimmed
        }

        _uiState.update {
            it.copy(
                inputText = "",
                attachedImage = null,
                attachedImageLabel = null,
                inputErrorResId = null,
            )
        }
        sendPrompt(prompt = promptToSend, attachedImage = image)
    }

    fun sendSuggestion(prompt: String) {
        if (_uiState.value.isBusy) return
        voiceController.cancelListening()
        voiceController.stopSpeaking()
        _uiState.update {
            it.copy(
                inputText = "",
                inputErrorResId = null,
            )
        }
        sendPrompt(prompt = prompt.trim(), attachedImage = null)
    }

    fun retryMessage(messageId: String) {
        if (_uiState.value.isBusy) return
        val failedMessage = _uiState.value.messages.firstOrNull { it.id == messageId && it.isError }
            ?: return
        val prompt = failedMessage.retryPrompt ?: return

        voiceController.stopSpeaking()
        _uiState.update { state ->
            state.copy(messages = state.messages.filterNot { it.id == messageId })
        }
        executeStream(
            prompt = prompt,
            attachedImage = failedMessage.retryImage,
            audioBytes = failedMessage.retryAudioBytes,
            displayUserText = prompt,
            voiceDurationText = failedMessage.retryVoiceDurationText,
            appendUserBubble = false,
        )
    }

    fun stopGeneration() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        voiceController.stopSpeaking()
        _uiState.update { state ->
            val updatedMessages = state.messages.mapNotNull { message ->
                if (message.isStreaming) {
                    if (message.text.isBlank()) null else message.copy(isStreaming = false)
                } else {
                    message
                }
            }
            state.copy(
                messages = updatedMessages,
                status = AssistantStatus.Ready,
            )
        }
    }

    fun startNewChat() {
        activeGenerationJob?.cancel()
        activeGenerationJob = null
        voiceController.cancelListening()
        voiceController.stopSpeaking()
        conversationHistory.clear()
        val keepAutoSpeak = _uiState.value.isAutoSpeakEnabled
        _uiState.update {
            AmanAiUiState(
                showAboutSheet = false,
                isAutoSpeakEnabled = keepAutoSpeak,
            )
        }
    }

    private fun sendPrompt(prompt: String, attachedImage: Bitmap?) {
        executeStream(
            prompt = prompt,
            attachedImage = attachedImage,
            audioBytes = null,
            displayUserText = prompt,
            voiceDurationText = null,
            appendUserBubble = true,
        )
    }

    private fun executeStream(
        prompt: String,
        attachedImage: Bitmap?,
        audioBytes: ByteArray?,
        displayUserText: String,
        voiceDurationText: String?,
        appendUserBubble: Boolean,
    ) {
        val assistantMsgId = UUID.randomUUID().toString()
        val userMsg = ChatMessage(
            role = MessageRole.USER,
            text = displayUserText,
            imageBitmap = attachedImage,
            isVoiceMessage = audioBytes != null,
            voiceDurationText = voiceDurationText,
        )
        val placeholderMsg = ChatMessage(
            id = assistantMsgId,
            role = MessageRole.MODEL,
            text = "",
            isStreaming = true,
        )

        _uiState.update { state ->
            val nextMessages = buildList {
                addAll(state.messages)
                if (appendUserBubble) add(userMsg)
                add(placeholderMsg)
            }
            state.copy(
                messages = nextMessages,
                status = AssistantStatus.Thinking,
                inputErrorResId = null,
            )
        }

        val historySnapshot = conversationHistory.toList()
        val appContext = getApplication<Application>()

        activeGenerationJob = viewModelScope.launch {
            try {
                val replyText = repository.streamReply(
                    history = historySnapshot,
                    prompt = prompt,
                    attachedImage = attachedImage,
                    audioBytes = audioBytes,
                ) { accumulated ->
                    _uiState.update { state ->
                        state.copy(
                            status = AssistantStatus.Streaming,
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantMsgId) {
                                    msg.copy(text = accumulated, isStreaming = true)
                                } else {
                                    msg
                                }
                            }
                        )
                    }
                }

                if (replyText.isNotBlank()) {
                    conversationHistory.add(
                        content("user") {
                            if (attachedImage != null) {
                                image(attachedImage)
                            }
                            text(
                                if (audioBytes != null) {
                                    "ব্যবহারকারী একটি ভয়েস প্রশ্ন করেছিলেন (${voiceDurationText.orEmpty()})।"
                                } else {
                                    prompt
                                }
                            )
                        }
                    )
                    conversationHistory.add(content("model") { text(replyText) })

                    _uiState.update { state ->
                        state.copy(
                            status = AssistantStatus.Ready,
                            messages = state.messages.map { msg ->
                                if (msg.id == assistantMsgId) {
                                    msg.copy(text = replyText, isStreaming = false, isError = false)
                                } else {
                                    msg
                                }
                            }
                        )
                    }

                    if (_uiState.value.isAutoSpeakEnabled) {
                        voiceController.speak(assistantMsgId, replyText)
                    }
                } else {
                    val emptyMsg = appContext.getString(R.string.error_empty_response)
                    markMessageError(
                        messageId = assistantMsgId,
                        errorText = emptyMsg,
                        retryPrompt = prompt,
                        retryImage = attachedImage,
                        retryAudioBytes = audioBytes,
                        retryVoiceDurationText = voiceDurationText,
                    )
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI generation timed out after fallback attempt", e)
                val timeoutMsg = appContext.getString(R.string.error_timeout)
                markMessageError(
                    messageId = assistantMsgId,
                    errorText = timeoutMsg,
                    retryPrompt = prompt,
                    retryImage = attachedImage,
                    retryAudioBytes = audioBytes,
                    retryVoiceDurationText = voiceDurationText,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI generation failed", e)
                val detail = e.localizedMessage?.takeIf { it.isNotBlank() }
                val base = appContext.getString(R.string.error_generic)
                val errorText = if (detail != null) "$base\n($detail)" else base
                markMessageError(
                    messageId = assistantMsgId,
                    errorText = errorText,
                    retryPrompt = prompt,
                    retryImage = attachedImage,
                    retryAudioBytes = audioBytes,
                    retryVoiceDurationText = voiceDurationText,
                )
            } finally {
                activeGenerationJob = null
            }
        }
    }

    private fun markMessageError(
        messageId: String,
        errorText: String,
        retryPrompt: String,
        retryImage: Bitmap?,
        retryAudioBytes: ByteArray?,
        retryVoiceDurationText: String?,
    ) {
        _uiState.update { state ->
            state.copy(
                status = AssistantStatus.Ready,
                messages = state.messages.map { msg ->
                    if (msg.id == messageId) {
                        msg.copy(
                            text = errorText,
                            isStreaming = false,
                            isError = true,
                            retryPrompt = retryPrompt,
                            retryImage = retryImage,
                            retryAudioBytes = retryAudioBytes,
                            retryVoiceDurationText = retryVoiceDurationText,
                        )
                    } else {
                        msg
                    }
                }
            )
        }
    }

    private fun decodeScaledBitmap(uri: Uri): Bitmap? {
        val resolver = getApplication<Application>().contentResolver
        val rawBitmap = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(resolver, uri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val maxSide = max(info.size.width, info.size.height)
                if (maxSide > MAX_IMAGE_DIMENSION_PX) {
                    val scale = MAX_IMAGE_DIMENSION_PX.toFloat() / maxSide.toFloat()
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1),
                    )
                }
            }
        } else {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            var sampleSize = 1
            val maxSide = max(boundsOpts.outWidth, boundsOpts.outHeight)
            while (maxSide / sampleSize > MAX_IMAGE_DIMENSION_PX) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        } ?: return null

        val maxSide = max(rawBitmap.width, rawBitmap.height)
        return if (maxSide > MAX_IMAGE_DIMENSION_PX) {
            val ratio = MAX_IMAGE_DIMENSION_PX.toFloat() / maxSide.toFloat()
            Bitmap.createScaledBitmap(
                rawBitmap,
                (rawBitmap.width * ratio).toInt().coerceAtLeast(1),
                (rawBitmap.height * ratio).toInt().coerceAtLeast(1),
                true,
            )
        } else {
            rawBitmap
        }
    }
}
