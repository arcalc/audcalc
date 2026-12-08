package com.arcalc.audcalc.data

import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.Track
import java.io.File

object PlaylistSerializer {

    fun exportM3u8(tracks: List<Track>): String {
        val sb = StringBuilder("#EXTM3U\n")
        for (t in tracks) {
            val secs = if (t.durationMs > 0L) t.durationMs / 1000L else -1L
            val label = if (t.artist.isBlank()) t.title else "${t.artist} - ${t.title}"
            sb.append("#EXTINF:$secs,$label\n")
            sb.append("${t.webUrl.ifBlank { t.id }}\n")
        }
        return sb.toString()
    }

    fun importM3u8(content: String): List<Track> {
        val out = mutableListOf<Track>()
        var pendingTitle = ""
        for (rawLine in content.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXTINF:")) {
                val comma = line.indexOf(',')
                if (comma >= 0) pendingTitle = line.substring(comma + 1).trim()
                continue
            }
            if (line.startsWith("#")) continue
            val isRemote = line.startsWith("http://") || line.startsWith("https://")
            val source = when {
                line.contains("music.youtube.com") -> Source.YouTubeMusic
                line.contains("youtube.com") || line.contains("youtu.be") -> Source.YouTube
                line.contains("soundcloud.com") -> Source.SoundCloud
                line.contains("spotify.com") -> Source.Spotify
                else -> Source.Local
            }
            val title = pendingTitle.ifBlank {
                if (isRemote) line else File(line).nameWithoutExtension
            }
            out.add(
                Track(
                    id = line.hashCode().toUInt().toString(16),
                    source = source,
                    title = title,
                    webUrl = line,
                    hasVideo = line.endsWith(".mp4", true) || line.endsWith(".mkv", true)
                )
            )
            pendingTitle = ""
        }
        return out
    }
}
