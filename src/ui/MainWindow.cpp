#include "ui/MainWindow.hpp"

#include <QCloseEvent>
#include <QHBoxLayout>
#include <QIcon>
#include <QInputDialog>
#include <QKeySequence>
#include <QLineEdit>
#include <QLabel>
#include <QListWidget>
#include <QProgressBar>
#include <QPushButton>
#include <QShortcut>
#include <QSignalBlocker>
#include <QStackedWidget>
#include <QStatusBar>
#include <QVBoxLayout>

#include "core/ConfigManager.hpp"
#include "core/DatabaseManager.hpp"
#include "core/QueueManager.hpp"
#include "engine/PlaybackController.hpp"
#include "providers/SearchAggregator.hpp"
#include "ui/LibraryView.hpp"
#include "ui/NowPlayingView.hpp"
#include "ui/PlayerBar.hpp"
#include "ui/QueuePanel.hpp"
#include "ui/SearchView.hpp"
#include "ui/SettingsDialog.hpp"

#ifdef AUDCALC_HAS_DBUS
#include "ui/MprisService.hpp"
#endif

namespace audcalc {

namespace {
// Sidebar rows.
constexpr int kRowSearch = 0;
constexpr int kRowNowPlaying = 1;
constexpr int kRowQueue = 2;
constexpr int kRowPlaylists = 3;
constexpr int kRowHistory = 4;
constexpr int kRowPaste = 5;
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

    buildUi();
    connectSignals();

    m_queue->restore();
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
        statusBar()->showMessage(QStringLiteral("libmpv could not start: ") + m_playback->engine()->lastError());
    }
}

void MainWindow::buildUi()
{
    auto* central = new QWidget(this);
    auto* outer = new QVBoxLayout(central);
    outer->setContentsMargins(0, 0, 0, 0);
    outer->setSpacing(0);

    auto* body = new QHBoxLayout;
    body->setSpacing(0);

    // Sidebar.
    auto* sidebar = new QWidget(central);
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
    m_nav->addItem(QStringLiteral("Search"));
    m_nav->addItem(QStringLiteral("Now Playing"));
    m_nav->addItem(QStringLiteral("Queue"));
    m_nav->addItem(QStringLiteral("Playlists"));
    m_nav->addItem(QStringLiteral("History"));
    m_nav->addItem(QStringLiteral("Paste URL / Downloads"));
    m_nav->setCurrentRow(kRowSearch);
    sideLayout->addWidget(m_nav, 1);

    m_themeButton = new QPushButton(sidebar);
    m_settingsButton = new QPushButton(QStringLiteral("Settings..."), sidebar);
    sideLayout->addWidget(m_themeButton);
    sideLayout->addWidget(m_settingsButton);
    body->addWidget(sidebar);

    // Central pages.
    m_pages = new QStackedWidget(central);
    m_search = new SearchView(m_aggregator, m_pages);
    m_nowPlaying = new NowPlayingView(m_playback->engine(), m_pages);
    m_playlistsView = new LibraryView(LibraryView::Mode::Playlists, m_pages);
    m_historyView = new LibraryView(LibraryView::Mode::History, m_pages);
    m_pages->addWidget(m_search);
    m_pages->addWidget(m_nowPlaying);
    m_pages->addWidget(m_playlistsView);
    m_pages->addWidget(m_historyView);
    body->addWidget(m_pages, 1);

    // Queue on the right.
    m_queuePanel = new QueuePanel(m_queue, central);
    m_queuePanel->setFixedWidth(340);
    body->addWidget(m_queuePanel);

    outer->addLayout(body, 1);

    m_playerBar = new PlayerBar(central);
    outer->addWidget(m_playerBar);
    setCentralWidget(central);

    // Status bar with download progress.
    m_statusLabel = new QLabel(this);
    m_progress = new QProgressBar(this);
    m_progress->setRange(0, 100);
    m_progress->setFixedWidth(180);
    m_progress->setTextVisible(true);
    m_progress->hide();
    statusBar()->addWidget(m_statusLabel, 1);
    statusBar()->addPermanentWidget(m_progress);

    updateThemeButton();
}

void MainWindow::connectSignals()
{
    // Sidebar and buttons.
    connect(m_nav, &QListWidget::currentRowChanged, this, [this](int row) { onNavRow(row); });
    connect(m_themeButton, &QPushButton::clicked, this, [this]() { toggleTheme(); });
    connect(m_settingsButton, &QPushButton::clicked, this, [this]() { openSettings(); });
    connect(&ConfigManager::instance(), &ConfigManager::themeChanged, this,
            [this](const QString&) { updateThemeButton(); });

    // Search, playlists and history -> playback and queue.
    connect(m_search, &SearchView::playNowRequested, m_playback, &PlaybackController::playTrackNow);
    connect(m_search, &SearchView::playAllRequested, m_playback, &PlaybackController::playTracksNow);
    connect(m_search, &SearchView::addToQueueRequested, m_queue, &QueueManager::addMany);
    connect(m_search, &SearchView::saveToPlaylistRequested, this, &MainWindow::saveToPlaylist);
    connect(m_search, &SearchView::downloadRequested, this, &MainWindow::startDownload);

    for (LibraryView* view : {m_playlistsView, m_historyView}) {
        connect(view, &LibraryView::playNowRequested, m_playback, &PlaybackController::playTrackNow);
        connect(view, &LibraryView::playAllRequested, m_playback, &PlaybackController::playTracksNow);
        connect(view, &LibraryView::addToQueueRequested, m_queue, &QueueManager::addMany);
    }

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

    // Playback -> views.
    connect(m_playback, &PlaybackController::trackStarted, this, [this](const Track& track) {
        m_playerBar->setTrack(track);
        m_playerBar->setPaused(false);
        m_nowPlaying->setTrack(track);
        m_nowPlaying->setPlaying(true);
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
    case kRowHistory:
        m_historyView->refresh();
        showPage(m_historyView, row);
        break;
    case kRowPaste:
        restoreNavRow();
        m_search->showPasteLinkDialog();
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

void MainWindow::toggleTheme()
{
    ConfigManager& cfg = ConfigManager::instance();
    cfg.setTheme(cfg.theme() == QLatin1String("dark") ? QStringLiteral("light") : QStringLiteral("dark"));
    cfg.save();
}

void MainWindow::updateThemeButton()
{
    m_themeButton->setText(ConfigManager::instance().theme() == QLatin1String("dark")
                               ? QStringLiteral("Switch to light theme")
                               : QStringLiteral("Switch to dark theme"));
}

void MainWindow::openSettings()
{
    SettingsDialog dialog(this);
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
    const QString newLabel = QStringLiteral("New playlist...");
    names.append(newLabel);

    bool ok = false;
    const QString choice = QInputDialog::getItem(this, QStringLiteral("Save to playlist"),
                                                 QStringLiteral("Playlist:"), names, 0, false, &ok);
    if (!ok) {
        return;
    }

    qint64 playlistId = 0;
    QString playlistName = choice;
    const int chosenIndex = names.indexOf(choice);
    if (chosenIndex >= 0 && chosenIndex < rows.size()) {
        playlistId = rows.at(chosenIndex).id;
    } else {
        const QString name = QInputDialog::getText(this, QStringLiteral("New playlist"), QStringLiteral("Name:"),
                                                   QLineEdit::Normal, QString(), &ok).trimmed();
        if (!ok || name.isEmpty()) {
            return;
        }
        playlistId = db.createPlaylist(name);
        playlistName = name;
    }
    if (playlistId <= 0 || !db.addTracksToPlaylist(playlistId, tracks)) {
        statusBar()->showMessage(QStringLiteral("Could not save to the playlist."), 8000);
        return;
    }
    statusBar()->showMessage(QStringLiteral("Saved %1 track(s) to \"%2\".").arg(tracks.size()).arg(playlistName), 8000);
    m_playlistsView->refresh();
}

void MainWindow::startDownload(const Track& track, const QString& quality)
{
    ++m_activeDownloads;
    m_progress->setValue(0);
    m_progress->show();
    const QString title = track.title;
    m_statusLabel->setText(QStringLiteral("Downloading: %1").arg(title));

    m_aggregator->download(track, quality, ConfigManager::instance().downloadDir(),
        [this, title](int percent, const QString& status) {
            if (percent >= 0) {
                m_progress->setValue(percent);
            }
            m_statusLabel->setText(QStringLiteral("%1: %2").arg(title, status));
        },
        [this, title](const QString& path, const QString& error) {
            --m_activeDownloads;
            if (m_activeDownloads <= 0) {
                m_activeDownloads = 0;
                m_progress->hide();
                m_statusLabel->clear();
            }
            if (error.isEmpty()) {
                statusBar()->showMessage(QStringLiteral("Saved \"%1\" to %2").arg(title, path), 15000);
            } else {
                statusBar()->showMessage(QStringLiteral("Download failed for \"%1\": %2").arg(title, error), 20000);
            }
        });
}

void MainWindow::closeEvent(QCloseEvent* event)
{
    ConfigManager& cfg = ConfigManager::instance();
    cfg.setVolume(m_playback->volume());
    cfg.save();
    m_queue->save();
    QMainWindow::closeEvent(event);
}

} // namespace audcalc
