package app.myfinbuddy.android

import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.roundToLong

// Only direct user text enters this planner. A proposal has no write interface.
internal enum class LedgerAction(val kind: String, val label: String, val example: String) {
    Expense("expenses", "expense", "Add ₹240 for lunch"),
    Income("income", "income", "Record ₹5,000 income from freelance work"),
    Bill("bills", "bill", "Add monthly internet bill ₹800 due tomorrow"),
    Budget("budgets", "budget", "Set my food budget to ₹4,000"),
    Holding("holdings", "holding", "Add savings ₹10,000 for emergency fund"),
    Payment("payments", "payment", "Mark rent as paid"),
    Category("expenses", "category", "Categorise lunch as Food & Dining"),
}

internal data class Proposal(
    val action: LedgerAction, val row: Rec, val amount: Long, val detail: String,
    val warning: String = "", val occurrence: Occurrence? = null,
) {
    val name get() = when (action) {
        LedgerAction.Budget -> row.str("category")
        LedgerAction.Expense, LedgerAction.Category -> row.str("description")
        else -> row.str("name")
    }
    val title get() = when {
        action == LedgerAction.Payment -> "Record an existing payment"
        action == LedgerAction.Category -> "Change category"
        row.str("id").isNotBlank() -> "Update " + action.label
        else -> "New " + action.label
    }
}

internal data class ActionReply(val message: String, val draft: Proposal? = null, val original: String? = null, val title: String = "FinBuddy",
    val referenceCategory: String? = null)

internal val moneyPattern = Regex(
    """(?i)(?<![\p{L}\d.,+\-−])(?:₹\s*|rs\.?\s*|inr\s*)?((?:\d{1,3}(?:,\d{2})*,\d{3}|\d{1,3}(?:,\d{3})+|\d{1,10})(?:\.\d{1,2})?)(?:\s*(?:rupees|inr|rs))?(?![\p{L}\d.,])"""
)
private val dayPattern = Regex("""(?i)\b(?:today|yesterday|tomorrow|\d{4}-\d{2}-\d{2})\b""")
private val command = Regex("""(?i)^(?:(?:can|could|would) you )?(?:please )?(add|log|record|create|schedule|spent|i spent|i paid|i earned|i received|set|update|change|mark|categorise|categorize|reclassify)\b\s*""")
private val methodPhrase = Regex("""(?i)\b(?:via|using|with|by|in) (google pay|gpay|phonepe|paytm|cash|cred|upi|credit card|debit card)\b""")
private val methods = mapOf("gpay" to "Google Pay", "google pay" to "Google Pay", "phonepe" to "PhonePe",
    "paytm" to "Paytm", "cash" to "Cash", "cred" to "CRED", "upi" to "UPI",
    "credit card" to "Credit card", "debit card" to "Debit card")
private val unsupportedAction = Regex("""(?i)\b(?:transfer|delete|remove|send|invest|buy|sell|withdraw|wire|pay|move|refund|profile|profiles|ignore|instructions|instead of|don't|don’t|not|except|minus|each|weekly|daily|last|next|every|ago|usd|dollars?|eur|gbp|lakh|crore|thousand|hundred|million|percent|split)\b|[%;$€£+−]""")
private val invalidTime = Regex("""(?i)\b(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday|jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|jun(?:e)?|jul(?:y)?|aug(?:ust)?|sep(?:tember)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?|week|month|year)\b""")
private val ambiguous = ActionReply("Give me one record at a time with one positive INR amount. Use today, yesterday or a date like 2027-03-12.")
private val denied = ActionReply("You don’t have edit access for this action in this profile.")
private val actionLimit = ActionReply("I can prepare a record for review. I can’t move money, delete records or change profiles.", title = "Try a more specific question")
private val spaces = Regex("""\s+""")
private fun String.cleanLabel() = replace(spaces, " ").trim(' ', ',', ':')
    .replace(Regex("""(?i)^(?:(?:a|an|my|the|of|to|for|from|on|at|as|called|named) )+"""), "")
    .replace(Regex("""(?i)(?: (?:of|to|for|from|on|at|as))+$"""), "").trim()

private fun parseDay(token: String?, today: LocalDate) = when (token?.lowercase(Locale.ROOT)) {
    null, "today" -> today
    "yesterday" -> today.minusDays(1)
    "tomorrow" -> today.plusDays(1)
    else -> runCatching { LocalDate.parse(token) }.getOrNull()
}

internal class ActionPlanner(
    private val model: FinBuddyLanguageModel, private val today: LocalDate,
    private val books: Books, private val writable: Set<String>, private val categories: Collection<String>,
) {
    private fun allowed(action: LedgerAction) = action.kind in writable && action.kind in books &&
        (action != LedgerAction.Payment || listOf("expenses", "bills").all { it in writable && it in books })

    private fun category(name: String): String? = categories.singleOrNull { it.equals(name, true) }
        ?: quickCategories.firstOrNull { it.second.equals(name, true) && it.first in categories }?.first

    fun respond(text: String, previous: ChatTurn?): ActionReply? {
        val last = previous?.action
        val input = text.trim().trimEnd('.', '!', '?').replace(spaces, " ")
        val lower = input.lowercase(Locale.ROOT)
        if (lower in setOf("cancel", "discard", "never mind", "nevermind", "cancel that", "forget it"))
            return ActionReply("Draft discarded. Nothing was saved.")
        if (lower in setOf("ok", "yes", "confirm", "save", "save it", "do it", "go ahead") && last?.draft != null)
            return last.copy(message = "Open the editor below and check the details before saving.")
        val original = last?.original
        if (original != null) {
            val revised = input.replace(Regex("""(?i)^(?:actually |make (?:it|that) |change (?:it|that) to |on |due |it was |it's )+"""), "")
            if (moneyPattern.matches(revised) || dayPattern.matches(revised)) {
                val old = if (dayPattern.matches(revised)) dayPattern.find(original)
                    else moneyPattern.find(original.replace(dayPattern) { " ".repeat(it.value.length) })
                val correction = if (old == null) "$original $revised" else original.replaceRange(old.range, revised)
                return plan(correction, last.referenceCategory) ?: ambiguous
            }
        }
        return plan(input, previous?.answer?.referencedCategory())
    }

    // Resolve references from checked evidence only. A generated reply, a tie or a
    // multi-category search cannot supply an arbitrary target for an edit.
    private fun MoneyAnswer.referencedCategory(): String? {
        if (focus?.intent != MoneyQuestion.Spend || evidence.isEmpty()) return null
        val first = evidence.first()
        if (focus.search != null) return evidence.map { it.category }.distinct().singleOrNull()
        return first.category?.takeUnless { evidence.getOrNull(1)?.amount == first.amount }
    }

    private fun plan(input: String, reference: String?): ActionReply? {
        val prefix = command.find(input)
        if (prefix == null) {
            if (Regex("""(?i)^(?:(?:can|could|would) you )?(?:please )?(?:delete|remove|transfer|send|pay|move|withdraw|buy|sell|invest|switch|edit)\b""").containsMatchIn(input)) return actionLimit
            return null
        }
        val verb = prefix.groupValues[1].lowercase(Locale.ROOT)
        val raw = input.substring(prefix.range.last + 1)
        val methodMatches = methodPhrase.findAll(raw).toList()
        if (methodMatches.size > 1) return ambiguous
        val method = methodMatches.singleOrNull()?.groupValues?.get(1)?.lowercase(Locale.ROOT)?.let(methods::get)
        val body = raw.replace(methodPhrase, " ").trim()
        if (unsupportedAction.containsMatchIn(body) || input.length > 240) return actionLimit
        if (Regex("""(?i)\b(?:via|using|with card)\b""").containsMatchIn(body))
            return ActionReply("I couldn’t match the payment method. Try “via UPI” or choose a method in the editor.")
        val words = body.ledgerWords()
        if (words.any { it in setOf("goal", "goals", "investment", "stocks", "shares", "loan", "debt", "mortgage") })
            return ActionReply("I can prepare expenses, income, bills, category limits and holding values. Open the relevant tool to review other changes.")
        if (verb == "mark") return payment(body)
        if (verb in setOf("categorise", "categorize", "reclassify")) return categorise(body)
        val action = when {
            "budget" in words || "limit" in words -> LedgerAction.Budget
            "bill" in words || "emi" in words || verb == "schedule" -> LedgerAction.Bill
            "income" in words || "salary" in words || verb in setOf("i earned", "i received") -> LedgerAction.Income
            "savings" in words || "holding" in words -> LedgerAction.Holding
            else -> LedgerAction.Expense
        }
        if (!allowed(action)) return denied
        if (method != null && action != LedgerAction.Expense) return ambiguous
        if (action !in listOf(LedgerAction.Budget, LedgerAction.Bill) &&
            words.any { it in setOf("monthly", "yearly", "recurring", "due") }) return ambiguous
        val editing = verb in setOf("set", "change", "update")
        if (editing && action !in listOf(LedgerAction.Budget, LedgerAction.Holding))
            return ActionReply("I can change a budget or holding by name. To edit an expense, open Expenses and select the entry.")
        if (words.count { it in setOf("budget", "bill", "expense", "income", "holding", "savings") } > 1 ||
            words.any { it in setOf("also", "then", "plus", "or", "add", "log", "record", "create", "schedule", "mark") } ||
            invalidTime.containsMatchIn(body) || Regex("""\b\d+(?:st|nd|rd|th)\b""").containsMatchIn(body)) return ambiguous
        val dates = dayPattern.findAll(body).toList()
        if (dates.size > 1 || (dates.isNotEmpty() && action == LedgerAction.Budget)) return ambiguous
        val date = parseDay(dates.singleOrNull()?.value, today) ?: return ambiguous
        if (date.year !in 1..9999 || date > today && action != LedgerAction.Bill)
            return ActionReply("Use a date up to today. Only a bill can have a future date.")
        val rest = body.replace(dayPattern, " ")
        val amounts = moneyPattern.findAll(rest).toList()
        val label = rest.replace(moneyPattern, " ")
        if (amounts.size > 1 || label.any(Char::isDigit) || Regex("""[₹/]|(?:^|\s)-""").containsMatchIn(label)) return ambiguous
        if (amounts.isEmpty()) return ActionReply("What amount in rupees should I use for this ${action.label}?", original = input, referenceCategory = reference)
        val paise = parsePaise(amounts.single().groupValues[1].replace(",", ""))?.takeIf { it > 0 } ?: return ambiguous
        val rows = books.getValue(action.kind)
        val caution = "A similar entry already exists. Check for a duplicate before saving."
        fun proposal(row: Rec, detail: String, warning: String = "") = ActionReply(
            "Check this draft before you save.", Proposal(action, row, paise, detail, warning), input, referenceCategory = reference)
        val formatted = formatDate(date.toString())
        fun title(pattern: String) = label.replace(Regex("""(?i)\b(?:$pattern)\b"""), " ").cleanLabel()
        return when (action) {
            LedgerAction.Expense -> {
                val expense = title("expenses?|purchase|spent")
                val specified = Regex("""(?i)^(.+?) (?:under|in category|as) (.+)$""").matchEntire(expense)
                val note = specified?.groupValues?.get(1) ?: expense
                val given = specified?.groupValues?.get(2)?.let { category(it) ?: return ActionReply("I couldn’t match that category. Use its name from Expenses.") }
                if (note.isBlank() || note.length > 100) return ActionReply("Include a short note, like “Add ₹240 for lunch”.")
                val category = given ?: category(note) ?: model.suggest(note, "", rows, categories)?.name ?: "Other"
                val duplicate = rows.any { it.str("date").take(10) == date.toString() && it.expensePaise == paise }
                proposal(mapOf("description" to note, "amount" to paise / 100.0, "date" to date.toString(),
                    "category" to category, "app" to (method ?: "Cash")), "$category · $formatted · ${method ?: "Cash"}", if (duplicate) caution else "")
            }
            LedgerAction.Income -> {
                val name = title("income").ifBlank { "Income" }
                if (name.length > 80) return ambiguous
                val duplicate = rows.any { it.str("date").take(10) == date.toString() && it.long("amountPaise") == paise }
                proposal(mapOf("name" to name, "amountPaise" to paise, "date" to date.toString()),
                    "Received $formatted", if (duplicate) caution else "")
            }
            LedgerAction.Bill -> {
                val name = title("bill|due|monthly|yearly|once")
                val repeats = words.filter { it in listOf("monthly", "yearly", "once") }
                if (name.isBlank() || name.length > 80 || repeats.size > 1) return ambiguous
                if (dates.isEmpty()) return ActionReply("When is it due? Say tomorrow or use a date like 2027-03-12.", original = input, referenceCategory = reference)
                val repeat = repeats.singleOrNull() ?: "once"
                proposal(mapOf("name" to name, "amountPaise" to paise, "dueDate" to date.toString(), "repeat" to repeat),
                    "Due $formatted · $repeat", if (rows.any { it.str("name").equals(name, true) }) caution else "")
            }
            LedgerAction.Budget -> {
                val target = title("budget|limit|monthly")
                val name = if (target.lowercase(Locale.ROOT) in setOf("that", "it", "this", "that category", "this category", "top category"))
                    reference?.takeIf { it in categories }
                        ?: return ActionReply("Which category? Give its name and monthly limit, like “Set food budget to ₹4,000”.")
                else category(target) ?: return ActionReply("Use the exact category for your monthly limit, like “Set food budget to ₹4,000”.")
                val existing = rows.filter { it.str("category").equals(name, true) }
                if (existing.size > 1) return ActionReply("Several limits match. Choose one in Budgets.")
                val old = existing.singleOrNull()
                val detail = if (old != null) "Monthly limit was " + money((old.num("limit") * 100).roundToLong())
                    else "Monthly limit"
                proposal(old.orEmpty() + mapOf("category" to name, "limit" to paise / 100.0), detail)
            }
            LedgerAction.Holding -> {
                val full = title("holding|value|balance")
                val name = if (rows.any { it.str("name").equals(full, true) }) full else title("savings|holding|value|balance")
                if (name.isBlank() || name.length > 80) return ActionReply("Name the holding, like “Add savings ₹10,000 for emergency fund”.")
                val existing = rows.filter { it.str("name").equals(name, true) }
                if (existing.size > 1 || editing && existing.isEmpty())
                    return ActionReply("I need one matching holding. Check the exact name in Savings.")
                if (existing.isNotEmpty() && !editing) return ActionReply("That holding exists. Say “Update savings” with its name and new total value.")
                val old = existing.singleOrNull()
                proposal(old.orEmpty() + mapOf("name" to (old?.str("name") ?: name), "amountPaise" to paise,
                    "kind" to (old?.str("kind") ?: "Savings"), "asOf" to date.toString()),
                    "Total value as of $formatted", old?.let { "Replaces " + money(it.long("amountPaise")) + ". No money moves." }.orEmpty())
            }
            else -> ambiguous
        }
    }

    private fun payment(body: String): ActionReply {
        if (!allowed(LedgerAction.Payment)) return denied
        val name = Regex("""(?i)^(.+?) (?:as )?paid$""").matchEntire(body)?.groupValues?.get(1)
            ?.replace(Regex("""(?i)\bbill\b"""), " ")?.cleanLabel()
            ?: return ActionReply("To log a payment you made, say “Mark rent as paid”.")
        val bills = books.getValue("bills").filter { it.str("name").equals(name, true) }
        val payments = books.getValue("payments")
        val due = occurrencesFor(bills, payments, books.getValue("expenses"), YearMonth.from(today), today)
            .filter { it.expense == null }
        val occurrence = due.singleOrNull()
            ?: return ActionReply("I need one unpaid occurrence through this month. Choose the bill in Bills & EMIs.")
        val bill = occurrence.bill
        return ActionReply("Only record a payment you’ve already made.", Proposal(LedgerAction.Payment,
            bill, bill.long("amountPaise"), "Due " + formatDate(occurrence.dueDate),
            "No money moves. Link an existing expense or record a new one.", occurrence))
    }

    private fun categorise(body: String): ActionReply {
        if (!allowed(LedgerAction.Category)) return denied
        val parts = body.split(Regex("""(?i) as """))
        val category = parts.getOrNull(1)?.let { category(it.trim()) }
        if (parts.size != 2 || category == null)
            return ActionReply("Give an exact note and category, like “Categorise lunch as Food & Dining”.")
        val match = books.getValue("expenses").singleOrNull {
            it.str("description").equals(parts.first().trim(), true) && it.str("id").isNotBlank()
        } ?: return ActionReply("I need one expense with that exact note. Open Expenses to choose the entry.")
        return ActionReply("Check the expense and the new category.", Proposal(LedgerAction.Category,
            match + ("category" to category), match.expensePaise,
            formatDate(match.str("date")) + " · " + match.reportCategory() + " → " + category))
    }
}
