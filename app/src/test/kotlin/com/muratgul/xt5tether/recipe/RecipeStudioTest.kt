package com.muratgul.xt5tether.recipe

import com.muratgul.xt5tether.recipe.data.importer.RecipeTextParser
import com.muratgul.xt5tether.recipe.data.library.CuratedXT5Recipes
import com.muratgul.xt5tether.recipe.domain.model.DynamicRange
import com.muratgul.xt5tether.recipe.domain.model.FilmSimulation
import com.muratgul.xt5tether.recipe.domain.model.GrainRoughness
import com.muratgul.xt5tether.recipe.domain.model.WhiteBalanceMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecipeStudioTest {
    @Test
    fun curatedLibraryHasRecipes() {
        assertTrue(CuratedXT5Recipes.all.isNotEmpty())
        assertTrue(CuratedXT5Recipes.all.all { it.name.isNotBlank() })
    }

    @Test
    fun textParserExtractsFujiXWeeklyRecipe() {
        val raw = """
            Kodak Portra 400
            Film Simulation: Classic Chrome
            Dynamic Range: DR400
            Grain Effect: Weak, Small
            White Balance: Daylight, +2 Red & -4 Blue
            Highlight: -1
            Shadow: -1.5
            Color: +2
            Sharpness: -2
            Noise Reduction: -4
            Clarity: 0
        """.trimIndent()

        val result = RecipeTextParser.parse(raw).getOrThrow()
        assertEquals("Kodak Portra 400", result.recipe.name)
        assertEquals(FilmSimulation.CLASSIC_CHROME, result.recipe.filmSimulation)
        assertEquals(DynamicRange.DR400, result.recipe.dynamicRange)
        assertEquals(GrainRoughness.WEAK, result.recipe.grainRoughness)
        assertEquals(WhiteBalanceMode.DAYLIGHT, result.recipe.whiteBalanceMode)
        assertEquals(2, result.recipe.wbShiftRed)
        assertEquals(-4, result.recipe.wbShiftBlue)
        assertEquals(-1.0f, result.recipe.highlightTone, 0.01f)
        assertEquals(-1.5f, result.recipe.shadowTone, 0.01f)
        assertEquals(2, result.recipe.color)
        assertEquals(-2, result.recipe.sharpness)
        assertEquals(-4, result.recipe.highIsoNr)
    }
}
