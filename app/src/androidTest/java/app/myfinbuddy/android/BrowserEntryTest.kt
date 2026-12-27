package app.myfinbuddy.android

import android.content.Intent
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserEntryTest {
    @Test fun browserOpensWorkspaceWithoutForwardingData() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val icons = IconLauncher(context).active()
        val launch = Intent(Intent.ACTION_VIEW, Uri.parse("finbuddy://open/app"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("untrusted", "ignored")
        val target = launch.resolveActivity(context.packageManager)
        assertEquals(context.packageName + ".BrowserEntry", target?.className)
        assertTrue(context.packageManager.getActivityInfo(requireNotNull(target), 0).exported)
        val other = Intent(launch).setData(Uri.parse("finbuddy://open/other"))
        assertNull(other.resolveActivity(context.packageManager))

        val monitor = instrumentation.addMonitor(FinBuddyActivity::class.java.name, null, false)
        try {
            context.startActivity(launch)
            val activity = requireNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 10000))
            try {
                assertNull(activity.intent.data)
                assertFalse(activity.intent.hasExtra("untrusted"))
                assertEquals(icons, IconLauncher(context).active())
            } finally {
                instrumentation.runOnMainSync { activity.finish() }
            }
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }
}
