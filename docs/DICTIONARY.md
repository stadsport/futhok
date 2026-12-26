# English dictionary

How Futhok's English dictionary is built (Phase 1 task 4). The built files and the downloaded data are not committed; this page and the scripts reproduce them.

## Sources
| Source | What it gives | License |
| --- | --- | --- |
| [Leipzig Corpora Collection](https://wortschatz.uni-leipzig.de/en/download): `eng_news_2025_1M`, `eng_news_2024_1M`, `eng-com_web-public_2018_1M`, `eng_wikipedia_2016_1M` | 4 million sentences, 76.6 million words by our tokenizer: word counts, spellings and next-word pairs | CC BY 4.0 for downloads (their terms of usage, read 2026-12-24 in an archived copy of December 2025; the non-commercial clause there is for the website's own data, not these downloads) |
| `tools/dict/chat_words.txt`, written by hand for Futhok | 51 words the rules would leave out ("idk", "umm", "bruh", "Don") | Futhok's own |
| [List of Dirty, Naughty, Obscene and Otherwise Bad Words](https://github.com/LDNOOBW/List-of-Dirty-Naughty-Obscene-and-Otherwise-Bad-Words), English file (commit `5faf2ba`) | Possibly-offensive marks for words the old dictionary lacked | CC BY 4.0 |
| AOSP's 2014 `main_en.dict` (`java/res/raw/` of LatinIME at the tag in `third_party/latinime/README.md`; not in this repository) | Its possibly-offensive marks (1,345 words), not-a-word entries (46), the spelling of rare names, and a few words with digits (MP3, US$) | Apache 2.0 |

Until 2026-12-24 [wordfreq](https://github.com/rspeer/wordfreq) by Robyn Speer (data CC BY-SA 4.0) helped choose which words are in. It was taken out because share-alike data in the build left the dictionary's own licence in doubt (docs/DECISIONS.md). Don't bring in share-alike sources again.

## Rebuilding
Downloads go in `dict-local/` (gitignored): the four Leipzig archives unpacked into `dict-local/leipzig/`, the offensive-word list as `dict-local/offensive/en`, and AOSP's dictionary as `dict-local/old/aosp_main_en.dict`.

```bash
tools/dicttool/dicttool.sh makedict -s dict-local/old/aosp_main_en.dict -o dict-local/old/main_en.combined
for f in dict-local/leipzig/*/*-sentences.txt; do python3 tools/dict/count_corpus.py "$f" "dict-local/counts/$(basename "$f" -sentences.txt).pkl.gz"; done
python3 tools/dict/build_dicts.py
```

Counting takes about a minute per corpus and 0.5 GB of memory; building takes 20 seconds. Tests: `python3 -m unittest discover -s tools/dict`.

`tools/dicttool/dicttool.sh` runs AOSP's dicttool, built from `third_party/latinime/tools/dicttool`. On first use it also compiles LatinIME's native library for the computer with the system's clang++, because dicttool needs it to read dictionaries.

## Other languages
`build_dicts.py --language es` builds `main_es_leipzig` by the same rules from `dict-local/counts-es/`, `dict-local/old/main_es.combined`, `dict-local/offensive/es` and `tools/dict/chat_words_es.txt`. What a language sets is in `LANGUAGES` in `wordlist.py`. For Spanish:
- **One-letter words** are a, e, o, u and y, not English's a and i.
- **Slips** are judged on the Spanish keyboard: ñ is a key after l, and with ten keys the middle row starts at the edge, so a's neighbours are q and s.
- **ñ is a letter, not an n with an accent,** so "ano" and "año" never count as the same word.
- **Words missing their accent:** a word is left out if the same letters with an accent are at least 20 times as likely ("tambien" beside "también", and the old dictionary's "mas", "ingles" and "tenia" beside "más", "inglés" and "tenía"). In the dictionary it would stop autocorrect from adding the accent. Where both spellings are common ("esta" and "está", "si" and "sí") both stay, and the word before has to decide.
- **Accent twins keep their pairs:** where two words differ only by an accent ("esta", "está"), every next-word pair ending in one is kept if seen twice, also where the pair is rarer than the word alone. The keyboard tells the two apart by the word before (`AccentTwins`), and that a spelling is rare after some word is what it needs to know.
- **English's rules stay English's:** the one about contractions without their apostrophe, and the list of joined words that are real.
- **Frequencies** use English's slope (29.5 steps for each factor of ten) instead of fitting one to the old dictionary, since the keyboard's thresholds are the same for every language.

English comes out the same as before this was added, line for line. `chat_words_es.txt` is a first list of 86 words that no fluent speaker has read.

### The trial Spanish dictionary (2026-12-25)
For measuring only; **it is not in the app.** Leipzig's site was down, so the counts come from Tatoeba alone: 3.2 million words against English's 76.6 million, and short everyday sentences, no news or web text. It has 107,890 words, 71,555 next-word pairs and is 1.0 MB. Results: docs/TYPING_EVAL.md, "Spanish, a trial dictionary". The one to ship should be counted from Leipzig's Spanish sets as well.

| Source | Use | Licence |
| --- | --- | --- |
| [Tatoeba](https://tatoeba.org/en/downloads), Spanish sentences, the export of 2026-12-25: 444,524 sentences, 6.4 MB, SHA-256 `dc9cbf6c...6e21` | Word and pair counts, from the 438,523 sentences left after 6,000 were kept out as test text | CC BY 2.0 FR |
| AOSP LatinIME, `dictionaries/es_wordlist.combined.gz` (2014, 236,193 words), 1.2 MB, SHA-256 `889ad52b...2652` | The "old dictionary": 195 possibly-offensive marks, and which rare words count as known | Apache 2.0 |
| [LDNOOBW](https://github.com/LDNOOBW/List-of-Dirty-Naughty-Obscene-and-Otherwise-Bad-Words), Spanish file (commit `5faf2ba`), 68 entries | Possibly-offensive marks for words the old list lacks: 1 more | CC BY 4.0 |

```bash
# In dict-local/download/es: spa_sentences.tsv.bz2, es_wordlist.combined.gz (unpacked to dict-local/old/main_es.combined),
# and the LDNOOBW file as dict-local/offensive/es. The sentences are split in two halves, as "id<tab>sentence" lines
# in dict-local/leipzig-es/, because a new word must be seen in two corpora; the test text is dict-local/eval-text/es/tatoeba.txt.
for f in dict-local/leipzig-es/*-sentences.txt; do python3 tools/dict/count_corpus.py "$f" "dict-local/counts-es/$(basename "$f" -sentences.txt).pkl.gz"; done
python3 tools/dict/build_dicts.py --language es
```

If it ships, Tatoeba and its contributors, AOSP and LDNOOBW need naming on the licences screen, as the English sources are.

## Ordinary words for dictation
`voice/src/main/assets/voice/common_words.txt` lists the dictionary's most frequent words (from frequency 100), for the custom vocabulary. After a new dictionary, rebuild it with `tools/dict/common_words.py`; the commands are in the script.

## Missing apostrophes
`Apostrophes` corrects words that lack an apostrophe but are words without it too. "cant", "wont", "whats" and "hows" always change ("his wont" aside). "id", "ill", "hell", "shed", "shell", "wed" and "lets" go by the word before, from `ime/src/main/resources/dev/flowtype/ime/apostrophes.txt`:

- **First line:** the 307 words after which a clause starts. "I", "I'd", "I'll", "I'm" or "I've" often follows them in the Leipzig counts and "ID" hardly ever does. Words that name a kind of ID ("work", "game") and question words ("can I") are taken out by hand, and a few chat words ("lol", "hey") put in.
- **Other lines:** for each word, those of the 307 after which it stays as typed, because the contraction is less than 10 times as common there ("feeling ill", "and hell"). "Hell" has some more by hand ("oh hell").

Rebuild it with `python3 -I tools/dict/apostrophes.py dict-local/counts/*.pkl.gz`; with `--check` it judges each corpus by lists made from the other three.

## Shipping
The keyboard ships `main_en_leipzig.dict` as `ime/src/dictionary/res/raw/main_en.dict`, which replaces upstream's 2014 `main_en.dict` in debug and release builds (the same build-type overlay as the Material Flow resources). It is committed because the app must build without `dict-local/`. To update it, rebuild, run task 5's measurements, and copy the new file over. Shipped 2026-12-20 (rebuilt the same day without fragments and thinly vouched words), SHA-256 `92a03f7ed39084ab4edac886d63783dab51b31ae98f8bf417619a9d59af6427c`. Rebuilt 2026-12-24 without run-together words: SHA-256 `9c361e1011d5f6304439d993fce4cb6571aed04b9f0b10c1ca583c1102dbef03`. Rebuilt the same day without wordfreq and with the chat words: SHA-256 `d0d3daa3949bbb0a7852a182f1b7155fc495adec6e43418ddaf9ef2894b2c612`.

What leaving wordfreq out changed (149,116 words for 151,011; about 12,300 rare ones out, 10,400 in):

| | With wordfreq | Without |
| --- | --- | --- |
| Words right after autocorrect, everyday / news | 99.45% / 99.40% | 99.44% / 99.40% |
| The same with the owner's touch spread | 97.55% / 97.95% | 97.53% / 97.98% |
| Keystrokes saved, everyday / news | 37.89% / 41.07% | 37.87% / 41.08% |
| The owner's taps, outer / inner screen | 96.4% / 96.9% | the same |
| The owner's swipes, right first: outer / inner / inner tilted | 85.6% / 56.9% / 61.7% | 85.4% / 56.9% / 61.9% |
| Spaces left out, fixed: tidy / the owner's spread | 93.3% / 75.0% | the same |
| A letter hit for the space, fixed | 93.8% | the same |

## How it is built
- **Words:** letters, optionally joined by apostrophes or hyphens. Curly apostrophes become straight ones. Digits and other scripts are left out. A piece touching a digit or symbol (`* @ # _ = + < > | ~ ^ $ % &` or a digit, also across a hyphen) is not counted, since it is part of something else: "cking" from "f*cking", "th-gen" from "8th-gen", "pm" from "3pm" ("3 pm" still counts).
- **Word list:** a word gets in if any of these hold:
  - Leipzig has it at least 10 times across at least 2 corpora (2, so recent words like ChatGPT count);
  - the old dictionary had it, and Leipzig saw it at all;
  - the old dictionary had it at frequency 50 or more;
  - it is in `chat_words.txt`. None of the rules below take such a word out, it is spelled as in the list, and its frequency is at least 40.
- **Likely typos:** a word the old dictionary lacked is left out if one slip of the finger (a neighbouring key, a missed, extra or doubled letter, or two letters swapped) turns a word at least 30 times as likely into it, comparing words without accents as LatinIME does. Web and chat text is full of typos ("thw", "ypu", "peice") and of short acronyms ("TP", "AMD"); in the dictionary they count as real words, so autocorrect leaves "thw" alone and turns "tp" into "TP". This drops about 3,200 words. Real ones among them that people type go in `chat_words.txt` ("Don", "pre"). Text decoded with the wrong character set ("itâ") is left out too.
- **Contractions:** spellings that drop a contraction's apostrophe ("whatd") are left out unless the old dictionary had them, so autocorrect can still fix them. Real words that look the same (its, well, were) are in the old dictionary.
- **Thinly vouched words:** a word the old dictionary lacked is left out if it is an acronym of up to 5 letters that Leipzig saw fewer than 50 times ("IHC", "RRR", "UNL"). Such words fit fragments of a swipe and came up as junk suggestions. This drops 1,563 words. Rare names stay ("Ertegun", "Rekha"): a rule for them would also drop "Thunberg" and "Czechia".
- **Run-together words:** a word the old dictionary lacked is left out if it is two dictionary words with the space missing, and Leipzig saw those two side by side at least 100 times as often as the word itself ("onthe" 5 times, "on the" 161,875). In the dictionary such a word stops autocorrect from putting the space back. Only words written small, or with a capital where the space was ("forThe", "ThankYou", "NewYork"); names stay ("Mucha" is not "much a"), and so do five words that are real joined: amore, foreach, howto, outwith, todo. "website" and "today" stay by the rule itself: joined is their commoner spelling. This drops 14 words. (When words with less evidence could still get in, it dropped 34, "alittle", "infront" and "thankyou" among them.)
- **Spelling and capitals:** from how Leipzig writes each word mid-sentence, since sentence starts say nothing.
  - Spellings with at least a quarter of those uses are kept, so both "us" and "US" are.
  - A Title Case spelling (usually from headlines) only wins against a common lowercase one when it holds three quarters of the uses (Apple, not Bill).
  - A capitalized spelling seen fewer than 3 times mid-sentence is noise.
  - With too little evidence, the old dictionary's spelling is used.
- **Frequencies:** a word's probability is its average over the four corpora, each weighted the same. LatinIME stores frequencies as 0–255 on a log scale, where 255 means probability 1; the slope (about 29 per factor of ten) is fitted to the old dictionary's numbers, so autocorrect's thresholds keep their meaning.
- **Next-word pairs:** from Leipzig. Two words count as a pair only when nothing but spaces separates them. A pair must appear at least 3 times and raise the next word's frequency by at least 2 steps. Each word keeps up to 300 pairs (10 until 2026-12-24; `--max-pairs`, and what more pairs gave, in docs/phases/phase-9.md), and pairs never lead to a possibly offensive word.
- **Demoted spellings:** the 378 spellings the old dictionary kept at frequency 0 (US, GE, AI, Inc) stay at 0, so a typo never becomes them; AOSP chose these so that "us" stays "us".
- **Marks:** words the old dictionary marked possibly offensive keep the mark, which stops LatinIME from suggesting them unless typed in full. Its not-a-word entries are kept. Words the old dictionary lacked are marked if the offensive-word list has them, as is or with a common ending (-s, -es, -ed, -ing, -in, -head, -heads): 15 words. The list is not applied to the old dictionary's words, whose marks AOSP reviewed; by endings it would mark "butter" and "spicy". It marks a few names too ("Santorum", "Cumming"), which can still be typed in full.

## Candidates (2026-12-20)
How the choice was made at the time; `wordfreq` and `blend` are no longer built.

| | Words | Next-word pairs | Size |
| --- | --- | --- | --- |
| Old AOSP `main_en.dict` (2014) | 165,544 | 0 | 1.1 MB |
| `main_en_leipzig` | 151,005 | 249,935 | 2.0 MB |
| `main_en_wordfreq` | 151,005 | 252,406 | 2.0 MB |
| `main_en_blend` | 151,005 | 251,310 | 2.0 MB |

With up to 300 pairs for each word (2026-12-24) the three have 735,614, 739,262 and 736,743 pairs and are 3.9 MB each.

All three load with LatinIME's native reader and keep every word the old dictionary had at frequency 50 or more; the words they drop are rare names and forms at the bottom of its list. Task 5's measurements (docs/TYPING_EVAL.md) put all three ahead of the old dictionary and within noise of each other, so `leipzig` is the pick, for its simpler license, and ships in the app.
