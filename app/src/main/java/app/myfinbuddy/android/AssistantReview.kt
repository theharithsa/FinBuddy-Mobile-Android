package app.myfinbuddy.android

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun ChatSetup(supported: Boolean, installed: Boolean, close: () -> Unit, update: () -> Unit) {
    AlertDialog(onDismissRequest = close,
        title = { Text("Free-form chat") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(when {
                    installed -> "Qwen3 0.6B is on this device. Remove the model to free up storage. Ledger questions, follow-ups and drafts will still work."
                    !supported -> "Free-form chat needs a supported 64-bit device with about 4 GB of memory. You can still use ledger questions, follow-ups and drafts."
                    else -> "Download Qwen3 0.6B from Hugging Face once for this device. The download uses 347 MB plus working space. Keep this screen open until it finishes."
                })
                Text("Prompts and replies stay on this device. AI suggestions can be wrong. Check your records before making decisions.")
                Text("Qwen3 0.6B · Apache 2.0 · LiteRT-LM", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            if (installed || supported) TextButton(onClick = update) {
                Text(if (installed) "Remove model" else "Download 347 MB")
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("Close") } })
}

@Composable
internal fun DraftCard(vm: BuddyModel, draft: Proposal, review: () -> Unit, discard: () -> Unit) {
    val type = MaterialTheme.typography
    Panel("blue") {
        Text(draft.title + " · " + if (vm.cloud) vm.activeProfileName else vm.name, style = type.labelLarge)
        Spacer(Modifier.height(8.dp))
        Text(draft.name, style = type.titleLarge)
        Text(money(draft.amount), style = type.headlineMedium, fontWeight = FontWeight.SemiBold)
        Text(draft.detail, style = type.bodyMedium)
        if (draft.warning.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(draft.warning, style = type.bodyMedium, fontWeight = FontWeight.Medium)
        }
        if (draft.action !in listOf(LedgerAction.Payment, LedgerAction.Category)) {
            Spacer(Modifier.height(8.dp))
            Text("Type a new amount to revise this draft.", style = type.bodySmall)
        }
        Spacer(Modifier.height(6.dp))
        Action("Review " + draft.action.label, enabled = !vm.busy && vm.canWrite(draft.action.kind), onClick = review)
        TextButton(onClick = discard, modifier = Modifier.fillMaxWidth()) { Text("Discard draft") }
    }
}

@Composable
internal fun DraftEditor(vm: BuddyModel, draft: Proposal, close: () -> Unit) {
    when (draft.action) {
        LedgerAction.Expense, LedgerAction.Category -> ExpenseSheet(vm, draft.row, close)
        LedgerAction.Bill, LedgerAction.Income -> HouseholdEditor(vm, draft.action.kind, draft.row, close)
        LedgerAction.Holding, LedgerAction.Budget -> PlanEditor(vm, PlanEdit(draft.action.kind, draft.row), close)
        LedgerAction.Payment -> RecordPayment(vm, requireNotNull(draft.occurrence), close, close)
    }
}
