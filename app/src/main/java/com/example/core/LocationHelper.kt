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
    suspend fun detectCurrentLocation(context: Context): Result<DeliveryLocation> {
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
                    IllegalStateException("Unable to detect current GPS coordinates. Please pick a hub or enter your pincode.")
                )

            val resolved = reverseGeocode(context, location.latitude, location.longitude)
            Result.success(resolved)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun reverseGeocode(
        context: Context,
        latitude: Double,
        longitude: Double
    ): DeliveryLocation = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) {
            return@withContext DeliveryLocation(
                city = "Detected Area",
                area = String.format(Locale.US, "%.3f, %.3f", latitude, longitude),
                pincode = "560001",
                latitude = latitude,
                longitude = longitude
            )
        }
        val geocoder = Geocoder(context, Locale.getDefault())
        val address = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine { cont ->
                    geocoder.getFromLocation(latitude, longitude, 1) { addresses ->
                        if (cont.isActive) cont.resume(addresses.firstOrNull())
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()
            }
        } catch (_: Exception) {
            null
        }

        val city = address?.locality
            ?: address?.subAdminArea
            ?: address?.adminArea
            ?: "Nearby City"
        val area = address?.subLocality
            ?: address?.thoroughfare
            ?: address?.featureName
            ?: "Local Hub"
        val rawPin = address?.postalCode?.filter { it.isLetterOrDigit() }?.take(12)
        val pincode = if (rawPin != null && rawPin.length >= 4) rawPin else "560001"

        DeliveryLocation(
            city = city.take(80),
            area = area.take(120),
            pincode = pincode,
            latitude = latitude.coerceIn(-90.0, 90.0),
            longitude = longitude.coerceIn(-180.0, 180.0)
        )
    }
}
