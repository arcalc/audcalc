#pragma once

#include <QByteArray>
#include <QList>
#include <QMainWindow>
#include <QRect>
#include <QString>
#include <QTimer>

#include "core/Track.hpp"

class QCloseEvent;
class QComboBox;
class QFrame;
class QLabel;
class QListWidget;
class QPushButton;
class QStackedWidget;
class QSystemTrayIcon;

namespace audcalc {

class DownloadManager;
class DownloadsView;
class HomeView;
class QuranAudioProvider;
class QuranAudioView;
class SuggestionsManager;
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
// playlists, favorites, history, downloads), the queue panel on the right and
// the player bar below.
class MainWindow : public QMainWindow {
    Q_OBJECT

public:
    explicit MainWindow(QWidget* parent = nullptr);

protected:
    void closeEvent(QCloseEvent* event) override;
    bool eventFilter(QObject* watched, QEvent* event) override;

private:
    void buildUi();
    void buildTrayIcon();
    void setupShortcuts();
    void connectSignals();
    void onNavRow(int row);
    void showPage(QWidget* page, int navRow);
    void restoreNavRow();
    void populateThemeSwitcher();
    void updateThemeButton();
    void openSettings();
    void openEqualizer();
    void showShortcutsDialog();
    void setMiniPlayerMode(bool mini);
    void startSleepTimer(int minutes);
    void startSleepEndOfTrack();
    void cancelSleepTimer();
    void onSleepTick();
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

    QWidget*        m_topBar = nullptr;
    QWidget*        m_sidebar = nullptr;
    QListWidget*    m_nav = nullptr;
    QStackedWidget* m_pages = nullptr;
    SuggestionsManager* m_suggestions = nullptr;
    QuranAudioProvider* m_quranProvider = nullptr;
    HomeView*       m_homeView = nullptr;
    QuranAudioView* m_quranView = nullptr;
    SearchView*     m_search = nullptr;
    NowPlayingView* m_nowPlaying = nullptr;
    LibraryView*    m_playlistsView = nullptr;
    LibraryView*    m_favoritesView = nullptr;
    LibraryView*    m_historyView = nullptr;
    DownloadsView*  m_downloadsView = nullptr;
    QueuePanel*     m_queuePanel = nullptr;
    PlayerBar*      m_playerBar = nullptr;
    QComboBox*      m_themeCombo = nullptr;
    QPushButton*    m_themeButton = nullptr;
    QPushButton*    m_settingsButton = nullptr;
    QPushButton*    m_langButton = nullptr;
    QFrame*         m_noticeBanner = nullptr;
    QSystemTrayIcon* m_tray = nullptr;

    QTimer m_sleepTimer;
    int    m_sleepSecondsRemaining = 0;
    bool   m_sleepEndOfTrack = false;
    int    m_sleepSavedVolume = -1;

    bool   m_miniMode = false;
    bool   m_quitting = false;
    bool   m_queueWasVisible = true;
    QRect  m_normalGeometry;
    int    m_lastPageRow = 0;

#ifdef AUDCALC_HAS_DBUS
    MprisService* m_mpris = nullptr;
#endif
};

} // namespace audcalc
