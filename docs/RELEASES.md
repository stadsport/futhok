# Releases for testers

Testers get the `full` flavor as a signed release APK. It can't be debugged, so its private data can't be read over USB, and it has no practice screens. It isn't minified: the code is the same as in the debug build. The guide to send with it is `docs/TESTERS.md`.

## Steps
1. Raise `versionCode`, and `versionName` as fits, in `app/build.gradle.kts`, and commit. The first release is 0.1.0 (2).
2. `tools/release/release.py build` refuses uncommitted changes, runs `./gradlew check`, and builds the unsigned APK.
3. Try it on the emulator, signed with a throwaway key.
4. The owner: `tools/release/release.py sign`. It asks for the password and writes `releases-local/futhok-<name>-<code>.apk` (not committed). It refuses debug builds, a version code that isn't above the last one in that folder, and another key than the one in `tools/release/certificate.sha256`.
5. Add it to the table below and commit, the first time with `certificate.sha256`.

## The App Bundle for Google Play
Play takes an App Bundle (`.aab`), not an APK, and makes each phone's APK from it.

1. The owner, once: `tools/release/release.py keygen-upload` makes `~/.config/flowtype/upload-key.p12`. It only proves to Google who is uploading. If it is lost or leaks, Google can reset it; the release key can't be replaced that way, which is why they are two keys.
2. `tools/release/release.py bundle` refuses uncommitted changes, runs `./gradlew check`, and builds the unsigned bundle.
3. The owner: `tools/release/release.py sign-bundle` writes `releases-local/futhok-<name>-<code>.aab` (not committed). It refuses another key than the one in `tools/release/upload-certificate.sha256`, which the first signing writes: commit it.
4. The owner uploads it in Play Console. At the first upload, Play App Signing asks which key signs what testers get: choose the existing release key, not a new one from Google, so that phones with a file from outside Play can update (docs/PLAY.md).

The bundle has every language in it (`enableSplit = false` in `app/build.gradle.kts`): Play would otherwise fetch missing ones over the internet later. An APK and a bundle of the same version have the same version code; every upload to Play needs a higher one.

## The key
- The owner makes it once with `tools/release/release.py keygen`: `~/.config/flowtype/release-key.p12`, RSA 4096, valid for 50 years, with only the name "Futhok" in it. Java's own tools ask for the password; the script never sees it.
- **Back up the file and the password, separately.** Phones refuse an update signed with another key, so without them every tester has to uninstall and loses their settings and learned words.
- The owner's phone runs the debug build, which has the same app ID and another key. The release can't be installed over it.

## Google's rules for apps outside the Play Store
Looked up on 2026-12-23, from [Google's announcement](https://developer.android.com/blog/posts/android-developer-verification-rolling-out-to-all-developers-on-play-console-and-android-developer-console):
- Since 2026-09-30, certified phones in Brazil, Indonesia, Singapore and Thailand are the first to require apps from verified developers. The rest of the world is planned for 2027.
- An unregistered app can still be installed with adb or through Android's "advanced flow".
- Developers with a Play Console account verify and register apps there; it doesn't mean publishing in the Play Store. Google also has a limited account for up to 20 devices. Registering ties the app ID to the signing key, so settle on the ID first.

## Before a public release
- The app ID is still `dev.flowtype.app`. Changing it makes a new app for everyone who has it.
- `docs/PLAN.md` and `THIRD_PARTY.md` list what else is open.

## Released
| Version | Date | Built from | SHA-256 of the APK |
| --- | --- | --- | --- |
| 0.1.0 (2) | 2026-12-23 | `061b791` | `1cdd5f3ce8aa4bcfeac12ee157858e8e4de91b13631a491a3d2a22706e570bc3` |
| 0.1.1 (3) | 2026-12-23 | `6e1d891` | `3c5ef7923a418c6d1c4bbbfc97d9da5d06fd47d1d3aa8c16bb508b7ec747954b` |
| 0.2.0 (4) | 2026-12-24 | `120baa4` | `1a83b0449d5beacf7296f6d6161ac5e54a27236e0dc14ec140f49f3a753ab686` |
| 0.2.1 (5) | 2026-12-24 | `5ecda4d` | `d27510eb1146f6be163f6f7769474a666b457f9bbca667dbed2ee8e3d184f330` |
| 0.2.2 (6) | 2026-12-24 | `8bffe37` | No APK: an App Bundle for Google Play only, `c47908cccba892ee79e2ca980568c8af122d1dbf71ed7e9b4598f7bab5ba5a2f` |
| 0.2.3 (7) | 2026-12-25 | `301de34` | No APK: an App Bundle for Google Play only, `2cd1b7525ff8745879f8cd55f19a06427a5cfd047bf9c72b3873de0e010194cd` |
| 0.2.4 (8) | 2026-12-25 | `4c604a5` | No APK: an App Bundle for Google Play only, `ef7bd6cc956df4daac387eb9e92bf67a2ab42d467e15b9cc45c5a55378934868` |
| 0.2.5 (9) | 2026-12-26 | `34a6adc` | `85a66ba8146abafd28284b7d28b7c0e0405d0a6f2f80fce6bc590ec0b7f8593f`; App Bundle for Google Play `b4212ece97d76ecfbf5e8ea4a3537fbacb60bc5577c3f87b548131d696831de8` |
