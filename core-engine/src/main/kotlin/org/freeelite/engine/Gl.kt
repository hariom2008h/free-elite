// SPDX-License-Identifier: GPL-3.0-or-later
package org.freeelite.engine

import android.opengl.GLES30

/** Small OpenGL ES helpers. Call only on the GL thread. */
internal object Gl {
    fun program(vertex: String, fragment: String, label: String): Int {
        val v = shader(GLES30.GL_VERTEX_SHADER, vertex, label)
        val f = shader(GLES30.GL_FRAGMENT_SHADER, fragment, label)
        val p = GLES30.glCreateProgram()
        GLES30.glAttachShader(p, v)
        GLES30.glAttachShader(p, f)
        GLES30.glLinkProgram(p)
        GLES30.glDeleteShader(v)
        GLES30.glDeleteShader(f)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(p, GLES30.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "$label: link failed: ${GLES30.glGetProgramInfoLog(p)}" }
        return p
    }

    private fun shader(type: Int, source: String, label: String): Int {
        val s = GLES30.glCreateShader(type)
        GLES30.glShaderSource(s, source)
        GLES30.glCompileShader(s)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(s, GLES30.GL_COMPILE_STATUS, ok, 0)
        check(ok[0] != 0) { "$label: compile failed: ${GLES30.glGetShaderInfoLog(s)}" }
        return s
    }

    fun texture(): Int {
        val id = IntArray(1)
        GLES30.glGenTextures(1, id, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return id[0]
    }

    fun deleteTexture(id: Int) = GLES30.glDeleteTextures(1, intArrayOf(id), 0)
}

/** An offscreen RGBA8 render target. */
internal class Target(val width: Int, val height: Int) {
    val texture = Gl.texture()
    val framebuffer: Int

    init {
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, width, height, 0,
            GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null,
        )
        val id = IntArray(1)
        GLES30.glGenFramebuffers(1, id, 0)
        framebuffer = id[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, framebuffer)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, texture, 0,
        )
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        check(status == GLES30.GL_FRAMEBUFFER_COMPLETE) { "framebuffer incomplete: $status" }
    }

    fun release() {
        GLES30.glDeleteFramebuffers(1, intArrayOf(framebuffer), 0)
        Gl.deleteTexture(texture)
    }
}
