#pragma once

#include <QList>
#include <QWidget>

#include "core/Track.hpp"

class QComboBox;
class QLabel;
class QPushButton;
class QTreeWidget;

namespace audcalc {

// Saved playlists, or the listening history, as a list of tracks.
class LibraryView : public QWidget {
    Q_OBJECT

public:
    enum class Mode { Playlists, History };

    explicit LibraryView(Mode mode, QWidget* parent = nullptr);

    void refresh();

signals:
    void playNowRequested(const audcalc::Track& track);
    void playAllRequested(const QList<audcalc::Track>& tracks);
    void addToQueueRequested(const QList<audcalc::Track>& tracks);
    void downloadPlaylistRequested(const QString& title, const QList<audcalc::Track>& tracks);

private:
    void reloadPlaylists();
    void loadTracks();
    qint64 currentPlaylistId() const;
    QList<Track> selectedOrAll() const;
    void createPlaylist();
    void renamePlaylist();
    void deletePlaylist();
    void removeSelected();
    void clearHistory();
    void updateButtons();

    Mode         m_mode;
    QComboBox*   m_playlistCombo = nullptr;
    QPushButton* m_newButton = nullptr;
    QPushButton* m_renameButton = nullptr;
    QPushButton* m_deleteButton = nullptr;
    QTreeWidget* m_tree = nullptr;
    QLabel*      m_status = nullptr;
    QPushButton* m_playButton = nullptr;
    QPushButton* m_queueButton = nullptr;
    QPushButton* m_removeButton = nullptr;
    QPushButton* m_downloadPlaylistButton = nullptr;
};

} // namespace audcalc
