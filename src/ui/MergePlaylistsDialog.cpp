#include "ui/MergePlaylistsDialog.hpp"

#include <QHBoxLayout>
#include <QLabel>
#include <QLineEdit>
#include <QPlainTextEdit>
#include <QPushButton>
#include <QRegularExpression>
#include <QSet>
#include <QTreeWidget>
#include <QVBoxLayout>

#include <utility>

#include "core/DatabaseManager.hpp"
#include "core/Translator.hpp"
#include "providers/SpotifyProvider.hpp"
#include "providers/TrackMatcher.hpp"
#include "ui/UiUtils.hpp"

namespace audcalc {

namespace {

struct FetchState {
    int                 pending = 0;
    QList<QList<Track>> groups;
    QStringList         errors;
};

} // namespace

MergePlaylistsDialog::MergePlaylistsDialog(SearchAggregator* aggregator, QWidget* parent)
    : QDialog(parent)
    , m_aggregator(aggregator)
    , m_alive(std::make_shared<bool>(true))
{
    setWindowTitle(QStringLiteral("Merge Playlists"));
    resize(860, 680);

    auto* root = new QVBoxLayout(this);
    root->addWidget(new QLabel(QStringLiteral("Paste playlist links, one per line. YouTube, YouTube Music, SoundCloud and Spotify can be mixed."), this));

    m_urls = new QPlainTextEdit(this);
    m_urls->setLayoutDirection(Qt::LeftToRight);
    m_urls->setPlaceholderText(QStringLiteral("https://..."));
    m_urls->setMaximumHeight(120);
    root->addWidget(m_urls);

    auto* fetchRow = new QHBoxLayout;
    m_fetchButton = new QPushButton(QStringLiteral("Fetch and merge"), this);
    m_fetchButton->setObjectName(QStringLiteral("primaryButton"));
    m_status = new QLabel(this);
    m_status->setObjectName(QStringLiteral("statusLabel"));
    m_status->setWordWrap(true);
    fetchRow->addWidget(m_fetchButton);
    fetchRow->addWidget(m_status, 1);
    root->addLayout(fetchRow);

    m_tree = ui::createTrackTree(this);
    m_tree->setSelectionMode(QAbstractItemView::ExtendedSelection);
    root->addWidget(m_tree, 1);

    auto* editRow = new QHBoxLayout;
    auto* up = new QPushButton(QStringLiteral("Up"), this);
    auto* down = new QPushButton(QStringLiteral("Down"), this);
    auto* remove = new QPushButton(QStringLiteral("Remove"), this);
    editRow->addWidget(up);
    editRow->addWidget(down);
    editRow->addWidget(remove);
    editRow->addStretch(1);
    root->addLayout(editRow);

    auto* saveRow = new QHBoxLayout;
    saveRow->addWidget(new QLabel(QStringLiteral("Name:"), this));
    m_name = new QLineEdit(QStringLiteral("Merged playlist"), this);
    saveRow->addWidget(m_name, 1);
    auto* save = new QPushButton(QStringLiteral("Save as playlist"), this);
    auto* play = new QPushButton(QStringLiteral("Play now"), this);
    auto* download = new QPushButton(QStringLiteral("Download Playlist..."), this);
    auto* close = new QPushButton(QStringLiteral("Close"), this);
    saveRow->addWidget(save);
    saveRow->addWidget(play);
    saveRow->addWidget(download);
    saveRow->addWidget(close);
    root->addLayout(saveRow);

    connect(m_fetchButton, &QPushButton::clicked, this, [this]() { fetch(); });
    connect(up, &QPushButton::clicked, this, [this]() { moveSelected(-1); });
    connect(down, &QPushButton::clicked, this, [this]() { moveSelected(1); });
    connect(remove, &QPushButton::clicked, this, [this]() { removeSelected(); });
    connect(save, &QPushButton::clicked, this, [this]() { saveAsPlaylist(); });
    connect(play, &QPushButton::clicked, this, [this]() {
        const QList<Track> t = ui::allTracks(m_tree);
        if (!t.isEmpty()) {
            emit playRequested(t);
            accept();
        }
    });
    connect(download, &QPushButton::clicked, this, [this]() {
        const QList<Track> t = ui::allTracks(m_tree);
        if (!t.isEmpty()) {
            emit downloadRequested(playlistName(), t);
            accept();
        }
    });
    connect(close, &QPushButton::clicked, this, &QDialog::accept);

    Translator::instance().retranslate(this);
}

MergePlaylistsDialog::~MergePlaylistsDialog()
{
    *m_alive = false;
    for (const quint64 id : std::as_const(m_inspectIds)) {
        m_aggregator->ytDlp()->cancel(id);
    }
}

QString MergePlaylistsDialog::playlistName() const
{
    const QString name = m_name->text().trimmed();
    return name.isEmpty() ? i18n("Merged playlist") : name;
}

void MergePlaylistsDialog::fetch()
{
    QStringList urls;
    for (const QString& line : m_urls->toPlainText().split(QLatin1Char('\n'), Qt::SkipEmptyParts)) {
        const QString trimmed = line.trimmed();
        if (!trimmed.isEmpty()) {
            urls.append(trimmed);
        }
    }
    if (urls.isEmpty()) {
        m_status->setText(i18n("Enter a link first."));
        return;
    }

    for (const quint64 id : std::as_const(m_inspectIds)) {
        m_aggregator->ytDlp()->cancel(id);
    }
    m_inspectIds.clear();
    m_tree->clear();
    m_fetchButton->setEnabled(false);
    m_status->setText(i18n("Loading link..."));

    auto state = std::make_shared<FetchState>();
    state->pending = static_cast<int>(urls.size());
    state->groups.resize(urls.size());
    const std::shared_ptr<bool> alive = m_alive;

    const auto complete = [this, state, alive](int index, const QList<Track>& tracks, const QString& error) {
        if (!*alive) {
            return;
        }
        state->groups[index] = tracks;
        if (!error.isEmpty()) {
            state->errors.append(error);
        }
        if (--state->pending == 0) {
            m_fetchButton->setEnabled(true);
            showMerged(state->groups, state->errors);
        }
    };

    static const QRegularExpression spotifyRe(
        QStringLiteral("open\\.spotify\\.com/(?:intl-[a-z-]+/)?(track|playlist|album)/([A-Za-z0-9]+)"));
    auto* spotify = static_cast<SpotifyProvider*>(m_aggregator->provider(Source::Spotify));

    for (int i = 0; i < urls.size(); ++i) {
        const QString url = urls.at(i);
        const QRegularExpressionMatch sp = spotifyRe.match(url);
        if (sp.hasMatch()) {
            const QString id = sp.captured(2);
            if (sp.captured(1) == QLatin1String("track")) {
                spotify->lookupTrack(id, [complete, i](const Track& t, const QString& error) {
                    complete(i, t.isValid() ? QList<Track>{t} : QList<Track>(), error);
                });
            } else {
                const auto lookup = sp.captured(1) == QLatin1String("album") ? &SpotifyProvider::lookupAlbum
                                                                             : &SpotifyProvider::lookupPlaylist;
                (spotify->*lookup)(id, [complete, i](const QString&, const QList<Track>& tracks, const QString& error) {
                    complete(i, tracks, error);
                });
            }
            continue;
        }
        m_inspectIds.append(m_aggregator->ytDlp()->inspectUrl(QUrl::fromUserInput(url),
            [complete, i](const YtDlpEngine::InspectResult& result, const QString& error) {
                complete(i, result.tracks, error);
            }));
    }
}

void MergePlaylistsDialog::showMerged(const QList<QList<Track>>& groups, const QStringList& errors)
{
    QSet<QString> seen;
    int total = 0;
    int duplicates = 0;
    for (const QList<Track>& group : groups) {
        for (const Track& t : group) {
            ++total;
            QString key = matcher::dedupeKey(t);
            if (key.startsWith(QLatin1Char('|'))) {
                key = t.uid();
            }
            if (seen.contains(key)) {
                ++duplicates;
                continue;
            }
            seen.insert(key);
            ui::addTrackItem(m_tree, t);
        }
    }
    QString text = i18n("%1 tracks fetched, %2 duplicates removed.").arg(total).arg(duplicates);
    if (!errors.isEmpty()) {
        text += QLatin1Char(' ') + errors.join(QLatin1Char(' '));
    }
    m_status->setText(text);
}

void MergePlaylistsDialog::moveSelected(int delta)
{
    QTreeWidgetItem* item = m_tree->currentItem();
    if (!item) {
        return;
    }
    const int row = m_tree->indexOfTopLevelItem(item);
    const int target = row + delta;
    if (row < 0 || target < 0 || target >= m_tree->topLevelItemCount()) {
        return;
    }
    QTreeWidgetItem* taken = m_tree->takeTopLevelItem(row);
    m_tree->insertTopLevelItem(target, taken);
    m_tree->setCurrentItem(taken);
}

void MergePlaylistsDialog::removeSelected()
{
    const QList<QTreeWidgetItem*> items = m_tree->selectedItems();
    for (QTreeWidgetItem* item : items) {
        delete m_tree->takeTopLevelItem(m_tree->indexOfTopLevelItem(item));
    }
}

void MergePlaylistsDialog::saveAsPlaylist()
{
    const QList<Track> tracks = ui::allTracks(m_tree);
    if (tracks.isEmpty()) {
        return;
    }
    DatabaseManager& db = DatabaseManager::instance();
    const qint64 id = db.createPlaylist(playlistName());
    if (id > 0 && db.addTracksToPlaylist(id, tracks)) {
        m_status->setText(i18n("Saved %1 track(s) to \"%2\".").arg(tracks.size()).arg(playlistName()));
    } else {
        m_status->setText(i18n("Could not save to the playlist."));
    }
}

} // namespace audcalc
