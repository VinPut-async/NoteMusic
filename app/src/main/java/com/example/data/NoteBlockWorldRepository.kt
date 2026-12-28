package com.example.data

import android.webkit.CookieManager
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
    data class AuthRequired(val message: String) : WorldSearchState
    data class Success(val songs: List<WorldSongResult>, val sourceNote: String) : WorldSearchState
    data class Error(val message: String) : WorldSearchState
}

/**
 * Connects directly to https://noteblock.world (and api.noteblock.world) using OkHttp,
 * syncing real session cookies collected by Android's CookieManager when the user signs in
 * via Settings (Google, GitHub, or Epic Games on noteblock.world).
 * Never injects mock songs.
 */
class NoteBlockWorldRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    fun hasSessionCookie(): Boolean {
        return runCatching {
            val cm = CookieManager.getInstance()
            val rootCookie = cm.getCookie("https://noteblock.world").orEmpty()
            val apiCookie = cm.getCookie("https://api.noteblock.world").orEmpty()
            val combined = "$rootCookie;$apiCookie"
            combined.contains("session", ignoreCase = true) ||
                combined.contains("auth", ignoreCase = true) ||
                combined.contains("token", ignoreCase = true) ||
                combined.contains("sb-", ignoreCase = true) ||
                combined.contains("next-auth", ignoreCase = true) ||
                combined.contains("connect.sid", ignoreCase = true)
        }.getOrDefault(false)
    }

    fun clearSessionCookies() {
        runCatching {
            val cm = CookieManager.getInstance()
            val origins = listOf("https://noteblock.world", "https://api.noteblock.world")
            for (origin in origins) {
                val existing = cm.getCookie(origin).orEmpty()
                existing.split(";").forEach { part ->
                    val key = part.substringBefore("=").trim()
                    if (key.isNotEmpty()) {
                        cm.setCookie(origin, "$key=; Max-Age=0; Path=/")
                    }
                }
            }
            cm.flush()
        }
    }

    private fun cookieHeaderFor(url: String): String? {
        return runCatching {
            val cm = CookieManager.getInstance()
            val direct = cm.getCookie(url)
            val root = cm.getCookie("https://noteblock.world")
            val merged = listOfNotNull(direct, root)
                .flatMap { it.split(";") }
                .map { it.trim() }
                .filter { it.isNotEmpty() && it.contains("=") }
                .distinctBy { it.substringBefore("=") }
                .joinToString("; ")
            merged.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    suspend fun searchSongs(query: String, requireSignInHint: Boolean): WorldSearchState = withContext(Dispatchers.IO) {
        val cookiePresent = hasSessionCookie()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val apiUrls = if (query.isBlank()) {
            listOf(
                "https://noteblock.world/api/songs?limit=25&sort=popular",
                "https://noteblock.world/api/songs?limit=25",
                "https://api.noteblock.world/songs?limit=25&sort=popular",
                "https://api.noteblock.world/songs?limit=25"
            )
        } else {
            listOf(
                "https://noteblock.world/api/songs?search=$encoded&limit=25",
                "https://noteblock.world/api/songs?q=$encoded",
                "https://api.noteblock.world/songs?search=$encoded&limit=25",
                "https://api.noteblock.world/songs/search?q=$encoded"
            )
        }

        var sawAuthChallenge = false
        var lastError = "Could not reach noteblock.world"

        for (url in apiUrls) {
            runCatching {
                val builder = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) NoteCraft/1.2")
                    .header("Accept", "application/json")
                    .header("Referer", "https://noteblock.world/")
                cookieHeaderFor(url)?.let { builder.header("Cookie", it) }

                client.newCall(builder.build()).execute().use { resp ->
                    if (resp.code == 401 || resp.code == 403) {
                        sawAuthChallenge = true
                        lastError = "Sign-in required (HTTP ${resp.code})"
                        return@runCatching
                    }
                    if (!resp.isSuccessful) {
                        lastError = "HTTP ${resp.code} from ${url.substringBefore('?')}"
                        return@runCatching
                    }
                    val body = resp.body?.string().orEmpty()
                    val parsed = parseSongsJson(body)
                    if (parsed.isNotEmpty()) {
                        return@withContext WorldSearchState.Success(
                            songs = parsed,
                            sourceNote = "Connected to noteblock.world"
                        )
                    }
                }
            }.onFailure { err ->
                lastError = err.message ?: lastError
            }
        }

        // Fallback: fetch real song pages from https://noteblock.world HTML (respecting session cookies)
        val htmlUrls = if (query.isBlank()) {
            listOf("https://noteblock.world/songs", "https://noteblock.world")
        } else {
            listOf(
                "https://noteblock.world/songs?q=$encoded",
                "https://noteblock.world/songs?search=$encoded",
                "https://noteblock.world/?q=$encoded"
            )
        }
        for (url in htmlUrls) {
            runCatching {
                val builder = Request.Builder()
                    .url(url)
                    .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) NoteCraft/1.2")
                    .header("Accept", "text/html,application/xhtml+xml")
                    .header("Referer", "https://noteblock.world/")
                cookieHeaderFor(url)?.let { builder.header("Cookie", it) }

                client.newCall(builder.build()).execute().use { resp ->
                    if (resp.code == 401 || resp.code == 403) {
                        sawAuthChallenge = true
                        return@runCatching
                    }
                    if (!resp.isSuccessful) return@runCatching
                    val html = resp.body?.string().orEmpty()
                    val extracted = parseSongsFromHtml(html)
                    if (extracted.isNotEmpty()) {
                        val filtered = if (query.isBlank()) extracted else {
                            extracted.filter {
                                it.title.contains(query, ignoreCase = true) ||
                                    it.author.contains(query, ignoreCase = true)
                            }.ifEmpty { extracted }
                        }
                        return@withContext WorldSearchState.Success(
                            songs = filtered,
                            sourceNote = "Loaded from noteblock.world web catalog"
                        )
                    }
                }
            }
        }

        if (!cookiePresent && (sawAuthChallenge || requireSignInHint)) {
            return@withContext WorldSearchState.AuthRequired(
                "Sign in to your noteblock.world account in Settings (Google, GitHub, or Epic Games) so NoteCraft can load songs directly."
            )
        }

        if (sawAuthChallenge) {
            return@withContext WorldSearchState.AuthRequired(
                "Your noteblock.world session needs to be refreshed. Open Settings to sign in again with Google, GitHub, or Epic Games."
            )
        }

        WorldSearchState.Error(
            "Direct catalog unavailable ($lastError). Try signing in via Settings or open the Live Browser tab."
        )
    }

    suspend fun downloadFile(url: String): Result<Pair<String, ByteArray>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = url.trim()
            require(cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://")) {
                "URL must start with https:// or http://"
            }
            val builder = Request.Builder()
                .url(cleanUrl)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) NoteCraft/1.2")
                .header("Referer", "https://noteblock.world/")
            cookieHeaderFor(cleanUrl)?.let { builder.header("Cookie", it) }

            client.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) error("Download failed (HTTP ${resp.code})")
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                if (contentType.contains("text/html")) {
                    error("This link requires signing in or opening the song page in Live Browser.")
                }
                val body = resp.body ?: error("Empty response body")
                val maxDownloadBytes = 24 * 1024 * 1024
                if (body.contentLength() > maxDownloadBytes.toLong()) {
                    error("File exceeds 24 MB safety limit.")
                }
                val bytes = body.byteStream().use { input ->
                    val out = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > maxDownloadBytes) error("File exceeds 24 MB safety limit.")
                        out.write(buf, 0, read)
                    }
                    out.toByteArray()
                }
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
                .ifBlank { "https://noteblock.world/api/songs/$id/download" }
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

    private fun parseSongsFromHtml(html: String): List<WorldSongResult> {
        val results = mutableListOf<WorldSongResult>()
        val seenIds = mutableSetOf<String>()

        // Next.js / JSON embedded scripts often contain real song arrays
        val nextDataMatch = Regex("""<script id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
            .find(html)
        if (nextDataMatch != null) {
            val rawJson = nextDataMatch.groupValues[1]
            val parsed = parseSongsFromEmbeddedJson(rawJson)
            if (parsed.isNotEmpty()) return parsed
        }

        // Standard anchor link extraction for /songs/<id>
        val anchorRegex = Regex(
            """<a[^>]+href=["']((?:https?://noteblock\.world)?/songs/([a-zA-Z0-9_-]{3,}))["'][^>]*>(.*?)</a>""",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        anchorRegex.findAll(html).forEach { match ->
            val path = match.groupValues[1]
            val id = match.groupValues[2]
            if (id.lowercase() in setOf("new", "upload", "search", "popular", "latest", "browse")) return@forEach
            if (!seenIds.add(id)) return@forEach
            val innerText = match.groupValues[3]
                .replace(Regex("<[^>]+>"), " ")
                .replace(Regex("\\s+"), " ")
                .replace("&amp;", "&")
                .replace("&#39;", "'")
                .replace("&quot;", "\"")
                .trim()
            if (innerText.length < 2) return@forEach
            val fullWebUrl = if (path.startsWith("http")) path else "https://noteblock.world$path"
            results.add(
                WorldSongResult(
                    id = id,
                    title = innerText.take(80),
                    author = "noteblock.world",
                    description = "Tap Download or open in Live Browser",
                    downloadUrl = "https://noteblock.world/api/songs/$id/download",
                    webUrl = fullWebUrl
                )
            )
        }
        return results.take(30)
    }

    private fun parseSongsFromEmbeddedJson(rawJson: String): List<WorldSongResult> {
        return runCatching {
            val root = JSONObject(rawJson)
            val props = root.optJSONObject("props")?.optJSONObject("pageProps") ?: return emptyList()
            val arr = props.optJSONArray("songs")
                ?: props.optJSONArray("initialSongs")
                ?: props.optJSONArray("items")
                ?: props.optJSONObject("data")?.optJSONArray("songs")
                ?: return emptyList()
            parseSongsJson(arr.toString())
        }.getOrDefault(emptyList())
    }

    fun release() {
        runCatching { client.dispatcher.cancelAll() }
        runCatching { client.connectionPool.evictAll() }
    }
}
