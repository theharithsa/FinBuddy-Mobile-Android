package app.myfinbuddy.android

import android.app.DatePickerDialog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private val holdingKinds = listOf("Savings", "Mutual fund / SIP", "FD / RD", "EPF / PPF / NPS", "Gold", "Shares", "Other")
internal fun inputAmount(amount: Long) = BigDecimal.valueOf(amount, 2).stripTrailingZeros().toPlainString()

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun PlanEditor(vm: BuddyModel, form: PlanEdit, close: () -> Unit) {
    val id = form.row.str("id")
    val creating = id.isEmpty()
    val title = when (form.kind) {
        "holdings" -> if (creating) "Add a holding" else "Update value"
        "goals" -> if (creating) "New goal" else "Edit goal"
        "schedules" -> if (form.row.str("type").ifEmpty { form.defaultType } == "RD") "Recurring deposit" else "Monthly investment"
        "budgetTemplates" -> if (creating) "Save limits" else "Edit template"
        "budgets" -> if (creating) "New budget" else "Category limit"
        else -> "Deposit calculator"
    }
    var confirm by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val dismiss = {
        scope.launch { sheet.hide(); close() }
        Unit
    }
    ModalBottomSheet(
        onDismissRequest = close, sheetState = sheet,
        modifier = Modifier.imePadding()
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                IconButton(onClick = dismiss, enabled = !vm.busy, modifier = Modifier.semantics { contentDescription = "Close" }) {
                    Glyph("X")
                }
            }
            val save: (Rec) -> Unit = { values ->
                vm.save(form.kind, if (creating) values else values + ("id" to id), dismiss)
            }
            when (form.kind) {
                "holdings" -> HoldingFields(vm, form.row, save)
                "goals" -> GoalFields(vm, form.row, save)
                "budgetTemplates" -> TemplateFields(vm, form.row, save)
                "budgets" -> BudgetFields(vm, form.row, dismiss, save)
                else -> ScheduleFields(vm, form, dismiss, save)
            }
            if (!creating) {
                val blocked = form.kind == "goals" && vm.rows("schedules").any { it.str("goalId") == id }
                if (blocked) PlanCaption("Unlink the recurring contributions before removing this goal.")
                else TextButton(onClick = { confirm = true }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            }
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            vm.problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
    if (confirm) {
        val inUse = form.kind == "holdings" && vm.rows("goals").any { goal ->
            goal.planRows("allocations").any { it.str("holdingId") == id }
        }
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Remove ${form.row.str("name").ifEmpty { form.row.str("category") }}?") },
            text = { Text(if (inUse) "This value will no longer count towards linked goals." else "This removes the record from this profile.") },
            confirmButton = {
                TextButton(enabled = !vm.busy, onClick = {
                    confirm = false
                    vm.delete(form.kind, id, dismiss)
                }) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } }
        )
    }
}

@Composable private fun HoldingFields(vm: BuddyModel, row: Rec, save: (Rec) -> Unit) {
    var name by rememberSaveable { mutableStateOf(row.str("name")) }
    var amount by rememberSaveable { mutableStateOf(if (row.isEmpty()) "" else inputAmount(row.long("amountPaise"))) }
    var kind by rememberSaveable { mutableStateOf(row.str("kind").ifBlank { "Savings" }) }
    var asOf by rememberSaveable { mutableStateOf(row.str("asOf").ifBlank { vm.today.toString() }) }
    val context = LocalContext.current
    val paise = parsePaise(amount)
    Field("Name", name, { name = it.take(80) })
    Field("Latest value (₹)", amount, { amount = it }, true)
    Choice("Type", kind, holdingKinds) { kind = it }
    OutlinedButton(modifier = Modifier.fillMaxWidth(), onClick = {
        val day = runCatching { LocalDate.parse(asOf) }.getOrDefault(vm.today)
        DatePickerDialog(context, { _, y, m, d -> asOf = LocalDate.of(y, m + 1, d).toString() },
            day.year, day.monthValue - 1, day.dayOfMonth).apply {
            datePicker.maxDate = System.currentTimeMillis()
            show()
        }
    }) {
        Glyph("CalendarDays", 20)
        Spacer(Modifier.width(8.dp))
        Text("As of ${formatDate(asOf)}")
    }
    PlanCaption("The latest value replaces the previous one. It won’t change your income or expenses.")
    if (amount.isNotEmpty() && paise == null) AmountHint()
    Action("Save value", !vm.busy && name.isNotBlank() && paise != null && kind in holdingKinds) {
        save(mapOf("name" to name.trim(), "amountPaise" to paise, "kind" to kind, "asOf" to asOf))
    }
}

@Composable private fun BudgetFields(vm: BuddyModel, row: Rec, close: () -> Unit, save: (Rec) -> Unit) {
    val name = row.str("category")
    val used = vm.rows("budgets").map { it.str("category") }.toSet()
    val choices = ((if (name.isNotBlank() && (row.str("id").isNotEmpty() || name !in used)) listOf(name) else emptyList()) + vm.categoryNames.filterNot { it in used }).distinct()
    if (choices.isEmpty()) {
        PlanCaption("All categories have limits. Open a limit to edit it.")
        return
    }
    var category by rememberSaveable { mutableStateOf(choices.first()) }
    var limit by rememberSaveable { mutableStateOf(if (row.isEmpty()) "" else BigDecimal.valueOf(row.num("limit")).stripTrailingZeros().toPlainString()) }
    val paise = parsePaise(limit)
    CategoryChoice(vm, category, choices) { category = it }
    Field("Monthly limit (₹)", limit, { limit = it }, true)
    if (limit.isNotBlank() && (paise ?: 0L) <= 0L) AmountHint()
    if (vm.canRead("expenses")) {
        val spent = spendingPeriod(vm.rows("expenses"), vm.month, vm.today).categories[category] ?: 0L
        Panel {
            PlanPair("Spent in ${vm.month.planLabel()}", money(spent))
            if (paise != null && paise > 0L) PlanTrack(spent, paise, jade)
            TextButton(onClick = { close(); vm.expenseFilter = category; vm.go("expenses") }) {
                Text("See expenses")
            }
        }
    }
    Action("Save limit", !vm.busy && (paise ?: 0L) > 0 && category in choices) {
        save(mapOf("category" to category, "limit" to requireNotNull(paise) / 100.0))
    }
}

@Composable internal fun AmountHint() {
    Text("Enter a valid rupee amount with up to two decimal places.", color = MaterialTheme.colorScheme.error)
}

@Composable internal fun MonthControl(label: String, month: YearMonth, set: (YearMonth) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PlanCaption(label, Modifier.weight(1f))
        IconButton(onClick = { set(month.minusMonths(1)) }, enabled = month > YearMonth.of(1, 1),
            modifier = Modifier.semantics { contentDescription = "Earlier $label" }) { Glyph("ChevronLeft") }
        TextButton(onClick = { open = true }) { Text(month.planLabel()) }
        IconButton(onClick = { set(month.plusMonths(1)) }, enabled = month < YearMonth.of(9999, 12),
            modifier = Modifier.semantics { contentDescription = "Later $label" }) { Glyph("ChevronRight") }
    }
    if (open) {
        val months = java.time.Month.values().map { it.getDisplayName(TextStyle.FULL, Locale.ENGLISH) }
        var year by remember { mutableStateOf(month.year.toString()) }
        var choice by remember { mutableStateOf(months[month.monthValue - 1]) }
        val valid = year.toIntOrNull()?.takeIf { it in 1..9999 }
        AlertDialog(onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choice("Month", choice, months) { choice = it }
                    Field("Year", year, { year = it.take(4) }, true)
                }
            },
            confirmButton = { TextButton(enabled = valid != null, onClick = {
                valid?.let { set(YearMonth.of(it, months.indexOf(choice) + 1)) }
                open = false
            }) { Text("Apply") } },
            dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } }
        )
    }
}

@Composable private fun GoalFields(vm: BuddyModel, row: Rec, save: (Rec) -> Unit) {
    var name by rememberSaveable { mutableStateOf(row.str("name")) }
    var amount by rememberSaveable { mutableStateOf(if (row.isEmpty()) "" else inputAmount(row.long("targetPaise"))) }
    var month by remember { mutableStateOf(planMonth(row.str("targetMonth")) ?: YearMonth.from(vm.today).plusYears(1)) }
    val paise = parsePaise(amount)
    val holdings = vm.rows("holdings")
    val existing = row.planRows("allocations")
    val links = remember {
        mutableStateMapOf<String, String>().apply {
            existing.forEach { put(it.str("holdingId"), inputAmount(it.long("basisPoints"))) }
        }
    }
    val used = vm.rows("goals").filterNot { it.str("id") == row.str("id") }.flatMap { it.planRows("allocations") }
        .groupBy { it.str("holdingId") }.mapValues { (_, all) -> all.sumOf { it.long("basisPoints") } }
    Field("Goal name", name, { name = it.take(160) })
    Field("Target amount (₹)", amount, { amount = it }, true)
    if (amount.isNotEmpty() && (paise ?: 0L) <= 0L) AmountHint()
    MonthControl("Target month", month) { month = it }
    Text("Link savings", style = MaterialTheme.typography.titleMedium)
    if (holdings.isEmpty()) PlanCaption("Add a balance in Savings to link it to this goal.")
    val missing = existing.filter { share -> holdings.none { it.str("id") == share.str("holdingId") } }
    if (missing.isNotEmpty()) {
        PlanCaption(if (vm.canRead("holdings")) "A linked holding was removed. Saving removes the missing link."
            else "Some linked holdings are hidden. Saving keeps their shares unchanged.")
    }
    for (holding in holdings) {
        val id = holding.str("id")
        val remaining = 10000L - (used[id] ?: 0L)
        val selected = id in links
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(selected, enabled = remaining > 0L || selected,
                    onCheckedChange = { on -> if (on) links[id] = inputAmount(remaining) else links.remove(id) },
                    modifier = Modifier.semantics { contentDescription = holding.str("name") })
                Text(holding.str("name"), Modifier.weight(1f))
                Text(money(holding.long("amountPaise")), style = MaterialTheme.typography.bodyMedium)
            }
            PlanCaption("${inputAmount(remaining)}% available · ${formatDate(holding.str("asOf"))}")
            AnimatedVisibility(selected) {
                Column {
                    val raw = links[id].orEmpty()
                    val basis = parsePaise(raw) ?: 0L
                    Field("Share (%)", raw, { links[id] = it }, true)
                    if (basis in 1..remaining) PlanPair("Linked", money(holding.long("amountPaise") * basis / 10000L))
                    else Text("Choose up to ${inputAmount(remaining)}%.", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    val allocations = holdings.filter { it.str("id") in links }.map { holding ->
        val id = holding.str("id")
        mapOf("holdingId" to id, "basisPoints" to (parsePaise(links[id].orEmpty()) ?: 0L))
    } + if (vm.canRead("holdings")) emptyList() else missing
    val valid = allocations.all { it.long("basisPoints") in 1..(10000L - (used[it.str("holdingId")] ?: 0L)) }
    if (allocations.size > 30) PlanCaption("Link up to 30 holdings.")
    Action("Save goal", !vm.busy && valid && allocations.size <= 30 && name.isNotBlank() && (paise ?: 0L) > 0) {
        save(mapOf("name" to name.trim(), "targetPaise" to paise, "targetMonth" to month.toString(), "allocations" to allocations))
    }
}
