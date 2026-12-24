package io.github.noahhhx.mimos.recipes

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val focaccia = RecipeId("focaccia")
private val sandwich = RecipeId("sandwich")

class CookBookTest {
    @Test
    fun `ticks toggle on and off and are kept per recipe`() {
        val book = CookBook()
        book.visit(focaccia, "Focaccia")

        book.toggleIngredient(focaccia, "1")
        book.toggleIngredient(focaccia, "3")
        book.toggleIngredient(focaccia, "1")
        book.toggleStep(focaccia, "0")
        book.toggleStep(sandwich, "2")

        assertEquals(CookState("Focaccia", setOf("3"), setOf("0")), book.read(focaccia))
        assertEquals(setOf("2"), book.read(sandwich).steps)
    }

    @Test
    fun `ticks stay when the picks change, since an option's lines have keys of their own`() {
        val book = CookBook()
        book.toggleIngredient(focaccia, "0")
        book.toggleIngredient(focaccia, "pep:0")
        book.toggleStep(focaccia, "pep:0")

        book.choose(focaccia, listOf("pep"))
        book.choose(focaccia, emptyList())
        book.choose(focaccia, listOf("mush"))

        val read = book.read(focaccia)
        assertEquals(listOf("mush"), read.options)
        assertEquals(setOf("0", "pep:0"), read.ingredients)
        assertEquals(setOf("pep:0"), read.steps)
    }

    @Test
    fun `visiting names a recipe and keeps its ticks`() {
        val book = CookBook()
        book.toggleStep(focaccia, "1")

        book.visit(focaccia, "Focaccia")

        assertEquals("Focaccia", book.title(focaccia))
        assertEquals(setOf("1"), book.read(focaccia).steps)
        assertNull(book.title(sandwich))
    }

    @Test
    fun `clearing forgets every recipe, and forgetting forgets one`() {
        val book = CookBook()
        book.visit(focaccia, "Focaccia")
        book.visit(sandwich, "Sandwich")

        book.forget(focaccia)
        assertNull(book.title(focaccia))
        assertEquals("Sandwich", book.title(sandwich))

        book.clear()
        assertNull(book.title(sandwich))
        assertEquals(CookState(), book.read(sandwich))
    }
}
