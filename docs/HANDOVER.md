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
