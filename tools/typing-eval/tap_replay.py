#!/usr/bin/env python3
"""Replays taps from the typing practice screen (docs/TYPING_EVAL.md, "Real taps") to see how many
missed keys tap targets that follow the finger would fix. Standard library only.

    tap_replay.py RECORDINGS SENTENCES

Every sentence is judged with what was learned from the ones before it, never from itself, as it
would be while typing. Only average offsets are learned, never which words were typed.
"""
import json
import math
import sys

DELETE = -5
SPACE = 32


class Offsets:
    """Where fingers land compared with the middle of the key they meant, as shares of a key's size.

    One average for the whole keyboard, and one for each part of it (row and column zone) that says
    how that part differs. Both start as if [weight] taps had landed dead centre, so little evidence
    moves them little; older taps fade, with a memory of [memory] taps.
    """
    def __init__(self, weight=40, zone_weight=25, memory=1500, zones=4, most=0.5):
        self.weight, self.zone_weight, self.memory, self.zones, self.most = weight, zone_weight, memory, zones, most
        self.all = [0.0, 0.0, 0.0]
        self.parts = {}

    def _part(self, x, y, board):
        row = min(3, max(0, int(4 * y / board["height"])))
        return row, min(self.zones - 1, max(0, int(self.zones * x / board["width"])))

    def _mean(self, sums, weight):
        return sums[0] / (sums[2] + weight), sums[1] / (sums[2] + weight)

    def at(self, x, y, board):
        gx, gy = self._mean(self.all, self.weight)
        px, py = self._mean(self.parts.get(self._part(x, y, board), (0, 0, 0)), self.zone_weight)
        clip = lambda v: max(-self.most, min(self.most, v))
        return clip(gx + px), clip(gy + py)

    def learn(self, x, y, dx, dy, board):
        gx, gy = self._mean(self.all, self.weight)
        part = self.parts.setdefault(self._part(x, y, board), [0.0, 0.0, 0.0])
        for sums, ox, oy in ((self.all, dx, dy), (part, dx - gx, dy - gy)):
            fade = 1 - 1 / self.memory
            sums[0], sums[1], sums[2] = sums[0] * fade + ox, sums[1] * fade + oy, sums[2] * fade + 1


def hit(x, y, keys):
    """The key a tap at (x, y) hits, as on the phone: each key also has half the gap at its sides and
    all of the gap below it (LatinIME's Key hit box). Elsewhere, as in the middle of the split
    keyboard, the nearest one."""
    tops = sorted({k[2] for k in keys})
    row = min(b - a for a, b in zip(tops, tops[1:]))
    side = min((b[1] - a[1] - a[3] for a in keys for b in keys if a[2] == b[2] and b[1] >= a[1] + a[3]), default=0)

    def away(k):
        _, kx, ky, w, h = k
        left, right, bottom = kx - side / 2, kx + w + side / 2, ky + max(h, row)
        return max(left - x, 0, x - right) ** 2 + max(ky - y, 0, y - bottom) ** 2
    return min(keys, key=lambda k: (away(k), abs(k[1] + k[3] / 2 - x)))[0]


def meant(taps, sentence):
    """Pairs of (tap, the key meant), by lining up what was typed with the sentence. Taps without a
    clear partner are left out."""
    typed = []
    for tap in taps:
        if tap[0] == DELETE:
            if typed:
                typed.pop()
        elif tap[1] >= 0:
            typed.append(tap)
    want = [ord(c) for c in sentence]
    cost = [[0] * (len(want) + 1) for _ in range(len(typed) + 1)]
    for i in range(len(typed) + 1):
        for j in range(len(want) + 1):
            if i == 0 or j == 0:
                cost[i][j] = i + j
            else:
                cost[i][j] = min(cost[i - 1][j - 1] + (typed[i - 1][0] != want[j - 1]), cost[i - 1][j] + 1, cost[i][j - 1] + 1)
    pairs, i, j = [], len(typed), len(want)
    while i and j:
        if cost[i][j] == cost[i - 1][j - 1] + (typed[i - 1][0] != want[j - 1]):
            pairs.append((typed[i - 1], want[j - 1]))
            i, j = i - 1, j - 1
        elif cost[i][j] == cost[i - 1][j] + 1:
            i -= 1
        else:
            j -= 1
    return pairs[::-1]


def samples(record, sentence):
    """The usable taps of a sentence: (x, y, key meant, offset from its middle in key sizes)."""
    out = []
    for (code, x, y, _), want in meant(record["taps"], sentence):
        # The split keyboard has some letters on both halves.
        key = min((k for k in record["keys"] if k[0] == want), key=lambda k: abs(k[1] + k[3] / 2 - x), default=None)
        if key is None or want == SPACE:
            continue
        dx, dy = (x - key[1] - key[3] / 2) / key[3], (y - key[2] - key[4] / 2) / key[4]
        # Further than a neighbouring key: another word or a slip, not an offset.
        if abs(dx) < 1.6 and abs(dy) < 1.2:
            out.append((x, y, want, dx, dy))
    return out


LETTERS = range(ord("a"), ord("z") + 1)


def hit_shifted(x, y, record, model):
    """The key with the learned shift. Only between letters: a tap on the spacebar, Shift or any other
    key stays there, and no letter turns into one of those."""
    keys = record["keys"]
    plain = hit(x, y, keys)
    if plain not in LETTERS:
        return plain
    _, _, _, w, h = next(k for k in keys if k[0] == plain)
    ox, oy = model.at(x, y, record)
    moved = hit(x - ox * w, y - oy * h, keys)
    return moved if moved in LETTERS else plain


def words(pairs):
    """The pairs of each word, cut at the spaces that were meant."""
    out = [[]]
    for tap, want in pairs:
        if want == SPACE:
            out.append([])
        else:
            out[-1].append((tap, want))
    return [w for w in out if w]


def replay(records, sentences, make=Offsets, everyday=False):
    """Counts missed keys as typed and with the offsets learned so far. [everyday]: learns only from
    words with at most one wrong letter, as the keyboard only knows what was meant from words that
    were right or that it could correct."""
    model, result = make(), dict(taps=0, before=0, after=0, fixed=0, broken=0, half=[0, 0], space=[0, 0])
    total = sum(len(samples(r, sentences[r["index"]])) for r in records)
    for record in records:
        sentence, learn = sentences[record["index"]], []
        for tap, want in meant(record["taps"], sentence):
            if want == SPACE:
                result["space"][0] += hit(tap[1], tap[2], record["keys"]) != SPACE
                result["space"][1] += hit_shifted(tap[1], tap[2], record, model) != SPACE
        for x, y, want, dx, dy in samples(record, sentence):
            was, now = hit(x, y, record["keys"]) == want, hit_shifted(x, y, record, model) == want
            late = result["taps"] >= total / 2
            result["taps"] += 1
            result["before"] += not was
            result["after"] += not now
            result["fixed"] += now and not was
            result["broken"] += was and not now
            if late:
                result["half"][0] += not was
                result["half"][1] += not now
            learn.append((x, y, dx, dy))
        if everyday:
            sure = {(tap[1], tap[2]) for word in words(meant(record["taps"], sentence))
                    if sum(hit_shifted(tap[1], tap[2], record, model) != want for tap, want in word) <= 1 for tap, _ in word}
            learn = [l for l in learn if (l[0], l[1]) in sure]
        for x, y, dx, dy in learn:
            model.learn(x, y, dx, dy, record)
    result["model"] = model
    return result


def load(lines, sentences):
    """Recordings by screen; a sentence typed again in the same round replaces the first try."""
    screens = {}
    for line in lines:
        try:
            r = json.loads(line)
        except ValueError:
            continue
        if 0 <= r.get("index", -1) < len(sentences):
            screens.setdefault(r["screen"], {})[(r["round"], r["index"])] = r
    return {s: [rs[k] for k in sorted(rs)] for s, rs in screens.items()}


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    sentences = [l.strip() for l in open(sys.argv[2], encoding="utf-8") if l.strip()]
    for screen, records in load(open(sys.argv[1], encoding="utf-8"), sentences).items():
        found = [s for r in records for s in samples(r, sentences[r["index"]])]
        if not found:
            continue
        n = len(found)
        mx, my = sum(s[3] for s in found) / n, sum(s[4] for s in found) / n
        sx, sy = (math.sqrt(sum((s[i] - m) ** 2 for s in found) / n) for i, m in ((3, mx), (4, my)))
        minutes = sum((r["taps"][-1][3] - r["taps"][0][3]) / 60000 for r in records if len(r["taps"]) > 1)
        for name, everyday in (("knowing the sentence", False), ("as in everyday typing", True)):
            r = replay(records, sentences, everyday=everyday)
            print(f"  {name}: missed keys {r['before']} ({r['before'] / n:.1%}) -> {r['after']} ({r['after'] / n:.1%});"
                  f" fixed {r['fixed']}, broke {r['broken']}; second half {r['half'][0]} -> {r['half'][1]};"
                  f" spacebar missed {r['space'][0]} -> {r['space'][1]}")


if __name__ == "__main__":
    main()
