#version 300 es
// SPDX-License-Identifier: GPL-3.0-or-later
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
out highp vec2 vUv;
void main() {
    vUv = aUv;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
