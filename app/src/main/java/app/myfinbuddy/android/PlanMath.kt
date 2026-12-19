package app.myfinbuddy.android

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit.MONTHS
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.ln1p
import kotlin.math.roundToLong

// Keep the same upper bound as the web planner. An unrepresentable estimate is not zero.
private const val MAX_ESTIMATE = 9_007_199_254_740_991L

internal data class DepositEstimate(
    val count: Long, val principal: Long?, val interest: Long?, val value: Long?
)

internal data class GoalEstimate(
    val saved: Long, val future: Long?, val past: Long?, val interest: Long?,
    val value: Long?, val gap: Long?, val extraMonthly: Long?, val missing: Boolean
)

internal fun planMonth(raw: String): YearMonth? =
    if (raw.length == 7) runCatching { YearMonth.parse(raw) }.getOrNull() else null

@Suppress("UNCHECKED_CAST")
internal fun Rec.planRows(key: String): List<Rec> =
    (this[key] as? List<*>)?.mapNotNull { it as? Rec }.orEmpty()

private fun Long?.plusAmount(other: Long?): Long? =
    if (this == null || other == null || other !in 0..(MAX_ESTIMATE - this)) null else this + other

/** Beginning-of-month deposits. Only the RD instrument compounds quarterly. */
internal fun depositEstimate(
    row: Rec,
    from: YearMonth,
    through: YearMonth,
    recordedThrough: YearMonth? = null
): DepositEstimate {
    val invalid = DepositEstimate(0, null, null, null)
    val first = planMonth(row.str("startMonth")) ?: return invalid
    val end = planMonth(row.str("endMonth")) ?: through
    val start = maxOf(first, from, recordedThrough?.plusMonths(1) ?: first)
    val count = (MONTHS.between(start, minOf(through, end)) + 1).coerceAtLeast(0)
    val amount = row.long("monthlyPaise")
    val rate = row.num("annualRate")
    if (amount !in 1..100_000_000_000L || rate !in 0.0..2.0) return invalid
    val principal = (amount * count).takeIf { it <= MAX_ESTIMATE }
    val logRate = if (row.str("type") == "RD") ln1p(rate / 4) / 3 else ln1p(rate) / 12
    val value = if (count == 0L || logRate == 0.0) principal else {
        val future = amount * (expm1(count * logRate) / expm1(logRate)) * exp(logRate)
        future.takeIf { it.isFinite() && it <= MAX_ESTIMATE }?.roundToLong()
    }
    val interest = if (value != null && principal != null) value - principal else null
    return DepositEstimate(count, principal, interest, value)
}

internal fun goalEstimate(
    goal: Rec, holdings: List<Rec>, schedules: List<Rec>, month: YearMonth,
    through: YearMonth = planMonth(goal.str("targetMonth")) ?: month
): GoalEstimate {
    val byId = holdings.associateBy { it.str("id") }
    var missing = false
    val saved = goal.planRows("allocations").sumOf { share ->
        val holding = byId[share.str("holdingId")]
        if (holding == null) missing = true
        (holding?.long("amountPaise") ?: 0L) * share.long("basisPoints") / 10000L
    }
    var future: Long? = 0
    var past: Long? = 0
    var interest: Long? = 0
    schedules.filter { it.str("goalId") == goal.str("id") }.forEach { row ->
        val rest = depositEstimate(row, month, through, planMonth(row.str("balanceThroughMonth")))
        val all = if (row.flag("includePastInstalments")) {
            depositEstimate(row, planMonth(row.str("startMonth")) ?: month, through)
        } else rest
        future = future.plusAmount(rest.principal)
        past = past.plusAmount(
            if (all.principal == null || rest.principal == null) null
            else all.principal - rest.principal
        )
        interest = interest.plusAmount(all.interest)
    }
    val value = saved.plusAmount(future).plusAmount(past).plusAmount(interest)
    val gap = value?.let { (goal.long("targetPaise") - it).coerceAtLeast(0) }
    val count = MONTHS.between(month, through) + 1
    val extra = if (gap != null && count > 0L) (gap + count - 1) / count else null
    return GoalEstimate(saved, future, past, interest, value, gap, extra, missing)
}

internal data class SpendingPeriod(
    val items: List<Rec>, val daily: List<Long>, val categories: Map<String, Long>,
    val comparisonDays: Int, val change: Long?
) {
    val total = daily.sum()
}

internal fun Rec.expensePaise(): Long = (num("amount") * 100).roundToLong()

/** Compare like-for-like dates, including when the previous calendar month was shorter. */
internal fun spendingPeriod(expenses: List<Rec>, month: YearMonth, today: LocalDate): SpendingPeriod {
    val now = YearMonth.from(today)
    val days = when {
        month == now -> today.dayOfMonth
        month > now -> 0
        else -> month.lengthOfMonth()
    }
    val previous = month.minusMonths(1)
    val commonDays = minOf(previous.lengthOfMonth(), days)
    val daily = MutableList(days) { 0L }
    val categories = mutableMapOf<String, Long>()
    val rows = mutableListOf<Rec>()
    var prior: Long? = null
    for (expense in expenses) {
        val iso = expense.str("date")
        val day = iso.take(10).substringAfterLast('-').toIntOrNull() ?: continue
        val value = expense.expensePaise()
        if (iso.startsWith("$month-") && day in 1..days) {
            rows.add(expense)
            daily[day - 1] += value
            val category = expense.str("category").ifBlank { "Other" }
            categories[category] = (categories[category] ?: 0L) + value
        } else if (iso.startsWith("$previous-") && day in 1..commonDays) {
            prior = (prior ?: 0L) + value
        }
    }
    return SpendingPeriod(rows, daily, categories, commonDays, prior?.let { daily.take(commonDays).sum() - it })
}
