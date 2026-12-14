#include "core/DatabaseManager.hpp"

#include <algorithm>

#include <QCoreApplication>
#include <QDateTime>
#include <QDir>
#include <QFileInfo>
#include <QJsonArray>
#include <QJsonDocument>
#include <QSqlError>
#include <QSqlQuery>
#include <QVariant>

#include "core/ConfigManager.hpp"

namespace audcalc {

namespace {

constexpr int kMaxHistory = 500;

QString trackToText(const Track& track)
{
    return QString::fromUtf8(QJsonDocument(track.toJson()).toJson(QJsonDocument::Compact));
}

Track trackFromText(const QString& text)
{
    return Track::fromJson(QJsonDocument::fromJson(text.toUtf8()).object());
}

QString headersToText(const QStringList& headers)
{
    QJsonArray arr;
    for (const QString& h : headers) {
        arr.append(h);
    }
    return QString::fromUtf8(QJsonDocument(arr).toJson(QJsonDocument::Compact));
}

QStringList headersFromText(const QString& text)
{
    QStringList out;
    const QJsonArray arr = QJsonDocument::fromJson(text.toUtf8()).array();
    for (const QJsonValue& v : arr) {
        out.append(v.toString());
    }
    return out;
}

void logError(const QSqlQuery& q)
{
    qWarning("audcalc: SQL error: %s", qPrintable(q.lastError().text()));
}

} // namespace

DatabaseManager& DatabaseManager::instance()
{
    static DatabaseManager* inst = new DatabaseManager(QCoreApplication::instance());
    return *inst;
}

DatabaseManager::DatabaseManager(QObject* parent)
    : QObject(parent)
    , m_connection(QStringLiteral("audcalc"))
{
}

DatabaseManager::~DatabaseManager()
{
    if (m_open) {
        {
            QSqlDatabase d = QSqlDatabase::database(m_connection, false);
            if (d.isOpen()) {
                d.close();
            }
        }
        QSqlDatabase::removeDatabase(m_connection);
    }
}

QSqlDatabase DatabaseManager::db() const
{
    return QSqlDatabase::database(m_connection);
}

bool DatabaseManager::execSql(const QString& sql) const
{
    QSqlQuery q(db());
    if (!q.exec(sql)) {
        logError(q);
        return false;
    }
    return true;
}

bool DatabaseManager::open()
{
    if (m_open) {
        return true;
    }
    if (!QSqlDatabase::isDriverAvailable(QStringLiteral("QSQLITE"))) {
        qWarning("audcalc: the Qt SQLite driver is not available; history and playlists are disabled");
        return false;
    }

    QDir().mkpath(ConfigManager::cacheDir());
    m_path = ConfigManager::cacheDir() + QStringLiteral("/audcalc.db");

    {
        QSqlDatabase d = QSqlDatabase::addDatabase(QStringLiteral("QSQLITE"), m_connection);
        d.setDatabaseName(m_path);
        if (!d.open()) {
            qWarning("audcalc: cannot open %s: %s", qPrintable(m_path), qPrintable(d.lastError().text()));
        } else {
            m_open = true;
        }
    }
    if (!m_open) {
        QSqlDatabase::removeDatabase(m_connection);
        return false;
    }

    execSql(QStringLiteral("PRAGMA busy_timeout=5000"));
    execSql(QStringLiteral("PRAGMA journal_mode=WAL"));
    execSql(QStringLiteral("PRAGMA synchronous=NORMAL"));

    const QStringList schema = {
        QStringLiteral("CREATE TABLE IF NOT EXISTS stream_cache ("
                       "uid TEXT NOT NULL, mode TEXT NOT NULL, video_url TEXT, audio_url TEXT, "
                       "headers TEXT, duration_ms INTEGER NOT NULL DEFAULT 0, expires_at INTEGER NOT NULL, "
                       "PRIMARY KEY (uid, mode))"),
        QStringLiteral("CREATE TABLE IF NOT EXISTS history ("
                       "id INTEGER PRIMARY KEY AUTOINCREMENT, uid TEXT NOT NULL, "
                       "track_json TEXT NOT NULL, played_at INTEGER NOT NULL)"),
        QStringLiteral("CREATE TABLE IF NOT EXISTS playlists ("
                       "id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, created_at INTEGER NOT NULL)"),
        QStringLiteral("CREATE TABLE IF NOT EXISTS playlist_tracks ("
                       "id INTEGER PRIMARY KEY AUTOINCREMENT, playlist_id INTEGER NOT NULL, "
                       "position INTEGER NOT NULL, uid TEXT NOT NULL, track_json TEXT NOT NULL)"),
        QStringLiteral("CREATE INDEX IF NOT EXISTS idx_playlist_tracks ON playlist_tracks(playlist_id, position)"),
        QStringLiteral("CREATE TABLE IF NOT EXISTS lyrics_cache ("
                       "uid TEXT PRIMARY KEY, lyrics_text TEXT NOT NULL, updated_at INTEGER NOT NULL)"),
        QStringLiteral("CREATE TABLE IF NOT EXISTS saved_queue ("
                       "position INTEGER PRIMARY KEY, track_json TEXT NOT NULL, "
                       "is_current INTEGER NOT NULL DEFAULT 0)"),
        QStringLiteral("CREATE TABLE IF NOT EXISTS favorites ("
                       "uid TEXT PRIMARY KEY, track_json TEXT NOT NULL, added_at INTEGER NOT NULL)"),
        QStringLiteral("CREATE TABLE IF NOT EXISTS search_history ("
                       "id INTEGER PRIMARY KEY AUTOINCREMENT, query TEXT UNIQUE NOT NULL, "
                       "updated_at INTEGER NOT NULL, use_count INTEGER NOT NULL DEFAULT 1)"),
        QStringLiteral("CREATE TABLE IF NOT EXISTS downloaded_files ("
                       "uid TEXT PRIMARY KEY, file_path TEXT NOT NULL, updated_at INTEGER NOT NULL)"),
        QStringLiteral("CREATE TABLE IF NOT EXISTS ab_loops ("
                       "uid TEXT PRIMARY KEY, start_ms INTEGER NOT NULL, "
                       "end_ms INTEGER NOT NULL, label TEXT, updated_at INTEGER NOT NULL)"),
        QStringLiteral("CREATE TABLE IF NOT EXISTS track_stats ("
                       "uid TEXT PRIMARY KEY, source INTEGER NOT NULL DEFAULT 0, "
                       "track_json TEXT NOT NULL, play_count INTEGER NOT NULL DEFAULT 0, "
                       "total_ms INTEGER NOT NULL DEFAULT 0, last_played INTEGER NOT NULL)"),
    };
    for (const QString& sql : schema) {
        if (!execSql(sql)) {
            return false;
        }
    }
    // Idempotent migration if upgrading from an older search_history table
    {
        QSqlQuery info(db());
        if (info.exec(QStringLiteral("PRAGMA table_info(search_history)"))) {
            bool hasUpdatedAt = false;
            bool hasUseCount = false;
            while (info.next()) {
                const QString col = info.value(1).toString();
                if (col == QLatin1String("updated_at")) hasUpdatedAt = true;
                if (col == QLatin1String("use_count")) hasUseCount = true;
            }
            if (!hasUpdatedAt) {
                execSql(QStringLiteral("ALTER TABLE search_history ADD COLUMN updated_at INTEGER NOT NULL DEFAULT 0"));
                execSql(QStringLiteral("UPDATE search_history SET updated_at = searched_at WHERE updated_at = 0"));
            }
            if (!hasUseCount) {
                execSql(QStringLiteral("ALTER TABLE search_history ADD COLUMN use_count INTEGER NOT NULL DEFAULT 1"));
            }
        }
    }
    return true;
}

// ---- stream cache ---------------------------------------------------------

void DatabaseManager::putStream(const QString& uid, const QString& mode, const StreamInfo& info)
{
    if (!m_open || !info.isValid()) {
        return;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("INSERT OR REPLACE INTO stream_cache "
                             "(uid, mode, video_url, audio_url, headers, duration_ms, expires_at) "
                             "VALUES (?, ?, ?, ?, ?, ?, ?)"));
    q.addBindValue(uid);
    q.addBindValue(mode);
    q.addBindValue(info.videoUrl);
    q.addBindValue(info.audioUrl);
    q.addBindValue(headersToText(info.httpHeaders));
    q.addBindValue(static_cast<qlonglong>(info.durationMs));
    q.addBindValue(static_cast<qlonglong>(info.expiresAt));
    if (!q.exec()) {
        logError(q);
    }
}

std::optional<StreamInfo> DatabaseManager::getStream(const QString& uid, const QString& mode) const
{
    if (!m_open) {
        return std::nullopt;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("SELECT video_url, audio_url, headers, duration_ms, expires_at "
                             "FROM stream_cache WHERE uid = ? AND mode = ? AND expires_at > ?"));
    q.addBindValue(uid);
    q.addBindValue(mode);
    q.addBindValue(static_cast<qlonglong>(QDateTime::currentSecsSinceEpoch()));
    if (!q.exec()) {
        logError(q);
        return std::nullopt;
    }
    if (!q.next()) {
        return std::nullopt;
    }
    StreamInfo info;
    info.videoUrl    = q.value(0).toString();
    info.audioUrl    = q.value(1).toString();
    info.httpHeaders = headersFromText(q.value(2).toString());
    info.durationMs  = q.value(3).toLongLong();
    info.expiresAt   = q.value(4).toLongLong();
    if (!info.isValid()) {
        return std::nullopt;
    }
    return info;
}

void DatabaseManager::purgeExpiredStreams()
{
    if (!m_open) {
        return;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("DELETE FROM stream_cache WHERE expires_at <= ?"));
    q.addBindValue(static_cast<qlonglong>(QDateTime::currentSecsSinceEpoch()));
    if (!q.exec()) {
        logError(q);
    }
}

// ---- history --------------------------------------------------------------

void DatabaseManager::addHistory(const Track& track)
{
    if (!m_open || !track.isValid()) {
        return;
    }
    QSqlQuery del(db());
    del.prepare(QStringLiteral("DELETE FROM history WHERE uid = ?"));
    del.addBindValue(track.uid());
    if (!del.exec()) {
        logError(del);
    }

    QSqlQuery ins(db());
    ins.prepare(QStringLiteral("INSERT INTO history (uid, track_json, played_at) VALUES (?, ?, ?)"));
    ins.addBindValue(track.uid());
    ins.addBindValue(trackToText(track));
    ins.addBindValue(static_cast<qlonglong>(QDateTime::currentSecsSinceEpoch()));
    if (!ins.exec()) {
        logError(ins);
    }

    QSqlQuery trim(db());
    trim.prepare(QStringLiteral("DELETE FROM history WHERE id NOT IN "
                                "(SELECT id FROM history ORDER BY id DESC LIMIT ?)"));
    trim.addBindValue(kMaxHistory);
    if (!trim.exec()) {
        logError(trim);
    }
}

QList<Track> DatabaseManager::history(int limit) const
{
    QList<Track> out;
    if (!m_open) {
        return out;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("SELECT track_json FROM history ORDER BY id DESC LIMIT ?"));
    q.addBindValue(limit);
    if (!q.exec()) {
        logError(q);
        return out;
    }
    while (q.next()) {
        const Track t = trackFromText(q.value(0).toString());
        if (t.isValid()) {
            out.append(t);
        }
    }
    return out;
}

void DatabaseManager::clearHistory()
{
    if (m_open) {
        execSql(QStringLiteral("DELETE FROM history"));
    }
}

// ---- playlists ------------------------------------------------------------

qint64 DatabaseManager::createPlaylist(const QString& name)
{
    if (!m_open || name.trimmed().isEmpty()) {
        return 0;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("INSERT INTO playlists (name, created_at) VALUES (?, ?)"));
    q.addBindValue(name.trimmed());
    q.addBindValue(static_cast<qlonglong>(QDateTime::currentSecsSinceEpoch()));
    if (!q.exec()) {
        logError(q);
        return 0;
    }
    return q.lastInsertId().toLongLong();
}

bool DatabaseManager::renamePlaylist(qint64 id, const QString& name)
{
    if (!m_open || name.trimmed().isEmpty()) {
        return false;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("UPDATE playlists SET name = ? WHERE id = ?"));
    q.addBindValue(name.trimmed());
    q.addBindValue(static_cast<qlonglong>(id));
    if (!q.exec()) {
        logError(q);
        return false;
    }
    return true;
}

bool DatabaseManager::deletePlaylist(qint64 id)
{
    if (!m_open) {
        return false;
    }
    QSqlDatabase d = db();
    d.transaction();
    bool ok = true;
    {
        QSqlQuery q1(d);
        q1.prepare(QStringLiteral("DELETE FROM playlist_tracks WHERE playlist_id = ?"));
        q1.addBindValue(static_cast<qlonglong>(id));
        ok = q1.exec() && ok;
        QSqlQuery q2(d);
        q2.prepare(QStringLiteral("DELETE FROM playlists WHERE id = ?"));
        q2.addBindValue(static_cast<qlonglong>(id));
        ok = q2.exec() && ok;
    }
    if (ok) {
        d.commit();
    } else {
        d.rollback();
    }
    return ok;
}

QList<PlaylistRow> DatabaseManager::playlists() const
{
    QList<PlaylistRow> out;
    if (!m_open) {
        return out;
    }
    QSqlQuery q(db());
    if (!q.exec(QStringLiteral("SELECT p.id, p.name, "
                               "(SELECT COUNT(*) FROM playlist_tracks t WHERE t.playlist_id = p.id) "
                               "FROM playlists p ORDER BY p.name COLLATE NOCASE"))) {
        logError(q);
        return out;
    }
    while (q.next()) {
        PlaylistRow row;
        row.id = q.value(0).toLongLong();
        row.name = q.value(1).toString();
        row.trackCount = q.value(2).toInt();
        out.append(row);
    }
    return out;
}

QList<Track> DatabaseManager::playlistTracks(qint64 playlistId) const
{
    QList<Track> out;
    if (!m_open) {
        return out;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("SELECT track_json FROM playlist_tracks WHERE playlist_id = ? "
                             "ORDER BY position, id"));
    q.addBindValue(static_cast<qlonglong>(playlistId));
    if (!q.exec()) {
        logError(q);
        return out;
    }
    while (q.next()) {
        const Track t = trackFromText(q.value(0).toString());
        if (t.isValid()) {
            out.append(t);
        }
    }
    return out;
}

bool DatabaseManager::addTracksToPlaylist(qint64 playlistId, const QList<Track>& tracks)
{
    if (!m_open || playlistId <= 0 || tracks.isEmpty()) {
        return false;
    }
    QSqlDatabase d = db();
    d.transaction();
    bool ok = true;
    {
        qlonglong next = 0;
        QSqlQuery pos(d);
        pos.prepare(QStringLiteral("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks "
                                   "WHERE playlist_id = ?"));
        pos.addBindValue(static_cast<qlonglong>(playlistId));
        if (pos.exec() && pos.next()) {
            next = pos.value(0).toLongLong();
        }
        for (const Track& t : tracks) {
            if (!t.isValid()) {
                continue;
            }
            QSqlQuery ins(d);
            ins.prepare(QStringLiteral("INSERT INTO playlist_tracks (playlist_id, position, uid, track_json) "
                                       "VALUES (?, ?, ?, ?)"));
            ins.addBindValue(static_cast<qlonglong>(playlistId));
            ins.addBindValue(next++);
            ins.addBindValue(t.uid());
            ins.addBindValue(trackToText(t));
            ok = ins.exec() && ok;
        }
    }
    if (ok) {
        d.commit();
    } else {
        d.rollback();
    }
    return ok;
}

bool DatabaseManager::removeTrackFromPlaylist(qint64 playlistId, int index)
{
    if (!m_open || index < 0) {
        return false;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("DELETE FROM playlist_tracks WHERE id = ("
                             "SELECT id FROM playlist_tracks WHERE playlist_id = ? "
                             "ORDER BY position, id LIMIT 1 OFFSET ?)"));
    q.addBindValue(static_cast<qlonglong>(playlistId));
    q.addBindValue(index);
    if (!q.exec()) {
        logError(q);
        return false;
    }
    return true;
}

// ---- saved queue ----------------------------------------------------------

void DatabaseManager::saveQueue(const QList<Track>& tracks, int currentIndex)
{
    if (!m_open) {
        return;
    }
    QSqlDatabase d = db();
    d.transaction();
    bool ok = true;
    {
        QSqlQuery del(d);
        ok = del.exec(QStringLiteral("DELETE FROM saved_queue")) && ok;
        for (int i = 0; i < tracks.size(); ++i) {
            QSqlQuery ins(d);
            ins.prepare(QStringLiteral("INSERT INTO saved_queue (position, track_json, is_current) "
                                       "VALUES (?, ?, ?)"));
            ins.addBindValue(i);
            ins.addBindValue(trackToText(tracks.at(i)));
            ins.addBindValue(i == currentIndex ? 1 : 0);
            ok = ins.exec() && ok;
        }
    }
    if (ok) {
        d.commit();
    } else {
        d.rollback();
    }
}

QList<Track> DatabaseManager::loadQueue(int* currentIndex) const
{
    QList<Track> out;
    if (currentIndex) {
        *currentIndex = -1;
    }
    if (!m_open) {
        return out;
    }
    QSqlQuery q(db());
    if (!q.exec(QStringLiteral("SELECT track_json, is_current FROM saved_queue ORDER BY position"))) {
        logError(q);
        return out;
    }
    while (q.next()) {
        const Track t = trackFromText(q.value(0).toString());
        if (!t.isValid()) {
            continue;
        }
        if (currentIndex && q.value(1).toInt() == 1) {
            *currentIndex = static_cast<int>(out.size());
        }
        out.append(t);
    }
    return out;
}


// ---- favorites ------------------------------------------------------------

void DatabaseManager::setFavorite(const Track& track, bool favorite)
{
    if (!m_open || !track.isValid()) {
        return;
    }
    QSqlQuery q(db());
    if (favorite) {
        q.prepare(QStringLiteral("INSERT OR REPLACE INTO favorites (uid, track_json, added_at) VALUES (?, ?, ?)"));
        q.addBindValue(track.uid());
        q.addBindValue(trackToText(track));
        q.addBindValue(static_cast<qlonglong>(QDateTime::currentSecsSinceEpoch()));
    } else {
        q.prepare(QStringLiteral("DELETE FROM favorites WHERE uid = ?"));
        q.addBindValue(track.uid());
    }
    if (!q.exec()) {
        logError(q);
        return;
    }
    emit favoritesChanged();
}

bool DatabaseManager::isFavorite(const QString& uid) const
{
    if (!m_open || uid.isEmpty()) {
        return false;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("SELECT 1 FROM favorites WHERE uid = ? LIMIT 1"));
    q.addBindValue(uid);
    if (!q.exec()) {
        logError(q);
        return false;
    }
    return q.next();
}

QList<Track> DatabaseManager::favorites() const
{
    QList<Track> out;
    if (!m_open) {
        return out;
    }
    QSqlQuery q(db());
    if (!q.exec(QStringLiteral("SELECT track_json FROM favorites ORDER BY added_at DESC"))) {
        logError(q);
        return out;
    }
    while (q.next()) {
        const Track t = trackFromText(q.value(0).toString());
        if (t.isValid()) {
            out.append(t);
        }
    }
    return out;
}

QSet<QString> DatabaseManager::favoriteUids() const
{
    QSet<QString> out;
    if (!m_open) {
        return out;
    }
    QSqlQuery q(db());
    if (!q.exec(QStringLiteral("SELECT uid FROM favorites"))) {
        logError(q);
        return out;
    }
    while (q.next()) {
        out.insert(q.value(0).toString());
    }
    return out;
}

// ---- search history -------------------------------------------------------

void DatabaseManager::addSearchQuery(const QString& query)
{
    const QString trimmed = query.trimmed();
    if (!m_open || trimmed.isEmpty()) {
        return;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral(
        "INSERT INTO search_history (query, updated_at, use_count) VALUES (?, ?, 1) "
        "ON CONFLICT(query) DO UPDATE SET updated_at = excluded.updated_at, use_count = use_count + 1"));
    q.addBindValue(trimmed);
    q.addBindValue(static_cast<qlonglong>(QDateTime::currentSecsSinceEpoch()));
    if (!q.exec()) {
        logError(q);
        return;
    }
    execSql(QStringLiteral("DELETE FROM search_history WHERE query NOT IN "
                           "(SELECT query FROM search_history ORDER BY updated_at DESC LIMIT 50)"));
    emit searchHistoryChanged();
}

QStringList DatabaseManager::recentSearches(int limit) const
{
    QStringList out;
    if (!m_open) {
        return out;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("SELECT query FROM search_history ORDER BY updated_at DESC LIMIT ?"));
    q.addBindValue(limit);
    if (!q.exec()) {
        logError(q);
        return out;
    }
    while (q.next()) {
        out.append(q.value(0).toString());
    }
    return out;
}

void DatabaseManager::removeSearchQuery(const QString& query)
{
    if (!m_open || query.trimmed().isEmpty()) {
        return;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("DELETE FROM search_history WHERE query = ?"));
    q.addBindValue(query.trimmed());
    if (!q.exec()) {
        logError(q);
        return;
    }
    emit searchHistoryChanged();
}

void DatabaseManager::clearSearchHistory()
{
    if (!m_open) {
        return;
    }
    execSql(QStringLiteral("DELETE FROM search_history"));
    emit searchHistoryChanged();
}

// ---- downloaded files -----------------------------------------------------

void DatabaseManager::recordDownload(const QString& uid, const QString& filePath)
{
    if (!m_open || uid.isEmpty() || filePath.isEmpty()) {
        return;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("INSERT OR REPLACE INTO downloaded_files (uid, file_path, updated_at) VALUES (?, ?, ?)"));
    q.addBindValue(uid);
    q.addBindValue(filePath);
    q.addBindValue(static_cast<qlonglong>(QDateTime::currentSecsSinceEpoch()));
    if (!q.exec()) {
        logError(q);
    }
}

QString DatabaseManager::downloadedFileFor(const QString& uid) const
{
    if (!m_open || uid.isEmpty()) {
        return QString();
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("SELECT file_path FROM downloaded_files WHERE uid = ? LIMIT 1"));
    q.addBindValue(uid);
    if (!q.exec()) {
        logError(q);
        return QString();
    }
    if (!q.next()) {
        return QString();
    }
    const QString path = q.value(0).toString();
    if (!QFileInfo::exists(path)) {
        const_cast<DatabaseManager*>(this)->removeDownloadedFile(uid);
        return QString();
    }
    return path;
}

void DatabaseManager::removeDownloadedFile(const QString& uid)
{
    if (!m_open || uid.isEmpty()) {
        return;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("DELETE FROM downloaded_files WHERE uid = ?"));
    q.addBindValue(uid);
    if (!q.exec()) {
        logError(q);
    }
}

// ---- listening stats ------------------------------------------------------

void DatabaseManager::recordPlayStats(const Track& track, qint64 listenedMs)
{
    if (!m_open || !track.isValid()) {
        return;
    }
    const qint64 now = QDateTime::currentSecsSinceEpoch();
    const qint64 clampedMs = std::max<qint64>(0, listenedMs);
    QSqlQuery q(db());
    q.prepare(QStringLiteral(
        "INSERT INTO track_stats (uid, source, track_json, play_count, total_ms, last_played) "
        "VALUES (?, ?, ?, 1, ?, ?) "
        "ON CONFLICT(uid) DO UPDATE SET "
        "track_json = excluded.track_json, "
        "play_count = play_count + 1, "
        "total_ms = total_ms + excluded.total_ms, "
        "last_played = excluded.last_played"));
    q.addBindValue(track.uid());
    q.addBindValue(static_cast<int>(track.source));
    q.addBindValue(trackToText(track));
    q.addBindValue(static_cast<qlonglong>(clampedMs));
    q.addBindValue(static_cast<qlonglong>(now));
    if (!q.exec()) {
        logError(q);
    }
}

ListeningStats DatabaseManager::listeningStats(int topLimit) const
{
    ListeningStats stats;
    if (!m_open) {
        return stats;
    }
    {
        QSqlQuery q(db());
        if (q.exec(QStringLiteral("SELECT COALESCE(SUM(play_count), 0), COALESCE(SUM(total_ms), 0) FROM track_stats"))) {
            if (q.next()) {
                stats.totalPlays = q.value(0).toInt();
                stats.totalDurationMs = q.value(1).toLongLong();
            }
        }
    }
    {
        QSqlQuery q(db());
        if (q.exec(QStringLiteral("SELECT source, COALESCE(SUM(play_count), 0) FROM track_stats GROUP BY source"))) {
            while (q.next()) {
                stats.bySource.insert(q.value(0).toInt(), q.value(1).toInt());
            }
        }
    }
    {
        QSqlQuery q(db());
        q.prepare(QStringLiteral("SELECT track_json, play_count FROM track_stats ORDER BY play_count DESC, total_ms DESC LIMIT ?"));
        q.addBindValue(topLimit);
        if (q.exec()) {
            while (q.next()) {
                const Track t = trackFromText(q.value(0).toString());
                if (t.isValid()) {
                    stats.topTracks.append({t, q.value(1).toInt()});
                }
            }
        }
    }
    return stats;
}



QList<QPair<Track, int>> DatabaseManager::mostPlayed(int limit) const
{
    return listeningStats(limit).topTracks;
}

void DatabaseManager::saveAbLoop(const QString& uid, qint64 startMs, qint64 endMs, const QString& label)
{
    if (!m_open || uid.isEmpty() || startMs < 0 || endMs <= startMs) {
        return;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral(
        "INSERT OR REPLACE INTO ab_loops (uid, start_ms, end_ms, label, updated_at) "
        "VALUES (?, ?, ?, ?, ?)"));
    q.addBindValue(uid);
    q.addBindValue(static_cast<qlonglong>(startMs));
    q.addBindValue(static_cast<qlonglong>(endMs));
    q.addBindValue(label);
    q.addBindValue(static_cast<qlonglong>(QDateTime::currentSecsSinceEpoch()));
    if (!q.exec()) {
        logError(q);
    }
}

std::optional<AbLoopRange> DatabaseManager::getAbLoop(const QString& uid) const
{
    if (!m_open || uid.isEmpty()) {
        return std::nullopt;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("SELECT start_ms, end_ms, label FROM ab_loops WHERE uid = ? LIMIT 1"));
    q.addBindValue(uid);
    if (!q.exec()) {
        logError(q);
        return std::nullopt;
    }
    if (!q.next()) {
        return std::nullopt;
    }
    AbLoopRange r;
    r.uid = uid;
    r.startMs = q.value(0).toLongLong();
    r.endMs = q.value(1).toLongLong();
    r.label = q.value(2).toString();
    return r;
}

void DatabaseManager::deleteAbLoop(const QString& uid)
{
    if (!m_open || uid.isEmpty()) {
        return;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("DELETE FROM ab_loops WHERE uid = ?"));
    q.addBindValue(uid);
    if (!q.exec()) {
        logError(q);
    }
}

// ---- lyrics cache ---------------------------------------------------------

void DatabaseManager::putLyrics(const QString& uid, const QString& lyrics)
{
    if (!m_open || uid.isEmpty() || lyrics.isEmpty()) {
        return;
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("INSERT OR REPLACE INTO lyrics_cache (uid, lyrics_text, updated_at) VALUES (?, ?, ?)"));
    q.addBindValue(uid);
    q.addBindValue(lyrics);
    q.addBindValue(static_cast<qlonglong>(QDateTime::currentSecsSinceEpoch()));
    if (!q.exec()) {
        logError(q);
    }
}

QString DatabaseManager::getLyrics(const QString& uid) const
{
    if (!m_open || uid.isEmpty()) {
        return QString();
    }
    QSqlQuery q(db());
    q.prepare(QStringLiteral("SELECT lyrics_text FROM lyrics_cache WHERE uid = ? LIMIT 1"));
    q.addBindValue(uid);
    if (!q.exec()) {
        logError(q);
        return QString();
    }
    return q.next() ? q.value(0).toString() : QString();
}

QByteArray DatabaseManager::exportBackupJson() const
{
    QJsonObject root;
    root.insert(QStringLiteral("format"), QStringLiteral("audcalc-backup"));
    root.insert(QStringLiteral("version"), QStringLiteral("4.0.0"));
    root.insert(QStringLiteral("exportedAt"), QDateTime::currentDateTimeUtc().toString(Qt::ISODate));

    QJsonArray favArr;
    for (const Track& t : favorites()) {
        favArr.append(t.toJson());
    }
    root.insert(QStringLiteral("favorites"), favArr);

    QJsonArray histArr;
    for (const Track& t : history(200)) {
        histArr.append(t.toJson());
    }
    root.insert(QStringLiteral("history"), histArr);

    QJsonArray plArr;
    for (const PlaylistRow& row : playlists()) {
        QJsonObject po;
        po.insert(QStringLiteral("name"), row.name);
        QJsonArray tracksArr;
        for (const Track& t : playlistTracks(row.id)) {
            tracksArr.append(t.toJson());
        }
        po.insert(QStringLiteral("tracks"), tracksArr);
        plArr.append(po);
    }
    root.insert(QStringLiteral("playlists"), plArr);

    return QJsonDocument(root).toJson(QJsonDocument::Indented);
}

bool DatabaseManager::importBackupJson(const QByteArray& json, QString* error)
{
    QJsonParseError err{};
    const QJsonDocument doc = QJsonDocument::fromJson(json, &err);
    if (err.error != QJsonParseError::NoError || !doc.isObject()) {
        if (error) *error = err.errorString();
        return false;
    }
    const QJsonObject root = doc.object();
    if (root.value(QStringLiteral("format")).toString() != QLatin1String("audcalc-backup")) {
        if (error) *error = QStringLiteral("Invalid backup format.");
        return false;
    }
    const QJsonArray favArr = root.value(QStringLiteral("favorites")).toArray();
    for (const QJsonValue& v : favArr) {
        const Track t = Track::fromJson(v.toObject());
        if (t.isValid()) setFavorite(t, true);
    }
    const QJsonArray histArr = root.value(QStringLiteral("history")).toArray();
    for (int i = static_cast<int>(histArr.size()) - 1; i >= 0; --i) {
        const Track t = Track::fromJson(histArr.at(i).toObject());
        if (t.isValid()) addHistory(t);
    }
    const QJsonArray plArr = root.value(QStringLiteral("playlists")).toArray();
    for (const QJsonValue& v : plArr) {
        const QJsonObject po = v.toObject();
        const QString name = po.value(QStringLiteral("name")).toString().trimmed();
        if (name.isEmpty()) continue;
        const qint64 pid = createPlaylist(name);
        if (pid > 0) {
            QList<Track> list;
            const QJsonArray tracksArr = po.value(QStringLiteral("tracks")).toArray();
            for (const QJsonValue& tv : tracksArr) {
                const Track t = Track::fromJson(tv.toObject());
                if (t.isValid()) list.append(t);
            }
            if (!list.isEmpty()) addTracksToPlaylist(pid, list);
        }
    }
    return true;
}

} // namespace audcalc
