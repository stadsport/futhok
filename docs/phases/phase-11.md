# Phase 11: Smarter dictation

**Status: approved by the owner on 2026-12-25, with the recommendations below (decision 7 was withdrawn); task 1 is in progress.** The owner's request: the cleanup is inconsistent. Sometimes it doesn't run, and sometimes it runs but leaves a second copy of the text that is not cleaned up. They want the cleanup and the dictation helpers refined and made as smart as possible. The rules stay as they are: nothing needs the internet, no dictated word is logged or stored, and the model never takes part in typing.

**Exit:** on the Fold7, over 200 dictations played through the mic key (short and long, model cold and warm, tap, hold and push to talk, in the debug field and in the owner's own apps):
- no text is doubled or lost;
- every dictation is either cleaned or the keyboard says why it was kept as said, and fewer than 2 in 100 are kept as said because of time;
- the reviewed test set still passes in full, and the new, harder set (task 6) passes at the number agreed after its baseline;
- clean text arrives within 2 s of the end of speech for 50 words (as in Phase 4) and for a 2-second dictation after ten idle minutes.

## What already exists
- **Cleanup** (Phase 4): Gemma 4 E2B on the GPU, prompt v4, cleaning while talking (`AheadCleanup`), a drift guard that keeps the raw text when the clean text strays, undo by backspace or chip, "delete that" and "undo that", spoken edits, Names and terms. 86 of 86 reviewed cases; 1.44 s median to clean text for about 48 words.
- **Not known today:** how often a real dictation is cleaned. The keyboard gets an outcome for each one (cleaned, unchanged, drifted, timed out, no model, failed) and shows none of them. A dictation kept as said looks the same as one that needed no cleaning.

## What the code already shows
Read on 2026-12-25, not yet reproduced on the phone. Task 1 confirms or rules out each.

**Why the cleanup sometimes doesn't run**
1. **A cold model against a 3-second limit.** The cleanup model is freed after 2 idle minutes (`VoiceSessionService.IDLE_MS`) and takes about 4.0 s to load (`bench/results/20261222-163137-*`). The limit of 3 s (`Cleanup.LIMIT_MS`) counts from the raw text and includes waiting for the load. Loading starts when the finger goes down on the mic key, so a dictation of more than about 4 s is fine, but a short one after a pause can run out of time. Hold while Speaking, the default, makes short dictations the usual kind.
2. **No cleaning ahead until the model is loaded,** so after a pause even a long dictation has more left to clean after the stop.
3. **Heat.** At 41.9 °C the GPU ran at about half speed (Phase 4, task 5), which pushes ordinary dictations towards the limit.
4. **The drift guard** keeps the raw text for a whole piece (8 words or more) when one sentence in it fails, and says nothing.
5. **A cursor report from the app ends the dictation.** `LatinIME.onFieldSelectionChanged` pauses dictation for any cursor change the keyboard did not expect, which cancels the cleanup. Apps that report late or out of order (browsers, some chat apps) may trigger it without the user touching anything.

**Why a second copy can appear**
6. **The keyboard trusts the underline.** While listening and cleaning, the dictated text is composing (underlined) text, and the final write is `commitText`, which replaces the composing text. If the app has ended the composing state in the meantime, as apps do when they restart input, the write adds the text again instead of replacing it. `Dictation.onCleaned` checks that the raw text is before the cursor (`holds`), but not that it is still the composing text. The same holds for each partial text while speaking (`show`) and for the write after an error (`put`).

## Decisions for the owner
1. **Keeping the model loaded.** Recommended: **10 minutes instead of 2** after the last dictation, and still freed at once when the phone runs low on memory. It costs about 1.6 GB of memory and 1.5 GB of graphics memory for those minutes (Phase 4, task 8). The alternative is to keep 2 minutes and rely on decision 2 alone.
2. **A late cleanup.** Recommended: **don't throw it away.** After 3 s the raw text is released as now, so you are never held up; if the clean text arrives within 10 s and the text is still as it was, it is swapped in as usual, and if you have gone on typing, the bar offers it as a chip. Today it is dropped.
3. **Saying what happened.** Recommended: when a dictation is kept as said, **the bar says so in two or three words** ("Kept as said") with a **Clean up** chip that tries again. Nothing is shown when the cleanup worked or had nothing to change.
4. **A floor without the model.** Recommended: when the model can't answer, **code still removes "um" and "uh", doubled words and fixes capitals**, so a dictation is never left fully raw. It never changes anything else, and undo works as for a cleanup. This also improves the Lite bundle, which has no cleanup model.
5. **Style by app.** Wispr Flow writes differently for chat, email and notes. Recommended: **three kinds, worked out from the app and field, never from its text** (chat, email, everything else), each with a choice of As Said, Casual or Formal on the Voice Dictation page; the default is today's behaviour for all three. Casual drops the final full stop of a one-line message; Formal writes full sentences and paragraphs.
6. **What the model may read.** It cleans better when it knows what came before (a name's spelling, whether a sentence is being continued). Recommended: **only your earlier dictations in the same field, never typed text**, which keeps Phase 4's promise. Reading the typed text before the cursor would help more and would stay on the phone, but it changes a non-negotiable, so it is your call and I recommend against it.
7. **Names from your contacts.** Recommended: **an opt-in switch, off by default**, that adds your contacts' names to Names and terms for matching by sound. The names stay on the phone. It needs the contacts permission. **Withdrawn on 2026-12-25, before any work:** the recommendation was wrong. The app gave up the contacts permission on 2026-12-24 for Google Play's policy (docs/DECISIONS.md), and this would bring it back. Names and terms, and the offer in task 10 to save a name you fixed, stay.
8. **Shortcuts you say.** Recommended: **yes, small.** A list on the Voice Dictation page: say "my address" as a dictation on its own and the saved text is written. You type each one in; nothing is learned by itself. Matched by code, not the model.
9. **Rewriting on request** ("make that friendlier", "turn that into a list"). Phase 4 left it out, because the model then writes freely and the drift guard can't check it. Recommended: **lists and paragraphs yes** (the words stay the same, so the guard still works), **tone changes no.** The owner: tone rewrites stay out completely, as beyond what the keyboard should do.
10. **A larger model.** Recommended: **measure Gemma 4 E4B on the Fold7 before deciding**, as a possible Max bundle. It needs a download, which I will ask for with its source, size and licence when task 11 comes. If it is not clearly better on the harder set within the time limit, it stays out.
11. **Real misses as test cases.** The test set should grow from dictations that went wrong, but the app must not store them. Recommended: **you tell me the sentence in chat, or write it into the cases file**, as until now. I recommend against a "save this dictation" button, even in debug builds.

## What the owner wants dictation to do
Given in chat on 2026-12-25, after the first fixes. Each is a thing to measure, with test sentences, and not only to build.

| The owner's words, in short | Where it stands | Task |
| --- | --- | --- |
| "New line" or "new paragraph" at a natural pause structures the text. | Works; by fixed rules since 2026-12-25, also at the end of a dictation. | done, 5 checks it |
| Lists: "one... two..." or "first... second..." become clean numbered or bulleted lists, the spoken markers gone. | Built 2026-12-25, by fixed rules (`SpokenLists`): 14 of 14 on the Fold7. | 7, first part |
| Punctuation is added from the pauses, and can be said: "comma", "period", "question mark". "All caps [word]" capitalises that word. | Built 2026-12-25, by fixed rules (`SpokenMarks`, `SpokenCaps`): 16 of 16 and 9 of 9 on the Fold7. | 7, first part |
| "Actually", "scratch that", "never mind" drop the false start and keep the corrected version ("Let's meet at 2... actually 3"). | Mostly works; 9 of 12 reported corrections on the Fold7, the misses listed under "Fixed first". | 4, 7 |
| "Delete that" or "undo" removes the last dictated phrase. | Works by fixed rules, with more wordings since 2026-12-25. | done, 5 checks it |

Task 6's new cases cover each row with at least ten sentences, look-alikes included ("the first thing I noticed", "a period of two weeks", "actually, I liked it").

## Tasks

### Part A: every dictation, the same way

#### 1. See it and reproduce it
- A record of the last 50 dictations in memory only, gone with the keyboard's process: the outcome, which guard rule refused, the number of words, whether the model was loaded, the times, and what the keyboard did with the answer. Never a word of the text. Shown on the debug Dictation check screen.
- The replay script (`tools/bench/dictation_session.py`) learns short dictations, pauses of 3 and 10 minutes, push to talk with a second press while cleaning, and a warm phone.
- A fake field for unit tests that restarts input, ends the composing state or reports the cursor late, at every point of a dictation.
- The owner's apps for both problems: Telegram and Messages (2026-12-25).
- **Done when:** both problems are reproduced, in tests and on the Fold7, and causes 1 to 6 above are each confirmed with numbers or ruled out.
- **Status: in progress (2026-12-25). The record is built and read once; what it and the owner showed is being fixed first ("Fixed first", below), ahead of task 2, as the owner agreed.**
  - **Built:** the record (`DictationRecord`, shown at the bottom of the debug Dictation check screen, newest first). For each dictation: the app, how it ended and whether that was while cleaning, what was written, the times, the cleanup's outcome, whether the model was loaded and how long the cleanup waited for it, pieces cleaned ahead, the guard's rule that refused, restarts of input, and writes after which the field did not read as expected or held the text twice. The voice process sends these as numbers and states (`CleanupFacts`). A cleanup that comes after the keyboard gave up is counted too. Debug builds only.
  - **Cause 1 is confirmed on the Fold7** (docs/BENCHMARKS.md, "Short dictations after a pause"): a 2-second dictation right after the app started timed out and stayed as said; one after 150 idle seconds came clean 2.91 s after the end of speech, a quarter of a second inside the limit; with the model loaded it takes 0.5 to 0.65 s.
  - **Cause 6 is reproduced in unit tests,** not yet on the phone: when the app ends the underline (`DictationRecordTest`'s restart of input), the next write leaves the text twice. While speaking: "Then weThen we left". Before the final text: "Then we leftThen we left." While cleaning: "Um then we left.Then we left.", the raw text and then the clean one, which is what the owner described. Three tests that expect the right text are switched off until task 2.
  - **The owner's 24 dictations (2026-12-25, 15:02 to 15:07, 8 in Telegram and 16 in Messages, the model loaded throughout).** Two were empty and one was a spoken edit. Of the 21 with text:

    | What became of it | Dictations |
    | --- | --- |
    | Cleaned, in 0.14 to 0.66 s after the raw text | 13 |
    | Refused by the drift guard and kept as said (cause 4) | 4: "half taken back" twice, "digits" once, "lost" once |
    | The model changed nothing | 2 (7 and 18 words) |
    | Ended while waiting for the clean text, so kept as said | 2: a cursor report in Telegram (cause 5), and a backspace or Enter in Messages |

    So 8 of 21 came out as said, none of them for time. No input restart, no write that left the field other than expected and no doubled text in either app: **cause 6 did not happen here**, and the owner saw no second copy. The record stays on to catch it when it does.
  - **A fault in the drift guard, found from "half taken back":** it refuses a right cleanup whenever the correction repeats a word of what it replaces. "The meeting is at four. No wait, it's at four thirty." cleaned to "The meeting is at 4:30." is refused, as are "Send it to John, no wait, send it to John and Mary" and "on Tuesday, no wait, Tuesday next week". The rule looks for a word that went missing before "no wait", and a word said again after it hides that. For task 4, with these as tests. Whether the owner's two were this is not known, as the record has no words.
  - **Cause 5 is confirmed once:** in Telegram a cursor report ended a 15-word dictation 0.8 s after the stop, while its raw text waited to be cleaned.
  - **Not yet known:** what the owner saw as strange in the 13 that were cleaned, which only they can say; what the two "unchanged" texts were; whether anything was said in the first dictation (3.3 s listened, nothing heard, 2.2 s for the raw text, right after a pause); what a long dictation gets after a pause (2); a warm phone (3); and the second copy on a phone (6).
  - **What the owner saw (told in chat, 2026-12-25):**
    - The first, empty dictation: they began to speak while the key still showed "getting ready". Their word: user error. Still for task 3: how long the key takes to listen when the voice process is cold.
    - Phone numbers and email addresses came out right three times in a row, then one came out as said with nothing cleaned. This fits the one "digits" refusal (36 words, the second of two pieces).
    - "Scratch that" once took out only its own two words and nothing before them.
    - "Delete that" and "delete all of that" were written down as text. The record agrees: no dictation of the 24 ran as a command, and none was two words long, so each had a word more than the exact match allowed, or was a phrasing that was no command.
    - "New line" worked, then in the next dictation the break came and the words "New line." stayed as well (from a Telegram draft the owner pasted). The break was the code's (`Cleanup.withBreaks` put back what the model left out); the words were the model's.
    - Overall: "most of the corrective instructions are ignored and turned into text".
  - **Found on the way:** the replay script stopped when a file the app had changed was not text; fixed.

#### Fixed first (2026-12-25, from the owner's dictations)
Parts of tasks 3 and 4 and of task 11, done ahead of task 2. Unit tests and `./gradlew check` pass. **Scored on the Fold7 (docs/BENCHMARKS.md, "What the owner reported"): 24 of the 28 reported cases pass, up from 18, and the 138 earlier cases are unchanged at 134.** Installed on the owner's phone 2026-12-25.
- **The drift guard's "half taken back" rule counts words.** A word is gone when it is written fewer times than it was said, so "at four. No wait, it's at four thirty." cleaned to "at 4:30." passes, and "Add rice. Never mind. Add pasta." cleaned to "Add rice. Add pasta." is still refused (`DriftGuardTest.aCorrectionMayRepeatWordsOfWhatItReplaces`). Every expected text of the reviewed set still passes the guard.
- **Commands are matched by fixed rules, less narrowly** (`DictationCommand`): "delete", "erase", "remove", "scratch" or "clear", then "that", "this", "all that" or "all of that"; "undo", "undo that", "put that back", "bring that back"; with "um", "okay", "please", "can you" and the like before or "please", "now" after. Any other word still makes it text: "Delete that file.", "Delete everything.", "I said delete that."
- **A cursor report no longer ends or forgets a dictation while its text is still right before the cursor** (`Dictation.onCursorMoved`, cause 5). Apps report late and twice; the keyboard now asks the field. This held up cleanups, and it made the keyboard forget the last dictation, after which "delete that" could only be text. A cursor that really moved, or a selection, still ends it. The record now says what made the keyboard forget a dictation ("forgotten by").
- **The models stay loaded ten minutes** (decision 1), and an idle model looks every 30 s whether the phone is short of memory (Android's low-memory flag, or less than twice its low mark free) and frees itself at once if so.
- **A clean text that comes late is used** (decision 2). The raw text is let go after 3 s as before, so nobody is held up; the voice process now works for up to 10 s, and a clean text that comes in that time takes the raw text's place if the field still ends with it and nothing was typed, moved or dictated since. Undo works as usual. Not built: offering it as a chip when the user did go on; it is dropped.
- **"New line" and "new paragraph" are breaks by fixed rules, whatever the model did** (`Cleanup.withBreaks`): the command's words left as a sentence of their own become the break, with or without a break next to them; a break asked for at the very end or start of a dictation is kept (it used to be trimmed away, twice), so the next dictation starts on its own line; and "New line." alone needs no model. Part of a sentence stays text: "We need a new line of products."
- **Digits read out one by one are written by code before the model sees them** (`SpokenDigits`): four or more, at least one spelled out, in groups of two or more where the speaker paused; "eight hundred" opens a phone number. Found by the scoring: the model lost or moved a digit in four of ten phone numbers, the guard rightly refused it, and the whole dictation stayed as said, which is the owner's "worked three times, then no cleanup". "One, two, three, four", "two tables for eight" and "nine one one" stay as they are.
- **Cases for scoring** (`eval/cleanup/reported.jsonl`, 28, not yet reviewed by the owner): phone numbers and email addresses, corrections with "scratch that" and "no wait" that repeat a word, and "new line" from the owner's draft. `bench.py run cleanup --cases reported`.
- **Not fixed by this:** "scratch that" in the middle of one dictation is still the model's to apply: 9 of the 12 reported corrections come out right, one keeps the mistake and is refused, one is right but refused for losing too many words, and one changes "Tuesday next week" to "next Tuesday"; the second of two email addresses in a sentence is missed; a refused or unanswered cleanup still leaves the text fully as said (decisions 3 and 4); the limit still counts from the raw text.

#### The owner's second pass (2026-12-25, on the build with the fixes above)
The owner read 13 sentences I gave them, each as its own dictation, with a wait of about three minutes after the fourth, then dictated a few of their own, and recorded the screen with sound, so what was said and what was written are both known. The record on the phone agrees with the recording. Their word: "a moderate improvement over previous versions".
- **12 of the 13 came out as expected:** the phone number (the speech model wrote "415-555-0198" itself) and the email address; "no wait" and "never mind" corrections; "new line" in the middle, at the end and before a sentence that then started on its own line; "delete that", "undo that" and "um delete all of that please". Every dictation was cleaned 0.15 to 0.7 s after the raw text, none was kept as said for time, and nothing was doubled.
- **The model was still loaded after the wait:** the first dictation after it was cleaned in 0.25 s (decision 1).
- **"Delete that" was written as text once,** because the owner had pressed Enter after the sentence, as my instructions for the pass led them to, and any key made the keyboard forget the last dictation. **Fixed:** Enter no longer forgets it (`Dictation.onEnter`). "Delete that" after Enter takes the sentence and the line breaks that Enter added, as long as the field still ends with exactly that, and "undo that" puts both back (`DictationFlowTest.deleteThatStillWorksAfterEnter`, `afterEnterOnlyWhatIsStillThereIsDeleted`). If Enter sent the message, the field no longer holds the text and nothing is deleted.
- **One of the owner's own dictations came out as said: a phone number and an email address** (39 words, the guard's "digits" rule). The cause was not the cleanup. **The speech step wrote the number twice,** once in digits and once in words with one digit five times too many, the cleanup model then wrote a number of its own, and the guard rightly refused it; with that the "uh" and the "at" of the email address stayed. A new cause, the seventh: **the join of the speech model's windows** (`WindowMerge`). Cut from the recording and decoded on the Fold7 with the windows starting at 13 different moments 0.2 s apart, the same audio gave a wrong number 9 times of 13. Three faults, each seen in the windows' own words and times (`bench.py run stt --sets reported --option windows=dump`; the audio and its words stay on this computer):
  - The decoder sticks on one frame and writes a word five times in the same 80 ms, then once more (4 of 13). `WindowMerge.unstuck` counts such a run as one word.
  - One window writes the number in digits, as one long word, and the next writes it in words. The join took a long word for a silence, because it looked only at where words begin, and filled the "gap" from the other window, or lost the digit that only the long word held (4 of 13). Now quiet means no pieces at all, and a word that runs across a seam goes to one window whole.
  - The join kept "the same word either side of a seam" once, by time alone. Where a digit is said twice in a row the two are 0.18 s apart, and two windows' times differ by up to 0.1 s, so the real second one was dropped as a repeat (1 of 13). Now the words two windows both wrote are lined up by order and time together (`WindowMerge.align`), and the later window goes on from the last word they share.

  **After the fix all 13 give the number once and whole** (10 in words, 3 in digits), joined on this computer from the same windows by the same code (`WindowDumpTest`, which only runs where the dumps are), **and on the Fold7 itself** (run `20261225-162429`: all 13 and the whole clip). Installed on the owner's phone 2026-12-25. **Nothing else got worse:** on the 90 standard English clips, with the same windows, the old join made 56 word errors and the new one 54 as heard (docs/BENCHMARKS.md, "A phone number the speech step wrote twice"): a dropped word is back, a doubled word is one, and nine texts of 116 changed at all.
- **Cases added** (`eval/cleanup/reported.jsonl`, now 30): the same kind of sentence with a made-up number already in digits and "name at example.com" (`op11`), and with the number in words (`op12`). Scored on the Fold7 with the other 28 (run `20261225-162510`): 25 of 30 pass. `op11` comes out right. `op12` gets the number right and writes "sam.rivera@example.com" for "sam rivera at example dot com", a dot nobody said: the model's, and the same doubt the owner's address had (one word or two). The four earlier misses are unchanged.
- **Smaller things seen, not fixed:** after "new line" the second line lost its full stop once ("This is the second line"); a sentence starting "But" lost the "But"; "sam.rivera" was heard as "sam.revera". The first two are the model's and belong to task 6's scoring.

#### 2. No second copy
- The keyboard keeps track of where its dictated text is by position and content, and every write checks the field first and replaces that range in one edit. It never writes on the strength of the underline alone. If the text can't be found, the field is left alone, as now.
- A restart of input by the app during a dictation no longer loses track of it, as long as the field is the same.
- **Done when:** the fake field's tests pass for every partial text, the final text, the clean text, undo and errors; on the Fold7, 100 replayed dictations in the debug field with a forced restart show no doubled or lost text, and the owner's apps from task 1 are tried by hand.

#### 3. The model is ready
- Per decision 1, and reading the instructions as soon as the model is loaded, before the first piece.
- The limit counts what the user waits for: from the end of speech, with a longer allowance for long texts, and decision 2 for what comes late.
- A cursor report during a dictation ends it only if the cursor really left the dictated text.
- **Done when:** the replay's short dictations after 3 and 10 idle minutes are cleaned within 2 s, fewer than 2 in 100 dictations are kept as said because of time, and memory after 10 minutes and after the unload is reported.

#### 4. Never fully raw, and never silent
- Decisions 3 and 4. The guard judges sentence by sentence, so one refused sentence no longer costs its neighbours their cleanup.
- TalkBack says the same words (docs/ACCESSIBILITY.md).
- **Done when:** unit tests cover each outcome's message, the retry chip and the code-only cleanup; the code-only cleanup changes nothing wrongly on the whole test set; and the share of real replayed dictations refused by the guard is reported, with the refused ones read.

#### 5. Check on the phone
- The exit's 200 dictations, plus heat on the wireless charger (carried from Phases 4 and 5).
- **Done when:** the numbers are in `docs/BENCHMARKS.md` and the owner has used it for two days without either problem.

### Part B: smarter

#### 6. A harder test set
- The owner reviews the 52 cases waiting since Phase 4 (a Phase 5 leftover), so they count.
- About 80 new cases for what Part B adds: lists, spoken punctuation, dates, times and units, restarts and stutters ("I I think we should, we should go"), long rambling dictations, questions, corrections of a name's spelling ("Katherine with a K"), style by app, and more look-alikes that must be left alone.
- **Done when:** the set is in `eval/cleanup/`, the owner has reviewed it, and prompt v4 is scored on it as the baseline.

#### 7. Formatting
- Prompt v5 and code: numbered and bulleted lists when the speaker counts them out or says "bullet"; spoken punctuation ("comma", "question mark", "open bracket") when it is clearly meant as punctuation; dates, times, units and web addresses; "all caps" and "capital" for the next word; spelling out ("that's K A T E").
- **Done when:** it beats the baseline on the new set with no loss on the reviewed set or on instructions that must not be obeyed, and the numbers and times are reported.
- **Status: lists, punctuation said aloud and "all caps" are built (2026-12-25, at the owner's word, ahead of tasks 2 to 6). Installed on the owner's phone and tried by voice the same day; what that found is fixed (below).** Dates, times, units, web addresses, "capital" for one letter and spelling out are still to do.
  - **Scored on the Fold7** (docs/BENCHMARKS.md, "Lists, punctuation said aloud and all caps"): 60 new sentences in `eval/cleanup/spoken.jsonl`, 21 of them look-alikes that must stay as said. **23 of the first 53 passed before, all 60 pass now;** the 168 earlier cases score as before, 159 (run `20261225-165524`, all 228 in one go). One earlier case now comes out as the list its expected text always asked for.
  - **All three are fixed rules around the model, and the prompt is still v4.** The model did none of this reliably: it left "comma" and "all caps" as words, wrote a list as one line or dropped its numbers, and for "the title should be in all caps and bold" it wrote the whole sentence in bold capitals. A prompt v5 that asked for it made the model write on to its length limit on the first list, so it was dropped.
  - **Punctuation said aloud** (`SpokenMarks`, before the model): "comma", "full stop", "question mark", "exclamation mark" or "point", "semicolon", and "open" and "close" "bracket" or "parenthesis" as a pair. The speech model's own punctuation around the name goes ("Are you coming. Question mark." is "Are you coming?"). A name after "a", "the" or "my", or beside a word it often goes with, stays a word: "a period of two weeks", "the Oxford comma", "a big question mark over it", "colon cancer", "question mark emoji". "Period" and "colon" are words more often than the rest, so they also need a sign that marks are being dictated: set off by the speech model as a sentence of their own, another mark or "all caps" in the same text, or the last word of the dictation. Anything else is left to the model, which the drift guard now lets take a mark's name out. Brackets the model takes away are put back.
  - **"All caps"** (`SpokenCaps`, before the model and checked after it): the next word is written in capitals, and stays so if the model writes it small. "In all caps", "all caps and bold" and "the all caps warning" are talk about capitals and stay. The drift guard refuses a cleanup that puts more than three words in capitals that nobody asked for, and the model's `**bold**` marks are taken out.
  - **Lists** (`SpokenLists`, on the clean text of the whole dictation, so items cleaned in different pieces still make one list): two or more items counted in order from one, each counting word at the start of a sentence or clause: "first", "second" (also "firstly", "first of all", and "finally" or "lastly" for the last); "number one", "number two"; "one", "two" when a pause follows; "1.", "2." as the speech model sometimes writes them. Items each begun with "bullet", "bullet point" or "next bullet" make a list with "•". What stands before the list stays above it (a short heading gets a colon), what follows the last item goes below, short items lose their full stops, and an item taken back ("Three, sunglasses. No wait, three, sunscreen.") is replaced. If the model loses a counting word, that piece keeps the text it was given, so the list survives. "The first thing I noticed", "one dog, two cats", "One, two, three, go!", "my number one priority" and a single "First," are not lists. Without pauses ("one milk, two eggs, three bread") it is a list from three items on when an item after the first is no plural, since "one egg, two pancakes, three strips of bacon" are amounts.
  - **Tests:** `SpokenMarksTest`, `SpokenCapsTest`, `SpokenListsTest` (which also runs the rules alone over the bench's look-alikes and clear cases), and more in `CleanupTest`, `DriftGuardTest` and `CleanupPiecesTest`.
  - **The owner's spoken pass (2026-12-25, twelve sentences in Telegram):** nine came out as meant. The other three, and one thing between them:
    - "Open parenthesis" was heard as "open parentheses". The rule wrote the brackets, but the drift guard did not know the plural and put the raw text back. It knows it now.
    - "One, milk. Two, eggs. Three, bread." was heard without pauses and stayed a sentence. See the lists above.
    - "Hello comma" was heard as "Hello, Kama." That is written as a comma now, but only when another mark was said in the same text, no other comma was heard, and the name is not in the user's own list.
    - What was said right after a list ran on from its last item. It now starts on its own line (`Dictation`, `DictationText.endsInList`), unless the user typed or moved the cursor in between.
    - Seven cases added, all 67 pass, and none of the 228 earlier outputs changed (run `20261225-181034`). **Said again by the owner the same evening: all five check sentences right.**
    - That recording showed one more: "the smell" came out as "the sm" when the key was let go on the word. The speech step stopped reading where the sound stopped, but the model writes the end of a word up to half a second later (`Parakeet.framesToRead`); and what was said in the moment of letting go was not recorded (`VoiceSession.lastMoment`, up to 0.2 s more, only while still speaking). docs/BENCHMARKS.md, "A last word cut short".
  - **Without the model:** without the cleanup model (the Lite bundle, or cleanup off) none of this runs: the rules sit inside the cleanup, and a floor without the model is decision 4.

#### 8. Style by app
- Decision 5. The kind of app comes from the field's type and a short list of known apps, with "everything else" as the safe default.
- **Done when:** unit tests cover the kinds and the settings; the style cases pass; As Said gives exactly today's text.

#### 9. What came before
- Decision 6: the previous dictation in the same field goes to the model as context that it must not change, for names, capitals and a continued sentence.
- **Done when:** the continuation cases pass, and a test shows that typed text never reaches `:voice`.

#### 10. Names and shortcuts
- Decision 8 (shortcuts). No contacts (decision 7, withdrawn).
- After you fix a dictated word by typing over it, the bar offers "Add to Names and terms?". One tap adds it; ignoring it does nothing.
- **Done when:** unit tests cover each; a saved name and a shortcut work on the Fold7; the Data & privacy page and its tests cover what is stored.

#### 11. More spoken edits
- "Make that a list", "new paragraph after X", "capitalize X", "spell that K A T E", on the last dictation only and with undo, as in Phase 4.
- "Apply as edit" is done without asking when the model's answer passes the checks and the edit is one of the clear kinds; otherwise the button stays.
- **Done when:** unit tests cover each edit, and 20 new unsure corrections are scored on the Fold7.

#### 12. A larger model
- Decision 10: Gemma 4 E4B on the Fold7's GPU against E2B, on both sets, with time, memory and heat.
- **Done when:** the numbers are in `docs/BENCHMARKS.md` and the owner has decided on a Max bundle.

#### 13. Exit check
- The exit above, the network check, and the Data & privacy page against the code.
- Record decisions and results; update the status in `CLAUDE.md`.

## Order
Part A first, in order: 1 finds the causes, 2 and 3 fix them, 4 covers what is left, 5 proves it. Part B: 6 before all others; 7, 8 and 9 each change the prompt, so they go one after the other and are each scored; 10 and 11 are independent of them; 12 needs 6 and 7; 13 comes last.

## Risks
- **The causes are read from the code, not seen.** If task 1 can't reproduce a problem on the phone, the fix for it is a guess. That is why the owner's apps are part of task 1.
- **Memory:** ten warm minutes hold about 3 GB longer. On the Fold7 3.6 GB stayed free with both models loaded; on smaller phones (Phase 5) the 2 minutes may have to stay.
- **Smarter means more chances to change meaning.** Lists, styles and context each give the model more freedom. Each is scored on its own, the drift guard stays, and As Said always gives today's behaviour.
- **A longer prompt is slower.** Phase 4's v3 cost 0.17 s to the first word. Parts of the prompt are sent only when needed, as the vocabulary part is.
- **Apps differ.** Some change the field themselves; the keyboard can only leave such a field alone.

## Not in this phase
- Spanish cleanup and other languages (Phase 10).
- Tone rewrites, in this phase or later (the owner, 2026-12-25).
- Commands that edit older or typed text, and moving the cursor by voice.
- Futhok's voice for other apps.
- A better speech model: this phase is about what happens after the words are heard.
