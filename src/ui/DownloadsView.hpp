#pragma once

#include <QHash>
#include <QList>
#include <QWidget>

#include "core/Track.hpp"

class QPushButton;
class QTreeWidget;
class QTreeWidgetItem;

namespace audcalc {

class DownloadManager;

// The Downloads queue: live progress, speed and ETA per item, per-playlist
// overall progress, cancel / retry and "Open folder".
class DownloadsView : public QWidget {
    Q_OBJECT

public:
    explicit DownloadsView(DownloadManager* manager, QWidget* parent = nullptr);

signals:
    void playFromContextRequested(const audcalc::Track& track, const QList<audcalc::Track>& contextList, int index);
    void playNextRequested(const audcalc::Track& track);
    void addToQueueRequested(const QList<audcalc::Track>& tracks);
    void saveToPlaylistRequested(const QList<audcalc::Track>& tracks);
    void downloadRequested(const audcalc::Track& track, const QString& formatKey);
    void searchArtistRequested(const QString& artist);

private:
    void rebuild();
    void addGroupRow(int groupId);
    void addItemRow(int itemId);
    void updateItem(int itemId);
    void updateGroup(int groupId);
    void refreshAll();
    void openFolder(const QString& dir);
    void showContextMenu(const QPoint& pos);

    DownloadManager* m_manager = nullptr;
    QTreeWidget*     m_tree = nullptr;
    QPushButton*     m_openRoot = nullptr;
    QPushButton*     m_clear = nullptr;
    QHash<int, QTreeWidgetItem*> m_itemRows;
    QHash<int, QTreeWidgetItem*> m_groupRows;
};

} // namespace audcalc
