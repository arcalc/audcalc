#pragma once

#include <QHash>
#include <QList>
#include <QObject>
#include <QPair>
#include <QSet>
#include <QSqlDatabase>
#include <QString>
#include <QStringList>

#include <optional>

#include "core/StreamInfo.hpp"
#include "core/Track.hpp"

namespace audcalc {

struct PlaylistRow {
    qint64  id = 0;
    QString name;
    int     trackCount = 0;
};

struct AbLoopRange {
    QString uid;
    qint64  startMs = -1;
    qint64  endMs = -1;
    QString label;
};

struct ListeningStats {
    int                         totalPlays = 0;
    qint64                      totalDurationMs = 0;
    QList<QPair<Track, int>>    topTracks;
    QHash<int, int>             bySource;   // static_cast<int>(Source) -> play count
};

// SQLite persistence (stream URL cache, history, playlists, favorites,
// search history, downloaded files, listening stats, saved queue).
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

    // favorites
    void setFavorite(const Track& track, bool favorite);
    bool isFavorite(const QString& uid) const;
    QList<Track> favorites() const;
    QSet<QString> favoriteUids() const;

    // search_history
    void addSearchQuery(const QString& query);
    QStringList recentSearches(int limit = 50) const;
    void removeSearchQuery(const QString& query);
    void clearSearchHistory();

    // downloaded_files (for smart local offline playback fallback)
    void recordDownload(const QString& uid, const QString& filePath);
    QString downloadedFileFor(const QString& uid) const;
    void removeDownloadedFile(const QString& uid);

    // listening statistics
    void recordPlayStats(const Track& track, qint64 listenedMs);
    ListeningStats listeningStats(int topLimit = 10) const;
    QList<QPair<Track, int>> mostPlayed(int limit = 25) const;

    // A-B loops
    void saveAbLoop(const QString& uid, qint64 startMs, qint64 endMs, const QString& label = QString());
    std::optional<AbLoopRange> getAbLoop(const QString& uid) const;
    void deleteAbLoop(const QString& uid);

    // lyrics_cache
    void putLyrics(const QString& uid, const QString& lyrics);
    QString getLyrics(const QString& uid) const;

    // saved_queue
    void saveQueue(const QList<Track>& tracks, int currentIndex);
    QList<Track> loadQueue(int* currentIndex) const;

    // cross-platform .audcalc-backup.json export / import
    QByteArray exportBackupJson() const;
    bool importBackupJson(const QByteArray& json, QString* error = nullptr);

signals:
    void favoritesChanged();
    void searchHistoryChanged();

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
