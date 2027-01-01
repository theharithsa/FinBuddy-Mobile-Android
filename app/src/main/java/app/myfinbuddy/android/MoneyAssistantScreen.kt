package app.myfinbuddy.android

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import kotlin.math.roundToInt

private fun BuddyModel.actions() = LedgerAction.entries.filter { canWrite(it.kind) }

@Composable
internal fun AssistantEntry(vm: BuddyModel) {
    if (vm.availableQuestions().isNotEmpty() || vm.actions().isNotEmpty()) {
        Item("Lightbulb", "Ask FinBuddy", "Chat, check totals and prepare entries", tone = "mint") {
            vm.go("assistant")
        }
    }
}

@Composable
internal fun MoneyAssistantScreen(vm: BuddyModel) {
    val colors = MaterialTheme.colorScheme
    val options = vm.availableQuestions()
    val actions = vm.actions()
    var reset by remember { mutableIntStateOf(0) }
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
        when {
            vm.masked -> Panel {
                Text("Amounts hidden", style = MaterialTheme.typography.titleLarge)
                Text("Show amounts to start a conversation. Hiding amounts clears the chat.")
            }
            (options.isEmpty() && actions.isEmpty()) || !(vm.cloud || vm.demo || vm.local) ->
                Text("No accessible records in this profile.")
            else -> {
                val readable = (options.flatMap { it.sources.toList() } + actions.map { it.kind })
                    .distinct().associateWith(vm::rows)
                val categories = if (vm.canRead("categories")) vm.categoryNames else defaultCategoryMarks.keys
                // The thread and any open editor belong to this exact snapshot and set of grants.
                val scope = remember(vm.workspaceKey, vm.month, vm.today, readable, actions, categories, reset) { Any() }
                key(scope) {
                    CompositionLocalProvider(LocalSaveableStateRegistry provides null) {
                        ConversationPanel(vm, options, actions, readable, categories) { reset++ }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.ConversationPanel(
    vm: BuddyModel, options: List<MoneyQuestion>, actions: List<LedgerAction>, readable: Books,
    categories: Collection<String>, clear: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    val month = vm.month
    val today = vm.today
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val focus = LocalFocusManager.current
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val chat = remember { LocalChat(context) }
    var installed by remember { mutableStateOf(false) }
    var setup by remember { mutableStateOf(false) }
    var download by remember { mutableStateOf<Job?>(null) }
    var percent by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(chat) { installed = chat.installed() }

    val field = remember { TextFieldState() }
    var turns by remember { mutableStateOf(listOf<ChatTurn>()) }
    var waiting by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var editor by remember { mutableStateOf<Proposal?>(null) }
    var anchor by remember { mutableIntStateOf(0) }
    val busy = waiting.isNotEmpty()
    val latest = turns.lastOrNull()
    fun ask(text: String) {
        val query = text.trim()
        if (query.isEmpty() || waiting.isNotEmpty() || editor != null || vm.busy) return
        focus.clearFocus()
        field.setTextAndPlaceCursorAtEnd("")
        val history = turns
        waiting = query
        val useChat = installed
        job = scope.launch {
            val turn = try {
                withContext(Dispatchers.Default) {
                    val model = FinBuddyLanguageModel.load(context)
                    val engine = MoneyConversation(model, month, today, readable, actions.map { it.kind }.toSet(), categories)
                    engine.reply(query, history, if (useChat) chat::generate else null)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                ChatTurn(query, message = "I couldn’t check those records. Try a different question or open the original records.")
            }
            ensureActive()
            turns = history.takeLast(7).map { it.archive() } + turn
            waiting = ""
        }
    }
    LaunchedEffect(latest, waiting) {
        withFrameNanos { }
        scroll.scrollTo(anchor)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val hasThread = turns.isNotEmpty() || busy
        val narrow = maxWidth < 310.dp * LocalDensity.current.fontScale
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).semantics { contentDescription = "On device" },
                verticalAlignment = Alignment.CenterVertically) {
                Glyph("LockKeyhole", 16, colors.primary)
                if (!narrow || !hasThread) Text("On device", Modifier.padding(start = 6.dp),
                    maxLines = 1, style = type.labelMedium)
            }
            if (hasThread) {
                if (narrow) SmallButton("Trash2", "Clear chat", clear)
                else TextButton(onClick = clear, modifier = Modifier.semantics { contentDescription = "Clear chat" }) {
                    Text("Clear chat")
                }
            }
            TextButton(onClick = { setup = true }, enabled = !busy && download == null) {
                Text(if (installed) "Chat ready" else "Free-form chat")
            }
        }
    }
    if (download != null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Preparing chat · $percent%", style = type.labelMedium)
                LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
            }
            TextButton(onClick = { download?.cancel() }) { Text("Cancel") }
        }
    }
    error?.let { Text(it, color = colors.error, style = type.bodySmall) }
    if (setup) ChatSetup(chat.supported, installed, { setup = false }) {
        setup = false
        error = null
        percent = 0
        download = scope.launch {
            try {
                if (installed) chat.remove() else chat.install { percent = it }
                installed = chat.installed()
                if (installed && latest?.offerDownload == true && field.text.isEmpty()) {
                    turns = turns.dropLast(1)
                    field.setTextAndPlaceCursorAtEnd(latest.question)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                error = "Couldn’t update chat. Check space and connection, then try again. Ledger tools are still available."
            } finally {
                download = null
            }
        }
    }

    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (latest == null && !busy) {
            Panel("mint") {
                Text(month.format(insightMonthFormat), style = type.labelMedium)
                Text("What’s on your mind?", style = type.headlineSmall)
                Spacer(Modifier.height(6.dp))
                Text(if (actions.isEmpty()) "Ask about this profile, then try “What about last month?”"
                    else "Check a total, ask a follow-up or describe a record. You’ll review every change.", style = type.bodyMedium)
                if (installed) TextButton(onClick = { ask("How can I build a savings habit?") }) {
                    Text("How can I build a savings habit?")
                }
            }
        }
        val earlier = if (busy) turns else turns.dropLast(1)
        earlier.forEach { turn ->
            Text("You · " + turn.question, color = colors.primary, style = type.labelLarge)
            val summary = turn.action?.let { if (it.draft != null) "Earlier draft · inactive" else it.message }
                ?: turn.message.ifBlank { turn.answer?.let { a ->
                    listOfNotNull(a.title, a.total?.let(::money), a.period.takeIf(String::isNotBlank)).joinToString(" · ")
                }.orEmpty() }
            Text((if (turn.generated) "AI · " else "") + summary, style = type.bodyMedium, color = colors.onSurfaceVariant)
            HorizontalDivider()
        }
        if (busy || latest != null) {
            val entrance = remember(waiting.ifBlank { latest?.question.orEmpty() }) { Animatable(0f) }
            LaunchedEffect(entrance) { entrance.animateTo(1f, tween(190)) }
            Box(Modifier.fillMaxWidth().onGloballyPositioned {
                // Anchor the stable layout, outside the animated bubble.
                anchor = it.positionInParent().y.roundToInt()
            }, contentAlignment = Alignment.CenterEnd) {
                Text(if (busy) waiting else latest!!.question,
                    Modifier.graphicsLayer {
                        alpha = entrance.value
                        translationY = 10.dp.toPx() * (1f - entrance.value)
                    }.background(colors.primary, RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp))
                        .padding(horizontal = 15.dp, vertical = 10.dp), color = colors.onPrimary, style = type.bodyLarge)
            }
        }
        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth().semantics { contentDescription = "Preparing reply" })
            TextButton(onClick = {
                job?.cancel()
                field.setTextAndPlaceCursorAtEnd(waiting)
                waiting = ""
            }) { Text("Stop reply") }
        } else {
            if (latest != null) {
                if (latest.message.isNotEmpty()) {
                    if (latest.generated) Text("On-device AI · Check suggestions", style = type.labelMedium, color = colors.primary)
                    Text(latest.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, style = type.bodyLarge)
                    if (latest.offerDownload && !installed)
                        TextButton(onClick = { setup = true }, enabled = download == null) { Text("Set up free-form chat") }
                }
                latest.answer?.let { answer ->
                    AnswerView(vm, answer, ::ask) {
                        answer.sourceMonth?.let { vm.month = it }
                        vm.go(answer.destination)
                    }
                }
                latest.action?.let { response ->
                    if (response.draft == null) {
                        Text(response.title,
                            style = type.titleMedium)
                    }
                    Text(response.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    response.draft?.let { draft ->
                        DraftCard(vm, draft, { editor = draft }, { ask("Cancel") })
                    }
                }
            }
            if (actions.isNotEmpty()) {
                Text("Prepare a record", style = type.titleMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEach { item ->
                        AssistChip(onClick = { field.setTextAndPlaceCursorAtEnd(item.example) },
                            label = { Text(item.label.replaceFirstChar { it.uppercase() }) })
                    }
                }
            }
            if (options.isNotEmpty()) {
                Text("Try asking", Modifier.semantics { heading() }, style = type.titleMedium)
                AssistantExamples(options.filterNot { it.example == latest?.question }, ::ask)
            }
            Text("Uses records loaded for this profile. Up to eight messages and replies stay here until you leave, hide amounts or change records. A cloud save syncs as usual.",
                style = type.bodySmall, color = colors.onSurfaceVariant)
        }
    }
    if (!busy) Box(Modifier.padding(vertical = 6.dp)) { QueryField(field) { ask(field.text.toString()) } }
    editor?.let { draft ->
        if (!vm.masked && vm.loaded && vm.dest == "assistant" && vm.canWrite(draft.action.kind)) {
            DraftEditor(vm, draft) { editor = null }
        }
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
            inputTransformation = InputTransformation.maxLengthReject(360),
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4), cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send, autoCorrectEnabled = false),
            onKeyboardAction = { send() }, decorator = { input ->
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text("Ask or add a record…", color = colors.onSurfaceVariant)
                    input()
                }
            })
        if (value.isNotBlank()) SmallButton("X", "Clear question") { field.setTextAndPlaceCursorAtEnd("") }
        FilledIconButton(send, enabled = value.isNotBlank(),
            modifier = Modifier.semantics { contentDescription = "Ask FinBuddy now" }) { Glyph("ArrowRight", 22) }
    }
}

@Composable
private fun AnswerView(vm: BuddyModel, answer: MoneyAnswer, ask: (String) -> Unit, openSource: () -> Unit) {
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
        answer.focus?.let { topic ->
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (topic.intent != MoneyQuestion.Held) {
                    val follow = if (topic.month == java.time.YearMonth.from(vm.today)) "Last month" else "This month"
                    SuggestionChip(onClick = { ask(follow) }, label = { Text(follow) })
                }
                if (topic.intent in listOf(MoneyQuestion.Spend, MoneyQuestion.Income, MoneyQuestion.Net))
                    SuggestionChip(onClick = { ask("Compare them") }, label = { Text("Compare") })
                SuggestionChip(onClick = { ask("Break that down") }, label = { Text("Explain") })
            }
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
