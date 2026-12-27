# Testing Futhok

Thank you for trying Futhok, a keyboard for Android that types, swipes and takes dictation without sending anything you type or say anywhere. This is an early version: so far it has been used every day on one phone, a Galaxy Z Fold7.

## What you need
- An Android phone with Android 12 or later (nearly all phones from the last few years).
- For dictation: about 6 GB of memory for the Lite voice model, or 8 GB for Standard, and 2 to 5 GB of free space. Without that, typing still works fully.
- English. Typing in other languages isn't ready.

## Install
1. Open the `futhok-….apk` file you were sent, from your messages or the Files app.
2. Android asks whether that app may install apps. Allow it, then go back. You can turn this off again afterwards.
3. Google Play Protect may say it doesn't know the app. That is expected for an app outside the Play Store. If it offers to scan the app, that sends a copy of the app to Google, not anything you typed.
4. Open Futhok and follow the steps. Android warns that a keyboard can see what you type; it says that about every keyboard.

**If the install is blocked**
- On a Samsung phone, Auto Blocker may be on: Settings, Security and privacy, Auto Blocker. Turn it back on afterwards.
- Google is starting to block apps from developers it hasn't verified, first in some countries. If your phone says so, stop there and tell us which country you are in.

## New in 0.2.5
- Autocorrect in address bars and other fields where an app turns it off. In such a field the bar above the keys shows **Autocorrect off**: tap it to turn on suggestions and autocorrect there. Futhok remembers it for that kind of field in that app, so Chrome's address bar is one choice and the boxes on web pages another. Tap it again, while the field is empty, to turn it back off. In an address bar, web addresses such as "example.com" are left as you typed them.

## New in 0.2.4
- Dictation makes lists: "First, call the bank. Second, email Sam." becomes a numbered list, and items that each start with "bullet" a bulleted one. Pause after each number.
- Say punctuation aloud: "comma", "question mark", "exclamation point", "open parenthesis" and "close parenthesis". "All caps" puts the next word in capitals. "A period of two weeks" stays as you said it.
- "New line", "scratch that", "never mind", "delete that" and "undo that" work more often. "Delete that" also works after you pressed Enter.
- Phone numbers and email addresses you say come out right more often, and the last word is no longer cut short when you let go of the mic key early.
- The clean text shows up more often: the voice models stay ready for ten minutes after you dictate.
- Lists, punctuation said aloud, "all caps" and "new line" need the Standard voice models, with Clean Up Dictation on.
- The first-time setup has a moving picture on each page, a choice of colors, a page for how the mic key works, and a short tour. Skip with Defaults takes you past the rest.
- The split keyboard, tilted or not, also works on a phone held sideways.

## New in 0.2.3
- The mic key has three ways to work, under Dictation in Voice Dictation: Tap to Activate, Hold to Activate, and Hold while Speaking (as before, unless you had switched Push to Talk off). In voice mode opened by a tap or a hold, tap to stop and start listening and hold to close.
- A mic key you moved among the keys of the keyboard now works the same as the one above the keys. Before, it always opened with a tap.
- In the Keys editor, a key you drop where it can't go stays where it was, Reset key no longer leaves a row that can't be shown, and holding the middle of a narrow key lifts it instead of resizing it.
- A split bottom row arranged before 0.2.2 shows as you arranged it again.

## New in 0.2.1
- Push to Talk is now how the mic key works: hold it while you talk and let go when you are done. Voice mode is still there, with the Push to Talk switch off under Dictation in Voice Dictation.
- The translator's X first clears the text and turns red; press it again to close the translator.
- A missed space is fixed more often: run-together words such as "onthe" are out of the dictionary.
- Contact Names is gone, and with it the contacts permission. Futhok asks for no access to your contacts.
- If a voice model doesn't work on your phone, Futhok offers another one and shows its size. It no longer downloads it by itself.
- Report a Problem, near the bottom of the settings and in the layout editor. It opens a report on GitHub with your Futhok version and phone filled in; you need a GitHub account.
- Data & Privacy ends with a contact address and the privacy policy's address.

## New in 0.2.0
- The translator, described below. You can type or dictate into it, and hear both texts read aloud.
- Autocorrect goes by where your taps landed, and can fix a slip that makes another real word. Suggestions for the next word are better.
- Press Backspace right after a correction to get your own word back. Futhok won't correct that word again.
- A space that lands on the letter above the spacebar is put right.
- A gentle tick for each deletion while you hold Backspace. The switch is in Sound & Feel, under Vibration.
- Voice mode opens and closes with a shorter hold of the mic key.
- Push to Talk, a switch under Dictation in Voice Dictation: hold the mic key while you talk and let go when you are done. (Since 0.2.1 it is on from the start.)
- A search field in settings, and a first-time setup with one page per step.
- On a split keyboard, nothing moves anymore when you switch between letters and numbers.

## Please try
- Use it as your keyboard for a few days, in the apps you use most.
- Swiping over the letters, fixing a wrong word, and the emoji panel.
- Dictation: hold the mic key while you talk, and let go when you are done.
- Password fields, web addresses and phone numbers.
- The translator, with the Standard voice models: see below.

## The translator
It translates between English and Spanish, French or Chinese, on your phone and without the internet. It is off at first.
1. In Futhok's settings, open Typing & Swiping and turn on Translator. The card says whether your phone has what it needs.
2. In a message, tap the button with a character and an A, at the right end of the bar above the keys. The keys now type into the translator, not into the message.
3. Stop typing for a moment and the translation appears. Insert puts it into the message.

The speaker beside a text reads it aloud. It uses your phone's text-to-speech app, and needs that language's voice on the phone; tap a dimmed speaker to add it, which needs the internet once.

**Translations can be wrong while sounding right.** Don't use it for allergies, medicines or anything else that matters. If you speak Spanish, French or Chinese, we would love to hear which translations are wrong or sound odd. Send us only made-up sentences, not your own messages.

## What to tell us
Futhok has no crash reports or statistics, so we only know what you tell us. With a GitHub account, use Report a Problem in Futhok's settings; otherwise tell whoever sent you the file:
- your phone's model and Android version, and Futhok's version (at the bottom of its settings);
- what you did, what happened, and what you expected;
- for dictation: how long the text took to appear, and which voice model you use.

Leave out anything private, also from screenshots.

## Good to know
- Updates don't come by themselves. When you get a new file, install it over the old one: your settings and words stay. **Uninstalling deletes them.**
- To stop, choose your old keyboard in Android's keyboard settings, then uninstall Futhok. That deletes the voice models too.
- Futhok only connects to the internet to download voice models, when you ask for them. Voices for reading translations aloud are downloaded by your phone's text-to-speech app.
