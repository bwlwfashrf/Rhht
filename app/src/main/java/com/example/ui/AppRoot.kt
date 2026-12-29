package com.example.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.LibraryBooks
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.HistoryFavoritesScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.MangaDetailScreen
import com.example.ui.screens.ReaderScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SourcesScreen
import com.example.ui.screens.WebReaderScreen
import com.example.viewmodel.MainViewModel
import com.example.viewmodel.ReaderViewModel
import com.example.viewmodel.SourcesViewModel
import kotlinx.coroutines.launch

enum class RootTab(val labelAr: String) {
    LIBRARY("المكتبة"),
    SOURCES("المصادر"),
    HISTORY("المحفوظات"),
    SETTINGS("الإعدادات")
}

sealed interface AppScreen {
    data object Tabs : AppScreen
    data class SeriesDetail(val seriesId: String) : AppScreen
    data class Reader(val seriesId: String, val chapterId: String) : AppScreen
    data class WebReader(val title: String, val url: String) : AppScreen
}

@Composable
fun AppRoot(
    mainViewModel: MainViewModel,
    sourcesViewModel: SourcesViewModel,
    readerViewModel: ReaderViewModel,
    useNavigationRail: Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableStateOf(RootTab.LIBRARY) }
    var currentScreen by remember { mutableStateOf<AppScreen>(AppScreen.Tabs) }
    var exportTargetChapterId by remember { mutableStateOf<String?>(null) }

    val preferences by mainViewModel.preferences.collectAsStateWithLifecycle()
    val seriesList by mainViewModel.allSeries.collectAsStateWithLifecycle()
    val favorites by mainViewModel.favorites.collectAsStateWithLifecycle()
    val history by mainViewModel.history.collectAsStateWithLifecycle()
    val translatedChapters by mainViewModel.translatedChapters.collectAsStateWithLifecycle()
    val selectedFilter by mainViewModel.selectedFilter.collectAsStateWithLifecycle()
    val importState by mainViewModel.importState.collectAsStateWithLifecycle()
    val ggufModels by mainViewModel.ggufModels.collectAsStateWithLifecycle()
    val cacheSizeBytes by mainViewModel.cacheSizeBytes.collectAsStateWithLifecycle()

    // Zero-permission SAF Document Pickers
    val comicPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            mainViewModel.importComicUri(uri) { seriesId ->
                currentScreen = AppScreen.SeriesDetail(seriesId)
            }
        }
    }

    val ggufPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            mainViewModel.importGgufUri(uri)
        }
    }

    val cbzExporter = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/vnd.comicbook+zip")
    ) { destUri: Uri? ->
        val targetId = exportTargetChapterId
        if (destUri != null && targetId != null) {
            mainViewModel.exportChapterAsCbz(context, targetId, destUri)
        }
        exportTargetChapterId = null
    }

    val launchComicImport = {
        comicPicker.launch(
            arrayOf(
                "application/zip",
                "application/x-cbz",
                "application/vnd.comicbook+zip",
                "application/pdf",
                "application/epub+zip",
                "application/octet-stream",
                "*/*"
            )
        )
    }

    when (val screen = currentScreen) {
        is AppScreen.SeriesDetail -> {
            val series by remember(screen.seriesId) { mainViewModel.observeSeries(screen.seriesId) }
                .collectAsStateWithLifecycle(initialValue = null)
            val chapters by remember(screen.seriesId) { mainViewModel.observeChapters(screen.seriesId) }
                .collectAsStateWithLifecycle(initialValue = emptyList())

            MangaDetailScreen(
                series = series,
                chapters = chapters,
                onBack = { currentScreen = AppScreen.Tabs },
                onToggleFavorite = { mainViewModel.toggleFavorite(it) },
                onDeleteSeries = { mainViewModel.deleteSeries(it.id) },
                onOpenChapter = { chapter ->
                    currentScreen = AppScreen.Reader(screen.seriesId, chapter.id)
                },
                onExportChapterCbz = { chapter ->
                    exportTargetChapterId = chapter.id
                    cbzExporter.launch("${chapter.title.replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")}_ar.cbz")
                }
            )
        }

        is AppScreen.Reader -> {
            val chapter by remember(screen.chapterId) { readerViewModel.observeChapter(screen.chapterId) }
                .collectAsStateWithLifecycle(initialValue = null)
            val pages by remember(screen.chapterId) { readerViewModel.observePages(screen.chapterId) }
                .collectAsStateWithLifecycle(initialValue = emptyList())
            val translationProgress by readerViewModel.translationProgress.collectAsStateWithLifecycle()

            ReaderScreen(
                seriesId = screen.seriesId,
                chapter = chapter,
                pages = pages,
                preferences = preferences,
                translationProgress = translationProgress,
                onBack = { currentScreen = AppScreen.SeriesDetail(screen.seriesId) },
                onRecordPage = { pageIdx ->
                    readerViewModel.recordPageRead(screen.seriesId, screen.chapterId, pageIdx)
                },
                onTranslateChapter = {
                    readerViewModel.translateWholeChapter(screen.chapterId)
                },
                onCancelTranslation = { readerViewModel.cancelTranslation() },
                onTranslatePage = { page -> readerViewModel.translateSinglePage(page) },
                onUpdateBubble = { page, bubbleId, text ->
                    readerViewModel.updateBubbleTranslation(page, bubbleId, text)
                },
                onUpdatePreferences = { mainViewModel.updatePreferences(it) },
                onRequestNextChapter = {
                    scope.launch {
                        val next = readerViewModel.getNextChapter(screen.seriesId, screen.chapterId)
                        if (next != null) {
                            currentScreen = AppScreen.Reader(screen.seriesId, next.id)
                        }
                    }
                },
                onExportCbz = {
                    exportTargetChapterId = screen.chapterId
                    val safeTitle = (chapter?.title ?: "manga").replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")
                    cbzExporter.launch("${safeTitle}_ar.cbz")
                }
            )
        }

        is AppScreen.WebReader -> {
            val webTranslation by readerViewModel.webTranslation.collectAsStateWithLifecycle()
            WebReaderScreen(
                title = screen.title,
                initialUrl = screen.url,
                nightDimPercent = preferences.nightDimPercent,
                translationState = webTranslation,
                onTranslateCapturedBitmap = { bmp ->
                    readerViewModel.translateCapturedWebPage(context, bmp)
                },
                onDismissOverlay = { readerViewModel.dismissWebTranslation() },
                onBack = {
                    readerViewModel.dismissWebTranslation()
                    currentScreen = AppScreen.Tabs
                }
            )
        }

        AppScreen.Tabs -> {
            val sources by sourcesViewModel.sources.collectAsStateWithLifecycle()
            val activeSource by sourcesViewModel.activeSource.collectAsStateWithLifecycle()
            val query by sourcesViewModel.query.collectAsStateWithLifecycle()
            val selectedGenre by sourcesViewModel.selectedGenre.collectAsStateWithLifecycle()
            val searchState by sourcesViewModel.searchState.collectAsStateWithLifecycle()
            val remoteDetail by sourcesViewModel.remoteDetail.collectAsStateWithLifecycle()

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                floatingActionButton = {
                    if (currentTab == RootTab.LIBRARY) {
                        FloatingActionButton(
                            onClick = launchComicImport,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.testTag("fab_import_comic")
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = "استيراد ملف")
                        }
                    }
                },
                bottomBar = {
                    if (!useNavigationRail) {
                        NavigationBar(windowInsets = WindowInsets.navigationBars) {
                            RootTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tabIcon(tab, selected), contentDescription = tab.labelAr) },
                                    label = { Text(tab.labelAr) },
                                    modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                                )
                            }
                        }
                    }
                }
            ) { padding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                ) {
                    if (useNavigationRail) {
                        NavigationRail {
                            RootTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = { Icon(tabIcon(tab, selected), contentDescription = tab.labelAr) },
                                    label = { Text(tab.labelAr) }
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        when (currentTab) {
                            RootTab.LIBRARY -> LibraryScreen(
                                seriesList = seriesList,
                                selectedFilter = selectedFilter,
                                translatedCount = translatedChapters.size,
                                importState = importState,
                                onSelectFilter = { mainViewModel.setFilter(it) },
                                onImportClick = launchComicImport,
                                onBrowseSourcesClick = { currentTab = RootTab.SOURCES },
                                onOpenSeries = { s -> currentScreen = AppScreen.SeriesDetail(s.id) },
                                onToggleFavorite = { mainViewModel.toggleFavorite(it) },
                                onDismissImportBanner = { mainViewModel.clearImportBanner() }
                            )

                            RootTab.SOURCES -> SourcesScreen(
                                sources = sources,
                                activeSource = activeSource,
                                query = query,
                                selectedGenre = selectedGenre,
                                searchState = searchState,
                                remoteDetail = remoteDetail,
                                onSelectSource = { sourcesViewModel.selectSource(it) },
                                onOpenWebSource = { t, url ->
                                    currentScreen = AppScreen.WebReader(t, url)
                                },
                                onQueryChange = { sourcesViewModel.updateQuery(it) },
                                onSelectGenre = { sourcesViewModel.selectGenre(it) },
                                onSearch = { sourcesViewModel.triggerSearch() },
                                onOpenRemoteManga = { src, item ->
                                    sourcesViewModel.openRemoteManga(src, item)
                                },
                                onDismissRemoteDetail = { sourcesViewModel.closeRemoteDetail() },
                                onOpenOrDownloadChapter = { ch, offline ->
                                    sourcesViewModel.openOrDownloadChapter(ch, offline) { sId, chId ->
                                        sourcesViewModel.closeRemoteDetail()
                                        currentScreen = AppScreen.Reader(sId, chId)
                                    }
                                },
                                onAddManualSource = { name, url, lang, type, offline ->
                                    sourcesViewModel.addManualSource(name, url, lang, type, offline)
                                },
                                onDeleteCustomSource = { sourcesViewModel.deleteCustomSource(it) }
                            )

                            RootTab.HISTORY -> HistoryFavoritesScreen(
                                favorites = favorites,
                                history = history,
                                translatedChapters = translatedChapters,
                                onOpenSeries = { sId -> currentScreen = AppScreen.SeriesDetail(sId) },
                                onResumeChapter = { sId, chId -> currentScreen = AppScreen.Reader(sId, chId) },
                                onClearHistory = { mainViewModel.clearHistory() }
                            )

                            RootTab.SETTINGS -> SettingsScreen(
                                preferences = preferences,
                                ggufModels = ggufModels,
                                cacheSizeBytes = cacheSizeBytes,
                                onUpdatePreferences = { mainViewModel.updatePreferences(it) },
                                onImportGgufClick = { ggufPicker.launch(arrayOf("*/*")) },
                                onActivateGguf = { mainViewModel.activateGgufModel(it) },
                                onDeleteGguf = { mainViewModel.deleteGgufModel(it) },
                                onClearCache = { mainViewModel.clearTempCache() }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: RootTab, selected: Boolean) = when (tab) {
    RootTab.LIBRARY -> if (selected) Icons.Filled.LibraryBooks else Icons.Outlined.LibraryBooks
    RootTab.SOURCES -> if (selected) Icons.Filled.Public else Icons.Outlined.Public
    RootTab.HISTORY -> if (selected) Icons.Filled.Bookmarks else Icons.Outlined.Bookmarks
    RootTab.SETTINGS -> if (selected) Icons.Filled.Settings else Icons.Outlined.Settings
}
