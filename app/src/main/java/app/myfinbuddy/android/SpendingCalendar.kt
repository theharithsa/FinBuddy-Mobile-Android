package app.myfinbuddy.android

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit.MONTHS
import kotlin.math.sqrt
import kotlinx.coroutines.launch

private val weekLabels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
private val firstMonth = YearMonth.of(1, 1)

@Composable
internal fun SpendingCalendar(
    vm: BuddyModel,
    month: YearMonth,
    picked: LocalDate?,
    onClose: () -> Unit,
    onSelection: (YearMonth, LocalDate?) -> Unit,
    showExpense: (Rec) -> Unit,
) {
    val today = vm.today
    val latest = YearMonth.from(today)
    val lastPage = MONTHS.between(firstMonth, latest).toInt()
    val pager = rememberPagerState(
        initialPage = MONTHS.between(firstMonth, month).toInt().coerceIn(0, lastPage),
        pageCount = { lastPage + 1 },
    )
    val scope = rememberCoroutineScope()
    val current = firstMonth.plusMonths(pager.settledPage.toLong())
    LaunchedEffect(current) {
        if (month != current) onSelection(current, null)
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp).heightIn(min = 54.dp),
            verticalAlignment = Alignment.CenterVertically) {
            SmallButton("ArrowLeft", "Back to expenses", onClose)
            Text("Spending calendar", Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleLarge, maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 13.sp, maxFontSize = 21.sp))
            TextButton(onClick = {
                scope.launch {
                    pager.scrollToPage(lastPage)
                    onSelection(latest, today)
                }
            }) { Text("Today", style = MaterialTheme.typography.titleSmall) }
        }
        HorizontalPager(pager, Modifier.fillMaxSize(), verticalAlignment = Alignment.Top) { page ->
            val displayed = firstMonth.plusMonths(page.toLong())
            val rows = vm.rows("expenses")
            val calendar = remember(rows, displayed, today) { expenseCalendar(rows, displayed, today) }
            CalendarMonth(vm, calendar, calendar.selection(picked, today),
                previous = if (page > 0) ({ scope.launch { pager.animateScrollToPage(page - 1) } }) else null,
                next = if (page < lastPage) ({ scope.launch { pager.animateScrollToPage(page + 1) } }) else null,
                select = { date -> onSelection(displayed, date) },
                showExpense = showExpense)
        }
    }
}

@Composable
private fun CalendarMonth(
    vm: BuddyModel,
    calendar: ExpenseCalendar,
    day: ExpenseDay,
    previous: (() -> Unit)?,
    next: (() -> Unit)?,
    select: (LocalDate) -> Unit,
    showExpense: (Rec) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val offset = calendar.month.atDay(1).dayOfWeek.value - 1
    val weeks = (offset + calendar.days.size + 6) / 7
    val peak = calendar.days.maxOf { it.total }.coerceAtLeast(1)
    val largeText = LocalDensity.current.fontScale > 1.25f
    val summary = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val totalWidth = maxWidth * .53f
        LazyColumn(Modifier.fillMaxSize().semantics { contentDescription = "Monthly expenses" },
            contentPadding = PaddingValues(bottom = 20.dp)) {
            item("month") {
                Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(calendar.month.format(insightMonthFormat), Modifier.semantics { heading() },
                            color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
                        Text(money(calendar.total), style = MaterialTheme.typography.headlineLarge)
                    }
                    IconButton(onClick = { previous?.invoke() }, enabled = previous != null,
                        modifier = Modifier.semantics { contentDescription = "Previous calendar month" }) {
                        Glyph("ChevronLeft")
                    }
                    IconButton(onClick = { next?.invoke() }, enabled = next != null,
                        modifier = Modifier.semantics { contentDescription = "Next calendar month" }) {
                        Glyph("ChevronRight")
                    }
                }
                Column(Modifier.padding(horizontal = 10.dp)) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        weekLabels.forEach { label ->
                            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                                Text(if (largeText) label.take(1) else label,
                                    style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                    repeat(weeks) { week ->
                        HorizontalDivider(color = colors.outlineVariant, thickness = .5.dp)
                        Row(Modifier.fillMaxWidth()) {
                            repeat(7) { column ->
                                val date = calendar.days.getOrNull(week * 7 + column - offset)
                                if (date == null) Spacer(Modifier.weight(1f))
                                else CalendarCell(
                                    date, vm.today, date.date == day.date, peak, largeText, Modifier.weight(1f),
                                ) {
                                    select(date.date)
                                    scope.launch { summary.bringIntoView() }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = colors.outlineVariant, thickness = .5.dp)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        val activeDays = calendar.days.count { it.expenses.isNotEmpty() }
                        Text(if (activeDays == 1) "1 spending day" else "$activeDays spending days",
                            Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        if (calendar.total > 0) {
                            Text("Less", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            repeat(4) { index ->
                                Box(Modifier.size(11.dp).background(dayTint(index / 3f), RoundedCornerShape(3.dp)))
                            }
                            Text("More", style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
                // Keep the summary composed even on short screens so a tap can reveal it.
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp).bringIntoViewRequester(summary)
                        .background(colors.surfaceContainer, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(formatDate(day.date.toString()), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.titleMedium)
                        val count = day.expenses.size
                        Text(when (count) {
                            0 -> "No expenses recorded"
                            1 -> "1 expense"
                            else -> "$count expenses"
                        }, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Text(money(day.total), Modifier.widthIn(max = totalWidth),
                        style = MaterialTheme.typography.titleLarge, color = colors.primary)
                }
            }
            items(day.expenses, key = { "day-expense-" + it.str("id") }) { row ->
                Box(Modifier.padding(horizontal = 18.dp)) {
                    LedgerExpenseRow(vm, row, showDate = false) { showExpense(row) }
                }
            }
            if (calendar.total > 0) {
                item("streak") {
                    val streak = calendar.streak
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Glyph("Flame", 20, colors.primary)
                        Column {
                            val days = streak?.days ?: 0
                            Text("Longest no-spend streak · $days " + if (days == 1) "day" else "days",
                                style = MaterialTheme.typography.titleSmall)
                            if (streak != null) {
                                val start = formatDate(streak.start.toString())
                                Text(if (days == 1) start else "$start – ${formatDate(streak.end.toString())}",
                                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun dayTint(strength: Float) = lerp(
    MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.primary, .09f + strength * .32f,
)

private fun compactCalendarAmount(paise: Long): String {
    if (paise < 100_000) return money(paise)
    val (scale, suffix) = when {
        paise >= 1_000_000_000L -> 1_000_000_000L to "Cr"
        paise >= 10_000_000L -> 10_000_000L to "L"
        else -> 100_000L to "k"
    }
    val number = BigDecimal.valueOf(paise).divide(BigDecimal.valueOf(scale), 1, RoundingMode.HALF_UP)
    return "₹${number.stripTrailingZeros().toPlainString()}$suffix"
}

@Composable
private fun CalendarCell(
    day: ExpenseDay,
    today: LocalDate,
    selected: Boolean,
    peak: Long,
    largeText: Boolean,
    modifier: Modifier,
    pick: () -> Unit,
) {
    val future = day.date > today && day.expenses.isEmpty()
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(percent = 24)
    val background by animateColorAsState(when {
        selected -> colors.primary
        day.total > 0 -> dayTint(sqrt(day.total.toFloat() / peak))
        else -> colors.surface
    }, label = "Selected date")
    val ink = when {
        selected -> colors.onPrimary
        future -> colors.onSurfaceVariant.copy(alpha = .55f)
        day.date == today && day.total == 0L -> colors.primary
        else -> colors.onSurface
    }
    val description = if (future) "${formatDate(day.date.toString())}, future date"
        else "${formatDate(day.date.toString())}, ${money(day.total)}"
    // Keep room for taps on narrow phones. Only the column width determines the tile size.
    Box(modifier.heightIn(min = 48.dp).padding(2.dp), contentAlignment = Alignment.Center) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(background)
                .then(if (!selected && day.date == today) Modifier.border(1.dp, colors.primary, shape) else Modifier)
                .selectable(selected, enabled = !future, role = Role.Button, onClick = pick)
                .semantics { contentDescription = description },
            contentAlignment = Alignment.Center,
        ) {
            val compact = largeText || maxHeight < with(LocalDensity.current) { 38.sp.toDp() }
            val detailHeight = if (compact) 8.dp else with(LocalDensity.current) { 15.sp.toDp() }
            val tileWidth = maxWidth
            val dateHeight = (maxHeight - detailHeight - 2.dp).coerceAtLeast(0.dp)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(day.date.dayOfMonth.toString(),
                    Modifier.heightIn(max = dateHeight).clearAndSetSemantics { },
                    style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 1.2.em), color = ink,
                    maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 16.sp),
                    fontWeight = if (selected || day.date == today) FontWeight.Bold else FontWeight.Normal)
                if (day.total > 0L) {
                    Box(Modifier.height(detailHeight), contentAlignment = Alignment.Center) {
                        val amount = compactCalendarAmount(day.total)
                        val style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, lineHeight = 15.sp)
                        val fits = !compact && rememberTextMeasurer().measure(amount, style, softWrap = false)
                            .size.width <= with(LocalDensity.current) { (tileWidth - 4.dp).roundToPx() }
                        if (fits) {
                            Text(amount, Modifier.clearAndSetSemantics { }, color = ink, style = style, maxLines = 1)
                        } else {
                            Box(Modifier.size(5.dp).background(ink, CircleShape))
                        }
                    }
                }
            }
        }
    }
}
