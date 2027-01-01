# Working on Local Boli

## Build it

You need JDK 17, the Android SDK with NDK 28, Rust, CMake and Ninja.

```bash
scripts/build-native.sh
```

```bash
./gradlew assembleDebug
```

The first command builds the speech engine (Rust and C++) and the AI engine (C++) for phones and emulators. It takes a while, and is only
needed again when `engine/` changes. The APKs are in `app/build/outputs/apk/debug`.

## Find your way

| Where | What |
| --- | --- |
| `engine/` | Rust library: TinyASR and transcribe.cpp behind one small interface |
| `engine/ai/` | llama.cpp behind five functions, for AI on the phone. A library of its own, loaded only when it is used |
| `app/…/engine` | Microphone, models, downloads |
| `app/…/service` | The floating button, the keyboard and its layouts, one dictation from start to end, writing into other apps |
| `app/…/text` | Dictionary, snippets, fillers, line breaks, suggestions, auto-correct, Hinglish. Plain functions with tests |
| `app/…/ai` | AI on the phone and the OpenAI-compatible client behind one assistant, styles and prompts |
| `app/…/ui` | Screens, in Compose |
| `app/src/main/assets/catalog.json` | Models on offer, written by `scripts/update-catalog.py` |
| `app/src/main/assets/words/` | The keyboard's words, commonest first, written by `scripts/make-words.py` |
| `app/src/main/assets/known`, `next`, `emoji`, `words/hi-latn.txt` | More words that are right, what follows what, names of emoji, and Hindi in Latin letters, written by `scripts/make-predictions.py` |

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

Push a tag, and GitHub Actions builds, tests, signs and publishes the APKs. The tag sets the version of the app.

```bash
git tag v0.2.0 && git push origin v0.2.0
```

Or on GitHub: **Releases → Draft a new release**, type a new tag such as `v0.2.0`, and publish. The APKs are added to it
when the build is done.

This needs two repository secrets, added once under **Settings → Secrets and variables → Actions**:

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | The signing key, from `base64 -w0 local-boli.jks` |
| `KEYSTORE_PASSWORD` | Its password |

Every version must be signed with the same key, or phones refuse the update. To sign on your own computer, put the
key's details into `keystore.properties` (ignored by git):

```properties
KEYSTORE_FILE=/path/to/local-boli.jks
KEYSTORE_PASSWORD=…
```

## Messages to users

Installed apps read `update.json` on the main branch three times a day and show a notification when there is a new version. The
release workflow raises the version in it. To send a short message as well, edit the file:

```json
"message": {
  "id": 1,
  "text": { "en": "Now on the Play Store too!", "hi": "अब Play Store पर भी!" },
  "url": "https://sharadraj.in"
}
```

Raise `id` with every message: each one is shown once. English is needed, other languages are optional, and so is `url`.
Send few of them, or people switch notifications off. The tests check the file, but it is live as soon as it is on main.

Versions for the Play Store leave all of this out: build them with `-Pplay`.

## License

Local Boli is under the GPL, version 3. What you contribute is published under the same license.
