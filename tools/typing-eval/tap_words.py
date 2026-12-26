#!/usr/bin/env python3
"""Turns a tap recording (docs/TYPING_EVAL.md, "Real taps") into the words the keyboard's engine would
see, for TapWordsMain: each word's letters as hit, and where each tap landed, both with the shift
learned from the sentences before. Standard library only.

    tap_words.py RECORDINGS SENTENCES [--raw] > WORDS

Words with a tap too many or too few are left out and counted on stderr. --raw: without the shift.
"""
import sys

from tap_replay import LETTERS, SPACE, Offsets, hit, hit_shifted, load, meant, samples, words


def shifted(x, y, record, model):
    """The key and the place the engine gets (TapTargets.passOn)."""
    plain = hit(x, y, record["keys"])
    if model is None or plain not in LETTERS:
        return plain, round(x), round(y)
    code = hit_shifted(x, y, record, model)
    _, _, _, w, h = next(k for k in record["keys"] if k[0] == plain)
    ox, oy = model.at(x, y, record)
    return code, round(x - ox * w), round(y - oy * h)


def layout_line(screen, record):
    letter = next(k for k in record["keys"] if k[0] in LETTERS)
    keys = ";".join(",".join(str(int(v)) for v in k) for k in record["keys"])
    return "\t".join(["L", screen, str(record["width"]), str(record["height"]), str(letter[3]), str(letter[4]), keys])


def word_lines(records, sentences, raw=False):
    """(lines, words left out). Each line: W, the word before, the word meant, as typed, xs, ys."""
    model, lines, skipped = Offsets(), [], 0
    for record in records:
        sentence = sentences[record["index"]]
        want = sentence.split(" ")
        pairs = meant(record["taps"], sentence)
        got = words(pairs)
        # Lined up word for word only when every letter of the sentence found a tap.
        if len(pairs) != len(sentence) or len(got) != len(want):
            skipped += len(want)
        else:
            for i, (word, taps) in enumerate(zip(want, got)):
                hits = [shifted(t[1], t[2], record, None if raw else model) for t, _ in taps]
                typed = "".join(chr(c) if c in LETTERS or c == 39 else "?" for c, _, _ in hits)
                if "?" in typed or len(word) < 2:
                    skipped += 1
                    continue
                lines.append("\t".join(["W", want[i - 1] if i else "", word, typed,
                                        ",".join(str(x) for _, x, _ in hits), ",".join(str(y) for _, _, y in hits)]))
        for x, y, _, dx, dy in samples(record, sentence):
            model.learn(x, y, dx, dy, record)
    return lines, skipped


def main():
    args = [a for a in sys.argv[1:] if a != "--raw"]
    if len(args) != 2:
        sys.exit(__doc__)
    sentences = [l.strip() for l in open(args[1], encoding="utf-8") if l.strip()]
    for screen, records in load(open(args[0], encoding="utf-8"), sentences).items():
        lines, skipped = word_lines(records, sentences, raw="--raw" in sys.argv)
        print(layout_line(screen, records[0]))
        print("\n".join(lines))
        print(f"{screen}: {len(lines)} words, {skipped} left out", file=sys.stderr)


if __name__ == "__main__":
    main()
