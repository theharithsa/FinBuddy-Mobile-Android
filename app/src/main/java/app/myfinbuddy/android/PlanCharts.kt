package app.myfinbuddy.android

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit.MONTHS
import java.util.Locale
import kotlin.math.roundToLong

internal fun YearMonth.planLabel(): String = format(DateTimeFormatter.ofPattern("MMM uuuu", Locale.ENGLISH))
internal fun estimateLabel(value: Long?): String = value?.let(::money) ?: "Unavailable"
internal val plum = Color(0xFF8263E3)
internal val jade = Color(0xFF29A986)
internal val peach = Color(0xFFF58B60)
internal val sky = Color(0xFF6A9DEC)

@Composable internal fun PlanCaption(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodyMedium)
}

@Composable internal fun PlanPair(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PlanCaption(label, Modifier.weight(1f))
        Text(value, Modifier.weight(.95f), textAlign = TextAlign.End, fontWeight = FontWeight.SemiBold)
    }
}

@Composable internal fun PlanNumber(value: Long?) {
    val amount = estimateLabel(value)
    AnimatedContent(amount, transitionSpec = {
        (fadeIn(tween(210)) + slideInVertically { it / 4 }) togetherWith
            (fadeOut(tween(140)) + slideOutVertically { -it / 4 })
    }, label = "Balance change") { number ->
        Text(number, style = MaterialTheme.typography.headlineLarge,
            fontSize = when { number.length > 13 -> 21.sp; number.length > 9 -> 26.sp; else -> 32.sp },
            fontWeight = FontWeight.SemiBold, letterSpacing = (-.7).sp)
    }
}

@Composable internal fun PlanTrack(amount: Long, total: Long, tint: Color) {
    val fraction = (amount.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val progress by animateFloatAsState(if (visible) fraction else 0f, tween(540), label = "Limit")
    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)).background(tint.copy(alpha = .16f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(tint, RoundedCornerShape(50)))
    }
}

internal fun holdingStyle(kind: String) = when (kind) {
    "Savings" -> Triple("Shield", "mint", jade)
    "Mutual fund / SIP", "Shares" -> Triple("TrendingUp", "purple", plum)
    "FD / RD" -> Triple("Landmark", "peach", peach)
    "Gold" -> Triple("Star", "yellow", Color(0xFFE2AE29))
    else -> Triple("Wallet", "blue", sky)
}

@Composable internal fun SavingsRing(holdings: List<Rec>, total: Long) {
    val parts = holdings.groupBy { holdingStyle(it.str("kind")).third }
        .mapValues { (_, rows) -> rows.sumOf { it.long("amountPaise") } }
    val sweep = remember { Animatable(0f) }
    LaunchedEffect(parts) { sweep.snapTo(0f); sweep.animateTo(1f, tween(750)) }
    val track = MaterialTheme.colorScheme.outlineVariant
    Box(Modifier.widthIn(max = 116.dp).aspectRatio(1f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(9.dp)) {
            val stroke = Stroke(width = size.minDimension * .17f)
            drawCircle(track.copy(alpha = .32f), style = stroke)
            var start = -90f
            for ((color, amount) in parts) {
                val arc = (amount.toFloat() / total.coerceAtLeast(1)) * 360f
                val gap = if (parts.size == 1) 0f else minOf(arc / 4, 4f)
                drawArc(color, start + gap / 2, (arc - gap) * sweep.value, false, style = stroke)
                start += arc
            }
        }
        Glyph("Landmark", 29, MaterialTheme.colorScheme.primary)
    }
}

@Composable internal fun SpendingBars(days: List<Long>) {
    if (days.isEmpty()) return
    val growth = remember { Animatable(0f) }
    LaunchedEffect(days) { growth.snapTo(0f); growth.animateTo(1f, tween(610)) }
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.outlineVariant
    val peak = days.max().coerceAtLeast(1L)
    val description = days.mapIndexedNotNull { i, value ->
        if (value > 0) "Day ${i + 1}, ${money(value)}" else null
    }.joinToString(". ")
    Canvas(Modifier.fillMaxWidth().height(112.dp).semantics { contentDescription = description }) {
        val step = size.width / days.size
        val width = minOf(step * .72f, 22.dp.toPx())
        days.forEachIndexed { i, v ->
            val t = (growth.value * 1.35f - i * .35f / days.size).coerceIn(0f, 1f)
            val h = maxOf(3.dp.toPx(), size.height * (v.toFloat() / peak) * t)
            drawRoundRect(if (v == 0L) muted else primary,
                topLeft = Offset(step * (i + .5f) - width / 2, size.height - h),
                size = Size(width, h), cornerRadius = CornerRadius(width / 2))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        days.indices.forEach { i ->
            val show = i == days.lastIndex || i == 0 || (i % 5 == 0 && days.lastIndex - i > 2)
            if (days.size <= 13 || show) {
                Text((i + 1).toString(), Modifier.weight(1f), textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            } else Spacer(Modifier.weight(1f))
        }
    }
}

@Composable internal fun GoalTrend(
    goal: Rec, holdings: List<Rec>, schedules: List<Rec>, start: YearMonth, target: YearMonth, saved: Long
) {
    val n = MONTHS.between(start, target) + 1
    if (n <= 0) return
    val targetAmount = goal.long("targetPaise")
    // Bound the work for very distant deadlines. The expanded list calculates each month on demand.
    val points = remember(goal, holdings, schedules, start, target) {
        val count = minOf(36, n.toInt())
        (0..count).map { i ->
            if (i == 0) saved else {
                val month = start.plusMonths((i * n.toDouble() / count).roundToLong() - 1)
                goalEstimate(goal, holdings, schedules, start, month).value
            }
        }.filterNotNull()
    }
    if (points.size < 2) return
    val peak = maxOf(targetAmount, points.max(), 1L)
    val primary = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surface
    val axis = MaterialTheme.colorScheme.onSurfaceVariant
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(points, targetAmount) { reveal.snapTo(0f); reveal.animateTo(1f, tween(690)) }
    val description = "From ${money(saved)} now to ${money(points.last())} by ${target.planLabel()}"
    PlanCaption("Target · ${money(targetAmount)}")
    Canvas(Modifier.fillMaxWidth().height(126.dp).padding(horizontal = 5.dp, vertical = 8.dp)
        .semantics { contentDescription = description }) {
        fun y(value: Long) = size.height * (1f - value.toFloat() / peak)
        val cap = y(targetAmount)
        drawLine(axis, Offset(0f, cap), Offset(size.width, cap), 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))
        val dots = points.mapIndexed { i, balance ->
            Offset(size.width * i / points.lastIndex, y(balance))
        }
        val line = Path().apply {
            moveTo(0f, dots.first().y)
            dots.drop(1).forEach { lineTo(it.x, it.y) }
        }
        val area = Path().apply {
            addPath(line)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        clipRect(-12.dp.toPx(), -12.dp.toPx(), reveal.value * (size.width + 12.dp.toPx()), size.height + 12.dp.toPx()) {
            drawPath(area, Brush.verticalGradient(listOf(primary.copy(alpha = .29f), primary.copy(alpha = .01f))))
            drawPath(line, primary, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
            val steps = minOf(3, points.lastIndex)
            for (i in 0..steps) {
                val point = dots[i * points.lastIndex / steps]
                drawCircle(primary, 5.dp.toPx(), point)
                drawCircle(surface, 2.6.dp.toPx(), point)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        PlanCaption("Now")
        if (n > 4) PlanCaption(start.plusMonths(n / 2 - 1).planLabel())
        PlanCaption(target.planLabel())
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun ProjectionSheet(
    goal: Rec, holdings: List<Rec>, schedules: List<Rec>, start: YearMonth, target: YearMonth, close: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 22.dp)) {
            Text("Monthly projection", style = MaterialTheme.typography.headlineSmall)
            PlanCaption(goal.str("name"))
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false), contentPadding = PaddingValues(vertical = 18.dp)) {
                items((MONTHS.between(start, target).toInt() + 1).coerceAtLeast(0)) { i ->
                    val date = start.plusMonths(i.toLong())
                    val value = goalEstimate(goal, holdings, schedules, start, date).value
                    PlanPair(date.planLabel(), estimateLabel(value))
                }
            }
            TextButton(onClick = close, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        }
    }
}
