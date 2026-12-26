import unittest

from common_words import common_words


class CommonWordsTest(unittest.TestCase):
    def test_keeps_frequent_words_without_case_or_apostrophes(self):
        lines = ["dictionary=main:en", " word=the,f=219", "  bigram=first,f=199", " word=Don't,f=150", " word=siobhan,f=76"]
        self.assertEqual(common_words(lines), ["dont", "the"])


if __name__ == "__main__":
    unittest.main()
