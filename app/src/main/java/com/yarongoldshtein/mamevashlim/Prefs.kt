package com.yarongoldshtein.mamevashlim

import android.content.Context
import kotlinx.serialization.Serializable
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val DEFAULT_CUSTOM_TAGS = listOf("טבעוני", "צמחוני", "ללא גלוטן")

@Serializable
data class Settings(
    val coldMax: Int = 18,
    val hotMin: Int = 25,
    val rainChance: Int = 50,
    val welcomeSeen: Boolean = false,
    /** Tags the user manages in Settings (diet tags and their own). */
    val customTags: List<String> = DEFAULT_CUSTOM_TAGS,
    /** What each meal's main dishes are: fish on Friday night and meat at Shabbat lunch by default. */
    val mainTypes: Map<Meal, MainType> = DEFAULT_MAIN_TYPES,
) {
    val rules: SeasonRules get() = SeasonRules(coldMax, hotMin, rainChance)
    fun mainType(meal: Meal): MainType = if (meal.isBaking) MainType.ANY else mainTypes[meal] ?: MainType.ANY
}

val DEFAULT_MAIN_TYPES = mapOf(Meal.FRIDAY_DINNER to MainType.FISH, Meal.SHABBAT_LUNCH to MainType.MEAT)

/** What the user asked for: which occasions, how many of each dish, and a diet filter. */
@Serializable
data class Setup(
    val occasions: Set<Meal> = Meal.entries.toSet(),
    val quantities: Map<Meal, Quantities> = Meal.entries.associateWith { Quantities() },
    val diet: Set<String> = emptySet(),
) {
    fun quantities(meal: Meal): Quantities = quantities[meal] ?: Quantities()
}

/** The menu being worked on. */
@Serializable
data class CurrentMenu(val setup: Setup, val menus: Map<Meal, MealMenu> = emptyMap())

/** A saved menu keeps dish titles too, so it still reads well if a recipe is deleted later. */
@Serializable
data class SavedItem(val slot: Slot, val dishId: String, val title: String)

@Serializable
data class SavedMenu(
    val name: String,
    val savedAtMillis: Long,
    val menus: Map<Meal, List<SavedItem>>,
)

@Serializable
data class CachedForecast(val fetchedAtMillis: Long, val json: String)

/** Small saved state, kept as JSON values in SharedPreferences. */
class Prefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ma_mevashlim", Context.MODE_PRIVATE)

    private inline fun <reified T> read(key: String): T? =
        prefs.getString(key, null)?.let { runCatching { appJson.decodeFromString<T>(it) }.getOrNull() }

    private inline fun <reified T> write(key: String, value: T?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, appJson.encodeToString(value))
        }.apply()
    }

    var settings: Settings
        get() = read<Settings>("settings") ?: Settings()
        set(value) = write("settings", value)

    /** The last setup, offered again next time. */
    var setup: Setup
        get() = read<Setup>("setup") ?: Setup()
        set(value) = write("setup", value)

    var current: CurrentMenu?
        get() = read<CurrentMenu>("current")
        set(value) = write("current", value)

    var saved: List<SavedMenu>
        get() = read<List<SavedMenu>>("saved").orEmpty()
        set(value) = write("saved", value)

    var forecast: CachedForecast?
        get() = read<CachedForecast>("forecast")
        set(value) = write("forecast", value)

    /** Sample recipes this install has already received (so deleted ones don't come back). */
    var seenSamples: Set<String>?
        get() = read<Set<String>>("seen_samples")
        set(value) = write("seen_samples", value)
}

/** "תפריט 06/12/2026 15:42". */
fun defaultMenuName(millis: Long): String =
    "תפריט " + SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT).format(Date(millis))

/** [name], or "name (1)", "name (2)"… if it's taken. */
fun uniqueName(taken: Collection<String>, name: String): String {
    if (name !in taken) return name
    var n = 1
    while ("$name ($n)" in taken) n++
    return "$name ($n)"
}

/** Dishes in menus saved during the two weeks before [now], to avoid repeating them too soon. */
fun List<SavedMenu>.recentDishes(now: Long): Set<String> {
    val from = now - 14L * 24 * 60 * 60 * 1000
    return filter { it.savedAtMillis in from..now }
        .flatMap { menu -> menu.menus.values.flatten().map { it.dishId } }
        .toSet()
}
