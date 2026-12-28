package com.mediaforge.app.data

import android.content.Context
import com.mediaforge.app.model.AppSettings

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("mediaforge_prefs", Context.MODE_PRIVATE)

    fun load(): AppSettings {
        val rawFolders = prefs.getString("media_folders", "") ?: ""
        val folders = rawFolders.split("\n")
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        return AppSettings(
            tmdbApiKey = prefs.getString("tmdb_api_key", "") ?: "",
            fanartProjectKey = prefs.getString("fanart_project_key", "") ?: "",
            fanartPersonalKey = prefs.getString("fanart_personal_key", "") ?: "",
            includeAdult = prefs.getBoolean("include_adult", true),
            useMovieDotNfo = prefs.getBoolean("use_movie_dot_nfo", false),
            movieTemplate = prefs.getString(
                "movie_template",
                "{title} ({year})/{title} ({year}) [{res} {vcodec}].{ext}"
            ) ?: "{title} ({year})/{title} ({year}) [{res} {vcodec}].{ext}",
            tvTemplate = prefs.getString(
                "tv_template",
                "{show}/Season {season2}/{show} - S{season2}E{episode2} - {epTitle}.{ext}"
            ) ?: "{show}/Season {season2}/{show} - S{season2}E{episode2} - {epTitle}.{ext}",
            subforgePackage = prefs.getString("subforge_package", "") ?: "",
            mediaFolders = folders
        )
    }

    fun save(settings: AppSettings) {
        prefs.edit()
            .putString("tmdb_api_key", settings.tmdbApiKey.trim())
            .putString("fanart_project_key", settings.fanartProjectKey.trim())
            .putString("fanart_personal_key", settings.fanartPersonalKey.trim())
            .putBoolean("include_adult", settings.includeAdult)
            .putBoolean("use_movie_dot_nfo", settings.useMovieDotNfo)
            .putString("movie_template", settings.movieTemplate.trim())
            .putString("tv_template", settings.tvTemplate.trim())
            .putString("subforge_package", settings.subforgePackage.trim())
            .putString("media_folders", settings.mediaFolders.joinToString("\n"))
            .apply()
    }
}
