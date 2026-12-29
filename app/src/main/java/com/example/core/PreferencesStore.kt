package com.example.core

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val labelAr: String) {
    DARK("ليلي"),
    LIGHT("نهاري"),
    SYSTEM("تلقائي")
}

enum class TranslationQuality(
    val labelAr: String,
    val descriptionAr: String,
    val maxImageDimension: Int
) {
    FAST("سريع (موفر للطاقة)", "مناسب للأجهزة الضعيفة والترجمة السريعة", 960),
    BALANCED("متوازن (موصى به)", "دقة ممتازة وسرعة عالية لصفحات المانجا", 1280),
    HIGH("عالي الدقة", "أفضل وضوح للنصوص اليابانية الصغيرة والمؤثرات", 1600)
}

enum class SourceLanguage(val labelAr: String, val code: String) {
    AUTO("تلقائي (إنجليزي / ياباني)", "auto"),
    ENGLISH("الإنجليزية", "en"),
    JAPANESE("اليابانية", "ja")
}

enum class TranslationProvider(val labelAr: String, val descriptionAr: String) {
    GEMINI_AI_LOGIC(
        "Gemini AI المدمج",
        "ترجمة ذكية مباشرة للفقاعات عبر Firebase AI Logic دون حاجة لمفتاح API"
    ),
    CUSTOM_OPENAI_VISION(
        "واجهة OpenAI متوافقة",
        "ربط مع أي خادم رؤية أو API خاص بك (يدعم Gemini / OpenAI / خوادم محلية)"
    ),
    LIBRE_TRANSLATE(
        "LibreTranslate (مفتوح المصدر)",
        "لترجمة النصوص المستخرجة عبر خادم LibreTranslate عام أو محلي"
    ),
    LOCAL_GGUF(
        "نموذج GGUF محلي",
        "دعم إدارة ملفات GGUF للعمل دون إنترنت (يتطلب محرك llama.cpp JNI مدمج)"
    )
}

enum class ReadingMode(val labelAr: String) {
    VERTICAL_WEBTOON("ويب تون عمودي"),
    MANGA_RTL("مانجا (يمين لليسار)"),
    MANHWA_LTR("مانهوا (يسار لليمين)")
}

enum class BubbleDisplayMode(val labelAr: String) {
    REPLACE("استبدال كامل"),
    OVERLAY("طبقة شفافة"),
    ORIGINAL("النص الأصلي")
}

data class AppPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val translationQuality: TranslationQuality = TranslationQuality.BALANCED,
    val sourceLanguage: SourceLanguage = SourceLanguage.AUTO,
    val translationProvider: TranslationProvider = TranslationProvider.GEMINI_AI_LOGIC,
    val readingMode: ReadingMode = ReadingMode.VERTICAL_WEBTOON,
    val bubbleDisplayMode: BubbleDisplayMode = BubbleDisplayMode.REPLACE,
    val autoAdvanceEnabled: Boolean = false,
    val autoAdvanceSeconds: Int = 6,
    val autoNextChapter: Boolean = true,
    val lowRamMode: Boolean = true,
    val nightDimPercent: Int = 0,
    val translateSfx: Boolean = true,
    val bubbleFontScale: Float = 1.0f,
    val customEndpointUrl: String = "",
    val customApiKey: String = "",
    val customModelName: String = ""
)

class PreferencesStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("tarjuman_prefs", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppPreferences> = _state.asStateFlow()

    private fun load(): AppPreferences = AppPreferences(
        themeMode = enumOrDefault(prefs.getString(KEY_THEME, null), ThemeMode.DARK),
        translationQuality = enumOrDefault(prefs.getString(KEY_QUALITY, null), TranslationQuality.BALANCED),
        sourceLanguage = enumOrDefault(prefs.getString(KEY_SOURCE_LANG, null), SourceLanguage.AUTO),
        translationProvider = enumOrDefault(prefs.getString(KEY_PROVIDER, null), TranslationProvider.GEMINI_AI_LOGIC),
        readingMode = enumOrDefault(prefs.getString(KEY_READING_MODE, null), ReadingMode.VERTICAL_WEBTOON),
        bubbleDisplayMode = enumOrDefault(prefs.getString(KEY_BUBBLE_MODE, null), BubbleDisplayMode.REPLACE),
        autoAdvanceEnabled = prefs.getBoolean(KEY_AUTO_ADV, false),
        autoAdvanceSeconds = prefs.getInt(KEY_AUTO_ADV_SEC, 6).coerceIn(2, 30),
        autoNextChapter = prefs.getBoolean(KEY_AUTO_NEXT_CH, true),
        lowRamMode = prefs.getBoolean(KEY_LOW_RAM, true),
        nightDimPercent = prefs.getInt(KEY_NIGHT_DIM, 0).coerceIn(0, 65),
        translateSfx = prefs.getBoolean(KEY_TRANSLATE_SFX, true),
        bubbleFontScale = prefs.getFloat(KEY_BUBBLE_SCALE, 1.0f).coerceIn(0.75f, 1.45f),
        customEndpointUrl = prefs.getString(KEY_CUSTOM_URL, "").orEmpty(),
        customApiKey = prefs.getString(KEY_CUSTOM_KEY, "").orEmpty(),
        customModelName = prefs.getString(KEY_CUSTOM_MODEL, "").orEmpty()
    )

    fun update(transform: (AppPreferences) -> AppPreferences) {
        val next = transform(_state.value)
        _state.value = next
        prefs.edit()
            .putString(KEY_THEME, next.themeMode.name)
            .putString(KEY_QUALITY, next.translationQuality.name)
            .putString(KEY_SOURCE_LANG, next.sourceLanguage.name)
            .putString(KEY_PROVIDER, next.translationProvider.name)
            .putString(KEY_READING_MODE, next.readingMode.name)
            .putString(KEY_BUBBLE_MODE, next.bubbleDisplayMode.name)
            .putBoolean(KEY_AUTO_ADV, next.autoAdvanceEnabled)
            .putInt(KEY_AUTO_ADV_SEC, next.autoAdvanceSeconds)
            .putBoolean(KEY_AUTO_NEXT_CH, next.autoNextChapter)
            .putBoolean(KEY_LOW_RAM, next.lowRamMode)
            .putInt(KEY_NIGHT_DIM, next.nightDimPercent)
            .putBoolean(KEY_TRANSLATE_SFX, next.translateSfx)
            .putFloat(KEY_BUBBLE_SCALE, next.bubbleFontScale)
            .putString(KEY_CUSTOM_URL, next.customEndpointUrl)
            .putString(KEY_CUSTOM_KEY, next.customApiKey)
            .putString(KEY_CUSTOM_MODEL, next.customModelName)
            .apply()
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(raw: String?, default: T): T =
        raw?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default

    companion object {
        private const val KEY_THEME = "theme_mode"
        private const val KEY_QUALITY = "quality"
        private const val KEY_SOURCE_LANG = "source_lang"
        private const val KEY_PROVIDER = "provider"
        private const val KEY_READING_MODE = "reading_mode"
        private const val KEY_BUBBLE_MODE = "bubble_mode"
        private const val KEY_AUTO_ADV = "auto_advance"
        private const val KEY_AUTO_ADV_SEC = "auto_advance_sec"
        private const val KEY_AUTO_NEXT_CH = "auto_next_chapter"
        private const val KEY_LOW_RAM = "low_ram_mode"
        private const val KEY_NIGHT_DIM = "night_dim"
        private const val KEY_TRANSLATE_SFX = "translate_sfx"
        private const val KEY_BUBBLE_SCALE = "bubble_scale"
        private const val KEY_CUSTOM_URL = "custom_url"
        private const val KEY_CUSTOM_KEY = "custom_key"
        private const val KEY_CUSTOM_MODEL = "custom_model"
    }
}
