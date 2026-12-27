// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.app

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import android.os.Handler
import android.os.Looper
import org.freeelite.engine.PresetRenderer
import org.freeelite.model.Canvas
import org.freeelite.model.EffectSpec
import org.freeelite.model.LayerFrame
import java.util.concurrent.ConcurrentHashMap
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/** A video layer that is on screen now, or will be very soon. */
class VideoRequest(val key: String, val uri: String, val positionMs: Int, val visible: Boolean)

class Scene(
    val canvas: Canvas,
    val layers: List<LayerFrame>,
    val pictures: Map<String, Bitmap>,
    val videos: List<VideoRequest>,
    val playing: Boolean,
)

/** Preview surface. It renders at most 960 px on the long side and only when asked to. */
class PreviewView(
    context: Context,
    effects: Map<String, EffectSpec>,
    private val onError: (String) -> Unit,
) : GLSurfaceView(context), GLSurfaceView.Renderer {

    private val renderer = PresetRenderer(context.assets, effects)
    private val uploaded = HashMap<String, Bitmap>()
    private val clips = ConcurrentHashMap<String, VideoClip>()
    private val main = Handler(Looper.getMainLooper())
    private val matrix = FloatArray(16)
    private val videoTextures = HashSet<String>()

    @Volatile
    private var scene: Scene? = null
    private var viewWidth = 1
    private var viewHeight = 1
    private var failed = false

    init {
        setEGLContextClientVersion(3)
        preserveEGLContextOnPause = true
        setRenderer(this)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun show(next: Scene) {
        val scale = minOf(1f, 960f / maxOf(next.canvas.width, next.canvas.height))
        val old = scene?.canvas
        if (old?.width != next.canvas.width || old.height != next.canvas.height) {
            holder.setFixedSize((next.canvas.width * scale).toInt(), (next.canvas.height * scale).toInt())
        }
        scene = next
        syncVideos(next)
        requestRender()
    }

    /** Frees the decoders, for example while another app is in front. */
    fun releaseVideos() {
        clips.values.forEach { it.release() }
        clips.clear()
    }

    private fun syncVideos(s: Scene) {
        val wanted = s.videos.associateBy { it.key }
        for ((key, clip) in clips) {
            val request = wanted[key]
            if (request == null || request.uri != clip.uri) {
                clips.remove(key)
                clip.release()
            } else {
                clip.open(context)
                clip.sync(request.positionMs, s.playing && request.visible)
            }
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) = guard {
        uploaded.clear()
        videoTextures.clear()
        failed = false
        renderer.onContextCreated()
        val stale = clips.values.toList()
        clips.clear()
        main.post { stale.forEach { it.release() } }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width
        viewHeight = height
    }

    override fun onDrawFrame(gl: GL10?) = guard {
        val s = scene ?: return@guard
        for (key in uploaded.keys - s.pictures.keys) {
            renderer.removePicture(key)
            uploaded.remove(key)
        }
        for ((key, bitmap) in s.pictures) {
            if (uploaded[key] !== bitmap) {
                renderer.setPicture(key, bitmap)
                uploaded[key] = bitmap
            }
        }
        for (key in videoTextures - clips.keys) {
            renderer.removePicture(key)
            videoTextures.remove(key)
        }
        var added = false
        for (request in s.videos) {
            if (clips[request.key] == null) {
                val clip = VideoClip(request.uri, renderer.createVideo(request.key))
                clip.surfaceTexture.setOnFrameAvailableListener {
                    clip.frameWaiting = true
                    requestRender()
                }
                clips[request.key] = clip
                videoTextures.add(request.key)
                added = true
            }
        }
        // the player is opened on the main thread, once the texture exists
        if (added) main.post { scene?.let { syncVideos(it) } }
        for ((key, clip) in clips) {
            // a clip released by the main thread a moment ago may throw, skip it
            runCatching {
                if (clip.frameWaiting) {
                    clip.frameWaiting = false
                    clip.surfaceTexture.updateTexImage()
                    clip.hasFrame = true
                }
                if (clip.hasFrame) {
                    clip.surfaceTexture.getTransformMatrix(matrix)
                    renderer.updateVideo(key, clip.width, clip.height, matrix)
                }
            }
        }
        renderer.render(s.layers, s.canvas.width, s.canvas.height, s.canvas.background, viewWidth, viewHeight)
    }

    private inline fun guard(block: () -> Unit) {
        if (failed) return
        try {
            block()
        } catch (e: RuntimeException) {
            // a broken community shader must not take the app down
            failed = true
            post { onError(e.message ?: e.toString()) }
        }
    }
}
