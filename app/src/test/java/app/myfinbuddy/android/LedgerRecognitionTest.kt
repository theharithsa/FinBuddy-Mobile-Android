package app.myfinbuddy.android

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LedgerRecognitionTest {
    private fun hints(text: String) = readBillHints(text.trimIndent(), listOf("Cash", "Google Pay", "PhonePe"))

    @Test fun paidAmountWinsAfterCoupon() {
        val scan = hints("""
            Fresh Grocer
            13 Dec 2026
            Grand total ₹1,280
            Coupon applied ₹30
            Amount paid ₹1,250
            Paid via Google Pay
        """)
        assertEquals("1250", scan.amount)
        assertEquals("Fresh Grocer", scan.merchant)
        assertEquals(LocalDate.of(2026, 12, 13), scan.date)
        assertEquals("Shopping", scan.category)
        assertEquals("Google Pay", scan.method)
    }

    @Test fun inrPrecisionAndGrouping() {
        assertEquals("123456.79", hints("Total payable\nINR 1,23,456.79").amount)
        assertEquals("0.01", hints("Net amount: Rs. 0.01").amount)
        assertEquals("2200", hints("Grand total ₹2,200.00\nTotal 14").amount)
        assertEquals("45.5", hints("Total\n₹45.50").amount)
    }

    @Test fun ambiguousMissingAndUnsettledAmountsStayBlank() {
        for (example in listOf(
            "Total 99\nTotal 199", "Paid 450\nPaid 275", "Grand total ₹599\nCoupon 150",
            "Subtotal 599", "Amount USD 46.00\nTotal 46", "Total €30", "Total 12.343",
            "Total ₹0", "Total -230", "Order no. 123456789", "Total 1,2,111", "Paid 1000000001"
        )) assertNull(example, hints(example).amount)
    }

    @Test fun datesFavorPaymentAndSkipUnusableOrAmbiguousDates() {
        assertEquals(LocalDate.of(2026, 10, 15), hints(
            "Invoice date 14/10/2026\nPaid on 15-10-26\nDue 17-10-26").date)
        assertEquals(LocalDate.of(2024, 2, 29), hints("Transaction 2024-02-29").date)
        assertNull(hints("Invoice 29/02/2025").date)
        assertNull(hints("Expiry 04/09/2028").date)
        assertNull(hints("03/04/2026\n04/05/2026").date)
    }

    @Test fun avoidFalseMerchantMatches() {
        assertNull(hints("Tax invoice\nTotal 43\nPaid via Cash").merchant)
        assertEquals("Google Pay", hints("Paid via GPay").method)
        assertEquals("Healthcare", hints("Lakeside Medical Clinic").category)
    }

    @Test fun exactPaiseWithEditableRupeeInput() {
        assertEquals("12.01", ledgerInput(1201))
        assertEquals("12", ledgerInput(1200))
        assertEquals("0.05", ledgerInput(5))
        for (paise in listOf(1L, 19L, 51L, 999L, 1201L, 99999999999L)) {
            assertEquals(paise, parsePaise(ledgerInput(paise)))
            val row: Rec = mapOf("amount" to paise / 100.0)
            assertEquals(paise, row.expensePaise)
        }
    }
}
