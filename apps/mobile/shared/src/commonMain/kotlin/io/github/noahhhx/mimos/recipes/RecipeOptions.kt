package io.github.noahhhx.mimos.recipes

import io.github.noahhhx.mimos.api.models.IngredientQuantity
import io.github.noahhhx.mimos.api.models.MealPlanEntry
import io.github.noahhhx.mimos.api.models.Nutrition
import io.github.noahhhx.mimos.api.models.RecipeDetail
import io.github.noahhhx.mimos.api.models.RecipeOption
import io.github.noahhhx.mimos.api.models.RecipeOptionGroup
import io.github.noahhhx.mimos.api.models.RecipeOptionGroupKind
import io.github.noahhhx.mimos.api.models.RecipeOptionStep
import io.github.noahhhx.mimos.api.models.RecipeSummary
import kotlin.math.roundToLong

/*
 * Recipe options (ADR-0045), the one place their rules live, ported from the web's
 * `apps/web/src/lib/recipe-options.ts`: which options a pick leaves, what the recipe becomes with
 * them, and how they read. A screen asks this file and has no option rules of its own.
 * `libraries/test-cases/recipe-options.json` holds the cases both sides run. The web's `?options=`
 * link has no counterpart here: the app opens a planned meal's recipe with its picks directly.
 *
 * Servers before options leave `optionGroups`, `options`, and `hasOptions` out; that is the same
 * as none.
 */

/**
 * A recipe line as the cook's view and the plan, shopping, and log read it, with where it came
 * from.
 */
data class ViewLine(
    /**
     * Stable while picks change: its place in the recipe, or the option's id and its place in it.
     */
    val key: String,
    val line: IngredientQuantity,
    /**
     * The heading it goes under: its version's name, or "Extras" for every other option; null for
     * the recipe's own.
     */
    val from: String? = null,
)

data class ViewStep(
    val key: String,
    val instruction: String,
    /** The name of the option it came from; null for the recipe's own. */
    val from: String? = null,
)

/** A recipe with its picked options merged in: a plain recipe. */
data class OptionedRecipe(
    val ingredients: List<ViewLine>,
    /** Level with [ingredients] once an option is picked; the recipe's own before that. */
    val ingredientNutrition: List<Nutrition>,
    val steps: List<ViewStep>,
    val nutrition: Nutrition,
)

/** A recipe's option groups; none for a server that does not know them. */
fun groupsOf(recipe: RecipeDetail): List<RecipeOptionGroup> = recipe.optionGroups.orEmpty()

/** Whether a listed recipe has options to pick. */
fun hasOptions(recipe: RecipeSummary): Boolean = hasOptions(recipe.hasOptions, null)

/** Whether a recipe says so ([listed]) or has a group with an option; older servers say nothing. */
fun hasOptions(listed: Boolean?, groups: List<RecipeOptionGroup>?): Boolean =
    listed == true || groups.orEmpty().any { it.options.isNotEmpty() }

/** A group is a recipe's versions, and so is shown as tabs or a select, not tiles. */
fun isVersions(group: RecipeOptionGroup): Boolean = group.kind == RecipeOptionGroupKind.VERSION

/** What a group is called: its name, or "Versions". */
fun groupName(group: RecipeOptionGroup): String =
    if (isVersions(group)) "Versions" else group.name.orEmpty()

/** The rule a group is picked by, as the tile's group says it. */
fun pickRule(group: RecipeOptionGroup): String =
    if (group.kind == RecipeOptionGroupKind.PICK_ANY) "Pick any" else "Pick one"

/**
 * The picks that stand: ids the recipe has, in the recipe's order, with at most one from each group
 * that takes one (the group's first, as the server reads it, whatever the order given). Whatever
 * else was asked for, a stale id, is dropped.
 */
fun pickedIds(groups: List<RecipeOptionGroup>, ids: List<String>): List<String> =
    groups.flatMap { group ->
        val here = group.options.map { it.id }.filter { it in ids }
        if (group.kind == RecipeOptionGroupKind.PICK_ANY) here else here.take(1)
    }

/**
 * The picks after choosing [optionId]: VERSION and PICK_ONE replace what the group had, and
 * choosing the picked one again clears it; PICK_ANY toggles. An id no group has changes nothing.
 */
fun togglePick(
    groups: List<RecipeOptionGroup>,
    picked: List<String>,
    optionId: String,
): List<String> {
    val group =
        groups.find { each -> each.options.any { it.id == optionId } }
            ?: return pickedIds(groups, picked)
    val here = group.options.map { it.id }.toSet()
    val rest = picked.filter { it !in here }
    val on = optionId in picked
    return if (group.kind == RecipeOptionGroupKind.PICK_ANY) {
        pickedIds(groups, if (on) picked.filter { it != optionId } else picked + optionId)
    } else {
        pickedIds(groups, if (on) rest else rest + optionId)
    }
}

private fun pickedOptions(groups: List<RecipeOptionGroup>, ids: List<String>): List<RecipeOption> {
    val picked = pickedIds(groups, ids).toSet()
    return groups.flatMap { group -> group.options.filter { it.id in picked } }
}

/** The ids of the options a planned meal has; none for a server that does not know them. */
fun plannedOptionIds(entry: MealPlanEntry): List<String> = entry.options.orEmpty().map { it.id }

/** The names of the options a planned meal has, as the plan and the home say them. */
fun plannedOptionNames(entry: MealPlanEntry): String =
    entry.options.orEmpty().joinToString(", ") { it.name }

/** What picking an option adds per serving, in kcal; null when the option does not know. */
fun addedKcal(option: RecipeOption): Double? = option.nutrition.calories

/**
 * The recipe with [optionIds] picked, as a plain recipe: the option lines after the recipe's, each
 * option's steps after the step it names (0 is before the first; past the end is the end) in the
 * recipe's option order, and nutrition per serving that is the recipe's plus each option's. A value
 * the recipe does not know stays unknown, and one an option does not know adds nothing. With
 * nothing picked the nutrition is the recipe's own.
 */
fun RecipeDetail.withOptions(optionIds: List<String>): OptionedRecipe {
    val options = pickedOptions(groupsOf(this), optionIds)
    val baseNutrition = ingredientNutrition.orEmpty()
    val own = ingredients.mapIndexed { index, line -> ViewLine(index.toString(), line) }
    val ownSteps = steps.mapIndexed { index, step -> ViewStep(index.toString(), step.instruction) }
    if (options.isEmpty()) return OptionedRecipe(own, baseNutrition, ownSteps, nutrition)

    // The nutrition lines stay level with the ingredient lines, a recipe that types its own
    // nutrition included.
    val lines = own.toMutableList()
    val lineNutrition =
        ingredients.indices.map { baseNutrition.getOrNull(it) ?: Nutrition() }.toMutableList()
    val versions = groupsOf(this).any(::isVersions)
    for (option in options) {
        val from = if (versions) option.name else "Extras"
        option.ingredients.forEachIndexed { index, line ->
            lines += ViewLine("${option.id}:$index", line, from)
            lineNutrition += option.ingredientNutrition.getOrNull(index) ?: Nutrition()
        }
    }

    val merged = mutableListOf<ViewStep>()
    val last = steps.size
    for (position in 0..last) {
        if (position > 0) merged += ownSteps[position - 1]
        for (option in options) {
            option.steps.forEachIndexed { index, step ->
                if (afterStep(step, last) == position) {
                    merged += ViewStep("${option.id}:$index", step.instruction, option.name)
                }
            }
        }
    }
    return OptionedRecipe(
        lines,
        lineNutrition,
        merged,
        nutrition.plus(options.map { it.nutrition }),
    )
}

private fun afterStep(step: RecipeOptionStep, last: Int): Int = step.afterStep.coerceIn(0, last)

/** [this] plus what each of [extras] knows, to a tenth; a value [this] lacks stays unknown. */
private fun Nutrition.plus(extras: List<Nutrition>): Nutrition {
    fun sum(start: Double?, of: (Nutrition) -> Double?): Double? = start?.let { base ->
        // JavaScript's Math.round(x * 10) / 10: halves up.
        (extras.fold(base) { total, extra -> total + (of(extra) ?: 0.0) } * 10).roundToLong() / 10.0
    }
    return Nutrition(
        sum(calories) { it.calories },
        sum(proteinG) { it.proteinG },
        sum(carbsG) { it.carbsG },
        sum(fatG) { it.fatG },
    )
}
