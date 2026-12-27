#version 300 es
// SPDX-License-Identifier: Apache-2.0
precision mediump float;
uniform sampler2D uInput;
uniform float count;
in highp vec2 vUv;
out vec4 outColor;
void main() {
    highp vec2 p = (vUv - 0.5) * count + 0.5;
    highp vec2 m = 1.0 - abs(mod(p, 2.0) - 1.0);
    outColor = texture(uInput, m);
}
