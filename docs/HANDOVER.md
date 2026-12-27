# Handover (26 Dec 2026)

Simple Hinglish mein. Full design aur research claude.ai Project "Free Elite" ke docs mein hai.

## Bana hua
preset-spec, core-model (parser + evaluator + tests), shaders/exposure, CI. App abhi nahi.

## Decisions
- App/engine GPL-3.0-or-later; spec, core-model, shaders Apache-2.0; examples CC0.
- Kotlin + GLES 3.0 pehle, C++ nahi.
- Focus: open preset format + one-tap player + shader plugins. Pro timeline baad mein.
- Keyframe `t` layer-relative; `beat` composition beat.
- `audio.sourceStartMs` = audio file ke andar offset (pehle design mein `startMs` tha).

## Baaki
Renderer, export spike, audio, UI, AM XML importer (v0.3+). Package name aur signing key tay karna.

## Phone se upload
Codespaces mein zip upload karo, `unzip free-elite-skeleton.zip`, phir
`cd free-elite && git init && git add . && git commit -s -m "Initial skeleton"` aur push.

## First runnable app (2026-12-26)

- `core-model/Frame.kt`: preset + time -> visible layers and quad positions (tested).
- `core-engine`: GLES 3.0 preview renderer. Two offscreen targets only; effect shaders load from `shaders/`.
- `app`: Quick mode screen (photo picker, preview, play, import preset, exposure shader test).
- Not yet: music, export, timeline, curve editor, effects screen.
- Verified locally: 13 core-model tests, shaders (glslangValidator), engine type-check against Android API 23 jar.
- Not verified before first CI run: Gradle build, Compose UI, anything on a real GPU.
- Debug APKs from CI are signed with a new key each run: uninstall the old app before installing.

## Editor UI (v0.0.2, 2026-12-26)

- Projects (new, open, rename, copy, delete, import preset), stored as JSON in app storage.
- Editor: photo and video import, layers, timeline (scrub, pinch zoom, move, trim, snap), split,
  duplicate, reorder, replace, undo/redo, keyframes, curve editor, effects.
- Video preview uses one MediaPlayer per layer, at most three at once.
- Not yet: export, music/audio track, text and shape layers, groups, masks, blend modes.
- Compose files have not been compiled outside CI. Video preview is untested on a device.

## Export and music (v0.0.3, 2026-12-26)

- `core-engine/Exporter.kt`: own MediaCodec loop + MediaMuxer (not Media3 Transformer). H.264, AAC 160k.
- Video layers are decoded frame by frame (`VideoSource.kt`); sound of video layers and one music
  track is mixed in a mapped temp file (`Audio.kt`, mixing logic in core-model `Sound.kt`).
- Saves to Movies/FreeElite on Android 10+, "save as" dialog on 8 and 9. App must stay open.
- Engine type-checked against Android API 23 jar; export has never run on a device.
- To test: rotated phone videos, HDR videos, 1080p60 on a budget phone, long timelines, A/V sync.
