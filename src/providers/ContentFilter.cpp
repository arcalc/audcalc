#include "providers/ContentFilter.hpp"

#include <QRegularExpression>

#include "core/ConfigManager.hpp"

namespace audcalc::filter {

namespace {

constexpr auto kOptions = QRegularExpression::CaseInsensitiveOption | QRegularExpression::UseUnicodePropertiesOption;

const QRegularExpression& musicWords()
{
    static const QRegularExpression re(QString::fromUtf8(
        "\\b(?:music|musique|musica|m\u00FAsica|musik|muziek|m\u00FCzik|muzik)\\b"   // Latin scripts
        "|موسيق"                                                                   // Arabic: موسيقى / موسيقي / موسيقا
        "|музык"                                                                   // Russian
        "|संगीत"                                                                   // Hindi
        "|音楽|音乐|音樂"                                                          // Japanese / Chinese
        "|음악"), kOptions);                                                      // Korean
    return re;
}

const QRegularExpression& withoutMusic()
{
    static const QRegularExpression re(QString::fromUtf8(
        "(?:بدون|دون|بلا)\\s*(?:موسيق|[اإ]يقاع)"
        "|\\bno[\\s\\-]*music\\b|\\bwithout\\s+music\\b|\\bnon[\\s\\-]*music\\b"
        "|\\ba\\s*cappella\\b|\\bacapella\\b|\\bvocals?\\s+only\\b"
        "|\\bsans\\s+musique\\b|\\bsin\\s+m[u\u00FA]sica\\b|\\bohne\\s+musik\\b"
        "|без\\s+музыки|\\bm[u\u00FC]ziksiz\\b"), kOptions);
    return re;
}

const QRegularExpression& mahraganat()
{
    static const QRegularExpression re(QString::fromUtf8(
        "مهرجان|موال|مواويل|mahragan(?:at)?|maww?al"), kOptions);
    return re;
}

} // namespace

bool shouldHide(const QString& title)
{
    if (mahraganat().match(title).hasMatch()) {
        return true;
    }
    if (musicWords().match(title).hasMatch()) {
        return !withoutMusic().match(title).hasMatch();
    }
    return false;
}

QList<Track> apply(const QList<Track>& tracks)
{
    if (!ConfigManager::instance().smartFilter()) {
        return tracks;
    }
    QList<Track> out;
    out.reserve(tracks.size());
    for (const Track& t : tracks) {
        if (!shouldHide(t.title)) {
            out.append(t);
        }
    }
    return out;
}

} // namespace audcalc::filter
