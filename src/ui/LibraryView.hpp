#pragma once

#include <QList>
#include <QWidget>

#include "core/Track.hpp"

class QComboBox;
class QFrame;
class QLabel;
class QPushButton;
class QTreeWidget;

namespace audcalc {

class SearchAggregator;

// Saved playlists, listening history (+ stats), or Favorites.
class LibraryView : public QWidget {
    Q_OBJECT

public:
    enum class Mode { Playlists, History, Favorites };

    explicit LibraryView(Mode mode, SearchAggregator* aggregator = nullptr, QWidget* parent = nullptr);

    void refresh();
    void highlightPlayingUid(const QString& uid);

signals:
    void playFromContextRequested(const audcalc::Track& track, const QList<audcalc::Track>& contextList, int index);
    void playNextRequested(const audcalc::Track& track);
    void addToQueueRequested(const QList<audcalc::Track>& tracks);
    void saveToPlaylistRequested(const QList<audcalc::Track>& tracks);
    void downloadRequested(const audcalc::Track& track, const QString& formatKey);
    void downloadPlaylistRequested(const QString& title, const QList<audcalc::Track>& tracks);
    void searchArtistRequested(const QString& artist);

private:
    void reloadPlaylists();
    void loadTracks();
    void refreshStats();
    qint64 currentPlaylistId() const;
    QList<Track> selectedOrAll() const;
    void createPlaylist();
    void renamePlaylist();
    void deletePlaylist();
    void removeSelected();
    void clearHistory();
    void importPlaylistFile();
    void importPlaylistUrl();
    void exportPlaylistFile();
    void showContextMenu(const QPoint& pos);
    void updateButtons();

    Mode              m_mode;
    SearchAggregator* m_aggregator = nullptr;
    QComboBox*        m_playlistCombo = nullptr;
    QPushButton*      m_newButton = nullptr;
    QPushButton*      m_renameButton = nullptr;
    QPushButton*      m_deleteButton = nullptr;
    QPushButton*      m_importButton = nullptr;
    QPushButton*      m_exportButton = nullptr;
    QFrame*           m_statsCard = nullptr;
    QLabel*           m_statsLabel = nullptr;
    QTreeWidget*      m_tree = nullptr;
    QLabel*           m_status = nullptr;
    QPushButton*      m_playButton = nullptr;
    QPushButton*      m_queueButton = nullptr;
    QPushButton*      m_removeButton = nullptr;
    QPushButton*      m_downloadPlaylistButton = nullptr;

    QList<Track>      m_visibleTracks;
    QString           m_playingUid;
};

} // namespace audcalc
