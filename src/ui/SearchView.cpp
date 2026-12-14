#include "ui/SearchView.hpp"

#include <QApplication>
#include <QButtonGroup>
#include <QClipboard>
#include <QEvent>
#include <QFrame>
#include <QKeyEvent>
#include <QListWidget>
#include <QToolButton>
#include <algorithm>
#include <QComboBox>
#include <QDialog>
#include <QHBoxLayout>
#include <QLabel>
#include <QLineEdit>
#include <QMenu>
#include <QPushButton>
#include <QTreeWidget>
#include <QVBoxLayout>

#include <QRegularExpression>
#include <QSize>

#include <memory>

#include "core/ConfigManager.hpp"
#include "core/DatabaseManager.hpp"
#include "core/Translator.hpp"
#include "providers/ContentFilter.hpp"
#include "providers/SpotifyProvider.hpp"
#include "ui/DownloadButton.hpp"
#include "ui/UiUtils.hpp"

namespace audcalc {

SearchView::SearchView(SearchAggregator* aggregator, QWidget* parent)
    : QWidget(parent)
    , m_aggregator(aggregator)
{
    auto* root = new QVBoxLayout(this);
    root->setContentsMargins(16, 16, 16, 12);
    root->setSpacing(10);

    auto* searchRow = new QHBoxLayout;
    m_input = new QLineEdit(this);
    m_input->setPlaceholderText(QStringLiteral("Search YouTube, Archive.org, Spotify and SoundCloud"));
    m_input->setClearButtonEnabled(true);
    m_input->setMinimumHeight(36);
    m_searchButton = new QPushButton(QStringLiteral("Search"), this);
    m_searchButton->setObjectName(QStringLiteral("primaryButton"));
    m_searchButton->setMinimumHeight(36);
    m_pasteButton = new QPushButton(QStringLiteral("Paste link..."), this);
    m_pasteButton->setMinimumHeight(36);
    m_historyPopup = new QFrame(this, Qt::Popup | Qt::FramelessWindowHint);
    m_historyPopup->setObjectName(QStringLiteral("historyPopup"));
    auto* popLayout = new QVBoxLayout(m_historyPopup);
    popLayout->setContentsMargins(2, 2, 2, 2);
    m_historyList = new QListWidget(m_historyPopup);
    m_historyList->setFocusPolicy(Qt::NoFocus);
    m_historyList->setMaximumHeight(240);
    popLayout->addWidget(m_historyList);
    m_input->installEventFilter(this);

    m_clearHistoryBtn = new QToolButton(this);
    m_clearHistoryBtn->setText(i18n("Clear history"));
    m_clearHistoryBtn->setToolTip(i18n("Clear search history"));
    m_clearHistoryBtn->setMinimumHeight(36);

    searchRow->addWidget(m_input, 1);
    searchRow->addWidget(m_clearHistoryBtn);
    searchRow->addWidget(m_searchButton);
    searchRow->addWidget(m_pasteButton);
    root->addLayout(searchRow);

    auto* chipRow = new QHBoxLayout;
    m_chips = new QButtonGroup(this);
    m_chips->setExclusive(true);
    const QStringList chipNames = {
        QStringLiteral("All Sources"), QStringLiteral("YouTube Music"),
        QStringLiteral("YouTube"), QStringLiteral("Archive.org"), QStringLiteral("SoundCloud"), QStringLiteral("Spotify")
    };
    for (int i = 0; i < chipNames.size(); ++i) {
        auto* chip = new QPushButton(chipNames.at(i), this);
        chip->setCheckable(true);
        chip->setChecked(i == 0);
        chip->setProperty("chip", true);
        chip->setCursor(Qt::PointingHandCursor);
        m_chips->addButton(chip, i);
        chipRow->addWidget(chip);
    }
    chipRow->addStretch(1);

    m_durationFilter = new QComboBox(this);
    m_durationFilter->addItem(i18n("All durations"), QStringLiteral("all"));
    m_durationFilter->addItem(i18n("Short (< 4 min)"), QStringLiteral("short"));
    m_durationFilter->addItem(i18n("Medium (4-20 min)"), QStringLiteral("medium"));
    m_durationFilter->addItem(i18n("Long (> 20 min)"), QStringLiteral("long"));

    m_sortCombo = new QComboBox(this);
    m_sortCombo->addItem(i18n("Sort: Relevance"), QStringLiteral("relevance"));
    m_sortCombo->addItem(i18n("Sort: Duration"), QStringLiteral("duration"));
    m_sortCombo->addItem(i18n("Sort: Source"), QStringLiteral("source"));

    chipRow->addWidget(m_durationFilter);
    chipRow->addWidget(m_sortCombo);
    root->addLayout(chipRow);

    m_status = new QLabel(QStringLiteral("Type a song, artist or paste a link to get started."), this);
    m_status->setObjectName(QStringLiteral("statusLabel"));
    m_status->setWordWrap(true);
    root->addWidget(m_status);

    m_tree = ui::createTrackTree(this);
    m_tree->setColumnCount(6);
    m_tree->headerItem()->setText(5, QStringLiteral("Download"));
    m_tree->header()->setSectionResizeMode(5, QHeaderView::ResizeToContents);
    root->addWidget(m_tree, 1);

    auto* buttonRow = new QHBoxLayout;
    m_playButton = new QPushButton(QStringLiteral("Play now"), this);
    m_playButton->setObjectName(QStringLiteral("primaryButton"));
    m_queueButton = new QPushButton(QStringLiteral("Add to queue"), this);
    m_saveButton = new QPushButton(QStringLiteral("Save to playlist..."), this);
    m_downloadButton = new QPushButton(QStringLiteral("Download offline"), this);
    buttonRow->addWidget(m_playButton);
    buttonRow->addWidget(m_queueButton);
    buttonRow->addWidget(m_saveButton);
    buttonRow->addWidget(m_downloadButton);
    buttonRow->addStretch(1);
    root->addLayout(buttonRow);

    // Never auto-search while typing; only filter the local history popup.
    connect(m_input, &QLineEdit::textEdited, this, [this](const QString& text) {
        if (m_input->hasFocus()) {
            refreshHistoryPopup(text);
        }
    });
    connect(m_input, &QLineEdit::returnPressed, this, [this]() {
        startSearch();
    });
    connect(m_searchButton, &QPushButton::clicked, this, [this]() { startSearch(); });
    connect(m_pasteButton, &QPushButton::clicked, this, [this]() { showPasteLinkDialog(); });
    connect(m_historyList, &QListWidget::itemClicked, this, [this](QListWidgetItem* item) {
        const QString q = item ? item->data(Qt::UserRole).toString() : QString();
        if (!q.isEmpty()) {
            m_historyPopup->hide();
            QMetaObject::invokeMethod(this, [this, q]() { searchQuery(q); }, Qt::QueuedConnection);
        }
    });
    connect(m_clearHistoryBtn, &QToolButton::clicked, this, [this]() {
        DatabaseManager::instance().clearSearchHistory();
        m_historyPopup->hide();
    });
    connect(&DatabaseManager::instance(), &DatabaseManager::searchHistoryChanged, this, [this]() {
        if (m_historyPopup->isVisible()) {
            refreshHistoryPopup(m_input->text());
        }
    });
    connect(m_chips, &QButtonGroup::idClicked, this, [this](int) {
        if (!m_input->text().trimmed().isEmpty()) {
            startSearch();
        }
    });
    connect(m_durationFilter, &QComboBox::currentIndexChanged, this, [this]() { applyFiltersAndSort(); });
    connect(m_sortCombo, &QComboBox::currentIndexChanged, this, [this]() { applyFiltersAndSort(); });

    connect(m_aggregator, &SearchAggregator::partialResults, this,
            [this](quint64 id, const QList<Track>& merged) {
                if (id == m_activeSearch) {
                    m_allResults = merged;
                    applyFiltersAndSort();
                    m_status->setText(i18n("Searching... %1 result(s) so far").arg(m_visibleTracks.size()));
                }
            });
    connect(m_aggregator, &SearchAggregator::searchFinished, this,
            [this](quint64 id, const QList<Track>& merged, const QStringList& errors) {
                if (id != m_activeSearch) {
                    return;
                }
                m_activeSearch = 0;
                m_searchButton->setEnabled(true);
                m_allResults = merged;
                applyFiltersAndSort();
                QString text = m_visibleTracks.isEmpty() ? i18n("No results.") : i18n("%1 result(s).").arg(m_visibleTracks.size());
                if (!errors.isEmpty()) {
                    text += QStringLiteral(" ") + errors.join(QStringLiteral(" "));
                }
                m_status->setText(text);
            });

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

    connect(m_playButton, &QPushButton::clicked, this, [this]() { playSelected(); });
    connect(m_queueButton, &QPushButton::clicked, this, [this]() {
        const QList<Track> t = ui::selectedTracks(m_tree);
        if (!t.isEmpty()) {
            emit addToQueueRequested(t);
        }
    });
    connect(m_saveButton, &QPushButton::clicked, this, [this]() {
        const QList<Track> t = ui::selectedTracks(m_tree);
        if (!t.isEmpty()) {
            emit saveToPlaylistRequested(t);
        }
    });
    connect(m_downloadButton, &QPushButton::clicked, this, [this]() { downloadSelected(); });

    updateButtons();
}

void SearchView::focusSearch()
{
    m_input->setFocus();
    m_input->selectAll();
}

void SearchView::searchQuery(const QString& query)
{
    m_input->setText(query);
    m_debounce.stop();
    startSearch();
}

bool SearchView::eventFilter(QObject* watched, QEvent* event)
{
    if (watched == m_input) {
        if (event->type() == QEvent::MouseButtonPress || event->type() == QEvent::FocusIn) {
            showHistoryPopup();
        } else if (event->type() == QEvent::KeyPress && m_historyPopup->isVisible()) {
            auto* ke = static_cast<QKeyEvent*>(event);
            const int count = m_historyList->count();
            if (ke->key() == Qt::Key_Escape) {
                m_historyPopup->hide();
                return true;
            }
            if (ke->key() == Qt::Key_Down && count > 0) {
                const int next = std::min(count - 1, m_historyList->currentRow() + 1);
                m_historyList->setCurrentRow(next);
                return true;
            }
            if (ke->key() == Qt::Key_Up && count > 0) {
                const int prev = std::max(0, m_historyList->currentRow() - 1);
                m_historyList->setCurrentRow(prev);
                return true;
            }
            if ((ke->key() == Qt::Key_Return || ke->key() == Qt::Key_Enter) && m_historyList->currentRow() >= 0) {
                if (QListWidgetItem* it = m_historyList->currentItem()) {
                    const QString q = it->data(Qt::UserRole).toString();
                    m_historyPopup->hide();
                    searchQuery(q);
                    return true;
                }
            }
        }
    }
    return QWidget::eventFilter(watched, event);
}

void SearchView::refreshCompleter()
{
    if (m_historyPopup && m_historyPopup->isVisible()) {
        refreshHistoryPopup(m_input->text());
    }
}

void SearchView::showHistoryPopup()
{
    refreshHistoryPopup(m_input->text());
}

void SearchView::refreshHistoryPopup(const QString& filter)
{
    const QStringList recent = DatabaseManager::instance().recentSearches(50);
    const QString needle = filter.trimmed();
    m_historyList->clear();

    for (const QString& q : recent) {
        if (!needle.isEmpty() && !q.contains(needle, Qt::CaseInsensitive)) {
            continue;
        }
        auto* item = new QListWidgetItem(m_historyList);
        item->setData(Qt::UserRole, q);
        item->setSizeHint(QSize(m_input->width() - 8, 30));

        auto* row = new QWidget(m_historyList);
        auto* lay = new QHBoxLayout(row);
        lay->setContentsMargins(8, 2, 4, 2);
        auto* lbl = new QLabel(q, row);
        lbl->setAttribute(Qt::WA_TransparentForMouseEvents);
        auto* del = new QToolButton(row);
        del->setText(QString::fromUtf8("\xC3\x97"));
        del->setAutoRaise(true);
        del->setCursor(Qt::PointingHandCursor);
        del->setToolTip(i18n("Remove from search history"));
        lay->addWidget(lbl, 1);
        lay->addWidget(del);

        connect(del, &QToolButton::clicked, this, [this, q]() {
            DatabaseManager::instance().removeSearchQuery(q);
            refreshHistoryPopup(m_input->text());
        });

        m_historyList->addItem(item);
        m_historyList->setItemWidget(item, row);
    }

    if (m_historyList->count() == 0) {
        m_historyPopup->hide();
        return;
    }

    const int visibleRows = std::min(m_historyList->count(), 7);
    const int popH = visibleRows * 32 + 8;
    m_historyPopup->setFixedWidth(m_input->width());
    m_historyPopup->setFixedHeight(popH);
    const QPoint pos = m_input->mapToGlobal(QPoint(0, m_input->height() + 2));
    m_historyPopup->move(pos);
    if (!m_historyPopup->isVisible()) {
        m_historyPopup->show();
        m_input->setFocus();
    }
}

QList<Source> SearchView::selectedSources() const
{
    switch (m_chips->checkedId()) {
    case 1:  return {Source::YouTubeMusic};
    case 2:  return {Source::YouTube};
    case 3:  return {Source::ArchiveOrg};
    case 4:  return {Source::SoundCloud};
    case 5:  return {Source::Spotify};
    default: break;
    }
    return {Source::YouTubeMusic, Source::YouTube, Source::ArchiveOrg, Source::SoundCloud, Source::Spotify};
}

void SearchView::startSearch()
{
    if (m_historyPopup) {
        m_historyPopup->hide();
    }
    const QString query = m_input->text().trimmed();
    if (query.isEmpty()) {
        return;
    }
    DatabaseManager::instance().addSearchQuery(query);
    if (m_activeSearch != 0) {
        m_aggregator->cancelSearch(m_activeSearch);
    }
    m_allResults.clear();
    m_visibleTracks.clear();
    m_tree->clear();
    m_status->setText(i18n("Searching..."));
    m_activeSearch = m_aggregator->search(query, selectedSources(), 12);
    m_searchButton->setEnabled(true);
}

void SearchView::applyFiltersAndSort()
{
    const QString dur = m_durationFilter ? m_durationFilter->currentData().toString() : QStringLiteral("all");
    const QString sort = m_sortCombo ? m_sortCombo->currentData().toString() : QStringLiteral("relevance");

    QList<Track> filtered;
    filtered.reserve(m_allResults.size());
    for (const Track& t : std::as_const(m_allResults)) {
        if (dur == QLatin1String("short") && (t.durationMs <= 0 || t.durationMs >= 240000)) {
            continue;
        }
        if (dur == QLatin1String("medium") && (t.durationMs < 240000 || t.durationMs > 1200000)) {
            continue;
        }
        if (dur == QLatin1String("long") && t.durationMs <= 1200000) {
            continue;
        }
        filtered.append(t);
    }

    if (sort == QLatin1String("duration")) {
        std::stable_sort(filtered.begin(), filtered.end(), [](const Track& a, const Track& b) {
            return a.durationMs < b.durationMs;
        });
    } else if (sort == QLatin1String("source")) {
        std::stable_sort(filtered.begin(), filtered.end(), [](const Track& a, const Track& b) {
            return static_cast<int>(a.source) < static_cast<int>(b.source);
        });
    }

    populate(filtered);
}

void SearchView::highlightPlayingUid(const QString& uid)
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

void SearchView::populate(const QList<Track>& tracks)
{
    m_visibleTracks = tracks;
    m_tree->setUpdatesEnabled(false);
    m_tree->clear();
    for (const Track& t : tracks) {
        QTreeWidgetItem* item = ui::addTrackItem(m_tree, t);
        if (!m_playingUid.isEmpty() && t.uid() == m_playingUid) {
            QFont f = item->font(0);
            f.setBold(true);
            for (int c = 0; c < m_tree->columnCount(); ++c) {
                item->setFont(c, f);
            }
        }
        auto* button = new DownloadButton("Download", m_tree);
        connect(button, &DownloadButton::formatChosen, this, [this, t, button](const QString& key) {
            emit downloadRequested(t, key);
            button->showQueued();
        });
        m_tree->setItemWidget(item, 5, button);
    }
    m_tree->setUpdatesEnabled(true);
    updateButtons();
}

void SearchView::updateButtons()
{
    const bool any = !m_tree->selectedItems().isEmpty();
    m_playButton->setEnabled(any);
    m_queueButton->setEnabled(any);
    m_saveButton->setEnabled(any);
    m_downloadButton->setEnabled(any);
}

QString SearchView::defaultDownloadQuality() const
{
    return ConfigManager::instance().downloadFormat();
}

void SearchView::playSelected()
{
    const QList<QTreeWidgetItem*> items = m_tree->selectedItems();
    if (items.isEmpty()) {
        return;
    }
    const Track first = ui::trackOf(items.first());
    const int idx = m_tree->indexOfTopLevelItem(items.first());
    if (first.isValid()) {
        emit playFromContextRequested(first, m_visibleTracks, idx);
    }
}

void SearchView::downloadSelected()
{
    const QList<Track> t = ui::selectedTracks(m_tree);
    const QString quality = defaultDownloadQuality();
    for (const Track& track : t) {
        emit downloadRequested(track, quality);
    }
}

void SearchView::showContextMenu(const QPoint& pos)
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
        playSelected();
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
        downloadSelected();
    } else if (chosen == searchArtist) {
        searchQuery(primary.artist);
    } else if (chosen == copyUrl) {
        if (QClipboard* cb = QApplication::clipboard()) {
            cb->setText(primary.webUrl.toString());
        }
    }
}

void SearchView::showPasteLinkDialog()
{
    QDialog dlg(this);
    dlg.setWindowTitle(QStringLiteral("Paste link and download offline"));
    dlg.resize(820, 540);

    auto* layout = new QVBoxLayout(&dlg);
    auto* urlRow = new QHBoxLayout;
    auto* urlEdit = new QLineEdit(&dlg);
    urlEdit->setPlaceholderText(QStringLiteral("Paste a YouTube, SoundCloud or Spotify link"));
    urlEdit->setClearButtonEnabled(true);
    urlEdit->setLayoutDirection(Qt::LeftToRight);   // URLs always read left to right
    auto* loadButton = new QPushButton(QStringLiteral("Load"), &dlg);
    loadButton->setObjectName(QStringLiteral("primaryButton"));
    urlRow->addWidget(urlEdit, 1);
    urlRow->addWidget(loadButton);
    layout->addLayout(urlRow);

    auto* status = new QLabel(QStringLiteral("A single track or a whole playlist link works."), &dlg);
    status->setWordWrap(true);
    layout->addWidget(status);

    QTreeWidget* tree = ui::createTrackTree(&dlg);
    layout->addWidget(tree, 1);

    auto* actionRow = new QHBoxLayout;
    auto* playButton = new QPushButton(QStringLiteral("Play now"), &dlg);
    auto* queueButton = new QPushButton(QStringLiteral("Add to queue"), &dlg);
    auto* downloadButton = new DownloadButton("Download", &dlg);
    auto* playlistButton = new QPushButton(QStringLiteral("Download Playlist"), &dlg);
    playlistButton->setObjectName(QStringLiteral("primaryButton"));
    playlistButton->setVisible(false);
    auto* closeButton = new QPushButton(QStringLiteral("Close"), &dlg);
    actionRow->addWidget(playButton);
    actionRow->addWidget(queueButton);
    actionRow->addWidget(downloadButton);
    actionRow->addWidget(playlistButton);
    actionRow->addStretch(1);
    actionRow->addWidget(closeButton);
    layout->addLayout(actionRow);

    YtDlpEngine* engine = m_aggregator->ytDlp();
    quint64 inspectId = 0;
    const auto alive = std::make_shared<bool>(true);   // guards callbacks that outlive the dialog
    QString playlistTitle;
    bool playlistRequested = false;

    // Shows the loaded tracks (and reveals "Download Playlist" for playlists).
    const auto show = [&, alive](const QString& title, bool isPlaylist, const QList<Track>& rawTracks) {
        if (!*alive) {
            return;
        }
        loadButton->setEnabled(true);
        const QList<Track> tracks = filter::apply(rawTracks);
        if (tracks.isEmpty() && !rawTracks.isEmpty()) {
            status->setText(filter::blockedMessage());
            return;
        }
        for (const Track& t : tracks) {
            ui::addTrackItem(tree, t);
        }
        tree->selectAll();
        playlistTitle = title;
        playlistButton->setVisible(isPlaylist && !tracks.isEmpty());
        status->setText(i18n("%1: %2 item(s)").arg(title.isEmpty() ? i18n("Link") : title).arg(tracks.size()));
    };
    const auto fail = [&, alive](const QString& error) {
        if (!*alive) {
            return;
        }
        loadButton->setEnabled(true);
        status->setText(error);
    };

    const auto load = [&, alive]() {
        const QString text = urlEdit->text().trimmed();
        if (text.isEmpty()) {
            status->setText(i18n("Enter a link first."));
            return;
        }
        engine->cancel(inspectId);
        inspectId = 0;
        tree->clear();
        playlistButton->setVisible(false);
        status->setText(i18n("Loading link..."));
        loadButton->setEnabled(false);

        static const QRegularExpression spotifyRe(
            QStringLiteral("open\\.spotify\\.com/(?:intl-[a-z-]+/)?(track|playlist|album)/([A-Za-z0-9]+)"));
        const QRegularExpressionMatch sp = spotifyRe.match(text);
        if (sp.hasMatch()) {
            auto* spotify = static_cast<SpotifyProvider*>(m_aggregator->provider(Source::Spotify));
            const QString id = sp.captured(2);
            if (sp.captured(1) == QLatin1String("track")) {
                spotify->lookupTrack(id, [show, fail](const Track& t, const QString& error) {
                    if (!error.isEmpty()) {
                        fail(error);
                        return;
                    }
                    show(QString(), false, QList<Track>{t});
                });
            } else {
                const auto lookupList = sp.captured(1) == QLatin1String("album") ? &SpotifyProvider::lookupAlbum
                                                                                  : &SpotifyProvider::lookupPlaylist;
                (spotify->*lookupList)(id, [show, fail](const QString& title, const QList<Track>& tracks,
                                                       const QString& error) {
                    if (!error.isEmpty()) {
                        fail(error);
                        return;
                    }
                    show(title, true, tracks);
                });
            }
            return;
        }

        inspectId = engine->inspectUrl(QUrl::fromUserInput(text),
            [&, alive, show, fail](const YtDlpEngine::InspectResult& result, const QString& error) {
                if (!*alive) {
                    return;
                }
                inspectId = 0;
                if (!error.isEmpty()) {
                    fail(error);
                    return;
                }
                show(result.title, result.isPlaylist, result.tracks);
            });
    };

    const auto chosen = [&]() {
        QList<Track> sel = ui::selectedTracks(tree);
        if (sel.isEmpty()) {
            sel = ui::allTracks(tree);
        }
        return sel;
    };

    connect(urlEdit, &QLineEdit::returnPressed, &dlg, load);
    connect(loadButton, &QPushButton::clicked, &dlg, load);
    connect(closeButton, &QPushButton::clicked, &dlg, &QDialog::accept);
    connect(playButton, &QPushButton::clicked, &dlg, [&]() {
        const QList<Track> t = chosen();
        if (t.isEmpty()) {
            return;
        }
        emit playFromContextRequested(t.first(), t, 0);
        dlg.accept();
    });
    connect(queueButton, &QPushButton::clicked, &dlg, [&]() {
        const QList<Track> t = chosen();
        if (t.isEmpty()) {
            return;
        }
        emit addToQueueRequested(t);
        status->setText(i18n("Added %1 item(s) to the queue.").arg(t.size()));
    });
    connect(downloadButton, &DownloadButton::formatChosen, &dlg, [&](const QString& key) {
        const QList<Track> t = chosen();
        if (t.isEmpty()) {
            return;
        }
        for (const Track& track : t) {
            emit downloadRequested(track, key);
        }
        downloadButton->showQueued();
        status->setText(i18n("Started %1 download(s). Progress is shown on the Downloads page.").arg(t.size()));
    });
    connect(playlistButton, &QPushButton::clicked, &dlg, [&]() {
        playlistRequested = true;
        dlg.accept();   // the playlist options dialog opens after this one has closed
    });

    Translator::instance().retranslate(&dlg);
    urlEdit->setFocus();
    dlg.exec();
    *alive = false;
    engine->cancel(inspectId);   // never call back into the destroyed dialog

    if (playlistRequested) {
        emit downloadPlaylistRequested(playlistTitle.isEmpty() ? i18n("Playlist") : playlistTitle,
                                       ui::allTracks(tree));
    }
}

} // namespace audcalc
