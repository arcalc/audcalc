#pragma once

#include <QPointer>
#include <QUrl>
#include <QWidget>

#include "core/Track.hpp"
#include "engine/MpvEngine.hpp"

class QLabel;
class QStackedLayout;

namespace audcalc {

class DownloadButton;
class MpvVideoWidget;
class VisualizerWidget;

// Shows the libmpv video surface in Video mode, and artwork, metadata and an
// animated visualizer in Audio mode.
class NowPlayingView : public QWidget {
    Q_OBJECT

public:
    explicit NowPlayingView(MpvEngine* engine, QWidget* parent = nullptr);

    void setTrack(const Track& track);
    void clearTrack();
    void setSourceInfo(const QString& info);
    void setPlaying(bool playing);
    void setVideoMode(bool video);
    void setVideoAvailable(bool available);
    void showDownloadQueued();

signals:
    void downloadRequested(const QString& formatKey);   // download the current track

private:
    void updateMode();
    void ensureVideoWidget();
    void updateCover();

    QPointer<MpvEngine> m_engine;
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

    QUrl m_coverUrl;
    bool m_videoMode = false;
    bool m_videoAvailable = true;
};

} // namespace audcalc
