package com.yarongoldshtein.mamevashlim

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.TemporalAdjusters

/** Forecast for one meal time. */
data class Weather(val tempC: Double, val rainChance: Int)

enum class Climate { COLD, MILD, HOT }

/** Adjustable in Settings. */
data class SeasonRules(val coldMax: Int = 18, val hotMin: Int = 25, val rainChance: Int = 50)

/** No forecast (no permission, no internet) gives null: every dish is allowed. */
fun climateOf(weather: Weather?, rules: SeasonRules): Climate? = when {
    weather == null -> null
    weather.tempC <= rules.coldMax || weather.rainChance >= rules.rainChance -> Climate.COLD
    weather.tempC >= rules.hotMin -> Climate.HOT
    else -> Climate.MILD
}

/** Winter dishes are out when it's hot, summer dishes when it's cold. Both tags = all year. */
fun Dish.inSeason(climate: Climate?): Boolean {
    val winterOnly = Tag.WINTER in tags && Tag.SUMMER !in tags
    val summerOnly = Tag.SUMMER in tags && Tag.WINTER !in tags
    return when (climate) {
        Climate.COLD -> !summerOnly
        Climate.HOT -> !winterOnly
        Climate.MILD, null -> true
    }
}

fun soupSuggested(climate: Climate?): Boolean = climate == Climate.COLD

/** The coming Friday 19:00 and Saturday 12:00. After Saturday 15:00 it moves to next week. */
fun upcomingMealTimes(now: LocalDateTime): Map<Meal, LocalDateTime> {
    val today = now.toLocalDate()
    val thisSaturday = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
    val weekendOver = today == thisSaturday && now.toLocalTime() >= LocalTime.of(15, 0)
    val saturday = if (weekendOver) thisSaturday.plusWeeks(1) else thisSaturday
    return mapOf(
        Meal.FRIDAY_DINNER to saturday.minusDays(1).atTime(19, 0),
        Meal.SHABBAT_LUNCH to saturday.atTime(12, 0),
    )
}

/** The week a menu belongs to, named by its Friday, e.g. "2026-12-11". */
fun weekKey(now: LocalDateTime): String =
    upcomingMealTimes(now).getValue(Meal.FRIDAY_DINNER).toLocalDate().toString()

fun weekKeyDate(key: String): LocalDate? = runCatching { LocalDate.parse(key) }.getOrNull()

private val lenientJson = Json { ignoreUnknownKeys = true }

/**
 * Reads an Open-Meteo hourly forecast (local times, timezone=auto) and returns the
 * weather at [time], or null if that hour isn't in the forecast.
 */
fun weatherAt(openMeteoJson: String, time: LocalDateTime): Weather? = runCatching {
    val hourly = lenientJson.parseToJsonElement(openMeteoJson).jsonObject["hourly"] as JsonObject
    val times = hourly.getValue("time").jsonArray.map { it.jsonPrimitive.content }
    val index = times.indexOf(time.withMinute(0).withSecond(0).withNano(0).toString().take(16))
    if (index < 0) return@runCatching null
    val temp = hourly.getValue("temperature_2m").jsonArray[index].jsonPrimitive.doubleOrNull
    val rain = hourly["precipitation_probability"]?.jsonArray?.get(index)?.jsonPrimitive?.intOrNull ?: 0
    temp?.let { Weather(it, rain) }
}.getOrNull()
