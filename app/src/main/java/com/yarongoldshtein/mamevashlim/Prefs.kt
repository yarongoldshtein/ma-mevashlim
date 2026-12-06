package com.yarongoldshtein.mamevashlim

import android.content.Context
import kotlinx.serialization.Serializable
import java.time.LocalDate

@Serializable
data class Settings(
    val courses: Map<Meal, Courses> = mapOf(
        Meal.FRIDAY_DINNER to Courses(),
        Meal.SHABBAT_LUNCH to Courses(),
    ),
    val cakeByDefault: Boolean = true,
    val treatByDefault: Boolean = true,
    val kidsByDefault: Boolean = false,
    val coldMax: Int = 18,
    val hotMin: Int = 25,
    val rainChance: Int = 50,
    val welcomeSeen: Boolean = false,
) {
    val rules: SeasonRules get() = SeasonRules(coldMax, hotMin, rainChance)
    fun courses(meal: Meal): Courses = courses[meal] ?: Courses()
}

/** This weekend's menu. */
@Serializable
data class WeekPlan(val week: String, val menus: Map<Meal, MealMenu> = emptyMap())

/** Dishes used in a past weekend, to avoid repeating them too soon. */
@Serializable
data class HistoryEntry(val week: String, val dishIds: List<String>)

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

    var plan: WeekPlan?
        get() = read<WeekPlan>("plan")
        set(value) = write("plan", value)

    var history: List<HistoryEntry>
        get() = read<List<HistoryEntry>>("history").orEmpty()
        set(value) = write("history", value)

    var forecast: CachedForecast?
        get() = read<CachedForecast>("forecast")
        set(value) = write("forecast", value)

    /** Sample recipes this install has already received (so deleted ones don't come back). */
    var seenSamples: Set<String>?
        get() = read<Set<String>>("seen_samples")
        set(value) = write("seen_samples", value)
}

/** Records this week's dishes and keeps only the last eight weeks. */
fun List<HistoryEntry>.record(plan: WeekPlan): List<HistoryEntry> {
    val ids = plan.menus.values.flatMap { menu -> menu.items.map { it.dishId } }.distinct()
    return (filter { it.week != plan.week } + HistoryEntry(plan.week, ids))
        .sortedBy { it.week }
        .takeLast(8)
}

/** Dishes eaten in the two weeks before [week] (not counting [week] itself). */
fun List<HistoryEntry>.recentBefore(week: String): Set<String> {
    val current = weekKeyDate(week) ?: return emptySet()
    val from = current.minusWeeks(2)
    return filter { entry ->
        val date: LocalDate = weekKeyDate(entry.week) ?: return@filter false
        date >= from && date < current
    }.flatMap { it.dishIds }.toSet()
}
