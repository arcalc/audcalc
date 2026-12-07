#include "ui/DownloadsView.hpp"

#include <QApplication>
#include <QClipboard>
#include <QDesktopServices>
#include <QMenu>
#include <QDir>
#include <QFileInfo>
#include <QHBoxLayout>
#include <QHeaderView>
#include <QLabel>
#include <QLocale>
#include <QProgressBar>
#include <QPushButton>
#include <QToolButton>
#include <QTreeWidget>
#include <QUrl>
#include <QVBoxLayout>

#include <algorithm>

#include "core/ConfigManager.hpp"
#include "core/DatabaseManager.hpp"
#include "core/DownloadFormats.hpp"
#include "core/DownloadManager.hpp"
#include "core/Translator.hpp"
#include "ui/UiUtils.hpp"

namespace audcalc {

namespace {

enum Column { ColTitle = 0, ColFormat, ColStatus, ColProgress, ColSpeed, ColEta, ColActions, ColCount };

QProgressBar* barOf(QTreeWidget* tree, QTreeWidgetItem* row)
{
    return qobject_cast<QProgressBar*>(tree->itemWidget(row, ColProgress));
}

QToolButton* makeButton(const char* english, const char* name, QWidget* parent)
{
    auto* b = new QToolButton(parent);
    b->setObjectName(QString::fromLatin1(name));
    b->setText(QString::fromUtf8(english));
    b->setCursor(Qt::PointingHandCursor);
    return b;
}

} // namespace

DownloadsView::DownloadsView(DownloadManager* manager, QWidget* parent)
    : QWidget(parent)
    , m_manager(manager)
{
    auto* root = new QVBoxLayout(this);
    root->setContentsMargins(16, 16, 16, 12);
    root->setSpacing(10);

    auto* top = new QHBoxLayout;
    auto* title = new QLabel(QStringLiteral("Downloads"), this);
    title->setObjectName(QStringLiteral("pageTitle"));
    top->addWidget(title);
    top->addStretch(1);
    m_openRoot = new QPushButton(QStringLiteral("Open downloads folder"), this);
    m_clear = new QPushButton(QStringLiteral("Clear finished"), this);
    top->addWidget(m_openRoot);
    top->addWidget(m_clear);
    root->addLayout(top);

    m_tree = new QTreeWidget(this);
    m_tree->setColumnCount(ColCount);
    m_tree->setHeaderLabels({QStringLiteral("Title"), QStringLiteral("Format"), QStringLiteral("Status"),
                             QStringLiteral("Progress"), QStringLiteral("Speed"), QStringLiteral("ETA"),
                             QStringLiteral("Actions")});
    m_tree->setRootIsDecorated(true);
    m_tree->setAlternatingRowColors(true);
    m_tree->setSelectionMode(QAbstractItemView::SingleSelection);
    m_tree->setContextMenuPolicy(Qt::CustomContextMenu);
    m_tree->setUniformRowHeights(false);
    m_tree->header()->setSectionResizeMode(ColTitle, QHeaderView::Stretch);
    m_tree->header()->setSectionResizeMode(ColFormat, QHeaderView::ResizeToContents);
    m_tree->header()->setSectionResizeMode(ColStatus, QHeaderView::ResizeToContents);
    m_tree->setColumnWidth(ColProgress, 170);
    m_tree->header()->setSectionResizeMode(ColSpeed, QHeaderView::ResizeToContents);
    m_tree->header()->setSectionResizeMode(ColEta, QHeaderView::ResizeToContents);
    m_tree->header()->setSectionResizeMode(ColActions, QHeaderView::ResizeToContents);
    connect(m_tree, &QTreeWidget::customContextMenuRequested, this, [this](const QPoint& pos) { showContextMenu(pos); });
    connect(m_tree, &QTreeWidget::itemDoubleClicked, this, [this](QTreeWidgetItem* item, int) {
        const int id = item->data(ColTitle, Qt::UserRole).toInt();
        const DownloadManager::Item* it = m_manager->item(id);
        if (it && it->state == DownloadManager::State::Done && QFileInfo::exists(it->filePath)) {
            Track local = it->track;
            local.source = Source::Local;
            local.webUrl = QUrl::fromLocalFile(it->filePath);
            emit playFromContextRequested(local, QList<Track>{local}, 0);
        }
    });
    root->addWidget(m_tree, 1);

    connect(m_openRoot, &QPushButton::clicked, this, [this]() { openFolder(m_manager->downloadRoot()); });
    connect(m_clear, &QPushButton::clicked, this, [this]() { m_manager->clearFinished(); });
    connect(m_manager, &DownloadManager::groupAdded, this, [this](int id) { addGroupRow(id); });
    connect(m_manager, &DownloadManager::itemAdded, this, [this](int id) { addItemRow(id); });
    connect(m_manager, &DownloadManager::itemChanged, this, [this](int id) { updateItem(id); });
    connect(m_manager, &DownloadManager::cleared, this, [this]() { rebuild(); });
    connect(&Translator::instance(), &Translator::languageChanged, this, [this]() { refreshAll(); });

    rebuild();
}

void DownloadsView::rebuild()
{
    m_tree->clear();
    m_itemRows.clear();
    m_groupRows.clear();
    for (const DownloadManager::Group& g : m_manager->groups()) {
        addGroupRow(g.id);
    }
    for (const DownloadManager::Item& it : m_manager->items()) {
        addItemRow(it.id);
    }
}

void DownloadsView::openFolder(const QString& dir)
{
    QDir().mkpath(dir);
    QDesktopServices::openUrl(QUrl::fromLocalFile(dir));
}

void DownloadsView::addGroupRow(int groupId)
{
    auto* row = new QTreeWidgetItem(m_tree);
    row->setData(0, Qt::UserRole, groupId);
    QFont f = row->font(0);
    f.setBold(true);
    row->setFont(0, f);
    m_groupRows.insert(groupId, row);

    auto* bar = new QProgressBar(m_tree);
    bar->setRange(0, 100);
    bar->setLayoutDirection(Qt::LeftToRight);
    m_tree->setItemWidget(row, ColProgress, bar);

    auto* actions = new QWidget(m_tree);
    auto* layout = new QHBoxLayout(actions);
    layout->setContentsMargins(2, 0, 2, 0);
    QToolButton* cancel = makeButton("Cancel all", "cancel", actions);
    QToolButton* folder = makeButton("Open folder", "folder", actions);
    layout->addWidget(cancel);
    layout->addWidget(folder);
    m_tree->setItemWidget(row, ColActions, actions);
    connect(cancel, &QToolButton::clicked, this, [this, groupId]() { m_manager->cancelGroup(groupId); });
    connect(folder, &QToolButton::clicked, this, [this, groupId]() {
        for (const DownloadManager::Item& it : m_manager->items()) {
            if (it.groupId == groupId) {
                openFolder(m_manager->outputDirFor(it));
                return;
            }
        }
        openFolder(m_manager->downloadRoot());
    });
    Translator::instance().retranslate(actions);
    row->setExpanded(true);
    updateGroup(groupId);
}

void DownloadsView::addItemRow(int itemId)
{
    const DownloadManager::Item* it = m_manager->item(itemId);
    if (!it || m_itemRows.contains(itemId)) {
        return;
    }
    QTreeWidgetItem* parent = it->groupId != 0 ? m_groupRows.value(it->groupId) : nullptr;
    auto* row = parent ? new QTreeWidgetItem(parent) : new QTreeWidgetItem(m_tree);
    row->setData(0, Qt::UserRole, itemId);
    m_itemRows.insert(itemId, row);

    auto* bar = new QProgressBar(m_tree);
    bar->setRange(0, 100);
    bar->setLayoutDirection(Qt::LeftToRight);
    m_tree->setItemWidget(row, ColProgress, bar);

    auto* actions = new QWidget(m_tree);
    auto* layout = new QHBoxLayout(actions);
    layout->setContentsMargins(2, 0, 2, 0);
    QToolButton* cancel = makeButton("Cancel", "cancel", actions);
    QToolButton* retry = makeButton("Retry", "retry", actions);
    QToolButton* discard = makeButton("Delete Incomplete", "discard", actions);
    QToolButton* folder = makeButton("Open folder", "folder", actions);
    layout->addWidget(cancel);
    layout->addWidget(retry);
    layout->addWidget(discard);
    layout->addWidget(folder);
    m_tree->setItemWidget(row, ColActions, actions);
    connect(cancel, &QToolButton::clicked, this, [this, itemId]() { m_manager->cancel(itemId); });
    connect(retry, &QToolButton::clicked, this, [this, itemId]() { m_manager->retry(itemId); });
    connect(discard, &QToolButton::clicked, this, [this, itemId]() { m_manager->deleteIncomplete(itemId); });
    connect(folder, &QToolButton::clicked, this, [this, itemId]() {
        const DownloadManager::Item* cur = m_manager->item(itemId);
        if (!cur) {
            return;
        }
        const QString dir = cur->filePath.isEmpty() ? m_manager->outputDirFor(*cur)
                                                    : QFileInfo(cur->filePath).absolutePath();
        openFolder(dir);
    });
    Translator::instance().retranslate(actions);

    updateItem(itemId);
    if (parent) {
        parent->setExpanded(true);
    }
}

void DownloadsView::updateItem(int itemId)
{
    const DownloadManager::Item* it = m_manager->item(itemId);
    QTreeWidgetItem* row = m_itemRows.value(itemId, nullptr);
    if (!it || !row) {
        return;
    }
    row->setText(ColTitle, it->track.title);
    row->setText(ColFormat, i18n(downloadFormatLabel(it->format)));

    QString status;
    switch (it->state) {
    case DownloadManager::State::Queued:    status = i18n("Queued"); break;
    case DownloadManager::State::Running:
        status = (it->percent >= 100 || it->status.startsWith(QLatin1Char('[')))
                     ? i18n("Processing...")
                     : i18n("Downloading") + QStringLiteral(" %1%").arg(it->percent);
        break;
    case DownloadManager::State::Done:      status = i18n("Done"); break;
    case DownloadManager::State::Failed:    status = i18n("Failed"); break;
    case DownloadManager::State::Cancelled: status = i18n("Cancelled"); break;
    }
    row->setText(ColStatus, status);
    row->setToolTip(ColStatus, it->error);
    row->setToolTip(ColTitle, it->filePath.isEmpty() ? it->track.title : it->filePath);

    if (QProgressBar* bar = barOf(m_tree, row)) {
        bar->setValue(it->percent);
    }
    const bool running = it->state == DownloadManager::State::Running;
    row->setText(ColSpeed, running && it->speedBps >= 0.0
                               ? QLocale().formattedDataSize(static_cast<qint64>(it->speedBps), 1) + QStringLiteral("/s")
                               : QString());
    row->setText(ColEta, running && it->etaSec >= 0 ? ui::formatTime(it->etaSec * 1000) : QString());
    row->setTextAlignment(ColSpeed, Qt::AlignLeft | Qt::AlignVCenter);
    row->setTextAlignment(ColEta, Qt::AlignLeft | Qt::AlignVCenter);

    if (QWidget* actions = m_tree->itemWidget(row, ColActions)) {
        const bool active = it->state == DownloadManager::State::Queued || running;
        const bool retryable = it->state == DownloadManager::State::Failed
                               || it->state == DownloadManager::State::Cancelled;
        actions->findChild<QToolButton*>(QStringLiteral("cancel"))->setVisible(active);
        actions->findChild<QToolButton*>(QStringLiteral("retry"))->setVisible(retryable);
        actions->findChild<QToolButton*>(QStringLiteral("discard"))->setVisible(retryable && !it->partialFiles.isEmpty());
        actions->findChild<QToolButton*>(QStringLiteral("folder"))->setVisible(it->state == DownloadManager::State::Done);
    }
    if (it->groupId != 0) {
        updateGroup(it->groupId);
    }
}

void DownloadsView::updateGroup(int groupId)
{
    const DownloadManager::Group* g = m_manager->group(groupId);
    QTreeWidgetItem* row = m_groupRows.value(groupId, nullptr);
    if (!g || !row) {
        return;
    }
    int total = 0;
    int done = 0;
    int failed = 0;
    int active = 0;
    int percentSum = 0;
    for (const DownloadManager::Item& it : m_manager->items()) {
        if (it.groupId != groupId) {
            continue;
        }
        ++total;
        percentSum += it.percent;
        if (it.state == DownloadManager::State::Done) {
            ++done;
        } else if (it.state == DownloadManager::State::Failed) {
            ++failed;
        } else if (it.state == DownloadManager::State::Queued || it.state == DownloadManager::State::Running) {
            ++active;
        }
    }
    row->setText(ColTitle, i18n("Playlist: %1 (%2/%3)").arg(g->title).arg(done).arg(total));
    row->setText(ColFormat, i18n(downloadFormatLabel(g->format)));
    row->setText(ColStatus, active > 0 ? i18n("Downloading")
                                       : (failed > 0 ? i18n("Failed") : i18n("Done")));
    if (QProgressBar* bar = barOf(m_tree, row)) {
        bar->setValue(total > 0 ? percentSum / total : 0);
    }
    if (QWidget* actions = m_tree->itemWidget(row, ColActions)) {
        actions->findChild<QToolButton*>(QStringLiteral("cancel"))->setVisible(active > 0);
    }
}

void DownloadsView::refreshAll()
{
    for (const DownloadManager::Group& g : m_manager->groups()) {
        updateGroup(g.id);
    }
    for (const DownloadManager::Item& it : m_manager->items()) {
        updateItem(it.id);
    }
}


void DownloadsView::showContextMenu(const QPoint& pos)
{
    QTreeWidgetItem* item = m_tree->itemAt(pos);
    if (!item) {
        return;
    }
    const int id = item->data(ColTitle, Qt::UserRole).toInt();
    const DownloadManager::Item* it = m_manager->item(id);
    if (!it || !it->track.isValid()) {
        return;
    }
    const Track& t = it->track;
    const bool isFav = DatabaseManager::instance().isFavorite(t.uid());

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
    searchArtist->setEnabled(!t.artist.isEmpty());
    QAction* copyUrl = menu.addAction(i18n("Copy Track URL"));
    copyUrl->setEnabled(t.webUrl.isValid());

    QAction* chosen = menu.exec(m_tree->viewport()->mapToGlobal(pos));
    if (!chosen) {
        return;
    }
    if (chosen == play) {
        emit playFromContextRequested(t, QList<Track>{t}, 0);
    } else if (chosen == playNext) {
        emit playNextRequested(t);
    } else if (chosen == queue) {
        emit addToQueueRequested(QList<Track>{t});
    } else if (chosen == fav) {
        DatabaseManager::instance().setFavorite(t, !isFav);
    } else if (chosen == save) {
        emit saveToPlaylistRequested(QList<Track>{t});
    } else if (chosen == download) {
        emit downloadRequested(t, ConfigManager::instance().downloadFormat());
    } else if (chosen == searchArtist) {
        emit searchArtistRequested(t.artist);
    } else if (chosen == copyUrl) {
        if (QClipboard* cb = QApplication::clipboard()) {
            cb->setText(t.webUrl.toString());
        }
    }
}

} // namespace audcalc
