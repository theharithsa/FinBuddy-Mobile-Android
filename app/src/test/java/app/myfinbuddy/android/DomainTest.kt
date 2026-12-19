package app.myfinbuddy.android

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Test
import org.junit.Assert.*

class DomainTest {
    private val today = LocalDate.of(2026,12,13)
    private val month = YearMonth.from(today)
    private val data = sampleData(today)
    @Test fun paiseAndIndianGrouping() {
        assertEquals("₹1,23,456.78", money(12345678L))
        assertEquals("−₹10,00,000", money(-100000000L))
        assertEquals("₹0.01", money(1))
        assertEquals(25L, parsePaise(".25"))
        for (bad in listOf("-1","9.999","1e3","-0","1.2.3","99999999999999999")) assertNull(parsePaise(bad))
    }
    @Test fun monthEndAndOverdueCarryForward() {
        val b = mapOf("id" to "rent","dueDate" to "2028-01-31","repeat" to "monthly")
        val f = YearMonth.of(2028,2)
        assertEquals(listOf("2028-01-31","2028-02-29"), occurrencesFor(listOf(b),emptyList(),emptyList(),f,f.atEndOfMonth()).map{it.dueDate})
        assertTrue(occurrencesFor(listOf(b),emptyList(),emptyList(),month,today).isEmpty())
    }
    private fun balance(rows:Books):Long {
        val payments = occurrencesFor(rows.getValue("bills"),rows.getValue("payments"),rows.getValue("expenses"),month,today)
        return rows.getValue("income").filter{it.str("date").startsWith("2026-12")}.sumOf{it.long("amountPaise")} -
            rows.getValue("expenses").filter{it.str("date").startsWith("2026-12")}.sumOf{it.cost()} -
            payments.filter{it.expense==null}.sumOf{it.bill.long("amountPaise")}
    }
    @Test fun paymentIsAtomicAndIdempotent(){
        val bill = data.getValue("bills")[1]
        val first=data.recordPayment(bill,bill.str("dueDate"),today.toString(),null)
        val second=first.recordPayment(bill,bill.str("dueDate"),today.toString(),null)
        assertEquals(4556000L,balance(data))
        assertEquals(4556000L,balance(second))
        assertEquals(first,second)
        assertEquals(data.getValue("expenses").size+1,second.getValue("expenses").size)
    }
    @Test fun linkAddsNoExpense(){
        val b = data.getValue("bills")[1]
        val linked = data.recordPayment(b,b.str("dueDate"),today.toString(),"fuel")
        assertEquals(data.getValue("expenses").size,linked.getValue("expenses").size)
        assertThrows(IllegalArgumentException::class.java) { linked.recordPayment(data.getValue("bills")[2],"2026-12-26",today.toString(),"fuel") }
    }
}
