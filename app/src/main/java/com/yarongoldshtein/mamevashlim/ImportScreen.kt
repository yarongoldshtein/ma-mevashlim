package com.yarongoldshtein.mamevashlim

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Preview of a recipe file: pick which dishes to add. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportScreen(
    state: AppState,
    incoming: List<IncomingDish>,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val existing = state.dishes.value
    // Dishes already in the app, identical, are listed but not selectable.
    val duplicate = remember(incoming) { incoming.map { Transfer.resolve(existing, it.dish) == null } }
    var chosen by remember(incoming) { mutableStateOf(incoming.indices.filter { !duplicate[it] }.toSet()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ייבוא מתכונים") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה") }
                },
            )
        },
        bottomBar = {
            Button(
                enabled = chosen.isNotEmpty(),
                onClick = {
                    val added = state.import(chosen.sorted().map { incoming[it] })
                    toast(context, "נוספו $added מתכונים")
                    onDone()
                },
                modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp).height(52.dp),
            ) { Text("הוספת ${chosen.size} מתכונים") }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "בקובץ ${incoming.size} מתכונים. סמנו את אלה שתרצו להוסיף.",
                modifier = Modifier.padding(16.dp),
            )
            LazyColumn {
                itemsIndexed(incoming) { index, item ->
                    val isDuplicate = duplicate[index]
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isDuplicate) {
                                chosen = if (index in chosen) chosen - index else chosen + index
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = index in chosen, onCheckedChange = null, enabled = !isDuplicate)
                        Column {
                            Text(item.dish.title, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                if (isDuplicate) "כבר קיים אצלך" else item.dish.tags.sortedBy { it.ordinal }
                                    .joinToString(" · ") { it.label },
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
}
