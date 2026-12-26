package dev.flowtype.settings

import com.android.inputmethod.latin.utils.FragmentUtils
import dev.flowtype.ime.FlowSettings
import dev.flowtype.models.ModelDownloads
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowSettingsTest {
    private val activity = FlowSettingsActivity::class.java.name

    @Test
    fun everyEntryPointOpensFlowTypesSettings() {
        assertEquals("the keyboard's settings key and setup wizard", activity, FlowSettings.ACTIVITY)
        assertEquals("the download notification", activity, ModelDownloads.SETTINGS_CLASS)
        // The keyboard's mic key opens the Voice models page, and asks whether a speech model works.
        assertEquals(ModelDownloads.EXTRA_OPEN_PAGE, dev.flowtype.ime.Dictation.EXTRA_OPEN_VOICE_PAGE)
        assertEquals(dev.flowtype.models.SpeechReadiness::class.java.name, dev.flowtype.ime.Dictation.READINESS_CLASS)
        assertEquals(dev.flowtype.models.CleanupReadiness::class.java.name, dev.flowtype.ime.Dictation.CLEANUP_READINESS_CLASS)
        assertEquals(dev.flowtype.models.LanguageReadiness::class.java.name, dev.flowtype.ime.Dictation.LANGUAGE_READINESS_CLASS)
        val method = File("../third_party/latinime/java/res/xml/method.xml").readText()
        assertTrue("the system's keyboard list", method.contains("android:settingsActivity=\"$activity\""))
        val app = File("../app/src/main/AndroidManifest.xml").readText()
        val launcher = Regex("""<activity\s+android:name="([^"]+)"[^>]*>\s*<intent-filter>\s*<action android:name="android.intent.action.MAIN" />\s*<category android:name="android.intent.category.LAUNCHER" />""")
        assertEquals("the app icon", activity, launcher.find(app)?.groupValues?.get(1))
    }

    @Test
    fun oldScreensAreAllowedByTheOldActivity() {
        OldScreen.entries.forEach { assertTrue(it.name, FragmentUtils.isValidFragment(it.fragment)) }
    }
}
