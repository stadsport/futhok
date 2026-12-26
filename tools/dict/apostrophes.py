#!/usr/bin/env python3
"""Writes ime/src/main/resources/dev/flowtype/ime/apostrophes.txt, which tells the keyboard when a word
such as "id" or "ill" is missing its apostrophe (docs/DICTIONARY.md, "Missing apostrophes").

The first line has the words after which a new clause starts: "I", "I'd", "I'll", "I'm" or "I've" follows
them often in the Leipzig counts and "ID" hardly ever does. The other lines have, for each word, those of
them after which the plain word is common too, so it stays as typed. --check prints how the rule does on
each corpus when made from the other three. Standard library only.

    python3 -I tools/dict/apostrophes.py [--check] dict-local/counts/*.pkl.gz
"""
import gzip
import os
import pickle
import sys
from collections import Counter

FIRST_PERSON = ("i", "i'd", "i'll", "i'm", "i've")
LEAST = 20
TIMES_ID = 40
# The words the rule is about, as Apostrophes.java has them.
PAIRS = {"id": "i'd", "ill": "i'll", "hell": "he'll", "shed": "she'd", "shell": "she'll", "wed": "we'd", "lets": "let's"}
# The contraction must be this many times as common after a word, if the plain one was seen there twice.
TIMES_PLAIN = 10
# Kinds of ID the corpora hardly mention: "work id", "game id".
KINDS = set("""account article book books business city class college company division food game google
group guy home house information item james job man money music object office party people person
phone place places play project recipe room school song state store story stories team test type video
woman work author blog bands car case character characters child episode example family feature features film films
function issue issues lesson lessons level manuscript model movie movies name novel novels part player point position
problem problems product products question questions recipes research response review reviews season seat series student
ticket tickets time title volume vol word words""".split())
# These turn around in questions ("can I"), where "I'd" never follows.
TURNED = set("am can can't could dare did didn't do does don't had have is may might must shall should was were will would".split())
# How messages start, which news and web pages rarely do.
CHAT = set("ah haha hey hi lol ok okay omg please thanks tbh thx".split())
# "Hell" is also said for effect, which news and web pages rarely do.
BY_HAND = {"hell": CHAT | set("but so well yeah yes oh".split())}
OUT = os.path.join(os.path.dirname(__file__), "../../ime/src/main/resources/dev/flowtype/ime/apostrophes.txt")


def before(corpora):
    """For each word the rule needs: how often each other word comes before it."""
    wanted = set(FIRST_PERSON) | set(PAIRS) | set(PAIRS.values())
    out = {w: Counter() for w in wanted}
    for bigrams in corpora:
        for pair, count in bigrams.items():
            word, _, following = pair.partition(" ")
            if following in wanted:
                out[following][word] += count
    return out


def rule(corpora):
    """(the words that start a clause, {plain word: those after which it stays as typed})"""
    seen = before(corpora)
    before_i = sum((seen[w] for w in FIRST_PERSON), Counter())
    plain_id, contracted = seen["id"], seen["i'd"]
    clause = {w for w in before_i if (before_i[w] >= LEAST and before_i[w] > TIMES_ID * plain_id[w])
              or contracted[w] > plain_id[w]} - KINDS - TURNED | CHAT
    exceptions = {}
    for plain, full in PAIRS.items():
        if plain == "id":  # The list of clause words is already made against it.
            exceptions[plain] = set()
            continue
        common = {w for w in clause if seen[plain][w] >= 2 and seen[full][w] < TIMES_PLAIN * seen[plain][w]}
        exceptions[plain] = common | (BY_HAND.get(plain, set()) & clause)
    return clause, exceptions


def check(corpora):
    """{plain word: (share of the contraction fixed, share of the plain word kept)}, each corpus judged by the others."""
    right, total = Counter(), Counter()
    for i, held_out in enumerate(corpora):
        clause, exceptions = rule(corpora[:i] + corpora[i + 1:])
        seen = before([held_out])
        for plain, full in PAIRS.items():
            chosen = clause - exceptions[plain]
            for w, n in seen[full].items():
                total[full] += n
                right[full] += n * (w in chosen)
            for w, n in seen[plain].items():
                total[plain] += n
                right[plain] += n * (w not in chosen)
    return {p: (right[f] / max(1, total[f]), right[p] / max(1, total[p])) for p, f in PAIRS.items()}


if __name__ == "__main__":
    files = [a for a in sys.argv[1:] if a != "--check"]
    if not files:
        sys.exit(__doc__)
    corpora = [pickle.load(gzip.open(f))["bigrams"] for f in files]
    if "--check" in sys.argv:
        for plain, (fixed, kept) in check(corpora).items():
            print(f"{PAIRS[plain]} fixed {fixed:.1%}, {plain} kept {kept:.1%}")
    else:
        clause, exceptions = rule(corpora)
        with open(OUT, "w", encoding="utf-8") as out:
            out.write(" ".join(sorted(clause)) + "\n")
            for plain in PAIRS:
                out.write(" ".join([plain + ":"] + sorted(exceptions[plain])) + "\n")
        print(len(clause), "words;", ", ".join(f"{p} {len(e)}" for p, e in exceptions.items()), "exceptions")
