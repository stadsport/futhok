plugins {
    alias(libs.plugins.android.application)
}

// Development tool: measures speech-to-text and cleanup models on a phone.
// Driven by tools/bench/bench.py; see docs/BENCHMARKS.md.
android {
    namespace = "dev.flowtype.bench"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "dev.flowtype.bench"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 1
        versionName = "0.0.1"
        ndk { abiFilters += "arm64-v8a" }
    }

    packaging {
        jniLibs {
            // The NPU runtime loads Qualcomm's libraries from files on disk.
            useLegacyPackaging = true
            // SM8750 has a Hexagon V79 NPU, and our NPU models are compiled ahead of time, so the
            // other generations and the on-device compiler (libQnnHtpPrepare, 92 MB) are left out.
            excludes += listOf(
                "**/libQnnDsp*.so", "**/libQnnGpu.so", "**/libQnnHtpPrepare.so",
                "**/libQnnHtpV6*.so", "**/libQnnHtpV7[0-5]*.so", "**/libQnnHtpV8*.so",
            )
        }
    }

    sourceSets {
        getByName("main") {
            // Prompts for your own test recordings.
            assets.directories += rootProject.file("eval/stt/assets").path
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// litert-ynnpack is a drop-in build of litert (same classes, YNNPACK CPU kernels) that LiteRT-LM
// requires; the two cannot both be on the classpath.
configurations.configureEach {
    exclude(group = "com.google.ai.edge.litert", module = "litert")
}

dependencies {
    // The engines the app ships.
    // Without :models: the benchmark brings its own files and must have no network code.
    implementation(project(":voice")) { exclude(module = "models") }
    // Vendor NPU libraries: development only here; in the app they belong to the "full" flavor.
    implementation(libs.litert.npu.qualcomm)
    implementation(libs.qnn.runtime)
    testImplementation(libs.junit)
}
