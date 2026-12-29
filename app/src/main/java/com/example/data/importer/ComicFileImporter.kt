package com.example.data.importer

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Xml
import com.example.data.local.ChapterEntity
import com.example.data.local.GgufModelEntity
import com.example.data.local.PageEntity
import com.example.data.local.SeriesEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipInputStream

data class ImportedChapterResult(
    val series: SeriesEntity,
    val chapter: ChapterEntity,
    val pages: List<PageEntity>
)

class ComicFileImporter(private val context: Context) {

    private val imageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

    suspend fun importDocument(
        uri: Uri,
        lowRamMode: Boolean,
        onProgress: (String) -> Unit = {}
    ): ImportedChapterResult = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri)
        val extension = displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        val mime = context.contentResolver.getType(uri).orEmpty().lowercase(Locale.ROOT)

        val format = when {
            extension == "cbz" -> "CBZ"
            extension == "zip" || mime.contains("zip") -> "ZIP"
            extension == "pdf" || mime == "application/pdf" -> "PDF"
            extension == "epub" || mime.contains("epub") -> "EPUB"
            else -> throw IllegalArgumentException(
                "صيغة الملف غير مدعومة ($displayName). يدعم التطبيق ملفات ZIP وCBZ وPDF وEPUB."
            )
        }

        val seriesId = UUID.randomUUID().toString()
        val chapterId = UUID.randomUUID().toString()
        val baseTitle = displayName.substringBeforeLast('.').trim().ifBlank { "مانجا مستوردة" }
        val chapterDir = File(context.filesDir, "chapters/$chapterId").apply { mkdirs() }

        val maxDim = if (lowRamMode) 1080 else 1600
        onProgress("جارٍ قراءة ملف $format...")

        val savedFiles = when (format) {
            "ZIP", "CBZ" -> extractZipImages(uri, chapterDir, onProgress)
            "PDF" -> renderPdfPages(uri, chapterDir, maxDim, onProgress)
            "EPUB" -> extractEpubImages(uri, chapterDir, onProgress)
            else -> emptyList()
        }

        if (savedFiles.isEmpty()) {
            chapterDir.deleteRecursively()
            throw IllegalStateException("لم يُعثر على أي صفحات أو صور صالحة داخل الملف.")
        }

        val pages = savedFiles.mapIndexed { index, file ->
            val bounds = readImageBounds(file)
            PageEntity(
                id = "${chapterId}_p_$index",
                chapterId = chapterId,
                pageIndex = index,
                imagePath = file.absolutePath,
                width = bounds.first,
                height = bounds.second
            )
        }

        val series = SeriesEntity(
            id = seriesId,
            title = baseTitle,
            author = "ملف محلي",
            description = "تم استيراده من الهاتف بصيغة $format (${pages.size} صفحة).",
            genres = format,
            sourceType = SeriesEntity.SOURCE_LOCAL,
            sourceId = "local",
            coverPath = pages.first().imagePath,
            language = "auto",
            totalChapters = 1
        )

        val chapter = ChapterEntity(
            id = chapterId,
            seriesId = seriesId,
            title = "الفصل 1 - $baseTitle",
            chapterNumber = 1f,
            localPath = chapterDir.absolutePath,
            format = format,
            pageCount = pages.size,
            translatedPageCount = 0,
            isDownloaded = true,
            isFullyTranslated = false
        )

        ImportedChapterResult(series = series, chapter = chapter, pages = pages)
    }

    suspend fun inspectAndImportGguf(
        uri: Uri,
        onProgress: (String) -> Unit = {}
    ): GgufModelEntity = withContext(Dispatchers.IO) {
        val displayName = resolveDisplayName(uri)
        val sizeBytes = resolveFileSize(uri)
        onProgress("جارٍ فحص ترويسة ملف GGUF...")

        val header = context.contentResolver.openInputStream(uri)?.use { stream ->
            val buffer = ByteArray(24)
            var totalRead = 0
            while (totalRead < buffer.size) {
                val n = stream.read(buffer, totalRead, buffer.size - totalRead)
                if (n <= 0) break
                totalRead += n
            }
            if (totalRead < 24) null else buffer
        } ?: throw IllegalStateException("تعذر فتح ملف GGUF المختار.")

        val magic = String(header, 0, 4, Charsets.US_ASCII)
        if (magic != "GGUF") {
            throw IllegalArgumentException(
                "الملف المختار ليس نموذج GGUF صالحًا (التوقيع المتوقع: GGUF)."
            )
        }

        val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        bb.position(4)
        val version = bb.int
        val tensorCount = bb.long
        val metadataCount = bb.long

        val quantRegex = Regex("(Q[2-8]_[A-Z0-9_]+|F16|F32|BF16|IQ[0-9]_[A-Z]+)", RegexOption.IGNORE_CASE)
        val quantHint = quantRegex.find(displayName)?.value?.uppercase(Locale.ROOT) ?: "غير محدد"
        // Safe budget on OPPO A77s (4-8GB RAM) keeps model under ~3.2 GB
        val isLowRamSafe = sizeBytes in 1L..3_200_000_000L

        val modelsDir = File(context.filesDir, "gguf_models").apply { mkdirs() }
        val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val destFile = File(modelsDir, "${System.currentTimeMillis()}_$safeName")

        onProgress("جارٍ حفظ مرجع النموذج...")
        // Only copy files under 1.2GB automatically; larger files keep validated URI metadata to avoid filling storage.
        val storedPath = if (sizeBytes in 1L..1_200_000_000L) {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            }
            destFile.absolutePath
        } else {
            uri.toString()
        }

        GgufModelEntity(
            id = UUID.randomUUID().toString(),
            name = displayName,
            filePath = storedPath,
            sizeBytes = sizeBytes,
            ggufVersion = version,
            tensorCount = tensorCount,
            metadataCount = metadataCount,
            quantizationHint = quantHint,
            compatibleWithLowRam = isLowRamSafe,
            isActive = false
        )
    }

    private fun extractZipImages(
        uri: Uri,
        destDir: File,
        onProgress: (String) -> Unit
    ): List<File> {
        val tempEntries = mutableListOf<Pair<String, File>>()
        val canonicalDest = destDir.canonicalPath
        var index = 0

        context.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(BufferedInputStream(raw)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    if (!entry.isDirectory && !name.contains("__MACOSX") && ext in imageExtensions) {
                        val safeFile = File(destDir, "raw_${index}_${File(name).name.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
                        if (safeFile.canonicalPath.startsWith(canonicalDest)) {
                            FileOutputStream(safeFile).use { out ->
                                zis.copyTo(out, bufferSize = 16 * 1024)
                            }
                            tempEntries.add(name to safeFile)
                            index++
                            if (index % 5 == 0) onProgress("جارٍ استخراج الصفحة $index...")
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } ?: throw IllegalStateException("تعذر فتح ملف الأرشيف.")

        return tempEntries
            .sortedWith(compareBy(NaturalOrderComparator) { it.first })
            .mapIndexed { pageIdx, pair ->
                val ext = pair.second.extension.lowercase(Locale.ROOT).ifBlank { "jpg" }
                val finalFile = File(destDir, String.format(Locale.ROOT, "page_%04d.%s", pageIdx, ext))
                if (pair.second.renameTo(finalFile)) finalFile else pair.second
            }
    }

    private fun extractEpubImages(
        uri: Uri,
        destDir: File,
        onProgress: (String) -> Unit
    ): List<File> {
        val extracted = mutableMapOf<String, File>()
        val canonicalDest = destDir.canonicalPath
        var counter = 0

        context.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(BufferedInputStream(raw)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val normName = entry.name.replace('\\', '/')
                    val ext = normName.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    val interesting = ext in imageExtensions || ext in setOf("xml", "opf", "xhtml", "html")
                    if (!entry.isDirectory && interesting && !normName.contains("__MACOSX")) {
                        val safeFile = File(destDir, "epub_${counter}.${ext.ifBlank { "bin" }}")
                        if (safeFile.canonicalPath.startsWith(canonicalDest)) {
                            FileOutputStream(safeFile).use { out ->
                                zis.copyTo(out, bufferSize = 16 * 1024)
                            }
                            extracted[normName] = safeFile
                            counter++
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } ?: throw IllegalStateException("تعذر فتح ملف EPUB.")

        onProgress("جارٍ ترتيب صفحات EPUB...")
        val orderedImages = resolveEpubSpineImages(extracted)
        val imageFiles = if (orderedImages.isNotEmpty()) {
            orderedImages
        } else {
            extracted.entries
                .filter { it.key.substringAfterLast('.', "").lowercase(Locale.ROOT) in imageExtensions }
                .sortedWith(compareBy(NaturalOrderComparator) { it.key })
                .map { it.value }
        }

        val finalList = imageFiles.mapIndexed { idx, file ->
            val ext = file.extension.lowercase(Locale.ROOT).ifBlank { "jpg" }
            val renamed = File(destDir, String.format(Locale.ROOT, "page_%04d.%s", idx, ext))
            if (file.renameTo(renamed)) renamed else file
        }

        // Remove temporary xml/opf/xhtml files to save space on low-storage devices
        val keptPaths = finalList.map { it.absolutePath }.toSet()
        extracted.values.forEach { file ->
            if (file.exists() && file.absolutePath !in keptPaths) {
                runCatching { file.delete() }
            }
        }
        return finalList
    }

    private fun resolveEpubSpineImages(files: Map<String, File>): List<File> {
        return runCatching {
            val containerFile = files.entries.firstOrNull {
                it.key.equals("META-INF/container.xml", ignoreCase = true)
            }?.value ?: return emptyList()

            val opfPath = parseOpfPath(FileInputStream(containerFile)) ?: return emptyList()
            val opfFile = files[opfPath] ?: files.entries.firstOrNull {
                it.key.endsWith(opfPath.substringAfterLast('/'), ignoreCase = true)
            }?.value ?: return emptyList()

            val opfDir = opfPath.substringBeforeLast('/', "")
            val manifest = mutableMapOf<String, Pair<String, String>>() // id -> (href, mediaType)
            val spineIds = mutableListOf<String>()

            FileInputStream(opfFile).use { input ->
                val parser = Xml.newPullParser()
                parser.setInput(input, null)
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    if (event == XmlPullParser.START_TAG) {
                        when (parser.name) {
                            "item" -> {
                                val id = parser.getAttributeValue(null, "id")
                                val href = parser.getAttributeValue(null, "href")
                                val type = parser.getAttributeValue(null, "media-type").orEmpty()
                                if (!id.isNullOrBlank() && !href.isNullOrBlank()) {
                                    manifest[id] = href to type
                                }
                            }
                            "itemref" -> {
                                val idref = parser.getAttributeValue(null, "idref")
                                if (!idref.isNullOrBlank()) spineIds.add(idref)
                            }
                        }
                    }
                    event = parser.next()
                }
            }

            val resolved = mutableListOf<File>()
            val seenPaths = mutableSetOf<String>()
            spineIds.forEach { id ->
                val (href, mediaType) = manifest[id] ?: return@forEach
                val fullHref = if (opfDir.isBlank()) href else "$opfDir/$href"
                val normalized = normalizeRelativePath(fullHref)
                val targetFile = files[normalized] ?: files.entries.firstOrNull {
                    it.key.endsWith("/$href", ignoreCase = true) || it.key.equals(href, ignoreCase = true)
                }?.value ?: return@forEach

                if (mediaType.startsWith("image/")) {
                    if (seenPaths.add(targetFile.absolutePath)) resolved.add(targetFile)
                } else {
                    val imgSrc = extractFirstImgSrc(targetFile) ?: return@forEach
                    val xhtmlDir = normalized.substringBeforeLast('/', "")
                    val imgPath = normalizeRelativePath(if (xhtmlDir.isBlank()) imgSrc else "$xhtmlDir/$imgSrc")
                    val imgFile = files[imgPath] ?: files.entries.firstOrNull {
                        it.key.endsWith("/${imgSrc.substringAfterLast('/')}", ignoreCase = true)
                    }?.value
                    if (imgFile != null && seenPaths.add(imgFile.absolutePath)) {
                        resolved.add(imgFile)
                    }
                }
            }
            resolved
        }.getOrDefault(emptyList())
    }

    private fun parseOpfPath(stream: InputStream): String? = stream.use { input ->
        val parser = Xml.newPullParser()
        parser.setInput(input, null)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "rootfile") {
                return@use parser.getAttributeValue(null, "full-path")
            }
            event = parser.next()
        }
        null
    }

    private fun extractFirstImgSrc(xhtmlFile: File): String? {
        val content = runCatching { xhtmlFile.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        val match = Regex("""(?:src|xlink:href)=["']([^"']+\.(?:jpg|jpeg|png|webp|gif))["']""", RegexOption.IGNORE_CASE)
            .find(content)
        return match?.groupValues?.getOrNull(1)
    }

    private fun normalizeRelativePath(raw: String): String {
        val parts = raw.replace('\\', '/').split('/')
        val stack = ArrayDeque<String>()
        for (part in parts) {
            when (part) {
                "", "." -> Unit
                ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(part)
            }
        }
        return stack.joinToString("/")
    }

    private fun renderPdfPages(
        uri: Uri,
        destDir: File,
        maxDimension: Int,
        onProgress: (String) -> Unit
    ): List<File> {
        val tempPdf = File(context.cacheDir, "import_${System.currentTimeMillis()}.pdf")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempPdf).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            } ?: throw IllegalStateException("تعذر قراءة ملف PDF.")

            val fd = ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY)
            val resultFiles = mutableListOf<File>()
            fd.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val count = renderer.pageCount
                    for (i in 0 until count) {
                        onProgress("جارٍ تحويل صفحة PDF ${i + 1} من $count...")
                        renderer.openPage(i).use { page ->
                            val scale = (maxDimension.toFloat() / maxOf(page.width, page.height).toFloat())
                                .coerceIn(0.6f, 2.2f)
                            val targetW = (page.width * scale).toInt().coerceAtLeast(320)
                            val targetH = (page.height * scale).toInt().coerceAtLeast(320)
                            val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(android.graphics.Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                            val outFile = File(destDir, String.format(Locale.ROOT, "page_%04d.jpg", i))
                            FileOutputStream(outFile).use { out ->
                                bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
                            }
                            bitmap.recycle()
                            resultFiles.add(outFile)
                        }
                    }
                }
            }
            return resultFiles
        } finally {
            runCatching { tempPdf.delete() }
        }
    }

    private fun readImageBounds(file: File): Pair<Int, Int> {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        return options.outWidth.coerceAtLeast(0) to options.outHeight.coerceAtLeast(0)
    }

    private fun resolveDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "comic.cbz"
    }

    private fun resolveFileSize(uri: Uri): Long {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        val size = cursor.getLong(idx)
                        if (size > 0L) return size
                    }
                }
            }
        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val len = File(uri.path!!).length()
            if (len > 0L) return len
        }
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize.coerceAtLeast(0L) } ?: 0L
        }.getOrDefault(0L)
    }
}

object NaturalOrderComparator : Comparator<String> {
    private val chunkRegex = Regex("(\\d+|\\D+)")

    override fun compare(a: String, b: String): Int {
        val aParts = chunkRegex.findAll(a.lowercase(Locale.ROOT)).map { it.value }.toList()
        val bParts = chunkRegex.findAll(b.lowercase(Locale.ROOT)).map { it.value }.toList()
        val limit = minOf(aParts.size, bParts.size)
        for (i in 0 until limit) {
            val left = aParts[i]
            val right = bParts[i]
            val leftNum = left.toBigIntegerOrNull()
            val rightNum = right.toBigIntegerOrNull()
            val cmp = if (leftNum != null && rightNum != null) {
                leftNum.compareTo(rightNum)
            } else {
                left.compareTo(right)
            }
            if (cmp != 0) return cmp
        }
        return aParts.size.compareTo(bParts.size)
    }
}
