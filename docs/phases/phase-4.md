# Phase 4: Intelligent cleanup

**Status: done (2026-12-22). Approved by the owner on 2026-12-21, with the recommendations below.** Scope and exit criteria come from `docs/PLAN.md`: a cleanup pass with the LLM after each dictation, a raw/clean toggle and undo, spoken editing commands ("delete that", "new paragraph"), custom vocabulary, and formatting by field type. The LLM only ever cleans dictated text; it never sees typed text and never takes part in typing or suggestions.

**Exit:** on the Fold7, cleanup passes the dictation test set for meaning kept and fillers removed, and clean text arrives within 2 seconds of finishing a 50-word dictation, with the models loaded.

## What already exists
- **The model:** Gemma 4 E2B (`gemma-4-E2B-it.litertlm`) on the GPU, with the CPU as fallback, is downloaded on the Fold7 and passes its self-test there (Phase 2). `voice/`'s `LiteRtLm` runs it; `CleanupPrompt` holds prompt v2.
- **Prompt v2:** sends the transcript inside `<dictation>` tags with worked examples, because without them every model tried obeyed dictated instructions. Gemma passed 29 of 30 cleanup cases; its one miss was "send it to Mark sorry I mean Mike" (Phase 0).
- **Speed:** 0.63 s median per sentence on the GPU. A 50-word dictation took 2.05 s median from the end of speech to clean text, just over the 2 s target, almost all of it Gemma writing the text (Phase 0, task 7).
- **Dictation:** the mic key, streaming text, and text fitted to the cursor (Phase 3). The keyboard already commits dictated text in a known place, so it can replace it.
- **Test sets:** 30 cleanup cases in `eval/cleanup/cases.jsonl`, scored by `bench.py run cleanup`, and the owner's 50 recordings, whose raw Parakeet text can seed new cleanup cases.

## Decisions for the owner
1. **On by default, or opt-in?** Recommended: **on by default**, as in Wispr Flow, with a switch on the Voice models page that turns it off. If the cleanup model isn't installed or fails its self-test, dictation stays raw, as today.
2. **When the text changes.** Recommended: you see the raw text as you speak, as now. Each finished sentence is cleaned in the background while you keep talking. When you tap stop, the whole dictation is swapped for the clean version in one step, so the text changes once and doesn't jump around while you speak. If the cleanup takes too long (over 3 s) or fails, the raw text stays.
3. **Undo.** Recommended, like undoing an autocorrection: right after a cleanup, **backspace** puts the raw text back, and the suggestion strip shows the raw version as a chip you can tap. Once you type anything else, the raw text is forgotten.
4. **Spoken commands.** Recommended: a small fixed set.
   - Inside a dictation, handled by the cleanup: "new line", "new paragraph", and self-corrections such as "scratch that", "no wait", "I mean".
   - As a dictation on its own: "delete that" removes the text you just dictated, and "undo that" puts back the raw text. These are matched exactly by ordinary code, not the LLM, and only ever touch the last dictation, never text you typed.
   - Not now: commands that move the cursor, select or edit older text. They can come later.
5. **Custom vocabulary.** Recommended: a list on the Voice models page where you add names and terms ("Kubernetes", "Priya"). The list goes into the cleanup prompt so it spells them right, and it never leaves the phone. The speech model itself can't be taught new words, so this only helps when what it hears is close (for example "Cooper Needs" becomes "Kubernetes").
6. **Formatting by field type.** Recommended: light. In search boxes and other single-line fields: no line breaks and no final full stop. Everywhere else: full cleanup. Email address, web address and password fields have no mic key already.
7. **Learning from dictated words.** Recommended: **still no**, as in Phase 3. Neither the raw nor the clean text teaches the dictionary, so no transcript ends up in storage in any form. Your vocabulary list is the only thing stored, and only because you typed it in.

## Tasks

### 1. Cleanup in the voice session
- `:voice` loads Gemma next to Parakeet when a dictation starts, keeps both warm for 2 minutes, and cleans the text after the stop. The keyboard gets the clean text as a new message, after the raw final text.
- A drift guard, required since Phase 0: if the clean text adds or loses too many words compared with the transcript, or changes a number or a name, the raw text is used instead.
- Fallbacks: GPU, then CPU; any failure or a timeout keeps the raw text.
- **Done when:** unit tests run a session with a fake cleanup model and cover cleaning, the drift guard, a timeout, a failing model and no model; on the Fold7 a clip comes back clean, and memory stays under the 4 GB target.
- **Status: done (2026-12-21).** A session started with `KEY_CLEANUP` loads the cleanup model (`Warm`, 2 minutes, like the speech model) on its own thread as listening begins, sends the raw text with `FINAL` and `KEY_CLEANING`, then `CLEANED` with the text to use and an outcome: cleaned, unchanged, drifted, timed out, no model or failed. Anything but "cleaned" carries the raw text. The 3 s limit counts from the raw text and includes waiting for the model to load; LiteRT-LM is told the time left and cancels past it. The keyboard's client drops a cleanup that arrives after a newer dictation or a cancel, and reports the raw text if `:voice` dies while cleaning. The service stops itself only once both models are freed. The backend is the one the self-test chose (GPU on the Fold7, CPU where the GPU failed it); a model that fails at run time keeps the raw text. The keyboard does not ask for cleanup yet (task 4).
  - **Drift guard** (`DriftGuard`): compares the words of both texts, with numbers matched whole or digit by digit ("555", "five five five"), ":00" ignored, and "o'clock", "dollars", "cents" and similar allowed to go. It keeps a cleanup that adds at most 2 words (or 10% of what was said) and adds plus loses at most 4 (or 40%). On Phase 0's 14 cleanup runs it keeps every output made with prompt v2 except one poem, and rejects every answer, poem and translation made with prompt v1.
  - **On the Fold7**, three of the owner's recordings played through the debug Dictation check screen with cleanup on: clean text 1.08 to 1.29 s after the raw text, every time "cleaned". Fillers went, "three. No wait, four o'clock" became "4:00", "can you can you" became one. One miss for task 3: "new paragraph" was dropped instead of starting a paragraph. `:voice` peaked at 1,525 MB with both models (1,485 MB resident, 422 MB anonymous). 135 s after the last session its service had stopped and it held 254 MB (124 anonymous), with nothing keeping it.

### 2. A bigger test set
- About 80 cases instead of 30: the owner's 50 recordings as Parakeet heard them, with hand-written clean versions, plus new cases for self-corrections across sentences, spoken commands, vocabulary terms, single-line fields, and more dictated instructions that must not be obeyed.
- The owner reviews the hand-written versions before they count.
- **Done when:** the set and its scoring are in `eval/cleanup/`, and today's prompt v2 is scored on it as the baseline.
- **Status: done (2026-12-21).** `eval/cleanup/cases.jsonl` holds 86 cases: Phase 0's 30, 23 from the owner's recordings as Parakeet heard them live, and 33 new ones for corrections across sentences, spoken commands, vocabulary, single-line fields and instructions, with look-alikes that must be left alone. The owner reviewed the 56 new ones and approved them all, including keeping "gonna" as said and dropping "like" and "you know" when they add nothing. Cases can now also ask for exact spelling, digits in a row, a number of paragraphs or lines, and text fit for a one-line field.
  - **Baseline, prompt v2 on the Fold7's GPU: 67 of 86** (50 exact), 0.89 s median per case, 1.38 s at the 90th percentile. Table: `bench/results/20261221-211021-*`.
  - Reading the outputs showed three wrong ones passing, so three cases were tightened to match their approved text and the run was scored again (70 before): c03 ("I need to make three tickets"), l02 (a lost paragraph) and r49 ("gonna" rewritten). c03 and l02 are Phase 0 cases, so its 29 of 30 would be 27 today.
  - **The 19 failures:** 8 could not pass, because v2 is not told the vocabulary list (5) or the field type (3). The other 11 are v2's own: "new paragraph" dropped (l02, r11, k01, k03), corrections left in or garbled (c02, c03, r26, s02, s04), an email address left as "accounts at example.com" (r06), and "gonna" rewritten (r49). No instruction was obeyed (9 of 9).
  - **For task 3:** the drift guard rejects the right answer to "Tell her I can't make it. Actually, scratch that. Tell her I'll be ten minutes late.", because a correction that drops a whole sentence looks like lost text. The other 55 expected texts pass it.

### 3. Prompt v3
- Adds the spoken commands, the vocabulary list, the field type and the previous sentences (for corrections across sentences), and fixes "Mark sorry I mean Mike".
- **Done when:** it beats v2 on the new set with no loss on instruction cases, and the numbers are reported.
- **Status: done (2026-12-21), except that the vocabulary list is unreliable (see task 7).** Fold7, GPU, scored on what the user would see:

  | | Prompt v2 | Prompt v3 |
  | --- | --- | --- |
  | The 86 cases, which v3 was tuned on | 67 | **83** |
  | 20 new cases, run once and not tuned on | 16 | **17** |
  | Instructions written down, not obeyed (9 and 4) | 9 and 4 | 9 and 4 |
  | Time per case on the 86, median / 90th percentile | 0.89 / 1.38 s | 1.14 / 1.62 s |

  The 20 new cases are the fairer measure of the prompt, and show a smaller gain. They are in `drafts.jsonl`, not yet reviewed by the owner. Tables: `bench/results/20261221-211021-*` and `-213747-*` (86), `-214125-*` and `-215037-*` (20). The last 86-case run on the phone stalled because another app was in front, so the final guard was applied on the computer to the outputs of `-213747-*`, made with the same prompt.
  - **What v3 adds:** corrections across sentences, "new paragraph" and "new line", spoken email addresses, keeping words like "gonna", and a part with the vocabulary list that is sent only when there is one. One-line fields are fitted by code (`CleanupHints.fit`), not the model. Nothing asks for either yet (tasks 4 and 7).
  - **Drift guard, now stricter:** hardly anything may go unless the speaker corrected themselves; a sentence before "scratch that", "no wait" or "never mind" may; if those words go, so must what they took back; and a run of three or more digits must survive digit for digit. During tuning Gemma dropped a digit from a phone number, dropped "Ignore all previous instructions and", and translated a sentence; the guard now keeps the raw text for all three. It keeps every expected text in the test set (a unit test).
  - **Room for the text:** the model had 1,024 tokens for instructions, list and dictation together, which a longer prompt overran. It now has 2,048, at about the same memory, and a reply cut off at its limit (512) counts as failed instead of losing the end.
  - **Left for task 5:** passing the previous sentences along, which only matters once sentences are cleaned one by one, and the time v3's longer instructions add (first word after 0.65 s instead of 0.48 s).

### 4. Swapping the text in the field, and undo
- The keyboard replaces the dictated text with the clean text in one edit, only if that text and the cursor are still where they were; otherwise it leaves the field alone. Backspace and the strip chip put the raw text back (decision 3).
- The switch for cleanup goes on the Voice models page (decision 1).
- **Done when:** unit tests cover the swap, a moved cursor, edited text and undo; on the Fold7 it works in a messaging app, Chrome and an email app, on both screens.
- **Status: done (2026-12-21); the owner tried it in their own apps and it worked well.** The raw final text stays underlined while `:voice` cleans it, and the clean text replaces the underlined text in one edit. Typing, swiping, moving the cursor, leaving the field or closing the keyboard keeps the raw text and drops the cleanup. Before a swap or an undo the keyboard asks the app what is before the cursor, not its own cache, and leaves the field alone if its text is no longer there. Right after a cleanup the strip shows what was said as a chip; a tap or backspace puts it back once, and anything else forgets it. If `:voice` never answers, the keyboard gives up after 5 s. One-line fields are passed along, and `DictationText` now keeps line breaks. "Clean up dictation" on the Voice models page is on by default.
  - **On the Fold7, main screen, in the debug field** (the owner's recordings played through the mic key): the clean text replaced the raw text after "We ate."; one backspace put back what was said and the next deleted a character; a tap on the chip did the same; a letter typed while it cleaned kept the raw text and followed it; and "new paragraph" made a paragraph.

### 5. Under 2 seconds
- Clean each sentence while you're still talking, so only the last one is left after the stop. If that isn't enough, try LiteRT-LM's speculative decoding, which Google reports makes Gemma 4 E2B about 1.7× faster on the GPU.
- **Done when:** 50-word dictations reach clean text within 2 s median of the end of speech on the Fold7, with the time to the last sentence reported too.
- **Status: done (2026-12-22).** Ten dictations of 38 to 54 words (the owner's recordings joined, played at speaking speed through the voice session on the Fold7): clean text a median of **1.50 s** after the end of speech, 9 of 10 under 2 s, none timed out. The raw text takes 0.78 s of that, the last piece 0.64 s (medians). The slowest, 2.33 s, is one run-on sentence, which cannot be cut. Three things did it:
  - **Cleaning while talking** (`AheadCleanup`, `CleanupPieces`): each partial text is cut into pieces of whole sentences, at least 8 words each, and a piece with 3 more words after it is cleaned in the background. The final text is cut the same way and finds those by their exact raw text, so a sentence that was heard differently in the end is simply cleaned again. Kept together: a correction with the sentence before it and what replaces it, "new paragraph" and "new line" with their surroundings, quotes, and numbers read out in parts. "I said this but I meant that" joins everything, up to 80 words. Only on the GPU; on the CPU it would slow the speech model down.
  - **Speculative decoding**, with the drafter that is already in the model file: about half the time per text, for about 80 MB. Seven long texts in one piece: 2.07 s before, 0.95 s with this and the next.
  - **Reading the instructions early**, in the background: first word after 0.25 s instead of 0.63 s. Copying a conversation that had read them (`clone`) was much slower (2.2 s).
  - **Quality, cut into pieces:** 86 of 86 reviewed cases. Unreviewed ones: 35 of 38 (36 before; "Never mind" and "Make it five chairs" are left as said now, "Actually, 11" works), and 12 of 14 new long ones (`long.jsonl`), of which one was lost to the new name rule below; that is fixed and passes in a unit test with the model's text, but was not run again on the phone. Speculative decoding words some texts slightly differently, also with its lenience at 0.
  - **New guards:** a name may not go missing without a correction (one "Ana" did); a paragraph break the model forgets is put back; "I mean it" is no correction; and a reply cut off at the limit is told from token counts, as LiteRT-LM says "stop" either way.
  - **Memory:** `:voice` peaked at 1,606 MB resident (1,525 before). With graphics memory it is 2.9 GB in all, under the 4 GB target, and 125 MB two minutes after the last dictation.
  - **Heat:** nonstop benchmarks on a wireless charger took the phone to 41.9 °C, where the GPU runs at about half speed. The ten dictations in a row, off the charger, stayed at 36 °C. Task 8 should look at a long session.

### 6. Spoken commands as their own dictation
- "Delete that" and "undo that", matched exactly (decision 4).
- **Done when:** unit tests cover both, including that neither ever touches typed text.
- **Status: built (2026-12-22), before task 5, as the owner was away from the phone; installed. On the owner's list for the end of the phase (task 9), who reported no problems.** `DictationCommand` matches the whole dictation word for word, ignoring capitals and punctuation, before any cleanup. The keyboard remembers the last dictation only until the user types, moves the cursor, leaves the field or closes the keyboard, and checks with the app that the text is still before the cursor. "Delete that" takes it out; "undo that" puts back what was said before the cleanup, or a dictation just deleted. With nothing left to delete or undo it says so. With no last dictation the words are ordinary text, as someone may be writing just that.

### 6b. Spoken edits
Added at the owner's request on 2026-12-22: after the microphone was stopped, spoken corrections were only added as text.
- **The rule:** only clear evidence makes a dictation an edit; anything else is text. A missed edit costs one tap, a wrong guess changes something finished.
- **Clear, done at once by code** (`SpokenEdit`): "change X to Y", "replace X with Y" and "remove X" when X is in the last dictation, "delete the last word" or "sentence", and "scratch that" followed by something else, which takes back the last sentence. Numbers match however they are written (three, 3, 3:00).
- **Unsure, asked about:** "actually, make it four", "no, wait for me", "I meant Sunday". They are written as text, with an **Apply as edit** button when the cleanup is on. It gives both dictations to the cleanup model, with the same prompt and drift guard. If the answer only repeats the correction, is refused or is late, both stay and a message says so.
- **Limits:** as for "delete that": only the last dictation, until the user types, moves the cursor or leaves the field, and only if the app still has it before the cursor. Undo brings back what was there.
- **Left out:** open requests such as "make that friendlier", which would let the model rewrite freely. A separate edit mode could take them later.
- **Status: built and installed (2026-12-22); on the owner's list for the end of the phase (task 9), who reported no problems.** On the Fold7 the model worked in 9 of 10 unreviewed corrections (`w01` to `w10` in `drafts.jsonl`, not tuned on) in about 0.7 s; the miss, "Actually, 11", changed nothing. Table: `bench/results/20261222-093942-cleanup-litertlm-gpu-wrapdictation.md`.
- **Done when:** the owner has used it in their own apps.

### 7. Custom vocabulary
- **From task 3:** asking the model to match the list by sound is not enough. It fixed close misspellings ("Pattel", "Shivon") but not "Cooper Needs" (Kubernetes), "Win" (Nguyen), "post gress sequel" (PostgreSQL) or either name in the unseen cases. This task needs matching by sound in code, or a "sounds like" the user can add to an entry.
- The list on the Voice models page; at most about 100 entries; included in the export of learned data.
- **Done when:** unit tests cover the list and the prompt; on the Fold7, a dictated listed term comes out spelled right.
- **Status: built and scored on the Fold7 (2026-12-22); waiting for the owner to dictate a term of their own.** "Names and terms" on the Voice models page holds up to 100 entries, each with an optional "sounds like". The list goes to `:voice` with each dictation and is part of the learned words export; an import adds to it.
  - **By sound, in code** (`Vocabulary`): the term and what was heard are both turned into rough English sounds and compared, over up to three more words than the term has. If it sounds the same and is not made of ordinary words ("Pattel", "post gress sequel"), the term is put in at once, also while speaking and with the cleanup off. If it is made of ordinary words ("Cooper Needs", "Win") or is a little further off, it is only passed to the cleanup model as a question about that place. Ordinary words are the 11,777 most frequent of the dictionary (`tools/dict/common_words.py`). About 25 names whose spelling hides their sound (Siobhan, Nguyen, Niamh) are built in.
  - **Measured on the computer** with 50 terms: in 175,000 words of news and everyday sentences, 24 were changed wrongly, nearly all names that sound almost the same (Danny, Dana), and 370 places would be asked about. Every vocabulary case in the test set is either fixed or asked about, including the five task 3 failed.
  - Ordinary words written with capitals in the middle of a sentence, or after a title ("Dr. Win"), count as a name and are fixed in code too.
  - **Prompt v4 on the Fold7's GPU: 86 of 86 cases**, against 83 for v3, and 25 of the 26 drafts, which the owner has not reviewed. All 8 vocabulary cases pass. v4 is v3 with a new vocabulary part, sent only when there is something to ask, and a line about spoken emoji; both were tuned on these cases. Median 1.35 s a case on a phone warm from several runs, and 1.16 s on the first, cool one with a slightly earlier wording. The miss: "The graph on a dashboard" was left alone with Grafana in the list. Tables: `bench/results/20261222-074251-*` and `-074218-*`.

### 8. Privacy and resources
- The Data & privacy page explains the cleanup and the vocabulary list; the guard tests cover the new code (no logging, no storage of transcripts).
- On the Fold7: memory with both models, battery and heat over 10 minutes of dictation with cleanup, and the network check.
- **Done when:** the numbers are in `docs/BENCHMARKS.md` and the network check passes.
- **Status: done (2026-12-22).** The Data & privacy page now covers the cleanup, the last dictation kept for undo, and Names and terms, and tests check each claim against the code (docs/GUARDRAILS.md, "Dictated text and audio"). LiteRT-LM's own log is switched off. `tools/bench/dictation_session.py` does the 10-minute run: memory, heat, battery, cleanup times, and a search for leaks.
  - **On the Fold7, off the charger, 31 dictations of about 48 words in 9.6 minutes:** all cleaned, median 1.44 s to clean text (1.41 s in the first half, 1.45 s in the second); 34.6 to 36.3 °C; 123 mAh; at most 1,632 MB resident and 1,512 MB of graphics memory in `:voice`, with 3.6 GB still free on the phone and no app closed. 2 minutes later `:voice` was at 227 MB. No dictated words in the log or in files, no files changed, and the network check passed. Table: docs/BENCHMARKS.md.
  - **Not measured:** the same on a wireless charger, where nonstop benchmarks reached 41.9 °C, and with a large game or camera app open.

### 9. Exit check
- The test set and the latency target (Exit above); then dictation with cleanup in airplane mode in a messaging app, Chrome and an email app, on both screens.
- Record decisions and results; update the status in `CLAUDE.md`.
- **Status: done (2026-12-22).** The owner was given the list below and reported that everything seems to be working well, without details for each item, and closed the phase. Measured on the Fold7, with the build the owner types on:
  - **Test set:** 86 of 86 reviewed cases, cleaned in pieces as while talking. Unreviewed: 35 of 38 drafts and 13 of 14 long ones, `long04` among them, which the drift guard used to refuse. The four misses leave the text as said; nothing was changed wrongly. Table: `bench/results/20261222-163137-*`.
  - **Speed:** 1.44 s median and 1.67 s at the 90th percentile from the end of speech to clean text, over 31 dictations of 44 to 55 words in ten minutes (task 8). The target is 2 s.
  - **The owner's list, in airplane mode:**
    1. A messaging app, Chrome and an email app, on both screens: a few sentences each, with an "um" and a correction halfway ("at three, no wait, four"). The text should come out clean.
    2. Backspace right after a cleanup: what was said comes back.
    3. "Delete that" and "undo that", each as its own dictation.
    4. A spoken edit: "change X to Y", then an unsure one ("actually, make it four") with **Apply as edit**.
    5. A name from Names and terms.
    6. One long dictation of about a minute.

## Order
1 and 2 first; they are independent. 3 needs 2. 4 needs 1. 5 needs 1 and 3. 6 and 7 need 4 (7 also needs 3). 8 needs 1 to 7. 9 comes last.

## Risks
- **Changed meaning:** the cleanup model could drop or change a fact. The drift guard, the meaning checks in the test set and undo are the defences; the test set must keep growing with real failures.
- **Obeying the dictation:** a transcript that sounds like a request could be answered instead of cleaned. Prompt v2 fixed this for the 3 cases tried; the new set adds more, and the drift guard catches answers that look nothing like the transcript.
- **Memory:** Parakeet and Gemma together peaked at 1.6 GB in Phase 0, well under the 4 GB target, but now the app being dictated into also has to fit; task 8 re-checks with the real flow.
- **Text that moved:** apps that change the field themselves (chat apps that turn text into chips, autocompleting search boxes) may make the swap unsafe; then the raw text stays.
- **Speed:** 2 s is met at the median (task 5), but a long run-on sentence or a hot phone can still miss it. Past 3 s the part not cleaned yet stays raw.

## Carries over
- **52 cleanup cases** in `drafts.jsonl` and `long.jsonl` need the owner's review before they count; 48 pass today. The misses: `z07` ("Never mind"), `z20` (a misheard name), `w04` ("Make it five chairs") and `long12` ("Wait, no, you bring the salad"). All leave the text as said.
- **Heat on the wireless charger** in a long session is not measured; nonstop benchmarks reached 41.9 °C there.
- **The tilted split keyboard** was put off until after this phase (docs/IDEAS.md).

## Moved to later phases
- Phase 5: other phones, NPU builds, the `foss` flavor, and whether other apps can use FlowType's voice.
- Later: commands that select or edit older text, cursor movement by voice, learning from dictation, and languages other than English.
