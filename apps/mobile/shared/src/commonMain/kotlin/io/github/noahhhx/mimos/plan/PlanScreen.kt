package io.github.noahhhx.mimos.plan

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.noahhhx.mimos.api.models.MealPlanEntry
import io.github.noahhhx.mimos.api.models.MealType
import io.github.noahhhx.mimos.api.models.Nutrition
import io.github.noahhhx.mimos.api.models.Person
import io.github.noahhhx.mimos.api.models.TrainingSession
import io.github.noahhhx.mimos.api.models.TrainingSource
import io.github.noahhhx.mimos.barcode.ScanButton
import io.github.noahhhx.mimos.barcode.ScanSheet
import io.github.noahhhx.mimos.fuel.DURATION_ERROR
import io.github.noahhhx.mimos.fuel.DayFuelLine
import io.github.noahhhx.mimos.fuel.FUEL_LABEL
import io.github.noahhhx.mimos.fuel.INTENSITIES
import io.github.noahhhx.mimos.fuel.SPORTS
import io.github.noahhhx.mimos.fuel.TRAINING_LABEL
import io.github.noahhhx.mimos.fuel.dayFuelLine
import io.github.noahhhx.mimos.fuel.intensityLabel
import io.github.noahhhx.mimos.fuel.removeSessionLabel
import io.github.noahhhx.mimos.fuel.sessionParts
import io.github.noahhhx.mimos.fuel.sessionShort
import io.github.noahhhx.mimos.fuel.sportLabel
import io.github.noahhhx.mimos.ingredients.NewIngredientPanel
import io.github.noahhhx.mimos.log.LogWhat
import io.github.noahhhx.mimos.log.WhatOption
import io.github.noahhhx.mimos.log.formatKcal
import io.github.noahhhx.mimos.recipes.RecipeChoices
import io.github.noahhhx.mimos.recipes.VersionsAs
import io.github.noahhhx.mimos.recipes.form.describeEntry
import io.github.noahhhx.mimos.recipes.form.numberText
import io.github.noahhhx.mimos.recipes.groupsOf
import io.github.noahhhx.mimos.recipes.pickedIds
import io.github.noahhhx.mimos.recipes.plannedOptionIds
import io.github.noahhhx.mimos.recipes.plannedOptionNames
import io.github.noahhhx.mimos.recipes.withOptions
import io.github.noahhhx.mimos.ui.Button
import io.github.noahhhx.mimos.ui.ButtonKind
import io.github.noahhhx.mimos.ui.ErrorState
import io.github.noahhhx.mimos.ui.Label
import io.github.noahhhx.mimos.ui.ListRow
import io.github.noahhhx.mimos.ui.MimosTheme
import io.github.noahhhx.mimos.ui.Notice
import io.github.noahhhx.mimos.ui.NoticeKind
import io.github.noahhhx.mimos.ui.PageHeader
import io.github.noahhhx.mimos.ui.Rule
import io.github.noahhhx.mimos.ui.SelectField
import io.github.noahhhx.mimos.ui.Tabs
import io.github.noahhhx.mimos.ui.Text
import io.github.noahhhx.mimos.ui.TextField
import kotlin.math.roundToLong
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

/**
 * The Plan tab: the week as a list of days, each with its four meals, and, as full screens, a
 * meal's or a day's inspector and the picker. The web's ledger does not fit a phone (ADR-0028).
 * [onOpenRecipe] shows a planned recipe in the Recipes tab, with its options picked.
 */
@Composable
fun PlanScreen(model: PlanModel, onOpenRecipe: (String, List<String>) -> Unit) {
    val route by model.route.collectAsState()
    val week by model.week.collectAsState()
    LaunchedEffect(Unit) { model.ensureLoaded() }
    val loaded = (week as? WeekState.Loaded)?.week
    when (val current = route) {
        PlanRoute.Week -> WeekScreen(model, week)
        is PlanRoute.Meal -> {
            val entry = loaded?.entries?.find { it.id == current.entryId }
            if (loaded != null && entry != null) {
                MealInspector(model, loaded, entry, onOpenRecipe)
            }
        }
        is PlanRoute.Day -> if (loaded != null) DayInspector(model, loaded, current.date)
        is PlanRoute.Pick -> Picker(model, current)
        is PlanRoute.Note -> NoteInspector(model)
    }
}

@Composable
private fun WeekScreen(model: PlanModel, week: WeekState) {
    val gutter = Modifier.padding(horizontal = MimosTheme.spacing.page)
    val monday by model.monday.collectAsState()
    val view by model.view.collectAsState()
    val error by model.error.collectAsState()
    val panels by model.panels.state.collectAsState()
    val notice by model.notice.collectAsState()
    val loaded = (week as? WeekState.Loaded)?.week?.takeIf { it.monday == monday }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = MimosTheme.spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.l),
    ) {
        item(key = "header") {
            PageHeader(title = "Plan", eyebrow = "Week of ${dayLabel(monday)}", modifier = gutter)
        }
        item(key = "weeks") {
            Row(gutter, horizontalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s)) {
                Button("← Previous", model::previousWeek, kind = ButtonKind.Secondary, small = true)
                Button("This week", model::thisWeek, kind = ButtonKind.Secondary, small = true)
                Button("Next →", model::nextWeek, kind = ButtonKind.Secondary, small = true)
            }
        }
        if (loaded?.shared == true) {
            item(key = "view") {
                Tabs(
                    labels = PlanView.entries.map { it.label },
                    selected = view.ordinal,
                    onSelect = { model.chooseView(PlanView.entries[it]) },
                    modifier = gutter,
                )
            }
        }
        error?.let { message -> item(key = "error") { Notice(message, gutter) } }
        panels
            ?.takeIf { it.monday == monday && it.panels.isNotEmpty() }
            ?.let {
                item(key = "panels") { WeekPanelsGroup(model.panels, it, gutter) }
            }
        // A suggestion applied can take its card away, and what it did still shows.
        if (loaded != null && (loaded.suggestions.isNotEmpty() || notice != null)) {
            item(key = "suggestions") { SuggestionsSection(model, loaded, gutter) }
        }
        when {
            week is WeekState.Failed ->
                item(key = "failed") { ErrorState(week.message, model::retry, gutter) }
            loaded == null ->
                item(key = "loading") {
                    Text("Loading…", gutter, color = MimosTheme.colors.muted)
                }
            else -> {
                val shown = loaded.shown(view)
                val labels = chipLabels(loaded.members.map { it.displayName })
                items(weekDays(monday), key = { it.toString() }) { date ->
                    DaySection(model, loaded, view, date, shown.filter { it.date == date }, labels)
                }
            }
        }
    }
}

@Composable
private fun DaySection(
    model: PlanModel,
    week: PlanWeek,
    view: PlanView,
    date: LocalDate,
    entries: List<MealPlanEntry>,
    chipLabels: List<String>,
) {
    val gutter = Modifier.padding(horizontal = MimosTheme.spacing.page)
    val colors = MimosTheme.colors
    val today = model.isToday(date)
    val name = if (today) "Today · ${dayLabel(date)}" else dayLabel(date)
    val totals = week.totalsShown(view)
    Column(Modifier.fillMaxWidth()) {
        val fuel = week.fuelOf(date)
        val planned = if (totals) plannedLine(week, date) else null
        val training =
            if (totals && week.targetsOn) {
                fuel
                    ?.sessions
                    ?.takeIf { it.isNotEmpty() }
                    ?.joinToString(" · ", transform = ::sessionShort) ?: "Rest"
            } else null
        Row(
            Modifier.fillMaxWidth()
                .then(
                    if (totals) {
                        Modifier.clickable(role = Role.Button) { model.openDay(date) }
                            .semantics {
                                contentDescription =
                                    listOfNotNull(
                                            name,
                                            training?.let { "$TRAINING_LABEL: $it" },
                                            "Planned: ${planned?.let { listOfNotNull(it.said, it.detail).joinToString(" ") } ?: "nothing yet"}",
                                        )
                                        .joinToString(". ")
                            }
                    } else Modifier
                )
                .padding(horizontal = MimosTheme.spacing.page, vertical = MimosTheme.spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = MimosTheme.typography.heading,
                    color = if (today) colors.accent else colors.fg,
                )
                if (training != null) {
                    Text(training, style = MimosTheme.typography.small, color = colors.muted)
                }
            }
            if (planned != null) {
                Text(
                    "${planned.value} ${planned.detail ?: "kcal"}",
                    style = MimosTheme.typography.small,
                    color = colors.muted,
                )
            }
        }
        Rule(gutter)
        NotesRow(model, week, date)
        for (mealType in MEAL_TYPES) {
            MealSlot(
                model,
                week,
                date,
                mealType,
                entries.filter { it.mealType == mealType },
                chipLabels,
            )
        }
    }
}

/** The day's notes, laid out as a meal slot: its label, the notes covering it, and a "+". */
@Composable
private fun NotesRow(model: PlanModel, week: PlanWeek, date: LocalDate) {
    val colors = MimosTheme.colors
    Row(
        Modifier.fillMaxWidth()
            .padding(start = MimosTheme.spacing.page, end = MimosTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label("Notes", Modifier.width(MEAL_LABEL_WIDTH))
        Column(Modifier.weight(1f).padding(vertical = MimosTheme.spacing.xs)) {
            for (note in notesOn(week.notes, date)) {
                Column(
                    Modifier.fillMaxWidth()
                        .clickable(role = Role.Button) { model.openNote(note) }
                        .padding(vertical = MimosTheme.spacing.xs)
                ) {
                    Text(noteChipText(note, week.monday))
                    noteRange(note)?.let {
                        Text(it, style = MimosTheme.typography.small, color = colors.muted)
                    }
                }
            }
        }
        Text(
            "+",
            Modifier.clickable(role = Role.Button) { model.addNote(date) }
                .semantics { contentDescription = "Add note for ${dayLabel(date)}" }
                .padding(horizontal = MimosTheme.spacing.m, vertical = MimosTheme.spacing.s),
            style = MimosTheme.typography.heading,
            color = colors.muted,
        )
    }
}

@Composable
private fun NoteInspector(model: PlanModel) {
    val gutter = Modifier.padding(horizontal = MimosTheme.spacing.page)
    val draft by model.note.collectAsState()
    val error by model.error.collectAsState()
    val busy by model.busy.collectAsState()
    val typed = draft ?: return
    val problem = noteProblem(typed.text, typed.from, typed.to)
    Inspector("← Plan", { model.back() }) {
        PageHeader(
            title = if (typed.id == null) "Add a note" else "Edit note",
            eyebrow = dayLabel(typed.from),
            modifier = gutter,
        )
        TextField(
            value = typed.text,
            onValueChange = { text -> model.editNote { it.copy(text = text) } },
            label = "Note",
            modifier = gutter,
            minLines = 2,
        )
        NoteDay("From", typed.from, gutter) { days ->
            model.editNote { it.copy(from = it.from.plus(DatePeriod(days = days))) }
        }
        NoteDay("To", typed.to, gutter) { days ->
            model.editNote { it.copy(to = it.to.plus(DatePeriod(days = days))) }
        }
        problem?.let { Text(it, gutter, color = MimosTheme.colors.muted) }
        error?.let { Notice(it, gutter) }
        Button("Save", model::saveNote, gutter, enabled = problem == null && !busy)
        if (typed.id != null) {
            Button(
                "Remove note",
                model::removeNote,
                gutter,
                kind = ButtonKind.Danger,
                enabled = !busy,
            )
        }
    }
}

/** A day of a note's range with two buttons that step it a day earlier or later. */
@Composable
private fun NoteDay(label: String, date: LocalDate, modifier: Modifier, step: (Int) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s)) {
        Label(label)
        Row(
            horizontalArrangement = Arrangement.spacedBy(MimosTheme.spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(dayLabel(date), Modifier.weight(1f))
            Button(
                "−",
                { step(-1) },
                kind = ButtonKind.Secondary,
                small = true,
                description = "Earlier $label",
            )
            Button(
                "+",
                { step(1) },
                kind = ButtonKind.Secondary,
                small = true,
                description = "Later $label",
            )
        }
    }
}

/**
 * "1840 kcal", or "1840 of 3120 kcal" while targets are on; a dash when the day's meals' calories
 * are unknown or it has none yet against a target, and nothing for no meals and no target.
 */
private fun plannedLine(week: PlanWeek, date: LocalDate): DayFuelLine? {
    val fuel = week.fuelOf(date) ?: return null
    if (fuel.planned.meals == 0 && fuel.target == null) return null
    return dayFuelLine(fuel.target, fuel.planned)
}

@Composable
private fun MealSlot(
    model: PlanModel,
    week: PlanWeek,
    date: LocalDate,
    mealType: MealType,
    entries: List<MealPlanEntry>,
    chipLabels: List<String>,
) {
    val colors = MimosTheme.colors
    Row(
        Modifier.fillMaxWidth()
            .padding(start = MimosTheme.spacing.page, end = MimosTheme.spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Label(mealLabel(mealType), Modifier.width(MEAL_LABEL_WIDTH))
        Column(Modifier.weight(1f).padding(vertical = MimosTheme.spacing.xs)) {
            for (entry in entries) {
                val mine = entry.eatenByYou()
                Column(
                    Modifier.fillMaxWidth()
                        .clickable(role = Role.Button) { model.openMeal(entry) }
                        .padding(vertical = MimosTheme.spacing.xs)
                ) {
                    Text(entry.name(), color = if (mine) colors.fg else colors.muted)
                    // The options it is planned with (ADR-0045).
                    plannedOptionNames(entry)
                        .takeIf { it.isNotEmpty() }
                        ?.let {
                            Text(it, style = MimosTheme.typography.small, color = colors.accent)
                        }
                    Text(
                        entryMeta(entry, week, chipLabels),
                        style = MimosTheme.typography.small,
                        color = colors.muted,
                    )
                }
            }
        }
        Text(
            "+",
            Modifier.clickable(role = Role.Button) { model.openPicker(date, mealType) }
                .semantics {
                    contentDescription = "Add ${mealLabel(mealType)} for ${dayLabel(date)}"
                }
                .padding(horizontal = MimosTheme.spacing.m, vertical = MimosTheme.spacing.s),
            style = MimosTheme.typography.heading,
            color = colors.muted,
        )
    }
}

/** "2 servings", and in a shared household who eats it: "2 servings · SL AB". */
private fun entryMeta(entry: MealPlanEntry, week: PlanWeek, chipLabels: List<String>): String {
    val amount = entry.amountText()
    if (!week.shared) return amount
    val eaters =
        week.members.mapIndexedNotNull { index, member ->
            chipLabels[index].takeIf { entry.diners.any { it.id == member.id } }
        }
    return (listOf(amount) + eaters).joinToString(" · ")
}

/** A full-screen inspector or picker: the way back, then its content. */
@Composable
private fun Inspector(
    back: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val gutter = Modifier.padding(horizontal = MimosTheme.spacing.page)
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = MimosTheme.spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.l),
    ) {
        Text(
            back,
            gutter
                .clickable(role = Role.Button, onClick = onBack)
                .padding(vertical = MimosTheme.spacing.s),
            color = MimosTheme.colors.muted,
        )
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MealInspector(
    model: PlanModel,
    week: PlanWeek,
    entry: MealPlanEntry,
    onOpenRecipe: (String, List<String>) -> Unit,
) {
    val gutter = Modifier.padding(horizontal = MimosTheme.spacing.page)
    val error by model.error.collectAsState()
    val busy by model.busy.collectAsState()
    val what = entry.what()
    Inspector("← Plan", { model.back() }) {
        PageHeader(
            title = entry.name(),
            eyebrow = "${dayLabel(entry.date)} · ${mealLabel(entry.mealType)}",
            modifier = gutter,
        )
        Row(
            gutter.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MimosTheme.spacing.m),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (what is PlannedWhat.Recipe) "Recipe" else "Food",
                Modifier.weight(1f),
                color = MimosTheme.colors.muted,
            )
            if (what is PlannedWhat.Recipe) {
                Button(
                    "Open recipe",
                    { onOpenRecipe(what.recipeId, plannedOptionIds(entry)) },
                    kind = ButtonKind.Secondary,
                    small = true,
                )
            }
        }
        Column(gutter, verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s)) {
            when (what) {
                is PlannedWhat.Recipe -> {
                    Label("Servings")
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(MimosTheme.spacing.m),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            "−",
                            { model.fewerServings(entry) },
                            kind = ButtonKind.Secondary,
                            small = true,
                            enabled = !busy && entry.servings > PlanModel.MIN_SERVINGS,
                            description = "Fewer servings",
                        )
                        Text(formatServings(entry.servings))
                        Button(
                            "+",
                            { model.moreServings(entry) },
                            kind = ButtonKind.Secondary,
                            small = true,
                            enabled = !busy && entry.servings < PlanModel.MAX_SERVINGS,
                            description = "More servings",
                        )
                    }
                }
                is PlannedWhat.Food -> FoodAmount(model, entry, what, busy)
            }
        }
        if (what is PlannedWhat.Recipe) EntryOptions(model, entry, what, gutter)
        if (week.shared) {
            Column(gutter, verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s)) {
                Label("Who eats it")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s),
                    verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s),
                ) {
                    for (member in week.members) {
                        DinerToggle(model, entry, member, busy)
                    }
                }
            }
        }
        if (what is PlannedWhat.Recipe) {
            val history by model.history.collectAsState()
            (history as? HistoryState.Loaded)?.let {
                HistorySection(it.byRecipe[what.recipeId], model.dateToday(), gutter)
            }
        }
        if (entry.eatenByYou()) LogAction(model, entry, gutter)
        error?.let { Notice(it, gutter) }
        Button(
            "Remove from plan",
            { model.remove(entry) },
            gutter,
            kind = ButtonKind.Danger,
            enabled = !busy,
            description = "Remove ${entry.name()}",
        )
    }
}

/**
 * A recipe's options to pick from in the meal's details, each change saved at once (ADR-0045), with
 * the calories per serving they come to. Nothing shows while the recipe loads, if it failed, or if
 * it has no options.
 */
@Composable
private fun EntryOptions(
    model: PlanModel,
    entry: MealPlanEntry,
    what: PlannedWhat.Recipe,
    modifier: Modifier,
) {
    val recipe by model.entryRecipe.collectAsState()
    val pending by model.picks.collectAsState()
    val detail = recipe?.takeIf { it.id == what.recipeId } ?: return
    val groups = groupsOf(detail)
    if (groups.isEmpty()) return
    val picks =
        pending?.takeIf { it.entryId == entry.id }?.ids
            ?: pickedIds(groups, plannedOptionIds(entry))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s)) {
        Label("Options")
        RecipeChoices(
            groups,
            picks,
            onChange = { model.changeOptions(entry, it) },
            versionsAs = VersionsAs.Select,
            compact = true,
        )
        detail.withOptions(picks).nutrition.calories?.let {
            Text("${formatKcal(it)} per serving", color = MimosTheme.colors.muted)
        }
    }
}

/**
 * The meal's Log button, or for a shared meal the form for the caller's share, which starts at the
 * share the API worked out; then what logging did.
 */
@Composable
private fun LogAction(model: PlanModel, entry: MealPlanEntry, modifier: Modifier) {
    val sharing by model.sharing.collectAsState()
    val logged by model.logged.collectAsState()
    val logging by model.loggingMeal.collectAsState()
    val share = sharing?.takeIf { it.entryId == entry.id }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s)) {
        if (share == null) {
            Button(
                "Log",
                { model.startLog(entry) },
                enabled = !logging,
                description = "Log ${entry.name()}",
            )
        } else {
            val what = entry.what()
            val parsed = parseShare(share.text, what)
            TextField(
                value = share.text,
                onValueChange = model::editShare,
                label = "Your share",
                description = "Your share of ${entry.name()}",
                error =
                    when {
                        parsed != null -> null
                        what is PlannedWhat.Recipe -> "From 0.1 to 100 servings."
                        else -> "From 0.1 to 10,000."
                    },
                keyboardOptions =
                    KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions = KeyboardActions(onDone = { model.logShare(entry) }),
            )
            Text(
                "of ${entry.amountText()} for ${entry.diners.size} people",
                style = MimosTheme.typography.small,
                color = MimosTheme.colors.muted,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s)) {
                Button(
                    "Log share",
                    { model.logShare(entry) },
                    small = true,
                    enabled = parsed != null && !logging,
                )
                Button("Cancel", model::cancelShare, kind = ButtonKind.Secondary, small = true)
            }
        }
        logged?.takeIf { it.entryId == entry.id }?.let { Notice(it.text, kind = NoticeKind.Ok) }
    }
}

@Composable
private fun DinerToggle(model: PlanModel, entry: MealPlanEntry, member: Person, busy: Boolean) {
    val eats = entry.diners.any { it.id == member.id }
    val last = eats && entry.diners.size == 1
    Button(
        member.displayName,
        { model.toggleDiner(entry, member.id) },
        kind = if (eats) ButtonKind.Primary else ButtonKind.Secondary,
        small = true,
        enabled = !busy && !last,
        description = if (member.you) "${member.displayName} (you)" else member.displayName,
        pressed = eats,
    )
}

/** A planned food's amount, saved from the keyboard's Done or the Save button beside it. */
@Composable
private fun FoodAmount(
    model: PlanModel,
    entry: MealPlanEntry,
    what: PlannedWhat.Food,
    busy: Boolean,
) {
    var text by remember(entry.id, entry.servings) { mutableStateOf(numberText(entry.servings)) }
    val parsed = parseFoodAmount(text)
    val changed = parsed != null && parsed != entry.servings
    Row(
        horizontalArrangement = Arrangement.spacedBy(MimosTheme.spacing.m),
        verticalAlignment = Alignment.Bottom,
    ) {
        TextField(
            value = text,
            onValueChange = { text = it },
            label = "Amount (${foodUnitLabel(what.food.unit, parsed ?: entry.servings)})",
            modifier = Modifier.weight(1f),
            description = "Amount of ${what.food.name}",
            error = if (parsed == null) "More than 0 and at most 10,000." else null,
            keyboardOptions =
                KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { model.changeAmount(entry, text) }),
        )
        if (changed) {
            Button("Save", { model.changeAmount(entry, text) }, small = true, enabled = !busy)
        }
    }
}

@Composable
private fun DayInspector(model: PlanModel, week: PlanWeek, date: LocalDate) {
    val gutter = Modifier.padding(horizontal = MimosTheme.spacing.page)
    val error by model.error.collectAsState()
    val fuel = week.fuelOf(date)
    val day = fuel?.planned
    val target = fuel?.target
    val eyebrow = if (model.isToday(date)) "Today · ${dayLabel(date)}" else dayLabel(date)
    Inspector("← Plan", { model.back() }) {
        PageHeader(title = weekdayName(date), eyebrow = eyebrow, modifier = gutter)
        error?.let { Notice(it, gutter) }
        if (target != null) TrainingSection(model, date, fuel.sessions, gutter)
        Column(gutter, verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s)) {
            if (target != null) {
                Label(FUEL_LABEL)
                Figures(
                    FUEL_LABEL,
                    Nutrition(
                        target.calories.toDouble(),
                        target.proteinG.toDouble(),
                        target.carbsG.toDouble(),
                        target.fatG.toDouble(),
                    ),
                )
            }
            Label("Planned")
            Figures("Planned", day?.takeIf { it.meals > 0 }?.total)
            day?.let { withoutNutritionNote(it) }
                ?.let {
                    Text(it, style = MimosTheme.typography.small, color = MimosTheme.colors.muted)
                }
        }
    }
}

/**
 * The day's training while its fuel shows: each session, Remove on one added by hand, and the form
 * that adds one. Every change reloads the week, so the day's target follows at once.
 */
@Composable
private fun TrainingSection(
    model: PlanModel,
    date: LocalDate,
    sessions: List<TrainingSession>,
    modifier: Modifier,
) {
    val draft by model.training.collectAsState()
    val busy by model.busy.collectAsState()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s)) {
        Label(TRAINING_LABEL)
        if (sessions.isEmpty() && draft == null) {
            Text("No training.", color = MimosTheme.colors.muted)
        }
        for (session in sessions) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(sessionParts(session).joinToString(" · "), Modifier.weight(1f))
                if (session.source == TrainingSource.MANUAL) {
                    Button(
                        "Remove",
                        { model.removeTraining(session) },
                        kind = ButtonKind.Secondary,
                        small = true,
                        enabled = !busy,
                        description = removeSessionLabel(session),
                    )
                }
            }
        }
        val typed = draft
        if (typed == null) {
            Button(
                "+ Add training",
                model::startTraining,
                kind = ButtonKind.Secondary,
                small = true,
                description = "Add training for ${dayLabel(date)}",
            )
            return@Column
        }
        SelectField(
            "Sport",
            typed.sport,
            SPORTS.map { it.first },
            ::sportLabel,
            { sport -> model.editTraining { it.copy(sport = sport) } },
        )
        TextField(
            typed.minutes,
            { text -> model.editTraining { it.copy(minutes = text) } },
            "Minutes",
            error = if (typed.minutesError) DURATION_ERROR else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        SelectField(
            "Intensity",
            typed.intensity,
            INTENSITIES.map { it.first },
            { intensityLabel(it).orEmpty() },
            { intensity -> model.editTraining { it.copy(intensity = intensity) } },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s)) {
            Button(
                if (busy) "Adding…" else "Add",
                { model.addTraining(date) },
                small = true,
                enabled = !busy,
            )
            Button("Cancel", model::cancelTraining, kind = ButtonKind.Secondary, small = true)
        }
    }
}

/** A day's four values side by side under [name], each a dash when unknown. */
@Composable
private fun Figures(name: String, total: Nutrition?) {
    fun round(value: Double?, unit: String = "") = value?.let { "${it.roundToLong()}$unit" } ?: "–"
    val figures =
        listOf(
            "kcal" to round(total?.calories),
            "Protein" to round(total?.proteinG, " g"),
            "Carbs" to round(total?.carbsG, " g"),
            "Fat" to round(total?.fatG, " g"),
        )
    Row(Modifier.fillMaxWidth()) {
        for ((label, value) in figures) {
            Column(
                Modifier.weight(1f).semantics(mergeDescendants = true) {
                    contentDescription = "$name $label $value"
                },
                verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.xs),
            ) {
                Text(label, style = MimosTheme.typography.small, color = MimosTheme.colors.muted)
                Text(value, style = MimosTheme.typography.heading)
            }
        }
    }
}

@Composable
private fun Picker(model: PlanModel, slot: PlanRoute.Pick) {
    ScanSheet(model.scanner)
    val gutter = Modifier.padding(horizontal = MimosTheme.spacing.page)
    val picker by model.picker.collectAsState()
    val error by model.error.collectAsState()
    val busy by model.busy.collectAsState()
    val history by model.history.collectAsState()
    val week by model.week.collectAsState()
    val planned =
        remember(week) { plannedDays((week as? WeekState.Loaded)?.week?.entries.orEmpty()) }
    val today = model.dateToday()
    val title = "${mealLabel(slot.mealType)} · ${dayLabel(slot.date)}"
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(vertical = MimosTheme.spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s),
    ) {
        item(key = "back") {
            Text(
                "← Plan",
                gutter
                    .clickable(role = Role.Button) { model.back() }
                    .padding(vertical = MimosTheme.spacing.s),
                color = MimosTheme.colors.muted,
            )
        }
        item(key = "title") { PageHeader(title = "Add a meal", eyebrow = title, modifier = gutter) }
        item(key = "search") {
            TextField(
                value = picker.query,
                onValueChange = model::search,
                label = "Search recipes and ingredients",
                modifier = gutter,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            )
        }
        item(key = "scan") { ScanButton(model.scanner, gutter) }
        item(key = "filter") {
            Column(gutter, verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s)) {
                Label("Filter")
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s),
                    verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.s),
                ) {
                    for (filter in HistoryFilter.entries) {
                        val on = picker.filter == filter
                        Button(
                            filter.label,
                            { model.chooseFilter(filter) },
                            kind = if (on) ButtonKind.Primary else ButtonKind.Secondary,
                            pressed = on,
                        )
                    }
                }
            }
        }
        error?.let { message -> item(key = "error") { Notice(message, gutter) } }
        val adding = picker.adding
        val results = picker.results
        when {
            adding != null ->
                item(key = "new-ingredient") {
                    NewIngredientPanel(
                        adding,
                        onEdit = model::editNewIngredient,
                        onSave = model::saveNewIngredient,
                        onCancel = model::cancelNewIngredient,
                        saveLabel = "Save and plan",
                        enabled = !busy,
                        modifier = gutter,
                    )
                }
            picker.choosing != null ->
                item(key = "choosing") { ChoosingPanel(model, picker.choosing!!, busy, gutter) }
            picker.filter != null && history is HistoryState.Failed ->
                item(key = "history-failed") { Notice("Could not load your food log.", gutter) }
            results == null ->
                item(key = "searching") {
                    Text("Searching…", gutter, color = MimosTheme.colors.muted)
                }
            results.isEmpty() ->
                item(key = "none") {
                    Text("Nothing matches.", gutter, color = MimosTheme.colors.muted)
                }
            else -> {
                items(results, key = { pickKey(it) }) { option ->
                    when (option) {
                        is LogWhat.Recipe -> {
                            val recipe = option.recipe
                            val whose = if (recipe.isLibrary) " · library" else ""
                            val detail = "${formatServings(recipe.servings.toDouble())}$whose"
                            if (picker.filter == null) {
                                ListRow(
                                    recipe.title,
                                    detail = detail,
                                    onClick = {
                                        if (!busy) model.plan(recipe)
                                    },
                                )
                            } else {
                                val days = planned[recipe.id]?.joinToString(", ")
                                HistoryRow(
                                    recipe,
                                    detail + (days?.let { " · Planned $it" } ?: ""),
                                    (history as? HistoryState.Loaded)?.byRecipe?.get(recipe.id),
                                    today,
                                ) {
                                    if (!busy) model.plan(recipe)
                                }
                            }
                        }
                        is LogWhat.Ingredient -> {
                            val food = option.entry
                            val whose = if (food.isShared) "Ingredient" else "Your ingredient"
                            ListRow(
                                food.name,
                                detail = "$whose · ${describeEntry(food)}",
                                onClick = { if (!busy) model.plan(food) },
                            )
                        }
                    }
                }
            }
        }
        if (picker.offersNewIngredient) {
            item(key = "add-ingredient") {
                ListRow(
                    "+ Add \"${picker.query.trim()}\" as a new ingredient",
                    onClick = model::startNewIngredient,
                )
            }
        }
    }
}

/**
 * The options of a recipe about to be planned, to pick from, with what they come to per serving: a
 * recipe with options asks for them before it is planned, as a food asks for its amount.
 */
@Composable
private fun ChoosingPanel(model: PlanModel, choosing: Choosing, busy: Boolean, modifier: Modifier) {
    val loaded = choosing.detail as? ChoosingDetail.Loaded
    Column(
        modifier.padding(top = MimosTheme.spacing.m),
        verticalArrangement = Arrangement.spacedBy(MimosTheme.spacing.m),
    ) {
        Text(choosing.recipe.title, style = MimosTheme.typography.heading)
        when (val detail = choosing.detail) {
            ChoosingDetail.Loading -> Text("Loading…", color = MimosTheme.colors.muted)
            ChoosingDetail.Failed -> Notice("Could not load the options.")
            is ChoosingDetail.Loaded ->
                RecipeChoices(
                    groupsOf(detail.recipe),
                    choosing.picked,
                    onChange = model::chooseOptions,
                    versionsAs = VersionsAs.Select,
                    compact = true,
                )
        }
        loaded?.recipe?.withOptions(choosing.picked)?.nutrition?.calories?.let {
            Text("${formatKcal(it)} per serving", color = MimosTheme.colors.muted)
        }
        Button(
            "Plan",
            model::planChoosing,
            enabled = loaded != null && !busy,
            description = "Plan ${choosing.recipe.title}",
        )
        Button("Back", model::cancelChoosing, kind = ButtonKind.Secondary)
    }
}

/** Wide enough for "BREAKFAST" in the label style's letter spacing on one line. */
private val MEAL_LABEL_WIDTH = 104.dp

private fun pickKey(option: WhatOption): String =
    when (option) {
        is LogWhat.Recipe -> "recipe:${option.recipe.id}"
        is LogWhat.Ingredient -> "food:${option.entry.slug}"
    }
