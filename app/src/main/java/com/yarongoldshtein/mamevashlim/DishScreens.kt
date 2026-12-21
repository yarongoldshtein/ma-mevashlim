package com.yarongoldshtein.mamevashlim

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DishScreen(state: AppState, id: String, onBack: () -> Unit, onEdit: () -> Unit) {
    val context = LocalContext.current
    val dishes by state.dishes.collectAsState()
    val dish = dishes.firstOrNull { it.id == id }
    var confirmDelete by remember { mutableStateOf(false) }
    var fullImage by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "חזרה") }
                },
                actions = {
                    if (dish != null) {
                        IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, "עריכה") }
                        IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "מחיקה") }
                    }
                },
            )
        },
    ) { padding ->
        if (dish == null) {
            Text("המתכון נמחק", Modifier.padding(padding).padding(16.dp))
            return@Scaffold
        }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            if (dish.image != null) {
                DishImage(
                    state.images, dish.image, 1200,
                    Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(16.dp)).clickable { fullImage = true },
                )
                Spacer(Modifier.height(12.dp))
            }
            Text(dish.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssistChip(onClick = {}, label = { Text(dish.kashrut.label, color = dish.kashrut.color()) })
                dish.tags.sortedBy { it.ordinal }.forEach { AssistChip(onClick = {}, label = { Text(it.label) }) }
                dish.customTags.forEach { AssistChip(onClick = {}, label = { Text(it) }) }
            }
            if (dish.link != null) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { openLink(context, dish.link) }) { Text("פתיחת המתכון בדפדפן") }
            }
            if (dish.text.isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                SelectionContainer { Text(dish.text, style = MaterialTheme.typography.bodyLarge) }
            }
        }
    }

    if (confirmDelete && dish != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("למחוק את \"${dish.title}\"?") },
            text = { Text("אי אפשר לבטל את המחיקה.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    state.delete(dish.id)
                    onBack()
                }) { Text("מחיקה", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("ביטול") } },
        )
    }

    if (fullImage && dish?.image != null) {
        Dialog(onDismissRequest = { fullImage = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().clickable { fullImage = false }) {
                DishImage(state.images, dish.image, 2400, Modifier.fillMaxSize(), crop = false)
                IconButton(onClick = { fullImage = false }, modifier = Modifier.padding(16.dp)) {
                    Icon(Icons.Filled.Close, "סגירה", tint = Color.White)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditDishScreen(state: AppState, id: String?, onDone: (Dish?) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val original = remember(id) { id?.let { state.dish(it) } }
    var title by rememberSaveable { mutableStateOf(original?.title.orEmpty()) }
    var text by rememberSaveable { mutableStateOf(original?.text.orEmpty()) }
    var link by rememberSaveable { mutableStateOf(original?.link.orEmpty()) }
    var kashrut by rememberSaveable { mutableStateOf(original?.kashrut ?: Kashrut.PARVE) }
    var tags by remember { mutableStateOf(original?.tags ?: emptySet()) }
    var customTags by remember { mutableStateOf(original?.customTags ?: emptyList()) }
    val allCustomTags = state.settings.collectAsState().value.customTags
    var newTag by rememberSaveable { mutableStateOf("") }
    var image by rememberSaveable { mutableStateOf(original?.image) }
    var titleError by remember { mutableStateOf(false) }
    var linkError by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var kashrutGuessed by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<ImportedRecipe?>(null) }

    /** A picture added in this session but not saved is removed again. */
    fun discardNewImage() {
        if (image != null && image != original?.image) state.images.delete(image)
    }

    fun cancel() {
        discardNewImage()
        onDone(null)
    }
    BackHandler { cancel() }

    /** Fills the form from a recipe read from the link: the name only if empty, tags added, kashrut if clear. */
    fun applyImport(r: ImportedRecipe) {
        if (title.isBlank()) title = r.title.take(200)
        text = r.text.take(20_000)
        val suggestion = RecipeImport.suggest(r)
        tags = tags + suggestion.tags
        suggestion.kashrut?.let {
            kashrut = it
            kashrutGuessed = true
        }
        val picture = r.image
        if (image == null && picture != null) {
            scope.launch {
                val bytes = RecipeImport.fetchImage(picture) ?: return@launch
                val saved = withContext(Dispatchers.IO) { state.images.saveFromBytes(bytes) } ?: return@launch
                if (image == null) image = saved else state.images.delete(saved)
            }
        }
        toast(context, "המתכון נשאב. כדאי לבדוק את התגיות והכשרות")
    }

    fun importFromLink() {
        val clean = safeLink(link)
        linkError = clean == null
        if (clean == null) return
        importing = true
        scope.launch {
            val result = RecipeImport.fetch(clean)
            importing = false
            when (result) {
                Fetched.PageFailed -> toast(context, "לא הצלחתי לטעון את הדף")
                Fetched.NoRecipe -> toast(context, "לא מצאתי מתכון בדף")
                is Fetched.Found -> if (text.isBlank()) applyImport(result.recipe) else pendingImport = result.recipe
            }
        }
    }

    pendingImport?.let { r ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("להחליף את הטקסט?") },
            text = { Text("במתכון כבר יש מצרכים ואופן הכנה. המתכון מהקישור יחליף אותם.") },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    applyImport(r)
                }) { Text("החלפה") }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text("ביטול") } },
        )
    }

    fun useImage(uri: Uri?) {
        uri ?: return
        scope.launch {
            val saved = withContext(Dispatchers.IO) { state.images.saveFromUri(uri) }
            if (saved == null) return@launch toast(context, "לא הצלחתי לקרוא את התמונה")
            discardNewImage()
            image = saved
        }
    }
    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { useImage(it) }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) useImage(cameraUri)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (original == null) "מתכון חדש" else "עריכת מתכון") },
                navigationIcon = { IconButton(onClick = ::cancel) { Icon(Icons.Filled.Close, "ביטול") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it.take(200) },
                label = { Text("שם המנה") },
                isError = titleError,
                supportingText = if (titleError) ({ Text("צריך שם למנה") }) else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text("כשרות", style = MaterialTheme.typography.titleSmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Kashrut.entries.forEach { k ->
                    FilterChip(selected = kashrut == k, onClick = {
                        kashrut = k
                        kashrutGuessed = false
                    }, label = { Text(k.label) })
                }
            }
            if (kashrutGuessed) {
                Text(
                    "נבחר לפי המצרכים, כדאי לבדוק",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            Text("תגיות", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tag.entries.forEach { tag ->
                    FilterChip(
                        selected = tag in tags,
                        onClick = { tags = if (tag in tags) tags - tag else tags + tag },
                        label = { Text(tag.label) },
                    )
                }
                // The user's own tags (managed in Settings), plus any on this dish that aren't listed.
                (allCustomTags + customTags).distinct().forEach { custom ->
                    FilterChip(
                        selected = custom in customTags,
                        onClick = { customTags = if (custom in customTags) customTags - custom else customTags + custom },
                        label = { Text(custom) },
                    )
                }
            }
            Row {
                OutlinedTextField(
                    value = newTag,
                    onValueChange = { newTag = it.take(30) },
                    label = { Text("תגית משלך") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                TextButton(
                    enabled = newTag.isNotBlank(),
                    onClick = {
                        val t = newTag.trim()
                        if (t !in customTags && Tag.entries.none { it.label == t }) customTags = customTags + t
                        newTag = ""
                    },
                ) { Text("הוספה") }
            }

            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(20_000) },
                label = { Text("מצרכים ואופן ההכנה") },
                minLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = link,
                onValueChange = { link = it.take(2_000) },
                label = { Text("קישור למתכון (לא חובה)") },
                trailingIcon = if (link.isNotEmpty()) ({
                    IconButton(onClick = {
                        link = ""
                        linkError = false
                    }) { Icon(Icons.Filled.Close, "ניקוי הקישור") }
                }) else null,
                isError = linkError,
                supportingText = if (linkError) ({ Text("קישור צריך להתחיל ב-http או https") }) else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (link.isNotBlank()) {
                OutlinedButton(onClick = ::importFromLink, enabled = !importing) {
                    if (importing) {
                        androidx.compose.material3.CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (importing) "שואב את המתכון…" else "שאיבת המתכון מהקישור")
                }
            }

            Text("תמונה", style = MaterialTheme.typography.titleSmall)
            if (image != null) {
                DishImage(state.images, image, 1200, Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(16.dp)))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("מהגלריה") }
                OutlinedButton(onClick = {
                    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                    val file = File(dir, "photo.jpg")
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                    cameraUri = uri
                    runCatching { takePhoto.launch(uri) }.onFailure { toast(context, "אין מצלמה זמינה") }
                }) { Text("צילום") }
                if (image != null) {
                    TextButton(onClick = {
                        discardNewImage()
                        image = null
                    }) { Text("הסרה") }
                }
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = {
                    val cleanLink = if (link.isBlank()) null else safeLink(link)
                    titleError = title.isBlank()
                    linkError = link.isNotBlank() && cleanLink == null
                    if (titleError || linkError) {
                        toast(context, if (titleError) "חסר שם למתכון" else "הקישור לא תקין")
                        return@Button
                    }
                    val saved = state.save(
                        Dish(
                            id = original?.id.orEmpty(),
                            title = title.trim(),
                            tags = tags,
                            customTags = customTags,
                            kashrut = kashrut,
                            text = text.trim(),
                            link = cleanLink,
                            image = image,
                        )
                    )
                    onDone(saved)
                },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) { Text("שמירה", fontSize = 18.sp) }
            Button(
                onClick = ::cancel,
                modifier = Modifier.fillMaxWidth(),
                colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            ) { Text("ביטול") }
        }
    }
}
