package dev.flowtype.guardrails

import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.component.ComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.gradle.api.attributes.Attribute
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.provider.Property

/** Settings for one module's checks. */
abstract class GuardrailsExtension {
    /** Only :models may contain network code. */
    abstract val networkCodeAllowed: Property<Boolean>

    /** Source folders outside the module directory, such as vendored code. */
    abstract val extraSources: ConfigurableFileCollection
}

/**
 * The build checks behind CLAUDE.md's non-negotiables. Every module applies this plugin, from
 * the root build file. The checks run before every Android build and with `check`.
 */
class GuardrailsPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("guardrails", GuardrailsExtension::class.java)
        extension.networkCodeAllowed.convention(project.path == ":models")

        val scanned = listOf("**/*.java", "**/*.kt", "**/*.kts", "**/*.c", "**/*.cc", "**/*.cpp", "**/*.cxx",
            "**/*.h", "**/*.hh", "**/*.hpp", "**/AndroidManifest.xml")
        val network = project.tasks.register("checkNoNetworkCode", CheckNoNetworkCodeTask::class.java) {
            group = "verification"
            description = "Fails if this module contains network code (only :models may)."
            onlyIf("network code is not allowed in this module") { !extension.networkCodeAllowed.get() }
            rootPath.set(project.rootDir.path)
            sources.from(project.fileTree(project.projectDir) {
                include(scanned)
                exclude("build/**", ".cxx/**", ".gradle/**", ".kotlin/**")
            })
            sources.from(extension.extraSources.asFileTree.matching { include(scanned) })
            report.set(project.layout.buildDirectory.file("guardrails/network-code.txt"))
        }

        val denyList = project.tasks.register("checkDependencyDenyList", CheckDependencyDenyListTask::class.java) {
            group = "verification"
            description = "Fails if a denied library (Firebase, Play services, analytics, crash reporting) is on the classpath."
            project.configurations
                .filter { it.isCanBeResolved && it.name.endsWith("RuntimeClasspath") }
                .forEach { configuration ->
                    modules.addAll(configuration.incoming.resolutionResult.rootComponent.map(::allModules))
                }
            report.set(project.layout.buildDirectory.file("guardrails/deny-list.txt"))
        }

        project.tasks.matching { it.name == "check" }.configureEach { dependsOn(network, denyList) }

        project.plugins.withId("com.android.base") {
            project.tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(network, denyList) }
            project.dependencies.add("lintChecks", project.project(":lint-checks"))
        }

        project.plugins.withId("com.android.application") {
            val components = project.extensions.getByType(ApplicationAndroidComponentsExtension::class.java)
            components.onVariants { variant ->
                val name = variant.name.replaceFirstChar { it.uppercase() }
                val manifest = project.tasks.register("checkMergedManifest$name", CheckMergedManifestTask::class.java) {
                    group = "verification"
                    description = "Fails if the ${variant.name} app may use the internet outside the :models process."
                    mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
                    appManifest.set(project.layout.projectDirectory.file("src/main/AndroidManifest.xml"))
                    val libraries = variant.runtimeConfiguration.incoming.artifactView {
                        attributes.attribute(ARTIFACT_TYPE, "android-manifest")
                    }.artifacts
                    libraryManifests.from(libraries.artifactFiles)
                    origins.set(libraries.resolvedArtifacts.map { artifacts ->
                        artifacts.associate { it.file.path to originOf(it.id.componentIdentifier) }
                    })
                    report.set(project.layout.buildDirectory.file("guardrails/manifest-${variant.name}.txt"))
                }
                project.tasks.matching { it.name == "assemble$name" || it.name == "check" }
                    .configureEach { dependsOn(manifest) }
            }
        }
    }
}

private val ARTIFACT_TYPE = Attribute.of("artifactType", String::class.java)

/** A module's path (":models") or a library's "group:name:version". */
private fun originOf(id: ComponentIdentifier): String =
    if (id is ProjectComponentIdentifier) id.projectPath else id.displayName

/** Every module in a resolved dependency graph, as "group:name:version". */
private fun allModules(root: ResolvedComponentResult): List<String> {
    val ids = mutableListOf<String>()
    val seen = HashSet<Any>()
    val queue = ArrayDeque(listOf(root))
    while (queue.isNotEmpty()) {
        val component = queue.removeFirst()
        if (!seen.add(component.id)) continue
        component.moduleVersion?.let { ids += "${it.group}:${it.name}:${it.version}" }
        for (dependency in component.dependencies) {
            if (dependency is ResolvedDependencyResult) queue += dependency.selected
        }
    }
    return ids
}
