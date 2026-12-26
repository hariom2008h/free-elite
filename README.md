# Free Elite

Free and open-source Android video editor built around an open preset format.

**Status:** active prototype. Working: preset spec v1, parser/validator, keyframe evaluator,
first shader, CI, and the Compose UI app (`:app`: Preset Hub, One-Tap Player, Curve Editor with
Value/Speed graphs, and Canvas Multi-Track Timeline).

| Folder | What | License |
|---|---|---|
| `preset-spec/` | format, schema, examples | Apache-2.0 (examples: CC0-1.0) |
| `core-model/` | pure Kotlin parser and evaluator | Apache-2.0 |
| `shaders/` | one folder per effect | Apache-2.0 |
| `app/` | Android Compose UI (`minSdk 26`) | GPL-3.0-or-later |
| everything else, including the future engine | | GPL-3.0-or-later |

## Run tests & build debug APK

    ./gradlew test
    ./gradlew :app:assembleDebug

## Next
1. `core-engine`: GLES 3.0 renderer for one image
2. Export spike: Media3 Transformer + custom GlEffect, against own MediaCodec loop
3. Audio playback sync (`sourceStartMs` + `beatsMs`) wired into the app player
