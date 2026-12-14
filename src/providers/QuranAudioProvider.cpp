#include "providers/QuranAudioProvider.hpp"

#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkReply>
#include <QNetworkRequest>

namespace audcalc {

namespace {
QString normalizeRiwaya(const QString& raw)
{
    const QString l = raw.toLower();
    if (l.contains(QLatin1String("warsh")) || raw.contains(QStringLiteral("ورش")))
        return QStringLiteral("Warsh");
    if (l.contains(QLatin1String("qalun")) || l.contains(QLatin1String("qaloon")) || raw.contains(QStringLiteral("قالون")))
        return QStringLiteral("Qalun");
    if (l.contains(QLatin1String("shu")) || raw.contains(QStringLiteral("شعبة")))
        return QStringLiteral("Shu'bah");
    if (l.contains(QLatin1String("duri")) || l.contains(QLatin1String("doori")) || raw.contains(QStringLiteral("الدوري")))
        return QStringLiteral("Al-Duri");
    return QStringLiteral("Hafs");
}

QList<int> default114()
{
    QList<int> list;
    list.reserve(114);
    for (int i = 1; i <= 114; ++i) list.append(i);
    return list;
}
} // namespace

QuranAudioProvider::QuranAudioProvider(QObject* parent)
    : QObject(parent)
    , m_nam(new QNetworkAccessManager(this))
    , m_reciters(builtInReciters())
{
}

const QList<SurahMeta>& QuranAudioProvider::allSurahs()
{
    static const QList<SurahMeta> kSurahs = {
        {1,   QStringLiteral("Al-Fatihah"),      QStringLiteral("الفاتحة")},
        {2,   QStringLiteral("Al-Baqarah"),      QStringLiteral("البقرة")},
        {3,   QStringLiteral("Aal-E-Imran"),     QStringLiteral("آل عمران")},
        {4,   QStringLiteral("An-Nisa"),         QStringLiteral("النساء")},
        {5,   QStringLiteral("Al-Ma'idah"),      QStringLiteral("المائدة")},
        {6,   QStringLiteral("Al-An'am"),        QStringLiteral("الأنعام")},
        {7,   QStringLiteral("Al-A'raf"),        QStringLiteral("الأعراف")},
        {8,   QStringLiteral("Al-Anfal"),        QStringLiteral("الأنفال")},
        {9,   QStringLiteral("At-Tawbah"),       QStringLiteral("التوبة")},
        {10,  QStringLiteral("Yunus"),           QStringLiteral("يونس")},
        {11,  QStringLiteral("Hud"),             QStringLiteral("هود")},
        {12,  QStringLiteral("Yusuf"),           QStringLiteral("يوسف")},
        {13,  QStringLiteral("Ar-Ra'd"),         QStringLiteral("الرعد")},
        {14,  QStringLiteral("Ibrahim"),         QStringLiteral("إبراهيم")},
        {15,  QStringLiteral("Al-Hijr"),         QStringLiteral("الحجر")},
        {16,  QStringLiteral("An-Nahl"),         QStringLiteral("النحل")},
        {17,  QStringLiteral("Al-Isra"),         QStringLiteral("الإسراء")},
        {18,  QStringLiteral("Al-Kahf"),         QStringLiteral("الكهف")},
        {19,  QStringLiteral("Maryam"),          QStringLiteral("مريم")},
        {20,  QStringLiteral("Ta-Ha"),           QStringLiteral("طه")},
        {21,  QStringLiteral("Al-Anbiya"),       QStringLiteral("الأنبياء")},
        {22,  QStringLiteral("Al-Hajj"),         QStringLiteral("الحج")},
        {23,  QStringLiteral("Al-Mu'minun"),     QStringLiteral("المؤمنون")},
        {24,  QStringLiteral("An-Nur"),          QStringLiteral("النور")},
        {25,  QStringLiteral("Al-Furqan"),       QStringLiteral("الفرقان")},
        {26,  QStringLiteral("Ash-Shu'ara"),     QStringLiteral("الشعراء")},
        {27,  QStringLiteral("An-Naml"),         QStringLiteral("النمل")},
        {28,  QStringLiteral("Al-Qasas"),        QStringLiteral("القصص")},
        {29,  QStringLiteral("Al-Ankabut"),      QStringLiteral("العنكبوت")},
        {30,  QStringLiteral("Ar-Rum"),          QStringLiteral("الروم")},
        {31,  QStringLiteral("Luqman"),          QStringLiteral("لقمان")},
        {32,  QStringLiteral("As-Sajdah"),       QStringLiteral("السجدة")},
        {33,  QStringLiteral("Al-Ahzab"),        QStringLiteral("الأحزاب")},
        {34,  QStringLiteral("Saba"),            QStringLiteral("سبأ")},
        {35,  QStringLiteral("Fatir"),           QStringLiteral("فاطر")},
        {36,  QStringLiteral("Ya-Sin"),          QStringLiteral("يس")},
        {37,  QStringLiteral("As-Saffat"),       QStringLiteral("الصافات")},
        {38,  QStringLiteral("Sad"),             QStringLiteral("ص")},
        {39,  QStringLiteral("Az-Zumar"),        QStringLiteral("الزمر")},
        {40,  QStringLiteral("Ghafir"),          QStringLiteral("غافر")},
        {41,  QStringLiteral("Fussilat"),        QStringLiteral("فصلت")},
        {42,  QStringLiteral("Ash-Shura"),       QStringLiteral("الشورى")},
        {43,  QStringLiteral("Az-Zukhruf"),      QStringLiteral("الزخرف")},
        {44,  QStringLiteral("Ad-Dukhan"),       QStringLiteral("الدخان")},
        {45,  QStringLiteral("Al-Jathiyah"),     QStringLiteral("الجاثية")},
        {46,  QStringLiteral("Al-Ahqaf"),        QStringLiteral("الأحقاف")},
        {47,  QStringLiteral("Muhammad"),        QStringLiteral("محمد")},
        {48,  QStringLiteral("Al-Fath"),         QStringLiteral("الفتح")},
        {49,  QStringLiteral("Al-Hujurat"),      QStringLiteral("الحجرات")},
        {50,  QStringLiteral("Qaf"),             QStringLiteral("ق")},
        {51,  QStringLiteral("Adh-Dhariyat"),    QStringLiteral("الذاريات")},
        {52,  QStringLiteral("At-Tur"),          QStringLiteral("الطور")},
        {53,  QStringLiteral("An-Najm"),         QStringLiteral("النجم")},
        {54,  QStringLiteral("Al-Qamar"),        QStringLiteral("القمر")},
        {55,  QStringLiteral("Ar-Rahman"),       QStringLiteral("الرحمن")},
        {56,  QStringLiteral("Al-Waqi'ah"),      QStringLiteral("الواقعة")},
        {57,  QStringLiteral("Al-Hadid"),        QStringLiteral("الحديد")},
        {58,  QStringLiteral("Al-Mujadila"),     QStringLiteral("المجادلة")},
        {59,  QStringLiteral("Al-Hashr"),        QStringLiteral("الحشر")},
        {60,  QStringLiteral("Al-Mumtahanah"),   QStringLiteral("الممتحنة")},
        {61,  QStringLiteral("As-Saf"),          QStringLiteral("الصف")},
        {62,  QStringLiteral("Al-Jumu'ah"),      QStringLiteral("الجمعة")},
        {63,  QStringLiteral("Al-Munafiqun"),    QStringLiteral("المنافقون")},
        {64,  QStringLiteral("At-Taghabun"),     QStringLiteral("التغابن")},
        {65,  QStringLiteral("At-Talaq"),        QStringLiteral("الطلاق")},
        {66,  QStringLiteral("At-Tahrim"),       QStringLiteral("التحريم")},
        {67,  QStringLiteral("Al-Mulk"),         QStringLiteral("الملك")},
        {68,  QStringLiteral("Al-Qalam"),        QStringLiteral("القلم")},
        {69,  QStringLiteral("Al-Haqqah"),       QStringLiteral("الحاقة")},
        {70,  QStringLiteral("Al-Ma'arij"),      QStringLiteral("المعارج")},
        {71,  QStringLiteral("Nuh"),             QStringLiteral("نوح")},
        {72,  QStringLiteral("Al-Jinn"),         QStringLiteral("الجن")},
        {73,  QStringLiteral("Al-Muzzammil"),    QStringLiteral("المزمل")},
        {74,  QStringLiteral("Al-Muddaththir"),  QStringLiteral("المدثر")},
        {75,  QStringLiteral("Al-Qiyamah"),      QStringLiteral("القيامة")},
        {76,  QStringLiteral("Al-Insan"),        QStringLiteral("الإنسان")},
        {77,  QStringLiteral("Al-Mursalat"),     QStringLiteral("المرسلات")},
        {78,  QStringLiteral("An-Naba"),         QStringLiteral("النبأ")},
        {79,  QStringLiteral("An-Nazi'at"),      QStringLiteral("النازعات")},
        {80,  QStringLiteral("Abasa"),           QStringLiteral("عبس")},
        {81,  QStringLiteral("At-Takwir"),       QStringLiteral("التكوير")},
        {82,  QStringLiteral("Al-Infitar"),      QStringLiteral("الانفطار")},
        {83,  QStringLiteral("Al-Mutaffifin"),   QStringLiteral("المطففين")},
        {84,  QStringLiteral("Al-Inshiqaq"),     QStringLiteral("الانشقاق")},
        {85,  QStringLiteral("Al-Buruj"),        QStringLiteral("البروج")},
        {86,  QStringLiteral("At-Tariq"),        QStringLiteral("الطارق")},
        {87,  QStringLiteral("Al-A'la"),         QStringLiteral("الأعلى")},
        {88,  QStringLiteral("Al-Ghashiyah"),    QStringLiteral("الغاشية")},
        {89,  QStringLiteral("Al-Fajr"),         QStringLiteral("الفجر")},
        {90,  QStringLiteral("Al-Balad"),        QStringLiteral("البلد")},
        {91,  QStringLiteral("Ash-Shams"),       QStringLiteral("الشمس")},
        {92,  QStringLiteral("Al-Layl"),         QStringLiteral("الليل")},
        {93,  QStringLiteral("Ad-Duhaa"),        QStringLiteral("الضحى")},
        {94,  QStringLiteral("Ash-Sharh"),       QStringLiteral("الشرح")},
        {95,  QStringLiteral("At-Tin"),          QStringLiteral("التين")},
        {96,  QStringLiteral("Al-Alaq"),         QStringLiteral("العلق")},
        {97,  QStringLiteral("Al-Qadr"),         QStringLiteral("القدر")},
        {98,  QStringLiteral("Al-Bayyinah"),     QStringLiteral("البينة")},
        {99,  QStringLiteral("Az-Zalzalah"),     QStringLiteral("الزلزلة")},
        {100, QStringLiteral("Al-Adiyat"),       QStringLiteral("العاديات")},
        {101, QStringLiteral("Al-Qari'ah"),      QStringLiteral("القارعة")},
        {102, QStringLiteral("At-Takathur"),     QStringLiteral("التكاثر")},
        {103, QStringLiteral("Al-Asr"),          QStringLiteral("العصر")},
        {104, QStringLiteral("Al-Humazah"),      QStringLiteral("الهمزة")},
        {105, QStringLiteral("Al-Fil"),          QStringLiteral("الفيل")},
        {106, QStringLiteral("Quraysh"),         QStringLiteral("قريش")},
        {107, QStringLiteral("Al-Ma'un"),        QStringLiteral("الماعون")},
        {108, QStringLiteral("Al-Kawthar"),      QStringLiteral("الكوثر")},
        {109, QStringLiteral("Al-Kafirun"),      QStringLiteral("الكافرون")},
        {110, QStringLiteral("An-Nasr"),         QStringLiteral("النصر")},
        {111, QStringLiteral("Al-Masad"),        QStringLiteral("المسد")},
        {112, QStringLiteral("Al-Ikhlas"),       QStringLiteral("الإخلاص")},
        {113, QStringLiteral("Al-Falaq"),        QStringLiteral("الفلق")},
        {114, QStringLiteral("An-Nas"),          QStringLiteral("الناس")},
    };
    return kSurahs;
}

QList<QuranReciter> QuranAudioProvider::builtInReciters()
{
    const QList<int> all = default114();
    return {
        {QStringLiteral("husary_hafs"), QStringLiteral("Mahmoud Khalil Al-Husary"),
         QStringLiteral("محمود خليل الحصري"), QStringLiteral("Hafs"),
         QStringLiteral("https://server13.mp3quran.net/husr/"), all, Source::MP3Quran},
        {QStringLiteral("minshawi_hafs"), QStringLiteral("Mohamed Siddiq Al-Minshawi"),
         QStringLiteral("محمد صديق المنشاوي"), QStringLiteral("Hafs"),
         QStringLiteral("https://server10.mp3quran.net/minsh/"), all, Source::MP3Quran},
        {QStringLiteral("abdulbasit_hafs"), QStringLiteral("Abdul Basit 'Abd us-Samad"),
         QStringLiteral("عبد الباسط عبد الصمد"), QStringLiteral("Hafs"),
         QStringLiteral("https://server7.mp3quran.net/basit/"), all, Source::MP3Quran},
        {QStringLiteral("afasy_hafs"), QStringLiteral("Mishary Rashid Alafasy"),
         QStringLiteral("مشاري راشد العفاسي"), QStringLiteral("Hafs"),
         QStringLiteral("https://server8.mp3quran.net/afs/"), all, Source::MP3Quran},
        {QStringLiteral("yasser_hafs"), QStringLiteral("Yasser Al-Dosari"),
         QStringLiteral("ياسر الدوسري"), QStringLiteral("Hafs"),
         QStringLiteral("https://server11.mp3quran.net/yasser/"), all, Source::MP3Quran},
        {QStringLiteral("sudais_hafs"), QStringLiteral("Abdul Rahman Al-Sudais"),
         QStringLiteral("عبد الرحمن السديس"), QStringLiteral("Hafs"),
         QStringLiteral("https://server11.mp3quran.net/sds/"), all, Source::MP3Quran},
        {QStringLiteral("husary_warsh"), QStringLiteral("Mahmoud Khalil Al-Husary (Warsh)"),
         QStringLiteral("محمود خليل الحصري (ورش)"), QStringLiteral("Warsh"),
         QStringLiteral("https://server13.mp3quran.net/husr_warsh/"), all, Source::MP3Quran},
        {QStringLiteral("al_qazzaz_qalun"), QStringLiteral("Ahmad Al-Tarabulsi (Qalun)"),
         QStringLiteral("أحمد الطرابلسي (قالون)"), QStringLiteral("Qalun"),
         QStringLiteral("https://server10.mp3quran.net/trablsi/"), all, Source::MP3Quran},
    };
}

QList<QuranReciter> QuranAudioProvider::parseMp3QuranJson(const QByteArray& json, bool arabic)
{
    QList<QuranReciter> out;
    const QJsonDocument doc = QJsonDocument::fromJson(json);
    if (!doc.isObject()) return out;
    const QJsonArray arr = doc.object().value(QStringLiteral("reciters")).toArray();
    for (const QJsonValue& v : arr) {
        const QJsonObject r = v.toObject();
        const QString baseName = r.value(QStringLiteral("name")).toString().trimmed();
        const int reciterId = r.value(QStringLiteral("id")).toInt();
        const QJsonArray moshafs = r.value(QStringLiteral("moshaf")).toArray();
        for (const QJsonValue& mv : moshafs) {
            const QJsonObject m = mv.toObject();
            QString server = m.value(QStringLiteral("server")).toString().trimmed();
            if (server.isEmpty()) continue;
            if (!server.endsWith(QLatin1Char('/'))) server += QLatin1Char('/');

            QuranReciter rec;
            rec.id = QStringLiteral("mp3quran_%1_%2").arg(reciterId).arg(m.value(QStringLiteral("id")).toInt());
            if (arabic) {
                rec.nameAr = baseName;
                rec.nameEn = baseName;
            } else {
                rec.nameEn = baseName;
                rec.nameAr = baseName;
            }
            rec.riwaya = normalizeRiwaya(m.value(QStringLiteral("name")).toString());
            rec.serverUrl = server;
            rec.source = Source::MP3Quran;

            const QStringList surahParts = m.value(QStringLiteral("surah_list")).toString().split(QLatin1Char(','), Qt::SkipEmptyParts);
            for (const QString& sp : surahParts) {
                bool ok = false;
                const int n = sp.trimmed().toInt(&ok);
                if (ok && n >= 1 && n <= 114) rec.availableSurahs.append(n);
            }
            if (rec.availableSurahs.isEmpty()) rec.availableSurahs = default114();
            out.append(rec);
        }
    }
    return out;
}

void QuranAudioProvider::fetchReciters()
{
    if (m_fetching) return;
    m_fetching = true;

    QUrl url(QStringLiteral("https://www.mp3quran.net/api/v3/reciters?language=eng"));
    QNetworkRequest req(url);
    req.setHeader(QNetworkRequest::UserAgentHeader,
                  QStringLiteral("Mozilla/5.0 (compatible; audcalc/4.0; +https://github.com/arcalc/audcalc)"));
    QNetworkReply* reply = m_nam->get(req);
    connect(reply, &QNetworkReply::finished, this, [this, reply]() {
        m_fetching = false;
        reply->deleteLater();
        if (reply->error() != QNetworkReply::NoError) {
            emit fetchFailed(reply->errorString());
            return;
        }
        const QList<QuranReciter> parsed = parseMp3QuranJson(reply->readAll(), false);
        if (!parsed.isEmpty()) {
            m_reciters = parsed;
            emit recitersUpdated();
        }
    });
}

QList<QuranReciter> QuranAudioProvider::searchReciters(const QString& query, const QString& riwayaFilter) const
{
    const QString q = query.trimmed().toLower();
    const QString rf = riwayaFilter.trimmed();
    QList<QuranReciter> out;
    for (const QuranReciter& r : m_reciters) {
        if (!rf.isEmpty() && rf != QLatin1String("All") && r.riwaya.compare(rf, Qt::CaseInsensitive) != 0) {
            continue;
        }
        if (q.isEmpty()
            || r.nameEn.toLower().contains(q)
            || r.nameAr.contains(query.trimmed())
            || r.riwaya.toLower().contains(q)) {
            out.append(r);
        }
    }
    return out;
}

QList<Track> QuranAudioProvider::surahTracksForReciter(const QuranReciter& reciter)
{
    QList<Track> tracks;
    const QList<SurahMeta>& surahs = allSurahs();
    for (int num : reciter.availableSurahs) {
        if (num < 1 || num > 114) continue;
        const SurahMeta& meta = surahs.at(num - 1);
        const QString padded = QStringLiteral("%1").arg(num, 3, 10, QLatin1Char('0'));
        Track t;
        t.id       = reciter.id + QStringLiteral("_") + padded;
        t.source   = reciter.source;
        t.title    = QStringLiteral("%1. %2 (%3)").arg(padded, meta.nameEn, meta.nameAr);
        t.artist   = reciter.nameEn;
        t.album    = QStringLiteral("Holy Quran — %1").arg(reciter.riwaya);
        t.category = QStringLiteral("Quran");
        t.webUrl   = QUrl(reciter.serverUrl + padded + QStringLiteral(".mp3"));
        t.hasVideo = false;
        tracks.append(t);
    }
    return tracks;
}

} // namespace audcalc
