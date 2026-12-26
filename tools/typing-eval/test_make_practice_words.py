import unittest
from collections import Counter

from make_practice_words import pick, ranked_words


class MakePracticeWordsTest(unittest.TestCase):
    def test_ranks_lowercase_words_and_drops_others(self):
        counts = Counter({"the": 10, "The": 50, "a": 40, "don't": 30, "bad": 20, "cat": 5, "x2": 9})
        self.assertEqual(ranked_words(counts, {"bad"}), ["the", "cat"])

    def test_picks_from_each_band_reproducibly(self):
        ranked = [f"w{i:03d}" for i in range(100)]
        bands = [(0, 10, 5), (10, 100, 3)]
        first = pick(ranked, bands, seed=1)
        self.assertEqual(first, pick(ranked, bands, seed=1))
        self.assertEqual(len(first), 8)
        self.assertEqual(sum(w < "w010" for w in first), 5)
        self.assertEqual(len(set(first)), 8)


if __name__ == "__main__":
    unittest.main()
