package app.myfinbuddy.android

import java.math.BigDecimal
import java.net.URLEncoder
import java.text.Normalizer
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Locale

/** Mirrors api/src/contracts.ts. Never write UI flags, membership, or server metadata from an editor. */
internal data class DataKind(
    val collection: String,
    val endpoint: String,
    val grants: Set<String>,
    val writable: Set<String>
)

internal val financeKinds = mapOf(
    "expenses" to DataKind("expenses", "expenses", setOf("expenses"),
        setOf("amount", "category", "description", "date", "peopleIds", "app")),
    "income" to DataKind("householdIncome", "income", setOf("income"), setOf("name", "amountPaise", "date")),
    "bills" to DataKind("householdBills", "bills", setOf("bills"), setOf("name", "amountPaise", "dueDate", "repeat")),
    "holdings" to DataKind("householdHoldings", "holdings", setOf("savings"), setOf("name", "amountPaise", "kind", "asOf")),
    "payments" to DataKind("householdBillPayments", "bill-payments", setOf("bills", "expenses"), emptySet()),
    "categories" to DataKind("customCategories", "categories", setOf("expenses"), setOf("name", "color", "icon")),
    "people" to DataKind("customPeople", "people", setOf("expenses"), setOf("name", "color", "icon", "relationship")),
    "apps" to DataKind("expenseApps", "expense-apps", setOf("expenses"), setOf("name")),
    "templates" to DataKind("templates", "bill-templates", setOf("expenses"),
        setOf("name", "amount", "category", "description", "frequency", "isDefault")),
    "budgets" to DataKind("budgets", "budgets", setOf("budgets"), setOf("category", "limit")),
    "budgetTemplates" to DataKind("budgetTemplates", "budget-templates", setOf("budgets"),
        setOf("name", "description", "budgets", "incomeLevel", "tags"))
)

internal val planFields = mapOf(
    "goals" to setOf("name", "targetPaise", "targetMonth", "allocations"),
    "schedules" to setOf("name", "monthlyPaise", "startMonth", "endMonth", "annualRate", "type",
        "includePastInstalments", "balanceThroughMonth", "goalId", "assetKey")
)

internal fun checkedId(id: String): String {
    require(id.length in 1..320 && id !in setOf(".", "..") && '/' !in id &&
        !id.any { it.code < 32 || it.code == 127 } && !(id.startsWith("__") && id.endsWith("__"))) {
        "Invalid record ID."
    }
    return id
}

internal fun requestKey(value: String): String {
    require(Regex("[A-Za-z0-9_.:-]{1,128}").matches(value)) { "Invalid save request." }
    return value
}

internal fun encodedId(value: String): String =
    URLEncoder.encode(checkedId(value), "UTF-8").replace("+", "%20")

// Match encodeURIComponent and NFC normalization used by api/shared/expense-apps.ts.
internal fun paymentApp(value: String): Pair<String, String>? {
    val name = Normalizer.normalize(value, Normalizer.Form.NFC).trim().replace(Regex("[\\s\\p{Z}]+"), " ")
    if (name.isEmpty() || name.lowercase(Locale.ROOT) in standardApps) return null
    require(name.length <= 80 && name.none { it.code < 32 || it.code == 127 }) { "Invalid payment app name." }
    val key = URLEncoder.encode(name.lowercase(Locale.ROOT), "UTF-8").replace("+", "%20")
        .replace("%21", "!").replace("%27", "'").replace("%28", "(").replace("%29", ")").replace("%7E", "~")
    return "app-$key" to name
}

private val standardApps = listOf(
    "Cash", "Other", "Swiggy", "Zomato", "UberEats", "Dunzo", "Amazon", "Flipkart", "Myntra",
    "Nykaa", "BigBasket", "Grofers/Blinkit", "JioMart", "Meesho", "Ola", "Uber", "Rapido", "Metro",
    "IRCTC", "RedBus", "Netflix", "Amazon Prime", "Disney+ Hotstar", "Zee5", "SonyLIV", "YouTube Premium",
    "Spotify", "BookMyShow", "Paytm", "PhonePe", "Google Pay", "CRED", "MobiKwik", "Practo", "1mg",
    "PharmEasy", "BYJU'S", "Unacademy", "Vedantu", "MakeMyTrip", "Cleartrip", "Goibibo", "OYO", "Airbnb"
).map { it.lowercase(Locale.ROOT) }.toSet()

internal fun indiaToday(): LocalDate = LocalDate.now(ZoneId.of("Asia/Kolkata"))

internal fun validDay(iso: String): LocalDate {
    require(iso.length == 10) { "Enter the date as YYYY-MM-DD." }
    return runCatching { LocalDate.parse(iso) }.getOrNull() ?: error("Enter a valid date.")
}

internal fun checkedPaise(value: Any?, allowZero: Boolean = false): Long {
    require(value is Number && value.toDouble() == value.toLong().toDouble() &&
        value.toLong() in (if (allowZero) 0L else 1L)..100_000_000_000L) { "Enter a valid amount." }
    return value.toLong()
}

private fun checkedRupees(value: Any?): Double {
    require(value is Number && value.toDouble().isFinite()) { "Enter a valid amount." }
    val decimal = BigDecimal(value.toString())
    require(decimal.signum() > 0 && decimal <= BigDecimal("1000000000") && decimal.stripTrailingZeros().scale() <= 2) {
        "Enter a positive amount with up to two decimal places."
    }
    return decimal.toDouble()
}

internal fun recordFields(kind: String, row: Rec): Rec {
    val fields = financeKinds.getValue(kind).writable
    require(fields.isNotEmpty()) { "Use Record payment to settle a bill." }
    val body = row.filter { it.key in fields && it.value != null }.toMutableMap()
    if ("amount" in fields) body["amount"] = checkedRupees(row["amount"])
    if ("limit" in fields) body["limit"] = checkedRupees(row["limit"])
    if ("amountPaise" in fields) body["amountPaise"] = checkedPaise(row["amountPaise"], kind == "holdings")
    for (key in listOf("category", "name")) if (key in fields) {
        val label = (body[key] as? String).orEmpty().trim()
        val max = if (kind in setOf("bills", "income", "holdings", "apps")) 80 else 100
        require(label.length in 1..max) { "Enter a $key of up to $max characters." }
        body[key] = label
    }
    if ("description" in fields) {
        val note = (row["description"] as? String).orEmpty().trim()
        require(note.length <= 1000) { "Keep the note under 1,001 characters." }
        body["description"] = note
    }
    when (kind) {
        "expenses" -> {
            validDay(row.str("date"))
            val people = row["peopleIds"] as? List<*> ?: emptyList<Any>()
            require(people.size <= 30) { "Choose up to 30 people." }
            people.forEach { checkedId(it as? String ?: "") }
            require(row.str("app").length <= 80) { "Enter an app name of up to 80 characters." }
        }
        "bills" -> {
            validDay(row.str("dueDate"))
            require(row["repeat"] in setOf("once", "monthly", "yearly")) { "Choose a repeat schedule." }
        }
        "holdings" -> {
            validDay(row.str("asOf"))
            require(row["kind"] in setOf("Savings", "Mutual fund / SIP", "FD / RD", "EPF / PPF / NPS", "Gold", "Shares", "Other")) {
                "Choose a holding type."
            }
        }
        "income" -> require(validDay(row.str("date")) <= indiaToday()) { "Record income once received." }
        "templates" -> require(row["frequency"] in setOf("weekly", "bi-weekly", "monthly", "quarterly", "yearly")) {
            "Choose a template frequency."
        }
        "categories", "people" -> {
            body.putIfAbsent("icon", if (kind == "categories") "Tag" else "User")
            body.putIfAbsent("color", "#6245C6")
        }
    }
    return body
}

/** Revalidate against the latest bill inside the payment transaction, including leap years. */
internal fun verifyOccurrence(bill: Rec, due: LocalDate) {
    val first = validDay(bill.str("dueDate"))
    val month = YearMonth.from(due)
    val repeatMatches = when (bill["repeat"]) {
        "once" -> due == first
        "yearly" -> due.month == first.month
        "monthly" -> true
        else -> false
    }
    require(due >= first && repeatMatches && due.dayOfMonth == minOf(first.dayOfMonth, month.lengthOfMonth())) {
        "The bill’s due date has changed. Refresh the bill before paying."
    }
}

