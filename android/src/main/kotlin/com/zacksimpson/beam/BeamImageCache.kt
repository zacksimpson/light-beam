package com.zacksimpson.beam

import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import com.thelightphone.sdk.LightMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

// same shape as photos-tool's AssetImageLoader: decoding is CPU-bound, so a fast scroll
// over many grid tiles can otherwise fire a decode per tile at once and starve the UI
// thread. cached by (item id, targetPx) - the grid wants small tile-sized decodes, a
// detail view wants much bigger ones, so the same item at a different size gets its own
// entry rather than one call serving a blurry or oversized bitmap to the other. images
// and videos get separate semaphores - pulling a video frame via MediaMetadataRetriever
// is much heavier than a JPEG downsample, so a couple of videos scrolling into view
// shouldn't be able to clog the same pool and stall every photo thumbnail behind them.
//
// photos-tool's own cache is also unbounded, but its demo data is a handful of sample
// images reused everywhere, so it never grows. a real library has hundreds of unique
// photos/videos, so an unbounded cache here just keeps every decoded bitmap forever as
// you scroll - bounding it by actual decoded size (not just entry count) is what makes
// tiles scrolled well out of view actually get released, instead of the held memory only
// ever growing for the life of the screen. kept deliberately tight - roughly a screen or
// two of tiles, not a deep scrollback buffer, so it empties aggressively rather than
// quietly becoming another unbounded cache at a bigger number.
private const val CACHE_BUDGET_KB = 4 * 1024
private val cache = object : LruCache<Pair<Long, Int>, ImageBitmap>(CACHE_BUDGET_KB) {
    override fun sizeOf(key: Pair<Long, Int>, value: ImageBitmap): Int =
        (value.width * value.height * 4) / 1024
}
private val imageDecodeSemaphore = Semaphore(permits = 3)
private val videoDecodeSemaphore = Semaphore(permits = 1)

// a fast fling passes many tiles in well under this window; waiting this long before even
// starting a decode means those tiles are never decoded at all (the LaunchedEffect that
// calls this is cancelled the moment its tile leaves composition, cancelling this delay
// right along with it) - only tiles the scroll actually settles on pay the decode cost.
private const val DECODE_START_DELAY_MS = 150L

suspend fun decodeThumbnail(media: LightMedia, item: LightMedia.Item, targetPx: Int): ImageBitmap? {
    val key = item.id to targetPx
    cache[key]?.let { return it }
    delay(DECODE_START_DELAY_MS)
    val semaphore = if (item is LightMedia.Item.Video) videoDecodeSemaphore else imageDecodeSemaphore
    return semaphore.withPermit {
        cache[key]?.let { return@withPermit it }
        withContext(Dispatchers.Default) {
            val decoded = when (item) {
                is LightMedia.Item.Image -> media.decodeImage(item, targetPx)
                is LightMedia.Item.Video -> media.decodeVideoThumbnail(item, targetPx)
            }
            decoded?.also { cache.put(key, it) }
        }
    }
}
