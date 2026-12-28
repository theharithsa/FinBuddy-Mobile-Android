package app.myfinbuddy.android

import androidx.core.graphics.toColorInt
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp

@Composable
fun LibraryScreen(vm: BuddyModel, dest: String) {
    if (!vm.canRead(dest)) {
        Page("Access changed", vm) { Text("This profile no longer shares that tool.") }
        return
    }
    when (dest) {
        "templates" -> Recurring(vm)
        "categories", "people" -> Labels(vm, dest)
    }
}

// Same icon identifiers as the web ItemIcon picker. Keep saved identifiers on edit.
private val labelSymbols = linkedMapOf(
    "person" to "User", "family" to "Users", "heart" to "Heart", "child" to "Child",
    "home" to "House", "star" to "Star", "dining" to "CategoryDining", "transport" to "CategoryTransport",
    "shopping" to "CategoryShopping", "entertainment" to "CategoryEntertainment", "utilities" to "CategoryUtilities",
    "health" to "CategoryHealth", "education" to "CategoryEducation", "travel" to "CategoryTravel", "money" to "Wallet",
    "calendar" to "CalendarDays", "book" to "Book", "groceries" to "CategoryGroceries",
    "receipt" to "ReceiptText", "note" to "CategoryOther", "water" to "Water", "flame" to "Flame",
    "phone" to "Phone", "wifi" to "Wifi", "tv" to "Tv", "music" to "Music", "fitness" to "Fitness",
    "shield" to "Shield", "fuel" to "Fuel", "bike" to "Bike", "card" to "CreditCard",
    "tools" to "Tools", "milk" to "Milk"
)
private val labelColors = linkedMapOf(
    "#6245C6" to "purple", "#11755B" to "mint", "#305FA6" to "blue",
    "#A5461F" to "peach", "#825100" to "yellow", "#973562" to "pink"
)

private val legacyLabelIcons = mapOf(
    "🍽" to "dining", "🚗" to "transport", "🛍" to "shopping", "🎬" to "entertainment",
    "⚡" to "utilities", "🏥" to "health", "📚" to "education", "✈" to "travel",
    "📝" to "note", "🏠" to "home", "💰" to "money", "⭐" to "star", "🛒" to "groceries",
    "📱" to "phone", "💳" to "card", "🧾" to "receipt", "💧" to "water", "🔥" to "flame",
    "📺" to "tv", "🎵" to "music", "🛡" to "shield", "⛽" to "fuel", "🏍" to "bike",
    "👤" to "person", "👥" to "family", "👫" to "family", "👶" to "child", "💑" to "heart"
)
private val pickerHex = Regex("#[0-9a-fA-F]{6}")

private fun Rec.labelIconId() = str("icon").let { stored ->
    legacyLabelIcons[stored.replace("\uFE0F", "")] ?: stored.lowercase(java.util.Locale.ROOT)
}

internal fun Rec.librarySymbol(person: Boolean = false) =
    labelSymbols[labelIconId()] ?: if (person) "User" else "CategoryOther"
internal fun Rec.libraryTone() = str("color").takeIf(pickerHex::matches) ?: "purple"

@Composable
private fun Labels(vm: BuddyModel, kind: String) {
    val person = kind == "people"
    val title = if (person) "People" else "Categories"
    val noun = if (person) "person" else "category"
    val writable = vm.canWrite(kind)
    val custom = vm.rows(kind).sortedBy { it.str("name").lowercase() }
    val builtin = if (person) ledgerPeople(vm).filterKeys { it.startsWith("default-") }.values.toList()
        else defaultCategoryMarks.keys.toList()
    var editing by remember { mutableStateOf<Rec?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    Page(title, vm, action = {
        if (writable) SmallButton("Plus", "Add $noun") { editing = emptyMap() }
    }) {
        if (person) {
            Text("Person labels show who an expense was for. They don’t grant access to your records.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (custom.size > 5) CompactSearch("Find " + title.lowercase(), search, { search = it })
        Section("Custom", if (writable) "Add $noun" else "") { editing = emptyMap() }
        val matches = custom.filter { it.str("name").contains(search.trim(), true) }
        if (matches.isEmpty()) Text(
            if (custom.isNotEmpty()) "No matches." else if (person) "Add a name you’ll recognise."
            else "Create a category for your own routine.", color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        matches.forEach { row ->
            val public = vm.cloud && row.flag("isPublic")
            val hint = listOfNotNull(
                row.str("relationship").takeIf(String::isNotBlank),
                when {
                    public -> "Public · Manage on the web"
                    vm.profileId.isNotEmpty() -> "Shared profile"
                    else -> "Private"
                }
            ).joinToString(" · ")
            Item(row.librarySymbol(person), row.str("name"), hint, "", row.libraryTone(),
                if (writable && !public) ({ editing = row }) else null)
        }
        Section(if (person) "Built in" else "Standard categories")
        if (person) {
            val icons = listOf("User", "Heart", "Users", "Child", "User", "Users", "Users")
            builtin.forEachIndexed { index, name ->
                if (name.contains(search.trim(), true)) Item(icons.getOrElse(index) { "User" }, name, tone = "blue")
            }
        } else {
            StandardCategoryGrid(builtin.filter { it.contains(search.trim(), true) })
        }
    }
    editing?.let { initial ->
        LabelEditor(vm, kind, initial, builtin + custom.filter { it.str("id") != initial.str("id") }
            .map { it.str("name") }) { editing = null }
    }
}

@Composable
private fun StandardCategoryGrid(names: List<String>) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth >= 344.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.25f) 3 else 2
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (line in names.chunked(columns)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (name in line) {
                        val mark = categoryMark(name)
                        val (background, _) = itemColors(mark.tone)
                        Surface(
                            Modifier.weight(1f).fillMaxHeight(),
                            shape = RoundedCornerShape(20.dp), color = background
                        ) {
                            Column(
                                Modifier.heightIn(min = 94.dp).padding(horizontal = 7.dp, vertical = 9.dp),
                                verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CategoryBadge(mark, 42)
                                Text(name, style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                    }
                    repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun LabelEditor(vm: BuddyModel, kind: String, row: Rec, existing: List<String>, done: () -> Unit) {
    val person = kind == "people"
    val editing = row.str("id").isNotBlank()
    val noun = if (person) "person" else "category"
    var name by rememberSaveable { mutableStateOf(row.str("name")) }
    var relationship by rememberSaveable { mutableStateOf(row.str("relationship")) }
    val initialIcon = row.labelIconId().ifEmpty { if (person) "person" else "note" }
    var icon by rememberSaveable { mutableStateOf(initialIcon) }
    var color by rememberSaveable { mutableStateOf(row.str("color").ifEmpty { "#6245C6" }) }
    val duplicate = existing.any { it.equals(name.trim(), true) } && !row.str("name").equals(name.trim(), true)
    fun save(finish: () -> Unit) {
        val fields = buildMap<String, Any?> {
            if (editing) put("id", row.str("id"))
            put("name", name.trim())
            put("color", color)
            put("icon", row.str("icon").takeIf { editing && icon == initialIcon && it.isNotBlank() } ?: icon)
            if (person) put("relationship", relationship.trim())
        }
        vm.save(kind, fields, finish)
    }
    LedgerSheet((if (editing) "Edit " else "Add ") + noun, vm.busy, done) { finish ->
        Field(if (person) "Name" else "Category name", name, { name = it.take(100) })
        if (duplicate) Text("This label already exists.", color = MaterialTheme.colorScheme.error)
        if (person) Field("Relationship (optional)", relationship, { relationship = it.take(80) })
        Text("Icon", style = MaterialTheme.typography.titleSmall)
        val icons = if (person) labelSymbols.keys.take(6) else labelSymbols.keys.drop(4)
        for (line in icons.chunked(5)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                line.forEach { id ->
                    val checked = icon == id
                    IconButton(onClick = { icon = id }, modifier = Modifier.semantics {
                        contentDescription = id.replaceFirstChar(Char::uppercaseChar)
                        selected = checked
                    }.background(if (checked) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        RoundedCornerShape(16.dp))) {
                        if (person) Glyph(labelSymbols.getValue(id), 23)
                        else CategoryBadge(CategoryMark(labelSymbols.getValue(id), if (checked) color else "soft"))
                    }
                }
            }
        }
        Text("Colour", style = MaterialTheme.typography.titleSmall)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            labelColors.forEach { (hex, tone) ->
                IconButton(onClick = { color = hex }, modifier = Modifier.semantics {
                    contentDescription = tone; selected = color.equals(hex, true)
                }) {
                    Box(Modifier.size(34.dp).background(Color(hex.toColorInt()), CircleShape),
                        contentAlignment = Alignment.Center) {
                        if (hex.equals(color, true)) Glyph("Check", 20, Color.White)
                    }
                }
            }
        }
        Action("Save $noun", !vm.busy && name.isNotBlank() && !duplicate) {
            save(finish)
        }
        if (editing) LedgerRemove(vm, kind, row, "Remove $noun",
            "Existing expenses will keep their records. You won’t be able to select this label for new expenses.", done)
    }
}

private val frequencies = listOf("weekly", "bi-weekly", "monthly", "quarterly", "yearly")

@Composable
private fun Recurring(vm: BuddyModel) {
    val own = vm.rows("templates")
    val writable = vm.canWrite("templates")
    var editing by remember { mutableStateOf<Rec?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    fun open(row: Rec) { vm.addExpense = row.filterKeys { it in setOf("amount", "category", "description", "frequency") } }
    fun matches(row: Rec) = listOf("name", "category", "description").any { row.str(it).contains(query.trim(), true) }
    Page("Recurring", vm, action = {
        if (writable) SmallButton("Plus", "New template") { editing = emptyMap() }
    }) {
        Text("A template fills in an expense for you. Check the date and amount each time before saving.",
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Section("Your templates", if (writable) "Create" else "") { editing = emptyMap() }
        if (own.isEmpty()) Text("No saved templates yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        own.filter(::matches).forEach { template ->
            val mark = vm.categoryMark(template.str("category"))
            Panel(mark.tone) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    CategoryBadge(mark)
                    Text(template.str("name"), modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    if (writable) SmallButton("Pencil", "Edit " + template.str("name")) { editing = template }
                }
                Text(template.str("frequency").replaceFirstChar { it.uppercase() } + " · " + template.str("category"))
                Text(money(template.expensePaise), style = MaterialTheme.typography.headlineMedium)
                if (writable) Action("Use template") { open(template) }
            }
            Spacer(Modifier.height(10.dp))
        }
        Section("Ready to use")
        CompactSearch("Search templates", query, { query = it })
        val defaults = standardTemplates.filter(::matches)
        if (defaults.isEmpty()) Text("No matching suggestions.")
        defaults.forEach { t ->
            val (icon, tone) = vm.categoryMark(t.str("category"))
            Item(icon, t.str("name"), t.str("frequency").replaceFirstChar { it.uppercase() },
                money(t.expensePaise), tone, if (writable) ({ open(t) }) else null)
        }
    }
    editing?.let { template -> TemplateEditor(vm, template) { editing = null } }
}

@Composable
private fun TemplateEditor(vm: BuddyModel, template: Rec, done: () -> Unit) {
    val editing = template.str("id").isNotBlank()
    var name by rememberSaveable { mutableStateOf(template.str("name")) }
    var amount by rememberSaveable { mutableStateOf(if (editing) ledgerInput(template.expensePaise) else "") }
    var category by rememberSaveable { mutableStateOf(template.str("category").ifEmpty { "Food & Dining" }) }
    var frequency by rememberSaveable { mutableStateOf(template.str("frequency").ifBlank { "monthly" }) }
    var description by rememberSaveable { mutableStateOf(template.str("description")) }
    val paise = parsePaise(amount)
    LedgerSheet(if (editing) "Edit template" else "New template", vm.busy, done) { finish ->
        Field("Name", name, { name = it.take(100) })
        Field("Amount (₹)", amount, { amount = it }, true)
        if (amount.isNotBlank() && (paise == null || paise <= 0L)) Text("Enter a positive amount.", color = MaterialTheme.colorScheme.error)
        CategoryChoice(vm, category, (vm.categoryNames + category).distinct()) { category = it }
        Field("Note", description, { description = it.take(1000) })
        Choice("Frequency", frequency.replaceFirstChar { it.uppercase() }, frequencies.map { it.replaceFirstChar { c -> c.uppercase() } }) {
            frequency = it.lowercase()
        }
        Action("Save template", !vm.busy && name.isNotBlank() && paise != null && paise > 0) {
            if (paise != null) {
                val fields = buildMap<String, Any?> {
                    if (editing) put("id", template.str("id"))
                    put("name", name.trim()); put("category", category)
                    put("description", description.trim().ifEmpty { name.trim() })
                    put("amount", paise / 100.0); put("frequency", frequency)
                    put("isDefault", false)
                }
                vm.save("templates", fields, finish)
            }
        }
        if (editing) LedgerRemove(vm, "templates", template, "Remove template",
            "This won’t affect expenses already recorded.", done)
    }
}

// The default examples come from FinBuddy’s DEFAULT_RECURRING_TEMPLATES.
private fun example(name: String, amount: Int, category: String, description: String, frequency: String = "monthly"): Rec =
    mapOf("name" to name, "amount" to amount.toDouble(), "category" to category, "description" to description, "frequency" to frequency)

private val standardTemplates = listOf(
    example("House Rent", 25000, "Bills & Utilities", "Monthly house rent payment"),
    example("Electricity Bill", 2500, "Bills & Utilities", "Monthly electricity bill (MSEB/BESCOM)"),
    example("Water Bill", 800, "Bills & Utilities", "Municipal water supply bill"),
    example("LPG Cylinder", 1000, "Bills & Utilities", "LPG gas cylinder refill"),
    example("Society Maintenance", 3000, "Bills & Utilities", "Monthly society maintenance charges"),
    example("Mobile Recharge", 699, "Bills & Utilities", "Monthly mobile plan (Jio/Airtel)"),
    example("Broadband Internet", 999, "Bills & Utilities", "Monthly internet/wifi plan"),
    example("DTH/Cable TV", 350, "Entertainment", "DTH television subscription"),
    example("Netflix", 199, "Entertainment", "Netflix mobile subscription"),
    example("Disney+ Hotstar", 299, "Entertainment", "Disney+ Hotstar VIP plan"),
    example("Amazon Prime", 179, "Entertainment", "Amazon Prime monthly membership"),
    example("Spotify Premium", 119, "Entertainment", "Spotify Premium music subscription"),
    example("YouTube Premium", 129, "Entertainment", "YouTube Premium subscription"),
    example("Gym Membership", 2000, "Healthcare", "Monthly gym membership fees"),
    example("Health Insurance", 2500, "Healthcare", "Monthly health insurance premium"),
    example("Petrol/Fuel", 5000, "Transportation", "Monthly petrol/fuel expense"),
    example("Car EMI", 15000, "Transportation", "Monthly car loan EMI"),
    example("Bike EMI", 4000, "Transportation", "Monthly bike loan EMI"),
    example("Vehicle Insurance", 1200, "Transportation", "Monthly vehicle insurance premium"),
    example("School Fees", 8000, "Education", "Monthly school fees"),
    example("Tuition Classes", 5000, "Education", "Monthly tuition fees"),
    example("Daily Milk", 1800, "Food & Dining", "Monthly milk delivery"),
    example("Grocery Delivery", 2000, "Food & Dining", "Monthly grocery delivery (Grofers/BigBasket)"),
    example("Home Loan EMI", 35000, "Bills & Utilities", "Monthly home loan EMI"),
    example("Personal Loan EMI", 8000, "Bills & Utilities", "Monthly personal loan EMI"),
    example("Credit Card Bill", 12000, "Bills & Utilities", "Monthly credit card payment"),
    example("Property Tax", 5000, "Bills & Utilities", "Quarterly property tax payment", "quarterly"),
    example("Life Insurance Premium", 24000, "Healthcare", "Annual life insurance premium", "yearly"),
    example("Income Tax", 50000, "Bills & Utilities", "Annual income tax payment", "yearly"),
)
