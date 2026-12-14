#include "providers/ArchiveOrgProvider.hpp"

#include <algorithm>

#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkRequest>
#include <QTimer>
#include <QUrlQuery>

#include "core/ConfigManager.hpp"

namespace audcalc {

namespace {
const QString kUserAgent = QStringLiteral("Mozilla/5.0 (compatible; audcalc/4.0; +https://github.com/arcalc/audcalc)");

QString firstString(const QJsonValue& v)
{
    if (v.isString()) return v.toString();
    if (v.isArray() && !v.toArray().isEmpty()) return v.toArray().first().toString();
    return QString();
}
} // namespace

ArchiveOrgProvider::ArchiveOrgProvider(QObject* parent)
    : IProvider(parent)
    , m_nam(new QNetworkAccessManager(this))
{
}

QList<Track> ArchiveOrgProvider::parseSearchJson(const QByteArray& json)
{
    QList<Track> out;
    const QJsonDocument doc = QJsonDocument::fromJson(json);
    if (!doc.isObject()) return out;
    const QJsonArray docs = doc.object()
        .value(QStringLiteral("response")).toObject()
        .value(QStringLiteral("docs")).toArray();
    for (const QJsonValue& val : docs) {
        const QJsonObject o = val.toObject();
        const QString identifier = o.value(QStringLiteral("identifier")).toString().trimmed();
        if (identifier.isEmpty()) continue;

        Track t;
        t.id       = identifier;
        t.source   = Source::ArchiveOrg;
        t.title    = firstString(o.value(QStringLiteral("title")));
        if (t.title.isEmpty()) t.title = identifier;
        t.artist   = firstString(o.value(QStringLiteral("creator")));
        if (t.artist.isEmpty()) t.artist = QStringLiteral("Internet Archive");
        t.album    = firstString(o.value(QStringLiteral("collection")));
        t.category = QStringLiteral("Archive.org");
        t.webUrl   = QUrl(QStringLiteral("https://archive.org/details/") + identifier);
        t.coverUrl = QUrl(QStringLiteral("https://archive.org/services/img/") + identifier);
        t.hasVideo = false;
        out.append(t);
    }
    return out;
}

QUrl ArchiveOrgProvider::pickBestAudioUrl(const QByteArray& metadataJson, const QString& identifier,
                                          const QString& preferredFormat, qint64* outDurationMs)
{
    const QJsonDocument doc = QJsonDocument::fromJson(metadataJson);
    if (!doc.isObject()) return {};
    const QJsonArray files = doc.object().value(QStringLiteral("files")).toArray();

    struct Candidate {
        QString name;
        int     rank = 999;
        qint64  durationMs = 0;
    };
    QList<Candidate> candidates;

    const QString pref = preferredFormat.trimmed().toLower();
    for (const QJsonValue& val : files) {
        const QJsonObject f = val.toObject();
        const QString name = f.value(QStringLiteral("name")).toString();
        const QString lower = name.toLower();
        if (lower.isEmpty()) continue;

        int rank = 999;
        if (lower.endsWith(QLatin1String(".flac")))      rank = (pref == QLatin1String("flac")) ? 0 : 1;
        else if (lower.endsWith(QLatin1String(".opus"))) rank = (pref == QLatin1String("opus")) ? 0 : 2;
        else if (lower.endsWith(QLatin1String(".m4a")))  rank = (pref == QLatin1String("m4a"))  ? 0 : 3;
        else if (lower.endsWith(QLatin1String(".mp3")))  rank = (pref == QLatin1String("mp3"))  ? 0 : 4;
        else if (lower.endsWith(QLatin1String(".ogg")))  rank = 5;
        else continue;

        Candidate c;
        c.name = name;
        c.rank = rank;
        const QString lenStr = f.value(QStringLiteral("length")).toString();
        bool ok = false;
        const double secs = lenStr.toDouble(&ok);
        if (ok && secs > 0.0) {
            c.durationMs = static_cast<qint64>(secs * 1000.0);
        }
        candidates.append(c);
    }

    if (candidates.isEmpty()) return {};
    std::sort(candidates.begin(), candidates.end(), [](const Candidate& a, const Candidate& b) {
        return a.rank < b.rank;
    });
    if (outDurationMs && candidates.first().durationMs > 0) {
        *outDurationMs = candidates.first().durationMs;
    }
    const QString encoded = QString::fromUtf8(QUrl::toPercentEncoding(candidates.first().name, "/"));
    return QUrl(QStringLiteral("https://archive.org/download/%1/%2").arg(identifier, encoded));
}

quint64 ArchiveOrgProvider::search(const QString& query, int limit, SearchCallback callback)
{
    const QString qTrim = query.trimmed();
    if (qTrim.isEmpty()) {
        QTimer::singleShot(0, this, [callback]() { callback({}, QString()); });
        return 0;
    }

    QUrl url(QStringLiteral("https://archive.org/advancedsearch.php"));
    QUrlQuery uq;
    uq.addQueryItem(QStringLiteral("q"), QStringLiteral("(%1) AND mediatype:(audio)").arg(qTrim));
    uq.addQueryItem(QStringLiteral("fl[]"), QStringLiteral("identifier"));
    uq.addQueryItem(QStringLiteral("fl[]"), QStringLiteral("title"));
    uq.addQueryItem(QStringLiteral("fl[]"), QStringLiteral("creator"));
    uq.addQueryItem(QStringLiteral("fl[]"), QStringLiteral("collection"));
    uq.addQueryItem(QStringLiteral("rows"), QString::number(std::clamp(limit, 1, 50)));
    uq.addQueryItem(QStringLiteral("page"), QStringLiteral("1"));
    uq.addQueryItem(QStringLiteral("output"), QStringLiteral("json"));
    url.setQuery(uq);

    QNetworkRequest req(url);
    req.setHeader(QNetworkRequest::UserAgentHeader, kUserAgent);

    const quint64 reqId = m_nextId++;
    QNetworkReply* reply = m_nam->get(req);
    m_pending.insert(reqId, reply);

    connect(reply, &QNetworkReply::finished, this, [this, reqId, reply, callback]() {
        m_pending.remove(reqId);
        reply->deleteLater();
        if (reply->error() == QNetworkReply::OperationCanceledError) {
            return;
        }
        if (reply->error() != QNetworkReply::NoError) {
            callback({}, reply->errorString());
            return;
        }
        callback(parseSearchJson(reply->readAll()), QString());
    });
    return reqId;
}

quint64 ArchiveOrgProvider::resolvePlayable(const Track& track, bool, ResolveCallback callback)
{
    const QString identifier = track.id.trimmed();
    if (identifier.isEmpty()) {
        QTimer::singleShot(0, this, [callback, track]() {
            callback(StreamInfo(), track, QStringLiteral("Invalid Archive.org identifier."));
        });
        return 0;
    }

    const std::optional<StreamInfo> cached = DatabaseManager::instance().getStream(track.uid(), QStringLiteral("audio"));
    if (cached.has_value()) {
        const StreamInfo info = *cached;
        QTimer::singleShot(0, this, [callback, info, track]() { callback(info, track, QString()); });
        return 0;
    }

    QUrl metaUrl(QStringLiteral("https://archive.org/metadata/") + identifier);
    QNetworkRequest req(metaUrl);
    req.setHeader(QNetworkRequest::UserAgentHeader, kUserAgent);

    const quint64 reqId = m_nextId++;
    QNetworkReply* reply = m_nam->get(req);
    m_pending.insert(reqId, reply);

    connect(reply, &QNetworkReply::finished, this, [this, reqId, reply, track, identifier, callback]() {
        m_pending.remove(reqId);
        reply->deleteLater();
        if (reply->error() == QNetworkReply::OperationCanceledError) {
            return;
        }
        if (reply->error() != QNetworkReply::NoError) {
            callback(StreamInfo(), track, reply->errorString());
            return;
        }
        qint64 durMs = track.durationMs;
        const QUrl direct = pickBestAudioUrl(reply->readAll(), identifier, QStringLiteral("any"), &durMs);
        if (!direct.isValid()) {
            callback(StreamInfo(), track, QStringLiteral("No playable audio file found in Archive.org item."));
            return;
        }
        StreamInfo info;
        info.audioUrl = direct.toString();
        info.durationMs = durMs;
        info.httpHeaders = {
            QStringLiteral("User-Agent: ") + kUserAgent,
            QStringLiteral("Referer: https://archive.org/")
        };
        DatabaseManager::instance().putStream(track.uid(), QStringLiteral("audio"), info);
        Track resolved = track;
        if (durMs > 0) resolved.durationMs = durMs;
        callback(info, resolved, QString());
    });
    return reqId;
}

void ArchiveOrgProvider::cancel(quint64 requestId)
{
    const auto it = m_pending.find(requestId);
    if (it != m_pending.end()) {
        if (it.value()) {
            it.value()->abort();
        }
        m_pending.erase(it);
    }
}

} // namespace audcalc
