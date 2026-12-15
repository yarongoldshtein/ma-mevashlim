package com.yarongoldshtein.mamevashlim

import kotlinx.serialization.Serializable
import java.net.URI

/** Built-in tags. The drawing rules use these; users may add free-text tags as well. */
@Serializable
enum class Tag(val label: String) {
    FRIDAY_DINNER("ערב שישי"),
    SHABBAT_LUNCH("שבת בצהריים"),
    MAIN("עיקרית"),
    SIDE("תוספת"),
    SALAD("סלט"),
    SOUP("מרק"),
    CAKE("עוגה"),
    /** Something baked or fried for the children (pancakes, muffins…). */
    TREAT("מאפים לילדים"),
    KIDS("מתאים לילדים"),
    FISH("דגים"),
    WINTER("חורפי"),
    SUMMER("קיצי"),
}

@Serializable
enum class Kashrut(val label: String) {
    MEAT("בשרי"),
    DAIRY("חלבי"),
    PARVE("פרווה"),
}

@Serializable
data class Dish(
    val id: String,
    val title: String,
    val tags: Set<Tag> = emptySet(),
    val customTags: List<String> = emptyList(),
    val kashrut: Kashrut = Kashrut.PARVE,
    /** Free text: description, ingredients and preparation. */
    val text: String = "",
    /** An http(s) link that opens in the browser. */
    val link: String? = null,
    /** File name of the dish's picture inside the app's private images folder. */
    val image: String? = null,
) {
    val isFish: Boolean get() = Tag.FISH in tags
}

/** The two Shabbat meals, plus the separate weekend baking (cake and a kids' treat). */
@Serializable
enum class Meal(val label: String, val tag: Tag?) {
    FRIDAY_DINNER("ליל שישי", Tag.FRIDAY_DINNER),
    SHABBAT_LUNCH("שבת בצהריים", Tag.SHABBAT_LUNCH),
    BAKING("מאפים לשבת", null),
    ;

    val isBaking: Boolean get() = this == BAKING
}

/** A place in a meal that one dish fills. */
@Serializable
enum class Slot(val label: String) {
    MAIN("עיקרית"),
    KIDS("לילדים"),
    SOUP("מרק"),
    SIDE("תוספת"),
    SALAD("סלט"),
    CAKE("עוגה"),
    TREAT("מאפה לילדים"),
}

/** What a meal's main dishes must be, set per meal in Settings (e.g. fish on Friday night). */
@Serializable
enum class MainType(val label: String) {
    ANY("ללא הגבלה"),
    FISH("דגים"),
    MEAT("בשרי"),
    DAIRY("חלבי"),
    VEGETARIAN("צמחוני"),
}

/** Only main dishes are restricted by [type]; other slots follow the kashrut rules. */
fun Dish.fitsMainType(slot: Slot, type: MainType): Boolean = slot != Slot.MAIN || when (type) {
    MainType.ANY -> true
    MainType.FISH -> isFish
    MainType.MEAT -> kashrut == Kashrut.MEAT
    MainType.DAIRY -> kashrut == Kashrut.DAIRY
    MainType.VEGETARIAN -> kashrut != Kashrut.MEAT && !isFish
}

/**
 * Whether a dish may be anywhere in a meal of [type]: a fish meal has no meat, a meat meal
 * no fish or dairy, a dairy meal no meat, a vegetarian meal no meat or fish.
 */
fun Dish.fitsMealType(type: MainType): Boolean = when (type) {
    MainType.ANY -> true
    MainType.FISH -> kashrut != Kashrut.MEAT
    MainType.MEAT -> !isFish && kashrut != Kashrut.DAIRY
    MainType.DAIRY -> kashrut != Kashrut.MEAT
    MainType.VEGETARIAN -> kashrut != Kashrut.MEAT && !isFish
}

/** Meat and dairy never meet, and neither do fish and meat. */
fun compatible(a: Dish, b: Dish): Boolean {
    val meatAndDairy = (a.kashrut == Kashrut.MEAT && b.kashrut == Kashrut.DAIRY) ||
        (a.kashrut == Kashrut.DAIRY && b.kashrut == Kashrut.MEAT)
    val fishAndMeat = (a.isFish && b.kashrut == Kashrut.MEAT) || (b.isFish && a.kashrut == Kashrut.MEAT)
    return !meatAndDairy && !fishAndMeat
}

/** Whether [this] dish may fill [slot]. Kids' dishes are kid-friendly mains or sides. */
fun Dish.fits(slot: Slot): Boolean = when (slot) {
    Slot.MAIN -> Tag.MAIN in tags
    Slot.KIDS -> Tag.KIDS in tags && (Tag.MAIN in tags || Tag.SIDE in tags)
    Slot.SOUP -> Tag.SOUP in tags
    Slot.SIDE -> Tag.SIDE in tags
    Slot.SALAD -> Tag.SALAD in tags
    Slot.CAKE -> Tag.CAKE in tags
    Slot.TREAT -> Tag.TREAT in tags
}

/** A dish tagged for neither meal suits both. Baking ignores meal tags. */
fun Dish.fits(meal: Meal): Boolean {
    val mealTag = meal.tag ?: return true
    val tagged = Tag.FRIDAY_DINNER in tags || Tag.SHABBAT_LUNCH in tags
    return !tagged || mealTag in tags
}

/**
 * Returns a safe http(s) link, or null. A bare "www.example.com" gets "https://".
 * Anything else (javascript:, file:, intent:, no host…) is rejected.
 */
fun safeLink(raw: String?): String? {
    val text = raw?.trim().orEmpty()
    if (text.isEmpty() || text.length > 2_000) return null
    val withScheme = if ("://" in text) text else "https://$text"
    val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return null
    if (uri.host.isNullOrBlank() || " " in text) return null
    return withScheme
}
