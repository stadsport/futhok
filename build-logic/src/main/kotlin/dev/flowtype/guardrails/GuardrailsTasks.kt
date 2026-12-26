package dev.flowtype.guardrails

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/** Fails when a module other than :models contains network code. */
abstract class CheckNoNetworkCodeTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Input
    abstract val rootPath: Property<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val root = rootPath.get()
        val files = sources.files.sortedBy { it.path }
        val findings = files.flatMap { file ->
            NetworkScanner.scan(file.path.removePrefix("$root/"), file.name, file.readText())
        }
        report.get().asFile.writeText((listOf("Scanned ${files.size} files.") + findings).joinToString("\n", postfix = "\n"))
        if (findings.isNotEmpty()) {
            throw GradleException(
                "Network code outside :models (docs/GUARDRAILS.md):\n" + findings.joinToString("\n") { "  $it" }
            )
        }
    }
}

/** Fails when a module's runtime classpath has a denied library. */
abstract class CheckDependencyDenyListTask : DefaultTask() {
    /** Resolved modules, as "group:name:version". */
    @get:Input
    abstract val modules: ListProperty<String>

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val checked = modules.get().toSortedSet()
        val findings = checked.mapNotNull { id ->
            val parts = id.split(":")
            DenyList.reason(parts[0], parts.getOrElse(1) { "" })
        }.distinct()
        report.get().asFile.writeText((listOf("Checked ${checked.size} modules.") + findings).joinToString("\n", postfix = "\n"))
        if (findings.isNotEmpty()) {
            throw GradleException(
                "Denied libraries on the classpath (docs/GUARDRAILS.md):\n" + findings.joinToString("\n") { "  $it" }
            )
        }
    }
}

/**
 * Fails when an app's merged manifest asks for the INTERNET permission, unless it comes only from
 * :models and every process but ":models" is denied it.
 */
abstract class CheckMergedManifestTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    /** The manifests merged into the app's, from modules and libraries. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val libraryManifests: ConfigurableFileCollection

    /** Where each of [libraryManifests] comes from, by path. */
    @get:Internal
    abstract val origins: MapProperty<String, String>

    /** The app's own manifest, which may remove a library's permission by its package name. */
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val appManifest: RegularFileProperty

    @get:OutputFile
    abstract val report: RegularFileProperty

    @TaskAction
    fun check() {
        val libraries = libraryManifests.files.associate { file ->
            (origins.get()[file.path] ?: file.path) to file.readText()
        }
        val findings = MergedManifestCheck.findings(
            mergedManifest.get().asFile.readText(), appManifest.get().asFile.readText(), libraries)
        report.get().asFile.writeText(findings.joinToString("\n", postfix = "\n"))
        if (findings.isNotEmpty()) {
            throw GradleException(
                "Network access in the merged manifest (docs/GUARDRAILS.md):\n" +
                    findings.joinToString("\n") { "  $it" }
            )
        }
    }
}

object MergedManifestCheck {
    const val MODELS = ":models"
    private const val INTERNET = "android.permission.INTERNET"
    private const val ANDROID = "http://schemas.android.com/apk/res/android"
    private const val TOOLS = "http://schemas.android.com/tools"

    /**
     * What is wrong with the app's network access. [libraries] maps each module or library merged
     * into the app (":models", or "group:name:version") to its manifest.
     */
    fun findings(merged: String, app: String, libraries: Map<String, String>): List<String> {
        val mergedRoot = parse(merged)
        if (internet(mergedRoot).isEmpty()) return emptyList()
        val found = mutableListOf<String>()

        if (internet(parse(app)).any { it.getAttributeNS(TOOLS, "node") != "remove" }) {
            found += "the app's own manifest asks for INTERNET; only :models may"
        }
        val removed = internet(parse(app)).filter { it.getAttributeNS(TOOLS, "node") == "remove" }
            .flatMap { it.getAttributeNS(TOOLS, "selector").split(",") }.map { it.trim() }.toSet()
        for ((origin, text) in libraries.toSortedMap()) {
            if (origin == MODELS) continue
            val root = parse(text)
            val asks = internet(root).any { it.getAttributeNS(TOOLS, "node") != "remove" }
            if (asks && root.getAttribute("package") !in removed) {
                found += "$origin asks for INTERNET; review it, then remove its request in the app's manifest with " +
                    "tools:node=\"remove\" tools:selector=\"${root.getAttribute("package")}\""
            }
        }
        if (libraries[MODELS]?.let { internet(parse(it)).isNotEmpty() } != true) {
            found += "INTERNET is requested, but not by :models"
        }

        val processes = elements(mergedRoot, "processes").singleOrNull()
        val denied = processes != null && elements(processes, "deny-permission")
            .any { it.parentNode === processes && it.getAttributeNS(ANDROID, "name") == INTERNET }
        if (!denied) found += "no <processes> element denies INTERNET to the app's processes"
        if (processes != null) {
            elements(processes, "allow-permission").filter { it.getAttributeNS(ANDROID, "name") == INTERNET }
                .map { (it.parentNode as Element).getAttributeNS(ANDROID, "process") }
                .filter { it != MODELS }
                .forEach { found += "process \"$it\" is allowed INTERNET; only \"$MODELS\" may be" }
        }
        return found
    }

    private fun parse(text: String): Element = DocumentBuilderFactory.newInstance()
        .apply { isNamespaceAware = true }.newDocumentBuilder()
        .parse(text.trim().byteInputStream()).documentElement

    private fun elements(root: Element, tag: String): List<Element> =
        root.getElementsByTagName(tag).let { nodes -> List(nodes.length) { nodes.item(it) as Element } }

    /** Requests for INTERNET, including uses-permission-sdk-23. */
    private fun internet(root: Element): List<Element> =
        listOf("uses-permission", "uses-permission-sdk-23").flatMap { elements(root, it) }
            .filter { it.getAttributeNS(ANDROID, "name") == INTERNET }
}
