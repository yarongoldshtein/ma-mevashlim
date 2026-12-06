package com.yarongoldshtein.mamevashlim

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: AppState, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by state.settings.collectAsState()
    var hasLocation by remember { mutableStateOf(WeatherService.hasPermission(context)) }
    var askedOnce by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        hasLocation = WeatherService.hasPermission(context)
        onPauseOrDispose { }
    }
    val requestLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasLocation = granted
        askedOnce = true
        if (granted) scope.launch { state.refreshWeather(force = true) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("הגדרות") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה") }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            for (meal in Meal.entries.filter { !it.isBaking }) {
                val courses = settings.courses(meal)
                fun set(change: (Courses) -> Courses) =
                    state.updateSettings { it.copy(courses = it.courses + (meal to change(courses))) }
                Text("מה מגישים ב${meal.label}", style = MaterialTheme.typography.titleMedium)
                Stepper("מנות עיקריות", courses.mains, 0..4) { v -> set { it.copy(mains = v) } }
                Stepper("תוספות", courses.sides, 0..5) { v -> set { it.copy(sides = v) } }
                Stepper("סלטים", courses.salads, 0..6) { v -> set { it.copy(salads = v) } }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
            }

            Text("ברירת מחדל לכל ארוחה", style = MaterialTheme.typography.titleMedium)
            SwitchRow("מנה לילדים", settings.kidsByDefault, { on -> state.updateSettings { it.copy(kidsByDefault = on) } })
            Text(
                "מרק מתווסף לבד כשקר או גשום. אפשר תמיד להדליק ולכבות בכל ארוחה.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            Text("מאפים לשבת", style = MaterialTheme.typography.titleMedium)
            SwitchRow("עוגה", settings.cakeByDefault, { on -> state.updateSettings { it.copy(cakeByDefault = on) } })
            SwitchRow(
                "פינוק לילדים",
                settings.treatByDefault,
                { on -> state.updateSettings { it.copy(treatByDefault = on) } },
                description = "משהו אפוי או מטוגן, כמו פנקייק או מאפינס",
            )
            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            Text("מזג אוויר", style = MaterialTheme.typography.titleMedium)
            Stepper("קר (מנות חורפיות ומרק) עד", settings.coldMax, 0..30, suffix = "°") { v ->
                state.updateSettings { it.copy(coldMax = v, hotMin = maxOf(it.hotMin, v + 1)) }
            }
            Stepper("חם (מנות קיציות) מ-", settings.hotMin, 10..45, suffix = "°") { v ->
                state.updateSettings { it.copy(hotMin = v, coldMax = minOf(it.coldMax, v - 1)) }
            }
            Stepper("גשום מסיכוי של", settings.rainChance, 10..100, step = 10, suffix = "%") { v ->
                state.updateSettings { it.copy(rainChance = v) }
            }
            Spacer(Modifier.height(8.dp))
            if (hasLocation) {
                Text("✓ יש הרשאת מיקום משוער", color = LeafGreen, fontWeight = FontWeight.Bold)
            } else {
                Text(
                    "בלי מיקום אין תחזית: כל המנות מוצגות, ומרק לפי בחירה.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(4.dp))
                OutlinedButton(onClick = {
                    if (askedOnce) {
                        // After a refusal Android may not ask again; open the app's settings page.
                        context.startActivity(
                            Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                        )
                    } else {
                        requestLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                }) { Text("אישור מיקום") }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "השינויים חלים מההגרלה הבאה.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Stepper(
    label: String,
    value: Int,
    range: IntRange,
    step: Int = 1,
    suffix: String = "",
    onChange: (Int) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        OutlinedButton(
            onClick = { onChange((value - step).coerceIn(range)) },
            enabled = value - step >= range.first,
        ) { Text("−") }
        Text("$value$suffix", Modifier.width(56.dp), textAlign = TextAlign.Center, fontSize = 18.sp)
        OutlinedButton(
            onClick = { onChange((value + step).coerceIn(range)) },
            enabled = value + step <= range.last,
        ) { Text("+") }
    }
}

/** First launch only: explains and asks for the approximate-location permission. */
@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(WeatherService.hasPermission(context)) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(painterResource(R.drawable.art_pot), null, Modifier.size(140.dp))
            Text("ברוכים הבאים!", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = PotRed)
            Text(
                "מה מבשלים? מגריל מנות לליל שישי ולצהרי שבת מתוך המתכונים שלכם, עם מרק כשקר ומנה לילדים, " +
                    "וגם עוגה ופינוק אפוי לילדים. כבר יש בפנים עשרות מתכונים לדוגמה, ואפשר להוסיף משלכם.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("מיקום משוער", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "כדי לבדוק את מזג האוויר בשבת ולהציע מרק ומנות חורפיות או קיציות. " +
                            "נשלח רק מיקום מקורב (כ-10 ק\"מ) לשירות התחזית Open-Meteo.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    if (granted) {
                        Text("✓ אושר", color = LeafGreen, fontWeight = FontWeight.Bold)
                    } else {
                        OutlinedButton(onClick = { request.launch(Manifest.permission.ACCESS_COARSE_LOCATION) }) {
                            Text("אישור מיקום")
                        }
                    }
                }
            }
            Text(
                "אפשר גם בלי: כל המנות יוצגו, והמרק יהיה לפי בחירה. אפשר לאשר מאוחר יותר בהגדרות.",
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text("בואו נתחיל", fontSize = 18.sp)
            }
        }
    }
}
