package com.learn.deutsch.presentation.conversation

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.learn.deutsch.R

/** One photo, in its own shape (very tall ones gently cropped); tap to open it full screen. */
@Composable
fun HeroPhoto(photo: ImageBitmap, description: String, onOpen: () -> Unit) = Image(
    bitmap = photo,
    contentDescription = description,
    modifier = Modifier
        .fillMaxWidth()
        .aspectRatio((photo.width.toFloat() / photo.height).coerceIn(1.2f, 2f))
        .clip(RoundedCornerShape(12.dp))
        .clickable(onClick = onOpen),
    contentScale = ContentScale.Crop,
)

/**
 * Up to three photos from [photos], starting at [from]: one large on the left, two stacked on
 * the right (two side by side, or one full width). The last tile shows how many photos there
 * are when more exist. Tapping a tile calls [onOpen] with its index in [photos].
 */
@Composable
fun PhotoCollage(photos: List<StoryPhoto>, from: Int, onOpen: (Int) -> Unit) {
    val tiles = photos.drop(from).take(3)
    if (tiles.isEmpty()) return
    @Composable
    fun Tile(i: Int, modifier: Modifier) = Box(modifier.clip(RoundedCornerShape(8.dp)).clickable { onOpen(from + i) }) {
        Image(tiles[i].image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        if (i == tiles.lastIndex && from + tiles.size < photos.size) {
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.PhotoLibrary, null, Modifier.size(14.dp), tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text("${photos.size}", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
    Row(Modifier.fillMaxWidth().aspectRatio(16f / 9f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Tile(0, Modifier.weight(1.3f).fillMaxHeight())
        if (tiles.size > 1) Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            for (i in 1..tiles.lastIndex) Tile(i, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

/** Full-screen photos: swipe left / right, "2 / 5" counter with the photo's credit, ✕ or Back to close. */
@Composable
fun PhotoViewer(photos: List<StoryPhoto>, start: Int, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val pager = rememberPagerState(initialPage = start) { photos.size }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                Image(photos[page].image, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            }
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                Icon(Icons.Default.Close, stringResource(R.string.action_close), tint = Color.White)
            }
            Column(
                Modifier.align(Alignment.BottomCenter).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (photos.size > 1) Text("${pager.currentPage + 1} / ${photos.size}", color = Color.White)
                Text(
                    stringResource(R.string.story_image_credit, photos[pager.currentPage].credit),
                    color = Color.White.copy(alpha = 0.8f),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
    }
}
