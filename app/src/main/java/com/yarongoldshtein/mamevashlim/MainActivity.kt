package com.yarongoldshtein.mamevashlim

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

sealed interface Screen {
    data object Welcome : Screen
    /** The start screen: which occasions need a menu. */
    data object Occasions : Screen
    data class Quantities(val occasions: Set<Meal>, val editing: Boolean) : Screen
    data object Menu : Screen
    data object Saved : Screen
    data class SavedMenu(val name: String) : Screen
    data object Recipes : Screen
    data object Settings : Screen
    data class Detail(val id: String) : Screen
    data class Edit(val id: String?) : Screen
    class Import(val dishes: List<IncomingDish>) : Screen
}

class MainActivity : ComponentActivity() {
    /** A recipe file opened from WhatsApp, Drive, Files… */
    private val incomingFile = MutableStateFlow<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) takeFile(intent)
        val state = AppState.get(this)
        setContent {
            MaterialTheme(colorScheme = AppColors) {
                // The app is in Hebrew, so lay it out right-to-left on any phone language.
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    App(state, incomingFile)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeFile(intent)
    }

    private fun takeFile(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) incomingFile.value = intent.data
    }
}

/** Reads a recipe file, at most [MAX_IMPORT_BYTES] + 1 bytes, and checks it. */
suspend fun readImport(context: Context, uri: Uri): ImportResult = withContext(Dispatchers.IO) {
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MAX_IMPORT_BYTES) return@runCatching ImportResult.Failed(ImportError.TOO_LARGE)
            }
            Transfer.parse(out.toByteArray())
        }
    }.getOrNull() ?: ImportResult.Failed(ImportError.NOT_A_RECIPE_FILE)
}

fun importErrorText(error: ImportError) = when (error) {
    ImportError.TOO_LARGE -> "הקובץ גדול מדי (מעל 20MB)"
    ImportError.NOT_A_RECIPE_FILE -> "זה לא קובץ מתכונים של מה מבשלים"
    ImportError.EMPTY -> "אין מתכונים בקובץ"
}

@Composable
fun App(state: AppState, incomingFile: MutableStateFlow<Uri?>) {
    val context = LocalContext.current
    val stack = remember {
        mutableStateListOf<Screen>(if (state.settings.value.welcomeSeen) Screen.Occasions else Screen.Welcome)
    }
    fun go(screen: Screen) = stack.add(screen)
    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
    fun replaceTop(screen: Screen) {
        stack.removeAt(stack.lastIndex)
        stack.add(screen)
    }

    val file by incomingFile.collectAsState()
    LaunchedEffect(file) {
        val uri = file ?: return@LaunchedEffect
        incomingFile.value = null
        when (val result = readImport(context, uri)) {
            is ImportResult.Ok -> go(Screen.Import(result.dishes))
            is ImportResult.Failed -> toast(context, importErrorText(result.reason))
        }
    }

    BackHandler(enabled = stack.size > 1) { back() }

    when (val screen = stack.last()) {
        Screen.Welcome -> WelcomeScreen(onDone = {
            state.updateSettings { it.copy(welcomeSeen = true) }
            replaceTop(Screen.Occasions)
        })
        Screen.Occasions -> OccasionsScreen(
            state = state,
            onNext = { go(Screen.Quantities(it, editing = false)) },
            onContinue = { go(Screen.Menu) },
            onRecipes = { go(Screen.Recipes) },
            onSaved = { go(Screen.Saved) },
            onSettings = { go(Screen.Settings) },
        )
        is Screen.Quantities -> QuantitiesScreen(
            state = state,
            occasions = screen.occasions,
            editing = screen.editing,
            onBack = ::back,
            // A new menu replaces this screen; editing returns to the menu it came from.
            onDone = { if (screen.editing) back() else replaceTop(Screen.Menu) },
        )
        Screen.Menu -> MenuScreen(
            state = state,
            onBack = ::back,
            onDish = { go(Screen.Detail(it)) },
            onEditQuantities = {
                val occasions = state.current.value?.setup?.occasions ?: Meal.entries.toSet()
                go(Screen.Quantities(occasions, editing = true))
            },
            onSaved = { go(Screen.Saved) },
            onRecipes = { go(Screen.Recipes) },
            onSettings = { go(Screen.Settings) },
        )
        Screen.Saved -> SavedListScreen(state = state, onBack = ::back, onOpen = { go(Screen.SavedMenu(it)) })
        is Screen.SavedMenu -> SavedMenuScreen(
            state = state,
            name = screen.name,
            onBack = ::back,
            onDish = { go(Screen.Detail(it)) },
            onUse = {
                // Back to the start screen, then on to the menu.
                while (stack.size > 1) stack.removeAt(stack.lastIndex)
                go(Screen.Menu)
            },
        )
        Screen.Recipes -> RecipesScreen(
            state = state,
            onBack = ::back,
            onDish = { go(Screen.Detail(it)) },
            onAdd = { go(Screen.Edit(null)) },
            onImport = { go(Screen.Import(it)) },
        )
        Screen.Settings -> SettingsScreen(state = state, onBack = ::back)
        is Screen.Detail -> DishScreen(
            state = state,
            id = screen.id,
            onBack = ::back,
            onEdit = { go(Screen.Edit(screen.id)) },
        )
        is Screen.Edit -> EditDishScreen(
            state = state,
            id = screen.id,
            onDone = { saved ->
                back()
                if (screen.id == null && saved != null) go(Screen.Detail(saved.id))
            },
        )
        is Screen.Import -> ImportScreen(
            state = state,
            incoming = screen.dishes,
            onBack = ::back,
            onDone = {
                back()
                if (stack.last() != Screen.Recipes) go(Screen.Recipes)
            },
        )
    }
}
