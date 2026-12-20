package com.yarongoldshtein.mamevashlim

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(state: AppState, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by state.settings.collectAsState()
    var hasLocation by remember { mutableStateOf(WeatherService.hasPermission(context)) }
    var askedOnce by remember { mutableStateOf(false) }
    var newTag by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<String?>(null) }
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
            Text("סוג המנה העיקרית", style = MaterialTheme.typography.titleMedium)
            Text(
                "שאר הארוחה מתאים את עצמו: בארוחת דגים לא יהיה בשר, ובארוחה בשרית לא יהיו דגים או חלבי. חל מההגרלה הבאה.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            for (meal in Meal.entries.filter { !it.isBaking }) {
                Spacer(Modifier.height(8.dp))
                Text(meal.label, style = MaterialTheme.typography.bodyLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MainType.entries.forEach { type ->
                        FilterChip(
                            selected = settings.mainType(meal) == type,
                            onClick = { state.updateSettings { it.copy(mainTypes = it.mainTypes + (meal to type)) } },
                            label = { Text(type.label) },
                        )
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 16.dp))

            Text("ניהול תגיות", style = MaterialTheme.typography.titleMedium)
            Text(
                "תגיות כמו טבעוני או ללא גלוטן, לסימון מתכונים ולסינון התפריט.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
            settings.customTags.forEach { tag ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tag, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    IconButton(onClick = { renaming = tag }) { Icon(Icons.Filled.Edit, "שינוי שם $tag") }
                    IconButton(onClick = { deleting = tag }) { Icon(Icons.Filled.Delete, "מחיקת $tag") }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newTag,
                    onValueChange = { newTag = it.take(30) },
                    label = { Text("תגית חדשה") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                TextButton(enabled = newTag.isNotBlank(), onClick = {
                    if (state.addTag(newTag)) newTag = "" else toast(context, "התגית כבר קיימת")
                }) { Text("הוספה") }
            }
            HorizontalDivider(Modifier.padding(vertical = 16.dp))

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
                Text("בלי מיקום אין תחזית: כל המנות מוצגות, ומרק לפי בחירה.", style = MaterialTheme.typography.bodyMedium)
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
                "כמה מנות מכל סוג בוחרים בכל פעם שיוצרים תפריט.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            HorizontalDivider(Modifier.padding(vertical = 16.dp))
            OutlinedButton(onClick = { openFeedback(context) }) { Text("משוב ודיווח על תקלות") }
            Spacer(Modifier.height(24.dp))
        }
    }

    renaming?.let { old ->
        var name by remember(old) { mutableStateOf(old) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("שינוי שם לתגית") },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it.take(30) }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    if (name.trim() == old || state.renameTag(old, name)) renaming = null
                    else toast(context, "יש כבר תגית בשם הזה")
                }) { Text("שמירה") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("ביטול") } },
        )
    }

    deleting?.let { tag ->
        val count = remember(tag) { state.recipesWithTag(tag) }
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("למחוק את התגית \"$tag\"?") },
            text = { Text(if (count == 0) "אף מתכון לא מסומן בה." else "היא תוסר מ-$count מתכונים.") },
            confirmButton = {
                TextButton(onClick = {
                    state.deleteTag(tag)
                    deleting = null
                }) { Text("מחיקה", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("ביטול") } },
        )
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
            Text("ברוכים הבאים!", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = BrandGreen)
            Text(
                "מה מבשלים? מגריל מנות לליל שישי ולצהרי שבת מתוך המתכונים שלכם, עם מרק כשקר ומנה לילדים, " +
                    "וגם עוגות ומאפים לילדים. כבר יש בפנים עשרות מתכונים לדוגמה, ואפשר להוסיף משלכם.",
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

/** The feedback form (Google Forms) in the browser. */
private fun openFeedback(context: Context) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FEEDBACK_URL)).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (_: ActivityNotFoundException) {
        // No browser: nothing to open.
    }
}

const val FEEDBACK_URL = "https://forms.gle/ruwAQeuG2vCftuXN8"
