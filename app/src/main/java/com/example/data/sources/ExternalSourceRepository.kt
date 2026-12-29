package com.example.data.sources

import android.content.Context
import android.util.Xml
import com.example.data.importer.ComicFileImporter
import com.example.data.local.ChapterEntity
import com.example.data.local.ExternalSourceEntity
import com.example.data.local.MangaRepository
import com.example.data.local.PageEntity
import com.example.data.local.SeriesEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

class ExternalSourceRepository(
    private val context: Context,
    private val repository: MangaRepository,
    private val importer: ComicFileImporter,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
) {
    private val userAgent = "TarjumanMangaReader/1.0 (OpenSource Android Reader)"

    suspend fun searchSource(
        source: ExternalSourceEntity,
        query: String,
        genre: RemoteGenreOption
    ): List<RemoteMangaItem> = withContext(Dispatchers.IO) {
        when (source.type) {
            ExternalSourceEntity.TYPE_MANGADEX_API -> searchMangaDex(source, query, genre)
            ExternalSourceEntity.TYPE_OPDS -> fetchOpdsCatalog(source, query)
            ExternalSourceEntity.TYPE_JSON_CUSTOM -> fetchCustomJsonCatalog(source, query)
            else -> emptyList()
        }
    }

    suspend fun fetchChaptersForManga(
        source: ExternalSourceEntity,
        manga: RemoteMangaItem,
        preferredLangs: List<String> = listOf("ar", "en")
    ): List<RemoteChapterItem> = withContext(Dispatchers.IO) {
        when (source.type) {
            ExternalSourceEntity.TYPE_MANGADEX_API -> fetchMangaDexChapters(source, manga.id, preferredLangs)
            ExternalSourceEntity.TYPE_OPDS -> {
                if (manga.acquisitionUrl.isNotBlank()) {
                    listOf(
                        RemoteChapterItem(
                            id = manga.id,
                            mangaId = manga.id,
                            sourceId = source.id,
                            title = manga.title,
                            chapterNumber = 1f,
                            language = manga.language,
                            externalUrl = manga.acquisitionUrl
                        )
                    )
                } else {
                    emptyList()
                }
            }
            else -> emptyList()
        }
    }

    /**
     * Fetches page URLs for a MangaDex chapter and creates/updates the local Series + Chapter + Page entries
     * so the user can read right inside the app, translate bubbles, and optionally download for offline reading.
     */
    suspend fun prepareAndSaveChapter(
        source: ExternalSourceEntity,
        manga: RemoteMangaItem,
        remoteChapter: RemoteChapterItem,
        downloadOffline: Boolean,
        lowRamMode: Boolean,
        onProgress: (String) -> Unit = {}
    ): String = withContext(Dispatchers.IO) {
        val localSeriesId = "ext_${source.id}_${manga.id}"
        val existingSeries = repository.getSeries(localSeriesId)
        val series = existingSeries ?: SeriesEntity(
            id = localSeriesId,
            title = manga.title,
            author = manga.author,
            description = manga.description,
            genres = manga.genres.joinToString(" • "),
            sourceType = if (source.type == ExternalSourceEntity.TYPE_OPDS) {
                SeriesEntity.SOURCE_OPDS
            } else {
                SeriesEntity.SOURCE_WEB_API
            },
            sourceId = source.id,
            remoteUrl = manga.webUrl,
            coverPath = manga.coverUrl,
            language = manga.language,
            totalChapters = 1
        )
        repository.upsertSeries(series)

        if (source.type == ExternalSourceEntity.TYPE_OPDS && remoteChapter.externalUrl.isNotBlank()) {
            onProgress("جارٍ تحميل ملف OPDS...")
            val tempFile = File(context.cacheDir, "opds_${System.currentTimeMillis()}.cbz")
            try {
                val req = Request.Builder()
                    .url(remoteChapter.externalUrl)
                    .header("User-Agent", userAgent)
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("تعذر تحميل الملف (${resp.code}).")
                    }
                    FileOutputStream(tempFile).use { out ->
                        resp.body?.byteStream()?.copyTo(out)
                    }
                }
                val imported = importer.importDocument(
                    uri = android.net.Uri.fromFile(tempFile),
                    lowRamMode = lowRamMode,
                    onProgress = onProgress
                )
                val chapterId = "extch_${source.id}_${remoteChapter.id}"
                val patchedChapter = imported.chapter.copy(
                    id = chapterId,
                    seriesId = localSeriesId,
                    title = remoteChapter.title.ifBlank { imported.chapter.title },
                    remoteUrl = remoteChapter.externalUrl
                )
                val patchedPages = imported.pages.map { p ->
                    p.copy(id = "${chapterId}_p_${p.pageIndex}", chapterId = chapterId)
                }
                repository.upsertChapter(patchedChapter)
                repository.upsertPages(patchedPages)
                return@withContext chapterId
            } finally {
                runCatching { tempFile.delete() }
            }
        }

        // MangaDex At-Home API
        onProgress("جارٍ جلب صفحات الفصل من MangaDex...")
        val pageUrls = fetchMangaDexPageUrls(remoteChapter.id, dataSaver = lowRamMode)
        if (pageUrls.isEmpty()) {
            throw IllegalStateException("هذا الفصل غير متاح للقراءة المباشرة أو يُعرض عبر موقع خارجي.")
        }

        val chapterId = "extch_${source.id}_${remoteChapter.id}"
        val chapterDir = File(context.filesDir, "chapters/$chapterId").apply {
            if (downloadOffline) mkdirs()
        }

        val pages = pageUrls.mapIndexed { idx, url ->
            val localFile = File(chapterDir, String.format(Locale.ROOT, "page_%04d.jpg", idx))
            var savedPath = if (localFile.exists() && localFile.length() > 0) localFile.absolutePath else ""
            if (downloadOffline && savedPath.isBlank()) {
                onProgress("جارٍ تحميل الصفحة ${idx + 1} من ${pageUrls.size}...")
                runCatching {
                    val req = Request.Builder().url(url).header("User-Agent", userAgent).build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            FileOutputStream(localFile).use { out ->
                                resp.body?.byteStream()?.copyTo(out)
                            }
                            savedPath = localFile.absolutePath
                        }
                    }
                }
            }
            PageEntity(
                id = "${chapterId}_p_$idx",
                chapterId = chapterId,
                pageIndex = idx,
                imagePath = savedPath,
                remoteImageUrl = url
            )
        }

        val isFullyDownloaded = pages.isNotEmpty() && pages.all { it.imagePath.isNotBlank() }
        val chapter = ChapterEntity(
            id = chapterId,
            seriesId = localSeriesId,
            title = remoteChapter.title,
            chapterNumber = remoteChapter.chapterNumber,
            remoteUrl = remoteChapter.externalUrl.ifBlank { "https://mangadex.org/chapter/${remoteChapter.id}" },
            localPath = if (downloadOffline) chapterDir.absolutePath else "",
            format = "WEB",
            pageCount = pages.size,
            translatedPageCount = 0,
            isDownloaded = isFullyDownloaded,
            isFullyTranslated = false
        )
        repository.upsertChapter(chapter)
        repository.upsertPages(pages)
        chapterId
    }

    suspend fun downloadRemotePageIfNeeded(page: PageEntity): PageEntity = withContext(Dispatchers.IO) {
        if (page.imagePath.isNotBlank() && File(page.imagePath).exists()) return@withContext page
        if (page.remoteImageUrl.isBlank()) return@withContext page
        val dir = File(context.filesDir, "chapters/${page.chapterId}").apply { mkdirs() }
        val outFile = File(dir, String.format(Locale.ROOT, "page_%04d.jpg", page.pageIndex))
        val req = Request.Builder().url(page.remoteImageUrl).header("User-Agent", userAgent).build()
        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw IllegalStateException("تعذر تنزيل صورة الصفحة (${resp.code}).")
            }
            FileOutputStream(outFile).use { out ->
                resp.body?.byteStream()?.copyTo(out)
            }
        }
        repository.updatePageImage(page.id, outFile.absolutePath, page.width, page.height)
        page.copy(imagePath = outFile.absolutePath)
    }

    private fun searchMangaDex(
        source: ExternalSourceEntity,
        query: String,
        genre: RemoteGenreOption
    ): List<RemoteMangaItem> {
        val base = source.baseUrl.trimEnd('/')
        val sb = StringBuilder("$base/manga?limit=24&includes[]=cover_art&includes[]=author&availableTranslatedLanguage[]=en&availableTranslatedLanguage[]=ar&contentRating[]=safe&contentRating[]=suggestive&order[followedCount]=desc")
        if (query.isNotBlank()) {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            sb.append("&title=").append(encoded)
        }
        if (genre.mangaDexTagId != null) {
            sb.append("&includedTags[]=").append(genre.mangaDexTagId)
        }

        val req = Request.Builder().url(sb.toString()).header("User-Agent", userAgent).build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("تعذر الاتصال بـ MangaDex (${resp.code}).")
            }
            val data = JSONObject(raw).optJSONArray("data") ?: return emptyList()
            return buildList {
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val attrs = obj.optJSONObject("attributes") ?: continue
                    val titles = attrs.optJSONObject("title")
                    val title = titles?.optString("ar")?.takeIf { it.isNotBlank() }
                        ?: titles?.optString("en")?.takeIf { it.isNotBlank() }
                        ?: titles?.keys()?.asSequence()?.firstOrNull()?.let { titles.optString(it) }
                        ?: "بدون عنوان"

                    val descObj = attrs.optJSONObject("description")
                    val desc = descObj?.optString("ar")?.takeIf { it.isNotBlank() }
                        ?: descObj?.optString("en")?.takeIf { it.isNotBlank() }
                        ?: ""

                    val genres = buildList {
                        val tagsArr = attrs.optJSONArray("tags")
                        if (tagsArr != null) {
                            for (t in 0 until tagsArr.length()) {
                                val tObj = tagsArr.optJSONObject(t)
                                    ?.optJSONObject("attributes")
                                    ?.optJSONObject("name")
                                    ?.optString("en")
                                if (!tObj.isNullOrBlank()) add(tObj)
                            }
                        }
                    }.take(4)

                    var coverFile = ""
                    var author = ""
                    val rels = obj.optJSONArray("relationships")
                    if (rels != null) {
                        for (r in 0 until rels.length()) {
                            val rel = rels.optJSONObject(r) ?: continue
                            when (rel.optString("type")) {
                                "cover_art" -> coverFile = rel.optJSONObject("attributes")?.optString("fileName").orEmpty()
                                "author" -> if (author.isBlank()) {
                                    author = rel.optJSONObject("attributes")?.optString("name").orEmpty()
                                }
                            }
                        }
                    }

                    val coverUrl = if (coverFile.isNotBlank()) {
                        "https://uploads.mangadex.org/covers/$id/$coverFile.256.jpg"
                    } else ""

                    add(
                        RemoteMangaItem(
                            id = id,
                            sourceId = source.id,
                            sourceType = source.type,
                            title = title,
                            author = author.ifBlank { "MangaDex" },
                            description = desc.take(360),
                            genres = genres,
                            coverUrl = coverUrl,
                            webUrl = "https://mangadex.org/title/$id",
                            language = attrs.optString("originalLanguage", "en")
                        )
                    )
                }
            }
        }
    }

    private fun fetchMangaDexChapters(
        source: ExternalSourceEntity,
        mangaId: String,
        preferredLangs: List<String>
    ): List<RemoteChapterItem> {
        val base = source.baseUrl.trimEnd('/')
        val langQuery = preferredLangs.joinToString("&") { "translatedLanguage[]=$it" }
        val url = "$base/manga/$mangaId/feed?limit=50&$langQuery&order[chapter]=desc&contentRating[]=safe&contentRating[]=suggestive"
        val req = Request.Builder().url(url).header("User-Agent", userAgent).build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("تعذر جلب قائمة الفصول (${resp.code}).")
            }
            val data = JSONObject(raw).optJSONArray("data") ?: return emptyList()
            return buildList {
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val attrs = obj.optJSONObject("attributes") ?: continue
                    val externalUrl = attrs.optString("externalUrl").takeIf { it != "null" }.orEmpty()
                    val numStr = attrs.optString("chapter", "")
                    val chNum = numStr.toFloatOrNull() ?: (i + 1).toFloat()
                    val chTitle = attrs.optString("title").takeIf { it != "null" && it.isNotBlank() }
                    val lang = attrs.optString("translatedLanguage", "en")
                    val label = buildString {
                        append("الفصل ")
                        append(if (numStr.isNotBlank()) numStr else (i + 1).toString())
                        if (!chTitle.isNullOrBlank()) append(" - $chTitle")
                        append(if (lang == "ar") " (عربي)" else " (EN)")
                    }
                    add(
                        RemoteChapterItem(
                            id = id,
                            mangaId = mangaId,
                            sourceId = source.id,
                            title = label,
                            chapterNumber = chNum,
                            language = lang,
                            externalUrl = externalUrl,
                            publishDate = attrs.optString("publishAt", "").take(10),
                            pageCountHint = attrs.optInt("pages", 0)
                        )
                    )
                }
            }
        }
    }

    private fun fetchMangaDexPageUrls(chapterId: String, dataSaver: Boolean): List<String> {
        val req = Request.Builder()
            .url("https://api.mangadex.org/at-home/server/$chapterId")
            .header("User-Agent", userAgent)
            .build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("تعذر جلب روابط الصفحات (${resp.code}).")
            }
            val root = JSONObject(raw)
            val baseUrl = root.optString("baseUrl")
            val chapterObj = root.optJSONObject("chapter") ?: return emptyList()
            val hash = chapterObj.optString("hash")
            val folder = if (dataSaver) "data-saver" else "data"
            val files = if (dataSaver) {
                chapterObj.optJSONArray("dataSaver") ?: chapterObj.optJSONArray("data")
            } else {
                chapterObj.optJSONArray("data")
            } ?: return emptyList()

            return buildList {
                for (i in 0 until files.length()) {
                    val fileName = files.optString(i)
                    if (fileName.isNotBlank()) {
                        add("$baseUrl/$folder/$hash/$fileName")
                    }
                }
            }
        }
    }

    private fun fetchOpdsCatalog(
        source: ExternalSourceEntity,
        query: String
    ): List<RemoteMangaItem> {
        val cleanBase = source.baseUrl.trim()
        if (!cleanBase.startsWith("https://")) {
            throw IllegalArgumentException("يجب استخدام رابط HTTPS آمن لمصدر OPDS.")
        }
        val url = if (query.isNotBlank()) {
            val sep = if (cleanBase.contains("?")) "&" else "?"
            "$cleanBase${sep}q=${URLEncoder.encode(query.trim(), "UTF-8")}"
        } else cleanBase

        val req = Request.Builder().url(url).header("User-Agent", userAgent).build()
        httpClient.newCall(req).execute().use { resp ->
            val xmlBytes = resp.body?.bytes() ?: return emptyList()
            if (!resp.isSuccessful) {
                throw IllegalStateException("تعذر قراءة فهرس OPDS (${resp.code}).")
            }
            return parseOpdsEntries(xmlBytes, source)
        }
    }

    private fun parseOpdsEntries(xmlBytes: ByteArray, source: ExternalSourceEntity): List<RemoteMangaItem> {
        val entries = mutableListOf<RemoteMangaItem>()
        ByteArrayInputStream(xmlBytes).use { input ->
            val parser = Xml.newPullParser()
            parser.setInput(input, null)
            var inEntry = false
            var id = ""
            var title = ""
            var author = ""
            var summary = ""
            var coverUrl = ""
            var acqUrl = ""
            var currentTag = ""

            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                when (event) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name
                        if (currentTag == "entry") {
                            inEntry = true
                            id = ""
                            title = ""
                            author = ""
                            summary = ""
                            coverUrl = ""
                            acqUrl = ""
                        } else if (inEntry && currentTag == "link") {
                            val rel = parser.getAttributeValue(null, "rel").orEmpty()
                            val type = parser.getAttributeValue(null, "type").orEmpty()
                            val href = parser.getAttributeValue(null, "href").orEmpty()
                            if (href.startsWith("https://")) {
                                if (rel.contains("image") || type.startsWith("image/")) {
                                    if (coverUrl.isBlank()) coverUrl = href
                                } else if (rel.contains("acquisition") || type.contains("cbz") || type.contains("pdf") || type.contains("epub") || type.contains("zip")) {
                                    if (acqUrl.isBlank()) acqUrl = href
                                }
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inEntry) {
                            val text = parser.text.orEmpty().trim()
                            if (text.isNotEmpty()) {
                                when (currentTag) {
                                    "id" -> id = text
                                    "title" -> if (title.isBlank()) title = text
                                    "name" -> if (author.isBlank()) author = text
                                    "summary", "content" -> if (summary.isBlank()) summary = text
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "entry" && inEntry) {
                            if (title.isNotBlank()) {
                                entries.add(
                                    RemoteMangaItem(
                                        id = id.ifBlank { title.hashCode().toString() },
                                        sourceId = source.id,
                                        sourceType = source.type,
                                        title = title,
                                        author = author.ifBlank { source.name },
                                        description = summary.replace(Regex("<[^>]+>"), "").take(260),
                                        genres = listOf("OPDS"),
                                        coverUrl = coverUrl,
                                        webUrl = acqUrl.ifBlank { source.baseUrl },
                                        language = source.language,
                                        acquisitionUrl = acqUrl
                                    )
                                )
                            }
                            inEntry = false
                        }
                        currentTag = ""
                    }
                }
                event = parser.next()
            }
        }
        return entries.take(30)
    }

    private fun fetchCustomJsonCatalog(
        source: ExternalSourceEntity,
        query: String
    ): List<RemoteMangaItem> {
        val cleanBase = source.baseUrl.trim()
        if (!cleanBase.startsWith("https://")) {
            throw IllegalArgumentException("يجب استخدام رابط HTTPS آمن للمصدر المخصص.")
        }
        val req = Request.Builder().url(cleanBase).header("User-Agent", userAgent).build()
        httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("تعذر قراءة المصدر المخصص (${resp.code}).")
            }
            val arr = JSONObject(raw).optJSONArray("items") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val title = obj.optString("title")
                    if (query.isNotBlank() && !title.contains(query, ignoreCase = true)) continue
                    add(
                        RemoteMangaItem(
                            id = obj.optString("id", "item_$i"),
                            sourceId = source.id,
                            sourceType = source.type,
                            title = title,
                            author = obj.optString("author", source.name),
                            description = obj.optString("description", ""),
                            genres = listOf(obj.optString("genre", "عام")),
                            coverUrl = obj.optString("coverUrl", ""),
                            webUrl = obj.optString("url", source.baseUrl),
                            language = obj.optString("language", source.language),
                            acquisitionUrl = obj.optString("downloadUrl", "")
                        )
                    )
                }
            }
        }
    }
}
