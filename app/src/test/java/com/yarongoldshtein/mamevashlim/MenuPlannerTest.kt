package com.yarongoldshtein.mamevashlim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MenuPlannerTest {

    private fun dish(id: String, vararg tags: Tag, kashrut: Kashrut = Kashrut.PARVE, custom: List<String> = emptyList()) =
        Dish(id = id, title = id, tags = tags.toSet(), kashrut = kashrut, customTags = custom)

    private val meal = Meal.FRIDAY_DINNER
    private fun ids(menu: MealMenu) = menu.items.map { it.dishId }
    private fun picked(menu: MealMenu, dishes: List<Dish>) = menu.items.map { i -> dishes.first { it.id == i.dishId } }

    @Test
    fun quantitiesBecomeSlots() {
        val q = Quantities(mains = 1, sides = 2, salads = 1, kids = 1, cakes = 2, treats = 1)
        assertEquals(
            listOf(Slot.MAIN, Slot.KIDS, Slot.SOUP, Slot.SIDE, Slot.SIDE, Slot.SALAD),
            slotsFor(Meal.FRIDAY_DINNER, q, soups = 1),
        )
        assertEquals(listOf(Slot.CAKE, Slot.CAKE, Slot.TREAT), slotsFor(Meal.BAKING, q, soups = 1))
    }

    @Test
    fun fillsEverySlotWithoutRepeats() {
        val dishes = (1..3).map { dish("main$it", Tag.MAIN) } + (1..4).map { dish("side$it", Tag.SIDE) }
        val menu = MenuPlanner(Random(1)).plan(dishes, meal, listOf(Slot.MAIN, Slot.SIDE, Slot.SIDE), null)
        assertEquals(listOf(Slot.MAIN, Slot.SIDE, Slot.SIDE), menu.items.map { it.slot })
        assertEquals(3, ids(menu).toSet().size)
        assertTrue(menu.missing.isEmpty())
    }

    @Test
    fun meatAndDairyAndFishAndMeatNeverMeet() {
        val dishes = listOf(
            dish("chicken", Tag.MAIN, kashrut = Kashrut.MEAT),
            dish("lasagna", Tag.MAIN, kashrut = Kashrut.DAIRY),
            dish("salmon", Tag.MAIN, Tag.FISH),
            dish("chickenSoup", Tag.SOUP, kashrut = Kashrut.MEAT),
            dish("veggieSoup", Tag.SOUP),
        )
        repeat(200) { seed ->
            val menu = MenuPlanner(Random(seed)).plan(dishes, meal, listOf(Slot.MAIN, Slot.MAIN, Slot.SOUP), null)
            val p = picked(menu, dishes)
            assertFalse(p.any { it.kashrut == Kashrut.MEAT } && p.any { it.kashrut == Kashrut.DAIRY })
            assertFalse(p.any { it.isFish } && p.any { it.kashrut == Kashrut.MEAT })
        }
    }

    @Test
    fun seasonsRecentAndOtherOccasionsArePreferences() {
        val soups = listOf(dish("coldSoup", Tag.SOUP, Tag.SUMMER), dish("hotSoup", Tag.SOUP, Tag.WINTER))
        repeat(30) { seed ->
            val menu = MenuPlanner(Random(seed)).plan(soups, meal, listOf(Slot.SOUP), Climate.COLD)
            assertEquals(listOf("hotSoup"), ids(menu))
        }
        val hot = MenuPlanner().plan(listOf(soups[1]), meal, listOf(Slot.SOUP), Climate.HOT)
        assertTrue("used anyway, but flagged", hot.items.single().offSeason)

        val mains = (1..3).map { dish("main$it", Tag.MAIN) }
        repeat(30) { seed ->
            val menu = MenuPlanner(Random(seed)).plan(
                mains, Meal.SHABBAT_LUNCH, listOf(Slot.MAIN), null, recent = setOf("main1"), avoid = setOf("main2"),
            )
            assertEquals(listOf("main3"), ids(menu))
        }
    }

    @Test
    fun dietFilterKeepsOnlyTaggedDishes() {
        val dishes = listOf(
            dish("bread", Tag.SIDE),
            dish("rice", Tag.SIDE, custom = listOf("ללא גלוטן", "טבעוני")),
            dish("kugel", Tag.SIDE, custom = listOf("צמחוני")),
        )
        repeat(30) { seed ->
            val menu = MenuPlanner(Random(seed)).plan(dishes, meal, listOf(Slot.SIDE, Slot.SIDE), null, diet = setOf("ללא גלוטן"))
            assertEquals(listOf("rice"), ids(menu))
            assertEquals(listOf(Slot.SIDE), menu.missing)
        }
    }

    @Test
    fun lockedDishesSurviveRedraws() {
        val dishes = (1..6).map { dish("main$it", Tag.MAIN) }
        val planner = MenuPlanner(Random(5))
        val menu = planner.plan(dishes, meal, listOf(Slot.MAIN, Slot.MAIN), null)
        val locked = planner.setLocked(menu, 0, true)
        repeat(20) {
            val again = planner.redraw(dishes, locked, meal, listOf(Slot.MAIN, Slot.MAIN), null)
            assertTrue(again.items.contains(locked.items[0]))
            assertEquals(2, again.items.size)
        }
        assertEquals(locked, planner.replace(dishes, locked, meal, 0, null)) // a locked dish can't be swapped
        assertFalse(planner.setLocked(locked, 0, false).items[0].locked)
    }

    @Test
    fun choosingADishLocksItAndFixesClashes() {
        val dishes = listOf(
            dish("roast", Tag.MAIN, kashrut = Kashrut.MEAT),
            dish("salmon", Tag.MAIN, Tag.FISH),
            dish("chickenSoup", Tag.SOUP, kashrut = Kashrut.MEAT),
            dish("veggieSoup", Tag.SOUP),
        )
        val planner = MenuPlanner(Random(2))
        val menu = MealMenu(listOf(MenuItem(Slot.MAIN, "roast"), MenuItem(Slot.SOUP, "chickenSoup")))

        val withSalmon = planner.choose(dishes, menu, meal, 0, "salmon", null)
        assertEquals(MenuItem(Slot.MAIN, "salmon", locked = true), withSalmon.items.first { it.slot == Slot.MAIN })
        // The meat soup can't stay next to fish, so it was redrawn.
        assertEquals("veggieSoup", withSalmon.items.first { it.slot == Slot.SOUP }.dishId)
    }

    @Test
    fun choicesBlockDishesThatClashWithLockedOnes() {
        val dishes = listOf(
            dish("roast", Tag.MAIN, kashrut = Kashrut.MEAT),
            dish("chickenSoup", Tag.SOUP, kashrut = Kashrut.MEAT),
            dish("creamSoup", Tag.SOUP, kashrut = Kashrut.DAIRY),
            dish("cake", Tag.CAKE),
        )
        val menu = MealMenu(listOf(MenuItem(Slot.MAIN, "roast", locked = true), MenuItem(Slot.SOUP, "chickenSoup")))
        val choices = MenuPlanner().choices(dishes, menu, meal, 1).associate { it.dish.id to it.blockedBy }
        assertEquals(setOf("chickenSoup", "creamSoup"), choices.keys) // soups only, never the cake
        assertNull(choices["chickenSoup"])
        assertNotNull(choices["creamSoup"])
    }

    @Test
    fun bakingIgnoresMealTagsAndMealsNeverGetCake() {
        val dishes = listOf(dish("main", Tag.MAIN), dish("cake", Tag.CAKE, Tag.FRIDAY_DINNER), dish("pancake", Tag.TREAT))
        val planner = MenuPlanner()
        val baking = planner.plan(dishes, Meal.BAKING, slotsFor(Meal.BAKING, Quantities(cakes = 1, treats = 1), 0), null)
        assertEquals(listOf("cake", "pancake"), ids(baking))
        val friday = planner.plan(dishes, meal, slotsFor(meal, Quantities(1, 0, 0, cakes = 3), 0), null)
        assertEquals(listOf("main"), ids(friday))
    }

    @Test
    fun mainTypeRestrictsMainsAndTheRestFollowsKashrut() {
        val dishes = listOf(
            dish("salmon", Tag.MAIN, Tag.FISH),
            dish("roast", Tag.MAIN, kashrut = Kashrut.MEAT),
            dish("lasagna", Tag.MAIN, kashrut = Kashrut.DAIRY),
            dish("quiche", Tag.MAIN),
            dish("chickenSoup", Tag.SOUP, kashrut = Kashrut.MEAT),
            dish("veggieSoup", Tag.SOUP),
        )
        val slots = listOf(Slot.MAIN, Slot.SOUP)
        repeat(30) { seed ->
            val fish = MenuPlanner(Random(seed)).plan(dishes, meal, slots, null, mainType = MainType.FISH)
            assertEquals(listOf("salmon", "veggieSoup"), ids(fish)) // no meat soup next to fish

            val meat = MenuPlanner(Random(seed)).plan(dishes, meal, slots, null, mainType = MainType.MEAT)
            assertEquals("roast", meat.items.first { it.slot == Slot.MAIN }.dishId)

            val veg = MenuPlanner(Random(seed)).plan(dishes, meal, listOf(Slot.MAIN), null, mainType = MainType.VEGETARIAN)
            assertTrue(ids(veg).single() in setOf("lasagna", "quiche"))
        }
        val dairy = MenuPlanner().plan(dishes, meal, listOf(Slot.MAIN), null, mainType = MainType.DAIRY)
        assertEquals(listOf("lasagna"), ids(dairy))
        val any = (0 until 50).map { MenuPlanner(Random(it)).plan(dishes, meal, listOf(Slot.MAIN), null).items.single().dishId }
        assertEquals(setOf("salmon", "roast", "lasagna", "quiche"), any.toSet())

        val menu = MealMenu(listOf(MenuItem(Slot.MAIN, "salmon")))
        assertEquals(listOf("salmon"), MenuPlanner().choices(dishes, menu, meal, 0, MainType.FISH).map { it.dish.id })

        // In a fish meal, the meat soup can't be picked even though the fish main isn't locked.
        val fishMeal = MealMenu(listOf(MenuItem(Slot.MAIN, "salmon"), MenuItem(Slot.SOUP, "veggieSoup")))
        val soups = MenuPlanner().choices(dishes, fishMeal, meal, 1, MainType.FISH).associate { it.dish.id to it.blockedBy }
        assertNotNull(soups["chickenSoup"])
        assertNull(soups["veggieSoup"])
        // A meat meal never draws the dairy main, the fish, or anything dairy for the other slots either.
        val meatOnly = MenuPlanner().plan(dishes, meal, listOf(Slot.MAIN, Slot.SOUP), null, mainType = MainType.MEAT)
        assertTrue(meatOnly.items.none { i -> dishes.first { it.id == i.dishId }.let { it.isFish || it.kashrut == Kashrut.DAIRY } })
    }

    @Test
    fun missingSlotsAreReported() {
        val menu = MenuPlanner().plan(listOf(dish("main", Tag.MAIN)), meal, listOf(Slot.MAIN, Slot.SOUP, Slot.SIDE), null)
        assertEquals(listOf("main"), ids(menu))
        assertEquals(listOf(Slot.SOUP, Slot.SIDE), menu.missing)
    }
}
