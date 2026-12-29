package com.mediaforge.app.core

import com.mediaforge.app.model.MediaItem
import com.mediaforge.app.model.MediaType
import java.io.File
import java.util.UUID

object LibraryScanner {
    private val videoExtensions = setOf("mkv", "mp4", "avi", "mov", "wmv", "m4v", "webm", "ts")
    private val subtitleExtensions = setOf("srt", "ass", "ssa", "sub", "vtt")
    private val sampleRegex = Regex("""(?i)\bsample\b""")
    private val nfoTitleRegex = Regex("""<title>(.*?)</title>""", RegexOption.DOT_MATCHES_ALL)
    private val nfoYearRegex = Regex("""<year>(\d{4})</year>""")

    fun scan(folders: List<String>): List<MediaItem> {
        val results = mutableListOf<MediaItem>()
        val seenPaths = mutableSetOf<String>()

        folders.forEach { folderPath ->
            val root = File(folderPath)
            if (!root.exists() || !root.isDirectory) return@forEach

            root.walkTopDown()
                .onEnter { dir -> !dir.name.startsWith(".") }
                .filter { file ->
                    file.isFile &&
                        !file.name.startsWith(".") &&
                        file.extension.lowercase() in videoExtensions &&
                        !(sampleRegex.containsMatchIn(file.nameWithoutExtension) && file.length() < 50L * 1024 * 1024)
                }
                .forEach { file ->
                    val canonical = try {
                        file.canonicalPath
                    } catch (_: Exception) {
                        file.absolutePath
                    }
                    if (!seenPaths.add(canonical)) return@forEach

                    val parsed = FilenameParser.parse(file)
                    val parent = file.parentFile
                    val base = file.nameWithoutExtension

                    val nfoFile = findNfo(parent, base, parsed.mediaType)
                    val (scrapedTitle, scrapedYear) = readNfoSummary(nfoFile)
                    val posterCandidate = findPoster(parent, base, parsed.mediaType)
                    val hasSubtitle = hasMatchingSubtitle(parent, base)

                    results.add(
                        MediaItem(
                            id = UUID.nameUUIDFromBytes(canonical.toByteArray()).toString(),
                            file = file,
                            mediaType = parsed.mediaType,
                            parsedTitle = parsed.title,
                            parsedYear = parsed.year,
                            scrapedTitle = scrapedTitle,
                            scrapedYear = scrapedYear,
                            season = parsed.season,
                            episode = parsed.episode,
                            hasNfo = nfoFile != null,
                            hasPoster = posterCandidate != null,
                            hasSubtitle = hasSubtitle,
                            posterFile = posterCandidate,
                            artVersion = posterCandidate?.lastModified() ?: 0L
                        )
                    )
                }
        }

        return results.sortedWith(
            compareBy(
                { it.mediaType.ordinal },
                { (it.scrapedTitle ?: it.parsedTitle).lowercase() },
                { it.season ?: 0 },
                { it.episode ?: 0 }
            )
        )
    }

    private fun findNfo(parent: File?, base: String, type: MediaType): File? {
        if (parent == null) return null
        val exact = File(parent, "$base.nfo")
        if (exact.exists()) return exact
        if (type == MediaType.MOVIE) {
            val movieNfo = File(parent, "movie.nfo")
            if (movieNfo.exists()) return movieNfo
        }
        return null
    }

    private fun readNfoSummary(nfoFile: File?): Pair<String?, Int?> {
        if (nfoFile == null || !nfoFile.exists()) return null to null
        return try {
            val content = nfoFile.readText(Charsets.UTF_8)
            val title = nfoTitleRegex.find(content)?.groupValues?.get(1)?.trim()?.let { unescapeXml(it) }
                ?.takeIf { it.isNotBlank() }
            val year = nfoYearRegex.find(content)?.groupValues?.get(1)?.toIntOrNull()
            title to year
        } catch (_: Exception) {
            null to null
        }
    }

    private fun unescapeXml(input: String): String = input
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&apos;", "'")

    private fun findPoster(parent: File?, base: String, type: MediaType): File? {
        if (parent == null) return null
        val candidates = mutableListOf(
            File(parent, "$base-poster.jpg"),
            File(parent, "$base-poster.png"),
            File(parent, "$base-poster.webp"),
            File(parent, "poster.jpg"),
            File(parent, "poster.png"),
            File(parent, "folder.jpg"),
            File(parent, "$base-thumb.jpg"),
            File(parent, "$base-thumb.png")
        )
        if (type == MediaType.TV_EPISODE) {
            val showRoot = NfoWriter.resolveShowRoot(parent)
            candidates.add(File(showRoot, "poster.jpg"))
            candidates.add(File(showRoot, "poster.png"))
        }
        return candidates.firstOrNull { it.exists() && it.length() > 0L }
    }

    private fun hasMatchingSubtitle(parent: File?, base: String): Boolean {
        if (parent == null) return false
        val files = parent.listFiles() ?: return false
        return files.any { f ->
            f.isFile &&
                f.extension.lowercase() in subtitleExtensions &&
                f.name.startsWith(base, ignoreCase = true)
        }
    }
}
