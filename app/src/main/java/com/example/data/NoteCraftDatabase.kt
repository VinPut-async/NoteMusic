package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY addedAt DESC")
    fun observeAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isFavorite = 1 ORDER BY title ASC")
    fun observeFavorites(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE playCount > 0 ORDER BY playCount DESC, lastPlayedAt DESC LIMIT 10")
    fun observeMostPlayed(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TrackEntity?

    @Query("SELECT * FROM tracks WHERE filePath = :path LIMIT 1")
    suspend fun getByPath(path: String): TrackEntity?

    @Query("SELECT * FROM tracks ORDER BY addedAt DESC")
    suspend fun getAllOnce(): List<TrackEntity>

    @Query("SELECT COUNT(*) FROM tracks")
    suspend fun countTracks(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(track: TrackEntity): Long

    @Query("UPDATE tracks SET isFavorite = :fav WHERE id = :id")
    suspend fun setFavorite(id: Long, fav: Boolean)

    @Query("UPDATE tracks SET album = :album WHERE id = :id")
    suspend fun updateAlbum(id: Long, album: String)

    @Query("UPDATE tracks SET playCount = playCount + 1, lastPlayedAt = :now WHERE id = :id")
    suspend fun recordPlay(id: Long, now: Long)

    @Query("UPDATE tracks SET filePath = :newPath, fileName = :newName, nbsVersion = 5, usedFallbackRepair = 0, repairSummary = :summary WHERE id = :id")
    suspend fun markConvertedToV5(id: Long, newPath: String, newName: String, summary: String)

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM play_history ORDER BY playedAt DESC LIMIT 100")
    fun observeHistory(): Flow<List<PlayHistoryEntity>>

    @Query("SELECT * FROM play_history ORDER BY playedAt DESC LIMIT 100")
    suspend fun getAllOnce(): List<PlayHistoryEntity>

    @Insert
    suspend fun insert(entry: PlayHistoryEntity)

    @Query("DELETE FROM play_history")
    suspend fun clearAll()

    @Query("DELETE FROM play_history WHERE trackId = :trackId")
    suspend fun deleteForTrack(trackId: Long)
}

@Dao
interface AlbumDao {
    @Query("SELECT * FROM custom_albums ORDER BY name ASC")
    fun observeAlbums(): Flow<List<AlbumEntity>>

    @Query("SELECT * FROM custom_albums ORDER BY name ASC")
    suspend fun getAllOnce(): List<AlbumEntity>

    @Query("SELECT * FROM custom_albums WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): AlbumEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(album: AlbumEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(album: AlbumEntity)

    @Query("UPDATE custom_albums SET isFavorite = :fav WHERE name = :name")
    suspend fun setFavorite(name: String, fav: Boolean)

    @Query("DELETE FROM custom_albums WHERE name = :name")
    suspend fun deleteByName(name: String)
}

@Dao
interface TrackAlbumDao {
    @Query("SELECT * FROM track_albums")
    fun observeAll(): Flow<List<TrackAlbumCrossRef>>

    @Query("SELECT * FROM track_albums")
    suspend fun getAllOnce(): List<TrackAlbumCrossRef>

    @Query("SELECT albumName FROM track_albums WHERE trackId = :trackId")
    suspend fun getAlbumsForTrack(trackId: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(ref: TrackAlbumCrossRef)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(refs: List<TrackAlbumCrossRef>)

    @Query("DELETE FROM track_albums WHERE trackId = :trackId")
    suspend fun deleteForTrack(trackId: Long)

    @Query("DELETE FROM track_albums WHERE albumName = :albumName")
    suspend fun deleteForAlbum(albumName: String)
}

@Database(
    entities = [
        TrackEntity::class,
        PlayHistoryEntity::class,
        AlbumEntity::class,
        TrackAlbumCrossRef::class
    ],
    version = 2,
    exportSchema = false
)
abstract class NoteCraftDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun historyDao(): HistoryDao
    abstract fun albumDao(): AlbumDao
    abstract fun trackAlbumDao(): TrackAlbumDao

    companion object {
        @Volatile
        private var INSTANCE: NoteCraftDatabase? = null

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE custom_albums ADD COLUMN isFavorite INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS track_albums (
                        trackId INTEGER NOT NULL,
                        albumName TEXT NOT NULL,
                        PRIMARY KEY(trackId, albumName)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO track_albums (trackId, albumName)
                    SELECT id, album FROM tracks WHERE album != ''
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): NoteCraftDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NoteCraftDatabase::class.java,
                    "notecraft.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
