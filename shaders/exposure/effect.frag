#version 300 es
// SPDX-License-Identifier: Apache-2.0
precision mediump float;

uniform sampler2D uInput;
uniform float exposure;
uniform float gamma;
uniform float offset;

in highp vec2 vUv;
out vec4 outColor;

void main() {
    vec4 c = texture(uInput, vUv);
    // input is premultiplied alpha
    vec3 rgb = c.a > 0.0 ? c.rgb / c.a : vec3(0.0);
    rgb = max(rgb * pow(2.0, exposure) + offset, 0.0);
    rgb = pow(rgb, vec3(1.0 / gamma));
    outColor = vec4(min(rgb, 1.0) * c.a, c.a);
}
