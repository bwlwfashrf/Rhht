package com.example.data.translation

import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

class CustomTranslationClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    /**
     * Translates a comic page using a user-configured OpenAI-compatible vision chat completions endpoint.
     */
    suspend fun translatePageWithOpenAiCompatible(
        bitmap: Bitmap,
        endpointUrl: String,
        apiKey: String,
        modelName: String
    ): List<SpeechBubble> = withContext(Dispatchers.IO) {
        val cleanUrl = endpointUrl.trim().ifBlank {
            throw IllegalArgumentException("يرجى إدخال رابط الخادم (Endpoint URL) في الإعدادات.")
        }
        if (!cleanUrl.startsWith("https://")) {
            throw IllegalArgumentException("يجب أن يبدأ رابط الخادم بـ https:// لحماية بياناتك.")
        }

        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, baos)
        val base64Image = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

        val systemPrompt = """
            Return ONLY raw JSON matching {"bubbles":[{"originalText":"","arabicText":"","yMin":0,"xMin":0,"yMax":100,"xMax":100,"backgroundHex":"#FFFFFF","textHex":"#141414","isSfx":false}]}.
            Coordinates are normalized 0..1000. Translate every English or Japanese manga bubble into concise natural Arabic.
        """.trimIndent()

        val payload = JSONObject().apply {
            put("model", modelName.trim().ifBlank { "gpt-4o-mini" })
            put("response_format", JSONObject().put("type", "json_object"))
            put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(
                        JSONObject().put("role", "user").put(
                            "content",
                            JSONArray()
                                .put(JSONObject().put("type", "text").put("text", "Translate all comic speech bubbles to Arabic."))
                                .put(
                                    JSONObject()
                                        .put("type", "image_url")
                                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$base64Image"))
                                )
                        )
                    )
            )
        }

        val requestBuilder = Request.Builder()
            .url(cleanUrl)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .header("Content-Type", "application/json")
        if (apiKey.isNotBlank()) {
            requestBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
        }

        httpClient.newCall(requestBuilder.build()).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("فشل الخادم المخصص (${response.code}): ${bodyStr.take(180)}")
            }
            val contentStr = JSONObject(bodyStr)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
            val bubblesJson = JSONObject(contentStr).optJSONArray("bubbles") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until bubblesJson.length()) {
                    val obj = bubblesJson.optJSONObject(i) ?: continue
                    val arabic = obj.optString("arabicText").trim()
                    if (arabic.isNotEmpty()) {
                        add(
                            SpeechBubble(
                                id = "ext_$i",
                                originalText = obj.optString("originalText", ""),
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
        }
    }

    /**
     * Translates plain extracted text via a user-configured LibreTranslate server.
     */
    suspend fun translateTextWithLibreTranslate(
        text: String,
        sourceCode: String,
        endpointUrl: String,
        apiKey: String
    ): String = withContext(Dispatchers.IO) {
        val base = endpointUrl.trim().trimEnd('/').ifBlank {
            throw IllegalArgumentException("يرجى إدخال رابط خادم LibreTranslate في الإعدادات.")
        }
        if (!base.startsWith("https://")) {
            throw IllegalArgumentException("يجب استخدام رابط HTTPS آمن لخادم LibreTranslate.")
        }
        val url = if (base.endsWith("/translate")) base else "$base/translate"
        val payload = JSONObject().apply {
            put("q", text)
            put("source", sourceCode)
            put("target", "ar")
            put("format", "text")
            if (apiKey.isNotBlank()) put("api_key", apiKey.trim())
        }
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody(jsonMediaType))
            .build()
        httpClient.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("خطأ من خادم LibreTranslate (${response.code})")
            }
            JSONObject(bodyStr).getString("translatedText")
        }
    }
}
