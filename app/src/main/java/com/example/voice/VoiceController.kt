package com.example.voice

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.Locale

private const val TAG = "VoiceController"
private const val AMPLITUDE_POLL_MS = 90L
private const val MAX_RECORDING_SECONDS = 90
private const val MIN_VALID_RECORDING_MS = 450L
private const val TTS_RELEASE_DELAY_MS = 160L
private const val TEMP_AUDIO_FILENAME = "aman_voice_input.m4a"

class VoiceController(
    context: Context,
    private val onAudioCaptured: (audioBytes: ByteArray, durationMs: Long) -> Unit,
    private val onRecordingStartFailed: () -> Unit,
    private val onVoiceNotice: (Int) -> Unit,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var mediaRecorder: MediaRecorder? = null
    private var currentAudioFile: File? = null
    private var recordingStartTimeMs: Long = 0L
    private var pendingStartRunnable: Runnable? = null

    private var textToSpeech: TextToSpeech? = null
    private var isTtsReady = false

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _elapsedSeconds = MutableStateFlow(0)
    val elapsedSeconds: StateFlow<Int> = _elapsedSeconds.asStateFlow()

    private val _speakingMessageId = MutableStateFlow<String?>(null)
    val speakingMessageId: StateFlow<String?> = _speakingMessageId.asStateFlow()

    private val _isAutoSpeakEnabled = MutableStateFlow(true)
    val isAutoSpeakEnabled: StateFlow<Boolean> = _isAutoSpeakEnabled.asStateFlow()

    private val meterRunnable = object : Runnable {
        override fun run() {
            val recorder = mediaRecorder ?: return
            if (!_isListening.value) return

            try {
                val amp = recorder.maxAmplitude.toFloat()
                // Normalize typical speech amplitudes (0..18000) smoothly to 0..1
                val normalized = (amp / 14000f).coerceIn(0f, 1f)
                _rmsLevel.value = normalized
            } catch (e: Exception) {
                Log.w(TAG, "Unable to read mic amplitude", e)
            }

            val elapsedSec = ((System.currentTimeMillis() - recordingStartTimeMs) / 1000L).toInt()
            _elapsedSeconds.value = elapsedSec.coerceAtLeast(0)

            if (elapsedSec >= MAX_RECORDING_SECONDS) {
                stopListeningAndSend()
                return
            }

            mainHandler.postDelayed(this, AMPLITUDE_POLL_MS)
        }
    }

    init {
        initTextToSpeech()
    }

    private fun initTextToSpeech() {
        try {
            textToSpeech = TextToSpeech(appContext) { status ->
                mainHandler.post {
                    if (status == TextToSpeech.SUCCESS) {
                        val tts = textToSpeech ?: return@post
                        val preferredLocales = listOf(
                            Locale.forLanguageTag("bn-BD"),
                            Locale.forLanguageTag("bn-IN"),
                            Locale.getDefault(),
                        )
                        for (locale in preferredLocales) {
                            val result = tts.setLanguage(locale)
                            if (result != TextToSpeech.LANG_MISSING_DATA &&
                                result != TextToSpeech.LANG_NOT_SUPPORTED
                            ) {
                                Log.d(TAG, "TTS configured with locale: ${locale.toLanguageTag()}")
                                break
                            }
                        }
                        tts.setSpeechRate(0.98f)
                        tts.setPitch(1.0f)
                        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                            override fun onStart(utteranceId: String?) {
                                mainHandler.post { _speakingMessageId.value = utteranceId }
                            }

                            override fun onDone(utteranceId: String?) {
                                mainHandler.post {
                                    if (_speakingMessageId.value == utteranceId) {
                                        _speakingMessageId.value = null
                                    }
                                }
                            }

                            @Deprecated("Deprecated in Java")
                            override fun onError(utteranceId: String?) {
                                mainHandler.post {
                                    if (_speakingMessageId.value == utteranceId) {
                                        _speakingMessageId.value = null
                                    }
                                }
                            }

                            override fun onError(utteranceId: String?, errorCode: Int) {
                                Log.e(TAG, "TTS error code=$errorCode id=$utteranceId")
                                mainHandler.post {
                                    if (_speakingMessageId.value == utteranceId) {
                                        _speakingMessageId.value = null
                                    }
                                }
                            }
                        })
                        isTtsReady = true
                    } else {
                        Log.e(TAG, "TTS initialization failed status=$status")
                        isTtsReady = false
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize TextToSpeech", e)
            isTtsReady = false
        }
    }

    fun toggleAutoSpeak(): Boolean {
        val next = !_isAutoSpeakEnabled.value
        _isAutoSpeakEnabled.value = next
        if (!next) {
            stopSpeaking()
        }
        return next
    }

    fun startListening() {
        mainHandler.post {
            if (_isListening.value) return@post

            val wasSpeaking = _speakingMessageId.value != null
            stopSpeaking()
            cancelPendingStart()

            // Give audio hardware a short moment to release TTS output before opening MIC.
            val delayMs = if (wasSpeaking) TTS_RELEASE_DELAY_MS else 0L
            val runnable = Runnable {
                pendingStartRunnable = null
                beginMediaRecording()
            }
            pendingStartRunnable = runnable
            if (delayMs > 0L) {
                mainHandler.postDelayed(runnable, delayMs)
            } else {
                runnable.run()
            }
        }
    }

    private fun beginMediaRecording() {
        try {
            releaseRecorderOnly()
            deleteTempFile()

            val outputFile = File(appContext.cacheDir, TEMP_AUDIO_FILENAME)
            val recorder = createMediaRecorder().apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(64_000)
                setAudioSamplingRate(16_000)
                setOutputFile(outputFile.absolutePath)
                prepare()
                start()
            }

            mediaRecorder = recorder
            currentAudioFile = outputFile
            recordingStartTimeMs = System.currentTimeMillis()
            _elapsedSeconds.value = 0
            _rmsLevel.value = 0f
            _isListening.value = true

            mainHandler.removeCallbacks(meterRunnable)
            mainHandler.postDelayed(meterRunnable, AMPLITUDE_POLL_MS)
            Log.d(TAG, "MediaRecorder started successfully.")
        } catch (e: Exception) {
            Log.e(TAG, "MediaRecorder failed to start; triggering fallback", e)
            cleanupRecorderAndFile()
            _isListening.value = false
            _rmsLevel.value = 0f
            _elapsedSeconds.value = 0
            onRecordingStartFailed()
        }
    }

    fun stopListeningAndSend() {
        mainHandler.post {
            cancelPendingStart()
            val recorder = mediaRecorder
            val file = currentAudioFile
            if (recorder == null || file == null) {
                _isListening.value = false
                _rmsLevel.value = 0f
                _elapsedSeconds.value = 0
                return@post
            }

            mainHandler.removeCallbacks(meterRunnable)
            val durationMs = (System.currentTimeMillis() - recordingStartTimeMs).coerceAtLeast(0L)
            _isListening.value = false
            _rmsLevel.value = 0f
            _elapsedSeconds.value = 0

            var stoppedCleanly = false
            try {
                recorder.stop()
                stoppedCleanly = true
            } catch (e: RuntimeException) {
                Log.w(TAG, "MediaRecorder stop() failed (likely too short)", e)
            } finally {
                releaseRecorderOnly()
            }

            if (!stoppedCleanly || durationMs < MIN_VALID_RECORDING_MS || !file.exists() || file.length() == 0L) {
                deleteTempFile()
                onVoiceNotice(R.string.voice_too_short)
                return@post
            }

            val bytes = try {
                file.readBytes()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to read recorded audio bytes", e)
                ByteArray(0)
            } finally {
                deleteTempFile()
            }

            if (bytes.isEmpty()) {
                onVoiceNotice(R.string.voice_too_short)
                return@post
            }

            Log.d(TAG, "Captured ${bytes.size} bytes (${durationMs}ms) of voice audio.")
            onAudioCaptured(bytes, durationMs)
        }
    }

    fun cancelListening() {
        mainHandler.post {
            cancelPendingStart()
            mainHandler.removeCallbacks(meterRunnable)
            cleanupRecorderAndFile()
            _isListening.value = false
            _rmsLevel.value = 0f
            _elapsedSeconds.value = 0
        }
    }

    fun speak(messageId: String, rawText: String) {
        mainHandler.post {
            if (!isTtsReady) {
                onVoiceNotice(R.string.tts_not_available)
                return@post
            }
            val cleaned = cleanTextForSpeech(rawText)
            if (cleaned.isBlank()) return@post

            // Ensure mic is not recording while speaking out loud.
            if (_isListening.value) {
                cancelListening()
            }

            _speakingMessageId.value = messageId
            val result = textToSpeech?.speak(
                cleaned,
                TextToSpeech.QUEUE_FLUSH,
                null,
                messageId,
            )
            if (result == TextToSpeech.ERROR) {
                Log.e(TAG, "TTS speak() returned ERROR")
                _speakingMessageId.value = null
                onVoiceNotice(R.string.tts_not_available)
            }
        }
    }

    fun toggleSpeakMessage(messageId: String, rawText: String) {
        if (_speakingMessageId.value == messageId) {
            stopSpeaking()
        } else {
            speak(messageId, rawText)
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            try {
                textToSpeech?.stop()
            } catch (e: Exception) {
                Log.w(TAG, "Error stopping TTS", e)
            }
            _speakingMessageId.value = null
        }
    }

    private fun createMediaRecorder(): MediaRecorder {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(appContext)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
    }

    private fun cancelPendingStart() {
        pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStartRunnable = null
    }

    private fun releaseRecorderOnly() {
        try {
            mediaRecorder?.reset()
            mediaRecorder?.release()
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing MediaRecorder", e)
        }
        mediaRecorder = null
    }

    private fun deleteTempFile() {
        try {
            currentAudioFile?.delete()
        } catch (e: Exception) {
            Log.w(TAG, "Error deleting temp voice file", e)
        }
        currentAudioFile = null
    }

    private fun cleanupRecorderAndFile() {
        releaseRecorderOnly()
        deleteTempFile()
    }

    fun release() {
        mainHandler.post {
            cancelPendingStart()
            mainHandler.removeCallbacks(meterRunnable)
            cleanupRecorderAndFile()
            try {
                textToSpeech?.stop()
                textToSpeech?.shutdown()
            } catch (e: Exception) {
                Log.w(TAG, "Error releasing TTS", e)
            }
            textToSpeech = null
            isTtsReady = false
            _isListening.value = false
            _rmsLevel.value = 0f
            _elapsedSeconds.value = 0
            _speakingMessageId.value = null
        }
    }

    private fun cleanTextForSpeech(input: String): String {
        return input
            .replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("`([^`]*)`"), "$1")
            .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
            .replace(Regex("\\*([^*]+)\\*"), "$1")
            .replace(Regex("^#{1,6}\\s+", RegexOption.MULTILINE), "")
            .replace(Regex("^[-*•]\\s+", RegexOption.MULTILINE), "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
