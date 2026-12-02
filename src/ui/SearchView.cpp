#include "ui/SearchView.hpp"

#include <QButtonGroup>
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

#include <memory>

#include "core/ConfigManager.hpp"
#include "core/Translator.hpp"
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
    m_input->setPlaceholderText(QStringLiteral("Search YouTube, Spotify and SoundCloud"));
    m_input->setClearButtonEnabled(true);
    m_input->setMinimumHeight(36);
    m_searchButton = new QPushButton(QStringLiteral("Search"), this);
    m_searchButton->setObjectName(QStringLiteral("primaryButton"));
    m_searchButton->setMinimumHeight(36);
    m_pasteButton = new QPushButton(QStringLiteral("Paste link..."), this);
    m_pasteButton->setMinimumHeight(36);
    searchRow->addWidget(m_input, 1);
    searchRow->addWidget(m_searchButton);
    searchRow->addWidget(m_pasteButton);
    root->addLayout(searchRow);

    auto* chipRow = new QHBoxLayout;
    m_chips = new QButtonGroup(this);
    m_chips->setExclusive(true);
    const QStringList chipNames = {QStringLiteral("All"), QStringLiteral("YouTube"),
                                   QStringLiteral("Spotify"), QStringLiteral("SoundCloud")};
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

    m_debounce.setSingleShot(true);
    m_debounce.setInterval(300);
    connect(&m_debounce, &QTimer::timeout, this, [this]() { startSearch(); });
    connect(m_input, &QLineEdit::textChanged, this, [this](const QString& text) {
        if (text.trimmed().size() >= 3) {
            m_debounce.start();   // 300 ms after the last keystroke
        } else {
            m_debounce.stop();
        }
    });
    connect(m_input, &QLineEdit::returnPressed, this, [this]() {
        m_debounce.stop();
        startSearch();
    });
    connect(m_searchButton, &QPushButton::clicked, this, [this]() { startSearch(); });
    connect(m_pasteButton, &QPushButton::clicked, this, [this]() { showPasteLinkDialog(); });
    connect(m_chips, &QButtonGroup::idClicked, this, [this](int) {
        if (!m_input->text().trimmed().isEmpty()) {
            startSearch();
        }
    });

    connect(m_aggregator, &SearchAggregator::partialResults, this,
            [this](quint64 id, const QList<Track>& merged) {
                if (id == m_activeSearch) {
                    populate(merged);
                    m_status->setText(i18n("Searching... %1 result(s) so far").arg(merged.size()));
                }
            });
    connect(m_aggregator, &SearchAggregator::searchFinished, this,
            [this](quint64 id, const QList<Track>& merged, const QStringList& errors) {
                if (id != m_activeSearch) {
                    return;
                }
                m_activeSearch = 0;
                m_searchButton->setEnabled(true);
                populate(merged);
                QString text = merged.isEmpty() ? i18n("No results.") : i18n("%1 result(s).").arg(merged.size());
                if (!errors.isEmpty()) {
                    text += QStringLiteral(" ") + errors.join(QStringLiteral(" "));
                }
                m_status->setText(text);
            });

    connect(m_tree, &QTreeWidget::itemDoubleClicked, this, [this](QTreeWidgetItem* item, int) {
        const Track t = ui::trackOf(item);
        if (t.isValid()) {
            emit playNowRequested(t);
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

QList<Source> SearchView::selectedSources() const
{
    switch (m_chips->checkedId()) {
    case 1:  return {Source::YouTube};
    case 2:  return {Source::Spotify};
    case 3:  return {Source::SoundCloud};
    default: break;
    }
    QList<Source> all = {Source::YouTube, Source::SoundCloud};
    const IProvider* spotify = m_aggregator->provider(Source::Spotify);
    if (spotify && spotify->isAvailable()) {
        all.append(Source::Spotify);   // skipped silently when Spotify is not configured
    }
    return all;
}

void SearchView::startSearch()
{
    const QString query = m_input->text().trimmed();
    if (query.isEmpty()) {
        return;
    }
    if (m_activeSearch != 0) {
        m_aggregator->cancelSearch(m_activeSearch);
    }
    m_tree->clear();
    m_status->setText(i18n("Searching..."));
    m_activeSearch = m_aggregator->search(query, selectedSources(), 12);
    m_searchButton->setEnabled(true);
}

void SearchView::populate(const QList<Track>& tracks)
{
    m_tree->setUpdatesEnabled(false);
    m_tree->clear();
    for (const Track& t : tracks) {
        QTreeWidgetItem* item = ui::addTrackItem(m_tree, t);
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
    const QList<Track> t = ui::selectedTracks(m_tree);
    if (t.isEmpty()) {
        return;
    }
    if (t.size() == 1) {
        emit playNowRequested(t.first());
    } else {
        emit playAllRequested(t);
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
    if (ui::selectedTracks(m_tree).isEmpty()) {
        return;
    }
    QMenu menu(this);
    QAction* play = menu.addAction(i18n("Play now"));
    QAction* queue = menu.addAction(i18n("Add to queue"));
    QAction* save = menu.addAction(i18n("Save to playlist..."));
    QAction* download = menu.addAction(i18n("Download offline"));
    QAction* chosen = menu.exec(m_tree->viewport()->mapToGlobal(pos));
    if (!chosen) {
        return;
    }
    if (chosen == play) {
        playSelected();
    } else if (chosen == queue) {
        emit addToQueueRequested(ui::selectedTracks(m_tree));
    } else if (chosen == save) {
        emit saveToPlaylistRequested(ui::selectedTracks(m_tree));
    } else if (chosen == download) {
        downloadSelected();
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
    const auto show = [&, alive](const QString& title, bool isPlaylist, const QList<Track>& tracks) {
        if (!*alive) {
            return;
        }
        loadButton->setEnabled(true);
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
            QStringLiteral("open\\.spotify\\.com/(?:intl-[a-z-]+/)?(track|playlist)/([A-Za-z0-9]+)"));
        const QRegularExpressionMatch sp = spotifyRe.match(text);
        if (sp.hasMatch()) {
            auto* spotify = static_cast<SpotifyProvider*>(m_aggregator->provider(Source::Spotify));
            if (!spotify->isAvailable()) {
                fail(i18n("Spotify links need a client ID and secret in Settings."));
                return;
            }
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
                spotify->lookupPlaylist(id, [show, fail](const QString& title, const QList<Track>& tracks,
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
        emit playAllRequested(t);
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
