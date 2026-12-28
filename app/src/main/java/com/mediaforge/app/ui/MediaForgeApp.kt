package com.mediaforge.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DriveFileRenameOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.mediaforge.app.core.BatchRenamer
import com.mediaforge.app.core.LibraryScanner
import com.mediaforge.app.core.MediaInfoExtractor
import com.mediaforge.app.core.NfoWriter
import com.mediaforge.app.data.ScraperClient
import com.mediaforge.app.data.SettingsStore
import com.mediaforge.app.model.AppSettings
import com.mediaforge.app.model.MediaItem
import com.mediaforge.app.model.MediaType
import com.mediaforge.app.model.ScraperCandidate
import com.mediaforge.app.model.ScraperSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val BgDark = Color(0xFF0D1117)
private val SurfaceDark = Color(0xFF161B22)
private val SurfaceElevated = Color(0xFF21262D)
private val AccentBlue = Color(0xFF58A6FF)
private val ForgeOrange = Color(0xFFF97316)
private val OkGreen = Color(0xFF22C55E)
private val TextMuted = Color(0xFF8B949E)

private val MediaForgeColors = darkColorScheme(
    primary = AccentBlue,
    secondary = ForgeOrange,
    background = BgDark,
    surface = SurfaceDark,
    surfaceVariant = SurfaceElevated,
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = Color(0xFFE6EDF3),
    onSurface = Color(0xFFE6EDF3)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaForgeApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsStore = remember { SettingsStore(context) }
    val scraperClient = remember { ScraperClient() }

    var settings by remember { mutableStateOf(settingsStore.load()) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var isScanning by remember { mutableStateOf(false) }
    var busyMessage by remember { mutableStateOf<String?>(null) }
    var filterMode by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var scrapingTarget by remember { mutableStateOf<MediaItem?>(null) }
    var hasAllFilesAccess by remember { mutableStateOf(checkAllFilesPermission()) }

    fun rescan() {
        hasAllFilesAccess = checkAllFilesPermission()
        if (!hasAllFilesAccess || settings.mediaFolders.isEmpty()) return
        scope.launch {
            isScanning = true
            val scanned = withContext(Dispatchers.IO) { LibraryScanner.scan(settings.mediaFolders) }
            items = scanned
            isScanning = false
        }
    }

    LaunchedEffect(Unit) {
        hasAllFilesAccess = checkAllFilesPermission()
        if (hasAllFilesAccess && settings.mediaFolders.isNotEmpty()) {
            rescan()
        }
    }

    suspend fun scrapeAndSaveItem(
        item: MediaItem,
        id: String,
        source: ScraperSource,
        type: MediaType
    ): MediaItem? {
        return withContext(Dispatchers.IO) {
            val effectiveType = if (source != ScraperSource.TMDB) MediaType.MOVIE else type
            val meta = scraperClient.fetchDetails(id, source, effectiveType, item.season, item.episode, settings)
                ?: return@withContext null
            val stream = MediaInfoExtractor.extract(item.file)
            NfoWriter.write(item, meta, stream, settings)

            val parent = item.file.parentFile ?: return@withContext null
            var localPoster: File? = item.posterFile

            if (effectiveType == MediaType.MOVIE) {
                meta.posterUrl?.let { url ->
                    val target = if (settings.useMovieDotNfo) File(parent, "poster.jpg") else File(parent, "${item.file.nameWithoutExtension}-poster.jpg")
                    if (scraperClient.downloadFile(url, target)) localPoster = target
                }
                meta.fanartUrl?.let { url ->
                    val target = if (settings.useMovieDotNfo) File(parent, "fanart.jpg") else File(parent, "${item.file.nameWithoutExtension}-fanart.jpg")
                    scraperClient.downloadFile(url, target)
                }
                meta.clearLogoUrl?.let { scraperClient.downloadFile(it, File(parent, "clearlogo.png")) }
                meta.landscapeUrl?.let { scraperClient.downloadFile(it, File(parent, "landscape.jpg")) }
                meta.bannerUrl?.let { scraperClient.downloadFile(it, File(parent, "banner.jpg")) }
            } else {
                val showRoot = NfoWriter.resolveShowRoot(parent)
                meta.posterUrl?.let { url ->
                    val target = File(showRoot, "poster.jpg")
                    if (!target.exists()) scraperClient.downloadFile(url, target)
                    if (target.exists()) localPoster = target
                }
                meta.fanartUrl?.let { url ->
                    scraperClient.downloadFile(url, File(parent, "${item.file.nameWithoutExtension}-thumb.jpg"))
                }
                meta.clearLogoUrl?.let {
                    val target = File(showRoot, "clearlogo.png")
                    if (!target.exists()) scraperClient.downloadFile(it, target)
                }
                meta.landscapeUrl?.let {
                    val target = File(showRoot, "landscape.jpg")
                    if (!target.exists()) scraperClient.downloadFile(it, target)
                }
                meta.bannerUrl?.let {
                    val target = File(showRoot, "banner.jpg")
                    if (!target.exists()) scraperClient.downloadFile(it, target)
                }
            }

            item.copy(
                mediaType = effectiveType,
                hasNfo = true,
                hasPoster = localPoster != null,
                posterFile = localPoster,
                streamDetails = stream,
                metadata = meta,
                statusNote = "Saved NFO + Art (${source.label})"
            )
        }
    }

    MaterialTheme(colorScheme = MediaForgeColors) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Media", fontWeight = FontWeight.Bold, color = AccentBlue)
                            Text("Forge", fontWeight = FontWeight.Bold, color = ForgeOrange)
                        }
                    },
                    actions = {
                        IconButton(onClick = { rescan() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Scan Library")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = SurfaceDark)
                )
            },
            bottomBar = {
                NavigationBar(containerColor = SurfaceDark) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Rounded.Movie, contentDescription = null) },
                        label = { Text("Library") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Rounded.DriveFileRenameOutline, contentDescription = null) },
                        label = { Text("Rename") }
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Rounded.Settings, contentDescription = null) },
                        label = { Text("Settings") }
                    )
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BgDark)
                    .padding(padding)
            ) {
                if (!hasAllFilesAccess) {
                    PermissionBanner {
                        openAllFilesSettings(context)
                    }
                }

                if (isScanning || busyMessage != null) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    busyMessage?.let {
                        Text(
                            text = it,
                            color = AccentBlue,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                }

                when (selectedTab) {
                    0 -> LibraryScreen(
                        items = items,
                        filterMode = filterMode,
                        onFilterChange = { filterMode = it },
                        searchQuery = searchQuery,
                        onSearchChange = { searchQuery = it },
                        onScrapeClick = { scrapingTarget = it },
                        onSubtitlesClick = { launchSubtitleHandoff(context, it.file, settings.subforgePackage) },
                        onPlayClick = { openVideoFile(context, it.file) },
                        onAutoScrapeMissing = {
                            val useTpdb = settings.defaultScraper != ScraperSource.TMDB
                            if (useTpdb && settings.tpdbApiToken.isBlank()) {
                                Toast.makeText(context, "Add your ThePornDB API token in Settings first.", Toast.LENGTH_LONG).show()
                                selectedTab = 2
                            } else if (!useTpdb && settings.tmdbApiKey.isBlank()) {
                                Toast.makeText(context, "Add your TMDb API key in Settings first.", Toast.LENGTH_LONG).show()
                                selectedTab = 2
                            } else {
                                scope.launch {
                                    val missing = items.filter { !it.hasNfo }
                                    var updatedCount = 0
                                    val mutable = items.toMutableList()
                                    missing.forEachIndexed { idx, target ->
                                        busyMessage = "Scraping ${idx + 1}/${missing.size}: ${target.parsedTitle}"
                                        val firstMatch = withContext(Dispatchers.IO) {
                                            if (useTpdb) {
                                                scraperClient.searchTpdbWithFallback(
                                                    target.file.nameWithoutExtension,
                                                    settings.defaultScraper,
                                                    settings
                                                )
                                            } else {
                                                scraperClient.search(
                                                    target.parsedTitle,
                                                    ScraperSource.TMDB,
                                                    target.mediaType,
                                                    target.parsedYear,
                                                    settings
                                                ).firstOrNull()
                                            }
                                        }
                                        if (firstMatch != null) {
                                            val updated = scrapeAndSaveItem(
                                                target,
                                                firstMatch.id,
                                                firstMatch.source,
                                                firstMatch.mediaType
                                            )
                                            if (updated != null) {
                                                val pos = mutable.indexOfFirst { it.id == target.id }
                                                if (pos >= 0) mutable[pos] = updated
                                                updatedCount++
                                            }
                                        }
                                    }
                                    items = mutable
                                    busyMessage = null
                                    Toast.makeText(context, "Auto-scraped $updatedCount/${missing.size} items.", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        onGoSettings = { selectedTab = 2 }
                    )

                    1 -> RenameScreen(
                        items = items,
                        settings = settings,
                        onExecuteRename = { previews ->
                            scope.launch {
                                busyMessage = "Renaming ${previews.count { it.willChange }} files..."
                                val (ok, fail) = withContext(Dispatchers.IO) { BatchRenamer.execute(previews) }
                                busyMessage = null
                                Toast.makeText(context, "Renamed $ok files ($fail skipped/failed).", Toast.LENGTH_LONG).show()
                                rescan()
                            }
                        }
                    )

                    2 -> SettingsScreen(
                        initialSettings = settings,
                        onSave = { newSettings ->
                            settings = newSettings
                            settingsStore.save(newSettings)
                            Toast.makeText(context, "Settings saved.", Toast.LENGTH_SHORT).show()
                            rescan()
                        }
                    )
                }
            }
        }

        scrapingTarget?.let { target ->
            ScrapeDialog(
                item = target,
                settings = settings,
                scraperClient = scraperClient,
                onDismiss = { scrapingTarget = null },
                onNeedKey = { msg ->
                    scrapingTarget = null
                    selectedTab = 2
                    Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                },
                onPickCandidate = { candidate ->
                    scrapingTarget = null
                    scope.launch {
                        busyMessage = "Downloading metadata & artwork for ${candidate.title}..."
                        val updated = scrapeAndSaveItem(target, candidate.id, candidate.source, candidate.mediaType)
                        busyMessage = null
                        if (updated != null) {
                            items = items.map { if (it.id == target.id) updated else it }
                            Toast.makeText(context, "Saved NFO & artwork for ${candidate.title}.", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Failed to fetch details.", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun PermissionBanner(onGrant: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF3A2411))
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Warning, contentDescription = null, tint = ForgeOrange)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("All Files Access Required", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(
                    "Needed for fast folder scanning, .nfo creation, and batch renaming.",
                    fontSize = 12.sp,
                    color = TextMuted
                )
            }
            Button(
                onClick = onGrant,
                colors = ButtonDefaults.buttonColors(containerColor = ForgeOrange)
            ) {
                Text("Allow")
            }
        }
    }
}

@Composable
private fun LibraryScreen(
    items: List<MediaItem>,
    filterMode: String,
    onFilterChange: (String) -> Unit,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onScrapeClick: (MediaItem) -> Unit,
    onSubtitlesClick: (MediaItem) -> Unit,
    onPlayClick: (MediaItem) -> Unit,
    onAutoScrapeMissing: () -> Unit,
    onGoSettings: () -> Unit
) {
    val filters = listOf("All", "Movies", "TV Shows", "No NFO", "No Subs")
    val filtered = items.filter { item ->
        val matchesTab = when (filterMode) {
            "Movies" -> item.mediaType == MediaType.MOVIE
            "TV Shows" -> item.mediaType == MediaType.TV_EPISODE
            "No NFO" -> !item.hasNfo
            "No Subs" -> !item.hasSubtitle
            else -> true
        }
        val matchesSearch = searchQuery.isBlank() ||
            item.parsedTitle.contains(searchQuery, ignoreCase = true) ||
            item.file.name.contains(searchQuery, ignoreCase = true)
        matchesTab && matchesSearch
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("Filter local files...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true
            )
            Spacer(Modifier.width(8.dp))
            Button(onClick = onAutoScrapeMissing) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Auto All")
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filters) { f ->
                FilterChip(
                    selected = filterMode == f,
                    onClick = { onFilterChange(f) },
                    label = { Text(f) }
                )
            }
        }

        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(56.dp), tint = TextMuted)
                    Spacer(Modifier.height(12.dp))
                    Text("No media scanned yet", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Add your media folders and TMDb / ThePornDB API keys in Settings, then tap Refresh.",
                        color = TextMuted,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onGoSettings) {
                        Text("Open Settings")
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 310.dp),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.id }) { item ->
                    MediaCard(
                        item = item,
                        onScrape = { onScrapeClick(item) },
                        onSubtitles = { onSubtitlesClick(item) },
                        onPlay = { onPlayClick(item) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaCard(
    item: MediaItem,
    onScrape: () -> Unit,
    onSubtitles: () -> Unit,
    onPlay: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SurfaceDark),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(74.dp)
                    .height(108.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                if (item.posterFile != null && item.posterFile.exists()) {
                    AsyncImage(
                        model = item.posterFile,
                        contentDescription = item.parsedTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = if (item.mediaType == MediaType.MOVIE) Icons.Rounded.Movie else Icons.Rounded.Tv,
                        contentDescription = null,
                        tint = TextMuted,
                        modifier = Modifier.size(32.dp)
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                val badge = if (item.mediaType == MediaType.TV_EPISODE && item.season != null && item.episode != null) {
                    String.format(Locale.US, "S%02dE%02d", item.season, item.episode)
                } else {
                    item.metadata?.studios?.firstOrNull()
                        ?: item.parsedYear?.toString()
                        ?: "VIDEO"
                }

                Text(
                    text = item.metadata?.title ?: item.parsedTitle,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$badge  •  ${item.file.name}",
                    fontSize = 11.sp,
                    color = TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(6.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusPill("NFO", item.hasNfo)
                    StatusPill("ART", item.hasPoster)
                    StatusPill("SUB", item.hasSubtitle)
                    item.streamDetails?.resolutionLabel?.takeIf { it.isNotBlank() }?.let {
                        StatusPill(it, true)
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(
                        onClick = onScrape,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) {
                        Text("Scrape", fontSize = 12.sp)
                    }
                    IconButton(onClick = onSubtitles, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Rounded.Subtitles,
                            contentDescription = "Generate Subtitles",
                            tint = if (item.hasSubtitle) OkGreen else ForgeOrange,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    IconButton(onClick = onPlay, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Rounded.PlayArrow,
                            contentDescription = "Play Video",
                            tint = AccentBlue,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusPill(label: String, ok: Boolean) {
    val bg = if (ok) Color(0xFF123524) else Color(0xFF332020)
    val fg = if (ok) OkGreen else Color(0xFFF87171)
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(4.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Text(text = label, fontSize = 10.sp, color = fg, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun RenameScreen(
    items: List<MediaItem>,
    settings: AppSettings,
    onExecuteRename: (List<com.mediaforge.app.model.RenamePreviewItem>) -> Unit
) {
    val previews = remember(items, settings) { BatchRenamer.buildPreview(items, settings) }
    val pending = previews.filter { it.willChange }

    Column(
        Modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("Batch Rename Preview", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("${pending.size} of ${previews.size} items will be moved/renamed", fontSize = 12.sp, color = TextMuted)
            }
            Button(
                onClick = { onExecuteRename(pending) },
                enabled = pending.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = ForgeOrange)
            ) {
                Text("Execute Rename")
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(previews) { p ->
                Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(p.item.file.absolutePath, fontSize = 11.sp, color = TextMuted)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (p.willChange) "→ ${p.targetFile.absolutePath}" else "Already matches template",
                            fontSize = 12.sp,
                            color = if (p.willChange) OkGreen else AccentBlue,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    initialSettings: AppSettings,
    onSave: (AppSettings) -> Unit
) {
    var tmdbKey by remember(initialSettings) { mutableStateOf(initialSettings.tmdbApiKey) }
    var tpdbToken by remember(initialSettings) { mutableStateOf(initialSettings.tpdbApiToken) }
    var fanartProject by remember(initialSettings) { mutableStateOf(initialSettings.fanartProjectKey) }
    var fanartPersonal by remember(initialSettings) { mutableStateOf(initialSettings.fanartPersonalKey) }
    var defaultScraper by remember(initialSettings) { mutableStateOf(initialSettings.defaultScraper) }
    var includeAdult by remember(initialSettings) { mutableStateOf(initialSettings.includeAdult) }
    var useMovieDotNfo by remember(initialSettings) { mutableStateOf(initialSettings.useMovieDotNfo) }
    var movieTemplate by remember(initialSettings) { mutableStateOf(initialSettings.movieTemplate) }
    var tvTemplate by remember(initialSettings) { mutableStateOf(initialSettings.tvTemplate) }
    var tpdbTemplate by remember(initialSettings) { mutableStateOf(initialSettings.tpdbTemplate) }
    var subforgePackage by remember(initialSettings) { mutableStateOf(initialSettings.subforgePackage) }
    var folders by remember(initialSettings) { mutableStateOf(initialSettings.mediaFolders) }
    var manualFolder by remember { mutableStateOf("") }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val resolved = treeUriToPath(uri)
            if (resolved != null && resolved !in folders) {
                folders = folders + resolved
            } else if (resolved == null) {
                manualFolder = uri.path ?: ""
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Media Folders", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = AccentBlue)

        folders.forEach { folder ->
            Card(colors = CardDefaults.cardColors(containerColor = SurfaceDark)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(folder, modifier = Modifier.weight(1f), fontSize = 13.sp)
                    IconButton(onClick = { folders = folders - folder }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Remove", tint = Color(0xFFF87171))
                    }
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = manualFolder,
                onValueChange = { manualFolder = it },
                modifier = Modifier.weight(1f),
                label = { Text("Folder path (e.g. /storage/emulated/0/Movies)") },
                singleLine = true
            )
            IconButton(onClick = {
                val trimmed = manualFolder.trim()
                if (trimmed.isNotEmpty() && trimmed !in folders) {
                    folders = folders + trimmed
                    manualFolder = ""
                }
            }) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Path", tint = OkGreen)
            }
            OutlinedButton(onClick = { folderPicker.launch(null) }) {
                Text("Browse")
            }
        }

        HorizontalDivider()

        Text("Default Scraper (Auto All & Scrape Dialog)", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = AccentBlue)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ScraperSource.entries) { src ->
                FilterChip(
                    selected = defaultScraper == src,
                    onClick = { defaultScraper = src },
                    label = { Text(src.label) }
                )
            }
        }

        HorizontalDivider()

        Text("Scraper API Keys", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = AccentBlue)
        OutlinedTextField(
            value = tpdbToken,
            onValueChange = { tpdbToken = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("ThePornDB API Token (Bearer)") },
            singleLine = true
        )
        OutlinedTextField(
            value = tmdbKey,
            onValueChange = { tmdbKey = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("TMDb API Key (v3) or Read Access Token (v4)") },
            singleLine = true
        )
        OutlinedTextField(
            value = fanartPersonal,
            onValueChange = { fanartPersonal = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Fanart.tv Personal Key (optional)") },
            singleLine = true
        )
        OutlinedTextField(
            value = fanartProject,
            onValueChange = { fanartProject = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Fanart.tv Project Key (optional)") },
            singleLine = true
        )

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Include Adult Results on TMDb", fontWeight = FontWeight.Medium)
                Text("Passes include_adult=true to TMDb search queries.", fontSize = 12.sp, color = TextMuted)
            }
            Switch(checked = includeAdult, onCheckedChange = { includeAdult = it })
        }

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("Use movie.nfo instead of filename.nfo", fontWeight = FontWeight.Medium)
                Text("Keep OFF when multiple scenes share one folder.", fontSize = 12.sp, color = TextMuted)
            }
            Switch(checked = useMovieDotNfo, onCheckedChange = { useMovieDotNfo = it })
        }

        HorizontalDivider()

        Text("Rename Templates", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = AccentBlue)
        Text(
            "Tokens: {title} {show} {year} {studio} {date} {performers} {season2} {episode2} {epTitle} {res} {vcodec} {ext}",
            fontSize = 11.sp,
            color = TextMuted
        )
        OutlinedTextField(
            value = tpdbTemplate,
            onValueChange = { tpdbTemplate = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("ThePornDB Template") }
        )
        OutlinedTextField(
            value = movieTemplate,
            onValueChange = { movieTemplate = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("TMDb Movie Template") }
        )
        OutlinedTextField(
            value = tvTemplate,
            onValueChange = { tvTemplate = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("TMDb TV Show Template") }
        )

        HorizontalDivider()

        Text("SubForge Handoff (Optional)", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = AccentBlue)
        OutlinedTextField(
            value = subforgePackage,
            onValueChange = { subforgePackage = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("SubForge Package Name (blank = Share chooser)") },
            singleLine = true
        )

        Spacer(Modifier.height(6.dp))
        Button(
            onClick = {
                onSave(
                    AppSettings(
                        tmdbApiKey = tmdbKey,
                        tpdbApiToken = tpdbToken,
                        fanartProjectKey = fanartProject,
                        fanartPersonalKey = fanartPersonal,
                        defaultScraper = defaultScraper,
                        includeAdult = includeAdult,
                        useMovieDotNfo = useMovieDotNfo,
                        movieTemplate = movieTemplate,
                        tvTemplate = tvTemplate,
                        tpdbTemplate = tpdbTemplate,
                        subforgePackage = subforgePackage,
                        mediaFolders = folders
                    )
                )
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = ForgeOrange)
        ) {
            Text("Save Settings & Rescan")
        }
    }
}

private data class ScraperModeOption(
    val label: String,
    val source: ScraperSource,
    val mediaType: MediaType
)

@Composable
private fun ScrapeDialog(
    item: MediaItem,
    settings: AppSettings,
    scraperClient: ScraperClient,
    onDismiss: () -> Unit,
    onNeedKey: (String) -> Unit,
    onPickCandidate: (ScraperCandidate) -> Unit
) {
    val scope = rememberCoroutineScope()
    val options = remember {
        listOf(
            ScraperModeOption("TPDB Scene", ScraperSource.TPDB_SCENE, MediaType.MOVIE),
            ScraperModeOption("TPDB Movie", ScraperSource.TPDB_MOVIE, MediaType.MOVIE),
            ScraperModeOption("TPDB JAV", ScraperSource.TPDB_JAV, MediaType.MOVIE),
            ScraperModeOption("TMDb Movie", ScraperSource.TMDB, MediaType.MOVIE),
            ScraperModeOption("TMDb TV", ScraperSource.TMDB, MediaType.TV_EPISODE)
        )
    }

    val initialSource = settings.defaultScraper
    val initialQuery = if (initialSource != ScraperSource.TMDB) {
        item.file.nameWithoutExtension
    } else {
        item.parsedTitle
    }

    var selectedSource by remember { mutableStateOf(initialSource) }
    var selectedMediaType by remember {
        mutableStateOf(if (initialSource == ScraperSource.TMDB) item.mediaType else MediaType.MOVIE)
    }
    var query by remember { mutableStateOf(initialQuery) }
    var candidates by remember { mutableStateOf<List<ScraperCandidate>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    fun runSearch(src: ScraperSource = selectedSource, type: MediaType = selectedMediaType, q: String = query) {
        if (src == ScraperSource.TMDB && settings.tmdbApiKey.isBlank()) {
            onNeedKey("Enter your TMDb API key in Settings.")
            return
        }
        if (src != ScraperSource.TMDB && settings.tpdbApiToken.isBlank()) {
            onNeedKey("Enter your ThePornDB API token in Settings.")
            return
        }
        scope.launch {
            loading = true
            errorMsg = null
            val res = withContext(Dispatchers.IO) {
                scraperClient.search(q, src, type, null, settings)
            }
            candidates = res
            if (res.isEmpty()) errorMsg = "No matches found on ${src.label}. Try editing the query or switching catalogue."
            loading = false
        }
    }

    LaunchedEffect(Unit) { runSearch() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Scrape Metadata", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(options) { opt ->
                        val isSelected = selectedSource == opt.source &&
                            (opt.source != ScraperSource.TMDB || selectedMediaType == opt.mediaType)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedSource = opt.source
                                selectedMediaType = opt.mediaType
                                val nextQuery = if (opt.source != ScraperSource.TMDB && query == item.parsedTitle) {
                                    item.file.nameWithoutExtension
                                } else {
                                    query
                                }
                                query = nextQuery
                                runSearch(opt.source, opt.mediaType, nextQuery)
                            },
                            label = { Text(opt.label, fontSize = 12.sp) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        label = { Text("Title / filename / JAV code") }
                    )
                    Button(onClick = { runSearch() }) { Text("Go") }
                }
                Spacer(Modifier.height(10.dp))

                if (loading) {
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (errorMsg != null) {
                    Text(errorMsg!!, color = ForgeOrange, fontSize = 13.sp)
                } else {
                    LazyColumn(modifier = Modifier.height(300.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(candidates) { c ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(SurfaceElevated)
                                    .clickable { onPickCandidate(c) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AsyncImage(
                                    model = c.posterUrl,
                                    contentDescription = c.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(46.dp)
                                        .height(68.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(BgDark)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    val subMeta = listOfNotNull(
                                        c.studio.takeIf { it.isNotBlank() },
                                        c.year.takeIf { it.isNotBlank() }
                                    ).joinToString(" • ")
                                    Text(
                                        text = c.title,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (subMeta.isNotBlank()) {
                                        Text(subMeta, fontSize = 11.sp, color = AccentBlue)
                                    }
                                    if (c.overview.isNotBlank()) {
                                        Text(c.overview, fontSize = 11.sp, color = TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun checkAllFilesPermission(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        true
    }
}

private fun openAllFilesSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        try {
            val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                data = Uri.parse("package:${context.packageName}")
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
    }
}

private fun launchSubtitleHandoff(context: Context, videoFile: File, targetPackage: String) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", videoFile)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra("video_path", videoFile.absolutePath)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (targetPackage.isNotBlank()) {
                setPackage(targetPackage.trim())
            }
        }
        context.startActivity(Intent.createChooser(intent, "Send to SubForge / Subtitle App"))
    } catch (e: Exception) {
        Toast.makeText(context, "Could not launch subtitle app: ${e.message}", Toast.LENGTH_LONG).show()
    }
}

private fun openVideoFile(context: Context, videoFile: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", videoFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "video/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(context, "No video player found: ${e.message}", Toast.LENGTH_LONG).show()
    }
}

private fun treeUriToPath(uri: Uri): String? {
    val segments = uri.pathSegments
    val treeIndex = segments.indexOf("tree")
    if (treeIndex < 0 || treeIndex + 1 >= segments.size) return null
    val docId = segments[treeIndex + 1]
    return when {
        docId.startsWith("primary:") -> "/storage/emulated/0/" + docId.removePrefix("primary:")
        docId.contains(":") -> {
            val vol = docId.substringBefore(":")
            val rel = docId.substringAfter(":")
            "/storage/$vol/$rel"
        }
        else -> null
    }
}
