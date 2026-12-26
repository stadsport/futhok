#!/usr/bin/env python3
"""Writes the ordinary words of the English dictionary to voice/src/main/assets/voice/common_words.txt.
The custom vocabulary uses them to tell a misheard name ("Pattel") from words that may be meant
("Cooper needs"). See docs/DICTIONARY.md. Standard library only.

    tools/dicttool/dicttool.sh makedict -s <main_en.dict> -o main.combined
    python3 tools/dict/common_words.py main.combined voice/src/main/assets/voice/common_words.txt
"""
import re
import sys

# Frequencies are 0 to 255 on a log scale; this keeps about 10,000 words.
LEAST = 100
WORD = re.compile(r"\s*word=([^,]+),f=(\d+)")


def common_words(lines, least=LEAST):
    out = set()
    for line in lines:
        if (match := WORD.match(line)) and int(match[2]) >= least:
            word = re.sub(r"[^a-z]", "", match[1].lower())
            if word:
                out.add(word)
    return sorted(out)


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    with open(sys.argv[1], encoding="utf-8") as source:
        words = common_words(source)
    with open(sys.argv[2], "w", encoding="utf-8") as out:
        out.write("\n".join(words) + "\n")
    print(len(words), "words")
