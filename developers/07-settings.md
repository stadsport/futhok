# 07 Settings

This page covers the `:settings` module: the settings app the user opens from the app icon, the first-time setup, the search on the first page, Report a Problem, and how a value set here reaches the keyboard. Read [01 Concepts](01-concepts.md) first for the processes and modules. For the visual rules, [docs/STYLE.md](../docs/STYLE.md) is the reference; for TalkBack, [docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md).

## Overview

The settings are one Android activity, [FlowSettingsActivity.kt](../settings/src/main/kotlin/dev/flowtype/settings/FlowSettingsActivity.kt), drawn with Jetpack Compose. Compose is Android's newer UI toolkit: screens are Kotlin functions marked `@Composable` that redraw when the state they read changes. The keyboard itself is drawn with classic Android views, as LatinIME always was; only the settings use Compose.

Some facts that shape the whole module:

- **Same process as the keyboard.** `:settings` runs in the app's main process, beside the keyboard (`:ime`). Both read and write the same preferences file, so a change in the settings reaches the keyboard straight away. `:settings` depends on `:ime` (for its preference keys and style helpers) and on `:models` (for the voice model status and downloads); see [settings/build.gradle.kts](../settings/build.gradle.kts).
- **No network.** The module has no network code; the build check in [08 Privacy](08-privacy.md) fails if it gets any. Downloads are started here but run in the `:models` process.
- **One activity, many pages.** Navigation is a single `Page` value kept in Compose state, not Android's back stack of activities.
- **Upstream screens are mostly gone.** LatinIME's old preference screens are replaced, apart from three that still open on their own ([OldScreens](#oldscreens)).

```mermaid
flowchart LR
    icon[App icon] --> A[FlowSettingsActivity]
    list[Android's keyboard list] --> A
    key[Keyboard's settings button] --> A
    note[Download notification] -->|EXTRA_OPEN_PAGE| A
    mic[Mic key, no permission yet] -->|EXTRA_OPEN_VOICE_PAGE + EXTRA_ASK_MICROPHONE| A
    A --> N[SettingsNavigation: one Page at a time]
    N --> P[(Default preferences file)]
    P --> K[Keyboard: Settings / SettingsValues, FlowPrefs]
```

## How the settings open

Every way into the settings lands on `FlowSettingsActivity`. [FlowSettingsTest.kt](../settings/src/test/kotlin/dev/flowtype/settings/FlowSettingsTest.kt) checks each entry point names that class:

| Entry point | Where it is named | What it opens |
| --- | --- | --- |
| App icon | the launcher `<activity>` in [app/src/main/AndroidManifest.xml](../app/src/main/AndroidManifest.xml) | Home, or setup for someone new |
| Android's keyboard list | `android:settingsActivity` in `third_party/latinime/java/res/xml/method.xml` | Home, or setup for someone new |
| The keyboard's settings button | `FlowSettings.ACTIVITY` in [FlowSettings.java](../ime/src/main/java/dev/flowtype/ime/FlowSettings.java), used by `LatinIME.launchSettings` | Home, or Report a Problem with `FlowSettings.EXTRA_REPORT` |
| The download notification | `ModelDownloads.SETTINGS_CLASS` in `:models` | Voice Dictation (`ModelDownloads.EXTRA_OPEN_PAGE`) |
| The mic key, before the microphone is allowed | `Dictation.EXTRA_OPEN_VOICE_PAGE` and `Dictation.EXTRA_ASK_MICROPHONE` | Voice Dictation, which asks for the microphone at once |

The keyboard names the activity as a string rather than linking to it, because `:settings` depends on `:ime` and not the other way round.

`readRequest` in the activity turns each extra into a counter (`voiceRequests`, `micRequests`, `reportRequests`). `SettingsNavigation` remembers how many it has already acted on, so a request opens its page once, also after Android recreates the activity.

The activity also re-checks things Android owns, such as whether Futhok is turned on as a keyboard: it bumps a `resumes` counter on every resume, on window focus (the keyboard picker is a dialog over the window), and when `Settings.Secure.ENABLED_INPUT_METHODS` or `DEFAULT_INPUT_METHOD` change. Pages pass `resumes` to `remember(resumes) { ... }` to read the state again.

## Navigation

`Page` is an enum in `FlowSettingsActivity.kt`: `HOME, SETUP, APPEARANCE, TYPING, TUNE, SOUND, VOICE, VOCABULARY, PRIVACY, LICENCES, LICENCE_TEXT, REPORT`. `SettingsNavigation` holds the current one with `rememberSaveable`, so it survives rotation and folding.

- **First page.** `SetupSteps.opensFirst(begun, finished, keyboard)` decides between Setup and Home when the activity starts.
- **Back.** Most pages go back to Home. The exceptions are in the `back` lambda: a licence text goes back to the list, Names & Terms to Voice Dictation, the tune-up to Typing & Swiping, and Voice Dictation back to Typing & Swiping when it was opened from the translator's card there.
- **Scroll position.** `rememberSaveableStateHolder` keeps each page's state while another is open. The page you leave is cleared, so it starts at the top next time; the page you return to keeps its place.
- **Search target.** When the search opens a page, `LocalSearchTarget` carries the setting's title to it (see [Settings search](#settings-search)).

## The pages

The page functions are in [settings/src/main/kotlin/dev/flowtype/settings/pages](../settings/src/main/kotlin/dev/flowtype/settings/pages). Titles below are as the user sees them (from [strings.xml](../settings/src/main/res/values/strings.xml)).

| Page | Function, file | What it holds |
| --- | --- | --- |
| Home ("Futhok") | `HomePage`, `HomePage.kt` | The search box; a card leading to setup while Futhok isn't on or in use, else a card suggesting the voice models (until "Not now"); links to every page below; Languages (Android's own picker, through `OldScreens.openLanguages`); Debug Settings in debuggable builds only; the version line (`versionLine`, which says `full` or `foss`) |
| Set up Futhok | `SetupPage`, `SetupPage.kt` | First-time setup, one step per page ([First-time setup](#first-time-setup)) |
| Appearance & Layout | `AppearancePage`, `AppearancePage.kt` | Light or Dark, Theme (each drawn as a small keyboard), Accent Color, Key Font, Label Size, Split Keyboard, Number Row (one switch per screen width), Keyboard Size & Position (only a reset; the editing is on the keyboard), Custom Input Styles (an old upstream screen) |
| Typing & Swiping | `TypingPage`, `TypingPages.kt` | Text Correction: Autocorrect, Auto-Capitalization, Double-Space Full Stop, Adapt to Where You Tap (with "Tune it now"). Swiping: Swipe Typing, Floating Word, Swipe Trail. Suggestions: Show Suggested Words, Next-Word Suggestions, Emoji, Learn from Your Typing, Block Offensive Words. Then Clipboard History, Translator (with whether this phone has the model it needs), Personal Dictionary (Android's screen, or upstream's where the phone has none) |
| Tune to Your Taps | `TunePage`, `TunePage.kt` | Sentences to tap, from which the keyboard learns where this user's fingers land. Uses a plain `EditText` (`TuneEditText`) because a Compose text field can't ask the keyboard not to learn the sentences. Says why there is nothing to tune when a screen reader is on |
| Sound & Feel | `SoundPage`, `SoundPages.kt` | Vibration (with click strength and delete ticks), Key Sounds (with volume), Long-Press Delay, Key Popups, Key Popup Linger, Fixed Vibration Length, Emoji on Physical Keyboards |
| Voice Dictation | `VoicePage`, `VoicePage.kt` | The models' download card, Dictation (on or off, the microphone permission, what the mic key does), Clean Up Dictation, a link to Names & Terms, changing between bundles, Chinese Dictation, Installed (test results, space used, check for updates, delete), Use Mobile Data, Where the Files Come From ([The Voice page](#the-voice-page-from-the-users-side)) |
| Names & Terms | `VocabularyPage`, `VocabularyPage.kt` | The words dictation should spell right, each with an optional "sounds like"; at most `VocabularyList.MAX` |
| Data & Privacy | `PrivacyPage`, `PrivacyPage.kt`, `LearnedWordsCard.kt` | Learned Words (size, export, import, delete), then reading cards on what Futhok keeps and reads, then the policy and contact ([Data & Privacy](#data--privacy-and-aboutpagestest)) |
| Open Source Licenses | `LicencesPage`, `LicencesPage.kt`, `Licences.kt` | Everything open source that ships; each opens `LicenceTextPage` with its notice and full text |
| Report a Problem | `ReportPage`, `ReportPage.kt`, `Report.kt` | Opens GitHub's new-issue page in the browser ([Report a Problem](#report-a-problem)) |

Helpers that are not pages: `VoiceStatus.kt` (everything the voice cards show, read in one go), `KeyPreviewColors.kt` (the keyboard theme's colours for the small keyboard previews), and `SetupSteps.kt` / `SetupArt.kt` (setup's logic and pictures).

## Theme, tokens and components

The settings follow the keyboard's own look. [FlowTheme.kt](../settings/src/main/kotlin/dev/flowtype/settings/ui/FlowTheme.kt) reads the keyboard's mode, theme and accent preferences (`KeyboardStyle.PREF_MODE`, `PREF_THEME`, `PREF_ACCENT`) and recolours as they change.

- **Tokens.** [FlowTokens.kt](../settings/src/main/kotlin/dev/flowtype/settings/ui/FlowTokens.kt) has Material Flow's colours as ARGB values: `FlowTokens.Dark`, `Light` and `Black` (Dark on pure black: only `appBar`, `page` and `panel` differ). With a predefined theme other than Classic, `FlowTokens.forTheme` builds the tokens from the keyboard theme's own colours (`BoardColours`, read from attributes such as `flowBackground` and `flowCard`). The accent is never a token: it is the keyboard theme's.
- **Palette.** `FlowPalette` turns the tokens into Compose colours and adds the accent; pages read it through `LocalFlowPalette`. `FlowTheme` also maps it onto a Material 3 colour scheme so stock Material parts (dialogs, menus) look right.
- **Type and spacing.** `FlowText` holds the type styles; `FlowSpacing` the corners, paddings and the 640 dp maximum page width.
- **Components.** [Components.kt](../settings/src/main/kotlin/dev/flowtype/settings/ui/Components.kt) has every building block: `SettingsPage` (header plus a scrolling column of cards), `SettingsCard`, `CardTitle`, `CardDescription`, `SwitchRow`, `SwitchCard`, `SectionCard`, `NavCard`, `ButtonGroup`, `StepperSlider`, `FlowButton`, `FlowOutlinedButton`, `FlowTextButton`, `FlowChoice`, `FlowProgress`, `ReadingCard` and others. Use these rather than raw Material widgets: the search and the style test rely on them.
- **Icons.** [FlowIcons.kt](../settings/src/main/kotlin/dev/flowtype/settings/ui/FlowIcons.kt).
- **Slider steps.** [StepMath.kt](../settings/src/main/kotlin/dev/flowtype/settings/ui/StepMath.kt) snaps a `StepperSlider` value to its step grid without float noise (2.3, not 2.3000002).

[SettingsStyleTest.kt](../settings/src/test/kotlin/dev/flowtype/settings/SettingsStyleTest.kt) reads the "Settings screens" colour table in `docs/STYLE.md` and fails if any token differs from it, in either direction. Change a colour in both places at once. It also checks that the page and header colours match the keyboard's (`ime/src/materialflow/res/values/materialflow_themes.xml`) and tests `StepMath`.

Debug builds have a gallery of every component on one page, `GalleryActivity` in [settings/src/debug](../settings/src/debug/kotlin/dev/flowtype/settings/GalleryActivity.kt). Its theme buttons change the keyboard's real theme setting.

## First-time setup

Setup is one page per step, with Back, a way out and Next in a bar at the bottom. The rule that makes it robust: **each step's state is worked out from the phone every time, never stored**. Only the user's own choices ("Not now", "Next" on a page that asks something) are remembered. So setup goes on wherever it was left, after a restart too. The task notes are in [docs/phases/phase-5.md](../docs/phases/phase-5.md), task 5.

The steps, in order (`SetupStep` in [SetupSteps.kt](../settings/src/main/kotlin/dev/flowtype/settings/pages/SetupSteps.kt)):

1. `THEME`: pick the colours (the same cards as Appearance & Layout).
2. `ENABLE`: turn Futhok on in Android's keyboard list.
3. `SWITCH`: make it the keyboard in use (Android's picker).
4. `VOICE`: download the voice models, or "Not now".
5. `MICROPHONE`: allow the microphone, or "Not now". Left out if voice is unavailable or put off.
6. `MIC_KEY`: choose what the mic key does (tap, hold, or hold while talking). Not with a screen reader, and not after the microphone was put off.
7. `TUNE`: the tap tune-up. Left out with a screen reader or with Adapt to Where You Tap off.
8. `TOUR_LAYOUT`, `TOUR_CURSOR`, `TOUR_PRIVATE`: three pages that only show something.
9. `FINISH`: says it is done.

How it is computed:

- `setupState(context)` in `HomePage.kt` returns `NOT_ENABLED`, `NOT_CURRENT` or `READY` from `InputMethodManager`.
- `SetupSteps.voice(status)` turns the voice model status into `UNAVAILABLE`, `OFFER`, `STUCK`, `RUNNING`, `WORKS` or `BROKEN`.
- `SetupSteps.states(...)` gives each step a `State`: `LATER`, `NOW`, `RUNNING`, `DONE`, `SKIPPED` or `UNAVAILABLE`. Voice downloading is `RUNNING`, and the steps after it don't wait for it.
- `SetupSteps.page(shown, before, states)` picks the page. A step that becomes done while on screen makes way for the next one; a page the user went back to stays; if something earlier is needed again (another keyboard was chosen meanwhile) it goes back there.
- `nextConfirms`, `hasNext` and `canSkip` decide the buttons. "Skip with Defaults" appears once Futhok is the keyboard in use, which is all typing needs.

What is stored, all in the default preferences: `flow_setup_begun`, `flow_setup_finished`, `flow_setup_microphone_skipped`, `flow_setup_theme_chosen`, `flow_setup_mic_key_chosen` (constants at the top of `SetupPage.kt`), and `flow_voice_setup_dismissed` (`PREF_VOICE_DISMISSED` in `HomePage.kt`, shared with Home's voice card).

**Coming back by itself.** After the user taps the button on the `ENABLE` step, `SetupReturn.start()` is set and Android's keyboard settings open. While the activity is paused, a `Runnable` in `FlowSettingsActivity` looks every `SetupReturn.LOOK_MS` and brings the settings back to the front once Futhok is on the list. It gives up after `GIVE_UP_MS` (both in `SetupPage.kt`).

**Pictures.** Each page has a small looping animation, drawn on a 220 by 100 grid in the settings' colours ([SetupArt.kt](../settings/src/main/kotlin/dev/flowtype/settings/pages/SetupArt.kt)). `SetupArt.periodMs` is each loop's length; `SetupArt.rest` is the frame shown when Android's animations are off or a screen reader is on. `SetupArt.micStory` plays the chosen mic key behaviour. They are decoration: TalkBack hears none of them.

[SetupStepsTest.kt](../settings/src/test/kotlin/dev/flowtype/settings/SetupStepsTest.kt) covers the order, putting things off, going back, starting where it was left, the screen reader cases, the pictures and when setup opens by itself (only for someone new, never for someone who has finished or put it off).

## Settings search

The search box on Home finds settings by their title and by other words people use for them.

- **The list.** [SettingsSearch.kt](../settings/src/main/kotlin/dev/flowtype/settings/SettingsSearch.kt) has `SettingsSearch.all`, a `Findable` per entry: the title's string ID, a string of other words, and a `Place`. A `Place` is `On(page)` (a setting or a page), `Languages` (Android's language picker) or `Keyboard(how)` (something done on the keyboard itself, such as moving the cursor, with a sentence saying how).
- **The words.** Titles are the page's own strings in `strings.xml`. The other words (`find_*`) and the keyboard hints (`nudge_*`) are in [search.xml](../settings/src/main/res/values/search.xml). The other words are never shown; they are only what someone may type.
- **Matching.** `SettingsSearch.find` lower-cases, strips accents and punctuation, and requires every word of the query to begin a word of the title or of the other words. Title matches rank first. "auto correct" and "Auto-Correct" both find Autocorrect.
- **Showing.** `HomePage` shows the results as `NavCard`s, or `HintCard`s for things done on the keyboard.
- **Getting there.** Opening a result sets a `SearchTarget` with the setting's title. [Search.kt](../settings/src/main/kotlin/dev/flowtype/settings/ui/Search.kt) does the rest: `SettingsPage` scrolls through its list until a row whose title matches reports itself (`Modifier.searchTarget`, applied by `CardTitle`, `SwitchRow` and `StepperSlider`, and by hand in `VoicePage.kt`), brings it into view and marks it with the accent for a moment. The list stays invisible while it searches.

The search query is kept in memory only.

[SettingsSearchTest.kt](../settings/src/test/kotlin/dev/flowtype/settings/SettingsSearchTest.kt) makes the search impossible to forget:

- `everySettingOnAPageIsFound` reads every page file and collects each `stringResource(R.string.X)` given to `SwitchRow`, `SwitchCard`, `NavCard`, `StepperSlider`, `SectionCard` or `CardTitle`. Every one must be in `SettingsSearch.all`, or in the test's `leftOut` map with a reason (such as "a heading" or "under Vibration"). It also fails on an entry listed twice.
- `eachResultIsOnThePageItOpens` checks the title's string is used in the file of the page the entry points to.
- `findsWhatPeopleCallIt` and `pointsToWhatIsDoneOnTheKeyboard` pin real queries ("dark", "haptic", "one handed", "scratch that") to their results.
- `howItIsTypedDoesntMatter` covers case, accents, spacing and hyphens.
- `whatIsSearchedForIsNotKept` fails if `SettingsSearch.kt` or `ui/Search.kt` gets a log call, preferences or a file.

## How a setting is shared with the keyboard

There is one preferences file: Android's default `SharedPreferences` for the app. [Prefs.kt](../settings/src/main/kotlin/dev/flowtype/settings/Prefs.kt) gives pages `rememberBooleanPref`, `rememberStringPref`, `rememberIntPref` and `rememberFloatPref`. Each returns Compose state that writes the file when set and follows the file when something else changes it (a listener on the preferences, kept alive while the page is on screen).

On the keyboard's side:

- **Upstream settings.** [Settings.java](../third_party/latinime/java/src/com/android/inputmethod/latin/settings/Settings.java) holds the `PREF_*` keys and listens to the file. On any change, `onSharedPreferenceChanged` reloads [SettingsValues.java](../third_party/latinime/java/src/com/android/inputmethod/latin/settings/SettingsValues.java), an immutable snapshot that the keyboard reads with `mSettings.getCurrent()`.
- **Futhok's settings.** Classes in `dev.flowtype.ime` keep their own key and read it when they need it, for example `ClipboardWatcher.PREF`, `TranslatorBar.PREF`, `TapTargets.PREF`, `Dictation.PREF_CLEANUP`.
- **Before the first unlock.** Every read in the keyboard goes through [FlowPrefs.java](../ime/src/main/java/dev/flowtype/ime/FlowPrefs.java). Until the user first unlocks the phone after a restart, it returns `FlowPrefs.LOCKED`: every value at its default, writes discarded. `Settings.onUserUnlocked` then switches to the real file. See [08 Privacy](08-privacy.md#direct-boot-and-storage).

**The default must be the same on both sides.** A page passes a default to `rememberBooleanPref(key, default)`, and the keyboard passes one to `getBoolean(key, default)`. If they differ, the page shows one value while the keyboard uses the other until the user touches the switch. Three ways to keep them equal, in order of preference:

1. A constant in the keyboard's class, used by both: `Dictation.PUSH_TO_TALK_DEFAULT`, `KeyboardStyle.DEFAULT_MODE`, `KeyHaptics.DEFAULT_STRENGTH_PERCENT`.
2. A resource both read, for defaults that differ by device: `booleanResource(ImeR.bool.config_default_vibration_enabled)` on the page, the same resource read by `Settings.java` in the keyboard.
3. The same literal on both sides, checked by a test.

[SettingsCoverageTest.kt](../settings/src/test/kotlin/dev/flowtype/settings/SettingsCoverageTest.kt) checks:

- `fixedDefaultsMatchTheKeyboard`: for every `rememberBooleanPref(Settings.PREF_X, true|false)` on a page, a `getBoolean(PREF_X, ...)` in LatinIME's settings folder uses the same literal. It only sees calls written on one line with a `Settings.PREF_*` key.
- `resourceDefaultsAreTheKeyboards`: five settings (`PREF_VIBRATE_ON`, `PREF_SOUND_ON`, `PREF_POPUP_ON`, `PREF_BIGRAM_PREDICTIONS`, `PREF_BLOCK_POTENTIALLY_OFFENSIVE`) take their default from a resource, never a literal.
- `theMicKeyIsHeld...`: the page and the keyboard both ask `Dictation.micKey` what the mic key does.
- `everyUpstreamSettingIsOnAPageOrDroppedOnPurpose`: every key in upstream's `prefs_screen_preferences.xml`, `prefs_screen_correction.xml`, `prefs_screen_gesture.xml` and `prefs_screen_advanced.xml` is used on a page or is in the test's `dropped` map with a reason.

A literal default on a key from `dev.flowtype.ime` (such as `EmojiSuggestion.PREF, true`) is not checked by `SettingsCoverageTest`; only the clipboard and translator switches are pinned, by `AboutPagesTest`. For a new setting, prefer a shared constant.

Settings that only the settings app reads, such as `PREF_MOBILE_DATA` in `VoicePage.kt` and setup's own flags, live in the same file with a `flow_` prefix.

## Data & Privacy and AboutPagesTest

The Data & Privacy page ([PrivacyPage.kt](../settings/src/main/kotlin/dev/flowtype/settings/pages/PrivacyPage.kt)) is a list of reading cards, each a title and paragraphs from `strings.xml` (`privacy_offline_*`, `privacy_typing_*`, `privacy_voice_*`, `privacy_clipboard_*`, `privacy_translator_*`, `privacy_backup_1`, `privacy_dictionary_1`). Above them is `LearnedWordsCard` (export as a plain zip after a warning, import, delete). Below them is the policy card, which names the contact (`privacy_contact`) and opens the public policy (`privacy_policy_url`) in a browser.

Each sentence on that page is a promise, and [AboutPagesTest.kt](../settings/src/test/kotlin/dev/flowtype/settings/AboutPagesTest.kt) reads the source behind it. If the code changes so a sentence is no longer true, the test fails; if a paragraph is added without a check, it fails too (`voiceClaimsHold` fails when a `privacy_voice_8` string appears, `speakerClaimsHold` when `privacy_translator_3` does). [08 Privacy](08-privacy.md#source-reading-tests) lists what each test checks. The rule written in the test's own comment: when it fails, fix the page's words or the code, not the test.

`AboutPagesTest` also covers the licences page: `everyLicenceHasItsText` (every entry in `LICENCES` has a text, bundled in `settings/src/main/assets/licences/` or `ime/src/main/assets/`, or copied from LiteRT's packages by `voice/build.gradle.kts`), `everyBundledFontIsListed`, `voiceModelsAreCreditedAndTheirSourceIsNamed` and `shippedDictionarySourcesAreListed`.

## Licences

[Licences.kt](../settings/src/main/kotlin/dev/flowtype/settings/pages/Licences.kt) holds `LICENCES`, a list of `Licence(name, use, licence, notice, asset, text)`. A licence text is either an asset file or, for Creative Commons licences known by their address, a short `text`. [THIRD_PARTY.md](../THIRD_PARTY.md) is where versions live; a new component goes in both, in the same commit. `LicencesPage.kt` rejoins the 80-column licence files into paragraphs so they fit the screen.

## Report a Problem

[ReportPage.kt](../settings/src/main/kotlin/dev/flowtype/settings/pages/ReportPage.kt) shows one line about this install and a button that opens GitHub's new-issue page in the browser. [Report.kt](../settings/src/main/kotlin/dev/flowtype/settings/pages/Report.kt) builds it:

- `Report.details(version, android, maker, model)`: the version line from `versionLine`, `Build.VERSION.RELEASE`, `Build.MANUFACTURER` and `Build.MODEL`, joined with " · ", for example "Futhok 0.2.0 (full) · Android 16 · samsung SM-F966U1".
- `Report.body(details)`: four headings for the user to write under (what kind of problem, what happened, what was expected, how to make it happen again), then a rule and the details line.
- `Report.address(issues, details)`: `report_issues_url` plus `?body=` and the URL-encoded body.

Futhok sends nothing itself. The page fires `Intent.ACTION_VIEW`; the browser opens the address; the user reads it, writes, and submits on GitHub or not. Nothing the user typed or dictated is put in it, because the keyboard keeps none of it. If no app can open the page, it shows the address instead.

[ReportTest.kt](../settings/src/test/kotlin/dev/flowtype/settings/ReportTest.kt) checks the line and the address (nothing in the query that a browser could cut it at), that `ReportPage.kt` uses `ACTION_VIEW` and has no `URLConnection`, socket, OkHttp or preferences, and that the privacy page names a contact and the public policy, as Google Play wants. A fork changes `report_issues_url`, `privacy_policy_url` and `privacy_contact` in `strings.xml`; `thePrivacyPageNamesAContactAndThePublicPolicy` pins the policy address, so change it there too.

## The Voice page from the user's side

The Voice Dictation page is where models are downloaded, tested, changed and deleted. Typing never depends on it. The machinery is in `:models` ([06 Models](06-models.md)); this page only shows its state and calls it.

- **Status.** `rememberVoiceStatus()` reads `VoiceStatus.read(context)` off the main thread every `REFRESH_MS` (in `VoicePage.kt`) while the page is visible. `VoiceStatus.step` is what the first card is about: `UNSUPPORTED` (not enough memory), `NO_LIST`, `OFFER`, `WAITING`, `DOWNLOADING`, `PAUSED`, `FAILED`, `UPDATE` or `READY`.
- **Actions.** `VoiceActions` wraps `ModelDownloads` and `SelfTest`: `download`, `addLanguage`, `replace`, `pause`, `cancel`, `useMobileData`. Each runs off the main thread and then refreshes the status. Starting a download also asks for the notification permission, which only affects the progress notification.
- **Picking a bundle.** Where the list offers more than one bundle (Standard and Lite), the page shows both with what each takes and recommends one for the phone's memory and free space (`VoiceStatus.recommended`). Changing down asks, then deletes; changing up downloads what is missing.
- **Free space.** `VoiceStatus.fits` wants the download's size plus `PREPARED_BYTES`, room for what the engines prepare from the files on first use.
- **Mobile data.** Off by default (`PREF_MOBILE_DATA`). A running download follows the switch.
- **Dropped work.** Each time the page comes into view, `resumeIfDropped()` continues a download or self-test that Android dropped.
- **Microphone.** The only place in the app that asks for `RECORD_AUDIO` (`AboutPagesTest` checks this). A tap on the mic key without the permission opens this page and asks at once.
- **Translator.** The Translator switch is on Typing & Swiping, but its card reads `VoiceStatus.translator` to say whether the cleanup model it needs is ready, testing, broken, missing, or too big for this phone's memory.

[VoiceStatusTest.kt](../settings/src/test/kotlin/dev/flowtype/settings/VoiceStatusTest.kt) covers these states, including `noModelIsFetchedWithoutBeingAskedFor`.

## OldScreens

[OldScreens.kt](../settings/src/main/kotlin/dev/flowtype/settings/OldScreens.kt) opens the upstream LatinIME screens that Futhok's pages have not replaced: `CUSTOM_INPUT_STYLES` (from Appearance & Layout), `PERSONAL_DICTIONARY` (only on phones without Android's own personal dictionary screen) and `DEBUG` (from Home, in debuggable builds). Each opens upstream's `SettingsActivity` with one fragment and a back arrow. `OldScreens.openLanguages` opens Android's language picker for Futhok. `FlowSettingsTest.oldScreensAreAllowedByTheOldActivity` checks upstream's `FragmentUtils` still accepts each fragment. When a page replaces one of them, remove its `OldScreen` entry.

## Files

| File | Job |
| --- | --- |
| `FlowSettingsActivity.kt` | The activity, entry-point extras, `Page`, `SettingsNavigation`, coming back after the keyboard list |
| `Prefs.kt` | `keyboardPrefs` and the `remember*Pref` state helpers |
| `SettingsSearch.kt` | What the search finds, and the matching |
| `OldScreens.kt` | Upstream screens still in use, the language picker |
| `ui/FlowTheme.kt`, `ui/FlowTokens.kt` | Colours, type, theme from the keyboard's settings |
| `ui/Components.kt`, `ui/FlowIcons.kt` | Building blocks and icons |
| `ui/Search.kt` | Search box, scroll to and mark a found setting, hint cards |
| `ui/StepMath.kt` | Slider step snapping |
| `pages/*.kt` | One file per page, plus `SetupSteps`, `SetupArt`, `VoiceStatus`, `Licences`, `Report` |
| `res/values/strings.xml`, `search.xml` | All text; search words and hints |
| `src/debug/.../GalleryActivity.kt` | Every component on one page, debug builds only |

## Rules and traps

- **Logic in plain functions.** Setup's order, the search, the report and the voice status are plain Kotlin objects (`SetupSteps`, `SettingsSearch`, `Report`, `VoiceStatus`) so they can be unit-tested without a device. Keep new logic out of `@Composable` functions.
- **Reading files is not for the main thread.** `VoiceStatus.read` reads files; call it with `Dispatchers.IO`, as `rememberVoiceStatus` does.
- **Titles in Title Case, descriptions plain.** See CONTRIBUTING.md's "Strings".
- **Use the components.** The search finds a setting by the title passed to `CardTitle`, `SwitchRow`, `StepperSlider` and friends. A title drawn with a bare `Text` is invisible to both the search and its test.
- **Both screens, both themes.** Pages are at most 640 dp wide and centred; check the narrow and wide screens, light, dark and black.
- **TalkBack.** Every control needs a name, a role and an action ([docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md)). Setup's page titles are announced through `paneTitle`.
- **Never ask for a permission from the keyboard.** The microphone and notification permissions are asked here, from an activity.

## Adding a new setting, step by step

This is the full path for a switch the keyboard reads. [10 Recipes](10-recipes.md) has the same task in short form.

1. **Key and default in the keyboard.** Put the key and a `DEFAULT` constant in the `dev.flowtype.ime` class that uses it, for example `public static final String PREF = "flow_my_thing";` and `public static final boolean DEFAULT = false;`. For an upstream setting, the key goes in `Settings.java` and the read in `SettingsValues.java`.
2. **Read it through `FlowPrefs`.** In the keyboard, read with `FlowPrefs.get(context).getBoolean(PREF, DEFAULT)` (or from `SettingsValues`). `PrivacyStorageTest.keyboardReadsSettingsThroughFlowPrefs` fails if keyboard code calls `PreferenceManager.getDefaultSharedPreferences` directly.
3. **Strings.** Add a title and a description to `settings/src/main/res/values/strings.xml`.
4. **The control on its page.** In the right `pages/*.kt`, add `var thing by rememberBooleanPref(MyClass.PREF, MyClass.DEFAULT)` and a `SwitchRow` or `SwitchCard` with `stringResource(R.string.your_title)`.
5. **The search.** Add `R.string.your_title to R.string.find_your_thing` to `SettingsSearch.all` under the same page, and a `find_your_thing` string of other words to `search.xml`. Until then `SettingsSearchTest.everySettingOnAPageIsFound` fails; under the wrong page, `eachResultIsOnThePageItOpens` fails. A control that is only a part of another setting (a slider under its switch) goes in that test's `leftOut` map, with the reason.
6. **Defaults checked.** If you used a literal default with a `Settings.PREF_*` key, `SettingsCoverageTest.fixedDefaultsMatchTheKeyboard` fails until the keyboard reads the same literal. A new upstream key from `prefs_screen_*.xml` must be on a page or in `SettingsCoverageTest`'s `dropped` map.
7. **Privacy page, if it touches what Futhok keeps or reads.** Add or change a sentence in the `privacy_*` strings, list it in `PrivacyPage.kt`, and add a check to `AboutPagesTest` that reads the code behind it. A new `privacy_voice_8` or `privacy_translator_3` paragraph fails the test until it has its check.
8. **Unit test the keyboard behaviour** in `ime/src/test`, as CONTRIBUTING.md asks of every feature.
9. **TalkBack and both screens.** Try the page and the keyboard with TalkBack on, narrow and wide.
10. **Run everything.**

```bash
./gradlew check
```

## How to test changes here

```bash
./gradlew :settings:test
```

The settings tests are plain JUnit, run on the computer. Several read source files relative to the module folder (`src/main/...`, `../ime/...`), so run them through Gradle, which sets the working folder. Then look at the change on an emulator or phone:

```bash
./gradlew installFossDebug
```

The gallery (`GalleryActivity`) and Debug Settings exist only in debug builds.

## Where to go next

- [08 Privacy](08-privacy.md): what `AboutPagesTest` and the other guardrails check.
- [06 Models](06-models.md): what the Voice page drives.
- [10 Recipes](10-recipes.md): adding a setting, in short.
- [docs/STYLE.md](../docs/STYLE.md), [docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md), [docs/phases/phase-5.md](../docs/phases/phase-5.md) (setup).
