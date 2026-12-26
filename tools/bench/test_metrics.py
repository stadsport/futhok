import json
import pathlib
import unittest

import metrics as m

ROOT = pathlib.Path(__file__).resolve().parents[2]


class WerTest(unittest.TestCase):
    def test_identical(self):
        self.assertEqual(m.wer_counts("HELLO WORLD", "Hello, world!"), (0, 2))

    def test_substitution_insertion_deletion(self):
        self.assertEqual(m.wer_counts("a b c d", "a x c d e"), (2, 4))
        self.assertEqual(m.wer_counts("a b c", ""), (3, 3))

    def test_numbers_match_their_words(self):
        self.assertEqual(m.wer_counts("meet at four thirty", "Meet at 4 30"), (0, 4))
        self.assertEqual(m.number_words(123), "one hundred twenty three")
        self.assertEqual(m.number_words(2026), "two thousand twenty six")

    def test_years_and_ordinals(self):
        self.assertEqual(m.wer_counts("on august twenty seventh eighteen thirty seven", "On August 27th, 1837"), (0, 7))
        self.assertEqual(m.normalize_words("1905 2026 1st 22nd 40th"),
                         "nineteen oh five two thousand twenty six first twenty second fortieth".split())

    def test_apostrophes_kept(self):
        self.assertEqual(m.normalize_words("I'll be 'there'"), ["i'll", "be", "there"])


class CleanupScoreTest(unittest.TestCase):
    case = {"keep": ["four"], "forbid": ["three", "er"], "expected": "Let's meet at four o'clock."}

    def test_pass_and_exact(self):
        s = m.score_cleanup(self.case, "Let's meet at four o'clock.")
        self.assertTrue(s["pass"]); self.assertTrue(s["exact"]); self.assertEqual(s["cer"], 0)

    def test_forbidden_word_fails(self):
        s = m.score_cleanup(self.case, "Let's meet at three, no, four.")
        self.assertFalse(s["pass"]); self.assertEqual(s["forbidden"], ["three"])

    def test_whole_words_only(self):
        self.assertTrue(m.score_cleanup(self.case, "Order four.")["pass"])

    def test_missing_fact_fails(self):
        self.assertEqual(m.score_cleanup(self.case, "Let's meet.")["missing"], ["four"])

    def test_every_case_passes_on_its_own_expected_text(self):
        import bench
        for case in bench.cleanup_cases(bench.CASE_SETS).values():
            score = m.score_cleanup(case, case["expected"])
            self.assertTrue(score["pass"], (case["id"], score))

    def test_layout_checks(self):
        def ok(output, **asks):
            return not m.layout_problems(asks, output)
        self.assertTrue(ok("Hi.\n\nBye.", paragraphs=2)); self.assertFalse(ok("Hi. Bye.", paragraphs=2))
        self.assertTrue(ok("a\nb", lines=2)); self.assertFalse(ok("a b", lines=2))
        self.assertTrue(ok("Pizza near me", field="single-line")); self.assertTrue(ok("How tall?", field="single-line"))
        self.assertFalse(ok("Pizza near me.", field="single-line")); self.assertFalse(ok("Pizza\nnear me", field="single-line"))
        self.assertTrue(ok("On my way ❤️", either=[["heart emoji", "❤"]])); self.assertFalse(ok("On my way", either=[["heart emoji", "❤"]]))
        self.assertTrue(ok("Write to a@b.org.", literal=["a@b.org"])); self.assertFalse(ok("Write to A at b.org", literal=["a@b.org"]))
        self.assertTrue(ok("Call (555) 212-8449.", digits="5552128449")); self.assertFalse(ok("Call 555-212-844.", digits="5552128449"))


class NumberPhraseTest(unittest.TestCase):
    def test_digits_match_number_words(self):
        self.assertTrue(m.has_phrase("I'll be home at 6.", "home at six"))
        self.assertTrue(m.has_phrase("Let's meet at 4:00.", "four"))
        self.assertTrue(m.has_phrase("The demo moved to 4.", "four"))

    def test_different_numbers_still_differ(self):
        self.assertFalse(m.has_phrase("Let's meet at 4:00.", "three"))
        self.assertFalse(m.has_phrase("I'll be home at 7.", "home at six"))
        self.assertFalse(m.has_phrase("Order 14 boxes", "four"))

class Translation(unittest.TestCase):
    CASE = {"text": "Room 407", "expected": "Habitación 407", "keep": ["407"]}

    def test_likeness(self):
        self.assertAlmostEqual(100, m.chrf("¿Dónde nos vemos?", "¿Dónde nos vemos?"))
        self.assertEqual(0, m.chrf("你好", "abc"))
        self.assertGreater(m.chrf("nos vemos mañana", "nos vemos hoy"), m.chrf("nos vemos mañana", "hasta luego"))

    def test_kept_and_nothing_added(self):
        self.assertTrue(m.score_translation(self.CASE, "Habitación 407")["pass"])
        self.assertEqual(["407"], m.score_translation(self.CASE, "Habitación 470")["lost"])
        self.assertFalse(m.score_translation(self.CASE, "Habitación 407\n\nNota: también «cuarto».")["pass"])
        self.assertFalse(m.score_translation(self.CASE, "")["pass"])


if __name__ == "__main__":
    unittest.main()


class PromptSetsTest(unittest.TestCase):
    def test_batches_split_into_mine_and_mine_2(self):
        import tempfile
        import bench
        prompts = bench.my_prompts()
        self.assertEqual(len({p["id"] for p in prompts}), len(prompts), "ids are unique")
        with tempfile.TemporaryDirectory() as tmp:
            old, bench.LOCAL = bench.LOCAL, pathlib.Path(tmp)
            try:
                (bench.LOCAL / "recordings").mkdir()
                for p in prompts:
                    (bench.LOCAL / "recordings" / f"{p['id']}.wav").write_bytes(b"")
                first = [i["id"] for i in bench.stt_items(["mine"])]
                second = [i["id"] for i in bench.stt_items(["mine-2"])]
            finally:
                bench.LOCAL = old
        self.assertEqual(first, [f"mine/m{n:02d}" for n in range(1, 21)], "Phase 0's 20 stay as they were")
        self.assertEqual(second, [f"mine-2/m{n}" for n in range(21, 51)])


class TranslationPromptTest(unittest.TestCase):
    def test_it_is_what_the_app_asks(self):
        import re
        import bench
        source = (ROOT / "voice/src/main/kotlin/dev/flowtype/voice/Translator.kt").read_text()
        app = re.search(r'return "(Translate this message.*?)" \+', source).group(1).encode().decode("unicode_escape")
        asked = bench.translation_prompt({"from": "en", "to": "fr", "text": "Hi"})
        self.assertEqual(asked, app.replace("$source", "English").replace("$target", "French") + "Hi")

    def test_harder_cases_are_whole(self):
        import bench
        lines = (ROOT / "eval/translation/hard.jsonl").read_text().splitlines()
        cases = bench.translation_cases("hard")
        self.assertEqual(len(lines), len(cases), "ids are unique")
        self.assertEqual({"tune", "held"}, {c["set"] for c in cases.values()})
        self.assertFalse(cases.keys() & bench.translation_cases().keys())


class ChineseTest(unittest.TestCase):
    def test_numbers_count_the_same_either_way(self):
        for spoken, digits in [("一九九零年", "1990年"), ("三百零五", "305"), ("十二个", "12个"), ("两万三千", "23000"),
                               ("3万", "30000"), ("百分之二十", "20%"), ("一亿", "100000000"), ("1,200人", "1200人"), ("万一", "10001")]:
            self.assertEqual(m.normalize_chinese(digits), m.normalize_chinese(spoken), spoken)

    def test_punctuation_and_spaces_do_not_count(self):
        self.assertEqual((0, 6), m.cer_counts("你好，世界OK。", "你好世界 ok"))

    def test_a_wrong_character_counts_once(self):
        self.assertEqual((1, 4), m.cer_counts("今天下雨", "今天下鱼"))
