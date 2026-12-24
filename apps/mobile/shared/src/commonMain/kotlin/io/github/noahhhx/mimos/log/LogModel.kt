package io.github.noahhhx.mimos.log

import io.github.noahhhx.mimos.api.apis.FoodProductsApi
import io.github.noahhhx.mimos.api.apis.FuelApi
import io.github.noahhhx.mimos.api.apis.LoggingApi
import io.github.noahhhx.mimos.api.apis.RecipesApi
import io.github.noahhhx.mimos.api.models.CatalogIngredient
import io.github.noahhhx.mimos.api.models.DailyLogSummary
import io.github.noahhhx.mimos.api.models.FuelTarget
import io.github.noahhhx.mimos.api.models.MealLog
import io.github.noahhhx.mimos.api.models.MealType
import io.github.noahhhx.mimos.api.models.Nutrition
import io.github.noahhhx.mimos.api.models.RecipeDetail
import io.github.noahhhx.mimos.api.models.RecipeSummary
import io.github.noahhhx.mimos.barcode.ScanModel
import io.github.noahhhx.mimos.plan.mondayOf
import io.github.noahhhx.mimos.recipes.hasOptions
import io.github.noahhhx.mimos.recipes.withOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * A week of the person's log: every entry, each day's totals, and each day's target while their
 * targets are on (ADR-0022).
 */
data class LogWeek(
    val monday: LocalDate,
    val logs: List<MealLog>,
    val summary: List<DailyLogSummary>,
    val targets: Map<LocalDate, FuelTarget> = emptyMap(),
) {
    fun logsOn(date: LocalDate): List<MealLog> = logs.filter { it.date == date }

    fun summaryOf(date: LocalDate): DailyLogSummary? = summary.find { it.date == date }
}

sealed interface LogWeekState {
    data object Loading : LogWeekState

    data class Loaded(val week: LogWeek) : LogWeekState

    data object Failed : LogWeekState
}

/** The options of the recipe picked into What, when it has any (ADR-0045). */
sealed interface LogOptions {
    /** No recipe, or one without options. */
    data object None : LogOptions

    data object Loading : LogOptions

    data object Failed : LogOptions

    data class Loaded(val recipe: RecipeDetail) : LogOptions
}

/** The "Log something else" form, as typed. */
data class LogForm(
    val what: LogWhat = LogWhat.Custom(""),
    val mealType: MealType = MealType.SNACK,
    val servings: String = "1",
    val nutrition: NutritionFields = NutritionFields(),
    val amount: AmountFields = AmountFields("100", "g"),
    val options: LogOptions = LogOptions.None,
    val optionIds: List<String> = emptyList(),
) {
    /** A recipe with options is not logged until they are read: the total would leave them out. */
    fun body(date: LocalDate) =
        if (what is LogWhat.Recipe && hasOptions(what.recipe) && options !is LogOptions.Loaded) null
        else logBody(what, date, mealType, servings, nutrition, amount, optionIds)

    /** What the servings add to the day, with the picked options counted in. */
    fun total(recipe: LogWhat.Recipe, servings: Double): Nutrition? {
        val picked = (options as? LogOptions.Loaded)?.recipe?.withOptions(optionIds)?.nutrition
        return recipeTotal(
            if (picked == null) recipe.recipe else recipe.recipe.copy(nutrition = picked),
            servings,
        )
    }
}

/** What the What search searches: the household's and the library's recipes, and the catalog. */
data class LogChoices(
    val recipes: List<RecipeSummary> = emptyList(),
    val ingredients: List<CatalogIngredient> = emptyList(),
) {
    fun search(query: String): List<WhatOption> = searchWhat(query, recipes, ingredients)
}

/**
 * The Log tab: one day at a time, today first, stepped through across weeks, with its week's
 * per-day totals by its Monday, the day's entries, and a form that logs a recipe in servings, an
 * ingredient by amount, or anything else by hand, or a packaged product found by its barcode.
 * Information, not judgement. [today] is the phone's date.
 */
class LogModel(
    private val scope: CoroutineScope,
    private val logging: () -> LoggingApi,
    private val recipes: () -> RecipesApi,
    foodProducts: () -> FoodProductsApi,
    private val fuel: () -> FuelApi,
    val today: () -> LocalDate,
) {
    /** A found product is picked into What, to log by amount, in the form it opens. */
    val scanner =
        ScanModel(
            scope,
            foodProducts,
            onFound = {
                pick(LogWhat.Product(it))
                mutableFormOpen.value = true
            },
        )

    private val mutableMonday = MutableStateFlow(mondayOf(today()))
    val monday: StateFlow<LocalDate> = mutableMonday.asStateFlow()

    private val mutableSelected = MutableStateFlow(today())
    val selected: StateFlow<LocalDate> = mutableSelected.asStateFlow()

    private val mutableWeek = MutableStateFlow<LogWeekState>(LogWeekState.Loading)
    val week: StateFlow<LogWeekState> = mutableWeek.asStateFlow()

    private val mutableForm = MutableStateFlow(LogForm())
    val form: StateFlow<LogForm> = mutableForm.asStateFlow()

    private val mutableFormOpen = MutableStateFlow(false)
    val formOpen: StateFlow<Boolean> = mutableFormOpen.asStateFlow()

    private val mutableChoices = MutableStateFlow(LogChoices())
    val choices: StateFlow<LogChoices> = mutableChoices.asStateFlow()

    private val mutableAdding = MutableStateFlow(false)
    val adding: StateFlow<Boolean> = mutableAdding.asStateFlow()

    private val mutableError = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = mutableError.asStateFlow()

    private var weekJob: Job? = null
    private var choicesJob: Job? = null
    private var choicesLoaded = false
    private var optionsJob: Job? = null
    private val jobs = mutableListOf<Job>()

    /**
     * The tab came on screen: its week loads again, as the web's page does on each visit, since a
     * planned meal may have been logged meanwhile. The search's recipes and ingredients load once.
     */
    fun opened() {
        load()
        if (!choicesLoaded && choicesJob?.isActive != true) loadChoices()
    }

    fun retry() = load()

    /** The day before or after the selected one, loading its week when it is in another. */
    fun previousDay() = goTo(selected.value.minus(DatePeriod(days = 1)))

    fun nextDay() = goTo(selected.value.plus(DatePeriod(days = 1)))

    /** The weeks move with the selected day, so it stays the same weekday in the week shown. */
    fun previousWeek() = moveWeek(-7)

    fun nextWeek() = moveWeek(7)

    fun thisWeek() = goTo(today())

    private fun moveWeek(days: Int) = goTo(selected.value.plus(DatePeriod(days = days)))

    private fun goTo(day: LocalDate) {
        mutableSelected.value = day
        if (mondayOf(day) == monday.value) return
        mutableMonday.value = mondayOf(day)
        mutableError.value = null
        load()
    }

    fun selectDay(date: LocalDate) {
        if (mondayOf(date) == monday.value) mutableSelected.value = date
    }

    fun openForm() {
        mutableFormOpen.value = true
    }

    fun closeForm() {
        mutableFormOpen.value = false
    }

    /** Typing makes a custom log, so typing over a picked recipe's title unpicks it. */
    fun type(text: String) {
        optionsJob?.cancel()
        mutableForm.update {
            it.copy(what = typeWhat(text), options = LogOptions.None, optionIds = emptyList())
        }
    }

    /**
     * A picked food starts at its default amount, a picked recipe at one serving, and a recipe with
     * options is read, to offer them, with none picked.
     */
    fun pick(picked: LogWhat) {
        optionsJob?.cancel()
        val offered = picked is LogWhat.Recipe && hasOptions(picked.recipe)
        mutableForm.update { form ->
            val food = measuredOf(picked)
            val next =
                if (food != null) form.copy(what = picked, amount = defaultAmount(food))
                else form.copy(what = picked, servings = "1")
            next.copy(
                options = if (offered) LogOptions.Loading else LogOptions.None,
                optionIds = emptyList(),
            )
        }
        if (picked is LogWhat.Recipe && offered) loadOptions(picked.recipe.id)
    }

    /**
     * The picks that follow a tap on
     * [RecipeChoices][io.github.noahhhx.mimos.recipes.RecipeChoices].
     */
    fun chooseOptions(optionIds: List<String>) = mutableForm.update {
        it.copy(optionIds = optionIds)
    }

    /** Reads the picked recipe again after its options failed to load. */
    fun retryOptions() {
        val what = form.value.what as? LogWhat.Recipe ?: return
        mutableForm.update { it.copy(options = LogOptions.Loading) }
        loadOptions(what.recipe.id)
    }

    private fun loadOptions(recipeId: String) {
        optionsJob?.cancel()
        optionsJob = scope.launch {
            val read =
                try {
                    LogOptions.Loaded(recipes().getRecipe(recipeId).body())
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    LogOptions.Failed
                }
            // Another pick may have come meanwhile.
            mutableForm.update { form ->
                if ((form.what as? LogWhat.Recipe)?.recipe?.id == recipeId)
                    form.copy(options = read)
                else form
            }
        }
    }

    fun chooseMeal(mealType: MealType) = mutableForm.update { it.copy(mealType = mealType) }

    fun editServings(text: String) = mutableForm.update { it.copy(servings = text) }

    fun editNutrition(change: (NutritionFields) -> NutritionFields) = mutableForm.update {
        it.copy(nutrition = change(it.nutrition))
    }

    fun editAmount(change: (AmountFields) -> AmountFields) = mutableForm.update {
        it.copy(amount = change(it.amount))
    }

    /** Logs the form on the selected day, then clears and closes it and loads the week again. */
    fun add() {
        if (adding.value) return
        val body = form.value.body(selected.value) ?: return
        mutableAdding.value = true
        launch {
            try {
                logging().createMealLog(body).body()
                mutableError.value = null
                mutableFormOpen.value = false
                mutableForm.update {
                    it.copy(
                        what = LogWhat.Custom(""),
                        servings = "1",
                        nutrition = NutritionFields(),
                        options = LogOptions.None,
                        optionIds = emptyList(),
                    )
                }
                load()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableError.value = "Could not log that meal."
            } finally {
                mutableAdding.value = false
            }
        }
    }

    fun delete(log: MealLog) {
        launch {
            try {
                logging().deleteMealLog(log.id)
                load()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableError.value = "Could not delete that entry."
            }
        }
    }

    /**
     * A newer load replaces the one before it, so a slow answer never lands over a newer week. The
     * week on screen stays while its own reload runs.
     */
    private fun load() {
        val wanted = monday.value
        weekJob?.cancel()
        if ((week.value as? LogWeekState.Loaded)?.week?.monday != wanted) {
            mutableWeek.value = LogWeekState.Loading
        }
        weekJob = scope.launch {
            val next =
                try {
                    coroutineScope {
                        val to = wanted.plus(DatePeriod(days = 6))
                        val logs = async { logging().listMealLogs(wanted, to).body() }
                        val summary = async { logging().summarizeMealLogs(wanted, to).body() }
                        // Targets sit beside the log; when they fail to load, the log still shows.
                        val targets = async {
                            try {
                                fuel().getMyFuel(wanted, to).body().days.mapNotNull { day ->
                                    day.target?.let { day.date to it }
                                }
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                emptyList()
                            }
                        }
                        LogWeekState.Loaded(
                            LogWeek(wanted, logs.await(), summary.await(), targets.await().toMap())
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            when {
                next != null -> mutableWeek.value = next
                week.value is LogWeekState.Loaded -> mutableError.value = "Could not load your log."
                else -> mutableWeek.value = LogWeekState.Failed
            }
        }
    }

    /** They only make logging quicker: without them the form still logs anything by hand. */
    private fun loadChoices() {
        choicesJob = scope.launch {
            suspend fun <T> optional(read: suspend () -> List<T>): List<T>? =
                try {
                    read()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            val (mine, library, catalog) =
                coroutineScope {
                    val mine = async { optional { recipes().listMyRecipes(null).body() } }
                    val library = async { optional { recipes().listLibraryRecipes(null).body() } }
                    val catalog = async { optional { recipes().listIngredients().body() } }
                    Triple(mine.await(), library.await(), catalog.await())
                }
            // A failed part is asked for again the next time the tab opens.
            choicesLoaded = mine != null && library != null && catalog != null
            mutableChoices.value = LogChoices(mine.orEmpty() + library.orEmpty(), catalog.orEmpty())
        }
    }

    private fun launch(block: suspend CoroutineScope.() -> Unit) {
        jobs.removeAll { !it.isActive }
        jobs += scope.launch(block = block)
    }

    /** Forgets everything, for when the person signs out or the household changes. */
    fun reset() {
        scanner.close()
        weekJob?.cancel()
        weekJob = null
        choicesJob?.cancel()
        choicesJob = null
        optionsJob?.cancel()
        optionsJob = null
        choicesLoaded = false
        jobs.forEach { it.cancel() }
        jobs.clear()
        mutableMonday.value = mondayOf(today())
        mutableSelected.value = today()
        mutableWeek.value = LogWeekState.Loading
        mutableForm.value = LogForm()
        mutableFormOpen.value = false
        mutableChoices.value = LogChoices()
        mutableAdding.value = false
        mutableError.value = null
    }
}
