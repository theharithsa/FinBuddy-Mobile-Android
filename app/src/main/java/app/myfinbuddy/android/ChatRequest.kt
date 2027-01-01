package app.myfinbuddy.android

internal data class ChatRequest(
    val question: String, val history: List<Pair<String, String>>, val facts: String,
) {
    val instructions: String get() =
        "You are FinBuddy, a friendly money coach. Answer the latest message in two short sentences. " +
        "Use plain English. Discuss habits and concepts. Never invent personal facts or amounts. " +
        "Do not quote figures, give investment recommendations or claim to change records. " +
        "You cannot access accounts, move funds or take actions. " + facts
}

// ChatML markers are never passed through to the model template. No custom labels or
// free-text records are included. Only the user may type a name into a conversation.
private fun String.chatText(limit: Int) =
    replace(Regex("""[<>|\p{Cc}]"""), " ").replace(Regex("""\s+"""), " ").trim().take(limit)

private fun MoneyAnswer.chatFacts(): String {
    val topic = focus?.intent ?: return ""
    if (total == null) return "There is insufficient evidence for this topic."
    val largest = evidence.firstOrNull()?.category?.takeIf { it in defaultCategoryMarks }
    return when (topic) {
        MoneyQuestion.Spend -> when {
            focus.search != null -> "The user is reviewing a filtered group of purchases."
            largest != null -> "Their leading spending category is $largest. Suggest a practical habit for it."
            else -> "The user is reviewing their purchases."
        }
        MoneyQuestion.Due -> if (total == 0L) "No bills are due in this view." else "There are outstanding scheduled bills."
        MoneyQuestion.Budget -> if (title == "Over total budget") "Spending exceeds the combined limits." else "Spending is within the combined limits."
        MoneyQuestion.Left, MoneyQuestion.Net -> if (total < 0L) "The selected cash flow is negative." else "The selected cash flow is nonnegative."
        MoneyQuestion.Income -> "The user is reviewing received income."
        MoneyQuestion.Held -> "The user is reviewing holding balances, separate from cash flow."
        MoneyQuestion.Review -> "The user is reviewing expense categories."
    }
}

internal fun chatRequest(question: String, history: List<ChatTurn>, answer: MoneyAnswer?): ChatRequest {
    val previous = history.takeLast(2).mapNotNull { turn ->
        val reply = if (turn.generated) turn.message else turn.answer?.chatFacts().orEmpty()
        if (reply.isBlank() || turn.action != null) null else turn.question.chatText(120) to reply.chatText(220)
    }
    return ChatRequest(question.chatText(360), previous, answer?.chatFacts().orEmpty())
}

// Never convert generated text into a draft. Suppress unsupported numbers, links, claims
// that an action was taken, tool syntax and incomplete reasoning before rendering plain text.
internal fun safeChatText(raw: String): String? {
    val text = raw.trim().removePrefix("<think></think>").trim()
        .replace(Regex("""(?m)^\s*\d+[.)]\s*"""), "• ").replace("**", "")
    if (text.length !in 4..900 ||
        Regex("""(?i)[<>{}]|https?://|www\.|\b(?:otp|password|credentials|guaranteed|successfully|done|i(?:'ve| have| just| will|’ve)? (?:added|saved|updated|recorded|sent|paid|deleted|changed|scheduled|transferred|logged|created|can access)|(?:was|been|is) (?:paid|added|saved|recorded|updated|transferred|deleted|created))\b""").containsMatchIn(text)) return null
    // Keep complete opening sentences only. Never excise a number from a sentence
    // or show a conclusion which depended on an unverified numeric premise.
    return text.split(Regex("""(?<=[.!?])\s+""")).take(2)
        .takeWhile { sentence ->
            sentence.lastOrNull() in listOf('.', '!', '?') &&
                sentence.none { it.isDigit() || it in "₹$€£%¥" }
        }.joinToString(" ").takeIf { it.length >= 8 }
}
