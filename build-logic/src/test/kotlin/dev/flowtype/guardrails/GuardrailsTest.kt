package dev.flowtype.guardrails

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkScannerTest {
    private fun scan(fileName: String, text: String) = NetworkScanner.scan(fileName, fileName, text)

    @Test fun flagsJavaNetworking() {
        assertEquals(1, scan("A.java", "import java.net.HttpURLConnection;").size)
        assertEquals(1, scan("A.java", "import java.net.*;").size)
        assertEquals(1, scan("A.java", "Socket s = new java.net.Socket(host, 80);").size)
        assertEquals(1, scan("A.java", "import javax.net.ssl.SSLSocketFactory;").size)
        assertEquals(1, scan("A.java", "import android.app.DownloadManager;").size)
    }

    @Test fun flagsKotlinNetworkLibraries() {
        assertEquals(1, scan("A.kt", "import okhttp3.OkHttpClient").size)
        assertEquals(1, scan("A.kt", "import io.ktor.client.HttpClient").size)
        assertEquals(1, scan("A.kt", "import android.webkit.WebView").size)
        assertEquals(1, scan("A.kt", "val url = java.net.URL(address)").size)
        assertEquals(1, scan("A.kt", "import com.google.ai.edge.litert.ModelProvider").size)
        assertEquals(1, scan("A.kt", "BuiltinNpuAcceleratorProvider(context).downloadLibrary(callback)").size)
    }

    @Test fun flagsNativeSockets() {
        assertEquals(1, scan("a.cpp", "#include <sys/socket.h>").size)
        assertEquals(1, scan("a.c", "int fd = socket(AF_INET, SOCK_STREAM, 0);").size)
        assertEquals(1, scan("a.h", "#include \"curl/curl.h\"").size)
    }

    @Test fun flagsTheInternetPermission() {
        assertEquals(1, scan("AndroidManifest.xml",
            """<uses-permission android:name="android.permission.INTERNET" />""").size)
        assertEquals(1, scan("AndroidManifest.xml",
            "<uses-permission\n    android:name=\"android.permission.INTERNET\" />").size)
    }

    @Test fun allowsHarmlessCode() {
        assertTrue(scan("A.java", "import java.net.URI;\nimport java.net.URLEncoder;").isEmpty())
        assertTrue(scan("A.java", "// import java.net.Socket;").isEmpty())
        assertTrue(scan("A.kt", "import android.net.Uri").isEmpty())
        assertTrue(scan("a.cpp", "connectToDictionary(path);").isEmpty())
        assertTrue(scan("AndroidManifest.xml",
            """<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />""").isEmpty())
        assertTrue(scan("AndroidManifest.xml",
            """<!-- <uses-permission android:name="android.permission.INTERNET" /> -->""").isEmpty())
        assertTrue(scan("notes.md", "import java.net.Socket").isEmpty())
    }
}

class DenyListTest {
    @Test fun deniesTrackingAndCloudMl() {
        assertNotNull(DenyList.reason("com.google.firebase", "firebase-analytics"))
        assertNotNull(DenyList.reason("com.google.android.gms", "play-services-mlkit-text-recognition"))
        assertNotNull(DenyList.reason("com.google.mlkit", "language-id"))
        assertNotNull(DenyList.reason("com.google.ai.edge.aicore", "aicore"))
        assertNotNull(DenyList.reason("io.sentry", "sentry-android"))
        assertNotNull(DenyList.reason("com.crashlytics.sdk.android", "crashlytics"))
        assertNotNull(DenyList.reason("ch.acra", "acra-core"))
    }

    @Test fun matchesSubgroupsOnly() {
        assertNotNull(DenyList.reason("com.google.firebase.crashlytics", "x"))
        assertNull(DenyList.reason("com.google.firebasex", "x"))
    }

    @Test fun allowsWhatFlowTypeUses() {
        assertNull(DenyList.reason("com.google.ai.edge.litert", "litert-ynnpack"))
        assertNull(DenyList.reason("com.google.ai.edge.litertlm", "litertlm-android"))
        assertNull(DenyList.reason("androidx.core", "core"))
        assertNull(DenyList.reason("com.qualcomm.qti", "qnn-runtime"))
        assertNull(DenyList.reason("org.jetbrains.kotlin", "kotlin-stdlib"))
    }
}

class MergedManifestCheckTest {
    private val internet = """<uses-permission android:name="android.permission.INTERNET" />"""
    private val blocked = """
        <application><processes>
            <deny-permission android:name="android.permission.INTERNET" />
            <process android:process="dev.flowtype.app" />
            <process android:process=":models"><allow-permission android:name="android.permission.INTERNET" /></process>
        </processes></application>"""

    private fun manifest(body: String, pkg: String = "x") =
        """<manifest xmlns:android="http://schemas.android.com/apk/res/android"
            xmlns:tools="http://schemas.android.com/tools" package="$pkg">$body</manifest>"""

    private fun findings(
        merged: String = internet + blocked,
        app: String = "",
        libraries: Map<String, String> = mapOf(":models" to manifest(internet)),
    ) = MergedManifestCheck.findings(manifest(merged), manifest(app), libraries)

    @Test fun passesWithoutInternet() {
        assertTrue(findings(merged = """<uses-permission android:name="android.permission.VIBRATE" />""",
            libraries = emptyMap()).isEmpty())
    }

    @Test fun passesWhenOnlyModelsMayUseIt() {
        assertEquals(emptyList<String>(), findings())
    }

    @Test fun flagsLibrariesAndOtherModules() {
        val models = ":models" to manifest(internet)
        assertEquals(1, findings(libraries = mapOf(models, "com.example:lib:1.0" to manifest(internet))).size)
        assertEquals(1, findings(libraries = mapOf(models, ":ime" to manifest(internet))).size)
        val sdk23 = manifest(internet.replace("uses-permission", "uses-permission-sdk-23"))
        assertEquals(1, findings(libraries = mapOf(models, "com.example:lib:1.0" to sdk23)).size)
        assertEquals(1, findings(app = internet).size)
        assertEquals(1, findings(libraries = emptyMap()).size)
    }

    @Test fun acceptsAReviewedLibraryRemovedByName() {
        val libraries = mapOf(":models" to manifest(internet), "com.example:lib:1.0" to manifest(internet, "com.example.lib"))
        fun remove(selector: String) =
            """<uses-permission android:name="android.permission.INTERNET" tools:node="remove" tools:selector="$selector" />"""
        assertTrue(findings(app = remove("com.example.lib"), libraries = libraries).isEmpty())
        assertEquals(1, findings(app = remove("com.example.other"), libraries = libraries).size)
    }

    @Test fun flagsMissingOrWiderProcessRules() {
        assertEquals(1, findings(merged = internet).size)
        val noDeny = blocked.replace(Regex("<deny-permission[^>]*>"), "")
        assertEquals(1, findings(merged = internet + noDeny).size)
        val ime = blocked.replace("""<process android:process="dev.flowtype.app" />""",
            """<process android:process="dev.flowtype.app"><allow-permission android:name="android.permission.INTERNET" /></process>""")
        assertEquals(1, findings(merged = internet + ime).size)
    }
}
