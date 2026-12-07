#pragma once

#include <QUrl>
#include <QWidget>

#include "core/Track.hpp"

class QComboBox;
class QLabel;
class QMouseEvent;
class QPushButton;
class QSlider;
class QToolButton;

namespace audcalc {

class DownloadButton;

// Bottom transport bar: cover, title/artist/source, favorite, previous /
// play-pause / next, seek slider, speed, EQ, sleep timer, mini-player, Audio/Video, volume.
class PlayerBar : public QWidget {
    Q_OBJECT

public:
    explicit PlayerBar(QWidget* parent = nullptr);

    void setTrack(const Track& track);
    void clearTrack();
    void setSourceInfo(const QString& info);
    void setLocalOffline(bool offline);
    void setFavorite(bool favorite);
    void setPosition(qint64 ms);
    void setDuration(qint64 ms);
    void setLive(bool live);
    void setPaused(bool paused);
    void setLoading(bool loading);
    void setVideoMode(bool video);
    void setVideoAvailable(bool available);
    void setVolume(int percent);
    void setMuted(bool muted);
    void setSpeed(double speed);
    void setSleepStatus(const QString& text);
    void setMiniPlayerMode(bool mini);
    void showDownloadQueued();

protected:
    void mousePressEvent(QMouseEvent* event) override;

signals:
    void previousClicked();
    void playPauseClicked();
    void nextClicked();
    void seekRequested(qint64 ms);
    void volumeChanged(int percent);
    void muteToggled();
    void speedChanged(double speed);
    void favoriteToggled(bool favorite);
    void equalizerRequested();
    void sleepTimerRequested(int minutes);
    void sleepEndOfTrackRequested();
    void sleepCancelRequested();
    void miniPlayerToggled(bool mini);
    void videoModeToggled(bool video);
    void nowPlayingRequested();
    void downloadRequested(const QString& formatKey);

private:
    void updateCover();
    void updateModeButton();
    void updatePlayIcon();
    void updateFavoriteIcon();

    QLabel*      m_cover = nullptr;
    QLabel*      m_title = nullptr;
    QLabel*      m_subtitle = nullptr;
    QLabel*      m_info = nullptr;
    QLabel*      m_offlineBadge = nullptr;
    QLabel*      m_elapsed = nullptr;
    QLabel*      m_total = nullptr;
    QToolButton* m_favButton = nullptr;
    QToolButton* m_prev = nullptr;
    QToolButton* m_play = nullptr;
    QToolButton* m_next = nullptr;
    DownloadButton* m_download = nullptr;
    QSlider*     m_seek = nullptr;
    QSlider*     m_volume = nullptr;
    QToolButton* m_muteButton = nullptr;
    QComboBox*   m_speedCombo = nullptr;
    QToolButton* m_eqButton = nullptr;
    QToolButton* m_sleepButton = nullptr;
    QToolButton* m_miniButton = nullptr;
    QPushButton* m_modeButton = nullptr;

    QUrl m_coverUrl;
    bool m_paused = true;
    bool m_muted = false;
    bool m_favorite = false;
    bool m_videoMode = false;
    bool m_videoAvailable = true;
    bool m_loading = false;
    bool m_live = false;
    bool m_seeking = false;
    bool m_updatingVolume = false;
    bool m_updatingSpeed = false;
    bool m_miniMode = false;
};

} // namespace audcalc
