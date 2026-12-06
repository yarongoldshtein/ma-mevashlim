package com.yarongoldshtein.mamevashlim

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.random.Random

/** The app's state on a simulated phone: samples, saving, import, the weekend menu. */
@RunWith(RobolectricTestRunner::class)
class AppStateTest {
    private lateinit var context: Application
    private lateinit var state: AppState

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        state = AppState(context, MenuPlanner(Random(7)))
    }

    @Test
    fun firstLaunchHasTheSampleRecipes() {
        val dishes = state.dishes.value
        assertEquals(39, dishes.size)
        assertEquals(dishes.size, dishes.map { it.id }.toSet().size)
        for (dish in dishes) {
            assertTrue(dish.title, listOf(Tag.MAIN, Tag.SIDE, Tag.SALAD, Tag.SOUP, Tag.CAKE, Tag.TREAT).any { it in dish.tags })
            assertNotNull(dish.title, safeLink(dish.link))
            assertTrue(dish.title, "מצרכים:" in dish.text && "אופן ההכנה:" in dish.text)
        }
        for (course in listOf(Tag.MAIN, Tag.SIDE, Tag.SALAD, Tag.SOUP, Tag.CAKE, Tag.TREAT, Tag.KIDS)) {
            assertTrue("$course", dishes.count { course in it.tags } >= 5)
        }
        assertEquals(5, dishes.count { it.isFish })
        // Cakes and treats are their own section, never tagged for a meal.
        assertTrue(dishes.filter { Tag.CAKE in it.tags || Tag.TREAT in it.tags }
            .none { Tag.FRIDAY_DINNER in it.tags || Tag.SHABBAT_LUNCH in it.tags })
    }

    @Test
    fun samplesFillAFullMenuInAnyWeather() {
        val dishes = state.dishes.value
        val all = MealOptions(soup = true, cake = true, kids = true, treat = true)
        for (climate in listOf(null, Climate.COLD, Climate.MILD, Climate.HOT)) {
            for (meal in Meal.entries) {
                repeat(30) { seed ->
                    val menu = MenuPlanner(Random(seed)).plan(dishes, meal, Courses(), all, climate)
                    assertTrue("$meal $climate seed $seed: ${menu.missing}", menu.missing.isEmpty())
                    if (meal.isBaking) assertEquals(listOf(Slot.CAKE, Slot.TREAT), menu.items.map { it.slot })
                    val picked = menu.items.map { i -> dishes.first { it.id == i.dishId } }
                    assertFalse(picked.any { it.isFish } && picked.any { it.kashrut == Kashrut.MEAT })
                }
            }
        }
    }

    @Test
    fun savedRecipesSurviveARestart() {
        val saved = state.save(Dish(id = "", title = "פשטידה", tags = setOf(Tag.SIDE), kashrut = Kashrut.DAIRY))
        state.delete(state.dishes.value.first { it.id.startsWith("sample") }.id)

        val again = AppState(context)
        assertEquals(39, again.dishes.value.size)
        assertEquals("פשטידה", again.dish(saved.id)?.title)
    }

    @Test
    fun updatesAddNewSamplesButNeverRestoreDeletedOnes() {
        // An install from before the treats existed: 34 samples saved, nothing tracked.
        val oldSamples = state.dishes.value.filter { it.id.removePrefix("sample-").toInt() <= 34 }
        RecipeStore(File(context.filesDir, "recipes.json")).save(oldSamples.drop(1)) // one was deleted
        state.prefs.seenSamples = null

        val updated = AppState(context)
        val ids = updated.dishes.value.map { it.id }.toSet()
        assertEquals(38, ids.size) // 33 kept + 5 new treats
        assertTrue((35..39).all { "sample-$it" in ids })
        assertFalse(oldSamples.first().id in ids)

        updated.delete("sample-35")
        assertFalse("sample-35" in AppState(context).dishes.value.map { it.id })
    }

    @Test
    fun damagedRecipeFileIsKeptAsideNotOverwritten() {
        val file = File(context.filesDir, "recipes.json")
        file.writeText("{broken")
        val again = AppState(context)
        assertTrue(again.dishes.value.isEmpty())
        assertTrue(File(context.filesDir, "recipes.broken.json").exists())
    }

    @Test
    fun importAddsNewDishesOnly() {
        val existing = state.dishes.value.first()
        val json = state.exportJson(listOf(existing, existing.copy(title = "מנה חדשה")))
        val incoming = (Transfer.parse(json.toByteArray()) as ImportResult.Ok).dishes

        assertEquals(1, state.import(incoming))
        assertEquals(40, state.dishes.value.size)
        assertTrue(state.dishes.value.any { it.title == "מנה חדשה" })
    }

    @Test
    fun weekendMenuIsDrawnAndSwitchesWork() {
        state.ensureWeekPlan()
        val plan = state.plan.value!!
        assertEquals(Meal.entries.toSet(), plan.menus.keys)
        val friday = plan.menus.getValue(Meal.FRIDAY_DINNER)
        assertEquals(5, friday.items.count { it.slot in setOf(Slot.MAIN, Slot.SIDE, Slot.SALAD) })
        assertFalse("no forecast: no automatic soup", friday.options.soup)

        state.setOption(Meal.FRIDAY_DINNER, Slot.SOUP, true)
        assertTrue(state.plan.value!!.menus.getValue(Meal.FRIDAY_DINNER).items.any { it.slot == Slot.SOUP })
        state.setOption(Meal.FRIDAY_DINNER, Slot.SOUP, false)
        assertFalse(state.plan.value!!.menus.getValue(Meal.FRIDAY_DINNER).items.any { it.slot == Slot.SOUP })

        // Friday and Shabbat lunch don't share dishes when there are enough recipes.
        val lunch = state.plan.value!!.menus.getValue(Meal.SHABBAT_LUNCH).items.map { it.dishId }.toSet()
        val dinner = state.plan.value!!.menus.getValue(Meal.FRIDAY_DINNER).items.map { it.dishId }.toSet()
        assertTrue((lunch intersect dinner).isEmpty())
        assertTrue(menuText(state.plan.value!!, state.dishes.value).startsWith("מה מבשלים בשבת?"))

        // Cake and a kids' treat come from the separate baking section only.
        val baking = state.plan.value!!.menus.getValue(Meal.BAKING)
        assertEquals(listOf(Slot.CAKE, Slot.TREAT), baking.items.map { it.slot })
        assertTrue(state.plan.value!!.menus.filterKeys { !it.isBaking }.values.all { m -> m.items.none { it.slot == Slot.CAKE } })
        state.setOption(Meal.BAKING, Slot.TREAT, false)
        assertEquals(listOf(Slot.CAKE), state.plan.value!!.menus.getValue(Meal.BAKING).items.map { it.slot })
        assertTrue("מאפים לשבת" in menuText(state.plan.value!!, state.dishes.value))
    }

    @Test
    fun lateForecastAddsSoupUnlessTheUserChose() {
        state.ensureWeekPlan() // no forecast yet: no soup
        fun soupIn(meal: Meal) = state.plan.value!!.menus.getValue(meal).items.any { it.slot == Slot.SOUP }
        assertFalse(soupIn(Meal.FRIDAY_DINNER))

        state.setOption(Meal.SHABBAT_LUNCH, Slot.SOUP, false) // the user decided: no soup at lunch
        val cold = Weather(tempC = 10.0, rainChance = 80)
        state.applyForecast(mapOf(Meal.FRIDAY_DINNER to cold, Meal.SHABBAT_LUNCH to cold))
        assertTrue(soupIn(Meal.FRIDAY_DINNER))
        assertFalse(soupIn(Meal.SHABBAT_LUNCH))

        val warm = Weather(tempC = 22.0, rainChance = 0)
        state.applyForecast(mapOf(Meal.FRIDAY_DINNER to warm, Meal.SHABBAT_LUNCH to warm))
        assertFalse(soupIn(Meal.FRIDAY_DINNER)) // added by the forecast, so it follows the forecast
    }

    @Test
    fun menuSavedBeforeTheBakingSectionIsUpgraded() {
        state.ensureWeekPlan()
        val week = state.plan.value!!.week
        val cake = state.dishes.value.first { Tag.CAKE in it.tags }
        val oldFriday = MealMenu(
            items = listOf(MenuItem(Slot.MAIN, state.dishes.value.first { Tag.MAIN in it.tags }.id), MenuItem(Slot.CAKE, cake.id)),
            options = MealOptions(soup = false, cake = true, kids = false),
        )
        state.prefs.plan = WeekPlan(week, mapOf(Meal.FRIDAY_DINNER to oldFriday))

        val again = AppState(context)
        again.ensureWeekPlan()
        val plan = again.plan.value!!
        assertEquals(listOf(Slot.MAIN), plan.menus.getValue(Meal.FRIDAY_DINNER).items.map { it.slot })
        assertFalse(plan.menus.getValue(Meal.FRIDAY_DINNER).options.cake)
        assertTrue(plan.menus.getValue(Meal.BAKING).items.any { it.slot == Slot.CAKE })
    }
}
