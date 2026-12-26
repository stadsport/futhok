import os
import math
import unittest
import wordlist
from collections import Counter

from wordlist import (NEIGHBOURS, acceptable, case_forms, combined_entry, count_sentence, fit_scale,
                      is_offensive, looks_like_typo, read_chat_words, read_offensive, run_together, read_combined, slip_sources, thinly_vouched, to_frequency,
                      tokenize)


class TokenizeTest(unittest.TestCase):
    def test_words_and_pairs(self):
        self.assertEqual(tokenize("I don’t know, said Ann."),
                         [("I", False), ("don't", True), ("know", True), ("said", False), ("Ann", True)])

    def test_connectors_digits_and_accents(self):
        self.assertEqual([w for w, _ in tokenize("a well-known café at 3pm")],
                         ["a", "well-known", "café", "at"])  # "pm" is glued to the 3

    def test_counts(self):
        uni, init, bi = Counter(), Counter(), Counter()
        count_sentence("The cat saw the dog. The end", uni, init, bi)
        self.assertEqual(uni["The"], 2)
        self.assertEqual(init["The"], 1)
        self.assertEqual(bi["the cat"], 1)
        self.assertEqual(bi["the dog"], 1)
        self.assertNotIn("dog the", bi)  # a full stop ends the phrase


class GlueTest(unittest.TestCase):
    def test_pieces_glued_to_digits_or_symbols_are_left_out(self):
        words = lambda t: [w for w, _ in tokenize(t)]
        self.assertEqual(words("It's just f*cking coffee"), ["It's", "just", "coffee"])
        self.assertEqual(words("using 8th-gen Core i7 CPUs"), ["using", "Core", "CPUs"])
        self.assertEqual(words("x86_64 @user #tag and/or"), ["and", "or"])

    def test_no_pair_across_a_glued_piece(self):
        self.assertEqual(tokenize("big f*cking deal"), [("big", False), ("deal", False)])


class RunTogetherTest(unittest.TestCase):
    KNOWN = {"on", "the", "web", "site", "a", "lot", "i", "s", "top", "to", "day", "website", "onthe"}
    PAIRS = {("on", "the"): 160_000, ("web", "site"): 40, ("a", "lot"): 25_000, ("s", "top"): 9_000,
             ("to", "day"): 300}

    def test_a_missing_space(self):
        self.assertEqual(("on", "the"), run_together("onthe", self.KNOWN, self.PAIRS, {"onthe": 5}))
        self.assertEqual(("a", "lot"), run_together("alot", self.KNOWN, self.PAIRS, {"alot": 94}))

    def test_a_word_more_common_joined_stays(self):
        self.assertIsNone(run_together("website", self.KNOWN, self.PAIRS, {"website": 9_000}))
        self.assertIsNone(run_together("today", self.KNOWN, self.PAIRS, {"today": 50}))

    def test_only_a_and_i_are_split_off_alone(self):
        self.assertIsNone(run_together("stop", self.KNOWN, self.PAIRS, {"stop": 3}))

    def test_both_halves_must_be_words_and_all_of_it_letters(self):
        self.assertIsNone(run_together("onthr", self.KNOWN, self.PAIRS, {}))
        self.assertIsNone(run_together("on-the", self.KNOWN, self.PAIRS, {}))

    def test_the_ratio(self):
        self.assertIsNone(run_together("onthe", self.KNOWN, self.PAIRS, {"onthe": 5}, ratio=40_000))
        self.assertEqual(("on", "the"), run_together("onthe", self.KNOWN, self.PAIRS, {}, ratio=160_000))


class ThinlyVouchedTest(unittest.TestCase):
    def test_fragments_misspellings_and_rare_acronyms_go(self):
        self.assertTrue(thinly_vouched("cking", 2))
        self.assertTrue(thinly_vouched("IHC", 15))
        self.assertTrue(thinly_vouched("USB-A", 20))

    def test_words_with_evidence_stay(self):
        self.assertFalse(thinly_vouched("SC", 571))
        self.assertFalse(thinly_vouched("Ertegun", 35))  # a name, not an acronym
        self.assertFalse(thinly_vouched("chaebol", 40))


class FilterTest(unittest.TestCase):
    def test_acceptable(self):
        self.assertTrue(acceptable("don't"))
        self.assertTrue(acceptable("naïve"))
        self.assertTrue(acceptable("i"))
        self.assertFalse(acceptable("x"))
        self.assertFalse(acceptable("москва"))
        self.assertFalse(acceptable("3pm"))


class CaseTest(unittest.TestCase):
    def test_sentence_starts_do_not_count(self):
        self.assertEqual(case_forms({"The": 50, "the": 100}, {"The": 50}), [("the", 1.0)])

    def test_proper_noun(self):
        self.assertEqual(case_forms({"Paris": 90, "paris": 2}, {"Paris": 30})[0][0], "Paris")

    def test_two_spellings_kept(self):
        forms = dict(case_forms({"US": 40, "us": 60}, {}))
        self.assertAlmostEqual(forms["us"], 0.6)
        self.assertAlmostEqual(forms["US"], 0.4)

    def test_headline_capitals_lose_to_lowercase(self):
        self.assertEqual(case_forms({"Reexamines": 3, "reexamines": 2}, {}), [("reexamines", 1.0)])
        self.assertEqual(case_forms({"Bill": 50, "bill": 50}, {}), [("bill", 1.0)])

    def test_proper_noun_with_common_lowercase(self):
        self.assertEqual(case_forms({"Apple": 80, "apple": 20}, {})[0][0], "Apple")

    def test_rare_capitals_are_noise(self):
        self.assertEqual(case_forms({"CANTEEN'S": 2, "canteen's": 1}, {}), [("canteen's", 1.0)])
        self.assertEqual(case_forms({"KAYAK's": 1}, {}), [("kayak's", 1.0)])

    def test_rare_name_keeps_known_spelling(self):
        self.assertEqual(case_forms({"Jacklyn's": 1}, {}), [("Jacklyn's", 1.0)])
        self.assertEqual(case_forms({"Dartmoor's": 1}, {"Dartmoor's": 1}, fallback="Dartmoor's"),
                         [("Dartmoor's", 1.0)])

    def test_only_at_sentence_start(self):
        self.assertEqual(case_forms({"Hello": 5}, {"Hello": 5}), [("hello", 1.0)])


class ScaleTest(unittest.TestCase):
    def test_fit_and_convert(self):
        slope = fit_scale([(0.05, 222), (1e-6, 105)])
        self.assertTrue(20 < slope < 30)
        self.assertEqual(to_frequency(1.0, slope), 254)  # clamped below "always"
        self.assertEqual(to_frequency(0, slope), 1)
        self.assertGreater(to_frequency(0.05, slope), to_frequency(0.001, slope))

    def test_chat_words(self):
        self.assertEqual(read_chat_words(["# a note\n", "\n", "idk\n", "WTF\n"]), {"idk": "idk", "wtf": "WTF"})
        for name, language in (("chat_words.txt", "en"), ("chat_words_es.txt", "es")):
            path = os.path.join(os.path.dirname(os.path.abspath(__file__)), name)
            with open(path, encoding="utf-8") as f:
                words = read_chat_words(f)
            singles = wordlist.LANGUAGES[language].single_letters
            self.assertTrue(all(acceptable(w, singles) for w in words), name)
            self.assertEqual(list(words), sorted(words), name)
            self.assertGreater(len(words), 40, name)


class CombinedTest(unittest.TestCase):
    def test_entry_and_read_back(self):
        text = combined_entry("hello", 120, [("world", 200)], possibly_offensive=True)
        self.assertEqual(text, " word=hello,f=120,possibly_offensive=true\n  bigram=world,f=200")
        self.assertEqual(list(read_combined(text.splitlines())),
                         [{"word": "hello", "f": "120", "possibly_offensive": "true"}])


class TypoTest(unittest.TestCase):
    def test_neighbours_follow_a_phone_keyboard(self):
        self.assertEqual(NEIGHBOURS["g"], {"f", "h", "t", "y", "v"})
        self.assertEqual(NEIGHBOURS["q"], {"w", "a"})
        self.assertIn("i", NEIGHBOURS["o"])
        self.assertNotIn("p", NEIGHBOURS["a"])

    def test_slips(self):
        for typo, word in [("thw", "the"), ("tp", "to"), ("teh", "the"), ("th", "the"), ("thee", "the"),
                           ("amd", "and"), ("busines", "business"), ("peice", "piece")]:
            self.assertIn(word, slip_sources(typo), typo)
        self.assertNotIn("the", slip_sources("thx"))   # x is not next to e
        self.assertNotIn("the", slip_sources("the"))

    def test_only_far_likelier_neighbours_make_a_typo(self):
        p = {"the": 0.05, "thw": 0.00001, "then": 0.001, "them": 0.002}
        self.assertTrue(looks_like_typo("thw", p, 30))
        self.assertFalse(looks_like_typo("then", p, 30))   # "them" is only twice as likely
        self.assertFalse(looks_like_typo("ozempic", {"ozempic": 1e-6}, 30))

    def test_accents_are_ignored_as_latinime_does(self):
        p = {"so": 0.002, "\u0219i": 0.000005, "caf\u00e9": 0.00002, "cafe": 0.00001}
        self.assertTrue(looks_like_typo("\u0219i", p, 30))     # "si" is a slip for "so"
        self.assertFalse(looks_like_typo("caf\u00e9", p, 30))  # "cafe" is not far likelier

    def test_mojibake_is_not_a_word(self):
        self.assertFalse(acceptable("it\u00e2"))
        self.assertTrue(acceptable("p\u00e2t\u00e9"))


class OffensiveTest(unittest.TestCase):
    def test_list_and_endings(self):
        listed = read_offensive(["badword\n", "two words\n", "\n", "Slur\n"])
        self.assertEqual(listed, {"badword", "slur"})
        for word in ("badword", "Badwords", "badwordin", "badwording", "badwordhead", "SLURS"):
            self.assertTrue(is_offensive(word, listed), word)
        for word in ("badwordy", "slurp", "s", "two"):
            self.assertFalse(is_offensive(word, listed), word)


class LanguagesTest(unittest.TestCase):
    def test_spanish_has_its_own_one_letter_words(self):
        es = wordlist.LANGUAGES["es"]
        for word in "aeouy":
            self.assertTrue(wordlist.acceptable(word, es.single_letters), word)
        self.assertFalse(wordlist.acceptable("i", es.single_letters))
        self.assertTrue(wordlist.acceptable("i"))
        self.assertFalse(wordlist.acceptable("y"))

    def test_n_with_tilde_is_a_key_beside_l(self):
        es, en = wordlist.LANGUAGES["es"], wordlist.LANGUAGES["en"]
        self.assertIn("ñ", es.neighbours["l"])
        self.assertIn("p", es.neighbours["ñ"])
        self.assertNotIn("ñ", en.neighbours["l"])
        self.assertEqual(en.neighbours, wordlist.NEIGHBOURS)
        # With ten letters the middle row starts where the top one does: a is under q alone, and z is further right.
        self.assertEqual(es.neighbours["a"], {"q", "s"})
        self.assertEqual(en.neighbours["a"], {"q", "w", "s"})

    def test_a_missed_n_with_tilde_is_a_slip_in_spanish_only(self):
        es = wordlist.LANGUAGES["es"]
        self.assertIn("año", wordlist.slip_sources("ao", es.neighbours, es.letters))
        self.assertNotIn("año", wordlist.slip_sources("ao"))

    def test_n_with_tilde_is_not_an_accent_in_spanish(self):
        self.assertEqual(wordlist.without_accents("cañón", "ñ"), "cañon")
        self.assertEqual(wordlist.without_accents("cañón"), "canon")

    def test_a_word_missing_its_accent_goes_and_two_real_words_stay(self):
        p = {"también": 1e-3, "tambien": 1e-5, "esta": 2e-3, "está": 3e-3, "más": 5e-3, "mas": 1e-5, "ano": 1e-6, "año": 1e-3}
        self.assertEqual(wordlist.accent_slips(p, 20, "ñ"), {"tambien", "mas"})
        self.assertEqual(wordlist.accent_slips(p, 20), {"tambien", "mas", "ano"})
        self.assertEqual(wordlist.accent_slips({"nunca": 0, "está": 0.1, "esta": 0}, 20), {"esta"})

    def test_accent_twins(self):
        words = {"esta", "está", "ésta", "casa", "año", "ano", "más"}
        self.assertEqual(wordlist.accent_twins(words, "ñ"), {"esta", "está", "ésta"})
        self.assertEqual(wordlist.accent_twins(words), {"esta", "está", "ésta", "año", "ano"})

    def test_run_together_knows_spanish_one_letter_words(self):
        es = wordlist.LANGUAGES["es"]
        known, pairs, counts = {"y", "la", "yla"}, {("y", "la"): 5000}, {"yla": 3}
        self.assertEqual(wordlist.run_together("yla", known, pairs, counts, 100, es.single_letters), ("y", "la"))
        self.assertIsNone(wordlist.run_together("yla", known, pairs, counts, 100))


if __name__ == "__main__":
    unittest.main()
