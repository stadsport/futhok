import java.util.Properties

plugins {
    `java-library`
    id("org.jetbrains.kotlin.jvm")
}

// FlowType's own lint checks (docs/GUARDRAILS.md). Every Android module runs them.
java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    compileOnly(libs.lint.api)
    compileOnly(libs.lint.checks)
    testImplementation(libs.lint.api)
    testImplementation(libs.lint.checks)
    testImplementation(libs.lint.tests)
    testImplementation(libs.junit)
}

// Lint's test harness needs the Android SDK to resolve android.util.Log and friends.
tasks.withType<Test>().configureEach {
    val localProperties = rootProject.file("local.properties")
    val sdkDir = if (localProperties.exists()) {
        Properties().apply { localProperties.inputStream().use { load(it) } }.getProperty("sdk.dir")
    } else null
    (sdkDir ?: System.getenv("ANDROID_HOME"))?.let { environment("ANDROID_HOME", it) }
}
