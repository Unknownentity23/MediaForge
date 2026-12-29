package com.mediaforge.app.model

import java.io.File

enum class MediaType {
    MOVIE,
    TV_EPISODE
}

enum class ScraperSource(val label: String) {
    TMDB("TMDb"),
    TPDB_SCENE("MetaDB Clip"),
    TPDB_MOVIE("MetaDB Film"),
    TPDB_JAV("MetaDB Code")
}

enum class ArtSlot(val label: String) {
    POSTER("Poster"),
    FANART("Fanart"),
    CLEARLOGO("ClearLogo"),
    LANDSCAPE("Landscape"),
    BANNER("Banner")
}

data class StreamDetails(
    val width: Int = 0,
    val height: Int = 0,
    val videoCodec: String = "",
    val audioCodec: String = "",
    val audioChannels: Int = 0,
    val audioLanguage: String = "eng",
    val durationSeconds: Long = 0L
) {
    val resolutionLabel: String
        get() = when {
            width >= 3800 || height >= 2000 -> "2160p"
            width >= 1900 || height >= 1000 -> "1080p"
            width >= 1200 || height >= 700 -> "720p"
            height >= 400 -> "480p"
            height > 0 -> "${height}p"
            else -> ""
        }

    val aspectRatio: Double
        get() = if (height > 0 && width > 0) width.toDouble() / height.toDouble() else 0.0
}

data class CastMember(
    val name: String,
    val role: String,
    val thumbUrl: String? = null
)

data class MediaMetadata(
    val source: ScraperSource = ScraperSource.TMDB,
    val sourceId: String = "",
    val tmdbId: Int = 0,
    val imdbId: String? = null,
    val tvdbId: Int? = null,
    val title: String,
    val originalTitle: String = "",
    val plot: String = "",
    val tagline: String = "",
    val year: Int? = null,
    val premiered: String = "",
    val rating: Double = 0.0,
    val votes: Int = 0,
    val runtimeMinutes: Int = 0,
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val studios: List<String> = emptyList(),
    val collectionName: String? = null,
    val collectionOverview: String? = null,
    val episodeTitle: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val posterUrl: String? = null,
    val fanartUrl: String? = null,
    val clearLogoUrl: String? = null,
    val landscapeUrl: String? = null,
    val bannerUrl: String? = null,
    val cast: List<CastMember> = emptyList(),
    val isAdult: Boolean = false
)

data class ScraperCandidate(
    val id: String,
    val source: ScraperSource,
    val mediaType: MediaType,
    val title: String,
    val originalTitle: String,
    val year: String,
    val studio: String = "",
    val overview: String,
    val posterUrl: String?,
    val isAdult: Boolean
)

data class MediaItem(
    val id: String,
    val file: File,
    val mediaType: MediaType,
    val parsedTitle: String,
    val parsedYear: Int?,
    val scrapedTitle: String? = null,
    val scrapedYear: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val hasNfo: Boolean = false,
    val hasPoster: Boolean = false,
    val hasSubtitle: Boolean = false,
    val posterFile: File? = null,
    val artVersion: Long = 0L,
    val streamDetails: StreamDetails? = null,
    val metadata: MediaMetadata? = null,
    val statusNote: String = ""
)

data class RenamePreviewItem(
    val item: MediaItem,
    val targetFile: File,
    val targetFolder: File,
    val willChange: Boolean
)

data class AppSettings(
    val tmdbApiKey: String = "",
    val tpdbApiToken: String = "",
    val fanartProjectKey: String = "",
    val fanartPersonalKey: String = "",
    val defaultScraper: ScraperSource = ScraperSource.TMDB,
    val includeAdult: Boolean = true,
    val useMovieDotNfo: Boolean = false,
    val autoRenameOnScrape: Boolean = false,
    val movieTemplate: String = "{title} ({year})/{title} ({year}) [{res} {vcodec}].{ext}",
    val tvTemplate: String = "{show}/Season {season2}/{show} - S{season2}E{episode2} - {epTitle}.{ext}",
    val tpdbTemplate: String = "{studio}/{studio} - {date} - {title}.{ext}",
    val subforgePackage: String = "",
    val mediaFolders: List<String> = emptyList()
)
