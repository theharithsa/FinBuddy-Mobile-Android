package app.myfinbuddy.android

import androidx.core.net.toUri
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.StorageReference
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Personal data uses exactly the web owner's collections. Shared accounts never use this path. */
internal class DataPersonal(private val user: FirebaseUser, environment: String) {
    val uid = user.uid
    private val db = FirebaseFirestore.getInstance()
    private val root = db.document("$environment/data")
    private val owner = root.collection("users").document(checkedId(user.uid))
    private val receiptRoot = "$environment/receipts/${user.uid}/"
    private fun collection(kind: String) = owner.collection(financeKinds.getValue(kind).collection)
    // In-memory snapshots belong to one successful load and are dropped on sign-out.
    private val reviewed = ConcurrentHashMap<String, Map<String, Rec>>()

    private fun verifyEditable(kind: String, id: String, current: Rec?) {
        if (current == null || reviewed[kind]?.get(id) != current) {
            throw DataApiException(409, "This record changed. Refresh your workspace before trying again.")
        }
        if (current.flag("isPublic")) {
            throw DataApiException(409, "Manage this public item in the FinBuddy web app.")
        }
    }

    suspend fun list(kind: String): List<Rec> {
        val result = mutableListOf<Rec>()
        val original = mutableMapOf<String, Rec>()
        val base = collection(kind).orderBy(FieldPath.documentId()).limit(400)
        var page = base
        while (true) {
            val docs = page.get(Source.SERVER).await().documents
            docs.forEach { doc ->
                val fields = doc.data.orEmpty()
                original[doc.id] = fields
                val row = fields + ("id" to doc.id)
                // Keep token-bearing download URLs out of UI state. Fetch by authenticated ID when opened.
                result.add(if (kind == "expenses") row.minus("receiptUrl") +
                    ("hasReceipt" to (receiptRef(row["receiptUrl"]) != null)) else row)
            }
            if (docs.size < 400) break
            page = base.startAfter(docs.last())
        }
        reviewed[kind] = original
        return result
    }

    private fun receiptRef(value: Any?): StorageReference? {
        if (value !is String || value.isBlank()) return null
        val url = value.toUri()
        val storage = FirebaseStorage.getInstance()
        val bucket = storage.reference.bucket
        val validHost = if (BuildConfig.USE_EMULATORS) {
            url.scheme == "http" && url.host in setOf("10.0.2.2", "127.0.0.1", "localhost") && url.port == 9199
        } else {
            url.scheme == "https" && url.host == "firebasestorage.googleapis.com" && url.port in listOf(-1, 443)
        }
        val prefix = "/v0/b/$bucket/o/"
        val path = url.path ?: return null
        if (!validHost || !path.startsWith(prefix + receiptRoot)) return null
        val fileName = path.removePrefix(prefix + receiptRoot)
        if (fileName.isBlank() || fileName in setOf(".", "..") || fileName.any { it == '/' || it == '\\' || it.code < 32 }) return null
        return storage.reference.child(receiptRoot + fileName)
    }

    suspend fun receipt(id: String): ByteArray {
        val expense = collection("expenses").document(checkedId(id)).get(Source.SERVER).await()
        val ref = receiptRef(expense.get("receiptUrl")) ?: error("This receipt is unavailable.")
        return ref.getBytes(DOWNLOAD_LIMIT).await()
    }

    private suspend fun discard(ref: StorageReference?) {
        if (ref == null) return
        try {
            ref.delete().await()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // The ledger write committed. A cleanup error must not invite a duplicate submission.
        }
    }

    suspend fun save(kind: String, row: Rec, fields: Rec, requestId: String, upload: DataReceipt?) {
        val creating = row.str("id").isEmpty()
        val id = if (creating) "android-${requestKey(requestId)}" else checkedId(row.str("id"))
        val ref = collection(kind).document(id)
        val app = when (kind) {
            "apps" -> paymentApp(fields.str("name")) ?: return
            "expenses" -> paymentApp(fields.str("app"))
            else -> null
        }
        val isLabel = kind == "categories" || kind == "people"
        require(!row.flag("isPublic")) { "Manage public items in the FinBuddy web app." }
        val values = fields.toMutableMap()
        if (kind == "budgetTemplates") {
            val entries = fields["budgets"] as? List<*> ?: error("Set at least one budget first.")
            require(entries.size in 1..50) { "Choose between 1 and 50 budget categories." }
            values["totalBudget"] = entries.sumOf {
                val limit = (it as? Map<*, *>)?.get("limit") as? Number ?: error("Missing budget limit.")
                java.math.BigDecimal(limit.toString())
            }.toDouble()
            if (creating) values["usageCount"] = 0
        }
        if (creating) {
            if (kind in setOf("expenses", "templates", "categories", "people", "budgetTemplates")) {
                values["createdAt"] = Instant.now().toString()
            }
            if (kind == "budgets") values["spent"] = 0.0
            if (isLabel || kind == "budgetTemplates") {
                values["userId"] = user.uid
                values["isPublic"] = false
                values["createdBy"] = "FinBuddy member"
            }
        }
        val replacing = kind == "expenses" && (upload != null || row["_removeReceipt"] == true)
        // Catch stale edits before uploading an attachment. The transaction checks again before saving.
        if (!creating && upload != null) verifyEditable(kind, id, ref.get(Source.SERVER).await().data)
        val newFile = upload?.let { receipt ->
            val file = FirebaseStorage.getInstance().reference.child(receiptRoot + UUID.randomUUID() + "." + receipt.extension)
            val metadata = StorageMetadata.Builder().setContentType(receipt.type).setCacheControl("private, no-store").build()
            file.putBytes(receipt.bytes, metadata).await()
            values["receiptUrl"] = try {
                file.downloadUrl.await().toString()
            } catch (failure: Exception) {
                // No ledger transaction has started. This newly uploaded object cannot be referenced.
                discard(file)
                throw failure
            }
            values["receiptFileName"] = receipt.name
            file
        }
        if (replacing && newFile == null && !creating) {
            values["receiptUrl"] = FieldValue.delete()
            values["receiptFileName"] = FieldValue.delete()
        }
        // A stable request ID makes a retry safe even if the previous acknowledgement was lost.
        val unused = try {
            db.runTransaction<StorageReference?> { tx ->
                if (kind == "apps" && app != null) {
                    tx.set(collection("apps").document(app.first), mapOf("name" to app.second), SetOptions.merge())
                    return@runTransaction null
                }
                val prior = tx.get(ref)
                if (creating && prior.exists()) {
                    val same = fields.all { (key, value) ->
                        val existing = prior.get(key)
                        if (existing is Number && value is Number) existing.toDouble() == value.toDouble() else existing == value
                    }
                    if (!same) throw DataApiException(409, "This save has already been used. Refresh and review your records.")
                    return@runTransaction newFile
                }
                if (!creating) verifyEditable(kind, id, prior.data)
                tx.set(ref, values, SetOptions.merge())
                app?.let { tx.set(collection("apps").document(it.first), mapOf("name" to it.second), SetOptions.merge()) }
                if (replacing) receiptRef(prior.get("receiptUrl")) else null
            }.await()
        } catch (conflict: DataApiException) {
            // The transaction rejected our change. An ambiguous network failure may have committed.
            discard(newFile)
            throw conflict
        }
        discard(unused)
    }

    suspend fun delete(kind: String, id: String) {
        require(kind != "payments") { "Remove the linked expense to undo a payment." }
        val ref = collection(kind).document(checkedId(id))
        val unused = db.runTransaction<StorageReference?> { tx ->
            val previous = tx.get(ref)
            verifyEditable(kind, id, previous.data)
            // Preserve the bill schedule. Only undo the marker if it still points at this expense.
            if (kind == "expenses") {
                val key = previous.getString("billPaymentKey")
                if (!key.isNullOrBlank()) {
                    val payment = collection("payments").document(checkedId(key))
                    if (tx.get(payment).getString("expenseId") == id) tx.delete(payment)
                }
            }
            tx.delete(ref)
            if (kind == "expenses") receiptRef(previous.get("receiptUrl")) else null
        }.await()
        discard(unused)
    }

    suspend fun pay(billId: String, dueDate: String, input: Rec) {
        val due = validDay(dueDate)
        val key = "${checkedId(billId)}_${dueDate.take(7)}"
        val billRef = collection("bills").document(billId)
        val payment = collection("payments").document(key)
        val ledger = collection("expenses")
        val linked = input["expenseId"] as? String
        val expense = ledger.document(linked ?: "bill-$key")
        val stamp = Instant.now().toString()
        db.runTransaction { tx ->
            val latest = tx.get(billRef).data ?: error("This bill was removed.")
            verifyEditable("bills", billId, latest)
            verifyOccurrence(latest, due)
            val previous = tx.get(payment).getString("expenseId")
            if (previous != null && tx.get(ledger.document(checkedId(previous))).exists()) {
                return@runTransaction Unit
            }
            val entry = tx.get(expense)
            val existingLink = entry.getString("billPaymentKey")
            if (linked != null) {
                verifyEditable("expenses", linked, entry.data)
                check(existingLink.isNullOrEmpty() || existingLink == key) { "This expense is linked to another bill." }
                tx.update(expense, "billPaymentKey", key)
            } else if (!entry.exists()) {
                tx.set(expense, mapOf(
                    "description" to latest["name"], "category" to "Bills & Utilities", "date" to input["date"],
                    "createdAt" to stamp, "billPaymentKey" to key, "amount" to checkedPaise(input["amountPaise"]) / 100.0
                ))
            } else {
                check(existingLink == key) { "Unable to link this payment." }
            }
            tx.set(payment, mapOf("expenseId" to expense.id, "dueDate" to dueDate))
            Unit
        }.await()
    }
}

