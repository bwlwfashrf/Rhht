package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MangaDao {
    // Series
    @Query("SELECT * FROM series ORDER BY CASE WHEN lastReadTimestamp > 0 THEN lastReadTimestamp ELSE addedAt END DESC")
    fun observeAllSeries(): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series WHERE isFavorite = 1 ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<SeriesEntity>>

    @Query("SELECT * FROM series WHERE id = :seriesId LIMIT 1")
    fun observeSeriesById(seriesId: String): Flow<SeriesEntity?>

    @Query("SELECT * FROM series WHERE id = :seriesId LIMIT 1")
    suspend fun getSeriesById(seriesId: String): SeriesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSeries(series: SeriesEntity)

    @Query("UPDATE series SET isFavorite = :favorite WHERE id = :seriesId")
    suspend fun setFavorite(seriesId: String, favorite: Boolean)

    @Query("UPDATE series SET lastReadChapterId = :chapterId, lastReadTimestamp = :timestamp WHERE id = :seriesId")
    suspend fun updateSeriesLastRead(seriesId: String, chapterId: String, timestamp: Long)

    @Query("DELETE FROM series WHERE id = :seriesId")
    suspend fun deleteSeries(seriesId: String)

    // Chapters
    @Query("SELECT * FROM chapters WHERE seriesId = :seriesId ORDER BY chapterNumber ASC, createdAt ASC")
    fun observeChaptersForSeries(seriesId: String): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE isFullyTranslated = 1 OR translatedPageCount > 0 ORDER BY createdAt DESC")
    fun observeTranslatedChapters(): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE id = :chapterId LIMIT 1")
    fun observeChapterById(chapterId: String): Flow<ChapterEntity?>

    @Query("SELECT * FROM chapters WHERE id = :chapterId LIMIT 1")
    suspend fun getChapterById(chapterId: String): ChapterEntity?

    @Query("SELECT * FROM chapters WHERE seriesId = :seriesId ORDER BY chapterNumber ASC, createdAt ASC")
    suspend fun getChaptersForSeries(seriesId: String): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapter(chapter: ChapterEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapters(chapters: List<ChapterEntity>)

    @Query("UPDATE chapters SET lastReadPage = :pageIndex, lastReadAt = :timestamp WHERE id = :chapterId")
    suspend fun updateChapterProgress(chapterId: String, pageIndex: Int, timestamp: Long)

    @Query(
        "UPDATE chapters SET translatedPageCount = :translatedCount, " +
            "isFullyTranslated = CASE WHEN pageCount > 0 AND :translatedCount >= pageCount THEN 1 ELSE 0 END " +
            "WHERE id = :chapterId"
    )
    suspend fun updateChapterTranslationCount(chapterId: String, translatedCount: Int)

    @Query("DELETE FROM chapters WHERE id = :chapterId")
    suspend fun deleteChapter(chapterId: String)

    // Pages
    @Query("SELECT * FROM pages WHERE chapterId = :chapterId ORDER BY pageIndex ASC")
    fun observePages(chapterId: String): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE chapterId = :chapterId ORDER BY pageIndex ASC")
    suspend fun getPages(chapterId: String): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :pageId LIMIT 1")
    suspend fun getPageById(pageId: String): PageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPages(pages: List<PageEntity>)

    @Query(
        "UPDATE pages SET translationStatus = :status, errorMessage = :errorMessage, " +
            "bubblesJson = :bubblesJson, translatedAt = :translatedAt WHERE id = :pageId"
    )
    suspend fun updatePageTranslation(
        pageId: String,
        status: String,
        errorMessage: String,
        bubblesJson: String,
        translatedAt: Long
    )

    @Query("UPDATE pages SET imagePath = :imagePath, width = :width, height = :height WHERE id = :pageId")
    suspend fun updatePageImage(pageId: String, imagePath: String, width: Int, height: Int)

    @Query("SELECT COUNT(*) FROM pages WHERE chapterId = :chapterId AND translationStatus = 'TRANSLATED'")
    suspend fun countTranslatedPages(chapterId: String): Int

    // Sources
    @Query("SELECT * FROM external_sources ORDER BY isBuiltIn DESC, addedAt ASC")
    fun observeSources(): Flow<List<ExternalSourceEntity>>

    @Query("SELECT * FROM external_sources")
    suspend fun getAllSources(): List<ExternalSourceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSource(source: ExternalSourceEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSourcesIfAbsent(sources: List<ExternalSourceEntity>)

    @Query("UPDATE external_sources SET isEnabled = :enabled WHERE id = :sourceId")
    suspend fun setSourceEnabled(sourceId: String, enabled: Boolean)

    @Query("DELETE FROM external_sources WHERE id = :sourceId AND isBuiltIn = 0")
    suspend fun deleteCustomSource(sourceId: String)

    // History
    @Query("SELECT * FROM reading_history ORDER BY updatedAt DESC LIMIT 100")
    fun observeHistory(): Flow<List<ReadingHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHistory(entry: ReadingHistoryEntity)

    @Query("DELETE FROM reading_history")
    suspend fun clearHistory()

    // GGUF Models
    @Query("SELECT * FROM gguf_models ORDER BY isActive DESC, addedAt DESC")
    fun observeGgufModels(): Flow<List<GgufModelEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGgufModel(model: GgufModelEntity)

    @Query("UPDATE gguf_models SET isActive = CASE WHEN id = :modelId THEN 1 ELSE 0 END")
    suspend fun setActiveGgufModel(modelId: String)

    @Query("DELETE FROM gguf_models WHERE id = :modelId")
    suspend fun deleteGgufModel(modelId: String)
}
