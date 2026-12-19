package app.myfinbuddy.android

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.annotation.RequiresApi
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen

// Android may finish an activity whose launcher alias is disabled, even with DONT_KILL_APP.
// Forward the system splash and finish the alias before any editable screens open.
class IconEntryActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { true }
        startActivity(Intent(this, FinBuddyActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }
}

internal enum class IconStyle { Classic, Porcelain, Origami }

// A null colour follows the same resolved palette as the app, including shared profiles.
internal data class IconChoice(val style: IconStyle = IconStyle.Classic, val fixedColour: String? = null) {
    fun resolve(accent: String) = LauncherIcon(style, fixedColour ?: accent)

    companion object {
        fun restore(style: String?, colour: String?) = IconChoice(
            IconStyle.entries.find { it.name == style } ?: IconStyle.Classic,
            colour?.takeIf { it in palettes }
        )
    }
}

internal data class LauncherIcon(val style: IconStyle, val colour: String) {
    private val original get() = style == IconStyle.Classic && colour == "Lavender"
    fun className(pkg: String): String {
        // This is the original launch component from before the picker was added.
        if (original) return "$pkg.MainActivity"
        val suffix = if (colour == "Black & white") "Monochrome" else colour
        return "$pkg.icons.$style$suffix"
    }
    fun component(context: Context) = ComponentName(context.packageName, className(context.packageName))

    // Use the manifest's real adaptive drawable for previews, even for disabled aliases.
    fun resource(context: Context): Int = context.packageManager
        .getActivityInfo(component(context), PackageManager.MATCH_DISABLED_COMPONENTS).icon
}

internal class IconLauncher(private val context: Context) {
    private val pm = context.packageManager
    private val pkg = context.packageName
    private val original = ComponentName(pkg, "$pkg.MainActivity")
    private val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg)

    // The intent is restricted to FinBuddy itself. Never request visibility into other apps.
    @SuppressLint("QueryPermissionsNeeded")
    fun active(): Set<ComponentName> = pm.queryIntentActivities(launcherIntent, 0)
        .map { it.activityInfo }
        .filter { it.targetActivity == IconEntryActivity::class.java.name }
        .mapTo(mutableSetOf()) { ComponentName(it.packageName, it.name) }

    // Re-read installed state so interrupted pre-33 switches and app updates self-repair.
    fun apply(icon: LauncherIcon): Boolean {
        val target = icon.component(context)
        val current = active()
        if (current == setOf(target)) return true
        val changes = buildList {
            if (target !in current) add(target to if (target == original)
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT else PackageManager.COMPONENT_ENABLED_STATE_ENABLED)
            for (previous in current - target) add(previous to if (previous == original)
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            applyTogether(changes)
        } else {
            // Enable first. On an older device interruption may leave two entries, never zero.
            for ((component, state) in changes) {
                pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            }
        }
        return active() == setOf(target)
    }

    @RequiresApi(33)
    private fun applyTogether(changes: List<Pair<ComponentName, Int>>) {
        pm.setComponentEnabledSettings(changes.map { (component, state) ->
            PackageManager.ComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
        })
    }
}
