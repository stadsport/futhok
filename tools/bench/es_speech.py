"""Spanish clips for the speech benchmark: FLEURS's Latin American Spanish dev set in eval-local/fleurs-es
(docs/BENCHMARKS.md). Sentences with digits are left out, since "400" and "cuatrocientos" are both right."""
import csv
import pathlib
import random
import re
import subprocess
import unicodedata

ROOT = pathlib.Path(__file__).resolve().parents[2]
FLEURS = ROOT / "eval-local/fleurs-es"
RATE = 16_000


def clips(count, seed=1, folder=FLEURS):
    """[count] different sentences with one speaker each, always the same ones."""
    by_sentence = {}
    with open(folder / "dev.tsv", encoding="utf-8") as file:
        for row in csv.reader(file, delimiter="\t", quoting=csv.QUOTE_NONE):
            if not re.search(r"\d", row[2]):
                by_sentence.setdefault(row[0], []).append(row)
    pick = random.Random(seed)
    chosen = pick.sample(sorted(by_sentence), min(count, len(by_sentence)))
    rows = [pick.choice(sorted(by_sentence[s])) for s in chosen]
    return [{"file": str(folder / "audio/dev" / r[1]), "text": r[2], "seconds": int(r[5]) / RATE} for r in rows]


def sixteen_bit(file):
    """FLEURS has 32-bit float samples; the phone needs 16-bit ones."""
    made = FLEURS / "16bit" / pathlib.Path(file).name
    if not made.exists():
        made.parent.mkdir(exist_ok=True)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", file, "-c:a", "pcm_s16le", "-bitexact", made], check=True)
    return made


def words(text, accents=True):
    """Lowercase words without punctuation; with accents=False, also without accents, ñ kept."""
    text = unicodedata.normalize("NFC", text).lower().replace("-", " ")
    if not accents:
        text = text.translate(str.maketrans("áéíóúü", "aeiouu"))
    return re.sub(r"[^\w\s]", " ", text).split()


def distance(a, b):
    row = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        last, row[0] = row[0], i
        for j, y in enumerate(b, 1):
            last, row[j] = row[j], min(row[j] + 1, row[j - 1] + 1, last + (x != y))
    return row[-1]


def counts(reference, heard, accents=True):
    """(word edits, reference words)."""
    ref = words(reference, accents)
    return distance(ref, words(heard, accents)), len(ref)
