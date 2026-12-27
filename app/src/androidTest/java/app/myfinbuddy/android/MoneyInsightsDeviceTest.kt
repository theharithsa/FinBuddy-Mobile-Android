package app.myfinbuddy.android

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.YearMonth
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MoneyInsightsDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<FinBuddyActivity>()

    @Test
    fun sampleCalendarAndReportsWorkOffline() {
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)[BuddyModel::class.java] }
        assumeTrue("Use a fresh emulator installation", !vm.local && !vm.cloud)
        try {
            rule.onNodeWithText("Explore sample household").performScrollTo().performClick()
            rule.onNodeWithText("Expenses").performClick()
            rule.onNode(hasSetTextAction()).performTextInput("Chai and breakfast")
            rule.onNodeWithText("Fuel and travel").assertDoesNotExist()
            rule.onNodeWithText("Calendar").performClick()
            rule.onNodeWithText("₹12,740").assertExists()
            rule.onNodeWithText("Today").performClick()
            val date = vm.today.toString()
            val today = formatDate(date)
            val total = vm.rows("expenses").filter { it.str("date").take(10) == date }.sumOf { it.expensePaise }
            rule.onNodeWithContentDescription("$today, ${money(total)}").assertIsSelected()
            rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)).performScrollToNode(hasText(today))
            rule.onNodeWithText(today).assertIsDisplayed()
            rule.onNodeWithText("List").performClick()
            rule.onNode(hasSetTextAction()).assertTextContains("Chai and breakfast")
            rule.onNodeWithText("Fuel and travel").assertDoesNotExist()

            rule.onNode(hasText("More") and hasClickAction()).performClick()
            rule.onNodeWithText("Money reports").performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithText("₹12,740").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Next insight").performScrollTo().performClick()
            rule.onNodeWithText("Where it went").assertIsDisplayed()
        } finally {
            rule.runOnIdle { vm.exit() }
        }
    }

    @Test
    fun calendarAndReportsStayInTheActivePrivateOrCloudLedger() {
        assumeTrue(BuildConfig.USE_EMULATORS)
        check(FirebaseApp.getInstance().options.projectId == "demo-finbuddy")
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)[BuddyModel::class.java] }
        val ledgerFile = File(rule.activity.application.noBackupFilesDir, "books/ledger")
        assumeTrue("Use a fresh emulator installation", !ledgerFile.exists() && !vm.local && !vm.cloud)
        val auth = requireNotNull(vm.auth)
        val email = "report-${UUID.randomUUID()}@example.com"
        val password = UUID.randomUUID().toString()

        fun ready() {
            rule.waitUntil(60_000) { !vm.busy }
            rule.runOnIdle { assertTrue(vm.problem, vm.loaded) }
        }

        fun save(kind: String, row: Rec) {
            rule.runOnIdle { vm.save(kind, row) }
            ready()
            rule.runOnIdle { assertNull(vm.problem) }
        }

        fun waitForText(text: String) {
            rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        }

        fun openReports() {
            rule.onNode(hasText("More") and hasClickAction()).performClick()
            rule.onNodeWithText("Money reports").performScrollTo().performClick()
            waitForText("Total spent")
        }

        fun openCalendar(amount: String) {
            rule.onNodeWithText("Expenses").performClick()
            rule.onNodeWithText("Calendar").performClick()
            rule.onNodeWithContentDescription("${formatDate(vm.today.toString())}, $amount").performScrollTo().performClick()
        }

        fun calendarExpense(title: String) {
            rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)).performScrollToNode(hasText(title))
            rule.onNodeWithText(title).assertIsDisplayed()
        }

        var created = false
        try {
            rule.onNodeWithText("Use on this device").performScrollTo().performClick()
            ready()
            val today = vm.today.toString()
            val priorMonth = YearMonth.from(vm.today).minusMonths(1)
            save("expenses", mapOf("description" to "Private groceries", "category" to "Shopping", "date" to today, "amount" to 450.0))
            save("expenses", mapOf("description" to "Private ride", "category" to "Transportation", "date" to today, "amount" to 80.0))
            save("expenses", mapOf("description" to "Earlier groceries", "category" to "Shopping",
                "date" to priorMonth.atDay(4).toString(), "amount" to 75.0))
            save("income", mapOf("name" to "Private pay", "date" to today, "amountPaise" to 150_000L))
            save("budgets", mapOf("category" to "Shopping", "limit" to 1_000.0))
            save("holdings", mapOf("name" to "Private savings", "kind" to "Savings", "asOf" to today, "amountPaise" to 52_000L))

            openCalendar("₹530")
            rule.onNodeWithText("2 expenses").assertIsDisplayed()
            calendarExpense("Private groceries")

            openReports()
            rule.onNodeWithText("₹530").assertExists()
            rule.onNodeWithContentDescription("Previous report period").performClick()
            waitForText("₹75")
            rule.onNodeWithText("Current month").performClick()
            waitForText("₹530")
            rule.onNodeWithText("Next insight").performScrollTo().performClick()
            rule.onNodeWithText("Where it went").assertIsDisplayed()
            rule.onNodeWithText("Next insight").performScrollTo().performClick()
            rule.onNodeWithText("Budget check-in").assertIsDisplayed()
            rule.onNodeWithText("₹450 of ₹1,000").assertExists()
            rule.onNodeWithText("Next insight").performScrollTo().performClick()
            rule.onNodeWithText("Cash left after recorded expenses").assertIsDisplayed()
            rule.onNodeWithText("₹970").assertExists()
            rule.onNodeWithText("Quarterly").performClick()
            waitForText(ReportCadence.Quarterly.containing(YearMonth.from(vm.today)).title)
            rule.onNodeWithText("Yearly").performClick()
            waitForText(ReportCadence.Yearly.containing(YearMonth.from(vm.today)).title)

            rule.runOnIdle {
                vm.signIn { client ->
                    client.createUserWithEmailAndPassword(email, password).await().user.also { created = it != null }
                }
            }
            ready()
            rule.runOnIdle {
                assertTrue(vm.problem, vm.cloud && !vm.local)
                assertTrue(vm.rows("expenses").isEmpty())
            }
            save("expenses", mapOf("description" to "Cloud groceries", "category" to "Shopping", "date" to today, "amount" to 840.0))
            openCalendar("₹840")
            calendarExpense("Cloud groceries")
            rule.onNodeWithText("Private groceries").assertDoesNotExist()
            openReports()
            rule.onNodeWithText("₹840").assertExists()
            rule.onNodeWithText("₹530").assertDoesNotExist()
            rule.onNodeWithText("Quarterly").performClick()
            waitForText("₹840")
            rule.onNodeWithText("Yearly").performClick()
            waitForText("₹840")

            rule.runOnIdle { vm.exit() }
            rule.onNodeWithText("Use on this device").performScrollTo().performClick()
            ready()
            openCalendar("₹530")
            calendarExpense("Private groceries")
            rule.onNodeWithText("Cloud groceries").assertDoesNotExist()
        } finally {
            rule.runOnIdle { vm.exit() }
            if (created) runBlocking {
                try {
                    auth.signInWithEmailAndPassword(email, password).await().user?.delete()?.await()
                } finally {
                    auth.signOut()
                }
            }
            ledgerFile.delete()
        }
    }
}
