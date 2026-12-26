pluginManagement {
    // Build checks for the non-negotiables (docs/GUARDRAILS.md).
    includeBuild("build-logic")
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "flowtype"
include(":app")
include(":ime")
include(":settings")
include(":models")
include(":voice")
include(":voice-client")
include(":lint-checks")
include(":dicttool")
project(":dicttool").projectDir = file("tools/dicttool")
include(":typing-eval")
project(":typing-eval").projectDir = file("tools/typing-eval")
include(":spikes:mic")
include(":bench")
