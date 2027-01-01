package app.myfinbuddy.android

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File
import java.time.YearMonth

private val amountInput = Regex("""\d{0,10}(?:\.\d{0,2})?""")

@Composable
private fun CategoryStrip(category: String, select: (String) -> Unit) {
    val compact = shortWindow()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        quickCategories.forEach { (name, label) ->
            val selected = name == category
            val border by animateColorAsState(
                if (selected) MaterialTheme.colorScheme.primary else androidx.compose.ui.graphics.Color.Transparent,
                label = "Selected category"
            )
            val shape = RoundedCornerShape(17.dp)
            Column(Modifier.weight(1f).border(2.dp, border, shape).clickable { select(name) }
                .semantics { this.selected = selected }
                .padding(vertical = if (compact) 4.dp else 9.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (compact) 3.dp else 6.dp)) {
                CategoryBadge(categoryMark(name), if (compact) 34 else 42)
                Text(label, style = MaterialTheme.typography.labelMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
private fun NumberPad(value: String, change: (String) -> Unit) {
    val compact = shortWindow()
    Column(verticalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp)) {
        "123456789.0⌫".chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { key ->
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(if (pressed) .91f else 1f, spring(.62f), label = "Key press")
                    Surface(onClick = {
                        val next = when {
                            key == '⌫' -> value.dropLast(1)
                            key == '.' && value.isEmpty() -> "0."
                            key != '.' && value == "0" -> key.toString()
                            else -> value + key
                        }
                        if (amountInput.matches(next)) change(next)
                    }, modifier = Modifier.weight(1f).scale(scale).semantics {
                        if (key == '⌫') contentDescription = "Backspace"
                    }, interactionSource = interaction, shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Box(Modifier.heightIn(min = if (compact) 48.dp else 53.dp), contentAlignment = Alignment.Center) {
                            Text(key.toString(), fontSize = 23.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExpenseSheet(vm: BuddyModel, initial: Rec? = vm.addExpense, dismiss: () -> Unit = { vm.addExpense = null }) {
    val row = initial ?: return
    val editing = row.str("id").isNotEmpty() && row.str("frequency").isBlank()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var amount by rememberSaveable { mutableStateOf(if (row.expensePaise > 0) ledgerInput(row.expensePaise) else "") }
    var category by rememberSaveable { mutableStateOf(row.str("category").ifBlank { "Food & Dining" }) }
    var date by rememberSaveable { mutableStateOf(row.str("date").ledgerDate ?: vm.today) }
    var dateTouched by rememberSaveable { mutableStateOf(editing) }
    var categoryTouched by rememberSaveable { mutableStateOf(row.str("category").isNotEmpty()) }
    var note by rememberSaveable { mutableStateOf(row.str("description")) }
    var method by rememberSaveable { mutableStateOf(row.str("app").ifBlank { "Cash" }) }
    var people by rememberSaveable { mutableStateOf(row.peopleIds()) }
    var addMethod by rememberSaveable { mutableStateOf(false) }
    var showDetails by rememberSaveable { mutableStateOf(row.isNotEmpty()) }
    var filePath by rememberSaveable { mutableStateOf<String?>(null) }
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    var removeReceipt by rememberSaveable { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var inspect by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var suggestedAmount by remember { mutableStateOf<String?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var needDate by rememberSaveable { mutableStateOf(false) }
    val original = editing && (row.flag("hasReceipt") || row.str("receiptUrl").isNotEmpty())
    val hasReceipt = filePath != null || (original && !removeReceipt)
    val locked = vm.busy || scanning
    val methods = vm.appNames
    fun clearFile() {
        filePath?.let { File(it).delete() }
        filePath = null
    }
    fun close() {
        clearFile()
        cameraPath?.let { File(it).delete() }
        dismiss()
    }
    fun scan(camera: Boolean, source: suspend () -> File) {
        scanning = true
        problem = null
        scope.launch {
            var fresh: File? = null
            try {
                val file = source()
                fresh = file
                val hints = recognizeBill(file, camera, methods)
                clearFile()
                filePath = file.path
                fresh = null
                removeReceipt = false
                suggestedAmount = hints.amount
                if (amount.isEmpty()) amount = hints.amount.orEmpty()
                if (!dateTouched && hints.date != null && !hints.date.isAfter(vm.today)) {
                    date = hints.date
                    needDate = false
                } else needDate = !dateTouched
                if (note.isBlank()) note = hints.merchant.orEmpty()
                if (method == "Cash" && !editing && hints.method != null) method = hints.method
                if (!categoryTouched && hints.category != null) category = hints.category
                message = buildString {
                    if (hints.multiplePages) append("Read the first three pages. ")
                    append(if (hints.amount == null) "Check the total and enter it below." else "Check the details before saving.")
                }
                showDetails = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = if (e is IllegalArgumentException && e.message?.startsWith("This file") == true)
                    e.message else "Couldn’t read this receipt. Try a clear photo or an unlocked PDF under 5 MB."
            } finally {
                fresh?.delete()
                scanning = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scan(false) { importReceipt(context, uri) }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
        val photo = cameraPath?.let(::File)
        cameraPath = null
        if (photo != null && captured) scan(true) { photo } else photo?.delete()
    }
    val title = when {
        editing -> "Edit expense"
        filePath != null -> "Review expense"
        else -> "Add expense"
    }
    LedgerSheet(title, locked, ::close) { finish ->
        SmsExpenseSource(vm, row)
        if (vm.profileId.isNotEmpty()) {
            Text("Shared with " + vm.activeProfileName, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        val compact = shortWindow()
        Surface(
            onClick = { picking = true }, enabled = !locked, modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer, shape = RoundedCornerShape(20.dp)
        ) {
            Row(Modifier.padding(if (compact) 9.dp else 14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Glyph("ScanReceipt", 29)
                Column(Modifier.weight(1f)) {
                    Text(when {
                        scanning -> "Reading receipt…"
                        hasReceipt -> "Replace receipt"
                        else -> "Scan a bill"
                    }, fontWeight = FontWeight.SemiBold)
                    Text(if (compact) "Photo or PDF · 5 MB max" else "Photo or PDF · Up to 5 MB", style = MaterialTheme.typography.bodySmall)
                }
                Glyph("ChevronRight", 19)
            }
        }
        if (message != null) Text(message!!, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (hasReceipt) {
            if (vm.cloud && filePath != null) {
                Text(if (vm.profileId.isEmpty()) "Saving uploads this receipt to your FinBuddy account. Choose Clear file to skip the upload."
                    else "People with Expenses access to " + vm.activeProfileName + " can see this receipt. Choose Clear file to skip the upload.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                TextButton(enabled = !locked, onClick = { inspect = true }) { Text("View receipt") }
                TextButton(enabled = !locked, onClick = {
                    removeReceipt = filePath == null && original
                    clearFile()
                    message = null
                    suggestedAmount = null
                    needDate = false
                }) { Text(if (filePath != null) "Clear file" else "Remove receipt") }
            }
        }
        if (needDate) {
            Text("No clear payment date. Choose a date or use today.", color = MaterialTheme.colorScheme.error)
            TextButton(onClick = { date = vm.today; dateTouched = true; needDate = false }) { Text("Use today") }
        }
        if (suggestedAmount != null && parsePaise(suggestedAmount!!) != parsePaise(amount)) {
            TextButton(onClick = { amount = suggestedAmount!! }) { Text("Use scanned total · ₹$suggestedAmount") }
        }
        if (!showDetails) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val price = if (amount.isEmpty()) "0" else amount
                AnimatedContent(targetState = price, modifier = Modifier.weight(1f),
                    transitionSpec = { fadeIn() + slideInVertically { it / 6 } togetherWith fadeOut() },
                    label = "Expense amount") {
                    Text("₹$it", fontWeight = FontWeight.SemiBold,
                        fontSize = when { it.length < 7 -> 40.sp; it.length < 10 -> 29.sp; else -> 21.sp })
                }
                LedgerDate("Date", date, vm.today, compact = true) { date = it; dateTouched = true; needDate = false }
            }
            CategoryStrip(category) { category = it; categoryTouched = true }
            if (quickCategories.none { it.first == category }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CategoryBadge(vm.categoryMark(category), 30)
                    Text(category, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { showDetails = !showDetails }) {
                Text(if (showDetails) "Use keypad" else "+ Note & details")
            }
            if (!editing && vm.canRead("templates")) {
                TextButton(enabled = !locked, onClick = { close(); vm.go("templates") }) { Text("Templates") }
            }
        }
        AnimatedContent(targetState = showDetails, transitionSpec = {
            (fadeIn() + slideInHorizontally { if (targetState) it / 4 else -it / 4 }) togetherWith fadeOut()
        }, label = "Expense details") { expanded ->
            if (!expanded) NumberPad(amount) { amount = it; problem = null }
            else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("Amount (₹)", amount, { if (amountInput.matches(it)) { amount = it; problem = null } }, true)
                CategoryChoice(vm, category, (vm.categoryNames + category).distinct()) {
                    category = it; categoryTouched = true
                }
                Field("Note", note, { note = it.take(1000) })
                if (!locked && !vm.masked && note.isNotBlank() && vm.canWrite("expenses")) {
                    ExpenseSuggestion(vm, note, row.str("id"), category) {
                        category = it
                        categoryTouched = true
                    }
                }
                LedgerDate("Date", date, vm.today) { date = it; dateTouched = true; needDate = false }
                if (addMethod) {
                    Field("New payment app", method, { method = it.take(80) })
                    TextButton(onClick = { addMethod = false; method = "Cash" }) { Text("Choose an existing method") }
                } else {
                    Choice("App or payment method", method, (methods + method).distinct()) { method = it }
                    TextButton(onClick = { addMethod = true; method = "" }) { Text("+ Add a payment app") }
                }
                Text("Who was it for?", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    val choices = ledgerPeople(vm)
                    (choices + people.filterNot(choices::containsKey).associateWith { "Former label" }).forEach { (id, name) ->
                        FilterChip(selected = id in people, onClick = {
                            if (id in people) people = people - id else if (people.size < 30) people = people + id
                        }, label = { Text(name) })
                    }
                }
            }
        }
        if (problem != null) Text(problem!!, color = MaterialTheme.colorScheme.error)
        Action(if (editing) "Save changes" else "Save expense", enabled = !locked && vm.canWrite("expenses")) {
            val value = parsePaise(amount)
            when {
                value == null || value !in 1L..100_000_000_000L -> problem = "Enter a positive amount with up to two decimal places."
                category.isBlank() -> problem = "Choose a category."
                method.isBlank() -> problem = "Enter a payment method."
                needDate || date > vm.today -> problem = "Choose a payment date up to today."
                else -> {
                    val updated = buildMap<String, Any?> {
                        if (editing) put("id", row.str("id"))
                        put("amount", value / 100.0)
                        put("description", note.trim())
                        put("category", category)
                        put("date", date.toString())
                        put("app", method.trim())
                        put("peopleIds", people)
                        filePath?.let { put("_receipt", File(it)) }
                        if (removeReceipt) put("_removeReceipt", true)
                    }
                    vm.save("expenses", updated) {
                        vm.month = YearMonth.from(date)
                        finish()
                    }
                }
            }
        }
    }
    if (inspect) LedgerReceipt(vm, row, filePath?.let(::File)) { inspect = false }
    if (picking) AlertDialog(onDismissRequest = { picking = false }, title = { Text("Scan a bill") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("FinBuddy reads the receipt on your device. Check the details before saving.")
                if (vm.cloud) Text(if (vm.profileId.isEmpty()) "Saving an attached receipt uploads it to your personal account." else "Expenses and attached receipts are visible to members with Expenses access in " + vm.activeProfileName + ".")
                Action("Take a photo") {
                    picking = false
                    try {
                        val file = temporaryReceipt(context, "jpg")
                        cameraPath = file.path
                        camera.launch(FileProvider.getUriForFile(context, context.packageName + ".files", file))
                    } catch (_: Exception) {
                        cameraPath?.let { File(it).delete() }; cameraPath = null
                        problem = "No camera available. Choose a photo or PDF instead."
                    }
                }
                Action("Choose a photo or PDF", secondary = true) {
                    picking = false
                    try {
                        picker.launch(arrayOf("image/jpeg", "image/png", "image/webp", "application/pdf"))
                    } catch (_: Exception) { problem = "File picker unavailable." }
                }
            }
        }, confirmButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } })
}
