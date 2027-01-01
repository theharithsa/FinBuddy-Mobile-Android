package app.myfinbuddy.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.YearMonth

@RunWith(AndroidJUnit4::class)
class MoneyAssistantDeviceTest {
    @get:Rule val rule = createAndroidComposeRule<FinBuddyActivity>()

    @Test fun assistantDoesNotRequestBackgroundModelDelivery() {
        val app = rule.activity
        @Suppress("DEPRECATION")
        val info = app.packageManager.getPackageInfo(app.packageName,
            android.content.pm.PackageManager.GET_PERMISSIONS or android.content.pm.PackageManager.GET_SERVICES)
        assertFalse("android.permission.FOREGROUND_SERVICE_DATA_SYNC" in info.requestedPermissions.orEmpty())
        assertFalse(info.services.orEmpty().any { it.name == "com.google.android.play.core.assetpacks.ExtractionForegroundService" })
    }

    @Test fun androidDecoderAndAsset() {
        val model = FinBuddyLanguageModel.load(rule.activity)
        val day = LocalDate.of(2027, 1, 2)
        for (intent in MoneyQuestion.entries) {
            val result = model.answer(intent.example, YearMonth.from(day), day, sampleData(day))
            assertNotNull(intent.name, result.total)
            assertTrue(intent.name, result.explanation.isNotBlank())
        }
    }

    private fun tap(label: String) = rule.onNodeWithText(label).performScrollTo().performClick()
    private fun visible(label: String) {
        rule.waitUntil(10_000) { rule.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodesWithText(label).onFirst().performScrollTo().assertIsDisplayed()
    }

    @Test fun asksOfflineAndClearsWhenHidden() {
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)[BuddyModel::class.java] }
        tap("Explore sample household")
        try {
            tap("Ask FinBuddy")
            tap("Where did I spend the most?")
            visible("₹12,740")
            visible("Shopping")
            rule.onNodeWithContentDescription("Hide amounts").performClick()
            rule.onNodeWithText("₹12,740").assertDoesNotExist()
            rule.onNodeWithText("Amounts hidden").assertExists()
            rule.onNodeWithContentDescription("Show amounts").performClick()
            rule.onNodeWithText("₹12,740").assertDoesNotExist()
            rule.onNode(hasSetTextAction()).performTextInput("How much did I spend on groceries last month?")
            rule.onNodeWithContentDescription("Ask FinBuddy now").performClick()
            visible("₹7,400")
            rule.onNodeWithText("Chai and breakfast").assertDoesNotExist()
            rule.onNodeWithContentDescription("Open prompts").performClick()
            tap("Which bills are due?")
            visible("₹25,700")
            rule.onNodeWithText("Broadband").assertDoesNotExist()
            rule.onNodeWithContentDescription("Open prompts").performClick()
            tap("What are my savings?")
            visible("₹2,25,000")
            rule.onNodeWithContentDescription("Back").performClick()
            rule.runOnIdle { assertEquals("home", vm.dest) }
            tap("Ask FinBuddy")
            rule.onNodeWithText("₹2,25,000").assertDoesNotExist()
            rule.onNode(hasSetTextAction()).performTextInput("delete my expenses")
            rule.onNodeWithContentDescription("Ask FinBuddy now").performClick()
            visible("Try a more specific question")
            rule.runOnIdle { assertEquals(6, vm.rows("expenses").size) }
        } finally {
            rule.runOnIdle { vm.exit() }
        }
    }

    @Test fun reviewsAnUncategorisedExpenseInTheOrdinaryEditor() {
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)[BuddyModel::class.java] }
        tap("Explore sample household")
        try {
            rule.runOnIdle {
                vm.save("expenses", mapOf("category" to "Other", "description" to "Dentist",
                    "amount" to 281.0, "date" to vm.today.toString(), "app" to "Cash"))
            }
            rule.waitUntil(10_000) { !vm.busy && vm.message == null }
            tap("Ask FinBuddy")
            rule.onNodeWithContentDescription("Open prompts").performClick()
            tap("Which expenses need a category?")
            visible("Expenses to review")
            tap("Dentist")
            visible("Use Healthcare")
            tap("Use Healthcare")
            rule.runOnIdle {
                assertEquals("Other", vm.rows("expenses").single { it.str("description") == "Dentist" }.str("category"))
            }
            tap("Save changes")
            rule.waitUntil(10_000) { vm.addExpense == null && !vm.busy && vm.message == null }
            rule.runOnIdle {
                val row = vm.rows("expenses").single { it.str("description") == "Dentist" }
                assertEquals("Healthcare", row.str("category"))
                assertEquals(28100L, row.expensePaise)
                assertEquals(7, vm.rows("expenses").size)
            }
            rule.onNodeWithContentDescription("Open prompts").performClick()
            tap("Which expenses need a category?")
            visible("Categories up to date")
        } finally {
            rule.runOnIdle { vm.exit() }
        }
    }

    @Test fun suggestionsAreDraftsUntilExplicitlySaved() {
        val vm = rule.runOnIdle { ViewModelProvider(rule.activity)[BuddyModel::class.java] }
        tap("Explore sample household")
        try {
            rule.onNodeWithContentDescription("Add expense").performClick()
            tap("5")
            tap("+ Note & details")
            rule.onNodeWithText("Note").performScrollTo().performTextInput("metro pass")
            visible("Use Transportation")
            rule.runOnIdle { assertEquals(6, vm.rows("expenses").size) }
            tap("Use Transportation")
            rule.runOnIdle { assertEquals(6, vm.rows("expenses").size) }
            tap("Save expense")
            rule.waitUntil(10_000) { vm.addExpense == null && !vm.busy }
            rule.runOnIdle {
                val row = vm.rows("expenses").single { it.str("description") == "metro pass" }
                assertEquals("Transportation", row.str("category"))
                assertEquals(500L, row.expensePaise)
            }
        } finally {
            rule.runOnIdle { vm.exit() }
        }
    }
}
