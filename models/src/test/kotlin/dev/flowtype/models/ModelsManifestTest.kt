package dev.flowtype.models

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class ModelsManifestTest {
    private val android = "http://schemas.android.com/apk/res/android"

    private fun parse(path: String): Element = DocumentBuilderFactory.newInstance()
        .apply { isNamespaceAware = true }.newDocumentBuilder().parse(File(path)).documentElement

    private fun Element.all(tag: String): List<Element> =
        getElementsByTagName(tag).let { nodes -> List(nodes.length) { nodes.item(it) as Element } }

    @Test
    fun everyComponentRunsInTheModelsProcess() {
        val manifest = parse("src/main/AndroidManifest.xml")
        for (tag in listOf("activity", "service", "receiver", "provider")) {
            for (component in manifest.all(tag)) {
                assertEquals(component.getAttributeNS(android, "name"),
                    ModelsProcess.SUFFIX, component.getAttributeNS(android, "process"))
            }
        }
    }

    @Test
    fun onlyTheModelsProcessMayUseTheInternet() {
        val processes = parse("../app/src/main/AndroidManifest.xml").all("processes").single()
        val denied = processes.all("deny-permission").filter { it.parentNode === processes }
        assertEquals(listOf("android.permission.INTERNET"), denied.map { it.getAttributeNS(android, "name") })
        val allowed = processes.all("allow-permission").map {
            (it.parentNode as Element).getAttributeNS(android, "process") to it.getAttributeNS(android, "name")
        }
        assertEquals(listOf(ModelsProcess.SUFFIX to "android.permission.INTERNET"), allowed)
    }

    @Test
    fun networkUseElsewhereFails() {
        ModelsProcess.require("dev.flowtype.app:models")
        assertTrue(ModelsProcess.isModels("dev.flowtype.app.foss:models"))
        assertThrows(IllegalStateException::class.java) { ModelsProcess.require("dev.flowtype.app") }
        assertThrows(IllegalStateException::class.java) { ModelsProcess.require("dev.flowtype.app:voice") }
    }
}
