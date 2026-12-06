package com.yarongoldshtein.mamevashlim

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.LocalDateTime
import java.util.UUID

/** App-wide state: recipes, this weekend's menu and the forecast. */
class AppState(context: Context, private val planner: MenuPlanner = MenuPlanner()) {
    private val appContext = context.applicationContext
    val prefs = Prefs(appContext)
    val images = Images(appContext)
    private val store = RecipeStore(File(appContext.filesDir, "recipes.json"))

    private val _dishes = MutableStateFlow(loadDishes())
    val dishes: StateFlow<List<Dish>> = _dishes.asStateFlow()

    private val _settings = MutableStateFlow(prefs.settings)
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _plan = MutableStateFlow(prefs.plan)
    val plan: StateFlow<WeekPlan?> = _plan.asStateFlow()

    /** Null: no forecast (no location permission or no internet). */
    private val _weather = MutableStateFlow<Map<Meal, Weather>?>(null)
    val weather: StateFlow<Map<Meal, Weather>?> = _weather.asStateFlow()

    /**
     * First launch: all sample recipes. Later launches: the saved recipes, plus any sample
     * recipes added by an app update. Samples the user deleted are never brought back.
     */
    private fun loadDishes(): List<Dish> {
        val samples = runCatching {
            appContext.assets.open("samples.json").use { appJson.decodeFromString<List<Dish>>(it.reader().readText()) }
        }.getOrDefault(emptyList())
        val saved = store.load()
        if (saved == null) {
            store.save(samples)
            prefs.seenSamples = samples.map { it.id }.toSet()
            return samples
        }
        // Installs from before this was tracked had the original 34 samples.
        val seen = prefs.seenSamples ?: (1..ORIGINAL_SAMPLES).map { "sample-$it" }.toSet()
        val savedIds = saved.map { it.id }.toSet()
        val added = samples.filter { it.id !in seen && it.id !in savedIds }
        prefs.seenSamples = seen + samples.map { it.id }
        if (added.isEmpty()) return saved
        val merged = (saved + added).sortedBy { it.title }
        store.save(merged)
        return merged
    }

    // ---- Recipes ----

    fun dish(id: String): Dish? = _dishes.value.firstOrNull { it.id == id }

    fun save(dish: Dish): Dish {
        val withId = if (dish.id.isEmpty()) dish.copy(id = UUID.randomUUID().toString()) else dish
        val old = dish(withId.id)
        if (old?.image != null && old.image != withId.image) images.delete(old.image)
        update(_dishes.value.filter { it.id != withId.id } + withId)
        return withId
    }

    fun delete(id: String) {
        dish(id)?.image?.let { images.delete(it) }
        update(_dishes.value.filter { it.id != id })
    }

    /** Saves the chosen dishes from an import. Returns how many were added. */
    fun import(chosen: List<IncomingDish>): Int {
        var list = _dishes.value
        var added = 0
        for (incoming in chosen) {
            val resolved = Transfer.resolve(list, incoming.dish) ?: continue
            val image = incoming.imageBytes?.let { images.saveFromBytes(it) }
            list = list + resolved.copy(id = UUID.randomUUID().toString(), image = image)
            added++
        }
        update(list)
        return added
    }

    fun exportJson(dishes: List<Dish>): String = Transfer.export(dishes) { images.bytes(it.image) }

    private fun update(list: List<Dish>) {
        val sorted = list.sortedBy { it.title }
        store.save(sorted)
        _dishes.value = sorted
    }

    // ---- Settings ----

    fun updateSettings(change: (Settings) -> Settings) {
        val next = change(_settings.value)
        prefs.settings = next
        _settings.value = next
    }

    // ---- Weather ----

    suspend fun refreshWeather(force: Boolean = false) {
        val json = WeatherService.forecastJson(appContext, prefs, force)
        applyForecast(json?.let { text ->
            upcomingMealTimes(LocalDateTime.now())
                .mapNotNull { (meal, time) -> weatherAt(text, time)?.let { meal to it } }
                .toMap()
                .ifEmpty { null }
        })
    }

    /**
     * Stores the forecast and, for meals whose soup switch the user hasn't touched, adds or
     * removes the soup to match it (e.g. the forecast arrived after the menu was drawn).
     */
    fun applyForecast(weather: Map<Meal, Weather>?) {
        _weather.value = weather
        val plan = _plan.value ?: return
        if (weather == null || plan.week != currentWeek()) return // last week's menu is replaced anyway
        var next = plan
        for ((meal, menu) in plan.menus) {
            if (meal.isBaking || menu.options.soupTouched) continue
            val climate = climate(meal) ?: continue
            val wanted = soupSuggested(climate)
            if (wanted == menu.options.soup) continue
            val changed = if (wanted) {
                planner.addSlot(_dishes.value, menu, meal, Slot.SOUP, climate, recent(), otherMealDishes(next, meal))
            } else {
                planner.removeSlot(menu, Slot.SOUP)
            }
            next = next.copy(menus = next.menus + (meal to changed.copy(options = menu.options.copy(soup = wanted))))
        }
        if (next != plan) store(next)
    }

    /** Baking follows Friday's weather (e.g. a winter apple cake when it's cold). */
    fun climate(meal: Meal): Climate? {
        val forecastMeal = if (meal.isBaking) Meal.FRIDAY_DINNER else meal
        return climateOf(_weather.value?.get(forecastMeal), _settings.value.rules)
    }

    // ---- Menu ----

    private fun currentWeek() = weekKey(LocalDateTime.now())

    private fun recent(): Set<String> = prefs.history.recentBefore(currentWeek())

    /** The other meal's dishes, so the weekend doesn't repeat itself. */
    private fun otherMealDishes(plan: WeekPlan?, meal: Meal): Set<String> =
        plan?.menus?.filterKeys { it != meal }?.values?.flatMap { m -> m.items.map { it.dishId } }?.toSet().orEmpty()

    /**
     * Draws a new menu for this weekend if there is none yet (or last week's is still saved).
     * A menu saved before the baking section existed gets its cake moved out of the meals.
     */
    fun ensureWeekPlan() {
        val week = currentWeek()
        val saved = _plan.value
        if (saved?.week == week) {
            val upgraded = upgrade(saved)
            if (upgraded != saved) store(upgraded)
            return
        }
        var plan = WeekPlan(week)
        for (meal in Meal.entries) {
            plan = plan.copy(menus = plan.menus + (meal to drawMeal(meal, plan, defaultOptions(meal))))
        }
        store(plan)
    }

    private fun upgrade(plan: WeekPlan): WeekPlan {
        var next = plan
        for ((meal, menu) in plan.menus) {
            if (!meal.isBaking && (menu.options.cake || menu.items.any { it.slot == Slot.CAKE })) {
                val cleaned = planner.removeSlot(menu, Slot.CAKE).copy(options = menu.options.copy(cake = false))
                next = next.copy(menus = next.menus + (meal to cleaned))
            }
        }
        if (Meal.BAKING !in next.menus) {
            val baking = drawMeal(Meal.BAKING, next, defaultOptions(Meal.BAKING))
            next = next.copy(menus = next.menus + (Meal.BAKING to baking))
        }
        return next
    }

    fun defaultOptions(meal: Meal): MealOptions {
        val s = _settings.value
        return if (meal.isBaking) {
            MealOptions(soup = false, cake = s.cakeByDefault, kids = false, treat = s.treatByDefault)
        } else {
            MealOptions(soup = soupSuggested(climate(meal)), cake = false, kids = s.kidsByDefault)
        }
    }

    private fun drawMeal(meal: Meal, plan: WeekPlan, options: MealOptions): MealMenu =
        planner.plan(
            dishes = _dishes.value,
            meal = meal,
            courses = _settings.value.courses(meal),
            options = options,
            climate = climate(meal),
            recent = recent(),
            avoid = otherMealDishes(plan, meal),
        )

    fun redraw(meal: Meal) = editPlan { plan ->
        val options = plan.menus[meal]?.options ?: defaultOptions(meal)
        drawMeal(meal, plan, options).let { plan.copy(menus = plan.menus + (meal to it)) }
    }

    fun replace(meal: Meal, index: Int) = editPlan { plan ->
        val menu = plan.menus[meal] ?: return@editPlan plan
        val next = planner.replace(_dishes.value, menu, meal, index, climate(meal), recent(), otherMealDishes(plan, meal))
        plan.copy(menus = plan.menus + (meal to next))
    }

    /** Turns soup / kids' dish (meals) or cake / kids' treat (baking) on or off. */
    fun setOption(meal: Meal, slot: Slot, on: Boolean) = editPlan { plan ->
        val menu = plan.menus[meal] ?: return@editPlan plan
        val options = when (slot) {
            Slot.SOUP -> menu.options.copy(soup = on, soupTouched = true)
            Slot.CAKE -> menu.options.copy(cake = on)
            Slot.KIDS -> menu.options.copy(kids = on)
            Slot.TREAT -> menu.options.copy(treat = on)
            else -> menu.options
        }
        val changed = if (on) {
            planner.addSlot(_dishes.value, menu, meal, slot, climate(meal), recent(), otherMealDishes(plan, meal))
        } else {
            planner.removeSlot(menu, slot)
        }
        plan.copy(menus = plan.menus + (meal to changed.copy(options = options)))
    }

    private fun editPlan(change: (WeekPlan) -> WeekPlan) {
        ensureWeekPlan()
        val plan = _plan.value ?: return
        store(change(plan))
    }

    private fun store(plan: WeekPlan) {
        prefs.plan = plan
        prefs.history = prefs.history.record(plan)
        _plan.value = plan
    }

    companion object {
        private const val ORIGINAL_SAMPLES = 34

        @Volatile private var instance: AppState? = null
        fun get(context: Context): AppState =
            instance ?: synchronized(this) { instance ?: AppState(context).also { instance = it } }
    }
}
