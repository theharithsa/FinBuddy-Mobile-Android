package app.myfinbuddy.android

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

    private fun nextInsight() = rule.onNodeWithText("Next insight").performClick()

    private fun assertSquareDays() {
        val days = rule.onAllNodes(isSelectable() and hasAnyAncestor(hasContentDescription("Monthly expenses")))
            .fetchSemanticsNodes()
        assertTrue("Expected a complete month of day tiles", days.size >= 28)
        days.forEach { day ->
            assertTrue("Empty calendar tile", day.size.width > 0)
            assertEquals("Calendar date must be square", day.size.width, day.size.height)
        }
    }

    private fun chooseCadence(label: String) {
        if (rule.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty()) {
            rule.onNodeWithContentDescription("Report frequency").performClick()
        }
        rule.onNodeWithText(label).performClick()
    }

    @Test
    fun sampleCalendarAndReportsWorkOffline() {
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)[BuddyModel::class.java] }
        assumeTrue("Use a fresh emulator installation", !vm.local && !vm.cloud)
        try {
            rule.onNodeWithText("Explore sample household").performScrollTo().performClick()
            rule.onNodeWithText("Expenses").performClick()
            rule.onNode(hasSetTextAction()).performTextInput("Chai and breakfast")
            rule.onNodeWithText("Fuel and travel").assertDoesNotExist()
            rule.onNodeWithContentDescription("Calendar").performClick()
            rule.onNodeWithContentDescription("Add expense").assertDoesNotExist()
            rule.onNodeWithText("List").assertDoesNotExist()
            rule.onNode(hasSetTextAction()).assertDoesNotExist()
            rule.onAllNodesWithText("₹12,740").onFirst().assertExists()
            assertSquareDays()
            rule.onNodeWithContentDescription("Previous calendar month").performClick()
            rule.onNodeWithText("₹10,600").assertExists()
            assertSquareDays()
            rule.onNodeWithText("Today").performClick()
            val date = vm.today.toString()
            val today = formatDate(date)
            val total = vm.rows("expenses").filter { it.str("date").take(10) == date }.sumOf { it.expensePaise }
            rule.onNodeWithContentDescription("$today, ${money(total)}").assertIsSelected()
            rule.onNodeWithText(today).performScrollTo().assertIsDisplayed()
            rule.onNodeWithContentDescription("Back to expenses").performClick()
            rule.onNode(hasSetTextAction()).assertTextContains("Chai and breakfast")
            rule.onNodeWithText("Fuel and travel").assertDoesNotExist()
            rule.onNodeWithContentDescription("Clear search").performClick()
            rule.onNodeWithText("Fuel and travel").performScrollTo().assertIsDisplayed()

            rule.onNode(hasText("More") and hasClickAction()).performClick()
            rule.onNodeWithText("Money reports").performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodesWithText("₹12,740").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithContentDescription("Add expense").assertDoesNotExist()
            rule.onNodeWithContentDescription("Hide amounts").performClick()
            rule.onNodeWithText("₹12,740").assertDoesNotExist()
            rule.onNodeWithText("Amounts hidden").assertIsDisplayed()
            rule.onNodeWithContentDescription("Show amounts").performClick()
            nextInsight()
            rule.onNodeWithText("Where it went").assertIsDisplayed()
            rule.onNode(hasText("Shopping") and hasClickAction()).performScrollTo().performClick()
            rule.onNodeWithText("Household groceries").assertIsDisplayed()
            rule.onNodeWithText("Chai and breakfast").assertDoesNotExist()
            rule.onNodeWithContentDescription("Close purchases").performClick()
            nextInsight()
            rule.onNodeWithText("Shopping is closest to its limit").performScrollTo().assertIsDisplayed()
            nextInsight()
            rule.onNodeWithText("Around ₹85 left per ₹100 earned").performScrollTo().assertIsDisplayed()
            nextInsight()
            rule.onNodeWithText("What changed").assertIsDisplayed()
            nextInsight()
            rule.onNodeWithText("Your spending rhythm").assertIsDisplayed()
            nextInsight()
            rule.onNodeWithText("₹827").assertExists()
            rule.onNodeWithText("20%").performScrollTo().performClick()
            rule.onNodeWithText("₹1,654").assertExists()
            rule.onNodeWithText("Done").performClick()
            rule.onNodeWithContentDescription("Add expense").assertIsDisplayed()
            rule.runOnIdle { assertEquals(1_274_000L, vm.rows("expenses").filter {
                it.str("date").startsWith(vm.month.toString())
            }.sumOf { it.expensePaise }) }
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

        fun saveGroceries(amount: Int, note: String) {
            rule.onNodeWithText("Ask FinBuddy").performScrollTo().performClick()
            rule.onNode(hasSetTextAction()).performTextInput("Add $amount for $note")
            rule.onNodeWithContentDescription("Ask FinBuddy now").performClick()
            waitForText("Review expense")
            rule.onNodeWithText("Review expense").performScrollTo().performClick()
            rule.runOnIdle { assertTrue(vm.rows("expenses").isEmpty()) }
            rule.onNodeWithText("Save expense").performScrollTo().performClick()
            ready()
            rule.runOnIdle {
                assertNull(vm.problem)
                val item = vm.rows("expenses").single()
                assertEquals(note, item.str("description"))
                assertEquals(amount * 100L, item.expensePaise)
                assertEquals("Shopping", item.str("category"))
            }
            rule.onNodeWithContentDescription("Back").performClick()
        }

        fun verifyAssistant(total: String, forbidden: String) {
            rule.onNodeWithText("Ask FinBuddy").performScrollTo().performClick()
            rule.onNodeWithText("Where did I spend the most?").performScrollTo().performClick()
            waitForText("Total spent")
            rule.onAllNodesWithText(total).onFirst().performScrollTo().assertIsDisplayed()
            rule.onNodeWithText(forbidden).assertDoesNotExist()
            rule.onNodeWithContentDescription("Back").performClick()
        }

        fun openCalendar(amount: String) {
            rule.onNodeWithText("Expenses").performClick()
            rule.onNodeWithContentDescription("Calendar").performClick()
            rule.onNodeWithContentDescription("${formatDate(vm.today.toString())}, $amount").performScrollTo().performClick()
        }

        fun calendarExpense(title: String) {
            rule.onNodeWithContentDescription("Monthly expenses").performScrollToNode(hasText(title))
            rule.onNodeWithText(title).assertIsDisplayed()
            rule.onNodeWithContentDescription("Back to expenses").performClick()
        }

        var created = false
        try {
            rule.onNodeWithText("Use on this device").performScrollTo().performClick()
            ready()
            val today = vm.today.toString()
            val priorMonth = YearMonth.from(vm.today).minusMonths(1)
            saveGroceries(450, "Private groceries")
            save("expenses", mapOf("description" to "Private ride", "category" to "Transportation", "date" to today, "amount" to 80.0))
            save("expenses", mapOf("description" to "Earlier groceries", "category" to "Shopping",
                "date" to priorMonth.atDay(4).toString(), "amount" to 75.0))
            save("income", mapOf("name" to "Private pay", "date" to today, "amountPaise" to 150_000L))
            save("budgets", mapOf("category" to "Shopping", "limit" to 1_000.0))
            save("holdings", mapOf("name" to "Private savings", "kind" to "Savings", "asOf" to today, "amountPaise" to 52_000L))

            verifyAssistant("₹530", "₹840")
            openCalendar("₹530")
            rule.onNodeWithText("2 expenses").performScrollTo().assertIsDisplayed()
            calendarExpense("Private groceries")

            openReports()
            rule.onNodeWithText("₹530").assertExists()
            rule.onNodeWithContentDescription("Previous report period").performClick()
            waitForText("₹75")
            rule.onNodeWithText("Current month").performClick()
            waitForText("₹530")
            nextInsight()
            rule.onNodeWithText("Where it went").assertIsDisplayed()
            nextInsight()
            rule.onNodeWithText("Budget check-in").assertIsDisplayed()
            rule.onNodeWithText("₹450 of ₹1,000").assertExists()
            nextInsight()
            rule.onNodeWithText("Cash left after recorded expenses").assertIsDisplayed()
            rule.onNodeWithText("₹970").assertExists()
            chooseCadence("Quarterly")
            waitForText(ReportCadence.Quarterly.containing(YearMonth.from(vm.today)).title)
            chooseCadence("Yearly")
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
            saveGroceries(840, "Cloud groceries")
            verifyAssistant("₹840", "₹530")
            openCalendar("₹840")
            calendarExpense("Cloud groceries")
            rule.onNodeWithText("Private groceries").assertDoesNotExist()
            openReports()
            rule.onNodeWithText("₹840").assertExists()
            rule.onNodeWithText("₹530").assertDoesNotExist()
            chooseCadence("Quarterly")
            waitForText("₹840")
            chooseCadence("Yearly")
            waitForText("₹840")

            rule.runOnIdle { vm.exit() }
            rule.onNodeWithText("Use on this device").performScrollTo().performClick()
            ready()
            verifyAssistant("₹530", "₹840")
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
