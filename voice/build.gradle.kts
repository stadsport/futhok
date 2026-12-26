import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.library)
}

// Speech-to-text and dictation cleanup (docs/phases/phase-2.md). In the app it runs only in the
// ":voice" process, never in the keyboard's.
android {
    namespace = "dev.flowtype.voice"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Which models are installed, and which work.
    implementation(project(":models"))
    implementation(project(":voice-client"))
    // LiteRT-LM needs this build of LiteRT (docs/BENCHMARKS.md); whoever uses this module must
    // keep the plain "litert" off the classpath.
    implementation(libs.litert)
    implementation(libs.litert.gpu)
    implementation(libs.litertlm.android)
    testImplementation(libs.junit)
    testImplementation(libs.org.json)
}

configurations.configureEach {
    exclude(group = "com.google.ai.edge.litert", module = "litert")
}

// The tests read these files directly, so changes to them must rerun the tests.
tasks.withType<Test>().configureEach {
    inputs.dir("src/main/assets").withPropertyName("prompt")
    inputs.file("../eval/cleanup/system_prompt_v2.txt").withPropertyName("evaluatedPrompt")
    inputs.file("../app/src/main/AndroidManifest.xml").withPropertyName("appManifest")
    inputs.file("src/main/AndroidManifest.xml").withPropertyName("voiceManifest")
}

/** Copies the third-party notices out of LiteRT's own packages, so they always match what ships. */
abstract class CopyNotices : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NONE)
    abstract val packages: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    @TaskAction
    fun copy() {
        for ((prefix, name) in listOf("litert-" to "litert-notices.txt", "litertlm-" to "litertlm-notices.txt")) {
            val aar = packages.files.single { it.name.startsWith(prefix) }
            val target = output.file("licences/$name").get().asFile
            target.parentFile.mkdirs()
            ZipFile(aar).use { zip ->
                val notice = checkNotNull(zip.getEntry("THIRD_PARTY_NOTICE.txt")) { "${aar.name} has no notices" }
                zip.getInputStream(notice).use { input -> target.outputStream().use(input::copyTo) }
            }
        }
    }
}

// The LiteRT packages all carry the same notices; one of them is enough.
val noticePackages = configurations.detachedConfiguration(
    dependencies.create("${libs.litert.gpu.get()}@aar"),
    dependencies.create("${libs.litertlm.android.get()}@aar"),
)
val copyNotices = tasks.register<CopyNotices>("copyNotices") {
    packages.from(noticePackages)
}
androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(copyNotices, CopyNotices::output)
}
