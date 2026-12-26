# Material Flow

Futhok's visual style, shared with No BS Teleprompter: Material Design 3 structure and type, with
Flowbite-style surfaces (outlined cards, soft drop shadows and one red accent).
The source of truth is the teleprompter's `lib/ui/theme.dart` (`AppPalette`, `AppSpacing`, `AppText`).
Change a value there and here together.

## Shapes

- Keys and cards: 8 dp corners (teleprompter `tileRadius`), a 1 dp outline, and a drop shadow
  (Flutter: blur 4, offset y 4; on Android drawables, two offset layers, 2 dp in the shadow color
  and 3 dp at about 60% of it, to fake the blur). The backdrop is lighter than black so the shadow shows.
- Panels, popups and the key preview: 12 dp corners (`radius`), 1 dp outline, no shadow.
- Selected or on (caps lock): a 2 dp accent outline instead of the 1 dp one.
- Primary action (Enter, Send, Search...): the quick-action tile, an outline in the accent's border color.
- Backdrop: plain. The teleprompter's dot pattern is not used on the keyboard. It also fills the
  padding under the keys for the navigation bar.
- A held key's options float above the finger, by 60% of the key's height or at least 26 dp, with a tail
  down to the key in the panel's fill and outline (`PopupTail`). Sliding picks options as if the box
  were at the key.
- Shift while it is on: the accent. The cursor close-up leaves only the caret's width between letters.
- The suggestion strip has no line below it, so its contents sit halfway between its top line and the first
  row of keys, a little below the strip's own middle. Voice mode's bar is as high as the strip and is
  centred on itself.
- The autocorrect button, in fields whose app asks for none: like the paste button, an outlined button in the
  middle of the strip. Its icon is dim while autocorrect is off and in the accent while it is on. Beside the paste
  button only the icon is left.
- Voice mode (`VoiceBar`): holding the mic key for 0.3 s grows an accent circle out of it until it fills
  the suggestion bar, with a click down at the start and a click up at the end; holding again takes it
  back in 0.42 s, of which the first 0.12 s is still for a tap. Both speed up all the way and stop at once. With Hold while Speaking (Push to Talk) the bar stays while the key is held and until the text is in, then goes by itself. With Tap to Activate there is no hold to show: the circle grows by itself once the finger is up. A mic key among the keys of the keyboard drives the same bar. The words on it and the undo chip are white. While listening, a smooth white ripple leaves the
  mic, as strong as the voice; while text is made or cleaned, three steady rings. **Nothing moves while
  the microphone is off and nothing is being done.** With Android's animations off, only the mic's ring
  shows the voice, and the hold takes just as long.
- Dictated text not yet cleaned: the accent at 30% behind it, and an underline for apps that don't
  draw colours.
- Emoji panel: the search box has round ends and a 1 dp outline in the secondary text color at half
  strength; it grows to the row's full width in 0.22 s. The categories are icons on the left, with a pill
  in the soft accent behind the selected one. The emoji lie on the backdrop lightened with white (45% on
  light boards, 7% on dark ones), with a hairline between sections. They cast a soft shadow 2 dp down,
  text smileys don't. ABC and backspace float over them as function keys with round ends, the Enter
  key's accent outline (2 dp) and a stronger shadow, 5 dp soft and 3 dp down, in the panel's
  two bottom corners. The list and the categories end in a gutter, to scroll out from under them.
- Clipboard panel: cards with 8 dp corners and the search box's line, on the panel's backdrop; "Clear all"
  in the accent. A card follows the finger sideways and fades.
- Translator bar: the language menus and Insert have round ends with a 1 dp line, dim for the menus and the accent
  for Insert; the menu's list looks like the skin tone popup, with the chosen language in the accent. Hints, and a
  translation that is out of date, are dim. The X is dim, and red (#FF5449 on dark boards, #C62828 on light ones,
  in every theme) once it has cleared the text and the next press closes.
- Pressed: a darker or lighter fill on neutral keys; the accent at 22% alpha on accent keys.

## Colors

| Role | Dark | Light | Teleprompter name |
| --- | --- | --- | --- |
| Backdrop | #1A1A1B | #ECECED | page / quickAccess |
| Letter key | #212020 | #FFFFFF | card / tile |
| Function key (shift, delete, ?123) | #2A2929 | #F7F7F7 | (one step above card) / card |
| Key outline | #3F3F3F | #E2E2E2 | cardBorder |
| Key pressed | #3A3939 | #E4E4E5 | (state layer) |
| Shadow | #40000000 | #1F000000 | shadow |
| Accent (highlight, gesture trail) | #E53935 | #D32F2F | accent |
| Action key outline | #FF0000 | #E10600 | tileBorder |
| Suggestion strip | #1A1A1B, rule #5B5B5B above | #FFFFFF, rule #D6D6D6 above | appBar, appBarDivider |
| Popup panel | #1A1A1B, outline #6C6C6C | #FFFFFF, outline #CFCFCF | panel, panelBorder |
| Key text | #FFFFFF | #1A1A1B | onTile |
| Function key text | #D9D9D9 | #3F3F3F | cardTitle / cardMeta |
| Secondary text (suggestions, space label) | #A8A8A8 | #6B6B6B | cardDescription |
| Long-press hints, 5 dp inside the key's top right corner | #747474 | #9A9A9A | (one step dimmer than switchOff) |

## User style settings

Settings, Appearance & Layout (`dev.flowtype.ime.KeyboardStyle`) change the keyboard's look within Material Flow:

- **Theme:** Classic (default: the greys above, with the accent colour below) or one of five that bring
  their own colours, each in a light and a dark version (`materialflow_flowthemes.xml`):

  | Theme | Dark | Light |
  | --- | --- | --- |
  | Golden Age, the app icon | purple keys on deeper purple, sand letters, gold accent | the icon itself: purple keys on sand, gold on the keys, purple on the sand |
  | Winter | muted cobalt keys on navy, icy blue accent | the same keys on pale ice, icy blue on the keys, deeper blue on the ice |
  | Harvest | tan-brown keys, warm green accent | cream keys on soft tan, olive green accent |
  | Spring | muted green keys, blue accent | pale green keys on sage, blue accent |
  | Ragnarok | Classic's greys with an orange red | the same |

  Ragnarok's red has one hue everywhere (#E8452A, light #D63A1A), a little more orange than Classic's;
  its action-key outline is no longer a purer red than Shift.
  As a theme can have dark keys on a light board, text and accents come twice: on the board (`flowText`,
  `flowAccent`) and on the keys (`flowKeyText`, `flowKeyAccent`). What is drawn on the suggestion bar or a
  panel uses the first, what is on a key the second. `flowtype_attrs.xml` says what each colour is for.
  A theme has to define all of them, and `KeyboardStyleTest` checks that text can be read: 7:1 for
  letters, 4.5:1 for other text, 3:1 for accents; long-press hints are dim on purpose (2.5:1).
- **Light or dark:** Follow the system, Light, Dark (default) or Black. Black is the dark version on a pure black
  backdrop, strip and panels (#000000), for OLED screens; keys stay as in Dark.
- **Accent colour:** (Classic only) Red (default, the colours above), Blue, Green, Purple, Orange or Teal. Each has a
  shade for each theme, an action-key outline, and the 22% soft version (`materialflow_overlays.xml`).
  Material Flow's drawables and colours read every colour except the shadow from theme attributes
  (`?attr/flowKey`, `flowAccent`...), never fixed values.
- **Font:** the phone's default (default), Roboto, Roboto Condensed, Serif, Monospace (all on the
  phone), or Space Grotesk, Space Mono, Inter, Atkinson Hyperlegible, Nunito (bundled in
  `ime/src/main/assets/fonts`, SIL Open Font License 1.1, from github.com/google/fonts). Keys and
  suggestions use it.
- **Label size:** 85% to 130% of the theme's key label sizes.
  Those are a share of the key's height, made smaller on keys narrower than 3:4 so that labels follow the
  key's area (`KeyboardStyle.labelShapeScale`): the Fold's outer screen has taller but narrower keys than
  the inner one, and got bigger labels.

## Type

Roboto with the Material 3 type scale, as in `AppText`: titles 16/24 medium (0.15 tracking),
labels 14/20 medium (0.1), body 14/20 (0.25), captions 12/16 (0.4). Key letters keep LatinIME's sizes.

## Where it is applied

- Keyboard: `ime/src/materialflow/res` overrides the LatinIME Material
  Light and Dark themes (keys, action key, previews, popups, suggestion strip, colors). It is a
  build-type overlay, so upstream resources stay untouched. Material Dark is the default theme
  (a one-line change in upstream `KeyboardTheme.java`); Light stays selectable in the keyboard's settings.
- Settings and onboarding (`:settings`, Compose): see "Settings screens" below.

## Settings screens

The first page starts with a search box (`ui/Search.kt`): a card with the outline in the accent while it is used. The setting a result leads to gets the accent at 40% behind its title, fading out after a second.

`:settings` (Compose, Material 3) copies the teleprompter's settings pages: `Subpage`, `SettingsCard`,
`SettingRow`, `ToggleCard`, `NavCard`, `ButtonGroup` and `StepperSlider` have Compose versions of the
same names in `settings/.../ui/Components.kt` (`ToggleCard` is `SwitchCard`).

- Page: a plain header (60 dp, back arrow, title in the title style) with a 1 dp rule under it,
  over a column of cards 14 dp apart, 18 dp from the top and 14 dp from the sides, at most 640 dp
  wide and centred on the unfolded screen.
- Card: 12 dp corners, 1 dp outline, the drop shadow (blur 4, offset y 4), 20 dp padding.
  A card that opens a page ends in a chevron.
- Controls: switches on the accent track, grey knob and outline when off; sliders with the
  accent thumb, a grey track and no step dots, -/+ buttons and the value beside the label;
  joined option buttons with the selected one filled in the outline colour.
- Progress: the slider's 8 dp grey track, filled with the accent, with the amounts in captions below.
- Setup: one page per step. A row of 4 dp bars shows the steps, in the accent up to this one, with
  "Step 2 of 5" in a caption. Then, centred: the step's moving picture (below), over its name
  (22 sp, medium) and its state in the accent. A step that is done, put off or can't be has no
  picture: its icon (30 dp, in the accent) on a 64 dp circle of the accent at 14%, a tick once it is
  done. What to do is in one card below. Lists on these pages have small icons or numbers in the
  accent instead of bullets. A choice (the mic key) is a column of outlined rows, the chosen one
  with the accent outline and a tick. Back (outlined, left) and Next (filled, right) stay at the
  bottom of the screen under a 1 dp rule, whatever the page's length, with "Skip with Defaults" as
  plain words between them (the owner's, 2026-12-25).
- Setup pictures (`SetupArt.kt`, the owner's wish, 2026-12-25: "fun, clear, professional, tight
  animations"): 132 dp high, drawn on a 220 by 100 grid with the settings' own colours only (card,
  outline, text and the accent), so they follow the theme as it is picked. Line work is 1.2 to 2
  units with round ends; a fingertip is a ring that fills and shrinks while it presses, a tap leaves
  one ring, a hold closes a ring around the fingertip. Each shows what the step does, not a
  decoration, loops in 3 to 6 seconds, and fades in and out over the first and last 5% so that the
  loop doesn't jump; the last page's plays once. With Android's animations off, or a screen reader
  on, each stands still at the moment that shows it best (`SetupArt.rest`). A screen reader hears
  nothing of them.
- Layout (the owner's, 2026-12-23): Typing & Swiping groups its switches under headings (`SectionCard`:
  one card, a thin rule between the rows); the other pages have a card per setting. What depends on a
  switch that is off is dimmed, not hidden, inside a section. Titles are in Title Case, with "&"
  for "and", and US spelling.
- Theme: the settings follow the keyboard's theme settings, so one choice styles both; the predefined
  themes give them the board's colours (`FlowTokens.forTheme`), and the table below is Classic's.
  Black puts the page, header and dialogs on #000000; cards stay as in Dark. The Material 3
  colour scheme takes primary from the accent and keeps every surface neutral, with no tint.

Colours (`FlowTokens.kt`; `SettingsStyleTest` checks this table against it):

| Token | Dark | Light |
| --- | --- | --- |
| appBar | #1A1A1B | #FFFFFF |
| onAppBar | #FFFFFF | #1A1A1B |
| appBarDivider | #5B5B5B | #D6D6D6 |
| page | #1A1A1B | #F4F4F5 |
| card | #212020 | #F7F7F7 |
| cardBorder | #3F3F3F | #E2E2E2 |
| shadow | #40000000 | #1F000000 |
| cardTitle | #D9D9D9 | #1F1F1F |
| cardMeta | #D9D9D9 | #3F3F3F |
| cardDescription | #A8A8A8 | #6B6B6B |
| bodyText | #E9E9E9 | #2B2B2B |
| panel | #1A1A1B | #FFFFFF |
| panelBorder | #6C6C6C | #CFCFCF |
| divider | #3F3F3F | #E0E0E0 |
| onAccent | #FFFFFF | #FFFFFF |
| switchOff | #8A8A8A | #8A8A8A |
| sliderActive | #BABABA | #6C6C6C |
| sliderInactive | #3D3D3D | #D9D9D9 |

## App icon
`icon.png` in the project's folder is the owner's picture: a purple keycap with a rune on sand (#CCBEAA). The rune is ansuz (ᚨ, "a") on purpose: it stands in for an A and looks like a Latin F. The launcher icon (`app/src/main/res/mipmap-*`) shows all of it: the picture is 72 of the 108 dp of an adaptive icon, the part launchers show, and the sand goes on around it. `ic_launcher_monochrome` is the key's outline and the rune, for tinted icons.
