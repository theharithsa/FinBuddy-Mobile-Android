package app.myfinbuddy.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal data class PlanEdit(
    val kind: String, val row: Rec = emptyMap(), val defaultGoal: String = "", val defaultType: String = "RD"
)

@Composable fun PlanningScreen(vm: BuddyModel, dest: String) {
    key(vm.profileId, dest) {
        var editing by remember { mutableStateOf<PlanEdit?>(null) }
        val edit: (PlanEdit) -> Unit = { editing = it }
        when (dest) {
            "savings" -> Savings(vm, edit)
            "vision" -> FinVision(vm, edit)
            "budgets" -> Budgets(vm, edit)
            "overview" -> Overview(vm)
        }
        editing?.let { editor ->
            if (editor.kind == "calculator" || vm.canWrite(editor.kind)) {
                PlanEditor(vm, editor) { editing = null }
            }
        }
    }
}

@Composable private fun PlusAction(label: String, add: () -> Unit) {
    IconButton(onClick = add, modifier = Modifier.semantics { contentDescription = label }) {
        Glyph("Plus")
    }
}

@Composable private fun Savings(vm: BuddyModel, edit: (PlanEdit) -> Unit) {
    val holdings = vm.rows("holdings")
    val total = holdings.sumOf { it.long("amountPaise") }
    val writable = vm.canWrite("holdings")
    Page("Savings", vm, false, {
        if (writable) PlusAction("Add holding") { edit(PlanEdit("holdings")) }
    }) {
        Panel {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1.65f)) {
                    PlanCaption("Recorded value")
                    PlanNumber(total)
                    val dates = holdings.map { it.str("asOf") }.distinct()
                    PlanCaption(if (dates.size == 1) "As of ${formatDate(dates.first())}" else "Latest values")
                }
                Box(Modifier.weight(1f)) { SavingsRing(holdings, total) }
            }
        }
        Section("Your holdings", if (writable) "Add" else "") { edit(PlanEdit("holdings")) }
        for (row in holdings) {
            val kind = row.str("kind")
            val (icon, tone) = holdingStyle(kind)
            Item(icon, row.str("name"), "$kind · ${formatDate(row.str("asOf"))}",
                money(row.long("amountPaise")), tone, if (writable) {
                    { edit(PlanEdit("holdings", row)) }
                } else null)
        }
        if (holdings.isEmpty()) {
            PlanCaption("Record the latest value of your savings account, SIP or fixed deposit.")
            if (writable) Action("Add a holding") { edit(PlanEdit("holdings")) }
        }
        if (vm.canRead("goals")) {
            Section("Goals", "FinVision") { vm.go("vision") }
            val goals = vm.rows("goals")
            if (goals.isEmpty()) {
                Item("Target", "Open FinVision", "Plan a goal or estimate a deposit") { vm.go("vision") }
            }
            val month = YearMonth.from(vm.today)
            val goal = goals.minByOrNull { it.str("targetMonth") }
            if (goal != null) {
                val saved = goalEstimate(goal, holdings, emptyList(), month).saved
                val target = goal.long("targetPaise")
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).clickable { vm.go("vision") }) {
                    Panel("purple") {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(goal.str("name"), Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            Glyph("ArrowRight")
                        }
                        PlanCaption("${money(saved)} saved of ${money(target)}")
                        Spacer(Modifier.height(12.dp))
                        PlanTrack(saved, target, plum)
                        Spacer(Modifier.height(10.dp))
                        PlanCaption("Target · ${planMonth(goal.str("targetMonth"))?.planLabel().orEmpty()}")
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        PlanCaption("Update each value when you check it. Holdings stay separate from monthly spending.")
    }
}

@Composable private fun FinVision(vm: BuddyModel, edit: (PlanEdit) -> Unit) {
    val state = vm.rows("planningState").firstOrNull()
    val ready = state == null || state.flag("adopted")
    val canWrite = ready && vm.canWrite("goals")
    val month = YearMonth.from(vm.today)
    val goals = vm.rows("goals").sortedBy { it.str("targetMonth") }
    val holdings = vm.rows("holdings")
    val schedules = vm.rows("schedules")
    var selected by rememberSaveable { mutableStateOf("") }
    val goal = goals.find { it.str("id") == selected } ?: goals.find { it.str("targetMonth") >= month.toString() }
        ?: goals.firstOrNull()
    Page("FinVision", vm, true, {
        if (canWrite) PlusAction("New goal") { edit(PlanEdit("goals")) }
    }) {
        if (state != null && !state.flag("available")) {
            Text("Planning is unavailable", style = MaterialTheme.typography.titleLarge)
            PlanCaption(state.str("error").ifBlank { "You can still estimate a recurring deposit." })
            if (state.str("error").isNotBlank()) Action("Refresh plan", !vm.busy) { vm.refresh() }
        } else if (!ready) {
            if (vm.profileId.isEmpty() && !vm.demo) Adoption(vm)
        } else {
            if (goals.size > 1) {
                val labels = goals.mapIndexed { i, g -> "${i + 1}. ${g.str("name")}" }
                Choice("View goal", labels[goals.indexOf(goal).coerceAtLeast(0)], labels) {
                    selected = goals[labels.indexOf(it)].str("id")
                }
            }
            if (goal != null) {
                key(goal.str("id")) { Outlook(vm, goal, month, holdings, schedules, canWrite, edit) }
            } else {
                Panel("purple") {
                    Text("What are you saving for?", style = MaterialTheme.typography.titleLarge)
                    PlanCaption("Choose a target and a month. Link what you’ve already set aside.")
                }
            }
            if (canWrite) {
                Section("Your goals", "Add goal") { edit(PlanEdit("goals")) }
                if (goals.isEmpty()) Action("Add a goal") { edit(PlanEdit("goals")) }
                goals.forEach { item ->
                    val saved = goalEstimate(item, holdings, emptyList(), month).saved
                    Item("Target", item.str("name"), "${money(saved)} of ${money(item.long("targetPaise"))} · ${item.str("targetMonth")}") {
                        selected = item.str("id")
                        edit(PlanEdit("goals", item))
                    }
                }
            }
            Section("Contributions")
            var activeTotal = 0L
            schedules.forEach { row ->
                val linked = goals.find { it.str("id") == row.str("goalId") }
                val end = planMonth(row.str("endMonth")) ?: linked?.let { planMonth(it.str("targetMonth")) }
                val first = planMonth(row.str("startMonth"))
                val detail = if (first != null && end != null) {
                    "${estimateLabel(depositEstimate(row, first, end).value)} by ${end.planLabel()}"
                } else first?.let { "From ${it.planLabel()}" }.orEmpty()
                val last = planMonth(row.str("endMonth"))
                if (first != null && first <= month && (last == null || month <= last)) {
                    activeTotal += row.long("monthlyPaise")
                }
                Item("Repeat2", row.str("name"),
                    listOfNotNull(linked?.str("name"), detail).joinToString(" · "),
                    "${money(row.long("monthlyPaise"))}/mo", "blue",
                    if (vm.canWrite("schedules")) { { edit(PlanEdit("schedules", row)) } } else null)
            }
            PlanPair("Planned this month", money(activeTotal))
            if (vm.canRead("holdings")) PlanPair("Recorded savings", money(holdings.sumOf { it.long("amountPaise") }))
            if (vm.canWrite("schedules")) {
                val goalId = goal?.str("id").orEmpty()
                Action("Add recurring deposit", !vm.busy, true) { edit(PlanEdit("schedules", defaultGoal = goalId)) }
                Action("Add SIP", !vm.busy, true) { edit(PlanEdit("schedules", defaultGoal = goalId, defaultType = "MF_SIP")) }
            }
        }
        TextButton(onClick = { edit(PlanEdit("calculator")) }) { Text("Estimate a deposit") }
        var details by remember { mutableStateOf(false) }
        TextButton(onClick = { details = !details }) {
            Text("How estimates work")
            Glyph(if (details) "ChevronUp" else "ChevronDown", 19)
        }
        AnimatedVisibility(details) {
            PlanCaption("Deposits begin each month. Recurring deposits compound quarterly. Other plans use the annual return you enter. Linked savings stay at their recorded value. Growth stops at maturity. Estimates exclude taxes and bank-specific rounding.")
        }
    }
}

@Composable private fun Outlook(
    vm: BuddyModel, goal: Rec, month: YearMonth, holdings: List<Rec>, schedules: List<Rec>,
    editable: Boolean, edit: (PlanEdit) -> Unit
) {
    val target = planMonth(goal.str("targetMonth")) ?: return
    val forecast = goalEstimate(goal, holdings, schedules, month)
    val expired = target < month
    val linked = schedules.filter { it.str("goalId") == goal.str("id") }
    var showMonths by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(goal.str("name"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if (editable) IconButton(onClick = { edit(PlanEdit("goals", goal)) },
            modifier = Modifier.semantics { contentDescription = "Edit goal" }) { Glyph("Pencil") }
    }
    Panel {
        PlanCaption(if (expired) "Recorded for this goal" else "Estimate for ${target.planLabel()}")
        PlanNumber(if (expired) forecast.saved else forecast.value)
        Spacer(Modifier.height(10.dp))
        when {
            expired -> PlanCaption("The target month has passed. Review your savings or change the date.")
            forecast.gap == null -> PlanCaption("Estimate exceeds the supported range. Review the rate and term.")
            else -> {
                GoalTrend(goal, holdings, schedules, month, target, forecast.saved)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    val gap = forecast.gap
                    Text(if (gap > 0) "${money(gap)} gap" else "Target covered",
                        Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { showMonths = true }) { Text("Projection"); Glyph("ChevronRight", 18) }
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    PlanPair("Linked savings", money(forecast.saved))
    if ((forecast.past ?: 0L) > 0) PlanPair("Earlier deposits", estimateLabel(forecast.past))
    PlanPair("Planned deposits", estimateLabel(forecast.future))
    PlanPair("Estimated growth", estimateLabel(forecast.interest))
    if (forecast.missing) {
        PlanCaption(if (vm.canRead("holdings")) "A linked holding is missing. Review this goal."
        else "Linked holdings are not accessible. This estimate excludes their balances.")
    }
    if (linked.isNotEmpty() && vm.canWrite("schedules")) {
        Spacer(Modifier.height(8.dp))
        val row = linked.firstOrNull { it.str("type") == "RD" } ?: linked.first()
        Action("Adjust monthly deposit", !vm.busy) { edit(PlanEdit("schedules", row)) }
    }
    Spacer(Modifier.height(8.dp))
    PlanCaption(if (forecast.extraMonthly != null && forecast.extraMonthly > 0L)
        "An extra ${money(forecast.extraMonthly)} each month would cover this estimated gap before any extra interest."
        else "Estimates use your assumed rates. Actual returns can differ.")
    if (showMonths) ProjectionSheet(goal, holdings, schedules, month, target) { showMonths = false }
}

@Composable private fun SelectedMonth(vm: BuddyModel) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { vm.month = vm.month.minusMonths(1) },
            modifier = Modifier.semantics { contentDescription = "Previous month" }) { Glyph("ChevronLeft") }
        Text(vm.month.planLabel(), fontWeight = FontWeight.Medium)
        IconButton(onClick = { vm.month = vm.month.plusMonths(1) },
            enabled = vm.month < YearMonth.from(vm.today),
            modifier = Modifier.semantics { contentDescription = "Next month" }) { Glyph("ChevronRight") }
    }
}

private fun BuddyModel.inspectCategory(name: String) {
    expenseFilter = name
    go("expenses")
}

@Composable private fun Budgets(vm: BuddyModel, edit: (PlanEdit) -> Unit) {
    val writable = vm.canWrite("budgets")
    val canSeeSpending = vm.canRead("expenses")
    val budgets = vm.rows("budgets")
    val period = spendingPeriod(vm.rows("expenses"), vm.month, vm.today)
    val categories = budgets.map { it.str("category") }.toSet()
    val limit = budgets.sumOf { (it.num("limit") * 100).roundToLong() }
    val spent = period.categories.filterKeys { it in categories }.values.sum()
    Page("Budgets", vm, true, {
        if (writable) PlusAction("Set a category limit") { edit(PlanEdit("budgets")) }
    }) {
        SelectedMonth(vm)
        Panel("mint") {
            val remaining = limit - spent
            PlanCaption(if (!canSeeSpending) "Monthly limits" else if (remaining < 0) "Over budget" else "Left in category budgets")
            PlanNumber(if (canSeeSpending) abs(remaining) else limit)
            if (canSeeSpending) {
                Spacer(Modifier.height(10.dp))
                PlanTrack(spent, limit, jade)
                PlanPair("Spent ${money(spent)}", "of ${money(limit)}")
            } else PlanCaption("Expense access is needed to compare spending.")
        }
        Section("Category limits", if (writable) "Add" else "") { edit(PlanEdit("budgets")) }
        if (budgets.isEmpty()) PlanCaption("Add a monthly limit to track a spending category.")
        for (b in budgets) {
            val name = b.str("category")
            val cap = (b.num("limit") * 100).roundToLong()
            val used = period.categories[name] ?: 0L
            val (icon, tone) = vm.categoryMark(name)
            val (_, tint) = itemColors(tone)
            val percentage = (100.0 * used / cap.coerceAtLeast(1)).roundToInt()
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).animateContentSize()) {
                Item(icon, name, "", if (canSeeSpending) "$percentage%" else money(cap), tone,
                    when {
                        writable -> { { edit(PlanEdit("budgets", b)) } }
                        canSeeSpending -> { { vm.inspectCategory(name) } }
                        else -> null
                    })
                if (canSeeSpending) {
                    PlanTrack(used, cap, if (used > cap) MaterialTheme.colorScheme.error else tint)
                    PlanPair("${money(used)} of ${money(cap)}", "${money(abs(cap - used))} ${if (cap < used) "over" else "left"}")
                }
            }
        }
        PlanCaption("Monthly limits repeat. Only expenses in budgeted categories count here.")
        if (vm.profileId.isEmpty() && writable) BudgetTemplates(vm, edit)
    }
}

@Composable private fun Overview(vm: BuddyModel) {
    val period = spendingPeriod(vm.rows("expenses"), vm.month, vm.today)
    val leaders = period.categories.entries.sortedByDescending { it.value }
    val largest = period.items.maxByOrNull { it.expensePaise() }
    val days = period.daily.size
    Page("Overview", vm) {
        SelectedMonth(vm)
        Panel {
            PlanCaption(if (days > 0) "Days 1–$days · ${vm.month.planLabel()}" else vm.month.planLabel())
            PlanNumber(period.total)
            Spacer(Modifier.height(10.dp))
            SpendingBars(period.daily)
        }
        Spacer(Modifier.height(8.dp))
        if (days > 0) PlanPair("Daily average", money((period.total.toDouble() / days).roundToLong()))
        if (largest != null) {
            PlanPair("Largest expense", money(largest.expensePaise()))
            PlanPair("Top category", leaders.first().key)
        }
        period.change?.let { change ->
            PlanPair("vs ${vm.month.minusMonths(1).planLabel()}",
                (if (change > 0) "+" else if (change < 0) "−" else "") + money(abs(change)))
            PlanCaption("Compared through day ${period.comparisonDays} of both months.")
        }
        Section("By category", if (vm.canRead("budgets")) "Budgets" else "") { vm.go("budgets") }
        for ((name, amount) in leaders) {
            val (icon, tone) = vm.categoryMark(name)
            val share = (100.0 * amount / period.total.coerceAtLeast(1)).roundToInt()
            Item(icon, name, "$share% of spending", money(amount), tone) { vm.inspectCategory(name) }
        }
        if (period.items.isEmpty()) {
            PlanCaption("No expenses for this month.")
            if (vm.canWrite("expenses")) Action("Add expense") { vm.addExpense = emptyMap() }
        }
    }
}
