package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY addedAt DESC")
    fun observeAllTracks(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isFavorite = 1 ORDER BY title ASC")
    fun observeFavorites(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TrackEntity?

    @Query("SELECT * FROM tracks WHERE filePath = :path LIMIT 1")
    suspend fun getByPath(path: String): TrackEntity?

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

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(album: AlbumEntity)

    @Query("DELETE FROM custom_albums WHERE name = :name")
    suspend fun deleteByName(name: String)
}

@Database(
    entities = [TrackEntity::class, PlayHistoryEntity::class, AlbumEntity::class],
    version = 1,
    exportSchema = false
)
abstract class NoteCraftDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun historyDao(): HistoryDao
    abstract fun albumDao(): AlbumDao

    companion object {
        @Volatile
        private var INSTANCE: NoteCraftDatabase? = null

        fun getInstance(context: Context): NoteCraftDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NoteCraftDatabase::class.java,
                    "notecraft.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
