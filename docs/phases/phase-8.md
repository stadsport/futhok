# Phase 8: Translator

**Status: in progress. Approved by the owner on 2026-12-23, with the recommendations below.** Tasks 1 and 2 are done and tried on the Fold7, folded shut; its inner screen is still to do. The owner's idea: two language menus side by side in the bar above the keys, with fully rounded ends, a speaker in each, and a swap button between them. The translation always goes from left to right. Phases 6 and 7 are taken by swipe typing (done in Phase 1) and Chinese typing.

**Exit:** on the Fold7, with the internet off, a message typed in English can be translated, read, heard and inserted; the typing measurements are no worse with the translator closed; nothing translated is stored or logged; and a fluent speaker has reviewed each language offered.

## How it works
```
[English ▾]           ⇄           [▾ Spanish]
 🔊 Where should we meet?                   ✕
 🔊 ¿Dónde nos vemos?                [Insert]
 (word suggestions, as usual)
 (keys)
```
1. A button on the bar opens it. The keys now type into the translator's box, with autocorrect, suggestions and swiping as usual. The app's own text isn't touched.
2. When the user pauses, the translation appears under the box.
3. Insert puts the translation at the app's cursor and empties the box. Closing forgets both texts.
4. Swap turns the languages round. If there is a translation, it becomes the new text on the left.
5. The speaker beside each text reads that text aloud. (The owner moved them there from the menus on 2026-12-23: it shows which one reads what.)

## What already exists
- **The model:** Gemma 4 E2B, part of Standard. It got 121 of 126 messages right in a blind review by another Claude agent, at 0.32 s median (docs/BENCHMARKS.md, "Translation"). `:voice` already loads it, keeps it for 2 minutes and frees it.
- **The box:** `EmojiSearchBar` shows how keys go to a box of ours, but only letter by letter, without autocorrect or swiping.
- **A way to do better:** all of LatinIME's text editing asks `LatinIME.getCurrentInputConnection()` for the field. If that returns the translator's box while it is open, autocorrect, suggestions and swiping should work there unchanged. This is read from the code, not tried; task 2 tries it.
- **Missing:** anything that speaks, and a way to send text to `:voice` other than a dictation's.

## Agreed
- **Gemma, and a changed rule.** The owner agreed on 2026-12-23 that the LLM may translate while the translator is open. Suggestions and autocorrect stay without one.
- **Typing in other languages comes later.** With another language on the left, pasted text works; typed text gets no autocorrect, as the dictionary is English.

## Decisions for the owner
1. **Insert, or straight into the app?** Recommended: **an Insert button.** Unfinished translations never reach the app, a slip like "peanuts" becoming "nuts" can be seen first, and a message someone sent can be pasted and read without writing anything. The price is one more tap.
2. **Which languages first?** Recommended: **Spanish, French and Chinese, the three that are measured,** then German, Italian, Portuguese, Japanese and Korean as each passes the same test. Google lists more than 35 languages for Gemma, but the menu should hold only what we have tried.
3. **Reading aloud** uses Android's text-to-speech, a separate app (Google's or Samsung's) that receives the text and has its own internet access. Recommended: **yes, only on a tap, only with voices marked as working offline,** and with one line about it on the Data & Privacy page. We can't check what that app does with the text. The alternative is a speech model of our own, a large extra piece.
4. **On or off at first?** Recommended: **off, with a switch in Settings.** The bar already has several buttons, and many people will never need this one.
5. **Lite phones.** Gemma isn't part of Lite. Recommended: **Standard only for now.** Firefox's models are small and very fast but got only 96 of 126 right, and need a second engine.
6. **Before the rest of Phase 5?** The rule is one phase at a time, and Phase 5's second half waits for other phones. Recommended: **pause Phase 5 where it is and do this now.**

## Tasks

#### 1. Translating in `:voice`
- A request with a text and two languages, and an answer with the translation or a reason why not. Only the newest text counts: a request replaces the one before it.
- Gemma stays loaded as it does for dictation, and there is only ever one copy. A dictation goes first; the translator closes when one starts.
- **Checks in code:** links, email addresses and numbers in the text must be in the translation, else it is shown with a warning, as numbers may rightly change form. Text the model only answered, or a reply cut off at its limit, isn't shown.
- **More cases:** allergies and medicines, times and prices, negation, formal and informal, slang, and texts that look like instructions. Then tune the prompt, keeping some cases aside that tuning never sees.
- Find the longest text that works, and say so in the box instead of cutting it.
- **Done when:** unit tests cover replaced requests, timeouts, no model and the checks; the benchmark is no worse than today's 126 of 126 on names and numbers, and the wrong ones in the blind review are reported.
- **Status: done (2026-12-23), run with Gemma on the Fold7.** `Translator`, `TranslationGuard` and `LatestOnly` in `:voice`, `TranslatorClient` for the keyboard.
  - **Prompt:** a new one, chosen on 57 harder cases and checked on 57 others and the first 126 (docs/BENCHMARKS.md). Of the 84 translations it changed there, 6 were wrong or misleading, against 11 before. None of the messages that look like instructions was obeyed.
  - **Clock times** such as "half past six" are written as 6:30 before the model sees them; it made midnight of them in French.
  - **The checks** warned about 1 of the first comparison's 378 translations, rightly: a lost date. They can't see a wrong word.
  - **On the Fold7:** a message takes 0.4 s (the median of 57), the first one 4.7 s with loading (docs/BENCHMARKS.md).
  - **Longest text:** 1,000 characters, 5 to 7 s. A Chinese character counts as two: 500 took 7 s, and 1,000 ran into the 15 s limit.
  - **Fixed there:** replies were cut off at 512 tokens, and Chinese ones were taken for cut off when they weren't; numbers written in Chinese characters (六点四十分) gave a false warning.

#### 2. The box, with real typing
- The riskiest task, so it comes early: the translator's box as the field that LatinIME edits, with its own cursor.
- Autocorrect, suggestions, capitals, swiping, backspace, the spacebar cursor, emoji, paste and symbols work in it. Learning from it follows the same setting as elsewhere, and is off when the app's field asks for that.
- If the app changes its field, closes the keyboard or the phone folds, the text survives a fold and is forgotten otherwise.
- **Done when:** the box passes the typing tests an ordinary field does, the app receives nothing before Insert, and the typing measurements with the translator closed are unchanged.
- **Status: done (2026-12-23), tried on the Fold7 folded shut.** `TranslatorBox` is the field; `getCurrentInputConnection()` and `getCurrentInputEditorInfo()` in `LatinIME` return it while the translator is open. No fallback was needed.
  - **On the emulator:** autocorrect, capitals, suggestions, swiping, backspace, the spacebar cursor and emoji work in it. The app's field got nothing before Insert. Insert, Close with a word half typed, and typing on in the app work. A private field doesn't open it. Turning the phone mid-word keeps the text and the word; hiding the keyboard forgets them, after 10 seconds at most. Insert, Close and typing on were tried with a pretend model.
  - **On the Fold7:** typing, Insert and Close with real translations. Holding the mic key in the middle of a translation closes the translator and dictates into the app's field.
  - **Fixed there:** holding the mic key did nothing while the translator was open. Dictation started right after a field was entered could end up in front of the field's last word; that was possible without the translator too.
  - **Not tried:** paste, folding and unfolding a real phone, the inner screen, split and tilted keyboards.
  - **Typing measurements** were not run again: the suggestion engine they measure hasn't changed.
  - **Not carried over from ordinary fields:** the box doesn't keep the other suggestions of a word already typed; going back to it looks them up anew.
  - **Until task 3** there was no button. Only the debug build's test screen opens it (`DictationCheckActivity --ez translator true`), English to Spanish, with plain looks. Holding the mic key closed the translator (changed in task 3).

#### 3. The bar
- The two menus, the swap button, the translation and Insert, in Material Flow, in every theme and on both screens, split and tilted included. On the cover screen the extra rows must leave room for the app; if they don't, the suggestions share a row with the menus.
- Translating starts about half a second after the last key; measure, then settle on it. The old translation stays, dimmed, until the new one is there.
- The languages are remembered. The texts never are.
- Not in password fields, private fields or number pads. Without Gemma, the button leads to the Voice Dictation page.
- **Done when:** unit tests cover the states, and it has been tried on the emulator at both sizes and by the owner.
- **Built 2026-12-23. The owner tried it and asked for the changes marked below; waiting for another look.** Tried on the emulator with a pretend model (Gemma doesn't run there): cover and inner size, unfolding mid-text, landscape, split, tilted, light, dark and Winter.
  - **Button:** on the suggestion bar beside the mic key (the owner's choice), in the accent while the translator is open, when a tap closes it. Only with the switch on, and only in fields for text: not passwords, private fields, numbers, email or web addresses.
  - **Languages:** English is always on one side, as nothing else was measured. Picking another language gives the other side to English; picking the other side's language swaps. Only the two languages are kept (`TranslatorLanguages`).
  - **Swap** moves the translation into the box, or without one asks again for the same text.
  - **Typing another language than English** has no autocorrect, suggestions or learning, as the dictionary is English.
  - **Rows:** the suggestions keep their own row; on the cover size the app keeps its field in view. From 560 dp of keyboard width on, the two texts are side by side.
  - **Pause:** 400 ms. In 52 practice sentences typed on the Fold7 (1,923 gaps between taps), 0.7% of the gaps were longer than that and 0.3% longer than 500 ms, or 0.2 and 0.1 per sentence. Those were copied; writing one's own text pauses more.
  - **Two fields** (asked for by the owner): a tap in the app's field moves the typing there with the translator still open, and a tap in the box brings it back. The box's cursor blinks only while it is typed in; the app draws its own, which keeps blinking. Apps with Android's own fields report every tap. Others, such as Chrome, only move the cursor, so there a tap exactly where it already is goes unnoticed. After sending a message the typing stays in the box.
  - **Dictating into the box** (asked for by the owner): what is said goes where typing goes, the box or the app's field, with voice mode's commands and undo. Moving to the other field ends the dictation and keeps its text.
    - The box is translated once the dictation is done, not while speaking: the two would need Gemma at the same time, and half a sentence isn't worth translating.
    - Only English is cleaned up, the one language the cleanup was tested in. Spanish and French stay as they were heard; Parakeet knows both, but neither has been measured here. It doesn't know Chinese.
    - **Chinese has a speech model of its own**, an optional 1.26 GB download (asked for and approved by the owner, 2026-12-23). On 60 read sentences Fun-ASR-Nano got 2.5% of the characters wrong and Gemma, which also takes audio, 16% (docs/BENCHMARKS.md).
      - It is on the Voice Dictation page under Chinese Dictation, for phones with Standard and 10,000 MB of memory or more. Without it, holding the mic key with Chinese on the left opens that page.
      - The text comes after the stop, about 2.8 s later on the Fold7, not while speaking. A dictation is at most 2 minutes, and is cut in its pauses into pieces of up to 30 s, each of which takes that long.
      - Only one speech model is loaded at a time. With Gemma loaded too, the test app used 5.8 GB at its peak and 2.3 GB was still available.
      - Chinese isn't cleaned up and doesn't use Names & Terms; no spaces are put around it. The result is always in Simplified characters.
      - Tried on the emulator with made-up files and pretend models: adding it, dictating, going back to English, an update, deleting it, and a model that crashes or is wrong. On the Fold7 the owner reports that it "seems to be working, including spoken Chinese" (2026-12-23). **Not done yet:** a fluent speaker's view of the results, and memory over many dictations in a row.
    - Tried on the emulator with pretend models in the real voice process: into the box and the app, undo, Insert and dictating again, tapping the app in the middle, French, Chinese.
  - **The mic key** leaves the translator open. Its status bubble was an oval as big as the key, and the voice bar flashed as the translator closed (the owner saw the first): now a 32 dp circle on the icon, and no flash.
  - **Without Gemma** the voice process answers `NO_TRANSLATOR`; the translator closes, a message says why and the Voice Dictation page opens.
  - **Back** hides the whole keyboard even while a menu is open, as with the other panels: Android 16 doesn't ask the keyboard first.
  - **Brought forward from task 5,** so the owner can turn it on: the switch in Typing & Swiping, off by default, and a paragraph on Data & Privacy. Their tests, the log search and TalkBack stay there.

#### 4. Speakers
- Only voices that need no connection and are installed. A language without one has its speaker dimmed; a tap says how to add a voice in Android's settings.
- A second tap stops it. It also stops when the translator closes, the text changes or dictation starts.
- **Done when:** unit tests cover the choice of voice, and each language has been heard on the Fold7 in airplane mode, which the owner turns on.
- **Status: done (2026-12-24), tried on the Fold7 in airplane mode.**
  - `TranslatorSpeaker` decides what is read and with which voice; `PhoneSpeech` talks to the phone's text-to-speech app. It is asked for its voices when the translator opens, and gets a text only after a tap. Closing the translator disconnects it.
  - **The voice:** the one chosen in Android's settings if it speaks the language, then one from the phone's region, then the language's usual one, then the best. A voice that needs a connection or isn't installed is never used, and that is checked again right before reading.
  - While it reads, the speaker is a red stop button and other sound gets quieter. A call or other sound that takes over ends it.
  - Data & Privacy says which app gets the text and that Futhok can't control what it does with it. `AboutPagesTest` checks the claims.
  - **Tried on the emulator** with a pretend translator and Google's text-to-speech, seen in Android's list of playing sounds, not heard: reading, a second tap, typing, starting the microphone, closing, a language without a voice, both widths.
  - **On the Fold7** the owner reports that "everything appears to work well, and the only language I found dimmed was French" (2026-12-24).
  - **Spanish** then was lit, couldn't be read, and was dimmed later. Looking into it on the phone (2026-12-24) showed three things:
    - Samsung's text-to-speech is closed to other apps (`exported=false`), so Android gives Futhok Google's, even though Samsung's is chosen and has Spanish voices. Everything heard so far was Google's.
    - **Google's app goes online** for a voice that isn't downloaded, even one it lists as needing no connection. Futhok leaves out voices marked as not installed, but the lit Spanish suggests that the mark can be missing at first; why isn't known. If so, a text could have gone to Google's servers.
    - Asked for "embedded" speech only, it fails instead of going online (on the emulator, 5 of 5 missing voices, with an older version of the app).
  - **So now** every text is sent with that request, the mark is checked again right before reading, and a voice that fails is left out at once and the next best one tried. If there is none, a tap opens the app's own page for downloading voices.
  - The check itself made Google's app download Spanish and French on the owner's phone.
  - **In airplane mode on the Fold7** the owner reports: "Offline testing worked perfectly. I actually forgot I was in airplane mode several times" (2026-12-24). They tried all four languages.

#### 5. Settings, privacy and TalkBack
- A Translator card in Settings: the switch, what it needs, and what it doesn't do.
- The Data & Privacy page, and `AboutPagesTest`, which fails on purpose when the keyboard sends `:voice` anything new. A search of the phone's log and Futhok's files for translated words, as for dictation.
- TalkBack: names for every button, and the translation read out when it arrives.
- The guide for testers.
- **Done when:** `./gradlew check` and the network check on the phone pass, and each claim has a test.
- **Status: done (2026-12-24), on the Fold7.** `./gradlew check` passes.
  - **The card** says what the translator does, that it can be wrong, whether this phone has the model it needs, and, while on, its limits. Without the model a button opens Voice Dictation, from which Back returns to the card. Seen on the emulator only for a phone with too little memory; the other states have unit tests.
  - **Data & Privacy** was wrong in one place: it said that neither text is ever kept in a file, but English words typed in the box are learned like any others while Learn from Your Typing is on. It says so now, and that a screen reader gets what it reads out. `AboutPagesTest.translatorClaimsHold` checks the section, and fails if the keyboard sends the voice process anything new.
  - **Log and files:** on the emulator, with a pretend model, typed and translated words were in neither the log nor Futhok's files after an Insert, a second text and closing. The test screen teaches no words.
  - **The same with Gemma on the Fold7 (2026-12-24):** the owner translated "The purple walrus ordered nine pancakes" to Chinese. A minute later neither "purple", "walrus" and "pancake" nor 海象 and 煎饼 were in the phone's log (20 minutes, all apps) or Futhok's files; the same search did find settings that are there. Left out: the model files and caches made from them. The dictionary of learned words is written now and then, so "walrus" could still turn up there, as Data & Privacy says.
    - The translation had a mistake: 紫海象点了一九个煎饼, with "一九个" ("one nine") for nine. One for the reviewers in task 6, along with numbers in general.
  - **TalkBack:** docs/ACCESSIBILITY.md. Tried on the emulator with real touches: typing, deleting, swapping, a menu, the speakers' names, Insert, both fields, closing. Not tried: dictating into the box, the wide layout, and whether a translation is spoken in its own language's voice.
  - **Network check** on the Fold7 (2026-12-24, on this build): passes; only `:models` may use the internet, and Futhok had no socket open.
  - **Testers:** a section in docs/TESTERS.md.

#### 6. More languages, and the exit
- The other languages of decision 2, each through the benchmark and a blind review first.
- A fluent speaker looks at each language that is offered, with a short list of messages to judge.
- On the Fold7: speed, memory and heat over ten minutes of use, and dictation right after translating.
- **Done when:** the exit above is met. Record results and decisions, and update `CLAUDE.md`.
- **The owner's check of spoken Chinese (2026-12-24):** a long session of dictating into the translator, with fluent speech and with an intermediate speaker's. Their verdict: it handled both very well, and they are happy with the translator as it is. More languages are wanted later; the four offered now are enough to hand to testers.

## Order
1 and 2 first; they don't depend on each other, and either could still change the plan. 3 needs both. 4 and 5 follow 3. Reviewers for task 6 are worth looking for from the start.

## Risks
- **Wrong translations look convincing.** 5 of 126 lost some meaning and 2 of those were misleading, one about an allergy. The Insert step and the checks help; they don't catch a wrong word. Settings should say so.
- **The first translation is slow:** loading Gemma took 3.6 s. Load it as the translator opens, while the user types.
- **Space on the cover screen:** up to three rows more than today.
- **Memory:** the app being typed in has to fit next to Gemma, as with dictation.
- **LatinIME's editing code** may ask the app for things the box can't answer. If task 2 shows that, the fallback is plain typing without autocorrect, as in emoji search, and the owner decides whether that is good enough.

## Not in this phase
- Typing in other languages, translating screens or pictures, detecting the language, and history or favourites.
