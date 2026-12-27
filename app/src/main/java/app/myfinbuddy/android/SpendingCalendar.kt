package app.myfinbuddy.android

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.launch

private val weekLabels = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

@Composable
internal fun SpendingCalendar(
    vm: BuddyModel,
    month: YearMonth,
    picked: LocalDate?,
    changeMonth: (YearMonth, LocalDate?) -> Unit,
    showExpense: (Rec) -> Unit,
) {
    val rows = vm.rows("expenses")
    val today = vm.today
    val calendar = remember(rows, month, today) { expenseCalendar(rows, month, today) }
    val day = calendar.selection(picked, today)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()

    LazyColumn(
        state = list,
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("month") {
            CalendarMonth(
                calendar = calendar,
                selected = day.date,
                today = today,
                move = changeMonth,
                pick = { date ->
                    changeMonth(month, date)
                    val details = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == 1 }
                    if (details == null || details.offset + details.size > list.layoutInfo.viewportEndOffset) {
                        scope.launch { list.animateScrollToItem(1) }
                    }
                },
            )
        }
        item("selected-day") {
            Panel {
                Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text(formatDate(day.date.toString()), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.titleMedium)
                    Text(money(day.total), style = MaterialTheme.typography.headlineMedium)
                    val count = day.expenses.size
                    Text(
                        if (count == 0) "No expenses recorded on this day."
                        else "$count ${if (count == 1) "expense" else "expenses"}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        items(day.expenses, key = { "day-expense-" + it.str("id") }) { row ->
            LedgerExpenseRow(vm, row, showDate = false) { showExpense(row) }
        }
        if (calendar.total > 0) {
            item("streak") { CalendarStreak(calendar.streak) }
        }
    }
}

@Composable
private fun CalendarMonth(
    calendar: ExpenseCalendar,
    selected: LocalDate,
    today: LocalDate,
    move: (YearMonth, LocalDate?) -> Unit,
    pick: (LocalDate) -> Unit,
) {
    val month = calendar.month
    val currentMonth = YearMonth.from(today)
    val colors = MaterialTheme.colorScheme
    val offset = month.atDay(1).dayOfWeek.value - 1
    val positions: List<ExpenseDay?> = List(offset) { null } + calendar.days
    val useShortWeekLabels = LocalDensity.current.fontScale > 1.25f
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(month, Modifier.weight(1f), label = "Calendar month") { displayed ->
                Text(displayed.format(insightMonthFormat), style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() })
            }
            IconButton(onClick = { move(month.minusMonths(1), null) },
                modifier = Modifier.semantics { contentDescription = "Previous calendar month" }) {
                Glyph("ChevronLeft")
            }
            IconButton(onClick = { move(month.plusMonths(1), null) }, enabled = month < currentMonth,
                modifier = Modifier.semantics { contentDescription = "Next calendar month" }) {
                Glyph("ChevronRight", tint = if (month < currentMonth) colors.onSurface else colors.outline)
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Spent this month", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Text(money(calendar.total), style = MaterialTheme.typography.headlineMedium)
            }
            OutlinedButton(onClick = { move(currentMonth, today) }) { Text("Today") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            weekLabels.forEach { label ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(if (useShortWeekLabels) label.take(2) else label,
                        style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Clip)
                }
            }
        }
        positions.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(7) { column ->
                    val day = week.getOrNull(column)
                    if (day == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        CalendarCell(day, today, day.date == selected, Modifier.weight(1f)) { pick(day.date) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Less", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            repeat(5) { level ->
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(4.dp)).background(calendarTone(level)))
            }
            Text("More", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}

private fun spendLevel(paise: Long): Int = when {
    paise >= 500_000L -> 4
    paise >= 100_000L -> 3
    paise >= 50_000L -> 2
    paise > 0 -> 1
    else -> 0
}

@Composable
private fun calendarTone(level: Int): Color {
    val colors = MaterialTheme.colorScheme
    return lerp(colors.surfaceContainer, colors.primary, level * .105f)
}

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
    modifier: Modifier,
    pick: () -> Unit,
) {
    val future = day.date > today && day.expenses.isEmpty()
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(10.dp)
    val background by animateColorAsState(
        if (future) colors.surface else calendarTone(spendLevel(day.total)), label = "Day spending color",
    )
    val marker = if (selected) colors.primary else Color.Transparent
    val description = if (future) "${formatDate(day.date.toString())}, future date"
        else "${formatDate(day.date.toString())}, ${money(day.total)}"
    val largeText = LocalDensity.current.fontScale > 1.25f
    Column(
        modifier
            .heightIn(min = 53.dp)
            .clip(shape)
            .background(background)
            .border(if (selected) 1.5.dp else 0.dp, marker, shape)
            .selectable(selected, enabled = !future, role = Role.Button, onClick = pick)
            .semantics { contentDescription = description }
            .padding(horizontal = 1.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(day.date.dayOfMonth.toString(), Modifier.clearAndSetSemantics { },
            style = MaterialTheme.typography.labelMedium,
            color = when {
                future -> colors.onSurfaceVariant.copy(alpha = .6f)
                day.date == today -> colors.primary
                else -> colors.onSurface
            })
        if (!future && !largeText) {
            Text(compactCalendarAmount(day.total), Modifier.clearAndSetSemantics { },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        } else if (!future && day.total > 0) {
            Box(Modifier.padding(top = 3.dp).size(5.dp).background(colors.primary, CircleShape))
        }
    }
}

@Composable
private fun CalendarStreak(streak: NoExpenseStreak?) {
    Panel("mint") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Glyph("Flame", 20, MaterialTheme.colorScheme.primary)
            Text("Longest no-spend streak", style = MaterialTheme.typography.titleMedium)
        }
        Text(if (streak == null) "0 days" else "${streak.days} ${if (streak.days == 1) "day" else "days"}",
            style = MaterialTheme.typography.headlineSmall)
        Text(
            when {
                streak == null -> "An expense was recorded each day."
                streak.days == 1 -> "No expenses recorded on ${formatDate(streak.start.toString())}."
                else -> "${formatDate(streak.start.toString())} – ${formatDate(streak.end.toString())}"
            },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
