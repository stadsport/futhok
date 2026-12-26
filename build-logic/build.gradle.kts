// Build checks for FlowType's non-negotiables (CLAUDE.md, docs/GUARDRAILS.md).
plugins {
    `kotlin-dsl`
}

dependencies {
    compileOnly("com.android.tools.build:gradle-api:${libs.versions.agp.get()}")
    testImplementation(libs.junit)
}

gradlePlugin {
    plugins {
        register("guardrails") {
            id = "flowtype.guardrails"
            implementationClass = "dev.flowtype.guardrails.GuardrailsPlugin"
        }
    }
}
