package io.github.noahhhx.mimos.plan

import io.github.noahhhx.mimos.api.models.CatalogIngredient
import io.github.noahhhx.mimos.api.models.MealPlanEntry
import io.github.noahhhx.mimos.api.models.MealType
import io.github.noahhhx.mimos.api.models.RecipeHistory
import io.github.noahhhx.mimos.api.models.RecipeSummary
import io.github.noahhhx.mimos.log.LogWhat
import io.github.noahhhx.mimos.log.WhatOption
import io.github.noahhhx.mimos.log.searchWhat
import io.github.noahhhx.mimos.recipes.collationKey
import io.github.noahhhx.mimos.recipes.compareKeys
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus

/*
 * How long ago a recipe was eaten and what the meal picker lists by it, ported from the web
 * (`apps/web/src/lib/recipe-history.ts`; ADR-0022: information only).
 * `libraries/test-cases/recipe-history.json` holds the cases both sides run.
 */

/** The weeks "Most often" counts over, the current one last. */
private const val HISTORY_WEEKS = 8

/** The meal picker's history filters: longest ago, most often, not logged. */
enum class HistoryFilter(val label: String) {
    Ago("Longest ago"),
    Often("Most often"),
    New("Not logged"),
}

private const val PICKER_LIMIT = 20

/** The first day of the history window: the Monday seven weeks before this week's. */
fun historyFrom(today: LocalDate): LocalDate =
    mondayOf(today).minus(DatePeriod(days = 7 * (HISTORY_WEEKS - 1)))

/** "Today", "Yesterday", "5 days ago", then whole weeks: "3 weeks ago". */
fun agoText(date: LocalDate, today: LocalDate): String {
    val days = date.daysUntil(today)
    return when {
        days == 0 -> "Today"
        days == 1 -> "Yesterday"
        days < 14 -> "$days days ago"
        else -> "${days / 7} weeks ago"
    }
}

private fun byTitle(a: RecipeSummary, b: RecipeSummary): Int =
    compareKeys(collationKey(a.title), collationKey(b.title))

private fun order(
    filter: HistoryFilter,
    history: Map<String, RecipeHistory>,
): Comparator<RecipeSummary> = Comparator { a, b ->
    val ha = history[a.id]
    val hb = history[b.id]
    when {
        ha == null && hb == null -> byTitle(a, b)
        ha == null -> 1
        hb == null -> -1
        filter == HistoryFilter.Often ->
            hb.dates.size.compareTo(ha.dates.size).takeIf { it != 0 }
                ?: hb.lastEaten.compareTo(ha.lastEaten).takeIf { it != 0 }
                ?: byTitle(a, b)
        else -> ha.lastEaten.compareTo(hb.lastEaten).takeIf { it != 0 } ?: byTitle(a, b)
    }
}

/**
 * What the meal picker lists for a slot. With no [filter] it is the plain list: every recipe before
 * anything is typed, otherwise the search. With a filter, a blank [query] lists the recipes eaten
 * as [mealType] (or, for "not logged", the unlogged ones tagged with it); a typed query is the same
 * search, in the filter's order, and its ingredients follow the recipes.
 */
fun pickerOptions(
    recipes: List<RecipeSummary>,
    ingredients: List<CatalogIngredient>,
    history: Map<String, RecipeHistory>,
    filter: HistoryFilter?,
    mealType: MealType,
    query: String,
): List<WhatOption> {
    val typed = query.isNotBlank()
    if (filter == null) {
        return if (typed) searchWhat(query, recipes, ingredients, PICKER_LIMIT)
        else recipes.map { LogWhat.Recipe(it) }
    }
    var found: List<RecipeSummary>
    var foods: List<WhatOption> = emptyList()
    if (typed) {
        val matches = searchWhat(query, recipes, ingredients, Int.MAX_VALUE)
        found = matches.filterIsInstance<LogWhat.Recipe>().map { it.recipe }
        foods = matches.filter { it !is LogWhat.Recipe }
    } else if (filter == HistoryFilter.New) {
        val meal = mealType.name.lowercase()
        found = recipes.filter { recipe -> recipe.tags.any { it.lowercase() == meal } }
    } else {
        found = recipes.filter { history[it.id]?.mealTypes?.contains(mealType) == true }
    }
    if (filter == HistoryFilter.New) found = found.filter { it.id !in history }
    found =
        found.sortedWith(
            if (filter == HistoryFilter.New) Comparator(::byTitle) else order(filter, history)
        )
    val listed = found.map { LogWhat.Recipe(it) } + foods
    return if (typed) listed.take(PICKER_LIMIT) else listed
}

/** The weekdays each recipe the caller eats is planned on in [entries], like "Mon", in order. */
fun plannedDays(entries: List<MealPlanEntry>): Map<String, List<String>> =
    entries
        .filter { it.recipeId != null && it.eatenByYou() }
        .sortedBy { it.date }
        .groupBy({ it.recipeId!! }, { dayLabel(it.date).substringBefore(' ') })
        .mapValues { it.value.distinct() }
