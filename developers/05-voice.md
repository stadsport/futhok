# 05 Voice

This page follows a dictation from the finger on the mic key to the clean text in the field, then does the same for the translator. It covers the keyboard's side in `:ime`, the small `:voice-client` library, and the `:voice` process that owns the microphone and runs the models. Read [01 Concepts](01-concepts.md) first: it explains processes, composing text and `InputConnection`. How the models get onto the phone is [06 Models](06-models.md).

## Overview

Three parts, in two processes:

| Part | Process | Job |
| --- | --- | --- |
| `:ime`: [Dictation.java](../ime/src/main/java/dev/flowtype/ime/Dictation.java) and friends | main (the keyboard) | The mic key, voice mode, putting text into the field, undo, spoken commands and edits |
| `:voice-client`: [VoiceClient.kt](../voice-client/src/main/kotlin/dev/flowtype/voice/client/VoiceClient.kt), [VoiceProtocol.kt](../voice-client/src/main/kotlin/dev/flowtype/voice/client/VoiceProtocol.kt) | main | Binds to `:voice` and turns Android `Message`s into callbacks. Exists so `:ime` never depends on `:voice` and never links a model runtime |
| `:voice`: [VoiceSessionService.kt](../voice/src/main/kotlin/dev/flowtype/voice/VoiceSessionService.kt) and the rest of `dev.flowtype.voice` | `:voice` | Microphone, speech detection, speech to text, cleanup, translation |

Only text, numbers and states cross between the processes. Audio never leaves `:voice` (docs/DECISIONS.md, "`:voice` owns the microphone"). `:voice` is a normal private process, not an isolated one, because isolated processes can't reach the GPU driver ("`:voice` is a normal private process").

Two words used below:

- **Raw text** is what the speech model wrote.
- **Clean text** is what the cleanup model (Gemma 4 E2B) made of it: fillers out, punctuation in, self-corrections applied. If anything goes wrong, the raw text is used instead.

## What happens when the user dictates

```mermaid
sequenceDiagram
    participant U as User
    participant K as Keyboard (Dictation)
    participant C as VoiceClient
    participant S as VoiceSessionService
    participant V as VoiceSession
    participant M as Models
    U->>K: finger down on mic key
    K->>C: warm(cleanUp, language)
    C->>S: bind, then WARM
    S->>M: load speech (and cleanup) model
    U->>K: hold, or tap, opens voice mode
    K->>C: start(extras)
    C->>S: START
    S-->>K: STATE LOADING, then LISTENING
    S->>V: run on its own thread
    loop every 0.1 s of sound
        V->>V: SileroVad marks speech
        V-->>K: LEVEL
        V->>M: decode new windows
        V-->>K: PARTIAL (shown as composing text)
    end
    U->>K: let go, or tap again
    K->>C: stop()
    C->>S: STOP
    V->>V: listen up to 0.2 s more (the tail)
    V->>M: final pass
    S-->>K: FINAL raw text, cleaning = true
    S->>M: clean what is left
    S-->>K: CLEANED clean text (or raw)
    K->>K: replace composing text, offer undo
```

### 1. The mic key

The key sits in the bar above the keys ([04 Keyboard UI](04-keyboard-ui.md) has the bar). Its touches go to [VoiceBar.java](../ime/src/main/java/dev/flowtype/ime/VoiceBar.java), which draws voice mode (an accent circle that grows to fill the bar, and ripples while listening) and times the hold. `VoiceBar` reports to `LatinIME` through `VoiceBar.Listener`, and `LatinIME` calls `Dictation`:

| `VoiceBar.Listener` | LatinIME hook | `Dictation` |
| --- | --- | --- |
| `onVoicePress` (finger down) | `onVoicePress` | `onPress()`: warm the models, microphone stays off |
| `onVoiceHold` (hold done, or tap in tap mode) | `onVoiceHold` | `onHold(field)`: enter voice mode and listen, or leave it |
| `onVoiceLetGo` (push to talk) | `onVoiceLetGo` | `onLetGo(field)`: stop, finish, then close voice mode |
| `onVoiceAgain` (push to talk, key down while still finishing) | `onVoiceAgain` | `onHoldAgain(field)` |
| `onVoiceTap` (tap in voice mode) | `CODE_SHORTCUT` through `onEvent` | `onKey(field)`: start or stop listening |

All the hooks are in `third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java`; search it for `mDictation`. The `field` argument is `dictationField()`, a string of package, field id, name and input type, so `Dictation` can tell when input moved to another field.

What the key does is the setting `Dictation.PREF_MIC_KEY`, one of three values:

- `MIC_TALK` (push to talk): hold the key while talking; letting go ends the dictation and voice mode closes once its text is in.
- `MIC_HOLD`: holding opens voice mode; taps start and stop listening; holding again closes it.
- `MIC_TAP`: a tap opens voice mode, otherwise as `MIC_HOLD`.

Until the user chooses, `Dictation.micKey()` follows the older Push to Talk switch (`PREF_PUSH_TO_TALK`, on by default), so a new install behaves as `MIC_TALK`. `VoiceBar.press()` turns the setting and whether the bar is open into what a finger going down begins. The hold time is `VoiceBar.HOLD_MS` (docs/DECISIONS.md, "A shorter hold for the mic key"). It is timed by the clock, not an animator: with Android's animations off an animator would finish at once, and the hold is there to prevent accidents.

Whether the key shows at all is `Dictation.keyWanted()`, called from upstream's `SettingsValues`: the Dictation switch (`PREF_DICTATION`), the field allowing it (no password or email fields), and `Dictation.speechReady()`. The keyboard can't see `:models`, so `speechReady()` loads `dev.flowtype.models.SpeechReadiness` by class name and asks it; `CleanupReadiness` and `LanguageReadiness` work the same way ([06 Models](06-models.md)). The keyboard never asks for the microphone permission itself: without it, a press opens the settings, which ask (`Env.openSettings(true)`).

### 2. Binding to `:voice`

`Dictation` talks to a `Session` interface. Its real implementation, the private class `Dictation.Client`, wraps a `VoiceClient`. Tests replace it with a fake, which is why so much of the flow can be unit-tested (`DictationFlowTest`).

[VoiceConnection.kt](../voice-client/src/main/kotlin/dev/flowtype/voice/client/VoiceConnection.kt) binds to `VoiceSessionService` by class name (`VoiceProtocol.SERVICE_CLASS`) when the first message is sent, and holds that message until the connection is up. `VoiceClient` binds with `Context.BIND_INCLUDE_CAPABILITIES`. That flag passes the keyboard's right to use the microphone while it is in front to the `:voice` process, which has no screen of its own.

`VoiceClient` runs one session at a time. Its `SessionTracker` numbers each session, and every reply carries the number in `arg1`, so a slow reply from an older session is dropped instead of landing in the wrong place. If `:voice` dies, `VoiceClient` reports `Problem.PROCESS_DIED` with the last partial text, and the keyboard keeps that text.

### 3. The messages

All in [VoiceProtocol.kt](../voice-client/src/main/kotlin/dev/flowtype/voice/client/VoiceProtocol.kt). The comments there are the reference; this is the map.

| Keyboard to voice | Meaning |
| --- | --- |
| `START` | Listen. Extras: `KEY_CLEANUP`, `KEY_SINGLE_LINE`, `KEY_VOCABULARY`, `KEY_LANGUAGE`, and in debug builds `KEY_DEBUG_CLIP` |
| `STOP` | Stop listening and send the text |
| `CANCEL` | Stop and forget |
| `WARM` | Load the models, no reply |
| `CLEAN` | Clean a text without listening (used by Apply as edit) |
| `TRANSLATE`, `STOP_TRANSLATING`, `WARM_TRANSLATOR` | The translator, below |

| Voice to keyboard | Meaning |
| --- | --- |
| `STATE` | `LOADING`, `LISTENING` or `TRANSCRIBING` |
| `LEVEL` | Sound level 0 to 1, for the ripples |
| `PARTIAL` | The text so far; a later one replaces it |
| `FINAL` | The raw text and why it ended (`Ended`). With `KEY_CLEANING` true, a `CLEANED` follows |
| `CLEANED` | The text to use, with a `Cleanup` outcome; unless that is `CLEANED` the text is the raw text. Carries `CleanupFacts` |
| `ERROR` | A `Problem`; the session is over |
| `TRANSLATED`, `NO_TRANSLATOR` | The translator, below |

`VoiceProtocol.Refused` names which drift guard rule turned a cleanup down. `CleanupFacts` holds only counts, times and states for the debug record; it has no field that can hold a word.

### 4. Listening

`VoiceSessionService.start()` checks the permission, opens the microphone (the inner class `Microphone`, an `AudioRecord` with the `VOICE_RECOGNITION` source at 16 kHz mono) and runs a [VoiceSession](../voice/src/main/kotlin/dev/flowtype/voice/VoiceSession.kt) on a thread named `voice-session`. The speech model loads on another thread at the same time, so the user can start talking at once. If the model can't load, the session ends at once instead of after the user has spoken.

The session reads 0.1 s at a time (`VoiceSession.CHUNK`), keeps all of it in a growing in-memory array, and feeds it to a `SpeechTracker`. [SileroVad.kt](../voice/src/main/kotlin/dev/flowtype/voice/SileroVad.kt) runs Silero VAD v5 in plain Kotlin from the official weights (`voice/src/main/assets/voice/silero_vad_v5.bin`) and gives each 32 ms frame a chance of speech. `SpeechTracker` turns that into "speech was heard", how long it has been quiet, and which stretches to keep: speech with 0.6 s on each side (`SpeechTracker.PAD`). Thresholds and why the weights run in Kotlin are in [docs/VAD.md](../docs/VAD.md).

A session stops by itself (`VoiceProtocol.Ended`) when:

- the user stops it (`STOPPED`);
- the phone locks or the screen goes off (`LOCKED`, checked every `LOCK_CHECK_MS`; folding can lock the phone without the keyboard being told);
- Android silences the microphone for 2 s (`SILENCED`, `VoiceSession.SILENCED_SAMPLES`);
- it reaches its longest length (`TOO_LONG`, `VoiceSession.MAX_SECONDS`, or `OWN_MODEL_SECONDS` for a language with its own speech model);
- nothing was said for `VoiceProtocol.NO_SPEECH_SECONDS` (`NO_SPEECH`).

If no speech was heard at all, the final text is empty and the speech model never runs, so silence and noise can't become made-up words.

### 5. Speech to text, and partial text

The bundle's speech model is Parakeet TDT 0.6B v3 ([Parakeet.kt](../voice/src/main/kotlin/dev/flowtype/voice/Parakeet.kt)). It hears audio in fixed 5 s windows (`Parakeet.WINDOW_MS`), started every 2.5 s (`EngineOptions.strideMs`). [MelFrontEnd.kt](../voice/src/main/kotlin/dev/flowtype/voice/MelFrontEnd.kt) turns each window into the log-mel spectrum NeMo models expect; the model runs on LiteRT; [Tokenizer.kt](../voice/src/main/kotlin/dev/flowtype/voice/Tokenizer.kt) turns token ids back into words.

While the user speaks, the session's inner class `Streaming` decodes again whenever enough new speech has come (`VoiceSession.FIRST_STEP` before the first words, then `STEP`). [StreamDecoder.kt](../voice/src/main/kotlin/dev/flowtype/voice/StreamDecoder.kt) remembers each window's result with a fingerprint of its audio, so a later pass decodes only the windows whose audio changed, usually the last one or two. The final pass therefore gives exactly what decoding the whole clip would, without redoing it. A window that decodes to nothing is tried once more 1 s earlier (`RETRY_SHIFT_MS`).

[WindowMerge.kt](../voice/src/main/kotlin/dev/flowtype/voice/WindowMerge.kt) joins the windows' words at their seams. It lines up the words two windows both wrote, by order and time, and the later window goes on from the last one they share. The class comment lists six repairs, each from audio that went wrong on the phone: a word said twice stays twice, a number one window wrote in digits and the next in words is written once, a phrase one window skipped is filled from its neighbour. Read that comment before changing it, and run `WindowMergeTest`.

On the keyboard, each `PARTIAL` becomes composing text: `Dictation.showLatest()` calls `Host.show()`, which `LatinIME` implements with `setComposingText`. Composing text is the underlined text an app shows as not final yet; replacing it is one call, so the text can change while the user speaks. Before it is shown, [DictationText.java](../ime/src/main/java/dev/flowtype/ime/DictationText.java) fits it to the cursor: a space before it unless there is one, a capital only at the start of a sentence (the first word is made lower case only if the dictionary knows it in lower case, so "John" stays), no spaces next to Chinese. "Heart emoji" and the like become the emoji in the keyboard, by [EmojiSpeech.java](../ime/src/main/java/dev/flowtype/ime/EmojiSpeech.java), so it works with cleanup on or off.

### 6. Stop, and the tail

People let go of the key as they say the last word, and the microphone hands sound over a little late. So after a stop by the user, `VoiceSession.lastMoment()` listens up to `VoiceSession.TAIL` (0.2 s) more, less if it has gone quiet. Then the final pass runs over the kept speech, and the service sends `FINAL`.

### 7. Cleanup

A session asks for cleanup with `KEY_CLEANUP`. The keyboard asks only if `Dictation.wantsCleanup()` (which calls `Host.wantsCleanup()` and `Host.isAddress()`): the Clean up switch (`Dictation.PREF_CLEANUP`) is on, `CleanupReadiness` says a cleanup model works here, the field is not a web address, and in the translator only when English is typed. The cleanup has only been tested in English.

In `VoiceSessionService`, the inner class `Cleaning` stands between the session and the keyboard. It starts loading the cleanup model as the session starts, and runs an [AheadCleanup](../voice/src/main/kotlin/dev/flowtype/voice/AheadCleanup.kt):

- **While the user speaks**, each partial text is cut into pieces by [CleanupPieces.kt](../voice/src/main/kotlin/dev/flowtype/voice/CleanupPieces.kt): whole sentences of at least `MIN_WORDS` words, with whatever the model must see together kept together (a correction and what it corrects, spoken commands, quotes, numbers read with pauses). A piece with at least `SETTLED_WORDS` words after it counts as finished and is cleaned at once. Only on the GPU: on the CPU it would slow the speech model down.
- **After the stop**, the final text is cut the same way. Pieces already cleaned are looked up by their exact raw text; the rest is cleaned in one go. A piece the speech model rewrote since simply isn't found, so nothing stale is used.
- `AheadCleanup.join()` puts the pieces' results together and fits them to the field.

Each piece goes through [Cleanup.run()](../voice/src/main/kotlin/dev/flowtype/voice/Cleanup.kt). The model is given text that fixed rules have already prepared, and its answer is checked by rules after. The order matters:

1. "New line" or "new paragraph" alone needs no model (`Cleanup.onlyBreaks`).
2. [SpokenMarks](../voice/src/main/kotlin/dev/flowtype/voice/SpokenMarks.kt) finds punctuation said aloud ("comma", "question mark") where it is clearly meant as a mark (`hear`).
3. [SpokenDigits](../voice/src/main/kotlin/dev/flowtype/voice/SpokenDigits.kt) writes numbers read out digit by digit in digits ("four one five, five five five, oh one three four" becomes 415-555-0134). The model dropped or moved digits otherwise.
4. `SpokenMarks.write` puts the marks in.
5. [SpokenCaps](../voice/src/main/kotlin/dev/flowtype/voice/SpokenCaps.kt) puts the word after "all caps" in capitals.
6. The model cleans the text with the prompt (`CleanupEngine.clean`).
7. If the model lost a list's counting words, the prepared text is kept for the list (`SpokenLists.lost`).
8. Fixed rules after the model: bold markers it added are removed (`Cleanup.plain`), "new line" and "new paragraph" become breaks wherever the model left or lost them (`Cleanup.withBreaks`), brackets and capitals asked for are put back (`SpokenMarks.keepBrackets`, `SpokenCaps.keep`), and a one-line field gets no line breaks or final full stop (`CleanupHints.fit`).
9. [DriftGuard](../voice/src/main/kotlin/dev/flowtype/voice/DriftGuard.kt) compares the words of both texts. Too many words added or lost, a name or a run of digits changed, or "scratch that" removed without what it took back, and the clean text is thrown away: the outcome is `DRIFTED` and the raw text is used. A prompt alone is no guarantee the model cleans instead of answering (docs/DECISIONS.md, 2026-12-20 and "Cleanup prompt v3, with a stricter drift guard").

[SpokenLists](../voice/src/main/kotlin/dev/flowtype/voice/SpokenLists.kt) lays out "First, ... Second, ..." or "bullet ..." as a list in `AheadCleanup.join`, over the whole dictation, because a list's items may have been cleaned in different pieces. The keyboard starts the next dictation after a list on a new line (`DictationText.endsInList`).

Whatever goes wrong, the answer is the raw text: no model (`NO_MODEL`), a failure (`FAILED`), more than `Cleanup.LIMIT_MS` in all, the load included (`TIMED_OUT`), or the guard (`DRIFTED`). That rule is why cleanup can be changed without risking the user's words.

### 8. Into the field, and the keyboard's timeouts

When `FINAL` arrives, `Dictation.onFinal()` first checks two things that need no model, with or without cleanup:

- Is it a command? [DictationCommand.java](../ime/src/main/java/dev/flowtype/ime/DictationCommand.java) matches "delete that" and "undo that" (and a few other ways to say them) said on their own. They act on the last dictation.
- Is it a clear edit of the last dictation? [SpokenEdit.java](../ime/src/main/java/dev/flowtype/ime/SpokenEdit.java) matches "change Tuesday to Wednesday", "remove the last word", or a dictation that starts with "scratch that". Only clear evidence counts (docs/DECISIONS.md, "Spoken edits only on clear evidence, a button for the rest").

Otherwise, if `cleaning` is true (and the field is not an address bar), the raw text stays as composing text while the clean text comes, and the bar shows busy. Then:

- **Within `Dictation.CLEANING_MS` (3 s):** `onCleaned()` asks the app whether the raw text is still right before the cursor (`Host.holds`, which reads the field, not a cache). If it is, the clean text replaces it in one commit. If the app changed the text itself, as when it turns a name into a chip, the text is left as it is.
- **After 3 s:** the raw text is let go, so the user is not held up. A clean text that comes within `LATE_MS` more (7 s) still takes its place, if the field still ends with the raw text and nothing was typed, moved or dictated since (`Dictation.onLate`; docs/phases/phase-11.md, decision 2). The voice process itself gives up at `Cleanup.LIMIT_MS`, 10 s, so the two limits meet.

Typing, swiping, moving the cursor, another field, the keyboard closing (folding closes it too) or the screen going off all end a session and keep the text shown so far (`interrupt()`, `pause()`, `onCursorMoved()`). docs/DECISIONS.md, "Dictated text: fitted to the cursor, kept when anything interrupts".

### 9. Undo, spoken edits and Apply as edit

The keyboard keeps the last dictation in memory, as it is in the field and as it was said (`mLastShown`, `mLastSaid`), until the user types, moves the cursor or leaves the field. It is never written anywhere.

- **Undo chip.** After a cleanup that changed the text, `Host.offerUndo()` shows a chip in the bar with what was said. A tap on it, or backspace right after (the `CODE_DELETE` hook in `LatinIME`), calls `Dictation.undo()`, which puts the raw text back.
- **"Delete that" / "undo that".** Remove the last dictation, or put back what was said before its cleanup or deletion. Enter keeps the last dictation within reach of "delete that" (`onEnter`).
- **Clear edits** are made at once by `SpokenEdit`, with no model.
- **Maybe edits.** A dictation that only may correct the one before ("actually, make it four") is written as text. If `SpokenEdit.mayCorrect()` says so, the bar shows an **Apply as edit** button (`Host.offerEdit`). A tap calls `Dictation.applyEdit()`: both dictations go back to `:voice` as a `CLEAN` message with the hint `correction`, so the model works the correction in. The keyboard waits `Dictation.REWORK_MS` and accepts the answer only if it is `CLEANED` and `SpokenEdit.tookIn()` shows the correction was worked in rather than repeated.

### 10. Names & Terms

The user's own names and terms are on the settings page Names & Terms ([VocabularyPage.kt](../settings/src/main/kotlin/dev/flowtype/settings/pages/VocabularyPage.kt)), stored in the keyboard's preferences one a line by [VocabularyList.java](../ime/src/main/java/dev/flowtype/ime/VocabularyList.java): the term, then a tab and how it sounds. Each `START` carries the list (`KEY_VOCABULARY`).

In `:voice`, [Vocabulary.kt](../voice/src/main/kotlin/dev/flowtype/voice/Vocabulary.kt) matches the list to what the speech model wrote by how words sound, in code (docs/DECISIONS.md, "Names and terms are matched by sound in code; the model only answers questions"):

- What was written is not an ordinary word and sounds the same: `fix()` puts the term in its place, in partial and final texts alike.
- It could have been meant as written: `maybe()` passes it to the cleanup model as a question. The prompt file has a part after a line `[vocabulary]` that is only sent then (`CleanupPrompt`).

`DriftGuard` treats a listed term as said, so putting one in is not "adding words". The list is never logged. It is skipped for a language with its own speech model, since it matches by English sounds.

### 11. Address bars

`Dictation.isAddress()` is true for fields of type `TYPE_TEXT_VARIATION_URI`, such as a browser's address bar. People mostly search there, and the browser completes what is typed, which changing composing text would upset. So in those fields nothing is shown while speaking, there is no cleanup, and the final text goes in at once, fitted as a search would be typed (`DictationText.fitSearch`). Test any change here in a normal field, a one-line field and an address bar.

## The translator

The translator is a bar above the keys with its own text box (docs/phases/phase-8.md). It uses the same cleanup model with a translation prompt. It is the one exception to "no model in the typing path", and only while the translator is open (docs/DECISIONS.md, 2026-12-23, "Translator: Gemma 4 E2B, and an exception to 'no LLM in the typing path'").

```
keys ──> TranslatorBox ──(pause 400 ms)──> TranslatorRequests ──> TranslatorClient ──Messenger──> VoiceSessionService
                                                                                                    └─ Translator (Gemma) ─ TranslationGuard
TranslatorBar <── TRANSLATED <────────────────────────────────────────────────────────────────────────┘
   └─ Insert ──> the app's field
```

- [TranslatorBar.java](../ime/src/main/java/dev/flowtype/ime/TranslatorBar.java) is the view: two language menus with a swap button, the typed text and its translation, a speaker by each, Insert, and the X.
- [TranslatorBox.java](../ime/src/main/java/dev/flowtype/ime/TranslatorBox.java) is the translator's own text field, in memory only. While the translator is open, `LatinIME.getCurrentInputEditorInfo()` and the input connection point at this box, so autocorrect, suggestions, swipe and dictation work in it as in any field. Tapping the app's field types there again with the translator still open (`typeInApp`, `TranslatorBar.isTapInApp`).
- [TranslatorRequests.java](../ime/src/main/java/dev/flowtype/ime/TranslatorRequests.java) decides when to ask: once typing pauses for `PAUSE_MS`, and only for the newest text. While a dictation runs nothing is asked (`setHeld`), because a dictation and a translation can't have the model at once.
- [TranslatorClient.kt](../voice-client/src/main/kotlin/dev/flowtype/voice/client/TranslatorClient.kt) sends `TRANSLATE` and keeps only the answer to the newest request (`Latest`). It binds without `BIND_INCLUDE_CAPABILITIES`: it needs no microphone.
- In `:voice`, `LatestOnly` runs one translation at a time and stops one that a newer text replaced. A translation that comes during a dictation waits for it to end. [Translator.kt](../voice/src/main/kotlin/dev/flowtype/voice/Translator.kt) builds the message (`Translator.message`, the prompt the benchmark scored), refuses texts over `VoiceProtocol.TRANSLATION_MAX_CHARS`, and gives up after `Translator.LIMIT_MS`. "Half past six" is written 6:30 before the model sees it (`clockInDigits`).
- [TranslationGuard.kt](../voice/src/main/kotlin/dev/flowtype/voice/TranslationGuard.kt) checks what code can check without knowing the languages: that it is a translation at all (`NOT_TRANSLATED`), and that links, addresses and numbers came through (`CHECK` if not). A wrong word gets past it, which is why the user always sees the translation before Insert.
- [TranslatorLanguages.java](../ime/src/main/java/dev/flowtype/ime/TranslatorLanguages.java) holds the pair; one side is always English. The languages are `VoiceProtocol.TRANSLATOR_LANGUAGES` (English, Spanish, French, Chinese), the ones that passed the benchmark.
- Dictating Chinese into the box uses Fun-ASR-Nano, an extra download (`VoiceProtocol.OWN_SPEECH_MODEL`, `TranslatorLanguages.ownSpeechModel`). If it isn't installed, the hold opens the settings page that offers it.
- [TranslatorSpeaker.java](../ime/src/main/java/dev/flowtype/ime/TranslatorSpeaker.java) reads a text aloud with the phone's text-to-speech app, through [PhoneSpeech.java](../ime/src/main/java/dev/flowtype/ime/PhoneSpeech.java). It uses only voices that are installed and need no connection (`TranslatorSpeaker.choose`), and sends text only when the user taps a speaker. This is the one place text leaves Futhok for another app besides the field being typed in, and the privacy page says so.
- [TranslatorClose.java](../ime/src/main/java/dev/flowtype/ime/TranslatorClose.java) is the X: with text in the box, a press empties it and turns the X red; a press on the red X closes.

With no working cleanup model (Lite, or none installed), `:voice` answers `WARM_TRANSLATOR` with `NO_TRANSLATOR`, and the keyboard closes the translator and opens the Voice Dictation page.

## Engines

[Engines.kt](../voice/src/main/kotlin/dev/flowtype/voice/Engines.kt) holds the interfaces and the one place that picks an engine:

- `SpeechEngine` (`transcribe`) and `CleanupEngine` (`clean`, `reply`, `prepare`). Each is used from one thread at a time.
- `VoiceEngines.speech()` and `VoiceEngines.cleanup()` choose by the engine name in the model list: `parakeet` and `phonon` on LiteRT, `fun-asr` and `litert-lm` on LiteRT-LM.
- `Backend` is `CPU`, `GPU` or `NPU`. Which one a model uses is not decided here: each model in the list names its backends in order, and the self-test finds the first that works on this phone ([06 Models](06-models.md)). The service reads it from `VoiceModels.Lease.working(role)`.
- `EngineOptions` are settings the app leaves at their defaults and the benchmark varies.
- `CleanupHints` carries what the cleanup may know besides the text (possible vocabulary terms, a one-line field, a correction) and fits and guards the result. `CleanupPrompt` loads `voice/src/main/assets/voice/cleanup_prompt.txt`.

| Engine | Runtime | Notes |
| --- | --- | --- |
| [Parakeet.kt](../voice/src/main/kotlin/dev/flowtype/voice/Parakeet.kt) | LiteRT | The speech model. Windowed (`WindowedSpeech`), so it streams. Picks a Qualcomm SM8750 NPU build if one is among its files |
| [Phonon.kt](../voice/src/main/kotlin/dev/flowtype/voice/Phonon.kt) | LiteRT | The fallback speech model. Not windowed: it transcribes once, at the end |
| [FunAsr.kt](../voice/src/main/kotlin/dev/flowtype/voice/FunAsr.kt) | LiteRT-LM | Chinese, for the translator. Hears at most `FunAsr.MAX_SECONDS` at once, so longer speech is cut where it is quietest |
| [LiteRtLm.kt](../voice/src/main/kotlin/dev/flowtype/voice/LiteRtLm.kt) | LiteRT-LM | Cleanup and translation with any `.litertlm` model: greedy, thinking off, a fresh conversation per text, speculative decoding on the GPU |
| [LiteRt.kt](../voice/src/main/kotlin/dev/flowtype/voice/LiteRt.kt) | LiteRT | Shared setup: accelerator, CPU threads, caches, and freeing it all |

Three things to know about the runtimes:

- **Their logs are off.** `LiteRtLm` and `FunAsr` set `Engine.setNativeMinLogSeverity(LogSeverity.INFINITY)`, because the runtime's own log could hold what was dictated. Failures still arrive as exceptions. Keep it that way.
- **Files and caches.** Installed files are named by their SHA-256 ([06 Models](06-models.md)); LiteRT-LM goes by a file's ending, so `LiteRtLm.withEnding()` makes a link with the right ending. Prepared weights and GPU programs go in the app's cache folder `voice/` (`VoiceEngines.CACHE_FOLDER`), which `:models` cleans when a model is gone.
- **The build.** `voice/build.gradle.kts` excludes the plain `litert` artifact: LiteRT-LM needs the build of LiteRT the module depends on, and whoever uses the module must keep the plain one off the classpath (docs/BENCHMARKS.md). It also copies LiteRT's third-party notices out of the packages into the app's assets.

## When models are loaded and freed

[VoiceProcess.kt](../voice/src/main/kotlin/dev/flowtype/voice/VoiceProcess.kt) has `require()`, called in `VoiceSessionService.onCreate()` and `SelfTestService`: a model loaded in any other process fails at once and clearly. `VoiceTest` checks that every component in the `:voice` manifest runs in `:voice`.

Each model is held in a `Warm` (in [VoiceSession.kt](../voice/src/main/kotlin/dev/flowtype/voice/VoiceSession.kt)): loaded on first `get()`, given back with `release()`, freed after `VoiceSessionService.IDLE_MS` (ten minutes) without a user. The cleanup model takes longer to load than a short dictation lasts, which is why it is ten minutes and not two (docs/phases/phase-11.md, decision 1). While idle, it checks every `MEMORY_CHECK_MS` (30 s) whether the phone is short of memory (`shortOfMemory`: Android says so, or less than twice its low mark is left) and frees itself at once if so.

- A finger on the mic key sends `WARM`, so loading starts before the hold is over.
- A session also *starts* the service (`keepWarm`), so the models outlive the keyboard's connection for those minutes. When every model is freed, `freed()` runs `System.gc()` and `stopSelf()`, and Android may then end the process whenever it needs the memory.
- Only one speech model is loaded at a time: Chinese and English speech models plus the cleanup model would take too much memory (`freeOtherSpeech`).
- `onUnbind` cancels any session: the microphone never outlives its user, even if the keyboard's process dies.

Memory and load-time measurements are in [docs/BENCHMARKS.md](../docs/BENCHMARKS.md) ("Ten minutes of dictation with cleanup", "Short dictations after a pause").

## The debug record of dictations

[DictationRecord.java](../ime/src/main/java/dev/flowtype/ime/DictationRecord.java) exists to find why a cleanup did not run or a text was doubled (docs/phases/phase-11.md, task 1). It is on only in debug builds (`DictationRecord.sOn` is `BuildConfig.DEBUG`). Each entry holds times, counts, outcomes, the `CleanupFacts`, and the name of the app; it has no field for a word that was said. It keeps the last `KEPT` entries, in memory only. The debug screen `DictationCheckActivity` (`app/src/debug`) shows it at the bottom. If you add a field, it must be a number, a state or a time.

The same screen can play a 16 kHz, 16-bit mono PCM file from the app's files folder instead of the microphone (`Dictation.sDebugClip`, `VoiceProtocol.KEY_DEBUG_CLIP`, [DebugClips.kt](../voice/src/debug/kotlin/dev/flowtype/voice/DebugClips.kt)). The release build's `DebugClips` always returns null. [02 Setup](02-setup.md) covers the debug screens.

## Changing the cleanup prompt safely

The prompt is `voice/src/main/assets/voice/cleanup_prompt.txt`. It must be byte for byte the same as the prompt that was scored, `eval/cleanup/system_prompt_v4.txt`; `VoiceTest.theAppShipsThePromptThatWasScored` fails otherwise. So a change is always:

1. Write the new prompt as a new file in `eval/cleanup/` (the earlier versions stay, for comparison).
2. Score it on the phone with the bench, on all case sets, with `pieces=on` so it is cleaned as the app cleans it:

```bash
tools/bench/bench.py run cleanup --engine litertlm --backend gpu --model models-local/gemma-4-E2B-it-litert-lm/gemma-4-E2B-it.litertlm --prompt eval/cleanup/system_prompt_v4.txt --option wrap=dictation --option pieces=on --cases reported cases drafts long
```

   (with your new file as `--prompt`, and once more with `--cases spoken`). The bench app runs the app's own engines and `PiecewiseCleanup` (in `AheadCleanup.kt`), then scores what the user would see, after the drift guard, with `tools/bench/metrics.py`. What is scored is in [docs/BENCHMARKS.md](../docs/BENCHMARKS.md), "What is measured".
3. Compare with the current prompt's numbers, case by case. New cases start in `eval/cleanup/drafts.jsonl` until the owner has reviewed them. Don't tune against a set and then report the same set as proof.
4. Copy the new file over `cleanup_prompt.txt`, point `VoiceTest` at it (and the `evaluatedPrompt` input in `voice/build.gradle.kts`, so the test reruns when that file changes), and report the numbers in the phase notes with the device and build.

Keep the `[vocabulary]` line and the `{maybe}` placeholder if the vocabulary part stays. The text reaches the model inside `<dictation>` tags (`EngineOptions.wrapDictation`), which the prompt expects.

Often a rule in code is the better fix. Digits, punctuation said aloud, "all caps", lists and line breaks all moved out of the prompt into the `Spoken*` classes and `Cleanup.withBreaks`, because the model did them unreliably. A new rule goes in its own small class with a unit test, and `DriftGuard.COMMANDS` must learn any spoken command words the clean text is allowed to drop.

Never commit recordings, bench outputs with text in them, or anything under `eval-local/` or `models-local/`. The bench writes raw outputs to `eval-local/runs/`, which Git ignores; only the numbers-only tables in `bench/results/` are committed. `WindowDumpTest` reads window dumps from `eval-local/reported/windows` if they are there, and does nothing otherwise.

## Files

### `:voice-client`

| File | Job |
| --- | --- |
| [VoiceProtocol.kt](../voice-client/src/main/kotlin/dev/flowtype/voice/client/VoiceProtocol.kt) | Every message, key, state and outcome between the keyboard and `:voice` |
| [VoiceClient.kt](../voice-client/src/main/kotlin/dev/flowtype/voice/client/VoiceClient.kt) | The keyboard's side of a dictation; `SessionTracker` drops replies from old sessions |
| [VoiceConnection.kt](../voice-client/src/main/kotlin/dev/flowtype/voice/client/VoiceConnection.kt) | Binds to the service by name, holds a message until connected, reports a dead process |
| [TranslatorClient.kt](../voice-client/src/main/kotlin/dev/flowtype/voice/client/TranslatorClient.kt) | The keyboard's side of the translator; `Latest` keeps only the newest answer |
| [CleanupFacts.kt](../voice-client/src/main/kotlin/dev/flowtype/voice/client/CleanupFacts.kt) | Counts and times of a cleanup for the debug record, never words |

### `:voice`

| File | Job |
| --- | --- |
| [VoiceSessionService.kt](../voice/src/main/kotlin/dev/flowtype/voice/VoiceSessionService.kt) | The bound service: receives messages, owns the microphone, keeps models warm, runs cleanup and translation |
| [VoiceSession.kt](../voice/src/main/kotlin/dev/flowtype/voice/VoiceSession.kt) | One dictation: listening, partial text, the tail, the final pass. Also `Warm`, a model kept loaded for a while |
| [SileroVad.kt](../voice/src/main/kotlin/dev/flowtype/voice/SileroVad.kt) | Speech detection in Kotlin; `SpeechTracker`, and `SpeechTrim`/`SessionReplay` for the bench |
| [StreamDecoder.kt](../voice/src/main/kotlin/dev/flowtype/voice/StreamDecoder.kt) | Decodes growing audio window by window, reusing unchanged windows |
| [WindowMerge.kt](../voice/src/main/kotlin/dev/flowtype/voice/WindowMerge.kt) | Joins overlapping windows' words at the seams |
| [Parakeet.kt](../voice/src/main/kotlin/dev/flowtype/voice/Parakeet.kt) | Parakeet TDT v3 on LiteRT |
| [Phonon.kt](../voice/src/main/kotlin/dev/flowtype/voice/Phonon.kt) | Phonon-2.5 English on LiteRT, the fallback |
| [FunAsr.kt](../voice/src/main/kotlin/dev/flowtype/voice/FunAsr.kt) | Fun-ASR-Nano on LiteRT-LM, Chinese for the translator |
| [MelFrontEnd.kt](../voice/src/main/kotlin/dev/flowtype/voice/MelFrontEnd.kt) | NeMo's log-mel spectrum for Parakeet |
| [Tokenizer.kt](../voice/src/main/kotlin/dev/flowtype/voice/Tokenizer.kt) | Token ids back to text |
| [LiteRt.kt](../voice/src/main/kotlin/dev/flowtype/voice/LiteRt.kt) | Shared LiteRT setup |
| [LiteRtLm.kt](../voice/src/main/kotlin/dev/flowtype/voice/LiteRtLm.kt) | The cleanup and translation engine on LiteRT-LM |
| [Engines.kt](../voice/src/main/kotlin/dev/flowtype/voice/Engines.kt) | Engine interfaces, `VoiceEngines`, `CleanupHints`, `CleanupPrompt` |
| [Cleanup.kt](../voice/src/main/kotlin/dev/flowtype/voice/Cleanup.kt) | One cleanup: rules before, the model, rules after, the guard; line breaks |
| [AheadCleanup.kt](../voice/src/main/kotlin/dev/flowtype/voice/AheadCleanup.kt) | Cleans finished pieces while the user talks; `PiecewiseCleanup` for the bench |
| [CleanupPieces.kt](../voice/src/main/kotlin/dev/flowtype/voice/CleanupPieces.kt) | Where a dictation may be cut |
| [DriftGuard.kt](../voice/src/main/kotlin/dev/flowtype/voice/DriftGuard.kt) | Refuses a clean text that strays from what was said |
| [SpokenDigits.kt](../voice/src/main/kotlin/dev/flowtype/voice/SpokenDigits.kt) | Digits read one by one, written in digits |
| [SpokenMarks.kt](../voice/src/main/kotlin/dev/flowtype/voice/SpokenMarks.kt) | Punctuation said aloud, written as the mark |
| [SpokenCaps.kt](../voice/src/main/kotlin/dev/flowtype/voice/SpokenCaps.kt) | "All caps" for the next word |
| [SpokenLists.kt](../voice/src/main/kotlin/dev/flowtype/voice/SpokenLists.kt) | Numbered and bulleted lists |
| [Vocabulary.kt](../voice/src/main/kotlin/dev/flowtype/voice/Vocabulary.kt) | Names & Terms matched by sound |
| [Translator.kt](../voice/src/main/kotlin/dev/flowtype/voice/Translator.kt) | One translation with the cleanup model; `LatestOnly` |
| [TranslationGuard.kt](../voice/src/main/kotlin/dev/flowtype/voice/TranslationGuard.kt) | Checks a translation for links, numbers and being one |
| [SelfTestService.kt](../voice/src/main/kotlin/dev/flowtype/voice/SelfTestService.kt) | Runs the self-tests for `:models`; `SelfTestCases` |
| [VoiceProcess.kt](../voice/src/main/kotlin/dev/flowtype/voice/VoiceProcess.kt) | Fails if a model is loaded outside `:voice` |
| `src/debug/.../DebugClips.kt`, `src/release/.../DebugClips.kt` | A clip instead of the microphone, debug builds only |
| `src/debug/.../ForcedOutcomes.kt`, `src/release/.../ForcedOutcomes.kt` | Forced self-test results, debug builds only ([06 Models](06-models.md)) |
| `src/main/assets/voice/` | The cleanup prompt, Silero weights, the self-test clip, common words for `Vocabulary` |

### `:ime` (voice parts)

| File | Job |
| --- | --- |
| [Dictation.java](../ime/src/main/java/dev/flowtype/ime/Dictation.java) | The mic key's logic: voice mode, the field, timeouts, undo, commands, edits |
| [DictationText.java](../ime/src/main/java/dev/flowtype/ime/DictationText.java) | Fits text to the cursor: spaces, capitals, search-style for address bars |
| [DictationCommand.java](../ime/src/main/java/dev/flowtype/ime/DictationCommand.java) | "Delete that", "undo that" |
| [SpokenEdit.java](../ime/src/main/java/dev/flowtype/ime/SpokenEdit.java) | Clear edits of the last dictation; whether to offer Apply as edit |
| [DictationRecord.java](../ime/src/main/java/dev/flowtype/ime/DictationRecord.java) | Debug-only record of the last dictations, no words |
| [VoiceBar.java](../ime/src/main/java/dev/flowtype/ime/VoiceBar.java) | Voice mode's look, and the hold and tap timing |
| [VocabularyList.java](../ime/src/main/java/dev/flowtype/ime/VocabularyList.java) | Names & Terms in the keyboard's preferences |
| [EmojiSpeech.java](../ime/src/main/java/dev/flowtype/ime/EmojiSpeech.java) | "Heart emoji" becomes the emoji |
| `Translator*.java`, [PhoneSpeech.java](../ime/src/main/java/dev/flowtype/ime/PhoneSpeech.java) | The translator, above |

## Rules and traps

- **The raw text is the floor.** Every new failure path in cleanup or translation must end in the raw text (or no translation), never in an error that loses words.
- **No words in logs, files or the debug record.** Not in an exception message either. The runtimes' logs stay off.
- **Read the field before replacing.** `Host.holds()` before any `replace()`. Apps change their own text, report cursors late or twice, and Compose fields behave differently from classic `EditText`.
- **The strip is three things.** The suggestion strip is also the voice bar and the translator bar. A change to one can break the others.
- **Rules, not prompts, for anything exact.** Digits, commands and layout are done in code because the model was unreliable at them, and the guard was then right to refuse its answer.
- **Measure.** A change to a prompt, the guard, the pieces or the merge reports bench numbers before and after (CLAUDE.md, "quality changes must report the eval numbers").

## How to test changes here

- Unit tests, on the computer: `./gradlew :voice:testDebugUnitTest`, `./gradlew :voice-client:testDebugUnitTest`, and the `:ime` tests named `Dictation*`, `SpokenEdit*`, `Translator*`, `VoiceBar*`, `VocabularyList*` and `EmojiSpeech*`. `./gradlew check` runs all of them.
- Silero's weights: `python3 -m unittest discover -s tools/vad` ([docs/VAD.md](../docs/VAD.md)).
- Bench scoring: `python3 -m unittest discover -s tools/bench`.
- On a phone: dictation needs the real models, so an emulator can't run it. Use `DictationCheckActivity` and the record at its bottom, and [docs/BENCHMARKS.md](../docs/BENCHMARKS.md) for speed and quality. Try a normal field, a one-line field, an address bar, a Compose field, the translator, and folding mid-dictation.

## Where to go next

- [06 Models](06-models.md): how the models are listed, downloaded, verified and tested.
- [08 Privacy](08-privacy.md): how the rules that touch dictation are enforced.
- [09 Testing](09-testing.md) and [10 Recipes](10-recipes.md) ("change the cleanup prompt", "add a language").
- Reference: [docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md), [docs/BENCHMARKS.md](../docs/BENCHMARKS.md), [docs/VAD.md](../docs/VAD.md), [docs/DECISIONS.md](../docs/DECISIONS.md), and the phase notes [phase-3](../docs/phases/phase-3.md), [phase-4](../docs/phases/phase-4.md), [phase-8](../docs/phases/phase-8.md), [phase-11](../docs/phases/phase-11.md).
