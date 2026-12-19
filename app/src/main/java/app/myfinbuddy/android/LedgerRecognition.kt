package app.myfinbuddy.android

import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import java.util.Locale

/** OCR output stays in memory. Each suggestion is optional and requires a save gesture. */
internal data class BillHints(
    val amount: String? = null,
    val date: LocalDate? = null,
    val merchant: String? = null,
    val category: String? = null,
    val method: String? = null,
    val multiplePages: Boolean = false,
)

private val dayToken = Regex("""(?i)\b(?:(20\d\d)[-/\.](\d{1,2})[-/\.](\d{1,2})|(\d{1,2})(?:st|nd|rd|th)?[\s/.,-]+(\d{1,2}|[a-z]{3,9})[\s/.,-]+(20\d\d|\d\d))\b""")
private val priceToken = Regex("""(?i)^[\s*:=|.·]*(?:(?:₹|INR|Rs\.?|rupees?)\s*)?(\d{1,10}|\d{1,3}(?:,\d{2})*,\d{3}|\d{1,3}(?:,\d{3})+)(\.\d{1,2})?\s*(?:/-)?\s*$""")
private val amountLabels = listOf(
    Regex("""(?i)^(?:(?:(?:total|final|net)\s+)?(?:amount|amt\.?)\s+(?:actually\s+)?(?:paid|charged|debited)|(?:total|you|actually)\s+paid|paid(?:\s+amount)?)\b"""),
    Regex("""(?i)^(?:(?:grand|net|final|rounded|invoice|bill|order)\s*total(?:\s+amount)?|(?:total|net|final|bill|balance|amount|amt)\s+(?:amount\s+)?(?:due|payable)|(?:bill|invoice|net|final|payable)\s+amount|total\s+bill(?:\s+amount)?|(?:amount\s+)?to\s+pay)\b"""),
    Regex("""(?i)^(?:total(?:\s+amount)?|payable)\b"""),
)
private val keywords = linkedMapOf(
    "Entertainment" to Regex("""\b(cinema|theatre|movie|netflix|spotify|hotstar|amazon prime|bookmyshow|youtube premium)\b"""),
    "Travel" to Regex("""\b(hotel|airline|airfare|flight|lodge|indigo airlines|air india|makemytrip|goibibo|airbnb|irctc)\b"""),
    "Healthcare" to Regex("""\b(pharmacy|chemist|medicines|medical|clinic|hospital|diagnostics|pharmeasy|1mg|practo|apollo pharmacy)\b"""),
    "Bills & Utilities" to Regex("""\b(electricity|internet|broadband|water bill|utilities|recharge|airtel|bescom|jio fiber|house rent|lpg)\b"""),
    "Education" to Regex("""\b(school|tuition|college|education|course|unacademy|vedantu|udemy)\b"""),
    "Shopping" to Regex("""\b(grocery|groceries|mart|grocer|supermarket|vegetables|kirana|amazon|flipkart|blinkit|instamart|big basket|bigbasket|zepto|dmart|myntra|meesho|nykaa|jiomart)\b"""),
    "Food & Dining" to Regex("""\b(dining|coffee|tea|restaurant|pizza|chai|dosa|breakfast|caf[eé]|swiggy|zomato|biryani|bakery|uber eats|ubereats|domino'?s)\b"""),
    "Transportation" to Regex("""\b(bus|petrol|fuel|diesel|taxi|cab|uber|ola|metro|parking|toll|rapido|fastag|redbus)\b"""),
)

internal fun suggestExpenseCategory(text: String): String? {
    val normalized = text.lowercase(Locale.ROOT)
    return keywords.entries.firstOrNull { it.value.containsMatchIn(normalized) }?.key
}

internal fun dateHint(lines: List<String>): LocalDate? {
    val dates = sortedMapOf<Int, MutableSet<LocalDate>>()
    for (line in lines) {
        val text = line.lowercase(Locale.ROOT)
        if (Regex("""\b(due|expiry|delivery|offer|coupon|period|valid|best before)\b""").containsMatchIn(text)) continue
        val priority = when {
            Regex("""\b(paid|payment|txn|transaction)\b""").containsMatchIn(text) -> 0
            Regex("""\b(order|purchase|invoice|bill|receipt)\b""").containsMatchIn(text) -> 1
            else -> 2
        }
        for (token in dayToken.findAll(text)) {
            val (y, m, d, day, month, year) = token.destructured
            val value = runCatching {
                if (y.isNotEmpty()) LocalDate.of(y.toInt(), m.toInt(), d.toInt())
                else {
                    val number = month.toIntOrNull() ?: Month.values().first {
                        it.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).equals(month.take(3), true)
                    }.value
                    LocalDate.of(if (year.length == 2) 2000 + year.toInt() else year.toInt(), number, day.toInt())
                }
            }.getOrNull() ?: continue
            dates.getOrPut(priority) { mutableSetOf() }.add(value)
        }
    }
    return dates.values.firstOrNull()?.singleOrNull()
}

private fun totalHint(lines: List<String>): String? {
    val candidates = sortedMapOf<Int, MutableSet<String>>()
    var unsettled = false
    val foreign = lines.any { Regex("""(?i)\b(USD|EUR|GBP|AED|CAD|AUD|JPY|CNY|SGD)\b|[$€£¥]\s*\d""").containsMatchIn(it) }
    for ((index, raw) in lines.withIndex()) {
        val line = raw.trimStart(' ', '|', '*', '•')
        if (Regex("""(?i)^(discount|coupon|promo|wallet credit|gift card)\b""").containsMatchIn(line)) unsettled = true
        if (Regex("""(?i)^paid\s+(to|on|via|using|with|by|through)\b""").containsMatchIn(line)) continue
        val rank = amountLabels.indexOfFirst { it.containsMatchIn(line) }
        if (rank == -1) continue
        var tail = line.replaceFirst(amountLabels[rank], "").trim()
        if (tail.none { it.isDigit() }) tail += " " + lines.getOrNull(index + 1).orEmpty()
        if (foreign && !Regex("""(?i)₹|\b(inr|rs|rupees?)\b""").containsMatchIn(tail)) continue
        val match = priceToken.matchEntire(tail) ?: continue
        val value = (match.groupValues[1].replace(",", "") + match.groupValues[2]).toBigDecimalOrNull() ?: continue
        if (value.signum() <= 0 || value > 1_000_000_000.toBigDecimal()) continue
        candidates.getOrPut(rank) { mutableSetOf() }.add(value.stripTrailingZeros().toPlainString())
        unsettled = false
    }
    return if (unsettled) null else candidates.values.firstOrNull()?.singleOrNull()
}

internal fun readBillHints(text: String, methods: List<String>): BillHints {
    val lines = text.take(35000).lineSequence().map(String::trim).filter(String::isNotBlank).toList()
    val merchant = lines.take(7).firstOrNull {
        it.length in 3..64 && it.count(Char::isLetter) >= 3 &&
            !Regex("""(?i)[@:/=₹]|\d{3,}|\b(invoice|tax|receipt|order|address|gstin|phone|customer|total|payment|paid|bill|amount|date|welcome|transaction|upi|thank)\b""").containsMatchIn(it)
    }
    val normalized = lines.take(65).joinToString(" ").lowercase(Locale.ROOT)
    val method = methods.filter { it != "Other" && it.isNotBlank() }.sortedByDescending(String::length).firstOrNull {
        Regex("""(?i)\b${Regex.escape(it)}\b""").containsMatchIn(normalized)
    } ?: if (Regex("""\bgpay\b""").containsMatchIn(normalized)) "Google Pay" else null
    return BillHints(totalHint(lines), dateHint(lines), merchant, suggestExpenseCategory(normalized), method)
}
