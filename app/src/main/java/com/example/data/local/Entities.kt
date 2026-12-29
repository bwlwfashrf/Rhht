package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "series")
data class SeriesEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String = "",
    val description: String = "",
    val genres: String = "",
    val sourceType: String = SOURCE_LOCAL, // LOCAL | WEB_API | OPDS | WEBVIEW
    val sourceId: String = "local",
    val remoteUrl: String = "",
    val coverPath: String = "",
    val language: String = "en",
    val isFavorite: Boolean = false,
    val lastReadChapterId: String? = null,
    val lastReadTimestamp: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val totalChapters: Int = 1
) {
    companion object {
        const val SOURCE_LOCAL = "LOCAL"
        const val SOURCE_WEB_API = "WEB_API"
        const val SOURCE_OPDS = "OPDS"
        const val SOURCE_WEBVIEW = "WEBVIEW"
    }
}

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = SeriesEntity::class,
            parentColumns = ["id"],
            childColumns = ["seriesId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("seriesId")]
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val seriesId: String,
    val title: String,
    val chapterNumber: Float = 1f,
    val remoteUrl: String = "",
    val localPath: String = "",
    val format: String = "CBZ", // ZIP | CBZ | PDF | EPUB | WEB
    val pageCount: Int = 0,
    val translatedPageCount: Int = 0,
    val isDownloaded: Boolean = true,
    val isFullyTranslated: Boolean = false,
    val lastReadPage: Int = 0,
    val lastReadAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = ChapterEntity::class,
            parentColumns = ["id"],
            childColumns = ["chapterId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("chapterId"), Index(value = ["chapterId", "pageIndex"], unique = true)]
)
data class PageEntity(
    @PrimaryKey val id: String,
    val chapterId: String,
    val pageIndex: Int,
    val imagePath: String = "",
    val remoteImageUrl: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val translationStatus: String = STATUS_PENDING,
    val errorMessage: String = "",
    val bubblesJson: String = "[]",
    val translatedAt: Long = 0L
) {
    companion object {
        const val STATUS_PENDING = "PENDING"
        const val STATUS_TRANSLATING = "TRANSLATING"
        const val STATUS_TRANSLATED = "TRANSLATED"
        const val STATUS_FAILED = "FAILED"
    }
}

@Entity(tableName = "external_sources")
data class ExternalSourceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val baseUrl: String,
    val language: String = "multi", // ar | en | multi
    val type: String = TYPE_MANGADEX_API, // MANGADEX_API | OPDS | WEBVIEW | JSON_CUSTOM
    val description: String = "",
    val isBuiltIn: Boolean = false,
    val isEnabled: Boolean = true,
    val supportsOfflineDownload: Boolean = true,
    val termsNote: String = "",
    val addedAt: Long = System.currentTimeMillis()
) {
    companion object {
        const val TYPE_MANGADEX_API = "MANGADEX_API"
        const val TYPE_OPDS = "OPDS"
        const val TYPE_WEBVIEW = "WEBVIEW"
        const val TYPE_JSON_CUSTOM = "JSON_CUSTOM"
    }
}

@Entity(tableName = "reading_history")
data class ReadingHistoryEntity(
    @PrimaryKey val chapterId: String,
    val seriesId: String,
    val seriesTitle: String,
    val chapterTitle: String,
    val coverPath: String = "",
    val lastPageIndex: Int = 0,
    val totalPages: Int = 0,
    val isTranslated: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "gguf_models")
data class GgufModelEntity(
    @PrimaryKey val id: String,
    val name: String,
    val filePath: String,
    val sizeBytes: Long,
    val ggufVersion: Int = 0,
    val tensorCount: Long = 0L,
    val metadataCount: Long = 0L,
    val quantizationHint: String = "غير محدد",
    val compatibleWithLowRam: Boolean = true,
    val isActive: Boolean = false,
    val addedAt: Long = System.currentTimeMillis()
)
