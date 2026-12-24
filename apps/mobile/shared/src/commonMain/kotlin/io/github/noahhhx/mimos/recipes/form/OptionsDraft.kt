package io.github.noahhhx.mimos.recipes.form

import io.github.noahhhx.mimos.api.models.IngredientQuantity
import io.github.noahhhx.mimos.api.models.RecipeDetail
import io.github.noahhhx.mimos.api.models.RecipeOption
import io.github.noahhhx.mimos.api.models.RecipeOptionGroupInput
import io.github.noahhhx.mimos.api.models.RecipeOptionGroupKind
import io.github.noahhhx.mimos.api.models.RecipeOptionInput
import io.github.noahhhx.mimos.api.models.RecipeOptionStep

/*
 * The recipe form's options as typed, rule for rule and word for word the web's
 * (`apps/web/src/lib/recipe-input.ts`, ADR-0045). `libraries/test-cases/recipe-input.json` holds
 * the cases both sides run.
 */

/**
 * How a recipe has options: none, Versions, or Build your own. Both lists are kept whichever style
 * is chosen, so switching never loses what was typed; only the chosen style's are saved.
 */
enum class OptionStyle {
    NONE,
    VERSIONS,
    BUILD,
}

/** Whether one or any of a group's options are picked. */
enum class GroupRule(val label: String) {
    PICK_ONE("Pick one"),
    PICK_ANY("Pick any"),
}

/**
 * A step an option adds, as typed: the number of the recipe's step it comes after ("0" is before
 * the first).
 */
data class OptionStepRow(val afterStep: String, val instruction: String = "")

/**
 * A version or an option as typed. [id] is set once the recipe has it, and is sent back so planned
 * meals keep it.
 */
data class OptionValues(
    val id: String? = null,
    val name: String = "",
    val ingredients: List<IngredientRow> = listOf(IngredientRow()),
    val steps: List<OptionStepRow> = emptyList(),
)

/** A group of Build your own: what it is called, and its rule. */
data class GroupValues(
    val name: String = "",
    val rule: GroupRule = GroupRule.PICK_ONE,
    val options: List<OptionValues> = listOf(OptionValues()),
)

data class OptionsValues(
    val style: OptionStyle = OptionStyle.NONE,
    val versions: List<OptionValues> = emptyList(),
    val groups: List<GroupValues> = emptyList(),
)

/** A recipe's options as typed: its versions, or its groups, or neither. */
internal fun optionsOf(recipe: RecipeDetail): OptionsValues {
    val groups = recipe.optionGroups.orEmpty().filter { it.options.isNotEmpty() }
    val versions = groups.find { it.kind == RecipeOptionGroupKind.VERSION }
    return when {
        versions != null ->
            OptionsValues(OptionStyle.VERSIONS, versions.options.map(::optionRowOf), emptyList())
        groups.isNotEmpty() ->
            OptionsValues(
                OptionStyle.BUILD,
                emptyList(),
                groups.map { group ->
                    GroupValues(
                        group.name.orEmpty(),
                        if (group.kind == RecipeOptionGroupKind.PICK_ANY) GroupRule.PICK_ANY
                        else GroupRule.PICK_ONE,
                        group.options.map(::optionRowOf),
                    )
                },
            )
        else -> OptionsValues()
    }
}

private fun optionRowOf(option: RecipeOption) =
    OptionValues(
        option.id,
        option.name,
        option.ingredients.map(::rowOf),
        option.steps.map { OptionStepRow(it.afterStep.toString(), it.instruction) },
    )

/** Whether anything was typed into a row; an untouched one is not an ingredient. */
internal fun IngredientRow.touched(): Boolean =
    name.trim() != "" || unit.trim() != "" || quantity.trim() != ""

private fun OptionValues.touched(): Boolean =
    name.trim() != "" ||
        ingredients.any { it.touched() } ||
        steps.any { it.instruction.isNotBlank() }

private fun GroupValues.touched(): Boolean = name.trim() != "" || options.any { it.touched() }

/**
 * The options after choosing a style. Typed options are kept, never dropped: versions become one
 * Pick one group when no group was typed, and a single Pick one group becomes the versions, so
 * going there and back keeps them; anything that cannot carry over waits under its own style.
 */
fun OptionsValues.withStyle(style: OptionStyle): OptionsValues {
    var versions = versions
    var groups = groups
    if (style == OptionStyle.VERSIONS) {
        val single =
            groups.size == 1 &&
                groups[0].rule == GroupRule.PICK_ONE &&
                groups[0].options.any { it.touched() }
        if (single && (this.style == OptionStyle.BUILD || versions.none { it.touched() })) {
            versions = groups[0].options
        }
        if (versions.isEmpty()) versions = listOf(OptionValues())
    }
    if (style == OptionStyle.BUILD) {
        if (groups.none { it.touched() } && versions.any { it.touched() }) {
            groups = listOf(GroupValues("Version", GroupRule.PICK_ONE, versions))
        }
        if (groups.isEmpty()) groups = listOf(GroupValues())
    }
    return OptionsValues(style, versions, groups)
}

/**
 * The ingredient lines of some rows, leaving out untouched ones. A problem is named by [label],
 * given the row's place counted from 1 among the rows as typed, so it points at what the author
 * sees.
 */
internal fun linesOf(
    rows: List<IngredientRow>,
    label: (Int) -> String,
    errors: MutableList<String>,
): List<IngredientQuantity> {
    val lines = mutableListOf<IngredientQuantity>()
    rows.forEachIndexed { index, row ->
        if (!row.touched()) return@forEachIndexed
        val name = row.name.trim()
        val amount = row.quantity.trim()
        val place = label(index + 1)
        if (name == "") errors += "$place needs a name."
        val quantity = if (amount == "") null else jsNumber(amount)
        if (quantity != null && !(quantity.isFinite() && quantity > 0)) {
            errors += "$place's amount must be more than 0, or blank."
        }
        lines +=
            IngredientQuantity(
                name = name,
                quantity = quantity,
                unit = row.unit.trim().ifEmpty { null },
                note = row.note.trim().ifEmpty { null },
                catalogSlug = (row.link as? RowLink.Entry)?.slug,
                recipeId = (row.link as? RowLink.Recipe)?.id,
            )
    }
    return lines
}

/**
 * What the options send: nothing for None, one VERSION group for Versions, the groups for Build
 * your own. Untouched versions, options, and groups are left out. [stepCount] is the recipe's
 * steps; an option's step goes after one of them, or at the end.
 */
internal fun OptionsValues.toGroupInputs(
    stepCount: Int,
    errors: MutableList<String>,
): List<RecipeOptionGroupInput> {
    if (style == OptionStyle.VERSIONS) {
        val sent = sentOptions(versions, "Version", "versions", stepCount, errors)
        return if (sent.isEmpty()) emptyList()
        else listOf(RecipeOptionGroupInput(RecipeOptionGroupKind.VERSION, sent))
    }
    if (style != OptionStyle.BUILD) return emptyList()
    val sentGroups = mutableListOf<RecipeOptionGroupInput>()
    groups.forEachIndexed { index, group ->
        if (!group.touched()) return@forEachIndexed
        val name = group.name.trim()
        val label = if (name == "") "Group ${index + 1}" else name
        if (name == "") errors += "$label needs a name."
        val sent =
            sentOptions(
                group.options,
                "Option",
                "options in $label",
                stepCount,
                errors,
                " in $label",
            )
        if (sent.isEmpty()) errors += "$label needs an option."
        sentGroups +=
            RecipeOptionGroupInput(
                if (group.rule == GroupRule.PICK_ANY) RecipeOptionGroupKind.PICK_ANY
                else RecipeOptionGroupKind.PICK_ONE,
                sent,
                name,
            )
    }
    return sentGroups
}

/**
 * The options of one group, each with its problems named by its name, or its place when it has
 * none.
 */
private fun sentOptions(
    options: List<OptionValues>,
    noun: String,
    plural: String,
    stepCount: Int,
    errors: MutableList<String>,
    where: String = "",
): List<RecipeOptionInput> {
    val sent = mutableListOf<RecipeOptionInput>()
    val seen = mutableMapOf<String, String>()
    val repeated = LinkedHashSet<String>()
    options.forEachIndexed { index, option ->
        if (!option.touched()) return@forEachIndexed
        val name = option.name.trim()
        val label = if (name == "") "$noun ${index + 1}$where" else "$noun \"$name\"$where"
        if (name == "") {
            errors += "$label needs a name."
        } else if (name.lowercase() in seen) {
            repeated += seen.getValue(name.lowercase())
        } else {
            seen[name.lowercase()] = name
        }
        val ingredients = linesOf(option.ingredients, { n -> "$label, ingredient $n" }, errors)
        val steps =
            option.steps
                .filter { it.instruction.isNotBlank() }
                .map {
                    RecipeOptionStep(afterStepOf(it.afterStep, stepCount), it.instruction.trim())
                }
        if (ingredients.isEmpty() && steps.isEmpty()) {
            errors += "$label needs an ingredient or a step."
        }
        sent += RecipeOptionInput(name, ingredients, steps, option.id?.takeIf { it.isNotEmpty() })
    }
    for (name in repeated) errors += "Two $plural are called \"$name\"."
    return sent
}

/**
 * The step an option's step comes after, as typed: a whole number from 0 (before the first) to the
 * recipe's last.
 */
private fun afterStepOf(typed: String, stepCount: Int): Int {
    val number = kotlin.math.floor(jsNumber(typed))
    return if (number.isFinite()) number.coerceIn(0.0, stepCount.toDouble()).toInt() else 0
}
