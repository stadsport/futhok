# Phase 3: Voice MVP

**Status: done (2026-12-21). Approved by the owner on 2026-12-21, with the recommendations below.** Scope and exit criteria come from `docs/PLAN.md`: the voice service in its own process owns the microphone, voice activity detection and speech-to-text; the keyboard inserts the text; partial text shows while speaking. No cleanup yet; that is Phase 4.

**Exit:** dictate a paragraph in airplane mode and get accurate raw text into any app, on both Fold7 screens.

Each task starts only when the owner says so, on its own `phase-3/...` branch, in small commits. The daily-driver trial continues: typing problems come first, and only builds that pass `./gradlew check` go on the phone. Until the last task, the mic key is off unless turned on in Advanced (debug builds), so the trial build never shows a half-built feature.

## What already exists
- **Microphone in `:voice`:** Phase 0's spike (`spikes/mic`) recorded with another app in front, on both screens, while folding, after 13 minutes idle, and stopped when the phone locked. Its capture and lock checks get rewritten into `voice/`; the spike stays as it is.
- **Speech-to-text:** Parakeet runs in `:voice` on the CPU from the installed files, and has passed its self-test on the Fold7 (Phase 2). Today it transcribes a whole recording at once; it has to become streaming.
- **A voice key:** upstream's suggestion strip has one, hidden since Phase 1.
- **Field rules:** the keyboard already knows password and no-learning fields.

## Decisions for the owner
1. **Voice activity detection.** Recommended: Silero VAD v5 as a 1.3 MB LiteRT file (MIT), converted by a third party (`soniqo/Silero-VAD-v5-LiteRT` on Hugging Face). Before it is used, FlowType checks it against the official model on the same audio, frame by frame. If it differs, we convert the official model ourselves the same way. It ships inside the app, because it is tiny and useless without the speech model. Rejected: TEN VAD, whose licence forbids uses that compete with its maker; WebRTC's VAD, which is weaker and needs C code; a plain loudness check, which fails in noise.
2. **Starting and stopping.** Recommended: tap the mic key to start and tap again to stop. Pauses don't stop it, so you can think mid-sentence. It also stops by itself after 30 seconds without speech, when the keyboard closes, when the phone locks, or when you switch apps. Holding the key to talk can come later if you want it.
3. **Where the key goes.** Recommended: the right end of the suggestion strip, as in upstream LatinIME and Gboard. It changes no key layouts. It is hidden in password fields and when the models aren't installed or don't work. In that last case, tapping it once opens the Voice models page.
4. **Learning from dictation.** Recommended: no. Dictated words don't teach FlowType's dictionary in this phase, so no transcript ends up in storage in any form. Revisit with Phase 4.
5. **Only the mic key, or also Android's speech recognizer?** Recommended: only the mic key for now (an open question in `docs/PLAN.md`). Offering FlowType's voice to other apps and keyboards is a separate project with its own privacy questions.

## Tasks

### 1. Voice session in `:voice`
- A bound service in `:voice` that the keyboard starts and stops: start, stop and cancel go in; sound level, partial text, final text, state and errors come out. Only text and numbers cross processes; audio never does.
- Capture from the spike, rewritten: 16 kHz mono in memory only, stopped on lock or sleep, on unbinding, and if Android silences the microphone for more than 2 seconds.
- Loads the speech model on the first tap and keeps it warm for 2 minutes after the last session, then frees the memory. It uses the backend the self-test chose.
- **Status: done (2026-12-21).** On the Fold7, the public self-test recording played through a session in real time came back word for word, 1.0 s after the clip ended with the model cold and 0.7 s warm (whole-clip decoding; streaming is task 3). Ending `:voice` mid-session gave the client `PROCESS_DIED` at once, and the next session worked. Cancelling reported nothing. Files written during the run: only the self-test's record and Gemma's GPU caches (the install had just started the self-test) and Android's own `ActivityThread.IDS.xml`; nothing from the sessions. `:voice-client` holds the messages and the keyboard's client (`VoiceClient`); `:voice` has `VoiceSessionService` and `VoiceSession`. Unit tests play the self-test clip through a session and cover stopping, cancelling, locking, a microphone taken away for over 2 s, the 10-minute limit, missing models, a failing model or microphone, keeping the model warm and unloading it, and dropping replies from an older session. On the emulator: no permission and no models are reported at once. The debug screen `DictationCheckActivity` drives a session with the microphone or a clip.
- **Done when:** tests drive a session with a recorded clip instead of the microphone and get the right text back; killing `:voice` mid-session gives the keyboard an error and keeps the text so far; nothing is written to disk (a test checks the app's files before and after).

### 2. Voice activity detection
- Silero VAD on LiteRT, per decision 1, with its licence in `THIRD_PARTY.md` and the licences page.
- Used to skip silence (less work, fewer made-up words), to tell when a sentence ends, and for the 30-second stop.
- **Status: done (2026-12-21).** The third-party LiteRT file did not match the official model, so the official weights run in Kotlin (docs/VAD.md, docs/DECISIONS.md). They match the official model to 1.6e-6 on all 60 benchmark clips and the self-test clip, with no frame decided differently. Silence, pink noise and mains hum give no text, without running the speech model. Sessions stop after 30 s without speech, and long silences are left out: Parakeet's word error rate went from 3.6% to 3.3% (yours 5.0% to 3.9%, the public sets unchanged). On the Fold7, the self-test clip with 4 s of silence before and 3 s after came back word for word 0.8 s after it ended, and 4 s of silence gave no text at once.
- **Done when:** on the public clips and the owner's recordings, it finds speech where a person would, compared frame by frame with the official model; silence-only and noise-only clips produce no text.

### 3. Streaming speech-to-text
- Parakeet decodes as audio arrives: a padded window as soon as there is speech, then a new 5 s window every 2.5 s, merged as today (`WindowMerge`). Partial text is re-sent as it improves; the final text follows the end of speech or the stop tap.
- **Status: done (2026-12-21); the owner accepted the speeds below, which partly miss the targets.** `StreamDecoder` decodes the speech kept so far in the same 5 s windows as whole-clip decoding, on its own thread, about every 0.5 s of new speech, and remembers each window with a fingerprint of its audio; the final pass decodes only the windows whose audio changed. Played in real time through sessions on the Fold7 (Parakeet, CPU, `stream=realtime`, all 60 clips): every final text is word for word the whole-clip text, so word error rates are unchanged (3.3%; 1.2% clean, 3.9% `mine`). Every clip showed partial text. First partial text 0.58 s median after speech starts, 1.08 s at the 90th percentile (target 1 s). With the stop right at the clip's end, the final text came 0.52 s median after the stop and 0.83 s after the end of speech (target 0.5 s), because the last window must be decoded after the stop (about 0.4 s on the CPU). With the stop 1 s later, the last window is already decoded: 0.05 s median after the stop. Tables: `bench/results/20261221-151640-*`, `-152353-*`, `-153009-*`. Faster windows, tried at the owner's request (whole clips, clean and `mine`): the GPU takes 431 ms per window against 386 ms on the CPU, with 1.6% instead of 1.2% on clean clips and an 11.7 s load, so it does not help; 6 CPU threads instead of 4 take 347 ms (10% faster, same text), too little to change the default for.
- **Done when:** the bench app replays clips in real time through the streaming path, and on the Fold7 the first partial text appears within 1 s of speech starting (Phase 0's open target), the final text within 0.5 s of speech ending, and word error rates match whole-clip decoding on the public clips and the owner's recordings (Parakeet: 1.2% clean, 5.0% `mine`).

### 4. Mic key and permission
- The suggestion strip's voice key, per decision 3, in Material Flow style, with recording and busy states.
- The microphone permission is asked for from FlowType's settings, never by the keyboard. The first tap without permission opens that screen; the Voice models page gets a short "Dictation" section with the permission and an on/off switch.
- No voice in password fields, and in fields whose app asks for no voice input (`nm=` / `noMicrophoneKey`, upstream's private IME options). The keyboard shows a clear recording indicator, as Android does.
- **Status: done (2026-12-21); on the Fold7 the owner turned the key on, allowed the microphone from the first tap, and dictated: it worked well.** The key is upstream's suggestion-strip voice key, now starting FlowType's dictation (`ime/.../Dictation.java`); upstream's switch to the system's voice keyboard and its keyboard-row mic are gone. It shows only with "Mic key (being built)" on in Advanced (debug builds), the Dictation switch on, a speech model that passed its self-test (`SpeechReadiness` in `:models`, loaded by name), and a field upstream allows a mic in: not password, email or web address fields, other field types, or apps that ask for none (`nm`, `noMicrophoneKey`). Listening: a filled accent circle that grows with the voice; starting and transcribing: a faint one. A tap without the permission opens the Voice models page, which asks at once; after a second refusal it offers Android's app settings. For now the final text is typed in as plain text; composing text, spacing and capitals are task 5. On the emulator: the key showed in a text field, the first tap opened the permission question, and after allowing it a tap started a session with Android's microphone indicator on (the test app's fake models then failed to load, as they should).
- **Done when:** the key appears only where it should (unit tests over field types and model states), and the permission flow works on the Fold7 from a first tap with no permission.

### 5. Text into the field
- Partial text shows as composing (underlined) text; the final text is committed in its place. Spacing and capitals fit what is around the cursor: no double spaces, a capital after a full stop, none mid-sentence if the field already has text.
- Typing or tapping elsewhere while dictating stops the session and keeps what was said. Folding or unfolding keeps recording, as long as the phone doesn't lock. If `:voice` dies, the text so far stays and the key shows an error.
- **Status: done (2026-12-21).** The owner ran the app checklist on the Fold7 with no problems in any app. Folding or unfolding closed the keyboard and dictation had to be started again with the mic key; the owner accepts that limit. Afterwards, at the owner's choice, closing the keyboard (folding included) ends dictation at once instead of listening for up to 15 s. `ime/.../DictationText.java` fits the text (unit tests: spacing, capitals, brackets and quotes, text after the cursor); `Dictation.java` shows partial text as composing text and commits the final text in its place, and handles typing, cursor moves, the keyboard closing (decisions log, "Dictated text"), the screen going off and `:voice` dying (unit tests with a fake field, session and clock). A letter typed straight after dictated text gets a space first, as after a picked suggestion. On the Fold7's cover screen, with the public test clip fed to the mic key from the debug Dictation check screen: text at the end of "We ate." and inside "We ate and left." came out right; typing a letter mid-dictation kept the text so far and put a space before the letter; tapping elsewhere in the field kept the text and ended the session; ending `:voice` kept the text and showed the key's red ring.
- **Done when:** unit tests cover spacing and capitals around the cursor; it works on Phase 1's app checklist (messages, Chrome, a WebView, a Compose field, email, search bars) on both screens, and while folding.

### 6. Privacy and resources
- `check-network.sh` during dictation: no connections from the keyboard or `:voice`.
- Memory of the keyboard's process unchanged; `:voice` measured while dictating and after the 2-minute unload. Battery and heat for a 10-minute session, as in Phase 0.
- The Data & privacy page gets a Voice section (audio only in memory, nothing sent or saved, nothing learned), with `AboutPagesTest` checks for each claim.
- **Done when:** the numbers are recorded in `docs/BENCHMARKS.md` and each privacy claim has a test.
- **Status: done (2026-12-21).** Numbers in `docs/BENCHMARKS.md` ("Dictation in the keyboard"): no internet socket during dictation (`check-network.sh` now counts them); the keyboard's memory unchanged; `:voice` about 914 MB while dictating and, after a fix (the keyboard lets the voice process go when it closes; the service stops itself once its model is freed), 190 MB after the unload instead of 246 MB, with nothing keeping the process; a 10-minute session took 163 mAh (about 3.7%), the battery stayed at 34 °C and thermal status 1. The Data & privacy page has a Voice section, each claim checked by `AboutPagesTest.voiceClaimsHold`.

### 7. More of the owner's recordings
- 20 to 40 more dictation-style recordings on the Fold7 (both screens, quiet and noisy, natural pauses), recorded with the bench app and kept only in the Git-ignored `eval-local/`.
- Scored through the streaming path. Phase 0 chose Parakeet on 20 recordings; this checks that choice.
- **Done when:** word error rates are reported, and anything worse than Phonon is raised with the owner.
- **Status: done (2026-12-21); the problem it found is fixed.** 30 new recordings (`mine-2`: 12 quiet, 6 long with natural pauses, 5 fast, 7 noisy, on both screens; 3.1 minutes). Played in real time through sessions on the Fold7, CPU:

  | | `mine` (Phase 0's 20) | `mine-2` (new 30) |
  | --- | --- | --- |
  | Parakeet, live dictation path | 3.9% | 9.1% |
  | Phonon, same path | 8.9% | 5.6% |
  | Parakeet, whole clips | 5.0% (Phase 0) | 5.1% |
  | Parakeet, whole clips with pause trimming (`vad=trim`) | | 9.1% |

  Parakeet itself still beats Phonon (Phonon's misses include "my flight lands at 9", cut short, and "see you soon" as "season"). The gap on `mine-2` comes from pause trimming: on 5 of the 6 long recordings with pauses, trimming made Parakeet drop a whole phrase (up to 12 words) or repeat one, though it removed under 1.5 s of silence; whole clips lose nothing. Phonon does not stream partial text in these runs. The rest are scoring quirks ("Dr.", "$123.50", "4B") and a few real misses ("Kubernetes" as "Cooper Needs"). Tables: `bench/results/20261221-194924-*`, `-195600-*`, `-200134-*`, `-200349-*`.
- **Fix (same day, at the owner's request):** with the bench's `windows=dump`, each window's words and times showed the cause. A window sometimes skips a phrase it heard, mostly when trimming has shortened a pause, and the join gave each window a fixed half of every overlap, so the neighbour's copy of that phrase was thrown away. `WindowMerge` now moves a seam to the edge of such a gap (over 1 s with no words where the neighbour heard at least two) and drops a window whose seams cross. On the recorded windows, every changed clip improved and none of the other 60 test clips changed. Played live on the Fold7 again: `mine-2` 9.1% → 4.9%, `mine` 3.9% (unchanged), all 50 clips 7.5% → 4.6%; Parakeet is again ahead of Phonon (5.6% `mine-2`, 8.9% `mine`), with speed and memory unchanged. Table: `bench/results/20261221-201821-*`.

### 8. Exit check
- On the Fold7, in airplane mode: dictate a paragraph into a messaging app, Chrome and an email app, on both screens, with one fold mid-sentence. Accurate raw text in each; no connections seen.
- Turn the mic key on in the build the owner types on; record decisions and results; update the status in `CLAUDE.md`.
- **Status: done (2026-12-21).** The mic key is on by default: the debug-only "Mic key (being built)" switch is gone, and the Dictation switch on the Voice models page still turns it off. On the Fold7, in airplane mode with Wi-Fi off, the owner dictated a paragraph into a messaging app, Chrome and an email app, on both screens, with a fold mid-sentence: everything worked. The owner also restarted the phone in airplane mode; the first dictation after the restart took longer than usual to start, which the owner put down to the phone finishing its boot. The timeline agrees: the voice process started 24 s after the screen came on, with the phone's load average at about 17, and the speech model has to be read from storage again after a restart. Afterwards `check-network.sh` passed: no internet for the keyboard or `:voice`, and no internet sockets for the app.

## Order
1 and 2 first; they are independent. 3 needs both. 4 can start any time. 5 needs 3 and 4; 6 needs 5. 7 needs only 3 and can overlap 4 to 6. 8 comes last.

## Risks
- **Memory:** the keyboard, `:voice` with Parakeet (about 1.2 GB), and the app being dictated into all at once. Phase 0 saw nothing killed with Parakeet and Gemma together; task 6 re-checks with the real flow.
- **Parakeet's 5 s windows** need care at the start and end of speech: Phase 0 found windows that decoded to nothing until moved earlier. The streaming path must keep that fix.
- **Apps that handle composing text badly** (some WebViews and chat apps): the fallback is committing only the final text and showing partials in the strip instead.
- **The third-party VAD conversion** could differ from the original; task 2 checks it, and converting it ourselves is the fallback.

## Moved to later phases
- Phase 4: cleanup with Gemma, raw/clean toggle and undo, editing commands, custom vocabulary, sentence-by-sentence cleanup to reach 2 s.
- Phase 5: other phones, and the decision about offering voice to other apps.
- Phase 2's airplane-mode restart stays the owner's step; Phase 3's exit check repeats airplane mode anyway.
