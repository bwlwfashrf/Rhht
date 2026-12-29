package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.data.local.ExternalSourceEntity
import com.example.data.sources.DEFAULT_REMOTE_GENRES
import com.example.data.sources.RemoteChapterItem
import com.example.data.sources.RemoteGenreOption
import com.example.data.sources.RemoteMangaItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

sealed interface SourceSearchState {
    data object Idle : SourceSearchState
    data object Loading : SourceSearchState
    data class Success(val items: List<RemoteMangaItem>) : SourceSearchState
    data class Error(val message: String) : SourceSearchState
}

data class RemoteDetailState(
    val source: ExternalSourceEntity? = null,
    val manga: RemoteMangaItem? = null,
    val chapters: List<RemoteChapterItem> = emptyList(),
    val isLoadingChapters: Boolean = false,
    val isPreparingChapter: Boolean = false,
    val statusMessage: String = "",
    val error: String? = null
)

class SourcesViewModel(
    private val container: AppContainer
) : ViewModel() {

    val sources: StateFlow<List<ExternalSourceEntity>> = container.repository.sources
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeSource = MutableStateFlow<ExternalSourceEntity?>(null)
    val activeSource: StateFlow<ExternalSourceEntity?> = _activeSource.asStateFlow()

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _selectedGenre = MutableStateFlow(DEFAULT_REMOTE_GENRES.first())
    val selectedGenre: StateFlow<RemoteGenreOption> = _selectedGenre.asStateFlow()

    private val _searchState = MutableStateFlow<SourceSearchState>(SourceSearchState.Idle)
    val searchState: StateFlow<SourceSearchState> = _searchState.asStateFlow()

    private val _remoteDetail = MutableStateFlow(RemoteDetailState())
    val remoteDetail: StateFlow<RemoteDetailState> = _remoteDetail.asStateFlow()

    fun selectSource(source: ExternalSourceEntity) {
        _activeSource.value = source
        if (source.type != ExternalSourceEntity.TYPE_WEBVIEW) {
            performSearch(source, _query.value, _selectedGenre.value)
        }
    }

    fun updateQuery(newQuery: String) {
        _query.value = newQuery
    }

    fun selectGenre(genre: RemoteGenreOption) {
        _selectedGenre.value = genre
        val source = _activeSource.value ?: sources.value.firstOrNull {
            it.type == ExternalSourceEntity.TYPE_MANGADEX_API && it.isEnabled
        } ?: return
        performSearch(source, _query.value, genre)
    }

    fun triggerSearch() {
        val source = _activeSource.value ?: sources.value.firstOrNull {
            it.type != ExternalSourceEntity.TYPE_WEBVIEW && it.isEnabled
        } ?: return
        _activeSource.value = source
        performSearch(source, _query.value, _selectedGenre.value)
    }

    private fun performSearch(
        source: ExternalSourceEntity,
        query: String,
        genre: RemoteGenreOption
    ) {
        viewModelScope.launch {
            _searchState.value = SourceSearchState.Loading
            runCatching {
                container.externalSources.searchSource(source, query, genre)
            }.onSuccess { items ->
                _searchState.value = SourceSearchState.Success(items)
            }.onFailure { err ->
                _searchState.value = SourceSearchState.Error(
                    err.localizedMessage ?: "تعذر الاتصال بالمصدر الخارجي."
                )
            }
        }
    }

    fun openRemoteManga(source: ExternalSourceEntity, manga: RemoteMangaItem) {
        _remoteDetail.value = RemoteDetailState(
            source = source,
            manga = manga,
            isLoadingChapters = true
        )
        viewModelScope.launch {
            runCatching {
                container.externalSources.fetchChaptersForManga(source, manga)
            }.onSuccess { chapters ->
                _remoteDetail.value = _remoteDetail.value.copy(
                    chapters = chapters,
                    isLoadingChapters = false
                )
            }.onFailure { err ->
                _remoteDetail.value = _remoteDetail.value.copy(
                    isLoadingChapters = false,
                    error = err.localizedMessage ?: "تعذر تحميل الفصول."
                )
            }
        }
    }

    fun closeRemoteDetail() {
        _remoteDetail.value = RemoteDetailState()
    }

    fun openOrDownloadChapter(
        remoteChapter: RemoteChapterItem,
        downloadOffline: Boolean,
        onChapterReady: (seriesId: String, chapterId: String) -> Unit
    ) {
        val detail = _remoteDetail.value
        val source = detail.source ?: return
        val manga = detail.manga ?: return

        viewModelScope.launch {
            _remoteDetail.value = detail.copy(
                isPreparingChapter = true,
                statusMessage = if (downloadOffline) "جارٍ التحضير للتحميل..." else "جارٍ فتح الفصل...",
                error = null
            )
            runCatching {
                container.externalSources.prepareAndSaveChapter(
                    source = source,
                    manga = manga,
                    remoteChapter = remoteChapter,
                    downloadOffline = downloadOffline,
                    lowRamMode = container.preferencesStore.state.value.lowRamMode,
                    onProgress = { msg ->
                        _remoteDetail.value = _remoteDetail.value.copy(statusMessage = msg)
                    }
                )
            }.onSuccess { chapterId ->
                _remoteDetail.value = _remoteDetail.value.copy(
                    isPreparingChapter = false,
                    statusMessage = if (downloadOffline) "تم حفظ الفصل للقراءة دون إنترنت." else ""
                )
                onChapterReady("ext_${source.id}_${manga.id}", chapterId)
            }.onFailure { err ->
                _remoteDetail.value = _remoteDetail.value.copy(
                    isPreparingChapter = false,
                    error = err.localizedMessage ?: "تعذر فتح أو تحميل الفصل."
                )
            }
        }
    }

    fun addManualSource(
        name: String,
        url: String,
        language: String,
        type: String,
        allowOffline: Boolean
    ): Result<Unit> {
        val cleanName = name.trim()
        val cleanUrl = url.trim()
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("يرجى كتابة اسم المصدر."))
        if (!cleanUrl.startsWith("https://")) {
            return Result.failure(IllegalArgumentException("يجب أن يبدأ الرابط بـ https:// لحماية المستخدم."))
        }
        val source = ExternalSourceEntity(
            id = "custom_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            baseUrl = cleanUrl,
            language = language,
            type = type,
            description = "مصدر تمت إضافته يدويًا من قبل المستخدم.",
            isBuiltIn = false,
            isEnabled = true,
            supportsOfflineDownload = allowOffline && type != ExternalSourceEntity.TYPE_WEBVIEW,
            termsNote = "مسؤولية المستخدم التأكد من توافق المصدر مع شروط الاستخدام وحقوق النشر."
        )
        viewModelScope.launch {
            container.repository.addCustomSource(source)
        }
        return Result.success(Unit)
    }

    fun toggleSourceEnabled(source: ExternalSourceEntity) {
        viewModelScope.launch {
            container.repository.setSourceEnabled(source.id, !source.isEnabled)
        }
    }

    fun deleteCustomSource(sourceId: String) {
        viewModelScope.launch {
            container.repository.deleteCustomSource(sourceId)
            if (_activeSource.value?.id == sourceId) _activeSource.value = null
        }
    }
}
