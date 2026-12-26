plugins {
    alias(libs.plugins.android.library)
}

// How the keyboard talks to the voice session in ":voice": the messages and a client. It loads no
// models and has no other dependencies, so the keyboard can use it without carrying the voice engine.
android {
    namespace = "dev.flowtype.voice.client"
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
}
