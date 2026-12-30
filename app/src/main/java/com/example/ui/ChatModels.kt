package com.example.ui

import android.graphics.Bitmap
import java.util.UUID

enum class MessageRole {
    USER,
    MODEL,
}

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val role: MessageRole,
    val text: String,
    val imageBitmap: Bitmap? = null,
    val isVoiceMessage: Boolean = false,
    val voiceDurationText: String? = null,
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
    val retryPrompt: String? = null,
    val retryImage: Bitmap? = null,
    val retryAudioBytes: ByteArray? = null,
    val retryVoiceDurationText: String? = null,
    val timestampMillis: Long = System.currentTimeMillis(),
)

sealed interface AssistantStatus {
    data object Ready : AssistantStatus
    data object Thinking : AssistantStatus
    data object Streaming : AssistantStatus
}

data class AmanAiUiState(
    val messages: List<ChatMessage> = emptyList(),
    val inputText: String = "",
    val attachedImage: Bitmap? = null,
    val attachedImageLabel: String? = null,
    val status: AssistantStatus = AssistantStatus.Ready,
    val inputErrorResId: Int? = null,
    val showAboutSheet: Boolean = false,
    val isLoadingImage: Boolean = false,
    val isListening: Boolean = false,
    val recordingElapsedSeconds: Int = 0,
    val voiceRmsLevel: Float = 0f,
    val speakingMessageId: String? = null,
    val isAutoSpeakEnabled: Boolean = true,
    val voiceNoticeResId: Int? = null,
    val triggerSystemSpeechFallback: Boolean = false,
) {
    val isBusy: Boolean
        get() = status != AssistantStatus.Ready

    val isSpeaking: Boolean
        get() = speakingMessageId != null
}
