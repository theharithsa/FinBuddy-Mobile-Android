package app.myfinbuddy.android

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class PlanMathTest {
    private val month = YearMonth.of(2026, 12)
    private val goal: Rec = mapOf(
        "id" to "goal", "targetMonth" to "2027-09", "targetPaise" to 12_000_000L,
        "allocations" to listOf(mapOf("holdingId" to "fd", "basisPoints" to 5000L))
    )
    private val fd: Rec = mapOf("id" to "fd", "amountPaise" to 5_000_000L)
    private val rd: Rec = mapOf(
        "goalId" to "goal", "type" to "RD", "monthlyPaise" to 500_000L,
        "annualRate" to 0.07, "startMonth" to "2026-12"
    )

    @Test fun matchesFinBuddyDemoAndChangingOnlyThePlan() {
        val estimate = goalEstimate(goal, listOf(fd), listOf(rd), month)
        assertEquals(2_500_000L, estimate.saved)
        assertEquals(5_000_000L, estimate.future)
        assertEquals(162_297L, estimate.interest)
        assertEquals(7_662_297L, estimate.value)
        assertEquals(4_337_703L, estimate.gap)
        assertEquals(433_771L, estimate.extraMonthly)
        val increased = goalEstimate(goal, listOf(fd), listOf(rd + ("monthlyPaise" to 950_000L)), month)
        assertEquals(12_308_365L, increased.value)
        assertEquals(0L, increased.gap)
        assertEquals(estimate.saved, increased.saved)
    }

    @Test fun twelveDepositExampleIncludesFirstAndLastMonthAndStopsAtMaturity() {
        val full = depositEstimate(rd + ("endMonth" to "2027-11"), month, month.plusMonths(20))
        assertEquals(12L, full.count)
        assertEquals(6_231_066L, full.value)
        assertEquals(231_066L, full.interest)
    }

    @Test fun doNotCountSavingsTwice() {
        val prior = rd + mapOf("startMonth" to "2026-10", "annualRate" to 0.0)
        val booked = prior + ("balanceThroughMonth" to "2026-12")
        val x = goalEstimate(goal, listOf(fd), listOf(booked), month)
        assertEquals(4_500_000L, x.future)
        assertEquals(0L, x.past)
        val optedIn = goalEstimate(goal, listOf(fd), listOf(prior + ("includePastInstalments" to true)), month)
        assertEquals(1_000_000L, optedIn.past)
        assertEquals(5_000_000L, optedIn.future)
        assertEquals(8_500_000L, optedIn.value)
    }

    @Test fun fractionalAllocationsRoundDownAndMissingHoldingsAreFlagged() {
        val tiny = goalEstimate(goal, listOf(fd + ("amountPaise" to 101L)), emptyList(), month)
        assertEquals(50L, tiny.saved)
        val missing = goalEstimate(goal, emptyList(), listOf(rd + ("goalId" to "other")), month)
        assertTrue(missing.missing)
        assertEquals(0L, missing.value)
    }

    @Test fun sipAndExtremeInputs() {
        val sip = rd + ("type" to "MF_SIP")
        assertEquals(2827L, depositEstimate(sip, month, month).interest)
        val full = depositEstimate(sip, month, month.plusMonths(11))
        assertTrue(full.value!! < 6_231_066L)
        assertNull(depositEstimate(rd + ("annualRate" to 2.0), month, month.plusYears(1000)).value)
        assertNull(goalEstimate(goal, listOf(fd), listOf(rd), month.plusYears(1)).extraMonthly)
    }

    @Test fun monthComparisonExcludesMarch31AndUnelapsedDays() {
        fun row(date: String, amount: Double): Rec = mapOf("date" to date, "amount" to amount, "category" to "Food")
        val expenses = listOf(row("2028-02-29", 1.03), row("2028-03-01", 1.45), row("2028-03-31", 9.99))
        val march = YearMonth.of(2028, 3)
        val full = spendingPeriod(expenses, march, march.atEndOfMonth())
        assertEquals(29, full.comparisonDays)
        assertEquals(42L, full.change)
        assertEquals(1144L, full.total)
        val partial = spendingPeriod(expenses, march, march.atDay(2))
        assertNull(partial.change)
        assertEquals(145L, partial.total)
        assertEquals(listOf(145L, 0L), partial.daily)
    }
}
