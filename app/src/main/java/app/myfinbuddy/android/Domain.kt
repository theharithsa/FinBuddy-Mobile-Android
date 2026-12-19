package app.myfinbuddy.android

import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

typealias Rec = Map<String, Any?>
typealias Books = Map<String, List<Rec>>

fun Rec.str(key:String) = this[key] as? String ?: ""
fun Rec.num(key:String) = (this[key] as? Number)?.toDouble() ?: 0.0
fun Rec.long(key:String) = (this[key] as? Number)?.toLong() ?: 0L
fun Rec.flag(key:String) = this[key] == true
fun Rec.cost() = BigDecimal.valueOf(num("amount")).movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).longValueExact()
fun parsePaise(input:String):Long? {
    val text = input.trim()
    if (!Regex("""(?:\d{1,10}(?:\.\d{0,2})?|\.\d{1,2})""").matches(text)) return null
    return text.toBigDecimal().movePointRight(2).longValueExact().takeIf { it in 0..100_000_000_000L }
}
fun money(paise:Long):String {
    val absolute=paise.toString().removePrefix("-").padStart(3,'0')
    val digits=absolute.dropLast(2)
    val suffix=absolute.takeLast(2)
    val prefix=digits.dropLast(3).reversed().chunked(2).joinToString(",").reversed()
    return (if (paise<0) "−₹" else "₹") + (if (prefix.isEmpty()) "" else "$prefix,") +
        digits.takeLast(3) + (if (suffix=="00") "" else ".$suffix")
}
private val dayFormat=DateTimeFormatter.ofPattern("d MMM yyyy",Locale.ENGLISH)
fun formatDate(iso:String)=runCatching { LocalDate.parse(iso.take(10)).format(dayFormat) }.getOrDefault(iso)

data class Occurrence(val bill:Rec,val dueDate:String,val expense:Rec?)
fun occurrencesFor(bills:List<Rec>,payments:List<Rec>,expenses:List<Rec>,month:YearMonth,through:LocalDate):List<Occurrence> {
    val links=payments.associate { it.str("id") to it.str("expenseId") }
    val ledger=expenses.associateBy { it.str("id") }
    val result=mutableListOf<Occurrence>()
    for (bill in bills) {
        val first=runCatching { LocalDate.parse(bill.str("dueDate")) }.getOrNull() ?: continue
        var period=YearMonth.from(first)
        while (period<=month) {
            val date=period.atDay(minOf(first.dayOfMonth,period.lengthOfMonth())).toString()
            val key=bill.str("id")+"_"+period
            val expense=ledger[links[key]]?.takeIf { it.str("date").take(10)<=through.toString() }
            if (period==month || expense==null || expense.str("date").startsWith(month.toString()))
                result+=Occurrence(bill,date,expense)
            period=when(bill.str("repeat")) {
                "monthly"->period.plusMonths(1)
                "yearly"->period.plusYears(1)
                else->break
            }
        }
    }
    return result.sortedWith(compareBy({it.dueDate},{it.bill.str("name")}))
}

internal fun sampleData(today:LocalDate):Books {
    val m=YearMonth.from(today)
    fun past(day:Int)=m.atDay(minOf(day,today.dayOfMonth)).toString()
    fun due(day:Int)=m.atDay(maxOf(minOf(day,m.lengthOfMonth()),today.dayOfMonth)).toString()
    fun bill(id:String,name:String,amount:Int,date:String,repeat:String="monthly")=mapOf(
        "id" to id,"name" to name,"amountPaise" to amount*100L,"dueDate" to date,"repeat" to repeat)
    fun expense(id:String,name:String,category:String,amount:Int,date:String):Rec=mapOf(
        "id" to id,"description" to name,"amount" to amount.toDouble(),"category" to category,"date" to date,"app" to "Cash")
    fun holding(id:String,name:String,kind:String,amount:Int)=mapOf("id" to id,"name" to name,"kind" to kind,
        "amountPaise" to amount*100L,"asOf" to today.toString())
    return mapOf(
        "income" to listOf(mapOf("id" to "salary","name" to "Salary","amountPaise" to 8400000L,"date" to past(1)),
            mapOf("id" to "previous","name" to "Salary","amountPaise" to 8200000L,"date" to m.minusMonths(1).atDay(1).toString())),
        "expenses" to listOf(
            expense("breakfast","Chai and breakfast","Food & Dining",240,past(9)),
            expense("fuel","Fuel and travel","Transportation",3480,past(7)),
            expense("internet","Broadband","Bills & Utilities",750,past(5))+("billPaymentKey" to "broadband_$m"),
            expense("groceries","Household groceries","Shopping",8270,past(4)),
            expense("oldfood","Household groceries","Shopping",7400,m.minusMonths(1).atDay(1).toString()),
            expense("oldfuel","Fuel","Transportation",3200,m.minusMonths(1).atDay(2).toString())),
        "bills" to listOf(bill("broadband","Broadband",750,past(5)),bill("emi","Two-wheeler EMI",3200,due(23)),
            bill("school","School fees",4500,due(26),"once"),bill("rent","Rent",18000,due(31))),
        "payments" to listOf(mapOf("id" to "broadband_$m","dueDate" to past(5),"expenseId" to "internet")),
        "holdings" to listOf(holding("emergency","Emergency savings","Savings",75000),holding("sip","Monthly SIP","Mutual fund / SIP",100000),holding("fixed","Bank fixed deposit","FD / RD",50000)),
        "budgets" to listOf("Shopping" to 10000,"Transportation" to 5000,"Food & Dining" to 4500).map { (c,v)->mapOf("id" to c,"category" to c,"limit" to v.toDouble()) },
        "planningState" to listOf(mapOf("available" to true,"adopted" to true)),
        "goals" to listOf(mapOf("id" to "family","name" to "Family emergency fund","targetPaise" to 12000000L,"targetMonth" to m.plusMonths(9).toString(),
            "allocations" to listOf(mapOf("holdingId" to "fixed","basisPoints" to 5000)))),
        "schedules" to listOf(mapOf("id" to "monthly","name" to "Family recurring deposit","monthlyPaise" to 500000L,"annualRate" to 0.07,
            "startMonth" to m.toString(),"type" to "RD","goalId" to "family")),
        "templates" to listOf(mapOf("id" to "chai","name" to "Chai and breakfast","description" to "Chai and breakfast","category" to "Food & Dining","amount" to 240.0,"frequency" to "weekly"))
    )
}

internal fun Books.upsert(kind:String,item:Rec):Books {
    val existing=this[kind].orEmpty()
    val previous=existing.find { it.str("id")==item.str("id") }.orEmpty()
    val merged=previous + item
    return this + (kind to (listOf(merged)+existing.filterNot { it.str("id")==item.str("id") }))
}
internal fun Books.recordPayment(bill:Rec,due:String,date:String,existingId:String?):Books {
    val key=bill.str("id")+"_"+due.take(7)
    val expenses=this["expenses"].orEmpty()
    val old=this["payments"]?.find { it.str("id")==key }?.str("expenseId")
    if (expenses.any { it.str("id")==old }) return this
    val id=existingId ?: "bill-$key"
    val expense=if (existingId!=null) {
        val row=expenses.firstOrNull { it.str("id")==id } ?: error("Expense no longer exists")
        require(row.str("billPaymentKey").isBlank()) { "This expense is already linked." }
        row
    } else mapOf("id" to id,"date" to date,"amount" to bill.long("amountPaise")/100.0,"category" to "Bills & Utilities","description" to bill.str("name"))
    return upsert("expenses",expense+("billPaymentKey" to key)).upsert("payments",mapOf("id" to key,"expenseId" to id,"dueDate" to due))
}
