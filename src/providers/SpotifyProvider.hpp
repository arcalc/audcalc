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

// Zero-key Spotify support. Public track, album and playlist links are read from
// Spotify's public embed pages (no developer account, client ID or token), and each
// track is then matched to a playable YouTube Music, YouTube or SoundCloud result
// (artist - title scored by duration and title similarity), so Spotify Premium is
// not needed either. Spotify has no keyless search: paste a link instead.
class SpotifyProvider : public IProvider {
    Q_OBJECT

public:
    explicit SpotifyProvider(YtDlpEngine* engine, QObject* parent = nullptr);
    ~SpotifyProvider() override;

    Source source() const override { return Source::Spotify; }
    bool isAvailable() const override { return true; }
    quint64 search(const QString& query, int limit, SearchCallback callback) override;
    quint64 resolvePlayable(const Track& track, bool wantVideo, ResolveCallback callback) override;
    void cancel(quint64 requestId) override;

    using TrackLookupCallback = std::function<void(const Track& track, const QString& error)>;
    using ListLookupCallback = std::function<void(const QString& title, const QList<Track>& tracks,
                                                  const QString& error)>;
    void lookupTrack(const QString& id, TrackLookupCallback callback);
    void lookupPlaylist(const QString& id, ListLookupCallback callback);
    void lookupAlbum(const QString& id, ListLookupCallback callback);

private:
    struct BridgeJob;
    using EntityCallback = std::function<void(const QJsonObject& entity, const QString& error)>;

    void fetchEntity(const QString& type, const QString& id, EntityCallback callback);
    void lookupList(const QString& type, const QString& id, ListLookupCallback callback);
    void runBridgeStep(const std::shared_ptr<BridgeJob>& job);
    void finishBridge(const std::shared_ptr<BridgeJob>& job);
    void searchWithToken(const QString& token, const QString& query, int limit, SearchCallback callback);
    void searchPublicFallback(const QString& query, int limit, SearchCallback callback);

    QString m_oauthToken;
    qint64  m_oauthExpiresAt = 0;

    QPointer<YtDlpEngine>  m_engine;
    QNetworkAccessManager* m_nam = nullptr;
    quint64 m_nextRequestId = 1;
    QHash<quint64, std::shared_ptr<BridgeJob>> m_bridges;
};

} // namespace audcalc
