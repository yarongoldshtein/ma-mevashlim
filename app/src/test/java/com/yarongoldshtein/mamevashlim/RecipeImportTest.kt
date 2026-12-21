package com.yarongoldshtein.mamevashlim

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading a recipe from a page's structured data, and the tags and kashrut it suggests. */
class RecipeImportTest {
    private fun page(json: String) = """<html><head><title>x</title>
        <script type="application/ld+json">{"@type":"WebSite","name":"site"}</script>
        <script type="application/ld+json">$json</script></head><body>…</body></html>"""

    private fun recipe(
        title: String = "מנה",
        ingredients: List<String> = emptyList(),
        categories: List<String> = emptyList(),
        keywords: List<String> = emptyList(),
    ) = ImportedRecipe(title, ingredients, emptyList(), categories, keywords)

    @Test
    fun readsARecipeWithStepsAndSections() {
        val r = RecipeImport.parse(
            page(
                """{"@context":"https://schema.org","@graph":[{"@type":"Article"},{"@type":["Recipe"],
                "name":"עוגת שוקולד &amp; אגוזים","image":[{"@type":"ImageObject","url":"/img/cake.jpg"}],
                "recipeIngredient":["2 ביצים","<b>1 כוס</b> קמח"],
                "recipeCategory":"עוגות, קינוחים","keywords":["חורף"],
                "recipeInstructions":[{"@type":"HowToSection","name":"הבצק","itemListElement":[
                  {"@type":"HowToStep","text":"מערבבים."},{"@type":"HowToStep","text":"אופים."}]}]}]}"""
            ),
            "https://example.com/recipes/1",
        )!!
        assertEquals("עוגת שוקולד & אגוזים", r.title)
        assertEquals(listOf("2 ביצים", "1 כוס קמח"), r.ingredients)
        assertEquals(listOf("הבצק:", "מערבבים.", "אופים."), r.steps)
        assertEquals(listOf("עוגות", "קינוחים"), r.categories)
        assertEquals("https://example.com/img/cake.jpg", r.image)
        assertEquals(
            "מצרכים:\n• 2 ביצים\n• 1 כוס קמח\n\nאופן ההכנה:\n1. הבצק:\n2. מערבבים.\n3. אופים.",
            r.text,
        )
    }

    @Test
    fun instructionsAsOneStringAndAPlainImage() {
        val r = RecipeImport.parse(
            page("""[{"@type":"Recipe","name":"Soup","image":"https://x.com/a.jpg","recipeInstructions":"Boil.<br>Serve."}]""")
        )!!
        assertEquals(listOf("Boil.", "Serve."), r.steps)
        assertEquals("https://x.com/a.jpg", r.image)
    }

    @Test
    fun noRecipeOnThePage() {
        assertNull(RecipeImport.parse(page("""{"@type":"Article","name":"חדשות"}""")))
        assertNull(RecipeImport.parse("<html>אין כאן כלום</html>"))
        assertNull(RecipeImport.parse(page("""{ broken json""")))
    }

    @Test
    fun withoutRecipeDataTheTextUnderTheHeadings() {
        val html = """<html><head>
            <meta property="og:title" content="שלוליות גבינה - האתר">
            <meta property="og:image" content="/img/a.jpg">
            <script>var x = "רכיבים";</script></head><body>
            <nav><a>ראשי</a><a>מתכונים</a></nav>
            <h1>שלוליות גבינה</h1>
            <h4>רכיבים</h4>
            <ul><li>3 כפות גבינה לבנה</li><li>1 ביצה</li><li>קורט&nbsp;מלח</li></ul>
            <h4>אופן ההכנה</h4>
            <p>מערבבים את החומרים.</p><p>מטגנים במחבת.</p>
            <button>שמירה</button>
            <p>בתאבון!</p><h3>מתכונים נוספים</h3><p>עוגה</p>
            </body></html>"""
        val r = RecipeImport.parse(html, "https://site.co.il/recipe/1")!!
        assertEquals("שלוליות גבינה", r.title)
        assertEquals(listOf("3 כפות גבינה לבנה", "1 ביצה", "קורט מלח"), r.ingredients)
        assertEquals(listOf("מערבבים את החומרים.", "מטגנים במחבת."), r.steps)
        assertEquals("https://site.co.il/img/a.jpg", r.image)
        assertEquals(Kashrut.DAIRY, RecipeImport.suggest(r).kashrut)
    }

    @Test
    fun theStepsStopAtAMenuOfShortLines() {
        val html = """<title>פנקייק | אתר</title><h2>מצרכים:</h2><p>2 ביצים</p>
            <h2>הוראות הכנה</h2><p>מערבבים הכל ומטגנים.</p><div>back</div><div>bottom of page</div>"""
        val r = RecipeImport.parse(html)!!
        assertEquals("פנקייק", r.title)
        assertEquals(listOf("מערבבים הכל ומטגנים."), r.steps)
    }

    @Test
    fun noHeadingsNoRecipe() {
        assertNull(RecipeImport.parse("<title>חדשות</title><h2>רכיבים</h2><p>בלי הכנה</p>"))
    }

    @Test
    fun aPictureLinkThatIsNotHttpIsDropped() {
        val r = RecipeImport.parse(page("""{"@type":"Recipe","name":"x","image":"javascript:alert(1)"}"""))!!
        assertNull(r.image)
    }

    @Test
    fun dishTypesFromTheNameAndCategories() {
        assertEquals(setOf(Tag.SOUP), RecipeImport.suggest(recipe("מרק עדשים כתומות")).tags)
        assertEquals(setOf(Tag.SALAD), RecipeImport.suggest(recipe("סלט כרוב")).tags)
        assertEquals(setOf(Tag.CAKE), RecipeImport.suggest(recipe("עוגת גבינה")).tags)
        assertEquals(setOf(Tag.TREAT), RecipeImport.suggest(recipe("עוגיות חמאה")).tags)
        assertEquals(setOf(Tag.MAIN), RecipeImport.suggest(recipe("פשטידה", categories = listOf("מנות עיקריות"))).tags)
        assertEquals(setOf(Tag.SIDE), RecipeImport.suggest(recipe("אורז", categories = listOf("תוספות"))).tags)
        assertEquals(setOf(Tag.WINTER), RecipeImport.suggest(recipe("x", keywords = listOf("חורפי"))).tags)
        // A season or a meal course in the name alone is not a tag.
        assertEquals(emptySet<Tag>(), RecipeImport.suggest(recipe("סלסת קיץ עיקרית")).tags - Tag.SALAD)
    }

    @Test
    fun fishFromTheNameOrIngredients() {
        assertTrue(Tag.FISH in RecipeImport.suggest(recipe("פילה סלמון בתנור")).tags)
        assertTrue(Tag.FISH in RecipeImport.suggest(recipe("x", listOf("4 נתחי דניס"))).tags)
        // דגנים is grains, not fish.
        assertTrue(Tag.FISH !in RecipeImport.suggest(recipe("x", listOf("כוס דגנים"))).tags)
    }

    @Test
    fun kashrutFromTheIngredients() {
        fun k(vararg lines: String) = RecipeImport.suggest(recipe(ingredients = lines.toList())).kashrut
        assertEquals(Kashrut.MEAT, k("1 ק\"ג חזה עוף", "רוטב סויה"))
        assertEquals(Kashrut.MEAT, k("500 גרם בשר טחון"))
        assertEquals(Kashrut.DAIRY, k("100 גרם חמאה"))
        assertEquals(Kashrut.DAIRY, k("1 מיכל שמנת מתוקה"))
        assertEquals(Kashrut.DAIRY, k("כוס חלב"))
        assertEquals(Kashrut.DAIRY, k("1 cup milk"))
        // Nothing clear: the user's choice stays.
        assertNull(k("2 ביצים", "כוס קמח"))
        // Both meat and dairy: no guess.
        assertNull(k("חזה עוף", "גבינה צהובה"))
    }

    @Test
    fun parveVersionsAreNotMeatOrDairy() {
        fun k(vararg lines: String) = RecipeImport.suggest(recipe(ingredients = lines.toList())).kashrut
        assertNull(k("חלבון של ביצה אחת"))
        assertNull(k("כוס חלב סויה"))
        assertNull(k("כוס חלב שקדים"))
        assertNull(k("מיכל שמנת מתוקה צמחית"))
        assertNull(k("100 גרם חמאה צמחית"))
        assertNull(k("פחית חלב קוקוס"))
        assertNull(k("2 כפות חמאת בוטנים"))
        assertNull(k("כף אבקת מרק בטעם עוף"))
        assertNull(k("כף אבקת מרק עוף"))
        assertNull(k("200 גרם בשר צמחי"))
        assertNull(k("1 cup almond milk", "2 tbsp peanut butter", "1 tsp cream of tartar"))
        assertNull(k("שעועית לבנה", "כף שמן"))
        assertNull(k("שמנת קוקוס"))
    }
}
