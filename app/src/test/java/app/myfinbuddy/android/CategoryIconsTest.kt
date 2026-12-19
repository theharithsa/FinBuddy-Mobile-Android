package app.myfinbuddy.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryIconsTest {
    @Test fun standardCategoriesUseDistinctArtworkAndQuickChoicesPointToTheRightLabels() {
        assertEquals(9, defaultCategoryMarks.values.map { it.icon }.toSet().size)
        assertTrue(defaultCategoryMarks.values.all { it.icon in categoryArtwork })
        assertEquals("CategoryUtilities", categoryMark(" Bills & utilities ").icon)
        assertEquals("CategoryOther", categoryMark("Unknown historical category").icon)
        assertEquals("CategoryTransport", categoryMark(quickCategories.single { it.second == "Transit" }.first).icon)
    }

    @Test fun existingCustomAndLegacyChoicesKeepTheirMeaning() {
        val custom = listOf(
            mapOf("name" to "Produce", "icon" to "groceries", "color" to "#045A47"),
            mapOf("name" to "Commute", "icon" to "🚗", "color" to "#305FA6")
        )
        assertEquals(CategoryMark("CategoryGroceries", "#045A47"), categoryMark("Produce", custom))
        assertEquals("CategoryTransport", categoryMark("commute", custom).icon)
    }
}
