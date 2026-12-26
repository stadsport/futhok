import json
import random
import unittest

import tap_replay as t

ROWS = ["qwertyuiop", "asdfghjkl", "zxcvbnm"]
SENTENCES = ["the quick brown fox jumps over the lazy dog", "pack my box with five dozen jugs"] * 15


def board(width=1000, height=640):
    keys = [[ord(c), int((i + (0, .5, 1.5)[r]) * 100), r * 160, 100, 160] for r, row in enumerate(ROWS) for i, c in enumerate(row)]
    return dict(width=width, height=height, keys=keys + [[32, 300, 480, 400, 160], [t.DELETE, 850, 320, 150, 160]])


def typed(offset, spread, seed=1):
    """Sentences by a finger that lands [offset] from each key's middle, give or take [spread]."""
    rng, records = random.Random(seed), []
    for i, sentence in enumerate(SENTENCES):
        b, taps = board(), []
        keys = {k[0]: k for k in b["keys"]}
        for n, c in enumerate(sentence):
            _, x, y, w, h = keys[ord(c)]
            px = x + w * (.5 + offset[0] + rng.gauss(0, spread)); py = y + h * (.5 + offset[1] + rng.gauss(0, spread))
            taps.append([t.hit(px, py, b["keys"]), px, py, n * 200])
        records.append(dict(b, index=i, round=0, screen="cover", taps=taps))
    return records


class TapReplayTest(unittest.TestCase):
    def test_a_finger_that_lands_off_centre_misses_fewer_keys(self):
        r = t.replay(typed((.22, .1), .22), SENTENCES)
        self.assertGreater(r["before"], 50)
        self.assertLess(r["after"], .75 * r["before"])
        ox, oy = r["model"].at(450, 200, board())
        self.assertAlmostEqual(ox, .22, delta=.06)
        self.assertAlmostEqual(oy, .1, delta=.06)

    def test_a_centred_finger_is_left_alone(self):
        r = t.replay(typed((0, 0), .22), SENTENCES)
        self.assertLessEqual(r["after"], 1.06 * r["before"])

    def test_other_keys_are_never_touched(self):
        b, model = board(), t.Offsets()
        for _ in range(300):
            model.learn(450, 400, 0, .45, b)
        self.assertEqual(t.hit_shifted(450, 500, b, model), t.SPACE)
        self.assertEqual(t.hit_shifted(450, 330, b, model), ord("f"))
        self.assertEqual(t.hit_shifted(860, 330, b, model), t.DELETE)

    def test_it_also_learns_without_knowing_the_sentence(self):
        r = t.replay(typed((.22, .1), .22), SENTENCES, everyday=True)
        self.assertLess(r["after"], .85 * r["before"])

    def test_one_side_can_differ_from_the_other(self):
        model, b = t.Offsets(), board()
        for _ in range(200):
            model.learn(100, 200, .2, 0, b)
            model.learn(900, 200, -.2, 0, b)
        self.assertGreater(model.at(100, 200, b)[0], .1)
        self.assertLess(model.at(900, 200, b)[0], -.1)

    def test_typing_is_lined_up_with_the_sentence(self):
        tap = lambda c: [ord(c), 1, 1, 0]
        pairs = t.meant([tap(c) for c in "teh"] + [[t.DELETE, 1, 1, 0]] * 2 + [tap(c) for c in "hx"], "the")
        self.assertEqual([(chr(a[0]), chr(b)) for a, b in pairs], [("t", "t"), ("h", "h"), ("x", "e")])
        pairs = t.meant([tap(c) for c in "ct sat"], "cat sat")
        self.assertTrue(all(a[0] == b for a, b in pairs))
        self.assertEqual(len(pairs), 6)

    def test_a_retyped_sentence_replaces_the_first_try(self):
        a, b = typed((0, 0), .1)[:2]
        lines = [json.dumps(a), json.dumps(dict(a, taps=[])), "{broken", json.dumps(b), json.dumps(dict(b, screen="main"))]
        got = t.load(lines, SENTENCES)
        self.assertEqual([len(got["cover"]), len(got["main"])], [2, 1])
        self.assertEqual(got["cover"][0]["taps"], [])


if __name__ == "__main__":
    unittest.main()


class TapWordsTest(unittest.TestCase):
    def test_words_as_the_engine_gets_them(self):
        import tap_words
        records = typed((0, 0), 0.01)[:2]
        lines, skipped = tap_words.word_lines(records, SENTENCES, raw=True)
        first = lines[0].split("\t")
        self.assertEqual(["W", "", "the", "the"], first[:4])
        self.assertEqual(3, len(first[4].split(",")))
        self.assertEqual(["W", "the", "quick", "quick"], lines[1].split("\t")[:4])
        self.assertEqual(0, skipped)
        self.assertTrue(tap_words.layout_line("cover", records[0]).startswith("L\tcover\t1000\t640\t100\t160\t113,0,0,100,160;"))

    def test_a_sentence_with_a_tap_missing_is_left_out(self):
        import tap_words
        records = typed((0, 0), 0.01)[:1]
        del records[0]["taps"][1]
        lines, skipped = tap_words.word_lines(records, SENTENCES, raw=True)
        self.assertEqual([], lines)
        self.assertEqual(len(SENTENCES[0].split(" ")), skipped)

    def test_the_learned_shift_moves_what_the_engine_sees(self):
        import tap_words
        records = typed((0.45, 0), 0.1)
        raw, _ = tap_words.word_lines(records, SENTENCES, raw=True)
        moved, _ = tap_words.word_lines(records, SENTENCES)
        wrong = lambda lines: sum(l.split("\t")[2] != l.split("\t")[3] for l in lines[-60:])
        self.assertLess(wrong(moved), wrong(raw))
