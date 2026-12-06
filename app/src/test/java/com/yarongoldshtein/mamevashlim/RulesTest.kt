package com.yarongoldshtein.mamevashlim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/** Weather, seasons, dates and links. */
class RulesTest {
    private val rules = SeasonRules()

    @Test
    fun climateThresholds() {
        assertNull(climateOf(null, rules))
        assertEquals(Climate.COLD, climateOf(Weather(18.0, 0), rules))
        assertEquals(Climate.COLD, climateOf(Weather(28.0, 50), rules)) // rain beats heat
        assertEquals(Climate.MILD, climateOf(Weather(21.0, 10), rules))
        assertEquals(Climate.HOT, climateOf(Weather(25.0, 0), rules))
    }

    @Test
    fun seasonTags() {
        val winter = Dish("w", "w", setOf(Tag.WINTER))
        val summer = Dish("s", "s", setOf(Tag.SUMMER))
        val both = Dish("b", "b", setOf(Tag.WINTER, Tag.SUMMER))
        assertTrue(winter.inSeason(Climate.COLD))
        assertFalse(summer.inSeason(Climate.COLD))
        assertFalse(winter.inSeason(Climate.HOT))
        assertTrue(both.inSeason(Climate.COLD) && both.inSeason(Climate.HOT))
        assertTrue(summer.inSeason(null) && winter.inSeason(Climate.MILD))
        assertTrue(soupSuggested(Climate.COLD))
        assertFalse(soupSuggested(null))
    }

    @Test
    fun mealTimesMoveToNextWeekAfterShabbat() {
        val wednesday = LocalDateTime.of(2026, 12, 9, 10, 0)
        assertEquals(LocalDateTime.of(2026, 12, 11, 19, 0), upcomingMealTimes(wednesday)[Meal.FRIDAY_DINNER])
        assertEquals(LocalDateTime.of(2026, 12, 12, 12, 0), upcomingMealTimes(wednesday)[Meal.SHABBAT_LUNCH])
        assertEquals("2026-12-11", weekKey(LocalDateTime.of(2026, 12, 12, 11, 0))) // Shabbat morning
        assertEquals("2026-12-18", weekKey(LocalDateTime.of(2026, 12, 12, 16, 0))) // Shabbat afternoon
    }

    @Test
    fun readsOpenMeteoForecast() {
        val json = """{"latitude":32.1,"hourly":{"time":["2026-12-11T18:00","2026-12-11T19:00"],
            "temperature_2m":[14.2,13.5],"precipitation_probability":[40,70]}}"""
        assertEquals(Weather(13.5, 70), weatherAt(json, LocalDateTime.of(2026, 12, 11, 19, 0)))
        assertNull(weatherAt(json, LocalDateTime.of(2026, 12, 12, 12, 0)))
        assertNull(weatherAt("not json", LocalDateTime.of(2026, 12, 11, 19, 0)))
    }

    @Test
    fun onlyHttpLinksAreAccepted() {
        assertEquals("https://www.10dakot.co.il/recipe/x", safeLink(" https://www.10dakot.co.il/recipe/x "))
        assertEquals("https://foody.co.il", safeLink("foody.co.il"))
        assertEquals("http://example.com/a?b=1", safeLink("http://example.com/a?b=1"))
        assertNull(safeLink("javascript:alert(1)"))
        assertNull(safeLink("file:///sdcard/x"))
        assertNull(safeLink("intent://evil#Intent;end"))
        assertNull(safeLink("https://"))
        assertNull(safeLink("not a link"))
        assertNull(safeLink(""))
        assertNull(safeLink(null))
    }

    @Test
    fun historyKeepsTwoWeeksForAvoiding() {
        val history = emptyList<HistoryEntry>()
            .record(WeekPlan("2026-11-20", mapOf(Meal.FRIDAY_DINNER to MealMenu(listOf(MenuItem(Slot.MAIN, "old"))))))
            .record(WeekPlan("2026-11-27", mapOf(Meal.FRIDAY_DINNER to MealMenu(listOf(MenuItem(Slot.MAIN, "a"))))))
            .record(WeekPlan("2026-12-04", mapOf(Meal.SHABBAT_LUNCH to MealMenu(listOf(MenuItem(Slot.MAIN, "b"))))))
            .record(WeekPlan("2026-12-11", mapOf(Meal.FRIDAY_DINNER to MealMenu(listOf(MenuItem(Slot.MAIN, "now"))))))
        assertEquals(setOf("a", "b"), history.recentBefore("2026-12-11"))
        assertEquals(4, history.size)
    }
}
