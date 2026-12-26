package dev.flowtype.guardrails

/**
 * Libraries FlowType never ships (CLAUDE.md: no Firebase, Play services ML Kit/AICore,
 * analytics or crash-reporting SDKs). A group matches itself and its subgroups.
 */
object DenyList {
    val groups: Map<String, String> = linkedMapOf(
        "com.google.firebase" to "Firebase",
        "com.google.android.gms" to "Google Play services (including ML Kit and analytics)",
        "com.google.android.datatransport" to "Firebase and Play services telemetry",
        "com.google.mlkit" to "ML Kit",
        "com.google.ai.edge.aicore" to "AICore",
        "com.crashlytics.sdk.android" to "Crashlytics",
        "io.fabric.sdk.android" to "Fabric",
        "io.sentry" to "Sentry",
        "com.bugsnag" to "Bugsnag",
        "ch.acra" to "ACRA crash reporting",
        "com.instabug.library" to "Instabug",
        "io.embrace" to "Embrace",
        "com.newrelic.agent.android" to "New Relic",
        "com.datadoghq" to "Datadog",
        "com.microsoft.appcenter" to "App Center",
        "com.amplitude" to "Amplitude",
        "com.mixpanel.android" to "Mixpanel",
        "com.segment.analytics.android" to "Segment",
        "com.segment.analytics.kotlin" to "Segment",
        "com.flurry.android" to "Flurry",
        "com.appsflyer" to "AppsFlyer",
        "com.adjust.sdk" to "Adjust",
        "com.facebook.android" to "Facebook SDK",
        "com.onesignal" to "OneSignal",
        "io.branch.sdk.android" to "Branch",
        "com.posthog" to "PostHog",
        "com.heapanalytics.android" to "Heap",
        "com.uxcam" to "UXCam",
        "com.smartlook.recording" to "Smartlook",
        "com.yandex.android" to "AppMetrica",
        "io.opentelemetry.android" to "OpenTelemetry",
    )

    /** Why "group:name" is denied, or null when it is allowed. */
    fun reason(group: String, name: String): String? {
        for ((denied, why) in groups) {
            if (group == denied || group.startsWith("$denied.")) return "$why ($group:$name)"
        }
        return null
    }
}
