#version 300 es
// SPDX-License-Identifier: Apache-2.0
precision mediump float;
uniform sampler2D uInput;
uniform float amount;
in highp vec2 vUv;
out vec4 outColor;
void main() {
    vec4 c = texture(uInput, vUv);
    float edge = smoothstep(0.25, 0.75, distance(vUv, vec2(0.5)));
    outColor = vec4(c.rgb * (1.0 - amount * edge), c.a);
}
