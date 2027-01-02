#!/usr/bin/env python3
"""Makes what the keyboard knows beyond its word lists (scripts/make-words.py, which must run first):

  make-predictions.py DICTIONARIES SUBTITLES DAKSHINA CLDR

app/src/main/assets/known/<language>.txt    rarer words that are no mistakes, and common ones that look like some, alphabetical
app/src/main/assets/next/<language>.bin     which words follow which
app/src/main/assets/words/hi-latn.txt       how people write Hindi in Latin letters: spelling, then the lines of hi.txt
app/src/main/assets/words/hi-write.txt      how to write Hindi words in Latin letters, where the plain way (chatty) is not what people do
app/src/main/assets/emoji/<language>.txt    emoji and what they are called

DICTIONARIES holds LibreOffice's hunspell dictionaries, SUBTITLES text files of YODAS 2 named <language>000-*.json,
DAKSHINA the lexicons and romanized sentences of Google's Dakshina dataset for Hindi, CLDR the npm package
cldr-annotations-full. Needs `pip install wordfreq` and the hunspell program.
"""
import json
import math
import re
import struct
import subprocess
import sys
import unicodedata
from collections import Counter, defaultdict
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import wordfreq

DICTIONARIES = {"en": ["en_US", "en_GB"], "es": ["es"], "pt": ["pt", "pt_PT"], "fr": ["fr"], "de": ["de"], "ru": ["ru"], "hi": []}
dictionaries, subtitles, dakshina, cldr = (Path(a) for a in sys.argv[1:5])
assets = Path(__file__).parent.parent / "app/src/main/assets"
TOKEN = re.compile(r"[^\W\d_]+(?:[\u0900-\u097f]|[’'-][^\W\d_]+)*|[.?!।:;,\n()\"]|\d+", re.U)
HINDI = re.compile(r"[\u0900-\u0963\u0970-\u097f]+|[.?!।:;,\n()\"]|\d+|[a-zA-Z]+")


def listed(language):
    return (assets / f"words/{language}.txt").read_text("utf-8").split("\n")[:-1]


def plain(word):
    return "".join(c for c in unicodedata.normalize("NFD", word.lower()) if not unicodedata.combining(c) and c not in "'’")


def right(language, words):
    """Those of the words that are in a dictionary."""
    good = set()
    for d in DICTIONARIES[language]:
        out = subprocess.run(["hunspell", "-i", "utf-8", "-d", d, "-l"], input="\n".join(words), cwd=dictionaries, capture_output=True, text=True, check=True).stdout
        good |= set(words) - set(out.split("\n"))
    return good


def known(language):
    have = {w.lower() for w in listed(language)}
    words = [w for w in wordfreq.top_n_list(language, 300_000) if w not in have and re.fullmatch(r"[^\W\d_]+(['’-][^\W\d_]+)*", w) and len(w) > 2]
    # names count too: whoever types "sharma" means it
    good = right(language, words) | {w.lower() for w in right(language, [w[0].upper() + w[1:] for w in words])}
    # common words that only look like a slip: "its" and "it's"; the others, like "dont", are mended
    twins = Counter(plain(w) for w in listed(language))
    twins = [w for w in listed(language) if twins[plain(w)] > 1]
    return sorted(set([w for w in words if w in good][:40_000]) | {w.lower() for w in right(language, twins)})


def follow(language, files):
    words = listed(language)
    index = {w.lower(): i for i, w in reversed(list(enumerate(words)))}
    pattern = HINDI if language == "hi" else TOKEN
    pairs, triples = Counter(), Counter()
    for f in files:
        try:
            videos = json.loads(f.read_text("utf-8"))
        except ValueError:
            continue
        for v in videos:
            # once for each video, so that nobody's catchphrase counts a thousand times
            p, t = set(), set()
            a = b = -1
            for token in pattern.findall(" ".join(v["text"].values()).lower().replace("’", "'")):
                c = index.get(token, -1)
                if c >= 0 and b >= 0:
                    p.add((b, c))
                    if a >= 0:
                        t.add((a, b, c))
                a, b = b, c
            pairs.update(p)
            triples.update(t)
    return pairs, triples


def table(counts, least, keep, contexts):
    after = defaultdict(list)
    for key, n in counts.items():
        if n >= least:
            after[key[:-1]].append((n, key[-1]))
    best = sorted(after, key=lambda k: -sum(n for n, _ in after[k]))[:contexts]
    return {k: [w for _, w in sorted(after[k], key=lambda x: (-x[0], x[1]))[:keep]] for k in best}


def following(language):
    """Big-endian unsigned shorts: for one word before and then for two, how many entries, then each entry sorted by
    the words before (the nearest first): those words, how many follow, and the following words, likeliest first."""
    files = sorted(subtitles.glob(f"{language}000-*.json"))
    pairs, triples = follow(language, files)
    one, two = table(pairs, 3, 8, 9_000), table(triples, 3, 4, 30_000)
    # what two words say no better than one is left out
    two = {k: v for k, v in two.items() if v[:3] != one.get(k[1:], [])[:3]}
    out = []
    for entries in (one, two):
        out.append(len(entries))
        for k in sorted(entries, key=lambda k: k[::-1]):
            out += [*k[::-1], len(entries[k]), *entries[k]]
    (assets / "next").mkdir(exist_ok=True)
    (assets / f"next/{language}.bin").write_bytes(struct.pack(f">{len(out)}H", *out))
    return len(one), len(two)


VOWELS = {"अ": "a", "आ": "aa", "इ": "i", "ई": "ee", "उ": "u", "ऊ": "oo", "ऋ": "ri", "ए": "e", "ऐ": "ai", "ओ": "o", "औ": "au", "ऑ": "o", "ऍ": "e"}
SIGNS = {"ा": "a", "ि": "i", "ी": "i", "ु": "u", "ू": "u", "ृ": "ri", "े": "e", "ै": "ai", "ो": "o", "ौ": "au", "ॉ": "o", "ॅ": "e"}
LETTERS = dict(zip("कखगघङचछजझञटठडढणतथदधनपफबभमयरलवशषसहळ", "k kh g gh n ch chh j jh n t th d dh n t th d dh n p ph b bh m y r l v sh sh s h l".split()))
DOTTED = {"क": "q", "ख": "kh", "ग": "g", "ज": "z", "ड": "d", "ढ": "dh", "फ": "f"}


def spell(word):
    """The plain way to write a Hindi word in Latin letters."""
    word = word.replace("क़", "क़").replace("ख़", "ख़").replace("ग़", "ग़").replace("ज़", "ज़").replace("ड़", "ड़").replace("ढ़", "ढ़").replace("फ़", "फ़")
    sounds = []  # letters, and whether an unwritten "a" follows
    i = 0
    while i < len(word):
        c = word[i]
        if c in LETTERS:
            dotted = i + 1 < len(word) and word[i + 1] == "़"
            i += dotted
            n = word[i + 1] if i + 1 < len(word) else ""
            sounds.append([DOTTED.get(c, LETTERS[c]) if dotted else LETTERS[c], not (n in SIGNS or n == "्")])
            if n in SIGNS:
                sounds[-1][0] += SIGNS[n]
                i += 1
            elif n == "्":
                i += 1
        elif c in VOWELS:
            sounds.append([VOWELS[c] if c != "आ" or i == 0 and len(word) < 3 else "a", False])
        elif c in "ंँ":
            sounds.append(["n", False])
        elif c == "ः":
            sounds.append(["h", False])
        else:
            return None
        i += 1
    # the last "a" is silent, and so is one between a vowel and a syllable with a vowel
    out = ""
    for i, (s, a) in enumerate(sounds):
        silent = i == len(sounds) - 1 and len(sounds) > 1
        if 0 < i < len(sounds) - 1 and a and (sounds[i - 1][0][-1] in "aeiou" or sounds[i - 1][1]) and sounds[i + 1][0][-1] in "aeiou" and sounds[i + 1][0][0] not in "aeioun":
            silent = not (sounds[i - 1][1] and i - 1 > 0 and not out.endswith("a"))
        out += s + ("a" if a and not silent else "")
    return out


def romanized():
    """Hindi words and how often people wrote them how."""
    seen = defaultdict(Counter)
    for f in ("train", "dev"):
        for line in (dakshina / f"hi.translit.sampled.{f}.tsv").read_text("utf-8").splitlines():
            w, r, n = line.split("\t")
            seen[w][r.lower()] += int(n)
    # half of the sentences: the other half measures the result
    lines = (dakshina / "hi.romanized.rejoined.aligned.cased_nopunct.tsv").read_text("utf-8").splitlines()
    for line in lines[: len(lines) // 2]:
        w, _, r = line.partition("\t")
        if r:
            seen[w][r.lower()] += 1
    return seen


# The data is an encyclopedia's: this is how people write in chats.
CHAT = """में mein मैं main नहीं nahi नही nahi हूँ hoon हूं hoon हाँ haan हां haan यह yeh ये ye वह woh वो woh क्यों kyun क्यूँ kyun क्यूं kyun क्योंकि kyunki और aur है hai हैं hain को ko
क्या kya तो toh भी bhi अभी abhi कभी kabhi यहाँ yahan यहां yahan वहाँ wahan वहां wahan कहाँ kahan कहां kahan मुझे mujhe तुम्हें tumhe उन्हें unhe इन्हें inhe हमें humein हम hum तुम tum यार yaar
भाई bhai बहुत bahut थोड़ा thoda थोड़ी thodi अच्छा accha अच्छी acchi अच्छे acche ठीक theek जाऊँगा jaunga जाऊंगा jaunga जाऊँगी jaungi जाऊंगी jaungi आऊँगा aaunga आऊंगा aaunga आऊँगी aaungi आऊंगी aaungi करूँगा karunga करूंगा karunga
करूँगी karungi करूंगी karungi करूँ karu करूं karu रहा raha रही rahi रहे rahe कहना kehna कहने kehne रहना rehna रहने rehne पहले pehle पहला pehla पहली pehli शुक्रिया shukriya आप aap आज aaj आना aana आया aaya आई aayi आए aaye
आओ aao आ aa गया gaya गई gayi गयी gayi गए gaye हुआ hua हुई hui हुए hue दूँगा dunga दूंगा dunga दूँगी dungi दूंगी dungi लूँगा lunga लूंगा lunga लूँगी lungi लूंगी lungi पाँच paanch पांच paanch माँ maa मां maa काम kaam नाम naam बात baat
शाम shaam रात raat साल saal साथ saath बाद baad पास paas घर ghar खाना khana पानी pani आँख aankh आंख aankh"""
# English words that are spelled the English way, though the data does not have them.
LOANS = """मैसेज message मेसेज message ईमेल email डेडलाइन deadline कमेंट comment कमेन्ट comment टीचर teacher जूनियर junior ड्राइवर driver रिलीज़ release रिलीज release सेल्फी selfie सीरीज़ series सीरीज series गर्लफ्रेंड girlfriend बॉयफ्रेंड boyfriend इन्टरनेट internet फार्म farm
प्रमोशन promotion टॉयलेट toilet सिलेंडर cylinder फोकस focus एक्ट्रेस actress इनकम income वाटर water प्लीज़ please प्लीज please पैंट pant इंस्टाग्राम instagram सैलरी salary लास्ट last बाथरूम bathroom पेमेंट payment आपरेशन operation ऑपरेशन operation सरेंडर surrender सुसाइड suicide
कैम्प camp कोंग्रेस congress वोटर voter एक्टिव active गेस्ट guest टैलेंट talent ट्रोल troll ब्रांच branch हॉस्टल hostel डालर dollar प्रॉपर्टी property मोबाईल mobile अलर्ट alert शॉर्ट short करंट current लेबल label कालोनी colony इग्नोर ignore लंच lunch डिनर dinner हेल्प help पम्प pump
हीरोइन heroine लिनक्स linux मोस्ट most डेस्कटॉप desktop ड्राइंग drawing पॉलिटिक्स politics प्रेग्नेंट pregnant होटेल hotel कैंसिल cancel डिमांड demand यूज़र user सेल्फ self एकाउंट account नोट्स notes एक्स्ट्रा extra फ्रॉड fraud ऑफ़िस office फिक्स fix सुपरहिट superhit चेकिंग checking पर्स purse
एप्लिकेशन application नोटिफिकेशन notification परफेक्ट perfect मॉडर्न modern कोरोना corona कोविड covid चांस chance जींस jeans डायलॉग dialogue प्रोटेस्ट protest वॉशिंगटन washington डिबेट debate बेडरूम bedroom एजेंडे agenda फंडिंग funding बिज़नस business बिज़नेस business रिपोर्ट्स reports वायरलेस wireless
फ़ास्ट fast रिजेक्ट reject ऑप्शन option टोटल total करप्शन corruption जोक्स jokes ड्रिंक drink पोस्टिंग posting एडवोकेट advocate ऐक्शन action ओपिनियन opinion टेक्स्ट text टैक्स्ट text डिस्चार्ज discharge प्रेज़ेंटेशन presentation प्रेजेंटेशन presentation रेडी ready लेट late"""


def chatty(word):
    """The rule for words nobody has written down; text/Romanizer.kt does the same. Most write "f" for फ."""
    return spell(re.sub("फ़?", "फ़", word)) or ""


def write(seen):
    """The commonest spelling of each word, left out where it is the plain one anyway."""
    best = {w: max(n.items(), key=lambda x: (x[1], x[0] == chatty(w)))[0] for w, n in seen.items()}
    for own in (LOANS, CHAT):
        own = own.split()
        best.update(zip(own[::2], own[1::2]))
    plain = lambda w: unicodedata.normalize("NFC", w)
    lines = sorted({f"{plain(w)} {r}" for w, r in best.items() if r != chatty(plain(w)) and re.fullmatch("[\u0900-\u097f]+", w) and re.fullmatch("[a-z]+", r)})
    (assets / "words/hi-write.txt").write_text("\n".join(lines) + "\n", "utf-8")
    return len(lines)


def hinglish(seen):
    words = listed("hi")
    index = {w: i for i, w in enumerate(words)}
    spellings = defaultdict(dict)
    for w, i in index.items():
        plain = spell(w)
        ways = Counter({r: n for r, n in seen[w].items() if re.fullmatch("[a-z]+", r)})
        if plain:
            ways[plain] += 1
        total = sum(ways.values())
        f = wordfreq.word_frequency(w, "hi") or 1e-8
        for r, n in ways.items():
            if n / total >= 0.02:
                spellings[r][i] = f * n / total
    lines = []
    for r in sorted(spellings):
        best = sorted(spellings[r].items(), key=lambda x: -x[1])
        lines.append(r + " " + " ".join(str(i) for i, s in best[:4] if s > best[0][1] / 500))
    (assets / "words/hi-latn.txt").write_text("\n".join(lines) + "\n", "utf-8")
    return len(lines)


def emoji(language):
    names = {}
    for kind in ("annotations", "annotationsDerived"):
        file = cldr / kind / language / "annotations.json"
        if not file.exists():
            continue
        data = json.loads(file.read_text("utf-8"))[kind]["annotations"]
        for e, a in data.items():
            if any(0x1F3FB <= ord(c) <= 0x1F3FF for c in e) or not (ord(e[0]) > 0x2100 or "\u20e3" in e):
                continue
            own = a.get("tts", [""])[0]
            names[e] = "|".join(dict.fromkeys(x.lower() for x in [own, *a.get("default", [])] if x))
    (assets / "emoji").mkdir(exist_ok=True)
    (assets / f"emoji/{language}.txt").write_text("".join(f"{e} {n}\n" for e, n in names.items()), "utf-8")
    return len(names)


def make(language):
    (assets / "known").mkdir(exist_ok=True)
    n = 0
    if DICTIONARIES[language]:
        rare = known(language)
        n = len(rare)
        (assets / f"known/{language}.txt").write_text("\n".join(rare) + "\n", "utf-8")
    return language, "known", n, "following", following(language), "emoji", emoji(language)


if __name__ == "__main__":
    with ProcessPoolExecutor(4) as pool:
        for line in pool.map(make, DICTIONARIES):
            print(*line, flush=True)
    seen = romanized()
    print("hinglish", hinglish(seen), write(seen))
