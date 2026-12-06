package com.yarongoldshtein.mamevashlim

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
    onBack: () -> Unit,
    onDish: (String) -> Unit,
    onEditQuantities: () -> Unit,
    onSaved: () -> Unit,
    onRecipes: () -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val current by state.current.collectAsState()
    val dishes by state.dishes.collectAsState()
    val weather by state.weather.collectAsState()
    val settings by state.settings.collectAsState()
    var menuOpen by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<Pair<Meal, Int>?>(null) }

    LaunchedEffect(Unit) { state.refreshWeather() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("התפריט") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה") }
                },
                actions = {
                    TextButton(onClick = { saving = true }, enabled = current != null) { Text("שמירה") }
                    IconButton(
                        enabled = current != null,
                        onClick = { current?.let { shareText(context, currentMenuText(it, dishes)) } },
                    ) { Icon(Icons.Filled.Share, "שיתוף התפריט") }
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "עוד") }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("עריכת כמויות") }, onClick = { menuOpen = false; onEditQuantities() })
                        DropdownMenuItem(text = { Text("תפריטים קודמים") }, onClick = { menuOpen = false; onSaved() })
                        DropdownMenuItem(text = { Text("המתכונים שלי") }, onClick = { menuOpen = false; onRecipes() })
                        DropdownMenuItem(text = { Text("הגדרות") }, onClick = { menuOpen = false; onSettings() })
                    }
                },
            )
        },
    ) { padding ->
        val menu = current
        if (menu == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                Button(onClick = { state.redrawAll() }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Refresh, null)
                    Spacer(Modifier.width(8.dp))
                    Text("הגרלה מחדש לכל התפריט")
                }
                if (menu.setup.diet.isNotEmpty()) {
                    Text(
                        "רק מנות: " + menu.setup.diet.joinToString(", "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            items(Meal.entries.filter { it in menu.menus }) { meal ->
                MealCard(
                    meal = meal,
                    menu = menu.menus.getValue(meal),
                    dishes = dishes,
                    weather = weather?.get(meal),
                    hasLocation = WeatherService.hasPermission(context),
                    rules = settings.rules,
                    onRedraw = { state.redraw(meal) },
                    onReplace = { state.replace(meal, it) },
                    onLock = { index, locked -> state.setLocked(meal, index, locked) },
                    onPick = { picking = meal to it },
                    onDish = onDish,
                )
            }
        }
    }

    if (saving) {
        SaveDialog(
            onDismiss = { saving = false },
            onSave = { name ->
                saving = false
                val used = state.saveMenu(name)
                if (used != null && used != name.trim()) {
                    toast(context, "השם כבר קיים, התפריט נשמר בשם \"$used\"")
                } else {
                    toast(context, "התפריט נשמר. כל המנות שוחררו מנעילה.")
                }
            },
        )
    }

    picking?.let { (meal, index) ->
        PickDialog(
            choices = remember(meal, index, current) { state.choices(meal, index) },
            onDismiss = { picking = null },
            onPick = { dishId ->
                picking = null
                state.choose(meal, index, dishId)
            },
        )
    }
}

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
    onLock: (Int, Boolean) -> Unit,
    onPick: (Int) -> Unit,
    onDish: (String) -> Unit,
) {
    val byId = dishes.associateBy { it.id }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(meal.art()), contentDescription = null, modifier = Modifier.size(40.dp))
                Spacer(Modifier.width(12.dp))
                Text(meal.label, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onRedraw) { Icon(Icons.Filled.Refresh, "הגרלה מחדש של ${meal.label}") }
            }
            if (!meal.isBaking) {
                Text(
                    weatherLine(weather, hasLocation, rules),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(4.dp))
            menu.items.forEachIndexed { index, item ->
                val dish = byId[item.dishId] ?: return@forEachIndexed
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onDish(dish.id) }.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        item.slot.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(60.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        Text(dish.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        val notes = listOfNotNull(
                            dish.kashrut.label.takeIf { meal.isBaking }, // not part of a meal, so show dairy
                            "לא עונתי".takeIf { item.offSeason },
                        )
                        if (notes.isNotEmpty()) {
                            Text(
                                notes.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (meal.isBaking) dish.kashrut.color() else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(onClick = { onLock(index, !item.locked) }) {
                        if (item.locked) {
                            Icon(Icons.Filled.Lock, "שחרור ${dish.title}", tint = MaterialTheme.colorScheme.primary)
                        } else {
                            Icon(Icons.Outlined.Lock, "נעילת ${dish.title}", tint = MaterialTheme.colorScheme.outline)
                        }
                    }
                    IconButton(onClick = { onPick(index) }) { Icon(Icons.AutoMirrored.Filled.List, "בחירת מנה במקום ${dish.title}") }
                    IconButton(onClick = { onReplace(index) }, enabled = !item.locked) {
                        Icon(Icons.Filled.Refresh, "החלפת ${dish.title}")
                    }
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
            if (menu.items.isEmpty() && menu.missing.isEmpty()) {
                Text("אין מנות. אפשר להוסיף ב\"עריכת כמויות\".", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun SaveDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var name by remember { mutableStateOf(defaultMenuName(System.currentTimeMillis())) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("שמירת התפריט") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    label = { Text("שם התפריט") },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "אחרי השמירה כל המנות הנעולות משתחררות.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name) }) { Text("שמירה") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("ביטול") } },
    )
}

/** "Choose a dish": every recipe that fits; ones that clash with a locked dish are shown greyed. */
@Composable
private fun PickDialog(choices: List<Choice>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("בחירת מנה") },
        text = {
            if (choices.isEmpty()) {
                Text("אין מתכונים מתאימים.")
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(choices, key = { it.dish.id }) { choice ->
                        val enabled = choice.blockedBy == null
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable(enabled = enabled) { onPick(choice.dish.id) }
                                .padding(vertical = 10.dp),
                        ) {
                            Text(
                                choice.dish.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                            )
                            Text(
                                choice.blockedBy ?: choice.dish.kashrut.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("ביטול") } },
    )
}

private fun weatherLine(weather: Weather?, hasLocation: Boolean, rules: SeasonRules): String {
    if (weather == null) {
        return if (hasLocation) "אין תחזית כרגע: כל המנות מוצגות" else "בלי מיקום: כל המנות מוצגות"
    }
    // "מעלות" rather than "°": the degree sign flips sides inside right-to-left text.
    val base = "${weather.tempC.roundToInt()} מעלות, סיכוי לגשם ${weather.rainChance}%"
    return when (climateOf(weather, rules)) {
        Climate.COLD -> "$base · קר: מנות חורפיות"
        Climate.HOT -> "$base · חם: מנות קיציות"
        else -> base
    }
}
