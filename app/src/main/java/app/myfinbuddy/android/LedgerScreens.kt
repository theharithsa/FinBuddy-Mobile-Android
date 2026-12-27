@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.myfinbuddy.android

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val datePattern = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
internal val String.ledgerDate: LocalDate? get() = runCatching { LocalDate.parse(take(10)) }.getOrNull()
internal val Rec.expensePaise: Long get() = cost()
internal fun ledgerInput(paise: Long): String = java.math.BigDecimal.valueOf(paise, 2).stripTrailingZeros().toPlainString()
internal fun ledgerPeople(vm: BuddyModel): Map<String, String> {
    val builtin = listOf("Myself", "Spouse/Partner", "Family", "Kids", "Parents", "Friends", "Colleagues")
        .mapIndexed { index, name -> "default-$index" to name }.toMap()
    return builtin + vm.rows("people").associate { it.str("id") to it.str("name") }
}

internal fun Rec.peopleIds() = (this["peopleIds"] as? List<*>)?.filterIsInstance<String>().orEmpty()

@Composable
internal fun shortWindow(): Boolean = with(LocalDensity.current) {
    LocalWindowInfo.current.containerSize.height.toDp() < 800.dp
}

@Composable
internal fun LedgerSheet(
    title: String,
    busy: Boolean,
    dismiss: () -> Unit,
    onFinish: () -> Unit = dismiss,
    content: @Composable ColumnScope.(finish: () -> Unit) -> Unit
) {
    // Keep the sheet mounted until its native close animation has completed.
    val scope = rememberCoroutineScope()
    val compact = shortWindow()
    val blocked by rememberUpdatedState(busy)
    var closing by remember { mutableStateOf(false) }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true,
        confirmValueChange = { !blocked || closing || it != SheetValue.Hidden })
    fun hide(after: () -> Unit) {
        if (closing) return
        closing = true
        scope.launch {
            try { state.hide() }
            finally { after() }
        }
    }
    ModalBottomSheet(onDismissRequest = { if (!busy && !closing) dismiss() }, sheetState = state,
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier.fillMaxWidth().imePadding().pointerInput(closing) {
                if (closing) awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f))
                IconButton(onClick = { hide(dismiss) }, enabled = !busy && !closing, modifier = Modifier.semantics { contentDescription = "Close" }) {
                    Glyph("X")
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            content { hide(onFinish) }
            Spacer(Modifier.height(if (compact) 4.dp else 12.dp))
        }
    }
}

@Composable
internal fun LedgerDate(label: String, selection: LocalDate, today: LocalDate, allowFuture: Boolean = false,
                        compact: Boolean = false, onChange: (LocalDate) -> Unit) {
    var visible by rememberSaveable { mutableStateOf(false) }
    val dateLabel = if (today == selection) "Today" else selection.format(datePattern)
    if (compact) {
        AssistChip(onClick = { visible = true }, label = { Text(dateLabel) }, leadingIcon = { Glyph("CalendarDays", 18) })
    } else {
        OutlinedButton(onClick = { visible = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(16.dp)) {
            Glyph("CalendarDays", 19)
            Spacer(Modifier.width(10.dp))
            Text(label, modifier = Modifier.weight(1f))
            Text(dateLabel)
        }
    }
    if (visible) {
        val selectable = remember(allowFuture, today) { object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean =
                allowFuture || utcTimeMillis <= today.toEpochDay() * 86400000L
            override fun isSelectableYear(year: Int): Boolean = allowFuture || year <= today.year
        } }
        val picker = rememberDatePickerState(initialSelectedDateMillis = selection.toEpochDay() * 86400000L,
            selectableDates = selectable)
        DatePickerDialog(onDismissRequest = { visible = false }, confirmButton = {
            TextButton(enabled = picker.selectedDateMillis != null, onClick = {
                picker.selectedDateMillis?.let { onChange(LocalDate.ofEpochDay(it / 86400000L)) }
                visible = false
            }) { Text("Choose") }
        }, dismissButton = { TextButton(onClick = { visible = false }) { Text("Cancel") } }) {
            DatePicker(picker)
        }
    }
}

@Composable
internal fun LedgerRemove(vm: BuddyModel, kind: String, row: Rec, title: String, explanation: String, done: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    TextButton(onClick = { confirm = true }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
        Text(title, color = MaterialTheme.colorScheme.error)
    }
    if (confirm) AlertDialog(
        onDismissRequest = { if (!vm.busy) confirm = false },
        title = { Text("$title?") }, text = { Text(explanation) },
        confirmButton = { TextButton(enabled = !vm.busy, onClick = {
            vm.delete(kind, row.str("id")) { confirm = false; done() }
        }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(enabled = !vm.busy, onClick = { confirm = false }) { Text("Cancel") } }
    )
}

@Composable
fun LedgerScreen(vm: BuddyModel, dest: String) {
    when (dest) {
        "income" -> LedgerIncome(vm)
        "bills" -> LedgerBills(vm)
        "expenses" -> LedgerExpenses(vm)
    }
}

private val orderOptions = listOf("Newest first", "Oldest first", "Highest amount", "Lowest amount")

@Composable
private fun LedgerExpenses(vm: BuddyModel) {
    var selected by remember { mutableStateOf<Rec?>(null) }
    var calendarView by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var calendarMonth by rememberSaveable { mutableStateOf<String?>(null) }
    var calendarDay by rememberSaveable { mutableStateOf<String?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf(vm.expenseFilter) }
    var person by rememberSaveable { mutableStateOf("") }
    var order by rememberSaveable { mutableStateOf(orderOptions.first()) }
    var filters by rememberSaveable { mutableStateOf(false) }
    var start by rememberSaveable(vm.month) { mutableStateOf<LocalDate?>(null) }
    var end by rememberSaveable(vm.month) { mutableStateOf<LocalDate?>(null) }
    LaunchedEffect(vm.expenseFilter) {
        if (vm.expenseFilter.isNotEmpty()) {
            category = vm.expenseFilter
            vm.expenseFilter = ""
        }
    }
    val all = vm.rows("expenses")
    val people = ledgerPeople(vm)
    val lower = start ?: vm.month.atDay(1)
    val upper = end ?: vm.month.atEndOfMonth()
    val rows = remember(all, lower, upper, search, category, person, order, people) {
        val needle = search.trim()
        val filtered = all.filter { e ->
            val date = e.str("date").ledgerDate
            date != null && date in lower..upper &&
                (category.isEmpty() || e.str("category") == category) &&
                (person.isEmpty() || person in e.peopleIds()) &&
                (needle.isEmpty() || listOf("description", "category", "app", "createdBy").any { e.str(it).contains(needle, true) } ||
                    e.peopleIds().any { people[it]?.contains(needle, true) == true })
        }
        when (order) {
            orderOptions[1] -> filtered.sortedWith(compareBy({ it.str("date") }, { it.str("createdAt") }))
            orderOptions[2] -> filtered.sortedByDescending { it.expensePaise }
            orderOptions[3] -> filtered.sortedBy { it.expensePaise }
            else -> filtered.sortedWith(compareByDescending<Rec> { it.str("date") }.thenByDescending { it.str("createdAt") })
        }
    }
    val total = remember(rows) { rows.sumOf { it.expensePaise } }
    fun resetFilters() {
        category = ""; person = ""; search = ""; order = orderOptions.first(); start = null; end = null
    }
    val list = rememberLazyListState()
    LaunchedEffect(lower, upper, search, category, person, order) { list.scrollToItem(0) }
    BackHandler(enabled = calendarView && selected == null && vm.addExpense == null) { calendarView = false }
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Expenses", modifier = Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.SemiBold)
            IconButton(onClick = { vm.go("overview") }, modifier = Modifier.semantics { contentDescription = "Spending overview" }) {
                Glyph("ChartNoAxesCombined")
            }
        }
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            SegmentedButton(selected = !calendarView, onClick = { calendarView = false },
                shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("List") }
            SegmentedButton(selected = calendarView, onClick = {
                focus.clearFocus()
                keyboard?.hide()
                calendarView = true
            },
                shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("Calendar") }
        }
        if (calendarView) {
            val current = YearMonth.from(vm.today)
            val month = minOf(calendarMonth?.let(YearMonth::parse) ?: vm.month, current)
            SpendingCalendar(vm, month, calendarDay?.ledgerDate, { next, day ->
                calendarMonth = next.toString()
                calendarDay = day?.toString()
            }) { selected = it }
        } else LazyColumn(state = list, contentPadding = PaddingValues(bottom = 20.dp)) {
            item {
                if (vm.smsScope != null && vm.smsImport.supportsSms()) {
                    TextButton(onClick = { vm.go("smsImport") }) {
                        Glyph("TransactionSms", 19)
                        Spacer(Modifier.width(7.dp))
                        Text("SMS import")
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(search, { search = it }, placeholder = { Text("Search expenses") },
                        leadingIcon = { Glyph("Search", 21) }, singleLine = true,
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(18.dp))
                    IconButton(onClick = { filters = true }, modifier = Modifier.semantics { contentDescription = "Filter expenses" }) {
                        Glyph("SlidersHorizontal")
                    }
                }
                if (start == null) MonthPicker(vm) else {
                    TextButton(onClick = { start = null; end = null }) {
                        Text("${lower.format(datePattern)} – ${upper.format(datePattern)}  ×")
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(category.ifBlank { "Category" }, people[person] ?: "Person", order).forEachIndexed { i, label ->
                        FilterChip(selected = when (i) { 0 -> category.isNotBlank(); 1 -> person.isNotBlank(); else -> order != orderOptions.first() },
                            onClick = { filters = true }, label = { Text(label) })
                    }
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${rows.size} " + if (rows.size == 1) "expense" else "expenses", modifier = Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    AnimatedContent(targetState = total, label = "Filtered total") {
                        Text(money(it), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (rows.isEmpty()) {
                    Panel {
                        Text("No expenses found", style = MaterialTheme.typography.titleMedium)
                        Text("Try a different month or clear your filters.")
                        TextButton(onClick = { resetFilters() }) { Text("Clear filters") }
                    }
                }
            }
            val grouped = order == orderOptions[0] || order == orderOptions[1]
            itemsIndexed(rows, key = { _, record -> record.str("id") }) { index, row ->
                val date = row.str("date").take(10)
                Column(Modifier.animateItem()) {
                    if (grouped && rows.getOrNull(index - 1)?.str("date")?.take(10) != date) {
                        Text((if (date == vm.today.toString()) "Today · " else "") + formatDate(date),
                            color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp,
                            modifier = Modifier.padding(top = 15.dp, bottom = 3.dp))
                    }
                    LedgerExpenseRow(vm, row, showDate = !grouped) { selected = row }
                }
            }
        }
    }
    if (filters) {
        var cat by remember { mutableStateOf(category) }
        var who by remember { mutableStateOf(person) }
        var sort by remember { mutableStateOf(order) }
        var from by remember { mutableStateOf(lower) }
        var to by remember { mutableStateOf(upper) }
        val personChoices = remember(people) {
            people.entries.associate { (id, name) ->
                (if (people.values.count { it == name } > 1) "$name · ${id.takeLast(5)}" else name) to id
            }
        }
        LedgerSheet("Filter expenses", false, { filters = false }) { finish ->
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("This month" to YearMonth.from(vm.today), "Last month" to YearMonth.from(vm.today).minusMonths(1)).forEach { (s,m) ->
                    FilterChip(selected = from == m.atDay(1) && to == m.atEndOfMonth(), label = { Text(s) },
                        onClick = { from = m.atDay(1); to = m.atEndOfMonth() })
                }
            }
            LedgerDate("From", from, vm.today, true) { from = it }
            LedgerDate("To", to, vm.today, true) { to = it }
            val categories = (vm.categoryNames + all.map { it.str("category") }).distinct().filter { it.isNotBlank() }
            CategoryChoice(vm, cat.ifBlank { "All categories" }, listOf("All categories") + categories) {
                cat = if (it == "All categories") "" else it
            }
            Choice("Person", personChoices.entries.firstOrNull { it.value == who }?.key ?: "Everyone",
                listOf("Everyone") + personChoices.keys) { who = personChoices[it].orEmpty() }
            Choice("Sort by", sort, orderOptions) { sort = it }
            if (from > to) Text("Choose an end date after the start date.", color = MaterialTheme.colorScheme.error)
            Action("Show expenses", from <= to) {
                category = cat; person = who; order = sort
                val month = YearMonth.from(from)
                if (from.dayOfMonth == 1 && month.atEndOfMonth() == to) {
                    vm.month = month; start = null; end = null
                } else { start = from; end = to }
                finish()
            }
            Action("Clear filters", secondary = true) { resetFilters(); finish() }
        }
    }
    selected?.let { row -> LedgerDetails(vm, row) { selected = null } }
}

@Composable
internal fun LedgerExpenseRow(vm: BuddyModel, row: Rec, showDate: Boolean, open: () -> Unit) {
    val category = row.str("category")
    val (icon, tone) = vm.categoryMark(category)
    val details = listOfNotNull(
        if (showDate) formatDate(row.str("date")) else null,
        category,
        row.str("app").ifBlank { null },
        if (row.isSmsExpense()) "SMS" else null,
        if (vm.profileId.isNotBlank()) row.str("createdBy").takeIf { it.isNotBlank() }?.let { "Added by $it" } else null,
    ).joinToString(" · ")
    Item(icon, row.str("description").ifBlank { category }, details, "−" + money(row.expensePaise), tone, open)
}

@Composable
internal fun LedgerDetails(vm: BuddyModel, row: Rec, dismiss: () -> Unit) {
    var view by remember { mutableStateOf(false) }
    LedgerSheet("Expense details", vm.busy, dismiss) {
        val mark = vm.categoryMark(row.str("category"))
        Panel(mark.tone) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CategoryBadge(mark)
                Text(row.str("category"))
            }
            Text(money(row.expensePaise), style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
            if (row.str("description").isNotBlank()) Text(row.str("description"), style = MaterialTheme.typography.titleMedium)
        }
        Text("Date · " + formatDate(row.str("date").take(10)))
        Text("Paid with · " + row.str("app").ifBlank { "Cash" })
        if (row.str("createdBy").isNotBlank()) Text("Added by · " + row.str("createdBy"))
        if (row.peopleIds().isNotEmpty()) {
            val people = ledgerPeople(vm)
            Text("For · " + row.peopleIds().joinToString { people[it] ?: "Former label" })
        }
        if (row.flag("hasReceipt") || row.str("receiptUrl").isNotBlank()) {
            Action("View receipt", secondary = true) { view = true }
        }
        SmsExpenseSource(vm, row)
        val linked = row.str("billPaymentKey").isNotEmpty() || vm.rows("payments").any { it.str("expenseId") == row.str("id") }
        if (linked) Text("This expense is linked to a bill payment.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (vm.canWrite("expenses")) {
            Action("Edit expense", enabled = !vm.busy) { dismiss(); vm.addExpense = row }
            LedgerRemove(vm, "expenses", row, "Remove expense", if (linked)
                "Removing this expense will reopen the bill. This can’t be undone." else
                "The expense and any attached receipt will be removed. This can’t be undone.", dismiss)
        }
    }
    if (view) LedgerReceipt(vm, row, null) { view = false }
}

@Composable
internal fun LedgerReceipt(vm: BuddyModel, row: Rec, local: File?, dismiss: () -> Unit) {
    val context = LocalContext.current
    var error by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    var image by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var pages by remember { mutableIntStateOf(1) }
    var file by remember { mutableStateOf(local) }
    DisposableEffect(Unit) { onDispose { if (local == null) file?.delete() } }
    LaunchedEffect(page) {
        image = null
        try {
            val source = file ?: savedReceipt(context, vm, row).also { file = it }
            val (bitmap, count) = receiptPreview(source, page)
            pages = count; image = bitmap
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = true }
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Receipt", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = dismiss) { Text("Close") }
                }
                Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
                    val bitmap = image
                    when {
                        error -> Text("The receipt couldn’t be opened. Check your connection and try again.")
                        bitmap == null -> CircularProgressIndicator()
                        else -> {
                            var scale by remember(page) { mutableFloatStateOf(1f) }
                            var shift by remember(page) { mutableStateOf(Offset.Zero) }
                            Image(bitmap.asImageBitmap(), "Receipt page ${page + 1}", modifier = Modifier.fillMaxSize()
                                .pointerInput(page) {
                                    detectTransformGestures { _, pan, zoom, _ ->
                                        scale = (scale * zoom).coerceIn(1f, 5f)
                                        val x = (scale - 1) * size.width / 2
                                        val y = (scale - 1) * size.height / 2
                                        shift = Offset((shift.x + pan.x).coerceIn(-x, x), (shift.y + pan.y).coerceIn(-y, y))
                                    }
                                }.graphicsLayer {
                                    scaleX = scale; scaleY = scale; translationX = shift.x; translationY = shift.y
                                })
                        }
                    }
                }
                if (pages > 1) Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { page-- }, enabled = page > 0) { Text("Previous") }
                    Text("${page + 1} of $pages")
                    TextButton(onClick = { page++ }, enabled = page + 1 < pages) { Text("Next") }
                }
            }
        }
    }
}
