# Typing quality measurements

How Futhok measures prediction and autocorrection (Phase 1 task 5). Every change to the dictionary or the suggestion engine reports these numbers, measured the same way.

## What runs
`tools/typing-eval` runs LatinIME's own native suggestion engine on the computer, the same C++ the keyboard ships, built for the computer by `tools/dicttool/dicttool.sh`. Around it:
- **Keyboard:** a QWERTY letter layout sized like the Fold7 cover screen's keyboard, 10 keys across 1080 px and rows 160 px high, with LatinIME's usual grid of nearby keys. No touch-position correction, as on a keyboard without correction data.
  - Other layouts, picked with `JAVA_OPTS=-Dtypingeval.layout=NAME`: `cover` (the default, above), `split` (the main screen's split layout, 1968 px wide, keys 7.2% of the width, halves within 0-40% and 60-100%) and `split-dup` (the split with the right half's extra g and v). Where a letter has two keys, the simulated typist aims at either one at random. Touch noise scales with the key size.
  - **Spanish** (Phase 10): `cover-es` and `split-es` are the Spanish layouts, with ñ after l (the split one keeps the extra v but has no room for the extra g). `-Dtypingeval.locale=es` lets sentences with accented letters, ¿ ¡ and « » in. A letter with an accent is typed on its plain letter's key, as on the phone, so "está" arrives as "esta" and the keyboard has to add the accent. Three more columns count that: `accent_words` (the share of words that were typed without a slip and needed an accent added), `accents_added` (how many of those autocorrect got right) and `accent_in_strip` (how many had the right word among the three suggestions). Such a word counts as wrong before correction and right after it only if the accent is there. `-Dtypingeval.accentwords=N` also lists the N commonest such words with how often each came out right. For the tap measurement these options go in `TYPING_EVAL_OPTS`, since `typing-eval.sh` sets `JAVA_OPTS` itself; `swipe-eval.sh` takes them in `JAVA_OPTS`. Numbers: "Spanish, a trial dictionary" under Results.
- **Where the taps landed** decides how sure autocorrect must be (`TapFit`, docs/phases/phase-9.md); `-Dtypingeval.tapfit=false` measures without it. A dictionary word may become a far more likely one that the taps fit (`RealWords`); `-Dtypingeval.realwords=false` measures without that. A word with a space that landed on a letter is split (`SpaceSlips`); `-Dtypingeval.spaceslips=false` measures without that, and only layouts recorded on the phone have a spacebar to go by, so the test sets never show it.
- **Ranking and autocorrection:** upstream's `SuggestionResults` and `AutoCorrectionUtils`, unchanged, plus the conditions in `Suggest` that apply to lowercase typing with one main dictionary. The threshold is upstream's default, "Modest" (0.185). Offensive words are blocked, the default.
- **Not modelled:** the user's own history dictionary (it starts empty), capitals, punctuation and the number keys. The keyboard sees only lowercase letters and apostrophes; words with an apostrophe are typed for prediction but skipped for autocorrection, because the layout has no apostrophe key.

The harness prints only counts and rates, never the test text.

## Measurements
**Prediction**, typing exactly. Each sentence is replayed key by key. Before each letter, if the word is among the three suggestions on the strip (next-word predictions before the first letter), the user taps it: one keystroke, and the keyboard adds the space. Otherwise the user types the letter; a word typed in full costs its letters and a space.
- **Keystrokes saved:** 1 − keystrokes with suggestions ÷ keystrokes without.
- **Next word, top 1 / top 3:** how often the word is the first prediction, or among the three, before any letter is typed. Counted for every word that follows another word.

**Autocorrection**, typing with noise. Each word of two or more letters is typed with touches drawn around each key's centre (standard deviation 0.2 key widths across, 0.15 key heights down), the key under each touch gives the letter, and the keyboard then commits the word as if space were pressed. The previous word is the true one. The same seed gives every dictionary the same touches.
- **Typo words:** the share of words where noise hit a wrong key.
- **Fixed / left / miscorrected:** of those, the share autocorrection turned into the right word, left as typed, or changed into another wrong word.
- **In strip:** the share where the right word was among the strip's three suggestions, so one tap would fix it.
- **False corrections:** the share of correctly typed words that autocorrection changed. Lower is better; these annoy most.
- **Word accuracy before / after:** the share of words right as typed, and after autocorrection.

## Swipe typing
`tools/typing-eval/swipe-eval.sh` measures swipe typing (Phase 1 task 10) the same way, on the same sentences and layouts, with synthetic swipes from `Swipes.java`:
- **The swipe:** for each word of two or more letters (a to z), the finger aims at each letter's key with Gaussian error (standard deviation 0.25 key widths across, 0.2 key heights down); a letter repeated in a row is one aim point, and where a letter has two keys either may be aimed at. Between aim points it moves in a Fitts' law time (50 ms + 45 ms × log2(1 + distance in key widths)), half at constant speed and half with a minimum-jerk profile, so it slows near keys. Touch events come every 8 ms, the path is smoothed over 24 ms to cut corners, and each event gets 0.01 key widths of sensor jitter. A five-letter word takes about 0.5 to 0.9 s.
- **What the engine gets:** the points LatinIME's keyboard keeps (`GestureStrokeRecognitionPoints`): the touch-down point, then each point more than a sixth of a key width from the last kept one, with times from touch-down, sent as one gesture with the true previous word.
- **Not modelled:** the keyboard's check that a touch is a swipe rather than a tap (synthetic swipes are always fast enough), overshoot past the last key, and swipes that start or end on the wrong key.
- **Measurements:** top 1 and top 3 (the strip), and the decode time per swipe on this computer (median and 95th percentile). The phone's time is measured separately in the keyboard.
- **Tuning:** on the computer only, the decoder's weights can be overridden with environment variables named after them, `FLOWTYPE_GESTURE_LANGUAGE_WEIGHT` and so on (`gesture_policy.cpp`); the app always uses the built-in values.

```bash
tools/typing-eval/swipe-eval.sh dict-local/eval-text/tatoeba.txt 3000 1 DICT...
JAVA_OPTS=-Dtypingeval.layout=split-dup tools/typing-eval/swipe-eval.sh dict-local/eval-text/tatoeba.txt 3000 1 DICT...
```

### 2026-12-20: Futhok's gesture decoder (task 10b)
`leipzig` dictionary, seed 1. The weights were tuned on the first 1,000 everyday sentences; the news set was not used for tuning. Decode times are this computer's (one core).

| Test set | Layout | Swiped words | Top 1 | Top 3 | Decode median / 95th percentile |
| --- | --- | --- | --- | --- | --- |
| Everyday | cover | 21,063 | 94.6 | 98.0 | 1.3 / 7.0 ms |
| Everyday | split | 21,063 | 94.2 | 97.9 | 2.1 / 12.4 ms |
| Everyday | split-dup | 21,063 | 94.1 | 97.5 | 2.2 / 12.9 ms |
| News | cover | 26,531 | 94.7 | 97.5 | 1.7 / 9.5 ms |
| News | split-dup | 26,531 | 93.6 | 96.9 | 1.4 / 5.4 ms |

The last row is after skipping the straight-line check for candidates that cannot win, which halved decode times without changing any result. Most remaining misses are pairs whose paths nearly coincide, where the language model decides: "three" and "the", "they" and "the", "if" and "of".

### 2026-12-20: retuned on the owner's real swipes (task 10d)
The owner swiped all 500 practice words on the cover screen. On those, the 10b weights got 40.6% top 1: the decoder charged every bend between two letters heavily, and real fingers bend far more than synthetic ones, so words that stopped early and skipped the rest of the stroke won ("achievements" came out as "a"), as did acronyms and junk entries that fit a fragment. Two changes, with the weights tuned on the even-numbered words and checked on the odd ones:
- **Weights:** bends are free up to half a key width from the straight line, and cost 4 (was 24) per key width squared beyond; ending before the stroke does costs up to 10 (was 3); the language cost counts 12 (was 8). At 16 the owner's swipes scored 0.2 points higher, but a perfectly drawn "hello" lost to the commoner "help", so 12 it is.
- **Acronyms:** a capital right after another capital costs 2, so acronyms like "SMS" rank lower while "Tom" and "I" are unaffected (a cost on every capital lowered synthetic top 1 by 1.6 points through names).

| Swipes | Words | Top 1 before | Top 1 after | Top 3 before | Top 3 after |
| --- | --- | --- | --- | --- | --- |
| Owner, tuning half | 250 | 36.8 | 81.2 | 42.0 | 90.0 |
| Owner, held-out half | 250 | 44.4 | 84.4 | 49.6 | 90.8 |
| Owner, all (cover) | 500 | 40.6 | 82.8 | 45.8 | 90.4 |
| Synthetic everyday, cover | 21,063 | 94.6 | 90.9 | 98.0 | 96.9 |
| Synthetic everyday, split | 21,063 | 94.2 | 88.9 | 97.9 | 95.9 |
| Synthetic everyday, split-dup | 21,063 | 94.1 | 88.4 | 97.5 | 95.4 |
| Synthetic news, cover | 26,531 | 94.7 | 91.9 | 97.5 | 96.2 |
| Synthetic news, split-dup | 26,531 | 93.6 | 89.6 | 96.9 | 95.0 |

Of the owner's misses, those that came out three or more letters shorter fell from 203 to 17, and capitalised ones from 107 to 13. Synthetic swipes lose about 4 points because they bend less than a finger does; the real swipes decide. Decode times stay at 1 to 2 ms median, 3 to 5 ms at the 95th percentile on this computer; a wider search (400 or 800 partial words) gained 0.4 points and was left out. What remains: near paths the language model decides (form/firm, bit/but, dove/dive), a few long words that still collapse ("archbishop" to "a"), and junk dictionary entries ("cking", "Direxion", "Aptiv"). The owner's swipes were all on the cover screen and without a previous word, so the main screen and next-word context are not yet measured on real swipes.

### 2026-12-20: the dictionary without fragments and thinly vouched words
The rebuilt `leipzig` dictionary (docs/DICTIONARY.md: pieces glued to digits or symbols are no longer counted, and 2,954 thinly vouched words are left out; 154,194 words to 151,005) against the one shipped before, seed 1:

| Measurement | Before | After |
| --- | --- | --- |
| Everyday: keystrokes saved / next word top 3 | 35.05 / 20.48 | 35.12 / 20.57 |
| Everyday: typos fixed / miscorrected / word accuracy after | 86.96 / 5.74 / 99.03 | 87.05 / 5.64 / 99.04 |
| News: keystrokes saved / next word top 3 | 38.43 / 21.92 | 38.51 / 21.93 |
| News: typos fixed / miscorrected / word accuracy after | 90.48 / 2.78 / 99.16 | 90.54 / 2.91 / 99.17 |
| Owner's swipes: top 1 / top 3 | 82.8 / 90.4 | 82.8 / 90.6 |
| Synthetic swipes, everyday cover: top 1 / top 3 | 90.9 / 96.9 | 90.9 / 96.9 |
| Synthetic swipes, news cover: top 1 / top 3 | 91.9 / 96.2 | 91.8 / 96.2 |

Within noise everywhere; the gain is fewer junk words in the strip, which these sets rarely reach.

### 2026-12-21: long words that collapse (task 10 tuning)
A word that ended before the stroke did paid at most 10, however much stroke was left, so a long swipe could come out as a short word that stops early ("archbishop" and "accountability" as "a"). Now each key width of stroke left over beyond the first costs 2 more (`FLOWTYPE_GESTURE_END_SKIP_PER_KEY`). Tuned on the even-numbered practice words (0, 1, 2, 4 and 8 tried; 2 and 4 tie), checked on the odd ones; the shipped `leipzig` dictionary, seed 1. Replay can now take one half: `JAVA_OPTS=-Dswipereplay.half=even` (or `odd`).

| Swipes | Words | Top 1 before | Top 1 after | Top 3 before | Top 3 after |
| --- | --- | --- | --- | --- | --- |
| Owner, tuning half | 250 | 80.8 | 82.4 | 90.0 | 92.0 |
| Owner, held-out half | 250 | 84.8 | 85.6 | 91.2 | 92.4 |
| Owner, all (cover) | 500 | 82.8 | 84.0 | 90.6 | 92.2 |
| Synthetic everyday, cover | 21,063 | 90.86 | 90.86 | 96.88 | 96.88 |
| Synthetic everyday, split-dup | 21,063 | 88.43 | 88.45 | 95.31 | 95.33 |
| Synthetic news, cover | 26,531 | 91.83 | 91.83 | 96.23 | 96.24 |

Fixed: accountability, conspiracy, experience, macrophages; infinitive, description and inoperable now reach the strip. Decode times are unchanged (1.6 ms median, 3.5 ms at the 95th percentile on this computer).

Tried and left out: a cost for words that start with a capital (names). On the owner's swipes, which have no names, a cost of 4 added 0.4 points top 1 and 1.4 top 3, but synthetic everyday text, which has names like "Tom", lost 3.6 points top 1; a cost of 1 lost 0.9 for 0.2. Names stay as they are. What remains is mostly near paths the language model decides (form/firm, bit/but, strong/string, some/zone) and a few swipes that seem to start off the first letter ("archbishop", "procedure").

### 2026-12-21: main-screen swipes, and a wider search (task 10 tuning)
The owner swiped the 500 words again on the unfolded phone in landscape (split keyboard, phone flat on a desk, deliberately loose; 499 usable). Two values changed: the search keeps 300 partial words a round instead of 200 (`MAX_CACHE_DIC_NODE_SIZE`), and stroke left over after a word costs 4 for the first key width instead of 10 (`END_SKIP_COST`). Tuned on the even-numbered words, checked on the odd ones.

| Swipes | Words | Top 1 before | Top 1 after | Top 3 before | Top 3 after |
| --- | --- | --- | --- | --- | --- |
| Main landscape, tuning half | 250 | 54.0 | 57.6 | 63.2 | 68.0 |
| Main landscape, held-out half | 249 | 54.6 | 56.2 | 62.6 | 66.7 |
| Cover, tuning half | 250 | 82.4 | 84.4 | 92.0 | 93.6 |
| Cover, held-out half | 250 | 85.6 | 86.8 | 92.4 | 94.8 |
| Synthetic everyday, cover | 21,063 | 90.86 | 92.44 | 96.88 | 97.58 |
| Synthetic everyday, split-dup | 21,063 | 88.45 | 90.90 | 95.33 | 96.98 |
| Synthetic news, cover | 26,531 | 91.83 | 93.16 | 96.24 | 96.88 |

Decode time rises by about a quarter on this computer (split-dup median 1.4 to 1.8 ms); not measured on the phone.

Why the main screen is lower: before this change, words on one half scored 82.5% (40 words) and words crossing the gap 51.9% (459). Letters on the left half are hit as closely as on the cover, but on the right half the stroke falls short, towards the gap: the median miss at a last letter is 0.71 of a key against 0.35 on the cover. Accuracy also fell from 63% in the first hundred words to 48% in the last. How much is loose aim and how much the split layout, one loose sitting cannot tell.

Tried and left out: letting the stroke bend more, everywhere or only on long reaches (every value was worse on both screens), and a language weight of 14 (gains on the swipes, loses 0.4 on synthetic text).

### 2026-12-22: the tilted split keyboard
Synthetic swipes that run straight over turned halves (`-Dtypingeval.tilt=DEGREES`), turned back into the straight layout by the keyboard's own code (`TiltMath`) before the engine sees them. Layout `split-dup`, seed 1, shipped dictionary.

| Tilt | Everyday top 1 | Everyday top 3 | News top 1 | News top 3 |
| --- | --- | --- | --- | --- |
| 0° | 90.90 | 96.98 | 91.70 | 96.32 |
| 5° | 90.94 | 97.19 | 91.84 | 96.54 |
| 10° | 91.05 | 97.08 | 92.01 | 96.57 |
| 15° | 89.41 | 96.64 | 90.40 | 96.00 |

A straight swipe across the middle becomes a bent one in the straight layout, which starts to cost at 15°. Giving the engine the turned keys and the touches as they are (`-Dtypingeval.turnedkeys=true`) scores 90.74 / 97.19 on everyday text at 15°. Left out for now: it needs a second set of key positions in the engine. No real swipes on turned keys are recorded yet; swipe practice saves them as their own screen ("main-tilted").

### 2026-12-22: the number row
Futhok's optional row of numbers above the letters (`-Dtypingeval.numberrow=true`), everyday sentences, seed 1, the shipped dictionary. Swipes: 3,000 sentences; taps: 1,000.

| Layout | Row | Swipe top 1 / top 3 | Typo words | Fixed | Word accuracy after |
| --- | --- | --- | --- | --- | --- |
| cover | off | 92.44 / 97.58 | 5.07 | 85.55 | 98.92 |
| cover | on, as first built | 92.17 / 97.53 | 5.15 | 84.12 | 98.84 |
| cover | on, as shipped | 92.43 / 97.58 | 5.10 | 85.07 | 98.89 |
| split-dup | off | 90.90 / 96.98 | 4.47 | 89.07 | 99.15 |
| split-dup | on, as first built | 90.56 / 96.97 | 4.52 | 87.94 | 99.10 |
| split-dup | on, as shipped | 90.90 / 96.98 | 4.47 | 89.07 | 99.15 |

- **Swipes:** the engine weighed the numbers against the letters below. They are now left out of the keys it sees (`ProximityInfo.isForEngine`).
- **Taps:** a word with a number in it is never autocorrected, so a tap a little too high spoiled the word. In the middle of a word the bottom tenth of a number's key now counts as the letter below (`TapTargets.slip`); at the start of a word and after another number it doesn't.
- **The owner's own taps** ("Real taps", made without the row): 1 of 778 on the top row of letters was above it, where a number would be.

## Test text
Neither set was used to build any dictionary; `tools/typing-eval/make_test_sets.py` also removes any sentence that appears in the Leipzig training corpora, and duplicates. Sentences with digits, symbols or letters outside a to z are left out, as are sentences under three words.
- **Everyday:** [Tatoeba](https://tatoeba.org/en/downloads) English sentences, CC BY 2.0 FR. Short sentences close to what people type on a phone. 3,000 sentences.
- **News:** Leipzig's `eng_news_2023_10K`, CC BY 4.0, from a year no dictionary used. 1,500 sentences, about as many words as the everyday set.

Both go in `dict-local/eval-text/` (gitignored).

### Real swipes (task 10d)
Synthetic swipes cannot show how a real finger cuts corners, overshoots or starts on the wrong key, so the decoder is also measured on the owner's own swipes of prompted words.
- **Recording:** debug builds have a second launcher icon, "Futhok swipe practice". It shows one word at a time from `app/src/debug/res/raw/swipe_practice_words.txt` and the owner swipes it with Futhok's keyboard. The list is 500 words from the Leipzig counts, without possibly offensive ones (`make_practice_words.py`): 250 from the 500 most frequent words, 150 from ranks 500 to 5,000 and 100 from ranks 5,000 to 30,000, shuffled. It picks up where it left off, so sittings can be any length, on either screen. "Redo previous" discards the last swipe and asks again; "Skip" moves on; a tapped word is not saved and is asked again. When the list is done, "Start again (another screen)" begins a new round: each swipe is saved with its round, and the replay keeps every round's swipes, grouped by the keyboard they were swiped on.
- **What is saved:** the keyboard (`dev.flowtype.ime.SwipeRecorder`) saves a swipe only in debug builds and only in this screen's field, which names the prompted word in its `privateImeOptions` and must belong to Futhok's own app. Each line of `files/swipe-practice.jsonl` in the app's private storage holds the prompted word and its place in the list, the points the decoder got (x, y, ms from touch-down), the keys the engine got (code and rectangle), the keyboard's size and the screen (cover or main). Nothing typed anywhere else is saved. The file stays on the phone until pulled over USB into the gitignored `eval-local/`.
- **Replay:** `swipe-replay.sh` decodes each word's last swipe on the computer's engine, on the keyboard it was recorded on, without a previous word, and prints top 1, top 3 and decode time per screen; `--errors` lists the misses. A screen whose keys were moved between sittings is replayed as its own layout ("cover 2").

```bash
adb exec-out run-as dev.flowtype.app cat files/swipe-practice.jsonl > eval-local/swipes.jsonl
tools/typing-eval/swipe-replay.sh eval-local/swipes.jsonl ime/src/dictionary/res/raw/main_en.dict --errors
python3 tools/typing-eval/make_practice_words.py app/src/debug/res/raw/swipe_practice_words.txt dict-local/offensive/en dict-local/counts/*.pkl.gz
```

## Running
```bash
python3 tools/typing-eval/make_test_sets.py dict-local/eval-text/tatoeba.txt dict-local/eval-text/tatoeba.tsv dict-local/leipzig/*/*-sentences.txt
python3 tools/typing-eval/make_test_sets.py dict-local/eval-text/news2023.txt dict-local/eval-text/leipzig/eng_news_2023_10K/eng_news_2023_10K-sentences.txt dict-local/leipzig/*/*-sentences.txt
tools/typing-eval/typing-eval.sh dict-local/eval-text/tatoeba.txt 3000 1 DICT...
tools/typing-eval/typing-eval.sh dict-local/eval-text/news2023.txt 1500 1 DICT...
```
The arguments are the sentences, how many to use, the touch-noise seed, and one or more dictionaries. One dictionary takes about 5 minutes per set on one core; run dictionaries in parallel for speed. Tests: `./gradlew :typing-eval:test` and `python3 -m unittest discover -s tools/typing-eval`.

## Results
### 2026-12-20: the old dictionary and task 4's three candidates
Seed 1. Percentages; "fixed", "left", "miscorrected" and "in strip" are shares of typo words, "false corrections" of correctly typed words. Typos hit 5.1% of words in the everyday set and 5.7% in news, about 1.2% of letters.

**Everyday (Tatoeba, 3,000 sentences, 23,249 words)**
| Dictionary | Keystrokes saved | Next word top 1 | Top 3 | Fixed | Left | Miscorrected | In strip | False corrections | Word accuracy after |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Old AOSP (2014) | 27.5 | 0 | 0 | 85.6 | 9.5 | 4.9 | 97.8 | 0.30 | 98.97 |
| leipzig | 35.1 | 10.7 | 20.5 | 87.0 | 7.3 | 5.7 | 98.7 | 0.32 | 99.03 |
| wordfreq | 35.4 | 10.8 | 20.1 | 87.3 | 7.1 | 5.6 | 98.8 | 0.26 | 99.11 |
| blend | 35.1 | 10.8 | 20.1 | 87.2 | 7.2 | 5.6 | 98.8 | 0.32 | 99.05 |

**News (Leipzig 2023, 1,500 sentences, 27,825 words)**
| Dictionary | Keystrokes saved | Next word top 1 | Top 3 | Fixed | Left | Miscorrected | In strip | False corrections | Word accuracy after |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Old AOSP (2014) | 31.5 | 0 | 0 | 88.6 | 8.8 | 2.7 | 96.4 | 0.46 | 98.91 |
| leipzig | 38.4 | 13.4 | 21.9 | 90.5 | 6.8 | 2.8 | 98.2 | 0.31 | 99.16 |
| wordfreq | 37.8 | 13.6 | 22.2 | 90.4 | 6.9 | 2.7 | 98.2 | 0.34 | 99.13 |
| blend | 38.1 | 13.4 | 22.0 | 90.5 | 6.7 | 2.8 | 98.2 | 0.35 | 99.13 |

- Every candidate beats the old dictionary on keystrokes saved (+7 points), next-word prediction (the old one has none) and word accuracy after autocorrection. Miscorrections are slightly up on everyday text (5.7% of typos against 4.9%, about 0.04% of all words).
- The three candidates differ by less than a point everywhere, within noise: a point of "fixed" is about 12 words. By the rule set in task 4, `leipzig` wins for its simpler license.
- The first build of the candidates fixed only 69% of typos on everyday text and miscorrected 15%: web text's typos and short acronyms ("thw", "TP") counted as words. The typo filter in docs/DICTIONARY.md fixed that; these numbers are after it. Marking offensive words from the LDNOOBW list afterwards left every number unchanged.

### 2026-12-20: the split layout and its duplicate g and v (task 6)
Everyday set, seed 1, the shipped `leipzig` dictionary. LatinIME's engine kept only one key per letter, so a touch on the second g or v was scored by its distance to the first. The engine now keeps every copy and uses the nearest one ("LatinIME: score letters with duplicate keys by the nearest copy").

| Layout | Engine | Typo words | Fixed | Left | Miscorrected | In strip | False corrections | Word accuracy after |
| --- | --- | --- | --- | --- | --- | --- | --- | --- |
| cover | before | 5.13 | 87.0 | 7.3 | 5.7 | 98.7 | 0.32 | 99.03 |
| cover | after | 5.13 | 87.0 | 7.3 | 5.7 | 98.7 | 0.32 | 99.03 |
| split | after | 4.71 | 87.1 | 7.4 | 5.5 | 98.5 | 0.37 | 99.04 |
| split-dup | before | 4.59 | 85.7 | 8.6 | 5.7 | 98.9 | 0.38 | 98.98 |
| split-dup | after | 4.59 | 85.9 | 8.5 | 5.6 | 99.0 | 0.38 | 98.99 |
| split-dup, bottom right row a quarter key left (wider Delete) | after | 4.57 | 86.1 | 8.3 | 5.6 | 99.0 | 0.38 | 99.00 |

- The cover layout has no duplicates and its numbers are identical to the digit, as are prediction's (35.1 / 10.7 / 20.5).
- With the duplicates, the engine change fixes 0.2 points more typos and miscorrects 0.1 fewer: about 2 words of 1,070 typo words. Small, because the copies are only a key apart, so the old distances were seldom far off.
- The extra keys cost a little: of typo words, 1.2 points fewer are fixed than on the split without them. As a share of all words that is 0.05 points, since the typist also makes slightly fewer typos (4.59% of words against 4.71%). Word accuracy after autocorrection is the same within noise. Whether the shorter reach is worth it is for use on the phone to tell.

### 2026-12-25: Spanish, a trial dictionary (Phase 10 task 1)
A trial `main_es_leipzig.dict` built by the English rules from Tatoeba's Spanish sentences alone (docs/DICTIONARY.md, "Other languages"): 107,890 words, 64,532 next-word pairs, 0.9 MB. Beside it, AOSP's 2014 Spanish word list as a dictionary (236,193 words, no next-word pairs). Test text: 3,000 of 6,000 Tatoeba sentences kept out of the counts, 21,881 words. Tatoeba is short everyday sentences, many of them alike, so sentences kept out are still close to those counted: **these numbers flatter the dictionary.** There is no news set, since Leipzig's site was down.

```bash
T=dict-local/eval-text/es/tatoeba.txt; D=dict-local/build/main_es_leipzig.dict
TYPING_EVAL_OPTS="-Dtypingeval.locale=es -Dtypingeval.layout=cover-es" tools/typing-eval/typing-eval.sh $T 3000 1 $D
JAVA_OPTS="-Dtypingeval.locale=es -Dtypingeval.layout=split-es" tools/typing-eval/swipe-eval.sh $T 3000 1 $D
```

| Taps | Trial, cover | Trial, split | AOSP list, cover | AOSP list, split |
| --- | --- | --- | --- | --- |
| Keystrokes saved | 40.2% | 40.2% | 26.2% | 26.1% |
| Next word first / in three | 13.5 / 22.7% | 13.5 / 22.7% | none | none |
| Words with a slip | 5.3% | 5.3% | 5.3% | 5.3% |
| Slips fixed / left / made another word | 91.5 / 3.1 / 5.4% | 91.2 / 2.8 / 6.1% | 86.2 / 5.5 / 8.3% | 85.2 / 5.7 / 9.1% |
| Right words changed | 0.37% | 0.38% | 2.00% | 2.06% |
| Words that need an accent added | 12.1% | 12.2% | 12.1% | 12.2% |
| Accents added by autocorrect | **61.2%** | 61.8% | 49.7% | 50.0% |
| Accented word among the three suggestions | 96.6% | 96.6% | 96.5% | 96.6% |
| Words right before / after correction | 82.6 / **94.5%** | 82.5 / 94.6% | 82.6 / 91.5% | 82.5 / 91.4% |

| Swipes (21,063 words) | First choice | In three | Median / 95th percentile |
| --- | --- | --- | --- |
| Trial, cover | 91.4% | 96.3% | 2.0 / 7.7 ms |
| Trial, split | 89.8% | 95.5% | 2.5 / 9.0 ms |
| Trial, split tilted 8 degrees | 90.1% | 95.5% | 2.4 / 8.3 ms |
| AOSP list, cover | 85.3% | 93.6% | 2.1 / 7.9 ms |
| AOSP list, split | 82.8% | 92.4% | 2.5 / 9.1 ms |

- **Slips are fixed about as well as in English** (91.5% against 90.9% on 1,500 English everyday sentences run the same day with the same settings), and right words are left alone.
- **Accents are what is missing.** One word in eight needs one. Where the plain spelling is not a word ("tambien", "aqui", "dia"), autocorrect adds it every time. Where both spellings are words, it never does: está 0 of 126, qué 0 of 121, él 0 of 121, cómo 0 of 37, dónde 0 of 33, and so on for quién, mí, sé, tú, estás, sí. Those 99 words are the whole gap: 846 of the 1,995 accents in the listing. The other way round is rare: an accent was put on a word that has none 16 times in 17,388.
- **Words right after correction: 94.5%, against 99.4% in that English run.** Nearly all of the difference is those accents.
- **Dropping the plain twin helps where one spelling is rare.** The first build kept the old list's "mas", "ingles", "tenia" and "medico", and added 51.4% of accents; leaving out a plain word whose accented twin is 20 times as likely brought that to 61.2%, with nothing else moved.
- **Next:** the pairs where both are common need the word before to decide ("esta casa", "está aquí"). The keyboard has the next-word pairs for that but no rule that uses them between accent twins. That is a rule to design and measure in task 2, not a job for a language model.

### 2026-12-25: accent twins (Phase 10 task 2)
`AccentTwins` is that rule. When a typed dictionary word has a twin that differs only by accents, the keyboard compares how likely each is after the word before, and changes to the twin if it is likelier by 5 steps of the dictionary's scale. A spelling not seen after that word counts as 45 steps less likely than by itself. With neither seen there, or no word before, the twin must be 20 steps likelier by itself. An accent is only added, never taken off, and a name with a capital is never chosen. `-Dtypingeval.accenttwins=false` measures without it; `accentneed`, `accentnopair` and `accentalone` try other thresholds.

For the rule the dictionary now keeps every next-word pair that ends in a twin and was seen twice, also where the pair is rarer than the word alone (71,555 pairs instead of 64,532, 1.0 MB). Before that, a pair the builder had dropped looked the same as one never seen.

The thresholds were chosen on the other 3,000 kept-out sentences; these numbers are from the same 3,000 as above.

| Taps | Cover, rule off | Cover, rule on | Split, rule off | Split, rule on |
| --- | --- | --- | --- | --- |
| Accents added by autocorrect | 61.2% | **76.6%** | 61.8% | 76.8% |
| Right words changed | 0.37% | 0.55% | 0.38% | 0.57% |
| Words right after correction | 94.5% | **96.3%** | 94.6% | 96.2% |
| Slips fixed | 91.4% | 91.4% | 90.9% | 90.9% |

- **English is untouched:** identical on 1,500 everyday sentences (cover) and 1,500 news sentences (split) with the rule on and off.
- **Swipes don't use the rule** and are as before: 91.4% first choice on the cover layout, 89.8% split.
- **The cost:** an accent was put on a word that has none 48 times in 17,388, against 16 without the rule.
- **The thresholds are a choice.** On the tuning half, going by the commoner spelling even with no word before (`accentalone=1`) got 96.7% of words right instead of 96.3%, but changed 1.0% of right words instead of 0.5%. The stricter setting is in, since a right word changed is worse than an accent left off.
- **What is left is mostly the start of a sentence:** él 10 of 121 right, qué 32 of 121, cómo 12 of 37, dónde 12 of 33. "Él" or "El", "Qué" or "Que" as a first word depends on what comes after it, which the keyboard does not know when the word is finished. The dictionary format has no place for "first word of a sentence" either. Then está, 88 of 126: the trial dictionary's counts are thin.
- **A word taken back stays as typed.** If the keyboard writes "está" and the user undoes it, "esta" is a kept word from then on (`KeptWords`), so the rule never touches it again.

## Real taps
Finds out whether tap targets that follow the user's finger would help, and how fast they should adapt. The aim is a keyboard that learns this from everyday typing, with no training; the practice is only for measuring.

1. On the phone, open **Futhok typing practice** (debug builds) and type the 26 sentences, about 4 minutes, once on each of the Fold's screens. Each screen keeps its own place. The field has no suggestions or corrections, so every tap is seen as it landed.
2. The keyboard saves each sentence's taps in the app's private files (`TapRecorder`), only in that field. Copy them: `adb shell run-as dev.flowtype.app cat files/tap-practice.jsonl > eval-local/taps.jsonl`
3. `python3 tools/typing-eval/tap_replay.py eval-local/taps.jsonl app/src/debug/res/raw/tap_practice_sentences.txt`

What was typed is lined up with the sentence to know which key each tap meant. The replay learns where the finger lands compared with the middle of the keys: one average for the whole keyboard and one for each part of it, holding back while there is little evidence. Each sentence is judged with what was learned from the ones before it, never from itself. It prints the missed keys before and after, and how many hits the shift broke.

The owner's taps on the Fold7 (2026-12-22, 26 sentences on each screen, the inner one held sideways):

| Screen | Letters | Lands | Wrong letters | Knowing the sentence | As in everyday typing | Spacebar |
| --- | --- | --- | --- | --- | --- | --- |
| Outer | 765 | 15% of a key low, 6% right | 68 (8.9%) | 55 (7.2%) | 59 (7.7%) | 6 missed, before and after |
| Inner | 765 | about a third of a key low | 96 (12.6%) | 46 (6.0%) | 46 (6.0%) | 1 missed, before and after |

"As in everyday typing" learns only from words with at most one wrong letter. The replay finds the same key as the phone did for 763 of 765 letters on each screen. Three things it showed: the gap under a key belongs to that key (splitting it had made the gain look far bigger), shifting taps on the spacebar would have broken it (1 miss became 18), and the result hardly depends on the settings or the order of the sentences. It is one person and one sitting, before autocorrect, which fixes some of these letters anyway.

### Real taps, word by word
What the engine makes of the same recording, as the keyboard would at each space bar:
```
python3 tools/typing-eval/tap_words.py eval-local/taps.jsonl app/src/debug/res/raw/tap_practice_sentences.txt > words.tsv
./gradlew -q :typing-eval:installDist
java -Djava.library.path=tools/typing-eval/build/host-jni --enable-native-access=ALL-UNNAMED -cp 'tools/typing-eval/build/install/typing-eval/lib/*' dev.flowtype.typingeval.TapWordsMain words.tsv ime/src/dictionary/res/raw/main_en.dict
```
Each word gets the letters its taps hit and the places they landed, both with the shift learned from the sentences before. Sentences with a tap too many or too few are left out. `-Dtypingeval.show=true` lists the words that ended wrong, `-Dtypingeval.threshold=VALUE` tries another autocorrect threshold, and for the test sets `-Dtypingeval.sigma=X,Y` another spread of touches: `0.27,0.18` gives the share of wrong letters and words that the owner's taps have, where the default (0.2 by 0.15) gives a quarter of it. Results: docs/phases/phase-9.md.

### Tune-up
"Tune it now" on the Typing & Swiping page, under "Adapt to Where You Tap", and the last step of setup let the user do the learning in one go (`TapTuning`): ten sentences on each screen, about a minute and a half. It writes to the same averages as everyday typing, which goes on from there. Checked on the owner's taps above, learning from those ten sentences and counting wrong letters in the 16 others:

| Sentences | Outer | Inner |
| --- | --- | --- |
| none | 7.9% | 12.0% |
| 3 | 6.2% | 5.8% |
| 5 | 6.6% | 5.4% |
| 10 | 6.2% | 4.1% |

### 2026-12-22: "i" and "id"
The owner noticed that "i" often stayed "i" and "id" became "ID". LatinIME never corrects one-letter words without an allow-list, and "ID" matches "id" letter for letter, so "I'd" never won. `FirstPerson` now makes "i" "I", and "id" "I'd" at the start of a sentence, after a comma, or after a word that "I" usually follows; anywhere else it is "ID" as before.

- **On text the word list was not made from** (each of four corpora judged by the other three, by the word before): 92.3% of "I'd" come out right, 0% before, and 94.9% of "ID" stay "ID", 100% before. Most of the lost ones follow "and" or "that", where "I'd" is far commoner.
- **Everything else:** the everyday numbers are the same as before to the last digit shown (keystrokes saved 35.12, next word top 3 20.57, typos fixed 87.05, miscorrected 5.64, word accuracy after 99.04). With and without the rule, 700 everyday and 700 news sentences give the same numbers throughout. They skip one-letter words and words with an apostrophe, so they show only that nothing else moved.
- **Still left as typed,** because they are words too: "ill", "cant", "wont", "whats", "hows", "lets", "wed", "its", "were", "well". "im", "ive", "dont" and the like were already corrected.

### 2026-12-22: other missing apostrophes
`FirstPerson` became `Apostrophes`, which also corrects "cant", "wont", "whats" and "hows" always, and "ill", "hell", "shed", "shell", "wed" and "lets" by the word before.

By the word before, on corpora the lists were not made from (sentence starts not counted):

| Typed | Contraction fixed | Plain word kept |
| --- | --- | --- |
| id | 92.3% | 94.9% |
| ill | 74.6% | 95.7% |
| hell | 52.1% | 99.2% |
| shed | 64.1% | 97.0% |
| shell | 59.9% | 98.7% |
| wed | 95.7% | 95.5% |
| lets | 64.6% | 97.2% |

- **All of the evaluation texts, sentence starts included:** 936 of 977 of these contractions are fixed in the everyday sentences and 139 of 148 in the news. 7 plain words change, one of them a real "he cant" typo; 57 stay.
- **Usual numbers, 500 sentences each, with and without the rule:** everyday the same throughout; news the same but for miscorrections of finished words (0.31% to 0.33%) and word accuracy after (99.13 to 99.11).
- **Left alone:** "its", "were" and "well". The word before tells them from "it's", "we're" and "we'll" too rarely: at most 58%, 40% and 34% could be fixed, and those plain words are very common.
