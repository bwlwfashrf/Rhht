package com.example.core

import android.content.Context
import com.example.data.importer.ComicFileImporter
import com.example.data.local.AppDatabase
import com.example.data.local.MangaRepository
import com.example.data.sources.ExternalSourceRepository
import com.example.data.translation.ChapterTranslationManager
import com.example.data.translation.CustomTranslationClient
import com.example.data.translation.GeminiTranslationService

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val preferencesStore = PreferencesStore(appContext)
    val database = AppDatabase.getInstance(appContext)
    val repository = MangaRepository(appContext, database.mangaDao())
    val fileImporter = ComicFileImporter(appContext)
    val geminiService = GeminiTranslationService()
    val customTranslationClient = CustomTranslationClient()
    val translationManager = ChapterTranslationManager(
        repository = repository,
        geminiService = geminiService,
        customClient = customTranslationClient
    )
    val externalSources = ExternalSourceRepository(
        context = appContext,
        repository = repository,
        importer = fileImporter
    )
}
