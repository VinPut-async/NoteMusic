package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val author: String,
    val originalAuthor: String = "",
    val description: String = "",
    val album: String = "Uncategorized",
    val filePath: String,
    val fileName: String,
    val format: String, // NBS, MIDI, OGG, OPUS, OTHER
    val nbsVersion: Int = 5, // -1 for non-NBS, 0..6 for NBS
    val durationMs: Long = 0L,
    val bpm: Float = 150f,
    val layerCount: Int = 1,
    val noteCount: Int = 0,
    val isFavorite: Boolean = false,
    val usedFallbackRepair: Boolean = false,
    val repairSummary: String = "",
    val playCount: Int = 0,
    val lastPlayedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis(),
    val sourceUrl: String = ""
)

@Entity(tableName = "play_history")
data class PlayHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val trackId: Long,
    val trackTitle: String,
    val trackAuthor: String,
    val format: String,
    val engineMode: String,
    val playedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_albums")
data class AlbumEntity(
    @PrimaryKey val name: String,
    val description: String = "",
    val accentHex: Long = 0xFF10B981,
    val isFavorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "track_albums",
    primaryKeys = ["trackId", "albumName"]
)
data class TrackAlbumCrossRef(
    val trackId: Long,
    val albumName: String
)
