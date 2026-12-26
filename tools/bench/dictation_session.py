#!/usr/bin/env python3
"""Plays minutes of dictation, with cleanup, into the installed debug build of FlowType and measures
memory, heat, battery and cleanup times (docs/BENCHMARKS.md). Meanwhile it looks for leaks: words of
the clips in the phone's log, files FlowType wrote, and internet sockets (docs/GUARDRAILS.md).

    python3 tools/bench/dictation_session.py CLIPS_DIR [--seconds 600] [--texts prompts.json] [--serial S]
    python3 tools/bench/dictation_session.py CLIPS_DIR --pauses 0,5,180,600

With --pauses it plays one clip after each pause in seconds instead, to see what a dictation gets
after the models were freed (docs/phases/phase-11.md), and prints a line for each.

CLIPS_DIR has 16 kHz, 16-bit mono .pcm files. The phone must be unlocked, off the charger and not in
use; the script opens FlowType's Dictation check screen and goes home at the end. It never prints or
saves words, only counts. Standard library only.
"""
import argparse
import json
import pathlib
import re
import statistics
import subprocess
import sys
import threading
import time

import bench

APP = "dev.flowtype.app"
SCREEN = f"{APP}/dev.flowtype.app.DictationCheckActivity"
TIMES = "dictation-times.jsonl"
CONTROL = "flowtype-control"
PAUSE_S = 4  # between two clips: the final text, its cleanup and the check screen's own pause
FOLDERS = [f"/data/data/{APP}", f"/data/user_de/0/{APP}", f"/sdcard/Android/data/{APP}"]


# ---------- pure parts, tested in test_dictation_session.py ----------

def plan(sizes, seconds):
    """Clip names that fill [seconds], repeating; [sizes] has each clip's bytes."""
    names, total = [], 0.0
    while sizes and total < seconds:
        name = sorted(sizes)[len(names) % len(sizes)]
        names.append(name)
        total += sizes[name] / 32000 + PAUSE_S
    return names


def after_pauses(sizes, pauses):
    """One clip for each pause, shortest first and repeating."""
    order = sorted(sizes, key=lambda name: (sizes[name], name))
    return [order[i % len(order)] for i in range(len(pauses))] if order else []


def pause_line(pause, row):
    """What one dictation after a pause got, without its words."""
    facts = ""
    if "cold" in row:
        facts = (f", model {'cold' if row['cold'] else 'loaded'}, waited {row['loadWaitMs']} ms for it,"
                 f" {row['ahead']} of {row['pieces']} pieces ahead" + (f", refused: {row['refused'].lower()}" if row["refused"] != "NOTHING" else ""))
    return (f"after {pause:>4} s: {row['clipMs'] / 1000:.1f} s of speech, {row['words']} words, raw text after {row['finalMs'] / 1000:.2f} s,"
            f" {row['outcome']} after {row['cleanMs'] / 1000:.2f} s{facts}")


def phrases(texts, length=4):
    """Every run of [length] words with a long word in it. With three, other apps' log lines matched by
    chance ("going to the application")."""
    out = set()
    for text in texts:
        words = re.findall(r"[a-z']+", text.lower())
        for i in range(len(words) - length + 1):
            run = words[i:i + length]
            if max(map(len, run)) >= 5:
                out.add(" ".join(run))
    return out


def leaks(text, wanted, length=4):
    """How many of the [wanted] phrases are in [text]."""
    words = re.findall(r"[a-z']+", text.lower())
    return len({" ".join(words[i:i + length]) for i in range(len(words) - length + 1)} & wanted)


def field(text, name):
    found = re.search(rf"{name}:\s*(\d+)", text)
    return int(found[1]) if found else None


def percentile(values, share):
    values = sorted(values)
    return values[min(len(values) - 1, round(share * (len(values) - 1)))]


def halves(rows):
    """Median time to clean text, in seconds, in the first and second half of the session."""
    times = [r["cleanMs"] / 1000 for r in rows]
    middle = len(times) // 2
    return (statistics.median(times[:middle]), statistics.median(times[middle:])) if middle else (None, None)


# ---------- phone ----------

class Phone:
    def __init__(self, serial):
        self.serial = serial

    def sh(self, *command):
        return bench.adb("-s", self.serial, "shell", *command, check=False).replace("\r", "")

    def app(self, command):
        return self.sh(f"run-as {APP} sh -c '{command}'")

    def pids(self):
        out = {}
        for line in self.sh("ps", "-A", "-o", "PID,NAME").splitlines():
            part = line.split()
            if len(part) == 2 and (part[1] == APP or part[1].startswith(APP + ":")):
                out[part[1].removeprefix(APP) or "keyboard"] = part[0]
        return out

    def sample(self, graphics):
        battery = self.sh("dumpsys", "battery")
        out = {"at": time.time(), "temp": field(battery, "temperature") / 10, "level": field(battery, "level"),
               "charge": field(battery, "Charge counter"), "thermal": bench.thermal_status(self.serial),
               "available": field(self.sh("cat", "/proc/meminfo"), "MemAvailable") // 1024}
        for name, pid in self.pids().items():
            status = self.app(f"cat /proc/{pid}/status")
            if name in ("keyboard", ":voice") and field(status, "VmRSS"):
                out[name] = field(status, "VmRSS") // 1024
                if graphics and name == ":voice":
                    info = self.sh("dumpsys", "meminfo", pid)
                    out["graphics"] = (field(info, "Graphics") or 0) // 1024
        return out

    def push(self, local, name):
        with local.open("rb") as f:
            subprocess.run([bench.ADB, "-s", self.serial, "exec-in", "run-as", APP, "sh", "-c", f"cat > files/{name}"], stdin=f, check=True)

    def changed(self):
        """Files FlowType changed since the marker."""
        out = []
        for folder in FOLDERS:
            out += self.app(f"find {folder} -type f -newer {FOLDERS[0]}/files/session-marker 2>/dev/null").split("\n")
        return [f for f in out if f.strip()]


class Log(threading.Thread):
    """Counts phrases in the phone's log as it is written; keeps only which program wrote them."""
    def __init__(self, serial, wanted):
        super().__init__(daemon=True)
        self.wanted, self.found, self.lines = wanted, {}, 0
        self.process = subprocess.Popen([bench.ADB, "-s", serial, "logcat", "-b", "main,system,crash,events", "-v", "tag", "-T", "1"],
                                        stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True, errors="replace")

    def run(self):
        for line in self.process.stdout:
            self.lines += 1
            if leaks(line, self.wanted):
                # Android also logs the adb command that writes the control phrase.
                tag = CONTROL if CONTROL in line else line.split(":")[0].strip()[:40]
                self.found[tag] = self.found.get(tag, 0) + 1


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("clips", type=pathlib.Path)
    parser.add_argument("--seconds", type=int, default=600)
    parser.add_argument("--texts", type=pathlib.Path, default=bench.ROOT / "eval/stt/assets/my_prompts.json")
    parser.add_argument("--serial")
    parser.add_argument("--pauses", type=lambda text: [int(p) for p in text.split(",")], help="seconds before each clip, such as 0,5,180,600")
    args = parser.parse_args()
    phone = Phone(bench.pick_device(args.serial))
    if not bench.phone_ready(phone.serial):
        sys.exit("Unlock the phone first.")
    if re.search(r"powered: true", phone.sh("dumpsys", "battery")):
        sys.exit("Take the phone off the charger first.")
    clips = {f.name: f for f in args.clips.glob("*.pcm")}
    sizes = {n: f.stat().st_size for n, f in clips.items()}
    names = after_pauses(sizes, args.pauses) if args.pauses else plan(sizes, args.seconds)
    seconds = sum(args.pauses) + 20 * len(names) if args.pauses else args.seconds
    wanted = phrases(p["text"] for p in json.loads(args.texts.read_text()))
    if not names or not wanted:
        sys.exit("No clips or no texts.")

    phone.app(f"rm -f files/{TIMES}")
    for name, local in clips.items():
        phone.push(local, name)
    problems = []
    log = Log(phone.serial, wanted)
    log.start()
    started = float(phone.sh("date", "+%s.%N").strip())
    # The log watcher has to find a phrase that is really there, or its silence means nothing.
    control = sorted(wanted)[0]
    phone.sh(f"log -t {CONTROL} \"{control}\"")
    time.sleep(2)
    phone.app("touch files/session-marker")
    samples = [phone.sample(True)]
    phone.sh("am", "start", "-W", "-f", "0x10008000", "-n", SCREEN, "--es", "clips", ",".join(names),
             *(["--es", "pauses", ",".join(map(str, args.pauses))] if args.pauses else []))
    rows, network, last, until = [], None, 0.0, time.time() + seconds * 1.5 + 60
    try:
        while len(rows) < len(names) and time.time() < until:
            time.sleep(8)
            if "DictationCheckActivity" not in phone.sh("dumpsys activity activities | grep -m1 topResumedActivity"):
                problems.append("another app came to the front, so the session was cut short")
                break
            graphics = time.time() - last > 45
            last = time.time() if graphics else last
            samples.append(phone.sample(graphics))
            rows = [json.loads(line) for line in phone.app(f"cat files/{TIMES} 2>/dev/null").splitlines()]
            if network is None and len(rows) >= 2:
                check = subprocess.run([str(bench.ROOT / "tools/privacy/check-network.sh"), APP], capture_output=True, text=True,
                                       env={**__import__("os").environ, "ANDROID_SERIAL": phone.serial})
                network = check.returncode == 0
                print(check.stdout, end="")
        changed = phone.changed()
        if not any(f.endswith(TIMES) for f in changed):
            problems.append("the search for changed files missed the one the check screen writes")
        changed = [f for f in changed if pathlib.PurePath(f).name not in {TIMES, "session-marker"}]
        with_words = 0
        for f in changed:
            with_words += bool(leaks(phone.app(f"cat {f}"), wanted))
    finally:
        log.process.terminate()
        for name in [*clips, TIMES, "session-marker"]:
            phone.app(f"rm -f files/{name}")
        phone.sh("input", "keyevent", "KEYCODE_HOME")

    if not log.found.pop(CONTROL, None):
        problems.append("the log watcher missed its control phrase")
    if log.found:
        problems.append(f"dictated words in the log, from: {log.found}")
    if with_words:
        problems.append(f"dictated words in {with_words} files")
    if network is not True:
        problems.append("the network check failed or did not run")
    if len(rows) < len(names):
        problems.append(f"only {len(rows)} of {len(names)} dictations finished")
    minutes = (samples[-1]["at"] - samples[0]["at"]) / 60
    peak = lambda key: max((s[key] for s in samples if key in s), default=None)
    print(f"{len(rows)} dictations, {sum(r['words'] for r in rows)} words, {minutes:.1f} min")
    for pause, row in zip(args.pauses or [], rows):
        print(pause_line(pause, row))
    if rows:
        times = [r["cleanMs"] / 1000 for r in rows]
        first, second = halves(rows)
        print(f"clean text: median {statistics.median(times):.2f} s, 90th percentile {percentile(times, .9):.2f} s"
              + (f"; first half {first:.2f} s, second half {second:.2f} s" if first else ""))
        print("outcomes:", {o: sum(r["outcome"] == o for r in rows) for o in sorted({r["outcome"] for r in rows})})
    print(f"battery: {(samples[0]['charge'] - samples[-1]['charge']) / 1000:.0f} mAh, level {samples[0]['level']} to {samples[-1]['level']}%")
    print(f"heat: {samples[0]['temp']} to {samples[-1]['temp']} °C, highest {peak('temp')}; thermal status {samples[0]['thermal']}, highest {peak('thermal')}")
    print(f"memory, highest: keyboard {peak('keyboard')} MB, :voice {peak(':voice')} MB resident, {peak('graphics')} MB graphics;"
          f" available on the phone {samples[0]['available']} MB before, lowest {min(s['available'] for s in samples)}")
    print("apps Android closed:", [k["process"] for k in bench.kills_since(phone.serial, started)] or "none")
    print(f"log: {log.lines} lines read; files FlowType changed: {[f.replace(FOLDERS[0], '') for f in changed] or 'none'}")
    print("\n".join("PROBLEM " + p for p in problems) or "ok   no dictated words in the log or files")
    return bool(problems)


if __name__ == "__main__":
    sys.exit(main())
