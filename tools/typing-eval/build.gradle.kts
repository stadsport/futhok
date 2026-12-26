plugins {
    application
}

// Measures typing quality with LatinIME's own suggestion engine on this computer
// (docs/TYPING_EVAL.md). Not part of the app. Uses dicttool's selection of LatinIME sources,
// with a real keyboard geometry in place of dicttool's ProximityInfo stub, plus the upstream
// classes that rank suggestions and decide on autocorrection.
val latinime = rootProject.file("third_party/latinime")
val dicttoolSources = project(":dicttool").tasks.named<Sync>("gatherSources")

val gatherSources = tasks.register<Sync>("gatherSources") {
    into(layout.buildDirectory.dir("latinime-src"))
    from(dicttoolSources) {
        exclude("com/android/inputmethod/keyboard/ProximityInfo.java")
    }
    from(latinime.resolve("java/src")) {
        include(
            "com/android/inputmethod/latin/utils/SuggestionResults.java",
            "com/android/inputmethod/latin/utils/AutoCorrectionUtils.java",
            "com/android/inputmethod/latin/define/ProductionFlags.java",
        )
    }
    from(rootProject.file("ime/src/main/java")) { include("dev/flowtype/ime/Apostrophes.java", "dev/flowtype/ime/TiltMath.java", "dev/flowtype/ime/TapFit.java", "dev/flowtype/ime/RealWords.java", "dev/flowtype/ime/SpaceSlips.java", "dev/flowtype/ime/AccentTwins.java") }
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

sourceSets {
    main {
        java.srcDir(gatherSources)
        resources.srcDir(rootProject.file("ime/src/main/resources"))
    }
}

dependencies {
    implementation(libs.jsr305)
    implementation(libs.junit) // dicttool's sources include JUnit-based tests
    testImplementation(libs.junit)
}

// The native engine for this computer, rebuilt whenever its sources change.
val hostJni = tasks.register<Exec>("hostJni") {
    val output = layout.buildDirectory.file("host-jni/libjni_latinime.so")
    inputs.dir(latinime.resolve("native/jni/src"))
    inputs.file(rootProject.file("ime/src/main/cpp/CMakeLists.txt"))
    inputs.file(rootProject.file("tools/dicttool/build-host-jni.sh"))
    outputs.file(output)
    commandLine(rootProject.file("tools/dicttool/build-host-jni.sh").absolutePath, output.get().asFile.absolutePath)
}

tasks.named("installDist") { dependsOn(hostJni) }

tasks.test {
    dependsOn(hostJni)
    systemProperty("java.library.path", layout.buildDirectory.dir("host-jni").get().asFile.absolutePath)
    systemProperty("flowtype.dictionary", rootProject.file("ime/src/dictionary/res/raw/main_en.dict").absolutePath)
    jvmArgs("--enable-native-access=ALL-UNNAMED")
}

application {
    mainClass.set("dev.flowtype.typingeval.Main")
}
