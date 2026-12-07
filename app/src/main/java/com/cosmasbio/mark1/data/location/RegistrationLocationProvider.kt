package com.cosmasbio.mark1.data.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import com.cosmasbio.mark1.model.RegistrationLocation
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class RegistrationLocationFailure { PERMISSION, DISABLED, UNAVAILABLE }
class RegistrationLocationException(val reason: RegistrationLocationFailure) : Exception()

/** One foreground fix only. No map SDK, API key, background tracking or location logging. */
class RegistrationLocationProvider(context: Context) {
    private val context = context.applicationContext

    suspend fun current(resolveRegion: Boolean = true): RegistrationLocation {
        val fine = granted(Manifest.permission.ACCESS_FINE_LOCATION)
        if (!fine && !granted(Manifest.permission.ACCESS_COARSE_LOCATION))
            throw RegistrationLocationException(RegistrationLocationFailure.PERMISSION)
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (!LocationManagerCompat.isLocationEnabled(manager))
            throw RegistrationLocationException(RegistrationLocationFailure.DISABLED)
        val providers = listOf("fused", LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .filter { it in manager.allProviders && (it != LocationManager.GPS_PROVIDER || fine) &&
                manager.isProviderEnabled(it) }
        val fix = try {
            withTimeoutOrNull(15_000) { requestFix(manager, providers) }
        } catch (_: SecurityException) {
            throw RegistrationLocationException(RegistrationLocationFailure.PERMISSION)
        } ?: throw RegistrationLocationException(RegistrationLocationFailure.UNAVAILABLE)
        val region = if (resolveRegion) withTimeoutOrNull(6_000) { regionName(fix) }.orEmpty() else ""
        return RegistrationLocation(region, fix.latitude, fix.longitude,
            fix.accuracy.takeIf { fix.hasAccuracy() && it.isFinite() && it >= 0 }, fix.time)
    }

    private fun granted(permission: String) = ContextCompat.checkSelfPermission(context, permission) ==
        PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private suspend fun requestFix(manager: LocationManager, providers: List<String>): Location? =
        suspendCancellableCoroutine { continuation ->
            if (providers.isEmpty()) { continuation.resume(null); return@suspendCancellableCoroutine }
            val signals = providers.map { CancellationSignal() }
            continuation.invokeOnCancellation { signals.forEach { it.cancel() } }
            var remaining = providers.size
            providers.forEachIndexed { index, provider ->
                if (!continuation.isActive) return@forEachIndexed
                try {
                    LocationManagerCompat.getCurrentLocation(manager, provider, signals[index],
                        ContextCompat.getMainExecutor(context)) { location ->
                        if (!continuation.isActive) return@getCurrentLocation
                        remaining--
                        val age = location?.let { SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos }
                        val valid = location != null && age != null && age in 0..120_000_000_000L &&
                            location.latitude.isFinite() && location.latitude in -90.0..90.0 &&
                            location.longitude.isFinite() && location.longitude in -180.0..180.0
                        if (valid || remaining == 0) {
                            continuation.resume(location.takeIf { valid })
                            signals.forEach { it.cancel() }
                        }
                    }
                } catch (e: SecurityException) {
                    signals.forEach { it.cancel() }
                    if (continuation.isActive) continuation.resumeWith(Result.failure(e))
                } catch (_: IllegalArgumentException) {
                    remaining--
                    if (remaining == 0 && continuation.isActive) continuation.resume(null)
                }
            }
        }

    private suspend fun regionName(fix: Location): String? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context, Locale.getDefault())
        val addresses = if (Build.VERSION.SDK_INT >= 33) {
            suspendCancellableCoroutine<List<Address>> { continuation ->
                try {
                    geocoder.getFromLocation(fix.latitude, fix.longitude, 1, object : Geocoder.GeocodeListener {
                        override fun onGeocode(addresses: MutableList<Address>) {
                            if (continuation.isActive) continuation.resume(addresses)
                        }
                        override fun onError(errorMessage: String?) {
                            if (continuation.isActive) continuation.resume(emptyList())
                        }
                    })
                } catch (_: Exception) {
                    if (continuation.isActive) continuation.resume(emptyList())
                }
            }
        } else {
            withContext(Dispatchers.IO) {
                try {
                    @Suppress("DEPRECATION")
                    geocoder.getFromLocation(fix.latitude, fix.longitude, 1).orEmpty()
                } catch (_: java.io.IOException) { emptyList() }
                catch (_: IllegalArgumentException) { emptyList() }
            }
        }
        return addresses.firstOrNull()?.let {
            listOf(it.countryName, it.adminArea, it.subAdminArea, it.locality, it.subLocality)
                .filterNotNull().filter(String::isNotBlank).distinct().joinToString(" · ")
        }
    }
}
