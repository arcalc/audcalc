#pragma once

#include <QByteArray>
#include <QList>
#include <QObject>
#include <QString>

#include <atomic>
#include <vector>

#include <mpv/client.h>

#include "core/StreamInfo.hpp"

namespace audcalc {

// Thin Qt wrapper around libmpv. mpv events are delivered through
// mpv_set_wakeup_callback and forwarded to the GUI thread with a queued
// invocation, so every signal below is emitted on the thread owning the engine.
class MpvEngine : public QObject {
    Q_OBJECT

public:
    explicit MpvEngine(QObject* parent = nullptr);
    ~MpvEngine() override;

    bool isValid() const { return m_mpv != nullptr; }
    mpv_handle* handle() const { return m_mpv; }
    QString lastError() const { return m_lastError; }

    // Loads a stream or local file. In video mode the video URL is used (plus the
    // separate audio URL via audio-files when present); otherwise the audio URL.
    bool load(const StreamInfo& stream, bool wantVideo, qint64 startMs = 0);

    void pause();
    void resume();
    void togglePause();
    void stop();

    void seekAbsolute(qint64 ms);
    void seekRelative(qint64 ms);

    void setVolume(int percent);
    int volume() const { return m_volume; }
    void setMuted(bool muted);
    bool isMuted() const { return m_muted; }

    // Playback speed (0.25 .. 4.0) with pitch correction enabled.
    void setSpeed(double speed);
    double speed() const { return m_speed; }

    // 10-band graphic equalizer (-12..+12 dB) & loudness normalization (loudnorm).
    void setEqualizer(const QList<double>& gainsDb);
    QList<double> eqGains() const { return m_eqGains; }
    void setEqPreamp(double db);
    double eqPreamp() const { return m_eqPreamp; }
    void setLoudnessNormalization(bool enabled);
    bool loudnessNormalization() const { return m_loudnorm; }
    void setSpatialMode(const QString& mode);
    QString spatialMode() const { return m_spatialMode; }

    // A-B loop repeat (-1 means unset).
    void setLoopA(qint64 ms);
    void setLoopB(qint64 ms);
    void clearLoopAB();
    qint64 loopAMs() const { return m_loopAMs; }
    qint64 loopBMs() const { return m_loopBMs; }

    // Switches between audio-only (vid=no) and video without restarting
    // playback. Returns false when the loaded file has no video track, in
    // which case the caller has to reload a video stream at positionMs().
    bool setVideoEnabled(bool enabled);
    bool videoEnabled() const { return m_videoWanted; }

    bool hasFile() const { return m_hasFile; }
    bool isPaused() const { return m_paused; }
    qint64 positionMs() const { return m_positionMs; }
    qint64 durationMs() const { return m_durationMs; }

    // Called by MpvVideoWidget.
    void setRenderContextReady(bool ready);
    void setVideoSurfaceVisible(bool visible);

signals:
    void positionChanged(qint64 ms);
    void durationChanged(qint64 ms);
    void pausedChanged(bool paused);
    void bufferingChanged(bool buffering);
    void fileLoaded();
    void finished();                         // reached the end of the stream
    void errorOccurred(const QString& message);
    void logMessage(const QString& level, const QString& text);   // mpv "warn"/"error"/"fatal" log lines
    void volumeChanged(int percent);
    void mutedChanged(bool muted);
    void speedChanged(double speed);
    void loopABChanged(qint64 aMs, qint64 bMs);
    void aboutToDestroy();

private:
    void scheduleDrain();
    void drainEvents();
    void handleEvent(const mpv_event* event);
    void applyVideoState();
    void applyAudioFilters();
    int runCommandAsync(const std::vector<QByteArray>& args, quint64 userdata = 0);

    mpv_handle*       m_mpv = nullptr;
    std::atomic_bool  m_wakePending{false};
    QString           m_lastError;
    QString           m_lastIssue;   // most recent mpv error log line, attached to playback errors

    bool   m_hasFile = false;
    bool   m_ignoringOldEndFile = false;
    quint64 m_loadSeq = 0;
    bool   m_fileHasVideo = false;
    bool   m_videoWanted = false;
    bool   m_renderReady = false;
    bool   m_surfaceVisible = false;
    bool   m_paused = false;
    bool   m_muted = false;
    int    m_volume = 100;
    double m_speed = 1.0;
    bool   m_loudnorm = false;
    QString m_spatialMode = QStringLiteral("off");
    QList<double> m_eqGains;
    double m_eqPreamp = 0.0;
    qint64 m_loopAMs = -1;
    qint64 m_loopBMs = -1;
    qint64 m_positionMs = 0;
    qint64 m_durationMs = 0;
    qint64 m_lastEmittedPositionMs = -1000;
};

} // namespace audcalc
