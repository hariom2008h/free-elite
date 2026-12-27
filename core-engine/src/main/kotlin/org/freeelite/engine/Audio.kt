// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import org.freeelite.model.MIX_RATE
import org.freeelite.model.Mixer
import org.freeelite.model.SoundPart
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.ShortBuffer
import java.nio.channels.FileChannel

internal class Sample(val data: ByteArray, val timeUs: Long, val flags: Int)

internal class EncodedAudio(val format: MediaFormat, val samples: List<Sample>)

/**
 * Mixes all parts and encodes them to AAC. The raw mix lives in a mapped temporary file,
 * so long timelines do not fill the heap. Returns null when there is no sound at all.
 */
internal fun encodeAudio(
    context: Context,
    parts: List<SoundPart>,
    uris: Map<String, String>,
    durationMs: Int,
    temp: File,
    cancelled: () -> Boolean,
): EncodedAudio? {
    val frames = Mixer.frameOf(durationMs)
    if (parts.isEmpty() || frames <= 0) return null
    RandomAccessFile(temp, "rw").use { file ->
        file.setLength(0)
        file.setLength(frames * 4L)
        val mix = file.channel.map(FileChannel.MapMode.READ_WRITE, 0, frames * 4L)
            .order(ByteOrder.nativeOrder()).asShortBuffer()
        var heard = false
        for (part in parts) {
            val uri = uris[part.slot] ?: continue
            if (mixPart(context, Uri.parse(uri), part, mix, cancelled)) heard = true
        }
        return if (heard) encode(mix, frames, cancelled) else null
    }
}

/** Returns false when the file has no sound. */
private fun mixPart(context: Context, uri: Uri, part: SoundPart, mix: ShortBuffer, cancelled: () -> Boolean): Boolean {
    val (extractor, format) = openTrack(context, uri, "audio/") ?: return false
    val decoder = MediaCodec.createDecoderByType(requireNotNull(format.getString(MediaFormat.KEY_MIME)))
    try {
        decoder.configure(format, null, null, 0)
        decoder.start()
        val mixer = Mixer(mix, part)
        val fromUs = part.sourceStartMs * 1000L
        val untilUs = (part.sourceStartMs + part.endMs - part.startMs) * 1000L
        extractor.seekTo(fromUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
        var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var floats = false
        var chunk = ShortArray(0)
        val info = MediaCodec.BufferInfo()
        var inputDone = false
        var idle = 0
        var heard = false
        while (!cancelled()) {
            if (!inputDone) {
                val index = decoder.dequeueInputBuffer(5_000)
                if (index >= 0) {
                    val size = extractor.readSampleData(requireNotNull(decoder.getInputBuffer(index)), 0)
                    if (size < 0 || extractor.sampleTime > untilUs) {
                        decoder.queueInputBuffer(index, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        decoder.queueInputBuffer(index, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }
            val index = decoder.dequeueOutputBuffer(info, 5_000)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val out = decoder.outputFormat
                rate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                channels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                // 4 is AudioFormat.ENCODING_PCM_FLOAT, the key exists from API 24
                floats = out.containsKey("pcm-encoding") && out.getInteger("pcm-encoding") == 4
            } else if (index >= 0) {
                idle = 0
                val buffer = requireNotNull(decoder.getOutputBuffer(index)).order(ByteOrder.nativeOrder())
                buffer.position(info.offset)
                buffer.limit(info.offset + info.size)
                val count = info.size / (if (floats) 4 else 2)
                if (chunk.size < count) chunk = ShortArray(count)
                if (floats) {
                    val values = buffer.asFloatBuffer()
                    for (i in 0 until count) chunk[i] = (values.get(i).coerceIn(-1f, 1f) * 32767).toInt().toShort()
                } else {
                    buffer.asShortBuffer().get(chunk, 0, count)
                }
                if (count > 0) {
                    mixer.add(chunk, count / channels, channels, rate, info.presentationTimeUs)
                    heard = true
                }
                decoder.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            } else if (inputDone && ++idle > 200) {
                break
            }
        }
        return heard
    } finally {
        runCatching { decoder.stop() }
        decoder.release()
        extractor.release()
    }
}

private fun encode(mix: ShortBuffer, frames: Int, cancelled: () -> Boolean): EncodedAudio {
    val wanted = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, MIX_RATE, 2)
    wanted.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
    wanted.setInteger(MediaFormat.KEY_BIT_RATE, 160_000)
    wanted.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16_384)
    val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
    try {
        encoder.configure(wanted, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()
        val samples = ArrayList<Sample>()
        var format: MediaFormat? = null
        val info = MediaCodec.BufferInfo()
        var sent = 0
        var inputDone = false
        var idle = 0
        while (true) {
            check(!cancelled()) { "cancelled" }
            if (!inputDone) {
                val index = encoder.dequeueInputBuffer(5_000)
                if (index >= 0) {
                    val buffer: ByteBuffer = requireNotNull(encoder.getInputBuffer(index))
                    buffer.clear()
                    buffer.order(ByteOrder.nativeOrder())
                    val count = minOf(buffer.remaining() / 4, frames - sent)
                    val view = buffer.asShortBuffer()
                    for (i in 0 until count * 2) view.put(mix.get(sent * 2 + i))
                    val timeUs = sent * 1_000_000L / MIX_RATE
                    sent += count
                    inputDone = sent >= frames
                    val flags = if (inputDone) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0
                    encoder.queueInputBuffer(index, 0, count * 4, timeUs, flags)
                }
            }
            val index = encoder.dequeueOutputBuffer(info, 5_000)
            if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                format = encoder.outputFormat
            } else if (index >= 0) {
                idle = 0
                if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    val buffer = requireNotNull(encoder.getOutputBuffer(index))
                    buffer.position(info.offset)
                    val data = ByteArray(info.size)
                    buffer.get(data)
                    samples.add(Sample(data, info.presentationTimeUs, info.flags))
                }
                encoder.releaseOutputBuffer(index, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            } else if (inputDone) {
                check(++idle < 500) { "audio encoder stopped responding" }
            }
        }
        return EncodedAudio(requireNotNull(format) { "audio encoder gave no format" }, samples)
    } finally {
        runCatching { encoder.stop() }
        encoder.release()
    }
}
