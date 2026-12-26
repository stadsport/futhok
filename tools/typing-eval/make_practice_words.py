#!/usr/bin/env python3
"""Makes the word list for the swipe practice screen (Phase 1 task 10d, docs/TYPING_EVAL.md).

Usage: make_practice_words.py OUTPUT OFFENSIVE_LIST COUNTS.pkl.gz...

Words are ranked by their total count in the Leipzig corpora (tools/dict/count_corpus.py output),
lowercase a to z only, two letters or more, and never on the offensive-word list. The list mixes
frequent and rarer words the way swiping meets them: 250 of the 500 most frequent, 150 from ranks
500 to 5,000 and 100 from ranks 5,000 to 30,000, shuffled with a fixed seed.
"""
import gzip
import pickle
import random
import re
import sys
from collections import Counter

WORD = re.compile(r"^[a-z]{2,}$")
BANDS = [(0, 500, 250), (500, 5000, 150), (5000, 30000, 100)]
SEED = 10


def ranked_words(counts, offensive):
    """Lowercase a-z words of two or more letters, most frequent first, without offensive ones."""
    words = [w for w, _ in counts.most_common() if WORD.match(w) and w not in offensive]
    return words


def pick(ranked, bands=BANDS, seed=SEED):
    random.seed(seed)
    out = []
    for start, end, n in bands:
        band = ranked[start:end]
        out += random.sample(band, min(n, len(band)))
    random.shuffle(out)
    return out


def main(output, offensive_path, count_paths):
    counts = Counter()
    for path in count_paths:
        with gzip.open(path, "rb") as f:
            counts.update(pickle.load(f)["unigrams"])
    with open(offensive_path, encoding="utf-8") as f:
        offensive = {line.strip().lower() for line in f if line.strip()}
    words = pick(ranked_words(counts, offensive))
    with open(output, "w", encoding="utf-8") as f:
        f.write("\n".join(words) + "\n")
    print(f"{len(words)} words")


if __name__ == "__main__":
    if len(sys.argv) < 4:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2], sys.argv[3:])
