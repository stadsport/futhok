package dev.flowtype.settings

import dev.flowtype.ime.Dictation
import dev.flowtype.ime.FlowSettings
import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.flowtype.models.ModelDownloads
import dev.flowtype.settings.pages.AppearancePage
import dev.flowtype.settings.pages.SoundPage
import dev.flowtype.settings.pages.TunePage
import dev.flowtype.settings.pages.TypingPage
import dev.flowtype.settings.pages.HomePage
import dev.flowtype.settings.pages.LicenceTextPage
import dev.flowtype.settings.pages.LicencesPage
import dev.flowtype.settings.pages.PREF_SETUP_BEGUN
import dev.flowtype.settings.pages.PREF_SETUP_FINISHED
import dev.flowtype.settings.pages.PrivacyPage
import dev.flowtype.settings.pages.ReportPage
import dev.flowtype.settings.pages.SetupPage
import dev.flowtype.settings.pages.SetupReturn
import dev.flowtype.settings.pages.SetupState
import dev.flowtype.settings.pages.SetupSteps
import dev.flowtype.settings.pages.setupState
import dev.flowtype.settings.pages.VocabularyPage
import dev.flowtype.settings.pages.VoicePage
import dev.flowtype.settings.ui.FlowTheme
import dev.flowtype.settings.ui.LocalSearchTarget
import dev.flowtype.settings.ui.SearchTarget

/** The settings pages, in the order the Home page links them. */
enum class Page { HOME, SETUP, APPEARANCE, TYPING, TUNE, SOUND, VOICE, VOCABULARY, PRIVACY, LICENCES, LICENCE_TEXT, REPORT }

/**
 * FlowType's settings (Compose, Material Flow). Pages that are not rebuilt yet open upstream
 * LatinIME's screens ([OldScreens]).
 */
class FlowSettingsActivity : ComponentActivity() {
    /** Counts resumes, so pages re-read state the system owns, such as whether FlowType is on. */
    private val resumes = mutableIntStateOf(0)

    /** Counts taps on the download notification, which opens the Voice models page. */
    private val voiceRequests = mutableIntStateOf(0)

    /** Counts taps on the mic key without the permission, which ask for the microphone here. */
    private val micRequests = mutableIntStateOf(0)
    private val reportRequests = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) readRequest(intent)
        for (setting in listOf(Settings.Secure.ENABLED_INPUT_METHODS, Settings.Secure.DEFAULT_INPUT_METHOD)) {
            contentResolver.registerContentObserver(Settings.Secure.getUriFor(setting), false, keyboards)
        }
        setContent {
            FlowTheme { SettingsNavigation(resumes.intValue, voiceRequests.intValue, micRequests.intValue, reportRequests.intValue) }
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    /** Sees Futhok being turned on or chosen while the settings are on screen. */
    private val keyboards = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean) {
            resumes.intValue++
        }
    }

    /**
     * Comes back from Android's keyboard list by itself once Futhok is on there: the next step is
     * here. It looks, because Android tells an app in the background only ten seconds later.
     */
    private val comeBack = object : Runnable {
        override fun run() {
            if (!SetupReturn.wanted) return
            if (SystemClock.elapsedRealtime() > SetupReturn.until) {
                SetupReturn.wanted = false
            } else if (setupState(this@FlowSettingsActivity) == SetupState.NOT_ENABLED) {
                handler.postDelayed(this, SetupReturn.LOOK_MS)
            } else {
                SetupReturn.wanted = false
                startActivity(
                    Intent(this@FlowSettingsActivity, FlowSettingsActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            }
        }
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(comeBack)
        if (SetupReturn.wanted) handler.postDelayed(comeBack, SetupReturn.LOOK_MS)
    }

    override fun onDestroy() {
        handler.removeCallbacks(comeBack)
        contentResolver.unregisterContentObserver(keyboards)
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readRequest(intent)
    }

    private fun readRequest(intent: Intent) {
        if (intent.getBooleanExtra(ModelDownloads.EXTRA_OPEN_PAGE, false)) voiceRequests.intValue++
        if (intent.getBooleanExtra(Dictation.EXTRA_ASK_MICROPHONE, false)) micRequests.intValue++
        if (intent.getBooleanExtra(FlowSettings.EXTRA_REPORT, false)) reportRequests.intValue++
    }

    override fun onResume() {
        super.onResume()
        SetupReturn.wanted = false
        resumes.intValue++
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The keyboard picker is a dialog over this window: re-check when it closes.
        if (hasFocus) resumes.intValue++
    }
}

@Composable
private fun SettingsNavigation(resumes: Int, voiceRequests: Int, micRequests: Int, reportRequests: Int) {
    val context = LocalContext.current
    var page by rememberSaveable {
        val prefs = keyboardPrefs(context)
        val setup = SetupSteps.opensFirst(
            prefs.getBoolean(PREF_SETUP_BEGUN, false),
            prefs.getBoolean(PREF_SETUP_FINISHED, false),
            setupState(context),
        )
        mutableIntStateOf((if (setup) Page.SETUP else Page.HOME).ordinal)
    }
    // Each request opens the page once, also after the activity is made again.
    var opened by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(voiceRequests) {
        if (voiceRequests > opened) page = Page.VOICE.ordinal
        opened = voiceRequests
    }
    var reported by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(reportRequests) {
        if (reportRequests > reported) page = Page.REPORT.ordinal
        reported = reportRequests
    }
    // What the search on Home leads to, until another page opens.
    var target by remember { mutableStateOf<SearchTarget?>(null) }
    // The translator's card on Typing opens Voice Dictation, which then goes back there.
    var voiceFromTyping by rememberSaveable { mutableStateOf(false) }
    var licence by rememberSaveable { mutableIntStateOf(0) }
    val current = Page.entries[page]
    // Keeps each page's saved state (its scroll position) while another page is open, so going
    // back returns to where you were.
    val saved = rememberSaveableStateHolder()
    // A licence's text goes back to the list, the vocabulary to Voice Dictation and the tune-up to
    // Typing; every other page goes back to Home. Pages you
    // leave start from the top next time; the page you return to keeps its place.
    val back = {
        saved.removeState(current.name)
        target = null
        page = when (current) {
            Page.LICENCE_TEXT -> Page.LICENCES
            Page.VOCABULARY -> Page.VOICE
            Page.TUNE -> Page.TYPING
            Page.VOICE -> if (voiceFromTyping) Page.TYPING else Page.HOME
            else -> Page.HOME
        }.ordinal
        if (current == Page.VOICE) voiceFromTyping = false
    }
    BackHandler(enabled = current != Page.HOME, onBack = back)
    CompositionLocalProvider(LocalSearchTarget provides target.takeIf { current != Page.HOME }) {
    saved.SaveableStateProvider(current.name) {
        when (current) {
            Page.HOME -> HomePage(resumes, onOpen = { page = it.ordinal }, onFind = { found, title ->
                target = SearchTarget(title)
                page = found.ordinal
            })
            Page.SETUP -> SetupPage(resumes, onBack = back)
            Page.APPEARANCE -> AppearancePage(resumes, onBack = back)
            Page.TYPING -> TypingPage(onBack = back, onTune = { target = null; page = Page.TUNE.ordinal }, onVoice = {
                target = null
                voiceFromTyping = true
                page = Page.VOICE.ordinal
            })
            Page.TUNE -> TunePage(resumes, onBack = back)
            Page.SOUND -> SoundPage(onBack = back)
            Page.VOICE -> VoicePage(micRequests, onBack = back, onVocabulary = { target = null; page = Page.VOCABULARY.ordinal })
            Page.VOCABULARY -> VocabularyPage(onBack = back)
            Page.PRIVACY -> PrivacyPage(onBack = back)
            Page.LICENCES -> LicencesPage(onBack = back, onOpen = {
                licence = it
                page = Page.LICENCE_TEXT.ordinal
            })
            Page.LICENCE_TEXT -> LicenceTextPage(licence, onBack = back)
            Page.REPORT -> ReportPage(onBack = back)
        }
    }
    }
}
