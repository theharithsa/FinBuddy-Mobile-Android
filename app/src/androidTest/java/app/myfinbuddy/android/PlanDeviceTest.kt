package app.myfinbuddy.android

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.auth.FirebaseAuth
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlanDeviceTest {
    @get:Rule val compose = createComposeRule()

    private fun renderDemo(dest: String): BuddyModel {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
        assumeFalse("Requires an isolated installation", app.getSharedPreferences("appearance", 0).getBoolean("local", false))
        if (BuildConfig.HAS_FIREBASE || BuildConfig.USE_EMULATORS) {
            assumeFalse("Requires an isolated installation", FirebaseAuth.getInstance().currentUser != null)
        }
        val model = compose.runOnUiThread {
            BuddyModel(app).apply { open("demo"); go(dest) }
        }
        compose.setContent { BuddyTheme(model) { PlanningScreen(model, model.dest) } }
        return model
    }

    @Test fun changingProjectionDoesNotRewriteSavings() {
        val vm = renderDemo("savings")
        compose.onNodeWithText("₹2,25,000").assertIsDisplayed()
        compose.onNodeWithText("FinVision").performScrollTo().performClick()
        compose.onNodeWithText("₹76,622.97").assertIsDisplayed()
        compose.onNodeWithText("Adjust monthly deposit").performScrollTo().performClick()
        compose.onNodeWithText("₹9,500").performScrollTo().performClick()
        compose.onNodeWithText("Update forecast").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Target covered").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("₹1,23,083.65").assertExists()
        compose.runOnIdle {
            assertEquals(950000L, vm.rows("schedules").single().long("monthlyPaise"))
            assertEquals(22500000L, vm.rows("holdings").sumOf { it.long("amountPaise") })
        }
    }

    @Test fun budgetsExcludeUnbudgetedSpendingAndOpenFilteredLedger() {
        val vm = renderDemo("budgets")
        compose.onNodeWithText("₹7,510").assertIsDisplayed()
        compose.onNodeWithText("Shopping").performScrollTo().performClick()
        compose.onNodeWithText("See expenses").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals("Shopping", vm.expenseFilter)
            assertEquals("expenses", vm.dest)
        }
    }
}
