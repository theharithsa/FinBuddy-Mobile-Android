package app.myfinbuddy.android

import org.junit.Assert.*
import org.junit.Test

class IconChoiceTest {
    @Test fun upgradesUseThePreviousLauncherNameAndFollowTheSavedPalette() {
        val choice = IconChoice.restore(null, null)
        assertEquals(IconChoice(), choice)
        assertEquals("app.myfinbuddy.android.MainActivity", choice.resolve("Lavender").className("app.myfinbuddy.android"))
        assertEquals(LauncherIcon(IconStyle.Classic, "Jade"), choice.resolve("Jade"))
        assertEquals(IconChoice(), IconChoice.restore("removed", "missing"))
    }

    @Test fun fixedColourDoesNotOverrideTheAppsPalette() {
        val choice = IconChoice.restore("Porcelain", "Ocean")
        assertEquals(choice.resolve("Rose"), choice.resolve("Indigo"))
        assertEquals(LauncherIcon(IconStyle.Porcelain, "Ocean"), choice.resolve("Rose"))
        assertEquals(LauncherIcon(IconStyle.Porcelain, "Rose"), choice.copy(fixedColour = null).resolve("Rose"))
    }

    @Test fun everyStyleAndAccentHasItsOwnStableAlias() {
        val entries = IconStyle.entries.flatMap { style ->
            palettes.keys.map { name -> LauncherIcon(style, name).className("pkg") }
        }
        assertEquals(30, entries.size)
        assertEquals(entries.size, entries.distinct().size)
        assertTrue("pkg.icons.OrigamiMonochrome" in entries)
        assertTrue(entries.all { it.matches(Regex("pkg[.a-zA-Z]+")) })
    }
}
