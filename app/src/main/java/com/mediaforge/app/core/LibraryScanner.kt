package com.mediaforge.app.core

import com.mediaforge.app.model.MediaItem
import com.mediaforge.app.model.MediaType
import java.io.File
import java.util.UUID

object LibraryScanner {
    private val videoExtensions = setOf("mkv", "mp4", "avi", "mov", "wmv", "m4v", "webm", "ts")
    private val subtitleExtensions = setOf("srt", "ass", "ssa", "sub", "vtt")
    private val sampleRegex = Regex("""(?i)\bsample\b""")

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

                    val hasNfo = parent != null && (
                        File(parent, "$base.nfo").exists() ||
                            (parsed.mediaType == MediaType.MOVIE && File(parent, "movie.nfo").exists())
                        )

                    val posterCandidate = findPoster(parent, base)
                    val hasSubtitle = hasMatchingSubtitle(parent, base)

                    results.add(
                        MediaItem(
                            id = UUID.nameUUIDFromBytes(canonical.toByteArray()).toString(),
                            file = file,
                            mediaType = parsed.mediaType,
                            parsedTitle = parsed.title,
                            parsedYear = parsed.year,
                            season = parsed.season,
                            episode = parsed.episode,
                            hasNfo = hasNfo,
                            hasPoster = posterCandidate != null,
                            hasSubtitle = hasSubtitle,
                            posterFile = posterCandidate
                        )
                    )
                }
        }

        return results.sortedWith(compareBy({ it.mediaType.ordinal }, { it.parsedTitle.lowercase() }, { it.season ?: 0 }, { it.episode ?: 0 }))
    }

    private fun findPoster(parent: File?, base: String): File? {
        if (parent == null) return null
        val candidates = listOf(
            File(parent, "$base-poster.jpg"),
            File(parent, "$base-poster.png"),
            File(parent, "poster.jpg"),
            File(parent, "poster.png"),
            File(parent, "folder.jpg"),
            File(parent, "$base-thumb.jpg")
        )
        return candidates.firstOrNull { it.exists() }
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
