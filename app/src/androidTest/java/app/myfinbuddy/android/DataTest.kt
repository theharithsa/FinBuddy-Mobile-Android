package app.myfinbuddy.android

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.storage.FirebaseStorage
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Requires the isolated demo-finbuddy auth, Firestore, Storage and Functions emulators. */
@RunWith(AndroidJUnit4::class)
class DataTest {
    private fun newId() = UUID.randomUUID().toString()

    private fun withSyntheticAccount(checks: suspend (Repository) -> Unit) {
        assumeTrue(BuildConfig.USE_EMULATORS)
        check(FirebaseApp.getInstance().options.projectId == "demo-finbuddy")
        val auth = FirebaseAuth.getInstance()
        assumeTrue("Use a clean test installation", auth.currentUser == null)
        runBlocking {
            val user = auth.createUserWithEmailAndPassword("data-${newId()}@example.com", newId()).await().user!!
            try {
                withTimeout(120_000) { checks(Repository()) }
            } finally {
                try { user.delete().await() } finally { auth.signOut() }
            }
        }
    }

    private fun expense() = mapOf(
        "amount" to 1250.25, "category" to "Food & Dining", "description" to "Synthetic groceries",
        "date" to indiaToday().toString(), "app" to "Synthetic app"
    )

    @Test fun personalRetriesPaymentAndAttachment() = withSyntheticAccount { repo ->
        repo.load("")
        val today = indiaToday().toString()
        val bill = mapOf("name" to "Rent", "amountPaise" to 320000L, "dueDate" to today, "repeat" to "monthly")
        val key = newId()
        val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir
        val file = File.createTempFile("example", ".png", cache)
        try {
            file.outputStream().use { stream ->
                Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            val input = expense() + ("_receipt" to file)
            repeat(2) { repo.save("", "expenses", input, key) }
            val receipts = FirebaseStorage.getInstance().reference
                .child("prod/receipts/" + FirebaseAuth.getInstance().currentUser!!.uid)
            val conflict = runCatching { repo.save("", "expenses", input + ("amount" to 25.0), key) }.exceptionOrNull()
            assertEquals(409, (conflict as? DataApiException)?.status)
            assertEquals(1, receipts.listAll().await().items.size)
            repo.save("", "bills", bill, newId())
            val first = repo.load("")
            val saved = first.getValue("expenses").single()
            assertEquals(1250.25, saved.num("amount"), 0.0)
            assertTrue(saved.flag("hasReceipt"))
            assertArrayEquals(file.readBytes(), repo.receipt("", saved))
            assertEquals("Synthetic app", first.getValue("apps").single().str("name"))
            val savedBill = first.getValue("bills").single()
            repeat(2) { repo.pay("", savedBill, today, today, null, newId()) }
            val after = repo.load("")
            assertEquals(2, after.getValue("expenses").size)
            val payment = after.getValue("payments").single()
            assertEquals(savedBill.str("id") + "_" + today.take(7), payment.str("id"))
            assertEquals(3200.0, after.getValue("expenses").single {
                it.str("id") == payment.str("expenseId")
            }.num("amount"), 0.0)
            repo.delete("", "expenses", saved.str("id"))
            assertTrue(receipts.listAll().await().items.isEmpty())
            val retained = repo.load("")
            assertEquals(1, retained.getValue("expenses").size)
            assertEquals(payment, retained.getValue("payments").single())
            repo.delete("", "expenses", payment.str("expenseId"))
            val undone = repo.load("")
            assertTrue(undone.getValue("payments").isEmpty())
            assertEquals(savedBill, undone.getValue("bills").single())
        } finally { file.delete() }
    }

    @Test fun personalSyncPreservesWebMetadataAndRejectsStaleAndPublicChanges() = withSyntheticAccount { repo ->
        val uid = FirebaseAuth.getInstance().currentUser!!.uid
        val owner = FirebaseFirestore.getInstance().document("prod/data/users/$uid")
        val item = owner.collection("expenses").document("web")
        val app = owner.collection("expenseApps").document("app-synthetic%20app")
        val category = owner.collection("customCategories").document("category")
        val metadata = mapOf("billPaymentKey" to "bill_2026-12", "createdAt" to "2026-12-01", "webOnly" to "preserve")
        item.set(expense() + metadata).await()
        app.set(mapOf("name" to "Synthetic app", "webOnly" to true)).await()
        category.set(mapOf("name" to "Public category", "isPublic" to true, "userId" to uid)).await()
        val initial = repo.load("")
        val preprod = runCatching { Repository(environment = "preprod").load("") }.exceptionOrNull()
        assertEquals("environment_not_allowed", (preprod as? DataApiException)?.code)
        assertTrue(initial.getValue("profiles").isEmpty())
        assertTrue(initial.getValue("invitations").isEmpty())
        assertTrue(repo.profiles().getValue("profiles").isEmpty())
        assertTrue(runCatching { repo.api("GET", "/tokens") }.isFailure)
        assertTrue(runCatching { repo.load(newId()) }.isFailure)
        val edit = expense() + mapOf("id" to item.id, "amount" to 10.25)
        repo.save("", "expenses", edit, newId())
        val record = item.get(Source.SERVER).await()
        metadata.forEach { (field, value) -> assertEquals(value, record.get(field)) }
        assertEquals(true, app.get(Source.SERVER).await().getBoolean("webOnly"))
        repo.load("")
        // Simulate an intervening write from the same owner's browser.
        item.update("amount", 79.0).await()
        val staleSave = runCatching { repo.save("", "expenses", edit, newId()) }.exceptionOrNull()
        val staleDelete = runCatching { repo.delete("", "expenses", item.id) }.exceptionOrNull()
        assertEquals(staleSave.toString(), 409, (staleSave as? DataApiException)?.status)
        assertEquals(staleDelete.toString(), 409, (staleDelete as? DataApiException)?.status)
        assertEquals(79.0, item.get(Source.SERVER).await().getDouble("amount")!!, 0.0)
        val changed = mapOf("id" to category.id, "name" to "Changed", "isPublic" to false)
        assertTrue(runCatching { repo.save("", "categories", changed, newId()) }.isFailure)
        assertTrue(runCatching { repo.delete("", "categories", category.id) }.isFailure)
        val label = category.get(Source.SERVER).await()
        assertEquals("Public category", label.getString("name"))
        assertEquals(true, label.getBoolean("isPublic"))
        repo.clearSession()
        assertTrue(runCatching { repo.save("", "expenses", expense(), newId()) }.isFailure)
    }

    @Test fun sharedLedgerMembershipAndPlanningConflicts() = withSyntheticAccount { repo ->
        val profileId = newId()
        val path = "/profiles/$profileId"
        repo.api("POST", "/profiles", mapOf(
            "id" to profileId, "name" to "Example family", "kind" to "Household", "color" to "lavender"
        ))
        val request = newId()
        repeat(2) { repo.save(profileId, "expenses", expense(), request) }
        val first = repo.load(profileId)
        assertEquals("owner", first.getValue("profiles").single().str("role"))
        val entry = first.getValue("expenses").single()
        assertTrue(repo.load("").getValue("expenses").isEmpty())
        repo.save(profileId, "expenses", entry + ("amount" to 1500.0), newId())
        assertEquals(1500.0, repo.load(profileId).getValue("expenses").single().num("amount"), 0.0)
        val stale = Repository()
        stale.load(profileId)
        val goal = mapOf("name" to "Emergency fund", "targetPaise" to 12000000L,
            "targetMonth" to indiaToday().plusYears(1).toString().take(7), "allocations" to emptyList<Rec>())
        repo.save(profileId, "goals", goal, newId())
        val conflict = runCatching { stale.save(profileId, "goals", goal, newId()) }.exceptionOrNull()
        assertEquals(409, (conflict as? DataApiException)?.status)
        assertEquals(12000000L, repo.load(profileId).getValue("goals").single().long("targetPaise"))
        repo.api("PATCH", path, mapOf("archived" to true))
        val denial = runCatching { repo.save(profileId, "expenses", expense(), newId()) }.exceptionOrNull()
        assertEquals(403, (denial as? DataApiException)?.status)
    }
}
