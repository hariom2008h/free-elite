// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import kotlin.math.abs

/**
 * The decoder behind one video layer. The texture side belongs to the GL thread,
 * the player is only touched on the main thread.
 */
class VideoClip(val uri: String, texture: Int) {
    val surfaceTexture = SurfaceTexture(texture)

    @Volatile var frameWaiting = false
    @Volatile var width = 0
    @Volatile var height = 0
    var hasFrame = false

    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var ready = false
    private var seeking = false
    private var wanted = 0
    private var shown = -1
    private var playing = false
    private var released = false

    fun open(context: Context) {
        if (released || player != null) return
        val target = Surface(surfaceTexture).also { surface = it }
        val next = MediaPlayer()
        player = next
        runCatching {
            next.setDataSource(context, Uri.parse(uri))
            next.setSurface(target)
            next.setOnVideoSizeChangedListener { _, w, h -> width = w; height = h }
            next.setOnPreparedListener {
                ready = true
                apply()
            }
            next.setOnSeekCompleteListener {
                seeking = false
                apply()
            }
            next.setOnErrorListener { _, _, _ -> ready = false; true }
            next.prepareAsync()
        }
    }

    fun sync(positionMs: Int, play: Boolean) {
        wanted = positionMs
        playing = play
        apply()
    }

    private fun apply() {
        val p = player ?: return
        if (!ready) return
        if (playing) {
            if (!p.isPlaying) {
                seek(wanted)
                p.start()
            } else if (!seeking && abs(p.currentPosition - wanted) > 350) {
                seek(wanted)
            }
        } else {
            if (p.isPlaying) p.pause()
            if (!seeking && abs(wanted - shown) > 20) seek(wanted)
        }
    }

    private fun seek(ms: Int) {
        val p = player ?: return
        seeking = true
        shown = ms
        // seeking to exactly 0 does not always produce a frame on a fresh player
        p.seekTo(maxOf(1, ms).toLong(), MediaPlayer.SEEK_CLOSEST)
    }

    fun release() {
        released = true
        ready = false
        player?.release()
        player = null
        surface?.release()
        surface = null
        surfaceTexture.release()
    }
}
