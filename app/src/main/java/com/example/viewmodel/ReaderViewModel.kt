package com.example.viewmodel

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.AppPreferences
import com.example.data.local.ChapterEntity
import com.example.data.local.PageEntity
import com.example.data.translation.BubbleRenderer
import com.example.data.translation.ChapterTranslationProgress
import com.example.data.translation.SpeechBubble
import com.example.data.translation.SpeechBubbleCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class WebTranslationState(
    val isTranslating: Boolean = false,
    val capturedBitmap: Bitmap? = null,
    val bubbles: List<SpeechBubble> = emptyList(),
    val error: String? = null
)

class ReaderViewModel(
    private val container: AppContainer
) : ViewModel() {

    val preferences: StateFlow<AppPreferences> = container.preferencesStore.state
    val translationProgress: StateFlow<ChapterTranslationProgress> = container.translationManager.progress

    private val _webTranslation = MutableStateFlow(WebTranslationState())
    val webTranslation: StateFlow<WebTranslationState> = _webTranslation.asStateFlow()

    fun observeChapter(chapterId: String) = container.repository.observeChapter(chapterId)
    fun observePages(chapterId: String) = container.repository.observePages(chapterId)

    suspend fun getNextChapter(seriesId: String, currentChapterId: String): ChapterEntity? {
        val chapters = container.repository.getChaptersForSeries(seriesId)
        val idx = chapters.indexOfFirst { it.id == currentChapterId }
        return if (idx >= 0 && idx + 1 < chapters.size) chapters[idx + 1] else null
    }

    fun recordPageRead(seriesId: String, chapterId: String, pageIndex: Int) {
        viewModelScope.launch {
            container.repository.recordReadingProgress(seriesId, chapterId, pageIndex)
        }
    }

    fun translateWholeChapter(chapterId: String, forceRetranslate: Boolean = false) {
        viewModelScope.launch {
            val pages = container.repository.getPages(chapterId)
            // Ensure remote pages are cached locally before sending to AI translation
            for (page in pages) {
                if (page.imagePath.isBlank() && page.remoteImageUrl.isNotBlank()) {
                    runCatching { container.externalSources.downloadRemotePageIfNeeded(page) }
                }
            }
            container.translationManager.startChapterTranslation(
                chapterId = chapterId,
                prefs = preferences.value,
                forceRetranslate = forceRetranslate
            )
        }
    }

    fun translateSinglePage(page: PageEntity) {
        viewModelScope.launch {
            val ensured = if (page.imagePath.isBlank() && page.remoteImageUrl.isNotBlank()) {
                runCatching { container.externalSources.downloadRemotePageIfNeeded(page) }.getOrDefault(page)
            } else page
            container.translationManager.translateSinglePage(
                page = ensured,
                prefs = preferences.value
            )
        }
    }

    fun cancelTranslation() {
        container.translationManager.cancelTranslation()
    }

    fun updateBubbleTranslation(page: PageEntity, bubbleId: String, newArabicText: String) {
        viewModelScope.launch {
            val updated = SpeechBubbleCodec.decode(page.bubblesJson).map { b ->
                if (b.id == bubbleId) b.copy(arabicText = newArabicText.trim()) else b
            }
            container.repository.savePageTranslation(
                pageId = page.id,
                chapterId = page.chapterId,
                status = PageEntity.STATUS_TRANSLATED,
                bubblesJson = SpeechBubbleCodec.encode(updated)
            )
        }
    }

    fun translateCapturedWebPage(context: Context, bitmap: Bitmap) {
        viewModelScope.launch {
            _webTranslation.value = WebTranslationState(isTranslating = true, capturedBitmap = bitmap)
            val prefs = preferences.value
            runCatching {
                val maxDim = prefs.translationQuality.maxImageDimension
                val scaled = if (maxOf(bitmap.width, bitmap.height) > maxDim) {
                    val ratio = maxDim.toFloat() / maxOf(bitmap.width, bitmap.height).toFloat()
                    Bitmap.createScaledBitmap(
                        bitmap,
                        (bitmap.width * ratio).toInt().coerceAtLeast(1),
                        (bitmap.height * ratio).toInt().coerceAtLeast(1),
                        true
                    )
                } else bitmap

                val bubbles = container.geminiService.translatePage(
                    bitmap = scaled,
                    sourceLanguage = prefs.sourceLanguage,
                    translateSfx = prefs.translateSfx
                )
                if (scaled !== bitmap) scaled.recycle()
                bubbles
            }.onSuccess { bubbles ->
                _webTranslation.value = WebTranslationState(
                    isTranslating = false,
                    capturedBitmap = bitmap,
                    bubbles = bubbles
                )
            }.onFailure { err ->
                _webTranslation.value = WebTranslationState(
                    isTranslating = false,
                    capturedBitmap = bitmap,
                    error = err.localizedMessage ?: "تعذرت ترجمة الصفحة المعروضة."
                )
            }
        }
    }

    fun dismissWebTranslation() {
        _webTranslation.value = WebTranslationState()
    }
}
