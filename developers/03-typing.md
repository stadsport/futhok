# 03 Typing

This page follows a key press from the finger to the word in the app's field: which classes of upstream LatinIME handle it, where the native dictionary engine comes in, how suggestions and autocorrect are decided, what Futhok adds on top, what the keyboard learns, how swipe typing works, and how the shipped dictionary is built and measured. Read [01-concepts.md](01-concepts.md) first if composing text, `EditorInfo` or `InputConnection` are new to you. The layout, the bar and the rest of the keyboard's look are in [04-keyboard-ui.md](04-keyboard-ui.md).

## Overview

Typing in Futhok is AOSP LatinIME's engine, changed in a few marked places. There is no language model in it and it never talks to another process ([CLAUDE.md](../CLAUDE.md), rule 3).

- **Upstream code** lives in [third_party/latinime/java/src](../third_party/latinime/java/src) and is compiled into `:ime`. It is changed in place; every change carries a comment that starts with `FlowType:` or `Futhok:`. To list them:

```bash
grep -rnE "(FlowType|Futhok):" third_party/latinime/java/src third_party/latinime/native
```

- **Futhok's own logic** lives in [ime/src/main/java/dev/flowtype/ime](../ime/src/main/java/dev/flowtype/ime) as small plain classes with unit tests in `ime/src/test/java/dev/flowtype/ime`. Upstream calls them from one-line hooks. Most of the typing ones take plain numbers and lists, not Android types, so that [tools/typing-eval](../tools/typing-eval) can run the very same code on a computer ([docs/DECISIONS.md](../docs/DECISIONS.md), "Keep upstream LatinIME changes minimal and separate").
- **The native engine** is LatinIME's C++ in [third_party/latinime/native/jni](../third_party/latinime/native/jni). [ime/src/main/cpp/CMakeLists.txt](../ime/src/main/cpp/CMakeLists.txt) builds it into `libjni_latinime.so` (arm64-v8a only). It holds the dictionary search, the touch geometry and, since upstream's open-source code had none, Futhok's swipe decoder.

Three terms used below:

- **Composing word:** the word being typed, shown underlined in the field and not yet final. `WordComposer` holds its letters and where each tap landed.
- **Commit:** the moment a word becomes ordinary text in the field, usually when space or punctuation is typed. Autocorrect happens at commit.
- **Ngram context:** the one or two words before the cursor. The dictionary stores how likely a word is after another (next-word pairs, also called bigrams), and many decisions below use that.

## What happens when a letter is tapped

```mermaid
flowchart TD
    A[MainKeyboardView: KeyDetector.detectHitKey] -->|TapTargets.slip / shift| B[PointerTracker]
    B --> C[LatinIME.onCodeInput]
    C -->|TapTargets.passOn, TapRecorder, TapTuning| D[LatinIME.onEvent]
    D --> E[InputLogic.onCodeInput]
    E --> F[WordComposer: letters and tap positions]
    E --> G[Suggest.getSuggestedWords]
    G --> H[DictionaryFacilitatorImpl.getSuggestionResults]
    H --> I[BinaryDictionary JNI: native search]
    G -->|KeptWords, Apostrophes, AccentTwins, RealWords, SpaceSlips, TapFit| J[SuggestedWords]
    J --> K[SuggestionStripView: the bar]
    E -->|space or punctuation| L[commit: autocorrect, learn]
```

1. **Touch to key.** [MainKeyboardView.java](../third_party/latinime/java/src/com/android/inputmethod/keyboard/MainKeyboardView.java) builds a `KeyDetector` whose `detectHitKey` is overridden. Before the key under the finger is taken, [TapTargets.java](../ime/src/main/java/dev/flowtype/ime/TapTargets.java) may move the point: `slip` looks a little lower when a number key was hit just above the letters in the middle of a word, and `shift` moves the tap by the offset learned for this user ([TapModel.java](../ime/src/main/java/dev/flowtype/ime/TapModel.java)). Only letters move, and only onto letters. Nothing moves while a screen reader explores by touch. On a tilted split keyboard the touch has already been turned back into the straight layout (`TiltTouches`, see [04-keyboard-ui.md](04-keyboard-ui.md)).
2. **The pointer.** [PointerTracker.java](../third_party/latinime/java/src/com/android/inputmethod/keyboard/PointerTracker.java) follows each finger: down, moves, up, long press, sliding to another key, and whether the movement is a swipe. Futhok's change here is the spacebar cursor (`SpaceCursor`, in 04). When the finger lifts on a key, the tracker calls the `KeyboardActionListener`, which is `LatinIME`.
3. **`LatinIME.onCodeInput`** ([LatinIME.java](../third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java)) turns the view's coordinates into keyboard coordinates. Here Futhok feeds the practice and tune-up recorders (`TapRecorder`, `TapTuning`) and asks `TapTargets.passOn` for the shifted point, so that autocorrect later sees where the finger was aiming. With a screen reader on, taps arrive in the middle of the key, so none of this runs. Then it builds an `Event` and calls `onEvent`.
4. **`LatinIME.onEvent`** handles Futhok's special cases first: the mic key, the number pad's side key, typing into the emoji search box, backspace right after a dictation's cleanup, and ending dictation when typing starts. Everything else goes to `InputLogic.onCodeInput`.
5. **[InputLogic.java](../third_party/latinime/java/src/com/android/inputmethod/latin/inputlogic/InputLogic.java)** is where text changes. A letter (`handleNonSeparatorEvent`) is added to the [WordComposer](../third_party/latinime/java/src/com/android/inputmethod/latin/WordComposer.java) with its tap position, and the composing text in the field is updated through `RichInputConnection`. A separator (`handleSeparatorEvent`: space, punctuation, Enter) commits the word, applying an autocorrection if one was decided. Backspace is `handleBackspaceEvent`.
6. **Suggestions.** After each change `InputLogic` asks [Suggest.java](../third_party/latinime/java/src/com/android/inputmethod/latin/Suggest.java) for new suggestions. `Suggest.getSuggestedWordsForNonBatchInput` calls `DictionaryFacilitatorImpl.getSuggestionResults`, which asks each open dictionary. For the binary ones that ends in `BinaryDictionary.getSuggestions`, a JNI call into the native engine with the composing word's codes, the tap coordinates, the key layout (`ProximityInfo`) and the ngram context. The engine walks the dictionary's trie, scores each candidate by how well the taps fit its letters and how likely the word is, and returns the best.
7. **The bar.** `Suggest` returns `SuggestedWords`, with a flag saying whether the first one will replace the typed word on commit. [SuggestionStripView.java](../third_party/latinime/java/src/com/android/inputmethod/latin/suggestions/SuggestionStripView.java) shows them; the word that autocorrect will pick is drawn in the autocorrect colour.

The geometry the engine gets, `ProximityInfo`, is built from the keyboard's keys. Two Futhok changes matter there: the number row's keys are left out, as the engine weighed them against the letters below and swiping got a little worse ([ProximityInfo.java](../third_party/latinime/java/src/com/android/inputmethod/keyboard/ProximityInfo.java), `isForEngine`); and a letter may have more than one key, since the split layout repeats g and v, so the native `proximity_info.cpp` lists the extra copies and treats a letter as near as its nearest key.

## The dictionaries

`DictionaryFacilitatorImpl` keeps a group of dictionaries for the current language. Which are open is decided in `resetDictionaries`.

| Dictionary | Class | Where it is stored | When it is used |
| --- | --- | --- | --- |
| Main | `BinaryDictionary` via `DictionaryFactory` | Read-only, inside the APK: `res/raw/main_<language>.dict` | Always |
| Typing history ("learned words") | `UserHistoryDictionary` | App-private files, a folder per language, `UserHistoryDictionary.<locale>.dict/` | After the first unlock, if the learning switch on the Typing & Swiping page (`PREF_KEY_USE_PERSONALIZED_DICTS`) is on |
| Personal dictionary | `UserBinaryDictionary` | Android's own user dictionary; the Typing page opens the system's screen for it | After the first unlock |
| Contacts | `ContactsBinaryDictionary` | Would be `contacts.<locale>.dict` in app files | Never: `SettingsValues` sets `mUseContactsDict = false`, and any old names file is deleted ([docs/DECISIONS.md](../docs/DECISIONS.md), "Contact names removed, for Google Play") |

The main dictionary is found by name: `DictionaryInfoUtils.getMainDictionaryResourceId` looks for `main_<language>_<country>`, then `main_<language>`, then upstream's placeholder `main.dict` in `third_party/latinime/java/res/raw`. Futhok ships only English: [ime/src/dictionary/res/raw/main_en.dict](../ime/src/dictionary/res/raw/main_en.dict), added to the debug and release builds as a resource overlay in [ime/build.gradle.kts](../ime/build.gradle.kts). `app/build.gradle.kts` marks `.dict` files as not compressed, because the engine maps the file straight out of the APK (`openRawResourceFd`). Dictionary downloads were removed with upstream's dictionary pack.

`DictionaryFacilitatorImpl.getMainFrequency` and `getMainNgramProbability` are Futhok additions: they give the plain-number rules below the main dictionary's own numbers, 0 to 255 on a log scale, or -1 for none.

### Before the first unlock

The keyboard is Direct Boot aware (`android:directBootAware="true"` in [ime/src/main/AndroidManifest.xml](../ime/src/main/AndroidManifest.xml)): it can type the PIN on the lock screen after a restart. Learned words, kept words, tap offsets and settings are in credential-encrypted storage, which Android keeps locked until the user unlocks once. Until then:

- `FlowPrefs.get` returns `FlowPrefs.LOCKED`, settings that read as defaults and drop every write ([FlowPrefs.java](../ime/src/main/java/dev/flowtype/ime/FlowPrefs.java)).
- `resetDictionaries` opens the main dictionary only.
- `KeptWords.get` returns an empty list that keeps nothing.

`LatinIME` registers for `ACTION_USER_UNLOCKED` and, in `onUserUnlocked`, reloads settings and dictionaries, `TapTargets.reload()` and rebuilds the keyboard view. The reasons are in [docs/DECISIONS.md](../docs/DECISIONS.md), "Learned data: Android's encryption, Direct Boot, plain exports".

## How a correction is decided

All of it happens in `Suggest.getSuggestedWordsForNonBatchInput`, for typed (not swiped) words. The engine's candidates come first; then Futhok's rules may put one candidate first and say it will be made; then upstream's rule decides for the rest.

In order:

1. **Kept words.** If [KeptWords.java](../ime/src/main/java/dev/flowtype/ime/KeptWords.java) has the word for this language, nothing is corrected (`hasAutoCorrection = false`). Suggestions still show.
2. **Missing apostrophes, English only.** [Apostrophes.java](../ime/src/main/java/dev/flowtype/ime/Apostrophes.java) turns "cant" into "can't" and "i" into "I", and decides "id", "ill", "hell", "shed", "shell", "wed" and "lets" by the word before, from the list in `ime/src/main/resources/dev/flowtype/ime/apostrophes.txt` (made by `tools/dict/apostrophes.py`; [docs/DICTIONARY.md](../docs/DICTIONARY.md), "Missing apostrophes"). Its fix goes first as an allow-list entry would, so upstream's threshold rules then apply to it. A word the user put in their personal dictionary is left alone. `InputLogic` also lets these words, though they are one or few letters, be corrected at commit.
3. **Accent twins.** If the typed word is in the dictionary, [AccentTwins.java](../ime/src/main/java/dev/flowtype/ime/AccentTwins.java) may pick its accented twin ("esta" for "está") by how likely each is after the word before. It only adds accents. Its thresholds are `NEED`, `NO_PAIR` and `NEED_ALONE`.
4. **Real words.** If no twin was picked, [RealWords.java](../ime/src/main/java/dev/flowtype/ime/RealWords.java) may change a dictionary word into another of the same length ("cab" to "can"): only when the taps fit the other word nearly as well (`TapFit.gap` at most `MOST_GAP`) and it is far more likely after the word before. How much more likely it must be grows with the gap (`NEED`, `NEED_PER_GAP`). A word typed with a capital after its first letter, or one in the personal dictionary, is never changed, and a word with capitals is never picked.
5. **Space slips.** If the word is not in the dictionary, [SpaceSlips.java](../ime/src/main/java/dev/flowtype/ime/SpaceSlips.java) looks for a letter tapped at the bottom of a key right above the spacebar (`LOW`), such that removing it leaves two dictionary words that go together ("wentvto" to "went to"). It uses the keys on screen through `Suggest.keyAt`.
6. **Upstream's rule** for everything else, with one change. The first suggestion replaces the typed word if its score passes `AutoCorrectionUtils.suggestionExceedsThreshold`. The threshold is no longer fixed: [TapFit.java](../ime/src/main/java/dev/flowtype/ime/TapFit.java) `threshold` lowers it to 0 when the taps fit the correction as well as the typed word (gap up to `BOLD_GAP`) and raises it above the usual once they were clearly on the typed keys (from `CAREFUL_GAP`). Upstream's other conditions stay: no correction with autocorrect off, for words with digits, mostly capitals, resumed words, or without a main dictionary.

Steps 3 to 5 apply only while composing a word with autocorrect on, without digits, not mostly capitals, not resumed and without trailing quotes. When 4 or 5 picks something, the correction is always made: the rule has already weighed taps and context.

Each rule has its own phase note with the numbers that chose its thresholds: [docs/phases/phase-9.md](../docs/phases/phase-9.md) (tasks 2 to 5) and [docs/phases/phase-10.md](../docs/phases/phase-10.md) for accent twins. The current values are the `static final` fields at the top of each class.

### Which fields get suggestions and autocorrect

[InputAttributes.java](../third_party/latinime/java/src/com/android/inputmethod/latin/InputAttributes.java) reads the field's `EditorInfo` once per field. It decides whether suggestions show, whether the mic key shows, and two Futhok flags:

- **`mNoLearning`:** true for password fields, fields whose app sets `IME_FLAG_NO_PERSONALIZED_LEARNING` (incognito tabs), and fields where the user turned autocorrect on by hand.
- **`mCorrectsAroundAddresses`:** the user turned autocorrect on in a web address field, so web addresses must be left alone.

Where the app asks for no suggestions (browsers' address bars, many search boxes), [FieldCorrection.java](../ime/src/main/java/dev/flowtype/ime/FieldCorrection.java) lets the user turn autocorrect on with a button in the bar. The choice is kept per app and kind of field in the `flow_autocorrect_fields` preference. It is never offered in password or email-address fields, nor in Futhok's own app. In an address field, `InputLogic.mayCorrectBefore` uses `FieldCorrection.mayCorrectInAddress`, so "example.org/teh" is not touched while "best pizza near teh" is ([docs/DECISIONS.md](../docs/DECISIONS.md), "Autocorrect can be turned on where an app asks for none").

## Taking a correction back

- **Backspace right after a correction** puts the typed word back: `handleBackspaceEvent` calls `revertCommit` while `LastComposedWord.canRevertCommit()` holds, which is upstream behaviour. Futhok adds a call to `keepWord` there: the restored word goes into `KeptWords`, so it isn't corrected again.
- **Picking the typed word from the bar** when autocorrect would have changed it keeps it too (`onPickSuggestionManually`). Picking a different word for a kept one lets it go (`KeptWords.forget`).
- `KeptWords` holds at most `MOST` words, oldest dropped first, in `flowtype-kept-words.txt` in app files. Words of a language other than English carry a prefix, as in `es:solo` ([docs/DECISIONS.md](../docs/DECISIONS.md), "A correction taken back is not made again").
- `keepWord` writes nothing in `mNoLearning` fields, with learning off, or with autocorrect off.

Backspace also has diagnostics in debug builds only, under the log tag `FlowTypeBksp`. They log positions, lengths and states, never text.

## Learning

When a word is committed, `InputLogic.commitChosenWord` does two kinds of learning:

- **Words.** `performAdditionToUserHistoryDictionary` adds the word, with the word before it, to the typing-history dictionary. Futhok's change is one line: nothing is learned when `mNoLearning` is set. Upstream already learns nothing with autocorrect off, or on a slow `InputConnection`. Backspacing over a word unlearns it (`unlearnWord`), again not in `mNoLearning` fields.
- **Taps.** `learnTaps` passes the word's tap positions and the committed word to `TapTargets.learn`, if the committed word is a dictionary word, the word was tapped (not swiped) and the field allows learning. `TapTargets.canLearn` accepts it only if the typed and committed words have the same length and differ in at most `MOST_WRONG` letters. `TapModel` keeps running averages of how far taps land from key centres, for the whole keyboard and for each of 4 × 4 regions, with older taps fading. Only the averages are stored, as `flow_tap_offsets.<screen>` in the settings, one set per screen: cover or main, portrait or landscape, straight or tilted. The Typing page's switch (`TapTargets.PREF`) turns it off and forgets them.

The **tune-up** on the Typing page ([TapTuning.java](../ime/src/main/java/dev/flowtype/ime/TapTuning.java)) learns faster: the user types given sentences in a field of Futhok's own app that names the sentence in `privateImeOptions`, and as the keyboard knows what each tap meant, it learns from all of them at once. The taps are held in memory until Enter.

Learned words can be exported, imported and deleted from the Data & Privacy page. [LearnedWords.java](../ime/src/main/java/dev/flowtype/ime/LearnedWords.java) runs the work on the dictionary thread so it doesn't race open dictionaries, using `PersonalizationHelper.openUserHistoryDictionaries` and the `flushNow`, `closeForFileChange` and `reopenAfterFileChange` methods added to `ExpandableBinaryDictionary`. [LearnedWordsArchive.java](../ime/src/main/java/dev/flowtype/ime/LearnedWordsArchive.java) is the file side: a zip of the history folders, the kept words and the dictation vocabulary, with a marker file. Imports are untrusted: entry names must match the layout and sizes are capped (`MAX_TOTAL_BYTES`, `MAX_ENTRIES`).

All learned data is excluded from backups ([08-privacy.md](08-privacy.md)).

## Folding mid-word

Folding or unfolding the phone restarts the input, and upstream would then treat the half-typed word as one the cursor was moved back to, which turns autocorrect off for it. `InputLogic.rememberInterruptedWord` keeps the word being typed in memory when the field stops, and if the field restarts soon with the cursor still at the end of that word, `WordComposer.continueTyping` carries on as if nothing happened. `FoldMidWordTest` covers it.

## Swipe typing

Swiping is upstream's "batch input" path. Upstream's open-source LatinIME has the framework but not the decoder, which Google kept in a closed library; Futhok wrote one ([docs/DECISIONS.md](../docs/DECISIONS.md), "Swipe typing: a native gesture policy on LatinIME's suggest framework").

1. `PointerTracker` decides the movement is a swipe and keeps its points (`GestureStrokeRecognitionPoints`). `LatinIME.onStartBatchInput`, `onUpdateBatchInput` and `onEndBatchInput` pass them on.
2. `InputLogic.onUpdateBatchInput` and `onEndBatchInput` ask `Suggest.getSuggestedWordsForBatchInput`, which goes through the same `DictionaryFacilitator` and `BinaryDictionary.getSuggestions`, with all the points.
3. Natively, `ProximityInfoState` resamples the stroke and gives each point a cost for being skipped and for standing for each key. The policy in [gesture_policy.cpp](../third_party/latinime/native/jni/src/suggest/policyimpl/gesture/gesture_policy.cpp) and [gesture_policy.h](../third_party/latinime/native/jni/src/suggest/policyimpl/gesture/gesture_policy.h) walks the trie one letter per round, aligning each letter to the cheapest point after the previous one, makes the word use up the stroke, and adds the language model's cost. The header explains each step and each weight. `gesture_suggest_policy_factory.cpp` plugs it in.
4. The swiped word is put in as composing text with the others in the bar. None of Futhok's autocorrect rules above apply to swipes, and swipes don't train `TapTargets`.

The weights are the `GestureParams` values at the top of `gesture_policy.cpp` (`LANGUAGE_WEIGHT`, `END_SKIP_COST` and so on). Only builds for the computer (`HOST_TOOL`) let `FLOWTYPE_GESTURE_<NAME>` environment variables override them, for tuning with the measurement tools; the app always uses the built-in values. `ime/src/flowlayout/res/values/flowtype_gesture.xml` turns swipe typing on by default (`config_gesture_input_enabled_by_build_config`). The Typing page has switches for swiping, the floating word and the trail.

In debug builds `Suggest` logs each swipe's decode time and point count, never words. [SwipeRecorder.java](../ime/src/main/java/dev/flowtype/ime/SwipeRecorder.java) saves swipes made on the debug build's swipe practice screen, only in a field of Futhok's own app that names the prompted word, so the decoder can be tuned on real swipes ([docs/TYPING_EVAL.md](../docs/TYPING_EVAL.md), "Real swipes"). [TapRecorder.java](../ime/src/main/java/dev/flowtype/ime/TapRecorder.java) does the same for taps on the typing practice screen.

## Languages

- **English** is the only language with a dictionary in the app.
- **Spanish** (Phase 10, in progress; [docs/phases/phase-10.md](../docs/phases/phase-10.md)):
  - Layouts are in the app. The cover screen uses upstream's Spanish layout with ñ. The split and tilted inner-screen layouts are Futhok's (`ime/src/flowlayout/res/xml-sw600dp/rows_spanish.xml`, its `-land` copies, and `xml/keyboard_layout_set_spanish.xml`), with ñ after l and no room for the extra g.
  - Kept words are kept per language. `Apostrophes` and the matching check in `InputLogic` run only in English. `TapTargets` is shared across languages, on purpose.
  - `AccentTwins` is built and measured, but it only does anything with a Spanish dictionary.
  - The Spanish dictionary is a trial built from Tatoeba for measuring only, and **is not in the app**. So typing Spanish today falls back to upstream's placeholder dictionary ([docs/DICTIONARY.md](../docs/DICTIONARY.md), "The trial Spanish dictionary").
  - A Languages page and switching languages are task 3; Spanish dictation is task 4. Neither has started.
- Upstream's `method.xml` still declares its many languages and layouts, so Android's settings offer languages Futhok has no dictionary for.

## The dictionary file

`main_en.dict` is built by Futhok from public corpora, not taken from AOSP. The data and the built files stay out of git in `dict-local/`; the shipped file is committed so the app builds without them.

| File | Job |
| --- | --- |
| [tools/dict/count_corpus.py](../tools/dict/count_corpus.py) | Counts words and next-word pairs in one corpus |
| [tools/dict/build_dicts.py](../tools/dict/build_dicts.py) | Builds the word list from the counts and writes the dictionary through dicttool; `--language es` for Spanish |
| [tools/dict/wordlist.py](../tools/dict/wordlist.py) | The rules: which words get in, spellings, frequencies, pairs, marks; `LANGUAGES` holds what differs per language |
| [tools/dict/chat_words.txt](../tools/dict/chat_words.txt), `chat_words_es.txt` | Hand-written words the rules would leave out |
| [tools/dict/apostrophes.py](../tools/dict/apostrophes.py) | Builds `apostrophes.txt` for `Apostrophes` |
| [tools/dict/common_words.py](../tools/dict/common_words.py) | Rebuilds the dictation vocabulary's common-word list from the dictionary |
| [tools/dicttool/dicttool.sh](../tools/dicttool/dicttool.sh) | Runs AOSP's dicttool; on first use compiles the native engine for the computer |

The rebuild, its inputs and every rule are in [docs/DICTIONARY.md](../docs/DICTIONARY.md). To ship a new dictionary: rebuild it, measure it against the current one, copy it over `ime/src/dictionary/res/raw/main_en.dict`, and record its SHA-256 and the numbers in docs/DICTIONARY.md ("Shipping"). Tests for the tools:

```bash
python3 -m unittest discover -s tools/dict
```

## Measuring a change

[tools/typing-eval](../tools/typing-eval) runs the real native engine on the computer, with a simulated keyboard and simulated or recorded touches. Its `LatinSuggester` copies the parts of `Suggest.getSuggestedWordsForNonBatchInput` that apply to lowercase typing with one main dictionary, and compiles Futhok's `Apostrophes`, `TapFit`, `RealWords`, `SpaceSlips`, `AccentTwins` and `TiltMath` straight from `ime/src/main/java` ([tools/typing-eval/build.gradle.kts](../tools/typing-eval/build.gradle.kts)). The harness prints only counts and rates, never the text.

```bash
tools/typing-eval/typing-eval.sh dict-local/eval-text/tatoeba.txt 3000 1 ime/src/dictionary/res/raw/main_en.dict
```

```bash
tools/typing-eval/swipe-eval.sh dict-local/eval-text/tatoeba.txt 3000 1 ime/src/dictionary/res/raw/main_en.dict
```

The arguments are the sentences, how many, the touch-noise seed and one or more dictionaries. What each number means, the layouts (`-Dtypingeval.layout=split`, `cover-es`), the switches that turn each Futhok rule off for comparison (`-Dtypingeval.tapfit=false`, `realwords`, `spaceslips`), replaying the owner's recorded taps and swipes, and every past result are in [docs/TYPING_EVAL.md](../docs/TYPING_EVAL.md). The test text is made by `make_test_sets.py` and kept out of every dictionary build. Tests for the harness:

```bash
./gradlew :typing-eval:test
```

```bash
python3 -m unittest discover -s tools/typing-eval
```

## Important files

| File | Job |
| --- | --- |
| `LatinIME.java` | The `InputMethodService`: lifecycle, settings, routing of every key and touch |
| `InputLogic.java` | Text changes: letters, separators, backspace, commit, revert, learning |
| `WordComposer.java` | The composing word, its taps, its capitals |
| `Suggest.java` | Candidates and the autocorrect decision, with Futhok's rules |
| `DictionaryFacilitatorImpl.java` | Opens, closes and asks the dictionaries |
| `BinaryDictionary.java` and `com_android_inputmethod_latin_BinaryDictionary.cpp` | The JNI bridge to the native engine |
| `RichInputConnection.java` | A caching wrapper around the app's `InputConnection`; Futhok fixed it for Compose fields, which return stale text inside a batch edit |
| `InputAttributes.java` | What the field allows |
| `TapTargets`, `TapModel`, `TapFit`, `TapTuning` | Learned tap offsets and tap-aware thresholds |
| `RealWords`, `SpaceSlips`, `AccentTwins`, `Apostrophes` | Corrections upstream doesn't make |
| `KeptWords`, `FieldCorrection` | What the user said no or yes to |
| `LearnedWords`, `LearnedWordsArchive` | Export, import, delete of learned words |
| `SwipeRecorder`, `TapRecorder` | Debug-build practice recorders |
| `gesture_policy.cpp`, `.h` | The swipe decoder |

## How to change autocorrect safely

1. **Write the rule as a plain class** in `dev.flowtype.ime`: plain numbers, strings and small interfaces in, a decision out, like `RealWords.Words`. No Android types, so the measuring harness can compile it.
2. **Unit-test it** beside the others in `ime/src/test/java/dev/flowtype/ime`.
3. **Hook it into `Suggest`** with a marked comment, in the right place in the order above. Think about the conditions the others share: kept words, personal dictionary words, capitals, digits, resumed words, autocorrect off.
4. **Mirror the hook in `LatinSuggester`**, add the class to the `include` list in `tools/typing-eval/build.gradle.kts`, and give it a `-Dtypingeval.<name>=false` switch so the number with and without it can be compared.
5. **Measure before and after** on both test sets, and on the recorded taps and swipes if the change could touch them. Report words right after autocorrect, false corrections and keystrokes saved. Don't tune on the test text and then report the same text as proof ([AGENTS.md](../AGENTS.md)). Record the numbers in docs/TYPING_EVAL.md and the phase note, and the choice in docs/DECISIONS.md.
6. **Keep privacy rules:** nothing typed may reach a log, a file or a test's output; any new learning must honour `mNoLearning`, the learning switch and Direct Boot.
7. **Run `./gradlew check`, then try it on a device** in a normal field, a password field and a web address field, in a classic `EditText` and a Compose field ([AGENTS.md](../AGENTS.md), "Known traps").

## Traps

- **Upstream's comments can be out of date.** `DictionaryFacilitatorImpl` still has the code that opens a contacts dictionary when the setting and the permission allow it; `SettingsValues` turns the setting off for good.
- **One-letter words are never autocorrected by upstream.** That is why "i" needs `Apostrophes`.
- **The harness is a copy.** A change to `Suggest` that is not mirrored in `LatinSuggester` will measure as no change.
- **Fields that refuse suggestions** take another path through `InputLogic`. A change to commit or backspace can work in a chat app and break in an address bar.
- **Logging.** Upstream logged words in places; Futhok replaced them with lengths (comments "never log typed text"), and the lint check `LogsTypedText` fails the build on new ones ([docs/GUARDRAILS.md](../docs/GUARDRAILS.md)).

## Where to go next

- [04-keyboard-ui.md](04-keyboard-ui.md): the keys, the bar and everything drawn.
- [08-privacy.md](08-privacy.md): how the learning limits are enforced and tested.
- [09-testing.md](09-testing.md) and [10-recipes.md](10-recipes.md): running the measurements, updating the dictionary, adding a language.
- [docs/TYPING_EVAL.md](../docs/TYPING_EVAL.md), [docs/DICTIONARY.md](../docs/DICTIONARY.md), [docs/phases/phase-9.md](../docs/phases/phase-9.md), [docs/phases/phase-10.md](../docs/phases/phase-10.md), [docs/DECISIONS.md](../docs/DECISIONS.md).
