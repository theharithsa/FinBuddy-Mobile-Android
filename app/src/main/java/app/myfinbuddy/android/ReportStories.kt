package app.myfinbuddy.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit.DAYS
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal val storyMuted = Color.White.copy(alpha = .78f)
private val monthLabel = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val amber = Color(0xFFFFCC79)
private val mint = Color(0xFF85E9C3)

private data class ExpenseSlice(val title: String, val rows: List<Rec>)

@Composable
internal fun ReportStory(
    vm: BuddyModel,
    story: Story,
    period: ReportPeriod,
    report: MoneyReport,
    chartHeight: Dp,
) {
    var slice by remember { mutableStateOf<ExpenseSlice?>(null) }
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(630, easing = FastOutSlowInEasing)) }
    when (story) {
        Story.Spending -> SpendingStory(requireNotNull(report.spending), period, chartHeight, reveal.value) { slice = it }
        Story.Categories -> CategoriesStory(vm, requireNotNull(report.spending), chartHeight, reveal.value) { slice = it }
        Story.Budget -> BudgetStory(requireNotNull(report.budget), chartHeight, reveal.value)
        Story.Savings -> SavingsStory(report, chartHeight, reveal.value)
        Story.Changes -> ChangesStory(requireNotNull(report.spending?.comparison), period, reveal.value)
        Story.Habits -> RhythmStory(requireNotNull(report.spending), period.start, report.through, chartHeight, reveal.value) { slice = it }
        Story.Scenario -> ScenarioStory(requireNotNull(report.spending), report.cash)
    }
    slice?.let { chosen -> PurchaseBreakdown(vm, chosen) { slice = null } }
}

@Composable
private fun StoryIntro(story: Story, headline: String, caption: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(story.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
            color = story.accent)
        Text(headline, style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Bold),
            autoSize = TextAutoSize.StepBased(minFontSize = 20.sp, maxFontSize = 56.sp, stepSize = 2.sp),
            maxLines = if (headline.startsWith("₹")) 1 else 2)
        Text(caption, style = MaterialTheme.typography.bodyLarge, color = storyMuted)
    }
}

@Composable
private fun Highlight(title: String, description: String, accent: Color, action: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (action != null) Modifier.clickable(onClick = action) else Modifier)
            .heightIn(min = 48.dp).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = accent)
            Text(description, style = MaterialTheme.typography.bodyMedium, color = storyMuted)
        }
        if (action != null) Glyph("ChevronRight", 22, accent)
    }
}

private fun dateRange(start: LocalDate, end: LocalDate): String = when {
    start == end -> start.format(shortDate)
    start.month == end.month -> "${start.dayOfMonth}–${end.format(shortDate)}"
    else -> "${start.format(shortDate)} – ${end.format(shortDate)}"
}

@Composable
private fun SpendingStory(
    spending: ReportSpending,
    period: ReportPeriod,
    height: Dp,
    progress: Float,
    open: (ExpenseSlice) -> Unit,
) {
    val count = spending.count
    val comparison = spending.comparison
    val highlight = Story.Spending.accent
    val weekly = period.cadence == ReportCadence.Monthly
    val trend = spending.trend
    val peak = trend.maxBy { it.total }
    fun inspect(bucket: SpendingBucket) {
        val rows = spending.days.values.filter { it.date in bucket.start..bucket.end }.flatMap { it.expenses }
        open(ExpenseSlice(dateRange(bucket.start, bucket.end), rows))
    }
    StoryIntro(Story.Spending, money(spending.total),
        "$count ${if (count == 1) "expense" else "expenses"}  ·  ${money(spending.dailyAverage)} a day")
    if (comparison != null) {
        val delta = comparison.difference
        val label = when {
            delta > 0 -> "${money(delta)} more than"
            delta < 0 -> "${money(-delta)} less than"
            else -> "The same total as"
        }
        val window = comparison.matchedDays?.let { " · first $it " + if (it == 1) "day" else "days" }.orEmpty()
        Text("$label ${period.shift(-1).title}$window",
            color = highlight, style = MaterialTheme.typography.titleMedium)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val recorded = trend.count { it.topCategory != null }
        Text(if (weekly) "Weekly spending" else "Spending recorded in $recorded of ${trend.size} ${if (trend.size == 1) "month" else "months"}",
            style = MaterialTheme.typography.labelMedium, color = storyMuted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (trend.size > 6) 4.dp else 8.dp)) {
            for (bucket in trend) {
                val tint = if (bucket == peak) amber else highlight
                val label = when {
                    !weekly -> bucket.start.format(monthLabel)
                    bucket.start == bucket.end -> bucket.start.dayOfMonth.toString()
                    else -> "${bucket.start.dayOfMonth}–${bucket.end.dayOfMonth}"
                }
                val range = dateRange(bucket.start, bucket.end)
                Column(
                    Modifier.weight(1f).clickable(enabled = bucket.total > 0, onClickLabel = "View purchases") { inspect(bucket) }
                        .semantics(mergeDescendants = true) { contentDescription = "$range, ${money(bucket.total)}" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    val fraction = (bucket.total.toFloat() / peak.total.coerceAtLeast(1)).coerceIn(0f, 1f)
                    Canvas(Modifier.fillMaxWidth().height(height)) {
                        val width = minOf(size.width, 56.dp.toPx())
                        val x = (size.width - width) / 2
                        val radius = CornerRadius(width * .38f)
                        drawRoundRect(Color.White.copy(alpha = .08f), Offset(x, 0f), Size(width, size.height), radius)
                        val fill = size.height * fraction * progress
                        if (fill > 0) {
                            drawRoundRect(Brush.verticalGradient(
                                listOf(tint, tint.copy(alpha = .62f)), startY = size.height - fill,
                            ), Offset(x, size.height - fill), Size(width, fill), radius)
                        }
                    }
                    Text(label, Modifier.clearAndSetSemantics { }, color = tint, style = MaterialTheme.typography.labelSmall,
                        maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, 12.sp))
                }
            }
        }
    }
    val leader = peak.topCategory
    val range = dateRange(peak.start, peak.end)
    val share = (100.0 * peak.total / spending.total.coerceAtLeast(1)).roundToInt()
    val topLine = when {
        leader == null -> "See the purchases behind this total."
        leader.total == peak.total -> "All ${money(peak.total)} went to ${leader.name}."
        else -> "${leader.name} accounted for ${money(leader.total)} of ${money(peak.total)}."
    }
    Highlight(if (trend.size > 1) "$share% of spending · $range" else range, topLine, amber) { inspect(peak) }
}

@Composable
private fun CategoriesStory(
    vm: BuddyModel,
    spending: ReportSpending,
    height: Dp,
    progress: Float,
    open: (ExpenseSlice) -> Unit,
) {
    val categories = spending.categories
    val leader = categories.first()
    val total = spending.total.coerceAtLeast(1)
    val share = (100.0 * leader.total / total).roundToInt()
    val parts = if (categories.size <= 4) categories else categories.take(3) +
        CategorySpend("Other categories", categories.drop(3).sumOf { it.total })
    val tints = listOf(Story.Categories.accent, amber, Color(0xFFA5BBFF), Color(0xFFF6A2CE))
    StoryIntro(Story.Categories, leader.name, "${money(leader.total)} in your top category")
    Box(Modifier.height(height).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) {
            val stroke = size.minDimension * .133f
            val radius = size.minDimension / 2 - stroke / 2
            var angle = -90f
            parts.forEachIndexed { index, part ->
                val sweep = 360f * (part.total.toFloat() / total)
                val gap = if (parts.size > 1) minOf(sweep * .16f, 2.6f) else 0f
                drawArc(tints[index], angle, (sweep - gap) * progress, false,
                    Offset(stroke / 2, stroke / 2), Size(radius * 2, radius * 2), style = Stroke(stroke))
                angle += sweep
            }
        }
        Text("$share%", style = MaterialTheme.typography.headlineLarge,
            modifier = Modifier.semantics { contentDescription = "$share% of spending on ${leader.name}" })
    }
    Column {
        parts.forEachIndexed { index, part ->
            val remainder = index == 3 && categories.size > 4
            Row(Modifier.fillMaxWidth().clickable(onClickLabel = "View purchases") {
                val names = if (remainder) categories.drop(3).map { it.name }.toSet() else setOf(part.name)
                val rows = spending.days.values.flatMap { it.expenses }.filter { it.reportCategory() in names }
                open(ExpenseSlice(part.name, rows))
            }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val mark = if (remainder) "Shapes" else vm.categoryMark(part.name).icon
                Glyph(mark, 22, tints[index])
                Text(part.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                Text(money(part.total), style = MaterialTheme.typography.titleMedium)
                Glyph("ChevronRight", 17, storyMuted)
            }
        }
    }
}

@Composable
private fun BudgetStory(budget: ReportBudget, height: Dp, progress: Float) {
    val accent = Story.Budget.accent
    val spend = budget.spent
    val months = budget.months
    val basis = if (months == 1) "Based on current monthly limits." else "Current monthly limits applied across $months months."
    if (spend == null) {
        StoryIntro(Story.Budget, money(budget.limit), "Combined category limits. Expense access is needed to compare spending.")
        Text(basis, color = storyMuted)
        return
    }
    val room = budget.limit - spend
    val fraction = spend.toFloat() / budget.limit
    StoryIntro(Story.Budget, money(abs(room)), when {
        room < 0 -> "Over your combined category limits"
        room == 0L -> "Your combined category limits are fully used"
        else -> "Left in budgeted categories"
    })
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxHeight().aspectRatio(1f)) {
            val stroke = size.width * .095f
            val start = Offset(stroke / 2, stroke / 2)
            val diameter = size.width - stroke
            val style = Stroke(stroke, cap = StrokeCap.Round)
            drawArc(Color.White.copy(alpha = .14f), 135f, 270f, false, start, Size(diameter, diameter), style = style)
            drawArc(accent, 135f, 270f * fraction.coerceIn(0f, 1f) * progress, false, start,
                Size(diameter, diameter), style = style)
        }
        Text("${(100.0 * spend / budget.limit).roundToInt()}%", style = MaterialTheme.typography.headlineLarge)
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text("${money(spend)} of ${money(budget.limit)}", style = MaterialTheme.typography.titleLarge)
        Text(basis, style = MaterialTheme.typography.bodySmall, color = storyMuted)
        budget.outsideBudget?.takeIf { it > 0 }?.let {
            Text("${money(it)} fell outside your category budgets.", style = MaterialTheme.typography.bodyMedium)
        }
    }
    val over = budget.largestOver
    val closest = budget.closestToLimit
    if (over != null) {
        val count = budget.categoriesOver
        Highlight(if (count == 1) "1 category went over" else "$count categories went over",
            "${over.name} had the biggest overrun at ${money(over.total)} above its limit.", accent)
    } else if (closest != null) {
        val gap = closest.limit - closest.spent
        Highlight("${closest.name} is closest to its limit",
            "${money(gap)} left of ${money(closest.limit)} for this category.", accent)
    }
    budget.dailyRoom?.let {
        Text("Your combined budget has room for ${money(it)} a day from tomorrow to month-end.",
            style = MaterialTheme.typography.bodyMedium, color = storyMuted)
    }
}

@Composable
private fun SavingsStory(report: MoneyReport, height: Dp, progress: Float) {
    val cash = report.cash
    val income = cash?.income
    val net = cash?.cashLeft
    val holdings = report.savings?.recorded
    val accent = Story.Savings.accent
    when {
        net != null -> StoryIntro(Story.Savings, money(abs(net)), if (net >= 0) "Cash left after recorded expenses"
            else "Recorded expenses exceeded income")
        income != null -> StoryIntro(Story.Savings, money(income), "Recorded income. Expense access is needed to calculate cash left.")
        else -> StoryIntro(Story.Savings, money(requireNotNull(holdings)), "Latest recorded holdings")
    }
    cash?.leftPerHundred?.let { perHundred ->
        val left = perHundred.coerceIn(0L, 100L)
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val step = minOf(size.width / 20, size.height / 5)
            val x = (size.width - 20 * step) / 2
            val y = (size.height - 5 * step) / 2
            repeat(100) { index ->
                val point = Offset(x + (index % 20 + .5f) * step, y + (index / 20 + .5f) * step)
                val radius = step * .37f * (progress * 2 - index / 100f).coerceIn(0f, 1f)
                drawCircle(if (index < left) accent else amber, radius, point)
            }
        }
        val line = if (perHundred >= 0) "Around ₹$perHundred left per ₹100 earned"
            else "Around ₹${100 - perHundred} spent per ₹100 earned"
        Highlight(line, "${money(requireNotNull(income))} income  ·  ${money(requireNotNull(report.spending).total)} spent", accent)
    }
    if (holdings != null) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (income != null) Text("${money(holdings)} in holdings", style = MaterialTheme.typography.titleMedium)
            val count = report.savings.inPeriodCount
            val dated = report.savings.inPeriod
            if (dated != null && dated != holdings) {
                Text("${money(dated)} across $count ${if (count == 1) "balance" else "balances"} dated in this period.",
                    style = MaterialTheme.typography.bodyMedium)
            }
            Text("Holdings show your latest recorded balances across all dates.",
                style = MaterialTheme.typography.bodySmall, color = storyMuted)
        }
    }
}

@Composable
private fun ChangesStory(comparison: SpendingComparison, period: ReportPeriod, progress: Float) {
    val changes = comparison.changes
    val biggest = changes.first()
    val direction = if (biggest.total > 0) "rose" else "fell"
    val previous = period.shift(-1).title
    StoryIntro(Story.Changes, biggest.name, "Spending $direction by ${money(abs(biggest.total))} here, the biggest shift across your categories.")
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        for (change in changes.take(5)) {
            val tint = if (change.total > 0) amber else mint
            val sign = if (change.total > 0) "+" else ""
            val fraction = abs(change.total.toFloat() / biggest.total)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(change.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text("$sign${money(change.total)}", style = MaterialTheme.typography.titleMedium, color = tint)
                }
                Box(Modifier.fillMaxWidth().height(9.dp).clip(CircleShape).background(Color.White.copy(alpha = .12f))) {
                    Box(Modifier.fillMaxWidth(fraction * progress).fillMaxHeight().background(tint, CircleShape))
                }
            }
        }
    }
    val net = comparison.difference
    val verdict = when {
        net > 0 -> "${money(net)} more overall"
        net < 0 -> "${money(-net)} less overall"
        else -> "Your total stayed the same"
    }
    val window = when (val days = comparison.matchedDays) {
        null -> "Compared with $previous."
        1 -> "Day one of ${period.title} and $previous."
        else -> "The first $days days of ${period.title} and $previous."
    }
    val caption = if (changes.size > 5) "$window Showing the five largest changes." else window
    Highlight(verdict, caption, Story.Changes.accent)
}

@Composable
private fun RhythmStory(
    spending: ReportSpending,
    start: LocalDate,
    through: LocalDate,
    height: Dp,
    progress: Float,
    open: (ExpenseSlice) -> Unit,
) {
    val days = (DAYS.between(start, through) + 1).toInt()
    val quiet = days - spending.spendingDays
    val peak = requireNotNull(spending.busiestDay)
    val accent = Story.Habits.accent
    val share = (100.0 * peak.total / spending.total.coerceAtLeast(1)).roundToInt()
    StoryIntro(Story.Habits, "$quiet " + if (quiet == 1) "day" else "days",
        "With no expenses logged · ${dateRange(start, through)}")
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Canvas(Modifier.fillMaxWidth().height(height)) {
            val columns = when {
                days <= 31 -> 7
                days <= 93 -> 14
                else -> 28
            }
            val rows = (days + columns - 1) / columns
            val step = minOf(size.width / columns, size.height / rows)
            val x = (size.width - columns * step) / 2
            val y = (size.height - rows * step) / 2
            repeat(days) { index ->
                val date = start.plusDays(index.toLong())
                val point = Offset(x + (index % columns + .5f) * step, y + (index / columns + .5f) * step)
                val tint = when (date) {
                    peak.date -> amber
                    in spending.days -> accent
                    else -> Color.White.copy(alpha = .15f)
                }
                drawCircle(tint, step * .34f * (progress * 2 - index.toFloat() / days).coerceIn(0f, 1f), point)
            }
        }
        Text("${spending.spendingDays} spending ${if (spending.spendingDays == 1) "day" else "days"}  ·  One dot per day",
            color = accent, style = MaterialTheme.typography.labelMedium)
    }
    spending.streak?.let {
        Highlight("${it.days} ${if (it.days == 1) "day" else "days"} in a row",
            "Your longest stretch without an expense was ${dateRange(it.start, it.end)}.", accent)
    }
    Highlight("Highest spend · ${peak.date.format(shortDate)}",
        "${money(peak.total)} in one day made up $share% of all recorded spending.", amber) {
        open(ExpenseSlice(formatDate(peak.date.toString()), peak.expenses))
    }
}

@Composable
private fun ScenarioStory(spending: ReportSpending, cash: ReportCash?) {
    val categories = spending.categories.filter { it.total > 0 }
    var categoryName by rememberSaveable { mutableStateOf(categories.first().name) }
    var percent by rememberSaveable { mutableIntStateOf(10) }
    var expanded by remember { mutableStateOf(false) }
    val category = categories.firstOrNull { it.name == categoryName } ?: categories.first()
    val reduction = category.reduction(percent)
    val accent = Story.Scenario.accent
    val result = spending.total - reduction
    val ratio by animateFloatAsState(result.toFloat() / spending.total, label = "Adjusted spending")
    StoryIntro(Story.Scenario, money(reduction), "You could have kept this much by spending $percent% less on ${category.name}.")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(
                enabled = categories.size > 1, onClickLabel = "Choose category",
            ) { expanded = true }, verticalAlignment = Alignment.CenterVertically) {
                Text(category.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Text(money(category.total), style = MaterialTheme.typography.titleMedium)
                if (categories.size > 1) Glyph("ChevronDown", 23, accent)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                categories.forEach { option ->
                    DropdownMenuItem(text = { Text(option.name) }, onClick = {
                        expanded = false
                        categoryName = option.name
                    })
                }
            }
        }
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (value in listOf(5, 10, 15, 20)) {
                val selected = percent == value
                Box(Modifier.weight(1f).heightIn(min = 48.dp).clip(CircleShape)
                    .background(if (selected) accent else Color.White.copy(alpha = .12f))
                    .selectable(selected, role = Role.RadioButton) { percent = value },
                    contentAlignment = Alignment.Center) {
                    Text("$value%", style = MaterialTheme.typography.labelLarge,
                        color = if (selected) Story.Scenario.background else Color.White)
                }
            }
        }
    }
    Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Total spending would fall to ${money(result)}", style = MaterialTheme.typography.titleLarge)
        Box(Modifier.fillMaxWidth().height(24.dp).clip(CircleShape).background(accent)) {
            Box(Modifier.fillMaxWidth(ratio).fillMaxHeight().background(Color(0xFFAE9BFA)))
        }
        Text("Recorded spending · ${money(spending.total)}", color = storyMuted, style = MaterialTheme.typography.bodyMedium)
    }
    val adjusted = cash?.cashLeft?.plus(reduction)
    if (adjusted != null) {
        val label = if (adjusted < 0) "Remaining shortfall" else "Cash left after expenses"
        Highlight(money(abs(adjusted)), "$label with the same income.", accent)
    } else {
        Highlight(money(category.total - reduction), "Your revised ${category.name} total for this period.", accent)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PurchaseBreakdown(vm: BuddyModel, slice: ExpenseSlice, close: () -> Unit) {
    val rows = remember(slice) { slice.rows.sortedByDescending { it.expensePaise } }
    var selected by remember { mutableStateOf<Rec?>(null) }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(slice.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                SmallButton("X", "Close purchases", close)
            }
            Text(money(rows.sumOf { it.expensePaise }), style = MaterialTheme.typography.headlineMedium)
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(vertical = 12.dp)) {
                items(rows, key = { it.str("id") }) { row ->
                    LedgerExpenseRow(vm, row, showDate = true) { selected = row }
                }
            }
        }
    }
    selected?.let { row -> LedgerDetails(vm, row) { selected = null } }
}
