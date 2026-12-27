// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.engine

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLUtils
import org.freeelite.model.EffectFrame
import org.freeelite.model.EffectSpec
import org.freeelite.model.LayerFrame
import org.freeelite.model.parseEffectManifest
import org.freeelite.model.quad
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Effects shipped with the app, keyed "id@major". Each is a folder with a manifest.json. */
fun loadEffects(assets: AssetManager): Map<String, EffectSpec> =
    assets.list("").orEmpty()
        .filter { dir -> assets.list(dir).orEmpty().contains("manifest.json") }
        .map { dir -> parseEffectManifest(assets.readText("$dir/manifest.json")) }
        .associateBy { it.key }

private fun AssetManager.readText(path: String) = open(path).bufferedReader().use { it.readText() }

/**
 * Draws one frame of a preset. Each layer is drawn into an offscreen target, its effects are
 * ping-ponged between two targets, then it is blended onto the output. Two targets are enough
 * for any number of layers, so GPU memory does not grow with the preset.
 *
 * All methods must be called on the GL thread.
 */
class PresetRenderer(private val assets: AssetManager, private val effects: Map<String, EffectSpec>) {

    private class Picture(val texture: Int, var width: Int, var height: Int, val video: Boolean = false) {
        val transform = FloatArray(16)
    }

    private var videoProgram = 0

    private val pictures = HashMap<String, Picture>()
    private val effectPrograms = HashMap<String, List<Int>>()
    private var textureProgram = 0
    private var targets: Pair<Target, Target>? = null

    private val quadBuffer = floats(8)
    private val quadUv = floats(8).apply { put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)).position(0) }
    private val screenQuad = floats(8).apply { put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)).position(0) }
    private val screenUv = floats(8).apply { put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)).position(0) }

    private fun floats(count: Int) =
        ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    /** Call when a new GL context exists. Handles from an earlier context are already gone. */
    fun onContextCreated() {
        pictures.clear()
        effectPrograms.clear()
        targets = null
        videoProgram = 0
        textureProgram = Gl.program(
            assets.readText("engine/layer.vert"), assets.readText("engine/texture.frag"), "texture",
        )
    }

    /** The bitmap must be ARGB_8888. Android keeps those premultiplied, which the shaders expect. */
    fun setPicture(slot: String, bitmap: Bitmap) {
        removePicture(slot)
        val texture = Gl.texture()
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        pictures[slot] = Picture(texture, bitmap.width, bitmap.height)
    }

    /** Returns an external texture for a decoder to draw into. Nothing shows until updateVideo. */
    fun createVideo(key: String): Int {
        removePicture(key)
        val id = IntArray(1)
        GLES30.glGenTextures(1, id, 0)
        val target = GLES11Ext.GL_TEXTURE_EXTERNAL_OES
        GLES30.glBindTexture(target, id[0])
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        pictures[key] = Picture(id[0], 0, 0, video = true)
        return id[0]
    }

    fun updateVideo(key: String, width: Int, height: Int, transform: FloatArray) {
        val picture = pictures[key] ?: return
        picture.width = width
        picture.height = height
        transform.copyInto(picture.transform)
    }

    fun removePicture(slot: String) {
        pictures.remove(slot)?.let { Gl.deleteTexture(it.texture) }
    }

    fun render(
        layers: List<LayerFrame>,
        canvasWidth: Int,
        canvasHeight: Int,
        background: String,
        width: Int,
        height: Int,
        outputFramebuffer: Int = 0,
    ) {
        var (front, back) = targets(width, height)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, outputFramebuffer)
        val rgb = background.removePrefix("#").toInt(16)
        GLES30.glClearColor((rgb shr 16 and 255) / 255f, (rgb shr 8 and 255) / 255f, (rgb and 255) / 255f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)

        for (layer in layers) {
            val picture = pictures[layer.pictureKey] ?: continue
            if (layer.opacity <= 0.0 || picture.width <= 0 || picture.height <= 0) continue

            GLES30.glDisable(GLES30.GL_BLEND)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, front.framebuffer)
            GLES30.glClearColor(0f, 0f, 0f, 0f)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            quadBuffer.position(0)
            quadBuffer.put(layer.quad(canvasWidth, canvasHeight, picture.width, picture.height))
            quadBuffer.position(0)
            if (picture.video) drawVideo(picture) else drawTexture(picture.texture, 1f, quadBuffer, quadUv)

            for (effect in layer.effects) {
                for (program in programs(effect.use)) {
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, back.framebuffer)
                    applyEffect(program, effect, front.texture)
                    front = back.also { back = front }
                }
            }

            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, outputFramebuffer)
            GLES30.glEnable(GLES30.GL_BLEND)
            GLES30.glBlendFunc(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            drawTexture(front.texture, layer.opacity.toFloat(), screenQuad, screenUv)
        }
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun targets(width: Int, height: Int): Pair<Target, Target> {
        targets?.let { if (it.first.width == width && it.first.height == height) return it }
        targets?.let { it.first.release(); it.second.release() }
        return (Target(width, height) to Target(width, height)).also { targets = it }
    }

    private fun programs(use: String): List<Int> = effectPrograms.getOrPut(use) {
        val spec = effects.getValue(use)
        val vertex = assets.readText("common/fullscreen.vert")
        spec.passes.map { Gl.program(vertex, assets.readText("${spec.dir}/$it"), "$use/$it") }
    }

    private fun drawTexture(texture: Int, opacity: Float, position: java.nio.FloatBuffer, uv: java.nio.FloatBuffer) {
        GLES30.glUseProgram(textureProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(textureProgram, "uInput"), 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(textureProgram, "uOpacity"), opacity)
        drawStrip(position, uv)
    }

    private fun drawStrip(position: java.nio.FloatBuffer, uv: java.nio.FloatBuffer) {
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, position)
        GLES30.glVertexAttribPointer(1, 2, GLES30.GL_FLOAT, false, 0, uv)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glDisableVertexAttribArray(0)
        GLES30.glDisableVertexAttribArray(1)
    }

    private fun drawVideo(picture: Picture) {
        if (videoProgram == 0) {
            videoProgram = Gl.program(
                assets.readText("engine/video.vert"), assets.readText("engine/video.frag"), "video",
            )
        }
        GLES30.glUseProgram(videoProgram)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, picture.texture)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(videoProgram, "uInput"), 0)
        GLES30.glUniformMatrix4fv(
            GLES30.glGetUniformLocation(videoProgram, "uTransform"), 1, false, picture.transform, 0,
        )
        drawStrip(quadBuffer, quadUv)
    }

    /** Uniform names are the parameter names in the effect's manifest. */
    private fun applyEffect(program: Int, effect: EffectFrame, input: Int) {
        GLES30.glUseProgram(program)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, input)
        GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uInput"), 0)
        for ((name, value) in effect.numbers) {
            GLES30.glUniform1f(GLES30.glGetUniformLocation(program, name), value.toFloat())
        }
        for ((name, value) in effect.flags) {
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, name), if (value) 1 else 0)
        }
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
    }
}
