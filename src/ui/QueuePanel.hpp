#pragma once

#include <QWidget>

#include "core/QueueManager.hpp"

class QLabel;
class QListWidget;
class QPushButton;
class QToolButton;

namespace audcalc {

// Right-hand play queue: mixed-source list with source badges, durations, the
// active track highlighted, drag or button reordering, remove and clear.
class QueuePanel : public QWidget {
    Q_OBJECT

public:
    explicit QueuePanel(QueueManager* queue, QWidget* parent = nullptr);

signals:
    void playIndexRequested(int index);
    void playNextRequested(const audcalc::Track& track);
    void addToQueueRequested(const QList<audcalc::Track>& tracks);
    void saveToPlaylistRequested(const QList<audcalc::Track>& tracks);
    void downloadRequested(const audcalc::Track& track, const QString& formatKey);
    void searchArtistRequested(const QString& artist);

private:
    void refresh();
    void moveCurrentRow(int delta);
    void removeCurrentRow();
    void cycleRepeat();
    void updateRepeatText();
    void showContextMenu(const QPoint& pos);
    QString itemText(int index, bool current) const;

    QueueManager* m_queue = nullptr;
    QListWidget*  m_list = nullptr;
    QLabel*       m_summary = nullptr;
    QToolButton*  m_up = nullptr;
    QToolButton*  m_down = nullptr;
    QToolButton*  m_remove = nullptr;
    QToolButton*  m_clear = nullptr;
    QPushButton*  m_shuffle = nullptr;
    QPushButton*  m_repeat = nullptr;
    bool          m_suppressRefresh = false;
};

} // namespace audcalc
