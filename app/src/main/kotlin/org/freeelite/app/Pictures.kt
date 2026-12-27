// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.content.Context
import android.media.MediaMetadataRetriever
import android.media.ExifInterface
import android.net.Uri

private const val PREVIEW_SIDE = 960

/** Decodes a photo for preview: longest side at most PREVIEW_SIDE, upright, ARGB_8888. */
fun decodePhoto(resolver: ContentResolver, uri: Uri, maxSide: Int = PREVIEW_SIDE): Bitmap? = runCatching {
    fun open() = requireNotNull(resolver.openInputStream(uri))
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open().use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = requireNotNull(open().use { BitmapFactory.decodeStream(it, null, options) })

    val orientation = open().use {
        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    }
    val matrix = Matrix()
    val shrink = minOf(1f, maxSide.toFloat() / maxOf(decoded.width, decoded.height))
    matrix.postScale(shrink, shrink)
    when (orientation) {
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
    }
    val upright = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
    if (upright.config == Bitmap.Config.ARGB_8888) upright else upright.copy(Bitmap.Config.ARGB_8888, false)
}.getOrNull()

/** A numbered card shown until the user picks a photo, so the animation is visible right away. */
fun placeholder(number: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(540, 960, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val colors = intArrayOf(0xFF2E4A62.toInt(), 0xFF5B3A62.toInt(), 0xFF3A6248.toInt(), 0xFF62503A.toInt())
    canvas.drawColor(colors[(number - 1) % colors.size])
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 240f
        isFakeBoldText = true
    }
    canvas.drawText(number.toString(), 270f, 560f, paint)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 12f
    canvas.drawRect(30f, 30f, 510f, 930f, paint)
    return bitmap
}

/** Length of a video in ms, or 0 when it cannot be read. */
fun videoDuration(context: Context, uri: Uri): Int = retrieve(context, uri) {
    it.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toInt()
} ?: 0

/** A small picture for the timeline and the project list. */
fun thumbnail(context: Context, media: Media): Bitmap? {
    val uri = Uri.parse(media.uri)
    val full = if (media.video) {
        retrieve(context, uri) { it.getFrameAtTime(0) }
    } else {
        decodePhoto(context.contentResolver, uri)
    } ?: return null
    val scale = 160f / maxOf(full.width, full.height)
    return Bitmap.createScaledBitmap(
        full, maxOf(1, (full.width * scale).toInt()), maxOf(1, (full.height * scale).toInt()), true,
    )
}

private fun <T> retrieve(context: Context, uri: Uri, read: (MediaMetadataRetriever) -> T): T? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        read(retriever)
    } catch (e: RuntimeException) {
        null
    } finally {
        retriever.release()
    }
}
