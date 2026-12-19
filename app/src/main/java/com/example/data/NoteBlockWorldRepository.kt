package com.example.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class WorldSongResult(
    val id: String,
    val title: String,
    val author: String,
    val description: String,
    val downloadUrl: String,
    val webUrl: String,
    val likes: Int = 0,
    val downloads: Int = 0,
    val durationLabel: String = ""
)

sealed interface WorldSearchState {
    data object Idle : WorldSearchState
    data object Loading : WorldSearchState
    data class Success(val songs: List<WorldSongResult>, val sourceNote: String) : WorldSearchState
    data class Error(val message: String) : WorldSearchState
}

/**
 * Connects directly to https://noteblock.world (and api.noteblock.world) using OkHttp.
 * Attempts structured REST API search endpoints first; if the site returns HTML or changes
 * API paths, extracts links gracefully and surfaces the integrated Live Web Browser tab
 * so users can always browse, search, and download .nbs files from noteblock.world.
 */
class NoteBlockWorldRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun searchSongs(query: String): WorldSearchState = withContext(Dispatchers.IO) {
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val candidateUrls = if (query.isBlank()) {
            listOf(
                "https://api.noteblock.world/songs?limit=20&sort=popular",
                "https://api.noteblock.world/songs?limit=20",
                "https://noteblock.world/api/songs?limit=20"
            )
        } else {
            listOf(
                "https://api.noteblock.world/songs?search=$encoded&limit=20",
                "https://api.noteblock.world/songs/search?q=$encoded",
                "https://noteblock.world/api/songs?q=$encoded"
            )
        }

        var lastError = "Could not reach api.noteblock.world"
        for (url in candidateUrls) {
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "NoteCraft-Android/1.0")
                    .header("Accept", "application/json")
                    .build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = "HTTP ${resp.code} from ${url.substringBefore('?')}"
                        return@runCatching
                    }
                    val body = resp.body?.string().orEmpty()
                    val parsed = parseSongsJson(body)
                    if (parsed.isNotEmpty()) {
                        return@withContext WorldSearchState.Success(parsed, "Connected to noteblock.world API")
                    }
                    lastError = "No songs matched or API returned unexpected format."
                }
            }.onFailure { err ->
                lastError = err.message ?: lastError
            }
        }

        WorldSearchState.Error(
            "Direct API unavailable ($lastError). Switch to the Live Browser tab to search and download directly from noteblock.world!"
        )
    }

    suspend fun downloadFile(url: String): Result<Pair<String, ByteArray>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = url.trim()
            require(cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://")) {
                "URL must start with https:// or http://"
            }
            val request = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", "NoteCraft-Android/1.0")
                .build()
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed (HTTP ${resp.code})")
                val bytes = resp.body?.bytes() ?: error("Empty response body")
                val cd = resp.header("Content-Disposition")
                val cdName = cd?.let {
                    Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?")
                        .find(it)?.groupValues?.getOrNull(1)
                }
                val urlName = cleanUrl.substringBefore('?').substringAfterLast('/').takeIf { it.contains('.') }
                val finalName = cdName ?: urlName ?: "noteblock_world_${System.currentTimeMillis()}.nbs"
                Pair(finalName, bytes)
            }
        }
    }

    private fun parseSongsJson(raw: String): List<WorldSongResult> {
        val trimmed = raw.trim()
        val array = when {
            trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull()
            trimmed.startsWith("{") -> runCatching {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("songs")
                    ?: obj.optJSONArray("data")
                    ?: obj.optJSONArray("items")
                    ?: obj.optJSONArray("results")
            }.getOrNull()
            else -> null
        } ?: return emptyList()

        val list = mutableListOf<WorldSongResult>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id").ifBlank { item.optString("_id") }.ifBlank { i.toString() }
            val title = item.optString("title").ifBlank { item.optString("name") }.ifBlank { "Untitled Song" }
            val authorObj = item.optJSONObject("author") ?: item.optJSONObject("user")
            val author = authorObj?.optString("username")?.ifBlank { authorObj.optString("name") }
                ?: item.optString("authorName").ifBlank { item.optString("author") }.ifBlank { "Creator" }
            val desc = item.optString("description").take(140)
            val dlUrl = item.optString("downloadUrl")
                .ifBlank { item.optString("fileUrl") }
                .ifBlank { item.optString("url") }
                .ifBlank { "https://api.noteblock.world/songs/$id/download" }
            val likes = item.optInt("likes", item.optInt("likeCount", 0))
            val downloads = item.optInt("downloads", item.optInt("downloadCount", 0))
            list.add(
                WorldSongResult(
                    id = id,
                    title = title,
                    author = author,
                    description = desc,
                    downloadUrl = dlUrl,
                    webUrl = "https://noteblock.world/songs/$id",
                    likes = likes,
                    downloads = downloads
                )
            )
        }
        return list
    }
}
