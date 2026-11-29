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

#include "core/ConfigManager.hpp"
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

    connect(m_input, &QLineEdit::returnPressed, this, [this]() { startSearch(); });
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
                    m_status->setText(QStringLiteral("Searching... %1 result(s) so far").arg(merged.size()));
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
                QString text = merged.isEmpty() ? QStringLiteral("No results.")
                                                : QStringLiteral("%1 result(s).").arg(merged.size());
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
    m_status->setText(QStringLiteral("Searching..."));
    m_activeSearch = m_aggregator->search(query, selectedSources(), 12);
    m_searchButton->setEnabled(true);
}

void SearchView::populate(const QList<Track>& tracks)
{
    m_tree->setUpdatesEnabled(false);
    m_tree->clear();
    for (const Track& t : tracks) {
        ui::addTrackItem(m_tree, t);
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
    const ConfigManager& cfg = ConfigManager::instance();
    return cfg.defaultMode() == QLatin1String("video") ? cfg.preferredVideoQuality() : QStringLiteral("audio");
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
    QAction* play = menu.addAction(QStringLiteral("Play now"));
    QAction* queue = menu.addAction(QStringLiteral("Add to queue"));
    QAction* save = menu.addAction(QStringLiteral("Save to playlist..."));
    QAction* download = menu.addAction(QStringLiteral("Download offline"));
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
    dlg.resize(780, 520);

    auto* layout = new QVBoxLayout(&dlg);
    auto* urlRow = new QHBoxLayout;
    auto* urlEdit = new QLineEdit(&dlg);
    urlEdit->setPlaceholderText(QStringLiteral("Paste a YouTube, SoundCloud or other supported link"));
    urlEdit->setClearButtonEnabled(true);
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
    auto* quality = new QComboBox(&dlg);
    quality->addItem(QStringLiteral("Audio only"), QStringLiteral("audio"));
    quality->addItem(QStringLiteral("Video 360p"), QStringLiteral("360"));
    quality->addItem(QStringLiteral("Video 480p"), QStringLiteral("480"));
    quality->addItem(QStringLiteral("Video 720p"), QStringLiteral("720"));
    quality->addItem(QStringLiteral("Video 1080p"), QStringLiteral("1080"));
    quality->addItem(QStringLiteral("Best video"), QStringLiteral("best"));
    auto* playButton = new QPushButton(QStringLiteral("Play now"), &dlg);
    auto* queueButton = new QPushButton(QStringLiteral("Add to queue"), &dlg);
    auto* downloadButton = new QPushButton(QStringLiteral("Download"), &dlg);
    auto* closeButton = new QPushButton(QStringLiteral("Close"), &dlg);
    actionRow->addWidget(quality);
    actionRow->addWidget(playButton);
    actionRow->addWidget(queueButton);
    actionRow->addWidget(downloadButton);
    actionRow->addStretch(1);
    actionRow->addWidget(closeButton);
    layout->addLayout(actionRow);

    YtDlpEngine* engine = m_aggregator->ytDlp();
    quint64 inspectId = 0;

    const auto load = [&]() {
        const QString text = urlEdit->text().trimmed();
        const QUrl url = QUrl::fromUserInput(text);
        if (text.isEmpty() || !url.isValid()) {
            status->setText(QStringLiteral("Enter a link first."));
            return;
        }
        engine->cancel(inspectId);
        tree->clear();
        status->setText(QStringLiteral("Loading link..."));
        loadButton->setEnabled(false);
        inspectId = engine->inspectUrl(url, [&](const YtDlpEngine::InspectResult& result, const QString& error) {
            inspectId = 0;
            loadButton->setEnabled(true);
            if (!error.isEmpty()) {
                status->setText(error);
                return;
            }
            for (const Track& t : result.tracks) {
                ui::addTrackItem(tree, t);
            }
            tree->selectAll();
            status->setText(QStringLiteral("%1: %2 item(s)")
                                .arg(result.title.isEmpty() ? QStringLiteral("Link") : result.title)
                                .arg(result.tracks.size()));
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
        status->setText(QStringLiteral("Added %1 item(s) to the queue.").arg(t.size()));
    });
    connect(downloadButton, &QPushButton::clicked, &dlg, [&]() {
        const QList<Track> t = chosen();
        if (t.isEmpty()) {
            return;
        }
        const QString q = quality->currentData().toString();
        for (const Track& track : t) {
            emit downloadRequested(track, q);
        }
        status->setText(QStringLiteral("Started %1 download(s). Progress is shown in the status bar.").arg(t.size()));
    });

    urlEdit->setFocus();
    dlg.exec();
    engine->cancel(inspectId);   // never call back into the destroyed dialog
}

} // namespace audcalc
