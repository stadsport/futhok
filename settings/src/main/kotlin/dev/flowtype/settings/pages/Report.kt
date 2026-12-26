package dev.flowtype.settings.pages

import java.net.URLEncoder

/** The problem report that GitHub's new-issue page opens with. Nothing here uses the network: a browser opens the address. */
object Report {
    /** The one line about this install: "Futhok 0.2.0 (full) · Android 16 · samsung SM-F966U1". */
    fun details(version: String, android: String, maker: String, model: String): String =
        listOf(version, "Android $android", "$maker $model".trim()).joinToString(" \u00B7 ")

    /** Headings to write under, and [details] at the end. Never anything the user typed or said. */
    fun body(details: String): String = listOf(
        "**What kind of problem?** (typing, swiping, dictation, cleanup, translation, something else)",
        "**What happened?**",
        "**What did you expect?**",
        "**How to make it happen again**",
    ).joinToString("") { "$it\n\n\n" } + "---\n$details\n"

    /** [issues] is the repository's "issues/new" address. */
    fun address(issues: String, details: String): String =
        issues + "?body=" + URLEncoder.encode(body(details), "UTF-8").replace("+", "%20")
}
