#pragma once

// MPRIS2 media controller (org.mpris.MediaPlayer2.audcalc). Linux only.
#ifdef AUDCALC_HAS_DBUS

#include <QDBusAbstractAdaptor>
#include <QDBusObjectPath>
#include <QObject>
#include <QStringList>
#include <QVariantMap>

namespace audcalc {

class PlaybackController;
class QueueManager;
class MprisService;

class MprisRootAdaptor : public QDBusAbstractAdaptor {
    Q_OBJECT
    Q_CLASSINFO("D-Bus Interface", "org.mpris.MediaPlayer2")
    Q_PROPERTY(bool CanQuit READ canQuit)
    Q_PROPERTY(bool CanRaise READ canRaise)
    Q_PROPERTY(bool HasTrackList READ hasTrackList)
    Q_PROPERTY(QString Identity READ identity)
    Q_PROPERTY(QString DesktopEntry READ desktopEntry)
    Q_PROPERTY(QStringList SupportedUriSchemes READ supportedUriSchemes)
    Q_PROPERTY(QStringList SupportedMimeTypes READ supportedMimeTypes)

public:
    explicit MprisRootAdaptor(MprisService* service);

    bool canQuit() const { return true; }
    bool canRaise() const { return true; }
    bool hasTrackList() const { return false; }
    QString identity() const { return QStringLiteral("audcalc"); }
    QString desktopEntry() const { return QStringLiteral("audcalc"); }
    QStringList supportedUriSchemes() const { return {QStringLiteral("http"), QStringLiteral("https")}; }
    QStringList supportedMimeTypes() const { return {}; }

public slots:
    void Raise();
    void Quit();

private:
    MprisService* m_service;
};

class MprisPlayerAdaptor : public QDBusAbstractAdaptor {
    Q_OBJECT
    Q_CLASSINFO("D-Bus Interface", "org.mpris.MediaPlayer2.Player")
    Q_PROPERTY(QString PlaybackStatus READ playbackStatus)
    Q_PROPERTY(QVariantMap Metadata READ metadata)
    Q_PROPERTY(double Volume READ volume WRITE setVolume)
    Q_PROPERTY(qlonglong Position READ position)
    Q_PROPERTY(double Rate READ rate)
    Q_PROPERTY(double MinimumRate READ rate)
    Q_PROPERTY(double MaximumRate READ rate)
    Q_PROPERTY(bool CanGoNext READ canGoNext)
    Q_PROPERTY(bool CanGoPrevious READ canGoPrevious)
    Q_PROPERTY(bool CanPlay READ canAlways)
    Q_PROPERTY(bool CanPause READ canAlways)
    Q_PROPERTY(bool CanSeek READ canAlways)
    Q_PROPERTY(bool CanControl READ canAlways)

public:
    explicit MprisPlayerAdaptor(MprisService* service);

    QString playbackStatus() const;
    QVariantMap metadata() const;
    double volume() const;
    void setVolume(double value);
    qlonglong position() const;
    double rate() const { return 1.0; }
    bool canGoNext() const;
    bool canGoPrevious() const;
    bool canAlways() const { return true; }

public slots:
    void Next();
    void Previous();
    void Pause();
    void PlayPause();
    void Stop();
    void Play();
    void Seek(qlonglong offset);
    void SetPosition(const QDBusObjectPath& trackId, qlonglong position);
    void OpenUri(const QString& uri);

signals:
    void Seeked(qlonglong position);

private:
    MprisService* m_service;
};

class MprisService : public QObject {
    Q_OBJECT

public:
    MprisService(PlaybackController* playback, QueueManager* queue, QObject* parent = nullptr);

    bool isRegistered() const { return m_registered; }

    QString playbackStatus() const { return m_status; }
    QVariantMap metadata() const;
    double volume() const;
    void setVolume(double value);
    qlonglong positionUs() const;
    bool canGoNext() const;
    bool canGoPrevious() const;

    void play();
    void pause();
    void playPause();
    void stop();
    void next();
    void previous();
    void seekRelativeUs(qlonglong offsetUs);
    void setPositionUs(qlonglong positionUs);

signals:
    void raiseRequested();
    void quitRequested();

private:
    QString computeStatus() const;
    void refreshStatus(bool trackChanged);
    void notifyPlayer(const QVariantMap& changed);

    PlaybackController* m_playback;
    QueueManager*       m_queue;
    QString             m_status = QStringLiteral("Stopped");
    qlonglong           m_trackSerial = 0;
    bool                m_registered = false;
};

} // namespace audcalc

#endif // AUDCALC_HAS_DBUS
