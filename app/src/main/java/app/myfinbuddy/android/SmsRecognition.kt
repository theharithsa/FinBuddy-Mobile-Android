package app.myfinbuddy.android

import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

internal data class TransactionSms(val sender: String, val body: String, val sentAt: Long)
internal data class ParsedSmsExpense(val fingerprint: String, val fields: Rec)

// Only known bank, card and payment-service headers in Indian SMS format are eligible.
private val financialHeaders = setOf(
    "HDFCBK", "HDFCBN", "HDFCCC", "ICICIB", "ICICIT", "ICICCC", "SBIINB", "SBIBNK", "SBIUPI", "SBICRD",
    "AXISBK", "AXISUP", "AXISCC", "KOTAKB", "KOTAKM", "KOTAKI", "IDFCFB", "IDFCBK", "YESBNK", "YESUPI",
    "PNBSMS", "PNBUPI", "BOBTXN", "BOBUPI", "CANBNK", "UNIONB", "INDBNK", "INDUSB", "INDUSI", "FEDBNK",
    "AUBANK", "JKBANK", "KVBANK", "UCOBNK", "IOBCHN", "AMEXIN", "AMEXRV", "SCBANK", "CITIBK", "RBLBNK",
    "HSBCIN", "DBSBAN", "PAYTMB", "PAYTMS", "PHONPE", "GPAYIN", "GPAYUP", "CREDCL"
)
private val addressPattern = Regex("""(?:[A-Z]{2}-)?([A-Z0-9]{5,10})(?:-[ST])?""")
private val spaces = Regex("""[\s\p{Z}]+""")
private val footer = Regex(
    """(?i)\b(?:avl\.?\s*(?:bal(?:ance)?|lmt|limit)|avail(?:able)?\.?\s*(?:bal(?:ance)?|lmt|limit)|(?:current|clear)\s+balance|if\s+(?:this\s+was\s+)?not\s+you|not\s+(?:you|done by you)\s*\?|to\s+(?:block|report|dispute)\b)"""
)
private val otp = Regex("""(?i)\b(?:OTP|one[ -]time (?:password|code|pin)|verification code|authentication code|enter (?:your )?(?:UPI|MPIN|PIN))\b""")
private val nonPurchase = Regex(
    """(?i)\b(?:declined|failed|unsuccessful|rejected|cancelled|canceled|revers(?:al|ed)|refunded?|cashback|pending|scheduled|upcoming|requested|payment request|pay now|please pay|amount due|bill due|will be (?:debited|charged|deducted)|to be (?:debited|charged|deducted)|did not (?:go through|complete)|cash withdrawal|atm withdrawal|transfer to (?:your own|self)|credit card (?:bill\s+)?payment)\b"""
)
private val incoming = Regex("""(?i)\b(?:credited|received (?:in|from)|payment received|paid to you)\b""")
private val foreignCurrency = Regex("""(?i)\b(?:USD|EUR|GBP|AED|CAD|AUD|JPY|CNY|SGD)\s*\d|[$€£¥]\s*\d""")
private const val currency = """(?:₹|\bINR\b|\bRs\.?|\brupees?\b)"""
private const val digits = """(?:\d{1,3}(?:,\d{2})+,\d{3}|\d{1,3}(?:,\d{3})+|\d{1,10})(?:\.\d{1,2})?(?!\d|[.,]\d)"""
private const val moneyToken = """(?:$currency\s*(?<prefix>$digits)|\b(?<suffix>$digits)\s*(?:INR\b|rupees?\b))"""
private const val outgoing = """(?:debited|spent|paid|charged|deducted|sent|transferred|used)"""
private val outgoingAmounts = listOf(
    Regex("""(?i)\b$outgoing\b\s*(?:(?:successfully|by|for|with|of|amount|amt\.?|a sum of)\s+)*[:=\-]?\s*$moneyToken"""),
    Regex("""(?i)$moneyToken\s*(?:(?:has been|was|is|successfully)\s+)*$outgoing\b"""),
    Regex("""(?i)\b(?:purchase|payment|transaction|txn)\s+(?:(?:to|at)\s+[^.;]{2,55}?\s+)?(?:of|for)\s+$moneyToken(?=[^.]{0,110}\b(?:successful|completed|approved)\b)""")
)
private val merchantPhrase = Regex(
    """(?i)\b(?:to|at|towards)\s+(.{2,88}?)(?=\s+(?:on\s+\d|at\s+\d|via\b|using\b|from\b|ref\b|txn\b|upi\s+ref\b|rrn\b|on\s+your\b)|[.;]|$)"""
)
private val unsafeMerchant = Regex(
    """(?i)[@:<>/]|\d{3,}|^\d|\b(?:card|wallet|account|a/c|bank|VPA|mobi?le|https?|xx\d*|debited|credited|your|rupees?|INR)\b"""
)
private val upi = Regex("""(?i)\b(?:UPI|VPA|BHIM)\b""")
private val reference = Regex("""(?i)\b(?:UPI\s*(?:ref(?:erence)?\.?\s*(?:no\.?|number|id)?|txn\s*id|transaction\s*id)|ref(?:erence)?\.?\s*(?:no\.?|number|id)?|RRN)\s*[:#.=\-()]*\s*(\d{12})(?!\d)""")

private fun String.bankHeader(): String? =
    addressPattern.matchEntire(trim().uppercase(Locale.ROOT))?.groupValues?.get(1)?.takeIf(financialHeaders::contains)

internal fun isFinancialSmsSender(address: String) = address.bankHeader() != null

internal fun parseTransactionSms(
    sms: TransactionSms, zone: ZoneId, now: Long = System.currentTimeMillis()
): ParsedSmsExpense? {
    val header = sms.sender.bankHeader() ?: return null
    if (sms.body.isBlank() || sms.body.length > 4096 || sms.sentAt <= 0 || sms.sentAt > now + 600_000) return null
    if (otp.containsMatchIn(sms.body)) return null
    val normalized = sms.body.trim().replace(spaces, " ")
    val transaction = footer.find(normalized)?.let { normalized.substring(0, it.range.first) } ?: normalized
    if (nonPurchase.containsMatchIn(transaction) || foreignCurrency.containsMatchIn(transaction)) return null

    val matches = outgoingAmounts.flatMap { pattern -> pattern.findAll(transaction).toList() }.sortedBy { it.range.first }
    val match = matches.firstOrNull() ?: return null
    if (incoming.find(transaction)?.range?.first?.let { it < match.range.first } == true) return null
    val amount = matches.mapNotNull { candidate ->
        val raw = candidate.groups["prefix"]?.value ?: candidate.groups["suffix"]?.value
        raw?.replace(",", "")?.let(::parsePaise)
    }.distinct().singleOrNull()?.takeIf { it in 1L..100_000_000_000L } ?: return null

    val merchant = merchantPhrase.findAll(transaction.substring(match.range.last + 1))
        .map { it.groupValues[1].trim().trimEnd(',', '-', ')') }
        .firstOrNull { it.count(Char::isLetter) >= 2 && !unsafeMerchant.containsMatchIn(it) }
    val isUpi = upi.containsMatchIn(transaction) || upi.containsMatchIn(normalized) && reference.containsMatchIn(normalized)
    val method = when {
        Regex("""(?i)\b(?:google pay|gpay)\b""").containsMatchIn(transaction) -> "Google Pay"
        Regex("""(?i)\bphonepe\b""").containsMatchIn(transaction) -> "PhonePe"
        Regex("""(?i)\bpaytm\b""").containsMatchIn(transaction) -> "Paytm"
        isUpi -> "UPI"
        Regex("""(?i)\bcredit card\b""").containsMatchIn(transaction) -> "Credit card"
        Regex("""(?i)\bdebit card\b""").containsMatchIn(transaction) -> "Debit card"
        Regex("""(?i)\bcard\b""").containsMatchIn(transaction) -> "Card"
        else -> "Bank payment"
    }
    val receivedDay = Instant.ofEpochMilli(minOf(sms.sentAt, now)).atZone(zone).toLocalDate()
    val paidOn = dateHint(listOf(transaction))
        ?.takeIf { it in receivedDay.minusDays(7)..receivedDay } ?: receivedDay
    val ref = if (isUpi) reference.findAll(normalized).map { it.groupValues[1] }.distinct().singleOrNull() else null
    val evidence = if (ref != null) "upi\n$ref\n$amount" else "sms\n$header\n${sms.sentAt}\n$normalized"
    val fingerprint = MessageDigest.getInstance("SHA-256").digest(evidence.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
    return ParsedSmsExpense(fingerprint, mapOf(
        "amount" to amount / 100.0,
        "description" to (merchant ?: "$method expense"),
        "category" to (suggestExpenseCategory(merchant ?: transaction) ?: suggestExpenseCategory(transaction) ?: "Other"),
        "date" to paidOn.toString(),
        "app" to method,
        "peopleIds" to emptyList<String>()
    ))
}
