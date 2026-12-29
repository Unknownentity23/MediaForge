package com.mediaforge.app.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.mediaforge.app.data.ScraperClient
import com.mediaforge.app.model.AppSettings
import com.mediaforge.app.model.ArtSlot
import com.mediaforge.app.model.MediaItem
import com.mediaforge.app.model.MediaType
import java.io.File
import java.io.FileOutputStream

object ArtworkManager {

    fun resolveTargetFile(item: MediaItem, slot: ArtSlot, settings: AppSettings): File {
        val parent = item.file.parentFile ?: error("Video file has no parent folder")
        val base = item.file.nameWithoutExtension

        return if (item.mediaType == MediaType.MOVIE) {
            when (slot) {
                ArtSlot.POSTER -> if (settings.useMovieDotNfo) File(parent, "poster.jpg") else File(parent, "$base-poster.jpg")
                ArtSlot.FANART -> if (settings.useMovieDotNfo) File(parent, "fanart.jpg") else File(parent, "$base-fanart.jpg")
                ArtSlot.CLEARLOGO -> File(parent, "clearlogo.png")
                ArtSlot.LANDSCAPE -> File(parent, "landscape.jpg")
                ArtSlot.BANNER -> File(parent, "banner.jpg")
            }
        } else {
            val showRoot = NfoWriter.resolveShowRoot(parent)
            when (slot) {
                ArtSlot.POSTER -> File(showRoot, "poster.jpg")
                ArtSlot.FANART -> File(parent, "$base-thumb.jpg")
                ArtSlot.CLEARLOGO -> File(showRoot, "clearlogo.png")
                ArtSlot.LANDSCAPE -> File(showRoot, "landscape.jpg")
                ArtSlot.BANNER -> File(showRoot, "banner.jpg")
            }
        }
    }

    fun candidateFiles(item: MediaItem, slot: ArtSlot, settings: AppSettings): List<File> {
        val parent = item.file.parentFile ?: return emptyList()
        val base = item.file.nameWithoutExtension
        val target = resolveTargetFile(item, slot, settings)

        val extras = if (item.mediaType == MediaType.MOVIE) {
            when (slot) {
                ArtSlot.POSTER -> listOf(
                    File(parent, "$base-poster.jpg"),
                    File(parent, "$base-poster.png"),
                    File(parent, "$base-poster.webp"),
                    File(parent, "poster.jpg"),
                    File(parent, "poster.png"),
                    File(parent, "folder.jpg")
                )
                ArtSlot.FANART -> listOf(
                    File(parent, "$base-fanart.jpg"),
                    File(parent, "$base-fanart.png"),
                    File(parent, "fanart.jpg"),
                    File(parent, "fanart.png")
                )
                ArtSlot.CLEARLOGO -> listOf(
                    File(parent, "clearlogo.png"),
                    File(parent, "$base-clearlogo.png")
                )
                ArtSlot.LANDSCAPE -> listOf(
                    File(parent, "landscape.jpg"),
                    File(parent, "landscape.png"),
                    File(parent, "$base-landscape.jpg")
                )
                ArtSlot.BANNER -> listOf(
                    File(parent, "banner.jpg"),
                    File(parent, "banner.png"),
                    File(parent, "$base-banner.jpg")
                )
            }
        } else {
            val showRoot = NfoWriter.resolveShowRoot(parent)
            when (slot) {
                ArtSlot.POSTER -> listOf(
                    File(showRoot, "poster.jpg"),
                    File(showRoot, "poster.png"),
                    File(parent, "$base-poster.jpg")
                )
                ArtSlot.FANART -> listOf(
                    File(parent, "$base-thumb.jpg"),
                    File(parent, "$base-thumb.png"),
                    File(showRoot, "fanart.jpg")
                )
                ArtSlot.CLEARLOGO -> listOf(File(showRoot, "clearlogo.png"))
                ArtSlot.LANDSCAPE -> listOf(File(showRoot, "landscape.jpg"), File(showRoot, "landscape.png"))
                ArtSlot.BANNER -> listOf(File(showRoot, "banner.jpg"), File(showRoot, "banner.png"))
            }
        }

        return (listOf(target) + extras).distinctBy { it.absolutePath }
    }

    fun findExisting(item: MediaItem, slot: ArtSlot, settings: AppSettings): File? {
        return candidateFiles(item, slot, settings).firstOrNull { it.exists() && it.length() > 0L }
    }

    fun saveFromUri(
        context: Context,
        uri: Uri,
        item: MediaItem,
        slot: ArtSlot,
        settings: AppSettings
    ): Result<File> {
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: return Result.failure(IllegalStateException("Could not read selected image."))
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                ?: return Result.failure(IllegalArgumentException("Unsupported or corrupted image file."))
            val target = resolveTargetFile(item, slot, settings)
            writeBitmap(bitmap, target, slot)
            bitmap.recycle()
            cleanupAlternateExtensions(target)
            Result.success(target)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun saveFromUrl(
        scraperClient: ScraperClient,
        url: String,
        item: MediaItem,
        slot: ArtSlot,
        settings: AppSettings
    ): Result<File> {
        val cleanUrl = url.trim()
        if (!cleanUrl.startsWith("http://", true) && !cleanUrl.startsWith("https://", true)) {
            return Result.failure(IllegalArgumentException("Enter a valid http:// or https:// image URL."))
        }
        val target = resolveTargetFile(item, slot, settings)
        val temp = File(target.parentFile, ".tmp_art_${System.currentTimeMillis()}")
        return try {
            val ok = scraperClient.downloadFile(cleanUrl, temp)
            if (!ok || !temp.exists()) {
                return Result.failure(IllegalStateException("Download failed. Check the URL and network."))
            }
            val bitmap = BitmapFactory.decodeFile(temp.absolutePath)
                ?: return Result.failure(IllegalArgumentException("URL did not return a valid image."))
            writeBitmap(bitmap, target, slot)
            bitmap.recycle()
            cleanupAlternateExtensions(target)
            Result.success(target)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (temp.exists()) temp.delete()
        }
    }

    fun extractFrameFromVideo(
        item: MediaItem,
        slot: ArtSlot,
        settings: AppSettings,
        positionFraction: Float
    ): Result<File> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(item.file.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val timeUs = (durationMs * positionFraction.coerceIn(0.05f, 0.95f) * 1000L).toLong()
            val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L)
                ?: return Result.failure(IllegalStateException("Could not extract a frame from this video."))

            val target = resolveTargetFile(item, slot, settings)
            writeBitmap(frame, target, slot)
            frame.recycle()
            cleanupAlternateExtensions(target)
            Result.success(target)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun deleteArt(item: MediaItem, slot: ArtSlot, settings: AppSettings): Boolean {
        val target = resolveTargetFile(item, slot, settings)
        val existing = findExisting(item, slot, settings)
        var deleted = false
        if (target.exists() && target.delete()) deleted = true
        if (existing != null && existing.exists() && existing.delete()) deleted = true
        return deleted
    }

    private fun writeBitmap(bitmap: Bitmap, target: File, slot: ArtSlot) {
        target.parentFile?.mkdirs()
        val format = if (slot == ArtSlot.CLEARLOGO) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
        val quality = if (slot == ArtSlot.CLEARLOGO) 100 else 92
        FileOutputStream(target).use { out ->
            bitmap.compress(format, quality, out)
            out.flush()
        }
        target.setLastModified(System.currentTimeMillis())
    }

    private fun cleanupAlternateExtensions(target: File) {
        val parent = target.parentFile ?: return
        val base = target.nameWithoutExtension
        val keepExt = target.extension.lowercase()
        listOf("jpg", "jpeg", "png", "webp")
            .filter { it != keepExt }
            .forEach { ext ->
                val alt = File(parent, "$base.$ext")
                if (alt.exists()) alt.delete()
            }
    }
}
