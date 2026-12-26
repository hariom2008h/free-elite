# Contributing

- Sign off every commit (`git commit -s`). This accepts the Developer Certificate of Origin:
  https://developercertificate.org/
- Each folder keeps its license (see README). Add an `SPDX-License-Identifier` line to new source files.
- Never copy code or assets without a compatible license. Shadertoy code is non-commercial by default: not accepted.
- Do not commit other people's presets, XML exports, music, fonts or photos without permission.
- `core-model` must not depend on Android or on GPL code.

## Add an effect
1. `shaders/<id>/manifest.json` (copy `exposure`)
2. `shaders/<id>/effect.frag` (GLSL ES 3.00, input `uInput`, premultiplied alpha)
3. UV and positions `highp`. Open a pull request.
