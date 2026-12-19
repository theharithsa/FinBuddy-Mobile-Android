package app.myfinbuddy.android

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.Locale
import java.util.UUID

private val toolTitles = linkedMapOf(
    "expenses" to "Expenses", "income" to "Income", "bills" to "Bills & EMIs",
    "budgets" to "Budgets", "savings" to "Savings & investments", "finvision" to "FinVision"
)
private val colorOptions = palettes.keys.associateWith { if (it == "Black & white") "monochrome" else it.lowercase(Locale.ROOT) }
private fun Rec.profileTools() = (this["tools"] as? List<*>)?.filterIsInstance<String>().orEmpty()
internal fun Rec.toolNames() = profileTools().mapNotNull(toolTitles::get).joinToString()
internal fun Rec.roleLabel() = when (this["role"]) {
    "owner" -> "Owner"
    "editor" -> "Can edit"
    else -> "Can view"
}

@Suppress("UNCHECKED_CAST")
internal fun Rec.profileItems(key: String): List<Rec> =
    (get(key) as? List<*>)?.mapNotNull { it as? Rec }.orEmpty()

internal fun copyPrivate(context: Context, label: String, text: String) {
    val clip = ClipData.newPlainText(label, text)
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    } else {
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

@Composable
internal fun ProfileCaption(text: String) {
    Text(text, Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
internal fun ProfileConfirm(title: String, detail: String, action: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = { Text(detail) },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
        confirmButton = { TextButton(onClick = confirm) { Text(action) } }
    )
}

@Composable
internal fun ProfileSheet(vm: BuddyModel, title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    LedgerSheet(title, vm.busy, close) { content() }
}

internal fun Rec.paletteName() = colorOptions.entries.firstOrNull { it.value == this["color"] }?.key

@Composable
internal fun ProfilesLink(vm: BuddyModel) {
    val count = vm.rows("invitations").size
    val summary = if (count > 0) "Invitations ($count)" else "Switch or manage profiles"
    Item("Layers", "Profiles", vm.activeProfileName + " · " + summary, tone = "purple") { vm.go("profiles") }
}

@Composable
private fun ProfileChoice(vm: BuddyModel, record: Rec?, choose: () -> Unit) {
    val personal = record == null
    val active = vm.profileId == record?.str("id").orEmpty()
    val cs = MaterialTheme.colorScheme
    val label = record?.str("name") ?: "Personal"
    val accent = record?.paletteName()?.let { palettes[it] } ?: cs.primary
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
        .background(if (active) cs.primaryContainer else cs.surface)
        .semantics { selected = active }
        .clickable(enabled = !vm.busy, onClick = choose)
        .padding(horizontal = 12.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (personal) AccountPhoto(vm, 40.dp)
        else Box(Modifier.size(40.dp).background(accent, CircleShape), contentAlignment = Alignment.Center) {
            Glyph(if (record?.str("kind") == "Business") "Tools" else "House", 20, androidx.compose.ui.graphics.Color.White)
        }
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (record == null) "Only you" else record.str("kind") + " · " + record.roleLabel(),
                color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (active) Glyph("Check", 22, cs.primary)
    }
}

@Composable
internal fun ProfilePicker(vm: BuddyModel, close: () -> Unit) {
    LaunchedEffect(Unit) { vm.refreshProfiles() }
    LedgerSheet("Switch profile", vm.busy, close) { finish ->
        val profiles = vm.rows("profiles")
        val pending = vm.rows("invitations").size
        ProfileChoice(vm, null) {
            if (vm.profileId.isEmpty()) finish() else vm.switchProfile("")
        }
        if (profiles.isNotEmpty()) {
            Text("Shared profiles", style = MaterialTheme.typography.labelLarge)
            for (record in profiles) {
                val id = record.str("id")
                ProfileChoice(vm, record) { if (vm.profileId == id) finish() else vm.switchProfile(id) }
            }
        }
        Box(Modifier.fillMaxWidth().height(4.dp)) {
            if (vm.refreshingProfiles) LinearProgressIndicator(Modifier.fillMaxWidth())
            else HorizontalDivider()
        }
        if (vm.profileRefreshFailed) {
            ProfileCaption("Couldn’t refresh the profile list.")
            TextButton(onClick = vm::refreshProfiles) { Text("Try again") }
        }
        Item("Users", "Manage profiles", if (pending == 0) "Add a profile, invitations and access"
            else "Invitations ($pending) · Members and access") {
            close()
            vm.go("profiles")
        }
    }
}

@Composable
internal fun ProfileScreen(vm: BuddyModel) {
    if (!vm.cloud) return
    LaunchedEffect(Unit) { vm.refreshProfiles() }
    ProfileDirectory(vm)
}

private data class DirectoryAction(val type: String, val item: Rec)

@Composable
private fun ProfileDirectory(vm: BuddyModel) {
    val profiles = vm.rows("profiles")
    val pending = vm.rows("invitations")
    val archived = vm.rows("archived")
    val user = vm.auth?.currentUser
    var draft by remember { mutableStateOf<Rec?>(null) }
    var teamId by remember { mutableStateOf<String?>(null) }
    var action by remember { mutableStateOf<DirectoryAction?>(null) }
    val team = profiles.find { it.str("id") == teamId }

    Page("Profiles", vm, action = { SmallButton("RefreshCw", "Refresh profiles", vm::refresh) }) {
        AccountSummary(vm)
        val unavailable = vm.profileRefreshFailed
        val canAdd = !unavailable && profiles.size < 4
        Section("Your profiles", if (canAdd) "Add profile" else "") { draft = emptyMap() }
        Box(Modifier.fillMaxWidth().height(6.dp)) {
            if (vm.refreshingProfiles) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        ProfileChoice(vm, null) {
            if (vm.profileId.isEmpty()) vm.back() else vm.switchProfile("")
        }
        if (profiles.isNotEmpty()) Section("Shared profiles")
        for (profile in profiles) {
            val id = profile.str("id")
            val title = profile.str("name")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) {
                    ProfileChoice(vm, profile) { if (id == vm.profileId) vm.back() else vm.switchProfile(id) }
                }
                SmallButton("Settings", "Manage $title") { teamId = id }
            }
        }
        ProfileCaption((profiles.size + 1).toString() + " of 5 profiles. Each profile keeps its own records.")
        if (unavailable) {
            ProfileCaption("Shared profiles couldn’t be loaded.")
            Action("Try again", !vm.busy, secondary = true, onClick = vm::refresh)
            return@Page
        }
        Section("Invitations")
        if (user != null && !user.isEmailVerified) {
            ProfileCaption("Verify your account email to see invitations sent to you.")
            Action("Send verification email", !vm.busy, secondary = true) {
                vm.runBusy {
                    user.sendEmailVerification().await()
                    vm.message = "Check your email for the verification link."
                }
            }
            Action("I’ve verified my email", !vm.busy, secondary = true) {
                vm.perform({ user.reload().await(); user.getIdToken(true).await() })
            }
        } else if (pending.isEmpty()) ProfileCaption("No invitations waiting.")
        pending.forEach { invite ->
            Item("Users", invite.str("profileName"), "${invite.roleLabel()} · ${invite.toolNames()}", "Review", "peach") {
                action = DirectoryAction("accept", invite)
            }
        }
        if (archived.isNotEmpty()) {
            Section("Archived profiles")
            archived.forEach { record ->
                if (canAdd) Item("Layers", record.str("name"), "Restore for your use only", "Restore") {
                    action = DirectoryAction("restore", record)
                } else Item("Layers", record.str("name"), "Profile limit reached")
            }
        }
    }
    draft?.let { record -> ProfileEditor(vm, record) { draft = null } }
    if (team != null) {
        ProfileTeam(vm, team, close = { teamId = null }, edit = {
            teamId = null
            draft = team
        }, remove = {
            teamId = null
            action = DirectoryAction(if (team["role"] == "owner") "archive" else "leave", team)
        })
    }
    action?.let { (type, item) ->
        val id = item.str("id")
        val name = if (type == "accept") item.str("profileName") else item.str("name")
        val (verb, detail) = when (type) {
            "accept" -> "Join" to (item.roleLabel() + " · " + item.toolNames() + ". The owner will see your name and membership. Your contributions are visible to members with matching access.")
            "archive" -> "Archive" to "Everyone else will lose access. You can restore the records privately later."
            "leave" -> "Leave" to "You’ll need a new invitation to access this profile again."
            else -> "Restore" to "Only you will have access until you invite members again."
        }
        ProfileConfirm("$verb $name?", detail, verb, { action = null }) {
            action = null
            vm.changeProfile {
                val path = "/profiles/${encodedId(id)}"
                val response = when (type) {
                    "accept" -> vm.repo.api("POST", "/profiles/invitations/${encodedId(id)}/accept")
                    "leave" -> vm.repo.api("DELETE", "$path/members/${encodedId(requireNotNull(user).uid)}")
                    else -> vm.repo.api("PATCH", path, mapOf("archived" to (type == "archive")))
                }
                when (type) {
                    "accept", "restore" -> response.str("id")
                    else -> if (id == vm.profileId) "" else vm.profileId
                }
            }
        }
    }
}

@Composable
private fun ProfileEditor(vm: BuddyModel, initial: Rec, close: () -> Unit) {
    val creating = initial.isEmpty()
    val id = rememberSaveable { initial.str("id").ifBlank { UUID.randomUUID().toString() } }
    var name by rememberSaveable { mutableStateOf(initial.str("name")) }
    var kind by rememberSaveable { mutableStateOf(initial.str("kind").ifBlank { "Household" }) }
    var color by rememberSaveable { mutableStateOf(
        colorOptions.entries.firstOrNull { it.value == initial["color"] }?.key ?: "Lavender"
    ) }
    ProfileSheet(vm, if (creating) "New profile" else "Edit profile", close) {
        Field("Profile name", name, { name = it.take(60) })
        Choice("Type", kind, listOf("Household", "Business")) { kind = it }
        Choice("Colour", color, colorOptions.keys.toList()) { color = it }
        if (creating) ProfileCaption("Your profile starts empty. You can invite people after creating it.")
        Action(if (creating) "Create profile" else "Save profile", name.isNotBlank() && !vm.busy) {
            val fields = mapOf("name" to name.trim(), "kind" to kind, "color" to colorOptions.getValue(color))
            vm.changeProfile {
                if (creating) vm.repo.api("POST", "/profiles", fields + ("id" to id))
                else vm.repo.api("PATCH", "/profiles/${encodedId(id)}", fields)
                id
            }
        }
    }
}

@Composable
private fun ProfileTeam(vm: BuddyModel, profile: Rec, close: () -> Unit, edit: () -> Unit, remove: () -> Unit) {
    val id = profile.str("id")
    val path = "/profiles/${encodedId(id)}"
    val owner = profile["role"] == "owner"
    var team by remember { mutableStateOf<Rec?>(null) }
    var failed by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var grant by remember { mutableStateOf<Rec?>(null) }
    var pendingRemoval by remember { mutableStateOf<Rec?>(null) }
    val context = LocalContext.current
    LaunchedEffect(id, revision) {
        if (!owner) return@LaunchedEffect
        team = null
        failed = false
        try {
            team = vm.repo.api("GET", "$path/members")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failed = true
        }
    }

    val selected = grant
    if (selected != null) {
        GrantForm(vm, path, selected, { grant = null }) {
            revision++
            grant = null
        }
        return
    }
    ProfileSheet(vm, profile.str("name"), close) {
        Panel {
            Text("${profile.str("kind")} · ${profile.roleLabel()}", style = MaterialTheme.typography.titleMedium)
            ProfileCaption(profile.toolNames())
        }
        if (owner) {
            Action("Edit profile", !vm.busy, secondary = true, onClick = edit)
            Section("Members", "Invite") { grant = emptyMap() }
            val value = team
            when {
                failed -> Action("Retry loading members", !vm.busy, secondary = true) { revision++ }
                value == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> {
                    Item("User", vm.name, "Owner", tone = "mint")
                    value.profileItems("members").forEach { person ->
                        Item("User", person.str("name"), "${person.roleLabel()} · ${person.toolNames()}", tone = "blue") {
                            grant = person
                        }
                    }
                    val waiting = value.profileItems("pending")
                    if (waiting.isNotEmpty()) Section("Pending invitations")
                    waiting.forEach { invite ->
                        Text(invite.str("email"), style = MaterialTheme.typography.titleMedium)
                        ProfileCaption("${invite.roleLabel()} · ${invite.toolNames()}")
                        Row {
                            if (!BuildConfig.USE_EMULATORS) TextButton(onClick = {
                                copyPrivate(context, "Private invitation", "https://myfinbuddy.app/app#invite=${invite.str("id")}")
                                vm.message = "Private invitation link copied."
                            }) { Text("Copy link") }
                            TextButton(enabled = !vm.busy, onClick = { pendingRemoval = invite }) { Text("Cancel invitation") }
                        }
                    }
                }
            }
        }
        Action(if (owner) "Archive profile" else "Leave profile", !vm.busy, secondary = true, onClick = remove)
    }
    pendingRemoval?.let { invite ->
        ProfileConfirm("Cancel invitation?", "${invite.str("email")} won’t be able to join with this link.",
            "Cancel invitation", { pendingRemoval = null }) {
            pendingRemoval = null
            vm.runBusy {
                vm.repo.api("DELETE", "$path/invitations/${encodedId(invite.str("id"))}")
                revision++
            }
        }
    }
}

@Composable
private fun GrantForm(vm: BuddyModel, path: String, initial: Rec, close: () -> Unit, saved: () -> Unit) {
    val invite = initial.isEmpty()
    var email by remember { mutableStateOf("") }
    var access by remember { mutableStateOf(if (initial["role"] == "editor") "Can edit" else "Can view") }
    var tools by remember { mutableStateOf(if (invite) setOf("expenses") else initial.profileTools().toSet()) }
    var remove by remember { mutableStateOf(false) }
    val memberPath = if (invite) "" else "$path/members/${encodedId(initial.str("uid"))}"
    ProfileSheet(vm, if (invite) "Invite someone" else "Permissions", close) {
        if (invite) Field("Email address", email, { email = it.take(254) })
        else Item("User", initial.str("name"), tone = "mint")
        Choice("Permission", access, listOf("Can view", "Can edit")) { access = it }
        Section("Tools to share")
        toolTitles.forEach { (key, title) ->
            val checked = key in tools
            Row(Modifier.fillMaxWidth().toggleable(checked, role = Role.Checkbox) { tools = if (it) tools + key else tools - key }
                .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = checked, onCheckedChange = null, modifier = Modifier.padding(10.dp))
                Text(title)
            }
        }
        AnimatedVisibility("bills" in tools && "expenses" !in tools) {
            ProfileCaption("To record bill payments, also grant Expenses access.")
        }
        if (invite) ProfileCaption("Members see the records for each selected tool, including receipts with Expenses access. Share the link from Pending invitations within 7 days.")
        val emailValid = !invite || android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches()
        Action(if (invite) "Create invitation" else "Save permissions", !vm.busy && emailValid && tools.isNotEmpty()) {
            val body = mapOf("role" to if (access == "Can view") "viewer" else "editor", "tools" to tools.toList())
            vm.runBusy {
                if (invite) vm.repo.api("POST", "$path/invitations", body + ("email" to email.trim().lowercase(Locale.ROOT)))
                else vm.repo.api("PATCH", memberPath, body)
                saved()
            }
        }
        if (!invite) Action("Remove member", !vm.busy, secondary = true) { remove = true }
    }
    if (remove) ProfileConfirm("Remove member?", "${initial.str("name")} will lose access to this profile.",
        "Remove", { remove = false }) {
        remove = false
        vm.runBusy {
            vm.repo.api("DELETE", memberPath)
            saved()
        }
    }
}

