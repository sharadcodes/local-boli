#!/usr/bin/env python3
"""Makes the word lists behind the keyboard's suggestions: app/src/main/assets/words/<language>.txt, commonest word first.

Needs `pip install wordfreq`, the hunspell program, and two folders:
  make-words.py DICTIONARIES OFFENSIVE
DICTIONARIES holds hunspell dictionaries (from LibreOffice), which tell real words from noise and give words their
capitals: "Haus", "I'm". OFFENSIVE holds lists of words to leave out, one file per language (LDNOOBW).
"""
import re
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import wordfreq

DICTIONARIES = {"en": ["en_US", "en_GB"], "es": ["es"], "pt": ["pt", "pt_PT"], "fr": ["fr"], "de": ["de"], "ru": ["ru"], "hi": []}
LETTERS = {"hi": r"[\u0900-\u0963\u0970-\u097f]+", "ru": r"[а-яё]+(-[а-яё]+)*"}
KEEP = 25_000
# This common and it is a word, whether or not a dictionary has it.
TRUSTED = 3_000

dictionaries, offensive = Path(sys.argv[1]), Path(sys.argv[2])
target = Path(__file__).parent.parent / "app/src/main/assets/words"


def unknown(words, dictionary):
    out = subprocess.run(["hunspell", "-i", "utf-8", "-d", dictionary, "-l"], input="\n".join(words), cwd=dictionaries, capture_output=True, text=True, check=True).stdout
    return set(out.split("\n"))


def capital(word):
    return word[0].upper() + word[1:]


def make(language):
    bad = set((offensive / language).read_text("utf-8").lower().split("\n"))
    shape = re.compile(LETTERS.get(language, r"[a-zà-öø-ÿœß]+(['’-][a-zà-öø-ÿœß]+)*"))
    words = [w for w in wordfreq.top_n_list(language, 60_000) if shape.fullmatch(w) and w not in bad]
    lower, upper = set(), set()
    for d in DICTIONARIES[language]:
        lower |= set(words) - unknown(words, d)
        capitals = [capital(w) for w in words]
        upper |= set(capitals) - unknown(capitals, d)
    result = []
    for rank, w in enumerate(words):
        if language == "en" and len(w) == 1 and w not in "ai":
            continue
        if w == "i" and language == "en":
            result.append("I")
        elif not DICTIONARIES[language] or w in lower:
            result.append(w)
        elif capital(w) in upper:
            result.append(capital(w))
        elif rank < TRUSTED and len(w) > 2:
            result.append(w)
    target.mkdir(parents=True, exist_ok=True)
    (target / f"{language}.txt").write_text("\n".join(result[:KEEP]) + "\n", "utf-8")
    return language, len(result[:KEEP]), result[:10], result[9000:9012]


with ThreadPoolExecutor() as pool:
    for line in pool.map(make, DICTIONARIES):
        print(*line)
