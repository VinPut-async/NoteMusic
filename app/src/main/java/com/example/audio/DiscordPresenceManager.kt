package com.example.audio

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Publishes real playback state for Discord-compatible bridges:
 *  1. Standard Android music broadcasts (com.android.music.metachanged / playstatechanged)
 *     picked up by companion RPC apps (e.g. Kizzy, MetroList/RPC bridges, OS listeners).
 *  2. Optional user-configured HTTP JSON RPC Bridge URL (real POST request with live status).
 *  3. Explicit Share-to-Discord action via Android intent (targets com.discord with chooser fallback).
 */
class DiscordPresenceManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .writeTimeout(5, TimeUnit.SECONDS)
        .build()

    private val _statusMessage = MutableStateFlow("Off · Enable to broadcast playback")
    val statusMessage: StateFlow<String> = _statusMessage.asStateFlow()

    private var lastSignature: String = ""
    private var lastBridgePostMs: Long = 0L

    fun publishPresence(
        enabled: Boolean,
        bridgeUrl: String,
        title: String?,
        author: String?,
        format: String?,
        durationMs: Long,
        positionMs: Long,
        isPlaying: Boolean,
        engineLabel: String
    ) {
        if (!enabled) {
            if (lastSignature.isNotEmpty()) {
                sendClearBroadcast()
                lastSignature = ""
            }
            _statusMessage.value = "Off · Enable to broadcast playback"
            return
        }

        val cleanTitle = title?.takeIf { it.isNotBlank() }
        if (cleanTitle == null) {
            sendClearBroadcast()
            _statusMessage.value = "Waiting for active track"
            lastSignature = "idle"
            return
        }

        val cleanAuthor = author?.takeIf { it.isNotBlank() } ?: "NoteCraft"
        val cleanFormat = format?.takeIf { it.isNotBlank() } ?: "AUDIO"
        val sig = "$cleanTitle|$cleanAuthor|$cleanFormat|$isPlaying"
        val signatureChanged = sig != lastSignature

        // Always emit Android standard music broadcasts on state/track change
        if (signatureChanged) {
            lastSignature = sig
            sendMusicBroadcast(
                action = "com.android.music.metachanged",
                title = cleanTitle,
                author = cleanAuthor,
                album = "NoteCraft · $cleanFormat",
                durationMs = durationMs,
                positionMs = positionMs,
                isPlaying = isPlaying
            )
            sendMusicBroadcast(
                action = "com.android.music.playstatechanged",
                title = cleanTitle,
                author = cleanAuthor,
                album = "NoteCraft · $cleanFormat",
                durationMs = durationMs,
                positionMs = positionMs,
                isPlaying = isPlaying
            )
        }

        val trimmedUrl = bridgeUrl.trim()
        if (trimmedUrl.isBlank()) {
            _statusMessage.value = if (isPlaying) {
                "Broadcasting to OS / Discord bridges · $cleanTitle"
            } else {
                "Paused · Broadcast synced"
            }
            return
        }

        if (!trimmedUrl.startsWith("http://") && !trimmedUrl.startsWith("https://")) {
            _statusMessage.value = "Invalid bridge URL (use http:// or https://)"
            return
        }

        val now = System.currentTimeMillis()
        if (!signatureChanged && now - lastBridgePostMs < 15_000L && lastBridgePostMs != 0L) {
            return
        }
        lastBridgePostMs = now

        val payload = JSONObject().apply {
            put("app", "NoteCraft")
            put("state", if (isPlaying) "by $cleanAuthor" else "Paused")
            put("details", cleanTitle)
            put("large_text", "NoteCraft · $engineLabel ($cleanFormat)")
            put("playing", isPlaying)
            put("position_ms", positionMs.coerceAtLeast(0L))
            put("duration_ms", durationMs.coerceAtLeast(0L))
        }.toString()

        scope.launch {
            runCatching {
                val request = Request.Builder()
                    .url(trimmedUrl)
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                httpClient.newCall(request).execute().use { resp ->
                    if (resp.isSuccessful) {
                        _statusMessage.value = "Synced with RPC bridge (HTTP ${resp.code})"
                    } else {
                        _statusMessage.value = "Bridge rejected request (HTTP ${resp.code})"
                    }
                }
            }.onFailure { err ->
                _statusMessage.value = "Bridge unreachable: ${err.javaClass.simpleName}"
            }
        }
    }

    private fun sendMusicBroadcast(
        action: String,
        title: String,
        author: String,
        album: String,
        durationMs: Long,
        positionMs: Long,
        isPlaying: Boolean
    ) {
        runCatching {
            val intent = Intent(action).apply {
                putExtra("track", title)
                putExtra("artist", author)
                putExtra("album", album)
                putExtra("duration", durationMs)
                putExtra("position", positionMs)
                putExtra("playing", isPlaying)
                putExtra("source", context.packageName)
            }
            context.sendBroadcast(intent)
        }
    }

    private fun sendClearBroadcast() {
        runCatching {
            val intent = Intent("com.android.music.playstatechanged").apply {
                putExtra("playing", false)
                putExtra("source", context.packageName)
            }
            context.sendBroadcast(intent)
        }
    }

    fun isDiscordInstalled(): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo("com.discord", 0)
            true
        }.getOrDefault(false)
    }

    fun shareNowPlayingToDiscord(
        title: String,
        author: String,
        format: String,
        isPlaying: Boolean,
        engineLabel: String
    ) {
        val statusIcon = if (isPlaying) "Listening to" else "Paused"
        val shareText = "$statusIcon $title by $author on NoteCraft ($format · $engineLabel)"
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, shareText)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (isDiscordInstalled()) {
                setPackage("com.discord")
            }
        }
        runCatching {
            if (isDiscordInstalled()) {
                context.startActivity(sendIntent)
            } else {
                val chooser = Intent.createChooser(sendIntent, "Share Now Playing").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
            }
        }.onFailure {
            val fallback = Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shareText)
                },
                "Share Now Playing"
            ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            runCatching { context.startActivity(fallback) }
        }
    }

    fun release() {
        scope.coroutineContext[Job]?.cancel()
        runCatching { httpClient.dispatcher.cancelAll() }
        runCatching { httpClient.connectionPool.evictAll() }
    }
}
