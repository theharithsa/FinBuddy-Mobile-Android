package app.myfinbuddy.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CancellationException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val tokenPath = "/developer/tokens"

private fun Rec.expiryLabel(): String {
    val value = str("expiresAt")
    if (value.isEmpty()) return "Never expires"
    val date = runCatching {
        Instant.parse(value).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM yyyy"))
    }.getOrDefault(value.take(10))
    return "Expires $date"
}

@Composable
internal fun DeveloperOptions(vm: BuddyModel) {
    val context = LocalContext.current
    val browser = LocalUriHandler.current
    val profileId = vm.profileId
    val name = vm.profile?.str("name") ?: "Personal"
    var tokens by remember(profileId) { mutableStateOf<List<Rec>?>(null) }
    var reload by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var revoke by remember { mutableStateOf<Rec?>(null) }
    // Secrets are intentionally excluded from saved instance state, disk and the token list.
    var revealed by remember(profileId) { mutableStateOf<String?>(null) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { revealed = null }
    LaunchedEffect(profileId, reload) {
        tokens = null
        failed = false
        try {
            tokens = vm.repo.api("GET", tokenPath).profileItems("items")
                .filter { profileId.isEmpty() || it.str("profileId") == profileId }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }
    Page("Developer options", vm, action = {
        SmallButton("RefreshCw", "Refresh tokens") { if (!vm.busy) reload++ }
    }) {
        Panel("purple") {
            Text(name, style = MaterialTheme.typography.titleLarge)
            ProfileCaption("New tokens give connected apps access to this profile. Start with read-only access.")
            if (profileId.isNotEmpty()) {
                Text(profileId, style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = {
                    copyPrivate(context, "Profile ID", profileId)
                    vm.message = "Profile ID copied."
                }) { Text("Copy profile ID") }
            }
            if (!BuildConfig.USE_EMULATORS) TextButton(onClick = {
                runCatching { browser.openUri("https://myfinbuddy.app/api/v1/docs") }
                    .onFailure { vm.problem = "No browser could open the API reference." }
            }) { Text("Open API reference") }
        }
        Section("Active tokens", if (tokens != null && !vm.busy) "Create" else "") { creating = true }
        val items = tokens
        when {
            failed -> {
                ProfileCaption("Couldn’t load your tokens.")
                Action("Try again", !vm.busy, secondary = true) { reload++ }
            }
            items == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            items.isEmpty() -> ProfileCaption("You have no active tokens.")
            else -> {
                if (profileId.isEmpty() && items.any { it.str("profileId").isNotEmpty() }) {
                    ProfileCaption("You can revoke tokens here even after leaving a shared profile.")
                }
                for (item in items) {
                    val scope = item.str("profileId")
                    val details = buildList {
                        if (profileId.isEmpty()) add(if (scope.isEmpty()) "Personal" else {
                            vm.rows("profiles").find { it.str("id") == scope }?.str("name") ?: "Shared ${scope.take(8)}"
                        })
                        add(if (item["access"] == "read-write") "Read and write" else "Read only")
                        if (item.flag("planning")) add("FinVision")
                        add(item.expiryLabel())
                    }
                    Item("LockKeyhole", item.str("name"), details.joinToString(" · "), "Revoke", "blue") {
                        if (!vm.busy) revoke = item
                    }
                }
            }
        }
    }
    if (creating) TokenEditor(vm, name, { if (!vm.busy) creating = false }) { issued ->
        creating = false
        revealed = issued.str("token")
        tokens = listOf(issued - "token") + tokens.orEmpty()
    }
    revealed?.let { secret ->
        var copied by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn,
                dismissOnClickOutside = false, dismissOnBackPress = false),
            title = { Text("Copy your token now") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    ProfileCaption("This is the only time FinBuddy will show this token. Store it privately before leaving.")
                    Text(secret, style = MaterialTheme.typography.bodyMedium)
                }
            },
            dismissButton = { TextButton(onClick = { revealed = null }) { Text("Done") } },
            confirmButton = {
                TextButton(onClick = {
                    copyPrivate(context, "Private FinBuddy token", secret)
                    copied = true
                }) { Text(if (copied) "Copied" else "Copy token") }
            }
        )
    }
    revoke?.let { token ->
        ProfileConfirm("Revoke ${token.str("name")}?", "Connected apps using this token will lose access immediately.",
            "Revoke", { revoke = null }) {
            revoke = null
            vm.runBusy {
                vm.repo.api("DELETE", "$tokenPath/${encodedId(token.str("id"))}")
                tokens = tokens?.filterNot { it["id"] == token["id"] }
                vm.message = "Token revoked."
            }
        }
    }
}

@Composable
private fun TokenEditor(vm: BuddyModel, profile: String, close: () -> Unit, issued: (Rec) -> Unit) {
    var name by remember { mutableStateOf("") }
    var access by remember { mutableStateOf("Read only") }
    var expiry by remember { mutableStateOf("30 days") }
    var planning by remember { mutableStateOf(false) }
    val canWrite = vm.profileId.isEmpty() || vm.profile?.str("role") in listOf("owner", "editor")
    val canPlan = vm.canRead("goals")
    ProfileSheet(vm, "New token", close) {
        ProfileCaption("Access to $profile. Generating a token requires a recent sign-in.")
        Field("Token name", name, { name = it.take(60) })
        Choice("Access", access, if (canWrite) listOf("Read only", "Read and write") else listOf("Read only")) { access = it }
        Choice("Expires in", expiry, listOf("7 days", "30 days", "90 days", "Never")) { expiry = it }
        if (canPlan) Row(Modifier.fillMaxWidth().padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Include FinVision goals and SIPs", Modifier.weight(1f))
            Switch(planning, { planning = it })
        }
        AnimatedVisibility(access == "Read and write" || expiry == "Never") {
            ProfileCaption("Anyone with this token can use the permissions you choose. Revoke it if you lose it.")
        }
        Action("Generate token", !vm.busy && name.isNotBlank()) {
            val body = buildMap<String, Any?> {
                put("name", name.trim())
                put("access", if (access == "Read and write" && canWrite) "read-write" else "read")
                put("days", expiry.substringBefore(" ").toIntOrNull())
                if (vm.profileId.isNotEmpty()) put("profileId", vm.profileId)
                if (canPlan && planning) put("planning", true)
            }
            vm.runBusy {
                try {
                    issued(vm.repo.api("POST", tokenPath, body))
                } catch (e: DataApiException) {
                    // Recent sign-in protects token generation independently of profile access.
                    if (e.code != "recent_sign_in_required") throw e
                    vm.problem = "Sign out and sign back in before generating a token."
                }
            }
        }
    }
}

