#include "providers/TrackMatcher.hpp"

#include <QRegularExpression>
#include <QStringList>

#include <algorithm>

namespace audcalc::matcher {

namespace {

const QRegularExpression& bracketRe()
{
    static const QRegularExpression re(QStringLiteral("\\([^)]*\\)|\\[[^\\]]*\\]"));
    return re;
}

const QSet<QString>& stopWords()
{
    static const QSet<QString> words = {
        QStringLiteral("official"), QStringLiteral("video"), QStringLiteral("audio"),
        QStringLiteral("lyrics"), QStringLiteral("lyric"), QStringLiteral("hd"),
        QStringLiteral("hq"), QStringLiteral("topic"), QStringLiteral("feat"),
        QStringLiteral("ft"), QStringLiteral("music"), QStringLiteral("visualizer"),
        QStringLiteral("the"),
    };
    return words;
}

const QSet<QString>& variantWords()
{
    static const QSet<QString> words = {
        QStringLiteral("live"), QStringLiteral("cover"), QStringLiteral("remix"),
        QStringLiteral("karaoke"), QStringLiteral("instrumental"), QStringLiteral("slowed"),
        QStringLiteral("reverb"), QStringLiteral("nightcore"), QStringLiteral("8d"),
        QStringLiteral("sped"), QStringLiteral("acoustic"),
    };
    return words;
}

QSet<QString> splitWords(const QString& text)
{
    QSet<QString> out;
    QString current;
    for (const QChar c : text.toLower()) {
        if (c.isLetterOrNumber()) {
            current.append(c);
        } else if (!current.isEmpty()) {
            out.insert(current);
            current.clear();
        }
    }
    if (!current.isEmpty()) {
        out.insert(current);
    }
    return out;
}

double coverage(const QSet<QString>& needle, const QSet<QString>& haystack)
{
    if (needle.isEmpty()) {
        return 0.0;
    }
    int hits = 0;
    for (const QString& t : needle) {
        if (haystack.contains(t)) {
            ++hits;
        }
    }
    return static_cast<double>(hits) / static_cast<double>(needle.size());
}

double dice(const QSet<QString>& a, const QSet<QString>& b)
{
    if (a.isEmpty() || b.isEmpty()) {
        return 0.0;
    }
    int hits = 0;
    for (const QString& t : a) {
        if (b.contains(t)) {
            ++hits;
        }
    }
    return 2.0 * static_cast<double>(hits) / static_cast<double>(a.size() + b.size());
}

} // namespace

QSet<QString> tokens(const QString& text)
{
    QString cleaned = text;
    cleaned.remove(bracketRe());
    QSet<QString> words = splitWords(cleaned);
    words.subtract(stopWords());
    return words;
}

double score(const Track& target, const Track& candidate)
{
    const QSet<QString> targetTitle = tokens(target.title);
    const QSet<QString> targetArtist = tokens(target.artist);
    const QSet<QString> candTitle = tokens(candidate.title);
    const QSet<QString> candArtist = tokens(candidate.artist);

    QSet<QString> candAll = candTitle;
    candAll.unite(candArtist);

    // "Artist - Title" style uploads carry the artist inside the title.
    QSet<QString> candTitleOnly = candTitle;
    candTitleOnly.subtract(targetArtist);

    const double titleScore = 0.5 * dice(targetTitle, candTitleOnly) + 0.5 * coverage(targetTitle, candAll);
    const double artistScore = targetArtist.isEmpty() ? 0.5 : coverage(targetArtist, candAll);

    double durationScore = 0.5;
    if (target.durationMs > 0 && candidate.durationMs > 0) {
        const double delta = static_cast<double>(qAbs(target.durationMs - candidate.durationMs)) / 1000.0;
        if (delta <= 2.0) {
            durationScore = 1.0;
        } else if (delta <= 5.0) {
            durationScore = 0.8;
        } else if (delta <= 10.0) {
            durationScore = 0.5;
        } else if (delta <= 20.0) {
            durationScore = 0.2;
        } else {
            durationScore = 0.0;
        }
    }

    double total = 0.45 * titleScore + 0.20 * artistScore + 0.35 * durationScore;

    const QSet<QString> targetWords = splitWords(target.title);
    const QSet<QString> candWords = splitWords(candidate.title);
    for (const QString& w : variantWords()) {
        if (candWords.contains(w) && !targetWords.contains(w)) {
            total -= 0.25;
            break;
        }
    }
    return std::clamp(total, 0.0, 1.0);
}

QString dedupeKey(const Track& track)
{
    QSet<QString> words = tokens(track.title);
    words.subtract(tokens(track.artist));
    QStringList sorted(words.begin(), words.end());
    sorted.sort();
    const qint64 bucket = qRound64(static_cast<double>(track.durationMs) / 3000.0);
    return sorted.join(QLatin1Char(' ')) + QLatin1Char('|') + QString::number(bucket);
}

QString searchQuery(const Track& track)
{
    QString title = track.title;
    title.remove(bracketRe());
    title = title.simplified();
    const QString artist = track.artist.split(QLatin1Char(',')).value(0).trimmed();
    if (artist.isEmpty()) {
        return title;
    }
    return artist + QStringLiteral(" - ") + title;
}

} // namespace audcalc::matcher
