package com.zacksimpson.beam

import androidx.compose.ui.graphics.ImageBitmap
import com.thelightphone.sdk.LightMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

// same shape as photos-tool's AssetImageLoader: JPEG/HEIC decode is CPU-bound, so a fast
// scroll over many grid tiles can otherwise fire a decode per tile at once and starve the
// UI thread. caps concurrency and caches by item id so re-scrolling back into view is free.
private val cache = ConcurrentHashMap<Long, ImageBitmap>()
private val decodeSemaphore = Semaphore(permits = 3)

suspend fun decodeThumbnail(media: LightMedia, item: LightMedia.Item.Image): ImageBitmap? {
    cache[item.id]?.let { return it }
    return decodeSemaphore.withPermit {
        cache[item.id]?.let { return@withPermit it }
        withContext(Dispatchers.Default) {
            media.decodeImage(item)?.also { cache[item.id] = it }
        }
    }
}
