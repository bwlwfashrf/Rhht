package com.example.data.translation

import android.graphics.Bitmap
import android.util.Log
import com.example.core.SourceLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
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
import org.json.JSONObject

private const val TAG = "GeminiMangaTranslator"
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
    "deadline exceeded"
)

class GeminiTranslationService {

    private val bubblesSchema = Schema.obj(
        properties = mapOf(
            "bubbles" to Schema.array(
                description = "All speech bubbles, narration boxes, and sound effects found on the page.",
                items = Schema.obj(
                    properties = mapOf(
                        "originalText" to Schema.string(description = "Original English or Japanese text inside the bubble"),
                        "arabicText" to Schema.string(description = "Natural, concise Modern Standard Arabic translation suitable for manga speech bubbles"),
                        "yMin" to Schema.integer(description = "Top edge coordinate normalized 0..1000"),
                        "xMin" to Schema.integer(description = "Left edge coordinate normalized 0..1000"),
                        "yMax" to Schema.integer(description = "Bottom edge coordinate normalized 0..1000"),
                        "xMax" to Schema.integer(description = "Right edge coordinate normalized 0..1000"),
                        "backgroundHex" to Schema.string(description = "Bubble interior hex color like #FFFFFF or #141414"),
                        "textHex" to Schema.string(description = "Contrasting Arabic text hex color like #111111 or #FFFFFF"),
                        "isSfx" to Schema.boolean(description = "True if sound effect or floating text outside a bubble")
                    )
                )
            )
        )
    )

    private fun buildGenerationConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = bubblesSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = buildGenerationConfig(level)
        )

    private val primaryModel by lazy {
        // gemini-4-hydrogen defaults to HIGH and rejects MINIMAL with HTTP 400; LOW keeps latency low.
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    suspend fun translatePage(
        bitmap: Bitmap,
        sourceLanguage: SourceLanguage,
        translateSfx: Boolean
    ): List<SpeechBubble> {
        val langInstruction = when (sourceLanguage) {
            SourceLanguage.AUTO -> "Detect whether text is English or Japanese automatically."
            SourceLanguage.ENGLISH -> "The comic text is primarily English."
            SourceLanguage.JAPANESE -> "The comic text is primarily Japanese (vertical or horizontal)."
        }
        val sfxInstruction = if (translateSfx) {
            "Include major sound effects (SFX) and caption boxes with isSfx=true."
        } else {
            "Ignore decorative sound effects (SFX); translate only dialogue speech bubbles and narration boxes."
        }

        val promptText = """
            You are an expert Arabic manga & manhwa typesetter and translator.
            $langInstruction
            $sfxInstruction
            Locate EVERY dialogue speech bubble, thought bubble, and narration box on this comic page.
            Return tight normalized bounding boxes (0..1000 scale: yMin, xMin, yMax, xMax) covering the text region inside each bubble.
            Translate each bubble into natural, punchy, expressive Arabic (فصحى حوارية سلسة ومناسبة لفقاعات المانجا) that fits concisely inside the bubble.
            Pick backgroundHex matching the bubble fill (usually #FFFFFF for white bubbles, #141414 for dark bubbles) and contrasting textHex.
            If there is no readable text on the page (e.g., pure artwork), return an empty bubbles array.
        """.trimIndent()

        val multimodalPrompt = content {
            image(bitmap)
            text(promptText)
        }

        val jsonString = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(multimodalPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("أعاد نموذج الذكاء الاصطناعي استجابة فارغة.")
        }

        return parseBubblesJson(jsonString)
    }

    private fun parseBubblesJson(rawJson: String): List<SpeechBubble> {
        val root = JSONObject(rawJson)
        val array = root.optJSONArray("bubbles") ?: return emptyList()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val arabic = obj.optString("arabicText").trim()
                if (arabic.isEmpty()) continue
                add(
                    SpeechBubble(
                        id = "gem_$i",
                        originalText = obj.optString("originalText", "").trim(),
                        arabicText = arabic,
                        yMin = obj.optInt("yMin", 0),
                        xMin = obj.optInt("xMin", 0),
                        yMax = obj.optInt("yMax", 100),
                        xMax = obj.optInt("xMax", 100),
                        backgroundHex = obj.optString("backgroundHex", "#FFFFFF"),
                        textHex = obj.optString("textHex", "#141414"),
                        isSfx = obj.optBoolean("isSfx", false)
                    ).clamped()
                )
            }
        }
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
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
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
}
