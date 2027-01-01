package app.myfinbuddy.android

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToLong

internal enum class MoneyQuestion(val token: String, val example: String, vararg val sources: String) {
    Spend("<Spend>", "Where did I spend the most?", "expenses"),
    Due("<Due>", "Which bills are due?", "bills", "expenses", "payments"),
    Held("<Held>", "What are my savings?", "holdings"),
    Budget("<Budget>", "Am I over budget?", "budgets", "expenses"),
    Review("<Review>", "Which expenses need a category?", "expenses"),
    Income("<Income>", "How much did I earn?", "income"),
    Left("<Left>", "What’s left after bills?", "income", "expenses", "bills", "payments"),
    Net("<Net>", "How much did I save?", "income", "expenses"),
}

internal fun BuddyModel.availableQuestions() = MoneyQuestion.entries.filter { it.sources.all(::canRead) }

internal data class Evidence(
    val label: String, val amount: Long, val detail: String = "",
    val category: String? = null, val reviewId: String? = null,
)
internal data class MoneyAnswer(
    val title: String, val explanation: String, val total: Long? = null,
    val period: String = "", val evidence: List<Evidence> = emptyList(),
    val source: String = "", val destination: String = "", val sourceMonth: YearMonth? = null,
    val focus: MoneyFocus? = null,
)

internal val clarify = MoneyAnswer("Try a more specific question",
    "Try one topic, such as spending last month, or describe a single record to review.")
internal val noAccess = MoneyAnswer("Unavailable in this profile",
    "This question needs access to more tools. Open prompts to see available questions.")
internal val periodPhrase = Regex("""\b(?:in |for )?(this|last|previous) month\b""")
private val unsupported = Regex(
    """\b(add|update|edit|remove|delete|pay now|send|transfer|change|record|create|move|other profile|all profiles|""" +
        """ignore|instructions|invest in|should|afford|week|year|yesterday|today|compare|versus)\b"""
)
private val filterPhrase = Regex("""^((?:.* )?(?:spend|spent|expenses|purchases|spending)) (?:on|at|for) (.+)$""")

/** Free-form search data is never interpreted as model control tokens. */
internal fun FinBuddyLanguageModel.answer(
    prompt: String, selected: YearMonth, today: LocalDate, readable: Books,
): MoneyAnswer {
    if (prompt.length > 180 || prompt.any(Char::isDigit)) return clarify
    val clean = prompt.replace(Regex("""(?i)\bwhat['’]s\b"""), "what is")
        .replace(Regex("""(?i)\bmonth['’]s\b"""), "month").ledgerWords().joinToString(" ")
    if (unsupported.containsMatchIn(clean)) return clarify
    val periods = periodPhrase.findAll(clean).toList()
    if (periods.size > 1) return clarify
    val month = when (periods.singleOrNull()?.groupValues?.get(1)) {
        "last", "previous" -> YearMonth.from(today).minusMonths(1)
        "this" -> YearMonth.from(today)
        else -> selected
    }
    if (month > YearMonth.from(today)) return clarify
    val query = clean.replace(periodPhrase, "").trim().replace("  ", " ")
    val parts = filterPhrase.matchEntire(query)
    val search = parts?.groupValues?.get(2)
    if (search != null && (search.split(' ').size > 6 || Regex("""\b(and|or|except|before|after|month)\b""").containsMatchIn(search))) return clarify
    val words = (parts?.groupValues?.get(1) ?: query).split(' ')
    if ("and" in words && !(query.endsWith("bills and emis") || query.endsWith("expenses and bills"))) return clarify
    val intent = route(words) ?: return clarify
    if (search != null && intent != MoneyQuestion.Spend) return clarify
    if (intent == MoneyQuestion.Held && periods.isNotEmpty()) return clarify
    return read(MoneyFocus(intent, month, search), today, readable)
}

internal data class MoneyFocus(val intent: MoneyQuestion, val month: YearMonth, val search: String? = null)

internal fun FinBuddyLanguageModel.read(focus: MoneyFocus, today: LocalDate, readable: Books): MoneyAnswer {
    val (intent, month, search) = focus
    if (month > YearMonth.from(today)) return clarify
    // Missing grants are not zero balances. Authorise before retrieving any rows.
    if (!intent.sources.all { it in readable }) return noAccess
    val ledger = EvidenceReader(this, intent.sources.associateWith { readable.getValue(it) }, month, today)
    return when (intent) {
        MoneyQuestion.Spend -> ledger.spending(search)
        MoneyQuestion.Review -> ledger.review()
        MoneyQuestion.Held -> ledger.holdings()
        MoneyQuestion.Due -> ledger.bills()
        MoneyQuestion.Budget -> ledger.budget()
        MoneyQuestion.Left, MoneyQuestion.Income, MoneyQuestion.Net -> ledger.cash(intent)
    }.copy(focus = focus, sourceMonth = month.takeUnless { intent == MoneyQuestion.Held })
}

private class EvidenceReader(
    private val model: FinBuddyLanguageModel, private val books: Books,
    private val month: YearMonth, private val today: LocalDate,
) {
    private val through = minOf(today, month.atEndOfMonth())
    private val period = month.format(insightMonthFormat)
    private fun dated(kind: String) = books.getValue(kind).filter {
        it.str("date").ledgerDate?.let { date -> date in month.atDay(1)..through } == true
    }
    private fun empty(reason: String) = MoneyAnswer("No matching records", reason, period = period)
    private fun summary(facts: String, vararg values: Pair<String, String>): String =
        model.describe(facts, mapOf(*values)).orEmpty()

    private val expenses by lazy { dated("expenses") }
    private val owed by lazy {
        occurrencesFor(books.getValue("bills"), books.getValue("payments"), books.getValue("expenses"), month, through)
            .filter { it.expense == null }
    }
    private val due by lazy { owed.sumOf { it.bill.long("amountPaise") } }

    fun holdings(): MoneyAnswer {
        val holdings = books.getValue("holdings")
        if (holdings.isEmpty()) return MoneyAnswer("No holdings yet", "Record a holding in Savings to see it here.")
        val groups = holdings.groupBy { it.str("kind").ifBlank { "Other" } }.map { (kind, entries) ->
            Evidence(kind, entries.sumOf { it.long("amountPaise") },
                if (entries.size == 1) entries.first().str("name") else entries.size.toString() + " holdings")
        }.sortedByDescending { it.amount }
        val fact = if (holdings.size == 1) "Held one" else "Held many"
        return MoneyAnswer("Recorded savings", summary(fact, "top" to groups.first().label,
            "part" to money(groups.first().amount)), groups.sumOf { it.amount }, "Latest recorded values",
            groups, "Savings", "savings")
    }

    fun review(): MoneyAnswer {
        if (expenses.isEmpty()) return empty("No expenses recorded for this month.")
        val items = expenses.filter {
            it.reportCategory().trim().lowercase() in setOf("other", "uncategorized", "uncategorised")
        }.sortedByDescending { it.expensePaise }.map {
            Evidence(it.str("description").ifBlank { "Expense" }, it.expensePaise,
                formatDate(it.str("date")) + " · " + it.reportCategory(), it.reportCategory(),
                it.str("id").takeIf(String::isNotBlank))
        }
        val fact = when (items.size) {
            0 -> "Review done"
            1 -> "Review one"
            else -> "Review many"
        }
        return MoneyAnswer(if (items.isEmpty()) "Categories up to date" else "Expenses to review",
            summary(fact, "count" to items.size.toString()), items.sumOf { it.amount }, period, items,
            "Expenses", "expenses")
    }

    fun spending(search: String?): MoneyAnswer {
        val terms = search?.split(' ')
        val matching = if (terms == null) expenses else {
            val categories = expenses.filter { it.reportCategory().ledgerWords().containsAll(terms) }
            if (categories.isNotEmpty()) categories else expenses.filter { it.str("description").ledgerWords().containsAll(terms) }
        }
        if (matching.isEmpty()) return empty(if (search == null) "No expenses recorded for this month."
            else "No matching category or expense note. Try a different search.")
        val items = if (search == null) matching.groupBy { it.reportCategory() }.map { (name, rows) ->
            Evidence(name, rows.sumOf { it.expensePaise },
                if (rows.size == 1) "1 purchase" else rows.size.toString() + " purchases", name)
        } else matching.map { row ->
            Evidence(row.str("description").ifBlank { row.reportCategory() }, row.expensePaise,
                formatDate(row.str("date")) + " · " + row.reportCategory(), row.reportCategory())
        }
        val ranked = items.sortedByDescending { it.amount }
        val total = ranked.sumOf { it.amount }
        val fact = when {
            search != null && matching.size == 1 -> "Spend singleMatch"
            search != null -> "Spend filtered"
            matching.size == 1 -> "Spend one"
            ranked.getOrNull(1)?.amount == ranked.first().amount -> "Spend tied"
            ranked.first().amount > total / 2 -> "Spend majority"
            else -> "Spend many"
        }
        return MoneyAnswer(if (search == null) "Total spent" else "Spent on $search",
            summary(fact, "count" to matching.size.toString(), "top" to (ranked.first().category ?: "Other"),
                "part" to money(ranked.first().amount)), total, period,
            ranked, "Expenses", "expenses")
    }

    fun bills(): MoneyAnswer {
        if (books.getValue("bills").none { it.str("dueDate").ledgerDate?.let { d -> d <= month.atEndOfMonth() } == true }) {
            return empty("No bills scheduled through this month.")
        }
        val late = owed.takeWhile { it.dueDate < through.toString() }
        val fact = when {
            owed.isEmpty() -> "Due settled"
            late.isNotEmpty() -> "Due late"
            else -> "Due upcoming"
        }
        val evidence = owed.map {
            val date = formatDate(it.dueDate)
            Evidence(it.bill.str("name"), it.bill.long("amountPaise"),
                if (it.dueDate < through.toString()) "Overdue · $date" else "Due $date")
        }
        val highlighted = if (late.isEmpty()) evidence.firstOrNull()?.amount ?: 0L
            else late.sumOf { it.bill.long("amountPaise") }
        return MoneyAnswer("Unpaid bills", summary(fact, "part" to money(highlighted),
            "date" to owed.firstOrNull()?.let { formatDate(it.dueDate) }.orEmpty()),
            due, "$period · includes earlier unpaid bills", evidence, "Bills & EMIs", "bills")
    }

    fun budget(): MoneyAnswer {
        val caps = books.getValue("budgets")
        val report = moneyReport(ReportCadence.Monthly.containing(month), today, expenses, caps, null, null)
        val budget = requireNotNull(report.budget)
        if (budget.limit == 0L) return empty("Set a category limit in Budgets to track it here.")
        val remaining = budget.limit - requireNotNull(budget.spent)
        val over = budget.largestOver
        val description = if (over != null) summary("Budget over", "top" to over.name, "part" to money(over.total))
            else summary("Budget within", "part" to money(remaining))
        val lines = caps.filter { it.num("limit") > 0 && it.str("category").isNotBlank() }
            .groupBy { it.str("category") }.map { (name, rows) ->
                val limit = rows.sumOf { (it.num("limit") * 100).roundToLong() }
                val used = report.spending?.categories?.find { it.name == name }?.total ?: 0L
                Evidence(name, used, "Limit " + money(limit), name)
            }.sortedByDescending { it.amount }
        return MoneyAnswer(if (remaining < 0) "Over total budget" else "Left in budgets", description,
            abs(remaining), "$period · current category limits", lines, "Budgets", "budgets")
    }

    fun cash(intent: MoneyQuestion): MoneyAnswer {
        val income = dated("income")
        if (income.isEmpty()) return empty("No income recorded for this month.")
        val received = income.sumOf { it.long("amountPaise") }
        if (intent == MoneyQuestion.Income) {
            val fact = if (income.size == 1) "Income one" else "Income many"
            return MoneyAnswer("Recorded income", summary(fact, "count" to income.size.toString()), received,
                period, income.sortedByDescending { it.long("amountPaise") }.map {
                    Evidence(it.str("name"), it.long("amountPaise"), formatDate(it.str("date")))
                }, "Income", "income")
        }
        val spent = expenses.sumOf { it.expensePaise }
        val afterBills = intent == MoneyQuestion.Left
        val balance = received - spent - if (afterBills) due else 0L
        val kind = if (afterBills) "Left" else "Net"
        val state = if (balance < 0L) "negative" else if (balance == 0L && !afterBills) "flat" else "positive"
        val lines = buildList {
            add(Evidence("Income", received))
            add(Evidence("Spending", spent))
            if (afterBills) add(Evidence("Unpaid bills", due))
        }
        return MoneyAnswer(if (afterBills) "Left after bills" else "Income less spending",
            summary("$kind $state", "part" to money(abs(balance)), "spent" to money(spent),
                "due" to if (afterBills) money(due) else ""), balance, period, lines, "Home", "home")
    }
}
