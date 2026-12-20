package com.yarongoldshtein.mamevashlim

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The logo's colours: deep pot green and gold on its cream.
val BrandGreen = Color(0xFF205E53)
val LeafGreen = Color(0xFF4E8F35)
val Gold = Color(0xFFE4A33B)
val MeatColor = Color(0xFFB5483A)
val DairyColor = Color(0xFF3B6FB8)
val ParveColor = Color(0xFF4E8F35)

private val Cream = Color(0xFFFAFAF8)
private val Ink = Color(0xFF1E2D2A)
private val InkSoft = Color(0xFF55655F)

val AppColors = lightColorScheme(
    primary = BrandGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD6EADE),
    onPrimaryContainer = Color(0xFF0E2E28),
    secondary = Color(0xFF9A6A14),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFBEACB),
    onSecondaryContainer = Color(0xFF3A2806),
    tertiary = LeafGreen,
    background = Cream,
    onBackground = Ink,
    surface = Cream,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEAF1EC),
    onSurfaceVariant = InkSoft,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF4F7F3),
    surfaceContainer = Color(0xFFEFF4F0),
    surfaceContainerHigh = Color(0xFFEAF1EC),
    surfaceContainerHighest = Color(0xFFE4EDE7),
    outline = Color(0xFF8FA39B),
    outlineVariant = Color(0xFFD3DFD8),
)

fun Kashrut.color(): Color = when (this) {
    Kashrut.MEAT -> MeatColor
    Kashrut.DAIRY -> DairyColor
    Kashrut.PARVE -> ParveColor
}

fun toast(context: Context, text: String) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

/** Opens a dish link in the browser. Only http(s) links are ever opened. */
fun openLink(context: Context, raw: String?) {
    val link = safeLink(raw) ?: return toast(context, "הקישור לא תקין")
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addCategory(Intent.CATEGORY_BROWSABLE))
    } catch (_: ActivityNotFoundException) {
        toast(context, "אין דפדפן במכשיר")
    }
}

/** A dish picture loaded off the main thread. */
@Composable
fun DishImage(images: Images, name: String?, maxSide: Int, modifier: Modifier, crop: Boolean = true) {
    var bitmap by remember(name) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(name) {
        bitmap = withContext(Dispatchers.IO) { images.load(name, maxSide)?.asImageBitmap() }
    }
    bitmap?.let {
        Image(
            bitmap = it,
            contentDescription = null,
            modifier = modifier,
            contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
        )
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, description: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, onValueChange = onChange, role = Role.Switch)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Plain-text menu for sharing (WhatsApp, email…). [occasions] maps each occasion to slot/title pairs. */
fun menuText(title: String, occasions: Map<Meal, List<Pair<Slot, String>>>): String = buildString {
    append(title).append("\n")
    for (meal in Meal.entries) {
        val items = occasions[meal] ?: continue
        append("\n").append(meal.label).append(":\n")
        for ((slot, dish) in items) append("• ").append(slot.label).append(": ").append(dish).append("\n")
    }
}.trimEnd()

fun currentMenuText(menu: CurrentMenu, dishes: List<Dish>): String {
    val byId = dishes.associateBy { it.id }
    return menuText("מה מבשלים בשבת?", menu.menus.mapValues { (_, m) ->
        m.items.mapNotNull { item -> byId[item.dishId]?.let { item.slot to it.title } }
    })
}

fun savedMenuText(menu: SavedMenu): String =
    menuText(menu.name, menu.menus.mapValues { (_, items) -> items.map { it.slot to it.title } })

fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "שיתוף התפריט"))
}

/** A row of "−  value  +" for a number in [range]. */
@Composable
fun Stepper(label: String, value: Int, range: IntRange, step: Int = 1, suffix: String = "", onChange: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        androidx.compose.material3.OutlinedButton(
            onClick = { onChange((value - step).coerceIn(range)) },
            enabled = value - step >= range.first,
        ) { Text("−") }
        Text(
            "$value$suffix",
            Modifier.width(56.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
        )
        androidx.compose.material3.OutlinedButton(
            onClick = { onChange((value + step).coerceIn(range)) },
            enabled = value + step <= range.last,
        ) { Text("+") }
    }
}
