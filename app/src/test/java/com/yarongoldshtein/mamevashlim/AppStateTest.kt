package com.yarongoldshtein.mamevashlim

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import kotlin.random.Random

/** The app's state on a simulated phone: samples, tags, the menu flow, saving. */
@RunWith(RobolectricTestRunner::class)
class AppStateTest {
    private lateinit var context: Application
    private lateinit var state: AppState
    private var now = 1_765_000_000_000L // a fixed clock

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        state = AppState(context, MenuPlanner(Random(7))) { now }
    }

    private fun menu(meal: Meal) = state.current.value!!.menus.getValue(meal)

    @Test
    fun sampleRecipesAreCompleteAndTagged() {
        val dishes = state.dishes.value
        assertEquals(39, dishes.size)
        for (d in dishes) {
            assertTrue(d.title, "מצרכים:" in d.text && "אופן ההכנה:" in d.text)
            assertNull("no source links in samples", d.link)
            assertFalse(d.title, "המתכון המלא" in d.text)
            if ("טבעוני" in d.customTags || "צמחוני" in d.customTags) {
                assertTrue(d.title, d.kashrut != Kashrut.MEAT && !d.isFish)
            }
        }
        for (course in listOf(Tag.MAIN, Tag.SIDE, Tag.SALAD, Tag.SOUP, Tag.CAKE, Tag.TREAT, Tag.KIDS)) {
            assertTrue("$course", dishes.count { course in it.tags } >= 5)
        }
        assertEquals(13, dishes.count { "טבעוני" in it.customTags })
        assertEquals(11, dishes.count { "ללא גלוטן" in it.customTags })
        assertEquals(DEFAULT_CUSTOM_TAGS, state.settings.value.customTags)
    }

    @Test
    fun samplesFillAFullMenuInAnyWeather() {
        val dishes = state.dishes.value
        val q = Quantities(mains = 1, sides = 2, salads = 2, kids = 1, cakes = 1, treats = 1)
        for (climate in listOf(null, Climate.COLD, Climate.MILD, Climate.HOT)) {
            for (meal in Meal.entries) {
                repeat(20) { seed ->
                    val m = MenuPlanner(Random(seed)).plan(dishes, meal, slotsFor(meal, q, soups = 1), climate)
                    assertTrue("$meal $climate $seed: ${m.missing}", m.missing.isEmpty())
                }
            }
        }
    }

    @Test
    fun createMenuDrawsOnlyTheChosenOccasions() {
        state.createMenu(Setup(occasions = setOf(Meal.FRIDAY_DINNER, Meal.BAKING)))
        val menus = state.current.value!!.menus
        assertEquals(setOf(Meal.FRIDAY_DINNER, Meal.BAKING), menus.keys)
        assertEquals(5, menus.getValue(Meal.FRIDAY_DINNER).items.size) // 1 main, 2 sides, 2 salads, no soup without forecast
        assertEquals(listOf(Slot.CAKE, Slot.TREAT), menus.getValue(Meal.BAKING).items.map { it.slot })
        assertEquals(setOf(Meal.FRIDAY_DINNER, Meal.BAKING), state.setup.value.occasions) // remembered
    }

    @Test
    fun fridayIsFishAndLunchIsMeatByDefault() {
        val byId = state.dishes.value.associateBy { it.id }
        val q = Quantities(mains = 2, sides = 2, salads = 2, kids = 1, autoSoup = false, soups = 1)
        repeat(10) {
            state.createMenu(Setup(quantities = Meal.entries.associateWith { q }))
            val friday = menu(Meal.FRIDAY_DINNER).items.map { it to byId.getValue(it.dishId) }
            assertTrue(friday.filter { it.first.slot == Slot.MAIN }.all { it.second.isFish })
            assertTrue("no meat with fish", friday.none { it.second.kashrut == Kashrut.MEAT })
            assertTrue(menu(Meal.FRIDAY_DINNER).missing.isEmpty())

            val lunch = menu(Meal.SHABBAT_LUNCH).items.map { it to byId.getValue(it.dishId) }
            assertTrue(lunch.filter { it.first.slot == Slot.MAIN }.all { it.second.kashrut == Kashrut.MEAT })
            assertTrue("no fish or dairy with meat", lunch.none { it.second.isFish || it.second.kashrut == Kashrut.DAIRY })
            assertTrue(menu(Meal.SHABBAT_LUNCH).missing.isEmpty())
        }

        state.updateSettings { it.copy(mainTypes = it.mainTypes + (Meal.FRIDAY_DINNER to MainType.ANY)) }
        val fridayMains = (0 until 30).map {
            state.createMenu(Setup(occasions = setOf(Meal.FRIDAY_DINNER)))
            byId.getValue(menu(Meal.FRIDAY_DINNER).items.first { it.slot == Slot.MAIN }.dishId)
        }
        assertTrue("no restriction: meat mains come back", fridayMains.any { it.kashrut == Kashrut.MEAT })
        assertEquals(MainType.ANY, AppState(context).settings.value.mainType(Meal.FRIDAY_DINNER)) // remembered
    }

    @Test
    fun soupFollowsTheWeatherUnlessSetByHand() {
        state.createMenu(Setup(occasions = setOf(Meal.FRIDAY_DINNER, Meal.SHABBAT_LUNCH)).let {
            it.copy(quantities = it.quantities + (Meal.SHABBAT_LUNCH to Quantities(autoSoup = false, soups = 0)))
        })
        fun soups(meal: Meal) = menu(meal).items.count { it.slot == Slot.SOUP }
        val before = menu(Meal.FRIDAY_DINNER).items.filter { it.slot != Slot.SOUP }

        val cold = Weather(10.0, 80)
        state.applyForecast(mapOf(Meal.FRIDAY_DINNER to cold, Meal.SHABBAT_LUNCH to cold))
        assertEquals(1, soups(Meal.FRIDAY_DINNER))
        assertEquals(0, soups(Meal.SHABBAT_LUNCH)) // set by hand to no soup
        assertEquals(before, menu(Meal.FRIDAY_DINNER).items.filter { it.slot != Slot.SOUP }) // nothing else changed

        val warm = Weather(22.0, 0)
        state.applyForecast(mapOf(Meal.FRIDAY_DINNER to warm, Meal.SHABBAT_LUNCH to warm))
        assertEquals(0, soups(Meal.FRIDAY_DINNER))
    }

    @Test
    fun locksChoicesAndRedrawAll() {
        state.createMenu(Setup(occasions = setOf(Meal.FRIDAY_DINNER)))
        val main = menu(Meal.FRIDAY_DINNER).items.indexOfFirst { it.slot == Slot.MAIN }
        val choice = state.choices(Meal.FRIDAY_DINNER, main).first { it.blockedBy == null }.dish
        state.choose(Meal.FRIDAY_DINNER, main, choice.id)
        val lockedSalad = menu(Meal.FRIDAY_DINNER).items.indexOfFirst { it.slot == Slot.SALAD }
        state.setLocked(Meal.FRIDAY_DINNER, lockedSalad, true)
        val kept = menu(Meal.FRIDAY_DINNER).items.filter { it.locked }
        assertEquals(2, kept.size)
        assertTrue(kept.any { it.dishId == choice.id })

        repeat(10) {
            state.redrawAll()
            assertTrue(menu(Meal.FRIDAY_DINNER).items.containsAll(kept))
        }
    }

    @Test
    fun editingQuantitiesKeepsLockedDishes() {
        state.createMenu(Setup(occasions = setOf(Meal.FRIDAY_DINNER)))
        state.setLocked(Meal.FRIDAY_DINNER, 0, true)
        val locked = menu(Meal.FRIDAY_DINNER).items[0]
        val more = state.current.value!!.setup.let {
            it.copy(quantities = it.quantities + (Meal.FRIDAY_DINNER to Quantities(mains = 2, sides = 3, salads = 2)))
        }
        state.createMenu(more, keepLocks = true)
        assertTrue(locked in menu(Meal.FRIDAY_DINNER).items)
        assertEquals(7, menu(Meal.FRIDAY_DINNER).items.size)
    }

    @Test
    fun dietFilterAppliesToTheWholeMenu() {
        state.createMenu(Setup(occasions = Meal.entries.toSet(), diet = setOf("טבעוני")))
        val byId = state.dishes.value.associateBy { it.id }
        val all = state.current.value!!.menus.values.flatMap { it.items }
        assertTrue(all.isNotEmpty())
        assertTrue(all.all { "טבעוני" in byId.getValue(it.dishId).customTags })
    }

    @Test
    fun savingNamesUniquelyAndReleasesLocks() {
        state.createMenu(Setup(occasions = setOf(Meal.FRIDAY_DINNER)))
        state.setLocked(Meal.FRIDAY_DINNER, 0, true)

        assertEquals("שבת חתן", state.saveMenu("שבת חתן"))
        assertTrue(menu(Meal.FRIDAY_DINNER).items.none { it.locked })
        assertEquals("שבת חתן (1)", state.saveMenu("שבת חתן"))
        assertEquals("שבת חתן (2)", state.saveMenu("  שבת חתן "))
        assertEquals(defaultMenuName(now), state.saveMenu(""))
        assertEquals(4, state.saved.value.size)

        val saved = state.saved.value.first { it.name == "שבת חתן" }
        val titles = saved.menus.getValue(Meal.FRIDAY_DINNER).map { it.title }
        assertTrue(titles.all { it.isNotEmpty() })
        assertTrue(currentMenuText(state.current.value!!, state.dishes.value).startsWith("מה מבשלים בשבת?"))
        assertTrue(savedMenuText(saved).startsWith("שבת חתן"))
    }

    @Test
    fun savedMenusAreReusedAndAvoidedForTwoWeeks() {
        state.createMenu(Setup(occasions = setOf(Meal.FRIDAY_DINNER)))
        val dishesInMenu = menu(Meal.FRIDAY_DINNER).items.map { it.dishId }
        state.saveMenu("ישן")
        assertEquals(dishesInMenu.toSet(), state.saved.value.recentDishes(now + 1))
        assertTrue(state.saved.value.recentDishes(now + 15L * 24 * 60 * 60 * 1000).isEmpty())

        state.createMenu(Setup(occasions = setOf(Meal.SHABBAT_LUNCH)))
        state.useSaved("ישן")
        assertEquals(dishesInMenu, menu(Meal.FRIDAY_DINNER).items.map { it.dishId })
        assertEquals(setOf(Meal.FRIDAY_DINNER), state.current.value!!.menus.keys)

        state.deleteSaved("ישן")
        assertTrue(state.saved.value.isEmpty())
    }

    @Test
    fun tagsCanBeAddedRenamedAndDeletedEverywhere() {
        assertTrue(state.addTag("חגיגי"))
        assertFalse(state.addTag("חגיגי"))
        assertFalse(state.addTag("עוגה")) // a built-in tag
        val vegan = state.recipesWithTag("טבעוני")
        state.createMenu(Setup(occasions = setOf(Meal.FRIDAY_DINNER), diet = setOf("טבעוני")))

        assertTrue(state.renameTag("טבעוני", "טבעוני 100%"))
        assertEquals(vegan, state.recipesWithTag("טבעוני 100%"))
        assertEquals(0, state.recipesWithTag("טבעוני"))
        assertEquals(setOf("טבעוני 100%"), state.current.value!!.setup.diet)

        state.deleteTag("טבעוני 100%")
        assertEquals(0, state.recipesWithTag("טבעוני 100%"))
        assertFalse("טבעוני 100%" in state.settings.value.customTags)
        assertTrue(state.setup.value.diet.isEmpty())
    }

    @Test
    fun savedRecipesSurviveARestartAndNewTagsAreRemembered() {
        val saved = state.save(Dish(id = "", title = "פשטידה", tags = setOf(Tag.SIDE), kashrut = Kashrut.DAIRY, customTags = listOf("חלבי קל")))
        assertTrue("חלבי קל" in state.settings.value.customTags)
        val again = AppState(context)
        assertEquals(40, again.dishes.value.size)
        assertEquals("פשטידה", again.dish(saved.id)?.title)
    }

    @Test
    fun updatesAddNewSamplesButNeverRestoreDeletedOnes() {
        val oldSamples = state.dishes.value.filter { it.id.removePrefix("sample-").toInt() <= 34 }
        RecipeStore(File(context.filesDir, "recipes.json")).save(oldSamples.drop(1))
        state.prefs.seenSamples = null

        val updated = AppState(context)
        val ids = updated.dishes.value.map { it.id }.toSet()
        assertEquals(38, ids.size)
        assertTrue((35..39).all { "sample-$it" in ids })
        assertFalse(oldSamples.first().id in ids)
        updated.delete("sample-35")
        assertFalse("sample-35" in AppState(context).dishes.value.map { it.id })
    }

    @Test
    fun damagedRecipeFileIsKeptAsideNotOverwritten() {
        File(context.filesDir, "recipes.json").writeText("{broken")
        assertTrue(AppState(context).dishes.value.isEmpty())
        assertTrue(File(context.filesDir, "recipes.broken.json").exists())
    }

    @Test
    fun importAddsNewDishesOnly() {
        val existing = state.dishes.value.first()
        val json = state.exportJson(listOf(existing, existing.copy(title = "מנה חדשה", customTags = listOf("משפחתי"))))
        val incoming = (Transfer.parse(json.toByteArray()) as ImportResult.Ok).dishes
        assertEquals(1, state.import(incoming))
        assertEquals(40, state.dishes.value.size)
        assertTrue("משפחתי" in state.settings.value.customTags)
    }
}
