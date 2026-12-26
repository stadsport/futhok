import unittest

import apostrophes


class ApostrophesTest(unittest.TestCase):
    CORPUS = {"and i": 900, "and i'd": 30, "and id": 2, "photo i": 25, "photo id": 60, "my id": 8, "my i": 2,
              "work i": 500, "rarely i": 3, "whether i": 200, "whether i'd": 4, "whether id": 8, "can i": 400,
              "think i": 300, "and he'll": 50, "and hell": 20, "think he'll": 40, "and i'll": 90, "feeling i": 60, "feeling ill": 9}

    def test_a_clause_starts_where_i_follows_and_id_does_not(self):
        clause, _ = apostrophes.rule([self.CORPUS])
        self.assertTrue({"and", "think"} <= clause)
        self.assertFalse(clause & {"photo", "my", "work", "rarely", "whether", "can"})

    def test_the_plain_word_stays_where_it_is_common(self):
        _, exceptions = apostrophes.rule([self.CORPUS])
        self.assertEqual({"and"}, exceptions["hell"] - apostrophes.BY_HAND["hell"])
        self.assertEqual({"feeling"}, exceptions["ill"])
        self.assertEqual(set(), exceptions["id"])

    def test_each_corpus_is_judged_by_the_others(self):
        fixed, kept = apostrophes.check([self.CORPUS, {"and i'd": 3, "and i": 50, "the id": 5}])["id"]
        self.assertGreater(fixed, .8)
        self.assertGreater(kept, .9)


if __name__ == "__main__":
    unittest.main()
