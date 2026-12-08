package com.arcalc.audcalc.providers

import com.arcalc.audcalc.model.Source
import com.arcalc.audcalc.model.Track

data class QuranReciter(
    val id: String,
    val nameAr: String,
    val nameEn: String,
    val styleAr: String,
    val styleEn: String,
    val serverBaseUrl: String
)

data class SurahInfo(
    val number: Int,
    val nameAr: String,
    val nameEn: String
)

object QuranCatalog {

    val reciters: List<QuranReciter> = listOf(
        QuranReciter(
            id = "hudhaifi",
            nameAr = "الشيخ أحمد الحذيفي",
            nameEn = "Ahmed Al-Hudhaifi",
            styleAr = "تلاوة خاشعة — المدينة",
            styleEn = "Madinah Recitation",
            serverBaseUrl = "https://server9.mp3quran.net/hthfi"
        ),
        QuranReciter(
            id = "alafasy",
            nameAr = "الشيخ مشاري راشد العفاسي",
            nameEn = "Mishary Rashid Alafasy",
            styleAr = "حفص عن عاصم",
            styleEn = "Hafs 'an Asim",
            serverBaseUrl = "https://server8.mp3quran.net/afs"
        ),
        QuranReciter(
            id = "dosari",
            nameAr = "الشيخ ياسر الدوسري",
            nameEn = "Yasser Al-Dosari",
            styleAr = "إمام الحرم المكي",
            styleEn = "Imam of Al-Haram",
            serverBaseUrl = "https://server11.mp3quran.net/yasser"
        ),
        QuranReciter(
            id = "husary",
            nameAr = "الشيخ محمود خليل الحصري",
            nameEn = "Mahmoud Khalil Al-Husary",
            styleAr = "المصحف المرتل",
            styleEn = "Al-Mushaf Al-Murattal",
            serverBaseUrl = "https://server13.mp3quran.net/husr"
        ),
        QuranReciter(
            id = "minshawi",
            nameAr = "الشيخ محمد صديق المنشاوي",
            nameEn = "Mohamed Siddiq Al-Minshawi",
            styleAr = "المصحف المرتل",
            styleEn = "Al-Mushaf Al-Murattal",
            serverBaseUrl = "https://server10.mp3quran.net/minsh"
        ),
        QuranReciter(
            id = "abdelkhalek",
            nameAr = "الشيخ عبدالخالق عطية",
            nameEn = "Abdelkhalek Attia",
            styleAr = "تلاوة قرآنية",
            styleEn = "Quran Recitation",
            serverBaseUrl = ""
        ),
        QuranReciter(
            id = "abdulbasit",
            nameAr = "الشيخ عبدالباسط عبدالصمد",
            nameEn = "Abdul Basit Abdus Samad",
            styleAr = "المصحف المرتل",
            styleEn = "Classic Murattal",
            serverBaseUrl = "https://server7.mp3quran.net/basit"
        ),
        QuranReciter(
            id = "muaiqly",
            nameAr = "الشيخ ماهر المعيقلي",
            nameEn = "Maher Al-Muaiqly",
            styleAr = "إمام الحرم المكي",
            styleEn = "Imam of Al-Haram",
            serverBaseUrl = "https://server12.mp3quran.net/maher"
        ),
        QuranReciter(
            id = "ghamdi",
            nameAr = "الشيخ سعد الغامدي",
            nameEn = "Saad Al-Ghamdi",
            styleAr = "حفص عن عاصم",
            styleEn = "Hafs 'an Asim",
            serverBaseUrl = "https://server7.mp3quran.net/s_gmd"
        ),
        QuranReciter(
            id = "qatami",
            nameAr = "الشيخ ناصر القطامي",
            nameEn = "Nasser Al-Qatami",
            styleAr = "تلاوة خاشعة",
            styleEn = "Reverent Recitation",
            serverBaseUrl = "https://server6.mp3quran.net/qtm"
        ),
        QuranReciter(
            id = "abbad",
            nameAr = "الشيخ فارس عباد",
            nameEn = "Fares Abbad",
            styleAr = "حفص عن عاصم",
            styleEn = "Hafs 'an Asim",
            serverBaseUrl = "https://server8.mp3quran.net/frs_a"
        ),
        QuranReciter(
            id = "abkar",
            nameAr = "الشيخ إدريس أبكر",
            nameEn = "Idris Abkar",
            styleAr = "تلاوة مؤثرة",
            styleEn = "Heartfelt Recitation",
            serverBaseUrl = "https://server6.mp3quran.net/abkr"
        )
    )

    val featuredSurahs: List<SurahInfo> = listOf(
        SurahInfo(1, "سورة الفاتحة", "Surah Al-Fatihah"),
        SurahInfo(2, "سورة البقرة", "Surah Al-Baqarah"),
        SurahInfo(3, "سورة آل عمران", "Surah Aal-E-Imran"),
        SurahInfo(12, "سورة يوسف", "Surah Yusuf"),
        SurahInfo(18, "سورة الكهف", "Surah Al-Kahf"),
        SurahInfo(19, "سورة مريم", "Surah Maryam"),
        SurahInfo(20, "سورة طه", "Surah Ta-Ha"),
        SurahInfo(36, "سورة يس", "Surah Ya-Sin"),
        SurahInfo(55, "سورة الرحمن", "Surah Ar-Rahman"),
        SurahInfo(56, "سورة الواقعة", "Surah Al-Waqi'ah"),
        SurahInfo(67, "سورة الملك", "Surah Al-Mulk"),
        SurahInfo(78, "سورة النبأ", "Surah An-Naba"),
        SurahInfo(87, "سورة الأعلى", "Surah Al-A'la"),
        SurahInfo(112, "سورة الإخلاص", "Surah Al-Ikhlas"),
        SurahInfo(113, "سورة الفلق", "Surah Al-Falaq"),
        SurahInfo(114, "سورة الناس", "Surah An-Nas")
    )

    fun buildSurahTracks(reciter: QuranReciter, isArabic: Boolean): List<Track> {
        if (reciter.serverBaseUrl.isBlank()) return emptyList()
        val reciterName = if (isArabic) reciter.nameAr else reciter.nameEn
        return featuredSurahs.map { surah ->
            val code = "%03d".format(surah.number)
            val title = if (isArabic) {
                "${surah.nameAr} — ${reciter.nameAr}"
            } else {
                "${surah.nameEn} — ${reciter.nameEn}"
            }
            Track(
                id = "quran_${reciter.id}_$code",
                source = Source.YouTube,
                title = title,
                artist = reciterName,
                album = "القرآن الكريم | Holy Quran",
                category = "Quran",
                webUrl = "${reciter.serverBaseUrl}/$code.mp3",
                hasVideo = false
            )
        }
    }

    val fallbackTrending: List<Track> = listOf(
        Track(
            id = "quran_alafasy_018",
            source = Source.YouTube,
            title = "سورة الكهف — الشيخ مشاري راشد العفاسي",
            artist = "الشيخ مشاري راشد العفاسي",
            album = "القرآن الكريم | Holy Quran",
            category = "Quran",
            webUrl = "https://server8.mp3quran.net/afs/018.mp3"
        ),
        Track(
            id = "quran_dosari_019",
            source = Source.YouTube,
            title = "سورة مريم — الشيخ ياسر الدوسري",
            artist = "الشيخ ياسر الدوسري",
            album = "القرآن الكريم | Holy Quran",
            category = "Quran",
            webUrl = "https://server11.mp3quran.net/yasser/019.mp3"
        ),
        Track(
            id = "quran_hudhaifi_036",
            source = Source.YouTube,
            title = "سورة يس — الشيخ أحمد الحذيفي",
            artist = "الشيخ أحمد الحذيفي",
            album = "القرآن الكريم | Holy Quran",
            category = "Quran",
            webUrl = "https://server9.mp3quran.net/hthfi/036.mp3"
        ),
        Track(
            id = "quran_husary_055",
            source = Source.YouTube,
            title = "سورة الرحمن — الشيخ محمود خليل الحصري",
            artist = "الشيخ محمود خليل الحصري",
            album = "القرآن الكريم | Holy Quran",
            category = "Quran",
            webUrl = "https://server13.mp3quran.net/husr/055.mp3"
        ),
        Track(
            id = "quran_minshawi_012",
            source = Source.YouTube,
            title = "سورة يوسف — الشيخ محمد صديق المنشاوي",
            artist = "الشيخ محمد صديق المنشاوي",
            album = "القرآن الكريم | Holy Quran",
            category = "Quran",
            webUrl = "https://server10.mp3quran.net/minsh/012.mp3"
        ),
        Track(
            id = "quran_abdulbasit_067",
            source = Source.YouTube,
            title = "سورة الملك — الشيخ عبدالباسط عبدالصمد",
            artist = "الشيخ عبدالباسط عبدالصمد",
            album = "القرآن الكريم | Holy Quran",
            category = "Quran",
            webUrl = "https://server7.mp3quran.net/basit/067.mp3"
        )
    )
}
