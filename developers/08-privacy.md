# 08 Privacy

This page covers Futhok's five rules and, for each one, exactly what keeps it: Android itself, the build, a lint rule, tests that read the source, or only care and review. Read [01 Concepts](01-concepts.md) first for the three processes. [docs/GUARDRAILS.md](../docs/GUARDRAILS.md) is the reference for the build checks and [PRIVACY.md](../PRIVACY.md) is the policy users read; this page links to them rather than repeating their lists.

## The five rules

From [CLAUDE.md](../CLAUDE.md), [AGENTS.md](../AGENTS.md) and [CONTRIBUTING.md](../CONTRIBUTING.md):

1. After setup, no feature may require the internet. Only `:models` may contain network code.
2. Never log, store or transmit typed text, transcripts or audio.
3. No LLM in the typing or suggestion path. The LLM only cleans dictated text, and translates while the translator is open.
4. No Firebase, Play services ML Kit or AICore, analytics or crash-reporting SDKs.
5. Respect password fields and `IME_FLAG_NO_PERSONALIZED_LEARNING`.

`IME_FLAG_NO_PERSONALIZED_LEARNING` is a flag an app sets on a text field (in `EditorInfo.imeOptions`, the description of the field that Android hands the keyboard) to ask keyboards not to learn from it. Browsers set it in incognito tabs.

| Rule | Kept by | Fails when broken |
| --- | --- | --- |
| 1 Offline | Android's `<processes>` element; `checkNoNetworkCode`; `checkMergedManifest<Variant>`; `ModelsManifestTest`; `ModelsProcess.require()`; `tools/privacy/check-network.sh` on a phone | Build, unit tests, or at run time |
| 2 Nothing typed or said kept | Lint rule `LogsTypedText`; `AboutPagesTest`, `TranslatorPrivacyTest`, `DictationRecordTest` and others; LiteRT-LM's log turned off; `tools/bench/dictation_session.py` on a phone | Lint (also in release builds), unit tests |
| 3 No model in typing | Module structure: `:ime` can't link a model runtime; models load only in `:voice` (`VoiceProcess.require()`); tests pin what the keyboard sends to `:voice` | Partly: unit tests on what is sent and where models load; the rest is review |
| 4 No tracking libraries | `checkDependencyDenyList` | Every build |
| 5 Private fields | `InputAttributes.mNoLearning` and the checks on it; `PrivacyStorageTest`, `AboutPagesTest`, `TranslatorPrivacyTest` | Unit tests |

All the build checks run with:

```bash
./gradlew check
```

## Rule 1: offline after setup

### Android does the enforcing

Android grants a permission to a whole app, not to one process. Only [models/src/main/AndroidManifest.xml](../models/src/main/AndroidManifest.xml) asks for `android.permission.INTERNET`, but once merged into the app, every process would have it. So the app's manifest, [app/src/main/AndroidManifest.xml](../app/src/main/AndroidManifest.xml), has a `<processes>` element:

```xml
<processes>
    <deny-permission android:name="android.permission.INTERNET" />
    <process android:process="${applicationId}" />
    <process android:process=":voice" />
    <process android:process=":models">
        <allow-permission android:name="android.permission.INTERNET" />
    </process>
</processes>
```

It denies the internet to every process, then allows it back only in `:models`. Android then refuses sockets elsewhere. GUARDRAILS.md records the test: on an Android 16 emulator (2026-12-21) a socket opened in the keyboard's process failed with `EPERM`, and the same code in `:models` connected. That test used Java sockets; native code that bypasses Android's C library was not tried, which is why the source scan below still matters.

Two consequences for anyone changing the app:

- **A new process must be listed in `<processes>`**, or Android refuses to install the app.
- **Every component in `:models` must declare `android:process=":models"`**, or it would run in the main process, where it has no internet, or worse, would need it there. [ModelsManifestTest.kt](../models/src/test/kotlin/dev/flowtype/models/ModelsManifestTest.kt) checks every `activity`, `service`, `receiver` and `provider` in the `:models` manifest, and that `<processes>` denies only `INTERNET` and allows it only to `:models`.

At run time, the jobs that use the network (`DownloadJob`, `UpdateJob`) call `ModelsProcess.require()` first ([ModelsProcess.kt](../models/src/main/kotlin/dev/flowtype/models/ModelsProcess.kt)), which throws outside `:models`. Connections must be HTTPS to a certificate authority Android trusts: [network_security.xml](../app/src/main/res/xml/network_security.xml) sets `cleartextTrafficPermitted="false"` and system trust anchors only.

`AboutPagesTest.offlineClaimHolds` pins what `:models` sends: the only request headers it sets are `User-Agent`, `Accept-Encoding` and `Range`, and downloads are scheduled from one place only. The model files' hosts are pinned to `huggingface.co` by `voiceModelsAreCreditedAndTheirSourceIsNamed`.

One more offline detail: the Google Play bundle keeps every language in the APK (`bundle { language { enableSplit = false } }` in [app/build.gradle.kts](../app/build.gradle.kts)), so Play never has to download a language later.

### The build checks

The Gradle plugin `flowtype.guardrails` in [build-logic](../build-logic/src/main/kotlin/dev/flowtype/guardrails/GuardrailsPlugin.kt) is applied to every module by the root build file. Its checks run before every Android build (`preBuild`) and with `check`.

- **`checkNoNetworkCode`** ([NetworkScanner.kt](../build-logic/src/main/kotlin/dev/flowtype/guardrails/NetworkScanner.kt)) scans each module's Java, Kotlin, C and C++ sources and manifests for network APIs, network libraries, LiteRT's own download helpers, native sockets, and an `INTERNET` permission request. It is skipped only where `guardrails { networkCodeAllowed }` is true, which by default is only `:models`. `:ime` adds `third_party/latinime` to its scanned sources (`extraSources` in [ime/build.gradle.kts](../ime/build.gradle.kts)). The full list of what it looks for, and what is allowed (`java.net.URI`, `URLEncoder`, `android.net.Uri`), is in GUARDRAILS.md.
- **`checkMergedManifest<Variant>`** ([GuardrailsTasks.kt](../build-logic/src/main/kotlin/dev/flowtype/guardrails/GuardrailsTasks.kt)) reads the merged manifest of each app variant. It fails if the app's own manifest asks for `INTERNET`, if any module or library but `:models` does, if `<processes>` doesn't deny it, or if it is allowed to any other process. A library that asks for `INTERNET` must be reviewed and its request removed with `tools:node="remove"` in the app's manifest. It runs with `assemble<Variant>` and `check`.

Each check writes a report under the module's `build/guardrails/`.

### On a phone

```bash
tools/privacy/check-network.sh
```

[check-network.sh](../tools/privacy/check-network.sh) lists Futhok's running processes, reads each one's Linux groups (Android puts processes that may open internet sockets in group 3003), and fails if any process but `:models` is in it, or if `:models` is not. It then counts internet sockets held by the app's user ID and fails if there is any. Run it while typing, dictating or idle, not during a model download: then `:models` rightly holds a socket and the count fails. It uses `adb shell run-as`, so it needs a debug build, and takes the package name as its first argument (default `dev.flowtype.app`).

## Rule 2: nothing typed or said is logged, stored or sent

### The lint rule

[TypedTextLogDetector.kt](../lint-checks/src/main/kotlin/dev/flowtype/lint/TypedTextLogDetector.kt) is the lint issue `LogsTypedText`. Lint is Android's static code checker, run by Gradle. The rule looks at calls to `android.util.Log`, `System.out`/`System.err`, Kotlin's `println` and `java.util.logging.Logger`, and fails when an argument may hold user text: a value of a type that carries typed text (`WordComposer`, `SuggestedWords` and others), a call that reads from the editor (`getTextBeforeCursor`, `getTypedWord` and others), or a string-like value whose name says it is text (`word`, `text`, `transcript`, `suggestion`, `codePoint` and more; the lists are `TEXT_HOLDER_TYPES`, `TEXT_READING_METHODS`, `TEXT_TYPES`, `TEXT_NAME_WORDS` and `TEXT_NAME_PARTS` in the file). Numbers and booleans are not looked into, so `word.length()` can be logged.

Its severity is `FATAL`, so it also runs in release builds. Upstream LatinIME's older lint findings are in `ime/lint-baseline.xml`; an entry for `LogsTypedText` must never end up there. The rule's own tests are in `lint-checks/src/test`.

LatinIME's native word dumps (`AKLOGI`, `DUMP_WORD`) exist only when it is built with `FLAG_DBG` or `FLAG_DO_PROFILE`, which `ime/src/main/cpp/CMakeLists.txt` never sets.

### Source-reading tests

Several unit tests read source files as text and fail when a promise stops holding. They are blunt on purpose: a file in the voice code that contains `Log.` fails, whatever it logs. When one fails, the fix is in the code or in the page's words, never in the test.

| Test | Module | What it pins |
| --- | --- | --- |
| [AboutPagesTest](../settings/src/test/kotlin/dev/flowtype/settings/AboutPagesTest.kt) | `:settings` | Every claim on the Data & Privacy page, below |
| [TranslatorPrivacyTest](../ime/src/test/java/dev/flowtype/ime/TranslatorPrivacyTest.java) | `:ime` | The translator's classes have no log call, preferences, `FlowPrefs`, file, database or clipboard; only the text and the two languages go to `:voice`; the translator stays out of private fields and forgets on closing; it is off unless turned on, on the page as in the keyboard |
| [DictationRecordTest](../ime/src/test/java/dev/flowtype/ime/DictationRecordTest.java) | `:ime` | The debug record of dictations has no field that could hold words: by reflection, its only `String` is the app's name, and `CleanupFacts` holds numbers, states and outcomes |
| [PrivacyStorageTest](../ime/src/test/java/dev/flowtype/ime/PrivacyStorageTest.java) | `:ime` | Storage before the first unlock, and the learning gates ([Rule 5](#rule-5-password-fields-and-fields-that-ask-for-no-learning)) |
| [ModelsManifestTest](../models/src/test/kotlin/dev/flowtype/models/ModelsManifestTest.kt) | `:models` | Components in `:models`, `<processes>`, `ModelsProcess.require` |
| [VoiceTest](../voice/src/test/kotlin/dev/flowtype/voice/VoiceTest.kt) | `:voice` | Models load only in `:voice` (`VoiceProcess.require`), which is listed in `<processes>` without a permission |
| [SettingsSearchTest](../settings/src/test/kotlin/dev/flowtype/settings/SettingsSearchTest.kt) `whatIsSearchedForIsNotKept` | `:settings` | The settings search has no log call, preferences or file |
| [ReportTest](../settings/src/test/kotlin/dev/flowtype/settings/ReportTest.kt) | `:settings` | Report a Problem opens a browser, has no network code or preferences, and puts in only the version line |

`AboutPagesTest` is the largest. What each test method reads:

- **`voiceClaimsHold`.** Only `VoiceSessionService.kt` creates an `AudioRecord`; only `Dictation.java` creates a `VoiceClient`, and a session starts only from `onKey`; only `VoicePage.kt` asks for `RECORD_AUDIO`. Every component in the `:voice` manifest runs in `:voice`. No file in `voice/src/main` or `voice-client/src/main` has a log call, file writer, preferences, database, `MediaRecorder` or network class (the list is in the test). Dictated text goes into the field with `commitText`, past the code that learns.
- **`cleanupClaimsHold`.** The keyboard sends `:voice` only `KEY_CLEANUP`, `KEY_SINGLE_LINE`, `KEY_VOCABULARY`, `KEY_LANGUAGE` and `KEY_DEBUG_CLIP`, and never reads the field (`getTextBeforeCursor`) for it. The cleanup model starts a fresh conversation for each text, and LiteRT-LM's own log is set to write nothing (`setNativeMinLogSeverity(LogSeverity.INFINITY)` in `LiteRtLm.kt` and `FunAsr.kt`). The last dictation is forgotten on pause, interrupt, hiding and another field, and `Dictation`, `DictationText`, `DictationCommand`, `SpokenEdit` and `DictationRecord` write nothing. Names & Terms are used by a fixed set of files.
- **`clipboardClaimsHold`.** Only `ClipboardWatcher.java` touches `ClipboardManager`, only while its switch is on (off by default, on the page as in the keyboard). History holds `ClipHistory.MAX` texts for `ClipHistory.KEEP_MS` each (20, one hour). The clipboard classes write nothing. Turning it off or the keyboard's service ending clears it. Sensitive clips and clips copied in a private field are not even read. It can't be opened while the phone is locked.
- **`translatorClaimsHold`, `speakerClaimsHold`.** The translator is off by default; only its text and languages are sent; one place asks for translations; it is forgotten when closed or `TRANSLATOR_FOLD_MS` (10 s) after the keyboard closes; only the two languages are remembered. Reading aloud happens only on a tap, through `PhoneSpeech`, with offline voices only and the engine told not to go online (`KEY_FEATURE_EMBEDDED_SYNTHESIS`).
- **`offlineClaimHolds`, `backupClaimHolds`, `contactsAreNeverRead`, `passwordClaimHolds`, `noLearningClaimHolds`, `beforeUnlockClaimHolds`, `exportWarnsItIsPlain`.** As named. Contacts: no manifest asks for them, and the contacts dictionary is forced off (`mUseContactsDict = false`).

The Data & Privacy page and this test move together. [07 Settings](07-settings.md#data--privacy-and-aboutpagestest) explains how to add a sentence.

### What is kept, and where

The rule is about text as typed or said. The keyboard does keep learned words, which is how suggestions improve; that is the one form in which typed words are stored, it is switchable, private, never backed up, and leaves only in an export the user makes.

| What | Where | Readable before first unlock |
| --- | --- | --- |
| Settings, setup flags, tap averages (`flow_tap_offsets.<screen>`), Names & Terms (`flow_vocabulary`), emoji tones and use counts, translator languages | The app's default preferences file | No: credential-encrypted |
| Learned words | LatinIME's typing-history dictionaries, a folder `UserHistoryDictionary.<language>.dict` per language in the app's files ([LearnedWordsArchive.java](../ime/src/main/java/dev/flowtype/ime/LearnedWordsArchive.java)) | No |
| Words taken back from autocorrect | `flowtype-kept-words.txt` in the app's files (`KeptWords.FILE`) | No |
| Key widths, keyboard size and position | Preferences `flowtype_key_widths` and `flowtype_keyboard_placement` in device-encrypted storage | Yes: geometry only |
| Voice models | `files/models` (`ModelStore`) | No |
| Debug builds only: taps and swipes made on the practice screens | `tap-practice.jsonl`, `swipe-practice.jsonl` in the app's files, only from fields of Futhok's own practice screens that carry the practice option | No |

Words the user adds to the personal dictionary go into Android's own user dictionary, which other keyboards can read; the privacy page says so.

### Memory only

These are never written to a file or a log:

- **Audio.** Held by the `:voice` process while dictating.
- **Transcripts and the last dictation.** The keyboard keeps the last dictation so a cleanup can be undone or a spoken edit applied, until typing, a pause key, a moved cursor, another field or the keyboard closing (`Dictation.pause`, `interrupt`, `onHide`).
- **Translator texts.** Until the translator closes, or `TRANSLATOR_FOLD_MS` after the keyboard closes.
- **Clipboard history.** Off unless turned on; then the last 20 texts, an hour each, skipping any longer than `ClipHistory.MAX_LENGTH` characters; gone when turned off or when the keyboard's service ends.
- **The debug dictation record.** `DictationRecord` keeps the last `KEPT` (50) entries of outcomes, times, counts and the app's name, for the Dictation check screen. It is on only when `BuildConfig.DEBUG` (`Dictation.java` sets `DictationRecord.sOn`); release builds keep nothing.
- **The settings search query.**

### Direct Boot and storage

Android has two kinds of app storage. **Credential-encrypted** storage is locked until the user first unlocks the phone after it starts. **Device-encrypted** storage is readable as soon as the phone boots. A keyboard must work on the lock screen before the first unlock ("Direct Boot"), so `LatinIME` is `android:directBootAware="true"` in [ime/src/main/AndroidManifest.xml](../ime/src/main/AndroidManifest.xml).

To make sure nothing learned lands in device-encrypted storage:

- **Settings.** [FlowPrefs.java](../ime/src/main/java/dev/flowtype/ime/FlowPrefs.java) gives the keyboard its preferences. Before the first unlock it returns `FlowPrefs.LOCKED`: every read gives the default and every write goes nowhere. At unlock, `LatinIME`'s unlock receiver calls `Settings.onUserUnlocked`, which switches to the real file and reloads.
- **Learned dictionaries.** `DictionaryFacilitatorImpl` opens the typing history and the user dictionary only once unlocked (`if (unlocked && usePersonalizedDicts)`).
- **Kept words.** `KeptWords.get` returns an empty set while locked.

`PrivacyStorageTest` checks that only `KeyWidths.java` and `KeyboardPlacement.java` call `createDeviceProtectedStorageContext`, that keyboard code reads preferences only through `FlowPrefs` (upstream's settings screens and a receiver that runs only after unlock are excepted by name), that `LatinIME` is the only Direct Boot aware component, and that learned dictionaries wait for unlock.

### Backups

Everything is left out of cloud backups and device-to-device transfers. The app sets `android:allowBackup="false"` and points `android:dataExtractionRules` at [data_extraction_rules.xml](../app/src/main/res/xml/data_extraction_rules.xml), which excludes every domain in both `<cloud-backup>` and `<device-transfer>`. Both are needed: on Android 12 and later, `allowBackup` alone does not stop device transfer. `AboutPagesTest.backupClaimHolds` checks both.

### On a phone

```bash
python3 tools/bench/dictation_session.py CLIPS_DIR
```

[dictation_session.py](../tools/bench/dictation_session.py) plays recorded dictations, with cleanup, into the installed debug build, and meanwhile watches the phone's whole log for phrases from the clips, lists the files Futhok changed (in its credential- and device-encrypted folders and its external folder) and searches those too, and runs `check-network.sh`. First it writes a phrase to the log itself, to show the watcher would find one. It prints counts only, never words. See [docs/BENCHMARKS.md](../docs/BENCHMARKS.md).

## Rule 3: no language model in typing

There is no test that says "the suggestion code never calls a model". The rule is kept by how the code is split:

- **`:ime` can't reach a model runtime.** [ime/build.gradle.kts](../ime/build.gradle.kts) depends on no module but `:voice-client` (besides a few AndroidX libraries), and `:voice-client` has no dependencies of its own. LiteRT and LiteRT-LM are dependencies of `:voice` only ([voice/build.gradle.kts](../voice/build.gradle.kts)). The keyboard names classes in `:models` by string (`Dictation.READINESS_CLASS` and friends, checked by `FlowSettingsTest`) rather than linking to them.
- **Models run only in `:voice`.** `VoiceSessionService` and `SelfTestService` call `VoiceProcess.require()` first; `VoiceTest.modelsLoadOnlyInTheVoiceProcess` tests it.
- **What the keyboard sends is pinned.** For dictation, the five keys listed under `cleanupClaimsHold`; for the translator, `KEY_TEXT`, `KEY_FROM` and `KEY_TO`, from one call, `mTranslations.onText(box.text())` in `LatinIME.java`, with the translator's own box as the only text. Typed text in the app's field is never sent.

Suggestions and autocorrect are LatinIME's native dictionary engine plus Futhok's rule classes ([03 Typing](03-typing.md)). A change that adds a dependency to `:ime` or a new key to `VoiceProtocol` deserves a hard look in review.

## Rule 4: no tracking libraries

[DenyList.kt](../build-logic/src/main/kotlin/dev/flowtype/guardrails/DenyList.kt) lists denied Maven groups: Firebase, all of Google Play services, Google's telemetry transport, ML Kit, AICore, and crash-reporting and analytics SDKs. A group also matches its subgroups. `checkDependencyDenyList` walks every resolved runtime classpath of the module, so a denied library pulled in by another library fails too. It runs on every build. GUARDRAILS.md has the full list; to deny another, add its group to the map.

## Rule 5: password fields and fields that ask for no learning

Everything goes through two values computed in [InputAttributes.java](../third_party/latinime/java/src/com/android/inputmethod/latin/InputAttributes.java) when a field opens:

- `mIsPasswordField`: the field's input type is a password or visible-password type.
- `mNoLearning`: a password field, or a field that sets `IME_FLAG_NO_PERSONALIZED_LEARNING`, or a field where the user turned autocorrect on although the app asked for none (the `correctAnyway` argument, from the bar button described in [04 Keyboard UI](04-keyboard-ui.md)).

Password fields get no suggestions (`shouldSuppressSuggestions` starts with `mIsPasswordField`, and turning autocorrect on anyway never applies to them) and no mic key (`noMicrophone`).

Every place that checks `mNoLearning`:

| Where | What it stops |
| --- | --- |
| `InputLogic.performAdditionToUserHistoryDictionary` | Learning a word into the typing history |
| `InputLogic.unlearnWord` | Unlearning (removing) a word, so such fields change nothing learned |
| `InputLogic.keepWord` | Remembering a word taken back from autocorrect (`KeptWords`); also needs Learn from Your Typing and autocorrect on |
| `InputLogic`, picking a suggestion | Letting a kept word be corrected again |
| `InputLogic.learnTaps` | Learning where the taps landed (`TapTargets`) |
| `LatinIME.mayRememberEmoji` | Counting emoji use for the recent list and emoji search |
| `LatinIME.isInPrivateField` | Offering the translator, and reading the clipboard (`ClipboardWatcher` skips clips copied in such a field) |

The translator's own text box copies the app field's flag (`TranslatorBar.boxInfo`), sets it itself when typing in another language than English, and `TranslatorBar.fits` refuses to offer the translator in password, number, email, web address and no-learning fields.

Tests:

- `PrivacyStorageTest.noLearningFieldsLearnNothing`: both the learning and unlearning paths in `InputLogic` return on `mNoLearning`, `keepWord` checks it, and there is one call to `kept.keep(`.
- `AboutPagesTest.passwordClaimHolds` and `noLearningClaimHolds`: the two lines in `InputAttributes`.
- `TranslatorPrivacyTest.theBoxIsAsPrivateAsTheAppsField`, `otherLanguagesAreNeitherCorrectedNorLearned`, `theButtonIsOnlyInFieldsForText`.

Dictated text is committed straight into the field and never passes through the learning code, in any field (`voiceClaimsHold`).

## What is not covered

Honest gaps, from GUARDRAILS.md and from reading the code:

- **What a library does inside itself.** The deny-list and the manifest checks stop known offenders and network access, not every behaviour of every library. LiteRT-LM's native log is set to write nothing, but our checks can't see into it.
- **Native sockets that bypass Android's C library** were not tried against the `<processes>` rule on a device. The source scan looks for socket headers and calls in C and C++.
- **Log calls that hide text behind names the lint rule doesn't know**, such as a `String` called `s`. Review still matters.
- **Rule 3 has no direct test.** It is kept by module boundaries and by pinning what crosses to `:voice`; nothing would fail if someone added a model runtime to `:ime`'s dependencies.
- **Files the keyboard writes are not listed by a test.** `PrivacyStorageTest` covers what may be written before unlock, and the source-reading tests cover the voice, clipboard and translator classes. A new file elsewhere in `:ime` or LatinIME would pass the build; `dictation_session.py` would see it on a phone.
- **Text that leaves for another app on purpose:** the field being typed in (the app's own business), the phone's text-to-speech app when the user taps a speaker, the system clipboard, and Android's personal dictionary. The privacy page names each.
- **`check-network.sh` and `dictation_session.py` need a phone or emulator and a debug build;** nothing runs them automatically.

## How to check a change against these rules

1. Run the checks. They fail on network code outside `:models`, a denied library, an internet permission in the wrong place, a log call that may print text, and any broken source-reading test.

   ```bash
   ./gradlew check
   ```

2. Ask the questions the checks can't:
   - Does it write anything new to a file, preferences or a database? If so, is it learned data, is it switched off by Learn from Your Typing where it should be, and is it read only after unlock (through `FlowPrefs`, never device-encrypted storage)?
   - Does it read the field, the clipboard or the microphone? Then it must skip `mNoLearning` fields and keep what it reads in memory only.
   - Does it send anything new to `:voice` (`VoiceProtocol` keys, `VoiceClient`, `TranslatorClient`)? Then the Data & Privacy page and `AboutPagesTest` must change with it, which the test enforces.
   - Does it add a dependency, a permission or a process? A new permission needs the owner's decision (AGENTS.md); a process goes in `<processes>`; a library goes in [THIRD_PARTY.md](../THIRD_PARTY.md) and past the deny-list.
   - Does it log anything? Log counts, lengths and states, never the text.
3. If it changes what Futhok keeps or reads, change the sentence on the Data & Privacy page and pin it in `AboutPagesTest`; see [07 Settings](07-settings.md#data--privacy-and-aboutpagestest). If it changes what the user-facing policy says, [PRIVACY.md](../PRIVACY.md) is the owner's to update.
4. On a phone, for changes near dictation, the translator or the network:

   ```bash
   tools/privacy/check-network.sh
   ```

## Where to go next

- [09 Testing](09-testing.md): running these tests and the phone checks.
- [07 Settings](07-settings.md): the Data & Privacy page and how a sentence is added.
- [05 Voice](05-voice.md): what the voice process does with audio and text.
- [docs/GUARDRAILS.md](../docs/GUARDRAILS.md), [PRIVACY.md](../PRIVACY.md), [docs/PLAY.md](../docs/PLAY.md).
