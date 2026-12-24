package io.github.noahhhx.mimos.recipes

import io.github.noahhhx.mimos.api.models.MealPlanEntry
import io.github.noahhhx.mimos.api.models.MealType
import io.github.noahhhx.mimos.api.models.Nutrition
import io.github.noahhhx.mimos.api.models.PlannedOption
import io.github.noahhhx.mimos.api.models.RecipeDetail
import io.github.noahhhx.mimos.api.models.RecipeOptionGroup
import io.github.noahhhx.mimos.client.MimosJson
import io.github.noahhhx.mimos.testcases.TestCases
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

@Serializable private class Line(val key: String, val name: String, val from: String? = null)

@Serializable private class Step(val key: String, val instruction: String, val from: String? = null)

@Serializable
private class Merged(
    val ingredients: List<Line>,
    val steps: List<Step>,
    val ingredientNutrition: List<Nutrition>,
    val nutrition: Nutrition,
)

@Serializable
private class WithOptionsCase(
    val name: String,
    val recipe: String,
    val picks: List<String>,
    val expected: Merged,
)

@Serializable
private class ToggleCase(
    val name: String,
    val recipe: String,
    val picked: List<String>,
    val optionId: String,
    val expected: List<String>,
)

@Serializable
private class PickedCase(
    val name: String,
    val recipe: String,
    val ids: List<String>,
    val expected: List<String>,
)

@Serializable
private class Listed(
    val hasOptions: Boolean? = null,
    val optionGroups: List<RecipeOptionGroup>? = null,
)

@Serializable
private class HasOptionsCase(val name: String, val recipe: Listed, val expected: Boolean)

@Serializable
private class GroupRuleCase(val group: RecipeOptionGroup, val name: String, val rule: String)

@Serializable
private class PlannedCase(
    val name: String,
    val options: List<PlannedOption>? = null,
    val ids: List<String>,
    val names: String,
)

@Serializable
private class OptionCases(
    val recipes: Map<String, JsonObject>,
    val withOptionsCases: List<WithOptionsCase>,
    val toggleCases: List<ToggleCase>,
    val pickedCases: List<PickedCase>,
    val hasOptionsCases: List<HasOptionsCase>,
    val groupRuleCases: List<GroupRuleCase>,
    val plannedCases: List<PlannedCase>,
)

private val cases = MimosJson.decodeFromString<OptionCases>(TestCases.read("recipe-options.json"))

/** A case's recipe is a sketch of what the rules read; the rest of a recipe is filled in. */
private fun recipe(key: String): RecipeDetail {
    val rest =
        mapOf(
            "id" to JsonPrimitive("r"),
            "title" to JsonPrimitive("Recipe"),
            "description" to JsonPrimitive(""),
            "isLibrary" to JsonPrimitive(false),
            "tags" to MimosJson.encodeToJsonElement(emptyList<String>()),
            "nutritionSource" to JsonPrimitive("INGREDIENTS"),
            "pictures" to MimosJson.encodeToJsonElement(emptyList<String>()),
        )
    return MimosJson.decodeFromJsonElement<RecipeDetail>(
        JsonObject(rest + cases.recipes.getValue(key))
    )
}

private fun groups(key: String) = groupsOf(recipe(key))

private fun plannedEntry(options: List<PlannedOption>?) =
    MealPlanEntry(
        id = "e",
        date = LocalDate(2026, 12, 24),
        mealType = MealType.DINNER,
        servings = 2.0,
        diners = emptyList(),
        recipeId = "r",
        options = options,
    )

/** The cases are the web's too (`libraries/test-cases`). */
class RecipeOptionsTest {
    @Test
    fun `picked options merge into the recipe as the web's do`() {
        for (case in cases.withOptionsCases) {
            val view = recipe(case.recipe).withOptions(case.picks)
            assertEquals(
                case.expected.ingredients.map { listOf(it.key, it.name, it.from) },
                view.ingredients.map { listOf(it.key, it.line.name, it.from) },
                case.name,
            )
            assertEquals(
                case.expected.steps.map { listOf(it.key, it.instruction, it.from) },
                view.steps.map { listOf(it.key, it.instruction, it.from) },
                case.name,
            )
            assertEquals(case.expected.ingredientNutrition, view.ingredientNutrition, case.name)
            assertEquals(case.expected.nutrition, view.nutrition, case.name)
        }
    }

    @Test
    fun `choosing an option picks as the web's does`() {
        for (case in cases.toggleCases) {
            assertEquals(
                case.expected,
                togglePick(groups(case.recipe), case.picked, case.optionId),
                case.name,
            )
        }
    }

    @Test
    fun `the picks that stand are the web's`() {
        for (case in cases.pickedCases) {
            assertEquals(case.expected, pickedIds(groups(case.recipe), case.ids), case.name)
        }
    }

    @Test
    fun `a recipe has options when it says so or has a group with one`() {
        for (case in cases.hasOptionsCases) {
            assertEquals(
                case.expected,
                hasOptions(case.recipe.hasOptions, case.recipe.optionGroups),
                case.name,
            )
        }
    }

    @Test
    fun `a group reads its name and its rule`() {
        for (case in cases.groupRuleCases) {
            assertEquals(case.name, groupName(case.group), case.group.kind.name)
            assertEquals(case.rule, pickRule(case.group), case.group.kind.name)
        }
    }

    @Test
    fun `a planned meal's options read as ids and names`() {
        for (case in cases.plannedCases) {
            val entry = plannedEntry(case.options)
            assertEquals(case.ids, plannedOptionIds(entry), case.name)
            assertEquals(case.names, plannedOptionNames(entry), case.name)
        }
    }
}
