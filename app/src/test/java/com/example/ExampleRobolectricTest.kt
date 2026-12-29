package com.example

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.PreferencesStore
import com.example.core.ReadingMode
import com.example.core.ThemeMode
import com.example.core.TranslationQuality
import com.example.data.importer.ComicFileImporter
import com.example.data.local.AppDatabase
import com.example.data.local.ExternalSourceEntity
import com.example.data.local.MangaRepository
import com.example.data.local.PageEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

import com.example.data.translation.SpeechBubble
import com.example.data.translation.SpeechBubbleCodec

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: MangaRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = MangaRepository(context, db.mangaDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun appName_isArabicTarjuman() {
        assertEquals("ترجمان المانجا", context.getString(R.string.app_name))
    }

    @Test
    fun speechBubbleCodec_roundTripsAndClampsCoordinates() {
        val input = listOf(
            SpeechBubble(
                id = "b1",
                originalText = "Watch out!",
                arabicText = "انتبه!",
                yMin = -50,
                xMin = 100,
                yMax = 1200,
                xMax = 400,
                backgroundHex = "invalid",
                textHex = "#111111",
                isSfx = false
            ),
            SpeechBubble(
                id = "b2",
                originalText = "BOOM",
                arabicText = "بوووم!",
                yMin = 200,
                xMin = 300,
                yMax = 350,
                xMax = 600,
                backgroundHex = "#141414",
                textHex = "#FFFFFF",
                isSfx = true
            )
        )

        val json = SpeechBubbleCodec.encode(input)
        val decoded = SpeechBubbleCodec.decode(json)

        assertEquals(2, decoded.size)
        assertEquals("انتبه!", decoded[0].arabicText)
        assertEquals(0, decoded[0].yMin)
        assertEquals(1000, decoded[0].yMax)
        assertEquals("#FFFFFF", decoded[0].backgroundHex)
        assertTrue(decoded[1].isSfx)
        assertEquals("#141414", decoded[1].backgroundHex)
    }

    @Test
    fun preferencesStore_persistsChanges() {
        val store = PreferencesStore(context)
        store.update {
            it.copy(
                themeMode = ThemeMode.LIGHT,
                translationQuality = TranslationQuality.FAST,
                readingMode = ReadingMode.MANGA_RTL,
                autoAdvanceSeconds = 9,
                lowRamMode = true
            )
        }
        val reloaded = PreferencesStore(context).state.value
        assertEquals(ThemeMode.LIGHT, reloaded.themeMode)
        assertEquals(TranslationQuality.FAST, reloaded.translationQuality)
        assertEquals(ReadingMode.MANGA_RTL, reloaded.readingMode)
        assertEquals(9, reloaded.autoAdvanceSeconds)
        assertTrue(reloaded.lowRamMode)
    }

    @Test
    fun repository_seedsBuiltInSourcesAndSavesCustomSource() = runTest {
        repository.seedBuiltInSources()
        val builtIns = repository.sources.first()
        assertTrue(builtIns.any { it.id == "mangadex_public" })
        assertTrue(builtIns.any { it.id == "internet_archive_opds" })

        val custom = ExternalSourceEntity(
            id = "custom_test",
            name = "مصدر عربي تجريبي",
            baseUrl = "https://example.org/opds",
            language = "ar",
            type = ExternalSourceEntity.TYPE_OPDS
        )
        repository.addCustomSource(custom)
        assertTrue(repository.sources.first().any { it.id == "custom_test" })

        repository.deleteCustomSource("custom_test")
        assertFalse(repository.sources.first().any { it.id == "custom_test" })
    }

    @Test
    fun importer_extractsCbzPagesInNaturalOrderAndSavesTranslation() = runTest {
        val cbzFile = File(context.cacheDir, "sample_manga.cbz")
        ZipOutputStream(FileOutputStream(cbzFile)).use { zos ->
            listOf("page_10.png", "page_2.png", "page_1.png").forEach { name ->
                zos.putNextEntry(ZipEntry(name))
                val bmp = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888)
                bmp.compress(Bitmap.CompressFormat.PNG, 100, zos)
                bmp.recycle()
                zos.closeEntry()
            }
        }

        val importer = ComicFileImporter(context)
        val result = importer.importDocument(Uri.fromFile(cbzFile), lowRamMode = true)
        assertEquals("CBZ", result.chapter.format)
        assertEquals(3, result.pages.size)

        repository.upsertSeries(result.series)
        repository.upsertChapter(result.chapter)
        repository.upsertPages(result.pages)

        repository.savePageTranslation(
            pageId = result.pages.first().id,
            chapterId = result.chapter.id,
            status = PageEntity.STATUS_TRANSLATED,
            bubblesJson = """[{"id":"b1","originalText":"Hi","arabicText":"مرحبا","yMin":100,"xMin":100,"yMax":250,"xMax":400}]"""
        )
        repository.recordReadingProgress(result.series.id, result.chapter.id, 1)

        val savedChapter = repository.getChapter(result.chapter.id)!!
        assertEquals(1, savedChapter.translatedPageCount)
        assertEquals(1, savedChapter.lastReadPage)
        assertEquals(1, repository.history.first().size)

        cbzFile.delete()
        repository.deleteSeries(result.series.id)
    }

    @Test
    fun importer_inspectsValidGgufHeader() = runTest {
        val ggufFile = File(context.cacheDir, "qwen2-1.5b-Q4_K_M.gguf")
        FileOutputStream(ggufFile).use { out ->
            val buf = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            buf.put("GGUF".toByteArray(Charsets.US_ASCII))
            buf.putInt(3)      // version
            buf.putLong(196L)  // tensors
            buf.putLong(22L)   // metadata entries
            out.write(buf.array())
        }

        val importer = ComicFileImporter(context)
        val model = importer.inspectAndImportGguf(Uri.fromFile(ggufFile))
        assertEquals(3, model.ggufVersion)
        assertEquals(196L, model.tensorCount)
        assertEquals(22L, model.metadataCount)
        assertEquals("Q4_K_M", model.quantizationHint)
        assertTrue(model.compatibleWithLowRam)

        ggufFile.delete()
        File(model.filePath).delete()
    }
}
