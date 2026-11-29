#include "core/DatabaseManager.hpp"

#include <QCoreApplication>
#include <QDateTime>
#include <QDir>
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
        QStringLiteral("CREATE TABLE IF NOT EXISTS saved_queue ("
                       "position INTEGER PRIMARY KEY, track_json TEXT NOT NULL, "
                       "is_current INTEGER NOT NULL DEFAULT 0)"),
    };
    for (const QString& sql : schema) {
        if (!execSql(sql)) {
            return false;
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

} // namespace audcalc
