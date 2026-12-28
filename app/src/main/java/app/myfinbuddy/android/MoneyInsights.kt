package app.myfinbuddy.android

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit.DAYS
import java.time.temporal.ChronoUnit.MONTHS
import java.time.temporal.TemporalAdjusters.next
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

internal val insightMonthFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val shortMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

private fun List<Rec>.expensesByDay(range: ClosedRange<LocalDate>): Map<LocalDate, List<Rec>> =
    mapNotNull { row -> row.str("date").ledgerDate?.takeIf { it in range }?.let { it to row } }
        .groupBy({ it.first }, { it.second })

internal data class ExpenseDay(val date: LocalDate, val expenses: List<Rec>) {
    val total = expenses.sumOf { it.expensePaise }
}

internal data class NoExpenseStreak(val start: LocalDate, val days: Int) {
    val end: LocalDate get() = start.plusDays(days.toLong() - 1)
}

private fun longestNoExpenseStreak(
    first: LocalDate,
    through: LocalDate,
    occupied: Set<LocalDate>,
): NoExpenseStreak? {
    var date = first
    var length = 0
    var best: NoExpenseStreak? = null
    while (date <= through) {
        length = if (date in occupied) 0 else length + 1
        if (length > (best?.days ?: 0)) {
            best = NoExpenseStreak(date.minusDays(length.toLong() - 1), length)
        }
        date = date.plusDays(1)
    }
    return best
}

internal data class ExpenseCalendar(
    val month: YearMonth,
    val days: List<ExpenseDay>,
    val streak: NoExpenseStreak?,
) {
    val total = days.sumOf { it.total }

    fun selection(picked: LocalDate?, today: LocalDate): ExpenseDay =
        days.firstOrNull { it.date == picked && (it.date <= today || it.expenses.isNotEmpty()) }
            ?: days.lastOrNull { it.date <= today && it.expenses.isNotEmpty() }
            ?: days.firstOrNull { it.date == today }
            ?: days.first()
}

internal fun expenseCalendar(rows: List<Rec>, month: YearMonth, today: LocalDate): ExpenseCalendar {
    val first = month.atDay(1)
    val end = month.atEndOfMonth()
    val groups = rows.expensesByDay(first..end)
    val days = (1..month.lengthOfMonth()).map { day ->
        val date = month.atDay(day)
        val purchases = groups[date].orEmpty().sortedByDescending { it.str("createdAt") }
        ExpenseDay(date, purchases)
    }
    return ExpenseCalendar(month, days, longestNoExpenseStreak(first, minOf(end, today), groups.keys))
}

internal enum class ReportCadence(val label: String, val unit: String, val months: Long) {
    Monthly("Monthly", "month", 1),
    Quarterly("Quarterly", "quarter", 3),
    Yearly("Yearly", "year", 12);

    fun containing(month: YearMonth): ReportPeriod {
        val offset = (month.monthValue - 1) % months
        return ReportPeriod(this, month.minusMonths(offset))
    }
}

internal data class ReportPeriod(val cadence: ReportCadence, val firstMonth: YearMonth) {
    private val lastMonth = firstMonth.plusMonths(cadence.months - 1)
    val start: LocalDate get() = firstMonth.atDay(1)
    val end: LocalDate get() = lastMonth.atEndOfMonth()
    val title: String get() = when (cadence) {
        ReportCadence.Monthly -> firstMonth.format(insightMonthFormat)
        ReportCadence.Quarterly -> "Q${(firstMonth.monthValue + 2) / 3} · ${firstMonth.year}"
        ReportCadence.Yearly -> firstMonth.year.toString()
    }
    val monthRangeLabel: String get() = "${firstMonth.format(shortMonth)} – ${lastMonth.format(shortMonth)}"

    fun shift(direction: Long): ReportPeriod = cadence.containing(firstMonth.plusMonths(direction * cadence.months))
}

internal data class CategorySpend(val name: String, val total: Long) {
    fun reduction(percent: Int): Long = BigDecimal.valueOf(total)
        .multiply(BigDecimal.valueOf(percent.toLong(), 2))
        .setScale(0, RoundingMode.HALF_UP).longValueExact()
}
internal data class SpendingBucket(
    val start: LocalDate,
    val end: LocalDate,
    val total: Long,
    val topCategory: CategorySpend?,
)
internal data class ReportSpending(
    val total: Long,
    val count: Int,
    val dailyAverage: Long,
    val comparison: SpendingComparison?,
    val categories: List<CategorySpend>,
    val trend: List<SpendingBucket>,
    val busiestDay: ExpenseDay?,
    val days: Map<LocalDate, ExpenseDay>,
    val streak: NoExpenseStreak?,
) {
    val spendingDays get() = days.size
}

internal data class SpendingComparison(
    val difference: Long,
    val matchedDays: Int?,
    val changes: List<CategorySpend>,
)

internal data class BudgetUsage(val name: String, val spent: Long, val limit: Long)
internal data class ReportBudget(
    val limit: Long,
    val months: Int,
    val spent: Long?,
    val outsideBudget: Long?,
    val categoriesOver: Int,
    val largestOver: CategorySpend?,
    val closestToLimit: BudgetUsage?,
    val dailyRoom: Long?,
)
internal data class ReportSavings(val recorded: Long?, val inPeriod: Long?, val inPeriodCount: Int)
internal data class ReportCash(val income: Long?, val cashLeft: Long?) {
    val leftPerHundred: Long? get() = if (income != null && income > 0 && cashLeft != null) {
        (100.0 * cashLeft / income).roundToLong()
    } else null
}
internal data class MoneyReport(
    val through: LocalDate,
    val spending: ReportSpending?,
    val budget: ReportBudget?,
    val cash: ReportCash?,
    val savings: ReportSavings?,
)

/** Only pass a dataset once the active profile grants read access to it. */
internal fun moneyReport(
    period: ReportPeriod,
    today: LocalDate,
    expenses: List<Rec>?,
    budgets: List<Rec>?,
    income: List<Rec>?,
    holdings: List<Rec>?,
): MoneyReport {
    val through = minOf(today, period.end)
    val range = period.start..through
    val spending = expenses?.let { reportSpending(it, period, through) }
    val months = (MONTHS.between(period.firstMonth, YearMonth.from(through)) + 1).toInt().coerceAtLeast(0)
    val remainingDays = if (period.cadence == ReportCadence.Monthly) DAYS.between(through, period.end) else 0L
    val budget = budgets?.let { reportBudget(it, months, spending, remainingDays) }
    val cash = income?.let { rows ->
        val received = rows.filter { it.str("date").ledgerDate?.let { day -> day in range } == true }
            .takeIf { it.isNotEmpty() }?.sumOf { it.long("amountPaise") }
        ReportCash(received, if (received != null && spending != null) received - spending.total else null)
    }
    val savings = holdings?.let { rows ->
        val dated = rows.filter { it.str("asOf").ledgerDate?.let { day -> day in range } == true }
        ReportSavings(
            recorded = rows.takeIf { it.isNotEmpty() }?.sumOf { it.long("amountPaise") },
            inPeriod = dated.takeIf { it.isNotEmpty() }?.sumOf { it.long("amountPaise") },
            inPeriodCount = dated.size,
        )
    }
    return MoneyReport(through, spending, budget, cash, savings)
}

internal fun Rec.reportCategory() = str("category").ifBlank { "Uncategorized" }

private fun categoryTotals(rows: List<Rec>) =
    rows.groupBy { it.reportCategory() }.mapValues { (_, entries) -> entries.sumOf { it.expensePaise } }

private fun rankedCategories(rows: List<Rec>) = categoryTotals(rows)
    .map { (category, total) -> CategorySpend(category, total) }
    .sortedWith(compareByDescending<CategorySpend> { it.total }.thenBy { it.name })

private fun reportSpending(expenses: List<Rec>, period: ReportPeriod, through: LocalDate): ReportSpending {
    val elapsedDays = (DAYS.between(period.start, through) + 1).coerceAtLeast(0)
    val days = expenses.expensesByDay(period.start..through).mapValues { (date, entries) -> ExpenseDay(date, entries) }
    val rows = days.values.flatMap { it.expenses }
    val total = days.values.sumOf { it.total }
    val categories = rankedCategories(rows)
    val busiest = days.values.maxWithOrNull(compareBy<ExpenseDay> { it.total }.thenByDescending { it.date })
    val previous = period.shift(-1)
    val matchingDays = elapsedDays.takeIf { through < period.end && it > 0 }
        ?.let { minOf(it, DAYS.between(previous.start, previous.end) + 1) }
    val previousThrough = matchingDays?.let { previous.start.plusDays(it - 1) } ?: previous.end
    val currentThrough = matchingDays?.let { period.start.plusDays(it - 1) } ?: through
    val current = days.values.filter { it.date <= currentThrough }
    val prior = expenses.expensesByDay(previous.start..previousThrough).values.flatten()
    val comparison = if (current.isNotEmpty() && prior.isNotEmpty()) {
        // Compute both sides from the matched windows, including categories that disappeared.
        val before = categoryTotals(prior)
        val after = categoryTotals(current.flatMap { it.expenses })
        val changes = (before.keys + after.keys).map { name ->
            CategorySpend(name, (after[name] ?: 0L) - (before[name] ?: 0L))
        }.filter { it.total != 0L }
            .sortedWith(compareByDescending<CategorySpend> { abs(it.total) }.thenBy { it.name })
        SpendingComparison(changes.sumOf { it.total }, matchingDays?.toInt(), changes)
    } else null
    return ReportSpending(
        total = total,
        count = rows.size,
        dailyAverage = if (elapsedDays > 0) (total.toDouble() / elapsedDays).roundToLong() else 0L,
        comparison = comparison,
        categories = categories,
        trend = spendingTrend(period, through, days),
        busiestDay = busiest,
        days = days,
        streak = if (rows.isEmpty()) null else longestNoExpenseStreak(period.start, through, days.keys),
    )
}

private fun spendingTrend(period: ReportPeriod, through: LocalDate, days: Map<LocalDate, ExpenseDay>) =
    buildList {
        var first = period.start
        while (first <= through) {
            val nextBucket = if (period.cadence == ReportCadence.Monthly) first.with(next(DayOfWeek.MONDAY))
                else YearMonth.from(first).plusMonths(1).atDay(1)
            val end = minOf(through, nextBucket.minusDays(1))
            val bucket = days.values.filter { it.date in first..end }
            val topCategory = rankedCategories(bucket.flatMap { it.expenses }).firstOrNull()
            add(SpendingBucket(first, end, bucket.sumOf { it.total }, topCategory))
            first = nextBucket
        }
    }

private fun reportBudget(rows: List<Rec>, months: Int, spending: ReportSpending?, remainingDays: Long): ReportBudget {
    val caps = rows.asSequence().filter { it.str("category").isNotBlank() && it.num("limit") > 0 }
        .groupBy { it.str("category") }
        .mapValues { (_, entries) -> entries.sumOf { (it.num("limit") * 100).roundToLong() } * months }
        .filterValues { it > 0 }
    val limit = caps.values.sum()
    val budgeted = spending?.categories?.mapNotNull { category ->
        caps[category.name]?.let { cap -> BudgetUsage(category.name, category.total, cap) }
    }
    val spent = budgeted?.sumOf { it.spent }
    val overages = budgeted.orEmpty().filter { it.spent > it.limit }
    val closest = budgeted?.filter { it.spent <= it.limit }?.maxByOrNull { it.spent.toDouble() / it.limit }
    return ReportBudget(
        limit = limit,
        months = months,
        spent = spent,
        outsideBudget = if (spent != null) spending.total - spent else null,
        categoriesOver = overages.size,
        largestOver = overages.maxByOrNull { it.spent - it.limit }?.let { CategorySpend(it.name, it.spent - it.limit) },
        closestToLimit = closest,
        dailyRoom = if (spent != null && spent < limit && remainingDays > 0) (limit - spent) / remainingDays else null,
    )
}
