// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.engine

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.Surface
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit

/** Opens the first track of the given kind ("video/" or "audio/"), or returns null. */
internal fun openTrack(context: Context, uri: Uri, kind: String): Pair<MediaExtractor, MediaFormat>? {
    val extractor = MediaExtractor()
    extractor.setDataSource(context, uri, null)
    for (i in 0 until extractor.trackCount) {
        val format = extractor.getTrackFormat(i)
        if (format.getString(MediaFormat.KEY_MIME)?.startsWith(kind) == true) {
            extractor.selectTrack(i)
            return extractor to format
        }
    }
    extractor.release()
    return null
}

private fun rotationOf(context: Context, uri: Uri): Int {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(context, uri)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toInt() ?: 0
    } finally {
        retriever.release()
    }
}

/**
 * Decodes one video into a texture, frame by frame in timeline order, so that export does not
 * depend on how fast the phone is. Use on the GL thread.
 */
internal class VideoSource(context: Context, uri: Uri, texture: Int) {
    private val extractor: MediaExtractor
    private val decoder: MediaCodec
    private val surfaceTexture = SurfaceTexture(texture)
    private val surface = Surface(surfaceTexture)
    private val arrived = Semaphore(0)
    private val info = MediaCodec.BufferInfo()
    private var inputDone = false
    private var outputDone = false
    private var lastUs = -1L

    var width = 0
        private set
    var height = 0
        private set
    var hasFrame = false
        private set
    val matrix = FloatArray(16)

    init {
        val (source, format) = requireNotNull(openTrack(context, uri, "video/")) { "no video track" }
        extractor = source
        val rotation = rotationOf(context, uri)
        format.setInteger("rotation-degrees", rotation)
        val w = format.getInteger(MediaFormat.KEY_WIDTH)
        val h = format.getInteger(MediaFormat.KEY_HEIGHT)
        width = if (rotation % 180 == 0) w else h
        height = if (rotation % 180 == 0) h else w
        surfaceTexture.setOnFrameAvailableListener { arrived.release() }
        decoder = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
        decoder.configure(format, surface, null, 0)
        decoder.start()
    }

    /** Puts the first frame at or after targetUs into the texture. */
    fun advanceTo(targetUs: Long) {
        if (hasFrame && targetUs <= lastUs) return
        if (!hasFrame || targetUs - lastUs > 2_000_000) {
            extractor.seekTo(targetUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            decoder.flush()
            inputDone = false
            outputDone = false
        }
        var idle = 0
        while (!outputDone) {
            feed()
            val index = decoder.dequeueOutputBuffer(info, 10_000)
            if (index < 0) {
                check(++idle < 500) { "video decoder stopped responding" }
                continue
            }
            idle = 0
            val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
            val show = info.size > 0 && (end || info.presentationTimeUs >= targetUs)
            decoder.releaseOutputBuffer(index, show)
            if (end) outputDone = true
            if (show) {
                check(arrived.tryAcquire(2, TimeUnit.SECONDS)) { "video frame did not arrive" }
                surfaceTexture.updateTexImage()
                surfaceTexture.getTransformMatrix(matrix)
                lastUs = info.presentationTimeUs
                hasFrame = true
                return
            }
        }
    }

    private fun feed() {
        if (inputDone) return
        val index = decoder.dequeueInputBuffer(0)
        if (index < 0) return
        val size = extractor.readSampleData(requireNotNull(decoder.getInputBuffer(index)), 0)
        if (size < 0) {
            decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            inputDone = true
        } else {
            decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
            extractor.advance()
        }
    }

    fun release() {
        runCatching { decoder.stop() }
        decoder.release()
        extractor.release()
        surface.release()
        surfaceTexture.release()
    }
}
