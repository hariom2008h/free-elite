// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.engine

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import org.freeelite.model.Preset
import org.freeelite.model.frameAt
import org.freeelite.model.soundParts
import java.io.File
import java.nio.ByteBuffer

class ExportSettings(val width: Int, val height: Int, val fps: Int, val bitrate: Int)

/**
 * Renders a preset to an MP4 file. Every frame is computed from its own timestamp, so a slow
 * phone takes longer but never drops frames. Blocks the calling thread.
 *
 * picture returns the photo for a slot at export quality; uris maps video and audio slots.
 */
class Exporter(
    private val context: Context,
    private val preset: Preset,
    private val uris: Map<String, String>,
    private val picture: (slot: String) -> Bitmap,
) {
    fun export(
        settings: ExportSettings,
        output: File,
        onProgress: (Float) -> Unit,
        cancelled: () -> Boolean,
    ) {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, settings.width, settings.height)
        check(MediaCodecList(MediaCodecList.REGULAR_CODECS).findEncoderForFormat(format) != null) {
            "This phone cannot encode ${settings.width}x${settings.height}. Try 720p."
        }
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        format.setInteger(MediaFormat.KEY_BIT_RATE, settings.bitrate)
        format.setInteger(MediaFormat.KEY_FRAME_RATE, settings.fps)
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)

        val duration = preset.canvas.durationMs
        val temp = File(output.path + ".pcm")
        val audio = try {
            encodeAudio(context, preset.soundParts(), uris, duration, temp, cancelled)
        } finally {
            temp.delete()
        }
        check(!cancelled()) { "cancelled" }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val videos = HashMap<String, VideoSource>()
        var egl: EncoderEgl? = null
        var muxer: MediaMuxer? = null
        var complete = false
        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val input = encoder.createInputSurface()
            val gl = EncoderEgl(input).also { egl = it }
            input.release()
            encoder.start()
            val renderer = PresetRenderer(context.assets, loadEffects(context.assets))
            renderer.onContextCreated()
            val file = MediaMuxer(output.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }

            val info = MediaCodec.BufferInfo()
            var track = -1

            fun drain(end: Boolean) {
                var idle = 0
                while (true) {
                    val index = encoder.dequeueOutputBuffer(info, if (end) 10_000L else 0L)
                    if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        track = file.addTrack(encoder.outputFormat)
                        val sound = audio?.let { file.addTrack(it.format) }
                        file.start()
                        if (audio != null && sound != null) {
                            val meta = MediaCodec.BufferInfo()
                            for (s in audio.samples) {
                                meta.set(0, s.data.size, s.timeUs, s.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv())
                                file.writeSampleData(sound, ByteBuffer.wrap(s.data), meta)
                            }
                        }
                    } else if (index >= 0) {
                        idle = 0
                        val config = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                        if (info.size > 0 && !config && track >= 0) {
                            file.writeSampleData(track, requireNotNull(encoder.getOutputBuffer(index)), info)
                        }
                        encoder.releaseOutputBuffer(index, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    } else {
                        if (!end) return
                        check(++idle < 500) { "video encoder stopped responding" }
                    }
                }
            }

            val loaded = HashSet<String>()
            val total = ((duration.toLong() * settings.fps + 999) / 1000).toInt()
            for (frame in 0 until total) {
                check(!cancelled()) { "cancelled" }
                val timeMs = frame * 1000.0 / settings.fps
                val layers = preset.frameAt(timeMs)

                // keep only what this frame needs, decoders and photo textures are scarce
                val needed = layers.map { it.pictureKey }.toSet()
                for (key in videos.keys - needed) {
                    videos.remove(key)?.release()
                    renderer.removePicture(key)
                }
                for (key in loaded - needed) {
                    loaded.remove(key)
                    renderer.removePicture(key)
                }
                for (layer in layers) {
                    val key = layer.pictureKey
                    val uri = uris[layer.slot]
                    if (layer.video && uri != null) {
                        val source = videos.getOrPut(key) {
                            VideoSource(context, Uri.parse(uri), renderer.createVideo(key))
                        }
                        source.advanceTo((layer.sourceMs * 1000).toLong())
                        if (source.hasFrame) renderer.updateVideo(key, source.width, source.height, source.matrix)
                    } else if (loaded.add(key)) {
                        val bitmap = picture(layer.slot)
                        renderer.setPicture(key, bitmap)
                        bitmap.recycle()
                    }
                }

                renderer.render(
                    layers, preset.canvas.width, preset.canvas.height, preset.canvas.background,
                    settings.width, settings.height,
                )
                gl.submit(frame * 1_000_000_000L / settings.fps)
                drain(false)
                if (frame % 5 == 0) onProgress(frame.toFloat() / total)
            }
            encoder.signalEndOfInputStream()
            drain(true)
            file.stop()
            complete = true
            onProgress(1f)
        } finally {
            videos.values.forEach { it.release() }
            runCatching { encoder.stop() }
            encoder.release()
            runCatching { muxer?.release() }
            egl?.release()
            if (!complete) output.delete()
        }
    }
}
