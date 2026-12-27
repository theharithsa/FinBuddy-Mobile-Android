package app.myfinbuddy.android

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class MoneyInsightsTest {
    private fun day(date: String): LocalDate = LocalDate.parse(date)
    private fun month(date: String): YearMonth = YearMonth.parse(date)

    private fun expense(date: String, amount: Double, category: String = "Home"): Rec =
        mapOf("date" to date, "amount" to amount, "category" to category)

    @Test
    fun calendarUsesSavedDatesGroupsPaiseAndSkipsFutureDaysInStreak() {
        val today = day("2024-02-10")
        val calendar = expenseCalendar(
            listOf(
                expense("2024-02-03T10:00:00.000Z", 450.25),
                expense("2024-02-03", 80.1),
                expense("2024-02-06", .19),
                expense("2024-02-11", 1.0),
                expense("2024-01-31", 999.0),
                expense("2024-02-30", 999.0),
            ),
            month("2024-02"),
            today,
        )
        assertEquals(29, calendar.days.size)
        assertEquals(53_154L, calendar.total)
        assertEquals(53_035L, calendar.days[2].total)
        assertEquals(2, calendar.days[2].expenses.size)
        assertEquals(day("2024-02-06"), calendar.selection(null, today).date)
        assertEquals(day("2024-02-11"), calendar.selection(day("2024-02-11"), today).date)
        assertEquals(day("2024-02-06"), calendar.selection(day("2024-02-12"), today).date)
        assertEquals(NoExpenseStreak(day("2024-02-07"), 4), calendar.streak)
    }

    @Test
    fun reportingPeriodsRespectCalendarQuartersYearsAndLeapDay() {
        val january = ReportCadence.Quarterly.containing(month("2025-01"))
        assertEquals(day("2025-01-01"), january.start)
        assertEquals(day("2025-03-31"), january.end)
        assertEquals("Q4 · 2024", january.shift(-1).title)
        assertEquals(day("2024-12-31"), january.shift(-1).end)
        assertEquals(day("2024-02-29"), ReportCadence.Monthly.containing(month("2024-02")).end)
        val annual = ReportCadence.Yearly.containing(month("2024-09"))
        assertEquals(day("2024-01-01"), annual.start)
        assertEquals(day("2024-12-31"), annual.end)
        assertEquals(day("2025-01-01"), annual.shift(1).start)
    }

    @Test
    fun partialReportsCompareTheSameNumberOfPriorDaysAndIgnoreFutureRecords() {
        val now = day("2024-03-10")
        val period = ReportCadence.Monthly.containing(month("2024-03"))
        val report = moneyReport(period, now, listOf(
            expense("2024-03-01", 32.5), expense("2024-03-03", 67.55, "Food"),
            expense("2024-03-11", 999.0), expense("2024-02-10", 60.0), expense("2024-02-11", 999.0),
        ), null, null, null)
        val spending = requireNotNull(report.spending)
        assertEquals(now, report.through)
        assertEquals(10_005L, spending.total)
        assertEquals(1_001L, spending.dailyAverage)
        assertEquals(2, spending.count)
        assertEquals(2, spending.spendingDays)
        assertEquals(SpendingComparison(4_005L, 10), spending.comparison)
        assertEquals("Food", spending.categories.first().name)
        assertEquals(day("2024-03-03"), spending.busiestDay?.date)
        assertEquals(NoExpenseStreak(day("2024-03-04"), 7), spending.streak)
        assertEquals(listOf(10_005L, 0L), spending.trend.map { it.total })
    }

    @Test
    fun aShorterPreviousMonthAlsoCapsTheCurrentComparison() {
        val report = moneyReport(ReportCadence.Monthly.containing(month("2023-03")), day("2023-03-30"),
            listOf(expense("2023-03-28", 5.0), expense("2023-03-29", 100.0), expense("2023-02-28", 3.0)),
            null, null, null)
        assertEquals(10_500L, report.spending?.total)
        assertEquals(SpendingComparison(200L, 28), report.spending?.comparison)
    }

    @Test
    fun closedReportsCompareTheFullPreviousPeriod() {
        val report = moneyReport(ReportCadence.Quarterly.containing(month("2024-06")), day("2024-07-08"),
            listOf(expense("2024-06-30", 3.0), expense("2024-03-31", 2.0)), null, null, null)
        assertEquals(SpendingComparison(100L, null), report.spending?.comparison)
        assertEquals(day("2024-06-30"), report.through)
    }

    @Test
    fun budgetsSeparateUnbudgetedSpendAndSavingsNeverTurnASnapshotIntoDeposits() {
        val report = moneyReport(
            ReportCadence.Quarterly.containing(month("2024-02")), day("2024-02-08"),
            listOf(expense("2024-01-02", 800.0), expense("2024-02-06", 450.0),
                expense("2024-02-07", 550.0, "Travel")),
            listOf(mapOf("category" to "Home", "limit" to 600.0), mapOf("category" to "Food", "limit" to 400.0)),
            listOf(mapOf("date" to "2024-01-28", "amountPaise" to 200_000L),
                mapOf("date" to "2024-02-09", "amountPaise" to 800_000L)),
            listOf(mapOf("asOf" to "2024-02-02", "amountPaise" to 60_000L),
                mapOf("asOf" to "2023-12-31", "amountPaise" to 18_000L)),
        )
        val budget = requireNotNull(report.budget)
        assertEquals(2, budget.months)
        assertEquals(200_000L, budget.limit)
        assertEquals(125_000L, budget.spent)
        assertEquals(55_000L, budget.outsideBudget)
        assertEquals(1, budget.categoriesOver)
        assertEquals(CategorySpend("Home", 5_000L), budget.largestOver)
        assertEquals(ReportCash(200_000L, 20_000L), report.cash)
        assertEquals(ReportSavings(78_000L, 60_000L, 1), report.savings)
    }

    @Test
    fun inaccessibleToolsAreDifferentFromAnEmptyLedger() {
        val period = ReportCadence.Yearly.containing(month("2024-04"))
        val now = day("2024-04-12")
        val partial = moneyReport(period, now, null, listOf(mapOf("category" to "Home", "limit" to 700.0)),
            listOf(mapOf("date" to "2024-02-02", "amountPaise" to 180_000L)), null)
        assertNull(partial.spending)
        assertEquals(280_000L, partial.budget?.limit)
        assertNull(partial.budget?.spent)
        assertNull(partial.budget?.outsideBudget)
        assertEquals(ReportCash(180_000L, null), partial.cash)
        assertNull(partial.savings)

        val empty = moneyReport(period, now, emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(0, empty.spending?.count)
        assertNull(empty.spending?.streak)
        assertNull(empty.spending?.comparison)
        assertEquals(ReportCash(null, null), empty.cash)
    }
}
