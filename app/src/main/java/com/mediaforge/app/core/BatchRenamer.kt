package com.mediaforge.app.core

import com.mediaforge.app.model.AppSettings
import com.mediaforge.app.model.MediaItem
import com.mediaforge.app.model.MediaType
import com.mediaforge.app.model.RenamePreviewItem
import com.mediaforge.app.model.ScraperSource
import java.io.File
import java.util.Locale

object BatchRenamer {
    private val sidecarExts = listOf(".nfo", ".srt", ".ass", ".ssa", ".sub", ".vtt")
    private val sharedArtNames = listOf(
        "poster.jpg", "poster.png", "fanart.jpg", "fanart.png",
        "clearlogo.png", "landscape.jpg", "banner.jpg", "movie.nfo"
    )

    fun renameSingleToTitle(item: MediaItem, rawNewTitle: String): Result<File> {
        val parent = item.file.parentFile
            ?: return Result.failure(IllegalStateException("Video has no parent folder."))
        val cleanBase = sanitize(rawNewTitle)
        if (cleanBase.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a valid filename."))
        }

        val src = item.file
        val ext = src.extension
        val targetName = if (ext.isNotBlank()) "$cleanBase.$ext" else cleanBase
        val dst = File(parent, targetName)

        if (src.absolutePath == dst.absolutePath) {
            return Result.success(src)
        }
        if (dst.exists() && !src.absolutePath.equals(dst.absolutePath, ignoreCase = true)) {
            return Result.failure(IllegalStateException("A file named \"$targetName\" already exists."))
        }

        val oldBase = src.nameWithoutExtension
        val moved = src.renameTo(dst) || copyAndDelete(src, dst)
        if (!moved) {
            return Result.failure(IllegalStateException("Storage refused to rename this file."))
        }

        val siblings = parent.listFiles() ?: emptyArray()
        for (sibling in siblings) {
            if (!sibling.isFile) continue
            val name = sibling.name
            if (name.startsWith(oldBase, ignoreCase = false) && name != dst.name) {
                val suffix = name.removePrefix(oldBase)
                if (isSidecarSuffix(suffix)) {
                    val newSidecar = File(parent, "$cleanBase$suffix")
                    if (!newSidecar.exists()) sibling.renameTo(newSidecar)
                }
            }
        }

        return Result.success(dst)
    }

    fun buildPreview(items: List<MediaItem>, settings: AppSettings): List<RenamePreviewItem> {
        return items.mapNotNull { item ->
            val rootFolder = findRootFolder(item.file, settings.mediaFolders) ?: item.file.parentFile ?: return@mapNotNull null
            val targetRelPath = formatTemplate(item, settings)
            val targetFile = File(rootFolder, targetRelPath)
            val willChange = try {
                targetFile.canonicalPath != item.file.canonicalPath
            } catch (_: Exception) {
                targetFile.absolutePath != item.file.absolutePath
            }
            RenamePreviewItem(
                item = item,
                targetFile = targetFile,
                targetFolder = targetFile.parentFile ?: rootFolder,
                willChange = willChange
            )
        }
    }

    fun execute(previews: List<RenamePreviewItem>): Pair<Int, Int> {
        var success = 0
        var failed = 0

        for (preview in previews) {
            if (!preview.willChange) continue
            try {
                val src = preview.item.file
                val dst = preview.targetFile
                val oldParent = src.parentFile
                val oldBase = src.nameWithoutExtension
                val newBase = dst.nameWithoutExtension

                dst.parentFile?.mkdirs()
                if (dst.exists()) {
                    failed++
                    continue
                }

                val moved = src.renameTo(dst) || copyAndDelete(src, dst)
                if (!moved) {
                    failed++
                    continue
                }

                if (oldParent != null) {
                    val siblings = oldParent.listFiles() ?: emptyArray()
                    for (sibling in siblings) {
                        if (!sibling.isFile) continue
                        val name = sibling.name
                        if (name.startsWith(oldBase, ignoreCase = false)) {
                            val suffix = name.removePrefix(oldBase)
                            if (isSidecarSuffix(suffix)) {
                                val newSidecar = File(dst.parentFile, "$newBase$suffix")
                                if (!newSidecar.exists()) sibling.renameTo(newSidecar)
                            }
                        } else if (
                            preview.item.mediaType == MediaType.MOVIE &&
                            name.lowercase() in sharedArtNames &&
                            oldParent.absolutePath != dst.parentFile?.absolutePath
                        ) {
                            val newArt = File(dst.parentFile, name)
                            if (!newArt.exists()) sibling.renameTo(newArt)
                        }
                    }

                    if (oldParent.listFiles().isNullOrEmpty() && oldParent.absolutePath != dst.parentFile?.absolutePath) {
                        oldParent.delete()
                    }
                }
                success++
            } catch (_: Exception) {
                failed++
            }
        }
        return success to failed
    }

    private fun isSidecarSuffix(suffix: String): Boolean {
        val lower = suffix.lowercase(Locale.US)
        return sidecarExts.any { lower.endsWith(it) } ||
            lower.startsWith("-poster.") ||
            lower.startsWith("-fanart.") ||
            lower.startsWith("-thumb.") ||
            lower.startsWith("-clearlogo.") ||
            lower.startsWith("-landscape.") ||
            lower.startsWith("-banner.")
    }

    private fun copyAndDelete(src: File, dst: File): Boolean {
        return try {
            src.inputStream().use { input ->
                dst.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            src.delete()
        } catch (_: Exception) {
            dst.delete()
            false
        }
    }

    private fun findRootFolder(file: File, configuredFolders: List<String>): File? {
        val path = file.absolutePath
        val match = configuredFolders
            .sortedByDescending { it.length }
            .firstOrNull { path.startsWith(it) }
        return match?.let { File(it) }
    }

    private fun formatTemplate(item: MediaItem, settings: AppSettings): String {
        val meta = item.metadata
        val title = sanitize(meta?.title ?: item.scrapedTitle ?: item.parsedTitle)
        val year = (meta?.year ?: item.scrapedYear ?: item.parsedYear)?.toString() ?: "Unknown"
        val studio = sanitize(meta?.studios?.firstOrNull() ?: "Unknown Studio")
        val date = sanitize(meta?.premiered?.takeIf { it.isNotBlank() } ?: year)
        val performers = sanitize(meta?.cast?.take(3)?.joinToString(", ") { it.name }.orEmpty())
        val res = item.streamDetails?.resolutionLabel?.takeIf { it.isNotBlank() } ?: ""
        val vcodec = item.streamDetails?.videoCodec?.uppercase(Locale.US) ?: ""
        val ext = item.file.extension.lowercase(Locale.US)

        var template = when {
            meta != null && meta.source != ScraperSource.TMDB -> settings.tpdbTemplate
            item.mediaType == MediaType.MOVIE -> settings.movieTemplate
            else -> settings.tvTemplate
        }
        val season = meta?.seasonNumber ?: item.season ?: 1
        val episode = meta?.episodeNumber ?: item.episode ?: 1
        val epTitle = sanitize(meta?.episodeTitle ?: "Episode $episode")

        template = template
            .replace("{title}", title)
            .replace("{show}", title)
            .replace("{year}", year)
            .replace("{studio}", studio)
            .replace("{date}", date)
            .replace("{performers}", performers)
            .replace("{season2}", String.format(Locale.US, "%02d", season))
            .replace("{episode2}", String.format(Locale.US, "%02d", episode))
            .replace("{season}", season.toString())
            .replace("{episode}", episode.toString())
            .replace("{epTitle}", epTitle)
            .replace("{res}", res)
            .replace("{vcodec}", vcodec)
            .replace("{ext}", ext)

        template = template
            .replace(Regex("""\[\s*]"""), "")
            .replace(Regex("""\(\s*\)"""), "")
            .replace(Regex("""\s+"""), " ")
            .replace(" .", ".")
            .replace("/ ", "/")
            .replace(" /", "/")
            .replace(Regex("""-\s*\."""), ".")

        return template.trim().trimStart('/')
    }

    fun sanitize(input: String): String {
        return input
            .replace(Regex("""[\\/:*?"<>|]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }
}
