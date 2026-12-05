#pragma once

#include <QObject>
#include <QSet>
#include <QString>

#include "core/QueueManager.hpp"
#include "core/StreamInfo.hpp"
#include "core/Track.hpp"
#include "engine/MpvEngine.hpp"
#include "providers/SearchAggregator.hpp"

namespace audcalc {

// Connects the queue, the providers and libmpv: resolves a stream for the
// current queue entry, starts playback, advances at the end of a track, falls
// back to another source on errors and switches between Audio and Video mode.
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
    bool videoAvailable() const { return m_videoAvailable; }
    qint64 positionMs() const;
    qint64 durationMs() const;
    int volume() const;

public slots:
    void playIndex(int index);
    void playTrackNow(const audcalc::Track& track);
    void playTracksNow(const QList<audcalc::Track>& tracks);
    void togglePlayPause();
    void next();
    void previous();
    void stop();
    void seekTo(qint64 ms);
    void setVolume(int percent);
    void setVideoMode(bool video);

signals:
    void trackStarted(const audcalc::Track& track);
    void loadingChanged(bool loading);
    void pausedChanged(bool paused);
    void positionChanged(qint64 ms);
    void durationChanged(qint64 ms);
    void videoModeChanged(bool video);
    void videoAvailabilityChanged(bool available);
    void sourceInfoChanged(const QString& info);
    void volumeChanged(int percent);
    void errorMessage(const QString& message);
    void stopped();

private:
    void playIndexInternal(int index, bool recordHistory);
    void startCurrent(qint64 startMs);
    void onResolved(quint64 generation, bool wantVideo, qint64 startMs, const StreamInfo& info,
                    const Track& via, const QString& error);
    void handleFailure(const QString& reason, qint64 startMs);
    void onEngineFileLoaded();
    void onEngineFinished();
    void onEngineError(const QString& message);
    void setLoading(bool loading);
    bool wantsVideo() const;
    QString describeSource(const Track& via) const;

    QueueManager*     m_queue = nullptr;
    SearchAggregator* m_aggregator = nullptr;
    MpvEngine*        m_engine = nullptr;

    Track   m_current;
    Track   m_resolvedVia;
    bool    m_hasCurrent = false;
    bool    m_videoMode = false;
    bool    m_videoAvailable = true;
    bool    m_loading = false;
    bool    m_historyLogged = false;
    bool    m_usingHook = false;   // current file was started through mpv's ytdl_hook
    bool    m_hookFailed = false;  // the hook failed for this track: use direct yt-dlp streams

    quint64 m_generation = 0;
    int     m_fallbackDepth = 0;
    int     m_consecutiveFailures = 0;
    QSet<QString> m_failedUids;
};

} // namespace audcalc
