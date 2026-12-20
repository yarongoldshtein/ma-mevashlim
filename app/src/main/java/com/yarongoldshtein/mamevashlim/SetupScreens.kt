package com.yarongoldshtein.mamevashlim

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun Meal.art(): Int = when (this) {
    Meal.FRIDAY_DINNER -> R.drawable.art_candles
    Meal.SHABBAT_LUNCH -> R.drawable.art_sun
    Meal.BAKING -> R.drawable.art_cupcake
}

/** The start screen: which occasions need a menu. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OccasionsScreen(
    state: AppState,
    onNext: (Set<Meal>) -> Unit,
    onContinue: () -> Unit,
    onRecipes: () -> Unit,
    onSaved: () -> Unit,
    onSettings: () -> Unit,
) {
    val setup by state.setup.collectAsState()
    val current by state.current.collectAsState()
    val saved by state.saved.collectAsState()
    var occasions by remember { mutableStateOf(setup.occasions) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("מה מבשלים?") },
                actions = {
                    TextButton(onClick = onRecipes) { Text("המתכונים שלי") }
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, "הגדרות") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(painterResource(R.drawable.art_pot), null, Modifier.size(110.dp))
            Spacer(Modifier.height(8.dp))
            Text("לאילו ארוחות צריך תפריט?", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(16.dp))
            for (meal in Meal.entries) {
                val checked = meal in occasions
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .toggleable(
                            value = checked,
                            role = Role.Checkbox,
                            onValueChange = { occasions = if (it) occasions + meal else occasions - meal },
                        ),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = checked, onCheckedChange = null)
                        Spacer(Modifier.width(12.dp))
                        Text(meal.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Image(painterResource(meal.art()), null, Modifier.size(40.dp))
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Button(
                enabled = occasions.isNotEmpty(),
                onClick = { onNext(occasions) },
                modifier = Modifier.fillMaxWidth().height(56.dp),
            ) { Text("המשך", fontSize = 18.sp) }
            if (current != null) {
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onContinue, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("חזרה לתפריט הנוכחי")
                }
            }
            if (saved.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                TextButton(onClick = onSaved) { Text("תפריטים קודמים (${saved.size})") }
            }
        }
    }
}

/**
 * How many dishes of each kind. [editing] means changing the current menu (locked dishes
 * stay); otherwise a new menu is drawn.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuantitiesScreen(
    state: AppState,
    occasions: Set<Meal>,
    editing: Boolean,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val settings by state.settings.collectAsState()
    val start = remember { (if (editing) state.current.value?.setup else null) ?: state.setup.value }
    var quantities by remember { mutableStateOf(start.quantities) }
    var diet by remember { mutableStateOf(start.diet.filter { it in settings.customTags }.toSet()) }
    fun q(meal: Meal) = quantities[meal] ?: Quantities()
    fun set(meal: Meal, change: (Quantities) -> Quantities) {
        quantities = quantities + (meal to change(q(meal)))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("כמה מכל דבר?") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה") }
                },
            )
        },
        bottomBar = {
            Button(
                onClick = {
                    state.createMenu(Setup(occasions, quantities, diet), keepLocks = editing)
                    onDone()
                },
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(56.dp),
            ) { Text(if (editing) "עדכון התפריט" else "יצירת תפריט", fontSize = 18.sp) }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp)) {
            for (meal in Meal.entries.filter { it in occasions }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(meal.art()), null, Modifier.size(32.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(meal.label, style = MaterialTheme.typography.titleLarge)
                }
                val v = q(meal)
                if (meal.isBaking) {
                    Stepper("עוגות", v.cakes, 0..3) { n -> set(meal) { it.copy(cakes = n) } }
                    Stepper("מאפים לילדים", v.treats, 0..3) { n -> set(meal) { it.copy(treats = n) } }
                } else {
                    Stepper("מנות עיקריות", v.mains, 0..4) { n -> set(meal) { it.copy(mains = n) } }
                    Stepper("תוספות", v.sides, 0..5) { n -> set(meal) { it.copy(sides = n) } }
                    Stepper("סלטים", v.salads, 0..6) { n -> set(meal) { it.copy(salads = n) } }
                    Stepper("מנות לילדים", v.kids, 0..3) { n -> set(meal) { it.copy(kids = n) } }
                    SwitchRow(
                        title = "מרק לפי מזג האוויר",
                        description = "מרק אחד כשקר או גשום, בלי מרק כשלא",
                        checked = v.autoSoup,
                        onChange = { on -> set(meal) { it.copy(autoSoup = on) } },
                    )
                    if (!v.autoSoup) Stepper("מרקים", v.soups, 0..3) { n -> set(meal) { it.copy(soups = n) } }
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
            }
            if (settings.customTags.isNotEmpty()) {
                Text("רק מנות:", style = MaterialTheme.typography.titleMedium)
                Text(
                    "לא חובה. למשל תפריט ללא גלוטן לאורח.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    settings.customTags.forEach { tag ->
                        FilterChip(
                            selected = tag in diet,
                            onClick = { diet = if (tag in diet) diet - tag else diet + tag },
                            label = { Text(tag) },
                        )
                    }
                }
            }
        }
    }
}
