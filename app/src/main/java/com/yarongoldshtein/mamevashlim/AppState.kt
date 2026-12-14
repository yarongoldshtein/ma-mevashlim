package com.yarongoldshtein.mamevashlim

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.time.LocalDateTime
import java.util.UUID

/** App-wide state: recipes, the menu being worked on, saved menus, settings and the forecast. */
class AppState(
    context: Context,
    private val planner: MenuPlanner = MenuPlanner(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val appContext = context.applicationContext
    val prefs = Prefs(appContext)
    val images = Images(appContext)
    private val store = RecipeStore(File(appContext.filesDir, "recipes.json"))

    private val _dishes = MutableStateFlow(loadDishes())
    val dishes: StateFlow<List<Dish>> = _dishes.asStateFlow()

    private val _settings = MutableStateFlow(prefs.settings)
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _setup = MutableStateFlow(prefs.setup)
    /** The last setup, offered as the starting point for a new menu. */
    val setup: StateFlow<Setup> = _setup.asStateFlow()

    private val _current = MutableStateFlow(prefs.current)
    val current: StateFlow<CurrentMenu?> = _current.asStateFlow()

    private val _saved = MutableStateFlow(prefs.saved)
    val saved: StateFlow<List<SavedMenu>> = _saved.asStateFlow()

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
        rememberTags(withId.customTags)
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
            rememberTags(resolved.customTags)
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

    // ---- Settings and tags ----

    fun updateSettings(change: (Settings) -> Settings) {
        val next = change(_settings.value)
        prefs.settings = next
        _settings.value = next
    }

    /** New tags used on a recipe join the list in Settings. */
    private fun rememberTags(tags: List<String>) {
        val known = _settings.value.customTags
        val fresh = tags.filter { it !in known }
        if (fresh.isNotEmpty()) updateSettings { it.copy(customTags = it.customTags + fresh) }
    }

    /** Adds a tag. Returns false if it's empty or already exists (including built-in tags). */
    fun addTag(name: String): Boolean {
        val tag = name.trim().take(30)
        if (tag.isEmpty() || tag in _settings.value.customTags || Tag.entries.any { it.label == tag }) return false
        updateSettings { it.copy(customTags = it.customTags + tag) }
        return true
    }

    /** Renames a tag everywhere: the list, every recipe, and the diet filter. */
    fun renameTag(old: String, new: String): Boolean {
        val tag = new.trim().take(30)
        if (tag.isEmpty() || tag == old) return false
        if (tag in _settings.value.customTags || Tag.entries.any { it.label == tag }) return false
        updateSettings { s -> s.copy(customTags = s.customTags.map { if (it == old) tag else it }) }
        update(_dishes.value.map { d -> d.copy(customTags = d.customTags.map { if (it == old) tag else it }.distinct()) })
        replaceDietTag(old, tag)
        return true
    }

    /** Removes a tag from the list and from every recipe. */
    fun deleteTag(name: String) {
        updateSettings { s -> s.copy(customTags = s.customTags - name) }
        update(_dishes.value.map { d -> d.copy(customTags = d.customTags - name) })
        replaceDietTag(name, null)
    }

    fun recipesWithTag(name: String): Int = _dishes.value.count { name in it.customTags }

    private fun replaceDietTag(old: String, new: String?) {
        fun Set<String>.swap() = if (old in this) (this - old) + listOfNotNull(new) else this
        storeSetup(_setup.value.copy(diet = _setup.value.diet.swap()))
        _current.value?.let { storeCurrent(it.copy(setup = it.setup.copy(diet = it.setup.diet.swap()))) }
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
     * Stores the forecast. Occasions whose soup follows the weather get a soup added or
     * removed to match (e.g. the forecast arrived after the menu was drawn).
     */
    fun applyForecast(weather: Map<Meal, Weather>?) {
        _weather.value = weather
        val menu = _current.value ?: return
        if (weather == null) return
        var next = menu
        for ((meal, mealMenu) in menu.menus) {
            if (meal.isBaking || !menu.setup.quantities(meal).autoSoup) continue
            val wanted = soupCount(meal, menu.setup)
            val soups = mealMenu.items.count { it.slot == Slot.SOUP } + mealMenu.missing.count { it == Slot.SOUP }
            if (wanted == soups) continue
            // Only the soup changes: every other dish stays as drawn.
            var extra = soups - wanted
            val keep = mealMenu.items.reversed().filter { item ->
                val drop = extra > 0 && item.slot == Slot.SOUP && !item.locked
                if (drop) extra--
                !drop
            }.reversed()
            val changed = planner.plan(
                _dishes.value, meal, slots(meal, menu.setup), climate(meal), recent(), elsewhere(next, meal),
                menu.setup.diet, mainType(meal), keep = keep,
            )
            next = next.copy(menus = next.menus + (meal to changed))
        }
        if (next != menu) storeCurrent(next)
    }

    /** Baking follows Friday's weather (e.g. a winter apple cake when it's cold). */
    fun climate(meal: Meal): Climate? {
        val forecastMeal = if (meal.isBaking) Meal.FRIDAY_DINNER else meal
        return climateOf(_weather.value?.get(forecastMeal), _settings.value.rules)
    }

    /** Fish, meat… for the meal's main dishes (from Settings). */
    fun mainType(meal: Meal): MainType = _settings.value.mainType(meal)

    fun soupCount(meal: Meal, setup: Setup): Int {
        val q = setup.quantities(meal)
        return if (q.autoSoup) (if (soupSuggested(climate(meal))) 1 else 0) else q.soups
    }

    // ---- The current menu ----

    private fun recent(): Set<String> = _saved.value.recentDishes(clock())

    /** Dishes in the menu's other occasions, so the weekend doesn't repeat itself. */
    private fun elsewhere(menu: CurrentMenu, meal: Meal): Set<String> =
        menu.menus.filterKeys { it != meal }.values.flatMap { m -> m.items.map { it.dishId } }.toSet()

    private fun slots(meal: Meal, setup: Setup) = slotsFor(meal, setup.quantities(meal), soupCount(meal, setup))

    /** Draws one occasion, keeping its locked dishes. */
    private fun drawOccasion(meal: Meal, menu: CurrentMenu, existing: MealMenu?): MealMenu =
        planner.plan(
            dishes = _dishes.value,
            meal = meal,
            slots = slots(meal, menu.setup),
            climate = climate(meal),
            recent = recent(),
            avoid = elsewhere(menu, meal),
            diet = menu.setup.diet,
            mainType = mainType(meal),
            keep = existing?.items?.filter { it.locked }.orEmpty(),
        )

    /** Draws a new menu, or (when [keepLocks]) re-draws the current one with a new setup. */
    fun createMenu(setup: Setup, keepLocks: Boolean = false) {
        storeSetup(setup)
        val old = _current.value.takeIf { keepLocks }
        var menu = CurrentMenu(setup)
        for (meal in Meal.entries.filter { it in setup.occasions }) {
            menu = menu.copy(menus = menu.menus + (meal to drawOccasion(meal, menu, old?.menus?.get(meal))))
        }
        storeCurrent(menu)
    }

    /** Redraws every unlocked dish in the whole menu. */
    fun redrawAll() = editCurrent { menu ->
        var next = menu.copy(menus = emptyMap())
        for (meal in menu.menus.keys.sortedBy { it.ordinal }) {
            next = next.copy(menus = next.menus + (meal to drawOccasion(meal, next, menu.menus[meal])))
        }
        next
    }

    fun redraw(meal: Meal) = editCurrent { menu ->
        menu.copy(menus = menu.menus + (meal to drawOccasion(meal, menu, menu.menus[meal])))
    }

    fun replace(meal: Meal, index: Int) = editMeal(meal) { menu, m ->
        planner.replace(
            _dishes.value, m, meal, index, climate(meal), recent(), elsewhere(menu, meal), menu.setup.diet, mainType(meal),
        )
    }

    fun setLocked(meal: Meal, index: Int, locked: Boolean) = editMeal(meal) { _, m -> planner.setLocked(m, index, locked) }

    fun choices(meal: Meal, index: Int): List<Choice> {
        val m = _current.value?.menus?.get(meal) ?: return emptyList()
        return planner.choices(_dishes.value, m, meal, index, mainType(meal))
    }

    fun choose(meal: Meal, index: Int, dishId: String) = editMeal(meal) { menu, m ->
        planner.choose(
            _dishes.value, m, meal, index, dishId, climate(meal), recent(), elsewhere(menu, meal), menu.setup.diet, mainType(meal),
        )
    }

    /**
     * Saves the current menu under [name] (made unique with "(1)", "(2)"…) and releases
     * every lock. Returns the name actually used.
     */
    fun saveMenu(name: String): String? {
        val menu = _current.value ?: return null
        val byId = _dishes.value.associateBy { it.id }
        val finalName = uniqueName(_saved.value.map { it.name }, name.trim().ifEmpty { defaultMenuName(clock()) })
        val saved = SavedMenu(
            name = finalName,
            savedAtMillis = clock(),
            menus = menu.menus.mapValues { (_, m) ->
                m.items.map { SavedItem(it.slot, it.dishId, byId[it.dishId]?.title.orEmpty()) }
            },
        )
        storeSaved(listOf(saved) + _saved.value)
        storeCurrent(menu.copy(menus = menu.menus.mapValues { (_, m) -> m.copy(items = m.items.map { it.copy(locked = false) }) }))
        return finalName
    }

    fun deleteSaved(name: String) = storeSaved(_saved.value.filter { it.name != name })

    /** Makes a saved menu the current one again (dishes since deleted are left out, nothing locked). */
    fun useSaved(name: String) {
        val saved = _saved.value.firstOrNull { it.name == name } ?: return
        val existing = _dishes.value.map { it.id }.toSet()
        val menus = saved.menus.mapValues { (_, items) ->
            MealMenu(items.filter { it.dishId in existing }.map { MenuItem(it.slot, it.dishId) })
        }
        val quantities = menus.mapValues { (meal, m) ->
            fun n(slot: Slot) = m.items.count { it.slot == slot }
            if (meal.isBaking) {
                Quantities(cakes = n(Slot.CAKE), treats = n(Slot.TREAT))
            } else {
                Quantities(
                    mains = n(Slot.MAIN), sides = n(Slot.SIDE), salads = n(Slot.SALAD), kids = n(Slot.KIDS),
                    soups = n(Slot.SOUP), autoSoup = false,
                )
            }
        }
        val setup = Setup(occasions = menus.keys, quantities = _setup.value.quantities + quantities)
        storeCurrent(CurrentMenu(setup, menus))
    }

    private fun editCurrent(change: (CurrentMenu) -> CurrentMenu) {
        val menu = _current.value ?: return
        storeCurrent(change(menu))
    }

    private fun editMeal(meal: Meal, change: (CurrentMenu, MealMenu) -> MealMenu) = editCurrent { menu ->
        val m = menu.menus[meal] ?: return@editCurrent menu
        menu.copy(menus = menu.menus + (meal to change(menu, m)))
    }

    private fun storeCurrent(menu: CurrentMenu?) {
        prefs.current = menu
        _current.value = menu
    }

    private fun storeSetup(setup: Setup) {
        prefs.setup = setup
        _setup.value = setup
    }

    private fun storeSaved(list: List<SavedMenu>) {
        prefs.saved = list
        _saved.value = list
    }

    companion object {
        private const val ORIGINAL_SAMPLES = 34

        @Volatile private var instance: AppState? = null
        fun get(context: Context): AppState =
            instance ?: synchronized(this) { instance ?: AppState(context).also { instance = it } }
    }
}
