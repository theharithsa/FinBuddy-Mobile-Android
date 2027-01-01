package app.myfinbuddy.android

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalDensity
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
        Item("BuddyMark", "Ask FinBuddy", "Ask about your money or draft an entry", tone = "purple") {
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
                    maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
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
    var library by remember { mutableStateOf(false) }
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
    fun prepare(action: LedgerAction) {
        library = false
        field.setTextAndPlaceCursorAtEnd(action.example)
    }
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
    if (library) PromptLibrary(options, actions, installed, { library = false }, {
        library = false
        ask(it)
    }, ::prepare)

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        BoxWithConstraints(Modifier.weight(1f).semantics { contentDescription = "On device" }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Glyph("LockKeyhole", 15, colors.primary)
                if (this@BoxWithConstraints.maxWidth >= 87.dp * LocalDensity.current.fontScale) {
                    Text("On device", Modifier.padding(start = 5.dp), style = type.labelSmall,
                        color = colors.onSurfaceVariant)
                }
            }
        }
        TextButton(onClick = { setup = true }, enabled = !busy && download == null,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)) {
            Glyph(if (installed) "Check" else "Download", 16)
            Text(if (installed) "Chat ready" else "Free-form chat", Modifier.padding(start = 6.dp), style = type.labelMedium)
        }
        if (latest != null || busy) SmallButton("Trash2", "Clear chat", clear)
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
        verticalArrangement = Arrangement.spacedBy(13.dp)) {
        if (latest == null && !busy) {
            WelcomePrompts(options, actions, month.format(insightMonthFormat), installed,
                { library = true }, ::ask, ::prepare)
        }
        val earlier = if (busy) turns else turns.dropLast(1)
        earlier.forEach { turn ->
            UserMessage(turn.question)
            val summary = turn.action?.let { if (it.draft != null) "Earlier draft · inactive" else it.message }
                ?: turn.message.ifBlank { turn.answer?.let { a ->
                    listOfNotNull(a.title, a.total?.let(::money), a.period.takeIf(String::isNotBlank)).joinToString(" · ")
                }.orEmpty() }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                BuddyMark(Modifier.size(26.dp))
                Text((if (turn.generated) "AI · " else "") + summary, Modifier.weight(1f),
                    style = type.bodyMedium, color = colors.onSurfaceVariant)
            }
        }
        if (busy || latest != null) {
            val question = if (busy) waiting else latest!!.question
            Box(Modifier.fillMaxWidth().onGloballyPositioned {
                anchor = it.positionInParent().y.roundToInt()
            }) {
                key(question, earlier.size) { MessageArrival { UserMessage(question) } }
            }
        }
        if (busy) {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp).semantics(mergeDescendants = true) {
                contentDescription = "Preparing reply"
                liveRegion = LiveRegionMode.Polite
            }, horizontalAlignment = Alignment.CenterHorizontally) {
                BuddyMark(Modifier.size(104.dp), SquirrelPose.Thinking)
                Text("Thinking on this device…", style = type.labelLarge, color = colors.primary)
            }
            TextButton(modifier = Modifier.align(Alignment.CenterHorizontally), onClick = {
                job?.cancel()
                field.setTextAndPlaceCursorAtEnd(waiting)
                waiting = ""
            }) { Text("Stop reply") }
        } else if (latest != null) {
            key(latest) {
                MessageArrival {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BuddyMark(Modifier.size(35.dp), SquirrelPose.Reply)
                            Text(when {
                                latest.generated -> "On-device AI · Check suggestions"
                                latest.action?.draft != null -> "Draft · Not saved"
                                latest.answer?.source?.isNotBlank() == true -> "From your records"
                                else -> "FinBuddy"
                            }, style = type.labelMedium, color = colors.primary)
                        }
                        if (latest.message.isNotEmpty()) {
                            Text(latest.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                style = type.bodyLarge)
                            if (latest.offerDownload && !installed)
                                TextButton(onClick = { setup = true }, enabled = download == null) {
                                    Text("Set up free-form chat")
                                }
                        }
                        latest.answer?.let { answer ->
                            AnswerView(vm, answer, ::ask) {
                                answer.sourceMonth?.let { vm.month = it }
                                vm.go(answer.destination)
                            }
                        }
                        latest.action?.let { response ->
                            if (response.draft == null && response.title != "FinBuddy")
                                Text(response.title, style = type.titleMedium)
                            Text(response.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                            response.draft?.let { draft ->
                                DraftCard(vm, draft, { editor = draft }, { ask("Cancel") })
                            }
                        }
                        if (latest.answer?.total == null && latest.action == null && !latest.generated) {
                            OutlinedButton(onClick = { library = true }) { Text("Browse prompts") }
                        }
                    }
                }
            }
        }
    }
    if (!busy) Box(Modifier.padding(vertical = 6.dp)) {
        QueryField(field, actions.isNotEmpty(), { focus.clearFocus(); library = true }) { ask(field.text.toString()) }
    }
    editor?.let { draft ->
        if (!vm.masked && vm.loaded && vm.dest == "assistant" && vm.canWrite(draft.action.kind)) {
            DraftEditor(vm, draft) { editor = null }
        }
    }
}

@Composable
private fun MessageArrival(content: @Composable () -> Unit) {
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(entrance) { entrance.animateTo(1f, tween(220)) }
    Box(Modifier.fillMaxWidth().graphicsLayer {
        alpha = entrance.value
        translationY = 10.dp.toPx() * (1f - entrance.value)
    }) { content() }
}

@Composable
private fun UserMessage(text: String) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxWidth().padding(start = 30.dp), contentAlignment = Alignment.CenterEnd) {
        Text(text, Modifier.background(colors.primary, RoundedCornerShape(21.dp, 21.dp, 5.dp, 21.dp))
            .padding(horizontal = 16.dp, vertical = 11.dp), color = colors.onPrimary,
            style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun QueryField(field: TextFieldState, writable: Boolean, browse: () -> Unit, send: () -> Unit) {
    val value = field.text
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(27.dp)
    Row(Modifier.fillMaxWidth().background(colors.surfaceContainerLow, shape)
        .border(1.dp, if (value.isNotBlank()) colors.primary else colors.outlineVariant, shape)
        .padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (value.isEmpty()) SmallButton("Grid3x3", "Open prompts", browse)
        else Spacer(Modifier.width(12.dp))
        BasicTextField(state = field, textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            modifier = Modifier.weight(1f).semantics { contentDescription = "Ask a question" },
            inputTransformation = InputTransformation.maxLengthReject(360),
            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 4), cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send, autoCorrectEnabled = false),
            onKeyboardAction = { send() }, decorator = { input ->
                Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        val hint = when {
                            LocalDensity.current.fontScale > 1.2f -> "Ask FinBuddy…"
                            writable -> "Ask or draft a record…"
                            else -> "Ask a question…"
                        }
                        Text(hint, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                    input()
                }
            })
        if (value.isNotBlank()) SmallButton("X", "Clear question") { field.setTextAndPlaceCursorAtEnd("") }
        FilledIconButton(send, enabled = value.isNotBlank(),
            modifier = Modifier.semantics { contentDescription = "Ask FinBuddy now" }) { Box(Modifier.graphicsLayer { rotationZ = -90f }) { Glyph("ArrowRight", 22) } }
    }
}

@Composable
private fun AnswerView(vm: BuddyModel, answer: MoneyAnswer, ask: (String) -> Unit, openSource: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    var expanded by remember(answer) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(23.dp))
            .background(lerp(colors.primaryContainer, colors.surface, .32f))
            .padding(18.dp).semantics { liveRegion = LiveRegionMode.Polite },
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (answer.period.isNotEmpty()) Text(answer.period, style = type.labelMedium, color = colors.primary)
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
            val showShare = answer.focus?.intent in listOf(MoneyQuestion.Spend, MoneyQuestion.Held, MoneyQuestion.Income) &&
                answer.evidence.size > 1 && answer.evidence.all { it.amount >= 0 } &&
                answer.total != null && answer.total > 0 && answer.evidence.sumOf { it.amount } == answer.total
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
                    Column(Modifier.widthIn(max = 124.dp), horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(money(line.amount), style = type.labelLarge)
                        if (showShare) {
                            val share = line.amount.toFloat() / requireNotNull(answer.total)
                            LinearProgressIndicator(progress = { share }, modifier = Modifier.width(86.dp).height(5.dp),
                                color = colors.primary, trackColor = colors.primaryContainer, drawStopIndicator = {})
                        }
                    }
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
