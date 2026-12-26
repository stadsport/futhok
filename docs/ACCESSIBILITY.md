# TalkBack

How Futhok works with a screen reader. LatinIME already read the keys: move a finger over them to hear them, lift it to type. Everything added since goes through `ScreenReader` (`:ime`) or, in the settings, Compose's semantics.

## What is said
- **Dictation** (`Dictation.Said`): a tone when the microphone opens, as words would be recorded; then "Turning speech into text", and the text that went in: "Added", "Added and cleaned up", "Changed to", "Put back", "Last dictation deleted", "Nothing heard". Text is never read out in password fields. Errors are toasts, which TalkBack reads by itself.
- **The mic key** is always "Voice mode". Its state is in what a double tap does (start talking, stop, talk again), so nothing is said into the open microphone. Double-tap and hold opens and closes voice mode. The Mic key choice (tap, hold, or held while speaking) doesn't apply, as a double tap can't be held; it is hidden while a screen reader is on. A mic key among the keys of the keyboard does the same as the one in the bar.
- **Panels** (emoji, emoji search, copied texts, layout adjuster) have pane titles, said when they open. What a panel or chip covers is hidden from TalkBack.
- **Emoji:** double-tap and hold for skin tones. Search says how many it found and which one Enter adds.
- **Copied texts:** "Delete" is one of a text's actions, in place of swiping it away.
- **Layout adjuster:** height, width and position are sliders (swipe up or down). Under "Keys", each key is a slider for its width, with Remove, Move left and Move right as actions; a double tap on a removed key puts it back. The bar's keys come first and are buttons, not sliders, as each is one place wide. "Move to the bar" and "Move to the keys" take a key up or down; the layout button has no Remove.
- **Keys of the keyboard in the bar** are buttons named as the key is; a double tap types.
- **The autocorrect button** is named for its state, "Autocorrect off" or "Autocorrect on", which is said again when it changes. What a double tap does: turn it on or off for this app's field.
- **The translator:** its box is reported as an edit field, with every change, so TalkBack repeats letters, words and deletions as it does elsewhere. The translation is read once the text hasn't changed for 2 seconds, marked with its language. Moving between the box and the app, a new pair of languages, Insert and closing are announced. The X is "Clear the text" while there is one, otherwise "Close the translator". A dimmed speaker is "No offline … voice", and a double tap adds one.
- **Shift, symbols and long presses** are announcements. LatinIME sent them as window changes, which today's TalkBack takes for the keyboard's new name.

## Different with a screen reader on
- Taps come from the middle of the key, so they neither train nor use the tap adaptation, and the tune-up page says there is nothing to tune.
- Swipe typing isn't possible: TalkBack uses the finger's movement itself.
- Setup says each new page's step and title, leaves out the tune-up and the page that asks what the mic key does, and like the Voice Dictation page explains the double tap instead of holding the key. Its pictures are decoration: they are hidden from TalkBack and stand still while it is on, and everything they show is also in the page's text.
- The settings ask `ScreenReader.isOn(context)`: `isOn()` only knows once the keyboard has started.

## Rules for new UI
- A label for every button without text, from resources; the action's name if a double tap or hold does something unexpected.
- Anything done by dragging, swiping or holding also needs a click or an action.
- Switches are `toggleable`, choices `selectable` in a `selectableGroup()`. For a grid, give rows and columns instead: `selectableGroup()` counts it wrongly.
- A popup window's title isn't said by itself: say it as it opens.
- Say what changes away from the finger; don't say what the focus already does.

## Testing
On the emulator, `adb shell input` goes past TalkBack, so it proves nothing. Touches have to come from the emulator's console (`event mouse`). TalkBack writes what it says to the log when its log level is "verbose". `uiautomator dump` can suspend it. It is silent while the microphone records.
