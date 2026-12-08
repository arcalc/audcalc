package com.arcalc.audcalc.providers

import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.Track

object ContentFilter {

    private val opts = setOf(RegexOption.IGNORE_CASE)

    private val musicWords = Regex(
        """\b(?:music|musique|musica|música|musik|muziek|müzik|muzik|song|songs|album|single)\b|موسيق|أغنية|أغاني|اغنية|اغاني|музык|संगीत|音楽|音乐|音樂|음악""",
        opts
    )

    private val withoutMusic = Regex(
        """(?:بدون|دون|بلا)\s*(?:موسيق|[اإ]يقاع|معازف)|(?:دف\s*فقط|نشيد\s+بدون\s+إيقاع)|\bno[\s\-]*music\b|\bwithout\s+music\b|\bnon[\s\-]*music\b|\ba\s*cappella\b|\bacapella\b|\bvocals?\s+only\b|\bsans\s+musique\b|\bsin\s+m[uú]sica\b|\bohne\s+musik\b|без\s+музыки|\bm[uü]ziksiz\b""",
        opts
    )

    private val mahraganat = Regex("""مهرجان(?:ات)?|موال|مواويل|mahragan(?:at)?|maww?al""", opts)

    private val safeNonMusic = Regex(
        """(?:القرآن\s*الكريم|قرآن|القرآن|تلاوة|تلاوات|سورة|المصحف|مرتل|مجود|تجويد)|(?:محاضرة|محاضرات|درس|دروس|خطبة|فتوى|حديث|تفسير|فقه|عقيدة|سيرة)|(?:بودكاست|كتاب\s+صوتي|كتب\s+صوتية|وثائقي|أخبار|شرح|دورة|أصوات\s+الطبيعة|ضوضاء\s+بيضاء)|\b(?:quran|qur'an|tilawah|surah|recitation|tajweed|lecture|sermon|khutbah|tafsir|hadith|islamic)\b|\b(?:podcast|audiobook|audio\s*book|news|documentary|tutorial|course|programming|linux|c\+\+|qt6?|nature\s+sounds|white\s+noise|rain\s+sounds)\b""",
        opts
    )

    private val musicIndicators = Regex(
        """\b(?:official\s+(?:music\s+)?video|official\s+audio|lyric(?:s)?\s+video|music\s+video|vevo|records|record\s+label)\b|\b(?:remix|instrumental|karaoke|type\s+beat|dj\s+mix|lo-?fi|chillhop|synthwave|beats)\b|\b(?:pop|rock|hip\s*hop|rap|edm|trap|jazz|classical|orchestra|symphony|sonata|concerto|soundtrack|ost|bgm)\b|\b(?:guitar|piano|drums|violin|oud|cello|sax(?:ophone)?|flute|trumpet|beat|cover\s+song|live\s+concert|feat\.?|ft\.?)\b|(?:عزف|بيانو|جيتار|عود|كمان|طبلة|إيقاع|ريمكس|طرب|فيديو\s*كليب|كليب|ألبوم\s+غنائي|توزيع\s+موسيقي|بدون\s+كلمات)""",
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

    fun isMusicTrack(track: Track, allowLocalBypass: Boolean = false): Boolean {
        if (allowLocalBypass && track.source == Source.Local) return false
        val combined = "${track.title} ${track.album} ${track.artist} ${track.category}"
        if (withoutMusic.containsMatchIn(combined)) return false
        if (mahraganat.containsMatchIn(combined)) return true
        if (safeNonMusic.containsMatchIn(track.title) || safeNonMusic.containsMatchIn(track.category)) {
            if (!musicIndicators.containsMatchIn(track.title) && !musicWords.containsMatchIn(track.title)) {
                return false
            }
        }
        if (musicWords.containsMatchIn(track.title) || musicWords.containsMatchIn(track.category)) return true
        if (track.category.equals("Music", ignoreCase = true)) return true
        if (track.artist.endsWith(" - Topic", ignoreCase = true)) return true
        if (track.artist.contains("VEVO", ignoreCase = true)) return true
        if (musicIndicators.containsMatchIn(combined)) return true
        if (track.source == Source.YouTubeMusic || track.source == Source.Spotify) return true
        return false
    }

    fun isBlockedTrack(track: Track): Boolean = isMusicTrack(track, allowLocalBypass = false)

    fun filterTracks(tracks: List<Track>): List<Track> = tracks.filterNot { isBlockedTrack(it) }
}
