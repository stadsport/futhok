#!/usr/bin/env python3
"""Counts words and next-word pairs in one Leipzig corpus (docs/DICTIONARY.md).

Usage: count_corpus.py <corpus>-sentences.txt <output.pkl.gz>
Pairs seen once are dropped to save memory.
"""
import gzip
import pickle
import sys
from collections import Counter

sys.path.insert(0, __import__("os").path.dirname(__file__))
from wordlist import count_sentence  # noqa: E402


def main(sentences_path, output_path):
    unigrams, initial, bigrams = Counter(), Counter(), Counter()
    with open(sentences_path, encoding="utf-8") as f:
        for line in f:
            _, _, sentence = line.rstrip("\n").partition("\t")
            count_sentence(sentence, unigrams, initial, bigrams)
    tokens = sum(unigrams.values())
    bigrams = Counter({k: v for k, v in bigrams.items() if v >= 2})
    with gzip.open(output_path, "wb") as f:
        pickle.dump({"tokens": tokens, "unigrams": unigrams, "initial": initial, "bigrams": bigrams}, f)
    peak_mb = __import__("resource").getrusage(__import__("resource").RUSAGE_SELF).ru_maxrss // 1024
    print(f"{sentences_path}: {tokens} words, {len(unigrams)} forms, "
          f"{len(bigrams)} pairs seen twice or more, {peak_mb} MB peak")


if __name__ == "__main__":
    main(*sys.argv[1:])
