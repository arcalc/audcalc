#include "providers/ContentFilter.hpp"

#include <QRegularExpression>

#include "core/Translator.hpp"

namespace audcalc::filter {

namespace {

constexpr auto kOptions = QRegularExpression::CaseInsensitiveOption | QRegularExpression::UseUnicodePropertiesOption;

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
        R"(مهرجان|موال|مواويل|mahragan(?:at)?|maww?al)"), kOptions);
    return re;
}

const QRegularExpression& isSafeNonMusic()
{
    static const QRegularExpression re(QString::fromUtf8(
        R"((?:قرآن|القرآن|تلاوة|تلاوات|سورة|مصحف|تجويد))"
        R"(|(?:محاضرة|محاضرات|درس|دروس|خطبة|فتوى|حديث|تفسير|فقه|عقيدة|سيرة))"
        R"(|(?:بودكاست|كتاب\s+صوتي|كتب\s+صوتية|وثائقي|أخبار|شرح|دورة))"
        R"(|\b(?:quran|qur'an|tilawah|surah|recitation|tajweed|lecture|sermon|khutbah|tafsir|hadith|islamic)\b)"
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
        R"(|(?:أغنية|أغاني|اغنية|اغاني|فيديو\s*كليب|كليب|طرب|ريمكس|عزف|دندنة|ألبوم\s+غنائي))"), kOptions);
    return re;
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

    // 2. Mahraganat / mawwal is always blocked.
    if (mahraganat().match(combined).hasMatch() || mahraganat().match(artist).hasMatch()) {
        return true;
    }

    // 3. Explicit music words in title, album, or category are always blocked.
    if (musicWords().match(combined).hasMatch() || musicWords().match(category).hasMatch()) {
        return true;
    }

    // 4. Preserve Quran recitations, Islamic lectures, podcasts, audiobooks, news, and tech/educational content.
    if (isSafeNonMusic().match(combined).hasMatch()) {
        return false;
    }

    // 5. Block music categories, YouTube "- Topic" channels, music indicators, and music-first platforms.
    if (category.compare(QLatin1String("Music"), Qt::CaseInsensitive) == 0) {
        return true;
    }
    if (artist.endsWith(QLatin1String(" - Topic"), Qt::CaseInsensitive)) {
        return true;
    }
    if (musicIndicators().match(combined).hasMatch()) {
        return true;
    }
    if (source == Source::YouTubeMusic || source == Source::Spotify) {
        return true;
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

QString blockedMessage()
{
    return i18n("Music content is blocked and cannot be displayed or played.");
}

} // namespace audcalc::filter
