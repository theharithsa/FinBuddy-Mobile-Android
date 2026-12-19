package app.myfinbuddy.android

import android.Manifest
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.dynatrace.android.agent.Dynatrace
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SmsDeviceTest {
    private val instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val app get() = instrumentation.targetContext.applicationContext as BuddyApp

    @Before fun grantSmsToTestInstallation() {
        assumeTrue(BuildConfig.USE_EMULATORS)
        check(FirebaseApp.getInstance().options.projectId == "demo-finbuddy")
        instrumentation.uiAutomation.grantRuntimePermission(app.packageName, Manifest.permission.RECEIVE_SMS)
    }

    @Test fun missingPermissionPausesAndPreservesTheSelectedLedger() = runBlocking {
        val suffix = UUID.randomUUID().toString()
        val isolated = object : ContextWrapper(app) {
            var allowed = false
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences(name + suffix, mode)
            override fun checkPermission(permission: String, pid: Int, uid: Int) =
                if (permission == Manifest.permission.RECEIVE_SMS) {
                    if (allowed) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
                } else super.checkPermission(permission, pid, uid)
        }
        val importer = SmsExpenseImport(isolated)
        try {
            importer.enable(deviceSmsScope)
            importer.markPermissionRequested()
            importer.refreshPermission()
            assertNull(importer.activeConsent())
            assertEquals(deviceSmsScope, SmsExpenseImport(isolated).configuredConsent()?.scope)
            assertTrue(importer.permissionRequested())

            isolated.allowed = true
            importer.refreshPermission()
            assertEquals(deviceSmsScope, importer.activeConsent()?.scope)
            assertFalse(importer.permissionRequested())

            isolated.allowed = false
            importer.refreshPermission()
            assertNull(importer.activeConsent())
            assertEquals(deviceSmsScope, importer.configuredConsent()?.scope)

            importer.disable()
            isolated.allowed = true
            importer.refreshPermission()
            assertNull(importer.activeConsent())
        } finally {
            importer.disable()
        }
    }

    @Test fun privateImportAndConcurrentEditPersistAndRemovingTheAttachmentKeepsTheExpense() = runBlocking {
        val suffix = UUID.randomUUID().toString()
        val testDirectory = File(app.cacheDir, "sms-$suffix")
        val isolated = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir() = testDirectory
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences(name + suffix, mode)
        }
        val importer = SmsExpenseImport(isolated)
        val disk = LocalBooks(isolated)
        val sample = "INR 110.25 debited from A/c XX1234 to UBER via UPI. Ref 620120990001."
        try {
            assertNull(importer.activeConsent())
            importer.enable(deviceSmsScope)
            val consent = requireNotNull(importer.activeConsent())
            val alert = TransactionSms("AX-ICICIB", sample, System.currentTimeMillis())
            val manual = async {
                disk.update { it.upsert("expenses", mapOf("id" to "manual", "description" to "Manual entry")) }
            }
            val sms = async { importer.capture(alert, consent) }
            manual.await()
            sms.await()
            importer.capture(alert, consent)
            val rows = LocalBooks(isolated).load().getValue("expenses")
            assertEquals(2, rows.size)
            val row = rows.single { it.isSmsExpense() }
            assertEquals(11_025L, row.cost())
            assertEquals("Transportation", row.str("category"))
            assertEquals(sample, SmsExpenseImport(isolated).source(deviceSmsScope, row.str("id"))?.body)
            val encrypted = File(testDirectory, "books/ledger").readBytes().toString(Charsets.UTF_8)
            assertFalse(encrypted.contains(sample))

            disk.saveExpense(row + ("category" to "Travel"), null, false)
            importer.removeSource(deviceSmsScope, row.str("id"))
            importer.capture(alert, consent)
            assertNull(importer.source(deviceSmsScope, row.str("id")))
            assertEquals("Travel", disk.load().getValue("expenses").single { it.isSmsExpense() }.str("category"))
            importer.disable()
            importer.capture(alert.copy(body = sample.replace("620120990001", "620120990002")), consent)
            assertEquals(2, disk.load().getValue("expenses").size)
        } finally {
            importer.disable()
            testDirectory.deleteRecursively()
        }
    }

    @Test fun historySkipsMatchingAmountsAndLinksOnlyTheMatchingSmsExpense() = runBlocking {
        val suffix = UUID.randomUUID().toString()
        val directory = File(app.cacheDir, "history-$suffix")
        val isolated = object : ContextWrapper(app) {
            override fun getNoBackupFilesDir() = directory
            override fun getSharedPreferences(name: String, mode: Int) = super.getSharedPreferences(name + suffix, mode)
            override fun checkPermission(permission: String, pid: Int, uid: Int) =
                if (permission == Manifest.permission.READ_SMS) PackageManager.PERMISSION_GRANTED
                else super.checkPermission(permission, pid, uid)
        }
        val disk = LocalBooks(isolated)
        val importer = SmsExpenseImport(isolated)
        val now = System.currentTimeMillis()
        fun alert(id: Long, amount: String, reference: String): SmsHistoryEntry {
            val sms = TransactionSms("AX-ICICIB", "INR $amount debited from A/c XX1234 to SWIGGY via UPI. Ref $reference.",
                now - id * 86_400_000)
            return SmsHistoryEntry(id, sms, requireNotNull(parseTransactionSms(sms, java.time.ZoneId.systemDefault(), now)))
        }
        val skipped = alert(1, "110.25", "620120980001")
        val saved = alert(2, "340.99", "620120980002")
        val sameBatch = alert(3, "340.99", "620120980003")
        try {
            disk.update { books -> books.upsert("expenses", mapOf(
                "id" to "manual", "amount" to 110.25, "date" to "2024-01-09", "description" to "Earlier manually entered expense"
            )) }
            assertNull(importer.configuredConsent())
            assertEquals(
                listOf(SmsHistoryResult.SAME_AMOUNT, SmsHistoryResult.ADDED, SmsHistoryResult.SAME_AMOUNT, SmsHistoryResult.ALREADY_IMPORTED),
                importer.importHistoryBatch(deviceSmsScope, listOf(skipped, saved, sameBatch, saved))
            )
            assertEquals(2, disk.load().getValue("expenses").size)
            assertEquals(saved.message.body, importer.source(deviceSmsScope, saved.expenseId)?.body)
            assertNull(importer.source(deviceSmsScope, skipped.expenseId))
            assertNull(importer.source(deviceSmsScope, sameBatch.expenseId))
            importer.removeSource(deviceSmsScope, saved.expenseId)
            assertEquals(listOf(SmsHistoryResult.ALREADY_IMPORTED), importer.importHistoryBatch(deviceSmsScope, listOf(saved)))
            assertNull(importer.source(deviceSmsScope, saved.expenseId))
            disk.update { it + ("expenses" to it["expenses"].orEmpty().filterNot { row -> row.str("id") == saved.expenseId }) }
            assertEquals(listOf(SmsHistoryResult.REMOVED), importer.importHistoryBatch(deviceSmsScope, listOf(saved)))
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test fun personalImportSyncsDerivedFieldsAndRetriesPreserveEdits() = runBlocking {
        val auth = FirebaseAuth.getInstance()
        check(auth.currentUser == null)
        val disk = LocalBooks(app)
        val importer = app.smsImport
        val account = requireNotNull(auth.createUserWithEmailAndPassword(
            "${UUID.randomUUID()}@example.com", UUID.randomUUID().toString()
        ).await().user)
        val cloudScope = personalSmsScope(account.uid)
        val sample = "Rs.279.20 paid to SWIGGY on 15-Dec-26 via UPI. UPI Ref no 643210912349."
        val alerts = FirebaseFirestore.getInstance().collection("prod/data/users/${account.uid}/expenses")
        val alert = TransactionSms("AX-HDFCBK-S", sample, System.currentTimeMillis())
        val parsed = requireNotNull(parseTransactionSms(alert, java.time.ZoneId.systemDefault()))
        val key = "sms-${parsed.fingerprint}"
        val doc = alerts.document("android-$key")
        val verifyDynatrace = InstrumentationRegistry.getArguments().getString("finbuddyVerifyDynatrace") == "true"
        var diagnosticsActivity: ActivityScenario<FinBuddyActivity>? = null
        try {
            if (verifyDynatrace) {
                instrumentation.runOnMainSync { app.diagnostics.setEnabled(true) }
                diagnosticsActivity = ActivityScenario.launch(FinBuddyActivity::class.java)
                withTimeout(30_000) {
                    while (!Dynatrace.getCaptureStatus()) delay(250)
                }
            }
            // Simulate the saved opt-in from Android 1.2.0 before device assignments existed.
            check(app.getSharedPreferences("sms-expense-import", 0).edit()
                .putString("scope", cloudScope)
                .putLong("enabledAt", System.currentTimeMillis())
                .remove("assigned").commit())
            importer.capture(alert, requireNotNull(importer.activeConsent()))
            // Wait for the constrained worker to commit the derived expense and mark its attachment ready.
            withTimeout(45_000) {
                while (doc.get(Source.SERVER).await().data == null ||
                    importer.source(cloudScope, doc.id) == null) delay(300)
            }
            val saved = doc.get(Source.SERVER).await().data.orEmpty()
            assertEquals("Food & Dining", saved["category"])
            assertEquals(279.2, (saved["amount"] as Number).toDouble(), 0.0)
            assertFalse(saved.values.any { it == sample })
            assertFalse(saved.keys.any { it in setOf("sender", "body", "sentAt", "scope", "pendingExpense") })
            assertTrue(disk.load()["expenses"].orEmpty().none { it.str("id") == doc.id })
            assertEquals(sample, importer.source(cloudScope, doc.id)?.body)

            doc.update("description", "Corrected by tester").await()
            Repository().importSmsExpense(SmsCloudDestination(account.uid, null), importer.installationId,
                parsed.fields, parsed.fingerprint)
            assertEquals("Corrected by tester", doc.get(Source.SERVER).await().getString("description"))
            assertEquals(1, alerts.get(Source.SERVER).await().documents.size)
            assertNull(importer.source(personalSmsScope("other-synthetic-account"), doc.id))
            assertNull(importer.source(deviceSmsScope, doc.id))
            if (verifyDynatrace) {
                // Grail sends action batches on its own schedule. Keep the opted-in session open.
                delay(135_000)
            }
        } finally {
            if (verifyDynatrace) {
                diagnosticsActivity?.close()
                instrumentation.runOnMainSync { app.diagnostics.setEnabled(false) }
            }
            importer.disable(cloudScope)
            try {
                doc.delete().await()
                account.delete().await()
            } finally {
                auth.signOut()
                disk.update { books ->
                    val remaining = books[smsImportsKey].orEmpty().filterNot { it.str("id") == doc.id }
                    if (remaining.isEmpty()) books - smsImportsKey else books + (smsImportsKey to remaining)
                }
                // The integration suite uses a fresh emulator install. Restore the empty ledger for WorkspaceTest.
                val ledger = File(app.noBackupFilesDir, "books/ledger")
                if (disk.load().isEmpty()) ledger.delete()
            }
        }
    }
}
