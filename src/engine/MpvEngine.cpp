#include "engine/MpvEngine.hpp"

#include <algorithm>
#include <cmath>

#include <QMetaObject>
#include <QUrl>

#include <clocale>

#include "core/ConfigManager.hpp"

namespace audcalc {

namespace {

// Sets a string-list option/property using an mpv node array, which avoids
// list-separator problems with URLs (they contain ':').
int setStringList(mpv_handle* handle, const char* name, const QStringList& values)
{
    std::vector<QByteArray> storage;
    storage.reserve(static_cast<size_t>(values.size()));
    for (const QString& v : values) {
        storage.push_back(v.toUtf8());
    }

    std::vector<mpv_node> nodes(storage.size());
    for (size_t i = 0; i < storage.size(); ++i) {
        nodes[i].format = MPV_FORMAT_STRING;
        nodes[i].u.string = storage[i].data();
    }

    mpv_node_list list{};
    list.num = static_cast<int>(nodes.size());
    list.values = nodes.empty() ? nullptr : nodes.data();
    list.keys = nullptr;

    mpv_node root{};
    root.format = MPV_FORMAT_NODE_ARRAY;
    root.u.list = &list;
    return mpv_set_property(handle, name, MPV_FORMAT_NODE, &root);
}

bool isHttpUrl(const QString& target)
{
    return target.startsWith(QLatin1String("http://"), Qt::CaseInsensitive)
        || target.startsWith(QLatin1String("https://"), Qt::CaseInsensitive);
}

} // namespace

MpvEngine::MpvEngine(QObject* parent)
    : QObject(parent)
{
    // libmpv requires the C numeric locale strictly before mpv_create().
    std::setlocale(LC_NUMERIC, "C");
    m_mpv = mpv_create();
    if (!m_mpv) {
        m_lastError = QStringLiteral("Could not create the libmpv instance.");
        qCritical("audcalc: mpv_create() returned null");
        return;
    }

    const auto opt = [this](const char* name, const char* value) {
        const int rc = mpv_set_option_string(m_mpv, name, value);
        if (rc < 0) {
            qWarning("audcalc: mpv_set_option_string(%s=%s) failed: %s",
                     name, value, mpv_error_string(rc));
        }
    };

    opt("vo", "libmpv");
    opt("idle", "yes");
    opt("keep-open", "yes");
    opt("vid", "no");               // controlled by applyVideoState() once surface is ready
    opt("aid", "auto");
    opt("audio-display", "no");     // never treat embedded cover art as video
    opt("ytdl", "no");              // PlaybackController / YtDlpEngine retains full stream control
    opt("input-default-bindings", "no");
    opt("input-vo-keyboard", "no");
    opt("osc", "no");
    opt("terminal", "yes");
    opt("msg-level", "all=warn");
    opt("hwdec", "auto-safe");
    opt("network-timeout", "20");
    opt("cache", "yes");
    opt("volume-max", "100");
    opt("audio-fallback-to-null", "no");   // never "play" silently into a null device
    opt("mute", "no");
    opt("gapless-audio", "yes");
    opt("audio-pitch-correction", "yes");

    // Prefer PipeWire, PulseAudio, ALSA, WASAPI and CoreAudio, with automatic fallback.
    QStringList drivers;
    for (const char* name : {"pipewire", "pulse", "alsa", "wasapi", "coreaudio"}) {
        if (mpv_set_option_string(m_mpv, "ao", name) >= 0) {
            drivers << QString::fromLatin1(name);
        }
    }
    if (!drivers.isEmpty()) {
        const QByteArray aoList = (drivers.join(QLatin1Char(',')) + QLatin1Char(',')).toUtf8();
        mpv_set_option_string(m_mpv, "ao", aoList.constData());
        qInfo("audcalc: configured libmpv ao=%s", aoList.constData());
    } else {
        mpv_set_option_string(m_mpv, "ao", "auto");
    }

    // Restore the saved volume (default 100) and ensure unmuted.
    const ConfigManager& cfg = ConfigManager::instance();
    m_volume = std::clamp(cfg.volume(), 0, 100);
    m_eqGains = cfg.eqGains();
    m_eqPreamp = cfg.eqPreamp();
    m_loudnorm = cfg.normalizeAudio();
    m_spatialMode = cfg.spatialMode();
    m_muted = false;
    mpv_set_option_string(m_mpv, "volume", QByteArray::number(m_volume).constData());

    const int initRc = mpv_initialize(m_mpv);
    if (initRc < 0) {
        m_lastError = QStringLiteral("libmpv failed to initialize: %1")
                          .arg(QString::fromUtf8(mpv_error_string(initRc)));
        qCritical("audcalc: %s", qPrintable(m_lastError));
        mpv_terminate_destroy(m_mpv);
        m_mpv = nullptr;
        return;
    }

    mpv_request_log_messages(m_mpv, "warn");
    mpv_observe_property(m_mpv, 0, "time-pos", MPV_FORMAT_DOUBLE);
    mpv_observe_property(m_mpv, 0, "duration", MPV_FORMAT_DOUBLE);
    mpv_observe_property(m_mpv, 0, "pause", MPV_FORMAT_FLAG);
    mpv_observe_property(m_mpv, 0, "paused-for-cache", MPV_FORMAT_FLAG);
    mpv_observe_property(m_mpv, 0, "eof-reached", MPV_FORMAT_FLAG);

    mpv_set_wakeup_callback(m_mpv, [](void* ctx) {
        static_cast<MpvEngine*>(ctx)->scheduleDrain();
    }, this);
    applyAudioFilters();
}

MpvEngine::~MpvEngine()
{
    emit aboutToDestroy();   // lets MpvVideoWidget free its render context first
    if (m_mpv) {
        mpv_set_wakeup_callback(m_mpv, nullptr, nullptr);
        mpv_terminate_destroy(m_mpv);
        m_mpv = nullptr;
    }
}

void MpvEngine::scheduleDrain()
{
    if (m_wakePending.exchange(true)) {
        return;
    }
    QMetaObject::invokeMethod(this, [this]() { drainEvents(); }, Qt::QueuedConnection);
}

void MpvEngine::drainEvents()
{
    m_wakePending.store(false);
    if (!m_mpv) {
        return;
    }
    for (;;) {
        const mpv_event* event = mpv_wait_event(m_mpv, 0);
        if (!event || event->event_id == MPV_EVENT_NONE) {
            break;
        }
        handleEvent(event);
    }
}

void MpvEngine::handleEvent(const mpv_event* event)
{
    switch (event->event_id) {
    case MPV_EVENT_START_FILE:
        m_ignoringOldEndFile = false;
        break;

    case MPV_EVENT_FILE_LOADED: {
        mpv_set_property_string(m_mpv, "start", "none");
        // Verify whether the loaded file actually has a video stream (e.g. local files).
        char* vcodec = mpv_get_property_string(m_mpv, "video-codec");
        if (vcodec) {
            const bool hasV = qstrlen(vcodec) > 0;
            mpv_free(vcodec);
            if (!m_fileHasVideo && hasV) {
                m_fileHasVideo = true;
            }
        }
        clearLoopAB();
        applyVideoState();
        emit fileLoaded();
        break;
    }

    case MPV_EVENT_COMMAND_REPLY:
        if (event->error < 0) {
            const QString err = QString::fromUtf8(mpv_error_string(event->error));
            qWarning("audcalc: mpv async command failed: %s", qPrintable(err));
            if (event->reply_userdata == m_loadSeq && m_loadSeq > 0) { // current loadfile failed
                m_hasFile = false;
                m_lastError = err;
                emit errorOccurred(err);
            }
        }
        break;

    case MPV_EVENT_END_FILE: {
        const auto* end = static_cast<const mpv_event_end_file*>(event->data);
        if (!end) {
            break;
        }
        if (end->reason == MPV_END_FILE_REASON_STOP || end->reason == MPV_END_FILE_REASON_REDIRECT) {
            break;
        }
        if (m_ignoringOldEndFile) {
            break;
        }
        if (end->reason == MPV_END_FILE_REASON_EOF) {
            if (m_hasFile) {
                m_hasFile = false;
                emit finished();
            }
        } else if (end->reason == MPV_END_FILE_REASON_ERROR) {
            m_hasFile = false;
            QString message = QString::fromUtf8(mpv_error_string(end->error));
            if (!m_lastIssue.isEmpty()) {
                message += QStringLiteral(": ") + m_lastIssue;
            }
            m_lastIssue.clear();
            m_lastError = message;
            qWarning("audcalc: MPV_EVENT_END_FILE error: %s", qPrintable(message));
            emit errorOccurred(message);
        }
        break;
    }

    case MPV_EVENT_LOG_MESSAGE: {
        const auto* msg = static_cast<const mpv_event_log_message*>(event->data);
        if (!msg || !msg->text || !msg->level) {
            break;
        }
        const QString level = QString::fromUtf8(msg->level);
        const QString text = QString::fromUtf8(msg->text).trimmed();
        if (text.isEmpty()) {
            break;
        }
        if (level == QLatin1String("error") || level == QLatin1String("fatal")) {
            m_lastIssue = text;
            qWarning("audcalc [mpv %s]: %s", qPrintable(level), qPrintable(text));
        }
        emit logMessage(level, text);
        break;
    }

    case MPV_EVENT_PROPERTY_CHANGE: {
        const auto* prop = static_cast<const mpv_event_property*>(event->data);
        if (!prop || !prop->name) {
            break;
        }
        if (qstrcmp(prop->name, "time-pos") == 0) {
            if (prop->format == MPV_FORMAT_DOUBLE && prop->data) {
                const qint64 ms = qRound64(*static_cast<const double*>(prop->data) * 1000.0);
                m_positionMs = ms;
                if (qAbs(ms - m_lastEmittedPositionMs) >= 250) {
                    m_lastEmittedPositionMs = ms;
                    emit positionChanged(ms);
                }
            }
        } else if (qstrcmp(prop->name, "duration") == 0) {
            if (prop->format == MPV_FORMAT_DOUBLE && prop->data) {
                m_durationMs = qRound64(*static_cast<const double*>(prop->data) * 1000.0);
                emit durationChanged(m_durationMs);
            }
        } else if (qstrcmp(prop->name, "pause") == 0) {
            if (prop->format == MPV_FORMAT_FLAG && prop->data) {
                const bool paused = *static_cast<const int*>(prop->data) != 0;
                if (paused != m_paused) {
                    m_paused = paused;
                    emit pausedChanged(paused);
                }
            }
        } else if (qstrcmp(prop->name, "paused-for-cache") == 0) {
            if (prop->format == MPV_FORMAT_FLAG && prop->data) {
                emit bufferingChanged(*static_cast<const int*>(prop->data) != 0);
            }
        } else if (qstrcmp(prop->name, "eof-reached") == 0) {
            if (prop->format == MPV_FORMAT_FLAG && prop->data) {
                const bool eof = *static_cast<const int*>(prop->data) != 0;
                if (eof && m_hasFile) {
                    m_hasFile = false;
                    emit finished();
                }
            }
        }
        break;
    }

    default:
        break;
    }
}

int MpvEngine::runCommandAsync(const std::vector<QByteArray>& args, quint64 userdata)
{
    if (!m_mpv) {
        return MPV_ERROR_UNINITIALIZED;
    }
    std::vector<const char*> argv;
    argv.reserve(args.size() + 1);
    for (const QByteArray& a : args) {
        argv.push_back(a.constData());
    }
    argv.push_back(nullptr);
    const int rc = mpv_command_async(m_mpv, userdata, argv.data());
    if (rc < 0) {
        const QString err = QString::fromUtf8(mpv_error_string(rc));
        qWarning("audcalc: mpv_command_async(%s) failed: %s",
                 args.empty() ? "" : args.front().constData(), qPrintable(err));
        m_lastError = err;
        emit errorOccurred(err);
    }
    return rc;
}

bool MpvEngine::load(const StreamInfo& stream, bool wantVideo, qint64 startMs)
{
    if (!m_mpv) {
        m_lastError = QStringLiteral("libmpv is not initialized.");
        emit errorOccurred(m_lastError);
        return false;
    }
    const bool useVideo = wantVideo && stream.hasVideo();
    const QString primary = useVideo ? stream.videoUrl
                                     : (stream.hasAudio() ? stream.audioUrl : stream.videoUrl);
    if (primary.isEmpty()) {
        m_lastError = QStringLiteral("The stream has no playable URL.");
        emit errorOccurred(m_lastError);
        return false;
    }

    QStringList externalAudio;
    if (useVideo && stream.hasAudio() && stream.audioUrl != stream.videoUrl) {
        externalAudio << stream.audioUrl;
    }
    const int audioFilesRc = setStringList(m_mpv, "audio-files", externalAudio);
    if (audioFilesRc < 0) {
        qWarning("audcalc: set audio-files failed: %s", mpv_error_string(audioFilesRc));
    }

    if (isHttpUrl(primary)) {
        const int hdrRc = setStringList(m_mpv, "http-header-fields", stream.httpHeaders);
        if (hdrRc < 0) {
            qWarning("audcalc: set http-header-fields failed: %s", mpv_error_string(hdrRc));
        }

        // Forward the exact User-Agent and Referer yt-dlp used to extract the URL (avoids HTTP 403).
        QString userAgent = QStringLiteral("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 "
                                           "(KHTML, like Gecko) Chrome/124.0 Safari/537.36");
        QString referrer;
        for (const QString& header : stream.httpHeaders) {
            if (header.startsWith(QLatin1String("User-Agent:"), Qt::CaseInsensitive)) {
                userAgent = header.mid(11).trimmed();
            } else if (header.startsWith(QLatin1String("Referer:"), Qt::CaseInsensitive)) {
                referrer = header.mid(8).trimmed();
            }
        }
        mpv_set_property_string(m_mpv, "user-agent", userAgent.toUtf8().constData());
        mpv_set_property_string(m_mpv, "referrer", referrer.toUtf8().constData());
    } else {
        setStringList(m_mpv, "http-header-fields", QStringList());
        mpv_set_property_string(m_mpv, "referrer", "");
    }

    m_lastIssue.clear();
    m_ignoringOldEndFile = true;
    ++m_loadSeq;
    m_videoWanted = wantVideo;
    m_fileHasVideo = stream.hasVideo() && primary == stream.videoUrl;

    const QByteArray start = startMs > 0
        ? QByteArray::number(static_cast<double>(startMs) / 1000.0, 'f', 3)
        : QByteArrayLiteral("none");
    mpv_set_property_string(m_mpv, "start", start.constData());
    mpv_set_property_string(m_mpv, "aid", "auto");
    mpv_set_property_string(m_mpv, "mute", m_muted ? "yes" : "no");
    double vol = static_cast<double>(m_volume);
    mpv_set_property(m_mpv, "volume", MPV_FORMAT_DOUBLE, &vol);
    mpv_set_property_string(m_mpv, "pause", "no");
    applyVideoState();

    const int rc = runCommandAsync({QByteArrayLiteral("loadfile"), primary.toUtf8(), QByteArrayLiteral("replace")}, m_loadSeq);
    if (rc < 0) {
        return false;
    }
    m_hasFile = true;
    m_positionMs = startMs;
    m_durationMs = 0;
    m_lastEmittedPositionMs = -1000;
    return true;
}

void MpvEngine::pause()
{
    if (m_mpv) {
        mpv_set_property_string(m_mpv, "pause", "yes");
    }
}

void MpvEngine::resume()
{
    if (m_mpv) {
        mpv_set_property_string(m_mpv, "pause", "no");
    }
}

void MpvEngine::togglePause()
{
    runCommandAsync({QByteArrayLiteral("cycle"), QByteArrayLiteral("pause")});
}

void MpvEngine::stop()
{
    m_hasFile = false;
    m_ignoringOldEndFile = true;
    runCommandAsync({QByteArrayLiteral("stop")});
    m_positionMs = 0;
    m_durationMs = 0;
}

void MpvEngine::seekAbsolute(qint64 ms)
{
    const QByteArray seconds = QByteArray::number(static_cast<double>(std::max<qint64>(0, ms)) / 1000.0, 'f', 3);
    runCommandAsync({QByteArrayLiteral("seek"), seconds, QByteArrayLiteral("absolute")});
}

void MpvEngine::seekRelative(qint64 ms)
{
    const QByteArray seconds = QByteArray::number(static_cast<double>(ms) / 1000.0, 'f', 3);
    runCommandAsync({QByteArrayLiteral("seek"), seconds, QByteArrayLiteral("relative")});
}

void MpvEngine::setVolume(int percent)
{
    const int clamped = std::clamp(percent, 0, 100);
    if (m_mpv) {
        double v = static_cast<double>(clamped);
        mpv_set_property(m_mpv, "volume", MPV_FORMAT_DOUBLE, &v);
    }
    if (clamped != m_volume) {
        m_volume = clamped;
        emit volumeChanged(m_volume);
    }
}

void MpvEngine::setMuted(bool muted)
{
    if (m_mpv) {
        mpv_set_property_string(m_mpv, "mute", muted ? "yes" : "no");
    }
    if (muted != m_muted) {
        m_muted = muted;
        emit mutedChanged(muted);
    }
}

bool MpvEngine::setVideoEnabled(bool enabled)
{
    m_videoWanted = enabled;
    if (enabled && m_hasFile && !m_fileHasVideo) {
        return false;
    }
    applyVideoState();
    return true;
}

void MpvEngine::setRenderContextReady(bool ready)
{
    if (m_renderReady == ready) {
        return;
    }
    m_renderReady = ready;
    applyVideoState();
}

void MpvEngine::setVideoSurfaceVisible(bool visible)
{
    if (m_surfaceVisible == visible) {
        return;
    }
    m_surfaceVisible = visible;
    applyVideoState();
}

void MpvEngine::applyVideoState()
{
    if (!m_mpv) {
        return;
    }
    // Video is only decoded while a render context exists and the widget is visible;
    // otherwise libmpv would wait for frames to be consumed.
    const bool show = m_videoWanted && m_fileHasVideo && m_renderReady && m_surfaceVisible;
    mpv_set_property_string(m_mpv, "vid", show ? "auto" : "no");
}


void MpvEngine::setSpeed(double speed)
{
    const double clamped = std::clamp(speed, 0.25, 3.0);
    if (m_mpv) {
        double v = clamped;
        mpv_set_property(m_mpv, "speed", MPV_FORMAT_DOUBLE, &v);
    }
    if (std::abs(clamped - m_speed) > 0.001) {
        m_speed = clamped;
        emit speedChanged(m_speed);
    }
}

void MpvEngine::setEqualizer(const QList<double>& gainsDb)
{
    m_eqGains.clear();
    for (int i = 0; i < 10; ++i) {
        const double g = i < gainsDb.size() ? std::clamp(gainsDb.at(i), -12.0, 12.0) : 0.0;
        m_eqGains.append(g);
    }
    applyAudioFilters();
}

void MpvEngine::setLoudnessNormalization(bool enabled)
{
    if (m_loudnorm == enabled) {
        return;
    }
    m_loudnorm = enabled;
    applyAudioFilters();
}

void MpvEngine::setSpatialMode(const QString& mode)
{
    const QString norm = (mode == QLatin1String("surround") || mode == QLatin1String("8d")) ? mode : QStringLiteral("off");
    if (m_spatialMode == norm) {
        return;
    }
    m_spatialMode = norm;
    applyAudioFilters();
}

void MpvEngine::setEqPreamp(double db)
{
    m_eqPreamp = std::clamp(db, -12.0, 12.0);
    applyAudioFilters();
}

void MpvEngine::applyAudioFilters()
{
    if (!m_mpv) {
        return;
    }
    static constexpr int kBands[10] = {32, 64, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    QStringList lavfiParts;
    if (std::abs(m_eqPreamp) >= 0.05) {
        lavfiParts.append(QStringLiteral("volume=%1dB").arg(m_eqPreamp, 0, 'f', 1));
    }
    for (int i = 0; i < 10 && i < m_eqGains.size(); ++i) {
        const double g = m_eqGains.at(i);
        if (std::abs(g) >= 0.05) {
            lavfiParts.append(QStringLiteral("equalizer=f=%1:t=o:w=1:g=%2")
                                  .arg(kBands[i])
                                  .arg(g, 0, 'f', 1));
        }
    }
    if (m_spatialMode == QLatin1String("surround")) {
        lavfiParts.append(QStringLiteral("extrastereo=m=2.2"));
    } else if (m_spatialMode == QLatin1String("8d")) {
        lavfiParts.append(QStringLiteral("apulsator=mode=sine:hz=0.14:amount=0.85,extrastereo=m=2.0"));
    }
    if (m_loudnorm) {
        lavfiParts.append(QStringLiteral("loudnorm=I=-16:TP=-1.5:LRA=11"));
    }

    const QByteArray afValue = lavfiParts.isEmpty()
        ? QByteArray()
        : (QStringLiteral("lavfi=[") + lavfiParts.join(QLatin1Char(',')) + QLatin1Char(']')).toUtf8();
    const int rc = mpv_set_property_string(m_mpv, "af", afValue.constData());
    if (rc < 0) {
        qWarning("audcalc: failed to set af='%s': %s", afValue.constData(), mpv_error_string(rc));
    }
}

void MpvEngine::setLoopA(qint64 ms)
{
    qint64 clamped = std::max<qint64>(0, ms);
    if (m_durationMs > 0) {
        clamped = std::min(clamped, m_durationMs);
    }
    if (m_loopBMs >= 0 && clamped >= m_loopBMs) {
        m_loopBMs = -1;
        if (m_mpv) {
            mpv_set_property_string(m_mpv, "ab-loop-b", "no");
        }
    }
    m_loopAMs = clamped;
    if (m_mpv) {
        const QByteArray val = QByteArray::number(static_cast<double>(m_loopAMs) / 1000.0, 'f', 3);
        mpv_set_property_string(m_mpv, "ab-loop-a", val.constData());
    }
    emit loopABChanged(m_loopAMs, m_loopBMs);
}

void MpvEngine::setLoopB(qint64 ms)
{
    qint64 clamped = std::max<qint64>(0, ms);
    if (m_durationMs > 0) {
        clamped = std::min(clamped, m_durationMs);
    }
    if (m_loopAMs >= 0 && clamped <= m_loopAMs) {
        return; // B must be strictly greater than A
    }
    m_loopBMs = clamped;
    if (m_mpv) {
        const QByteArray val = QByteArray::number(static_cast<double>(m_loopBMs) / 1000.0, 'f', 3);
        mpv_set_property_string(m_mpv, "ab-loop-b", val.constData());
    }
    emit loopABChanged(m_loopAMs, m_loopBMs);
}

void MpvEngine::clearLoopAB()
{
    if (m_loopAMs < 0 && m_loopBMs < 0) {
        return;
    }
    m_loopAMs = -1;
    m_loopBMs = -1;
    if (m_mpv) {
        mpv_set_property_string(m_mpv, "ab-loop-a", "no");
        mpv_set_property_string(m_mpv, "ab-loop-b", "no");
    }
    emit loopABChanged(m_loopAMs, m_loopBMs);
}

} // namespace audcalc
