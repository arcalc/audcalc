#pragma once

#include <QList>
#include <QMainWindow>
#include <QString>

#include "core/Track.hpp"

class QCloseEvent;
class QComboBox;
class QFrame;
class QLabel;
class QListWidget;
class QPushButton;
class QStackedWidget;

namespace audcalc {

class DownloadManager;
class DownloadsView;
class LibraryView;
class NowPlayingView;
class PlaybackController;
class PlayerBar;
class QueueManager;
class QueuePanel;
class SearchAggregator;
class SearchView;
class ToolsManager;
class UpdateChecker;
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
    void populateThemeSwitcher();
    void updateThemeButton();
    void openSettings();
    void saveToPlaylist(const QList<Track>& tracks);
    void queueDownload(const Track& track, const QString& formatKey);
    void downloadCurrent(const QString& formatKey);
    void downloadPlaylist(const QString& title, const QList<Track>& tracks);
    void toggleLanguage();
    void updateLanguageButton();
    void retranslateAll();
    void checkDependencies(bool userInitiated);
    void openMergeDialog();

    SearchAggregator*   m_aggregator = nullptr;
    QueueManager*       m_queue = nullptr;
    DownloadManager*    m_downloads = nullptr;
    ToolsManager*       m_tools = nullptr;
    UpdateChecker*      m_updates = nullptr;
    PlaybackController* m_playback = nullptr;

    QListWidget*    m_nav = nullptr;
    QStackedWidget* m_pages = nullptr;
    SearchView*     m_search = nullptr;
    NowPlayingView* m_nowPlaying = nullptr;
    LibraryView*    m_playlistsView = nullptr;
    LibraryView*    m_historyView = nullptr;
    DownloadsView*  m_downloadsView = nullptr;
    QueuePanel*     m_queuePanel = nullptr;
    PlayerBar*      m_playerBar = nullptr;
    QComboBox*      m_themeCombo = nullptr;
    QPushButton*    m_themeButton = nullptr;
    QPushButton*    m_settingsButton = nullptr;
    QPushButton*    m_langButton = nullptr;
    QFrame*         m_noticeBanner = nullptr;

    int m_lastPageRow = 0;

#ifdef AUDCALC_HAS_DBUS
    MprisService* m_mpris = nullptr;
#endif
};

} // namespace audcalc
