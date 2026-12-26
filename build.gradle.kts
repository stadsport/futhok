buildscript {
    dependencies {
        // AGP's built-in Kotlin support uses this compiler version instead of its own.
        classpath(libs.kotlin.gradle.plugin)
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.compose.compiler) apply false
    id("flowtype.guardrails") apply false
}

// Every module runs the build checks for the non-negotiables (docs/GUARDRAILS.md).
subprojects {
    apply(plugin = "flowtype.guardrails")
}

// `./gradlew check` runs every module's checks, lint and unit tests; this adds the tests of the
// build checks themselves.
tasks.register("check") {
    group = "verification"
    dependsOn(gradle.includedBuild("build-logic").task(":test"))
}
