package app.myfinbuddy.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private val MoneyQuestion.visual get() = when (this) {
    MoneyQuestion.Spend -> "PieChart" to "purple"
    MoneyQuestion.Review -> "Tag" to "blue"
    MoneyQuestion.Due -> "CalendarDays" to "peach"
    MoneyQuestion.Held -> "Landmark" to "mint"
    MoneyQuestion.Income -> "Wallet" to "blue"
    MoneyQuestion.Budget -> "CircleGauge" to "yellow"
    MoneyQuestion.Left -> "Calculator" to "pink"
    MoneyQuestion.Net -> "TrendingUp" to "mint"
}

internal val LedgerAction.glyph get() = when (this) {
    LedgerAction.Expense -> "ReceiptText"
    LedgerAction.Income -> "Wallet"
    LedgerAction.Bill -> "CalendarDays"
    LedgerAction.Budget -> "CircleGauge"
    LedgerAction.Holding -> "Landmark"
    LedgerAction.Payment -> "Check"
    LedgerAction.Category -> "Tag"
}

@Composable
internal fun WelcomePrompts(
    options: List<MoneyQuestion>, actions: List<LedgerAction>, period: String, installed: Boolean,
    browse: () -> Unit, ask: (String) -> Unit, prepare: (LedgerAction) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        BuddyMark(Modifier.fillMaxWidth().height(114.dp), SquirrelPose.Welcome)
        Text("What’s on your mind?", style = type.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(5.dp))
        Text(if (actions.isEmpty()) "Ask about your records for $period."
            else "Check your numbers or draft an entry.\nYou decide what gets saved.",
            style = type.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
    }
    if (options.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(period, Modifier.weight(1f).semantics { heading() }, style = type.titleMedium)
                TextButton(onClick = browse) {
                    Text("All prompts", style = type.labelMedium)
                    Glyph("ChevronRight", 16)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val count = if (maxWidth < 290.dp * LocalDensity.current.fontScale) 1 else 2
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    options.take(4).chunked(count).forEach { pair ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            pair.forEach { option ->
                                val (icon, tone) = option.visual
                                val (background, ink) = itemColors(tone)
                                Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(20.dp))
                                    .background(background).clickable { ask(option.example) }.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(11.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Glyph(icon, 23, ink)
                                        Spacer(Modifier.weight(1f))
                                        Box(Modifier.rotate(-45f)) { Glyph("ArrowRight", 17, ink) }
                                    }
                                    Text(option.example, style = type.labelLarge)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (actions.isNotEmpty()) {
        Column {
            Text("Prepare a record", Modifier.padding(top = 6.dp).semantics { heading() }, style = type.titleMedium)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                actions.forEach { item ->
                    AssistChip(onClick = { prepare(item) }, shape = CircleShape,
                        leadingIcon = { Glyph(item.glyph, 16, colors.primary) },
                        label = { Text(item.label.replaceFirstChar { it.uppercase() }, style = type.labelMedium) })
                }
            }
        }
    }
    if (installed) PromptRow("BuddyMark", "purple", "How can I build a savings habit?") { ask(it) }
    Text("Chat stays on this device. Leaving, hiding amounts or changing records clears the conversation. Cloud saves sync as usual.",
        style = type.bodySmall, color = colors.onSurfaceVariant)
}

@Composable
private fun PromptRow(icon: String, tone: String, example: String, choose: (String) -> Unit) {
    val (background, ink) = itemColors(tone)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { choose(example) }
        .heightIn(min = 52.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(34.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
            Glyph(icon, 18, ink)
        }
        Text(example, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Glyph("ArrowRight", 17, MaterialTheme.colorScheme.primary)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PromptLibrary(
    options: List<MoneyQuestion>, actions: List<LedgerAction>, installed: Boolean,
    close: () -> Unit, ask: (String) -> Unit, prepare: (LedgerAction) -> Unit,
) {
    val type = MaterialTheme.typography
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberBottomSheetState(
            initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)),
        containerColor = MaterialTheme.colorScheme.surface) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("All prompts", Modifier.weight(1f).semantics { heading() }, style = type.titleLarge)
                SmallButton("X", "Close prompts", close)
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                if (options.isNotEmpty()) {
                    Text("Ask about this profile", Modifier.padding(vertical = 10.dp), style = type.titleSmall)
                    options.forEach { option ->
                        val (icon, tone) = option.visual
                        PromptRow(icon, tone, option.example, ask)
                    }
                }
                if (installed) PromptRow("BuddyMark", "purple", "What is an emergency fund?", ask)
                if (actions.isNotEmpty()) {
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    Text("Prepare a record", style = type.titleMedium)
                    Text("Choose an example and edit it before sending.", style = type.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    actions.forEach { item ->
                        PromptRow(item.glyph, "soft", item.example) { prepare(item) }
                    }
                }
            }
        }
    }
}
