#pragma once

#include <QHash>
#include <QJsonObject>
#include <QList>
#include <QPointer>
#include <QString>

#include <functional>
#include <memory>

#include "providers/IProvider.hpp"

class QNetworkAccessManager;

namespace audcalc {

// Spotify metadata through the Web API (client credentials or a user token).
// Playback never uses Spotify itself: each track is bridged to a YouTube or
// SoundCloud match (ISRC first, then "artist - title" scored by duration and
// title similarity), so Spotify Premium is not required.
class SpotifyProvider : public IProvider {
    Q_OBJECT

public:
    explicit SpotifyProvider(YtDlpEngine* engine, QObject* parent = nullptr);
    ~SpotifyProvider() override;

    Source source() const override { return Source::Spotify; }
    bool isAvailable() const override;
    quint64 search(const QString& query, int limit, SearchCallback callback) override;
    quint64 resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback) override;
    void cancel(quint64 requestId) override;

    // Single-link lookups (pasted open.spotify.com links).
    using TrackLookupCallback = std::function<void(const Track& track, const QString& error)>;
    using PlaylistLookupCallback = std::function<void(const QString& title, const QList<Track>& tracks,
                                                      const QString& error)>;
    void lookupTrack(const QString& id, TrackLookupCallback callback);
    void lookupPlaylist(const QString& id, PlaylistLookupCallback callback);

private:
    using JsonCallback = std::function<void(int status, const QJsonObject& body, const QString& error)>;
    void getJson(const QString& path, JsonCallback callback, bool retried = false);
    struct BridgeJob;
    using TokenCallback = std::function<void(const QString& token, const QString& error)>;

    void ensureToken(TokenCallback callback);
    void requestClientToken();
    void onSettingsChanged();
    void runSearch(const QString& query, int limit, quint64 id, const std::shared_ptr<bool>& cancelled,
                   const SearchCallback& callback, bool retried);
    void runBridgeStep(const std::shared_ptr<BridgeJob>& job);
    void finishBridge(const std::shared_ptr<BridgeJob>& job);

    QPointer<YtDlpEngine>   m_engine;
    QNetworkAccessManager*  m_nam = nullptr;

    QString m_clientToken;
    qint64  m_clientTokenExpiry = 0;
    bool    m_tokenRequestInFlight = false;
    bool    m_userTokenRejected = false;
    QString m_credentialSnapshot;
    QList<TokenCallback> m_tokenWaiters;

    quint64 m_nextRequestId = 1;
    QHash<quint64, std::shared_ptr<bool>>      m_searches;
    QHash<quint64, std::shared_ptr<BridgeJob>> m_bridges;
};

} // namespace audcalc
