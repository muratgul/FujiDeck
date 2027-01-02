package com.muratgul.xt5tether.recipe.domain.model

import java.util.UUID

/**
 * A named C1–C7 camera loadout ("Slot Seti / Klasör") containing up to 7 recipes
 * that can be applied to the Fujifilm X-T5 in one tap.
 */
data class RecipeFolder(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val slots: Map<CameraSlot, Recipe> = emptyMap(),
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val filledSlotCount: Int get() = slots.size
}
