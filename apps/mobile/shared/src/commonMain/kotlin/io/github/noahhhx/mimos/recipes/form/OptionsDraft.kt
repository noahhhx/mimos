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
    /**
     * Set once the versions and a single Pick one group are one list typed in two styles; see
     * [withStyle].
     */
    val linked: Boolean = false,
)

/** The most characters a group's or an option's name takes. */
internal const val OPTION_NAME_MAX = 100

/**
 * One list of ingredient rows in the form: the recipe's own, a version's, or an option's of a
 * group. A version or an option is also what [OptionsValues.optionAt] finds by it.
 */
sealed interface RowSet {
    data object Recipe : RowSet

    data class Version(val index: Int) : RowSet

    data class Option(val group: Int, val index: Int) : RowSet
}

/** The version or option at [at], if the form has one there. */
internal fun OptionsValues.optionAt(at: RowSet): OptionValues? =
    when (at) {
        RowSet.Recipe -> null
        is RowSet.Version -> versions.getOrNull(at.index)
        is RowSet.Option -> groups.getOrNull(at.group)?.options?.getOrNull(at.index)
    }

/** These options with the one at [at] changed; unchanged if there is none there. */
internal fun OptionsValues.withOption(
    at: RowSet,
    change: (OptionValues) -> OptionValues,
): OptionsValues =
    when (at) {
        RowSet.Recipe -> this
        is RowSet.Version ->
            copy(
                versions =
                    versions.mapIndexed { i, each -> if (i == at.index) change(each) else each }
            )
        is RowSet.Option ->
            copy(
                groups =
                    groups.mapIndexed { g, group ->
                        if (g != at.group) group
                        else
                            group.copy(
                                options =
                                    group.options.mapIndexed { i, each ->
                                        if (i == at.index) change(each) else each
                                    }
                            )
                    }
            )
    }

/** These options without the version or option at [at]. */
internal fun OptionsValues.withoutOption(at: RowSet): OptionsValues =
    when (at) {
        RowSet.Recipe -> this
        is RowSet.Version -> copy(versions = versions.filterIndexed { i, _ -> i != at.index })
        is RowSet.Option ->
            copy(
                groups =
                    groups.mapIndexed { g, group ->
                        if (g != at.group) group
                        else
                            group.copy(
                                options = group.options.filterIndexed { i, _ -> i != at.index }
                            )
                    }
            )
    }

/** The rows of [set], or none when the form has no such list. */
internal fun RecipeDraft.rowsOf(set: RowSet): List<IngredientRow>? =
    if (set == RowSet.Recipe) ingredients else options.optionAt(set)?.ingredients

/** This form with the rows of [set] changed; unchanged when it has no such list. */
internal fun RecipeDraft.withRows(
    set: RowSet,
    change: (List<IngredientRow>) -> List<IngredientRow>,
): RecipeDraft =
    if (set == RowSet.Recipe) copy(ingredients = change(ingredients))
    else copy(options = options.withOption(set) { it.copy(ingredients = change(it.ingredients)) })

/**
 * Every list of rows the form shows: its own, then each version's or option's of the chosen style.
 */
internal fun RecipeDraft.rowSets(): List<RowSet> =
    listOf(RowSet.Recipe) +
        when (options.style) {
            OptionStyle.NONE -> emptyList()
            OptionStyle.VERSIONS -> options.versions.indices.map(RowSet::Version)
            OptionStyle.BUILD ->
                options.groups.flatMapIndexed { g, group ->
                    group.options.indices.map { RowSet.Option(g, it) }
                }
        }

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
 * The options after choosing a style. Typed options are kept, never dropped. Versions are a single
 * Pick one group's options, so they carry over both ways: versions become one Pick one group when
 * no group was typed, and a single Pick one group becomes the versions when none were typed or the
 * two are already one ([linked]). From then on whichever style was being edited flows into the
 * other on the next switch, so going there and back keeps every edit. Anything else that cannot
 * carry over waits under its own style.
 */
fun OptionsValues.withStyle(style: OptionStyle): OptionsValues {
    var versions = versions
    var groups = groups
    var linked = linked
    val single =
        groups.size == 1 &&
            groups[0].rule == GroupRule.PICK_ONE &&
            groups[0].options.any { it.touched() }
    if (style == OptionStyle.VERSIONS) {
        if (
            single &&
                ((this.style == OptionStyle.BUILD && linked) || versions.none { it.touched() })
        ) {
            versions = groups[0].options
            linked = true
        }
        if (versions.isEmpty()) versions = listOf(OptionValues())
    }
    if (style == OptionStyle.BUILD) {
        if (
            this.style == OptionStyle.VERSIONS &&
                linked &&
                groups.size == 1 &&
                groups[0].rule == GroupRule.PICK_ONE
        ) {
            groups = listOf(groups[0].copy(options = versions))
        } else if (groups.none { it.touched() } && versions.any { it.touched() }) {
            groups = listOf(GroupValues("Version", GroupRule.PICK_ONE, versions))
            linked = true
        }
        if (groups.isEmpty()) groups = listOf(GroupValues())
    }
    return OptionsValues(style, versions, groups, linked)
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
 * your own. Untouched versions, options, and groups are left out. [rows] are the form's step rows,
 * blank ones too: an option's step goes after one of them, or at the end.
 */
internal fun OptionsValues.toGroupInputs(
    rows: List<String>,
    errors: MutableList<String>,
): List<RecipeOptionGroupInput> {
    if (style == OptionStyle.VERSIONS) {
        val sent = sentOptions(versions, "Version", "versions", rows, errors)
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
                rows,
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
    rows: List<String>,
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
                    RecipeOptionStep(afterStepOf(it.afterStep, rows), it.instruction.trim())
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
 * The step an option's step comes after, as the form numbers its rows ("0" is before the first), as
 * the recipe numbers its steps once blank rows are left out: how many written steps lie in the rows
 * up to it. Past the last row is the end.
 */
private fun afterStepOf(typed: String, rows: List<String>): Int {
    val number = kotlin.math.floor(jsNumber(typed))
    val upTo = if (number.isFinite()) number.coerceIn(0.0, rows.size.toDouble()).toInt() else 0
    return rows.take(upTo).count { it.isNotBlank() }
}

/**
 * The numbers an option's step can come after: 0 and each step row's own number, plus [typed] if it
 * is past them.
 */
fun afterStepChoices(typed: String, rowCount: Int): List<String> {
    val choices = (0..rowCount).map { it.toString() }
    return if (typed in choices) choices else choices + typed
}

/**
 * The options after step row [index] (from 0) is deleted: what came after a later row moves up by
 * one, and what came after the deleted row itself comes after the one before it. Versions and
 * groups alike.
 */
fun OptionsValues.withStepRemoved(index: Int): OptionsValues {
    val removed = index + 1
    fun moved(option: OptionValues) =
        option.copy(
            steps =
                option.steps.map { step ->
                    val after = kotlin.math.floor(jsNumber(step.afterStep))
                    if (after.isFinite() && after >= removed) {
                        step.copy(afterStep = (after - 1).toLong().toString())
                    } else step
                }
        )
    return copy(
        versions = versions.map(::moved),
        groups = groups.map { it.copy(options = it.options.map(::moved)) },
    )
}
