package app.myfinbuddy.android

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun BuddyModel.hasMoneyReports(): Boolean =
    listOf("expenses", "budgets", "income", "holdings").any(::canRead)

internal enum class Story(val title: String, val background: Color, val accent: Color) {
    Spending("Total spent", Color(0xFF21164B), Color(0xFFD2BFFF)),
    Categories("Where it went", Color(0xFF082F35), Color(0xFF7FF2CF)),
    Budget("Budget check-in", Color(0xFF421D22), Color(0xFFFFCA84)),
    Savings("Savings & cash flow", Color(0xFF12275B), Color(0xFF91DCFF)),
    Changes("What changed", Color(0xFF35123E), Color(0xFFFFADDA)),
    Habits("Your spending rhythm", Color(0xFF162D2C), Color(0xFFC8F482)),
    Scenario("What if you spent less?", Color(0xFF261546), Color(0xFFFFBC8D)),
}

private fun MoneyReport.stories() = buildList {
    if (spending != null && spending.count > 0) {
        add(Story.Spending)
        add(Story.Categories)
    }
    if (budget != null && budget.limit > 0) add(Story.Budget)
    if (cash?.income != null || savings?.recorded != null) add(Story.Savings)
    if (spending?.comparison?.changes?.isNotEmpty() == true) add(Story.Changes)
    if (spending?.busiestDay != null) add(Story.Habits)
    if (spending != null && spending.count > 1 && spending.total > 0) add(Story.Scenario)
}

@Composable
internal fun MoneyReportsScreen(vm: BuddyModel) {
    var cadence by rememberSaveable { mutableStateOf(ReportCadence.Monthly) }
    var chosenMonth by rememberSaveable { mutableStateOf<String?>(null) }
    val today = vm.today
    val current = YearMonth.from(today)
    val anchor = minOf(chosenMonth?.let(YearMonth::parse) ?: current, current)
    val period = cadence.containing(anchor)
    val expenses = if (vm.canRead("expenses")) vm.rows("expenses") else null
    val budgets = if (vm.canRead("budgets")) vm.rows("budgets") else null
    val income = if (vm.canRead("income")) vm.rows("income") else null
    val holdings = if (vm.canRead("holdings")) vm.rows("holdings") else null
    val snapshot by key(period, today, expenses, budgets, income, holdings) {
        produceState<MoneyReport?>(null) {
            value = withContext(Dispatchers.Default) { moneyReport(period, today, expenses, budgets, income, holdings) }
        }
    }
    val report = snapshot
    val stories = remember(report) { report?.stories().orEmpty() }
    val pager = key(period, stories) { rememberPagerState { stories.size } }
    val story = stories.getOrNull(pager.currentPage) ?: Story.Spending
    val scope = rememberCoroutineScope()
    val background by animateColorAsState(story.background, tween(380), label = "Story background")
    val accent by animateColorAsState(story.accent, tween(380), label = "Story accent")
    val profile = when {
        vm.demo -> "Sample household"
        vm.local -> "Private offline"
        else -> vm.activeProfileName
    }
    Box(Modifier.fillMaxSize().background(background), contentAlignment = Alignment.TopCenter) {
        StoryBackdrop(background, accent)
        CompositionLocalProvider(LocalContentColor provides Color.White) {
            Column(Modifier.safeDrawingPadding().widthIn(max = 640.dp).fillMaxSize()) {
                if (stories.isNotEmpty() && !vm.masked) StoryProgress(stories.size, pager.currentPage, accent)
                ReaderHeader(
                    vm, profile, period, current, accent,
                    chooseCadence = { cadence = it },
                    chooseMonth = { chosenMonth = it?.toString() },
                )
                when {
                    vm.masked -> Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
                    ) {
                        Glyph("EyeOff", 40, accent)
                        Text("Amounts hidden", style = MaterialTheme.typography.headlineLarge)
                        TextButton(onClick = { vm.masked = false }) { Text("Reveal report", color = accent) }
                    }
                    report == null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp).semantics { contentDescription = "Preparing report" }, color = accent)
                    }
                    stories.isEmpty() -> EmptyReport(vm, period, accent) { chosenMonth = period.shift(-1).firstMonth.toString() }
                    else -> {
                        HorizontalPager(
                            state = pager,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            pageSpacing = 10.dp,
                            key = { stories[it].name },
                        ) { page ->
                            val item = stories[page]
                            BoxWithConstraints(Modifier.fillMaxSize()) {
                                val height = maxHeight
                                val compact = height / LocalDensity.current.fontScale < 420.dp
                                val chartHeight = (height * if (compact) .24f else .32f).coerceIn(100.dp, 225.dp)
                                key(period, item) {
                                    Column(
                                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = height)
                                            .padding(horizontal = 24.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 20.dp, Alignment.CenterVertically),
                                    ) {
                                        ReportStory(vm, item, period, report, chartHeight)
                                    }
                                }
                            }
                        }
                        ReaderControls(pager.currentPage, stories, accent, vm::back) { index ->
                            scope.launch { pager.animateScrollToPage(index) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryBackdrop(background: Color, accent: Color) {
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        drawRect(Brush.radialGradient(
            listOf(lerp(background, accent, .21f), background),
            center = Offset(w * .93f, h * .35f), radius = maxOf(w * .8f, h * .55f),
        ))
        // A single continuous ribbon carries the current story colour beyond the safe area.
        repeat(24) { index ->
            val shift = index * w * .014f
            val path = Path().apply {
                moveTo(w + shift, h * .13f)
                cubicTo(w * .44f + shift, h * .31f, w * 1.22f, h * .46f + shift, w + shift, h * .64f)
                cubicTo(w * .78f, h * .93f + shift, w * .18f + shift, h * .72f, -shift, h * 1.03f)
            }
            drawPath(path, accent.copy(alpha = .095f), style = Stroke(1.dp.toPx()))
        }
    }
}

@Composable
private fun StoryProgress(count: Int, current: Int, accent: Color) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp).clearAndSetSemantics {
            contentDescription = "Insight ${current + 1} of $count"
        },
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        repeat(count) { index ->
            val color by animateColorAsState(when {
                index < current -> Color.White
                index == current -> accent
                else -> Color.White.copy(alpha = .22f)
            }, label = "Report progress")
            Box(Modifier.weight(1f).height(3.dp).background(color, CircleShape))
        }
    }
}

@Composable
private fun ReaderHeader(
    vm: BuddyModel,
    profile: String,
    period: ReportPeriod,
    current: YearMonth,
    accent: Color,
    chooseCadence: (ReportCadence) -> Unit,
    chooseMonth: (YearMonth?) -> Unit,
) {
    val isCurrent = period == period.cadence.containing(current)
    val label = when {
        vm.today < period.end -> "Through " + formatDate(vm.today.toString())
        period.cadence == ReportCadence.Quarterly -> period.monthRangeLabel
        else -> null
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        SmallButton("X", "Close report", vm::back)
        BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            val space = maxWidth / LocalDensity.current.fontScale
            if (space < 240.dp || vm.font == "Source Code Pro") {
                var expanded by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { expanded = true },
                        modifier = Modifier.semantics { contentDescription = "Report frequency" }) {
                        Text(period.cadence.label, color = Color.White)
                        Glyph("ChevronDown", 18, accent)
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        ReportCadence.entries.forEach { option ->
                            DropdownMenuItem(text = { Text(option.label) }, onClick = {
                                expanded = false
                                chooseCadence(option)
                            })
                        }
                    }
                }
            } else {
                Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.Center) {
                    ReportCadence.entries.forEach { option ->
                        val active = option == period.cadence
                        Column(
                            Modifier.selectable(active, role = Role.Tab) { chooseCadence(option) }
                                .heightIn(min = 48.dp).padding(horizontal = 8.dp),
                            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(option.label, style = MaterialTheme.typography.labelMedium,
                                color = if (active) Color.White else storyMuted)
                            Box(Modifier.padding(top = 4.dp).width(24.dp).height(2.dp)
                                .background(if (active) accent else Color.Transparent, CircleShape))
                        }
                    }
                }
            }
        }
        SmallButton(if (vm.masked) "EyeOff" else "Eye", if (vm.masked) "Show amounts" else "Hide amounts") {
            vm.masked = !vm.masked
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        SmallButton("ChevronLeft", "Previous report period") { chooseMonth(period.shift(-1).firstMonth) }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(period.title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center)
            Text(listOfNotNull(profile, label).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                maxLines = 2, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis, color = storyMuted)
        }
        IconButton(onClick = { chooseMonth(period.shift(1).firstMonth) }, enabled = !isCurrent,
            modifier = Modifier.semantics { contentDescription = "Next report period" }) {
            Glyph("ChevronRight", tint = Color.White.copy(alpha = if (isCurrent) .3f else 1f))
        }
    }
    if (!isCurrent) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            TextButton(onClick = { chooseMonth(null) }) {
                Text("Current ${period.cadence.unit}", style = MaterialTheme.typography.labelMedium, color = accent)
            }
        }
    }
}

@Composable
private fun ReaderControls(
    page: Int,
    stories: List<Story>,
    accent: Color,
    close: () -> Unit,
    move: (Int) -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (page > 0) {
            IconButton(onClick = { move(page - 1) }, modifier = Modifier.size(48.dp)
                .background(Color.White.copy(alpha = .12f), CircleShape)
                .semantics { contentDescription = "Previous insight" }) {
                Glyph("ArrowLeft", 21)
            }
        }
        Spacer(Modifier.weight(1f))
        val done = page == stories.lastIndex
        Button(
            onClick = { if (done) close() else move(page + 1) },
            modifier = Modifier.heightIn(min = 48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = Color(0xFF151326)),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
        ) {
            Text(if (done) "Done" else "Next insight", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(8.dp))
            Glyph(if (done) "Check" else "ArrowRight", 19)
        }
    }
}

@Composable
private fun EmptyReport(vm: BuddyModel, period: ReportPeriod, accent: Color, previous: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
        Glyph("CalendarDays", 42, accent)
        Text(if (vm.hasMoneyReports()) "No records this ${period.cadence.unit}" else "Reports unavailable",
            style = MaterialTheme.typography.headlineLarge)
        if (vm.hasMoneyReports()) {
            Text("Try an earlier ${period.cadence.unit} or a longer report.", color = storyMuted)
            TextButton(onClick = previous) {
                Glyph("ArrowLeft", 18, accent)
                Spacer(Modifier.width(8.dp))
                Text("Previous ${period.cadence.unit}", color = accent)
            }
        }
    }
}
