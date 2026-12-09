package com.umrani.camera.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.umrani.camera.data.MediaItem
import com.umrani.camera.data.MetaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** In-app gallery: grid of this app's captures. Never opens an external gallery. */
@Composable
fun GalleryScreen(
    onBack: () -> Unit,
    onOpenItem: (MediaItem) -> Unit
) {
    val context = LocalContext.current
    val all = rememberMediaItems()
    val hidden = MetaStore.hidden(context)
    val trashed = MetaStore.trashed(context)
    val items = all.filter { it.id !in hidden && it.id !in trashed }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Gallery", onBack)
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp)) {
                Text(
                    "No photos yet. Photos and videos you take with Camera appear here.",
                    color = Color.Gray, fontSize = 14.sp
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(items) { item ->
                    MediaThumbnail(
                        item,
                        Modifier
                            .aspectRatio(1f)
                            .clickable { onOpenItem(item) }
                    )
                }
            }
        }
    }
}

/** Simple albums: All, Favorites, Videos. */
@Composable
fun AlbumsScreen(
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit
) {
    val context = LocalContext.current
    val all = rememberMediaItems()
    val trashed = MetaStore.trashed(context)
    val visible = all.filter { it.id !in trashed }
    val favorites = visible.filter { MetaStore.isFavorite(context, it.id) }
    val videos = visible.filter { it.isVideo }
    val photos = visible.filter { !it.isVideo }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Albums", onBack)
        AlbumRow("All", visible.size) { onOpenAlbum("all") }
        AlbumRow("Photos", photos.size) { onOpenAlbum("photos") }
        AlbumRow("Videos", videos.size) { onOpenAlbum("videos") }
        AlbumRow("Favorites", favorites.size) { onOpenAlbum("favorites") }
    }
}

@Composable
private fun AlbumRow(name: String, count: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        Text(name, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(1f))
        Text(count.toString(), color = Color.Gray, fontSize = 15.sp)
    }
}

/** One album's contents, reusing the gallery grid behaviour. */
@Composable
fun AlbumDetailScreen(
    album: String,
    onBack: () -> Unit,
    onOpenItem: (MediaItem) -> Unit
) {
    val context = LocalContext.current
    val all = rememberMediaItems()
    val trashed = MetaStore.trashed(context)
    val hidden = MetaStore.hidden(context)
    val visible = all.filter { it.id !in trashed && it.id !in hidden }
    val items = when (album) {
        "photos" -> visible.filter { !it.isVideo }
        "videos" -> visible.filter { it.isVideo }
        "favorites" -> visible.filter { MetaStore.isFavorite(context, it.id) }
        else -> visible
    }
    val title = when (album) {
        "photos" -> "Photos"
        "videos" -> "Videos"
        "favorites" -> "Favorites"
        else -> "All"
    }
    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar(title, onBack)
        if (items.isEmpty()) {
            Text(
                "Nothing here yet.", color = Color.Gray, fontSize = 14.sp,
                modifier = Modifier.padding(24.dp)
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(items) { item ->
                    MediaThumbnail(
                        item,
                        Modifier.aspectRatio(1f).clickable { onOpenItem(item) }
                    )
                }
            }
        }
    }
}

/** Gallery search: filter by file name or by date text (e.g. "2026" or "Dec"). */
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenItem: (MediaItem) -> Unit
) {
    val context = LocalContext.current
    val all = rememberMediaItems()
    val trashed = MetaStore.trashed(context)
    val hidden = MetaStore.hidden(context)
    var query by remember { mutableStateOf("") }
    val dateFormat = remember { SimpleDateFormat("dd MMM yyyy", Locale.US) }
    val visible = all.filter { it.id !in trashed && it.id !in hidden }
    val results = if (query.isBlank()) {
        visible
    } else {
        visible.filter { item ->
            item.name.contains(query, ignoreCase = true) ||
                dateFormat.format(Date(item.dateTakenMillis))
                    .contains(query, ignoreCase = true)
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Search", onBack)
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Name or date") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(14.dp)
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(results) { item ->
                MediaThumbnail(
                    item,
                    Modifier.aspectRatio(1f).clickable { onOpenItem(item) }
                )
            }
        }
    }
}

/** Memories: captures grouped by month, newest first. */
@Composable
fun MemoriesScreen(
    onBack: () -> Unit,
    onOpenItem: (MediaItem) -> Unit
) {
    val context = LocalContext.current
    val all = rememberMediaItems()
    val trashed = MetaStore.trashed(context)
    val hidden = MetaStore.hidden(context)
    val visible = all.filter { it.id !in trashed && it.id !in hidden }
    val monthFormat = remember { SimpleDateFormat("MMMM yyyy", Locale.US) }
    val grouped = visible.groupBy { monthFormat.format(Date(it.dateTakenMillis)) }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        SubTopBar("Memories", onBack)
        if (grouped.isEmpty()) {
            Text(
                "No memories yet — they appear here grouped by month.",
                color = Color.Gray, fontSize = 14.sp, modifier = Modifier.padding(24.dp)
            )
        }
        androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize()) {
            grouped.forEach { (month, monthItems) ->
                item {
                    Text(
                        month,
                        color = Color.White, fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 8.dp)
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        monthItems.take(3).forEach { item ->
                            MediaThumbnail(
                                item,
                                Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clickable { onOpenItem(item) }
                            )
                        }
                        repeat(3 - minOf(3, monthItems.size)) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${monthItems.size} items",
                        color = Color.Gray, fontSize = 12.sp,
                        modifier = Modifier.padding(start = 16.dp)
                    )
                }
            }
        }
    }
}
