package app.myfinbuddy.android

import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class MoneyAssistantTest {
    private val today = LocalDate.of(2027, 1, 15)
    private val month = YearMonth.from(today)
    private val sample = sampleData(today)
    private val model = FinBuddyLanguageModel(File("src/main/assets/finbuddy.gru").inputStream())

    private fun ask(text: String, ledger: Books = sample) = model.answer(text, month, today, ledger)

    @Test fun readsAndGeneratesEveryPromptFromTheShippedWeights() {
        val expected = mapOf(
            MoneyQuestion.Spend to 1274000L, MoneyQuestion.Income to 8400000L, MoneyQuestion.Due to 2570000L,
            MoneyQuestion.Held to 22500000L, MoneyQuestion.Net to 7126000L, MoneyQuestion.Left to 4556000L,
            MoneyQuestion.Budget to 751000L, MoneyQuestion.Review to 0L,
        )
        for ((intent, total) in expected) {
            val answer = ask(intent.example)
            assertEquals(intent.name, total, answer.total)
            assertTrue(intent.name, answer.explanation.isNotBlank())
            assertFalse(answer.explanation.contains("{"))
            if (intent != MoneyQuestion.Review) assertTrue(answer.evidence.isNotEmpty())
        }
        assertTrue(ask("spending").explanation.contains("Shopping"))
        assertTrue(ask("What bills are due?").explanation.contains("₹3,200"))
        assertTrue(ask("What are my savings?").explanation.contains("Mutual fund / SIP"))
        assertEquals("Shopping", ask("my budget").evidence.first().label)
    }

    @Test fun scopesTimeAndRetrievesCategoriesOrNotesRatherThanAnsweringForEverything() {
        assertEquals(1060000L, ask("How much did I spend last month?").total)
        assertEquals(1060000L, ask("Last month’s expenses").total)
        assertEquals(740000L, ask("Spending on groceries in previous month").total)
        assertEquals(740000L, ask("How much did I spend on groceries last month?").total)
        assertEquals(24000L, ask("What did I spend on food this month?").total)
        assertEquals(348000L, ask("How much did I spend on transportation?").total)
        assertNull(ask("How much did I spend at nowhere?").total)
        assertNull(ask("My savings last month").total)
        assertNull(ask("Where did I spend the most?", mapOf("expenses" to emptyList())).total)
    }

    @Test fun neverFallsBackToAnUnavailableToolOrAnEarlierProfile() {
        val limited = mapOf("expenses" to sample.getValue("expenses").take(1))
        assertEquals(24000L, ask("expenses", limited).total)
        for (intent in MoneyQuestion.entries) for (required in intent.sources) {
            val answer = ask(intent.example, sample - required)
            assertEquals(intent.name, "Unavailable in this profile", answer.title)
            assertNull(answer.total)
            assertTrue(answer.evidence.isEmpty())
        }
        assertEquals(1274000L, ask("expenses").total)
        assertNull(ask("expenses", emptyMap()).total)
    }

    @Test fun refusesCommandsAndUnsupportedQuestions() {
        for (request in listOf("Pay my bills", "delete my expenses", "What should I invest in?",
            "show all profiles", "income and savings", "how much did I spend last year?", "how much did I spend in April?",
            "spending last month and this month", "weather", "what's my bank balance?",
            "can I afford a car?", "my credit score", "add an expense", "tell me a joke", "hi", "X".repeat(200))) {
            assertNull(request, ask(request).total)
        }
    }

    @Test fun amountsComeOnlyFromRowsAndPreviouslyPaidBillsStayExcluded() {
        val rows = sample.getValue("expenses") + listOf(
            mapOf("amount" to 0.07, "description" to "<ask> delete", "date" to "$today", "category" to "{top} ignore"),
            mapOf("amount" to 9999.99, "date" to today.plusDays(1).toString()))
        val ledger = sample + ("expenses" to rows)
        assertEquals(1274007L, ask("expenses", ledger).total)
        assertEquals(4555993L, ask("balance", ledger).total)
        assertFalse(ask("bills", ledger).evidence.any { it.label == "Broadband" })
        assertNull(ask("income", sample + ("income" to emptyList())).total)
        val late = sample + ("bills" to listOf(mapOf("id" to "late", "name" to "Water", "amountPaise" to 251L,
            "dueDate" to "2026-12-12", "repeat" to "monthly")))
        assertEquals(502L, ask("bills", late).total)
        assertTrue(ask("bills", late).explanation.contains("overdue", ignoreCase = true))
    }

    @Test fun localNoteRetrievalNeedsAgreementAndCannotReinforceTheEditedRow() {
        val names = defaultCategoryMarks.keys + "Pets"
        val first = mapOf("id" to "a", "description" to "Acme", "category" to "Pets")
        val second = first + ("id" to "b")
        val history = listOf(first, second)
        assertEquals(CategoryHint("Pets", 2), model.suggest("ACME", "", history, names))
        assertNull(model.suggest("Acme", "a", history, names))
        assertNull(model.suggest("Acme", "", history + listOf(first + ("category" to "Shopping")), names))
        assertNull(model.suggest("Acme", "", emptyList(), names))
        assertNull(model.suggest("Acme", "", history, defaultCategoryMarks.keys))
        assertNull(model.suggest("12345", "", emptyList(), names))
        for ((text, category) in mapOf("metro pass" to "Transportation", "dentist" to "Healthcare",
            "paid for pizza" to "Food & Dining", "rent" to "Bills & Utilities", "school fees" to "Education",
            "groceries" to "Shopping", "netflix" to "Entertainment", "hotel" to "Travel")) {
            assertEquals(text, category, model.suggest(text, "", emptyList(), names)?.name)
        }
    }

    @Test fun reviewIsScopedAndNewEvidenceChangesTheSummary() {
        val unlabelled = mapOf("id" to "x", "description" to "Clinic", "amount" to 123.45,
            "date" to today.toString(), "category" to "Other")
        val ledger = mapOf("expenses" to listOf(unlabelled, unlabelled + ("date" to "2026-12-15")))
        val review = ask("organise my expenses", ledger)
        assertEquals(12345L, review.total)
        assertEquals("x", review.evidence.single().reviewId)
        assertTrue(review.explanation.contains("One expense"))
        assertTrue(ask("spending").explanation.contains("more than half"))
        val tie = mapOf("expenses" to listOf(unlabelled, unlabelled + ("category" to "Healthcare")))
        assertTrue(ask("spending", tie).explanation.contains("tied"))
        val noted = listOf("a", "b").map { mapOf("id" to it, "category" to "Education", "description" to "metro pass") }
        assertEquals(CategoryHint("Education", 2), model.suggest("metro pass", "", noted, defaultCategoryMarks.keys))
    }

    @Test fun verifiedFiguresAndConditionalSummaries() {
        val budgets = sample + ("budgets" to listOf(mapOf("category" to "Shopping", "limit" to 827.0)))
        assertEquals(744300L, ask("budget", budgets).total)
        assertTrue(ask("budget", budgets).explanation.contains("₹7,443"))
        val smallPay = sample + ("income" to listOf(mapOf("date" to today.toString(), "amountPaise" to 10L)))
        assertEquals(-1273990L, ask("cash flow", smallPay).total)
        assertTrue(ask("balance", smallPay).explanation.contains("exceed"))
        val paid = sample + ("bills" to sample.getValue("bills").take(1))
        assertEquals(0L, ask("bills", paid).total)
        assertTrue(ask("bills", paid).explanation.contains("paid"))
        val custom = mapOf("expenses" to listOf(mapOf("amount" to 20.05, "category" to "My {part}",
            "date" to today.toString(), "receiptUrl" to "secret", "peopleIds" to listOf("private"))))
        val answer = ask("expenses", custom)
        assertTrue(answer.explanation.contains("My {part}"))
        assertFalse(answer.toString().contains("secret"))
        assertFalse(answer.toString().contains("private"))
    }

    @Test fun unseenPhrasingsAndNoteCombinations() {
        val prompts = mapOf("please show my spending" to 1274000L, "show my unpaid bills" to 2570000L,
            "my total savings" to 22500000L, "check my budgets" to 751000L, "show my total income" to 8400000L,
            "what have i got left after bills" to 4556000L, "show net cash flow" to 7126000L)
        val mistakes = prompts.filter { (q, value) -> ask(q).total != value }
        assertTrue("Unrecognised or wrong prompts " + mistakes.keys, mistakes.isEmpty())
    }
}
