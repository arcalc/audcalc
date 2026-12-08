package com.arcalc.audcalc.providers

import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.Track

object ContentFilter {

    private val opts = setOf(RegexOption.IGNORE_CASE)

    private val musicWords = Regex(
        """\b(?:music|musique|musica|música|musik|muziek|müzik|muzik)\b|موسيق|музык|संगीत|音楽|音乐|音樂|음악""",
        opts
    )

    private val withoutMusic = Regex(
        """(?:بدون|دون|بلا)\s*(?:موسيق|[اإ]يقاع)|\bno[\s\-]*music\b|\bwithout\s+music\b|\bnon[\s\-]*music\b|\ba\s*cappella\b|\bacapella\b|\bvocals?\s+only\b|\bsans\s+musique\b|\bsin\s+m[uú]sica\b|\bohne\s+musik\b|без\s+музыки|\bm[uü]ziksiz\b""",
        opts
    )

    private val mahraganat = Regex("""مهرجان|موال|مواويل|mahragan(?:at)?|maww?al""", opts)

    private val safeNonMusic = Regex(
        """(?:قرآن|القرآن|تلاوة|تلاوات|سورة|مصحف|تجويد)|(?:محاضرة|محاضرات|درس|دروس|خطبة|فتوى|حديث|تفسير|فقه|عقيدة|سيرة)|(?:بودكاست|كتاب\s+صوتي|كتب\s+صوتية|وثائقي|أخبار|شرح|دورة)|\b(?:quran|qur'an|tilawah|surah|recitation|tajweed|lecture|sermon|khutbah|tafsir|hadith|islamic)\b|\b(?:podcast|audiobook|audio\s*book|news|documentary|tutorial|course|programming|linux|c\+\+|qt6?)\b""",
        opts
    )

    private val musicIndicators = Regex(
        """\b(?:official\s+(?:music\s+)?video|official\s+audio|lyric(?:s)?\s+video|music\s+video)\b|\b(?:remix|instrumental|karaoke|type\s+beat|dj\s+mix|lo-?fi|chillhop|synthwave)\b|\b(?:edm|hip\s*hop|rap\s+song|pop\s+song|rock\s+song|soundtrack|ost|bgm)\b|\b(?:feat\.?|ft\.?|cover\s+song|live\s+concert|symphony|orchestra|sonata|concerto)\b|(?:أغنية|أغاني|اغنية|اغاني|فيديو\s*كليب|كليب|طرب|ريمكس|عزف|دندنة|ألبوم\s+غنائي)""",
        opts
    )

    fun isMusicQuery(query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return false
        if (withoutMusic.containsMatchIn(q)) return false
        if (mahraganat.containsMatchIn(q)) return true
        if (musicWords.containsMatchIn(q)) return true
        if (safeNonMusic.containsMatchIn(q)) return false
        if (musicIndicators.containsMatchIn(q)) return true
        return false
    }

    fun isMusicTrack(track: Track): Boolean {
        val combined = "${track.title} ${track.album}"
        if (withoutMusic.containsMatchIn(combined)) return false
        if (mahraganat.containsMatchIn(combined) || mahraganat.containsMatchIn(track.artist)) return true
        if (musicWords.containsMatchIn(combined) || musicWords.containsMatchIn(track.category)) return true
        if (safeNonMusic.containsMatchIn(combined)) return false
        if (track.category.equals("Music", ignoreCase = true)) return true
        if (track.artist.endsWith(" - Topic", ignoreCase = true)) return true
        if (musicIndicators.containsMatchIn(combined)) return true
        if (track.source == Source.YouTubeMusic || track.source == Source.Spotify) return true
        return false
    }

    fun isBlockedTrack(track: Track): Boolean = isMusicTrack(track)

    fun filterTracks(tracks: List<Track>): List<Track> = tracks.filterNot { isBlockedTrack(it) }
}
