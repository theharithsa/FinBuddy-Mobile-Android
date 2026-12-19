package app.myfinbuddy.android

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SmsRecognitionTest {
    private val sent = Instant.parse("2026-12-15T10:30:20Z").toEpochMilli()
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun parse(body: String, sender: String = "VM-HDFCBK-S", at: Long = sent) =
        parseTransactionSms(TransactionSms(sender, body, at), zone, sent + 180_000)

    @Test fun debitUsesTransactionAmountRatherThanBalanceOrAccountDigits() {
        val parsed = requireNotNull(parse(
            "A/c XX4712 debited by INR 1,23,456.78 on 14-Dec-26 to FRESH MARKET. Avl Bal INR 662.90."
        ))
        assertEquals(12_345_678L, parsed.fields.cost())
        assertEquals("FRESH MARKET", parsed.fields.str("description"))
        assertEquals("2026-12-14", parsed.fields.str("date"))
        assertEquals("Other", parsed.fields.str("category"))
        assertEquals("Bank payment", parsed.fields.str("app"))
    }

    @Test fun cardChargeAndUpiPaymentChooseDifferentCategories() {
        val card = requireNotNull(parse(
            "Rs. 499.00 spent on SBI Credit Card XX0028 at NETFLIX on 15/12/26. Available limit Rs. 9029.50.",
            "VK-SBICRD"
        ))
        assertEquals("Entertainment", card.fields.str("category"))
        assertEquals("Credit card", card.fields.str("app"))
        assertEquals("NETFLIX", card.fields.str("description"))
        val upi = requireNotNull(parse(
            "Paid ₹185.90 to SWIGGY on 15-12-26 via UPI. UPI Ref no. 643210912345."
        ))
        assertEquals(18_590L, upi.fields.cost())
        assertEquals("Food & Dining", upi.fields.str("category"))
        assertEquals("UPI", upi.fields.str("app"))
    }

    @Test fun otpDeclineCreditRefundRequestAndForeignSpendDoNotCreateExpenses() {
        listOf(
            "OTP 394129 to approve a transaction of INR 249.00. Your card will be charged on approval.",
            "Rs. 840.00 charged to your card: transaction declined.",
            "Your account credited with INR 1500.00. The sender was debited by INR 1500.00.",
            "Refund of INR 500.00 processed for the amount charged at AMAZON.",
            "UPI collect request: Rs 400.00 to be debited once approved.",
            "Rs 500.00 will be debited tomorrow for your upcoming plan.",
            "Rs 350.30 paid to Uber via UPI. Payment status pending.",
            "USD 25.00 spent, your card limit is INR 50,000.00.",
            "Rs 10000.00 debited from your account for ATM withdrawal.",
            "Paid Rs 1250.00 for your credit card bill payment.",
            "Balance INR 47543.59. Your account ending 0100 is active.",
            "A/c debited Rs 12,34.56 on 15-12-26.",
            "Paid Rs 520 and an extra amount debited INR 224."
        ).forEach { body -> assertNull(body, parse(body)) }
        assertNull(parse("Paid Rs 20 at Grocery via UPI.", sender = "+918001234567"))
        assertNull(parse("Paid Rs 20 at Grocery via UPI.", sender = "VK-RANDOM"))
        assertNull(parse("Paid Rs 20 at Grocery via UPI.", sender = "VM-HDFCBK-P"))
    }

    @Test fun upiReferenceDeduplicatesDifferentAlertsButSeparatePurchasesSurvive() {
        val bank = requireNotNull(parse("INR 300.00 debited from A/c XX1234 to UBER via UPI. Ref 643210912345."))
        val app = requireNotNull(parse(
            "Rs.300 paid to UBER via UPI. UPI Ref no 643210912345.", "JD-PHONPE-T", sent + 60_000
        ))
        val separate = requireNotNull(parse(
            "Rs.300 paid to UBER via UPI. UPI Ref no 643210912346.", "JD-PHONPE-T", sent + 60_000
        ))
        assertEquals("Transportation", bank.fields.str("category"))
        assertEquals(bank.fingerprint, app.fingerprint)
        assertNotEquals(bank.fingerprint, separate.fingerprint)
        val noRef = "Rs.25.00 spent on your HDFC Debit Card at DMART. Avl Bal INR 800."
        assertNotNull(parse(noRef))
        assertEquals(parse(noRef)?.fingerprint, parse(noRef)?.fingerprint)
        assertNotEquals(parse(noRef)?.fingerprint, parse(noRef, at = sent + 60_000)?.fingerprint)
    }

    @Test fun originalMessageAndPaymentIdentifiersNeverEnterExpenseFields() {
        val raw = "Rs.925.28 paid to kishore@upi via UPI from A/c 6512345. UPI Ref no. 729211654321."
        val parsed = requireNotNull(parse(raw))
        assertEquals("UPI expense", parsed.fields.str("description"))
        assertEquals("2026-12-15", parsed.fields.str("date"))
        assertEquals(setOf("amount", "description", "category", "date", "app", "peopleIds"), parsed.fields.keys)
    }
}
