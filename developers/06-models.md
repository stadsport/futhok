# 06 Models

This page explains the `:models` module: the signed list of model files, how a download runs and resumes, how every file is verified, how the installed models are switched in one step, and how the self-test picks a backend or rules one out. It ends with how the owner publishes a new list, and what a fork must do instead. Read [01 Concepts](01-concepts.md) first for the three processes, and [05 Voice](05-voice.md) for what the models are used for.

## Overview

`:models` is the only module that may contain network code, and its components run only in the `:models` process, the only process Android lets use the internet (docs/DECISIONS.md, 2026-12-20 "One app, network code only in the downloader" and 2026-12-21 "Android blocks the internet in every process but `:models`"). [08 Privacy](08-privacy.md) has how the build enforces that.

The module does four things:

1. **Reads the list.** A JSON file, `manifest.json`, says which files exist, how large they are and what their SHA-256 hashes must be. It ships in the app and is signed. Nothing in it is read until the signature holds.
2. **Downloads** the files the user asked for, as an Android job in `:models`, and checks each one.
3. **Installs** them by replacing one small record file, so other processes see the old models or the new, never a mix.
4. **Tests** them on this phone (the self-test), so the app knows which models work and on which backend.

Other processes never talk to `:models` directly. They read and write small files in the app's private storage and ask Android to run jobs. `:voice` reads the installed models through `VoiceModels.open()`; the keyboard asks `SpeechReadiness` by class name.

Model files are data. The app's own engines in `:voice` run them; nothing downloaded is ever executed as code.

## The list: files, models and bundles

[ModelManifest.kt](../models/src/main/kotlin/dev/flowtype/models/ModelManifest.kt) parses the list. Three kinds of entry, each keyed by an id:

- **A file** has an `https` address, a size and a SHA-256 hash. Nothing else: a file doesn't know what it is for.
- **A model** has a name, a role (`speech` or `cleanup`), the engine that runs it (the names in `VoiceEngines`, such as `parakeet` or `litert-lm`), its backends in the order to try them (`cpu`, `gpu`, `npu`), its licence and attribution, and its files: the names the engine expects, each mapped to a file id. Two models can share a file.
- **A bundle** is what a user downloads: its models, its fallbacks (models downloaded only when a model of the same role fails its self-test), and the least memory a phone needs for it (`minRamMb`).

A fourth group, `languages`, has a speech model for a language the bundle's own speech model doesn't know. Today that is Chinese (`zh`, Fun-ASR-Nano), only for dictating into the translator. Its model may not be in any bundle.

Bundle names follow a rule that `ModelManifest.bundleFor()` uses. `default` is Standard (speech and cleanup) and `lite` is speech only. A list may also have a bundle for one chip, named by Android's `Build.SOC_MODEL` in lower case (such as `sm8750`, or `sm8750-lite`); a phone with that chip gets it, any other phone gets `default` or `lite`. The list in the repository has the bundles `default` and `lite`, the language `zh`, and no chip bundle.

The parser is strict. It refuses a list over `MAX_BYTES`, a `format` other than `FORMAT`, an address that isn't plain https (no user name, no fragment), an id or file name that could be a path, a size out of range, a hash that isn't 64 hex digits, a model with no backends or files, a bundle naming an unknown model, and a language whose model is in a bundle. Fields it doesn't know are ignored, so a newer list can still be read by an older app; `format` changes only when that is no longer true. The full rules are in [docs/MODELS.md](../docs/MODELS.md), "The rules".

`version` is the list's own number: higher is newer, and an older list never replaces a newer one. `minAppVersion` is the smallest app version code that may use it; a list for a newer app waits for an app update. There is no expiry date, so an installed app works offline forever.

## The signature and the key

Three files in [models/src/main/assets/models/](../models/src/main/assets/models/) ship in the app:

| File | What it is |
| --- | --- |
| `manifest.json` | The list. Built by `tools/models/models.py`; never edit it by hand |
| `manifest.json.sig` | The signature of its exact bytes: ECDSA on P-256 with SHA-256, as `openssl dgst -sha256 -sign` writes it, in Base64 |
| `manifest-key.pem` | The public key the app checks with |

[SignedManifest.kt](../models/src/main/kotlin/dev/flowtype/models/SignedManifest.kt) checks the signature over the bytes before `ModelManifest.parse()` sees them; a list that fails is `BadManifest` and is never read. `ManifestChoice.consider()` then decides whether it replaces the current one (`Use`, `Keep`, `NeedsNewerApp` or `Rejected`).

[ModelLists.kt](../models/src/main/kotlin/dev/flowtype/models/ModelLists.kt) holds the two lists a phone can have: the one the app shipped, and the newest one fetched since, saved as its signature, an empty line and its bytes. Signatures are checked again on every read. `newest()` is what everything else uses.

The private key is the owner's alone. It never goes in the repository, and only the owner runs `keygen` and `sign` (AGENTS.md). Installed apps accept only the public key they shipped with, so a lost or leaked key means a new pair and a new app version ([docs/MODELS.md](../docs/MODELS.md), "The key"; [12 Maintenance](12-maintenance.md)).

## Where things are stored

[ModelStore.kt](../models/src/main/kotlin/dev/flowtype/models/ModelStore.kt) puts everything in the app's private storage, which Android encrypts and the app keeps out of backups. Paths are under the app's `files/` folder:

| Path | Written by | What |
| --- | --- | --- |
| `models/files/<sha256>` | `FileFetcher` | A finished, verified file, named by its hash |
| `models/files/<sha256>.part` | `FileFetcher` | An unfinished one |
| `models/installed.json` | `Installation` | Which models are in use: the one switch |
| `models/list` | `ModelLists` | The newest signed list fetched since the app was installed |
| `models/selftest.json` | `SelfTests` | The self-test results, and the attempt under way |
| `models/download/request.json` | `ModelDownloads` | What the user asked to download |
| `models/download/status.json` | `DownloadJob` | Progress and state, read by the settings each second |
| `models/download/check.json` | `UpdateJob` | How the last check for a newer list went |
| `models/use.lock`, `models/change.lock` | `Installation` | File locks that work across processes |

What the engines prepare from the files (weights in their runtime's form, GPU programs) goes in the app's cache folder `voice/` (`VoiceModels.CACHE_FOLDER`). `Installation.clean()` removes what belongs to files that are gone.

## A download, step by step

```mermaid
sequenceDiagram
    participant P as Settings (main process)
    participant D as ModelDownloads
    participant J as JobScheduler
    participant W as DownloadJob (:models)
    participant F as BundleFetcher / FileFetcher
    participant I as Installation
    P->>D: start(mobileData, size)
    D->>D: write request.json
    D->>J: schedule job, network required
    J->>W: onStartJob(network)
    W->>F: fetch the files not yet here
    F-->>W: progress, every file verified
    W->>I: install() replaces installed.json
    W->>I: clean() deletes files nobody needs
    W->>P: status.json DONE
    W->>W: SelfTest.afterInstall()
```

- **Asking.** [ModelDownloads.kt](../models/src/main/kotlin/dev/flowtype/models/ModelDownloads.kt) can be called from any process. `start()` chooses the bundle (an unfinished download, else the size installed, else `VoiceChoices.recommended()`), refuses one that needs more memory than the phone has, writes `request.json`, and schedules the job. Call it from a visible screen: Android lets an app start a long transfer only while the user is looking at it. Other calls: `pause()`, `cancel()`, `delete()`, `changeToLite()`, `addLanguage()`, `removeLanguage()`, `startReplacement()`, `checkForUpdate()`.
- **The job.** `ModelDownloads.schedule()` asks for a validated internet network, unmetered unless "Use mobile data" is on, and allows a VPN rather than going around it. On Android 14 and later it is a user-initiated transfer, which may run until done; before that, or when Android refuses one, it is an ordinary job that Android stops after about ten minutes and runs again later. It is persisted, so it survives a restart. docs/DECISIONS.md, "Model downloads: Android's job service and HTTP client, no WorkManager or OkHttp".
- **Running.** [DownloadJob.kt](../models/src/main/kotlin/dev/flowtype/models/DownloadJob.kt) calls `ModelsProcess.require()` first, then downloads on a thread. Every connection is opened on the exact `Network` Android chose (`network.openConnection`), so a job that waits for Wi-Fi can't slip onto mobile data. If Android moves the job to another fitting network, `onNetworkChanged` continues there. Progress goes to `status.json` and the notification ([DownloadNotification.kt](../models/src/main/kotlin/dev/flowtype/models/DownloadNotification.kt), whose Pause and Cancel buttons are `DownloadActions`) once a second.
- **The files.** [BundleFetcher.kt](../models/src/main/kotlin/dev/flowtype/models/BundleFetcher.kt) works out each file once, refuses to start unless `SPARE_SPACE` (1 GB) would stay free, and fetches them one after another. [FileFetcher.kt](../models/src/main/kotlin/dev/flowtype/models/FileFetcher.kt) fetches one.
- **The connection.** [Web.kt](../models/src/main/kotlin/dev/flowtype/models/Web.kt) is the app's only way to the internet. It follows redirects only to https addresses, sends no cookies, sets the user agent to "Futhok" (Java's own would name the phone's model), asks for no compression, and gives up on a server silent for 20 s. The app trusts only Android's own certificate authorities (`app/src/main/res/xml/network_security.xml`). [UpdateJob.kt](../models/src/main/kotlin/dev/flowtype/models/UpdateJob.kt) uses the same `Web` to fetch a newer list.
- **The end.** A network problem or a busy server leaves the job `WAITING` and Android runs it again; a bad file, a server that offers a different file, no space or no usable list end it as `FAILED` (`Problem.passing`). A finished download installs, cleans up and starts the self-test.

A process that dies mid-download leaves the job for Android to restart, usually at the next network change. A visible Futhok models screen calls `resumeIfDropped()`, which schedules it again if it is missing or `status.json` has been silent for 25 s.

## Resuming and verifying

`FileFetcher` names a file by its hash and keeps `.part` on it until it is checked. A file without `.part` has always had its size and hash checked.

To continue a `.part` file, it first hashes what is there, then asks for the rest with an HTTP `Range` request. A server that answers with the whole file starts it over; one whose `Content-Range` doesn't match, or that sends more than the list's size, is a `SERVER` problem. When the size is reached, the hash must equal the list's. If it doesn't and part of the file came from an earlier run (a crash can leave a damaged end), the file is downloaded once more from the start; if that is wrong too, it is deleted and the download fails with `BAD_FILE`. A finished file whose size changed since is deleted and fetched again.

## Installing: one switch

[Installation.kt](../models/src/main/kotlin/dev/flowtype/models/Installation.kt) keeps the installed bundle in `installed.json`. That record holds everything a reader needs (each model's id, role, engine, backends, and its files by the engine's names and their hashes), so it never depends on a later list. A missing file, or one of the wrong size, means "not installed".

- `install()` writes the record by `Installation.replace()`: a temporary file, synced, then renamed over the old one. A crash leaves the old record or the new, never part of one. A killed update leaves the old bundle in use. docs/DECISIONS.md, "Installed models: one record file and file locks".
- `changing()` holds `change.lock` while the request or the record changes, so two processes never change them at once.
- `lease()` holds `use.lock` shared. `VoiceModels.open()` returns a lease; `:voice` holds it while a model is loaded. `clean()` deletes unneeded files only when it can hold `use.lock` alone, so a file is never deleted under a running model. A process that dies lets go of its locks.
- `reduce()` (Standard to Lite) and `remove()` (a language) keep only some installed models, offline.
- `delete()` forgets the record at once; the files go when nothing holds them.

## Readiness: what other processes ask

[SpeechReadiness.kt](../models/src/main/kotlin/dev/flowtype/models/SpeechReadiness.kt) has three small classes the keyboard loads by name, since `:ime` must not depend on `:models` (the names are constants in `Dictation`):

- `SpeechReadiness`: a speech model is installed and passed its self-test.
- `CleanupReadiness`: the same for the cleanup model. Without one, as with Lite, the keyboard asks for no cleanup and dictated text goes in at once.
- `LanguageReadiness`: the same for a language's own speech model.

Each reads two small files, `installed.json` and `selftest.json`, and says false on any error.

[VoiceModels.kt](../models/src/main/kotlin/dev/flowtype/models/VoiceModels.kt) is for `:voice`: `open()` gives a `Lease`, and `Lease.working(role)` gives the model of that role that passed, with its backend (`Working`). The role is `speech`, `cleanup`, or `speech:zh` for an added language (`InstalledModel.speechFor`), so whoever asks for `speech` never gets the Chinese model.

## The self-test

A model can install fine and still not work on a given phone: a GPU driver that crashes, a backend that hangs, wrong output. The self-test runs each model once, on fixed input, and remembers which backend works (docs/DECISIONS.md, "Self-tests run in `:voice` and are supervised from `:models`").

```
:models  SelfTestJob ──bind──> :voice  SelfTestService
                                         └─ SelfTest.run() → SelfTests.run() → SelfTestCases.passes()
          (reconnects if :voice dies)          writes models/selftest.json before each attempt
```

- **When.** [SelfTest.kt](../models/src/main/kotlin/dev/flowtype/models/SelfTest.kt) `startIfNeeded()` schedules `SelfTestJob` after an install (`afterInstall`), and after an app update or a restart (`SystemChanged`, on `MY_PACKAGE_REPLACED` and `BOOT_COMPLETED`). `restart()` is the user's "Test models again". It needs no connection.
- **Where.** The models must run in `:voice`, so `SelfTestJob` in `:models` binds to `SelfTestService` in `:voice` ([SelfTestService.kt](../voice/src/main/kotlin/dev/flowtype/voice/SelfTestService.kt)) and waits for its answer. If a model takes `:voice` down, the job connects again and the tests go on with the next backend. A job in `:voice` itself would not do: Android starts no jobs in a process that crashed twice within minutes.
- **What.** `SelfTestCases` in `:voice`: a 5.9 s public LibriSpeech recording shipped in the app (`voice/src/main/assets/voice/self_test.pcm`) must be transcribed, and a fixed sentence cleaned, with at most a quarter of the words different. It shows that a model works, not how well. Nothing of the user's is used.
- **Order.** [TestRecord.kt](../models/src/main/kotlin/dev/flowtype/models/TestRecord.kt) `next()` takes each model's backends in the list's order, up to the first that works.
- **Outcomes** (`Outcome`): `WORKS`, or one that rules the backend out: `WRONG` output, `ERROR` (it threw, also out of memory or a missing native library), `CRASHED`, `HUNG` (over `SelfTestService.LIMIT_MS`, three minutes; the process is then killed), or `INTERRUPTED` (its process kept being stopped for another reason, after `TestRecord.MAX_TRIES` tries).
- **Crashes.** [SelfTests.kt](../models/src/main/kotlin/dev/flowtype/models/SelfTests.kt) writes each attempt down before it starts (`TestRecord.Running`, with the process id). On the next run, `recover()` settles it: if Android recorded a crash for that process (`ApplicationExitInfo`), the backend is `CRASHED`; otherwise it gets another try.
- **How long results hold.** A result is keyed by the model id, its files' hashes and the backend (`TestRecord.key`), and the whole record by the Android build fingerprint, the app's version code and the time the app was last installed or updated. A new Android build or app update empties it; new model files are tested and unchanged ones are not.

To try the failure paths on a phone, a debug build reads forced outcomes from `files/self-test-forced` ([ForcedOutcomes.kt](../voice/src/debug/kotlin/dev/flowtype/voice/ForcedOutcomes.kt)); the rules and the `run-as` steps are in [docs/MODELS.md](../docs/MODELS.md), "Self-test and fallback". Remove the file afterwards.

## When a model fails everywhere: the offer of another

If every backend of a model is ruled out, `SelfTests.replacement()` looks in the installed bundle's models and fallbacks for another of the same role that has not failed. Today that is Phonon for Parakeet. `ModelDownloads.replacement()` says how much it would download, and the Voice Dictation page offers it with that size. It is downloaded only when the user presses the button (`startReplacement()`, never by itself since 2026-12-24), is then tested like any other, and takes the failed model's place. It never brings a list update along, and never interrupts a download the user asked for. If the installed list is not the newest, the user is offered the update instead.

If nothing can replace it, the rest goes on working: a failed cleanup model means dictation without cleanup, and a failed Chinese model means no Chinese dictation.

## Standard, Lite and added languages

[VoiceChoice.kt](../models/src/main/kotlin/dev/flowtype/models/VoiceChoice.kt) describes what a phone could have. `ModelDownloads.choices()` gives one `VoiceChoice` per size with its bytes, what is still missing, and whether the phone has the memory. `VoiceChoices.recommended()` picks the largest that fits the memory and the free space plus `SPARE_BYTES` for what the engines prepare, or, if none fits the space, the smallest that fits the memory. A phone with less memory than every bundle's `minRamMb` is for typing only (`ModelDownloads.supported()`).

- `changeToLite()` needs no connection: it keeps the installed speech model and deletes the rest, added languages included.
- Changing up downloads only what is missing, and Lite stays in use until it is done.
- `addLanguage()` adds a language's model to whatever is installed; an update keeps it; `removeLanguage()` deletes it offline.

The memory minimums and why they are what they are: [docs/MODELS.md](../docs/MODELS.md), "Self-test and fallback".

## What the user sees

The Voice Dictation page, [VoicePage.kt](../settings/src/main/kotlin/dev/flowtype/settings/pages/VoicePage.kt) in `:settings`, is the only screen that changes models. [VoiceStatus.kt](../settings/src/main/kotlin/dev/flowtype/settings/pages/VoiceStatus.kt) reads `ModelDownloads` and `SelfTest.state()` in one go, each second while the page is visible, and decides which state its first card shows; `VoiceStatusTest` covers those rules. First-run setup ([SetupPage.kt](../settings/src/main/kotlin/dev/flowtype/settings/pages/SetupPage.kt)) shows the same download card. The download notification opens the page (`ModelDownloads.EXTRA_OPEN_PAGE`), and so does the keyboard when there are no models. [07 Settings](07-settings.md) covers the page itself.

## Checking for a newer list

`ModelDownloads.checkForUpdate()` runs `UpdateJob`, which fetches the list and its `.sig` from the address in the string resource `models_list_url` (in [models/src/main/res/values/strings.xml](../models/src/main/res/values/strings.xml)) and offers them to `ModelLists`. It downloads no models; `available()` then says what an update would bring and how much is left to fetch, and nothing is downloaded until `start()`. The address is empty today, so release builds get new lists only with app updates, and the "Check for updates" button doesn't show (`ModelDownloads.canCheck`).

## How the owner publishes a new list

The inputs are two files; `manifest.json` is built from them:

- `tools/models/catalog.json`: which models, bundles and languages, with licences and the list's `version`. Edit this.
- `tools/bench/models.json`: each file's Hugging Face repository, pinned revision, size and hash, shared with the benchmarks.

```bash
tools/models/models.py build
```

```bash
tools/models/models.py links
```

```bash
tools/models/models.py verify
```

`build` writes `manifest.json` (raise `version` in the catalog first) and prints a summary of every bundle with sizes and licences. `links` asks each server for the files' sizes and hashes without downloading them. Between those two and `verify`, the owner runs `tools/models/models.py sign`, which refuses an out-of-date manifest, asks for the key's passphrase, and checks the result against the shipped public key before keeping it. Contributors never run `sign` or `keygen`.

After any change to the list, the tests fail until the owner has signed again: `python3 -m unittest discover -s tools/models` checks that the manifest is up to date, and `./gradlew :models:testDebugUnitTest` that the shipped signature is good. [10 Recipes](10-recipes.md) has "add or replace a model" end to end, including the bench run that must justify the change.

To try downloads without the internet, `tools/models/test_server.py` makes a separate debug app (`.modelstest`) with throwaway keys and made-up files that trusts only a server on your computer. The commands are in [docs/MODELS.md](../docs/MODELS.md), "Trying it without the internet".

## For forks

A fork can't sign lists with the owner's key, and the app will accept no other. To ship your own models:

1. Delete the shipped `manifest-key.pem` in `models/src/main/assets/models/`. `keygen` refuses to run while it exists, or while a private key exists at its path, so that a key is never replaced by accident. The old `manifest.json.sig` is overwritten when you sign.
2. Choose where your private key lives, outside the repository: `models.py` reads the path from the environment variable `FLOWTYPE_MODELS_KEY` (the default is set near the top of `models.py`), and `keygen` refuses a path inside the repository.
3. Run `tools/models/models.py keygen`, then edit `catalog.json` (and the pins), `build`, `sign` and `verify`.
4. If you host your own lists, set `models_list_url`. Your files may live anywhere that serves plain https; range requests let an interrupted download continue. `build` writes Hugging Face addresses, so other hosts need a change to `build()`.
5. Give the fork its own application ID, so it is a separate app. Installed copies of Futhok will never accept your lists, and your fork will never accept the owner's.

Back the private key up and keep its passphrase apart from it. If you lose it, every installed copy of your fork needs an app update before it accepts a new list.

## Files

| File | Job |
| --- | --- |
| [ModelManifest.kt](../models/src/main/kotlin/dev/flowtype/models/ModelManifest.kt) | Parses and checks the list; bundles for a chip; roles |
| [SignedManifest.kt](../models/src/main/kotlin/dev/flowtype/models/SignedManifest.kt) | The signature check; `ManifestChoice`, which list wins |
| [ModelLists.kt](../models/src/main/kotlin/dev/flowtype/models/ModelLists.kt) | The shipped list and the newest fetched one |
| [ModelStore.kt](../models/src/main/kotlin/dev/flowtype/models/ModelStore.kt) | Where everything lives; reads the shipped assets |
| [ModelDownloads.kt](../models/src/main/kotlin/dev/flowtype/models/ModelDownloads.kt) | The API for screens: start, pause, cancel, delete, sizes, languages, replacement, update check |
| [DownloadState.kt](../models/src/main/kotlin/dev/flowtype/models/DownloadState.kt) | `request.json`, `status.json`, `check.json` |
| [DownloadJob.kt](../models/src/main/kotlin/dev/flowtype/models/DownloadJob.kt) | The download job in `:models` |
| [DownloadNotification.kt](../models/src/main/kotlin/dev/flowtype/models/DownloadNotification.kt) | Progress notification and its buttons (`DownloadActions`) |
| [BundleFetcher.kt](../models/src/main/kotlin/dev/flowtype/models/BundleFetcher.kt) | A bundle's files in turn; the free-space rule |
| [FileFetcher.kt](../models/src/main/kotlin/dev/flowtype/models/FileFetcher.kt) | One file: resume, verify, rename |
| [Web.kt](../models/src/main/kotlin/dev/flowtype/models/Web.kt) | The only HTTP client: https, redirects, timeouts, no identifiers |
| [UpdateJob.kt](../models/src/main/kotlin/dev/flowtype/models/UpdateJob.kt) | Fetches a newer list when the user asks |
| [Installation.kt](../models/src/main/kotlin/dev/flowtype/models/Installation.kt) | `installed.json`, the locks, install, clean, delete, leases |
| [VoiceModels.kt](../models/src/main/kotlin/dev/flowtype/models/VoiceModels.kt) | For `:voice`: the installed models held open, and which work |
| [SpeechReadiness.kt](../models/src/main/kotlin/dev/flowtype/models/SpeechReadiness.kt) | For the keyboard: speech, cleanup and language readiness |
| [SelfTest.kt](../models/src/main/kotlin/dev/flowtype/models/SelfTest.kt) | Starting the tests, their state; `SelfTestJob`, `SystemChanged` |
| [SelfTests.kt](../models/src/main/kotlin/dev/flowtype/models/SelfTests.kt) | The test loop, the hang limit, the replacement rule |
| [TestRecord.kt](../models/src/main/kotlin/dev/flowtype/models/TestRecord.kt) | `selftest.json`: outcomes, the order, crash recovery |
| [VoiceChoice.kt](../models/src/main/kotlin/dev/flowtype/models/VoiceChoice.kt) | Standard or Lite, added languages, the recommendation |
| [ModelsProcess.kt](../models/src/main/kotlin/dev/flowtype/models/ModelsProcess.kt) | Fails if network code runs outside `:models` |

The module's manifest, [models/src/main/AndroidManifest.xml](../models/src/main/AndroidManifest.xml), is the only place that asks for `INTERNET`, and every component in it runs in `:models` (`ModelsManifestTest`).

## Rules and traps

- **Network code only here, and only in `:models`.** A new component in this module must have `android:process=":models"`; a new network call must go through `Web` and run after `ModelsProcess.require()`.
- **Never read a list before its signature holds,** and never relax the parser to accept a list. A list that fails is rejected whole.
- **Nothing downloads by itself.** Every download starts from a button the user pressed, the replacement model included.
- **Files are found by hash, models by role.** Don't look a model up by its file name on disk, and don't hand `speech` a model added for a language.
- **Anything that changes `installed.json` or deletes files goes through `changing()`,** and deletion only under `use.lock` held alone.
- **The self-test never uses the user's data,** and never needs a connection.

## How to test changes here

- `./gradlew :models:testDebugUnitTest`: the manifest rules and signatures (`ModelManifestTest`, including that the shipped list is usable and signed), fetching and resuming against a server on the computer (`FetcherTest`), installs and locks, with a process that dies at each step of a change (`InstallationTest`), the self-test rules (`SelfTestsTest`), and that every component runs in `:models` (`ModelsManifestTest`).
- `python3 -m unittest discover -s tools/models`: the build script and the test server.
- On a phone or emulator, without the internet: `tools/models/test_server.py` ([docs/MODELS.md](../docs/MODELS.md)). The debug screen `ModelDownloadsActivity` exists in every debug build.
- On a phone, with the real models: `VoiceCheckActivity` runs the installed models once ([docs/MODELS.md](../docs/MODELS.md), "Running"), and forced self-test outcomes try the fallback.
- `tools/privacy/check-network.sh` shows which processes may use the internet on a device ([docs/GUARDRAILS.md](../docs/GUARDRAILS.md)).

## Where to go next

- [07 Settings](07-settings.md): the Voice Dictation page and setup.
- [08 Privacy](08-privacy.md): how the network rule is enforced.
- [10 Recipes](10-recipes.md): add or replace a model; [12 Maintenance](12-maintenance.md): updating the list, signing keys.
- Reference: [docs/MODELS.md](../docs/MODELS.md), [docs/BENCHMARKS.md](../docs/BENCHMARKS.md), [docs/DECISIONS.md](../docs/DECISIONS.md), [docs/phases/phase-2.md](../docs/phases/phase-2.md).
