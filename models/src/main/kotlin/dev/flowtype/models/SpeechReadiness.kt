package dev.flowtype.models

import android.content.Context
import java.util.function.BiPredicate
import java.util.function.Predicate

/**
 * For the keyboard, which loads it by name (dev.flowtype.ime.Dictation.READINESS_CLASS): whether a
 * speech model is installed and passed its self-test on this phone. Reads two small files.
 */
class SpeechReadiness : Predicate<Context> {
    override fun test(context: Context): Boolean = try {
        val store = ModelStore(context.applicationContext)
        ready(store.installation, store.tests)
    } catch (e: Exception) {
        false
    }

    internal companion object {
        fun ready(installation: Installation, tests: SelfTests, role: String = "speech"): Boolean =
            installation.current()?.let { tests.record.working(it, role) } != null
    }
}

/**
 * The same for the model that cleans up dictated text (dev.flowtype.ime.Dictation.CLEANUP_READINESS_CLASS).
 * Without one, as in the Lite bundle, dictation goes in as it was said, without waiting.
 */
class CleanupReadiness : Predicate<Context> {
    override fun test(context: Context): Boolean = try {
        val store = ModelStore(context.applicationContext)
        SpeechReadiness.ready(store.installation, store.tests, "cleanup")
    } catch (e: Exception) {
        false
    }
}

/**
 * The same for a language with a model of its own, by its tag, such as "zh"
 * (dev.flowtype.ime.Dictation.LANGUAGE_READINESS_CLASS).
 */
class LanguageReadiness : BiPredicate<Context, String> {
    override fun test(context: Context, language: String): Boolean = try {
        val store = ModelStore(context.applicationContext)
        SpeechReadiness.ready(store.installation, store.tests, InstalledModel.speechFor(language))
    } catch (e: Exception) {
        false
    }
}
