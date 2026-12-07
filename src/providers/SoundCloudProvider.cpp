#include "providers/SoundCloudProvider.hpp"

#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QRegularExpression>
#include <QTimer>
#include <QUrl>
#include <QUrlQuery>

#include <algorithm>
#include <utility>

namespace audcalc {

SoundCloudProvider::SoundCloudProvider(YtDlpEngine* engine, QObject* parent)
    : IProvider(parent)
    , m_engine(engine)
    , m_nam(new QNetworkAccessManager(this))
{
    m_nam->setRedirectPolicy(QNetworkRequest::NoLessSafeRedirectPolicy);
}

quint64 SoundCloudProvider::search(const QString& query, int limit, SearchCallback callback)
{
    const QString trimmed = query.trimmed();
    if (trimmed.isEmpty()) {
        QTimer::singleShot(0, this, [callback]() { callback(QList<Track>(), QString()); });
        return 0;
    }

    const quint64 reqId = m_nextId++;
    const int maxResults = std::clamp(limit, 1, 50);

    if (!m_clientId.isEmpty()) {
        searchApi(reqId, trimmed, maxResults, std::move(callback));
        return reqId;
    }

    // Fetch dynamic SoundCloud client_id from public web assets
    QNetworkRequest req(QUrl(QStringLiteral("https://soundcloud.com/")));
    req.setHeader(QNetworkRequest::UserAgentHeader,
                  QStringLiteral("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"));
    QNetworkReply* reply = m_nam->get(req);
    m_replies.insert(reqId, reply);
    QTimer::singleShot(6000, reply, [reply]() {
        if (reply->isRunning()) {
            reply->abort();
        }
    });

    connect(reply, &QNetworkReply::finished, this, [this, reqId, reply, trimmed, maxResults, callback]() {
        const bool tracked = m_replies.remove(reqId) > 0;
        reply->deleteLater();
        if (!tracked) {
            return;
        }
        if (reply->error() != QNetworkReply::NoError) {
            fallbackToYtDlp(reqId, trimmed, maxResults, callback);
            return;
        }
        const QString html = QString::fromUtf8(reply->readAll());
        static const QRegularExpression scriptRe(QStringLiteral(R"(https://a-v2\.sndcdn\.com/assets/[A-Za-z0-9\-_]+\.js)"));
        QRegularExpressionMatchIterator it = scriptRe.globalMatch(html);
        QString scriptUrl;
        while (it.hasNext()) {
            scriptUrl = it.next().captured(0);
        }
        if (scriptUrl.isEmpty()) {
            fallbackToYtDlp(reqId, trimmed, maxResults, callback);
            return;
        }

        QNetworkRequest jsReq{QUrl(scriptUrl)};
        QNetworkReply* jsReply = m_nam->get(jsReq);
        m_replies.insert(reqId, jsReply);
        QTimer::singleShot(6000, jsReply, [jsReply]() {
            if (jsReply->isRunning()) {
                jsReply->abort();
            }
        });
        connect(jsReply, &QNetworkReply::finished, this, [this, reqId, jsReply, trimmed, maxResults, callback]() {
            const bool stillTracked = m_replies.remove(reqId) > 0;
            jsReply->deleteLater();
            if (!stillTracked) {
                return;
            }
            if (jsReply->error() == QNetworkReply::NoError) {
                const QString js = QString::fromUtf8(jsReply->readAll());
                static const QRegularExpression cidRe(QStringLiteral(R"re(client_id\s*:\s*"([A-Za-z0-9]{24,40})")re"));
                const QRegularExpressionMatch m = cidRe.match(js);
                if (m.hasMatch()) {
                    m_clientId = m.captured(1);
                    searchApi(reqId, trimmed, maxResults, callback);
                    return;
                }
            }
            fallbackToYtDlp(reqId, trimmed, maxResults, callback);
        });
    });

    return reqId;
}

void SoundCloudProvider::searchApi(quint64 reqId, const QString& query, int limit, SearchCallback callback)
{
    QUrl url(QStringLiteral("https://api-v2.soundcloud.com/search/tracks"));
    QUrlQuery q;
    q.addQueryItem(QStringLiteral("q"), query);
    q.addQueryItem(QStringLiteral("client_id"), m_clientId);
    q.addQueryItem(QStringLiteral("limit"), QString::number(limit));
    url.setQuery(q);

    QNetworkRequest req(url);
    req.setHeader(QNetworkRequest::UserAgentHeader,
                  QStringLiteral("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0 Safari/537.36"));
    QNetworkReply* reply = m_nam->get(req);
    m_replies.insert(reqId, reply);
    QTimer::singleShot(8000, reply, [reply]() {
        if (reply->isRunning()) {
            reply->abort();
        }
    });

    connect(reply, &QNetworkReply::finished, this, [this, reqId, reply, query, limit, callback]() {
        const bool tracked = m_replies.remove(reqId) > 0;
        reply->deleteLater();
        if (!tracked) {
            return;
        }
        const int status = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
        if (status == 401 || status == 403) {
            m_clientId.clear();
        }
        if (reply->error() == QNetworkReply::NoError) {
            const QJsonArray col = QJsonDocument::fromJson(reply->readAll()).object().value(QStringLiteral("collection")).toArray();
            QList<Track> tracks;
            for (const QJsonValue& v : col) {
                const QJsonObject o = v.toObject();
                const qint64 idNum = static_cast<qint64>(o.value(QStringLiteral("id")).toDouble());
                const QString title = o.value(QStringLiteral("title")).toString().trimmed();
                const QString perm = o.value(QStringLiteral("permalink_url")).toString();
                if (idNum <= 0 || title.isEmpty() || perm.isEmpty()) {
                    continue;
                }
                Track t;
                t.source = Source::SoundCloud;
                t.id = QString::number(idNum);
                t.title = title;
                t.artist = o.value(QStringLiteral("user")).toObject().value(QStringLiteral("username")).toString().trimmed();
                t.category = o.value(QStringLiteral("genre")).toString().trimmed();
                t.durationMs = static_cast<qint64>(o.value(QStringLiteral("duration")).toDouble());
                t.webUrl = QUrl(perm);
                QString art = o.value(QStringLiteral("artwork_url")).toString();
                art.replace(QStringLiteral("-large."), QStringLiteral("-t500x500."));
                t.coverUrl = QUrl(art);
                t.hasVideo = false;
                tracks.append(t);
            }
            if (!tracks.isEmpty()) {
                callback(tracks, QString());
                return;
            }
        }
        fallbackToYtDlp(reqId, query, limit, callback);
    });
}

void SoundCloudProvider::fallbackToYtDlp(quint64 reqId, const QString& query, int limit, SearchCallback callback)
{
    if (!m_engine) {
        callback(QList<Track>(), QStringLiteral("yt-dlp is not available."));
        return;
    }
    const quint64 ytId = m_engine->search(Source::SoundCloud, query, limit,
        [this, reqId, callback](const QList<Track>& tracks, const QString& err) {
            if (m_ytdlpJobs.remove(reqId) == 0) {
                return;
            }
            callback(tracks, err);
        });
    if (ytId != 0) {
        m_ytdlpJobs.insert(reqId, ytId);
    }
}

quint64 SoundCloudProvider::resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback)
{
    Q_UNUSED(wantVideo)
    return resolveViaYtDlp(this, m_engine.data(), track, false, std::move(callback));
}

void SoundCloudProvider::cancel(quint64 requestId)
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
