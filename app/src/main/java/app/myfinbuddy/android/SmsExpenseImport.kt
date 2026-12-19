package app.myfinbuddy.android

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

internal const val smsImportsKey = "smsImports"
internal const val deviceSmsScope = "device"
internal fun personalSmsScope(uid: String) = "personal/$uid"
internal fun cloudSmsScope(uid: String, profileId: String) =
    if (profileId.isEmpty()) personalSmsScope(uid) else "profile/$uid/$profileId"
internal const val SMS_DEVICE_CONFLICT =
    "SMS import is already on for this profile on another phone. Turn it off there to use this phone."

internal data class SmsCloudDestination(val uid: String, val profileId: String?) {
    companion object {
        fun from(scope: String): SmsCloudDestination? {
            val parts = scope.split('/')
            return when {
                parts.size == 2 && parts[0] == "personal" -> SmsCloudDestination(parts[1], null)
                parts.size == 3 && parts[0] == "profile" -> SmsCloudDestination(parts[1], parts[2])
                else -> null
            }
        }
    }
}

private const val expenseIdPrefix = "android-sms-"
private val importedExpenseId = Regex("android-sms-[0-9a-f]{64}")
internal fun Rec.isSmsExpense() = importedExpenseId.matches(str("id"))
internal fun smsExpenseId(fingerprint: String) = expenseIdPrefix + fingerprint

internal data class SmsConsent(val scope: String, val enabledAt: Long)
internal data class SmsSource(val sender: String, val body: String, val sentAt: Long)
internal data class SmsLedgerStatus(val links: Set<String> = emptySet(), val pending: Int = 0)

private val Rec.pendingExpense: Rec?
    @Suppress("UNCHECKED_CAST") get() = this["pendingExpense"] as? Rec

internal fun Books.smsStatus(scope: String): SmsLedgerStatus {
    val entries = this[smsImportsKey].orEmpty().filter { it.str("scope") == scope && it.str("body").isNotEmpty() }
    return SmsLedgerStatus(
        links = entries.filter { it.pendingExpense == null }.mapTo(mutableSetOf()) { it.str("id") },
        pending = entries.count { it.pendingExpense != null }
    )
}

/** SMS links and the sync queue are device-local. WorkManager receives identifiers only. */
internal class SmsExpenseImport(private val context: Context) {
    private val disk = LocalBooks(context)
    private val prefs = context.getSharedPreferences("sms-expense-import", Context.MODE_PRIVATE)
    private val diagnostics get() = (context.applicationContext as? BuddyApp)?.diagnostics
    private val repository = Repository()
    private val configuration = Mutex()
    private val updates = MutableStateFlow(0L)
    val changes = updates.asStateFlow()
    internal val installationId: String by lazy {
        prefs.getString("installationId", null) ?: UUID.randomUUID().toString().also {
            persistSettings { putString("installationId", it) }
        }
    }

    // Check disk persistence before using these settings to assign a profile.
    @SuppressLint("UseKtx")
    private inline fun persistSettings(change: SharedPreferences.Editor.() -> Unit) {
        val editor = prefs.edit()
        editor.change()
        check(editor.commit()) { "Couldn’t save this phone’s SMS settings." }
    }

    fun hasSmsPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
        PackageManager.PERMISSION_GRANTED

    fun hasHistoryPermission() = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) ==
        PackageManager.PERMISSION_GRANTED

    fun historyPermissionRequested() = prefs.getBoolean("historyPermissionRequested", false)

    fun markHistoryPermissionRequested() = prefs.edit { putBoolean("historyPermissionRequested", true) }

    fun supportsSms() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)

    private fun signedInUid(): String? {
        if (!BuildConfig.HAS_FIREBASE && !BuildConfig.USE_EMULATORS) return null
        return FirebaseAuth.getInstance().currentUser?.uid
    }

    private fun signedInDestination(scope: String): SmsCloudDestination? =
        SmsCloudDestination.from(scope)?.takeIf { it.uid == signedInUid() }

    private fun consent(): SmsConsent? = prefs.all.let { values ->
        val scope = values["scope"] as? String ?: return null
        val enabledAt = values["enabledAt"] as? Long ?: return null
        SmsConsent(scope, enabledAt)
    }

    fun configuredConsent(): SmsConsent? =
        consent()?.takeIf { it.scope == deviceSmsScope || signedInDestination(it.scope) != null }

    fun activeConsent(): SmsConsent? = configuredConsent()?.takeIf { hasSmsPermission() }

    suspend fun requireAvailable(scope: String) {
        if (scope == deviceSmsScope) return
        val destination = requireNotNull(signedInDestination(scope))
        if (repository.smsDevice(destination, installationId, "status") == "on_another_device") {
            throw DataApiException(409, SMS_DEVICE_CONFLICT, "sms_device_conflict")
        }
    }

    suspend fun enable(scope: String) = configuration.withLock {
        val previous = consent()
        if (previous?.scope == scope && (scope == deviceSmsScope || prefs.getBoolean("assigned", false))) {
            return@withLock
        }
        val destination = if (scope == deviceSmsScope) null else requireNotNull(signedInDestination(scope))
        if (destination != null) repository.smsDevice(destination, installationId, "assign")
        val previousCloud = previous?.scope?.let(SmsCloudDestination::from)
        val release = previous?.scope?.takeIf {
            previousCloud != null && previousCloud.uid != destination?.uid && prefs.getBoolean("assigned", false)
        }
        val pending = releases() - scope + listOfNotNull(release)
        persistSettings {
            putString("scope", scope)
            putLong("enabledAt", previous?.takeIf { it.scope == scope }?.enabledAt ?: System.currentTimeMillis())
            putBoolean("assigned", destination != null)
            putStringSet("releases", pending)
        }
        release?.let(::enqueueRelease)
        diagnostics?.record(SmsDiagnostic.IMPORT_CONSENT_GRANTED)
        notifyChanged()
    }

    suspend fun disable(scope: String? = null) {
        val release = configuration.withLock {
            val current = consent() ?: return
            if (scope != null && scope != current.scope) return
            clearConsent(current, release = current.scope != deviceSmsScope)
        }
        if (release != null && signedInDestination(release) != null) {
            enqueueRelease(release)
            releaseAssignment(release)
        }
    }

    private fun clearConsent(current: SmsConsent, release: Boolean): String? {
        persistSettings {
            remove("scope")
            remove("enabledAt")
            remove("assigned")
            if (release) putStringSet("releases", releases() + current.scope)
        }
        diagnostics?.record(SmsDiagnostic.IMPORT_DISABLED)
        notifyChanged()
        return current.scope.takeIf { release }
    }

    private fun releases() = prefs.getStringSet("releases", emptySet()).orEmpty()

    fun releasePending(scope: String) = scope in releases()

    // Serialisation stops an older release retry from clearing a subsequent opt-in on this phone.
    suspend fun releaseAssignment(scope: String) = configuration.withLock {
        val destination = signedInDestination(scope) ?: return@withLock
        if (!releasePending(scope)) return@withLock
        repository.smsDevice(destination, installationId, "release")
        persistSettings { putStringSet("releases", releases() - scope) }
        notifyChanged()
    }

    fun refreshPermission() {
        if (hasSmsPermission() && permissionRequested()) prefs.edit { remove("permissionRequested") }
        notifyChanged()
    }

    fun permissionRequested() = prefs.getBoolean("permissionRequested", false)

    fun markPermissionRequested() = prefs.edit { putBoolean("permissionRequested", true) }

    private fun notifyChanged() = updates.update { it + 1 }

    suspend fun capture(alert: TransactionSms, consent: SmsConsent) {
        val receivedAt = System.currentTimeMillis()
        if (receivedAt < consent.enabledAt) return
        val parsed = parseTransactionSms(alert, ZoneId.systemDefault(), receivedAt) ?: return
        val id = smsExpenseId(parsed.fingerprint)
        val cloud = consent.scope != deviceSmsScope
        var saved = false
        disk.update { books ->
            val entries = books[smsImportsKey].orEmpty()
            if (activeConsent() != consent || entries.any {
                    it.str("id") == id && it.str("scope").let { scope -> scope == consent.scope || scope.isEmpty() }
                }
            ) return@update books
            val source = smsRecord(consent.scope, id, alert, receivedAt)
            val expiry = receivedAt - 90L * 24 * 60 * 60 * 1000
            val imports = entries.filter { it.str("body").isNotEmpty() || it.long("receivedAt") >= expiry }
            saved = true
            val entry = if (cloud) source + ("pendingExpense" to parsed.fields) else source
            val next = books + (smsImportsKey to (imports + entry))
            if (cloud) next else next.upsert("expenses", parsed.fields + mapOf(
                "id" to id, "createdAt" to Instant.ofEpochMilli(receivedAt).toString()
            ))
        }
        if (saved) {
            if (!cloud) diagnostics?.record(SmsDiagnostic.DEVICE_EXPENSE_ADDED)
            notifyChanged()
            if (cloud) enqueue(consent.scope, id)
        }
    }

    suspend fun importHistoryBatch(scope: String, entries: List<SmsHistoryEntry>): List<SmsHistoryResult> {
        if (!hasHistoryPermission()) throw SecurityException("Allow Android SMS access to import messages.")
        require(entries.size in 1..smsHistoryBatchSize)
        val now = System.currentTimeMillis()
        val results = if (scope == deviceSmsScope) {
            importPrivateHistory(entries, now)
        } else {
            val destination = requireNotNull(signedInDestination(scope))
            val outcomes = repository.importSmsHistory(destination, installationId, entries)
            disk.update { books ->
                val existing = books[smsImportsKey].orEmpty()
                val previous = existing.filter { it.str("scope") == scope }
                val links = previous.associateBy { it.str("id") }.toMutableMap()
                val legacyRemoved = existing.filter { it.str("scope").isEmpty() }.mapTo(mutableSetOf()) { it.str("id") }
                entries.zip(outcomes).forEach { (entry, outcome) ->
                    if (outcome == SmsHistoryResult.ADDED || outcome == SmsHistoryResult.ALREADY_IMPORTED) {
                        val prior = links[entry.expenseId]
                        if (prior?.pendingExpense != null) links[entry.expenseId] = prior.minus("pendingExpense")
                        else if (prior == null && entry.expenseId !in legacyRemoved) {
                            links[entry.expenseId] = smsRecord(scope, entry.expenseId, entry.message, now)
                        }
                    }
                }
                val updated = links.values.toList()
                if (updated == previous) books else books + (smsImportsKey to (existing.filterNot { it.str("scope") == scope } + updated))
            }
            outcomes
        }
        notifyChanged()
        return results
    }

    private suspend fun importPrivateHistory(entries: List<SmsHistoryEntry>, now: Long): List<SmsHistoryResult> {
        val results = mutableListOf<SmsHistoryResult>()
        disk.update { books ->
            val expenses = books["expenses"].orEmpty().toMutableList()
            val present = expenses.mapTo(mutableSetOf()) { it.str("id") }
            val amounts = expenses.mapTo(mutableSetOf()) { it.cost() }
            val links = books[smsImportsKey].orEmpty().toMutableList()
            val recorded = links.filter { it.str("scope").let { scope -> scope == deviceSmsScope || scope.isEmpty() } }
                .mapTo(mutableSetOf()) { it.str("id") }
            for (entry in entries) {
                val id = entry.expenseId
                val status = when {
                    id in present -> SmsHistoryResult.ALREADY_IMPORTED
                    id in recorded -> SmsHistoryResult.REMOVED
                    entry.amount in amounts -> SmsHistoryResult.SAME_AMOUNT
                    else -> {
                        expenses.add(entry.parsed.fields + mapOf("id" to id, "createdAt" to Instant.ofEpochMilli(now).toString()))
                        present.add(id)
                        amounts.add(entry.amount)
                        SmsHistoryResult.ADDED
                    }
                }
                if (id in present && recorded.add(id)) links.add(smsRecord(deviceSmsScope, id, entry.message, now))
                results.add(status)
            }
            if (expenses == books["expenses"].orEmpty() && links == books[smsImportsKey].orEmpty()) books
            else books + mapOf("expenses" to expenses, smsImportsKey to links)
        }
        return results
    }

    suspend fun source(scope: String, id: String): SmsSource? {
        if (scope != deviceSmsScope && signedInDestination(scope) == null) return null
        return disk.load()[smsImportsKey].orEmpty().firstOrNull {
            it.str("id") == id && it.str("scope") == scope && it.str("body").isNotEmpty() && it.pendingExpense == null
        }?.let { SmsSource(it.str("sender"), it.str("body"), it.long("sentAt")) }
    }

    suspend fun removeSource(scope: String, id: String) {
        disk.update { it.removeSmsSource(scope, id) }
        diagnostics?.record(SmsDiagnostic.ATTACHMENT_REMOVED)
        notifyChanged()
    }

    suspend fun resume() {
        releases().filter { signedInDestination(it) != null }.forEach(::enqueueRelease)
        val scope = configuredConsent()?.scope ?: return
        if (signedInDestination(scope) == null || !ensureAssignment(scope)) return
        disk.load()[smsImportsKey].orEmpty().forEach {
            if (it.str("scope") == scope && it.pendingExpense != null) enqueue(scope, it.str("id"))
        }
    }

    /** On upgrade, give the phone that held the existing Personal opt-in a chance to register it. */
    private suspend fun ensureAssignment(scope: String): Boolean = configuration.withLock {
        if (configuredConsent()?.scope != scope) return@withLock false
        if (prefs.getBoolean("assigned", false)) return@withLock true
        val destination = signedInDestination(scope) ?: return@withLock false
        try {
            repository.smsDevice(destination, installationId, "assign")
        } catch (error: DataApiException) {
            if (error.code != "sms_device_conflict") throw error
            consent()?.let { clearConsent(it, release = false) }
            return@withLock false
        }
        persistSettings { putBoolean("assigned", true) }
        notifyChanged()
        true
    }

    private fun enqueue(scope: String, id: String) =
        enqueueWork("sms:$scope:$id", workDataOf("scope" to scope, "expenseId" to id))

    private fun enqueueRelease(scope: String) =
        enqueueWork("sms:release:$scope", workDataOf("releaseScope" to scope))

    private fun enqueueWork(key: String, data: Data) {
        val request = OneTimeWorkRequestBuilder<SmsSyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInputData(data)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(key, ExistingWorkPolicy.KEEP, request)
    }

    suspend fun sync(id: String, requestedScope: String?) {
        if (!importedExpenseId.matches(id)) return
        // Work scheduled before the upgrade only contained an ID and targeted Personal.
        val scope = requestedScope ?: signedInUid()?.let(::personalSmsScope) ?: return
        val destination = signedInDestination(scope) ?: return
        val entry = disk.load()[smsImportsKey].orEmpty().find { it.str("id") == id && it.str("scope") == scope }
        val fields = entry?.pendingExpense ?: return
        val expected = configuredConsent()?.takeIf { it.scope == scope } ?: return
        if (!ensureAssignment(scope) || configuredConsent() != expected) return
        try {
            repository.importSmsExpense(destination, installationId, fields, id.removePrefix(expenseIdPrefix))
        } catch (error: DataApiException) {
            when (error.code) {
                "record_removed" -> {
                    removeSource(scope, id)
                    return
                }
                "sms_device_required", "profile_access" -> {
                    val release = configuration.withLock {
                        consent()?.takeIf { it == expected }?.let { clearConsent(it, release = error.code == "profile_access") }
                    }
                    release?.let(::enqueueRelease)
                    return
                }
                else -> throw error
            }
        }
        disk.update { books ->
            val entries = books[smsImportsKey].orEmpty()
            books + (smsImportsKey to entries.map {
                if (it.str("id") == id && it.str("scope") == scope) it.minus("pendingExpense") else it
            })
        }
        diagnostics?.record(if (destination.profileId == null) SmsDiagnostic.PERSONAL_EXPENSE_SYNCED
            else SmsDiagnostic.PROFILE_EXPENSE_SYNCED)
        notifyChanged()
    }
}

private fun smsRecord(scope: String, id: String, message: TransactionSms, receivedAt: Long): Rec = mapOf(
    "id" to id, "scope" to scope, "sender" to message.sender, "body" to message.body,
    "sentAt" to message.sentAt, "receivedAt" to receivedAt
)

internal fun Books.removeSmsSource(scope: String, id: String): Books {
    val entries = this[smsImportsKey] ?: return this
    return this + (smsImportsKey to entries.map {
        if (it.str("scope") == scope && it.str("id") == id) it.filterKeys { key ->
            key == "id" || key == "scope" || key == "receivedAt"
        } else it
    })
}

class SmsSyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result = try {
        val importer = (applicationContext as BuddyApp).smsImport
        val release = inputData.getString("releaseScope")
        val id = inputData.getString("expenseId")
        when {
            release != null -> importer.releaseAssignment(release)
            id != null -> importer.sync(id, inputData.getString("scope"))
        }
        Result.success()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        if (runAttemptCount < 8) Result.retry() else Result.failure()
    }
}
