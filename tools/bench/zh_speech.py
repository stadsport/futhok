#!/usr/bin/env python3
"""Chinese speech-to-text on this computer, to compare models before trying one on a phone (docs/BENCHMARKS.md).

Needs `litert-lm-api` and `opencc-python-reimplemented` from PyPI and FLEURS's Mandarin dev set in eval-local/fleurs-zh. Transcripts go to
eval-local/runs/, one JSON line per clip."""
import argparse
import csv
import json
import pathlib
import random
import re
import subprocess
import sys
import time

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import metrics

ROOT = pathlib.Path(__file__).resolve().parents[2]
FLEURS = ROOT / "eval-local/fleurs-zh"
RATE = 16_000
PROMPTS = {
    # The model's own instruction is in its file.
    "none": "",
    "short": "请把这段普通话录音逐字写成简体中文，只输出文字。",
    # As Google's Gemma documentation words it, for Chinese.
    "gemma": "Transcribe the following speech segment in Chinese into Chinese text.\n\nFollow these specific instructions "
             "for formatting the answer:\n* Only output the transcription, with no newlines.\n* When transcribing numbers, "
             "write the digits, i.e. write 1.7 and not one point seven, and write 3 instead of three.",
}


def clips(count, seed=1):
    """[count] different sentences with one speaker each, always the same ones."""
    by_sentence = {}
    with open(FLEURS / "dev.tsv", encoding="utf-8") as file:
        for row in csv.reader(file, delimiter="\t", quoting=csv.QUOTE_NONE):
            by_sentence.setdefault(row[0], []).append(row)
    pick = random.Random(seed)
    chosen = pick.sample(sorted(by_sentence), min(count, len(by_sentence)))
    rows = [pick.choice(sorted(by_sentence[s])) for s in chosen]
    return [{"file": str(FLEURS / "audio/dev" / r[1]), "text": r[2], "seconds": int(r[5]) / RATE} for r in rows]


def to_simplified(text):
    """Script is reported on its own, so it doesn't count as a mistake. Needs `opencc-python-reimplemented`."""
    import opencc
    return opencc.OpenCC("t2s").convert(text)


def counts(row):
    """Some references add a name in Latin letters in brackets, which few speakers read out: either way is right."""
    heard = to_simplified(row["heard"])
    texts = {row["text"], re.sub(r"\s*[(（][A-Za-z .'-]+[)）]", "", row["text"])}
    return min((metrics.cer_counts(t, heard) for t in texts), key=lambda c: c[0] / c[1])


def sixteen_bit(file):
    """FLEURS has 32-bit float samples; the noise and the phone need 16-bit ones."""
    made = FLEURS / "16bit" / pathlib.Path(file).name
    if not made.exists():
        made.parent.mkdir(exist_ok=True)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", file, "-c:a", "pcm_s16le", "-bitexact", made], check=True)
    return made


def noisy(file):
    import bench
    made = FLEURS / "noisy" / pathlib.Path(file).name
    if not made.exists():
        made.parent.mkdir(exist_ok=True)
        bench.add_pink_noise(sixteen_bit(file), made, 10, seed=int(made.stem) % 2 ** 32)
    return str(made)


def report(rows):
    each = [counts(r) for r in rows]
    edits, words = sum(e for e, _ in each), sum(n for _, n in each)
    exact = sum(e == 0 for e, _ in each)
    traditional = sum(to_simplified(r["heard"]) != r["heard"] for r in rows)
    print(f"{len(rows)} clips, {sum(r['seconds'] for r in rows):.0f} s of speech: {100 * edits / words:.1f}% of {words} characters wrong, "
          f"{exact} clips without a mistake, {sum(r['took'] for r in rows) / sum(r['seconds'] for r in rows):.2f} s of work per second of speech, "
          f"Traditional characters in {traditional}")


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("name", help="of the run, or of a finished one with --score")
    p.add_argument("--model")
    p.add_argument("--prompt", choices=PROMPTS, default="none")
    p.add_argument("--threads", type=int, default=6)
    p.add_argument("--limit", type=int, default=60)
    p.add_argument("--noise", action="store_true", help="add the benchmarks' pink noise, at 10 dB")
    p.add_argument("--score", action="store_true", help="only score again")
    args = p.parse_args()
    if not re.fullmatch(r"[\w.-]+", args.name):
        p.error("letters, digits, dots and dashes only")
    out = ROOT / "eval-local/runs" / f"zh-{args.name}.jsonl"
    if not args.score:
        import litert_lm as lm
        lm.set_min_log_severity(lm.LogSeverity.ERROR)
        cpu = lm.Backend.CPU(thread_count=args.threads)
        with lm.Engine(args.model, backend=cpu, audio_backend=cpu, max_num_tokens=2048) as engine, open(out, "w", encoding="utf-8") as file:
            for clip in clips(args.limit):
                began = time.monotonic()
                parts = [lm.Content.AudioFile(noisy(clip["file"]) if args.noise else clip["file"])]
                if PROMPTS[args.prompt]:
                    parts.append(lm.Content.Text(PROMPTS[args.prompt]))
                with engine.create_conversation(sampler_config=lm.SamplerConfig(top_k=1, top_p=1.0, temperature=0.0), max_output_tokens=256) as talk:
                    reply = talk.send_message(lm.Message.user(lm.Contents.of(parts)))
                heard = reply if isinstance(reply, str) else "".join(c.get("text", "") for c in reply["content"])
                print(json.dumps(clip | {"heard": heard.strip(), "took": time.monotonic() - began}, ensure_ascii=False), file=file, flush=True)
    report([json.loads(line) for line in out.read_text(encoding="utf-8").splitlines()])


if __name__ == "__main__":
    main()
