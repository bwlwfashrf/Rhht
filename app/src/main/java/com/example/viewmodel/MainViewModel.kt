package com.example.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.AppContainer
import com.example.core.AppPreferences
import com.example.data.local.ChapterEntity
import com.example.data.local.GgufModelEntity
import com.example.data.local.ReadingHistoryEntity
import com.example.data.local.SeriesEntity
import com.example.data.translation.BubbleRenderer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryFilter(val labelAr: String) {
    ALL("الكل"),
    LOCAL("ملفات محلية"),
    WEB("مصادر الويب"),
    FAVORITES("المفضلة")
}

data class ImportUiState(
    val isImporting: Boolean = false,
    val message: String = "",
    val error: String? = null
)

class MainViewModel(
    private val container: AppContainer
) : ViewModel() {

    val preferences: StateFlow<AppPreferences> = container.preferencesStore.state

    val allSeries: StateFlow<List<SeriesEntity>> = container.repository.allSeries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favorites: StateFlow<List<SeriesEntity>> = container.repository.favorites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val translatedChapters: StateFlow<List<ChapterEntity>> = container.repository.translatedChapters
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<ReadingHistoryEntity>> = container.repository.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val ggufModels: StateFlow<List<GgufModelEntity>> = container.repository.ggufModels
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _selectedFilter = MutableStateFlow(LibraryFilter.ALL)
    val selectedFilter: StateFlow<LibraryFilter> = _selectedFilter.asStateFlow()

    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState.asStateFlow()

    private val _cacheSizeBytes = MutableStateFlow(0L)
    val cacheSizeBytes: StateFlow<Long> = _cacheSizeBytes.asStateFlow()

    init {
        viewModelScope.launch {
            container.repository.seedBuiltInSources()
            refreshCacheSize()
        }
    }

    fun setFilter(filter: LibraryFilter) {
        _selectedFilter.value = filter
    }

    fun updatePreferences(transform: (AppPreferences) -> AppPreferences) {
        container.preferencesStore.update(transform)
    }

    fun toggleFavorite(series: SeriesEntity) {
        viewModelScope.launch {
            container.repository.setFavorite(series.id, !series.isFavorite)
        }
    }

    fun deleteSeries(seriesId: String) {
        viewModelScope.launch {
            container.repository.deleteSeries(seriesId)
            refreshCacheSize()
        }
    }

    fun deleteChapter(chapterId: String) {
        viewModelScope.launch {
            container.repository.deleteChapter(chapterId)
            refreshCacheSize()
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            container.repository.clearHistory()
        }
    }

    fun importComicUri(uri: Uri, onImportedOpenSeries: (String) -> Unit = {}) {
        viewModelScope.launch {
            _importState.value = ImportUiState(isImporting = true, message = "جارٍ بدء الاستيراد...")
            runCatching {
                val result = container.fileImporter.importDocument(
                    uri = uri,
                    lowRamMode = preferences.value.lowRamMode,
                    onProgress = { msg ->
                        _importState.value = ImportUiState(isImporting = true, message = msg)
                    }
                )
                container.repository.upsertSeries(result.series)
                container.repository.upsertChapter(result.chapter)
                container.repository.upsertPages(result.pages)
                refreshCacheSize()
                result
            }.onSuccess { result ->
                _importState.value = ImportUiState(
                    isImporting = false,
                    message = "تم استيراد ${result.series.title} (${result.pages.size} صفحة)"
                )
                onImportedOpenSeries(result.series.id)
            }.onFailure { err ->
                _importState.value = ImportUiState(
                    isImporting = false,
                    error = err.localizedMessage ?: "فشل استيراد الملف."
                )
            }
        }
    }

    fun importGgufUri(uri: Uri) {
        viewModelScope.launch {
            _importState.value = ImportUiState(isImporting = true, message = "جارٍ فحص ملف GGUF...")
            runCatching {
                val model = container.fileImporter.inspectAndImportGguf(
                    uri = uri,
                    onProgress = { msg ->
                        _importState.value = ImportUiState(isImporting = true, message = msg)
                    }
                )
                container.repository.upsertGgufModel(model)
                model
            }.onSuccess { model ->
                _importState.value = ImportUiState(
                    isImporting = false,
                    message = "تم التحقق من النموذج ${model.name} (GGUF v${model.ggufVersion})"
                )
            }.onFailure { err ->
                _importState.value = ImportUiState(
                    isImporting = false,
                    error = err.localizedMessage ?: "فشل فحص ملف GGUF."
                )
            }
        }
    }

    fun activateGgufModel(modelId: String) {
        viewModelScope.launch {
            container.repository.activateGgufModel(modelId)
        }
    }

    fun deleteGgufModel(model: GgufModelEntity) {
        viewModelScope.launch {
            container.repository.deleteGgufModel(model)
        }
    }

    fun exportChapterAsCbz(context: Context, chapterId: String, destUri: Uri) {
        viewModelScope.launch {
            _importState.value = ImportUiState(isImporting = true, message = "جارٍ تصدير الفصل المترجم...")
            runCatching {
                val pages = container.repository.getPages(chapterId)
                BubbleRenderer.exportChapterToCbz(
                    context = context,
                    destUri = destUri,
                    pages = pages,
                    fontScale = preferences.value.bubbleFontScale
                ) { done, total ->
                    _importState.value = ImportUiState(
                        isImporting = true,
                        message = "جارٍ تصدير الصفحة $done من $total..."
                    )
                }
            }.onSuccess {
                _importState.value = ImportUiState(
                    isImporting = false,
                    message = "تم حفظ ملف CBZ المترجم بنجاح."
                )
            }.onFailure { err ->
                _importState.value = ImportUiState(
                    isImporting = false,
                    error = err.localizedMessage ?: "تعذر تصدير الفصل."
                )
            }
        }
    }

    fun clearImportBanner() {
        _importState.value = ImportUiState()
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            _cacheSizeBytes.value = container.repository.getCacheSizeBytes()
        }
    }

    fun clearTempCache() {
        viewModelScope.launch {
            container.repository.clearTemporaryCache()
            refreshCacheSize()
        }
    }

    fun observeSeries(seriesId: String) = container.repository.observeSeriesById(seriesId)
    fun observeChapters(seriesId: String) = container.repository.observeChapters(seriesId)
}
