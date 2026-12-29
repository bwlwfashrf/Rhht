package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.core.AppPreferences
import com.example.core.BubbleDisplayMode
import com.example.core.ReadingMode
import com.example.data.local.ChapterEntity
import com.example.data.local.PageEntity
import com.example.data.translation.ChapterTranslationProgress
import com.example.data.translation.SpeechBubble
import com.example.data.translation.SpeechBubbleCodec
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    seriesId: String,
    chapter: ChapterEntity?,
    pages: List<PageEntity>,
    preferences: AppPreferences,
    translationProgress: ChapterTranslationProgress,
    onBack: () -> Unit,
    onRecordPage: (Int) -> Unit,
    onTranslateChapter: () -> Unit,
    onCancelTranslation: () -> Unit,
    onTranslatePage: (PageEntity) -> Unit,
    onUpdateBubble: (PageEntity, String, String) -> Unit,
    onUpdatePreferences: ((AppPreferences) -> AppPreferences) -> Unit,
    onRequestNextChapter: () -> Unit,
    onExportCbz: () -> Unit
) {
    BackHandler(onBack = onBack)

    var showHud by remember { mutableStateOf(true) }
    var showControlsSheet by remember { mutableStateOf(false) }
    var editingBubble by remember { mutableStateOf<Pair<PageEntity, SpeechBubble>?>(null) }
    var currentPageIndex by remember(chapter?.id) { mutableIntStateOf(chapter?.lastReadPage ?: 0) }
    val scope = rememberCoroutineScope()

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (chapter?.lastReadPage ?: 0).coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = (chapter?.lastReadPage ?: 0).coerceIn(0, (pages.size - 1).coerceAtLeast(0)),
        pageCount = { pages.size.coerceAtLeast(1) }
    )

    // Track current visible page for Vertical Webtoon mode
    val visibleVerticalIndex by remember {
        derivedStateOf { listState.firstVisibleItemIndex }
    }

    LaunchedEffect(visibleVerticalIndex, preferences.readingMode) {
        if (preferences.readingMode == ReadingMode.VERTICAL_WEBTOON && pages.isNotEmpty()) {
            val safe = visibleVerticalIndex.coerceIn(0, pages.lastIndex)
            if (safe != currentPageIndex) {
                currentPageIndex = safe
                onRecordPage(safe)
            }
        }
    }

    LaunchedEffect(pagerState.currentPage, preferences.readingMode) {
        if (preferences.readingMode != ReadingMode.VERTICAL_WEBTOON && pages.isNotEmpty()) {
            val safe = pagerState.currentPage.coerceIn(0, pages.lastIndex)
            if (safe != currentPageIndex) {
                currentPageIndex = safe
                onRecordPage(safe)
            }
        }
    }

    // Auto-advance timer
    LaunchedEffect(preferences.autoAdvanceEnabled, preferences.autoAdvanceSeconds, currentPageIndex, pages.size, preferences.readingMode) {
        if (!preferences.autoAdvanceEnabled || pages.isEmpty()) return@LaunchedEffect
        delay(preferences.autoAdvanceSeconds * 1000L)
        if (currentPageIndex + 1 < pages.size) {
            val next = currentPageIndex + 1
            if (preferences.readingMode == ReadingMode.VERTICAL_WEBTOON) {
                listState.animateScrollToItem(next)
            } else {
                pagerState.animateScrollToPage(next)
            }
        } else if (preferences.autoNextChapter) {
            onRequestNextChapter()
        } else {
            onUpdatePreferences { it.copy(autoAdvanceEnabled = false) }
        }
    }

    val isTranslatingThisChapter = translationProgress.isRunning &&
        translationProgress.activeChapterId == chapter?.id

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF07080A))
    ) {
        if (pages.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Text("جارٍ تجهيز صفحات الفصل...", color = Color.White)
                }
            }
        } else {
            when (preferences.readingMode) {
                ReadingMode.VERTICAL_WEBTOON -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = { showHud = !showHud })
                            },
                        contentPadding = PaddingValues(bottom = 84.dp)
                    ) {
                        itemsIndexed(pages, key = { _, p -> p.id }) { idx, page ->
                            ComicPageWithBubbles(
                                page = page,
                                displayMode = preferences.bubbleDisplayMode,
                                fontScale = preferences.bubbleFontScale,
                                lowRamMode = preferences.lowRamMode,
                                onBubbleTap = { bubble -> editingBubble = page to bubble },
                                onRetryTranslate = { onTranslatePage(page) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (idx == pages.lastIndex) {
                                EndOfChapterFooter(
                                    onNextChapter = onRequestNextChapter,
                                    onTranslateAll = onTranslateChapter
                                )
                            }
                        }
                    }
                }
                ReadingMode.MANGA_RTL, ReadingMode.MANHWA_LTR -> {
                    val dir = if (preferences.readingMode == ReadingMode.MANGA_RTL) {
                        LayoutDirection.Rtl
                    } else {
                        LayoutDirection.Ltr
                    }
                    CompositionLocalProvider(LocalLayoutDirection provides dir) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures(onTap = { showHud = !showHud })
                                }
                        ) { pageIdx ->
                            val page = pages[pageIdx]
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                ComicPageWithBubbles(
                                    page = page,
                                    displayMode = preferences.bubbleDisplayMode,
                                    fontScale = preferences.bubbleFontScale,
                                    lowRamMode = preferences.lowRamMode,
                                    onBubbleTap = { bubble -> editingBubble = page to bubble },
                                    onRetryTranslate = { onTranslatePage(page) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }

        // OLED night dim overlay
        if (preferences.nightDimPercent > 0) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = preferences.nightDimPercent / 100f))
            )
        }

        // Top HUD Bar
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = Color(0xFF0D1015).copy(alpha = 0.90f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.testTag("reader_back_button")) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Color.White)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = chapter?.title ?: "القارئ",
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "صفحة ${currentPageIndex + 1} من ${pages.size.coerceAtLeast(1)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.72f)
                            )
                        }
                        IconButton(onClick = onExportCbz, modifier = Modifier.testTag("reader_export_cbz")) {
                            Icon(Icons.Filled.SaveAlt, contentDescription = "تصدير الفصل المترجم", tint = Color.White)
                        }
                        IconButton(onClick = { showControlsSheet = true }, modifier = Modifier.testTag("reader_controls_btn")) {
                            Icon(Icons.Filled.Tune, contentDescription = "إعدادات القراءة", tint = Color.White)
                        }
                    }

                    // Active translation progress bar
                    if (isTranslatingThisChapter || (!translationProgress.lastError.isNullOrBlank() && translationProgress.activeChapterId == chapter?.id)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = translationProgress.lastError ?: translationProgress.statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (!translationProgress.lastError.isNullOrBlank() && !isTranslatingThisChapter) {
                                        Color(0xFFFF8A80)
                                    } else {
                                        MaterialTheme.colorScheme.secondary
                                    },
                                    maxLines = 2,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isTranslatingThisChapter) {
                                    TextButton(onClick = onCancelTranslation) {
                                        Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("إيقاف")
                                    }
                                }
                            }
                            if (isTranslatingThisChapter && translationProgress.totalPages > 0) {
                                LinearProgressIndicator(
                                    progress = {
                                        translationProgress.completedPages.toFloat() / translationProgress.totalPages.toFloat()
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom HUD Controls
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = Color(0xFF0D1015).copy(alpha = 0.92f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Quick mode chips
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BubbleDisplayMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preferences.bubbleDisplayMode == mode,
                                onClick = {
                                    onUpdatePreferences { it.copy(bubbleDisplayMode = mode) }
                                },
                                label = { Text(mode.labelAr, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = {
                                if (isTranslatingThisChapter) onCancelTranslation() else onTranslateChapter()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reader_translate_chapter_btn")
                        ) {
                            Icon(
                                imageVector = if (isTranslatingThisChapter) Icons.Filled.Stop else Icons.Filled.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (isTranslatingThisChapter) "إيقاف الترجمة" else "ترجمة الفصل كاملًا")
                        }
                        OutlinedButton(
                            onClick = {
                                onUpdatePreferences { it.copy(autoAdvanceEnabled = !it.autoAdvanceEnabled) }
                            },
                            modifier = Modifier.testTag("reader_auto_advance_btn")
                        ) {
                            Icon(
                                imageVector = if (preferences.autoAdvanceEnabled) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = "الانتقال التلقائي",
                                tint = if (preferences.autoAdvanceEnabled) MaterialTheme.colorScheme.secondary else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (preferences.autoAdvanceEnabled) "${preferences.autoAdvanceSeconds}ث" else "تلقائي",
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }

    // Bubble Edit Dialog
    editingBubble?.let { (page, bubble) ->
        var editedText by remember(bubble.id) { mutableStateOf(bubble.arabicText) }
        AlertDialog(
            onDismissRequest = { editingBubble = null },
            title = { Text("تعديل نص الفقاعة") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (bubble.originalText.isNotBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("النص الأصلي:", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(bubble.originalText, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = editedText,
                        onValueChange = { editedText = it },
                        label = { Text("الترجمة العربية") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onUpdateBubble(page, bubble.id, editedText)
                    editingBubble = null
                }) { Text("حفظ") }
            },
            dismissButton = {
                TextButton(onClick = { editingBubble = null }) { Text("إلغاء") }
            }
        )
    }

    // Reader Controls Bottom Sheet
    if (showControlsSheet) {
        ModalBottomSheet(onDismissRequest = { showControlsSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("إعدادات القارئ السريعة", style = MaterialTheme.typography.titleLarge)

                Text("اتجاه وطريقة القراءة", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ReadingMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.readingMode == mode,
                            onClick = { onUpdatePreferences { it.copy(readingMode = mode) } },
                            label = { Text(mode.labelAr, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Column {
                    Text(
                        "مدة الانتقال التلقائي للصفحة: ${preferences.autoAdvanceSeconds} ثوانٍ",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = preferences.autoAdvanceSeconds.toFloat(),
                        onValueChange = { sec ->
                            onUpdatePreferences { it.copy(autoAdvanceSeconds = sec.roundToInt()) }
                        },
                        valueRange = 2f..20f
                    )
                }

                Column {
                    Text(
                        "حجم خط الترجمة داخل الفقاعات: ${(preferences.bubbleFontScale * 100).roundToInt()}%",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = preferences.bubbleFontScale,
                        onValueChange = { scale ->
                            onUpdatePreferences { it.copy(bubbleFontScale = scale) }
                        },
                        valueRange = 0.75f..1.45f
                    )
                }

                Column {
                    Text(
                        "خفت الإضاءة للقراءة الليلية: ${preferences.nightDimPercent}%",
                        style = MaterialTheme.typography.titleSmall
                    )
                    Slider(
                        value = preferences.nightDimPercent.toFloat(),
                        onValueChange = { dim ->
                            onUpdatePreferences { it.copy(nightDimPercent = dim.roundToInt()) }
                        },
                        valueRange = 0f..60f
                    )
                }

                Button(
                    onClick = {
                        showControlsSheet = false
                        val target = pages.getOrNull(currentPageIndex)
                        if (target != null) {
                            scope.launch { onTranslatePage(target) }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("إعادة ترجمة الصفحة الحالية")
                }

                Spacer(Modifier.height(10.dp))
            }
        }
    }
}

@Composable
private fun ComicPageWithBubbles(
    page: PageEntity,
    displayMode: BubbleDisplayMode,
    fontScale: Float,
    lowRamMode: Boolean,
    onBubbleTap: (SpeechBubble) -> Unit,
    onRetryTranslate: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bubbles = remember(page.bubblesJson) { SpeechBubbleCodec.decode(page.bubblesJson) }
    val aspect = remember(page.width, page.height) {
        if (page.width > 0 && page.height > 0) {
            (page.width.toFloat() / page.height.toFloat()).coerceIn(0.28f, 2.2f)
        } else {
            0.70f
        }
    }

    val imageModel: Any? = when {
        page.imagePath.isNotBlank() && File(page.imagePath).exists() -> File(page.imagePath)
        page.remoteImageUrl.isNotBlank() -> page.remoteImageUrl
        else -> null
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .background(Color(0xFF111419))
    ) {
        val density = LocalDensity.current
        val boxWidthPx = with(density) { maxWidth.toPx() }
        val boxHeightPx = with(density) { maxHeight.toPx() }

        AsyncImage(
            model = imageModel,
            contentDescription = "صفحة ${page.pageIndex + 1}",
            contentScale = ContentScale.FillBounds,
            filterQuality = if (lowRamMode) FilterQuality.Low else FilterQuality.Medium,
            modifier = Modifier.fillMaxSize()
        )

        // Overlay or replace Arabic speech bubbles
        if (displayMode != BubbleDisplayMode.ORIGINAL && bubbles.isNotEmpty()) {
            bubbles.forEach { bubble ->
                val leftPx = (bubble.xMin / 1000f) * boxWidthPx
                val topPx = (bubble.yMin / 1000f) * boxHeightPx
                val widthPx = ((bubble.xMax - bubble.xMin) / 1000f) * boxWidthPx
                val heightPx = ((bubble.yMax - bubble.yMin) / 1000f) * boxHeightPx
                val wDp = with(density) { widthPx.toDp() }.coerceAtLeast(24.dp)
                val hDp = with(density) { heightPx.toDp() }.coerceAtLeast(18.dp)

                val bgBase = remember(bubble.backgroundHex) { parseComposeColor(bubble.backgroundHex, Color.White) }
                val fgBase = remember(bubble.textHex) { parseComposeColor(bubble.textHex, Color(0xFF111111)) }

                val fillColor = when (displayMode) {
                    BubbleDisplayMode.REPLACE -> if (bubble.isSfx) bgBase.copy(alpha = 0.88f) else bgBase
                    BubbleDisplayMode.OVERLAY -> Color(0xFF0E1218).copy(alpha = 0.78f)
                    BubbleDisplayMode.ORIGINAL -> Color.Transparent
                }
                val textColor = when (displayMode) {
                    BubbleDisplayMode.REPLACE -> fgBase
                    BubbleDisplayMode.OVERLAY -> Color.White
                    BubbleDisplayMode.ORIGINAL -> Color.Transparent
                }

                // Auto-fit font size based on bubble area & text length
                val estFontSp = remember(widthPx, heightPx, bubble.arabicText.length, fontScale) {
                    val area = (wDp.value * hDp.value).coerceAtLeast(400f)
                    val chars = bubble.arabicText.length.coerceAtLeast(4)
                    val base = kotlin.math.sqrt(area / chars) * 0.62f * fontScale
                    base.coerceIn(8.5f, 18f).sp
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(leftPx.roundToInt(), topPx.roundToInt()) }
                        .size(width = wDp, height = hDp)
                        .clip(RoundedCornerShape(if (bubble.isSfx) 6.dp else 14.dp))
                        .background(fillColor)
                        .then(
                            if (displayMode == BubbleDisplayMode.OVERLAY) {
                                Modifier.border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                            } else Modifier
                        )
                        .clickable { onBubbleTap(bubble) }
                        .padding(horizontal = 3.dp, vertical = 2.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = bubble.arabicText,
                        color = textColor,
                        fontSize = estFontSp,
                        lineHeight = estFontSp * 1.18f,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Page status chip (translating / failed)
        when (page.translationStatus) {
            PageEntity.STATUS_TRANSLATING -> {
                Surface(
                    color = Color.Black.copy(alpha = 0.78f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Text("جارٍ ترجمة الصفحة...", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            PageEntity.STATUS_FAILED -> {
                Surface(
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.90f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                        .clickable(onClick = onRetryTranslate)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Text("أعد المحاولة", color = Color.White, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun EndOfChapterFooter(
    onNextChapter: () -> Unit,
    onTranslateAll: () -> Unit
) {
    Surface(
        color = Color(0xFF14181F),
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("انتهى الفصل", style = MaterialTheme.typography.titleLarge, color = Color.White)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onNextChapter) {
                    Icon(Icons.Filled.FastForward, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("الفصل التالي")
                }
                OutlinedButton(onClick = onTranslateAll) {
                    Icon(Icons.Filled.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("ترجمة الكل", color = Color.White)
                }
            }
        }
    }
}

private fun parseComposeColor(hex: String, fallback: Color): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)
