package com.zacksimpson.beam

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalDensity
import com.thelightphone.sdk.LightMedia
import com.thelightphone.sdk.ui.LightGrid
import com.thelightphone.sdk.ui.LightLazyScrollView
import com.thelightphone.sdk.ui.LightScrollBarPosition
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.gridUnitsAsDp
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

    // decode at the tile's actual on-screen size, not the full 1080px default - a 3-column
    // tile is roughly a third of the screen wide, so decoding and holding a full-size
    // bitmap per tile would waste time and memory for no visible gain (same as
    // photos-tool's PhotoGrid, which sizes its own decode off the tile's measured width).
    val density = LocalDensity.current
    val tileWidthDp = rowHeightGridUnits.gridUnitsAsDp()
    val targetPx = remember(tileWidthDp, density) { with(density) { tileWidthDp.roundToPx() } }

    LightLazyScrollView(
        modifier = modifier.fillMaxSize(),
        scrollBarPosition = LightScrollBarPosition.Inside,
        uniformItemHeightGridUnits = rowHeightGridUnits,
        content = {
            itemsIndexed(rows, key = { _, row -> row.first().id }) { rowIndex, row ->
                mediaRow(row, rowIndex, media, targetPx, onSelect)
            }
        },
    )
}

@Composable
private fun mediaRow(
    row: List<LightMedia.Item>,
    rowIndex: Int,
    media: LightMedia,
    targetPx: Int,
    onSelect: (LightMedia.Item) -> Unit,
) {
    Row(modifier = Modifier.fillMaxSize()) {
        row.forEachIndexed { colIndex, item ->
            MediaTile(
                item = item,
                checkerA = (rowIndex + colIndex) % 2 == 0,
                media = media,
                targetPx = targetPx,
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
    targetPx: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // intentionally no outer per-screen cache here: a tile scrolled far enough out of
    // view is disposed and, if the shared LRU in BeamImageCache has since evicted its
    // bitmap under memory pressure from everything else scrolled through, re-fetching it
    // re-runs the same fade-in rather than holding every decoded bitmap for the life of
    // the screen.
    var bitmap by remember(item.id) { mutableStateOf<ImageBitmap?>(null) }
    var videoDurationSeconds by remember(item.id) { mutableStateOf<Int?>(null) }

    LaunchedEffect(item.id) {
        val decoded = decodeThumbnail(media, item, targetPx)
        bitmap = decoded.bitmap
        videoDurationSeconds = decoded.durationSeconds
    }

    val alpha = rememberFadeInAlpha(visible = bitmap != null)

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
        // duration label over the thumbnail, rather than a play icon (also what
        // photos-tool landed on, to match the LightOS Album tool's own look).
        videoDurationSeconds?.let { seconds ->
            LightText(
                text = formatVideoDuration(seconds),
                variant = LightTextVariant.Fine,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 0.45f.gridUnitsAsDp()),
            )
        }
    }
}
