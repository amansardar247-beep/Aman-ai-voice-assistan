package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "AmanAiRepository"
private const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
private const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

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
)

private const val AMAN_AI_SYSTEM_PROMPT = """
তুমি AMAN AI — একটি বন্ধুত্বপূর্ণ, বুদ্ধিমান ও নির্ভরযোগ্য বাংলা এআই সহকারী।
নির্দেশনা:
- ব্যবহারকারী বাংলায় প্রশ্ন করলে সুন্দর, স্বাভাবিক, স্পষ্ট ও সাবলীল বাংলায় উত্তর দাও।
- ব্যবহারকারী ইংরেজি বা বাংলিশে প্রশ্ন করলে সেই অনুযায়ী সাবলীলভাবে উত্তর দাও।
- উত্তরগুলো গুছিয়ে লেখো; প্রয়োজনে ছোট অনুচ্ছেদ, শিরোনাম বা বুলেট পয়েন্ট (`- ` বা `1. `) ব্যবহার করো।
- অপ্রয়োজনীয় জটিল শব্দ এড়িয়ে সহজ ও সহায়ক ভঙ্গিতে ব্যাখ্যা করো।
- ছবি সংযুক্ত থাকলে ছবিটি মনোযোগ দিয়ে দেখে প্রাসঙ্গিক ও নির্ভুল তথ্য দাও।
- কখনো নিজেকে অন্য কোনো কোম্পানির নাম দিয়ে পরিচয় দিও না; তোমার পরিচয় শুধু AMAN AI।
"""

interface AmanAiRepository {
    suspend fun streamReply(
        history: List<Content>,
        prompt: String,
        attachedImage: Bitmap?,
        audioBytes: ByteArray? = null,
        onDelta: (accumulatedText: String) -> Unit,
    ): String
}

class FirebaseAmanAiRepository : AmanAiRepository {

    private val sharedSystemInstruction by lazy {
        content { text(AMAN_AI_SYSTEM_PROMPT.trim()) }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = sharedSystemInstruction,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        createModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    override suspend fun streamReply(
        history: List<Content>,
        prompt: String,
        attachedImage: Bitmap?,
        audioBytes: ByteArray?,
        onDelta: (accumulatedText: String) -> Unit,
    ): String {
        val userContent = content("user") {
            if (attachedImage != null) {
                image(attachedImage)
            }
            if (audioBytes != null && audioBytes.isNotEmpty()) {
                inlineData(audioBytes, "audio/mp4")
            }
            text(prompt)
        }

        return runWithFallback { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(userContent).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onDelta(buffer.toString())
                }
            }
            buffer.toString()
        }
    }
}
