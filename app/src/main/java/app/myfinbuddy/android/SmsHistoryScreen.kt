package app.myfinbuddy.android

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class HistoryWork { SCANNING, IMPORTING }

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SmsHistoryScreen(vm: BuddyModel) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val importer = vm.smsImport
    val scope = vm.smsScope
    val supported = remember(importer) { importer.supportsSms() }
    val eligible = supported && scope != null && vm.canWrite("expenses")
    val destination = scope?.let(vm::smsDestinationName).orEmpty()
    val work = rememberCoroutineScope()
    var range by rememberSaveable { mutableStateOf(SmsHistoryRange.QUARTER) }
    var phase by remember { mutableStateOf<HistoryWork?>(null) }
    var granted by remember { mutableStateOf(importer.hasHistoryPermission()) }
    var history by remember { mutableStateOf<List<SmsHistoryEntry>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var disclosure by rememberSaveable { mutableStateOf(false) }
    val results = remember { mutableStateListOf<SmsHistoryResult>() }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { granted = importer.hasHistoryPermission() }

    fun scan() {
        if (!eligible || phase != null) return
        problem = null
        phase = HistoryWork.SCANNING
        work.launch {
            try {
                importer.requireAvailable(scope)
                if (importer.hasHistoryPermission()) {
                    history = readSmsHistory(context.applicationContext, range)
                    results.clear()
                    vm.diagnostics.record(SmsDiagnostic.HISTORY_SCANNED)
                } else disclosure = true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                problem = historyError(error, "Couldn’t scan the SMS inbox. Try again.")
            } finally {
                phase = null
            }
        }
    }

    fun importRemaining(entries: List<SmsHistoryEntry>) {
        if (!eligible || phase != null || !importer.hasHistoryPermission()) return
        problem = null
        phase = HistoryWork.IMPORTING
        work.launch {
            try {
                for (batch in entries.drop(results.size).chunked(smsHistoryBatchSize)) {
                    results.addAll(importer.importHistoryBatch(scope, batch))
                }
                vm.diagnostics.record(SmsDiagnostic.HISTORY_IMPORT_FINISHED)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                problem = historyError(error, "Some messages still need to be checked. Try importing the remaining messages.")
            } finally {
                phase = null
            }
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        granted = allowed && importer.hasHistoryPermission()
        if (granted) scan()
        else problem = "Allow SMS access to scan earlier messages."
    }
    val openSettings = !granted && importer.historyPermissionRequested() && activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.READ_SMS)

    val messages = history.orEmpty()
    val processed = messages.zip(results)
    val skipped = processed.filter { (_, result) -> result != SmsHistoryResult.ADDED }
    val added = processed.filter { (_, result) -> result == SmsHistoryResult.ADDED }
    val pending = messages.drop(processed.size)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                SmallButton("ArrowLeft", "Back", vm::back)
                Column {
                    Text("Import earlier SMS", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
                    if (destination.isNotEmpty()) Text(destination, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        item {
            Text("Add expenses from supported bank, card and UPI alerts. An amount already in this ledger is skipped across all dates.")
        }
        when {
            !supported -> item { Text("This device doesn’t support SMS.") }
            !eligible -> item { Text("You need permission to edit this profile’s expenses to import SMS.") }
            else -> {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmsHistoryRange.entries.forEach { option ->
                            FilterChip(
                                selected = range == option,
                                onClick = {
                                    range = option
                                    history = null
                                    results.clear()
                                    problem = null
                                },
                                label = { Text(option.label) },
                                enabled = phase == null
                            )
                        }
                    }
                }
                item {
                    Action(
                        if (history == null) "Scan messages" else "Scan again",
                        enabled = phase == null, secondary = history != null
                    ) { scan() }
                }
            }
        }
        problem?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }
        if (phase != null) item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (phase == HistoryWork.SCANNING) {
                    Text("Scanning payment alerts…")
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    Text("Checked ${processed.size} of ${messages.size} alerts")
                    LinearProgressIndicator(
                        progress = { processed.size.toFloat() / messages.size.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        if (history != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (messages.isEmpty()) Text("No supported payment alerts found.")
                    else {
                        Text(if (messages.size == 1) "1 payment alert found" else "${messages.size} payment alerts found")
                        if (processed.isNotEmpty()) Text("${added.size} imported  ·  ${skipped.size} skipped")
                        if (pending.isNotEmpty()) {
                            if (!granted) Text(
                                "Allow SMS access to finish importing these alerts.",
                                color = MaterialTheme.colorScheme.error
                            )
                            Action(
                                if (processed.isEmpty()) "Import expenses" else "Import remaining",
                                enabled = phase == null && granted
                            ) { importRemaining(messages) }
                        }
                    }
                }
            }
        }
        if (skipped.isNotEmpty()) {
            item { Section("Skipped") }
            items(skipped, key = { (entry, _) -> entry.inboxId }) { (entry, outcome) ->
                HistoryExpenseRow(entry, outcome, vm.masked)
            }
        }
        if (added.isNotEmpty()) {
            item { Section("Imported") }
            items(added, key = { (entry, _) -> entry.inboxId }) { (entry, outcome) ->
                HistoryExpenseRow(entry, outcome, vm.masked)
            }
        }
        if (pending.isNotEmpty()) {
            item { Section("Ready to check") }
            items(pending, key = { it.inboxId }) { HistoryExpenseRow(it, null, vm.masked) }
        }
    }

    if (disclosure) AlertDialog(
        onDismissRequest = { disclosure = false },
        title = { Text("Allow access to earlier SMS?") },
        text = {
            val storage = if (scope == deviceSmsScope) "Imported expenses stay in your Private offline ledger."
                else "Imported amounts, dates, categories, merchants and payment methods sync to $destination."
            Text("FinBuddy reads your inbox on this phone when you choose to scan for earlier payment alerts. " +
                "$storage The original text stays encrypted on this phone.")
        },
        confirmButton = {
            TextButton(onClick = {
                disclosure = false
                if (openSettings) context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
                ) else {
                    importer.markHistoryPermissionRequested()
                    permission.launch(Manifest.permission.READ_SMS)
                }
            }) { Text(if (openSettings) "Open Android settings" else "Allow SMS access") }
        },
        dismissButton = { TextButton(onClick = { disclosure = false }) { Text("Not now") } }
    )
}

private fun historyError(error: Exception, fallback: String): String = when (error) {
    is DataApiException -> error.message ?: fallback
    is SecurityException -> "Allow Android SMS access to scan or import earlier messages."
    else -> fallback
}

@Composable
private fun HistoryExpenseRow(entry: SmsHistoryEntry, result: SmsHistoryResult?, masked: Boolean) {
    val fields = entry.parsed.fields
    Column {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
            verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CategoryBadge(CategoryMark("TransactionSms", "blue"), 36)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(fields.str("description"), style = MaterialTheme.typography.titleSmall)
                Text(
                    fields.str("category") + " · " + formatDate(fields.str("date")),
                    style = MaterialTheme.typography.bodySmall
                )
                if (result != null) Text(
                    result.message, style = MaterialTheme.typography.labelMedium,
                    color = if (result == SmsHistoryResult.ADDED) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(if (masked) "••••" else money(entry.amount), style = MaterialTheme.typography.titleSmall)
        }
        HorizontalDivider()
    }
}
