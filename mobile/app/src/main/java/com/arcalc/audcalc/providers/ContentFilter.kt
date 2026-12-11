package com.arcalc.audcalc.providers

import android.content.Context
import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

data class BlocklistStatus(
    val version: String = "3.5.0",
    val blockedChannelCount: Int = 387,
    val keywordCount: Int = 180,
    val lastUpdated: String = "",
    val isSyncing: Boolean = false,
    val lastError: String = ""
) {
    val channelCount: Int get() = blockedChannelCount
}

private data class ConditionalArtistRule(
    val namesNormalized: Set<String>,
    val positiveHints: Set<String>,
    val negativeHints: Set<String>,
    val requirePositiveQuranInTitle: Boolean
)

object ContentFilter {

    private const val REMOTE_BLOCKLIST_URL =
        "https://raw.githubusercontent.com/arcalc/audcalc/main/blocklist/blocked_channels.json"
    private const val CACHE_FILE = "blocked_channels_cache.json"
    private const val ASSET_FILE = "blocked_channels.json"
    private const val PREFS_NAME = "audcalc_blocklist"
    private const val KEY_ETAG = "etag"

    private val opts = setOf(RegexOption.IGNORE_CASE)
    private val tashkeelRegex = Regex("""[\u064B-\u065F\u0670]""")
    private val ytChannelIdRegex = Regex("""/channel/(UC[A-Za-z0-9_-]{22})""")
    private val ytHandleRegex = Regex("""(?:^|/)(@[A-Za-z0-9_.-]{2,})""")

    private val syncHttp = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _status = MutableStateFlow(BlocklistStatus())
    val status: StateFlow<BlocklistStatus> = _status.asStateFlow()

    @Volatile private var blockedChannelIds: Set<String> = emptySet()
    @Volatile private var blockedHandles: Set<String> = emptySet()
    @Volatile private var normalizedArtistPhrases: List<Regex> = emptyList()
    @Volatile private var dynamicKeywords: Set<String> = emptySet()
    @Volatile private var dynamicWhitelist: Set<String> = emptySet()
    @Volatile private var conditionalArtists: List<ConditionalArtistRule> = emptyList()
    @Volatile private var neverBlockSingleNames: Set<String> = emptySet()
    @Volatile private var customBlockedPhrases: List<Regex> = emptyList()

    fun setCustomBlockedTerms(terms: List<String>) {
        customBlockedPhrases = terms.mapNotNull { t ->
            val clean = normalizeArabic(t)
            if (clean.length >= 2 && !neverBlockSingleNames.contains(clean)) {
                compileWholePhraseRegex(clean)
            } else {
                null
            }
        }
    }

    fun normalizeArabic(input: String): String {
        return input.lowercase()
            .replace(tashkeelRegex, "")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .trim()
    }

    private fun compileWholePhraseRegex(phrase: String): Regex {
        return Regex("""(^|[^\p{L}\p{N}])""" + Regex.escape(phrase) + """($|[^\p{L}\p{N}])""")
    }

    private val builtInChannels = setOf(
        "rotana", "mazzika", "nogoum fm", "nogoumfm", "melody hits", "100copies",
        "mahraganat", "amr diab", "tamer hosny", "cairokee", "wegz", "marwan pablo",
        "hassan shakosh", "hamo bika", "essam sasa", "omar kamal", "mohamed ramadan",
        "sherine", "elissa", "nancy ajram", "vevo", "sony music", "universal music",
        "warner music", "atlantic records", "spinnin' records", "spinninrecords",
        "monstercat", "nocopyrightsounds", "t-series", "tseries", "zee music",
        "hybe labels", "hybelabels", "smtown", "yg entertainment", "jyp entertainment"
    )
    private val builtInPhraseRegexes: List<Regex> = builtInChannels.map { compileWholePhraseRegex(it) }

    private val musicWords = Regex(
        """\b(?:music|musique|musica|música|musik|muziek|müzik|muzik|song|songs|album|single|chanson|chansons|cancion|canciones|canción|lied|lieder|sarki|sarkilar|şarkı|şarkılar|gaana|gana|geet|lagu|konser|concierto|konzert)\b|موسيق|أغنية|أغاني|اغنية|اغاني|اغنيه|أغنيه|گانا|گیت|آهنگ|ترانه|موزیک|песня|песни|музык|संगीत|गीत|गाना|音楽|歌|音乐|音樂|歌曲|음악|노래""",
        opts
    )

    private val withoutMusic = Regex(
        """(?:بدون|دون|بلا)\s*(?:موسيق|[اإ]يقاع|معازف)|(?:دف\s*فقط|نشيد\s+بدون\s+إيقاع)|\bno[\s\-]*music\b|\bwithout\s+music\b|\bnon[\s\-]*music\b|\ba\s*cappella\b|\bacapella\b|\bvocals?\s+only\b|\bsans\s+musique\b|\bsin\s+m[uú]sica\b|\bohne\s+musik\b|без\s+музыки|\bm[uü]ziksiz\b""",
        opts
    )

    private val mahraganat = Regex(
        """مهرجان(?:ات)?|موال|مواويل|\bmahragan(?:at)?\b|\bmaww?al\b|\bfestival\b""",
        opts
    )

    private val safeNonMusic = Regex(
        """(?:القرآن\s*الكريم|قرآن|القرآن|تلاوة|تلاوات|سورة|المصحف|مرتل|مجود|تجويد|نشيد\s+إسلامي|انشودة\s+دينية)|(?:محاضرة|محاضرات|درس|دروس|خطبة|فتوى|حديث|تفسير|فقه|عقيدة|سيرة|صحيح\s+مسلم|حصن\s+المسلم)|(?:بودكاست|كتاب\s+صوتي|كتب\s+صوتية|وثائقي|أخبار|شرح|دورة|أصوات\s+الطبيعة|ضوضاء\s+بيضاء)|\b(?:quran|qur'an|tilawah|surah|recitation|tajweed|nasheed|lecture|sermon|khutbah|tafsir|hadith|islamic|sahih\s+muslim|hisn\s+al-muslim)\b|\b(?:podcast|audiobook|audio\s*book|news|documentary|tutorial|course|programming|linux|c\+\+|qt6?|nature\s+sounds|white\s+noise|rain\s+sounds)\b""",
        opts
    )

    private val musicIndicators = Regex(
        """\b(?:official\s+(?:music\s+)?video|official\s+audio|lyric(?:s)?\s+video|music\s+video|vevo|records|record\s+label|clip\s+officiel|musikvideo)\b|\b(?:remix|instrumental|karaoke|type\s+beat|dj\s+mix|dj|lo-?fi|chillhop|synthwave|beat|beats)\b|\b(?:pop|rock|hip\s*hop|hip-hop|rap|edm|trap|jazz|classical|orchestra|symphony|sonata|concerto|soundtrack|ost|bgm|dangdut|koplo|schlager)\b|\b(?:guitar|piano|drums|violin|oud|cello|sax(?:ophone)?|flute|trumpet|cover\s+song|live\s+concert|concert|feat\.?|ft\.?)\b|(?:عزف|بيانو|جيتار|عود|كمان|طبلة|إيقاع|ريمكس|طرب|فيديو\s*كليب|كليب|ألبوم\s+غنائي|توزيع\s+موسيقي|بدون\s+كلمات|دندنة|دي\s*جي|كاريوكي|концерт|콘서트|演唱会)""",
        opts
    )

    private fun compareSemver(a: String, b: String): Int {
        val pa = a.trim().split('.').map { it.toIntOrNull() ?: 0 }
        val pb = b.trim().split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    fun loadCachedBlocklist(context: Context) {
        val assetJson = runCatching {
            context.assets.open(ASSET_FILE).bufferedReader().use { it.readText() }
        }.getOrNull()

        val cacheFile = File(context.filesDir, CACHE_FILE)
        val cacheJson = if (cacheFile.exists()) runCatching { cacheFile.readText() }.getOrNull() else null

        val chosen = when {
            assetJson != null && cacheJson != null -> {
                val assetVer = runCatching { JSONObject(assetJson).optString("version", "0.0.0") }.getOrDefault("0.0.0")
                val cacheVer = runCatching { JSONObject(cacheJson).optString("version", "0.0.0") }.getOrDefault("0.0.0")
                if (compareSemver(cacheVer, assetVer) >= 0) cacheJson else assetJson
            }
            cacheJson != null -> cacheJson
            else -> assetJson
        }

        if (chosen != null) {
            runCatching { parseAndApplyJson(chosen) }
        }
    }

    suspend fun syncRemoteBlocklist(context: Context, force: Boolean = false): Boolean =
        withContext(Dispatchers.IO) {
            _status.value = _status.value.copy(isSyncing = true, lastError = "")
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val etag = if (force) "" else prefs.getString(KEY_ETAG, "").orEmpty()

            val ok = runCatching {
                val reqBuilder = Request.Builder()
                    .url(REMOTE_BLOCKLIST_URL)
                    .header("User-Agent", "audcalc/3.5.0")
                if (etag.isNotBlank()) {
                    reqBuilder.header("If-None-Match", etag)
                }
                syncHttp.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 304) {
                        return@runCatching true
                    }
                    if (!resp.isSuccessful) {
                        _status.value = _status.value.copy(lastError = "HTTP ${resp.code}")
                        return@runCatching false
                    }
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) return@runCatching false
                    parseAndApplyJson(body)
                    File(context.filesDir, CACHE_FILE).writeText(body)
                    val newEtag = resp.header("ETag").orEmpty()
                    if (newEtag.isNotBlank()) {
                        prefs.edit().putString(KEY_ETAG, newEtag).apply()
                    }
                    true
                }
            }.onFailure {
                _status.value = _status.value.copy(lastError = it.localizedMessage ?: "Sync failed")
            }.getOrDefault(false)

            _status.value = _status.value.copy(isSyncing = false)
            ok
        }

    private fun parseAndApplyJson(raw: String) {
        val root = JSONObject(raw)
        val version = root.optString("version", "3.5.0")
        val updatedAt = root.optString("updated_at", "")

        val neverSingle = HashSet<String>()
        val rulesObj = root.optJSONObject("matching_priority_rules")
        val neverArr = rulesObj?.optJSONArray("never_block_single_first_names")
        if (neverArr != null) {
            for (i in 0 until neverArr.length()) {
                val n = normalizeArabic(neverArr.optString(i))
                if (n.isNotEmpty()) neverSingle.add(n)
            }
        }

        val wlSet = HashSet<String>()
        val wlObj = root.optJSONObject("safe_whitelist_keywords")
        if (wlObj != null) {
            val langs = wlObj.keys()
            while (langs.hasNext()) {
                val arr = wlObj.optJSONArray(langs.next()) ?: continue
                for (i in 0 until arr.length()) {
                    val w = normalizeArabic(arr.optString(i))
                    if (w.length >= 2) wlSet.add(w)
                }
            }
        }

        val kwSet = HashSet<String>()
        val kwObj = root.optJSONObject("blocked_keywords_multilingual")
        if (kwObj != null) {
            val langs = kwObj.keys()
            while (langs.hasNext()) {
                val arr = kwObj.optJSONArray(langs.next()) ?: continue
                for (i in 0 until arr.length()) {
                    val kw = normalizeArabic(arr.optString(i))
                    if (kw.length >= 2) kwSet.add(kw)
                }
            }
        }

        val condList = mutableListOf<ConditionalArtistRule>()
        val condArr = root.optJSONArray("conditional_quran_only_artists")
        if (condArr != null) {
            for (i in 0 until condArr.length()) {
                val o = condArr.optJSONObject(i) ?: continue
                val names = HashSet<String>()
                listOf(o.optString("name_ar"), o.optString("name_en")).forEach { nm ->
                    val norm = normalizeArabic(nm)
                    if (norm.length >= 2 && !neverSingle.contains(norm)) names.add(norm)
                }
                o.optJSONArray("aliases")?.let { aliases ->
                    for (j in 0 until aliases.length()) {
                        val norm = normalizeArabic(aliases.optString(j))
                        if (norm.length >= 2 && !neverSingle.contains(norm)) names.add(norm)
                    }
                }
                val pos = HashSet<String>()
                o.optJSONArray("positive_quran_hints")?.let { arr ->
                    for (j in 0 until arr.length()) {
                        val h = normalizeArabic(arr.optString(j))
                        if (h.isNotEmpty()) pos.add(h)
                    }
                }
                val neg = HashSet<String>()
                o.optJSONArray("negative_music_hints")?.let { arr ->
                    for (j in 0 until arr.length()) {
                        val h = normalizeArabic(arr.optString(j))
                        if (h.isNotEmpty()) neg.add(h)
                    }
                }
                if (names.isNotEmpty()) {
                    condList.add(
                        ConditionalArtistRule(
                            namesNormalized = names,
                            positiveHints = pos,
                            negativeHints = neg,
                            requirePositiveQuranInTitle = o.optBoolean("require_positive_quran_in_title", true)
                        )
                    )
                }
            }
        }

        val idSet = HashSet<String>()
        val handleSet = HashSet<String>()
        val phraseSet = HashSet<String>()
        var channelEntries = 0
        val chArr = root.optJSONArray("blocked_channels")
        if (chArr != null) {
            channelEntries = chArr.length()
            for (i in 0 until chArr.length()) {
                val o = chArr.optJSONObject(i) ?: continue
                val cid = o.optString("channel_id").trim()
                if (cid.isNotEmpty()) idSet.add(cid)

                val handle = o.optString("handle").trim().lowercase()
                if (handle.isNotEmpty()) {
                    handleSet.add(if (handle.startsWith("@")) handle else "@$handle")
                }

                val candidates = mutableListOf(
                    o.optString("name"),
                    o.optString("name_ar"),
                    o.optString("name_en")
                )
                o.optJSONArray("aliases")?.let { arr ->
                    for (j in 0 until arr.length()) candidates.add(arr.optString(j))
                }
                for (rawVal in candidates) {
                    val norm = normalizeArabic(rawVal)
                    if (norm.length >= 3 && !neverSingle.contains(norm)) {
                        phraseSet.add(norm)
                    }
                }
            }
        }

        val phrasesObj = root.optJSONObject("blocked_artist_phrases")
        if (phrasesObj != null) {
            val langs = phrasesObj.keys()
            while (langs.hasNext()) {
                val arr = phrasesObj.optJSONArray(langs.next()) ?: continue
                for (i in 0 until arr.length()) {
                    val norm = normalizeArabic(arr.optString(i))
                    if (norm.length >= 3 && !neverSingle.contains(norm)) {
                        phraseSet.add(norm)
                    }
                }
            }
        }

        val compiledPhrases = phraseSet.map { compileWholePhraseRegex(it) }

        neverBlockSingleNames = neverSingle
        dynamicWhitelist = wlSet
        dynamicKeywords = kwSet
        conditionalArtists = condList
        blockedChannelIds = idSet
        blockedHandles = handleSet
        normalizedArtistPhrases = compiledPhrases

        _status.value = _status.value.copy(
            version = version,
            blockedChannelCount = maxOf(channelEntries, builtInChannels.size),
            keywordCount = kwSet.size.coerceAtLeast(180),
            lastUpdated = updatedAt,
            lastError = ""
        )
    }

    private fun extractChannelId(track: Track): String? {
        if (track.channelId.isNotBlank()) return track.channelId.trim()
        return ytChannelIdRegex.find(track.webUrl)?.groupValues?.getOrNull(1)
    }

    private fun extractChannelHandle(track: Track): String? {
        if (track.channelHandle.isNotBlank()) {
            val h = track.channelHandle.trim().lowercase()
            return if (h.startsWith("@")) h else "@$h"
        }
        val fromArtist = track.artist.trim().lowercase()
        if (fromArtist.startsWith("@") && !fromArtist.contains(' ')) return fromArtist
        return ytHandleRegex.find(track.webUrl)?.groupValues?.getOrNull(1)?.lowercase()
    }

    private fun hasGeneralMusicKeyword(combinedNorm: String): Boolean {
        if (musicWords.containsMatchIn(combinedNorm)) return true
        if (mahraganat.containsMatchIn(combinedNorm)) return true
        if (musicIndicators.containsMatchIn(combinedNorm)) return true
        val kws = dynamicKeywords
        if (kws.isEmpty()) return false
        return kws.any { kw ->
            if (kw.all { it.isLetterOrDigit() && it.code < 128 }) {
                Regex("""\b${Regex.escape(kw)}\b""", opts).containsMatchIn(combinedNorm)
            } else {
                combinedNorm.contains(kw)
            }
        }
    }

    private fun matchesSafeWhitelist(text: String): Boolean {
        if (safeNonMusic.containsMatchIn(text)) return true
        val norm = normalizeArabic(text)
        return dynamicWhitelist.any { norm.contains(it) }
    }

    fun isMusicQuery(query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return false
        val normQ = normalizeArabic(q)
        if (withoutMusic.containsMatchIn(q)) return false
        if (matchesSafeWhitelist(q) && !mahraganat.containsMatchIn(q) && !musicWords.containsMatchIn(q)) {
            return false
        }
        if (normalizedArtistPhrases.any { it.containsMatchIn(normQ) } ||
            builtInPhraseRegexes.any { it.containsMatchIn(normQ) } ||
            customBlockedPhrases.any { it.containsMatchIn(normQ) }
        ) {
            return true
        }
        return hasGeneralMusicKeyword(normQ)
    }

    fun isMusicTrack(track: Track, allowLocalBypass: Boolean = false): Boolean {
        if (allowLocalBypass && track.source == Source.Local) return false

        // 1. Exact YouTube Channel ID or @handle check
        val cid = extractChannelId(track)
        if (!cid.isNullOrBlank() && cid in blockedChannelIds) return true
        val handle = extractChannelHandle(track)
        if (!handle.isNullOrBlank() && handle in blockedHandles) return true

        val normTitle = normalizeArabic(track.title)
        val normArtist = normalizeArabic(track.artist)
        val normAlbum = normalizeArabic(track.album)
        val normCategory = normalizeArabic(track.category)
        val combined = "$normTitle $normArtist $normAlbum $normCategory"

        // 2. Conditional Quran-Only Artists (Repentant singers -> show Quran recitations ONLY)
        for (repentant in conditionalArtists) {
            if (repentant.namesNormalized.any { combined.contains(it) }) {
                if (repentant.negativeHints.any { combined.contains(it) } ||
                    hasGeneralMusicKeyword(combined)
                ) {
                    return true
                }
                val hasQuranInTitle = repentant.positiveHints.any { normTitle.contains(it) } ||
                    safeNonMusic.containsMatchIn(track.title)
                return !hasQuranInTitle
            }
        }

        // 3. Full Arabic & English Artist Phrases across BOTH title AND artist/uploader!
        // Blocks SoundCloud ("عيشالك اليسا" by random uploader) & Spotify ("Wayah" by "Amr Diab")
        if (normalizedArtistPhrases.any { it.containsMatchIn(normTitle) || it.containsMatchIn(normArtist) } ||
            builtInPhraseRegexes.any { it.containsMatchIn(normTitle) || it.containsMatchIn(normArtist) } ||
            customBlockedPhrases.any { it.containsMatchIn(normTitle) || it.containsMatchIn(normArtist) }
        ) {
            return true
        }

        // 4. Safe Whitelist (Quran recitations, Sahih Muslim, Hisn Al-Muslim, "بدون موسيقى", etc.)
        if (withoutMusic.containsMatchIn(track.title) || withoutMusic.containsMatchIn(combined)) {
            return false
        }
        if (matchesSafeWhitelist(track.title) || matchesSafeWhitelist(track.category)) {
            if (!musicIndicators.containsMatchIn(track.title) &&
                !musicWords.containsMatchIn(track.title) &&
                !mahraganat.containsMatchIn(track.title)
            ) {
                return false
            }
        }

        // 5. Multilingual Music Keywords & platform/metadata signals
        if (track.category.equals("Music", ignoreCase = true)) return true
        if (track.artist.endsWith(" - Topic", ignoreCase = true)) return true
        if (track.artist.contains("VEVO", ignoreCase = true)) return true
        if (track.source == Source.YouTubeMusic) return true
        return hasGeneralMusicKeyword(combined)
    }

    fun isBlockedTrack(track: Track): Boolean = isMusicTrack(track, allowLocalBypass = false)

    fun filterTracks(tracks: List<Track>): List<Track> = tracks.filterNot { isBlockedTrack(it) }
}
