package app.myfinbuddy.android

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.LocalActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.core.net.toUri
import androidx.core.app.ActivityCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun SmsSettingsLink(vm: BuddyModel) {
    val importer = vm.smsImport
    val version by importer.changes.collectAsStateWithLifecycle()
    val configured = remember(version, vm.smsScope) { importer.configuredConsent() }
    val active = remember(version, vm.smsScope) { importer.activeConsent() }
    val subtitle = when {
        active?.scope == vm.smsScope && active != null -> "On · " + vm.smsDestinationName(active.scope)
        configured?.scope == vm.smsScope && configured != null -> "Paused · SMS permission needed"
        configured != null -> "On this phone for " + vm.smsDestinationName(configured.scope)
        else -> "Off · Add expenses from bank alerts"
    }
    Item("TransactionSms", "SMS expense import", subtitle, tone = "blue") { vm.go("smsImport") }
}

@Composable
internal fun SmsSettings(vm: BuddyModel) {
    val importer = vm.smsImport
    val scope = vm.smsScope
    val version by importer.changes.collectAsStateWithLifecycle()
    val configured = remember(version, scope) { importer.configuredConsent() }
    val active = remember(version, scope) { importer.activeConsent() }
    val supported = remember { importer.supportsSms() }
    val checked = scope != null && configured?.scope == scope
    val paused = checked && active == null
    val canEnable = scope != null && vm.canWrite("expenses")
    val pendingRelease = remember(version, scope) { scope != null && importer.releasePending(scope) }
    var disclosureScope by rememberSaveable { mutableStateOf<String?>(null) }
    val requestPermission = rememberSmsPermissionRequest(importer, vm.diagnostics)

    LaunchedEffect(Unit) { vm.diagnostics.record(SmsDiagnostic.SETTINGS_OPENED) }

    Page("SMS expense import", vm) {
        Panel("blue") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CategoryBadge(CategoryMark("TransactionSms", "blue"), 42)
                Column(Modifier.weight(1f)) {
                    Text("Automatically add expenses", style = MaterialTheme.typography.titleMedium)
                    Text(when {
                        vm.smsSettingsBusy -> "Updating SMS import…"
                        paused -> "Paused · SMS permission needed"
                        checked -> "On for " + vm.smsDestinationName(requireNotNull(scope))
                        configured != null -> "On this phone for " + vm.smsDestinationName(configured.scope)
                        else -> "Off"
                    }, style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = checked,
                    enabled = supported && !vm.smsSettingsBusy && (checked || canEnable),
                    onCheckedChange = { on ->
                        if (scope != null) {
                            if (on) vm.changeSmsSettings(scope, { requireAvailable(scope) }) { disclosureScope = scope }
                            else vm.changeSmsSettings(scope, { disable(scope) })
                        }
                    },
                    modifier = Modifier.semantics { contentDescription = "Automatically add SMS expenses" }
                )
            }
        }
        vm.smsSettingsError?.takeIf { it.first == scope && !pendingRelease }?.let { (_, error) ->
            Text(error, Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.error)
        }
        if (paused) {
            Text(
                "SMS import is paused. Allow SMS permission to resume adding expenses.",
                Modifier.padding(top = 12.dp),
                color = MaterialTheme.colorScheme.error
            )
            TextButton(onClick = { disclosureScope = scope }) { Text("Restore SMS access") }
        }
        if (pendingRelease) {
            Text("SMS reading is off on this phone. Reconnect to allow another phone to enable it for this profile.")
            TextButton(onClick = vm::checkSmsImport) { Text("Retry release") }
        }
        Section("How it works")
        Text("FinBuddy adds supported INR payments from bank, card and UPI alerts. Open the expense to view the attached text or edit its details.")
        Spacer(Modifier.height(10.dp))
        Text("Original texts stay encrypted on this phone. Turning off import stops new texts from being processed.")
        when {
            !supported -> Text("This device doesn’t support SMS reception.")
            scope == null -> Text("Open a profile or your Private offline ledger to set up SMS import.")
            !canEnable -> Text("You need permission to edit this profile’s expenses to turn on SMS import.")
            scope != deviceSmsScope -> Text("Each profile can import SMS on one phone. This phone sends new alerts to the profile you enable here.")
        }
        if (supported && canEnable) {
            Section("Earlier messages")
            Item("TransactionSms", "Import earlier SMS", "Check earlier bank, card and UPI alerts", tone = "blue") {
                vm.go("smsHistory")
            }
        }
        if (scope != null && vm.smsLedger.pending > 0) {
            Section("Waiting to sync")
            val count = vm.smsLedger.pending
            val expenses = if (count == 1) "expense" else "expenses"
            Text(if (checked) "$count SMS $expenses will sync when this phone is connected."
                else "$count SMS $expenses are saved on this phone. Enable import for this profile here to finish syncing.")
            if (checked) TextButton(onClick = vm::checkSmsImport) { Text("Retry sync") }
        }
    }

    disclosureScope?.takeIf { it == scope && (checked || canEnable) }?.let { selected ->
        SmsPermissionDisclosure(
            scope = selected,
            destination = vm.smsDestinationName(selected),
            previous = configured?.takeUnless { it.scope == selected }?.let { vm.smsDestinationName(it.scope) },
            recovering = paused,
            action = requestPermission,
            diagnostics = vm.diagnostics,
            onDismiss = { disclosureScope = null },
            onContinue = {
                disclosureScope = null
                if (checked) requestPermission.run()
                else vm.changeSmsSettings(selected, { enable(selected) }) {
                    vm.checkSmsImport()
                    requestPermission.run()
                }
            }
        )
    }
}

@Composable
internal fun SmsPermissionOnLaunch(vm: BuddyModel) {
    val importer = vm.smsImport
    val version by importer.changes.collectAsStateWithLifecycle()
    val configured = remember(version, vm.smsScope) { importer.configuredConsent() }
    val paused = configured?.takeUnless { importer.hasSmsPermission() }
    var considered by rememberSaveable { mutableStateOf(false) }
    var recoveryScope by rememberSaveable { mutableStateOf<String?>(null) }
    val permission = rememberSmsPermissionRequest(importer, vm.diagnostics)

    LaunchedEffect(vm.loaded, vm.demo, vm.dest) {
        if (!considered && vm.loaded && !vm.demo && vm.dest == "home") {
            considered = true
            recoveryScope = paused?.scope
        }
    }

    val scope = recoveryScope
    if (scope != null && scope == paused?.scope) {
        SmsPermissionDisclosure(
            scope = scope, destination = vm.smsDestinationName(scope), previous = null,
            recovering = true, action = permission, diagnostics = vm.diagnostics,
            onDismiss = { recoveryScope = null }
        ) {
            recoveryScope = null
            permission.run()
        }
    }
}

private data class SmsPermissionRequest(val label: String, val run: () -> Unit)

@Composable
private fun rememberSmsPermissionRequest(
    importer: SmsExpenseImport, diagnostics: FinBuddyDiagnostics
): SmsPermissionRequest {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        importer.refreshPermission()
        diagnostics.record(if (granted && importer.hasSmsPermission()) SmsDiagnostic.PERMISSION_GRANTED
            else SmsDiagnostic.PERMISSION_DENIED)
    }
    val allowed = importer.hasSmsPermission()
    val openSettings = !allowed && importer.permissionRequested() && activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECEIVE_SMS)
    val label = when {
        allowed -> "Continue"
        openSettings -> "Open Android settings"
        else -> "Allow SMS access"
    }
    return SmsPermissionRequest(label) {
        when {
            importer.hasSmsPermission() -> importer.refreshPermission()
            openSettings -> {
                diagnostics.record(SmsDiagnostic.PERMISSION_SETTINGS_OPENED)
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri())
                )
            }
            else -> {
                importer.markPermissionRequested()
                diagnostics.record(SmsDiagnostic.PERMISSION_REQUESTED)
                launcher.launch(Manifest.permission.RECEIVE_SMS)
            }
        }
    }
}

@Composable
private fun SmsPermissionDisclosure(
    scope: String, destination: String, previous: String?, recovering: Boolean, action: SmsPermissionRequest,
    diagnostics: FinBuddyDiagnostics,
    onDismiss: () -> Unit, onContinue: () -> Unit
) {
    LaunchedEffect(scope, recovering) {
        diagnostics.record(if (recovering) SmsDiagnostic.PERMISSION_NEEDED else SmsDiagnostic.DISCLOSURE_SHOWN)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (recovering) "SMS permission needed" else "Allow automatic SMS imports?") },
        text = {
            Column(
                Modifier.heightIn(max = 375.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (recovering) Text("SMS import is paused until you allow access.", color = MaterialTheme.colorScheme.error)
                Text("FinBuddy reads new incoming SMS messages, including when the app is closed, to recognise spending alerts from supported banks, cards and UPI services.")
                Text("FinBuddy attaches the matching text to the expense and keeps it encrypted on this phone. You can view it in Expense details.")
                Text(if (scope == deviceSmsScope) "Expenses are saved in your Private offline ledger on this phone."
                    else "The amount, date, category, recognised merchant and payment method sync to $destination. People with Expenses access to that profile can see the expense.")
                if (previous != null) Text("New alerts will go to $destination. This replaces SMS import for $previous on this phone.")
            }
        },
        confirmButton = { TextButton(onClick = onContinue) { Text(action.label) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } }
    )
}

@Composable
internal fun SmsExpenseSource(vm: BuddyModel, row: Rec) {
    if (!row.isSmsExpense()) return
    val id = row.str("id")
    var opened by remember(id) { mutableStateOf(false) }
    var remove by remember(id) { mutableStateOf(false) }
    val linked = id in vm.smsLedger.links
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CategoryBadge(CategoryMark("TransactionSms", "blue"), 32)
        Text("Added from SMS", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
        if (linked) TextButton(onClick = { opened = true }) { Text("View SMS") }
    }
    if (opened) {
        var source by remember(id) { mutableStateOf<SmsSource?>(null) }
        var loading by remember(id) { mutableStateOf(true) }
        LaunchedEffect(id) {
            source = try {
                vm.smsSource(id)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            if (source != null) vm.diagnostics.record(SmsDiagnostic.ATTACHMENT_VIEWED)
            loading = false
        }
        AlertDialog(
            onDismissRequest = { opened = false },
            title = { Text("Transaction SMS") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val sms = source
                    if (sms != null) {
                        val day = Instant.ofEpochMilli(sms.sentAt).atZone(ZoneId.systemDefault()).toLocalDate()
                        Text(sms.sender + " · " + formatDate(day.toString()), style = MaterialTheme.typography.labelLarge)
                        Text(sms.body)
                    } else Text(if (loading) "Opening attachment…" else "This SMS attachment couldn’t be opened.")
                }
            },
            confirmButton = { TextButton(onClick = { opened = false }) { Text("Done") } },
            dismissButton = {
                if (source != null) TextButton(onClick = { opened = false; remove = true }) { Text("Remove attachment") }
            },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)
        )
    }
    if (remove) AlertDialog(
        onDismissRequest = { remove = false },
        title = { Text("Remove SMS attachment?") },
        text = { Text("This removes the copy attached in FinBuddy. The expense and the message in your SMS app stay available.") },
        confirmButton = {
            TextButton(enabled = !vm.busy, onClick = { vm.detachSms(id) { remove = false } }) { Text("Remove") }
        },
        dismissButton = { TextButton(onClick = { remove = false }) { Text("Cancel") } }
    )
}
