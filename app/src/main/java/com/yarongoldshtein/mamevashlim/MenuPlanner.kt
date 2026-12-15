package com.yarongoldshtein.mamevashlim

import kotlinx.serialization.Serializable
import kotlin.random.Random

/** One dish in a menu. A locked dish (locked by hand or picked by hand) is never redrawn. */
@Serializable
data class MenuItem(
    val slot: Slot,
    val dishId: String,
    val offSeason: Boolean = false,
    val locked: Boolean = false,
)

/** How many dishes of each kind an occasion gets. Meals use the first five, baking the last two. */
@Serializable
data class Quantities(
    val mains: Int = 1,
    val sides: Int = 2,
    val salads: Int = 2,
    val kids: Int = 0,
    /** Number of soups when [autoSoup] is off. */
    val soups: Int = 0,
    /** One soup when it's cold or rainy, none otherwise. */
    val autoSoup: Boolean = true,
    val cakes: Int = 1,
    val treats: Int = 1,
)

@Serializable
data class MealMenu(
    val items: List<MenuItem> = emptyList(),
    /** Slots no dish could fill (too few suitable recipes). */
    val missing: List<Slot> = emptyList(),
)

val BAKING_SLOTS = setOf(Slot.CAKE, Slot.TREAT)

/** The slots an occasion asks for, in display order. */
fun slotsFor(meal: Meal, q: Quantities, soups: Int): List<Slot> = buildList {
    if (meal.isBaking) {
        repeat(q.cakes) { add(Slot.CAKE) }
        repeat(q.treats) { add(Slot.TREAT) }
    } else {
        repeat(q.mains) { add(Slot.MAIN) }
        repeat(q.kids) { add(Slot.KIDS) }
        repeat(soups) { add(Slot.SOUP) }
        repeat(q.sides) { add(Slot.SIDE) }
        repeat(q.salads) { add(Slot.SALAD) }
    }
}

/** "ארוחה של דגים", "ארוחה בשרית"… for the reason a dish can't be chosen. */
private fun mealTypeName(type: MainType): String = when (type) {
    MainType.FISH -> "של דגים"
    MainType.MEAT -> "בשרית"
    MainType.DAIRY -> "חלבית"
    MainType.VEGETARIAN -> "צמחונית"
    MainType.ANY -> ""
}

/** A dish offered in "choose a dish", and why it can't be chosen (null = it can). */
data class Choice(val dish: Dish, val blockedBy: String?)

/**
 * Draws menus. Rules, in order of importance:
 * 1. A dish fills only slots and occasions it's tagged for, and never twice in one occasion.
 * 2. Meat never meets dairy, and fish never meets meat, anywhere in the occasion.
 * 3. With a diet filter (e.g. "ללא גלוטן") only dishes with all those tags are drawn.
 * 4. Prefer in-season dishes, then dishes not in the other occasions, then dishes not
 *    eaten recently. A weaker choice (an off-season dish is flagged) beats a gap.
 * Locked dishes stay as they are and count toward their slot.
 */
class MenuPlanner(private val random: Random = Random.Default) {

    fun plan(
        dishes: List<Dish>,
        meal: Meal,
        slots: List<Slot>,
        climate: Climate?,
        recent: Set<String> = emptySet(),
        avoid: Set<String> = emptySet(),
        diet: Set<String> = emptySet(),
        mainType: MainType = MainType.ANY,
        keep: List<MenuItem> = emptyList(),
    ): MealMenu {
        val chosen = keep.toMutableList()
        val toFill = slots.toMutableList()
        keep.forEach { toFill.remove(it.slot) }
        val missing = mutableListOf<Slot>()
        for (slot in toFill) {
            val pick = pick(slot, dishes, meal, chosen, climate, recent, avoid, diet, mainType)
            if (pick == null) missing += slot else chosen += pick
        }
        return MealMenu(chosen.sortedBy { it.slot.ordinal }, missing)
    }

    /** Redraws every unlocked dish of one occasion. */
    fun redraw(
        dishes: List<Dish>,
        menu: MealMenu,
        meal: Meal,
        slots: List<Slot>,
        climate: Climate?,
        recent: Set<String> = emptySet(),
        avoid: Set<String> = emptySet(),
        diet: Set<String> = emptySet(),
        mainType: MainType = MainType.ANY,
    ): MealMenu = plan(dishes, meal, slots, climate, recent, avoid, diet, mainType, keep = menu.items.filter { it.locked })

    /** Swaps one unlocked dish for another that fits the same slot and the rest of the occasion. */
    fun replace(
        dishes: List<Dish>,
        menu: MealMenu,
        meal: Meal,
        index: Int,
        climate: Climate?,
        recent: Set<String> = emptySet(),
        avoid: Set<String> = emptySet(),
        diet: Set<String> = emptySet(),
        mainType: MainType = MainType.ANY,
    ): MealMenu {
        val current = menu.items.getOrNull(index) ?: return menu
        if (current.locked) return menu
        val others = menu.items.filterIndexed { i, _ -> i != index }
        val pick = pick(current.slot, dishes, meal, others, climate, recent, avoid, diet, mainType, exclude = current.dishId)
            ?: return menu // nothing else fits; keep the current dish
        return menu.copy(items = menu.items.toMutableList().also { it[index] = pick })
    }

    /** Locks or unlocks one dish. */
    fun setLocked(menu: MealMenu, index: Int, locked: Boolean): MealMenu {
        val item = menu.items.getOrNull(index) ?: return menu
        return menu.copy(items = menu.items.toMutableList().also { it[index] = item.copy(locked = locked) })
    }

    /** What "choose a dish" offers for [index]: every dish that fits the slot and occasion. */
    fun choices(
        dishes: List<Dish>,
        menu: MealMenu,
        meal: Meal,
        index: Int,
        mainType: MainType = MainType.ANY,
    ): List<Choice> {
        val current = menu.items.getOrNull(index) ?: return emptyList()
        val byId = dishes.associateBy { it.id }
        val lockedOthers = menu.items.filterIndexed { i, it -> i != index && it.locked }.mapNotNull { byId[it.dishId] }
        val usedElsewhere = menu.items.filterIndexed { i, _ -> i != index }.map { it.dishId }.toSet()
        return dishes.filter { it.fits(current.slot) && it.fits(meal) && it.fitsMainType(current.slot, mainType) }.map { d ->
            val clash = lockedOthers.firstOrNull { !compatible(it, d) }
            Choice(
                dish = d,
                blockedBy = when {
                    !d.fitsMealType(mainType) -> "לא מתאים לארוחה ${mealTypeName(mainType)}"
                    clash != null -> "לא מתאים ל${clash.title} (${clash.kashrut.label})"
                    d.id in usedElsewhere && menu.items.firstOrNull { it.dishId == d.id }?.locked == true -> "כבר נעול בתפריט"
                    else -> null
                },
            )
        }.sortedWith(compareBy({ it.blockedBy != null }, { it.dish.title }))
    }

    /**
     * Puts a hand-picked dish in [index] and locks it. Unlocked dishes that clash with it
     * (meat/dairy, fish/meat) or duplicate it are redrawn.
     */
    fun choose(
        dishes: List<Dish>,
        menu: MealMenu,
        meal: Meal,
        index: Int,
        dishId: String,
        climate: Climate?,
        recent: Set<String> = emptySet(),
        avoid: Set<String> = emptySet(),
        diet: Set<String> = emptySet(),
        mainType: MainType = MainType.ANY,
    ): MealMenu {
        val current = menu.items.getOrNull(index) ?: return menu
        val byId = dishes.associateBy { it.id }
        val picked = byId[dishId] ?: return menu
        val items = menu.items.toMutableList()
        items[index] = current.copy(dishId = dishId, locked = true, offSeason = !picked.inSeason(climate))
        // Keep the locked dishes and the unlocked ones that still fit; redraw the rest.
        val keep = items.filter { item ->
            item.locked || (item.dishId != dishId && byId[item.dishId]?.let { compatible(it, picked) } == true)
        }
        val slots = menu.items.map { it.slot } + menu.missing
        return plan(dishes, meal, slots, climate, recent, avoid, diet, mainType, keep = keep)
    }

    private fun pick(
        slot: Slot,
        dishes: List<Dish>,
        meal: Meal,
        chosen: List<MenuItem>,
        climate: Climate?,
        recent: Set<String>,
        avoid: Set<String>,
        diet: Set<String>,
        mainType: MainType,
        exclude: String? = null,
    ): MenuItem? {
        val byId = dishes.associateBy { it.id }
        val picked = chosen.mapNotNull { byId[it.dishId] }
        val taken = chosen.map { it.dishId }.toSet()
        val candidates = dishes.filter { d ->
            d.id !in taken && d.id != exclude && d.fits(slot) && d.fits(meal) &&
                d.customTags.containsAll(diet) && d.fitsMainType(slot, mainType) && d.fitsMealType(mainType) &&
                picked.all { compatible(it, d) }
        }
        if (candidates.isEmpty()) return null
        // Shuffle, then the first best is random within each preference tier.
        val best = candidates.shuffled(random).minBy { d ->
            (if (d.inSeason(climate)) 0 else 4) + (if (d.id in avoid) 2 else 0) + (if (d.id in recent) 1 else 0)
        }
        return MenuItem(slot, best.id, offSeason = !best.inSeason(climate))
    }
}
