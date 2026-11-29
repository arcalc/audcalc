#pragma once

#include <QList>
#include <QMainWindow>
#include <QString>

#include "core/Track.hpp"

class QCloseEvent;
class QLabel;
class QListWidget;
class QProgressBar;
class QPushButton;
class QStackedWidget;

namespace audcalc {

class LibraryView;
class NowPlayingView;
class PlaybackController;
class PlayerBar;
class QueueManager;
class QueuePanel;
class SearchAggregator;
class SearchView;
#ifdef AUDCALC_HAS_DBUS
class MprisService;
#endif

// Main window: navigation sidebar, stacked central views (search, now playing,
// playlists, history), the queue panel on the right and the player bar below.
class MainWindow : public QMainWindow {
    Q_OBJECT

public:
    explicit MainWindow(QWidget* parent = nullptr);

protected:
    void closeEvent(QCloseEvent* event) override;

private:
    void buildUi();
    void connectSignals();
    void onNavRow(int row);
    void showPage(QWidget* page, int navRow);
    void restoreNavRow();
    void toggleTheme();
    void updateThemeButton();
    void openSettings();
    void saveToPlaylist(const QList<Track>& tracks);
    void startDownload(const Track& track, const QString& quality);

    SearchAggregator*   m_aggregator = nullptr;
    QueueManager*       m_queue = nullptr;
    PlaybackController* m_playback = nullptr;

    QListWidget*    m_nav = nullptr;
    QStackedWidget* m_pages = nullptr;
    SearchView*     m_search = nullptr;
    NowPlayingView* m_nowPlaying = nullptr;
    LibraryView*    m_playlistsView = nullptr;
    LibraryView*    m_historyView = nullptr;
    QueuePanel*     m_queuePanel = nullptr;
    PlayerBar*      m_playerBar = nullptr;
    QPushButton*    m_themeButton = nullptr;
    QPushButton*    m_settingsButton = nullptr;
    QLabel*         m_statusLabel = nullptr;
    QProgressBar*   m_progress = nullptr;

    int m_lastPageRow = 0;
    int m_activeDownloads = 0;

#ifdef AUDCALC_HAS_DBUS
    MprisService* m_mpris = nullptr;
#endif
};

} // namespace audcalc
