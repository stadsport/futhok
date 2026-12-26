package dev.flowtype.settings

import dev.flowtype.settings.pages.LICENCES
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Data & privacy page only says what the code does, and the licences page lists what ships.
 * When one of these fails, fix the page's words or the code, not the test.
 */
class AboutPagesTest {
    private val root = File("..")
    private fun read(path: String) = File(root, path).readText()
    private val strings = read("settings/src/main/res/values/strings.xml")

    /** Manifests that end up in the app (upstream's own manifest is not used). */
    private val appManifests = listOf(
        "app/src/main/AndroidManifest.xml",
        "ime/src/main/AndroidManifest.xml",
        "settings/src/main/AndroidManifest.xml",
    ).map(::read)

    private fun sources(vararg dirs: String) = dirs.flatMap { dir ->
        File(root, dir).walk().filter { it.extension == "kt" || it.extension == "java" }.map { it.path to it.readText() }.toList()
    }

    /** The Data & privacy page's Voice section (Phase 3 task 6). */
    @Test
    fun voiceClaimsHold() {
        val page = read("settings/src/main/kotlin/dev/flowtype/settings/pages/PrivacyPage.kt")
        for (n in 1..7) assertTrue("voice paragraph $n", page.contains("R.string.privacy_voice_$n"))
        assertFalse("a new paragraph needs a check here", strings.contains("privacy_voice_8"))
        val app = listOf("app/src/main", "ime/src/main", "settings/src/main", "voice/src/main", "voice-client/src/main", "models/src/main")
        val shipped = sources(*app.toTypedArray()) + sources("third_party/latinime/java/src")

        // 1. "Listens only from your tap on the mic key": one place records, and one place starts a
        // session in a shipped build, the mic key's (debug screens are in app/src/debug).
        assertEquals(listOf("VoiceSessionService.kt"), shipped.filter { it.second.contains("AudioRecord(") }.map { File(it.first).name })
        assertEquals(listOf("Dictation.java"), shipped.filter { Regex("""new VoiceClient\(|VoiceClient\(this""").containsMatchIn(it.second) }.map { File(it.first).name })
        val dictation = read("ime/src/main/java/dev/flowtype/ime/Dictation.java")
        assertEquals("sessions start only from a tap on the key", 1, Regex("""mSession\.start\(""").findAll(dictation).count())
        assertTrue(dictation.substringBefore("mSession.start(").substringAfterLast("public void ").startsWith("onKey("))
        // "It asks for the microphone only from its own settings."
        assertEquals(listOf("VoicePage.kt"), shipped.filter { it.second.contains("RequestPermission()") && it.second.contains("RECORD_AUDIO") }.map { File(it.first).name })

        // 2. "On this phone, in a separate part that Android blocks from the internet."
        val voiceManifest = read("voice/src/main/AndroidManifest.xml")
        val components = Regex("""<(service|activity|receiver|provider)\b[^>]*>""").findAll(voiceManifest).map { it.value }.toList()
        assertTrue(components.isNotEmpty())
        for (c in components) assertTrue(c, c.contains("""android:process=":voice""""))
        val processes = appManifests[0].substringAfter("<processes>").substringBefore("</processes>")
        assertTrue(processes.contains("""<process android:process=":voice" />"""))

        // 3. "Never saved to a file, sent anywhere or written to logs": the voice code has no logging,
        // no file or network output and no recorder that writes files. Text in logs is also caught
        // everywhere by the TypedTextLogDetector lint rule, which looks for transcripts.
        val voice = sources("voice/src/main", "voice-client/src/main")
        for ((path, text) in voice) {
            for (bad in listOf("android.util.Log", "Log.", "println(", "FileOutputStream", "openFileOutput", "FileWriter", "RandomAccessFile", "writeBytes", "writeText", "appendText", "appendBytes", "outputStream()", "bufferedWriter", "SharedPreferences", "SQLite", "System.out", "System.err", "printStackTrace", "MediaRecorder(", "HttpURLConnection", "java.net.", "Socket("))
                assertFalse("$path has $bad", text.contains(bad))
        }
        assertTrue(read("lint-checks/src/main/kotlin/dev/flowtype/lint/TypedTextLogDetector.kt").contains("transcript"))

        // 4. "Dictated words aren't added to the words it learns": the keyboard puts them straight into
        // the field, past the code that learns (InputLogic's onTextInput and commitChosenWord).
        val ime = read("third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java")
        val host = ime.substringAfter("mDictationHost =").substringBefore("\n    };")
        assertTrue(host.contains("connection.commitText(text, 1);"))
        for (learns in listOf("onTextInput", "commitChosenWord", "UserHistory", "performAdditionToUserHistoryDictionary", "addWordToUserDictionary"))
            assertFalse(learns, host.contains(learns))
        assertFalse(dictation.contains("Dictionary") && dictation.contains("addWord"))
    }

    /** The Voice section's part on the cleanup, the last dictation and Names & Terms (Phase 4 task 8). */
    @Test
    fun cleanupClaimsHold() {
        val service = read("voice/src/main/kotlin/dev/flowtype/voice/VoiceSessionService.kt")
        val lm = read("voice/src/main/kotlin/dev/flowtype/voice/LiteRtLm.kt")
        val dictation = read("ime/src/main/java/dev/flowtype/ime/Dictation.java")

        // 5. "It gets only what you dictated and any of your Names & Terms that sound like part of
        // it": the keyboard sends these and nothing else, and the model is told of possible terms only.
        val sent = Regex("""extras\.put\w+\(VoiceProtocol\.(\w+)""").findAll(dictation).map { it.groupValues[1] }.toSet()
        // The language only picks the speech model.
        assertEquals(setOf("KEY_CLEANUP", "KEY_SINGLE_LINE", "KEY_VOCABULARY", "KEY_LANGUAGE", "KEY_DEBUG_CLIP"), sent)
        assertFalse(dictation.contains("getTextBeforeCursor"))
        assertTrue(service.contains("CleanupHints(vocabulary.maybe(it)"))
        // "Starts fresh each time": a conversation is given up when it is opened, and closed after one text.
        assertTrue(lm.substringAfter("private fun open(").substringBefore("\n    }").contains("prepared = null"))
        assertEquals(1, Regex("""sendMessage\w*\(""").findAll(lm).count())
        assertTrue(lm.contains("open(prompt).use {"))
        // The library writes its own log, past our checks, so it is told to write none.
        assertTrue(lm.contains("setNativeMinLogSeverity(LogSeverity.INFINITY)"))
        val chinese = read("voice/src/main/kotlin/dev/flowtype/voice/FunAsr.kt")
        assertTrue(chinese.contains("setNativeMinLogSeverity(LogSeverity.INFINITY)"))
        assertTrue("nothing said before is kept", chinese.contains("engine.createConversation(config).use { it.sendMessage("))
        // "Turn it off under Voice Dictation": that page has the switch.
        assertTrue(read("settings/src/main/kotlin/dev/flowtype/settings/pages/VoicePage.kt").contains("R.string.cleanup_title"))
        assertTrue(strings.contains("""<string name="voice_title">Voice Dictation</string>"""))

        // 6. "The keyboard remembers your last dictation, in memory only", until any of these:
        val forgets = dictation.substringAfter("public void pause() {").substringBefore("\n    }")
        for (part in listOf("forgetUndo();", "forgetEdit();", "forgetLast();")) assertTrue(part, forgets.contains(part))
        for (event in listOf("public void interrupt() {\n        pause();", "public void onHide() {\n        interrupt();", "if (!field.equals(mField)) interrupt();"))
            assertTrue(event, dictation.contains(event))
        for (name in listOf("Dictation", "DictationText", "DictationCommand", "SpokenEdit", "DictationRecord")) {
            val text = read("ime/src/main/java/dev/flowtype/ime/$name.java")
            for (bad in listOf("Log.", "System.out", "FileOutputStream", "FileWriter", "openFileOutput", ".edit()", "SQLite", "printStackTrace"))
                assertFalse("$name has $bad", text.contains(bad))
        }

        // 7. "Names & Terms ... leave it only in a file you export yourself".
        val users = sources("app/src/main", "ime/src/main", "settings/src/main", "voice/src/main", "models/src/main")
            .filter { it.second.contains("VocabularyList") }.map { File(it.first).name }.toSet() + "Dictation.java"
        assertEquals(setOf("VocabularyList.java", "Dictation.java", "LearnedWords.java", "LearnedWordsArchive.java", "VocabularyPage.kt", "LearnedWordsCard.kt"), users)
        assertTrue(strings.contains("It also holds your Names &amp; Terms"))
    }

    /** The Clipboard section (Phase 5 task 2). */
    @Test
    fun clipboardClaimsHold() {
        val history = read("ime/src/main/java/dev/flowtype/ime/ClipHistory.java")
        val watcher = read("ime/src/main/java/dev/flowtype/ime/ClipboardWatcher.java")
        val panel = read("ime/src/main/java/dev/flowtype/ime/ClipboardPanel.java")
        val ime = read("third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java")
        // "Only if you turn on ...": one class reads the clipboard, and only while the setting is on.
        val shipped = sources("app/src/main", "ime/src/main", "settings/src/main", "voice/src/main", "voice-client/src/main", "models/src/main", "third_party/latinime/java/src")
        assertEquals(listOf("ClipboardWatcher.java"), shipped.filter { it.second.contains("ClipboardManager") || it.second.contains("getPrimaryClip") }.map { File(it.first).name })
        assertTrue(watcher.contains("getBoolean(PREF, false)"))
        assertTrue(read("settings/src/main/kotlin/dev/flowtype/settings/pages/TypingPages.kt").contains("rememberBooleanPref(dev.flowtype.ime.ClipboardWatcher.PREF, false)"))
        assertTrue(watcher.contains("if (on) {\n            clipboard.addPrimaryClipChangedListener(mOnCopied);"))
        // "The last 20 texts, each for an hour".
        assertTrue(history.contains("MAX = 20;") && history.contains("KEEP_MS = 60 * 60 * 1000;"))
        // "In memory only: never in a file or in logs."
        for ((name, text) in listOf("history" to history, "watcher" to watcher, "panel" to panel, "offer" to read("ime/src/main/java/dev/flowtype/ime/PasteOffer.java")))
            for (bad in listOf("Log.", "System.out", "System.err", "FileOutputStream", "FileWriter", "openFileOutput", ".edit()", "SQLite", "printStackTrace", "Bundle"))
                assertFalse("$name has $bad", text.contains(bad))
        // "Turning it off ... or switching to another keyboard forgets them all": the keyboard's
        // service ends then, and that counts as turning it off.
        assertTrue(watcher.contains("removePrimaryClipChangedListener(mOnCopied);\n            clear();"))
        assertTrue(ime.substringAfter("public void onDestroy() {").substringBefore("super.onDestroy()").contains("mClipboard.stop();"))
        // "Leaves out what an app marks as sensitive, and ... a password field": not even read.
        assertTrue(watcher.contains("if (!sensitive && !privateField) {\n            final ClipData clip = clipboard.getPrimaryClip();"))
        assertTrue(ime.substringAfter("private boolean isInPrivateField() {").substringBefore("\n    }").contains(".mNoLearning"))
        // "You can't open the history while the phone is locked."
        assertTrue(ime.substringAfter("public void openClipboard() {").trim().startsWith("if (!mClipboard.isOffered()) return;"))
        assertTrue(watcher.substringAfter("public boolean isOffered() {").substringBefore("\n    }").contains("isDeviceLocked()"))
        // "... shows on the suggestion bar ..., but never ... while the phone is locked"; which
        // fields is PasteOfferTest's.
        assertTrue(watcher.substringAfter("public String offerFor(").substringBefore("\n    }").contains("isOffered() ? PasteOffer.find("))
        assertTrue(ime.substringAfter("public void pasteOffered() {").substringBefore("\n    }").contains("mClipboard.offerFor("))
    }

    @Test
    fun offlineClaimHolds() {
        assertTrue(strings.contains("a process that Android blocks from the internet"))
        assertTrue(strings.contains("Futhok does have the internet permission"))
        // Every process is denied the internet, and only ":models" gets it back.
        val processes = appManifests[0].substringAfter("<processes>").substringBefore("</processes>")
        assertTrue(processes.trim().startsWith("""<deny-permission android:name="android.permission.INTERNET" />"""))
        val allowed = Regex("""<process android:process="([^"]*)">\s*<allow-permission""").findAll(processes)
        assertEquals(listOf(":models"), allowed.map { it.groupValues[1] }.toList())
        assertEquals(1, Regex("<allow-permission").findAll(processes).count())
        // The keyboard has no process of its own, so it runs in the app's main one.
        for (manifest in appManifests.drop(1)) assertFalse(manifest.contains("android:process"))
        // "It sends nothing about you" and "only when you ask it to": the only request headers set
        // are these three, and downloads are only scheduled by start() and its continuations.
        val sources = File(root, "models/src/main/kotlin").walk().filter { it.extension == "kt" }.map { it.readText() }.toList()
        val headers = sources.flatMap { Regex("""setRequestProperty\("([^"]+)"""").findAll(it) }.map { it.groupValues[1] }
        assertEquals(setOf("User-Agent", "Accept-Encoding", "Range"), headers.toSet())
        assertEquals(1, sources.sumOf { Regex("""scheduler\.schedule\(job\.build\(\)\)\s*\n""").findAll(it).count() })
    }

    @Test
    fun backupClaimHolds() {
        val app = appManifests[0]
        assertTrue(app.contains("""android:allowBackup="false""""))
        val rules = read("app/src/main/res/xml/data_extraction_rules.xml")
        for (section in listOf("cloud-backup", "device-transfer")) {
            val body = rules.substringAfter("<$section>").substringBefore("</$section>")
            assertTrue("$section excludes everything", body.contains("""<exclude domain="root" path="." />"""))
            assertFalse("$section includes nothing", body.contains("<include"))
        }
    }

    @Test
    fun contactsAreNeverRead() {
        val latin = "third_party/latinime/java/src/com/android/inputmethod/latin"
        // No permission to read them, in any module's manifest.
        for (module in listOf("app", "ime", "voice", "models", "settings")) {
            assertFalse(module, read("$module/src/main/AndroidManifest.xml").contains("CONTACTS"))
        }
        // The keyboard never opens a contacts dictionary, whatever an older install saved; "false"
        // also makes it delete a names file left from before.
        assertTrue(read("$latin/settings/SettingsValues.java").contains("mUseContactsDict = false;"))
        assertTrue(read("$latin/DictionaryFacilitatorImpl.java").contains("deleteContactsFiles(context)"))
        assertTrue(read("$latin/utils/ImportantNoticeUtils.java").contains("if (true) return false;"))
        // Nothing in the settings asks for them or says they are read.
        assertFalse(read("settings/src/main/kotlin/dev/flowtype/settings/pages/TypingPages.kt").contains("CONTACTS"))
        assertFalse(Regex("contacts|Contact Names|contact names").containsMatchIn(strings))
    }

    @Test
    fun passwordClaimHolds() {
        val attributes = read("third_party/latinime/java/src/com/android/inputmethod/latin/InputAttributes.java")
        assertTrue(Regex("""shouldSuppressSuggestions = mIsPasswordField""").containsMatchIn(attributes))
    }

    @Test
    fun noLearningClaimHolds() {
        assertTrue(strings.contains("learns nothing either in fields that ask keyboards not to"))
        val attributes = read("third_party/latinime/java/src/com/android/inputmethod/latin/InputAttributes.java")
        assertTrue(attributes.contains("mNoLearning = mIsPasswordField ||"))
        assertTrue(attributes.contains("IME_FLAG_NO_PERSONALIZED_LEARNING"))
        // The keyboard tests check InputLogic's two gates (PrivacyStorageTest).
    }

    @Test
    fun beforeUnlockClaimHolds() {
        assertTrue(strings.contains("locked until you first unlock the phone"))
        assertTrue(read("ime/src/main/AndroidManifest.xml").contains("android:directBootAware=\"true\""))
        val facilitator = read("third_party/latinime/java/src/com/android/inputmethod/latin/DictionaryFacilitatorImpl.java")
        assertTrue(facilitator.contains("if (unlocked && usePersonalizedDicts)"))
    }

    @Test
    fun exportWarnsItIsPlain() {
        assertTrue(strings.contains("The file isn\\'t encrypted."))
        val card = read("settings/src/main/kotlin/dev/flowtype/settings/pages/LearnedWordsCard.kt")
        // Export opens the file picker only from the warning's confirm button.
        assertEquals(1, Regex("""export\.launch\(""").findAll(card).count())
        assertTrue(card.contains("Ask.EXPORT -> export.launch("))
        assertTrue(read("settings/src/main/kotlin/dev/flowtype/settings/pages/PrivacyPage.kt").contains("LearnedWordsCard()"))
    }

    @Test
    fun everyLicenceHasItsText() {
        for (licence in LICENCES) {
            if (licence.text == null) {
                val asset = licence.asset
                assertNotNull("${licence.name} has a text", asset)
                // LiteRT's notices are copied out of its packages when :voice is built.
                if (asset!!.endsWith("-notices.txt")) {
                    assertTrue(asset, read("voice/build.gradle.kts").contains(asset.removePrefix("licences/")))
                    continue
                }
                val file = listOf("settings", "ime").map { File(root, "$it/src/main/assets/$asset") }.firstOrNull { it.isFile }
                assertNotNull("${licence.name}: $asset is bundled", file)
            }
        }
    }

    @Test
    fun everyBundledFontIsListed() {
        val fonts = File(root, "ime/src/main/assets/fonts").list()!!.filter { it.endsWith("-OFL.txt") }.sorted()
        val listed = LICENCES.mapNotNull { it.asset }.filter { it.startsWith("fonts/") }.map { it.removePrefix("fonts/") }.sorted()
        assertEquals(fonts, listed)
    }

    /** The models' makers are credited here and in THIRD_PARTY.md, and all come from where we say. */
    @Test
    fun voiceModelsAreCreditedAndTheirSourceIsNamed() {
        // The speech detector ships inside the app rather than in the model list.
        assertTrue(File(root, "voice/src/main/assets/voice/silero_vad_v5.bin").isFile)
        assertTrue(LICENCES.any { it.name == "Silero VAD" })
        assertTrue(read("THIRD_PARTY.md").contains("Silero VAD"))
        val list = read("models/src/main/assets/models/manifest.json")
        val names = Regex(""""name": *"([^"]+)"""").findAll(list).map { it.groupValues[1] }.toList()
        assertTrue(names.size >= 3)
        for (name in names) {
            assertTrue(name, LICENCES.any { it.name == name })
            assertTrue("$name is in THIRD_PARTY.md", read("THIRD_PARTY.md").contains(name.substringBefore(" ")))
        }
        for (attribution in Regex(""""attribution": *"([^"]+)"""").findAll(list)) {
            assertTrue(LICENCES.any { it.notice.startsWith(attribution.groupValues[1]) })
        }
        val hosts = Regex(""""url": *"https://([^/]+)/""").findAll(list).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("huggingface.co"), hosts)
        for (name in listOf("privacy_offline_3", "voice_about_1")) {
            val text = strings.substringAfter("<string name=\"$name\">").substringBefore("</string>")
            assertTrue(name, text.contains("The files come from Hugging Face") && text.contains("your internet address"))
        }
    }

    @Test
    fun shippedDictionarySourcesAreListed() {
        val names = LICENCES.joinToString { it.name }
        for (source in listOf("LatinIME", "Leipzig", "Dirty, Naughty")) {
            assertTrue(source, names.contains(source))
            assertTrue("$source is in THIRD_PARTY.md", read("THIRD_PARTY.md").contains(source))
        }
        // Its data is share-alike, so the dictionary is built without it (docs/DECISIONS.md, 2026-12-24).
        assertFalse(names.contains("wordfreq"))
        assertFalse(read("tools/dict/build_dicts.py").contains("wordfreq"))
    }

    /** The Translator section on the translating itself (Phase 8 task 5). */
    @Test
    fun translatorClaimsHold() {
        assertTrue(read("settings/src/main/kotlin/dev/flowtype/settings/pages/PrivacyPage.kt").contains("R.string.privacy_translator_1"))
        val ime = read("third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java")
        val client = read("voice-client/src/main/kotlin/dev/flowtype/voice/client/TranslatorClient.kt")
        fun method(text: String, name: String) = text.substringAfter(name).substringBefore("\n    }")

        // "If you turn on": off by default, on the page as in the keyboard.
        assertTrue(ime.replace(Regex("\\s+"), " ").contains("getBoolean( dev.flowtype.ime.TranslatorBar.PREF, false)"))
        assertTrue(read("settings/src/main/kotlin/dev/flowtype/settings/pages/TypingPages.kt").contains("rememberBooleanPref(dev.flowtype.ime.TranslatorBar.PREF, false)"))

        // "It gets only the text in the translator's own box": this and the languages are all that goes
        // to the voice process. Sending anything new has to be described on the page first.
        val sent = Regex("""put\w+\(VoiceProtocol\.(\w+)""").findAll(client).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("KEY_TEXT", "KEY_FROM", "KEY_TO"), sent)
        assertEquals("one place asks for translations", listOf("LatinIME.java"),
            sources("app/src/main", "ime/src/main", "settings/src/main", "models/src/main", "third_party/latinime/java/src")
                .filter { it.second.contains("TranslatorClient(") }.map { File(it.first).name })
        assertEquals(1, Regex("""mTranslations\.onText\(""").findAll(ime).count())
        assertTrue(ime.contains("mTranslations.onText(box.text())"))

        // "Kept in memory only, never in a file or in logs": also none by the library that runs the model.
        assertTrue(read("voice/src/main/kotlin/dev/flowtype/voice/LiteRtLm.kt").contains("setNativeMinLogSeverity(LogSeverity.INFINITY)"))
        for (path in listOf("ime/src/main/java/dev/flowtype/ime/TranslatorBox.java", "ime/src/main/java/dev/flowtype/ime/TranslatorBar.java",
            "ime/src/main/java/dev/flowtype/ime/TranslatorRequests.java", "voice/src/main/kotlin/dev/flowtype/voice/Translator.kt",
            "voice/src/main/kotlin/dev/flowtype/voice/TranslationGuard.kt", "voice-client/src/main/kotlin/dev/flowtype/voice/client/TranslatorClient.kt"))
            for (bad in listOf("Log.", "System.out", "System.err", "println", "File", "SharedPreferences", "printStackTrace"))
                assertFalse("$path has $bad", read(path).contains(bad))

        // "Forgotten when the translator closes, or seconds after the keyboard does."
        val forget = method(ime, "private void forgetTranslator() {")
        for (part in listOf("mTranslatorBox = null;", "mTranslations.close();", "mTranslatorBar.close();")) assertTrue(part, forget.contains(part))
        assertTrue(method(ime, "private void closeTranslator() {").contains("forgetTranslator();"))
        assertTrue(ime.contains("TRANSLATOR_FOLD_MS = 10_000;"))
        assertTrue(method(ime, "private void setTranslatorWaiting() {").contains("postDelayed(mForgetTranslator, TRANSLATOR_FOLD_MS)"))
        assertTrue(method(read("ime/src/main/java/dev/flowtype/ime/TranslatorBar.java"), "public void close() {").contains("mToSay = \"\";"))

        // "Only the two languages are remembered."
        val languages = read("ime/src/main/java/dev/flowtype/ime/TranslatorLanguages.java")
        // "And words you type there in English": other languages teach it nothing.
        val box = method(read("ime/src/main/java/dev/flowtype/ime/TranslatorBar.java"), "public static EditorInfo boxInfo(")
        assertTrue(box.contains("if (!english ||") && box.contains("info.imeOptions |= EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;"))
        assertEquals(listOf("PREF_FROM", "PREF_TO"), Regex("""put\w+\((\w+)""").findAll(languages).map { it.groupValues[1] }.toList())
    }

    /** The Translator section's part on the speakers (Phase 8 task 4). */
    @Test
    fun speakerClaimsHold() {
        assertTrue(read("settings/src/main/kotlin/dev/flowtype/settings/pages/PrivacyPage.kt").contains("R.string.privacy_translator_2"))
        assertFalse("a new paragraph needs a check here", strings.contains("privacy_translator_3"))
        val shipped = sources("app/src/main", "ime/src/main", "settings/src/main", "voice/src/main", "voice-client/src/main", "models/src/main", "third_party/latinime/java/src")
        // "Only when you tap one": one class talks to that app, and one place gives it a text.
        assertEquals(listOf("PhoneSpeech.java"), shipped.filter { it.second.contains("new TextToSpeech(") }.map { File(it.first).name })
        assertEquals(1, shipped.sumOf { Regex("""mSpeech\.(speak|synthesizeToFile)\(""").findAll(it.second).count() })
        val speaker = read("ime/src/main/java/dev/flowtype/ime/TranslatorSpeaker.java")
        assertEquals(1, Regex("""mEngine\.speak\(""").findAll(speaker).count())
        assertTrue(speaker.substringBefore("mEngine.speak(").substringAfterLast("public void ").startsWith("toggle("))
        val ime = read("third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java")
        assertEquals(1, Regex("""mSpeaker\.toggle\(""").findAll(ime).count())
        assertTrue(ime.substringBefore("mSpeaker.toggle(").substringAfterLast("public void ").startsWith("onSpeak("))
        // "Only uses voices that are on the phone, and tells the app not to go online": checked right before reading.
        val phone = read("ime/src/main/java/dev/flowtype/ime/PhoneSpeech.java")
        val start = phone.substringBefore("mSpeech.speak(").substringAfterLast("private boolean start(")
        assertTrue(start.contains("if (voice == null || voice.isNetworkConnectionRequired() || !isInstalled(voice)"))
        assertTrue(start.contains("""offline.putString(TextToSpeech.Engine.KEY_FEATURE_EMBEDDED_SYNTHESIS, "true");"""))
        assertTrue(phone.contains("mSpeech.speak(pieces.get(i), queue, offline,"))
        for ((name, text) in listOf("speaker" to speaker, "phone" to phone))
            for (bad in listOf("Log.", "System.out", "System.err", "File", "SharedPreferences", "printStackTrace"))
                assertFalse("$name has $bad", text.contains(bad))
    }
}
