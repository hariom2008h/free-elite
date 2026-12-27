#version 300 es
#extension GL_OES_EGL_image_external_essl3 : require
// SPDX-License-Identifier: GPL-3.0-or-later
precision mediump float;
uniform samplerExternalOES uInput;
in highp vec2 vUv;
out vec4 outColor;
void main() {
    outColor = vec4(texture(uInput, vUv).rgb, 1.0);
}
