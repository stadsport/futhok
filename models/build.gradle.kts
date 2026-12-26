plugins {
    alias(libs.plugins.android.library)
}

// The voice models: manifest, downloads, checks and storage (docs/phases/phase-2.md). The only
// module that may contain network code (docs/GUARDRAILS.md).
android {
    namespace = "dev.flowtype.models"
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
    testImplementation(libs.junit)
    // Android has org.json built in; unit tests on the computer need a copy.
    testImplementation(libs.org.json)
}

// The tests read these files directly, so changes to them must rerun the tests.
tasks.withType<Test>().configureEach {
    inputs.file("src/main/AndroidManifest.xml").withPropertyName("modelsManifest")
    inputs.file("../app/src/main/AndroidManifest.xml").withPropertyName("appManifest")
    inputs.dir("src/main/assets").withPropertyName("shippedManifest")
}
