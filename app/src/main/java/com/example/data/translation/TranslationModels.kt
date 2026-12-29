package com.example.data.translation

import org.json.JSONArray
import org.json.JSONObject

data class SpeechBubble(
    val id: String,
    val originalText: String,
    val arabicText: String,
    /** Normalized coordinates on 0..1000 scale relative to the page image */
    val yMin: Int,
    val xMin: Int,
    val yMax: Int,
    val xMax: Int,
    val backgroundHex: String = "#FFFFFF",
    val textHex: String = "#141414",
    val isSfx: Boolean = false
) {
    fun clamped(): SpeechBubble {
        val top = yMin.coerceIn(0, 990)
        val left = xMin.coerceIn(0, 990)
        val bottom = yMax.coerceIn(top + 10, 1000)
        val right = xMax.coerceIn(left + 10, 1000)
        return copy(yMin = top, xMin = left, yMax = bottom, xMax = right)
    }
}

object SpeechBubbleCodec {
    fun encode(bubbles: List<SpeechBubble>): String {
        val array = JSONArray()
        bubbles.forEach { b ->
            val obj = JSONObject()
                .put("id", b.id)
                .put("originalText", b.originalText)
                .put("arabicText", b.arabicText)
                .put("yMin", b.yMin)
                .put("xMin", b.xMin)
                .put("yMax", b.yMax)
                .put("xMax", b.xMax)
                .put("backgroundHex", b.backgroundHex)
                .put("textHex", b.textHex)
                .put("isSfx", b.isSfx)
            array.put(obj)
        }
        return array.toString()
    }

    fun decode(raw: String): List<SpeechBubble> {
        if (raw.isBlank() || raw == "[]") return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val arabic = obj.optString("arabicText").trim()
                    if (arabic.isEmpty()) continue
                    add(
                        SpeechBubble(
                            id = obj.optString("id", "b_$i"),
                            originalText = obj.optString("originalText", ""),
                            arabicText = arabic,
                            yMin = obj.optInt("yMin", 0),
                            xMin = obj.optInt("xMin", 0),
                            yMax = obj.optInt("yMax", 100),
                            xMax = obj.optInt("xMax", 100),
                            backgroundHex = sanitizeHex(obj.optString("backgroundHex"), "#FFFFFF"),
                            textHex = sanitizeHex(obj.optString("textHex"), "#141414"),
                            isSfx = obj.optBoolean("isSfx", false)
                        ).clamped()
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun sanitizeHex(raw: String, fallback: String): String {
        val trimmed = raw.trim()
        return if (Regex("^#[0-9A-Fa-f]{6}$").matches(trimmed)) trimmed else fallback
    }
}
