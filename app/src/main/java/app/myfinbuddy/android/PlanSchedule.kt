package app.myfinbuddy.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.math.BigDecimal
import java.time.YearMonth

@Composable internal fun ScheduleFields(vm: BuddyModel, form: PlanEdit, dismiss: () -> Unit, save: (Rec) -> Unit) {
    val calculator = form.kind == "calculator"
    val row = form.row
    val creating = row.isEmpty()
    val month = YearMonth.from(vm.today)
    val goals = vm.rows("goals")
    val schedules = vm.rows("schedules")
    val holdings = vm.rows("holdings")
    val instruments = planInstruments.toMutableMap()
    if (row.str("type").isNotBlank()) instruments.putIfAbsent(row.str("type"), row.str("type"))
    val links = mutableMapOf("" to "Keep unlinked")
    goals.forEachIndexed { index, g -> links["goal:${g.str("id")}"] = "${index + 1}. ${g.str("name")}" }
    planAssetCategories.forEach { (id, label) -> links["asset:$id"] = "Asset · $label" }
    if (row.str("assetKey").isNotBlank()) links.putIfAbsent("asset:${row.str("assetKey")}", row.str("assetKey"))
    val initialGoal = row.str("goalId").ifEmpty { form.defaultGoal }
    var link by rememberSaveable {
        mutableStateOf(when {
            initialGoal.isNotEmpty() -> "goal:$initialGoal"
            row.str("assetKey").isNotEmpty() -> "asset:${row.str("assetKey")}"
            else -> ""
        })
    }
    val goal = goals.find { link == "goal:${it.str("id")}" }
    val target = goal?.let { planMonth(it.str("targetMonth")) }
    var name by rememberSaveable { mutableStateOf(row.str("name")) }
    var type by rememberSaveable { mutableStateOf(row.str("type").ifBlank { form.defaultType }) }
    var rate by rememberSaveable {
        mutableStateOf(if (creating) "" else BigDecimal.valueOf(row.num("annualRate")).movePointRight(2).stripTrailingZeros().toPlainString())
    }
    var amount by rememberSaveable { mutableStateOf(if (creating) "" else inputAmount(row.long("monthlyPaise"))) }
    var first by remember { mutableStateOf(planMonth(row.str("startMonth")) ?: month) }
    var end by remember { mutableStateOf(planMonth(row.str("endMonth")) ?: first.plusMonths(11)) }
    var term by rememberSaveable { mutableStateOf("12") }
    val byTerm = "Number of months"
    val byEnd = "Choose end month"
    val untilGoal = if (goal == null) "Ongoing" else "Until goal date"
    var period by rememberSaveable {
        mutableStateOf(when {
            row.str("endMonth").isNotEmpty() -> byEnd
            calculator || creating && type == "RD" && goal == null -> byTerm
            else -> ""
        })
    }
    var includeHistory by rememberSaveable { mutableStateOf(row.flag("includePastInstalments")) }
    var booked by rememberSaveable { mutableStateOf(row.str("balanceThroughMonth") >= month.toString()) }
    val includeEarlier = !calculator && first < month && includeHistory
    val count = term.toLongOrNull()?.takeIf { it in 1..120_000L }
    val last = when (period) {
        byTerm -> count?.let { first.plusMonths(it - 1) }?.takeIf { it.year <= 9999 }
        byEnd -> end
        else -> null
    }
    val through = if (period.isEmpty()) target else last
    val paise = parsePaise(amount)
    val decimalRate = if (rate.isBlank()) 0.0 else rate.toDoubleOrNull()?.div(100.0)
    val validRate = decimalRate != null && decimalRate in 0.0..2.0
    val validTerm = if (period.isEmpty()) type != "RD" || goal != null || !creating
        else last != null && last >= first
    val ready = validRate && validTerm && (paise ?: 0L) > 0 && link in links
    val proposed: Rec = mapOf(
        "name" to name.trim().ifEmpty { instruments[type] ?: "Monthly investment" },
        "monthlyPaise" to paise, "startMonth" to first.toString(), "endMonth" to last?.toString(),
        "type" to type, "annualRate" to decimalRate,
        "goalId" to goal?.str("id"), "assetKey" to link.takeIf { it.startsWith("asset:") }?.substringAfter(':'),
        "includePastInstalments" to includeEarlier,
        "balanceThroughMonth" to if (!includeEarlier && first <= month && booked) month.toString() else null
    )
    val preview = if (ready && through != null) depositEstimate(proposed, first, through) else null
    val projection = if (preview != null && goal != null && target != null && target >= month) {
        val others = schedules.filterNot { it.str("id") == row.str("id") }
        goalEstimate(goal, holdings, others + listOf(proposed), month)
    } else null
    Column(Modifier.animateContentSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Field("Monthly deposit (₹)", amount, { amount = it }, true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            listOf(5000, 7500, 9500).forEach { rupees ->
                FilterChip(onClick = { amount = rupees.toString() }, selected = paise == rupees * 100L,
                    label = { Text(money(rupees * 100L)) })
            }
        }
        if (amount.isNotEmpty() && (paise ?: 0L) <= 0L) AmountHint()
        if (preview != null && through != null) {
            Panel("purple") {
                if (projection != null && target != null) {
                    PlanCaption("Goal estimate · ${target.planLabel()}")
                    PlanNumber(projection.value)
                    PlanPair("Linked savings", money(projection.saved))
                    if ((projection.past ?: 0L) > 0L) PlanPair("Earlier deposits", estimateLabel(projection.past))
                    PlanPair("Planned deposits", estimateLabel(projection.future))
                    PlanPair("Estimated growth", estimateLabel(projection.interest))
                } else {
                    PlanCaption("Estimated maturity · ${through.planLabel()}")
                    PlanNumber(preview.value)
                    PlanPair("Total deposits", estimateLabel(preview.principal))
                    PlanPair("Estimated growth", estimateLabel(preview.interest))
                }
                if (projection != null && (last != null || schedules.count { it.str("goalId") == goal?.str("id") } > 1)) {
                    PlanPair("This investment", estimateLabel(preview.value))
                }
                PlanCaption("${preview.count} instalments · ${first.planLabel()} to ${through.planLabel()}")
            }
        }
    }
    var advanced by rememberSaveable { mutableStateOf(creating) }
    if (!creating) {
        TextButton(onClick = { advanced = !advanced }) {
            Text("${instruments[type]} · ${rate.ifBlank { "0" }}% p.a.")
            Glyph(if (advanced) "ChevronUp" else "ChevronDown", 20)
        }
    }
    AnimatedVisibility(advanced) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!calculator) {
                Choice("Investment type", instruments.getValue(type), instruments.values.toList()) { selected ->
                    type = instruments.entries.first { it.value == selected }.key
                }
                Choice("Link to", links[link].orEmpty(), links.values.toList()) { selected ->
                    link = links.entries.first { it.value == selected }.key
                }
            }
            Field(if (type == "RD") "Annual interest (%)" else "Expected annual return (%)", rate, { rate = it }, true)
            if (!validRate) Text("Enter a rate between 0 and 200%.", color = MaterialTheme.colorScheme.error)
            else PlanCaption("Leave blank to count deposits alone.")
            MonthControl("First month", first) { first = it }
            val choices = if (calculator) listOf(byTerm, byEnd) else listOf(untilGoal, byTerm, byEnd)
            Choice("Deposit term", period.ifEmpty { untilGoal }, choices) { period = if (it == untilGoal) "" else it }
            if (period == byTerm) Field("Number of months", term, { term = it }, true)
            if (period == byEnd) MonthControl("Last month", end) { end = it }
            if (!validTerm) Text("Choose a goal, a positive number of months or a valid end month.",
                color = MaterialTheme.colorScheme.error)
            if (!calculator) {
                Field("Name (optional)", name, { name = it.take(160) })
                if (first < month) Option("Include earlier deposits I’ve paid outside linked savings", includeHistory) {
                    includeHistory = it
                    if (it) booked = false
                }
                if (!includeEarlier && first <= month) Option("This month’s deposit is already in linked savings", booked) {
                    booked = it
                }
            }
        }
    }
    PlanCaption(when {
        calculator -> "This calculation stays on this screen. Actual returns may vary."
        type == "RD" -> "Assumes quarterly compounding. Saving changes the plan only."
        else -> "Uses the annual return you enter. Actual returns may vary."
    })
    if (calculator) Action("Done", onClick = dismiss)
    else Action(if (!creating) "Update forecast" else if (type == "RD") "Save recurring deposit" else "Save investment",
        !vm.busy && ready) { save(proposed) }
}

@Composable private fun Option(label: String, checked: Boolean, change: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, change, Modifier.semantics { contentDescription = label })
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}
