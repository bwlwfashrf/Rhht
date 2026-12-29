package com.example.data.translation

import android.util.Log
import com.example.core.AppPreferences
import com.example.core.TranslationProvider
import com.example.data.local.MangaRepository
import com.example.data.local.PageEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ChapterTranslationProgress(
    val activeChapterId: String? = null,
    val isRunning: Boolean = false,
    val currentPageIndex: Int = 0,
    val totalPages: Int = 0,
    val completedPages: Int = 0,
    val failedPages: Int = 0,
    val statusText: String = "",
    val lastError: String? = null
)

private const val TAG = "ChapterTranslationMgr"

class ChapterTranslationManager(
    private val repository: MangaRepository,
    private val geminiService: GeminiTranslationService,
    private val customClient: CustomTranslationClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    private val _progress = MutableStateFlow(ChapterTranslationProgress())
    val progress: StateFlow<ChapterTranslationProgress> = _progress.asStateFlow()

    fun translateSinglePage(
        page: PageEntity,
        prefs: AppPreferences,
        onComplete: (Result<List<SpeechBubble>>) -> Unit = {}
    ) {
        scope.launch {
            val result = translatePageInternal(page, prefs)
            onComplete(result)
        }
    }

    fun startChapterTranslation(
        chapterId: String,
        prefs: AppPreferences,
        forceRetranslate: Boolean = false
    ) {
        activeJob?.cancel()
        activeJob = scope.launch {
            val pages = repository.getPages(chapterId)
            if (pages.isEmpty()) {
                _progress.value = ChapterTranslationProgress(
                    activeChapterId = chapterId,
                    isRunning = false,
                    lastError = "لا توجد صفحات قابلة للترجمة في هذا الفصل."
                )
                return@launch
            }

            val targets = if (forceRetranslate) {
                pages
            } else {
                pages.filter { it.translationStatus != PageEntity.STATUS_TRANSLATED }
            }

            if (targets.isEmpty()) {
                _progress.value = ChapterTranslationProgress(
                    activeChapterId = chapterId,
                    isRunning = false,
                    totalPages = pages.size,
                    completedPages = pages.size,
                    statusText = "تمت ترجمة جميع صفحات الفصل وحفظها."
                )
                return@launch
            }

            var completed = pages.size - targets.size
            var failed = 0
            var lastError: String? = null

            for (page in targets) {
                _progress.value = ChapterTranslationProgress(
                    activeChapterId = chapterId,
                    isRunning = true,
                    currentPageIndex = page.pageIndex + 1,
                    totalPages = pages.size,
                    completedPages = completed,
                    failedPages = failed,
                    statusText = "جارٍ ترجمة الصفحة ${page.pageIndex + 1} من ${pages.size}..."
                )

                val result = translatePageInternal(page, prefs)
                if (result.isSuccess) {
                    completed++
                } else {
                    failed++
                    lastError = result.exceptionOrNull()?.localizedMessage ?: "تعذرت ترجمة الصفحة."
                    // Stop batch immediately on configuration / App Check / missing-endpoint errors
                    val msg = lastError.lowercase()
                    if ("gguf" in msg || "app check" in msg || "403" in msg || "رابط الخادم" in lastError || "libretranslate" in msg) {
                        _progress.value = ChapterTranslationProgress(
                            activeChapterId = chapterId,
                            isRunning = false,
                            currentPageIndex = page.pageIndex + 1,
                            totalPages = pages.size,
                            completedPages = completed,
                            failedPages = failed,
                            statusText = "توقفت الترجمة التلقائية",
                            lastError = lastError
                        )
                        return@launch
                    }
                }
            }

            _progress.value = ChapterTranslationProgress(
                activeChapterId = chapterId,
                isRunning = false,
                currentPageIndex = pages.size,
                totalPages = pages.size,
                completedPages = completed,
                failedPages = failed,
                statusText = if (failed == 0) {
                    "اكتملت ترجمة الفصل كاملًا (${completed}/${pages.size}) وحُفظ للقراءة دون إنترنت."
                } else {
                    "تمت ترجمة $completed من ${pages.size} صفحة (فشلت $failed)."
                },
                lastError = lastError
            )
        }
    }

    fun cancelTranslation() {
        activeJob?.cancel()
        activeJob = null
        val cur = _progress.value
        _progress.value = cur.copy(
            isRunning = false,
            statusText = "تم إيقاف الترجمة مؤقتًا. يمكنك الاستكمال لاحقًا."
        )
    }

    fun clearStatus() {
        _progress.value = ChapterTranslationProgress()
    }

    private suspend fun translatePageInternal(
        page: PageEntity,
        prefs: AppPreferences
    ): Result<List<SpeechBubble>> {
        repository.savePageTranslation(
            pageId = page.id,
            chapterId = page.chapterId,
            status = PageEntity.STATUS_TRANSLATING,
            bubblesJson = page.bubblesJson,
            errorMessage = ""
        )

        return try {
            val bitmap = BubbleRenderer.loadScaledBitmap(
                path = page.imagePath,
                maxDimension = prefs.translationQuality.maxImageDimension
            ) ?: throw IllegalStateException("تعذر فتح صورة الصفحة.")

            val bubbles = try {
                when (prefs.translationProvider) {
                    TranslationProvider.GEMINI_AI_LOGIC -> {
                        geminiService.translatePage(
                            bitmap = bitmap,
                            sourceLanguage = prefs.sourceLanguage,
                            translateSfx = prefs.translateSfx
                        )
                    }
                    TranslationProvider.CUSTOM_OPENAI_VISION -> {
                        customClient.translatePageWithOpenAiCompatible(
                            bitmap = bitmap,
                            endpointUrl = prefs.customEndpointUrl,
                            apiKey = prefs.customApiKey,
                            modelName = prefs.customModelName
                        )
                    }
                    TranslationProvider.LIBRE_TRANSLATE -> {
                        throw IllegalStateException(
                            "خادم LibreTranslate يدعم ترجمة النصوص فقط؛ اختر Gemini AI المدمج أو واجهة OpenAI المتوافقة لاكتشاف فقاعات الكلام داخل الصور."
                        )
                    }
                    TranslationProvider.LOCAL_GGUF -> {
                        throw IllegalStateException(
                            "يتطلب تشغيل نماذج GGUF محليًا تضمين مكتبة llama.cpp الأصلية (JNI/NDK). يمكنك استيراد وفحص نماذج GGUF من الإعدادات، أو التبديل إلى Gemini AI للترجمة الفورية."
                        )
                    }
                }
            } finally {
                bitmap.recycle()
            }

            repository.savePageTranslation(
                pageId = page.id,
                chapterId = page.chapterId,
                status = PageEntity.STATUS_TRANSLATED,
                bubblesJson = SpeechBubbleCodec.encode(bubbles),
                errorMessage = ""
            )
            Result.success(bubbles)
        } catch (e: CancellationException) {
            repository.savePageTranslation(
                pageId = page.id,
                chapterId = page.chapterId,
                status = PageEntity.STATUS_PENDING,
                bubblesJson = page.bubblesJson,
                errorMessage = ""
            )
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed translating page ${page.pageIndex}", e)
            val err = e.localizedMessage ?: "حدث خطأ غير متوقع أثناء الترجمة."
            repository.savePageTranslation(
                pageId = page.id,
                chapterId = page.chapterId,
                status = PageEntity.STATUS_FAILED,
                bubblesJson = page.bubblesJson,
                errorMessage = err
            )
            Result.failure(e)
        }
    }
}
