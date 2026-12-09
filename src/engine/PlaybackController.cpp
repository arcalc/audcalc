#include "engine/PlaybackController.hpp"

#include <QFileInfo>
#include <QRandomGenerator>
#include <QTimer>

#include <algorithm>

#include "core/ConfigManager.hpp"
#include "core/DatabaseManager.hpp"
#include "core/Translator.hpp"
#include "providers/ContentFilter.hpp"

namespace audcalc {

namespace {
constexpr int kMaxFallbacks = 2;
constexpr int kMaxConsecutiveFailures = 3;
constexpr qint64 kPrebufferLeadMs = 18000;
}

PlaybackController::PlaybackController(QueueManager* queue, SearchAggregator* aggregator, QObject* parent)
    : QObject(parent)
    , m_queue(queue)
    , m_aggregator(aggregator)
    , m_engine(new MpvEngine(this))
{
    connect(m_engine, &MpvEngine::positionChanged, this, [this](qint64 ms) {
        m_lastKnownPosMs = ms;
        emit positionChanged(ms);
        maybePrebufferNext(ms);
    });
    connect(m_engine, &MpvEngine::pausedChanged, this, &PlaybackController::pausedChanged);
    connect(m_engine, &MpvEngine::mutedChanged, this, &PlaybackController::mutedChanged);
    connect(m_engine, &MpvEngine::speedChanged, this, &PlaybackController::speedChanged);
    connect(m_engine, &MpvEngine::durationChanged, this, [this](qint64 ms) {
        emit durationChanged(ms > 0 ? ms : m_current.durationMs);
    });
    connect(m_engine, &MpvEngine::fileLoaded, this, [this]() { onEngineFileLoaded(); });
    connect(m_engine, &MpvEngine::finished, this, [this]() { onEngineFinished(); });
    connect(m_engine, &MpvEngine::logMessage, this, [this](const QString& level, const QString& text) {
        if (level == QLatin1String("error") || level == QLatin1String("fatal")) {
            emit errorMessage(text);
        }
    });
    connect(m_engine, &MpvEngine::errorOccurred, this, [this](const QString& message) { onEngineError(message); });

    const ConfigManager& cfg = ConfigManager::instance();
    m_engine->setVolume(cfg.volume());
    m_engine->setMuted(false);
    m_videoMode = cfg.defaultMode() == QLatin1String("video");
    m_engine->setVideoEnabled(m_videoMode);

    connect(&ConfigManager::instance(), &ConfigManager::settingsChanged, this, [this]() {
        const ConfigManager& c = ConfigManager::instance();
        const bool video = c.defaultMode() == QLatin1String("video");
        if (video != m_videoMode) {
            setVideoMode(video);
        }
        m_engine->setLoudnessNormalization(c.normalizeAudio());
        m_engine->setSpatialMode(c.spatialMode());
        m_engine->setEqualizer(c.eqGains());
    });
}

bool PlaybackController::isPaused() const { return m_engine->isPaused(); }
bool PlaybackController::isMuted() const { return m_engine->isMuted(); }
qint64 PlaybackController::positionMs() const { return m_engine->positionMs(); }
int PlaybackController::volume() const { return m_engine->volume(); }
double PlaybackController::speed() const { return m_engine->speed(); }

qint64 PlaybackController::durationMs() const
{
    return m_engine->durationMs() > 0 ? m_engine->durationMs() : m_current.durationMs;
}

bool PlaybackController::wantsVideo() const
{
    return m_videoMode && m_videoAvailable;
}

void PlaybackController::setLoading(bool loading)
{
    if (m_loading == loading) {
        return;
    }
    m_loading = loading;
    emit loadingChanged(loading);
}

QString PlaybackController::describeSource(const Track& via) const
{
    if (via.source == m_current.source) {
        return i18n("Playing from %1").arg(sourceDisplayName(via.source));
    }
    return i18n("Playing from %1 (matched to the %2 track)")
        .arg(sourceDisplayName(via.source), sourceDisplayName(m_current.source));
}

void PlaybackController::recordCurrentStats()
{
    if (!m_hasCurrent || m_statsLogged) {
        return;
    }
    const qint64 pos = m_engine->positionMs();
    if (pos >= 3000 || m_current.durationMs > 0) {
        m_statsLogged = true;
        DatabaseManager::instance().recordPlayStats(m_current, pos > 0 ? pos : m_current.durationMs);
    }
}

// ---- starting playback ----------------------------------------------------

void PlaybackController::playIndex(int index)
{
    recordCurrentStats();
    m_playingFromQueue = true;
    playIndexInternal(index, true);
}

void PlaybackController::playIndexInternal(int index, bool recordHistory)
{
    if (index < 0 || index >= m_queue->count()) {
        return;
    }
    ++m_generation;
    m_engine->stop();
    m_queue->setCurrentIndex(index, recordHistory);
    m_current = m_queue->currentTrack();
    m_resolvedVia = Track();
    m_hasCurrent = true;
    m_failedUids.clear();
    m_fallbackDepth = 0;
    m_reconnectAttempts = 0;
    m_lastKnownPosMs = 0;
    m_currentIsLive = false;
    emit liveChanged(false);
    m_historyLogged = false;
    m_statsLogged = false;

    if (m_videoAvailable != m_current.hasVideo) {
        m_videoAvailable = m_current.hasVideo;
        emit videoAvailabilityChanged(m_videoAvailable);
    }
    emit trackStarted(m_current);
    emit contextTrackChanged(m_current, -1);
    startCurrent(0);
}

void PlaybackController::playFromContext(const Track& track, const QList<Track>& contextList, int contextIndex)
{
    if (!track.isValid()) {
        return;
    }
    recordCurrentStats();
    m_contextList = contextList.isEmpty() ? QList<Track>{track} : contextList;
    m_contextBack.clear();
    if (contextIndex >= 0 && contextIndex < m_contextList.size()) {
        m_contextIndex = contextIndex;
    } else {
        m_contextIndex = m_contextList.indexOf(track);
        if (m_contextIndex < 0) {
            m_contextList.prepend(track);
            m_contextIndex = 0;
        }
    }
    m_playingFromQueue = false;
    playContextIndexInternal(m_contextIndex, false);
}

void PlaybackController::playContextIndexInternal(int index, bool recordBack)
{
    if (index < 0 || index >= m_contextList.size()) {
        return;
    }
    ++m_generation;
    m_engine->stop();
    if (recordBack && m_contextIndex >= 0 && m_contextIndex != index) {
        m_contextBack.append(m_contextIndex);
        if (m_contextBack.size() > 200) {
            m_contextBack.removeFirst();
        }
    }
    m_contextIndex = index;
    m_current = m_contextList.at(index);
    m_resolvedVia = Track();
    m_hasCurrent = true;
    m_failedUids.clear();
    m_fallbackDepth = 0;
    m_reconnectAttempts = 0;
    m_lastKnownPosMs = 0;
    m_currentIsLive = false;
    emit liveChanged(false);
    m_historyLogged = false;
    m_statsLogged = false;

    if (m_videoAvailable != m_current.hasVideo) {
        m_videoAvailable = m_current.hasVideo;
        emit videoAvailabilityChanged(m_videoAvailable);
    }
    emit trackStarted(m_current);
    emit contextTrackChanged(m_current, m_contextIndex);
    startCurrent(0);
}

void PlaybackController::playTrackNow(const Track& track)
{
    if (!track.isValid()) {
        return;
    }
    playFromContext(track, QList<Track>{track}, 0);
}

void PlaybackController::playTracksNow(const QList<Track>& tracks)
{
    QList<Track> valid;
    for (const Track& t : tracks) {
        if (t.isValid()) {
            valid.append(t);
        }
    }
    if (valid.isEmpty()) {
        return;
    }
    playFromContext(valid.first(), valid, 0);
}

void PlaybackController::playNextInQueue(const Track& track)
{
    m_queue->playNext(track);
}

void PlaybackController::startCurrent(qint64 startMs)
{
    if (filter::isMusicTrack(m_current)) {
        setLoading(false);
        emit errorMessage(filter::blockedMessage());
        emit sourceInfoChanged(filter::blockedMessage());
        ++m_consecutiveFailures;
        if (m_consecutiveFailures < kMaxConsecutiveFailures) {
            if (m_playingFromQueue) {
                const int n = m_queue->nextIndex(false);
                if (n >= 0 && n != m_queue->currentIndex()) {
                    playIndexInternal(n, true);
                    return;
                }
            } else {
                const int n = nextContextIndex(false);
                if (n >= 0 && n != m_contextIndex) {
                    playContextIndexInternal(n, true);
                    return;
                }
            }
        }
        m_consecutiveFailures = 0;
        m_engine->stop();
        emit stopped();
        return;
    }
    if (!m_engine->isValid()) {
        setLoading(false);
        emit errorMessage(m_engine->lastError());
        return;
    }

    // 1. Smart Local Offline Playback Fallback
    if (m_current.source != Source::Local) {
        const QString localFile = DatabaseManager::instance().downloadedFileFor(m_current.uid());
        if (!localFile.isEmpty() && QFileInfo::exists(localFile)) {
            const QString ext = QFileInfo(localFile).suffix().toLower();
            static const QStringList kVideoExts = {
                QStringLiteral("mp4"), QStringLiteral("mkv"), QStringLiteral("webm"),
                QStringLiteral("avi"), QStringLiteral("mov"), QStringLiteral("m4v")
            };
            const bool hasVid = kVideoExts.contains(ext);
            StreamInfo localInfo;
            localInfo.audioUrl = localFile;
            if (hasVid) {
                localInfo.videoUrl = localFile;
            }
            localInfo.durationMs = m_current.durationMs;
            if (m_localOffline != true) {
                m_localOffline = true;
                emit localOfflineChanged(true);
            }
            if (m_videoAvailable != hasVid) {
                m_videoAvailable = hasVid;
                emit videoAvailabilityChanged(hasVid);
            }
            if (m_engine->load(localInfo, wantsVideo() && hasVid, startMs)) {
                m_resolvedVia = m_current;
                emit sourceInfoChanged(i18n("Playing local offline file"));
                return;
            }
        }
    }
    if (m_localOffline) {
        m_localOffline = false;
        emit localOfflineChanged(false);
    }

    const bool wantVideo = wantsVideo();

    // 2. Use pre-buffered stream if ready for this track!
    if (m_prebufferedReady && m_prebufferedUid == m_current.uid()
        && m_prebufferedWantVideo == wantVideo && m_prebufferedStream.isValid()) {
        const StreamInfo cached = m_prebufferedStream;
        const Track via = m_prebufferedVia;
        m_prebufferedUid.clear();
        m_prebufferedReady = false;
        const quint64 gen = ++m_generation;
        onResolved(gen, wantVideo, startMs, cached, via, QString());
        return;
    }

    // 3. Resolve through SearchAggregator / YtDlpEngine
    const quint64 generation = ++m_generation;
    setLoading(true);
    emit sourceInfoChanged(i18n("Finding a stream..."));

    m_aggregator->resolve(m_current, wantVideo,
        [this, generation, wantVideo, startMs](const StreamInfo& info, const Track& via, const QString& error) {
            onResolved(generation, wantVideo, startMs, info, via, error);
        });
}

void PlaybackController::onResolved(quint64 generation, bool wantVideo, qint64 startMs, const StreamInfo& info,
                                    const Track& via, const QString& error)
{
    if (generation != m_generation) {
        return;
    }
    if (!error.isEmpty() || !info.isValid()) {
        if (via.isValid()) {
            m_failedUids.insert(via.uid());
        }
        handleFailure(error.isEmpty() ? i18n("No playable stream was returned.") : error, startMs);
        return;
    }

    m_resolvedVia = via;
    m_currentIsLive = info.isLive;
    emit liveChanged(m_currentIsLive);
    const bool hasVideo = via.hasVideo && info.hasVideo();
    if (m_videoAvailable != hasVideo) {
        m_videoAvailable = hasVideo;
        emit videoAvailabilityChanged(m_videoAvailable);
    }
    if (!m_engine->load(info, wantVideo && hasVideo, startMs)) {
        handleFailure(m_engine->lastError(), startMs);
        return;
    }
    emit sourceInfoChanged(describeSource(via));
}

// ---- pre-buffering --------------------------------------------------------

Track PlaybackController::peekNextTrack() const
{
    if (m_playingFromQueue) {
        const int n = m_queue->nextIndex(false);
        return (n >= 0 && n < m_queue->count()) ? m_queue->tracks().at(n) : Track();
    }
    if (!m_queue->isEmpty() && m_queue->currentIndex() < 0) {
        return m_queue->tracks().first();
    }
    const int n = nextContextIndex(false);
    return (n >= 0 && n < m_contextList.size()) ? m_contextList.at(n) : Track();
}

void PlaybackController::maybePrebufferNext(qint64 posMs)
{
    const qint64 dur = durationMs();
    if (dur <= 0 || (dur - posMs) > kPrebufferLeadMs) {
        return;
    }
    const Track nextT = peekNextTrack();
    if (!nextT.isValid() || nextT.uid() == m_current.uid() || nextT.uid() == m_prebufferedUid
        || nextT.source == Source::Local) {
        return;
    }
    if (!DatabaseManager::instance().downloadedFileFor(nextT.uid()).isEmpty()) {
        return;
    }

    const QString uid = nextT.uid();
    const bool wantVid = m_videoMode && nextT.hasVideo;
    m_prebufferedUid = uid;
    m_prebufferedWantVideo = wantVid;
    m_prebufferedReady = false;

    m_aggregator->resolve(nextT, wantVid,
        [this, uid, wantVid](const StreamInfo& info, const Track& via, const QString& error) {
            if (m_prebufferedUid != uid) {
                return;
            }
            if (error.isEmpty() && info.isValid()) {
                m_prebufferedStream = info;
                m_prebufferedVia = via;
                m_prebufferedWantVideo = wantVid;
                m_prebufferedReady = true;
            }
        });
}

// ---- failures and fallback ------------------------------------------------

void PlaybackController::handleFailure(const QString& reason, qint64 startMs)
{
    m_failedUids.insert(m_current.uid());
    if (m_resolvedVia.isValid()) {
        m_failedUids.insert(m_resolvedVia.uid());
    }

    if (m_fallbackDepth < kMaxFallbacks && m_current.source != Source::Local) {
        ++m_fallbackDepth;
        const quint64 generation = ++m_generation;
        const bool wantVideo = wantsVideo();
        setLoading(true);
        emit sourceInfoChanged(i18n("That stream failed, trying another source..."));
        m_aggregator->resolveFallback(m_current, wantVideo, m_failedUids,
            [this, generation, wantVideo, startMs](const StreamInfo& info, const Track& via, const QString& error) {
                onResolved(generation, wantVideo, startMs, info, via, error);
            });
        return;
    }

    ++m_generation;
    setLoading(false);
    emit errorMessage(i18n("Could not play \"%1\": %2").arg(m_current.title, reason));
    emit sourceInfoChanged(QString());

    ++m_consecutiveFailures;
    if (m_consecutiveFailures < kMaxConsecutiveFailures) {
        if (m_playingFromQueue) {
            const int n = m_queue->nextIndex(true);
            if (n >= 0 && n != m_queue->currentIndex()) {
                playIndexInternal(n, true);
                return;
            }
        } else {
            const int n = nextContextIndex(true);
            if (n >= 0 && n != m_contextIndex) {
                playContextIndexInternal(n, true);
                return;
            }
        }
    }
    m_consecutiveFailures = 0;
    m_engine->stop();
    emit stopped();
}

void PlaybackController::onEngineFileLoaded()
{
    setLoading(false);
    m_consecutiveFailures = 0;
    m_reconnectAttempts = 0;
    if (m_hasCurrent && !m_historyLogged) {
        m_historyLogged = true;
        DatabaseManager::instance().addHistory(m_current);
    }
    emit durationChanged(durationMs());
}

int PlaybackController::nextContextIndex(bool userInitiated) const
{
    const int count = static_cast<int>(m_contextList.size());
    if (count == 0) {
        return -1;
    }
    if (!userInitiated && m_queue->repeatMode() == RepeatMode::One && m_contextIndex >= 0) {
        return m_contextIndex;
    }
    if (m_queue->shuffleEnabled()) {
        if (count == 1) {
            return m_queue->repeatMode() == RepeatMode::All || userInitiated ? 0 : -1;
        }
        int candidate = QRandomGenerator::global()->bounded(count);
        if (candidate == m_contextIndex) {
            candidate = (candidate + 1) % count;
        }
        return candidate;
    }
    if (m_contextIndex + 1 < count) {
        return m_contextIndex + 1;
    }
    if (m_queue->repeatMode() == RepeatMode::All) {
        return 0;
    }
    return -1;
}

void PlaybackController::onEngineFinished()
{
    if (!m_hasCurrent) {
        return;
    }
    recordCurrentStats();

    // Explicit Queue Priority: if playing from QueuePanel or if QueuePanel has waiting tracks
    if (m_playingFromQueue) {
        const int n = m_queue->nextIndex(false);
        if (n >= 0) {
            playIndexInternal(n, true);
            return;
        }
        emit stopped();
        return;
    }

    // If user explicitly queued tracks while listening to a context list, play from queue first.
    if (!m_queue->isEmpty()) {
        const int nextQ = m_queue->currentIndex() < 0 ? 0 : m_queue->nextIndex(false);
        if (nextQ >= 0 && nextQ < m_queue->count()) {
            m_playingFromQueue = true;
            playIndexInternal(nextQ, true);
            return;
        }
    }

    // Otherwise auto-advance through the active context list without touching QueuePanel.
    const int nextCtx = nextContextIndex(false);
    if (nextCtx >= 0) {
        playContextIndexInternal(nextCtx, true);
        return;
    }
    emit stopped();
}

void PlaybackController::onEngineError(const QString& message)
{
    if (!m_hasCurrent) {
        return;
    }
    const QString low = message.toLower();
    const bool permanent = low.contains(QLatin1String("private"))
        || low.contains(QLatin1String("unavailable"))
        || low.contains(QLatin1String("geo"))
        || low.contains(QLatin1String("age"))
        || low.contains(QLatin1String("copyright"))
        || low.contains(QLatin1String("removed"))
        || low.contains(QLatin1String("drm"));

    if (permanent) {
        handleFailure(i18n("Media is unavailable, private, or geo-blocked."), 0);
        return;
    }

    if (!m_currentIsLive && m_current.source != Source::Local && m_reconnectAttempts < 3) {
        ++m_reconnectAttempts;
        const int delayMs = 1000 << (m_reconnectAttempts - 1);   // 1s, 2s, 4s exponential backoff
        const qint64 resumePos = m_lastKnownPosMs;
        const quint64 gen = ++m_generation;
        setLoading(true);
        emit sourceInfoChanged(i18n("Reconnecting..."));
        QTimer::singleShot(delayMs, this, [this, gen, resumePos]() {
            if (gen != m_generation || !m_hasCurrent) {
                return;
            }
            // Re-resolve fresh stream URL (handles expired 403/410 CDN URLs or dropped Wi-Fi)
            m_aggregator->resolve(m_current, wantsVideo(),
                [this, gen, resumePos](const StreamInfo& info, const Track& via, const QString& err) {
                    onResolved(gen, wantsVideo(), resumePos, info, via, err);
                });
        });
        return;
    }

    handleFailure(message, m_lastKnownPosMs);
}

// ---- transport ------------------------------------------------------------

void PlaybackController::togglePlayPause()
{
    if (!m_hasCurrent) {
        if (!m_queue->isEmpty()) {
            playIndex(m_queue->currentIndex() >= 0 ? m_queue->currentIndex() : 0);
        }
        return;
    }
    if (m_engine->hasFile()) {
        m_engine->togglePause();
        return;
    }
    if (!m_loading) {
        startCurrent(0);
    }
}

void PlaybackController::next()
{
    recordCurrentStats();
    if (m_playingFromQueue) {
        const int n = m_queue->nextIndex(true);
        if (n >= 0) {
            playIndexInternal(n, true);
        }
        return;
    }
    if (!m_queue->isEmpty() && m_queue->currentIndex() < 0) {
        m_playingFromQueue = true;
        playIndexInternal(0, true);
        return;
    }
    const int n = nextContextIndex(true);
    if (n >= 0) {
        playContextIndexInternal(n, true);
    }
}

void PlaybackController::previous()
{
    if (m_engine->positionMs() > 3000) {
        seekTo(0);
        return;
    }
    recordCurrentStats();
    if (m_playingFromQueue) {
        const int p = m_queue->takePrevious();
        if (p >= 0) {
            playIndexInternal(p, false);
        } else {
            seekTo(0);
        }
        return;
    }
    if (!m_contextBack.isEmpty()) {
        const int p = m_contextBack.takeLast();
        playContextIndexInternal(p, false);
    } else if (m_contextIndex > 0) {
        playContextIndexInternal(m_contextIndex - 1, false);
    } else {
        seekTo(0);
    }
}

void PlaybackController::stop()
{
    recordCurrentStats();
    ++m_generation;
    m_engine->stop();
    setLoading(false);
    if (m_localOffline) {
        m_localOffline = false;
        emit localOfflineChanged(false);
    }
    emit sourceInfoChanged(QString());
    emit positionChanged(0);
    emit stopped();
}

void PlaybackController::seekTo(qint64 ms)
{
    m_engine->seekAbsolute(ms);
}

void PlaybackController::seekRelative(qint64 ms)
{
    m_engine->seekRelative(ms);
}

void PlaybackController::setVolume(int percent)
{
    const int clamped = std::clamp(percent, 0, 100);
    m_engine->setVolume(clamped);
    ConfigManager::instance().setVolume(clamped);
    emit volumeChanged(clamped);
}

void PlaybackController::setMuted(bool muted)
{
    m_engine->setMuted(muted);
}

void PlaybackController::toggleMute()
{
    m_engine->setMuted(!m_engine->isMuted());
}

void PlaybackController::setSpeed(double speed)
{
    m_engine->setSpeed(speed);
}

void PlaybackController::setVideoMode(bool video)
{
    if (m_videoMode == video) {
        return;
    }
    m_videoMode = video;

    ConfigManager& cfg = ConfigManager::instance();
    cfg.setDefaultMode(video ? QStringLiteral("video") : QStringLiteral("audio"));
    cfg.save();

    emit videoModeChanged(video);

    if (!m_hasCurrent || !m_engine->hasFile()) {
        m_engine->setVideoEnabled(wantsVideo());
        return;
    }
    if (!m_engine->setVideoEnabled(wantsVideo())) {
        startCurrent(m_engine->positionMs());
    }
}

} // namespace audcalc
