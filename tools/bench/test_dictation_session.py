import unittest

import dictation_session as d


class DictationSessionTest(unittest.TestCase):
    def test_clips_repeat_until_the_time_is_filled(self):
        self.assertEqual(["a", "b", "a"], d.plan({"b": 320000, "a": 320000}, 40))
        self.assertEqual([], d.plan({}, 40))

    def test_dictated_words_are_found_however_they_are_written(self):
        wanted = d.phrases(["Please move the meeting to Thursday."])
        self.assertEqual(1, d.leaks('I/Lm: text="Move the MEETING to" n=4', wanted))
        self.assertEqual(3, d.leaks("<dictation>please, move the meeting to thursday</dictation>", wanted))

    def test_ordinary_log_lines_are_not(self):
        wanted = d.phrases(["Please move the meeting to Thursday.", "We are going to the harbour."])
        self.assertEqual(0, d.leaks("ActivityManager: moved the task to the front at the user's request", wanted))
        self.assertEqual(0, d.leaks("Turbo: Going to the application!", wanted))
        self.assertEqual(set(), d.phrases(["go to the bus now"]))

    def test_reads_the_tables(self):
        self.assertEqual(1606000, d.field("  Charge counter: 1606000\n  level: 41", "Charge counter"))
        self.assertIsNone(d.field("", "level"))

    def test_halves_show_a_slowdown(self):
        rows = [{"cleanMs": t} for t in (1000, 1200, 1100, 2000, 2200, 2100)]
        self.assertEqual((1.1, 2.1), d.halves(rows))
        self.assertEqual(3, d.percentile([1, 2, 3], .9))

    def test_each_pause_gets_a_clip_the_shortest_first(self):
        self.assertEqual(["b", "c", "a", "b"], d.after_pauses({"a": 900, "b": 100, "c": 500}, [0, 5, 180, 600]))
        self.assertEqual([], d.after_pauses({}, [0, 5]))

    def test_a_line_says_what_a_dictation_after_a_pause_got(self):
        row = {"clipMs": 2100, "words": 7, "finalMs": 640, "cleanMs": 3650, "outcome": "TIMED_OUT",
               "cold": True, "loadWaitMs": 2950, "pieces": 1, "ahead": 0, "refused": "NOTHING"}
        self.assertEqual("after  600 s: 2.1 s of speech, 7 words, raw text after 0.64 s, TIMED_OUT after 3.65 s,"
                         " model cold, waited 2950 ms for it, 0 of 1 pieces ahead", d.pause_line(600, row))
        row.update(outcome="DRIFTED", cold=False, loadWaitMs=0, refused="NAME")
        self.assertTrue(d.pause_line(5, row).endswith("model loaded, waited 0 ms for it, 0 of 1 pieces ahead, refused: name"))
        self.assertEqual("after    0 s: 2.1 s of speech, 7 words, raw text after 0.64 s, no cleanup after 0.64 s",
                         d.pause_line(0, {"clipMs": 2100, "words": 7, "finalMs": 640, "cleanMs": 640, "outcome": "no cleanup"}))


if __name__ == "__main__":
    unittest.main()
