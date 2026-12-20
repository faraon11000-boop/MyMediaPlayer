package com.example.mymediaplayer

import android.content.Context
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.delay
import java.util.Locale

private enum class BottomTab {
    SONGS, VIDEOS, FOLDERS, FAVORITES
}

private fun formatDuration(ms: Long): String {
    val totalSec = ms.coerceAtLeast(0L) / 1000L
    return String.format(Locale.US, "%02d:%02d", totalSec / 60L, totalSec % 60L)
}

private fun mediaKey(item: MediaItemModel): String = "${item.isVideo}_${item.id}"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    allMedia: List<MediaItemModel>,
    externalItem: MediaItemModel?,
    exoPlayer: ExoPlayer,
    boostPercent: Int,
    onBoostPercentChange: (Int) -> Unit,
    onRequestPermission: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("media_player_prefs", Context.MODE_PRIVATE) }

    var bottomTab by remember { mutableStateOf(BottomTab.SONGS) }
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var currentIndex by remember { mutableIntStateOf(-1) }
    var isPlaying by remember { mutableStateOf(exoPlayer.isPlaying) }
    var currentPositionMs by remember { mutableLongStateOf(exoPlayer.currentPosition.coerceAtLeast(0L)) }
    var showFullPlayer by remember { mutableStateOf(false) }

    var favoriteKeys by remember {
        mutableStateOf(prefs.getStringSet("favorites", emptySet())?.toSet() ?: emptySet())
    }

    fun toggleFavorite(item: MediaItemModel) {
        val key = mediaKey(item)
        val updated = if (key in favoriteKeys) favoriteKeys - key else favoriteKeys + key
        favoriteKeys = updated
        prefs.edit().putStringSet("favorites", updated).apply()
    }

    LaunchedEffect(externalItem, allMedia) {
        if (externalItem != null && allMedia.isNotEmpty()) {
            val idx = allMedia.indexOfFirst {
                it.id == externalItem.id && it.isVideo == externalItem.isVideo
            }
            if (idx >= 0) {
                currentIndex = idx
            }
        }
    }

    LaunchedEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            }
        }
        exoPlayer.addListener(listener)
        try {
            while (true) {
                isPlaying = exoPlayer.isPlaying
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                delay(300L)
            }
        } finally {
            exoPlayer.removeListener(listener)
        }
    }

    val folderGroups = remember(allMedia, searchQuery) {
        allMedia
            .filter { item ->
                searchQuery.isBlank() ||
                    item.folderName.contains(searchQuery, ignoreCase = true) ||
                    item.title.contains(searchQuery, ignoreCase = true)
            }
            .groupBy { it.folderName }
            .toSortedMap(String.CASE_INSENSITIVE_ORDER)
    }

    val filteredMedia = remember(allMedia, bottomTab, selectedFolder, searchQuery, favoriteKeys) {
        allMedia.filter { item ->
            val matchesTab = when (bottomTab) {
                BottomTab.SONGS -> !item.isVideo
                BottomTab.VIDEOS -> item.isVideo
                BottomTab.FOLDERS -> selectedFolder == null || item.folderName == selectedFolder
                BottomTab.FAVORITES -> mediaKey(item) in favoriteKeys
            }
            val matchesQuery = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.folderName.contains(searchQuery, ignoreCase = true)
            matchesTab && matchesQuery
        }
    }

    fun playAtIndex(index: Int, openFull: Boolean) {
        if (index !in allMedia.indices) return
        currentIndex = index
        val target = allMedia[index]
        exoPlayer.setMediaItem(MediaItem.fromUri(target.uri))
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
        if (openFull) {
            showFullPlayer = true
        }
    }

    fun playPrevious() {
        if (allMedia.isNotEmpty()) {
            val prev = if (currentIndex <= 0) allMedia.lastIndex else currentIndex - 1
            playAtIndex(prev, openFull = showFullPlayer)
        }
    }

    fun playNext() {
        if (allMedia.isNotEmpty()) {
            val next = if (currentIndex >= allMedia.lastIndex) 0 else currentIndex + 1
            playAtIndex(next, openFull = showFullPlayer)
        }
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) exoPlayer.pause() else exoPlayer.play()
    }

    val currentItem = allMedia.getOrNull(currentIndex)

    if (showFullPlayer && currentItem != null) {
        BackHandler { showFullPlayer = false }
        FullPlayerScreen(
            item = currentItem,
            exoPlayer = exoPlayer,
            isPlaying = isPlaying,
            currentPositionMs = currentPositionMs,
            boostPercent = boostPercent,
            onBoostPercentChange = onBoostPercentChange,
            onTogglePlayPause = ::togglePlayPause,
            onPlayPrevious = ::playPrevious,
            onPlayNext = ::playNext,
            onClosePlayer = {
                exoPlayer.pause()
                showFullPlayer = false
            },
            onBackToList = { showFullPlayer = false }
        )
        return
    }

    BackHandler(enabled = bottomTab == BottomTab.FOLDERS && selectedFolder != null) {
        selectedFolder = null
    }

    val bgBrush = Brush.verticalGradient(
        listOf(Color(0xFF071B36), Color(0xFF0A254A), Color(0xFF050E1C))
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Scaffold(
            containerColor = Color.Transparent,
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF081C36))
                        .navigationBarsPadding()
                ) {
                    if (currentItem != null) {
                        Surface(
                            color = Color(0xF20A2242),
                            tonalElevation = 8.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showFullPlayer = true }
                        ) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    SongArtworkView(
                                        context = context,
                                        uri = currentItem.uri,
                                        size = 46.dp,
                                        cornerRadius = 10.dp,
                                        isVideo = currentItem.isVideo
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = currentItem.title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color(0xFFF8FAFC),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Start
                                        )
                                        Text(
                                            text = "${formatDuration(currentPositionMs)} / ${formatDuration(currentItem.durationMs)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color(0xFF94A3B8)
                                        )
                                    }
                                    IconButton(onClick = ::playPrevious) {
                                        Icon(
                                            imageVector = Icons.Default.SkipPrevious,
                                            contentDescription = "السابق",
                                            tint = Color(0xFF7DD3FC)
                                        )
                                    }
                                    FilledIconButton(
                                        onClick = ::togglePlayPause,
                                        colors = IconButtonDefaults.filledIconButtonColors(
                                            containerColor = Color(0xFF38BDF8),
                                            contentColor = Color(0xFF04101E)
                                        ),
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = "تشغيل/إيقاف"
                                        )
                                    }
                                    IconButton(onClick = ::playNext) {
                                        Icon(
                                            imageVector = Icons.Default.SkipNext,
                                            contentDescription = "التالي",
                                            tint = Color(0xFF7DD3FC)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val navItemColors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color(0xFF38BDF8),
                        selectedTextColor = Color(0xFF38BDF8),
                        indicatorColor = Color(0x3338BDF8),
                        unselectedIconColor = Color(0xFF94A3B8),
                        unselectedTextColor = Color(0xFF94A3B8)
                    )

                    NavigationBar(containerColor = Color(0xFF081C36)) {
                        NavigationBarItem(
                            selected = bottomTab == BottomTab.SONGS,
                            onClick = {
                                bottomTab = BottomTab.SONGS
                                selectedFolder = null
                            },
                            icon = { Icon(Icons.Default.MusicNote, contentDescription = null) },
                            label = {
                                Text("الأغاني", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            colors = navItemColors
                        )
                        NavigationBarItem(
                            selected = bottomTab == BottomTab.VIDEOS,
                            onClick = {
                                bottomTab = BottomTab.VIDEOS
                                selectedFolder = null
                            },
                            icon = { Icon(Icons.Default.Movie, contentDescription = null) },
                            label = {
                                Text("الفيديوهات", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            colors = navItemColors
                        )
                        NavigationBarItem(
                            selected = bottomTab == BottomTab.FOLDERS,
                            onClick = {
                                bottomTab = BottomTab.FOLDERS
                            },
                            icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                            label = {
                                Text("الفولدرات", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            colors = navItemColors
                        )
                        NavigationBarItem(
                            selected = bottomTab == BottomTab.FAVORITES,
                            onClick = {
                                bottomTab = BottomTab.FAVORITES
                                selectedFolder = null
                            },
                            icon = { Icon(Icons.Default.Favorite, contentDescription = null) },
                            label = {
                                Text("المفضلة", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            colors = navItemColors
                        )
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(bgBrush)
                    .padding(innerPadding)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val headerTitle = when (bottomTab) {
                        BottomTab.SONGS -> "الأغاني"
                        BottomTab.VIDEOS -> "الفيديوهات"
                        BottomTab.FOLDERS -> selectedFolder ?: "الفولدرات"
                        BottomTab.FAVORITES -> "المفضلة"
                    }
                    Text(
                        text = headerTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF8FAFC),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (bottomTab == BottomTab.FOLDERS && selectedFolder != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedFolder = null }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "رجوع",
                                tint = Color(0xFF7DD3FC)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "كل الفولدرات",
                                color = Color(0xFF7DD3FC),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    placeholder = { Text("ابحث عن صوت أو فيديو...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(10.dp))

                if (bottomTab == BottomTab.FOLDERS && selectedFolder == null) {
                    if (folderGroups.isEmpty()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = "لا توجد مجلدات",
                                    color = Color(0xFFCBD5E1),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(onClick = onRequestPermission) {
                                    Text("تحديث الصلاحيات")
                                }
                            }
                        }
                    } else {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            LazyColumn(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(bottom = 12.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                items(folderGroups.entries.toList(), key = { it.key }) { (folderName, itemsInFolder) ->
                                    Surface(
                                        color = Color(0x660B2242),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedFolder = folderName }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(14.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Folder,
                                                contentDescription = null,
                                                tint = Color(0xFF7DD3FC),
                                                modifier = Modifier.size(34.dp)
                                            )
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = folderName,
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = Color(0xFFF8FAFC),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    textAlign = TextAlign.Start
                                                )
                                                Text(
                                                    text = "${itemsInFolder.size} ملف",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = Color(0xFF94A3B8)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (filteredMedia.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = if (bottomTab == BottomTab.FAVORITES) "لا توجد ملفات في المفضلة" else "لا توجد ملفات مطابقة",
                                color = Color(0xFFCBD5E1),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            if (allMedia.isEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(onClick = onRequestPermission) {
                                    Text("تحديث الصلاحيات")
                                }
                            }
                        }
                    }
                } else {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 12.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            itemsIndexed(filteredMedia, key = { _, item -> mediaKey(item) }) { _, item ->
                                val globalIndex = allMedia.indexOfFirst {
                                    it.id == item.id && it.isVideo == item.isVideo
                                }
                                val isSelected = globalIndex == currentIndex
                                val isFavorite = mediaKey(item) in favoriteKeys

                                Surface(
                                    color = if (isSelected) Color(0xB3133B6E) else Color(0x660B2242),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            if (globalIndex >= 0) {
                                                playAtIndex(globalIndex, openFull = true)
                                            }
                                        }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp)
                                    ) {
                                        SongArtworkView(
                                            context = context,
                                            uri = item.uri,
                                            size = 56.dp,
                                            cornerRadius = 12.dp,
                                            isVideo = item.isVideo
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFFF8FAFC),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Start
                                            )
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Icon(
                                                    imageVector = if (item.isVideo) Icons.Default.Movie else Icons.Default.MusicNote,
                                                    contentDescription = null,
                                                    tint = Color(0xFF7DD3FC),
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(
                                                    text = "${item.folderName} • ${formatDuration(item.durationMs)}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = Color(0xFF94A3B8),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        IconButton(onClick = { toggleFavorite(item) }) {
                                            Icon(
                                                imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                                contentDescription = "مفضلة",
                                                tint = if (isFavorite) Color(0xFFF43F5E) else Color(0xFF94A3B8)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
