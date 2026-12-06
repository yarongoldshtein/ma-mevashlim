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
        assertEquals(34, dishes.size)
        assertEquals(dishes.size, dishes.map { it.id }.toSet().size)
        for (dish in dishes) {
            assertTrue(dish.title, listOf(Tag.MAIN, Tag.SIDE, Tag.SALAD, Tag.SOUP, Tag.CAKE).any { it in dish.tags })
            assertNotNull(dish.title, safeLink(dish.link))
            assertTrue(dish.title, "מצרכים:" in dish.text && "אופן ההכנה:" in dish.text)
        }
        for (course in listOf(Tag.MAIN, Tag.SIDE, Tag.SALAD, Tag.SOUP, Tag.CAKE, Tag.KIDS)) {
            assertTrue("$course", dishes.count { course in it.tags } >= 5)
        }
        assertEquals(5, dishes.count { it.isFish })
    }

    @Test
    fun samplesFillAFullMenuInAnyWeather() {
        val dishes = state.dishes.value
        val all = MealOptions(soup = true, cake = true, kids = true)
        for (climate in listOf(null, Climate.COLD, Climate.MILD, Climate.HOT)) {
            for (meal in Meal.entries) {
                repeat(30) { seed ->
                    val menu = MenuPlanner(Random(seed)).plan(dishes, meal, Courses(), all, climate)
                    assertTrue("$meal $climate seed $seed: ${menu.missing}", menu.missing.isEmpty())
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
        assertEquals(34, again.dishes.value.size)
        assertEquals("פשטידה", again.dish(saved.id)?.title)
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
        assertEquals(35, state.dishes.value.size)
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
    }
}
