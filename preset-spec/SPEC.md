# Free Elite preset format v1 (`free-elite/preset@1`)

A preset is one UTF-8 JSON file. `schema/v1.schema.json` checks the shape. `core-model` also checks
meaning (slot names, effect params, beat indexes, unique ids, size limits) and is the authority.

- Time: whole milliseconds.
- Keyframe `t`: relative to the layer's `startMs`; may be negative or past `endMs`.
- Keyframe `beat`: index into `audio.beatsMs`, which holds composition times.
- A keyframe has exactly one of `t` or `beat`. Keys are sorted on load; two keys cannot share a time.
- `ease`: `"linear"` (default), `"hold"` or `[x1,y1,x2,y2]`. It applies from this key to the next one.
- Before the first key and after the last key the value holds.
- Canvas pixels, origin at centre, +y down. Rotation in degrees, clockwise. `scale` 1 = fitted size.
- `layers[0]` is at the bottom. A layer is visible for `startMs <= time < endMs`.
- `audio.sourceStartMs`: offset into the chosen audio file.
- Unknown keys are errors, except keys that start with `x-`.
- No scripts, expressions, URLs or file paths.
- Limits: 1,000,000 characters, 50 layers, 2000 keyframes, 10 minutes, canvas side 1920.

## Video layers

A slot may have `"type": "video"`. A layer with `"type": "video"` uses such a slot and may set
`sourceStartMs` (default 0): the position in the video file shown at the layer's `startMs`.
