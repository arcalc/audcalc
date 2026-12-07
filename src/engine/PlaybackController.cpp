#include "engine/PlaybackController.hpp"

#include <algorithm>

#include "core/ConfigManager.hpp"
#include "core/DatabaseManager.hpp"
#include "core/Translator.hpp"

namespace audcalc {

namespace {
constexpr int kMaxFallbacks = 2;
constexpr int kMaxConsecutiveFailures = 3;
}

PlaybackController::PlaybackController(QueueManager* queue, SearchAggregator* aggregator, QObject* parent)
    : QObject(parent)
    , m_queue(queue)
    , m_aggregator(aggregator)
    , m_engine(new MpvEngine(this))
{
    connect(m_engine, &MpvEngine::positionChanged, this, &PlaybackController::positionChanged);
    connect(m_engine, &MpvEngine::pausedChanged, this, &PlaybackController::pausedChanged);
    connect(m_engine, &MpvEngine::durationChanged, this, [this](qint64 ms) {
        emit durationChanged(ms > 0 ? ms : m_current.durationMs);
    });
    connect(m_engine, &MpvEngine::fileLoaded, this, [this]() { onEngineFileLoaded(); });
    connect(m_engine, &MpvEngine::finished, this, [this]() { onEngineFinished(); });
    connect(m_engine, &MpvEngine::logMessage, this, [this](const QString& level, const QString& text) {
        if (level == QLatin1String("error") || level == QLatin1String("fatal")) {
            emit errorMessage(text);   // surfaced in the status bar
        }
    });
    connect(m_engine, &MpvEngine::errorOccurred, this, [this](const QString& message) { onEngineError(message); });

    const ConfigManager& cfg = ConfigManager::instance();
    m_engine->setVolume(cfg.volume());
    m_engine->setMuted(false);
    // Audio-only is the default (ConfigManager::defaultMode() is "audio" until the user
    // switches to Video); the last choice is persisted across sessions.
    m_videoMode = cfg.defaultMode() == QLatin1String("video");
    m_engine->setVideoEnabled(m_videoMode);

    // Changing the playback mode in Settings applies immediately.
    connect(&ConfigManager::instance(), &ConfigManager::settingsChanged, this, [this]() {
        const bool video = ConfigManager::instance().defaultMode() == QLatin1String("video");
        if (video != m_videoMode) {
            setVideoMode(video);
        }
    });
}

bool PlaybackController::isPaused() const { return m_engine->isPaused(); }
qint64 PlaybackController::positionMs() const { return m_engine->positionMs(); }
int PlaybackController::volume() const { return m_engine->volume(); }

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

// ---- starting playback ----------------------------------------------------

void PlaybackController::playIndex(int index)
{
    playIndexInternal(index, true);
}

void PlaybackController::playIndexInternal(int index, bool recordHistory)
{
    if (index < 0 || index >= m_queue->count()) {
        return;
    }
    m_queue->setCurrentIndex(index, recordHistory);
    m_current = m_queue->currentTrack();
    m_resolvedVia = Track();
    m_hasCurrent = true;
    m_failedUids.clear();
    m_fallbackDepth = 0;
    m_historyLogged = false;

    if (m_videoAvailable != m_current.hasVideo) {
        m_videoAvailable = m_current.hasVideo;
        emit videoAvailabilityChanged(m_videoAvailable);
    }
    emit trackStarted(m_current);
    startCurrent(0);
}

void PlaybackController::playTrackNow(const Track& track)
{
    if (!track.isValid()) {
        return;
    }
    const int at = m_queue->currentIndex() >= 0 ? m_queue->currentIndex() + 1 : m_queue->count();
    m_queue->insert(at, track);
    playIndexInternal(at, true);
}

void PlaybackController::playTracksNow(const QList<Track>& tracks)
{
    int at = m_queue->currentIndex() >= 0 ? m_queue->currentIndex() + 1 : m_queue->count();
    const int first = at;
    for (const Track& t : tracks) {
        if (t.isValid()) {
            m_queue->insert(at, t);
            ++at;
        }
    }
    if (at > first) {
        playIndexInternal(first, true);
    }
}

void PlaybackController::startCurrent(qint64 startMs)
{
    if (!m_engine->isValid()) {
        setLoading(false);
        emit errorMessage(m_engine->lastError());
        return;
    }

    // Always resolve through SearchAggregator / YtDlpEngine so PlaybackController
    // retains full control over stream URLs, separate audio/video tracks, and HTTP headers.
    const quint64 generation = ++m_generation;
    const bool wantVideo = wantsVideo();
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
        return;   // superseded by a newer request
    }
    if (!error.isEmpty() || !info.isValid()) {
        if (via.isValid()) {
            m_failedUids.insert(via.uid());
        }
        handleFailure(error.isEmpty() ? i18n("No playable stream was returned.") : error, startMs);
        return;
    }

    m_resolvedVia = via;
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
        const int n = m_queue->nextIndex(true);
        if (n >= 0 && n != m_queue->currentIndex()) {
            playIndexInternal(n, true);
            return;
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
    if (m_hasCurrent && !m_historyLogged) {
        m_historyLogged = true;
        DatabaseManager::instance().addHistory(m_current);
    }
    emit durationChanged(durationMs());
}

void PlaybackController::onEngineFinished()
{
    if (!m_hasCurrent) {
        return;
    }
    const int n = m_queue->nextIndex(false);
    if (n >= 0) {
        playIndexInternal(n, true);
        return;
    }
    emit stopped();
}

void PlaybackController::onEngineError(const QString& message)
{
    if (!m_hasCurrent) {
        return;
    }
    handleFailure(message, m_engine->positionMs());
}

// ---- transport ------------------------------------------------------------

void PlaybackController::togglePlayPause()
{
    if (!m_hasCurrent) {
        if (!m_queue->isEmpty()) {
            playIndexInternal(m_queue->currentIndex() >= 0 ? m_queue->currentIndex() : 0, true);
        }
        return;
    }
    if (m_engine->hasFile()) {
        m_engine->togglePause();
        return;
    }
    if (!m_loading) {
        startCurrent(0);   // stopped or finished: start over
    }
}

void PlaybackController::next()
{
    const int n = m_queue->nextIndex(true);
    if (n >= 0) {
        playIndexInternal(n, true);
    }
}

void PlaybackController::previous()
{
    if (m_engine->positionMs() > 3000) {
        seekTo(0);
        return;
    }
    const int p = m_queue->takePrevious();
    if (p >= 0) {
        playIndexInternal(p, false);
    } else {
        seekTo(0);
    }
}

void PlaybackController::stop()
{
    ++m_generation;
    m_engine->stop();
    setLoading(false);
    emit sourceInfoChanged(QString());
    emit positionChanged(0);
    emit stopped();
}

void PlaybackController::seekTo(qint64 ms)
{
    m_engine->seekAbsolute(ms);
}

void PlaybackController::setVolume(int percent)
{
    const int clamped = std::clamp(percent, 0, 100);
    m_engine->setVolume(clamped);
    ConfigManager::instance().setVolume(clamped);
    emit volumeChanged(clamped);
}

void PlaybackController::setVideoMode(bool video)
{
    if (m_videoMode == video) {
        return;
    }
    m_videoMode = video;

    // Persist the choice (the settingsChanged handler above sees an equal state and does nothing).
    ConfigManager& cfg = ConfigManager::instance();
    cfg.setDefaultMode(video ? QStringLiteral("video") : QStringLiteral("audio"));
    cfg.save();

    emit videoModeChanged(video);

    if (!m_hasCurrent || !m_engine->hasFile()) {
        m_engine->setVideoEnabled(wantsVideo());
        return;
    }
    // In place when the loaded stream already carries video; otherwise reload
    // the video stream at the current position.
    if (!m_engine->setVideoEnabled(wantsVideo())) {
        startCurrent(m_engine->positionMs());
    }
}

} // namespace audcalc
