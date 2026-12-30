# Futhok

<div align="center">

<img src="banner.png" alt="Futhok Logo" width="450px"></img>

[Overview](#overview) ·
[Features](#features) ·
[Requirements](#requirements) ·
[Source Code](#source-code) ·
[Developers](developers/)

</div>

## Overview

Futhok is a predictive software keyboard for Android which features adaptive autocorrect, swipe/glide/gesture typing, split wide layouts with an optional, adjustable ergonomic tilt, a layout editor, completely offline voice dictation with smart formatting and cleanup support, a built-in, in-line translator with both voice dictation and text-to-speech, full TalkBack accessibility support, and more. Aside from downloading its voice models during setup, Futhok operates completely offline, it does not store or track any of your data (including voice and typing data), does not require a login, it contains no ads, it is open source, and it is free forever.

Today's keyboards rewrite your text with AI in the cloud, collect metrics on how you type, do who-knows-what with your voice, and ship an autocorrect system that seems to get worse by the day. Futhok is designed from the ground up to be fast, smart, private and entirely offline, and to work for *you*, not for shareholders.

> [!WARNING]
> **Futhok is in development and testing.** This repository holds its source code, and is where its problems are reported and tracked.

### Offline First

The only time Futhok connects to the internet is to download its voice models, and only when you ask for them. After that, the two main models, Parakeet and Gemma, run right on your device. Parakeet turns your speech into text. Gemma then tidies it up: it takes out the "ums" and "ahs," and understands quick edits when you say things like "scratch that" and "no, wait" while dictating.

Typing never needs the models or the internet at all.

### Ready for the World

The same on-device models translate without leaving the keyboard or your app: type or dictate in one language and insert it in another, or have either side read aloud by your phone's own speech engine. Translation works between English and Spanish, French and Chinese today, with more languages to come. An optional third model handles spoken Chinese, for those who need it.

If you can speak more than one of the supported languages, natively or not, your feedback would be greatly appreciated.

### Actually Smart

Futhok's autocorrect learns where your fingers naturally land on your screen and adjusts to you, and you can tune this calibration by hand. Its predictions look at the words around the one you are typing, weigh them against the likely picks, and learn from your corrections. None of this uses a cloud service or a language model: your typing stays in the keyboard.

### Flexibility

Layout features like an ergonomic tilted split on large displays, a keyboard you can resize and move, and keys you can widen, move or remove make Futhok truly *your* keyboard. The system keys, like the Voice Input (Microphone) and Translate keys, can be re-positioned, including into the keyboard itself. Adjust troublesome function keys you hit by accident, put the mic key where it's easier to reach, or remove the emoji kit completely. 

### No Catch

Futhok is free. There is no subscription and no account, and there are no servers storing your data, because none is collected. Futhok was designed with one goal above all: to be the best keyboard on Android.

How it treats your data, in full: [Privacy Policy](PRIVACY.md).

## Features

- Adaptive self-learning auto-correct with optional manual tuning
- Intelligent auto-correct weighs likely words and learns from your corrrections
- On-device voice dictation with automatic cleanup, adding punctuation, removing "ums" and "ahs," and more
- Dictate corrections and formatting like "scratch that," "new line," or "bullet," to have them performed automatically
- Offline translator: instantly translate between English, Spanish, French, and Chinese (Mandarin) with more languages to come. One tap puts an translator above your keyboard. One more tap inserts your translated text into your app.
- Freely adjust keyboard position, width, and height
- Re-arrange and re-size key layout, or hide those you don't need
- Multiple color themes, light, dark, and black modes, and multiple font options.
- Split layout for landscape mode and large format displays, with optional and adjustable ergonomic tilt for better comfort & accuracy.
- Rich Emoji panel with frequently used, recently used, skin tone options, and description search.
- True haptic keypress feedback on supported devices

## Voice Models

Futhok downloads these only when you ask, from Hugging Face, and checks every file against a signed list before using it. Nothing else is downloaded, and none of them is needed for typing.

| Model | What it does | Made by | Download | License |
| --- | --- | --- | --- | --- |
| [Parakeet TDT 0.6B v3](https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3) | Turns speech into text | NVIDIA | 615 MB | CC BY 4.0 |
| [Gemma 4 E2B](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm) | Tidies dictated text; translates | Google | 2.5 GB | Apache 2.0 |
| [Fun-ASR-Nano](https://huggingface.co/litert-community/Fun-ASR-Nano-2512) | Optional: spoken Chinese | FunAudioLLM, Tongyi Lab | 1.3 GB | Apache 2.0 |
| [Phonon 2.5 English](https://huggingface.co/litert-community/Phonon-2.5-English) | Speech to text, offered only if Parakeet doesn't work on your phone | FermionResearch | 926 MB | CC BY 4.0 |

### Requirements
All four are the LiteRT builds published by litert-community. There are two bundles to pick from:

- **Standard:** Parakeet and Gemma, 3.1 GB, for phones with about 8 GB of memory. Dictation with cleanup, and the translator.
- **Lite:** Parakeet alone, 615 MB, for phones with about 6 GB. Dictation without cleanup.

Speech is told from silence by [Silero VAD](https://github.com/snakers4/silero-vad) (MIT), which is small enough to ship inside the app. The models run on your phone's processor or graphics chip with Google's LiteRT and LiteRT-LM. 

## Report a Problem

In Futhok, open its settings and choose **Report a Problem** (it is also in the layout editor). That opens a new report here with your Futhok version, Android version and phone model filled in. Or [open a report yourself](../../issues/new).

Reports are public, so please leave out anything private. Futhok never adds anything you typed or dictated.

## Source Code

Futhok is open source under the [Apache License 2.0](LICENSE). It is built on the Android Open Source Project's keyboard (LatinIME). Everything it uses, with each licence, is in [THIRD_PARTY.md](THIRD_PARTY.md).

- **Build it and find your way around:** [developers/](developers/), guides that explain every part of Futhok, for people and for AI coding agents
- **How it works:** [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)
- **Send a change:** [CONTRIBUTING.md](CONTRIBUTING.md)
- **Report a security problem, in private:** [SECURITY.md](SECURITY.md)

---

## AI-Assisted Development

I developed this project with the help of Claude Code (AI). I direct its development, perform real-world testing, and take responsibility for the published releases.

The Futhok app icon and logo was drawn by me, without AI assistance. Futhok's app design language and visual style was also hand-drawn & designed, although Futhok's actual visual style and interface was implemented by Claude Code.

### Why make this?

Simply put, I made Futhok for myself, first. I wasn't satisfied with existing options, and I'm too opinionated about what I want. Futhok is also created using agentic coding (AI), and I am reluctant to point generated code I can't personally explain at someone else's existing project. I am a software designer and product manager by day, meaning I understand the stack, the process, deployment, and maintenance, and I make every effort to test Futhok thoroughly; it is my daily driver. That said, on this project, I am an individual developer, Futhok is free, and it is offered with no warranty of any kind.


## "Futhok"?

Futhark is the runic alphabet. The glyph is the rune Ansuz, associated with communication, inspiration, wisdom, messages and listening, and a symbol for the voice of Odin.

"Thock" is the satisfying sound and feel of a good, weighty mechanical keyboard.
