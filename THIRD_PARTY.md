# What Local Boli is built on

Local Boli itself is under the [GPL, version 3](LICENSE). These parts keep their own licenses:

| Part | Used for | License |
| --- | --- | --- |
| [TinyASR](https://github.com/dkaraush/tinyasr) | Default speech recognition, language detection, paragraphs | [Apache 2.0](licenses/TinyASR-Apache-2.0.txt) |
| [transcribe.cpp](https://crates.io/crates/transcribe-cpp) | Engine for the models from Handy | [MIT](licenses/transcribe-cpp-MIT.txt), with [parts of its own](licenses/transcribe-cpp-third-party.md) |
| [Handy](https://github.com/cjpais/Handy) | Its model catalog | MIT |
| [Silero VAD](https://github.com/snakers4/silero-vad) | Finding speech in sound | MIT |
| [Jetpack Compose](https://developer.android.com/compose), [Kotlin](https://kotlinlang.org) | The app | Apache 2.0 |
| [Google Sans](https://github.com/googlefonts/googlesans) | Text. Shortened to the scripts the app is translated into | [OFL 1.1](licenses/GoogleSans-OFL.txt) |
| [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) | Addresses and model names. Shortened too | [OFL 1.1](licenses/JetBrainsMono-OFL.txt) |

Models are downloaded by the app and have licenses of their own. The app shows the license before each download from
Handy's catalog; "own license" means the model's page has the terms. TinyASR's models were trained mainly on
[YODAS v3](https://huggingface.co/datasets/espnet/yodas3) (CC BY 3.0).
