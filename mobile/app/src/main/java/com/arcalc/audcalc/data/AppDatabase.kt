package com.arcalc.audcalc.data

import android.content.Context
import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.arcalc.audcalc.model.Track
import kotlinx.coroutines.flow.Flow
import org.json.JSONObject

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val uid: String,
    val trackJson: String,
    val addedAt: Long
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long
)

@Entity(
    tableName = "playlist_tracks",
    indices = [Index(value = ["playlistId", "position"])]
)
data class PlaylistTrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val position: Int,
    val uid: String,
    val trackJson: String
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uid: String,
    val trackJson: String,
    val playedAt: Long
)

@Entity(
    tableName = "search_history",
    indices = [Index(value = ["query"], unique = true)]
)
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    val updatedAt: Long,
    val useCount: Int = 1
)

@Entity(tableName = "lyrics_cache")
data class LyricsEntity(
    @PrimaryKey val uid: String,
    val lyricsText: String,
    val updatedAt: Long
)

@Entity(tableName = "downloaded_files")
data class DownloadRecordEntity(
    @PrimaryKey val uid: String,
    val filePath: String,
    val updatedAt: Long
)

@Entity(tableName = "playback_positions")
data class PlaybackPositionEntity(
    @PrimaryKey val uid: String,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long
)

@Entity(tableName = "track_stats")
data class TrackStatsEntity(
    @PrimaryKey val uid: String,
    val trackJson: String,
    val playCount: Int,
    val lastPlayedAt: Long
)

@Entity(tableName = "ab_loops")
data class AbLoopEntity(
    @PrimaryKey val uid: String,
    val startMs: Long,
    val endMs: Long,
    val updatedAt: Long
)

@Dao
interface AudcalcDao {
    // Favorites
    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<FavoriteEntity>>

    @Query("SELECT * FROM favorites ORDER BY addedAt DESC")
    suspend fun getFavoritesSnapshot(): List<FavoriteEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE uid = :uid)")
    suspend fun isFavorite(uid: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertFavorite(entity: FavoriteEntity)

    @Query("DELETE FROM favorites WHERE uid = :uid")
    suspend fun deleteFavorite(uid: String)

    // Playlists
    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    suspend fun getPlaylistsSnapshot(): List<PlaylistEntity>

    @Query("SELECT name FROM playlists ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getPlaylistNamesSnapshot(limit: Int): List<String>

    @Insert
    suspend fun insertPlaylist(entity: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun renamePlaylist(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun deletePlaylistTracks(playlistId: Long)

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun getPlaylistTracks(playlistId: Long): List<PlaylistTrackEntity>

    @Insert
    suspend fun insertPlaylistTrack(entity: PlaylistTrackEntity)

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun maxPlaylistPosition(playlistId: Long): Int

    // History
    @Query("SELECT * FROM history ORDER BY playedAt DESC LIMIT 200")
    fun observeHistory(): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM history ORDER BY playedAt DESC LIMIT 200")
    suspend fun getHistorySnapshot(): List<HistoryEntity>

    @Insert
    suspend fun insertHistory(entity: HistoryEntity)

    @Query("DELETE FROM history")
    suspend fun clearHistory()

    // Search History (capped at 50)
    @Query("SELECT * FROM search_history ORDER BY updatedAt DESC LIMIT 50")
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

    @Query("SELECT * FROM search_history WHERE query = :query LIMIT 1")
    suspend fun findSearchQuery(query: String): SearchHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchQuery(entity: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteSearchQuery(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()

    @Query("DELETE FROM search_history WHERE id NOT IN (SELECT id FROM search_history ORDER BY updatedAt DESC LIMIT 50)")
    suspend fun trimSearchHistory()

    // Lyrics cache
    @Query("SELECT lyricsText FROM lyrics_cache WHERE uid = :uid LIMIT 1")
    suspend fun getLyrics(uid: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putLyrics(entity: LyricsEntity)

    // Downloaded files
    @Query("SELECT filePath FROM downloaded_files WHERE uid = :uid LIMIT 1")
    suspend fun getDownloadedFile(uid: String): String?

    @Query("SELECT * FROM downloaded_files ORDER BY updatedAt DESC")
    suspend fun getAllDownloadedFiles(): List<DownloadRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putDownloadedFile(entity: DownloadRecordEntity)

    @Query("DELETE FROM downloaded_files WHERE uid = :uid")
    suspend fun deleteDownloadedFile(uid: String)

    // Smart Position Resume
    @Query("SELECT * FROM playback_positions WHERE uid = :uid LIMIT 1")
    suspend fun getPlaybackPosition(uid: String): PlaybackPositionEntity?

    @Query("SELECT * FROM playback_positions ORDER BY updatedAt DESC LIMIT 500")
    suspend fun getAllPlaybackPositions(): List<PlaybackPositionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaybackPosition(entity: PlaybackPositionEntity)

    // Most Played / Track Stats (v4.0)
    @Query("SELECT * FROM track_stats ORDER BY playCount DESC, lastPlayedAt DESC LIMIT 100")
    fun observeMostPlayed(): Flow<List<TrackStatsEntity>>

    @Query("SELECT * FROM track_stats WHERE uid = :uid LIMIT 1")
    suspend fun getTrackStats(uid: String): TrackStatsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrackStats(entity: TrackStatsEntity)

    @Query("DELETE FROM track_stats")
    suspend fun clearTrackStats()

    // A-B Loops (v4.0)
    @Query("SELECT * FROM ab_loops WHERE uid = :uid LIMIT 1")
    suspend fun getAbLoop(uid: String): AbLoopEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAbLoop(entity: AbLoopEntity)

    @Query("DELETE FROM ab_loops WHERE uid = :uid")
    suspend fun deleteAbLoop(uid: String)
}

@Database(
    entities = [
        FavoriteEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        HistoryEntity::class,
        SearchHistoryEntity::class,
        LyricsEntity::class,
        DownloadRecordEntity::class,
        PlaybackPositionEntity::class,
        TrackStatsEntity::class,
        AbLoopEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AudcalcDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playback_positions` (
                        `uid` TEXT NOT NULL,
                        `positionMs` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`uid`)
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `track_stats` (
                        `uid` TEXT NOT NULL,
                        `trackJson` TEXT NOT NULL,
                        `playCount` INTEGER NOT NULL,
                        `lastPlayedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`uid`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `ab_loops` (
                        `uid` TEXT NOT NULL,
                        `startMs` INTEGER NOT NULL,
                        `endMs` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`uid`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun get(context: Context): AppDatabase = INSTANCE ?: synchronized(this) {
            INSTANCE ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "audcalc.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
                .also { INSTANCE = it }
        }

        fun trackFromJsonString(json: String): Track? = runCatching {
            val t = Track.fromJson(JSONObject(json))
            if (t.id.isNotEmpty() && t.title.isNotEmpty()) t else null
        }.getOrNull()
    }
}
