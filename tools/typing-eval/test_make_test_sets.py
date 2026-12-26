import unittest

from make_test_sets import held_out, sentence


class HeldOutTest(unittest.TestCase):
    def test_last_tab_field_is_the_sentence(self):
        self.assertEqual(sentence("12\teng\tHello there.\n"), "Hello there.")
        self.assertEqual(sentence("Hello there.\n"), "Hello there.")

    def test_training_sentences_and_duplicates_are_dropped(self):
        source = ["1\tSee you  later.", "2\tsee you later.", "3\tGood night.", "4\tGood night.", "5\t "]
        kept = held_out(source, {"see you later."}, 10)
        self.assertEqual(kept, ["Good night."])

    def test_shuffle_is_fixed_and_count_is_respected(self):
        source = [f"{i}\tSentence number {i}." for i in range(100)]
        self.assertEqual(held_out(source, set(), 5), held_out(source, set(), 5))
        self.assertEqual(len(held_out(source, set(), 5)), 5)


if __name__ == "__main__":
    unittest.main()
