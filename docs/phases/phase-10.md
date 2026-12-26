# Phase 10: More languages, Spanish first

**Status: tasks 1 and 2 in progress (started 2026-12-25).** The owner's request: more languages for typing, voice and translation, beginning with Spanish.

**Aim:** one language taken all the way through typing, dictation and translation, built so that the next one is mostly data and measuring.

**Exit:** on the Fold7, on both screens and with the internet off, someone can switch to Spanish, type and swipe it with suggestions and autocorrect, dictate it, and go back to English; the English measurements are no worse; and a fluent speaker has used it and approved it.

## Where it stands
- **Translation:** Spanish is one of the four languages offered. A fluent speaker's review is still owed (Phase 8, task 6).
- **Speech:** Parakeet covers 25 European languages, Spanish among them, and detects the language by itself. Its model card gives 3.45% word errors for Spanish on FLEURS (read 2026-12-25). That is NVIDIA's own model on their computers, not our build with its 5 s windows, which has only been measured in English.
- **Layouts:** the AOSP base has Spanish with an ñ key (`es`, `es_US`, `es_419`) for a keyboard in one piece. **It has no split layout,** so the inner screen needs one, and the tilt builds on that.
- **Dictionary:** only English. `tools/dict` is written for English: file names, the old dictionary's marks, the rule for contractions.
- **Languages with no dictionary are already on offer:** the base declares 84 language and layout entries, so Android's settings list many that Futhok can't correct or suggest in.

### What assumes English
| Part | Today | In Spanish |
| --- | --- | --- |
| Missing apostrophes (`Apostrophes`) | Corrects only in English; `InputLogic` still treats words like "id" and "cant" specially in any language | Off, and that check limited to English |
| Real words for other real words (`RealWords`), space slips (`SpaceSlips`), kept words | Go by the dictionary's numbers, not by language | Should work; thresholds were tuned on English, so measure |
| Emoji search, suggestions and spoken emoji | English words | English words until there is a Spanish list |
| Spoken corrections and commands (`SpokenEdit`, `DictationCommand`) | English phrases | Off, so that a Spanish sentence never sets one off |
| Your own words in dictation (`Vocabulary`) | Matches by how English spells sounds | Off at first, as for Chinese |
| Cleanup | Prompt and 138 test cases in English | Off until it passes a Spanish set |

## Progress (2026-12-25)
- **Speech, measured:** the keyboard's own speech model, on its live path on the Fold7, gets **2.6% of words wrong** on 60 Spanish FLEURS clips, in the range of its English results (1.2% on clean read speech, 5.0% on the owner's dictation), with accents and ñ right and no clip in another language. ¿ and ¡ are not measured: the clips have no questions. Numbers: docs/BENCHMARKS.md, "Spanish speech". Speech does not change the plan.
- **Layouts, done:** Spanish with ñ on the cover screen (the base's), and now split and tilted on the inner screen (`rows_spanish.xml` in `ime/src/flowlayout`): h j k l ñ under y u i o p. With ñ there is no room for the extra g, since the halves keep to 0-40% and 60-100%. Accents come up by holding a vowel; ¿ and ¡ by holding ? and ! on the symbols page. Tried on the emulator at both sizes. ñ is a letter to the Keys editor, so it can't be moved or removed, and its row takes a change of letter width as the top row does.
- **Kept apart by language:** kept words (`KeptWords`), and learned words already were. The missing-apostrophe check in `InputLogic` is English's alone now. **Left shared:** the learned tap shift (`TapTargets`), which is kept by screen area, and a finger's habit there is the same in any language.
- **Tools, ready:** `tools/dict` builds another language (docs/DICTIONARY.md, "Other languages"), and the typing measurement types Spanish (docs/TYPING_EVAL.md). English is unchanged by both: the dictionary comes out line for line the same, and the typing and swipe numbers are identical on 1,500 everyday sentences.
- **Trial dictionary, measured:** built from Tatoeba's Spanish sentences on the owner's yes (107,890 words, 0.9 MB; docs/DICTIONARY.md). On everyday sentences kept out of the counts, typing slips are fixed as well as in English (91.5%) and swipes come out first 91.4% of the time on the cover screen, 89.8% split. **Accents are the gap:** one word in eight needs one, and autocorrect adds 61%. It adds every accent where the plain spelling is not a word, and none where both are words (está, qué, él, cómo, dónde). So 94.5% of words are right after correction, against 99.4% in English. Numbers: docs/TYPING_EVAL.md, "Spanish, a trial dictionary".
- **Accent twins, built and measured:** `AccentTwins` picks between "esta" and "está" by the word before. Accents added go from 61% to 77%, words right after correction from 94.5% to 96.3%, right words changed from 0.37% to 0.55%; English is identical. What is left is mostly the first word of a sentence ("Él", "Qué"), which depends on the words after it. Numbers and the trade-off: docs/TYPING_EVAL.md, "accent twins".
- **Still needed for the dictionary to ship:** more and wider text than Tatoeba: Leipzig's Spanish sets, once the site answers.
- **Not done:** no news test set (Leipzig); the trial dictionary is not in the app; the Spanish chat words are unread by a fluent speaker.

## Tasks
Each starts when the owner says so.

#### 1. Measure first
- **Speech:** score Parakeet's live path on public Spanish recordings on the Fold7: word errors, clips that come out in another language, ñ, accents, ¿ and ¡.
- **Dictionary:** a trial `main_es.dict` made by the English rules, with everyday and news test sets kept out of the counts. Report its size and the usual numbers: words right after autocorrect, keystrokes saved, false corrections.
- **Accents:** how often "esta/está", "si/sí" and "el/él" come out right from typing without accents. This is likely Spanish's hardest part, as both spellings are real words.
- **Done when:** the numbers are in docs/BENCHMARKS.md and docs/TYPING_EVAL.md, and the owner has seen them. If speech or typing is poor, the plan changes here.
- **Downloads, each needing the owner's yes:**

| What | Size | Licence |
| --- | --- | --- |
| [FLEURS](https://huggingface.co/datasets/google/fleurs), Spanish (`es_419`, Latin American), `dev` part: 408 clips | 255 MB | CC BY 4.0 |
| Leipzig Corpora Collection: four Spanish sets of a million sentences (news, web, Wikipedia) | Not known yet; the four English ones are 1.1 GB together | CC BY 4.0 by the terms read for English; check each set |

| [Tatoeba](https://tatoeba.org/en/downloads), Spanish sentences: everyday test sentences, as for English. If Leipzig stays away, also text to count for a trial dictionary, with the test sentences kept out | 6.4 MB | CC BY 2.0 FR |
| AOSP's Spanish word list (`dictionaries/es_wordlist.combined.gz` in LatinIME): the "old dictionary", for its offensive and not-a-word marks | 1.2 MB | Apache 2.0 |
| [LDNOOBW](https://github.com/LDNOOBW/List-of-Dirty-Naughty-Obscene-and-Otherwise-Bad-Words), Spanish file (commit `5faf2ba`) | 617 bytes | CC BY 4.0 |

- **Leipzig's site didn't answer on 2026-12-25,** so which Spanish sets exist, and their sizes, still have to be looked up. FLEURS is people reading sentences aloud, not dictating, and this part is Latin American Spanish: a fluent speaker's own recordings, and some from Spain, would tell more.

#### 2. Typing in Spanish
- The dictionary, with what task 1 showed; a hand-written list of chat words, as English has; offensive words marked.
- The ñ key on every layout: phone, inner screen, split and tilted. ¿ and ¡ easy to reach, accents by holding a vowel.
- Learned words, blocked words and the learned tap shift kept apart by language where they should be. The Keys editor's changes are kept by screen, not by language, so a changed English layout must not spoil the row with ñ.
- **Done when:** unit tests cover it, the English numbers haven't moved, and Spanish ones are reported for both screens, taps and swipes.

#### 3. Switching languages
- A Languages page in Settings: which languages to type in, only from those we have measured. The Globe key shows the system's list, which then holds both.
- The space bar names the language when more than one is on.
- **Done when:** switching works mid-sentence, after folding and after a restart, and someone with only English sees no change.

#### 4. Dictation in Spanish
- Dictation follows the keyboard's language: spacing, capitals, ¿ and ¡, and the English-only parts off.
- Then cleanup: a Spanish test set the size of the English one, checked by a fluent speaker. Until it passes, text goes in as heard, and Settings says so.
- **Done when:** the scores are reported, and wrong changes by the cleanup are no more common than in English.

#### 5. Review and exit
- A fluent speaker uses it for some days, and reviews the translator's Spanish at the same time (Phase 8, task 6).
- README, privacy page, licences screen and the Play listing name the languages.

## Order
1 comes first and can change the rest. 2 and 3 follow, in that order; 4 needs 3. The reviewer is worth looking for now.

## Decisions for the owner
1. **Which Spanish?** Recommended: **one Spanish dictionary for all countries,** with Latin American and European words both in it. The differences are small for typing.
2. **Two languages at once,** for people who mix them in a sentence. Recommended: **not yet.** One at a time first; the dictionary loading should leave room for two.
3. **Where the dictionary lives.** Recommended: **in the app,** as English is, about 4 MB if it is as large. Past three or four languages, downloads through the model page make more sense.
4. **Languages without a dictionary.** Recommended: **take them out of the system's list in task 3,** so nobody picks one and finds no autocorrect.
5. **Who reviews it?** Needed before task 5: someone fluent.

## After Spanish
French, German, Italian and Portuguese, each through the same tasks. French and German need their own key layouts (azerty, qwertz) split as well, and German's joined words need thought. The translator has to pass its benchmark for German, Italian and Portuguese first. Chinese is a phase of its own: it needs an engine that turns pinyin into characters (docs/PLAN.md).
