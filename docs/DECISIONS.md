# Decisions

Newest last. Record what was decided, why, and what would change it. Numbers go with the device and build they were measured on.

## 2026-12-23: The app is called Futhok
The owner's name, from "Futhark" (the runic alphabet) and "thock" (the sound of a good key). It was FlowType. Everything people see says Futhok. The app ID (`dev.flowtype.app`), the packages, the names inside code and stored files, and the marker in exported learned words stay as they are: with a new ID Android would treat it as another app, without the learned words, settings, models and permissions of the old one, and with a new marker older exports could not be imported. Notes about finished work keep the old name. What would change it: publishing the app, as its ID can't change afterwards.

## 2026-12-20: First target is the Galaxy Z Fold7
Make it work great on one phone (SM8750, 12 or 16 GB RAM, two screens), then widen support. 4 GB phones are out of scope.

## 2026-12-20: One app, network code only in the downloader
The requirement is offline operation after setup, not the absence of the `INTERNET` permission. Android grants that permission to the whole app, so CI checks enforce the boundary. A second downloader app was rejected as clunky.

## 2026-12-20: `:voice` is a normal private process
`isolatedProcess` would block network access, but Android also denies isolated processes direct GPU driver access, which voice needs.

## 2026-12-20: `:voice` owns the microphone
Audio stays in one process; only text and status cross to the keyboard. Confirmed on the Fold7 the same day: `:voice` records with another app in front and the FlowType app closed, so the pipe fallback is not needed.

## 2026-12-20: Choose the accelerator by measurement
Phase 0 tests NPU, GPU and CPU on the Fold7. Every chosen model must also run acceptably on GPU or CPU.

## 2026-12-20: Fork AOSP LatinIME, not HeliBoard
Apache 2.0 keeps both open and closed licensing possible. HeliBoard is GPL-3.

## 2026-12-20: Separate F-Droid build
The `foss` flavor omits vendor NPU libraries and runs models on GPU or CPU.

## 2026-12-20: Toolchain
Gradle 9.9.4 (pinned by checksum) and Android Gradle Plugin 9.5.3, which compiles Kotlin itself. Both run on JDK 27, so no second JDK is needed. Java bytecode target is 17.

compileSdk and targetSdk are 36, the newest SDK installed on the development machine. The Fold7 runs Android 17 (API 37), so it uses compatibility behavior for now. **Revisit** before Phase 1.

## 2026-12-20: No system backup or device transfer
All app data is excluded from cloud backup and phone-to-phone transfer. Learned data moves only through the app's own export and import.

## 2026-12-20: Application ID
`dev.flowtype.app`, with `.foss` appended for the F-Droid build so both can be installed together. Placeholder: it cannot change after the first public release.

## 2026-12-20: The app is called FlowType
Chosen by the project owner. Check for trademark and Play Store conflicts before the public beta.

## 2026-12-20: `:voice` stops recording when the phone locks or sleeps
Found on the emulator: folding locked the phone, but the keyboard never received a "hidden" callback and recording continued behind the lock screen. The process that owns the microphone must check for itself. Applies to the real voice engine too.

## 2026-12-20: Reserve the gesture area, not only the navigation bar
On the Fold7 with a transparent navigation bar, Android reported a navigation bar height of 0 while the bottom of the screen still swallowed taps, so the keyboard's bottom row was unusable. Every FlowType keyboard layout must clear the larger of the `navigationBars` and `mandatorySystemGestures` insets. Measured on the cover screen: 0 px and 126 px.

## 2026-12-20: Keep upstream LatinIME changes minimal and separate
`third_party/latinime` stays a copy of the pinned upstream release. Each change is its own commit, and FlowType's own build files and manifest live outside it, so updating to a new upstream release stays practical.

## 2026-12-20: Split layout by default on the main screen
On the Fold7's 8-inch main screen the keyboard opens split for thumb typing; a setting turns it off. The cover screen always uses the full-width layout.

## 2026-12-20: No Google Play services at all
The build's deny-list (docs/GUARDRAILS.md) rejects every `com.google.android.gms` library, not only ML Kit and analytics. FlowType needs none of them, the `foss` build cannot have them on F-Droid, and many quietly add network access. Revisit only with a specific need.

## 2026-12-20: FlowType is open source under Apache 2.0
The owner's choice at the end of Phase 0. It matches LatinIME and LiteRT, allows the `foss` build on F-Droid, and keeps closed or dual licensing possible later. `LICENSE` holds the license text; third-party notices stay in `THIRD_PARTY.md` and must ship in the app's licenses screen. The Qualcomm QNN runtime is proprietary and goes only into the `full` build. Models are downloaded, not bundled, and keep their own licenses (Parakeet CC BY 4.0, Gemma 4 Apache 2.0).

## 2026-12-20: Other phones' NPUs: not needed for the chosen models
Both chosen models run without an NPU (Parakeet on the CPU, Gemma 4 E2B on the GPU or CPU), so other phones need no vendor builds to work. For later speedups, litert-community publishes Parakeet NPU builds for Google Tensor G5 and G6, most recent MediaTek Dimensity chips (MT6989, MT6991, MT6993 and others) and Snapdragon from SM8450; Gemma 4 E2B NPU builds exist only for Tensor G5 and G6, plus an uncompiled NPU file that LiteRT could compile for other chips. The Qualcomm NPU build of Parakeet returned NaN on the Fold7 (task 5), so vendor builds must pass the same test before use. Revisit in Phase 5.

## 2026-12-20: Cleanup: Gemma 4 E2B on the GPU, CPU fallback
On the Fold7 with LiteRT-LM 0.21.0, Gemma 4 E2B (`gemma-4-E2B-it.litertlm`, Apache 2.0, 2.5 GB) passed 29 of 30 cleanup cases with prompt v2, in 0.63 s median per sentence on the GPU (0.8 GB peak) and 2.0 s on the CPU (1.4 GB). Qwen3.5 2B passed 23 and Qwen3.5 0.8B 15. One file serves both backends, so the fallback needs no extra download. Every model obeyed instructions in the dictated text until the prompt wrapped it in `<dictation>` tags with worked examples, so the app must always send it that way. Because a prompt alone is not a guarantee, `:voice` must also reject a cleanup whose output adds many words absent from the transcript or loses many that were in it, and insert the raw transcript instead (Phase 2). Not run: Gemma 3 1B on the NPU, llama.cpp. Approved by the owner after reviewing the outputs.

## 2026-12-20: Speech-to-text: Parakeet TDT 0.6B v3 on the CPU
Replaces the provisional choice below after scoring the owner's 20 recordings: Parakeet made 1 real word error against Phonon's 4, one of which ("no eight" for "no wait") would hide a self-correction from the cleanup model. Its 5 s windows need the fixes in `voice/.../WindowMerge.kt` and silence padding. Final text arrives 0.27 s median after speech ends; 1.1 GB peak memory. Fallback: Phonon-2.5 English on the CPU. Re-check with more recordings in Phase 2.

## 2026-12-20: Speech-to-text: Phonon-2.5 English on the CPU (provisional, superseded the same day)
On the Fold7, Phonon-2.5 English (int8, LiteRT, CPU) transcribed 35× faster than real time with 3.4% WER on our public clips and 1.6 GB peak memory. Fallback: Parakeet TDT 0.6B v3 on the CPU (3.1% WER, 8× real time, 1.2 GB), which also covers 25 European languages. Neither the GPU nor the NPU helped, so the NPU stays free for the cleanup model. Provisional until the owner's own recordings are scored. Phonon is a third-party fine-tune of NVIDIA's model (CC BY 4.0); check its training data claims before shipping.

## 2026-12-20: Run models with LiteRT directly, not MediaPipe
MediaPipe's audio tasks library pulls in `com.google.android.datatransport`, Google's telemetry upload library, which the project rules exclude. LiteRT itself brings only Guava, AndroidX lifecycle and Kotlin coroutines. Note: LiteRT's API library also contains model and NPU-library download helpers (`ModelProvider`, `BuiltinNpuAcceleratorProvider.downloadLibrary`); FlowType must never call them outside `:models`.

## 2026-12-20: Kotlin compiler 2.4.21
LiteRT 2.5 is compiled with Kotlin 2.4, newer than AGP 9.5.3's built-in 2.2. The root build script puts Kotlin Gradle plugin 2.4.21 on the classpath, which AGP's built-in Kotlin support then uses.

- Other open questions: see `docs/PLAN.md`

## 2026-12-20: Swipe typing: a native gesture policy on LatinIME's suggest framework
Upstream LatinIME's engine already turns a swipe into resampled points with speeds, corners and per-point key probabilities, and its search framework takes a pluggable gesture policy; only the policy is missing. Writing that policy in C++ (rather than a separate decoder in Kotlin) reuses the dictionary trie search, next-word context, the user's learned words and incremental updates while swiping, and keeps the decoder inside the dictionary engine, where the project allows C++. Swipe typing moved from the stretch Phase 6 into Phase 1 (task 10), ahead of privacy, by the owner's choice.

## 2026-12-21: Contact names are opt-in, not removed
Phase 1 removed upstream's contacts dictionary. The owner wants it back as a choice: Typing, Suggest contact names, off by default. Turning it on asks Android for `READ_CONTACTS` from FlowType's settings; the keyboard itself never prompts (upstream's suggestion-strip notice is off for good). Only names are read, never device account addresses, and they are never logged. The names file stays in the app's private storage, is excluded from backups, and is deleted when the setting is turned off or the permission is taken back. `AboutPagesTest` checks each of these.

## 2026-12-21: Swipe typing: tune the geometric decoder, no learned decoder
The owner's 500 cover-screen swipes reach 82.8% top 1 and 90.4% top 3 with the retuned gesture policy. The owner judged that swipe typing should not need anything significantly heavier, so step B (a learned decoder, `docs/PLAN.md`) is dropped. The remaining work is tuning what exists: long words that collapse, junk dictionary entries, and measuring main-screen swipes. What would change it: real-use accuracy that tuning cannot lift.

## 2026-12-21: Learned data: Android's encryption, Direct Boot, plain exports
Owner's choices for task 7. Learned words (typing history, contact names) live only in the app's credential-encrypted storage, which Android encrypts with the user's lock-screen credential; FlowType adds no encryption of its own, since the native engine reads dictionaries straight from files and a second layer would gain little. FlowType works before the first unlock after a restart, with the base dictionary and default settings only, and switches to the user's settings and learned words at unlock; nothing learned is ever written to device-encrypted storage. Exports of learned data are plain files the user saves where they choose, with a plain warning that the file holds words they typed. What would change it: a lost-phone threat model that Android's encryption does not cover.

## 2026-12-21: Android blocks the internet in every process but `:models`
The app now asks for `INTERNET`, for model downloads. A `<processes>` element in its manifest (Android 11 and later) denies it to all processes and allows it only in `:models`, so the keyboard's process cannot open internet sockets; measured on an Android 16 emulator. This replaces the earlier assumption that only build checks could enforce the boundary. `:voice` must be listed there, without the permission, when it arrives. What would change it: an Android version or phone that ignores the element, which `tools/privacy/check-network.sh` would show.

## 2026-12-21: Model downloads: Android's job service and HTTP client, no WorkManager or OkHttp
The plan named both. WorkManager runs its jobs and start-up code in the app's main process, which is the keyboard's; its multi-process mode still starts there. Android's `JobScheduler` runs a job straight in the `:models` process, continues it after a restart and, on Android 14 and later, lets a transfer the user started run until it is done. For fetching a few large files, Android's own `HttpURLConnection` does all that is needed (range requests, redirects checked one by one, a chosen network), so OkHttp would add size and start-up code for nothing. What would change it: many small or parallel requests, or a phone that stops the jobs.

## 2026-12-21: Installed models: one record file and file locks
Which models are in use is one small file, replaced in one step, instead of a folder per version or a database: files are shared between versions by their SHA-256, and the switch cannot stop halfway. File locks keep files that another process has open; Android releases them when a process dies, so a crash in `:voice` cannot block a clean-up for good. Looking for updates is only ever started by the user.

## 2026-12-21: Self-tests run in `:voice` and are supervised from `:models`
A broken GPU driver can crash or hang a process, so the models are tested where they will run and watched from another process. A job in `:voice` itself was tried first: Android 16 starts no jobs in a process that crashed twice within about two minutes, so two bad backends in a row left it stuck. A service that another process of the app connects to is started again at once.

## 2026-12-21: Phase 2's exit check, as the owner chose
FlowType is the owner's daily keyboard, so the exit check does not uninstall it: that would erase learned words and settings. Deleting the models and downloading them again from the page, with a pause from the notification, stands in for a fresh install with an interruption. The model update counts from task 4 (test app and test server on the Fold7), since the real app has no address for newer lists until beta. The airplane-mode restart is left for the owner to do later.

## 2026-12-21: Phase 3 choices
Approved by the owner with the plan's recommendations: Silero VAD v5 as a LiteRT file inside the app, checked against the official model first; tap to start and stop, with a stop after 30 s without speech, on lock, on closing the keyboard and on switching apps; the mic key at the right end of the suggestion strip; no learning from dictated words; only the mic key, not Android's speech recognizer, for now.

## 2026-12-21: Silero VAD runs in Kotlin, from the official weights
Changes decision 1 of Phase 3. The third-party LiteRT conversion it named did not match the official model on speech (up to 0.97 apart; 233 of 10,971 frames on the other side of 0.5), so it is not used. The plan's fallback was to convert the official model to LiteRT ourselves, which needs PyTorch and Google's converter, and would still need the same check. The network is small (a fixed spectrum, four convolutions, one LSTM cell), so FlowType runs the official v5.1.2 weights in about 150 lines of Kotlin instead: no conversion, no runtime, no native code, and about 1.4 ms per 32 ms frame on the Fold7. Its answers match the official model to 1.6e-6 on every test clip (docs/VAD.md). The 1.2 MB weights file ships in the app and is in Git, as the plan's "inside the app" requires; `tools/vad/vad.py` rebuilds it from the pinned official file. Silence is trimmed to 0.6 s around speech, not 0.3 s, because 0.3 s cut quiet words.

## 2026-12-21: Dictated text: fitted to the cursor, kept when anything interrupts
Task 5. The speech model writes every result as a sentence of its own, so the keyboard fits it to the text around the cursor (`DictationText`): spaces on either side as needed, a capital at a sentence start, and mid-sentence the model's first capital goes only when the dictionary has the word in lower case, so names keep theirs. Typing, swiping, picking a suggestion, moving the cursor, closing the keyboard, another field or the screen going off ends the session at once and keeps the underlined text as it is, rather than waiting for a final pass that could land after things moved; words spoken in the last half second before that may be lost. Folding closes the keyboard (Android does this, as with Samsung's keyboard), so it ends dictation too. A first version kept listening for up to 15 s after a fold in case the keyboard came back; on the Fold7 that never helped, so the owner chose to end it at once and not keep the microphone on behind a closed keyboard.

## 2026-12-21: The mic key is on by default
Phase 3's exit. Dictation was behind a debug-only "Mic key (being built)" switch while it was built; it is now on for everyone whose speech model passed its self-test, and the Dictation switch on the Voice models page turns it off. Task 7 also changed how windows are joined: a window that skips a phrase its neighbour heard no longer loses it (docs/phases/phase-3.md).

## 2026-12-21: Phase 4 choices
Approved by the owner with the plan's recommendations: cleanup on by default with a switch to turn it off; raw text while speaking, swapped for the clean text in one step after the stop, raw kept if cleanup takes over 3 s or fails; backspace or a strip chip right after a cleanup restores the raw text; spoken commands limited to "new line", "new paragraph" and self-corrections inside a dictation, and "delete that" and "undo that" on their own, matched by code and touching only the last dictation; a custom vocabulary list that goes into the prompt; light formatting by field type; still no learning from dictated words.

## 2026-12-21: Cleanup prompt v3, with a stricter drift guard
Prompt v3 replaces v2 (83 against 67 of 86 cases on the Fold7; 17 against 16 of 20 unseen ones). Small wording changes flipped unrelated cases, some of them serious, such as a missing digit in a phone number, so what must never happen is checked by code (`DriftGuard`) and not left to the prompt: when in doubt the raw text stays. Any new prompt has to be scored on the whole set again. What would change it: a better model, or more failures from real use.

## 2026-12-21: Emoji panel: the keyboard's size, categories below, offline search
At the owner's request. The panel is now exactly as big as the keyboard it replaces, in the size set in the placement editor; before, it used LatinIME's default size, so the app slid under it. The categories moved to one bottom row with ABC and backspace; the spacebar and the second ABC key went to make room. Search types into its own box above the keys, never into the app, and keeps nothing afterwards except the recently used emoji. Names come from the Unicode data inside Android (`EmojiIndex`), so nothing is downloaded and emoji newer than the panel's pages (Unicode 8) are found; `assets/emoji/keywords.txt` adds everyday words by hand. What would change it: Unicode's CLDR keyword lists, if the hand-made list proves too thin or for other languages.

## 2026-12-22: Emoji come with app updates, not downloads
The panel's emoji stopped at 2015 (Unicode 8). The list is now built from Unicode's own files and ships in the app (docs/EMOJI.md). Keeping it current over the network was considered and rejected: it would add a feature that needs the internet for about one update a year, and a new emoji can't be drawn before the phone's font has it, which only a system update brings. The panel is rewritten for it: each category is one scrolling page, as People alone has several hundred, and six LatinIME classes for swiped pages are gone. What would change it: shipping our own emoji font, which would add about 10 MB and look different from the rest of the phone.

## 2026-12-22: Emoji suggested by words, and by voice; no Emoji Kitchen
The owner asked for both. Suggestions are a fixed word list and never replace what was typed. Copying Gboard's Emoji Kitchen was set aside: as far as known its pictures are Google's own, fetched online, and sent as images that many fields refuse. What would change it: a set of our own from openly licensed parts, once the core features are finished.

## 2026-12-22: Names and terms are matched by sound in code; the model only answers questions
Replaces the approved plan's list in the prompt, which task 3 found unreliable. Code decides what sounds like a term, since a small model can't; the model decides whether ordinary words were meant, since code can't. Sure matches change the raw text too, so "undo" gives the corrected spelling, not the misheard one. What would change it: a speech model that takes a word list itself.

## 2026-12-22: Voice mode: hold the mic key to enter, tap to talk
The owner's design, against accidental starts and to dictate several times in a row. Holding the key for half a second enters voice mode and listens; a tap stops and starts listening; holding again leaves, and text being said is still finished. Agreed changes to the first idea: nothing moves while the microphone is off, so movement always means it is listening or working; the hold is short and the same on both screens; typing a letter, swiping, the emoji panel, another field, closing the keyboard and the screen going off leave voice mode; and a plain tap outside it says "Hold to talk". Moving the cursor, backspace and Enter only stop listening, so sending a message and dictating the next one needs no second hold. The models start loading as the finger goes down (`WARM`), but the microphone stays off until the bar is full. Screen readers get a double tap to enter and a double tap and hold to leave. What would change it: the hold feeling slow in daily use.

## 2026-12-22: Spoken edits only on clear evidence, a button for the rest
The owner chose this over a separate edit mode, as more fluid. Wispr Flow, as its help pages describe it, edits finished text through a Command Mode on selected text, on computers only. Here the words themselves decide: an edit has to name words of the last dictation or start with "scratch that". What would change it: edits the owner says that keep ending up as text, or text that gets taken for an edit.

## 2026-12-22: Tap targets follow the user's finger, learned from everyday typing
The owner's idea, first as a calibration, then as something that happens by itself. Measured on their own taps before it was built (docs/TYPING_EVAL.md, "Real taps"): about half the wrong letters on the inner screen and one in eight on the outer one. `TapTargets` shifts a tap on a letter by the average offset learned for that part of the keyboard, on that screen, before looking for the key; `TapModel` is the rule that was measured. It learns when a word goes into the field, if the dictionary knows it and at most one letter was corrected. Only averages are kept, nothing comes from password or private fields, and a switch on the Typing page turns it off and forgets them. Taps on other keys and swipes are untouched, and it is off for screen readers. What would change it: the owner feeling that letters are harder to hit, or a drift that does not settle.

## 2026-12-22: Dictation is cleaned in pieces, with speculative decoding
Cleaning a 50-word dictation in one go took 2 to 3 s and could hit the 3 s limit, which loses the cleanup. Finished sentences are now cleaned while the user talks, and the model uses its own drafter (Phase 4 task 5). The price is about 80 MB, some extra GPU work for sentences that change afterwards, and slightly different wording in some texts; the 86 reviewed cases still all pass. Corrections stay with what they correct by a fixed rule, not by the model. What would change it: a correction that reaches back in ways the rule misses, or heat and battery in long sessions (task 8).

## 2026-12-22: "i" and "id" are corrected by a rule, not by the dictionary
An allow-list entry in the dictionary would have made every "id" "I'd", "my ID" included, and removing "ID" would have lost it. The word before tells them apart, so `FirstPerson` looks at that (docs/TYPING_EVAL.md). It goes in front of autocorrect's own choice and follows its other rules: off when autocorrect is off, undone by one backspace, and never for a word in the personal dictionary. "ID" typed in capitals stays, and "i.e." is put back when the "e" follows. What would change it: the owner meeting an "ID" that turns into "I'd" often.

## 2026-12-22: missing apostrophes lean towards leaving the word alone
The rule for "id" (now `Apostrophes`) covers the other contractions that are also words. Where both are likely, as after "and hell", the word stays as typed: a missed apostrophe is what the owner has today, a wrong one is new. "Hell" and "shell" also stay at the start of a sentence, and a capital inside a sentence ("Shell") is a name. "Its", "were" and "well" would need the words after them, so they are left out.

## 2026-12-23: Predefined themes, with the existing look kept as Classic
The owner asked for five themes in addition to the accent colours. The theme and light or dark are separate choices, so each theme follows the phone's dark mode, and Black works with all of them. Ragnarok is the existing look with a more orange red; Classic's own red is left as it was, so nothing changes until a theme is picked. The light versions of Golden Age and Winter keep their dark keys on a light board, as on the app icon; Harvest and Spring get light keys. What would change it: the owner finding a light version too dark, or wanting to mix a theme with an accent.

## 2026-12-23: Emoji panel: one list, tabs on the left
The owner's design. The categories were separate pages with their tabs in the bottom row; they are now sections of one list with the tabs down the left side. The search box shares the top row with the emoji used most and grows when tapped, and ABC and backspace float over the list. The list is Android's own `ListView`, so no library was added, and AndroidX ViewPager is gone. On the outer screen not all eleven tabs fit at a size that is easy to hit, so they scroll, with the last one cut in half to show it. What would change it: the floating keys getting in the way of the emoji under them.

## 2026-12-23: Translator: Gemma 4 E2B, and an exception to "no LLM in the typing path"
The owner agreed to both. Of 126 everyday messages on the Fold7, Gemma got 121 right in a blind review by another Claude agent, Tencent's Hy-MT2 1.8B 116 and Firefox's models 96; Gemma was twice as fast as Hy-MT2 (0.32 s against 0.64 s median) and is already installed with Standard (docs/BENCHMARKS.md, "Translation"). The exception is narrow: the LLM translates only while the user has the translator open, and suggestions and autocorrect stay without one. What would change the model: a fluent reviewer who disagrees, or a LiteRT-LM build of Hy-MT3. Firefox's models stay the option for phones without Gemma.

## 2026-12-23: Chinese dictation is an extra download, not part of Standard
The owner agreed. Parakeet doesn't know Chinese, and Gemma got 16% of the characters wrong where Fun-ASR-Nano got 2.5%. It costs 1.26 GB and is only for the translator, so whoever wants it adds it on the Voice Dictation page. The list has it under `languages`, beside the bundles, so older apps can still read the list, and it has a role of its own once installed, so it can't end up transcribing English. It loads in place of Parakeet, never next to it, to leave memory for Gemma. What would change it: a small model that knows all the translator's languages, or one that shows text while speaking.

## 2026-12-24: Typing accuracy: without a neural model first, with one if it takes that
The owner: "Let's see how far we can go without the neural network. Ultimately, I think we can do better than Gboard and FUTO, and if that requires neural models, no problem. We can still keep it offline and private." So a small model that ranks words may join the typing path later, on the phone, with nothing stored or sent, once measurements show that it closes a gap the engine can't (docs/phases/phase-9.md, task 7). Until then "no LLM in the typing/suggestion path" stands as written, and a chat model writing the user's text stays out either way.

## 2026-12-24: Autocorrect goes by where the taps landed
Built on the owner's go. Upstream decides with one threshold on the suggestion's score, which left words with two slips alone ("pivj" for "pick") although the right word was ranked first; a lower threshold fixes those but changes twice as many words that were typed as meant, mostly names. Where the taps landed tells the two apart: slips land near the border of the key meant, a word typed with care lands on its own keys. So the threshold now falls to nothing when the taps fit the correction and rises above the usual when they don't (`TapFit`). The plain lower threshold fixed three more words of the owner's recording, and was not taken because of the false corrections. Numbers: docs/phases/phase-9.md.

## 2026-12-24: A real word may be changed into a far more likely one
Built on the owner's go. Upstream never changes a word the dictionary knows, so "cab" typed for "can" stayed; with the owner's touch spread that is 1.4% of all words. Now such a word is changed when the taps fit the other word and it is far more likely after the word before (`RealWords`). Of the rules tried, the one with the fewest wrong changes was taken: it fixes a little under half of these words and changes about 1 in 5,000 words that were typed as meant, where a bolder one fixed more than half and changed four times as many. A word that was right and gets changed is the mistake people remember. Words the user added to the personal dictionary are never changed. Numbers: docs/phases/phase-9.md.

## 2026-12-24: The dictionary keeps up to 300 next-word pairs for each word, not 10
Found while working on real words typed for other real words: with 10 pairs for each word, common pairs such as "go home" were missing, so the word before could rarely tell two words apart. 300 costs 1.9 MB and gives more keystrokes saved (about 2.7 points), more typos fixed and no more wrong changes; beyond that, and with pairs seen only twice, nothing more comes. Changing a word after the next one is typed was measured as well and not built: it gains little and rewrites text already entered. Numbers: docs/phases/phase-9.md.

## 2026-12-24: A correction taken back is not made again
Built on the owner's go. Upstream forgot the corrected word on an undo and learned nothing about the word put back. Now that word is kept (`KeptWords`) and never changed again, until the user picks another suggestion for it. One undo is enough: asking for two would mean correcting a name twice. Kept words are learned words in every respect: not from fields without learning, in the app's files, exported, imported and deleted with the rest. A list of its own rather than the typing history, because the history also holds words that were only typed, typos among them, and counts them before it trusts them.

## 2026-12-24: A space that landed on the letter above the spacebar
Built on the owner's go. The spacebar is not made taller: in the owner's taps as many real letters as spaces land in the gap above it. The word itself decides instead (`SpaceSlips`): it isn't one, the letter over the spacebar was tapped at its bottom edge, and two words are left. Numbers: docs/phases/phase-9.md.

## 2026-12-24: A shorter hold for the mic key
The owner's request after daily use; the first decision named the hold feeling slow as what would change it. Opening voice mode takes 0.3 s instead of 0.5, closing 0.42 s instead of 0.68. The circle speeds up all the way instead of slowing down, so its stop is felt. Closing keeps a moment for taps, which are common there and stop or start listening: letting go within 0.36 s is a tap, as before. What would change it: voice mode opening by accident, or closing on a slow tap.

## 2026-12-24: Push to Talk, as an option
The owner's request. Off by default; voice mode as decided on 2026-12-22 stays the default. With it on, the mic key is held while talking. Letting go ends the dictation, the bar stays while the text is made and cleaned, and voice mode then closes by itself. The 0.3 s hold before it listens stays, against accidental starts, and a plain tap still says "Hold to talk". Pressing the key again while the last text is being finished listens again without a second hold. Sliding off the key counts as letting go. Typing with the other hand ends it as always. Screen readers keep the double tap. What would change it: the first word being cut off by the 0.3 s.

## 2026-12-24: Push to Talk is the default
The owner's choice after using it. It replaces voice mode as the default of 2026-12-22; voice mode stays, with the switch off. Anyone who never touched the switch changes over with the update. Setup, the Dictation card and the privacy page describe letting go. With a screen reader on, the bar keeps voice mode's words and taps whatever the switch says. `docs/TESTERS.md` changes with the next release, as 0.2.0 has it off.

## 2026-12-24: The translator's X clears first, then closes
The owner's request. With a text in the box, the X empties it and turns red; pressed while red, it closes the translator; a new text turns it grey again. With an empty box, as right after opening or Insert, one press closes, as there is nothing to clear. The translate button on the bar still closes at once. `docs/TESTERS.md` changes with the next release.

## 2026-12-24: Contact names removed, for Google Play
Google Play allows broad contacts access only for core functionality from 2027-01-27 (docs/PLAY.md), and suggesting names is hard to call a keyboard's core. The owner's choice: the `READ_CONTACTS` permission, the Contact Names setting and its privacy text are gone, in both flavors. This replaces the decision of 2026-12-21. The keyboard never opens a contacts dictionary, whatever an older install saved, and deletes a names file left from before. A way back that needs no permission, not built: the user exports their contacts as a .vcf file and imports it, or picks people in Android's contact picker; the names go into Names & Terms or the personal dictionary. Names typed by hand are learned as before.

## 2026-12-24: Another model is offered, never fetched by itself
When a model fails its self-test on a phone and the list has another for the same role, the app used to download it by itself over Wi-Fi. Google Play wants the user asked before a download, with its size. Now the Voice Dictation page says which model doesn't work, shows the size and the free space, and has a Download Another Model button; the mobile data switch applies as for other downloads. Nothing downloads unless the user presses a button.

## 2026-12-24: Report a Problem opens GitHub
The owner's choice, and the answer to Google Play's rule that apps with AI-made content let users report it. Home has Report a Problem near the bottom, and the layout editor has a button in the keyboard's bottom right corner. The page shows the one line that is filled in (version, Android version, phone model) and opens GitHub's new-issue page in the browser; the app itself sends nothing, and nothing typed or dictated is in it. The address is `report_issues_url` in `:settings`: the public repository `stadsport/futhok`, made 2026-12-24 for reports, with a readme. Its readme and the draft privacy page are kept in `the repository root `.

## 2026-12-24: The dictionary is built without wordfreq
wordfreq's data is CC BY-SA 4.0. The shipped dictionary never had its frequencies, but about 17,000 of its 151,000 words were in only because wordfreq vouched for them. Whether that makes the dictionary share-alike too depends on what counts as a substantial part of a database, which Creative Commons says has no clear rule. With the source about to be opened, the owner chose to remove the question: words now come from Leipzig (CC BY 4.0), the old Android dictionary (Apache 2.0) and a short list written by hand (`tools/dict/chat_words.txt`). To make up for the words lost, Leipzig needs to have seen a new word 10 times, not 20. Every measurement is level (docs/DICTIONARY.md). Releases 0.1.0 to 0.2.1 and the dictionaries in the history used wordfreq, and `THIRD_PARTY.md` still credits it for those. Not legal advice.

## 2026-12-25: The mic key: tap, hold, or held while speaking, the same in every place
The owner's request. A mic key put among the keys of the keyboard opened voice mode with a tap, whatever Push to Talk said, and a tester liked that. So the Push to Talk switch became a choice of three under Dictation, as a button group: Tap to Activate, Hold to Activate (Push to Talk off, as before) and Hold while Speaking (Push to Talk on, as before; still the default). Whoever had touched the switch keeps what it said until they choose (`Dictation.micKey`). In voice mode opened by a tap or a hold, a tap stops and starts listening and a hold closes it. The key does the same in the bar and among the keys: the keyboard hands that key's whole touch to the bar's own code (`MainKeyboardView.FlowMicKey`, `VoiceBar.keyDown`), so there is one behaviour to keep. A screen reader keeps its double tap in both places. A mic key pressed while other fingers are already down is typed along with them and opens voice mode only with Tap to Activate. What would change it: accidental starts with Tap to Activate in the bar, next to the suggestions.

## 2026-12-25: Setup shows as well as tells, and asks for the colours and the mic key
The owner's request: pictures that are "fun, clear, professional" with "tight animations", a page to pick between the three ways the mic key works, the colours early, and one to three pages near the end on what is special. Setup stays one page per step that works itself out from the phone (`SetupSteps`); the new pages need nothing from the phone, so each is the user's turn until it is left with Next, which is remembered (the colours and the mic key in the settings, the tour only while setup is open). The colours come first, before Futhok is even turned on, because they need nothing and make the rest of setup the user's own. The mic key is asked only once the microphone is allowed, and not with a screen reader, where a double tap is the only way. The pictures are drawn in code (`SetupArt.kt`) from the theme's colours, not shipped as files: they follow the theme, cost nothing in size, and can be held still. They never run on the keyboard itself, whose rule stays that nothing moves unasked. Would change it: testers skipping the tour, or finding ten steps too many; then the tour goes to Home.

## 2026-12-25: Phase 11, smarter dictation
The owner found the cleanup inconsistent (sometimes not run, sometimes a second copy of the text) and approved docs/phases/phase-11.md with its recommendations: the cleanup model stays loaded for 10 minutes instead of 2; a cleanup that comes late is used instead of dropped; the bar says when a dictation was kept as said and offers to try again; code tidies what the model could not; style by kind of app (chat, email, other), worked out without reading the field; the model may read earlier dictations in the same field but never typed text; shortcuts that are said; lists and paragraphs on request. Tone rewrites stay out completely, in this phase and later: beyond what the owner wants the keyboard to do. Contacts' names were proposed by mistake and withdrawn, as the app gave up that permission on 2026-12-24. Real misses become test cases only when the owner writes them down; the app never saves a dictation.

## 2026-12-25: Phase 11, what the owner's first dictations changed
The owner dictated 24 times in Telegram and Messages and said what went wrong (docs/phases/phase-11.md, task 1), and agreed to fix the drift guard and the cold model before the second copy. Decided while fixing:
- **A command may have an "um" or a "please" around it, and a few more wordings**, because "Delete that" and "delete all of that" were written as text. It is still fixed rules and never the model, and any other word still makes it text.
- **The field is asked before a cursor report ends or forgets a dictation.** Apps report late and twice; what the field holds before the cursor is the truth.
- **Ten warm minutes, given up early when memory is short:** an idle model checks every 30 s and frees itself when Android calls memory low or less than twice its low mark is free. The memory risk of the longer time on smaller phones is why.
- **The raw text is let go at 3 s and the voice process works on to 10 s.** Three seconds is how long the owner chose to wait (Phase 4); a clean text after that replaces the raw one only while the field still ends with it and nothing was done since.
- **"New line" and "new paragraph" are carried out by code after the model,** also at the very end and start of a dictation. The model left the words in for the owner; a sentence that is only "New line." is taken to be the command.

## 2026-12-25: Lists, punctuation said aloud and "all caps" are fixed rules, and the prompt stays v4
The owner asked for them (docs/phases/phase-11.md, "What the owner wants dictation to do"). On the Fold7 the cleanup model passed 23 of 53 test sentences on its own: no list, no "all caps", 5 of 14 spoken marks, and once the whole sentence in bold capitals. A longer prompt that asked for them (v5) made it write on to its length limit on the first list. So, as with digits and "new line", code does what can be told by rule and the model does the rest: `SpokenMarks` and `SpokenCaps` before the model, `SpokenLists` after it, and the drift guard lets the commands' words go and refuses capitals nobody asked for. With the rules 60 of 60 pass and the 168 earlier cases score as before (docs/BENCHMARKS.md).

Choices made on the way: a numbered list is "1. " and a bulleted one "• " at the start of a line, plain text that reads the same in any app; items of four words or fewer get no full stop; "period" and "colon" are only marks when there is a sign that marks are being dictated, because they are words more often than "comma" or "question mark" are. What would change it: the owner's spoken passes, if the speech model writes these commands in a way the rules don't expect, or a cleanup model that does them reliably.

## 2026-12-25: The source goes into the public repository as one commit
The owner's choice, over publishing the private repository's history. The history has dictionaries built with share-alike data (see "The dictionary is built without wordfreq"), and one commit keeps the code, the reports and the privacy policy in one place. What it costs: nobody outside can see how a file came to be, so the documents carry the reasons, and every changed AOSP file says that it was changed, as its licence asks.

AOSP's English dictionary (`main_en.dict`) was taken out of `third_party/latinime`. LatinIME's notice calls the bundled dictionaries "© Lexiteria LLC. Used by permission", which may not reach further than AOSP. The app never shipped the file, but Futhok's own dictionary still takes about 1,345 possibly-offensive marks, 46 not-a-word marks and some rare spellings from it. If that is ever in doubt, those can be replaced from the public list and by hand.

## 2026-12-26: Autocorrect can be turned on where an app asks for none
Browsers ask for no suggestions in the address bar, though people search there, and Google asks the same in AI Mode, where they write whole sentences. That is a request, which the keyboard decides on. In such fields the bar now has a button, "Autocorrect off", that turns on suggestions and autocorrect together. The choice is kept for that app and kind of field (`FieldCorrection`): Chrome's address bar is one kind, and all the boxes on web pages in Chrome another. While it is on, the button shows only while the field is empty, so it is never in the way of the words.
- **Addresses are left alone.** In a web address field a word is corrected only if it starts after a space or at the start, and a space or one of `, ; ! ? " )` follows. So "reddir.com" and "example.org/tehh" stay, and so does the last word before a full stop, as that could be the start of an address.
- **Nothing is learned there**, neither words nor taps nor corrections taken back: half an address is no word.
- **Never for passwords,** nor in fields that hold only an email address, nor in Futhok's own. Terminals often call their input a visible password, so they have no button either.
- **Not by itself:** some apps have a good reason to ask, such as fields for user names or codes, so it stays off until turned on.
