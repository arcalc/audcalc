#include "providers/SuggestionsManager.hpp"

#include <algorithm>
#include <random>

#include <QDir>
#include <QFile>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QRandomGenerator>
#include <QSaveFile>

#include "core/ConfigManager.hpp"

namespace audcalc {

namespace {
const QString kQuranUrl = QStringLiteral(
    "https://raw.githubusercontent.com/arcalc/audcalc/main/suggestions/quran_suggestions.json");
const QString kLecturesUrl = QStringLiteral(
    "https://raw.githubusercontent.com/arcalc/audcalc/main/suggestions/lectures_suggestions.json");

QString cacheDirPath()
{
    return ConfigManager::cacheDir() + QStringLiteral("/suggestions");
}

QByteArray readFileBytes(const QString& path)
{
    QFile f(path);
    if (!f.open(QIODevice::ReadOnly)) return {};
    return f.readAll();
}
} // namespace

SuggestionsManager::SuggestionsManager(QObject* parent)
    : QObject(parent)
    , m_nam(new QNetworkAccessManager(this))
{
    loadFromCacheOrBundle();
}

SuggestionBundle SuggestionsManager::parseSuggestionsJson(const QByteArray& json)
{
    SuggestionBundle bundle;
    const QJsonDocument doc = QJsonDocument::fromJson(json);
    if (!doc.isObject()) return bundle;
    const QJsonObject root = doc.object();

    const QJsonArray plArr = root.value(QStringLiteral("playlists")).toArray();
    for (const QJsonValue& v : plArr) {
        const QJsonObject o = v.toObject();
        SuggestionPlaylistRef ref;
        ref.id      = o.value(QStringLiteral("id")).toString();
        ref.title   = o.value(QStringLiteral("title")).toString();
        ref.titleEn = o.value(QStringLiteral("title_en")).toString();
        ref.url     = o.value(QStringLiteral("url")).toString();
        ref.source  = sourceFromString(o.value(QStringLiteral("source")).toString());
        if (!ref.id.isEmpty()) bundle.playlists.append(ref);
    }

    const QJsonArray itemsArr = root.value(QStringLiteral("items")).toArray();
    for (const QJsonValue& v : itemsArr) {
        const Track t = Track::fromJson(v.toObject());
        if (t.isValid()) bundle.items.append(t);
    }
    return bundle;
}

void SuggestionsManager::loadFromCacheOrBundle()
{
    const QByteArray cachedQuran = readFileBytes(cacheDirPath() + QStringLiteral("/quran_suggestions.json"));
    if (!cachedQuran.isEmpty()) {
        m_quran = parseSuggestionsJson(cachedQuran);
    }
    if (m_quran.items.isEmpty()) {
        m_quran = parseSuggestionsJson(readFileBytes(QStringLiteral(":/suggestions/quran_suggestions.json")));
    }

    const QByteArray cachedLectures = readFileBytes(cacheDirPath() + QStringLiteral("/lectures_suggestions.json"));
    if (!cachedLectures.isEmpty()) {
        m_lectures = parseSuggestionsJson(cachedLectures);
    }
    if (m_lectures.items.isEmpty()) {
        m_lectures = parseSuggestionsJson(readFileBytes(QStringLiteral(":/suggestions/lectures_suggestions.json")));
    }
}

void SuggestionsManager::syncAll()
{
    syncOne(kQuranUrl, QStringLiteral("quran_suggestions.json"), true);
    syncOne(kLecturesUrl, QStringLiteral("lectures_suggestions.json"), false);
}

void SuggestionsManager::syncOne(const QString& url, const QString& cacheFileName, bool isQuran)
{
    QNetworkRequest req((QUrl(url)));
    req.setHeader(QNetworkRequest::UserAgentHeader,
                  QStringLiteral("Mozilla/5.0 (compatible; audcalc/4.0; +https://github.com/arcalc/audcalc)"));
    const QString etag = isQuran
        ? ConfigManager::instance().quranSuggestionsEtag()
        : ConfigManager::instance().lecturesSuggestionsEtag();
    if (!etag.isEmpty()) {
        req.setRawHeader("If-None-Match", etag.toUtf8());
    }

    QNetworkReply* reply = m_nam->get(req);
    connect(reply, &QNetworkReply::finished, this, [this, reply, cacheFileName, isQuran]() {
        reply->deleteLater();
        const int status = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
        if (status == 304) {
            return; // Not modified
        }
        if (reply->error() != QNetworkReply::NoError) {
            return;
        }
        const QByteArray body = reply->readAll();
        const SuggestionBundle parsed = parseSuggestionsJson(body);
        if (parsed.items.isEmpty()) {
            return;
        }

        QDir().mkpath(cacheDirPath());
        QSaveFile sf(cacheDirPath() + QLatin1Char('/') + cacheFileName);
        if (sf.open(QIODevice::WriteOnly)) {
            sf.write(body);
            sf.commit();
        }

        const QString newEtag = QString::fromUtf8(reply->rawHeader("ETag")).trimmed();
        if (!newEtag.isEmpty()) {
            if (isQuran) ConfigManager::instance().setQuranSuggestionsEtag(newEtag);
            else ConfigManager::instance().setLecturesSuggestionsEtag(newEtag);
            ConfigManager::instance().save();
        }

        if (isQuran) m_quran = parsed;
        else m_lectures = parsed;
        emit suggestionsUpdated();
    });
}

QList<Track> SuggestionsManager::shuffledSlice(const QList<Track>& items, int count)
{
    QList<Track> copy = items;
    std::mt19937 rng(QRandomGenerator::global()->generate());
    std::shuffle(copy.begin(), copy.end(), rng);
    if (count > 0 && copy.size() > count) {
        return copy.mid(0, count);
    }
    return copy;
}

QList<Track> SuggestionsManager::randomizedQuranSuggestions(int count) const
{
    return shuffledSlice(m_quran.items, count);
}

QList<Track> SuggestionsManager::randomizedLecturesSuggestions(int count) const
{
    return shuffledSlice(m_lectures.items, count);
}

} // namespace audcalc
