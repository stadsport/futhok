"""Makes the typing test sets (docs/TYPING_EVAL.md): sentences from held-out text that never
appear in the dictionary's training corpora, shuffled with a fixed seed.

Usage: python3 tools/typing-eval/make_test_sets.py OUT SOURCE TRAINING... [--count N]
SOURCE and TRAINING files have one sentence per line; a tab-separated line uses its last field.
"""
import argparse
import random
import sys


def sentence(line):
    return line.rstrip("\n").rsplit("\t", 1)[-1].strip()


def normalized(s):
    return " ".join(s.lower().split())


def held_out(source_lines, training_keys, count, seed=20261220):
    """Distinct sentences not in training_keys, shuffled, at most count of them."""
    seen = set()
    out = []
    for line in source_lines:
        s = sentence(line)
        key = normalized(s)
        if s and key not in seen and key not in training_keys:
            seen.add(key)
            out.append(s)
    random.Random(seed).shuffle(out)
    return out[:count]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("out")
    parser.add_argument("source")
    parser.add_argument("training", nargs="+")
    parser.add_argument("--count", type=int, default=20000)
    args = parser.parse_args()
    training = set()
    for path in args.training:
        with open(path, encoding="utf-8") as f:
            training.update(normalized(sentence(line)) for line in f)
    with open(args.source, encoding="utf-8") as f:
        kept = held_out(f, training, args.count)
    with open(args.out, "w", encoding="utf-8") as f:
        f.writelines(s + "\n" for s in kept)
    print(f"{args.out}: {len(kept)} sentences", file=sys.stderr)


if __name__ == "__main__":
    main()
