plugins {
    application
}

// AOSP's dicttool, for building keyboard dictionaries on a computer (docs/DICTIONARY.md).
// The file list follows upstream's dicttool_deps in LatinIME's Android.bp. Not part of the app.
val latinime = rootProject.file("third_party/latinime")

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

// Upstream compiles these exact files together; Gradle's per-source-set filters would apply to
// every folder, so the selection is copied into one folder first.
val gatherSources = tasks.register<Sync>("gatherSources") {
    into(layout.buildDirectory.dir("dicttool-src"))
    from(latinime.resolve("tools/dicttool/src"))
    from(latinime.resolve("tools/dicttool/compat"))
    from(latinime.resolve("tools/dicttool/tests"))
    from(latinime.resolve("common/src"))
    from(latinime.resolve("tests/src")) {
        include("com/android/inputmethod/latin/makedict/**", "com/android/inputmethod/latin/utils/ByteArrayDictBuffer.java")
    }
    from(latinime.resolve("java/src")) {
        include(
            "com/android/inputmethod/latin/makedict/**",
            "com/android/inputmethod/latin/BinaryDictionary.java",
            "com/android/inputmethod/latin/DicTraverseSession.java",
            "com/android/inputmethod/latin/Dictionary.java",
            "com/android/inputmethod/latin/NgramContext.java",
            "com/android/inputmethod/latin/SuggestedWords.java",
            "com/android/inputmethod/latin/settings/SettingsValuesForSuggestion.java",
            "com/android/inputmethod/latin/utils/BinaryDictionaryUtils.java",
            "com/android/inputmethod/latin/utils/CombinedFormatUtils.java",
            "com/android/inputmethod/latin/utils/JniUtils.java",
            "com/android/inputmethod/latin/define/DebugFlags.java",
            "com/android/inputmethod/latin/define/DecoderSpecificConstants.java",
        )
    }
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

sourceSets {
    main {
        java.setSrcDirs(listOf(gatherSources))
    }
}

dependencies {
    implementation(libs.jsr305)
    implementation(libs.junit)
}

application {
    mainClass.set("com.android.inputmethod.latin.dicttool.Dicttool")
}
