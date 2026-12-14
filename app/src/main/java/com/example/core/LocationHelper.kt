package com.example.core

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Build
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

data class DeliveryLocation(
    val city: String,
    val area: String,
    val pincode: String,
    val latitude: Double,
    val longitude: Double
) {
    val shortLabel: String
        get() = if (area.isNotBlank()) "$area, $city" else city

    val fullLabel: String
        get() = if (area.isNotBlank()) "$area, $city $pincode" else "$city $pincode"
}

object LocationHelper {
    val presetLocations: List<DeliveryLocation> = listOf(
        DeliveryLocation("Bengaluru", "Indiranagar", "560038", 12.9784, 77.6408),
        DeliveryLocation("Bengaluru", "Koramangala", "560034", 12.9352, 77.6245),
        DeliveryLocation("Mumbai", "Bandra West", "400050", 19.0596, 72.8295),
        DeliveryLocation("Delhi", "Hauz Khas", "110016", 28.5494, 77.2001),
        DeliveryLocation("Gurugram", "DLF Phase 4", "122002", 28.4686, 77.0816),
        DeliveryLocation("Hyderabad", "Jubilee Hills", "500033", 17.4319, 78.4071),
        DeliveryLocation("Pune", "Koregaon Park", "411001", 18.5362, 73.8940),
        DeliveryLocation("Chennai", "Adyar", "600020", 13.0012, 80.2565),
        DeliveryLocation("Kolkata", "Salt Lake", "700091", 22.5867, 88.4171),
        DeliveryLocation("Ahmedabad", "Navrangpura", "380009", 23.0365, 72.5611)
    )

    val defaultLocation: DeliveryLocation = presetLocations.first()

    fun hasLocationPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentCoordinates(context: Context): Result<Pair<Double, Double>> {
        if (!hasLocationPermission(context)) {
            return Result.failure(SecurityException("Location permission not granted."))
        }
        return try {
            val client = LocationServices.getFusedLocationProviderClient(context)
            val cancellationTokenSource = CancellationTokenSource()
            val location = client.getCurrentLocation(
                Priority.PRIORITY_BALANCED_POWER_ACCURACY,
                cancellationTokenSource.token
            ).await() ?: client.lastLocation.await()
                ?: return Result.failure(
                    IllegalStateException("Unable to detect current GPS coordinates. Please pick a hub or drag the map pin.")
                )
            Result.success(location.latitude to location.longitude)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun detectCurrentLocation(context: Context): Result<DeliveryLocation> {
        val coordsResult = getCurrentCoordinates(context)
        return coordsResult.mapCatching { (lat, lon) ->
            reverseGeocode(context, lat, lon)
        }
    }

    suspend fun searchLocationSuggestions(
        context: Context,
        query: String,
        maxResults: Int = 6
    ): List<DeliveryLocation> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.length < 2) return@withContext emptyList()

        val results = mutableListOf<DeliveryLocation>()
        val seenKeys = mutableSetOf<String>()

        fun addUnique(loc: DeliveryLocation) {
            val key = "${loc.area.lowercase()}|${loc.city.lowercase()}|${loc.pincode}"
            if (seenKeys.add(key)) {
                results.add(loc)
            }
        }

        presetLocations.filter {
            it.area.contains(clean, ignoreCase = true) ||
                it.city.contains(clean, ignoreCase = true) ||
                it.pincode.startsWith(clean, ignoreCase = true)
        }.forEach(::addUnique)

        if (Geocoder.isPresent()) {
            val geocoder = Geocoder(context, Locale.getDefault())
            val addresses = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocationName(clean, maxResults) { list ->
                            if (cont.isActive) cont.resume(list)
                        }
                    }
                } else {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocationName(clean, maxResults).orEmpty()
                }
            } catch (_: Exception) {
                emptyList()
            }

            addresses.forEach { addr ->
                val lat = addr.latitude.coerceIn(-85.0, 85.0)
                val lon = addr.longitude.coerceIn(-180.0, 180.0)
                val city = addr.locality
                    ?: addr.subAdminArea
                    ?: addr.adminArea
                    ?: clean
                val area = listOfNotNull(
                    addr.featureName?.takeIf {
                        it.isNotBlank() &&
                            it != addr.postalCode &&
                            !it.equals(city, ignoreCase = true)
                    },
                    addr.subLocality?.takeIf { it.isNotBlank() },
                    addr.thoroughfare?.takeIf { it.isNotBlank() && !it.equals("Unnamed Road", ignoreCase = true) }
                ).distinct().take(2).joinToString(", ").ifBlank { city }
                val rawPin = addr.postalCode?.filter { it.isLetterOrDigit() }?.take(12)
                val pincode = if (rawPin != null && rawPin.length >= 4) rawPin else "560001"
                addUnique(
                    DeliveryLocation(
                        city = city.take(80),
                        area = area.take(120),
                        pincode = pincode,
                        latitude = lat,
                        longitude = lon
                    )
                )
            }
        }

        results.take(maxResults)
    }

    suspend fun forwardGeocode(
        context: Context,
        query: String
    ): Result<DeliveryLocation> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Enter an area, landmark, or pincode."))
        }
        val matchedPreset = presetLocations.firstOrNull {
            it.pincode.equals(clean, ignoreCase = true) ||
                it.area.contains(clean, ignoreCase = true) ||
                it.city.equals(clean, ignoreCase = true)
        }
        if (!Geocoder.isPresent()) {
            return@withContext matchedPreset?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("Address search service unavailable on this device."))
        }
        val geocoder = Geocoder(context, Locale.getDefault())
        val address = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocationName(clean, 1) { addresses ->
                        if (cont.isActive) cont.resume(addresses.firstOrNull())
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocationName(clean, 1)?.firstOrNull()
            }
        } catch (_: Exception) {
            null
        }
        if (address == null) {
            return@withContext matchedPreset?.let { Result.success(it) }
                ?: Result.failure(IllegalStateException("Could not find \"$clean\". Try dragging the pin manually."))
        }
        val lat = address.latitude.coerceIn(-85.0, 85.0)
        val lon = address.longitude.coerceIn(-180.0, 180.0)
        val city = address.locality
            ?: address.subAdminArea
            ?: address.adminArea
            ?: matchedPreset?.city
            ?: clean
        val area = listOfNotNull(
            address.subLocality?.takeIf { it.isNotBlank() },
            address.thoroughfare?.takeIf { it.isNotBlank() },
            address.featureName?.takeIf { it.isNotBlank() && it != address.postalCode }
        ).distinct().take(2).joinToString(", ").ifBlank { city }
        val rawPin = address.postalCode?.filter { it.isLetterOrDigit() }?.take(12)
        val pincode = if (rawPin != null && rawPin.length >= 4) rawPin else matchedPreset?.pincode ?: "560001"
        Result.success(
            DeliveryLocation(
                city = city.take(80),
                area = area.take(120),
                pincode = pincode,
                latitude = lat,
                longitude = lon
            )
        )
    }

    suspend fun reverseGeocode(
        context: Context,
        latitude: Double,
        longitude: Double
    ): DeliveryLocation = withContext(Dispatchers.IO) {
        val safeLat = latitude.coerceIn(-85.0, 85.0)
        val safeLon = longitude.coerceIn(-180.0, 180.0)
        if (!Geocoder.isPresent()) {
            return@withContext DeliveryLocation(
                city = "Pinned Area",
                area = String.format(Locale.US, "%.4f, %.4f", safeLat, safeLon),
                pincode = "560001",
                latitude = safeLat,
                longitude = safeLon
            )
        }
        val geocoder = Geocoder(context, Locale.getDefault())
        val address = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(safeLat, safeLon, 1) { addresses ->
                        if (cont.isActive) cont.resume(addresses.firstOrNull())
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(safeLat, safeLon, 1)?.firstOrNull()
            }
        } catch (_: Exception) {
            null
        }

        val city = address?.locality
            ?: address?.subAdminArea
            ?: address?.adminArea
            ?: "Pinned City"
        val areaParts = listOfNotNull(
            address?.thoroughfare?.takeIf { it.isNotBlank() && !it.equals("Unnamed Road", ignoreCase = true) },
            address?.subLocality?.takeIf { it.isNotBlank() },
            address?.featureName?.takeIf {
                it.isNotBlank() &&
                    it != address?.postalCode &&
                    !it.equals(city, ignoreCase = true)
            }
        ).distinct()
        val area = areaParts.take(2).joinToString(", ").ifBlank {
            String.format(Locale.US, "Pin %.4f, %.4f", safeLat, safeLon)
        }
        val rawPin = address?.postalCode?.filter { it.isLetterOrDigit() }?.take(12)
        val pincode = if (rawPin != null && rawPin.length >= 4) rawPin else "560001"

        DeliveryLocation(
            city = city.take(80),
            area = area.take(120),
            pincode = pincode,
            latitude = safeLat,
            longitude = safeLon
        )
    }
}
