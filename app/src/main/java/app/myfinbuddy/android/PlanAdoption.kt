package app.myfinbuddy.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import java.net.URLEncoder

/** Ask for explicit confirmation even for an empty plan. Never move an existing plan on first load. */
@Composable internal fun Adoption(vm: BuddyModel) {
    var source by remember { mutableStateOf("") }
    var request by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<Rec?>(null) }
    var failed by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    LaunchedEffect(source, request) {
        failed = false
        preview = null
        try {
            val query = if (source.isEmpty()) "" else "?source=" + URLEncoder.encode(source, "UTF-8")
            preview = vm.repo.api("GET", "/finvision/adoption$query")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    val data = preview
    if (data == null) {
        if (failed) {
            PlanCaption("Couldn’t open the plan preview. Your existing plan is unchanged.")
            Action("Retry", !vm.busy) { request++ }
        } else LinearProgressIndicator(Modifier.fillMaxWidth())
        return
    }
    @Suppress("UNCHECKED_CAST")
    val plan = data["plan"] as? Rec ?: return
    val fingerprint = data.str("fingerprint")
    val choices = data.planRows("choices")
    val goals = plan.planRows("goals")
    val schedules = plan.planRows("schedules")
    val problems = (data["problems"] as? List<*>)?.filterIsInstance<String>().orEmpty()
    val dangling = data.planRows("dangling")
    val answers = remember(fingerprint) { mutableStateMapOf<String, String>() }
    val empty = data.str("source") == "empty"
    val action = if (empty) "Start a personal plan" else "Move plan to FinBuddy"
    if (empty) {
        PlanCaption("Start a plan to save goals and deposits in your personal profile.")
    } else {
        PlanCaption("Choose a plan to move. FinBuddy will manage its goals and deposits after the move.")
        if (choices.size > 1) {
            val labels = choices.mapIndexed { i, c -> "${i + 1}. ${c.str("name")}" }
            val i = choices.indexOfFirst { it.str("key") == data.str("source") }
            Choice("Plan", labels.getOrNull(i).orEmpty(), labels) { source = choices[labels.indexOf(it)].str("key") }
        }
        Section("${goals.size} goals · ${schedules.size} investments")
        goals.forEach { g -> PlanPair(g.str("name"), "${money(g.long("targetPaise"))} by ${g.str("targetMonth")}") }
        schedules.forEach { s -> PlanPair(s.str("name"), "${money(s.long("monthlyPaise"))}/mo") }
        problems.forEach { Text(it, color = MaterialTheme.colorScheme.error) }
        val options = listOf("Keep unlinked") + goals.mapIndexed { i, g -> "${i + 1}. ${g.str("name")}" }
        dangling.forEach { s ->
            val id = s.str("scheduleId")
            Choice("Link ${s.str("name")}", answers[id].orEmpty(), options) { answers[id] = it }
        }
    }
    val ready = !vm.busy && problems.isEmpty() && dangling.all { it.str("scheduleId") in answers } &&
        fingerprint.isNotBlank()
    Spacer(Modifier.height(10.dp))
    Action(action, ready) { confirming = true }
    if (confirming) {
        AlertDialog(
            onDismissRequest = { confirming = false }, title = { Text("$action?") },
            text = { Text(if (empty) "This joins the FinVision pilot with an empty plan."
                else "After you move it, updates here also affect your individual FinVision projections.") },
            dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
            confirmButton = {
                TextButton(enabled = ready, onClick = {
                    confirming = false
                    val links = dangling.map { row ->
                        val id = row.str("scheduleId")
                        val index = answers[id].orEmpty().substringBefore('.').toIntOrNull()
                        mapOf("scheduleId" to id, "goalId" to index?.let { goals[it - 1].str("id") })
                    }
                    val input = mapOf("source" to data.str("source"), "fingerprint" to fingerprint, "links" to links)
                    vm.perform({ vm.repo.api("POST", "/finvision/adoption", input) })
                }) { Text("Confirm") }
            }
        )
    }
}
