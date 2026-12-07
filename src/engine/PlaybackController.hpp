#pragma once

#include <QList>
#include <QObject>
#include <QSet>
#include <QString>

#include "core/QueueManager.hpp"
#include "core/StreamInfo.hpp"
#include "core/Track.hpp"
#include "engine/MpvEngine.hpp"
#include "providers/SearchAggregator.hpp"

namespace audcalc {

// Connects the queue, context lists, providers and libmpv: resolves streams,
// supports direct context-list auto-play without polluting QueuePanel,
// explicit queue priority, background pre-buffering, and local offline fallback.
class PlaybackController : public QObject {
    Q_OBJECT

public:
    PlaybackController(QueueManager* queue, SearchAggregator* aggregator, QObject* parent = nullptr);

    MpvEngine* engine() const { return m_engine; }
    bool videoMode() const { return m_videoMode; }
    bool hasCurrent() const { return m_hasCurrent; }
    const Track& currentTrack() const { return m_current; }
    bool isPaused() const;
    bool isLoading() const { return m_loading; }
    bool isMuted() const;
    bool isLocalOffline() const { return m_localOffline; }
    bool videoAvailable() const { return m_videoAvailable; }
    qint64 positionMs() const;
    qint64 durationMs() const;
    int volume() const;
    double speed() const;

public slots:
    void playIndex(int index);
    void playFromContext(const audcalc::Track& track, const QList<audcalc::Track>& contextList, int contextIndex);
    void playTrackNow(const audcalc::Track& track);
    void playTracksNow(const QList<audcalc::Track>& tracks);
    void playNextInQueue(const audcalc::Track& track);
    void togglePlayPause();
    void next();
    void previous();
    void stop();
    void seekTo(qint64 ms);
    void seekRelative(qint64 ms);
    void setVolume(int percent);
    void setMuted(bool muted);
    void toggleMute();
    void setSpeed(double speed);
    void setVideoMode(bool video);

signals:
    void trackStarted(const audcalc::Track& track);
    void contextTrackChanged(const audcalc::Track& track, int contextIndex);
    void loadingChanged(bool loading);
    void pausedChanged(bool paused);
    void positionChanged(qint64 ms);
    void durationChanged(qint64 ms);
    void videoModeChanged(bool video);
    void videoAvailabilityChanged(bool available);
    void sourceInfoChanged(const QString& info);
    void localOfflineChanged(bool offline);
    void liveChanged(bool live);
    void volumeChanged(int percent);
    void mutedChanged(bool muted);
    void speedChanged(double speed);
    void errorMessage(const QString& message);
    void stopped();

private:
    void playIndexInternal(int index, bool recordHistory);
    void playContextIndexInternal(int index, bool recordBack);
    void startCurrent(qint64 startMs);
    void onResolved(quint64 generation, bool wantVideo, qint64 startMs, const StreamInfo& info,
                    const Track& via, const QString& error);
    void handleFailure(const QString& reason, qint64 startMs);
    void onEngineFileLoaded();
    void onEngineFinished();
    void onEngineError(const QString& message);
    void maybePrebufferNext(qint64 posMs);
    Track peekNextTrack() const;
    int nextContextIndex(bool userInitiated) const;
    void recordCurrentStats();
    void setLoading(bool loading);
    bool wantsVideo() const;
    QString describeSource(const Track& via) const;

    QueueManager*     m_queue = nullptr;
    SearchAggregator* m_aggregator = nullptr;
    MpvEngine*        m_engine = nullptr;

    Track        m_current;
    Track        m_resolvedVia;
    QList<Track> m_contextList;
    QList<int>   m_contextBack;
    int          m_contextIndex = -1;
    bool         m_playingFromQueue = false;

    bool    m_hasCurrent = false;
    bool    m_videoMode = false;
    bool    m_videoAvailable = true;
    bool    m_loading = false;
    bool    m_localOffline = false;
    bool    m_historyLogged = false;
    bool    m_statsLogged = false;

    // Background pre-buffering cache
    QString    m_prebufferedUid;
    bool       m_prebufferedWantVideo = false;
    bool       m_prebufferedReady = false;
    StreamInfo m_prebufferedStream;
    Track      m_prebufferedVia;

    quint64 m_generation = 0;
    int     m_fallbackDepth = 0;
    int     m_consecutiveFailures = 0;
    int     m_reconnectAttempts = 0;
    qint64  m_lastKnownPosMs = 0;
    bool    m_currentIsLive = false;
    QSet<QString> m_failedUids;
};

} // namespace audcalc
