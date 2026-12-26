import unittest

import emoji as e

TEST = """# Version: 18.0
# group: Smileys & Emotion
1F602 ; fully-qualified # 😂 E0.6 face with tears of joy
2764 FE0F ; fully-qualified # ❤️ E0.6 red heart
2764 ; unqualified # ❤ E0.6 red heart
# group: People & Body
1F44D ; fully-qualified # 👍 E0.6 thumbs up
{thumbs}
1F9D1 200D 1F91D 200D 1F9D1 ; fully-qualified # x E12.0 people holding hands
{pairs}
1F9D1 1F3FB 200D 1F91D 200D 1F9D1 1F3FF ; fully-qualified # x E12.0 people holding hands: light, dark
# group: Component
1F3FB ; component # 🏻 E1.0 light skin tone
# group: Flags
1F1EB 1F1F7 ; fully-qualified # x E2.0 flag: France
""".format(
    thumbs="\n".join(f"1F44D 1F3F{t} ; fully-qualified # x E1.0 thumbs up: tone" for t in "BCDEF"),
    pairs="\n".join(f"1F9D1 1F3F{t} 200D 1F91D 200D 1F9D1 1F3F{t} ; fully-qualified # x E12.0 people holding hands: tone" for t in "BCDEF"))
XML = """<ldml><annotations><annotation cp="😂">face | lol | they're here</annotation>
<annotation cp="😂" type="tts">face with tears of joy</annotation>
<annotation cp="❤">love</annotation></annotations></ldml>"""


class EmojiTest(unittest.TestCase):
    rows = [l.split("\t") for l in e.build(TEST.splitlines(), XML).splitlines() if not l.startswith("#")]

    def row(self, name):
        return next(r for r in self.rows if len(r) > 1 and r[1] == name)

    def test_groups_and_order(self):
        self.assertEqual([r[0] for r in self.rows if len(r) == 1], ["@smileys", "@people", "@flags"])
        self.assertEqual(self.row("red heart")[0], "❤️")
        self.assertEqual(sum(r[1:2] == ["red heart"] for r in self.rows), 1)

    def test_words_leave_out_the_names_own(self):
        self.assertEqual(self.row("face with tears of joy")[2], "lol theyre here")
        self.assertEqual(self.row("red heart")[2], "love")
        self.assertEqual(self.row("flag: France")[2], "fr")

    def test_five_tones_and_no_mixed_pairs(self):
        self.assertEqual(self.row("thumbs up")[3].split(" "), ["👍" + t for t in e.TONES])
        pairs = self.row("people holding hands")[3].split(" ")
        self.assertEqual(len(pairs), 5)
        self.assertTrue(all(p.count(t) == 2 for p, t in zip(pairs, e.TONES)))

    def test_a_missing_tone_is_an_error(self):
        with self.assertRaises(ValueError):
            e.build([l for l in TEST.splitlines() if not l.startswith("1F44D 1F3FF")], XML)


if __name__ == "__main__":
    unittest.main()
