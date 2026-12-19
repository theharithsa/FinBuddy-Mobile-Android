package app.myfinbuddy.android

import android.content.Context
import android.provider.Telephony
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

internal data class SmsHistoryEntry(val inboxId: Long, val message: TransactionSms, val parsed: ParsedSmsExpense) {
    val expenseId get() = smsExpenseId(parsed.fingerprint)
    val amount get() = parsed.fields.cost()
}

internal enum class SmsHistoryResult(val apiValue: String, val message: String) {
    ADDED("added", "Imported"),
    SAME_AMOUNT("same_amount", "Skipped · An expense with this amount already exists"),
    ALREADY_IMPORTED("already_imported", "Skipped · This SMS was already imported"),
    REMOVED("removed", "Skipped · This SMS expense was previously removed")
}

internal enum class SmsHistoryRange(val label: String, private val days: Long?) {
    MONTH("Last 30 days", 30),
    QUARTER("Last 90 days", 90),
    ALL("All messages", null);

    fun since(zone: ZoneId): Long? = days?.let {
        LocalDate.now(zone).minusDays(it - 1).atStartOfDay(zone).toInstant().toEpochMilli()
    }
}

internal const val smsHistoryBatchSize = 20

internal suspend fun readSmsHistory(context: Context, range: SmsHistoryRange): List<SmsHistoryEntry> =
    withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val minimum = range.since(zone)
        val now = System.currentTimeMillis()
        val columns = arrayOf(Telephony.Sms._ID, Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE)
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI, columns,
            minimum?.let { "${Telephony.Sms.DATE} >= ?" },
            minimum?.let { arrayOf(it.toString()) },
            "${Telephony.Sms.DATE} DESC, ${Telephony.Sms._ID} DESC"
        ) ?: error("Android couldn’t open the SMS inbox.")
        cursor.use {
            val id = it.getColumnIndexOrThrow(Telephony.Sms._ID)
            val sender = it.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val body = it.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val date = it.getColumnIndexOrThrow(Telephony.Sms.DATE)
            buildList {
                while (it.moveToNext()) {
                    ensureActive()
                    val address = it.getString(sender) ?: continue
                    if (!isFinancialSmsSender(address)) continue
                    val text = it.getString(body) ?: continue
                    val sms = TransactionSms(address, text, it.getLong(date))
                    val parsed = parseTransactionSms(sms, zone, now) ?: continue
                    add(SmsHistoryEntry(it.getLong(id), sms, parsed))
                }
            }
        }
    }
