#include "engine/MpvEngine.hpp"

#include <algorithm>

#include <QMetaObject>

#include <clocale>

#include "core/ConfigManager.hpp"
#include "engine/YtDlpEngine.hpp"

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

} // namespace

MpvEngine::MpvEngine(QObject* parent)
    : QObject(parent)
{
    // libmpv parses floating point options with the C numeric locale. Qt (and system locales such
    // as Arabic) change it, which breaks option parsing, so reset it right before creating mpv.
    std::setlocale(LC_NUMERIC, "C");
    m_mpv = mpv_create();
    if (!m_mpv) {
        m_lastError = QStringLiteral("Could not create the libmpv instance.");
        return;
    }

    const auto opt = [this](const char* name, const char* value) {
        mpv_set_option_string(m_mpv, name, value);
    };
    opt("vo", "libmpv");
    opt("idle", "yes");
    opt("keep-open", "no");
    opt("vid", "no");               // audio-only is the strict default: no video track is selected
    opt("audio-display", "no");     // never treat cover art as video
    opt("ytdl", "yes");   // ytdl_hook plays page URLs through yt-dlp
    opt("ytdl-format", "bestaudio[ext=m4a]/bestaudio/best");
    {
        // Tell the hook exactly which yt-dlp to run (system-wide or in audcalc's local bin), and keep it
        // away from direct stream URLs, which are loaded with explicit headers instead.
        const auto quoted = [](const QByteArray& v) {
            return QByteArrayLiteral("%") + QByteArray::number(v.size()) + QByteArrayLiteral("%") + v;
        };
        const QByteArray scriptOpts =
            QByteArrayLiteral("ytdl_hook-ytdl_path=") + quoted(YtDlpEngine::resolveExecutable().toUtf8())
            + QByteArrayLiteral(",ytdl_hook-exclude=")
            + quoted(QByteArrayLiteral("%.googlevideo%.com|%.sndcdn%.com|%.bcbits%.com"));
        mpv_set_option_string(m_mpv, "script-opts", scriptOpts.constData());
    }
    opt("input-default-bindings", "no");
    opt("input-vo-keyboard", "no");
    opt("osc", "no");
    opt("terminal", "no");
    opt("hwdec", "auto-safe");
    opt("network-timeout", "20");
    opt("cache", "yes");
    opt("volume-max", "100");
    opt("audio-fallback-to-null", "no");   // never "play" silently into a null device
    opt("mute", "no");
    opt("gapless-audio", "yes");

    // Prefer PipeWire, PulseAudio, ALSA, WASAPI and CoreAudio, in that order. A driver this libmpv
    // build does not contain is rejected when set, so only the available ones are kept; the
    // trailing comma lets mpv fall back to any other driver ("auto").
    QStringList drivers;
    for (const char* name : {"pipewire", "pulse", "alsa", "wasapi", "coreaudio"}) {
        if (mpv_set_option_string(m_mpv, "ao", name) >= 0) {
            drivers << QString::fromLatin1(name);
        }
    }
    if (!drivers.isEmpty()) {
        mpv_set_option_string(m_mpv, "ao", (drivers.join(QLatin1Char(',')) + QLatin1Char(',')).toUtf8().constData());
    }

    // Restore the saved volume (default 100).
    m_volume = ConfigManager::instance().volume();
    mpv_set_option_string(m_mpv, "volume", QByteArray::number(m_volume).constData());

    if (mpv_initialize(m_mpv) < 0) {
        m_lastError = QStringLiteral("libmpv failed to initialize.");
        mpv_terminate_destroy(m_mpv);
        m_mpv = nullptr;
        return;
    }

    mpv_request_log_messages(m_mpv, "warn");
    mpv_observe_property(m_mpv, 0, "time-pos", MPV_FORMAT_DOUBLE);
    mpv_observe_property(m_mpv, 0, "duration", MPV_FORMAT_DOUBLE);
    mpv_observe_property(m_mpv, 0, "pause", MPV_FORMAT_FLAG);
    mpv_observe_property(m_mpv, 0, "paused-for-cache", MPV_FORMAT_FLAG);

    mpv_set_wakeup_callback(m_mpv, [](void* ctx) {
        static_cast<MpvEngine*>(ctx)->scheduleDrain();
    }, this);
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
    case MPV_EVENT_FILE_LOADED:
        mpv_set_property_string(m_mpv, "start", "none");
        applyVideoState();
        emit fileLoaded();
        break;

    case MPV_EVENT_END_FILE: {
        const auto* end = static_cast<const mpv_event_end_file*>(event->data);
        if (!end) {
            break;
        }
        if (end->reason == MPV_END_FILE_REASON_EOF) {
            m_hasFile = false;
            emit finished();
        } else if (end->reason == MPV_END_FILE_REASON_ERROR) {
            m_hasFile = false;
            QString message = QString::fromUtf8(mpv_error_string(end->error));
            if (!m_lastIssue.isEmpty()) {
                message += QStringLiteral(": ") + m_lastIssue;
            }
            m_lastIssue.clear();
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
        }
        break;
    }

    default:
        break;
    }
}

int MpvEngine::runCommand(const std::vector<QByteArray>& args)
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
    return mpv_command(m_mpv, argv.data());
}

bool MpvEngine::load(const StreamInfo& stream, bool wantVideo, qint64 startMs)
{
    if (!m_mpv) {
        return false;
    }
    const bool useVideo = wantVideo && stream.hasVideo();
    const QString primary = useVideo ? stream.videoUrl
                                     : (stream.hasAudio() ? stream.audioUrl : stream.videoUrl);
    if (primary.isEmpty()) {
        m_lastError = QStringLiteral("The stream has no playable URL.");
        return false;
    }

    QStringList externalAudio;
    if (useVideo && stream.hasAudio() && stream.audioUrl != stream.videoUrl) {
        externalAudio << stream.audioUrl;
    }
    setStringList(m_mpv, "audio-files", externalAudio);
    setStringList(m_mpv, "http-header-fields", stream.httpHeaders);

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
    m_lastIssue.clear();

    m_videoWanted = wantVideo;
    m_fileHasVideo = stream.hasVideo() && primary == stream.videoUrl;

    const QByteArray start = startMs > 0
        ? QByteArray::number(static_cast<double>(startMs) / 1000.0, 'f', 3)
        : QByteArrayLiteral("none");
    mpv_set_property_string(m_mpv, "start", start.constData());
    mpv_set_property_string(m_mpv, "pause", "no");
    applyVideoState();

    const int rc = runCommand({QByteArrayLiteral("loadfile"), primary.toUtf8(), QByteArrayLiteral("replace")});
    if (rc < 0) {
        m_lastError = QString::fromUtf8(mpv_error_string(rc));
        return false;
    }
    m_hasFile = true;
    m_positionMs = startMs;
    m_durationMs = 0;
    m_lastEmittedPositionMs = -1000;
    return true;
}

bool MpvEngine::loadPage(const QString& pageUrl, bool wantVideo, qint64 startMs)
{
    if (!m_mpv || pageUrl.isEmpty()) {
        return false;
    }
    setStringList(m_mpv, "audio-files", QStringList());
    setStringList(m_mpv, "http-header-fields", QStringList());
    mpv_set_property_string(m_mpv, "referrer", "");

    bool numeric = false;
    const int height = ConfigManager::instance().preferredVideoQuality().toInt(&numeric);
    const QByteArray format = wantVideo
        ? (numeric && height > 0
               ? QByteArrayLiteral("bestvideo[height<=?") + QByteArray::number(height) + QByteArrayLiteral("]+bestaudio/best")
               : QByteArrayLiteral("bestvideo+bestaudio/best"))
        : QByteArrayLiteral("bestaudio[ext=m4a]/bestaudio/best");
    mpv_set_property_string(m_mpv, "ytdl-format", format.constData());

    m_videoWanted = wantVideo;
    m_fileHasVideo = wantVideo;
    const QByteArray start = startMs > 0
        ? QByteArray::number(static_cast<double>(startMs) / 1000.0, 'f', 3)
        : QByteArrayLiteral("none");
    mpv_set_property_string(m_mpv, "start", start.constData());
    mpv_set_property_string(m_mpv, "pause", "no");
    applyVideoState();
    m_lastIssue.clear();

    const int rc = runCommand({QByteArrayLiteral("loadfile"), pageUrl.toUtf8(), QByteArrayLiteral("replace")});
    if (rc < 0) {
        m_lastError = QString::fromUtf8(mpv_error_string(rc));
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
    runCommand({QByteArrayLiteral("cycle"), QByteArrayLiteral("pause")});
}

void MpvEngine::stop()
{
    runCommand({QByteArrayLiteral("stop")});
    m_hasFile = false;
    m_positionMs = 0;
    m_durationMs = 0;
}

void MpvEngine::seekAbsolute(qint64 ms)
{
    const QByteArray seconds = QByteArray::number(static_cast<double>(std::max<qint64>(0, ms)) / 1000.0, 'f', 3);
    runCommand({QByteArrayLiteral("seek"), seconds, QByteArrayLiteral("absolute")});
}

void MpvEngine::seekRelative(qint64 ms)
{
    const QByteArray seconds = QByteArray::number(static_cast<double>(ms) / 1000.0, 'f', 3);
    runCommand({QByteArrayLiteral("seek"), seconds, QByteArrayLiteral("relative")});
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

} // namespace audcalc
