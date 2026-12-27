# Free Elite

Free and open-source Android video editor built around an open preset format.

**Status:** skeleton. There is no app or APK yet. Working: preset spec v1, parser/validator,
keyframe evaluator, first shader, CI.

| Folder | What | License |
|---|---|---|
| `preset-spec/` | format, schema, examples | Apache-2.0 (examples: CC0-1.0) |
| `core-model/` | pure Kotlin parser and evaluator | Apache-2.0 |
| `shaders/` | one folder per effect | Apache-2.0 |
| everything else, including the future engine and app | | GPL-3.0-or-later |

## Run tests

    ./gradlew test

## Next
1. `core-engine`: GLES 3.0 renderer for one image
2. Export spike: Media3 Transformer + custom GlEffect, against own MediaCodec loop
3. Audio, then the Compose app

## Try the APK

Actions tab -> latest CI run -> Artifacts -> `free-elite-debug-apk`. Unzip it and install the APK.
If an older build is installed, uninstall it first.
