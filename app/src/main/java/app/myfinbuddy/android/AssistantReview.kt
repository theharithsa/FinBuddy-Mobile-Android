package app.myfinbuddy.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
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
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(when {
                    installed -> "Qwen3 0.6B is on this device. Remove the model to free up storage. Ledger questions, follow-ups and drafts will still work."
                    !supported -> "Free-form chat needs a supported 64-bit device with about 4 GB of memory. You can still use ledger questions, follow-ups and drafts."
                    else -> "Download Qwen3 0.6B from Hugging Face once for this device. The download uses 347 MB plus working space. Keep this screen open until it finishes."
                })
                Text("The last eight exchanges stay in memory until you leave, hide amounts or change records. Check AI suggestions against your records.")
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
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().background(colors.surfaceContainerLow, RoundedCornerShape(24.dp))
        .padding(horizontal = 17.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(40.dp).background(colors.primaryContainer, RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center) { Glyph(draft.action.glyph, 21, colors.primary) }
            Column(Modifier.weight(1f)) {
                Text(draft.title, style = type.titleMedium)
                Text(if (vm.cloud) vm.activeProfileName else vm.name,
                    color = colors.onSurfaceVariant, style = type.bodySmall)
            }
        }
        HorizontalDivider(color = colors.outlineVariant)
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(draft.name, style = type.titleMedium)
            Text(money(draft.amount), style = type.displaySmall, maxLines = 1,
                autoSize = TextAutoSize.StepBased(12.sp, 36.sp))
            Text(draft.detail, style = type.bodyMedium)
        }
        if (draft.warning.isNotEmpty()) {
            val (surface, ink) = itemColors("peach")
            Row(Modifier.fillMaxWidth().background(surface, RoundedCornerShape(14.dp)).padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Glyph("AlertTriangle", 18, ink)
                Text(draft.warning, Modifier.weight(1f), style = type.bodyMedium, fontWeight = FontWeight.Medium)
            }
        }
        if (draft.action !in listOf(LedgerAction.Payment, LedgerAction.Category)) {
            Text("Type a new amount to revise this draft.", style = type.bodySmall, color = colors.onSurfaceVariant)
        }
        Column {
            Action("Review " + draft.action.label, enabled = !vm.busy && vm.canWrite(draft.action.kind), onClick = review)
            TextButton(onClick = discard, modifier = Modifier.fillMaxWidth()) { Text("Discard draft") }
        }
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
