package app.myfinbuddy.android

import android.content.Context
import java.io.DataInputStream
import java.io.InputStream
import java.util.Locale
import kotlin.math.exp
import kotlin.math.tanh

/**
 * CPU inference for tools/assistant/train.py. The only process-wide object is the
 * read-only model. Each request owns a fresh hidden state, including after rotation.
 */
internal class FinBuddyLanguageModel(input: InputStream) {
    private val tokens: List<String>
    private val ids: Map<String, Int>
    private val hidden: Int
    private val responses: Map<String, String>
    private val inputs: FloatArray
    private val recurrent: FloatArray
    private val bias: FloatArray
    private val output: FloatArray
    private val offset: FloatArray

    init {
        DataInputStream(input.buffered()).use { stream ->
            fun int(max: Int) = stream.readInt().also { require(it in 1..max) }
            fun string() = ByteArray(int(512)).also(stream::readFully).decodeToString()
            fun weights(count: Int) = FloatArray(count) { stream.readFloat() }
            require(stream.readInt() == 0x46424731) // FBG1
            val n = int(2048)
            hidden = int(128)
            tokens = List(n) { string() }
            ids = tokens.withIndex().associate { it.value to it.index }
            responses = List(int(64)) { string() to string() }.toMap()
            inputs = weights(n * 3 * hidden)
            recurrent = weights(3 * hidden * hidden)
            bias = weights(3 * hidden)
            output = weights(n * hidden)
            offset = weights(n)
            require(stream.read() == -1)
        }
    }

    companion object {
        @Volatile private var bundled: FinBuddyLanguageModel? = null
        fun load(context: Context): FinBuddyLanguageModel =
            bundled ?: synchronized(this) {
                bundled ?: FinBuddyLanguageModel(context.assets.open("finbuddy.gru")).also { bundled = it }
            }
    }

    private inner class Decoder {
        private val state = FloatArray(hidden)
        private val gates = FloatArray(3 * hidden)
        private val scores = FloatArray(tokens.size)

        private fun project(matrix: FloatArray, adds: FloatArray, target: FloatArray) {
            var pos = 0
            for (i in target.indices) {
                var sum = adds[i]
                for (v in state) sum += matrix[pos++] * v
                target[i] = sum
            }
        }

        fun read(word: String) {
            val start = (ids[word] ?: ids.getValue("<unk>")) * 3 * hidden
            project(recurrent, bias, gates)
            for (i in state.indices) {
                val reset = sigmoid(inputs[start + i] + gates[i])
                val update = sigmoid(inputs[start + hidden + i] + gates[hidden + i])
                val next = tanh(inputs[start + 2 * hidden + i] + reset * gates[2 * hidden + i])
                state[i] = (1f - update) * next + update * state[i]
            }
        }

        fun next(minimum: Double): String? {
            project(output, offset, scores)
            val best = scores.indices.maxBy { scores[it] }
            val probability = 1.0 / scores.sumOf { exp((it - scores[best]).toDouble()) }
            return tokens[best].takeIf { probability >= minimum }
        }
    }

    private fun sigmoid(x: Float) = 1f / (1f + exp(-x))

    fun route(words: List<String>): MoneyQuestion? {
        if (words.isEmpty() || words.size > 24 || words.any { it !in ids }) return null
        val decoder = Decoder()
        decoder.read("<ask>")
        words.forEach(decoder::read)
        decoder.read("<go>")
        val token = decoder.next(0.80) ?: return null
        return MoneyQuestion.entries.firstOrNull { token == it.token }
    }

    fun classify(words: List<String>, prior: String?): String? {
        val decoder = Decoder()
        decoder.read("<note>")
        words.take(12).forEach(decoder::read)
        decoder.read(if (prior == null) "<none>" else "<match>")
        if (prior != null) decoder.read(prior)
        decoder.read("<go>")
        return decoder.next(0.85)
    }

    /** The model sees retrieved fact types, never raw rows, balances or account IDs.
     * Only a complete, reviewed sentence for this evidence may be interpolated. */
    fun describe(facts: String, slots: Map<String, String>): String? {
        val expected = responses[facts] ?: return null
        val decoder = Decoder()
        decoder.read("<facts>")
        if (facts.startsWith("Spend ")) decoder.read(categoryToken(slots.getValue("top")))
        facts.split(' ').forEach(decoder::read)
        decoder.read("<say>")
        val sentence = mutableListOf<String>()
        repeat(32) {
            val word = decoder.next(0.70) ?: return null
            if (word == "<end>") {
                val text = sentence.joinToString(" ")
                if (text != expected) return null
                return Regex("""\{([a-z]+)\}""").replace(text) { slots.getValue(it.groupValues[1]) }
            }
            sentence.add(word)
            decoder.read(word)
        }
        return null
    }
}

private val terms = Regex("""[\p{L}\p{N}]+""")
internal fun String.ledgerWords() = terms.findAll(lowercase(Locale.ROOT)).map { it.value }.toList()

private val categoriesByToken = mapOf(
    "<Food>" to "Food & Dining", "<Transport>" to "Transportation", "<Shop>" to "Shopping",
    "<Fun>" to "Entertainment", "<Utility>" to "Bills & Utilities", "<Health>" to "Healthcare",
    "<Learn>" to "Education", "<Trip>" to "Travel",
)

private fun categoryToken(label: String) =
    categoriesByToken.entries.firstOrNull { it.value == label }?.key ?: "<Custom>"

internal data class CategoryHint(val name: String, val matchingEntries: Int)

/** Match identical normalised notes in this ledger only. Never include the edited row.
 * A personal/custom pattern needs at least two agreeing examples and no conflicts. */
internal fun FinBuddyLanguageModel.suggest(
    note: String, editingId: String, expenses: List<Rec>, available: Collection<String>,
): CategoryHint? {
    val words = note.ledgerWords()
    if (words.isEmpty() || words.size > 12 || words.none { it.length >= 2 && it.any(Char::isLetter) }) return null
    val prior = expenses.asSequence()
        .filter { (editingId.isBlank() || it.str("id") != editingId) && it.str("description").ledgerWords() == words }
        .map { it.str("category") }.filter { it in available && it != "Other" }.toList()
    val distinct = prior.distinct()
    if (distinct.size > 1) return null
    val retrieved = if (prior.size >= 2) categoryToken(distinct.single()) else null
    val token = classify(words, retrieved)
    if (retrieved != null) return if (token == retrieved) CategoryHint(distinct.single(), prior.size) else null
    val name = categoriesByToken[token] ?: return null
    return if (name in available && (prior.isEmpty() || distinct.single() == name))
        CategoryHint(name, 0) else null
}
