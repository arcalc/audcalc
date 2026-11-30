#include "ui/MprisService.hpp"

#include <algorithm>

#ifdef AUDCALC_HAS_DBUS

#include <QDBusConnection>
#include <QDBusMessage>

#include "core/QueueManager.hpp"
#include "engine/PlaybackController.hpp"

namespace audcalc {

// ---- adaptors ---------------------------------------------------------------

MprisRootAdaptor::MprisRootAdaptor(MprisService* service)
    : QDBusAbstractAdaptor(service)
    , m_service(service)
{
}

void MprisRootAdaptor::Raise() { emit m_service->raiseRequested(); }
void MprisRootAdaptor::Quit() { emit m_service->quitRequested(); }

MprisPlayerAdaptor::MprisPlayerAdaptor(MprisService* service)
    : QDBusAbstractAdaptor(service)
    , m_service(service)
{
}

QString MprisPlayerAdaptor::playbackStatus() const { return m_service->playbackStatus(); }
QVariantMap MprisPlayerAdaptor::metadata() const { return m_service->metadata(); }
double MprisPlayerAdaptor::volume() const { return m_service->volume(); }
void MprisPlayerAdaptor::setVolume(double value) { m_service->setVolume(value); }
qlonglong MprisPlayerAdaptor::position() const { return m_service->positionUs(); }
bool MprisPlayerAdaptor::canGoNext() const { return m_service->canGoNext(); }
bool MprisPlayerAdaptor::canGoPrevious() const { return m_service->canGoPrevious(); }

void MprisPlayerAdaptor::Next() { m_service->next(); }
void MprisPlayerAdaptor::Previous() { m_service->previous(); }
void MprisPlayerAdaptor::Pause() { m_service->pause(); }
void MprisPlayerAdaptor::PlayPause() { m_service->playPause(); }
void MprisPlayerAdaptor::Stop() { m_service->stop(); }
void MprisPlayerAdaptor::Play() { m_service->play(); }

void MprisPlayerAdaptor::Seek(qlonglong offset)
{
    const qlonglong target = std::max<qlonglong>(0, m_service->positionUs() + offset);
    m_service->seekRelativeUs(offset);
    emit Seeked(target);
}

void MprisPlayerAdaptor::SetPosition(const QDBusObjectPath& trackId, qlonglong position)
{
    Q_UNUSED(trackId)
    m_service->setPositionUs(position);
    emit Seeked(position);
}

void MprisPlayerAdaptor::OpenUri(const QString& uri)
{
    Q_UNUSED(uri)   // opening arbitrary URIs from other applications is not supported
}

// ---- service ------------------------------------------------------------------

MprisService::MprisService(PlaybackController* playback, QueueManager* queue, QObject* parent)
    : QObject(parent)
    , m_playback(playback)
    , m_queue(queue)
{
    new MprisRootAdaptor(this);
    new MprisPlayerAdaptor(this);

    QDBusConnection bus = QDBusConnection::sessionBus();
    if (!bus.isConnected()) {
        qWarning("audcalc: no D-Bus session bus; MPRIS is disabled");
        return;
    }
    if (!bus.registerService(QStringLiteral("org.mpris.MediaPlayer2.audcalc"))) {
        qWarning("audcalc: could not register org.mpris.MediaPlayer2.audcalc");
        return;
    }
    m_registered = bus.registerObject(QStringLiteral("/org/mpris/MediaPlayer2"), this,
                                      QDBusConnection::ExportAdaptors);

    connect(m_playback, &PlaybackController::trackStarted, this, [this](const Track&) { refreshStatus(true); });
    connect(m_playback, &PlaybackController::loadingChanged, this, [this](bool) { refreshStatus(false); });
    connect(m_playback, &PlaybackController::pausedChanged, this, [this](bool) { refreshStatus(false); });
    connect(m_playback, &PlaybackController::stopped, this, [this]() { refreshStatus(false); });
    connect(m_playback, &PlaybackController::volumeChanged, this, [this](int) {
        QVariantMap changed;
        changed.insert(QStringLiteral("Volume"), volume());
        notifyPlayer(changed);
    });
}

QString MprisService::computeStatus() const
{
    if (!m_playback->hasCurrent()) {
        return QStringLiteral("Stopped");
    }
    if (m_playback->isLoading()) {
        return QStringLiteral("Playing");
    }
    if (!m_playback->engine()->hasFile()) {
        return QStringLiteral("Stopped");
    }
    return m_playback->isPaused() ? QStringLiteral("Paused") : QStringLiteral("Playing");
}

void MprisService::refreshStatus(bool trackChanged)
{
    QVariantMap changed;
    const QString status = computeStatus();
    if (status != m_status) {
        m_status = status;
        changed.insert(QStringLiteral("PlaybackStatus"), status);
    }
    if (trackChanged) {
        ++m_trackSerial;
        changed.insert(QStringLiteral("Metadata"), metadata());
        changed.insert(QStringLiteral("CanGoNext"), canGoNext());
        changed.insert(QStringLiteral("CanGoPrevious"), canGoPrevious());
    }
    if (!changed.isEmpty()) {
        notifyPlayer(changed);
    }
}

void MprisService::notifyPlayer(const QVariantMap& changed)
{
    if (!m_registered) {
        return;
    }
    QDBusMessage signal = QDBusMessage::createSignal(QStringLiteral("/org/mpris/MediaPlayer2"),
                                                     QStringLiteral("org.freedesktop.DBus.Properties"),
                                                     QStringLiteral("PropertiesChanged"));
    signal << QStringLiteral("org.mpris.MediaPlayer2.Player") << changed << QStringList();
    QDBusConnection::sessionBus().send(signal);
}

QVariantMap MprisService::metadata() const
{
    QVariantMap m;
    if (!m_playback->hasCurrent()) {
        m.insert(QStringLiteral("mpris:trackid"),
                 QVariant::fromValue(QDBusObjectPath(QStringLiteral("/org/mpris/MediaPlayer2/TrackList/NoTrack"))));
        return m;
    }
    const Track& t = m_playback->currentTrack();
    m.insert(QStringLiteral("mpris:trackid"),
             QVariant::fromValue(QDBusObjectPath(QStringLiteral("/org/mpris/MediaPlayer2/Track/%1").arg(m_trackSerial))));
    m.insert(QStringLiteral("mpris:length"), static_cast<qlonglong>(m_playback->durationMs()) * 1000);
    if (!t.coverUrl.isEmpty()) {
        m.insert(QStringLiteral("mpris:artUrl"), t.coverUrl.toString());
    }
    m.insert(QStringLiteral("xesam:title"), t.title);
    m.insert(QStringLiteral("xesam:artist"), QStringList{t.artist});
    m.insert(QStringLiteral("xesam:album"), t.album);
    m.insert(QStringLiteral("xesam:url"), t.webUrl.toString());
    return m;
}

double MprisService::volume() const { return static_cast<double>(m_playback->volume()) / 100.0; }

void MprisService::setVolume(double value)
{
    m_playback->setVolume(qRound(std::clamp(value, 0.0, 1.0) * 100.0));
}

qlonglong MprisService::positionUs() const
{
    return static_cast<qlonglong>(m_playback->positionMs()) * 1000;
}

bool MprisService::canGoNext() const { return !m_queue->isEmpty(); }
bool MprisService::canGoPrevious() const { return !m_queue->isEmpty(); }

void MprisService::play()
{
    if (!m_playback->hasCurrent() || !m_playback->engine()->hasFile() || m_playback->isPaused()) {
        m_playback->togglePlayPause();
    }
}

void MprisService::pause()
{
    if (m_playback->hasCurrent() && m_playback->engine()->hasFile() && !m_playback->isPaused()) {
        m_playback->togglePlayPause();
    }
}

void MprisService::playPause() { m_playback->togglePlayPause(); }
void MprisService::stop() { m_playback->stop(); }
void MprisService::next() { m_playback->next(); }
void MprisService::previous() { m_playback->previous(); }

void MprisService::seekRelativeUs(qlonglong offsetUs)
{
    m_playback->seekTo(std::max<qint64>(0, m_playback->positionMs() + offsetUs / 1000));
}

void MprisService::setPositionUs(qlonglong positionUs)
{
    m_playback->seekTo(std::max<qint64>(0, positionUs / 1000));
}

} // namespace audcalc

#endif // AUDCALC_HAS_DBUS
