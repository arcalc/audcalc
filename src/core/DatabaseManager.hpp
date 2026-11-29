#pragma once

#include <QList>
#include <QObject>
#include <QSqlDatabase>
#include <QString>

#include <optional>

#include "core/StreamInfo.hpp"
#include "core/Track.hpp"

namespace audcalc {

struct PlaylistRow {
    qint64  id = 0;
    QString name;
    int     trackCount = 0;
};

// SQLite persistence (stream URL cache, history, playlists, saved queue).
// All calls must be made from the GUI thread.
class DatabaseManager : public QObject {
    Q_OBJECT

public:
    static DatabaseManager& instance();

    bool open();
    bool isOpen() const { return m_open; }
    QString databasePath() const { return m_path; }

    // stream_cache: uid + mode ("audio" / "video") -> direct URLs with expiry.
    void putStream(const QString& uid, const QString& mode, const StreamInfo& info);
    std::optional<StreamInfo> getStream(const QString& uid, const QString& mode) const;
    void purgeExpiredStreams();

    // history
    void addHistory(const Track& track);
    QList<Track> history(int limit = 200) const;
    void clearHistory();

    // playlists and playlist_tracks
    qint64 createPlaylist(const QString& name);
    bool renamePlaylist(qint64 id, const QString& name);
    bool deletePlaylist(qint64 id);
    QList<PlaylistRow> playlists() const;
    QList<Track> playlistTracks(qint64 playlistId) const;
    bool addTracksToPlaylist(qint64 playlistId, const QList<Track>& tracks);
    bool removeTrackFromPlaylist(qint64 playlistId, int index);

    // saved_queue
    void saveQueue(const QList<Track>& tracks, int currentIndex);
    QList<Track> loadQueue(int* currentIndex) const;

private:
    explicit DatabaseManager(QObject* parent = nullptr);
    ~DatabaseManager() override;

    QSqlDatabase db() const;
    bool execSql(const QString& sql) const;

    QString m_connection;
    QString m_path;
    bool    m_open = false;
};

} // namespace audcalc
