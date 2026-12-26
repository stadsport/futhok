import pathlib
import tempfile
import unittest

import es_speech


class EsSpeechTest(unittest.TestCase):
    def test_punctuation_and_capitals_do_not_count(self):
        self.assertEqual(es_speech.counts("¿Dónde está el baño?", "dónde está el baño"), (0, 4))

    def test_a_missing_accent_is_a_mistake_unless_accents_are_left_out(self):
        self.assertEqual(es_speech.counts("Él está aquí", "el esta aquí"), (2, 3))
        self.assertEqual(es_speech.counts("Él está aquí", "el esta aquí", accents=False), (0, 3))

    def test_n_with_tilde_is_its_own_letter(self):
        self.assertEqual(es_speech.counts("un año", "un ano", accents=False), (1, 2))

    def test_missing_and_extra_words_count(self):
        self.assertEqual(es_speech.counts("vamos a la playa", "vamos la playa hoy"), (2, 4))

    def test_sentences_with_digits_are_left_out_and_the_choice_is_stable(self):
        with tempfile.TemporaryDirectory() as d:
            folder = pathlib.Path(d)
            rows = ["1\ta.wav\tHola a todos\thola a todos\tx\t16000\tF", "2\tb.wav\tSon 400 casos\tson 400 casos\tx\t32000\tM",
                    "3\tc.wav\tBuenos días\tbuenos días\tx\t8000\tF", "3\td.wav\tBuenos días\tbuenos días\tx\t8000\tM"]
            (folder / "dev.tsv").write_text("\n".join(rows) + "\n", encoding="utf-8")
            got = es_speech.clips(5, folder=folder)
            self.assertEqual(sorted(c["text"] for c in got), ["Buenos días", "Hola a todos"])
            self.assertEqual(got, es_speech.clips(5, folder=folder))
            self.assertEqual({c["seconds"] for c in got}, {1.0, 0.5})


if __name__ == "__main__":
    unittest.main()
