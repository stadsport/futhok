# Ideas for later

Things the owner wants that are not in a phase yet.

## Tilted split keyboard (2026-12-22)
Each half of the split keyboard turned a little, like an ergonomic keyboard, on the unfolded screen.

- One angle, mirrored on both halves, with a slider and a live preview in the layout editor.
- Drawing the halves turned is the easy part. Taps, swipe typing, popups, key previews and the swipe
  trail all assume straight rows. The likely way: turn each touch back into the straight layout before
  anything reads it, so the typing engine doesn't change. Swipes that cross from one half to the other
  are the hard case.
- Turned halves need more height, or smaller keys.
- **Built 2026-12-22** (`SplitTilt`, `TiltMath`, `TiltTouches`): 0 to 15 degrees with a slider in the layout
  editor, kept per screen, 0 by default. The keys keep their size and the keyboard gets taller. Popups
  open upright over the turned key, tap offsets are learned apart from the straight layout's, single keys
  are edited on the straight layout, and a screen reader's touch exploration gets the straight layout.
  The owner tried the taps-only version first and wanted swiping too.
- **On a phone held sideways too (the owner's, 2026-12-25):** for small hands on large phones, and for
  handheld consoles, whose grips keep the thumbs at the edges. `ime/src/flowlayout/res/xml-land` has the
  wide screens' split rows (letters, Spanish, both symbols pages, the number row) beside the phone's
  regular ones; a test keeps the split rows the same as the wide screens'. It follows the one Split
  Keyboard switch, which is on unless turned off, so a phone turned sideways now splits. Size, tilt and
  key changes are kept apart from upright, as for every screen and orientation. Tilted, the keyboard
  gets taller, and a sideways phone has little height: at 9 degrees it took about three quarters of
  the emulator's screen until its height was dragged down. Upright nothing changes.
- **Swiping:** a swipe may cross the middle. Each point is read by the half it is on, and the gap is
  stretched so both halves agree at the middle. Up to 10 degrees simulated swipes score as on the straight
  layout; at 15 they lose about 1.5 points (docs/TYPING_EVAL.md, which also has the way to win that back).
- **Done:** the owner tested it with swiping and confirmed it works (2026-12-22).

## Translator in the suggestion bar (2026-12-23)
The owner's idea, now planned as Phase 8: docs/phases/phase-8.md.
