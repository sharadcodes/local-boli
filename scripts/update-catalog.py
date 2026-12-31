#!/usr/bin/env python3
"""Writes app/src/main/assets/catalog.json: the models people can download in the app.

  scripts/update-catalog.py <tinyasr checkout> <Handy checkout>

The TinyASR packs come from https://github.com/dkaraush/tinyasr, everything else from the model catalog of
https://github.com/cjpais/Handy, limited to models that are practical on a phone.
"""
import hashlib, json, pathlib, sys

REV = "c2e03f26442ab2e4b9e14c3919a85eede2f86d84"
# Handy id: (file to use, one plain sentence)
PICKS = {
    "parakeet-unified-en-0.6b": ("Q4_K_M", "Best English dictation. Shows text as you speak on fast phones."),
    "parakeet-tdt-0.6b-v3": ("Q4_K_M", "Fast and accurate in 25 European languages."),
    "parakeet-ultra": ("Q4_K_M", "Most accurate of the Parakeets in 25 European languages."),
    "parakeet-tdt_ctc-110m": ("Q8_0", "Small English model that answers almost at once."),
    "cohere-transcribe-2.0-nano": ("Q4_K_M", "Accurate in 14 major languages for its size."),
    "nemotron-3.5-asr-streaming-0.6b": ("Q4_K_M", "Shows text as you speak in 32 languages. Needs a fast phone."),
    "Qwen3-ASR-0.6B": ("Q4_K_M", "Strong in Chinese and Asian languages mixed with English."),
    "whisper-large-v3-turbo": ("Q4_K_M", "Most languages, high accuracy. Slow: expect to wait on most phones."),
    "whisper-small": ("Q5_K_M", "Widest language choice in a smaller file."),
    "whisper-base": ("Q5_K_M", "Tiny Whisper for older phones. Makes more mistakes."),
    "SenseVoiceSmall": ("Q5_K_M", "Very fast Chinese, Japanese and Korean."),
    "canary-180m-flash": ("Q5_K_M", "Small and quick for English, German, Spanish and French."),
    "moonshine-streaming-small": ("Q8_0", "Light English model."),
    "moonshine-streaming-tiny": ("Q8_0", "The smallest English model here."),
    "gigaam-v3-e2e-rnnt": ("Q5_K_M", "Made for Russian."),
}


# Small models every engine shares: voice detection, language detection and paragraphs.
SHARED = {"voice": "silero_vad.onnx", "language": "tinylid.bin", "paragraphs": "tinypar.tpar"}


def main(tiny: pathlib.Path, handy: pathlib.Path):
    def source(f: pathlib.Path):
        return dict(size=f.stat().st_size, sha256=hashlib.sha256(f.read_bytes()).hexdigest(), url=f"https://raw.githubusercontent.com/dkaraush/tinyasr/{REV}/models/{f.name}")

    shared = {k: dict(file=name, **source(tiny / "models" / f"{name}.gz")) for k, name in SHARED.items()}
    packs = []
    for f in sorted((tiny / "models").glob("*.tzf.gz")):
        codes = f.name.removesuffix(".tzf.gz").split("-")
        packs.append(dict(id=f.name.removesuffix(".tzf.gz"), languages=codes, **source(f)))
    catalog = json.loads((handy / "src-tauri/src/catalog/catalog.json").read_text())
    by_id = {m["id"]: m for m in catalog["models"]}
    models = []
    for id, (quant, about) in PICKS.items():
        m, f = by_id[id], by_id[id]["files"][quant]
        models.append(dict(id=id, name=m["name"], about=about, languages=m["languages"], size=f["size"], sha256=f["sha256"], license=m["license"],
                           live=m["capabilities"]["streaming"], url=f"https://huggingface.co/{m['repository']}/resolve/{m['revision']}/{f['filename']}"))
    out = pathlib.Path(__file__).parent.parent / "app/src/main/assets/catalog.json"
    out.write_text(json.dumps(dict(shared=shared, packs=packs, models=models), indent=1, ensure_ascii=False) + "\n")
    print(f"{len(packs)} packs, {len(models)} models -> {out}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]))
