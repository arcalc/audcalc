#include "ui/LibraryView.hpp"

#include <utility>

#include <QComboBox>
#include <QHBoxLayout>
#include <QInputDialog>
#include <QLabel>
#include <QLineEdit>
#include <QMessageBox>
#include <QPushButton>
#include <QTreeWidget>
#include <QVBoxLayout>

#include <algorithm>
#include <functional>

#include "core/DatabaseManager.hpp"
#include "core/Translator.hpp"
#include "ui/UiUtils.hpp"

namespace audcalc {

LibraryView::LibraryView(Mode mode, QWidget* parent)
    : QWidget(parent)
    , m_mode(mode)
{
    auto* root = new QVBoxLayout(this);
    root->setContentsMargins(16, 16, 16, 12);
    root->setSpacing(10);

    auto* title = new QLabel(mode == Mode::Playlists ? QStringLiteral("Playlists") : QStringLiteral("History"), this);
    title->setObjectName(QStringLiteral("pageTitle"));
    root->addWidget(title);

    if (mode == Mode::Playlists) {
        auto* row = new QHBoxLayout;
        m_playlistCombo = new QComboBox(this);
        m_playlistCombo->setMinimumWidth(260);
        m_newButton = new QPushButton(QStringLiteral("New"), this);
        m_renameButton = new QPushButton(QStringLiteral("Rename"), this);
        m_deleteButton = new QPushButton(QStringLiteral("Delete"), this);
        row->addWidget(m_playlistCombo);
        row->addWidget(m_newButton);
        row->addWidget(m_renameButton);
        row->addWidget(m_deleteButton);
        row->addStretch(1);
        root->addLayout(row);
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
    m_removeButton = new QPushButton(mode == Mode::Playlists ? QStringLiteral("Remove from playlist")
                                                              : QStringLiteral("Clear history"), this);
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
        if (t.isValid()) {
            emit playNowRequested(t);
        }
    });
    connect(m_tree, &QTreeWidget::itemSelectionChanged, this, [this]() { updateButtons(); });
    connect(m_playButton, &QPushButton::clicked, this, [this]() {
        const QList<Track> t = selectedOrAll();
        if (!t.isEmpty()) {
            emit playAllRequested(t);
        }
    });
    connect(m_queueButton, &QPushButton::clicked, this, [this]() {
        const QList<Track> t = selectedOrAll();
        if (!t.isEmpty()) {
            emit addToQueueRequested(t);
        }
    });
    connect(m_removeButton, &QPushButton::clicked, this, [this]() {
        if (m_mode == Mode::Playlists) {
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
    }

    refresh();
}

void LibraryView::refresh()
{
    if (m_mode == Mode::Playlists) {
        reloadPlaylists();
    } else {
        loadTracks();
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
        m_playlistCombo->addItem(QStringLiteral("%1 (%2)").arg(row.name).arg(row.trackCount),
                                 QVariant::fromValue<qlonglong>(row.id));
        m_playlistCombo->setItemData(m_playlistCombo->count() - 1, row.name, Qt::UserRole + 1);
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
    QList<Track> tracks;
    if (m_mode == Mode::Playlists) {
        const qint64 id = currentPlaylistId();
        if (id > 0) {
            tracks = DatabaseManager::instance().playlistTracks(id);
        }
        m_status->setText(id > 0 ? i18n("%1 track(s)").arg(tracks.size())
                                 : i18n("No playlists yet. Create one with New, or use \"Save to playlist\" in search."));
    } else {
        tracks = DatabaseManager::instance().history(300);
        m_status->setText(tracks.isEmpty() ? i18n("Nothing played yet.")
                                           : i18n("%1 recently played track(s)").arg(tracks.size()));
    }

    m_tree->setUpdatesEnabled(false);
    m_tree->clear();
    for (const Track& t : tracks) {
        ui::addTrackItem(m_tree, t);
    }
    m_tree->setUpdatesEnabled(true);
    updateButtons();
}

QList<Track> LibraryView::selectedOrAll() const
{
    QList<Track> sel = ui::selectedTracks(m_tree);
    if (sel.isEmpty()) {
        sel = ui::allTracks(m_tree);
    }
    return sel;
}

void LibraryView::updateButtons()
{
    const bool hasTracks = m_tree->topLevelItemCount() > 0;
    if (m_downloadPlaylistButton) {
        m_downloadPlaylistButton->setEnabled(hasTracks);
    }
    m_playButton->setEnabled(hasTracks);
    m_queueButton->setEnabled(hasTracks);
    if (m_mode == Mode::Playlists) {
        const bool hasPlaylist = currentPlaylistId() > 0;
        m_renameButton->setEnabled(hasPlaylist);
        m_deleteButton->setEnabled(hasPlaylist);
        m_removeButton->setEnabled(!m_tree->selectedItems().isEmpty());
    } else {
        m_removeButton->setEnabled(hasTracks);
    }
}

void LibraryView::createPlaylist()
{
    bool ok = false;
    const QString name = QInputDialog::getText(this, i18n("New playlist"), i18n("Name:"),
                                               QLineEdit::Normal, QString(), &ok).trimmed();
    if (!ok || name.isEmpty()) {
        return;
    }
    const qint64 id = DatabaseManager::instance().createPlaylist(name);
    reloadPlaylists();
    const int index = m_playlistCombo->findData(QVariant::fromValue<qlonglong>(id));
    if (index >= 0) {
        m_playlistCombo->setCurrentIndex(index);
    }
}

void LibraryView::renamePlaylist()
{
    const qint64 id = currentPlaylistId();
    if (id <= 0) {
        return;
    }
    bool ok = false;
    const QString name = QInputDialog::getText(this, i18n("Rename playlist"), i18n("Name:"),
                                               QLineEdit::Normal, QString(), &ok).trimmed();
    if (!ok || name.isEmpty()) {
        return;
    }
    DatabaseManager::instance().renamePlaylist(id, name);
    reloadPlaylists();
}

void LibraryView::deletePlaylist()
{
    const qint64 id = currentPlaylistId();
    if (id <= 0) {
        return;
    }
    const auto answer = QMessageBox::question(this, i18n("Delete playlist"),
                                              i18n("Delete this playlist? The tracks themselves are not affected."));
    if (answer != QMessageBox::Yes) {
        return;
    }
    DatabaseManager::instance().deletePlaylist(id);
    reloadPlaylists();
}

void LibraryView::removeSelected()
{
    const qint64 id = currentPlaylistId();
    if (id <= 0) {
        return;
    }
    QList<int> rows;
    const QList<QTreeWidgetItem*> items = m_tree->selectedItems();
    for (const QTreeWidgetItem* item : items) {
        rows.append(m_tree->indexOfTopLevelItem(const_cast<QTreeWidgetItem*>(item)));
    }
    std::sort(rows.begin(), rows.end(), std::greater<int>());
    for (const int row : std::as_const(rows)) {
        DatabaseManager::instance().removeTrackFromPlaylist(id, row);
    }
    reloadPlaylists();
}

void LibraryView::clearHistory()
{
    const auto answer = QMessageBox::question(this, i18n("Clear history"),
                                              i18n("Remove all entries from the listening history?"));
    if (answer != QMessageBox::Yes) {
        return;
    }
    DatabaseManager::instance().clearHistory();
    loadTracks();
}

} // namespace audcalc
