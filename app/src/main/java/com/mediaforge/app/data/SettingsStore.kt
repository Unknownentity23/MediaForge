package com.mediaforge.app.data

import android.content.Context
import com.mediaforge.app.model.AppSettings
import com.mediaforge.app.model.ScraperSource

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("mediaforge_prefs", Context.MODE_PRIVATE)

    fun load(): AppSettings {
        val rawFolders = prefs.getString("media_folders", "") ?: ""
        val folders = rawFolders.split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val savedSource = prefs.getString("default_scraper", ScraperSource.TMDB.name)
            ?: ScraperSource.TMDB.name
        val defaultScraper = runCatching { ScraperSource.valueOf(savedSource) }
            .getOrDefault(ScraperSource.TMDB)

        return AppSettings(
            tmdbApiKey = prefs.getString("tmdb_api_key", "") ?: "",
            tpdbApiToken = prefs.getString("tpdb_api_token", "") ?: "",
            fanartProjectKey = prefs.getString("fanart_project_key", "") ?: "",
            fanartPersonalKey = prefs.getString("fanart_personal_key", "") ?: "",
            defaultScraper = defaultScraper,
            includeAdult = prefs.getBoolean("include_adult", true),
            useMovieDotNfo = prefs.getBoolean("use_movie_dot_nfo", false),
            autoRenameOnScrape = prefs.getBoolean("auto_rename_on_scrape", false),
            movieTemplate = prefs.getString(
                "movie_template",
                "{title} ({year})/{title} ({year}) [{res} {vcodec}].{ext}"
            ) ?: "{title} ({year})/{title} ({year}) [{res} {vcodec}].{ext}",
            tvTemplate = prefs.getString(
                "tv_template",
                "{show}/Season {season2}/{show} - S{season2}E{episode2} - {epTitle}.{ext}"
            ) ?: "{show}/Season {season2}/{show} - S{season2}E{episode2} - {epTitle}.{ext}",
            tpdbTemplate = prefs.getString(
                "tpdb_template",
                "{studio}/{studio} - {date} - {title}.{ext}"
            ) ?: "{studio}/{studio} - {date} - {title}.{ext}",
            subforgePackage = prefs.getString("subforge_package", "") ?: "",
            mediaFolders = folders
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString("tmdb_api_key", settings.tmdbApiKey.trim())
            .putString("tpdb_api_token", settings.tpdbApiToken.trim())
            .putString("fanart_project_key", settings.fanartProjectKey.trim())
            .putString("fanart_personal_key", settings.fanartPersonalKey.trim())
            .putString("default_scraper", settings.defaultScraper.name)
            .putBoolean("include_adult", settings.includeAdult)
            .putBoolean("use_movie_dot_nfo", settings.useMovieDotNfo)
            .putBoolean("auto_rename_on_scrape", settings.autoRenameOnScrape)
            .putString("movie_template", settings.movieTemplate.trim())
            .putString("tv_template", settings.tvTemplate.trim())
            .putString("tpdb_template", settings.tpdbTemplate.trim())
            .putString("subforge_package", settings.subforgePackage.trim())
            .putString("media_folders", settings.mediaFolders.joinToString("\n"))
            .apply()
    }
}
