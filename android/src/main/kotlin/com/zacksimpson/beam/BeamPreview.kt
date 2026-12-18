package com.zacksimpson.beam

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.compose.ui.graphics.asAndroidBitmap
import com.thelightphone.sdk.LightMedia
import java.io.ByteArrayOutputStream
import kotlin.math.max

// small jpeg uploaded next to the media so texting the link shows a card (og:image).
// messaging apps skip big preview images, so this stays well under a camera original.
// re-encoding from pixels also drops exif, so it never carries location.
private const val PREVIEW_MAX_EDGE_PX = 1200
private const val PREVIEW_MAX_BYTES = 300 * 1024
private val PREVIEW_QUALITIES = intArrayOf(80, 65, 50)

/** null if the item can't be read, the link just has no preview then. */
suspend fun buildPreviewJpeg(media: LightMedia, item: LightMedia.Item): ByteArray? {
    val bitmap = when (item) {
        is LightMedia.Item.Image -> decodeImagePreview(media, item)
        is LightMedia.Item.Video ->
            media.decodeVideoThumbnail(item, PREVIEW_MAX_EDGE_PX).bitmap?.asAndroidBitmap()
    } ?: return null
    return encodeJpeg(bitmap)
}

private suspend fun decodeImagePreview(media: LightMedia, item: LightMedia.Item.Image): Bitmap? {
    // three small reads of the same file (size, orientation, pixels) instead of
    // holding the whole original in memory.
    val bounds = media.readItem(item) { input ->
        BitmapFactory.Options().apply { inJustDecodeBounds = true }
            .also { BitmapFactory.decodeStream(input, null, it) }
    } ?: return null
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val orientation = media.readItem(item) { input ->
        ExifInterface(input).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } ?: ExifInterface.ORIENTATION_NORMAL

    var sampleSize = 1
    while (max(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= PREVIEW_MAX_EDGE_PX) sampleSize *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val decoded = media.readItem(item) { input -> BitmapFactory.decodeStream(input, null, options) }
        ?: return null

    val rotated = rotateToMatchExif(decoded, orientation)
    val longest = max(rotated.width, rotated.height)
    if (longest <= PREVIEW_MAX_EDGE_PX) return rotated
    val scale = PREVIEW_MAX_EDGE_PX.toFloat() / longest
    return Bitmap.createScaledBitmap(
        rotated,
        (rotated.width * scale).toInt().coerceAtLeast(1),
        (rotated.height * scale).toInt().coerceAtLeast(1),
        true,
    )
}

// decoding doesn't apply exif orientation, so a portrait photo would come out sideways.
private fun rotateToMatchExif(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> {
            matrix.postRotate(90f)
            matrix.postScale(-1f, 1f)
        }
        ExifInterface.ORIENTATION_TRANSVERSE -> {
            matrix.postRotate(270f)
            matrix.postScale(-1f, 1f)
        }
        else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

private fun encodeJpeg(bitmap: Bitmap): ByteArray {
    var bytes = ByteArray(0)
    for (quality in PREVIEW_QUALITIES) {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        bytes = out.toByteArray()
        if (bytes.size <= PREVIEW_MAX_BYTES) break
    }
    return bytes
}
