# Futhok Privacy Policy

Last updated: 30 December 2026

Futhok is a keyboard for Android with offline voice dictation and translation. It is made by the developer of this repository (GitHub: stadsport).

**In short: Futhok collects nothing. What you type, say, copy or translate stays on your phone. There are no accounts, ads, analytics or crash reports, and no servers that receive your data.**

## What Futhok can access, and what it does with it

**What you type.** It is never sent anywhere and never written to logs. To improve suggestions, Futhok remembers words you type and averages of where your taps land, in its own private storage on your phone. Both can be turned off in its settings (Learn from Your Typing, Adapt to Where You Tap). In password fields, and in fields that ask keyboards not to learn, such as incognito tabs, it shows no suggestions and learns nothing.

**The microphone.** Futhok listens only from when you start dictation with the mic key until you let go of it or tap it again, move the cursor, type, or close the keyboard. If you are still speaking when you let go or tap, it hears out the word, a fifth of a second. While it listens, the bar above the keys shows it. Your speech is turned into text on your phone. The sound is held only in memory while you dictate; it is never saved, sent anywhere or logged, and neither is the text it becomes, apart from what goes into the field you are typing in. To help if you report a problem, Futhok keeps how long your last 10 dictations took: times, word counts and whether the text was tidied up, never the words or the app.

**Cleanup and translation.** If you use them, a second model on your phone tidies dictated text or translates the text in the translator's box. It runs in a part of Futhok that Android blocks from the internet. The texts are held only in memory. So that a name comes out the same way when you say it again, names in what you dictated are kept in memory for ten minutes, for the field you are typing in.

**Reading aloud.** The translator's speakers read a text aloud only when you tap one. For that, Futhok hands the text to your phone's text-to-speech app, which is usually Google's. Futhok asks it to use only voices on the phone and not to go online, but that app is not part of Futhok and has its own privacy policy.

**The clipboard.** Futhok looks at what you copy only if you turn on Clipboard History, which is off unless you do. It then keeps the last 20 texts for an hour each, in memory only, or only the latest if you choose that. If you choose to keep them for 4 hours, a day or a week, they are also saved on your phone, encrypted, so that they last through a restart. That file is never backed up or sent anywhere, and choosing an hour or less, turning Clipboard History off or clearing it deletes it. Futhok leaves out what apps mark as sensitive, as password managers do, and what you copy in a password field.

**Futhok Stash.** Futhok Stash keeps only what you add to it yourself: pictures you pick from your files or share to it from another app, and notes you write. A note you write in the keyboard is kept only when you tap Save, and the keyboard learns no words from it. Futhok never adds anything by itself. Everything in it is saved on your phone, encrypted with a key that Android keeps for Futhok, and is never backed up or sent anywhere. It leaves Futhok only in a file you export yourself from Futhok's settings, and that file isn't encrypted, so anyone who has it can see what is in it. Before a picture is kept, Futhok removes what photos carry besides the picture, such as where it was taken, the camera and the date. Futhok never downloads anything for it: a link you share is kept as a note, not opened. When you put a picture into an app, or copy one, Futhok hands it to that app alone, through a link that only works for a day; from then on the picture is the app's, as anything you send with it is.

**Your personal dictionary.** Words you add go into Android's own personal dictionary, which other keyboards on your phone can read too.

**Contacts, location, photos, files.** Futhok does not ask for permission to them. It sees only the pictures you pick or share to Futhok Stash yourself.

## The internet

The keyboard and the voice features run in parts of the app that Android blocks from the internet. One separate part can connect, for one purpose: downloading the voice models, and only when you ask for them. The files come from Hugging Face (huggingface.co), whose servers see your internet address and which files you fetch, as any download does. Futhok sends nothing about you or your typing.

The files that can be downloaded, and nothing else:

| Model | Used for | Made by | Fetched from |
| --- | --- | --- | --- |
| Parakeet TDT 0.6B v3 | Turning speech into text | NVIDIA | huggingface.co/litert-community/parakeet-tdt-0.6b-v3, and its word list from huggingface.co/nvidia/parakeet-tdt-0.6b-v3 |
| Gemma 4 E2B | Tidying dictated text, and translating | Google | huggingface.co/litert-community/gemma-4-E2B-it-litert-lm |
| Fun-ASR-Nano | Spoken Chinese, only if you add it | FunAudioLLM, Tongyi Lab | huggingface.co/litert-community/Fun-ASR-Nano-2512 |
| Phonon 2.5 English | Speech to text, only if Parakeet doesn't work on your phone and you accept the offer | FermionResearch | huggingface.co/litert-community/Phonon-2.5-English |

These are files of numbers that Futhok runs itself. They are not services: once downloaded they work with no connection, in the parts of Futhok that Android blocks from the internet, and their makers receive nothing from your phone. Futhok checks each file against a signed list before using it.

**Report a Problem** opens a page on GitHub in your browser, with your Futhok version, Android version, phone model and its memory, where each voice model runs, and the times of your last 10 dictations filled in for you to read first. Nothing is sent unless you submit the report there, under GitHub's own privacy policy.

## Sharing

Futhok shares no data with anyone, including its developer. There is nothing to share.

## Keeping and deleting

Everything Futhok remembers is on your phone: learned words, where your taps land, your Names & Terms, your settings, the downloaded models, the times of your last 10 dictations, what you keep in Futhok Stash and, if you choose to keep copied text for longer than an hour, your clipboard history. It is left out of phone backups and transfers. You can erase the learned words in Futhok's settings under Data & Privacy, and removing the app or clearing its data in Android's settings deletes everything. As no data reaches the developer, there is nothing for the developer to delete.

## Security

Learned words are kept in storage that Android encrypts and keeps locked until you first unlock the phone after it starts. Saved clipboard history and Futhok Stash are encrypted as well, with a key that Android keeps for Futhok and that never leaves the phone. Model downloads use HTTPS, and every file is checked against a signed list before it is used.

## Children

Futhok is not aimed at children, and collects no data from anyone.

## Changes

Changes to this policy appear on this page, with a new date.

## Contact

Questions about privacy: contact@mhallenir.com.

You can also [open an issue](../../issues/new) in this repository. Issues are public, so don't include anything private there.
