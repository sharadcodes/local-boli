# Working on Local Boli

## Build it

You need JDK 17, the Android SDK with NDK 28, Rust, CMake and Ninja.

```bash
scripts/build-native.sh
```

```bash
./gradlew assembleDebug
```

The first command builds the speech engine (Rust and C++) for phones and emulators. It takes a while, and is only
needed again when `engine/` changes. The APKs are in `app/build/outputs/apk/debug`.

## Find your way

| Where | What |
| --- | --- |
| `engine/` | Rust library: TinyASR and transcribe.cpp behind one small interface |
| `app/…/engine` | Microphone, models, downloads |
| `app/…/service` | The floating button, one dictation from start to end, writing into other apps |
| `app/…/text` | Dictionary, snippets, fillers, line breaks. Plain functions with tests |
| `app/…/ai` | OpenAI-compatible client, styles and prompts |
| `app/…/ui` | Screens, in Compose |
| `app/src/main/assets/catalog.json` | Models on offer, written by `scripts/update-catalog.py` |

## Testing

```bash
./gradlew testDebugUnitTest lintRelease
```

```bash
cargo test --release --manifest-path engine/Cargo.toml
```

An emulator has no useful microphone. Build with `-PtestClip` and put a recording (raw 16 kHz mono 32-bit floats) into
the app's files folder as `test-clip.f32`: it is played whenever you dictate. x86 emulators run TinyASR very slowly,
because they lack the instructions it relies on. Use a real phone to judge speed.

## Translate

Copy `app/src/main/res/values/strings.xml` to `values-<language>/`, translate it, and add the language to
`APP_LANGUAGES` in `Localized.kt`. The present translations have not been checked by native speakers of every language,
so corrections are very welcome.

## Release

Every build of the app must be signed with the same key, or phones refuse the update. Put the key's details into
`keystore.properties` (ignored by git):

```properties
KEYSTORE_FILE=/path/to/local-boli.jks
KEYSTORE_PASSWORD=…
KEY_ALIAS=localboli
```

For GitHub Actions, add the secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD` and `KEY_ALIAS`. Then raise `versionCode` and
`versionName`, and push a tag such as `v0.2.0`: the workflow builds the APKs and publishes them.

## License

Local Boli is under the GPL, version 3. What you contribute is published under the same license.
