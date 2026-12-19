package com.example.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.data.WorldSearchState
import com.example.data.WorldSongResult
import com.example.ui.components.GlassCard
import com.example.ui.theme.LocalNoteCraftStyle

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DiscoverWorldScreen(
    query: String,
    worldState: WorldSearchState,
    downloadingIds: Set<String>,
    onQueryChange: (String) -> Unit,
    onSearch: (String) -> Unit,
    onDownloadSong: (WorldSongResult) -> Unit,
    onDownloadUrl: (String, String?) -> Unit,
    contentBottomPadding: PaddingValues
) {
    val style = LocalNoteCraftStyle.current
    val accent = style.accentColor
    var activeTab by remember { mutableIntStateOf(0) } // 0 = API Search, 1 = Live noteblock.world Browser
    var showUrlDialog by remember { mutableStateOf(false) }
    var browserProgress by remember { mutableIntStateOf(100) }

    LaunchedEffect(Unit) {
        if (worldState is WorldSearchState.Idle) {
            onSearch("")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = contentBottomPadding.calculateBottomPadding())
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("noteblock.world", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Search & download community .nbs songs",
                    style = MaterialTheme.typography.bodySmall,
                    color = style.subtleText
                )
            }
            IconButton(
                onClick = { showUrlDialog = true },
                modifier = Modifier.testTag("world_direct_url_button")
            ) {
                Icon(Icons.Rounded.Link, contentDescription = "Download from direct URL", tint = accent)
            }
        }

        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 10.dp)
        ) {
            SegmentedButton(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2),
                icon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text("API Search") },
                modifier = Modifier.testTag("world_tab_api")
            )
            SegmentedButton(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2),
                icon = { Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp)) },
                label = { Text("Live Browser") },
                modifier = Modifier.testTag("world_tab_browser")
            )
        }

        if (activeTab == 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("Search Note Block World...") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = style.glassSurface,
                        unfocusedContainerColor = style.glassSurface,
                        focusedBorderColor = accent,
                        unfocusedBorderColor = style.glassBorderTop
                    ),
                    modifier = Modifier.weight(1f).testTag("world_search_input")
                )
                Button(
                    onClick = { onSearch(query) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.height(54.dp).testTag("world_search_button")
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = stringResource(R.string.cd_search))
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            when (worldState) {
                WorldSearchState.Idle, WorldSearchState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            CircularProgressIndicator(color = accent)
                            Text("Connecting to noteblock.world...", style = MaterialTheme.typography.bodySmall, color = style.subtleText)
                        }
                    }
                }
                is WorldSearchState.Error -> {
                    LazyColumn(
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            GlassCard(modifier = Modifier.fillMaxWidth(), borderAccent = accent.copy(alpha = 0.5f)) {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Rounded.Public, contentDescription = null, tint = accent)
                                        Text("Open Live Browser", style = MaterialTheme.typography.titleMedium)
                                    }
                                    Text(
                                        worldState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = style.subtleText
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = { activeTab = 1 },
                                            modifier = Modifier.testTag("switch_to_browser_button")
                                        ) {
                                            Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Browse noteblock.world")
                                        }
                                        OutlinedButton(onClick = { onSearch(query) }) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Retry")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                is WorldSearchState.Success -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(worldState.songs, key = { it.id }) { song ->
                            val isDownloading = song.id in downloadingIds
                            GlassCard(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = song.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "by ${song.author}" +
                                                if (song.downloads > 0) " · ${song.downloads} DL" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = style.subtleText
                                        )
                                        if (song.description.isNotBlank()) {
                                            Spacer(modifier = Modifier.height(3.dp))
                                            Text(
                                                text = song.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = style.subtleText,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    if (isDownloading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(28.dp),
                                            strokeWidth = 2.5.dp,
                                            color = accent
                                        )
                                    } else {
                                        IconButton(
                                            onClick = { onDownloadSong(song) },
                                            modifier = Modifier.testTag("download_world_song_${song.id}")
                                        ) {
                                            Icon(
                                                Icons.Rounded.Download,
                                                contentDescription = stringResource(R.string.cd_download),
                                                tint = accent
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // Embedded Live Browser pointing directly to https://noteblock.world
            // Intercepts any .nbs / .mid / .ogg / .opus downloads directly into NoteCraft library!
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                if (browserProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { browserProgress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = accent
                    )
                }
                AndroidView(
                    modifier = Modifier.fillMaxSize().testTag("noteblock_world_webview"),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    browserProgress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): Boolean {
                                    val url = request?.url?.toString().orEmpty()
                                    val lower = url.lowercase()
                                    if (lower.endsWith(".nbs") || lower.endsWith(".mid") ||
                                        lower.endsWith(".midi") || lower.endsWith(".ogg") ||
                                        lower.endsWith(".opus") || lower.endsWith(".mp3") ||
                                        lower.endsWith(".flac") || lower.endsWith(".aac") ||
                                        lower.endsWith(".wav") || lower.endsWith(".m4a") ||
                                        lower.contains("/download")
                                    ) {
                                        onDownloadUrl(url, null)
                                        return true
                                    }
                                    return false
                                }
                            }
                            setDownloadListener { url, _, contentDisposition, _, _ ->
                                val name = Regex("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?")
                                    .find(contentDisposition.orEmpty())?.groupValues?.getOrNull(1)
                                onDownloadUrl(url, name)
                            }
                            loadUrl("https://noteblock.world")
                        }
                    }
                )
            }
        }
    }

    if (showUrlDialog) {
        var directUrl by remember { mutableStateOf("") }
        var customName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text("Download Direct Link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Paste any direct .nbs, .mid, .mp3, .flac, .aac, .wav, .m4a, .ogg, or .opus URL.",
                        style = MaterialTheme.typography.bodySmall,
                        color = style.subtleText
                    )
                    OutlinedTextField(
                        value = directUrl,
                        onValueChange = { directUrl = it },
                        label = { Text("https://...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("direct_url_input")
                    )
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it },
                        label = { Text("File name (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (directUrl.isNotBlank()) {
                            onDownloadUrl(directUrl.trim(), customName.trim().ifBlank { null })
                            showUrlDialog = false
                        }
                    },
                    modifier = Modifier.testTag("confirm_direct_download_button")
                ) { Text("Download") }
            },
            dismissButton = {
                TextButton(onClick = { showUrlDialog = false }) { Text("Cancel") }
            }
        )
    }
}
