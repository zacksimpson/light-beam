package com.zacksimpson.beam

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.media.ExifInterface
import androidx.compose.ui.graphics.asAndroidBitmap
import com.thelightphone.sdk.LightMedia
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min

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
                ?.let { withPlayIcon(it) }
    } ?: return null
    return encodeJpeg(bitmap)
}

// same triangle as the light ui play icon (ic_play_white, a 33x40 viewport), centered
// so a video's preview doesn't read as a photo. a faint dark disc behind it keeps it
// visible over bright frames.
private const val PLAY_ICON_WIDTH = 33f
private const val PLAY_ICON_HEIGHT = 40f
private const val PLAY_DISC_FRACTION = 0.24f

private fun withPlayIcon(source: Bitmap): Bitmap {
    // the decoded frame can be immutable or hardware backed, so draw on a copy
    val frame = source.copy(Bitmap.Config.ARGB_8888, true) ?: return source
    val canvas = Canvas(frame)
    val cx = frame.width / 2f
    val cy = frame.height / 2f
    val discRadius = min(frame.width, frame.height) * PLAY_DISC_FRACTION / 2f

    canvas.drawCircle(cx, cy, discRadius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(115, 0, 0, 0)
    })

    val iconHeight = discRadius
    val iconWidth = iconHeight * PLAY_ICON_WIDTH / PLAY_ICON_HEIGHT
    // a triangle looks off-center when its bounding box is, so nudge it right a touch
    val left = cx - iconWidth / 2f + iconWidth * 0.08f
    val top = cy - iconHeight / 2f
    val triangle = Path().apply {
        moveTo(left, top)
        lineTo(left + iconWidth, cy)
        lineTo(left, top + iconHeight)
        close()
    }
    canvas.drawPath(triangle, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
    return frame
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
