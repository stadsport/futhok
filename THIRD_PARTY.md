# Third-party components

Add a row in the same commit that adds the component. Record the exact version and confirm the license at that version.

| Component | Version | License | Attribution required | Used for |
| --- | --- | --- | --- | --- |
| AOSP LatinIME | `android-17.0.0_r2` (`ccff438`) | Apache 2.0 | Yes (NOTICE) | Typing engine, dictionary (spike) |
| AOSP English dictionary (`main_en.dict`) | 2014-10-31 (version 54) | Apache 2.0 as part of LatinIME, whose notice says: "Includes Dictionaries © Lexiteria LLC. Used by permission." | Yes (NOTICE) | Not in this repository and not shipped. Futhok's own dictionary replaces it; its offensive marks, demoted spellings and rare-name spellings are reused |
| AndroidX core, annotation, customview | 1.17.0, 1.9.1, 1.1.0 | Apache 2.0 | Yes (license notice) | Needed by LatinIME |
| Jetpack Compose (BOM 2026.06.01: UI and foundation 1.11, Material 3 1.4), AndroidX Activity Compose | 2026.06.01, 1.13.1 | Apache 2.0 | Yes (license notice) | The settings screens (`:settings`). The newer Compose 1.12 needs compileSdk 37, which the project does not use yet |
| Space Grotesk, Space Mono, Inter, Atkinson Hyperlegible, Nunito (Google Fonts) | Copied 2026-12; licence texts next to each font in `ime/src/main/assets/fonts/` | SIL Open Font License 1.1 | Yes (licence text with the font) | Key fonts, chosen in Appearance |
| Leipzig Corpora Collection: `eng_news_2025_1M`, `eng_news_2024_1M`, `eng-com_web-public_2018_1M`, `eng_wikipedia_2016_1M` | Downloaded 2026-12-20, hashes in `dict-local/download/leipzig.sha256` | CC BY 4.0 | Yes | Word frequencies, spellings and next-word pairs of the English dictionary (`docs/DICTIONARY.md`); the `leipzig` dictionary ships in the app |
| wordfreq English data (`large_en.msgpack.gz`), by Robyn Speer | 3.1.1, commit `912caf6` | CC BY-SA 4.0 (data) | Yes, for the versions that used it | Not used since 2026-12-24. Until then, releases 0.1.0 to 0.2.1 and earlier versions of the dictionary, never published here, used it to choose which words to include, never for frequencies |
| List of Dirty, Naughty, Obscene and Otherwise Bad Words (LDNOOBW), English | Commit `5faf2ba` | CC BY 4.0 | Yes | Possibly-offensive marks for dictionary words the AOSP dictionary lacked |
| Tatoeba English sentences | Downloaded 2026-12-20 | CC BY 2.0 FR | Yes, if results built on it are published | Typing measurements only, downloaded locally, not shipped or committed |
| Leipzig `eng_news_2023_10K` | Downloaded 2026-12-20 | CC BY 4.0 | Yes, if results built on it are published | Typing measurements only, downloaded locally, not shipped or committed |
| JSR 305 annotations | 3.0.2 | BSD 3-Clause | Compile time only, not shipped | Needed by LatinIME |
| JSON in Java (`org.json:json`) | 20250517 | Public domain | No; tests only, not shipped (Android has its own copy) | Unit tests of `:models` |
| Silero VAD | v5.1.2 (`silero_vad.onnx`, SHA-256 `2623a295…f788f`) | MIT | Yes (licence text) | Telling speech from silence in dictation. Its 16 kHz weights ship in `voice/src/main/assets/voice/silero_vad_v5.bin`, written by `tools/vad/vad.py`; the network is rewritten in Kotlin (`SileroVad.kt`), see `docs/VAD.md` |
| LibriSpeech test clips | 30 clips, `eval/stt/librispeech.tsv` | CC BY 4.0 | Yes | Benchmarks, downloaded locally. One clip (1221-135767-0005, from test-clean, converted to raw PCM) ships in the app for the self-test: `voice/src/main/assets/voice/self_test.pcm` |
| Kotlin standard library | 2.4.21 | Apache 2.0 | Yes (license notice) | Kotlin runtime |
| Kotlin compiler (Gradle plugin) | 2.4.21 | Apache 2.0 | No, build tool | Replaces AGP's built-in 2.2 compiler; LiteRT 2.5 needs 2.4 |
| LiteRT (`litert-ynnpack`, `litert-gpu`, `litert-api`) | 2.5.0 | Apache 2.0 | Yes (license notice) | Running models on CPU and GPU (app and bench app) and NPU (bench app); brings Guava 33.5.0, AndroidX lifecycle and Kotlin coroutines (Apache 2.0) |
| LiteRT Qualcomm NPU runtime (`litert-npu-runtime-qualcomm`) | 2.5.0 | Apache 2.0 | Yes (license notice) | NPU dispatch (bench app only; in the app it may only ever go in the `full` flavor) |
| Qualcomm QNN runtime (`com.qualcomm.qti:qnn-runtime`) | 2.53.0, only `libQnnHtp`, `libQnnHtpV79Stub/Skel`, `libQnnSystem` | Qualcomm AI Hub Model License (proprietary) | Read the license before shipping | NPU (bench app only); in the app `full` flavor only, never `foss` |
| Libraries inside LiteRT and LiteRT-LM | As in their packages | Several; listed in each package's `THIRD_PARTY_NOTICE.txt` | Yes | `:voice` copies both notices into the app when it is built, and the licences page shows them |
| LiteRT-LM (`litertlm-android`) | 0.21.0 | Apache 2.0 | Yes (license notice) | Running the cleanup model; brings `litert-ynnpack` (replaces `litert`, same classes), Gson 2.14.0, kotlin-reflect 2.4.0 and kotlinx-coroutines 1.11.0 (Apache 2.0). Contains model download code that Futhok must not call outside `:models` |
| Gemma 4 E2B instruction-tuned (Google), LiteRT-LM build by litert-community | Pinned in `models/src/main/assets/models/manifest.json` and `tools/bench/models.json` | Apache 2.0 | Yes | The cleanup model. The app downloads it when the user asks; not committed or bundled |
| Fun-ASR-Nano (FunAudioLLM, Tongyi Lab, based on Qwen3-0.6B), LiteRT-LM build by litert-community | Pinned in `models/src/main/assets/models/manifest.json` and `tools/bench/models.json` | Apache 2.0 | Yes | The optional speech-to-text model for Chinese. The app downloads it when the user asks; not committed or bundled |
| Qwen3.5 2B and 0.8B (Alibaba), LiteRT-LM builds by litert-community | Pinned in `tools/bench/models.json` | Apache 2.0 | Yes | Cleanup candidates, not chosen; downloaded locally, not committed |
| LiteRT speech recognition sample (google-ai-edge/litert-samples) | `main`, 2026-12-20 | Apache 2.0 | Yes (license notice) | TDT decoding loops in `voice/.../Parakeet.kt` and `Phonon.kt` are adapted from it |
| Parakeet TDT 0.6B v3 (NVIDIA), LiteRT conversion by litert-community | Pinned in `models/src/main/assets/models/manifest.json` and `tools/bench/models.json` | CC BY 4.0 | Yes | The speech-to-text model. The app downloads it when the user asks; not committed or bundled |
| Phonon-2.5 English (FermionResearch, based on Parakeet TDT 0.6B v3), LiteRT conversion by litert-community | Pinned in `models/src/main/assets/models/manifest.json` and `tools/bench/models.json` | CC BY 4.0 | Yes | The speech-to-text model, only if Parakeet fails its self-test. The app downloads it when the user asks; not committed or bundled |

Other candidates and their expected licenses are in `docs/PLAN.md`.
| Unicode emoji data (`emoji-test.txt`) and CLDR English annotations (`en.xml`) | Emoji 18.0; CLDR `main`, 2026-12-22 | Unicode License V3 | Yes (license notice) | Built into `ime/src/main/assets/emoji/emoji.txt` by `tools/emoji/emoji.py`; the source files are not committed |
