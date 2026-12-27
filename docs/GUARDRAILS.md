# Guardrails

Build checks behind the non-negotiables in `CLAUDE.md`. They live in `build-logic/` (the Gradle plugin `flowtype.guardrails`, which the root build file applies to every module) and `lint-checks/` (Futhok's lint rules, which every Android module runs).

Run everything: `./gradlew check`. It runs the checks below in every module, lint, all unit tests, and the tests of the checks themselves.

| Check | Task | Runs on | Fails when |
| --- | --- | --- | --- |
| No network code outside `:models` | `checkNoNetworkCode` | every build (`preBuild`) and `check` | a source file or manifest outside `:models` uses network APIs |
| Denied libraries | `checkDependencyDenyList` | every build (`preBuild`) and `check` | a runtime classpath has a denied library, directly or through another library |
| Internet only for `:models` | `checkMergedManifest<Variant>` | `assemble<Variant>` and `check` | an app's merged manifest asks for `android.permission.INTERNET` from anywhere but `:models`, or lets a process other than `:models` use it |
| No logging of typed text | lint rule `LogsTypedText` | `./gradlew lint`, `check`, and release builds (lint's fatal checks) | a log or console call may print typed text, transcripts or other user input |

## No network code outside `:models`
`build-logic/.../NetworkScanner.kt`. Scans each module's Java, Kotlin, C and C++ sources and manifests, plus vendored sources the module names (`:ime` names `third_party/latinime`). It looks for:
- `java.net` sockets, URLs and HTTP, `javax.net`, NIO socket channels, `android.net.http`, `DownloadManager`, WebView;
- OkHttp, Retrofit, Ktor client, Volley, Cronet, Apache HTTP;
- LiteRT's model and NPU-library download helpers (`ModelProvider`, `downloadLibrary`);
- native socket headers and calls;
- `<uses-permission android:name="android.permission.INTERNET">`, unless it is removed with `tools:node="remove"`.

`java.net.URI`, `URLEncoder` and `android.net.Uri` are allowed. A module allows network code only with `guardrails { networkCodeAllowed.set(true) }`, which is the default only for `:models`.

## Denied libraries
`build-logic/.../DenyList.kt`. Firebase, all of Google Play services (which covers ML Kit's Play services variants and Play services analytics), Google's telemetry transport, ML Kit, AICore, and analytics or crash-reporting SDKs: Crashlytics, Sentry, Bugsnag, ACRA, Instabug, Embrace, New Relic, Datadog, App Center, Amplitude, Mixpanel, Segment, Flurry, AppsFlyer, Adjust, Facebook, OneSignal, Branch, PostHog, Heap, UXCam, Smartlook, AppMetrica, OpenTelemetry Android. A group also matches its subgroups.

## Internet only for `:models`
Android grants a permission to the whole app, so `:models` asking for `INTERNET` would give it to the keyboard too. The app's manifest therefore has a `<processes>` element that denies `INTERNET` to every process and allows it only in `:models`. Android then refuses connections elsewhere: on an Android 16 emulator (2026-12-21), a socket opened in the keyboard's process failed with `EPERM`, and the same code in `:models` connected. That test used Java sockets; native code that bypasses Android's C library was not tested, so the source scan still matters.

The check fails when an app that asks for `INTERNET`:
- asks for it in its own manifest, or through any module or library but `:models`. After reviewing a library, remove its request in the app's manifest with `tools:node="remove"` and `tools:selector="<the library's package>"`;
- does not deny it in `<processes>`, or allows it to a process other than `:models`.

An app without the permission passes (`bench/` removes it outright). A new process must be listed in `<processes>`, or Android refuses to install the app. Every component in `:models` must run in the `:models` process (`ModelsManifestTest`), and its network code calls `ModelsProcess.require()` first.

On a device, `tools/privacy/check-network.sh` lists Futhok's running processes and fails if Android would let any but `:models` open internet sockets, or if the app holds any internet socket at that moment (run it while dictating, typing or idle; during a model download `:models` holds one, as it should).

## No logging of typed text
`lint-checks/.../TypedTextLogDetector.kt`. Checks calls to `android.util.Log`, `System.out`/`System.err`, Kotlin's `println` and `java.util.logging.Logger`. A call fails when an argument contains:
- a value of a type that holds typed text (`WordComposer`, `SuggestedWords`, `NgramContext`, `ExtractedText`, `Editable`, and others);
- a call that reads text from the editor (`getTextBeforeCursor`, `getSelectedText`, `getTypedWord`, and others);
- a text value (a string, char sequence, or char or code point array) whose name says it is text: `word`, `text`, `typed`, `composing`, `transcript`, `suggestion`, `codePoints` and similar.

Numbers and booleans are not looked into, so `word.length()` and counts can be logged. The rule's severity is fatal, so it also runs in release builds.

Upstream LatinIME's other lint findings are recorded in `ime/lint-baseline.xml`, so only new findings fail. Its translation checks are off: the keyboard's own text is in English only so far. Refresh the baseline only after an upstream update, with `./gradlew :ime:updateLintBaseline`, and check that no `LogsTypedText` entry ends up in it.

Native code: LatinIME's native word dumps (`AKLOGI`, `DUMP_WORD`) only exist when it is compiled with `FLAG_DBG` or `FLAG_DO_PROFILE`, which `ime/src/main/cpp/CMakeLists.txt` never sets.

## Dictated text and audio
- **In our code:** `AboutPagesTest` (`:settings`) reads the source behind each claim on the Data & privacy page. It fails when `:voice` or the keyboard's dictation classes get a log call, a file writer, preferences or a database; when the keyboard sends the voice process anything new; when the cleanup model could remember an earlier text; or when the last dictation outlives typing, a moved cursor, another field or a closed keyboard.
- **The debug record:** debug builds keep what became of the last 50 dictations in memory (`DictationRecord`, docs/phases/phase-11.md): outcomes, times, counts and the app's name, for the Dictation check screen. `DictationRecordTest` fails if an entry gets a field that could hold text, and the voice process sends it numbers and states only (`CleanupFacts`). Release builds keep nothing.
- **In the model library:** LiteRT-LM has a log of its own, which our checks can't see into. `LiteRtLm` sets it to write nothing; failures still arrive as exceptions.
- **On a phone:** `tools/bench/dictation_session.py CLIPS_DIR` plays dictations with cleanup and meanwhile searches the phone's whole log for their words, lists the files Futhok changed and searches those too, and runs `check-network.sh`. It first writes a phrase to the log itself, to show that it would find one.

## Copied text
`AboutPagesTest` also checks clipboard history: one class reads the clipboard, only while the setting is on, and never what is marked sensitive or copied in a private field; its three classes have no log call, file writer, preferences editor or database.

## Not covered
- What a library does inside its own code: the deny-list and manifest checks stop the known offenders and network access, not every library's behaviour.
- Typed text written to files or sent to other apps: no build check. `PrivacyStorageTest` and `AboutPagesTest` pin where the keyboard stores things ([developers/08-privacy.md](../developers/08-privacy.md)).
- Log calls that hide typed text behind names the rule doesn't know. Reviews still matter.

## Tests
- `build-logic/src/test`: each scanner rule, deny-list and manifest check, against planted violations and harmless code (`./gradlew -p build-logic test`).
- `lint-checks/src/test`: the lint rule against planted log calls in Java and Kotlin, and against allowed ones (`./gradlew :lint-checks:test`).
- On 2026-12-20, each check was also shown to fail the real build. The planted violations were network code in `:app`, Sentry added to `:app`, the INTERNET permission in `:ime`, and typed-text logging in `:app` (Kotlin) and in LatinIME (Java). They were removed afterwards.
- On 2026-12-21 the internet check was shown to fail the real build too: a planted library that asks for `INTERNET`, the `deny-permission` line removed, and a socket import in `:ime`. LiteRT-LM 0.21.0, which this page used to name as a library that asks for it, does not.
