package com.yarongoldshtein.mamevashlim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MenuPlannerTest {

    private fun dish(id: String, vararg tags: Tag, kashrut: Kashrut = Kashrut.PARVE) =
        Dish(id = id, title = id, tags = tags.toSet(), kashrut = kashrut)

    private val noExtras = MealOptions(soup = false, cake = false, kids = false)

    private fun allMeat(menu: MealMenu, dishes: List<Dish>) = menu.items.map { i -> dishes.first { it.id == i.dishId } }

    @Test
    fun fillsEveryCourseWithoutRepeats() {
        val dishes = (1..3).map { dish("main$it", Tag.MAIN) } +
            (1..4).map { dish("side$it", Tag.SIDE) } + (1..4).map { dish("salad$it", Tag.SALAD) }
        val menu = MenuPlanner(Random(1)).plan(dishes, Meal.FRIDAY_DINNER, Courses(1, 2, 2), noExtras, null)

        assertEquals(listOf(Slot.MAIN, Slot.SIDE, Slot.SIDE, Slot.SALAD, Slot.SALAD), menu.items.map { it.slot })
        assertEquals(menu.items.size, menu.items.map { it.dishId }.toSet().size)
        assertTrue(menu.missing.isEmpty())
    }

    @Test
    fun meatAndDairyNeverMeet() {
        val dishes = listOf(
            dish("chicken", Tag.MAIN, kashrut = Kashrut.MEAT),
            dish("lasagna", Tag.MAIN, kashrut = Kashrut.DAIRY),
            dish("cheesecake", Tag.CAKE, kashrut = Kashrut.DAIRY),
            dish("chocolate", Tag.CAKE),
            dish("chickenSoup", Tag.SOUP, kashrut = Kashrut.MEAT),
            dish("veggieSoup", Tag.SOUP),
        )
        repeat(200) { seed ->
            val menu = MenuPlanner(Random(seed)).plan(
                dishes, Meal.FRIDAY_DINNER, Courses(1, 0, 0),
                MealOptions(soup = true, cake = false, kids = false), null,
            )
            val k = allMeat(menu, dishes).map { it.kashrut }.toSet()
            assertFalse("seed $seed: $k", Kashrut.MEAT in k && Kashrut.DAIRY in k)
            assertTrue(menu.missing.isEmpty())
        }
    }

    @Test
    fun fishAndMeatNeverMeet() {
        val dishes = listOf(
            dish("salmon", Tag.MAIN, Tag.FISH),
            dish("roast", Tag.MAIN, kashrut = Kashrut.MEAT),
            dish("schnitzel", Tag.MAIN, Tag.KIDS, kashrut = Kashrut.MEAT),
            dish("ptitim", Tag.SIDE, Tag.KIDS),
            dish("chickenSoup", Tag.SOUP, kashrut = Kashrut.MEAT),
            dish("veggieSoup", Tag.SOUP),
        )
        repeat(200) { seed ->
            val menu = MenuPlanner(Random(seed)).plan(
                dishes, Meal.FRIDAY_DINNER, Courses(2, 0, 0),
                MealOptions(soup = true, cake = false, kids = true), null,
            )
            val picked = allMeat(menu, dishes)
            assertFalse("seed $seed: ${picked.map { it.id }}", picked.any { it.isFish } && picked.any { it.kashrut == Kashrut.MEAT })
        }
    }

    @Test
    fun coldWeatherSkipsSummerDishesWhenPossible() {
        val dishes = listOf(dish("coldSoup", Tag.SOUP, Tag.SUMMER), dish("hotSoup", Tag.SOUP, Tag.WINTER))
        repeat(50) { seed ->
            val menu = MenuPlanner(Random(seed)).plan(
                dishes, Meal.FRIDAY_DINNER, Courses(0, 0, 0), noExtras.copy(soup = true), Climate.COLD,
            )
            assertEquals("hotSoup", menu.items.single().dishId)
            assertFalse(menu.items.single().offSeason)
        }
    }

    @Test
    fun offSeasonDishFillsTheGapAndIsFlagged() {
        val dishes = listOf(dish("hotSoup", Tag.SOUP, Tag.WINTER))
        val menu = MenuPlanner().plan(dishes, Meal.FRIDAY_DINNER, Courses(0, 0, 0), noExtras.copy(soup = true), Climate.HOT)
        assertEquals("hotSoup", menu.items.single().dishId)
        assertTrue(menu.items.single().offSeason)
    }

    @Test
    fun withoutWeatherEverySeasonIsAllowed() {
        val dishes = listOf(dish("summer", Tag.SALAD, Tag.SUMMER), dish("winter", Tag.SALAD, Tag.WINTER))
        val seen = (0 until 100).map { seed ->
            MenuPlanner(Random(seed)).plan(dishes, Meal.FRIDAY_DINNER, Courses(0, 0, 1), noExtras, null)
                .items.single().also { assertFalse(it.offSeason) }.dishId
        }.toSet()
        assertEquals(setOf("summer", "winter"), seen)
    }

    @Test
    fun recentAndOtherMealDishesAreAvoidedWhenPossible() {
        val dishes = (1..3).map { dish("main$it", Tag.MAIN) }
        repeat(50) { seed ->
            val menu = MenuPlanner(Random(seed)).plan(
                dishes, Meal.SHABBAT_LUNCH, Courses(1, 0, 0), noExtras, null,
                recent = setOf("main1"), avoid = setOf("main2"),
            )
            assertEquals("main3", menu.items.single().dishId)
        }
    }

    @Test
    fun mealTagsAreRespected() {
        val dishes = listOf(dish("cholent", Tag.MAIN, Tag.SHABBAT_LUNCH), dish("anytime", Tag.MAIN))
        repeat(50) { seed ->
            val friday = MenuPlanner(Random(seed)).plan(dishes, Meal.FRIDAY_DINNER, Courses(1, 0, 0), noExtras, null)
            assertEquals("anytime", friday.items.single().dishId)
        }
    }

    @Test
    fun kidsDishIsAKidFriendlyMainOrSide() {
        val dishes = listOf(
            dish("roast", Tag.MAIN),
            dish("kidsCake", Tag.CAKE, Tag.KIDS),
            dish("nuggets", Tag.MAIN, Tag.KIDS),
        )
        val menu = MenuPlanner().plan(dishes, Meal.FRIDAY_DINNER, Courses(0, 0, 0), noExtras.copy(kids = true), null)
        assertEquals(MenuItem(Slot.KIDS, "nuggets"), menu.items.single())
    }

    @Test
    fun missingCoursesAreReported() {
        val menu = MenuPlanner().plan(
            listOf(dish("main", Tag.MAIN)), Meal.FRIDAY_DINNER, Courses(1, 1, 0), noExtras.copy(soup = true), null,
        )
        assertEquals(listOf("main"), menu.items.map { it.dishId })
        assertEquals(listOf(Slot.SOUP, Slot.SIDE), menu.missing)
    }

    @Test
    fun cakeIsNeverPartOfAMeal() {
        val dishes = listOf(dish("main", Tag.MAIN), dish("cake", Tag.CAKE, Tag.FRIDAY_DINNER), dish("pancake", Tag.TREAT))
        val planner = MenuPlanner()
        val all = MealOptions(soup = true, cake = true, kids = true, treat = true)
        val meal = planner.plan(dishes, Meal.FRIDAY_DINNER, Courses(1, 0, 0), all, null)
        assertTrue(meal.items.none { it.slot == Slot.CAKE || it.slot == Slot.TREAT })
        assertEquals(meal, planner.addSlot(dishes, meal, Meal.FRIDAY_DINNER, Slot.CAKE, null))
    }

    @Test
    fun bakingDrawsACakeAndATreatOnly() {
        val dishes = listOf(
            dish("main", Tag.MAIN),
            dish("cake", Tag.CAKE, Tag.FRIDAY_DINNER), // meal tags don't matter for baking
            dish("dairyPancake", Tag.TREAT, kashrut = Kashrut.DAIRY),
        )
        val planner = MenuPlanner()
        val all = MealOptions(soup = true, cake = true, kids = true, treat = true)
        val baking = planner.plan(dishes, Meal.BAKING, Courses(1, 2, 2), all, null)
        assertEquals(listOf(MenuItem(Slot.CAKE, "cake"), MenuItem(Slot.TREAT, "dairyPancake")), baking.items)
        assertTrue(baking.missing.isEmpty())

        val noTreat = planner.removeSlot(baking, Slot.TREAT)
        assertEquals(listOf("cake"), noTreat.items.map { it.dishId })
        assertEquals(noTreat, planner.addSlot(dishes, noTreat, Meal.BAKING, Slot.SOUP, null))
    }

    @Test
    fun replaceSwapsOneDishAndKeepsTheRules() {
        val dishes = listOf(
            dish("roast", Tag.MAIN, kashrut = Kashrut.MEAT),
            dish("soupA", Tag.SOUP, kashrut = Kashrut.MEAT),
            dish("soupB", Tag.SOUP),
            dish("dairySoup", Tag.SOUP, kashrut = Kashrut.DAIRY),
        )
        val planner = MenuPlanner(Random(3))
        val menu = MealMenu(listOf(MenuItem(Slot.MAIN, "roast"), MenuItem(Slot.SOUP, "soupA")))
        val swapped = planner.replace(dishes, menu, Meal.FRIDAY_DINNER, 1, null)

        assertEquals("roast", swapped.items[0].dishId)
        assertEquals("soupB", swapped.items[1].dishId) // never the dairy soup next to meat
        assertEquals(swapped, planner.replace(listOf(dishes[0], dishes[2]), swapped, Meal.FRIDAY_DINNER, 1, null))
    }

    @Test
    fun soupSwitchAddsAndRemovesTheSoup() {
        val dishes = listOf(dish("main", Tag.MAIN), dish("soup", Tag.SOUP))
        val planner = MenuPlanner()
        val menu = planner.plan(dishes, Meal.FRIDAY_DINNER, Courses(1, 0, 0), noExtras, null)
        val withSoup = planner.addSlot(dishes, menu, Meal.FRIDAY_DINNER, Slot.SOUP, null)
        assertEquals(listOf("main", "soup"), withSoup.items.map { it.dishId })
        assertNotEquals(withSoup, planner.removeSlot(withSoup, Slot.SOUP))
        assertEquals(listOf("main"), planner.removeSlot(withSoup, Slot.SOUP).items.map { it.dishId })
    }
}
