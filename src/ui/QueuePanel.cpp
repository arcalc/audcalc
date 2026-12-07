#include "ui/QueuePanel.hpp"

#include <algorithm>

#include <QAbstractItemModel>
#include <QHBoxLayout>
#include <QLabel>
#include <QApplication>
#include <QClipboard>
#include <QListWidget>
#include <QMenu>
#include <QPushButton>
#include <QTimer>
#include <QToolButton>
#include <QVBoxLayout>

#include "core/ConfigManager.hpp"
#include "core/DatabaseManager.hpp"
#include "core/Translator.hpp"
#include "ui/UiUtils.hpp"

namespace audcalc {

QueuePanel::QueuePanel(QueueManager* queue, QWidget* parent)
    : QWidget(parent)
    , m_queue(queue)
{
    setObjectName(QStringLiteral("queuePanel"));
    setMinimumWidth(300);

    auto* root = new QVBoxLayout(this);
    root->setContentsMargins(12, 16, 12, 12);
    root->setSpacing(8);

    auto* header = new QHBoxLayout;
    auto* title = new QLabel(QStringLiteral("Queue"), this);
    title->setObjectName(QStringLiteral("pageTitle"));
    header->addWidget(title);
    header->addStretch(1);
    m_shuffle = new QPushButton(QStringLiteral("Shuffle"), this);
    m_shuffle->setCheckable(true);
    m_shuffle->setChecked(m_queue->shuffleEnabled());
    m_repeat = new QPushButton(this);
    header->addWidget(m_shuffle);
    header->addWidget(m_repeat);
    root->addLayout(header);

    m_summary = new QLabel(this);
    m_summary->setObjectName(QStringLiteral("statusLabel"));
    root->addWidget(m_summary);

    m_list = new QListWidget(this);
    m_list->setAlternatingRowColors(true);
    m_list->setSelectionMode(QAbstractItemView::SingleSelection);
    m_list->setDragDropMode(QAbstractItemView::InternalMove);
    m_list->setDefaultDropAction(Qt::MoveAction);
    m_list->setUniformItemSizes(true);
    m_list->setContextMenuPolicy(Qt::CustomContextMenu);
    connect(m_list, &QListWidget::customContextMenuRequested, this, [this](const QPoint& pos) { showContextMenu(pos); });
    root->addWidget(m_list, 1);

    auto* buttons = new QHBoxLayout;
    m_up = new QToolButton(this);
    m_up->setText(QStringLiteral("Up"));
    m_down = new QToolButton(this);
    m_down->setText(QStringLiteral("Down"));
    m_remove = new QToolButton(this);
    m_remove->setText(QStringLiteral("Remove"));
    m_clear = new QToolButton(this);
    m_clear->setText(QStringLiteral("Clear"));
    buttons->addWidget(m_up);
    buttons->addWidget(m_down);
    buttons->addWidget(m_remove);
    buttons->addStretch(1);
    buttons->addWidget(m_clear);
    root->addLayout(buttons);

    connect(m_queue, &QueueManager::queueChanged, this, [this]() {
        if (!m_suppressRefresh) {
            refresh();
        }
    });
    connect(m_queue, &QueueManager::currentIndexChanged, this, [this](int) {
        if (!m_suppressRefresh) {
            refresh();
        }
    });
    connect(m_queue, &QueueManager::shuffleChanged, this, [this](bool on) { m_shuffle->setChecked(on); });
    connect(m_queue, &QueueManager::repeatModeChanged, this, [this](RepeatMode) { updateRepeatText(); });

    connect(m_shuffle, &QPushButton::toggled, this, [this](bool on) { m_queue->setShuffle(on); });
    connect(m_repeat, &QPushButton::clicked, this, [this]() { cycleRepeat(); });
    connect(m_list, &QListWidget::itemDoubleClicked, this, [this](QListWidgetItem* item) {
        emit playIndexRequested(m_list->row(item));
    });
    connect(m_up, &QToolButton::clicked, this, [this]() { moveCurrentRow(-1); });
    connect(m_down, &QToolButton::clicked, this, [this]() { moveCurrentRow(1); });
    connect(m_remove, &QToolButton::clicked, this, [this]() { removeCurrentRow(); });
    connect(m_clear, &QToolButton::clicked, this, [this]() { m_queue->clear(); });

    // Drag and drop: apply the move to the queue, then rebuild the list.
    connect(m_list->model(), &QAbstractItemModel::rowsMoved, this,
            [this](const QModelIndex&, int start, int end, const QModelIndex&, int row) {
                if (start == end) {
                    const int to = row > start ? row - 1 : row;
                    m_suppressRefresh = true;
                    m_queue->move(start, to);
                    m_suppressRefresh = false;
                }
                QTimer::singleShot(0, this, [this]() { refresh(); });
            });

    connect(&Translator::instance(), &Translator::languageChanged, this, [this]() {
        updateRepeatText();
        refresh();
    });
    updateRepeatText();
    refresh();
}

QString QueuePanel::itemText(int index, bool current) const
{
    const Track& t = m_queue->tracks().at(index);
    QString text;
    if (current) {
        text += QString(QChar(0x25B6)) + QLatin1Char(' ');
    }
    text += QStringLiteral("[%1] %2").arg(ui::sourceBadge(t.source), t.title);
    if (!t.artist.isEmpty()) {
        text += QStringLiteral(" - ") + t.artist;
    }
    if (t.durationMs > 0) {
        text += QStringLiteral("  (%1)").arg(ui::formatTime(t.durationMs));
    }
    return text;
}

void QueuePanel::refresh()
{
    const int current = m_queue->currentIndex();
    qint64 total = 0;

    m_list->setUpdatesEnabled(false);
    m_list->clear();
    for (int i = 0; i < m_queue->count(); ++i) {
        const bool isCurrent = (i == current);
        auto* item = new QListWidgetItem(itemText(i, isCurrent), m_list);
        const Track& t = m_queue->tracks().at(i);
        item->setToolTip(QStringLiteral("%1\n%2\n%3").arg(t.title, t.artist, sourceDisplayName(t.source)));
        if (isCurrent) {
            QFont f = item->font();
            f.setBold(true);
            item->setFont(f);
        }
        total += t.durationMs;
    }
    m_list->setUpdatesEnabled(true);
    if (current >= 0 && current < m_list->count()) {
        m_list->scrollToItem(m_list->item(current));
    }

    m_summary->setText(m_queue->isEmpty()
        ? i18n("The queue is empty.")
        : i18n("%1 track(s), %2").arg(m_queue->count()).arg(ui::formatTime(total)));
    m_up->setEnabled(!m_queue->isEmpty());
    m_down->setEnabled(!m_queue->isEmpty());
    m_remove->setEnabled(!m_queue->isEmpty());
    m_clear->setEnabled(!m_queue->isEmpty());
}

void QueuePanel::moveCurrentRow(int delta)
{
    const int row = m_list->currentRow();
    const int to = row + delta;
    if (row < 0 || to < 0 || to >= m_queue->count()) {
        return;
    }
    m_queue->move(row, to);
    m_list->setCurrentRow(to);
}

void QueuePanel::removeCurrentRow()
{
    const int row = m_list->currentRow();
    if (row < 0) {
        return;
    }
    m_queue->remove(row);
    if (m_list->count() > 0) {
        m_list->setCurrentRow(std::min(row, m_list->count() - 1));
    }
}

void QueuePanel::cycleRepeat()
{
    switch (m_queue->repeatMode()) {
    case RepeatMode::Off: m_queue->setRepeatMode(RepeatMode::All); break;
    case RepeatMode::All: m_queue->setRepeatMode(RepeatMode::One); break;
    case RepeatMode::One: m_queue->setRepeatMode(RepeatMode::Off); break;
    }
}

void QueuePanel::updateRepeatText()
{
    switch (m_queue->repeatMode()) {
    case RepeatMode::Off: m_repeat->setText(i18n("Repeat: off")); break;
    case RepeatMode::All: m_repeat->setText(i18n("Repeat: all")); break;
    case RepeatMode::One: m_repeat->setText(i18n("Repeat: one")); break;
    }
}


void QueuePanel::showContextMenu(const QPoint& pos)
{
    QListWidgetItem* item = m_list->itemAt(pos);
    if (!item) {
        return;
    }
    const int row = m_list->row(item);
    if (row < 0 || row >= m_queue->count()) {
        return;
    }
    const Track t = m_queue->tracks().at(row);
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

    QAction* chosen = menu.exec(m_list->viewport()->mapToGlobal(pos));
    if (!chosen) {
        return;
    }
    if (chosen == play) {
        emit playIndexRequested(row);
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
