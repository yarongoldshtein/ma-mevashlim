package com.yarongoldshtein.mamevashlim

import kotlinx.serialization.Serializable
import kotlin.random.Random

@Serializable
data class MenuItem(val slot: Slot, val dishId: String, val offSeason: Boolean = false)

/** Soup and a kids' dish belong to meals; cake and a kids' treat to the baking section. */
@Serializable
data class MealOptions(
    val soup: Boolean,
    val cake: Boolean,
    val kids: Boolean,
    val treat: Boolean = false,
    /** The user switched soup on or off themselves; the forecast no longer changes it. */
    val soupTouched: Boolean = false,
)

@Serializable
data class Courses(val mains: Int = 1, val sides: Int = 2, val salads: Int = 2)

@Serializable
data class MealMenu(
    val items: List<MenuItem> = emptyList(),
    /** Slots no dish could fill (too few recipes with that tag). */
    val missing: List<Slot> = emptyList(),
    val options: MealOptions = MealOptions(soup = false, cake = false, kids = false),
)

/**
 * Draws meals. Rules, in order of importance:
 * 1. A dish fills only slots and meals it's tagged for, and never twice in one meal.
 * 2. Meat never meets dairy, and fish never meets meat, anywhere in the meal.
 * 3. Prefer in-season dishes, then dishes not in the other meal, then dishes not
 *    eaten in the last two weeks. If nothing better exists, a weaker choice is used
 *    (an off-season dish is flagged) rather than leaving a gap.
 */
val BAKING_SLOTS = setOf(Slot.CAKE, Slot.TREAT)

class MenuPlanner(private val random: Random = Random.Default) {

    fun plan(
        dishes: List<Dish>,
        meal: Meal,
        courses: Courses,
        options: MealOptions,
        climate: Climate?,
        recent: Set<String> = emptySet(),
        avoid: Set<String> = emptySet(),
    ): MealMenu {
        val slots = buildList {
            if (meal.isBaking) {
                // Cake is not part of the meals: it only ever comes from the baking section.
                if (options.cake) add(Slot.CAKE)
                if (options.treat) add(Slot.TREAT)
            } else {
                repeat(courses.mains) { add(Slot.MAIN) }
                if (options.kids) add(Slot.KIDS)
                if (options.soup) add(Slot.SOUP)
                repeat(courses.sides) { add(Slot.SIDE) }
                repeat(courses.salads) { add(Slot.SALAD) }
            }
        }
        val chosen = mutableListOf<MenuItem>()
        val missing = mutableListOf<Slot>()
        for (slot in slots) {
            val pick = pick(slot, dishes, meal, chosen, climate, recent, avoid)
            if (pick == null) missing += slot else chosen += pick
        }
        return MealMenu(chosen, missing, options)
    }

    /** Swaps one dish for another that fits the same slot and the rest of the meal. */
    fun replace(
        dishes: List<Dish>,
        menu: MealMenu,
        meal: Meal,
        index: Int,
        climate: Climate?,
        recent: Set<String> = emptySet(),
        avoid: Set<String> = emptySet(),
    ): MealMenu {
        val current = menu.items.getOrNull(index) ?: return menu
        val others = menu.items.filterIndexed { i, _ -> i != index }
        val pick = pick(current.slot, dishes, meal, others, climate, recent, avoid, exclude = current.dishId)
            ?: return menu // nothing else fits; keep the current dish
        return menu.copy(items = menu.items.toMutableList().also { it[index] = pick })
    }

    /** Adds one dish for [slot], e.g. when the soup switch is turned on. */
    fun addSlot(
        dishes: List<Dish>,
        menu: MealMenu,
        meal: Meal,
        slot: Slot,
        climate: Climate?,
        recent: Set<String> = emptySet(),
        avoid: Set<String> = emptySet(),
    ): MealMenu {
        val allowed = if (meal.isBaking) slot in BAKING_SLOTS else slot !in BAKING_SLOTS
        if (!allowed) return menu
        val pick = pick(slot, dishes, meal, menu.items, climate, recent, avoid)
            ?: return menu.copy(missing = (menu.missing + slot).distinct())
        return menu.copy(items = menu.items + pick, missing = menu.missing - slot)
    }

    /** Removes every dish in [slot], e.g. when the soup switch is turned off. */
    fun removeSlot(menu: MealMenu, slot: Slot): MealMenu =
        menu.copy(items = menu.items.filter { it.slot != slot }, missing = menu.missing - slot)

    private fun pick(
        slot: Slot,
        dishes: List<Dish>,
        meal: Meal,
        chosen: List<MenuItem>,
        climate: Climate?,
        recent: Set<String>,
        avoid: Set<String>,
        exclude: String? = null,
    ): MenuItem? {
        val byId = dishes.associateBy { it.id }
        val picked = chosen.mapNotNull { byId[it.dishId] }
        val taken = chosen.map { it.dishId }.toSet()
        val candidates = dishes.filter { d ->
            d.id !in taken && d.id != exclude && d.fits(slot) && d.fits(meal) &&
                picked.all { compatible(it, d) }
        }
        if (candidates.isEmpty()) return null
        // Shuffle, then a stable sort keeps the order random within each preference tier.
        val best = candidates.shuffled(random).minBy { d ->
            (if (d.inSeason(climate)) 0 else 4) + (if (d.id in avoid) 2 else 0) + (if (d.id in recent) 1 else 0)
        }
        return MenuItem(slot, best.id, offSeason = !best.inSeason(climate))
    }
}
