plugins {
    alias(libs.plugins.android.library)
}

val upstream = rootProject.file("third_party/latinime")

android {
    // Upstream code imports com.android.inputmethod.latin.R, so the namespace must match.
    namespace = "com.android.inputmethod.latin"
    compileSdk = libs.versions.compileSdk.get().toInt()
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        externalNativeBuild {
            cmake {
                arguments += "-DANDROID_STL=c++_static"
            }
        }
    }

    sourceSets {
        getByName("main") {
            java.directories += listOf(upstream.resolve("java/src").path, upstream.resolve("common/src").path)
            res.directories += upstream.resolve("java/res").path
        }
        // Material Flow overlay (docs/STYLE.md). Build-type source sets outrank main, so these
        // resources replace upstream ones of the same name instead of clashing with them.
        listOf("debug", "release").forEach { getByName(it).res.directories += "src/materialflow/res" }
        // FlowType's English dictionary (docs/DICTIONARY.md), replacing upstream's main_en.dict.
        listOf("debug", "release").forEach { getByName(it).res.directories += "src/dictionary/res" }
        // FlowType keyboard layouts that override upstream's (docs/phases/phase-1.md, task 6).
        listOf("debug", "release").forEach { getByName(it).res.directories += "src/flowlayout/res" }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        // Upstream LatinIME's own lint findings are recorded here, so that new ones, such as
        // LogsTypedText, fail the build.
        baseline = file("lint-baseline.xml")
        // Upstream's partial translations; FlowType is English-only for now.
        disable += listOf("MissingTranslation", "MissingDefaultResource", "StringFormatMatches", "ExtraTranslation")
    }
}

dependencies {
    implementation(project(":voice-client"))
    implementation(libs.androidx.core)
    implementation(libs.androidx.annotation)
    implementation(libs.androidx.customview)
    compileOnly(libs.jsr305)
    testImplementation(libs.junit)
}

guardrails {
    // The vendored LatinIME sources are this module's code too.
    extraSources.from(rootProject.file("third_party/latinime"))
}

// SplitLayoutTest reads the layout XML directly, so changes to it must rerun the tests.
tasks.withType<Test>().configureEach {
    inputs.dir("src/flowlayout/res").withPropertyName("flowLayouts")
}
