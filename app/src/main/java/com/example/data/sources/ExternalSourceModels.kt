package com.example.data.sources

data class RemoteGenreOption(
    val id: String,
    val labelAr: String,
    val mangaDexTagId: String? = null
)

val DEFAULT_REMOTE_GENRES = listOf(
    RemoteGenreOption("all", "الكل", null),
    RemoteGenreOption("action", "أكشن", "391b0423-d847-456f-aff0-8b0cfc03066b"),
    RemoteGenreOption("fantasy", "خيال", "cdc58593-87dd-415e-bbc0-2ec27bf404cc"),
    RemoteGenreOption("romance", "رومانسي", "423e2eae-a7a2-4a8b-ac03-a8351462d71d"),
    RemoteGenreOption("adventure", "مغامرات", "87cc87cd-a395-47af-b27a-93258283bbc6"),
    RemoteGenreOption("comedy", "كوميديا", "4d32cc48-9f00-4cca-9b5a-a839f0764984"),
    RemoteGenreOption("mystery", "غموض", "ee968100-4191-4968-93d3-f82d72be7e46"),
    RemoteGenreOption("scifi", "خيال علمي", "256c8bd9-4904-4360-bf4f-508a76d67183"),
    RemoteGenreOption("slice", "شريحة من الحياة", "e5301a23-ebd9-49dd-a0cb-2add944c7fe9")
)

data class RemoteMangaItem(
    val id: String,
    val sourceId: String,
    val sourceType: String,
    val title: String,
    val author: String,
    val description: String,
    val genres: List<String>,
    val coverUrl: String,
    val webUrl: String,
    val language: String,
    val acquisitionUrl: String = "" // Used by OPDS direct CBZ/ZIP/PDF downloads
)

data class RemoteChapterItem(
    val id: String,
    val mangaId: String,
    val sourceId: String,
    val title: String,
    val chapterNumber: Float,
    val language: String,
    val externalUrl: String = "",
    val publishDate: String = "",
    val pageCountHint: Int = 0
)
