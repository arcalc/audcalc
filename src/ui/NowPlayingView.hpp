#pragma once

#include <QList>
#include <QPointer>
#include <QUrl>
#include <QWidget>

#include "core/Track.hpp"
#include "engine/MpvEngine.hpp"

class QLabel;
class QListWidget;
class QPushButton;
class QStackedLayout;

namespace audcalc {

class DownloadButton;
class MpvVideoWidget;
class VisualizerWidget;
class YtDlpEngine;

// Shows the libmpv video surface in Video mode, and artwork, metadata,
// A-B loop controls, synced/plain lyrics panel, and an animated visualizer in Audio mode.
class NowPlayingView : public QWidget {
    Q_OBJECT

public:
    explicit NowPlayingView(MpvEngine* engine, YtDlpEngine* ytdlp = nullptr, QWidget* parent = nullptr);

    void setTrack(const Track& track);
    void clearTrack();
    void setSourceInfo(const QString& info);
    void setPlaying(bool playing);
    void setVideoMode(bool video);
    void setVideoAvailable(bool available);
    void toggleLyrics();
    void showDownloadQueued();

signals:
    void downloadRequested(const QString& formatKey);

private:
    struct LyricLine {
        qint64  timeMs = -1;
        QString text;
    };

    void updateMode();
    void ensureVideoWidget();
    void updateCover();
    void updateLoopLabel(qint64 aMs, qint64 bMs);
    void fetchLyrics();
    void displayLyricsText(const QString& raw);
    void syncLyricPosition(qint64 posMs);
    void applyLyricsFontSize(int pt);

    QPointer<MpvEngine>   m_engine;
    QPointer<YtDlpEngine> m_ytdlp;
    QStackedLayout*   m_stack = nullptr;
    QWidget*          m_audioPage = nullptr;
    MpvVideoWidget*   m_video = nullptr;
    VisualizerWidget* m_visualizer = nullptr;
    QLabel*           m_cover = nullptr;
    QLabel*           m_title = nullptr;
    QLabel*           m_artist = nullptr;
    QLabel*           m_album = nullptr;
    QLabel*           m_source = nullptr;
    QLabel*           m_note = nullptr;
    DownloadButton*   m_download = nullptr;

    QPushButton*      m_loopAButton = nullptr;
    QPushButton*      m_loopBButton = nullptr;
    QPushButton*      m_loopClearButton = nullptr;
    QLabel*           m_loopLabel = nullptr;

    QPushButton*      m_lyricsToggle = nullptr;
    QPushButton*      m_lyricsFetch = nullptr;
    QPushButton*      m_lyricsSmaller = nullptr;
    QPushButton*      m_lyricsLarger = nullptr;
    QWidget*          m_lyricsPanel = nullptr;
    QListWidget*      m_lyricsList = nullptr;

    QList<LyricLine>  m_lyricLines;
    int               m_activeLyricRow = -1;
    Track   m_currentTrack;
    QUrl    m_coverUrl;
    quint64 m_lyricsJob = 0;
    bool    m_videoMode = false;
    bool    m_videoAvailable = true;
};

} // namespace audcalc
