#version 300 es
// SPDX-License-Identifier: GPL-3.0-or-later
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUv;
uniform mat4 uTransform;
out highp vec2 vUv;
void main() {
    // SurfaceTexture coordinates start at the bottom-left
    vUv = (uTransform * vec4(aUv.x, 1.0 - aUv.y, 0.0, 1.0)).xy;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
