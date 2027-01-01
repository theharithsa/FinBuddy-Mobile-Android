package app.myfinbuddy.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ConversationDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<FinBuddyActivity>()
    private fun tap(label: String) = rule.onNodeWithText(label).performScrollTo().performClick()
    private fun has(label: String) = rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty()
    private fun visible(label: String) {
        rule.waitUntil(25_000) { has(label) }
        rule.onAllNodesWithText(label).onFirst().performScrollTo().assertIsDisplayed()
    }
    private fun ask(prompt: String) {
        rule.onNode(hasSetTextAction()).performTextInput(prompt)
        rule.onNodeWithContentDescription("Ask FinBuddy now").performClick()
    }
    private fun sample(test: (BuddyModel) -> Unit) {
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)[BuddyModel::class.java] }
        tap("Explore sample household")
        try {
            tap("Ask FinBuddy")
            test(vm)
        } finally {
            rule.runOnIdle { vm.exit() }
        }
    }

    @Test fun libraryPrefillsButNeverSendsAWriteAndLeavesNoHiddenDraft() = sample { vm ->
        tap("All prompts")
        tap("Add ₹240 for lunch")
        rule.onNode(hasSetTextAction()).assertTextContains("Add ₹240 for lunch")
        rule.onNodeWithText("Review expense").assertDoesNotExist()
        rule.onNodeWithContentDescription("Clear question").performClick()
        tap("Where did I spend the most?")
        visible("From your records")
        rule.onNodeWithText("Prepare a record").assertDoesNotExist()
        rule.onNodeWithText("Which bills are due?").assertDoesNotExist()
        rule.onNodeWithContentDescription("Open prompts").performClick()
        tap("Set my food budget to ₹4,000")
        rule.onNodeWithContentDescription("Ask FinBuddy now").performClick()
        visible("Draft · Not saved")
        visible("Review budget")
        tap("Discard draft")
        visible("Draft discarded. Nothing was saved.")
        rule.onNodeWithText("Review budget").assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(6, vm.rows("expenses").size)
            assertEquals(4500.0, vm.rows("budgets").single { it.str("category") == "Food & Dining" }.num("limit"), 0.0)
        }
    }

    @Test fun followUpCorrectionCancellationAndFreshBalances() = sample { vm ->
        ask("How much did I spend on groceries?")
        visible("₹8,270")
        tap("Last month")
        visible("₹7,400")
        tap("Compare")
        visible("₹870")
        rule.onNodeWithContentDescription("Clear chat").performClick()
        rule.onNodeWithText("₹870").assertDoesNotExist()
        ask("I spent 200 on dentist")
        visible("Review expense")
        ask("Make it 325.50")
        visible("₹325.50")
        tap("Review expense")
        visible("Save expense")
        rule.runOnIdle { assertEquals(6, vm.rows("expenses").size) }
        rule.onNodeWithContentDescription("Close").performScrollTo().performClick()
        rule.waitUntil(8_000) { !has("Save expense") }
        tap("Discard draft")
        visible("Draft discarded. Nothing was saved.")
        rule.runOnIdle { assertEquals(6, vm.rows("expenses").size) }
        ask("Add 325.50 for dentist")
        visible("Review expense")
        tap("Review expense")
        tap("Save expense")
        rule.waitUntil(12_000) { !vm.busy && !has("Save expense") && vm.message == null }
        rule.runOnIdle {
            assertEquals(7, vm.rows("expenses").size)
            val expense = vm.rows("expenses").single { it.str("description") == "dentist" }
            assertEquals("Healthcare", expense.str("category"))
            assertEquals(32550L, expense.expensePaise)
        }
        rule.onNodeWithText("Review expense").assertDoesNotExist()
        ask("How much did I spend on healthcare?")
        visible("₹325.50")
        ask("Add 999 for travel")
        visible("Review expense")
        rule.onNodeWithContentDescription("Hide amounts").performClick()
        rule.onNodeWithText("Review expense").assertDoesNotExist()
        rule.onNodeWithContentDescription("Show amounts").performClick()
        rule.onNodeWithText("₹999").assertDoesNotExist()
    }

    @Test fun householdAndPlanningEditsUseNativeConfirmation() = sample { vm ->
        fun save(prompt: String, review: String, confirm: String, checkBefore: () -> Unit) {
            ask(prompt)
            visible(review)
            tap(review)
            visible(confirm)
            rule.runOnIdle(checkBefore)
            tap(confirm)
            rule.waitUntil(15_000) { !vm.busy && vm.message == null && !has(confirm) }
        }
        save("Record 5000 income from tutoring", "Review income", "Save income") {
            assertEquals(2, vm.rows("income").size)
        }
        rule.runOnIdle { assertEquals(500000L, vm.rows("income").single { it.str("name") == "tutoring" }.long("amountPaise")) }
        ask("Add monthly water bill 300")
        visible("When is it due? Say tomorrow or use a date like 2027-03-12.")
        save("Tomorrow", "Review bill", "Save schedule") { assertEquals(4, vm.rows("bills").size) }
        rule.runOnIdle {
            val row = vm.rows("bills").single { it.str("name") == "water" }
            assertEquals("monthly", row.str("repeat"))
            assertEquals(vm.today.plusDays(1).toString(), row.str("dueDate"))
            assertEquals(30000L, row.long("amountPaise"))
        }
        save("Set my food budget to 5100", "Review budget", "Save limit") {
            assertEquals(4500.0, vm.rows("budgets").single { it.str("category") == "Food & Dining" }.num("limit"), 0.0)
        }
        rule.runOnIdle { assertEquals(5100.0, vm.rows("budgets").single { it.str("category") == "Food & Dining" }.num("limit"), 0.0) }
        save("Add savings 5000 for holiday fund", "Review holding", "Save value") {
            assertEquals(3, vm.rows("holdings").size)
        }
        rule.runOnIdle { assertEquals(500000L, vm.rows("holdings").single { it.str("name") == "holiday fund" }.long("amountPaise")) }
        save("Mark Rent as paid", "Review payment", "Record as a new expense") { assertEquals(1, vm.rows("payments").size) }
        rule.runOnIdle { assertEquals(2, vm.rows("payments").size) }
        save("Categorise Chai and breakfast as Other", "Review category", "Save changes") {
            assertEquals("Food & Dining", vm.rows("expenses").single { it.str("id") == "breakfast" }.str("category"))
        }
        rule.runOnIdle { assertEquals("Other", vm.rows("expenses").single { it.str("id") == "breakfast" }.str("category")) }
    }

    @Test fun stoppingTheThinkingSquirrelRestoresTheUnsentPrompt() {
        assumeTrue(runBlocking { LocalChat(rule.activity.applicationContext).installed() })
        sample { vm ->
            val question = "What is an emergency fund?"
            ask(question)
            rule.waitUntil(5_000) { has("Stop reply") }
            rule.onNodeWithContentDescription("Preparing reply").performScrollTo().assertIsDisplayed()
            tap("Stop reply")
            rule.onNode(hasSetTextAction()).assertTextContains(question)
            rule.onNodeWithContentDescription("Preparing reply").assertDoesNotExist()
            rule.onNodeWithText("On-device AI · Check suggestions").assertDoesNotExist()
            rule.runOnIdle { assertEquals(6, vm.rows("expenses").size) }
        }
    }

    @Test fun optionalOpenEndedChatIsLocalAndCanBeCleared() {
        assumeTrue(runBlocking { LocalChat(rule.activity.applicationContext).installed() })
        sample { vm ->
            ask("What is an emergency fund?")
            visible("On-device AI · Check suggestions")
            ask("Give me an example of when to use it.")
            visible("On-device AI · Check suggestions")
            rule.onNodeWithText("What is an emergency fund?").assertExists()
            rule.onNodeWithContentDescription("Clear chat").performClick()
            rule.onNodeWithText("What is an emergency fund?").assertDoesNotExist()
            rule.runOnIdle { assertEquals(6, vm.rows("expenses").size) }
        }
    }
}
