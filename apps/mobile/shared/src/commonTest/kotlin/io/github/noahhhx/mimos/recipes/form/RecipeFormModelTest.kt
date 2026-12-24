package io.github.noahhhx.mimos.recipes.form

import io.github.noahhhx.mimos.api.apis.RecipePicturesApi
import io.github.noahhhx.mimos.api.apis.RecipesApi
import io.github.noahhhx.mimos.api.models.IngredientLineStatus
import io.github.noahhhx.mimos.api.models.NutritionSource
import io.github.noahhhx.mimos.api.models.RecipeDetail
import io.github.noahhhx.mimos.client.MimosHttp
import io.github.noahhhx.mimos.ingredients.NewIngredientDraft
import io.github.noahhhx.mimos.recipes.pictures.PickedPicture
import io.github.noahhhx.mimos.recipes.pictures.PictureShrinker
import io.github.noahhhx.mimos.recipes.pictures.PictureSlot
import io.github.noahhhx.mimos.recipes.pictures.PreparedPicture
import io.github.noahhhx.mimos.recipes.pictures.RecipePictures
import io.github.noahhhx.mimos.recipes.pictures.Shrunk
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.engine.mock.toByteArray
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val API = "https://api.mimos.example.com"

private const val CATALOG =
    """[{"slug":"olive-oil","name":"Olive oil","isShared":true,"basis":"PER_100_ML",
        "nutrition":{"calories":813,"proteinG":0,"carbsG":0,"fatG":92}},
       {"slug":"garlic-clove","name":"Garlic clove","isShared":true,"basis":"PER_PIECE",
        "nutrition":{"calories":4,"proteinG":0,"carbsG":1,"fatG":0}}]"""

private fun summary(id: String, title: String) =
    """{"id":"$id","title":"$title","description":"d","servings":8,"isLibrary":false,
        "createdAt":"2026-11-01T10:00:00Z","updatedAt":"2026-11-01T10:00:00Z",
        "tags":[],"nutrition":{"calories":278,"proteinG":6,"carbsG":47,"fatG":6}}"""

/** [groups] are the recipe's `optionGroups`, whole JSON; none leaves them out, as an old server. */
private fun detail(id: String, title: String, groups: String? = null) =
    """{"id":"$id","title":"$title","description":"Warm.","servings":2,"isLibrary":false,
        "tags":["soup"],"nutrition":{},"nutritionSource":"INGREDIENTS",
        "ingredients":[{"name":"olive oil","quantity":1,"unit":"tbsp","catalogSlug":"olive-oil"}],
        "steps":[{"instruction":"Simmer."}],"pictures":[]${groups?.let { ",\"optionGroups\":$it" } ?: ""}}"""

/** A recipe with versions, one of which has an id the form must send back. */
private const val VERSIONS =
    """[{"kind":"VERSION","options":[{"id":"v-chicken","name":"Chicken",
        "ingredients":[{"name":"garlic clove","quantity":2,"catalogSlug":"garlic-clove"}],
        "ingredientNutrition":[{"calories":8}],"steps":[{"afterStep":1,"instruction":"Fry it."}],
        "nutrition":{"calories":8}}]}]"""

/** A request as the server saw it: its method, path, JSON body, and other body as text. */
private class Seen(
    val method: HttpMethod,
    val path: String,
    val body: JsonObject?,
    val contentType: String? = null,
    val raw: String? = null,
)

/** Shrinks a picked picture to its URI's bytes; one whose URI ends in "bad" cannot be read. */
private class FakeShrinker : PictureShrinker {
    override suspend fun shrink(picked: PickedPicture): Shrunk =
        if (picked.uri.endsWith("bad")) Shrunk.Failed("${picked.uri} can't be read as a picture.")
        else Shrunk.Ready(PreparedPicture(picked.uri.encodeToByteArray()))
}

private class Server {
    // The engine answers on Ktor's dispatcher while a test reads, so each read
    // takes a snapshot rather than iterating a list another thread appends to.
    private val requests = MutableStateFlow(emptyList<Seen>())
    val seen: List<Seen>
        get() = requests.value

    var recipeStatus = HttpStatusCode.OK

    /** The `optionGroups` a read recipe has, whole JSON. */
    var groups: String? = null
    var problem: String? = null
    var estimateFails = false
    var pictureFails = false
    private var uploads = 0

    val engine = MockEngine { request ->
        val body =
            (request.body as? TextContent)?.text?.let { Json.parseToJsonElement(it).jsonObject }
        val path = request.url.encodedPath
        val raw = if (body == null) request.body.toByteArray().decodeToString() else null
        requests.update {
            it + Seen(request.method, path, body, request.body.contentType?.toString(), raw)
        }
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        when {
            path.endsWith("/pictures") && pictureFails ->
                respond(
                    """{"title":"Bad Request","status":400,"detail":"Not a picture."}""",
                    HttpStatusCode.BadRequest,
                    headersOf(HttpHeaders.ContentType, "application/problem+json"),
                )
            path.endsWith("/pictures") ->
                respond("""{"id":"picture-${++uploads}"}""", HttpStatusCode.Created, json)
            path == "/api/v1/ingredients" && request.method == HttpMethod.Get ->
                respond(CATALOG, headers = json)
            path == "/api/v1/ingredients" ->
                respond(
                    """{"slug":"dragon-fruit-x1","name":"${body!!["name"]!!.jsonPrimitive.content}",
                        "isShared":false,"basis":"PER_PIECE","nutrition":{"calories":60}}""",
                    headers = json,
                )
            path == "/api/v1/recipes/nutrition-estimate" ->
                if (estimateFails) respondError(HttpStatusCode.InternalServerError)
                else {
                    val lines = body!!["ingredients"]!!.jsonArray.map { "\"COUNTED\"" }
                    respond(
                        """{"nutrition":{"calories":100},"lines":$lines}""",
                        headers = json,
                    )
                }
            path == "/api/v1/recipes" && request.method == HttpMethod.Get ->
                respond(
                    "[${summary("r-focaccia", "Focaccia")},${summary("r1", "Soup")}]",
                    headers = json,
                )
            problem != null ->
                respond(
                    problem!!,
                    HttpStatusCode.BadRequest,
                    headersOf(HttpHeaders.ContentType, "application/problem+json"),
                )
            path == "/api/v1/recipes" -> respond(detail("new-id", "Made"), headers = json)
            else ->
                respond(detail(path.substringAfterLast('/'), "Soup", groups), recipeStatus, json)
        }
    }

    fun estimates() = seen.filter { it.path == "/api/v1/recipes/nutrition-estimate" }

    /** What changed the recipe, in order: "POST /api/v1/recipes", and the like. */
    fun writes() =
        seen
            .filter { it.method != HttpMethod.Get && !it.path.endsWith("/nutrition-estimate") }
            .map { "${it.method.value} ${it.path}" }
}

private class Harness(scope: TestScope, val server: Server = Server()) {
    val saved = MutableStateFlow<List<RecipeDetail>>(emptyList())
    val model =
        RecipeFormModel(
            scope,
            { MimosHttp(server.engine, API).api(::RecipesApi) },
            RecipePictures({ MimosHttp(server.engine, API).api(::RecipePicturesApi) }),
            FakeShrinker(),
            onSaved = { saved.value += it },
        )

    fun editing() = model.state.value as RecipeFormState.Editing

    /** The form once its estimate has an answer, or has nothing to ask. */
    suspend fun settled() =
        model.state.first { it is RecipeFormState.Editing && it.estimate !is Estimate.Pending }
            as RecipeFormState.Editing

    /** The form once every list of rows has its estimate. */
    suspend fun allSettled() =
        model.state.first {
            it is RecipeFormState.Editing && it.estimates.values.none { e -> e is Estimate.Pending }
        } as RecipeFormState.Editing

    suspend fun savedIds() = saved.first { it.isNotEmpty() }.map { it.id }
}

private suspend fun RecipeFormModel.awaitEditing() =
    state.first { it is RecipeFormState.Editing } as RecipeFormState.Editing

class RecipeFormModelTest {
    @Test
    fun `a new recipe opens with the catalog, the household's recipes, and an empty form`() =
        runTest {
            val h = Harness(this)
            h.model.open(null)
            val form = h.model.awaitEditing()

            assertNull(form.recipeId)
            assertEquals(RecipeDraft(), form.draft)
            assertEquals(listOf("olive-oil", "garlic-clove"), form.catalog.map { it.slug })
            assertEquals(listOf("r-focaccia", "r1"), form.recipes.map { it.id })
        }

    @Test
    fun `an edit opens the recipe's own values and never offers the recipe to itself`() = runTest {
        val h = Harness(this)
        h.model.open("r1")
        val form = h.model.awaitEditing()

        assertEquals("r1", form.recipeId)
        assertEquals("soup", form.draft.tags)
        assertEquals(RowLink.Entry("olive-oil"), form.draft.ingredients.single().link)
        assertEquals(listOf("r-focaccia"), form.recipes.map { it.id })
    }

    @Test
    fun `a form that cannot load says so, and a retry loads it`() = runTest {
        val h = Harness(this)
        h.server.recipeStatus = HttpStatusCode.NotFound
        h.model.open("gone")
        assertIs<RecipeFormState.Failed>(
            h.model.state.first { it is RecipeFormState.Failed || it is RecipeFormState.Editing }
        )

        h.server.recipeStatus = HttpStatusCode.OK
        h.model.retry()
        assertEquals("gone", h.model.awaitEditing().recipeId)
    }

    @Test
    fun `typing a name links the entry it names, and the estimate is asked once, after the pause`() =
        runTest {
            val h = Harness(this)
            h.model.open(null)
            h.settled()
            val before = h.server.estimates().size

            h.model.editRow(0) { it.copy(quantity = "2", unit = "tbsp") }
            for (name in listOf("o", "ol", "olive", "olive oil")) h.model.typeName(0, name)
            h.model.edit { it.copy(title = "Dressing") }
            assertIs<Estimate.Pending>(h.editing().estimate)
            val form = h.settled()

            assertEquals(RowLink.Entry("olive-oil"), form.draft.ingredients[0].link)
            val asked = h.server.estimates().drop(before)
            assertEquals(1, asked.size, "one request for the last change only")
            val line = asked.single().body!!["ingredients"]!!.jsonArray.single().jsonObject
            assertEquals("olive-oil", line["catalogSlug"]!!.jsonPrimitive.content)
            val ready = assertIs<Estimate.Ready>(form.estimate)
            assertEquals(mapOf(0 to IngredientLineStatus.COUNTED), ready.statuses)

            h.model.edit { it.copy(title = "Vinaigrette") }
            assertEquals(
                ready,
                h.editing().estimate,
                "a change the estimate is not sent asks nothing",
            )
        }

    @Test
    fun `statuses land on the form rows they came from`() = runTest {
        val h = Harness(this)
        h.model.open(null)
        h.model.awaitEditing()
        h.model.addIngredient()
        h.model.editRow(1) { it.copy(quantity = "1", unit = "", name = "garlic clove") }

        assertEquals(
            mapOf(1 to IngredientLineStatus.COUNTED),
            assertIs<Estimate.Ready>(h.settled().estimate).statuses,
        )
    }

    @Test
    fun `typed nutrition needs no estimate, and a failed estimate says so`() = runTest {
        val h = Harness(this)
        h.server.estimateFails = true
        h.model.open(null)
        assertEquals(Estimate.Failed, h.settled().estimate)
        val asked = h.server.estimates().size

        h.model.edit { it.copy(nutritionSource = NutritionSource.MANUAL) }
        h.model.editRow(0) { it.copy(name = "salt") }
        advanceUntilIdle()

        assertEquals(Estimate.None, h.editing().estimate)
        assertEquals(asked, h.server.estimates().size)
    }

    @Test
    fun `saving an invalid form shows every problem and sends nothing`() = runTest {
        val h = Harness(this)
        h.model.open(null)
        h.model.awaitEditing()
        h.model.save()
        advanceUntilIdle()

        assertEquals(
            listOf(
                "Give the recipe a title.",
                "Give the recipe a description.",
                "Add at least one ingredient.",
                "Add at least one step.",
            ),
            h.editing().errors,
        )
        assertTrue(
            h.server.seen.none { it.method == HttpMethod.Post && it.path == "/api/v1/recipes" }
        )
        assertTrue(h.saved.value.isEmpty())
    }

    @Test
    fun `saving a new recipe creates it and hands it over`() = runTest {
        val h = Harness(this)
        h.model.open(null)
        h.model.awaitEditing()
        fill(h.model)
        h.model.save()

        assertEquals(listOf("new-id"), h.savedIds())
        val created =
            h.server.seen.single { it.method == HttpMethod.Post && it.path == "/api/v1/recipes" }
        assertEquals("Soup", created.body!!["title"]!!.jsonPrimitive.content)
    }

    @Test
    fun `saving an edit replaces the recipe`() = runTest {
        val h = Harness(this)
        h.model.open("r1")
        h.model.awaitEditing()
        h.model.save()

        assertEquals(listOf("r1"), h.savedIds())
        assertTrue(
            h.server.seen.any { it.method == HttpMethod.Put && it.path == "/api/v1/recipes/r1" }
        )
    }

    @Test
    fun `picked pictures are shrunk at once, and uploaded after the recipe is created`() = runTest {
        val h = Harness(this)
        h.model.open(null)
        h.model.awaitEditing()
        fill(h.model)
        h.model.addPictures(listOf(PickedPicture("content://one"), PickedPicture("content://bad")))
        val picked =
            h.model.state.first { !(it as RecipeFormState.Editing).shrinking }
                as RecipeFormState.Editing

        assertEquals(listOf("content://bad can't be read as a picture."), picked.pictureProblems)
        assertEquals(1, picked.pictures.slots.size)
        assertTrue(h.server.writes().isEmpty())

        h.model.save()

        assertEquals(listOf("new-id"), h.savedIds())
        assertEquals(
            listOf("POST /api/v1/recipes", "POST /api/v1/recipes/new-id/pictures"),
            h.server.writes(),
        )
        val upload = h.server.seen.single { it.path == "/api/v1/recipes/new-id/pictures" }
        assertTrue(upload.contentType!!.startsWith("multipart/form-data"), upload.contentType)
        assertTrue("name=\"file\"" in upload.raw!! && "filename=" in upload.raw, upload.raw)
        assertTrue("content://one" in upload.raw)
    }

    @Test
    fun `a picture that fails keeps the form on the saved recipe, so saving again replaces it`() =
        runTest {
            val h = Harness(this)
            h.server.pictureFails = true
            h.model.open(null)
            h.model.awaitEditing()
            fill(h.model)
            h.model.addPictures(listOf(PickedPicture("content://one")))
            h.model.state.first { (it as RecipeFormState.Editing).pictures.slots.isNotEmpty() }
            h.model.save()
            val stopped =
                h.model.state.first { (it as RecipeFormState.Editing).errors.isNotEmpty() }
                    as RecipeFormState.Editing

            assertEquals(listOf("Not a picture."), stopped.errors)
            assertEquals("new-id", stopped.recipeId)
            assertIs<PictureSlot.New>(stopped.pictures.slots.single())
            assertTrue(h.saved.value.isEmpty())

            h.server.pictureFails = false
            h.model.save()

            assertEquals(listOf("new-id"), h.savedIds())
            assertEquals(
                listOf(
                    "POST /api/v1/recipes",
                    "POST /api/v1/recipes/new-id/pictures",
                    "PUT /api/v1/recipes/new-id",
                    "POST /api/v1/recipes/new-id/pictures",
                ),
                h.server.writes(),
            )
        }

    @Test
    fun `a refused save shows the API's detail and can be tried again`() = runTest {
        val h = Harness(this)
        h.server.problem =
            """{"title":"Bad Request","status":400,"detail":"Ingredient 1 is a cycle."}"""
        h.model.open(null)
        h.model.awaitEditing()
        fill(h.model)
        h.model.save()
        val refused =
            h.model.state.first { (it as RecipeFormState.Editing).errors.isNotEmpty() }
                as RecipeFormState.Editing

        assertEquals(listOf("Ingredient 1 is a cycle."), refused.errors)
        assertEquals(false, refused.saving)
        assertTrue(h.saved.value.isEmpty())
    }

    @Test
    fun `a new ingredient asks for its four values, then is saved, searchable, and linked`() =
        runTest {
            val h = Harness(this)
            h.model.open(null)
            h.model.awaitEditing()
            h.model.typeName(0, " dragon fruit ")
            h.model.startNewIngredient(0)
            assertEquals(
                RowIngredient(0, NewIngredientDraft("dragon fruit", basisForUnit(""))),
                h.editing().adding,
            )

            h.model.editNewIngredient { it.copy(calories = "60", proteinG = "1") }
            h.model.saveNewIngredient()
            assertEquals(
                "Fill in all four values. Use 0 for none.",
                h.editing().adding?.draft?.error,
            )

            h.model.editNewIngredient { it.copy(carbsG = "13", fatG = "0") }
            h.model.saveNewIngredient()

            val form =
                h.model.state.first { (it as RecipeFormState.Editing).adding == null }
                    as RecipeFormState.Editing
            assertNull(form.adding)
            assertTrue(form.catalog.any { it.slug == "dragon-fruit-x1" })
            assertEquals(RowLink.Entry("dragon-fruit-x1"), form.draft.ingredients[0].link)
            val sent =
                h.server.seen.single {
                    it.method == HttpMethod.Post && it.path == "/api/v1/ingredients"
                }
            assertEquals("dragon fruit", sent.body!!["name"]!!.jsonPrimitive.content)
        }

    @Test
    fun `the new ingredient moves with its row, and goes when its row is removed`() = runTest {
        val h = Harness(this)
        h.model.open(null)
        h.model.awaitEditing()
        h.model.addIngredient()
        h.model.addIngredient()
        h.model.typeName(1, "dragon fruit")
        h.model.startNewIngredient(1)

        h.model.moveIngredient(1, 0)
        assertEquals(0, h.editing().adding?.row)
        assertEquals("dragon fruit", h.editing().draft.ingredients[0].name)

        h.model.moveIngredient(1, 0)
        assertEquals(1, h.editing().adding?.row)

        h.model.removeIngredient(0)
        assertEquals(0, h.editing().adding?.row)

        h.model.removeIngredient(0)
        assertNull(h.editing().adding)
    }

    @Test
    fun `a recipe saved without options sends an empty list, so an old option is removed`() =
        runTest {
            val h = Harness(this)
            h.model.open(null)
            h.model.awaitEditing()
            fill(h.model)
            h.model.save()
            h.savedIds()

            val sent =
                h.server.seen.single {
                    it.method == HttpMethod.Post && it.path == "/api/v1/recipes"
                }
            assertEquals(0, sent.body!!["optionGroups"]!!.jsonArray.size)
        }

    @Test
    fun `an edit keeps the ids of the options it keeps, and a new one has none`() = runTest {
        val h = Harness(this)
        h.server.groups = VERSIONS
        h.model.open("r1")
        val form = h.model.awaitEditing()
        assertEquals(OptionStyle.VERSIONS, form.draft.options.style)

        h.model.addVersion()
        h.model.editOption(RowSet.Version(1)) {
            it.copy(
                name = "Plain",
                ingredients = listOf(IngredientRow("1", "", "salt")),
            )
        }
        h.model.save()
        h.savedIds()

        val put =
            h.server.seen.single { it.method == HttpMethod.Put && it.path == "/api/v1/recipes/r1" }
        val group = put.body!!["optionGroups"]!!.jsonArray.single().jsonObject
        assertEquals("VERSION", group["kind"]!!.jsonPrimitive.content)
        assertTrue("name" !in group, "versions have no group name")
        val versions = group["options"]!!.jsonArray.map { it.jsonObject }
        assertEquals("v-chicken", versions[0]["id"]!!.jsonPrimitive.content)
        assertEquals("Plain", versions[1]["name"]!!.jsonPrimitive.content)
        assertTrue("id" !in versions[1])
    }

    @Test
    fun `a version's rows are estimated on their own, and their statuses land on them`() = runTest {
        val h = Harness(this)
        h.model.open(null)
        h.model.awaitEditing()
        h.model.chooseStyle(OptionStyle.VERSIONS)
        val at = RowSet.Version(0)

        h.model.editOption(at) { it.copy(name = "Garlicky") }
        h.model.addIngredient(at)
        h.model.editRow(1, at) { it.copy(quantity = "1", unit = "", name = "garlic clove") }
        val form = h.allSettled()

        val ready = assertIs<Estimate.Ready>(form.estimateOf(at))
        assertEquals(mapOf(1 to IngredientLineStatus.COUNTED), ready.statuses)
        assertEquals(
            emptyMap(),
            assertIs<Estimate.Ready>(form.estimate).statuses,
            "the recipe's own rows are still empty",
        )

        h.model.removeOption(at)
        assertEquals(listOf(RowSet.Recipe), h.editing().estimates.keys.toList())
    }

    @Test
    fun `an option's new ingredient is saved and linked on the option's own row`() = runTest {
        val h = Harness(this)
        h.model.open(null)
        h.model.awaitEditing()
        h.model.chooseStyle(OptionStyle.BUILD)
        val at = RowSet.Option(0, 0)

        h.model.typeName(0, "dragon fruit", at)
        h.model.startNewIngredient(0, at)
        assertEquals(at, h.editing().adding?.set)
        h.model.editNewIngredient {
            it.copy(calories = "60", proteinG = "1", carbsG = "13", fatG = "0")
        }
        h.model.saveNewIngredient()

        val form =
            h.model.state.first { (it as RecipeFormState.Editing).adding == null }
                as RecipeFormState.Editing
        val row = form.draft.options.groups[0].options[0].ingredients[0]
        assertEquals(RowLink.Entry("dragon-fruit-x1"), row.link)
        assertEquals(
            RowLink.Unlinked,
            form.draft.ingredients[0].link,
            "the recipe's own row is not",
        )
    }

    @Test
    fun `removing or switching away from an option closes the new ingredient open on it`() =
        runTest {
            val h = Harness(this)
            h.model.open(null)
            h.model.awaitEditing()
            h.model.chooseStyle(OptionStyle.VERSIONS)
            h.model.typeName(0, "dragon fruit", RowSet.Version(0))
            h.model.startNewIngredient(0, RowSet.Version(0))
            assertEquals(RowSet.Version(0), h.editing().adding?.set)

            h.model.chooseStyle(OptionStyle.NONE)
            assertNull(h.editing().adding)
            assertEquals(OptionStyle.NONE, h.editing().draft.options.style)
            assertEquals(1, h.editing().draft.options.versions.size, "what was typed waits")

            h.model.addIngredient()
            h.model.typeName(1, "dragon fruit")
            h.model.startNewIngredient(1)
            h.model.chooseStyle(OptionStyle.BUILD)
            assertEquals(RowSet.Recipe, h.editing().adding?.set, "the recipe's own stays open")
        }

    @Test
    fun `groups and their options are added, changed, and removed`() = runTest {
        val h = Harness(this)
        h.model.open(null)
        h.model.awaitEditing()
        h.model.chooseStyle(OptionStyle.BUILD)

        h.model.editGroup(0) { it.copy(name = "Toppings", rule = GroupRule.PICK_ANY) }
        h.model.addOption(0)
        h.model.addGroup()
        h.model.addOption(1)
        h.model.removeOption(RowSet.Option(1, 0))
        h.model.removeGroup(0)

        val groups = h.editing().draft.options.groups
        assertEquals(1, groups.size)
        assertEquals("", groups.single().name)
        assertEquals(1, groups.single().options.size)
    }

    @Test
    fun `deleting a step row renumbers the steps the options come after`() = runTest {
        val h = Harness(this)
        h.server.groups = VERSIONS
        h.model.open("r1")
        h.model.awaitEditing()
        h.model.edit { it.copy(steps = listOf("Chop.", "Simmer.", "Serve.")) }
        h.model.editOption(RowSet.Version(0)) {
            it.copy(
                steps =
                    listOf(
                        OptionStepRow("0", "Before."),
                        OptionStepRow("1", "After Chop."),
                        OptionStepRow("2", "After Simmer."),
                        OptionStepRow("3", "After Serve."),
                    )
            )
        }

        h.model.removeStep(1)

        val after = h.editing().draft.options.versions.single().steps.map { it.afterStep }
        assertEquals(listOf("0", "1", "1", "2"), after)
        assertEquals(listOf("Chop.", "Serve."), h.editing().draft.steps)
    }

    @Test
    fun `closing drops the form`() = runTest {
        val h = Harness(this)
        h.model.open(null)
        h.model.awaitEditing()
        h.model.close()
        advanceUntilIdle()

        assertEquals(RecipeFormState.Closed, h.model.state.value)
    }
}

private fun fill(model: RecipeFormModel) {
    model.edit { it.copy(title = "Soup", description = "Warm.", steps = listOf("Simmer.")) }
    model.editRow(0) { it.copy(quantity = "1", unit = "l", name = "stock") }
}
