package com.mediaforge.app.data

import com.mediaforge.app.model.AppSettings
import com.mediaforge.app.model.CastMember
import com.mediaforge.app.model.MediaMetadata
import com.mediaforge.app.model.MediaType
import com.mediaforge.app.model.ScraperCandidate
import com.mediaforge.app.model.ScraperSource
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

class ScraperClient {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private fun isBearerToken(key: String): Boolean {
        val clean = key.trim()
        return clean.length > 50 || clean.startsWith("eyJ")
    }

    private fun executeTmdb(url: String, apiKey: String): JSONObject? {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return null

        val requestBuilder = Request.Builder()
            .header("Accept", "application/json")
        if (isBearerToken(cleanKey)) {
            requestBuilder.url(url)
                .header("Authorization", "Bearer $cleanKey")
        } else {
            val withKey = url.toHttpUrl().newBuilder()
                .addQueryParameter("api_key", cleanKey)
                .build()
            requestBuilder.url(withKey)
        }

        return client.newCall(requestBuilder.build()).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            JSONObject(body)
        }
    }

    private fun executeTpdb(url: String, token: String): JSONObject? {
        val cleanToken = token.trim().removePrefix("Bearer ").trim()
        if (cleanToken.isEmpty()) return null

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $cleanToken")
            .header("Accept", "application/json")
            .header("User-Agent", "MediaForge/1.1")
            .build()

        return client.newCall(req).execute().use { response ->
            if (!response.isSuccessful) return null
            val body = response.body?.string() ?: return null
            JSONObject(body)
        }
    }

    fun search(
        query: String,
        source: ScraperSource,
        mediaType: MediaType,
        year: Int?,
        settings: AppSettings
    ): List<ScraperCandidate> {
        return if (source == ScraperSource.TMDB) {
            searchTmdb(query, mediaType, year, settings)
        } else {
            searchTpdb(query, source, settings)
        }
    }

    fun searchTpdbWithFallback(
        query: String,
        preferred: ScraperSource,
        settings: AppSettings
    ): ScraperCandidate? {
        val allTpdb = listOf(ScraperSource.TPDB_SCENE, ScraperSource.TPDB_MOVIE, ScraperSource.TPDB_JAV)
        val ordered = buildList {
            if (preferred in allTpdb) add(preferred)
            allTpdb.filter { it != preferred }.forEach { add(it) }
        }
        for (src in ordered) {
            val hit = searchTpdb(query, src, settings).firstOrNull()
            if (hit != null) return hit
        }
        return null
    }

    private fun searchTmdb(
        query: String,
        mediaType: MediaType,
        year: Int?,
        settings: AppSettings
    ): List<ScraperCandidate> {
        val endpoint = if (mediaType == MediaType.MOVIE) {
            "https://api.themoviedb.org/3/search/movie"
        } else {
            "https://api.themoviedb.org/3/search/tv"
        }

        val urlBuilder = endpoint.toHttpUrl().newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("include_adult", settings.includeAdult.toString())
            .addQueryParameter("language", "en-US")

        if (year != null) {
            if (mediaType == MediaType.MOVIE) {
                urlBuilder.addQueryParameter("year", year.toString())
            } else {
                urlBuilder.addQueryParameter("first_air_date_year", year.toString())
            }
        }

        val json = executeTmdb(urlBuilder.build().toString(), settings.tmdbApiKey) ?: return emptyList()
        val results = json.optJSONArray("results") ?: return emptyList()
        val list = mutableListOf<ScraperCandidate>()

        for (i in 0 until results.length()) {
            val obj = results.optJSONObject(i) ?: continue
            val id = obj.optInt("id", 0)
            if (id == 0) continue

            val title = if (mediaType == MediaType.MOVIE) obj.optString("title") else obj.optString("name")
            val originalTitle = if (mediaType == MediaType.MOVIE) obj.optString("original_title") else obj.optString("original_name")
            val date = if (mediaType == MediaType.MOVIE) obj.optString("release_date") else obj.optString("first_air_date")
            val poster = obj.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }

            list.add(
                ScraperCandidate(
                    id = id.toString(),
                    source = ScraperSource.TMDB,
                    mediaType = mediaType,
                    title = title,
                    originalTitle = originalTitle,
                    year = date.take(4),
                    overview = obj.optString("overview"),
                    posterUrl = poster?.let { "https://image.tmdb.org/t/p/w500$it" },
                    isAdult = obj.optBoolean("adult", false)
                )
            )
        }
        return list
    }

    private fun searchTpdb(
        query: String,
        source: ScraperSource,
        settings: AppSettings
    ): List<ScraperCandidate> {
        val segment = tpdbSegment(source)
        val parseUrl = "https://api.theporndb.net/$segment".toHttpUrl().newBuilder()
            .addQueryParameter("parse", query)
            .addQueryParameter("limit", "25")
            .build()
            .toString()

        var data = executeTpdb(parseUrl, settings.tpdbApiToken)?.optJSONArray("data")
        if (data == null || data.length() == 0) {
            val fallbackUrl = "https://api.theporndb.net/$segment".toHttpUrl().newBuilder()
                .addQueryParameter("q", query)
                .addQueryParameter("limit", "25")
                .build()
                .toString()
            data = executeTpdb(fallbackUrl, settings.tpdbApiToken)?.optJSONArray("data")
        }
        if (data == null) return emptyList()

        val list = mutableListOf<ScraperCandidate>()
        for (i in 0 until data.length()) {
            val obj = data.optJSONObject(i) ?: continue
            val id = extractTpdbId(obj) ?: continue
            val title = obj.optString("title").ifBlank { obj.optString("slug") }
            val date = obj.optString("date").takeIf { it != "null" } ?: ""
            val studio = obj.optJSONObject("site")?.optString("name")?.takeIf { it != "null" } ?: ""
            val overview = obj.optString("description").takeIf { it != "null" } ?: ""
            val poster = extractTpdbPoster(obj, preferLarge = false)

            list.add(
                ScraperCandidate(
                    id = id,
                    source = source,
                    mediaType = MediaType.MOVIE,
                    title = title,
                    originalTitle = obj.optString("external_id").takeIf { it != "null" } ?: "",
                    year = date.take(4),
                    studio = studio,
                    overview = overview,
                    posterUrl = poster,
                    isAdult = true
                )
            )
        }
        return list
    }

    fun fetchDetails(
        id: String,
        source: ScraperSource,
        mediaType: MediaType,
        season: Int?,
        episode: Int?,
        settings: AppSettings
    ): MediaMetadata? {
        return if (source == ScraperSource.TMDB) {
            val numericId = id.toIntOrNull() ?: return null
            fetchTmdbDetails(numericId, mediaType, season, episode, settings)
        } else {
            fetchTpdbDetails(id, source, settings)
        }
    }

    private fun fetchTpdbDetails(
        id: String,
        source: ScraperSource,
        settings: AppSettings
    ): MediaMetadata? {
        val segment = tpdbSegment(source)
        val url = "https://api.theporndb.net/$segment/$id"
        val json = executeTpdb(url, settings.tpdbApiToken) ?: return null
        val obj = json.optJSONObject("data") ?: json

        val title = obj.optString("title").ifBlank { return null }
        val externalCode = obj.optString("external_id").takeIf { it.isNotBlank() && it != "null" } ?: ""
        val premiered = obj.optString("date").takeIf { it.isNotBlank() && it != "null" } ?: ""
        val year = premiered.take(4).toIntOrNull()
        val description = obj.optString("description").takeIf { it.isNotBlank() && it != "null" } ?: ""
        val durationSec = obj.optInt("duration", 0)
        val runtimeMin = if (durationSec > 0) (durationSec + 30) / 60 else 0
        val rating = obj.optDouble("rating", 0.0).takeIf { !it.isNaN() } ?: 0.0

        val studioName = obj.optJSONObject("site")?.optString("name")?.takeIf { it.isNotBlank() && it != "null" }
        val studios = listOfNotNull(studioName)

        val tags = parseNameArray(obj.optJSONArray("tags"))
        val cast = mutableListOf<CastMember>()
        val perfArray = obj.optJSONArray("performers")
        if (perfArray != null) {
            for (i in 0 until perfArray.length()) {
                val p = perfArray.optJSONObject(i) ?: continue
                val parent = p.optJSONObject("parent")
                val name = parent?.optString("name")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: p.optString("name").takeIf { it.isNotBlank() && it != "null" }
                    ?: continue
                val thumb = parent?.optString("image")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: p.optString("image").takeIf { it.isNotBlank() && it != "null" }
                cast.add(CastMember(name = name, role = "Performer", thumbUrl = thumb))
            }
        }

        val posterUrl = extractTpdbPoster(obj, preferLarge = true)
        val fanartUrl = extractTpdbBackground(obj)

        return MediaMetadata(
            source = source,
            sourceId = extractTpdbId(obj) ?: id,
            title = title,
            originalTitle = externalCode,
            plot = description,
            year = year,
            premiered = premiered,
            rating = rating,
            runtimeMinutes = runtimeMin,
            genres = tags.take(8),
            tags = tags,
            studios = studios,
            posterUrl = posterUrl,
            fanartUrl = fanartUrl,
            cast = cast,
            isAdult = true
        )
    }

    private fun fetchTmdbDetails(
        tmdbId: Int,
        mediaType: MediaType,
        season: Int?,
        episode: Int?,
        settings: AppSettings
    ): MediaMetadata? {
        val baseUrl = if (mediaType == MediaType.MOVIE) {
            "https://api.themoviedb.org/3/movie/$tmdbId?append_to_response=credits,external_ids&language=en-US"
        } else {
            "https://api.themoviedb.org/3/tv/$tmdbId?append_to_response=credits,external_ids&language=en-US"
        }

        val obj = executeTmdb(baseUrl, settings.tmdbApiKey) ?: return null
        val externalIds = obj.optJSONObject("external_ids")
        val imdbId = obj.optString("imdb_id").takeIf { it.isNotBlank() && it != "null" }
            ?: externalIds?.optString("imdb_id")?.takeIf { it.isNotBlank() && it != "null" }
        val tvdbId = externalIds?.optInt("tvdb_id", 0)?.takeIf { it > 0 }

        val title = if (mediaType == MediaType.MOVIE) obj.optString("title") else obj.optString("name")
        val originalTitle = if (mediaType == MediaType.MOVIE) obj.optString("original_title") else obj.optString("original_name")
        val premiered = if (mediaType == MediaType.MOVIE) obj.optString("release_date") else obj.optString("first_air_date")
        val year = premiered.take(4).toIntOrNull()

        val genres = parseNameArray(obj.optJSONArray("genres"))
        val studios = if (mediaType == MediaType.MOVIE) {
            parseNameArray(obj.optJSONArray("production_companies"))
        } else {
            parseNameArray(obj.optJSONArray("networks"))
        }

        val collectionObj = obj.optJSONObject("belongs_to_collection")
        val collectionName = collectionObj?.optString("name")?.takeIf { it.isNotBlank() }

        val castArray = obj.optJSONObject("credits")?.optJSONArray("cast")
        val cast = mutableListOf<CastMember>()
        if (castArray != null) {
            val limit = minOf(castArray.length(), 15)
            for (i in 0 until limit) {
                val c = castArray.optJSONObject(i) ?: continue
                val profile = c.optString("profile_path").takeIf { it.isNotBlank() && it != "null" }
                cast.add(
                    CastMember(
                        name = c.optString("name"),
                        role = c.optString("character"),
                        thumbUrl = profile?.let { "https://image.tmdb.org/t/p/w500$it" }
                    )
                )
            }
        }

        var epTitle: String? = null
        var epPlot = obj.optString("overview")
        var epPremiered = premiered
        var epRating = obj.optDouble("vote_average", 0.0)
        var epVotes = obj.optInt("vote_count", 0)
        var epRuntime = obj.optInt("runtime", 0)
        var epStillUrl: String? = null

        if (mediaType == MediaType.TV_EPISODE && season != null && episode != null) {
            val epUrl = "https://api.themoviedb.org/3/tv/$tmdbId/season/$season/episode/$episode?language=en-US"
            val epJson = executeTmdb(epUrl, settings.tmdbApiKey)
            if (epJson != null) {
                epTitle = epJson.optString("name").takeIf { it.isNotBlank() }
                epJson.optString("overview").takeIf { it.isNotBlank() }?.let { epPlot = it }
                epJson.optString("air_date").takeIf { it.isNotBlank() }?.let { epPremiered = it }
                epRating = epJson.optDouble("vote_average", epRating)
                epVotes = epJson.optInt("vote_count", epVotes)
                epRuntime = epJson.optInt("runtime", epRuntime)
                epJson.optString("still_path").takeIf { it.isNotBlank() && it != "null" }?.let {
                    epStillUrl = "https://image.tmdb.org/t/p/original$it"
                }
            }
        }

        val posterPath = obj.optString("poster_path").takeIf { it.isNotBlank() && it != "null" }
        val backdropPath = obj.optString("backdrop_path").takeIf { it.isNotBlank() && it != "null" }

        val fanartLookupId = if (mediaType == MediaType.MOVIE) tmdbId.toString() else tvdbId?.toString()
        val extraArt = if (fanartLookupId != null) {
            fetchFanart(fanartLookupId, mediaType, settings)
        } else {
            emptyMap()
        }

        return MediaMetadata(
            source = ScraperSource.TMDB,
            sourceId = tmdbId.toString(),
            tmdbId = tmdbId,
            imdbId = imdbId,
            tvdbId = tvdbId,
            title = title,
            originalTitle = originalTitle,
            plot = epPlot,
            tagline = obj.optString("tagline"),
            year = year,
            premiered = epPremiered,
            rating = epRating,
            votes = epVotes,
            runtimeMinutes = epRuntime,
            genres = genres,
            studios = studios,
            collectionName = collectionName,
            episodeTitle = epTitle,
            seasonNumber = season,
            episodeNumber = episode,
            posterUrl = posterPath?.let { "https://image.tmdb.org/t/p/original$it" },
            fanartUrl = epStillUrl ?: backdropPath?.let { "https://image.tmdb.org/t/p/original$it" },
            clearLogoUrl = extraArt["clearlogo"],
            landscapeUrl = extraArt["landscape"],
            bannerUrl = extraArt["banner"],
            cast = cast,
            isAdult = obj.optBoolean("adult", false)
        )
    }

    private fun fetchFanart(
        lookupId: String,
        mediaType: MediaType,
        settings: AppSettings
    ): Map<String, String> {
        val projectKey = settings.fanartProjectKey.trim()
        val personalKey = settings.fanartPersonalKey.trim()
        if (projectKey.isEmpty() && personalKey.isEmpty()) return emptyMap()

        val segment = if (mediaType == MediaType.MOVIE) "movies" else "tv"
        val urlBuilder = "https://webservice.fanart.tv/v3.2/$segment/$lookupId".toHttpUrl().newBuilder()
        if (projectKey.isNotEmpty()) urlBuilder.addQueryParameter("api_key", projectKey)
        if (personalKey.isNotEmpty()) urlBuilder.addQueryParameter("client_key", personalKey)

        return try {
            val req = Request.Builder().url(urlBuilder.build()).build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return emptyMap()
                val text = res.body?.string() ?: return emptyMap()
                val json = JSONObject(text)
                val out = mutableMapOf<String, String>()

                if (mediaType == MediaType.MOVIE) {
                    pickBestArt(json, listOf("hdmovielogo", "movielogo"))?.let { out["clearlogo"] = it }
                    pickBestArt(json, listOf("moviethumb"))?.let { out["landscape"] = it }
                    pickBestArt(json, listOf("moviebanner"))?.let { out["banner"] = it }
                } else {
                    pickBestArt(json, listOf("hdtvlogo", "clearlogo"))?.let { out["clearlogo"] = it }
                    pickBestArt(json, listOf("tvthumb"))?.let { out["landscape"] = it }
                    pickBestArt(json, listOf("tvbanner"))?.let { out["banner"] = it }
                }
                out
            }
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun pickBestArt(json: JSONObject, keys: List<String>): String? {
        for (key in keys) {
            val arr = json.optJSONArray(key) ?: continue
            var fallback: String? = null
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val url = item.optString("url").takeIf { it.isNotBlank() } ?: continue
                if (fallback == null) fallback = url
                if (item.optString("lang").equals("en", ignoreCase = true)) {
                    return url
                }
            }
            if (fallback != null) return fallback
        }
        return null
    }

    private fun tpdbSegment(source: ScraperSource): String = when (source) {
        ScraperSource.TPDB_MOVIE -> "movies"
        ScraperSource.TPDB_JAV -> "jav"
        else -> "scenes"
    }

    private fun extractTpdbId(obj: JSONObject): String? {
        val primary = obj.optString("id").takeIf { it.isNotBlank() && it != "null" }
        if (primary != null) return primary
        val alt = obj.optString("_id").takeIf { it.isNotBlank() && it != "null" }
        if (alt != null) return alt
        return obj.optString("slug").takeIf { it.isNotBlank() && it != "null" }
    }

    private fun extractTpdbPoster(obj: JSONObject, preferLarge: Boolean): String? {
        val posters = obj.optJSONObject("posters")
        val candidates = if (preferLarge) {
            listOf(
                posters?.optString("large"),
                obj.optString("poster"),
                posters?.optString("medium"),
                obj.optString("image")
            )
        } else {
            listOf(
                posters?.optString("medium"),
                obj.optString("poster"),
                posters?.optString("large"),
                obj.optString("image")
            )
        }
        return candidates.firstOrNull { !it.isNullOrBlank() && it != "null" }
    }

    private fun extractTpdbBackground(obj: JSONObject): String? {
        val bg = obj.optJSONObject("background")
        val candidates = listOf(
            bg?.optString("full"),
            bg?.optString("large"),
            bg?.optString("medium"),
            obj.optString("image")
        )
        return candidates.firstOrNull { !it.isNullOrBlank() && it != "null" }
    }

    fun downloadFile(url: String, target: File): Boolean {
        return try {
            target.parentFile?.mkdirs()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "MediaForge/1.1")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return false
                val bytes = res.body?.bytes() ?: return false
                target.writeBytes(bytes)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun parseNameArray(array: JSONArray?): List<String> {
        if (array == null) return emptyList()
        val list = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val name = array.optJSONObject(i)?.optString("name")?.trim()
            if (!name.isNullOrEmpty()) list.add(name)
        }
        return list
    }
}
