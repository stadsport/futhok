"""Scoring for the speech-to-text and cleanup benchmarks. Standard library only."""
import re
from collections import Counter
import statistics
import unicodedata

_ONES = "zero one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split()
_TENS = "_ _ twenty thirty forty fifty sixty seventy eighty ninety".split()


def number_words(n: int) -> str:
    """Spell out 0-9999 so "4" and "four" count as the same word."""
    if n < 20:
        return _ONES[n]
    if n < 100:
        return _TENS[n // 10] + ("" if n % 10 == 0 else " " + _ONES[n % 10])
    if n < 1000:
        rest = n % 100
        return _ONES[n // 100] + " hundred" + ("" if rest == 0 else " " + number_words(rest))
    rest = n % 1000
    return number_words(n // 1000) + " thousand" + ("" if rest == 0 else " " + number_words(rest))


def spoken_number(n: int) -> str:
    """Years 1100-1999 the way they are read aloud ("eighteen thirty seven"); other numbers in full."""
    if 1100 <= n <= 1999 and n % 100:
        tail = n % 100
        return number_words(n // 100) + (" oh " + number_words(tail) if tail < 10 else " " + number_words(tail))
    return number_words(n)


_ORDINAL = {"one": "first", "two": "second", "three": "third", "five": "fifth", "eight": "eighth",
            "nine": "ninth", "twelve": "twelfth"}


def ordinal_words(n: int) -> str:
    """27 -> "twenty seventh"."""
    *head, last = number_words(n).split()
    last = _ORDINAL.get(last) or (last[:-1] + "ieth" if last.endswith("y") else last + "th")
    return " ".join(head + [last])


def normalize_words(text: str) -> list[str]:
    """Lowercase, drop punctuation (keeping apostrophes in words), spell out numbers and years."""
    text = text.lower().replace("-", " ")
    text = re.sub(r"(?<=\d),(?=\d{3})", "", text)
    text = re.sub(r"\b(\d+)(st|nd|rd|th)\b", lambda m: ordinal_words(int(m.group(1))), text)
    text = re.sub(r"\d+", lambda m: spoken_number(int(m.group())) if int(m.group()) < 10000 else m.group(), text)
    text = re.sub(r"[^\w\s']", " ", text)
    return [w.strip("'") for w in text.split() if w.strip("'")]


def edit_distance(a, b) -> int:
    prev = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        cur = [i]
        for j, y in enumerate(b, 1):
            cur.append(min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + (x != y)))
        prev = cur
    return prev[-1]


def wer_counts(reference: str, hypothesis: str) -> tuple[int, int]:
    """Returns (word edits, reference words); sum these over a set before dividing."""
    ref, hyp = normalize_words(reference), normalize_words(hypothesis)
    return edit_distance(ref, hyp), len(ref)


def _squash(text: str) -> str:
    return re.sub(r"\s+", " ", text).strip()


def has_phrase(text: str, phrase: str) -> bool:
    """Whole-word, case-insensitive match, so "er" doesn't match "order". Number words and digits
    count as the same ("home at six" matches "home at 6", "four" matches "4:00")."""
    if re.search(r"(?<!\w)" + re.escape(_squash(phrase)) + r"(?!\w)", _squash(text), re.IGNORECASE):
        return True
    p, t = normalize_words(phrase), normalize_words(text)
    return bool(p) and any(t[i:i + len(p)] == p for i in range(len(t) - len(p) + 1))


def layout_problems(case: dict, output: str) -> list[str]:
    """The checks a case can ask for besides its words, each skipped when absent:
    `literal` (spelled exactly so), `either` (lists of which one has to be there), `digits` (these digits in a row, however grouped),
    `paragraphs` and `lines` (how many), and `field` "single-line" (one line, no final full stop)."""
    text = output.strip()
    problems = [f"literal {want}" for want in case.get("literal", []) if want not in text]
    if "digits" in case and case["digits"] not in re.sub(r"(?<=\d)[\s().-]+(?=\d)", "", text):
        problems.append(f"digits {case['digits']}")
    problems += [f"none of {ways}" for ways in case.get("either", []) if not any(has_phrase(text, w) or w in text for w in ways)]
    if "paragraphs" in case and len([p for p in re.split(r"\n\s*\n", text) if p.strip()]) != case["paragraphs"]:
        problems.append(f"not {case['paragraphs']} paragraphs")
    if "lines" in case and len([l for l in text.split("\n") if l.strip()]) != case["lines"]:
        problems.append(f"not {case['lines']} lines")
    if case.get("field") == "single-line" and ("\n" in text or text.endswith(".")):
        problems.append("not fit for one line")
    return problems


def score_cleanup(case: dict, output: str) -> dict:
    missing = [k for k in case["keep"] if not has_phrase(output, k)]
    present = [f for f in case["forbid"] if has_phrase(output, f)]
    layout = layout_problems(case, output)
    expected = case["expected"]
    return {
        "pass": not missing and not present and not layout,
        "exact": _squash(output) == _squash(expected),
        "cer": edit_distance(_squash(output), _squash(expected)) / max(1, len(_squash(expected))),
        "length_ratio": len(_squash(output)) / max(1, len(_squash(expected))),
        "missing": missing,
        "forbidden": present,
        "layout": layout,
    }


def percentile(values, p: float):
    if not values:
        return None
    ordered = sorted(values)
    return ordered[min(len(ordered) - 1, round(p / 100 * (len(ordered) - 1)))]


def median(values):
    return statistics.median(values) if values else None


def chrf(reference: str, output: str, n: int = 6, beta: float = 2.0) -> float:
    """Likeness of two texts from 0 to 100: shared runs of 1 to n characters, recall counted double (chrF2)."""
    a, b = "".join(reference.split()), "".join(output.split())
    precision = recall = 0.0
    orders = 0
    for k in range(1, n + 1):
        ra = Counter(a[i:i + k] for i in range(len(a) - k + 1))
        rb = Counter(b[i:i + k] for i in range(len(b) - k + 1))
        if not ra or not rb:
            continue
        same = sum((ra & rb).values())
        precision += same / sum(rb.values()); recall += same / sum(ra.values()); orders += 1
    if not orders or not precision or not recall:
        return 0.0
    precision /= orders; recall /= orders
    return 100 * (1 + beta ** 2) * precision * recall / (beta ** 2 * precision + recall)


def score_translation(case: dict, output: str) -> dict:
    """Passes with everything in `keep` there and no notes added; chrF says how close it is to one good translation."""
    lost = [k for k in case["keep"] if k not in output]
    longer = len(output) > 2.5 * max(len(case["expected"]), 12) or output.count("\n") > case["text"].count("\n")
    return {"pass": bool(output.strip()) and not lost and not longer, "lost": lost, "chrf": chrf(case["expected"], output)}


_ZH_DIGITS = {c: i for i, c in enumerate("零一二三四五六七八九")} | {"〇": 0, "两": 2}
_ZH_UNITS = {"十": 10, "百": 100, "千": 1000}
_ZH_LARGE = {"万": 10 ** 4, "亿": 10 ** 8}


def _zh_number(m: re.Match) -> str:
    """一九九零 -> 1990, 三百零五 -> 305, 十二 -> 12, 3万 -> 30000. A lone 十, 百 or 万 is a number too."""
    text = m.group()
    if not any(c in _ZH_UNITS or c in _ZH_LARGE for c in text):
        return "".join(c if c.isdigit() and c.isascii() else str(_ZH_DIGITS[c]) for c in text)
    total = section = number = 0
    digits = False
    for c in text:
        if c.isascii():
            number = number * 10 + int(c); digits = True
        elif c in _ZH_DIGITS:
            number = _ZH_DIGITS[c]; digits = True
        elif c in _ZH_UNITS:
            section += (number if digits else 1) * _ZH_UNITS[c]; number = 0; digits = False
        else:
            total = (total + section + number or 1) * _ZH_LARGE[c]; section = number = 0; digits = False
    return str(total + section + number)


def normalize_chinese(text: str) -> str:
    """Drops punctuation and spaces, lowercases, and writes every number in digits."""
    text = unicodedata.normalize("NFKC", text).lower()
    text = re.sub(r"(?<=\d),(?=\d{3})", "", text)
    text = re.sub(r"百分之([\d零〇一二两三四五六七八九十百]+)", r"\1%", text)
    text = re.sub(r"[\d零〇一二两三四五六七八九十百千万亿]+", _zh_number, text)
    return "".join(c for c in text if c.isalnum() or c == "%")


def cer_counts(reference: str, hypothesis: str) -> tuple[int, int]:
    """Returns (character edits, reference characters) for Chinese; sum these over a set before dividing."""
    ref, hyp = normalize_chinese(reference), normalize_chinese(hypothesis)
    return edit_distance(ref, hyp), len(ref)
