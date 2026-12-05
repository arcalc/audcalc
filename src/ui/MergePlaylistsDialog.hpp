#pragma once

#include <QDialog>
#include <QList>

#include <memory>

#include "core/Track.hpp"
#include "providers/SearchAggregator.hpp"

class QLabel;
class QLineEdit;
class QPlainTextEdit;
class QPushButton;
class QTreeWidget;

namespace audcalc {

// Fetches playlists from several links (YouTube, YouTube Music, SoundCloud, Spotify; mixed
// freely), removes duplicates, lets the user reorder and remove tracks, then saves the result
// as a local playlist, plays it, or downloads it.
class MergePlaylistsDialog : public QDialog {
    Q_OBJECT

public:
    explicit MergePlaylistsDialog(SearchAggregator* aggregator, QWidget* parent = nullptr);
    ~MergePlaylistsDialog() override;

signals:
    void playRequested(const QList<audcalc::Track>& tracks);
    void downloadRequested(const QString& title, const QList<audcalc::Track>& tracks);

private:
    void fetch();
    void showMerged(const QList<QList<Track>>& groups, const QStringList& errors);
    void moveSelected(int delta);
    void removeSelected();
    void saveAsPlaylist();
    QString playlistName() const;

    SearchAggregator* m_aggregator = nullptr;
    QPlainTextEdit*   m_urls = nullptr;
    QPushButton*      m_fetchButton = nullptr;
    QLabel*           m_status = nullptr;
    QTreeWidget*      m_tree = nullptr;
    QLineEdit*        m_name = nullptr;
    QList<quint64>    m_inspectIds;
    std::shared_ptr<bool> m_alive;
};

} // namespace audcalc
