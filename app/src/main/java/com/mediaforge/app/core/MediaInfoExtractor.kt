package com.mediaforge.app.core

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import com.mediaforge.app.model.StreamDetails
import java.io.File

object MediaInfoExtractor {

    fun extract(file: File): StreamDetails {
        var width = 0
        var height = 0
        var videoCodec = ""
        var audioCodec = ""
        var audioChannels = 0
        var audioLanguage = "eng"
        var durationSeconds = 0L

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            durationSeconds = durationMs / 1000L
        } catch (_: Exception) {
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = if (format.containsKey(MediaFormat.KEY_MIME)) {
                    format.getString(MediaFormat.KEY_MIME) ?: ""
                } else {
                    ""
                }

                if (mime.startsWith("video/") && videoCodec.isEmpty()) {
                    videoCodec = mapVideoCodec(mime)
                    if (width == 0 && format.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = format.getInteger(MediaFormat.KEY_WIDTH)
                    }
                    if (height == 0 && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                        height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    }
                    if (durationSeconds == 0L && format.containsKey(MediaFormat.KEY_DURATION)) {
                        durationSeconds = format.getLong(MediaFormat.KEY_DURATION) / 1_000_000L
                    }
                } else if (mime.startsWith("audio/") && audioCodec.isEmpty()) {
                    audioCodec = mapAudioCodec(mime)
                    if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        audioChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    if (format.containsKey(MediaFormat.KEY_LANGUAGE)) {
                        val lang = format.getString(MediaFormat.KEY_LANGUAGE)
                        if (!lang.isNullOrBlank()) audioLanguage = lang
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }

        return StreamDetails(
            width = width,
            height = height,
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            audioChannels = audioChannels,
            audioLanguage = audioLanguage,
            durationSeconds = durationSeconds
        )
    }

    private fun mapVideoCodec(mime: String): String = when {
        mime.contains("hevc", true) || mime.contains("h265", true) -> "hevc"
        mime.contains("avc", true) || mime.contains("h264", true) -> "h264"
        mime.contains("av01", true) -> "av1"
        mime.contains("vp9", true) -> "vp9"
        mime.contains("mpeg4", true) -> "mpeg4"
        else -> mime.substringAfter("/").lowercase()
    }

    private fun mapAudioCodec(mime: String): String = when {
        mime.contains("mp4a", true) -> "aac"
        mime.contains("eac3", true) -> "eac3"
        mime.contains("ac3", true) -> "ac3"
        mime.contains("flac", true) -> "flac"
        mime.contains("opus", true) -> "opus"
        mime.contains("mpeg", true) -> "mp3"
        mime.contains("dts", true) -> "dts"
        else -> mime.substringAfter("/").lowercase()
    }
}
