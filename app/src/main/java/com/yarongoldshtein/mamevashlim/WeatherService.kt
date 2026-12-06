package com.yarongoldshtein.mamevashlim

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * Weekend forecast from Open-Meteo (free, no account). Only the approximate location,
 * rounded to one decimal (about 10 km), is sent. Results are cached for three hours.
 */
object WeatherService {
    private const val CACHE_MILLIS = 3 * 60 * 60 * 1000L

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    /** Raw Open-Meteo JSON, or null without permission, location or internet. */
    suspend fun forecastJson(context: Context, prefs: Prefs, force: Boolean = false): String? {
        if (!hasPermission(context)) return null
        val cached = prefs.forecast
        if (!force && cached != null && System.currentTimeMillis() - cached.fetchedAtMillis < CACHE_MILLIS) {
            return cached.json
        }
        val location = location(context) ?: return cached?.json
        val json = withContext(Dispatchers.IO) { download(location) } ?: return cached?.json
        prefs.forecast = CachedForecast(System.currentTimeMillis(), json)
        return json
    }

    private fun round1(value: Double) = String.format(Locale.ROOT, "%.1f", (value * 10).roundToInt() / 10.0)

    private fun download(location: Location): String? = runCatching {
        val url = URL(
            "https://api.open-meteo.com/v1/forecast" +
                "?latitude=${round1(location.latitude)}&longitude=${round1(location.longitude)}" +
                "&hourly=temperature_2m,precipitation_probability&timezone=auto&forecast_days=8"
        )
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        try {
            if (connection.responseCode != 200) return null
            connection.inputStream.use { stream ->
                // A forecast is a few dozen KB; refuse anything absurd.
                val limit = 2 * 1024 * 1024
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > limit) return null
                }
                out.toByteArray().decodeToString()
            }
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    @SuppressLint("MissingPermission") // checked by hasPermission()
    private suspend fun location(context: Context): Location? {
        val manager = context.getSystemService(LocationManager::class.java) ?: return null
        val last = listOf(
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER,
            LocationManager.GPS_PROVIDER,
        ).mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
        if (last != null) return last
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        if (!runCatching { manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false)) {
            return null
        }
        return withTimeoutOrNull(10_000) {
            suspendCancellableCoroutine { cont ->
                runCatching {
                    manager.getCurrentLocation(
                        LocationManager.NETWORK_PROVIDER, null, context.mainExecutor,
                    ) { cont.resume(it) }
                }.onFailure { cont.resume(null) }
            }
        }
    }
}
