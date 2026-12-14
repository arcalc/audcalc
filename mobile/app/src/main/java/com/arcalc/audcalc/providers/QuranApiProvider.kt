package com.arcalc.audcalc.providers

import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class SurahMeta(
    val number: Int,
    val nameAr: String,
    val nameEn: String,
    val ayahs: Int,
    val revelationType: String,
    val juzStart: Int
)

data class JuzMeta(
    val number: Int,
    val nameAr: String,
    val nameEn: String,
    val startSurah: Int,
    val startAyah: Int
)

data class FeaturedReciter(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val riwayah: String,
    val style: String,
    val serverUrl: String
) {
    fun toQuranReciter(): QuranReciter = QuranReciter(
        id = id,
        nameAr = nameAr,
        nameEn = nameEn,
        styleAr = riwayah,
        styleEn = style,
        serverBaseUrl = serverUrl
    )
}

object QuranApiProvider {
    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    val featuredReciters: List<FeaturedReciter> = listOf(
        FeaturedReciter("minshawi", "محمد صديق المنشاوي", "Mohamed Siddiq Al-Minshawi", "Hafs", "Murattal", "https://server10.mp3quran.net/minsh/"),
        FeaturedReciter("husary", "محمود خليل الحصري", "Mahmoud Khalil Al-Husary", "Hafs", "Murattal", "https://server13.mp3quran.net/husr/"),
        FeaturedReciter("basit", "عبد الباسط عبد الصمد", "Abdul Basit Abdul Samad", "Hafs", "Mujawwad", "https://server7.mp3quran.net/basit/Almusshaf-Al-Mojawwad/"),
        FeaturedReciter("alafasy", "مشاري راشد العفاسي", "Mishary Rashid Alafasy", "Hafs", "Murattal", "https://server8.mp3quran.net/afs/"),
        FeaturedReciter("sudais", "عبد الرحمن السديس", "Abdurrahman As-Sudais", "Hafs", "Murattal", "https://server11.mp3quran.net/sds/"),
        FeaturedReciter("shuraim", "سعود الشريم", "Saud Al-Shuraim", "Hafs", "Murattal", "https://server7.mp3quran.net/shur/"),
        FeaturedReciter("ajmy", "أحمد بن علي العجمي", "Ahmed Al-Ajmy", "Hafs", "Murattal", "https://server10.mp3quran.net/ajm/"),
        FeaturedReciter("maher", "ماهر المعيقلي", "Maher Al-Mueaqly", "Hafs", "Murattal", "https://server12.mp3quran.net/maher/"),
        FeaturedReciter("dosari", "ياسر الدوسري", "Yasser Al-Dosari", "Hafs", "Murattal", "https://server11.mp3quran.net/yasser/"),
        FeaturedReciter("qatami", "ناصر القطامي", "Nasser Al-Qatami", "Hafs", "Murattal", "https://server6.mp3quran.net/qtm/"),
        FeaturedReciter("warsh_husary", "الحصري (ورش)", "Al-Husary (Warsh)", "Warsh", "Murattal", "https://server13.mp3quran.net/husr/Rewayat-Warsh-A-n-Nafi/"),
        FeaturedReciter("qalun_husary", "الحصري (قالون)", "Al-Husary (Qalun)", "Qalun", "Murattal", "https://server13.mp3quran.net/husr/Rewayat-Qalon-A-n-Nafi/")
    )

    val all114Surahs: List<SurahMeta> = listOf(
        SurahMeta(1, "الفاتحة", "Al-Fatihah", 7, "Meccan", 1),
        SurahMeta(2, "البقرة", "Al-Baqarah", 286, "Medinan", 1),
        SurahMeta(3, "آل عمران", "Ali 'Imran", 200, "Medinan", 3),
        SurahMeta(4, "النساء", "An-Nisa", 176, "Medinan", 4),
        SurahMeta(5, "المائدة", "Al-Ma'idah", 120, "Medinan", 6),
        SurahMeta(6, "الأنعام", "Al-An'am", 165, "Meccan", 7),
        SurahMeta(7, "الأعراف", "Al-A'raf", 206, "Meccan", 8),
        SurahMeta(8, "الأنفال", "Al-Anfal", 75, "Medinan", 9),
        SurahMeta(9, "التوبة", "At-Tawbah", 129, "Medinan", 10),
        SurahMeta(10, "يونس", "Yunus", 109, "Meccan", 11),
        SurahMeta(11, "هود", "Hud", 123, "Meccan", 11),
        SurahMeta(12, "يوسف", "Yusuf", 111, "Meccan", 12),
        SurahMeta(13, "الرعد", "Ar-Ra'd", 43, "Medinan", 13),
        SurahMeta(14, "إبراهيم", "Ibrahim", 52, "Meccan", 13),
        SurahMeta(15, "الحجر", "Al-Hijr", 99, "Meccan", 14),
        SurahMeta(16, "النحل", "An-Nahl", 128, "Meccan", 14),
        SurahMeta(17, "الإسراء", "Al-Isra", 111, "Meccan", 15),
        SurahMeta(18, "الكهف", "Al-Kahf", 110, "Meccan", 15),
        SurahMeta(19, "مريم", "Maryam", 98, "Meccan", 16),
        SurahMeta(20, "طه", "Taha", 135, "Meccan", 16),
        SurahMeta(21, "الأنبياء", "Al-Anbya", 112, "Meccan", 17),
        SurahMeta(22, "الحج", "Al-Hajj", 78, "Medinan", 17),
        SurahMeta(23, "المؤمنون", "Al-Mu'minun", 118, "Meccan", 18),
        SurahMeta(24, "النور", "An-Nur", 64, "Medinan", 18),
        SurahMeta(25, "الفرقان", "Al-Furqan", 77, "Meccan", 18),
        SurahMeta(26, "الشعراء", "Ash-Shu'ara", 227, "Meccan", 19),
        SurahMeta(27, "النمل", "An-Naml", 93, "Meccan", 19),
        SurahMeta(28, "القصص", "Al-Qasas", 88, "Meccan", 20),
        SurahMeta(29, "العنكبوت", "Al-'Ankabut", 69, "Meccan", 20),
        SurahMeta(30, "الروم", "Ar-Rum", 60, "Meccan", 21),
        SurahMeta(31, "لقمان", "Luqman", 34, "Meccan", 21),
        SurahMeta(32, "السجدة", "As-Sajdah", 30, "Meccan", 21),
        SurahMeta(33, "الأحزاب", "Al-Ahzab", 73, "Medinan", 21),
        SurahMeta(34, "سبأ", "Saba", 54, "Meccan", 22),
        SurahMeta(35, "فاطر", "Fatir", 45, "Meccan", 22),
        SurahMeta(36, "يس", "Ya-Sin", 83, "Meccan", 22),
        SurahMeta(37, "الصافات", "As-Saffat", 182, "Meccan", 23),
        SurahMeta(38, "ص", "Sad", 88, "Meccan", 23),
        SurahMeta(39, "الزمر", "Az-Zumar", 75, "Meccan", 23),
        SurahMeta(40, "غافر", "Ghafir", 85, "Meccan", 24),
        SurahMeta(41, "فصلت", "Fussilat", 54, "Meccan", 24),
        SurahMeta(42, "الشورى", "Ash-Shuraa", 53, "Meccan", 25),
        SurahMeta(43, "الزخرف", "Az-Zukhruf", 89, "Meccan", 25),
        SurahMeta(44, "الدخان", "Ad-Dukhan", 59, "Meccan", 25),
        SurahMeta(45, "الجاثية", "Al-Jathiyah", 37, "Meccan", 25),
        SurahMeta(46, "الأحقاف", "Al-Ahqaf", 35, "Meccan", 26),
        SurahMeta(47, "محمد", "Muhammad", 38, "Medinan", 26),
        SurahMeta(48, "الفتح", "Al-Fath", 29, "Medinan", 26),
        SurahMeta(49, "الحجرات", "Al-Hujurat", 18, "Medinan", 26),
        SurahMeta(50, "ق", "Qaf", 45, "Meccan", 26),
        SurahMeta(51, "الذاريات", "Adh-Dhariyat", 60, "Meccan", 26),
        SurahMeta(52, "الطور", "At-Tur", 49, "Meccan", 27),
        SurahMeta(53, "النجم", "An-Najm", 62, "Meccan", 27),
        SurahMeta(54, "القمر", "Al-Qamar", 55, "Meccan", 27),
        SurahMeta(55, "الرحمن", "Ar-Rahman", 78, "Medinan", 27),
        SurahMeta(56, "الواقعة", "Al-Waqi'ah", 96, "Meccan", 27),
        SurahMeta(57, "الحديد", "Al-Hadid", 29, "Medinan", 27),
        SurahMeta(58, "المجادلة", "Al-Mujadila", 22, "Medinan", 28),
        SurahMeta(59, "الحشر", "Al-Hashr", 24, "Medinan", 28),
        SurahMeta(60, "الممتحنة", "Al-Mumtahanah", 13, "Medinan", 28),
        SurahMeta(61, "الصف", "As-Saf", 14, "Medinan", 28),
        SurahMeta(62, "الجمعة", "Al-Jumu'ah", 11, "Medinan", 28),
        SurahMeta(63, "المنافقون", "Al-Munafiqun", 11, "Medinan", 28),
        SurahMeta(64, "التغابن", "At-Taghabun", 18, "Medinan", 28),
        SurahMeta(65, "الطلاق", "At-Talaq", 12, "Medinan", 28),
        SurahMeta(66, "التحريم", "At-Tahrim", 12, "Medinan", 28),
        SurahMeta(67, "الملك", "Al-Mulk", 30, "Meccan", 29),
        SurahMeta(68, "القلم", "Al-Qalam", 52, "Meccan", 29),
        SurahMeta(69, "الحاقة", "Al-Haqqah", 52, "Meccan", 29),
        SurahMeta(70, "المعارج", "Al-Ma'arij", 44, "Meccan", 29),
        SurahMeta(71, "نوح", "Nuh", 28, "Meccan", 29),
        SurahMeta(72, "الجن", "Al-Jinn", 28, "Meccan", 29),
        SurahMeta(73, "المزمل", "Al-Muzzammil", 20, "Meccan", 29),
        SurahMeta(74, "المدثر", "Al-Muddaththir", 56, "Meccan", 29),
        SurahMeta(75, "القيامة", "Al-Qiyamah", 40, "Meccan", 29),
        SurahMeta(76, "الإنسان", "Al-Insan", 31, "Medinan", 29),
        SurahMeta(77, "المرسلات", "Al-Mursalat", 50, "Meccan", 29),
        SurahMeta(78, "النبأ", "An-Naba", 40, "Meccan", 30),
        SurahMeta(79, "النازعات", "An-Nazi'at", 46, "Meccan", 30),
        SurahMeta(80, "عبس", "'Abasa", 42, "Meccan", 30),
        SurahMeta(81, "التكوير", "At-Takwir", 29, "Meccan", 30),
        SurahMeta(82, "الانفطار", "Al-Infitar", 19, "Meccan", 30),
        SurahMeta(83, "المطففين", "Al-Mutaffifin", 36, "Meccan", 30),
        SurahMeta(84, "الانشقاق", "Al-Inshiqaq", 25, "Meccan", 30),
        SurahMeta(85, "البروج", "Al-Buruj", 22, "Meccan", 30),
        SurahMeta(86, "الطارق", "At-Tariq", 17, "Meccan", 30),
        SurahMeta(87, "الأعلى", "Al-A'la", 19, "Meccan", 30),
        SurahMeta(88, "الغاشية", "Al-Ghashiyah", 26, "Meccan", 30),
        SurahMeta(89, "الفجر", "Al-Fajr", 30, "Meccan", 30),
        SurahMeta(90, "البلد", "Al-Balad", 20, "Meccan", 30),
        SurahMeta(91, "الشمس", "Ash-Shams", 15, "Meccan", 30),
        SurahMeta(92, "الليل", "Al-Layl", 21, "Meccan", 30),
        SurahMeta(93, "الضحى", "Ad-Duhaa", 11, "Meccan", 30),
        SurahMeta(94, "الشرح", "Ash-Sharh", 8, "Meccan", 30),
        SurahMeta(95, "التين", "At-Tin", 8, "Meccan", 30),
        SurahMeta(96, "العلق", "Al-'Alaq", 19, "Meccan", 30),
        SurahMeta(97, "القدر", "Al-Qadr", 5, "Meccan", 30),
        SurahMeta(98, "البينة", "Al-Bayyinah", 8, "Medinan", 30),
        SurahMeta(99, "الزلزلة", "Az-Zalzalah", 8, "Medinan", 30),
        SurahMeta(100, "العاديات", "Al-'Adiyat", 11, "Meccan", 30),
        SurahMeta(101, "القارعة", "Al-Qari'ah", 11, "Meccan", 30),
        SurahMeta(102, "التكاثر", "At-Takathur", 8, "Meccan", 30),
        SurahMeta(103, "العصر", "Al-'Asr", 3, "Meccan", 30),
        SurahMeta(104, "الهمزة", "Al-Humazah", 9, "Meccan", 30),
        SurahMeta(105, "الفيل", "Al-Fil", 5, "Meccan", 30),
        SurahMeta(106, "قريش", "Quraysh", 4, "Meccan", 30),
        SurahMeta(107, "الماعون", "Al-Ma'un", 7, "Meccan", 30),
        SurahMeta(108, "الكوثر", "Al-Kawthar", 3, "Meccan", 30),
        SurahMeta(109, "الكافرون", "Al-Kafirun", 6, "Meccan", 30),
        SurahMeta(110, "النصر", "An-Nasr", 3, "Medinan", 30),
        SurahMeta(111, "المسد", "Al-Masad", 5, "Meccan", 30),
        SurahMeta(112, "الإخلاص", "Al-Ikhlas", 4, "Meccan", 30),
        SurahMeta(113, "الفلق", "Al-Falaq", 5, "Meccan", 30),
        SurahMeta(114, "الناس", "An-Nas", 6, "Meccan", 30)
    )

    val all30Juz: List<JuzMeta> = (1..30).map { j ->
        val first = all114Surahs.firstOrNull { it.juzStart >= j } ?: all114Surahs.last()
        JuzMeta(
            number = j,
            nameAr = "الجزء $j",
            nameEn = "Juz' $j",
            startSurah = first.number,
            startAyah = 1
        )
    }

    fun surahAudioUrl(serverUrl: String, surahNumber: Int): String {
        val base = if (serverUrl.endsWith("/")) serverUrl else "$serverUrl/"
        return "${base}%03d.mp3".format(surahNumber.coerceIn(1, 114))
    }

    fun buildSurahTrack(reciter: FeaturedReciter, surah: SurahMeta, isAr: Boolean): Track {
        val url = surahAudioUrl(reciter.serverUrl, surah.number)
        return Track(
            id = "quran_${reciter.id}_${surah.number}",
            source = Source.SoundCloud, // Direct MP3 stream routed cleanly without YouTube extraction
            title = if (isAr) "سورة ${surah.nameAr}" else "Surah ${surah.nameEn} (${surah.nameAr})",
            artist = if (isAr) reciter.nameAr else reciter.nameEn,
            album = "${reciter.riwayah} • ${reciter.style}",
            category = "Quran",
            durationMs = 0L,
            webUrl = url,
            coverUrl = ""
        )
    }

    suspend fun fetchLiveReciters(isAr: Boolean): List<FeaturedReciter> = withContext(Dispatchers.IO) {
        val lang = if (isAr) "ar" else "eng"
        val req = Request.Builder()
            .url("https://www.mp3quran.net/api/v3/reciters?language=$lang")
            .header("User-Agent", "audcalc/3.7.0")
            .build()
        val raw = runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
            }
        }.getOrDefault("")
        if (raw.isBlank()) return@withContext featuredReciters

        val out = mutableListOf<FeaturedReciter>()
        runCatching {
            val arr = JSONObject(raw).optJSONArray("reciters") ?: return@runCatching
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                val name = r.optString("name").trim()
                val moshafArr = r.optJSONArray("moshaf") ?: continue
                for (m in 0 until moshafArr.length()) {
                    val mo = moshafArr.getJSONObject(m)
                    val server = mo.optString("server").trim()
                    val mName = mo.optString("name").trim()
                    if (server.isBlank() || name.isBlank()) continue
                    val riwayah = when {
                        mName.contains("ورش") || mName.contains("Warsh", true) -> "Warsh"
                        mName.contains("قالون") || mName.contains("Qalun", true) -> "Qalun"
                        mName.contains("شعبة") || mName.contains("Shu'bah", true) || mName.contains("Shubah", true) -> "Shu'bah"
                        mName.contains("الدوري") || mName.contains("Duri", true) -> "Al-Duri"
                        else -> "Hafs"
                    }
                    out.add(
                        FeaturedReciter(
                            id = "mp3q_${r.optInt("id")}_${mo.optInt("id")}",
                            nameAr = name,
                            nameEn = name,
                            riwayah = riwayah,
                            style = mName.ifBlank { "Murattal" },
                            serverUrl = server
                        )
                    )
                }
            }
        }
        if (out.isEmpty()) featuredReciters else out
    }

    suspend fun fetchQuranicAudioReciters(): List<FeaturedReciter> = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://quranicaudio.com/api/qaris")
            .header("User-Agent", "audcalc/4.0.0")
            .build()
        val raw = runCatching {
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
            }
        }.getOrDefault("")
        if (raw.isBlank()) return@withContext emptyList()
        val out = mutableListOf<FeaturedReciter>()
        runCatching {
            val arr = org.json.JSONArray(raw)
            for (i in 0 until arr.length()) {
                val q = arr.getJSONObject(i)
                val nameEn = q.optString("name").trim()
                val nameAr = q.optString("arabic_name").ifBlank { nameEn }.trim()
                val rel = q.optString("relative_path").trim().trim('/')
                if (nameEn.isBlank() || rel.isBlank()) continue
                out.add(
                    FeaturedReciter(
                        id = "qa_${q.optInt("id", i)}",
                        nameAr = nameAr,
                        nameEn = nameEn,
                        riwayah = "Hafs",
                        style = "Quranicaudio",
                        serverUrl = "https://download.quranicaudio.com/quran/$rel/"
                    )
                )
            }
        }
        out
    }

    suspend fun fetchMp3QuranReciters(): List<FeaturedReciter> = fetchLiveReciters(true)

suspend fun fetchAllQuranReciters(): List<FeaturedReciter> = withContext(Dispatchers.IO) {
        val mp3q = fetchMp3QuranReciters()
        val qa = fetchQuranicAudioReciters()
        val merged = (featuredReciters + mp3q + qa)
        val seen = HashSet<String>()
        merged.filter { seen.add(it.serverUrl.trimEnd('/')) }
    }

    fun searchReciters(
        reciters: List<FeaturedReciter>,
        query: String,
        riwayahFilter: String = "All"
    ): List<FeaturedReciter> {
        val q = query.trim().lowercase()
        return reciters.filter { r ->
            val riwOk = riwayahFilter == "All" || r.riwayah.equals(riwayahFilter, ignoreCase = true)
            val qOk = q.isEmpty() ||
                r.nameAr.lowercase().contains(q) ||
                r.nameEn.lowercase().contains(q) ||
                r.riwayah.lowercase().contains(q) ||
                r.style.lowercase().contains(q)
            riwOk && qOk
        }
    }

    fun surahTrack(reciter: FeaturedReciter, surah: SurahMeta): Track {
        val base = reciter.serverUrl.trimEnd('/')
        val code = "%03d".format(surah.number)
        val mp3Url = "$base/$code.mp3"
        val src = if (reciter.id.startsWith("qa_")) Source.QuranicAudio else Source.MP3Quran
        return Track(
            id = "${reciter.id}_$code",
            source = src,
            title = "سورة ${surah.nameAr} — ${surah.nameEn}",
            artist = reciter.nameAr,
            album = "${reciter.riwayah} • ${reciter.style}",
            category = "Quran",
            webUrl = mp3Url,
            coverUrl = "https://raw.githubusercontent.com/arcalc/audcalc/main/resources/icons/audcalc.png"
        )
    }

    fun allSurahTracks(reciter: FeaturedReciter): List<Track> =
        all114Surahs.map { surahTrack(reciter, it) }
}
