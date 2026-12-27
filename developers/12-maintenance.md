# 12 Maintenance

How to keep Futhok alive over the years: updating the build tools and libraries, new Android versions and Google Play's deadlines, the vendored LatinIME, the dictionary and the model list, the signing keys, the two repositories, and keeping the docs true. It ends with a checklist to run now and then. Read [09 Testing](09-testing.md) first: every update here ends with its checks.

## Where versions live

| What | Where |
| --- | --- |
| AGP, Kotlin, lint, compileSdk, targetSdk, minSdk, LiteRT, LiteRT-LM, the Qualcomm runtime, Compose BOM, AndroidX, JUnit, org.json | [gradle/libs.versions.toml](../gradle/libs.versions.toml), the version catalog. Every module reads it |
| Gradle itself | [gradle/wrapper/gradle-wrapper.properties](../gradle/wrapper/gradle-wrapper.properties): `distributionUrl` and its `distributionSha256Sum` |
| NDK and CMake | [ime/build.gradle.kts](../ime/build.gradle.kts): `ndkVersion` and `externalNativeBuild.cmake.version` |
| Java language level (17) | `compileOptions` in each module's build file; `lint-checks/build.gradle.kts` sets it for the lint rules |
| The app's own version | [app/build.gradle.kts](../app/build.gradle.kts): `versionCode` and `versionName` |
| Model files | [tools/bench/models.json](../tools/bench/models.json) (repository, revision, size, hash) and [tools/models/catalog.json](../tools/models/catalog.json) |
| Emoji data | `ime/src/main/assets/emoji/emoji.txt`, built from Unicode's files (version in THIRD_PARTY.md) |
| The upstream keyboard | [third_party/latinime/README.md](../third_party/latinime/README.md) and [THIRD_PARTY.md](../THIRD_PARTY.md): the tag and commit |

Three constraints are written as comments in the catalog and in THIRD_PARTY.md:

- The Kotlin version overrides the compiler built into AGP (root `build.gradle.kts` puts it on the build's classpath), because LiteRT 2.5 needs Kotlin 2.4 or newer.
- Lint's version is AGP's plus 23.0.0. Change them together.
- The newer Compose 1.12 needs compileSdk 37, which the project does not use yet.

The version of every component that ships is also in THIRD_PARTY.md. When you change one, change its row in the same commit.

## Updating the build tools and libraries

Update one thing per commit, so a problem points at its cause. After every update:

```bash
./gradlew check
```

```bash
./gradlew assembleFullDebug assembleFossDebug
```

Then install it on an emulator and type, open the settings, and open the debug screens. What else to re-check depends on what changed.

### Gradle

Change the wrapper with Gradle's own task, giving it the new version's checksum from gradle.org (`./gradlew wrapper --gradle-version <version> --gradle-distribution-sha256-sum <sum>`), so that `distributionSha256Sum` stays set. `gradle.properties` turns on the build cache and the configuration cache, so a new Gradle version may warn about plugins or tasks that don't support them; check that the guardrail tasks in `build-logic/` still run without such warnings.

### AGP

- Change `agp` and `lint` together (lint = AGP + 23.0.0).
- `build-logic` compiles against AGP's API at the same version (`build-logic/build.gradle.kts`). The merged-manifest check is registered per variant and runs with `assemble<Variant>` and `check`. Run its tests:

```bash
./gradlew -p build-logic test
```

- Check that the checks still run: `./gradlew check --dry-run` lists the tasks it would run, and `checkNoNetworkCode`, `checkDependencyDenyList` and `checkMergedManifest<Variant>` must be among them. [docs/GUARDRAILS.md](../docs/GUARDRAILS.md), "Tests", records how each was shown to fail the real build with a planted violation; after a large AGP change, doing that again is the only proof they still bite.
- Look at the merged manifest of the app: it must still have the `<processes>` element that denies `INTERNET` to every process but `:models`.
- A new lint version can report new findings in upstream code. See "The lint baseline" below.

### Kotlin

Change `kotlin` in the catalog; it is used for the compiler that AGP runs, the Compose compiler plugin and the lint rules' module. Keep it at or above what LiteRT needs. Update both Kotlin rows in THIRD_PARTY.md.

### Compose

Change `composeBom` (and `activityCompose` if needed). Check every settings page on both screen sizes and in light, dark and black ([docs/STYLE.md](../docs/STYLE.md)); `SettingsStyleTest` checks the colours against the style guide. Update the Compose row in THIRD_PARTY.md, which names the UI and Material 3 versions the BOM brings.

### LiteRT and LiteRT-LM

These run the voice models, so an update here can change speed, memory and output.

1. One version (`litert`) covers `litert-ynnpack`, `litert-gpu` and `litert-npu-runtime-qualcomm`. LiteRT-LM needs the `litert-ynnpack` build; `voice/build.gradle.kts` and `app/build.gradle.kts` exclude the plain `litert` module, which has the same classes.
2. See what the new versions bring with them:

```bash
./gradlew :app:dependencies --configuration fullReleaseRuntimeClasspath
```

The deny-list check fails if anything denied comes in. Update the "brings ..." part of their THIRD_PARTY.md rows.

3. The licences screen shows notices copied out of the packages when `:voice` is built (`CopyNotices` in `voice/build.gradle.kts`). The build fails if a package no longer has `THIRD_PARTY_NOTICE.txt`.
4. LiteRT has model and NPU-library download helpers (`ModelProvider`, `downloadLibrary`) that Futhok must never call outside `:models`; the network scanner looks for those names (`build-logic/.../NetworkScanner.kt`). Read the release notes for new download or telemetry code, and add new names to the scanner.
5. LiteRT-LM has a log of its own, which `LiteRtLm` sets to write nothing. Check that this still works: no lines from it in the phone's log while dictating.
6. **Measure on the phone,** before and after, with the same models: speech (`run stt`), cleanup (`run cleanup` with the shipped prompt), and a dictation session (`run dictation`), as in [docs/BENCHMARKS.md](../docs/BENCHMARKS.md). Compare word errors, cases passed, speed and peak memory. Then let the app's self-test run after installing (it starts by itself after an app update) and check that the same backends pass.
7. The bench app also uses the Qualcomm runtime (`qnnRuntime`), under its own licence; read it again at a new version.

### NDK

The native dictionary engine is built with the NDK version in `ime/build.gradle.kts`, for `arm64-v8a` only. After a change, run the typing measurements: the numbers must be identical, since only the compiler changed. docs/PLAY.md notes that every native library is aligned to 16 KB pages; check that this still holds for a new NDK or a new LiteRT (the Android developer guide on 16 KB page sizes gives the check). The typing harness builds the same engine for the computer with the system's `clang++` (`tools/dicttool/build-host-jni.sh`), so it does not follow the NDK.

## New Android versions

- `compileSdk` and `targetSdk` are in the catalog. Raising `targetSdk` changes how Android treats the app, so read Android's behaviour changes for that version first.
- Google Play sets the minimum `targetSdk`. On 2026-12-24 it was 36 for new apps (docs/PLAY.md). Look up the current rule when it changes, and update docs/PLAY.md.
- Test on an emulator with the new version, at both sizes. The parts most tied to Android's behaviour:
  - **The `<processes>` element.** Android refusing internet sockets outside `:models` is what keeps the keyboard and voice processes offline. docs/DECISIONS.md (2026-12-21) names an Android version that ignores it as what would change that decision. Run `tools/privacy/check-network.sh` on the new version.
  - **Direct Boot:** typing before the first unlock after a restart, then the user's settings and learned words back after unlock (`FlowPrefs`, docs/phases/phase-1.md, task 7).
  - **Hidden APIs:** upstream reaches some newer and hidden APIs through reflection in its `compat/` classes. None was blocked on Android 16 (docs/phases/phase-0.md); check again.
  - **Foreground and background rules** for the microphone, and job rules for downloads (docs/MODELS.md, "Downloads").
- Raising `minSdk` (31 today) would drop phones; that is the owner's decision.

### Google Play's dates

docs/PLAY.md lists what Play requires and when. The ones it names as coming:

- **2027-02-15, code optimisation:** apps with more than 10 MB of DEX must have at least 25% of it optimised. The release is not minified today; turning R8 on needs keep rules for the native engine, LiteRT and LatinIME's reflection, and a full round of testing.
- **2027-02-15, memory:** use must stay under Play's published thresholds. Not yet measured against them.
- **Developer verification** for apps installed from outside Play: planned for most of the world in 2027 (docs/RELEASES.md).

Read Play's policy pages again before each upload, and record what changed in docs/PLAY.md.

## The vendored LatinIME

`third_party/latinime` is AOSP's keyboard at the tag and commit named in its README and in THIRD_PARTY.md. It is compiled by `:ime` (its `java/src`, `common/src` and resources) and its native engine by `ime/src/main/cpp/CMakeLists.txt`. Only some folders were copied; the README lists which, and what was removed (dictionary downloads, network, accounts, spell checker).

### How changes are marked

Every changed file says so: a comment starting `Futhok:` or `FlowType:` at each change, or a note near the top ("changed from the AOSP original"). Upstream log calls that printed typed words are marked `FlowType: never log typed text`. List them all:

```bash
grep -rnE 'Futhok:|FlowType:' third_party/latinime
```

### Comparing with upstream

Clone upstream into a folder beside the repository, not inside it, check out the pinned tag, and compare the copied folders:

```bash
git clone https://android.googlesource.com/platform/packages/inputmethods/LatinIME ../latinime-upstream
```

```bash
git -C ../latinime-upstream checkout android-17.0.0_r2
```

```bash
diff -ru ../latinime-upstream/java/src third_party/latinime/java/src
```

Do the same for `java/res`, `common/src` and `native/jni`. Every difference should carry a marker; a difference without one is a bug in the bookkeeping.

### Moving to a newer upstream

A large job, best done alone in its own branch:

1. Compare the old tag with the new one upstream, to see what upstream changed.
2. Bring those changes in, keeping every marked Futhok change. The removed folders stay removed; `checkNoNetworkCode` scans `third_party/latinime` and fails if network code comes back.
3. Run `./gradlew check`, and fix new lint findings or refresh the baseline (below).
4. Run the typing measurements before and after ([09 Testing](09-testing.md)): the engine and its ranking are upstream code.
5. Test the paths listed in [10 Recipes](10-recipes.md), "Change upstream LatinIME code": normal, password and web address fields, `EditText` and Compose fields, the bar in its voice and translator modes.
6. Update the tag and commit in `third_party/latinime/README.md` and THIRD_PARTY.md.

## The lint baseline

Upstream LatinIME has many lint findings of its own. They are recorded in `ime/lint-baseline.xml`, so that only new findings fail the build; `LogsTypedText` is one that must never be hidden there. docs/GUARDRAILS.md says to refresh the baseline only after an upstream update:

```bash
./gradlew :ime:updateLintBaseline
```

Then search the new file for `LogsTypedText`: it must not appear. A new lint version can also find new things in upstream code; read each before deciding it belongs in the baseline rather than being fixed. Findings in Futhok's own code are fixed, not baselined.

## Rebuilding the dictionary

The English dictionary is built by `tools/dict/` from downloaded public corpora and committed as `ime/src/dictionary/res/raw/main_en.dict`, so the app builds without the source data. The sources, the commands and every rule are in [docs/DICTIONARY.md](../docs/DICTIONARY.md). When rebuilding:

1. Download the sources into `dict-local/` (ignored by Git), recording their hashes. Don't add share-alike sources: wordfreq was taken out for that reason (docs/DECISIONS.md, 2026-12-24).
2. Count and build as in docs/DICTIONARY.md, "Rebuilding".
3. Measure the new file against the shipped one (docs/TYPING_EVAL.md).
4. Copy it over `main_en.dict` and add its SHA-256 to docs/DICTIONARY.md, "Shipping".
5. Rebuild `voice/src/main/assets/voice/common_words.txt` (`tools/dict/common_words.py`), and the apostrophe list if the counts changed (`tools/dict/apostrophes.py`).
6. A new corpus gets a row in THIRD_PARTY.md and, since it ships, a line on the licences screen (`AboutPagesTest` checks the dictionary's sources).

## Refreshing the model list

The voice models come from public repositories on Hugging Face. The app trusts only a list signed with the owner's key, and every file is pinned by revision, size and SHA-256 ([docs/MODELS.md](../docs/MODELS.md)), so a change upstream can't change what phones download. What can happen is a file going away. Check the pins against the servers, without downloading:

```bash
tools/models/models.py links
```

To change the list: edit `tools/models/catalog.json` and the pins, raise `version`, run `tools/models/models.py build`, and hand it to the owner to sign. `minAppVersion` holds a list back from apps too old to use it, and `format` changes only when old apps can no longer read the file.

The address for newer lists, `models_list_url`, is empty until there is a public one, so today a new list reaches phones only with an app update.

The speech detector's weights ship inside the app and are rebuilt with `tools/vad/vad.py` ([docs/VAD.md](../docs/VAD.md)).

## Signing keys

Four keys sign things. None of the private ones is in the repository, and none ever should be: `.gitignore` refuses the usual key files (`*.p12`, `*.jks`, `*.keystore`, `*signing-key*.pem`), and the scripts read them from the owner's home folder, outside the repository (the paths are at the top of `tools/release/release.py` and `tools/models/models.py`). Only the owner runs `keygen` and `sign`.

| Key | Signs | What the repository holds | If it is lost |
| --- | --- | --- | --- |
| Release key | The APKs testers install; and, by the owner's choice at the first upload, what Play App Signing sends testers (docs/PLAY.md) | Its certificate's SHA-256, `tools/release/certificate.sha256`; `release.py sign` refuses any other key | Phones refuse an update signed with another key. Every tester would have to uninstall, losing their settings and learned words. It can't be replaced |
| Upload key | App Bundles sent to Google Play | `tools/release/upload-certificate.sha256` | Google can reset it. That is why it is a separate key from the release key (docs/RELEASES.md) |
| Model list key (ECDSA P-256) | `models/src/main/assets/models/manifest.json`, as `manifest.json.sig` | The public key, `models/src/main/assets/models/manifest-key.pem` | Make a new pair and release a new app version: installed apps accept only the key they shipped with. Until then they keep their current list, which works offline forever |
| Debug key | Debug builds, including the build the owner types on every day | Nothing. `app/build.gradle.kts` sets no signing config, so debug builds use the Android SDK's default debug key on the computer that builds them | A debug build from another computer can't be installed over the installed one. Uninstalling deletes what the keyboard has learned; export it first (Data & Privacy, Learned words) and import it after |

docs/RELEASES.md says to back up the release key file and its password, separately. A key someone else gets is as bad as a lost one: whoever has it can sign updates or model lists that phones accept. For the model list key, docs/MODELS.md gives the same remedy as for a lost one: a new pair and a new app version. For the release key there is no replacement that installed phones accept.

A fork makes its own keys and changes the app ID (the developer guide, [Forking](README.md#forking)).

## The private and public repositories

Futhok was developed in a private repository. The source was published as [github.com/stadsport/futhok](https://github.com/stadsport/futhok) in December 2026 as one commit, by the owner's choice over publishing the private history (docs/DECISIONS.md, "The source goes into the public repository as one commit"; the developer guide, [History](README.md#history)). The history holds dictionaries built with share-alike data.

What follows from that:

- Development continues in the private repository. Updates are copied to the public one as one commit per change, only when the owner says so. The private history is never pushed there.
- Before a copy is published, it is searched for personal data: names, email addresses, phone numbers, recordings.
- Short commit numbers (such as `301de34`) and dates in the docs point to the private repository. Nobody outside can look them up, so the docs carry the reasons themselves.
- Every changed AOSP file says that it was changed, as its licence asks, since nobody can see the history.
- Users report problems on the public repository.

## Keeping docs true

A guide that describes code that is no longer there is worse than no guide. [10 Recipes](10-recipes.md), "Update the documentation when code changes", has the table of which doc covers what. Some extra rules:

- [CLAUDE.md](../CLAUDE.md), "Current phase", says which phase is in progress, and the task. Update it when a phase or task starts or ends. Agents read it first.
- Each phase's notes in `docs/phases/` say what is done and what is not. Don't describe planned work as done.
- [CONTRIBUTING.md](../CONTRIBUTING.md), [AGENTS.md](../AGENTS.md) and the [developer guide](README.md) repeat the build requirements (JDK, SDK platform, NDK version). Change them with the build.
- The guides in `developers/` link to classes and files. When you rename or move one, search the guides for it.
- Numbers in docs carry their device and date, so a reader can tell when they are out of date.

## A periodic health check

Every few months, or before a release:

- [ ] `./gradlew check` and all the Python tests pass on a clean checkout.
- [ ] `./gradlew check --dry-run` lists the guardrail tasks, and `ime/lint-baseline.xml` has no `LogsTypedText` entry.
- [ ] The typing measurements on both test sets match the latest numbers in docs/TYPING_EVAL.md.
- [ ] On the phone: `tools/privacy/check-network.sh` passes while idle, typing and dictating.
- [ ] On the phone: the self-test passes after installing, and a short dictation and a translation work with the internet off.
- [ ] `tools/models/models.py links` finds every model file where the list says.
- [ ] docs/PLAY.md's dates: anything due soon? Play's policy pages read again before an upload.
- [ ] New stable versions of AGP, Kotlin, Compose, LiteRT and LiteRT-LM: update one at a time, as above.
- [ ] A new Unicode emoji version (published about every September): docs/EMOJI.md.
- [ ] A new Android version out, or `targetSdk` behind Play's rule.
- [ ] THIRD_PARTY.md matches what the build uses: versions, and every component that ships.
- [ ] CLAUDE.md "Current phase" and the phase notes match what is actually going on.
- [ ] The keys are backed up, and the owner knows where.

## Where to go next

- [10 Recipes](10-recipes.md): step-by-step changes, including releases and adding libraries.
- [11 Troubleshooting](11-troubleshooting.md): known traps and how to debug.
- [09 Testing](09-testing.md): the checks every update ends with.
- [docs/RELEASES.md](../docs/RELEASES.md), [docs/MODELS.md](../docs/MODELS.md), [docs/PLAY.md](../docs/PLAY.md), [docs/GUARDRAILS.md](../docs/GUARDRAILS.md), [docs/DICTIONARY.md](../docs/DICTIONARY.md), [THIRD_PARTY.md](../THIRD_PARTY.md).
