#include "providers/SpotifyProvider.hpp"

#include <QJsonArray>
#include <QJsonDocument>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QTimer>
#include <QDateTime>
#include <QRegularExpression>
#include <QUrl>
#include <QUrlQuery>

#include <algorithm>
#include <utility>

#include "core/ConfigManager.hpp"
#include "providers/TrackMatcher.hpp"

namespace audcalc {

namespace {

constexpr double kStopScore = 0.80;     // good enough, stop searching
constexpr double kAcceptScore = 0.50;   // minimum score to accept a bridged match

QString jstr(const QJsonObject& o, const char* key) { return o.value(QLatin1String(key)).toString(); }
QJsonObject jobj(const QJsonObject& o, const char* key) { return o.value(QLatin1String(key)).toObject(); }
QJsonArray jarr(const QJsonObject& o, const char* key) { return o.value(QLatin1String(key)).toArray(); }

// The embed page carries its data as JSON in <script id="__NEXT_DATA__">.
QJsonObject parseEmbedEntity(const QByteArray& html)
{
    const qsizetype tag = html.indexOf("__NEXT_DATA__");
    if (tag < 0) {
        return QJsonObject();
    }
    const qsizetype start = html.indexOf('>', tag) + 1;
    const qsizetype end = html.indexOf("</script>", start);
    if (start <= 0 || end < 0) {
        return QJsonObject();
    }
    const QJsonObject root = QJsonDocument::fromJson(html.mid(start, end - start)).object();
    const QJsonObject pageProps = jobj(jobj(root, "props"), "pageProps");
    QJsonObject entity = jobj(jobj(jobj(pageProps, "state"), "data"), "entity");
    if (entity.isEmpty()) {
        entity = jobj(jobj(pageProps, "data"), "entity");
    }
    return entity;
}

QString imageUrl(const QJsonObject& e)
{
    const QJsonArray sources = jarr(jobj(e, "coverArt"), "sources");
    if (!sources.isEmpty()) {
        return jstr(sources.first().toObject(), "url");
    }
    const QJsonArray images = jarr(jobj(e, "visualIdentity"), "image");
    if (!images.isEmpty()) {
        return jstr(images.last().toObject(), "url");
    }
    return QString();
}

Track trackFromEntity(const QJsonObject& e, const QString& fallbackId, const QString& albumName,
                      const QString& albumCover)
{
    QString id = fallbackId;
    const QString uri = jstr(e, "uri");
    if (uri.startsWith(QLatin1String("spotify:track:"))) {
        id = uri.mid(14);
    }

    Track t;
    t.source = Source::Spotify;
    t.id = id;
    t.title = !jstr(e, "name").isEmpty() ? jstr(e, "name") : jstr(e, "title");

    QStringList artists;
    const QJsonArray artistArray = jarr(e, "artists");
    for (const QJsonValue& a : artistArray) {
        const QString name = jstr(a.toObject(), "name");
        if (!name.isEmpty()) {
            artists.append(name);
        }
    }
    t.artist = artists.isEmpty() ? jstr(e, "subtitle") : artists.join(QStringLiteral(", "));
    t.album = albumName;
    t.durationMs = static_cast<qint64>(e.value(QLatin1String("duration")).toDouble());
    if (t.durationMs == 0) {
        t.durationMs = static_cast<qint64>(e.value(QLatin1String("duration_ms")).toDouble());
    }
    const QString cover = imageUrl(e);
    t.coverUrl = QUrl(cover.isEmpty() ? albumCover : cover);
    t.webUrl = QUrl(QStringLiteral("https://open.spotify.com/track/") + id);
    t.hasVideo = true;   // bridged to a YouTube match
    return t;
}

} // namespace

struct SpotifyProvider::BridgeJob {
    Track                             track;
    bool                              wantVideo = false;
    ResolveCallback                   callback;
    quint64                           id = 0;
    QList<std::pair<Source, QString>> steps;
    int                               index = 0;
    Track                             best;
    double                            bestScore = 0.0;
    quint64                           activeRequest = 0;
    bool                              cancelled = false;
};

SpotifyProvider::SpotifyProvider(YtDlpEngine* engine, QObject* parent)
    : IProvider(parent)
    , m_engine(engine)
    , m_nam(new QNetworkAccessManager(this))
{
    m_nam->setRedirectPolicy(QNetworkRequest::NoLessSafeRedirectPolicy);
}

SpotifyProvider::~SpotifyProvider() = default;

quint64 SpotifyProvider::search(const QString& query, int limit, SearchCallback callback)
{
    const QString trimmed = query.trimmed();
    if (trimmed.isEmpty()) {
        QTimer::singleShot(0, this, [callback]() { callback(QList<Track>(), QString()); });
        return 0;
    }

    const quint64 reqId = m_nextRequestId++;

    // Direct Spotify URL or URI support
    static const QRegularExpression spRe(QStringLiteral(R"((?:open\.spotify\.com/|spotify:)(track|album|playlist)[/:]([A-Za-z0-9]+))"));
    const QRegularExpressionMatch m = spRe.match(trimmed);
    if (m.hasMatch()) {
        const QString type = m.captured(1);
        const QString id = m.captured(2);
        if (type == QLatin1String("track")) {
            lookupTrack(id, [callback](const Track& t, const QString& err) {
                callback(t.isValid() ? QList<Track>{t} : QList<Track>(), err);
            });
        } else if (type == QLatin1String("album")) {
            lookupAlbum(id, [callback](const QString&, const QList<Track>& tracks, const QString& err) {
                callback(tracks, err);
            });
        } else {
            lookupPlaylist(id, [callback](const QString&, const QList<Track>& tracks, const QString& err) {
                callback(tracks, err);
            });
        }
        return reqId;
    }

    const ConfigManager& cfg = ConfigManager::instance();
    const QString clientId = cfg.spotifyClientId();
    const QString clientSecret = cfg.spotifyClientSecret();

    if (!clientId.isEmpty() && !clientSecret.isEmpty()) {
        const qint64 now = QDateTime::currentSecsSinceEpoch();
        if (!m_oauthToken.isEmpty() && now < m_oauthExpiresAt - 60) {
            searchWithToken(m_oauthToken, trimmed, limit, std::move(callback));
            return reqId;
        }

        QNetworkRequest tokenReq(QUrl(QStringLiteral("https://accounts.spotify.com/api/token")));
        tokenReq.setHeader(QNetworkRequest::ContentTypeHeader, QStringLiteral("application/x-www-form-urlencoded"));
        const QByteArray creds = (clientId + QLatin1Char(':') + clientSecret).toUtf8().toBase64();
        tokenReq.setRawHeader("Authorization", QByteArrayLiteral("Basic ") + creds);
        QNetworkReply* reply = m_nam->post(tokenReq, QByteArrayLiteral("grant_type=client_credentials"));
        connect(reply, &QNetworkReply::finished, this, [this, reply, trimmed, limit, callback]() {
            reply->deleteLater();
            if (reply->error() == QNetworkReply::NoError) {
                const QJsonObject obj = QJsonDocument::fromJson(reply->readAll()).object();
                const QString token = obj.value(QStringLiteral("access_token")).toString();
                const int expiresIn = obj.value(QStringLiteral("expires_in")).toInt(3600);
                if (!token.isEmpty()) {
                    m_oauthToken = token;
                    m_oauthExpiresAt = QDateTime::currentSecsSinceEpoch() + expiresIn;
                    searchWithToken(token, trimmed, limit, callback);
                    return;
                }
            }
            searchPublicFallback(trimmed, limit, callback);
        });
        return reqId;
    }

    searchPublicFallback(trimmed, limit, std::move(callback));
    return reqId;
}

void SpotifyProvider::searchWithToken(const QString& token, const QString& query, int limit, SearchCallback callback)
{
    QUrl url(QStringLiteral("https://api.spotify.com/v1/search"));
    QUrlQuery q;
    q.addQueryItem(QStringLiteral("q"), query);
    q.addQueryItem(QStringLiteral("type"), QStringLiteral("track"));
    q.addQueryItem(QStringLiteral("limit"), QString::number(std::clamp(limit, 1, 50)));
    url.setQuery(q);

    QNetworkRequest req(url);
    req.setRawHeader("Authorization", QByteArrayLiteral("Bearer ") + token.toUtf8());
    QNetworkReply* reply = m_nam->get(req);
    QTimer::singleShot(15000, reply, [reply]() {
        if (reply->isRunning()) {
            reply->abort();
        }
    });
    connect(reply, &QNetworkReply::finished, this, [this, reply, query, limit, callback]() {
        reply->deleteLater();
        if (reply->error() != QNetworkReply::NoError) {
            searchPublicFallback(query, limit, callback);
            return;
        }
        const QJsonObject root = QJsonDocument::fromJson(reply->readAll()).object();
        const QJsonArray items = jarr(jobj(root, "tracks"), "items");
        QList<Track> tracks;
        for (const QJsonValue& v : items) {
            const QJsonObject item = v.toObject();
            const QString id = jstr(item, "id");
            const QString title = jstr(item, "name");
            if (id.isEmpty() || title.isEmpty()) {
                continue;
            }
            const QJsonObject albumObj = jobj(item, "album");
            QString cover;
            const QJsonArray imgs = jarr(albumObj, "images");
            if (!imgs.isEmpty()) {
                cover = jstr(imgs.first().toObject(), "url");
            }
            const Track t = trackFromEntity(item, id, jstr(albumObj, "name"), cover);
            if (t.isValid()) {
                tracks.append(t);
            }
        }
        callback(tracks, QString());
    });
}

void SpotifyProvider::searchPublicFallback(const QString& query, int limit, SearchCallback callback)
{
    QUrl url(QStringLiteral("https://itunes.apple.com/search"));
    QUrlQuery q;
    q.addQueryItem(QStringLiteral("term"), query);
    q.addQueryItem(QStringLiteral("entity"), QStringLiteral("song"));
    q.addQueryItem(QStringLiteral("limit"), QString::number(std::clamp(limit, 1, 50)));
    url.setQuery(q);

    QNetworkRequest req(url);
    req.setHeader(QNetworkRequest::UserAgentHeader, QStringLiteral("audcalc/3.0.0"));
    QNetworkReply* reply = m_nam->get(req);
    QTimer::singleShot(15000, reply, [reply]() {
        if (reply->isRunning()) {
            reply->abort();
        }
    });
    connect(reply, &QNetworkReply::finished, this, [reply, callback]() {
        reply->deleteLater();
        if (reply->error() != QNetworkReply::NoError) {
            callback(QList<Track>(), QStringLiteral("Spotify search failed: ") + reply->errorString());
            return;
        }
        const QJsonObject root = QJsonDocument::fromJson(reply->readAll()).object();
        const QJsonArray results = root.value(QStringLiteral("results")).toArray();
        QList<Track> tracks;
        for (const QJsonValue& v : results) {
            const QJsonObject o = v.toObject();
            const QString title = o.value(QStringLiteral("trackName")).toString().trimmed();
            const QString artist = o.value(QStringLiteral("artistName")).toString().trimmed();
            const qint64 trackId = static_cast<qint64>(o.value(QStringLiteral("trackId")).toDouble());
            if (title.isEmpty() || trackId <= 0) {
                continue;
            }
            Track t;
            t.source = Source::Spotify;
            t.id = QStringLiteral("sp_") + QString::number(trackId);
            t.title = title;
            t.artist = artist;
            t.album = o.value(QStringLiteral("collectionName")).toString().trimmed();
            t.durationMs = static_cast<qint64>(o.value(QStringLiteral("trackTimeMillis")).toDouble());
            QString art = o.value(QStringLiteral("artworkUrl100")).toString();
            art.replace(QStringLiteral("100x100bb"), QStringLiteral("600x600bb"));
            t.coverUrl = QUrl(art);
            const QString searchEnc = QString::fromLatin1(QUrl::toPercentEncoding(artist + QLatin1Char(' ') + title));
            t.webUrl = QUrl(QStringLiteral("https://open.spotify.com/search/") + searchEnc);
            t.hasVideo = true;
            tracks.append(t);
        }
        callback(tracks, QString());
    });
}

// ---- link lookups (public embed pages) --------------------------------------

void SpotifyProvider::fetchEntity(const QString& type, const QString& id, EntityCallback callback)
{
    QNetworkRequest request(QUrl(QStringLiteral("https://open.spotify.com/embed/") + type + QLatin1Char('/') + id));
    request.setHeader(QNetworkRequest::UserAgentHeader,
                      QStringLiteral("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "
                                     "Chrome/124.0 Safari/537.36"));
    QNetworkReply* reply = m_nam->get(request);
    QTimer::singleShot(20000, reply, [reply]() {
        if (reply->isRunning()) {
            reply->abort();
        }
    });
    connect(reply, &QNetworkReply::finished, this, [reply, callback]() {
        reply->deleteLater();
        if (reply->error() != QNetworkReply::NoError) {
            callback(QJsonObject(), QStringLiteral("Could not reach Spotify: ") + reply->errorString());
            return;
        }
        const QJsonObject entity = parseEmbedEntity(reply->readAll());
        if (entity.isEmpty()) {
            callback(QJsonObject(), QStringLiteral("Could not read the Spotify page. The link may be private or Spotify changed its page format."));
            return;
        }
        callback(entity, QString());
    });
}

void SpotifyProvider::lookupTrack(const QString& id, TrackLookupCallback callback)
{
    fetchEntity(QStringLiteral("track"), id, [id, callback](const QJsonObject& entity, const QString& error) {
        if (!error.isEmpty()) {
            callback(Track(), error);
            return;
        }
        const Track t = trackFromEntity(entity, id, QString(), QString());
        callback(t, t.isValid() ? QString() : QStringLiteral("Spotify returned no track data."));
    });
}

void SpotifyProvider::lookupList(const QString& type, const QString& id, ListLookupCallback callback)
{
    fetchEntity(type, id, [callback](const QJsonObject& entity, const QString& error) {
        if (!error.isEmpty()) {
            callback(QString(), QList<Track>(), error);
            return;
        }
        const QString title = !jstr(entity, "name").isEmpty() ? jstr(entity, "name") : jstr(entity, "title");
        const bool isAlbum = jstr(entity, "type") == QLatin1String("album");
        const QString cover = imageUrl(entity);
        QList<Track> tracks;
        const QJsonArray list = jarr(entity, "trackList");
        for (const QJsonValue& v : list) {
            const Track t = trackFromEntity(v.toObject(), QString(), isAlbum ? title : QString(), cover);
            if (t.isValid()) {
                tracks.append(t);
            }
        }
        callback(title, tracks,
                 tracks.isEmpty() ? QStringLiteral("No tracks were found in that Spotify link.") : QString());
    });
}

void SpotifyProvider::lookupPlaylist(const QString& id, ListLookupCallback callback)
{
    lookupList(QStringLiteral("playlist"), id, std::move(callback));
}

void SpotifyProvider::lookupAlbum(const QString& id, ListLookupCallback callback)
{
    lookupList(QStringLiteral("album"), id, std::move(callback));
}

// ---- bridging to a playable source -------------------------------------------

quint64 SpotifyProvider::resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback)
{
    const QString mode = wantVideo ? QStringLiteral("video") : QStringLiteral("audio");
    const std::optional<StreamInfo> cached = DatabaseManager::instance().getStream(track.uid(), mode);
    if (cached.has_value()) {
        const StreamInfo info = *cached;
        QTimer::singleShot(0, this, [callback, info, track]() { callback(info, track, QString()); });
        return 0;
    }
    if (!m_engine) {
        QTimer::singleShot(0, this, [callback, track]() {
            callback(StreamInfo(), track, QStringLiteral("yt-dlp is not available."));
        });
        return 0;
    }

    auto job = std::make_shared<BridgeJob>();
    job->track = track;
    job->wantVideo = wantVideo;
    job->callback = std::move(callback);
    job->id = m_nextRequestId++;

    const QString text = matcher::searchQuery(track);
    job->steps.append(std::pair<Source, QString>(Source::YouTubeMusic, text));
    job->steps.append(std::pair<Source, QString>(Source::YouTube, text));
    job->steps.append(std::pair<Source, QString>(Source::SoundCloud, text));

    m_bridges.insert(job->id, job);
    runBridgeStep(job);
    return job->id;
}

void SpotifyProvider::runBridgeStep(const std::shared_ptr<BridgeJob>& job)
{
    if (job->cancelled) {
        return;
    }
    if (job->index >= job->steps.size() || job->bestScore >= kStopScore) {
        finishBridge(job);
        return;
    }
    const std::pair<Source, QString> step = job->steps.at(job->index);
    ++job->index;

    job->activeRequest = m_engine->search(step.first, step.second, 6,
        [this, job](const QList<Track>& found, const QString& error) {
            Q_UNUSED(error)
            job->activeRequest = 0;
            if (job->cancelled) {
                return;
            }
            for (const Track& candidate : found) {
                const double s = matcher::score(job->track, candidate);
                if (s > job->bestScore) {
                    job->bestScore = s;
                    job->best = candidate;
                }
            }
            runBridgeStep(job);
        });
}

void SpotifyProvider::finishBridge(const std::shared_ptr<BridgeJob>& job)
{
    if (job->cancelled) {
        return;
    }
    if (!job->best.isValid() || job->bestScore < kAcceptScore) {
        m_bridges.remove(job->id);
        job->callback(StreamInfo(), job->track,
                      QStringLiteral("No playable match was found for this Spotify track."));
        return;
    }

    const Track via = job->best;
    const bool wantVideo = job->wantVideo && via.hasVideo;
    const QString viaMode = wantVideo ? QStringLiteral("video") : QStringLiteral("audio");
    const QString requestedMode = job->wantVideo ? QStringLiteral("video") : QStringLiteral("audio");

    const std::optional<StreamInfo> cached = DatabaseManager::instance().getStream(via.uid(), viaMode);
    if (cached.has_value()) {
        const StreamInfo info = *cached;
        m_bridges.remove(job->id);
        DatabaseManager::instance().putStream(job->track.uid(), requestedMode, info);
        QTimer::singleShot(0, this, [job, info, via]() { job->callback(info, via, QString()); });
        return;
    }

    job->activeRequest = m_engine->resolveStream(via, wantVideo,
        [this, job, via, viaMode, requestedMode](const StreamInfo& info, const QString& error) {
            job->activeRequest = 0;
            m_bridges.remove(job->id);
            if (job->cancelled) {
                return;
            }
            if (!error.isEmpty() || !info.isValid()) {
                job->callback(StreamInfo(), via, error.isEmpty() ? QStringLiteral("No stream was returned.") : error);
                return;
            }
            DatabaseManager::instance().putStream(via.uid(), viaMode, info);
            DatabaseManager::instance().putStream(job->track.uid(), requestedMode, info);
            job->callback(info, via, QString());
        });
}

void SpotifyProvider::cancel(quint64 requestId)
{
    if (requestId == 0) {
        return;
    }
    const std::shared_ptr<BridgeJob> job = m_bridges.take(requestId);
    if (job) {
        job->cancelled = true;
        if (job->activeRequest != 0 && m_engine) {
            m_engine->cancel(job->activeRequest);
        }
    }
}

} // namespace audcalc
