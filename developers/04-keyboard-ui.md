# 04 Keyboard UI

This page covers everything in the keyboard that is not the typing engine: how the views are put together and drawn, the bar above the keys and its buttons, the layout editor, split and tilt, the number row and pads, emoji, the clipboard, the spacebar cursor, haptics, TalkBack, foldables and the settings the keyboard reads. Read [01-concepts.md](01-concepts.md) first; [03-typing.md](03-typing.md) explains what happens after a key is pressed. Dictation and the translator also live in the bar; they are in [05-voice.md](05-voice.md).

## Overview

The keyboard is drawn with Android views, as LatinIME always was; only the settings app uses Compose. Upstream's views are kept and changed in place (comments starting `FlowType:` or `Futhok:`). New parts are classes in [ime/src/main/java/dev/flowtype/ime](../ime/src/main/java/dev/flowtype/ime). Where a class is "plain logic" its javadoc says so, and it has a unit test in `ime/src/test/java/dev/flowtype/ime` that needs no device.

Three resource sets sit on top of upstream's in the debug and release builds ([ime/build.gradle.kts](../ime/build.gradle.kts)). Build-type source sets outrank `main`, so a file of the same name replaces upstream's:

| Folder | What it overrides |
| --- | --- |
| [ime/src/materialflow/res](../ime/src/materialflow/res) | The Material Flow look: key backgrounds, colours, the themes and their overlays ([docs/STYLE.md](../docs/STYLE.md)) |
| [ime/src/flowlayout/res](../ime/src/flowlayout/res) | Futhok's layouts: the split inner-screen rows, the number row, the pads, Spanish |
| [ime/src/dictionary/res](../ime/src/dictionary/res) | The English dictionary |

Futhok's own resources (strings, ids, attributes, icons) are in [ime/src/main/res](../ime/src/main/res), and the bundled fonts and emoji data in [ime/src/main/assets](../ime/src/main/assets).

## The view hierarchy

```
InputView (input_view.xml)
├── main_keyboard_frame (main_keyboard_frame.xml, a vertical LinearLayout)
│   ├── TranslatorBar          gone unless the translator is open
│   ├── EmojiSearchBar         gone unless emoji search is open
│   ├── SuggestionStripView    "the bar": suggestions, buttons, chips, VoiceBar, CursorCloseUpView
│   └── MainKeyboardView       the keys
├── EmojiPalettesView (emoji_palettes_view.xml)   in the keys' place while open
├── ClipboardPanel                                 in the keys' place while open
└── PlacementEditorView        added by LatinIME.setInputView, covers everything while open
```

The layouts are in `third_party/latinime/java/res/layout`. `LatinIME.setInputView` wires it up, and `LatinIME.applyPlacement` sets the width, left edge and lift of the keyboard frame, the emoji panel and the clipboard panel from the user's placement, plus padding for the navigation bar (since Android 15 keyboards are drawn under it; [docs/DECISIONS.md](../docs/DECISIONS.md), "Reserve the gesture area, not only the navigation bar").

[KeyboardSwitcher.java](../third_party/latinime/java/src/com/android/inputmethod/keyboard/KeyboardSwitcher.java) decides which keyboard shows (letters, symbols, emoji, clipboard) and builds it. In `loadKeyboard` Futhok sets the keyboard's size from `KeyboardPlacement` and `NumberRow`, turns off upstream's mic key and Globe key in the layouts (both are bar buttons now), and passes the split setting. After a new keyboard is shown it calls `LatinIME.onFlowKeyboard`, so the bar can follow the letters' layout.

## How keys are built and drawn

1. **Layout XML** (`res/xml/kbd_*.xml`, `rows_*.xml`, `keyboard_layout_set_*.xml`) describes rows and keys. Folders by smallest width pick the screen: `xml-sw600dp` is the Fold's inner screen and other tablets, plain `xml` the cover screen and phones.
2. **[KeyboardBuilder.java](../third_party/latinime/java/src/com/android/inputmethod/keyboard/internal/KeyboardBuilder.java)** reads it into `Key` objects. Futhok holds each row's keys until the row ends (`flushRowKeys`) to lay them out again with the user's edits from `KeyWidths` (letters keyboards only), adds the number row in the height set aside for it, and puts a number pad on one side of the main screen.
3. **[KeyboardView.java](../third_party/latinime/java/src/com/android/inputmethod/keyboard/KeyboardView.java)** draws the keys: background drawable, label, hint letter, icon. Futhok's changes: the user's font and label size, tinted icons, drawing each key turned with its half on a tilted split keyboard, and hiding all labels while the spacebar trackpad is on.
4. **[MainKeyboardView.java](../third_party/latinime/java/src/com/android/inputmethod/keyboard/MainKeyboardView.java)** adds touch handling, key previews and long-press popups. Futhok's changes: the tap shift in `detectHitKey` ([03-typing.md](03-typing.md)), turning tilted touches back into straight ones, the mic key among the keys (`FlowMicKey`), and placing popups clear of the finger with a tail ([PopupTail.java](../ime/src/main/java/dev/flowtype/ime/PopupTail.java)).

### Themes, colours and fonts

[KeyboardStyle.java](../ime/src/main/java/dev/flowtype/ime/KeyboardStyle.java) holds the style settings and turns them into a theme:

- The **mode** (`flow_theme_mode`: system, light, dark, black; dark by default) picks LatinIME's light or dark keyboard theme, `KeyboardTheme_LXX_Light` or `_Dark`. Upstream's [KeyboardTheme.java](../third_party/latinime/java/src/com/android/inputmethod/keyboard/KeyboardTheme.java) asks `KeyboardStyle.themeId`.
- The **theme** (`flow_theme`: classic, golden_age, winter, harvest, spring, ragnarok) and, for Classic, the **accent** (`flow_accent`) are theme overlays from `materialflow_flowthemes.xml` and `materialflow_overlays.xml`. Black adds `FlowSurface_Black`. `KeyboardStyle.applyOverlays` applies them to the `ContextThemeWrapper` that `KeyboardSwitcher` builds the views with.
- Drawables and colours never use fixed values; they read theme attributes such as `?attr/flowKey` and `?attr/flowAccent`, declared and explained in `ime/src/main/res/values/flowtype_attrs.xml`. `KeyboardStyleTest` checks that every theme defines them all and that text has enough contrast.
- `KeyboardSwitcher` rebuilds the views when `KeyboardStyle.themeSignature` changes (mode as resolved, theme, accent), and the views read the new colours.
- The **font** (`flow_key_font`) is the phone's default, one of the system families, or one bundled in `ime/src/main/assets/fonts` (each with its OFL licence file). `KeyboardStyle.typeface` loads and caches it; keys, suggestions and bar buttons use it.
- The **label size** (`flow_label_size`) is a percentage, clamped to `MIN_LABEL_PERCENT` and `MAX_LABEL_PERCENT`. `labelShapeScale` makes labels smaller on narrow keys, so labels follow the key's area.

The settings screens read the same theme through `KeyboardStyle.keyboardTheme`, so their previews match the keyboard. The full style, with the colours and why, is [docs/STYLE.md](../docs/STYLE.md).

## The bar above the keys

The bar is [SuggestionStripView.java](../third_party/latinime/java/src/com/android/inputmethod/latin/suggestions/SuggestionStripView.java), upstream's suggestion strip, much extended. It is also the voice bar and sits under the translator bar, so a change to one mode can break the others ([AGENTS.md](../AGENTS.md), "Known traps").

### Places, buttons and words

The bar is a row of key-sized places, as wide as the keys under it (`KeyWidths.barGrid`). Its buttons are **extra keys** (`KeyWidths.EXTRAS`): the layout button (`x:layout`), clipboard, translator, mic and the Globe key. Each sits in a place of the bar, among the keys of some row as a guest, or is removed. A key of the keyboard that may move can also go up into the bar (`KeyWidths.mayGoInBar`).

- [BarKeys.java](../ime/src/main/java/dev/flowtype/ime/BarKeys.java) says which extra keys exist now: the layout button and the Globe key always; clipboard, translator and mic only while those features are on. `LatinIME.updateOfferedKeys` keeps it current and rebuilds the keyboards if a guest key appeared or went.
- `KeyWidths.barPlaces` gives each button its place; `SuggestionStripView.setBarKeyboard` and `placeBar` put them there.
- [BarWords.java](../ime/src/main/java/dev/flowtype/ime/BarWords.java) is the view that holds the suggestions in the places left over. Free places form stretches; words are shared out over them, and stretches too narrow for a word stay empty (`BarWords.usable`). `SuggestionStripLayoutHelper` sizes each word to its place.
- A keyboard key the user put in the bar acts as it does down there, through `onBarKeyDown`, `onBarKeyType` and `onBarKeyUp` in `LatinIME`.

When the bar holds keyboard keys it shows in every field, also where there are no suggestions, as the keys are nowhere else (`holdsKeys`). Otherwise `LatinIME.setSuggestedWords` decides whether to show it at all; in a field with nothing to show (a password, most address bars) it hides.

### Chips and buttons in the bar

| What | Shown | Code |
| --- | --- | --- |
| Autocorrect button | In fields whose app asks for no suggestions, while the bar has no words; names its state | `offerCorrection`; `LatinIME.toggleFieldCorrection`; `FieldCorrection` ([03-typing.md](03-typing.md)) |
| Paste button | When the newest copied text is what the field asks for: a link in a web address field, an email in an email field, a number, a phone number | `offerPaste`; [PasteOffer.java](../ime/src/main/java/dev/flowtype/ime/PasteOffer.java) |
| Emoji suggestion | In the last place, for a whole word with one clear emoji | `suggestEmoji`; `EmojiSuggestion`, `EmojiSearch.suggest` |
| Undo chip | Right after a dictation's cleanup: puts back what was said | `undoDictationCleanup` ([05-voice.md](05-voice.md)) |
| Apply as edit | After a dictation that may correct the one before | `applyDictationEdit` ([05-voice.md](05-voice.md)) |
| Cursor close-up | While the cursor moves from the spacebar | `CursorCloseUpView`, below |

The `Listener` interface at the top of `SuggestionStripView` lists every call the bar makes into `LatinIME`.

## The layout editor

The layout button in the bar opens [PlacementEditorView.java](../ime/src/main/java/dev/flowtype/ime/PlacementEditorView.java), which covers the screen while open (`InputView` hands it every touch).

- **Size and position.** Drag the top edge for height, the side grips for width, the middle to move. Each drag is applied when the finger lifts, so the real keyboard redraws under the outline. The result is a [KeyboardPlacement.java](../ime/src/main/java/dev/flowtype/ime/KeyboardPlacement.java): height scale, width fraction, horizontal bias and lift, all fractions, so they survive density and size changes. Limits are its `MIN_` and `MAX_` constants. Buttons centre the keyboard, open the settings, and open Report a Problem.
- **Tilt.** On a split keyboard a slider turns the halves, in whole degrees up to `TiltMath.MAX_DEGREES` (`KeyboardPlacement.saveTilt`).
- **Keys.** The Keys button swaps to [KeyEditor.java](../ime/src/main/java/dev/flowtype/ime/KeyEditor.java): select a key to drag its width handles; keys that are not letters or the spacebar can be removed (to a tray), moved within their row, or moved to and from the bar. Letters share one width. The edits are a `KeyWidths.Edits`.
- **Screen readers** can't drag. [Adjuster.java](../ime/src/main/java/dev/flowtype/ime/Adjuster.java) changes the rectangle in `STEPS` steps, and the editor exposes height, width and position, and each key, as sliders with actions ([docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md)).

[KeyWidths.java](../ime/src/main/java/dev/flowtype/ime/KeyWidths.java) is plain logic for how a row makes room: on a split row each half is laid out from its outer edge and the gap takes the difference (down to `MIN_GAP_FRACTION`); on a whole row other non-letter keys give way, mostly the spacebar; letters never give way; no key gets narrower than `MIN_KEY_FRACTION` of its own width. Edits are kept as fractions of the keyboard's width. `KeyWidths.withoutOldGlobe` migrates edits saved when the Globe key was still part of the layout. `KeyWidthsTest`, `KeyBarTest` and `PlacementEditorViewTest` cover this area.

## Split and tilt

- **Split.** Upstream's split layout applies only to the large (tablet) layout, so on the Fold the inner screen splits and the cover screen stays whole. Futhok turns it on by default (`flow_default_split_keyboard` in `ime/src/main/res/values/flowtype_config.xml`; [docs/DECISIONS.md](../docs/DECISIONS.md), "Split layout by default on the main screen"). The rows are Futhok's, in `ime/src/flowlayout/res/xml-sw600dp`; the right half repeats g and v ([03-typing.md](03-typing.md) explains the engine's side). `SplitLayoutTest` reads the layout XML directly.
- **Tilt.** [SplitTilt.java](../ime/src/main/java/dev/flowtype/ime/SplitTilt.java) turns each half about its outer top corner, so the rows fall towards the middle. The keyboard itself stays straight: only drawing goes through `toScreen`, and [TiltTouches.java](../ime/src/main/java/dev/flowtype/ime/TiltTouches.java) turns every touch back with `toKeysAcross` before anything reads it, so the key finder, tap learning and the engine all see the straight layout. A swipe can run from one half to the other. While a finger chooses from an upright long-press popup its moves stay upright. The geometry is in [TiltMath.java](../ime/src/main/java/dev/flowtype/ime/TiltMath.java), with no Android types, which `tools/typing-eval` shares. The keyboard gets taller instead of the keys smaller (`SplitTilt.panelHeight`). `SplitTilt.chosen` returns 0 with the split off and while a screen reader explores by touch.

## Number row and number pads

- [NumberRow.java](../ime/src/main/java/dev/flowtype/ime/NumberRow.java): an optional row of 1 to 0 above the letters. Each screen has its own switch on the Appearance & Layout page (`flow_number_row_cover`, `flow_number_row_main`, split at a smallest width of 600 dp), off by default. In password fields it is always there. The row adds `SHARE` of the keyboard's height; other pages (symbols, emoji) grow to match, so the keyboard doesn't jump. Its keys are kept out of the engine's geometry.
- [NumberPad.java](../ime/src/main/java/dev/flowtype/ime/NumberPad.java): on the main screen the number and phone pads are as wide as half the split keyboard (`WIDTH`), on one side. A key at the other edge moves the pad over (`CODE_NUMBER_PAD_SIDE` in `LatinIME.onEvent`); the side is kept in `flow_number_pad_left`. The cover screen's pads fill its width.

## Emoji

The panel is [EmojiPalettesView.java](../third_party/latinime/java/src/com/android/inputmethod/keyboard/emoji/EmojiPalettesView.java), rewritten: a search box and the most used emoji on top, one long list below with its sections as tabs on the left, exactly as big as the keyboard it replaces.

| Class | Job |
| --- | --- |
| [EmojiSet.java](../ime/src/main/java/dev/flowtype/ime/EmojiSet.java) | Every emoji this phone's font can draw, by category, from `assets/emoji/emoji.txt` |
| [EmojiIndex.java](../ime/src/main/java/dev/flowtype/ime/EmojiIndex.java) | Reads the files once, in the background, and checks each emoji against the font |
| [EmojiRows.java](../ime/src/main/java/dev/flowtype/ime/EmojiRows.java) | The long list as rows, with separators |
| [EmojiCell.java](../ime/src/main/java/dev/flowtype/ime/EmojiCell.java) | One emoji, drawn directly, as a `TextView` is too slow at 120 Hz |
| [EmojiChoices.java](../ime/src/main/java/dev/flowtype/ime/EmojiChoices.java) | Recent and most used emoji, and each emoji's skin tone, in the settings; nothing from password or private fields |
| [EmojiSearch.java](../ime/src/main/java/dev/flowtype/ime/EmojiSearch.java) | Finds emoji by word, from names, Unicode's search words and `assets/emoji/keywords.txt`; also `suggest` for the bar |
| [EmojiSearchBar.java](../ime/src/main/java/dev/flowtype/ime/EmojiSearchBar.java) | The search above the keys; `LatinIME` sends keys into its box, never into the app, and it forgets the text on close |
| [EmojiSuggestion.java](../ime/src/main/java/dev/flowtype/ime/EmojiSuggestion.java) | Which word may get an emoji suggested; `not-suggested.txt` lists exceptions |
| [EmojiText.java](../ime/src/main/java/dev/flowtype/ime/EmojiText.java) | How much one backspace takes when the text ends in a many-character emoji |
| [EmojiSpeech.java](../ime/src/main/java/dev/flowtype/ime/EmojiSpeech.java) | "heart emoji" in dictated text ([05-voice.md](05-voice.md)) |
| [Refresh.java](../ime/src/main/java/dev/flowtype/ime/Refresh.java) | The display's fastest refresh rate; `LatinIME.updateRefreshRate` asks for it while a panel is open, as Samsung runs keyboard windows at 60 Hz |

The data is built by `tools/emoji/emoji.py` from Unicode's own files and ships with the app; updating it is in [docs/EMOJI.md](../docs/EMOJI.md), which also describes the panel's behaviour.

## Clipboard

Clipboard history is off by default; the switch is on the Typing & Swiping page (`ClipboardWatcher.PREF`, `flow_clipboard_history`).

- [ClipboardWatcher.java](../ime/src/main/java/dev/flowtype/ime/ClipboardWatcher.java) listens for copies while the setting is on and keeps them in a `ClipHistory`. Turning the setting off forgets everything. History can't be opened while the phone is locked (`isOffered`), since the keyboard also shows on the lock screen.
- [ClipHistory.java](../ime/src/main/java/dev/flowtype/ime/ClipHistory.java) is memory only: at most `MAX` texts, each for `KEEP_MS`, none longer than `MAX_LENGTH`. Texts marked sensitive, or copied while a private field was open, are not kept, and a text is forgotten when an app empties the clipboard (as password managers do). `AboutPagesTest` checks that nothing here writes to a file or a log.
- [ClipboardPanel.java](../ime/src/main/java/dev/flowtype/ime/ClipboardPanel.java) shows the texts in the keyboard's place (`KeyboardSwitcher.openClipboard`): tap to paste, swipe sideways to delete. Any change of keyboard closes it.
- [PasteOffer.java](../ime/src/main/java/dev/flowtype/ime/PasteOffer.java) picks the copied text that fits the field for the bar's paste button. Never anything for a password field.

## Spacebar cursor and close-up

- [SpaceCursor.java](../ime/src/main/java/dev/flowtype/ime/SpaceCursor.java), plain logic fed by `PointerTracker`: a sideways drag from the spacebar moves the cursor a character per `SWIPE_STEP_DP`; holding the spacebar for the long-press time turns the whole keyboard into a trackpad (characters across, lines up and down) until the finger lifts. A tap stays a space. `InputLogic` moves the cursor with arrow keys, and the editor reports it back as for any cursor move. While the trackpad is on, `KeyboardView` hides the labels.
- [CursorCloseUp.java](../ime/src/main/java/dev/flowtype/ime/CursorCloseUp.java) is what to show: up to `CONTEXT_CHARS` on each side of the cursor. [CursorCloseUpView.java](../ime/src/main/java/dev/flowtype/ime/CursorCloseUpView.java) draws it as a lens over the bar. The text is read from the editor, drawn, and dropped when the view hides: never stored or logged.

## Haptics

[KeyHaptics.java](../ime/src/main/java/dev/flowtype/ime/KeyHaptics.java) plays a firmer click when a key goes down and a lighter one when it comes up, picked from a ladder of effects measured on the Fold7 with its accelerometer. Upstream's [AudioAndHapticFeedbackManager.java](../third_party/latinime/java/src/com/android/inputmethod/latin/AudioAndHapticFeedbackManager.java) calls it for presses and releases, cursor steps, held-Backspace ticks and the settings slider's sample. The settings are on the Sound & Feel page: strength (`pref_flow_key_click_strength`, `MIN_STRENGTH_PERCENT` to `MAX_STRENGTH_PERCENT`) and delete ticks (`pref_flow_delete_ticks`). The system's touch feedback setting applies too. The measurements and the ladder are in [docs/HAPTICS.md](../docs/HAPTICS.md).

## Screen readers

LatinIME already reads keys aloud under TalkBack. Everything Futhok added goes through [ScreenReader.java](../ime/src/main/java/dev/flowtype/ime/ScreenReader.java): announcements (`say`), pane titles, action names, hiding what a panel covers, and what dictation says. With a screen reader on, taps come from the middle of the key, so tap learning and the tilt are off and swiping isn't possible. The rules for new UI and how to test are in [docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md). In short: every button has a label from resources, anything done by dragging or holding also has a click or an action, and what changes away from the finger is said.

## Foldables

The keyboard must work on both Fold screens and survive folding mid-input ([CLAUDE.md](../CLAUDE.md)). `LatinIME` keeps the context of the display it is on (`mDisplayContext`, from `getDisplayContext`), so a fold brings the other screen's resources and stored values. Folding finishes the input and starts it again; [03-typing.md](03-typing.md) explains how a half-typed word survives that.

What is kept per screen:

| What | Key | Storage |
| --- | --- | --- |
| Size and position, tilt | `w<screenWidthDp><p or l>`, from `KeyboardPlacement.screenKey` | `flowtype_keyboard_placement`, device-protected |
| Key edits and bar places | The same key, plus `s` for the split layout (`KeyWidths.storageKey`) | `flowtype_key_widths`, device-protected |
| Number row | Cover or main, by smallest width | Settings |
| Learned tap offsets | `cover` or `main`, `-land`, `-tilted` (`SwipeRecorder.screen`) | Settings |

Placement and key edits are in device-protected storage on purpose, so the keyboard has its shape before the first unlock. To check both screens on one device, change the emulated screen and reset it afterwards (the numbers are from [AGENTS.md](../AGENTS.md)):

```bash
adb shell wm size 2184x1968
```

```bash
adb shell wm density 420
```

```bash
adb shell wm size reset
```

```bash
adb shell wm density reset
```

[SystemBarsPadding.java](../ime/src/main/java/dev/flowtype/ime/SystemBarsPadding.java) is not part of the keyboard window: it keeps upstream's old preference screens (`SettingsActivity`) clear of the action bar and system bars on Samsung's One UI.

## Settings the keyboard reads

The settings app (`:settings`) and the keyboard run in the same process and share the app's default `SharedPreferences`. The keyboard always reads them through [FlowPrefs.java](../ime/src/main/java/dev/flowtype/ime/FlowPrefs.java): `FlowPrefs.get` gives the real preferences after the first unlock and `FlowPrefs.LOCKED` before it, which returns every default and discards writes. So before the first unlock the keyboard runs in its default style, without learned data, but with its placement and key edits. [FlowSettings.java](../ime/src/main/java/dev/flowtype/ime/FlowSettings.java) only names the settings activity, since `:ime` can't depend on `:settings`.

| Setting | Page in settings | Read by |
| --- | --- | --- |
| Light/dark, theme, accent, font, label size | Appearance & Layout | `KeyboardStyle` |
| Split keyboard | Appearance & Layout | `SettingsValues.mIsSplitKeyboardEnabled`, `SplitTilt.chosen` |
| Number row, per screen | Appearance & Layout | `NumberRow.isOn` |
| Size, position, tilt, key edits | The layout editor in the keyboard; reset on Appearance & Layout | `KeyboardPlacement`, `KeyWidths` |
| Emoji suggestions, clipboard history, translator | Typing & Swiping | `EmojiSuggestion.PREF`, `ClipboardWatcher.PREF`, `TranslatorBar.PREF` |
| Vibration, click strength, delete ticks, sound, popups, long-press time | Sound & Feel | `Settings`, `SettingsValues`, `KeyHaptics` |
| Mic key behaviour | Voice Dictation | `Dictation` ([05-voice.md](05-voice.md)) |

Upstream's settings are read through `Settings` and `SettingsValues` (`third_party/latinime/java/src/com/android/inputmethod/latin/settings`), which `LatinIME.loadSettings` rebuilds when a field starts. Futhok's own keys mostly start with `flow_`. Adding a setting, and the tests that make it findable in the settings search, are in [07-settings.md](07-settings.md) and [10-recipes.md](10-recipes.md).

## How to test changes here

- Unit tests for the plain classes run with everything else, and must pass before anything is installed on a phone ([09-testing.md](09-testing.md) has the per-module tasks):

```bash
./gradlew check
```
- On an emulator or phone: both screen sizes, light and dark, split on and off, tilted, with the number row, with TalkBack. Fold or resize mid-word. Open the emoji panel and the clipboard and check the keyboard keeps its size.
- The debug build has a field to open the keyboard on (`DictationCheckActivity`) and the practice screens in `app/src/debug` ([02-setup.md](02-setup.md)).

## Traps

- **The bar has three jobs.** Suggestions, voice mode and, above it, the translator. Test all three after touching `SuggestionStripView`.
- **Tilt is drawing only.** Never read touch coordinates on a tilted keyboard before `TiltTouches` has turned them back.
- **Layout XML is read by tests.** `SplitLayoutTest` reads `ime/src/flowlayout/res` directly; change both together.
- **Keyboards are cached.** `KeyboardLayoutSet.onKeyboardThemeChanged()` forgets the built keyboards; a change that affects layout must call it, as `updateOfferedKeys` and the number pad's side key do.
- **Everything visible needs TalkBack support,** and the settings' own text describing it ([docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md)).
- **Nothing typed may be stored.** The cursor close-up, emoji search and clipboard history hold text in memory only; don't add a cache or a log.

## Where to go next

- [05-voice.md](05-voice.md): the mic key, voice bar and translator bar.
- [07-settings.md](07-settings.md): the pages that set what this keyboard reads.
- [10-recipes.md](10-recipes.md): adding a bar button or a setting.
- [docs/STYLE.md](../docs/STYLE.md), [docs/EMOJI.md](../docs/EMOJI.md), [docs/HAPTICS.md](../docs/HAPTICS.md), [docs/ACCESSIBILITY.md](../docs/ACCESSIBILITY.md), [docs/phases/phase-5.md](../docs/phases/phase-5.md), [docs/DECISIONS.md](../docs/DECISIONS.md).
