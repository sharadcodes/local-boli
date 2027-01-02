# What Local Boli is built on

Local Boli itself is under the [GPL, version 3](LICENSE). These parts keep their own licenses:

| Part | Used for | License |
| --- | --- | --- |
| [TinyASR](https://github.com/dkaraush/tinyasr) | Default speech recognition, language detection, paragraphs | [Apache 2.0](licenses/TinyASR-Apache-2.0.txt) |
| [transcribe.cpp](https://crates.io/crates/transcribe-cpp) | Engine for the models from Handy | [MIT](licenses/transcribe-cpp-MIT.txt), with [parts of its own](licenses/transcribe-cpp-third-party.md) |
| [llama.cpp](https://github.com/ggml-org/llama.cpp) | Engine for AI on the phone | [MIT](licenses/llama.cpp-MIT.txt) |
| [Handy](https://github.com/cjpais/Handy) | Its model catalog | MIT |
| [Silero VAD](https://github.com/snakers4/silero-vad) | Finding speech in sound | MIT |
| [Jetpack Compose](https://developer.android.com/compose), [Kotlin](https://kotlinlang.org) | The app | Apache 2.0 |
| [Google Sans](https://github.com/googlefonts/googlesans) | Text. Shortened to the scripts the app is translated into | [OFL 1.1](licenses/GoogleSans-OFL.txt) |
| [JetBrains Mono](https://github.com/JetBrains/JetBrainsMono) | Addresses and model names. Shortened too | [OFL 1.1](licenses/JetBrainsMono-OFL.txt) |
| [wordfreq](https://github.com/rspeer/wordfreq) by Robyn Speer | The words the keyboard suggests: its most frequent words, filtered and given capitals with the help of [LibreOffice's dictionaries](https://github.com/LibreOffice/dictionaries), without the words on [LDNOOBW's lists](https://github.com/LDNOOBW/List-of-Dirty-Naughty-Obscene-and-Otherwise-Bad-Words) | The lists in `app/src/main/assets/words` are under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) |
| [YODAS 2](https://huggingface.co/datasets/espnet/yodas2) by the ESPnet team | Which words follow which: counted in subtitles of YouTube videos. No sentence of them is in the app | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| [Dakshina](https://github.com/google-research-datasets/dakshina) by Google Research | How people write Hindi in Latin letters: its spellings and sentences, turned into `words/hi-latn.txt` and `words/hi-write.txt` | Those files are under [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) |
| [LibreOffice's dictionaries](https://github.com/LibreOffice/dictionaries) and wordfreq | Rarer words that auto-correct leaves alone, in `app/src/main/assets/known` | CC BY-SA 4.0, as above |
| [Unicode CLDR](https://cldr.unicode.org) | What emoji are called | [Unicode License 3.0](licenses/Unicode-3.0.txt) |

How glide typing weighs a line was chosen with swipes from [swipe.futo.org](https://huggingface.co/datasets/futo-org/swipe.futo.org)
(MIT), which many people gave. Neither the swipes nor FUTO's models are in the app.

Models are downloaded by the app and have licenses of their own. The app shows the license before each download from
Handy's catalog; "own license" means the model's page has the terms. TinyASR's models were trained mainly on
[YODAS v3](https://huggingface.co/datasets/espnet/yodas3) (CC BY 3.0). The AI models for the phone are
[Qwen 3.5](https://huggingface.co/Qwen) by Alibaba Cloud, under Apache 2.0.
