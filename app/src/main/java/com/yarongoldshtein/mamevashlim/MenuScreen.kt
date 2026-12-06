package com.yarongoldshtein.mamevashlim

import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MenuScreen(
    state: AppState,
    onRecipes: () -> Unit,
    onSettings: () -> Unit,
    onDish: (String) -> Unit,
) {
    val context = LocalContext.current
    val plan by state.plan.collectAsState()
    val dishes by state.dishes.collectAsState()
    val weather by state.weather.collectAsState()
    val settings by state.settings.collectAsState()

    LaunchedEffect(Unit) {
        // Weather first, so a brand-new menu already knows whether to suggest soup.
        state.refreshWeather()
        state.ensureWeekPlan()
        // A menu drawn before the forecast was available catches up now.
        state.applyForecast(state.weather.value)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("מה מבשלים?") },
                actions = {
                    TextButton(onClick = onRecipes) { Text("המתכונים שלי") }
                    IconButton(
                        enabled = plan != null,
                        onClick = {
                            val text = plan?.let { menuText(it, dishes) } ?: return@IconButton
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, text)
                            context.startActivity(Intent.createChooser(send, "שיתוף התפריט"))
                        },
                    ) { Icon(Icons.Filled.Share, "שיתוף התפריט") }
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "הגדרות") }
                },
            )
        },
    ) { padding ->
        val current = plan
        if (current == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(Meal.entries) { meal ->
                MealCard(
                    meal = meal,
                    menu = current.menus[meal] ?: MealMenu(),
                    dishes = dishes,
                    weather = weather?.get(meal),
                    hasLocation = WeatherService.hasPermission(context),
                    rules = settings.rules,
                    onRedraw = { state.redraw(meal) },
                    onReplace = { state.replace(meal, it) },
                    onOption = { slot, on -> state.setOption(meal, slot, on) },
                    onDish = onDish,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MealCard(
    meal: Meal,
    menu: MealMenu,
    dishes: List<Dish>,
    weather: Weather?,
    hasLocation: Boolean,
    rules: SeasonRules,
    onRedraw: () -> Unit,
    onReplace: (Int) -> Unit,
    onOption: (Slot, Boolean) -> Unit,
    onDish: (String) -> Unit,
) {
    val byId = dishes.associateBy { it.id }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painterResource(
                        when (meal) {
                            Meal.FRIDAY_DINNER -> R.drawable.art_candles
                            Meal.SHABBAT_LUNCH -> R.drawable.art_sun
                            Meal.BAKING -> R.drawable.art_cupcake
                        }
                    ),
                    contentDescription = null,
                    modifier = Modifier.size(40.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(meal.label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onRedraw) { Icon(Icons.Filled.Refresh, "הגרלה מחדש") }
            }
            if (!meal.isBaking) {
                Text(
                    weatherLine(weather, hasLocation, rules),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (meal.isBaking) {
                    FilterChip(menu.options.cake, { onOption(Slot.CAKE, !menu.options.cake) }, { Text("עוגה") })
                    FilterChip(menu.options.treat, { onOption(Slot.TREAT, !menu.options.treat) }, { Text("פינוק לילדים") })
                } else {
                    FilterChip(menu.options.soup, { onOption(Slot.SOUP, !menu.options.soup) }, { Text("מרק") })
                    FilterChip(menu.options.kids, { onOption(Slot.KIDS, !menu.options.kids) }, { Text("מנה לילדים") })
                }
            }
            Spacer(Modifier.height(8.dp))
            val order = Slot.entries
            menu.items.withIndex().sortedBy { order.indexOf(it.value.slot) }.forEach { (index, item) ->
                val dish = byId[item.dishId] ?: return@forEach
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onDish(dish.id) }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        item.slot.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(64.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(dish.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        if (meal.isBaking) {
                            // Not part of a meal, so show whether it's dairy.
                            Text(dish.kashrut.label, style = MaterialTheme.typography.bodySmall, color = dish.kashrut.color())
                        }
                        if (item.offSeason) {
                            Text(
                                "(לא עונתי)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(onClick = { onReplace(index) }) { Icon(Icons.Filled.Refresh, "החלפת ${dish.title}") }
                }
            }
            if (menu.missing.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "אין מספיק מתכונים מתאימים: " + menu.missing.distinct().joinToString { it.label },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

private fun weatherLine(weather: Weather?, hasLocation: Boolean, rules: SeasonRules): String {
    if (weather == null) {
        return if (hasLocation) "אין תחזית כרגע: כל המנות מוצגות" else "בלי מיקום: כל המנות מוצגות, מרק לפי בחירה"
    }
    // "מעלות" rather than "°": the degree sign flips sides inside right-to-left text.
    val base = "${weather.tempC.roundToInt()} מעלות, סיכוי לגשם ${weather.rainChance}%"
    return when (climateOf(weather, rules)) {
        Climate.COLD -> "$base · קר: מומלץ מרק ומנות חורפיות"
        Climate.HOT -> "$base · חם: מנות קיציות"
        else -> base
    }
}
