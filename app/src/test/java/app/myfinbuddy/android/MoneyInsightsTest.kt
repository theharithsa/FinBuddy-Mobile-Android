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
        assertEquals(SpendingComparison(4_005L, 10,
            listOf(CategorySpend("Food", 6_755), CategorySpend("Home", -2_750))), spending.comparison)
        assertEquals("Food", spending.categories.first().name)
        assertEquals(day("2024-03-03"), spending.busiestDay?.date)
        assertEquals(NoExpenseStreak(day("2024-03-04"), 7), spending.streak)
        assertEquals(listOf(10_005L, 0L), spending.trend.map { it.total })
        assertEquals(CategorySpend("Food", 6_755), spending.trend.first().topCategory)
        assertNull(spending.trend.last().topCategory)
    }

    @Test
    fun aShorterPreviousMonthAlsoCapsTheCurrentComparison() {
        val report = moneyReport(ReportCadence.Monthly.containing(month("2023-03")), day("2023-03-30"),
            listOf(expense("2023-03-28", 5.0), expense("2023-03-29", 100.0), expense("2023-02-28", 3.0)),
            null, null, null)
        assertEquals(10_500L, report.spending?.total)
        assertEquals(SpendingComparison(200L, 28, listOf(CategorySpend("Home", 200))), report.spending?.comparison)
    }

    @Test
    fun closedReportsCompareTheFullPreviousPeriod() {
        val report = moneyReport(ReportCadence.Quarterly.containing(month("2024-06")), day("2024-07-08"),
            listOf(expense("2024-06-30", 3.0), expense("2024-03-31", 2.0)), null, null, null)
        assertEquals(SpendingComparison(100L, null, listOf(CategorySpend("Home", 100))), report.spending?.comparison)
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
        assertNull(budget.dailyRoom)
        assertEquals(ReportCash(200_000L, 20_000L), report.cash)
        assertEquals(ReportSavings(78_000L, 60_000L, 1), report.savings)
    }

    @Test
    fun changesIncludeCategoriesThatDisappearedEvenIfTotalSpendingWasFlat() {
        val period = ReportCadence.Yearly.containing(month("2024-02"))
        val spending = moneyReport(period, day("2024-03-10"), listOf(
            expense("2023-01-01", 125.5, "Train"), expense("2023-02-01", 40.0, "Food"),
            expense("2024-01-01", 125.5, "Bus"), expense("2024-02-02", 40.0, "Food"),
            expense("2024-03-21", 50.0, "Ignored"),
        ), null, null, null).spending!!
        assertEquals(SpendingComparison(0, 70, listOf(CategorySpend("Bus", 12_550), CategorySpend("Train", -12_550))),
            spending.comparison)
        assertEquals(2, spending.days.size)
        assertEquals(12_550L, spending.days.getValue(day("2024-01-01")).total)
        assertEquals(3, spending.trend.size)
    }

    @Test
    fun monthlyRoomUsesOnlyRemainingDatesAndRanksCategoriesByFractionUsed() {
        val period = ReportCadence.Monthly.containing(month("2024-02"))
        val budgets = listOf(mapOf("category" to "Food", "limit" to 200.0),
            mapOf("category" to "Home", "limit" to 1_000.0))
        val expenses = listOf(expense("2024-02-14", 180.0, "Food"), expense("2024-02-08", 500.01),
            expense("2024-02-23", 400.0, "Travel"))
        fun budget(on: String) = moneyReport(period, day(on), expenses, budgets, null, null).budget!!
        val current = budget("2024-02-26")
        assertEquals(BudgetUsage("Food", 18_000, 20_000), current.closestToLimit)
        assertEquals(17_333L, current.dailyRoom)
        assertEquals(40_000L, current.outsideBudget)
        assertNull(budget("2024-02-29").dailyRoom)
        assertNull(moneyReport(period, day("2024-02-26"), null, budgets, null, null).budget?.dailyRoom)
    }

    @Test
    fun hypotheticalCutsRoundOnceInPaiseAndCashRatiosNeedPositiveIncome() {
        val category = CategorySpend("Travel", 12_345)
        assertEquals(1_235L, category.reduction(10))
        assertEquals(617L, category.reduction(5))
        assertEquals(12_345L, category.total)
        assertEquals(85L, ReportCash(84_00_000, 71_26_000).leftPerHundred)
        assertEquals(-20L, ReportCash(10_000, -2_000).leftPerHundred)
        assertNull(ReportCash(0, -20_000).leftPerHundred)
        assertNull(ReportCash(10_000, null).leftPerHundred)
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
