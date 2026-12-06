package com.yarongoldshtein.mamevashlim

import kotlinx.serialization.json.Json
import java.io.File

val appJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

/** Saves the recipe list as JSON in the app's private storage. */
class RecipeStore(private val file: File) {

    /**
     * Null means "no recipes saved yet" (first launch). A damaged file is moved aside as
     * recipes.broken.json and an empty list is returned, so samples never overwrite it.
     */
    fun load(): List<Dish>? {
        if (!file.exists()) return null
        return runCatching { appJson.decodeFromString<List<Dish>>(file.readText()) }.getOrElse {
            file.renameTo(File(file.parentFile, "recipes.broken.json"))
            emptyList()
        }
    }

    /** Writes to a temporary file first, so a crash mid-write can't corrupt the list. */
    fun save(dishes: List<Dish>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(appJson.encodeToString(dishes))
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
    }
}
