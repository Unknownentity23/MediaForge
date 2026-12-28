package com.mediaforge.app.core

import com.mediaforge.app.model.AppSettings
import com.mediaforge.app.model.MediaItem
import com.mediaforge.app.model.MediaMetadata
import com.mediaforge.app.model.MediaType
import com.mediaforge.app.model.ScraperSource
import com.mediaforge.app.model.StreamDetails
import java.io.File
import java.util.Locale

object NfoWriter {

    fun write(item: MediaItem, meta: MediaMetadata, stream: StreamDetails, settings: AppSettings): File {
        val parent = item.file.parentFile ?: error("Video file has no parent folder")
        val writeAsMovie = meta.source != ScraperSource.TMDB || item.mediaType == MediaType.MOVIE

        return if (writeAsMovie) {
            val nfoName = if (settings.useMovieDotNfo) "movie.nfo" else "${item.file.nameWithoutExtension}.nfo"
            val target = File(parent, nfoName)
            target.writeText(buildMovieXml(meta, stream), Charsets.UTF_8)
            target
        } else {
            val showDir = resolveShowRoot(parent)
            val tvShowNfo = File(showDir, "tvshow.nfo")
            if (!tvShowNfo.exists()) {
                tvShowNfo.writeText(buildTvShowXml(meta), Charsets.UTF_8)
            }
            val epNfo = File(parent, "${item.file.nameWithoutExtension}.nfo")
            epNfo.writeText(buildEpisodeXml(meta, stream), Charsets.UTF_8)
            epNfo
        }
    }

    fun resolveShowRoot(episodeParent: File): File {
        return if (Regex("""(?i)^(season|s)\s*\d+$""").matches(episodeParent.name.trim())) {
            episodeParent.parentFile ?: episodeParent
        } else {
            episodeParent
        }
    }

    private fun buildMovieXml(meta: MediaMetadata, stream: StreamDetails): String {
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.appendLine("<movie>")
        sb.appendLine("  <title>${esc(meta.title)}</title>")
        if (meta.originalTitle.isNotBlank()) sb.appendLine("  <originaltitle>${esc(meta.originalTitle)}</originaltitle>")
        if (meta.year != null) sb.appendLine("  <year>${meta.year}</year>")
        if (meta.premiered.isNotBlank()) sb.appendLine("  <premiered>${esc(meta.premiered)}</premiered>")
        if (meta.tagline.isNotBlank()) sb.appendLine("  <tagline>${esc(meta.tagline)}</tagline>")
        if (meta.plot.isNotBlank()) sb.appendLine("  <plot>${esc(meta.plot)}</plot>")
        if (meta.runtimeMinutes > 0) sb.appendLine("  <runtime>${meta.runtimeMinutes}</runtime>")

        if (meta.source == ScraperSource.TMDB) {
            sb.appendLine("""  <uniqueid type="tmdb" default="true">${meta.tmdbId}</uniqueid>""")
            meta.imdbId?.let { sb.appendLine("""  <uniqueid type="imdb">${esc(it)}</uniqueid>""") }
        } else {
            sb.appendLine("""  <uniqueid type="tpdb" default="true">${esc(meta.sourceId)}</uniqueid>""")
        }

        if (meta.rating > 0.0) {
            val ratingSource = if (meta.source == ScraperSource.TMDB) "tmdb" else "tpdb"
            sb.appendLine("  <ratings>")
            sb.appendLine("""    <rating name="$ratingSource" max="10" default="true">""")
            sb.appendLine("      <value>${String.format(Locale.US, "%.1f", meta.rating)}</value>")
            sb.appendLine("      <votes>${meta.votes}</votes>")
            sb.appendLine("    </rating>")
            sb.appendLine("  </ratings>")
        }

        meta.genres.forEach { sb.appendLine("  <genre>${esc(it)}</genre>") }
        meta.tags.forEach { sb.appendLine("  <tag>${esc(it)}</tag>") }
        meta.studios.forEach { sb.appendLine("  <studio>${esc(it)}</studio>") }

        meta.collectionName?.let {
            sb.appendLine("  <set>")
            sb.appendLine("    <name>${esc(it)}</name>")
            meta.collectionOverview?.let { ov -> sb.appendLine("    <overview>${esc(ov)}</overview>") }
            sb.appendLine("  </set>")
        }

        meta.cast.forEach { c ->
            sb.appendLine("  <actor>")
            sb.appendLine("    <name>${esc(c.name)}</name>")
            sb.appendLine("    <role>${esc(c.role)}</role>")
            c.thumbUrl?.let { sb.appendLine("    <thumb>${esc(it)}</thumb>") }
            sb.appendLine("  </actor>")
        }

        appendStreamDetails(sb, stream)
        sb.appendLine("</movie>")
        return sb.toString()
    }

    private fun buildTvShowXml(meta: MediaMetadata): String {
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.appendLine("<tvshow>")
        sb.appendLine("  <title>${esc(meta.title)}</title>")
        if (meta.originalTitle.isNotBlank()) sb.appendLine("  <originaltitle>${esc(meta.originalTitle)}</originaltitle>")
        if (meta.year != null) sb.appendLine("  <year>${meta.year}</year>")
        if (meta.premiered.isNotBlank()) sb.appendLine("  <premiered>${esc(meta.premiered)}</premiered>")
        if (meta.plot.isNotBlank()) sb.appendLine("  <plot>${esc(meta.plot)}</plot>")
        sb.appendLine("""  <uniqueid type="tmdb" default="true">${meta.tmdbId}</uniqueid>""")
        meta.tvdbId?.let { sb.appendLine("""  <uniqueid type="tvdb">$it</uniqueid>""") }
        meta.imdbId?.let { sb.appendLine("""  <uniqueid type="imdb">${esc(it)}</uniqueid>""") }
        meta.genres.forEach { sb.appendLine("  <genre>${esc(it)}</genre>") }
        meta.studios.forEach { sb.appendLine("  <studio>${esc(it)}</studio>") }
        meta.cast.forEach { c ->
            sb.appendLine("  <actor>")
            sb.appendLine("    <name>${esc(c.name)}</name>")
            sb.appendLine("    <role>${esc(c.role)}</role>")
            c.thumbUrl?.let { sb.appendLine("    <thumb>${esc(it)}</thumb>") }
            sb.appendLine("  </actor>")
        }
        sb.appendLine("</tvshow>")
        return sb.toString()
    }

    private fun buildEpisodeXml(meta: MediaMetadata, stream: StreamDetails): String {
        val sb = StringBuilder()
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.appendLine("<episodedetails>")
        sb.appendLine("  <title>${esc(meta.episodeTitle ?: meta.title)}</title>")
        sb.appendLine("  <showtitle>${esc(meta.title)}</showtitle>")
        meta.seasonNumber?.let { sb.appendLine("  <season>$it</season>") }
        meta.episodeNumber?.let { sb.appendLine("  <episode>$it</episode>") }
        if (meta.premiered.isNotBlank()) sb.appendLine("  <aired>${esc(meta.premiered)}</aired>")
        if (meta.plot.isNotBlank()) sb.appendLine("  <plot>${esc(meta.plot)}</plot>")
        if (meta.runtimeMinutes > 0) sb.appendLine("  <runtime>${meta.runtimeMinutes}</runtime>")
        sb.appendLine("""  <uniqueid type="tmdb" default="true">${meta.tmdbId}</uniqueid>""")
        appendStreamDetails(sb, stream)
        sb.appendLine("</episodedetails>")
        return sb.toString()
    }

    private fun appendStreamDetails(sb: StringBuilder, stream: StreamDetails) {
        if (stream.width == 0 && stream.videoCodec.isEmpty() && stream.audioCodec.isEmpty()) return
        sb.appendLine("  <fileinfo>")
        sb.appendLine("    <streamdetails>")
        if (stream.width > 0 || stream.videoCodec.isNotEmpty()) {
            sb.appendLine("      <video>")
            if (stream.videoCodec.isNotEmpty()) sb.appendLine("        <codec>${esc(stream.videoCodec)}</codec>")
            if (stream.aspectRatio > 0.0) {
                sb.appendLine("        <aspect>${String.format(Locale.US, "%.2f", stream.aspectRatio)}</aspect>")
            }
            if (stream.width > 0) sb.appendLine("        <width>${stream.width}</width>")
            if (stream.height > 0) sb.appendLine("        <height>${stream.height}</height>")
            if (stream.durationSeconds > 0L) sb.appendLine("        <durationinseconds>${stream.durationSeconds}</durationinseconds>")
            sb.appendLine("      </video>")
        }
        if (stream.audioCodec.isNotEmpty()) {
            sb.appendLine("      <audio>")
            sb.appendLine("        <codec>${esc(stream.audioCodec)}</codec>")
            if (stream.audioLanguage.isNotBlank()) sb.appendLine("        <language>${esc(stream.audioLanguage)}</language>")
            if (stream.audioChannels > 0) sb.appendLine("        <channels>${stream.audioChannels}</channels>")
            sb.appendLine("      </audio>")
        }
        sb.appendLine("    </streamdetails>")
        sb.appendLine("  </fileinfo>")
    }

    private fun esc(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
