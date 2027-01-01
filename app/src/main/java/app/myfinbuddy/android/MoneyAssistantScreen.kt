package app.myfinbuddy.android

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun AssistantEntry(vm: BuddyModel) {
    if (vm.availableQuestions().isNotEmpty()) {
        Item("Lightbulb", "Ask FinBuddy", "Answers from this profile, on this device", tone = "mint") {
            vm.go("assistant")
        }
    }
}

// No saveable conversation, global embedding store or retained prompt. Leaving
// this composition cancels the job and discards the entire answer and draft.
@Composable
internal fun MoneyAssistantScreen(vm: BuddyModel) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 68.dp), verticalAlignment = Alignment.CenterVertically) {
            SmallButton("ArrowLeft", "Back", vm::back)
            Column(Modifier.weight(1f)) {
                Text("Ask FinBuddy", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                Text(if (vm.cloud) vm.activeProfileName else vm.name, color = colors.primary,
                    style = MaterialTheme.typography.labelMedium)
            }
            SmallButton(if (vm.masked) "EyeOff" else "Eye", if (vm.masked) "Show amounts" else "Hide amounts") {
                vm.masked = !vm.masked
            }
        }
        val options = vm.availableQuestions()
        when {
            vm.masked -> Panel {
                Text("Amounts hidden", style = MaterialTheme.typography.titleLarge)
                Text("Show amounts to ask a question. Hiding amounts clears this screen.")
            }
            options.isEmpty() || !(vm.cloud || vm.demo || vm.local) -> Text("No accessible records in this profile.")
            else -> {
                val readable = options.flatMap { it.sources.toList() }.distinct().associateWith(vm::rows)
                // Avoid keeping an old answer on screen during a live import or grant change.
                val scope = remember(vm.workspaceKey, vm.month, vm.today, readable) { Any() }
                key(scope) { QuestionPanel(vm, options, readable) }
            }
        }
    }
}

@Composable
private fun QuestionPanel(vm: BuddyModel, options: List<MoneyQuestion>, readable: Books) {
    val context = LocalContext.current.applicationContext
    val month = vm.month
    val today = vm.today
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    // Keep question text out of the saved instance state.
    val draft = remember { TextFieldState() }
    var submitted by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<MoneyAnswer?>(null) }
    fun ask(text: String) {
        if (text.isBlank()) return
        focus.clearFocus()
        val query = text.trim()
        draft.setTextAndPlaceCursorAtEnd(query)
        if (submitted != query) result = null
        submitted = query
    }
    val active = submitted.takeIf { it == draft.text.toString() }.orEmpty()
    LaunchedEffect(active) {
        result = null
        if (active.isEmpty()) {
            submitted = ""
            return@LaunchedEffect
        }
        scroll.scrollTo(0)
        val question = active
        result = try {
            withContext(Dispatchers.Default) {
                FinBuddyLanguageModel.load(context).answer(question, month, today, readable)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            MoneyAnswer("Couldn’t check those records", "Try a different question or open the original records.")
        }
    }
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Glyph("LockKeyhole", 15, colors.primary)
            Text("On device · " + month.format(insightMonthFormat), color = colors.onSurfaceVariant, style = type.bodySmall)
        }
        QueryField(draft) { ask(draft.text.toString()) }
        if (active.isNotEmpty() && result == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Checking records" })
        }
        AnimatedVisibility(active.isNotEmpty() && result != null, enter = fadeIn() + slideInVertically { it / 8 }) {
            result?.let { answer ->
                AnswerView(vm, answer) {
                    answer.sourceMonth?.let { vm.month = it }
                    vm.go(answer.destination)
                }
            }
        }
        if (active.isEmpty()) {
            val tip = if (MoneyQuestion.Spend in options) "Try “How much did I spend on food last month?”"
                else "Ask about the records available in this profile."
            Text(tip, style = type.bodyMedium, color = colors.onSurfaceVariant)
        }
        Text(if (result == null) "Try asking" else "Ask another question",
            Modifier.semantics { heading() }, style = type.titleLarge)
        Column {
            for (option in options) {
                val (icon, tone) = when (option) {
                    MoneyQuestion.Spend -> "PieChart" to "purple"
                    MoneyQuestion.Review -> "Tag" to "blue"
                    MoneyQuestion.Due -> "CalendarDays" to "peach"
                    MoneyQuestion.Held -> "Landmark" to "mint"
                    MoneyQuestion.Income -> "Wallet" to "blue"
                    MoneyQuestion.Budget -> "CircleGauge" to "yellow"
                    MoneyQuestion.Left -> "Calculator" to "pink"
                    MoneyQuestion.Net -> "TrendingUp" to "mint"
                }
                val (background, ink) = itemColors(tone)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { ask(option.example) }
                    .heightIn(min = 58.dp).padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(36.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
                        Glyph(icon, 20, ink)
                    }
                    Text(option.example, Modifier.weight(1f), style = type.labelLarge)
                    Glyph("ArrowRight", 18, colors.primary)
                }
            }
        }
        Text("Answers use the records loaded for this profile. Questions stay on this device and clear when you leave. Check the breakdown before relying on an answer.",
            style = type.bodySmall, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun QueryField(field: TextFieldState, send: () -> Unit) {
    val value = field.text
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().background(colors.surfaceContainer, RoundedCornerShape(20.dp))
        .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicTextField(state = field, textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            modifier = Modifier.weight(1f).semantics { contentDescription = "Ask a question" },
            inputTransformation = InputTransformation.maxLengthReject(180),
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4), cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send, autoCorrectEnabled = false),
            onKeyboardAction = { send() }, decorator = { input ->
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text("Ask a question…", color = colors.onSurfaceVariant)
                    input()
                }
            })
        if (value.isNotBlank()) SmallButton("X", "Clear question") { field.setTextAndPlaceCursorAtEnd("") }
        FilledIconButton(send, enabled = value.isNotBlank(),
            modifier = Modifier.semantics { contentDescription = "Ask FinBuddy now" }) { Glyph("ArrowRight", 22) }
    }
}

@Composable
private fun AnswerView(vm: BuddyModel, answer: MoneyAnswer, openSource: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var expanded by remember(answer) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(colors.primaryContainer, itemColors("mint").first)))
            .padding(18.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (answer.period.isNotEmpty()) Text(answer.period, style = type.labelMedium)
            Text(answer.title, style = type.titleMedium)
            answer.total?.let {
                Text(money(it), style = type.displaySmall, maxLines = 1,
                    autoSize = TextAutoSize.StepBased(12.sp, 36.sp))
            }
            if (answer.explanation.isNotEmpty()) Text(answer.explanation, style = type.bodyMedium)
        }
        if (answer.evidence.isNotEmpty()) {
            val canReview = answer.evidence.any { it.reviewId != null } && vm.canWrite("expenses")
            Text(if (canReview) "Tap an expense to review" else "Breakdown", style = type.titleMedium)
            val rows = if (expanded) answer.evidence.take(30) else answer.evidence.take(4)
            for (line in rows) {
                val edit = if (canReview && line.reviewId != null) Modifier.clickable(onClickLabel = "Review category") {
                    if (!vm.busy && vm.canWrite("expenses")) {
                        vm.addExpense = vm.rows("expenses").find { it.str("id") == line.reviewId }
                    }
                } else Modifier
                Row(Modifier.fillMaxWidth().then(edit).heightIn(min = 50.dp), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    line.category?.let { CategoryBadge(vm.categoryMark(it)) }
                    Column(Modifier.weight(1f)) {
                        Text(line.label, style = type.titleSmall)
                        if (line.detail.isNotEmpty()) Text(line.detail, style = type.bodySmall, color = colors.onSurfaceVariant)
                    }
                    Text(money(line.amount), Modifier.widthIn(max = 124.dp), style = type.labelLarge)
                }
            }
            if (answer.evidence.size > 4) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Show less" else if (answer.evidence.size > 30) "Show first 30" else "Show all")
                }
            }
        }
        if (answer.destination.isNotEmpty()) Action("Open " + answer.source, secondary = true, onClick = openSource)
    }
}

@Composable
internal fun ExpenseSuggestion(
    vm: BuddyModel, note: String, editingId: String, category: String, apply: (String) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val expenses = vm.rows("expenses")
    val available = vm.categoryNames
    val hint by key(note, editingId, vm.workspaceKey) {
        produceState<CategoryHint?>(null, expenses, available) {
            value = null
            delay(300)
            value = try {
                withContext(Dispatchers.Default) {
                    FinBuddyLanguageModel.load(context).suggest(note, editingId, expenses, available)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null // Manual selection and saving must remain available.
            }
        }
    }
    val suggestion = hint?.takeUnless { it.name == category } ?: return
    Surface(onClick = { apply(suggestion.name) }, shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CategoryBadge(vm.categoryMark(suggestion.name))
            Column(Modifier.weight(1f)) {
                Text("Use " + suggestion.name, style = MaterialTheme.typography.titleSmall)
                Text(if (suggestion.matchingEntries > 0) "Based on " + suggestion.matchingEntries + " matching expenses"
                    else "Suggested from this note", style = MaterialTheme.typography.bodySmall)
            }
            Glyph("ArrowRight", 18)
        }
    }
}
