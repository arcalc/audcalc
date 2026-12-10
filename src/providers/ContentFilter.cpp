#include "providers/ContentFilter.hpp"

#include <QDir>
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QMutex>
#include <QMutexLocker>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QRegularExpression>
#include <QSet>
#include <QStandardPaths>
#include <QTimer>
#include <QUrl>

#include "core/Translator.hpp"

namespace audcalc::filter {

namespace {

constexpr auto kOptions = QRegularExpression::CaseInsensitiveOption | QRegularExpression::UseUnicodePropertiesOption;

struct ConditionalArtistRule {
    QSet<QString> namesNormalized;
    QSet<QString> positiveHints;
    QSet<QString> negativeHints;
    bool requirePositiveQuranInTitle = true;
};

QMutex g_blocklistMutex;
QSet<QString> g_dynamicChannels;
QSet<QString> g_dynamicKeywords;
QSet<QString> g_dynamicWhitelist;
QSet<QString> g_neverBlockSingleNames;
QList<ConditionalArtistRule> g_conditionalArtists;
bool g_cacheLoaded = false;

QString cacheFilePath()
{
    const QString dir = QStandardPaths::writableLocation(QStandardPaths::AppDataLocation);
    QDir().mkpath(dir);
    return dir + QStringLiteral("/blocked_channels_cache.json");
}

QString normalizeForMatch(const QString& input)
{
    static const QRegularExpression tashkeelRe(QStringLiteral("[\\x{064B}-\\x{065F}\\x{0670}]"));
    QString s = input;
    s.remove(tashkeelRe);
    s.replace(QChar(0x0623), QChar(0x0627)); // أ -> ا
    s.replace(QChar(0x0625), QChar(0x0627)); // إ -> ا
    s.replace(QChar(0x0622), QChar(0x0627)); // آ -> ا
    s.replace(QChar(0x0649), QChar(0x064A)); // ى -> ي
    s.replace(QChar(0x0629), QChar(0x0647)); // ة -> ه
    return s.trimmed().toLower();
}

void parseBlocklistJson(const QByteArray& raw)
{
    const QJsonDocument doc = QJsonDocument::fromJson(raw);
    if (!doc.isObject()) {
        return;
    }
    const QJsonObject root = doc.object();

    QSet<QString> neverSingle;
    const QJsonObject rulesObj = root.value(QStringLiteral("matching_priority_rules")).toObject();
    const QJsonArray neverArr = rulesObj.value(QStringLiteral("never_block_single_first_names")).toArray();
    for (const QJsonValue& v : neverArr) {
        const QString n = normalizeForMatch(v.toString());
        if (!n.isEmpty()) {
            neverSingle.insert(n);
        }
    }

    QSet<QString> whitelist;
    const QJsonObject wlObj = root.value(QStringLiteral("safe_whitelist_keywords")).toObject();
    for (auto it = wlObj.constBegin(); it != wlObj.constEnd(); ++it) {
        const QJsonArray arr = it.value().toArray();
        for (const QJsonValue& wv : arr) {
            const QString w = normalizeForMatch(wv.toString());
            if (w.size() >= 2) {
                whitelist.insert(w);
            }
        }
    }

    QSet<QString> keywords;
    const QJsonObject kwObj = root.value(QStringLiteral("blocked_keywords_multilingual")).toObject();
    for (auto it = kwObj.constBegin(); it != kwObj.constEnd(); ++it) {
        const QJsonArray arr = it.value().toArray();
        for (const QJsonValue& kw : arr) {
            const QString s = normalizeForMatch(kw.toString());
            if (s.size() >= 2) {
                keywords.insert(s);
            }
        }
    }

    QList<ConditionalArtistRule> condList;
    const QJsonArray condArr = root.value(QStringLiteral("conditional_quran_only_artists")).toArray();
    for (const QJsonValue& v : condArr) {
        const QJsonObject obj = v.toObject();
        ConditionalArtistRule rule;
        rule.requirePositiveQuranInTitle = obj.value(QStringLiteral("require_positive_quran_in_title")).toBool(true);

        const QStringList primaryNames = {
            obj.value(QStringLiteral("name_ar")).toString(),
            obj.value(QStringLiteral("name_en")).toString()
        };
        for (const QString& nm : primaryNames) {
            const QString norm = normalizeForMatch(nm);
            if (norm.size() >= 2 && !neverSingle.contains(norm)) {
                rule.namesNormalized.insert(norm);
            }
        }
        const QJsonArray aliases = obj.value(QStringLiteral("aliases")).toArray();
        for (const QJsonValue& av : aliases) {
            const QString norm = normalizeForMatch(av.toString());
            if (norm.size() >= 2 && !neverSingle.contains(norm)) {
                rule.namesNormalized.insert(norm);
            }
        }
        const QJsonArray posArr = obj.value(QStringLiteral("positive_quran_hints")).toArray();
        for (const QJsonValue& pv : posArr) {
            const QString h = normalizeForMatch(pv.toString());
            if (!h.isEmpty()) {
                rule.positiveHints.insert(h);
            }
        }
        const QJsonArray negArr = obj.value(QStringLiteral("negative_music_hints")).toArray();
        for (const QJsonValue& nv : negArr) {
            const QString h = normalizeForMatch(nv.toString());
            if (!h.isEmpty()) {
                rule.negativeHints.insert(h);
            }
        }
        if (!rule.namesNormalized.isEmpty()) {
            condList.append(rule);
        }
    }

    QSet<QString> channels;
    const QJsonArray chArr = root.value(QStringLiteral("blocked_channels")).toArray();
    for (const QJsonValue& v : chArr) {
        const QJsonObject obj = v.toObject();
        QStringList candidates = {
            obj.value(QStringLiteral("name")).toString(),
            obj.value(QStringLiteral("name_ar")).toString(),
            obj.value(QStringLiteral("name_en")).toString(),
            obj.value(QStringLiteral("handle")).toString(),
            obj.value(QStringLiteral("channel_id")).toString()
        };
        const QJsonArray aliases = obj.value(QStringLiteral("aliases")).toArray();
        for (const QJsonValue& av : aliases) {
            candidates.append(av.toString());
        }
        for (const QString& rawVal : candidates) {
            const QString norm = normalizeForMatch(rawVal);
            if (norm.size() >= 2 && !neverSingle.contains(norm)) {
                channels.insert(norm);
            }
        }
    }

    QMutexLocker locker(&g_blocklistMutex);
    g_neverBlockSingleNames = neverSingle;
    g_dynamicWhitelist = whitelist;
    g_dynamicKeywords = keywords;
    g_conditionalArtists = condList;
    g_dynamicChannels = channels;
}

void ensureCacheLoaded()
{
    {
        QMutexLocker locker(&g_blocklistMutex);
        if (g_cacheLoaded) return;
        g_cacheLoaded = true;
    }
    QFile f(cacheFilePath());
    if (f.open(QIODevice::ReadOnly)) {
        parseBlocklistJson(f.readAll());
    }
}

const QSet<QString>& builtInBlockedChannels()
{
    static const QSet<QString> set = {
        QStringLiteral("rotana"), QStringLiteral("روتانا"),
        QStringLiteral("mazzika"), QStringLiteral("مزيكا"),
        QStringLiteral("nogoum records"), QStringLiteral("نجوم ريكوردز"),
        QStringLiteral("melody"), QStringLiteral("ميلودي"),
        QStringLiteral("free music"), QStringLiteral("فري ميوزك"),
        QStringLiteral("coke studio"),
        QStringLiteral("amr diab"), QStringLiteral("عمرو دياب"),
        QStringLiteral("tamer hosny"), QStringLiteral("تامر حسني"),
        QStringLiteral("mohamed ramadan"), QStringLiteral("محمد رمضان"),
        QStringLiteral("hassan shakosh"), QStringLiteral("حسن شاكوش"),
        QStringLiteral("hamo bika"), QStringLiteral("حمو بيكا"),
        QStringLiteral("omar kamal"), QStringLiteral("عمر كمال"),
        QStringLiteral("essam sasa"), QStringLiteral("عصام صاصا"),
        QStringLiteral("wegz"), QStringLiteral("ويجز"),
        QStringLiteral("marwan pablo"), QStringLiteral("مروان بابلو"),
        QStringLiteral("cairokee"), QStringLiteral("كايروكي"),
        QStringLiteral("elissa"), QStringLiteral("اليسا"),
        QStringLiteral("nancy ajram"), QStringLiteral("نانسي عجرم"),
        QStringLiteral("sherine"), QStringLiteral("شيرين"),
        QStringLiteral("kadim al sahir"), QStringLiteral("كاظم الساهر"),
        QStringLiteral("fairuz"), QStringLiteral("فيروز"),
        QStringLiteral("assala"), QStringLiteral("اصاله"),
        QStringLiteral("majid al mohandis"), QStringLiteral("ماجد المهندس"),
        QStringLiteral("hussain al jassmi"), QStringLiteral("حسين الجسمي"),
        QStringLiteral("tamer ashour"), QStringLiteral("تامر عاشور"),
        QStringLiteral("hamaki"), QStringLiteral("حماقي"),
        QStringLiteral("vevo"),
        QStringLiteral("spinnin' records"), QStringLiteral("spinnin records"),
        QStringLiteral("monstercat"),
        QStringLiteral("ultra music"),
        QStringLiteral("trap nation"),
        QStringLiteral("nocopyrightsounds"), QStringLiteral("ncs")
    };
    return set;
}

const QRegularExpression& musicWords()
{
    static const QRegularExpression re(QString::fromUtf8(
        R"(\b(?:music|musique|musica|música|musik|muziek|müzik|muzik)\b)"
        "|موسيق"
        "|музык"
        "|संगीत"
        "|音楽|音乐|音樂"
        "|음악"), kOptions);
    return re;
}

const QRegularExpression& withoutMusic()
{
    static const QRegularExpression re(QString::fromUtf8(
        R"((?:بدون|دون|بلا)\s*(?:موسيق|[اإ]يقاع))"
        R"(|\bno[\s\-]*music\b|\bwithout\s+music\b|\bnon[\s\-]*music\b)"
        R"(|\ba\s*cappella\b|\bacapella\b|\bvocals?\s+only\b)"
        R"(|\bsans\s+musique\b|\bsin\s+m[uú]sica\b|\bohne\s+musik\b)"
        R"(|без\s+музыки|\bm[uü]ziksiz\b)"), kOptions);
    return re;
}

const QRegularExpression& mahraganat()
{
    static const QRegularExpression re(QString::fromUtf8(
        R"(مهرجان|مهرجانات|موال|مواويل|\bmahragan(?:at)?\b|\bmaww?al\b|\bfestival(?:s)?\b)"), kOptions);
    return re;
}

const QRegularExpression& multilingualSongs()
{
    static const QRegularExpression re(QString::fromUtf8(
        R"((?:أغنية|أغاني|اغنية|اغاني|أغنيه|اغنيه))"
        R"(|\b(?:songs?|chansons?|canci[oó]n(?:es)?|can[cç][aã]o|can[cç][oõ]es|canzon[ei]|lied(?:er)?|[sş]ark[iı](?:lar)?|gaana|geet|lagu|nyanyian)\b)"
        R"(|गाना|गीत|آهنگ|ترانه|سرود|песн[яи]|песенк[аи]|пісн[яі]|노래|가요|歌曲|歌|曲|うた)"), kOptions);
    return re;
}

const QRegularExpression& isSafeNonMusic()
{
    static const QRegularExpression re(QString::fromUtf8(
        R"((?:قرآن|القرآن|تلاوة|تلاوات|سورة|مصحف|تجويد))"
        R"(|(?:محاضرة|محاضرات|درس|دروس|خطبة|فتوى|حديث|تفسير|فقه|عقيدة|سيرة|نشيد|أناشيد))"
        R"(|(?:بودكاست|كتاب\s+صوتي|كتب\s+صوتية|وثائقي|أخبار|شرح|دورة))"
        R"(|\b(?:quran|qur'an|tilawah|surah|recitation|tajweed|lecture|sermon|khutbah|tafsir|hadith|islamic|nasheed|anasheed)\b)"
        R"(|\b(?:podcast|audiobook|audio\s*book|news|documentary|tutorial|course|programming|linux|c\+\+|qt6?)\b)"), kOptions);
    return re;
}

const QRegularExpression& musicIndicators()
{
    static const QRegularExpression re(QString::fromUtf8(
        R"(\b(?:official\s+(?:music\s+)?video|official\s+audio|lyric(?:s)?\s+video|music\s+video)\b)"
        R"(|\b(?:remix|instrumental|karaoke|type\s+beat|dj\s+mix|lo-?fi|chillhop|synthwave)\b)"
        R"(|\b(?:edm|hip\s*hop|rap\s+song|pop\s+song|rock\s+song|soundtrack|ost|bgm)\b)"
        R"(|\b(?:feat\.?|ft\.?|cover\s+song|live\s+concert|symphony|orchestra|sonata|concerto)\b)"
        R"(|(?:فيديو\s*كليب|كليب|طرب|ريمكس|عزف|دندنة|ألبوم\s+غنائي))"), kOptions);
    return re;
}

// Returns: 1 = blocked, 0 = allowed (Quran/safe), -1 = not a conditional artist
int evaluateConditionalArtist(const QString& title,
                              const QString& artist,
                              const QString& album,
                              const QString& category)
{
    ensureCacheLoaded();
    QList<ConditionalArtistRule> rules;
    {
        QMutexLocker locker(&g_blocklistMutex);
        rules = g_conditionalArtists;
    }
    if (rules.isEmpty()) {
        return -1;
    }

    const QString artistNorm = normalizeForMatch(artist);
    const QString combinedNorm = normalizeForMatch(title + QLatin1Char(' ') + album + QLatin1Char(' ') + category);
    const QString fullNorm = artistNorm + QLatin1Char(' ') + combinedNorm;

    for (const ConditionalArtistRule& rule : rules) {
        bool matchedArtist = false;
        for (const QString& name : rule.namesNormalized) {
            if (artistNorm == name || artistNorm.contains(name) || combinedNorm.contains(name)) {
                matchedArtist = true;
                break;
            }
        }
        if (!matchedArtist) continue;

        for (const QString& neg : rule.negativeHints) {
            if (fullNorm.contains(neg)) return 1;
        }
        if (musicIndicators().match(combinedNorm).hasMatch() ||
            musicWords().match(combinedNorm).hasMatch() ||
            multilingualSongs().match(combinedNorm).hasMatch()) {
            return 1;
        }
        if (rule.requirePositiveQuranInTitle) {
            bool hasQuran = isSafeNonMusic().match(title).hasMatch();
            if (!hasQuran) {
                for (const QString& pos : rule.positiveHints) {
                    if (combinedNorm.contains(pos)) {
                        hasQuran = true;
                        break;
                    }
                }
            }
            return hasQuran ? 0 : 1;
        }
        return 0;
    }
    return -1;
}

bool matchesSafeWhitelist(const QString& text)
{
    if (isSafeNonMusic().match(text).hasMatch()) return true;
    ensureCacheLoaded();
    const QString norm = normalizeForMatch(text);
    QMutexLocker locker(&g_blocklistMutex);
    for (const QString& wl : g_dynamicWhitelist) {
        if (norm.contains(wl)) return true;
    }
    return false;
}

bool isBlockedArtist(const QString& artist)
{
    const QString aRaw = artist.trimmed().toLower();
    if (aRaw.isEmpty()) return false;
    if (aRaw.endsWith(QLatin1String(" - topic"))) return true;

    const QString a = normalizeForMatch(artist);
    if (a.isEmpty()) return false;

    ensureCacheLoaded();
    QMutexLocker locker(&g_blocklistMutex);
    if (g_neverBlockSingleNames.contains(a)) return false;

    for (const QString& ch : builtInBlockedChannels()) {
        if (!g_neverBlockSingleNames.contains(ch) && (a == ch || a.contains(ch))) {
            return true;
        }
    }
    for (const QString& ch : g_dynamicChannels) {
        if (!g_neverBlockSingleNames.contains(ch) && (a == ch || a.contains(ch))) {
            return true;
        }
    }
    return false;
}

} // namespace

bool shouldHide(const QString& title)
{
    return isMusicMetadata(title);
}

bool isMusicMetadata(const QString& title,
                     const QString& artist,
                     const QString& album,
                     const QString& category,
                     Source source)
{
    const QString combined = title + QLatin1Char(' ') + album;

    // 1. Explicit "without music" / "acapella" / "بدون موسيقى" is always permitted.
    if (withoutMusic().match(combined).hasMatch()) {
        return false;
    }

    // 2. Mahraganat / festivals / mawwal is always blocked.
    if (mahraganat().match(combined).hasMatch() || mahraganat().match(artist).hasMatch()) {
        return true;
    }

    // 3. Conditional Quran-only retired artists (v3.1.0): allow Quran recitations, block songs.
    const int condResult = evaluateConditionalArtist(title, artist, album, category);
    if (condResult >= 0) {
        return condResult == 1;
    }

    // 4. Explicit music words or multilingual song words are blocked.
    if (musicWords().match(combined).hasMatch() || musicWords().match(category).hasMatch() ||
        multilingualSongs().match(combined).hasMatch()) {
        return true;
    }

    // 5. Preserve Quran recitations, Islamic lectures, podcasts, audiobooks, news, and tech/educational content.
    if (matchesSafeWhitelist(title) || matchesSafeWhitelist(category)) {
        if (!musicIndicators().match(title).hasMatch()) {
            return false;
        }
    }

    // 6. Blocked artists/channels (built-in + remote GitHub v3.1.0 blocklist).
    if (isBlockedArtist(artist)) {
        return true;
    }

    // 7. Block music categories, music indicators, and music-first platforms.
    if (category.compare(QLatin1String("Music"), Qt::CaseInsensitive) == 0) {
        return true;
    }
    if (musicIndicators().match(combined).hasMatch()) {
        return true;
    }
    if (source == Source::YouTubeMusic || source == Source::Spotify) {
        return true;
    }

    // 8. Check any extra dynamic keywords loaded from remote JSON.
    ensureCacheLoaded();
    {
        QMutexLocker locker(&g_blocklistMutex);
        if (!g_dynamicKeywords.isEmpty()) {
            const QString low = normalizeForMatch(combined);
            for (const QString& kw : g_dynamicKeywords) {
                if (low.contains(kw)) return true;
            }
        }
    }

    return false;
}

bool isMusicTrack(const Track& track)
{
    return isMusicMetadata(track.title, track.artist, track.album, track.category, track.source);
}

QList<Track> apply(const QList<Track>& tracks)
{
    QList<Track> out;
    out.reserve(tracks.size());
    for (const Track& t : tracks) {
        if (!isMusicTrack(t)) {
            out.append(t);
        }
    }
    return out;
}

void syncRemoteBlocklistAsync()
{
    ensureCacheLoaded();
    static auto* nam = new QNetworkAccessManager();
    QNetworkRequest req(QUrl(QStringLiteral("https://raw.githubusercontent.com/arcalc/audcalc/main/blocklist/blocked_channels.json")));
    req.setHeader(QNetworkRequest::UserAgentHeader, QStringLiteral("audcalc/3.0.0"));
    QNetworkReply* reply = nam->get(req);
    QTimer::singleShot(5000, reply, [reply]() {
        if (reply && reply->isRunning()) {
            reply->abort();
        }
    });
    QObject::connect(reply, &QNetworkReply::finished, [reply]() {
        if (reply->error() == QNetworkReply::NoError) {
            const QByteArray body = reply->readAll();
            if (!body.isEmpty()) {
                parseBlocklistJson(body);
                QFile f(cacheFilePath());
                if (f.open(QIODevice::WriteOnly | QIODevice::Truncate)) {
                    f.write(body);
                }
            }
        }
        reply->deleteLater();
    });
}

QString blockedMessage()
{
    return i18n("Music content is blocked and cannot be displayed or played.");
}

} // namespace audcalc::filter
