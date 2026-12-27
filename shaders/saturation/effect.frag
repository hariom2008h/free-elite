#version 300 es
// SPDX-License-Identifier: Apache-2.0
precision mediump float;
uniform sampler2D uInput;
uniform float saturation;
in highp vec2 vUv;
out vec4 outColor;
void main() {
    vec4 c = texture(uInput, vUv);
    float grey = dot(c.rgb, vec3(0.2126, 0.7152, 0.0722));
    outColor = vec4(clamp(mix(vec3(grey), c.rgb, saturation), 0.0, c.a), c.a);
}
