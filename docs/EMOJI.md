# Emoji

The emoji panel, its search and the suggestions use three files in `ime/src/main/assets/emoji/`:

- `emoji.txt`: every emoji by category, in Unicode's keyboard order, with its name, search words and
  skin tones. Built by a tool; do not edit it.
- `keywords.txt`: everyday words ("lol", "thanks") and which emoji are most used. Written by hand.
- `not-suggested.txt`: words that find an emoji in the search but do not suggest one while typing.
  Written by hand: too common, two meanings, or where a cheerful picture could hurt ("cancer").

The keyboard shows only what the phone's own font can draw, so a new emoji in the list appears by
itself once a system update brings its picture.

## Updating to a new Unicode version

Unicode publishes new emoji about once a year, in September. The app never downloads them: the list
changes with app updates (docs/DECISIONS.md, 2026-12-22).

1. Download into a new folder: `https://www.unicode.org/Public/<version>/emoji/emoji-test.txt` and
   `https://raw.githubusercontent.com/unicode-org/cldr/main/common/annotations/en.xml`.
2. Build: `python3 -I tools/emoji/emoji.py <folder>/emoji-test.txt <folder>/en.xml ime/src/main/assets/emoji/emoji.txt`
3. Look at the diff, run `./gradlew check` and `python3 -m unittest discover -s tools/emoji`, and
   update the version in THIRD_PARTY.md.

| Built | Emoji | Source files (SHA-256) |
| --- | --- | --- |
| 2026-12-22 | 18.0: 1,922, of which 332 with skin tones | `emoji-test.txt` 8f3735cda1f92a779d78af67cf86066bb1f07143dc22f2ac29394d9bc57ab21a, `en.xml` 14d0e9bb5003c085250df4ac7bd7ba1e26d92e74174d7a3a2f42dc16e07fb155 |

## Behaviour

- All emoji are one long list (`EmojiRows`), with the ones used last on top and the text smileys at the end.
  A tab goes to its section, and scrolling selects the tab of the section on top. Going to a section
  clicks like a key; scrolling past a separator gives the lighter cursor tick. Both follow the vibration
  settings. The panel opens at the section it was closed at.
- Samsung runs a keyboard's window at 60 Hz (Fold7, 2026-12-23: 114 of the last 120 frames were given
  16.7 ms). While a panel is open the keyboard asks for the display's fastest rate (`Refresh`), within the
  user's and the battery's limits. With that, 105 of 120 were given 8.3 ms. `EmojiCell` draws its text itself, as a TextView is slow to refill.
- Beside the search box are the emoji used most, as many as fit; until there are enough, the ones used last
  and then popular ones fill the row. The counts are halved every so often, so new habits win
  (`EmojiChoices`). The row only changes when the panel opens.
- Holding an emoji with a small corner offers six versions: without a skin tone and in the five. The
  choice is kept for that emoji. Two people are offered in the same tone only.
- The emoji used last (48), how often each was used and the tones are kept on the phone, and not from password or private fields.
- One backspace takes a whole emoji, however many characters it is made of (`EmojiText`).
- **While typing** (`EmojiSuggestion`, `EmojiSearch.suggest`): a whole word with one clear emoji shows it
  in the suggestion row's last place, also just after the word's space. A tap adds the emoji after the
  word, which stays; one backspace takes it away. Nothing is ever put in by itself. The switch is
  "Emoji" under Show suggestions, on by default. No AI is involved.
- **By voice** (`EmojiSpeech`): "heart emoji" or "thumbs up emoji" in dictated text becomes the emoji,
  while speaking too. "This emoji", "I love emoji" and "three heart emojis" stay as said. It is done by
  the keyboard after the cleanup, so it also works with the cleanup off; the drift guard keeps the raw
  text if the cleanup model drops an emoji or adds one nobody asked for. Backspace right after, or the chip,
  puts back the words that were said.
- **With the cleanup model (Fold7, 2026-12-22):** it writes the emoji itself or leaves the words, and either
  is fine; the drift guard accepts as many emoji as were asked for and no more. One the model writes has no
  skin tone. Six draft cases (e01 to e06) pass. How Parakeet hears these phrases is not checked yet.
