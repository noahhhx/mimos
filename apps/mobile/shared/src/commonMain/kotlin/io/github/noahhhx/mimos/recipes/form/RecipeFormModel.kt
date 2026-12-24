package io.github.noahhhx.mimos.recipes.form

import io.github.noahhhx.mimos.api.apis.RecipesApi
import io.github.noahhhx.mimos.api.models.CatalogIngredient
import io.github.noahhhx.mimos.api.models.IngredientLineStatus
import io.github.noahhhx.mimos.api.models.Nutrition
import io.github.noahhhx.mimos.api.models.NutritionSource
import io.github.noahhhx.mimos.api.models.RecipeDetail
import io.github.noahhhx.mimos.api.models.RecipeSummary
import io.github.noahhhx.mimos.client.ApiProblem
import io.github.noahhhx.mimos.ingredients.CheckedIngredient
import io.github.noahhhx.mimos.ingredients.NewIngredientDraft
import io.github.noahhhx.mimos.ingredients.SavedIngredient
import io.github.noahhhx.mimos.ingredients.checkInput
import io.github.noahhhx.mimos.ingredients.saveIngredient
import io.github.noahhhx.mimos.ingredients.withIngredient
import io.github.noahhhx.mimos.recipes.pictures.MAX_PICTURES
import io.github.noahhhx.mimos.recipes.pictures.Pick
import io.github.noahhhx.mimos.recipes.pictures.PickedPicture
import io.github.noahhhx.mimos.recipes.pictures.PictureApi
import io.github.noahhhx.mimos.recipes.pictures.PictureDraft
import io.github.noahhhx.mimos.recipes.pictures.PictureShrinker
import io.github.noahhhx.mimos.recipes.pictures.Shrunk
import io.github.noahhhx.mimos.recipes.pictures.syncPictures
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The calculated nutrition for the form as it stands. */
sealed interface Estimate {
    /** Nothing to calculate: nutrition is typed in, or servings is not a whole number to 50. */
    data object None : Estimate

    /** Waiting for the pause after typing, or for the answer; [last] is shown meanwhile. */
    data class Pending(val last: Ready?) : Estimate

    data object Failed : Estimate

    /** [statuses] is keyed by form row, for each row that was sent. */
    data class Ready(val nutrition: Nutrition, val statuses: Map<Int, IngredientLineStatus>) :
        Estimate
}

/**
 * The new ingredient being added from ingredient row [row] of [set], the recipe's own list unless
 * it is an option's (ADR-0016).
 */
data class RowIngredient(
    val row: Int,
    val draft: NewIngredientDraft,
    val set: RowSet = RowSet.Recipe,
)

sealed interface RecipeFormState {
    /** No form is open. */
    data object Closed : RecipeFormState

    /** Loading what the form searches (and the recipe, for an edit). */
    data object Loading : RecipeFormState

    data class Failed(val message: String) : RecipeFormState

    /**
     * The form. [recipeId] is the recipe being edited, null for a new one until its first save.
     * [recipes] are the household's own, never the recipe itself. [errors] are the last save's,
     * shown at the top. [pictures] are kept apart from [draft] because they are saved apart from it
     * (ADR-0023); [pictureProblems] are the last pick's, said beside them.
     */
    data class Editing(
        val recipeId: String?,
        val draft: RecipeDraft,
        val catalog: List<CatalogIngredient>,
        val recipes: List<RecipeSummary>,
        val pictures: PictureDraft = PictureDraft(),
        val estimates: Map<RowSet, Estimate> = emptyMap(),
        val adding: RowIngredient? = null,
        val errors: List<String> = emptyList(),
        val saving: Boolean = false,
        val shrinking: Boolean = false,
        val pictureProblems: List<String> = emptyList(),
    ) : RecipeFormState {
        /** The recipe's own nutrition estimate. */
        val estimate: Estimate
            get() = estimateOf(RowSet.Recipe)

        /**
         * The estimate of one list of rows: nothing for a recipe's options until they are asked
         * for.
         */
        fun estimateOf(set: RowSet): Estimate = estimates[set] ?: Estimate.None

        val bySlug: Map<String, CatalogIngredient> = catalog.associateBy { it.slug }
        val byRecipeId: Map<String, RecipeSummary> = recipes.associateBy { it.id }
    }
}

/**
 * The recipe form, for a new recipe or an edit, as the web's `recipe-form.tsx`: ingredient lines
 * linked to the catalog or the household's recipes as they are typed and picked, a new ingredient
 * added from a line, and the nutrition estimate kept up to date [estimateDelayMillis] after the
 * last change to what it is sent. Save sends the fields, then the picture changes through
 * [pictureApi]; if a picture fails, the form stays open with the rest still to send, now editing
 * the recipe it saved, so saving again never creates it twice. [onSaved] gets the saved recipe.
 * [api] is asked for on every call, because the instance can change.
 */
class RecipeFormModel(
    private val scope: CoroutineScope,
    private val api: () -> RecipesApi,
    private val pictureApi: PictureApi,
    private val shrinker: PictureShrinker,
    private val onSaved: (RecipeDetail) -> Unit,
    private val estimateDelayMillis: Long = ESTIMATE_DELAY_MILLIS,
) {
    private val mutableState = MutableStateFlow<RecipeFormState>(RecipeFormState.Closed)
    val state: StateFlow<RecipeFormState> = mutableState.asStateFlow()

    private var openedFor: String? = null
    private var loadJob: Job? = null
    private var saveJob: Job? = null
    private var ingredientJob: Job? = null
    private var shrinkJob: Job? = null

    /** What each list of rows was last asked about, and the answer awaited. */
    private val requested = mutableMapOf<RowSet, EstimateRequest>()
    private val estimateJobs = mutableMapOf<RowSet, Job>()
    private var picks = 0

    /** Opens the form for the recipe [recipeId], or for a new recipe. */
    fun open(recipeId: String?) {
        close()
        openedFor = recipeId
        mutableState.value = RecipeFormState.Loading
        loadJob = scope.launch {
            val loaded =
                try {
                    coroutineScope {
                        val catalog = async { api().listIngredients().body() }
                        val mine = async { api().listMyRecipes().body() }
                        val recipe = recipeId?.let { async { api().getRecipe(it).body() } }?.await()
                        RecipeFormState.Editing(
                            recipeId = recipeId,
                            draft = draftOf(recipe),
                            pictures = PictureDraft.of(recipe?.pictures.orEmpty().map { it.id }),
                            catalog = catalog.await(),
                            // A recipe never offers itself as something it can use.
                            recipes = mine.await().filter { it.id != recipeId },
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    RecipeFormState.Failed(describe(failure, "Could not load the recipe."))
                }
            mutableState.value = loaded
            estimateIfChanged()
        }
    }

    fun retry() = open(openedFor)

    /** Closes the form, dropping what was typed and anything in flight. */
    fun close() {
        for (job in listOf(loadJob, saveJob, ingredientJob, shrinkJob)) job?.cancel()
        estimateJobs.values.forEach { it.cancel() }
        estimateJobs.clear()
        requested.clear()
        mutableState.value = RecipeFormState.Closed
    }

    /** Any change to the recipe's own fields: title, times, nutrition, and the like. */
    fun edit(change: (RecipeDraft) -> RecipeDraft) = changeDraft(change)

    /*
     * The ingredient rows of the recipe or of one of its versions or options: each takes the [set]
     * it is for, which is the recipe's own unless it is given.
     */

    fun editRow(index: Int, set: RowSet = RowSet.Recipe, change: (IngredientRow) -> IngredientRow) =
        changeRow(set, index, change)

    /** Types a row's name, which may link it, keep its link, or drop it ([retype]). */
    fun typeName(index: Int, name: String, set: RowSet = RowSet.Recipe) = changeEditing { form ->
        form.withRow(set, index) { retype(it, name, form.catalog, form.bySlug, form.byRecipeId) }
    }

    fun pick(index: Int, entry: CatalogIngredient, set: RowSet = RowSet.Recipe) =
        changeRow(set, index) { pickEntry(it, entry) }

    fun pick(index: Int, recipe: RecipeSummary, set: RowSet = RowSet.Recipe) =
        changeRow(set, index) { pickRecipe(it, recipe) }

    fun dontCount(index: Int, set: RowSet = RowSet.Recipe) = changeRow(set, index, ::dontCount)

    fun addIngredient(set: RowSet = RowSet.Recipe) = changeDraft {
        it.withRows(set) { rows -> rows + IngredientRow() }
    }

    fun removeIngredient(index: Int, set: RowSet = RowSet.Recipe) = changeEditing { form ->
        val adding = form.adding?.takeIf { it.set == set }
        form.copy(
            draft = form.draft.withRows(set) { rows -> rows.filterIndexed { i, _ -> i != index } },
            adding =
                when {
                    adding == null -> form.adding
                    adding.row < index -> adding
                    adding.row == index -> null
                    else -> adding.copy(row = adding.row - 1)
                },
        )
    }

    /** Moves a row one place, and the new ingredient open on it, if any, with it. */
    fun moveIngredient(from: Int, to: Int, set: RowSet = RowSet.Recipe) = changeEditing { form ->
        val rows = form.draft.rowsOf(set).orEmpty()
        if (from !in rows.indices || to !in rows.indices) return@changeEditing form
        val moved = rows.toMutableList().apply { add(to, removeAt(from)) }
        val adding = form.adding?.takeIf { it.set == set }
        form.copy(
            draft = form.draft.withRows(set) { moved },
            adding =
                when (adding?.row) {
                    from -> adding.copy(row = to)
                    to -> adding.copy(row = from)
                    else -> form.adding
                },
        )
    }

    /*
     * The recipe's options (ADR-0045). Taking a version, group, or option away or choosing another
     * style closes the new ingredient open on one of their rows, whose place has changed.
     */

    /** Chooses None, Versions, or Build your own, keeping what was typed ([withStyle]). */
    fun chooseStyle(style: OptionStyle) = changeOptions { it.withStyle(style) }

    fun addVersion() = changeOptions { it.copy(versions = it.versions + OptionValues()) }

    fun addGroup() = changeOptions { it.copy(groups = it.groups + GroupValues()) }

    fun removeGroup(index: Int) = changeOptions {
        it.copy(groups = it.groups.filterIndexed { i, _ -> i != index })
    }

    fun editGroup(index: Int, change: (GroupValues) -> GroupValues) = changeOptions {
        it.copy(
            groups = it.groups.mapIndexed { i, group -> if (i == index) change(group) else group }
        )
    }

    fun addOption(group: Int) = editGroup(group) { it.copy(options = it.options + OptionValues()) }

    /** Changes the name or the steps of the version or option at [at]. */
    fun editOption(at: RowSet, change: (OptionValues) -> OptionValues) = changeOptions {
        it.withOption(at, change)
    }

    fun removeOption(at: RowSet) = changeOptions { it.withoutOption(at) }

    private fun changeOptions(change: (OptionsValues) -> OptionsValues) = changeEditing { form ->
        form.copy(
            draft = form.draft.copy(options = change(form.draft.options)),
            adding = form.adding?.takeIf { it.set == RowSet.Recipe },
        )
    }

    fun addStep() = changeDraft { it.copy(steps = it.steps + "") }

    fun editStep(index: Int, text: String) = changeDraft { draft ->
        draft.copy(steps = draft.steps.mapIndexed { i, step -> if (i == index) text else step })
    }

    fun removeStep(index: Int) = changeDraft { draft ->
        draft.copy(
            steps = draft.steps.filterIndexed { i, _ -> i != index },
            options = draft.options.withStepRemoved(index),
        )
    }

    /** Opens the new ingredient on row [index], named as the row is, its basis from the unit. */
    fun startNewIngredient(index: Int, set: RowSet = RowSet.Recipe) = changeEditing { form ->
        val row = form.draft.rowsOf(set)?.getOrNull(index) ?: return@changeEditing form
        form.copy(
            adding =
                RowIngredient(
                    index,
                    NewIngredientDraft(row.name.trim(), basisForUnit(row.unit)),
                    set,
                )
        )
    }

    fun editNewIngredient(change: (NewIngredientDraft) -> NewIngredientDraft) =
        changeEditing { form ->
            form.copy(adding = form.adding?.let { it.copy(draft = change(it.draft)) })
        }

    fun cancelNewIngredient() = changeEditing { it.copy(adding = null) }

    /**
     * Saves the new ingredient as one of the household's own, adds it to what the form searches,
     * and links its row to it. Its row may have moved meanwhile; if the row was removed, the
     * ingredient is still saved and searchable.
     */
    fun saveNewIngredient() {
        val form = mutableState.value as? RecipeFormState.Editing ?: return
        val adding = form.adding?.draft?.takeIf { !it.saving } ?: return
        val input =
            when (val checked = adding.checkInput()) {
                is CheckedIngredient.Invalid -> {
                    editNewIngredient { it.copy(error = checked.message) }
                    return
                }
                is CheckedIngredient.Valid -> checked.input
            }
        editNewIngredient { it.copy(saving = true) }
        ingredientJob = scope.launch {
            when (val saved = api().saveIngredient(input)) {
                is SavedIngredient.Failed ->
                    editNewIngredient { it.copy(saving = false, error = saved.message) }
                is SavedIngredient.Created ->
                    changeEditing { current ->
                        val open = current.adding
                        val catalog = withIngredient(current.catalog, saved.ingredient)
                        if (open == null) current.copy(catalog = catalog)
                        else
                            current.copy(catalog = catalog, adding = null).withRow(
                                open.set,
                                open.row,
                            ) {
                                pickEntry(it, saved.ingredient)
                            }
                    }
            }
        }
    }

    /**
     * Shrinks each of [picked] in turn and adds those that could be after the form's pictures, up
     * to [MAX_PICTURES]. Nothing reaches the API until the form is saved.
     */
    fun addPictures(picked: List<PickedPicture>) {
        val form = mutableState.value as? RecipeFormState.Editing ?: return
        if (form.shrinking || form.saving || picked.isEmpty()) return
        changeEditing { it.copy(shrinking = true, pictureProblems = emptyList()) }
        shrinkJob = scope.launch {
            val ready = mutableListOf<Pick>()
            val problems = mutableListOf<String>()
            for (each in picked) {
                when (val shrunk = shrinker.shrink(each)) {
                    is Shrunk.Ready -> ready += Pick("pick-${++picks}", shrunk.prepared)
                    is Shrunk.Failed -> problems += shrunk.message
                }
            }
            changeEditing { current ->
                val (pictures, leftOut) = current.pictures.add(ready)
                val full =
                    if (leftOut == 0) emptyList()
                    else listOf("A recipe can have $MAX_PICTURES pictures. $leftOut were left out.")
                current.copy(
                    pictures = pictures,
                    shrinking = false,
                    pictureProblems = problems + full,
                )
            }
        }
    }

    fun removePicture(index: Int) = changeEditing {
        if (it.saving || it.shrinking) it else it.copy(pictures = it.pictures.remove(index))
    }

    /** Saves the recipe, or shows every problem with the form at its top. */
    fun save() {
        val form = mutableState.value as? RecipeFormState.Editing ?: return
        if (form.saving || form.shrinking) return
        val input =
            when (val checked = form.draft.toRecipeInput()) {
                is CheckedRecipe.Invalid -> {
                    changeEditing { it.copy(errors = checked.errors) }
                    return
                }
                is CheckedRecipe.Valid -> checked.input
            }
        changeEditing { it.copy(saving = true, errors = emptyList()) }
        saveJob = scope.launch {
            val saved =
                try {
                    val id = form.recipeId
                    if (id != null) api().replaceRecipe(id, input).body()
                    else api().createRecipe(input).body()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    val message = describe(failure, "Could not save the recipe.")
                    changeEditing { it.copy(saving = false, errors = listOf(message)) }
                    return@launch
                }
            changeEditing { it.copy(recipeId = saved.id) }
            if (form.pictures.hasChanges) {
                val synced = syncPictures(pictureApi, saved.id, form.pictures)
                changeEditing { it.copy(pictures = synced.draft) }
                if (synced.error != null) {
                    changeEditing { it.copy(saving = false, errors = listOf(synced.error)) }
                    return@launch
                }
            }
            onSaved(saved)
        }
    }

    private fun changeDraft(change: (RecipeDraft) -> RecipeDraft) = changeEditing {
        it.copy(draft = change(it.draft))
    }

    private fun changeRow(set: RowSet, index: Int, change: (IngredientRow) -> IngredientRow) =
        changeEditing {
            it.withRow(set, index, change)
        }

    private fun changeEditing(change: (RecipeFormState.Editing) -> RecipeFormState.Editing) {
        mutableState.update { if (it is RecipeFormState.Editing) change(it) else it }
        estimateIfChanged()
    }

    /**
     * Asks for each list's estimate again when what it would be sent changes, rows included, so the
     * statuses always land on the rows they are for. Typing anywhere else asks nothing. The
     * recipe's own is asked for while it is calculated from its ingredients; a version's or an
     * option's always is, as what it adds is always calculated.
     */
    private fun estimateIfChanged() {
        val form = mutableState.value as? RecipeFormState.Editing ?: return
        val sets = form.draft.rowSets()
        for (gone in requested.keys - sets.toSet()) {
            requested.remove(gone)
            estimateJobs.remove(gone)?.cancel()
        }
        mutableState.update {
            if (it is RecipeFormState.Editing)
                it.copy(estimates = it.estimates.filterKeys { k -> k in sets })
            else it
        }
        for (set in sets) estimateIfChanged(set, form)
    }

    private fun estimateIfChanged(set: RowSet, form: RecipeFormState.Editing) {
        val request =
            if (set == RowSet.Recipe) {
                if (form.draft.nutritionSource == NutritionSource.INGREDIENTS) {
                    form.draft.toEstimateInput()
                } else null
            } else form.draft.rowsOf(set)?.let { estimateOf(form.draft.servings, it) }
        if (request == requested[set]) return
        if (request == null) requested.remove(set) else requested[set] = request
        estimateJobs.remove(set)?.cancel()
        if (request == null) {
            setEstimate(set, Estimate.None)
            return
        }
        val last =
            when (val shown = form.estimateOf(set)) {
                is Estimate.Ready -> shown
                is Estimate.Pending -> shown.last
                else -> null
            }
        setEstimate(set, Estimate.Pending(last))
        estimateJobs[set] = scope.launch {
            delay(estimateDelayMillis)
            val estimate =
                try {
                    val answer = api().estimateRecipeNutrition(request.input).body()
                    Estimate.Ready(answer.nutrition, request.rows.zip(answer.lines).toMap())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    Estimate.Failed
                }
            setEstimate(set, estimate)
        }
    }

    private fun setEstimate(set: RowSet, estimate: Estimate) = mutableState.update {
        if (it is RecipeFormState.Editing) it.copy(estimates = it.estimates + (set to estimate))
        else it
    }

    private fun describe(failure: Exception, rejected: String): String =
        if (failure is ApiProblem) failure.detail ?: rejected else "Could not reach the server."

    companion object {
        const val ESTIMATE_DELAY_MILLIS = 300L
    }
}

private fun RecipeFormState.Editing.withRow(
    set: RowSet,
    index: Int,
    change: (IngredientRow) -> IngredientRow,
): RecipeFormState.Editing =
    copy(
        draft =
            draft.withRows(set) { rows ->
                rows.mapIndexed { i, row -> if (i == index) change(row) else row }
            }
    )
