package com.yarongoldshtein.mamevashlim

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferTest {
    private val soup = Dish(
        id = "1", title = "מרק עוף", tags = setOf(Tag.SOUP, Tag.WINTER), customTags = listOf("של סבתא"),
        kashrut = Kashrut.MEAT, text = "מצרכים: עוף", link = "https://example.com/soup", image = "a.jpg",
    )

    private fun parseOk(text: String) = (Transfer.parse(text.toByteArray()) as ImportResult.Ok).dishes

    @Test
    fun exportThenImportKeepsEverything() {
        val picture = byteArrayOf(1, 2, 3)
        val json = Transfer.export(listOf(soup)) { if (it.image != null) picture else null }
        val back = parseOk(json).single()

        assertEquals(soup.copy(id = "", image = null), back.dish)
        assertArrayEquals(picture, back.imageBytes)
    }

    @Test
    fun rejectsOtherFilesAndHugeFiles() {
        assertEquals(ImportResult.Failed(ImportError.NOT_A_RECIPE_FILE), Transfer.parse("{\"a\":1}".toByteArray()))
        assertEquals(ImportResult.Failed(ImportError.NOT_A_RECIPE_FILE), Transfer.parse(byteArrayOf(0, -1, 3)))
        assertEquals(
            ImportResult.Failed(ImportError.NOT_A_RECIPE_FILE),
            Transfer.parse("""{"format":"other","dishes":[]}""".toByteArray()),
        )
        assertEquals(ImportResult.Failed(ImportError.EMPTY), Transfer.parse("""{"format":"ma-mevashlim","dishes":[]}""".toByteArray()))
        assertEquals(ImportResult.Failed(ImportError.TOO_LARGE), Transfer.parse(ByteArray(MAX_IMPORT_BYTES + 1)))
    }

    @Test
    fun cleansUntrustedContent() {
        val json = """{"format":"ma-mevashlim","future":true,"dishes":[
            {"title":"  ","text":"no title"},
            {"title":"עוגה","tags":["CAKE","SPACESHIP"],"kashrut":"ALIEN","link":"javascript:alert(1)",
             "imageJpegBase64":"%%%not base64","customTags":["","  חג  ","חג"]}
        ]}"""
        val dish = parseOk(json).single()
        assertEquals("עוגה", dish.dish.title)
        assertEquals(setOf(Tag.CAKE), dish.dish.tags)
        assertEquals(Kashrut.PARVE, dish.dish.kashrut)
        assertNull(dish.dish.link)
        assertNull(dish.imageBytes)
        assertEquals(listOf("חג"), dish.dish.customTags)
    }

    @Test
    fun duplicatesAreSkippedAndNameClashesRenamed() {
        val existing = listOf(soup, soup.copy(id = "2", title = "מרק עוף (2)", text = "אחר"))
        assertNull(Transfer.resolve(existing, soup.copy(id = "", image = null)))
        val clash = Transfer.resolve(existing, soup.copy(id = "", text = "גרסה שלישית"))
        assertEquals("מרק עוף (3)", clash?.title)
        val fresh = Transfer.resolve(existing, soup.copy(id = "", title = "עוגת שיש"))
        assertEquals("עוגת שיש", fresh?.title)
        assertTrue(Transfer.export(emptyList()) { null }.contains("ma-mevashlim"))
    }
}
