package io.github.noahhhx.mimos.plan

import io.github.noahhhx.mimos.api.apis.FoodProductsApi
import io.github.noahhhx.mimos.api.apis.FuelApi
import io.github.noahhhx.mimos.api.apis.HouseholdApi
import io.github.noahhhx.mimos.api.apis.LoggingApi
import io.github.noahhhx.mimos.api.apis.PlanningApi
import io.github.noahhhx.mimos.api.apis.PluginsApi
import io.github.noahhhx.mimos.api.apis.RecipesApi
import io.github.noahhhx.mimos.api.models.MealType
import io.github.noahhhx.mimos.api.models.RecipeSummary
import io.github.noahhhx.mimos.client.MimosHttp
import io.github.noahhhx.mimos.client.MimosJson
import io.github.noahhhx.mimos.fuel.TrainingFailures
import io.github.noahhhx.mimos.fuel.fuelDaysJson
import io.github.noahhhx.mimos.fuel.sessionJson
import io.github.noahhhx.mimos.log.LogWhat
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val API = "https://api.mimos.example.com"
private val THURSDAY = LocalDate(2026, 11, 19)
private const val MONDAY = "2026-11-16"

private const val PROBLEM_MINUTES =
    """{"title":"Bad Request","status":400,"detail":"durationMinutes must be between 1 and 1440"}"""

private const val ME = """{"id":"me","displayName":"Sam Lee","you":true}"""
private const val PARTNER = """{"id":"partner","displayName":"Alex","you":false}"""

private fun recipeEntry(id: String, mealType: String, servings: Double, vararg diners: String) =
    """{"id":"$id","date":"$MONDAY","mealType":"$mealType","recipeId":"r-$id",
        "recipeTitle":"Stew $id","servings":$servings,"diners":[${diners.joinToString(",")}]}"""

/** A planned meal of a recipe with options, picked as [picked] says: "id:name" pairs. */
private fun optionedEntry(id: String, vararg picked: String) =
    recipeEntry(id, "DINNER", 2.0, ME)
        .removeSuffix("}")
        .plus(
            ""","options":[${picked.joinToString(",") { pick ->
                val (optionId, name) = pick.split(":")
                """{"id":"$optionId","name":"$name"}"""
            }}]}"""
        )

/** A recipe with a Toppings group (ADR-0045), as the API sends it. */
private fun pizzaDetail(id: String) =
    """{"id":"$id","title":"Pizza","description":"","servings":2,"isLibrary":false,"tags":[],
        "nutrition":{"calories":700},"nutritionSource":"INGREDIENTS",
        "ingredients":[{"name":"flour"}],"steps":[{"instruction":"Bake."}],"pictures":[],
        "optionGroups":[{"kind":"PICK_ANY","name":"Toppings","options":[
          {"id":"pep","name":"Pepperoni","ingredients":[{"name":"pepperoni"}],
           "ingredientNutrition":[{"calories":330}],"steps":[],"nutrition":{"calories":165}}]}]}"""

private fun noteJson(id: String, text: String, start: String, end: String) =
    """{"id":"$id","text":"$text","startDate":"$start","endDate":"$end",
        "createdAt":"2026-11-01T10:00:00Z"}"""

/** A plan server that answers from what it holds and records every write it is sent. */
private class Server {
    var members = listOf(ME)
    var entries = mutableListOf<String>()
    /** The notes the week answers with, whole, or null for a server before notes. */
    var notes: List<String>? = emptyList()
    var failHousehold = false
    var failTotals = false
    var failMinutes = false
    /** Each day's target calories while targets are on, and its sessions. */
    var targets = mapOf<LocalDate, Int>()
    var sessions = mapOf<LocalDate, List<String>>()
    val fuelRead = Channel<Pair<LocalDate, LocalDate>>(Channel.UNLIMITED)
    var failWrites = false
    var failIngredient = false
    var suggestions = "[]"
    /** What looking up any barcode finds. */
    var product = ""
    var failSuggestions = false
    /** The recipes whose plan entries the server refuses. */
    var failRecipes = setOf<String>()
    val suggestionsRead = Channel<String>(Channel.UNLIMITED)

    /** What reading one recipe answers with, by id, whole JSON. */
    val recipeDetails = mutableMapOf<String, String>()

    /** The recipes the picker lists, whole JSON objects. */
    var recipeList = listOf<String>()
    var history = "[]"
    var failHistory = false
    /** Held answers: each history read takes the first and waits for it, while any are left. */
    val historyGates = mutableListOf<CompletableDeferred<String>>()
    val historyReads = Channel<Pair<String, String>>(Channel.UNLIMITED)

    /**
     * Held answers to a change: each takes the first and waits for it (true saves, false fails).
     */
    val patchGates = mutableListOf<CompletableDeferred<Boolean>>()

    /** Each write as "METHOD path" with its body, as it arrives. */
    val writes = Channel<Pair<String, JsonObject?>>(Channel.UNLIMITED)
    val plansRead = Channel<String>(Channel.UNLIMITED)

    val engine = MockEngine { request ->
        val path = request.url.encodedPath
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val body =
            (request.body as? TextContent)?.text?.let {
                MimosJson.parseToJsonElement(it).jsonObject
            }
        if (request.method != HttpMethod.Get) {
            writes.trySend("${request.method.value} $path" to body)
            if (failWrites) return@MockEngine respondError(HttpStatusCode.BadRequest)
            val recipeId = body?.get("recipeId")?.jsonPrimitive?.content
            if (recipeId in failRecipes) return@MockEngine respondError(HttpStatusCode.BadRequest)
        }
        when {
            path.endsWith("/suggestions") -> {
                suggestionsRead.trySend(path.removePrefix("/api/v1/plans/").substringBefore('/'))
                if (failSuggestions) respondError(HttpStatusCode.InternalServerError)
                else respond("""{"suggestions":$suggestions}""", headers = json)
            }
            request.method == HttpMethod.Get && path == "/api/v1/logs/recipes" -> {
                historyReads.trySend(
                    request.url.parameters["from"]!! to request.url.parameters["to"]!!
                )
                val gate = historyGates.removeFirstOrNull()
                if (failHistory) respondError(HttpStatusCode.InternalServerError)
                else respond(gate?.await() ?: history, headers = json)
            }
            request.method == HttpMethod.Get && path.startsWith("/api/v1/recipes/") ->
                recipeDetails[path.substringAfterLast('/')]?.let { respond(it, headers = json) }
                    ?: respondError(HttpStatusCode.NotFound)
            request.method == HttpMethod.Get && path == "/api/v1/recipes" ->
                respond("[${recipeList.joinToString(",")}]", headers = json)
            path.endsWith("/panels") -> respond("""{"panels":[]}""", headers = json)
            path.startsWith("/api/v1/food-products/") -> respond(product, headers = json)
            path == "/api/v1/household" ->
                if (failHousehold) respondError(HttpStatusCode.InternalServerError)
                else respond("""{"members":[${members.joinToString(",")}]}""", headers = json)
            path == "/api/v1/me/fuel" ->
                if (failTotals) respondError(HttpStatusCode.InternalServerError)
                else {
                    val from = LocalDate.parse(request.url.parameters["from"]!!)
                    val to = LocalDate.parse(request.url.parameters["to"]!!)
                    fuelRead.trySend(from to to)
                    respond(
                        fuelDaysJson(from, to, planned = 500.0, targets, sessions),
                        headers = json,
                    )
                }
            request.method == HttpMethod.Post && path == "/api/v1/me/training" ->
                if (failMinutes) {
                    respond(
                        PROBLEM_MINUTES,
                        HttpStatusCode.BadRequest,
                        headersOf(HttpHeaders.ContentType, "application/problem+json"),
                    )
                } else respond(sessionJson("s-new", THURSDAY, 45), headers = json)
            request.method == HttpMethod.Get && path.startsWith("/api/v1/plans/") -> {
                val start = path.removePrefix("/api/v1/plans/")
                plansRead.trySend(start)
                val withNotes = notes?.let { ",\"notes\":[${it.joinToString(",")}]" } ?: ""
                respond(
                    """{"startDate":"$start","entries":[${entries.joinToString(",")}]$withNotes}""",
                    headers = json,
                )
            }
            path.startsWith("/api/v1/plan-notes") ->
                if (request.method == HttpMethod.Delete) respond("", HttpStatusCode.NoContent)
                else respond(noteJson("n-new", "x", MONDAY, MONDAY), headers = json)
            request.method == HttpMethod.Delete -> {
                entries.removeAll { it.contains("\"id\":\"${path.substringAfterLast('/')}\"") }
                respond("", HttpStatusCode.NoContent)
            }
            request.method == HttpMethod.Post && path == "/api/v1/ingredients" ->
                if (failIngredient) {
                    respond(
                        """{"title":"Bad Request","status":400,"detail":"Name is taken."}""",
                        HttpStatusCode.BadRequest,
                        headersOf(HttpHeaders.ContentType, "application/problem+json"),
                    )
                } else {
                    respond(
                        """{"slug":"dragon-fruit-x1","name":"Dragon fruit","isShared":false,
                            "basis":"PER_100_G","nutrition":{"calories":60}}""",
                        headers = json,
                    )
                }
            request.method == HttpMethod.Post && path == "/api/v1/logs" ->
                respond(
                    """{"id":"log-1","date":"$MONDAY","mealType":"DINNER","description":"Logged",
                        "servings":1,"nutrition":{}}""",
                    headers = json,
                )
            request.method == HttpMethod.Post ->
                respond(recipeEntry("new", "DINNER", 2.0, ME), headers = json)
            request.method == HttpMethod.Patch ->
                if (patchGates.removeFirstOrNull()?.await() == false) {
                    respondError(HttpStatusCode.InternalServerError)
                } else respond(recipeEntry("e1", "DINNER", 2.0, ME), headers = json)
            path == "/api/v1/ingredients" ->
                respond(
                    """[{"slug":"banana","name":"Banana","isShared":true,"basis":"PER_PIECE",
                        "nutrition":{"calories":105}}]""",
                    headers = json,
                )
            else -> respond("[]", headers = json)
        }
    }

    suspend fun nextWrite(): Pair<String, JsonObject?> = writes.receive()
}

private class MemoryViewStore(var saved: PlanView? = null) : PlanViewStore {
    override fun load() = saved

    override fun save(view: PlanView) {
        saved = view
    }
}

private fun TestScope.model(server: Server, store: PlanViewStore = MemoryViewStore()) =
    PlanModel(
        this,
        store,
        planning = { MimosHttp(server.engine, API).api(::PlanningApi) },
        household = { MimosHttp(server.engine, API).api(::HouseholdApi) },
        recipes = { MimosHttp(server.engine, API).api(::RecipesApi) },
        plugins = { MimosHttp(server.engine, API).api(::PluginsApi) },
        logging = { MimosHttp(server.engine, API).api(::LoggingApi) },
        foodProducts = { MimosHttp(server.engine, API).api(::FoodProductsApi) },
        fuel = { MimosHttp(server.engine, API).api(::FuelApi) },
        today = { THURSDAY },
        searchDelayMillis = 0,
    )

private suspend fun PlanModel.loaded(): PlanWeek =
    (week.first { it is WeekState.Loaded } as WeekState.Loaded).week

private suspend fun PlanModel.settled() = busy.first { !it }

class PlanModelTest {
    @Test
    fun `the week opens on today's Monday with its members and totals`() = runTest {
        val server = Server().apply { entries += recipeEntry("e1", "DINNER", 2.0, ME) }
        val model = model(server)

        model.ensureLoaded()
        val week = model.loaded()

        assertEquals(MONDAY, server.plansRead.receive())
        assertEquals(LocalDate(2026, 11, 16), week.monday)
        assertEquals(listOf("e1"), week.entries.map { it.id })
        assertEquals(false, week.shared)
        assertEquals(500.0, week.total(LocalDate(2026, 11, 18))?.total?.calories)
    }

    @Test
    fun `without the household or the totals the week still plans`() = runTest {
        val server =
            Server().apply {
                failHousehold = true
                failTotals = true
            }
        val model = model(server)

        model.ensureLoaded()
        val week = model.loaded()

        assertEquals(emptyList(), week.members)
        assertNull(week.fuel)
        assertEquals(false, week.totalsShown(PlanView.Mine), "no totals to show")
    }

    @Test
    fun `the weeks move by seven days and back to this one`() = runTest {
        val server = Server()
        val model = model(server)
        model.ensureLoaded()
        assertEquals(MONDAY, server.plansRead.receive())

        model.nextWeek()
        assertEquals("2026-11-23", server.plansRead.receive())
        model.previousWeek()
        model.previousWeek()
        assertEquals("2026-11-09", model.monday.value.toString())
        model.thisWeek()
        assertEquals(LocalDate(2026, 11, 16), model.loaded().monday)
    }

    @Test
    fun `a recipe planned at dinner in a shared household cooks a serving for each member`() =
        runTest {
            val server = Server().apply { members = listOf(ME, PARTNER) }
            val model = model(server)
            model.ensureLoaded()
            model.loaded()

            model.openPicker(LocalDate(2026, 11, 17), MealType.DINNER)
            val recipe = model.picker.first { it.results != null }
            assertEquals(emptyList(), recipe.results)
            model.plan(
                MimosJson.decodeFromString<RecipeSummary>(
                    """{"id":"soup","title":"Soup","description":"","servings":4,
                        "isLibrary":true,"tags":[],"nutrition":{},
                        "createdAt":"2026-11-01T10:00:00Z","updatedAt":"2026-11-01T10:00:00Z"}"""
                )
            )

            val (call, body) = server.nextWrite()
            assertEquals("POST /api/v1/plans/$MONDAY/entries", call)
            assertEquals("2026-11-17", body!!["date"]!!.jsonPrimitive.content)
            assertEquals(2.0, body["servings"]!!.jsonPrimitive.content.toDouble())
            assertEquals("soup", body["recipeId"]!!.jsonPrimitive.content)
            assertTrue("diners" !in body, "the API gives dinner every member")
            assertTrue("optionIds" !in body, "a recipe without options plans in one tap")
            model.settled()
            assertEquals(PlanRoute.Week, model.route.value)
        }

    @Test
    fun `a household of one plans 2 servings and a food at one portion`() = runTest {
        val server = Server()
        val model = model(server)
        model.ensureLoaded()
        model.loaded()

        model.openPicker(LocalDate(2026, 11, 16), MealType.LUNCH)
        model.search("ban")
        val found = model.picker.first { it.query == "ban" && it.foods.isNotEmpty() }
        model.plan(found.foods.single())

        val (_, body) = server.nextWrite()
        assertEquals(1.0, body!!["servings"]!!.jsonPrimitive.content.toDouble())
        assertEquals("banana", body["food"]!!.jsonObject["catalogSlug"]!!.jsonPrimitive.content)
        assertTrue("unit" !in body["food"]!!.jsonObject, "a piece has no unit")
        assertTrue("optionIds" !in body, "a food never sends them, even an empty list")
    }

    @Test
    fun `a food the catalog lacks is added, then planned at a new food's amount`() = runTest {
        val server = Server()
        val model = model(server)
        model.ensureLoaded()
        model.loaded()
        model.openPicker(LocalDate(2026, 11, 16), MealType.LUNCH)

        model.search("ban")
        val banana = model.picker.first { it.query == "ban" && it.results != null }
        assertTrue(banana.offersNewIngredient, "nothing is called ban")
        model.search("Banana")
        assertTrue(
            !model.picker.first { it.query == "Banana" && it.results != null }.offersNewIngredient,
            "Banana is in the catalog",
        )

        model.search(" Dragon fruit ")
        model.picker.first { it.query == " Dragon fruit " && it.results != null }
        model.startNewIngredient()
        assertEquals("Dragon fruit", model.picker.value.adding?.name)
        assertTrue(!model.picker.value.offersNewIngredient, "the panel replaces the offer")

        model.editNewIngredient { it.copy(calories = "60") }
        model.saveNewIngredient()
        assertEquals(
            "Fill in all four values. Use 0 for none.",
            model.picker.value.adding?.error,
        )

        model.editNewIngredient { it.copy(proteinG = "1", carbsG = "13", fatG = "0") }
        model.saveNewIngredient()
        val (created, ingredient) = server.nextWrite()
        assertEquals("POST /api/v1/ingredients", created)
        assertEquals("Dragon fruit", ingredient!!["name"]!!.jsonPrimitive.content)
        assertEquals("PER_100_G", ingredient["basis"]!!.jsonPrimitive.content)

        val (planned, body) = server.nextWrite()
        assertEquals("POST /api/v1/plans/$MONDAY/entries", planned)
        assertEquals(100.0, body!!["servings"]!!.jsonPrimitive.content.toDouble())
        val food = body["food"]!!.jsonObject
        assertEquals("dragon-fruit-x1", food["catalogSlug"]!!.jsonPrimitive.content)
        assertEquals("g", food["unit"]!!.jsonPrimitive.content)
        model.settled()
        assertEquals(PlanRoute.Week, model.route.value)
        assertNull(model.picker.value.adding)
    }

    @Test
    fun `a new ingredient the API refuses keeps the panel open with its reason`() = runTest {
        val server = Server()
        server.failIngredient = true
        val model = model(server)
        model.ensureLoaded()
        model.loaded()
        model.openPicker(LocalDate(2026, 11, 16), MealType.LUNCH)
        model.search("Dragon fruit")
        model.picker.first { it.results != null }
        model.startNewIngredient()
        model.editNewIngredient {
            it.copy(calories = "60", proteinG = "1", carbsG = "13", fatG = "0")
        }

        model.saveNewIngredient()

        val refused = model.picker.first { it.adding?.error != null }.adding!!
        assertEquals("Name is taken.", refused.error)
        assertTrue(!refused.saving)
        assertEquals("POST /api/v1/ingredients", server.nextWrite().first)
        assertTrue(server.writes.tryReceive().isFailure, "nothing is planned")
        assertIs<PlanRoute.Pick>(model.route.value)
    }

    @Test
    fun `servings step by half and stop at the API's bounds`() = runTest {
        val server =
            Server().apply {
                entries += recipeEntry("e1", "DINNER", 2.0, ME)
                entries += recipeEntry("e2", "LUNCH", 0.5, ME)
            }
        val model = model(server)
        model.ensureLoaded()
        val week = model.loaded()

        model.fewerServings(week.entries[1])
        model.fewerServings(week.entries[0])

        val (call, body) = server.nextWrite()
        assertEquals("PATCH /api/v1/plans/$MONDAY/entries/e1", call, "0.5 servings go no lower")
        assertEquals(1.5, body!!["servings"]!!.jsonPrimitive.content.toDouble())
    }

    @Test
    fun `a meal's last diner cannot be taken off it`() = runTest {
        val server =
            Server().apply {
                members = listOf(ME, PARTNER)
                entries += recipeEntry("e1", "DINNER", 2.0, ME)
            }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()

        model.toggleDiner(entry, "me")
        model.toggleDiner(entry, "partner")

        val (call, body) = server.nextWrite()
        assertEquals("PATCH /api/v1/plans/$MONDAY/entries/e1", call)
        assertEquals(
            listOf("me", "partner"),
            body!!["diners"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
    }

    @Test
    fun `a meal eaten alone logs all its servings in one tap`() = runTest {
        val server = Server().apply { entries += recipeEntry("e1", "DINNER", 2.0, ME) }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()
        model.openMeal(entry)

        model.startLog(entry)

        val (call, body) = server.nextWrite()
        assertEquals("POST /api/v1/logs", call)
        assertEquals("r-e1", body!!["recipeId"]!!.jsonPrimitive.content)
        assertEquals(2.0, body["servings"]!!.jsonPrimitive.content.toDouble())
        assertTrue("optionIds" !in body, "a meal without options logs none")
        assertEquals(Logged("e1", "Stew e1 logged."), model.logged.first { it != null })
        assertEquals(null, model.sharing.value)
    }

    @Test
    fun `a shared meal starts at the caller's share and logs what they type, once it is one`() =
        runTest {
            val shared =
                recipeEntry("e1", "DINNER", 3.0, ME, PARTNER)
                    .replace("}]}", "}],\"yourShare\":1.5}")
            val server =
                Server().apply {
                    members = listOf(ME, PARTNER)
                    entries += shared
                }
            val model = model(server)
            model.ensureLoaded()
            val entry = model.loaded().entries.single()
            model.openMeal(entry)

            model.startLog(entry)
            assertEquals(Sharing("e1", "1.5"), model.sharing.value)
            model.editShare("0.05")
            model.logShare(entry)
            model.editShare("1.2")
            model.logShare(entry)

            val (call, body) = server.nextWrite()
            assertEquals("POST /api/v1/logs", call)
            assertEquals(1.2, body!!["servings"]!!.jsonPrimitive.content.toDouble())
            model.logged.first { it != null }
            assertEquals(null, model.sharing.value)
        }

    @Test
    fun `a planned food logs its amount with the nutrition its ingredient gives it`() = runTest {
        val banana =
            """{"id":"f1","date":"$MONDAY","mealType":"SNACK","servings":2,
                "food":{"catalogSlug":"banana","name":"Banana"},"diners":[$ME],"yourShare":2}"""
        val server = Server().apply { entries += banana }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()

        model.startLog(entry)

        val (_, body) = server.nextWrite()
        assertEquals("Banana, 2 pieces", body!!["description"]!!.jsonPrimitive.content)
        assertEquals(
            210.0,
            body["nutrition"]!!.jsonObject["calories"]!!.jsonPrimitive.content.toDouble(),
        )
    }

    @Test
    fun `a scanned product becomes the household's ingredient, planned at a serving`() = runTest {
        val server =
            Server().apply {
                product =
                    """{"barcode":"3017620422003","name":"Nutella","brand":"Ferrero",
                        "basis":"PER_100_G","servingSize":15,
                        "nutrition":{"calories":539,"proteinG":6.3,"carbsG":57.5,"fatG":30.9}}"""
            }
        val model = model(server)
        model.ensureLoaded()
        model.loaded()
        model.openPicker(LocalDate(2026, 11, 17), MealType.SNACK)

        model.scanner.open()
        model.scanner.type("3017620422003")
        model.scanner.lookUpTyped()

        val (created, ingredient) = server.nextWrite()
        assertEquals("POST /api/v1/ingredients", created)
        assertEquals("Nutella (Ferrero)", ingredient!!["name"]!!.jsonPrimitive.content)
        val (planned, entry) = server.nextWrite()
        assertEquals("POST /api/v1/plans/$MONDAY/entries", planned)
        assertEquals(
            "dragon-fruit-x1",
            entry!!["food"]!!.jsonObject["catalogSlug"]!!.jsonPrimitive.content,
        )
        assertEquals(15.0, entry["servings"]!!.jsonPrimitive.content.toDouble())
        model.route.first { it == PlanRoute.Week }
    }

    @Test
    fun `a scanned product missing a value opens the new ingredient with what is known`() =
        runTest {
            val server =
                Server().apply {
                    product =
                        """{"barcode":"50184453","name":"Yeast Extract","brand":"Marmite",
                            "basis":"PER_100_G","servingSize":8,"nutrition":{"calories":260}}"""
                }
            val model = model(server)
            model.ensureLoaded()
            model.loaded()
            model.openPicker(LocalDate(2026, 11, 17), MealType.SNACK)

            model.scanner.open()
            model.scanner.type("50184453")
            model.scanner.lookUpTyped()

            val adding = model.picker.first { it.adding != null }.adding!!
            assertEquals("Yeast Extract (Marmite)", adding.name)
            assertEquals("260", adding.calories)
            assertEquals("", adding.fatG)
            assertTrue(server.writes.tryReceive().isFailure)
        }

    @Test
    fun `the week reads the caller's fuel for its seven days, with targets while they are on`() =
        runTest {
            val server = Server().apply { targets = mapOf(THURSDAY to 2650) }
            val model = model(server)

            model.ensureLoaded()
            val week = model.loaded()

            assertEquals(
                LocalDate(2026, 11, 16) to LocalDate(2026, 11, 22),
                server.fuelRead.receive(),
            )
            assertTrue(week.targetsOn)
            assertEquals(2650, week.fuelOf(THURSDAY)?.target?.calories)
            assertNull(week.fuelOf(LocalDate(2026, 11, 18))?.target)
            assertEquals(500.0, week.total(THURSDAY)?.total?.calories)
        }

    @Test
    fun `training is added to the open day in whole minutes, and the week reloads`() = runTest {
        val server = Server().apply { targets = mapOf(THURSDAY to 2650) }
        val model = model(server)
        model.ensureLoaded()
        model.loaded()
        server.fuelRead.receive()
        model.openDay(THURSDAY)

        model.startTraining()
        model.editTraining { it.copy(minutes = "4.5") }
        model.addTraining(THURSDAY)
        assertEquals(true, model.training.value?.minutesError)
        assertTrue(server.writes.tryReceive().isFailure, "nothing is sent")

        model.editTraining { it.copy(minutes = "45") }
        assertEquals(false, model.training.value?.minutesError, "typing clears the error")
        model.addTraining(THURSDAY)

        val (write, body) = server.nextWrite()
        assertEquals("POST /api/v1/me/training", write)
        assertEquals("2026-11-19", body!!["date"]!!.jsonPrimitive.content)
        assertEquals("RIDE", body["sport"]!!.jsonPrimitive.content)
        assertEquals("45", body["durationMinutes"]!!.jsonPrimitive.content)
        assertEquals("ENDURANCE", body["intensity"]!!.jsonPrimitive.content)
        model.settled()
        assertNull(model.training.value)
        assertEquals(LocalDate(2026, 11, 16) to LocalDate(2026, 11, 22), server.fuelRead.receive())
        assertEquals(PlanRoute.Day(THURSDAY), model.route.value)
    }

    @Test
    fun `minutes the API refuses mark the field, and a refused removal says so`() = runTest {
        val server =
            Server().apply {
                targets = mapOf(THURSDAY to 2650)
                sessions = mapOf(THURSDAY to listOf(sessionJson("s1", THURSDAY, 60)))
                failMinutes = true
            }
        val model = model(server)
        model.ensureLoaded()
        val session = model.loaded().fuelOf(THURSDAY)!!.sessions.single()
        model.openDay(THURSDAY)

        model.startTraining()
        model.editTraining { it.copy(minutes = "2000") }
        model.addTraining(THURSDAY)
        server.nextWrite()
        model.settled()
        assertEquals(true, model.training.value?.minutesError)
        assertNull(model.error.value, "the field says what to fix")

        server.failWrites = true
        model.removeTraining(session)
        assertEquals("DELETE /api/v1/me/training/s1", server.nextWrite().first)
        model.settled()
        assertEquals(TrainingFailures.REMOVE, model.error.value)
    }

    @Test
    fun `a fuel change reloads an opened week, and leaves an unopened one to load when opened`() =
        runTest {
            val server = Server()
            val model = model(server)
            model.changedElsewhere()
            assertTrue(server.fuelRead.tryReceive().isFailure, "never opened")

            model.ensureLoaded()
            model.loaded()
            server.fuelRead.receive()
            model.changedElsewhere()
            server.fuelRead.receive()
        }

    @Test
    fun `the Kitchen home opens tonight's picker, and a meal that closes once it is gone`() =
        runTest {
            val server = Server().apply { entries += recipeEntry("e1", "DINNER", 2.0, ME) }
            val model = model(server)
            model.planTonight()
            assertEquals(PlanRoute.Pick(THURSDAY, MealType.DINNER), model.route.value)

            val entry = model.loaded().entries.single()
            server.entries.clear()
            model.showMeal(entry)
            assertEquals(PlanRoute.Meal("e1"), model.route.value)
            model.route.first { it == PlanRoute.Week }
        }

    @Test
    fun `removing a meal closes its inspector and reloads the week`() = runTest {
        val server = Server().apply { entries += recipeEntry("e1", "DINNER", 2.0, ME) }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()
        model.openMeal(entry)

        model.remove(entry)

        assertEquals("DELETE /api/v1/plans/$MONDAY/entries/e1", server.nextWrite().first)
        model.settled()
        assertEquals(PlanRoute.Week, model.route.value)
        assertEquals(emptyList(), model.loaded().entries)
    }

    @Test
    fun `a change the API refuses says so and keeps the meal open`() = runTest {
        val server =
            Server().apply {
                entries += recipeEntry("e1", "DINNER", 2.0, ME)
                failWrites = true
            }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()
        model.openMeal(entry)

        model.moreServings(entry)
        server.nextWrite()
        model.settled()

        assertEquals("Could not change the servings.", model.error.value)
        assertEquals(PlanRoute.Meal("e1"), model.route.value)
    }

    @Test
    fun `choosing Mine is remembered and closes a meal the caller does not eat`() = runTest {
        val store = MemoryViewStore(PlanView.Everyone)
        val server =
            Server().apply {
                members = listOf(ME, PARTNER)
                entries += recipeEntry("theirs", "LUNCH", 1.0, PARTNER)
            }
        val model = model(server, store)
        model.ensureLoaded()
        val week = model.loaded()
        assertEquals(PlanView.Everyone, model.view.value)
        assertEquals(listOf("theirs"), week.shown(PlanView.Everyone).map { it.id })
        model.openMeal(week.entries.single())

        model.chooseView(PlanView.Mine)

        assertEquals(PlanView.Mine, store.saved)
        assertEquals(PlanRoute.Week, model.route.value)
        assertEquals(emptyList(), week.shown(PlanView.Mine))
    }

    @Test
    fun `a week that fails to load says so`() = runTest {
        val server = Server()
        val failing =
            PlanModel(
                this,
                MemoryViewStore(),
                planning = {
                    MimosHttp(MockEngine { respondError(HttpStatusCode.BadGateway) }, API)
                        .api(::PlanningApi)
                },
                household = { MimosHttp(server.engine, API).api(::HouseholdApi) },
                recipes = { MimosHttp(server.engine, API).api(::RecipesApi) },
                plugins = { MimosHttp(server.engine, API).api(::PluginsApi) },
                logging = { MimosHttp(server.engine, API).api(::LoggingApi) },
                foodProducts = { MimosHttp(server.engine, API).api(::FoodProductsApi) },
                fuel = { MimosHttp(server.engine, API).api(::FuelApi) },
                today = { THURSDAY },
            )

        failing.ensureLoaded()

        assertIs<WeekState.Failed>(failing.week.first { it is WeekState.Failed })
    }

    @Test
    fun `the week's suggestions come with it, and their failure only empties them`() = runTest {
        val server = Server().apply { suggestions = "[${suggestion("a", "b")}]" }
        val model = model(server)
        model.ensureLoaded()
        assertEquals("Italy week", model.loaded().suggestions.single().title)

        server.failSuggestions = true
        model.nextWeek()
        val next =
            (model.week.first { it is WeekState.Loaded && it.week.monday.day == 23 }
                    as WeekState.Loaded)
                .week
        assertEquals(emptyList(), next.suggestions)
    }

    @Test
    fun `applying a suggestion adds each meal through the plan, counting those added`() = runTest {
        val server = Server().apply { suggestions = "[${suggestion("a", "b", "c")}]" }
        val model = model(server)
        model.ensureLoaded()
        val card = model.loaded().suggestions.single()
        server.failRecipes = setOf("b")

        model.applySuggestion(card)

        for (recipe in listOf("a", "b", "c")) {
            val (call, body) = server.nextWrite()
            assertEquals("POST /api/v1/plans/$MONDAY/entries", call)
            assertEquals(recipe, body!!["recipeId"]!!.jsonPrimitive.content)
            assertEquals("DINNER", body["mealType"]!!.jsonPrimitive.content)
            assertEquals(2.0, body["servings"]!!.jsonPrimitive.content.toDouble())
            assertTrue("diners" !in body, "the API gives dinner every member")
        }
        model.settled()
        assertEquals("Added 2 meals from \"Italy week\".", model.notice.value)
        assertNull(model.error.value)
        assertEquals(false, model.applying.value)

        model.openDay(LocalDate(2026, 11, 16))
        assertNull(model.notice.value, "the notice lasts until the next screen")
    }

    @Test
    fun `a suggestion none of whose meals could be added says so`() = runTest {
        val server = Server().apply { suggestions = "[${suggestion("a")}]" }
        val model = model(server)
        model.ensureLoaded()
        server.failRecipes = setOf("a")

        model.applySuggestion(model.loaded().suggestions.single())
        server.nextWrite()
        model.settled()

        assertEquals("Could not add that suggestion.", model.notice.value)
    }

    @Test
    fun `the week carries its notes, none from a server that has none`() = runTest {
        val server =
            Server().apply { notes = listOf(noteJson("n1", "Holiday", "2026-11-09", "2026-11-17")) }
        val model = model(server)
        model.ensureLoaded()

        assertEquals(listOf("n1"), model.loaded().notes.map { it.id })

        val old = Server().apply { notes = null }
        val oldModel = model(old)
        oldModel.ensureLoaded()
        assertEquals(emptyList(), oldModel.loaded().notes)
    }

    @Test
    fun `a new note starts on the tapped day, is saved trimmed, and the week reloads`() = runTest {
        val server = Server()
        val model = model(server)
        model.ensureLoaded()
        model.loaded()
        val tuesday = LocalDate(2026, 11, 17)

        model.addNote(tuesday)
        assertEquals(PlanRoute.Note(null), model.route.value)
        assertEquals(NoteDraft(null, "", tuesday, tuesday), model.note.value)
        model.editNote { it.copy(text = "  Dinner out  ", to = it.to.plus(DatePeriod(days = 1))) }
        model.saveNote()

        val (write, body) = server.nextWrite()
        assertEquals("POST /api/v1/plan-notes", write)
        assertEquals("Dinner out", body!!["text"]!!.jsonPrimitive.content)
        assertEquals("2026-11-17", body["startDate"]!!.jsonPrimitive.content)
        assertEquals("2026-11-18", body["endDate"]!!.jsonPrimitive.content)
        model.settled()
        assertEquals(PlanRoute.Week, model.route.value)
        assertNull(model.note.value)
    }

    @Test
    fun `a note with a problem is not saved, and back drops the draft`() = runTest {
        val server = Server()
        val model = model(server)
        model.ensureLoaded()
        model.loaded()

        model.addNote(LocalDate(2026, 11, 17))
        model.saveNote()
        assertNull(server.writes.tryReceive().getOrNull())

        model.back()
        assertNull(model.note.value)
        assertEquals(PlanRoute.Week, model.route.value)
    }

    @Test
    fun `an existing note is changed or removed, and a refusal keeps the form open`() = runTest {
        val server =
            Server().apply { notes = listOf(noteJson("n1", "Holiday", "2026-11-16", "2026-11-17")) }
        val model = model(server)
        model.ensureLoaded()
        val note = model.loaded().notes.single()

        model.openNote(note)
        assertEquals(NoteDraft("n1", "Holiday", note.startDate, note.endDate), model.note.value)
        model.editNote { it.copy(text = "Trip") }
        model.saveNote()
        val (write, body) = server.nextWrite()
        assertEquals("PATCH /api/v1/plan-notes/n1", write)
        assertEquals("Trip", body!!["text"]!!.jsonPrimitive.content)
        model.settled()
        assertEquals(PlanRoute.Week, model.route.value)

        model.openNote(note)
        model.removeNote()
        assertEquals("DELETE /api/v1/plan-notes/n1", server.nextWrite().first)
        model.settled()
        assertEquals(PlanRoute.Week, model.route.value)

        server.failWrites = true
        model.openNote(note)
        model.removeNote()
        model.settled()
        assertEquals(PlanRoute.Note("n1"), model.route.value)
        assertEquals("Could not remove that note.", model.error.value)
    }

    @Test
    fun `the history is read as the picker opens and its filter starts off each time`() = runTest {
        val server =
            Server().apply {
                recipeList = listOf(summary("stew", "Stew"), summary("soup", "Soup"))
                history = eaten("soup", "2026-11-10", "DINNER")
            }
        val model = model(server)
        model.ensureLoaded()
        model.loaded()

        model.openPicker(THURSDAY, MealType.DINNER)

        assertEquals("2026-09-28" to "2026-11-19", server.historyReads.receive())
        model.history.first { it is HistoryState.Loaded }
        assertNull(model.picker.value.filter)
        assertEquals(2, model.picker.first { it.results != null }.results!!.size)

        model.chooseFilter(HistoryFilter.Ago)
        assertEquals(listOf("Soup"), model.picker.value.titles())
        model.chooseFilter(HistoryFilter.Ago)
        assertNull(model.picker.value.filter)
        assertEquals(2, model.picker.value.results!!.size)

        model.chooseFilter(HistoryFilter.New)
        model.openPicker(THURSDAY, MealType.DINNER)
        assertNull(model.picker.value.filter)
        model.reset()
        assertEquals(HistoryState.Loading, model.history.value)
    }

    @Test
    fun `a filter waits for the history and a failed read lists nothing as not logged`() = runTest {
        val gate = CompletableDeferred<String>()
        val server =
            Server().apply {
                recipeList = listOf(summary("stew", "Stew", "dinner"))
                historyGates += gate
            }
        val model = model(server)
        model.openPicker(THURSDAY, MealType.DINNER)
        model.picker.first { it.results != null }

        model.chooseFilter(HistoryFilter.New)
        assertNull(model.picker.value.results, "Searching… while the history is read")
        gate.complete("[]")
        assertEquals(listOf("Stew"), model.picker.first { it.results != null }.titles())

        server.failHistory = true
        model.openPicker(THURSDAY, MealType.DINNER)
        model.chooseFilter(HistoryFilter.New)
        model.history.first { it == HistoryState.Failed }
        assertNull(model.picker.value.results)
    }

    @Test
    fun `a filter whose recipes fill the list still knows the food by that name`() = runTest {
        val server =
            Server().apply { recipeList = List(20) { summary("r$it", "Banana bread $it") } }
        val model = model(server)
        model.openPicker(THURSDAY, MealType.DINNER)
        model.history.first { it is HistoryState.Loaded }
        model.chooseFilter(HistoryFilter.Ago)

        model.search("Banana")

        val picker = model.picker.first { it.query == "Banana" && it.results?.size == 20 }
        assertTrue(!picker.offersNewIngredient, "Banana is in the catalog")
    }

    @Test
    fun `a slow history answer never lands over a newer one`() = runTest {
        val slow = CompletableDeferred<String>()
        val server =
            Server().apply {
                historyGates += slow
                history = eaten("soup", "2026-11-12", "DINNER")
            }
        val model = model(server)
        model.openPicker(THURSDAY, MealType.DINNER)
        server.historyReads.receive()
        model.openPicker(THURSDAY, MealType.LUNCH)
        val newer = model.history.first { it is HistoryState.Loaded } as HistoryState.Loaded

        slow.complete(eaten("soup", "2026-01-01", "DINNER"))
        advanceUntilIdle()

        assertEquals(newer, model.history.value)
    }

    @Test
    fun `selecting a planned recipe reads the history again, even after a failed read`() = runTest {
        val server =
            Server().apply {
                entries += recipeEntry("e1", "DINNER", 2.0, ME)
                failHistory = true
            }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()

        model.openMeal(entry)
        model.history.first { it == HistoryState.Failed }
        server.historyReads.receive()

        server.failHistory = false
        model.back()
        model.openPicker(THURSDAY, MealType.DINNER)
        server.historyReads.receive()
        model.history.first { it is HistoryState.Loaded }
    }

    @Test
    fun `logging a meal reads the history again`() = runTest {
        val server = Server().apply { entries += recipeEntry("e1", "DINNER", 2.0, ME) }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()
        model.openMeal(entry)
        model.history.first { it is HistoryState.Loaded }
        server.historyReads.receive()

        server.history = eaten("r-e1", "2026-11-19", "DINNER")
        model.startLog(entry)
        model.logged.first { it != null }

        server.historyReads.receive()
        val read =
            model.history.first { (it as? HistoryState.Loaded)?.byRecipe?.isNotEmpty() == true }
        assertEquals(listOf("r-e1"), (read as HistoryState.Loaded).byRecipe.keys.toList())
    }

    @Test
    fun `a recipe with options asks for them before it is planned, and plans with the picks`() =
        runTest {
            val server = Server().apply { recipeDetails["pizza"] = pizzaDetail("pizza") }
            val model = model(server)
            model.ensureLoaded()
            model.loaded()
            model.openPicker(LocalDate(2026, 11, 17), MealType.DINNER)
            model.picker.first { it.results != null }

            model.plan(withOptions("pizza"))

            val choosing = model.picker.first { it.choosing?.detail is ChoosingDetail.Loaded }
            assertEquals(emptyList(), choosing.choosing?.picked)
            assertTrue(server.writes.tryReceive().isFailure, "nothing is planned yet")
            assertEquals(
                PlanRoute.Pick(LocalDate(2026, 11, 17), MealType.DINNER),
                model.route.value,
            )

            model.chooseOptions(listOf("pep"))
            model.planChoosing()

            val (call, body) = server.nextWrite()
            assertEquals("POST /api/v1/plans/$MONDAY/entries", call)
            assertEquals("pizza", body!!["recipeId"]!!.jsonPrimitive.content)
            assertEquals(
                listOf("pep"),
                body["optionIds"]!!.jsonArray.map { it.jsonPrimitive.content },
            )
            model.settled()
            assertEquals(PlanRoute.Week, model.route.value)
        }

    @Test
    fun `no new ingredient is offered while a recipe's options are asked for`() = runTest {
        val server =
            Server().apply {
                recipeList = listOf(summary("pizza", "Pizza"))
                recipeDetails["pizza"] = pizzaDetail("pizza")
            }
        val model = model(server)
        model.ensureLoaded()
        model.loaded()
        model.openPicker(LocalDate(2026, 11, 17), MealType.DINNER)
        model.search("pizza")
        assertTrue(
            model.picker.first { it.query == "pizza" && it.results != null }.offersNewIngredient
        )

        model.plan(withOptions("pizza"))

        assertTrue(!model.picker.first { it.choosing != null }.offersNewIngredient)
    }

    @Test
    fun `a recipe's options can be left unpicked, backed out of, or dropped by a new search`() =
        runTest {
            val server = Server().apply { recipeDetails["pizza"] = pizzaDetail("pizza") }
            val model = model(server)
            model.ensureLoaded()
            model.loaded()
            model.openPicker(LocalDate(2026, 11, 17), MealType.DINNER)
            model.picker.first { it.results != null }
            val pizza = withOptions("pizza")

            model.plan(pizza)
            model.picker.first { it.choosing?.detail is ChoosingDetail.Loaded }
            model.cancelChoosing()
            assertNull(model.picker.value.choosing)

            model.plan(pizza)
            model.picker.first { it.choosing?.detail is ChoosingDetail.Loaded }
            model.search("pi")
            assertNull(model.picker.value.choosing)

            model.plan(pizza)
            model.picker.first { it.choosing?.detail is ChoosingDetail.Loaded }
            model.planChoosing()
            val (_, body) = server.nextWrite()
            assertEquals(0, body!!["optionIds"]!!.jsonArray.size, "as written is an empty list")
        }

    @Test
    fun `options that cannot be read plan nothing, and say so`() = runTest {
        val server = Server()
        val model = model(server)
        model.ensureLoaded()
        model.loaded()
        model.openPicker(LocalDate(2026, 11, 17), MealType.DINNER)
        model.picker.first { it.results != null }

        model.plan(withOptions("pizza"))
        model.picker.first { it.choosing?.detail == ChoosingDetail.Failed }
        model.planChoosing()

        assertTrue(server.writes.tryReceive().isFailure)
    }

    @Test
    fun `a planned meal's options are saved from its details through optionIds`() = runTest {
        val server =
            Server().apply {
                entries += optionedEntry("e1", "pep:Pepperoni")
                recipeDetails["r-e1"] = pizzaDetail("r-e1")
            }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()
        model.openMeal(entry)
        assertEquals("r-e1", model.entryRecipe.first { it != null }?.id)

        model.changeOptions(entry, emptyList())
        assertEquals(OptionPicks("e1", emptyList()), model.picks.value)

        val (call, body) = server.nextWrite()
        assertEquals("PATCH /api/v1/plans/$MONDAY/entries/e1", call)
        assertEquals(0, body!!["optionIds"]!!.jsonArray.size, "as written clears the picks")
        assertTrue("servings" !in body && "diners" !in body)
        model.picks.first { it == null }
    }

    @Test
    fun `quick picks go one request at a time, the newest wanted sent next`() = runTest {
        val server =
            Server().apply {
                entries += optionedEntry("e1", "pep:Pepperoni")
                recipeDetails["r-e1"] = pizzaDetail("r-e1")
            }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()
        model.openMeal(entry)
        model.entryRecipe.first { it != null }
        val first = CompletableDeferred<Boolean>().also { server.patchGates += it }
        val second = CompletableDeferred<Boolean>().also { server.patchGates += it }
        while (server.plansRead.tryReceive().isSuccess) {}

        model.changeOptions(entry, emptyList())
        server.nextWrite()
        model.changeOptions(entry, listOf("pep"))
        model.changeOptions(entry, emptyList())
        assertEquals(OptionPicks("e1", emptyList()), model.picks.value, "the newest, at once")
        assertTrue(server.writes.tryReceive().isFailure, "none is sent while one is in flight")

        first.complete(true)
        val (_, body) = server.nextWrite()
        assertEquals(0, body!!["optionIds"]!!.jsonArray.size, "only the newest picks wanted")
        assertTrue(server.plansRead.tryReceive().isFailure, "the week is read once, at the end")
        second.complete(true)
        model.picks.first { it == null }

        server.plansRead.receive()
        assertTrue(server.plansRead.tryReceive().isFailure)
        assertTrue(server.writes.tryReceive().isFailure, "no third request")
    }

    @Test
    fun `quick picks that fail return to the saved picks and send nothing more`() = runTest {
        val server =
            Server().apply {
                entries += optionedEntry("e1", "pep:Pepperoni")
                recipeDetails["r-e1"] = pizzaDetail("r-e1")
            }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()
        model.openMeal(entry)
        model.entryRecipe.first { it != null }
        val gate = CompletableDeferred<Boolean>().also { server.patchGates += it }

        model.changeOptions(entry, emptyList())
        server.nextWrite()
        model.changeOptions(entry, listOf("pep"))
        gate.complete(false)
        model.picks.first { it == null }

        assertEquals("Could not change the options.", model.error.value)
        assertTrue(server.writes.tryReceive().isFailure, "what was wanted is dropped")
        val shown = (model.week.value as WeekState.Loaded).week.entries.single()
        assertEquals(listOf("pep"), io.github.noahhhx.mimos.recipes.plannedOptionIds(shown))
    }

    @Test
    fun `a log waits for the picks on their way and takes the saved ones`() = runTest {
        val server = Server().apply { entries += optionedEntry("e1", "pep:Pepperoni") }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()
        model.openMeal(entry)
        val gate = CompletableDeferred<Boolean>().also { server.patchGates += it }

        model.changeOptions(entry, emptyList())
        server.nextWrite()
        model.startLog(entry)
        assertTrue(server.writes.tryReceive().isFailure, "nothing is logged while picks are sent")
        gate.complete(true)

        val (call, body) = server.nextWrite()
        assertEquals("POST /api/v1/logs", call)
        assertTrue("optionIds" !in body!!, "the saved picks, none, not the entry's old ones")
    }

    @Test
    fun `a log after picks that failed takes the picks the meal had`() = runTest {
        val server = Server().apply { entries += optionedEntry("e1", "pep:Pepperoni") }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()
        model.openMeal(entry)
        val gate = CompletableDeferred<Boolean>().also { server.patchGates += it }

        model.changeOptions(entry, emptyList())
        server.nextWrite()
        model.startLog(entry)
        gate.complete(false)

        val (_, body) = server.nextWrite()
        assertEquals(
            listOf("pep"),
            body!!["optionIds"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
    }

    @Test
    fun `a meal planned with options logs them`() = runTest {
        val server = Server().apply { entries += optionedEntry("e1", "pep:Pepperoni") }
        val model = model(server)
        model.ensureLoaded()
        val entry = model.loaded().entries.single()
        assertEquals("Pepperoni", io.github.noahhhx.mimos.recipes.plannedOptionNames(entry))

        model.openMeal(entry)
        model.startLog(entry)

        val (call, body) = server.nextWrite()
        assertEquals("POST /api/v1/logs", call)
        assertEquals(
            listOf("pep"),
            body!!["optionIds"]!!.jsonArray.map { it.jsonPrimitive.content },
        )
    }
}

/** A Country of the Week card of dinners, one a day from Monday, for each recipe id. */
private fun suggestion(vararg recipeIds: String): String {
    val entries = recipeIds.mapIndexed { day, id ->
        """{"date":"2026-11-${16 + day}","mealType":"DINNER","recipeId":"$id",
                "recipeTitle":"Dish $id","servings":2}"""
    }
    return """{"pluginId":"country-week","pluginName":"Country of the Week","title":"Italy week",
        "icon":"🇮🇹","entries":[${entries.joinToString(",")}]}"""
}

private fun summary(id: String, title: String, vararg tags: String) =
    """{"id":"$id","title":"$title","description":"","servings":2,"isLibrary":false,
        "tags":[${tags.joinToString(",") { "\"$it\"" }}],"nutrition":{},
        "createdAt":"2026-11-01T10:00:00Z","updatedAt":"2026-11-01T10:00:00Z"}"""

/** A listed recipe that has options (ADR-0045). */
private fun withOptions(id: String) =
    MimosJson.decodeFromString<RecipeSummary>(summary(id, "Pizza")).copy(hasOptions = true)

private fun eaten(recipeId: String, date: String, mealType: String) =
    """[{"recipeId":"$recipeId","lastEaten":"$date","dates":["$date"],"mealTypes":["$mealType"]}]"""

private fun PickerState.titles() =
    results!!.filterIsInstance<LogWhat.Recipe>().map { it.recipe.title }
