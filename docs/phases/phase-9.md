# Phase 9: Typing accuracy

**Status: in progress. Started by the owner on 2026-12-24:** "Let's see how far we can go without the neural network. Ultimately, I think we can do better than Gboard and FUTO, and if that requires neural models, no problem. We can still keep it offline and private." (docs/DECISIONS.md)

**Aim:** more words right after the space bar, on the owner's real taps first, without more wrong changes to words that were typed as meant.

## Where it stands (task 1, 2026-12-24)
The owner's recorded taps (docs/TYPING_EVAL.md, "Real taps"), word by word through the engine the keyboard ships, with the tap shift it learns:

| Screen | Words | Typed wrong | Fixed | Right in the end |
| --- | --- | --- | --- | --- |
| Outer | 168 | 37 (22%) | 26 | 92.9% |
| Inner, sideways | 159 | 33 (21%) | 25 | 95.0% |

What it showed:
- **The test sets were far too kind.** They draw touches with a spread of 0.2 keys across; the owner's is 0.29, after taking out where each key's taps land on average. A fifth of real words have a wrong letter, against a twentieth in the test sets, and 70 to 76% get fixed, not 87%.
- **A tap model for each key adds little** to the 16 areas the keyboard already learns: 55 wrong letters become 53 on the outer screen and 46 become 41 on the inner. Knowing each key's average in advance would only reach 49 and 35. What is left is scatter, nearly all onto the neighbour in the same row, which no tap model removes. Not built.
- **The engine nearly always knows the answer.** For all 70 words typed wrong, the word meant was among the three suggestions. Of the 20 that ended wrong:
  - 9 were not words, with the right word ranked first, and were left alone ("pivj" for "pick"): autocorrect didn't dare. All have two or more wrong letters.
  - 5 were other real words, which are never changed ("cab" for "can", "gone" for "home"), with the right word ranked second.
  - 3 became a wrong word ("tive" to "five").
  - 3 are capitals the practice sentences leave out ("friday"), not mistakes.
- **A bolder autocorrect** (threshold 0.067 for 0.185) fixes all 9 on the owner's taps and breaks nothing there: 92.9% becomes 96.4% and 95.0% becomes 96.9%. On the test sets, with the owner's spread, it gains less and changes twice as many words that were typed as meant:

| Test set, spread 0.29 x 0.19 | Threshold | Fixed | Miscorrected | False corrections | Word accuracy after |
| --- | --- | --- | --- | --- | --- |
| Everyday | 0.185 (shipped) | 83.6 | 6.5 | 0.30 | 94.96 |
| Everyday | 0.12 | 85.4 | 7.2 | 0.44 | 95.39 |
| Everyday | 0.067 | 85.8 | 7.4 | 0.58 | 95.40 |
| News | 0.185 (shipped) | 87.9 | 3.9 | 0.28 | 95.82 |
| News | 0.12 | 89.5 | 4.2 | 0.48 | 96.21 |
| News | 0.067 | 89.7 | 4.4 | 0.63 | 96.18 |

With the old spread of 0.2 the bolder thresholds are slightly worse (98.97 becomes 98.78 on Everyday), which is why upstream's default looked right until now. Nothing is changed in the keyboard yet.

It is one person, one sitting and 327 words, so single numbers are rough; that the engine has the right word and doesn't use it is not.

## Tasks
Each starts when the owner says so, and reports the numbers above, measured the same way.

1. **Measure real taps word by word.** Done: `tools/typing-eval/tap_words.py` and `TapWordsMain`.
2. **Autocorrect that weighs the taps.** Change a word that isn't one when the taps fit the correction, and leave a word the dictionary lacks alone when its taps were on target, as a name typed with care is. A threshold alone can't tell these apart. Also the test sets' spread, set to what real taps show.
   - **Status: built (2026-12-24); not on the Fold7 yet.** `./gradlew check` passes.
   - **The measure** (`TapFit.gap`): over the letters in which the typed word and the correction differ, how much further each tap is from the correction's key than from the key it hit, in key sizes, squared and averaged. 0 is a tap on the border between the two keys, 1 a tap in the middle of the typed key with the other key next to it. On the tuning set, corrections to the word meant mostly have a gap under 0.45 (nine in ten); changes to a word typed as meant mostly over 0.57 (nine in ten).
   - **The rule** (`TapFit.threshold`, used in `Suggest`): up to a gap of 0.3 the first suggestion is taken whatever its score; from 0.6 on the threshold is 0.25 instead of 0.185; evenly in between. Corrections of another length, taps without a place (a screen reader, a hardware keyboard) and swipes are judged as before, and so is everything when autocorrect is off.
   - **Tuned** on 3,000 everyday sentences with touches spread 0.27 by 0.18 keys, which gives the owner's rates (6.1% of letters and 23% of words wrong; theirs 6.1% and 22%). Checked on other touches, the news set, the split layout and the old spread, none used for tuning:

| Test set | Spread | Fixed | Miscorrected | False corrections | Word accuracy after |
| --- | --- | --- | --- | --- | --- |
| Everyday, cover | 0.27 x 0.18 | 84.5 to 85.7 | 6.3 to 6.2 | 0.28 to 0.07 | 96.25 to 96.67 |
| News, cover | 0.27 x 0.18 | 88.8 to 89.6 | 3.8 to 3.7 | 0.30 to 0.21 | 96.88 to 97.17 |
| Everyday, split-dup | 0.27 x 0.18 | 86.5 to 87.2 | 6.1 to 6.2 | 0.32 to 0.04 | 96.87 to 97.23 |
| Everyday, cover | 0.2 x 0.15 (as before) | 87.1 to 87.5 | 5.6 to 5.6 | 0.32 to 0.08 | 99.04 to 99.29 |
| News, cover | 0.2 x 0.15 (as before) | 90.5 to 90.7 | 2.9 to 2.8 | 0.32 to 0.25 | 99.16 to 99.23 |

   - Keystrokes saved and next-word prediction are unchanged (35.12 / 20.57 and 38.51 / 21.93).
   - **The owner's taps:** outer screen 92.9% to 95.8% right in the end (5 more words fixed, of the 6 non-words that were left); inner screen 95.0%, unchanged: its three leftovers have taps further from the keys meant (gaps 0.5 to 0.8), and one has a letter from the other half of the keyboard. Nothing got worse on either.
   - Against the plain bolder threshold of task 1: that fixed 3 more of the owner's words, but doubled false corrections where this cuts them to a quarter or less on everyday text.
3. **Real words typed for other real words** ("cab" for "can"): never changed today. Needs the words around it: longer context in the word model, and a look back at the word before once the next is typed.
   - **Status: the first part is built (2026-12-24), with the word before only; not on the Fold7 yet.** `./gradlew check` passes. Still to do: the word after, and longer context.
   - **How common:** with the owner's spread, 1.4% of all words come out as another real word, about 290 in 21,000. After task 2 it was the largest group of words that end wrong (about four in ten). The word meant is nearly always among the engine's suggestions (291 of 292).
   - **The rule** (`RealWords`, used in `Suggest`): of the first four suggestions with the typed word's length, one replaces it if the taps fit it (a `TapFit` gap of at most 1.0) and it is far more likely after the word before: by 40 of the dictionary's 255 steps with the taps on the border, and 150 more for each unit of gap. A word the dictionary hasn't seen after the word before counts 45 steps less than by itself. Never a name or another word with a capital, never for a word in the personal dictionary, a word with a capital typed inside it or a digit, and not when autocorrect is off. Backspace right after takes it back, as with any correction (the strip does not show the typed word: an earlier note here said it did).
   - **Chosen for few wrong changes.** On the tuning set (3,000 everyday sentences) it fixes 135 of the 292 and changes 3 of 14,900 words that were typed as meant. A bolder one fixed 165 and changed 12; changing a word that was right is the worse mistake.
   - **Checked** on touches, text and a layout not used for tuning, each from task 2's result to this:

| Test set | Spread | Fixed | Miscorrected | False corrections | Word accuracy after |
| --- | --- | --- | --- | --- | --- |
| Everyday, cover | 0.27 x 0.18 | 85.7 to 88.8 | 6.2 to 6.2 | 0.07 to 0.09 | 96.67 to 97.37 |
| News, cover | 0.27 x 0.18 | 89.6 to 92.2 | 3.7 to 3.8 | 0.21 to 0.24 | 97.17 to 97.81 |
| Everyday, split-dup | 0.27 x 0.18 | 87.2 to 89.3 | 6.2 to 6.2 | 0.04 to 0.06 | 97.23 to 97.67 |
| Everyday, cover | 0.2 x 0.15 | 87.5 to 90.1 | 5.6 to 5.6 | 0.08 to 0.09 | 99.29 to 99.41 |
| News, cover | 0.2 x 0.15 | 90.7 to 93.4 | 2.8 to 2.9 | 0.25 to 0.26 | 99.23 to 99.38 |

   - Keystrokes saved and next-word prediction are unchanged.
   - **The owner's taps:** outer screen 95.8% to 96.4% ("cab" becomes "can"), inner 95.0% to 95.6% ("rook" becomes "took"). Left: "gone" for "home", "food" for "good" and "subset" for "sunset", where the word meant is only a little more likely by itself and the dictionary has no pair with the word before. Those need the word after or a better word model.
   - **Both tasks together,** from where the phase started: outer 92.9% to 96.4%, inner 95.0% to 95.6%; everyday test text with the owner's spread 96.25% to 97.37%.
   - **The word after (measured 2026-12-24, not built):** changing a word once the next one is typed would fix 17 to 20 more of about 300 slips on each test set, with 0 to 3 wrong changes, and none on the owner's taps: two of their three leftovers end a sentence. It would also mean rewriting text that is already in the field. Too little for that.
   - **More next-word pairs in the dictionary (built 2026-12-24; not on the Fold7 yet):** the dictionary kept 10 pairs for each word, so even "go home" was not one, and the rule above had little to go by. It now keeps up to 300 (250 thousand pairs to 736 thousand; 2.0 MB to 3.9 MB), from the same counts: nothing was downloaded. Pairs seen only twice were tried too and add nothing but size. `./gradlew check` passes.

| Pairs for each word | Pairs | Size | Everyday: right in the end | News: right in the end | Keystrokes saved (everyday / news) |
| --- | --- | --- | --- | --- | --- |
| 10 (before) | 249,935 | 2.0 MB | 97.37 | 97.81 | 35.12 / 38.51 |
| 30 | 395,723 | 2.6 MB | 97.47 | 97.85 | 36.18 / 39.39 |
| 100 | 581,866 | 3.3 MB | 97.56 | 97.91 | 37.20 / 40.37 |
| **300 (shipped)** | 735,614 | 3.9 MB | 97.57 | 97.96 | 37.89 / 41.07 |
| 100, seen twice or more | 899,037 | 4.6 MB | 97.56 | 97.92 | 37.26 / 40.45 |
| 300, seen twice or more | 1,181,132 | 5.7 MB | 97.57 | 97.97 | 37.97 / 41.18 |

   - With the shipped one, on the other sets (spread 0.27 x 0.18 unless said): split-dup 97.67 to 97.79; everyday at 0.2 x 0.15 99.41 to 99.45; news at 0.2 x 0.15 99.38 to 99.40. Typos fixed rise by 0.6 to 0.9 points on every set; false corrections stay within 0.01 points (0.09 everyday, 0.25 news). The next word shown among three is unchanged (20.57 / 21.93): the first three were already among the ten.
   - **The owner's taps:** outer 96.4%, unchanged; inner 95.6% to 96.9% ("quivo" becomes "quick" and "wapl" becomes "walk", through the word before). Their swipes decode the same (outer 86.8% first, 94.8% in three; inner 56.9% and 67.3%), as swipes were recorded without a word before.
   - **Speed:** the whole measuring run takes about a quarter longer on the computer, still under a millisecond for a suggestion. Not timed on the phone.
   - **Left of the owner's words:** "gone" for "home", "food" for "good", "subset" for "sunset". No pair settles them; that is for a word model that sees more than one word back (task 7), if it comes to that.
4. **Learning from undos:** a correction the user takes back isn't made again. First find out what the engine already does.
   - **Status: built (2026-12-24); tried on the emulator, not on the Fold7 yet.** `./gradlew check` passes.
   - **What the engine did:** backspace right after a correction puts the typed word back and removes the corrected word from the typing history. It learned nothing about the word put back, so the same correction came again every time.
   - **Now** (`KeptWords`): the word put back is kept, and a kept word is never changed again: not by autocorrect, not by the rules of tasks 2, 3 and 5, not into a contraction. Picking another suggestion for it from the strip lets it go, so a slip of the backspace key doesn't stick. Picking one's own word from the list of more suggestions against a correction keeps it too.
   - **Privacy:** kept words are learned words. Nothing is kept from password fields or fields that ask for no learning, or with Learn from Your Typing off. They are in the app's files (`flowtype-kept-words.txt`, at most 300, the oldest making room), unreadable before the first unlock, and go with the learned words on export, import and Delete all.
   - **On the emulator:** "teh" became "the"; backspace gave "teh" back; typed again it stayed, while "thw" still became "the". After "the" was picked for "teh" from the strip, "teh" was corrected again. The same with "cab" changed to "can" by task 3's rule.
   - Not measured in numbers: the test sets have no undos.
5. **Space bar mistakes:** missed spaces, and letters hit for the space.
   - **Status: the common kind is built (2026-12-24); not on the Fold7 yet.** `./gradlew check` passes.
   - **The owner's taps:** of 341 spaces, 7 landed on a letter (6 on the outer screen, 1 inner), always v or b, the keys over the spacebar, at the key's bottom edge or in the gap below it. No letter was meant where the spacebar was hit. One space in 52 sentences was left out altogether. Letters left out were more common (8).
   - **Height alone can't tell:** on the outer screen 4 real letters of the bottom row landed in that gap and 5 spaces; on the inner screen 10 letters and 1 space. So the spacebar isn't made taller.
   - **What the engine did already:** it fixed all 6 of the owner's that had no other slip, and on 1,200 made-up cases (two words from the everyday set, the space tapped just above the bar) 83%. Where it failed, the two words were not even in the strip ("wentvto").
   - **The rule** (`SpaceSlips`, used in `Suggest`): a word that isn't one, with a letter over the spacebar tapped in the lowest tenth of its key or below, and two dictionary words left without that letter, becomes those two words. Words the dictionary hasn't seen together must both be common (90 of 255 or more). Chosen on one set of made-up cases, checked on another:

| 1,200 made-up cases | Before | After |
| --- | --- | --- |
| Other letters tapped tidily | 83.3% | 98.5% |
| Other letters with the owner's spread | 82.4% | 93.0% |

   - **No wrong splits:** 40,000 ordinary words with the owner's spread (everyday and news) end exactly as before, word for word.
   - **The owner's taps:** unchanged, as theirs were fixed already; the seventh has two more slips in the word before the space.
   - **Spaces left out** ("betterthan"): not changed by this. The engine fixes 90% of them with tidy letters and 73% with the owner's spread. Of the rest, about a third are in the dictionary as words ("onthe", "andthe", "upto"): web text had them often enough. Taking those out of the dictionary is the next step here.
   - **Run-together words taken out (2026-12-24):** the dictionary build now leaves out 34 words that are two words with the space missing (the rule and the list: docs/DICTIONARY.md). They came from web text the dictionary is counted from, never from the owner's typing, and the rule keeps them out of every later rebuild. Spaces left out, 1,200 made-up cases each: tidy letters 90.5% to 93.3% fixed, the owner's spread 73.0% to 75.0%; left as a "real word" 57 to 23 and 48 to 23 (the 23 are real joined words such as "into"). Ordinary text is the same to the last digit (everyday 99.45%, news 99.40%, keystrokes saved 37.89 / 41.07, false corrections 0.09 / 0.27), and so are the owner's taps (96.4% and 96.9%), a letter hit for the space (93.8%) and all three sets of the owner's swipes. Not on the Fold7 yet.
6. **Swipes on the inner screen** (57% right first, against 86% on the outer): needs more of the owner's swipes there.
   - **Status: closed (2026-12-24), with nothing changed in the keyboard.** The owner's decision, below.
   - **What there is:** one sitting of 499 words from 2026-12-21, in landscape, with the phone flat on a desk and deliberately loose, on the straight split layout of that day. On today's engine: 56.9% first, 67.3% in three (cover: 85.6% and 94.2%). That sitting could not tell loose aim from the split layout (docs/TYPING_EVAL.md).
   - **Asked for:** the 500 practice words again as round 3, on the inner screen as it is used every day: held in the hands, with the owner's own layout and 4° tilt, at normal speed and without redoing misses. The recorder marks them `main-land-tilted`.
   - **Round 3 (2026-12-24):** 499 usable swipes, marked `main-land-tilted`. Right first 61.7%, in three 74.3% (even-numbered words 62.4 / 76.0, odd 61.0 / 72.7). The loose sitting was 56.9 / 67.3, the cover 85.6 / 94.2. So everyday swiping there is 5 points better than the loose sitting and 24 behind the cover.
   - **Where the right word is,** of 499: first 308, second or third 63, lower in the engine's list of 18: 49, not in it at all 79 (cover: 11 of 500).
   - **The 79 it doesn't find:** in 59 the stroke never comes within 0.9 of a key of a letter in the middle of the word, in 10 of the last letter, in 2 of the first. Nearly always it is a letter on the right half between letters on the left: the stroke turns back in the gap or at the right half's first keys, up to four keys short ("other" turns before h, "always" before l, "twisty" before i). The left half is reached well. Of the 79, 52 have a right-half letter passed more than a key short and 39 more than a key and a half; of the 308 right ones, 76 and 28.
   - **The rest** are mostly near neighbours ("bit" as "bite", "state" as "states", "love" as "live"), as on the cover. These swipes have no word before them, which everyday typing has.
   - **Tried on the even-numbered words, checked on the odd ones; nothing is changed in the keyboard:**
     - Moving the touches by each key's usual offset (k, l, p, n and m are passed half a key to a key short, as on the cover): odd words 61.0 to between 61.8 and 63.1, within what 249 words can show.
     - A more forgiving distance from touch to key, everywhere or at the first or last touch (the engine's standard deviations, 0.3 to 0.7 of a key and up to 3 times across): the same or worse on this screen and on the cover.
     - A wider search (1,500 partial words for 300): 2 more words found. More first touches skipped: worse.
     - Unseen copies of the right half's letters in the gap, where a joined keyboard would have them, at a third to all of the gap: 46% to 59%, worse; every copy is another key a correct swipe can be taken for.
   - **So:** the decoder's weights are not what holds this screen back. The strokes that fail don't reach the letter, and no tolerance makes up for two to four keys. No tolerance makes up for two to four keys.
   - **The owner's decision:** they swipe there with the right hand, which explains the left half's first touches landing to the right and the far right keys being passed short. They don't usually swipe on the inner screen for this reason, and keep the split layout as it is for tapping. No two-thumb swiping, joined layout or narrower gap is wanted for it. The 499 swipes stay in `eval-local/` as a check for any later change to the decoder.
7. **A neural model to rank words,** only if 2 to 5 leave a gap that it closes in measurements. On the phone, nothing stored or sent, like everything else.

More recorded taps would make every number here firmer: another round of the practice sentences, and other people's hands.
