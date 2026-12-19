package app.myfinbuddy.android

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal data class CategoryMark(val icon: String, val tone: String)

internal val categoryArtwork = mapOf(
    "CategoryDining" to R.drawable.category_dining,
    "CategoryTransport" to R.drawable.category_transport,
    "CategoryShopping" to R.drawable.category_shopping,
    "CategoryEntertainment" to R.drawable.category_entertainment,
    "CategoryUtilities" to R.drawable.category_utilities,
    "CategoryHealth" to R.drawable.category_health,
    "CategoryEducation" to R.drawable.category_education,
    "CategoryTravel" to R.drawable.category_travel,
    "CategoryOther" to R.drawable.category_other,
    "CategoryGroceries" to R.drawable.category_groceries,
    "TransactionSms" to R.drawable.category_sms
)

// Names match the web catalog. The app only changes how records are presented.
internal val defaultCategoryMarks = linkedMapOf(
    "Food & Dining" to CategoryMark("CategoryDining", "#A5461F"),
    "Transportation" to CategoryMark("CategoryTransport", "#305FA6"),
    "Shopping" to CategoryMark("CategoryShopping", "#11755B"),
    "Entertainment" to CategoryMark("CategoryEntertainment", "#973562"),
    "Bills & Utilities" to CategoryMark("CategoryUtilities", "#825100"),
    "Healthcare" to CategoryMark("CategoryHealth", "#A53751"),
    "Education" to CategoryMark("CategoryEducation", "#5744AF"),
    "Travel" to CategoryMark("CategoryTravel", "#12658A"),
    "Other" to CategoryMark("CategoryOther", "#4C5969")
)

internal val quickCategories = listOf(
    "Food & Dining" to "Food",
    "Shopping" to "Shopping",
    "Transportation" to "Transit",
    "Bills & Utilities" to "Bills"
)

internal fun categoryMark(name: String, custom: List<Rec> = emptyList()): CategoryMark {
    val label = name.trim()
    return defaultCategoryMarks.entries.firstOrNull { it.key.equals(label, true) }?.value
        ?: custom.firstOrNull { it.str("name").trim().equals(label, true) }
            ?.let { CategoryMark(it.librarySymbol(), it.libraryTone()) }
        ?: defaultCategoryMarks.getValue("Other")
}

internal fun BuddyModel.categoryMark(name: String) = categoryMark(name, rows("categories"))

@Composable
internal fun CategoryBadge(mark: CategoryMark, size: Int = 32) {
    val (background, foreground) = itemColors(mark.tone)
    Box(
        Modifier.size(size.dp).background(background, RoundedCornerShape((size / 3).dp)),
        contentAlignment = Alignment.Center
    ) {
        Glyph(mark.icon, if (size >= 36) 24 else 20, foreground)
    }
}

@Composable
internal fun CategoryChoice(
    vm: BuddyModel, selected: String, choices: List<String>, onSelect: (String) -> Unit
) = Choice("Category", selected, choices, leadingIcon = { name ->
    if (name != "All categories") CategoryBadge(vm.categoryMark(name))
}, onSelect = onSelect)
