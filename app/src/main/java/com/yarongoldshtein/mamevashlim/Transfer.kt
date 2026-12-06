package com.yarongoldshtein.mamevashlim

import kotlinx.serialization.Serializable
import java.util.Base64

const val EXPORT_FORMAT = "ma-mevashlim"
const val MAX_IMPORT_BYTES = 20 * 1024 * 1024
private const val MAX_DISHES = 2_000
private const val MAX_TITLE = 200
private const val MAX_TEXT = 20_000
private const val MAX_CUSTOM_TAGS = 20
private const val MAX_CUSTOM_TAG = 30

/** The file people share. Tags and kashrut are names, so unknown values are skipped. */
@Serializable
data class ExportFile(
    val format: String,
    val version: Int = 1,
    val dishes: List<ExportDish>,
)

@Serializable
data class ExportDish(
    val title: String,
    val tags: List<String> = emptyList(),
    val customTags: List<String> = emptyList(),
    val kashrut: String = Kashrut.PARVE.name,
    val text: String = "",
    val link: String? = null,
    val imageJpegBase64: String? = null,
)

/** A dish read from a file, not saved yet. Its image is raw bytes the app re-encodes. */
class IncomingDish(val dish: Dish, val imageBytes: ByteArray?)

sealed interface ImportResult {
    data class Ok(val dishes: List<IncomingDish>) : ImportResult
    data class Failed(val reason: ImportError) : ImportResult
}

enum class ImportError { TOO_LARGE, NOT_A_RECIPE_FILE, EMPTY }

object Transfer {

    fun export(dishes: List<Dish>, imageBytes: (Dish) -> ByteArray?): String {
        val file = ExportFile(
            format = EXPORT_FORMAT,
            dishes = dishes.map { d ->
                ExportDish(
                    title = d.title,
                    tags = d.tags.map { it.name },
                    customTags = d.customTags,
                    kashrut = d.kashrut.name,
                    text = d.text,
                    link = d.link,
                    imageJpegBase64 = imageBytes(d)?.let { Base64.getEncoder().encodeToString(it) },
                )
            },
        )
        return appJson.encodeToString(file)
    }

    /**
     * Files come from other people, so everything is checked: size, format, lengths,
     * links (http/https only). Images are decoded later and re-saved by the app.
     */
    fun parse(bytes: ByteArray): ImportResult {
        if (bytes.size > MAX_IMPORT_BYTES) return ImportResult.Failed(ImportError.TOO_LARGE)
        val file = runCatching { appJson.decodeFromString<ExportFile>(bytes.decodeToString()) }.getOrNull()
        if (file == null || file.format != EXPORT_FORMAT) {
            return ImportResult.Failed(ImportError.NOT_A_RECIPE_FILE)
        }
        val dishes = file.dishes.take(MAX_DISHES).mapNotNull { e ->
            val title = e.title.trim().take(MAX_TITLE)
            if (title.isEmpty()) return@mapNotNull null
            val dish = Dish(
                id = "",
                title = title,
                tags = e.tags.mapNotNull { name -> Tag.entries.firstOrNull { it.name == name } }.toSet(),
                customTags = e.customTags.map { it.trim().take(MAX_CUSTOM_TAG) }
                    .filter { it.isNotEmpty() }.distinct().take(MAX_CUSTOM_TAGS),
                kashrut = Kashrut.entries.firstOrNull { it.name == e.kashrut } ?: Kashrut.PARVE,
                text = e.text.take(MAX_TEXT),
                link = safeLink(e.link),
            )
            val image = e.imageJpegBase64?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
            IncomingDish(dish, image)
        }
        if (dishes.isEmpty()) return ImportResult.Failed(ImportError.EMPTY)
        return ImportResult.Ok(dishes)
    }

    /**
     * Null if [existing] already has the same dish (skip it). If only the title matches,
     * the incoming dish is renamed "title (2)", "title (3)" and so on.
     */
    fun resolve(existing: List<Dish>, incoming: Dish): Dish? {
        val same = existing.any {
            it.title == incoming.title && it.text == incoming.text && it.link == incoming.link &&
                it.tags == incoming.tags && it.kashrut == incoming.kashrut
        }
        if (same) return null
        val titles = existing.map { it.title }.toSet()
        if (incoming.title !in titles) return incoming
        var n = 2
        while ("${incoming.title} ($n)" in titles) n++
        return incoming.copy(title = "${incoming.title} ($n)")
    }
}
