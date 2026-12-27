#version 300 es
// SPDX-License-Identifier: GPL-3.0-or-later
precision mediump float;
uniform sampler2D uInput;
uniform float uOpacity;
in highp vec2 vUv;
out vec4 outColor;
void main() {
    // premultiplied alpha in and out
    outColor = texture(uInput, vUv) * uOpacity;
}
