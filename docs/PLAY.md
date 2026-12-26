# Google Play

Getting Futhok into closed testing on Google Play, and how the app stands against the Developer Program Policies. Read against the policy pages as they were on 2026-12-24. This is a review of the code and of what the app declares, not legal advice; the owner accepts the terms and answers Play's forms.

## Decided at the first upload, and permanent
- **The app ID.** It is still `dev.flowtype.app`, from before the rename. Play never lets an app change it. Changing it now means a new app for everyone who sideloaded 0.2.0: they would install the Play one beside the old one and export and import their words.
- **The signing key.** Play App Signing holds the key that signs what testers get. Choosing the existing release key (`~/.config/flowtype/release-key.p12`) lets those who sideloaded 0.2.0 update from Play and keep everything; a key that Google makes does not. Either way Play wants a separate upload key for the bundles sent to it. Only the owner handles keys.

## What Play needs that isn't there yet
1. **A privacy policy at a public address**, linked in Play Console. Required of every app, also one that collects nothing, and before closed testing. It must name the developer and a privacy contact and say what is accessed, kept and deleted; not a PDF. The app's Data & Privacy page already says all of it apart from the contact. Published 2026-12-24 at https://github.com/stadsport/futhok/blob/main/PRIVACY.md, with the owner's contact address: public, not a PDF, and only the owner can change it, which is what Play asks. Its source is `PRIVACY.md`. That address goes into Play Console.
2. **The policy in the app:** done 2026-12-24. The Data & Privacy page is the text inside the app, and ends with the contact address and a button that opens the public page.
3. **An app bundle (.aab).** `tools/release/release.py bundle` builds it since 2026-12-24, and `sign-bundle` signs it with the upload key (docs/RELEASES.md).
4. **The data safety form**, also for closed testing. "Collected" means sent off the phone, and data handled only on the phone isn't declared: no data collected, none shared. To weigh: the model download shows Hugging Face the phone's internet address, as every download does; nothing about the user is sent.
5. **The listing and the forms:** name, descriptions, screenshots, icon, content rating, audience, ads (none), and a contact address that is public.

## How the app stands

| Policy | What it asks | The app | Verdict |
| --- | --- | --- | --- |
| Target API | 36 for new apps since 2026-08-31 | targets 36, minimum 31 | Meets it |
| Microphone | a runtime request with a clear reason, in context; a disclosure before it if the use isn't expected | asked from the setup step or the Dictation card, each saying it listens only once started and that sound never leaves the phone; never asked from the keyboard itself; the bar shows listening | Meets it |
| Background microphone | a declared foreground service and a video | none: the keyboard is on screen whenever it listens, and stops when it closes or the screen goes off | Nothing to declare |
| Contacts | only what current features need; from 2027-01-27 broad access only for core functionality, otherwise Android's contact picker | no contacts permission since 2026-12-24; Contact Names is removed | Meets it |
| Downloaded code | no dex, JAR or .so from outside Play | the model list holds only `.tflite`, `.litertlm` and `.json`, checked by SHA-256 against a signed list; none is run as code by the app | Meets it |
| Downloaded files | ask first and show the size | each bundle shows its size and the free space before Download; since 2026-12-24 so does the other model offered when one fails its test | Meets it |
| Downloads after a restart | data transfer jobs only when the user started them | resumes only a download the user started; the job is user-initiated | Meets it |
| Data safety | see above | no accounts, analytics, ads or crash reports; the keyboard and voice processes are denied the internet by the manifest | Declare nothing collected |
| User dictionary, notifications, vibration | not named by the policies read | Android's personal dictionary; download progress | Nothing found |
| AI-generated content | apps that generate content from prompts need a way to report it without leaving the app; chatbots and image makers are named, rewriting and translating are not | cleanup and the translator rewrite the user's own words on the phone; Report a Problem is on Home and in the layout editor since 2026-12-24 | Likely meets it. The report is finished in the browser, on GitHub, and needs an account there; the policy says "without needing to exit the app" |
| Keyboards | nothing specific in the pages read | | |
| 16 KB pages | not found in the pages read | every native library is aligned to 16 KB anyway | Fine either way |

## Coming, with dates
- **2027-02-15, code optimisation** (announced 2026-12-09): apps with more than 10 MB of DEX must have at least 25% of it optimised, shrunk and obfuscated. The release has 29.6 MB and R8 is off. Turning it on needs keep rules for the native engine, LiteRT and LatinIME's reflection, and a full round of testing.
- **2027-02-15, memory:** use must stay under Play's published 90th-percentile thresholds. Not measured against them. The voice models are the app's big memory use, in their own process, while dictating.

## Closed testing, and after
- Closed testing can start once the app's setup in Play Console is complete.
- A personal developer account made after 2023-11-13 needs 12 testers opted in for 14 days running before it may ask for production. Older and organisation accounts don't.
- Testers on Play get updates by themselves and no Play Protect questions, which the sideloaded file has.

## Not checked
The listing's own wording and pictures, the content rating, export rules (the app uses Android's HTTPS and SHA-256 and signature checks, and has no encryption of its own), the licences of the models as files that Play users download (THIRD_PARTY.md), and anything on pages that didn't load: Play's text on 16 KB pages was not found.
