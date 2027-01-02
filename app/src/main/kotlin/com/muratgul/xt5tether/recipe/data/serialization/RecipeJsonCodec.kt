package com.muratgul.xt5tether.recipe.data.serialization

import com.muratgul.xt5tether.recipe.domain.model.CameraSlot
import com.muratgul.xt5tether.recipe.domain.model.DRangePriority
import com.muratgul.xt5tether.recipe.domain.model.DynamicRange
import com.muratgul.xt5tether.recipe.domain.model.EffectStrength
import com.muratgul.xt5tether.recipe.domain.model.FilmSimulation
import com.muratgul.xt5tether.recipe.domain.model.GrainRoughness
import com.muratgul.xt5tether.recipe.domain.model.GrainSize
import com.muratgul.xt5tether.recipe.domain.model.Recipe
import com.muratgul.xt5tether.recipe.domain.model.RecipeCategory
import com.muratgul.xt5tether.recipe.domain.model.RecipeFolder
import com.muratgul.xt5tether.recipe.domain.model.SlotAssignment
import com.muratgul.xt5tether.recipe.domain.model.WhiteBalanceMode
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Pure org.json codec 100% compatible with Fujifilm-Recipe-Studio-App JSON format.
 * Zero extra serialization plugin dependencies and R8-safe.
 */
object RecipeJsonCodec {

    fun encodeRecipe(recipe: Recipe): Result<String> = runCatching {
        recipeToJson(recipe).toString(2)
    }

    fun decodeRecipe(rawJson: String): Result<Recipe> = runCatching {
        recipeFromJson(JSONObject(rawJson.trim()))
    }

    fun encodeRecipeList(recipes: List<Recipe>): Result<String> = runCatching {
        JSONArray().apply { recipes.forEach { put(recipeToJson(it)) } }.toString(2)
    }

    fun decodeRecipeList(rawJson: String): Result<List<Recipe>> = runCatching {
        val trimmed = rawJson.trim()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            List(arr.length()) { i -> recipeFromJson(arr.getJSONObject(i)) }
        } else {
            listOf(recipeFromJson(JSONObject(trimmed)))
        }
    }

    fun encodeFolderList(folders: List<RecipeFolder>): Result<String> = runCatching {
        JSONArray().apply {
            folders.forEach { folder ->
                put(
                    JSONObject().apply {
                        put("id", folder.id)
                        put("name", folder.name)
                        put("description", folder.description)
                        put("createdAt", folder.createdAt)
                        put("updatedAt", folder.updatedAt)
                        val slotsObj = JSONObject()
                        folder.slots.forEach { (slot, recipe) ->
                            slotsObj.put(slot.name, recipeToJson(recipe))
                        }
                        put("slots", slotsObj)
                    }
                )
            }
        }.toString(2)
    }

    fun decodeFolderList(rawJson: String): Result<List<RecipeFolder>> = runCatching {
        val arr = JSONArray(rawJson.trim())
        List(arr.length()) { i ->
            val obj = arr.getJSONObject(i)
            val slotsMap = linkedMapOf<CameraSlot, Recipe>()
            val slotsObj = obj.optJSONObject("slots")
            if (slotsObj != null) {
                val keys = slotsObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val slot = runCatching { CameraSlot.valueOf(key) }.getOrNull() ?: continue
                    val recObj = slotsObj.optJSONObject(key) ?: continue
                    slotsMap[slot] = recipeFromJson(recObj)
                }
            }
            RecipeFolder(
                id = obj.optString("id").ifBlank { UUID.randomUUID().toString() },
                name = obj.optString("name", "Klasör"),
                description = obj.optString("description", ""),
                slots = slotsMap,
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis())
            )
        }
    }

    fun encodeSlotAssignments(slots: Map<CameraSlot, SlotAssignment>): Result<String> = runCatching {
        JSONArray().apply {
            slots.values.forEach { item ->
                put(
                    JSONObject().apply {
                        put("slot", item.slot.name)
                        put("recipe", recipeToJson(item.recipe))
                        put("lastSyncedAt", item.lastSyncedAt)
                        put("isModifiedLocally", item.isModifiedLocally)
                    }
                )
            }
        }.toString(2)
    }

    fun decodeSlotAssignments(rawJson: String): Result<Map<CameraSlot, SlotAssignment>> = runCatching {
        val arr = JSONArray(rawJson.trim())
        val map = linkedMapOf<CameraSlot, SlotAssignment>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val slot = runCatching { CameraSlot.valueOf(obj.getString("slot")) }.getOrNull() ?: continue
            val rec = recipeFromJson(obj.getJSONObject("recipe"))
            map[slot] = SlotAssignment(
                slot = slot,
                recipe = rec,
                lastSyncedAt = obj.optLong("lastSyncedAt", System.currentTimeMillis()),
                isModifiedLocally = obj.optBoolean("isModifiedLocally", false)
            )
        }
        map
    }

    private fun recipeToJson(r: Recipe): JSONObject = JSONObject().apply {
        put("id", r.id)
        put("name", r.name)
        put("author", r.author)
        put("description", r.description)
        put("category", r.category.name)
        put("tags", JSONArray(r.tags))
        put("isFavorite", r.isFavorite)
        put("isBuiltIn", r.isBuiltIn)
        put("createdAt", r.createdAt)
        put("updatedAt", r.updatedAt)
        put("filmSimulation", r.filmSimulation.name)
        put("monochromaticColorWC", r.monochromaticColorWC)
        put("monochromaticColorMG", r.monochromaticColorMG)
        put("grainRoughness", r.grainRoughness.name)
        put("grainSize", r.grainSize.name)
        put("colorChromeEffect", r.colorChromeEffect.name)
        put("colorChromeFxBlue", r.colorChromeFxBlue.name)
        put("smoothSkinEffect", r.smoothSkinEffect.name)
        put("whiteBalanceMode", r.whiteBalanceMode.name)
        put("whiteBalanceKelvin", r.whiteBalanceKelvin)
        put("wbShiftRed", r.wbShiftRed)
        put("wbShiftBlue", r.wbShiftBlue)
        put("dynamicRange", r.dynamicRange.name)
        put("dRangePriority", r.dRangePriority.name)
        put("highlightTone", r.highlightTone.toDouble())
        put("shadowTone", r.shadowTone.toDouble())
        put("color", r.color)
        put("sharpness", r.sharpness)
        put("highIsoNr", r.highIsoNr)
        put("clarity", r.clarity)
        put("isoNote", r.isoNote)
        put("exposureCompNote", r.exposureCompNote)
    }

    private fun recipeFromJson(o: JSONObject): Recipe {
        val tagsArr = o.optJSONArray("tags")
        val tags = if (tagsArr != null) {
            List(tagsArr.length()) { idx -> tagsArr.optString(idx) }.filter { it.isNotBlank() }
        } else emptyList()

        return Recipe(
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
            name = o.optString("name", "İsimsiz Tarif"),
            author = o.optString("author", "Kullanıcı"),
            description = o.optString("description", ""),
            category = enumOrDefault(o.optString("category"), RecipeCategory.DAILY),
            tags = tags,
            isFavorite = o.optBoolean("isFavorite", false),
            isBuiltIn = o.optBoolean("isBuiltIn", false),
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis()),
            filmSimulation = enumOrDefault(o.optString("filmSimulation"), FilmSimulation.CLASSIC_CHROME),
            monochromaticColorWC = o.optInt("monochromaticColorWC", 0).coerceIn(-18, 18),
            monochromaticColorMG = o.optInt("monochromaticColorMG", 0).coerceIn(-18, 18),
            grainRoughness = enumOrDefault(o.optString("grainRoughness"), GrainRoughness.OFF),
            grainSize = enumOrDefault(o.optString("grainSize"), GrainSize.SMALL),
            colorChromeEffect = enumOrDefault(o.optString("colorChromeEffect"), EffectStrength.OFF),
            colorChromeFxBlue = enumOrDefault(o.optString("colorChromeFxBlue"), EffectStrength.OFF),
            smoothSkinEffect = enumOrDefault(o.optString("smoothSkinEffect"), EffectStrength.OFF),
            whiteBalanceMode = enumOrDefault(o.optString("whiteBalanceMode"), WhiteBalanceMode.AUTO),
            whiteBalanceKelvin = o.optInt("whiteBalanceKelvin", 5500).coerceIn(2500, 10000),
            wbShiftRed = o.optInt("wbShiftRed", 0).coerceIn(-9, 9),
            wbShiftBlue = o.optInt("wbShiftBlue", 0).coerceIn(-9, 9),
            dynamicRange = enumOrDefault(o.optString("dynamicRange"), DynamicRange.AUTO),
            dRangePriority = enumOrDefault(o.optString("dRangePriority"), DRangePriority.OFF),
            highlightTone = o.optDouble("highlightTone", 0.0).toFloat().coerceIn(-2.0f, 4.0f),
            shadowTone = o.optDouble("shadowTone", 0.0).toFloat().coerceIn(-2.0f, 4.0f),
            color = o.optInt("color", 0).coerceIn(-4, 4),
            sharpness = o.optInt("sharpness", 0).coerceIn(-4, 4),
            highIsoNr = o.optInt("highIsoNr", 0).coerceIn(-4, 4),
            clarity = o.optInt("clarity", 0).coerceIn(-5, 5),
            isoNote = o.optString("isoNote", "Auto (Max 6400)"),
            exposureCompNote = o.optString("exposureCompNote", "0 ile +2/3")
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String, default: T): T =
        runCatching { enumValueOf<T>(name) }.getOrDefault(default)
}
