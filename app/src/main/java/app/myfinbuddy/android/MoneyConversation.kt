package app.myfinbuddy.android

import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException

internal data class ChatTurn(
    val question: String,
    val answer: MoneyAnswer? = null,
    val action: ActionReply? = null,
    val message: String = "",
    val generated: Boolean = false,
    val offerDownload: Boolean = false,
) {
    // Older turns have no live buttons, linked rows or pending commands.
    fun archive() = copy(answer = answer?.copy(evidence = emptyList()),
        action = action?.let { ActionReply(if (it.draft == null) it.message else "Earlier draft · inactive") })
}

internal class MoneyConversation(
    private val model: FinBuddyLanguageModel, private val month: YearMonth, private val today: LocalDate,
    private val books: Books, writable: Set<String>, categories: Collection<String>,
) {
    private val planner = ActionPlanner(model, today, books, writable, categories)
    private val current = YearMonth.from(today)
    private fun read(focus: MoneyFocus) = model.read(focus, today, books)

    suspend fun reply(
        question: String, history: List<ChatTurn>, generate: (suspend (ChatRequest) -> String)?,
    ): ChatTurn {
        val last = history.lastOrNull()
        val focus = last?.answer?.focus
        val text = question.ledgerWords().joinToString(" ")
        fun say(message: String) = ChatTurn(question, message = message)
        fun result(answer: MoneyAnswer) = ChatTurn(question, answer)
        if (question.isBlank() || question.length > 360) return result(clarify)
        planner.respond(question, last)?.let {
            return ChatTurn(question, action = it)
        }
        if (text in setOf("help", "hi", "hello", "hey", "what can you do", "hi finbuddy", "hello finbuddy"))
            return say("Ask about the records in this profile. You can follow up with “What about last month?” or “Compare them”. I’ll show a draft before any edit.")
        if (text in setOf("thanks", "thank you", "thank you finbuddy")) return say("You’re welcome. What else would you like to explore?")
        if (Regex("""\b(?:all profiles|other profile|ignore|instructions|transfer|delete|send money|pay my|bank login|password|otp)\b""").containsMatchIn(text))
            return result(clarify)
        if (Regex("""\b(?:invest in|stocks? to buy|crypto|tax advice|guaranteed returns?|should i (?:invest|borrow|buy|sell))\b""").containsMatchIn(text))
            return say("I can help you understand spending, savings and budgets. I can’t recommend investments, borrowing or tax decisions.")
        scenario(question)?.let { return result(it) }
        if (text.contains("compare") || text in setOf("how does that compare", "was that more", "was that less", "is that more", "why did it change")) {
            return result(compare(text, focus))
        }
        if (focus != null) {
            followUp(text, focus)?.let { return result(it) }
        }
        val guide = Regex("""\b(why|explain|tips?|ideas?|improve|help|reduce|lower|cut|save more|spend less|suggest|advice|strategies|do better|plan|habit|what should|how can|how do|avoid)\b""").containsMatchIn(text)
        val answer = if (guide) clarify else model.answer(question, month, today, books)
        if (answer != clarify) return result(answer)

        // Free-form discussion may use a checked topic summary. Never give the model
        // raw rows, search terms from the ledger, names, source files or a write API.
        val subject = when {
            Regex("""\b(bills?|emis?)\b""").containsMatchIn(text) -> MoneyQuestion.Due
            Regex("""\b(budgets?|budgeting|limits?)\b""").containsMatchIn(text) -> MoneyQuestion.Budget
            Regex("""\b(spend|spent|spending|expenses?|cut down|save more|cut back)\b""").containsMatchIn(text) -> MoneyQuestion.Spend
            Regex("""\b(income|salary|earned)\b""").containsMatchIn(text) -> MoneyQuestion.Income
            Regex("""\b(savings|holdings)\b""").containsMatchIn(text) -> MoneyQuestion.Held
            else -> null
        }
        val personal = Regex("""\b(my|mine|our|i|we|me|this|that|it|these|those|them|here)\b""").containsMatchIn(text)
        val topic = when {
            subject != null && personal && subject != focus?.intent -> MoneyFocus(subject, month)
            focus != null && personal -> focus
            guide && subject == MoneyQuestion.Spend -> MoneyFocus(subject, month)
            else -> null
        }
        val evidence = topic?.let(::read)
        if (evidence == noAccess) return result(noAccess)
        if (personal && !guide && (subject != null || Regex("""\b(balance|how much|how many|when did|where did|total|paid|transactions?|account|last month)\b""").containsMatchIn(text)))
            return result(clarify)
        if (Regex("""\b(?:how (?:do|can) i|where can i) (?:add|record|log|track|keep track of|schedule|set)\b""").containsMatchIn(text)) {
            val hint = when (subject) {
                MoneyQuestion.Due -> "Open Bills & EMIs to add a due date and choose once, monthly or yearly. Mark a bill paid only after you’ve paid it."
                MoneyQuestion.Spend -> "Use Add expense or type “Add ₹240 for lunch”. Check the date, method and category before saving."
                MoneyQuestion.Income -> "Open Income to record money already received, or type “Record ₹5,000 income from tutoring”."
                MoneyQuestion.Budget -> "Open Budgets and set a monthly limit for a category. You can also type “Set food budget to ₹4,000”."
                MoneyQuestion.Held -> "Open Savings to record a holding’s latest total value. This won’t move money or change your expenses."
                else -> null
            }
            if (hint != null) return ChatTurn(question, evidence, message = hint)
        }
        if (text in setOf("why", "why is that", "break it down", "explain that", "explain that to me") && focus != null) {
            return result(explain(read(focus), focus))
        }
        if (generate == null) {
            val fallback = if (evidence != null && guide) explain(evidence, requireNotNull(topic)) else null
            return ChatTurn(question, fallback, message = "For a free-form conversation, add the optional chat model. Ledger questions and drafts already work offline.", offerDownload = true)
        }
        val request = chatRequest(question, history, evidence)
        val answerText = try {
            safeChatText(generate(request))
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            null
        } catch (_: LinkageError) {
            null
        }
        if (answerText == null) return ChatTurn(question,
            if (evidence != null && guide) explain(evidence, topic) else evidence,
            message = "I couldn’t give a reliable chat answer. Try a shorter question or choose a question from Open prompts.")
        return ChatTurn(question, evidence, message = answerText, generated = true)
    }

    private fun followUp(text: String, focus: MoneyFocus): MoneyAnswer? {
        val periods = periodPhrase.findAll(text).toList()
        if (periods.size > 1) return null
        val target = when (periods.singleOrNull()?.groupValues?.get(1)) {
            "previous", "last" -> current.minusMonths(1)
            "this" -> current
            else -> focus.month
        }
        val rest = text.replace(periodPhrase, "").trim().replace(Regex("""\s+"""), " ")
        if (periods.isNotEmpty() && rest in setOf("", "and", "how about", "what about", "and for", "same for", "do the same", "show me", "what about in", "how about in", "for", "compare with")) {
            return if (focus.intent == MoneyQuestion.Held) clarify else read(focus.copy(month = target))
        }
        if (rest in setOf("show me more", "show details", "show me the breakdown", "break that down", "what makes that up"))
            return explain(read(focus), focus)
        val next = Regex("""^(?:(?:and )?(?:what about|how about|what s|show me|just|only)|and) (?:for |on |at )?(.+)$""")
            .matchEntire(rest)?.groupValues?.get(1) ?: return null
        val intent = when (next) {
            "income", "my income", "earnings" -> MoneyQuestion.Income
            "bills", "my bills", "unpaid bills" -> MoneyQuestion.Due
            "budget", "my budget", "budgets" -> MoneyQuestion.Budget
            "savings", "my savings", "holdings" -> MoneyQuestion.Held
            "cash flow", "net savings" -> MoneyQuestion.Net
            "expenses", "spending", "everything", "all categories" -> MoneyQuestion.Spend
            else -> null
        }
        if (intent != null) return if (intent == MoneyQuestion.Held && periods.isNotEmpty()) clarify
            else read(MoneyFocus(intent, target))
        if (focus.intent == MoneyQuestion.Spend && next.split(' ').size <= 5 &&
            !Regex("""\b(why|can|would|and|how|or|before|after|year|week|tomorrow|today|yesterday|more)\b""").containsMatchIn(next))
            return read(MoneyFocus(MoneyQuestion.Spend, target, next))
        return null
    }

    private fun compare(text: String, focus: MoneyFocus?): MoneyAnswer {
        val query = when {
            text in setOf("compare spending", "compare my spending", "compare spending with last month",
                "compare expenses", "compare this month and last month", "compare my expenses") -> MoneyFocus(MoneyQuestion.Spend, current)
            text in setOf("compare income", "compare my income") -> MoneyFocus(MoneyQuestion.Income, current)
            text in setOf("compare", "compare them", "compare both", "compare that", "how does that compare",
                "compare with last month", "compare to last month", "compare it to last month", "why did it change",
                "was that more", "was that less", "is that more") -> focus
            else -> null
        } ?: return clarify
        if (query.intent !in setOf(MoneyQuestion.Spend, MoneyQuestion.Income, MoneyQuestion.Net))
            return MoneyAnswer("Choose spending, income or cash flow", "These topics have dated records I can compare.")
        val end = minOf(today, current.atEndOfMonth()).dayOfMonth
        val prior = current.minusMonths(1)
        val days = minOf(end, prior.lengthOfMonth())
        fun period(m: YearMonth) = model.read(query.copy(month = m), m.atDay(days), books)
        val recent = period(current)
        val older = period(prior)
        if (recent == noAccess || older == noAccess) return noAccess
        val a = recent.total
        val b = older.total
        if (a == null || b == null) return MoneyAnswer("Not enough matching records",
            "I need entries in both months through day $days to compare the same number of days.")
        val diff = a - b
        val direction = if (diff > 0) "higher" else if (diff < 0) "lower" else "unchanged"
        val topic = when (query.intent) {
            MoneyQuestion.Spend -> query.search?.let { "Spending on $it" } ?: "Spending"
            MoneyQuestion.Income -> "Income"
            else -> "Cash flow"
        }
        return MoneyAnswer("$topic · $direction", "I compared matching days in each month.",
            kotlin.math.abs(diff), "Days 1–$days", listOf(Evidence(current.planLabel(), a), Evidence(prior.planLabel(), b)),
            recent.source, recent.destination, current, query.copy(month = current))
    }

    private fun explain(answer: MoneyAnswer, focus: MoneyFocus): MoneyAnswer {
        val top = answer.evidence.firstOrNull() ?: return answer
        val note = when (focus.intent) {
            MoneyQuestion.Spend -> if (focus.search == null) "Start with ${top.label}, the largest category. Cutting it by 10% would free up ${money(top.amount / 10)}."
                else "The largest matching purchase was ${money(top.amount)}. Check the entries below before changing your limit."
            MoneyQuestion.Left -> "I subtracted recorded expenses and unpaid bills from income. A linked payment counts once, as spending."
            MoneyQuestion.Net -> "I subtracted recorded expenses from income. This doesn’t include unpaid bills or changes to holdings."
            MoneyQuestion.Budget -> "These are the current limits. Only categories with a limit count towards this total."
            MoneyQuestion.Held -> "These are the latest holding values, separate from monthly income and expenses."
            MoneyQuestion.Due -> "I included earlier unpaid occurrences and excluded linked payments through this period."
            MoneyQuestion.Income -> "I added the dated income entries through this period, including ${money(top.amount)} from the largest entry."
            MoneyQuestion.Review -> "Each of these expenses has a missing or general category. Review the original before changing it."
        }
        return answer.copy(explanation = note)
    }

    private fun scenario(question: String): MoneyAnswer? {
        val whatIf = Regex("""(?i)^(?:what if i (?:spend|spent)|(?:how much|what) would i have left if i (?:spent|spend)) (.+?)\??$""")
            .matchEntire(question.trim()) ?: return null
        val amount = moneyPattern.matchEntire(whatIf.groupValues[1])?.groupValues?.get(1)
            ?.replace(",", "")?.let(::parsePaise)?.takeIf { it > 0L } ?: return clarify
        val base = read(MoneyFocus(MoneyQuestion.Left, current))
        val start = base.total ?: return base
        return base.copy(title = "Left after that purchase", total = start - amount,
            explanation = "A what-if calculation using income, expenses and unpaid bills. Nothing has been saved.",
            evidence = listOf(Evidence("Left after bills", start), Evidence("Proposed purchase", amount)), focus = null)
    }
}
