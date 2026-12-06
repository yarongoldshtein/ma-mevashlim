package com.yarongoldshtein.mamevashlim

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun savedDate(millis: Long) = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.ROOT).format(Date(millis))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedListScreen(state: AppState, onBack: () -> Unit, onOpen: (String) -> Unit) {
    val saved by state.saved.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("תפריטים קודמים") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה") } },
            )
        },
    ) { padding ->
        if (saved.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(padding).padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Image(painterResource(R.drawable.art_pot), null, Modifier.size(110.dp))
                Spacer(Modifier.height(12.dp))
                Text("עדיין אין תפריטים שמורים. בדף התפריט לוחצים על \"שמירה\".", textAlign = TextAlign.Center)
            }
            return@Scaffold
        }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            items(saved, key = { it.name }) { menu ->
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(menu.name) }.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(menu.name, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            Meal.entries.filter { it in menu.menus }.joinToString(" · ") { it.label } +
                                " · נשמר " + savedDate(menu.savedAtMillis),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                HorizontalDivider()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedMenuScreen(state: AppState, name: String, onBack: () -> Unit, onDish: (String) -> Unit, onUse: () -> Unit) {
    val context = LocalContext.current
    val saved by state.saved.collectAsState()
    val dishes by state.dishes.collectAsState()
    val menu = saved.firstOrNull { it.name == name }
    var confirmDelete by remember { mutableStateOf(false) }
    val existing = dishes.map { it.id }.toSet()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(menu?.name.orEmpty(), maxLines = 1) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה") } },
                actions = {
                    if (menu != null) {
                        IconButton(onClick = { shareText(context, savedMenuText(menu)) }) { Icon(Icons.Filled.Share, "שיתוף") }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "מחיקה") }
                    }
                },
            )
        },
        bottomBar = {
            if (menu != null) {
                Button(
                    onClick = {
                        state.useSaved(menu.name)
                        onUse()
                    },
                    modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp),
                ) { Text("שימוש בתפריט הזה") }
            }
        },
    ) { padding ->
        if (menu == null) {
            Text("התפריט נמחק", Modifier.padding(padding).padding(16.dp))
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("נשמר " + savedDate(menu.savedAtMillis), color = MaterialTheme.colorScheme.onSurfaceVariant)
            for (meal in Meal.entries.filter { it in menu.menus }) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(meal.art()), null, Modifier.size(32.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(meal.label, style = MaterialTheme.typography.titleMedium)
                        }
                        for (item in menu.menus.getValue(meal)) {
                            val stillThere = item.dishId in existing
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = stillThere) { onDish(item.dishId) }
                                    .padding(vertical = 6.dp),
                            ) {
                                Text(
                                    item.slot.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.width(60.dp),
                                )
                                Text(
                                    item.title + if (stillThere) "" else " (נמחק מהמתכונים)",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = if (stillThere) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete && menu != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("למחוק את \"${menu.name}\"?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    state.deleteSaved(menu.name)
                    onBack()
                }) { Text("מחיקה", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("ביטול") } },
        )
    }
}
