"""Building blocks for FlowType's English dictionaries (docs/DICTIONARY.md).

Pure functions, so they can be unit-tested without the downloaded data. The scripts
count_corpus.py and build_dicts.py use them.
"""
import math
import re
import unicodedata
from collections import Counter

# A word: letters, optionally joined by apostrophes or hyphens (LatinIME's word connectors
# for English). Digits and underscores are not letters.
WORD = re.compile(r"[^\W\d_]+(?:['\u2019\-][^\W\d_]+)*")
# Text between two words that keeps them a pair: whitespace only. Any punctuation ends a phrase.
JOINER = re.compile(r"\s+")
# A word touching one of these is a piece of something else: "f*cking" is not "cking", "8th-gen"
# is not "th-gen", and "x86_64" and "@user" are not words. Such pieces are not counted.
GLUE = set("0123456789*@#_\\=+<>|~^$%&")  # not "/": "and/or"


def tokenize(sentence):
    """Words of a sentence and whether each follows the previous one directly (a pair).

    Returns a list of (word, joined_to_previous). Curly apostrophes become straight ones. Pieces
    glued to a digit or symbol (GLUE) are left out, and the words around them are not a pair.
    """
    out = []
    last_end = None
    for match in WORD.finditer(sentence):
        start, end = match.start(), match.end()
        # A hyphen or apostrophe between the piece and the glue counts as glue too: "8th-gen".
        before = sentence[start - 2:start] if start >= 2 else sentence[:start]
        after = sentence[end:end + 2]
        glued = (before[-1:] in GLUE or (before[-1:] in "-'\u2019" and before[:1] in GLUE)) if before else False
        glued = glued or (after[:1] in GLUE if after else False) \
            or (after[:1] in "-'\u2019" and after[1:2] in GLUE if after else False)
        if glued:
            last_end = None
            continue
        word = match.group(0).replace("\u2019", "'")
        joined = last_end is not None and JOINER.fullmatch(sentence[last_end:start]) is not None
        out.append((word, joined))
        last_end = end
    return out


def count_sentence(sentence, unigrams, initial, bigrams):
    """Adds one sentence's counts. unigrams and initial count surface forms (initial: as the
    sentence's first word, whose capital says nothing about the word); bigrams count lowercased
    "first second" pairs."""
    previous = None
    for index, (word, joined) in enumerate(tokenize(sentence)):
        unigrams[word] += 1
        if index == 0:
            initial[word] += 1
        if joined and previous is not None:
            bigrams[previous + " " + word.lower()] += 1
        previous = word.lower()


class Language:
    """What the rules need to know about a language: its one-letter words and its keyboard."""

    def __init__(self, code, name, single_letters, rows, english_rules=False):
        self.code, self.name, self.single_letters = code, name, single_letters
        self.neighbours = _neighbours(rows)
        self.letters = "".join(rows)
        # Letters that are not an accented form of another: they have a key of their own.
        self.own_letters = "".join(c for c in self.letters if not "a" <= c <= "z")
        # Rules about contractions, and the few joined words that are real, are English's.
        self.english_rules = english_rules


def acceptable(word, single_letters=("a", "i")):
    """Whether a lowercase key may be a dictionary word at all."""
    if not 1 <= len(word) <= 48:
        return False
    if len(word) == 1 and word not in single_letters:
        return False
    # Latin letters only (accents allowed): other scripts belong to other languages' dictionaries.
    if not all(c in "'-" or ("a" <= c <= "z") or ("\u00c0" <= c <= "\u024f") for c in word):
        return False
    # UTF-8 read as Latin-1: "it’s" becomes "itâ" + symbols, of which only "itâ" is letters.
    return not (word.endswith("\u00e2") or "\u00f0" in word or "\u00ff" in word)


QWERTY_ROWS = ("qwertyuiop", "asdfghjkl", "zxcvbnm")


def _neighbours(rows=QWERTY_ROWS):
    """Letters next to each letter on a QWERTY keyboard, rows offset as on a phone. A middle row of
    ten letters, as Spanish has with its ñ, starts where the top row does."""
    def x(r, i):
        return i + (1.5 if r == 2 else 0.5 if r == 1 and len(rows[1]) < len(rows[0]) else 0)
    position = {c: (r, x(r, i)) for r, row in enumerate(rows) for i, c in enumerate(row)}
    return {a: {b for b, (rb, xb) in position.items()
                if b != a and abs(rb - ra) <= 1 and abs(xb - xa) <= (1.0 if rb == ra else 0.5)}
            for a, (ra, xa) in position.items()}


NEIGHBOURS = _neighbours()


def slip_sources(word, NEIGHBOURS=NEIGHBOURS, letters="abcdefghijklmnopqrstuvwxyz"):
    """Words that a single slip of the finger would turn into this one: a neighbouring key hit
    instead, a letter missed, a letter added (a neighbour of the next or previous letter, or the
    same letter twice), or two letters swapped."""
    out = set()
    for i, c in enumerate(word):
        for n in NEIGHBOURS.get(c, ()):
            out.add(word[:i] + n + word[i + 1:])           # hit c instead of n
        rest = word[:i] + word[i + 1:]                       # c was an extra letter
        if rest and ((i > 0 and (word[i - 1] == c or c in NEIGHBOURS.get(word[i - 1], ())))
                     or (i + 1 < len(word) and (word[i + 1] == c or c in NEIGHBOURS.get(word[i + 1], ())))):
            out.add(rest)
        if i + 1 < len(word) and word[i + 1] != c:
            out.add(word[:i] + word[i + 1] + c + word[i + 2:])  # swapped
    for i in range(len(word) + 1):
        for c in letters:
            out.add(word[:i] + c + word[i:])                   # c was missed
    out.discard(word)
    return out


def thinly_vouched(spelling, count, least=3, acronym_letters=5, least_acronym=50):
    """Whether a word the old dictionary lacked has too little evidence to keep.

    - Seen fewer than least times: web fragments ("cking" from "f*cking") and misspellings.
    - An acronym of up to acronym_letters letters seen fewer than least_acronym times ("IHC",
      "RRR"): it fits swipe fragments.
    """
    if count < least:
        return True
    letters = spelling.replace("-", "").replace("'", "")
    return letters.isupper() and len(letters) <= acronym_letters and count < least_acronym


def run_together(word, known, pair_count, word_count, ratio=100, single_letters=("a", "i")):
    """The two words a word is run together from ("onthe" -> ("on", "the")), or None.

    Web text has words with the space missing often enough to pass for words; in the dictionary
    they stop autocorrect from putting the space back. A word counts as run together when it splits
    into two known words that Leipzig saw side by side at least ratio times as often as it saw the
    word itself. "website" stays: "web site" is the rarer spelling. Single letters other than "a"
    and "i" are not words to split off.

    known: has the words that may be split off; pair_count: (first, second) -> times seen side by
    side; word_count: word -> times seen.
    """
    if not word.isalpha():
        return None
    own = max(1, word_count.get(word, 0))
    best = None
    for i in range(1, len(word)):
        a, b = word[:i], word[i:]
        if any(len(part) == 1 and part not in single_letters for part in (a, b)):
            continue
        if a not in known or b not in known:
            continue
        count = pair_count.get((a, b), 0)
        if count >= ratio * own and (best is None or count > best[0]):
            best = (count, a, b)
    return (best[1], best[2]) if best else None


def without_accents(word, own_letters=""):
    """Without accents. own_letters stay: Spanish's ñ is a letter of its own, with its own key."""
    return "".join(c if c in own_letters else "".join(d for d in unicodedata.normalize("NFD", c) if not unicodedata.combining(d))
                   for c in word)


def accent_slips(probability, ratio, own_letters=""):
    """Words that are another, far likelier word with an accent left off or put wrong: "tambien"
    for "también", "mas" for "más". In the dictionary they stop autocorrect from adding the accent.
    Where both spellings are common ("esta" and "está") both stay. probability: word -> likelihood.
    """
    best = {}
    for word, p in probability.items():
        plain = without_accents(word, own_letters)
        if plain not in best or p > best[plain][1]:
            best[plain] = (word, p)
    out = set()
    for word, p in probability.items():
        likeliest, most = best[without_accents(word, own_letters)]
        if likeliest != word and most >= ratio * p:
            out.add(word)
    return out


def accent_twins(words, own_letters=""):
    """The words that are another of the words but for accents: "esta" and "está", not "año" and "ano"
    where ñ is a letter of its own."""
    groups = {}
    for word in words:
        groups.setdefault(without_accents(word, own_letters), []).append(word)
    return {word for group in groups.values() if len(group) > 1 for word in group}


def looks_like_typo(word, probability, ratio, language=None):
    """Whether a word is one slip away from a word at least ratio times as likely. LatinIME
    ignores accents when matching, so "si" matches "\u0219i" and both forms count."""
    p = probability.get(word, 0)
    plain = without_accents(word, language.own_letters if language else "")
    keys = (language.neighbours, language.letters) if language else (NEIGHBOURS, "abcdefghijklmnopqrstuvwxyz")
    sources = slip_sources(word, *keys) | ({plain} | slip_sources(plain, *keys) if plain != word else set())
    sources.discard(word)
    return any(probability.get(s, 0) >= ratio * p for s in sources if s in probability)


def case_forms(forms, initial, min_share=0.25, proper_share=0.75, min_capital_count=3, fallback=None):
    """How to write a word. forms: surface form -> count; initial: the part of those counts that
    started a sentence. Returns [(form, share)] for forms with at least min_share of the
    occurrences that did not start a sentence, most common first. With too little evidence:
    fallback (a known spelling) if given, else Title Case if seen mid-sentence, else lowercase."""
    seen = {f: c - initial.get(f, 0) for f, c in forms.items()}
    # A capitalized spelling seen only once or twice mid-sentence is noise, not a convention.
    inside = {f: c for f, c in seen.items() if f.islower() or c >= min_capital_count}
    total = sum(c for c in inside.values() if c > 0)
    if total == 0:
        # Too little evidence: a known spelling (fallback), else Title Case if that was seen
        # mid-sentence, else lowercase.
        lower = next(iter(forms)).lower()
        title = lower[:1].upper() + lower[1:]
        if fallback:
            return [(fallback, 1.0)]
        return [(title if seen.get(title, 0) > 0 else lower, 1.0)]
    # Headlines put ordinary words in Title Case. When the lowercase spelling holds its share
    # mid-sentence, a Title Case spelling only counts if it clearly dominates (a proper noun).
    # Other capitals (US, NASA, iPhone) are deliberate and kept on their share alone.
    lower = next(iter(forms)).lower()
    if inside.get(lower, 0) / total >= min_share:
        title = lower[:1].upper() + lower[1:]
        if inside.get(title, 0) / total < proper_share:
            inside.pop(title, None)
            total = sum(c for c in inside.values() if c > 0)
    kept = [(f, c / total) for f, c in inside.items() if c > 0 and c / total >= min_share]
    if not kept:
        best = max(inside.items(), key=lambda fc: (fc[1], fc[0].islower()))
        kept = [(best[0], 1.0)]
    share = sum(s for _, s in kept)
    return sorted(((f, s / share) for f, s in kept), key=lambda fs: (-fs[1], fs[0]))


def fit_scale(pairs):
    """LatinIME frequencies are 0-255 on a log scale where 255 means probability 1.
    Fits slope b in f = 255 + b * log10(p) to (probability, old frequency) pairs."""
    num = den = 0.0
    for p, f in pairs:
        x = math.log10(p)
        num += x * (f - 255)
        den += x * x
    return num / den


def to_frequency(p, slope, floor=1, ceiling=254):
    """A probability as a LatinIME frequency, clamped to [floor, ceiling]."""
    if p <= 0:
        return floor
    return max(floor, min(ceiling, round(255 + slope * math.log10(p))))


def combined_entry(word, frequency, bigrams=(), possibly_offensive=False, not_a_word=False):
    """One word in AOSP's combined text format, with its next-word pairs."""
    attrs = f" word={word},f={frequency}"
    if not_a_word:
        attrs += ",not_a_word=true"
    if possibly_offensive:
        attrs += ",possibly_offensive=true"
    lines = [attrs]
    lines += [f"  bigram={nxt},f={f}" for nxt, f in bigrams]
    return "\n".join(lines)


def read_combined(lines):
    """Parses AOSP's combined format: yields dicts with word, f and flags (bigrams skipped)."""
    for line in lines:
        if not line.startswith(" word="):
            continue
        entry = {}
        for part in line.strip().split(","):
            key, _, value = part.partition("=")
            entry[key] = value
        yield entry


OFFENSIVE_ENDINGS = ("", "s", "es", "ed", "ing", "in", "head", "heads")


def read_offensive(lines):
    """Single words from a list of offensive words, one per line; phrases cannot match a
    dictionary word and are skipped."""
    return {line.strip().lower() for line in lines if line.strip() and " " not in line.strip()}


def read_chat_words(lines):
    """chat_words.txt: lowercase word -> how it is written. Lines starting with # are comments."""
    words = [line.strip() for line in lines if line.strip() and not line.startswith("#")]
    return {word.lower(): word for word in words}


def is_offensive(word, listed):
    """Whether a word is on the list, as is or with a common ending ("fuckin", "dickheads")."""
    key = word.lower()
    return any(key[:len(key) - len(e)] in listed for e in OFFENSIVE_ENDINGS if key.endswith(e) and len(key) > len(e))


LANGUAGES = {
    "en": Language("en", "English", ("a", "i"), QWERTY_ROWS, english_rules=True),
    "es": Language("es", "Spanish", ("a", "e", "o", "u", "y"), ("qwertyuiop", "asdfghjklñ", "zxcvbnm")),
}
