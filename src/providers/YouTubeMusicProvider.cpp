#include "providers/YouTubeMusicProvider.hpp"

#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QTimer>
#include <QUrl>

#include <algorithm>
#include <utility>

namespace audcalc {

namespace {

qint64 parseYtmDuration(const QString& text)
{
    const QStringList parts = text.trimmed().split(QLatin1Char(':'));
    if (parts.size() < 2 || parts.size() > 3) {
        return 0;
    }
    qint64 secs = 0;
    for (const QString& p : parts) {
        bool ok = false;
        const qint64 v = p.toLongLong(&ok);
        if (!ok) {
            return 0;
        }
        secs = secs * 60 + v;
    }
    return secs * 1000;
}

QString colText(const QJsonObject& col)
{
    const QJsonArray runs = col.value(QStringLiteral("musicResponsiveListItemFlexColumnRenderer"))
                               .toObject()
                               .value(QStringLiteral("text"))
                               .toObject()
                               .value(QStringLiteral("runs"))
                               .toArray();
    QString out;
    for (const QJsonValue& v : runs) {
        out += v.toObject().value(QStringLiteral("text")).toString();
    }
    return out.trimmed();
}

void collectYtmItems(const QJsonValue& val, QList<Track>& out, int limit)
{
    if (out.size() >= limit) {
        return;
    }
    if (val.isArray()) {
        for (const QJsonValue& item : val.toArray()) {
            collectYtmItems(item, out, limit);
            if (out.size() >= limit) {
                return;
            }
        }
        return;
    }
    if (!val.isObject()) {
        return;
    }
    const QJsonObject obj = val.toObject();
    if (obj.contains(QStringLiteral("musicResponsiveListItemRenderer"))) {
        const QJsonObject r = obj.value(QStringLiteral("musicResponsiveListItemRenderer")).toObject();
        const QString videoId = r.value(QStringLiteral("playlistItemData")).toObject().value(QStringLiteral("videoId")).toString();
        const QJsonArray cols = r.value(QStringLiteral("flexColumns")).toArray();
        const QString title = !cols.isEmpty() ? colText(cols.at(0).toObject()) : QString();
        if (videoId.size() == 11 && !title.isEmpty()) {
            Track t;
            t.source = Source::YouTubeMusic;
            t.id = videoId;
            t.title = title;
            if (cols.size() > 1) {
                const QString meta = colText(cols.at(1).toObject());
                const QStringList parts = meta.split(QStringLiteral(" • "));
                if (!parts.isEmpty()) {
                    t.artist = parts.first().trimmed();
                }
                for (const QString& p : parts) {
                    const qint64 d = parseYtmDuration(p);
                    if (d > 0) {
                        t.durationMs = d;
                    }
                }
            }
            t.webUrl = QUrl(QStringLiteral("https://music.youtube.com/watch?v=") + videoId);
            t.coverUrl = QUrl(QStringLiteral("https://i.ytimg.com/vi/%1/mqdefault.jpg").arg(videoId));
            t.hasVideo = true;
            out.append(t);
        }
        return;
    }
    for (auto it = obj.constBegin(); it != obj.constEnd(); ++it) {
        collectYtmItems(it.value(), out, limit);
        if (out.size() >= limit) {
            return;
        }
    }
}

} // namespace

YouTubeMusicProvider::YouTubeMusicProvider(YtDlpEngine* engine, QObject* parent)
    : IProvider(parent)
    , m_engine(engine)
    , m_nam(new QNetworkAccessManager(this))
{
    m_nam->setRedirectPolicy(QNetworkRequest::NoLessSafeRedirectPolicy);
}

quint64 YouTubeMusicProvider::search(const QString& query, int limit, SearchCallback callback)
{
    const QString trimmed = query.trimmed();
    if (trimmed.isEmpty()) {
        QTimer::singleShot(0, this, [callback]() { callback(QList<Track>(), QString()); });
        return 0;
    }

    const quint64 reqId = m_nextId++;
    const int maxResults = std::clamp(limit, 1, 50);

    QJsonObject client;
    client.insert(QStringLiteral("clientName"), QStringLiteral("WEB_REMIX"));
    client.insert(QStringLiteral("clientVersion"), QStringLiteral("1.20240724.01.00"));
    client.insert(QStringLiteral("hl"), QStringLiteral("en"));
    QJsonObject context;
    context.insert(QStringLiteral("client"), client);
    QJsonObject payload;
    payload.insert(QStringLiteral("context"), context);
    payload.insert(QStringLiteral("query"), trimmed);

    QNetworkRequest req(QUrl(QStringLiteral("https://music.youtube.com/youtubei/v1/search?prettyPrint=false")));
    req.setHeader(QNetworkRequest::ContentTypeHeader, QStringLiteral("application/json"));
    req.setHeader(QNetworkRequest::UserAgentHeader,
                  QStringLiteral("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"));

    QNetworkReply* reply = m_nam->post(req, QJsonDocument(payload).toJson(QJsonDocument::Compact));
    m_replies.insert(reqId, reply);
    QTimer::singleShot(8000, reply, [reply]() {
        if (reply->isRunning()) {
            reply->abort();
        }
    });

    connect(reply, &QNetworkReply::finished, this, [this, reqId, reply, trimmed, maxResults, callback]() {
        const bool wasTracked = m_replies.remove(reqId) > 0;
        reply->deleteLater();
        if (!wasTracked) {
            return;
        }

        if (reply->error() == QNetworkReply::NoError) {
            const QJsonObject root = QJsonDocument::fromJson(reply->readAll()).object();
            QList<Track> tracks;
            collectYtmItems(root.value(QStringLiteral("contents")), tracks, maxResults);
            if (!tracks.isEmpty()) {
                callback(tracks, QString());
                return;
            }
        }

        if (!m_engine) {
            callback(QList<Track>(), QStringLiteral("yt-dlp is not available."));
            return;
        }
        const quint64 ytId = m_engine->search(Source::YouTubeMusic, trimmed, maxResults,
            [this, reqId, callback](const QList<Track>& tracks, const QString& err) {
                if (m_ytdlpJobs.remove(reqId) == 0) {
                    return;
                }
                callback(tracks, err);
            });
        if (ytId != 0) {
            m_ytdlpJobs.insert(reqId, ytId);
        }
    });

    return reqId;
}

quint64 YouTubeMusicProvider::resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback)
{
    return resolveViaYtDlp(this, m_engine.data(), track, wantVideo, std::move(callback));
}

void YouTubeMusicProvider::cancel(quint64 requestId)
{
    if (QPointer<QNetworkReply> r = m_replies.take(requestId)) {
        r->abort();
    }
    const quint64 ytId = m_ytdlpJobs.take(requestId);
    if (ytId != 0 && m_engine) {
        m_engine->cancel(ytId);
    }
}

} // namespace audcalc
