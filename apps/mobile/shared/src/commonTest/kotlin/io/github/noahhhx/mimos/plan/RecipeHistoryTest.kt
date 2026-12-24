package io.github.noahhhx.mimos.plan

import io.github.noahhhx.mimos.api.models.CatalogIngredient
import io.github.noahhhx.mimos.api.models.MealType
import io.github.noahhhx.mimos.api.models.RecipeHistory
import io.github.noahhhx.mimos.api.models.RecipeSummary
import io.github.noahhhx.mimos.client.MimosJson
import io.github.noahhhx.mimos.log.LogWhat
import io.github.noahhhx.mimos.testcases.TestCases
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable private class Sketch(val id: String, val title: String, val tags: List<String>)

@Serializable
private class Eaten(
    val lastEaten: LocalDate,
    val dates: List<LocalDate>,
    val mealTypes: List<MealType>,
)

@Serializable private class FromCase(val today: LocalDate, val expected: LocalDate)

@Serializable private class AgoCase(val date: LocalDate, val today: LocalDate, val expected: String)

@Serializable
private class PickerCase(
    val about: String,
    val recipes: List<String>,
    val filter: String? = null,
    val mealType: MealType,
    val query: String,
    val expected: List<String>,
)

@Serializable
private class HistoryCases(
    val today: LocalDate,
    val recipes: Map<String, Sketch>,
    val history: Map<String, Eaten>,
    val ingredients: Map<String, String>,
    val historyFromCases: List<FromCase>,
    val agoTextCases: List<AgoCase>,
    val pickerCases: List<PickerCase>,
)

private val FILTERS =
    mapOf("ago" to HistoryFilter.Ago, "often" to HistoryFilter.Often, "new" to HistoryFilter.New)

private val cases = MimosJson.decodeFromString<HistoryCases>(TestCases.read("recipe-history.json"))

private fun recipe(key: String): RecipeSummary {
    val sketch = cases.recipes.getValue(key)
    return MimosJson.decodeFromString(
        """{"id":"${sketch.id}","title":"${sketch.title}","description":"","servings":2,
            "isLibrary":false,"tags":[${sketch.tags.joinToString(",") { "\"$it\"" }}],"nutrition":{},
            "createdAt":"2025-01-01T00:00:00Z","updatedAt":"2025-01-01T00:00:00Z"}"""
    )
}

private fun ingredient(slug: String): CatalogIngredient =
    MimosJson.decodeFromString(
        """{"slug":"$slug","name":"${cases.ingredients.getValue(slug)}","isShared":true,
            "basis":"PER_100_G","nutrition":{"calories":100}}"""
    )

/** The cases are the web's too (`libraries/test-cases`). */
class RecipeHistoryTest {
    @Test
    fun `the window opens on the Monday seven weeks back`() {
        assertTrue(cases.historyFromCases.isNotEmpty())
        for (case in cases.historyFromCases) {
            assertEquals(case.expected, historyFrom(case.today), "${case.today}")
        }
    }

    @Test
    fun `when a recipe was eaten reads as on the web`() {
        assertTrue(cases.agoTextCases.isNotEmpty())
        for (case in cases.agoTextCases) {
            assertEquals(case.expected, agoText(case.date, case.today), "${case.date}")
        }
    }

    @Test
    fun `the picker lists as on the web under each filter`() {
        assertTrue(cases.pickerCases.isNotEmpty())
        val history =
            cases.history.entries.associate { (key, eaten) ->
                val id = cases.recipes.getValue(key).id
                id to
                    MimosJson.decodeFromString<RecipeHistory>(
                        MimosJson.encodeToString(Eaten.serializer(), eaten)
                            .replaceFirst("{", "{\"recipeId\":\"$id\",")
                    )
            }
        for (case in cases.pickerCases) {
            val options =
                pickerOptions(
                    case.recipes.map(::recipe),
                    cases.ingredients.keys.map(::ingredient),
                    history,
                    case.filter?.let { FILTERS.getValue(it) },
                    case.mealType,
                    case.query,
                )
            val keys = options.map {
                when (it) {
                    is LogWhat.Recipe -> "recipe:${it.recipe.id.removePrefix("r-")}"
                    is LogWhat.Ingredient -> "ingredient:${it.entry.slug}"
                }
            }
            assertEquals(case.expected, keys, case.about)
        }
    }
}
