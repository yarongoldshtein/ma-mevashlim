package com.yarongoldshtein.mamevashlim

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun RecipesScreen(
    state: AppState,
    onBack: () -> Unit,
    onDish: (String) -> Unit,
    onAdd: () -> Unit,
    onImport: (List<IncomingDish>) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dishes by state.dishes.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    val settings by state.settings.collectAsState()
    /** Selected tag labels: built-in and the user's own. */
    var filters by remember { mutableStateOf(setOf<String>()) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var menuOpen by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf<List<Dish>?>(null) }
    val selecting = selected.isNotEmpty()

    val shown = dishes.filter { d ->
        (query.isBlank() || d.title.contains(query.trim()) || d.customTags.any { it.contains(query.trim()) }) &&
            filters.all { label -> label in d.customTags || d.tags.any { it.label == label } }
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            when (val result = readImport(context, uri)) {
                is ImportResult.Ok -> onImport(result.dishes)
                is ImportResult.Failed -> toast(context, importErrorText(result.reason))
            }
        }
    }
    var pendingSave by remember { mutableStateOf<List<Dish>?>(null) }
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val toSave = pendingSave
        pendingSave = null
        if (uri == null || toSave == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(state.exportJson(toSave).toByteArray()) }
                }.isSuccess
            }
            toast(context, if (ok) "נשמרו ${toSave.size} מתכונים" else "השמירה נכשלה")
            selected = emptySet()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (selecting) "נבחרו ${selected.size}" else "המתכונים שלי") },
                navigationIcon = {
                    if (selecting) {
                        IconButton(onClick = { selected = emptySet() }) { Icon(Icons.Filled.Close, "ביטול הבחירה") }
                    } else {
                        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה") }
                    }
                },
                actions = {
                    if (selecting) {
                        TextButton(onClick = { selected = shown.map { it.id }.toSet() + selected }) { Text("בחירת הכל") }
                        IconButton(onClick = { exporting = dishes.filter { it.id in selected } }) {
                            Icon(Icons.Filled.Share, "ייצוא הנבחרים")
                        }
                    } else {
                        IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "עוד") }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(text = { Text("ייבוא מתכונים מקובץ") }, onClick = {
                                menuOpen = false
                                importLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                            })
                            DropdownMenuItem(text = { Text("ייצוא כל המתכונים") }, onClick = {
                                menuOpen = false
                                exporting = dishes
                            })
                            DropdownMenuItem(text = { Text("בחירת מתכונים לייצוא") }, onClick = {
                                menuOpen = false
                                toast(context, "לחיצה ארוכה על מתכון מתחילה בחירה")
                            })
                        }
                    }
                },
            )
        },
        floatingActionButton = {
            if (!selecting) FloatingActionButton(onClick = onAdd) { Icon(Icons.Filled.Add, "מתכון חדש") }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("חיפוש") },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            // Small chips that wrap onto a few rows instead of one long scrolling line.
            FlowRow(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val labels = Tag.entries.map { it.label } + settings.customTags
                labels.forEach { label ->
                    TagChip(label, selected = label in filters) {
                        filters = if (label in filters) filters - label else filters + label
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            if (shown.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Image(painterResource(R.drawable.art_pot), null, Modifier.size(120.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (dishes.isEmpty()) "אין עדיין מתכונים. לחצו על + כדי להוסיף." else "לא נמצאו מתכונים",
                        textAlign = TextAlign.Center,
                    )
                }
                return@Column
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                items(shown, key = { it.id }) { dish ->
                    val isSelected = dish.id in selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    if (selecting) {
                                        selected = if (isSelected) selected - dish.id else selected + dish.id
                                    } else {
                                        onDish(dish.id)
                                    }
                                },
                                onLongClick = { selected = selected + dish.id },
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selecting) Checkbox(checked = isSelected, onCheckedChange = null)
                        Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp))) {
                            if (dish.image != null) {
                                DishImage(state.images, dish.image, 160, Modifier.fillMaxSize())
                            } else {
                                Image(painterResource(R.drawable.art_pot), null, Modifier.fillMaxSize().padding(4.dp))
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(dish.title, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                (listOf(dish.kashrut.label) + dish.tags.sortedBy { it.ordinal }.map { it.label } + dish.customTags)
                                    .joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    exporting?.let { toExport ->
        AlertDialog(
            onDismissRequest = { exporting = null },
            title = { Text("ייצוא ${toExport.size} מתכונים") },
            text = { Text("שליחה בוואטסאפ, במייל או לדרייב, או שמירה כקובץ בטלפון.") },
            confirmButton = {
                TextButton(onClick = {
                    exporting = null
                    scope.launch {
                        shareExport(context, state, toExport)
                        selected = emptySet()
                    }
                }) { Text("שיתוף") }
            },
            dismissButton = {
                TextButton(onClick = {
                    exporting = null
                    pendingSave = toExport
                    saveLauncher.launch(exportFileName())
                }) { Text("שמירה כקובץ") }
            },
        )
    }
}

/** A compact filter chip: smaller than the standard one so many tags fit in a few rows. */
@Composable
private fun TagChip(label: String, selected: Boolean, onClick: () -> Unit) {
    // A plain clickable Surface: the clickable overload would pad every chip to 48dp tall.
    androidx.compose.material3.Surface(
        modifier = Modifier.clip(RoundedCornerShape(14.dp)).combinedClickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

fun exportFileName() ="מתכונים-${LocalDate.now()}.json"

/** Writes the export to the app's cache and opens the share sheet for it. */
private suspend fun shareExport(context: Context, state: AppState, dishes: List<Dish>) {
    val uri: Uri? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() } // only the latest export is kept
            val file = File(dir, exportFileName())
            file.writeText(state.exportJson(dishes))
            FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        }.getOrNull()
    }
    if (uri == null) return toast(context, "הייצוא נכשל")
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/json")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "שיתוף מתכונים"))
}
