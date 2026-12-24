package io.github.noahhhx.mimos.recipes

import kotlin.jvm.JvmInline
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

@JvmInline value class RecipeId(val value: String)

/**
 * What is ticked off while cooking one recipe, and the options picked (ADR-0045), and its title, so
 * a trail of followed recipes can name each one. A tick is the key `withOptions` gives a recipe's
 * line or step, which holds still while the picks change; one for a line the recipe no longer has
 * is never read. The picks are as chosen: the recipe's own rules say which stand.
 */
data class CookState(
    val title: String = "",
    val ingredients: Set<String> = emptySet(),
    val steps: Set<String> = emptySet(),
    val options: List<String> = emptyList(),
)

/**
 * The ticks of every recipe cooked since the app opened (ADR-0018, as the web keeps them for a
 * browser tab). Nothing is saved: they last as long as the app's process, and signing out clears
 * them.
 */
class CookBook {
    private val mutableStates = MutableStateFlow<Map<RecipeId, CookState>>(emptyMap())
    val states: StateFlow<Map<RecipeId, CookState>> = mutableStates.asStateFlow()

    /** Notes the recipe's [title], keeping any ticks it already has. */
    fun visit(id: RecipeId, title: String) = change(id) { it.copy(title = title) }

    fun toggleIngredient(id: RecipeId, key: String) =
        change(id) { it.copy(ingredients = it.ingredients.toggled(key)) }

    fun toggleStep(id: RecipeId, key: String) =
        change(id) { it.copy(steps = it.steps.toggled(key)) }

    /** Picks [options] for the recipe, in place of what it had; ticks stay. */
    fun choose(id: RecipeId, options: List<String>) = change(id) { it.copy(options = options) }

    /** What the recipe has ticked and picked so far. */
    fun read(id: RecipeId): CookState = states.value[id] ?: CookState()

    /** The title noted for [id], if the recipe was ever opened. */
    fun title(id: RecipeId): String? = states.value[id]?.title?.takeIf { it.isNotEmpty() }

    fun forget(id: RecipeId) = mutableStates.update { it - id }

    fun clear() {
        mutableStates.value = emptyMap()
    }

    private fun change(id: RecipeId, edit: (CookState) -> CookState) = mutableStates.update {
        it + (id to edit(it[id] ?: CookState()))
    }
}

private fun Set<String>.toggled(key: String): Set<String> =
    if (key in this) this - key else this + key
