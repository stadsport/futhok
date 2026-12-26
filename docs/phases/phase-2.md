# Phase 2: model download and management

**Status: done (2026-12-21). Approved by the owner on 2026-12-21, with the recommendations below.** Scope and exit criteria come from `docs/PLAN.md`: signed manifest, resumable downloads, SHA-256 checks, the Fold7 bundle, chip detection, backend self-test and fallback, a storage screen, delete and re-download. No dictation yet; that is Phase 3.

**Exit:** models install and update cleanly on the Fold7, and the app works in airplane mode afterwards.

Each task starts only when the owner says so, on its own `phase-2/...` branch, in small commits. By the owner's choice (2026-12-21) this phase overlaps Phase 1's daily-driver trial: typing problems found in the trial come first, and only builds that pass `./gradlew check` go on the phone.

## What gets installed

| Files | Role | Size | Runs on |
| --- | --- | --- | --- |
| Parakeet TDT 0.6B v3 (int8) and its tokenizer | Speech-to-text | 0.62 GB | CPU |
| Gemma 4 E2B | Cleanup | 2.48 GB | GPU, or CPU with the same file |
| **Default bundle** | | **3.10 GB** | |
| Phonon-2.5 English (int8; 5, 10 and 15 s windows) | Speech-to-text fallback | 0.93 GB | CPU |

The exact files, revisions and SHA-256 hashes are already pinned in `tools/bench/models.json`. All three models allow redistribution (Apache 2.0 and CC BY 4.0, with attribution). No NPU build is included: Phase 0 found none that helps on the Fold7. Silero VAD (about 2 MB) is chosen and added in Phase 3.

## Decisions for the owner

1. **The speech fallback.** Recommended: download Phonon only if Parakeet fails its self-test during setup. Keeping it installed always would cover a failure after a later Android update without a connection, but costs 0.93 GB for a model that will probably never run. With the recommendation, a later failure turns voice off with a clear message until the phone is online; typing is unaffected.
2. **Where model files come from.** Recommended: straight from the official Hugging Face repositories, at pinned revisions. It costs nothing and needs no server; Hugging Face sees the phone's IP address and which file is fetched, as with any download. Hosting them ourselves can wait for the public beta.
3. **Where the manifest comes from.** Recommended: ship the first signed manifest inside the app, and build and test updates against a server on this computer. The GitHub repository is private, so the app can't read a manifest from it. A public address is needed before the beta, not before.
4. **The signing key.** The owner makes it with the script from task 2 and keeps the private half, with a backup, outside the repository. Losing it means a new app release before models can be updated again. Claude never needs to see it.

## Tasks

### 1. `:models` and the network boundary
- **Status: done (2026-12-21).** The module exists and is the only source of `INTERNET`. Better than planned: the app's manifest denies the permission to every process but `:models`, so Android itself refuses connections from the keyboard. On the emulator a connection from the keyboard's process failed with `EPERM` and one from `:models` succeeded. On the Fold7 `tools/privacy/check-network.sh` shows the keyboard's process without internet access. The build check rejects any other source of the permission. Nothing downloads yet.
- The `:models` module: the only one with network code and the source of the `INTERNET` permission.
- Its download code runs in its own `:models` process, so the keyboard's process never opens a connection.
- Change `checkMergedManifest` to accept `INTERNET` only when it comes from `:models`, and still fail when a library or another module adds it. LiteRT-LM's own copy is removed at its source.
- Correct the privacy page, which says FlowType "has no permission to use the internet", in the same commit, with its test (`AboutPagesTest`), `docs/GUARDRAILS.md` and the plan's public wording: your typing and voice never leave your phone.
- **Done when:** planted violations still fail the build, and a check on the phone shows no connections while typing.

### 2. Signed manifest
- **Status: done (2026-12-21).** The owner made the key and signed the first list. `docs/MODELS.md` has the format, rules and steps. Rehearsed with a throwaway key: what the script signs, the app's code accepts. The pinned sizes match the servers, and so do the hashes of all files but the tokenizer, whose server gives none.
- Format: a version number, bundles, and for each file its URL, size, SHA-256, role, backends, licence and attribution. A smallest-app-version field, no expiry date.
- Signature: ECDSA P-256, which every supported Android version can check without a library. The public key is in the app. An older manifest never replaces a newer one, and one with a bad signature is ignored.
- `tools/models/`: make a key pair, build a manifest from the pinned file list, sign and check it.
- **Done when:** tests reject a changed manifest, a wrong key, an older version, and any URL that isn't https.
- **Needs:** the owner's key.

### 3. Downloads
- **Status: done (2026-12-21).** The real default bundle (3.10 GB from Hugging Face) downloaded on the Fold7 over Wi-Fi in about 40 seconds without interruption, and hashing the files again on the phone matches the signed list. How it works and how to try it offline: `docs/MODELS.md`. Tests against a server on the computer cover resuming, a server that can't resume, a damaged unfinished file, a wrong hash, a wrong size, redirects, a silent server and too little space. On the emulator, with 100 MB of made-up files: pausing, cancelling, losing Wi-Fi (it waits rather than use mobile data), killing the process and restarting the phone each kept what was already downloaded. Not tested: Android 12 and 13, where a download runs in stretches of about 10 minutes.
- Resume after a lost connection, a restart or a killed process; check free space first (69 GB free on the Fold7 today); verify size and SHA-256 before a file is used; delete a file that fails.
- Wi-Fi only unless the owner allows mobile data. A progress notification with pause and cancel. Survives folding, screen off and leaving the app.
- Files go in the app's private, credential-encrypted storage, left out of backups.
- Sends nothing beyond a normal request: no identifiers, no cookies, a plain user agent. Redirects only to https.
- Android's own job service, in the `:models` process, and its own HTTP client. The plan's WorkManager would start in the keyboard's process, and OkHttp turned out not to be needed (`docs/DECISIONS.md`).
- **Done when:** tests against a local server cover resuming, a changed file, a wrong hash, a full disk, and losing Wi-Fi; then one real download completes on the Fold7.
- **Needs:** the owner's approval for the 3.1 GB download on the phone.

### 4. Install, update and delete
- A bundle becomes current in one step, only after all its files are verified; a killed update leaves the old one working. Files shared by two versions are not downloaded twice.
- Updates are offered, never installed silently. A failed update keeps the current models.
- The other processes only read: a small read-only interface tells them which files are current. Old files are removed only once nothing is using them.
- **Done when:** tests kill the process at each step and find either the old bundle or the new one, never a mix; an update runs on the Fold7 from the test server.
- **Status: done (2026-12-21).** On the Fold7 the real bundle from task 3 was installed without downloading it again, and the separate test app ran an update from this computer, killed midway: version 1 stayed in use, then it continued and switched to version 3. Tests kill a real process at every step of an update and a delete. On the emulator, an update killed midway left version 2 in use, then continued and switched to version 3; an update downloads only the files that changed; deleting removes everything.

### 5. The engines in `:voice`
- The `:voice` module, in its own private process, with Parakeet and Gemma loading and running. The code is moved from `bench/` (`LiteRtStt`, `MelFrontEnd`, `Tokenizer`, `WindowMerge`, `LiteRtLmCleanup`), reviewed and tested, and `bench/` then uses the module's copy. No microphone code yet.
- LiteRT and LiteRT-LM enter the app; the deny-list and network checks cover them. Report the change in app size.
- **Done when:** `bench.py` gives the same accuracy as Phase 0 with the moved code, in both flavors, and the keyboard's memory use and start time are unchanged.
- **Status: done (2026-12-21).** Fold7, moved code against Phase 0: Parakeet 1.2% (clean) and 5.0% (owner's clips) word errors, the same; Phonon 2.4% and 5.8%, the same; Gemma passes 29 of 30 on the GPU and on the CPU, the same. Peak memory is the same once the caches exist (Parakeet 1.17 GB, Gemma on the GPU 0.76 GB); the first run after an install peaks higher (Parakeet 1.6 GB, Gemma on the CPU 2.2 GB) and Gemma's first load on the GPU takes 11 to 12 s. The app ran the installed models in its `:voice` process, which has no internet access.
- **Keyboard:** on the emulator its own memory (native and Java heap) is unchanged and starting is no slower; about 2 MB more of the app file is mapped, which Android can drop. No added permissions or start-up code. The debug APK grows by 30 MB (44 to 74 MB of contents), 23 MB of it LiteRT and LiteRT-LM's native libraries.
- **Flavors:** both contain the same engines and libraries; the models ran only in `full`. No NPU libraries in `full` yet, since no chosen model uses the NPU.
- **For tasks 6 and 7:** the caches take more storage than the download: 0.6 GB for Parakeet, and 0.8 GB more if Gemma falls back to the CPU. Android may delete them when space runs low, and the next load rebuilds them. Since task 6, deleting or replacing a model removes its caches too.

### 6. Self-test and fallback
- Detect the chip and memory. The Fold7 gets its bundle; other phones get the same generic files, or typing only under 8 GB.
- After an install, `:voice` transcribes a short bundled clip and cleans one fixed sentence, and compares the results with what is expected. The clip is public or synthetic speech, never a recording of the owner.
- Order: Parakeet on the CPU, then Phonon; Gemma on the GPU, then the CPU. A crash or hang counts as a failure: the attempt is noted before it starts, so a crash can't repeat forever.
- Remember what works per model, and test again after an Android or app update or a new model, all without a connection.
- **Done when:** forced failures (wrong output, crash, hang) each fall back correctly in tests, and the Fold7 passes on its first choices.
- **Status: done (2026-12-21).** On the Fold7 both models passed on their first choices (Parakeet on the CPU, Gemma on the GPU), by themselves after an app update, in about 10 seconds. On the emulator, forced crashes, a hang and wrong output each fell back, two crashes in a row included, and Phonon was downloaded in place of Parakeet. Tests cover the rules with processes that really die or hang.
- The clip is LibriSpeech 1221-135767-0005 (CC BY 4.0), 188 kB in the app.

### 7. The Voice models page
- A settings page in the Material Flow style: what the models are for, download size and free space, progress, what is installed and on which backend, update, delete, download again, run the self-test, and the mobile data switch.
- A setup card on Home that can be dismissed; typing never depends on it. Until Phase 3 it says plainly that dictation is not here yet.
- Say where files come from and what that server can see. Add the models and LiteRT to the licences page and `THIRD_PARTY.md`.
- **Done when:** the owner has installed, deleted and re-downloaded from the page on both screens.
- **Status: done (2026-12-21).** The owner checked the page on both Fold7 screens, deleted the models, downloaded them again (3.1 GB, about a minute), and paused and resumed from the notification. The same files kept their self-test results, so they were not tested again. Every state was tried on the emulator with made-up files: offer, download, pause, continue, cancel, a lost server, update, tests, a replaced speech model, delete, download again, landscape. This found and fixed a bug from task 6: after an update, a replacement that had worked before was not fetched again.

### 8. Exit check
- On the Fold7: a fresh install over Wi-Fi with one interruption, an update, a deletion, then a restart in airplane mode with the self-test and typing both working, and no connections seen outside `:models`.
- Record decisions and results; update the status in `CLAUDE.md`.
- **Status: all but the airplane-mode restart done (2026-12-21); the owner does that step later.**
  - **Fresh install with an interruption:** the owner's choice was not to uninstall FlowType, which would erase their learned words and settings. Deleting the models and downloading them again from the Voice models page, paused and resumed from the notification, counts instead (task 7: 3.1 GB in about a minute).
  - **Update:** the owner chose to count task 4's update on the Fold7, through the test app and the test server. The real app cannot fetch a newer list until there is a public address (before beta). An app update did start the self-test by itself, and both models passed (task 6).
  - **Deletion:** done from the page, with the models downloaded again afterwards (task 7).
  - **Connections:** `check-network.sh` passes: only `:models` may use the internet. Of all the phone's open sockets, FlowType had one, in `:models`: a finished download's connection to a Hugging Face file server, which the server had closed (`CLOSE_WAIT`) and Android's HTTP library still kept. The keyboard's process and `:voice` had none.
  - **Airplane-mode restart (done with Phase 3's exit check, 2026-12-21):** the owner restarted the phone in airplane mode with Wi-Fi off, typed, and dictated with the mic key, which shows only when a speech model has passed its self-test. Afterwards the self-test record still said both models work, and `check-network.sh` passed.

## Order
1 and 2 first; 3 needs both, and 4 needs 3. Task 5 is independent and can run at any time. 6 needs 4 and 5; 7 needs 4 and 6; 8 comes last.

## Risks
- **The app under trial has the `INTERNET` permission since task 1.** Android blocks it in the keyboard's process; the build checks and `check-network.sh` keep it that way.
- **GPU start-up:** Gemma's first load took about 12 s on the Fold7 while it built its GPU programs (3.4 s afterwards). The self-test does this first load, so it needs a progress message and a generous time limit.
- **Storage:** an update may need room for the old and new cleanup models together, about 5 GB.

## Moved to later phases
Phase 0's notes assigned some work to "Phase 2" that the roadmap puts later:
- Phase 3: showing the first partial text within 1 s in real streaming; scoring speech-to-text on more of the owner's recordings.
- Phase 4: sentence-by-sentence cleanup to get under 2 s; rejecting a cleanup that drifts from the transcript.
