#include "ui/LibraryView.hpp"

#include <algorithm>
#include <functional>
#include <utility>

#include <QApplication>
#include <QClipboard>
#include <QComboBox>
#include <QFile>
#include <QFileDialog>
#include <QFileInfo>
#include <QFrame>
#include <QHBoxLayout>
#include <QInputDialog>
#include <QJsonArray>
#include <QJsonDocument>
#include <QJsonObject>
#include <QLabel>
#include <QLineEdit>
#include <QMenu>
#include <QMessageBox>
#include <QPushButton>
#include <QRegularExpression>
#include <QTextStream>
#include <QTreeWidget>
#include <QUrl>
#include <QVBoxLayout>

#include "core/ConfigManager.hpp"
#include "core/DatabaseManager.hpp"
#include "core/Translator.hpp"
#include "engine/YtDlpEngine.hpp"
#include "providers/SearchAggregator.hpp"
#include "providers/ContentFilter.hpp"
#include "providers/SpotifyProvider.hpp"
#include "ui/UiUtils.hpp"

namespace audcalc {

LibraryView::LibraryView(Mode mode, SearchAggregator* aggregator, QWidget* parent)
    : QWidget(parent)
    , m_mode(mode)
    , m_aggregator(aggregator)
{
    auto* root = new QVBoxLayout(this);
    root->setContentsMargins(16, 16, 16, 12);
    root->setSpacing(10);

    QString pageTitleText;
    if (mode == Mode::Playlists) {
        pageTitleText = QStringLiteral("Playlists");
    } else if (mode == Mode::Favorites) {
        pageTitleText = QStringLiteral("Favorites");
    } else {
        pageTitleText = QStringLiteral("History");
    }
    auto* title = new QLabel(pageTitleText, this);
    title->setObjectName(QStringLiteral("pageTitle"));
    root->addWidget(title);

    if (mode == Mode::Playlists) {
        auto* row = new QHBoxLayout;
        m_playlistCombo = new QComboBox(this);
        m_playlistCombo->setMinimumWidth(220);
        m_newButton = new QPushButton(QStringLiteral("New"), this);
        m_renameButton = new QPushButton(QStringLiteral("Rename"), this);
        m_deleteButton = new QPushButton(QStringLiteral("Delete"), this);
        m_importButton = new QPushButton(i18n("Import..."), this);
        m_exportButton = new QPushButton(i18n("Export..."), this);

        auto* importMenu = new QMenu(m_importButton);
        QAction* impFile = importMenu->addAction(i18n("Import .m3u8 / .json file..."));
        QAction* impUrl = importMenu->addAction(i18n("Import from Playlist URL..."));
        connect(impFile, &QAction::triggered, this, [this]() { importPlaylistFile(); });
        connect(impUrl, &QAction::triggered, this, [this]() { importPlaylistUrl(); });
        m_importButton->setMenu(importMenu);

        row->addWidget(m_playlistCombo);
        row->addWidget(m_newButton);
        row->addWidget(m_renameButton);
        row->addWidget(m_deleteButton);
        row->addWidget(m_importButton);
        row->addWidget(m_exportButton);
        row->addStretch(1);
        root->addLayout(row);
    }

    if (mode == Mode::History) {
        m_statsCard = new QFrame(this);
        m_statsCard->setObjectName(QStringLiteral("noticeBanner"));
        auto* statsLayout = new QVBoxLayout(m_statsCard);
        statsLayout->setContentsMargins(12, 8, 12, 8);
        auto* statsHeader = new QLabel(i18n("Listening Statistics"), m_statsCard);
        statsHeader->setObjectName(QStringLiteral("sectionLabel"));
        m_statsLabel = new QLabel(m_statsCard);
        m_statsLabel->setObjectName(QStringLiteral("statusLabel"));
        m_statsLabel->setWordWrap(true);
        statsLayout->addWidget(statsHeader);
        statsLayout->addWidget(m_statsLabel);
        root->addWidget(m_statsCard);
    }

    m_status = new QLabel(this);
    m_status->setObjectName(QStringLiteral("statusLabel"));
    root->addWidget(m_status);

    m_tree = ui::createTrackTree(this);
    root->addWidget(m_tree, 1);

    auto* buttons = new QHBoxLayout;
    m_playButton = new QPushButton(QStringLiteral("Play"), this);
    m_playButton->setObjectName(QStringLiteral("primaryButton"));
    m_queueButton = new QPushButton(QStringLiteral("Add to queue"), this);

    QString removeText;
    if (mode == Mode::Playlists) {
        removeText = QStringLiteral("Remove from playlist");
    } else if (mode == Mode::Favorites) {
        removeText = i18n("Remove from Favorites");
    } else {
        removeText = QStringLiteral("Clear history");
    }
    m_removeButton = new QPushButton(removeText, this);
    buttons->addWidget(m_playButton);
    buttons->addWidget(m_queueButton);
    buttons->addWidget(m_removeButton);
    if (mode == Mode::Playlists) {
        m_downloadPlaylistButton = new QPushButton(QStringLiteral("Download Playlist"), this);
        m_downloadPlaylistButton->setObjectName(QStringLiteral("primaryButton"));
        buttons->addWidget(m_downloadPlaylistButton);
        connect(m_downloadPlaylistButton, &QPushButton::clicked, this, [this]() {
            const QList<Track> t = ui::allTracks(m_tree);
            if (!t.isEmpty()) {
                emit downloadPlaylistRequested(m_playlistCombo->currentData(Qt::UserRole + 1).toString(), t);
            }
        });
    }
    buttons->addStretch(1);
    root->addLayout(buttons);

    connect(m_tree, &QTreeWidget::itemDoubleClicked, this, [this](QTreeWidgetItem* item, int) {
        const Track t = ui::trackOf(item);
        const int idx = m_tree->indexOfTopLevelItem(item);
        if (t.isValid()) {
            emit playFromContextRequested(t, m_visibleTracks, idx);
        }
    });
    connect(m_tree, &QTreeWidget::itemSelectionChanged, this, [this]() { updateButtons(); });
    connect(m_tree, &QTreeWidget::customContextMenuRequested, this,
            [this](const QPoint& pos) { showContextMenu(pos); });

    connect(m_playButton, &QPushButton::clicked, this, [this]() {
        const QList<QTreeWidgetItem*> sel = m_tree->selectedItems();
        if (!sel.isEmpty()) {
            const Track t = ui::trackOf(sel.first());
            const int idx = m_tree->indexOfTopLevelItem(sel.first());
            if (t.isValid()) {
                emit playFromContextRequested(t, m_visibleTracks, idx);
                return;
            }
        }
        if (!m_visibleTracks.isEmpty()) {
            emit playFromContextRequested(m_visibleTracks.first(), m_visibleTracks, 0);
        }
    });
    connect(m_queueButton, &QPushButton::clicked, this, [this]() {
        const QList<Track> t = selectedOrAll();
        if (!t.isEmpty()) {
            emit addToQueueRequested(t);
        }
    });
    connect(m_removeButton, &QPushButton::clicked, this, [this]() {
        if (m_mode == Mode::Playlists || m_mode == Mode::Favorites) {
            removeSelected();
        } else {
            clearHistory();
        }
    });

    if (m_mode == Mode::Playlists) {
        connect(m_playlistCombo, &QComboBox::currentIndexChanged, this, [this](int) { loadTracks(); });
        connect(m_newButton, &QPushButton::clicked, this, [this]() { createPlaylist(); });
        connect(m_renameButton, &QPushButton::clicked, this, [this]() { renamePlaylist(); });
        connect(m_deleteButton, &QPushButton::clicked, this, [this]() { deletePlaylist(); });
        connect(m_exportButton, &QPushButton::clicked, this, [this]() { exportPlaylistFile(); });
    }
    if (m_mode == Mode::Favorites) {
        connect(&DatabaseManager::instance(), &DatabaseManager::favoritesChanged, this, [this]() { refresh(); });
    }

    refresh();
}

void LibraryView::refresh()
{
    if (m_mode == Mode::Playlists) {
        reloadPlaylists();
    } else {
        loadTracks();
        if (m_mode == Mode::History) {
            refreshStats();
        }
    }
}

void LibraryView::refreshStats()
{
    if (!m_statsLabel) {
        return;
    }
    const ListeningStats s = DatabaseManager::instance().listeningStats(3);
    const qint64 mins = s.totalDurationMs / 60000;
    const qint64 hrs = mins / 60;
    const QString durText = hrs > 0
        ? i18n("%1h %2m").arg(hrs).arg(mins % 60)
        : i18n("%1m").arg(mins);

    QString topText = i18n("None yet");
    if (!s.topTracks.isEmpty()) {
        const auto& top = s.topTracks.first();
        topText = QStringLiteral("%1 (%2x)").arg(top.first.title).arg(top.second);
    }

    QStringList sources;
    for (auto it = s.bySource.cbegin(); it != s.bySource.cend(); ++it) {
        sources.append(QStringLiteral("%1: %2")
                           .arg(sourceDisplayName(static_cast<Source>(it.key())))
                           .arg(it.value()));
    }
    const QString srcText = sources.isEmpty() ? i18n("None") : sources.join(QStringLiteral(" | "));
    m_statsLabel->setText(
        i18n("Total plays: %1  •  Total listening time: %2  •  Top track: %3\nSources: %4")
            .arg(s.totalPlays)
            .arg(durText, topText, srcText));
}

void LibraryView::highlightPlayingUid(const QString& uid)
{
    m_playingUid = uid;
    for (int i = 0; i < m_tree->topLevelItemCount(); ++i) {
        QTreeWidgetItem* item = m_tree->topLevelItem(i);
        const Track t = ui::trackOf(item);
        QFont f = item->font(0);
        f.setBold(!uid.isEmpty() && t.uid() == uid);
        for (int c = 0; c < m_tree->columnCount(); ++c) {
            item->setFont(c, f);
        }
    }
}

qint64 LibraryView::currentPlaylistId() const
{
    if (!m_playlistCombo || m_playlistCombo->currentIndex() < 0) {
        return 0;
    }
    return m_playlistCombo->currentData().toLongLong();
}

void LibraryView::reloadPlaylists()
{
    const qint64 previous = currentPlaylistId();
    const QList<PlaylistRow> rows = DatabaseManager::instance().playlists();

    m_playlistCombo->blockSignals(true);
    m_playlistCombo->clear();
    int restore = 0;
    for (int i = 0; i < rows.size(); ++i) {
        const PlaylistRow& row = rows.at(i);
        m_playlistCombo->addItem(QStringLiteral("%1 (%2)").arg(row.name).arg(row.trackCount), row.id);
        m_playlistCombo->setItemData(i, row.name, Qt::UserRole + 1);
        if (row.id == previous) {
            restore = i;
        }
    }
    if (!rows.isEmpty()) {
        m_playlistCombo->setCurrentIndex(restore);
    }
    m_playlistCombo->blockSignals(false);
    loadTracks();
}

void LibraryView::loadTracks()
{
    m_tree->clear();
    QList<Track> tracks;
    if (m_mode == Mode::Playlists) {
        const qint64 id = currentPlaylistId();
        if (id > 0) {
            tracks = DatabaseManager::instance().playlistTracks(id);
            m_status->setText(tracks.isEmpty() ? i18n("This playlist is empty.") : i18n("%1 track(s).").arg(tracks.size()));
        } else {
            m_status->setText(i18n("Create a playlist or save tracks from Search."));
        }
    } else if (m_mode == Mode::Favorites) {
        tracks = DatabaseManager::instance().favorites();
        m_status->setText(tracks.isEmpty() ? i18n("No favorites yet. Click the heart icon or right-click a track.")
                                           : i18n("%1 favorite(s).").arg(tracks.size()));
    } else {
        tracks = DatabaseManager::instance().history(200);
        m_status->setText(tracks.isEmpty() ? i18n("No tracks played yet.") : i18n("%1 recently played.").arg(tracks.size()));
    }

    tracks = filter::apply(tracks);
    m_visibleTracks = tracks;
    for (const Track& t : tracks) {
        ui::addTrackItem(m_tree, t);
    }
    highlightPlayingUid(m_playingUid);
    updateButtons();
}

QList<Track> LibraryView::selectedOrAll() const
{
    const QList<Track> selected = ui::selectedTracks(m_tree);
    return selected.isEmpty() ? ui::allTracks(m_tree) : selected;
}

void LibraryView::updateButtons()
{
    const bool hasTracks = m_tree->topLevelItemCount() > 0;
    const bool hasPlaylist = currentPlaylistId() > 0;
    m_playButton->setEnabled(hasTracks);
    m_queueButton->setEnabled(hasTracks);
    if (m_mode == Mode::Playlists) {
        const bool hasSelection = !m_tree->selectedItems().isEmpty();
        m_renameButton->setEnabled(hasPlaylist);
        m_deleteButton->setEnabled(hasPlaylist);
        m_exportButton->setEnabled(hasPlaylist && hasTracks);
        m_removeButton->setEnabled(hasSelection);
        if (m_downloadPlaylistButton) {
            m_downloadPlaylistButton->setEnabled(hasTracks);
        }
    } else if (m_mode == Mode::Favorites) {
        m_removeButton->setEnabled(!m_tree->selectedItems().isEmpty());
    } else {
        m_removeButton->setEnabled(hasTracks);
    }
}

void LibraryView::createPlaylist()
{
    bool ok = false;
    const QString name = QInputDialog::getText(this, i18n("New playlist"), i18n("Playlist name:"),
                                               QLineEdit::Normal, QString(), &ok).trimmed();
    if (!ok || name.isEmpty()) {
        return;
    }
    const qint64 id = DatabaseManager::instance().createPlaylist(name);
    if (id > 0) {
        reloadPlaylists();
        const int idx = m_playlistCombo->findData(id);
        if (idx >= 0) {
            m_playlistCombo->setCurrentIndex(idx);
        }
    }
}

void LibraryView::renamePlaylist()
{
    const qint64 id = currentPlaylistId();
    if (id <= 0) {
        return;
    }
    const QString current = m_playlistCombo->currentData(Qt::UserRole + 1).toString();
    bool ok = false;
    const QString name = QInputDialog::getText(this, i18n("Rename playlist"), i18n("New name:"),
                                               QLineEdit::Normal, current, &ok).trimmed();
    if (ok && !name.isEmpty()) {
        DatabaseManager::instance().renamePlaylist(id, name);
        reloadPlaylists();
    }
}

void LibraryView::deletePlaylist()
{
    const qint64 id = currentPlaylistId();
    if (id <= 0) {
        return;
    }
    const QString name = m_playlistCombo->currentData(Qt::UserRole + 1).toString();
    if (QMessageBox::question(this, i18n("Delete playlist"), i18n("Delete \"%1\"?").arg(name)) != QMessageBox::Yes) {
        return;
    }
    DatabaseManager::instance().deletePlaylist(id);
    reloadPlaylists();
}

void LibraryView::removeSelected()
{
    if (m_mode == Mode::Favorites) {
        const QList<Track> sel = ui::selectedTracks(m_tree);
        for (const Track& t : sel) {
            DatabaseManager::instance().setFavorite(t, false);
        }
        return;
    }
    const qint64 id = currentPlaylistId();
    if (id <= 0) {
        return;
    }
    QList<int> rows;
    for (QTreeWidgetItem* item : m_tree->selectedItems()) {
        rows.append(m_tree->indexOfTopLevelItem(item));
    }
    std::sort(rows.begin(), rows.end(), std::greater<int>());
    for (int row : rows) {
        DatabaseManager::instance().removeTrackFromPlaylist(id, row);
    }
    reloadPlaylists();
}

void LibraryView::clearHistory()
{
    if (QMessageBox::question(this, i18n("Clear history"), i18n("Remove all entries from history?")) != QMessageBox::Yes) {
        return;
    }
    DatabaseManager::instance().clearHistory();
    loadTracks();
    refreshStats();
}

void LibraryView::importPlaylistFile()
{
    const QString path = QFileDialog::getOpenFileName(
        this, i18n("Import Playlist"), QString(),
        i18n("Playlists (*.json *.m3u8 *.m3u);;All files (*)"));
    if (path.isEmpty()) {
        return;
    }
    QFile f(path);
    if (!f.open(QIODevice::ReadOnly)) {
        QMessageBox::warning(this, i18n("Import Playlist"), i18n("Could not open file."));
        return;
    }
    const QByteArray raw = f.readAll();
    QList<Track> imported;
    QString name = QFileInfo(path).completeBaseName();

    if (path.endsWith(QLatin1String(".json"), Qt::CaseInsensitive)) {
        const QJsonDocument doc = QJsonDocument::fromJson(raw);
        if (doc.isObject()) {
            const QJsonObject obj = doc.object();
            if (!obj.value(QStringLiteral("name")).toString().isEmpty()) {
                name = obj.value(QStringLiteral("name")).toString();
            }
            const QJsonArray arr = obj.value(QStringLiteral("tracks")).toArray();
            for (const QJsonValue& v : arr) {
                const Track t = Track::fromJson(v.toObject());
                if (t.isValid()) {
                    imported.append(t);
                }
            }
        } else if (doc.isArray()) {
            for (const QJsonValue& v : doc.array()) {
                const Track t = Track::fromJson(v.toObject());
                if (t.isValid()) {
                    imported.append(t);
                }
            }
        }
    } else {
        const QString text = QString::fromUtf8(raw);
        const QStringList lines = text.split(QLatin1Char('\n'));
        QString pendingTitle;
        for (QString line : lines) {
            line = line.trimmed();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith(QLatin1String("#EXTINF:"))) {
                const qsizetype comma = line.indexOf(QLatin1Char(','));
                if (comma >= 0) {
                    pendingTitle = line.mid(comma + 1).trimmed();
                }
                continue;
            }
            if (line.startsWith(QLatin1Char('#'))) {
                continue;
            }
            Track t;
            t.source = Source::Local;
            t.id = line;
            t.title = pendingTitle.isEmpty() ? QFileInfo(line).completeBaseName() : pendingTitle;
            t.webUrl = line.startsWith(QLatin1String("http")) ? QUrl(line) : QUrl::fromLocalFile(line);
            pendingTitle.clear();
            if (t.isValid()) {
                imported.append(t);
            }
        }
    }

    if (imported.isEmpty()) {
        QMessageBox::information(this, i18n("Import Playlist"), i18n("No tracks found in that file."));
        return;
    }
    const qint64 pid = DatabaseManager::instance().createPlaylist(name);
    if (pid > 0) {
        DatabaseManager::instance().addTracksToPlaylist(pid, imported);
        reloadPlaylists();
        const int idx = m_playlistCombo->findData(pid);
        if (idx >= 0) {
            m_playlistCombo->setCurrentIndex(idx);
        }
    }
}

void LibraryView::importPlaylistUrl()
{
    if (!m_aggregator) {
        return;
    }
    bool ok = false;
    const QString urlText = QInputDialog::getText(
        this, i18n("Import Playlist URL"),
        i18n("Paste a YouTube, YouTube Music, SoundCloud, or Spotify playlist URL:"),
        QLineEdit::Normal, QString(), &ok).trimmed();
    if (!ok || urlText.isEmpty()) {
        return;
    }

    m_status->setText(i18n("Importing playlist from URL..."));
    static const QRegularExpression spRe(QStringLiteral("(?:open\\.spotify\\.com/|spotify:)(album|playlist)[/:]([A-Za-z0-9]+)"));
    const QRegularExpressionMatch spMatch = spRe.match(urlText);
    if (spMatch.hasMatch() && m_aggregator->spotify()) {
        const auto cb = [this](const QString& title, const QList<Track>& rawTracks, const QString& err) {
            const QList<Track> tracks = filter::apply(rawTracks);
            if (!err.isEmpty() || tracks.isEmpty()) {
                if (err.isEmpty() && !rawTracks.isEmpty()) {
                    QMessageBox::warning(this, i18n("Import Playlist"), filter::blockedMessage());
                    loadTracks();
                    return;
                }
                QMessageBox::warning(this, i18n("Import Playlist"), err.isEmpty() ? i18n("No tracks found.") : err);
                loadTracks();
                return;
            }
            const QString name = title.isEmpty() ? i18n("Imported Spotify Playlist") : title;
            const qint64 pid = DatabaseManager::instance().createPlaylist(name);
            if (pid > 0) {
                DatabaseManager::instance().addTracksToPlaylist(pid, tracks);
                reloadPlaylists();
            }
        };
        if (spMatch.captured(1) == QLatin1String("album")) {
            m_aggregator->spotify()->lookupAlbum(spMatch.captured(2), cb);
        } else {
            m_aggregator->spotify()->lookupPlaylist(spMatch.captured(2), cb);
        }
        return;
    }

    m_aggregator->ytDlp()->inspectUrl(QUrl(urlText), [this](const YtDlpEngine::InspectResult& res, const QString& err) {
        const QList<Track> tracks = filter::apply(res.tracks);
        if (!err.isEmpty() || tracks.isEmpty()) {
            if (err.isEmpty() && !res.tracks.isEmpty()) {
                QMessageBox::warning(this, i18n("Import Playlist"), filter::blockedMessage());
                loadTracks();
                return;
            }
            QMessageBox::warning(this, i18n("Import Playlist"), err.isEmpty() ? i18n("No tracks found.") : err);
            loadTracks();
            return;
        }
        const QString name = res.title.isEmpty() ? i18n("Imported Playlist") : res.title;
        const qint64 pid = DatabaseManager::instance().createPlaylist(name);
        if (pid > 0) {
            DatabaseManager::instance().addTracksToPlaylist(pid, tracks);
            reloadPlaylists();
        }
    });
}

void LibraryView::exportPlaylistFile()
{
    const qint64 id = currentPlaylistId();
    if (id <= 0 || m_visibleTracks.isEmpty()) {
        return;
    }
    const QString name = m_playlistCombo->currentData(Qt::UserRole + 1).toString();
    const QString path = QFileDialog::getSaveFileName(
        this, i18n("Export Playlist"), name + QStringLiteral(".m3u8"),
        i18n("M3U8 Playlist (*.m3u8);;JSON Playlist (*.json)"));
    if (path.isEmpty()) {
        return;
    }
    QFile f(path);
    if (!f.open(QIODevice::WriteOnly | QIODevice::Truncate)) {
        QMessageBox::warning(this, i18n("Export Playlist"), i18n("Could not write file."));
        return;
    }
    if (path.endsWith(QLatin1String(".json"), Qt::CaseInsensitive)) {
        Playlist p;
        p.id = QString::number(id);
        p.name = name;
        p.tracks = m_visibleTracks;
        f.write(QJsonDocument(p.toJson()).toJson(QJsonDocument::Indented));
    } else {
        QTextStream out(&f);
        out << "#EXTM3U\n";
        for (const Track& t : std::as_const(m_visibleTracks)) {
            const qint64 secs = t.durationMs > 0 ? t.durationMs / 1000 : -1;
            const QString label = t.artist.isEmpty() ? t.title : (t.artist + QStringLiteral(" - ") + t.title);
            out << "#EXTINF:" << secs << "," << label << "\n";
            out << (t.webUrl.isLocalFile() ? t.webUrl.toLocalFile() : t.webUrl.toString()) << "\n";
        }
    }
}

void LibraryView::showContextMenu(const QPoint& pos)
{
    const QList<Track> sel = ui::selectedTracks(m_tree);
    if (sel.isEmpty()) {
        return;
    }
    const Track& primary = sel.first();
    const bool isFav = DatabaseManager::instance().isFavorite(primary.uid());

    QMenu menu(this);
    QAction* play = menu.addAction(i18n("Play now"));
    QAction* playNext = menu.addAction(i18n("Play next"));
    QAction* queue = menu.addAction(i18n("Add to queue"));
    menu.addSeparator();
    QAction* fav = menu.addAction(isFav ? i18n("Remove from Favorites") : i18n("Add to Favorites"));
    QAction* save = menu.addAction(i18n("Save to playlist..."));
    QAction* download = menu.addAction(i18n("Download Audio / Video"));
    menu.addSeparator();
    QAction* searchArtist = menu.addAction(i18n("Search Same Artist"));
    searchArtist->setEnabled(!primary.artist.isEmpty());
    QAction* copyUrl = menu.addAction(i18n("Copy Track URL"));
    copyUrl->setEnabled(primary.webUrl.isValid());

    QAction* chosen = menu.exec(m_tree->viewport()->mapToGlobal(pos));
    if (!chosen) {
        return;
    }
    if (chosen == play) {
        const int idx = m_tree->indexOfTopLevelItem(m_tree->selectedItems().first());
        emit playFromContextRequested(primary, m_visibleTracks, idx);
    } else if (chosen == playNext) {
        for (qsizetype i = sel.size() - 1; i >= 0; --i) {
            emit playNextRequested(sel.at(i));
        }
    } else if (chosen == queue) {
        emit addToQueueRequested(sel);
    } else if (chosen == fav) {
        for (const Track& t : sel) {
            DatabaseManager::instance().setFavorite(t, !isFav);
        }
    } else if (chosen == save) {
        emit saveToPlaylistRequested(sel);
    } else if (chosen == download) {
        const QString fmt = ConfigManager::instance().downloadFormat();
        for (const Track& t : sel) {
            emit downloadRequested(t, fmt);
        }
    } else if (chosen == searchArtist) {
        emit searchArtistRequested(primary.artist);
    } else if (chosen == copyUrl) {
        if (QClipboard* cb = QApplication::clipboard()) {
            cb->setText(primary.webUrl.toString());
        }
    }
}

} // namespace audcalc
