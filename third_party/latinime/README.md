# AOSP LatinIME (vendored)

- **Upstream:** https://android.googlesource.com/platform/packages/inputmethods/LatinIME
- **Pinned at:** tag `android-17.0.0_r2`, commit `ccff43873e99c1d039b65ce79fe68f27cc744108` (2026-08-14)
- **License:** Apache 2.0 (see `NOTICE`)

## What was copied
`java/src`, `java/res`, `java/AndroidManifest.xml` (reference only, not used by the build), `java/proguard.flags`, `common/src`, `native/jni` (without its tests) and `NOTICE`.

Also copied, for building dictionaries on a computer: `tools/dicttool` (without its build file and shell test) and the test-side sources it compiles with, `tests/src/.../latin/makedict/` and `tests/src/.../latin/utils/ByteArrayDictBuffer.java`.

Left out: the upstream build files, the other tests and tools, the `dictionaries/` word lists, and every bundled dictionary except the placeholders `main.dict` and `empty.dict`. The English `main_en.dict` was there until 2026-12-25; the notice names Lexiteria LLC for the bundled dictionaries, "used by permission", so it is not republished. Futhok ships its own (`docs/DICTIONARY.md`).

## Local changes
Every changed file says so: at the change, with a comment starting `Futhok:` or `FlowType:`, or near its top ("changed from the AOSP original"). To see a change in full, compare with the upstream tag above.

Removed (FlowType has no dictionary downloads, network access, accounts or spell checker): `dictionarypack/`, `latin/network/`, `latin/accounts/`, `latin/spellcheck/`, `BinaryDictionaryFileDumper`, `DictionaryPackInstallBroadcastReceiver`, `AccountsSettingsFragment` and `personalization/AccountUtils`. Their unused resources are left in place. The contacts dictionary was removed too, then restored as an opt-in setting (off by default, no account addresses, no prompt from the keyboard).

Log calls that printed typed words now print lengths instead, or nothing (marked `FlowType: never log typed text`).
