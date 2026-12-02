#pragma once

#include <QUrl>
#include <QWidget>

#include "core/Track.hpp"

class QLabel;
class QMouseEvent;
class QPushButton;
class QSlider;
class QToolButton;

namespace audcalc {

class DownloadButton;

// Bottom transport bar: cover, title/artist/source, previous / play-pause /
// next, seek slider with elapsed and total time, Audio/Video toggle, volume.
class PlayerBar : public QWidget {
    Q_OBJECT

public:
    explicit PlayerBar(QWidget* parent = nullptr);

    void setTrack(const Track& track);
    void clearTrack();
    void setSourceInfo(const QString& info);
    void setPosition(qint64 ms);
    void setDuration(qint64 ms);
    void setPaused(bool paused);
    void setLoading(bool loading);
    void setVideoMode(bool video);
    void setVideoAvailable(bool available);
    void setVolume(int percent);
    void showDownloadQueued();

protected:
    void mousePressEvent(QMouseEvent* event) override;

signals:
    void previousClicked();
    void playPauseClicked();
    void nextClicked();
    void seekRequested(qint64 ms);
    void volumeChanged(int percent);
    void videoModeToggled(bool video);
    void nowPlayingRequested();
    void downloadRequested(const QString& formatKey);   // download the current track

private:
    void updateCover();
    void updateModeButton();
    void updatePlayIcon();

    QLabel*      m_cover = nullptr;
    QLabel*      m_title = nullptr;
    QLabel*      m_subtitle = nullptr;
    QLabel*      m_info = nullptr;
    QLabel*      m_elapsed = nullptr;
    QLabel*      m_total = nullptr;
    QToolButton* m_prev = nullptr;
    QToolButton* m_play = nullptr;
    QToolButton* m_next = nullptr;
    DownloadButton* m_download = nullptr;
    QSlider*     m_seek = nullptr;
    QSlider*     m_volume = nullptr;
    QPushButton* m_modeButton = nullptr;

    QUrl m_coverUrl;
    bool m_paused = true;
    bool m_videoMode = false;
    bool m_videoAvailable = true;
    bool m_loading = false;
    bool m_seeking = false;
    bool m_updatingVolume = false;
};

} // namespace audcalc
