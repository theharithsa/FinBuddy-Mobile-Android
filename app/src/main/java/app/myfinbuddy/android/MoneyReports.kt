package app.myfinbuddy.android

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun BuddyModel.hasMoneyReports(): Boolean =
    listOf("expenses", "budgets", "income", "holdings").any(::canRead)

private enum class Story(val title: String, val icon: String, val background: Color, val highlight: Color) {
    Spending("Total spent", "ReceiptText", Color(0xFF251A3C), Color(0xFFE0C9FF)),
    Categories("Where it went", "PieChart", Color(0xFF17333A), Color(0xFF96ECD8)),
    Budget("Budget check-in", "CircleGauge", Color(0xFF39261C), Color(0xFFFFD395)),
    Savings("Savings & cash flow", "Landmark", Color(0xFF1D2A46), Color(0xFFBDD0FF)),
    Habits("Your spending rhythm", "Flame", Color(0xFF39233B), Color(0xFFFFBBE3)),
}

@Composable
internal fun MoneyReportsScreen(vm: BuddyModel) {
    var cadence by rememberSaveable { mutableStateOf(ReportCadence.Monthly) }
    var chosenMonth by rememberSaveable { mutableStateOf<String?>(null) }
    val current = YearMonth.from(vm.today)
    val anchor = minOf(chosenMonth?.let(YearMonth::parse) ?: current, current)
    val period = cadence.containing(anchor)
    val isCurrent = period == cadence.containing(current)
    val expenses = vm.rows("expenses").takeIf { vm.canRead("expenses") }
    val budgets = vm.rows("budgets").takeIf { vm.canRead("budgets") }
    val income = vm.rows("income").takeIf { vm.canRead("income") }
    val holdings = vm.rows("holdings").takeIf { vm.canRead("holdings") }
    val today = vm.today
    val report by key(period, today, expenses, budgets, income, holdings) {
        produceState<MoneyReport?>(null) {
            value = withContext(Dispatchers.Default) { moneyReport(period, today, expenses, budgets, income, holdings) }
        }
    }
    Page("Money reports", vm) {
        ReportCadencePicker(cadence) { cadence = it }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallButton("ChevronLeft", "Previous report period") { chosenMonth = period.shift(-1).firstMonth.toString() }
            AnimatedContent(period, Modifier.weight(1f), label = "Report period") { value ->
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Text(value.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                    val dates = when {
                        minOf(vm.today, value.end) < value.end -> "Through " + formatDate(minOf(vm.today, value.end).toString())
                        value.cadence == ReportCadence.Quarterly -> value.monthRangeLabel
                        else -> null
                    }
                    if (dates != null) Text(dates, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = { chosenMonth = period.shift(1).firstMonth.toString() }, enabled = !isCurrent,
                modifier = Modifier.semantics { contentDescription = "Next report period" }) {
                Glyph("ChevronRight", tint = if (isCurrent) MaterialTheme.colorScheme.outline else LocalContentColor.current)
            }
        }
        if (!isCurrent) {
            TextButton(onClick = { chosenMonth = null }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Current ${cadence.unit}")
            }
        }
        val snapshot = report
        if (snapshot == null) {
            Box(Modifier.fillMaxWidth().heightIn(min = 100.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.size(28.dp).semantics { contentDescription = "Preparing report" })
            }
        } else {
            val stories = buildList {
                if (snapshot.spending != null) add(Story.Spending)
                if (snapshot.spending?.categories?.isNotEmpty() == true) add(Story.Categories)
                if (snapshot.budget != null) add(Story.Budget)
                if (snapshot.cash != null || snapshot.savings != null) add(Story.Savings)
                if (snapshot.spending?.busiestDay != null) add(Story.Habits)
            }
            if (stories.isEmpty()) {
                Panel { Text("Money reports are unavailable for this profile.") }
            } else {
                key(period, stories) { ReportStories(stories, snapshot, period, vm.masked) }
            }
        }
    }
}

@Composable
private fun ReportCadencePicker(cadence: ReportCadence, select: (ReportCadence) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth.value / fontScale < 300f) {
            FlowRow(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ReportCadence.entries.forEach { option ->
                    FilterChip(selected = option == cadence, onClick = { select(option) },
                        label = { Text(option.label) })
                }
            }
        } else {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ReportCadence.entries.forEachIndexed { index, option ->
                    SegmentedButton(selected = option == cadence, onClick = { select(option) },
                        shape = SegmentedButtonDefaults.itemShape(index, ReportCadence.entries.size)) {
                        Text(option.label, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun ReportStories(stories: List<Story>, report: MoneyReport, period: ReportPeriod, masked: Boolean) {
    val pager = rememberPagerState { stories.size }
    val scope = rememberCoroutineScope()
    val primary = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp).clearAndSetSemantics {
            contentDescription = "Insight ${pager.currentPage + 1} of ${stories.size}"
        },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        stories.indices.forEach { index ->
            Box(Modifier.weight(1f).height(4.dp).background(if (index == pager.currentPage) primary else track, CircleShape))
        }
    }
    HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxWidth(),
        pageSpacing = 12.dp,
        verticalAlignment = Alignment.Top,
    ) { page ->
        val story = stories[page]
        val accent = if (story == Story.Spending) lerp(primary, Color.White, .55f) else story.highlight
        StoryCard(story, accent) {
            when (story) {
                Story.Spending -> SpendingStory(requireNotNull(report.spending), period, accent, masked)
                Story.Categories -> CategoryStory(requireNotNull(report.spending), accent, masked)
                Story.Budget -> BudgetStory(requireNotNull(report.budget), accent, masked)
                Story.Savings -> SavingsStory(report.cash, report.savings, masked)
                Story.Habits -> HabitsStory(requireNotNull(report.spending), masked)
            }
        }
    }
    if (stories.size > 1) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } },
                enabled = pager.currentPage > 0) { Text("Previous insight") }
            TextButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
                enabled = pager.currentPage < stories.lastIndex) { Text("Next insight") }
        }
    }
}

private val storyInk = Color(0xFFFDF8FF)
private val storyMuted = Color(0xFFE0D5E6)

@Composable
private fun StoryCard(story: Story, accent: Color, body: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(30.dp)
    Box(Modifier.fillMaxWidth().clip(shape).background(story.background)) {
        Canvas(Modifier.matchParentSize()) {
            val center = Offset(size.width * .87f, size.height * .12f)
            for (ring in 1..4) {
                drawCircle(accent.copy(alpha = .12f), radius = size.width * ring * .13f,
                    center = center, style = Stroke(width = 1.5.dp.toPx()))
            }
            drawCircle(accent.copy(alpha = .08f), radius = size.width * .32f, center = center)
        }
        CompositionLocalProvider(LocalContentColor provides storyInk) {
            Column(Modifier.fillMaxWidth().heightIn(min = 288.dp).padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(40.dp).background(accent.copy(alpha = .16f), CircleShape),
                    contentAlignment = Alignment.Center) { Glyph(story.icon, 21, accent) }
                Text(story.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                    color = accent, fontWeight = FontWeight.SemiBold)
                body()
            }
        }
    }
}

private fun reportAmount(paise: Long, masked: Boolean): String = if (masked) "₹ ••••" else money(paise)

@Composable
private fun StoryNumber(value: String) {
    Text(value, style = MaterialTheme.typography.displaySmall, color = storyInk)
}

@Composable
private fun StoryCaption(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = storyMuted)
}

@Composable
private fun StoryFact(label: String, value: String) {
    Column(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = storyMuted)
        Text(value, style = MaterialTheme.typography.titleMedium, color = storyInk)
    }
}

@Composable
private fun SpendingStory(spending: ReportSpending, period: ReportPeriod, accent: Color, masked: Boolean) {
    if (spending.count == 0) {
        StoryNumber("No expenses yet")
        StoryCaption("There are no recorded expenses in this ${period.cadence.unit}.")
        return
    }
    StoryNumber(reportAmount(spending.total, masked))
    StoryCaption("${spending.count} recorded ${if (spending.count == 1) "expense" else "expenses"}")
    StoryFact("Average per calendar day", reportAmount(spending.dailyAverage, masked))
    if (!masked) {
        spending.comparison?.let { comparison ->
            val difference = comparison.difference
            val previous = "the previous ${period.cadence.unit}"
            val window = comparison.matchedDays?.let { " over the first $it days" }.orEmpty()
            if (difference == 0L) StoryCaption("Spending matched $previous$window.")
            else {
                val direction = if (difference > 0) "more" else "less"
                StoryCaption("${money(abs(difference))} $direction than $previous$window.")
            }
        }
        if (spending.trend.size > 1) {
            SpendingTrend(spending.trend, period.cadence == ReportCadence.Monthly, accent)
        }
    }
}

private val chartMonth = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)

@Composable
private fun SpendingTrend(buckets: List<SpendingBucket>, weekly: Boolean, accent: Color) {
    val title = if (weekly) "Weekly spending" else "Monthly spending"
    val max = buckets.maxOf { it.total }.coerceAtLeast(1L)
    val dense = buckets.size > 6
    Text(title, style = MaterialTheme.typography.labelMedium, color = storyMuted)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (dense) 4.dp else 8.dp)) {
        buckets.forEach { bucket ->
            val label = if (weekly) bucket.start.dayOfMonth.toString() else bucket.start.format(chartMonth)
            val accessible = "${formatDate(bucket.start.toString())} to ${formatDate(bucket.end.toString())}, ${money(bucket.total)}"
            Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = accessible },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val shape = RoundedCornerShape(6.dp)
                val fraction = (bucket.total.toDouble() / max).toFloat().coerceIn(0f, 1f)
                Box(Modifier.fillMaxWidth().height(63.dp).clip(shape).background(storyInk.copy(alpha = .1f)),
                    contentAlignment = Alignment.BottomCenter) {
                    if (fraction > 0f) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight(fraction).background(accent, shape))
                    }
                }
                Text(if (dense) label.take(1) else label, style = MaterialTheme.typography.labelSmall, color = storyMuted,
                    maxLines = 1)
            }
        }
    }
}

@Composable
private fun CategoryStory(spending: ReportSpending, accent: Color, masked: Boolean) {
    val leader = spending.categories.first()
    StoryNumber(leader.name)
    if (!masked && spending.total > 0) {
        val share = (100.0 * leader.total / spending.total).roundToInt()
        StoryCaption("${money(leader.total)} · $share% of recorded spending")
        StoryBar(leader.total, spending.total, accent)
    } else {
        StoryCaption(reportAmount(leader.total, masked))
    }
    for (category in spending.categories.drop(1).take(2)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StoryFact(category.name, reportAmount(category.total, masked))
            if (!masked) StoryBar(category.total, spending.total, accent)
        }
    }
}

@Composable
private fun BudgetStory(budget: ReportBudget, accent: Color, masked: Boolean) {
    if (budget.limit <= 0) {
        StoryNumber("No budget limits")
        StoryCaption("Set a monthly category limit in Budgets to compare it with spending.")
        return
    }
    val spent = budget.spent
    if (spent == null) {
        StoryNumber(reportAmount(budget.limit, masked))
        StoryCaption("Budget limits for this period. Expense access is needed to compare spending.")
    } else {
        val difference = budget.limit - spent
        StoryNumber(reportAmount(abs(difference), masked))
        StoryCaption(if (difference >= 0) "Left in budgeted categories" else "Over the combined category limits")
        StoryFact("Budgeted spending", "${reportAmount(spent, masked)} of ${reportAmount(budget.limit, masked)}")
        if (!masked) StoryBar(spent, budget.limit, accent)
        if (budget.categoriesOver > 0 && !masked) {
            val label = if (budget.categoriesOver == 1) "1 category over its limit"
                else "${budget.categoriesOver} categories over their limits"
            StoryFact(label, budget.largestOver?.let { "${it.name} · ${money(it.total)} over" }.orEmpty())
        }
        if ((budget.outsideBudget ?: 0L) > 0) {
            StoryFact("Spending outside category budgets", reportAmount(requireNotNull(budget.outsideBudget), masked))
        }
    }
    StoryCaption("Uses current monthly limits across ${budget.months} ${if (budget.months == 1) "month" else "months"}.")
}

@Composable
private fun SavingsStory(cash: ReportCash?, savings: ReportSavings?, masked: Boolean) {
    val net = cash?.cashLeft
    val income = cash?.income
    val holdings = savings?.recorded
    when {
        net != null -> {
            StoryNumber(reportAmount(abs(net), masked))
            StoryCaption(if (net >= 0) "Cash left after recorded expenses" else "Recorded expenses exceeded income")
            if (income != null) StoryFact("Income recorded", reportAmount(income, masked))
        }
        income != null -> {
            StoryNumber(reportAmount(income, masked))
            StoryCaption("Recorded income. Expense access is needed to calculate cash left.")
        }
        holdings != null -> {
            StoryNumber(reportAmount(holdings, masked))
            StoryCaption("Latest recorded holdings")
        }
        else -> {
            StoryNumber("No savings or income recorded")
            StoryCaption("Recorded income and holding balances appear here when available.")
        }
    }
    if (holdings != null && income != null) StoryFact("Latest recorded holdings", reportAmount(holdings, masked))
    if (savings?.inPeriod != null) {
        val count = savings.inPeriodCount
        StoryFact("$count ${if (count == 1) "holding" else "holdings"} dated in this period",
            reportAmount(savings.inPeriod, masked))
    }
    if (holdings != null) StoryCaption("Holding values are balance snapshots.")
}

@Composable
private fun HabitsStory(spending: ReportSpending, masked: Boolean) {
    val days = spending.streak?.days ?: 0
    StoryNumber("$days ${if (days == 1) "day" else "days"}")
    StoryCaption("Longest stretch without a recorded expense")
    spending.streak?.let { streak ->
        val start = formatDate(streak.start.toString())
        val end = formatDate(streak.end.toString())
        StoryCaption(if (streak.days == 1) start else "$start – $end")
    }
    spending.busiestDay?.let { busy ->
        StoryFact("Highest-spend day", "${formatDate(busy.date.toString())} · ${reportAmount(busy.total, masked)}")
    }
    StoryFact("Days with expenses", spending.spendingDays.toString())
}

@Composable
private fun StoryBar(value: Long, total: Long, accent: Color) {
    val fraction = if (total > 0) (value.toDouble() / total).toFloat().coerceIn(0f, 1f) else 0f
    Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Color.White.copy(alpha = .2f))) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(accent, CircleShape))
    }
}
