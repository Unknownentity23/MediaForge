package com.mediaforge.app.core

import com.mediaforge.app.model.MediaType
import java.io.File

data class ParsedFilename(
    val mediaType: MediaType,
    val title: String,
    val year: Int?,
    val season: Int? = null,
    val episode: Int? = null
)

object FilenameParser {
    private val tvRegexPrimary = Regex("""(?i)\bS(\d{1,2})[\s._-]*E(\d{1,3})\b""")
    private val tvRegexAlt = Regex("""(?i)\b(\d{1,2})x(\d{2,3})\b""")
    private val tvRegexWord = Regex("""(?i)season[\s._-]*(\d{1,2})[\s._-]*episode[\s._-]*(\d{1,3})""")
    private val yearRegex = Regex("""(?<!\d)(19\d{2}|20[0-3]\d)(?!\d)""")
    private val junkTokenRegex = Regex(
        """(?i)\b(2160p|4k|uhd|1080p|720p|480p|576p|web[\s._-]?dl|web[\s._-]?rip|bluray|blu[\s._-]?ray|brrip|bdrip|hdrip|hdtv|dvdrip|remux|x264|x265|hevc|h\.?264|h\.?265|av1|xvid|aac|ac3|eac3|dts|ddp?\s*5\.?1|truehd|atmos|flac|10bit|8bit|hdr10\+?|hdr|sdr|dv|dolby|proper|repack|extended|unrated|directors[\s._-]?cut|remastered|yts|rarbg|amzn|nf|dsnp|hmax|dual[\s._-]?audio|hindi|english|multi|esub|hcsub)\b.*$"""
    )
    private val genericFolderNames = setOf(
        "movies", "movie", "tv", "tv shows", "shows", "series", "downloads",
        "download", "videos", "video", "media", "storage", "0", "emulated"
    )

    fun parse(file: File): ParsedFilename {
        val rawName = file.nameWithoutExtension
        val normalized = rawName.replace('.', ' ').replace('_', ' ')

        val tvMatch = tvRegexPrimary.find(normalized)
            ?: tvRegexAlt.find(normalized)
            ?: tvRegexWord.find(normalized)

        if (tvMatch != null) {
            val season = tvMatch.groupValues[1].toIntOrNull()
            val episode = tvMatch.groupValues[2].toIntOrNull()
            val beforeEpisode = normalized.substring(0, tvMatch.range.first).trim()
            val candidateShow = if (beforeEpisode.length >= 2) {
                beforeEpisode
            } else {
                guessShowFromParents(file)
            }
            val year = yearRegex.find(candidateShow)?.groupValues?.get(1)?.toIntOrNull()
            val cleanTitle = cleanTitle(candidateShow)
            return ParsedFilename(
                mediaType = MediaType.TV_EPISODE,
                title = cleanTitle.ifEmpty { rawName },
                year = year,
                season = season,
                episode = episode
            )
        }

        val yearMatches = yearRegex.findAll(normalized).toList()
        val yearMatch = yearMatches.lastOrNull()
        val year = yearMatch?.groupValues?.get(1)?.toIntOrNull()

        val titlePortion = if (yearMatch != null && yearMatch.range.first > 1) {
            normalized.substring(0, yearMatch.range.first)
        } else {
            normalized
        }
        val clean = cleanTitle(titlePortion)
        return ParsedFilename(
            mediaType = MediaType.MOVIE,
            title = clean.ifEmpty { cleanTitle(file.parentFile?.name ?: rawName) },
            year = year
        )
    }

    private fun guessShowFromParents(file: File): String {
        val parent = file.parentFile ?: return file.nameWithoutExtension
        val parentName = parent.name.trim()
        val looksLikeSeason = Regex("""(?i)^(season|s)\s*\d+$""").matches(parentName)
        return if (looksLikeSeason) {
            parent.parentFile?.name ?: parentName
        } else if (parentName.lowercase() !in genericFolderNames) {
            parentName
        } else {
            file.nameWithoutExtension
        }
    }

    private fun cleanTitle(raw: String): String {
        var result = raw.replace('.', ' ').replace('_', ' ')
        result = result.replace(Regex("""\[[^\]]*]"""), " ")
        result = junkTokenRegex.replace(result, " ")
        result = result.replace(Regex("""[\(\)\[\]{}]+"""), " ")
        result = result.replace(Regex("""\s*-\s*$"""), "")
        return result.replace(Regex("""\s+"""), " ").trim()
    }
}
