# Model files and their signed list

Futhok downloads its voice models from their public repositories. A signed list, the manifest, says which files, how large they are and what their SHA-256 hashes must be. The app uses nothing that is not in a manifest signed with the owner's key.

## The files
- `tools/models/catalog.json`: which models, licences and bundles. Edit this.
- `tools/bench/models.json`: each file's repository, revision, size and hash, shared with the benchmarks.
- `models/src/main/assets/models/manifest.json`: built from those two; ships in the app. Never edit it by hand.
- `manifest.json.sig` next to it: the signature. `manifest-key.pem`: the public key.
- The private key: only with the owner, by default `~/.config/flowtype/models-signing-key.pem`, protected by a passphrase. It never goes in the repository.

## The rules (`ModelManifest.kt`, `SignedManifest.kt`)
- ECDSA P-256 with SHA-256 over the file's exact bytes, checked before anything in it is read.
- A manifest replaces the current one only if its `version` is higher. One whose `minAppVersion` is above the app's version code waits for an app update. There is no expiry date, so an installed app works offline forever.
- Every address must be https, without a user name or fragment. File names and ids can't contain path separators.
- `format` changes only when older apps can no longer read the file. Fields an app doesn't know are ignored.
- `backends` are in the order to try them. `fallbacks` are downloaded only when a model of the same role fails its self-test.
- `languages` (from version 3; older apps ignore it) has a speech model for a language the bundles' own doesn't know. Its model can't be in a bundle.

## Changing the list
After any change the tests fail until the owner has signed again.

```bash
tools/models/models.py build    # after editing catalog.json (raise "version") or the pins
tools/models/models.py links    # compares sizes and hashes with the servers, without downloading
tools/models/models.py sign     # owner only; asks for the passphrase
tools/models/models.py verify
```
Tests: `python3 -m unittest discover -s tools/models` (including that the manifest is up to date) and `./gradlew :models:testDebugUnitTest` (including that the shipped signature is good).

## Downloads
`ModelDownloads` (any process) records what the user asked for and has Android's job service run `DownloadJob` in the `:models` process. Two small files in the app's private storage, `models/download/request.json` and `status.json`, carry the request and progress between the processes. Finished files are in `models/files/`, named by their SHA-256; unfinished ones end in `.part`.

- **Resuming:** a `.part` file is hashed again and continued with an HTTP range request. If the finished hash is wrong and part of the file came from an earlier run, it is downloaded once more from the start; if it is wrong again, it is deleted and the download fails.
- **Network:** unmetered only, unless mobile data is allowed. Connections use exactly the network Android chose. A VPN that is on is used, not bypassed.
- **Space:** at least 1 GB stays free.
- **Lifetime:** on Android 14 and later the job is a user-initiated transfer, which may run until it is done. Before that, Android stops a job after about 10 minutes and continues it in a later one. It survives a restart of the phone. If its process is killed, Android restarts it at the next change of network or similar; a visible Futhok models screen restarts it after 25 seconds of silence.
- **What the server learns:** the phone's IP address, the file and where to continue from. The user agent is only "Futhok".
- **Encryption:** https only, redirects included, trusting only Android's own certificate authorities (`app/src/main/res/xml/network_security.xml`).

## Installing, updating and deleting
- **One switch:** `models/installed.json` says which models are in use. A finished download changes it by replacing that one file, so a reader finds the old bundle or the new one, never a mix. A killed update leaves the old one in use and continues later. The record holds all a reader needs; a missing file, or one of the wrong size, means "not installed".
- **Updates:** `checkForUpdate()` fetches the newest signed list, a few kB, only when the user asks. `available()` says what it would bring and how much is left to download; nothing is downloaded until `start()`. Files that both versions use are kept. A newer list whose files for this phone are the same is no update. The address, `models_list_url`, is empty until there is a public one, so real builds cannot check yet and get new lists only with app updates.
- **Reading:** other processes call `VoiceModels.open()`, which holds the models open until it is closed or its process dies. Both that and the changes use file locks that work across processes.
- **Deleting:** `delete()` stops offering the models at once. Unneeded files go when nothing holds the models open and no download is wanted. Cancelling a download removes its files, finished ones included, but not the installed models.

## Running
`voice/` loads the models (`VoiceEngines`), only in the `:voice` process, which has no internet access. It knows files by their names in the list, wherever they are stored. LiteRT-LM goes by a file's ending, so an installed file, named by its SHA-256, gets a link with the right ending. Prepared weights and GPU programs go in the app's cache folder, `voice/`; cleaning up after an update or deletion removes those of models that are gone.

To run the installed models once on a phone, in a debug build:
```bash
adb shell am start -n dev.flowtype.app/dev.flowtype.app.VoiceCheckActivity
```
It cleans a fixed sentence, and transcribes `files/voice-check/clip.pcm` (16 kHz mono, 16-bit) if there is one. Results are only shown on the screen.

## Self-test and fallback
`SelfTest` checks that the installed models work on this phone. It starts by itself after an install, and after an app or Android update; `restart()` is for the user. It needs no connection.

- **What is tested:** a 5.9 s public recording must be transcribed, and a fixed sentence cleaned, with at most a quarter of the words different from what is expected (`SelfTestCases`). It shows that a model works here, not how good it is.
- **Order:** each model's backends as the list gives them, up to the first that works. Wrong output, an error, a crash, or taking over 3 minutes rules a backend out. If its process is stopped for another reason, such as a lack of memory, it gets three tries.
- **Crashes and hangs:** the models run in `:voice`. Each attempt is written down first, in `models/selftest.json`. `SelfTestJob` watches from `:models` and connects again when `:voice` dies.
- **Replacement:** if a model fails everywhere, another one for the same role in the bundle is offered on the Voice Dictation page, with its size, and takes its place once the user downloads it (never by itself, since 2026-12-24): Phonon for Parakeet. This never brings an update along, and never interrupts a download the user asked for.
- **Results** hold until Android, the app or the model's files change. `VoiceModels.open()` then gives the model and backend to use (`working()`).
- **Which phones:** the list can have a bundle for a chip (such as `sm8750`); without one, `default` is used. A phone with less memory than every bundle's `minRamMb` is for typing only.
- **Standard and Lite:** `lite` (or `sm8750-lite`) is speech to text without the cleanup model; the others are Standard. A list without a Lite bundle offers no choice.
  - `VoiceChoices` recommends the largest bundle that has the memory and the room. The user picks before the download, and can change later on the Voice Dictation page, under Voice Transformation.
  - Changing down (`changeToLite()`) needs no connection: it keeps the installed speech model and deletes the rest. Changing up downloads only what is missing, and Lite stays in use until that is done. If the phone uses the fallback speech model, changing up fetches the first choice again, and the self-test then replaces it again.
  - Without a working cleanup model the keyboard asks for none (`CleanupReadiness`), so dictated text goes in at once, as it was said.
  - Changing down also deletes added languages, since only the translator uses them.
  - Lite's minimum of 5,000 MB is a cautious guess for phones sold with 6 GB. While dictating without cleanup, `:voice` was 914 MB resident on the Fold7, 205 MB of it memory Android can't take back by itself, and the keyboard 225 MB (docs/BENCHMARKS.md).

To force failures in a debug build, write rules to `files/self-test-forced` with `run-as`, such as `limit 10000`, `parakeet-v3/cpu crash` or `gemma-4-e2b/gpu hang` (also `wrong` and `works`), then press "Test models again" on the test screen. Remove the file afterwards.
- **Added languages:** so far Chinese (`zh`, Fun-ASR-Nano), only for dictating into the translator, so only with Standard.
  - `addLanguage()` downloads it and adds it to the installed models, whichever those are; an update keeps it, and `removeLanguage()` deletes it offline.
  - It is installed with the role `speech:zh`, so whoever asks for a `speech` model never gets it. It passes the same self-test as the others, in English, which it knows too.
  - If it fails, nothing takes its place and the rest goes on working.
  - Its minimum of 10,000 MB is a cautious guess for phones sold with 12 GB: next to the cleanup model it takes 5.8 GB (docs/BENCHMARKS.md).

## The Voice Dictation page
`VoicePage.kt` in `:settings`, opened from Home, from Home's setup card (until "Not now" or a download) and from the download notification. First-run setup (`SetupPage.kt`) shows the same download card as one of its steps. `VoiceStatus` reads everything it shows in one go, each second while it is visible, and decides which state the first card is in; `VoiceStatusTest` covers those rules. The page uses no network: it calls `ModelDownloads` and `SelfTest`.

- A download is offered only if there is room for the files plus 1 GB for what the engines prepare from them.
- "Use mobile data" is off by default and also applies to a running download.
- "Check for updates" shows only when the build has an address for newer lists.
- Android is asked for the notification permission at the first download. Downloads run without it.

### Trying it without the internet
```bash
tools/models/test_server.py prepare --size-mb 100
./gradlew assembleFossDebug -Pflowtype.modelsTest="$PWD/models-local/test-server"
adb install -r app/build/outputs/apk/foss/debug/app-foss-debug.apk
adb reverse tcp:8443 tcp:8443
tools/models/test_server.py serve --mbps 40
adb shell am start -n dev.flowtype.app.foss.modelstest/dev.flowtype.app.ModelDownloadsActivity
```
`test_server.py prepare --version 2` then publishes an update, which the screen's "Check for update" finds.

This makes a separate app (`.modelstest`) with throwaway keys and made-up files, which trusts only this server. The real app never accepts that server or its list. The same screen exists in every debug build.

## The key
Made once with `tools/models/models.py keygen`, which refuses to replace a key. If the private key or its passphrase is lost, or someone else gets it, make a new pair by hand and release a new app version: installed apps accept only the key they shipped with.
