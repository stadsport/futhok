package dev.flowtype.settings

import dev.flowtype.settings.pages.Report
import java.io.File
import java.net.URLDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportTest {
    private val details = Report.details("Futhok 0.2.0 (full)", "16", "samsung", "SM-F966U1")

    @Test
    fun saysWhichVersionAndPhone() {
        assertEquals("Futhok 0.2.0 (full) \u00B7 Android 16 \u00B7 samsung SM-F966U1", details)
        assertEquals("Futhok 0.2.0 (full) \u00B7 Android 16 \u00B7 Pixel", Report.details("Futhok 0.2.0 (full)", "16", "", "Pixel"))
    }

    @Test
    fun theAddressOpensANewIssueWithTheReportInIt() {
        val address = Report.address("https://github.com/someone/futhok/issues/new", details)
        assertTrue(address.startsWith("https://github.com/someone/futhok/issues/new?body="))
        val query = address.substringAfter("?body=")
        assertFalse("nothing a browser could cut it at", query.contains(Regex("[ &#+\n]")))
        assertEquals(Report.body(details), URLDecoder.decode(query, "UTF-8"))
        assertTrue(Report.body(details).endsWith("---\n$details\n"))
        assertTrue(Report.body(details).contains("translation"))
    }

    @Test
    fun thePageSendsNothingItself() {
        val page = File("src/main/kotlin/dev/flowtype/settings/pages/ReportPage.kt").readText()
        // A browser opens the address. No text of the user's is put into it.
        assertTrue(page.contains("Intent.ACTION_VIEW"))
        assertFalse(Regex("URLConnection|Socket|okhttp|getSharedPreferences|keyboardPrefs").containsMatchIn(page))
        assertTrue(File("src/main/res/values/strings.xml").readText().contains("name=\"report_issues_url\" translatable=\"false\">https://github.com/"))
    }

    @Test
    fun thePrivacyPageNamesAContactAndThePublicPolicy() {
        // Google Play: the policy in the app, with a contact, and the same page it has in Play Console.
        val strings = File("src/main/res/values/strings.xml").readText()
        assertTrue(Regex("""name="privacy_contact" translatable="false">[^<@ ]+@[^<@ ]+\.[a-z]+<""").containsMatchIn(strings))
        assertTrue(strings.contains("name=\"privacy_policy_url\" translatable=\"false\">https://github.com/stadsport/futhok/blob/main/PRIVACY.md<"))
        val page = File("src/main/kotlin/dev/flowtype/settings/pages/PrivacyPage.kt").readText()
        assertTrue(page.contains("R.string.privacy_contact") && page.contains("R.string.privacy_policy_url"))
        assertTrue(File("../PRIVACY.md").readText().contains("contact@"))
    }
}
