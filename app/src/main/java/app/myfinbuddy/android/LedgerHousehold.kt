package app.myfinbuddy.android

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

private val repeatOptions = listOf("once", "monthly", "yearly")
private val repeatTitles = listOf("Once", "Monthly", "Yearly")
private fun Rec.repeatTitle() = if (str("repeat") == "once") "One time" else str("repeat").replaceFirstChar { it.uppercase() }
private fun Rec.billIcon() = when {
    str("name").contains("rent", true) -> "House"
    str("name").contains("school", true) -> "Education"
    str("name").contains("wheeler", true) -> "Bike"
    str("name").contains("broadband", true) -> "Wifi"
    else -> "CalendarDays"
}

@Composable
private fun Summary(title: String, amount: Long, icon: String, tone: String) {
    Panel(tone) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Glyph(icon)
        }
        Spacer(Modifier.height(8.dp))
        AnimatedContent(amount, label = "Household total") { total ->
            Text(money(total), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
internal fun LedgerIncome(vm: BuddyModel) {
    val records = vm.rows("income").filter {
        it.str("date").startsWith(vm.month.toString()) && it.str("date").take(10) <= vm.today.toString()
    }.sortedByDescending { it.str("date") }
    val writable = vm.canWrite("income")
    var editing by remember { mutableStateOf<Rec?>(null) }
    Page("Income", vm) {
        MonthPicker(vm)
        Summary("Received in " + vm.month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
            records.sumOf { it.long("amountPaise") }, "Wallet", "mint")
        if (records.isEmpty()) Text("Record salary and other money you’ve already received.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (writable) Action("Add income") { editing = emptyMap() }
        records.forEach { row ->
            Item("Wallet", row.str("name"), formatDate(row.str("date")), money(row.long("amountPaise")), "mint",
                if (writable) ({ editing = row }) else null)
        }
    }
    editing?.let { HouseholdEditor(vm, "income", it) { editing = null } }
}

@Composable
internal fun HouseholdEditor(vm: BuddyModel, kind: String, row: Rec, done: () -> Unit) {
    val bill = kind == "bills"
    val noun = if (bill) "bill" else "income"
    val editing = row.str("id").isNotBlank()
    val dateKey = if (bill) "dueDate" else "date"
    var name by rememberSaveable { mutableStateOf(row.str("name")) }
    var amount by rememberSaveable { mutableStateOf(if (row.long("amountPaise") > 0) ledgerInput(row.long("amountPaise")) else "") }
    var selectedDate by rememberSaveable { mutableStateOf(row.str(dateKey).ledgerDate ?:
        if (vm.month == YearMonth.from(vm.today)) vm.today else vm.month.atDay(1)) }
    var repeat by rememberSaveable { mutableStateOf(row.str("repeat").ifEmpty { "once" }) }
    var error by remember { mutableStateOf<String?>(null) }
    LedgerSheet((if (editing) "Edit " else "Add ") + noun, vm.busy, done) { finish ->
        Field(if (bill) "Bill name" else "Label (optional)", name, { name = it.take(80) })
        Field(if (bill) "Expected amount (₹)" else "Amount received (₹)", amount, { amount = it }, true)
        LedgerDate(if (bill) "First due date" else "Received on", selectedDate, vm.today, bill) { selectedDate = it }
        if (bill) {
            Choice("Repeat", repeatTitles[repeatOptions.indexOf(repeat).coerceAtLeast(0)], repeatTitles) {
                repeat = repeatOptions[repeatTitles.indexOf(it)]
            }
            if (repeat == "monthly" && selectedDate.dayOfMonth > 28)
                Text("Shorter months use their last day.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Action(if (bill) "Save schedule" else "Save income", !vm.busy) {
            val paise = parsePaise(amount)
            when {
                bill && name.isBlank() -> error = "Enter a bill name."
                paise == null || paise == 0L -> error = "Enter an amount above ₹0 with up to two decimal places."
                !bill && selectedDate > vm.today -> error = "Choose a date up to today."
                else -> {
                    val updated = buildMap<String, Any?> {
                        if (editing) put("id", row.str("id"))
                        put("name", name.trim().ifEmpty { "Income" })
                        put("amountPaise", paise)
                        put(dateKey, selectedDate.toString())
                        if (bill) put("repeat", repeat)
                    }
                    vm.save(kind, updated) {
                        if (!bill) vm.month = YearMonth.from(selectedDate)
                        finish()
                    }
                }
            }
        }
        if (editing) LedgerRemove(vm, kind, row, "Remove $noun",
            if (bill) "This stops the schedule. Existing payments stay in Expenses."
            else "This removes the income from your monthly balance.", done)
    }
}

@Composable
internal fun LedgerBills(vm: BuddyModel) {
    val writable = vm.canWrite("bills")
    val hasExpenses = vm.canRead("expenses")
    val canPay = writable && vm.canWrite("expenses")
    val schedules = vm.rows("bills").sortedBy { it.str("dueDate") }
    val occurrences = vm.occurrences()
    val due = occurrences.filter { it.expense == null }
    val paid = occurrences.filter { it.expense != null }
    val labels = if (hasExpenses) listOf("Upcoming", "Paid", "Schedules") else listOf("Schedules")
    var tab by rememberSaveable(hasExpenses) { mutableStateOf(labels.first()) }
    var payment by remember { mutableStateOf<Occurrence?>(null) }
    var editing by remember { mutableStateOf<Rec?>(null) }
    var details by remember { mutableStateOf<Rec?>(null) }
    Page("Bills & EMIs", vm, action = {
        if (writable) IconButton(onClick = { editing = emptyMap() }, modifier = Modifier.semantics { contentDescription = "New bill" }) {
            Glyph("Plus")
        }
    }) {
        MonthPicker(vm)
        if (hasExpenses) {
            Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(18.dp)).padding(4.dp)) {
                labels.forEach { label ->
                    val selected = label == tab
                    val color by animateColorAsState(if (selected) MaterialTheme.colorScheme.surface else
                        MaterialTheme.colorScheme.surfaceContainerLow, label = "Bill tab")
                    Surface(modifier = Modifier.weight(1f), shape = RoundedCornerShape(15.dp), color = color,
                        contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        onClick = { tab = label }) {
                        Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                            Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        } else Text("Payment status is visible to members with Expenses access.")
        AnimatedContent(tab, label = "Bill schedule", transitionSpec = {
            val direction = if (labels.indexOf(targetState) > labels.indexOf(initialState)) 1 else -1
            (slideInHorizontally { direction * it / 5 } + fadeIn()) togetherWith fadeOut()
        }) { showing ->
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (showing) {
                    "Upcoming" -> {
                        Summary("Still due through " + vm.month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH),
                            due.sumOf { it.bill.long("amountPaise") }, "CalendarDays", "purple")
                        if (due.isEmpty()) Text(if (schedules.isEmpty()) "Start with rent, an EMI or another regular bill."
                            else "You’re caught up through this month.")
                        else Section("Coming up")
                        due.forEach { occurrence ->
                            val b = occurrence.bill
                            val overdue = occurrence.dueDate < vm.today.toString()
                            val marker = b.str("id") + "_" + occurrence.dueDate.take(7)
                            val prior = vm.rows("payments").firstOrNull { it.str("id") == marker }
                            val later = prior?.let { p -> vm.rows("expenses").firstOrNull { it.str("id") == p.str("expenseId") } }
                            val caption = formatDate(occurrence.dueDate) + " · " + b.repeatTitle() +
                                when {
                                    later != null -> " · Paid later"
                                    overdue -> " · Overdue"
                                    else -> ""
                                }
                            Item(b.billIcon(), b.str("name"), caption, money(b.long("amountPaise")),
                                if (overdue) "peach" else "blue", when {
                                    later != null -> ({ details = later })
                                    canPay -> ({ payment = occurrence })
                                    writable -> ({ editing = b })
                                    else -> null
                                })
                        }
                        if (canPay && due.isNotEmpty()) Text(
                            "Tap a bill to record a payment you’ve already made. FinBuddy won’t move money.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    "Paid" -> {
                        Summary("Paid on these bills", paid.sumOf { it.expense?.expensePaise ?: 0L }, "Check", "mint")
                        if (paid.isEmpty()) Text("No payments recorded for these bills.")
                        paid.forEach { occurrence ->
                            val e = occurrence.expense ?: return@forEach
                            Item(occurrence.bill.billIcon(), occurrence.bill.str("name"),
                                formatDate(e.str("date")) + " · " + if (e.str("description") == occurrence.bill.str("name")) "Recorded" else "Linked",
                                money(e.expensePaise), "mint") { details = e }
                        }
                    }
                    else -> {
                        if (schedules.isEmpty()) Text("No bills scheduled yet.")
                        schedules.forEach { b ->
                            Item(b.billIcon(), b.str("name"), b.repeatTitle() + " · " + formatDate(b.str("dueDate")),
                                money(b.long("amountPaise")), "purple", if (writable) ({ editing = b }) else null)
                        }
                    }
                }
            }
        }
        if (writable) Action("Add bill", secondary = true) { editing = emptyMap() }
    }
    editing?.let { current ->
        HouseholdEditor(vm, "bills", current) { editing = null; tab = "Schedules" }
    }
    details?.let { item -> LedgerDetails(vm, item) { details = null } }
    payment?.let { current ->
        RecordPayment(vm, current, dismiss = { payment = null }) { payment = null; tab = "Paid" }
    }
}

@Composable
internal fun RecordPayment(vm: BuddyModel, occurrence: Occurrence, dismiss: () -> Unit, done: () -> Unit) {
    val bill = occurrence.bill
    var paidOn by rememberSaveable { mutableStateOf(vm.today) }
    var paidAmount by rememberSaveable { mutableStateOf(ledgerInput(bill.long("amountPaise"))) }
    var linking by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Rec?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    var count by remember { mutableIntStateOf(15) }
    val amount = parsePaise(paidAmount)
    val records = vm.rows("expenses")
    val markers = vm.rows("payments")
    val today = vm.today.toString()
    LedgerSheet(if (linking) "Link an expense" else "Record payment", vm.busy, dismiss, done) { finish ->
        Panel("blue") {
            Text(bill.str("name"), style = MaterialTheme.typography.titleLarge)
            Text(money(bill.long("amountPaise")), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
            Text("Due " + formatDate(occurrence.dueDate) + " · " + bill.repeatTitle())
        }
        if (!linking) {
            Field("Amount paid (₹)", paidAmount, { paidAmount = it }, true)
            LedgerDate("Paid on", paidOn, vm.today) { paidOn = it }
            Text("This records a payment in Bills & Utilities. Already logged it? Link that expense instead.")
            if (amount == null || amount == 0L) Text("Enter a positive payment amount.", color = MaterialTheme.colorScheme.error)
            Action("Record as a new expense", amount != null && amount > 0L && !vm.busy) {
                vm.pay(bill + ("amountPaise" to amount), occurrence.dueDate, paidOn.toString(), null, finish)
            }
            Action("Link an existing expense", !vm.busy, true) { linking = true }
        } else {
            val available = remember(records, markers, search, today) {
                val unavailable = markers.mapTo(mutableSetOf()) { it.str("expenseId") }
                records.filter { e ->
                    e.str("id") !in unavailable && e.str("billPaymentKey").isBlank() &&
                        e.str("date").take(10) <= today &&
                        listOf("description", "category", "app", "date").any { e.str(it).contains(search.trim(), true) }
                }.sortedByDescending { it.str("date") }
            }
            Text("Choose an unlinked expense. Its original amount and date stay in the ledger.")
            val chosen = selected
            if (chosen != null) {
                Panel {
                    Text(chosen.str("description").ifBlank { chosen.str("category") }, style = MaterialTheme.typography.titleMedium)
                    Text(formatDate(chosen.str("date")) + " · " + money(chosen.expensePaise))
                    if (chosen.expensePaise != bill.long("amountPaise")) {
                        Text("This amount differs from the scheduled bill.", color = MaterialTheme.colorScheme.error)
                    }
                    TextButton(onClick = { selected = null }) { Text("Choose another") }
                }
                Action("Link expense", enabled = !vm.busy) {
                    vm.pay(bill, occurrence.dueDate, chosen.str("date").take(10), chosen.str("id"), finish)
                }
            } else {
                CompactSearch("Search expenses", search, { search = it; count = 15 })
                if (available.isEmpty()) Text("No matching unlinked expenses.")
                available.take(count).forEach { e ->
                    Item("ReceiptText", e.str("description").ifBlank { e.str("category") },
                        formatDate(e.str("date")), money(e.expensePaise)) { selected = e }
                }
                if (available.size > count) TextButton(onClick = { count += 15 }) { Text("Show more") }
            }
            Action("Back to payment", !vm.busy, true) { linking = false }
        }
    }
}
