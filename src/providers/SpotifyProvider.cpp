#include "providers/SpotifyProvider.hpp"

#include <algorithm>

#include <QDateTime>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QNetworkAccessManager>
#include <QNetworkReply>
#include <QNetworkRequest>
#include <QTimer>
#include <QUrl>
#include <QUrlQuery>

#include <utility>

#include "core/ConfigManager.hpp"
#include "providers/TrackMatcher.hpp"

namespace audcalc {

namespace {

constexpr double kStopScore = 0.80;      // good enough, stop searching
constexpr double kAcceptScore = 0.50;    // minimum score to accept a bridged match
constexpr int kMaxSpotifyLimit = 10;

QString jstr(const QJsonObject& o, const char* key) { return o.value(QLatin1String(key)).toString(); }
QJsonObject jobj(const QJsonObject& o, const char* key) { return o.value(QLatin1String(key)).toObject(); }
QJsonArray jarr(const QJsonObject& o, const char* key) { return o.value(QLatin1String(key)).toArray(); }

QString describeError(int status, const QJsonObject& body, const QString& networkError)
{
    QString message;
    const QJsonValue err = body.value(QLatin1String("error"));
    if (err.isObject()) {
        message = err.toObject().value(QLatin1String("message")).toString();
    } else if (err.isString()) {
        message = jstr(body, "error_description");
        if (message.isEmpty()) {
            message = err.toString();
        }
    }
    if (message.isEmpty()) {
        message = networkError;
    }
    if (status > 0) {
        return QStringLiteral("Spotify error %1: %2").arg(status).arg(message);
    }
    return QStringLiteral("Spotify request failed: %1").arg(message);
}

QList<Track> parseTracks(const QJsonObject& root)
{
    QList<Track> out;
    const QJsonArray items = jarr(jobj(root, "tracks"), "items");
    for (const QJsonValue& v : items) {
        const QJsonObject o = v.toObject();
        Track t;
        t.source = Source::Spotify;
        t.id = jstr(o, "id");
        t.title = jstr(o, "name");

        QStringList artists;
        const QJsonArray artistArray = jarr(o, "artists");
        for (const QJsonValue& a : artistArray) {
            const QString name = jstr(a.toObject(), "name");
            if (!name.isEmpty()) {
                artists.append(name);
            }
        }
        t.artist = artists.join(QStringLiteral(", "));

        const QJsonObject album = jobj(o, "album");
        t.album = jstr(album, "name");

        // Prefer the image closest to 300 px.
        QString cover;
        int bestDelta = 1 << 30;
        const QJsonArray images = jarr(album, "images");
        for (const QJsonValue& im : images) {
            const QJsonObject io = im.toObject();
            const int delta = qAbs(io.value(QLatin1String("width")).toInt(640) - 300);
            if (cover.isEmpty() || delta < bestDelta) {
                cover = jstr(io, "url");
                bestDelta = delta;
            }
        }
        t.coverUrl = QUrl(cover);

        t.durationMs = static_cast<qint64>(o.value(QLatin1String("duration_ms")).toDouble());
        t.isrc = jstr(jobj(o, "external_ids"), "isrc");

        QString page = jstr(jobj(o, "external_urls"), "spotify");
        if (page.isEmpty() && !t.id.isEmpty()) {
            page = QStringLiteral("https://open.spotify.com/track/") + t.id;
        }
        t.webUrl = QUrl(page);
        t.hasVideo = true;   // bridged to a YouTube match

        if (t.isValid()) {
            out.append(t);
        }
    }
    return out;
}

} // namespace

struct SpotifyProvider::BridgeJob {
    Track                                    track;
    bool                                     wantVideo = false;
    ResolveCallback                          callback;
    quint64                                  id = 0;
    QList<std::pair<Source, QString>>        steps;
    int                                      index = 0;
    Track                                    best;
    double                                   bestScore = 0.0;
    quint64                                  activeRequest = 0;
    bool                                     cancelled = false;
};

SpotifyProvider::SpotifyProvider(YtDlpEngine* engine, QObject* parent)
    : IProvider(parent)
    , m_engine(engine)
    , m_nam(new QNetworkAccessManager(this))
{
    m_nam->setRedirectPolicy(QNetworkRequest::NoLessSafeRedirectPolicy);
    connect(&ConfigManager::instance(), &ConfigManager::settingsChanged, this, &SpotifyProvider::onSettingsChanged);
    onSettingsChanged();
}

SpotifyProvider::~SpotifyProvider() = default;

void SpotifyProvider::onSettingsChanged()
{
    ConfigManager& cfg = ConfigManager::instance();
    const QString snapshot = cfg.spotifyClientId() + QLatin1Char('|') + cfg.spotifyClientSecret()
                             + QLatin1Char('|') + cfg.spotifyAccessToken();
    if (snapshot == m_credentialSnapshot) {
        return;
    }
    m_credentialSnapshot = snapshot;
    m_clientToken.clear();
    m_clientTokenExpiry = 0;
    m_userTokenRejected = false;
}

bool SpotifyProvider::isAvailable() const
{
    const ConfigManager& cfg = ConfigManager::instance();
    return (!cfg.spotifyClientId().isEmpty() && !cfg.spotifyClientSecret().isEmpty())
           || !cfg.spotifyAccessToken().isEmpty();
}

void SpotifyProvider::ensureToken(TokenCallback callback)
{
    const ConfigManager& cfg = ConfigManager::instance();
    const QString userToken = cfg.spotifyAccessToken();
    if (!userToken.isEmpty() && !m_userTokenRejected) {
        QTimer::singleShot(0, this, [callback, userToken]() { callback(userToken, QString()); });
        return;
    }
    if (cfg.spotifyClientId().isEmpty() || cfg.spotifyClientSecret().isEmpty()) {
        const QString message = m_userTokenRejected
            ? QStringLiteral("Spotify rejected the access token and no client ID and secret are set. Update them in Settings.")
            : QStringLiteral("Spotify is not configured. Add a client ID and secret in Settings.");
        QTimer::singleShot(0, this, [callback, message]() { callback(QString(), message); });
        return;
    }
    if (!m_clientToken.isEmpty() && QDateTime::currentSecsSinceEpoch() < m_clientTokenExpiry) {
        const QString token = m_clientToken;
        QTimer::singleShot(0, this, [callback, token]() { callback(token, QString()); });
        return;
    }
    m_tokenWaiters.append(std::move(callback));
    if (!m_tokenRequestInFlight) {
        requestClientToken();
    }
}

void SpotifyProvider::requestClientToken()
{
    const ConfigManager& cfg = ConfigManager::instance();
    m_tokenRequestInFlight = true;

    QNetworkRequest request(QUrl(QStringLiteral("https://accounts.spotify.com/api/token")));
    request.setHeader(QNetworkRequest::ContentTypeHeader, QStringLiteral("application/x-www-form-urlencoded"));
    const QByteArray credentials =
        (cfg.spotifyClientId() + QLatin1Char(':') + cfg.spotifyClientSecret()).toUtf8().toBase64();
    request.setRawHeader(QByteArrayLiteral("Authorization"), QByteArrayLiteral("Basic ") + credentials);

    QNetworkReply* reply = m_nam->post(request, QByteArrayLiteral("grant_type=client_credentials"));
    QTimer::singleShot(20000, reply, [reply]() {
        if (reply->isRunning()) {
            reply->abort();
        }
    });

    connect(reply, &QNetworkReply::finished, this, [this, reply]() {
        reply->deleteLater();
        m_tokenRequestInFlight = false;

        const int status = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
        const QJsonObject body = QJsonDocument::fromJson(reply->readAll()).object();
        QString token = jstr(body, "access_token");
        QString error;
        if (status != 200 || token.isEmpty()) {
            error = describeError(status, body, reply->errorString());
            token.clear();
        } else {
            m_clientToken = token;
            m_clientTokenExpiry = QDateTime::currentSecsSinceEpoch()
                                  + std::max(60, body.value(QLatin1String("expires_in")).toInt(3600)) - 30;
        }

        const QList<TokenCallback> waiters = m_tokenWaiters;
        m_tokenWaiters.clear();
        for (const TokenCallback& waiter : waiters) {
            waiter(token, error);
        }
    });
}

quint64 SpotifyProvider::search(const QString& query, int limit, SearchCallback callback)
{
    const quint64 id = m_nextRequestId++;
    const auto cancelled = std::make_shared<bool>(false);
    m_searches.insert(id, cancelled);
    runSearch(query, std::clamp(limit, 1, kMaxSpotifyLimit), id, cancelled, callback, false);
    return id;
}

void SpotifyProvider::runSearch(const QString& query, int limit, quint64 id,
                                const std::shared_ptr<bool>& cancelled, const SearchCallback& callback,
                                bool retried)
{
    ensureToken([this, query, limit, id, cancelled, callback, retried](const QString& token, const QString& error) {
        if (*cancelled) {
            return;
        }
        if (!error.isEmpty()) {
            m_searches.remove(id);
            callback(QList<Track>(), error);
            return;
        }

        QUrl url(QStringLiteral("https://api.spotify.com/v1/search"));
        QUrlQuery params;
        params.addQueryItem(QStringLiteral("q"), query);
        params.addQueryItem(QStringLiteral("type"), QStringLiteral("track"));
        params.addQueryItem(QStringLiteral("limit"), QString::number(limit));
        url.setQuery(params);

        QNetworkRequest request(url);
        request.setRawHeader(QByteArrayLiteral("Authorization"), QByteArrayLiteral("Bearer ") + token.toUtf8());
        QNetworkReply* reply = m_nam->get(request);
        QTimer::singleShot(20000, reply, [reply]() {
            if (reply->isRunning()) {
                reply->abort();
            }
        });

        connect(reply, &QNetworkReply::finished, this,
                [this, reply, query, limit, id, cancelled, callback, retried, token]() {
            reply->deleteLater();
            if (*cancelled) {
                return;
            }
            const int status = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
            const QJsonObject body = QJsonDocument::fromJson(reply->readAll()).object();

            if (status == 401 && !retried) {
                if (token == ConfigManager::instance().spotifyAccessToken()) {
                    m_userTokenRejected = true;
                } else {
                    m_clientToken.clear();
                    m_clientTokenExpiry = 0;
                }
                runSearch(query, limit, id, cancelled, callback, true);
                return;
            }

            m_searches.remove(id);
            if (status != 200) {
                callback(QList<Track>(), describeError(status, body, reply->errorString()));
                return;
            }
            callback(parseTracks(body), QString());
        });
    });
}

void SpotifyProvider::getJson(const QString& path, JsonCallback callback, bool retried)
{
    ensureToken([this, path, callback, retried](const QString& token, const QString& error) {
        if (!error.isEmpty()) {
            callback(0, QJsonObject(), error);
            return;
        }
        QNetworkRequest request(QUrl(QStringLiteral("https://api.spotify.com/v1/") + path));
        request.setRawHeader(QByteArrayLiteral("Authorization"), QByteArrayLiteral("Bearer ") + token.toUtf8());
        QNetworkReply* reply = m_nam->get(request);
        QTimer::singleShot(20000, reply, [reply]() {
            if (reply->isRunning()) {
                reply->abort();
            }
        });
        connect(reply, &QNetworkReply::finished, this, [this, reply, path, callback, retried, token]() {
            reply->deleteLater();
            const int status = reply->attribute(QNetworkRequest::HttpStatusCodeAttribute).toInt();
            const QJsonObject body = QJsonDocument::fromJson(reply->readAll()).object();
            if (status == 401 && !retried) {
                if (token == ConfigManager::instance().spotifyAccessToken()) {
                    m_userTokenRejected = true;
                } else {
                    m_clientToken.clear();
                    m_clientTokenExpiry = 0;
                }
                getJson(path, callback, true);
                return;
            }
            callback(status, body, status == 200 ? QString() : describeError(status, body, reply->errorString()));
        });
    });
}

void SpotifyProvider::lookupTrack(const QString& id, TrackLookupCallback callback)
{
    getJson(QStringLiteral("tracks/") + id,
        [callback](int, const QJsonObject& body, const QString& error) {
            if (!error.isEmpty()) {
                callback(Track(), error);
                return;
            }
            QJsonArray items;
            items.append(body);
            QJsonObject tracks;
            tracks.insert(QStringLiteral("items"), items);
            QJsonObject wrapper;
            wrapper.insert(QStringLiteral("tracks"), tracks);
            const QList<Track> parsed = parseTracks(wrapper);
            callback(parsed.isEmpty() ? Track() : parsed.first(),
                     parsed.isEmpty() ? QStringLiteral("Spotify returned no track.") : QString());
        });
}

void SpotifyProvider::lookupPlaylist(const QString& id, PlaylistLookupCallback callback)
{
    getJson(QStringLiteral("playlists/") + id,
        [callback](int, const QJsonObject& body, const QString& error) {
            if (!error.isEmpty()) {
                callback(QString(), QList<Track>(), error);
                return;
            }
            QJsonArray items;
            const QJsonArray entries = jarr(jobj(body, "tracks"), "items");
            for (const QJsonValue& entry : entries) {
                items.append(entry.toObject().value(QLatin1String("track")));
            }
            QJsonObject tracks;
            tracks.insert(QStringLiteral("items"), items);
            QJsonObject wrapper;
            wrapper.insert(QStringLiteral("tracks"), tracks);
            callback(jstr(body, "name"), parseTracks(wrapper), QString());
        });
}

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

    if (!track.isrc.isEmpty()) {
        job->steps.append(std::pair<Source, QString>(Source::YouTube, track.isrc));
    }
    const QString text = matcher::searchQuery(track);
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
    const bool isIsrcStep = !job->track.isrc.isEmpty() && step.second == job->track.isrc;

    job->activeRequest = m_engine->search(step.first, step.second, 6,
        [this, job, isIsrcStep](const QList<Track>& found, const QString& error) {
            Q_UNUSED(error)
            job->activeRequest = 0;
            if (job->cancelled) {
                return;
            }
            for (const Track& candidate : found) {
                double s = matcher::score(job->track, candidate);
                if (isIsrcStep && candidate.durationMs > 0 && job->track.durationMs > 0
                    && qAbs(candidate.durationMs - job->track.durationMs) <= 3000) {
                    s = std::min(1.0, s + 0.10);   // an ISRC query that lands on the right length
                }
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

    // The matched YouTube/SoundCloud track may already have a cached stream.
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
    const std::shared_ptr<bool> searchFlag = m_searches.take(requestId);
    if (searchFlag) {
        *searchFlag = true;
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
