#include "ui/MainWindow.hpp"

#include <QApplication>
#include <QCheckBox>
#include <QComboBox>
#include <QCloseEvent>
#include <QDialog>
#include <QFrame>
#include <QHBoxLayout>
#include <QIcon>
#include <QInputDialog>
#include <QKeySequence>
#include <QKeyEvent>
#include <QLineEdit>
#include <QMenu>
#include <QMessageBox>
#include <QLabel>
#include <QListWidget>
#include <QPushButton>
#include <QShortcut>
#include <QSignalBlocker>
#include <QStackedWidget>
#include <QSystemTrayIcon>
#include <QStatusBar>
#include <QTimer>
#include <QVBoxLayout>

#include "core/ConfigManager.hpp"
#include "core/ThemeManager.h"
#include "core/DatabaseManager.hpp"
#include "core/DownloadManager.hpp"
#include "core/ToolsManager.hpp"
#include "core/UpdateChecker.hpp"
#include "core/Translator.hpp"
#include "core/QueueManager.hpp"
#include "engine/PlaybackController.hpp"
#include "providers/SearchAggregator.hpp"
#include "ui/DownloadsView.hpp"
#include "ui/EqualizerDialog.hpp"
#include "providers/QuranAudioProvider.hpp"
#include "providers/SuggestionsManager.hpp"
#include "ui/HomeView.hpp"
#include "ui/LibraryView.hpp"
#include "ui/QuranAudioView.hpp"
#include "ui/NowPlayingView.hpp"
#include "ui/MergePlaylistsDialog.hpp"
#include "ui/Notice.hpp"
#include "ui/PlayerBar.hpp"
#include "ui/PlaylistDownloadDialog.hpp"
#include "ui/QueuePanel.hpp"
#include "ui/SearchView.hpp"
#include "ui/SettingsDialog.hpp"

#ifdef AUDCALC_HAS_DBUS
#include "ui/MprisService.hpp"
#endif

namespace audcalc {

namespace {
// Sidebar rows.
constexpr int kRowHome = 0;
constexpr int kRowQuran = 1;
constexpr int kRowSearch = 2;
constexpr int kRowNowPlaying = 3;
constexpr int kRowQueue = 4;
constexpr int kRowPlaylists = 5;
constexpr int kRowFavorites = 6;
constexpr int kRowHistory = 7;
constexpr int kRowDownloads = 8;
constexpr int kRowPaste = 9;
constexpr int kRowMerge = 10;
}

MainWindow::MainWindow(QWidget* parent)
    : QMainWindow(parent)
{
    setWindowTitle(QStringLiteral("audcalc"));
    setWindowIcon(QIcon(QStringLiteral(":/icons/audcalc.svg")));
    resize(1320, 820);

    DatabaseManager& db = DatabaseManager::instance();
    db.open();
    db.purgeExpiredStreams();

    m_aggregator = new SearchAggregator(this);
    m_queue = new QueueManager(this);
    m_playback = new PlaybackController(m_queue, m_aggregator, this);
    m_downloads = new DownloadManager(m_aggregator, this);
    m_tools = new ToolsManager(this);
    m_updates = new UpdateChecker(this);
    m_suggestions = new SuggestionsManager(this);
    m_quranProvider = new QuranAudioProvider(this);

    buildUi();
    buildTrayIcon();
    setupShortcuts();
    connectSignals();
    qApp->installEventFilter(this);

    m_sleepTimer.setInterval(1000);
    connect(&m_sleepTimer, &QTimer::timeout, this, [this]() { onSleepTick(); });

    m_queue->restore();
    Translator::instance().retranslate(this);   // stored language (English by default)

    // Offer to install missing tools shortly after startup (can be switched off in the dialog).
    QTimer::singleShot(500, this, [this]() { m_suggestions->syncAll(); });
    QTimer::singleShot(1500, this, [this]() {
        if (ConfigManager::instance().dependencyCheck()) {
            checkDependencies(false);
        }
    });
    m_playerBar->setVolume(m_playback->volume());
    m_playerBar->setVideoMode(m_playback->videoMode());
    m_nowPlaying->setVideoMode(m_playback->videoMode());

#ifdef AUDCALC_HAS_DBUS
    m_mpris = new MprisService(m_playback, m_queue, this);
    connect(m_mpris, &MprisService::raiseRequested, this, [this]() {
        show();
        raise();
        activateWindow();
    });
    connect(m_mpris, &MprisService::quitRequested, this, [this]() { close(); });
#endif

    if (!m_playback->engine()->isValid()) {
        statusBar()->showMessage(i18n("libmpv could not start: ") + m_playback->engine()->lastError());
    }
}

void MainWindow::buildUi()
{
    auto* central = new QWidget(this);
    auto* outer = new QVBoxLayout(central);
    outer->setContentsMargins(0, 0, 0, 0);
    outer->setSpacing(0);

    // Top bar with quick theme switcher and language switcher.
    m_topBar = new QWidget(central);
    auto* topBar = m_topBar;
    topBar->setObjectName(QStringLiteral("topBar"));
    auto* topLayout = new QHBoxLayout(topBar);
    topLayout->setContentsMargins(12, 6, 12, 6);
    topLayout->setSpacing(8);
    topLayout->addStretch(1);

    auto* themeLabel = new QLabel(QStringLiteral("Theme:"), topBar);
    themeLabel->setObjectName(QStringLiteral("statusLabel"));
    m_themeCombo = new QComboBox(topBar);
    m_themeCombo->setObjectName(QStringLiteral("themeQuickCombo"));
    m_themeCombo->setToolTip(QStringLiteral("Switch application theme"));
    populateThemeSwitcher();
    topLayout->addWidget(themeLabel);
    topLayout->addWidget(m_themeCombo);

    m_langButton = new QPushButton(topBar);
    m_langButton->setObjectName(QStringLiteral("languageButton"));
    m_langButton->setCursor(Qt::PointingHandCursor);
    m_langButton->setToolTip(QStringLiteral("Switch language / تبديل اللغة"));
    m_langButton->setAccessibleName(QStringLiteral("Language / اللغة"));
    topLayout->addWidget(m_langButton);
    outer->addWidget(topBar);

    // First-launch responsibility notice (dismissed once, kept in Settings and the status bar).
    m_noticeBanner = new QFrame(central);
    m_noticeBanner->setObjectName(QStringLiteral("noticeBanner"));
    auto* bannerLayout = new QHBoxLayout(m_noticeBanner);
    bannerLayout->setContentsMargins(14, 8, 14, 8);
    auto* bannerText = new QLabel(responsibilityNotice(), m_noticeBanner);
    bannerText->setObjectName(QStringLiteral("noticeText"));
    bannerText->setLayoutDirection(Qt::RightToLeft);
    bannerText->setAlignment(Qt::AlignCenter);
    bannerText->setWordWrap(true);
    auto* acceptButton = new QPushButton(QStringLiteral("I understand"), m_noticeBanner);
    bannerLayout->addWidget(bannerText, 1);
    bannerLayout->addWidget(acceptButton);
    m_noticeBanner->setVisible(!ConfigManager::instance().noticeAccepted());
    connect(acceptButton, &QPushButton::clicked, this, [this]() {
        ConfigManager::instance().setNoticeAccepted(true);
        ConfigManager::instance().save();
        m_noticeBanner->hide();
    });
    outer->addWidget(m_noticeBanner);

    auto* body = new QHBoxLayout;
    body->setSpacing(0);

    // Sidebar.
    m_sidebar = new QWidget(central);
    auto* sidebar = m_sidebar;
    sidebar->setObjectName(QStringLiteral("sidebarWrap"));
    sidebar->setFixedWidth(214);
    auto* sideLayout = new QVBoxLayout(sidebar);
    sideLayout->setContentsMargins(12, 16, 12, 12);
    sideLayout->setSpacing(8);

    auto* brand = new QLabel(QStringLiteral("audcalc"), sidebar);
    brand->setObjectName(QStringLiteral("brand"));
    sideLayout->addWidget(brand);

    m_nav = new QListWidget(sidebar);
    m_nav->setObjectName(QStringLiteral("sidebar"));
    m_nav->setFrameShape(QFrame::NoFrame);
    m_nav->setFocusPolicy(Qt::NoFocus);
    m_nav->addItem(QStringLiteral("Home"));
    m_nav->addItem(QStringLiteral("Holy Quran"));
    m_nav->addItem(QStringLiteral("Search"));
    m_nav->addItem(QStringLiteral("Now Playing"));
    m_nav->addItem(QStringLiteral("Queue"));
    m_nav->addItem(QStringLiteral("Playlists"));
    m_nav->addItem(QStringLiteral("Favorites"));
    m_nav->addItem(QStringLiteral("History"));
    m_nav->addItem(QStringLiteral("Downloads"));
    m_nav->addItem(QStringLiteral("Paste URL"));
    m_nav->addItem(QStringLiteral("Merge Playlists"));
    m_nav->setCurrentRow(kRowHome);
    sideLayout->addWidget(m_nav, 1);

    m_themeButton = new QPushButton(sidebar);
    m_settingsButton = new QPushButton(QStringLiteral("Settings..."), sidebar);
    sideLayout->addWidget(m_themeButton);
    sideLayout->addWidget(m_settingsButton);
    body->addWidget(sidebar);

    // Central pages.
    m_pages = new QStackedWidget(central);
    m_homeView = new HomeView(m_suggestions, m_quranProvider, m_pages);
    m_quranView = new QuranAudioView(m_quranProvider, m_pages);
    m_search = new SearchView(m_aggregator, m_pages);
    m_nowPlaying = new NowPlayingView(m_playback->engine(), m_aggregator->ytDlp(), m_pages);
    m_playlistsView = new LibraryView(LibraryView::Mode::Playlists, m_aggregator, m_pages);
    m_favoritesView = new LibraryView(LibraryView::Mode::Favorites, m_aggregator, m_pages);
    m_historyView = new LibraryView(LibraryView::Mode::History, m_aggregator, m_pages);
    m_downloadsView = new DownloadsView(m_downloads, m_pages);
    m_pages->addWidget(m_homeView);
    m_pages->addWidget(m_quranView);
    m_pages->addWidget(m_search);
    m_pages->addWidget(m_nowPlaying);
    m_pages->addWidget(m_playlistsView);
    m_pages->addWidget(m_favoritesView);
    m_pages->addWidget(m_historyView);
    m_pages->addWidget(m_downloadsView);
    body->addWidget(m_pages, 1);

    // Queue on the right.
    m_queuePanel = new QueuePanel(m_queue, central);
    m_queuePanel->setFixedWidth(340);
    body->addWidget(m_queuePanel);

    outer->addLayout(body, 1);

    m_playerBar = new PlayerBar(central);
    outer->addWidget(m_playerBar);
    setCentralWidget(central);

    // The responsibility notice stays visible in the status bar.
    auto* noticeStatus = new QLabel(responsibilityNotice(), this);
    noticeStatus->setObjectName(QStringLiteral("noticeStatus"));
    noticeStatus->setLayoutDirection(Qt::RightToLeft);
    statusBar()->addPermanentWidget(noticeStatus);

    updateLanguageButton();
    updateThemeButton();
}

void MainWindow::connectSignals()
{
    // Sidebar and buttons.
    connect(m_homeView, &HomeView::playTrackRequested, m_playback, &PlaybackController::playFromContext);
    connect(m_homeView, &HomeView::downloadRequested, this, &MainWindow::queueDownload);
    connect(m_homeView, &HomeView::navigateToHistory, this, [this]() { m_nav->setCurrentRow(kRowHistory); });
    connect(m_homeView, &HomeView::navigateToQuran, this, [this]() { m_nav->setCurrentRow(kRowQuran); });
    connect(m_homeView, &HomeView::navigateToSearch, this, [this]() { m_nav->setCurrentRow(kRowSearch); });

    connect(m_quranView, &QuranAudioView::playFromContextRequested, m_playback, &PlaybackController::playFromContext);
    connect(m_quranView, &QuranAudioView::downloadRequested, this, &MainWindow::queueDownload);
    connect(m_quranView, &QuranAudioView::downloadPlaylistRequested, this, &MainWindow::downloadPlaylist);

    connect(m_nav, &QListWidget::currentRowChanged, this, [this](int row) { onNavRow(row); });
    connect(m_themeButton, &QPushButton::clicked, this, [this]() {
        ThemeManager::instance().cycleTheme();
    });
    connect(m_themeCombo, &QComboBox::currentIndexChanged, this, [this](int index) {
        if (index < 0) {
            return;
        }
        const QString id = m_themeCombo->itemData(index).toString();
        if (!id.isEmpty() && id != ThemeManager::instance().currentThemeId()) {
            ThemeManager::instance().applyTheme(id, true);
        }
    });
    connect(m_settingsButton, &QPushButton::clicked, this, [this]() { openSettings(); });
    connect(&ThemeManager::instance(), &ThemeManager::themeChanged, this,
            [this](const ThemeDefinition& theme) {
                const QSignalBlocker blocker(m_themeCombo);
                const int idx = m_themeCombo->findData(theme.id);
                if (idx >= 0) {
                    m_themeCombo->setCurrentIndex(idx);
                }
                updateThemeButton();
            });
    connect(&ThemeManager::instance(), &ThemeManager::themesReloaded, this,
            [this]() { populateThemeSwitcher(); });

    // Search, playlists, favorites, history, downloads -> context playback & explicit queue.
    connect(m_search, &SearchView::playFromContextRequested, m_playback, &PlaybackController::playFromContext);
    connect(m_search, &SearchView::playNextRequested, m_playback, &PlaybackController::playNextInQueue);
    connect(m_search, &SearchView::addToQueueRequested, m_queue, &QueueManager::addMany);
    connect(m_search, &SearchView::saveToPlaylistRequested, this, &MainWindow::saveToPlaylist);
    connect(m_search, &SearchView::downloadRequested, this, &MainWindow::queueDownload);
    connect(m_search, &SearchView::downloadPlaylistRequested, this, &MainWindow::downloadPlaylist);
    connect(m_playlistsView, &LibraryView::downloadPlaylistRequested, this, &MainWindow::downloadPlaylist);

    for (LibraryView* view : {m_playlistsView, m_favoritesView, m_historyView}) {
        connect(view, &LibraryView::playFromContextRequested, m_playback, &PlaybackController::playFromContext);
        connect(view, &LibraryView::playNextRequested, m_playback, &PlaybackController::playNextInQueue);
        connect(view, &LibraryView::addToQueueRequested, m_queue, &QueueManager::addMany);
        connect(view, &LibraryView::saveToPlaylistRequested, this, &MainWindow::saveToPlaylist);
        connect(view, &LibraryView::downloadRequested, this, &MainWindow::queueDownload);
        connect(view, &LibraryView::searchArtistRequested, this, [this](const QString& artist) {
            m_nav->setCurrentRow(kRowSearch);
            m_search->searchQuery(artist);
        });
    }

    connect(m_downloadsView, &DownloadsView::playFromContextRequested, m_playback, &PlaybackController::playFromContext);
    connect(m_downloadsView, &DownloadsView::playNextRequested, m_playback, &PlaybackController::playNextInQueue);
    connect(m_downloadsView, &DownloadsView::addToQueueRequested, m_queue, &QueueManager::addMany);
    connect(m_downloadsView, &DownloadsView::saveToPlaylistRequested, this, &MainWindow::saveToPlaylist);
    connect(m_downloadsView, &DownloadsView::downloadRequested, this, &MainWindow::queueDownload);
    connect(m_downloadsView, &DownloadsView::searchArtistRequested, this, [this](const QString& artist) {
        m_nav->setCurrentRow(kRowSearch);
        m_search->searchQuery(artist);
    });

    connect(m_queuePanel, &QueuePanel::playNextRequested, m_playback, &PlaybackController::playNextInQueue);
    connect(m_queuePanel, &QueuePanel::addToQueueRequested, m_queue, &QueueManager::addMany);
    connect(m_queuePanel, &QueuePanel::saveToPlaylistRequested, this, &MainWindow::saveToPlaylist);
    connect(m_queuePanel, &QueuePanel::downloadRequested, this, &MainWindow::queueDownload);
    connect(m_queuePanel, &QueuePanel::searchArtistRequested, this, [this](const QString& artist) {
        m_nav->setCurrentRow(kRowSearch);
        m_search->searchQuery(artist);
    });
    connect(m_playerBar, &PlayerBar::downloadRequested, this, &MainWindow::downloadCurrent);
    connect(m_nowPlaying, &NowPlayingView::downloadRequested, this, &MainWindow::downloadCurrent);
    connect(m_langButton, &QPushButton::clicked, this, [this]() { toggleLanguage(); });
    connect(m_tools, &ToolsManager::installProgress, this, [this](const QString& id, int percent, const QString& message) {
        const ToolsManager::Tool* t = m_tools->tool(id);
        statusBar()->showMessage(QStringLiteral("%1: %2 %3%").arg(t ? t->name : id, message).arg(percent));
    });
    connect(m_tools, &ToolsManager::installFinished, this, [this](const QString& id, bool ok, const QString& message) {
        const ToolsManager::Tool* t = m_tools->tool(id);
        const QString name = t ? t->name : id;
        statusBar()->showMessage(ok ? i18n("Installed %1.").arg(name)
                                    : i18n("Could not install %1: %2").arg(name, message), 12000);
    });
    connect(m_tools, &ToolsManager::archInstallFinished, this, [this](bool ok, const QString& output) {
        statusBar()->showMessage(ok ? i18n("System packages installed.")
                                    : i18n("Installing system packages failed: %1").arg(output), 15000);
    });
    connect(&Translator::instance(), &Translator::languageChanged, this, [this]() { retranslateAll(); });
    connect(m_downloads, &DownloadManager::blockedMessage, this,
            [this](const QString& msg) { statusBar()->showMessage(msg, 10000); });
    connect(m_downloads, &DownloadManager::finished, this, [this](int id, bool ok) {
        const DownloadManager::Item* it = m_downloads->item(id);
        if (!it) {
            return;
        }
        statusBar()->showMessage(ok ? i18n("Finished downloading \"%1\".").arg(it->track.title)
                                    : i18n("Download failed for \"%1\": %2").arg(it->track.title, it->error),
                                 ok ? 8000 : 15000);
    });



    connect(m_queuePanel, &QueuePanel::playIndexRequested, m_playback, &PlaybackController::playIndex);

    // Ctrl+Shift+V toggles between audio-only and video.
    auto* modeShortcut = new QShortcut(QKeySequence(QStringLiteral("Ctrl+Shift+V")), this);
    connect(modeShortcut, &QShortcut::activated, this,
            [this]() { m_playback->setVideoMode(!m_playback->videoMode()); });

    // Player bar -> playback.
    connect(m_playerBar, &PlayerBar::previousClicked, m_playback, &PlaybackController::previous);
    connect(m_playerBar, &PlayerBar::playPauseClicked, m_playback, &PlaybackController::togglePlayPause);
    connect(m_playerBar, &PlayerBar::nextClicked, m_playback, &PlaybackController::next);
    connect(m_playerBar, &PlayerBar::seekRequested, m_playback, &PlaybackController::seekTo);
    connect(m_playerBar, &PlayerBar::volumeChanged, m_playback, &PlaybackController::setVolume);
    connect(m_playerBar, &PlayerBar::videoModeToggled, m_playback, &PlaybackController::setVideoMode);
    connect(m_playerBar, &PlayerBar::nowPlayingRequested, this, [this]() { m_nav->setCurrentRow(kRowNowPlaying); });
    connect(m_playerBar, &PlayerBar::muteToggled, m_playback, &PlaybackController::toggleMute);
    connect(m_playerBar, &PlayerBar::speedChanged, m_playback, &PlaybackController::setSpeed);
    connect(m_playerBar, &PlayerBar::equalizerRequested, this, [this]() { openEqualizer(); });
    connect(m_playerBar, &PlayerBar::miniPlayerToggled, this, &MainWindow::setMiniPlayerMode);
    connect(m_playerBar, &PlayerBar::sleepTimerRequested, this, &MainWindow::startSleepTimer);
    connect(m_playerBar, &PlayerBar::sleepEndOfTrackRequested, this, &MainWindow::startSleepEndOfTrack);
    connect(m_playerBar, &PlayerBar::sleepCancelRequested, this, &MainWindow::cancelSleepTimer);
    connect(m_playerBar, &PlayerBar::favoriteToggled, this, [this](bool fav) {
        if (m_playback->hasCurrent()) {
            DatabaseManager::instance().setFavorite(m_playback->currentTrack(), fav);
        }
    });
    connect(&DatabaseManager::instance(), &DatabaseManager::favoritesChanged, this, [this]() {
        if (m_playback->hasCurrent()) {
            m_playerBar->setFavorite(DatabaseManager::instance().isFavorite(m_playback->currentTrack().uid()));
        }
    });
    connect(m_playback, &PlaybackController::mutedChanged, m_playerBar, &PlayerBar::setMuted);
    connect(m_playback, &PlaybackController::speedChanged, m_playerBar, &PlayerBar::setSpeed);
    connect(m_playback, &PlaybackController::localOfflineChanged, m_playerBar, &PlayerBar::setLocalOffline);
    connect(m_playback, &PlaybackController::liveChanged, m_playerBar, &PlayerBar::setLive);
    connect(m_playback, &PlaybackController::contextTrackChanged, this, [this](const Track& track, int) {
        const QString uid = track.uid();
        m_search->highlightPlayingUid(uid);
        m_playlistsView->highlightPlayingUid(uid);
        m_favoritesView->highlightPlayingUid(uid);
        m_historyView->highlightPlayingUid(uid);
    });
    connect(m_playback->engine(), &MpvEngine::finished, this, [this]() {
        if (m_sleepEndOfTrack) {
            m_sleepEndOfTrack = false;
            m_playerBar->setSleepStatus(QString());
            QTimer::singleShot(50, this, [this]() { m_playback->stop(); });
        }
    });

    // Playback -> views.
    connect(m_playback, &PlaybackController::trackStarted, this, [this](const Track& track) {
        m_playerBar->setTrack(track);
        m_playerBar->setFavorite(DatabaseManager::instance().isFavorite(track.uid()));
        m_playerBar->setPaused(false);
        m_nowPlaying->setTrack(track);
        m_nowPlaying->setPlaying(true);
        if (m_playback->videoMode() && track.hasVideo) {
            m_nav->setCurrentRow(kRowNowPlaying);
        }
    });
    connect(m_playback, &PlaybackController::loadingChanged, m_playerBar, &PlayerBar::setLoading);
    connect(m_playback, &PlaybackController::pausedChanged, this, [this](bool paused) {
        m_playerBar->setPaused(paused);
        m_nowPlaying->setPlaying(!paused);
    });
    connect(m_playback, &PlaybackController::positionChanged, m_playerBar, &PlayerBar::setPosition);
    connect(m_playback, &PlaybackController::durationChanged, m_playerBar, &PlayerBar::setDuration);
    connect(m_playback, &PlaybackController::volumeChanged, m_playerBar, &PlayerBar::setVolume);
    connect(m_playback, &PlaybackController::videoModeChanged, this, [this](bool video) {
        m_playerBar->setVideoMode(video);
        m_nowPlaying->setVideoMode(video);
        if (video) {
            m_nav->setCurrentRow(kRowNowPlaying);   // the video surface must be visible to render
        }
    });
    connect(m_playback, &PlaybackController::videoAvailabilityChanged, this, [this](bool available) {
        m_playerBar->setVideoAvailable(available);
        m_nowPlaying->setVideoAvailable(available);
    });
    connect(m_playback, &PlaybackController::sourceInfoChanged, this, [this](const QString& info) {
        m_playerBar->setSourceInfo(info);
        m_nowPlaying->setSourceInfo(info);
    });
    connect(m_playback, &PlaybackController::errorMessage, this,
            [this](const QString& message) { statusBar()->showMessage(message, 12000); });
    connect(m_playback, &PlaybackController::stopped, this, [this]() {
        m_playerBar->setPaused(true);
        m_nowPlaying->setPlaying(false);
    });
}

void MainWindow::onNavRow(int row)
{
    switch (row) {
    case kRowHome:
        m_homeView->refresh();
        showPage(m_homeView, row);
        break;
    case kRowQuran:
        showPage(m_quranView, row);
        break;
    case kRowSearch:
        showPage(m_search, row);
        m_search->focusSearch();
        break;
    case kRowNowPlaying:
        showPage(m_nowPlaying, row);
        break;
    case kRowQueue:
        m_queuePanel->setVisible(!m_queuePanel->isVisible());
        restoreNavRow();
        break;
    case kRowPlaylists:
        m_playlistsView->refresh();
        showPage(m_playlistsView, row);
        break;
    case kRowFavorites:
        m_favoritesView->refresh();
        showPage(m_favoritesView, row);
        break;
    case kRowHistory:
        m_historyView->refresh();
        showPage(m_historyView, row);
        break;
    case kRowDownloads:
        showPage(m_downloadsView, row);
        break;
    case kRowPaste:
        restoreNavRow();
        m_search->showPasteLinkDialog();
        break;
    case kRowMerge:
        restoreNavRow();
        openMergeDialog();
        break;
    default:
        break;
    }
}

void MainWindow::showPage(QWidget* page, int navRow)
{
    m_pages->setCurrentWidget(page);
    m_lastPageRow = navRow;
}

void MainWindow::restoreNavRow()
{
    const QSignalBlocker blocker(m_nav);
    m_nav->setCurrentRow(m_lastPageRow);
}

void MainWindow::populateThemeSwitcher()
{
    const QSignalBlocker blocker(m_themeCombo);
    m_themeCombo->clear();
    const ThemeManager& tm = ThemeManager::instance();
    for (const ThemeDefinition& t : tm.themes()) {
        m_themeCombo->addItem(ThemeManager::createSwatchIcon(t, 28, 14), t.name, t.id);
    }
    const int idx = m_themeCombo->findData(tm.currentThemeId());
    if (idx >= 0) {
        m_themeCombo->setCurrentIndex(idx);
    }
}

void MainWindow::updateThemeButton()
{
    const ThemeDefinition current = ThemeManager::instance().currentTheme();
    m_themeButton->setText(i18n("Next theme (%1)").arg(current.name));
    m_themeButton->setToolTip(i18n("Cycle through built-in and custom themes"));
}

void MainWindow::openSettings()
{
    SettingsDialog dialog(m_tools, m_updates, this);
    connect(&dialog, &SettingsDialog::checkDependenciesRequested, this, [this]() { checkDependencies(true); });
    connect(&dialog, &SettingsDialog::equalizerRequested, this, [this]() { openEqualizer(); });
    dialog.exec();
}

void MainWindow::saveToPlaylist(const QList<Track>& tracks)
{
    if (tracks.isEmpty()) {
        return;
    }
    DatabaseManager& db = DatabaseManager::instance();
    const QList<PlaylistRow> rows = db.playlists();

    QStringList names;
    for (const PlaylistRow& row : rows) {
        names.append(row.name);
    }
    const QString newLabel = i18n("New playlist...");
    names.append(newLabel);

    bool ok = false;
    const QString choice = QInputDialog::getItem(this, i18n("Save to playlist"),
                                                 i18n("Playlist:"), names, 0, false, &ok);
    if (!ok) {
        return;
    }

    qint64 playlistId = 0;
    QString playlistName = choice;
    const int chosenIndex = names.indexOf(choice);
    if (chosenIndex >= 0 && chosenIndex < rows.size()) {
        playlistId = rows.at(chosenIndex).id;
    } else {
        const QString name = QInputDialog::getText(this, i18n("New playlist"), i18n("Name:"),
                                                   QLineEdit::Normal, QString(), &ok).trimmed();
        if (!ok || name.isEmpty()) {
            return;
        }
        playlistId = db.createPlaylist(name);
        playlistName = name;
    }
    if (playlistId <= 0 || !db.addTracksToPlaylist(playlistId, tracks)) {
        statusBar()->showMessage(i18n("Could not save to the playlist."), 8000);
        return;
    }
    statusBar()->showMessage(i18n("Saved %1 track(s) to \"%2\".").arg(tracks.size()).arg(playlistName), 8000);
    m_playlistsView->refresh();
}

void MainWindow::queueDownload(const Track& track, const QString& formatKey)
{
    if (m_downloads->enqueue(track, formatKey) > 0) {
        statusBar()->showMessage(i18n("Queued \"%1\" for download.").arg(track.title), 6000);
    }
}

void MainWindow::downloadCurrent(const QString& formatKey)
{
    if (!m_playback->hasCurrent()) {
        statusBar()->showMessage(i18n("Nothing is playing."), 5000);
        return;
    }
    // The active track is queued directly from its URL; nothing is searched again.
    const Track track = m_playback->currentTrack();
    queueDownload(track, formatKey);
    m_playerBar->showDownloadQueued();
    m_nowPlaying->showDownloadQueued();
}

void MainWindow::downloadPlaylist(const QString& title, const QList<Track>& tracks)
{
    if (tracks.isEmpty()) {
        return;
    }
    PlaylistDownloadDialog dialog(title, tracks, this);
    if (dialog.exec() != QDialog::Accepted) {
        return;
    }
    const QList<Track> selected = dialog.selectedTracks();
    if (selected.isEmpty()) {
        return;
    }
    m_downloads->enqueuePlaylist(title, selected, dialog.formatKey(), dialog.subfolderName());
    statusBar()->showMessage(i18n("Queued %1 track(s) from \"%2\" for download.").arg(selected.size()).arg(title), 8000);
    m_nav->setCurrentRow(kRowDownloads);
}

void MainWindow::toggleLanguage()
{
    Translator& translator = Translator::instance();
    translator.setLanguage(translator.isArabic() ? QStringLiteral("en") : QStringLiteral("ar"));
}

void MainWindow::updateLanguageButton()
{
    // The button names the language it switches to.
    m_langButton->setText(Translator::instance().isArabic() ? QStringLiteral("English")
                                                            : QString::fromUtf8("العربية"));
}

void MainWindow::retranslateAll()
{
    Translator::instance().retranslate(this);
    updateThemeButton();
    updateLanguageButton();
}

void MainWindow::openMergeDialog()
{
    MergePlaylistsDialog dialog(m_aggregator, this);
    connect(&dialog, &MergePlaylistsDialog::playRequested, m_playback, &PlaybackController::playTracksNow);
    connect(&dialog, &MergePlaylistsDialog::downloadRequested, this, &MainWindow::downloadPlaylist);
    dialog.exec();
}

// Inspects the system and audcalc's own bin folder. Nothing is downloaded or installed
// until the user confirms with OK.
void MainWindow::checkDependencies(bool userInitiated)
{
    connect(m_tools, &ToolsManager::toolsChanged, this, [this, userInitiated]() {
        const QList<ToolsManager::Tool> missing = m_tools->missing();
        QStringList installable;
        QString list;
        for (const ToolsManager::Tool& t : missing) {
            list += QStringLiteral("\n- ") + t.name + (t.required ? QStringLiteral(" (") + i18n("required") + QLatin1Char(')') : QString());
            if (t.installable && t.id != QLatin1String("ffprobe")) {
                installable << t.id;
            }
        }

        if (!missing.isEmpty()) {
            QMessageBox box(QMessageBox::Question, i18n("Missing Tools"),
                            i18n("These tools are missing:") + list + QStringLiteral("\n\n")
                                + i18n("audcalc can download them into its own folder (no administrator rights needed). Download now?"),
                            QMessageBox::Ok | QMessageBox::Cancel, this);
            box.button(QMessageBox::Ok)->setText(i18n("OK"));
            box.button(QMessageBox::Cancel)->setText(i18n("Cancel"));
            auto* dontAsk = new QCheckBox(i18n("Do not ask again at startup"), &box);
            if (!userInitiated) {
                box.setCheckBox(dontAsk);
            } else {
                delete dontAsk;
                dontAsk = nullptr;
            }
            const int answer = box.exec();
            if (dontAsk && dontAsk->isChecked()) {
                ConfigManager::instance().setDependencyCheck(false);
                ConfigManager::instance().save();
            }
            if (answer == QMessageBox::Ok && !installable.isEmpty()) {
                m_tools->installMany(installable);
            }
        } else if (userInitiated) {
            statusBar()->showMessage(i18n("All required tools are installed."), 6000);
        }

        // Arch Linux: offer the missing system packages (mpv, PipeWire's PulseAudio layer, aria2).
        const QStringList packages = (!missing.isEmpty() || userInitiated) ? m_tools->archMissingPackages() : QStringList();
        if (!packages.isEmpty()) {
            QMessageBox box(QMessageBox::Question, i18n("System packages"),
                            i18n("These system packages are missing: %1. Install them with pacman (you will be asked for your password)?")
                                .arg(packages.join(QStringLiteral(", "))),
                            QMessageBox::Ok | QMessageBox::Cancel, this);
            box.button(QMessageBox::Ok)->setText(i18n("OK"));
            box.button(QMessageBox::Cancel)->setText(i18n("Cancel"));
            if (box.exec() == QMessageBox::Ok) {
                m_tools->installArchPackages(packages);
            }
        }
    }, Qt::SingleShotConnection);
    m_tools->refresh();
}

void MainWindow::closeEvent(QCloseEvent* event)
{
    if (!m_quitting && ConfigManager::instance().minimizeToTray() && m_tray && m_tray->isVisible()) {
        hide();
        event->ignore();
        return;
    }
    ConfigManager& cfg = ConfigManager::instance();
    cfg.setVolume(m_playback->volume());
    cfg.save();
    m_queue->save();
    QMainWindow::closeEvent(event);
}


void MainWindow::buildTrayIcon()
{
    if (!QSystemTrayIcon::isSystemTrayAvailable()) {
        return;
    }
    m_tray = new QSystemTrayIcon(QIcon(QStringLiteral(":/icons/audcalc.svg")), this);
    m_tray->setToolTip(QStringLiteral("audcalc"));
    auto* menu = new QMenu(this);
    QAction* showHide = menu->addAction(i18n("Show / Hide"));
    menu->addSeparator();
    QAction* playPause = menu->addAction(i18n("Play / Pause"));
    QAction* nextAct = menu->addAction(i18n("Next"));
    QAction* prevAct = menu->addAction(i18n("Previous"));
    menu->addSeparator();
    QAction* quitAct = menu->addAction(i18n("Quit"));

    connect(showHide, &QAction::triggered, this, [this]() {
        if (isVisible()) {
            hide();
        } else {
            show();
            raise();
            activateWindow();
        }
    });
    connect(playPause, &QAction::triggered, m_playback, &PlaybackController::togglePlayPause);
    connect(nextAct, &QAction::triggered, m_playback, &PlaybackController::next);
    connect(prevAct, &QAction::triggered, m_playback, &PlaybackController::previous);
    connect(quitAct, &QAction::triggered, this, [this]() {
        m_quitting = true;
        close();
    });
    connect(m_tray, &QSystemTrayIcon::activated, this, [this](QSystemTrayIcon::ActivationReason reason) {
        if (reason == QSystemTrayIcon::Trigger || reason == QSystemTrayIcon::DoubleClick) {
            if (isVisible()) {
                hide();
            } else {
                show();
                raise();
                activateWindow();
            }
        }
    });
    m_tray->setContextMenu(menu);
    m_tray->show();
}

void MainWindow::setupShortcuts()
{
    auto* findSc = new QShortcut(QKeySequence(QStringLiteral("Ctrl+F")), this);
    connect(findSc, &QShortcut::activated, this, [this]() {
        if (m_miniMode) {
            setMiniPlayerMode(false);
        }
        m_nav->setCurrentRow(kRowSearch);
        m_search->focusSearch();
    });

    auto* miniSc = new QShortcut(QKeySequence(QStringLiteral("Ctrl+M")), this);
    connect(miniSc, &QShortcut::activated, this, [this]() { setMiniPlayerMode(!m_miniMode); });

    auto* eqSc = new QShortcut(QKeySequence(QStringLiteral("Ctrl+E")), this);
    connect(eqSc, &QShortcut::activated, this, [this]() { openEqualizer(); });

    auto* lyricsSc = new QShortcut(QKeySequence(QStringLiteral("Ctrl+L")), this);
    connect(lyricsSc, &QShortcut::activated, this, [this]() {
        if (m_miniMode) {
            setMiniPlayerMode(false);
        }
        m_nav->setCurrentRow(kRowNowPlaying);
        m_nowPlaying->toggleLyrics();
    });

    auto* queueSc = new QShortcut(QKeySequence(QStringLiteral("Ctrl+Q")), this);
    connect(queueSc, &QShortcut::activated, this, [this]() {
        m_queuePanel->setVisible(!m_queuePanel->isVisible());
    });

    auto* helpSc = new QShortcut(QKeySequence(QStringLiteral("?")), this);
    connect(helpSc, &QShortcut::activated, this, [this]() { showShortcutsDialog(); });
}

bool MainWindow::eventFilter(QObject* watched, QEvent* event)
{
    if (event->type() == QEvent::KeyPress && isActiveWindow()) {
        QWidget* fw = QApplication::focusWidget();
        const bool typing = fw && (qobject_cast<QLineEdit*>(fw) || fw->inherits("QPlainTextEdit") || fw->inherits("QTextEdit"));
        if (!typing) {
            auto* ke = static_cast<QKeyEvent*>(event);
            const Qt::KeyboardModifiers mods = ke->modifiers();
            if (mods == Qt::NoModifier) {
                switch (ke->key()) {
                case Qt::Key_Space:
                    m_playback->togglePlayPause();
                    return true;
                case Qt::Key_Left:
                    m_playback->seekRelative(-5000);
                    return true;
                case Qt::Key_Right:
                    m_playback->seekRelative(5000);
                    return true;
                case Qt::Key_Up:
                    if (!fw || (!fw->inherits("QAbstractItemView") && !fw->inherits("QComboBox"))) {
                        m_playback->setVolume(m_playback->volume() + 5);
                        return true;
                    }
                    break;
                case Qt::Key_Down:
                    if (!fw || (!fw->inherits("QAbstractItemView") && !fw->inherits("QComboBox"))) {
                        m_playback->setVolume(m_playback->volume() - 5);
                        return true;
                    }
                    break;
                case Qt::Key_M:
                    m_playback->toggleMute();
                    return true;
                case Qt::Key_N:
                    m_playback->next();
                    return true;
                case Qt::Key_P:
                    m_playback->previous();
                    return true;
                case Qt::Key_F:
                    if (isFullScreen()) {
                        showNormal();
                    } else {
                        m_nav->setCurrentRow(kRowNowPlaying);
                        showFullScreen();
                    }
                    return true;
                case Qt::Key_Question:
                    showShortcutsDialog();
                    return true;
                default:
                    break;
                }
            } else if (mods == Qt::ShiftModifier) {
                if (ke->key() == Qt::Key_Left) {
                    m_playback->seekRelative(-30000);
                    return true;
                }
                if (ke->key() == Qt::Key_Right) {
                    m_playback->seekRelative(30000);
                    return true;
                }
            }
        }
    }
    return QMainWindow::eventFilter(watched, event);
}

void MainWindow::openEqualizer()
{
    EqualizerDialog dlg(m_playback->engine(), this);
    dlg.exec();
}

void MainWindow::setMiniPlayerMode(bool mini)
{
    if (m_miniMode == mini) {
        return;
    }
    m_miniMode = mini;
    if (mini) {
        m_normalGeometry = geometry();
        m_queueWasVisible = m_queuePanel->isVisible();
        m_topBar->setVisible(false);
        m_noticeBanner->setVisible(false);
        m_sidebar->setVisible(false);
        m_pages->setVisible(false);
        m_queuePanel->setVisible(false);
        statusBar()->setVisible(false);
        m_playerBar->setMiniPlayerMode(true);
        setMinimumSize(460, 100);
        resize(580, 112);
    } else {
        setMinimumSize(0, 0);
        m_topBar->setVisible(true);
        m_noticeBanner->setVisible(!ConfigManager::instance().noticeAccepted());
        m_sidebar->setVisible(true);
        m_pages->setVisible(true);
        m_queuePanel->setVisible(m_queueWasVisible);
        statusBar()->setVisible(true);
        m_playerBar->setMiniPlayerMode(false);
        if (m_normalGeometry.isValid()) {
            setGeometry(m_normalGeometry);
        } else {
            resize(1320, 820);
        }
    }
}

void MainWindow::startSleepTimer(int minutes)
{
    if (minutes <= 0) {
        return;
    }
    m_sleepEndOfTrack = false;
    m_sleepSecondsRemaining = minutes * 60;
    m_sleepSavedVolume = m_playback->volume();
    m_sleepTimer.start();
    onSleepTick();
}

void MainWindow::startSleepEndOfTrack()
{
    m_sleepTimer.stop();
    m_sleepSecondsRemaining = 0;
    m_sleepEndOfTrack = true;
    m_playerBar->setSleepStatus(i18n("Sleep: Track end"));
}

void MainWindow::cancelSleepTimer()
{
    m_sleepTimer.stop();
    m_sleepSecondsRemaining = 0;
    m_sleepEndOfTrack = false;
    if (m_sleepSavedVolume >= 0) {
        m_playback->setVolume(m_sleepSavedVolume);
        m_sleepSavedVolume = -1;
    }
    m_playerBar->setSleepStatus(QString());
}

void MainWindow::onSleepTick()
{
    if (m_sleepSecondsRemaining <= 0) {
        m_sleepTimer.stop();
        m_playback->engine()->pause();
        if (m_sleepSavedVolume >= 0) {
            m_playback->setVolume(m_sleepSavedVolume);
            m_sleepSavedVolume = -1;
        }
        m_playerBar->setSleepStatus(QString());
        statusBar()->showMessage(i18n("Sleep timer finished; playback paused."), 8000);
        return;
    }

    // Smooth 3-second volume fade-out before pausing
    if (m_sleepSecondsRemaining <= 3 && m_sleepSavedVolume > 0) {
        const int faded = qRound(static_cast<double>(m_sleepSavedVolume) * (static_cast<double>(m_sleepSecondsRemaining) / 4.0));
        m_playback->engine()->setVolume(faded);
    }

    const int mins = m_sleepSecondsRemaining / 60;
    const int secs = m_sleepSecondsRemaining % 60;
    m_playerBar->setSleepStatus(QStringLiteral("%1:%2")
                                    .arg(mins)
                                    .arg(secs, 2, 10, QLatin1Char('0')));
    --m_sleepSecondsRemaining;
}


void MainWindow::showShortcutsDialog()
{
    const QString text = i18n(
        "Keyboard Shortcuts:\n\n"
        "Space          Play / Pause\n"
        "Left / Right   Seek -5s / +5s\n"
        "Shift+Left/Rt  Seek -30s / +30s\n"
        "Up / Down      Volume +5% / -5%\n"
        "M              Mute / Unmute\n"
        "N / P          Next / Previous track\n"
        "F              Fullscreen video\n"
        "Ctrl+Shift+V   Toggle Audio / Video mode\n"
        "Ctrl+F         Focus search bar\n"
        "Ctrl+L         Toggle Lyrics panel\n"
        "Ctrl+Q         Toggle Queue sidebar\n"
        "Ctrl+E         Open Graphic Equalizer\n"
        "Ctrl+M         Toggle Mini-Player\n"
        "?              Show this help");
    QMessageBox::information(this, i18n("Keyboard Shortcuts"), text);
}

} // namespace audcalc
