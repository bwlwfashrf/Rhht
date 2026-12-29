package com.example.data.local

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class MangaRepository(
    private val context: Context,
    private val dao: MangaDao
) {
    val allSeries: Flow<List<SeriesEntity>> = dao.observeAllSeries()
    val favorites: Flow<List<SeriesEntity>> = dao.observeFavorites()
    val translatedChapters: Flow<List<ChapterEntity>> = dao.observeTranslatedChapters()
    val sources: Flow<List<ExternalSourceEntity>> = dao.observeSources()
    val history: Flow<List<ReadingHistoryEntity>> = dao.observeHistory()
    val ggufModels: Flow<List<GgufModelEntity>> = dao.observeGgufModels()

    suspend fun seedBuiltInSources() {
        val builtIn = listOf(
            ExternalSourceEntity(
                id = "mangadex_public",
                name = "MangaDex (API الرسمي)",
                baseUrl = "https://api.mangadex.org",
                language = "multi",
                type = ExternalSourceEntity.TYPE_MANGADEX_API,
                description = "واجهة برمجة عامة ومجانية تدعم البحث بالاسم والتصنيف وقراءة الفصول الإنجليزية والعربية مع احترام حقوق المترجمين.",
                isBuiltIn = true,
                isEnabled = true,
                supportsOfflineDownload = true,
                termsNote = "مصدر عام رسمي يحترم شروط MangaDex وروابط الفصول الأصلية."
            ),
            ExternalSourceEntity(
                id = "internet_archive_opds",
                name = "Internet Archive (كوميكس عامة)",
                baseUrl = "https://archive.org/services/opds/collection/comics",
                language = "en",
                type = ExternalSourceEntity.TYPE_OPDS,
                description = "فهرس OPDS للقصص المصورة والمجلات العامة المتاحة للتحميل والقراءة القانونية دون إنترنت.",
                isBuiltIn = true,
                isEnabled = true,
                supportsOfflineDownload = true,
                termsNote = "محتوى أرشيف عام ومتاح بموجب رخص الأرشيف المفتوح."
            ),
            ExternalSourceEntity(
                id = "web_mangadex_ar",
                name = "MangaDex Web (قارئ داخلي)",
                baseUrl = "https://mangadex.org",
                language = "ar",
                type = ExternalSourceEntity.TYPE_WEBVIEW,
                description = "تصفح الموقع الرسمي مباشرة داخل التطبيق مع إمكانية التقاط وترجمة الصفحة الظاهرة إلى العربية.",
                isBuiltIn = true,
                isEnabled = true,
                supportsOfflineDownload = false,
                termsNote = "يُعرض داخل متصفح داخلي آمن دون تجاوز أي حماية أو جدران دفع."
            ),
            ExternalSourceEntity(
                id = "web_webtoons_en",
                name = "WEBTOON (رسمي)",
                baseUrl = "https://www.webtoons.com/en/",
                language = "en",
                type = ExternalSourceEntity.TYPE_WEBVIEW,
                description = "قراءة فصول المانهوا المجانية المتاحة على المنصة الرسمية مباشرة داخل التطبيق وترجمة الفقاعات الظاهرة.",
                isBuiltIn = true,
                isEnabled = true,
                supportsOfflineDownload = false,
                termsNote = "لا يتجاوز التطبيق الفصول المدفوعة أو Fast Pass."
            )
        )
        dao.insertSourcesIfAbsent(builtIn)
    }

    fun observeSeriesById(id: String): Flow<SeriesEntity?> = dao.observeSeriesById(id)
    fun observeChapters(seriesId: String): Flow<List<ChapterEntity>> = dao.observeChaptersForSeries(seriesId)
    fun observeChapter(chapterId: String): Flow<ChapterEntity?> = dao.observeChapterById(chapterId)
    fun observePages(chapterId: String): Flow<List<PageEntity>> = dao.observePages(chapterId)

    suspend fun getSeries(id: String): SeriesEntity? = dao.getSeriesById(id)
    suspend fun getChapter(id: String): ChapterEntity? = dao.getChapterById(id)
    suspend fun getChaptersForSeries(seriesId: String): List<ChapterEntity> = dao.getChaptersForSeries(seriesId)
    suspend fun getPages(chapterId: String): List<PageEntity> = dao.getPages(chapterId)
    suspend fun getPage(pageId: String): PageEntity? = dao.getPageById(pageId)

    suspend fun upsertSeries(series: SeriesEntity) = dao.upsertSeries(series)
    suspend fun upsertChapter(chapter: ChapterEntity) = dao.upsertChapter(chapter)
    suspend fun upsertChapters(chapters: List<ChapterEntity>) = dao.upsertChapters(chapters)
    suspend fun upsertPages(pages: List<PageEntity>) = dao.upsertPages(pages)

    suspend fun setFavorite(seriesId: String, isFavorite: Boolean) = dao.setFavorite(seriesId, isFavorite)

    suspend fun deleteSeries(seriesId: String) = withContext(Dispatchers.IO) {
        val chapters = dao.getChaptersForSeries(seriesId)
        chapters.forEach { chapter ->
            if (chapter.localPath.isNotBlank()) {
                runCatching { File(chapter.localPath).deleteRecursively() }
            }
        }
        dao.deleteSeries(seriesId)
    }

    suspend fun deleteChapter(chapterId: String) = withContext(Dispatchers.IO) {
        val chapter = dao.getChapterById(chapterId)
        if (chapter != null && chapter.localPath.isNotBlank()) {
            runCatching { File(chapter.localPath).deleteRecursively() }
        }
        dao.deleteChapter(chapterId)
    }

    suspend fun recordReadingProgress(seriesId: String, chapterId: String, pageIndex: Int) {
        val now = System.currentTimeMillis()
        dao.updateChapterProgress(chapterId, pageIndex, now)
        dao.updateSeriesLastRead(seriesId, chapterId, now)
        val series = dao.getSeriesById(seriesId) ?: return
        val chapter = dao.getChapterById(chapterId) ?: return
        dao.upsertHistory(
            ReadingHistoryEntity(
                chapterId = chapterId,
                seriesId = seriesId,
                seriesTitle = series.title,
                chapterTitle = chapter.title,
                coverPath = series.coverPath,
                lastPageIndex = pageIndex,
                totalPages = chapter.pageCount,
                isTranslated = chapter.isFullyTranslated || chapter.translatedPageCount > 0,
                updatedAt = now
            )
        )
    }

    suspend fun savePageTranslation(
        pageId: String,
        chapterId: String,
        status: String,
        bubblesJson: String,
        errorMessage: String = ""
    ) {
        dao.updatePageTranslation(
            pageId = pageId,
            status = status,
            errorMessage = errorMessage,
            bubblesJson = bubblesJson,
            translatedAt = if (status == PageEntity.STATUS_TRANSLATED) System.currentTimeMillis() else 0L
        )
        val count = dao.countTranslatedPages(chapterId)
        dao.updateChapterTranslationCount(chapterId, count)
    }

    suspend fun updatePageImage(pageId: String, imagePath: String, width: Int, height: Int) {
        dao.updatePageImage(pageId, imagePath, width, height)
    }

    suspend fun addCustomSource(source: ExternalSourceEntity) = dao.upsertSource(source)
    suspend fun setSourceEnabled(sourceId: String, enabled: Boolean) = dao.setSourceEnabled(sourceId, enabled)
    suspend fun deleteCustomSource(sourceId: String) = dao.deleteCustomSource(sourceId)
    suspend fun clearHistory() = dao.clearHistory()

    suspend fun upsertGgufModel(model: GgufModelEntity) = dao.upsertGgufModel(model)
    suspend fun activateGgufModel(modelId: String) = dao.setActiveGgufModel(modelId)
    suspend fun deleteGgufModel(model: GgufModelEntity) = withContext(Dispatchers.IO) {
        runCatching { File(model.filePath).delete() }
        dao.deleteGgufModel(model.id)
    }

    suspend fun getCacheSizeBytes(): Long = withContext(Dispatchers.IO) {
        val chaptersDir = File(context.filesDir, "chapters")
        val cacheDir = context.cacheDir
        dirSize(chaptersDir) + dirSize(cacheDir)
    }

    suspend fun clearTemporaryCache() = withContext(Dispatchers.IO) {
        context.cacheDir.listFiles()?.forEach { file ->
            runCatching { file.deleteRecursively() }
        }
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
