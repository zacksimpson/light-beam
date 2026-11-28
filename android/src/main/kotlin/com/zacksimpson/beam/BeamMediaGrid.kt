package com.zacksimpson.beam

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.thelightphone.sdk.LightMedia
import com.thelightphone.sdk.ui.LightGrid
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightLazyScrollView
import com.thelightphone.sdk.ui.LightScrollBarPosition
import com.thelightphone.sdk.ui.lightClickable

private const val GRID_COLUMNS = 3

// LightOS's own album tool checkerboards two greys under a thumbnail until it's decoded.
// same colors photos-tool uses (read off a screenshot of the real app; there's no SDK
// color token for it).
private val CheckerColorA = Color(0xFFD8D8D8)
private val CheckerColorB = Color(0xFFB0ABAB)

/** edge-to-edge 3-column grid, same shape as photos-tool's PhotoGrid: one unified,
 *  already-chronologically-sorted list of photos and videos together (no separate
 *  sections), laid out as rows of 3 inside LightLazyScrollView rather than
 *  LazyVerticalGrid, so it gets the SDK's own scrollbar. */
@Composable
fun BeamMediaGrid(
    items: List<LightMedia.Item>,
    media: LightMedia,
    onSelect: (LightMedia.Item) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowHeightGridUnits = LightGrid.WIDTH.toFloat() / GRID_COLUMNS
    val rows = remember(items) { items.chunked(GRID_COLUMNS) }
    val loadedByKey = remember { mutableMapOf<Long, ImageBitmap>() }

    LightLazyScrollView(
        modifier = modifier.fillMaxSize(),
        scrollBarPosition = LightScrollBarPosition.Inside,
        uniformItemHeightGridUnits = rowHeightGridUnits,
        content = {
            itemsIndexed(rows, key = { _, row -> row.first().id }) { rowIndex, row ->
                mediaRow(row, rowIndex, media, loadedByKey, onSelect)
            }
        },
    )
}

@Composable
private fun mediaRow(
    row: List<LightMedia.Item>,
    rowIndex: Int,
    media: LightMedia,
    loadedByKey: MutableMap<Long, ImageBitmap>,
    onSelect: (LightMedia.Item) -> Unit,
) {
    Row(modifier = Modifier.fillMaxSize()) {
        row.forEachIndexed { colIndex, item ->
            MediaTile(
                item = item,
                checkerA = (rowIndex + colIndex) % 2 == 0,
                media = media,
                loadedByKey = loadedByKey,
                onClick = { onSelect(item) },
                modifier = Modifier.weight(1f).aspectRatio(1f),
            )
        }
        repeat(GRID_COLUMNS - row.size) {
            Box(modifier = Modifier.weight(1f).aspectRatio(1f))
        }
    }
}

@Composable
private fun MediaTile(
    item: LightMedia.Item,
    checkerA: Boolean,
    media: LightMedia,
    loadedByKey: MutableMap<Long, ImageBitmap>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var bitmap by remember(item.id) { mutableStateOf(loadedByKey[item.id]) }

    LaunchedEffect(item.id) {
        if (item !is LightMedia.Item.Image || loadedByKey.containsKey(item.id)) return@LaunchedEffect
        val decoded = decodeThumbnail(media, item)
        if (decoded != null) {
            loadedByKey[item.id] = decoded
            bitmap = decoded
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (bitmap != null) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "mediaFadeIn",
    )

    Box(modifier = modifier.lightClickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (checkerA) CheckerColorA else CheckerColorB),
        )
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(alpha),
            )
        }
        if (item is LightMedia.Item.Video) {
            LightIcon(
                icon = LightIcons.PLAY,
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}
