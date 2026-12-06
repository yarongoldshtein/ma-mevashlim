package com.yarongoldshtein.mamevashlim

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/**
 * Dish pictures live in the app's private "images" folder, re-encoded as JPEG no larger
 * than [MAX_SIDE] pixels. Re-encoding also means a damaged or malicious image from an
 * imported file is never stored as-is.
 */
class Images(context: Context) {
    private val appContext = context.applicationContext
    val dir = File(appContext.filesDir, "images").apply { mkdirs() }

    fun file(name: String): File? = File(dir, name).takeIf { safeName(name) && it.exists() }

    /** From the photo picker or the camera. */
    fun saveFromUri(uri: Uri): String? = runCatching {
        val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        saveFromBytes(bytes)
    }.getOrNull()

    fun saveFromBytes(bytes: ByteArray): String? = runCatching {
        val bitmap = decode(bytes, MAX_SIDE) ?: return null
        val name = "${UUID.randomUUID()}.jpg"
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        name
    }.getOrNull()

    fun bytes(name: String?): ByteArray? = name?.let { file(it) }?.readBytes()

    fun load(name: String?, maxSide: Int): Bitmap? =
        name?.let { file(it) }?.let { decode(it.readBytes(), maxSide) }

    fun delete(name: String?) {
        name?.let { file(it) }?.delete()
    }

    private fun safeName(name: String) = name.matches(Regex("[A-Za-z0-9-]+\\.jpg"))

    companion object {
        const val MAX_SIDE = 1600

        /** Decodes at a reduced size and applies the photo's rotation. */
        fun decode(bytes: ByteArray, maxSide: Int): Bitmap? {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            val bitmap = BitmapFactory.decodeByteArray(
                bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return null
            val degrees = runCatching {
                ExifInterface(bytes.inputStream()).rotationDegrees
            }.getOrDefault(0)
            val scale = minOf(1f, maxSide.toFloat() / maxOf(bitmap.width, bitmap.height))
            if (degrees == 0 && scale == 1f) return bitmap
            val matrix = Matrix().apply {
                postScale(scale, scale)
                postRotate(degrees.toFloat())
            }
            return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }

        fun jpeg(bitmap: Bitmap): ByteArray =
            ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }
}
