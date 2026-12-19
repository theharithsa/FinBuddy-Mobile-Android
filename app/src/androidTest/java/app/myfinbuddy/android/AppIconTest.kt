package app.myfinbuddy.android

import android.graphics.drawable.AdaptiveIconDrawable
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IconManifestTest {
    @Test fun everyCombinationHasOneLaunchableAliasAndTheExpectedDrawable() {
        Assume.assumeTrue(BuildConfig.USE_EMULATORS)
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val launcher = IconLauncher(context)
        val icons = IconStyle.entries.flatMap { style -> palettes.keys.map { LauncherIcon(style, it) } }
        val installed = launcher.active().single()
        val original = icons.single { it.component(context) == installed }
        try {
            for (icon in icons) {
                val id = icon.resource(context)
                val drawable = context.getDrawable(id) as AdaptiveIconDrawable
                assertNotNull(drawable.foreground)
                assertNotNull(drawable.background)
                if (Build.VERSION.SDK_INT >= 33) assertNotNull(drawable.monochrome)
                assertTrue("Could not apply $icon", launcher.apply(icon))
                assertEquals(setOf(icon.component(context)), launcher.active())
                val entry = context.packageManager.getLaunchIntentForPackage(context.packageName)!!
                assertEquals(icon.component(context), entry.component)
                assertEquals(id, entry.resolveActivityInfo(context.packageManager, 0).icon)
            }
            assertEquals(icons.size, icons.map { it.resource(context) }.distinct().size)
        } finally {
            assertTrue(launcher.apply(original))
        }
    }
}

@RunWith(AndroidJUnit4::class)
class AppIconTest {
    @get:Rule val rule = createAndroidComposeRule<FinBuddyActivity>()

    @Test fun previewCancelApplyPinAndReset() {
        Assume.assumeTrue(BuildConfig.USE_EMULATORS)
        val app = rule.activity.application
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)[BuddyModel::class.java] }
        Assume.assumeFalse(vm.cloud || vm.local)
        val launcher = IconLauncher(app)
        fun verify(style: IconStyle, colour: String) {
            val component = LauncherIcon(style, colour).component(app)
            rule.waitUntil(10_000) { launcher.active() == setOf(component) }
            rule.runOnIdle { assertFalse(vm.iconUpdateFailed) }
        }
        fun tap(label: String) = rule.onNodeWithText(label).performScrollTo().performClick()
        try {
            rule.runOnIdle { vm.resetAppearance(); vm.open("demo"); vm.go("settings") }
            verify(IconStyle.Classic, "Lavender")
            tap("App icon")
            tap("Origami")
            rule.onNodeWithContentDescription("Close").performClick()
            rule.onNodeWithText("Classic · Matches accent").assertExists()
            verify(IconStyle.Classic, "Lavender")

            tap("App icon")
            tap("Porcelain")
            tap("Apply icon")
            verify(IconStyle.Porcelain, "Lavender")
            rule.onNodeWithContentDescription("Jade").performScrollTo().performClick()
            verify(IconStyle.Porcelain, "Jade")
            tap("App icon")
            tap("Origami")
            tap("Match accent")
            rule.onAllNodesWithContentDescription("Rose").onLast().performScrollTo().performClick()
            tap("Apply icon")
            verify(IconStyle.Origami, "Rose")
            rule.onNodeWithContentDescription("Forest").performScrollTo().performClick()
            rule.runOnIdle {
                assertEquals("Forest", vm.palette)
                assertEquals(IconChoice(IconStyle.Origami, "Rose"), vm.iconChoice)
            }
            rule.activityRule.scenario.recreate()
            rule.onNodeWithText("Origami · Rose").assertExists()
            verify(IconStyle.Origami, "Rose")
            val prefs = app.getSharedPreferences("appearance", 0)
            assertEquals("Origami", prefs.getString("iconStyle", null))
            assertEquals("Rose", prefs.getString("iconColour", null))
            tap("Reset appearance")
            verify(IconStyle.Classic, "Lavender")
            assertFalse(prefs.contains("iconColour"))
        } finally {
            rule.runOnIdle { vm.resetAppearance(); vm.exit() }
        }
    }
}
