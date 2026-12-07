#!/usr/bin/env python3
"""Build app/src/main/assets/en_words.tsv from a word-frequency list.

Source: hermitdave/FrequencyWords (OpenSubtitles 2018, en_50k.txt),
content licensed CC-BY-SA-4.0. https://github.com/hermitdave/FrequencyWords

The source splits contractions ("don", "'t"), so they are rebuilt here from
the stem counts and rough shares of the clitic counts.

Usage: tools/build_dictionary.py [path/to/en_50k.txt] [max_words]
"""
import os
import re
import sys
import urllib.request

SRC_URL = "https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018/en/en_50k.txt"
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "en_words.tsv")
WORD_RE = re.compile(r"^[a-z]+$")

# Stems that only occur as the first half of an n't contraction.
NT_STEMS = ["don", "didn", "doesn", "isn", "wasn", "couldn", "wouldn",
            "shouldn", "haven", "hasn", "weren", "aren", "ain", "mustn", "needn"]

# (contraction, clitic, share of that clitic's count)
CLITIC_SHARES = [
    ("can't", "'t", 0.14), ("won't", "'t", 0.07),
    ("I'm", "'m", 1.0),
    ("you're", "'re", 0.45), ("we're", "'re", 0.25), ("they're", "'re", 0.22),
    ("I'll", "'ll", 0.45), ("you'll", "'ll", 0.15), ("we'll", "'ll", 0.15),
    ("it'll", "'ll", 0.07), ("he'll", "'ll", 0.05), ("she'll", "'ll", 0.04),
    ("they'll", "'ll", 0.07),
    ("I've", "'ve", 0.45), ("you've", "'ve", 0.2), ("we've", "'ve", 0.15),
    ("they've", "'ve", 0.1), ("could've", "'ve", 0.03),
    ("would've", "'ve", 0.03), ("should've", "'ve", 0.03),
    ("I'd", "'d", 0.45), ("you'd", "'d", 0.15), ("he'd", "'d", 0.07),
    ("she'd", "'d", 0.05), ("we'd", "'d", 0.08), ("they'd", "'d", 0.07),
    ("it's", "'s", 0.3), ("that's", "'s", 0.2), ("he's", "'s", 0.08),
    ("she's", "'s", 0.05), ("what's", "'s", 0.08), ("there's", "'s", 0.06),
    ("let's", "'s", 0.06), ("here's", "'s", 0.03), ("who's", "'s", 0.03),
    ("where's", "'s", 0.02), ("how's", "'s", 0.01),
]

DROP = {"ll", "ve", "re", "s", "t", "m", "d"}
SINGLE_LETTERS_OK = {"a", "i"}
CAPITALIZED = {"i": "I"}


def read_source(path):
    if path and os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            return f.read().splitlines()
    with urllib.request.urlopen(SRC_URL) as r:
        return r.read().decode("utf-8").splitlines()


def main():
    src = sys.argv[1] if len(sys.argv) > 1 else None
    max_words = int(sys.argv[2]) if len(sys.argv) > 2 else 40000

    counts = {}
    for line in read_source(src):
        parts = line.split(" ")
        if len(parts) != 2:
            continue
        counts[parts[0]] = counts.get(parts[0], 0) + int(parts[1])

    words = {}
    for stem in NT_STEMS:
        if stem in counts:
            words[stem + "'t"] = counts[stem]
    for word, clitic, share in CLITIC_SHARES:
        words[word] = int(counts.get(clitic, 0) * share)

    for w, n in counts.items():
        if not WORD_RE.match(w) or w in DROP or w in NT_STEMS:
            continue
        if len(w) == 1 and w not in SINGLE_LETTERS_OK:
            continue
        w = CAPITALIZED.get(w, w)
        words[w] = max(words.get(w, 0), n)

    ranked = sorted(words.items(), key=lambda kv: (-kv[1], kv[0]))[:max_words]
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as f:
        f.write("# Derived from hermitdave/FrequencyWords (OpenSubtitles 2018), CC-BY-SA-4.0\n")
        for w, n in ranked:
            if n > 0:
                f.write(f"{w}\t{n}\n")
    print(f"wrote {len(ranked)} words to {OUT}")


if __name__ == "__main__":
    main()
