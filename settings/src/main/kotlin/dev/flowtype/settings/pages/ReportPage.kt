package dev.flowtype.settings.pages

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.flowtype.settings.R
import dev.flowtype.settings.ui.CardDescription
import dev.flowtype.settings.ui.CardTitle
import dev.flowtype.settings.ui.FlowButton
import dev.flowtype.settings.ui.SettingsCard
import dev.flowtype.settings.ui.SettingsPage

/**
 * Report a Problem: opens GitHub's new-issue page in the browser, with the version and phone
 * filled in and shown here first. Futhok itself sends nothing.
 */
@Composable
fun ReportPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val details = Report.details(versionLine(context), Build.VERSION.RELEASE.orEmpty(), Build.MANUFACTURER.orEmpty(), Build.MODEL.orEmpty())
    val issues = stringResource(R.string.report_issues_url)
    var failed by rememberSaveable { mutableStateOf(false) }
    SettingsPage(stringResource(R.string.home_report), onBack) {
        item {
            SettingsCard {
                CardDescription(stringResource(R.string.report_intro))
                Spacer(Modifier.height(16.dp))
                FlowButton(stringResource(R.string.report_open), {
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Report.address(issues, details))))
                    } catch (e: ActivityNotFoundException) {
                        failed = true
                    }
                })
                if (failed) {
                    Spacer(Modifier.height(12.dp))
                    CardDescription(stringResource(R.string.report_no_browser, issues))
                }
            }
        }
        item {
            SettingsCard {
                CardTitle(stringResource(R.string.report_filled_title))
                Spacer(Modifier.height(8.dp))
                CardDescription(details)
                Spacer(Modifier.height(8.dp))
                CardDescription(stringResource(R.string.report_filled))
                Spacer(Modifier.height(8.dp))
                CardDescription(stringResource(R.string.report_private))
            }
        }
    }
}
