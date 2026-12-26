package dev.flowtype.settings

import dev.flowtype.settings.ui.BoardColours
import dev.flowtype.settings.ui.FlowTokens
import dev.flowtype.settings.ui.StepMath
import java.io.File
import java.lang.reflect.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsStyleTest {
    /** The "Settings screens" colour table in docs/STYLE.md: token to (dark, light). */
    private fun styleTable(): Map<String, Pair<Long, Long>> {
        val style = File("../docs/STYLE.md").readText()
        val section = style.substringAfter("## Settings screens")
        return Regex("""^\| (\w+) \| #([0-9A-F]{6,8}) \| #([0-9A-F]{6,8}) \|$""", RegexOption.MULTILINE)
            .findAll(section)
            .associate { m ->
                val (name, dark, light) = m.destructured
                name to (argb(dark) to argb(light))
            }
    }

    private fun argb(hex: String): Long = if (hex.length == 6) 0xFF000000 or hex.toLong(16) else hex.toLong(16)

    private fun tokens(t: FlowTokens): Map<String, Long> =
        FlowTokens::class.java.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) }
            .associate { f -> f.isAccessible = true; f.name to f.getLong(t) }

    @Test
    fun tokensMatchTheStyleGuide() {
        val table = styleTable()
        val dark = tokens(FlowTokens.Dark)
        val light = tokens(FlowTokens.Light)
        assertEquals("every token is in the table, and only those", dark.keys, table.keys)
        for ((name, colours) in table) {
            assertEquals("dark $name", colours.first, dark[name])
            assertEquals("light $name", colours.second, light[name])
        }
    }

    @Test
    fun blackIsDarkOnPureBlack() {
        val dark = tokens(FlowTokens.Dark)
        val black = tokens(FlowTokens.Black)
        val changed = dark.keys.filter { dark[it] != black[it] }.toSet()
        assertEquals(setOf("appBar", "page", "panel"), changed)
        changed.forEach { assertEquals(it, 0xFF000000, black[it]) }
    }

    @Test
    fun surfacesPickTheirTokens() {
        assertEquals(FlowTokens.Light, FlowTokens.forSurface("light"))
        assertEquals(FlowTokens.Black, FlowTokens.forSurface("black"))
        assertEquals(FlowTokens.Dark, FlowTokens.forSurface("dark"))
        assertEquals(FlowTokens.Dark, FlowTokens.forSurface("anything else"))
    }

    @Test
    fun sharedColoursMatchTheKeyboard() {
        // The settings page and header use the keyboard's backdrop and strip colours.
        assertEquals(0xFF1A1A1B, FlowTokens.Dark.page)
        assertEquals(0xFF5B5B5B, FlowTokens.Dark.appBarDivider)
        assertEquals(0xFFD6D6D6, FlowTokens.Light.appBarDivider)
        val themes = File("../ime/src/materialflow/res/values/materialflow_themes.xml").readText()
        assertTrue(themes.contains("<item name=\"flowStripRule\">#5B5B5B</item>"))
        assertTrue(themes.contains("<item name=\"flowStripRule\">#D6D6D6</item>"))
    }

    @Test
    fun predefinedThemesTakeTheBoardsColours() {
        val board = BoardColours(1, 2, 3, 4, 5, 6, 7, 8, 9)
        for (surface in listOf("light", "dark", "black")) {
            val themed = tokens(FlowTokens.forTheme(surface, board))
            // Only the shadow stays, stronger on dark; nothing neutral is left over.
            assertEquals(setOf("shadow"), themed.filterValues { it > 9 }.keys)
            assertEquals(tokens(FlowTokens.forSurface(surface))["shadow"], themed["shadow"])
        }
    }

    @Test
    fun sliderSnapsToItsSteps() {
        assertEquals(16, StepMath.steps(70f, 150f, 5f))
        assertEquals(105f, StepMath.snap(103f, 70f, 150f, 5f))
        assertEquals(100f, StepMath.snap(102.4f, 70f, 150f, 5f))
        assertEquals(70f, StepMath.snap(10f, 70f, 150f, 5f))
        assertEquals(150f, StepMath.snap(400f, 70f, 150f, 5f))
        assertEquals(2.3f, StepMath.snap(2.31f, 0f, 5f, 0.1f))
    }
}
