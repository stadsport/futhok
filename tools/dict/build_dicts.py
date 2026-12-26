#!/usr/bin/env python3
"""Builds Futhok's dictionaries (docs/DICTIONARY.md): English, or with --language another.

Reads, from dict-local/, for English:
  counts/*.pkl.gz            word and pair counts per Leipzig corpus (count_corpus.py)
  old/main_en.combined       AOSP's 2014 dictionary as text, for its offensive and not-a-word marks
  offensive/en               LDNOOBW's English list of offensive words, for words AOSP's lacks
and chat_words.txt next to this script. Writes dict-local/build/main_en_leipzig.combined and .dict.
Another language, such as es, has counts-es/, old/main_es.combined, offensive/es and chat_words_es.txt.
"""
import argparse
import gzip
import math
import os
import pickle
import subprocess
import sys
import time
from collections import Counter, defaultdict

sys.path.insert(0, os.path.dirname(__file__))
from wordlist import (LANGUAGES, accent_slips, accent_twins, acceptable, case_forms, combined_entry, fit_scale, is_offensive as listed_offensive,  # noqa: E402
                      looks_like_typo, read_chat_words, read_combined, read_offensive, run_together, thinly_vouched,
                      to_frequency)

MAX_WORDS = 200_000
# A word the old dictionary lacked needs this much evidence: occurrences across all corpora, in at
# least this many corpora. Words the old dictionary had need less.
MIN_LEIPZIG_COUNT = 10
MIN_LEIPZIG_CORPORA = 2  # 2, so words that only exist recently (ChatGPT) can get in
MIN_LEIPZIG_COUNT_OLD_WORD = 1
# Words the old, curated dictionary had at least this often are always kept.
OLD_WORD_ALWAYS = 50
CHAT_WORD_FLOOR = 40         # the least frequency of a word from chat_words.txt
MIN_PAIR_COUNT = 3
MAX_PAIRS_PER_WORD = 300
TWIN_PAIR_COUNT = 2           # times a pair that ends in an accent twin must have been seen
MIN_PAIR_BOOST = 2           # a pair must raise the next word's frequency by at least this much
JOINED_RATIO = 100           # a new word whose two halves are this many times as common side by side is run together
JOINED_WORDS = {"amore", "foreach", "howto", "outwith", "todo"}  # real words that rule would take
TYPO_RATIO = 30              # a new word one slip from a word this many times as likely is a typo
ACCENT_RATIO = 20            # a new word that is one this many times as likely, but for an accent, lacks the accent
# English's slope: frequency steps for each factor of ten. Another language's old dictionary may be
# too small to fit one, and the keyboard's thresholds are the same for all.
SLOPE = 29.5


def load_leipzig(counts_dir):
    corpora = [pickle.load(gzip.open(os.path.join(counts_dir, n))) for n in sorted(os.listdir(counts_dir))]
    forms, initial, pairs = defaultdict(Counter), Counter(), Counter()
    per_corpus = []  # key -> probability, per corpus
    key_count = Counter()
    for corpus in corpora:
        probs = Counter()
        for form, count in corpus["unigrams"].items():
            key = form.lower()
            forms[key][form] += count
            probs[key] += count / corpus["tokens"]
            key_count[key] += count
        initial.update(corpus["initial"])
        pairs.update(corpus["bigrams"])
        per_corpus.append(probs)
    # Each corpus weighs the same, whatever its size.
    p = {k: sum(c.get(k, 0.0) for c in per_corpus) / len(per_corpus) for k in key_count}
    seen_in = Counter(k for c in per_corpus for k in c)
    return p, forms, initial, pairs, key_count, seen_in, len(corpora)


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--data", default=os.path.join(os.path.dirname(__file__), "../../dict-local"))
    parser.add_argument("--dicttool", default=os.path.join(os.path.dirname(__file__), "../dicttool/dicttool.sh"))
    parser.add_argument("--out", help="where the dictionaries are written (default: build in the data folder)")
    parser.add_argument("--max-pairs", type=int, default=MAX_PAIRS_PER_WORD, help="next-word pairs kept for each word")
    parser.add_argument("--min-pair-count", type=int, default=MIN_PAIR_COUNT, help="times a pair must have been seen")
    parser.add_argument("--language", default="en", choices=sorted(LANGUAGES))
    args = parser.parse_args()
    language = LANGUAGES[args.language]
    code, singles = language.code, language.single_letters
    name = f"main_{code}_leipzig"
    here = os.path.dirname(os.path.abspath(__file__))
    data = os.path.abspath(args.data)
    out_dir = os.path.abspath(args.out) if args.out else os.path.join(data, "build")
    os.makedirs(out_dir, exist_ok=True)

    p_l, forms, initial, pairs, key_count, seen_in, n_corpora = load_leipzig(
        os.path.join(data, "counts" if code == "en" else f"counts-{code}"))
    chat_file = os.path.join(here, "chat_words.txt" if code == "en" else f"chat_words_{code}.txt")
    chat = {}
    if os.path.exists(chat_file):
        with open(chat_file, encoding="utf-8") as f:
            chat = read_chat_words(f)
    old = list(read_combined(open(os.path.join(data, f"old/main_{code}.combined"), encoding="utf-8")))
    offensive = {e["word"].lower() for e in old if e.get("possibly_offensive") == "true"}
    not_a_word = [e for e in old if e.get("not_a_word") == "true"]
    old_f = {e["word"].lower(): int(e["f"]) for e in old if int(e["f"]) > 0 and "not_a_word" not in e}
    # Spellings AOSP kept at frequency 0 so that typos never become them ("us" -> "US", "and" -> "AMD").
    demoted = {e["word"] for e in old if int(e["f"]) == 0 and "not_a_word" not in e}
    old_keys = {e["word"].lower() for e in old if "not_a_word" not in e}
    # Words the old dictionary lacked: marked if a list of offensive words has them. Its own words
    # keep AOSP's reviewed marks; the list would mark "butter" and "spicy" by their endings.
    listed = read_offensive(open(os.path.join(data, f"offensive/{code}"), encoding="utf-8"))

    # Words Leipzig vouches for, and the old dictionary's.
    candidates = set()
    for key, count in key_count.items():
        if not acceptable(key, singles):
            continue
        if (count >= MIN_LEIPZIG_COUNT and seen_in[key] >= MIN_LEIPZIG_CORPORA) \
                or (key in old_f and count >= MIN_LEIPZIG_COUNT_OLD_WORD):
            candidates.add(key)
    candidates |= {k for k, f in old_f.items() if f >= OLD_WORD_ALWAYS and acceptable(k, singles)}
    # "whatd" for "what'd": spellings without the apostrophe would stop autocorrect from fixing
    # them. Real words that look the same (its, well, were) are in the old dictionary.
    contractions = {k.replace("'", "") for k in candidates if "'" in k} if language.english_rules else set()
    candidates = {k for k in candidates if k not in contractions or k in old_f}
    # Words the old dictionary lacked that are one slip from a far likelier word ("thw", "tp",
    # "peice") are mostly typos and stop autocorrect from fixing that slip.
    likelihood = {k: p_l.get(k, 0.0) for k in candidates}
    typos = {k for k in candidates if k not in old_keys and looks_like_typo(k, likelihood, TYPO_RATIO, language)}
    # Words that are a far likelier word without its accent ("tambien", and the old dictionary's "mas" and "ingles").
    if not language.english_rules:
        typos |= accent_slips(likelihood, ACCENT_RATIO, language.own_letters)
    candidates -= typos
    # Words the old dictionary lacked with little evidence: fragments, misspellings, rare acronyms.
    spelling_now = {k: max(forms[k].items(), key=lambda f: f[1])[0] if k in forms else k for k in candidates}
    thin = {k for k in candidates if k not in old_keys
            and thinly_vouched(spelling_now[k], key_count.get(k, 0))}
    candidates -= thin
    # Words the old dictionary lacked that are two words with the space missing ("onthe", "alot").
    side_by_side = Counter()
    for pair, count in pairs.items():
        if pair.count(" ") == 1:
            side_by_side[tuple(pair.split(" "))] += count
    # Names stay, as elsewhere ("Mucha" is not "much a"), and so do a few words that are real joined.
    joined = set()
    for k in candidates:
        if k in old_keys or (language.english_rules and k in JOINED_WORDS):
            continue
        halves = run_together(k, candidates, side_by_side, key_count, JOINED_RATIO, singles)
        # Written small, or with a capital where the space was ("forThe", "ThankYou", "NewYork").
        if halves and spelling_now[k] in (k, halves[0] + halves[1].capitalize(),
                                          halves[0].capitalize() + halves[1].capitalize()):
            joined.add(k)
    candidates -= joined
    # Chat words are chosen by hand, so none of the rules above apply to them.
    added = set(chat) - candidates
    candidates |= set(chat)
    newly_offensive = {k for k in candidates if k not in old_keys and listed_offensive(k, listed)}
    offensive |= newly_offensive
    ranked = sorted(candidates, key=lambda k: -p_l.get(k, 0.0))
    vocabulary = ranked[:MAX_WORDS]
    in_vocab = set(vocabulary)
    # Spelling from Leipzig's usage; for words it never saw, the old dictionary's spelling.
    old_spelling = {e["word"].lower(): e["word"] for e in old if "not_a_word" not in e}
    spelled = {k: case_forms(forms[k], initial, fallback=old_spelling.get(k)) if k in forms
               else [(old_spelling.get(k, k), 1.0)]
               for k in vocabulary}
    spelled.update({k: [(form, 1.0)] for k, form in chat.items() if k in in_vocab})
    main_form = {k: spelled[k][0][0] for k in vocabulary}

    # Next-word pairs, from Leipzig.
    # Words that differ from another only by an accent ("esta", "está"). Only the word before can tell
    # them apart (AccentTwins in the keyboard), so every pair that ends in one is kept, also where the
    # pair is rarer than the word alone: that it is rare there is what the keyboard needs to know.
    twins = set() if language.english_rules else accent_twins(in_vocab, language.own_letters)
    following = defaultdict(list)
    for pair, count in pairs.items():
        first, second = pair.split(" ", 1)
        if count < (TWIN_PAIR_COUNT if second in twins else args.min_pair_count):
            continue
        if first in in_vocab and second in in_vocab and second not in offensive:
            following[first].append((count, second))

    p = {k: p_l.get(k, 0.0) for k in vocabulary}
    slope = fit_scale((p[k], f) for k, f in old_f.items() if p.get(k, 0) > 0) if code == "en" else SLOPE
    uni_f = {}
    for k in vocabulary:
        for form, share in spelled[k]:
            uni_f[form] = 0 if form in demoted else to_frequency(p[k] * share, slope,
                                                                 floor=CHAT_WORD_FLOOR if k in chat else 1)
    entries = []
    n_pairs = 0
    for k in vocabulary:
        for form, share in spelled[k]:
            next_words = []
            if form == main_form[k]:
                for count, second in sorted(following.get(k, ()), reverse=True)[:args.max_pairs]:
                    target = main_form[second]
                    f = to_frequency(count / key_count[k], slope, ceiling=255)
                    if f >= uni_f[target] + MIN_PAIR_BOOST or second in twins:
                        next_words.append((target, f))
            n_pairs += len(next_words)
            entries.append((uni_f[form], form, next_words, k in offensive))
    written = {form for _, form, _, _ in entries}
    carried = 0
    entries.sort(key=lambda e: (-e[0], e[1]))
    combined = os.path.join(out_dir, name + ".combined")
    with open(combined, "w", encoding="utf-8") as f:
        f.write(f"dictionary=main:{code},locale={code},description={language.name} (FlowType leipzig),"
                f"date={int(time.time())},version=1\n")
        for freq, form, next_words, is_offensive in entries:
            f.write(combined_entry(form, freq, next_words, possibly_offensive=is_offensive) + "\n")
        # Old words with digits or symbols (MP3, US$), which the corpora's word pattern
        # cannot see, kept as they were.
        for e in old:
            key = e["word"].lower()
            if int(e["f"]) >= OLD_WORD_ALWAYS and not acceptable(key, singles) and any(c.isalpha() for c in key) \
                    and not any(c.isspace() for c in key) and e["word"] not in written and key not in in_vocab:
                f.write(combined_entry(e["word"], int(e["f"]), possibly_offensive=key in offensive) + "\n")
                written.add(e["word"])
                carried += 1
        for e in not_a_word:
            if e["word"] not in written:
                f.write(combined_entry(e["word"], 0, not_a_word=True) + "\n")
    binary = os.path.join(out_dir, name + ".dict")
    subprocess.run([args.dicttool, "makedict", "-s", combined, "-d", binary, "-2"], check=True,
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    report = (f"{name}: {len(entries) + carried} words ({carried} kept from the old dictionary as they were), "
                  f"{n_pairs} next-word pairs, slope {slope:.1f}, "
                  f"{os.path.getsize(binary) / 1e6:.1f} MB")

    print(f"Leipzig: {n_corpora} corpora, {len(key_count)} words; "
          f"candidates {len(candidates)} after dropping {len(typos)} likely typos, {len(thin)} thinly vouched "
          f"and {len(joined)} run together, "
          f"{len(added)} chat words added, kept {len(vocabulary)}; "
          f"{len(demoted)} demoted spellings; offensive marks {len(offensive)} ({len(newly_offensive)} from the list), "
          f"not-a-word entries {len(not_a_word)}")
    print(report)


if __name__ == "__main__":
    main()
