package app.myfinbuddy.android

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/** Personal records use the owner's collections. Shared records always go through the membership API. */
class Repository(private val environment: String = "prod") {
    init { require(environment == "prod" || environment == "preprod") }

    private val auth get() = FirebaseAuth.getInstance()
    private val user get() = auth.currentUser ?: error("Sign in to continue.")
    private val revisions = ConcurrentHashMap<Pair<String, String>, Long>()
    @Volatile private var personalLedger: DataPersonal? = null

    fun clearSession() {
        personalLedger = null
        revisions.clear()
    }

    private fun ledger(owner: FirebaseUser): DataPersonal =
        personalLedger?.takeIf { it.uid == owner.uid }
            ?: throw DataApiException(401, "Open your personal workspace before continuing.")

    private fun checkProfile(profileId: String) {
        if (profileId.isNotEmpty()) checkedId(profileId)
    }

    private suspend fun session(owner: FirebaseUser): DataTransport {
        val token = owner.getIdToken(false).await()
        check(owner.uid == user.uid) { "Your account changed. Refresh and try again." }
        val allowed = if (environment == "prod") token.claims["finbuddyEnvironment"] != "preprod"
            else token.claims["finbuddyPreprodAccess"] == true
        if (!allowed) throw DataApiException(403, "This account cannot open this FinBuddy environment.", "environment_not_allowed")
        val jwt = token.token ?: error("Sign in again to continue.")
        return DataTransport(environment, jwt)
    }

    suspend fun api(method: String, path: String, body: Rec? = null, requestId: String? = null): Rec {
        val route = path.substringBefore('?')
        require(route == "/profiles" || route.startsWith("/profiles/") ||
            (route == "/finvision/adoption" && method in setOf("GET", "POST"))) {
            "This operation isn't available on Android."
        }
        val owner = user
        if (route == "/finvision/adoption") ledger(owner)
        return session(owner).json(method, path, body, requestId)
    }

    private fun prefix(profileId: String) = if (profileId.isEmpty()) "" else "/profiles/${encodedId(profileId)}"

    @Suppress("UNCHECKED_CAST")
    private fun Rec.entriesFor(key: String): List<Rec> =
        (this[key] as? List<*>)?.map { it as? Rec ?: error("Unexpected record in FinBuddy response.") }
            ?: error("FinBuddy did not return a $key list.")

    private fun directory(response: Rec): Books =
        listOf("profiles", "archived", "invitations").associateWith { response.entriesFor(it) }

    suspend fun profiles(): Books = directory(api("GET", "/profiles"))

    private suspend fun readShared(transport: DataTransport, profileId: String, kind: String): List<Rec> {
        val route = prefix(profileId) + "/" + financeKinds.getValue(kind).endpoint
        if (kind == "apps") {
            return transport.json("GET", route).entriesFor("items").filter { paymentApp(it.str("name")) != null }
        }
        val seen = hashSetOf<String>()
        val items = mutableListOf<Rec>()
        var cursor = ""
        while (true) {
            val page = transport.json("GET", "$route?limit=100$cursor")
            items += page.entriesFor("items")
            val next = page["nextCursor"] as? String ?: break
            check(seen.add(next)) { "FinBuddy returned a repeated page. Refresh and try again." }
            cursor = "&cursor=${encodedId(next)}"
        }
        return items
    }

    private suspend fun optionalApi(block: suspend () -> Rec): Rec? = try {
        block()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (e: DataApiException) {
        if (e.status == 401 || e.status == 403) throw e
        null
    } catch (_: java.io.IOException) {
        null
    }

    suspend fun load(profileId: String): Map<String, List<Rec>> = coroutineScope {
        checkProfile(profileId)
        val owner = user
        val personal = profileId.isEmpty()
        val transport = session(owner)
        val ledger = if (personal) DataPersonal(owner, environment) else null
        val result = mutableMapOf<String, List<Rec>>()
        val warnings = mutableListOf<Rec>()
        // Directory failures must not block Personal. Never fetch shared records without a fresh grant.
        val directoryRequest = async {
            val response = if (personal) optionalApi { transport.json("GET", "/profiles") }
                else transport.json("GET", "/profiles")
            response?.let(::directory)
        }
        val grants = if (personal) emptySet() else {
            val profile = directoryRequest.await()?.get("profiles")?.find {
                it["id"] == profileId && it["archived"] == false && it["role"] in setOf("owner","editor","viewer")
            } ?: throw DataApiException(403, "This profile is no longer shared with you.", "profile_access")
            (profile["tools"] as? List<*>)?.filterIsInstance<String>()?.toSet().orEmpty()
        }
        val planning = async {
            if (personal || "finvision" in grants) optionalApi {
                transport.json("GET", prefix(profileId) + "/finvision")
            } else null
        }
        financeKinds.map { (kind, spec) ->
            async(Dispatchers.IO) {
                val records = when {
                    ledger != null -> ledger.list(kind)
                    grants.containsAll(spec.grants) -> readShared(transport, profileId, kind)
                    else -> emptyList()
                }
                kind to if (kind == "expenses") records.sortedWith(
                    compareByDescending<Rec> { it.str("date") }.thenByDescending { it.str("createdAt") }
                ) else records
            }
        }.awaitAll().forEach { (kind, records) -> result[kind] = records }

        directoryRequest.await()?.let { result.putAll(it) } ?: run {
            warnings += mapOf("kind" to "profiles", "message" to "Couldn’t refresh shared profiles. Personal is still available.")
        }

        val state = planning.await()
        @Suppress("UNCHECKED_CAST")
        val plan = state?.get("plan") as? Rec
        val revision = (plan?.get("revision") as? Number)?.toLong() ?: 0L
        val info = mutableMapOf<String, Any?>(
            "available" to (state?.get("available") == true),
            "adopted" to (state?.get("adopted") == true),
            "revision" to revision
        )
        if (plan == null && (personal || "finvision" in grants)) {
            val message = "Couldn’t refresh FinVision. Please try again."
            warnings += mapOf("kind" to "planningState", "message" to message)
            info["error"] = message
        }
        result["planningState"] = listOf(info)
        for (key in planFields.keys) result[key] = plan?.entriesFor(key).orEmpty()
        result["warnings"] = warnings
        check(owner.uid == user.uid) { "Your account changed. Refresh your data." }
        personalLedger = ledger
        revisions[owner.uid to profileId] = revision
        result
    }

    private suspend fun planWrite(owner: FirebaseUser, profileId: String, kind: String, id: String,
                                  body: Rec? = null, requestId: String? = null) {
        val revision = revisions[owner.uid to profileId] ?: 0L
        check(revision > 0) { "Open FinVision and start or refresh your plan first." }
        val method = when {
            body == null -> "DELETE"
            id.isEmpty() -> "POST"
            else -> "PATCH"
        }
        val path = prefix(profileId) + "/finvision/$kind" + if (id.isEmpty()) "" else "/${encodedId(id)}"
        val fields = body?.filterKeys { it in planFields.getValue(kind) }?.toMutableMap()
        if (fields != null && method == "POST") {
            fields["id"] = requestKey(requireNotNull(requestId))
            if (kind == "goals") fields.putIfAbsent("allocations", emptyList<Rec>())
            else listOf("endMonth", "goalId", "assetKey").forEach { fields.putIfAbsent(it, null) }
        }
        session(owner).json(method, path, fields, revision = revision)
        // No automatic retries with an unseen new revision. A refresh must precede the next mutation.
        revisions.remove(owner.uid to profileId, revision)
    }

    suspend fun save(profileId: String, kind: String, row: Rec, requestId: String) = withContext(Dispatchers.IO) {
        checkProfile(profileId)
        val owner = user
        val id = row.str("id")
        if (kind in planFields) return@withContext planWrite(owner, profileId, kind, id, row, requestId)
        val fields = recordFields(kind, row)
        val file = if (kind == "expenses") (row["_receipt"] as? File)?.let(::DataReceipt) else null
        if (profileId.isEmpty()) {
            ledger(owner).save(kind, row, fields, requestId, file)
        } else {
            val body = fields.toMutableMap()
            if (file != null) body["receipt"] = file.payload()
            else if (kind == "expenses" && row["_removeReceipt"] == true) body["receipt"] = null
            val creating = id.isEmpty() || kind == "apps"
            val route = prefix(profileId) + "/" + financeKinds.getValue(kind).endpoint +
                if (creating) "" else "/${encodedId(id)}"
            session(owner).json(if (creating) "POST" else "PATCH", route, body, if (creating) requestId else null)
        }
        Unit
    }

    private suspend fun smsSession(destination: SmsCloudDestination): DataTransport {
        val owner = user
        check(owner.uid == destination.uid) { "Open the account selected for SMS imports." }
        return session(owner)
    }

    internal suspend fun smsDevice(destination: SmsCloudDestination, installationId: String, action: String): String =
        smsSession(destination).json("POST", "/android/sms-import/device", mapOf(
            "profileId" to destination.profileId, "installationId" to installationId, "action" to action
        )).str("state")

    internal suspend fun importSmsExpense(
        destination: SmsCloudDestination, installationId: String, fields: Rec, fingerprint: String
    ) {
        smsSession(destination).json("POST", "/android/sms-import/expenses", mapOf(
            "profileId" to destination.profileId, "installationId" to installationId,
            "fingerprint" to fingerprint, "expense" to recordFields("expenses", fields)
        ))
    }

    internal suspend fun importSmsHistory(
        destination: SmsCloudDestination, installationId: String, entries: List<SmsHistoryEntry>
    ): List<SmsHistoryResult> {
        val response = smsSession(destination).json("POST", "/android/sms-import/history", mapOf(
            "profileId" to destination.profileId, "installationId" to installationId,
            "expenses" to entries.map { entry -> mapOf(
                "fingerprint" to entry.parsed.fingerprint, "expense" to recordFields("expenses", entry.parsed.fields)
            ) }
        )).profileItems("results")
        check(response.map { it.str("id") } == entries.map { it.expenseId }) { "FinBuddy couldn’t confirm the SMS import." }
        return response.map { row ->
            SmsHistoryResult.entries.firstOrNull { it.apiValue == row.str("status") }
                ?: error("FinBuddy returned an unknown SMS import result.")
        }
    }

    internal suspend fun refreshExpenses(destination: SmsCloudDestination): List<Rec> {
        val owner = user
        check(owner.uid == destination.uid) { "Open the account selected for SMS imports." }
        return destination.profileId?.let { readShared(session(owner), it, "expenses") } ?: ledger(owner).list("expenses")
    }

    suspend fun delete(profileId: String, kind: String, id: String) {
        checkProfile(profileId)
        val owner = user
        checkedId(id)
        require(kind !in setOf("apps", "payments")) { "This record cannot be deleted directly." }
        when {
            kind in planFields -> planWrite(owner, profileId, kind, id)
            profileId.isEmpty() -> ledger(owner).delete(kind, id)
            else -> session(owner).json("DELETE", prefix(profileId) + "/" + financeKinds.getValue(kind).endpoint + "/" + encodedId(id))
        }
    }

    suspend fun pay(profileId: String, bill: Rec, dueDate: String, paidOn: String, expenseId: String?, requestId: String) {
        checkProfile(profileId)
        val owner = user
        val billId = checkedId(bill.str("id"))
        verifyOccurrence(bill, validDay(dueDate))
        val input = if (expenseId != null) mapOf("expenseId" to checkedId(expenseId)) else {
            require(validDay(paidOn) <= indiaToday()) { "Choose a payment date up to today." }
            mapOf("amountPaise" to checkedPaise(bill["amountPaise"]), "date" to paidOn)
        }
        if (profileId.isEmpty()) ledger(owner).pay(billId, dueDate, input)
        else session(owner).json(
            "POST", prefix(profileId) + "/bills/${encodedId(billId)}/payments",
            input + ("dueDate" to dueDate), requestId
        )
    }

    suspend fun receipt(profileId: String, row: Rec): ByteArray {
        checkProfile(profileId)
        val owner = user
        val id = checkedId(row.str("id"))
        return if (profileId.isEmpty()) ledger(owner).receipt(id)
        else session(owner).binary(prefix(profileId) + "/expenses/${encodedId(id)}/receipt")
    }
}

