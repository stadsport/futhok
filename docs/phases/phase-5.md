# Phase 5: More phones and polish

**Status: paused on 2026-12-23 for the translator (Phase 8). Approved by the owner on 2026-12-22, with the recommendations below; the owner is looking for more phones.** Scope and exit criteria come from `docs/PLAN.md`: model bundles for different phones, builds for other chips, the `foss` build, and polish: emoji, clipboard history, number row, themes, one-handed mode and TalkBack.

**Exit, as the roadmap has it:** voice works on at least one Pixel, one other Snapdragon and one MediaTek phone, using the NPU where it helps; the `foss` build passes the same tests on GPU or CPU; no regressions on the Fold7.

## What already exists
- **Done early:** the emoji panel with search, skin tones and suggestions; themes, accents, fonts and label size; the split and tilted layouts.
- **Partly there:**
  - One-handed typing: the layout adjuster already makes the keyboard as narrow as 40% of the screen and puts it anywhere, per screen. There is no quick switch.
  - Bundles: the model list can name a bundle per chip and a minimum memory. It has one bundle (Parakeet, 0.6 GB, and Gemma 4, 2.5 GB), for phones that report at least 7,000 MB of memory. Below that, typing only.
  - Backends: at setup each model runs a self-test and falls back: Gemma from the GPU to the CPU, Parakeet to Phonon.
  - `foss`: it builds, and most emulator checks use it. The app has no NPU code yet, so today `full` and `foss` differ only in their app ID.
  - TalkBack: LatinIME's own support for the keys, and labelled buttons in the layout adjuster. Many of our own buttons have labels too, but no one has gone through the app with TalkBack.
- **Missing when the phase began:** clipboard history and a number row.
- **Only tested on the Fold7.** Nothing has run on another real phone.

## Decisions for the owner
1. **Which phones?** The exit needs a Pixel, another Snapdragon phone and a MediaTek phone. Can you borrow or buy any? Recommended: **do the polish first, on the Fold7, and the other phones in a second half** when you have at least one. A remote test lab may stand in for a missing phone; task 7 finds out whether one allows a keyboard, 3 GB of models and adb. An emulator can't: its speed and GPU say nothing about a phone.
2. **NPU builds?** Recommended: **none, unless a phone turns out to need one.** On the Fold7 the NPU did not help speech, and neither model needs one. Published NPU files exist for Parakeet on many chips, but for Gemma 4 E2B only on Tensor G5 and G6. Qualcomm's library is also under its own closed licence. Task 8 measures first; only a phone that misses the speed targets gets an NPU trial.
3. **Bundles.** Recommended: **two, not three.** Standard is today's. Lite is speech without cleanup, 0.6 GB instead of 3.1 GB, for phones with less memory or storage, and for anyone who prefers it. Max is left out, because no larger model has been measured to be better.
4. **Clipboard history.** Copied text can be private, and the rule is that typed text is never stored. Recommended: **off by default, kept in memory only**, the last 20 texts, forgotten after an hour or when the keyboard's process ends. Never anything the app marks as sensitive, and nothing while in password or private fields. No pinned items, since those would have to be saved on the phone.
5. **Number row.** Recommended: **an optional fifth row, off by default**, set per screen, with the numbers then gone from the letters' long-press.
6. **One-handed mode.** Recommended: **leave it out**, as the layout adjuster covers it. If you'd like a quick switch, it would be one button that jumps between your layout and a narrow one at the left or right.
7. **Futhok's voice for other apps** (as Android's speech recognizer). Recommended: **not in this phase.** It opens the microphone path to other apps and needs its own privacy design.

## Tasks

### Part A: polish, on the Fold7

#### 1. Number row
- An optional row of 1 to 0 above the letters, on both screens, split and tilted included, and in the Keys editor. The keyboard gets taller rather than the keys smaller.
- **Done when:** unit tests cover the layouts, the typing and swiping numbers with the row on are reported and no worse, and the owner has tried it.
- **Status: built (2026-12-22); waiting for the owner to try it.** "Number row" on the Appearance page, off by default; each screen has its own switch, and the page shows the one for the screen it is on. The row is 80% as high as the others, which keep their size. A long press on a number gives fractions and the like; the letters lose their numbers. Symbols and emoji are as tall as the letters, so nothing jumps. In the Keys editor the numbers follow the letters' width and can't be removed.
  - **Measured** (docs/TYPING_EVAL.md): swiping as without the row; taps the same on the main screen and 0.03 points lower in word accuracy on the cover screen, after two fixes that the first measurements called for.
  - **On the emulator**, at both screen sizes: typing, swiping, long presses, symbols, emoji, resizing, the Keys editor and tilted halves. Not checked: folding with the row on for one screen only.
  - **Fixed after the owner's first try:** in web and email address fields, "/", "@" and ".com" now take the place and width the owner gave the comma and emoji keys. Before, a moved emoji key came back on the right as ".com" and pushed the spacebar towards the middle, which reduced or stopped the tilt. Fields without suggestions, such as those and passwords, no longer show an empty suggestion row.

#### 1b. Number pads and passwords (the owner's go, 2026-12-22)
- **On the main screen** the number and phone pads are as wide as half of the split keyboard, on the right or the left, and tilt with it (`NumberPad`). The « or » key at the other edge brings the pad over there, and the side is remembered. Number fields lose the brackets, "=", "*" and "#"; phone fields have theirs on a second page. The cover screen's pads are as before.
- **Password fields** always have the number row, also with its switch off, and "!" in the emoji key's place; a long press gives ten more symbols. PIN fields have the number pad.
- **Dictation in web address fields,** as browsers' address bars are mostly used to search. The text goes in at once when you stop talking, without the cleanup, a first capital, a full stop at the end, or "um" and "uh" (`DictationText.fitSearch`). The bar with the mic key therefore always shows there, if a voice model is installed.
- **Status: built (2026-12-22); waiting for the owner to try it.** On the emulator: pasting into email, number, phone and address fields; the pads on either side, tilted and straight; password fields at both sizes with the number row off. Not checked: dictation in a real address bar, as the emulator has no voice model.

#### 1c. Tune-up (the owner's request, 2026-12-22)
- **"Tune it now"** under "Adapt to where you tap" on the Typing page: ten sentences on each screen teach the keyboard at once where your fingers land (`TapTuning`, `TunePage`), instead of over days. Before, only the switch was in the settings; the practice screens were for measuring, in debug builds only.
- **Only averages are kept,** in the same place as those from everyday typing, which goes on from there. A sentence that doesn't match is asked again.
- **Numbers:** docs/TYPING_EVAL.md, "Tune-up". **Status: built (2026-12-22), tried on the emulator at both sizes; waiting for the owner to try it.** With TalkBack on, taps are not adapted, and the page says so (task 3).

#### 1d. Themes (the owner's request, 2026-12-23)
- Five predefined themes beside the existing look with its accent colours: Golden Age (the app icon), Winter, Harvest, Spring and Ragnarok, each light and dark (docs/STYLE.md, "User style settings").
- **Status: done (2026-12-23).** The owner checked all the colours on the phone, voice mode included. Settings, Appearance, "Theme". The existing look is called Classic and stays the default, unchanged.
  - **On the emulator:** all ten versions at the cover size, some of them unfolded, and Golden Age's light version, the hardest, with shift, a held key, the clipboard, the emoji panel and the layout editor.

#### 2. Clipboard history
- Per decision 4: a button on the suggestion strip opens a panel in the keyboard's place; tap to paste, swipe away to delete, one button to clear all. A switch in settings, and a paragraph on the Data & privacy page.
- **Done when:** unit tests cover the limits, the hour, sensitive items and private fields; `AboutPagesTest` checks each privacy claim; nothing copied is found in files or the log.
- **Status: built (2026-12-22); waiting for the owner to try it.** "Clipboard history" on the Typing page, off by default. `ClipHistory` keeps the texts, `ClipboardWatcher` listens for them and `ClipboardPanel` shows them.
  - Pasting puts the text in exactly as copied and goes back to the keys. Texts over 50,000 characters and pictures are left out.
  - Beyond the plan: it can't be opened while the phone is locked, and when an app empties the clipboard, as password managers do, that text is forgotten here too.
  - The key is on the suggestion bar, which fields without suggestions don't have. Web address fields show the bar when there is something to paste (the owner's choice).
  - **One-tap paste** (the owner's go, 2026-12-22): when a copied text is what the field asks for, the bar shows it as a button: a link in web address fields, an email address in email fields, a phone number in phone fields, a number or code in number fields (`PasteOffer`). It goes away as soon as something is typed. Codes copied in two halves lose the space. Numbers over 12 digits are not offered, as they may be cards. Never in password fields.
  - **On the emulator:** pasting, deleting, clearing, scrolling and turning it off, at the cover size and the tilted main size; a text marked sensitive and one copied in a private field were not kept; nothing copied was found in Futhok's files or the log. Not checked: a locked phone, and the hour in real time (unit tests cover its arithmetic).

#### 3. TalkBack
- Go through everything added since LatinIME: the suggestion strip, emoji panel and search, mic key and voice mode, the layout adjuster, the settings, and tasks 1 and 2. Label, order and announce, and say when dictation starts, stops and changes the text.
- **Done when:** with TalkBack on, one can type, correct a word, pick an emoji, dictate and undo, and change a setting, checked on the emulator and once by the owner.
- **Status: built (2026-12-23); waiting for the owner to try it.** What is said, and the rules for new UI: docs/ACCESSIBILITY.md.
  - What didn't work before: the emoji panel's delete key, the layout adjuster beyond its buttons, deleting a copied text, on or off in the settings' switches, and shift and symbols, which weren't spoken.
  - **On the emulator, with TalkBack:** typing and correcting a word, shift, symbols, accents, a number field; emoji by category, search, skin tone and delete; pasting and deleting a copied text; every control of the adjuster; setup and the Typing, Sound and Appearance pages; typing on the main screen too. Dictation, edits, "delete that" and undo with a pretend voice session, as the emulator has no voice model. Not checked: real dictation, the tone, and the personal dictionary, Languages, Advanced, Swipe and Voice models pages.

#### 4. Lite bundle
- Per decision 3: the model list gets a Lite bundle; the Voice models page recommends one from the phone's memory and free storage and lets the user change it later. Changing down deletes what is no longer needed, after asking.
- Measure the memory of speech alone, to set Lite's minimum.
- **Needs:** the owner signs the new model list.
- **Done when:** tests cover the choice and switching both ways; both bundles work on the Fold7, and dictation with Lite is raw text without errors or a wait.
- **Status: done (2026-12-23).** The owner signed the new list (version 2) and confirmed on the Fold7 that Lite and switching between the two work. Setup and the Voice models page let you pick Standard (3.1 GB) or Lite (0.6 GB), with the one for the phone's memory and free space recommended. Changing down asks, then deletes the cleanup model, also offline; changing up downloads only that model. With Lite the keyboard doesn't ask for a cleanup, so the text goes in at once. A phone that already has the models isn't offered an update by the new list, since its files are the same.
  - **Memory:** speech alone was measured in Phase 3: 914 MB in `:voice`, most of it the model file, which Android can drop and read again. Lite's minimum is 5,000 MB for now, so phones sold with 6 GB; to be checked on a real one in the second half.
  - **On the emulator,** with made-up models: downloading Lite in setup, changing up and down.

#### 5. First run for someone new
- Not in the roadmap by name, but another phone starts from nothing: turn Futhok on, choose it, pick a bundle, download, allow the microphone, try it. The settings home page already asks to turn Futhok on and to choose it; the rest has not been walked through as a newcomer.
- **Done when:** a fresh install on an emulator gets from the icon to typing without help, and says clearly what is missing for voice.
- **Status: done (2026-12-23), tested by the owner on the Fold7.** A setup page opens by itself for someone new, with one step after the other: turn Futhok on, switch to it, get the voice models, allow the microphone, try it in a field. It works the steps out from the phone's state (`SetupSteps`), so it goes on wherever it was left, also after a restart. After Futhok is turned on in Android's list, it comes back by itself. Voice can be put off with "Not now", the rest doesn't wait for the download, and a phone that can't do voice says so and goes straight to typing. It never opens by itself for someone who already uses Futhok or has finished or put off setup; Home's card leads back to it while Futhok isn't in use.
  - **The owner's wording (2026-12-23)** after going through it on the Fold7. Changed to stay true: Futhok goes online "to get these models", not "only this once", as update checks and a later change to Standard do too; and Lite's punctuation is automatic, not "as spoken". Fixed on the way: the last step crashed when the keyboard had never started, on phones that can't have voice.
  - **Fixed on the way:** the voice pages still said that dictation wasn't in Futhok yet.
  - **On the emulator,** from an app without data, with made-up models from the test server: every step up to the first typed words, also with voice put off, on a phone with too little memory for voice, and unfolding while typing. Not checked: a real download through setup, and Samsung's own keyboard list.
  - **One page per step, ending with the tune-up (the owner's idea, 2026-12-24).** Each step has its own page, with the progress above it; a step that gets done or put off makes way for the next by itself, and Back leads to the page before. The text field at the end is gone: the last step offers the tune-up ("Tune to Your Taps"), done right there, and the closing page shows where the taps landed, says to run a quick tune-up from the settings if autocorrect ever seems to mark more mistakes than usual, and explains the mic key. Left out with a screen reader on, or when "Adapt to Where You Tap" is off, as there is nothing to tune.
    - **Fixed on the way:** the settings could crash when the tune-up's field went away (after the last sentence), as Android looked for something else to focus while Compose was still changing the page. The page under Typing & Swiping uses the same field.
    - **A little polish (the owner's wish, 2026-12-24: "minimal, modern, and friendly"):** each page has its step's icon on a soft circle over a larger title, numbered circles for the three things to do on the first page, and small icons beside the closing page's notes (docs/STYLE.md). No wording changed.
    - **On the emulator,** from an app without data: every page, all ten sentences, unfolding on the closing page, Back, "Not now", downloading made-up models, and TalkBack, which says each new page. Not checked: on the Fold7.
  - **Pictures, colours, the mic key and a short tour (the owner's wish, 2026-12-25).** Every page has a small moving picture of what its step does in place of the icon (docs/STYLE.md, "Setup pictures"). New pages, each left with Next and remembered, so that setup still goes on where it was left: first of all "Pick Your Colors" (light or dark, the theme and Classic's accent, the same cards as Appearance & Layout; the page itself changes as they are picked); after the microphone is allowed, "How Should the Mic Work?" with the three ways in a sentence each and a picture that plays the chosen one (not with a screen reader, and not when voice or the microphone was put off); and before the closing page three that only show something: sizing and moving the keyboard and its keys, steering the cursor from the spacebar, and that typing, dictation and translation stay on the phone. The closing page's mic note follows the chosen way.
    - **Buttons at the bottom, and a way out (the owner's, 2026-12-25).** Back and Next no longer scroll with the page: they sit in a bar at the bottom of the screen. Between them, once Futhok is the keyboard in use, is "Skip with Defaults": it ends setup there and leaves everything else as it comes (`SetupSteps.canSkip`). The cursor page's picture now shows both ways: a slide along the spacebar, then a hold and a move up and across, with the cursor going from line to line.
    - **On the emulator:** every page and every picture frame by frame, in two themes. The emulator can't have voice models, so the microphone and mic key pages were looked at with the voice steps forced on in a build that was not kept. Not checked: on the Fold7, and a real download with the new pages around it.

#### 5b. Tidier settings (the owner's layout, 2026-12-23)
- Swipe Typing moved into Typing & Swiping, Advanced into Sound & Feel, and Voice models became Voice Dictation, with dictation's own switches first and Use Mobile Data in the Installed card (in the download card until something is installed). Appearance & Layout starts with Light or Dark and has no preview; the theme tiles show the font and label size instead, and the accent colors slide open under Classic.
- **Status: built (2026-12-23); waiting for the owner to look at it.** On the emulator: every page at both sizes, and Voice Dictation before, during and after a download of made-up models.

#### 5c. Searching the settings, and the keyboard-and-cog button (the owner's ideas, 2026-12-24)
- A search box at the top of the first page finds every setting by its title or by other words people use ("haptic" finds Vibration). A result opens its page, scrolls to the setting and marks it for a moment. What is done on the keyboard itself, such as resizing it, shows as a card that says how (`SettingsSearch.kt`, `res/values/search.xml`).
- **A new setting has to be added to `SettingsSearch`:** `SettingsSearchTest` fails otherwise. The search is in memory only.
- The bar's first button was four arrows. It is now a keyboard with a cog, our own drawing with Material's cog, since it leads to both the layout and the settings. TalkBack says "Keyboard layout and settings".
- **Status: built, and on the owner's phone since 2026-12-24; waiting for them to try it.** On the emulator: both sizes, dark and light, Back, no results, and a setting the phone doesn't have (its page opens at the top). Not checked: TalkBack, and the other themes.


#### 5d. The bar's buttons in the Keys editor (the owner's request, 2026-12-24)
- **The bar is a row of key-sized places,** as many as letters fit across. In the Keys editor its buttons (layout, clipboard, translator, mic) can be dragged to any place, the middle too, removed, and dragged down into any row of the keyboard. A key of the keyboard that may move can go up into the bar, except Shift and ?123, which show the keyboard's state. Dropped on a taken place, two keys of the bar change places.
- **Suggestions take the places left over.** With a key in the middle they are shared out left and right of it, in order; a stretch narrower than two places stays empty.
- **Limits, on purpose.** The layout button can't be removed: it is the way back to the editor. A key of the keyboard goes to the bar or stays in its own row, not into another row. A key in the bar has no long press, and is one place wide. A mic key among the keys does what the one in the bar does, by the Mic key choice (since 2026-12-25; before, it entered voice mode with a tap); during voice mode the bar shows a mic too, wherever the user has it otherwise. While keys of the keyboard are in the bar, the bar shows in every field, passwords too.
- **Removed keys wait in a tray above the keyboard,** as the bar is now part of what is edited.
- **The Globe key** shows the system's list of keyboards instead of switching to the next one. It is no longer in the layouts: it is one of the extra keys and starts in the tray, so the bottom row is ?123, comma, Emoji, space, full stop, Enter for everyone. A Globe key that was moved before this change stays where it was put.
- **Icons in the editor** are the keyboard's own, so Emoji, Globe and the rest look as they do on the keys.
- **Fixed the same day:** with the editor open, a touch just above the keys still went to the bar's real button under it (the keyboard passes such touches up to the bar), so a tap low on the translate button opened the translator. `InputView` now leaves every touch to the open editor.
- **Code:** `KeyWidths` (places, extra keys, guests of a row), `BarKeys`, `BarWords`, `KeyEditor`; `SuggestionStripView.placeBar`; `KeyboardBuilder.applyKeyWidths` and `Key.flowExtra`. Tests: `KeyBarTest`, `BarWordsTest`, `KeyWidthsTest`.
- **Status: built (2026-12-24); waiting for the owner to try it.** On the emulator, at both screen sizes: dragging the Globe from the tray into the bar and into a row, Emoji and Backspace up into the bar (holding Backspace repeats), the layout button down beside Enter, typing with suggestions on both sides of a key, the Globe's list, Reset all. Not checked there, as the emulator has no voice models or clipboard history on: the mic, clipboard and translator buttons in other places, voice mode with the mic moved, and a password field with keys in the bar. TalkBack's new actions were not tried with TalkBack on.

#### 6. Leftovers
- The owner reviews the 52 cleanup cases that don't count yet.
- Heat in a long dictation on the wireless charger, about 15 minutes with the phone taken over.
- Speech and cleanup numbers for `foss` on the Fold7, against `full`.
- Phase 1's daily-driver trial ends with the owner's verdict, and the typing measurements are run again.

### Part B: other phones

#### 7. Getting the phones
- Per decision 1. Check whether a remote test lab would do for what can't be borrowed, before anyone signs up or pays.
- **Done when:** there is a way to run the app on each kind of phone in the exit, or the exit has been changed.

#### 8. Measure
- One script that installs, runs the self-test, the speech clips and the cleanup cases, and records speed, memory and heat, so that a borrowed phone is needed for an hour or two.
- **Done when:** each phone has its numbers in `docs/BENCHMARKS.md` next to the Fold7's, for `full` and `foss`.

#### 9. Fix what they show
- Layout on ordinary screens and gesture bars, GPU failures, slow phones: a per-chip choice of backend or bundle in the model list. An NPU trial only per decision 2.
- **Done when:** on every phone, voice works or the app says why not, and typing works on all.

#### 10. Exit check
- The exit criteria above; the Fold7's typing, swiping, speech and cleanup numbers no worse than at the end of Phase 4; the network check on each phone.
- Record decisions and results; update the status in `CLAUDE.md`.

## Order
Part A: 1, 2 and 4 are independent. 3 comes after 1 and 2, so it covers them, and 5 after 4. 6 can go anywhere. Part B needs 4 and 5; 7 can start now, as finding phones takes the longest.

## Risks
- **No phones:** without them, half the exit can't be checked. Part A is still worth having on its own.
- **GPUs differ:** Gemma has only been proven on the Fold7's. Others may fail or be slow; the self-test and the CPU fallback should catch it, but on a slow phone the CPU may miss the cleanup's 3-second limit, which leaves raw text.
- **Memory:** phones sold as 8 GB report less, and other apps need room too. The 7,000 MB limit is a guess until task 8.
- **The clipboard** is the most private thing added since voice. If any part of decision 4 can't be guaranteed, it stays out.

## Not in this phase
- The public beta itself: a public address for the model list, a release signing key, the name check, the Play Store or F-Droid, and how the app is paid for.
- Futhok's voice for other apps, languages other than English, and Chinese (Phase 7).
