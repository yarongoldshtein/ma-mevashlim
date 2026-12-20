package com.yarongoldshtein.mamevashlim

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/** A recipe read from a web page. */
data class ImportedRecipe(
    val title: String,
    val ingredients: List<String>,
    val steps: List<String>,
    val categories: List<String> = emptyList(),
    val keywords: List<String> = emptyList(),
    /** An http(s) link to the recipe's picture. */
    val image: String? = null,
) {
    /** The text for the "מצרכים ואופן ההכנה" box. */
    val text: String
        get() = buildList {
            if (ingredients.isNotEmpty()) add("מצרכים:\n" + ingredients.joinToString("\n") { "• $it" })
            if (steps.isNotEmpty()) add("אופן ההכנה:\n" + steps.mapIndexed { i, s -> "${i + 1}. $s" }.joinToString("\n"))
        }.joinToString("\n\n")
}

/** Tags and kashrut guessed from an imported recipe, for the user to check. */
data class Suggestion(val tags: Set<Tag>, val kashrut: Kashrut?)

/**
 * Reads a recipe from the schema.org "Recipe" data that most recipe sites publish in their pages.
 * Only http(s) is followed, with time and size limits; nothing is sent but the request for the page.
 */
object RecipeImport {
    private const val MAX_PAGE = 3_000_000
    private const val MAX_IMAGE = 8_000_000

    suspend fun fetch(link: String): ImportedRecipe? = withContext(Dispatchers.IO) {
        val (bytes, type, finalUrl) = download(link, MAX_PAGE) ?: return@withContext null
        val charset = Regex("charset=([\\w-]+)", RegexOption.IGNORE_CASE).find(type.orEmpty())?.groupValues?.get(1)
        val html = runCatching { String(bytes, charset(charset ?: "UTF-8")) }.getOrElse { String(bytes) }
        parse(html, finalUrl)
    }

    suspend fun fetchImage(link: String): ByteArray? = withContext(Dispatchers.IO) {
        download(link, MAX_IMAGE)?.first
    }

    /** Follows up to five redirects, each of them http(s) only. */
    private fun download(link: String, limit: Int): Triple<ByteArray, String?, String>? = runCatching {
        var url = safeLink(link) ?: return null
        repeat(6) {
            val connection = URL(url).openConnection() as HttpURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AppleWebKit/537.36 Mobile")
                connection.setRequestProperty("Accept-Language", "he,en;q=0.8")
                val code = connection.responseCode
                if (code in 300..399) {
                    val next = connection.getHeaderField("Location") ?: return null
                    url = safeLink(URI(url).resolve(next).toString()) ?: return null
                    return@repeat
                }
                if (code !in 200..299) return null
                val out = ByteArrayOutputStream()
                connection.inputStream.use { input ->
                    val buffer = ByteArray(16_384)
                    while (true) {
                        val n = input.read(buffer)
                        if (n < 0) break
                        out.write(buffer, 0, n)
                        if (out.size() > limit) return null
                    }
                }
                return Triple(out.toByteArray(), connection.contentType, url)
            } finally {
                connection.disconnect()
            }
        }
        null
    }.getOrNull()

    private val ldJson = Regex(
        "<script[^>]*type\\s*=\\s*[\"']application/ld\\+json[\"'][^>]*>(.*?)</script>",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    private val json = Json { isLenient = true; ignoreUnknownKeys = true }

    /** The first Recipe in the page's structured data, or null. [base] resolves a relative picture link. */
    fun parse(html: String, base: String? = null): ImportedRecipe? {
        for (block in ldJson.findAll(html)) {
            val root = runCatching { json.parseToJsonElement(block.groupValues[1].trim()) }.getOrNull() ?: continue
            val recipe = findRecipe(root) ?: continue
            val title = clean(recipe.string("name")) ?: continue
            val image = images(recipe["image"]).firstNotNullOfOrNull { raw ->
                val resolved = if (base != null) runCatching { URI(base).resolve(raw).toString() }.getOrNull() else raw
                safeLink(resolved)
            }
            return ImportedRecipe(
                title = title,
                ingredients = strings(recipe["recipeIngredient"] ?: recipe["ingredients"]).mapNotNull(::clean),
                steps = steps(recipe["recipeInstructions"]),
                categories = list(recipe["recipeCategory"]) + list(recipe["recipeCuisine"]),
                keywords = list(recipe["keywords"]),
                image = image,
            )
        }
        return null
    }

    private fun findRecipe(e: JsonElement?): JsonObject? = when (e) {
        is JsonArray -> e.firstNotNullOfOrNull(::findRecipe)
        is JsonObject -> if (isRecipe(e)) e else findRecipe(e["@graph"]) ?: findRecipe(e["mainEntity"])
        else -> null
    }

    private fun isRecipe(o: JsonObject) = strings(o["@type"]).any { it.equals("Recipe", ignoreCase = true) }

    private fun JsonObject.string(key: String) = (this[key] as? JsonPrimitive)?.content

    private fun strings(e: JsonElement?): List<String> = when (e) {
        is JsonPrimitive -> listOf(e.content)
        is JsonArray -> e.flatMap(::strings)
        else -> emptyList()
    }

    /** A category or keywords field: a list, or one comma-separated string. */
    private fun list(e: JsonElement?) = strings(e).flatMap { it.split(',') }.mapNotNull(::clean)

    private fun images(e: JsonElement?): List<String> = when (e) {
        is JsonPrimitive -> listOf(e.content)
        is JsonArray -> e.flatMap(::images)
        is JsonObject -> listOfNotNull(e.string("url") ?: e.string("contentUrl"))
        else -> emptyList()
    }

    /** A string, a list of strings, HowToStep objects, or HowToSection objects holding steps. */
    private fun steps(e: JsonElement?): List<String> = when (e) {
        is JsonPrimitive -> clean(e.content, keepLines = true)?.lines()?.mapNotNull { clean(it) } ?: emptyList()
        is JsonArray -> e.flatMap(::steps)
        is JsonObject -> {
            val inner = e["itemListElement"]
            if (inner != null) listOfNotNull(clean(e.string("name"))?.let { "$it:" }) + steps(inner)
            else listOfNotNull(clean(e.string("text") ?: e.string("name")))
        }
        else -> emptyList()
    }

    private val entities = mapOf("amp" to "&", "quot" to "\"", "apos" to "'", "lt" to "<", "gt" to ">", "nbsp" to " ")

    /** Removes HTML tags and entities and extra spaces; null when nothing is left. */
    fun clean(raw: String?, keepLines: Boolean = false): String? {
        raw ?: return null
        var s = raw.replace(Regex("<br\\s*/?>|</p>|</li>", RegexOption.IGNORE_CASE), "\n").replace(Regex("<[^>]+>"), "")
        s = Regex("&(#x[0-9a-fA-F]+|#\\d+|[a-zA-Z]+);").replace(s) { m ->
            val code = m.groupValues[1]
            when {
                code.startsWith("#x") -> code.drop(2).toIntOrNull(16)?.let { String(Character.toChars(it)) }
                code.startsWith("#") -> code.drop(1).toIntOrNull()?.let { String(Character.toChars(it)) }
                else -> entities[code.lowercase()]
            } ?: m.value
        }
        s = if (keepLines) s.lines().joinToString("\n") { it.replace(Regex("\\s+"), " ").trim() }.trim()
        else s.replace(Regex("\\s+"), " ").trim()
        return s.ifEmpty { null }
    }

    // ---- Suggestions ----

    private fun word(vararg forms: String) =
        Regex("(?<![א-תa-z])[ובהלמשכ]{0,2}(" + forms.joinToString("|") + ")(?![א-תa-z])", RegexOption.IGNORE_CASE)

    private val soup = word("מרק", "מרקים", "soup", "soups")
    private val salad = word("סלט", "סלטים", "salad", "salads")
    private val cake = word("עוגה", "עוגת", "עוגות", "cake", "cakes")
    private val treat = word("מאפינס", "מאפין", "פנקייק", "פנקייקים", "לביבות", "עוגיות", "בראוניז", "סופגניות",
        "muffins?", "pancakes?", "cookies?", "brownies?")
    private val main = word("עיקרית", "עיקריות", "עיקרי", "עיקריים", "main", "main course", "mains", "dinner", "entree")
    private val side = word("תוספת", "תוספות", "side", "side dish", "sides")
    private val winter = word("חורף", "חורפי", "חורפית", "winter")
    private val summer = word("קיץ", "קיצי", "קיצית", "summer")
    private val fish = word("דג", "דגים", "סלמון", "דניס", "לברק", "אמנון", "טונה", "בקלה", "מושט", "בורי", "פלמידה",
        "טילאפיה", "נסיכת הנילוס", "fish", "salmon", "tuna", "cod", "tilapia", "trout", "sea bass", "halibut")
    private val meat = word("בשר", "עוף", "עופות", "פרגית", "פרגיות", "שוקיים", "כרעיים", "כנפיים", "הודו", "אסאדו",
        "אנטריקוט", "כבש", "טלה", "עגל", "צלעות", "שייטל", "נקניק", "נקניקיות", "נקניקייה", "פסטרמה", "קבב", "כבד",
        "כבדי עוף", "beef", "chicken", "lamb", "turkey", "veal", "meat", "sausages?", "pastrami")
    private val dairy = word("חמאה", "גבינה", "גבינת", "גבינות", "שמנת", "חלב", "יוגורט", "צפתית", "פרמזן", "מוצרלה",
        "ריקוטה", "קוטג'", "מסקרפונה", "butter", "cheese", "cream", "milk", "yogh?urt", "parmesan", "mozzarella")

    /** Parve versions of meat and dairy words, removed from an ingredient before it is checked. */
    private val parve = listOf(
        Regex("(חלב|שמנת|חמאה|גבינה|גבינת|יוגורט)\\s+(מתוקה\\s+|לבישול\\s+)?(צמחי\\S*|סויה|שקדים|קוקוס|שיבולת\\s+שועל|שיבולת|אורז|טבעוני\\S*|פרווה|לא\\s+חלבי\\S*)"),
        Regex("(קרם|חלב|שמנת)\\s+קוקוס"),
        Regex("(בשר|עוף|נקניק\\S*|שניצל\\S*)\\s+(צמחי\\S*|טבעוני\\S*|סויה)"),
        Regex("(אבקת\\s+מרק(\\s+בטעם)?|בטעם|תחליף)\\s+(\\S+\\s+)?(עוף|בשר)"),
        Regex("(soy|almond|oat|coconut|rice|cashew|vegan|plant[- ]based|non[- ]dairy|dairy[- ]free)\\s+(milk|cream|butter|cheese|yogh?urt)", RegexOption.IGNORE_CASE),
        Regex("(peanut|almond|cocoa|nut|apple|cashew|shea)\\s+butter", RegexOption.IGNORE_CASE),
        Regex("(vegan|plant[- ]based|meatless)\\s+(meat|chicken|sausages?)", RegexOption.IGNORE_CASE),
        Regex("cream\\s+of\\s+tartar", RegexOption.IGNORE_CASE),
    )

    fun suggest(r: ImportedRecipe): Suggestion {
        val hints = (r.categories + r.keywords).joinToString(" , ")
        val named = r.title + " , " + hints
        val tags = buildSet {
            if (soup.containsMatchIn(named)) add(Tag.SOUP)
            if (salad.containsMatchIn(named)) add(Tag.SALAD)
            if (treat.containsMatchIn(named)) add(Tag.TREAT)
            else if (cake.containsMatchIn(named)) add(Tag.CAKE)
            if (main.containsMatchIn(hints)) add(Tag.MAIN)
            if (side.containsMatchIn(hints)) add(Tag.SIDE)
            if (winter.containsMatchIn(hints)) add(Tag.WINTER)
            if (summer.containsMatchIn(hints)) add(Tag.SUMMER)
            if (fish.containsMatchIn(r.title) || r.ingredients.any { fish.containsMatchIn(it) }) add(Tag.FISH)
        }
        val checked = r.ingredients.map { line -> parve.fold(line) { s, p -> p.replace(s, " ") } }
        val hasMeat = checked.any { meat.containsMatchIn(it) }
        val hasDairy = checked.any { dairy.containsMatchIn(it) }
        val kashrut = when {
            hasMeat && hasDairy -> null // never both: leave it to the user
            hasMeat -> Kashrut.MEAT
            hasDairy -> Kashrut.DAIRY
            else -> null
        }
        return Suggestion(tags, kashrut)
    }
}
