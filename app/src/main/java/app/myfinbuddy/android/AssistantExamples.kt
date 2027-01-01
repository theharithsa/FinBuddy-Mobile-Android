package app.myfinbuddy.android

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

@Composable
internal fun AssistantExamples(options: List<MoneyQuestion>, ask: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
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
}
