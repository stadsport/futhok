plugins {
    // AGP 9 compiles Kotlin itself, so there is no separate Kotlin plugin.
    alias(libs.plugins.android.application)
}

android {
    namespace = "dev.flowtype.app"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "dev.flowtype.app"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        // Raise the code for every release that goes out (docs/RELEASES.md).
        versionCode = 8
        versionName = "0.2.4"
        // arm64 only, like the keyboard's native engine. Without this, a library's other ABIs
        // (Compose's graphics-path) make x86_64 devices install the app as x86_64, where the
        // keyboard's arm64 engine can't load.
        ndk { abiFilters += "arm64-v8a" }
    }

    flavorDimensions += "distribution"
    productFlavors {
        // Includes vendor NPU libraries.
        create("full") {
            dimension = "distribution"
        }
        // F-Droid build: GPU and CPU only.
        create("foss") {
            dimension = "distribution"
            applicationIdSuffix = ".foss"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
    }

    // -Pflowtype.modelsTest=FOLDER: a separate debug app, with its own ID, that takes its model list
    // from tools/models/test_server.py instead of the owner's (docs/MODELS.md). Never the real app.
    providers.gradleProperty("flowtype.modelsTest").orNull?.let { folder ->
        buildTypes.getByName("debug").applicationIdSuffix = ".modelstest"
        sourceSets.getByName("debug") {
            assets.directories += "$folder/assets"
            res.directories += "$folder/res"
        }
    }

    // For Google Play. Play would otherwise install only the phone's own languages and download the
    // others when needed; Futhok must not need the internet for that.
    bundle {
        language { enableSplit = false }
    }

    androidResources {
        // The keyboard's dictionaries are memory-mapped, so they must be stored uncompressed.
        noCompress += "dict"
    }
}

dependencies {
    implementation(project(":ime"))
    implementation(project(":settings"))
    implementation(project(":models"))
    implementation(project(":voice"))
    implementation(project(":voice-client"))
}

// LiteRT-LM needs the litert-ynnpack build of LiteRT; the plain one has the same classes.
configurations.configureEach {
    exclude(group = "com.google.ai.edge.litert", module = "litert")
}
