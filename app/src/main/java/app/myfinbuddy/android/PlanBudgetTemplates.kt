package app.myfinbuddy.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToLong

/** Preserve category limits privately. The user reviews each changed limit before applying it. */
@Composable internal fun BudgetTemplates(vm: BuddyModel, edit: (PlanEdit) -> Unit) {
    val current = vm.rows("budgets")
    val templates = vm.rows("budgetTemplates")
    val canSave = current.isNotEmpty() && current.size <= 50
    Section("Budget templates", if (canSave) "Save limits" else "") { edit(PlanEdit("budgetTemplates")) }
    if (templates.isEmpty()) {
        PlanCaption("Save up to 50 current category limits as a private template. You can restore individual limits later.")
    }
    var expanded by rememberSaveable { mutableStateOf("") }
    for (template in templates) {
        val entries = template.planRows("budgets")
        val total = entries.sumOf { (it.num("limit") * 100).roundToLong() }
        val id = template.str("id")
        Item("Layers", template.str("name"), "${entries.size} categories", money(total), "blue") {
            expanded = if (expanded == id) "" else id
        }
        AnimatedVisibility(expanded == id) {
            Panel {
                if (template.str("description").isNotBlank()) PlanCaption(template.str("description"))
                entries.forEach { entry ->
                    val category = entry.str("category")
                    val existing = current.firstOrNull { it.str("category") == category }
                    val target = (entry.num("limit") * 100).roundToLong()
                    val unchanged = existing != null && (existing.num("limit") * 100).roundToLong() == target
                    val label = if (unchanged) "Current" else "Review"
                    Item("", category, money(target), label, "purple", if (unchanged) null else {
                        {
                            val proposed = mapOf("category" to category, "limit" to entry.num("limit"))
                            edit(PlanEdit("budgets", if (existing == null) proposed else proposed + ("id" to existing.str("id"))))
                        }
                    })
                }
                if (template.flag("isPublic")) PlanCaption("This template is public. Manage it on the web.")
                else TextButton(
                    onClick = { edit(PlanEdit("budgetTemplates", template)) }, enabled = !vm.busy
                ) { Text("Edit template") }
            }
        }
    }
}

@Composable internal fun TemplateFields(vm: BuddyModel, row: Rec, save: (Rec) -> Unit) {
    val budgets = vm.rows("budgets")
    val creating = row.isEmpty()
    var name by rememberSaveable { mutableStateOf(row.str("name")) }
    var note by rememberSaveable { mutableStateOf(row.str("description")) }
    var level by rememberSaveable { mutableStateOf(row.str("incomeLevel").ifEmpty { "custom" }) }
    var replace by rememberSaveable { mutableStateOf(creating) }
    val entries = if (!replace) row.planRows("budgets") else budgets.map {
        mapOf("category" to it.str("category"), "limit" to it.num("limit"))
    }
    val total = entries.sumOf { (it.num("limit") * 100).roundToLong() }
    Field("Template name", name, { name = it.take(100) })
    Field("Description", note, { note = it.take(1000) })
    Choice("Income level", level, listOf("low", "medium", "high", "custom")) { level = it }
    if (!creating && budgets.size in 1..50) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Checkbox(replace, { replace = it })
            Text("Replace saved limits with current limits")
        }
    }
    Panel {
        Text("${entries.size} categories · ${money(total)}", fontWeight = FontWeight.SemiBold)
        entries.forEach { PlanPair(it.str("category"), money((it.num("limit") * 100).roundToLong())) }
    }
    PlanCaption("This template is private to your profile.")
    Action("Save template", !vm.busy && name.isNotBlank() && entries.size in 1..50) {
        save(mapOf("name" to name.trim(), "description" to note.trim(), "incomeLevel" to level,
            "tags" to (row["tags"] ?: emptyList<String>()), "budgets" to entries,
            "totalBudget" to total / 100.0, "isPublic" to false))
    }
}
